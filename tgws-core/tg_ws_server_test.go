package main

import (
	"bytes"
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"crypto/sha256"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"testing"
	"time"
)

func runLiveMtprotoReqPqTest(t *testing.T, addr string, secretHex string, dcIdx int16, protoTag uint32) {
	t.Helper()
	client, err := net.DialTimeout("tcp", addr, 2*time.Second)
	if err != nil {
		t.Fatalf("Failed to connect to TgWsServer: %v", err)
	}
	defer client.Close()

	var rnd [HandshakeLen]byte
	for {
		_, _ = rand.Read(rnd[:])
		if isReservedHandshakePrefix(rnd[:]) {
			continue
		}
		break
	}

	rawHex := secretHex
	if len(rawHex) == 34 && (rawHex[:2] == "dd" || rawHex[:2] == "ee") {
		rawHex = rawHex[2:]
	}
	sec, _ := hex.DecodeString(rawHex)

	prekey := rnd[SkipLen : SkipLen+PrekeyLen]
	iv := rnd[SkipLen+PrekeyLen : SkipLen+PrekeyLen+IvLen]

	h := sha256.New()
	h.Write(prekey)
	h.Write(sec)
	encKey := h.Sum(nil)

	encBlock, _ := aes.NewCipher(encKey)
	encStream := cipher.NewCTR(encBlock, iv)

	encrypted := make([]byte, HandshakeLen)
	encStream.XORKeyStream(encrypted, rnd[:])

	var tailPlain [8]byte
	binary.BigEndian.PutUint32(tailPlain[:4], protoTag)
	binary.LittleEndian.PutUint16(tailPlain[4:6], uint16(dcIdx))
	_, _ = rand.Read(tailPlain[6:8])

	for i := 0; i < 8; i++ {
		keystreamByte := encrypted[56+i] ^ rnd[56+i]
		rnd[56+i] = tailPlain[i] ^ keystreamByte
	}

	// Build decryptor with reversed 48-byte prekey+iv
	rev := make([]byte, PrekeyLen+IvLen)
	for i := range rev {
		rev[i] = rnd[SkipLen+len(rev)-1-i]
	}
	hDec := sha256.New()
	hDec.Write(rev[:PrekeyLen])
	hDec.Write(sec)
	decBlock, _ := aes.NewCipher(hDec.Sum(nil))
	decStream := cipher.NewCTR(decBlock, rev[PrekeyLen:])

	// Send 64-byte Obfuscated2 handshake
	if _, err := client.Write(rnd[:]); err != nil {
		t.Fatalf("Failed to write handshake: %v", err)
	}

	// Build authentic MTProto unencrypted req_pq_multi (constructor 0xbe7e8ef1)
	nonce := make([]byte, 16)
	_, _ = rand.Read(nonce)
	reqBody := make([]byte, 40)
	// auth_key_id = 0 (bytes 0..7)
	msgId := uint64(time.Now().Unix()) << 32
	binary.LittleEndian.PutUint64(reqBody[8:16], msgId)
	binary.LittleEndian.PutUint32(reqBody[16:20], 20)
	binary.LittleEndian.PutUint32(reqBody[20:24], 0xbe7e8ef1) // req_pq_multi
	copy(reqBody[24:40], nonce)

	// Intermediate / PaddedIntermediate transport frame: [4-byte LE len][payload]
	frame := make([]byte, 4+len(reqBody))
	binary.LittleEndian.PutUint32(frame[0:4], uint32(len(reqBody)))
	copy(frame[4:], reqBody)

	encFrame := make([]byte, len(frame))
	encStream.XORKeyStream(encFrame, frame)
	if _, err := client.Write(encFrame); err != nil {
		t.Fatalf("Failed to write req_pq_multi: %v", err)
	}

	// Read and decrypt response from real Telegram DC
	_ = client.SetReadDeadline(time.Now().Add(15 * time.Second))
	hdrEnc := make([]byte, 4)
	if _, err := io.ReadFull(client, hdrEnc); err != nil {
		t.Fatalf("Telegram DC%d did not reply to req_pq_multi: %v", dcIdx, err)
	}
	hdrPlain := make([]byte, 4)
	decStream.XORKeyStream(hdrPlain, hdrEnc)
	respLen := binary.LittleEndian.Uint32(hdrPlain) & 0x7fffffff
	if respLen < 40 || respLen > 4096 {
		t.Fatalf("Unexpected MTProto response length from DC%d: %d", dcIdx, respLen)
	}

	bodyEnc := make([]byte, respLen)
	if _, err := io.ReadFull(client, bodyEnc); err != nil {
		t.Fatalf("Failed to read MTProto response body from DC%d: %v", dcIdx, err)
	}
	bodyPlain := make([]byte, respLen)
	decStream.XORKeyStream(bodyPlain, bodyEnc)

	// Verify resPQ constructor (0x05162463) AND echoed 16-byte nonce!
	ctor := binary.LittleEndian.Uint32(bodyPlain[20:24])
	if ctor != 0x05162463 {
		t.Fatalf("Expected Telegram resPQ constructor 0x05162463 from DC%d, got 0x%08x", dcIdx, ctor)
	}
	if !bytes.Equal(bodyPlain[24:40], nonce) {
		t.Fatalf("Telegram resPQ nonce mismatch from DC%d", dcIdx)
	}
	t.Logf("SUCCESS: Real Telegram DC%d replied with valid resPQ (%d bytes, nonce verified!)", dcIdx, respLen)
}

