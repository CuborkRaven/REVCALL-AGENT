package com.example.model

import android.net.Uri
import android.os.Build
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Locale

data class AppSettings(
    val deviceId: String = "",
    val serverUrl: String = DEFAULT_SERVER_URL,
    val apiKey: String = DEFAULT_API_KEY,
    val companyName: String = DEFAULT_COMPANY_NAME,
    val managerName: String = DEFAULT_MANAGER_NAME,
    val excludedContacts: String = DEFAULT_EXCLUDED_CONTACTS,
    val ignoreStarredContacts: Boolean = DEFAULT_IGNORE_STARRED_CONTACTS,
    val logRetentionDays: Int = DEFAULT_LOG_RETENTION_DAYS,
    val monitoredFolderPath: String = DEFAULT_SAMSUNG_CALL_FOLDER,
    val monitoredTreeUri: String? = null,
    val monitoredFolderDisplay: String = DEFAULT_FOLDER_DISPLAY,
    val isMonitoringEnabled: Boolean = false,
    val monitoringStartedAt: Long = 0L
) {
    companion object {
        const val DEFAULT_SERVER_URL = "https://revcall.vercel.app/api/upload-call"
        const val DEFAULT_AGENT_STATUS_URL = "https://revcall.vercel.app/api/agent-status"
        const val DEFAULT_AGENT_HEARTBEAT_URL = "https://revcall.vercel.app/api/agent-heartbeat"
        const val DEFAULT_API_KEY = "tg_key_2026"
        const val DEFAULT_COMPANY_NAME = "TopGarage"
        const val DEFAULT_MANAGER_NAME = ""
        const val DEFAULT_EXCLUDED_CONTACTS = ""
        const val DEFAULT_IGNORE_STARRED_CONTACTS = false
        const val DEFAULT_LOG_RETENTION_DAYS = 14
        const val DEFAULT_SAMSUNG_CALL_FOLDER = "/storage/emulated/0/Recordings/Call"
        const val DEFAULT_FOLDER_DISPLAY = "/Recordings/Call"
    }
}

object RevCallEndpoints {
    fun resolveAgentStatusUrl(uploadServerUrl: String): String =
        replaceUploadSuffix(uploadServerUrl, "/api/agent-status", AppSettings.DEFAULT_AGENT_STATUS_URL)

    fun resolveAgentHeartbeatUrl(uploadServerUrl: String): String =
        replaceUploadSuffix(uploadServerUrl, "/api/agent-heartbeat", AppSettings.DEFAULT_AGENT_HEARTBEAT_URL)

    private fun replaceUploadSuffix(
        uploadServerUrl: String,
        targetPath: String,
        fallbackUrl: String
    ): String {
        val trimmed = uploadServerUrl.trim().trimEnd('/')
        if (trimmed.isEmpty() || (!trimmed.startsWith("http://") && !trimmed.startsWith("https://"))) {
            return fallbackUrl
        }
        if (trimmed.endsWith("/api/upload-call", ignoreCase = true)) {
            return trimmed.dropLast("/api/upload-call".length) + targetPath
        }
        val parsed = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return fallbackUrl
        val scheme = parsed.scheme ?: return fallbackUrl
        val host = parsed.host ?: return fallbackUrl
        val portSuffix = if (parsed.port != -1) ":${parsed.port}" else ""
        return "$scheme://$host$portSuffix$targetPath"
    }
}

object DeviceIdGenerator {
    private const val SUFFIX_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val secureRandom = SecureRandom()

    fun generate(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        randomSuffix: String? = null
    ): String {
        val cleanManufacturer = sanitizeToken(manufacturer)
            .replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
            }
        var cleanModel = sanitizeToken(model)
        if (cleanManufacturer.isNotEmpty() &&
            cleanModel.startsWith(cleanManufacturer, ignoreCase = true)
        ) {
            cleanModel = cleanModel.drop(cleanManufacturer.length).trimStart('-')
        }

        val prefix = listOf(cleanManufacturer, cleanModel)
            .filter { it.isNotEmpty() }
            .joinToString("-")
            .ifEmpty { "Android" }
            .take(22)
            .trimEnd('-')

        val suffix = randomSuffix?.take(6)?.uppercase(Locale.US)
            ?.takeIf { it.length == 6 }
            ?: buildString(6) {
                repeat(6) {
                    append(SUFFIX_CHARS[secureRandom.nextInt(SUFFIX_CHARS.length)])
                }
            }

        return "$prefix-$suffix"
    }

    private fun sanitizeToken(raw: String): String {
        return raw.trim()
            .replace(Regex("[^A-Za-z0-9]+"), "-")
            .trim('-')
    }
}

object CallFilters {
    const val MIN_CALL_FILE_BYTES = 15L * 1024L
    const val MIN_CALL_DURATION_MS = 6_000L

    const val STATUS_SHORT_CALL = "Короткий вызов • Пропущен"
    const val STATUS_PERSONAL_LOCAL = "Личный • Не отправлен"
    const val STATUS_SKIPPED_OLDER = "Пропущен (выбран более свежий звонок)"
    const val STATUS_QUEUED_OFFLINE = "В очереди • Ожидает сеть"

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

object WhatsAppUriBuilder {
    fun normalizePhoneDigits(rawPhone: String): String {
        val trimmed = rawPhone.trim()
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        return when {
            digits.length == 11 && digits.startsWith("8") -> "7${digits.drop(1)}"
            digits.length == 10 && digits.startsWith("9") -> "7$digits"
            else -> digits
        }
    }

    fun buildWaMeUrl(rawPhone: String, followUpMessage: String): String {
        val normalizedDigits = normalizePhoneDigits(rawPhone)
        val encodedText = URLEncoder.encode(followUpMessage.trim(), "UTF-8")
            .replace("+", "%20")
        return buildString {
            append("https://wa.me/")
            append(normalizedDigits)
            if (encodedText.isNotEmpty()) {
                append("?text=")
                append(encodedText)
            }
        }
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
    val hasContactsPermission: Boolean = false,
    val hasCallLogPermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false
) {
    val hasAudioOrStorageAccess: Boolean
        get() = hasAudioPermission || hasAllFilesAccess

    val hasContactsAndCallLogAccess: Boolean
        get() = hasContactsPermission && hasCallLogPermission

    val allSystemProtectionsActive: Boolean
        get() = hasAudioOrStorageAccess &&
            hasContactsAndCallLogAccess &&
            isIgnoringBatteryOptimizations &&
            hasNotificationPermission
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
