package main

import (
	"context"
	"log"
	"net"
	"sync"
	"syscall"
	"time"
)

// fallbackDnsServers avoids placing 1.1.1.1 first because some ISPs return NXDOMAIN
// or throttle UDP port 53 to 1.1.1.1 for YouTube domains.
var defaultFallbackDnsServers = []string{
	"8.8.8.8:53",
	"77.88.8.8:53",
	"9.9.9.9:53",
	"1.1.1.1:53",
	"10.0.2.3:53",
}

var (
	dnsMu           sync.RWMutex
	dnsOrder        = append([]string(nil), defaultFallbackDnsServers...)
	dnsCacheMu      sync.RWMutex
	dnsIPv4Cache    = make(map[string]cachedDnsEntry)
	dnsIPv4AllCache = make(map[string]cachedDnsAllEntry)
	dnsCacheTtl     = 60 * time.Second
	dnsAllCacheTtl  = 120 * time.Second
	// dnsLookupAllFunc is hookable in unit tests for deterministic failover testing.
	dnsLookupAllFunc = resolveHostIPv4All
)

type cachedDnsEntry struct {
	ip        string
	expiresAt time.Time
}

type cachedDnsAllEntry struct {
	ips       []string
	expiresAt time.Time
}

// DialTcpOptions specifies pre-connect kernel TCP socket options (Core v2).
type DialTcpOptions struct {
	MSS         int // TCP_MAXSEG (e.g. 88, 140, 536); 0 = OS default
	WindowClamp int // TCP_WINDOW_CLAMP (wssize equivalent, e.g. 2048..8192); 0 = OS default
	RcvBuf      int // SO_RCVBUF hint; 0 = OS default
}

func init() {
	setupCustomDnsResolver()
}

// setPrimaryDnsServer prioritizes the user-selected DNS server (IPv4) ahead of fallbacks.
func setPrimaryDnsServer(ip string) {
	parsed := net.ParseIP(ip)
	if parsed == nil || parsed.To4() == nil {
		return
	}
	primary := net.JoinHostPort(parsed.String(), "53")
	dnsMu.Lock()
	next := make([]string, 0, len(defaultFallbackDnsServers)+1)
	next = append(next, primary)
	for _, srv := range defaultFallbackDnsServers {
		if srv != primary {
			next = append(next, srv)
		}
	}
	dnsOrder = next
	dnsMu.Unlock()

	dnsCacheMu.Lock()
	dnsIPv4Cache = make(map[string]cachedDnsEntry)
	dnsIPv4AllCache = make(map[string]cachedDnsAllEntry)
	dnsCacheMu.Unlock()
	log.Printf("[DNS] Primary upstream set to %s (fallbacks: %v)", primary, next[1:])
}

func getOrderedDnsServers() []string {
	dnsMu.RLock()
	defer dnsMu.RUnlock()
	out := make([]string, len(dnsOrder))
	copy(out, dnsOrder)
	return out
}

func resolveHostIPv4AllViaServer(ctx context.Context, host, dnsAddr string) ([]string, error) {
	r := &net.Resolver{
		PreferGo: true,
		Dial: func(c context.Context, network, _ string) (net.Conn, error) {
			d := &net.Dialer{Timeout: 1500 * time.Millisecond}
			conn, err := d.DialContext(c, "udp", dnsAddr)
			if err == nil {
				return conn, nil
			}
			return d.DialContext(c, "tcp", dnsAddr)
		},
	}
	ips, err := r.LookupIP(ctx, "ip4", host)
	if err != nil {
		return nil, err
	}
	out := make([]string, 0, len(ips))
	seen := make(map[string]struct{}, len(ips))
	for _, ip := range ips {
		if ip4 := ip.To4(); ip4 != nil {
			s := ip4.String()
			if _, dup := seen[s]; !dup {
				seen[s] = struct{}{}
				out = append(out, s)
			}
		}
	}
	if len(out) > 0 {
		return out, nil
	}
	return nil, &net.DNSError{Err: "no IPv4 address found", Name: host, IsNotFound: true}
}

func resolveHostIPv4ViaServer(ctx context.Context, host, dnsAddr string) (string, error) {
	ips, err := resolveHostIPv4AllViaServer(ctx, host, dnsAddr)
	if err != nil {
		return "", err
	}
	return ips[0], nil
}

