package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val VibeReelColorScheme = darkColorScheme(
    primary = NeonCrimson,
    onPrimary = TextPrimary,
    primaryContainer = ColorTokens.PrimaryContainer,
    onPrimaryContainer = TextPrimary,
    secondary = NeonCyan,
    onSecondary = ObsidianBlack,
    secondaryContainer = ColorTokens.SecondaryContainer,
    onSecondaryContainer = NeonCyan,
    tertiary = NeonViolet,
    onTertiary = TextPrimary,
    background = ObsidianBlack,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle,
    error = ErrorCoral,
    onError = ObsidianBlack,
)

private object ColorTokens {
    val PrimaryContainer = androidx.compose.ui.graphics.Color(0xFF471222)
    val SecondaryContainer = androidx.compose.ui.graphics.Color(0xFF0A3639)
}

val VibeReelShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun VibeReelTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = VibeReelColorScheme,
        typography = Typography,
        shapes = VibeReelShapes,
        content = content
    )
}
