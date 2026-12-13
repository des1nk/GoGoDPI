package com.gogodpi.app.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gogodpi.app.benchmark.CustomSynthesizedConfig
import com.gogodpi.app.benchmark.SmartOptimizationResult
import com.gogodpi.app.model.AppSettingsManager
import com.gogodpi.app.model.AppThemeMode
import com.gogodpi.app.model.DnsMode
import com.gogodpi.app.model.UserCustomStrategy
import com.gogodpi.app.update.AppUpdateManager
import com.gogodpi.app.update.GitHubReleaseInfo
import com.gogodpi.app.update.UpdateCheckResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

// ─────────────────────────────────────────────────────────────────────────────
//  Shared Responsive Liquid Glass Modal Sheet
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun GlassModalSheet(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconColor: Color = Glass.Blue,
    showCloseButton: Boolean = true,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val layout = rememberAppLayoutProfile()
    val config = LocalConfiguration.current
    val maxHeight = (config.screenHeightDp * layout.modalMaxHeightFraction).dp

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        DialogGlassBackdrop()
        val compactHeight = config.screenHeightDp < 600
        Column(
            modifier = Modifier
                .fillMaxWidth(layout.modalFractionWidth)
                .widthIn(max = 540.dp)
                .heightIn(max = maxHeight)
                .liquidGlass(Glass.DialogShape, tint = Glass.DialogFill, intensity = 1.15f)
                .padding(if (compactHeight) 18.dp else if (layout.isTv) 22.dp else 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (icon != null) {
                        GlassIconBadge(icon = icon, color = iconColor, size = 36.dp)
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = Glass.Label,
                            fontSize = 18.sp,
                            lineHeight = 22.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = Glass.CompactTextStyle
                        )
                        if (subtitle != null) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = subtitle,
                                color = Glass.Secondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = Glass.CompactTextStyle
                            )
                        }
                    }
                }
                if (showCloseButton) {
                    Spacer(Modifier.width(10.dp))
                    GlassIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = "Закрыть",
                        onClick = onDismiss,
                        size = 34.dp,
                        tint = Glass.Secondary
                    )
                }
            }

            Spacer(Modifier.height(if (compactHeight) 10.dp else 14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                content = content
            )

            if (footer != null) {
                Spacer(Modifier.height(if (compactHeight) 10.dp else 14.dp))
                footer()
            }
        }
    }
}

