package main

import (
	"bytes"
	"encoding/binary"
	"io"
	"net"
	"strings"
	"testing"
	"time"
)

func buildSyntheticClientHello(sni string) []byte {
	// Build a minimal RFC 5246 TLS 1.2 ClientHello with an SNI extension.
	sniBytes := []byte(sni)
	// SNI extension body: listLen(2) + type(1)=0 + nameLen(2) + name
	sniList := make([]byte, 2+1+2+len(sniBytes))
	binary.BigEndian.PutUint16(sniList[0:2], uint16(1+2+len(sniBytes)))
	sniList[2] = 0x00
	binary.BigEndian.PutUint16(sniList[3:5], uint16(len(sniBytes)))
	copy(sniList[5:], sniBytes)

	// Extension header: type(2)=0x0000 + len(2) + body
	ext := make([]byte, 4+len(sniList))
	binary.BigEndian.PutUint16(ext[0:2], 0x0000)
	binary.BigEndian.PutUint16(ext[2:4], uint16(len(sniList)))
	copy(ext[4:], sniList)

	// ClientHello body: ver(2) + random(32) + sessLen(1)=0 + cipherLen(2)=2 + cipher(2) + compLen(1)=1 + comp(1)=0 + extLen(2) + ext
	body := make([]byte, 0, 128+len(ext))
	body = append(body, 0x03, 0x03)
	body = append(body, make([]byte, 32)...)
	body = append(body, 0x00)       // session id len
	body = append(body, 0x00, 0x02) // cipher suites len
	body = append(body, 0x13, 0x01) // TLS_AES_128_GCM_SHA256
	body = append(body, 0x01, 0x00) // compression methods
	extLenBuf := make([]byte, 2)
	binary.BigEndian.PutUint16(extLenBuf, uint16(len(ext)))
	body = append(body, extLenBuf...)
	body = append(body, ext...)

	// Handshake header: type(1)=0x01 + len(3)
	hs := make([]byte, 4+len(body))
	hs[0] = 0x01
	hs[1] = byte((len(body) >> 16) & 0xff)
	hs[2] = byte((len(body) >> 8) & 0xff)
	hs[3] = byte(len(body) & 0xff)
	copy(hs[4:], body)

	// TLS Record header: 0x16 0x03 0x01 + len(2)
	rec := make([]byte, 5+len(hs))
	rec[0] = 0x16
	rec[1] = 0x03
	rec[2] = 0x01
	binary.BigEndian.PutUint16(rec[3:5], uint16(len(hs)))
	copy(rec[5:], hs)
	return rec
}

func TestParseTlsHelloMetaAndZapret2Markers(t *testing.T) {
	hello := buildSyntheticClientHello("rr2---sn-8ph2xajvh-n8vs.googlevideo.com")
	meta := parseTlsHelloMeta(hello)

	if meta.SNI != "rr2---sn-8ph2xajvh-n8vs.googlevideo.com" {
		t.Fatalf("unexpected SNI: %q", meta.SNI)
	}
	if string(hello[meta.HostStart:meta.HostEnd]) != meta.SNI {
		t.Fatalf("HostStart..HostEnd mismatch: %q", string(hello[meta.HostStart:meta.HostEnd]))
	}
	if got := string(hello[meta.SLDStart:meta.SLDEnd]); got != "googlevideo" {
		t.Fatalf("expected SLD 'googlevideo', got %q", got)
	}
	if meta.MidSLD <= meta.SLDStart || meta.MidSLD >= meta.SLDEnd {
		t.Fatalf("MidSLD out of bounds: sld=%d..%d mid=%d", meta.SLDStart, meta.SLDEnd, meta.MidSLD)
	}
	if meta.SNIExtStart <= 0 || meta.SNIExtStart >= meta.HostStart {
		t.Fatalf("SNIExtStart invalid: ext=%d host=%d", meta.SNIExtStart, meta.HostStart)
	}

	// Verify zapret2 named marker offsets
	pSld, ok := parseDesyncPos("sld+2", meta, len(hello))
	if !ok || pSld != meta.SLDStart+2 {
		t.Fatalf("sld+2 failed: got=%d ok=%v want=%d", pSld, ok, meta.SLDStart+2)
	}
	pMid, ok := parseDesyncPos("midsld+1", meta, len(hello))
	if !ok || pMid != meta.MidSLD+1 {
		t.Fatalf("midsld+1 failed: got=%d ok=%v want=%d", pMid, ok, meta.MidSLD+1)
	}
	pEnd, ok := parseDesyncPos("endhost-3", meta, len(hello))
	if !ok || pEnd != meta.HostEnd-3 {
		t.Fatalf("endhost-3 failed: got=%d ok=%v want=%d", pEnd, ok, meta.HostEnd-3)
	}
	pBye, ok := parseDesyncPos("-5+se", meta, len(hello))
	if !ok || pBye != meta.HostEnd-5 {
		t.Fatalf("-5+se failed: got=%d ok=%v want=%d", pBye, ok, meta.HostEnd-5)
	}
}

