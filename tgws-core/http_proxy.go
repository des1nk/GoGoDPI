package main

import (
	"bufio"
	"bytes"
	"encoding/binary"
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

type prefixedConn struct {
	net.Conn
	prefix []byte
}

func (c *prefixedConn) Read(b []byte) (int, error) {
	if len(c.prefix) > 0 {
		n := copy(b, c.prefix)
		c.prefix = c.prefix[n:]
		return n, nil
	}
	return c.Conn.Read(b)
}

// HttpProxyServer provides a standard HTTP / HTTPS CONNECT proxy server
// fully compatible with Telegram's HTTP proxy protocol and general browsers/apps.
type HttpProxyServer struct {
	addr        string
	listener    net.Listener
	running     bool
	mu          sync.Mutex
	activeConns map[net.Conn]struct{}
	socksServer *DpiSocksServer
}

func NewHttpProxyServer(addr string, socksServer *DpiSocksServer) *HttpProxyServer {
	return &HttpProxyServer{
		addr:        addr,
		socksServer: socksServer,
		activeConns: make(map[net.Conn]struct{}),
	}
}

func (s *HttpProxyServer) isRunning() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.running
}

func (s *HttpProxyServer) Start() error {
	l, err := net.Listen("tcp", s.addr)
	if err != nil {
		return err
	}
	s.mu.Lock()
	s.listener = l
	s.running = true
	s.mu.Unlock()

	log.Printf("[HTTP-PROXY] Telegram & HTTP CONNECT proxy listening on %s", s.addr)
	go s.acceptLoop()
	return nil
}

func (s *HttpProxyServer) Stop() {
	s.mu.Lock()
	defer s.mu.Unlock()
	if !s.running {
		return
	}
	s.running = false
	if s.listener != nil {
		_ = s.listener.Close()
		s.listener = nil
	}
	for c := range s.activeConns {
		_ = c.Close()
	}
	s.activeConns = make(map[net.Conn]struct{})
	log.Printf("[HTTP-PROXY] Stopped and released port %s", s.addr)
}

