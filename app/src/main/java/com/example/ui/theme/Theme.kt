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
import com.example.core.GameObjectClass

@Immutable
data class TacticalColors(
    val active: Color = SignalEmerald,
    val activeContainer: Color = SignalEmeraldDim,
    val paused: Color = TelemetryAmber,
    val pausedContainer: Color = TelemetryAmberDim,
    val alert: Color = AlertCoral,
    val alertContainer: Color = AlertCoralDim,
    val sphereWhite: Color = SphereWhiteTint,
    val sphereGray: Color = SphereGrayTint,
    val playerShip: Color = CyanPulse,
    val enemy: Color = AlertCoral,
    val obstacle: Color = TelemetryAmber,
    val uiElement: Color = Color(0xFFB79CFF),
    val unknownObj: Color = Color(0xFF8BA4BD),
    val panelBorder: Color = GlassBorderBright,
    val panelBorderSubtle: Color = GlassBorderSoft,
    val glassFillTop: Color = GlassFillTop,
    val glassFillBottom: Color = GlassFillBottom,
    val glassSheen: Color = GlassInnerSheen,
    val textMuted: Color = TextMuted,
    val auroraCyan: Color = GlassAuroraCyan,
    val auroraEmerald: Color = GlassAuroraEmerald,
    val auroraViolet: Color = GlassAuroraViolet,
    val auroraCoral: Color = GlassAuroraCoral,
) {
    fun colorFor(objectClass: GameObjectClass): Color = when (objectClass) {
        GameObjectClass.PLAYER_SHIP -> playerShip
        GameObjectClass.WHITE_SPHERE -> sphereWhite
        GameObjectClass.GRAY_SPHERE -> sphereGray
        GameObjectClass.ENEMY -> enemy
        GameObjectClass.OBSTACLE -> obstacle
        GameObjectClass.UI_ELEMENT -> uiElement
        GameObjectClass.UNKNOWN -> unknownObj
    }
}

val LocalTacticalColors = staticCompositionLocalOf { TacticalColors() }

private val SpaceAcesColorScheme = darkColorScheme(
    primary = CyanPulse,
    onPrimary = TextOnAccent,
    primaryContainer = CyanPulseDim,
    onPrimaryContainer = CyanOnContainer,
    secondary = SignalEmerald,
    onSecondary = TextOnAccent,
    secondaryContainer = SignalEmeraldDim,
    onSecondaryContainer = SignalEmerald,
    tertiary = TelemetryAmber,
    onTertiary = TextOnAccent,
    tertiaryContainer = TelemetryAmberDim,
    onTertiaryContainer = TelemetryAmber,
    error = AlertCoral,
    onError = Color.White,
    errorContainer = AlertCoralDim,
    onErrorContainer = AlertCoral,
    background = GlassVoidTop,
    onBackground = TextPrimary,
    surface = OrbitalSurface,
    onSurface = TextPrimary,
    surfaceVariant = OrbitalSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = GlassVoidTop,
    surfaceContainerLow = OrbitalSurface,
    surfaceContainer = OrbitalSurfaceElevated,
    surfaceContainerHigh = OrbitalSurfaceHigh,
    surfaceContainerHighest = Color(0xD9203556),
    outline = OrbitalOutline,
    outlineVariant = OrbitalOutlineSubtle,
)

private val SpaceAcesShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SpaceAcesTheme(
    content: @Composable () -> Unit,
) {
    val tacticalColors = TacticalColors()
    CompositionLocalProvider(LocalTacticalColors provides tacticalColors) {
        MaterialTheme(
            colorScheme = SpaceAcesColorScheme,
            typography = SpaceAcesTypography,
            shapes = SpaceAcesShapes,
            content = content,
        )
    }
}
