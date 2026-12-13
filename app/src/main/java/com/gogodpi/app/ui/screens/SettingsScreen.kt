package com.gogodpi.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gogodpi.app.R
import com.gogodpi.app.model.AppSettingsManager
import com.gogodpi.app.model.AppThemeMode
import com.gogodpi.app.model.OperationMode
import com.gogodpi.app.service.GoGoVpnService
import com.gogodpi.app.ui.AppLayoutProfile
import com.gogodpi.app.ui.Glass
import com.gogodpi.app.ui.GlassButton
import com.gogodpi.app.ui.GlassButtonStyle
import com.gogodpi.app.ui.GlassCard
import com.gogodpi.app.ui.GlassChip
import com.gogodpi.app.ui.GlassDivider
import com.gogodpi.app.ui.GlassGroup
import com.gogodpi.app.ui.GlassListRow
import com.gogodpi.app.ui.GlassSwitch
import com.gogodpi.app.ui.rememberCoreV2Telemetry
import com.gogodpi.app.ui.rememberCoreV2TelemetryHistory

private data class SettingsCategoryMeta(
    val id: Int,
    val title: String,
    val shortTitle: String,
    val subtitle: String
)

private val SettingsCategories = listOf(
    SettingsCategoryMeta(0, "Общие", "Общие", "Режим, автостарт, фон"),
    SettingsCategoryMeta(1, "Сеть и защита", "Сеть", "DNS, MTU, LAN, туннель"),
    SettingsCategoryMeta(2, "Монитор", "Монитор", "Телеметрия и логи Core v2"),
    SettingsCategoryMeta(3, "О приложении", "Инфо", "Темы, версия, обновления")
)

