package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.example.model.CallUploadStatus

class CallUploadConverters {
    @TypeConverter
    fun fromStatus(status: CallUploadStatus): String = status.name

    @TypeConverter
    fun toStatus(value: String): CallUploadStatus =
        runCatching { CallUploadStatus.valueOf(value) }.getOrDefault(CallUploadStatus.ERROR)
}

@Database(
    entities = [CallUploadEntity::class, SentFileEntity::class],
    version = 3,
    exportSchema = false
)
@TypeConverters(CallUploadConverters::class)
abstract class RevCallDatabase : RoomDatabase() {

    abstract fun callUploadDao(): CallUploadDao

    companion object {
        @Volatile
        private var INSTANCE: RevCallDatabase? = null

        fun getInstance(context: Context): RevCallDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RevCallDatabase::class.java,
                    "revcall_agent.db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
