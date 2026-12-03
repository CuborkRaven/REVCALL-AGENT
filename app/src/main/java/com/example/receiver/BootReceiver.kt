package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.RevCallPreferences
import com.example.service.CallMonitorService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != "com.htc.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val appContext = context.applicationContext
                val preferences = RevCallPreferences(appContext)
                val settings = preferences.settingsFlow.first()
                if (settings.isMonitoringEnabled) {
                    // Refresh monitoringStartedAt on reboot so old recordings are never uploaded
                    preferences.setMonitoringEnabled(
                        enabled = true,
                        startedAtMillis = System.currentTimeMillis()
                    )
                    CallMonitorService.start(appContext)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
