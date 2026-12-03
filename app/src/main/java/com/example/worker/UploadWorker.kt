package com.example.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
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
import com.example.model.CallUploadStatus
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
            companyName = settings.companyName,
            phone = record.phone,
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
                repository.updateStatus(
                    id = uploadId,
                    status = CallUploadStatus.ERROR,
                    message = result.errorMessage,
                    httpCode = result.responseCode,
                    attemptCount = attempt
                )
                if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    Result.retry()
                } else {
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

    companion object {
        const val KEY_UPLOAD_ID = "upload_id"
        private const val UPLOAD_NOTIFICATION_ID = 4002
        private const val MAX_RETRY_ATTEMPTS = 8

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
