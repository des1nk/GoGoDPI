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
	"net"
	"net/http"
	"sync"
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
)

// Official Telegram WebSocket fallback IPv4 endpoints per DC (used only if DNS lookup returns no A records)
var tgOfficialFallbackIps = map[int][]string{
	1: {"149.154.167.220", "149.154.175.53", "149.154.175.50"},
	2: {"149.154.167.220", "149.154.167.51", "149.154.167.50"},
	3: {"149.154.167.220", "149.154.175.100", "149.154.175.53"},
	4: {"149.154.167.220", "149.154.167.91", "149.154.167.92"},
	5: {"149.154.167.220", "91.108.56.130", "91.108.56.100"},
}

type tgWsWinner struct {
	domain    string
	ip        string
	useSplit  bool
	expiresAt time.Time
}

// tlsSplitConn wraps a raw TCP connection and splits ONLY the initial TLS ClientHello
// across RFC-valid TLS records (breaking SNI inspection on DPI/TSPU) before passing all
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
// to Telegram's official WebSocket gateways (wss://kws{1..5}.web.telegram.org/apiws)
// with built-in Core v2 TLS ClientHello splitting and per-DC Happy-Eyeballs failover.
type TgWsServer struct {
	port        int
	secret      []byte
	listener    net.Listener
	running     bool
	mu          sync.Mutex
	activeConns map[net.Conn]struct{}
	activeWs    map[*websocket.Conn]struct{}
	dcWinners   map[int]tgWsWinner
}

