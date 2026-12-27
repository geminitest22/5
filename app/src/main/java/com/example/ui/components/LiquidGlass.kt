package com.example.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ai.AiHardwareProfile
import com.example.core.AppTab
import com.example.ui.theme.GlassFillBottom
import com.example.ui.theme.GlassFillStrongBottom
import com.example.ui.theme.GlassFillStrongTop
import com.example.ui.theme.GlassFillTop
import com.example.ui.theme.GlassVoidBottom
import com.example.ui.theme.GlassVoidMid
import com.example.ui.theme.GlassVoidTop
import com.example.ui.theme.LocalTacticalColors

/**
 * Full-screen deep-space Liquid Glass canvas with softly breathing aurora light orbs.
 * GPU RenderEffect blur (API 31+) is applied ONLY to the background light layer so all
 * foreground typography, cards, and interactive controls remain razor-sharp.
 */
@Composable
fun LiquidGlassBackdrop(
    useGpuBlur: Boolean = true,
    isAlertMode: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val tactical = LocalTacticalColors.current
    val transition = rememberInfiniteTransition(label = "aurora_drift")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 11_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "drift_factor",
    )
    val orbPrimary by animateColorAsState(
        targetValue = if (isAlertMode) tactical.auroraCoral else tactical.auroraCyan,
        animationSpec = tween(durationMillis = 650),
        label = "orb_primary_color",
    )
    val orbSecondary by animateColorAsState(
        targetValue = if (isAlertMode) tactical.paused else tactical.auroraEmerald,
        animationSpec = tween(durationMillis = 650),
        label = "orb_secondary_color",
    )

    val blurModifier = if (useGpuBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(radius = 70.dp)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(GlassVoidTop, GlassVoidMid, GlassVoidBottom),
                )
            ),
    ) {
        // Blurred cosmic aurora light layer
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(blurModifier),
        ) {
            val w = size.width
            val h = size.height

            // Top-left cyan / alert orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        orbPrimary.copy(alpha = if (isAlertMode) 0.42f else 0.34f),
                        Color.Transparent,
                    ),
                    center = Offset(w * (0.14f + drift * 0.16f), h * (0.12f + drift * 0.08f)),
                    radius = w * 0.68f,
                ),
                center = Offset(w * (0.14f + drift * 0.16f), h * (0.12f + drift * 0.08f)),
                radius = w * 0.68f,
            )

            // Mid-right violet depth orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        tactical.auroraViolet.copy(alpha = 0.28f),
                        Color.Transparent,
                    ),
                    center = Offset(w * (0.88f - drift * 0.14f), h * (0.36f + drift * 0.12f)),
                    radius = w * 0.62f,
                ),
                center = Offset(w * (0.88f - drift * 0.14f), h * (0.36f + drift * 0.12f)),
                radius = w * 0.62f,
            )

            // Bottom-center emerald / amber glow orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        orbSecondary.copy(alpha = 0.24f),
                        Color.Transparent,
                    ),
                    center = Offset(w * (0.45f + drift * 0.20f), h * (0.88f - drift * 0.06f)),
                    radius = w * 0.65f,
                ),
                center = Offset(w * (0.45f + drift * 0.20f), h * (0.88f - drift * 0.06f)),
                radius = w * 0.65f,
            )
        }

        // Subtle dark atmospheric vignette so light glass edges read cleanly everywhere
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x3602060F),
                            Color(0x1F040914),
                            Color(0x4502050D),
                        )
                    )
                ),
        )

        content()
    }
}

/**
 * Core translucent Liquid Glass container featuring a layered frosted fill,
 * luminous diagonal specular border rim, and subtle inner top refraction sheen.
 */
