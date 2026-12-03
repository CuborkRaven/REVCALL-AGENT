package com.example.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.R
import com.example.data.CallUploadRepository
import com.example.data.RevCallPreferences
import com.example.data.RevCallUploader
import com.example.data.UploadResult
import com.example.data.db.RevCallDatabase
import com.example.model.CallFilters
import com.example.model.CallUploadStatus
import com.example.model.WhatsAppUriBuilder
import com.example.service.CallMonitorService
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class UploadWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = applicationContext.getSystemService(NotificationManager::class.java)
            if (manager?.getNotificationChannel(CallMonitorService.CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CallMonitorService.CHANNEL_ID,
                    "Мониторинг записей звонков",
                    NotificationManager.IMPORTANCE_LOW
                )
                manager?.createNotificationChannel(channel)
            }
        }
        val notification = NotificationCompat.Builder(applicationContext, CallMonitorService.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("RevCall Agent")
            .setContentText("Отправка записи звонка...")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                UPLOAD_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(UPLOAD_NOTIFICATION_ID, notification)
        }
    }

    override suspend fun doWork(): Result {
        val uploadId = inputData.getLong(KEY_UPLOAD_ID, -1L)
        if (uploadId <= 0L) return Result.failure()

        val database = RevCallDatabase.getInstance(applicationContext)
        val repository = CallUploadRepository(database.callUploadDao())
        val preferences = RevCallPreferences(applicationContext)
        val uploader = RevCallUploader(applicationContext)

        val record = repository.getUploadById(uploadId) ?: return Result.failure()
        val deviceId = preferences.ensureDeviceId()
        val settings = preferences.settingsFlow.first()

        val attempt = record.attemptCount + 1
        repository.updateStatus(
            id = uploadId,
            status = CallUploadStatus.UPLOADING,
            message = if (attempt > 1) "Повторная отправка (попытка $attempt)..." else "Отправляется...",
            attemptCount = attempt
        )

        val result = uploader.uploadFromSource(
            serverUrl = settings.serverUrl,
            apiKey = settings.apiKey,
            deviceId = deviceId,
            companyName = settings.companyName,
            managerName = settings.managerName,
            phone = record.phone,
            contactName = record.contactName,
            sourceUriOrPath = record.sourceUriOrPath,
            isContentUri = record.isContentUri,
            fileName = record.fileName,
            mimeType = record.mimeType,
            expectedSize = record.fileSize
        )

        return when (result) {
            is UploadResult.Success -> {
                repository.updateStatus(
                    id = uploadId,
                    status = CallUploadStatus.SUCCESS,
                    message = result.message,
                    httpCode = result.responseCode,
                    attemptCount = attempt
                )
                repository.markAsSent(record.fileName, record.fileSize, record.callTimestampMillis)

                if (result.isLostRevenue || result.followUpMessage.isNotBlank()) {
                    showLostRevenueNotification(
                        uploadId = uploadId,
                        phone = record.phone,
                        contactName = record.contactName,
                        summary = result.summary,
                        followUpMessage = result.followUpMessage
                    )
                }
                Result.success()
            }

            is UploadResult.Ignored -> {
                repository.updateStatus(
                    id = uploadId,
                    status = CallUploadStatus.IGNORED,
                    message = result.reason,
                    httpCode = result.responseCode,
                    attemptCount = attempt
                )
                repository.markAsSent(record.fileName, record.fileSize, record.callTimestampMillis)
                Result.success()
            }

            is UploadResult.RetryableError -> {
                if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    repository.updateStatus(
                        id = uploadId,
                        status = CallUploadStatus.QUEUED,
                        message = CallFilters.STATUS_QUEUED_OFFLINE,
                        httpCode = result.responseCode,
                        attemptCount = attempt
                    )
                    Result.retry()
                } else {
                    repository.updateStatus(
                        id = uploadId,
                        status = CallUploadStatus.ERROR,
                        message = result.errorMessage,
                        httpCode = result.responseCode,
                        attemptCount = attempt
                    )
                    Result.failure()
                }
            }

            is UploadResult.FatalError -> {
                repository.updateStatus(
                    id = uploadId,
                    status = CallUploadStatus.ERROR,
                    message = result.errorMessage,
                    httpCode = result.responseCode,
                    attemptCount = attempt
                )
                Result.failure()
            }
        }
    }

    private fun showLostRevenueNotification(
        uploadId: Long,
        phone: String,
        contactName: String,
        summary: String,
        followUpMessage: String
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = applicationContext.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (manager.getNotificationChannel(LOST_REVENUE_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    LOST_REVENUE_CHANNEL_ID,
                    "Упущенные клиенты",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Мгновенные уведомления об упущенной выручке с быстрым переходом в WhatsApp"
                }
                manager.createNotificationChannel(channel)
            }
        }

        val waUrl = WhatsAppUriBuilder.buildWaMeUrl(phone, followUpMessage)
        val whatsappIntent = Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val whatsappPendingIntent = PendingIntent.getActivity(
            applicationContext,
            uploadId.toInt(),
            whatsappIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bodyText = when {
            summary.isNotBlank() -> summary
            contactName.isNotBlank() && phone.isNotBlank() -> "$contactName ($phone)"
            phone.isNotBlank() -> "Клиент $phone — требуется повторный контакт"
            else -> "Обнаружен упущенный клиент — напишите в WhatsApp"
        }

        val notification = NotificationCompat.Builder(applicationContext, LOST_REVENUE_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Упущенный клиент • RevCall")
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(whatsappPendingIntent)
            .addAction(
                0,
                "Написать в WhatsApp",
                whatsappPendingIntent
            )
            .build()

        val notificationId = LOST_REVENUE_NOTIFICATION_BASE + (uploadId % 10_000L).toInt()
        manager.notify(notificationId, notification)
    }

    companion object {
        const val KEY_UPLOAD_ID = "upload_id"
        private const val LOST_REVENUE_CHANNEL_ID = "revcall_lost_revenue_channel"
        private const val UPLOAD_NOTIFICATION_ID = 4002
        private const val LOST_REVENUE_NOTIFICATION_BASE = 5000
        private const val MAX_RETRY_ATTEMPTS = 12

        fun enqueue(context: Context, uploadId: Long) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val workRequest = OneTimeWorkRequestBuilder<UploadWorker>()
                .setInputData(workDataOf(KEY_UPLOAD_ID to uploadId))
                .setConstraints(constraints)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    15L,
                    TimeUnit.SECONDS
                )
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                "revcall_upload_$uploadId",
                ExistingWorkPolicy.REPLACE,
                workRequest
            )
        }
    }
}
