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
                Log.i("BootReceiver", "Device boot detected. Auto-starting GoGoDPI (${settings.operationMode.name})...")
                val startIntent = GoGoVpnService.buildStartIntent(context, settings)

                try {
                    context.startForegroundService(startIntent)
                } catch (e: Exception) {
                    Log.e("BootReceiver", "Failed to start service on boot: ${e.message}", e)
                }
            }
        }
    }
}
