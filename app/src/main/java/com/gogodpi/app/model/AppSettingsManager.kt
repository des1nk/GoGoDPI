package com.gogodpi.app.model

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class UserCustomStrategy(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val rawArgs: String,
    val createdAt: Long = System.currentTimeMillis(),
    val workingEndpoints: Int = 0,
    val totalEndpoints: Int = 7,
    val latencyMs: Long = 0L
)

data class BenchmarkTarget(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val host: String,
    val port: Int = 443,
    val category: String,
    val isEnabled: Boolean = true
)

enum class OperationMode(
    val title: String,
    val shortTitle: String,
    val description: String
) {
    FULL_VPN(
        title = "Полная защита (VPN)",
        shortTitle = "VPN + DPI",
        description = "Обход DPI для YouTube, Discord и всех приложений + прокси Telegram"
    ),
    TELEGRAM_ONLY(
        title = "Только Telegram-прокси",
        shortTitle = "Только Telegram",
        description = "Локальный MTProto WebSocket-прокси без VPN-туннеля — работает вместе с другими VPN"
    );

    companion object {
        fun fromName(raw: String?): OperationMode {
            return entries.find { it.name.equals(raw, ignoreCase = true) } ?: FULL_VPN
        }
    }
}

enum class AppThemeMode(
    val title: String,
    val shortTitle: String,
    val subtitle: String
) {
    STANDARD(
        title = "Стандартная",
        shortTitle = "Стандартная",
        subtitle = "Deep Obsidian и мягкое ambient-свечение"
    ),
    OLED(
        title = "OLED",
        shortTitle = "OLED",
        subtitle = "Чистый чёрный фон #000000 для OLED-экранов"
    ),
    NEW_YEAR(
        title = "Новогодняя",
        shortTitle = "Новогодняя",
        subtitle = "Зимняя ночь, мягкий снег и новогодний маскот"
    );

    companion object {
        fun fromName(raw: String?): AppThemeMode {
            return entries.find { it.name.equals(raw, ignoreCase = true) } ?: STANDARD
        }
    }
}

enum class DnsMode(
    val title: String,
    val shortTitle: String,
    val primaryIp: String,
    val secondaryIp: String,
    val dohUrl: String,
    val description: String
) {
    GOOGLE(
        title = "Google DNS (8.8.8.8)",
        shortTitle = "Google DNS",
        primaryIp = "8.8.8.8",
        secondaryIp = "8.8.4.4",
        dohUrl = "https://dns.google/dns-query",
        description = "Максимальная совместимость с серверами YouTube и Discord"
    ),
    YANDEX(
        title = "Яндекс DNS (77.88.8.8)",
        shortTitle = "Яндекс",
        primaryIp = "77.88.8.8",
        secondaryIp = "77.88.8.1",
        dohUrl = "https://common.dot.dns.yandex.net/dns-query",
        description = "Минимальный пинг по РФ и стабильная резолюция YouTube без блокировок"
    ),
    CLOUDFLARE(
        title = "Cloudflare DNS (1.1.1.1)",
        shortTitle = "Cloudflare",
        primaryIp = "1.1.1.1",
        secondaryIp = "1.0.0.1",
        dohUrl = "https://1.1.1.1/dns-query",
        description = "Быстрый защищённый DNS (на части провайдеров РФ может ограничиваться)"
    ),
    ADGUARD(
        title = "AdGuard DNS (Без рекламы)",
        shortTitle = "AdGuard",
        primaryIp = "94.140.14.14",
        secondaryIp = "94.140.15.15",
        dohUrl = "https://dns.adguard.com/dns-query",
        description = "Защищённый DNS с блокировкой рекламы и трекеров"
    ),
    QUAD9(
        title = "Quad9 (9.9.9.9)",
        shortTitle = "Quad9",
        primaryIp = "9.9.9.9",
        secondaryIp = "149.112.112.112",
        dohUrl = "https://dns.quad9.net/dns-query",
        description = "Европейский приватный DNS без логирования запросов"
    ),
    SYSTEM(
        title = "Резервный DNS (Google + Яндекс)",
        shortTitle = "Резервный",
        primaryIp = "8.8.8.8",
        secondaryIp = "77.88.8.8",
        dohUrl = "",
        description = "Надёжная связка Google и Яндекс DNS без фильтрации"
    )
}