@Composable
fun LiquidGlassPanel(
    modifier: Modifier = Modifier,
    accentBorderColor: Color? = null,
    elevated: Boolean = false,
    shape: Shape = RoundedCornerShape(22.dp),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val tactical = LocalTacticalColors.current
    val fillTop = if (elevated) GlassFillStrongTop else GlassFillTop
    val fillBottom = if (elevated) GlassFillStrongBottom else GlassFillBottom
    val tintAccent = accentBorderColor?.copy(alpha = 0.14f) ?: Color(0x0D0A1A32)

    val rimBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (elevated) 0.44f else 0.34f),
            accentBorderColor?.copy(alpha = 0.60f) ?: tactical.auroraCyan.copy(alpha = 0.28f),
            Color.White.copy(alpha = 0.08f),
            accentBorderColor?.copy(alpha = 0.32f) ?: Color.White.copy(alpha = 0.16f),
        ),
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(fillTop, tintAccent, fillBottom),
                )
            )
            .drawWithContent {
                drawContent()
                // Crisp subtle top refraction sheen
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.36f),
                            Color.Transparent,
                        )
                    ),
                    start = Offset(size.width * 0.10f, 1.5f),
                    end = Offset(size.width * 0.90f, 1.5f),
                    strokeWidth = 2f,
                )
            }
            .border(width = 1.dp, brush = rimBrush, shape = shape)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * Compact pill-shaped glass surface for badges, statuses, and readouts.
 */
@Composable
fun LiquidGlassCapsule(
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.22f),
                        Color.White.copy(alpha = 0.10f),
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.40f),
                        accentColor.copy(alpha = 0.48f),
                        Color.White.copy(alpha = 0.12f),
                    )
                ),
                shape = CircleShape,
            )
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

/**
 * Primary luminous glass CTA button with 48.dp minimum touch target.
 */
@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = Color(0xFF03141E),
    shape: Shape = RoundedCornerShape(16.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val fillAlpha = if (enabled) 0.90f else 0.24f
    val textAlpha = if (enabled) 1f else 0.48f
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accentColor.copy(alpha = fillAlpha),
                        lerp(accentColor, Color.White, 0.22f).copy(alpha = fillAlpha * 0.88f),
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (enabled) 0.65f else 0.20f),
                        accentColor.copy(alpha = if (enabled) 0.55f else 0.16f),
                    )
                ),
                shape = shape,
            )
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = Color.White),
                onClick = onClick,
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides contentColor.copy(alpha = textAlpha),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

/**
 * Secondary frosted outlined glass button with 48.dp minimum touch target.
 */
@Composable
fun LiquidGlassOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color = Color.White,
    shape: Shape = RoundedCornerShape(16.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val contentCol = if (enabled) {
        if (accentColor == Color.White) MaterialTheme.colorScheme.onSurface else accentColor
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (enabled) 0.16f else 0.05f),
                        Color.White.copy(alpha = if (enabled) 0.06f else 0.02f),
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (enabled) 0.40f else 0.14f),
                        accentColor.copy(alpha = if (enabled) 0.36f else 0.10f),
                    )
                ),
                shape = shape,
            )
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = accentColor),
                onClick = onClick,
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides contentCol,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                content = content,
            )
        }
    }
}

/**
 * Interactive frosted glass toggle chip preserving 48.dp accessible touch target.
 */
@Composable
fun LiquidGlassToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    val bgTop by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.10f),
        animationSpec = tween(180),
        label = "chip_bg_top",
    )
    val bgBottom by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.04f),
        animationSpec = tween(180),
        label = "chip_bg_bottom",
    )
    val rimColor by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.22f),
        animationSpec = tween(180),
        label = "chip_rim",
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(180),
        label = "chip_fg",
    )

    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(38.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(listOf(bgTop, bgBottom)))
            .border(1.dp, rimColor, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = accentColor),
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accentColor else fgColor,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Displays real on-device AI chip tier badge (e.g. "D9500 • TURBO" on Dimensity 9500).
 */
