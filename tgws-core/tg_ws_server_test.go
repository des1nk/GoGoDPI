package main

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"crypto/sha256"
	"encoding/binary"
	"encoding/hex"
	"net"
	"testing"
	"time"
)

func TestTgWsServerHandshake(t *testing.T) {
	port := 21443
	secretHex := DefaultTgWsSecretHex
	srv := NewTgWsServer(port, secretHex)
	if err := srv.Start(); err != nil {
		t.Fatalf("Failed to start TgWsServer: %v", err)
	}
	defer srv.Stop()

	// Connect client to local proxy
	client, err := net.DialTimeout("tcp", "127.0.0.1:21443", 2*time.Second)
	if err != nil {
		t.Fatalf("Failed to connect to TgWsServer: %v", err)
	}
	defer client.Close()

	// Generate client handshake for DC2 (intermediate: 0xeeeeeeee)
	var rnd [HandshakeLen]byte
	rand.Read(rnd[:])

	rawHex := secretHex
	if len(rawHex) == 34 {
		rawHex = rawHex[2:]
	}
	sec, _ := hex.DecodeString(rawHex)

	prekey := rnd[SkipLen : SkipLen+PrekeyLen]
	iv := rnd[SkipLen+PrekeyLen : SkipLen+PrekeyLen+IvLen]

	h := sha256.New()
	h.Write(prekey)
	h.Write(sec)
	key := h.Sum(nil)

	block, _ := aes.NewCipher(key)
	stream := cipher.NewCTR(block, iv)

	encrypted := make([]byte, HandshakeLen)
	stream.XORKeyStream(encrypted, rnd[:])

	// Tail: proto_tag + dc_idx + 2 random bytes
	var tailPlain [8]byte
	binary.BigEndian.PutUint32(tailPlain[:4], ProtoTagIntermediate)
	binary.LittleEndian.PutUint16(tailPlain[4:6], 2) // DC2
	rand.Read(tailPlain[6:8])

	for i := 0; i < 8; i++ {
		keystreamByte := encrypted[56+i] ^ rnd[56+i]
		rnd[56+i] = tailPlain[i] ^ keystreamByte
	}

	// Send handshake to server
	if _, err := client.Write(rnd[:]); err != nil {
		t.Fatalf("Failed to write handshake: %v", err)
	}

	// Wait briefly for server to connect upstream and establish tunnel
	time.Sleep(1 * time.Second)

	srv.mu.Lock()
	activeCount := len(srv.activeConns)
	srv.mu.Unlock()

	t.Logf("Active client conns on TgWsServer: %d", activeCount)
}