class AppSettingsManager private constructor(private val context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "gogodpi_settings"
        const val DEFAULT_MTPROTO_SECRET = "dd00000000000000000000000000000000"

        private const val KEY_SELECTED_STRATEGY = "selected_strategy"
        private const val KEY_CUSTOM_ARGS = "custom_args"
        private const val KEY_PROXY_PORT = "proxy_port"
        private const val KEY_HTTP_PROXY_PORT = "http_proxy_port"
        private const val KEY_SOCKS_PROXY_PORT = "socks_proxy_port"
        private const val KEY_SECRET_HEX = "secret_hex"

        private const val KEY_AUTO_CONNECT_ON_OPEN = "auto_connect_on_open"
        private const val KEY_AUTO_CONNECT_ON_BOOT = "auto_connect_on_boot"

        private const val KEY_USER_STRATEGIES = "user_custom_strategies_json"
        private const val KEY_BENCHMARK_TARGETS = "benchmark_targets_json"

        private const val KEY_DNS_MODE = "dns_mode"
        private const val KEY_WATCHDOG_ENABLED = "watchdog_enabled"
        private const val KEY_WATCHDOG_INTERVAL = "watchdog_interval_sec"
        private const val KEY_AUTO_FALLBACK_ENABLED = "auto_fallback_enabled"
        private const val KEY_SPLIT_TUNNELING_MODE = "split_tunneling_mode"
        private const val KEY_SPLIT_TUNNELING_APPS = "split_tunneling_apps_json"
        private const val KEY_VPN_MTU = "vpn_mtu"
        private const val KEY_BACKUP_STRATEGY = "backup_strategy"
        private const val KEY_BYPASS_LAN = "bypass_lan_subnets"
        private const val KEY_YOUTUBE_WS = "youtube_ws_enabled"
        private const val KEY_OPERATION_MODE = "operation_mode"
        private const val KEY_APP_THEME = "app_theme_mode"

        @Volatile
        private var instance: AppSettingsManager? = null

        fun getInstance(context: Context): AppSettingsManager {
            return instance ?: synchronized(this) {
                instance ?: AppSettingsManager(context.applicationContext).also { instance = it }
            }
        }
    }

    var selectedStrategyName: String
        get() = prefs.getString(KEY_SELECTED_STRATEGY, DpiStrategy.BYEDPI_DEFAULT.name)
            ?: DpiStrategy.BYEDPI_DEFAULT.name
        set(value) = prefs.edit().putString(KEY_SELECTED_STRATEGY, value).apply()

    var customArgs: String
        get() = prefs.getString(KEY_CUSTOM_ARGS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CUSTOM_ARGS, value).apply()

    var proxyPort: Int
        get() = prefs.getInt(KEY_PROXY_PORT, 1443)
        set(value) = prefs.edit().putInt(KEY_PROXY_PORT, value).apply()

    var httpProxyPort: Int
        get() = prefs.getInt(KEY_HTTP_PROXY_PORT, 8080)
        set(value) = prefs.edit().putInt(KEY_HTTP_PROXY_PORT, value).apply()

    var socksProxyPort: Int
        get() = prefs.getInt(KEY_SOCKS_PROXY_PORT, 1080)
        set(value) = prefs.edit().putInt(KEY_SOCKS_PROXY_PORT, value).apply()

    var secretHex: String
        get() {
            val raw = prefs.getString(KEY_SECRET_HEX, DEFAULT_MTPROTO_SECRET) ?: DEFAULT_MTPROTO_SECRET
            return if (raw == "00000000000000000000000000000000") DEFAULT_MTPROTO_SECRET else raw
        }
        set(value) = prefs.edit().putString(KEY_SECRET_HEX, value).apply()

    var autoConnectOnOpen: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CONNECT_ON_OPEN, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_CONNECT_ON_OPEN, value).apply()

    var autoConnectOnBoot: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CONNECT_ON_BOOT, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_CONNECT_ON_BOOT, value).apply()

    var dnsMode: DnsMode
        get() {
            val name = prefs.getString(KEY_DNS_MODE, DnsMode.GOOGLE.name) ?: DnsMode.GOOGLE.name
            return DnsMode.entries.find { it.name == name } ?: DnsMode.GOOGLE
        }
        set(value) = prefs.edit().putString(KEY_DNS_MODE, value.name).apply()

    var appThemeMode: AppThemeMode
        get() = AppThemeMode.fromName(prefs.getString(KEY_APP_THEME, AppThemeMode.STANDARD.name))
        set(value) = prefs.edit().putString(KEY_APP_THEME, value.name).apply()

    var watchdogEnabled: Boolean
        get() = prefs.getBoolean(KEY_WATCHDOG_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_WATCHDOG_ENABLED, value).apply()

    var autoFallbackEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_FALLBACK_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_FALLBACK_ENABLED, value).apply()

    var backupStrategyName: String
        get() = prefs.getString(KEY_BACKUP_STRATEGY, DpiStrategy.TLS_REC_SPLIT.name)
            ?: DpiStrategy.TLS_REC_SPLIT.name
        set(value) = prefs.edit().putString(KEY_BACKUP_STRATEGY, value).apply()

    var watchdogIntervalSec: Int
        get() = prefs.getInt(KEY_WATCHDOG_INTERVAL, 60)
        set(value) = prefs.edit().putInt(KEY_WATCHDOG_INTERVAL, value).apply()

    var splitTunnelingMode: String
        get() = prefs.getString(KEY_SPLIT_TUNNELING_MODE, "ALL") ?: "ALL"
        set(value) = prefs.edit().putString(KEY_SPLIT_TUNNELING_MODE, value).apply()

    var vpnMtu: Int
        get() = prefs.getInt(KEY_VPN_MTU, 1400)
        set(value) = prefs.edit().putInt(KEY_VPN_MTU, value).apply()

    var bypassLan: Boolean
        get() = prefs.getBoolean(KEY_BYPASS_LAN, true)
        set(value) = prefs.edit().putBoolean(KEY_BYPASS_LAN, value).apply()

    var youtubeWsEnabled: Boolean
        get() = prefs.getBoolean(KEY_YOUTUBE_WS, true)
        set(value) = prefs.edit().putBoolean(KEY_YOUTUBE_WS, value).apply()

    var operationMode: OperationMode
        get() = OperationMode.fromName(prefs.getString(KEY_OPERATION_MODE, OperationMode.FULL_VPN.name))
        set(value) = prefs.edit().putString(KEY_OPERATION_MODE, value.name).apply()

    val isTelegramOnlyMode: Boolean
        get() = operationMode == OperationMode.TELEGRAM_ONLY

    /**
     * Atomically persists all service launch parameters in a single SharedPreferences transaction
     * so starting protection never queues multiple editor commits on the UI thread.
     */
    fun saveLaunchConfig(
        mode: OperationMode,
        strategyName: String,
        port: Int,
        secret: String,
        args: String
    ) {
        prefs.edit()
            .putString(KEY_OPERATION_MODE, mode.name)
            .putString(KEY_SELECTED_STRATEGY, strategyName)
            .putInt(KEY_PROXY_PORT, port)
            .putString(KEY_SECRET_HEX, secret)
            .putString(KEY_CUSTOM_ARGS, args)
            .apply()
    }

    /**
     * Resolves both built-in [DpiStrategy] presets (including legacy IDs) and user-created
     * [UserCustomStrategy] entries into `(displayTitle, effectiveRawArgs)`.
     */
    fun resolveStrategy(strategyName: String, explicitCustomArgs: String = ""): Pair<String, String> {
        val builtIn = DpiStrategy.findByNameOrAlias(strategyName)
        if (builtIn != null && builtIn != DpiStrategy.CUSTOM) {
            return builtIn.title to builtIn.rawArgs
        }
        val userCfg = getUserStrategies().find { it.id == strategyName || it.name == strategyName }
        if (userCfg != null) {
            val args = explicitCustomArgs.ifBlank { userCfg.rawArgs }
            return "Мой: ${userCfg.name}" to args
        }
        val fallbackArgs = explicitCustomArgs
            .ifBlank { customArgs }
            .ifBlank { DpiStrategy.BYEDPI_DEFAULT.rawArgs }
        val title = if (builtIn == DpiStrategy.CUSTOM) "Свои параметры" else strategyName
        return title to fallbackArgs
    }

    fun getSplitTunnelingApps(): Set<String> {
        val jsonStr = prefs.getString(KEY_SPLIT_TUNNELING_APPS, null) ?: return emptySet()
        val set = mutableSetOf<String>()
        try {
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                set.add(array.getString(i))
            }
        } catch (ignored: Exception) {}
        return set
    }

    fun setSplitTunnelingApps(apps: Set<String>) {
        val array = JSONArray()
        for (pkg in apps) {
            array.put(pkg)
        }
        prefs.edit().putString(KEY_SPLIT_TUNNELING_APPS, array.toString()).apply()
    }

    fun isBatteryOptimizationIgnored(ctx: Context = this.context): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: true
    }

    fun getBatteryOptimizationIntent(ctx: Context = this.context): Intent {
        return Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${ctx.packageName}")
        }
    }

    fun getDefaultBenchmarkTargets(): List<BenchmarkTarget> {
        return listOf(
            BenchmarkTarget(id = "yt_web", name = "YouTube Web", host = "www.youtube.com", port = 443, category = "YouTube", isEnabled = true),
            BenchmarkTarget(id = "yt_img", name = "YouTube Previews", host = "i.ytimg.com", port = 443, category = "YouTube", isEnabled = true),
            BenchmarkTarget(id = "yt_cdn", name = "YouTube Video CDN", host = "redirector.googlevideo.com", port = 443, category = "YouTube", isEnabled = true),
            BenchmarkTarget(id = "dc_api", name = "Discord API & Web", host = "discord.com", port = 443, category = "Discord", isEnabled = true),
            BenchmarkTarget(id = "dc_gw", name = "Discord Voice Gateway", host = "gateway.discord.gg", port = 443, category = "Discord", isEnabled = true),
            BenchmarkTarget(id = "tg_api", name = "Telegram API", host = "api.telegram.org", port = 443, category = "Telegram", isEnabled = true),
            BenchmarkTarget(id = "gg_main", name = "Google Search", host = "www.google.com", port = 443, category = "Google & CDN", isEnabled = true),
            BenchmarkTarget(id = "cf_cdn", name = "Cloudflare CDN", host = "cdnjs.cloudflare.com", port = 443, category = "Google & CDN", isEnabled = true)
        )
    }

    fun getBenchmarkTargets(): List<BenchmarkTarget> {
        val jsonStr = prefs.getString(KEY_BENCHMARK_TARGETS, null) ?: return getDefaultBenchmarkTargets()
        val list = mutableListOf<BenchmarkTarget>()
        try {
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    BenchmarkTarget(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.getString("name"),
                        host = obj.getString("host"),
                        port = obj.optInt("port", 443),
                        category = obj.optString("category", "YouTube"),
                        isEnabled = obj.optBoolean("isEnabled", true)
                    )
                )
            }
        } catch (e: Exception) {
            return getDefaultBenchmarkTargets()
        }
        return list.ifEmpty { getDefaultBenchmarkTargets() }
    }

    fun saveBenchmarkTargets(targets: List<BenchmarkTarget>) {
        val array = JSONArray()
        for (t in targets) {
            val obj = JSONObject().apply {
                put("id", t.id)
                put("name", t.name)
                put("host", t.host)
                put("port", t.port)
                put("category", t.category)
                put("isEnabled", t.isEnabled)
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_BENCHMARK_TARGETS, array.toString()).apply()
    }

    fun toggleBenchmarkTarget(id: String) {
        val targets = getBenchmarkTargets().map {
            if (it.id == id) it.copy(isEnabled = !it.isEnabled) else it
        }
        saveBenchmarkTargets(targets)
    }

    fun addCustomBenchmarkTarget(name: String, host: String, port: Int = 443) {
        val cleanHost = host.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .trim()
        if (cleanHost.isEmpty()) return
        val cleanName = name.trim().ifEmpty { cleanHost }
        val target = BenchmarkTarget(
            name = cleanName,
            host = cleanHost,
            port = port,
            category = "Пользовательские",
            isEnabled = true
        )
        val list = getBenchmarkTargets().toMutableList()
        list.add(target)
        saveBenchmarkTargets(list)
    }

    fun deleteBenchmarkTarget(id: String) {
        saveBenchmarkTargets(getBenchmarkTargets().filter { it.id != id })
    }

    fun resetBenchmarkTargets() {
        saveBenchmarkTargets(getDefaultBenchmarkTargets())
    }

    fun getUserStrategies(): List<UserCustomStrategy> {
        val jsonStr = prefs.getString(KEY_USER_STRATEGIES, null) ?: return emptyList()
        val list = mutableListOf<UserCustomStrategy>()
        try {
            val jsonArray = JSONArray(jsonStr)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    UserCustomStrategy(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.getString("name"),
                        description = obj.optString("description", ""),
                        rawArgs = obj.getString("rawArgs"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        workingEndpoints = obj.optInt("workingEndpoints", 0),
                        totalEndpoints = obj.optInt("totalEndpoints", 7),
                        latencyMs = obj.optLong("latencyMs", 0L)
                    )
                )
            }
        } catch (ignored: Exception) {}
        return list
    }

    fun saveUserStrategy(strategy: UserCustomStrategy) {
        val current = getUserStrategies().toMutableList()
        val existingIndex = current.indexOfFirst { it.id == strategy.id }
        if (existingIndex >= 0) {
            current[existingIndex] = strategy
        } else {
            current.add(0, strategy)
        }
        saveAllUserStrategies(current)
    }

    fun deleteUserStrategy(id: String) {
        saveAllUserStrategies(getUserStrategies().filter { it.id != id })
    }

    private fun saveAllUserStrategies(list: List<UserCustomStrategy>) {
        val jsonArray = JSONArray()
        for (item in list) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("description", item.description)
                put("rawArgs", item.rawArgs)
                put("createdAt", item.createdAt)
                put("workingEndpoints", item.workingEndpoints)
                put("totalEndpoints", item.totalEndpoints)
                put("latencyMs", item.latencyMs)
            }
            jsonArray.put(obj)
        }
        prefs.edit().putString(KEY_USER_STRATEGIES, jsonArray.toString()).apply()
    }
}
