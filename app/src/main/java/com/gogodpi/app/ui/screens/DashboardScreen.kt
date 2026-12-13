package com.gogodpi.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gogodpi.app.model.AppSettingsManager
import com.gogodpi.app.model.AppThemeMode
import com.gogodpi.app.model.OperationMode
import com.gogodpi.app.ui.AppLayoutProfile
import com.gogodpi.app.ui.ChihuahuaMascot
import com.gogodpi.app.ui.Glass
import com.gogodpi.app.ui.GlassBadge
import com.gogodpi.app.ui.GlassButton
import com.gogodpi.app.ui.GlassButtonStyle
import com.gogodpi.app.ui.GlassCard
import com.gogodpi.app.ui.GlassIconBadge
import com.gogodpi.app.ui.GlassProgressBar
import com.gogodpi.app.ui.GlassSegmentedControl
import com.gogodpi.app.ui.LivePulseDot
import com.gogodpi.app.ui.LocalAppTheme
import com.gogodpi.app.ui.LocalUiForeground
import com.gogodpi.app.ui.SonarPulseRings
import com.gogodpi.app.ui.drawInsetOutlineStroke
import com.gogodpi.app.ui.rememberCoreV2Telemetry
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardTab(
    settings: AppSettingsManager,
    settingsVersion: Int,
    operationMode: OperationMode,
    proxyPort: Int,
    uiProfile: AppLayoutProfile,
    isRunning: Boolean,
    isConnecting: Boolean = false,
    connectedSinceMs: Long?,
    activeTitle: String,
    backupTitle: String,
    isTesting: Boolean,
    isSmartOptimizing: Boolean,
    testProgress: Float,
    currentStratName: String,
    lastOptSummary: String?,
    heroFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester? = null,
    contentPadding: PaddingValues,
    onChangeOperationMode: (OperationMode) -> Unit,
    onTogglePower: () -> Unit,
    onSmartTune: () -> Unit,
    onOpenTelegramProxy: () -> Unit,
    onQuickConnectTelegram: () -> Unit,
    onCopyTelegramLink: () -> Unit,
    onOpenStrategies: () -> Unit,
    onSwitchBackup: () -> Unit,
    onOpenDns: () -> Unit,
    onOpenMtu: () -> Unit,
    onOpenWatchdog: () -> Unit,
    onOpenSplitTunnel: () -> Unit
) {
    val dnsLabel = remember(settingsVersion) { settings.dnsMode.shortTitle }
    val mtuLabel = remember(settingsVersion) { "${settings.vpnMtu} B" }
    val lanBypass = remember(settingsVersion) { settings.bypassLan }
    val ytWsEnabled = remember(settingsVersion) { settings.youtubeWsEnabled }
    val watchdogLabel = remember(settingsVersion) {
        if (settings.watchdogEnabled) "${settings.watchdogIntervalSec}с" else "выкл"
    }
    val tunnelShort = remember(settingsVersion) {
        when (settings.splitTunnelingMode) {
            "ALL" -> "Все"
            "INCLUDE_ONLY" -> "Только ${settings.getSplitTunnelingApps().size}"
            else -> "Искл. ${settings.getSplitTunnelingApps().size}"
        }
    }
    val httpProxyPort = remember(settingsVersion) { settings.httpProxyPort }
    val socksProxyPort = remember(settingsVersion) { settings.socksProxyPort }
    val isTelegramOnly = operationMode == OperationMode.TELEGRAM_ONLY
    val modeOptions = remember { listOf(OperationMode.FULL_VPN.shortTitle, OperationMode.TELEGRAM_ONLY.shortTitle) }
    val selectedModeIdx = if (isTelegramOnly) 1 else 0
    val modeTint = if (isTelegramOnly) Glass.Telegram.copy(alpha = 0.24f) else Glass.Green.copy(alpha = 0.20f)
    val openConnectionDetails = if (isTelegramOnly) onOpenTelegramProxy else onOpenStrategies

    if (uiProfile.isExpanded) {
        // ── Deep Obsidian Android TV & Tablet Mission Control (Zero Scroll Needed) ──
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1180.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // LEFT: Hero Power Card with Mascot + 3 Service Traffic-Light Pills (v2.4.6 Classic)
                ObsidianHeroCard(
                    isRunning = isRunning,
                    isConnecting = isConnecting,
                    isTelegramOnly = isTelegramOnly,
                    proxyPort = proxyPort,
                    activeTitle = activeTitle,
                    dnsLabel = dnsLabel,
                    mtuLabel = mtuLabel,
                    connectedSinceMs = connectedSinceMs,
                    isTv = uiProfile.isTv,
                    isExpanded = true,
                    orbSize = if (uiProfile.isTv) 162.dp else 146.dp,
                    focusRequester = heroFocusRequester,
                    railFocusRequester = railFocusRequester,
                    onTogglePower = onTogglePower,
                    onOpenConnectionDetails = openConnectionDetails,
                    modifier = Modifier
                        .weight(0.98f)
                        .fillMaxHeight()
                )

                // RIGHT: Mode Switcher + 3 Balanced Zero-Void Tiers (Hero + Actions + 2x2 Quick Tiles)
                Column(
                    modifier = Modifier
                        .weight(1.02f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassSegmentedControl(
                        options = modeOptions,
                        selectedIndex = selectedModeIdx,
                        onSelect = { idx ->
                            onChangeOperationMode(if (idx == 1) OperationMode.TELEGRAM_ONLY else OperationMode.FULL_VPN)
                        },
                        selectedTint = modeTint,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isTesting && !isSmartOptimizing && !isTelegramOnly) {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = Glass.RowShape,
                            contentPadding = PaddingValues(12.dp)
                        ) {
                            GlassProgressBar(progress = testProgress, statusText = "Проверка: $currentStratName")
                        }
                    }

                    if (isTelegramOnly) {
                        TelegramOnlyConnectHeroCard(
                            isRunning = isRunning,
                            proxyPort = proxyPort,
                            onClick = onQuickConnectTelegram,
                            tvMedium = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.34f)
                        )

                        TelegramOnlyActionsCard(
                            onOpenTelegramProxy = onOpenTelegramProxy,
                            onCopyTelegramLink = onCopyTelegramLink,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.33f)
                        )

                        TvNetworkTilesGrid(
                            topLeft = TvTileSpec(Icons.Default.Shield, Glass.Telegram, "Режим сети", "Без VPN", onOpenTelegramProxy),
                            topRight = TvTileSpec(Icons.AutoMirrored.Filled.Send, Glass.Green, "MTProto порт", "127.0.0.1:$proxyPort", onOpenTelegramProxy),
                            bottomLeft = TvTileSpec(Icons.Default.Dns, Glass.Blue, "DNS Сервер", dnsLabel, onOpenDns),
                            bottomRight = TvTileSpec(Icons.Default.Router, Glass.Cyan, "HTTP / SOCKS5", ":$httpProxyPort / :$socksProxyPort", onOpenTelegramProxy),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.33f)
                        )
                    } else {
                        SmartAutotuneHeroCard(
                            isTesting = isTesting || isSmartOptimizing,
                            lastOptSummary = lastOptSummary,
                            onClick = onSmartTune,
                            tvMedium = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.34f)
                        )

                        StrategyActionsCard(
                            activeTitle = activeTitle,
                            backupTitle = backupTitle,
                            onOpenStrategies = onOpenStrategies,
                            onSwitchBackup = onSwitchBackup,
                            onOpenTelegramProxy = onOpenTelegramProxy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.33f)
                        )

                        TvNetworkTilesGrid(
                            topLeft = TvTileSpec(Icons.Default.Dns, Glass.Blue, "DNS Сервер", dnsLabel, onOpenDns),
                            topRight = TvTileSpec(Icons.Default.Speed, Glass.Teal, "MTU Пакет", mtuLabel, onOpenMtu),
                            bottomLeft = TvTileSpec(
                                icon = Icons.Default.Router,
                                accent = if (lanBypass) Glass.Green else Glass.Orange,
                                label = "Туннель",
                                value = if (lanBypass) "$tunnelShort · LAN" else tunnelShort,
                                onClick = onOpenSplitTunnel
                            ),
                            bottomRight = TvTileSpec(
                                icon = Icons.Default.Shield,
                                accent = Glass.Purple,
                                label = "Watchdog",
                                value = if (ytWsEnabled) "YT-WS · $watchdogLabel" else watchdogLabel,
                                onClick = onOpenWatchdog
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.33f)
                        )
                    }
                }
            }
        }
    } else {
        // ── Compact Zero-Scroll Portrait Smartphone Deep Obsidian Layout ────────────
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "mode_switch") {
                GlassSegmentedControl(
                    options = modeOptions,
                    selectedIndex = selectedModeIdx,
                    onSelect = { idx ->
                        onChangeOperationMode(if (idx == 1) OperationMode.TELEGRAM_ONLY else OperationMode.FULL_VPN)
                    },
                    selectedTint = modeTint,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item(key = "hero") {
                ObsidianHeroCard(
                    isRunning = isRunning,
                    isConnecting = isConnecting,
                    isTelegramOnly = isTelegramOnly,
                    proxyPort = proxyPort,
                    activeTitle = activeTitle,
                    dnsLabel = dnsLabel,
                    mtuLabel = mtuLabel,
                    connectedSinceMs = connectedSinceMs,
                    isTv = false,
                    isExpanded = false,
                    orbSize = 146.dp,
                    focusRequester = heroFocusRequester,
                    railFocusRequester = null,
                    onTogglePower = onTogglePower,
                    onOpenConnectionDetails = openConnectionDetails,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (isTesting && !isSmartOptimizing && !isTelegramOnly) {
                item(key = "progress") {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = Glass.RowShape,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        GlassProgressBar(progress = testProgress, statusText = "Проверка: $currentStratName")
                    }
                }
            }

            if (isTelegramOnly) {
                item(key = "tg_only_connect") {
                    TelegramOnlyConnectHeroCard(
                        isRunning = isRunning,
                        proxyPort = proxyPort,
                        onClick = onQuickConnectTelegram,
                        compact = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item(key = "tg_only_tools") {
                    TelegramOnlyInfoCard(
                        onOpenTelegramProxy = onOpenTelegramProxy,
                        onCopyTelegramLink = onCopyTelegramLink,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                item(key = "autotune") {
                    SmartAutotuneHeroCard(
                        isTesting = isTesting || isSmartOptimizing,
                        lastOptSummary = lastOptSummary,
                        onClick = onSmartTune,
                        compact = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item(key = "telegram_proxy") {
                    TelegramProxyHeroCard(
                        isRunning = isRunning,
                        onClick = onOpenTelegramProxy,
                        compact = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun ObsidianHeroCard(
    isRunning: Boolean,
    isConnecting: Boolean,
    isTelegramOnly: Boolean,
    proxyPort: Int,
    activeTitle: String,
    dnsLabel: String,
    mtuLabel: String,
    connectedSinceMs: Long?,
    isTv: Boolean,
    isExpanded: Boolean = isTv,
    orbSize: Dp,
    focusRequester: FocusRequester,
    railFocusRequester: FocusRequester?,
    onTogglePower: () -> Unit,
    onOpenConnectionDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Discrete target accent keeps ObsidianHeroCard from recomposing 26x during color transitions
    val targetAccent = Glass.stateColor(isRunning, isConnecting, isTelegramOnly)
    val tintColor = if (isRunning || isConnecting) targetAccent.copy(alpha = 0.06f) else Color.Unspecified
    val dotActiveColor = if (isTelegramOnly) Glass.Telegram else Glass.Green

    GlassCard(
        modifier = modifier,
        shape = Glass.CardShape,
        tint = tintColor,
        contentPadding = PaddingValues(
            horizontal = if (isExpanded) 20.dp else 16.dp,
            vertical = if (isExpanded) 18.dp else 14.dp
        )
    ) {
        Column(
            modifier = if (isExpanded) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (isExpanded) Arrangement.SpaceBetween else Arrangement.spacedBy(6.dp)
        ) {
            // Top Status Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LivePulseDot(
                        isActive = isRunning,
                        isConnecting = isConnecting,
                        size = 8.dp,
                        activeColor = dotActiveColor
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            isConnecting -> "ПОДКЛЮЧЕНИЕ"
                            isRunning && isTelegramOnly -> "TG-ПРОКСИ · БЕЗ VPN"
                            isRunning -> "ТУННЕЛЬ ЗАЩИЩЁН"
                            isTelegramOnly -> "РЕЖИМ TELEGRAM"
                            else -> "ОЖИДАНИЕ ЗАПУСКА"
                        },
                        color = if (isRunning || isConnecting) targetAccent else Glass.Secondary,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp,
                        style = Glass.CompactTextStyle
                    )
                }
                UptimeBadgeText(
                    isRunning = isRunning,
                    connectedSinceMs = connectedSinceMs
                )
            }

            // Center Interactive Power Orb
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(vertical = if (isExpanded) 6.dp else 2.dp)
            ) {
                ObsidianPowerMascotOrb(
                    isRunning = isRunning,
                    isConnecting = isConnecting,
                    isTelegramOnly = isTelegramOnly,
                    orbSize = orbSize,
                    focusRequester = focusRequester,
                    railFocusRequester = railFocusRequester,
                    onClick = onTogglePower
                )
                Spacer(Modifier.height(if (isExpanded) 10.dp else 8.dp))

                val headline = when {
                    isConnecting -> "Подключаемся…"
                    isRunning && isTelegramOnly -> "Telegram-прокси активен"
                    isRunning -> "Свободный интернет"
                    isTelegramOnly -> "Только Telegram"
                    else -> "Защита выключена"
                }
                AnimatedContent(
                    targetState = headline,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 3 })
                            .togetherWith(fadeOut(tween(140)))
                    },
                    label = "heroHeadline"
                ) { text ->
                    Text(
                        text = text,
                        color = Glass.Label,
                        fontSize = if (isExpanded) 22.sp else 20.sp,
                        lineHeight = if (isExpanded) 26.sp else 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp,
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.Both
                            )
                        )
                    )
                }
                if (isExpanded) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = when {
                            isConnecting && isTelegramOnly -> "Запускаем MTProto WebSocket-прокси без VPN…"
                            isConnecting -> "Запускаем обход DPI и локальный туннель…"
                            isRunning && isTelegramOnly -> "127.0.0.1:$proxyPort · VPN-туннель не используется"
                            isRunning -> "Автообход ТСПУ и мёртвых IP работает в фоне"
                            isTelegramOnly -> "Без VPN-туннеля — совместимо с любым другим VPN"
                            isTv -> "Нажмите OK на кнопке для мгновенного старта"
                            else -> "Нажмите на кнопку для мгновенного старта"
                        },
                        color = Glass.Secondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        textAlign = TextAlign.Center,
                        style = Glass.CompactTextStyle
                    )
                }
            }

            // Bottom Panel: 3 Horizontal Traffic-Light Pills on TV/Tablet; Compact Combined Panel on Phone
            if (isExpanded) {
                ServiceTrafficLightsRow(
                    isRunning = isRunning,
                    isConnecting = isConnecting,
                    isTelegramOnly = isTelegramOnly,
                    proxyPort = proxyPort
                )
            } else {
                ActiveConnectionAndTrafficPanel(
                    isRunning = isRunning,
                    isConnecting = isConnecting,
                    isTelegramOnly = isTelegramOnly,
                    proxyPort = proxyPort,
                    activeTitle = activeTitle,
                    dnsLabel = dnsLabel,
                    mtuLabel = mtuLabel,
                    isTv = isTv,
                    onClick = onOpenConnectionDetails
                )
            }
        }
    }
}

