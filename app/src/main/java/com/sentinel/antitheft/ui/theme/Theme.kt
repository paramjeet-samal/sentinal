package com.sentinel.antitheft.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SentinelDarkColorScheme = darkColorScheme(
    primary = SentinelCyan,
    onPrimary = SentinelObsidian,
    primaryContainer = SentinelCyanContainer,
    onPrimaryContainer = SentinelCyan,
    secondary = SentinelEmerald,
    onSecondary = SentinelObsidian,
    secondaryContainer = SentinelEmeraldContainer,
    onSecondaryContainer = SentinelEmerald,
    tertiary = SentinelAmber,
    onTertiary = SentinelObsidian,
    tertiaryContainer = SentinelAmberContainer,
    onTertiaryContainer = SentinelAmber,
    error = SentinelCrimson,
    onError = SentinelTextPrimary,
    errorContainer = SentinelCrimsonContainer,
    onErrorContainer = SentinelCrimson,
    background = SentinelObsidian,
    onBackground = SentinelTextPrimary,
    surface = SentinelSurface,
    onSurface = SentinelTextPrimary,
    surfaceVariant = SentinelSurfaceElevated,
    onSurfaceVariant = SentinelTextSecondary,
    surfaceContainerLowest = SentinelObsidian,
    surfaceContainerLow = SentinelSurface,
    surfaceContainer = SentinelSurfaceElevated,
    surfaceContainerHigh = SentinelSurfaceHighest,
    outline = SentinelOutline,
    outlineVariant = SentinelOutlineSubtle
)

val SentinelShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SentinelTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SentinelDarkColorScheme,
        typography = SentinelTypography,
        shapes = SentinelShapes,
        content = content
    )
}
