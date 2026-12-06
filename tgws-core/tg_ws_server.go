package main

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"crypto/sha256"
	"crypto/tls"
	"encoding/binary"
	"encoding/hex"
	"fmt"
	"io"
	"log"
	mrand "math/rand"
	"net"
	"net/http"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/gorilla/websocket"
)

// Standard Telegram MTProto Obfuscated2 + WebSocket Relay Constants
const (
	HandshakeLen = 64
	SkipLen      = 8
	PrekeyLen    = 32
	KeyLen       = 32
	IvLen        = 16
	ProtoTagPos  = 56
	DcIdxPos     = 60

	ProtoTagAbridged           = 0xefefefef
	ProtoTagIntermediate       = 0xeeeeeeee
	ProtoTagPaddedIntermediate = 0xdddddddd

	DefaultTgWsSecretHex = "dd00000000000000000000000000000000"

	wsPoolSizePerBucket = 4
	wsPoolMaxAge        = 110 * time.Second
	cfCooldownDuration  = 30 * time.Second
	maxMtprotoPacketLen = 16 * 1024 * 1024
)

// Official direct WebSocket edge redirects supported by Telegram kws gateways.
var tgDirectWsRedirects = map[int]string{
	2: "149.154.167.220",
	4: "149.154.167.220",
}

// Official Telegram direct MTProto TCP IPv4 endpoints (Tier 3 fallback).
var tgTcpDefaultIps = map[int]string{
	1:   "149.154.175.50",
	2:   "149.154.167.51",
	3:   "149.154.175.100",
	4:   "149.154.167.91",
	5:   "149.154.171.5",
	203: "91.105.192.100",
}

var tgTcpTestIps = map[int]string{
	1: "149.154.175.10",
	2: "149.154.167.40",
	3: "149.154.175.117",
}

var encodedCfProxyDomains = []string{
	"virkgj.com",
	"vmmzovy.com",
	"mkuosckvso.com",
	"zaewayzmplad.com",
	"twdmbzcm.com",
	"awzwsldi.com",
	"clngqrflngqin.com",
	"tjacxbqtj.com",
	"bxaxtxmrw.com",
	"dmohrsgmohcrwb.com",
	"vwbmtmoi.com",
	"khgrre.com",
	"ulihssf.com",
	"tmhqsdqmfpmk.com",
	"xwuwoqbm.com",
	"orgcnunpj.com",
	"zhkuldz.com",
	"zypoljnslxa.com",
	"efabnxaowuzs.com",
	"zaftuzsftqdq.com",
}

func decodeCfProxyDomain(s string) string {
	if !strings.HasSuffix(s, ".com") {
		return s
	}
	p := s[:len(s)-4]
	n := 0
	for i := 0; i < len(p); i++ {
		c := p[i]
		if (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') {
			n++
		}
	}
	var b strings.Builder
	b.Grow(len(p) + 6)
	for i := 0; i < len(p); i++ {
		c := p[i]
		if c >= 'a' && c <= 'z' {
			shifted := (int(c-'a') - n) % 26
			if shifted < 0 {
				shifted += 26
			}
			b.WriteByte(byte('a' + shifted))
		} else if c >= 'A' && c <= 'Z' {
			shifted := (int(c-'A') - n) % 26
			if shifted < 0 {
				shifted += 26
			}
			b.WriteByte(byte('A' + shifted))
		} else {
			b.WriteByte(c)
		}
	}
	b.WriteString(".co.uk")
	return b.String()
}

var defaultCfProxyDomains = func() []string {
	out := make([]string, 0, len(encodedCfProxyDomains))
	for _, enc := range encodedCfProxyDomains {
		out = append(out, decodeCfProxyDomain(enc))
	}
	return out
}()

type wsPoolKey struct {
	dc       int
	isMedia  bool
	isTestDc bool
}

type wsPoolEntry struct {
	conn      *websocket.Conn
	createdAt time.Time
	route     string
}

// tlsSplitConn wraps a raw TCP connection and splits ONLY the initial TLS ClientHello
// across RFC-valid TLS records (breaking SNI inspection on DPI) before passing all
// subsequent WebSocket frames through at full wire speed.
type tlsSplitConn struct {
	net.Conn
	didFirst bool
}

func (c *tlsSplitConn) Write(p []byte) (int, error) {
	if !c.didFirst {
		c.didFirst = true
		if len(p) >= 43 && p[0] == 0x16 && p[1] == 0x03 && p[5] == 0x01 {
			meta := parseTlsHelloMeta(p)
			cuts := make([]int, 0, 4)
			if meta.HostStart > 5 {
				cuts = append(cuts, meta.HostStart-4)
			}
			if meta.MidSLD > 5 {
				cuts = append(cuts, meta.MidSLD-5)
			}
			if len(cuts) == 0 {
				cuts = append(cuts, 2, 16)
			}
			records := splitTlsRecordsMultiWithVer(p, cuts, 0)
			if len(records) > 1 {
				for idx, rec := range records {
					if _, err := c.Conn.Write(rec); err != nil {
						return 0, err
					}
					if idx < len(records)-1 {
						time.Sleep(1 * time.Millisecond)
					}
				}
				return len(p), nil
			}
		}
	}
	return c.Conn.Write(p)
}

