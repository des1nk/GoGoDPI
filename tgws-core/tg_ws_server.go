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
	"math"
	"math/big"
	"net"
	"net/http"
	"sync"
	"time"

	"github.com/gorilla/websocket"
)

// Standard Telegram MTProto Constants (Flowseal tg-ws specification)
const (
	HandshakeLen = 64
	SkipLen      = 8
	PrekeyLen    = 32
	KeyLen       = 32
	IvLen        = 16
	ProtoTagPos  = 56
	DcIdxPos     = 60

	ProtoTagAbridged          = 0xefefefef
	ProtoTagIntermediate      = 0xeeeeeeee
	ProtoTagPaddedIntermediate = 0xdddddddd

	DefaultTgWsSecretHex = "dd00000000000000000000000000000000" // Standard 16-byte zero secret with dd prefix
)

// Active Cloudflare reverse-proxy domains from Flowseal's pool verified across all Telegram DCs (DC1-DC5)
var tgWsDomains = []string{
	"nothingthere.co.uk",
	"cakeisalie.co.uk",
	"fixtelega.co.uk",
	"pomogite.co.uk",
	"stopblocking.co.uk",
	"havegreatday.co.uk",
	"notelega.co.uk",
	"pyatdesyatdva.co.uk",
	"sorokdva.co.uk",
	"ebally.co.uk",
	"sadnews.co.uk",
	"pyatdesyatodin.co.uk",
}

// Known working Cloudflare Anycast IPv4 endpoints (ensures DNS failure never blocks connection)
var cfEdgeIps = []string{
	"104.21.64.155",
	"172.67.152.37",
	"104.21.16.1",
	"104.21.32.1",
	"172.67.180.1",
}

// TgWsServer implements Flowseal's MTProto-over-WebSocket local proxy server
type TgWsServer struct {
	port        int
	secret      []byte
	listener    net.Listener
	running     bool
	mu          sync.Mutex
	activeConns map[net.Conn]struct{}
	activeWs    map[*websocket.Conn]struct{}
}

// NewTgWsServer creates a new Flowseal-compatible MTProto WebSocket proxy
func NewTgWsServer(port int, secretHex string) *TgWsServer {
	if secretHex == "" {
		secretHex = DefaultTgWsSecretHex
	}

	// Strip 'dd' or 'ee' prefix if present for raw 16-byte key
	rawHex := secretHex
	if len(rawHex) == 34 && (rawHex[:2] == "dd" || rawHex[:2] == "ee") {
		rawHex = rawHex[2:]
	}
	sec, err := hex.DecodeString(rawHex)
	if err != nil || len(sec) != 16 {
		sec = make([]byte, 16) // fallback to 16 zero bytes
	}

	return &TgWsServer{
		port:        port,
		secret:      sec,
		activeConns: make(map[net.Conn]struct{}),
		activeWs:    make(map[*websocket.Conn]struct{}),
	}
}

// Start begins listening on 0.0.0.0:port or custom addr if provided
func (s *TgWsServer) Start(addrs ...string) error {
	addr := fmt.Sprintf("0.0.0.0:%d", s.port)
	if len(addrs) > 0 && addrs[0] != "" {
		addr = addrs[0]
	}
	return s.StartAddr(addr)
}

// StartAddr begins listening on a custom address (e.g. 127.0.0.1:19443)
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
	log.Printf("[TG-WS] Flowseal MTProto WebSocket Proxy listening on %s (Secret: %s)", addr, DefaultTgWsSecretHex)

	go s.acceptLoop()
	return nil
}

