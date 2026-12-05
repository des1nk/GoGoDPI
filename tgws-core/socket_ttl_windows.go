//go:build windows

package main

import "syscall"

func setSocketControlTTL(fd uintptr, ttl int) error {
	err := syscall.SetsockoptInt(syscall.Handle(fd), syscall.IPPROTO_IP, syscall.IP_TTL, ttl)
	if err != nil {
		if err6 := syscall.SetsockoptInt(syscall.Handle(fd), syscall.IPPROTO_IPV6, syscall.IPV6_UNICAST_HOPS, ttl); err6 == nil {
			return nil
		}
	}
	return err
}

func sendSocketControlOOB(fd uintptr, b byte) error {
	return nil
}

func setSocketControlMSS(fd uintptr, mss int) error {
	return nil
}

// setSocketControlWindowClamp approximates TCP_WINDOW_CLAMP on Windows via SO_RCVBUF
// (used for host testing; Linux/Android uses native TCP_WINDOW_CLAMP).
func setSocketControlWindowClamp(fd uintptr, clamp int) error {
	if clamp <= 0 {
		return nil
	}
	return syscall.SetsockoptInt(syscall.Handle(fd), syscall.SOL_SOCKET, syscall.SO_RCVBUF, clamp)
}

func setSocketControlRcvBuf(fd uintptr, size int) error {
	if size <= 0 {
		return nil
	}
	return syscall.SetsockoptInt(syscall.Handle(fd), syscall.SOL_SOCKET, syscall.SO_RCVBUF, size)
}

func setSocketControlCork(fd uintptr, on bool) error {
	return nil
}
