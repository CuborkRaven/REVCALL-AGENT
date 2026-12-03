package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppSettings
import com.example.model.PermissionSummary
import com.example.ui.theme.BeigeBackground
import com.example.ui.theme.DeepBlack
import com.example.ui.theme.GraphiteMuted
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SandDivider
import com.example.ui.theme.SandMutedBadge
import com.example.viewmodel.BannerMessage
import com.example.viewmodel.RevCallViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AnimatedStaggeredEntry(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val alpha = remember { Animatable(0f) }
    val offsetY = remember { Animatable(32f) }

    LaunchedEffect(Unit) {
        delay(index * 75L)
        launch { alpha.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }
        launch {
            offsetY.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha.value
            this.translationY = offsetY.value
        }
    ) {
        content()
    }
}

@Composable
fun MinimalWhiteCard(
    modifier: Modifier = Modifier,
    borderColor: Color = SandDivider,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = PureWhite,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            content = content
        )
    }
}

@Composable
private fun LiveAcousticEqualizer(
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "live_eq")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "eq_phase"
    )

    Row(
        modifier = modifier.height(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        val baseFactors = listOf(0.55f, 1.0f, 0.7f, 0.9f)
        baseFactors.forEachIndexed { idx, base ->
            val wave = (kotlin.math.sin(phase + idx * 1.1f) + 1f) / 2f
            val barHeight = (6f + 11f * base * wave).dp
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(barHeight)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(DeepBlack)
            )
        }
    }
}

@Composable
fun MonitoringControlCard(
    isServiceRunning: Boolean,
    permissions: PermissionSummary,
    onToggleMonitoring: () -> Unit,
    onGrantPermissionsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "minimal_dot_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_scale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_alpha"
    )

    val buttonInteraction = remember { MutableInteractionSource() }
    val isPressed by buttonInteraction.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "button_press_scale"
    )

    val buttonContainerColor by animateColorAsState(
        targetValue = if (isServiceRunning) PureWhite else DeepBlack,
        animationSpec = tween(260),
        label = "btn_container"
    )
    val buttonContentColor by animateColorAsState(
        targetValue = if (isServiceRunning) DeepBlack else PureWhite,
        animationSpec = tween(260),
        label = "btn_content"
    )
    val cardBorderColor by animateColorAsState(
        targetValue = if (isServiceRunning) DeepBlack.copy(alpha = 0.35f) else SandDivider,
        animationSpec = tween(320),
        label = "card_border"
    )

    MinimalWhiteCard(
        modifier = modifier,
        borderColor = cardBorderColor
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "RevCall",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.8).sp
                ),
                color = DeepBlack
            )

            AnimatedVisibility(
                visible = isServiceRunning,
                enter = fadeIn(tween(260)) + scaleIn(initialScale = 0.7f),
                exit = fadeOut(tween(200)) + scaleOut(targetScale = 0.7f)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SandMutedBadge
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LiveAcousticEqualizer()
                        Text(
                            text = "LIVE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = DeepBlack
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.testTag("service_status_indicator")
        ) {
            Box(
                modifier = Modifier.size(18.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isServiceRunning) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .scale(pulseScale)
                            .alpha(pulseAlpha)
                            .clip(CircleShape)
                            .background(DeepBlack)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isServiceRunning) DeepBlack else GraphiteMuted)
                )
            }
            AnimatedContent(
                targetState = isServiceRunning,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically { it / 3 })
                        .togetherWith(fadeOut(tween(180)) + slideOutVertically { -it / 3 })
                },
                label = "monitoring_status_text"
            ) { active ->
                Text(
                    text = if (active) "Мониторинг активен" else "Мониторинг выключен",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (active) DeepBlack else GraphiteMuted
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Button(
            onClick = onToggleMonitoring,
            interactionSource = buttonInteraction,
            shape = RoundedCornerShape(14.dp),
            border = if (isServiceRunning) BorderStroke(1.5.dp, DeepBlack) else null,
            colors = ButtonDefaults.buttonColors(
                containerColor = buttonContainerColor,
                contentColor = buttonContentColor
            ),
            contentPadding = PaddingValues(vertical = 15.dp, horizontal = 20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = buttonScale
                    scaleY = buttonScale
                }
                .testTag("toggle_monitoring_button")
        ) {
            AnimatedContent(
                targetState = isServiceRunning,
                transitionSpec = {
                    (fadeIn(tween(200)) + scaleIn(initialScale = 0.92f))
                        .togetherWith(fadeOut(tween(160)) + scaleOut(targetScale = 0.92f))
                },
                label = "toggle_btn_label"
            ) { active ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (active) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (active) "Остановить мониторинг" else "Запустить мониторинг",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }

        // Compact permission prompt shown ONLY when any required permission is missing
        AnimatedVisibility(
            visible = !permissions.allRecommendedGranted,
            enter = expandVertically(tween(260)) + fadeIn(tween(260)),
            exit = shrinkVertically(tween(220)) + fadeOut(tween(180))
        ) {
            Column {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BeigeBackground,
                    border = BorderStroke(1.dp, SandDivider),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onGrantPermissionsClick)
                        .testTag("check_permissions_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = DeepBlack,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = buildMissingPermissionsLabel(permissions),
                            style = MaterialTheme.typography.labelSmall,
                            color = DeepBlack,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Выдать",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = DeepBlack
                        )
                    }
                }
            }
        }
    }
}