@Composable
private fun UptimeBadgeText(
    isRunning: Boolean,
    connectedSinceMs: Long?
) {
    val uiForeground = LocalUiForeground.current
    val uptimeSec by produceState(initialValue = 0L, isRunning, connectedSinceMs, uiForeground) {
        if (isRunning && connectedSinceMs != null) {
            value = ((System.currentTimeMillis() - connectedSinceMs) / 1000L).coerceAtLeast(0L)
            if (uiForeground) {
                while (true) {
                    delay(1000L)
                    value = ((System.currentTimeMillis() - connectedSinceMs) / 1000L).coerceAtLeast(0L)
                }
            }
        } else {
            value = 0L
        }
    }
    Text(
        text = if (isRunning && connectedSinceMs != null) formatDurationHms(uptimeSec) else "Core v2",
        color = Glass.Secondary,
        fontSize = 12.sp,
        lineHeight = 14.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        style = Glass.CompactTextStyle
    )
}

@Composable
private fun ActiveConnectionAndTrafficPanel(
    isRunning: Boolean,
    isConnecting: Boolean,
    isTelegramOnly: Boolean,
    proxyPort: Int,
    activeTitle: String,
    dnsLabel: String,
    mtuLabel: String,
    isTv: Boolean = false,
    onClick: () -> Unit
) {
    val shortDns = dnsLabel.removeSuffix(" DNS").trim()
    val panelShape = RoundedCornerShape(16.dp)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(panelShape)
            .background(Glass.SurfaceRecessed)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Color.White else Color.White.copy(alpha = 0.08f),
                shape = panelShape
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(
                horizontal = if (isTv) 16.dp else 14.dp,
                vertical = if (isTv) 12.dp else 11.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (isTelegramOnly) "АВТОНОМНЫЙ ПРОКСИ" else "АКТИВНАЯ СТРАТЕГИЯ",
                color = Glass.Tertiary,
                fontSize = 9.5.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                style = Glass.CompactTextStyle
            )
            Text(
                text = if (isTelegramOnly) "MTProto WebSocket" else activeTitle,
                color = Glass.Label,
                fontSize = if (isTv) 13.sp else 12.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = Glass.CompactTextStyle
            )
            Text(
                text = if (isTelegramOnly) "127.0.0.1:$proxyPort · Без VPN" else "$shortDns · MTU $mtuLabel",
                color = Glass.Secondary,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = Glass.CompactTextStyle
            )
        }

        val divGap = if (isTv) 14.dp else 12.dp
        Spacer(Modifier.width(divGap))
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .padding(vertical = 2.dp)
                .background(Glass.Separator)
        )
        Spacer(Modifier.width(divGap))

        ServiceTrafficLightsColumn(
            isRunning = isRunning,
            isConnecting = isConnecting,
            isTelegramOnly = isTelegramOnly,
            proxyPort = proxyPort,
            modifier = Modifier.width(if (isTv) 124.dp else 108.dp)
        )
    }
}

