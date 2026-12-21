package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorTokenHighest = androidx.compose.ui.graphics.Color(0xFF313C4C)

private val ToolsLogDarkScheme = darkColorScheme(
    primary = AmberPrimary,
    onPrimary = OnAmber,
    primaryContainer = AmberContainer,
    onPrimaryContainer = OnAmberContainer,
    secondary = CyanTarget,
    onSecondary = OnCyan,
    secondaryContainer = CyanContainer,
    onSecondaryContainer = OnCyanContainer,
    tertiary = EmeraldRef,
    onTertiary = OnEmerald,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = OnEmeraldContainer,
    background = GraphiteCanvas,
    onBackground = TitaniumText,
    surface = SlateSurface,
    onSurface = TitaniumText,
    surfaceVariant = InstrumentElevated,
    onSurfaceVariant = MutedSteel,
    surfaceContainerLowest = GraphiteCanvas,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = InstrumentElevated,
    surfaceContainerHigh = ControlContainer,
    surfaceContainerHighest = ColorTokenHighest,
    outline = HairlineOutline,
    outlineVariant = SubtleOutline,
    error = InstrumentRed,
    onError = TitaniumText,
    errorContainer = InstrumentRedContainer,
    onErrorContainer = TitaniumText
)

private val ToolsLogShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun ToolsLogTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ToolsLogDarkScheme,
        typography = AppTypography,
        shapes = ToolsLogShapes,
        content = content
    )
}