@Composable
private fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    singleLine: Boolean = true,
    monospace: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = if (placeholder != null) {
            { Text(placeholder, fontSize = 13.sp, color = Glass.Tertiary) }
        } else null,
        leadingIcon = if (leadingIcon != null) {
            { Icon(leadingIcon, contentDescription = null, tint = Glass.Secondary, modifier = Modifier.size(18.dp)) }
        } else null,
        singleLine = singleLine,
        textStyle = TextStyle(
            color = Glass.Label,
            fontSize = 14.sp,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default
        ),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Color.White.copy(alpha = 0.06f),
            unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
            focusedBorderColor = Glass.Cyan.copy(alpha = 0.75f),
            unfocusedBorderColor = Glass.Separator,
            focusedLabelColor = Glass.Cyan,
            unfocusedLabelColor = Glass.Secondary,
            cursorColor = Glass.Cyan
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun GlassRadioMark(selected: Boolean, accent: Color = Glass.Green) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
        label = "radioScale"
    )
    val ring by animateColorAsState(if (selected) accent else Glass.Tertiary, tween(180), label = "radioRing")
    Box(
        modifier = Modifier
            .size(22.dp)
            .border(1.6.dp, ring, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = scale.coerceIn(0f, 1f)
                }
                .background(accent, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  1. Benchmark Target Selection Dialog
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun TargetSelectionDialog(
    settings: AppSettingsManager,
    onDismiss: () -> Unit,
    onTargetsUpdated: () -> Unit
) {
    var targets by remember { mutableStateOf(settings.getBenchmarkTargets()) }
    var showAddCustom by remember { mutableStateOf(false) }
    var customName by remember { mutableStateOf("") }
    var customHost by remember { mutableStateOf("") }

    GlassModalSheet(
        title = "Цели проверки",
        subtitle = "Опрашиваются при автоподборе и тесте",
        icon = Icons.Default.Tune,
        iconColor = Glass.Cyan,
        onDismiss = onDismiss,
        footer = {
            GlassButton(
                text = "Готово",
                accent = Glass.Green,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(targets, key = { it.id }) { target ->
                val isUserCustom = target.category == "Пользовательские"
                val rowTint by animateColorAsState(
                    targetValue = if (target.isEnabled) Glass.Cyan.copy(alpha = 0.08f) else Color.Transparent,
                    animationSpec = tween(180),
                    label = "targetTint"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GlassCard(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            settings.toggleBenchmarkTarget(target.id)
                            targets = settings.getBenchmarkTargets()
                            onTargetsUpdated()
                        },
                        shape = RoundedCornerShape(16.dp),
                        tint = rowTint,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = target.name,
                                    color = if (target.isEnabled) Glass.Label else Glass.Secondary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = target.host,
                                    color = Glass.Cyan,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            GlassSwitch(
                                checked = target.isEnabled,
                                onCheckedChange = {
                                    settings.toggleBenchmarkTarget(target.id)
                                    targets = settings.getBenchmarkTargets()
                                    onTargetsUpdated()
                                }
                            )
                        }
                    }

                    if (isUserCustom) {
                        GlassIconButton(
                            icon = Icons.Default.Delete,
                            contentDescription = "Удалить",
                            onClick = {
                                settings.deleteBenchmarkTarget(target.id)
                                targets = settings.getBenchmarkTargets()
                                onTargetsUpdated()
                            },
                            size = 36.dp,
                            tint = Glass.Red
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        AnimatedVisibility(
            visible = showAddCustom,
            enter = fadeIn(tween(180)) + expandVertically(tween(180)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(140))
        ) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                contentPadding = PaddingValues(14.dp)
            ) {
                Text("Новый домен", color = Glass.Label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                GlassTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    label = "Название (напр. Rutracker)"
                )
                Spacer(Modifier.height(8.dp))
                GlassTextField(
                    value = customHost,
                    onValueChange = { customHost = it },
                    label = "Домен (напр. rutracker.org)",
                    monospace = true
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton(
                        text = "Отмена",
                        style = GlassButtonStyle.Plain,
                        accent = Glass.Secondary,
                        onClick = { showAddCustom = false },
                        height = 42.dp,
                        modifier = Modifier.weight(1f)
                    )
                    GlassButton(
                        text = "Добавить",
                        accent = Glass.Green,
                        onClick = {
                            val cleanedHost = customHost.trim()
                                .removePrefix("https://")
                                .removePrefix("http://")
                                .substringBefore("/")
                            if (customName.isNotBlank() && cleanedHost.isNotBlank()) {
                                settings.addCustomBenchmarkTarget(customName.trim(), cleanedHost)
                                targets = settings.getBenchmarkTargets()
                                customName = ""
                                customHost = ""
                                showAddCustom = false
                                onTargetsUpdated()
                            }
                        },
                        height = 42.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (!showAddCustom) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = "Свой домен",
                    icon = Icons.Default.Add,
                    style = GlassButtonStyle.Plain,
                    accent = Glass.Cyan,
                    onClick = { showAddCustom = true },
                    height = 42.dp,
                    modifier = Modifier.weight(1f)
                )
                GlassButton(
                    text = "Сброс",
                    icon = Icons.Default.Refresh,
                    style = GlassButtonStyle.Plain,
                    accent = Glass.Secondary,
                    onClick = {
                        settings.resetBenchmarkTargets()
                        targets = settings.getBenchmarkTargets()
                        onTargetsUpdated()
                    },
                    height = 42.dp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  2. DNS Selection Dialog
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun DnsSelectionDialog(
    settings: AppSettingsManager,
    onDismiss: () -> Unit,
    onDnsChanged: (DnsMode) -> Unit
) {
    var selectedMode by remember { mutableStateOf(settings.dnsMode) }

    GlassModalSheet(
        title = "DNS Сервер",
        subtitle = "Защита от подмены ответов",
        icon = Icons.Default.Dns,
        iconColor = Glass.Blue,
        onDismiss = onDismiss,
        footer = {
            GlassButton(
                text = "Готово",
                accent = Glass.Green,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(DnsMode.entries, key = { it.name }) { mode ->
                val isSelected = selectedMode == mode
                val tint by animateColorAsState(
                    targetValue = if (isSelected) Glass.Green.copy(alpha = 0.14f) else Color.Transparent,
                    animationSpec = tween(200),
                    label = "dnsTint"
                )
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        selectedMode = mode
                        settings.dnsMode = mode
                        onDnsChanged(mode)
                    },
                    shape = RoundedCornerShape(18.dp),
                    tint = tint,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlassRadioMark(selected = isSelected, accent = Glass.Green)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val cleanTitle = remember(mode.title) {
                                    mode.title.replace(Regex("\\s*\\([^)]*\\)"), "").trim()
                                }
                                Text(
                                    text = cleanTitle,
                                    color = Glass.Label,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (mode.primaryIp.isNotBlank()) {
                                    Spacer(Modifier.width(8.dp))
                                    GlassBadge(mode.primaryIp, Glass.Cyan)
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = mode.description,
                                color = Glass.Secondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  3. Split Tunneling Dialog
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun SplitTunnelingDialog(
    context: Context,
    settings: AppSettingsManager,
    onDismiss: () -> Unit,
    onAppsUpdated: () -> Unit
) {
    var mode by remember { mutableStateOf(settings.splitTunnelingMode) }
    var selectedApps by remember { mutableStateOf(settings.getSplitTunnelingApps()) }
    var searchQuery by remember { mutableStateOf("") }

    val modes = remember { listOf("ALL", "INCLUDE_ONLY", "EXCLUDE_SELECTED") }
    val modeLabels = remember { listOf("Все", "Только", "Кроме") }
    val selectedModeIndex = modes.indexOf(mode).coerceAtLeast(0)

    var allInstalledApps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var isLoadingApps by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        allInstalledApps = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val pm = context.packageManager
            pm.getInstalledApplications(0)
                .filter { appInfo ->
                    appInfo.packageName != context.packageName &&
                        ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
                            pm.getLaunchIntentForPackage(appInfo.packageName) != null)
                }
                .map { appInfo ->
                    val label = try {
                        pm.getApplicationLabel(appInfo).toString()
                    } catch (_: Exception) {
                        appInfo.packageName
                    }
                    Pair(label, appInfo.packageName)
                }
                .sortedBy { it.first.lowercase() }
        }
        isLoadingApps = false
    }

    val filteredApps = remember(searchQuery, allInstalledApps) {
        if (searchQuery.isBlank()) {
            allInstalledApps
        } else {
            allInstalledApps.filter {
                it.first.contains(searchQuery, ignoreCase = true) ||
                    it.second.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    fun togglePackage(pkgName: String) {
        val next = if (selectedApps.contains(pkgName)) selectedApps - pkgName else selectedApps + pkgName
        selectedApps = next
        settings.setSplitTunnelingApps(next)
        onAppsUpdated()
    }

    GlassModalSheet(
        title = "Туннелирование",
        subtitle = "Какие приложения идут через обход",
        icon = Icons.Default.Router,
        iconColor = Glass.Orange,
        onDismiss = onDismiss,
        footer = {
            GlassButton(
                text = "Сохранить",
                accent = Glass.Green,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) {
        GlassSegmentedControl(
            options = modeLabels,
            selectedIndex = selectedModeIndex,
            onSelect = { idx ->
                val newMode = modes[idx]
                mode = newMode
                settings.splitTunnelingMode = newMode
                onAppsUpdated()
            },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(6.dp))
        Text(
            text = when (mode) {
                "ALL" -> "Весь интернет-трафик устройства проходит через обход"
                "INCLUDE_ONLY" -> "Обход работает только для отмеченных (${selectedApps.size})"
                else -> "Отмеченные идут напрямую мимо VPN (${selectedApps.size})"
            },
            color = Glass.Secondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        AnimatedVisibility(
            visible = mode != "ALL",
            modifier = Modifier.weight(1f, fill = false),
            enter = fadeIn(tween(180)) + expandVertically(tween(200)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(160))
        ) {
            Column(Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(10.dp))
                GlassTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = "Поиск приложений",
                    placeholder = "YouTube, Discord, Chrome…",
                    leadingIcon = Icons.Default.Search
                )
                Spacer(Modifier.height(8.dp))

                if (isLoadingApps) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            color = Glass.Orange,
                            strokeWidth = 2.6.dp,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "Загрузка списка приложений…",
                            color = Glass.Secondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                } else if (filteredApps.isEmpty()) {
                    Text(
                        text = "Приложения по запросу «$searchQuery» не найдены",
                        color = Glass.Secondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 5.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredApps, key = { it.second }) { (appName, pkgName) ->
                            val isChecked = selectedApps.contains(pkgName)
                            val rowTint by animateColorAsState(
                                targetValue = if (isChecked) Glass.Orange.copy(alpha = 0.14f) else Color.Transparent,
                                animationSpec = tween(160),
                                label = "appTint"
                            )
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { togglePackage(pkgName) },
                                shape = RoundedCornerShape(14.dp),
                                tint = rowTint,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = appName,
                                            color = Glass.Label,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = pkgName,
                                            color = Glass.Tertiary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    GlassRadioMark(selected = isChecked, accent = Glass.Orange)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  4. Watchdog & Auto-Fallback Dialog
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun WatchdogDialog(
    settings: AppSettingsManager,
    onDismiss: () -> Unit,
    onWatchdogChanged: () -> Unit = {}
) {
    var enabled by remember { mutableStateOf(settings.watchdogEnabled) }
    var autoFallback by remember { mutableStateOf(settings.autoFallbackEnabled) }
    var interval by remember { mutableIntStateOf(settings.watchdogIntervalSec) }

    val intervals = remember { listOf(15, 30, 60) }
    val intervalLabels = remember { listOf("15 с", "30 с", "60 с") }
    val selectedIntervalIdx = intervals.indexOf(interval).coerceAtLeast(0)

    GlassModalSheet(
        title = "Watchdog",
        subtitle = "Самовосстановление соединения",
        icon = Icons.Default.Shield,
        iconColor = Glass.Purple,
        onDismiss = onDismiss,
        footer = {
            GlassButton(
                text = "Готово",
                accent = Glass.Green,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            Text(
                text = "Проверяет доступность прокси и автоматически меняет стратегию при 3 сбоях без разрыва VPN-туннеля.",
                color = Glass.Secondary,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(14.dp))

            GlassGroup {
                GlassListRow(
                    title = "Мониторинг сокетов",
                    subtitle = "Фоновая проверка отклика",
                    showChevron = false,
                    onClick = {
                        enabled = !enabled
                        settings.watchdogEnabled = enabled
                        onWatchdogChanged()
                    },
                    trailing = {
                        GlassSwitch(enabled) {
                            enabled = it
                            settings.watchdogEnabled = it
                            onWatchdogChanged()
                        }
                    }
                )
                GlassDivider(startIndent = 14.dp)
                GlassListRow(
                    title = "Авто-переключение",
                    subtitle = "Запасная стратегия при таймаутах",
                    showChevron = false,
                    onClick = {
                        autoFallback = !autoFallback
                        settings.autoFallbackEnabled = autoFallback
                        onWatchdogChanged()
                    },
                    trailing = {
                        GlassSwitch(autoFallback) {
                            autoFallback = it
                            settings.autoFallbackEnabled = it
                            onWatchdogChanged()
                        }
                    }
                )
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "ИНТЕРВАЛ ПРОВЕРКИ",
                color = Glass.Secondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.4.sp,
                modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
            )
            GlassSegmentedControl(
                options = intervalLabels,
                selectedIndex = selectedIntervalIdx,
                onSelect = { idx ->
                    val sec = intervals[idx]
                    interval = sec
                    settings.watchdogIntervalSec = sec
                    onWatchdogChanged()
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  5. TCP MTU / MSS Clamping Dialog
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun MtuSelectionDialog(
    settings: AppSettingsManager,
    onDismiss: () -> Unit,
    onMtuChanged: (Int) -> Unit
) {
    var selectedMtu by remember { mutableIntStateOf(settings.vpnMtu) }

    val options = remember {
        listOf(
            Triple(1400, "1400 байт", "Рекомендовано · защита от фрагментации DPI"),
            Triple(1380, "1380 байт", "Оптимально для мобильных сетей 4G / LTE"),
            Triple(1420, "1420 байт", "Высокая пропускная способность Wi-Fi / LAN"),
            Triple(1500, "1500 байт", "Стандартный размер без клампинга")
        )
    }

    GlassModalSheet(
        title = "MTU / MSS",
        subtitle = "Размер пакета виртуального интерфейса",
        icon = Icons.Default.Speed,
        iconColor = Glass.Teal,
        onDismiss = onDismiss,
        footer = {
            GlassButton(
                text = "Готово",
                accent = Glass.Green,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(options, key = { it.first }) { (mtu, title, desc) ->
                val isSelected = selectedMtu == mtu
                val tint by animateColorAsState(
                    targetValue = if (isSelected) Glass.Green.copy(alpha = 0.14f) else Color.Transparent,
                    animationSpec = tween(200),
                    label = "mtuTint"
                )
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        selectedMtu = mtu
                        settings.vpnMtu = mtu
                        onMtuChanged(mtu)
                    },
                    shape = RoundedCornerShape(18.dp),
                    tint = tint,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlassRadioMark(selected = isSelected, accent = Glass.Green)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(title, color = Glass.Label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                if (mtu == 1400) {
                                    Spacer(Modifier.width(8.dp))
                                    GlassBadge("Оптимально", Glass.Green)
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(desc, color = Glass.Secondary, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  6. Battery Optimization (Doze Mode) Dialog
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun BatteryOptimizationDialog(
    context: Context,
    settings: AppSettingsManager,
    onDismiss: () -> Unit
) {
    val isIgnored = settings.isBatteryOptimizationIgnored()

    GlassModalSheet(
        title = "Работа в фоне",
        subtitle = "Защита VPN от выгрузки системой",
        icon = Icons.Default.BatteryChargingFull,
        iconColor = if (isIgnored) Glass.Green else Glass.Yellow,
        onDismiss = onDismiss,
        footer = {
            if (!isIgnored) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton(
                        text = "Позже",
                        style = GlassButtonStyle.Plain,
                        accent = Glass.Secondary,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    GlassButton(
                        text = "Разрешить",
                        accent = Glass.Green,
                        onClick = {
                            val opened = try {
                                context.startActivity(settings.getBatteryOptimizationIntent())
                                true
                            } catch (e: Exception) {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                    true
                                } catch (e2: Exception) {
                                    try {
                                        context.startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", context.packageName, null)
                                            }
                                        )
                                        true
                                    } catch (e3: Exception) {
                                        false
                                    }
                                }
                            }
                            if (!opened) {
                                Toast.makeText(
                                    context,
                                    "Откройте Настройки системы → Приложения → GoGoDPI для отключения ограничений",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                GlassButton(
                    text = "Отлично",
                    accent = Glass.Green,
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            tint = (if (isIgnored) Glass.Green else Glass.Yellow).copy(alpha = 0.12f),
            contentPadding = PaddingValues(16.dp)
        ) {
            Text(
                text = if (isIgnored) {
                    "Оптимизация батареи отключена для GoGoDPI. Демон обхода работает в фоне без ограничений."
                } else {
                    "Android или Android TV может усыплять фоновый процесс в режиме сна. Разрешите работу без ограничений для стабильного туннеля."
                },
                color = Glass.Label,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  7. Synthesized Custom Config Dialog
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun SynthesizedConfigDialog(
    config: CustomSynthesizedConfig,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    GlassModalSheet(
        title = "Стратегия собрана",
        subtitle = "Индивидуальный профиль под сеть",
        icon = Icons.Default.AutoAwesome,
        iconColor = Glass.Indigo,
        onDismiss = onDismiss,
        footer = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton(
                    text = "Отмена",
                    style = GlassButtonStyle.Plain,
                    accent = Glass.Secondary,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                GlassButton(
                    text = "Применить",
                    accent = Glass.Green,
                    onClick = onApply,
                    modifier = Modifier.weight(1.3f)
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(config.description, color = Glass.Label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassBadge("${config.workingEndpoints}/${config.totalEndpoints} ресурсов", Glass.Green)
                if (config.latencyMs > 0) {
                    GlassBadge("${config.latencyMs} мс", Glass.Cyan)
                }
            }

            if (config.pieces.isNotEmpty()) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    config.pieces.entries.forEachIndexed { idx, (service, method) ->
                        if (idx > 0) Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(service, color = Glass.Secondary, fontSize = 12.sp)
                            Text(method, color = Glass.Label, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                tint = Color.Black.copy(alpha = 0.35f),
                contentPadding = PaddingValues(12.dp)
            ) {
                Text("Флаги DPI-ядра", color = Glass.Tertiary, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = config.rawArgs,
                    color = Glass.Cyan,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  8. Smart 1-Click Optimization Progress & Result Dialogs
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun SmartOptimizationProgressDialog(
    phaseText: String,
    progress: Float,
    onCancel: () -> Unit
) {
    val cancelFocusRequester = remember { FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        runCatching { cancelFocusRequester.requestFocus() }
    }

    val clampedProgress = progress.coerceIn(0f, 1f)
    val smoothProgress by animateFloatAsState(
        targetValue = clampedProgress,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "optRingProgress"
    )

    // Determine active calibration stage (0=DNS, 1=MTU, 2=Strategies, 3=Save)
    val activeStage = remember(phaseText, clampedProgress) {
        when {
            phaseText.contains("4/4") || clampedProgress >= 0.93f -> 3
            phaseText.contains("3/4") || clampedProgress >= 0.35f -> 2
            phaseText.contains("2/4") || clampedProgress >= 0.23f -> 1
            else -> 0
        }
    }

    // Parse clean live detail & counter badge from phaseText like "Этап 3/4: Core v2 Базовая (3/17)"
    val (stageHeading, liveDetail, stepBadge) = remember(phaseText, activeStage) {
        val heading = when (activeStage) {
            0 -> "Проверка DNS-серверов"
            1 -> "Калибровка MTU / MSS"
            2 -> "Тестирование стратегий Core v2"
            else -> "Применение лучшей связки"
        }
        val stripped = phaseText
            .replace(Regex("^Этап\\s+\\d/\\d:\\s*"), "")
            .trim()
        val counterMatch = Regex("\\((\\d+/\\d+)\\)\\s*$").find(stripped)
        val badge = counterMatch?.groupValues?.getOrNull(1)
            ?: "${activeStage + 1}/4"
        val detail = if (counterMatch != null) {
            stripped.removeRange(counterMatch.range).trim()
        } else {
            stripped.ifEmpty { "Подготовка сетевых зондов…" }
        }
        Triple(heading, detail, badge)
    }

    val stageIcon = when (activeStage) {
        0 -> Icons.Default.Dns
        1 -> Icons.Default.Speed
        2 -> Icons.Default.Tune
        else -> Icons.Default.Shield
    }
    val stageAccent by animateColorAsState(
        targetValue = when (activeStage) {
            0 -> Glass.Blue
            1 -> Glass.Teal
            2 -> Glass.Cyan
            else -> Glass.Green
        },
        animationSpec = tween(320),
        label = "optStageAccent"
    )

    // Lightweight GPU orbital rotation & subtle glow pulse (0 recompositions per frame!)
    val uiForeground = LocalUiForeground.current
    val orbitAngleState = if (uiForeground) {
        rememberInfiniteTransition(label = "optOrbit").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbitAngle"
        )
    } else null
    val glowPulseState = if (uiForeground) {
        rememberInfiniteTransition(label = "optGlow").animateFloat(
            initialValue = 0.72f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "glowPulse"
        )
    } else null

    val stepsMeta = remember {
        listOf(
            Triple("DNS", Icons.Default.Dns, Glass.Blue),
            Triple("MTU", Icons.Default.Speed, Glass.Teal),
            Triple("Обход", Icons.Default.Tune, Glass.Cyan),
            Triple("Готово", Icons.Default.Shield, Glass.Green)
        )
    }

    GlassModalSheet(
        title = "Умный автоподбор",
        subtitle = "Поиск лучших DNS, MTU и обхода DPI",
        icon = Icons.Default.AutoAwesome,
        iconColor = Glass.Indigo,
        showCloseButton = false,
        onDismiss = onCancel,
        footer = {
            GlassButton(
                text = "Прервать проверку",
                style = GlassButtonStyle.Prominent,
                accent = Glass.Red,
                onClick = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(cancelFocusRequester)
            )
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ── 1. Hero Orbital Calibration Ring ────────────────────────────
            Box(
                modifier = Modifier.size(124.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val strokePx = 7.dp.toPx()
                            val inset = strokePx / 2f + 4.dp.toPx()
                            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                            val arcTopLeft = Offset(inset, inset)
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val haloBrush = Brush.radialGradient(
                                colors = listOf(
                                    Glass.Cyan.copy(alpha = 0.22f),
                                    Glass.Indigo.copy(alpha = 0.10f),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = size.minDimension * 0.55f
                            )
                            val progressBrush = Brush.sweepGradient(
                                0f to Glass.Cyan,
                                0.45f to Glass.Indigo,
                                0.85f to Glass.Green,
                                1f to Glass.Cyan,
                                center = center
                            )
                            val scannerBrush = Brush.sweepGradient(
                                0f to Color.Transparent,
                                0.72f to Color.Transparent,
                                0.90f to Glass.Cyan.copy(alpha = 0.55f),
                                1f to Color.White.copy(alpha = 0.95f),
                                center = center
                            )
                            val trackColor = Color.White.copy(alpha = 0.08f)
                            val progressStroke = Stroke(width = strokePx, cap = StrokeCap.Round)
                            val scannerStroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)

                            onDrawBehind {
                                val gp = glowPulseState?.value ?: 0.86f
                                val oa = orbitAngleState?.value ?: 0f
                                // Ambient breathing core glow
                                drawCircle(
                                    brush = haloBrush,
                                    radius = size.minDimension * 0.52f * gp,
                                    center = center
                                )
                                // Base circular glass track
                                drawArc(
                                    color = trackColor,
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = arcTopLeft,
                                    size = arcSize,
                                    style = progressStroke
                                )
                                // Actual progress sweep arc
                                val sweep = (smoothProgress * 360f).coerceAtLeast(10f)
                                rotate(degrees = -90f, pivot = center) {
                                    drawArc(
                                        brush = progressBrush,
                                        startAngle = 0f,
                                        sweepAngle = sweep,
                                        useCenter = false,
                                        topLeft = arcTopLeft,
                                        size = arcSize,
                                        style = progressStroke
                                    )
                                }
                                // Crisp orbital radar scanner highlight
                                rotate(degrees = oa, pivot = center) {
                                    drawArc(
                                        brush = scannerBrush,
                                        startAngle = 0f,
                                        sweepAngle = 360f,
                                        useCenter = false,
                                        topLeft = Offset(inset - 4.dp.toPx(), inset - 4.dp.toPx()),
                                        size = Size(arcSize.width + 8.dp.toPx(), arcSize.height + 8.dp.toPx()),
                                        style = scannerStroke
                                    )
                                }
                            }
                        }
                )

                // Inner frosted lens with tabular percentage
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${(smoothProgress * 100).toInt()}%",
                        style = Glass.CompactTextStyle.copy(
                            color = Glass.Label,
                            fontSize = 27.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.6).sp,
                            fontFeatureSettings = "tnum"
                        )
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "ЭТАП ${activeStage + 1}/4",
                        color = stageAccent,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        style = Glass.CompactTextStyle
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // ── 2. 4-Step Live Pipeline Stepper ─────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                stepsMeta.forEachIndexed { idx, (label, icon, accent) ->
                    val isDone = idx < activeStage
                    val isCurrent = idx == activeStage
                    val nodeColor by animateColorAsState(
                        targetValue = when {
                            isDone -> Glass.Green
                            isCurrent -> accent
                            else -> Color.White.copy(alpha = 0.16f)
                        },
                        animationSpec = tween(250),
                        label = "stepNode$idx"
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(56.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isDone -> Glass.Green.copy(alpha = 0.20f)
                                        isCurrent -> accent.copy(alpha = 0.24f)
                                        else -> Color.White.copy(alpha = 0.06f)
                                    }
                                )
                                .border(
                                    width = if (isCurrent) 1.6.dp else 1.dp,
                                    color = if (isCurrent) accent else nodeColor.copy(alpha = if (isDone) 0.7f else 0.3f),
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isDone) Icons.Default.Check else icon,
                                contentDescription = label,
                                tint = if (isDone || isCurrent) nodeColor else Glass.Tertiary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = label,
                            color = when {
                                isCurrent -> Glass.Label
                                isDone -> Glass.Green
                                else -> Glass.Tertiary
                            },
                            fontSize = 10.sp,
                            fontWeight = if (isCurrent || isDone) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                    if (idx < stepsMeta.lastIndex) {
                        val lineColor by animateColorAsState(
                            targetValue = if (idx < activeStage) Glass.Green.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.12f),
                            animationSpec = tween(250),
                            label = "stepLine$idx"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(bottom = 14.dp)
                                .height(2.dp)
                                .clip(CircleShape)
                                .background(lineColor)
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // ── 3. Recessed Live Probe Telemetry Card ───────────────────────
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                tint = Color.Black.copy(alpha = 0.28f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassIconBadge(icon = stageIcon, color = stageAccent, size = 34.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stageHeading,
                            color = Glass.Secondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = liveDetail,
                            color = Glass.Label,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    GlassBadge(text = stepBadge, color = stageAccent)
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = "Активный VPN-туннель не прерывается во время теста",
                color = Glass.Tertiary,
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun SmartOptimizationResultDialog(
    result: SmartOptimizationResult,
    onApplyAndDismiss: () -> Unit
) {
    val okFocusRequester = remember { FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        runCatching { okFocusRequester.requestFocus() }
    }

    GlassModalSheet(
        title = "Готово к работе",
        subtitle = "Оптимальные параметры применены",
        icon = Icons.Default.Check,
        iconColor = Glass.Green,
        onDismiss = onApplyAndDismiss,
        footer = {
            GlassButton(
                text = "Отлично",
                accent = Glass.Green,
                onClick = onApplyAndDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(okFocusRequester)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                tint = Glass.Green.copy(alpha = 0.13f),
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ЛУЧШАЯ СТРАТЕГИЯ", color = Glass.Green, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
                    GlassBadge(
                        if (result.bestStrategyPingMs > 0) "${result.bestStrategyPingMs} мс" else "Таймаут",
                        if (result.bestStrategyPingMs > 0) Glass.Cyan else Glass.Orange
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(result.bestStrategy.title, color = Glass.Label, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    text = "Доступно ${result.workingTargetsCount} из ${result.totalTargetsCount} проверенных ресурсов",
                    color = Glass.Secondary,
                    fontSize = 12.sp
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryMiniTile(
                    label = "DNS",
                    value = result.bestDns.shortTitle,
                    sub = if (result.bestDnsPingMs > 0) "${result.bestDnsPingMs} мс" else "Резервный",
                    accent = Glass.Cyan,
                    modifier = Modifier.weight(1f)
                )
                SummaryMiniTile(
                    label = "MTU",
                    value = "${result.bestMtu} B",
                    sub = "Без фрагментации",
                    accent = Glass.Teal,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryMiniTile(
                    label = "Резерв Watchdog",
                    value = result.runnerUpStrategy.title,
                    sub = "Авто-переключение",
                    accent = Glass.Purple,
                    modifier = Modifier.weight(1f)
                )
                SummaryMiniTile(
                    label = "Туннель",
                    value = if (result.isSplitTunnelActive) "Выборочный" else "Все программы",
                    sub = if (result.isSplitTunnelActive) "${result.splitAppsCount} прилож." else "Полная защита",
                    accent = Glass.Orange,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SummaryMiniTile(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(label, color = accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp)
        Spacer(Modifier.height(2.dp))
        Text(value, color = Glass.Label, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp)
        Spacer(Modifier.height(1.dp))
        Text(sub, color = Glass.Tertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 14.sp)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  9. Create & Edit Custom Strategy Dialogs
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun CreateCustomStrategyDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var args by remember { mutableStateOf("-s1+s -s3+s -s6+s -s12+s -a1") }

    GlassModalSheet(
        title = "Новая стратегия",
        subtitle = "Свои параметры обхода DPI-ядра",
        icon = Icons.Default.Add,
        iconColor = Glass.Cyan,
        onDismiss = onDismiss,
        footer = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton(
                    text = "Отмена",
                    style = GlassButtonStyle.Plain,
                    accent = Glass.Secondary,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                GlassButton(
                    text = "Сохранить",
                    accent = Glass.Green,
                    enabled = name.isNotBlank() && args.isNotBlank(),
                    onClick = {
                        if (name.isNotBlank() && args.isNotBlank()) {
                            onSave(name.trim(), desc.trim(), args.trim())
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassTextField(value = name, onValueChange = { name = it }, label = "Название стратегии")
            GlassTextField(value = desc, onValueChange = { desc = it }, label = "Описание (необязательно)")
            GlassTextField(
                value = args,
                onValueChange = { args = it },
                label = "Флаги DPI-ядра",
                singleLine = false,
                monospace = true
            )
        }
    }
}

@Composable
fun EditCustomStrategyDialog(
    strategy: UserCustomStrategy,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(strategy.name) }
    var desc by remember { mutableStateOf(strategy.description) }
    var args by remember { mutableStateOf(strategy.rawArgs) }

    GlassModalSheet(
        title = "Изменить стратегию",
        subtitle = strategy.name,
        icon = Icons.Default.Tune,
        iconColor = Glass.Cyan,
        onDismiss = onDismiss,
        footer = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton(
                    text = "Отмена",
                    style = GlassButtonStyle.Plain,
                    accent = Glass.Secondary,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                GlassButton(
                    text = "Сохранить",
                    accent = Glass.Green,
                    enabled = name.isNotBlank() && args.isNotBlank(),
                    onClick = {
                        if (name.isNotBlank() && args.isNotBlank()) {
                            onSave(name.trim(), desc.trim(), args.trim())
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassTextField(value = name, onValueChange = { name = it }, label = "Название стратегии")
            GlassTextField(value = desc, onValueChange = { desc = it }, label = "Описание")
            GlassTextField(
                value = args,
                onValueChange = { args = it },
                label = "Флаги DPI-ядра",
                singleLine = false,
                monospace = true
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  10. Strictly On-Demand GitHub App Update Dialog
// ─────────────────────────────────────────────────────────────────────────────

private sealed class UpdateDialogState {
    data object Checking : UpdateDialogState()
    data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateDialogState()
    data class Available(val currentVersion: String, val release: GitHubReleaseInfo) : UpdateDialogState()
    data class Downloading(
        val release: GitHubReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateDialogState()
    data class NeedInstallPermission(val release: GitHubReleaseInfo, val apkFile: File) : UpdateDialogState()
    data class ReadyToInstall(val release: GitHubReleaseInfo, val apkFile: File) : UpdateDialogState()
    data class Error(val message: String) : UpdateDialogState()
}

private fun formatMegabytes(bytes: Long): String {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f МБ", mb)
}

@Composable
fun AppUpdateDialog(
    context: Context,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var checkAttempt by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<UpdateDialogState>(UpdateDialogState.Checking) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(checkAttempt) {
        state = UpdateDialogState.Checking
        when (val res = AppUpdateManager.checkForUpdates(context)) {
            is UpdateCheckResult.UpToDate -> {
                state = UpdateDialogState.UpToDate(res.currentVersion, res.latestVersion)
            }
            is UpdateCheckResult.UpdateAvailable -> {
                state = UpdateDialogState.Available(res.currentVersion, res.release)
            }
            is UpdateCheckResult.Error -> {
                state = UpdateDialogState.Error(res.message)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            downloadJob?.cancel()
            downloadJob = null
        }
    }

    fun startDownloadAndInstall(release: GitHubReleaseInfo) {
        downloadJob?.cancel()
        state = UpdateDialogState.Downloading(release, 0L, release.apkSizeBytes)
        downloadJob = scope.launch {
            val res = AppUpdateManager.downloadUpdateApk(context, release) { dl, total ->
                state = UpdateDialogState.Downloading(release, dl, total)
            }
            res.onSuccess { file ->
                if (AppUpdateManager.canRequestPackageInstalls(context)) {
                    AppUpdateManager.launchApkInstaller(context, file)
                    state = UpdateDialogState.ReadyToInstall(release, file)
                } else {
                    state = UpdateDialogState.NeedInstallPermission(release, file)
                }
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) return@onFailure
                state = UpdateDialogState.Error(
                    err.localizedMessage ?: "Не удалось скачать обновление с GitHub."
                )
            }
        }
    }

    val (headerIcon, headerColor, subtitleText) = when (val s = state) {
        is UpdateDialogState.Checking -> Triple(Icons.Default.Refresh, Glass.Cyan, "Сверка версии с GitHub")
        is UpdateDialogState.UpToDate -> Triple(Icons.Default.Check, Glass.Green, "Текущая версия v${s.currentVersion}")
        is UpdateDialogState.Available -> Triple(Icons.Default.CloudDownload, Glass.Green, "Найдена новая версия на GitHub")
        is UpdateDialogState.Downloading -> Triple(Icons.Default.CloudDownload, Glass.Cyan, "Загрузка ${s.release.apkName}")
        is UpdateDialogState.NeedInstallPermission -> Triple(Icons.Default.SystemUpdate, Glass.Orange, "Нужно разрешение на установку")
        is UpdateDialogState.ReadyToInstall -> Triple(Icons.Default.SystemUpdate, Glass.Green, "Файл готов к установке")
        is UpdateDialogState.Error -> Triple(Icons.Default.Close, Glass.Red, "Проверка обновлений")
    }

    GlassModalSheet(
        title = "Обновление GoGoDPI",
        subtitle = subtitleText,
        icon = headerIcon,
        iconColor = headerColor,
        onDismiss = {
            downloadJob?.cancel()
            onDismiss()
        },
        footer = {
            when (val s = state) {
                is UpdateDialogState.Checking -> {
                    GlassButton(
                        text = "Закрыть",
                        style = GlassButtonStyle.Plain,
                        accent = Glass.Secondary,
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is UpdateDialogState.UpToDate -> {
                    GlassButton(
                        text = "Закрыть",
                        accent = Glass.Green,
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is UpdateDialogState.Available -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassButton(
                            text = "Позже",
                            style = GlassButtonStyle.Plain,
                            accent = Glass.Secondary,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        )
                        GlassButton(
                            text = "Обновить",
                            accent = Glass.Green,
                            onClick = { startDownloadAndInstall(s.release) },
                            modifier = Modifier.weight(1.45f)
                        )
                    }
                }
                is UpdateDialogState.Downloading -> {
                    GlassButton(
                        text = "Отмена",
                        style = GlassButtonStyle.Plain,
                        accent = Glass.Red,
                        onClick = {
                            downloadJob?.cancel()
                            downloadJob = null
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is UpdateDialogState.NeedInstallPermission -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassButton(
                            text = "Разрешить",
                            style = GlassButtonStyle.Plain,
                            accent = Glass.Orange,
                            onClick = { AppUpdateManager.openInstallPermissionSettings(context) },
                            modifier = Modifier.weight(1.25f)
                        )
                        GlassButton(
                            text = "Установить",
                            accent = Glass.Green,
                            onClick = {
                                if (AppUpdateManager.canRequestPackageInstalls(context)) {
                                    AppUpdateManager.launchApkInstaller(context, s.apkFile)
                                    state = UpdateDialogState.ReadyToInstall(s.release, s.apkFile)
                                } else {
                                    AppUpdateManager.openInstallPermissionSettings(context)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is UpdateDialogState.ReadyToInstall -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassButton(
                            text = "Закрыть",
                            style = GlassButtonStyle.Plain,
                            accent = Glass.Secondary,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        )
                        GlassButton(
                            text = "Установить",
                            accent = Glass.Green,
                            onClick = { AppUpdateManager.launchApkInstaller(context, s.apkFile) },
                            modifier = Modifier.weight(1.35f)
                        )
                    }
                }
                is UpdateDialogState.Error -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassButton(
                            text = "Закрыть",
                            style = GlassButtonStyle.Plain,
                            accent = Glass.Secondary,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        )
                        GlassButton(
                            text = "Повторить",
                            accent = Glass.Cyan,
                            onClick = { checkAttempt++ },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    ) {
        when (val s = state) {
            is UpdateDialogState.Checking -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(
                        color = Glass.Cyan,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "Проверяем обновления на GitHub…",
                        color = Glass.Label,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
            }
            is UpdateDialogState.UpToDate -> {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = Glass.RowShape,
                    tint = Glass.Green.copy(alpha = 0.12f),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Обновлений не найдено",
                            color = Glass.Green,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Вы используете последнюю версию GoGoDPI (v${s.currentVersion}).",
                            color = Glass.Label,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                }
            }
            is UpdateDialogState.Available -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassBadge("v${s.currentVersion} → v${s.release.normalizedVersion}", Glass.Green)
                        if (s.release.apkSizeBytes > 0L) {
                            GlassBadge(formatMegabytes(s.release.apkSizeBytes), Glass.Cyan)
                        }
                    }

                    Text(
                        text = s.release.title,
                        color = Glass.Label,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )

                    if (s.release.releaseNotes.isNotBlank()) {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            tint = Glass.SurfaceRecessed,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Text(
                                text = s.release.releaseNotes,
                                color = Glass.Secondary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            }
            is UpdateDialogState.Downloading -> {
                val frac = if (s.totalBytes > 0L) {
                    (s.downloadedBytes.toFloat() / s.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val progressText = if (s.totalBytes > 0L) {
                    "Скачивание ${s.release.apkName}: ${formatMegabytes(s.downloadedBytes)} / ${formatMegabytes(s.totalBytes)}"
                } else {
                    "Скачивание ${s.release.apkName}: ${formatMegabytes(s.downloadedBytes)}"
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassProgressBar(progress = frac, statusText = progressText)
                    Text(
                        text = "После завершения загрузки откроется системный установщик Android.",
                        color = Glass.Secondary,
                        fontSize = 12.sp
                    )
                }
            }
            is UpdateDialogState.NeedInstallPermission -> {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = Glass.RowShape,
                    tint = Glass.Orange.copy(alpha = 0.14f),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Разрешите установку обновлений",
                            color = Glass.Orange,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "APK версии v${s.release.normalizedVersion} уже скачан. Включите разрешение «Установка из этого источника» для GoGoDPI и нажмите «Установить».",
                            color = Glass.Label,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                }
            }
            is UpdateDialogState.ReadyToInstall -> {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = Glass.RowShape,
                    tint = Glass.Green.copy(alpha = 0.12f),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Text(
                        text = "Запущен системный установщик для GoGoDPI v${s.release.normalizedVersion}. Подтвердите обновление в окне Android.",
                        color = Glass.Label,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }
            is UpdateDialogState.Error -> {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = Glass.RowShape,
                    tint = Glass.Red.copy(alpha = 0.14f),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Text(
                        text = s.message,
                        color = Glass.Label,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Theme Selection Dialog (Standard / OLED / New Year)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun ThemeSelectionDialog(
    settings: AppSettingsManager,
    currentTheme: AppThemeMode,
    onDismiss: () -> Unit,
    onThemeSelected: (AppThemeMode) -> Unit
) {
    var selectedTheme by remember(currentTheme) { mutableStateOf(currentTheme) }

    GlassModalSheet(
        title = "Темы",
        subtitle = "Оформление интерфейса и стиль маскота",
        icon = Icons.Default.Palette,
        iconColor = when (selectedTheme) {
            AppThemeMode.STANDARD -> Glass.Indigo
            AppThemeMode.OLED -> Glass.Cyan
            AppThemeMode.NEW_YEAR -> Glass.Red
        },
        onDismiss = onDismiss,
        footer = {
            GlassButton(
                text = "Готово",
                accent = Glass.Green,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppThemeMode.entries.forEach { mode ->
                val isSelected = selectedTheme == mode
                val accent = when (mode) {
                    AppThemeMode.STANDARD -> Glass.Indigo
                    AppThemeMode.OLED -> Glass.Cyan
                    AppThemeMode.NEW_YEAR -> Glass.Red
                }
                val rowTint by animateColorAsState(
                    targetValue = if (isSelected) accent.copy(alpha = 0.16f) else Color.Transparent,
                    animationSpec = tween(200),
                    label = "themeRowTint"
                )
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        selectedTheme = mode
                        settings.appThemeMode = mode
                        onThemeSelected(mode)
                    },
                    shape = RoundedCornerShape(18.dp),
                    tint = rowTint,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassRadioMark(selected = isSelected, accent = accent)
                        Spacer(Modifier.width(12.dp))
                        // Theme mini visual swatch
                        val swatchBg = when (mode) {
                            AppThemeMode.STANDARD -> Brush.linearGradient(listOf(Color(0xFF0E182D), Color(0xFF1E2B4F)))
                            AppThemeMode.OLED -> Brush.linearGradient(listOf(Color(0xFF000000), Color(0xFF0A0E17)))
                            AppThemeMode.NEW_YEAR -> Brush.linearGradient(listOf(Color(0xFF142442), Color(0xFF7F1D1D)))
                        }
                        val swatchIcon = when (mode) {
                            AppThemeMode.STANDARD -> Icons.Default.AutoAwesome
                            AppThemeMode.OLED -> Icons.Default.DarkMode
                            AppThemeMode.NEW_YEAR -> Icons.Default.AcUnit
                        }
                        val swatchIconTint = when (mode) {
                            AppThemeMode.STANDARD -> Color(0xFFA5B4FC)
                            AppThemeMode.OLED -> Glass.Cyan
                            AppThemeMode.NEW_YEAR -> Color(0xFFFDE68A)
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(swatchBg)
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) accent.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(12.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = swatchIcon,
                                contentDescription = null,
                                tint = swatchIconTint,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = mode.title,
                                    color = Glass.Label,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    lineHeight = 18.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = Glass.CompactTextStyle
                                )
                                if (mode == AppThemeMode.NEW_YEAR) {
                                    GlassBadge("Маскот", Glass.Orange)
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = mode.subtitle,
                                color = Glass.Secondary,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = Glass.CompactTextStyle
                            )
                        }
                    }
                }
            }
        }
    }
}