// NewTgWsServer creates a new MTProto WebSocket proxy server.
func NewTgWsServer(port int, secretHex string) *TgWsServer {
	if secretHex == "" {
		secretHex = DefaultTgWsSecretHex
	}

	rawHex := secretHex
	if len(rawHex) == 34 && (rawHex[:2] == "dd" || rawHex[:2] == "ee") {
		rawHex = rawHex[2:]
	}
	sec, err := hex.DecodeString(rawHex)
	if err != nil || len(sec) != 16 {
		sec = make([]byte, 16)
	}

	return &TgWsServer{
		port:        port,
		secret:      sec,
		activeConns: make(map[net.Conn]struct{}),
		activeWs:    make(map[*websocket.Conn]struct{}),
		dcWinners:   make(map[int]tgWsWinner),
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
	defer s.mu.Unlock()

	if s.running {
		return nil
	}

	l, err := net.Listen("tcp", addr)
	if err != nil {
		return fmt.Errorf("failed to bind tg-ws server on %s: %w", addr, err)
	}

	s.listener = l
	s.running = true
	log.Printf("[TG-WS] MTProto WebSocket Proxy listening on %s", addr)

	go s.acceptLoop()
	return nil
}

// Stop gracefully shuts down the server and all active connections.
func (s *TgWsServer) Stop() {
	s.mu.Lock()
	if !s.running {
		s.mu.Unlock()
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
	for ws := range s.activeWs {
		_ = ws.Close()
	}
	s.activeConns = make(map[net.Conn]struct{})
	s.activeWs = make(map[*websocket.Conn]struct{})
	s.dcWinners = make(map[int]tgWsWinner)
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
			if !s.running {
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

func normalizeTelegramDc(rawDc int16) int {
	dc := int(rawDc)
	if dc < 0 {
		dc = -dc
	}
	if dc > 10000 {
		dc -= 10000
	}
	if dc < 1 || dc > 5 {
		return 2
	}
	return dc
}

func (s *TgWsServer) handleConnectionWithPrefix(client net.Conn, prefix []byte) {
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
	dc, protoTag, cltDecPrekeyIv, ok := s.tryHandshake(handshake, s.secret)
	if !ok {
		matchedSecret = []byte{}
		dc, protoTag, cltDecPrekeyIv, ok = s.tryHandshake(handshake, matchedSecret)
		if !ok {
			log.Printf("[TG-WS] Invalid MTProto handshake from %s", client.RemoteAddr())
			return
		}
	}

	_ = client.SetDeadline(time.Time{})

	dcId := normalizeTelegramDc(dc)
	log.Printf("[TG-WS] Client %s requested Telegram DC%d (raw=%d, proto=0x%08x)", client.RemoteAddr(), dcId, dc, protoTag)

	cltDecryptor, cltEncryptor := s.buildClientCrypto(cltDecPrekeyIv, matchedSecret)

	wsConn, err := s.connectUpstreamWs(dcId)
	if err != nil {
		log.Printf("[TG-WS] Failed to connect upstream WebSocket for DC%d: %v", dcId, err)
		return
	}
	defer wsConn.Close()

	s.mu.Lock()
	s.activeWs[wsConn] = struct{}{}
	s.mu.Unlock()
	defer func() {
		s.mu.Lock()
		delete(s.activeWs, wsConn)
		s.mu.Unlock()
	}()

	relayInit, tgEncryptor, tgDecryptor := s.generateRelayInit(protoTag, dc)
	if err := wsConn.WriteMessage(websocket.BinaryMessage, relayInit); err != nil {
		log.Printf("[TG-WS] Failed to send relay_init to WS: %v", err)
		return
	}

	log.Printf("[TG-WS] Relay tunnel active for %s <-> DC%d", client.RemoteAddr(), dcId)

	if tc, ok := client.(*net.TCPConn); ok {
		_ = tc.SetKeepAlive(true)
		_ = tc.SetKeepAlivePeriod(30 * time.Second)
		_ = tc.SetNoDelay(true)
	}
	if tc, ok := wsConn.UnderlyingConn().(*net.TCPConn); ok {
		_ = tc.SetKeepAlive(true)
		_ = tc.SetKeepAlivePeriod(30 * time.Second)
		_ = tc.SetNoDelay(true)
	}

	wsConn.SetReadLimit(64 * 1024 * 1024)

	errChan := make(chan error, 2)

	// Goroutine 1: Client TCP -> Decrypt -> MsgSplitter -> Encrypt -> WebSocket Binary Frame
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
			chunk := buf[:n]
			cltDecryptor.XORKeyStream(chunk, chunk)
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

	// Goroutine 2: WebSocket Binary Frame -> Decrypt -> Encrypt -> Client TCP
	go func() {
		for {
			msgType, data, err := wsConn.ReadMessage()
			if err != nil {
				errChan <- err
				return
			}
			if msgType == websocket.BinaryMessage && len(data) > 0 {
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
}

// MsgSplitter reassembles incoming TCP stream data into complete MTProto transport packets
// so that each packet is sent as an independent binary WebSocket message to Telegram.
type MsgSplitter struct {
	proto    uint32
	plainBuf []byte
}

func NewMsgSplitter(proto uint32) *MsgSplitter {
	return &MsgSplitter{
		proto:    proto,
		plainBuf: make([]byte, 0, 65536),
	}
}

func (s *MsgSplitter) Feed(chunk []byte) [][]byte {
	s.plainBuf = append(s.plainBuf, chunk...)
	var packets [][]byte

	for len(s.plainBuf) > 0 {
		pktLen := s.nextPacketLen()
		if pktLen == 0 {
			break
		}
		if pktLen < 0 || pktLen > len(s.plainBuf) {
			if pktLen < 0 {
				pkt := make([]byte, len(s.plainBuf))
				copy(pkt, s.plainBuf)
				packets = append(packets, pkt)
				s.plainBuf = s.plainBuf[:0]
			}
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
			if payloadLen == 0 {
				return -1
			}
			return 4 + int(payloadLen)
		}
		payloadLen := uint32(first&0x7f) * 4
		if payloadLen == 0 {
			return -1
		}
		return 1 + int(payloadLen)

	case ProtoTagIntermediate, ProtoTagPaddedIntermediate:
		if avail < 4 {
			return 0
		}
		payloadLen := binary.LittleEndian.Uint32(s.plainBuf[:4]) & 0x7fffffff
		if payloadLen == 0 {
			return -1
		}
		return 4 + int(payloadLen)

	default:
		return avail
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

func (s *TgWsServer) generateRelayInit(protoTag uint32, dcIdx int16) ([]byte, cipher.Stream, cipher.Stream) {
	var rnd [HandshakeLen]byte
	for {
		_, _ = rand.Read(rnd[:])
		if rnd[0] == 0xef {
			continue
		}
		prefix4 := rnd[:4]
		if string(prefix4) == "HEAD" || string(prefix4) == "POST" || string(prefix4) == "GET " {
			continue
		}
		if binary.BigEndian.Uint32(rnd[4:8]) == 0 {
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

func dialTelegramWsCandidate(targetDomain, targetIp string, useSplit bool, timeout time.Duration) (*websocket.Conn, error) {
	dialer := websocket.Dialer{
		ReadBufferSize:  128 * 1024,
		WriteBufferSize: 128 * 1024,
		TLSClientConfig: &tls.Config{
			ServerName:         targetDomain,
			InsecureSkipVerify: true,
		},
		NetDial: func(network, addr string) (net.Conn, error) {
			dialAddr := addr
			if targetIp != "" {
				dialAddr = net.JoinHostPort(targetIp, "443")
			}
			raw, err := net.DialTimeout("tcp4", dialAddr, timeout)
			if err != nil {
				return nil, err
			}
			if tc, ok := raw.(*net.TCPConn); ok {
				_ = tc.SetKeepAlive(true)
				_ = tc.SetKeepAlivePeriod(30 * time.Second)
				_ = tc.SetNoDelay(true)
			}
			if useSplit {
				return &tlsSplitConn{Conn: raw}, nil
			}
			return raw, nil
		},
		HandshakeTimeout: timeout,
		Subprotocols:     []string{"binary"},
	}

	header := make(http.Header)
	header.Set("Host", targetDomain)
	header.Set("Origin", "https://web.telegram.org")
	header.Set("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")

	wsUrl := fmt.Sprintf("wss://%s/apiws", targetDomain)
	conn, _, err := dialer.Dial(wsUrl, header)
	if err != nil {
		return nil, err
	}
	conn.SetReadLimit(64 * 1024 * 1024)
	return conn, nil
}

func (s *TgWsServer) connectUpstreamWs(dc int) (*websocket.Conn, error) {
	if dc < 1 || dc > 5 {
		dc = 2
	}

	// Fast path: reuse verified winning endpoint for this DC
	s.mu.Lock()
	cached, hasCached := s.dcWinners[dc]
	s.mu.Unlock()
	if hasCached && time.Now().Before(cached.expiresAt) {
		if conn, err := dialTelegramWsCandidate(cached.domain, cached.ip, cached.useSplit, 3500*time.Millisecond); err == nil {
			return conn, nil
		}
		s.mu.Lock()
		delete(s.dcWinners, dc)
		s.mu.Unlock()
	}

	type wsCand struct {
		domain   string
		ip       string
		useSplit bool
	}

	primaryDomain := fmt.Sprintf("kws%d.web.telegram.org", dc)
	altDomain := fmt.Sprintf("kws%d-1.web.telegram.org", dc)

	candidates := make([]wsCand, 0, 8)
	seen := make(map[string]struct{})
	addCand := func(domain, ip string, useSplit bool) {
		key := fmt.Sprintf("%s|%s|%v", domain, ip, useSplit)
		if _, dup := seen[key]; dup {
			return
		}
		seen[key] = struct{}{}
		candidates = append(candidates, wsCand{domain: domain, ip: ip, useSplit: useSplit})
	}

	// Resolve official Telegram WebSocket gateways via Core v2 DNS resolver
	if ips, err := dnsLookupAllFunc(primaryDomain); err == nil && len(ips) > 0 {
		for i, ip := range ips {
			if i >= 2 {
				break
			}
			addCand(primaryDomain, ip, true)
			addCand(primaryDomain, ip, false)
		}
	} else {
		// System resolver fallback
		addCand(primaryDomain, "", true)
		addCand(primaryDomain, "", false)
	}

	if ips, err := dnsLookupAllFunc(altDomain); err == nil && len(ips) > 0 {
		addCand(altDomain, ips[0], true)
	}

	// Official static Telegram DC IPv4 fallbacks (in case ISP DNS blocks web.telegram.org)
	for _, fbIp := range tgOfficialFallbackIps[dc] {
		addCand(primaryDomain, fbIp, true)
	}

	type raceRes struct {
		conn *websocket.Conn
		cand wsCand
		err  error
	}
	resCh := make(chan raceRes, len(candidates))
	doneCh := make(chan struct{})
	var winOnce sync.Once

	for _, c := range candidates {
		go func(cand wsCand) {
			conn, err := dialTelegramWsCandidate(cand.domain, cand.ip, cand.useSplit, 4500*time.Millisecond)
			if err != nil {
				resCh <- raceRes{err: err}
				return
			}
			won := false
			winOnce.Do(func() {
				won = true
				close(doneCh)
			})
			if won {
				resCh <- raceRes{conn: conn, cand: cand}
				return
			}
			_ = conn.Close()
			resCh <- raceRes{}
		}(c)
	}

	var lastErr error
	for i := 0; i < len(candidates); i++ {
		r := <-resCh
		if r.conn != nil {
			s.mu.Lock()
			s.dcWinners[dc] = tgWsWinner{
				domain:    r.cand.domain,
				ip:        r.cand.ip,
				useSplit:  r.cand.useSplit,
				expiresAt: time.Now().Add(10 * time.Minute),
			}
			s.mu.Unlock()
			log.Printf("[TG-WS] Upstream DC%d connected via %s (%s, split=%v)", dc, r.cand.domain, r.cand.ip, r.cand.useSplit)
			return r.conn, nil
		}
		if r.err != nil {
			lastErr = r.err
		}
	}

	return nil, fmt.Errorf("all Telegram WebSocket endpoints failed for DC%d: %w", dc, lastErr)
}
