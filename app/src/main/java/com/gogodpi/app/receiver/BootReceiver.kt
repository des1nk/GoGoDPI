package com.gogodpi.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.gogodpi.app.model.AppSettingsManager
import com.gogodpi.app.service.GoGoVpnService

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (Intent.ACTION_BOOT_COMPLETED == action || "android.intent.action.QUICKBOOT_POWERON" == action) {
            val settings = AppSettingsManager.getInstance(context)
            if (settings.autoConnectOnBoot) {
                Log.i("BootReceiver", "Device boot detected. Auto-starting GoGoDPI VPN service...")
                val vpnIntent = Intent(context, GoGoVpnService::class.java).apply {
                    this.action = GoGoVpnService.ACTION_START
                    putExtra(GoGoVpnService.EXTRA_STRATEGY, settings.selectedStrategyName)
                    putExtra(GoGoVpnService.EXTRA_PORT, settings.proxyPort)
                    putExtra(GoGoVpnService.EXTRA_SECRET, settings.secretHex)
                    putExtra(GoGoVpnService.EXTRA_CUSTOM_ARGS, settings.customArgs)
                }

                try {
                    context.startForegroundService(vpnIntent)
                } catch (e: Exception) {
                    Log.e("BootReceiver", "Failed to start VPN service on boot: ${e.message}", e)
                }
            }
        }
    }
}