@Composable
private fun ServiceTrafficLightsColumn(
    isRunning: Boolean,
    isConnecting: Boolean,
    isTelegramOnly: Boolean,
    proxyPort: Int,
    modifier: Modifier = Modifier
) {
    val telemetry by rememberCoreV2Telemetry(isRunning = isRunning)
    val onlineColor = if (isTelegramOnly) Glass.Telegram else Glass.Green

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (isTelegramOnly) {
            VerticalTrafficLightRow(
                name = "MTProto",
                status = when {
                    isConnecting -> "…"
                    isRunning -> ":$proxyPort"
                    else -> "—"
                },
                isOnline = isRunning,
                onlineColor = onlineColor
            )
            VerticalTrafficLightRow(
                name = "WS-пул",
                status = when {
                    isConnecting -> "…"
                    isRunning && telemetry.tgPoolReady > 0 -> "${telemetry.tgPoolReady} гот."
                    isRunning -> "…"
                    else -> "—"
                },
                isOnline = isRunning,
                onlineColor = onlineColor
            )
            VerticalTrafficLightRow(
                name = "Сессии",
                status = when {
                    isConnecting -> "…"
                    isRunning -> "${telemetry.tgActiveConns}/${telemetry.tgTotalConns}"
                    else -> "—"
                },
                isOnline = isRunning,
                onlineColor = onlineColor
            )
        } else {
            val ipFixes = telemetry.ipFailoverRecovered + telemetry.deadIpBypassed
            VerticalTrafficLightRow(
                name = "YouTube 4K",
                status = when {
                    isConnecting -> "…"
                    isRunning && telemetry.tlsDesynced > 0 -> "${telemetry.tlsDesynced} TLS"
                    isRunning -> "OK"
                    else -> "—"
                },
                isOnline = isRunning,
                onlineColor = onlineColor
            )
            VerticalTrafficLightRow(
                name = "Превью",
                status = when {
                    isConnecting -> "…"
                    isRunning && ipFixes > 0 -> "+$ipFixes"
                    isRunning -> "OK"
                    else -> "—"
                },
                isOnline = isRunning,
                onlineColor = onlineColor
            )
            VerticalTrafficLightRow(
                name = "Discord",
                status = when {
                    isConnecting -> "…"
                    isRunning && telemetry.udpFakesSent > 0 -> "UDP"
                    isRunning -> "OK"
                    else -> "—"
                },
                isOnline = isRunning,
                onlineColor = onlineColor
            )
        }
    }
}

