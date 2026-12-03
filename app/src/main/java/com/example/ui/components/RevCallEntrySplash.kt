package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BeigeBackground
import com.example.ui.theme.DeepBlack
import com.example.ui.theme.GraphiteMuted
import com.example.ui.theme.SandDivider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RevCallEntrySplash(
    modifier: Modifier = Modifier
) {
    val logoScale = remember { Animatable(0.66f) }
    val logoAlpha = remember { Animatable(0f) }
    val ringSweep = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(0f) }
    val titleOffsetY = remember { Animatable(24f) }
    val subtitleAlpha = remember { Animatable(0f) }
    val progressFill = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            logoAlpha.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
        }
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
        launch {
            ringSweep.animateTo(360f, tween(740, easing = FastOutSlowInEasing))
        }
        launch {
            delay(150L)
            launch { titleAlpha.animateTo(1f, tween(400, easing = FastOutSlowInEasing)) }
            launch { titleOffsetY.animateTo(0f, tween(440, easing = FastOutSlowInEasing)) }
        }
        launch {
            delay(280L)
            subtitleAlpha.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
        }
        launch {
            delay(180L)
            progressFill.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
        }
    }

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
            RevCallLogo(
                ringStrokeWidth = 1.5.dp,
                ringSweepAngle = ringSweep.value,
                animateWave = true,
                modifier = Modifier
                    .size(124.dp)
                    .graphicsLayer {
                        scaleX = logoScale.value
                        scaleY = logoScale.value
                        alpha = logoAlpha.value
                    }
                    .testTag("splash_logo")
            )

            Spacer(modifier = Modifier.height(24.dp))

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
