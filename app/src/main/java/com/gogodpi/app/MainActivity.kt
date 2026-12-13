package com.gogodpi.app

import android.app.Activity
import android.app.StatusBarManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.gogodpi.app.benchmark.CustomSynthesizedConfig
import com.gogodpi.app.benchmark.SmartOptimizationResult
import com.gogodpi.app.benchmark.StrategyBenchmarkManager
import com.gogodpi.app.model.AppSettingsManager
import com.gogodpi.app.model.AppThemeMode
import com.gogodpi.app.model.DpiStrategy
import com.gogodpi.app.model.OperationMode
import com.gogodpi.app.model.UserCustomStrategy
import com.gogodpi.app.service.GoGoQuickSettingsTileService
import com.gogodpi.app.service.GoGoVpnService
import com.gogodpi.app.ui.AppUpdateDialog
import com.gogodpi.app.ui.BatteryOptimizationDialog
import com.gogodpi.app.ui.CreateCustomStrategyDialog
import com.gogodpi.app.ui.DnsSelectionDialog
import com.gogodpi.app.ui.EditCustomStrategyDialog
import com.gogodpi.app.ui.Glass
import com.gogodpi.app.ui.GlassCard
import com.gogodpi.app.ui.GlassLargeTitle
import com.gogodpi.app.ui.GlassTab
import com.gogodpi.app.ui.GoGoGlassTheme
import com.gogodpi.app.ui.LiquidBackground
import com.gogodpi.app.ui.LiquidNavRail
import com.gogodpi.app.ui.LiquidTabBar
import com.gogodpi.app.ui.LivePulseDot
import com.gogodpi.app.ui.LocalUiForeground
import com.gogodpi.app.ui.MtuSelectionDialog
import com.gogodpi.app.ui.SmartOptimizationProgressDialog
import com.gogodpi.app.ui.SmartOptimizationResultDialog
import com.gogodpi.app.ui.SplitTunnelingDialog
import com.gogodpi.app.ui.SynthesizedConfigDialog
import com.gogodpi.app.ui.TargetSelectionDialog
import com.gogodpi.app.ui.ThemeSelectionDialog
import com.gogodpi.app.ui.UiBitmapCache
import com.gogodpi.app.ui.WatchdogDialog
import com.gogodpi.app.ui.rememberAppLayoutProfile
import com.gogodpi.app.ui.rememberCoreV2Telemetry
import com.gogodpi.app.ui.rememberCoreV2TelemetryHistory
import com.gogodpi.app.ui.screens.DashboardTab
import com.gogodpi.app.ui.screens.DiagnosticsTab
import com.gogodpi.app.ui.screens.ProxyType
import com.gogodpi.app.ui.screens.SettingsTab
import com.gogodpi.app.ui.screens.StrategyTab
import com.gogodpi.app.ui.screens.TelegramProxyDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_START_VPN_FROM_TILE = "com.gogodpi.app.EXTRA_START_VPN_FROM_TILE"
        const val EXTRA_AUTO_FINISH_AFTER_TILE_START = "com.gogodpi.app.EXTRA_AUTO_FINISH_AFTER_TILE_START"
    }

    private var finishAfterTileStart = false

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val shouldFinish = finishAfterTileStart
        finishAfterTileStart = false
        if (result.resultCode == Activity.RESULT_OK) {
            previousRunningModeOnSwitch = null
            settings.operationMode = pendingMode
            modeSyncTick++
            triggerService()
            if (shouldFinish) finish()
        } else {
            previousRunningModeOnSwitch?.let { prev ->
                settings.operationMode = prev
                previousRunningModeOnSwitch = null
                modeSyncTick++
            }
            vpnPermissionDeniedTick++
            Toast.makeText(this, "Разрешение на VPN необходимо для режима полной защиты", Toast.LENGTH_SHORT).show()
            if (shouldFinish) finish()
        }
    }

    private val settings by lazy { AppSettingsManager.getInstance(applicationContext) }
    private var benchmarkManagerInstance: StrategyBenchmarkManager? = null
    private val benchmarkManager: StrategyBenchmarkManager
        get() = benchmarkManagerInstance ?: StrategyBenchmarkManager(applicationContext).also {
            benchmarkManagerInstance = it
        }

    private var pendingMode: OperationMode = OperationMode.FULL_VPN
    private var previousRunningModeOnSwitch: OperationMode? = null
    private var pendingStrategyName: String = ""
    private var pendingPort: Int = 1443
    private var pendingSecret: String = AppSettingsManager.DEFAULT_MTPROTO_SECRET
    private var pendingCustomArgs: String = ""

    private var isUiForeground by mutableStateOf(true)
    private var uiTrimVersion by mutableIntStateOf(0)
    private var modeSyncTick by mutableIntStateOf(0)
    private var vpnPermissionDeniedTick by mutableIntStateOf(0)
    private var appThemeMode by mutableStateOf(AppThemeMode.STANDARD)

    override fun onStart() {
        super.onStart()
        isUiForeground = true
    }

    override fun onStop() {
        isUiForeground = false
        super.onStop()
    }

    override fun onDestroy() {
        benchmarkManagerInstance?.close()
        benchmarkManagerInstance = null
        if (isFinishing) {
            UiBitmapCache.clear()
        }
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                isUiForeground = false
                uiTrimVersion++
                UiBitmapCache.clear()
                benchmarkManagerInstance?.trimTransientCaches(
                    clearResults = level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE
                )
                if (level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) {
                    GoGoVpnService.trimLogs(maxLines = 80)
                }
                GoGoVpnService.addLog("[UI] Очистка памяти фона выполнена (level=$level)")
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                uiTrimVersion++
                benchmarkManagerInstance?.trimTransientCaches(
                    clearResults = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
                )
                GoGoVpnService.trimLogs(maxLines = 80)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        pendingMode = settings.operationMode
        pendingStrategyName = settings.selectedStrategyName
        pendingPort = settings.proxyPort
        pendingSecret = settings.secretHex
        pendingCustomArgs = settings.customArgs
        appThemeMode = settings.appThemeMode

        handleTileStartIntentIfNeeded(intent)

        setContent {
            CompositionLocalProvider(LocalUiForeground provides isUiForeground) {
                GoGoGlassTheme(themeMode = appThemeMode) {
                    MainAppScreen(
                        context = this,
                        settings = settings,
                        benchmarkManager = benchmarkManager,
                        appThemeMode = appThemeMode,
                        onThemeChanged = { newTheme ->
                            settings.appThemeMode = newTheme
                            appThemeMode = newTheme
                        },
                        uiTrimVersion = uiTrimVersion,
                        modeSyncTick = modeSyncTick,
                        vpnPermissionDeniedTick = vpnPermissionDeniedTick,
                    onToggleService = { start, mode, strategy, port, secret, args ->
                        if (start) {
                            pendingMode = mode
                            pendingStrategyName = strategy
                            pendingPort = port
                            pendingSecret = secret
                            pendingCustomArgs = args

                            // Single atomic SharedPreferences commit + offload VpnService.prepare() IPC
                            // off the render frame so TV power-on motion glides at 60fps with zero stutter.
                            lifecycleScope.launch {
                                settings.saveLaunchConfig(mode, strategy, port, secret, args)
                                if (mode == OperationMode.TELEGRAM_ONLY) {
                                    previousRunningModeOnSwitch = null
                                    modeSyncTick++
                                    delay(16)
                                    triggerService()
                                } else {
                                    val prepareIntent = withContext(Dispatchers.IO) {
                                        VpnService.prepare(this@MainActivity)
                                    }
                                    if (prepareIntent != null) {
                                        previousRunningModeOnSwitch = if (GoGoVpnService.serviceRunning.value &&
                                            GoGoVpnService.activeMode.value == OperationMode.TELEGRAM_ONLY
                                        ) {
                                            OperationMode.TELEGRAM_ONLY
                                        } else {
                                            null
                                        }
                                        vpnPermissionLauncher.launch(prepareIntent)
                                    } else {
                                        previousRunningModeOnSwitch = null
                                        modeSyncTick++
                                        triggerService()
                                    }
                                }
                            }
                        } else {
                            val intent = Intent(this, GoGoVpnService::class.java).apply {
                                action = GoGoVpnService.ACTION_STOP
                            }
                            startService(intent)
                        }
                    },
                    onHotSwitchStrategy = { strategy, args ->
                        val intent = Intent(this, GoGoVpnService::class.java).apply {
                            action = GoGoVpnService.ACTION_HOT_SWITCH
                            putExtra(GoGoVpnService.EXTRA_STRATEGY, strategy)
                            putExtra(GoGoVpnService.EXTRA_CUSTOM_ARGS, args)
                        }
                        startService(intent)
                    },
                    onRefreshWatchdog = {
                        val intent = Intent(this, GoGoVpnService::class.java).apply {
                            action = GoGoVpnService.ACTION_REFRESH_WATCHDOG
                        }
                        startService(intent)
                    },
                    onOpenTelegram = { proxyType, port, secret ->
                        openTelegram(proxyType, port, secret)
                    },
                    onCopyText = { text ->
                        copyToClipboard(text)
                    },
                    onAddQuickSettingsTile = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        { requestAddQuickSettingsTile() }
                    } else null
                )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleTileStartIntentIfNeeded(intent)
    }

    private fun handleTileStartIntentIfNeeded(launchIntent: Intent?) {
        if (launchIntent?.getBooleanExtra(EXTRA_START_VPN_FROM_TILE, false) != true) return
        val autoFinish = launchIntent.getBooleanExtra(EXTRA_AUTO_FINISH_AFTER_TILE_START, false)
        launchIntent.removeExtra(EXTRA_START_VPN_FROM_TILE)
        launchIntent.removeExtra(EXTRA_AUTO_FINISH_AFTER_TILE_START)
        if (GoGoVpnService.serviceRunning.value) {
            if (autoFinish) finish()
            return
        }

        pendingMode = settings.operationMode
        pendingStrategyName = settings.selectedStrategyName
        pendingPort = settings.proxyPort
        pendingSecret = settings.secretHex
        pendingCustomArgs = settings.customArgs

        if (pendingMode == OperationMode.TELEGRAM_ONLY) {
            triggerService()
            if (autoFinish) finish()
            return
        }

        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            finishAfterTileStart = autoFinish
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            triggerService()
            if (autoFinish) finish()
        }
    }

    private fun requestAddQuickSettingsTile() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val statusBarManager = getSystemService(StatusBarManager::class.java)
        if (statusBarManager == null) {
            Toast.makeText(this, "Добавьте плитку GoGoDPI вручную в шторке уведомлений", Toast.LENGTH_LONG).show()
            return
        }
        statusBarManager.requestAddTileService(
            ComponentName(this, GoGoQuickSettingsTileService::class.java),
            getString(R.string.app_name),
            Icon.createWithResource(this, R.drawable.ic_stat_shield),
            mainExecutor
        ) { result ->
            val msg = when (result) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                    "Плитка GoGoDPI добавлена в шторку!"
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                    "Плитка GoGoDPI уже добавлена в шторку"
                else -> null
            }
            if (msg != null) {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun triggerService() {
        val intent = Intent(this, GoGoVpnService::class.java).apply {
            action = GoGoVpnService.ACTION_START
            putExtra(GoGoVpnService.EXTRA_MODE, pendingMode.name)
            putExtra(GoGoVpnService.EXTRA_STRATEGY, pendingStrategyName)
            putExtra(GoGoVpnService.EXTRA_PORT, pendingPort)
            putExtra(GoGoVpnService.EXTRA_SECRET, pendingSecret)
            putExtra(GoGoVpnService.EXTRA_CUSTOM_ARGS, pendingCustomArgs)
        }
        startForegroundService(intent)
    }

    private fun openTelegram(
        proxyType: ProxyType,
        port: Int,
        secret: String = AppSettingsManager.DEFAULT_MTPROTO_SECRET
    ) {
        val proxyUriString = when (proxyType) {
            ProxyType.MTPROTO -> "tg://proxy?server=127.0.0.1&port=$port&secret=$secret"
            ProxyType.HTTP -> "tg://proxy?server=127.0.0.1&port=$port"
            ProxyType.SOCKS5 -> "tg://socks?server=127.0.0.1&port=$port"
        }

        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(proxyUriString)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            startActivity(intent)
            Toast.makeText(this, "Открытие Telegram…", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            try {
                val fallbackUrl = when (proxyType) {
                    ProxyType.MTPROTO -> "https://t.me/proxy?server=127.0.0.1&port=$port&secret=$secret"
                    ProxyType.HTTP -> "https://t.me/proxy?server=127.0.0.1&port=$port"
                    ProxyType.SOCKS5 -> "https://t.me/socks?server=127.0.0.1&port=$port"
                }
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)))
            } catch (ignored: Exception) {
                val textToCopy = if (proxyType == ProxyType.MTPROTO) {
                    "tg://proxy?server=127.0.0.1&port=$port&secret=$secret"
                } else {
                    "127.0.0.1:$port"
                }
                copyToClipboard(textToCopy, showToast = false)
                Toast.makeText(
                    this,
                    "Параметры скопированы ($textToCopy). Вставьте их в настройках прокси Telegram.",
                    Toast.LENGTH_LONG
                ).show()
                try {
                    val launchIntent = packageManager.getLaunchIntentForPackage("org.telegram.messenger")
                        ?: packageManager.getLaunchIntentForPackage("org.thunderdog.challegram")
                        ?: packageManager.getLaunchIntentForPackage("tw.nekomimi.nekogram")
                        ?: packageManager.getLaunchIntentForPackage("org.telegram.plus")
                    if (launchIntent != null) {
                        startActivity(launchIntent)
                    }
                } catch (ignored2: Exception) {}
            }
        }
    }

    private fun copyToClipboard(text: String, showToast: Boolean = true) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("GoGoDPI", text)
        clipboard.setPrimaryClip(clip)
        if (showToast) {
            val toastLabel = if (text.contains('\n') || text.length > 80) {
                "Диагностический отчёт скопирован в буфер"
            } else {
                "Скопировано: $text"
            }
            Toast.makeText(this, toastLabel, Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
fun MainAppScreen(
    context: Context,
    settings: AppSettingsManager,
    benchmarkManager: StrategyBenchmarkManager,
    appThemeMode: AppThemeMode = AppThemeMode.STANDARD,
    onThemeChanged: (AppThemeMode) -> Unit = {},
    uiTrimVersion: Int = 0,
    modeSyncTick: Int = 0,
    vpnPermissionDeniedTick: Int = 0,
    onToggleService: (Boolean, OperationMode, String, Int, String, String) -> Unit,
    onHotSwitchStrategy: (String, String) -> Unit,
    onRefreshWatchdog: () -> Unit,
    onOpenTelegram: (ProxyType, Int, String) -> Unit,
    onCopyText: (String) -> Unit,
    onAddQuickSettingsTile: (() -> Unit)? = null
) {
    val layout = rememberAppLayoutProfile()

    val isRunning by GoGoVpnService.serviceRunning.collectAsState()
    val isServiceConnecting by GoGoVpnService.serviceConnecting.collectAsState()
    val activeServiceMode by GoGoVpnService.activeMode.collectAsState()
    val statusText by GoGoVpnService.serviceStatus.collectAsState()
    val connectedSinceMs by GoGoVpnService.connectedSinceMs.collectAsState()
    val hasLogErrors by GoGoVpnService.hasLogErrors.collectAsState()

    // Instant Frame-0 optimistic connecting state so power-on motion starts immediately
    // with zero perceptible lag regardless of daemon / TUN / Binder startup latency.
    var optimisticConnecting by remember { mutableStateOf(false) }
    var sawServiceConnecting by remember { mutableStateOf(false) }
    LaunchedEffect(isRunning) {
        if (isRunning) {
            optimisticConnecting = false
            sawServiceConnecting = false
        }
    }
    LaunchedEffect(isServiceConnecting) {
        if (isServiceConnecting) {
            sawServiceConnecting = true
        } else if (sawServiceConnecting) {
            // Service finished connecting attempt (either succeeded or stopped cleanly)
            optimisticConnecting = false
            sawServiceConnecting = false
        }
    }
    LaunchedEffect(vpnPermissionDeniedTick) {
        if (vpnPermissionDeniedTick > 0) {
            optimisticConnecting = false
            sawServiceConnecting = false
        }
    }
    LaunchedEffect(optimisticConnecting) {
        if (optimisticConnecting) {
            delay(3500L)
            optimisticConnecting = false
            sawServiceConnecting = false
        }
    }

    val isTesting by benchmarkManager.isTesting.collectAsState()
    val isSynthesizing by benchmarkManager.isSynthesizing.collectAsState()
    val testProgress by benchmarkManager.progress.collectAsState()
    val currentStratName by benchmarkManager.currentStrategyName.collectAsState()
    val testResults by benchmarkManager.testResults.collectAsState()
    val bestStratFound by benchmarkManager.bestStrategy.collectAsState()

    var selectedStrategyName by remember { mutableStateOf(settings.selectedStrategyName) }
    var proxyPort by remember { mutableIntStateOf(settings.proxyPort) }
    var secretHex by remember { mutableStateOf(settings.secretHex) }
    var customArgs by remember { mutableStateOf(settings.customArgs) }
    var userConfigs by remember { mutableStateOf(settings.getUserStrategies()) }
    var settingsVersion by remember { mutableIntStateOf(0) }
    var selectedMode by remember(settingsVersion, modeSyncTick) { mutableStateOf(settings.operationMode) }

    val displayMode = if (isRunning) activeServiceMode else selectedMode
    val isTgOnlyUi = displayMode == OperationMode.TELEGRAM_ONLY
    val isTelegramOnlyRunning = isRunning && activeServiceMode == OperationMode.TELEGRAM_ONLY

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var lastOptSummary by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler(enabled = selectedTabIndex != 0) {
        selectedTabIndex = 0
    }

    val appTabs = remember(layout.isWide) {
        if (layout.isWide) {
            listOf(
                GlassTab("Защита", Icons.Default.Shield),
                GlassTab("Стратегии", Icons.Default.Tune),
                GlassTab("Монитор", Icons.Default.MonitorHeart),
                GlassTab("Настройки", Icons.Default.Settings)
            )
        } else {
            listOf(
                GlassTab("Защита", Icons.Default.Shield),
                GlassTab("Стратегии", Icons.Default.Tune),
                GlassTab("Настройки", Icons.Default.Settings)
            )
        }
    }

    var showTelegramProxyDialog by remember { mutableStateOf(false) }
    var showTargetDialog by remember { mutableStateOf(false) }
    var showDnsDialog by remember { mutableStateOf(false) }
    var showSplitTunnelDialog by remember { mutableStateOf(false) }
    var showWatchdogDialog by remember { mutableStateOf(false) }
    var showMtuDialog by remember { mutableStateOf(false) }
    var showBatteryDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showSynthesizedDialog by remember { mutableStateOf<CustomSynthesizedConfig?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf<UserCustomStrategy?>(null) }
    var isSmartOptimizing by remember { mutableStateOf(false) }
    var smartOptPhase by remember { mutableStateOf("") }
    var smartOptProgress by remember { mutableFloatStateOf(0f) }
    var smartOptimizationResult by remember { mutableStateOf<SmartOptimizationResult?>(null) }

    var enabledTargetCount by remember {
        mutableIntStateOf(settings.getBenchmarkTargets().count { it.isEnabled })
    }

    val appVersion = remember(context) {
        try {
            "v" + (context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "2.2.0")
        } catch (e: Exception) {
            "v2.2.0"
        }
    }

    val coroutineScope = rememberCoroutineScope()
    val railFocusRequester = remember { FocusRequester() }
    val heroFocusRequester = remember { FocusRequester() }
    val strategiesFocusRequester = remember { FocusRequester() }
    val monitorFocusRequester = remember { FocusRequester() }
    val settingsFocusRequester = remember { FocusRequester() }

    val activeTitle = remember(selectedStrategyName, userConfigs) {
        val userCfg = userConfigs.find { it.id == selectedStrategyName || it.name == selectedStrategyName }
        if (userCfg != null) {
            userCfg.name
        } else {
            val builtIn = DpiStrategy.findByNameOrAlias(selectedStrategyName)
            builtIn?.title ?: selectedStrategyName
        }
    }

    val backupTitle = remember(settingsVersion, selectedStrategyName) {
        val backupName = settings.backupStrategyName
        val resolved = DpiStrategy.findByNameOrAlias(backupName)
            ?: DpiStrategy.entries.firstOrNull { it != DpiStrategy.CUSTOM && it.name != selectedStrategyName }
            ?: DpiStrategy.TV_ULTRA
        resolved.title
    }

    LaunchedEffect(Unit) {
        if (layout.isTv) {
            kotlinx.coroutines.delay(180)
            runCatching { heroFocusRequester.requestFocus() }
            kotlinx.coroutines.delay(280)
            if (selectedTabIndex == 0) {
                runCatching { heroFocusRequester.requestFocus() }
            }
        }

        if (settings.autoConnectOnOpen && !isRunning) {
            onToggleService(true, settings.operationMode, selectedStrategyName, proxyPort, secretHex, customArgs)
        }
    }

    fun applyStrategySelection(name: String, rawArgs: String = "") {
        selectedStrategyName = name
        customArgs = rawArgs
        settings.selectedStrategyName = name
        settings.customArgs = rawArgs

        if (isRunning && activeServiceMode == OperationMode.FULL_VPN) {
            onHotSwitchStrategy(name, rawArgs)
        }
    }

    fun switchToBackupStrategy() {
        val backupName = settings.backupStrategyName
        val backupStrat = DpiStrategy.findByNameOrAlias(backupName)
            ?: DpiStrategy.entries.firstOrNull { it != DpiStrategy.CUSTOM && it.name != selectedStrategyName }
            ?: DpiStrategy.TV_ULTRA
        val prevName = selectedStrategyName
        if (prevName != backupStrat.name) {
            settings.backupStrategyName = prevName
            settingsVersion++
        }
        applyStrategySelection(backupStrat.name, backupStrat.rawArgs)
        Toast.makeText(context, "Переключено на: ${backupStrat.title}", Toast.LENGTH_SHORT).show()
    }

    val isConnecting = !isRunning && (
        isServiceConnecting ||
            optimisticConnecting ||
            statusText.contains("Подключение", ignoreCase = true)
        )
    val stateAccentTarget = Glass.stateColor(isRunning, isConnecting, isTgOnlyUi)

    fun changeOperationMode(newMode: OperationMode) {
        if (newMode == displayMode) return
        if (isRunning || isConnecting) {
            val toastText = if (newMode == OperationMode.TELEGRAM_ONLY) {
                "Переключение в режим «Только Telegram» (без VPN)…"
            } else {
                "Переключение в режим полной защиты (VPN)…"
            }
            Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
            optimisticConnecting = true
            onToggleService(true, newMode, selectedStrategyName, proxyPort, secretHex, customArgs)
        } else {
            selectedMode = newMode
            settings.operationMode = newMode
            settingsVersion++
            GoGoQuickSettingsTileService.requestTileUpdate(context)
        }
    }

    fun showTelegramOnlyBenchmarkBlockedToast() {
        Toast.makeText(
            context,
            "Тест стратегий недоступен при активном режиме «Только Telegram»",
            Toast.LENGTH_SHORT
        ).show()
    }

    fun runSmartOptimization() {
        if (isTelegramOnlyRunning) {
            showTelegramOnlyBenchmarkBlockedToast()
            return
        }
        if (isSmartOptimizing) return
        isSmartOptimizing = true
        smartOptProgress = 0f
        smartOptPhase = "Инициализация калибровки…"
        val prevDns = settings.dnsMode
        val prevMtu = settings.vpnMtu

        coroutineScope.launch {
            try {
                val res = benchmarkManager.runFullSmartOptimization(context) { phase, prog ->
                    coroutineScope.launch(kotlinx.coroutines.Dispatchers.Main.immediate) {
                        smartOptPhase = phase
                        smartOptProgress = prog
                    }
                }
                isSmartOptimizing = false
                if (res != null) {
                    selectedStrategyName = res.bestStrategy.name
                    customArgs = res.bestStrategy.rawArgs
                    settingsVersion++
                    lastOptSummary = if (res.bestStrategyPingMs > 0) {
                        "${res.workingTargetsCount}/${res.totalTargetsCount} · ${res.bestStrategyPingMs} мс"
                    } else {
                        "${res.workingTargetsCount}/${res.totalTargetsCount} OK"
                    }
                    smartOptimizationResult = res
                    if (isRunning) {
                        if (res.bestDns == prevDns && res.bestMtu == prevMtu) {
                            onHotSwitchStrategy(res.bestStrategy.name, res.bestStrategy.rawArgs)
                        } else {
                            onToggleService(
                                true,
                                OperationMode.FULL_VPN,
                                res.bestStrategy.name,
                                proxyPort,
                                secretHex,
                                res.bestStrategy.rawArgs
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                isSmartOptimizing = false
                Toast.makeText(context, "Ошибка автоподбора: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val collapsedRailSpace = if (layout.isWide) (if (layout.isTv) 72.dp else 196.dp) else 0.dp
    val overscanH = if (layout.isTv) 26.dp else 16.dp

    val screenPadding = if (layout.isWide) {
        PaddingValues(
            start = overscanH,
            end = overscanH,
            top = 14.dp,
            bottom = if (layout.isTv) 20.dp else 16.dp
        )
    } else {
        PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = 14.dp
        )
    }

    val activeScreenKey = selectedTabIndex.coerceIn(0, appTabs.lastIndex)

    val activeContentFocusRequester = when (activeScreenKey) {
        0 -> heroFocusRequester
        1 -> strategiesFocusRequester
        2 -> if (layout.isWide) monitorFocusRequester else settingsFocusRequester
        else -> settingsFocusRequester
    }

    // Lazy-mount each tab once and keep it alive in memory so switching tabs on Android TV
    // does pure GPU alpha reveal (<8ms) with zero Compose tree teardown/recreation lag.
    // On background onTrimMemory, evict off-screen tabs to release Compose & GPU memory cleanly.
    val mountedTabs = remember { mutableStateOf(setOf(0)) }
    LaunchedEffect(activeScreenKey) {
        if (activeScreenKey !in mountedTabs.value) {
            mountedTabs.value = mountedTabs.value + activeScreenKey
        }
    }
    LaunchedEffect(uiTrimVersion) {
        if (uiTrimVersion > 0) {
            mountedTabs.value = setOf(activeScreenKey)
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    fun TabSlot(tabIndex: Int, content: @Composable () -> Unit) {
        val isActive = activeScreenKey == tabIndex
        val parentForeground = LocalUiForeground.current
        if (!layout.isWide) {
            // On touch smartphones, mount strictly the active tab so hidden tabs can never
            // intercept touch hit-testing, steal focus, or waste background recompositions.
            if (isActive) {
                Box(modifier = Modifier.fillMaxSize()) {
                    content()
                }
            }
            return
        }
        if (tabIndex !in mountedTabs.value) return
        val tabAlphaState = animateFloatAsState(
            targetValue = if (isActive) 1f else 0f,
            animationSpec = tween(durationMillis = if (isActive) 110 else 60, easing = FastOutSlowInEasing),
            label = "tabAlpha$tabIndex"
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(if (isActive) 1f else 0f)
                .focusProperties {
                    canFocus = false
                    enter = { if (isActive) FocusRequester.Default else FocusRequester.Cancel }
                }
                .focusGroup()
                .graphicsLayer {
                    val a = tabAlphaState.value
                    alpha = a
                    translationX = if (isActive || a > 0.01f) 0f else 100000f
                }
        ) {
            // Propagate tab visibility into LocalUiForeground so off-screen TV tabs
            // automatically pause infinite animations, timers, telemetry polling, and log diffs!
            CompositionLocalProvider(LocalUiForeground provides (parentForeground && isActive)) {
                content()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Glass.Bg)) {
        // ── 1. Deep Obsidian + Dynamic Ambient Glow Background ──────────────
        LiquidBackground(
            accent = stateAccentTarget,
            energy = if (isRunning || isConnecting) 1f else 0.4f
        )

        // ── 2. Structured Column: Dedicated Header + Clipped Content + Dock ─
        // Physical separation + clipToBounds() guarantees scrolled lists NEVER overlap the header!
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = collapsedRailSpace)
        ) {
            // Top Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Glass.Bg.copy(alpha = 0.72f))
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = overscanH,
                            end = overscanH,
                            top = if (layout.isTv) 14.dp else 10.dp,
                            bottom = 10.dp
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!layout.isWide && activeScreenKey == 0) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_gogodpi_logo),
                                contentDescription = "GoGoDPI",
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(9.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        val headerTitle = when (activeScreenKey) {
                            0 -> if (layout.isWide) "Центр управления" else "GoGoDPI"
                            1 -> "Стратегии обхода"
                            2 -> if (layout.isWide) "Монитор" else "Настройки"
                            else -> "Настройки"
                        }
                        GlassLargeTitle(
                            text = headerTitle,
                            compact = !layout.isWide && isRunning && headerTitle.length > 12
                        )
                    }

                    Spacer(Modifier.width(8.dp))
                    TopBarStatusPill(
                        isRunning = isRunning,
                        isConnecting = isConnecting,
                        isTgOnlyUi = isTgOnlyUi,
                        connectedSinceMs = connectedSinceMs,
                        isTv = layout.isTv,
                        onClick = if (layout.isTv) null else {
                            {
                                if (activeScreenKey != 0) {
                                    selectedTabIndex = 0
                                } else {
                                    val stopping = isRunning || isConnecting
                                    optimisticConnecting = !stopping
                                    onToggleService(!stopping, displayMode, selectedStrategyName, proxyPort, secretHex, customArgs)
                                }
                            }
                        }
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.06f))
                )
            }

            // Clipped Main Content Pane
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
            ) {
                TabSlot(0) {
                    DashboardTab(
                        settings = settings,
                        settingsVersion = settingsVersion,
                        operationMode = displayMode,
                        proxyPort = proxyPort,
                        uiProfile = layout,
                        isRunning = isRunning,
                        isConnecting = isConnecting,
                        connectedSinceMs = connectedSinceMs,
                        activeTitle = activeTitle,
                        backupTitle = backupTitle,
                        isTesting = isTesting,
                        isSmartOptimizing = isSmartOptimizing,
                        testProgress = testProgress,
                        currentStratName = currentStratName,
                        lastOptSummary = lastOptSummary,
                        heroFocusRequester = heroFocusRequester,
                        railFocusRequester = if (layout.isWide) railFocusRequester else null,
                        contentPadding = screenPadding,
                        onChangeOperationMode = { changeOperationMode(it) },
                        onTogglePower = {
                            if (isRunning || isConnecting) {
                                optimisticConnecting = false
                                onToggleService(false, displayMode, selectedStrategyName, proxyPort, secretHex, customArgs)
                            } else {
                                optimisticConnecting = true
                                onToggleService(true, selectedMode, selectedStrategyName, proxyPort, secretHex, customArgs)
                            }
                        },
                        onSmartTune = { runSmartOptimization() },
                        onOpenTelegramProxy = { showTelegramProxyDialog = true },
                        onQuickConnectTelegram = { onOpenTelegram(ProxyType.MTPROTO, proxyPort, secretHex) },
                        onCopyTelegramLink = { onCopyText("tg://proxy?server=127.0.0.1&port=$proxyPort&secret=$secretHex") },
                        onOpenStrategies = { selectedTabIndex = 1 },
                        onSwitchBackup = { switchToBackupStrategy() },
                        onOpenDns = { showDnsDialog = true },
                        onOpenMtu = { showMtuDialog = true },
                        onOpenWatchdog = { showWatchdogDialog = true },
                        onOpenSplitTunnel = { showSplitTunnelDialog = true }
                    )
                }

                TabSlot(1) {
                    StrategyTab(
                        benchmarkManager = benchmarkManager,
                        uiProfile = layout,
                        selectedStrategyName = selectedStrategyName,
                        userConfigs = userConfigs,
                        enabledTargetCount = enabledTargetCount,
                        isTesting = isTesting,
                        isSynthesizing = isSynthesizing,
                        testProgress = testProgress,
                        currentStratName = currentStratName,
                        testResults = testResults,
                        bestStrategy = bestStratFound,
                        isTelegramOnlyRunning = isTelegramOnlyRunning,
                        contentPadding = screenPadding,
                        entryFocusRequester = strategiesFocusRequester,
                        railFocusRequester = if (layout.isWide) railFocusRequester else null,
                        onApplyStrategy = { name, args -> applyStrategySelection(name, args) },
                        onOpenTargetDialog = { showTargetDialog = true },
                        onCreateCustom = { showCreateDialog = true },
                        onEditCustom = { showEditDialog = it },
                        onDeleteCustom = { id ->
                            settings.deleteUserStrategy(id)
                            userConfigs = settings.getUserStrategies()
                        },
                        onSynthesizeSuccess = { showSynthesizedDialog = it },
                        onTelegramOnlyBlocked = { showTelegramOnlyBenchmarkBlockedToast() }
                    )
                }

                @Composable
                fun SettingsTabContent() {
                    SettingsTab(
                        settings = settings,
                        settingsVersion = settingsVersion,
                        operationMode = displayMode,
                        appThemeMode = appThemeMode,
                        isRunning = isRunning,
                        isTelegramOnly = isTgOnlyUi,
                        hasLogErrors = hasLogErrors,
                        uiProfile = layout,
                        appVersion = appVersion,
                        contentPadding = screenPadding,
                        entryFocusRequester = settingsFocusRequester,
                        railFocusRequester = if (layout.isWide) railFocusRequester else null,
                        onChangeOperationMode = { changeOperationMode(it) },
                        onOpenTheme = { showThemeDialog = true },
                        onBypassLanChanged = {
                            settingsVersion++
                            if (isRunning && activeServiceMode == OperationMode.FULL_VPN) {
                                onToggleService(true, OperationMode.FULL_VPN, selectedStrategyName, proxyPort, secretHex, customArgs)
                            }
                        },
                        onYoutubeWsChanged = {
                            settingsVersion++
                            if (isRunning && activeServiceMode == OperationMode.FULL_VPN) {
                                onHotSwitchStrategy(selectedStrategyName, customArgs)
                            }
                        },
                        onOpenDns = { showDnsDialog = true },
                        onOpenSplitTunnel = { showSplitTunnelDialog = true },
                        onOpenWatchdog = { showWatchdogDialog = true },
                        onOpenMtu = { showMtuDialog = true },
                        onOpenBattery = { showBatteryDialog = true },
                        onOpenTelegramProxy = { showTelegramProxyDialog = true },
                        onCopyReport = { onCopyText(GoGoVpnService.getAllLogsText()) },
                        onClearLogs = { GoGoVpnService.clearLogs() },
                        onAddQuickSettingsTile = onAddQuickSettingsTile,
                        onCheckUpdates = { showUpdateDialog = true }
                    )
                }

                if (layout.isWide) {
                    TabSlot(2) {
                        val tabVisible = LocalUiForeground.current
                        val logs = if (tabVisible) {
                            GoGoVpnService.logFlow.collectAsState().value
                        } else {
                            emptyList()
                        }
                        val diagTelemetry by rememberCoreV2Telemetry(isRunning = isRunning)
                        val diagHistory by rememberCoreV2TelemetryHistory(isRunning = isRunning)
                        val dnsShort = remember(settingsVersion) { settings.dnsMode.shortTitle }
                        val mtuShort = remember(settingsVersion) { "${settings.vpnMtu} B" }
                        DiagnosticsTab(
                            logs = logs,
                            telemetry = diagTelemetry,
                            history = diagHistory,
                            isRunning = isRunning,
                            isTelegramOnly = isTgOnlyUi,
                            activeStrategyTitle = activeTitle,
                            dnsLabel = dnsShort,
                            mtuLabel = mtuShort,
                            proxyPort = proxyPort,
                            uiProfile = layout,
                            contentPadding = screenPadding,
                            embedded = false,
                            entryFocusRequester = monitorFocusRequester,
                            railFocusRequester = railFocusRequester,
                            onCopyReport = { onCopyText(GoGoVpnService.getAllLogsText()) },
                            onClearLogs = { GoGoVpnService.clearLogs() }
                        )
                    }
                    TabSlot(3) {
                        SettingsTabContent()
                    }
                } else {
                    TabSlot(2) {
                        SettingsTabContent()
                    }
                }
            }

            // Smartphone Floating Deep Obsidian Bottom Dock
            if (!layout.isWide) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    LiquidTabBar(
                        tabs = appTabs,
                        selectedIndex = activeScreenKey,
                        onSelect = { selectedTabIndex = it },
                        hasLogErrors = hasLogErrors,
                        modifier = Modifier
                            .widthIn(max = 440.dp)
                            .fillMaxWidth()
                    )
                }
            }
        }

        // ── 3. Android TV / Tablet: Auto-Expand Deep Obsidian Left Rail ─────
        if (layout.isWide) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .zIndex(5f)
            ) {
                LiquidNavRail(
                    tabs = appTabs,
                    selectedIndex = activeScreenKey,
                    onSelect = { selectedTabIndex = it },
                    isTv = layout.isTv,
                    hasLogErrors = hasLogErrors,
                    isRunning = isRunning,
                    isConnecting = isConnecting,
                    isTelegramOnly = isTgOnlyUi,
                    appVersion = appVersion,
                    errorTabIndex = 2,
                    railFocusRequester = railFocusRequester,
                    contentFocusRequester = activeContentFocusRequester
                )
            }
        }

        // ── 4. Adaptive Liquid Glass Modal Sheets ───────────────────────────
        if (showTelegramProxyDialog) {
            TelegramProxyDialog(
                isServiceRunning = isRunning,
                isTelegramOnlyMode = isTgOnlyUi,
                mtprotoPort = proxyPort,
                httpPort = settings.httpProxyPort,
                socksPort = settings.socksProxyPort,
                secretHex = secretHex,
                onDismiss = { showTelegramProxyDialog = false },
                onOpenTelegram = { type, port, secret ->
                    onOpenTelegram(type, port, secret)
                },
                onCopyText = { onCopyText(it) }
            )
        }

        if (showTargetDialog) {
            TargetSelectionDialog(
                settings = settings,
                onDismiss = { showTargetDialog = false },
                onTargetsUpdated = {
                    enabledTargetCount = settings.getBenchmarkTargets().count { it.isEnabled }
                }
            )
        }

        if (showDnsDialog) {
            DnsSelectionDialog(
                settings = settings,
                onDismiss = { showDnsDialog = false },
                onDnsChanged = {
                    settingsVersion++
                    if (isRunning) {
                        onToggleService(true, activeServiceMode, selectedStrategyName, proxyPort, secretHex, customArgs)
                    }
                }
            )
        }

        if (showSplitTunnelDialog) {
            SplitTunnelingDialog(
                context = context,
                settings = settings,
                onDismiss = { showSplitTunnelDialog = false },
                onAppsUpdated = {
                    settingsVersion++
                    if (isRunning && activeServiceMode == OperationMode.FULL_VPN) {
                        onToggleService(true, OperationMode.FULL_VPN, selectedStrategyName, proxyPort, secretHex, customArgs)
                    }
                }
            )
        }

        if (showWatchdogDialog) {
            WatchdogDialog(
                settings = settings,
                onDismiss = { showWatchdogDialog = false },
                onWatchdogChanged = {
                    settingsVersion++
                    if (isRunning) {
                        onRefreshWatchdog()
                    }
                }
            )
        }

        if (showMtuDialog) {
            MtuSelectionDialog(
                settings = settings,
                onDismiss = { showMtuDialog = false },
                onMtuChanged = {
                    settingsVersion++
                    if (isRunning && activeServiceMode == OperationMode.FULL_VPN) {
                        onToggleService(true, OperationMode.FULL_VPN, selectedStrategyName, proxyPort, secretHex, customArgs)
                    }
                }
            )
        }

        if (showBatteryDialog) {
            BatteryOptimizationDialog(
                context = context,
                settings = settings,
                onDismiss = {
                    showBatteryDialog = false
                    settingsVersion++
                }
            )
        }

        if (showUpdateDialog) {
            AppUpdateDialog(
                context = context,
                onDismiss = { showUpdateDialog = false }
            )
        }

        if (showThemeDialog) {
            ThemeSelectionDialog(
                settings = settings,
                currentTheme = appThemeMode,
                onDismiss = { showThemeDialog = false },
                onThemeSelected = { newTheme ->
                    onThemeChanged(newTheme)
                    settingsVersion++
                }
            )
        }

        showSynthesizedDialog?.let { synth ->
            SynthesizedConfigDialog(
                config = synth,
                onDismiss = { showSynthesizedDialog = null },
                onApply = {
                    val synthName = "Синтез-${System.currentTimeMillis() % 1000}"
                    settings.saveUserStrategy(
                        UserCustomStrategy(
                            name = synthName,
                            description = synth.description,
                            rawArgs = synth.rawArgs,
                            workingEndpoints = synth.workingEndpoints,
                            totalEndpoints = synth.totalEndpoints,
                            latencyMs = synth.latencyMs
                        )
                    )
                    userConfigs = settings.getUserStrategies()
                    applyStrategySelection(synthName, synth.rawArgs)
                    showSynthesizedDialog = null
                }
            )
        }

        if (showCreateDialog) {
            CreateCustomStrategyDialog(
                onDismiss = { showCreateDialog = false },
                onSave = { name, desc, args ->
                    val custom = UserCustomStrategy(name = name, description = desc, rawArgs = args)
                    settings.saveUserStrategy(custom)
                    userConfigs = settings.getUserStrategies()
                    showCreateDialog = false
                    applyStrategySelection(name, args)
                }
            )
        }

        showEditDialog?.let { editStrat ->
            EditCustomStrategyDialog(
                strategy = editStrat,
                onDismiss = { showEditDialog = null },
                onSave = { name, desc, args ->
                    val updated = editStrat.copy(name = name, description = desc, rawArgs = args)
                    settings.saveUserStrategy(updated)
                    userConfigs = settings.getUserStrategies()
                    showEditDialog = null
                    if (selectedStrategyName == editStrat.name || selectedStrategyName == editStrat.id) {
                        applyStrategySelection(name, args)
                    }
                }
            )
        }

        if (isSmartOptimizing) {
            SmartOptimizationProgressDialog(
                phaseText = smartOptPhase,
                progress = smartOptProgress,
                onCancel = {
                    isSmartOptimizing = false
                    benchmarkManager.stopTesting()
                }
            )
        }

        smartOptimizationResult?.let { res ->
            SmartOptimizationResultDialog(
                result = res,
                onApplyAndDismiss = {
                    smartOptimizationResult = null
                }
            )
        }
    }
}