@Composable
private fun ServiceTrafficLightsRow(
    isRunning: Boolean,
    isConnecting: Boolean,
    isTelegramOnly: Boolean,
    proxyPort: Int
) {
    val telemetry by rememberCoreV2Telemetry(isRunning = isRunning)
    val onlineColor = if (isTelegramOnly) Glass.Telegram else Glass.Green

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isTelegramOnly) {
            ServiceTrafficPill(
                name = "MTProto",
                status = when {
                    isConnecting -> "Запуск…"
                    isRunning -> ":$proxyPort"
                    else -> "Ожидание"
                },
                isOnline = isRunning,
                onlineColor = onlineColor,
                modifier = Modifier.weight(1f)
            )
            ServiceTrafficPill(
                name = "WS-пул",
                status = when {
                    isConnecting -> "Запуск…"
                    isRunning && telemetry.tgPoolReady > 0 -> "${telemetry.tgPoolReady} гот."
                    isRunning -> "Активен"
                    else -> "Ожидание"
                },
                isOnline = isRunning,
                onlineColor = onlineColor,
                modifier = Modifier.weight(1f)
            )
            ServiceTrafficPill(
                name = "Сессии",
                status = when {
                    isConnecting -> "Запуск…"
                    isRunning -> "${telemetry.tgActiveConns}/${telemetry.tgTotalConns}"
                    else -> "Ожидание"
                },
                isOnline = isRunning,
                onlineColor = onlineColor,
                modifier = Modifier.weight(1f)
            )
        } else {
            val ipFixes = telemetry.ipFailoverRecovered + telemetry.deadIpBypassed
            ServiceTrafficPill(
                name = "YouTube 4K",
                status = when {
                    isConnecting -> "Запуск…"
                    isRunning && telemetry.tlsDesynced > 0 -> "${telemetry.tlsDesynced} TLS"
                    isRunning -> "Активен"
                    else -> "Ожидание"
                },
                isOnline = isRunning,
                onlineColor = onlineColor,
                modifier = Modifier.weight(1f)
            )
            ServiceTrafficPill(
                name = "Превью",
                status = when {
                    isConnecting -> "Запуск…"
                    isRunning && ipFixes > 0 -> "+$ipFixes IP"
                    isRunning -> "Активен"
                    else -> "Ожидание"
                },
                isOnline = isRunning,
                onlineColor = onlineColor,
                modifier = Modifier.weight(1f)
            )
            ServiceTrafficPill(
                name = "Discord",
                status = when {
                    isConnecting -> "Запуск…"
                    isRunning && telemetry.udpFakesSent > 0 -> "UDP OK"
                    isRunning -> "Активен"
                    else -> "Ожидание"
                },
                isOnline = isRunning,
                onlineColor = onlineColor,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private val TrafficPillShape = RoundedCornerShape(14.dp)

@Composable
private fun ServiceTrafficPill(
    name: String,
    status: String,
    isOnline: Boolean,
    onlineColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(TrafficPillShape)
            .background(Glass.SurfaceRecessed)
            .border(1.dp, Color.White.copy(alpha = 0.08f), TrafficPillShape)
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isOnline) onlineColor else Glass.Tertiary.copy(alpha = 0.45f))
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = name,
                color = Glass.Secondary,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = Glass.CompactTextStyle
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = status,
            color = if (isOnline) Glass.Label else Glass.Tertiary,
            fontSize = 11.5.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = Glass.CompactTextStyle
        )
    }
}

@Composable
private fun VerticalTrafficLightRow(
    name: String,
    status: String,
    isOnline: Boolean,
    onlineColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (isOnline) onlineColor else Glass.Tertiary.copy(alpha = 0.45f))
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = name,
            color = Glass.Secondary,
            fontSize = 10.5.sp,
            lineHeight = 13.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = Glass.CompactTextStyle,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = status,
            color = if (isOnline) Glass.Label else Glass.Tertiary,
            fontSize = 10.5.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            style = Glass.CompactTextStyle
        )
    }
}

private val OrbOuterShape = RoundedCornerShape(percent = 28)
private val OrbInnerShape = RoundedCornerShape(percent = 27)