func TestParseDesyncPlanCoreV2AndLegacy(t *testing.T) {
	plan := ParseDesyncPlan("wssize=2048 mss=140 disorder=1,sld+2,midsld,endhost-3 tlsrec=host+1,endhost-5 tlsver=0301 ttl=2 delay=3 http=hostcase,domcase,methodeol quic=fake qblob=rutube qrep=6 qttl=3 udp=fake urep=5 uttl=2 udplen=32 ytws=2")
	if plan.WindowClamp != 2048 || plan.MSS != 140 {
		t.Fatalf("unexpected TCP opts: wssize=%d mss=%d", plan.WindowClamp, plan.MSS)
	}
	if len(plan.DisorderTokens) != 4 || plan.DisorderTokens[1] != "sld+2" {
		t.Fatalf("unexpected disorder tokens: %v", plan.DisorderTokens)
	}
	if len(plan.RecSplitTokens) != 2 || plan.TlsRecVersion != 0x0301 {
		t.Fatalf("unexpected tlsrec/tlsver: %v / 0x%x", plan.RecSplitTokens, plan.TlsRecVersion)
	}
	if !plan.HttpHostCase || !plan.HttpDomCase || !plan.HttpMethodEol || plan.HttpUnixEol {
		t.Fatalf("unexpected http flags: %+v", plan)
	}
	if plan.QuicMode != "fake" || plan.QuicBlob != "rutube" || plan.QuicRepeat != 6 || plan.QuicTTL != 3 || plan.UdpPadLen != 32 {
		t.Fatalf("unexpected quic/udp opts: %+v", plan)
	}
	if plan.YoutubeWSMode != 2 {
		t.Fatalf("expected ytws=2, got %d", plan.YoutubeWSMode)
	}

	// Verify legacy ByeDPI flags still parse cleanly
	leg := ParseDesyncPlan("-d3 -r4 -r6 -r8 -r10 -r1+s -r-5+se -a2")
	if len(leg.DisorderTokens) != 1 || leg.DisorderTokens[0] != "3" || len(leg.RecSplitTokens) != 6 || leg.DelayMs != 2 {
		t.Fatalf("legacy plan parse mismatch: %+v", leg)
	}
}

