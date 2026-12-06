package main

import (
	"encoding/binary"
	"encoding/json"
	"fmt"
	"io"
	"log"
	"net"
	"net/http"
	"strconv"
	"strings"
	"sync"
	"time"
)

type DpiSocksServer struct {
	addr          string
	controlAddr   string
	listener      net.Listener
	controlSrv    *http.Server
	running       bool
	mu            sync.Mutex
	activeConns   map[net.Conn]struct{}
	strategy      string
	strictMode    bool
	youtubeWSMode int // 0=off, 1=ws-disorder (wssize on googlevideo), 2=ws-disorder2
	hostCache     *HostWinnerCache
	deadIps       *DeadIpCache
	healthyIps    *HealthyIpCache
	stats         CoreV2Stats
	httpServer    *HttpProxyServer
	tgWsServer    *TgWsServer
}

func NewDpiSocksServer(addr string, strategy string) *DpiSocksServer {
	return &DpiSocksServer{
		addr:          addr,
		controlAddr:   "127.0.0.1:1081",
		strategy:      strategy,
		youtubeWSMode: 1,
		hostCache:     NewHostWinnerCache(10*time.Minute, 512),
		deadIps:       NewDeadIpCache(10*time.Minute, 256),
		healthyIps:    NewHealthyIpCache(10*time.Minute, 256),
		activeConns:   make(map[net.Conn]struct{}),
	}
}

func (s *DpiSocksServer) SetStrictMode(strict bool) {
	s.mu.Lock()
	s.strictMode = strict
	s.mu.Unlock()
	if strict && s.hostCache != nil {
		s.hostCache.Clear()
	}
}

func (s *DpiSocksServer) IsStrictMode() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.strictMode
}

func (s *DpiSocksServer) SetYoutubeWSMode(mode int) {
	if mode < 0 {
		mode = 0
	} else if mode > 2 {
		mode = 2
	}
	s.mu.Lock()
	s.youtubeWSMode = mode
	s.mu.Unlock()
	log.Printf("[CoreV2] YouTube WS (Window Clamp) mode set to: %d", mode)
}

func (s *DpiSocksServer) GetYoutubeWSMode() int {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.youtubeWSMode
}

func (s *DpiSocksServer) SetHttpServer(h *HttpProxyServer) {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.httpServer = h
}

func (s *DpiSocksServer) SetTgWsServer(t *TgWsServer) {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.tgWsServer = t
}

func (s *DpiSocksServer) SetStrategy(strategy string) {
	s.mu.Lock()
	s.strategy = strategy
	s.mu.Unlock()
	if s.hostCache != nil {
		s.hostCache.Clear()
	}
	log.Printf("[SOCKS5] Strategy updated to: %s", strategy)
}

func (s *DpiSocksServer) GetStrategy() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.strategy
}

func (s *DpiSocksServer) isRunning() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.running
}

func (s *DpiSocksServer) Start() error {
	l, err := net.Listen("tcp", s.addr)
	if err != nil {
		return err
	}
	s.mu.Lock()
	s.listener = l
	s.running = true
	s.mu.Unlock()

	log.Printf("[SOCKS5] GoGoDPI Core v2 bypass proxy listening on %s (Strategy=%s, YT-WS=%d)", s.addr, s.GetStrategy(), s.GetYoutubeWSMode())
	go s.acceptLoop()
	go s.startControlServer()
	return nil
}

func (s *DpiSocksServer) startControlServer() {
	mux := http.NewServeMux()
	mux.HandleFunc("/ping", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		cached := 0
		if s.hostCache != nil {
			cached = s.hostCache.Len()
		}
		_ = json.NewEncoder(w).Encode(map[string]interface{}{
			"status":       "alive",
			"mode":         "full_vpn",
			"core_version": "2.0",
			"strategy":     s.GetStrategy(),
			"ytws":         s.GetYoutubeWSMode(),
			"cached_hosts": cached,
		})
	})
	mux.HandleFunc("/stats", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		cached := 0
		if s.hostCache != nil {
			cached = s.hostCache.Len()
		}
		payload := map[string]interface{}{
			"core_version":          "2.0",
			"mode":                  "full_vpn",
			"strategy":              s.GetStrategy(),
			"ytws":                  s.GetYoutubeWSMode(),
			"total_connections":     s.stats.TotalConnections.Load(),
			"tls_desynced":          s.stats.TlsDesynced.Load(),
			"http_desynced":         s.stats.HttpDesynced.Load(),
			"udp_fakes_sent":        s.stats.UdpFakesSent.Load(),
			"quic_dropped":          s.stats.QuicDropped.Load(),
			"anti_stall_recovered":  s.stats.AntiStallRecovered.Load(),
			"ip_failover_recovered": s.stats.IpFailoverRecovered.Load(),
			"dead_ip_bypassed":      s.stats.DeadIpBypassed.Load(),
			"host_cache_hits":       s.stats.HostCacheHits.Load(),
			"window_unclamps":       s.stats.WindowClampUnclamps.Load(),
			"cached_hosts":          cached,
			"dead_ips_count":        s.deadIps.Len(),
			"healthy_ips_count":     s.healthyIps.Len(),
		}
		if s.tgWsServer != nil {
			tgSt := s.tgWsServer.StatsSnapshot()
			payload["tg_active_conns"] = tgSt.ActiveConns
			payload["tg_total_conns"] = tgSt.TotalConns
			payload["tg_ws_direct"] = tgSt.WsDirectConns
			payload["tg_cf_fallback"] = tgSt.CfFallbackConns
			payload["tg_tcp_fallback"] = tgSt.TcpFallbackConns
			payload["tg_pool_ready"] = tgSt.PoolReady
		}
		_ = json.NewEncoder(w).Encode(payload)
	})
	mux.HandleFunc("/strategy", func(w http.ResponseWriter, r *http.Request) {
		strat := r.URL.Query().Get("name")
		args := r.URL.Query().Get("args")
		strictParam := r.URL.Query().Get("strict")
		dnsParam := strings.TrimSpace(r.URL.Query().Get("dns"))
		ytwsParam := strings.TrimSpace(r.URL.Query().Get("ytws"))
		if dnsParam != "" {
			setPrimaryDnsServer(dnsParam)
		}
		if ytwsParam != "" {
			if m, err := strconv.Atoi(ytwsParam); err == nil {
				s.SetYoutubeWSMode(m)
			}
		}
		if strictParam == "1" || strictParam == "true" {
			s.SetStrictMode(true)
		} else {
			s.SetStrictMode(false)
		}
		if args != "" {
			s.SetStrategy(args)
		} else if strat != "" {
			s.SetStrategy(strat)
		}
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]interface{}{
			"status":       "ok",
			"core_version": "2.0",
			"strategy":     s.GetStrategy(),
			"strict":       s.IsStrictMode(),
			"ytws":         s.GetYoutubeWSMode(),
		})
	})
	mux.HandleFunc("/dns", func(w http.ResponseWriter, r *http.Request) {
		dnsIp := strings.TrimSpace(r.URL.Query().Get("ip"))
		if dnsIp != "" {
			setPrimaryDnsServer(dnsIp)
		}
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]interface{}{"status": "ok", "dns": dnsIp})
	})

	srv := &http.Server{
		Addr:    s.controlAddr,
		Handler: mux,
	}
	s.mu.Lock()
	s.controlSrv = srv
	s.mu.Unlock()

	log.Printf("[CONTROL] SOCKS5 Core v2 control API listening on %s", s.controlAddr)
	if err := srv.ListenAndServe(); err != nil && err != http.ErrServerClosed {
		log.Printf("[CONTROL] Control server closed: %v", err)
	}
}

