//go:build unix || linux

package main

import (
	"log"
	"net"
	"syscall"
)

// StartTunFdListener listens on abstract Unix domain socket @tgws_tun.sock for TUN fd
func StartTunFdListener(socksAddr string) {
	// @ denotes abstract socket in Linux/Android
	addr, err := net.ResolveUnixAddr("unix", "@tgws_tun.sock")
	if err != nil {
		log.Printf("[TUN] Failed to resolve abstract unix socket: %v", err)
		return
	}

	l, err := net.ListenUnix("unix", addr)
	if err != nil {
		log.Printf("[TUN] Failed to listen on @tgws_tun.sock: %v", err)
		return
	}
	defer l.Close()

	log.Println("[TUN] Listening on abstract unix socket @tgws_tun.sock for Android VpnService TUN fd")

	for {
		conn, err := l.AcceptUnix()
		if err != nil {
			return
		}

		buf := make([]byte, 32)
		oob := make([]byte, syscall.CmsgSpace(4))

		_, oobn, _, _, err := conn.ReadMsgUnix(buf, oob)
		if err == nil && oobn > 0 {
			msgs, err := syscall.ParseSocketControlMessage(oob[:oobn])
			if err == nil && len(msgs) > 0 {
				fds, err := syscall.ParseUnixRights(&msgs[0])
				if err == nil && len(fds) > 0 {
					tunFd := fds[0]
					log.Printf("[TUN] Received SCM_RIGHTS TUN fd: %d", tunFd)
					go func(fd int) {
						if err := globalTunEngine.StartWithFd(fd, socksAddr); err != nil {
							log.Printf("[TUN] Failed to start tun engine: %v", err)
						}
					}(tunFd)
				}
			}
		}
		conn.Close()
	}
}
