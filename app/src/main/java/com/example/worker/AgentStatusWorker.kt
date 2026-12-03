package com.example.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.AgentTelemetryResult
import com.example.data.RevCallPreferences
import com.example.data.RevCallUploader
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class AgentStatusWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val event = inputData.getString(KEY_EVENT).orEmpty().trim()
        if (event.isEmpty()) return Result.failure()

        val preferences = RevCallPreferences(applicationContext)
        val deviceId = preferences.ensureDeviceId()
        val settings = preferences.settingsFlow.first()

        val uploader = RevCallUploader(applicationContext)
        val result = uploader.sendAgentStatus(
            uploadServerUrl = settings.serverUrl,
            apiKey = settings.apiKey,
            deviceId = deviceId,
            companyName = settings.companyName,
            managerName = settings.managerName,
            event = event
        )

        return when (result) {
            is AgentTelemetryResult.Sent -> Result.success()
            is AgentTelemetryResult.RetryableFailure -> {
                if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
            }
            is AgentTelemetryResult.FatalFailure -> Result.failure()
        }
    }

    companion object {
        const val KEY_EVENT = "agent_status_event"
        const val EVENT_STARTED = "started"
        const val EVENT_STOPPED_BY_PASSWORD = "stopped_by_password"
        const val EVENT_REBOOTED_RESUMED = "rebooted_resumed"

        private const val UNIQUE_WORK_NAME = "revcall_agent_status_report"
        private const val MAX_RETRY_ATTEMPTS = 10

        suspend fun reportNowOrEnqueue(context: Context, event: String) {
            val appContext = context.applicationContext
            val preferences = RevCallPreferences(appContext)
            val deviceId = preferences.ensureDeviceId()
            val settings = preferences.settingsFlow.first()

            val uploader = RevCallUploader(appContext)
            val result = uploader.sendAgentStatus(
                uploadServerUrl = settings.serverUrl,
                apiKey = settings.apiKey,
                deviceId = deviceId,
                companyName = settings.companyName,
                managerName = settings.managerName,
                event = event
            )
            if (result is AgentTelemetryResult.RetryableFailure) {
                enqueue(appContext, event)
            }
        }

        fun enqueue(context: Context, event: String) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val workRequest = OneTimeWorkRequestBuilder<AgentStatusWorker>()
                .setInputData(workDataOf(KEY_EVENT to event))
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    15L,
                    TimeUnit.SECONDS
                )
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                workRequest
            )
        }
    }
}
