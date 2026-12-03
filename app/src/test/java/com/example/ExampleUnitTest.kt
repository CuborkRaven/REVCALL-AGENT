package com.example

import com.example.data.AudioFolderScanner
import com.example.model.AppSettings
import com.example.model.CallFilters
import com.example.model.DeviceIdGenerator
import com.example.model.PermissionSummary
import com.example.model.PhoneExtractor
import com.example.model.RevCallEndpoints
import com.example.model.WhatsAppUriBuilder
import com.example.service.CallMonitorService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun extractsInternationalPhoneFromCallRecordingFilename() {
        assertEquals("+79165550123", PhoneExtractor.extract("Call recording +7 916 555-01-23_20261129.m4a"))
        assertEquals("+79991234567", PhoneExtractor.extract("Запись_звонка_+7(999)123-45-67.mp3"))
        assertEquals("89031112233", PhoneExtractor.extract("20261129_143022_89031112233.amr"))
    }

    @Test
    fun ignoresPureTimestampsAndReturnsEmptyWhenNoPhone() {
        assertEquals("", PhoneExtractor.extract("call_rec_20261129_143022.m4a"))
        assertEquals("", PhoneExtractor.extract("voice_memo_2026-11-29.wav"))
    }

    @Test
    fun matchesCallRecordingPathsAndExcludesMusic() {
        val defaultPath = AppSettings.DEFAULT_SAMSUNG_CALL_FOLDER
        assertTrue(AudioFolderScanner.isCallRecordingPath("Recordings/Call/", null, defaultPath))
        assertTrue(AudioFolderScanner.isCallRecordingPath("Recordings/Record/Call/", null, defaultPath))
        assertTrue(
            AudioFolderScanner.isCallRecordingPath(
                null,
                "/storage/emulated/0/Recordings/Call/Call recording 123.m4a",
                defaultPath
            )
        )
        assertFalse(AudioFolderScanner.isCallRecordingPath("Music/", null, defaultPath))
        assertFalse(
            AudioFolderScanner.isCallRecordingPath(
                "Recordings/Voice Recorder/",
                "/storage/emulated/0/Recordings/Voice Recorder/memo.m4a",
                defaultPath
            )
        )
        assertTrue(
            AudioFolderScanner.isCallRecordingPath(
                "CustomCalls/",
                null,
                "/storage/emulated/0/CustomCalls"
            )
        )
    }

    @Test
    fun rejectsPendingAndTempAudioFiles() {
        assertFalse(AudioFolderScanner.isSupportedAudio(".pending-1733054400-call.m4a", "audio/mp4"))
        assertFalse(AudioFolderScanner.isSupportedAudio("call_recording.tmp", ""))
        assertTrue(AudioFolderScanner.isSupportedAudio("Call recording +79161234567.m4a", ""))
        assertTrue(AudioFolderScanner.isSupportedAudio("rec_01.amr", ""))
    }

    @Test
    fun alignsMonitoringStartTimestampToWholeSeconds() {
        assertEquals(1733054400000L, CallMonitorService.alignStartTimestampToSeconds(1733054400842L))
        assertEquals(0L, CallMonitorService.alignStartTimestampToSeconds(0L))
    }

    @Test
    fun matchesExcludedContactsCaseInsensitively() {
        val exclusions = "Мама, Сестра , Дом"
        assertTrue(CallFilters.matchesExcludedContact("Call recording мама_20261203.m4a", exclusions))
        assertTrue(CallFilters.matchesExcludedContact("Запись_СЕСТРА_+79161112233.m4a", exclusions))
        assertTrue(CallFilters.matchesExcludedContact("дом_1430.amr", exclusions))
        assertFalse(CallFilters.matchesExcludedContact("Call recording Клиент Иван_20261203.m4a", exclusions))
        assertFalse(CallFilters.matchesExcludedContact("Call recording Мама.m4a", "   "))
    }

    @Test
    fun filtersCallsUnder15KbOrUnder6Seconds() {
        assertTrue(CallFilters.isShortOrEmptyCall(sizeBytes = 10_000L, durationMillis = 12_000L))
        assertTrue(CallFilters.isShortOrEmptyCall(sizeBytes = 25_000L, durationMillis = 5_900L))
        assertFalse(CallFilters.isShortOrEmptyCall(sizeBytes = 15L * 1024L, durationMillis = 6_000L))
        assertFalse(CallFilters.isShortOrEmptyCall(sizeBytes = 40_000L, durationMillis = null))
    }

    @Test
    fun buildsNormalizedWhatsAppUrls() {
        assertEquals("79165550123", WhatsAppUriBuilder.normalizePhoneDigits("8 (916) 555-01-23"))
        assertEquals("79991234567", WhatsAppUriBuilder.normalizePhoneDigits("+7 999 123-45-67"))
        assertEquals("79031112233", WhatsAppUriBuilder.normalizePhoneDigits("9031112233"))
        assertEquals("", WhatsAppUriBuilder.normalizePhoneDigits("no digits"))

        val url = WhatsAppUriBuilder.buildWaMeUrl("8 (916) 555-01-23", "Добрый день!")
        assertTrue(url.startsWith("https://wa.me/79165550123?text="))
        assertFalse(url.contains("+"))
    }

    @Test
    fun validatesSystemProtectionSummaryChecklist() {
        val allGood = PermissionSummary(
            hasAudioPermission = true,
            hasAllFilesAccess = false,
            hasContactsPermission = true,
            hasCallLogPermission = true,
            hasNotificationPermission = true,
            isIgnoringBatteryOptimizations = true
        )
        assertTrue(allGood.allSystemProtectionsActive)

        val missingCallLog = allGood.copy(hasCallLogPermission = false)
        assertFalse(missingCallLog.allSystemProtectionsActive)

        val missingBattery = allGood.copy(isIgnoringBatteryOptimizations = false)
        assertFalse(missingBattery.allSystemProtectionsActive)
    }

    @Test
    fun generatesReadableDeviceIdAndResolvesTelemetryEndpoints() {
        assertEquals(
            "Samsung-S26U-A4F912",
            DeviceIdGenerator.generate(manufacturer = "samsung", model = "Samsung S26U", randomSuffix = "a4f912")
        )
        val generated = DeviceIdGenerator.generate(manufacturer = "Google", model = "Pixel 9 Pro")
        assertTrue(generated.startsWith("Google-Pixel-9-Pro-"))
        assertTrue(generated.substringAfterLast("-").length == 6)

        assertEquals(
            "https://revcall.vercel.app/api/agent-status",
            RevCallEndpoints.resolveAgentStatusUrl(AppSettings.DEFAULT_SERVER_URL)
        )
        assertEquals(
            "https://revcall.vercel.app/api/agent-heartbeat",
            RevCallEndpoints.resolveAgentHeartbeatUrl(AppSettings.DEFAULT_SERVER_URL)
        )
    }
}
