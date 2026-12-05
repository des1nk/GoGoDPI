package com.gogodpi.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class CoreV2StatsSnapshot(
    val isLive: Boolean = false,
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
    val windowUnclamps: Long = 0L
)

/**
 * Lightweight live poller for GoGoDPI Core v2 local control API (/stats).
 * Runs strictly while VPN is active AND UI is in foreground; pauses completely in background.
 */
@Composable
fun rememberCoreV2Telemetry(isRunning: Boolean): State<CoreV2StatsSnapshot> {
    val uiForeground = LocalUiForeground.current
    val snapshot = remember { mutableStateOf(CoreV2StatsSnapshot()) }

    LaunchedEffect(isRunning, uiForeground) {
        if (!isRunning) {
            snapshot.value = CoreV2StatsSnapshot()
            return@LaunchedEffect
        }
        if (!uiForeground) return@LaunchedEffect

        while (true) {
            val fetched = withContext(Dispatchers.IO) { fetchCoreV2Stats() }
            if (fetched != null) {
                snapshot.value = fetched
            }
            delay(2500L)
        }
    }
    return snapshot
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
            windowUnclamps = json.optLong("window_unclamps", 0L)
        )
    } catch (_: Exception) {
        null
    } finally {
        conn?.disconnect()
    }
}
