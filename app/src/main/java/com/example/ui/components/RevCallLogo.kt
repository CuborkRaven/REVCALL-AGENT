package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DeepBlack
import com.example.ui.theme.PureWhite
import kotlin.math.sin

@Composable
fun RevCallLogo(
    modifier: Modifier = Modifier,
    ringStrokeWidth: Dp = 1.5.dp,
    ringSweepAngle: Float = 360f,
    animateWave: Boolean = false
) {
    val wavePhase = if (animateWave) {
        val infiniteTransition = rememberInfiniteTransition(label = "revcall_logo_wave")
        val phase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2.0).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_phase"
        )
        phase
    } else {
        null
    }

    Canvas(modifier = modifier) {
        val minDim = size.minDimension
        val strokePx = ringStrokeWidth.toPx()
        val center = Offset(size.width / 2f, size.height / 2f)

        // Outer thin contour ring (#111111, transparent inside)
        val ringDiameter = minDim - strokePx
        val ringTopLeft = Offset(
            center.x - ringDiameter / 2f,
            center.y - ringDiameter / 2f
        )
        drawArc(
            color = DeepBlack,
            startAngle = -90f,
            sweepAngle = ringSweepAngle.coerceIn(0f, 360f),
            useCenter = false,
            topLeft = ringTopLeft,
            size = Size(ringDiameter, ringDiameter),
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )

        // Inner monolithic black squircle (CornerRadius ~26%)
        val squircleSize = minDim * 0.60f
        val squircleCorner = squircleSize * 0.26f
        val squircleTopLeft = Offset(
            center.x - squircleSize / 2f,
            center.y - squircleSize / 2f
        )
        drawRoundRect(
            color = DeepBlack,
            topLeft = squircleTopLeft,
            size = Size(squircleSize, squircleSize),
            cornerRadius = CornerRadius(squircleCorner, squircleCorner)
        )

        // Symmetrical 7-bar white soundwave centered inside squircle
        val barMultipliers = floatArrayOf(0.26f, 0.48f, 0.74f, 1.0f, 0.74f, 0.48f, 0.26f)
        val barCount = barMultipliers.size
        val barWidth = squircleSize * 0.044f
        val barStep = squircleSize * 0.085f
        val totalSpan = (barCount - 1) * barStep
        val firstBarX = center.x - totalSpan / 2f
        val maxBarHeight = squircleSize * 0.54f

        for (i in 0 until barCount) {
            val dynamicScale = if (wavePhase != null) {
                val harmonic = (sin(wavePhase + i * 0.85f) + 1f) / 2f
                0.70f + 0.30f * harmonic
            } else {
                1f
            }
            val targetHeight = (maxBarHeight * barMultipliers[i] * dynamicScale).coerceAtLeast(barWidth * 1.4f)
            val lineSpan = (targetHeight - barWidth).coerceAtLeast(0.5f)
            val halfSpan = lineSpan / 2f
            val x = firstBarX + i * barStep

            drawLine(
                color = PureWhite,
                start = Offset(x, center.y - halfSpan),
                end = Offset(x, center.y + halfSpan),
                strokeWidth = barWidth,
                cap = StrokeCap.Round
            )
        }
    }
}
