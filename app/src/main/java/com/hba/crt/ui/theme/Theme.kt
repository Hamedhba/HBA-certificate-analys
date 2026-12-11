package com.hba.crt.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CrtHbaColorScheme = darkColorScheme(
    primary = GoldPrimary,
    onPrimary = OnGold,
    primaryContainer = GoldMutedContainer,
    onPrimaryContainer = GoldBright,
    secondary = ToneInfoFg,
    onSecondary = NavyBackground,
    secondaryContainer = NavySurfaceElevated,
    onSecondaryContainer = TextPrimary,
    background = NavyBackground,
    onBackground = TextPrimary,
    surface = NavySurface,
    onSurface = TextPrimary,
    surfaceVariant = NavySurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = NavyBorder,
    error = ToneFailedFg,
    onError = NavyBackground,
    errorContainer = ToneFailedBg,
    onErrorContainer = ToneFailedFg
)

private val CrtHbaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun CrtHbaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CrtHbaColorScheme,
        typography = CrtHbaTypography,
        shapes = CrtHbaShapes,
        content = content
    )
}
