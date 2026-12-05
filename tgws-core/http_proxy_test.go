package main

import (
	"bufio"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"net/url"
	"testing"
	"time"
)

func TestHttpProxyConnect(t *testing.T) {
	// 1. Create a dummy target echo server
	targetServer := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("X-Custom-Echo", "TelegramSuccess")
		fmt.Fprintln(w, "EchoResponseFromTarget")
	}))
	defer targetServer.Close()

	targetURL, err := url.Parse(targetServer.URL)
	if err != nil {
		t.Fatalf("Failed to parse target URL: %v", err)
	}

	// 2. Start DpiSocksServer and HttpProxyServer
	socksAddr := "127.0.0.1:21080"
	httpAddr := "127.0.0.1:28080"

	socks := NewDpiSocksServer(socksAddr, "TLS_REC_SPLIT")
	if err := socks.Start(); err != nil {
		t.Fatalf("Failed to start socks server: %v", err)
	}
	defer socks.Stop()

	httpProxy := NewHttpProxyServer(httpAddr, socks)
	socks.SetHttpServer(httpProxy)
	if err := httpProxy.Start(); err != nil {
		t.Fatalf("Failed to start http proxy: %v", err)
	}
	defer httpProxy.Stop()

	time.Sleep(50 * time.Millisecond)

	// 3. Test HTTP CONNECT via dedicated port 28080
	conn, err := net.DialTimeout("tcp", httpAddr, 2*time.Second)
	if err != nil {
		t.Fatalf("Failed to dial HTTP proxy: %v", err)
	}
	defer conn.Close()

	// Send CONNECT
	fmt.Fprintf(conn, "CONNECT %s HTTP/1.1\r\nHost: %s\r\nProxy-Connection: keep-alive\r\n\r\n", targetURL.Host, targetURL.Host)

	br := bufio.NewReader(conn)
	statusLine, err := br.ReadString('\n')
	if err != nil {
		t.Fatalf("Failed to read CONNECT response: %v", err)
	}
	if statusLine != "HTTP/1.1 200 Connection Established\r\n" {
		t.Fatalf("Unexpected status line: %q", statusLine)
	}

	// Read headers
	for {
		line, err := br.ReadString('\n')
		if err != nil || line == "\r\n" {
			break
		}
	}

	// Now send a plain HTTP GET through the established tunnel
	fmt.Fprintf(conn, "GET / HTTP/1.1\r\nHost: %s\r\nConnection: close\r\n\r\n", targetURL.Host)

	resp, err := http.ReadResponse(br, nil)
	if err != nil {
		t.Fatalf("Failed to read response from tunnel: %v", err)
	}
	defer resp.Body.Close()

	bodyBytes, _ := io.ReadAll(resp.Body)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("Expected 200 OK, got: %d", resp.StatusCode)
	}
	if resp.Header.Get("X-Custom-Echo") != "TelegramSuccess" {
		t.Fatalf("Expected header X-Custom-Echo, got: %s", resp.Header.Get("X-Custom-Echo"))
	}
	t.Logf("Successfully tunneled HTTP CONNECT request! Body: %s", string(bodyBytes))

	// 4. Test Dual Protocol on SOCKS port 21080 using HTTP CONNECT!
	dualConn, err := net.DialTimeout("tcp", socksAddr, 2*time.Second)
	if err != nil {
		t.Fatalf("Failed to dial SOCKS port for HTTP test: %v", err)
	}
	defer dualConn.Close()

	fmt.Fprintf(dualConn, "CONNECT %s HTTP/1.1\r\nHost: %s\r\n\r\n", targetURL.Host, targetURL.Host)
	dualBr := bufio.NewReader(dualConn)
	dualStatus, err := dualBr.ReadString('\n')
	if err != nil {
		t.Fatalf("Failed to read dual protocol response: %v", err)
	}
	if dualStatus != "HTTP/1.1 200 Connection Established\r\n" {
		t.Fatalf("Unexpected dual protocol status: %q", dualStatus)
	}
	t.Logf("Dual SOCKS5/HTTP port successfully accepted HTTP CONNECT!")
}