func (s *DpiSocksServer) Stop() {
	s.mu.Lock()
	defer s.mu.Unlock()
	if !s.running {
		return
	}
	s.running = false
	if s.controlSrv != nil {
		_ = s.controlSrv.Close()
		s.controlSrv = nil
	}
	if s.listener != nil {
		_ = s.listener.Close()
		s.listener = nil
	}
	for c := range s.activeConns {
		_ = c.Close()
	}
	s.activeConns = make(map[net.Conn]struct{})
	log.Println("[SOCKS5] GoGoDPI Core v2 proxy stopped")
}

func (s *DpiSocksServer) acceptLoop() {
	for {
		s.mu.Lock()
		running := s.running
		l := s.listener
		s.mu.Unlock()

		if !running || l == nil {
			return
		}

		conn, err := l.Accept()
		if err != nil {
			if !s.isRunning() {
				return
			}
			continue
		}

		s.mu.Lock()
		s.activeConns[conn] = struct{}{}
		s.mu.Unlock()

		go s.handleConnection(conn)
	}
}

func (s *DpiSocksServer) handleConnection(client net.Conn) {
	s.stats.TotalConnections.Add(1)
	shouldClose := true
	defer func() {
		if shouldClose {
			_ = client.Close()
			s.mu.Lock()
			delete(s.activeConns, client)
			s.mu.Unlock()
		}
	}()

	_ = client.SetDeadline(time.Now().Add(10 * time.Second))

	// 1. Dual protocol check: SOCKS5 (0x05) or HTTP CONNECT / GET / POST or MTProto
	firstByte := make([]byte, 1)
	if _, err := io.ReadFull(client, firstByte); err != nil {
		return
	}

	if firstByte[0] != 0x05 {
		b := firstByte[0]
		isHttp := b == 'C' || b == 'G' || b == 'P' || b == 'H' || b == 'O' || b == 'D'
		if isHttp {
			s.mu.Lock()
			hSrv := s.httpServer
			s.mu.Unlock()
			if hSrv != nil {
				shouldClose = false
				s.mu.Lock()
				delete(s.activeConns, client)
				s.mu.Unlock()
				hSrv.HandlePrefixedConnection(client, firstByte)
				return
			}
		} else {
			s.mu.Lock()
			tSrv := s.tgWsServer
			s.mu.Unlock()
			if tSrv != nil {
				shouldClose = false
				s.mu.Lock()
				delete(s.activeConns, client)
				s.mu.Unlock()
				tSrv.HandlePrefixedConnection(client, firstByte)
				return
			}
		}
		return
	}

	// SOCKS5 Auth negotiation
	methodCountBuf := make([]byte, 1)
	if _, err := io.ReadFull(client, methodCountBuf); err != nil {
		return
	}
	nMethods := int(methodCountBuf[0])
	methods := make([]byte, nMethods)
	if _, err := io.ReadFull(client, methods); err != nil {
		return
	}
	if _, err := client.Write([]byte{0x05, 0x00}); err != nil {
		return
	}

	// 2. SOCKS5 Request
	reqHeader := make([]byte, 4)
	if _, err := io.ReadFull(client, reqHeader); err != nil || reqHeader[0] != 0x05 {
		return
	}

	cmd := reqHeader[1]
	atyp := reqHeader[3]

	if cmd == 0x03 {
		s.handleUdpAssociate(client)
		return
	}

	var host string
	switch atyp {
	case 0x01: // IPv4
		ip := make([]byte, 4)
		if _, err := io.ReadFull(client, ip); err != nil {
			return
		}
		host = net.IP(ip).String()
	case 0x03: // Domain
		var l [1]byte
		if _, err := io.ReadFull(client, l[:]); err != nil {
			return
		}
		domain := make([]byte, l[0])
		if _, err := io.ReadFull(client, domain); err != nil {
			return
		}
		host = string(domain)
	case 0x04: // IPv6 -> reject quickly for IPv4 fallback
		ip := make([]byte, 16)
		_, _ = io.ReadFull(client, ip)
		portBuf := make([]byte, 2)
		_, _ = io.ReadFull(client, portBuf)
		_, _ = client.Write([]byte{0x05, 0x04, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
		return
	default:
		_, _ = client.Write([]byte{0x05, 0x08, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
		return
	}

	portBuf := make([]byte, 2)
	if _, err := io.ReadFull(client, portBuf); err != nil {
		return
	}
	port := binary.BigEndian.Uint16(portBuf)
	portStr := strconv.Itoa(int(port))
	destAddr := net.JoinHostPort(host, portStr)

	if cmd != 0x01 {
		_, _ = client.Write([]byte{0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
		return
	}

	// Snapshot active strategy & Core v2 dial options
	s.mu.Lock()
	currStrategy := s.strategy
	strictMode := s.strictMode
	ytwsMode := s.youtubeWSMode
	s.mu.Unlock()

	if !strictMode && !isPrivateOrLocalHost(host) && s.hostCache != nil {
		if cachedStrat, ok := s.hostCache.Get(host); ok {
			currStrategy = cachedStrat
			s.stats.HostCacheHits.Add(1)
		}
	}

	basePlan := ParseDesyncPlan(currStrategy)
	dialOpts := basePlan.EffectiveDialOptions(host, int(port), ytwsMode)
	if strictMode {
		dialOpts = DialTcpOptions{MSS: basePlan.MSS, WindowClamp: basePlan.WindowClamp}
	}

	if tcpClient, ok := client.(*net.TCPConn); ok {
		_ = tcpClient.SetNoDelay(true)
	}

	// Core v2 Dead-IP Fast Bypass: when Android TUN sends a cached ISP-blackholed IP
	// (e.g. 142.251.148.6 for i.ytimg.com), skip dialing the dead IP completely, read ClientHello
	// to inspect SNI, and dial a verified healthy IP for that SNI with 0ms stall penalty.
	deferredDeadIp := !strictMode && !isPrivateOrLocalHost(host) &&
		net.ParseIP(host) != nil && s.deadIps != nil && s.deadIps.IsDead(host)

	var remote net.Conn
	var payload []byte
	var isTls bool
	effectiveHost := host

	if deferredDeadIp {
		if _, err := client.Write([]byte{0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0}); err != nil {
			return
		}
		_ = client.SetDeadline(time.Time{})

		var ok bool
		payload, isTls, ok = readInitialPayload(client, 5*time.Second)
		if !ok {
			return
		}

		dialTarget := host
		sni := ""
		if isTls {
			meta := parseTlsHelloMeta(payload)
			sni = meta.SNI
			if sni != "" {
				if s.hostCache != nil {
					if cachedStrat, hit := s.hostCache.Get(sni); hit {
						currStrategy = cachedStrat
						s.stats.HostCacheHits.Add(1)
					}
				}
				if rep := s.resolveHealthyReplacementIp(sni, host); rep != "" && rep != host {
					dialTarget = rep
					s.stats.DeadIpBypassed.Add(1)
					log.Printf("[CoreV2] Dead-IP bypass sni=%s dead=%s -> healthy=%s", sni, host, rep)
				}
			}
		}

		basePlan = ParseDesyncPlan(currStrategy)
		dialOpts = basePlan.EffectiveDialOptions(sni, int(port), ytwsMode)

		var err error
		remote, err = dialTcp4WithOptions(dialTarget, portStr, 4*time.Second, dialOpts)
		if err != nil && dialTarget != host {
			if s.healthyIps != nil {
				s.healthyIps.DeleteIfIp(dialTarget)
			}
			dialTarget = host
			remote, err = dialTcp4WithOptions(host, portStr, 4*time.Second, dialOpts)
		}
		if err != nil {
			log.Printf("[SOCKS5] Deferred connect to %s (orig %s) failed: %v", dialTarget, destAddr, err)
			return
		}
		effectiveHost = dialTarget
	} else {
		dialTarget := host
		if !strictMode && !isPrivateOrLocalHost(host) && net.ParseIP(host) == nil && s.healthyIps != nil {
			if hip, ok := s.healthyIps.Get(host); ok && !s.deadIps.IsDead(hip) {
				dialTarget = hip
			}
		}

		var err error
		remote, err = dialTcp4WithOptions(dialTarget, portStr, 5*time.Second, dialOpts)
		if err != nil && dialTarget != host {
			if s.healthyIps != nil {
				s.healthyIps.DeleteIfIp(dialTarget)
			}
			dialTarget = host
			remote, err = dialTcp4WithOptions(host, portStr, 5*time.Second, dialOpts)
		}
		if err != nil {
			log.Printf("[SOCKS5] Connect to %s failed: %v", destAddr, err)
			_, _ = client.Write([]byte{0x05, 0x04, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
			return
		}
		effectiveHost = extractRemoteIpOrHost(remote, dialTarget)

		// SOCKS5 success reply
		if _, err := client.Write([]byte{0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0}); err != nil {
			_ = remote.Close()
			return
		}

		_ = client.SetDeadline(time.Time{})
		_ = remote.SetDeadline(time.Time{})

		// 3. Read initial payload (full TLS ClientHello record if TLS)
		var ok bool
		payload, isTls, ok = readInitialPayload(client, 5*time.Second)
		if !ok {
			_ = remote.Close()
			return
		}
	}

	defer func() {
		if remote != nil {
			_ = remote.Close()
		}
	}()

	if tcpRemote, ok := remote.(*net.TCPConn); ok {
		_ = tcpRemote.SetNoDelay(true)
		_ = tcpRemote.SetKeepAlive(true)
	}
	_ = remote.SetDeadline(time.Time{})

	// Extract SNI for host cache lookup when client connected via IP (e.g. Android TUN -> tun2socks)
	cacheHost := host
	if isTls {
		meta := parseTlsHelloMeta(payload)
		if meta.SNI != "" {
			cacheHost = meta.SNI
			if !deferredDeadIp && !strictMode && !isPrivateOrLocalHost(host) && s.hostCache != nil && cacheHost != host {
				if cachedStrat, hit := s.hostCache.Get(cacheHost); hit {
					currStrategy = cachedStrat
					s.stats.HostCacheHits.Add(1)
				}
			}
		}
	}

	s.applyProtocolDesync(remote, payload, currStrategy, effectiveHost, int(port))

	// Core v2: ServerHello verification, wssize unclamp (Flowseal wssize-compensate),
	// and Parallel Happy-Eyeballs anti-stall + alternate-IP failover for real TLS traffic.
	if isTls && !strictMode && !isPrivateOrLocalHost(host) {
		newRemote, firstBytes, ok := s.waitServerHelloOrRecover(
			remote, payload, currStrategy, effectiveHost, cacheHost, portStr, int(port), dialOpts.WindowClamp > 0, ytwsMode,
		)
		if !ok {
			return
		}
		remote = newRemote
		if len(firstBytes) > 0 {
			if _, werr := client.Write(firstBytes); werr != nil {
				return
			}
		}
	} else if isTls && dialOpts.WindowClamp > 0 {
		// Even in strict mode, unclamp after first read so benchmark HTTP GET is fast
		firstResp := make([]byte, 8192)
		_ = remote.SetReadDeadline(time.Now().Add(2200 * time.Millisecond))
		fn, _ := remote.Read(firstResp)
		_ = remote.SetReadDeadline(time.Time{})
		if fn > 0 {
			_ = setSocketWindowClamp(remote, 524288)
			s.stats.WindowClampUnclamps.Add(1)
			if _, werr := client.Write(firstResp[:fn]); werr != nil {
				return
			}
		}
	}

	// 4. Bi-directional relaying
	relayBidirectional(client, remote)
}

// readInitialPayload reads the first chunk from client and, if it begins a TLS ClientHello
// record (0x16 0x03), reads until the full ClientHello record is buffered (up to 16KB).
func readInitialPayload(client net.Conn, timeout time.Duration) ([]byte, bool, bool) {
	firstBuf := make([]byte, 8192)
	_ = client.SetReadDeadline(time.Now().Add(timeout))
	n, err := client.Read(firstBuf)
	_ = client.SetReadDeadline(time.Time{})
	if err != nil || n == 0 {
		return nil, false, false
	}
	payload := firstBuf[:n]
	isTls := len(payload) >= 5 && payload[0] == 0x16 && payload[1] == 0x03
	if isTls {
		recLen := int(binary.BigEndian.Uint16(payload[3:5]))
		totalNeed := 5 + recLen
		if totalNeed > len(payload) && totalNeed <= 16384 {
			remBuf := make([]byte, totalNeed-len(payload))
			_ = client.SetReadDeadline(time.Now().Add(2 * time.Second))
			if rn, rerr := io.ReadFull(client, remBuf); rerr == nil && rn > 0 {
				payload = append(payload, remBuf[:rn]...)
			}
			_ = client.SetReadDeadline(time.Time{})
		}
	}
	return payload, isTls, true
}

func extractRemoteIpOrHost(conn net.Conn, fallback string) string {
	if conn != nil {
		if tcpAddr, ok := conn.RemoteAddr().(*net.TCPAddr); ok && tcpAddr.IP != nil {
			if ip4 := tcpAddr.IP.To4(); ip4 != nil {
				return ip4.String()
			}
			return tcpAddr.IP.String()
		}
	}
	return fallback
}

// resolveHealthyReplacementIp returns a verified non-dead IPv4 for sni, preferring HealthyIpCache
// and falling back to multi-IP DNS lookup (plus Google Frontend Anycast peers for YouTube thumbnails).
func (s *DpiSocksServer) resolveHealthyReplacementIp(sni, excludeIp string) string {
	if sni == "" || net.ParseIP(sni) != nil {
		return ""
	}
	if s.healthyIps != nil {
		if hip, ok := s.healthyIps.Get(sni); ok && hip != excludeIp && !s.deadIps.IsDead(hip) {
			return hip
		}
	}
	alts := s.pickAlternateIPs(sni, excludeIp, 1)
	if len(alts) > 0 {
		return alts[0]
	}
	return ""
}

// pickAlternateIPs gathers up to maxCount diverse non-dead IPv4 addresses for sni != excludeIp.
// Uses even stride across multi-A-record pools (e.g. 8 IPs of i.ytimg.com) so a contiguous block
// of ISP-blackholed edges never starves the race, and appends Google Frontend Anycast peers for
// YouTube thumbnail hosts when extra diversity is needed.
func (s *DpiSocksServer) pickAlternateIPs(sni, excludeIp string, maxCount int) []string {
	if sni == "" || net.ParseIP(sni) != nil || maxCount <= 0 {
		return nil
	}
	allowPrivate := isPrivateOrLocalHost(excludeIp)
	out := make([]string, 0, maxCount)
	seen := map[string]struct{}{excludeIp: {}}

	addUnique := func(ip string) bool {
		if ip == "" {
			return false
		}
		if _, dup := seen[ip]; dup {
			return false
		}
		if !allowPrivate && isPrivateOrLocalHost(ip) {
			return false
		}
		if s.deadIps != nil && s.deadIps.IsDead(ip) {
			return false
		}
		seen[ip] = struct{}{}
		out = append(out, ip)
		return true
	}

	if s.healthyIps != nil {
		if hip, ok := s.healthyIps.Get(sni); ok {
			addUnique(hip)
			if len(out) >= maxCount {
				return out
			}
		}
	}

	isYtThumb := classifyServiceProfile("", sni, 443) == ProfileYouTubeThumb
	// Reserve 1 slot for Google Frontend Anycast peer when racing >= 4 IPs for YouTube thumbnails
	primaryLimit := maxCount
	if isYtThumb && maxCount >= 4 {
		primaryLimit = maxCount - 1
	}

	if ips, err := dnsLookupAllFunc(sni); err == nil && len(ips) > 0 {
		pool := make([]string, 0, len(ips))
		for _, ip := range ips {
			if _, dup := seen[ip]; dup {
				continue
			}
			if !allowPrivate && isPrivateOrLocalHost(ip) {
				continue
			}
			if s.deadIps != nil && s.deadIps.IsDead(ip) {
				continue
			}
			pool = append(pool, ip)
		}
		need := primaryLimit - len(out)
		if need > 0 && len(pool) > 0 {
			if len(pool) <= need {
				for _, ip := range pool {
					addUnique(ip)
				}
			} else {
				// Evenly stride across the DNS pool to avoid picking only a single blocked subnet
				for i := 0; i < need; i++ {
					idx := (i * len(pool)) / need
					addUnique(pool[idx])
				}
				for _, ip := range pool {
					if len(out) >= primaryLimit {
						break
					}
					addUnique(ip)
				}
			}
		}
	}

	// Google Frontend Anycast fallback ONLY for YouTube thumbnails/avatars (*.ytimg.com / *.ggpht.com):
	// yt3.ggpht.com and www.youtube.com GFE edges serve valid *.ytimg.com TLS certs & HTTP 200 OK.
	if isYtThumb && len(out) < maxCount {
		lowSni := strings.ToLower(sni)
		peers := []string{"yt3.ggpht.com", "www.youtube.com"}
		for _, peer := range peers {
			if len(out) >= maxCount {
				break
			}
			if lowSni == peer {
				continue
			}
			if peerIps, err := dnsLookupAllFunc(peer); err == nil {
				for _, ip := range peerIps {
					if addUnique(ip) && len(out) >= maxCount {
						break
					}
				}
			}
		}
	}

	return out
}

// waitServerHelloOrRecover waits briefly for TLS ServerHello. On success it releases
// TCP_WINDOW_CLAMP for full throughput. On stall/reset it launches a parallel Happy-Eyeballs
// recovery race across BOTH alternate IPs for the SNI (fixing ISP-blackholed CDN edges like
// i.ytimg.com) AND proven fallback strategies on the original IP.
func (s *DpiSocksServer) waitServerHelloOrRecover(
	remote net.Conn,
	payload []byte,
	currStrategy string,
	host string,
	cacheHost string,
	portStr string,
	port int,
	wasClamped bool,
	ytwsMode int,
) (net.Conn, []byte, bool) {
	profile := classifyServiceProfile(host, cacheHost, port)
	primaryWait := 750 * time.Millisecond
	if profile == ProfileYouTubeThumb {
		// Healthy i.ytimg.com / yt3.ggpht.com edges respond in 65-160ms; fail over fast on blackholed IPs.
		primaryWait = 500 * time.Millisecond
	}

	firstResp := make([]byte, 8192)
	_ = remote.SetReadDeadline(time.Now().Add(primaryWait))
	fn, ferr := remote.Read(firstResp)
	_ = remote.SetReadDeadline(time.Time{})
	if fn > 0 {
		if wasClamped {
			_ = setSocketWindowClamp(remote, 524288)
			s.stats.WindowClampUnclamps.Add(1)
		}
		return remote, firstResp[:fn], true
	}
	if ferr == nil {
		return remote, nil, true
	}

	// Primary attempt stalled or reset -> close primary and race alternate IPs + fallback strategies in parallel!
	_ = remote.Close()

	type raceCandidate struct {
		targetIp   string
		strat      string
		directPlan bool // true = execute fallback strategy verbatim without ProfileYouTubeThumb override
		isAltIp    bool
	}

	raceList := make([]raceCandidate, 0, 6)

	// 1. Alternate-IP candidates for the SNI (e.g. healthy i.ytimg.com / GFE edges)
	if cacheHost != "" && net.ParseIP(cacheHost) == nil {
		altLimit := 3
		if profile == ProfileYouTubeThumb {
			altLimit = 4
		}
		altIps := s.pickAlternateIPs(cacheHost, host, altLimit)
		for _, altIp := range altIps {
			raceList = append(raceList, raceCandidate{
				targetIp:   altIp,
				strat:      currStrategy,
				directPlan: false,
				isAltIp:    true,
			})
		}
	}

	// 2. Fallback desync strategies on the original IP (handles DPI strategy mismatch on reachable IPs)
	normCurr := strings.TrimSpace(resolveByeDpiPresetArgs(currStrategy))
	fallbackStrats := []string{
		"wssize=4096 disorder=3 tlsrec=4,6,8,10,host+1,midsld,endhost-5 http=hostcase,domcase udp=fake urep=6 uttl=2 delay=2",
		"tlsrec=1,host+1,midsld,endhost-5 split=host+1,midsld delay=1",
		"disorder=7 tlsrec=8,host+1,midsld,endhost-9,endhost-5 split=host+1,host+3,host+6 http=hostcase udp=fake urep=6 uttl=2 delay=1",
		"oob=midsld disorder=3 tlsrec=4,6,8,host+1,midsld,endhost-5 http=hostcase udp=fake urep=6 uttl=2 delay=2",
	}
	seenStrat := map[string]struct{}{normCurr: {}}
	sameIpLimit := 2
	if len(raceList) == 0 {
		sameIpLimit = 3
		raceList = append(raceList, raceCandidate{
			targetIp:   host,
			strat:      currStrategy,
			directPlan: false,
			isAltIp:    false,
		})
	}
	sameIpAdded := 0
	for _, c := range fallbackStrats {
		norm := strings.TrimSpace(resolveByeDpiPresetArgs(c))
		if _, dup := seenStrat[norm]; dup {
			continue
		}
		seenStrat[norm] = struct{}{}
		raceList = append(raceList, raceCandidate{
			targetIp:   host,
			strat:      c,
			directPlan: true,
			isAltIp:    false,
		})
		sameIpAdded++
		if sameIpAdded >= sameIpLimit {
			break
		}
	}

	type raceResult struct {
		conn    net.Conn
		data    []byte
		strat   string
		winIp   string
		isAltIp bool
	}
	resultCh := make(chan raceResult, len(raceList))
	var winOnce sync.Once
	doneCh := make(chan struct{})

	for _, cand := range raceList {
		go func(rcand raceCandidate) {
			pl := ParseDesyncPlan(rcand.strat)
			dOpts := pl.EffectiveDialOptions(cacheHost, port, ytwsMode)
			rc, rerr := dialTcp4WithOptions(rcand.targetIp, portStr, 2500*time.Millisecond, dOpts)
			if rerr != nil {
				resultCh <- raceResult{}
				return
			}
			select {
			case <-doneCh:
				_ = rc.Close()
				resultCh <- raceResult{}
				return
			default:
			}
			if tr, ok := rc.(*net.TCPConn); ok {
				_ = tr.SetNoDelay(true)
				_ = tr.SetKeepAlive(true)
			}
			if rcand.directPlan {
				s.applyProtocolDesyncDirect(rc, payload, rcand.strat, rcand.targetIp, port)
			} else {
				s.applyProtocolDesync(rc, payload, rcand.strat, rcand.targetIp, port)
			}
			buf := make([]byte, 8192)
			_ = rc.SetReadDeadline(time.Now().Add(1800 * time.Millisecond))
			rn, _ := rc.Read(buf)
			_ = rc.SetReadDeadline(time.Time{})
			// Require a genuine TLS Handshake record (0x16 0x03) so TLS alerts (0x15) never win the race.
			if rn >= 2 && buf[0] == 0x16 && buf[1] == 0x03 {
				if dOpts.WindowClamp > 0 {
					_ = setSocketWindowClamp(rc, 524288)
					s.stats.WindowClampUnclamps.Add(1)
				}
				won := false
				winOnce.Do(func() {
					won = true
					close(doneCh)
				})
				if won {
					resultCh <- raceResult{
						conn:    rc,
						data:    buf[:rn],
						strat:   rcand.strat,
						winIp:   rcand.targetIp,
						isAltIp: rcand.isAltIp,
					}
					return
				}
			}
			_ = rc.Close()
			resultCh <- raceResult{}
		}(cand)
	}

	var winner raceResult
	for i := 0; i < len(raceList); i++ {
		res := <-resultCh
		if res.conn != nil && winner.conn == nil {
			winner = res
			// Return immediately without waiting for slower losers (they self-close on doneCh)
			break
		}
	}

	if winner.conn != nil {
		s.stats.AntiStallRecovered.Add(1)
		if winner.isAltIp && winner.winIp != "" && winner.winIp != host {
			s.stats.IpFailoverRecovered.Add(1)
			if s.deadIps != nil && net.ParseIP(host) != nil {
				s.deadIps.MarkDead(host)
			}
			if s.healthyIps != nil {
				s.healthyIps.DeleteIfIp(host)
				if cacheHost != "" && net.ParseIP(cacheHost) == nil {
					s.healthyIps.Set(cacheHost, winner.winIp)
				}
			}
			log.Printf("[CoreV2] IP-failover recovered sni=%s dead=%s -> healthy=%s", cacheHost, host, winner.winIp)
		} else {
			if s.hostCache != nil && cacheHost != "" {
				s.hostCache.Set(cacheHost, winner.strat)
			}
			log.Printf("[CoreV2] Anti-stall recovered host=%s via [%s]", cacheHost, winner.strat)
		}
		return winner.conn, winner.data, true
	}
	return nil, nil, false
}

func relayBidirectional(client, remote net.Conn) {
	var wg sync.WaitGroup
	wg.Add(2)

	go func() {
		defer wg.Done()
		buf := make([]byte, 131072)
		_, _ = io.CopyBuffer(remote, client, buf)
		if tcpRemote, ok := remote.(*net.TCPConn); ok {
			_ = tcpRemote.CloseWrite()
		}
	}()

	go func() {
		defer wg.Done()
		buf := make([]byte, 131072)
		_, _ = io.CopyBuffer(client, remote, buf)
		if tcpClient, ok := client.(*net.TCPConn); ok {
			_ = tcpClient.CloseWrite()
		}
	}()

	wg.Wait()
}

// isPrivateOrLocalHost reports whether host refers to loopback, LAN (RFC1918),
// CGNAT (100.64.0.0/10), link-local, multicast, or a local .local hostname.
func isPrivateOrLocalHost(host string) bool {
	trimmed := strings.TrimSpace(host)
	if trimmed == "" {
		return false
	}
	lower := strings.ToLower(trimmed)
	if lower == "localhost" || strings.HasSuffix(lower, ".local") || strings.HasSuffix(lower, ".lan") {
		return true
	}
	ip := net.ParseIP(trimmed)
	if ip == nil {
		return false
	}
	if ip.IsLoopback() || ip.IsPrivate() || ip.IsLinkLocalUnicast() || ip.IsLinkLocalMulticast() || ip.IsMulticast() || ip.IsUnspecified() {
		return true
	}
	if ip4 := ip.To4(); ip4 != nil {
		if ip4[0] == 100 && ip4[1] >= 64 && ip4[1] <= 127 {
			return true
		}
	}
	return false
}

// applyProtocolDesync routes initial payloads through GoGoDPI Core v2 desynchronization.
func (s *DpiSocksServer) applyProtocolDesync(remote net.Conn, payload []byte, currStrategy string, host string, port int) {
	s.applyProtocolDesyncMode(remote, payload, currStrategy, host, port, false)
}

// applyProtocolDesyncDirect executes the supplied strategy verbatim without per-service profile
// overrides (used inside same-IP fallback racers so alternate strategies are genuinely tested).
func (s *DpiSocksServer) applyProtocolDesyncDirect(remote net.Conn, payload []byte, currStrategy string, host string, port int) {
	s.applyProtocolDesyncMode(remote, payload, currStrategy, host, port, true)
}

func (s *DpiSocksServer) applyProtocolDesyncMode(remote net.Conn, payload []byte, currStrategy string, host string, port int, direct bool) {
	if isPrivateOrLocalHost(host) {
		_, _ = remote.Write(payload)
		return
	}
	isTls := len(payload) >= 5 && payload[0] == 0x16 && payload[1] == 0x03
	if isTls {
		s.stats.TlsDesynced.Add(1)
		if direct {
			plan := ParseDesyncPlan(currStrategy)
			s.executeDesyncPlan(remote, payload, plan, host, port)
		} else {
			s.applyDpiDesyncWithPort(remote, payload, currStrategy, host, port)
		}
		return
	}
	if (len(payload) >= 3 && string(payload[:3]) == "GET") ||
		(len(payload) >= 4 && (string(payload[:4]) == "POST" || string(payload[:4]) == "HEAD")) {
		s.stats.HttpDesynced.Add(1)
		plan := ParseDesyncPlan(currStrategy)
		mutated := mutateHttpPayload(payload, plan)
		if len(mutated) > 1 {
			_, _ = remote.Write(mutated[:1])
			time.Sleep(time.Duration(plan.DelayMs) * time.Millisecond)
			_, _ = remote.Write(mutated[1:])
		} else {
			_, _ = remote.Write(mutated)
		}
		return
	}
	if len(payload) > 1 {
		splitAt := 1
		if len(payload) > 64 && payload[0] != 0xef {
			splitAt = 2
		}
		_, _ = remote.Write(payload[:splitAt])
		time.Sleep(2 * time.Millisecond)
		_, _ = remote.Write(payload[splitAt:])
		return
	}
	_, _ = remote.Write(payload)
}

func setSocketTTL(conn net.Conn, ttl int) error {
	tcpConn, ok := conn.(*net.TCPConn)
	if !ok {
		return fmt.Errorf("not a tcp conn")
	}
	rawConn, err := tcpConn.SyscallConn()
	if err != nil {
		return err
	}
	var setErr error
	err = rawConn.Control(func(fd uintptr) {
		setErr = setSocketControlTTL(fd, ttl)
	})
	if err != nil {
		return err
	}
	return setErr
}

func sendSocketOOB(conn net.Conn, b byte) error {
	tcpConn, ok := conn.(*net.TCPConn)
	if !ok {
		return fmt.Errorf("not a tcp conn")
	}
	rawConn, err := tcpConn.SyscallConn()
	if err != nil {
		return err
	}
	var sendErr error
	err = rawConn.Control(func(fd uintptr) {
		sendErr = sendSocketControlOOB(fd, b)
	})
	if err != nil {
		return err
	}
	return sendErr
}

// parseSniRange extracts the SNI hostname, start offset, and end offset inside TLS ClientHello.
func parseSniRange(payload []byte) (string, int, int) {
	meta := parseTlsHelloMeta(payload)
	return meta.SNI, meta.HostStart, meta.HostEnd
}

func splitTlsRecords(payload []byte, splitPos int) [][]byte {
	return splitTlsRecordsMultiWithVer(payload, []int{splitPos}, 0)
}

func splitTlsRecordsMulti(payload []byte, splitPositions []int) [][]byte {
	return splitTlsRecordsMultiWithVer(payload, splitPositions, 0)
}

func resolveByeDpiPresetArgs(strat string) string {
	args := strings.TrimSpace(strat)
	switch strings.ToUpper(args) {
	case "BYEDPI_DEFAULT", "DEFAULT", "":
		return "wssize=4096 disorder=3 tlsrec=4,6,8,10,host+1,midsld,endhost-5 http=hostcase,domcase udp=fake urep=6 uttl=2 delay=2"
	case "V2_OOB_PRO":
		return "oob=midsld disorder=3 tlsrec=4,6,8,host+1,midsld,endhost-5 http=hostcase udp=fake urep=6 uttl=2 delay=2"
	case "V2_ALT_ENDHOST":
		return "disorder=6 tlsrec=7,9,11,host+1,midsld,endhost-3 http=hostcase udp=fake urep=6 uttl=2 delay=2"
	case "V2_ALT_CASCADE", "CORE_V2_GENERAL_ALT":
		return "disorder=3 tlsrec=4,6,8,10,host+1,midsld,endhost-5 http=hostcase,domcase udp=fake urep=6 uttl=2 delay=2"
	case "V2_ALT_SLD":
		return "disorder=4 tlsrec=5,7,9,sld,midsld,endhost-5 http=hostcase,domcase udp=fake urep=6 uttl=2 delay=2"
	case "V2_ALT_MSS", "CORE_V2_MSS_SLD":
		return "mss=88 disorder=3 tlsrec=4,6,8,host+1,midsld,endhost-5 http=hostcase udp=fake urep=6 uttl=2 delay=2"
	case "V2_ALT_TLSVER":
		return "disorder=3 tlsrec=4,6,8,host+1,midsld,endhost-5 tlsver=0303 http=hostcase udp=fake urep=6 uttl=2 delay=2"
	case "BYEDPI_TV_ULTRA", "TV_ULTRA", "YOUTUBE_4K", "RKN_YOUTUBE_MAX":
		return "disorder=7 tlsrec=8,host+1,midsld,endhost-9,endhost-5 split=host+1,host+3,host+6 http=hostcase udp=fake urep=6 uttl=2 delay=1"
	case "YT_WS_PRO", "CORE_V2_YT_WS", "YT_WS_DISORDER":
		return "wssize=2048 disorder=3 tlsrec=4,6,8,10,host+1,midsld,endhost-5 http=hostcase,domcase udp=fake urep=6 uttl=2 ytws=1 delay=2"
	case "BYEDPI_TV_FAST", "TV_FAST":
		return "disorder=5 tlsrec=6,8,10,12,host+1,midsld,endhost-5 http=hostcase udp=fake urep=6 uttl=2 delay=2"
	case "YT_QUIC_GOOGLE":
		return "disorder=3 tlsrec=4,6,8,host+1,endhost-5 quic=fake qblob=google qrep=6 qttl=2 udplen=32 udp=fake urep=6 uttl=2 delay=2"
	case "YT_QUIC_RUTUBE":
		return "disorder=5 tlsrec=6,8,10,host+1,endhost-5 quic=fake qblob=rutube qrep=6 qttl=2 udp=fake urep=6 uttl=2 delay=2"
	case "BYEDPI_COMBO_ULTRA", "SMART_COMBO", "COMBO_ULTRA":
		return "disorder=8 tlsrec=9,host+1,endhost-5 split=host+1,host+2,host+4,host+8 http=hostcase udp=fake urep=6 uttl=2 delay=2"
	case "RKN_DISCORD_FIX", "DISCORD_VOICE":
		return "disorder=5 tlsrec=2,6,host+1,endhost-9 split=sld,midsld udp=fake urep=8 uttl=2 quic=drop delay=1"
	case "DISCORD_UDP_MAX":
		return "wssize=4096 disorder=4 tlsrec=2,5,host+1,endhost-5 split=sld,endhost-3 udp=fake urep=10 uttl=2 udplen=32 delay=1"
	case "ROSTELECOM_SPECIAL", "ROSTELECOM_MGTS":
		return "wssize=2048 disorder=10 tlsrec=11,host+1,endhost-5 split=host+1,host+2,host+4,host+8 http=hostcase,domcase udp=fake urep=6 uttl=2 delay=2"
	case "DOMRU_SPECIAL", "DOMRU_TTK":
		return "wssize=4096 disorder=11 tlsrec=12,host+1,endhost-9 split=host+1,midsld http=hostcase udp=fake urep=6 uttl=2 delay=1"
	case "BEELINE_HOME":
		return "disorder=3 ttl=2 tlsrec=4,6,8,host+1,endhost-5 http=hostcase udp=fake urep=6 uttl=2 delay=2"
	case "MOBILE_SAFE", "MOBILE_LTE":
		return "mss=140 tlsrec=2,host+1,midsld,endhost-5 split=host+1,host+3 http=hostcase,domcase udp=fake urep=4 uttl=3 delay=2"
	case "MOBILE_WS":
		return "wssize=4096 tlsrec=1,host+1,sld,midsld,endhost-3 split=host+2,endhost-5 http=hostcase udp=fake urep=4 uttl=3 delay=2"
	case "BYEDPI_TLSREC_SNI", "TLS_REC_SPLIT":
		return "-r1+s -a1"
	default:
		return args
	}
}

func parseRelativeOffset(val string, sniStart, sniEnd, maxLen int) (int, bool) {
	meta := TlsHelloMeta{
		HostStart: sniStart,
		HostEnd:   sniEnd,
		SLDStart:  sniStart,
		SLDEnd:    sniEnd,
		MidSLD:    (sniStart + sniEnd) / 2,
	}
	return parseDesyncPos(val, meta, maxLen)
}

func (s *DpiSocksServer) executeByeDpiDesync(remote net.Conn, payload []byte, strat string, host string) {
	s.applyDpiDesyncWithPort(remote, payload, strat, host, 443)
}

func (s *DpiSocksServer) applyDpiDesync(remote net.Conn, payload []byte, strategy string, host string) {
	s.applyDpiDesyncWithPort(remote, payload, strategy, host, 443)
}

func (s *DpiSocksServer) applyDpiDesyncWithPort(remote net.Conn, payload []byte, strategy string, host string, port int) {
	meta := parseTlsHelloMeta(payload)
	plan := ParseDesyncPlan(strategy)
	effPlan := plan.EffectivePlanForHost(host, meta.SNI, port, s.GetYoutubeWSMode(), s.IsStrictMode())
	s.executeDesyncPlan(remote, payload, effPlan, host, port)
}

type udpFlowState struct {
	conn       *net.UDPConn
	desyncSent bool
}

// handleUdpAssociate handles SOCKS5 UDP ASSOCIATE requests from tun2socks.
// Core v2 upgrades:
//   - Port 443 (QUIC): supports quic=drop (default fast TCP fallback), quic=fake (low-TTL QUIC Initial fakes + udplen), or quic=pass.
//   - Discord Voice / STUN (UDP 19294-19344, 50000-50100, STUN magic): sends low-TTL fake UDP burst before real packet (non-root Android zapret2 UDP desync).
func (s *DpiSocksServer) handleUdpAssociate(client net.Conn) {
	udpListener, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.ParseIP("127.0.0.1"), Port: 0})
	if err != nil {
		_, _ = client.Write([]byte{0x05, 0x01, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
		return
	}
	defer udpListener.Close()

	boundPort := udpListener.LocalAddr().(*net.UDPAddr).Port
	portBytes := make([]byte, 2)
	binary.BigEndian.PutUint16(portBytes, uint16(boundPort))

	reply := []byte{0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, portBytes[0], portBytes[1]}
	if _, err := client.Write(reply); err != nil {
		return
	}

	clientClosed := make(chan struct{})
	go func() {
		buf := make([]byte, 1)
		for {
			if _, err := client.Read(buf); err != nil {
				close(clientClosed)
				_ = udpListener.Close()
				return
			}
		}
	}()

	var remoteMu sync.Mutex
	flows := make(map[string]*udpFlowState)
	defer func() {
		remoteMu.Lock()
		for _, f := range flows {
			_ = f.conn.Close()
		}
		remoteMu.Unlock()
	}()

	buf := make([]byte, 65535)
	for {
		n, srcAddr, err := udpListener.ReadFromUDP(buf)
		if err != nil {
			select {
			case <-clientClosed:
				return
			default:
				return
			}
		}
		if n < 10 || buf[2] != 0 {
			continue
		}

		atyp := buf[3]
		offset := 4
		var dstHost string
		switch atyp {
		case 0x01:
			if n < offset+6 {
				continue
			}
			dstHost = net.IP(buf[offset : offset+4]).String()
			offset += 4
		case 0x03:
			dLen := int(buf[offset])
			offset++
			if n < offset+dLen+2 {
				continue
			}
			dstHost = string(buf[offset : offset+dLen])
			offset += dLen
		case 0x04:
			if n < offset+18 {
				continue
			}
			// Drop IPv6 UDP in IPv4-only tunnel
			continue
		default:
			continue
		}

		dstPort := binary.BigEndian.Uint16(buf[offset : offset+2])
		offset += 2
		data := buf[offset:n]

		isExternal := !isPrivateOrLocalHost(dstHost)
		plan := ParseDesyncPlan(s.GetStrategy())

		// Port 443 QUIC handling
		if dstPort == 443 && isExternal {
			if plan.QuicMode == "drop" {
				s.stats.QuicDropped.Add(1)
				continue
			}
		}

		resolvedHost := dstHost
		if isExternal && net.ParseIP(dstHost) == nil {
			if ip4, rerr := resolveHostIPv4Fast(dstHost); rerr == nil && ip4 != "" {
				resolvedHost = ip4
			}
		}
		destStr := net.JoinHostPort(resolvedHost, strconv.Itoa(int(dstPort)))

		remoteMu.Lock()
		flow, exists := flows[destStr]
		if !exists {
			rAddr, rerr := net.ResolveUDPAddr("udp4", destStr)
			if rerr != nil {
				remoteMu.Unlock()
				continue
			}
			rConn, derr := net.DialUDP("udp4", nil, rAddr)
			if derr != nil {
				remoteMu.Unlock()
				continue
			}
			flow = &udpFlowState{conn: rConn}
			flows[destStr] = flow

			headerCopy := append([]byte(nil), buf[:offset]...)
			cliAddrCopy := &net.UDPAddr{IP: append(net.IP(nil), srcAddr.IP...), Port: srcAddr.Port}

			go func(rc *net.UDPConn, key string, cliAddr *net.UDPAddr, hdr []byte) {
				defer func() {
					_ = rc.Close()
					remoteMu.Lock()
					if cur, ok := flows[key]; ok && cur.conn == rc {
						delete(flows, key)
					}
					remoteMu.Unlock()
				}()
				respBuf := make([]byte, 65535)
				for {
					_ = rc.SetReadDeadline(time.Now().Add(180 * time.Second))
					rn, rerr := rc.Read(respBuf)
					if rerr != nil {
						return
					}
					out := make([]byte, len(hdr)+rn)
					copy(out, hdr)
					copy(out[len(hdr):], respBuf[:rn])
					_, _ = udpListener.WriteToUDP(out, cliAddr)
				}
			}(rConn, destStr, cliAddrCopy, headerCopy)
		}

		rConn := flow.conn
		needDesync := isExternal && !flow.desyncSent
		if needDesync {
			flow.desyncSent = true
		}
		remoteMu.Unlock()

		// Apply non-root Core v2 UDP fake desync on initial packet of QUIC or Discord Voice / STUN flows
		outData := data
		if needDesync {
			if dstPort == 443 && plan.QuicMode == "fake" && isQuicInitial(data) {
				fakeBlob := FakeQuicGoogle
				if plan.QuicBlob == "rutube" {
					fakeBlob = FakeQuicRutube
				}
				sendUdpFakeBurst(rConn, fakeBlob, plan.QuicRepeat, plan.QuicTTL, &s.stats)
				if plan.UdpPadLen > 0 && len(outData)+plan.UdpPadLen <= 1450 {
					padded := make([]byte, len(outData)+plan.UdpPadLen)
					copy(padded, outData)
					outData = padded
				}
			} else if plan.UdpMode == "fake" && dstPort != 53 && isStunOrDiscordVoice(data, dstPort) {
				fakeBlob := FakeDiscordUdp
				if len(data) < 200 {
					fakeBlob = FakeStun
				}
				sendUdpFakeBurst(rConn, fakeBlob, plan.UdpRepeat, plan.UdpTTL, &s.stats)
			}
		}

		_, _ = rConn.Write(outData)
	}
}
