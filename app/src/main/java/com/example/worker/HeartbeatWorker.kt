package com.example.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.AgentTelemetryResult
import com.example.data.RevCallPreferences
import com.example.data.RevCallUploader
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class HeartbeatWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val preferences = RevCallPreferences(applicationContext)
        val settings = preferences.settingsFlow.first()
        if (!settings.isMonitoringEnabled) {
            return Result.success()
        }

        val deviceId = preferences.ensureDeviceId()
        val uploader = RevCallUploader(applicationContext)
        val result = uploader.sendAgentHeartbeat(
            uploadServerUrl = settings.serverUrl,
            apiKey = settings.apiKey,
            deviceId = deviceId,
            companyName = settings.companyName,
            managerName = settings.managerName
        )

        return when (result) {
            is AgentTelemetryResult.Sent -> Result.success()
            is AgentTelemetryResult.RetryableFailure -> {
                if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.success()
            }
            is AgentTelemetryResult.FatalFailure -> Result.success()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "revcall_agent_heartbeat"
        private const val MAX_RETRY_ATTEMPTS = 3

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<HeartbeatWorker>(
                15L,
                TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    30L,
                    TimeUnit.SECONDS
                )
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