func TestExecuteDesyncPlanPreservesTlsStreamIntegrity(t *testing.T) {
	hello := buildSyntheticClientHello("www.youtube.com")
	strategies := []string{
		"wssize=2048 disorder=1,midsld tlsrec=host+1,endhost-5 delay=1",
		"disorder=1,sld+2,midsld+2,endhost-3 delay=1",
		"mss=88 tlsrec=1,sld,midsld split=host+1,endhost-3 delay=1",
		"-d7 -r8 -r1+s -r-9+se -r-5+se -s1+s -s3+s -s6+s -a1",
		"-q1 -r1+s -r-5+se -s1+s -s3+s -a1",
	}

	srv := NewDpiSocksServer("127.0.0.1:0", "BYEDPI_DEFAULT")
	for _, strat := range strategies {
		c1, c2 := net.Pipe()
		done := make(chan []byte, 1)
		go func() {
			data, _ := io.ReadAll(c2)
			done <- data
		}()

		plan := ParseDesyncPlan(strat)
		srv.executeDesyncPlan(c1, hello, plan, "www.youtube.com", 443)
		_ = c1.Close()

		received := <-done
		_ = c2.Close()

		// Reassemble all TLS handshake records from received bytes and verify exact ClientHello body equality
		var reassembled []byte
		pos := 0
		recordCount := 0
		for pos+5 <= len(received) {
			if received[pos] != 0x16 || received[pos+1] != 0x03 {
				t.Fatalf("strategy %q emitted invalid TLS record header at %d: %x", strat, pos, received[pos:pos+5])
			}
			rLen := int(binary.BigEndian.Uint16(received[pos+3 : pos+5]))
			if pos+5+rLen > len(received) {
				t.Fatalf("strategy %q truncated TLS record: need %d have %d", strat, pos+5+rLen, len(received))
			}
			reassembled = append(reassembled, received[pos+5:pos+5+rLen]...)
			pos += 5 + rLen
			recordCount++
		}
		if pos != len(received) {
			t.Fatalf("strategy %q had %d trailing bytes", strat, len(received)-pos)
		}
		if !bytes.Equal(reassembled, hello[5:]) {
			t.Fatalf("strategy %q corrupted ClientHello handshake body (got %d bytes, want %d)", strat, len(reassembled), len(hello[5:]))
		}
		if len(plan.RecSplitTokens) > 0 && recordCount < 2 {
			t.Fatalf("strategy %q expected >=2 TLS records, got %d", strat, recordCount)
		}
	}
}

func TestMutateHttpPayload(t *testing.T) {
	req := []byte("GET / HTTP/1.1\r\nHost: www.youtube.com\r\nUser-Agent: test\r\n\r\n")
	plan := ParseDesyncPlan("http=hostcase,domcase,methodeol")
	mut := string(mutateHttpPayload(req, plan))
	if !strings.HasPrefix(mut, "\r\nGET / HTTP/1.1\r\n") {
		t.Fatalf("methodeol failed: %q", mut)
	}
	if !strings.Contains(mut, "hoSt: WwW.YoUtUbE.CoM\r\n") {
		t.Fatalf("hostcase+domcase failed: %q", mut)
	}
}

func TestServiceProfileAndHostWinnerCache(t *testing.T) {
	if p := classifyServiceProfile("rr4---sn-8ph2xajvh-n8vs.googlevideo.com", "", 443); p != ProfileGooglevideo {
		t.Fatalf("expected ProfileGooglevideo, got %v", p)
	}
	if p := classifyServiceProfile("192.178.40.6", "i.ytimg.com", 443); p != ProfileYouTubeThumb {
		t.Fatalf("expected ProfileYouTubeThumb, got %v", p)
	}
	if p := classifyServiceProfile("1.2.3.4", "discord.media", 2053); p != ProfileDiscordMedia {
		t.Fatalf("expected ProfileDiscordMedia, got %v", p)
	}
	thumbPlan := ParseDesyncPlan("disorder=5 tlsrec=2,6,host+1,endhost-9").EffectivePlanForHost("192.178.40.6", "i.ytimg.com", 443, 1, false)
	if len(thumbPlan.DisorderTokens) != 0 || len(thumbPlan.RecSplitTokens) < 3 {
		t.Fatalf("expected zero-disorder midsld tlsrec plan for i.ytimg.com, got %+v", thumbPlan)
	}

	cache := NewHostWinnerCache(50*time.Millisecond, 2)
	cache.Set("a.googlevideo.com", "stratA")
	cache.Set("b.googlevideo.com", "stratB")
	if v, ok := cache.Get("A.GOOGLEVIDEO.COM"); !ok || v != "stratA" {
		t.Fatalf("cache lookup failed: %q %v", v, ok)
	}
	cache.Set("c.googlevideo.com", "stratC")
	if cache.Len() > 2 {
		t.Fatalf("cache exceeded maxSize: %d", cache.Len())
	}
	time.Sleep(60 * time.Millisecond)
	if _, ok := cache.Get("c.googlevideo.com"); ok {
		t.Fatalf("expected TTL expiry")
	}
}