func (s *HttpProxyServer) acceptLoop() {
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

func (s *HttpProxyServer) HandlePrefixedConnection(conn net.Conn, prefix []byte) {
	pConn := &prefixedConn{Conn: conn, prefix: prefix}
	s.mu.Lock()
	s.activeConns[pConn] = struct{}{}
	s.mu.Unlock()

	go s.handleConnection(pConn)
}

func (s *HttpProxyServer) handleConnection(client net.Conn) {
	defer func() {
		_ = client.Close()
		s.mu.Lock()
		delete(s.activeConns, client)
		s.mu.Unlock()
	}()

	_ = client.SetDeadline(time.Now().Add(12 * time.Second))

	br := bufio.NewReader(client)
	reqLine, err := br.ReadString('\n')
	if err != nil {
		return
	}

	parts := strings.Fields(reqLine)
	if len(parts) < 2 {
		return
	}

	method := strings.ToUpper(parts[0])
	target := parts[1]

	headers := make(http.Header)
	for {
		line, err := br.ReadString('\n')
		if err != nil {
			return
		}
		line = strings.TrimRight(line, "\r\n")
		if line == "" {
			break
		}
		colon := strings.Index(line, ":")
		if colon > 0 {
			key := strings.TrimSpace(line[:colon])
			val := strings.TrimSpace(line[colon+1:])
			headers.Add(key, val)
		}
	}

	if method == "CONNECT" {
		s.handleConnect(client, br, target)
		return
	}

	s.handlePlainHttp(client, br, method, target, parts, headers)
}

func (s *HttpProxyServer) handleConnect(client net.Conn, br *bufio.Reader, target string) {
	host, portStr, err := net.SplitHostPort(target)
	if err != nil {
		host = target
		portStr = "443"
	}
	portNum, _ := strconv.Atoi(portStr)
	destAddr := net.JoinHostPort(host, portStr)

	currStrat := "BYEDPI_DEFAULT"
	strictMode := false
	ytwsMode := 1
	var dialOpts DialTcpOptions
	if s.socksServer != nil {
		currStrat = s.socksServer.GetStrategy()
		strictMode = s.socksServer.IsStrictMode()
		ytwsMode = s.socksServer.GetYoutubeWSMode()
		if !strictMode && !isPrivateOrLocalHost(host) && s.socksServer.hostCache != nil {
			if cached, ok := s.socksServer.hostCache.Get(host); ok {
				currStrat = cached
				s.socksServer.stats.HostCacheHits.Add(1)
			}
		}
		plan := ParseDesyncPlan(currStrat)
		dialOpts = plan.EffectiveDialOptions(host, portNum, ytwsMode)
		if strictMode {
			dialOpts = DialTcpOptions{MSS: plan.MSS, WindowClamp: plan.WindowClamp}
		}
	}

	if tcpClient, ok := client.(*net.TCPConn); ok {
		_ = tcpClient.SetNoDelay(true)
	}

	deferredDeadIp := s.socksServer != nil && !strictMode && !isPrivateOrLocalHost(host) &&
		net.ParseIP(host) != nil && s.socksServer.deadIps != nil && s.socksServer.deadIps.IsDead(host)

	var remote net.Conn
	var initialPayload []byte
	effectiveHost := host

	if deferredDeadIp {
		if _, err := client.Write([]byte("HTTP/1.1 200 Connection Established\r\nProxy-Agent: GoGoDPI-CoreV2\r\n\r\n")); err != nil {
			return
		}
		_ = client.SetDeadline(time.Time{})
		if br.Buffered() > 0 {
			buffered := make([]byte, br.Buffered())
			n, _ := io.ReadFull(br, buffered)
			initialPayload = buffered[:n]
		}
		if len(initialPayload) == 0 {
			firstBuf := make([]byte, 8192)
			_ = client.SetReadDeadline(time.Now().Add(6 * time.Second))
			n, rerr := client.Read(firstBuf)
			_ = client.SetReadDeadline(time.Time{})
			if rerr != nil || n == 0 {
				return
			}
			initialPayload = firstBuf[:n]
		}
		if len(initialPayload) >= 5 && initialPayload[0] == 0x16 && initialPayload[1] == 0x03 {
			recLen := int(binary.BigEndian.Uint16(initialPayload[3:5]))
			totalNeed := 5 + recLen
			if totalNeed > len(initialPayload) && totalNeed <= 16384 {
				rem := make([]byte, totalNeed-len(initialPayload))
				_ = client.SetReadDeadline(time.Now().Add(2 * time.Second))
				if rn, rerr := io.ReadFull(client, rem); rerr == nil && rn > 0 {
					initialPayload = append(initialPayload, rem[:rn]...)
				}
				_ = client.SetReadDeadline(time.Time{})
			}
		}

		dialTarget := host
		if meta := parseTlsHelloMeta(initialPayload); meta.SNI != "" {
			if rep := s.socksServer.resolveHealthyReplacementIp(meta.SNI, host); rep != "" && rep != host {
				dialTarget = rep
				s.socksServer.stats.DeadIpBypassed.Add(1)
				log.Printf("[CoreV2] HTTP Dead-IP bypass sni=%s dead=%s -> healthy=%s", meta.SNI, host, rep)
			}
		}

		remote, err = dialTcp4WithOptions(dialTarget, portStr, 5*time.Second, dialOpts)
		if err != nil && dialTarget != host {
			s.socksServer.healthyIps.DeleteIfIp(dialTarget)
			dialTarget = host
			remote, err = dialTcp4WithOptions(host, portStr, 5*time.Second, dialOpts)
		}
		if err != nil {
			log.Printf("[HTTP-PROXY] Deferred connect to %s (orig %s) failed: %v", dialTarget, destAddr, err)
			return
		}
		effectiveHost = dialTarget
	} else {
		dialTarget := host
		if s.socksServer != nil && !strictMode && !isPrivateOrLocalHost(host) && net.ParseIP(host) == nil && s.socksServer.healthyIps != nil {
			if hip, ok := s.socksServer.healthyIps.Get(host); ok && !s.socksServer.deadIps.IsDead(hip) {
				dialTarget = hip
			}
		}

		remote, err = dialTcp4WithOptions(dialTarget, portStr, 8*time.Second, dialOpts)
		if err != nil && dialTarget != host {
			if s.socksServer != nil && s.socksServer.healthyIps != nil {
				s.socksServer.healthyIps.DeleteIfIp(dialTarget)
			}
			dialTarget = host
			remote, err = dialTcp4WithOptions(host, portStr, 8*time.Second, dialOpts)
		}
		if err != nil {
			log.Printf("[HTTP-PROXY] Connect to %s failed: %v", destAddr, err)
			_, _ = client.Write([]byte("HTTP/1.1 502 Bad Gateway\r\nProxy-Agent: GoGoDPI-CoreV2\r\n\r\n"))
			return
		}
		effectiveHost = extractRemoteIpOrHost(remote, dialTarget)

		if _, err := client.Write([]byte("HTTP/1.1 200 Connection Established\r\nProxy-Agent: GoGoDPI-CoreV2\r\n\r\n")); err != nil {
			_ = remote.Close()
			return
		}

		_ = client.SetDeadline(time.Time{})
		_ = remote.SetDeadline(time.Time{})

		if br.Buffered() > 0 {
			buffered := make([]byte, br.Buffered())
			n, _ := io.ReadFull(br, buffered)
			initialPayload = buffered[:n]
		}
		if len(initialPayload) == 0 {
			firstBuf := make([]byte, 8192)
			_ = client.SetReadDeadline(time.Now().Add(6 * time.Second))
			n, rerr := client.Read(firstBuf)
			_ = client.SetReadDeadline(time.Time{})
			if rerr != nil || n == 0 {
				_ = remote.Close()
				return
			}
			initialPayload = firstBuf[:n]
		}

		// Ensure full TLS ClientHello record is assembled before desync
		if len(initialPayload) >= 5 && initialPayload[0] == 0x16 && initialPayload[1] == 0x03 {
			recLen := int(binary.BigEndian.Uint16(initialPayload[3:5]))
			totalNeed := 5 + recLen
			if totalNeed > len(initialPayload) && totalNeed <= 16384 {
				rem := make([]byte, totalNeed-len(initialPayload))
				_ = client.SetReadDeadline(time.Now().Add(2 * time.Second))
				if rn, rerr := io.ReadFull(client, rem); rerr == nil && rn > 0 {
					initialPayload = append(initialPayload, rem[:rn]...)
				}
				_ = client.SetReadDeadline(time.Time{})
			}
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

	isTls := len(initialPayload) >= 5 && initialPayload[0] == 0x16 && initialPayload[1] == 0x03

	if s.socksServer != nil {
		s.socksServer.applyProtocolDesync(remote, initialPayload, currStrat, effectiveHost, portNum)
		if isTls && !strictMode && !isPrivateOrLocalHost(host) {
			cacheHost := host
			if meta := parseTlsHelloMeta(initialPayload); meta.SNI != "" {
				cacheHost = meta.SNI
			}
			newRemote, firstBytes, ok := s.socksServer.waitServerHelloOrRecover(
				remote, initialPayload, currStrat, effectiveHost, cacheHost, portStr, portNum, dialOpts.WindowClamp > 0, ytwsMode,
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
		}
	} else {
		_, _ = remote.Write(initialPayload)
	}

	s.relayConns(client, remote)
}

func (s *HttpProxyServer) handlePlainHttp(
	client net.Conn,
	br *bufio.Reader,
	method string,
	target string,
	reqParts []string,
	headers http.Header,
) {
	host := headers.Get("Host")
	portStr := "80"
	if host == "" {
		trimmed := strings.TrimPrefix(target, "http://")
		slashIdx := strings.Index(trimmed, "/")
		if slashIdx > 0 {
			host = trimmed[:slashIdx]
		} else {
			host = trimmed
		}
	}

	if strings.Contains(host, ":") {
		h, p, err := net.SplitHostPort(host)
		if err == nil {
			host = h
			portStr = p
		}
	}

	destAddr := net.JoinHostPort(host, portStr)
	remote, err := dialTcp4Smart(host, portStr, 8*time.Second)
	if err != nil {
		log.Printf("[HTTP-PROXY] Plain HTTP connect to %s failed: %v", destAddr, err)
		_, _ = client.Write([]byte("HTTP/1.1 502 Bad Gateway\r\n\r\n"))
		return
	}
	defer remote.Close()

	if tcpRemote, ok := remote.(*net.TCPConn); ok {
		_ = tcpRemote.SetNoDelay(true)
	}

	path := target
	if strings.HasPrefix(target, "http://") {
		trimmed := strings.TrimPrefix(target, "http://")
		slashIdx := strings.Index(trimmed, "/")
		if slashIdx >= 0 {
			path = trimmed[slashIdx:]
		} else {
			path = "/"
		}
	}
	proto := "HTTP/1.1"
	if len(reqParts) >= 3 {
		proto = reqParts[2]
	}

	var reqBuf bytes.Buffer
	reqBuf.WriteString(fmt.Sprintf("%s %s %s\r\n", method, path, proto))
	for k, vv := range headers {
		if strings.EqualFold(k, "Proxy-Connection") {
			k = "Connection"
		}
		for _, v := range vv {
			reqBuf.WriteString(fmt.Sprintf("%s: %s\r\n", k, v))
		}
	}
	reqBuf.WriteString("\r\n")

	payload := reqBuf.Bytes()
	if !isPrivateOrLocalHost(host) && len(payload) >= 3 {
		plan := DesyncPlan{DelayMs: 2}
		if s.socksServer != nil {
			plan = ParseDesyncPlan(s.socksServer.GetStrategy())
			s.socksServer.stats.HttpDesynced.Add(1)
		}
		mutated := mutateHttpPayload(payload, plan)
		_, _ = remote.Write(mutated[:1])
		time.Sleep(time.Duration(plan.DelayMs) * time.Millisecond)
		_, _ = remote.Write(mutated[1:])
	} else {
		_, _ = remote.Write(payload)
	}

	_ = client.SetDeadline(time.Time{})
	_ = remote.SetDeadline(time.Time{})

	// Forward any buffered body bytes in br before streaming raw client
	if br.Buffered() > 0 {
		buffered := make([]byte, br.Buffered())
		if n, _ := io.ReadFull(br, buffered); n > 0 {
			_, _ = remote.Write(buffered[:n])
		}
	}

	s.relayConns(client, remote)
}

func (s *HttpProxyServer) relayConns(client net.Conn, remote net.Conn) {
	relayBidirectional(client, remote)
}
