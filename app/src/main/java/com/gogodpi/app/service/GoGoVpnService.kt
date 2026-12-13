package com.gogodpi.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.gogodpi.app.MainActivity
import com.gogodpi.app.R
import com.gogodpi.app.daemon.NativeProcessManager
import com.gogodpi.app.model.AppSettingsManager
import com.gogodpi.app.model.DpiStrategy
import com.gogodpi.app.model.NetworkRoutePlanner
import com.gogodpi.app.model.OperationMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class GoGoVpnService : VpnService() {

    companion object {
        private const val TAG = "GoGoVpnService"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "gogodpi_vpn_channel"
        private const val MAX_LOG_LINES = 350
        private const val TUN_IPV4_ADDRESS = "198.18.0.2"

        const val ACTION_START = "com.gogodpi.app.START"
        const val ACTION_STOP = "com.gogodpi.app.STOP"
        const val ACTION_HOT_SWITCH = "com.gogodpi.app.HOT_SWITCH"
        const val ACTION_REFRESH_WATCHDOG = "com.gogodpi.app.REFRESH_WATCHDOG"

        const val EXTRA_STRATEGY = "EXTRA_STRATEGY"
        const val EXTRA_PORT = "EXTRA_PORT"
        const val EXTRA_SECRET = "EXTRA_SECRET"
        const val EXTRA_CUSTOM_ARGS = "EXTRA_CUSTOM_ARGS"
        const val EXTRA_MODE = "EXTRA_MODE"

        fun buildStartIntent(
            context: Context,
            settings: AppSettingsManager,
            modeOverride: OperationMode? = null
        ): Intent {
            val targetMode = modeOverride ?: settings.operationMode
            return Intent(context, GoGoVpnService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MODE, targetMode.name)
                putExtra(EXTRA_STRATEGY, settings.selectedStrategyName)
                putExtra(EXTRA_PORT, settings.proxyPort)
                putExtra(EXTRA_SECRET, settings.secretHex)
                putExtra(EXTRA_CUSTOM_ARGS, settings.customArgs)
            }
        }

        private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
        private val fullDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        private val _serviceRunning = MutableStateFlow(false)
        val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

        private val _serviceConnecting = MutableStateFlow(false)
        val serviceConnecting: StateFlow<Boolean> = _serviceConnecting.asStateFlow()

        private val _activeMode = MutableStateFlow(OperationMode.FULL_VPN)
        val activeMode: StateFlow<OperationMode> = _activeMode.asStateFlow()

        private val _serviceStatus = MutableStateFlow("Disconnected")
        val serviceStatus: StateFlow<String> = _serviceStatus.asStateFlow()

        private val _connectedSinceMs = MutableStateFlow<Long?>(null)
        val connectedSinceMs: StateFlow<Long?> = _connectedSinceMs.asStateFlow()

        private val _logFlow = MutableStateFlow<List<String>>(emptyList())
        val logFlow: StateFlow<List<String>> = _logFlow.asStateFlow()

        private val logLock = Any()
        private val logBuffer = ArrayDeque<String>(MAX_LOG_LINES)

        private val _hasLogErrors = MutableStateFlow(false)
        val hasLogErrors: StateFlow<Boolean> = _hasLogErrors.asStateFlow()

        @Volatile
        private var activeStrategyName: String = "None"

        @Volatile
        private var activeCustomArgs: String = ""

        fun addLog(line: String) {
            val timestamp = LocalTime.now().format(timeFormatter)
            val formatted = "[$timestamp] $line"
            Log.i("GoGoDPI", formatted)
            if (!_hasLogErrors.value &&
                (line.contains("ERROR", ignoreCase = true) || line.contains("FAIL", ignoreCase = true) || line.contains("⛔"))
            ) {
                _hasLogErrors.value = true
            }
            val snapshot = synchronized(logLock) {
                if (logBuffer.size >= MAX_LOG_LINES) {
                    logBuffer.removeFirst()
                }
                logBuffer.addLast(formatted)
                ArrayList(logBuffer)
            }
            _logFlow.value = snapshot
        }

        fun clearLogs() {
            synchronized(logLock) {
                logBuffer.clear()
            }
            _logFlow.value = emptyList()
            _hasLogErrors.value = false
        }

        fun trimLogs(maxLines: Int = 80) {
            val cap = maxLines.coerceAtLeast(10)
            val snapshot = synchronized(logLock) {
                while (logBuffer.size > cap) {
                    logBuffer.removeFirst()
                }
                ArrayList(logBuffer)
            }
            _logFlow.value = snapshot
        }

        fun getAllLogsText(): String {
            val now = LocalDateTime.now().format(fullDateFormatter)
            val isEmulator = Build.FINGERPRINT.startsWith("generic") ||
                Build.MODEL.contains("google_sdk") ||
                Build.MODEL.contains("Emulator") ||
                Build.HARDWARE.contains("goldfish") ||
                Build.HARDWARE.contains("ranchu") ||
                Build.PRODUCT.contains("sdk")

            val lines = synchronized(logLock) { ArrayList(logBuffer) }
            return buildString {
                appendLine("==================================================")
                appendLine("           GOGODPI UNIVERSAL DIAGNOSTIC LOG       ")
                appendLine("==================================================")
                appendLine("Generated At: $now")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
                appendLine("Android OS: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
                appendLine("Is Emulator: $isEmulator")
                appendLine("Operation Mode: ${_activeMode.value.name}")
                appendLine("VPN Status: ${_serviceStatus.value}")
                appendLine("Active Strategy: $activeStrategyName")
                if (activeCustomArgs.isNotBlank()) {
                    appendLine("Strategy Args: $activeCustomArgs")
                }
                appendLine("Total Log Lines: ${lines.size}")
                appendLine("--------------------------------------------------")
                appendLine("LOG TRACE:")
                for (line in lines) {
                    appendLine(line)
                }
                appendLine("==================================================")
                appendLine("END OF DIAGNOSTIC LOG")
            }
        }
    }

    private var vpnInterface: ParcelFileDescriptor? = null
    private var vpnJob: Job? = null
    private var teardownJob: Job? = null
    private var watchdogJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var processManager: NativeProcessManager
    private lateinit var settings: AppSettingsManager
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var currentActiveStrategy: String? = null
    private var lastTransportSignature: String = ""

    override fun onCreate() {
        super.onCreate()
        processManager = NativeProcessManager.getInstance(applicationContext)
        settings = AppSettingsManager.getInstance(applicationContext)
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpn()
                return START_NOT_STICKY
            }

            ACTION_HOT_SWITCH -> {
                if (_serviceRunning.value) {
                    if (_activeMode.value == OperationMode.TELEGRAM_ONLY) {
                        addLog("[TG-PROXY] Смена DPI-стратегии пропущена (активен режим без VPN)")
                        return START_STICKY
                    }
                    val strategyName = intent.getStringExtra(EXTRA_STRATEGY) ?: settings.selectedStrategyName
                    val customArgs = intent.getStringExtra(EXTRA_CUSTOM_ARGS) ?: settings.customArgs
                    val (displayTitle, argsToUse) = settings.resolveStrategy(strategyName, customArgs)
                    currentActiveStrategy = strategyName
                    activeStrategyName = strategyName
                    activeCustomArgs = argsToUse

                    scope.launch {
                        val switched = hotSwitchStrategy(strategyName, argsToUse)
                        if (switched) {
                            addLog("[VPN] Мгновенная смена стратегии без разрыва туннеля -> $displayTitle")
                            updateNotification("GoGoDPI: $displayTitle")
                            GoGoQuickSettingsTileService.requestTileUpdate(applicationContext)
                        } else {
                            addLog("[VPN] Перезапуск демона для применения стратегии: $displayTitle")
                            stopVpnInternal()
                            delay(200)
                            startServiceInMode(OperationMode.FULL_VPN, strategyName, settings.proxyPort, settings.secretHex, argsToUse)
                        }
                    }
                }
                return START_STICKY
            }

            ACTION_REFRESH_WATCHDOG -> {
                if (_serviceRunning.value) {
                    if (_activeMode.value == OperationMode.TELEGRAM_ONLY) {
                        startTelegramOnlyWatchdog(settings.proxyPort, settings.secretHex)
                    } else {
                        startWatchdog(settings)
                    }
                }
                return START_STICKY
            }

            ACTION_START -> {
                val requestedMode = OperationMode.fromName(
                    intent.getStringExtra(EXTRA_MODE) ?: settings.operationMode.name
                )
                val strategyName = intent.getStringExtra(EXTRA_STRATEGY) ?: settings.selectedStrategyName
                val port = intent.getIntExtra(EXTRA_PORT, settings.proxyPort)
                val secret = intent.getStringExtra(EXTRA_SECRET) ?: settings.secretHex
                val customArgs = intent.getStringExtra(EXTRA_CUSTOM_ARGS) ?: settings.customArgs

                if (_serviceRunning.value || _serviceConnecting.value) {
                    val switchLabel = if (requestedMode == OperationMode.TELEGRAM_ONLY) "Только Telegram" else strategyName
                    _serviceConnecting.value = true
                    _serviceRunning.value = false
                    _activeMode.value = requestedMode
                    _serviceStatus.value = getString(R.string.status_connecting)
                    scope.launch {
                        addLog("[SERVICE] Обновление параметров службы ($switchLabel)...")
                        stopVpnInternal()
                        delay(200)
                        startServiceInMode(requestedMode, strategyName, port, secret, customArgs)
                    }
                } else {
                    startServiceInMode(requestedMode, strategyName, port, secret, customArgs)
                }
            }
        }

        return START_STICKY
    }

    private fun collectActiveLocalSubnets(): List<String> {
        val cm = connectivityManager ?: return emptyList()
        val subnets = mutableListOf<String>()
        try {
            val activeNet = cm.activeNetwork
            val networks = listOfNotNull(activeNet)
            for (net in networks) {
                val caps = cm.getNetworkCapabilities(net)
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    continue
                }
                val props = cm.getLinkProperties(net) ?: continue
                for (linkAddr in props.linkAddresses) {
                    val cidr = NetworkRoutePlanner.formatInterfaceSubnetCidr(linkAddr.address, linkAddr.prefixLength)
                    if (cidr != null) {
                        subnets.add(cidr)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Cannot inspect active LinkProperties: ${e.message}")
        }
        return subnets.distinct()
    }

    private fun startServiceInMode(
        mode: OperationMode,
        strategyName: String,
        port: Int,
        secret: String,
        customArgs: String
    ) {
        _activeMode.value = mode
        if (mode == OperationMode.TELEGRAM_ONLY) {
            startTelegramOnlyProxy(port, secret)
        } else {
            startVpn(strategyName, port, secret, customArgs)
        }
    }

    private fun startTelegramOnlyProxy(port: Int, secret: String) {
        currentActiveStrategy = "TELEGRAM_ONLY"
        activeStrategyName = "TELEGRAM_ONLY"
        activeCustomArgs = ""

        val notification = buildNotification(getString(R.string.status_connecting))
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        _serviceConnecting.value = true
        _serviceRunning.value = false
        _serviceStatus.value = getString(R.string.status_connecting)

        vpnJob = scope.launch {
            try {
                GoGoQuickSettingsTileService.requestTileUpdate(applicationContext)
                addLog("[TG-PROXY] Запуск автономного MTProto WebSocket-прокси (порт $port, без VPN)...")
                teardownJob?.join()
                teardownJob = null

                // Ensure no leftover TUN descriptor or network callback stays open if switching from Full VPN.
                unregisterNetworkListener()
                synchronized(this@GoGoVpnService) {
                    try {
                        vpnInterface?.close()
                    } catch (ignored: Exception) {
                    } finally {
                        vpnInterface = null
                    }
                }

                val dnsMode = settings.dnsMode
                val execPath = processManager.getExecutablePath()
                val proxyStarted = processManager.start(
                    executablePath = execPath,
                    port = port,
                    secret = secret,
                    dnsIp = dnsMode.primaryIp,
                    tgOnly = true,
                    onLog = { line -> addLog("[DAEMON] $line") }
                )

                if (!proxyStarted) {
                    addLog("[TG-PROXY] Ошибка запуска MTProto-демона на порту $port")
                    stopVpn()
                    return@launch
                }

                if (_connectedSinceMs.value == null) {
                    _connectedSinceMs.value = System.currentTimeMillis()
                }
                _serviceConnecting.value = false
                _serviceRunning.value = true
                _serviceStatus.value = getString(R.string.status_tg_connected)
                updateNotification("127.0.0.1:$port · без VPN")
                GoGoQuickSettingsTileService.requestTileUpdate(applicationContext)
                addLog("[TG-PROXY] MTProto WebSocket-прокси активен на 127.0.0.1:$port (без VPN-туннеля)")

                startTelegramOnlyWatchdog(port, secret)
            } catch (e: Exception) {
                Log.e(TAG, "Telegram-only proxy startup error: ${e.message}", e)
                addLog("[TG-PROXY] Ошибка запуска: ${e.message}")
                stopVpn()
            }
        }
    }

    private fun startVpn(
        strategyName: String,
        port: Int,
        secret: String,
        customArgs: String
    ) {
        currentActiveStrategy = strategyName
        activeStrategyName = strategyName

        val notification = buildNotification(getString(R.string.status_connecting))
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        _serviceConnecting.value = true
        _serviceRunning.value = false
        _serviceStatus.value = getString(R.string.status_connecting)

        vpnJob = scope.launch {
            try {
                val (displayTitle, argsToUse) = settings.resolveStrategy(strategyName, customArgs)
                activeCustomArgs = argsToUse
                GoGoQuickSettingsTileService.requestTileUpdate(applicationContext)
                addLog("[VPN] Запуск ядра GoGoDPI ($displayTitle)...")
                teardownJob?.join()
                teardownJob = null
                registerNetworkListener()

                val dnsMode = settings.dnsMode
                val execPath = processManager.getExecutablePath()
                val ytwsFlag = if (settings.youtubeWsEnabled) 1 else 0
                val proxyStarted = processManager.start(
                    executablePath = execPath,
                    port = port,
                    socksPort = settings.socksProxyPort,
                    httpPort = settings.httpProxyPort,
                    strategy = strategyName,
                    secret = secret,
                    dpiArgs = argsToUse,
                    dnsIp = dnsMode.primaryIp,
                    mtu = settings.vpnMtu,
                    youtubeWs = ytwsFlag,
                    onLog = { line -> addLog("[DAEMON] $line") }
                )

                if (proxyStarted) {
                    addLog("[VPN] Прокси активны: MTProto=127.0.0.1:$port, HTTP=127.0.0.1:${settings.httpProxyPort}, SOCKS5=127.0.0.1:${settings.socksProxyPort}")
                } else {
                    addLog("[VPN] Предупреждение инициализации прокси; продолжаем поднятие TUN")
                }

                val builder = Builder()
                    .setSession(getString(R.string.app_name))
                    .setMtu(settings.vpnMtu)
                    .addAddress(TUN_IPV4_ADDRESS, 32)
                    .allowBypass()

                builder.addDnsServer(dnsMode.primaryIp)
                builder.addDnsServer(dnsMode.secondaryIp)
                addLog("[VPN] DNS: ${dnsMode.title} (${dnsMode.primaryIp})")
                addLog("[VPN] MTU: ${settings.vpnMtu} байт (TCP MSS clamping активен)")

                builder.addDisallowedApplication(packageName)

                val splitMode = settings.splitTunnelingMode
                val splitApps = settings.getSplitTunnelingApps()
                if (splitMode == "INCLUDE_ONLY" && splitApps.isNotEmpty()) {
                    addLog("[VPN] Раздельное туннелирование: только выбранные (${splitApps.size})")
                    for (pkg in splitApps) {
                        if (pkg != packageName) {
                            try {
                                builder.addAllowedApplication(pkg)
                            } catch (e: Exception) {
                                Log.w(TAG, "Cannot allow app $pkg: ${e.message}")
                            }
                        }
                    }
                } else if (splitMode == "EXCLUDE_SELECTED" && splitApps.isNotEmpty()) {
                    addLog("[VPN] Раздельное туннелирование: исключено приложений (${splitApps.size})")
                    for (pkg in splitApps) {
                        if (pkg != packageName) {
                            try {
                                builder.addDisallowedApplication(pkg)
                            } catch (e: Exception) {
                                Log.w(TAG, "Cannot disallow app $pkg: ${e.message}")
                            }
                        }
                    }
                } else {
                    addLog("[VPN] Режим туннеля: весь интернет-трафик")
                }

                val extraLocalSubnets = if (settings.bypassLan) collectActiveLocalSubnets() else emptyList()
                val routes = NetworkRoutePlanner.planIpv4Routes(
                    bypassLan = settings.bypassLan,
                    extraExcludedSubnets = extraLocalSubnets,
                    dnsIpsToEnsure = listOf(dnsMode.primaryIp, dnsMode.secondaryIp)
                )
                for (r in routes) {
                    try {
                        builder.addRoute(r.address, r.prefixLength)
                    } catch (e: Exception) {
                        Log.w(TAG, "Skipped route ${r.address}/${r.prefixLength}: ${e.message}")
                    }
                }

                if (settings.bypassLan) {
                    val localNote = if (extraLocalSubnets.isNotEmpty()) " + ${extraLocalSubnets.joinToString(", ")}" else ""
                    addLog("[VPN] Локальная сеть (LAN Bypass): активна (${routes.size} публичных маршрутов$localNote)")
                } else {
                    addLog("[VPN] Локальная сеть (LAN Bypass): выкл (весь трафик 0.0.0.0/0)")
                }

                synchronized(this@GoGoVpnService) {
                    vpnInterface?.close()
                    vpnInterface = builder.establish()
                }

                val pfd = vpnInterface
                if (pfd == null) {
                    addLog("[VPN] Не удалось создать TUN-интерфейс (разрешение отозвано или конфликт VPN)")
                    stopVpn()
                    return@launch
                }

                addLog("[VPN] TUN интерфейс создан (FD=${pfd.fd}), подключение к tun2socks...")

                val fdSent = processManager.sendTunFd(pfd.fileDescriptor)
                if (fdSent) {
                    addLog("[VPN] TUN успешно подключен к движку обхода DPI ($displayTitle)")
                } else {
                    addLog("[VPN] Примечание: прямое подключение tun2socks")
                }

                if (_connectedSinceMs.value == null) {
                    _connectedSinceMs.value = System.currentTimeMillis()
                }
                _serviceConnecting.value = false
                _serviceRunning.value = true
                _serviceStatus.value = getString(R.string.status_connected)
                updateNotification("GoGoDPI: $displayTitle")
                GoGoQuickSettingsTileService.requestTileUpdate(applicationContext)

                startWatchdog(settings)
            } catch (e: Exception) {
                Log.e(TAG, "VPN startup error: ${e.message}", e)
                addLog("[VPN] Ошибка запуска: ${e.message}")
                stopVpn()
            }
        }
    }

    private fun registerNetworkListener() {
        if (networkCallback != null) return
        val cm = connectivityManager ?: return
        lastTransportSignature = ""

        try {
            cm.activeNetwork?.let { setUnderlyingNetworks(arrayOf(it)) }
        } catch (ignored: Exception) {}

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                super.onAvailable(network)
                addLog("[NET] Активная сеть доступна, обновление маршрутов")
                try {
                    setUnderlyingNetworks(arrayOf(network))
                } catch (e: Exception) {
                    Log.w(TAG, "Error updating underlying networks: ${e.message}")
                }
            }

            override fun onLost(network: Network) {
                super.onLost(network)
                addLog("[NET] Потеря текущего интерфейса, переключение маршрутов")
                try {
                    setUnderlyingNetworks(null)
                } catch (e: Exception) {
                    Log.w(TAG, "Error clearing underlying networks: ${e.message}")
                }
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                super.onCapabilitiesChanged(network, networkCapabilities)
                val isWifi = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                val isCellular = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                val isEthernet = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                val sig = "WiFi=$isWifi,Cellular=$isCellular,Ethernet=$isEthernet"
                if (sig != lastTransportSignature) {
                    lastTransportSignature = sig
                    addLog("[NET] Транспорт сети: $sig")
                }
            }
        }
        networkCallback = cb

        try {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, cb)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register network callback: ${e.message}")
        }
    }

    private fun unregisterNetworkListener() {
        networkCallback?.let {
            try {
                connectivityManager?.unregisterNetworkCallback(it)
            } catch (e: Exception) {
                Log.w(TAG, "Error unregistering network callback: ${e.message}")
            }
            networkCallback = null
        }
    }

    private suspend fun stopVpnInternal() {
        watchdogJob?.cancel()
        watchdogJob = null

        vpnJob?.cancel()
        vpnJob = null

        unregisterNetworkListener()
        val isTgOnly = _activeMode.value == OperationMode.TELEGRAM_ONLY
        processManager.stop(settings.proxyPort, settings.socksProxyPort, settings.httpProxyPort, tgOnly = isTgOnly)

        synchronized(this) {
            try {
                vpnInterface?.close()
            } catch (e: Exception) {
                Log.w(TAG, "Error closing VPN descriptor: ${e.message}")
            } finally {
                vpnInterface = null
            }
        }
    }

    private fun stopVpn() {
        val wasTgOnly = _activeMode.value == OperationMode.TELEGRAM_ONLY
        _serviceConnecting.value = false
        _serviceRunning.value = false
        _connectedSinceMs.value = null
        _serviceStatus.value = getString(R.string.status_disconnected)
        activeStrategyName = "None (Disconnected)"
        activeCustomArgs = ""

        unregisterNetworkListener()
        watchdogJob?.cancel()
        watchdogJob = null
        vpnJob?.cancel()
        vpnJob = null

        teardownJob = scope.launch {
            GoGoQuickSettingsTileService.requestTileUpdate(applicationContext)
            addLog(
                if (wasTgOnly) "[TG-PROXY] Остановка Telegram-прокси и освобождение порта..."
                else "[VPN] Остановка сервиса и освобождение сокетов..."
            )
            processManager.stop(settings.proxyPort, settings.socksProxyPort, settings.httpProxyPort, tgOnly = wasTgOnly)

            synchronized(this@GoGoVpnService) {
                try {
                    vpnInterface?.close()
                } catch (e: Exception) {
                    Log.w(TAG, "Error closing VPN descriptor: ${e.message}")
                } finally {
                    vpnInterface = null
                }
            }

            addLog("[VPN] Сервис остановлен. Все порты и дескрипторы освобождены.")
            if (!_serviceRunning.value && !_serviceConnecting.value) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    override fun onDestroy() {
        val wasTgOnly = _activeMode.value == OperationMode.TELEGRAM_ONLY
        val wasRunning = _serviceRunning.value || _serviceConnecting.value
        _serviceConnecting.value = false
        _serviceRunning.value = false
        _connectedSinceMs.value = null
        _serviceStatus.value = getString(R.string.status_disconnected)
        activeStrategyName = "None (Disconnected)"
        activeCustomArgs = ""

        watchdogJob?.cancel()
        watchdogJob = null
        vpnJob?.cancel()
        vpnJob = null
        teardownJob?.cancel()
        teardownJob = null

        unregisterNetworkListener()
        synchronized(this) {
            try {
                vpnInterface?.close()
            } catch (ignored: Exception) {
            } finally {
                vpnInterface = null
            }
        }
        if (wasRunning || processManager.isRunning()) {
            processManager.stopSync(
                port = settings.proxyPort,
                socksPort = settings.socksProxyPort,
                httpPort = settings.httpProxyPort,
                tgOnly = wasTgOnly
            )
            addLog("[VPN] Сервис остановлен при уничтожении. Все порты освобождены.")
        }
        GoGoQuickSettingsTileService.requestTileUpdate(applicationContext)
        scope.cancel()
        super.onDestroy()
    }

    override fun onRevoke() {
        if (_activeMode.value == OperationMode.TELEGRAM_ONLY && vpnInterface == null) {
            addLog("[TG-PROXY] Системное событие onRevoke проигнорировано (режим без VPN)")
            return
        }
        addLog("[VPN] Разрешение VPN отозвано системой")
        stopVpn()
        super.onRevoke()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
            (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW && level < ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        ) {
            trimLogs(maxLines = 80)
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "GoGoDPI Защита",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Статус фонового обхода DPI и Telegram прокси"
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private fun buildNotification(status: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, GoGoVpnService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notifTitle = if (_activeMode.value == OperationMode.TELEGRAM_ONLY) {
            "GoGoDPI · Telegram-прокси"
        } else {
            getString(R.string.app_name)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(notifTitle)
            .setContentText(status)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Остановить", stopPending)
            .setOngoing(true)
            .build()
    }

    private fun startTelegramOnlyWatchdog(port: Int, secret: String) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive && _serviceRunning.value && _activeMode.value == OperationMode.TELEGRAM_ONLY) {
                delay(30_000L)
                if (!_serviceRunning.value || _activeMode.value != OperationMode.TELEGRAM_ONLY) break
                val alive = processManager.isRunning() && processManager.isSocketListening("127.0.0.1", port)
                if (!alive) {
                    addLog("[TG-PROXY] Демон MTProto не отвечает — автоматический перезапуск...")
                    val restarted = processManager.start(
                        executablePath = processManager.getExecutablePath(),
                        port = port,
                        secret = secret,
                        dnsIp = settings.dnsMode.primaryIp,
                        tgOnly = true,
                        onLog = { line -> addLog("[DAEMON] $line") }
                    )
                    if (restarted) {
                        addLog("[TG-PROXY] MTProto-прокси восстановлен на 127.0.0.1:$port")
                    }
                }
            }
        }
    }

    private fun startWatchdog(settings: AppSettingsManager) {
        watchdogJob?.cancel()
        if (!settings.watchdogEnabled) {
            addLog("[Watchdog] Фоновый мониторинг отключен")
            return
        }

        watchdogJob = scope.launch {
            var consecutiveFailures = 0
            val intervalMs = (settings.watchdogIntervalSec.coerceIn(5, 120)) * 1000L
            addLog("[Watchdog] Мониторинг активен (интервал: ${settings.watchdogIntervalSec}с, авто-резерв: ${settings.autoFallbackEnabled})")

            val fallbackStrategies = listOf(
                DpiStrategy.BYEDPI_DEFAULT,
                DpiStrategy.V2_OOB_PRO,
                DpiStrategy.V2_ALT_ENDHOST,
                DpiStrategy.TV_ULTRA,
                DpiStrategy.ROSTELECOM_MGTS,
                DpiStrategy.DISCORD_VOICE,
                DpiStrategy.MOBILE_LTE
            )

            while (isActive && _serviceRunning.value) {
                delay(intervalMs)
                if (!_serviceRunning.value) break

                val isReachable = checkEndpointHealth(settings.socksProxyPort)
                if (isReachable) {
                    if (consecutiveFailures > 0) {
                        addLog("[Watchdog] Соединение восстановлено")
                    }
                    consecutiveFailures = 0
                } else {
                    consecutiveFailures++
                    addLog("[Watchdog] Предупреждение: проверка SOCKS5 не прошла ($consecutiveFailures/3)")

                    if (consecutiveFailures >= 3) {
                        consecutiveFailures = 0
                        if (settings.autoFallbackEnabled) {
                            val currentStrat = currentActiveStrategy
                            val backupStrat = DpiStrategy.findByNameOrAlias(settings.backupStrategyName)
                                ?.takeIf { it != DpiStrategy.CUSTOM && it.name != currentStrat }
                            val next = backupStrat
                                ?: fallbackStrategies.firstOrNull { it.name != currentStrat }
                                ?: DpiStrategy.BYEDPI_DEFAULT
                            addLog("[Watchdog] 3 таймаута подряд! Авто-переключение -> ${next.title}")

                            if (hotSwitchStrategy(next.name, next.rawArgs)) {
                                currentActiveStrategy = next.name
                                activeStrategyName = next.name
                                activeCustomArgs = next.rawArgs
                                settings.selectedStrategyName = next.name
                                settings.customArgs = next.rawArgs
                                updateNotification("GoGoDPI: ${next.title}")
                            }
                        }
                    }
                }
            }
        }
    }

    private fun checkEndpointHealth(socksPort: Int): Boolean {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", socksPort), 900)
                s.soTimeout = 2500

                // Perform quick SOCKS5 greeting so we know the local DPI daemon loop is responsive
                val out = s.getOutputStream()
                val inp = s.getInputStream()
                out.write(byteArrayOf(0x05, 0x01, 0x00))
                out.flush()
                val greeting = ByteArray(2)
                if (inp.read(greeting) != 2 || greeting[0] != 0x05.toByte() || greeting[1] != 0x00.toByte()) {
                    return false
                }

                // When device is online, verify outbound SOCKS5 CONNECT to Cloudflare edge IPv4
                val hasInternet = connectivityManager?.activeNetwork != null
                if (!hasInternet) return true

                val dnsIpParts = settings.dnsMode.primaryIp.split('.')
                if (dnsIpParts.size == 4) {
                    val b0 = dnsIpParts[0].toIntOrNull() ?: 1
                    val b1 = dnsIpParts[1].toIntOrNull() ?: 1
                    val b2 = dnsIpParts[2].toIntOrNull() ?: 1
                    val b3 = dnsIpParts[3].toIntOrNull() ?: 1
                    out.write(
                        byteArrayOf(
                            0x05, 0x01, 0x00, 0x01,
                            b0.toByte(), b1.toByte(), b2.toByte(), b3.toByte(),
                            0x01, 0xBB.toByte()
                        )
                    )
                    out.flush()
                    val reply = ByteArray(10)
                    val readCount = inp.read(reply)
                    return readCount >= 2 && reply[0] == 0x05.toByte() && reply[1] == 0x00.toByte()
                }
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun hotSwitchStrategy(name: String, rawArgs: String): Boolean {
        return try {
            val encodedName = URLEncoder.encode(name, "UTF-8")
            val encodedArgs = URLEncoder.encode(rawArgs, "UTF-8")
            val ytwsFlag = if (settings.youtubeWsEnabled) 1 else 0
            val url = URL("http://127.0.0.1:1081/strategy?name=$encodedName&args=$encodedArgs&ytws=$ytwsFlag")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 800
                readTimeout = 800
                requestMethod = "GET"
            }
            val code = conn.responseCode
            conn.disconnect()
            code == 200
        } catch (e: Exception) {
            Log.w(TAG, "Cannot notify daemon via HTTP: ${e.message}")
            false
        }
    }

    private fun updateNotification(status: String) {
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification(status))
    }
}
