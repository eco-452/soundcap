package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StudioDarkScheme = darkColorScheme(
    primary = SignalCoral,
    onPrimary = StudioBgDark,
    primaryContainer = SignalCoralContainerDark,
    onPrimaryContainer = SignalCoral,
    secondary = WaveTeal,
    onSecondary = StudioBgDark,
    secondaryContainer = WaveTealContainerDark,
    onSecondaryContainer = WaveTeal,
    tertiary = StudioAmber,
    onTertiary = StudioBgDark,
    tertiaryContainer = StudioAmberContainerDark,
    onTertiaryContainer = StudioAmber,
    background = StudioBgDark,
    onBackground = StudioTextPrimaryDark,
    surface = StudioSurfaceDark,
    onSurface = StudioTextPrimaryDark,
    surfaceVariant = StudioSurfaceElevatedDark,
    onSurfaceVariant = StudioTextSecondaryDark,
    surfaceContainerLowest = StudioBgDark,
    surfaceContainerLow = StudioSurfaceDark,
    surfaceContainer = StudioSurfaceElevatedDark,
    surfaceContainerHigh = StudioSurfaceHighDark,
    surfaceContainerHighest = StudioSurfaceHighDark,
    outline = StudioBorderDark,
    outlineVariant = StudioBorderDark.copy(alpha = 0.55f),
    error = SignalCoral,
    onError = StudioBgDark,
)

private val StudioLightScheme = lightColorScheme(
    primary = SignalCoralDark,
    onPrimary = StudioSurfaceLight,
    primaryContainer = SignalCoralContainerLight,
    onPrimaryContainer = SignalCoralDark,
    secondary = WaveTealDark,
    onSecondary = StudioSurfaceLight,
    secondaryContainer = WaveTealContainerLight,
    onSecondaryContainer = WaveTealDark,
    tertiary = StudioAmberDark,
    onTertiary = StudioSurfaceLight,
    tertiaryContainer = StudioAmberContainerLight,
    onTertiaryContainer = StudioAmberDark,
    background = StudioBgLight,
    onBackground = StudioTextPrimaryLight,
    surface = StudioSurfaceLight,
    onSurface = StudioTextPrimaryLight,
    surfaceVariant = StudioSurfaceElevatedLight,
    onSurfaceVariant = StudioTextSecondaryLight,
    surfaceContainerLowest = StudioSurfaceLight,
    surfaceContainerLow = StudioSurfaceLight,
    surfaceContainer = StudioSurfaceElevatedLight,
    surfaceContainerHigh = StudioSurfaceHighLight,
    surfaceContainerHighest = StudioSurfaceHighLight,
    outline = StudioBorderLight,
    outlineVariant = StudioBorderLight.copy(alpha = 0.7f),
    error = SignalCoralDark,
    onError = StudioSurfaceLight,
)

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SoundCapTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) StudioDarkScheme else StudioLightScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = StudioShapes,
        content = content,
    )
}
