package main

import (
	"fmt"
	"log"
	"sync"

	"github.com/xjasonlyu/tun2socks/v2/engine"
)

type TunEngine struct {
	mu      sync.Mutex
	running bool
	tunFd   int
	mtu     int
}

var globalTunEngine = &TunEngine{mtu: 1400}

func (t *TunEngine) SetMTU(mtu int) {
	t.mu.Lock()
	defer t.mu.Unlock()
	if mtu >= 1200 && mtu <= 1500 {
		t.mtu = mtu
	}
}

func (t *TunEngine) StartWithFd(fd int, socksAddr string) error {
	t.mu.Lock()
	defer t.mu.Unlock()

	if t.running {
		log.Printf("[TUN] Engine already running on fd=%d, stopping old instance", t.tunFd)
		engine.Stop()
		t.running = false
	}

	effMtu := t.mtu
	if effMtu < 1200 || effMtu > 1500 {
		effMtu = 1400
	}

	t.tunFd = fd
	key := &engine.Key{
		MTU:      effMtu,
		Device:   fmt.Sprintf("fd://%d", fd),
		Proxy:    fmt.Sprintf("socks5://%s", socksAddr),
		LogLevel: "warn",
	}

	log.Printf("[TUN] Starting tun2socks gVisor stack on fd://%d (MTU=%d) -> %s", fd, effMtu, key.Proxy)
	engine.Insert(key)
	engine.Start()
	t.running = true
	log.Printf("[TUN] tun2socks stack successfully active on fd=%d (MTU=%d)", fd, effMtu)
	return nil
}

func (t *TunEngine) Stop() {
	t.mu.Lock()
	defer t.mu.Unlock()
	if !t.running {
		return
	}
	log.Printf("[TUN] Stopping tun2socks stack")
	engine.Stop()
	t.running = false
}
