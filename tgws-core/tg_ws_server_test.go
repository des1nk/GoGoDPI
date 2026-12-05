package main

import (
	"bytes"
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"crypto/sha256"
	"encoding/binary"
	"encoding/hex"
	"fmt"
	"io"
	"net"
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
		if rnd[0] == 0xef {
			continue
		}
		p4 := string(rnd[:4])
		if p4 == "HEAD" || p4 == "POST" || p4 == "GET " {
			continue
		}
		if binary.BigEndian.Uint32(rnd[4:8]) == 0 {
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
	_ = client.SetReadDeadline(time.Now().Add(8 * time.Second))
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

func TestTgWsServerHandshake(t *testing.T) {
	port := 21443
	secretHex := DefaultTgWsSecretHex
	srv := NewTgWsServer(port, secretHex)
	if err := srv.Start(); err != nil {
		t.Fatalf("Failed to start TgWsServer: %v", err)
	}
	defer srv.Stop()

	addr := fmt.Sprintf("127.0.0.1:%d", port)
	runLiveMtprotoReqPqTest(t, addr, secretHex, 2, ProtoTagIntermediate)
	runLiveMtprotoReqPqTest(t, addr, secretHex, 4, ProtoTagPaddedIntermediate)
	// Also test negative media DC (-2) used by Telegram Android for photo/video downloads
	runLiveMtprotoReqPqTest(t, addr, secretHex, -2, ProtoTagPaddedIntermediate)
}
