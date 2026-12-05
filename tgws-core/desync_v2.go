package main

import (
	"bytes"
	"encoding/binary"
	"fmt"
	"log"
	"net"
	"sort"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

// ServiceProfile classifies connections for zapret2-style multi-profile DPI routing.
type ServiceProfile int

const (
	ProfileGeneral ServiceProfile = iota
	ProfileGooglevideo
	ProfileYouTubeThumb
	ProfileYouTubeWeb
	ProfileDiscordMedia
)

func (p ServiceProfile) String() string {
	switch p {
	case ProfileGooglevideo:
		return "googlevideo"
	case ProfileYouTubeThumb:
		return "yt_thumbs"
	case ProfileYouTubeWeb:
		return "youtube"
	case ProfileDiscordMedia:
		return "discord"
	default:
		return "general"
	}
}

// TlsHelloMeta contains zapret2-compatible semantic marker positions inside a TLS ClientHello.
type TlsHelloMeta struct {
	SNI         string
	SNIExtStart int // offset of SNI extension header (0x00 0x00)
	HostStart   int // offset of first byte of hostname (host / +s)
	HostEnd     int // offset immediately after hostname (endhost / +se)
	SLDStart    int // start of second-level domain (sld), e.g. "googlevideo" in "rr2---sn-x.googlevideo.com"
	MidSLD      int // middle of second-level domain (midsld)
	SLDEnd      int // end of second-level domain (endsld), before ".com"
}

// DesyncPlan represents a parsed Core v2 multi-stage DPI desynchronization pipeline.
type DesyncPlan struct {
	RawArgs string

	// Pre-connect TCP options (non-root Linux/Android kernel controls)
	WindowClamp int // wssize=<bytes>, e.g. 2048..8192 (auto-unclamped after ServerHello)
	MSS         int // mss=<bytes>, e.g. 88, 140, 536

	// TLS / TCP desync actions
	RecSplitTokens []string // tlsrec=... / -r...
	SplitTokens    []string // split=... / -s...
	DisorderTokens []string // disorder=... / -d...
	OobToken       string   // oob=... / -O...
	OobChar        byte     // oobch=... (default 'x')
	DisorderTTL    int      // ttl=... / -t... (default 1)
	DelayMs        int      // delay=... / -a... (default 2)
	TlsRecVersion  uint16   // tlsver=0300|0301|0303 (0 = keep original)
	HasMultiRec    bool     // -q
	HasEndSplit    bool     // -e
	HasLegacyFake  bool     // -f / -o mapped to safe non-root disorder+tlsrec

	// HTTP desync mutations (zapret2 http_hostcase / http_domcase / http_methodeol / http_unixeol)
	HttpHostCase  bool
	HttpDomCase   bool
	HttpMethodEol bool
	HttpUnixEol   bool

	// UDP / QUIC desync (zapret2 fake + udplen via non-root UDP IP_TTL)
	QuicMode   string // "drop" (default), "fake", "pass"
	QuicBlob   string // "google" (default), "rutube"
	QuicRepeat int    // qrep (default 4)
	QuicTTL    int    // qttl (default 2)
	UdpMode    string // "fake" (default for Discord Voice/STUN), "pass"
	UdpRepeat  int    // urep (default 4)
	UdpTTL     int    // uttl (default 2)
	UdpPadLen  int    // udplen (0..256 extra padding bytes for QUIC/STUN)

	// Per-service GooglevideoWS mode (0=off, 1=ws-disorder, 2=ws-disorder2)
	YoutubeWSMode int
}

// CoreV2Stats tracks live runtime telemetry exposed on /stats and /ping.
type CoreV2Stats struct {
	TotalConnections    atomic.Int64
	TlsDesynced         atomic.Int64
	HttpDesynced        atomic.Int64
	UdpFakesSent        atomic.Int64
	QuicDropped         atomic.Int64
	AntiStallRecovered  atomic.Int64
	IpFailoverRecovered atomic.Int64
	DeadIpBypassed      atomic.Int64
	HostCacheHits       atomic.Int64
	WindowClampUnclamps atomic.Int64
}

// HostWinnerCache remembers per-host working strategies after anti-stall recovery
// so subsequent connections to the same GGC / Discord node skip stall delays completely.
type HostWinnerCache struct {
	mu      sync.RWMutex
	entries map[string]hostWinnerEntry
	ttl     time.Duration
	maxSize int
}

type hostWinnerEntry struct {
	strategy  string
	expiresAt time.Time
}

func NewHostWinnerCache(ttl time.Duration, maxSize int) *HostWinnerCache {
	return &HostWinnerCache{
		entries: make(map[string]hostWinnerEntry),
		ttl:     ttl,
		maxSize: maxSize,
	}
}

func (c *HostWinnerCache) Get(host string) (string, bool) {
	if host == "" {
		return "", false
	}
	key := strings.ToLower(host)
	now := time.Now()
	c.mu.RLock()
	e, ok := c.entries[key]
	c.mu.RUnlock()
	if !ok || now.After(e.expiresAt) {
		return "", false
	}
	return e.strategy, true
}

func (c *HostWinnerCache) Set(host, strategy string) {
	if host == "" || strategy == "" {
		return
	}
	key := strings.ToLower(host)
	now := time.Now()
	c.mu.Lock()
	defer c.mu.Unlock()
	if len(c.entries) >= c.maxSize {
		for k, v := range c.entries {
			if now.After(v.expiresAt) {
				delete(c.entries, k)
			}
		}
		if len(c.entries) >= c.maxSize {
			// Evict oldest arbitrary entry to stay bounded
			for k := range c.entries {
				delete(c.entries, k)
				break
			}
		}
	}
	c.entries[key] = hostWinnerEntry{
		strategy:  strategy,
		expiresAt: now.Add(c.ttl),
	}
}

func (c *HostWinnerCache) Clear() {
	c.mu.Lock()
	c.entries = make(map[string]hostWinnerEntry)
	c.mu.Unlock()
}

func (c *HostWinnerCache) Len() int {
	c.mu.RLock()
	defer c.mu.RUnlock()
	return len(c.entries)
}

// DeadIpCache tracks IPv4 endpoints that failed TLS handshake while an alternate IP
// for the same SNI succeeded (ISP IP-level blackhole / TSPU edge drop).
// Subsequent connections to a dead IP are redirected immediately without waiting for timeout.
type DeadIpCache struct {
	mu      sync.RWMutex
	entries map[string]time.Time
	ttl     time.Duration
	maxSize int
}

func NewDeadIpCache(ttl time.Duration, maxSize int) *DeadIpCache {
	return &DeadIpCache{
		entries: make(map[string]time.Time),
		ttl:     ttl,
		maxSize: maxSize,
	}
}

func (c *DeadIpCache) IsDead(ip string) bool {
	if c == nil || ip == "" {
		return false
	}
	now := time.Now()
	c.mu.RLock()
	exp, ok := c.entries[ip]
	c.mu.RUnlock()
	return ok && now.Before(exp)
}

func (c *DeadIpCache) MarkDead(ip string) {
	if c == nil || ip == "" {
		return
	}
	now := time.Now()
	c.mu.Lock()
	defer c.mu.Unlock()
	if len(c.entries) >= c.maxSize {
		for k, exp := range c.entries {
			if now.After(exp) {
				delete(c.entries, k)
			}
		}
		if len(c.entries) >= c.maxSize {
			for k := range c.entries {
				delete(c.entries, k)
				break
			}
		}
	}
	c.entries[ip] = now.Add(c.ttl)
}

func (c *DeadIpCache) Clear() {
	if c == nil {
		return
	}
	c.mu.Lock()
	c.entries = make(map[string]time.Time)
	c.mu.Unlock()
}

func (c *DeadIpCache) Len() int {
	if c == nil {
		return 0
	}
	now := time.Now()
	c.mu.RLock()
	defer c.mu.RUnlock()
	n := 0
	for _, exp := range c.entries {
		if now.Before(exp) {
			n++
		}
	}
	return n
}

// HealthyIpCache remembers the last verified TLS-reachable IPv4 for a given SNI hostname
// so redirected connections skip dead round-robin DNS IPs with zero stall latency.
type HealthyIpCache struct {
	mu      sync.RWMutex
	entries map[string]healthyIpEntry
	ttl     time.Duration
	maxSize int
}

type healthyIpEntry struct {
	ip        string
	expiresAt time.Time
}

func NewHealthyIpCache(ttl time.Duration, maxSize int) *HealthyIpCache {
	return &HealthyIpCache{
		entries: make(map[string]healthyIpEntry),
		ttl:     ttl,
		maxSize: maxSize,
	}
}

func (c *HealthyIpCache) Get(sni string) (string, bool) {
	if c == nil || sni == "" {
		return "", false
	}
	key := strings.ToLower(strings.TrimSpace(sni))
	now := time.Now()
	c.mu.RLock()
	e, ok := c.entries[key]
	c.mu.RUnlock()
	if !ok || now.After(e.expiresAt) {
		return "", false
	}
	return e.ip, true
}

func (c *HealthyIpCache) Set(sni, ip string) {
	if c == nil || sni == "" || ip == "" {
		return
	}
	key := strings.ToLower(strings.TrimSpace(sni))
	now := time.Now()
	c.mu.Lock()
	defer c.mu.Unlock()
	if len(c.entries) >= c.maxSize {
		for k, v := range c.entries {
			if now.After(v.expiresAt) {
				delete(c.entries, k)
			}
		}
		if len(c.entries) >= c.maxSize {
			for k := range c.entries {
				delete(c.entries, k)
				break
			}
		}
	}
	c.entries[key] = healthyIpEntry{
		ip:        ip,
		expiresAt: now.Add(c.ttl),
	}
}

func (c *HealthyIpCache) DeleteIfIp(ip string) {
	if c == nil || ip == "" {
		return
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	for k, v := range c.entries {
		if v.ip == ip {
			delete(c.entries, k)
		}
	}
}

func (c *HealthyIpCache) Clear() {
	if c == nil {
		return
	}
	c.mu.Lock()
	c.entries = make(map[string]healthyIpEntry)
	c.mu.Unlock()
}

func (c *HealthyIpCache) Len() int {
	if c == nil {
		return 0
	}
	now := time.Now()
	c.mu.RLock()
	defer c.mu.RUnlock()
	n := 0
	for _, v := range c.entries {
		if now.Before(v.expiresAt) {
			n++
		}
	}
	return n
}

// classifyServiceProfile identifies high-priority DPI services just like zapret2 --hostlist profiles.
func classifyServiceProfile(host, sni string, port int) ServiceProfile {
	check := func(name string) ServiceProfile {
		h := strings.ToLower(strings.TrimSpace(name))
		if h == "" {
			return ProfileGeneral
		}
		if strings.HasSuffix(h, ".googlevideo.com") || h == "googlevideo.com" ||
			strings.HasSuffix(h, ".gvt1.com") || strings.Contains(h, "---sn-") {
			return ProfileGooglevideo
		}
		if strings.HasSuffix(h, ".ytimg.com") || h == "ytimg.com" ||
			strings.HasSuffix(h, ".ggpht.com") || h == "ggpht.com" ||
			strings.HasSuffix(h, ".googleusercontent.com") {
			return ProfileYouTubeThumb
		}
		if strings.HasSuffix(h, ".youtube.com") || h == "youtube.com" ||
			strings.HasSuffix(h, ".youtu.be") || h == "youtu.be" ||
			strings.HasSuffix(h, "youtubei.googleapis.com") {
			return ProfileYouTubeWeb
		}
		if strings.HasSuffix(h, ".discord.media") || h == "discord.media" ||
			strings.HasSuffix(h, ".discord.gg") || h == "discord.gg" ||
			strings.HasSuffix(h, ".discord.com") || h == "discord.com" ||
			strings.HasSuffix(h, ".discordapp.com") || strings.HasSuffix(h, ".discordapp.net") {
			return ProfileDiscordMedia
		}
		return ProfileGeneral
	}

	if p := check(sni); p != ProfileGeneral {
		return p
	}
	if p := check(host); p != ProfileGeneral {
		return p
	}
	switch port {
	case 2053, 2083, 2087, 2096, 8443:
		return ProfileDiscordMedia
	}
	return ProfileGeneral
}

// parseTlsHelloMeta extracts SNI extension, host, and SLD semantic markers from a TLS ClientHello.
func parseTlsHelloMeta(payload []byte) TlsHelloMeta {
	meta := TlsHelloMeta{
		SNIExtStart: -1,
		HostStart:   -1,
		HostEnd:     -1,
		SLDStart:    -1,
		MidSLD:      -1,
		SLDEnd:      -1,
	}
	if len(payload) < 43 || payload[0] != 0x16 || payload[1] != 0x03 || payload[5] != 0x01 {
		return meta
	}

	pos := 43
	if pos >= len(payload) {
		return meta
	}
	sessIDLen := int(payload[pos])
	pos += 1 + sessIDLen
	if pos+2 > len(payload) {
		return meta
	}
	cipherLen := int(binary.BigEndian.Uint16(payload[pos : pos+2]))
	pos += 2 + cipherLen
	if pos+1 > len(payload) {
		return meta
	}
	compLen := int(payload[pos])
	pos += 1 + compLen
	if pos+2 > len(payload) {
		return meta
	}
	extTotalLen := int(binary.BigEndian.Uint16(payload[pos : pos+2]))
	pos += 2
	end := pos + extTotalLen
	if end > len(payload) {
		end = len(payload)
	}

	for pos+4 <= end {
		extHeaderStart := pos
		extType := binary.BigEndian.Uint16(payload[pos : pos+2])
		extLen := int(binary.BigEndian.Uint16(payload[pos+2 : pos+4]))
		pos += 4
		if extType == 0 { // SNI extension
			if pos+5 <= end && payload[pos+2] == 0 {
				nameLen := int(binary.BigEndian.Uint16(payload[pos+3 : pos+5]))
				nameStart := pos + 5
				nameEnd := nameStart + nameLen
				if nameEnd <= end {
					sni := string(payload[nameStart:nameEnd])
					meta.SNI = sni
					meta.SNIExtStart = extHeaderStart
					meta.HostStart = nameStart
					meta.HostEnd = nameEnd
					sldS, sldE := computeSldBounds(sni)
					meta.SLDStart = nameStart + sldS
					meta.SLDEnd = nameStart + sldE
					meta.MidSLD = nameStart + sldS + (sldE-sldS)/2
					return meta
				}
			}
		}
		pos += extLen
	}
	return meta
}

// computeSldBounds locates the second-level domain inside a hostname.
// E.g. "rr2---sn-xxx.googlevideo.com" -> "googlevideo"; "www.youtube.com" -> "youtube".
func computeSldBounds(host string) (int, int) {
	if len(host) == 0 {
		return 0, 0
	}
	lastDot := strings.LastIndexByte(host, '.')
	if lastDot <= 0 {
		return 0, len(host)
	}
	prevDot := strings.LastIndexByte(host[:lastDot], '.')
	if prevDot < 0 {
		return 0, lastDot
	}
	return prevDot + 1, lastDot
}

// parseDesyncPos resolves zapret2 named positions (host, sld, midsld, endsld, endhost, sniext)
// with optional signed offsets (e.g. "sld+2", "midsld+1", "endhost-3") AND ByeDPI relative offsets
// ("1+s", "-5+se", "m", "3").
func parseDesyncPos(token string, meta TlsHelloMeta, maxLen int) (int, bool) {
	val := strings.TrimSpace(strings.ToLower(token))
	if val == "" || maxLen <= 1 {
		return 0, false
	}

	// 1. ByeDPI suffix notation: "<num>+s", "<num>+se", "m"
	if strings.HasSuffix(val, "+s") {
		base := meta.HostStart
		if base <= 0 {
			base = 100
		}
		n, err := strconv.Atoi(strings.TrimSuffix(val, "+s"))
		if err != nil {
			return 0, false
		}
		return clampPos(base+n, maxLen)
	}
	if strings.HasSuffix(val, "+se") {
		base := meta.HostEnd
		if base <= 0 {
			base = 120
		}
		n, err := strconv.Atoi(strings.TrimSuffix(val, "+se"))
		if err != nil {
			return 0, false
		}
		return clampPos(base+n, maxLen)
	}
	if val == "m" || val == "mid" {
		return clampPos(maxLen/2, maxLen)
	}

	// 2. zapret2 named marker notation: "<marker>[+N|-N]"
	type markerDef struct {
		name string
		pos  int
	}
	markers := []markerDef{
		{"midsld", meta.MidSLD},
		{"endsld", meta.SLDEnd},
		{"endhost", meta.HostEnd},
		{"sniext", meta.SNIExtStart},
		{"host", meta.HostStart},
		{"sld", meta.SLDStart},
		{"method", 1},
	}
	for _, m := range markers {
		if strings.HasPrefix(val, m.name) {
			rest := val[len(m.name):]
			if rest != "" && rest[0] != '+' && rest[0] != '-' {
				continue
			}
			base := m.pos
			if base <= 0 {
				if m.name == "endhost" || m.name == "endsld" {
					base = 120
				} else {
					base = 100
				}
			}
			delta := 0
			if rest != "" {
				n, err := strconv.Atoi(rest)
				if err != nil {
					return 0, false
				}
				delta = n
			}
			return clampPos(base+delta, maxLen)
		}
	}

	// 3. Plain numeric offset (negative counts from end)
	n, err := strconv.Atoi(val)
	if err != nil {
		return 0, false
	}
	if n < 0 {
		n = maxLen + n
	}
	return clampPos(n, maxLen)
}

func clampPos(offset, maxLen int) (int, bool) {
	if offset <= 0 || offset >= maxLen {
		return 0, false
	}
	return offset, true
}

// ParseDesyncPlan parses both Core v2 named directives and legacy ByeDPI flags into a unified DesyncPlan.
func ParseDesyncPlan(rawStrat string) DesyncPlan {
	args := resolveByeDpiPresetArgs(rawStrat)
	plan := DesyncPlan{
		RawArgs:     args,
		DisorderTTL: 1,
		DelayMs:     2,
		OobChar:     'x',
		QuicMode:    "drop",
		QuicBlob:    "google",
		QuicRepeat:  4,
		QuicTTL:     2,
		UdpMode:     "fake",
		UdpRepeat:   4,
		UdpTTL:      2,
	}

	tokens := strings.Fields(args)
	for _, rawTok := range tokens {
		tok := strings.TrimSpace(rawTok)
		if tok == "" {
			continue
		}
		lower := strings.ToLower(tok)

		// Core v2 key=value syntax
		if eq := strings.IndexByte(tok, '='); eq > 0 && !strings.HasPrefix(tok, "-") {
			k := strings.ToLower(tok[:eq])
			v := tok[eq+1:]
			vLow := strings.ToLower(v)
			switch k {
			case "wssize", "wsize", "wclamp":
				if n, err := strconv.Atoi(v); err == nil && n >= 0 && n <= 262144 {
					plan.WindowClamp = n
				}
			case "mss":
				if n, err := strconv.Atoi(v); err == nil && n >= 64 && n <= 1460 {
					plan.MSS = n
				}
			case "tlsrec", "rec":
				for _, p := range strings.Split(v, ",") {
					if p = strings.TrimSpace(p); p != "" {
						plan.RecSplitTokens = append(plan.RecSplitTokens, p)
					}
				}
			case "tlsver":
				switch vLow {
				case "0300", "ssl3":
					plan.TlsRecVersion = 0x0300
				case "0301", "tls10":
					plan.TlsRecVersion = 0x0301
				case "0302", "tls11":
					plan.TlsRecVersion = 0x0302
				case "0303", "tls12":
					plan.TlsRecVersion = 0x0303
				}
			case "disorder", "mdisorder":
				for _, p := range strings.Split(v, ",") {
					if p = strings.TrimSpace(p); p != "" {
						plan.DisorderTokens = append(plan.DisorderTokens, p)
					}
				}
			case "split", "msplit":
				for _, p := range strings.Split(v, ",") {
					if p = strings.TrimSpace(p); p != "" {
						plan.SplitTokens = append(plan.SplitTokens, p)
					}
				}
			case "ttl":
				if n, err := strconv.Atoi(v); err == nil && n >= 1 && n <= 32 {
					plan.DisorderTTL = n
				}
			case "delay":
				if n, err := strconv.Atoi(v); err == nil && n >= 0 && n <= 100 {
					plan.DelayMs = n
				}
			case "oob":
				plan.OobToken = v
			case "oobch":
				if len(v) > 0 {
					plan.OobChar = v[0]
				}
			case "http":
				for _, flag := range strings.Split(vLow, ",") {
					switch strings.TrimSpace(flag) {
					case "hostcase", "hc":
						plan.HttpHostCase = true
					case "domcase", "dc":
						plan.HttpDomCase = true
					case "methodeol", "me":
						plan.HttpMethodEol = true
					case "unixeol", "ue":
						plan.HttpUnixEol = true
					}
				}
			case "quic":
				switch vLow {
				case "drop", "fake", "pass":
					plan.QuicMode = vLow
				}
			case "qblob":
				if vLow == "google" || vLow == "rutube" {
					plan.QuicBlob = vLow
				}
			case "qrep":
				if n, err := strconv.Atoi(v); err == nil && n >= 1 && n <= 16 {
					plan.QuicRepeat = n
				}
			case "qttl":
				if n, err := strconv.Atoi(v); err == nil && n >= 1 && n <= 16 {
					plan.QuicTTL = n
				}
			case "udp":
				switch vLow {
				case "fake", "pass":
					plan.UdpMode = vLow
				}
			case "urep":
				if n, err := strconv.Atoi(v); err == nil && n >= 1 && n <= 16 {
					plan.UdpRepeat = n
				}
			case "uttl":
				if n, err := strconv.Atoi(v); err == nil && n >= 1 && n <= 16 {
					plan.UdpTTL = n
				}
			case "udplen":
				if n, err := strconv.Atoi(v); err == nil && n >= 0 && n <= 256 {
					plan.UdpPadLen = n
				}
			case "ytws":
				if n, err := strconv.Atoi(v); err == nil && n >= 0 && n <= 2 {
					plan.YoutubeWSMode = n
				}
			}
			continue
		}

		// Legacy ByeDPI flag syntax (-d, -r, -s, -q, -O, -e, -t, -a, -f, -o)
		switch {
		case strings.HasPrefix(tok, "-a"):
			if ms, err := strconv.Atoi(tok[2:]); err == nil && ms >= 0 {
				plan.DelayMs = ms
			}
		case strings.HasPrefix(tok, "-t"):
			if ttl, err := strconv.Atoi(tok[2:]); err == nil && ttl > 0 && ttl <= 32 {
				plan.DisorderTTL = ttl
			}
		case strings.HasPrefix(tok, "-f") || strings.HasPrefix(tok, "-o"):
			plan.HasLegacyFake = true
		case strings.HasPrefix(tok, "-q"):
			plan.HasMultiRec = true
		case strings.HasPrefix(tok, "-e"):
			plan.HasEndSplit = true
		case strings.HasPrefix(tok, "-r"):
			plan.RecSplitTokens = append(plan.RecSplitTokens, tok[2:])
		case strings.HasPrefix(tok, "-d"):
			val := tok[2:]
			if val == "" {
				val = "1"
			}
			plan.DisorderTokens = append(plan.DisorderTokens, val)
		case strings.HasPrefix(tok, "-O"):
			val := tok[2:]
			if val == "" {
				val = "1+s"
			}
			plan.OobToken = val
		case strings.HasPrefix(tok, "-s"):
			plan.SplitTokens = append(plan.SplitTokens, tok[2:])
		case strings.Contains(lower, "tlsrec"):
			plan.RecSplitTokens = append(plan.RecSplitTokens, "1+s")
		}
	}

	if plan.DelayMs <= 0 {
		plan.DelayMs = 1
	}
	return plan
}

// EffectiveDialOptions returns the pre-connect TCP options for a given strategy, global YouTube WS setting,
// and target host/port (applying GooglevideoWS wssize strictly to googlevideo media streams so API/thumbnail
// hosts and general browsing never suffer unnecessary TCP window throttling, and pairing wssize with a 1MB
// SO_RCVBUF so the kernel negotiates a full TCP Window Scale factor for 4K/1080p burst throughput).
func (p DesyncPlan) EffectiveDialOptions(host string, port int, globalYtWS int) DialTcpOptions {
	opts := DialTcpOptions{
		MSS: p.MSS,
	}
	profile := classifyServiceProfile(host, host, port)
	ytws := p.YoutubeWSMode
	if ytws == 0 {
		ytws = globalYtWS
	}
	if port == 443 && profile == ProfileGooglevideo {
		if p.WindowClamp > 0 {
			opts.WindowClamp = p.WindowClamp
		} else if ytws > 0 {
			opts.WindowClamp = 4096
		}
	}
	if opts.WindowClamp > 0 {
		if opts.WindowClamp < 4096 {
			opts.WindowClamp = 4096
		}
		opts.RcvBuf = 1048576
	}
	return opts
}

// EffectivePlanForHost merges per-service overrides (e.g. GooglevideoWS mode) without
// mutating the base strategy for unrelated domains.
func (p DesyncPlan) EffectivePlanForHost(host, sni string, port int, globalYtWS int, strictMode bool) DesyncPlan {
	eff := p
	if strictMode {
		// In strict benchmark mode, only apply ytws if explicitly requested inside the strategy itself.
		globalYtWS = 0
	}
	ytws := eff.YoutubeWSMode
	if ytws == 0 {
		ytws = globalYtWS
	}
	profile := classifyServiceProfile(host, sni, port)
	if profile == ProfileYouTubeThumb && !strictMode {
		// Dedicated zapret2-style profile for YouTube thumbnails & avatars (i.ytimg.com / yt3.ggpht.com):
		// splitting TLS records across midsld (e.g. "yt|img") passes both 517B and 1750B Post-Quantum
		// ClientHello instantaneously without TTL Fast-Retransmit stalls.
		eff.DisorderTokens = nil
		eff.RecSplitTokens = []string{"1", "host+1", "midsld", "endhost-5"}
		eff.SplitTokens = []string{"host+1", "midsld"}
		eff.OobToken = ""
		eff.DelayMs = 1
		return eff
	}
	if profile == ProfileGooglevideo && ytws > 0 {
		if eff.WindowClamp == 0 {
			eff.WindowClamp = 2048
		}
		if len(eff.DisorderTokens) == 0 && len(eff.RecSplitTokens) == 0 {
			if ytws == 2 {
				eff.DisorderTokens = []string{"1", "sld+2", "midsld+2", "endhost-3"}
			} else {
				eff.DisorderTokens = []string{"1", "midsld"}
			}
		}
	}
	return eff
}

// splitTlsRecordsMultiWithVer splits a TLS ClientHello into RFC-valid TLS records at body offsets,
// optionally overriding the legacy record layer version on split records.
func splitTlsRecordsMultiWithVer(payload []byte, splitPositions []int, recVersion uint16) [][]byte {
	if len(payload) < 10 || payload[0] != 0x16 || payload[1] != 0x03 {
		return [][]byte{payload}
	}
	handshakeTotal := len(payload) - 5
	valid := make([]int, 0, len(splitPositions))
	seen := make(map[int]struct{}, len(splitPositions))
	for _, pos := range splitPositions {
		if pos > 0 && pos < handshakeTotal {
			if _, exists := seen[pos]; !exists {
				seen[pos] = struct{}{}
				valid = append(valid, pos)
			}
		}
	}
	if len(valid) == 0 {
		if handshakeTotal > 5 {
			valid = append(valid, 5)
		} else {
			return [][]byte{payload}
		}
	}
	sort.Ints(valid)

	verHi, verLo := payload[1], payload[2]
	if recVersion != 0 {
		verHi = byte(recVersion >> 8)
		verLo = byte(recVersion & 0xff)
	}

	body := payload[5:]
	records := make([][]byte, 0, len(valid)+1)
	last := 0
	for _, pos := range valid {
		if pos > last {
			chunk := body[last:pos]
			rec := make([]byte, 5+len(chunk))
			rec[0] = 0x16
			rec[1] = verHi
			rec[2] = verLo
			binary.BigEndian.PutUint16(rec[3:5], uint16(len(chunk)))
			copy(rec[5:], chunk)
			records = append(records, rec)
			last = pos
		}
	}
	if last < len(body) {
		chunk := body[last:]
		rec := make([]byte, 5+len(chunk))
		rec[0] = 0x16
		rec[1] = verHi
		rec[2] = verLo
		binary.BigEndian.PutUint16(rec[3:5], uint16(len(chunk)))
		copy(rec[5:], chunk)
		records = append(records, rec)
	}
	return records
}

// writeDesyncChunkV2 writes a contiguous chunk with multi-split cuts, multi-disorder low-TTL
// segments, and optional MSG_OOB injection.
// disorderCuts are sorted ascending offsets inside data; every segment ending at a disorderCut
// is transmitted with IP_TTL=disorderTTL before restoring IP_TTL=64 for subsequent segments.
func writeDesyncChunkV2(
	remote net.Conn,
	data []byte,
	relCuts []int,
	disorderCuts []int,
	disorderTTL int,
	oobRel int,
	oobChar byte,
	delayMs int,
) {
	if len(data) == 0 {
		return
	}
	cutSet := make(map[int]struct{}, len(relCuts)+len(disorderCuts)+1)
	for _, c := range relCuts {
		if c > 0 && c < len(data) {
			cutSet[c] = struct{}{}
		}
	}
	disorderEndSet := make(map[int]struct{}, len(disorderCuts))
	maxDisorderPrefix := 0
	for _, d := range disorderCuts {
		if d > 0 && d < len(data) {
			cutSet[d] = struct{}{}
			disorderEndSet[d] = struct{}{}
			if len(disorderCuts) == 1 {
				maxDisorderPrefix = d
			}
		}
	}
	if oobRel > 0 && oobRel < len(data) {
		cutSet[oobRel] = struct{}{}
	}

	cuts := make([]int, 0, len(cutSet))
	for c := range cutSet {
		cuts = append(cuts, c)
	}
	sort.Ints(cuts)

	ttlDropped := false
	defer func() {
		if ttlDropped {
			_ = setSocketTTL(remote, 64)
		}
	}()

	emitSlice := func(start, end int) {
		if end <= start {
			return
		}
		_, isDisorderSeg := disorderEndSet[end]
		useLowTtl := disorderTTL > 0 && (isDisorderSeg || (maxDisorderPrefix > 0 && end <= maxDisorderPrefix))
		if useLowTtl && !ttlDropped {
			if setSocketTTL(remote, disorderTTL) == nil {
				ttlDropped = true
			}
		} else if !useLowTtl && ttlDropped {
			_ = setSocketTTL(remote, 64)
			ttlDropped = false
		}

		_, _ = remote.Write(data[start:end])

		if oobRel > 0 && end == oobRel {
			ch := oobChar
			if ch == 0 {
				ch = 'x'
			}
			_ = sendSocketOOB(remote, ch)
		}
		if end < len(data) {
			sleepMs := delayMs
			if useLowTtl && sleepMs < 12 {
				sleepMs = 12
			}
			time.Sleep(time.Duration(sleepMs) * time.Millisecond)
		}
	}

	last := 0
	for _, c := range cuts {
		if c > last {
			emitSlice(last, c)
			last = c
		}
	}
	if last < len(data) {
		emitSlice(last, len(data))
	}
}

// executeDesyncPlan runs the Core v2 TLS desynchronization pipeline on a connected socket.
func (s *DpiSocksServer) executeDesyncPlan(remote net.Conn, payload []byte, plan DesyncPlan, host string, port int) {
	meta := parseTlsHelloMeta(payload)
	profile := classifyServiceProfile(host, meta.SNI, port)
	log.Printf("[CoreV2] TLS host=%s sni=%s profile=%s (len=%d, sld=%d..%d, wssize=%d, mss=%d, args=%s)",
		host, meta.SNI, profile.String(), len(payload), meta.SLDStart, meta.SLDEnd, plan.WindowClamp, plan.MSS, plan.RawArgs)

	cutSet := make(map[int]struct{})
	recSplits := make([]int, 0, len(plan.RecSplitTokens)+3)
	disorderSet := make(map[int]struct{})

	for _, tok := range plan.RecSplitTokens {
		if pos, ok := parseDesyncPos(tok, meta, len(payload)); ok && pos > 5 {
			recSplits = append(recSplits, pos-5)
		} else if lit, err := strconv.Atoi(tok); err == nil && lit > 0 && lit < len(payload)-5 {
			recSplits = append(recSplits, lit)
		}
	}
	for _, tok := range plan.DisorderTokens {
		if pos, ok := parseDesyncPos(tok, meta, len(payload)); ok {
			disorderSet[pos] = struct{}{}
		}
	}
	for _, tok := range plan.SplitTokens {
		if pos, ok := parseDesyncPos(tok, meta, len(payload)); ok {
			cutSet[pos] = struct{}{}
		}
	}

	oobPos := 0
	if plan.OobToken != "" {
		if pos, ok := parseDesyncPos(plan.OobToken, meta, len(payload)); ok {
			oobPos = pos
		}
	}

	if plan.HasEndSplit && len(payload) > 8 {
		cutSet[len(payload)-2] = struct{}{}
	}

	if plan.HasLegacyFake && len(disorderSet) == 0 {
		if meta.HostEnd > 15 {
			disorderSet[meta.HostEnd-9] = struct{}{}
		} else if meta.HostStart > 0 {
			disorderSet[meta.HostStart+1] = struct{}{}
		} else {
			disorderSet[1] = struct{}{}
		}
		if len(recSplits) == 0 && meta.HostStart > 5 {
			recSplits = append(recSplits, meta.HostStart+1-5)
		}
	}

	if plan.HasMultiRec && meta.HostStart > 5 {
		recSplits = append(recSplits, 2, meta.HostStart+1-5)
		if meta.HostEnd-meta.HostStart > 12 {
			recSplits = append(recSplits, meta.HostEnd-9-5)
		}
	}

	// Default cascade cuts if nothing specified
	if len(recSplits) == 0 && len(cutSet) == 0 && len(disorderSet) == 0 && oobPos == 0 {
		if meta.HostStart > 0 {
			for _, inc := range []int{1, 3, 6, 9, 12, 15, 20} {
				if pos := meta.HostStart + inc; pos < len(payload) {
					cutSet[pos] = struct{}{}
				}
			}
		} else if len(payload) > 5 {
			cutSet[1] = struct{}{}
			cutSet[2] = struct{}{}
			cutSet[5] = struct{}{}
		}
	}

	disorderPositions := make([]int, 0, len(disorderSet))
	for d := range disorderSet {
		disorderPositions = append(disorderPositions, d)
	}
	sort.Ints(disorderPositions)

	// Record-split path
	if len(recSplits) > 0 {
		records := splitTlsRecordsMultiWithVer(payload, recSplits, plan.TlsRecVersion)
		if len(records) >= 2 {
			bodyCursor := 0
			for idx, rec := range records {
				recBodyLen := len(rec) - 5
				origBodyBase := 5 + bodyCursor
				origEnd := origBodyBase + recBodyLen

				if idx == 0 {
					var rec0Cuts, rec0Disorders []int
					for c := range cutSet {
						if c > 0 && c < len(rec) {
							rec0Cuts = append(rec0Cuts, c)
						}
					}
					for _, d := range disorderPositions {
						if d > 0 && d < len(rec) {
							rec0Disorders = append(rec0Disorders, d)
						}
					}
					oRel := 0
					if oobPos > 0 && oobPos < len(rec) {
						oRel = oobPos
					}
					writeDesyncChunkV2(remote, rec, rec0Cuts, rec0Disorders, plan.DisorderTTL, oRel, plan.OobChar, plan.DelayMs)
					time.Sleep(time.Duration(plan.DelayMs) * time.Millisecond)
				} else {
					if len(rec) > 5 {
						_, _ = remote.Write(rec[:5])
						time.Sleep(time.Duration(plan.DelayMs) * time.Millisecond)

						recBody := rec[5:]
						var bodyCuts, bodyDisorders []int
						for c := range cutSet {
							rel := c - origBodyBase
							if rel > 0 && rel < len(recBody) {
								bodyCuts = append(bodyCuts, rel)
							}
						}
						if idx == 1 && len(bodyCuts) == 0 && len(cutSet) > 0 && len(recBody) > 2 {
							bodyCuts = append(bodyCuts, 2)
						}
						for _, d := range disorderPositions {
							rel := d - origBodyBase
							if rel > 0 && rel < len(recBody) {
								bodyDisorders = append(bodyDisorders, rel)
							}
						}
						oRel := 0
						if oobPos > origBodyBase && oobPos < origEnd {
							oRel = oobPos - origBodyBase
						}
						writeDesyncChunkV2(remote, recBody, bodyCuts, bodyDisorders, plan.DisorderTTL, oRel, plan.OobChar, plan.DelayMs)
					} else {
						_, _ = remote.Write(rec)
					}
					if idx < len(records)-1 {
						time.Sleep(time.Duration(plan.DelayMs) * time.Millisecond)
					}
				}
				bodyCursor += recBodyLen
			}
			return
		}
	}

	// Single-record TCP segmentation / multi-disorder / OOB path
	cuts := make([]int, 0, len(cutSet))
	for c := range cutSet {
		cuts = append(cuts, c)
	}
	writeDesyncChunkV2(remote, payload, cuts, disorderPositions, plan.DisorderTTL, oobPos, plan.OobChar, plan.DelayMs)
}

// mutateHttpPayload applies zapret2 HTTP anti-DPI transformations (hostcase, domcase, methodeol, unixeol).
func mutateHttpPayload(payload []byte, plan DesyncPlan) []byte {
	out := append([]byte(nil), payload...)
	if plan.HttpHostCase {
		out = replaceHeaderNameCase(out, "Host:", "hoSt:")
	}
	if plan.HttpDomCase {
		out = applyHttpDomCase(out)
	}
	if plan.HttpUnixEol {
		out = bytes.ReplaceAll(out, []byte("\r\n"), []byte("\n"))
	}
	if plan.HttpMethodEol {
		if plan.HttpUnixEol {
			out = append([]byte("\n"), out...)
		} else {
			out = append([]byte("\r\n"), out...)
		}
	}
	return out
}

func replaceHeaderNameCase(data []byte, target, replacement string) []byte {
	low := bytes.ToLower(data)
	needle := bytes.ToLower([]byte("\n" + target))
	idx := bytes.Index(low, needle)
	if idx < 0 {
		return data
	}
	start := idx + 1
	copy(data[start:start+len(replacement)], []byte(replacement))
	return data
}

func applyHttpDomCase(data []byte) []byte {
	low := bytes.ToLower(data)
	idx := bytes.Index(low, []byte("\nhost:"))
	if idx < 0 {
		return data
	}
	valStart := idx + len("\nhost:")
	for valStart < len(data) && (data[valStart] == ' ' || data[valStart] == '\t') {
		valStart++
	}
	valEnd := valStart
	for valEnd < len(data) && data[valEnd] != '\r' && data[valEnd] != '\n' {
		valEnd++
	}
	for i := valStart; i < valEnd; i++ {
		if (i-valStart)%2 == 0 && data[i] >= 'a' && data[i] <= 'z' {
			data[i] -= 32
		}
	}
	return data
}

// setSocketWindowClamp updates TCP_WINDOW_CLAMP on an established TCP connection
// (used after TLS ServerHello to unclamp wssize for full 4K download throughput).
func setSocketWindowClamp(conn net.Conn, clamp int) error {
	tcpConn, ok := conn.(*net.TCPConn)
	if !ok {
		return fmt.Errorf("not a tcp conn")
	}
	rawConn, err := tcpConn.SyscallConn()
	if err != nil {
		return err
	}
	var setErr error
	err = rawConn.Control(func(fd uintptr) {
		setErr = setSocketControlWindowClamp(fd, clamp)
	})
	if err != nil {
		return err
	}
	return setErr
}

// setUdpSocketTTL sets IP_TTL on a UDP socket for non-root zapret2 UDP fake desync.
func setUdpSocketTTL(conn *net.UDPConn, ttl int) error {
	rawConn, err := conn.SyscallConn()
	if err != nil {
		return err
	}
	var setErr error
	err = rawConn.Control(func(fd uintptr) {
		setErr = setSocketControlTTL(fd, ttl)
	})
	if err != nil {
		return err
	}
	return setErr
}

// isQuicInitial detects RFC 9000 QUIC Long Header Initial packets.
func isQuicInitial(data []byte) bool {
	return len(data) >= 1200 && (data[0]&0xC0) == 0xC0
}

// isStunOrDiscordVoice detects STUN Binding packets (magic cookie 0x2112A442)
// or Discord Voice IP Discovery packets (74 bytes starting with 0x00 0x01 0x00 0x46).
func isStunOrDiscordVoice(data []byte, dstPort uint16) bool {
	if len(data) >= 20 &&
		data[4] == 0x21 && data[5] == 0x12 && data[6] == 0xA4 && data[7] == 0x42 {
		return true
	}
	if len(data) == 74 && data[0] == 0x00 && data[1] == 0x01 && data[2] == 0x00 && data[3] == 0x46 {
		return true
	}
	if (dstPort >= 19294 && dstPort <= 19344) || (dstPort >= 50000 && dstPort <= 50100) {
		return true
	}
	return false
}

// sendUdpFakeBurst sends N low-TTL fake UDP packets before restoring IP_TTL=64.
// Because UDP is stateless, low-TTL fake packets expire at the ISP/TSPU router without
// ever reaching or disrupting the remote Discord/QUIC server!
func sendUdpFakeBurst(conn *net.UDPConn, fakeBlob []byte, repeats int, ttl int, stats *CoreV2Stats) {
	if len(fakeBlob) == 0 || repeats <= 0 {
		return
	}
	if ttl <= 0 || ttl > 16 {
		ttl = 2
	}
	if err := setUdpSocketTTL(conn, ttl); err != nil {
		return
	}
	defer func() {
		_ = setUdpSocketTTL(conn, 64)
	}()
	for i := 0; i < repeats; i++ {
		if _, err := conn.Write(fakeBlob); err == nil && stats != nil {
			stats.UdpFakesSent.Add(1)
		}
		if i < repeats-1 {
			time.Sleep(1 * time.Millisecond)
		}
	}
}
