package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.CallUploadStatus

@Entity(tableName = "call_uploads")
data class CallUploadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val fileName: String,
    val fileSize: Long,
    val sourceUriOrPath: String,
    val isContentUri: Boolean,
    val mimeType: String,
    val phone: String,
    val contactName: String = "",
    val callTimestampMillis: Long,
    val status: CallUploadStatus,
    val statusMessage: String,
    val httpCode: Int? = null,
    val attemptCount: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "sent_files")
data class SentFileEntity(
    @PrimaryKey val fileSignature: String,
    val fileName: String,
    val fileSize: Long,
    val lastModifiedMillis: Long = 0L,
    val sentAtMillis: Long = System.currentTimeMillis()
) {
    companion object {
        fun buildSignature(fileName: String, fileSize: Long): String = "${fileName}::${fileSize}"
    }
}
