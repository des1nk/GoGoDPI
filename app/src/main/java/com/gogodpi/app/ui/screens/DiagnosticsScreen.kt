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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gogodpi.app.ui.AppLayoutProfile
import com.gogodpi.app.ui.CoreV2StatsSnapshot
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

private fun parseHumanEvent(raw: String): HumanEvent {
    val timeMatch = Regex("^\\[(\\d{2}:\\d{2}:\\d{2})]\\s*").find(raw)
    val time = timeMatch?.groupValues?.getOrNull(1).orEmpty()
    val body = if (timeMatch != null) raw.removeRange(timeMatch.range).trim() else raw.trim()

    return when {
        body.contains("Dead-IP bypass", true) -> {
            val sni = Regex("sni=(\\S+)").find(body)?.groupValues?.getOrNull(1) ?: "CDN"
            val dead = Regex("dead=(\\S+)").find(body)?.groupValues?.getOrNull(1) ?: ""
            val healthy = Regex("healthy=(\\S+)").find(body)?.groupValues?.getOrNull(1) ?: ""
            HumanEvent(time, "Мгновенный обход мёртвого IP ($sni)", "$dead → $healthy", Glass.Green)
        }
        body.contains("IP-failover recovered", true) -> {
            val sni = Regex("sni=(\\S+)").find(body)?.groupValues?.getOrNull(1) ?: "домен"
            val dead = Regex("dead=(\\S+)").find(body)?.groupValues?.getOrNull(1) ?: ""
            val healthy = Regex("healthy=(\\S+)").find(body)?.groupValues?.getOrNull(1) ?: ""
            HumanEvent(time, "Автопереключение IP для $sni", "$dead → $healthy", Glass.Green)
        }
        body.contains("Anti-stall recovered", true) -> {
            val host = Regex("host=(\\S+)").find(body)?.groupValues?.getOrNull(1) ?: "хост"
            HumanEvent(time, "Восстановлено соединение ($host)", "Подобрана запасная стратегия без разрыва", Glass.Cyan)
        }
        body.contains("Очистка памяти фона", true) -> {
            HumanEvent(time, "Умная очистка памяти фона", "Освобождены буферы UI, VPN продолжает работу", Glass.Cyan)
        }
        body.contains("[BENCHMARK]", true) -> {
            val clean = body.removePrefix("[BENCHMARK]").trim()
            HumanEvent(time, "Проверка стратегий", clean, Glass.Yellow)
        }
        body.contains("Watchdog", true) -> {
            HumanEvent(time, "Watchdog контроль", body.replace(Regex("^\\[[^]]+]\\s*"), ""), Glass.Purple)
        }
        body.isErrLine() -> {
            HumanEvent(time, "Сетевое предупреждение", body.replace(Regex("^\\[[^]]+]\\s*"), ""), Glass.Red)
        }
        body.contains("[CoreV2] TLS", true) -> {
            val sni = Regex("sni=(\\S+)").find(body)?.groupValues?.getOrNull(1)?.ifBlank { null }
                ?: Regex("host=(\\S+)").find(body)?.groupValues?.getOrNull(1) ?: "TLS"
            val prof = Regex("profile=(\\S+)").find(body)?.groupValues?.getOrNull(1) ?: "general"
            HumanEvent(time, "TLS обход · $sni", "Профиль: $prof", Glass.Cyan)
        }
        else -> {
            val clean = body.replace(Regex("^\\[[^]]+]\\s*"), "").trim()
            HumanEvent(time, clean.take(54), clean, if (body.isOkLine()) Glass.Green else Glass.Secondary)
        }
    }
}

@Composable
fun DiagnosticsTab(
    logs: List<String>,
    telemetry: CoreV2StatsSnapshot,
    isRunning: Boolean,
    uiProfile: AppLayoutProfile,
    contentPadding: PaddingValues,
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
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1180.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ── 1. Live Core v2 Telemetry Tiles ─────────────────────────────
            if (uiProfile.isExpanded) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TelemetryStatTile(
                        label = "TLS-обходов",
                        value = if (isRunning) "${telemetry.tlsDesynced}" else "—",
                        sub = if (isRunning) "Всего сокетов: ${telemetry.totalConnections}" else "Туннель выкл",
                        accent = Glass.Label,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryStatTile(
                        label = "Спасено IP-Failover",
                        value = if (isRunning) "${telemetry.ipFailoverRecovered}" else "—",
                        sub = "Превью и YouTube",
                        accent = Glass.Green,
                        tint = Glass.Green.copy(alpha = 0.09f),
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryStatTile(
                        label = "Обход мёртвых IP",
                        value = if (isRunning) "${telemetry.deadIpBypassed}" else "—",
                        sub = "Заблокировано IP: ${telemetry.deadIpsCount}",
                        accent = Glass.Cyan,
                        tint = Glass.Cyan.copy(alpha = 0.09f),
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryStatTile(
                        label = "QUIC / Окно YT-WS",
                        value = if (isRunning) "${telemetry.quicDropped} / ${telemetry.windowUnclamps}" else "—",
                        sub = "Core v2 активен",
                        accent = Glass.Orange,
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
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryStatTile(
                        label = "Обход IP",
                        value = if (isRunning) "${telemetry.deadIpBypassed}" else "—",
                        sub = "Мёртвых: ${telemetry.deadIpsCount}",
                        accent = Glass.Cyan,
                        tint = Glass.Cyan.copy(alpha = 0.09f),
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryStatTile(
                        label = "TLS",
                        value = if (isRunning) "${telemetry.tlsDesynced}" else "—",
                        sub = "Сокетов",
                        accent = Glass.Label,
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val modeMod = Modifier
                                .then(if (entryFocusRequester != null) Modifier.focusRequester(entryFocusRequester) else Modifier)
                                .then(if (railFocusRequester != null) Modifier.focusProperties { left = railFocusRequester } else Modifier)
                            GlassChip(
                                label = "События",
                                selected = !rawMode && !errorsOnly,
                                onClick = {
                                    rawMode = false
                                    errorsOnly = false
                                },
                                modifier = modeMod
                            )
                            GlassChip(
                                label = "Сырой лог",
                                selected = rawMode && !errorsOnly,
                                onClick = {
                                    rawMode = true
                                    errorsOnly = false
                                }
                            )
                            GlassChip(
                                label = "Ошибки",
                                selected = errorsOnly,
                                onClick = { errorsOnly = !errorsOnly }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassIconButton(Icons.Default.DeleteSweep, "Очистить", onClearLogs, size = 38.dp, tint = Glass.Secondary)
                            GlassIconButton(Icons.Default.ContentCopy, "Скопировать отчёт", onCopyReport, size = 38.dp, tint = Glass.Cyan)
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
                                    text = if (errorsOnly) "Ошибок не обнаружено" else "Событий пока нет. Включите защиту на вкладке «Защита».",
                                    color = Glass.Secondary,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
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
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Glass.SurfaceRecessed)
                                            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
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

@Composable
private fun TelemetryStatTile(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    tint: Color = Color.Unspecified,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        shape = Glass.RowShape,
        tint = tint,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(label, color = Glass.Secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(value, color = accent, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(sub, color = Glass.Tertiary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
