package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val VortexDarkColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = ObsidianBlack,
    primaryContainer = ElectricBlueContainer,
    onPrimaryContainer = ElectricBlueBright,
    secondary = CrimsonRed,
    onSecondary = IceWhite,
    secondaryContainer = CrimsonRedContainer,
    onSecondaryContainer = CrimsonRedBright,
    tertiary = ElectricBlueBright,
    onTertiary = ObsidianBlack,
    background = ObsidianBlack,
    onBackground = IceWhite,
    surface = MidnightNavy,
    onSurface = IceWhite,
    surfaceVariant = ElevatedNavy,
    onSurfaceVariant = CoolSlate,
    surfaceContainerLow = MidnightNavy,
    surfaceContainer = ElevatedNavy,
    surfaceContainerHigh = HighlightNavy,
    outline = NavyOutline,
    outlineVariant = MutedSlate,
    error = CrimsonRed,
    onError = IceWhite,
    errorContainer = CrimsonRedContainer,
    onErrorContainer = CrimsonRedBright
)

val VortexShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VortexTVTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = VortexDarkColorScheme,
        typography = VortexTypography,
        shapes = VortexShapes,
        content = content
    )
}
