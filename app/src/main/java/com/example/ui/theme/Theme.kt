package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val SonicDarkColorScheme = darkColorScheme(
    primary = SonicBlue,
    onPrimary = IceWhite,
    secondary = CyanBoost,
    onSecondary = MidnightCobalt,
    tertiary = RingGold,
    onTertiary = MidnightCobalt,
    background = MidnightCobalt,
    onBackground = IceWhite,
    surface = DeepSpaceSurface,
    onSurface = IceWhite,
    surfaceVariant = ElevatedCardNavy,
    onSurfaceVariant = MutedSteel,
    error = CrimsonHazard,
    onError = IceWhite,
    outline = GlassBorder
)

@Composable
fun SonicVrTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SonicDarkColorScheme,
        typography = SonicTypography,
        content = content
    )
}