@Composable
private fun ObsidianPowerMascotOrb(
    isRunning: Boolean,
    isConnecting: Boolean,
    isTelegramOnly: Boolean,
    orbSize: Dp,
    focusRequester: FocusRequester,
    railFocusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    val live = isRunning || isConnecting
    val themeMode = LocalAppTheme.current
    val targetAccent = Glass.stateColor(isRunning, isConnecting, isTelegramOnly)
    val accentState = animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "orbAccent"
    )
    val glowState = animateFloatAsState(
        targetValue = if (live) 1f else 0f,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "orbGlow"
    )

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val focusAlphaState = animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(120),
        label = "orbFocusAlpha"
    )
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    // Pure GPU-driven motion animatables — zero recompositions per frame!
    val earWiggleAnim = remember { Animatable(0f) }
    val tapImpulse = remember { Animatable(0f) }
    val clickKickScale = remember { Animatable(1f) }
    val burstProgress = remember { Animatable(0f) }
    val jumpVal = remember { Animatable(0f) }
    var wasRunning by remember { mutableStateOf(isRunning) }

    LaunchedEffect(isRunning) {
        if (!wasRunning && isRunning) {
            launch {
                burstProgress.snapTo(0f)
                burstProgress.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
                burstProgress.snapTo(0f)
            }
            launch {
                jumpVal.snapTo(0f)
                jumpVal.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
                jumpVal.animateTo(0f, tween(380, easing = FastOutSlowInEasing))
            }
            launch {
                earWiggleAnim.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMedium))
                earWiggleAnim.animateTo(-0.55f, spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessMedium))
                earWiggleAnim.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow))
            }
        }
        wasRunning = isRunning
    }

    val pressProgressState = animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.60f, stiffness = Spring.StiffnessMedium),
        label = "keycapPress"
    )

    val keycapScaleState = animateFloatAsState(
        targetValue = (if (focused) 1.035f else if (isRunning) 1.015f else 1f) * (1f - (if (pressed) 0.065f else 0f)),
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "orbScale"
    )

    val uiForeground = LocalUiForeground.current
    val spinActive = isConnecting && uiForeground
    val spinVisibilityState = animateFloatAsState(
        targetValue = if (spinActive) 1f else 0f,
        animationSpec = tween(durationMillis = if (spinActive) 220 else 320, easing = FastOutSlowInEasing),
        label = "spinVis"
    )

    val breathState = if (spinActive) {
        rememberInfiniteTransition(label = "orbBreathe").animateFloat(
            initialValue = 0.985f,
            targetValue = 1.024f,
            animationSpec = infiniteRepeatable(tween(720, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "breath"
        )
    } else null

    val spinPhaseState = if (spinActive) {
        rememberInfiniteTransition(label = "orbSpin").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1350, easing = LinearEasing), RepeatMode.Restart),
            label = "spinPhase"
        )
    } else null

    val bezelSize = orbSize + 10.dp
    val stageSize = orbSize + 28.dp

    fun triggerClick() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        // Instant 60fps tactile impulse & spring rebound before any service Binder IPC begins
        scope.launch {
            launch {
                clickKickScale.snapTo(0.935f)
                clickKickScale.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMedium))
            }
            launch {
                tapImpulse.snapTo(0f)
                tapImpulse.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                tapImpulse.snapTo(0f)
            }
            launch {
                earWiggleAnim.animateTo(0.9f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium))
                earWiggleAnim.animateTo(-0.45f, spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMedium))
                earWiggleAnim.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow))
            }
        }
        onClick()
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(stageSize), contentAlignment = Alignment.Center) {
            // Layer 1: Soft Ambient Radial Glow + Instant Tap Impulse + Celebratory Shockwave (0 recompositions!)
            Box(
                Modifier
                    .size(stageSize)
                    .drawWithCache {
                        val haloColor = if (!live && isTelegramOnly) Glass.Telegram else targetAccent
                        val halo = Brush.radialGradient(
                            listOf(
                                haloColor.copy(alpha = 0.36f),
                                haloColor.copy(alpha = 0.10f),
                                Color.Transparent
                            )
                        )
                        val focusAura = Brush.radialGradient(
                            listOf(
                                Color.White.copy(alpha = 0.26f),
                                Color.White.copy(alpha = 0.08f),
                                Color.Transparent
                            )
                        )
                        val burstColor = if (isTelegramOnly) Glass.Telegram else Glass.Green
                        val impulseColor = if (isTelegramOnly) Glass.Telegram else Glass.Cyan
                        val bezelPx = bezelSize.toPx()
                        val bezelOffset = Offset((size.width - bezelPx) / 2f, (size.height - bezelPx) / 2f)
                        val bezelOutline = OrbOuterShape.createOutline(Size(bezelPx, bezelPx), layoutDirection, this)
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val impulseStroke = Stroke(width = 2.4.dp.toPx())
                        val burstStrokeMax = 3.2.dp.toPx()

                        onDrawBehind {
                            val fa = focusAlphaState.value
                            val g = glowState.value
                            val haloAlpha = ((if (fa > 0.5f) 0.50f else 0.24f) + g * 0.72f).coerceIn(0f, 1f)
                            drawCircle(halo, alpha = haloAlpha)
                            if (fa > 0.01f) {
                                drawCircle(focusAura, alpha = fa)
                            }
                            // Instant tactile light-ring impulse right on click (smooth regardless of service latency)
                            val tap = tapImpulse.value
                            if (tap > 0.001f) {
                                val s = 0.98f + tap * 0.32f
                                val a = ((1f - tap).pow(1.6f) * 0.65f).coerceIn(0f, 1f)
                                scale(scale = s, pivot = center) {
                                    translate(bezelOffset.x, bezelOffset.y) {
                                        drawOutline(bezelOutline, impulseColor.copy(alpha = a), style = impulseStroke)
                                    }
                                }
                            }
                            // Celebratory shockwave burst upon confirmed connection
                            val burst = burstProgress.value
                            if (burst > 0.001f) {
                                val s = 0.96f + burst * 0.52f
                                val a = ((1f - burst).pow(1.5f) * 0.88f).coerceIn(0f, 1f)
                                scale(scale = s, pivot = center) {
                                    translate(bezelOffset.x, bezelOffset.y) {
                                        drawOutline(
                                            bezelOutline,
                                            burstColor.copy(alpha = a),
                                            style = Stroke(width = burstStrokeMax * (1f - burst * 0.45f))
                                        )
                                    }
                                }
                            }
                        }
                    }
            )

            // Layer 2: Matching Squircle Sonar Pulse Rings (single zero-allocation canvas)
            SonarPulseRings(
                isActive = isRunning,
                isConnecting = isConnecting,
                baseSize = orbSize + 4.dp,
                activeColor = if (isTelegramOnly) Glass.Telegram else Glass.Green,
                shape = OrbOuterShape
            )

            // Layer 3: Luminous Outer White Focus Bloom hugging the keycap concentrically (0 gap!)
            val outerBloomShape = remember(bezelSize) { RoundedCornerShape(bezelSize * 0.28f + 3.dp) }
            Box(
                Modifier
                    .size(bezelSize + 6.dp)
                    .graphicsLayer {
                        val fa = focusAlphaState.value
                        val s = keycapScaleState.value * clickKickScale.value * (breathState?.value ?: 1f)
                        scaleX = s
                        scaleY = s
                        alpha = fa
                    }
                    .border(
                        width = 3.5.dp,
                        color = Color.White.copy(alpha = 0.26f),
                        shape = outerBloomShape
                    )
            )

            // Layer 4: Machined Obsidian Deep Glass Squircle Keycap (K3) + M2 Chihuahua Mascot
            val bezelBgBrush = remember(themeMode) {
                Brush.verticalGradient(
                    when (themeMode) {
                        AppThemeMode.OLED -> listOf(
                            Color.White.copy(alpha = 0.12f),
                            Color(0xFF0A0D14),
                            Color(0xFF000000)
                        )
                        AppThemeMode.NEW_YEAR -> listOf(
                            Color(0xFFFDE68A).copy(alpha = 0.22f),
                            Color(0xFF10203A),
                            Color(0xFF060C18)
                        )
                        AppThemeMode.STANDARD -> listOf(
                            Color.White.copy(alpha = 0.16f),
                            Color(0xFF111B30),
                            Color(0xFF070B14)
                        )
                    }
                )
            }
            Box(
                modifier = Modifier
                    .size(bezelSize)
                    .focusRequester(focusRequester)
                    .then(
                        if (railFocusRequester != null) {
                            Modifier.focusProperties { left = railFocusRequester }
                        } else Modifier
                    )
                    .semantics {
                        contentDescription = when {
                            isRunning && isTelegramOnly -> "Остановить Telegram-прокси"
                            isRunning -> "Выключить защиту"
                            isConnecting -> "Подключение…"
                            isTelegramOnly -> "Запустить Telegram-прокси"
                            else -> "Включить защиту"
                        }
                    }
                    .graphicsLayer {
                        val s = keycapScaleState.value * clickKickScale.value * (breathState?.value ?: 1f)
                        scaleX = s
                        scaleY = s
                    }
                    .clip(OrbOuterShape)
                    .background(bezelBgBrush)
                    .drawWithCache {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val halfW = size.width / 2f - 2.dp.toPx()
                        val halfH = size.height / 2f - 2.dp.toPx()
                        val outerOutline = OrbOuterShape.createOutline(size, layoutDirection, this)
                        val idleBorderColor = if (themeMode == AppThemeMode.NEW_YEAR) {
                            Color(0xFFFDE68A).copy(alpha = 0.34f)
                        } else {
                            Color.White.copy(alpha = 0.22f)
                        }
                        val idleBorderStroke = Stroke(width = 1.5.dp.toPx())
                        val liveBorderStroke = Stroke(width = 2.2.dp.toPx())
                        val focusBorderStroke = Stroke(width = 3.2.dp.toPx())
                        val cometCount = 16
                        val dotRadii = FloatArray(cometCount) { i ->
                            ((1f - i / 19f) * 3.0.dp.toPx()).coerceAtLeast(1f)
                        }
                        val cometTailBase = if (isTelegramOnly) Glass.Telegram else Glass.Orange
                        val dotColors = Array(cometCount) { i ->
                            val a = ((1f - i / cometCount.toFloat()) * 0.96f).coerceIn(0f, 1f)
                            if (i < 4) Color.White.copy(alpha = a) else cometTailBase.copy(alpha = a)
                        }
                        onDrawWithContent {
                            drawContent()
                            val g = glowState.value
                            val dynAccent = accentState.value
                            val fa = focusAlphaState.value
                            // Mathematically inset idle -> live -> focus rim strokes (zero corner clipping!)
                            drawInsetOutlineStroke(outerOutline, idleBorderColor, idleBorderStroke)
                            if (g > 0.01f) {
                                drawInsetOutlineStroke(outerOutline, dynAccent.copy(alpha = 0.88f * g), liveBorderStroke)
                            }
                            if (fa > 0.01f) {
                                drawInsetOutlineStroke(outerOutline, Color.White.copy(alpha = fa), focusBorderStroke)
                            }
                            val spinVis = spinVisibilityState.value
                            if (spinPhaseState != null && spinVis > 0.01f) {
                                val phase = spinPhaseState.value
                                val exp = 3.4
                                for (i in 0 until cometCount) {
                                    val t = ((phase - i * 0.014f) % 1f + 1f) % 1f
                                    val angle = t * 2.0 * PI - PI / 2.0
                                    val ca = cos(angle)
                                    val sa = sin(angle)
                                    val px = cx + (sign(ca) * abs(ca).pow(2.0 / exp)).toFloat() * halfW
                                    val py = cy + (sign(sa) * abs(sa).pow(2.0 / exp)).toFloat() * halfH
                                    drawCircle(
                                        color = dotColors[i].copy(alpha = dotColors[i].alpha * spinVis),
                                        radius = dotRadii[i],
                                        center = Offset(px, py)
                                    )
                                }
                            }
                        }
                    }
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button
                    ) { triggerClick() },
                contentAlignment = Alignment.Center
            ) {
                // Concave Obsidian Glass Inner Keycap Surface (0 shader allocations during animations!)
                Box(
                    modifier = Modifier
                        .size(orbSize)
                        .clip(OrbInnerShape)
                        .drawWithCache {
                            val activeTheme = Glass.activeTheme
                            val coreAccent = if (!live && isTelegramOnly) Glass.Telegram else targetAccent
                            val domeMid = when (activeTheme) {
                                AppThemeMode.OLED -> Color(0xFF07090F).copy(alpha = 0.97f)
                                AppThemeMode.NEW_YEAR -> Color(0xFF11203B).copy(alpha = 0.95f)
                                AppThemeMode.STANDARD -> Color(0xFF0E172A).copy(alpha = 0.95f)
                            }
                            val domeEdge = when (activeTheme) {
                                AppThemeMode.OLED -> Color(0xFF000000)
                                AppThemeMode.NEW_YEAR -> Color(0xFF060B18).copy(alpha = 0.99f)
                                AppThemeMode.STANDARD -> Color(0xFF060A13).copy(alpha = 0.99f)
                            }
                            val domeBaseIdle = Brush.radialGradient(
                                colors = listOf(
                                    coreAccent.copy(alpha = if (activeTheme == AppThemeMode.OLED) 0.12f else 0.17f),
                                    domeMid,
                                    domeEdge
                                ),
                                center = Offset(size.width * 0.38f, size.height * 0.28f),
                                radius = size.width * 0.92f
                            )
                            val domeGlowOverlay = Brush.radialGradient(
                                colors = listOf(
                                    coreAccent.copy(alpha = 0.28f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.38f, size.height * 0.28f),
                                radius = size.width * 0.72f
                            )
                            val glassSheen = Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (activeTheme == AppThemeMode.OLED) 0.10f else 0.15f),
                                    Color.White.copy(alpha = 0.02f),
                                    Color.Transparent
                                ),
                                start = Offset.Zero,
                                end = Offset(size.width * 0.68f, size.height * 0.68f)
                            )
                            val innerOutline = OrbInnerShape.createOutline(size, layoutDirection, this)
                            val innerBorderStroke = Stroke(width = 1.1.dp.toPx())
                            val maxPressStroke = 4.5f.dp.toPx()
                            val cornerPx = size.minDimension * 0.27f
                            val pressCorner = CornerRadius(cornerPx, cornerPx)
                            val snowDotPx = 1.6.dp.toPx()
                            onDrawBehind {
                                val g = glowState.value
                                val p = pressProgressState.value
                                val fa = focusAlphaState.value
                                val dynAccent = accentState.value
                                drawRect(domeBaseIdle)
                                if (g > 0.01f) {
                                    drawRect(domeGlowOverlay, alpha = g)
                                }
                                drawRect(glassSheen, alpha = (1f - p * 0.60f).coerceIn(0f, 1f))
                                if (activeTheme == AppThemeMode.NEW_YEAR) {
                                    drawCircle(Color(0xFFE0F2FE).copy(alpha = 0.55f), snowDotPx, Offset(size.width * 0.16f, size.height * 0.18f))
                                    drawCircle(Color(0xFFFDE68A).copy(alpha = 0.58f), snowDotPx * 1.15f, Offset(size.width * 0.84f, size.height * 0.20f))
                                    drawCircle(Color(0xFFE0F2FE).copy(alpha = 0.42f), snowDotPx * 0.85f, Offset(size.width * 0.22f, size.height * 0.78f))
                                    drawCircle(Color(0xFFFDE68A).copy(alpha = 0.40f), snowDotPx * 0.90f, Offset(size.width * 0.82f, size.height * 0.72f))
                                }
                                if (fa > 0.01f) {
                                    drawRect(Color.White.copy(alpha = 0.085f * fa))
                                }
                                if (p > 0.02f) {
                                    drawRoundRect(
                                        color = Color.Black.copy(alpha = p * 0.68f),
                                        cornerRadius = pressCorner,
                                        style = Stroke(width = maxPressStroke * p)
                                    )
                                }
                                val innerRimColor = when {
                                    fa > 0.5f -> Color.White.copy(alpha = 0.52f)
                                    g > 0.02f -> dynAccent.copy(alpha = (0.16f + 0.40f * g).coerceIn(0f, 1f))
                                    else -> Color.White.copy(alpha = 0.16f)
                                }
                                drawInsetOutlineStroke(innerOutline, innerRimColor, innerBorderStroke)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    ChihuahuaMascot(
                        isRunning = isRunning,
                        isConnecting = isConnecting,
                        isTelegramOnly = isTelegramOnly,
                        showCollar = true,
                        size = orbSize * 0.68f,
                        earWiggleProvider = { earWiggleAnim.value },
                        trackAngleProvider = if (spinPhaseState != null) {
                            { (spinPhaseState.value * 2.0 * PI - PI / 2.0).toFloat() }
                        } else null,
                        celebrationJumpProvider = { jumpVal.value }
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Layer 5: Sleek External Action Cue Pill BELOW Squircle (deferred draw color reads!)
        val idleTint = if (isTelegramOnly) Color(0xFF0EA5E9).copy(alpha = 0.16f) else Glass.Indigo.copy(alpha = 0.18f)
        val pillBgState = animateColorAsState(
            targetValue = when {
                focused -> Color.White.copy(alpha = 0.18f)
                live -> targetAccent.copy(alpha = 0.16f)
                else -> idleTint
            },
            animationSpec = tween(220),
            label = "pillBg"
        )
        val pillBorder = when {
            focused -> Color.White
            live -> targetAccent.copy(alpha = 0.56f)
            isTelegramOnly -> Glass.Telegram.copy(alpha = 0.52f)
            else -> Glass.Indigo.copy(alpha = 0.52f)
        }
        val pillBorderWidth = if (focused) 1.6.dp else 1.dp
        val pillIconTint = when {
            focused && !live -> Color.White
            live -> targetAccent
            isTelegramOnly -> Glass.Telegram
            else -> Color(0xFFA5B4FC)
        }

        Row(
            modifier = Modifier
                .height(26.dp)
                .clip(CircleShape)
                .drawBehind { drawRect(pillBgState.value) }
                .border(pillBorderWidth, pillBorder, CircleShape)
                .focusProperties { canFocus = false }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { triggerClick() }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PowerSettingsNew,
                contentDescription = null,
                tint = pillIconTint,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = when {
                    isConnecting -> "ПОДКЛЮЧЕНИЕ…"
                    isRunning -> "НАЖМИТЕ ДЛЯ ВЫКЛЮЧЕНИЯ"
                    else -> "НАЖМИТЕ ДЛЯ ЗАПУСКА"
                },
                color = Glass.Label,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
                maxLines = 1,
                softWrap = false,
                style = Glass.CompactTextStyle
            )
        }
    }
}

