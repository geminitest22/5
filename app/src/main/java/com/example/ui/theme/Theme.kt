package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class CollectorColors(
    val canvas: Color = CarbonCanvas,
    val surface: Color = CarbonSurface,
    val surfaceElevated: Color = CarbonSurfaceElevated,
    val border: Color = CarbonBorder,
    val borderStrong: Color = CarbonBorderStrong,
    val active: Color = SignalEmerald,
    val activeContainer: Color = SignalEmeraldContainer,
    val bonus: Color = BonusCyan,
    val bonusContainer: Color = BonusCyanContainer,
    val gift: Color = GiftCrimson,
    val giftContainer: Color = GiftCrimsonContainer,
    val patrol: Color = PatrolAmber,
    val patrolContainer: Color = PatrolAmberContainer,
    val danger: Color = DangerRed,
    val dangerContainer: Color = DangerRedContainer,
    val inkMuted: Color = InkMuted,
)

val LocalCollectorColors = staticCompositionLocalOf { CollectorColors() }

private val CollectorColorScheme = darkColorScheme(
    primary = SignalEmerald,
    onPrimary = InkOnSignal,
    primaryContainer = SignalEmeraldContainer,
    onPrimaryContainer = SignalEmerald,
    secondary = BonusCyan,
    onSecondary = InkOnColor,
    secondaryContainer = BonusCyanContainer,
    onSecondaryContainer = BonusCyan,
    tertiary = GiftCrimson,
    onTertiary = InkOnColor,
    tertiaryContainer = GiftCrimsonContainer,
    onTertiaryContainer = GiftCrimson,
    error = DangerRed,
    onError = InkOnColor,
    errorContainer = DangerRedContainer,
    onErrorContainer = DangerRed,
    background = CarbonCanvas,
    onBackground = InkPrimary,
    surface = CarbonSurface,
    onSurface = InkPrimary,
    surfaceVariant = CarbonSurfaceElevated,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = CarbonCanvas,
    surfaceContainerLow = CarbonSurface,
    surfaceContainer = CarbonSurface,
    surfaceContainerHigh = CarbonSurfaceElevated,
    surfaceContainerHighest = CarbonSurfaceHighest,
    outline = CarbonBorderStrong,
    outlineVariant = CarbonBorder,
)

private val CollectorShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun SpaceAcesTheme(
    content: @Composable () -> Unit,
) {
    val collectorColors = CollectorColors()
    CompositionLocalProvider(LocalCollectorColors provides collectorColors) {
        MaterialTheme(
            colorScheme = CollectorColorScheme,
            typography = SpaceAcesTypography,
            shapes = CollectorShapes,
            content = content,
        )
    }
}
