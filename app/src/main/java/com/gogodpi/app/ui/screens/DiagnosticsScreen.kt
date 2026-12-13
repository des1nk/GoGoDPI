package com.gogodpi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gogodpi.app.ui.AppLayoutProfile
import com.gogodpi.app.ui.CoreV2StatsSnapshot
import com.gogodpi.app.ui.CoreV2TelemetryHistory
import com.gogodpi.app.ui.Glass
import com.gogodpi.app.ui.GlassCard
import com.gogodpi.app.ui.GlassChip
import com.gogodpi.app.ui.GlassIconButton

private fun String.isErrLine() = contains("ERROR", true) || contains("FAIL", true) || contains("⛔")
private fun String.isOkLine() = contains("OK", true) || contains("УСПЕХ", true) || contains("✅") || contains("🎯") ||
    contains("IP-failover recovered", true) || contains("Dead-IP bypass", true) || contains("Anti-stall recovered", true)

private data class HumanEvent(
    val time: String,
    val title: String,
    val detail: String,
    val accent: Color
)

private val REGEX_LOG_TIME = Regex("^\\[(\\d{2}:\\d{2}:\\d{2})]\\s*")
private val REGEX_SNI = Regex("sni=(\\S+)")
private val REGEX_DEAD = Regex("dead=(\\S+)")
private val REGEX_HEALTHY = Regex("healthy=(\\S+)")
private val REGEX_HOST = Regex("host=(\\S+)")
private val REGEX_PROFILE = Regex("profile=(\\S+)")
private val REGEX_BRACKET_PREFIX = Regex("^\\[[^]]+]\\s*")

private fun parseHumanEvent(raw: String): HumanEvent {
    val timeMatch = REGEX_LOG_TIME.find(raw)
    val time = timeMatch?.groupValues?.getOrNull(1).orEmpty()
    val body = if (timeMatch != null) raw.removeRange(timeMatch.range).trim() else raw.trim()

    return when {
        body.contains("Dead-IP bypass", true) -> {
            val sni = REGEX_SNI.find(body)?.groupValues?.getOrNull(1) ?: "CDN"
            val dead = REGEX_DEAD.find(body)?.groupValues?.getOrNull(1) ?: ""
            val healthy = REGEX_HEALTHY.find(body)?.groupValues?.getOrNull(1) ?: ""
            HumanEvent(time, "Мгновенный обход мёртвого IP ($sni)", "$dead → $healthy", Glass.Green)
        }
        body.contains("IP-failover recovered", true) -> {
            val sni = REGEX_SNI.find(body)?.groupValues?.getOrNull(1) ?: "домен"
            val dead = REGEX_DEAD.find(body)?.groupValues?.getOrNull(1) ?: ""
            val healthy = REGEX_HEALTHY.find(body)?.groupValues?.getOrNull(1) ?: ""
            HumanEvent(time, "Автопереключение IP для $sni", "$dead → $healthy", Glass.Green)
        }
        body.contains("Anti-stall recovered", true) -> {
            val host = REGEX_HOST.find(body)?.groupValues?.getOrNull(1) ?: "хост"
            HumanEvent(time, "Восстановлено соединение ($host)", "Подобрана запасная стратегия без разрыва", Glass.Cyan)
        }
        body.contains("Очистка памяти фона", true) -> {
            HumanEvent(time, "Умная очистка памяти фона", "Освобождены буферы UI, VPN продолжает работу", Glass.Cyan)
        }
        body.contains("[BENCHMARK]", true) -> {
            val clean = body.removePrefix("[BENCHMARK]").trim()
            HumanEvent(time, "Проверка стратегий", clean, Glass.Yellow)
        }
        body.contains("[TG-PROXY]", true) -> {
            val clean = body.removePrefix("[TG-PROXY]").trim()
            HumanEvent(time, "Telegram-прокси (без VPN)", clean, Glass.Telegram)
        }
        body.contains("[TG-WS]", true) -> {
            val clean = body.removePrefix("[TG-WS]").trim()
            HumanEvent(time, "MTProto WebSocket", clean, Glass.Telegram)
        }
        body.contains("Watchdog", true) -> {
            HumanEvent(time, "Watchdog контроль", body.replace(REGEX_BRACKET_PREFIX, ""), Glass.Purple)
        }
        body.isErrLine() -> {
            HumanEvent(time, "Сетевое предупреждение", body.replace(REGEX_BRACKET_PREFIX, ""), Glass.Red)
        }
        body.contains("[CoreV2] TLS", true) -> {
            val sni = REGEX_SNI.find(body)?.groupValues?.getOrNull(1)?.ifBlank { null }
                ?: REGEX_HOST.find(body)?.groupValues?.getOrNull(1) ?: "TLS"
            val prof = REGEX_PROFILE.find(body)?.groupValues?.getOrNull(1) ?: "general"
            HumanEvent(time, "TLS обход · $sni", "Профиль: $prof", Glass.Cyan)
        }
        else -> {
            val clean = body.replace(REGEX_BRACKET_PREFIX, "").trim()
            HumanEvent(time, clean.take(54), clean, if (body.isOkLine()) Glass.Green else Glass.Secondary)
        }
    }
}

