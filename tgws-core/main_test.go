package main

import (
	"net"
	"testing"
	"time"
)

func TestParseSniRangeAndTlsRecordSplit(t *testing.T) {
	sni, start, end := parseSniRange(FakeTlsGoogle)
	if sni != "www.google.com" {
		t.Fatalf("Expected SNI 'www.google.com', got %q", sni)
	}
	if start <= 5 || end <= start {
		t.Fatalf("Unexpected SNI offsets: start=%d, end=%d", start, end)
	}

	records := splitTlsRecords(FakeTlsGoogle, start+1-5)
	if len(records) != 2 {
		t.Fatalf("Expected 2 split TLS records, got %d", len(records))
	}
	if records[0][0] != 0x16 || records[1][0] != 0x16 {
		t.Errorf("Expected valid TLS handshake record headers (0x16)")
	}
	if len(records[0])+len(records[1])-10 != len(FakeTlsGoogle)-5 {
		t.Errorf("Split record payload lengths do not sum to original handshake length")
	}
}

func TestServerLifecycle(t *testing.T) {
	srv := NewTgWsServer(19443, "00112233445566778899aabbccddeeff")

	addr := "127.0.0.1:19443"
	if err := srv.Start(addr); err != nil {
		t.Fatalf("Failed to start server: %v", err)
	}

	conn, err := net.DialTimeout("tcp", addr, 2*time.Second)
	if err != nil {
		t.Fatalf("Failed to connect to running server: %v", err)
	}
	conn.Close()

	srv.Stop()

	time.Sleep(100 * time.Millisecond)
	l2, err := net.Listen("tcp", addr)
	if err != nil {
		t.Fatalf("Port was not freed after Stop(): %v", err)
	}
	l2.Close()
}

func TestPrivateHostBypassDetection(t *testing.T) {
	privateHosts := []string{"192.168.1.50", "10.0.0.1", "172.16.5.4", "169.254.1.10", "100.64.1.2", "127.0.0.1", "localhost", "nas.local"}
	for _, h := range privateHosts {
		if !isPrivateOrLocalHost(h) {
			t.Errorf("Expected %q to be treated as private/local LAN host", h)
		}
	}
	publicHosts := []string{"1.1.1.1", "8.8.8.8", "142.250.74.14", "www.youtube.com", "discord.com"}
	for _, h := range publicHosts {
		if isPrivateOrLocalHost(h) {
			t.Errorf("Expected %q NOT to be treated as private/local LAN host", h)
		}
	}
}

func TestExecuteByeDpiDesyncPreservesClientHelloStream(t *testing.T) {
	strategies := []string{
		"-s1+s -s3+s -s6+s -s12+s -r1+s -a1",
		"-q1 -a1",
		"-d-9+se -s1+s -s3+s -a1",
		"-O+s -r1+s -s1+s -a1",
		"-o1 -r-5+se -a1 -n \"google.com\" -f-1 -a1",
		"TV_ULTRA",
	}

	srv := NewDpiSocksServer("127.0.0.1:0", "DEFAULT")
	for _, strat := range strategies {
		clientEnd, serverEnd := net.Pipe()
		done := make(chan []byte, 1)
		go func() {
			var out []byte
			buf := make([]byte, 4096)
			for {
				n, err := serverEnd.Read(buf)
				if n > 0 {
					out = append(out, buf[:n]...)
				}
				if err != nil {
					break
				}
			}
			done <- out
		}()

		srv.executeByeDpiDesync(clientEnd, FakeTlsGoogle, strat, "rr4---sn-test.googlevideo.com")
		clientEnd.Close()
		received := <-done
		serverEnd.Close()

		// Reassemble handshake body across any valid TLS 0x16 records
		var handshakeBody []byte
		pos := 0
		for pos+5 <= len(received) {
			if received[pos] != 0x16 || received[pos+1] != 0x03 {
				t.Fatalf("Strategy %q emitted non-TLS record header at %d: %x", strat, pos, received[pos:pos+5])
			}
			recLen := int(received[pos+3])<<8 | int(received[pos+4])
			pos += 5
			if pos+recLen > len(received) {
				t.Fatalf("Strategy %q truncated TLS record (%d > %d)", strat, pos+recLen, len(received))
			}
			handshakeBody = append(handshakeBody, received[pos:pos+recLen]...)
			pos += recLen
		}
		if pos != len(received) {
			t.Fatalf("Strategy %q left %d trailing bytes", strat, len(received)-pos)
		}
		origBody := FakeTlsGoogle[5:]
		if string(handshakeBody) != string(origBody) {
			t.Fatalf("Strategy %q corrupted ClientHello bytes (got %dB, want %dB)", strat, len(handshakeBody), len(origBody))
		}
	}
}
