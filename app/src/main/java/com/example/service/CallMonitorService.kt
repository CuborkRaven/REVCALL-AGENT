package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.FileObserver
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AudioFolderScanner
import com.example.data.CallContextResolver
import com.example.data.CallUploadRepository
import com.example.data.RevCallPreferences
import com.example.data.db.CallUploadEntity
import com.example.data.db.RevCallDatabase
import com.example.model.AppSettings
import com.example.model.CallFilters
import com.example.model.CallUploadStatus
import com.example.model.ScannedAudioFile
import com.example.worker.HeartbeatWorker
import com.example.worker.UploadWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.Collections

class CallMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var preferences: RevCallPreferences
    private lateinit var repository: CallUploadRepository

    private val fileObservers = mutableListOf<FileObserver>()
    private var mediaContentObserver: ContentObserver? = null
    private var observerTriggerJob: Job? = null
    private var periodicScanJob: Job? = null
    private val scanMutex = Mutex()
    private val activeObservedKeys = Collections.synchronizedSet(mutableSetOf<String>())

    @Volatile
    private var latestSettings: AppSettings = AppSettings()

    override fun onCreate() {
        super.onCreate()
        preferences = RevCallPreferences(applicationContext)
        repository = CallUploadRepository(RevCallDatabase.getInstance(applicationContext).callUploadDao())

        createNotificationChannel()
        startForegroundCompat()
        _isRunning.value = true

        serviceScope.launch {
            preferences.ensureDeviceId()
            preferences.ensureMonitoringStartedTimestamp()
            HeartbeatWorker.schedule(applicationContext)
            preferences.settingsFlow.collectLatest { settings ->
                latestSettings = settings
                restartWatcherForSettings(settings)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun restartWatcherForSettings(settings: AppSettings) {
        stopWatchers()
        periodicScanJob?.cancel()

        if (settings.monitoredTreeUri.isNullOrBlank()) {
            startFileObservers(settings.monitoredFolderPath)
            registerMediaStoreObserver()
        } else {
            val treeUri = runCatching { Uri.parse(settings.monitoredTreeUri) }.getOrNull()
            if (treeUri != null) {
                registerSafObserver(treeUri)
            }
        }

        // Periodic 15-second fallback scan + FileObserver recovery if folder was created after start
        periodicScanJob = serviceScope.launch {
            runCatching { repository.cleanupExpiredLogs(settings.logRetentionDays) }
            while (isActive) {
                if (settings.monitoredTreeUri.isNullOrBlank() && fileObservers.isEmpty()) {
                    startFileObservers(settings.monitoredFolderPath)
                }
                processLatestNewCall(settings = settings, skipInitialSettleDelay = false)
                delay(SCAN_INTERVAL_MS)
            }
        }
    }

    private fun startFileObservers(configuredPath: String) {
        val candidatePaths = AudioFolderScanner.buildCandidateLocalPaths(configuredPath)
        val eventMask = FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO

        for (path in candidatePaths) {
            val directory = File(path)
            if (!directory.exists() || !directory.isDirectory || !directory.canRead()) continue

            val observer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                object : FileObserver(directory, eventMask) {
                    override fun onEvent(event: Int, path: String?) {
                        handleObservedFile(directory, path)
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                object : FileObserver(directory.absolutePath, eventMask) {
                    override fun onEvent(event: Int, path: String?) {
                        handleObservedFile(directory, path)
                    }
                }
            }

            runCatching {
                observer.startWatching()
                fileObservers.add(observer)
            }
        }
    }

    private fun registerMediaStoreObserver() {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scheduleDebouncedScan()
            }

            override fun onChange(selfChange: Boolean, uri: Uri?) {
                scheduleDebouncedScan()
            }
        }
        runCatching {
            contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                observer
            )
            mediaContentObserver = observer
        }
    }

    private fun registerSafObserver(treeUri: Uri) {
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scheduleDebouncedScan()
            }

            override fun onChange(selfChange: Boolean, uri: Uri?) {
                scheduleDebouncedScan()
            }
        }
        runCatching {
            contentResolver.registerContentObserver(childrenUri, true, observer)
            mediaContentObserver = observer
        }
    }

    private fun scheduleDebouncedScan() {
        observerTriggerJob?.cancel()
        observerTriggerJob = serviceScope.launch {
            delay(INITIAL_SETTLE_DELAY_MS)
            processLatestNewCall(settings = latestSettings, skipInitialSettleDelay = true)
        }
    }

    private fun handleObservedFile(directory: File, relativeName: String?) {
        val name = relativeName ?: return
        if (!AudioFolderScanner.isSupportedAudio(name, "")) return

        val targetFile = File(directory, name)
        val key = targetFile.absolutePath
        if (!activeObservedKeys.add(key)) return

        serviceScope.launch {
            try {
                // Wait 2.5 seconds before checking stabilization so recorder closes the file cleanly
                delay(INITIAL_SETTLE_DELAY_MS)
                processLatestNewCall(settings = latestSettings, skipInitialSettleDelay = true)
            } finally {
                activeObservedKeys.remove(key)
            }
        }
    }

    private suspend fun processLatestNewCall(
        settings: AppSettings,
        skipInitialSettleDelay: Boolean
    ) {
        scanMutex.withLock {
            val rawStartedAt = if (settings.monitoringStartedAt > 0L) {
                settings.monitoringStartedAt
            } else {
                preferences.ensureMonitoringStartedTimestamp()
            }
            val startedAtFloor = alignStartTimestampToSeconds(rawStartedAt)

            val allFiles = if (!settings.monitoredTreeUri.isNullOrBlank()) {
                val treeUri = runCatching { Uri.parse(settings.monitoredTreeUri) }.getOrNull()
                if (treeUri != null) {
                    AudioFolderScanner.scanSafFolder(applicationContext, treeUri)
                } else {
                    emptyList()
                }
            } else {
                val localFiles = AudioFolderScanner.scanLocalDirectories(settings.monitoredFolderPath)
                val mediaStoreFiles = AudioFolderScanner.scanMediaStoreCallRecordings(
                    context = applicationContext,
                    configuredFolderPath = settings.monitoredFolderPath,
                    minModifiedMillis = startedAtFloor
                )
                mergeScannedFiles(localFiles, mediaStoreFiles)
            }

            // Strictly ignore archive files created before monitoringStartedAt and empty placeholders
            val candidates = allFiles.filter { file ->
                file.lastModified >= startedAtFloor &&
                    file.sizeBytes > 0L &&
                    !repository.shouldSkipDuplicate(file.displayName, file.sizeBytes, file.lastModified)
            }

            if (candidates.isEmpty()) return

            // Pick ONLY the single newest call recording
            val newestFile = candidates.maxByOrNull { it.lastModified } ?: return

            // Mark all earlier unconfirmed files as skipped so no backlog queue is ever created
            val olderCandidates = candidates.filter { it.uri != newestFile.uri }
            for (older in olderCandidates) {
                markSkippedOlderFile(older)
            }

            if (!skipInitialSettleDelay) {
                delay(INITIAL_SETTLE_DELAY_MS)
            }

            // Ensure file size stopped growing (size1 == size2 with 500ms pause)
            val stableSize = awaitStableFileSize(newestFile) ?: return
            if (stableSize <= 0L) return

            val latestModified = refreshLastModified(newestFile)
            if (latestModified < startedAtFloor) return

            if (repository.shouldSkipDuplicate(newestFile.displayName, stableSize, latestModified)) {
                return
            }

            val callContext = CallContextResolver.resolve(
                context = applicationContext,
                fileName = newestFile.displayName,
                fileTimestampMillis = latestModified
            )

            // Local filter 1: personal contact exclusions (filename or resolved contact name)
            if (CallFilters.matchesExcludedContact(newestFile.displayName, settings.excludedContacts) ||
                (callContext.contactName.isNotBlank() &&
                    CallFilters.matchesExcludedContact(callContext.contactName, settings.excludedContacts))
            ) {
                recordLocallyIgnoredCall(
                    audioFile = newestFile,
                    stableSize = stableSize,
                    lastModifiedMillis = latestModified,
                    phone = callContext.phoneNumber,
                    contactName = callContext.contactName,
                    reasonMessage = CallFilters.STATUS_PERSONAL_LOCAL
                )
                return
            }

            // Local filter 2: ignore starred (favorite) contacts if enabled in settings
            if (settings.ignoreStarredContacts && callContext.isStarred) {
                recordLocallyIgnoredCall(
                    audioFile = newestFile,
                    stableSize = stableSize,
                    lastModifiedMillis = latestModified,
                    phone = callContext.phoneNumber,
                    contactName = callContext.contactName,
                    reasonMessage = CallFilters.STATUS_PERSONAL_LOCAL
                )
                return
            }

            // Local filter 3: empty/short calls (< 15 KB or < 6 seconds)
            val durationMillis = AudioFolderScanner.extractDurationMillis(applicationContext, newestFile)
            if (CallFilters.isShortOrEmptyCall(stableSize, durationMillis)) {
                recordLocallyIgnoredCall(
                    audioFile = newestFile,
                    stableSize = stableSize,
                    lastModifiedMillis = latestModified,
                    phone = callContext.phoneNumber,
                    contactName = callContext.contactName,
                    reasonMessage = CallFilters.STATUS_SHORT_CALL
                )
                return
            }

            enqueueSingleCall(
                audioFile = newestFile,
                stableSize = stableSize,
                lastModifiedMillis = latestModified,
                phone = callContext.phoneNumber,
                contactName = callContext.contactName
            )
        }
    }

    private suspend fun awaitStableFileSize(file: ScannedAudioFile): Long? {
        repeat(MAX_STABILITY_CHECKS) {
            val size1 = measureCurrentFileSize(file)
            delay(SIZE_STABILITY_PAUSE_MS)
            val size2 = measureCurrentFileSize(file)
            if (size1 > 0L && size1 == size2) {
                return size2
            }
        }
        return null
    }

    private fun measureCurrentFileSize(file: ScannedAudioFile): Long {
        if (!file.isContentUri) {
            val localFile = File(file.uri.path.orEmpty())
            return if (localFile.exists() && localFile.isFile) localFile.length() else 0L
        }
        val measured = AudioFolderScanner.resolveContentSize(applicationContext, file.uri)
        return if (measured > 0L) measured else file.sizeBytes
    }

    private fun refreshLastModified(file: ScannedAudioFile): Long {
        if (!file.isContentUri) {
            val localFile = File(file.uri.path.orEmpty())
            if (localFile.exists() && localFile.lastModified() > 0L) {
                return localFile.lastModified()
            }
            return file.lastModified
        }

        if (file.uri.authority == MediaStore.AUTHORITY) {
            val queriedSec = runCatching {
                contentResolver.query(
                    file.uri,
                    arrayOf(MediaStore.MediaColumns.DATE_MODIFIED),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                        if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else 0L
                    } else {
                        0L
                    }
                } ?: 0L
            }.getOrDefault(0L)
            if (queriedSec > 0L) return queriedSec * 1000L
        } else {
            val queriedMillis = runCatching {
                contentResolver.query(
                    file.uri,
                    arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                        if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else 0L
                    } else {
                        0L
                    }
                } ?: 0L
            }.getOrDefault(0L)
            if (queriedMillis > 0L) return queriedMillis
        }

        return file.lastModified
    }

    private suspend fun markSkippedOlderFile(file: ScannedAudioFile) {
        if (repository.shouldSkipDuplicate(file.displayName, file.sizeBytes, file.lastModified)) {
            return
        }
        val resolved = CallContextResolver.resolve(applicationContext, file.displayName, file.lastModified)
        recordLocallyIgnoredCall(
            audioFile = file,
            stableSize = file.sizeBytes,
            lastModifiedMillis = file.lastModified,
            phone = resolved.phoneNumber,
            contactName = resolved.contactName,
            reasonMessage = CallFilters.STATUS_SKIPPED_OLDER
        )
    }

    private suspend fun recordLocallyIgnoredCall(
        audioFile: ScannedAudioFile,
        stableSize: Long,
        lastModifiedMillis: Long,
        phone: String,
        contactName: String,
        reasonMessage: String
    ) {
        repository.markAsSent(
            fileName = audioFile.displayName,
            fileSize = stableSize,
            lastModifiedMillis = lastModifiedMillis
        )
        val sourceString = if (audioFile.isContentUri) {
            audioFile.uri.toString()
        } else {
            audioFile.uri.path ?: audioFile.uri.toString()
        }
        repository.enqueueRecord(
            CallUploadEntity(
                fileName = audioFile.displayName,
                fileSize = stableSize,
                sourceUriOrPath = sourceString,
                isContentUri = audioFile.isContentUri,
                mimeType = audioFile.mimeType,
                phone = phone,
                contactName = contactName,
                callTimestampMillis = lastModifiedMillis,
                status = CallUploadStatus.IGNORED,
                statusMessage = reasonMessage
            )
        )
    }

    private suspend fun enqueueSingleCall(
        audioFile: ScannedAudioFile,
        stableSize: Long,
        lastModifiedMillis: Long,
        phone: String,
        contactName: String
    ) {
        val sourceString = if (audioFile.isContentUri) {
            audioFile.uri.toString()
        } else {
            audioFile.uri.path ?: audioFile.uri.toString()
        }

        // Immediately record fileName + lastModified before starting upload so repeated scans never duplicate
        repository.markAsSent(
            fileName = audioFile.displayName,
            fileSize = stableSize,
            lastModifiedMillis = lastModifiedMillis
        )

        val entry = CallUploadEntity(
            fileName = audioFile.displayName,
            fileSize = stableSize,
            sourceUriOrPath = sourceString,
            isContentUri = audioFile.isContentUri,
            mimeType = audioFile.mimeType,
            phone = phone,
            contactName = contactName,
            callTimestampMillis = lastModifiedMillis,
            status = CallUploadStatus.QUEUED,
            statusMessage = CallFilters.STATUS_QUEUED_OFFLINE
        )

        val uploadId = repository.enqueueRecord(entry)
        UploadWorker.enqueue(applicationContext, uploadId)
    }

    private fun stopWatchers() {
        observerTriggerJob?.cancel()
        observerTriggerJob = null
        fileObservers.forEach { observer ->
            runCatching { observer.stopWatching() }
        }
        fileObservers.clear()
        mediaContentObserver?.let { observer ->
            runCatching { contentResolver.unregisterContentObserver(observer) }
        }
        mediaContentObserver = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Мониторинг записей звонков",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Постоянный фоновый контроль папки с записями звонков"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("RevCall Agent")
            .setContentText("Мониторинг звонков активен • Остановка только по паролю в приложении")
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(contentPendingIntent)
            .build()

        notification.flags = notification.flags or
            Notification.FLAG_ONGOING_EVENT or
            Notification.FLAG_NO_CLEAR
        return notification
    }

    override fun onDestroy() {
        _isRunning.value = false
        stopWatchers()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "revcall_monitor_channel"
        private const val NOTIFICATION_ID = 4001
        private const val INITIAL_SETTLE_DELAY_MS = 2_500L
        private const val SIZE_STABILITY_PAUSE_MS = 500L
        private const val MAX_STABILITY_CHECKS = 5
        private const val SCAN_INTERVAL_MS = 15_000L

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        internal fun alignStartTimestampToSeconds(startedAtMillis: Long): Long =
            if (startedAtMillis <= 0L) 0L else (startedAtMillis / 1000L) * 1000L

        internal fun mergeScannedFiles(
            localFiles: List<ScannedAudioFile>,
            mediaStoreFiles: List<ScannedAudioFile>
        ): List<ScannedAudioFile> {
            val mergedByName = LinkedHashMap<String, ScannedAudioFile>()
            for (file in localFiles) {
                mergedByName[file.displayName.lowercase()] = file
            }
            for (mediaFile in mediaStoreFiles) {
                val key = mediaFile.displayName.lowercase()
                val existing = mergedByName[key]
                if (existing == null || (existing.sizeBytes <= 0L && mediaFile.sizeBytes > 0L)) {
                    mergedByName[key] = mediaFile
                }
            }
            return mergedByName.values.sortedByDescending { it.lastModified }
        }

        fun start(context: Context) {
            val intent = Intent(context, CallMonitorService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun startSafely(context: Context): Boolean {
            return runCatching {
                start(context)
                true
            }.getOrDefault(false)
        }

        fun stop(context: Context) {
            val intent = Intent(context, CallMonitorService::class.java)
            context.stopService(intent)
        }
    }
}
