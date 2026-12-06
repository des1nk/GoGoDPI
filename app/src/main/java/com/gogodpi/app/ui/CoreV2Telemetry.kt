package com.gogodpi.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class CoreV2StatsSnapshot(
    val isLive: Boolean = false,
    val mode: String = "full_vpn",
    val totalConnections: Long = 0L,
    val tlsDesynced: Long = 0L,
    val httpDesynced: Long = 0L,
    val udpFakesSent: Long = 0L,
    val quicDropped: Long = 0L,
    val antiStallRecovered: Long = 0L,
    val ipFailoverRecovered: Long = 0L,
    val deadIpBypassed: Long = 0L,
    val deadIpsCount: Int = 0,
    val healthyIpsCount: Int = 0,
    val windowUnclamps: Long = 0L,
    val tgActiveConns: Int = 0,
    val tgTotalConns: Long = 0L,
    val tgWsDirect: Long = 0L,
    val tgCfFallback: Long = 0L,
    val tgTcpFallback: Long = 0L,
    val tgPoolReady: Int = 0
)

/**
 * Shared single-poller telemetry hub so multiple mounted tabs (e.g. TV Dashboard + Settings Monitor)
 * share one /stats connection loop while at least one active UI observer is foregrounded.
 */
private object CoreV2TelemetryHub {
    private val hubScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val _snapshot = MutableStateFlow(CoreV2StatsSnapshot())
    val snapshot: StateFlow<CoreV2StatsSnapshot> = _snapshot.asStateFlow()

    private var activeConsumers = 0
    private var pollingJob: Job? = null

    fun acquire() {
        synchronized(lock) {
            activeConsumers++
            if (activeConsumers == 1 && pollingJob?.isActive != true) {
                pollingJob = hubScope.launch {
                    while (isActive) {
                        val fetched = fetchCoreV2Stats()
                        if (fetched != null) {
                            _snapshot.value = fetched
                        }
                        delay(2500L)
                    }
                }
            }
        }
    }

    fun release() {
        synchronized(lock) {
            activeConsumers = (activeConsumers - 1).coerceAtLeast(0)
            if (activeConsumers == 0) {
                pollingJob?.cancel()
                pollingJob = null
            }
        }
    }

    fun resetIfStopped() {
        synchronized(lock) {
            if (activeConsumers == 0 && _snapshot.value.isLive) {
                _snapshot.value = CoreV2StatsSnapshot()
            }
        }
    }
}

/**
 * Lightweight shared live poller for GoGoDPI Core v2 local control API (/stats).
 * Runs strictly while VPN is active AND at least one observer is in foreground.
 */
@Composable
fun rememberCoreV2Telemetry(isRunning: Boolean): State<CoreV2StatsSnapshot> {
    val uiForeground = LocalUiForeground.current
    val active = isRunning && uiForeground

    DisposableEffect(active) {
        if (active) {
            CoreV2TelemetryHub.acquire()
        } else if (!isRunning) {
            CoreV2TelemetryHub.resetIfStopped()
        }
        onDispose {
            if (active) {
                CoreV2TelemetryHub.release()
            }
            if (!isRunning) {
                CoreV2TelemetryHub.resetIfStopped()
            }
        }
    }

    return CoreV2TelemetryHub.snapshot.collectAsState()
}

private fun fetchCoreV2Stats(): CoreV2StatsSnapshot? {
    var conn: HttpURLConnection? = null
    return try {
        conn = (URL("http://127.0.0.1:1081/stats").openConnection() as HttpURLConnection).apply {
            connectTimeout = 450
            readTimeout = 450
            requestMethod = "GET"
        }
        if (conn.responseCode != 200) return null
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        CoreV2StatsSnapshot(
            isLive = true,
            mode = json.optString("mode", "full_vpn"),
            totalConnections = json.optLong("total_connections", 0L),
            tlsDesynced = json.optLong("tls_desynced", 0L),
            httpDesynced = json.optLong("http_desynced", 0L),
            udpFakesSent = json.optLong("udp_fakes_sent", 0L),
            quicDropped = json.optLong("quic_dropped", 0L),
            antiStallRecovered = json.optLong("anti_stall_recovered", 0L),
            ipFailoverRecovered = json.optLong("ip_failover_recovered", 0L),
            deadIpBypassed = json.optLong("dead_ip_bypassed", 0L),
            deadIpsCount = json.optInt("dead_ips_count", 0),
            healthyIpsCount = json.optInt("healthy_ips_count", 0),
            windowUnclamps = json.optLong("window_unclamps", 0L),
            tgActiveConns = json.optInt("tg_active_conns", 0),
            tgTotalConns = json.optLong("tg_total_conns", 0L),
            tgWsDirect = json.optLong("tg_ws_direct", 0L),
            tgCfFallback = json.optLong("tg_cf_fallback", 0L),
            tgTcpFallback = json.optLong("tg_tcp_fallback", 0L),
            tgPoolReady = json.optInt("tg_pool_ready", 0)
        )
    } catch (_: Exception) {
        null
    } finally {
        conn?.disconnect()
    }
}
