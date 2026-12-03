package com.example.data

import com.example.data.db.CallUploadDao
import com.example.data.db.CallUploadEntity
import com.example.data.db.SentFileEntity
import com.example.model.CallUploadStatus
import kotlinx.coroutines.flow.Flow

class CallUploadRepository(private val dao: CallUploadDao) {

    val latestLogs: Flow<List<CallUploadEntity>> = dao.observeLatestLogs()

    val sentFilesCount: Flow<Int> = dao.observeSentFilesCount()

    suspend fun shouldSkipDuplicate(
        fileName: String,
        fileSize: Long,
        lastModifiedMillis: Long = 0L
    ): Boolean {
        val signature = SentFileEntity.buildSignature(fileName, fileSize)
        if (dao.isMarkedSent(signature)) return true
        if (lastModifiedMillis > 0L && dao.isMarkedSentByNameAndModified(fileName, lastModifiedMillis)) {
            return true
        }
        return dao.hasActiveOrRecentRecord(fileName, fileSize)
    }

    suspend fun getUploadById(id: Long): CallUploadEntity? = dao.getUploadById(id)

    suspend fun enqueueRecord(entry: CallUploadEntity): Long = dao.insertUpload(entry)

    suspend fun updateStatus(
        id: Long,
        status: CallUploadStatus,
        message: String,
        httpCode: Int? = null,
        attemptCount: Int = 0
    ) {
        dao.updateUploadStatus(
            id = id,
            status = status,
            message = message,
            httpCode = httpCode,
            attemptCount = attemptCount
        )
    }

    suspend fun markAsSent(
        fileName: String,
        fileSize: Long,
        lastModifiedMillis: Long = 0L
    ) {
        dao.insertSentFile(
            SentFileEntity(
                fileSignature = SentFileEntity.buildSignature(fileName, fileSize),
                fileName = fileName,
                fileSize = fileSize,
                lastModifiedMillis = lastModifiedMillis
            )
        )
    }

    suspend fun getRecentDiagnosticLogs(): List<CallUploadEntity> = dao.getRecentDiagnosticLogs()

    suspend fun cleanupExpiredLogs(retentionDays: Int): Int {
        val safeDays = retentionDays.coerceIn(1, 365)
        val cutoffMillis = System.currentTimeMillis() - safeDays * 24L * 60L * 60L * 1000L
        return dao.deleteExpiredLogs(cutoffMillis)
    }

    suspend fun clearAllHistory() {
        dao.clearSentFiles()
        dao.clearUploadLogs()
    }
}
