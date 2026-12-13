package com.gogodpi.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Binder
import android.os.IBinder
import android.util.Log
import com.gogodpi.app.MainActivity
import com.gogodpi.app.model.AppSettingsManager
import com.gogodpi.app.model.OperationMode

/**
 * Clean, zero-UI external control endpoint for launchers, widgets, and Quick Settings.
 *
 * When a foreground app (e.g. TV Home launcher) binds to this service with BIND_AUTO_CREATE,
 * Android grants PROCESS_STATE_BOUND_TOP (foreground-start capability), allowing
 * startForegroundService(GoGoVpnService) directly on Android 12-16 without opening any UI
 * and without requiring battery-optimization whitelisting.
 */
class GoGoControlService : Service() {

    companion object {
        private const val TAG = "GoGoControl"
        const val ACTION_TOGGLE = "com.gogodpi.app.ACTION_TOGGLE"
        const val ACTION_START = "com.gogodpi.app.ACTION_START"
        const val ACTION_STOP = "com.gogodpi.app.ACTION_STOP"

        fun handleAction(context: Context, action: String?): Boolean {
            val appCtx = context.applicationContext
            val settings = AppSettingsManager.getInstance(appCtx)
            val isRunning = GoGoVpnService.serviceRunning.value || GoGoVpnService.serviceConnecting.value

            val shouldStop = when (action) {
                ACTION_STOP -> true
                ACTION_START -> false
                else -> isRunning
            }

            if (shouldStop) {
                if (!isRunning) return true
                val stopIntent = Intent(appCtx, GoGoVpnService::class.java).apply {
                    this.action = GoGoVpnService.ACTION_STOP
                }
                return try {
                    appCtx.startService(stopIntent)
                    GoGoQuickSettingsTileService.requestTileUpdate(appCtx)
                    Log.i(TAG, "Direct background STOP sent to GoGoVpnService")
                    true
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to stop GoGoVpnService: ${e.message}", e)
                    false
                }
            }

            if (isRunning) return true

            if (settings.isTelegramOnlyMode) {
                val startIntent = GoGoVpnService.buildStartIntent(appCtx, settings, OperationMode.TELEGRAM_ONLY)
                return startForegroundOrFallback(appCtx, startIntent)
            }

            val prepareIntent = try {
                VpnService.prepare(appCtx)
            } catch (e: Exception) {
                Log.e(TAG, "VpnService.prepare failed: ${e.message}", e)
                null
            }

            if (prepareIntent != null) {
                // One-time Android VPN consent required (e.g. first run or after switching from another VPN app).
                Log.i(TAG, "VPN consent required; launching consent flow with auto-return")
                launchConsentActivity(appCtx)
                return true
            }

            val startIntent = GoGoVpnService.buildStartIntent(appCtx, settings)
            return startForegroundOrFallback(appCtx, startIntent)
        }

        private fun startForegroundOrFallback(appCtx: Context, startIntent: Intent): Boolean {
            return try {
                appCtx.startForegroundService(startIntent)
                GoGoQuickSettingsTileService.requestTileUpdate(appCtx)
                Log.i(TAG, "Direct background START sent to GoGoVpnService")
                true
            } catch (e: Exception) {
                Log.w(TAG, "Background FGS start rejected (${e.javaClass.simpleName}), falling back to activity", e)
                launchConsentActivity(appCtx)
                false
            }
        }

        private fun launchConsentActivity(appCtx: Context) {
            try {
                val activityIntent = Intent(appCtx, MainActivity::class.java).apply {
                    action = Intent.ACTION_MAIN
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_START_VPN_FROM_TILE, true)
                    putExtra(MainActivity.EXTRA_AUTO_FINISH_AFTER_TILE_START, true)
                }
                appCtx.startActivity(activityIntent)
            } catch (e: Exception) {
                Log.e(TAG, "Fallback activity launch failed: ${e.message}", e)
            }
        }
    }

    private val binder = Binder()

    override fun onBind(intent: Intent?): IBinder {
        handleAction(this, intent?.action ?: ACTION_TOGGLE)
        return binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        handleAction(this, intent?.action ?: ACTION_TOGGLE)
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
