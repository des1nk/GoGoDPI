package com.gogodpi.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gogodpi.app.benchmark.EndpointProbe
import com.gogodpi.app.benchmark.StrategyTestResult
import com.gogodpi.app.daemon.NativeProcessManager
import com.gogodpi.app.model.AppSettingsManager
import com.gogodpi.app.model.DnsMode
import com.gogodpi.app.model.DpiStrategy
import com.gogodpi.app.model.NetworkRoutePlanner
import com.gogodpi.app.model.UserCustomStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GoGoDpiUnitTest {

    private lateinit var context: Context
    private lateinit var settings: AppSettingsManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("gogodpi_settings", Context.MODE_PRIVATE).edit().clear().commit()
        settings = AppSettingsManager.getInstance(context)
        // Reset singleton-backed fields so tests stay 100% isolated across Robolectric contexts
        settings.operationMode = com.gogodpi.app.model.OperationMode.FULL_VPN
        settings.appThemeMode = com.gogodpi.app.model.AppThemeMode.STANDARD
        settings.selectedStrategyName = DpiStrategy.BYEDPI_DEFAULT.name
        settings.customArgs = ""
        settings.proxyPort = 1443
        settings.secretHex = AppSettingsManager.DEFAULT_MTPROTO_SECRET
        settings.dnsMode = DnsMode.GOOGLE
        settings.bypassLan = true
        settings.youtubeWsEnabled = true
        settings.setSplitTunnelingApps(emptySet())
    }

    @Test
    fun builtInStrategiesContainNoLegacyBrandAndValidArgs() {
        val builtIn = DpiStrategy.entries.filter { it != DpiStrategy.CUSTOM }
        assertTrue("Expected at least 25 distinct Core v2 + Classic DPI strategies", builtIn.size >= 25)
        for (strat in builtIn) {
            assertTrue("Title blank for ${strat.name}", strat.title.isNotBlank())
            assertTrue("Description blank for ${strat.name}", strat.description.isNotBlank())
            assertTrue("Category blank for ${strat.name}", strat.category.isNotBlank())
            assertTrue("rawArgs blank for ${strat.name}", strat.rawArgs.isNotBlank())
            assertFalse("Legacy branding found in ${strat.title}", strat.title.contains("zapret", ignoreCase = true))
            assertFalse("Legacy branding found in ${strat.description}", strat.description.contains("zapret", ignoreCase = true))
        }
        // Verify legacy strategy names resolve seamlessly to Core v2 presets
        assertEquals(DpiStrategy.V2_ALT_ENDHOST, DpiStrategy.findByNameOrAlias("TLS_REC_END"))
        assertEquals(DpiStrategy.V2_ALT_SLD, DpiStrategy.findByNameOrAlias("SPLIT_MID"))
        assertEquals(DpiStrategy.BYEDPI_DEFAULT, DpiStrategy.findByNameOrAlias("GENERAL_ALT"))
    }

    @Test
    fun resolveStrategyHandlesBuiltInAliasesAndCustomStrategies() {
        val (builtInTitle, builtInArgs) = settings.resolveStrategy(DpiStrategy.TV_ULTRA.name)
        assertEquals(DpiStrategy.TV_ULTRA.title, builtInTitle)
        assertEquals(DpiStrategy.TV_ULTRA.rawArgs, builtInArgs)

        // Legacy alias seamlessly maps to TV_ULTRA
        val (legacyTitle, legacyArgs) = settings.resolveStrategy("BYEDPI_TV_ULTRA")
        assertEquals(DpiStrategy.TV_ULTRA.title, legacyTitle)
        assertEquals(DpiStrategy.TV_ULTRA.rawArgs, legacyArgs)

        val custom = UserCustomStrategy(
            id = "custom-id-42",
            name = "Синтез-777",
            description = "Тестовый гибрид",
            rawArgs = "-s1+s -r1+s -a1"
        )
        settings.saveUserStrategy(custom)

        val (byNameTitle, byNameArgs) = settings.resolveStrategy("Синтез-777")
        assertEquals("Мой: Синтез-777", byNameTitle)
        assertEquals("-s1+s -r1+s -a1", byNameArgs)

        val (byIdTitle, byIdArgs) = settings.resolveStrategy("custom-id-42")
        assertEquals("Мой: Синтез-777", byIdTitle)
        assertEquals("-s1+s -r1+s -a1", byIdArgs)
    }

    @Test
    fun lanBypassRoutesExcludeAllLocalSubnetsWhileKeepingInternetAndDns() {
        val routes = NetworkRoutePlanner.planIpv4Routes(
            bypassLan = true,
            extraExcludedSubnets = listOf("192.168.43.0/24"),
            dnsIpsToEnsure = listOf("1.1.1.1", "8.8.8.8")
        )
        assertTrue("Expected compact set of public routes, got ${routes.size}", routes.size in 10..150)

        // Private / LAN / Multicast / CGNAT / Link-local must NOT match VPN routes
        val lanIps = listOf(
            "192.168.0.1", "192.168.1.50", "192.168.43.10",
            "10.0.0.1", "10.0.2.2", "172.16.0.1", "172.31.255.254",
            "169.254.1.10", "100.64.0.5", "127.0.0.1", "224.0.0.251", "239.255.255.250", "255.255.255.255"
        )
        for (lanIp in lanIps) {
            val matched = routes.any { NetworkRoutePlanner.cidrMatchesIp(it, lanIp) }
            assertFalse("LAN/Multicast IP $lanIp should NOT be captured by VPN routes", matched)
        }

        // Public YouTube / Discord / Telegram / DNS IPs MUST match VPN routes
        val publicIps = listOf(
            "1.1.1.1", "8.8.8.8", "94.140.14.14", "9.9.9.9",
            "142.250.74.14", "162.159.136.232", "149.154.167.91", "104.21.64.155"
        )
        for (pubIp in publicIps) {
            val matched = routes.any { NetworkRoutePlanner.cidrMatchesIp(it, pubIp) }
            assertTrue("Public IP $pubIp MUST be captured by VPN routes", matched)
        }
    }

    @Test
    fun benchmarkTargetsAndSettingsPersistenceWork() {
        assertTrue("LAN bypass should be enabled by default", settings.bypassLan)
        settings.bypassLan = false
        assertFalse(settings.bypassLan)

        assertTrue("YouTube WS should be enabled by default", settings.youtubeWsEnabled)
        settings.youtubeWsEnabled = false
        assertFalse(settings.youtubeWsEnabled)

        settings.resetBenchmarkTargets()
        val initialCount = settings.getBenchmarkTargets().size
        assertTrue(initialCount >= 7)

        settings.addCustomBenchmarkTarget("TestHost", "example.org")
        val afterAdd = settings.getBenchmarkTargets()
        assertEquals(initialCount + 1, afterAdd.size)

        val added = afterAdd.first { it.host == "example.org" }
        settings.deleteBenchmarkTarget(added.id)
        assertEquals(initialCount, settings.getBenchmarkTargets().size)

        settings.dnsMode = DnsMode.ADGUARD
        assertEquals(DnsMode.ADGUARD, settings.dnsMode)

        val pkgs = setOf("com.google.android.youtube", "com.discord")
        settings.setSplitTunnelingApps(pkgs)
        assertEquals(pkgs, settings.getSplitTunnelingApps())
    }

    @Test
    fun nativeProcessManagerDetectsBoundAndFreeLoopbackPorts() {
        val pm = NativeProcessManager.getInstance(context)
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { occupied ->
            val port = occupied.localPort
            assertFalse(pm.isPortAvailable(port))
            assertTrue(pm.isSocketListening("127.0.0.1", port))
        }
    }

    @Test
    fun dnsDefaultAndPartialStrategyHealthCheckBehaveProperly() {
        assertEquals(DnsMode.GOOGLE, settings.dnsMode)
        assertEquals("77.88.8.8", DnsMode.YANDEX.primaryIp)

        val partialNonCritical = StrategyTestResult(
            strategy = DpiStrategy.FAKE_TTL1,
            isWorking = true,
            latencyMs = 190L,
            youtubeOk = false,
            telegramOk = false,
            discordOk = false,
            probes = emptyList(),
            details = "2/7 ресурсов",
            workingCount = 2,
            totalCount = 7
        )
        assertFalse("2/7 non-critical result must not be flagged fully healthy", partialNonCritical.isFullyHealthy)

        val healthyCombo = StrategyTestResult(
            strategy = DpiStrategy.BYEDPI_DEFAULT,
            isWorking = true,
            latencyMs = 280L,
            youtubeOk = true,
            telegramOk = false,
            discordOk = true,
            probes = emptyList(),
            details = "6/7 ресурсов",
            workingCount = 6,
            totalCount = 7
        )
        assertTrue(healthyCombo.isFullyHealthy)

        val menuOnlyNoGgc = StrategyTestResult(
            strategy = DpiStrategy.TLS_REC_SPLIT,
            isWorking = true,
            latencyMs = 150L,
            youtubeOk = true,
            telegramOk = true,
            discordOk = true,
            probes = listOf(
                EndpointProbe("YouTubeWeb", "www.youtube.com", true, true, 120L, "OK"),
                EndpointProbe("YouTubeVideoGGC", "rr2---sn-test.googlevideo.com", false, false, 9999L, "ERROR"),
                EndpointProbe("DiscordMain", "discord.com", true, true, 180L, "OK")
            ),
            details = "6/8 ресурсов",
            workingCount = 6,
            totalCount = 8,
            videoOk = false
        )
        assertFalse("Menu-only strategy without GGC video must be marked partial", menuOnlyNoGgc.isFullyHealthy)
    }

    @Test
    fun trimMemoryLogAndBitmapCacheCleanupWorkSafely() {
        com.gogodpi.app.service.GoGoVpnService.clearLogs()
        repeat(150) { idx ->
            com.gogodpi.app.service.GoGoVpnService.addLog("Line #$idx")
        }
        assertEquals(150, com.gogodpi.app.service.GoGoVpnService.logFlow.value.size)

        com.gogodpi.app.service.GoGoVpnService.trimLogs(maxLines = 80)
        val trimmed = com.gogodpi.app.service.GoGoVpnService.logFlow.value
        assertEquals(80, trimmed.size)
        assertTrue(trimmed.last().contains("Line #149"))
        assertTrue(trimmed.first().contains("Line #70"))

        // UiBitmapCache can be cleared and lazily recreated cleanly
        com.gogodpi.app.ui.UiBitmapCache.clear()
        val aurora = com.gogodpi.app.ui.UiBitmapCache.getStaticAurora()
        val mask = com.gogodpi.app.ui.UiBitmapCache.getHeroAuroraMask()
        assertEquals(256, aurora.width)
        assertEquals(256, mask.width)
        com.gogodpi.app.ui.UiBitmapCache.clear()
    }

    @Test
    fun quickSettingsTileIntentAndManifestRegistrationWork() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val settings = AppSettingsManager.getInstance(context)
        val startIntent = com.gogodpi.app.service.GoGoVpnService.buildStartIntent(context, settings)

        assertEquals(com.gogodpi.app.service.GoGoVpnService.ACTION_START, startIntent.action)
        assertEquals(settings.selectedStrategyName, startIntent.getStringExtra(com.gogodpi.app.service.GoGoVpnService.EXTRA_STRATEGY))
        assertEquals(settings.proxyPort, startIntent.getIntExtra(com.gogodpi.app.service.GoGoVpnService.EXTRA_PORT, -1))
        assertEquals(settings.secretHex, startIntent.getStringExtra(com.gogodpi.app.service.GoGoVpnService.EXTRA_SECRET))

        // Verify Quick Settings TileService is registered in AndroidManifest with BIND_QUICK_SETTINGS_TILE
        val tileIntent = android.content.Intent(android.service.quicksettings.TileService.ACTION_QS_TILE)
            .setPackage(context.packageName)
        val resolved = context.packageManager.queryIntentServices(tileIntent, 0)
        assertTrue("GoGoQuickSettingsTileService must be declared for ACTION_QS_TILE", resolved.isNotEmpty())
        assertEquals(
            com.gogodpi.app.service.GoGoQuickSettingsTileService::class.java.name,
            resolved.first().serviceInfo.name
        )
        assertEquals(
            android.Manifest.permission.BIND_QUICK_SETTINGS_TILE,
            resolved.first().serviceInfo.permission
        )

        // Safe no-op / no-crash on devices without QS status bar
        com.gogodpi.app.service.GoGoQuickSettingsTileService.requestTileUpdate(context)
    }

    @Test
    fun appUpdateManagerSemVerJsonAndManifestWork() {
        // SemVer comparison handles numeric multi-digit segments and v-prefixes cleanly
        assertTrue(com.gogodpi.app.update.AppUpdateManager.compareVersions("2.5.0", "2.4.4") > 0)
        assertTrue(com.gogodpi.app.update.AppUpdateManager.compareVersions("2.4.10", "2.4.4") > 0)
        assertEquals(0, com.gogodpi.app.update.AppUpdateManager.compareVersions("v2.4.4", "2.4.4"))
        assertTrue(com.gogodpi.app.update.AppUpdateManager.compareVersions("2.4.3", "2.4.4") < 0)

        // Release JSON parsing prefers GoGoDPI.apk over other APK assets
        val releaseJson = """
            {
              "tag_name": "v2.5.0",
              "name": "GoGoDPI v2.5.0",
              "body": "- Новая функция",
              "html_url": "https://github.com/des1nk/GoGoDPI/releases/tag/v2.5.0",
              "assets": [
                {
                  "name": "other-debug.apk",
                  "size": 123456,
                  "browser_download_url": "https://github.com/des1nk/GoGoDPI/releases/download/v2.5.0/other-debug.apk"
                },
                {
                  "name": "GoGoDPI.apk",
                  "size": 15395666,
                  "browser_download_url": "https://github.com/des1nk/GoGoDPI/releases/download/v2.5.0/GoGoDPI.apk"
                }
              ]
            }
        """.trimIndent()
        val parsed = com.gogodpi.app.update.AppUpdateManager.parseReleaseJson(releaseJson)
        assertNotNull(parsed)
        assertEquals("2.5.0", parsed!!.normalizedVersion)
        assertEquals("GoGoDPI.apk", parsed.apkName)
        assertEquals(15395666L, parsed.apkSizeBytes)
        assertEquals("- Новая функция", parsed.releaseNotes)

        // Release JSON without any .apk asset returns null cleanly
        val noApkJson = """{"tag_name":"v2.5.0","assets":[{"name":"notes.txt","browser_download_url":"https://example.com/notes.txt"}]}"""
        assertNull(com.gogodpi.app.update.AppUpdateManager.parseReleaseJson(noApkJson))

        // Verify FileProvider and REQUEST_INSTALL_PACKAGES are declared in AndroidManifest
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val authority = "${context.packageName}.fileprovider"
        val provider = context.packageManager.resolveContentProvider(authority, 0)
        assertNotNull("FileProvider ($authority) must be declared in AndroidManifest", provider)

        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS
        )
        assertTrue(
            "REQUEST_INSTALL_PACKAGES must be declared in AndroidManifest",
            pkgInfo.requestedPermissions?.contains(android.Manifest.permission.REQUEST_INSTALL_PACKAGES) == true
        )
    }

    @Test
    fun operationModePersistenceAndServiceIntentWork() {
        assertEquals(com.gogodpi.app.model.OperationMode.FULL_VPN, settings.operationMode)
        assertFalse(settings.isTelegramOnlyMode)

        assertEquals(
            com.gogodpi.app.model.OperationMode.FULL_VPN,
            com.gogodpi.app.model.OperationMode.fromName("UNKNOWN_VALUE")
        )
        assertEquals(
            com.gogodpi.app.model.OperationMode.TELEGRAM_ONLY,
            com.gogodpi.app.model.OperationMode.fromName("telegram_only")
        )

        settings.operationMode = com.gogodpi.app.model.OperationMode.TELEGRAM_ONLY
        assertTrue(settings.isTelegramOnlyMode)
        assertEquals(com.gogodpi.app.model.OperationMode.TELEGRAM_ONLY, settings.operationMode)

        val startIntent = com.gogodpi.app.service.GoGoVpnService.buildStartIntent(context, settings)
        assertEquals(
            com.gogodpi.app.service.GoGoVpnService.ACTION_START,
            startIntent.action
        )
        assertEquals(
            com.gogodpi.app.model.OperationMode.TELEGRAM_ONLY.name,
            startIntent.getStringExtra(com.gogodpi.app.service.GoGoVpnService.EXTRA_MODE)
        )
        assertEquals(
            settings.proxyPort,
            startIntent.getIntExtra(com.gogodpi.app.service.GoGoVpnService.EXTRA_PORT, -1)
        )
    }

    @Test
    fun appThemeModePersistenceAndFallbackWork() {
        assertEquals(com.gogodpi.app.model.AppThemeMode.STANDARD, settings.appThemeMode)
        assertEquals(
            com.gogodpi.app.model.AppThemeMode.STANDARD,
            com.gogodpi.app.model.AppThemeMode.fromName("INVALID_THEME")
        )
        assertEquals(
            com.gogodpi.app.model.AppThemeMode.NEW_YEAR,
            com.gogodpi.app.model.AppThemeMode.fromName("new_year")
        )

        settings.appThemeMode = com.gogodpi.app.model.AppThemeMode.OLED
        assertEquals(com.gogodpi.app.model.AppThemeMode.OLED, settings.appThemeMode)

        settings.appThemeMode = com.gogodpi.app.model.AppThemeMode.NEW_YEAR
        assertEquals(com.gogodpi.app.model.AppThemeMode.NEW_YEAR, settings.appThemeMode)
    }

    @Test
    fun batchLaunchConfigAndTelemetryHistoryCapWork() {
        settings.saveLaunchConfig(
            mode = com.gogodpi.app.model.OperationMode.TELEGRAM_ONLY,
            strategyName = DpiStrategy.TV_ULTRA.name,
            port = 2443,
            secret = "dd11223344556677889900aabbccddeeff",
            args = "wssize=4096"
        )
        assertEquals(com.gogodpi.app.model.OperationMode.TELEGRAM_ONLY, settings.operationMode)
        assertEquals(DpiStrategy.TV_ULTRA.name, settings.selectedStrategyName)
        assertEquals(2443, settings.proxyPort)
        assertEquals("dd11223344556677889900aabbccddeeff", settings.secretHex)
        assertEquals("wssize=4096", settings.customArgs)

        assertFalse(com.gogodpi.app.service.GoGoVpnService.serviceConnecting.value)
        assertEquals(20, com.gogodpi.app.ui.CoreV2TelemetryHistory.MAX_SAMPLES)
    }

    @Test
    fun tvLauncherControlServiceAndReceiverAreDeclaredAndExported() {
        val actions = listOf(
            com.gogodpi.app.service.GoGoControlService.ACTION_TOGGLE,
            com.gogodpi.app.service.GoGoControlService.ACTION_START,
            com.gogodpi.app.service.GoGoControlService.ACTION_STOP
        )
        for (action in actions) {
            val svcIntent = android.content.Intent(action).setPackage(context.packageName)
            val svcResolved = context.packageManager.queryIntentServices(svcIntent, 0)
            assertTrue("GoGoControlService must resolve $action", svcResolved.isNotEmpty())
            assertEquals(
                com.gogodpi.app.service.GoGoControlService::class.java.name,
                svcResolved.first().serviceInfo.name
            )
            assertTrue("GoGoControlService must be exported", svcResolved.first().serviceInfo.exported)

            val rcvIntent = android.content.Intent(action).setPackage(context.packageName)
            val rcvResolved = context.packageManager.queryBroadcastReceivers(rcvIntent, 0)
            assertTrue("GoGoToggleReceiver must resolve $action", rcvResolved.isNotEmpty())
            assertEquals(
                com.gogodpi.app.receiver.GoGoToggleReceiver::class.java.name,
                rcvResolved.first().activityInfo.name
            )
            assertTrue("GoGoToggleReceiver must be exported", rcvResolved.first().activityInfo.exported)
        }
        assertEquals(
            "com.gogodpi.app.EXTRA_AUTO_FINISH_AFTER_TILE_START",
            MainActivity.EXTRA_AUTO_FINISH_AFTER_TILE_START
        )
    }
}