func TestMsgSplitterAndDcNormalization(t *testing.T) {
	// 1. DC metadata normalization
	cases := []struct {
		raw      int16
		wantDc   int
		wantMed  bool
		wantTest bool
	}{
		{2, 2, false, false},
		{-2, 2, true, false},
		{-4, 4, true, false},
		{203, 203, false, false},
		{-203, 203, true, false},
		{10002, 2, false, true},
		{-10002, 2, true, true},
		{0, 2, false, false},
	}
	for _, tc := range cases {
		dc, med, tst := parseTelegramDc(tc.raw)
		if dc != tc.wantDc || med != tc.wantMed || tst != tc.wantTest {
			t.Fatalf("parseTelegramDc(%d) = (%d,%v,%v), want (%d,%v,%v)",
				tc.raw, dc, med, tst, tc.wantDc, tc.wantMed, tc.wantTest)
		}
	}

	// 2. CF proxy domain decoder produces clean .co.uk domains
	if len(defaultCfProxyDomains) != 20 {
		t.Fatalf("Expected 20 decoded CF domains, got %d", len(defaultCfProxyDomains))
	}
	for _, d := range defaultCfProxyDomains {
		if len(d) < 8 || d[len(d)-6:] != ".co.uk" {
			t.Fatalf("Unexpected decoded CF domain: %q", d)
		}
	}

	// 3. MsgSplitter multi-packet & fragmented delivery
	sp := NewMsgSplitter(ProtoTagIntermediate)
	makeFrame := func(payloadLen int, tag byte) []byte {
		f := make([]byte, 4+payloadLen)
		binary.LittleEndian.PutUint32(f[:4], uint32(payloadLen))
		for i := 4; i < len(f); i++ {
			f[i] = tag
		}
		return f
	}
	p1 := makeFrame(8, 0xaa)
	p2 := makeFrame(12, 0xbb)
	combined := append(append([]byte(nil), p1...), p2[:7]...)
	pkts := sp.Feed(combined)
	if len(pkts) != 1 || !bytes.Equal(pkts[0], p1) {
		t.Fatalf("Expected 1st complete packet, got %d", len(pkts))
	}
	pkts2 := sp.Feed(p2[7:])
	if len(pkts2) != 1 || !bytes.Equal(pkts2[0], p2) {
		t.Fatalf("Expected 2nd reassembled packet, got %d", len(pkts2))
	}

	// 4. MsgSplitter disables cleanly on invalid/zero length
	bad := []byte{0, 0, 0, 0, 1, 2, 3}
	badPkts := sp.Feed(bad)
	if !sp.disabled || len(badPkts) != 1 || !bytes.Equal(badPkts[0], bad) {
		t.Fatalf("Expected MsgSplitter auto-disable on zero packet length")
	}
	passThrough := []byte{9, 8, 7}
	pt := sp.Feed(passThrough)
	if len(pt) != 1 || !bytes.Equal(pt[0], passThrough) {
		t.Fatalf("Expected passthrough after MsgSplitter disabled")
	}
}

