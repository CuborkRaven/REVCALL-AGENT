package com.example.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.model.PhoneExtractor
import kotlin.math.abs

data class ResolvedCallContext(
    val phoneNumber: String = "",
    val contactName: String = "",
    val isStarred: Boolean = false
)

object CallContextResolver {

    private const val CALL_LOG_WINDOW_MS = 120_000L

    fun resolve(
        context: Context,
        fileName: String,
        fileTimestampMillis: Long
    ): ResolvedCallContext {
        var phoneNumber = PhoneExtractor.extract(fileName)
        var contactName = ""
        var isStarred = false

        val hasCallLogPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALL_LOG
        ) == PackageManager.PERMISSION_GRANTED

        if (hasCallLogPermission && fileTimestampMillis > 0L) {
            val fromLog = findNearestCallLogEntry(
                context = context,
                targetTimestampMillis = fileTimestampMillis,
                hintPhone = phoneNumber
            )
            if (fromLog != null) {
                if (phoneNumber.isBlank() && fromLog.phoneNumber.isNotBlank()) {
                    phoneNumber = fromLog.phoneNumber
                }
                if (fromLog.cachedName.isNotBlank()) {
                    contactName = fromLog.cachedName
                }
            }
        }

        val hasContactsPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

        if (hasContactsPermission && phoneNumber.isNotBlank()) {
            val contactMatch = lookupContactByPhone(context, phoneNumber)
            if (contactMatch != null) {
                if (contactMatch.displayName.isNotBlank()) {
                    contactName = contactMatch.displayName
                }
                isStarred = contactMatch.isStarred
            }
        }

        return ResolvedCallContext(
            phoneNumber = phoneNumber,
            contactName = contactName,
            isStarred = isStarred
        )
    }

    private data class CallLogCandidate(
        val phoneNumber: String,
        val cachedName: String,
        val distanceMillis: Long,
        val phoneMatchesHint: Boolean
    )

    private fun findNearestCallLogEntry(
        context: Context,
        targetTimestampMillis: Long,
        hintPhone: String
    ): CallLogCandidate? {
        val hintDigits = hintPhone.filter { it.isDigit() }.takeLast(10)
        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION
        )

        var bestCandidate: CallLogCandidate? = null

        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                val numberCol = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                val nameCol = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val dateCol = cursor.getColumnIndex(CallLog.Calls.DATE)
                val durationCol = cursor.getColumnIndex(CallLog.Calls.DURATION)

                var inspected = 0
                while (cursor.moveToNext() && inspected < 40) {
                    inspected++
                    val callStartMillis = if (dateCol >= 0 && !cursor.isNull(dateCol)) {
                        cursor.getLong(dateCol)
                    } else {
                        0L
                    }
                    if (callStartMillis <= 0L) continue

                    val durationSec = if (durationCol >= 0 && !cursor.isNull(durationCol)) {
                        cursor.getLong(durationCol).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    val callEndMillis = callStartMillis + durationSec * 1000L

                    val distStart = abs(callStartMillis - targetTimestampMillis)
                    val distEnd = abs(callEndMillis - targetTimestampMillis)
                    val minDistance = minOf(distStart, distEnd)

                    if (minDistance > CALL_LOG_WINDOW_MS) {
                        if (callEndMillis < targetTimestampMillis - CALL_LOG_WINDOW_MS) {
                            break
                        }
                        continue
                    }

                    val rawNumber = if (numberCol >= 0 && !cursor.isNull(numberCol)) {
                        cursor.getString(numberCol).orEmpty().trim()
                    } else {
                        ""
                    }
                    val cachedName = if (nameCol >= 0 && !cursor.isNull(nameCol)) {
                        cursor.getString(nameCol).orEmpty().trim()
                    } else {
                        ""
                    }

                    val candidateDigits = rawNumber.filter { it.isDigit() }.takeLast(10)
                    val phoneMatches = hintDigits.isNotEmpty() &&
                        candidateDigits.isNotEmpty() &&
                        hintDigits == candidateDigits

                    val candidate = CallLogCandidate(
                        phoneNumber = rawNumber,
                        cachedName = cachedName,
                        distanceMillis = minDistance,
                        phoneMatchesHint = phoneMatches
                    )

                    val currentBest = bestCandidate
                    if (currentBest == null ||
                        (candidate.phoneMatchesHint && !currentBest.phoneMatchesHint) ||
                        (candidate.phoneMatchesHint == currentBest.phoneMatchesHint &&
                            candidate.distanceMillis < currentBest.distanceMillis)
                    ) {
                        bestCandidate = candidate
                    }
                }
            }
        }

        return bestCandidate
    }

    private data class ContactLookupResult(
        val displayName: String,
        val isStarred: Boolean
    )

    private fun lookupContactByPhone(
        context: Context,
        phoneNumber: String
    ): ContactLookupResult? {
        val lookupUri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(phoneNumber)
        )
        val projection = arrayOf(
            ContactsContract.PhoneLookup.DISPLAY_NAME,
            ContactsContract.PhoneLookup.STARRED
        )

        return runCatching {
            context.contentResolver.query(lookupUri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                    val starredIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.STARRED)
                    val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        cursor.getString(nameIdx).orEmpty().trim()
                    } else {
                        ""
                    }
                    val starred = if (starredIdx >= 0 && !cursor.isNull(starredIdx)) {
                        cursor.getInt(starredIdx) == 1
                    } else {
                        false
                    }
                    ContactLookupResult(displayName = name, isStarred = starred)
                } else {
                    null
                }
            }
        }.getOrNull()
    }
}
