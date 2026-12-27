package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.AssistantMode
import com.example.core.CaptureStatus
import com.example.ui.theme.LocalTacticalColors

@Composable
fun TacticalPanel(
    modifier: Modifier = Modifier,
    borderColor: Color = LocalTacticalColors.current.panelBorder,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val accent = if (borderColor == LocalTacticalColors.current.panelBorder) null else borderColor
    LiquidGlassPanel(
        modifier = modifier,
        accentBorderColor = accent,
        shape = RoundedCornerShape(22.dp),
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun HudStatusPill(
    status: CaptureStatus,
    modifier: Modifier = Modifier,
) {
    val tactical = LocalTacticalColors.current
    val accent by animateColorAsState(
        targetValue = when (status) {
            CaptureStatus.CAPTURING -> tactical.active
            CaptureStatus.PAUSED -> tactical.paused
            CaptureStatus.REQUESTING_PERMISSION, CaptureStatus.ANALYZING_PHOTO -> MaterialTheme.colorScheme.primary
            CaptureStatus.ERROR -> tactical.alert
            CaptureStatus.IDLE -> tactical.textMuted
        },
        animationSpec = spring(),
        label = "status_accent",
    )

    val pulse = if (status == CaptureStatus.CAPTURING) {
        val transition = rememberInfiniteTransition(label = "live_pulse")
        transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
            label = "dot_alpha",
        ).value
    } else {
        1f
    }

    LiquidGlassCapsule(
        modifier = modifier.testTag("capture_status_pill"),
        accentColor = accent,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .alpha(pulse)
                .clip(CircleShape)
                .background(accent),
        )
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = accent,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun TransportControlBar(
    status: CaptureStatus,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tactical = LocalTacticalColors.current
    val isLive = status == CaptureStatus.CAPTURING
    val isPaused = status == CaptureStatus.PAUSED
    val isBusySession = isLive || isPaused || status == CaptureStatus.REQUESTING_PERMISSION
    val canStop = isBusySession || status == CaptureStatus.ANALYZING_PHOTO

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LiquidGlassButton(
            onClick = if (isPaused) onResume else onStart,
            enabled = !isLive && status != CaptureStatus.REQUESTING_PERMISSION,
            accentColor = if (isPaused) tactical.active else MaterialTheme.colorScheme.primary,
            contentColor = Color(0xFF03141E),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1.25f)
                .height(50.dp)
                .testTag("control_start_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = stringResource(
                    if (isPaused) R.string.cd_resume_capture else R.string.cd_start_capture
                ),
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(if (isPaused) R.string.action_resume else R.string.action_start),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
            )
        }

        LiquidGlassOutlinedButton(
            onClick = onPause,
            enabled = isLive,
            accentColor = if (isLive) tactical.paused else Color.White,
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .height(50.dp)
                .testTag("control_pause_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Pause,
                contentDescription = stringResource(R.string.cd_pause_capture),
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.action_pause),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                softWrap = false,
            )
        }

        LiquidGlassOutlinedButton(
            onClick = onStop,
            enabled = canStop,
            accentColor = if (canStop) tactical.alert else Color.White,
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .height(50.dp)
                .testTag("control_stop_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Stop,
                contentDescription = stringResource(R.string.cd_stop_capture),
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.action_stop),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
fun ModeSegmentedToggle(
    mode: AssistantMode,
    onModeSelected: (AssistantMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tactical = LocalTacticalColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.10f))
                ),
                shape = RoundedCornerShape(18.dp),
            )
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ModeSegment(
            label = stringResource(R.string.mode_manual),
            subtitle = "Passive HUD",
            icon = Icons.Rounded.TouchApp,
            selected = mode == AssistantMode.MANUAL,
            accent = MaterialTheme.colorScheme.primary,
            onClick = { onModeSelected(AssistantMode.MANUAL) },
            modifier = Modifier
                .weight(1f)
                .testTag("mode_manual_button"),
        )
        ModeSegment(
            label = stringResource(R.string.mode_assisted),
            subtitle = "Auto Target Lock",
            icon = Icons.Rounded.AutoAwesome,
            selected = mode == AssistantMode.ASSISTED,
            accent = tactical.active,
            onClick = { onModeSelected(AssistantMode.ASSISTED) },
            modifier = Modifier
                .weight(1f)
                .testTag("mode_assisted_button"),
        )
    }
}

@Composable
private fun ModeSegment(
    label: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgTop by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.28f) else Color.Transparent,
        animationSpec = spring(),
        label = "mode_bg_top",
    )
    val bgBottom by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.12f) else Color.Transparent,
        animationSpec = spring(),
        label = "mode_bg_bottom",
    )
    val border by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.65f) else Color.Transparent,
        animationSpec = spring(),
        label = "mode_border",
    )
    val ink by animateColorAsState(
        targetValue = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = spring(),
        label = "mode_ink",
    )

    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(listOf(bgTop, bgBottom)))
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = accent),
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = ink,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onSurface else LocalTacticalColors.current.textMuted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun TelemetryMetricTile(
    label: String,
    value: String,
    accent: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.13f),
                        accent.copy(alpha = 0.08f),
                        Color.White.copy(alpha = 0.04f),
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.28f),
                        accent.copy(alpha = 0.25f),
                        Color.White.copy(alpha = 0.08f),
                    )
                ),
                shape = RoundedCornerShape(16.dp),
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = LocalTacticalColors.current.textMuted,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = MaterialTheme.typography.labelLarge.fontFamily,
                fontWeight = FontWeight.Bold,
            ),
            color = accent,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
