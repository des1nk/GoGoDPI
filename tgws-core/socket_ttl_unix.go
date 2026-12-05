//go:build !windows

package main

import (
	"runtime"
	"syscall"
)

const (
	linuxTCPMaxSeg      = 2
	linuxTCPCork        = 3
	linuxTCPWindowClamp = 10
)

func setSocketControlTTL(fd uintptr, ttl int) error {
	err := syscall.SetsockoptInt(int(fd), syscall.IPPROTO_IP, syscall.IP_TTL, ttl)
	if err != nil {
		if err6 := syscall.SetsockoptInt(int(fd), syscall.IPPROTO_IPV6, syscall.IPV6_UNICAST_HOPS, ttl); err6 == nil {
			return nil
		}
	}
	return err
}

func sendSocketControlOOB(fd uintptr, b byte) error {
	return syscall.Sendto(int(fd), []byte{b}, syscall.MSG_OOB, nil)
}

// setSocketControlMSS sets TCP_MAXSEG before connect() so Linux/Android advertises
// a smaller MSS in SYN and segments outgoing/incoming packets accordingly.
func setSocketControlMSS(fd uintptr, mss int) error {
	if mss < 64 || mss > 1460 {
		return nil
	}
	if runtime.GOOS != "linux" && runtime.GOOS != "android" {
		return nil
	}
	return syscall.SetsockoptInt(int(fd), syscall.IPPROTO_TCP, linuxTCPMaxSeg, mss)
}

// setSocketControlWindowClamp sets TCP_WINDOW_CLAMP on Linux/Android (non-root equivalent
// of zapret2 wssize). Setting clamp > 0 restricts the advertised TCP receive window;
// setting a large value (e.g. 524288) after ServerHello releases the clamp for full speed.
func setSocketControlWindowClamp(fd uintptr, clamp int) error {
	if clamp < 0 {
		return nil
	}
	if runtime.GOOS != "linux" && runtime.GOOS != "android" {
		return nil
	}
	return syscall.SetsockoptInt(int(fd), syscall.IPPROTO_TCP, linuxTCPWindowClamp, clamp)
}

func setSocketControlRcvBuf(fd uintptr, size int) error {
	if size <= 0 {
		return nil
	}
	return syscall.SetsockoptInt(int(fd), syscall.SOL_SOCKET, syscall.SO_RCVBUF, size)
}

func setSocketControlCork(fd uintptr, on bool) error {
	if runtime.GOOS != "linux" && runtime.GOOS != "android" {
		return nil
	}
	val := 0
	if on {
		val = 1
	}
	return syscall.SetsockoptInt(int(fd), syscall.IPPROTO_TCP, linuxTCPCork, val)
}
