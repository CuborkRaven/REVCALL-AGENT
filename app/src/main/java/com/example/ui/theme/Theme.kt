package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val RevCallMinimalLightColorScheme = lightColorScheme(
    primary = DeepBlack,
    onPrimary = PureWhite,
    primaryContainer = SandMutedBadge,
    onPrimaryContainer = DeepBlack,
    secondary = GraphiteMuted,
    onSecondary = PureWhite,
    secondaryContainer = SandMutedBadge,
    onSecondaryContainer = DeepBlack,
    background = BeigeBackground,
    onBackground = DeepBlack,
    surface = PureWhite,
    onSurface = DeepBlack,
    surfaceVariant = SandMutedBadge,
    onSurfaceVariant = GraphiteMuted,
    outline = SandDivider,
    outlineVariant = SandDivider,
    error = DeepBlack,
    onError = PureWhite,
    errorContainer = PureWhite,
    onErrorContainer = DeepBlack
)

val RevCallShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun RevCallAgentTheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }
        }
    }

    MaterialTheme(
        colorScheme = RevCallMinimalLightColorScheme,
        typography = RevCallTypography,
        shapes = RevCallShapes,
        content = content
    )
}
