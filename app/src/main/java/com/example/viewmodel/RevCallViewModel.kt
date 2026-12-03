package com.example.viewmodel

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AudioFolderScanner
import com.example.data.CallUploadRepository
import com.example.data.RevCallPreferences
import com.example.data.db.CallUploadEntity
import com.example.data.db.RevCallDatabase
import com.example.model.AppSettings
import com.example.model.PermissionSummary
import com.example.service.CallMonitorService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class BannerMessage(
    val text: String,
    val isError: Boolean = false
)

enum class AdminDialogPurpose {
    UNLOCK_SETTINGS,
    CONFIRM_STOP_MONITORING
}

data class AdminLockState(
    val isSettingsUnlocked: Boolean = false,
    val isUnlockDialogVisible: Boolean = false,
    val dialogPurpose: AdminDialogPurpose = AdminDialogPurpose.UNLOCK_SETTINGS,
    val passwordError: String? = null
)

data class RevCallUiState(
    val settings: AppSettings = AppSettings(),
    val isServiceRunning: Boolean = false,
    val uploadLogs: List<CallUploadEntity> = emptyList(),
    val permissions: PermissionSummary = PermissionSummary(),
    val adminLockState: AdminLockState = AdminLockState(),
    val bannerMessage: BannerMessage? = null
)

class RevCallViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val preferences = RevCallPreferences(appContext)
    private val repository = CallUploadRepository(
        RevCallDatabase.getInstance(appContext).callUploadDao()
    )

    private val permissionSummary = MutableStateFlow(readPermissions())
    private val adminLockState = MutableStateFlow(AdminLockState())
    private val bannerMessage = MutableStateFlow<BannerMessage?>(null)

    @Volatile
    private var isExternalPickerOpen: Boolean = false

    private val uiOverlayFlow = combine(
        permissionSummary,
        adminLockState,
        bannerMessage
    ) { perms, lockState, banner ->
        UiOverlay(perms, lockState, banner)
    }

    val uiState: StateFlow<RevCallUiState> = combine(
        preferences.settingsFlow,
        CallMonitorService.isRunning,
        repository.latestLogs,
        uiOverlayFlow
    ) { settings, isRunning, logs, overlay ->
        RevCallUiState(
            settings = settings,
            isServiceRunning = isRunning,
            uploadLogs = logs,
            permissions = overlay.permissions,
            adminLockState = overlay.adminLockState,
            bannerMessage = overlay.bannerMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RevCallUiState(permissions = readPermissions())
    )

    fun refreshPermissions() {
        permissionSummary.value = readPermissions()
    }

    fun setExternalPickerOpen(open: Boolean) {
        isExternalPickerOpen = open
    }

    fun requestUnlockDialog() {
        adminLockState.value = adminLockState.value.copy(
            isUnlockDialogVisible = true,
            dialogPurpose = AdminDialogPurpose.UNLOCK_SETTINGS,
            passwordError = null
        )
    }

    fun requestStopMonitoringDialog() {
        adminLockState.value = adminLockState.value.copy(
            isUnlockDialogVisible = true,
            dialogPurpose = AdminDialogPurpose.CONFIRM_STOP_MONITORING,
            passwordError = null
        )
    }

    fun dismissUnlockDialog() {
        adminLockState.value = adminLockState.value.copy(
            isUnlockDialogVisible = false,
            passwordError = null
        )
    }

    fun clearAdminPasswordError() {
        if (adminLockState.value.passwordError != null) {
            adminLockState.value = adminLockState.value.copy(passwordError = null)
        }
    }

    fun verifyAdminPassword(enteredPassword: String) {
        val currentPurpose = adminLockState.value.dialogPurpose
        if (enteredPassword == ADMIN_MASTER_PASSWORD) {
            when (currentPurpose) {
                AdminDialogPurpose.UNLOCK_SETTINGS -> {
                    adminLockState.value = AdminLockState(
                        isSettingsUnlocked = true,
                        isUnlockDialogVisible = false,
                        dialogPurpose = AdminDialogPurpose.UNLOCK_SETTINGS,
                        passwordError = null
                    )
                    showBanner("Настройки разблокированы")
                }

                AdminDialogPurpose.CONFIRM_STOP_MONITORING -> {
                    adminLockState.value = adminLockState.value.copy(
                        isUnlockDialogVisible = false,
                        passwordError = null
                    )
                    viewModelScope.launch {
                        preferences.setMonitoringEnabled(false)
                        CallMonitorService.stop(appContext)
                        showBanner("Мониторинг остановлен")
                    }
                }
            }
        } else {
            val errorText = when (currentPurpose) {
                AdminDialogPurpose.UNLOCK_SETTINGS -> "Неверный спецпароль"
                AdminDialogPurpose.CONFIRM_STOP_MONITORING -> "Неверный спецпароль. Остановка запрещена"
            }
            adminLockState.value = adminLockState.value.copy(
                passwordError = errorText
            )
        }
    }

    fun lockSettings(fromLifecycleStop: Boolean = false) {
        if (fromLifecycleStop && isExternalPickerOpen) return
        if (adminLockState.value.isSettingsUnlocked || adminLockState.value.isUnlockDialogVisible) {
            adminLockState.value = AdminLockState(
                isSettingsUnlocked = false,
                isUnlockDialogVisible = false,
                dialogPurpose = AdminDialogPurpose.UNLOCK_SETTINGS,
                passwordError = null
            )
        }
    }

    fun toggleMonitoring() {
        val currentlyRunning = CallMonitorService.isRunning.value
        if (currentlyRunning) {
            requestStopMonitoringDialog()
            return
        }

        viewModelScope.launch {
            val perms = readPermissions()
            permissionSummary.value = perms
            val currentSettings = preferences.settingsFlow.first()
            preferences.setMonitoringEnabled(
                enabled = true,
                startedAtMillis = System.currentTimeMillis()
            )
            CallMonitorService.start(appContext)
            if (!perms.hasAudioPermission &&
                !perms.hasAllFilesAccess &&
                currentSettings.monitoredTreeUri.isNullOrBlank()
            ) {
                showBanner(
                    "Нужен доступ к аудиофайлам или выбор папки для поиска записей",
                    isError = true
                )
            } else {
                showBanner("Мониторинг запущен")
            }
        }
    }

    fun saveConnectionSettings(
        apiKey: String,
        companyName: String,
        excludedContacts: String
    ) {
        if (!adminLockState.value.isSettingsUnlocked) {
            requestUnlockDialog()
            return
        }
        viewModelScope.launch {
            preferences.saveConnectionConfig(
                apiKey = apiKey,
                companyName = companyName,
                excludedContacts = excludedContacts
            )
            adminLockState.value = AdminLockState(isSettingsUnlocked = false)
            showBanner("Настройки сохранены")
        }
    }

    fun selectSafFolder(treeUri: Uri) {
        isExternalPickerOpen = false
        viewModelScope.launch {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val displayName = AudioFolderScanner.resolveFolderDisplayName(appContext, treeUri)
            preferences.saveSafFolder(treeUri.toString(), displayName)
            showBanner("Папка записей обновлена: $displayName")
        }
    }

    fun resetToDefaultSamsungFolder() {
        viewModelScope.launch {
            preferences.resetToDefaultFolder()
            showBanner("Установлена папка по умолчанию: /Recordings/Call")
        }
    }

    fun showBanner(text: String, isError: Boolean = false) {
        bannerMessage.value = BannerMessage(text = text, isError = isError)
    }

    fun dismissBanner() {
        bannerMessage.value = null
    }

    private fun readPermissions(): PermissionSummary {
        val audioPermissionGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_MEDIA_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }

        val allFilesGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            audioPermissionGranted
        }

        val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val powerManager = appContext.getSystemService(PowerManager::class.java)
        val ignoringBattery = powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) ?: true

        return PermissionSummary(
            hasAudioPermission = audioPermissionGranted,
            hasAllFilesAccess = allFilesGranted,
            hasNotificationPermission = notificationsGranted,
            isIgnoringBatteryOptimizations = ignoringBattery
        )
    }

    private data class UiOverlay(
        val permissions: PermissionSummary,
        val adminLockState: AdminLockState,
        val bannerMessage: BannerMessage?
    )

    companion object {
        private const val ADMIN_MASTER_PASSWORD = "Eb8cc.815!"
        const val MASKED_API_KEY_PLACEHOLDER = "••••••••"
    }
}