@Composable
private fun TelegramProxyHeroCard(
    isRunning: Boolean,
    onClick: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        onClick = onClick,
        shape = Glass.CardShape,
        tint = Glass.Telegram.copy(alpha = 0.18f),
        focusColor = Color.White,
        contentPadding = PaddingValues(if (compact) 12.dp else 20.dp)
    ) {
        if (compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassIconBadge(Icons.AutoMirrored.Filled.Send, Glass.Telegram, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Telegram Прокси",
                        color = Glass.Label,
                        fontSize = 15.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold,
                        style = Glass.CompactTextStyle
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (isRunning) "MTProto · тест и подключение" else "Локальный MTProto-прокси",
                        color = Glass.Secondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = Glass.CompactTextStyle
                    )
                }
                GlassBadge(
                    text = if (isRunning) "Активен" else "Открыть",
                    color = if (isRunning) Glass.Green else Glass.Telegram
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassIconBadge(Icons.AutoMirrored.Filled.Send, Glass.Telegram, size = 44.dp)
                    GlassBadge(
                        text = if (isRunning) "MTProto · Активен" else "Прокси · DC1–DC5",
                        color = if (isRunning) Glass.Green else Glass.Telegram
                    )
                }
                Column {
                    Text(
                        text = "Telegram Прокси",
                        color = Glass.Label,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Параметры MTProto / WebSocket прокси, встроенный тест и подключение в 1 клик.",
                        color = Glass.Secondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun TelegramOnlyConnectHeroCard(
    isRunning: Boolean,
    proxyPort: Int,
    onClick: () -> Unit,
    compact: Boolean = false,
    tvMedium: Boolean = false,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        onClick = onClick,
        shape = Glass.CardShape,
        tint = Glass.Telegram.copy(alpha = 0.20f),
        focusColor = Color.White,
        contentPadding = PaddingValues(
            horizontal = if (compact) 12.dp else if (tvMedium) 16.dp else 20.dp,
            vertical = if (compact) 12.dp else if (tvMedium) 12.dp else 20.dp
        )
    ) {
        if (compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassIconBadge(Icons.AutoMirrored.Filled.Send, Glass.Telegram, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Подключить в Telegram",
                        color = Glass.Label,
                        fontSize = 15.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold,
                        style = Glass.CompactTextStyle
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (isRunning) "tg://proxy?server=127.0.0.1:$proxyPort" else "Локальный MTProto без VPN",
                        color = Glass.Secondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = Glass.CompactTextStyle
                    )
                }
                GlassBadge(
                    text = if (isRunning) ":$proxyPort" else "Готов",
                    color = if (isRunning) Glass.Green else Glass.Telegram
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassIconBadge(
                        Icons.AutoMirrored.Filled.Send,
                        Glass.Telegram,
                        size = if (tvMedium) 36.dp else 44.dp
                    )
                    GlassBadge(
                        text = if (isRunning) "Без VPN · :$proxyPort" else if (tvMedium) "Готов · :$proxyPort" else "Готов к запуску",
                        color = if (isRunning) Glass.Green else Glass.Telegram
                    )
                }
                Column {
                    Text(
                        text = "Подключить в Telegram",
                        color = Glass.Label,
                        fontSize = if (tvMedium) 17.sp else 20.sp,
                        lineHeight = if (tvMedium) 20.sp else 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp,
                        style = Glass.CompactTextStyle
                    )
                    Spacer(Modifier.height(if (tvMedium) 3.dp else 4.dp))
                    Text(
                        text = "Применит локальный MTProto-прокси 127.0.0.1:$proxyPort в Telegram в 1 клик без системного VPN.",
                        color = Glass.Secondary,
                        fontSize = if (tvMedium) 12.sp else 13.sp,
                        lineHeight = if (tvMedium) 15.sp else 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = Glass.CompactTextStyle
                    )
                }
            }
        }
    }
}