// TgWsServer implements a local MTProto-over-WebSocket proxy bridging Telegram clients
// across Direct WS, Domain Fronting, Cloudflare Proxy (TLS + HTTP), and direct TCP fallback.
type TgWsServer struct {
	port             int
	secret           []byte
	listener         net.Listener
	running          bool
	stopCh           chan struct{}
	mu               sync.Mutex
	activeConns      map[net.Conn]struct{}
	activeWs         map[*websocket.Conn]struct{}
	wsPool           map[wsPoolKey][]wsPoolEntry
	wsRefilling      map[wsPoolKey]bool
	tryFrontingFirst bool
	cfProxyDomains   []string
	cfDcDomain       map[int]string
	cfCooldown       map[string]time.Time
	cfTlsWins        int
	cfHttpWins       int
	tcpCooldown      map[string]time.Time
	tcpFailures      map[string]int
	totalConns       atomic.Int64
	wsDirectConns    atomic.Int64
	cfFallbackConns  atomic.Int64
	tcpFallbackConns atomic.Int64
}

// TgWsStatsSnapshot holds live MTProto proxy telemetry counters.
type TgWsStatsSnapshot struct {
	ActiveConns      int   `json:"tg_active_conns"`
	TotalConns       int64 `json:"tg_total_conns"`
	WsDirectConns    int64 `json:"tg_ws_direct"`
	CfFallbackConns  int64 `json:"tg_cf_fallback"`
	TcpFallbackConns int64 `json:"tg_tcp_fallback"`
	PoolReady        int   `json:"tg_pool_ready"`
}

// StatsSnapshot returns a thread-safe snapshot of MTProto proxy counters and warm WS pool size.
func (s *TgWsServer) StatsSnapshot() TgWsStatsSnapshot {
	s.mu.Lock()
	active := len(s.activeConns)
	poolReady := 0
	for _, entries := range s.wsPool {
		poolReady += len(entries)
	}
	s.mu.Unlock()
	return TgWsStatsSnapshot{
		ActiveConns:      active,
		TotalConns:       s.totalConns.Load(),
		WsDirectConns:    s.wsDirectConns.Load(),
		CfFallbackConns:  s.cfFallbackConns.Load(),
		TcpFallbackConns: s.tcpFallbackConns.Load(),
		PoolReady:        poolReady,
	}
}

// NewTgWsServer creates a new MTProto WebSocket proxy server.
func NewTgWsServer(port int, secretHex string) *TgWsServer {
	cleaned := strings.ToLower(strings.TrimSpace(secretHex))
	if cleaned == "" {
		cleaned = DefaultTgWsSecretHex
	}

	rawHex := cleaned
	if len(rawHex) == 34 && (strings.HasPrefix(rawHex, "dd") || strings.HasPrefix(rawHex, "ee")) {
		rawHex = rawHex[2:]
	}
	sec, err := hex.DecodeString(rawHex)
	if err != nil || len(sec) != 16 {
		sec = make([]byte, 16)
	}

	domainsCopy := append([]string(nil), defaultCfProxyDomains...)
	rng := mrand.New(mrand.NewSource(time.Now().UnixNano()))
	rng.Shuffle(len(domainsCopy), func(i, j int) {
		domainsCopy[i], domainsCopy[j] = domainsCopy[j], domainsCopy[i]
	})

	return &TgWsServer{
		port:           port,
		secret:         sec,
		activeConns:    make(map[net.Conn]struct{}),
		activeWs:       make(map[*websocket.Conn]struct{}),
		wsPool:         make(map[wsPoolKey][]wsPoolEntry),
		wsRefilling:    make(map[wsPoolKey]bool),
		cfProxyDomains: domainsCopy,
		cfDcDomain:     make(map[int]string),
		cfCooldown:     make(map[string]time.Time),
		tcpCooldown:    make(map[string]time.Time),
		tcpFailures:    make(map[string]int),
	}
}

// Start begins listening on 0.0.0.0:port or custom addr if provided.
func (s *TgWsServer) Start(addrs ...string) error {
	addr := fmt.Sprintf("0.0.0.0:%d", s.port)
	if len(addrs) > 0 && addrs[0] != "" {
		addr = addrs[0]
	}
	return s.StartAddr(addr)
}

// StartAddr begins listening on a custom address (e.g. 127.0.0.1:1443).
func (s *TgWsServer) StartAddr(addr string) error {
	s.mu.Lock()
	if s.running {
		s.mu.Unlock()
		return nil
	}

	l, err := net.Listen("tcp", addr)
	if err != nil {
		s.mu.Unlock()
		return fmt.Errorf("failed to bind tg-ws server on %s: %w", addr, err)
	}

	s.listener = l
	s.running = true
	stopCh := make(chan struct{})
	s.stopCh = stopCh
	s.mu.Unlock()

	log.Printf("[TG-WS] MTProto WebSocket Proxy listening on %s", addr)

	go s.acceptLoop()
	go s.warmupWsPool(stopCh)
	go s.poolMaintainerLoop(stopCh)
	return nil
}

// Stop gracefully shuts down the server, background pool goroutines, and all connections.
func (s *TgWsServer) Stop() {
	s.mu.Lock()
	if !s.running {
		s.mu.Unlock()
		return
	}
	s.running = false
	if s.stopCh != nil {
		close(s.stopCh)
		s.stopCh = nil
	}
	if s.listener != nil {
		_ = s.listener.Close()
		s.listener = nil
	}
	for c := range s.activeConns {
		_ = c.Close()
	}
	for ws := range s.activeWs {
		_ = ws.Close()
	}
	for _, entries := range s.wsPool {
		for _, entry := range entries {
			_ = entry.conn.Close()
		}
	}
	s.activeConns = make(map[net.Conn]struct{})
	s.activeWs = make(map[*websocket.Conn]struct{})
	s.wsPool = make(map[wsPoolKey][]wsPoolEntry)
	s.wsRefilling = make(map[wsPoolKey]bool)
	s.cfDcDomain = make(map[int]string)
	s.cfCooldown = make(map[string]time.Time)
	s.tcpCooldown = make(map[string]time.Time)
	s.tcpFailures = make(map[string]int)
	s.mu.Unlock()

	log.Println("[TG-WS] MTProto WebSocket Proxy stopped")
}

