package com.gogodpi.app.benchmark

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.gogodpi.app.daemon.NativeProcessManager
import com.gogodpi.app.model.AppSettingsManager
import com.gogodpi.app.model.DnsMode
import com.gogodpi.app.model.DpiStrategy
import com.gogodpi.app.model.OperationMode
import com.gogodpi.app.service.GoGoVpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

data class SmartOptimizationResult(
    val bestDns: DnsMode,
    val bestDnsPingMs: Long,
    val bestMtu: Int,
    val bestMtuDescription: String,
    val bestStrategy: DpiStrategy,
    val bestStrategyPingMs: Long,
    val runnerUpStrategy: DpiStrategy,
    val workingTargetsCount: Int,
    val totalTargetsCount: Int,
    val isSplitTunnelActive: Boolean,
    val splitAppsCount: Int
)

data class EndpointProbe(
    val name: String,
    val host: String,
    val isTlsOk: Boolean,
    val isHttpOk: Boolean,
    val pingMs: Long,
    val status: String
)

data class StrategyTestResult(
    val strategy: DpiStrategy,
    val customArgs: String = "",
    val isWorking: Boolean,
    val latencyMs: Long,
    val youtubeOk: Boolean,
    val telegramOk: Boolean,
    val discordOk: Boolean,
    val probes: List<EndpointProbe>,
    val details: String,
    val workingCount: Int = 0,
    val totalCount: Int = 0,
    val videoOk: Boolean = false,
    val thumbsOk: Boolean = true
) {
    val isFullyHealthy: Boolean
        get() {
            if (totalCount <= 0) return false
            val hasVideoProbe = probes.any {
                it.name.contains("GGC", ignoreCase = true) ||
                    it.host.contains("sn-", ignoreCase = true)
            }
            if (hasVideoProbe && !videoOk) return false
            val hasThumbsProbe = probes.any { it.host.contains("ytimg", ignoreCase = true) }
            if (hasThumbsProbe && !thumbsOk) return false
            return workingCount >= (totalCount + 1) / 2 || (youtubeOk && discordOk)
        }
}

data class CustomSynthesizedConfig(
    val rawArgs: String,
    val description: String,
    val workingEndpoints: Int,
    val totalEndpoints: Int,
    val latencyMs: Long,
    val pieces: Map<String, String> = emptyMap()
)

class StrategyBenchmarkManager(private val context: Context? = null) {

    companion object {
        private const val TAG = "StrategyBenchmark"
        private const val SOCKS_HOST = "127.0.0.1"
        private const val SOCKS_PORT = 1080
        private const val CONTROL_URL = "http://127.0.0.1:1081/strategy"
        private const val DNS_CONTROL_URL = "http://127.0.0.1:1081/dns"
        private const val PING_URL = "http://127.0.0.1:1081/ping"
        private const val DEFAULT_GGC_FALLBACK_HOST = "rr2---sn-8ph2xajvh-n8vs.googlevideo.com"

        val TEST_TARGETS = listOf(
            Pair("YouTubeWeb", "www.youtube.com"),
            Pair("YouTubeThumbs", "i.ytimg.com"),
            Pair("YouTubeVideo", "redirector.googlevideo.com"),
            Pair("DiscordMain", "discord.com"),
            Pair("DiscordGateway", "gateway.discord.gg"),
            Pair("TelegramAPI", "api.telegram.org"),
            Pair("GoogleMain", "www.google.com"),
            Pair("CloudflareCDN", "cdnjs.cloudflare.com")
        )
    }

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var processManager: NativeProcessManager? = null

    @Volatile
    private var ownsTemporaryDaemon: Boolean = false

    private val _isTesting = MutableStateFlow(false)
    val isTesting: StateFlow<Boolean> = _isTesting.asStateFlow()

    private val _isSynthesizing = MutableStateFlow(false)
    val isSynthesizing: StateFlow<Boolean> = _isSynthesizing.asStateFlow()

    private val _currentStrategyName = MutableStateFlow("")
    val currentStrategyName: StateFlow<String> = _currentStrategyName.asStateFlow()

    private val _testingStrategyKey = MutableStateFlow<String?>(null)
    val testingStrategyKey: StateFlow<String?> = _testingStrategyKey.asStateFlow()

    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress.asStateFlow()

    private val _testResults = MutableStateFlow<Map<DpiStrategy, StrategyTestResult>>(emptyMap())
    val testResults: StateFlow<Map<DpiStrategy, StrategyTestResult>> = _testResults.asStateFlow()

    private val _customTestResults = MutableStateFlow<Map<String, StrategyTestResult>>(emptyMap())
    val customTestResults: StateFlow<Map<String, StrategyTestResult>> = _customTestResults.asStateFlow()

    private val _bestStrategy = MutableStateFlow<DpiStrategy?>(null)
    val bestStrategy: StateFlow<DpiStrategy?> = _bestStrategy.asStateFlow()

    private val _selectedCandidates = MutableStateFlow<Set<DpiStrategy>>(
        setOf(
            DpiStrategy.BYEDPI_DEFAULT,
            DpiStrategy.V2_OOB_PRO,
            DpiStrategy.V2_ALT_ENDHOST,
            DpiStrategy.V2_ALT_CASCADE,
            DpiStrategy.V2_ALT_SLD,
            DpiStrategy.V2_ALT_MSS,
            DpiStrategy.V2_ALT_TLSVER,
            DpiStrategy.TV_ULTRA,
            DpiStrategy.YT_WS_PRO,
            DpiStrategy.TV_FAST,
            DpiStrategy.COMBO_ULTRA,
            DpiStrategy.DISCORD_VOICE,
            DpiStrategy.ROSTELECOM_MGTS,
            DpiStrategy.DOMRU_TTK,
            DpiStrategy.BEELINE_HOME,
            DpiStrategy.MOBILE_LTE,
            DpiStrategy.MOBILE_WS
        )
    )

    private val resolvedHostCache = ConcurrentHashMap<String, Inet4Address>()
    private val resolvedHostPool = ConcurrentHashMap<String, List<Inet4Address>>()

    /**
     * Releases transient DNS cache (and optionally cached benchmark probe maps under critical
     * memory pressure) without interrupting an active benchmark or VPN tunnel.
     */
    fun trimTransientCaches(clearResults: Boolean = false) {
        if (_isTesting.value || _isSynthesizing.value) return
        resolvedHostCache.clear()
        resolvedHostPool.clear()
        if (clearResults) {
            _testResults.value = emptyMap()
            _customTestResults.value = emptyMap()
        }
    }

    /**
     * Releases background coroutine scope and transient caches when MainActivity is destroyed
     * so recreated activities never leak CoroutineScope or temporary daemon handles.
     */
    fun close() {
        _isTesting.value = false
        _isSynthesizing.value = false
        _testingStrategyKey.value = null
        resolvedHostCache.clear()
        resolvedHostPool.clear()
        if (ownsTemporaryDaemon) {
            ioScope.launch {
                runCatching { cleanupOrRestoreDaemon() }
            }.invokeOnCompletion {
                ioScope.cancel()
            }
        } else {
            ioScope.cancel()
        }
    }

    fun getActiveTargets(): List<Pair<String, String>> {
        val targets = context?.let { AppSettingsManager.getInstance(it).getBenchmarkTargets() }
            ?.filter { it.isEnabled }
        if (!targets.isNullOrEmpty()) {
            return targets.map { Pair(it.name, it.host) }
        }
        return TEST_TARGETS
    }

    private fun logBenchmark(line: String) {
        val clean = line.trimStart('\n')
        if (clean.isBlank()) return
        try {
            GoGoVpnService.addLog("[BENCHMARK] $clean")
        } catch (ignored: Exception) {}
    }