@Composable
fun DiagnosticsTab(
    logs: List<String>,
    telemetry: CoreV2StatsSnapshot,
    history: CoreV2TelemetryHistory = CoreV2TelemetryHistory(),
    isRunning: Boolean,
    isTelegramOnly: Boolean = false,
    activeStrategyTitle: String = "",
    dnsLabel: String = "",
    mtuLabel: String = "",
    proxyPort: Int = 1443,
    uiProfile: AppLayoutProfile,
    contentPadding: PaddingValues,
    embedded: Boolean = false,
    entryFocusRequester: FocusRequester? = null,
    railFocusRequester: FocusRequester? = null,
    onCopyReport: () -> Unit,
    onClearLogs: () -> Unit
) {
    var rawMode by rememberSaveable { mutableStateOf(false) }
    var errorsOnly by rememberSaveable { mutableStateOf(false) }

    val visibleLogs = remember(logs, errorsOnly, rawMode) {
        val base = if (errorsOnly) logs.filter { it.isErrLine() } else logs
        if (!rawMode) {
            // In human mode, prioritize meaningful events (filter out noisy low-level TLS lines if we have rich events)
            val significant = base.filterNot { it.contains("[CoreV2] TLS host=", true) }
            if (significant.isNotEmpty()) significant.takeLast(80).reversed() else base.takeLast(60).reversed()
        } else {
            base
        }
    }
    val listState = rememberLazyListState()

    LaunchedEffect(visibleLogs.size, rawMode) {
        if (rawMode && visibleLogs.isNotEmpty()) {
            listState.animateScrollToItem(visibleLogs.size - 1)
        }
    }

    Box(
        modifier = if (embedded) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .fillMaxSize()
                .padding(contentPadding)
        },
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = if (embedded) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxSize()
                    .widthIn(max = 1180.dp)
            },
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ── 1. Live Telemetry Tiles + Real-Time Sparkline Charts ────────
            val sparkHeight = if (uiProfile.isExpanded) 26.dp else 22.dp
            if (isTelegramOnly) {
                if (uiProfile.isExpanded) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TelemetryStatTile(
                            label = "Сессии",
                            value = if (isRunning) "${telemetry.tgActiveConns}" else "—",
                            sub = if (isRunning) "Без VPN" else "Прокси выкл",
                            accent = Glass.Telegram,
                            tint = Glass.Telegram.copy(alpha = 0.09f),
                            samples = history.tgActiveSeries,
                            isLive = isRunning,
                            sparkHeight = sparkHeight,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatTile(
                            label = "Всего",
                            value = if (isRunning) "${telemetry.tgTotalConns}" else "—",
                            sub = "MTProto WS",
                            accent = Glass.Cyan,
                            samples = history.tgTotalActivity,
                            isLive = isRunning,
                            sparkHeight = sparkHeight,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatTile(
                            label = "WS-пул",
                            value = if (isRunning) "${telemetry.tgPoolReady}" else "—",
                            sub = "Готово",
                            accent = Glass.Green,
                            tint = Glass.Green.copy(alpha = 0.09f),
                            samples = history.tgPoolSeries,
                            isLive = isRunning,
                            sparkHeight = sparkHeight,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatTile(
                            label = "WS / CF",
                            value = if (isRunning) "${telemetry.tgWsDirect} / ${telemetry.tgCfFallback}" else "—",
                            sub = "TCP: ${telemetry.tgTcpFallback}",
                            accent = Glass.Orange,
                            samples = history.tgTransportActivity,
                            isLive = isRunning,
                            sparkHeight = sparkHeight,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryStatTile(
                            label = "Сессии",
                            value = if (isRunning) "${telemetry.tgActiveConns}" else "—",
                            sub = "Всего: ${telemetry.tgTotalConns}",
                            accent = Glass.Telegram,
                            tint = Glass.Telegram.copy(alpha = 0.09f),
                            samples = history.tgActiveSeries,
                            isLive = isRunning,
                            sparkHeight = sparkHeight,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatTile(
                            label = "WS-пул",
                            value = if (isRunning) "${telemetry.tgPoolReady}" else "—",
                            sub = "Готово",
                            accent = Glass.Green,
                            tint = Glass.Green.copy(alpha = 0.09f),
                            samples = history.tgPoolSeries,
                            isLive = isRunning,
                            sparkHeight = sparkHeight,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatTile(
                            label = "WS / CF",
                            value = if (isRunning) "${telemetry.tgWsDirect}/${telemetry.tgCfFallback}" else "—",
                            sub = "TCP: ${telemetry.tgTcpFallback}",
                            accent = Glass.Cyan,
                            samples = history.tgTransportActivity,
                            isLive = isRunning,
                            sparkHeight = sparkHeight,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else if (uiProfile.isExpanded) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TelemetryStatTile(
                        label = "TLS-обход",
                        value = if (isRunning) "${telemetry.tlsDesynced}" else "—",
                        sub = if (isRunning) "Сокетов: ${telemetry.totalConnections}" else "Туннель выкл",
                        accent = Glass.Cyan,
                        samples = history.tlsActivity,
                        isLive = isRunning,
                        sparkHeight = sparkHeight,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryStatTile(
                        label = "IP-Failover",
                        value = if (isRunning) "${telemetry.ipFailoverRecovered}" else "—",
                        sub = "Превью и YT",
                        accent = Glass.Green,
                        tint = Glass.Green.copy(alpha = 0.09f),
                        samples = history.failoverActivity,
                        isLive = isRunning,
                        sparkHeight = sparkHeight,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryStatTile(
                        label = "Обход IP",
                        value = if (isRunning) "${telemetry.deadIpBypassed}" else "—",
                        sub = "Мёртвых: ${telemetry.deadIpsCount}",
                        accent = Glass.Purple,
                        tint = Glass.Purple.copy(alpha = 0.08f),
                        samples = history.deadIpSeries,
                        isLive = isRunning,
                        sparkHeight = sparkHeight,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryStatTile(
                        label = "QUIC / WS",
                        value = if (isRunning) "${telemetry.quicDropped} / ${telemetry.windowUnclamps}" else "—",
                        sub = "Core v2",
                        accent = Glass.Orange,
                        samples = history.quicWsActivity,
                        isLive = isRunning,
                        sparkHeight = sparkHeight,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TelemetryStatTile(
                        label = "IP-Failover",
                        value = if (isRunning) "${telemetry.ipFailoverRecovered}" else "—",
                        sub = "Спасено",
                        accent = Glass.Green,
                        tint = Glass.Green.copy(alpha = 0.09f),
                        samples = history.failoverActivity,
                        isLive = isRunning,
                        sparkHeight = sparkHeight,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryStatTile(
                        label = "Обход IP",
                        value = if (isRunning) "${telemetry.deadIpBypassed}" else "—",
                        sub = "Мёртвых: ${telemetry.deadIpsCount}",
                        accent = Glass.Cyan,
                        tint = Glass.Cyan.copy(alpha = 0.09f),
                        samples = history.deadIpSeries,
                        isLive = isRunning,
                        sparkHeight = sparkHeight,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryStatTile(
                        label = "TLS",
                        value = if (isRunning) "${telemetry.tlsDesynced}" else "—",
                        sub = "Сокетов",
                        accent = Glass.Purple,
                        samples = history.tlsActivity,
                        isLive = isRunning,
                        sparkHeight = sparkHeight,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // ── 2. Event Feed / Raw Terminal Card ───────────────────────────
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = Glass.CardShape,
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Feed Toolbar
                    val compactBar = !uiProfile.isExpanded
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f, fill = false),
                            horizontalArrangement = Arrangement.spacedBy(if (compactBar) 6.dp else 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val modeMod = Modifier
                                .then(if (entryFocusRequester != null) Modifier.focusRequester(entryFocusRequester) else Modifier)
                                .then(if (railFocusRequester != null) Modifier.focusProperties { left = railFocusRequester } else Modifier)
                            GlassChip(
                                label = "События",
                                selected = !rawMode && !errorsOnly,
                                horizontalPadding = if (compactBar) 10.dp else 14.dp,
                                fontSize = if (compactBar) 12.sp else 13.sp,
                                onClick = {
                                    rawMode = false
                                    errorsOnly = false
                                },
                                modifier = modeMod
                            )
                            GlassChip(
                                label = if (compactBar) "Лог" else "Сырой лог",
                                selected = rawMode && !errorsOnly,
                                horizontalPadding = if (compactBar) 10.dp else 14.dp,
                                fontSize = if (compactBar) 12.sp else 13.sp,
                                onClick = {
                                    rawMode = true
                                    errorsOnly = false
                                }
                            )
                            GlassChip(
                                label = "Ошибки",
                                selected = errorsOnly,
                                horizontalPadding = if (compactBar) 10.dp else 14.dp,
                                fontSize = if (compactBar) 12.sp else 13.sp,
                                onClick = { errorsOnly = !errorsOnly }
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(if (compactBar) 6.dp else 8.dp)) {
                            val btnSize = if (compactBar) 34.dp else 38.dp
                            GlassIconButton(Icons.Default.DeleteSweep, "Очистить", onClearLogs, size = btnSize, tint = Glass.Secondary)
                            GlassIconButton(Icons.Default.ContentCopy, "Скопировать отчёт", onCopyReport, size = btnSize, tint = Glass.Cyan)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Glass.Separator)
                    )
                    Spacer(Modifier.height(10.dp))

                    if (visibleLogs.isEmpty()) {
                        if (!errorsOnly && !isRunning) {
                            SystemReadinessChecklist(
                                activeStrategyTitle = activeStrategyTitle.ifBlank { "Core v2 Базовая" },
                                dnsLabel = dnsLabel.ifBlank { "Google DNS" },
                                mtuLabel = mtuLabel.ifBlank { "1400 B" },
                                proxyPort = proxyPort,
                                isTelegramOnly = isTelegramOnly,
                                compact = compactBar
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.Terminal, null, tint = Glass.Cyan, modifier = Modifier.size(34.dp))
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = if (errorsOnly) "Ошибок не обнаружено" else "Ожидание сетевых событий…",
                                        color = Glass.Secondary,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(if (rawMode) 4.dp else 8.dp)
                        ) {
                            itemsIndexed(visibleLogs, contentType = { _, _ -> if (rawMode) "raw" else "human" }) { _, line ->
                                if (rawMode) {
                                    val color = when {
                                        line.isErrLine() -> Glass.Red
                                        line.isOkLine() -> Glass.Green
                                        line.contains("Watchdog", true) -> Glass.Purple
                                        line.contains("[TG-PROXY]", true) || line.contains("[TG-WS]", true) -> Glass.Telegram
                                        line.contains("BENCHMARK", true) -> Glass.Yellow
                                        else -> Glass.Secondary
                                    }
                                    Text(
                                        text = line,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = color,
                                        lineHeight = 16.sp
                                    )
                                } else {
                                    val ev = remember(line) { parseHumanEvent(line) }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(EventRowShape)
                                            .background(Glass.SurfaceRecessed)
                                            .border(1.dp, Color.White.copy(alpha = 0.06f), EventRowShape)
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(ev.accent)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    text = ev.title,
                                                    color = Glass.Label,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (ev.detail != ev.title) {
                                                    Text(
                                                        text = ev.detail,
                                                        color = Glass.Secondary,
                                                        fontSize = 11.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                        if (ev.time.isNotBlank()) {
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = ev.time,
                                                color = Glass.Tertiary,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val EventRowShape = RoundedCornerShape(14.dp)
private val ReadinessRowShape = RoundedCornerShape(13.dp)
private val SparkGuideDash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)

@Composable
private fun SystemReadinessChecklist(
    activeStrategyTitle: String,
    dnsLabel: String,
    mtuLabel: String,
    proxyPort: Int,
    isTelegramOnly: Boolean,
    compact: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = if (compact) 2.dp else 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 8.dp)
    ) {
        Text(
            text = "ГОТОВНОСТЬ УЗЛОВ CORE V2",
            color = Glass.Tertiary,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.85.sp,
            style = Glass.CompactTextStyle
        )
        ReadinessRow(
            icon = Icons.Default.Memory,
            iconTint = Glass.Green,
            label = if (compact) "Движок" else "Движок обхода",
            status = "GoGoDPI Core v2 · готов",
            statusColor = Glass.Green,
            compact = compact
        )
        ReadinessRow(
            icon = Icons.Default.Shield,
            iconTint = if (isTelegramOnly) Glass.Telegram else Glass.Cyan,
            label = when {
                isTelegramOnly -> if (compact) "Режим" else "Активный режим"
                compact -> "Стратегия"
                else -> "Активная стратегия"
            },
            status = if (isTelegramOnly) "Только Telegram (без VPN)" else activeStrategyTitle,
            statusColor = if (isTelegramOnly) Glass.Telegram else Glass.Cyan,
            compact = compact
        )
        ReadinessRow(
            icon = Icons.Default.Dns,
            iconTint = Glass.Blue,
            label = if (compact) "DNS и MTU" else "Резолвер DNS и MTU",
            status = "$dnsLabel · $mtuLabel",
            statusColor = Glass.Label,
            compact = compact
        )
        ReadinessRow(
            icon = Icons.AutoMirrored.Filled.Send,
            iconTint = Glass.Telegram,
            label = if (compact) "Прокси Telegram" else "Локальный прокси Telegram",
            status = "MTProto :$proxyPort · готов",
            statusColor = Glass.Telegram,
            compact = compact
        )
    }
}

@Composable
private fun ReadinessRow(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    status: String,
    statusColor: Color,
    compact: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ReadinessRowShape)
            .background(Glass.SurfaceRecessed)
            .border(1.dp, Color.White.copy(alpha = 0.06f), ReadinessRowShape)
            .padding(horizontal = if (compact) 11.dp else 14.dp, vertical = if (compact) 9.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                color = Glass.Secondary,
                fontSize = if (compact) 12.sp else 13.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = Glass.CompactTextStyle
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = status,
            color = statusColor,
            fontSize = if (compact) 11.5.sp else 12.5.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            style = Glass.CompactTextStyle,
            modifier = Modifier.weight(0.95f, fill = false)
        )
    }
}

@Composable
private fun TelemetryStatTile(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    tint: Color = Color.Unspecified,
    samples: List<Float> = emptyList(),
    isLive: Boolean = false,
    sparkHeight: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        shape = Glass.RowShape,
        tint = tint,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = Glass.Secondary,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = Glass.CompactTextStyle,
                modifier = Modifier.weight(1f)
            )
            if (isLive) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.85f))
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            color = if (isLive) accent else Glass.Label,
            fontSize = 20.sp,
            lineHeight = 23.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            style = Glass.CompactTextStyle
        )
        Spacer(Modifier.height(4.dp))
        TelemetrySparkline(
            samples = samples,
            accent = accent,
            isLive = isLive,
            modifier = Modifier
                .fillMaxWidth()
                .height(sparkHeight)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = sub,
            color = Glass.Tertiary,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = Glass.CompactTextStyle
        )
    }
}

/**
 * Zero-allocation GPU Canvas smooth sparkline area chart for live Core v2 telemetry tiles.
 * Reuses preallocated [Path] instances and cached vertical gradient fills.
 */
@Composable
private fun TelemetrySparkline(
    samples: List<Float>,
    accent: Color,
    isLive: Boolean,
    modifier: Modifier = Modifier
) {
    val linePath = remember { Path() }
    val fillPath = remember { Path() }

    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val padY = 3.dp.toPx()
            val usableH = (h - padY * 2f).coerceAtLeast(2f)
            val strokeW = 1.9.dp.toPx()
            val dotR = 2.6.dp.toPx()
            val haloR = 5.4.dp.toPx()
            val lineStroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val areaBrush = Brush.verticalGradient(
                colors = listOf(
                    accent.copy(alpha = 0.34f),
                    accent.copy(alpha = 0.06f),
                    Color.Transparent
                ),
                startY = 0f,
                endY = h
            )
            val guideColor = Color.White.copy(alpha = 0.08f)
            val idleLineColor = Glass.Tertiary.copy(alpha = 0.28f)
            val activeLineColor = accent.copy(alpha = 0.94f)
            val haloColor = accent.copy(alpha = 0.34f)
            val dotCoreColor = Color.White

            onDrawBehind {
                if (w <= 2f || h <= 2f) return@onDrawBehind
                val baseY = h - padY
                // Subtle mid-height reference guide
                drawLine(
                    color = guideColor,
                    start = Offset(0f, h * 0.5f),
                    end = Offset(w, h * 0.5f),
                    strokeWidth = 0.8.dp.toPx(),
                    pathEffect = SparkGuideDash
                )

                if (!isLive) {
                    drawLine(
                        color = idleLineColor,
                        start = Offset(0f, baseY - 1f),
                        end = Offset(w, baseY - 1f),
                        strokeWidth = 1.3.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    return@onDrawBehind
                }

                // Build normalized points (pad to at least 6 points so first seconds look smooth)
                val count = samples.size.coerceAtLeast(6)
                var maxVal = 0f
                for (v in samples) {
                    if (v > maxVal) maxVal = v
                }
                val normMax = maxVal.coerceAtLeast(1f)
                val padLeft = (count - samples.size).coerceAtLeast(0)
                val endX = (w - dotR - 1f).coerceAtLeast(2f)
                val stepX = endX / (count - 1).coerceAtLeast(1)

                fun pointX(i: Int): Float = i * stepX
                fun pointY(i: Int): Float {
                    val sampleIdx = i - padLeft
                    val v = if (sampleIdx >= 0 && sampleIdx < samples.size) samples[sampleIdx] else 0f
                    val frac = if (maxVal <= 0.001f) 0.14f else (0.14f + 0.84f * (v / normMax))
                    return (baseY - frac * usableH).coerceIn(padY, baseY)
                }

                linePath.reset()
                fillPath.reset()

                val x0 = pointX(0)
                val y0 = pointY(0)
                linePath.moveTo(x0, y0)
                fillPath.moveTo(x0, h)
                fillPath.lineTo(x0, y0)

                var prevX = x0
                var prevY = y0
                for (i in 1 until count) {
                    val cx = pointX(i)
                    val cy = pointY(i)
                    val midX = (prevX + cx) * 0.5f
                    linePath.cubicTo(midX, prevY, midX, cy, cx, cy)
                    fillPath.cubicTo(midX, prevY, midX, cy, cx, cy)
                    prevX = cx
                    prevY = cy
                }
                fillPath.lineTo(prevX, h)
                fillPath.close()

                drawPath(path = fillPath, brush = areaBrush)
                drawPath(path = linePath, color = activeLineColor, style = lineStroke)

                // Live glowing endpoint indicator
                val tip = Offset(prevX, prevY)
                drawCircle(color = haloColor, radius = haloR, center = tip)
                drawCircle(color = activeLineColor, radius = dotR, center = tip)
                drawCircle(color = dotCoreColor, radius = dotR * 0.45f, center = tip)
            }
        }
    )
}
