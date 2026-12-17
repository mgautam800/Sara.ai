package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val SaraDarkColorScheme = darkColorScheme(
    primary = SaraViolet,
    onPrimary = SaraTextPrimary,
    primaryContainer = SaraVioletDeep,
    onPrimaryContainer = SaraVioletBright,
    secondary = SaraCyan,
    onSecondary = SaraBlack,
    secondaryContainer = SaraBlueDeep,
    onSecondaryContainer = SaraBlue,
    tertiary = SaraEmerald,
    onTertiary = SaraBlack,
    tertiaryContainer = SaraEmeraldContainer,
    onTertiaryContainer = SaraEmerald,
    background = SaraBlack,
    onBackground = SaraTextPrimary,
    surface = SaraObsidian,
    onSurface = SaraTextPrimary,
    surfaceVariant = SaraSurface,
    onSurfaceVariant = SaraTextSecondary,
    surfaceContainerLowest = SaraBlack,
    surfaceContainerLow = SaraObsidian,
    surfaceContainer = SaraSurface,
    surfaceContainerHigh = SaraSurfaceElevated,
    surfaceContainerHighest = SaraSurfaceHighlight,
    outline = SaraOutline,
    outlineVariant = SaraOutlineSubtle,
    error = SaraCrimson,
    onError = SaraTextPrimary,
    errorContainer = SaraCrimsonContainer,
    onErrorContainer = SaraCrimson,
)

@Composable
fun SaraUltimateTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = SaraDarkColorScheme,
        typography = SaraTypography,
        shapes = SaraShapes,
        content = content,
    )
}
