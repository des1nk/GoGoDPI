package main

import (
	"encoding/json"
	"flag"
	"fmt"
	"log"
	"net"
	"net/http"
	"os"
	"os/signal"
	"strings"
	"syscall"
	"time"
)

var (
	flagHost      = flag.String("host", "0.0.0.0", "Listening IP address")
	flagPort      = flag.Int("port", 1443, "Listening TCP port for Telegram MTProto WS Proxy")
	flagSocksPort = flag.Int("socks-port", 1080, "Listening TCP port for GoGoDPI SOCKS5 Proxy")
	flagHttpPort  = flag.Int("http-port", 8080, "Listening TCP port for Telegram & HTTP CONNECT Proxy")
	flagStrategy  = flag.String("strategy", "BYEDPI_DEFAULT", "Active GoGoDPI bypass strategy")
	flagSecret    = flag.String("secret", "00000000000000000000000000000000", "32-hex character MTProto secret")
	flagDpiArgs   = flag.String("dpi-args", "", "DPI desync strategy raw arguments")
	flagDns       = flag.String("dns", "8.8.8.8", "Preferred upstream DNS IPv4 address")
	flagMtu       = flag.Int("mtu", 1400, "TUN interface MTU for tun2socks alignment")
	flagYoutubeWS = flag.Int("ytws", 1, "YouTube GooglevideoWS mode (0=off, 1=ws-disorder, 2=ws-disorder2)")
	flagTunFd     = flag.Int("tun-fd", -1, "Android VpnService TUN file descriptor")
	flagTestRun   = flag.Bool("test-run", false, "Run self-check and exit immediately")
	flagTgOnly    = flag.Bool("tg-only", false, "Run only Telegram MTProto WebSocket proxy without SOCKS5/HTTP/TUN")
)

func startTgOnlyControlServer(addr string, tgSrv *TgWsServer, tgPort int) *http.Server {
	ln, err := net.Listen("tcp", addr)
	if err != nil {
		log.Printf("[TG-ONLY] Control API unavailable on %s: %v", addr, err)
		return nil
	}

	mux := http.NewServeMux()
	mux.HandleFunc("/ping", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]interface{}{
			"status":       "alive",
			"mode":         "tg_only",
			"core_version": "2.0",
			"tg_port":      tgPort,
		})
	})
	mux.HandleFunc("/stats", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		st := tgSrv.StatsSnapshot()
		_ = json.NewEncoder(w).Encode(map[string]interface{}{
			"core_version":    "2.0",
			"mode":            "tg_only",
			"tg_port":         tgPort,
			"tg_active_conns": st.ActiveConns,
			"tg_total_conns":  st.TotalConns,
			"tg_ws_direct":    st.WsDirectConns,
			"tg_cf_fallback":  st.CfFallbackConns,
			"tg_tcp_fallback": st.TcpFallbackConns,
			"tg_pool_ready":   st.PoolReady,
		})
	})
	mux.HandleFunc("/dns", func(w http.ResponseWriter, r *http.Request) {
		dnsIp := strings.TrimSpace(r.URL.Query().Get("ip"))
		if dnsIp != "" {
			setPrimaryDnsServer(dnsIp)
		}
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]interface{}{
			"status": "ok",
			"mode":   "tg_only",
			"dns":    dnsIp,
		})
	})

	srv := &http.Server{Handler: mux}
	go func() {
		if err := srv.Serve(ln); err != nil && err != http.ErrServerClosed {
			log.Printf("[TG-ONLY] Control API error: %v", err)
		}
	}()
	log.Printf("[TG-ONLY] Control API listening on %s", ln.Addr().String())
	return srv
}