@Composable
fun LiquidGlassAiBadge(
    hardware: AiHardwareProfile,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val tactical = LocalTacticalColors.current
    val accent = when {
        !enabled -> tactical.textMuted
        hardware.isDimensity9500Class -> tactical.auroraEmerald
        else -> MaterialTheme.colorScheme.primary
    }
    LiquidGlassCapsule(
        modifier = modifier,
        accentColor = accent,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Memory,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = if (enabled) hardware.compactBadge else "AI KAPALI",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

/**
 * Floating translucent capsule Bottom Navigation Bar inspired by Liquid Glass lenses.
 */
@Composable
fun LiquidGlassNavBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x42FFFFFF),
                            Color(0xC2091527),
                            Color(0xD8060E1D),
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.52f),
                            primary.copy(alpha = 0.42f),
                            Color.White.copy(alpha = 0.14f),
                        )
                    ),
                    shape = RoundedCornerShape(28.dp),
                )
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val (selectedIcon, unselectedIcon) = tabIcons(tab)
                val pillColor by animateColorAsState(
                    targetValue = if (selected) primary.copy(alpha = 0.24f) else Color.Transparent,
                    animationSpec = tween(220),
                    label = "nav_pill_bg",
                )
                val borderCol by animateColorAsState(
                    targetValue = if (selected) Color.White.copy(alpha = 0.36f) else Color.Transparent,
                    animationSpec = tween(220),
                    label = "nav_pill_border",
                )
                val iconTint by animateColorAsState(
                    targetValue = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(220),
                    label = "nav_icon_tint",
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 52.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(pillColor)
                        .border(1.dp, borderCol, RoundedCornerShape(22.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = primary),
                            onClick = { onSelectTab(tab) },
                        )
                        .padding(vertical = 6.dp, horizontal = 4.dp)
                        .testTag("nav_${tab.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = if (selected) selectedIcon else unselectedIcon,
                        contentDescription = tab.label,
                        tint = iconTint,
                        modifier = Modifier.size(21.dp),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Floating translucent side Navigation Rail for tablets & unfolded foldables.
 */
@Composable
fun LiquidGlassNavRail(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
            .width(84.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0x36FFFFFF),
                        Color(0xBD091527),
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.45f),
                        primary.copy(alpha = 0.35f),
                        Color.White.copy(alpha = 0.12f),
                    )
                ),
                shape = RoundedCornerShape(28.dp),
            )
            .padding(vertical = 18.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AppTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            val (selectedIcon, unselectedIcon) = tabIcons(tab)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (selected) primary.copy(alpha = 0.24f) else Color.Transparent)
                    .border(
                        1.dp,
                        if (selected) Color.White.copy(alpha = 0.36f) else Color.Transparent,
                        RoundedCornerShape(18.dp),
                    )
                    .clickable { onSelectTab(tab) }
                    .padding(vertical = 8.dp)
                    .testTag("nav_${tab.name.lowercase()}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = if (selected) selectedIcon else unselectedIcon,
                    contentDescription = tab.label,
                    tint = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun tabIcons(tab: AppTab): Pair<ImageVector, ImageVector> = when (tab) {
    AppTab.HUD -> Icons.Filled.Radar to Icons.Outlined.Radar
    AppTab.TARGETS -> Icons.Filled.TrackChanges to Icons.Outlined.TrackChanges
    AppTab.VISION -> Icons.Filled.Tune to Icons.Outlined.Tune
    AppTab.SYSTEM -> Icons.Filled.Settings to Icons.Outlined.Settings
}

@Composable
fun liquidGlassSliderColors(accentColor: Color = MaterialTheme.colorScheme.primary): SliderColors =
    SliderDefaults.colors(
        thumbColor = Color.White,
        activeTrackColor = accentColor,
        inactiveTrackColor = Color.White.copy(alpha = 0.16f),
    )

@Composable
fun liquidGlassTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.White.copy(alpha = 0.10f),
    unfocusedContainerColor = Color.White.copy(alpha = 0.06f),
    focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.80f),
    unfocusedBorderColor = Color.White.copy(alpha = 0.24f),
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
fun LiquidGlassSectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun LiquidGlassStatusBanner(
    text: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onAction: (() -> Unit)? = null,
    actionLabel: String? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = accentColor.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (onAction != null && actionLabel != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}