@Composable
private fun TelegramOnlyInfoCard(
    onOpenTelegramProxy: () -> Unit,
    onCopyTelegramLink: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        shape = Glass.CardShape,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassButton(
                text = "Настроить и тест",
                icon = Icons.AutoMirrored.Filled.Send,
                style = GlassButtonStyle.Plain,
                accent = Glass.Telegram,
                height = 42.dp,
                onClick = onOpenTelegramProxy,
                modifier = Modifier.weight(1f)
            )
            GlassButton(
                text = "Скопировать",
                icon = Icons.Default.ContentCopy,
                style = GlassButtonStyle.Plain,
                accent = Glass.Label,
                height = 42.dp,
                onClick = onCopyTelegramLink,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SmartAutotuneHeroCard(
    isTesting: Boolean,
    lastOptSummary: String?,
    onClick: () -> Unit,
    compact: Boolean = false,
    tvMedium: Boolean = false,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        onClick = onClick,
        shape = Glass.CardShape,
        tint = Glass.Indigo.copy(alpha = 0.22f),
        focusColor = Color.White,
        contentPadding = PaddingValues(
            horizontal = if (compact) 12.dp else if (tvMedium) 16.dp else 20.dp,
            vertical = if (compact) 12.dp else if (tvMedium) 12.dp else 20.dp
        )
    ) {
        if (compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassIconBadge(Icons.Default.AutoAwesome, Glass.Indigo, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Умный автоподбор",
                        color = Glass.Label,
                        fontSize = 15.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold,
                        style = Glass.CompactTextStyle
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (isTesting) "Идёт калибровка сети…" else "DNS, MTU, YouTube 4K и превью",
                        color = Glass.Secondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = Glass.CompactTextStyle
                    )
                }
                if (lastOptSummary != null) {
                    GlassBadge(lastOptSummary, Glass.Green)
                } else {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Glass.Secondary)
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassIconBadge(
                        Icons.Default.AutoAwesome,
                        Glass.Indigo,
                        size = if (tvMedium) 36.dp else 44.dp
                    )
                    GlassBadge(
                        text = lastOptSummary ?: if (isTesting) "В процессе…" else "4 этапа · Без обрыва",
                        color = if (lastOptSummary != null) Glass.Green else Glass.Cyan
                    )
                }
                Column {
                    Text(
                        text = "Умный автоподбор",
                        color = Glass.Label,
                        fontSize = if (tvMedium) 17.sp else 20.sp,
                        lineHeight = if (tvMedium) 20.sp else 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp,
                        style = Glass.CompactTextStyle
                    )
                    Spacer(Modifier.height(if (tvMedium) 3.dp else 4.dp))
                    Text(
                        text = if (isTesting) {
                            "Проверяем DNS, MTU и лучшие стратегии Core v2…"
                        } else {
                            "Подберёт быстрый DNS, MTU и стратегию для YouTube 4K, превью и Discord."
                        },
                        color = Glass.Secondary,
                        fontSize = if (tvMedium) 12.sp else 13.sp,
                        lineHeight = if (tvMedium) 15.sp else 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = Glass.CompactTextStyle
                    )
                }
            }
        }
    }
}