func TestTgWsServerHandshake(t *testing.T) {
	port := 21443
	secretHex := DefaultTgWsSecretHex
	srv := NewTgWsServer(port, secretHex)
	if err := srv.Start(); err != nil {
		t.Fatalf("Failed to start TgWsServer: %v", err)
	}
	defer srv.Stop()

	addr := fmt.Sprintf("127.0.0.1:%d", port)
	runLiveMtprotoReqPqTest(t, addr, secretHex, 1, ProtoTagPaddedIntermediate)
	runLiveMtprotoReqPqTest(t, addr, secretHex, 2, ProtoTagIntermediate)
	runLiveMtprotoReqPqTest(t, addr, secretHex, 3, ProtoTagPaddedIntermediate)
	runLiveMtprotoReqPqTest(t, addr, secretHex, 4, ProtoTagPaddedIntermediate)
	runLiveMtprotoReqPqTest(t, addr, secretHex, 5, ProtoTagPaddedIntermediate)
	// Also test negative media DCs (-2, -4) used by Telegram Android for photo/video downloads
	runLiveMtprotoReqPqTest(t, addr, secretHex, -2, ProtoTagPaddedIntermediate)
	runLiveMtprotoReqPqTest(t, addr, secretHex, -4, ProtoTagPaddedIntermediate)
}

func TestTgWsServerStatsAndTgOnlyControl(t *testing.T) {
	// Pick free ephemeral ports for TG-WS and control server
	l, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("Failed to allocate port: %v", err)
	}
	tgPort := l.Addr().(*net.TCPAddr).Port
	_ = l.Close()

	lCtrl, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("Failed to allocate control port: %v", err)
	}
	ctrlAddr := lCtrl.Addr().String()
	_ = lCtrl.Close()

	srv := NewTgWsServer(tgPort, DefaultTgWsSecretHex)
	if err := srv.StartAddr(fmt.Sprintf("127.0.0.1:%d", tgPort)); err != nil {
		t.Fatalf("Failed to start TgWsServer: %v", err)
	}
	defer srv.Stop()

	ctrlSrv := startTgOnlyControlServer(ctrlAddr, srv, tgPort)
	if ctrlSrv == nil {
		t.Fatalf("Expected startTgOnlyControlServer to bind %s", ctrlAddr)
	}
	defer func() { _ = ctrlSrv.Close() }()

	// Verify /ping
	respPing, err := http.Get("http://" + ctrlAddr + "/ping")
	if err != nil {
		t.Fatalf("GET /ping failed: %v", err)
	}
	defer respPing.Body.Close()
	if respPing.StatusCode != 200 {
		t.Fatalf("Expected 200 from /ping, got %d", respPing.StatusCode)
	}
	var pingMap map[string]interface{}
	if err := json.NewDecoder(respPing.Body).Decode(&pingMap); err != nil {
		t.Fatalf("Decode /ping JSON: %v", err)
	}
	if pingMap["status"] != "alive" || pingMap["mode"] != "tg_only" {
		t.Fatalf("Unexpected /ping payload: %#v", pingMap)
	}

	// Verify /stats
	respStats, err := http.Get("http://" + ctrlAddr + "/stats")
	if err != nil {
		t.Fatalf("GET /stats failed: %v", err)
	}
	defer respStats.Body.Close()
	if respStats.StatusCode != 200 {
		t.Fatalf("Expected 200 from /stats, got %d", respStats.StatusCode)
	}
	var statsMap map[string]interface{}
	if err := json.NewDecoder(respStats.Body).Decode(&statsMap); err != nil {
		t.Fatalf("Decode /stats JSON: %v", err)
	}
	if statsMap["mode"] != "tg_only" {
		t.Fatalf("Expected mode=tg_only in /stats, got %#v", statsMap["mode"])
	}
	for _, key := range []string{"tg_active_conns", "tg_total_conns", "tg_ws_direct", "tg_cf_fallback", "tg_tcp_fallback", "tg_pool_ready"} {
		if _, ok := statsMap[key]; !ok {
			t.Fatalf("Missing %q in /stats response", key)
		}
	}

	// Verify /dns
	respDns, err := http.Get("http://" + ctrlAddr + "/dns?ip=1.1.1.1")
	if err != nil {
		t.Fatalf("GET /dns failed: %v", err)
	}
	defer respDns.Body.Close()
	if respDns.StatusCode != 200 {
		t.Fatalf("Expected 200 from /dns, got %d", respDns.StatusCode)
	}
}
