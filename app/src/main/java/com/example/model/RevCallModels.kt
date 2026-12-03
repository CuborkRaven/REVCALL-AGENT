package com.example.model

import android.net.Uri

import java.util.Locale

data class AppSettings(
    val serverUrl: String = DEFAULT_SERVER_URL,
    val apiKey: String = DEFAULT_API_KEY,
    val companyName: String = DEFAULT_COMPANY_NAME,
    val excludedContacts: String = DEFAULT_EXCLUDED_CONTACTS,
    val monitoredFolderPath: String = DEFAULT_SAMSUNG_CALL_FOLDER,
    val monitoredTreeUri: String? = null,
    val monitoredFolderDisplay: String = DEFAULT_FOLDER_DISPLAY,
    val isMonitoringEnabled: Boolean = false,
    val monitoringStartedAt: Long = 0L
) {
    companion object {
        const val DEFAULT_SERVER_URL = "https://revcall.vercel.app/api/upload-call"
        const val DEFAULT_API_KEY = "tg_key_2026"
        const val DEFAULT_COMPANY_NAME = "TopGarage"
        const val DEFAULT_EXCLUDED_CONTACTS = ""
        const val DEFAULT_SAMSUNG_CALL_FOLDER = "/storage/emulated/0/Recordings/Call"
        const val DEFAULT_FOLDER_DISPLAY = "/Recordings/Call"
    }
}

object CallFilters {
    const val MIN_CALL_FILE_BYTES = 15L * 1024L
    const val MIN_CALL_DURATION_MS = 6_000L

    const val STATUS_SHORT_CALL = "Короткий вызов • Пропущен"
    const val STATUS_PERSONAL_LOCAL = "Личный • Не отправлен"
    const val STATUS_SKIPPED_OLDER = "Пропущен (выбран более свежий звонок)"

    fun parseExclusionKeywords(rawExclusions: String): List<String> =
        rawExclusions
            .split(',', ';', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun matchesExcludedContact(fileName: String, rawExclusions: String): Boolean {
        val keywords = parseExclusionKeywords(rawExclusions)
        if (keywords.isEmpty()) return false
        val normalizedFileName = fileName.lowercase(Locale.getDefault())
        return keywords.any { keyword ->
            normalizedFileName.contains(keyword.lowercase(Locale.getDefault()))
        }
    }

    fun isShortOrEmptyCall(sizeBytes: Long, durationMillis: Long?): Boolean {
        if (sizeBytes < MIN_CALL_FILE_BYTES) return true
        if (durationMillis != null && durationMillis >= 0L && durationMillis < MIN_CALL_DURATION_MS) {
            return true
        }
        return false
    }
}

enum class CallUploadStatus {
    QUEUED,
    UPLOADING,
    SUCCESS,
    IGNORED,
    ERROR
}

data class ScannedAudioFile(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val isContentUri: Boolean
)

data class PermissionSummary(
    val hasAudioPermission: Boolean = false,
    val hasAllFilesAccess: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false
) {
    val allRecommendedGranted: Boolean
        get() = (hasAudioPermission || hasAllFilesAccess) &&
            hasNotificationPermission &&
            isIgnoringBatteryOptimizations
}

object PhoneExtractor {
    private val formattedPhoneRegex = Regex("""(\+?\d[\d\s\-()]{8,17}\d)""")
    private val dateLikeRegex = Regex(
        """^(19|20)\d{6}$|^(19|20)\d{2}[-_.](0[1-9]|1[0-2])[-_.](0[1-9]|[12]\d|3[01])$"""
    )

    fun extract(fileName: String): String {
        val baseName = fileName.substringBeforeLast('.')
        val candidates = formattedPhoneRegex.findAll(baseName)
            .map { it.value.trim() }
            .toList()

        for (candidate in candidates) {
            if (dateLikeRegex.matches(candidate)) continue
            val hasPlus = candidate.startsWith("+")
            val digitsOnly = candidate.filter { it.isDigit() }
            if (!hasPlus && digitsOnly.length == 14 && digitsOnly.startsWith("20")) continue
            if (!hasPlus && digitsOnly.length == 8 && digitsOnly.startsWith("20")) continue
            if (digitsOnly.length in 10..15) {
                return if (hasPlus) "+$digitsOnly" else digitsOnly
            }
        }

        val localMatch = Regex("""(?:^|[^\d])(\d{7})(?:[^\d]|$)""").find(baseName)
        if (localMatch != null) {
            return localMatch.groupValues[1]
        }

        return ""
    }
}
