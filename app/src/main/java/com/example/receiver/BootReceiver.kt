package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import com.example.data.RevCallPreferences
import com.example.service.CallMonitorService
import com.example.worker.AgentStatusWorker
import com.example.worker.HeartbeatWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != "com.htc.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }

        val userManager = context.getSystemService(UserManager::class.java)
        if (userManager != null && !userManager.isUserUnlocked) {
            // Credential-encrypted DataStore is unavailable before first unlock; ACTION_BOOT_COMPLETED follows unlock.
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val appContext = context.applicationContext
                val preferences = RevCallPreferences(appContext)
                preferences.ensureDeviceId()
                val settings = preferences.settingsFlow.first()

                if (settings.isMonitoringEnabled) {
                    preferences.setMonitoringEnabled(
                        enabled = true,
                        startedAtMillis = System.currentTimeMillis()
                    )
                    CallMonitorService.startSafely(appContext)
                    HeartbeatWorker.schedule(appContext)

                    val reportedInTime = withTimeoutOrNull(4_500L) {
                        AgentStatusWorker.reportNowOrEnqueue(
                            context = appContext,
                            event = AgentStatusWorker.EVENT_REBOOTED_RESUMED
                        )
                        true
                    } ?: false

                    if (!reportedInTime) {
                        AgentStatusWorker.enqueue(
                            context = appContext,
                            event = AgentStatusWorker.EVENT_REBOOTED_RESUMED
                        )
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