func TestUdpProtocolClassifiers(t *testing.T) {
	if !isQuicInitial(FakeQuicGoogle) {
		t.Fatalf("expected FakeQuicGoogle to be detected as QUIC Initial")
	}
	if !isQuicInitial(FakeQuicRutube) {
		t.Fatalf("expected FakeQuicRutube to be detected as QUIC Initial")
	}
	if !isStunOrDiscordVoice(FakeStun, 3478) {
		t.Fatalf("expected FakeStun to be detected as STUN")
	}
	if !isStunOrDiscordVoice([]byte{1, 2, 3, 4}, 50005) {
		t.Fatalf("expected Discord Voice port 50005 to be detected")
	}
}

func TestDeadAndHealthyIpCaches(t *testing.T) {
	dead := NewDeadIpCache(50*time.Millisecond, 2)
	dead.MarkDead("142.251.148.6")
	dead.MarkDead("142.251.149.6")
	if !dead.IsDead("142.251.148.6") || dead.IsDead("142.251.144.6") {
		t.Fatalf("DeadIpCache basic lookup mismatch")
	}
	dead.MarkDead("192.178.40.6")
	if dead.Len() > 2 {
		t.Fatalf("DeadIpCache exceeded maxSize: %d", dead.Len())
	}
	time.Sleep(60 * time.Millisecond)
	if dead.IsDead("192.178.40.6") {
		t.Fatalf("expected DeadIpCache TTL expiry")
	}

	healthy := NewHealthyIpCache(50*time.Millisecond, 2)
	healthy.Set("I.YTIMG.COM", "142.251.144.6")
	if ip, ok := healthy.Get("i.ytimg.com"); !ok || ip != "142.251.144.6" {
		t.Fatalf("HealthyIpCache lookup failed: %q %v", ip, ok)
	}
	healthy.DeleteIfIp("142.251.144.6")
	if _, ok := healthy.Get("i.ytimg.com"); ok {
		t.Fatalf("expected DeleteIfIp to evict entry")
	}
}

func TestPickAlternateIPsStridingAndThumbPeerFallback(t *testing.T) {
	origLookup := dnsLookupAllFunc
	defer func() { dnsLookupAllFunc = origLookup }()

	dnsLookupAllFunc = func(host string) ([]string, error) {
		switch host {
		case "i.ytimg.com":
			return []string{
				"142.251.148.6", "142.251.149.6", "192.178.40.6", "192.178.41.6",
				"142.251.146.6", "142.251.144.6", "142.251.145.6", "142.251.147.6",
			}, nil
		case "yt3.ggpht.com":
			return []string{"108.177.14.198"}, nil
		case "example.com":
			return []string{"93.184.216.34"}, nil
		default:
			return nil, nil
		}
	}

	srv := NewDpiSocksServer("127.0.0.1:0", "BYEDPI_DEFAULT")
	alts := srv.pickAlternateIPs("i.ytimg.com", "142.251.148.6", 4)
	if len(alts) != 4 {
		t.Fatalf("expected 4 alternate IPs for i.ytimg.com, got %v", alts)
	}
	// Verify striding spans across the pool and includes the GFE peer IP
	hasHealthyPoolIp := false
	hasGfePeerIp := false
	for _, ip := range alts {
		if ip == "142.251.148.6" {
			t.Fatalf("excluded dead IP returned in alternates: %v", alts)
		}
		if ip == "142.251.144.6" || ip == "142.251.145.6" || ip == "142.251.147.6" {
			hasHealthyPoolIp = true
		}
		if ip == "108.177.14.198" {
			hasGfePeerIp = true
		}
	}
	if !hasHealthyPoolIp || !hasGfePeerIp {
		t.Fatalf("expected both strided healthy IP and GFE peer fallback in %v", alts)
	}

	// Non-thumbnail domains must NEVER receive Google Frontend peer IPs
	nonThumbAlts := srv.pickAlternateIPs("example.com", "93.184.216.34", 3)
	if len(nonThumbAlts) != 0 {
		t.Fatalf("expected no peer fallback for non-thumbnail domain, got %v", nonThumbAlts)
	}
}

