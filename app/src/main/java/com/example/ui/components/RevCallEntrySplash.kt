package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BeigeBackground
import com.example.ui.theme.DeepBlack
import com.example.ui.theme.GraphiteMuted
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SandDivider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RevCallEntrySplash(
    modifier: Modifier = Modifier
) {
    val badgeScale = remember { Animatable(0.62f) }
    val badgeAlpha = remember { Animatable(0f) }
    val ringSweep = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(0f) }
    val titleOffsetY = remember { Animatable(24f) }
    val subtitleAlpha = remember { Animatable(0f) }
    val progressFill = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            badgeAlpha.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
        }
        launch {
            badgeScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
        launch {
            ringSweep.animateTo(360f, tween(760, easing = FastOutSlowInEasing))
        }
        launch {
            delay(160L)
            launch { titleAlpha.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
            launch { titleOffsetY.animateTo(0f, tween(460, easing = FastOutSlowInEasing)) }
        }
        launch {
            delay(300L)
            subtitleAlpha.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        }
        launch {
            delay(180L)
            progressFill.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "splash_wave")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val rippleProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ripple_progress"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BeigeBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("entry_splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(144.dp)
                    .graphicsLayer {
                        scaleX = badgeScale.value
                        scaleY = badgeScale.value
                        alpha = badgeAlpha.value
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val baseRadius = size.minDimension * 0.34f

                    // Expanding subtle acoustic ripple
                    val rippleRadius = baseRadius + (size.minDimension * 0.15f * rippleProgress)
                    val rippleAlpha = (1f - rippleProgress) * 0.28f
                    drawCircle(
                        color = DeepBlack.copy(alpha = rippleAlpha),
                        radius = rippleRadius,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )

                    // Precision outer arc sweep
                    val arcInset = size.minDimension * 0.10f
                    drawArc(
                        color = SandDivider,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(arcInset, arcInset),
                        size = Size(size.width - arcInset * 2, size.height - arcInset * 2),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                    drawArc(
                        color = DeepBlack,
                        startAngle = -90f,
                        sweepAngle = ringSweep.value,
                        useCenter = false,
                        topLeft = Offset(arcInset, arcInset),
                        size = Size(size.width - arcInset * 2, size.height - arcInset * 2),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )

                    // Center rounded squircle emblem
                    val emblemSize = size.minDimension * 0.56f
                    val emblemTopLeft = Offset(
                        (size.width - emblemSize) / 2f,
                        (size.height - emblemSize) / 2f
                    )
                    drawRoundRect(
                        color = DeepBlack,
                        topLeft = emblemTopLeft,
                        size = Size(emblemSize, emblemSize),
                        cornerRadius = CornerRadius(22.dp.toPx(), 22.dp.toPx())
                    )

                    // 5 Animated acoustic soundwave bars inside the emblem
                    val barCount = 5
                    val barWidth = 3.5.dp.toPx()
                    val barGap = 4.5.dp.toPx()
                    val totalBarsWidth = barCount * barWidth + (barCount - 1) * barGap
                    val startX = center.x - totalBarsWidth / 2f
                    val maxBarHeight = emblemSize * 0.50f
                    val baseMultipliers = floatArrayOf(0.45f, 0.78f, 1.0f, 0.72f, 0.48f)

                    for (i in 0 until barCount) {
                        val harmonic = kotlin.math.sin(wavePhase + i * 0.9f)
                        val dynamicScale = 0.65f + 0.35f * ((harmonic + 1f) / 2f)
                        val barH = maxBarHeight * baseMultipliers[i] * dynamicScale
                        val x = startX + i * (barWidth + barGap)
                        val topY = center.y - barH / 2f
                        drawRoundRect(
                            color = PureWhite,
                            topLeft = Offset(x, topY),
                            size = Size(barWidth, barH),
                            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = "RevCall",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.0).sp
                ),
                color = DeepBlack,
                modifier = Modifier.graphicsLayer {
                    alpha = titleAlpha.value
                    translationY = titleOffsetY.value
                }
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "АВТОКОНТРОЛЬ ЗВОНКОВ",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 2.4.sp
                ),
                color = GraphiteMuted,
                modifier = Modifier.alpha(subtitleAlpha.value)
            )

            Spacer(modifier = Modifier.height(28.dp))

            // Minimalist hairline progress track
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(SandDivider)
                    .alpha(subtitleAlpha.value)
            ) {
                Box(
                    modifier = Modifier
                        .width((96f * progressFill.value).dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(DeepBlack)
                )
            }
        }
    }
}