// Stop gracefully shuts down the server and all active connections
func (s *TgWsServer) Stop() {
	s.mu.Lock()
	if !s.running {
		s.mu.Unlock()
		return
	}
	s.running = false
	if s.listener != nil {
		s.listener.Close()
		s.listener = nil
	}
	for c := range s.activeConns {
		c.Close()
	}
	for ws := range s.activeWs {
		ws.Close()
	}
	s.activeConns = make(map[net.Conn]struct{})
	s.activeWs = make(map[*websocket.Conn]struct{})
	s.mu.Unlock()

	log.Println("[TG-WS] Flowseal MTProto WebSocket Proxy stopped")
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

// HandlePrefixedConnection handles a connection where prefix bytes were already read
func (s *TgWsServer) HandlePrefixedConnection(conn net.Conn, prefix []byte) {
	s.mu.Lock()
	s.activeConns[conn] = struct{}{}
	s.mu.Unlock()

	go s.handleConnectionWithPrefix(conn, prefix)
}

func (s *TgWsServer) handleConnection(client net.Conn) {
	s.handleConnectionWithPrefix(client, nil)
}

func (s *TgWsServer) handleConnectionWithPrefix(client net.Conn, prefix []byte) {
	defer func() {
		client.Close()
		s.mu.Lock()
		delete(s.activeConns, client)
		s.mu.Unlock()
	}()

	client.SetDeadline(time.Now().Add(12 * time.Second))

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

	// Parse client handshake
	dc, protoTag, cltDecPrekeyIv, ok := s.tryHandshake(handshake, s.secret)
	if !ok {
		// Also try empty secret fallback
		dc, protoTag, cltDecPrekeyIv, ok = s.tryHandshake(handshake, []byte{})
		if !ok {
			log.Printf("[TG-WS] Invalid handshake from %s", client.RemoteAddr())
			return
		}
	}

	client.SetDeadline(time.Time{})

	dcId := int(math.Abs(float64(dc)))
	if dcId == 0 || dcId > 10 {
		dcId = 2 // default to DC2
	}

	log.Printf("[TG-WS] Client %s requested Telegram DC%d (proto: 0x%08x)", client.RemoteAddr(), dcId, protoTag)

	// Build client crypto context
	cltDecryptor, cltEncryptor := s.buildClientCrypto(cltDecPrekeyIv, s.secret)

	// Connect to Cloudflare WebSocket endpoint
	wsConn, err := s.connectUpstreamWs(dcId)
	if err != nil {
		log.Printf("[TG-WS] Failed to connect to CF WebSocket for DC%d: %v", dcId, err)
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

	// Generate and send relay_init to upstream Telegram server
	relayInit, tgEncryptor, tgDecryptor := s.generateRelayInit(protoTag, int16(dc))
	if err := wsConn.WriteMessage(websocket.BinaryMessage, relayInit); err != nil {
		log.Printf("[TG-WS] Failed to send relay_init to WS: %v", err)
		return
	}

	log.Printf("[TG-WS] Relay tunnel active for %s <-> DC%d (Flowseal WS)", client.RemoteAddr(), dcId)

	if tc, ok := client.(*net.TCPConn); ok {
		tc.SetKeepAlive(true)
		tc.SetKeepAlivePeriod(30 * time.Second)
		tc.SetNoDelay(true)
	}
	if tc, ok := wsConn.UnderlyingConn().(*net.TCPConn); ok {
		tc.SetKeepAlive(true)
		tc.SetKeepAlivePeriod(30 * time.Second)
		tc.SetNoDelay(true)
	}

	// CRITICAL FOR MEDIA/STICKERS/PHOTOS: allow binary frames up to 64MB!
	wsConn.SetReadLimit(64 * 1024 * 1024)

	// Bidirectional relay
	errChan := make(chan error, 2)

	// Goroutine 1: Client TCP -> Decrypt -> MsgSplitter -> Encrypt -> WebSocket Binary Frame
	go func() {
		buf := make([]byte, 131072) // 128KB buffer for media chunks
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
			// Need more data from TCP stream
			break
		}
		if pktLen < 0 || pktLen > len(s.plainBuf) {
			if pktLen < 0 {
				// Protocol framing mismatch, flush buffer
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
				return 0 // wait for 4-byte header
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
			return 0 // wait for 4-byte header
		}
		payloadLen := binary.LittleEndian.Uint32(s.plainBuf[:4]) & 0x7fffffff
		if payloadLen == 0 {
			return -1
		}
		return 4 + int(payloadLen)

	default:
		// Fallback: send available chunk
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

	// clt_enc: reverse prekeyIv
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

	// Fast-forward client decryptor past the 64-byte handshake
	zero64 := make([]byte, 64)
	cltDecryptor.XORKeyStream(zero64, zero64)

	return cltDecryptor, cltEncryptor
}

func (s *TgWsServer) generateRelayInit(protoTag uint32, dcIdx int16) ([]byte, cipher.Stream, cipher.Stream) {
	var rnd [HandshakeLen]byte
	for {
		rand.Read(rnd[:])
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
	rand.Read(tailPlain[6:8])

	encryptedFull := make([]byte, HandshakeLen)
	encryptor.XORKeyStream(encryptedFull, rnd[:])

	for i := 0; i < 8; i++ {
		keystreamByte := encryptedFull[56+i] ^ rnd[56+i]
		rnd[56+i] = tailPlain[i] ^ keystreamByte
	}

	result := make([]byte, HandshakeLen)
	copy(result, rnd[:])

	// Setup relay cipher streams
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

	// Fast-forward tg_encryptor past 64-byte init
	zero64 := make([]byte, 64)
	tgEncryptor.XORKeyStream(zero64, zero64)

	return result, tgEncryptor, tgDecryptor
}

func (s *TgWsServer) connectUpstreamWs(dc int) (*websocket.Conn, error) {
	// Normalize DC index (Telegram production uses 1..5)
	if dc < 1 || dc > 5 {
		dc = 2
	}

	shuffled := make([]string, len(tgWsDomains))
	copy(shuffled, tgWsDomains)
	for i := range shuffled {
		n, _ := rand.Int(rand.Reader, big.NewInt(int64(len(shuffled))))
		j := int(n.Int64())
		shuffled[i], shuffled[j] = shuffled[j], shuffled[i]
	}

	var lastErr error
	for _, baseDomain := range shuffled {
		targetDomain := fmt.Sprintf("kws%d.%s", dc, baseDomain)

		dialer := websocket.Dialer{
			ReadBufferSize:  128 * 1024,
			WriteBufferSize: 128 * 1024,
			TLSClientConfig: &tls.Config{
				ServerName:         targetDomain,
				InsecureSkipVerify: true,
			},
			NetDial: func(network, addr string) (net.Conn, error) {
				// Dial IPv4 with fallback across Cloudflare edge IPs
				for _, cfIp := range cfEdgeIps {
					conn, err := net.DialTimeout("tcp4", fmt.Sprintf("%s:443", cfIp), 2500*time.Millisecond)
					if err == nil {
						if tc, ok := conn.(*net.TCPConn); ok {
							tc.SetKeepAlive(true)
							tc.SetKeepAlivePeriod(30 * time.Second)
							tc.SetNoDelay(true)
						}
						return conn, nil
					}
				}
				conn, err := net.DialTimeout("tcp4", addr, 2500*time.Millisecond)
				if err == nil {
					if tc, ok := conn.(*net.TCPConn); ok {
						tc.SetKeepAlive(true)
						tc.SetKeepAlivePeriod(30 * time.Second)
						tc.SetNoDelay(true)
					}
				}
				return conn, err
			},
			HandshakeTimeout: 5 * time.Second,
			Subprotocols:     []string{"binary"},
		}

		header := make(http.Header)
		header.Set("Host", targetDomain)

		wsUrl := fmt.Sprintf("wss://%s/apiws", targetDomain)
		conn, _, err := dialer.Dial(wsUrl, header)
		if err == nil {
			conn.SetReadLimit(64 * 1024 * 1024)
			return conn, nil
		}
		lastErr = err
	}

	return nil, fmt.Errorf("all CF WS domain attempts failed for DC%d: %w", dc, lastErr)
}