    private fun isDaemonAlive(): Boolean {
        return try {
            val url = URL(PING_URL)
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 300
            conn.readTimeout = 300
            conn.requestMethod = "GET"
            val code = conn.responseCode
            conn.disconnect()
            code == 200
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun ensureDaemonReady(): Boolean = withContext(Dispatchers.IO) {
        if (GoGoVpnService.serviceRunning.value || isDaemonAlive()) {
            ownsTemporaryDaemon = false
            return@withContext true
        }

        if (context == null) {
            return@withContext false
        }

        logBenchmark("[Инициализация] Запуск временного локального DPI-демона...")
        try {
            val pm = processManager ?: NativeProcessManager.getInstance(context).also { processManager = it }
            val execPath = pm.getExecutablePath()
            val preferredDns = AppSettingsManager.getInstance(context).dnsMode.primaryIp
            ownsTemporaryDaemon = true
            pm.start(
                executablePath = execPath,
                port = 19443,
                socksPort = SOCKS_PORT,
                strategy = "BYEDPI_DEFAULT",
                dnsIp = preferredDns,
                onLog = { daemonLine ->
                    try {
                        GoGoVpnService.addLog("[DAEMON] $daemonLine")
                    } catch (ignored: Exception) {}
                }
            )

            for (attempt in 1..40) {
                delay(40)
                if (isDaemonAlive()) {
                    logBenchmark("[Инициализация] Временный DPI-прокси готов (127.0.0.1:$SOCKS_PORT)")
                    return@withContext true
                }
            }
        } catch (e: Exception) {
            ownsTemporaryDaemon = false
            Log.w(TAG, "Cannot start temporary daemon process: ${e.message}")
        }
        logBenchmark("[Инициализация] Активирован прямой сокет-движок проверки")
        return@withContext false
    }

    private fun cleanupOrRestoreDaemon() {
        if (ownsTemporaryDaemon) {
            ownsTemporaryDaemon = false
            processManager?.stopSync()
        } else if (GoGoVpnService.serviceRunning.value && context != null) {
            val settings = AppSettingsManager.getInstance(context)
            val (_, activeArgs) = settings.resolveStrategy(settings.selectedStrategyName, settings.customArgs)
            notifyDaemonDns(settings.dnsMode.primaryIp)
            notifyDaemonStrategy(
                settings.selectedStrategyName,
                activeArgs,
                strict = false,
                youtubeWs = if (settings.youtubeWsEnabled) 1 else 0
            )
        }
    }

    fun stopTesting() {
        if (_isTesting.value || _isSynthesizing.value) {
            _isTesting.value = false
            _isSynthesizing.value = false
            _testingStrategyKey.value = null
            _currentStrategyName.value = "Тест остановлен"
            logBenchmark("⛔ Тестирование остановлено пользователем.")
            ioScope.launch {
                cleanupOrRestoreDaemon()
            }
        }
    }

    fun probeDnsLatency(dnsIp: String, domain: String = "www.youtube.com"): Long {
        val start = System.currentTimeMillis()
        return try {
            val baos = ByteArrayOutputStream()
            val dos = DataOutputStream(baos)
            dos.writeShort(0x1234)
            dos.writeShort(0x0100)
            dos.writeShort(1)
            dos.writeShort(0)
            dos.writeShort(0)
            dos.writeShort(0)
            for (part in domain.split(".")) {
                val bytes = part.toByteArray()
                dos.writeByte(bytes.size)
                dos.write(bytes)
            }
            dos.writeByte(0)
            dos.writeShort(1)
            dos.writeShort(1)
            val queryBytes = baos.toByteArray()

            DatagramSocket().use { socket ->
                socket.soTimeout = 1300
                val address = InetAddress.getByName(dnsIp)
                val packet = DatagramPacket(queryBytes, queryBytes.size, address, 53)
                socket.send(packet)
                val buf = ByteArray(512)
                val responsePacket = DatagramPacket(buf, buf.size)
                socket.receive(responsePacket)
                if (responsePacket.length < 12) return 9999L
                val rcode = buf[3].toInt() and 0x0F
                val anCount = ((buf[6].toInt() and 0xFF) shl 8) or (buf[7].toInt() and 0xFF)
                // Reject NXDOMAIN / SERVFAIL / empty-answer DNS servers so poisoned resolvers never win.
                if (rcode != 0 || anCount <= 0) return 9999L
                (System.currentTimeMillis() - start).coerceAtLeast(1L)
            }
        } catch (e: Exception) {
            9999L
        }
    }

    private fun resolveAllARecordsViaUdpDns(dnsIp: String, domain: String): List<Inet4Address> {
        return try {
            val baos = ByteArrayOutputStream()
            val dos = DataOutputStream(baos)
            dos.writeShort(0x4321)
            dos.writeShort(0x0100)
            dos.writeShort(1)
            dos.writeShort(0)
            dos.writeShort(0)
            dos.writeShort(0)
            for (part in domain.split(".")) {
                val bytes = part.toByteArray()
                dos.writeByte(bytes.size)
                dos.write(bytes)
            }
            dos.writeByte(0)
            dos.writeShort(1)
            dos.writeShort(1)
            val queryBytes = baos.toByteArray()

            DatagramSocket().use { socket ->
                socket.soTimeout = 1300
                val address = InetAddress.getByName(dnsIp)
                socket.send(DatagramPacket(queryBytes, queryBytes.size, address, 53))
                val buf = ByteArray(512)
                val resp = DatagramPacket(buf, buf.size)
                socket.receive(resp)
                val len = resp.length
                if (len < 12) return emptyList()
                val rcode = buf[3].toInt() and 0x0F
                val qdCount = ((buf[4].toInt() and 0xFF) shl 8) or (buf[5].toInt() and 0xFF)
                val anCount = ((buf[6].toInt() and 0xFF) shl 8) or (buf[7].toInt() and 0xFF)
                if (rcode != 0 || anCount <= 0) return emptyList()

                var pos = 12
                // Skip question section
                for (q in 0 until qdCount) {
                    while (pos < len) {
                        val l = buf[pos].toInt() and 0xFF
                        if (l == 0) {
                            pos++
                            break
                        }
                        if ((l and 0xC0) == 0xC0) {
                            pos += 2
                            break
                        }
                        pos += 1 + l
                    }
                    pos += 4
                }
                val results = mutableListOf<Inet4Address>()
                val seen = mutableSetOf<String>()
                // Parse answers for Type A (1), Class IN (1), rdlength 4
                for (a in 0 until anCount) {
                    if (pos + 12 > len) break
                    if ((buf[pos].toInt() and 0xC0) == 0xC0) {
                        pos += 2
                    } else {
                        while (pos < len) {
                            val l = buf[pos].toInt() and 0xFF
                            if (l == 0) {
                                pos++
                                break
                            }
                            if ((l and 0xC0) == 0xC0) {
                                pos += 2
                                break
                            }
                            pos += 1 + l
                        }
                    }
                    if (pos + 10 > len) break
                    val rType = ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)
                    val rdLen = ((buf[pos + 8].toInt() and 0xFF) shl 8) or (buf[pos + 9].toInt() and 0xFF)
                    pos += 10
                    if (pos + rdLen > len) break
                    if (rType == 1 && rdLen == 4) {
                        val ipBytes = buf.copyOfRange(pos, pos + 4)
                        val addr = InetAddress.getByAddress(ipBytes) as? Inet4Address
                        if (addr != null && seen.add(addr.hostAddress ?: "")) {
                            results.add(addr)
                        }
                    }
                    pos += rdLen
                }
                results
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun resolveARecordViaUdpDns(dnsIp: String, domain: String): Inet4Address? {
        return resolveAllARecordsViaUdpDns(dnsIp, domain).firstOrNull()
    }

    private fun preResolveTargets(targets: List<Pair<String, String>>, dnsIp: String = "8.8.8.8") {
        resolvedHostCache.clear()
        resolvedHostPool.clear()
        for ((_, host) in targets) {
            try {
                val allAddrs = resolveAllARecordsViaUdpDns(dnsIp, host).ifEmpty {
                    InetAddress.getAllByName(host).filterIsInstance<Inet4Address>()
                }
                if (allAddrs.isNotEmpty()) {
                    resolvedHostPool[host] = allAddrs
                    resolvedHostCache[host] = allAddrs.first()
                }
            } catch (ignored: Exception) {}
        }
    }

    private fun discoverLiveGgcHost(dnsIp: String): String {
        val candidates = listOf(DpiStrategy.BYEDPI_DEFAULT.rawArgs, DpiStrategy.TV_ULTRA.rawArgs)
        for (args in candidates) {
            var socket: Socket? = null
            var sslSocket: SSLSocket? = null
            try {
                notifyDaemonStrategy("CUSTOM", args, strict = false)
                socket = Socket()
                socket.connect(InetSocketAddress(SOCKS_HOST, SOCKS_PORT), 600)
                socket.soTimeout = 2200
                val out = socket.getOutputStream()
                val input = socket.getInputStream()
                out.write(byteArrayOf(0x05, 0x01, 0x00))
                val auth = ByteArray(2)
                readFully(input, auth)
                if (auth[0] != 0x05.toByte() || auth[1] != 0x00.toByte()) continue

                val host = "www.youtube.com"
                val ytIp = resolveARecordViaUdpDns(dnsIp, host)
                val req = if (ytIp != null) {
                    val b = ytIp.address
                    byteArrayOf(0x05, 0x01, 0x00, 0x01, b[0], b[1], b[2], b[3], 0x01, 0xBB.toByte())
                } else {
                    val hb = host.toByteArray(Charsets.US_ASCII)
                    ByteArray(4 + 1 + hb.size + 2).apply {
                        this[0] = 0x05; this[1] = 0x01; this[2] = 0x00; this[3] = 0x03
                        this[4] = hb.size.toByte()
                        System.arraycopy(hb, 0, this, 5, hb.size)
                        this[size - 2] = 0x01; this[size - 1] = 0xBB.toByte()
                    }
                }
                out.write(req)
                val connResp = ByteArray(10)
                readFully(input, connResp)
                if (connResp[1] != 0x00.toByte()) continue

                sslSocket = SSLContext.getDefault().socketFactory.createSocket(socket, host, 443, true) as SSLSocket
                sslSocket.enabledProtocols = arrayOf("TLSv1.2", "TLSv1.3")
                sslSocket.soTimeout = 2500
                sslSocket.startHandshake()

                val httpReq = "GET /watch?v=jNQXAC9IVRw HTTP/1.1\r\nHost: www.youtube.com\r\nUser-Agent: Mozilla/5.0 Chrome/131.0.0.0\r\nConnection: close\r\n\r\n"
                sslSocket.outputStream.write(httpReq.toByteArray(Charsets.US_ASCII))
                sslSocket.outputStream.flush()

                val sb = StringBuilder()
                val buf = ByteArray(8192)
                var totalRead = 0
                val sslIn = sslSocket.inputStream
                while (totalRead < 320_000) {
                    val n = sslIn.read(buf)
                    if (n <= 0) break
                    totalRead += n
                    sb.append(String(buf, 0, n, Charsets.ISO_8859_1))
                    val match = Regex("""rr\d+---sn-[a-z0-9-]+\.googlevideo\.com""").find(sb)
                    if (match != null) {
                        return match.value
                    }
                }
            } catch (ignored: Exception) {
            } finally {
                runCatching { sslSocket?.close() }
                runCatching { socket?.close() }
            }
        }
        return DEFAULT_GGC_FALLBACK_HOST
    }

    private fun buildBenchmarkTargetsWithGgc(dnsIp: String): List<Pair<String, String>> {
        val base = getActiveTargets().toMutableList()
        val hasThumbs = base.any { it.second.contains("ytimg", ignoreCase = true) }
        if (!hasThumbs) {
            val webIdx = base.indexOfFirst { it.second.contains("youtube.com", ignoreCase = true) }
            val thumbEntry = Pair("YouTubeThumbs", "i.ytimg.com")
            if (webIdx >= 0) base.add(webIdx + 1, thumbEntry) else base.add(thumbEntry)
        }
        val hasDirectGgc = base.any { it.second.contains("sn-", ignoreCase = true) }
        if (!hasDirectGgc) {
            val ggcHost = discoverLiveGgcHost(dnsIp)
            val ytIdx = base.indexOfFirst { it.second.contains("googlevideo", ignoreCase = true) }
            val entry = Pair("YouTubeVideoGGC", ggcHost)
            if (ytIdx >= 0) {
                base.add(ytIdx + 1, entry)
            } else {
                base.add(entry)
            }
        }
        return base
    }

    private fun isBetterResult(candidate: StrategyTestResult, currentBest: StrategyTestResult?): Boolean {
        if (currentBest == null) return candidate.workingCount > 0
        if (candidate.workingCount == 0) return false
        if (currentBest.workingCount == 0) return true

        val candAllCritical = if (candidate.videoOk && candidate.thumbsOk && candidate.youtubeOk && candidate.discordOk) 1 else 0
        val bestAllCritical = if (currentBest.videoOk && currentBest.thumbsOk && currentBest.youtubeOk && currentBest.discordOk) 1 else 0
        if (candAllCritical != bestAllCritical) return candAllCritical > bestAllCritical

        if (candidate.videoOk != currentBest.videoOk) return candidate.videoOk
        if (candidate.thumbsOk != currentBest.thumbsOk) return candidate.thumbsOk

        val candCritical = (if (candidate.youtubeOk) 1 else 0) + (if (candidate.discordOk) 1 else 0)
        val bestCritical = (if (currentBest.youtubeOk) 1 else 0) + (if (currentBest.discordOk) 1 else 0)
        if (candCritical != bestCritical) return candCritical > bestCritical

        if (candidate.workingCount != currentBest.workingCount) return candidate.workingCount > currentBest.workingCount
        return candidate.latencyMs < currentBest.latencyMs
    }

    fun selectOptimalMtu(context: Context?): Pair<Int, String> {
        if (context == null) return Pair(1400, "1400 B (Анти-фрагментация DPI)")
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val actNet = cm?.activeNetwork
        val caps = cm?.getNetworkCapabilities(actNet)
        return when {
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> {
                Pair(1380, "1380 B (Оптимально для 4G/LTE сетей)")
            }
            else -> {
                Pair(1400, "1400 B (Рекомендовано для Wi-Fi и TV)")
            }
        }
    }

    fun isBlockedByTelegramOnlyMode(): Boolean {
        return GoGoVpnService.serviceRunning.value &&
            GoGoVpnService.activeMode.value == OperationMode.TELEGRAM_ONLY
    }

    private fun notifyTelegramOnlyBlocked(): Boolean {
        if (!isBlockedByTelegramOnlyMode()) return false
        logBenchmark("[Бенчмарк] Недоступно при активном режиме «Только Telegram». Остановите прокси или переключитесь на «VPN + DPI».")
        return true
    }

    suspend fun runFullSmartOptimization(
        context: Context,
        onProgressUpdate: (phase: String, progress: Float) -> Unit = { _, _ -> }
    ): SmartOptimizationResult? = withContext(Dispatchers.IO) {
        if (_isTesting.value || _isSynthesizing.value) return@withContext null
        if (notifyTelegramOnlyBlocked()) return@withContext null
        _isTesting.value = true
        _progress.value = 0f
        val settings = AppSettingsManager.getInstance(context)

        try {
            logBenchmark("⚡ КОМПЛЕКСНЫЙ УМНЫЙ АВТОПОДБОР")

            onProgressUpdate("Этап 1/4: Тестирование DNS-провайдеров...", 0.1f)
            _currentStrategyName.value = "Проверка DNS..."
            logBenchmark("[Этап 1/4] Тестирование DNS-провайдеров")

            val dnsCandidates = listOf(
                Pair(DnsMode.GOOGLE, DnsMode.GOOGLE.primaryIp),
                Pair(DnsMode.QUAD9, DnsMode.QUAD9.primaryIp),
                Pair(DnsMode.CLOUDFLARE, DnsMode.CLOUDFLARE.primaryIp),
                Pair(DnsMode.ADGUARD, DnsMode.ADGUARD.primaryIp),
                Pair(DnsMode.YANDEX, DnsMode.YANDEX.primaryIp)
            )

            var bestDns = DnsMode.GOOGLE
            var bestDnsPing = Long.MAX_VALUE
            var bestTrustedDns: DnsMode? = null
            var bestTrustedPing = Long.MAX_VALUE

            for ((dnsIdx, pair) in dnsCandidates.withIndex()) {
                val (mode, ip) = pair
                if (!_isTesting.value) return@withContext null
                val dnsProg = 0.05f + (dnsIdx.toFloat() / dnsCandidates.size) * 0.18f
                _progress.value = dnsProg
                onProgressUpdate("Этап 1/4: Проверка DNS (${mode.shortTitle})...", dnsProg)
                val ytPing = probeDnsLatency(ip, "www.youtube.com")
                val dcPing = probeDnsLatency(ip, "discord.com")
                val bothClean = ytPing < 9000L && dcPing < 9000L
                val avgPing = if (bothClean) (ytPing + dcPing) / 2L else 9999L
                logBenchmark("  • ${mode.title} ($ip): ${if (bothClean) "$avgPing ms (YT:${ytPing}ms DC:${dcPing}ms)" else "таймаут / заблокирован"}")
                if (bothClean) {
                    if (mode != DnsMode.YANDEX && avgPing < bestTrustedPing) {
                        bestTrustedPing = avgPing
                        bestTrustedDns = mode
                    }
                    if (avgPing < bestDnsPing) {
                        bestDnsPing = avgPing
                        bestDns = mode
                    }
                }
            }
            // Keep trusted global DNS (Google/Quad9/Cloudflare/AdGuard) whenever healthy under <350ms
            // so plaintext RU Yandex DNS doesn't override Google DNS purely for a 20ms cached lookup delta.
            if (bestTrustedDns != null && bestTrustedPing < 350L) {
                bestDns = bestTrustedDns
                bestDnsPing = bestTrustedPing
            }
            if (bestDnsPing >= 9000L) bestDnsPing = 0L
            logBenchmark("  🎯 Лучший DNS: ${bestDns.title} ($bestDnsPing ms)")

            onProgressUpdate("Этап 2/4: Калибровка MTU...", 0.25f)
            _currentStrategyName.value = "Калибровка MTU..."
            val (bestMtu, mtuDesc) = selectOptimalMtu(context)
            logBenchmark("[Этап 2/4] Оптимальный MTU: $mtuDesc")

            onProgressUpdate("Этап 3/4: Подбор стратегии обхода...", 0.4f)
            ensureDaemonReady()
            notifyDaemonDns(bestDns.primaryIp)

            val activeTargets = buildBenchmarkTargetsWithGgc(bestDns.primaryIp)
            preResolveTargets(activeTargets, bestDns.primaryIp)
            val candidates = _selectedCandidates.value.toList().ifEmpty {
                listOf(
                    DpiStrategy.BYEDPI_DEFAULT,
                    DpiStrategy.TV_ULTRA,
                    DpiStrategy.TV_FAST,
                    DpiStrategy.COMBO_ULTRA,
                    DpiStrategy.ROSTELECOM_MGTS,
                    DpiStrategy.DOMRU_TTK,
                    DpiStrategy.DISCORD_VOICE,
                    DpiStrategy.MOBILE_LTE
                )
            }

            logBenchmark("[Этап 3/4] Тестирование ${candidates.size} стратегий на ${activeTargets.size} ресурсах (включая GGC видео)")

            var bestStrategy: DpiStrategy = DpiStrategy.BYEDPI_DEFAULT
            var bestResult: StrategyTestResult? = null
            var runnerUpStrategy: DpiStrategy = DpiStrategy.TV_ULTRA

            val currentMap = _testResults.value.toMutableMap()
            val total = candidates.size

            for ((idx, strat) in candidates.withIndex()) {
                if (!_isTesting.value) return@withContext null
                _testingStrategyKey.value = strat.name
                _currentStrategyName.value = strat.title
                val progressVal = 0.4f + (idx.toFloat() / total) * 0.5f
                _progress.value = progressVal
                onProgressUpdate("Этап 3/4: ${strat.title} (${idx + 1}/$total)", progressVal)

                notifyDaemonStrategy(strat.name, strat.rawArgs, strict = true)
                delay(40)

                val result = testStrategyWithProbes(strat, strat.rawArgs, activeTargets)
                currentMap[strat] = result
                _testResults.value = HashMap(currentMap)

                if (isBetterResult(result, bestResult)) {
                    if (bestResult != null) {
                        runnerUpStrategy = bestStrategy
                    }
                    bestResult = result
                    bestStrategy = strat
                    _bestStrategy.value = strat
                } else if (runnerUpStrategy == bestStrategy && result.workingCount > 0) {
                    runnerUpStrategy = strat
                }
            }

            val maxWorking = bestResult?.workingCount ?: 0
            var bestStratPing = bestResult?.latencyMs ?: 0L
            if (bestStratPing >= 9000) bestStratPing = 0L
            if (runnerUpStrategy == bestStrategy) {
                runnerUpStrategy = candidates.firstOrNull { it != bestStrategy } ?: DpiStrategy.COMBO_ULTRA
            }

            logBenchmark("  🎯 Победитель: ${bestStrategy.title} ($bestStratPing ms, $maxWorking/${activeTargets.size} OK)")
            logBenchmark("  🛡️ Резерв Watchdog: ${runnerUpStrategy.title}")

            onProgressUpdate("Этап 4/4: Сохранение настроек...", 0.95f)
            _currentStrategyName.value = "Сохранение настроек..."

            settings.dnsMode = bestDns
            settings.vpnMtu = bestMtu
            settings.selectedStrategyName = bestStrategy.name
            settings.customArgs = bestStrategy.rawArgs
            settings.backupStrategyName = runnerUpStrategy.name
            settings.watchdogEnabled = true
            settings.autoFallbackEnabled = true

            logBenchmark("✅ Настройки сохранены: DNS=${bestDns.shortTitle}, MTU=$bestMtu B, Стратегия=${bestStrategy.title}")
            _progress.value = 1f

            return@withContext SmartOptimizationResult(
                bestDns = bestDns,
                bestDnsPingMs = bestDnsPing,
                bestMtu = bestMtu,
                bestMtuDescription = mtuDesc,
                bestStrategy = bestStrategy,
                bestStrategyPingMs = bestStratPing,
                runnerUpStrategy = runnerUpStrategy,
                workingTargetsCount = maxWorking,
                totalTargetsCount = activeTargets.size,
                isSplitTunnelActive = settings.splitTunnelingMode != "ALL",
                splitAppsCount = settings.getSplitTunnelingApps().size
            )
        } finally {
            _isTesting.value = false
            _testingStrategyKey.value = null
            _currentStrategyName.value = ""
            cleanupOrRestoreDaemon()
        }
    }

    suspend fun runAutoTune(
        candidates: List<DpiStrategy> = _selectedCandidates.value.toList(),
        onBestFound: (DpiStrategy) -> Unit = {}
    ): DpiStrategy? = withContext(Dispatchers.IO) {
        if (_isTesting.value || _isSynthesizing.value) return@withContext null
        if (notifyTelegramOnlyBlocked()) return@withContext null
        _isTesting.value = true
        _progress.value = 0f
        val currentMap = _testResults.value.toMutableMap()

        try {
            ensureDaemonReady()
            val activeDnsIp = context?.let { AppSettingsManager.getInstance(it).dnsMode.primaryIp } ?: "8.8.8.8"
            notifyDaemonDns(activeDnsIp)

            val activeTargets = buildBenchmarkTargetsWithGgc(activeDnsIp)
            preResolveTargets(activeTargets, activeDnsIp)
            logBenchmark("Запуск бенчмарка: ${candidates.size} стратегий (${activeTargets.size} ресурсов, включая GGC видео)")

            var fastestStrategy: DpiStrategy? = null
            var bestResult: StrategyTestResult? = null

            val total = candidates.size.coerceAtLeast(1)
            for ((index, strategy) in candidates.withIndex()) {
                if (!_isTesting.value) {
                    logBenchmark("[Бенчмарк] Прервано пользователем.")
                    return@withContext null
                }

                _testingStrategyKey.value = strategy.name
                _currentStrategyName.value = strategy.title
                _progress.value = index.toFloat() / total

                logBenchmark("[${index + 1}/$total] Проверка ${strategy.title}...")
                notifyDaemonStrategy(strategy.name, strategy.rawArgs, strict = true)
                delay(40)

                val result = testStrategyWithProbes(strategy, strategy.rawArgs, activeTargets)
                currentMap[strategy] = result
                _testResults.value = HashMap(currentMap)

                if (isBetterResult(result, bestResult)) {
                    bestResult = result
                    fastestStrategy = strategy
                    _bestStrategy.value = strategy
                }
            }

            _progress.value = 1f
            val chosen = fastestStrategy ?: DpiStrategy.BYEDPI_DEFAULT
            _bestStrategy.value = chosen
            val lowestLatency = bestResult?.latencyMs ?: 0L
            val maxWorkingTargets = bestResult?.workingCount ?: 0
            logBenchmark(">>> ЛУЧШАЯ СТРАТЕГИЯ: ${chosen.title} ($lowestLatency ms | $maxWorkingTargets/${activeTargets.size} OK)")
            onBestFound(chosen)
            return@withContext chosen
        } finally {
            _isTesting.value = false
            _testingStrategyKey.value = null
            _currentStrategyName.value = ""
            cleanupOrRestoreDaemon()
        }
    }

    suspend fun runCustomSynthesizer(
        onConfigSynthesized: (CustomSynthesizedConfig) -> Unit = {}
    ): CustomSynthesizedConfig? = withContext(Dispatchers.IO) {
        if (_isTesting.value || _isSynthesizing.value) return@withContext null
        if (notifyTelegramOnlyBlocked()) return@withContext null
        _isSynthesizing.value = true
        _progress.value = 0f

        try {
            ensureDaemonReady()
            val activeDnsIp = context?.let { AppSettingsManager.getInstance(it).dnsMode.primaryIp } ?: "8.8.8.8"
            notifyDaemonDns(activeDnsIp)
            val activeTargets = buildBenchmarkTargetsWithGgc(activeDnsIp)
            preResolveTargets(activeTargets, activeDnsIp)
            val liveGgcHost = activeTargets.firstOrNull {
                it.first.contains("GGC", ignoreCase = true) || it.second.contains("sn-", ignoreCase = true)
            }?.second ?: DEFAULT_GGC_FALLBACK_HOST
            logBenchmark("🛠 ЗАПУСК СИНТЕЗА ИНДИВИДУАЛЬНОЙ СТРАТЕГИИ")

            val winningPieces = mutableMapOf<String, String>()

            logBenchmark("[Этап 1/3] Поиск метода для YouTube (Web + GGC видео)...")
            val ytVariants = listOf(
                Pair("Core v2 Базовая (WS + Disorder)", DpiStrategy.BYEDPI_DEFAULT.rawArgs),
                Pair("Core v2 OOB + SLD Каскад", DpiStrategy.V2_OOB_PRO.rawArgs),
                Pair("Core v2 ALT1 (EndHost)", DpiStrategy.V2_ALT_ENDHOST.rawArgs),
                Pair("YouTube 4K Ultra (Core v2)", DpiStrategy.TV_ULTRA.rawArgs),
                Pair("YouTube WS (Window Clamp 2K)", DpiStrategy.YT_WS_PRO.rawArgs),
                Pair("Ростелеком / МГТС Оптика", DpiStrategy.ROSTELECOM_MGTS.rawArgs),
                Pair("Мобильный 4G / LTE (MSS 140)", DpiStrategy.MOBILE_LTE.rawArgs)
            )

            var bestYtParam = ytVariants[0].second
            var bestYtDesc = ytVariants[0].first

            for ((idx, v) in ytVariants.withIndex()) {
                if (!_isSynthesizing.value) return@withContext null
                _currentStrategyName.value = "YouTube: ${v.first}"
                _progress.value = 0.1f + (idx.toFloat() / ytVariants.size) * 0.25f
                notifyDaemonStrategy("CUSTOM", v.second, strict = true)
                delay(40)

                val p1 = probeSingleEndpoint("www.youtube.com", "YouTubeWeb", v.second)
                val p2 = probeSingleEndpoint(liveGgcHost, "YouTubeVideoGGC", v.second)

                if ((p1.isTlsOk || p1.isHttpOk) && (p2.isTlsOk || p2.isHttpOk)) {
                    val ping = (p1.pingMs + p2.pingMs) / 2
                    bestYtParam = v.second
                    bestYtDesc = v.first
                    logBenchmark("  🎯 YouTube + GGC доступен: '${v.first}' ($ping ms)")
                    break
                } else if (p1.isTlsOk || p2.isTlsOk) {
                    bestYtParam = v.second
                    bestYtDesc = v.first
                }
            }
            winningPieces["YouTube"] = bestYtDesc

            logBenchmark("[Этап 2/3] Поиск метода для Discord...")
            val discordVariants = listOf(
                Pair("Discord Turbo", DpiStrategy.DISCORD_VOICE.rawArgs),
                Pair("TLS + Disorder", DpiStrategy.BYEDPI_DEFAULT.rawArgs),
                Pair("Multi-Split", DpiStrategy.TV_FAST.rawArgs),
                Pair("TLS Rec SNI", "-r1+s -a1")
            )

            var bestDiscordParam = discordVariants[0].second
            var bestDiscordDesc = discordVariants[0].first

            for ((idx, v) in discordVariants.withIndex()) {
                if (!_isSynthesizing.value) return@withContext null
                _currentStrategyName.value = "Discord: ${v.first}"
                _progress.value = 0.35f + (idx.toFloat() / discordVariants.size) * 0.25f
                notifyDaemonStrategy("CUSTOM", v.second, strict = true)
                delay(40)

                val p1 = probeSingleEndpoint("discord.com", "DiscordMain", v.second)
                val p2 = probeSingleEndpoint("gateway.discord.gg", "DiscordGateway", v.second)

                if ((p1.isTlsOk || p1.isHttpOk) && (p2.isTlsOk || p2.isHttpOk)) {
                    val ping = (p1.pingMs + p2.pingMs) / 2
                    bestDiscordParam = v.second
                    bestDiscordDesc = v.first
                    logBenchmark("  🎯 Discord доступен: '${v.first}' ($ping ms)")
                    break
                } else if (p1.isTlsOk || p2.isTlsOk) {
                    bestDiscordParam = v.second
                    bestDiscordDesc = v.first
                }
            }
            winningPieces["Discord"] = bestDiscordDesc

            logBenchmark("[Этап 3/3] Поиск метода для Telegram API...")
            val tgVariants = listOf(
                Pair("TLS Rec SNI", "-r1+s -a1"),
                Pair("SNI + TLS Rec", "-s1+s -r1+s -a1"),
                Pair("Multi-SNI", "-s1+s -s3+s -s6+s -a1")
            )

            var bestTgDesc = tgVariants[0].first
            var bestTgParam = tgVariants[0].second
            for ((idx, v) in tgVariants.withIndex()) {
                if (!_isSynthesizing.value) return@withContext null
                _currentStrategyName.value = "Telegram: ${v.first}"
                _progress.value = 0.60f + (idx.toFloat() / tgVariants.size) * 0.15f
                notifyDaemonStrategy("CUSTOM", v.second, strict = true)
                delay(40)

                val p = probeSingleEndpoint("api.telegram.org", "TelegramAPI", v.second)
                if (p.isTlsOk || p.isHttpOk) {
                    bestTgDesc = v.first
                    bestTgParam = v.second
                    logBenchmark("  🎯 Telegram API доступен: '${v.first}' (${p.pingMs} ms)")
                    break
                }
            }
            winningPieces["Telegram"] = bestTgDesc

            val candidatePool = mutableListOf(
                Pair("Core v2 Базовая (WS + Disorder)", DpiStrategy.BYEDPI_DEFAULT.rawArgs),
                Pair("Core v2 OOB + SLD Каскад", DpiStrategy.V2_OOB_PRO.rawArgs),
                Pair("YouTube 4K Ultra (Core v2)", DpiStrategy.TV_ULTRA.rawArgs),
                Pair("Discord Voice + YouTube Turbo", DpiStrategy.DISCORD_VOICE.rawArgs),
                Pair("Smart Combo", DpiStrategy.COMBO_ULTRA.rawArgs)
            )

            val dynamicRaw = if (bestYtParam.isNotBlank()) {
                val mergedTokens = (bestYtParam.split(" ") + bestDiscordParam.split(" "))
                    .filter { it.isNotBlank() && !it.startsWith("-a") && !it.startsWith("delay=") }
                // Keep first occurrence per Core v2 key=value directive so conflicting values don't duplicate
                val seenKeys = mutableSetOf<String>()
                val deduped = mutableListOf<String>()
                for (tok in mergedTokens) {
                    val eqIdx = tok.indexOf('=')
                    if (eqIdx > 0) {
                        val key = tok.substring(0, eqIdx).lowercase()
                        if (seenKeys.add(key)) deduped.add(tok)
                    } else if (!deduped.contains(tok)) {
                        deduped.add(tok)
                    }
                }
                if (bestTgParam.isNotBlank() && !deduped.any { it.startsWith("tlsrec=") || it.startsWith("-r") }) {
                    deduped.add(bestTgParam)
                }
                (deduped + "delay=2").joinToString(" ")
            } else {
                DpiStrategy.BYEDPI_DEFAULT.rawArgs
            }
            candidatePool.add(Pair("Гибрид (YouTube + Discord + TG)", dynamicRaw))

            _currentStrategyName.value = "Валидация гибридов"
            var bestCandidateDesc = candidatePool[0].first
            var bestCandidateArgs = candidatePool[0].second
            var bestCandidateWorking = 0
            var bestCandidateLatency = 9999L

            for ((cIdx, candidate) in candidatePool.withIndex()) {
                if (!_isSynthesizing.value) return@withContext null
                _progress.value = 0.75f + (cIdx.toFloat() / candidatePool.size) * 0.22f
                _currentStrategyName.value = candidate.first.take(26)
                notifyDaemonStrategy("CUSTOM", candidate.second, strict = true)
                delay(40)

                var candWorking = 0
                var candLatencySum = 0L

                for ((tName, host) in activeTargets) {
                    val probe = probeSingleEndpoint(host, tName, candidate.second)
                    if (probe.isTlsOk || probe.isHttpOk) {
                        candWorking++
                        candLatencySum += probe.pingMs
                    }
                }

                val candAvgLatency = if (candWorking > 0) candLatencySum / candWorking else 9999L
                if (candWorking > bestCandidateWorking || (candWorking == bestCandidateWorking && candAvgLatency < bestCandidateLatency)) {
                    bestCandidateWorking = candWorking
                    bestCandidateLatency = candAvgLatency
                    bestCandidateDesc = candidate.first
                    bestCandidateArgs = candidate.second
                }
            }

            val finalLatency = if (bestCandidateLatency in 1..4000) bestCandidateLatency else 0L
            val finalConfig = CustomSynthesizedConfig(
                rawArgs = bestCandidateArgs,
                description = "Синтез: $bestCandidateDesc ($bestCandidateWorking/${activeTargets.size})",
                workingEndpoints = bestCandidateWorking,
                totalEndpoints = activeTargets.size,
                latencyMs = finalLatency,
                pieces = winningPieces
            )

            _progress.value = 1f
            logBenchmark("✅ СИНТЕЗ ЗАВЕРШЁН: ${finalConfig.description} (${finalConfig.latencyMs} ms)")
            onConfigSynthesized(finalConfig)
            return@withContext finalConfig
        } finally {
            _isSynthesizing.value = false
            _currentStrategyName.value = ""
            cleanupOrRestoreDaemon()
        }
    }

    suspend fun testSingle(strategy: DpiStrategy): StrategyTestResult = withContext(Dispatchers.IO) {
        if (notifyTelegramOnlyBlocked()) {
            return@withContext StrategyTestResult(
                strategy = strategy,
                isWorking = false,
                latencyMs = 9999L,
                youtubeOk = false,
                telegramOk = false,
                discordOk = false,
                probes = emptyList(),
                details = "Доступно в режиме VPN + DPI"
            )
        }
        val wasTesting = _isTesting.value
        _isTesting.value = true
        _testingStrategyKey.value = strategy.name
        _currentStrategyName.value = strategy.title
        try {
            ensureDaemonReady()
            val activeDnsIp = context?.let { AppSettingsManager.getInstance(it).dnsMode.primaryIp } ?: "8.8.8.8"
            notifyDaemonDns(activeDnsIp)
            val targets = buildBenchmarkTargetsWithGgc(activeDnsIp)
            preResolveTargets(targets, activeDnsIp)
            notifyDaemonStrategy(strategy.name, strategy.rawArgs, strict = true)
            delay(50)
            logBenchmark("[Тест] ${strategy.title}")
            val res = testStrategyWithProbes(strategy, strategy.rawArgs, targets)
            val currentMap = _testResults.value.toMutableMap()
            currentMap[strategy] = res
            _testResults.value = HashMap(currentMap)
            logBenchmark("[Итог] ${strategy.title}: ${res.details}")
            return@withContext res
        } finally {
            _testingStrategyKey.value = null
            if (!wasTesting) {
                _isTesting.value = false
                _currentStrategyName.value = ""
                cleanupOrRestoreDaemon()
            }
        }
    }

    suspend fun testCustomArgs(key: String, displayName: String, rawArgs: String): StrategyTestResult = withContext(Dispatchers.IO) {
        if (notifyTelegramOnlyBlocked()) {
            return@withContext StrategyTestResult(
                strategy = DpiStrategy.CUSTOM,
                customArgs = rawArgs,
                isWorking = false,
                latencyMs = 9999L,
                youtubeOk = false,
                telegramOk = false,
                discordOk = false,
                probes = emptyList(),
                details = "Доступно в режиме VPN + DPI"
            )
        }
        val wasTesting = _isTesting.value
        _isTesting.value = true
        _testingStrategyKey.value = key
        _currentStrategyName.value = displayName
        try {
            ensureDaemonReady()
            val activeDnsIp = context?.let { AppSettingsManager.getInstance(it).dnsMode.primaryIp } ?: "8.8.8.8"
            notifyDaemonDns(activeDnsIp)
            val targets = buildBenchmarkTargetsWithGgc(activeDnsIp)
            preResolveTargets(targets, activeDnsIp)
            notifyDaemonStrategy("CUSTOM", rawArgs, strict = true)
            delay(50)
            logBenchmark("[Тест конфига] $displayName")
            val res = testStrategyWithProbes(DpiStrategy.CUSTOM, rawArgs, targets)
            val customMap = _customTestResults.value.toMutableMap()
            customMap[key] = res
            _customTestResults.value = HashMap(customMap)
            logBenchmark("[Итог] $displayName: ${res.details}")
            return@withContext res
        } finally {
            _testingStrategyKey.value = null
            if (!wasTesting) {
                _isTesting.value = false
                _currentStrategyName.value = ""
                cleanupOrRestoreDaemon()
            }
        }
    }

    private fun notifyDaemonDns(dnsIp: String) {
        try {
            val encodedDns = URLEncoder.encode(dnsIp, "UTF-8")
            val conn = URL("$DNS_CONTROL_URL?ip=$encodedDns").openConnection() as HttpURLConnection
            conn.connectTimeout = 400
            conn.readTimeout = 400
            conn.requestMethod = "GET"
            conn.responseCode
            conn.disconnect()
        } catch (ignored: Exception) {}
    }

    private fun notifyDaemonStrategy(
        strategyName: String,
        rawArgs: String = "",
        strict: Boolean = false,
        youtubeWs: Int? = null
    ) {
        try {
            val encodedName = URLEncoder.encode(strategyName, "UTF-8")
            val encodedArgs = URLEncoder.encode(rawArgs, "UTF-8")
            val strictFlag = if (strict) "1" else "0"
            val ytwsQuery = if (youtubeWs != null) "&ytws=$youtubeWs" else ""
            val url = URL("$CONTROL_URL?name=$encodedName&args=$encodedArgs&strict=$strictFlag$ytwsQuery")
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 500
            conn.readTimeout = 500
            conn.requestMethod = "GET"
            conn.responseCode
            conn.disconnect()
        } catch (ignored: Exception) {}
    }

    private suspend fun testStrategyWithProbes(
        strategy: DpiStrategy,
        rawArgs: String,
        activeTargets: List<Pair<String, String>> = getActiveTargets()
    ): StrategyTestResult = coroutineScope {
        val semaphore = Semaphore(4)
        val probes = activeTargets.map { (targetName, host) ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    if (!_isTesting.value && !_isSynthesizing.value) {
                        EndpointProbe(targetName, host, false, false, 9999L, "CANCELLED")
                    } else {
                        val isGgcVideo = targetName.contains("GGC", ignoreCase = true) ||
                            host.contains("sn-", ignoreCase = true)
                        if (isGgcVideo) {
                            // Verify twice so a single lucky TLS handshake does not beat a rock-solid video strategy
                            val p1 = probeSingleEndpoint(host, targetName, rawArgs)
                            if (p1.isTlsOk || p1.isHttpOk) {
                                val p2 = probeSingleEndpoint(host, targetName, rawArgs)
                                if (p2.isTlsOk || p2.isHttpOk) {
                                    p1.copy(pingMs = (p1.pingMs + p2.pingMs) / 2L)
                                } else {
                                    p2
                                }
                            } else {
                                p1
                            }
                        } else {
                            probeSingleEndpoint(host, targetName, rawArgs)
                        }
                    }
                }
            }
        }.awaitAll()

        var successCount = 0
        var totalLatency = 0L
        var ytOk = false
        var videoOk = false
        val hasThumbsTarget = activeTargets.any { it.second.contains("ytimg", ignoreCase = true) }
        var thumbsOk = !hasThumbsTarget
        var tgOk = false
        var discordOk = false

        for (probe in probes) {
            val statusStr = if (probe.isTlsOk) "TLS:OK" else "TLS:ERROR"
            val httpStr = if (probe.isHttpOk) "HTTP:OK" else "HTTP:ERROR"
            logBenchmark(String.format("  %-18s %-10s %-10s | Ping: %d ms", probe.name, httpStr, statusStr, probe.pingMs))

            if (probe.isTlsOk || probe.isHttpOk) {
                successCount++
                totalLatency += probe.pingMs
                if (probe.name.contains("YouTubeWeb", ignoreCase = true)) ytOk = true
                if (probe.host.contains("ytimg", ignoreCase = true)) {
                    thumbsOk = true
                    ytOk = true
                }
                if (probe.name.contains("GGC", ignoreCase = true) || probe.host.contains("sn-", ignoreCase = true)) {
                    videoOk = true
                    ytOk = true
                }
                if (probe.name.contains("Telegram", ignoreCase = true)) tgOk = true
                if (probe.name.contains("Discord", ignoreCase = true)) discordOk = true
            }
        }

        val avgPing = if (successCount > 0) totalLatency / successCount else 9999L
        val isWorking = successCount >= 1
        val details = "$successCount/${activeTargets.size} ресурсов"

        StrategyTestResult(
            strategy = strategy,
            customArgs = rawArgs,
            isWorking = isWorking,
            latencyMs = avgPing,
            youtubeOk = ytOk,
            telegramOk = tgOk,
            discordOk = discordOk,
            probes = probes,
            details = details,
            workingCount = successCount,
            totalCount = activeTargets.size,
            videoOk = videoOk,
            thumbsOk = thumbsOk
        )
    }

    private fun probeSingleEndpoint(host: String, label: String, rawArgs: String = ""): EndpointProbe {
        val socksProbe = probeViaSocks(host, label)
        if (socksProbe.isTlsOk || socksProbe.isHttpOk) {
            return socksProbe
        }
        // Only fall back to direct Java socket probing when the local SOCKS proxy daemon is absent.
        // Never fall back after a real TSPU TLS timeout through SOCKS, or broken strategies look falsely green.
        if (socksProbe.status == "SOCKS_UNAVAILABLE" || socksProbe.status == "SOCKS_CONNECT_ERR") {
            return probeViaDirectSocket(host, label, rawArgs)
        }
        return socksProbe
    }

    private fun probeViaSocks(host: String, label: String): EndpointProbe {
        val primaryIp = resolvedHostCache[host] ?: try {
            val addrs = InetAddress.getAllByName(host).filterIsInstance<Inet4Address>()
            if (addrs.isNotEmpty()) {
                resolvedHostPool.putIfAbsent(host, addrs)
                addrs.first().also { resolvedHostCache[host] = it }
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }

        val firstProbe = probeViaSocksIp(host, label, primaryIp)
        if (firstProbe.isTlsOk || firstProbe.isHttpOk ||
            firstProbe.status == "SOCKS_UNAVAILABLE" || firstProbe.status == "SOCKS_CONNECT_ERR"
        ) {
            return firstProbe
        }

        // For multi-edge YouTube thumbnail hosts (i.ytimg.com / yt3.ggpht.com), ISPs frequently
        // IP-blackhole a subset of the round-robin A-records regardless of strategy. Sample up to
        // 3 evenly-strided alternate A-records and promote the first reachable IP for fair scoring.
        val isThumbHost = host.contains("ytimg", ignoreCase = true) || host.contains("ggpht", ignoreCase = true)
        val pool = resolvedHostPool[host].orEmpty().filter { it != primaryIp }
        if (isThumbHost && pool.isNotEmpty()) {
            val maxTries = minOf(3, pool.size)
            for (i in 0 until maxTries) {
                val altIp = pool[(i * pool.size) / maxTries]
                val altProbe = probeViaSocksIp(host, label, altIp)
                if (altProbe.isTlsOk || altProbe.isHttpOk) {
                    resolvedHostCache[host] = altIp
                    return altProbe
                }
            }
        }
        return firstProbe
    }

    private fun probeViaSocksIp(host: String, label: String, resolvedIp: Inet4Address?): EndpointProbe {
        val startTime = System.currentTimeMillis()
        var httpOk = false

        try {
            val socket = Socket()
            socket.connect(InetSocketAddress(SOCKS_HOST, SOCKS_PORT), 600)
            socket.soTimeout = 2000

            val out: OutputStream = socket.getOutputStream()
            val input: InputStream = socket.getInputStream()

            out.write(byteArrayOf(0x05, 0x01, 0x00))
            val authResp = ByteArray(2)
            readFully(input, authResp)
            if (authResp[0] != 0x05.toByte() || authResp[1] != 0x00.toByte()) {
                socket.close()
                return EndpointProbe(label, host, false, false, 9999, "SOCKS_AUTH_ERR")
            }

            val req = if (resolvedIp is Inet4Address) {
                val ipBytes = resolvedIp.address
                val r = ByteArray(4 + 4 + 2)
                r[0] = 0x05
                r[1] = 0x01
                r[2] = 0x00
                r[3] = 0x01
                System.arraycopy(ipBytes, 0, r, 4, 4)
                r[8] = 0x01
                r[9] = 0xBB.toByte()
                r
            } else {
                val domainBytes = host.toByteArray(Charsets.US_ASCII)
                val r = ByteArray(4 + 1 + domainBytes.size + 2)
                r[0] = 0x05
                r[1] = 0x01
                r[2] = 0x00
                r[3] = 0x03
                r[4] = domainBytes.size.toByte()
                System.arraycopy(domainBytes, 0, r, 5, domainBytes.size)
                r[r.size - 2] = 0x01
                r[r.size - 1] = 0xBB.toByte()
                r
            }
            out.write(req)

            val connResp = ByteArray(10)
            readFully(input, connResp)
            if (connResp[1] != 0x00.toByte()) {
                socket.close()
                return EndpointProbe(label, host, false, false, 9999, "SOCKS_CONNECT_ERR")
            }

            val sslContext = SSLContext.getDefault()
            val sslSocket = sslContext.socketFactory.createSocket(socket, host, 443, true) as SSLSocket
            sslSocket.enabledProtocols = arrayOf("TLSv1.2", "TLSv1.3")
            sslSocket.soTimeout = 2500
            sslSocket.startHandshake()

            val sslOut = sslSocket.outputStream
            val sslIn = sslSocket.inputStream
            val httpRequest = "GET / HTTP/1.1\r\nHost: $host\r\nUser-Agent: Mozilla/5.0 (GoGoDPI Probe)\r\nConnection: close\r\n\r\n"
            sslOut.write(httpRequest.toByteArray(Charsets.US_ASCII))
            sslOut.flush()

            val headBuf = ByteArray(16)
            val n = sslIn.read(headBuf)
            if (n > 4) {
                val header = String(headBuf, 0, n, Charsets.US_ASCII)
                if (header.startsWith("HTTP/1.")) {
                    httpOk = true
                }
            }
            val elapsed = System.currentTimeMillis() - startTime
            sslSocket.close()

            val status = if (httpOk) "OK" else "TLS_OK"

            return EndpointProbe(
                name = label,
                host = host,
                isTlsOk = true,
                isHttpOk = httpOk,
                pingMs = if (elapsed > 0) elapsed else 15L,
                status = status
            )
        } catch (e: java.net.ConnectException) {
            return EndpointProbe(label, host, false, false, 9999, "SOCKS_UNAVAILABLE")
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - startTime
            return EndpointProbe(label, host, false, false, if (elapsed > 10) elapsed else 9999L, "ERROR")
        }
    }

    private fun probeViaDirectSocket(host: String, label: String, rawArgs: String): EndpointProbe {
        val startTime = System.currentTimeMillis()
        var tlsOk = false
        var httpOk = false

        try {
            val socket = Socket()
            socket.connect(InetSocketAddress(host, 443), 2500)
            socket.soTimeout = 2500
            socket.tcpNoDelay = true

            val clientHello = buildClientHello(host)

            val splitPos = when {
                rawArgs.contains("-r1") -> 1
                rawArgs.contains("-r2") -> 2
                else -> 2
            }

            val out = socket.getOutputStream()
            val input = socket.getInputStream()
            val sniPos = findSniPosition(clientHello)

            if (rawArgs.contains("-s") || rawArgs.contains("TV_ULTRA")) {
                val base = if (sniPos > 0) sniPos else 100
                val cuts = mutableListOf(1)
                for (inc in listOf(1, 3, 6, 9, 12, 15, 20, 30)) {
                    val p = base + inc
                    if (p < clientHello.size) cuts.add(p)
                }
                cuts.sort()
                var last = 0
                for (c in cuts) {
                    if (c > last) {
                        out.write(clientHello, last, c - last)
                        out.flush()
                        Thread.sleep(1)
                        last = c
                    }
                }
                if (last < clientHello.size) {
                    out.write(clientHello, last, clientHello.size - last)
                    out.flush()
                }
            } else if (rawArgs.contains("-r")) {
                val recs = splitIntoTlsRecords(clientHello, splitPos)
                for ((idx, r) in recs.withIndex()) {
                    out.write(r)
                    out.flush()
                    if (idx < recs.size - 1) Thread.sleep(2)
                }
            } else {
                out.write(clientHello, 0, splitPos)
                out.flush()
                Thread.sleep(2)
                out.write(clientHello, splitPos, clientHello.size - splitPos)
                out.flush()
            }

            val resp = ByteArray(5)
            readFully(input, resp)
            if (resp[0] == 0x16.toByte() && resp[1] == 0x03.toByte()) {
                tlsOk = true
                httpOk = true
            }
            socket.close()
        } catch (e: Exception) {
            Log.d(TAG, "Direct probe for $host: ${e.message}")
        }

        val elapsed = System.currentTimeMillis() - startTime
        val status = if (tlsOk) "OK" else "ERROR"
        return EndpointProbe(
            name = label,
            host = host,
            isTlsOk = tlsOk,
            isHttpOk = httpOk,
            pingMs = if (tlsOk && elapsed > 0) elapsed else 9999L,
            status = status
        )
    }

    private fun splitIntoTlsRecords(payload: ByteArray, splitPos: Int): List<ByteArray> {
        if (payload.size < 10 || payload[0] != 0x16.toByte()) {
            return listOf(payload)
        }
        val pos = if (splitPos in 1 until (payload.size - 5)) splitPos else 2
        val r1BodyLen = pos
        val r2BodyLen = (payload.size - 5) - pos

        val r1 = ByteArray(5 + r1BodyLen)
        r1[0] = 0x16
        r1[1] = payload[1]
        r1[2] = payload[2]
        r1[3] = ((r1BodyLen shr 8) and 0xFF).toByte()
        r1[4] = (r1BodyLen and 0xFF).toByte()
        System.arraycopy(payload, 5, r1, 5, r1BodyLen)

        val r2 = ByteArray(5 + r2BodyLen)
        r2[0] = 0x16
        r2[1] = payload[1]
        r2[2] = payload[2]
        r2[3] = ((r2BodyLen shr 8) and 0xFF).toByte()
        r2[4] = (r2BodyLen and 0xFF).toByte()
        System.arraycopy(payload, 5 + pos, r2, 5, r2BodyLen)

        return listOf(r1, r2)
    }

    private fun findSniPosition(payload: ByteArray): Int {
        for (i in 0 until payload.size - 4) {
            if (payload[i] == 0x00.toByte() && payload[i + 1] == 0x00.toByte() && payload[i + 4] == 0x00.toByte()) {
                return i + 5
            }
        }
        return -1
    }

    private fun buildClientHello(host: String): ByteArray {
        val hostBytes = host.toByteArray(Charsets.US_ASCII)
        val sniExtLen = 2 + 2 + 1 + 2 + hostBytes.size
        val totalExtLen = sniExtLen + 8
        val handshakeLen = 2 + 32 + 1 + 2 + 2 + 1 + 1 + 2 + totalExtLen
        val recordLen = 4 + handshakeLen

        val buf = ByteArray(5 + recordLen)
        var p = 0

        buf[p++] = 0x16
        buf[p++] = 0x03
        buf[p++] = 0x01
        buf[p++] = ((recordLen shr 8) and 0xFF).toByte()
        buf[p++] = (recordLen and 0xFF).toByte()

        buf[p++] = 0x01
        buf[p++] = 0x00
        buf[p++] = ((handshakeLen shr 8) and 0xFF).toByte()
        buf[p++] = (handshakeLen and 0xFF).toByte()

        buf[p++] = 0x03
        buf[p++] = 0x03

        for (i in 0 until 32) buf[p++] = 0x42.toByte()

        buf[p++] = 0x00

        buf[p++] = 0x00
        buf[p++] = 0x04
        buf[p++] = 0x13.toByte()
        buf[p++] = 0x01.toByte()
        buf[p++] = 0xc0.toByte()
        buf[p++] = 0x2f.toByte()

        buf[p++] = 0x01
        buf[p++] = 0x00

        buf[p++] = ((totalExtLen shr 8) and 0xFF).toByte()
        buf[p++] = (totalExtLen and 0xFF).toByte()

        buf[p++] = 0x00
        buf[p++] = 0x00
        val sniDataLen = sniExtLen - 4
        buf[p++] = ((sniDataLen shr 8) and 0xFF).toByte()
        buf[p++] = (sniDataLen and 0xFF).toByte()
        val sniListLen = sniDataLen - 2
        buf[p++] = ((sniListLen shr 8) and 0xFF).toByte()
        buf[p++] = (sniListLen and 0xFF).toByte()
        buf[p++] = 0x00
        buf[p++] = ((hostBytes.size shr 8) and 0xFF).toByte()
        buf[p++] = (hostBytes.size and 0xFF).toByte()
        System.arraycopy(hostBytes, 0, buf, p, hostBytes.size)
        p += hostBytes.size

        buf[p++] = 0x00
        buf[p++] = 0x2b
        buf[p++] = 0x00
        buf[p++] = 0x04
        buf[p++] = 0x03
        buf[p++] = 0x03
        buf[p++] = 0x03
        buf[p] = 0x02

        return buf
    }

    private fun readFully(input: InputStream, buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val count = input.read(buffer, offset, buffer.size - offset)
            if (count < 0) break
            offset += count
        }
    }
}
