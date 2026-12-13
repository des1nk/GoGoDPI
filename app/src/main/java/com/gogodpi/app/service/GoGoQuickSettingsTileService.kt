package com.gogodpi.app.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import com.gogodpi.app.MainActivity
import com.gogodpi.app.R
import com.gogodpi.app.model.AppSettingsManager
import com.gogodpi.app.model.OperationMode

/**
 * Android Quick Settings Tile (шторка Android) for instant 1-tap GoGoDPI VPN toggle.
 *
 * - Tap when OFF (and VPN consent granted): starts GoGoVpnService directly in background.
 * - Tap when OFF (consent not granted yet): collapses shade and opens MainActivity to prompt VPN dialog.
 * - Tap when ON / Connecting: stops GoGoVpnService immediately in background.
 * - Long-press: opens MainActivity via ACTION_QS_TILE_PREFERENCES.
 */
class GoGoQuickSettingsTileService : TileService() {

    companion object {
        private const val TAG = "GoGoQsTile"

        fun requestTileUpdate(context: Context) {
            try {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, GoGoQuickSettingsTileService::class.java)
                )
            } catch (e: Exception) {
                Log.d(TAG, "requestListeningState skipped: ${e.message}")
            }
        }
    }

    override fun onTileAdded() {
        super.onTileAdded()
        syncTileState()
    }

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            unlockAndRun { toggleVpnFromTile() }
        } else {
            toggleVpnFromTile()
        }
    }

    private fun toggleVpnFromTile() {
        val settings = AppSettingsManager.getInstance(applicationContext)
        val isRunning = GoGoVpnService.serviceRunning.value || GoGoVpnService.serviceConnecting.value
        if (isRunning) {
            // Stop protection/proxy immediately without launching any UI
            val stopIntent = Intent(applicationContext, GoGoVpnService::class.java).apply {
                action = GoGoVpnService.ACTION_STOP
            }
            try {
                startService(stopIntent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to stop service from tile: ${e.message}", e)
            }
            applyTileUi(
                state = Tile.STATE_INACTIVE,
                subtitle = if (settings.isTelegramOnlyMode) {
                    getString(R.string.qs_tile_tg_off)
                } else {
                    getString(R.string.qs_tile_off)
                }
            )
            return
        }

        if (settings.isTelegramOnlyMode) {
            // Telegram-Only mode requires NO VPN consent — start foreground MTProto proxy directly
            val startIntent = GoGoVpnService.buildStartIntent(
                applicationContext,
                settings,
                OperationMode.TELEGRAM_ONLY
            )
            try {
                startForegroundService(startIntent)
                applyTileUi(
                    state = Tile.STATE_ACTIVE,
                    subtitle = getString(R.string.qs_tile_connecting)
                )
            } catch (e: Exception) {
                Log.e(TAG, "startForegroundService (TG-Only) from tile failed: ${e.message}", e)
            }
            return
        }

        val prepareIntent = try {
            VpnService.prepare(applicationContext)
        } catch (e: Exception) {
            Log.e(TAG, "VpnService.prepare failed: ${e.message}", e)
            null
        }

        if (prepareIntent != null) {
            // First-time VPN permission required -> collapse shade and launch MainActivity
            val activityIntent = Intent(applicationContext, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_START_VPN_FROM_TILE, true)
            }
            launchActivityAndCollapseCompat(activityIntent)
            return
        }

        // VPN consent already granted -> start foreground service directly from shade
        val startIntent = GoGoVpnService.buildStartIntent(applicationContext, settings)
        try {
            startForegroundService(startIntent)
            applyTileUi(
                state = Tile.STATE_ACTIVE,
                subtitle = getString(R.string.qs_tile_connecting)
            )
        } catch (e: Exception) {
            Log.e(TAG, "startForegroundService from tile failed, falling back to activity: ${e.message}", e)
            val fallbackIntent = Intent(applicationContext, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_START_VPN_FROM_TILE, true)
            }
            launchActivityAndCollapseCompat(fallbackIntent)
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchActivityAndCollapseCompat(intent: Intent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this,
                    2001,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "launchActivityAndCollapseCompat failed: ${e.message}", e)
        }
    }

    private fun syncTileState() {
        val isRunning = GoGoVpnService.serviceRunning.value
        val isConnecting = GoGoVpnService.serviceConnecting.value
        val activeMode = GoGoVpnService.activeMode.value
        val status = GoGoVpnService.serviceStatus.value
        val connectingText = getString(R.string.status_connecting)
        val settings = AppSettingsManager.getInstance(applicationContext)

        if (isConnecting || (isRunning && status == connectingText)) {
            applyTileUi(
                state = Tile.STATE_ACTIVE,
                subtitle = getString(R.string.qs_tile_connecting)
            )
        } else if (!isRunning) {
            applyTileUi(
                state = Tile.STATE_INACTIVE,
                subtitle = if (settings.isTelegramOnlyMode) {
                    getString(R.string.qs_tile_tg_off)
                } else {
                    getString(R.string.qs_tile_off)
                }
            )
        } else if (activeMode == OperationMode.TELEGRAM_ONLY) {
            applyTileUi(
                state = Tile.STATE_ACTIVE,
                subtitle = "TG-прокси :${settings.proxyPort}"
            )
        } else {
            val (displayTitle, _) = settings.resolveStrategy(settings.selectedStrategyName, settings.customArgs)
            val activeSubtitle = displayTitle.takeIf { it.isNotBlank() } ?: getString(R.string.qs_tile_on)
            applyTileUi(
                state = Tile.STATE_ACTIVE,
                subtitle = activeSubtitle
            )
        }
    }

    private fun applyTileUi(state: Int, subtitle: String) {
        val tile = qsTile ?: return
        tile.state = state
        tile.label = getString(R.string.app_name)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_shield)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            tile.stateDescription = subtitle
        }
        tile.updateTile()
    }
}
