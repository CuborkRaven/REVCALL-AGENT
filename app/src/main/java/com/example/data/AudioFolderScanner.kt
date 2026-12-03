package com.example.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.example.model.AppSettings
import com.example.model.ScannedAudioFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object AudioFolderScanner {

    val SUPPORTED_EXTENSIONS = setOf("m4a", "mp3", "amr", "wav", "aac", "3gp")

    private const val MAX_TRAVERSAL_DEPTH = 4

    suspend fun scanLocalDirectories(configuredPath: String): List<ScannedAudioFile> =
        withContext(Dispatchers.IO) {
            val pathsToScan = buildCandidateLocalPaths(configuredPath)
            val seenPaths = HashSet<String>()
            val results = mutableListOf<ScannedAudioFile>()

            for (path in pathsToScan) {
                val dir = File(path)
                if (!dir.exists() || !dir.isDirectory || !dir.canRead()) continue

                val queue = ArrayDeque<Pair<File, Int>>()
                queue.add(dir to 0)

                while (queue.isNotEmpty()) {
                    val (currentDir, depth) = queue.removeFirst()
                    val children = currentDir.listFiles() ?: continue
                    for (child in children) {
                        if (child.isDirectory) {
                            if (depth < MAX_TRAVERSAL_DEPTH) {
                                queue.add(child to (depth + 1))
                            }
                        } else if (child.isFile &&
                            child.length() > 0L &&
                            isSupportedAudio(child.name, "") &&
                            seenPaths.add(child.absolutePath)
                        ) {
                            results.add(
                                ScannedAudioFile(
                                    uri = Uri.fromFile(child),
                                    displayName = child.name,
                                    mimeType = resolveMimeType(child.name, ""),
                                    sizeBytes = child.length(),
                                    lastModified = child.lastModified(),
                                    isContentUri = false
                                )
                            )
                        }
                    }
                }
            }

            results.sortedByDescending { it.lastModified }
        }

    suspend fun scanMediaStoreCallRecordings(
        context: Context,
        configuredFolderPath: String,
        minModifiedMillis: Long = 0L
    ): List<ScannedAudioFile> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
                add(MediaStore.Audio.Media.IS_PENDING)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
        val results = mutableListOf<ScannedAudioFile>()

        runCatching {
            resolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val modIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
                val addedIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val relPathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else {
                    -1
                }
                val pendingIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.IS_PENDING)
                } else {
                    -1
                }

                while (cursor.moveToNext()) {
                    if (idIdx < 0 || nameIdx < 0) continue
                    if (pendingIdx >= 0 && cursor.getInt(pendingIdx) != 0) continue

                    val id = cursor.getLong(idIdx)
                    val displayName = cursor.getString(nameIdx) ?: continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "" else ""
                    if (!isSupportedAudio(displayName, mime)) continue

                    val relPath = if (relPathIdx >= 0) cursor.getString(relPathIdx) else null
                    val dataPath = if (dataIdx >= 0) cursor.getString(dataIdx) else null
                    if (!isCallRecordingPath(relPath, dataPath, configuredFolderPath)) continue

                    val modSec = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                    val addedSec = if (addedIdx >= 0) cursor.getLong(addedIdx) else 0L
                    val modifiedMillis = when {
                        modSec > 0L -> modSec * 1000L
                        addedSec > 0L -> addedSec * 1000L
                        else -> 0L
                    }
                    if (minModifiedMillis > 0L && modifiedMillis < minModifiedMillis) continue

                    val contentUri = ContentUris.withAppendedId(collection, id)
                    var sizeBytes = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        cursor.getLong(sizeIdx)
                    } else {
                        0L
                    }
                    if (sizeBytes <= 0L) {
                        sizeBytes = resolveContentSize(context, contentUri)
                    }

                    results.add(
                        ScannedAudioFile(
                            uri = contentUri,
                            displayName = displayName,
                            mimeType = resolveMimeType(displayName, mime),
                            sizeBytes = sizeBytes,
                            lastModified = modifiedMillis,
                            isContentUri = true
                        )
                    )
                }
            }
        }

        results.sortedByDescending { it.lastModified }
    }

    suspend fun scanSafFolder(context: Context, treeUri: Uri): List<ScannedAudioFile> =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                ?: return@withContext emptyList()

            val results = mutableListOf<ScannedAudioFile>()
            val queue = ArrayDeque<Pair<String, Int>>()
            queue.add(rootDocId to 0)

            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )

            while (queue.isNotEmpty()) {
                val (currentDocId, depth) = queue.removeFirst()
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)

                runCatching {
                    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                        val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                        val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                        val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                        while (cursor.moveToNext()) {
                            if (idIdx < 0 || nameIdx < 0) continue
                            val docId = cursor.getString(idIdx) ?: continue
                            val name = cursor.getString(nameIdx) ?: continue
                            val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "" else ""
                            var size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                                cursor.getLong(sizeIdx)
                            } else {
                                0L
                            }
                            val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) {
                                cursor.getLong(modIdx)
                            } else {
                                0L
                            }

                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                if (depth < MAX_TRAVERSAL_DEPTH) {
                                    queue.add(docId to (depth + 1))
                                }
                            } else if (isSupportedAudio(name, mime)) {
                                val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                if (size <= 0L) {
                                    size = resolveContentSize(context, fileUri)
                                }
                                val resolvedMime = resolveMimeType(name, mime)
                                results.add(
                                    ScannedAudioFile(
                                        uri = fileUri,
                                        displayName = name,
                                        mimeType = resolvedMime,
                                        sizeBytes = size,
                                        lastModified = modified,
                                        isContentUri = true
                                    )
                                )
                            }
                        }
                    }
                }
            }

            results.sortedByDescending { it.lastModified }
        }

    fun resolveContentSize(context: Context, uri: Uri): Long {
        val queried = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else 0L
                } else {
                    0L
                }
            } ?: 0L
        }.getOrDefault(0L)

        if (queried > 0L) return queried

        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                if (afd.length > 0L) afd.length else 0L
            } ?: 0L
        }.getOrDefault(0L)
    }

    suspend fun extractDurationMillis(context: Context, file: ScannedAudioFile): Long? =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            val retrieverDuration = try {
                if (file.isContentUri) {
                    retriever.setDataSource(context, file.uri)
                } else {
                    retriever.setDataSource(file.uri.path.orEmpty())
                }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }

            if (retrieverDuration != null && retrieverDuration >= 0L) {
                return@withContext retrieverDuration
            }

            if (file.isContentUri && file.uri.authority == MediaStore.AUTHORITY) {
                return@withContext runCatching {
                    context.contentResolver.query(
                        file.uri,
                        arrayOf(MediaStore.Audio.Media.DURATION),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                            if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
                        } else {
                            null
                        }
                    }
                }.getOrNull()
            }

            null
        }

    fun resolveFolderDisplayName(context: Context, treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (docId != null) {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            runCatching {
                context.contentResolver.query(
                    docUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
            val trailing = docId.substringAfterLast(':').substringAfterLast('/')
            if (trailing.isNotBlank()) return "/$trailing"
        }
        return treeUri.lastPathSegment?.substringAfterLast(':') ?: "Выбранная папка"
    }

    suspend fun resolveSingleUri(context: Context, uri: Uri): ScannedAudioFile =
        withContext(Dispatchers.IO) {
            if (uri.scheme == "file") {
                val file = File(uri.path.orEmpty())
                return@withContext ScannedAudioFile(
                    uri = uri,
                    displayName = file.name.ifEmpty { "call_${System.currentTimeMillis()}.m4a" },
                    mimeType = resolveMimeType(file.name, ""),
                    sizeBytes = file.length(),
                    lastModified = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                    isContentUri = false
                )
            }

            var displayName: String? = null
            var sizeBytes = 0L

            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIndex >= 0) displayName = cursor.getString(nameIndex)
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                            sizeBytes = cursor.getLong(sizeIndex)
                        }
                    }
                }
            }

            if (sizeBytes <= 0L) {
                sizeBytes = resolveContentSize(context, uri)
            }

            val finalName = displayName?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "call_${System.currentTimeMillis()}.m4a"
            val rawMime = context.contentResolver.getType(uri) ?: ""
            val resolvedMime = resolveMimeType(finalName, rawMime)

            ScannedAudioFile(
                uri = uri,
                displayName = finalName,
                mimeType = resolvedMime,
                sizeBytes = sizeBytes,
                lastModified = System.currentTimeMillis(),
                isContentUri = true
            )
        }

    internal fun buildCandidateLocalPaths(configuredPath: String): List<String> {
        val candidates = linkedSetOf<String>()
        val trimmed = configuredPath.trim()
        if (trimmed.isNotEmpty()) {
            candidates.add(trimmed)
        }
        if (trimmed.isEmpty() || trimmed == AppSettings.DEFAULT_SAMSUNG_CALL_FOLDER) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val recordingsRoot = Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_RECORDINGS
                )
                candidates.add(File(recordingsRoot, "Call").absolutePath)
            }
            candidates.add("/storage/emulated/0/Recordings/Call")
            candidates.add("/storage/emulated/0/Recordings/Record/Call")
            candidates.add("/storage/emulated/0/Call")
        }
        return candidates.toList()
    }

    internal fun isCallRecordingPath(
        relativePath: String?,
        dataPath: String?,
        configuredFolderPath: String
    ): Boolean {
        val normalizedConfig = configuredFolderPath.trim().trimEnd('/').lowercase()
        val normalizedRel = relativePath.orEmpty().replace('\\', '/').trim('/').lowercase()
        val normalizedDataParent = dataPath.orEmpty()
            .replace('\\', '/')
            .substringBeforeLast('/', "")
            .trimEnd('/')
            .lowercase()

        val isDefaultFolder = normalizedConfig.isEmpty() ||
            normalizedConfig == AppSettings.DEFAULT_SAMSUNG_CALL_FOLDER.lowercase()

        if (!isDefaultFolder) {
            val configSuffix = normalizedConfig
                .removePrefix("/storage/emulated/0/")
                .removePrefix("/sdcard/")
                .trim('/')
            if (normalizedDataParent == normalizedConfig || normalizedDataParent.startsWith("$normalizedConfig/")) {
                return true
            }
            if (configSuffix.isNotEmpty() &&
                (normalizedRel == configSuffix || normalizedRel.startsWith("$configSuffix/"))
            ) {
                return true
            }
            return false
        }

        val defaultRelativeMatches = setOf(
            "recordings/call",
            "recordings/record/call",
            "call",
            "sounds/callrecord",
            "miui/sound_recorder/call_rec"
        )
        if (normalizedRel in defaultRelativeMatches ||
            normalizedRel.startsWith("recordings/call/") ||
            normalizedRel.startsWith("recordings/record/call/") ||
            normalizedRel.contains("/call_rec") ||
            normalizedRel.contains("call recordings") ||
            normalizedRel.contains("callrecord")
        ) {
            return true
        }

        return normalizedDataParent.endsWith("/recordings/call") ||
            normalizedDataParent.contains("/recordings/call/") ||
            normalizedDataParent.endsWith("/recordings/record/call") ||
            normalizedDataParent.endsWith("/call") ||
            normalizedDataParent.contains("/call_rec") ||
            normalizedDataParent.contains("/callrecord") ||
            normalizedDataParent.contains("/call recordings")
    }

    fun isSupportedAudio(fileName: String, mimeType: String): Boolean {
        val trimmedName = fileName.trim()
        if (trimmedName.isEmpty() || trimmedName.startsWith(".")) return false
        val lower = trimmedName.lowercase()
        if (lower.endsWith(".tmp") || lower.endsWith(".part")) return false

        val ext = lower.substringAfterLast('.', "")
        if (ext in SUPPORTED_EXTENSIONS) return true
        return mimeType.startsWith("audio/")
    }

    fun resolveMimeType(fileName: String, rawMime: String): String {
        if (rawMime.startsWith("audio/")) return rawMime
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "m4a" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "amr" -> "audio/amr"
            "wav" -> "audio/wav"
            "aac" -> "audio/aac"
            "3gp" -> "audio/3gpp"
            "ogg" -> "audio/ogg"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "audio/mp4"
        }
    }
}
