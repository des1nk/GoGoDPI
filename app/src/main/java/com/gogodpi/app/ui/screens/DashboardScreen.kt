package com.gogodpi.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gogodpi.app.model.AppSettingsManager
import com.gogodpi.app.ui.AppLayoutProfile
import com.gogodpi.app.ui.ChihuahuaMascot
import com.gogodpi.app.ui.Glass
import com.gogodpi.app.ui.GlassBadge
import com.gogodpi.app.ui.GlassButton
import com.gogodpi.app.ui.GlassButtonStyle
import com.gogodpi.app.ui.GlassCard
import com.gogodpi.app.ui.GlassIconBadge
import com.gogodpi.app.ui.GlassProgressBar
import com.gogodpi.app.ui.LivePulseDot
import com.gogodpi.app.ui.SonarPulseRings
import com.gogodpi.app.ui.rememberCoreV2Telemetry
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardTab(
    settings: AppSettingsManager,
    settingsVersion: Int,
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
    onTogglePower: () -> Unit,
    onSmartTune: () -> Unit,
    onSwitchBackup: () -> Unit,
    onOpenTelegramProxy: () -> Unit,
    onOpenStrategies: () -> Unit,
    onOpenDns: () -> Unit,
    onOpenMtu: () -> Unit,
    onOpenSplitTunnel: () -> Unit,
    onOpenWatchdog: () -> Unit
) {
    val dnsLabel = remember(settingsVersion) { settings.dnsMode.shortTitle }
    val mtuLabel = remember(settingsVersion) { "${settings.vpnMtu} B" }
    val lanBypass = remember(settingsVersion) { settings.bypassLan }
    val ytWsEnabled = remember(settingsVersion) { settings.youtubeWsEnabled }
    val watchdogLabel = remember(settingsVersion) {
        if (settings.watchdogEnabled) "${settings.watchdogIntervalSec} с" else "Выкл"
    }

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
                // LEFT: Hero Power Card with Mascot + 3 Live Service Traffic Lights
                ObsidianHeroCard(
                    isRunning = isRunning,
                    isConnecting = isConnecting,
                    connectedSinceMs = connectedSinceMs,
                    isTv = uiProfile.isTv,
                    orbSize = if (uiProfile.isTv) 162.dp else 144.dp,
                    focusRequester = heroFocusRequester,
                    railFocusRequester = railFocusRequester,
                    onTogglePower = onTogglePower,
                    modifier = Modifier
                        .weight(0.98f)
                        .fillMaxHeight()
                )

                // RIGHT: 2 Clean High-Impact Blocks (Hero Autotune + Strategy/Chips)
                Column(
                    modifier = Modifier
                        .weight(1.02f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (isTesting && !isSmartOptimizing) {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = Glass.RowShape,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            GlassProgressBar(progress = testProgress, statusText = "Проверка: $currentStratName")
                        }
                    }

                    // Block 1: Hero Smart Autotune Card
                    SmartAutotuneHeroCard(
                        isTesting = isTesting || isSmartOptimizing,
                        lastOptSummary = lastOptSummary,
                        onClick = onSmartTune,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.84f)
                    )

                    // Block 2: Active Strategy + 1-Click Backup + Telegram + Status Chips
                    StrategyAndQuickChipsCard(
                        activeTitle = activeTitle,
                        backupTitle = backupTitle,
                        dnsLabel = dnsLabel,
                        mtuLabel = mtuLabel,
                        lanBypass = lanBypass,
                        ytWsEnabled = ytWsEnabled,
                        watchdogLabel = watchdogLabel,
                        isTv = uiProfile.isExpanded,
                        onOpenStrategies = onOpenStrategies,
                        onSwitchBackup = onSwitchBackup,
                        onOpenTelegramProxy = onOpenTelegramProxy,
                        onOpenDns = onOpenDns,
                        onOpenMtu = onOpenMtu,
                        onOpenWatchdog = onOpenWatchdog,
                        onOpenSplitTunnel = onOpenSplitTunnel,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1.16f)
                    )
                }
            }
        }
    } else {
        // ── Compact Portrait Smartphone Deep Obsidian Layout ───────────────────────
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "hero") {
                ObsidianHeroCard(
                    isRunning = isRunning,
                    isConnecting = isConnecting,
                    connectedSinceMs = connectedSinceMs,
                    isTv = false,
                    orbSize = 148.dp,
                    focusRequester = heroFocusRequester,
                    railFocusRequester = null,
                    onTogglePower = onTogglePower,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (isTesting && !isSmartOptimizing) {
                item(key = "progress") {
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = Glass.RowShape) {
                        GlassProgressBar(progress = testProgress, statusText = "Проверка: $currentStratName")
                    }
                }
            }

            item(key = "autotune") {
                SmartAutotuneHeroCard(
                    isTesting = isTesting || isSmartOptimizing,
                    lastOptSummary = lastOptSummary,
                    onClick = onSmartTune,
                    compact = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item(key = "strategy_card") {
                StrategyAndQuickChipsCard(
                    activeTitle = activeTitle,
                    backupTitle = backupTitle,
                    dnsLabel = dnsLabel,
                    mtuLabel = mtuLabel,
                    lanBypass = lanBypass,
                    ytWsEnabled = ytWsEnabled,
                    watchdogLabel = watchdogLabel,
                    isTv = false,
                    onOpenStrategies = onOpenStrategies,
                    onSwitchBackup = onSwitchBackup,
                    onOpenTelegramProxy = onOpenTelegramProxy,
                    onOpenDns = onOpenDns,
                    onOpenMtu = onOpenMtu,
                    onOpenWatchdog = onOpenWatchdog,
                    onOpenSplitTunnel = onOpenSplitTunnel,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ObsidianHeroCard(
    isRunning: Boolean,
    isConnecting: Boolean,
    connectedSinceMs: Long?,
    isTv: Boolean,
    orbSize: Dp,
    focusRequester: FocusRequester,
    railFocusRequester: FocusRequester?,
    onTogglePower: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent by animateColorAsState(Glass.stateColor(isRunning, isConnecting), tween(420), label = "heroAccent")
    val tintColor = if (isRunning || isConnecting) accent.copy(alpha = 0.06f) else Color.Unspecified

    GlassCard(
        modifier = modifier,
        shape = Glass.CardShape,
        tint = tintColor,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Status Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LivePulseDot(isActive = isRunning, isConnecting = isConnecting, size = 8.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            isConnecting -> "ПОДКЛЮЧЕНИЕ"
                            isRunning -> "ТУННЕЛЬ ЗАЩИЩЁН"
                            else -> "ОЖИДАНИЕ ЗАПУСКА"
                        },
                        color = if (isRunning || isConnecting) accent else Glass.Secondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp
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
                modifier = Modifier.padding(vertical = 8.dp)
            ) {
                ObsidianPowerMascotOrb(
                    isRunning = isRunning,
                    isConnecting = isConnecting,
                    orbSize = orbSize,
                    focusRequester = focusRequester,
                    railFocusRequester = railFocusRequester,
                    onClick = onTogglePower
                )

                val headline = when {
                    isConnecting -> "Подключаемся…"
                    isRunning -> "Свободный интернет"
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
                        fontSize = 23.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        isConnecting -> "Запускаем обход DPI и локальный туннель…"
                        isRunning -> "Автообход ТСПУ и мёртвых IP работает в фоне"
                        isTv -> "Нажмите OK на сфере для мгновенного старта"
                        else -> "Нажмите на сферу для мгновенного старта"
                    },
                    color = Glass.Secondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }

            // Bottom 3 Live Service Traffic Lights (isolated telemetry recomposition scope)
            ServiceTrafficLightsRow(
                isRunning = isRunning,
                isConnecting = isConnecting
            )
        }
    }
}

@Composable
private fun UptimeBadgeText(
    isRunning: Boolean,
    connectedSinceMs: Long?
) {
    val uptimeSec by produceState(initialValue = 0L, isRunning, connectedSinceMs) {
        if (isRunning && connectedSinceMs != null) {
            while (true) {
                value = ((System.currentTimeMillis() - connectedSinceMs) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        } else {
            value = 0L
        }
    }
    Text(
        text = if (isRunning && connectedSinceMs != null) formatDurationHms(uptimeSec) else "Core v2",
        color = Glass.Secondary,
        fontSize = 12.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium
    )
}

@Composable
private fun ServiceTrafficLightsRow(
    isRunning: Boolean,
    isConnecting: Boolean
) {
    val telemetry by rememberCoreV2Telemetry(isRunning = isRunning)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val ipFixes = telemetry.ipFailoverRecovered + telemetry.deadIpBypassed
        ServiceTrafficPill(
            name = "YouTube 4K",
            status = when {
                isConnecting -> "…"
                isRunning && telemetry.tlsDesynced > 0 -> "${telemetry.tlsDesynced} TLS"
                isRunning -> "Готов"
                else -> "—"
            },
            isOnline = isRunning,
            modifier = Modifier.weight(1f)
        )
        ServiceTrafficPill(
            name = "Превью",
            status = when {
                isConnecting -> "…"
                isRunning && ipFixes > 0 -> "OK · +$ipFixes"
                isRunning -> "OK"
                else -> "—"
            },
            isOnline = isRunning,
            modifier = Modifier.weight(1f)
        )
        ServiceTrafficPill(
            name = "Discord",
            status = when {
                isConnecting -> "…"
                isRunning && telemetry.udpFakesSent > 0 -> "UDP OK"
                isRunning -> "Готов"
                else -> "—"
            },
            isOnline = isRunning,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ServiceTrafficPill(
    name: String,
    status: String,
    isOnline: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Glass.SurfaceRecessed)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                color = Glass.Secondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = status,
                color = if (isOnline) Glass.Label else Glass.Tertiary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (isOnline) Glass.Green else Glass.Tertiary.copy(alpha = 0.45f))
        )
    }
}

@Composable
private fun ObsidianPowerMascotOrb(
    isRunning: Boolean,
    isConnecting: Boolean,
    orbSize: Dp,
    focusRequester: FocusRequester,
    railFocusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    val live = isRunning || isConnecting
    val accent by animateColorAsState(Glass.stateColor(isRunning, isConnecting), tween(420), label = "orbAccent")
    val glowState = animateFloatAsState(if (live) 1f else 0f, tween(450), label = "orbGlow")

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var earWiggle by remember { mutableFloatStateOf(0f) }
    val wiggleAnim by animateFloatAsState(
        targetValue = earWiggle,
        animationSpec = spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium),
        label = "earWiggle"
    )

    val pressScaleState = animateFloatAsState(
        targetValue = when {
            pressed -> 0.91f
            focused -> 1.06f
            isRunning -> 1.02f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessMediumLow),
        label = "orbScale"
    )

    val breathState = if (isConnecting) {
        rememberInfiniteTransition(label = "orbBreathe").animateFloat(
            initialValue = 0.97f,
            targetValue = 1.03f,
            animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "breath"
        )
    } else null

    Box(Modifier.size(orbSize + 52.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(orbSize + 48.dp)
                .graphicsLayer { alpha = 0.30f + glowState.value * 0.70f }
                .drawWithCache {
                    val halo = Brush.radialGradient(
                        listOf(
                            accent.copy(alpha = 0.36f),
                            accent.copy(alpha = 0.10f),
                            Color.Transparent
                        )
                    )
                    onDrawBehind { drawCircle(halo) }
                }
        )
        SonarPulseRings(isActive = isRunning, isConnecting = isConnecting, baseSize = orbSize)

        Box(
            modifier = Modifier
                .size(orbSize)
                .focusRequester(focusRequester)
                .then(
                    if (railFocusRequester != null) {
                        Modifier.focusProperties { left = railFocusRequester }
                    } else Modifier
                )
                .semantics {
                    contentDescription = if (isRunning) "Выключить защиту" else "Включить защиту"
                }
                .clip(CircleShape)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    scope.launch {
                        earWiggle = 1f
                        delay(160)
                        earWiggle = -0.6f
                        delay(160)
                        earWiggle = 0f
                    }
                    onClick()
                }
                .graphicsLayer {
                    val s = pressScaleState.value * (breathState?.value ?: 1f)
                    scaleX = s
                    scaleY = s
                }
                .drawWithCache {
                    val g = glowState.value
                    val orbFill = Brush.radialGradient(
                        listOf(
                            accent.copy(alpha = 0.24f + g * 0.26f),
                            Color(0xFF0E1729).copy(alpha = 0.88f),
                            Color(0xFF070B12).copy(alpha = 0.96f)
                        ),
                        center = Offset(size.width * 0.35f, size.height * 0.24f),
                        radius = size.width * 0.92f
                    )
                    onDrawBehind { drawCircle(orbFill) }
                }
                .border(
                    BorderStroke(
                        width = if (focused) 3.dp else 1.8.dp,
                        color = when {
                            focused -> Color.White
                            live -> accent.copy(alpha = 0.85f)
                            else -> Color.White.copy(alpha = 0.22f)
                        }
                    ),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ChihuahuaMascot(
                    isRunning = isRunning,
                    isConnecting = isConnecting,
                    size = orbSize * 0.54f,
                    earWigglePulse = wiggleAnim
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (live) accent else Color.White)
                        .padding(horizontal = 12.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = when {
                            isConnecting -> "ЗАПУСК"
                            isRunning -> "АКТИВНО"
                            else -> "ВКЛЮЧИТЬ"
                        },
                        color = Glass.Bg,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.7.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun SmartAutotuneHeroCard(
    isTesting: Boolean,
    lastOptSummary: String?,
    onClick: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        onClick = onClick,
        shape = Glass.CardShape,
        tint = Glass.Indigo.copy(alpha = 0.22f),
        focusColor = Color.White,
        contentPadding = PaddingValues(if (compact) 16.dp else 20.dp)
    ) {
        if (compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                GlassIconBadge(Icons.Default.AutoAwesome, Glass.Indigo, size = 42.dp)
                Column(Modifier.weight(1f)) {
                    Text("Умный автоподбор", color = Glass.Label, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (isTesting) "Идёт калибровка сети…" else "DNS, MTU, YouTube 4K и превью",
                        color = Glass.Secondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                    GlassIconBadge(Icons.Default.AutoAwesome, Glass.Indigo, size = 44.dp)
                    GlassBadge(
                        text = lastOptSummary ?: if (isTesting) "В процессе…" else "4 этапа · Без обрыва",
                        color = if (lastOptSummary != null) Glass.Green else Glass.Cyan
                    )
                }
                Column {
                    Text(
                        text = "Умный автоподбор",
                        color = Glass.Label,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isTesting) {
                            "Проверяем DNS, MTU и лучшие стратегии Core v2…"
                        } else {
                            "Подберёт быстрый DNS, MTU и стратегию для YouTube 4K, превью и Discord."
                        },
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StrategyAndQuickChipsCard(
    activeTitle: String,
    backupTitle: String,
    dnsLabel: String,
    mtuLabel: String,
    lanBypass: Boolean,
    ytWsEnabled: Boolean,
    watchdogLabel: String,
    isTv: Boolean,
    onOpenStrategies: () -> Unit,
    onSwitchBackup: () -> Unit,
    onOpenTelegramProxy: () -> Unit,
    onOpenDns: () -> Unit,
    onOpenMtu: () -> Unit,
    onOpenWatchdog: () -> Unit,
    onOpenSplitTunnel: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        shape = Glass.CardShape,
        contentPadding = PaddingValues(if (isTv) 18.dp else 16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Strategy Header + Change Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "АКТИВНАЯ СТРАТЕГИЯ",
                        color = Glass.Tertiary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = activeTitle,
                        color = Glass.Label,
                        fontSize = if (isTv) 17.sp else 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Резерв Watchdog: $backupTitle",
                        color = Glass.Secondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                GlassCard(
                    onClick = onOpenStrategies,
                    shape = RoundedCornerShape(12.dp),
                    tint = Color.White.copy(alpha = 0.06f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Изменить", color = Glass.Label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Glass.Secondary, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // 2 Quick Action Buttons (1-click Backup Switch + Telegram Proxy)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassButton(
                    text = "На резерв",
                    icon = Icons.Default.SwapHoriz,
                    style = GlassButtonStyle.Plain,
                    accent = Glass.Label,
                    height = 42.dp,
                    onClick = onSwitchBackup,
                    modifier = Modifier.weight(1f)
                )
                GlassButton(
                    text = "Telegram",
                    icon = Icons.AutoMirrored.Filled.Send,
                    style = GlassButtonStyle.Plain,
                    accent = Glass.Telegram,
                    height = 42.dp,
                    onClick = onOpenTelegramProxy,
                    modifier = Modifier.weight(1f)
                )
            }

            // Compact Focusable Status Chips (guaranteed single crisp row on TV/Tablet!)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Glass.Separator)
            )
            val shortDns = dnsLabel.removeSuffix(" DNS").trim()
            if (isTv) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickStatusChip(shortDns, Glass.Cyan, onOpenDns, Modifier.weight(1f), fillWidth = true)
                    QuickStatusChip(mtuLabel, Glass.Teal, onOpenMtu, Modifier.weight(0.9f), fillWidth = true)
                    QuickStatusChip(
                        text = if (lanBypass) "LAN OK" else "LAN VPN",
                        accent = if (lanBypass) Glass.Green else Glass.Secondary,
                        onClick = onOpenSplitTunnel,
                        modifier = Modifier.weight(0.95f),
                        fillWidth = true
                    )
                    QuickStatusChip(
                        text = if (ytWsEnabled) "YT-WS" else "WD $watchdogLabel",
                        accent = if (ytWsEnabled) Glass.Cyan else Glass.Purple,
                        onClick = onOpenWatchdog,
                        modifier = Modifier.weight(0.95f),
                        fillWidth = true
                    )
                }
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickStatusChip("DNS: $shortDns", Glass.Cyan, onOpenDns)
                    QuickStatusChip("MTU: $mtuLabel", Glass.Teal, onOpenMtu)
                    QuickStatusChip("WD: $watchdogLabel", Glass.Purple, onOpenWatchdog)
                    QuickStatusChip(
                        text = if (lanBypass) "LAN напрямую" else "LAN VPN",
                        accent = if (lanBypass) Glass.Green else Glass.Secondary,
                        onClick = onOpenSplitTunnel
                    )
                    if (ytWsEnabled) {
                        QuickStatusChip("YT-WS", Glass.Cyan, onOpenStrategies)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickStatusChip(
    text: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false
) {
    GlassCard(
        modifier = modifier,
        onClick = onClick,
        shape = CircleShape,
        tint = accent.copy(alpha = 0.11f),
        focusColor = Color.White,
        contentPadding = PaddingValues(horizontal = if (fillWidth) 6.dp else 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            color = if (accent == Glass.Secondary) Glass.Secondary else Glass.Label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier
        )
    }
}

private fun formatDurationHms(sec: Long): String {
    val h = sec / 3600L
    val m = (sec % 3600L) / 60L
    val s = sec % 60L
    return if (h > 0) String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}