// resolveHostIPv4All returns all unique IPv4 A-records for host (cached 120s),
// enabling Core v2 alternate-IP failover when an ISP blackholes a subset of CDN edge IPs.
func resolveHostIPv4All(host string) ([]string, error) {
	if ip := net.ParseIP(host); ip != nil {
		if ip4 := ip.To4(); ip4 != nil {
			return []string{ip4.String()}, nil
		}
		return []string{ip.String()}, nil
	}

	now := time.Now()
	dnsCacheMu.RLock()
	if entry, ok := dnsIPv4AllCache[host]; ok && now.Before(entry.expiresAt) && len(entry.ips) > 0 {
		out := append([]string(nil), entry.ips...)
		dnsCacheMu.RUnlock()
		return out, nil
	}
	dnsCacheMu.RUnlock()

	var lastErr error
	for _, srv := range getOrderedDnsServers() {
		ctx, cancel := context.WithTimeout(context.Background(), 1800*time.Millisecond)
		resolved, err := resolveHostIPv4AllViaServer(ctx, host, srv)
		cancel()
		if err == nil && len(resolved) > 0 {
			dnsCacheMu.Lock()
			dnsIPv4AllCache[host] = cachedDnsAllEntry{
				ips:       append([]string(nil), resolved...),
				expiresAt: time.Now().Add(dnsAllCacheTtl),
			}
			dnsIPv4Cache[host] = cachedDnsEntry{
				ip:        resolved[0],
				expiresAt: time.Now().Add(dnsCacheTtl),
			}
			dnsCacheMu.Unlock()
			return resolved, nil
		}
		lastErr = err
	}
	if lastErr == nil {
		lastErr = &net.DNSError{Err: "all DNS servers failed", Name: host}
	}
	return nil, lastErr
}

// resolveHostIPv4Fast resolves a hostname using a 60s cache and multi-server fallback
// so a poisoned/NXDOMAIN answer from one upstream triggers immediate retry on the next.
func resolveHostIPv4Fast(host string) (string, error) {
	if ip := net.ParseIP(host); ip != nil {
		return ip.String(), nil
	}

	now := time.Now()
	dnsCacheMu.RLock()
	if entry, ok := dnsIPv4Cache[host]; ok && now.Before(entry.expiresAt) {
		dnsCacheMu.RUnlock()
		return entry.ip, nil
	}
	dnsCacheMu.RUnlock()

	ips, err := resolveHostIPv4All(host)
	if err != nil || len(ips) == 0 {
		return "", err
	}
	return ips[0], nil
}

// dialTcp4Smart resolves hostnames with multi-DNS fallback + cache before dialing IPv4.
func dialTcp4Smart(host, port string, timeout time.Duration) (net.Conn, error) {
	return dialTcp4WithOptions(host, port, timeout, DialTcpOptions{})
}

// dialTcp4WithOptions resolves hostnames and applies pre-connect TCP socket options
// (TCP_MAXSEG / TCP_WINDOW_CLAMP / SO_RCVBUF) so SYN carries the tuned parameters.
func dialTcp4WithOptions(host, port string, timeout time.Duration, opts DialTcpOptions) (net.Conn, error) {
	targetHost := host
	if !isPrivateOrLocalHost(host) && net.ParseIP(host) == nil {
		resolved, err := resolveHostIPv4Fast(host)
		if err != nil {
			return nil, err
		}
		targetHost = resolved
	}
	d := &net.Dialer{
		Timeout: timeout,
	}
	if !isPrivateOrLocalHost(host) && (opts.MSS > 0 || opts.WindowClamp > 0 || opts.RcvBuf > 0) {
		d.Control = func(network, address string, c syscall.RawConn) error {
			return c.Control(func(fd uintptr) {
				if opts.MSS > 0 {
					_ = setSocketControlMSS(fd, opts.MSS)
				}
				if opts.WindowClamp > 0 {
					_ = setSocketControlWindowClamp(fd, opts.WindowClamp)
				}
				if opts.RcvBuf > 0 {
					_ = setSocketControlRcvBuf(fd, opts.RcvBuf)
				}
			})
		}
	}
	return d.Dial("tcp4", net.JoinHostPort(targetHost, port))
}

func setupCustomDnsResolver() {
	dialer := &net.Dialer{
		Timeout: 1800 * time.Millisecond,
	}

	net.DefaultResolver = &net.Resolver{
		PreferGo: true,
		Dial: func(ctx context.Context, network, _ string) (net.Conn, error) {
			servers := getOrderedDnsServers()
			var lastErr error
			for _, srv := range servers {
				conn, err := dialer.DialContext(ctx, "udp", srv)
				if err == nil {
					return conn, nil
				}
				lastErr = err
			}
			for _, srv := range servers[:2] {
				conn, err := dialer.DialContext(ctx, "tcp", srv)
				if err == nil {
					return conn, nil
				}
				lastErr = err
			}
			return nil, lastErr
		},
	}
	log.Printf("[DNS] Custom pure-Go DNS resolver initialized (servers: %v)", getOrderedDnsServers())
}
