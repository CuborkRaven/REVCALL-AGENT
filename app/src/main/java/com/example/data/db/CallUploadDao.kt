package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.model.CallUploadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface CallUploadDao {

    @Query("SELECT * FROM call_uploads ORDER BY callTimestampMillis DESC, id DESC LIMIT 15")
    fun observeLatestLogs(): Flow<List<CallUploadEntity>>

    @Query("SELECT * FROM call_uploads ORDER BY callTimestampMillis DESC, id DESC LIMIT 30")
    suspend fun getRecentDiagnosticLogs(): List<CallUploadEntity>

    @Query("SELECT COUNT(*) FROM sent_files")
    fun observeSentFilesCount(): Flow<Int>

    @Query("SELECT * FROM call_uploads WHERE id = :id LIMIT 1")
    suspend fun getUploadById(id: Long): CallUploadEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM sent_files WHERE fileSignature = :signature)")
    suspend fun isMarkedSent(signature: String): Boolean

    @Query(
        "SELECT EXISTS(SELECT 1 FROM sent_files WHERE fileName = :fileName AND lastModifiedMillis = :lastModifiedMillis AND :lastModifiedMillis > 0)"
    )
    suspend fun isMarkedSentByNameAndModified(fileName: String, lastModifiedMillis: Long): Boolean

    @Query(
        "SELECT EXISTS(SELECT 1 FROM call_uploads WHERE fileName = :fileName AND fileSize = :fileSize AND status IN (:activeStatuses))"
    )
    suspend fun hasActiveOrRecentRecord(
        fileName: String,
        fileSize: Long,
        activeStatuses: List<CallUploadStatus> = listOf(
            CallUploadStatus.QUEUED,
            CallUploadStatus.UPLOADING,
            CallUploadStatus.SUCCESS,
            CallUploadStatus.IGNORED
        )
    ): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUpload(entry: CallUploadEntity): Long

    @Query(
        """
        UPDATE call_uploads
        SET status = :status,
            statusMessage = :message,
            httpCode = :httpCode,
            attemptCount = :attemptCount,
            updatedAtMillis = :updatedAtMillis
        WHERE id = :id
        """
    )
    suspend fun updateUploadStatus(
        id: Long,
        status: CallUploadStatus,
        message: String,
        httpCode: Int?,
        attemptCount: Int,
        updatedAtMillis: Long = System.currentTimeMillis()
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSentFile(sentFile: SentFileEntity)

    @Query(
        """
        DELETE FROM call_uploads
        WHERE callTimestampMillis < :cutoffMillis
          AND status NOT IN (:protectedStatuses)
        """
    )
    suspend fun deleteExpiredLogs(
        cutoffMillis: Long,
        protectedStatuses: List<CallUploadStatus> = listOf(
            CallUploadStatus.QUEUED,
            CallUploadStatus.UPLOADING
        )
    ): Int

    @Query("DELETE FROM call_uploads")
    suspend fun clearUploadLogs()

    @Query("DELETE FROM sent_files")
    suspend fun clearSentFiles()
}