func TestWaitServerHelloAlternateIpFailover(t *testing.T) {
	// Blackhole listener on 127.0.0.1 accepts TCP and hangs (simulates TSPU-blocked i.ytimg.com edge)
	deadLn, err := net.Listen("tcp4", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("dead listen failed: %v", err)
	}
	defer deadLn.Close()
	_, portStr, _ := net.SplitHostPort(deadLn.Addr().String())

	// Healthy listener on 127.0.0.2 on the SAME port replies with valid TLS ServerHello bytes
	healthyLn, err := net.Listen("tcp4", net.JoinHostPort("127.0.0.2", portStr))
	if err != nil {
		t.Skipf("loopback secondary IP 127.0.0.2 unavailable on this host: %v", err)
	}
	defer healthyLn.Close()

	go func() {
		for {
			c, err := deadLn.Accept()
			if err != nil {
				return
			}
			go func(conn net.Conn) {
				defer conn.Close()
				// Read and drop silently to trigger ServerHello timeout
				_, _ = io.Copy(io.Discard, conn)
			}(c)
		}
	}()

	fakeServerHello := []byte{0x16, 0x03, 0x03, 0x00, 0x05, 0x02, 0x00, 0x00, 0x01, 0xAA}
	go func() {
		for {
			c, err := healthyLn.Accept()
			if err != nil {
				return
			}
			go func(conn net.Conn) {
				defer conn.Close()
				buf := make([]byte, 2048)
				_ = conn.SetReadDeadline(time.Now().Add(2 * time.Second))
				if n, _ := conn.Read(buf); n > 0 {
					_, _ = conn.Write(fakeServerHello)
				}
				time.Sleep(500 * time.Millisecond)
			}(c)
		}
	}()

	origLookup := dnsLookupAllFunc
	defer func() { dnsLookupAllFunc = origLookup }()
	dnsLookupAllFunc = func(host string) ([]string, error) {
		if host == "i.ytimg.com" {
			return []string{"127.0.0.1", "127.0.0.2"}, nil
		}
		return nil, nil
	}

	srv := NewDpiSocksServer("127.0.0.1:0", "BYEDPI_DEFAULT")
	hello := buildSyntheticClientHello("i.ytimg.com")
	deadConn, err := net.DialTimeout("tcp4", deadLn.Addr().String(), 2*time.Second)
	if err != nil {
		t.Fatalf("dial dead failed: %v", err)
	}
	_, _ = deadConn.Write(hello)

	portNum := deadLn.Addr().(*net.TCPAddr).Port
	recoveredConn, firstBytes, ok := srv.waitServerHelloOrRecover(
		deadConn, hello, "BYEDPI_DEFAULT", "127.0.0.1", "i.ytimg.com", portStr, portNum, false, 1,
	)
	if !ok || recoveredConn == nil {
		t.Fatalf("expected alternate-IP failover recovery to succeed")
	}
	defer recoveredConn.Close()

	if !bytes.Equal(firstBytes, fakeServerHello) {
		t.Fatalf("unexpected recovered bytes: %x", firstBytes)
	}
	if !srv.deadIps.IsDead("127.0.0.1") {
		t.Fatalf("expected 127.0.0.1 to be marked dead after alternate-IP failover")
	}
	if hip, ok := srv.healthyIps.Get("i.ytimg.com"); !ok || hip != "127.0.0.2" {
		t.Fatalf("expected HealthyIpCache[i.ytimg.com]=127.0.0.2, got %q (%v)", hip, ok)
	}
	if srv.stats.IpFailoverRecovered.Load() != 1 {
		t.Fatalf("expected IpFailoverRecovered=1, got %d", srv.stats.IpFailoverRecovered.Load())
	}
}