func (s *TgWsServer) acceptLoop() {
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
			s.mu.Lock()
			stillRunning := s.running
			s.mu.Unlock()
			if !stillRunning {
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

// HandlePrefixedConnection handles a connection where prefix bytes were already read.
func (s *TgWsServer) HandlePrefixedConnection(conn net.Conn, prefix []byte) {
	s.mu.Lock()
	s.activeConns[conn] = struct{}{}
	s.mu.Unlock()

	go s.handleConnectionWithPrefix(conn, prefix)
}

func (s *TgWsServer) handleConnection(client net.Conn) {
	s.handleConnectionWithPrefix(client, nil)
}

func parseTelegramDc(rawDc int16) (dc int, isMedia bool, isTestDc bool) {
	isMedia = rawDc < 0
	dc = int(rawDc)
	if dc < 0 {
		dc = -dc
	}
	if dc >= 10000 {
		isTestDc = true
		dc -= 10000
	}
	if dc != 203 && (dc < 1 || dc > 5) {
		dc = 2
	}
	return dc, isMedia, isTestDc
}

func normalizeTelegramDc(rawDc int16) int {
	dc, _, _ := parseTelegramDc(rawDc)
	return dc
}

func wsDomainsForDc(dc int, isMedia bool) []string {
	if dc == 203 {
		dc = 2
	}
	if !isMedia {
		return []string{fmt.Sprintf("kws%d.web.telegram.org", dc)}
	}
	return []string{
		fmt.Sprintf("kws%d-1.web.telegram.org", dc),
		fmt.Sprintf("kws%d.web.telegram.org", dc),
	}
}

func (s *TgWsServer) handleConnectionWithPrefix(client net.Conn, prefix []byte) {
	started := time.Now()
	defer func() {
		_ = client.Close()
		s.mu.Lock()
		delete(s.activeConns, client)
		s.mu.Unlock()
	}()

	_ = client.SetDeadline(time.Now().Add(12 * time.Second))

	handshake := make([]byte, HandshakeLen)
	copied := 0
	if len(prefix) > 0 {
		copied = copy(handshake, prefix)
	}
	if copied < HandshakeLen {
		if _, err := io.ReadFull(client, handshake[copied:]); err != nil {
			return
		}
	}

	matchedSecret := s.secret
	rawDc, protoTag, cltDecPrekeyIv, ok := s.tryHandshake(handshake, s.secret)
	if !ok {
		matchedSecret = []byte{}
		rawDc, protoTag, cltDecPrekeyIv, ok = s.tryHandshake(handshake, matchedSecret)
		if !ok {
			log.Printf("[TG-WS] Invalid MTProto handshake from %s", client.RemoteAddr())
			return
		}
	}

	_ = client.SetDeadline(time.Time{})
	s.totalConns.Add(1)

	dc, isMedia, isTestDc := parseTelegramDc(rawDc)
	relayDcIdx := int16(dc)
	if isMedia {
		relayDcIdx = -relayDcIdx
	}

	mediaTag := ""
	if isMedia {
		mediaTag = " media"
	}
	testTag := ""
	if isTestDc {
		testTag = " test"
	}

	cltDecryptor, cltEncryptor := s.buildClientCrypto(cltDecPrekeyIv, matchedSecret)
	relayInit, tgEncryptor, tgDecryptor := s.generateRelayInit(protoTag, relayDcIdx)

	if tc, ok := client.(*net.TCPConn); ok {
		_ = tc.SetKeepAlive(true)
		_ = tc.SetKeepAlivePeriod(30 * time.Second)
		_ = tc.SetNoDelay(true)
	}

	// Tier 1: Direct WebSocket Pool / Direct WS / Domain Fronting
	wsConn, route := s.connectDirectWs(dc, isMedia, isTestDc)
	if wsConn != nil {
		if err := wsConn.WriteMessage(websocket.BinaryMessage, relayInit); err == nil {
			s.wsDirectConns.Add(1)
			s.bridgeWsSession(client, wsConn, route, dc, mediaTag+testTag, protoTag, cltDecryptor, cltEncryptor, tgEncryptor, tgDecryptor, started)
			return
		}
		_ = wsConn.Close()
	}

	// Tier 2: Cloudflare Proxy Fallback (TLS :443 + HTTP :80) for DC1-5 and DC203
	if !isTestDc {
		cfWs, cfRoute, err := s.connectCfWsFallback(dc)
		if err == nil && cfWs != nil {
			if err := cfWs.WriteMessage(websocket.BinaryMessage, relayInit); err == nil {
				s.cfFallbackConns.Add(1)
				s.bridgeWsSession(client, cfWs, cfRoute, dc, mediaTag+testTag, protoTag, cltDecryptor, cltEncryptor, tgEncryptor, tgDecryptor, started)
				return
			}
			_ = cfWs.Close()
		}
	}

	// Tier 3: Direct TCP Obfuscated2 Fallback
	tcpConn, err := s.connectTcpFallback(dc, isTestDc, relayInit)
	if err == nil && tcpConn != nil {
		s.tcpFallbackConns.Add(1)
		s.bridgeTcpSession(client, tcpConn, dc, mediaTag+testTag, cltDecryptor, cltEncryptor, tgEncryptor, tgDecryptor, started)
		return
	}

	log.Printf("[TG-WS] All routes failed for %s -> DC%d%s%s (%v)", client.RemoteAddr(), dc, mediaTag, testTag, err)
}

func (s *TgWsServer) bridgeWsSession(
	client net.Conn,
	wsConn *websocket.Conn,
	route string,
	dc int,
	tag string,
	protoTag uint32,
	cltDecryptor, cltEncryptor, tgEncryptor, tgDecryptor cipher.Stream,
	started time.Time,
) {
	s.mu.Lock()
	s.activeWs[wsConn] = struct{}{}
	s.mu.Unlock()
	defer func() {
		_ = wsConn.Close()
		s.mu.Lock()
		delete(s.activeWs, wsConn)
		s.mu.Unlock()
	}()

	if tc, ok := wsConn.UnderlyingConn().(*net.TCPConn); ok {
		_ = tc.SetKeepAlive(true)
		_ = tc.SetKeepAlivePeriod(30 * time.Second)
		_ = tc.SetNoDelay(true)
	}
	wsConn.SetReadLimit(64 * 1024 * 1024)

	log.Printf("[TG-WS] Relay active %s <-> DC%d%s via %s (proto=0x%08x)", client.RemoteAddr(), dc, tag, route, protoTag)

	var upBytes, downBytes int64
	errChan := make(chan error, 2)

	// Client TCP -> Decrypt -> MsgSplitter -> Encrypt -> WebSocket Binary Frame
	go func() {
		buf := make([]byte, 131072)
		splitter := NewMsgSplitter(protoTag)
		for {
			n, err := client.Read(buf)
			if err != nil {
				if tail := splitter.Flush(); len(tail) > 0 {
					tgEncryptor.XORKeyStream(tail, tail)
					_ = wsConn.WriteMessage(websocket.BinaryMessage, tail)
				}
				errChan <- err
				return
			}
			upBytes += int64(n)
			chunk := make([]byte, n)
			cltDecryptor.XORKeyStream(chunk, buf[:n])
			packets := splitter.Feed(chunk)
			for _, pkt := range packets {
				tgEncryptor.XORKeyStream(pkt, pkt)
				if err := wsConn.WriteMessage(websocket.BinaryMessage, pkt); err != nil {
					errChan <- err
					return
				}
			}
		}
	}()

	// WebSocket Binary Frame -> Decrypt -> Encrypt -> Client TCP
	go func() {
		for {
			msgType, data, err := wsConn.ReadMessage()
			if err != nil {
				errChan <- err
				return
			}
			if msgType == websocket.BinaryMessage && len(data) > 0 {
				downBytes += int64(len(data))
				tgDecryptor.XORKeyStream(data, data)
				cltEncryptor.XORKeyStream(data, data)
				if _, err := client.Write(data); err != nil {
					errChan <- err
					return
				}
			}
		}
	}()

	<-errChan
	log.Printf("[TG-WS] Session closed %s <-> DC%d%s (%s): ^%dB v%dB in %s",
		client.RemoteAddr(), dc, tag, route, upBytes, downBytes, time.Since(started).Round(time.Millisecond))
}

func (s *TgWsServer) bridgeTcpSession(
	client net.Conn,
	remote net.Conn,
	dc int,
	tag string,
	cltDecryptor, cltEncryptor, tgEncryptor, tgDecryptor cipher.Stream,
	started time.Time,
) {
	defer func() {
		_ = remote.Close()
		s.mu.Lock()
		delete(s.activeConns, remote)
		s.mu.Unlock()
	}()

	s.mu.Lock()
	s.activeConns[remote] = struct{}{}
	s.mu.Unlock()

	log.Printf("[TG-WS] Relay active %s <-> DC%d%s via tcp-fallback", client.RemoteAddr(), dc, tag)

	var upBytes, downBytes int64
	errChan := make(chan error, 2)

	go func() {
		buf := make([]byte, 65536)
		for {
			n, err := client.Read(buf)
			if n > 0 {
				upBytes += int64(n)
				chunk := make([]byte, n)
				cltDecryptor.XORKeyStream(chunk, buf[:n])
				tgEncryptor.XORKeyStream(chunk, chunk)
				if _, wErr := remote.Write(chunk); wErr != nil {
					errChan <- wErr
					return
				}
			}
			if err != nil {
				errChan <- err
				return
			}
		}
	}()

	go func() {
		buf := make([]byte, 65536)
		for {
			n, err := remote.Read(buf)
			if n > 0 {
				downBytes += int64(n)
				chunk := make([]byte, n)
				tgDecryptor.XORKeyStream(chunk, buf[:n])
				cltEncryptor.XORKeyStream(chunk, chunk)
				if _, wErr := client.Write(chunk); wErr != nil {
					errChan <- wErr
					return
				}
			}
			if err != nil {
				errChan <- err
				return
			}
		}
	}()

	<-errChan
	log.Printf("[TG-WS] Session closed %s <-> DC%d%s (tcp-fallback): ^%dB v%dB in %s",
		client.RemoteAddr(), dc, tag, upBytes, downBytes, time.Since(started).Round(time.Millisecond))
}

func (s *TgWsServer) connectDirectWs(dc int, isMedia, isTestDc bool) (*websocket.Conn, string) {
	targetIp, ok := tgDirectWsRedirects[dc]
	if !ok || targetIp == "" {
		return nil, ""
	}

	key := wsPoolKey{dc: dc, isMedia: isMedia, isTestDc: isTestDc}
	now := time.Now()

	// Pop pre-warmed WS from pool
	s.mu.Lock()
	bucket := s.wsPool[key]
	var popped *wsPoolEntry
	for len(bucket) > 0 {
		entry := bucket[0]
		bucket = bucket[1:]
		if now.Sub(entry.createdAt) < wsPoolMaxAge {
			e := entry
			popped = &e
			break
		}
		_ = entry.conn.Close()
	}
	s.wsPool[key] = bucket
	s.mu.Unlock()

	if popped != nil {
		s.triggerPoolRefill(key)
		return popped.conn, "ws-pool(" + popped.route + ")"
	}

	s.triggerPoolRefill(key)

	// Fast on-demand direct WS connect before moving to CF fallback
	return s.dialDirectWsBucket(key, 3200*time.Millisecond)
}

func (s *TgWsServer) warmupWsPool(stopCh chan struct{}) {
	keys := []wsPoolKey{
		{dc: 2, isMedia: false, isTestDc: false},
		{dc: 4, isMedia: false, isTestDc: false},
		{dc: 2, isMedia: true, isTestDc: false},
		{dc: 4, isMedia: true, isTestDc: false},
	}
	for _, key := range keys {
		select {
		case <-stopCh:
			return
		default:
		}
		s.triggerPoolRefill(key)
	}
}

func (s *TgWsServer) poolMaintainerLoop(stopCh chan struct{}) {
	ticker := time.NewTicker(20 * time.Second)
	defer ticker.Stop()
	for {
		select {
		case <-stopCh:
			return
		case <-ticker.C:
			s.mu.Lock()
			if !s.running {
				s.mu.Unlock()
				return
			}
			now := time.Now()
			var refillKeys []wsPoolKey
			for key, entries := range s.wsPool {
				kept := entries[:0]
				for _, entry := range entries {
					if now.Sub(entry.createdAt) < wsPoolMaxAge {
						kept = append(kept, entry)
					} else {
						_ = entry.conn.Close()
					}
				}
				s.wsPool[key] = kept
				if len(kept) < wsPoolSizePerBucket {
					refillKeys = append(refillKeys, key)
				}
			}
			s.mu.Unlock()
			for _, k := range refillKeys {
				s.triggerPoolRefill(k)
			}
		}
	}
}

func (s *TgWsServer) triggerPoolRefill(key wsPoolKey) {
	if _, ok := tgDirectWsRedirects[key.dc]; !ok {
		return
	}
	s.mu.Lock()
	if !s.running || s.wsRefilling[key] || len(s.wsPool[key]) >= wsPoolSizePerBucket {
		s.mu.Unlock()
		return
	}
	s.wsRefilling[key] = true
	needed := wsPoolSizePerBucket - len(s.wsPool[key])
	stopCh := s.stopCh
	s.mu.Unlock()

	go func() {
		defer func() {
			s.mu.Lock()
			delete(s.wsRefilling, key)
			s.mu.Unlock()
		}()

		var wg sync.WaitGroup
		for i := 0; i < needed; i++ {
			wg.Add(1)
			go func() {
				defer wg.Done()
				select {
				case <-stopCh:
					return
				default:
				}
				conn, route := s.dialDirectWsBucket(key, 4000*time.Millisecond)
				if conn == nil {
					return
				}
				s.mu.Lock()
				if !s.running || len(s.wsPool[key]) >= wsPoolSizePerBucket {
					s.mu.Unlock()
					_ = conn.Close()
					return
				}
				s.wsPool[key] = append(s.wsPool[key], wsPoolEntry{
					conn:      conn,
					createdAt: time.Now(),
					route:     route,
				})
				s.mu.Unlock()
			}()
		}
		wg.Wait()
	}()
}

func (s *TgWsServer) dialDirectWsBucket(key wsPoolKey, timeout time.Duration) (*websocket.Conn, string) {
	targetIp, ok := tgDirectWsRedirects[key.dc]
	if !ok || targetIp == "" {
		return nil, ""
	}
	domains := wsDomainsForDc(key.dc, key.isMedia)
	path := "/apiws"
	if key.isTestDc {
		path = "/apiws_test"
	}

	s.mu.Lock()
	frontingFirst := s.tryFrontingFirst
	s.mu.Unlock()

	type dialAttempt struct {
		fronted bool
		split   bool
		route   string
	}
	var order []dialAttempt
	if frontingFirst {
		order = []dialAttempt{
			{fronted: true, split: false, route: "ws-fronting"},
			{fronted: false, split: false, route: "ws-direct"},
			{fronted: false, split: true, route: "ws-split"},
		}
	} else {
		order = []dialAttempt{
			{fronted: false, split: false, route: "ws-direct"},
			{fronted: true, split: false, route: "ws-fronting"},
			{fronted: false, split: true, route: "ws-split"},
		}
	}

	for _, domain := range domains {
		for _, att := range order {
			sniOverride := ""
			if att.fronted {
				sniOverride = "sprinthost.ru"
			}
			conn, err := dialRawTelegramWs(domain, targetIp, sniOverride, path, true, att.split, timeout)
			if err == nil && conn != nil {
				s.mu.Lock()
				s.tryFrontingFirst = att.fronted
				s.mu.Unlock()
				return conn, att.route
			}
		}
	}
	return nil, ""
}

func (s *TgWsServer) connectCfWsFallback(dc int) (*websocket.Conn, string, error) {
	s.mu.Lock()
	sticky := s.cfDcDomain[dc]
	prefersTls := s.cfTlsWins >= s.cfHttpWins
	domains := make([]string, 0, len(s.cfProxyDomains))
	if sticky != "" {
		domains = append(domains, sticky)
	}
	for _, d := range s.cfProxyDomains {
		if d != sticky {
			domains = append(domains, d)
		}
	}
	s.mu.Unlock()

	var lastErr error
	attempts := 0
	const maxAttempts = 6

	for _, baseDomain := range domains {
		host := fmt.Sprintf("kws%d.%s", dc, baseDomain)
		modes := []bool{prefersTls, !prefersTls}

		for _, useTls := range modes {
			if attempts >= maxAttempts {
				return nil, "", fmt.Errorf("cloudflare fallback exhausted (%d attempts): %w", attempts, lastErr)
			}

			coolKey := fmt.Sprintf("%s|%v", baseDomain, useTls)
			s.mu.Lock()
			coolUntil, inCool := s.cfCooldown[coolKey]
			s.mu.Unlock()
			if inCool && time.Now().Before(coolUntil) {
				continue
			}

			attempts++
			timeout := 2500 * time.Millisecond
			if !useTls {
				timeout = 3000 * time.Millisecond
			}

			conn, err := dialRawTelegramWs(host, "", "", "/apiws", useTls, false, timeout)
			if err == nil && conn != nil {
				route := "cf-http"
				s.mu.Lock()
				if useTls {
					route = "cf-tls"
					s.cfTlsWins++
				} else {
					s.cfHttpWins++
				}
				s.cfDcDomain[dc] = baseDomain
				delete(s.cfCooldown, coolKey)
				s.mu.Unlock()
				return conn, route, nil
			}

			lastErr = err
			if isTimeoutError(err) {
				s.mu.Lock()
				s.cfCooldown[coolKey] = time.Now().Add(cfCooldownDuration)
				s.mu.Unlock()
			}
		}
	}

	if lastErr == nil {
		lastErr = fmt.Errorf("all cloudflare endpoints unavailable or cooling down for DC%d", dc)
	}
	return nil, "", lastErr
}

func (s *TgWsServer) connectTcpFallback(dc int, isTestDc bool, relayInit []byte) (net.Conn, error) {
	ip := tgTcpDefaultIps[dc]
	if isTestDc {
		ip = tgTcpTestIps[dc]
	}
	if ip == "" {
		return nil, fmt.Errorf("no direct TCP endpoint for DC%d (test=%v)", dc, isTestDc)
	}

	s.mu.Lock()
	retryAfter, hasBackoff := s.tcpCooldown[ip]
	s.mu.Unlock()
	if hasBackoff && time.Now().Before(retryAfter) {
		return nil, fmt.Errorf("tcp endpoint %s:443 in backoff", ip)
	}

	conn, err := net.DialTimeout("tcp4", net.JoinHostPort(ip, "443"), 4500*time.Millisecond)
	if err != nil {
		s.mu.Lock()
		fails := s.tcpFailures[ip] + 1
		s.tcpFailures[ip] = fails
		shift := fails - 1
		if shift > 7 {
			shift = 7
		}
		backoff := 30 * time.Second * time.Duration(1<<shift)
		if backoff > time.Hour {
			backoff = time.Hour
		}
		s.tcpCooldown[ip] = time.Now().Add(backoff)
		s.mu.Unlock()
		return nil, err
	}

	if tc, ok := conn.(*net.TCPConn); ok {
		_ = tc.SetKeepAlive(true)
		_ = tc.SetKeepAlivePeriod(30 * time.Second)
		_ = tc.SetNoDelay(true)
	}
	if _, err := conn.Write(relayInit); err != nil {
		_ = conn.Close()
		return nil, err
	}

	s.mu.Lock()
	delete(s.tcpFailures, ip)
	delete(s.tcpCooldown, ip)
	s.mu.Unlock()
	return conn, nil
}

func isTimeoutError(err error) bool {
	if err == nil {
		return false
	}
	if ne, ok := err.(net.Error); ok && ne.Timeout() {
		return true
	}
	msg := strings.ToLower(err.Error())
	return strings.Contains(msg, "timeout") || strings.Contains(msg, "deadline")
}

func dialRawTelegramWs(
	hostHeader string,
	targetIp string,
	sniOverride string,
	path string,
	useTls bool,
	useSplit bool,
	timeout time.Duration,
) (*websocket.Conn, error) {
	port := "80"
	scheme := "ws"
	if useTls {
		port = "443"
		scheme = "wss"
	}
	if path == "" {
		path = "/apiws"
	}

	var tlsCfg *tls.Config
	if useTls {
		sni := hostHeader
		if sniOverride != "" {
			sni = sniOverride
		}
		tlsCfg = &tls.Config{
			ServerName:         sni,
			InsecureSkipVerify: true,
		}
	}

	dialer := websocket.Dialer{
		ReadBufferSize:   256 * 1024,
		WriteBufferSize:  256 * 1024,
		TLSClientConfig:  tlsCfg,
		HandshakeTimeout: timeout,
		Subprotocols:     []string{"binary"},
		NetDial: func(network, addr string) (net.Conn, error) {
			var candidateIps []string
			if targetIp != "" {
				candidateIps = []string{targetIp}
			} else if net.ParseIP(hostHeader) != nil {
				candidateIps = []string{hostHeader}
			} else if ips, err := dnsLookupAllFunc(hostHeader); err == nil && len(ips) > 0 {
				candidateIps = ips
			}

			var raw net.Conn
			var dialErr error
			if len(candidateIps) > 0 {
				perIpTimeout := timeout
				if len(candidateIps) > 1 {
					perIpTimeout = timeout / 2
					if perIpTimeout < 1200*time.Millisecond {
						perIpTimeout = 1200 * time.Millisecond
					}
				}
				for _, ip := range candidateIps {
					raw, dialErr = net.DialTimeout("tcp4", net.JoinHostPort(ip, port), perIpTimeout)
					if dialErr == nil {
						break
					}
				}
			} else {
				raw, dialErr = net.DialTimeout("tcp4", net.JoinHostPort(hostHeader, port), timeout)
			}
			if dialErr != nil {
				return nil, dialErr
			}

			if tc, ok := raw.(*net.TCPConn); ok {
				_ = tc.SetKeepAlive(true)
				_ = tc.SetKeepAlivePeriod(30 * time.Second)
				_ = tc.SetNoDelay(true)
			}
			if useTls && useSplit {
				return &tlsSplitConn{Conn: raw}, nil
			}
			return raw, nil
		},
	}

	wsUrl := fmt.Sprintf("%s://%s%s", scheme, hostHeader, path)
	conn, _, err := dialer.Dial(wsUrl, make(http.Header))
	if err != nil {
		return nil, err
	}
	conn.SetReadLimit(64 * 1024 * 1024)
	return conn, nil
}

// MsgSplitter reassembles incoming TCP stream data into complete MTProto transport packets
// so that each packet is sent as an independent binary WebSocket message to Telegram.
type MsgSplitter struct {
	proto    uint32
	plainBuf []byte
	disabled bool
}

func NewMsgSplitter(proto uint32) *MsgSplitter {
	return &MsgSplitter{
		proto:    proto,
		plainBuf: make([]byte, 0, 65536),
	}
}

func (s *MsgSplitter) Feed(chunk []byte) [][]byte {
	if len(chunk) == 0 {
		return nil
	}
	if s.disabled {
		out := make([]byte, len(chunk))
		copy(out, chunk)
		return [][]byte{out}
	}

	s.plainBuf = append(s.plainBuf, chunk...)
	var packets [][]byte

	for len(s.plainBuf) > 0 {
		pktLen := s.nextPacketLen()
		if pktLen == 0 {
			break
		}
		if pktLen < 0 || pktLen > maxMtprotoPacketLen {
			pkt := make([]byte, len(s.plainBuf))
			copy(pkt, s.plainBuf)
			packets = append(packets, pkt)
			s.plainBuf = s.plainBuf[:0]
			s.disabled = true
			break
		}
		if pktLen > len(s.plainBuf) {
			break
		}

		pkt := make([]byte, pktLen)
		copy(pkt, s.plainBuf[:pktLen])
		packets = append(packets, pkt)
		s.plainBuf = s.plainBuf[pktLen:]
	}

	return packets
}

func (s *MsgSplitter) nextPacketLen() int {
	avail := len(s.plainBuf)
	if avail == 0 {
		return 0
	}

	switch s.proto {
	case ProtoTagAbridged:
		first := s.plainBuf[0]
		if first == 0x7f || first == 0xff {
			if avail < 4 {
				return 0
			}
			payloadLen := (uint32(s.plainBuf[1]) | (uint32(s.plainBuf[2]) << 8) | (uint32(s.plainBuf[3]) << 16)) * 4
			if payloadLen == 0 || payloadLen > maxMtprotoPacketLen {
				return -1
			}
			return 4 + int(payloadLen)
		}
		payloadLen := uint32(first&0x7f) * 4
		if payloadLen == 0 || payloadLen > maxMtprotoPacketLen {
			return -1
		}
		return 1 + int(payloadLen)

	case ProtoTagIntermediate, ProtoTagPaddedIntermediate:
		if avail < 4 {
			return 0
		}
		payloadLen := binary.LittleEndian.Uint32(s.plainBuf[:4]) & 0x7fffffff
		if payloadLen == 0 || payloadLen > maxMtprotoPacketLen {
			return -1
		}
		return 4 + int(payloadLen)

	default:
		return -1
	}
}

func (s *MsgSplitter) Flush() []byte {
	if len(s.plainBuf) == 0 {
		return nil
	}
	tail := make([]byte, len(s.plainBuf))
	copy(tail, s.plainBuf)
	s.plainBuf = s.plainBuf[:0]
	return tail
}

func (s *TgWsServer) tryHandshake(handshake []byte, secret []byte) (dc int16, protoTag uint32, prekeyIv []byte, ok bool) {
	prekeyIv = make([]byte, 48)
	copy(prekeyIv, handshake[SkipLen:SkipLen+PrekeyLen+IvLen])
	prekey := prekeyIv[:PrekeyLen]
	iv := prekeyIv[PrekeyLen:]

	h := sha256.New()
	h.Write(prekey)
	h.Write(secret)
	decKey := h.Sum(nil)

	block, err := aes.NewCipher(decKey)
	if err != nil {
		return 0, 0, nil, false
	}

	stream := cipher.NewCTR(block, iv)
	decrypted := make([]byte, HandshakeLen)
	stream.XORKeyStream(decrypted, handshake)

	protoTag = binary.BigEndian.Uint32(decrypted[ProtoTagPos : ProtoTagPos+4])
	if protoTag != ProtoTagAbridged && protoTag != ProtoTagIntermediate && protoTag != ProtoTagPaddedIntermediate {
		return 0, 0, nil, false
	}

	dc = int16(binary.LittleEndian.Uint16(decrypted[DcIdxPos : DcIdxPos+2]))
	return dc, protoTag, prekeyIv, true
}

func (s *TgWsServer) buildClientCrypto(prekeyIv []byte, secret []byte) (cipher.Stream, cipher.Stream) {
	cltDecPrekey := prekeyIv[:PrekeyLen]
	cltDecIv := prekeyIv[PrekeyLen:]

	h1 := sha256.New()
	h1.Write(cltDecPrekey)
	h1.Write(secret)
	cltDecKey := h1.Sum(nil)

	cltEncPrekeyIv := make([]byte, len(prekeyIv))
	for i := range prekeyIv {
		cltEncPrekeyIv[i] = prekeyIv[len(prekeyIv)-1-i]
	}

	h2 := sha256.New()
	h2.Write(cltEncPrekeyIv[:PrekeyLen])
	h2.Write(secret)
	cltEncKey := h2.Sum(nil)
	cltEncIv := cltEncPrekeyIv[PrekeyLen:]

	b1, _ := aes.NewCipher(cltDecKey)
	cltDecryptor := cipher.NewCTR(b1, cltDecIv)

	b2, _ := aes.NewCipher(cltEncKey)
	cltEncryptor := cipher.NewCTR(b2, cltEncIv)

	zero64 := make([]byte, 64)
	cltDecryptor.XORKeyStream(zero64, zero64)

	return cltDecryptor, cltEncryptor
}

func isReservedHandshakePrefix(rnd []byte) bool {
	if len(rnd) < 8 {
		return true
	}
	if rnd[0] == 0xef {
		return true
	}
	p4 := string(rnd[:4])
	switch p4 {
	case "HEAD", "POST", "GET ", "OPTI":
		return true
	}
	if rnd[0] == 0xee && rnd[1] == 0xee && rnd[2] == 0xee && rnd[3] == 0xee {
		return true
	}
	if rnd[0] == 0xdd && rnd[1] == 0xdd && rnd[2] == 0xdd && rnd[3] == 0xdd {
		return true
	}
	if rnd[0] == 0x16 && rnd[1] == 0x03 && rnd[2] == 0x01 && rnd[3] == 0x02 {
		return true
	}
	if binary.BigEndian.Uint32(rnd[4:8]) == 0 {
		return true
	}
	return false
}

func (s *TgWsServer) generateRelayInit(protoTag uint32, dcIdx int16) ([]byte, cipher.Stream, cipher.Stream) {
	var rnd [HandshakeLen]byte
	for {
		_, _ = rand.Read(rnd[:])
		if isReservedHandshakePrefix(rnd[:]) {
			continue
		}
		break
	}

	encKey := rnd[SkipLen : SkipLen+PrekeyLen]
	encIv := rnd[SkipLen+PrekeyLen : SkipLen+PrekeyLen+IvLen]

	b1, _ := aes.NewCipher(encKey)
	encryptor := cipher.NewCTR(b1, encIv)

	var tailPlain [8]byte
	binary.BigEndian.PutUint32(tailPlain[:4], protoTag)
	binary.LittleEndian.PutUint16(tailPlain[4:6], uint16(dcIdx))
	_, _ = rand.Read(tailPlain[6:8])

	encryptedFull := make([]byte, HandshakeLen)
	encryptor.XORKeyStream(encryptedFull, rnd[:])

	for i := 0; i < 8; i++ {
		keystreamByte := encryptedFull[56+i] ^ rnd[56+i]
		rnd[56+i] = tailPlain[i] ^ keystreamByte
	}

	result := make([]byte, HandshakeLen)
	copy(result, rnd[:])

	relayEncKey := result[SkipLen : SkipLen+PrekeyLen]
	relayEncIv := result[SkipLen+PrekeyLen : SkipLen+PrekeyLen+IvLen]

	relayDecPrekeyIv := make([]byte, PrekeyLen+IvLen)
	copy(relayDecPrekeyIv, result[SkipLen:SkipLen+PrekeyLen+IvLen])
	for i := 0; i < len(relayDecPrekeyIv)/2; i++ {
		j := len(relayDecPrekeyIv) - 1 - i
		relayDecPrekeyIv[i], relayDecPrekeyIv[j] = relayDecPrekeyIv[j], relayDecPrekeyIv[i]
	}
	relayDecKey := relayDecPrekeyIv[:KeyLen]
	relayDecIv := relayDecPrekeyIv[KeyLen:]

	bRelayEnc, _ := aes.NewCipher(relayEncKey)
	tgEncryptor := cipher.NewCTR(bRelayEnc, relayEncIv)

	bRelayDec, _ := aes.NewCipher(relayDecKey)
	tgDecryptor := cipher.NewCTR(bRelayDec, relayDecIv)

	zero64 := make([]byte, 64)
	tgEncryptor.XORKeyStream(zero64, zero64)

	return result, tgEncryptor, tgDecryptor
}
