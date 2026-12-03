package com.example.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.AdminPasswordDialog
import com.example.ui.components.AnimatedStaggeredEntry
import com.example.ui.components.CallAuditFeedSection
import com.example.ui.components.ConnectionSettingsCard
import com.example.ui.components.MonitoringControlCard
import com.example.ui.components.RevCallEntrySplash
import com.example.ui.components.StatusBanner
import com.example.ui.theme.BeigeBackground
import com.example.viewmodel.AdminDialogPurpose
import com.example.viewmodel.RevCallViewModel
import kotlinx.coroutines.delay

@Composable
fun RevCallScreen(
    viewModel: RevCallViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showSplash by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        if (showSplash) {
            delay(1350L)
            showSplash = false
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissions()
        viewModel.setExternalPickerOpen(false)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viewModel.lockSettings(fromLifecycleStop = true)
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.setExternalPickerOpen(false)
        if (treeUri != null) {
            viewModel.selectSafFolder(treeUri)
        }
    }

    val settingsResultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissions()
    }

    val runtimePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            val manageIntent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            runCatching { settingsResultLauncher.launch(manageIntent) }
                .onFailure {
                    runCatching {
                        settingsResultLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                }
        } else {
            val powerManager = context.getSystemService(PowerManager::class.java)
            val isIgnoringBattery = powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true
            if (!isIgnoringBattery) {
                val batteryIntent = Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${context.packageName}")
                )
                runCatching { settingsResultLauncher.launch(batteryIntent) }
            }
        }
    }

    fun requestAllMonitoringPermissions() {
        val toRequest = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }.toTypedArray()

        runtimePermissionsLauncher.launch(toRequest)
    }

    if (uiState.adminLockState.isUnlockDialogVisible) {
        val (dialogTitle, dialogSubtitle) = when (uiState.adminLockState.dialogPurpose) {
            AdminDialogPurpose.CONFIRM_STOP_MONITORING ->
                "Подтверждение остановки" to "Введите спецпароль для остановки фонового мониторинга"
            AdminDialogPurpose.UNLOCK_SETTINGS ->
                "Доступ администратора" to "Введите спецпароль для редактирования настроек подключения"
        }
        AdminPasswordDialog(
            title = dialogTitle,
            subtitle = dialogSubtitle,
            passwordError = uiState.adminLockState.passwordError,
            onPasswordInputChanged = viewModel::clearAdminPasswordError,
            onDismiss = viewModel::dismissUnlockDialog,
            onConfirm = viewModel::verifyAdminPassword
        )
    }

    AnimatedContent(
        targetState = showSplash,
        transitionSpec = {
            (fadeIn(tween(420, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.96f, animationSpec = tween(420, easing = FastOutSlowInEasing)) +
                slideInVertically(animationSpec = tween(420, easing = FastOutSlowInEasing)) { it / 20 })
                .togetherWith(
                    fadeOut(tween(300, easing = FastOutSlowInEasing)) +
                        scaleOut(targetScale = 1.04f, animationSpec = tween(300, easing = FastOutSlowInEasing))
                )
        },
        modifier = modifier.fillMaxSize(),
        label = "splash_to_dashboard"
    ) { isSplashVisible ->
        if (isSplashVisible) {
            RevCallEntrySplash()
        } else {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = BeigeBackground,
                contentWindowInsets = WindowInsets.safeDrawing
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BeigeBackground)
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item(key = "monitoring_control") {
                            AnimatedStaggeredEntry(index = 0) {
                                MonitoringControlCard(
                                    isServiceRunning = uiState.isServiceRunning,
                                    permissions = uiState.permissions,
                                    onToggleMonitoring = viewModel::toggleMonitoring,
                                    onGrantPermissionsClick = { requestAllMonitoringPermissions() }
                                )
                            }
                        }

                        item(key = "status_banner") {
                            StatusBanner(
                                banner = uiState.bannerMessage,
                                onDismiss = viewModel::dismissBanner
                            )
                        }

                        item(key = "connection_settings") {
                            AnimatedStaggeredEntry(index = 1) {
                                ConnectionSettingsCard(
                                    settings = uiState.settings,
                                    isSettingsUnlocked = uiState.adminLockState.isSettingsUnlocked,
                                    onRequestUnlock = viewModel::requestUnlockDialog,
                                    onLockSettings = { viewModel.lockSettings(fromLifecycleStop = false) },
                                    onSaveConnection = viewModel::saveConnectionSettings,
                                    onPickFolderClick = {
                                        viewModel.setExternalPickerOpen(true)
                                        folderPickerLauncher.launch(null)
                                    }
                                )
                            }
                        }

                        item(key = "call_audit_feed") {
                            AnimatedStaggeredEntry(index = 2) {
                                CallAuditFeedSection(
                                    logs = uiState.uploadLogs
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