func main() {
	flag.Parse()

	if *flagDns != "" {
		setPrimaryDnsServer(*flagDns)
	}
	tgAddr := fmt.Sprintf("%s:%d", *flagHost, *flagPort)

	if *flagTgOnly && !*flagTestRun {
		log.Printf("[tg-ws-proxy] Starting GoGoDPI Telegram-Only Daemon (PID=%d, Port=%d)", os.Getpid(), *flagPort)
		tgSrv := NewTgWsServer(*flagPort, *flagSecret)
		if err := tgSrv.StartAddr(tgAddr); err != nil {
			log.Fatalf("[TG-WS] Failed to bind %s in tg-only mode: %v", tgAddr, err)
		}
		ctrlSrv := startTgOnlyControlServer("127.0.0.1:1081", tgSrv, *flagPort)

		sigChan := make(chan os.Signal, 1)
		signal.Notify(sigChan, os.Interrupt, syscall.SIGTERM, syscall.SIGINT)
		sig := <-sigChan
		log.Printf("[daemon] Received signal %v, shutting down Telegram-only daemon...", sig)

		if ctrlSrv != nil {
			_ = ctrlSrv.Close()
		}
		tgSrv.Stop()
		log.Println("[daemon] Shutdown complete. Telegram proxy port released.")
		return
	}

	globalTunEngine.SetMTU(*flagMtu)

	log.Printf("[tg-ws-proxy] Starting GoGoDPI Core v2 Daemon (PID=%d, MTU=%d, YT-WS=%d)", os.Getpid(), *flagMtu, *flagYoutubeWS)
	socksAddr := fmt.Sprintf("%s:%d", *flagHost, *flagSocksPort)

	// 1. Start Telegram MTProto WebSocket Proxy
	tgSrv := NewTgWsServer(*flagPort, *flagSecret)
	if *flagTestRun {
		err := tgSrv.StartAddr(tgAddr)
		if err != nil {
			log.Fatalf("Test run failed to bind %s: %v", tgAddr, err)
		}
		time.Sleep(50 * time.Millisecond)
		tgSrv.Stop()
		log.Println("[tg-ws-proxy] Test run completed successfully")
		os.Exit(0)
	}

	if err := tgSrv.StartAddr(tgAddr); err != nil {
		log.Printf("[TG-WS] Note: TG proxy port %s in use or error: %v", tgAddr, err)
	}

	// 2. Start GoGoDPI Core v2 SOCKS5 bypass Proxy
	activeStrat := *flagStrategy
	if *flagDpiArgs != "" {
		activeStrat = *flagDpiArgs
	}
	socksServer := NewDpiSocksServer(socksAddr, activeStrat)
	socksServer.SetYoutubeWSMode(*flagYoutubeWS)
	socksServer.SetTgWsServer(tgSrv)
	if err := socksServer.Start(); err != nil {
		log.Printf("[SOCKS5] Error binding SOCKS5 on %s: %v", socksAddr, err)
	}

	// 3. Start Telegram & General HTTP CONNECT Proxy
	httpAddr := fmt.Sprintf("%s:%d", *flagHost, *flagHttpPort)
	httpServer := NewHttpProxyServer(httpAddr, socksServer)
	socksServer.SetHttpServer(httpServer)
	if err := httpServer.Start(); err != nil {
		log.Printf("[HTTP-PROXY] Error binding HTTP proxy on %s: %v", httpAddr, err)
	}

	// 4. Start TUN listener for Android VpnService
	go StartTunFdListener(socksAddr)

	if *flagTunFd > 0 {
		log.Printf("[TUN] Starting directly with CLI tun-fd: %d", *flagTunFd)
		go globalTunEngine.StartWithFd(*flagTunFd, socksAddr)
	}

	sigChan := make(chan os.Signal, 1)
	signal.Notify(sigChan, os.Interrupt, syscall.SIGTERM, syscall.SIGINT)

	sig := <-sigChan
	log.Printf("[daemon] Received signal %v, shutting down cleanly...", sig)

	globalTunEngine.Stop()
	httpServer.Stop()
	socksServer.Stop()
	tgSrv.Stop()

	log.Println("[daemon] Shutdown complete. All ports and descriptors released.")
}