@Composable
private fun StrategyActionsCard(
    activeTitle: String,
    backupTitle: String,
    onOpenStrategies: () -> Unit,
    onSwitchBackup: () -> Unit,
    onOpenTelegramProxy: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        shape = Glass.CardShape,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "АКТИВНАЯ СТРАТЕГИЯ",
                        color = Glass.Tertiary,
                        fontSize = 9.5.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.85.sp,
                        style = Glass.CompactTextStyle
                    )
                    Text(
                        text = activeTitle,
                        color = Glass.Label,
                        fontSize = 16.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = Glass.CompactTextStyle
                    )
                    Text(
                        text = "Резерв Watchdog: $backupTitle",
                        color = Glass.Secondary,
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = Glass.CompactTextStyle
                    )
                }
                Spacer(Modifier.width(10.dp))
                GlassCard(
                    onClick = onOpenStrategies,
                    shape = CircleShape,
                    tint = Color.White.copy(alpha = 0.08f),
                    focusColor = Color.White,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "Изменить",
                            color = Glass.Label,
                            fontSize = 12.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            style = Glass.CompactTextStyle
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = Glass.Secondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassButton(
                    text = "На резерв",
                    icon = Icons.Default.SwapHoriz,
                    style = GlassButtonStyle.Plain,
                    accent = Glass.Orange,
                    height = 38.dp,
                    onClick = onSwitchBackup,
                    modifier = Modifier.weight(1f)
                )
                GlassButton(
                    text = "Telegram",
                    icon = Icons.AutoMirrored.Filled.Send,
                    style = GlassButtonStyle.Plain,
                    accent = Glass.Telegram,
                    height = 38.dp,
                    onClick = onOpenTelegramProxy,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TelegramOnlyActionsCard(
    onOpenTelegramProxy: () -> Unit,
    onCopyTelegramLink: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        shape = Glass.CardShape,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "АВТОНОМНЫЙ ПРОКСИ",
                    color = Glass.Tertiary,
                    fontSize = 9.5.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.85.sp,
                    style = Glass.CompactTextStyle
                )
                Text(
                    text = "MTProto WebSocket · DC1–DC5",
                    color = Glass.Label,
                    fontSize = 16.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = Glass.CompactTextStyle
                )
                Text(
                    text = "WS-пул + Domain Fronting · совместим с другим VPN",
                    color = Glass.Secondary,
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = Glass.CompactTextStyle
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassButton(
                    text = "Настроить и тест",
                    icon = Icons.AutoMirrored.Filled.Send,
                    style = GlassButtonStyle.Plain,
                    accent = Glass.Telegram,
                    height = 38.dp,
                    onClick = onOpenTelegramProxy,
                    modifier = Modifier.weight(1f)
                )
                GlassButton(
                    text = "Скопировать",
                    icon = Icons.Default.ContentCopy,
                    style = GlassButtonStyle.Plain,
                    accent = Glass.Label,
                    height = 38.dp,
                    onClick = onCopyTelegramLink,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private data class TvTileSpec(
    val icon: ImageVector,
    val accent: Color,
    val label: String,
    val value: String,
    val onClick: () -> Unit
)

@Composable
private fun TvNetworkTilesGrid(
    topLeft: TvTileSpec,
    topRight: TvTileSpec,
    bottomLeft: TvTileSpec,
    bottomRight: TvTileSpec,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TvNetworkTile(topLeft, Modifier.weight(1f))
            TvNetworkTile(topRight, Modifier.weight(1f))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TvNetworkTile(bottomLeft, Modifier.weight(1f))
            TvNetworkTile(bottomRight, Modifier.weight(1f))
        }
    }
}

@Composable
private fun TvNetworkTile(
    spec: TvTileSpec,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.fillMaxHeight(),
        onClick = spec.onClick,
        shape = Glass.RowShape,
        tint = spec.accent.copy(alpha = 0.07f),
        focusColor = Color.White,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassIconBadge(spec.icon, spec.accent, size = 34.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = spec.label,
                    color = Glass.Tertiary,
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = Glass.CompactTextStyle
                )
                Text(
                    text = spec.value,
                    color = Glass.Label,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = Glass.CompactTextStyle
                )
            }
        }
    }
}

private fun formatDurationHms(sec: Long): String {
    val h = sec / 3600L
    val m = (sec % 3600L) / 60L
    val s = sec % 60L
    return if (h > 0) String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}