private fun buildMissingPermissionsLabel(permissions: PermissionSummary): String {
    val missing = buildList {
        if (!permissions.hasAudioPermission && !permissions.hasAllFilesAccess) add("аудиофайлы")
        if (!permissions.hasNotificationPermission) add("уведомления")
        if (!permissions.isIgnoringBatteryOptimizations) add("батарея")
    }
    return if (missing.isEmpty()) {
        "Проверить разрешения"
    } else {
        "Требуется доступ: ${missing.joinToString(", ")}"
    }
}

@Composable
fun ConnectionSettingsCard(
    settings: AppSettings,
    isSettingsUnlocked: Boolean,
    onRequestUnlock: () -> Unit,
    onLockSettings: () -> Unit,
    onSaveConnection: (apiKey: String, companyName: String, excludedContacts: String) -> Unit,
    onPickFolderClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var apiKeyDraft by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var companyDraft by remember(settings.companyName) { mutableStateOf(settings.companyName) }
    var excludedDraft by remember(settings.excludedContacts) { mutableStateOf(settings.excludedContacts) }
    var showApiKey by remember { mutableStateOf(false) }

    LaunchedEffect(
        settings.apiKey,
        settings.companyName,
        settings.excludedContacts,
        isSettingsUnlocked
    ) {
        apiKeyDraft = settings.apiKey
        companyDraft = settings.companyName
        excludedDraft = settings.excludedContacts
        if (!isSettingsUnlocked) {
            showApiKey = false
        }
    }

    val displayedApiKey = if (isSettingsUnlocked) {
        apiKeyDraft
    } else {
        RevCallViewModel.MASKED_API_KEY_PLACEHOLDER
    }

    val cardBorderColor by animateColorAsState(
        targetValue = if (isSettingsUnlocked) DeepBlack.copy(alpha = 0.45f) else SandDivider,
        animationSpec = tween(280),
        label = "settings_border"
    )
    val folderBgColor by animateColorAsState(
        targetValue = if (isSettingsUnlocked) PureWhite else BeigeBackground.copy(alpha = 0.6f),
        animationSpec = tween(260),
        label = "folder_bg"
    )

    MinimalWhiteCard(
        modifier = modifier,
        borderColor = cardBorderColor
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Настройки подключения",
                style = MaterialTheme.typography.titleLarge,
                color = DeepBlack,
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(8.dp))

            AnimatedContent(
                targetState = isSettingsUnlocked,
                transitionSpec = {
                    (fadeIn(tween(200)) + scaleIn(initialScale = 0.9f))
                        .togetherWith(fadeOut(tween(150)) + scaleOut(targetScale = 0.9f))
                },
                label = "lock_chip"
            ) { unlocked ->
                if (unlocked) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DeepBlack,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onLockSettings)
                            .testTag("lock_settings_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LockOpen,
                                contentDescription = "Заблокировать",
                                tint = PureWhite,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Закрыть",
                                style = MaterialTheme.typography.labelSmall,
                                color = PureWhite
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SandMutedBadge,
                        border = BorderStroke(1.dp, SandDivider),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onRequestUnlock)
                            .testTag("unlock_settings_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Разблокировать",
                                tint = DeepBlack,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Разблокировать",
                                style = MaterialTheme.typography.labelSmall,
                                color = DeepBlack
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                MinimalTextField(
                    value = companyDraft,
                    onValueChange = { if (isSettingsUnlocked) companyDraft = it },
                    label = "Название компании",
                    enabled = isSettingsUnlocked,
                    readOnly = !isSettingsUnlocked,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.testTag("company_name_input")
                )
                if (!isSettingsUnlocked) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onRequestUnlock
                            )
                    )
                }
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                MinimalTextField(
                    value = displayedApiKey,
                    onValueChange = { if (isSettingsUnlocked) apiKeyDraft = it },
                    label = "API-ключ компании",
                    enabled = isSettingsUnlocked,
                    readOnly = !isSettingsUnlocked,
                    trailingIcon = {
                        if (isSettingsUnlocked) {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showApiKey) "Скрыть" else "Показать",
                                    tint = GraphiteMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Заблокировано",
                                tint = GraphiteMuted,
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(16.dp)
                            )
                        }
                    },
                    visualTransformation = if (!isSettingsUnlocked || showApiKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.testTag("api_key_input")
                )
                if (!isSettingsUnlocked) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onRequestUnlock
                            )
                    )
                }
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                MinimalTextField(
                    value = excludedDraft,
                    onValueChange = { if (isSettingsUnlocked) excludedDraft = it },
                    label = "Исключения (личные контакты через запятую)",
                    placeholder = "Например: Мама, Сестра, Дом",
                    enabled = isSettingsUnlocked,
                    readOnly = !isSettingsUnlocked,
                    trailingIcon = if (!isSettingsUnlocked) {
                        {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Заблокировано",
                                tint = GraphiteMuted,
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(16.dp)
                            )
                        }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.testTag("excluded_contacts_input")
                )
                if (!isSettingsUnlocked) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onRequestUnlock
                            )
                    )
                }
            }

            // Monitored folder selector (locked until unlocked by admin password)
            Box(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = folderBgColor,
                    border = BorderStroke(1.dp, SandDivider),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            if (isSettingsUnlocked) {
                                onPickFolderClick()
                            } else {
                                onRequestUnlock()
                            }
                        }
                        .testTag("change_folder_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Папка записей звонков",
                                style = MaterialTheme.typography.labelSmall,
                                color = GraphiteMuted
                            )
                            Text(
                                text = settings.monitoredFolderDisplay,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSettingsUnlocked) DeepBlack else GraphiteMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = if (isSettingsUnlocked) Icons.Filled.FolderOpen else Icons.Filled.Lock,
                            contentDescription = "Выбор папки",
                            tint = if (isSettingsUnlocked) DeepBlack else GraphiteMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isSettingsUnlocked,
                enter = expandVertically(tween(260)) + fadeIn(tween(240)),
                exit = shrinkVertically(tween(200)) + fadeOut(tween(180))
            ) {
                Button(
                    onClick = { onSaveConnection(apiKeyDraft, companyDraft, excludedDraft) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DeepBlack,
                        contentColor = PureWhite
                    ),
                    contentPadding = PaddingValues(vertical = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_settings_button")
                ) {
                    Text(
                        text = "Сохранить",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}

@Composable
fun AdminPasswordDialog(
    title: String,
    subtitle: String,
    passwordError: String?,
    onPasswordInputChanged: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(passwordError) {
        if (passwordError != null) {
            val sequence = listOf(-14f, 14f, -10f, 10f, -5f, 5f, 0f)
            for (target in sequence) {
                shakeOffset.animateTo(target, tween(45))
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        titleContentColor = DeepBlack,
        textContentColor = GraphiteMuted,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.graphicsLayer {
            translationX = shakeOffset.value
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = DeepBlack
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = GraphiteMuted
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        onPasswordInputChanged()
                    },
                    label = { Text("Спецпароль", style = MaterialTheme.typography.bodyMedium) },
                    isError = passwordError != null,
                    singleLine = true,
                    visualTransformation = if (showPassword) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showPassword) "Скрыть" else "Показать",
                                tint = GraphiteMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { onConfirm(password) }
                    ),
                    textStyle = MaterialTheme.typography.labelMedium.copy(color = DeepBlack),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DeepBlack,
                        unfocusedBorderColor = SandDivider,
                        errorBorderColor = DeepBlack,
                        focusedContainerColor = PureWhite,
                        unfocusedContainerColor = PureWhite,
                        focusedLabelColor = DeepBlack,
                        unfocusedLabelColor = GraphiteMuted,
                        cursorColor = DeepBlack
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_password_input")
                )

                AnimatedVisibility(
                    visible = passwordError != null,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    if (passwordError != null) {
                        Text(
                            text = passwordError,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = DeepBlack,
                            modifier = Modifier.testTag("admin_password_error")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(password) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = DeepBlack,
                    contentColor = PureWhite
                ),
                modifier = Modifier.testTag("admin_confirm_button")
            ) {
                Text("Подтвердить", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SandDivider),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = GraphiteMuted),
                modifier = Modifier.testTag("admin_cancel_button")
            ) {
                Text("Отмена", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

@Composable
fun MinimalTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    trailingIcon: @Composable (() -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        placeholder = placeholder?.let { hint ->
            {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = GraphiteMuted.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        enabled = enabled,
        readOnly = readOnly,
        trailingIcon = trailingIcon,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        singleLine = true,
        textStyle = MaterialTheme.typography.labelMedium.copy(
            color = if (enabled) DeepBlack else GraphiteMuted
        ),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = DeepBlack,
            unfocusedBorderColor = SandDivider,
            disabledBorderColor = SandDivider,
            focusedContainerColor = PureWhite,
            unfocusedContainerColor = PureWhite,
            disabledContainerColor = BeigeBackground.copy(alpha = 0.55f),
            focusedLabelColor = DeepBlack,
            unfocusedLabelColor = GraphiteMuted,
            disabledLabelColor = GraphiteMuted,
            disabledTextColor = GraphiteMuted,
            cursorColor = DeepBlack
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
fun StatusBanner(
    banner: BannerMessage?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = banner != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        if (banner != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = PureWhite,
                border = BorderStroke(1.dp, if (banner.isError) DeepBlack else SandDivider),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("status_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = banner.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = DeepBlack,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Закрыть",
                            tint = GraphiteMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
