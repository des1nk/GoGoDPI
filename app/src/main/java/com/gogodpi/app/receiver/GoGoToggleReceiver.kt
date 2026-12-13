package com.gogodpi.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gogodpi.app.service.GoGoControlService

/**
 * Broadcast endpoint for external widgets, launchers, and automation tools (ACTION_TOGGLE).
 */
class GoGoToggleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == GoGoControlService.ACTION_TOGGLE ||
            action == GoGoControlService.ACTION_START ||
            action == GoGoControlService.ACTION_STOP
        ) {
            GoGoControlService.handleAction(context, action)
        }
    }
}