@Composable
private fun TopBarStatusPill(
    isRunning: Boolean,
    isConnecting: Boolean,
    isTgOnlyUi: Boolean,
    connectedSinceMs: Long?,
    isTv: Boolean,
    onClick: (() -> Unit)?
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

    val statusTint by animateColorAsState(
        targetValue = when {
            isConnecting -> Glass.Orange.copy(alpha = 0.16f)
            isRunning && isTgOnlyUi -> Glass.Telegram.copy(alpha = 0.18f)
            isRunning -> Glass.Green.copy(alpha = 0.16f)
            else -> Color.White.copy(alpha = 0.05f)
        },
        animationSpec = tween(250),
        label = "statusPillTint"
    )
    val accentColor = when {
        isConnecting -> Glass.Orange
        isRunning && isTgOnlyUi -> Glass.Telegram
        isRunning -> Glass.Green
        else -> Glass.Secondary
    }
    val showTimer = isRunning && connectedSinceMs != null

    GlassCard(
        modifier = Modifier.focusProperties { canFocus = !isTv },
        onClick = onClick,
        shape = CircleShape,
        tint = statusTint,
        contentPadding = PaddingValues(horizontal = if (showTimer) 11.dp else 12.dp, vertical = 7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LivePulseDot(
                isActive = isRunning,
                isConnecting = isConnecting,
                activeColor = if (isTgOnlyUi) Glass.Telegram else Glass.Green
            )
            Spacer(Modifier.width(6.dp))
            if (showTimer) {
                Text(
                    text = formatCompactTopUptime(uptimeSec),
                    color = accentColor,
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    style = Glass.CompactTextStyle
                )
                Text(
                    text = " · ",
                    color = accentColor.copy(alpha = 0.65f),
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    style = Glass.CompactTextStyle
                )
            }
            val label = when {
                isConnecting -> "Подключение"
                isRunning && isTgOnlyUi -> "TG-прокси"
                isRunning -> "Защищено"
                else -> "Выкл"
            }
            AnimatedContent(
                targetState = label,
                transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(120))) },
                label = "statusPillText"
            ) { txt ->
                Text(
                    text = txt,
                    color = accentColor,
                    fontSize = if (showTimer) 11.5.sp else 12.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    style = Glass.CompactTextStyle
                )
            }
        }
    }
}

private fun formatCompactTopUptime(sec: Long): String {
    val h = sec / 3600L
    val m = (sec % 3600L) / 60L
    val s = sec % 60L
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}
