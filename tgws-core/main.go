package main

import (
	"flag"
	"fmt"
	"log"
	"os"
	"os/signal"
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
)

func main() {
	flag.Parse()

	if *flagDns != "" {
		setPrimaryDnsServer(*flagDns)
	}
	globalTunEngine.SetMTU(*flagMtu)

	log.Printf("[tg-ws-proxy] Starting GoGoDPI Core v2 Daemon (PID=%d, MTU=%d, YT-WS=%d)", os.Getpid(), *flagMtu, *flagYoutubeWS)
	tgAddr := fmt.Sprintf("%s:%d", *flagHost, *flagPort)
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