@Composable
fun SettingsTab(
    settings: AppSettingsManager,
    settingsVersion: Int,
    operationMode: OperationMode,
    appThemeMode: AppThemeMode,
    isRunning: Boolean,
    isTelegramOnly: Boolean,
    hasLogErrors: Boolean,
    uiProfile: AppLayoutProfile,
    appVersion: String,
    contentPadding: PaddingValues,
    entryFocusRequester: FocusRequester? = null,
    railFocusRequester: FocusRequester? = null,
    onChangeOperationMode: (OperationMode) -> Unit,
    onOpenTheme: () -> Unit,
    onBypassLanChanged: (Boolean) -> Unit,
    onYoutubeWsChanged: (Boolean) -> Unit,
    onOpenDns: () -> Unit,
    onOpenSplitTunnel: () -> Unit,
    onOpenWatchdog: () -> Unit,
    onOpenMtu: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenTelegramProxy: () -> Unit,
    onCopyReport: () -> Unit,
    onClearLogs: () -> Unit,
    onAddQuickSettingsTile: (() -> Unit)? = null,
    onCheckUpdates: () -> Unit
) {
    var selectedCategory by rememberSaveable { mutableIntStateOf(0) } // Default to Общие
    val visibleCategories = remember(uiProfile.isExpanded) {
        if (uiProfile.isExpanded) SettingsCategories.filter { it.id != 2 } else SettingsCategories
    }
    val activeCat = visibleCategories.find { it.id == selectedCategory } ?: visibleCategories.first()
    val activeCategoryId = activeCat.id
    val rightPaneFocus = remember { FocusRequester() }

    var autoOpen by remember(settingsVersion) { mutableStateOf(settings.autoConnectOnOpen) }
    var autoBoot by remember(settingsVersion) { mutableStateOf(settings.autoConnectOnBoot) }
    var bypassLan by remember(settingsVersion) { mutableStateOf(settings.bypassLan) }
    var youtubeWs by remember(settingsVersion) { mutableStateOf(settings.youtubeWsEnabled) }

    val dnsTitle = remember(settingsVersion) { settings.dnsMode.shortTitle }
    val tunnelVal = remember(settingsVersion) {
        when (settings.splitTunnelingMode) {
            "ALL" -> "Все"
            "INCLUDE_ONLY" -> "Только ${settings.getSplitTunnelingApps().size}"
            else -> "Искл. ${settings.getSplitTunnelingApps().size}"
        }
    }
    val tgSubtitle = remember(settingsVersion) {
        "MTProto :${settings.proxyPort} · HTTP :${settings.httpProxyPort} · SOCKS5 :${settings.socksProxyPort}"
    }
    val watchdogVal = remember(settingsVersion) {
        if (settings.watchdogEnabled) "${settings.watchdogIntervalSec} с" else "Выключен"
    }
    val mtuVal = remember(settingsVersion) { "${settings.vpnMtu} B" }
    val batteryIgnored = remember(settingsVersion) { settings.isBatteryOptimizationIgnored() }

    val tgOnlyMode = operationMode == OperationMode.TELEGRAM_ONLY

    @Composable
    fun CategoryContent(catIdx: Int, firstItemFocus: FocusRequester?) {
        val firstMod = if (firstItemFocus != null) Modifier.focusRequester(firstItemFocus) else Modifier
        when (catIdx) {
            0 -> {
                GlassGroup {
                    GlassListRow(
                        title = "Только Telegram (без VPN)",
                        subtitle = "Локальный MTProto-прокси без системного VPN",
                        modifier = firstMod,
                        icon = Icons.AutoMirrored.Filled.Send,
                        iconColor = Glass.Telegram,
                        onClick = {
                            onChangeOperationMode(if (tgOnlyMode) OperationMode.FULL_VPN else OperationMode.TELEGRAM_ONLY)
                        },
                        trailing = {
                            GlassSwitch(tgOnlyMode) { enabled ->
                                onChangeOperationMode(if (enabled) OperationMode.TELEGRAM_ONLY else OperationMode.FULL_VPN)
                            }
                        }
                    )
                    GlassDivider()
                    GlassListRow(
                        title = "Подключаться при открытии",
                        subtitle = "Автозапуск защиты при входе в GoGoDPI",
                        icon = Icons.Default.PowerSettingsNew,
                        iconColor = Glass.Green,
                        onClick = {
                            autoOpen = !autoOpen
                            settings.autoConnectOnOpen = autoOpen
                        },
                        trailing = {
                            GlassSwitch(autoOpen) {
                                autoOpen = it
                                settings.autoConnectOnOpen = it
                            }
                        }
                    )
                    GlassDivider()
                    GlassListRow(
                        title = "Автозапуск при загрузке",
                        subtitle = "Старт защиты после включения устройства",
                        icon = Icons.Default.Bolt,
                        iconColor = Glass.Orange,
                        onClick = {
                            autoBoot = !autoBoot
                            settings.autoConnectOnBoot = autoBoot
                        },
                        trailing = {
                            GlassSwitch(autoBoot) {
                                autoBoot = it
                                settings.autoConnectOnBoot = it
                            }
                        }
                    )
                    GlassDivider()
                    GlassListRow(
                        title = "Работа в фоне",
                        subtitle = if (batteryIgnored) "Разрешено без ограничений" else "Защита от остановки системой",
                        icon = Icons.Default.BatteryChargingFull,
                        iconColor = if (batteryIgnored) Glass.Green else Glass.Yellow,
                        value = if (batteryIgnored) "Защищено" else "Настроить",
                        valueColor = if (batteryIgnored) Glass.Green else Glass.Yellow,
                        onClick = onOpenBattery
                    )
                    if (!uiProfile.isTv && onAddQuickSettingsTile != null) {
                        GlassDivider()
                        GlassListRow(
                            title = "Плитка в шторке Android",
                            subtitle = "Быстрый запуск из шторки уведомлений",
                            icon = Icons.Default.Widgets,
                            iconColor = Glass.Cyan,
                            value = "Добавить",
                            valueColor = Glass.Cyan,
                            onClick = onAddQuickSettingsTile
                        )
                    }
                }
            }
            1 -> {
                GlassGroup {
                    GlassListRow(
                        title = "DNS Сервер",
                        subtitle = "Защита от подмены ответов провайдером",
                        modifier = firstMod,
                        icon = Icons.Default.Dns,
                        iconColor = Glass.Blue,
                        value = dnsTitle,
                        onClick = onOpenDns
                    )
                    GlassDivider()
                    GlassListRow(
                        title = "MTU / MSS",
                        subtitle = "Размер пакета против фрагментации",
                        icon = Icons.Default.Speed,
                        iconColor = Glass.Teal,
                        value = mtuVal,
                        onClick = onOpenMtu
                    )
                    GlassDivider()
                    GlassListRow(
                        title = "Локальная сеть напрямую",
                        subtitle = "ПК, ТВ-пульт, ADB и роутер без VPN",
                        icon = Icons.Default.Lan,
                        iconColor = Glass.Cyan,
                        onClick = {
                            bypassLan = !bypassLan
                            settings.bypassLan = bypassLan
                            onBypassLanChanged(bypassLan)
                        },
                        trailing = {
                            GlassSwitch(bypassLan) {
                                bypassLan = it
                                settings.bypassLan = it
                                onBypassLanChanged(it)
                            }
                        }
                    )
                    GlassDivider()
                    GlassListRow(
                        title = "YouTube WS (Window Clamp)",
                        subtitle = "Сжатие TCP-окна на старте и разгон 4K",
                        icon = Icons.Default.Tune,
                        iconColor = Glass.Red,
                        onClick = {
                            youtubeWs = !youtubeWs
                            settings.youtubeWsEnabled = youtubeWs
                            onYoutubeWsChanged(youtubeWs)
                        },
                        trailing = {
                            GlassSwitch(youtubeWs) {
                                youtubeWs = it
                                settings.youtubeWsEnabled = it
                                onYoutubeWsChanged(it)
                            }
                        }
                    )
                    GlassDivider()
                    GlassListRow(
                        title = "Туннель приложений",
                        subtitle = "Выбор приложений для обхода DPI",
                        icon = Icons.Default.Router,
                        iconColor = Glass.Orange,
                        value = tunnelVal,
                        onClick = onOpenSplitTunnel
                    )
                    GlassDivider()
                    GlassListRow(
                        title = "Watchdog контроль связи",
                        subtitle = "Автосмена стратегии при 3 сбоях",
                        icon = Icons.Default.Shield,
                        iconColor = Glass.Purple,
                        value = watchdogVal,
                        onClick = onOpenWatchdog
                    )
                }
            }
            2 -> {
                // Monitor is rendered directly inside the bounded container so LazyColumn fills available space
            }
            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = Glass.RowShape,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_gogodpi_logo),
                                contentDescription = "GoGoDPI",
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "GoGoDPI $appVersion",
                                    color = Glass.Label,
                                    fontSize = 15.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = Glass.CompactTextStyle
                                )
                                Text(
                                    text = "Ядро GoGoDPI Core v2 + TG-WS · локальная работа без внешних серверов",
                                    color = Glass.Secondary,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    style = Glass.CompactTextStyle
                                )
                            }
                        }
                    }

                    GlassGroup {
                        GlassListRow(
                            title = "Темы",
                            subtitle = appThemeMode.subtitle,
                            modifier = firstMod,
                            icon = Icons.Default.Palette,
                            iconColor = when (appThemeMode) {
                                AppThemeMode.STANDARD -> Glass.Indigo
                                AppThemeMode.OLED -> Glass.Cyan
                                AppThemeMode.NEW_YEAR -> Glass.Red
                            },
                            value = appThemeMode.shortTitle,
                            valueColor = when (appThemeMode) {
                                AppThemeMode.STANDARD -> Glass.Secondary
                                AppThemeMode.OLED -> Glass.Cyan
                                AppThemeMode.NEW_YEAR -> Glass.Orange
                            },
                            onClick = onOpenTheme
                        )
                        GlassDivider()
                        GlassListRow(
                            title = "Проверить обновления",
                            subtitle = "Сверка с последним релизом на GitHub",
                            icon = Icons.Default.SystemUpdate,
                            iconColor = Glass.Green,
                            value = appVersion,
                            onClick = onCheckUpdates
                        )
                        GlassDivider()
                        GlassListRow(
                            title = "Прокси для Telegram",
                            subtitle = tgSubtitle,
                            icon = Icons.AutoMirrored.Filled.Send,
                            iconColor = Glass.Telegram,
                            onClick = onOpenTelegramProxy
                        )
                        GlassDivider()
                        GlassListRow(
                            title = "Скопировать отчёт",
                            subtitle = "Сетевые события и конфигурация",
                            icon = Icons.Default.ContentCopy,
                            iconColor = Glass.Blue,
                            showChevron = false,
                            onClick = onCopyReport
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun MonitorCategoryContent(firstItemFocus: FocusRequester?) {
        val logs by GoGoVpnService.logFlow.collectAsState()
        val diagTelemetry by rememberCoreV2Telemetry(isRunning = isRunning)
        val diagHistory by rememberCoreV2TelemetryHistory(isRunning = isRunning)
        val stratTitle = remember(settingsVersion) {
            settings.resolveStrategy(settings.selectedStrategyName, settings.customArgs).first
        }
        DiagnosticsTab(
            logs = logs,
            telemetry = diagTelemetry,
            history = diagHistory,
            isRunning = isRunning,
            isTelegramOnly = isTelegramOnly,
            activeStrategyTitle = stratTitle,
            dnsLabel = dnsTitle,
            mtuLabel = mtuVal,
            proxyPort = settings.proxyPort,
            uiProfile = uiProfile,
            contentPadding = PaddingValues(0.dp),
            embedded = true,
            entryFocusRequester = firstItemFocus,
            railFocusRequester = null,
            onCopyReport = onCopyReport,
            onClearLogs = onClearLogs
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
        contentAlignment = Alignment.TopCenter
    ) {
        if (uiProfile.isExpanded) {
            // ── 2-Column Zero-Scroll TV Settings Layout ─────────────────────
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1180.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Left Categories (3 on TV/Tablet; Monitor is a dedicated top-level tab)
                Column(
                    modifier = Modifier
                        .weight(0.34f)
                        .fillMaxHeight()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    visibleCategories.forEachIndexed { idx, cat ->
                        val isSel = activeCategoryId == cat.id
                        val catMod = Modifier
                            .fillMaxWidth()
                            .then(if (idx == 0 && entryFocusRequester != null) Modifier.focusRequester(entryFocusRequester) else Modifier)
                            .then(if (railFocusRequester != null) Modifier.focusProperties { left = railFocusRequester } else Modifier)
                            .focusProperties { right = rightPaneFocus }
                            .onFocusChanged { st ->
                                if (st.isFocused) selectedCategory = cat.id
                            }
                        GlassCard(
                            modifier = catMod,
                            onClick = { selectedCategory = cat.id },
                            shape = Glass.RowShape,
                            tint = if (isSel) Color.White.copy(alpha = 0.11f) else Color.Unspecified,
                            focusColor = Color.White,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = cat.title,
                                    color = if (isSel) Glass.Label else Glass.Secondary,
                                    fontSize = 15.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = Glass.CompactTextStyle,
                                    modifier = Modifier.weight(1f)
                                )
                                if (cat.id == 2 && hasLogErrors && !isSel) {
                                    Box(
                                        Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Glass.Red)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = cat.subtitle,
                                color = Glass.Tertiary,
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = Glass.CompactTextStyle
                            )
                        }
                    }
                }

                // Right Category Pane
                GlassCard(
                    modifier = Modifier
                        .weight(0.66f)
                        .fillMaxHeight(),
                    shape = Glass.CardShape,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = activeCat.title,
                                color = Glass.Label,
                                fontSize = 19.sp,
                                lineHeight = 23.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = Glass.CompactTextStyle
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                if (activeCategoryId == 2) {
                                    MonitorCategoryContent(rightPaneFocus)
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(horizontal = 4.dp, vertical = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        CategoryContent(activeCategoryId, rightPaneFocus)
                                    }
                                }
                            }
                        }
                        Column {
                            Spacer(Modifier.height(8.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(Glass.Separator)
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Изменения применяются автоматически",
                                    color = Glass.Tertiary,
                                    fontSize = 11.sp
                                )
                                Text(
                                    "GoGoDPI $appVersion",
                                    color = Glass.Tertiary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // ── Compact Smartphone Settings (4 Category Chips + Bounded Pane) ─
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    visibleCategories.forEach { cat ->
                        GlassChip(
                            label = cat.shortTitle,
                            selected = activeCategoryId == cat.id,
                            onClick = { selectedCategory = cat.id },
                            modifier = Modifier.weight(1f),
                            fillWidth = true
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (activeCategoryId == 2) {
                        MonitorCategoryContent(null)
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CategoryContent(activeCategoryId, null)
                        }
                    }
                }
            }
        }
    }
}
