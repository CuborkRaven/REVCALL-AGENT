package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.CallUploadEntity
import com.example.model.CallFilters
import com.example.model.CallUploadStatus
import com.example.ui.theme.DeepBlack
import com.example.ui.theme.GraphiteMuted
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SandDivider
import com.example.ui.theme.SandMutedBadge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val QueuedAmberBackground = Color(0xFFF3E7D2)
private val QueuedAmberBorder = Color(0xFFDFC9A6)
private val QueuedAmberText = Color(0xFF6E4B1A)

@Composable
fun CallAuditFeedSection(
    logs: List<CallUploadEntity>,
    modifier: Modifier = Modifier
) {
    MinimalWhiteCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Автоматические проверки",
                style = MaterialTheme.typography.titleLarge,
                color = DeepBlack
            )
            Text(
                text = "Последние 15",
                style = MaterialTheme.typography.labelSmall,
                color = GraphiteMuted
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        AnimatedContent(
            targetState = logs.isEmpty(),
            transitionSpec = {
                fadeIn(tween(260)).togetherWith(fadeOut(tween(180)))
            },
            label = "audit_feed_empty_toggle"
        ) { isEmpty ->
            if (isEmpty) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = PureWhite,
                    border = BorderStroke(1.dp, SandDivider),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 26.dp, horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Новых звонков пока нет",
                            style = MaterialTheme.typography.titleMedium,
                            color = DeepBlack
                        )
                        Text(
                            text = "После включения мониторинга сюда будут попадать только новые разговоры.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GraphiteMuted
                        )
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    logs.forEachIndexed { index, entry ->
                        key(entry.id) {
                            CallAuditFeedRow(
                                entry = entry,
                                entranceIndex = index.coerceAtMost(6)
                            )
                            if (index < logs.lastIndex) {
                                HorizontalDivider(
                                    color = SandDivider,
                                    thickness = 1.dp,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallAuditFeedRow(
    entry: CallUploadEntity,
    entranceIndex: Int
) {
    val formattedTime = remember(entry.callTimestampMillis) {
        SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault())
            .format(Date(entry.callTimestampMillis))
    }

    val callerSubtitle = remember(entry.contactName, entry.phone) {
        listOf(entry.contactName.trim(), entry.phone.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" • ")
    }

    val rowAlpha = remember { Animatable(0f) }
    val rowOffset = remember { Animatable(18f) }

    LaunchedEffect(entry.id) {
        delay(entranceIndex * 35L)
        launch { rowAlpha.animateTo(1f, tween(280, easing = FastOutSlowInEasing)) }
        launch { rowOffset.animateTo(0f, tween(300, easing = FastOutSlowInEasing)) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = rowAlpha.value
                translationY = rowOffset.value
            }
            .testTag("upload_log_item_${entry.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = entry.fileName,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = DeepBlack,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = formattedTime,
                style = MaterialTheme.typography.labelSmall,
                color = GraphiteMuted
            )
        }

        if (callerSubtitle.isNotEmpty()) {
            Text(
                text = callerSubtitle,
                style = MaterialTheme.typography.labelSmall,
                color = GraphiteMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        AnimatedContent(
            targetState = entry.status,
            transitionSpec = {
                (fadeIn(tween(220)) + scaleIn(initialScale = 0.94f))
                    .togetherWith(fadeOut(tween(150)) + scaleOut(targetScale = 0.94f))
            },
            label = "row_status_${entry.id}"
        ) { status ->
            when (status) {
                CallUploadStatus.SUCCESS -> {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = DeepBlack
                    ) {
                        Text(
                            text = "Рабочий • Оценен ИИ",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = PureWhite,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                CallUploadStatus.IGNORED -> {
                    val (badgeText, detailText) = when (entry.statusMessage) {
                        CallFilters.STATUS_SHORT_CALL ->
                            CallFilters.STATUS_SHORT_CALL to null
                        CallFilters.STATUS_PERSONAL_LOCAL ->
                            CallFilters.STATUS_PERSONAL_LOCAL to null
                        CallFilters.STATUS_SKIPPED_OLDER ->
                            "Пропущен" to entry.statusMessage
                        else ->
                            "Личный • Не отправлен в базу" to entry.statusMessage.takeIf { it.isNotBlank() }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SandMutedBadge
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = GraphiteMuted,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        if (!detailText.isNullOrBlank()) {
                            Text(
                                text = detailText,
                                style = MaterialTheme.typography.labelSmall,
                                color = GraphiteMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                CallUploadStatus.ERROR -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = PureWhite,
                            border = BorderStroke(1.dp, DeepBlack)
                        ) {
                            Text(
                                text = "Ошибка отправки",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = DeepBlack,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        if (entry.statusMessage.isNotBlank()) {
                            Text(
                                text = entry.statusMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = GraphiteMuted,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                CallUploadStatus.QUEUED -> {
                    QueuedOfflineStatusBadge(
                        label = entry.statusMessage.ifBlank { CallFilters.STATUS_QUEUED_OFFLINE }
                    )
                }

                CallUploadStatus.UPLOADING -> {
                    UploadingStatusBadge()
                }
            }
        }
    }
}

@Composable
private fun QueuedOfflineStatusBadge(label: String) {
    val infiniteTransition = rememberInfiniteTransition(label = "queued_pulse")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "queued_dot_alpha"
    )

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = QueuedAmberBackground,
        border = BorderStroke(1.dp, QueuedAmberBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .alpha(dotAlpha)
                    .clip(CircleShape)
                    .background(QueuedAmberText)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = QueuedAmberText
            )
        }
    }
}

@Composable
private fun UploadingStatusBadge() {
    val infiniteTransition = rememberInfiniteTransition(label = "uploading_pulse")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(650, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_alpha"
    )

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = PureWhite,
        border = BorderStroke(1.dp, SandDivider)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .alpha(dotAlpha)
                    .clip(CircleShape)
                    .background(DeepBlack)
            )
            Text(
                text = "Отправляется...",
                style = MaterialTheme.typography.labelSmall,
                color = GraphiteMuted
            )
        }
    }
}
