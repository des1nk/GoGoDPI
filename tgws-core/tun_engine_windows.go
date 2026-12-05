//go:build windows

package main

import "log"

func StartTunFdListener(socksAddr string) {
	log.Println("[TUN] Windows stub: TUN listener over SCM_RIGHTS not supported on Windows")
}
