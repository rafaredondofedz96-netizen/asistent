package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CockpitColorScheme = darkColorScheme(
    primary = CockpitCyan,
    onPrimary = CockpitObsidian,
    primaryContainer = CockpitSurfaceElevated,
    onPrimaryContainer = CockpitCyan,
    secondary = CockpitBlue,
    onSecondary = TextPrimary,
    secondaryContainer = CockpitSurfaceElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = CockpitEmerald,
    onTertiary = CockpitObsidian,
    background = CockpitObsidian,
    onBackground = TextPrimary,
    surface = CockpitSurface,
    onSurface = TextPrimary,
    surfaceVariant = CockpitSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = CockpitBorder,
    error = CockpitCrimson,
    onError = TextPrimary
)

private val CockpitShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CockpitColorScheme,
        typography = Typography,
        shapes = CockpitShapes,
        content = content
    )
}
