package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.example.core.GameObjectClass
import com.example.core.TrackedObject
import com.example.ui.theme.GlassModalBackdrop
import com.example.ui.theme.LocalTacticalColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ObjectCorrectionSheet(
    track: TrackedObject,
    sourceBitmap: Bitmap?,
    isPinned: Boolean,
    onAssignClass: (GameObjectClass) -> Unit,
    onSuppressFalsePositive: () -> Unit,
    onTogglePin: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tactical = LocalTacticalColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentAccent = tactical.colorFor(track.objectClass)

    // Crop actual detected region from the current live frame or analyzed screenshot
    val croppedBitmap = remember(sourceBitmap, track.trackId, track.box) {
        if (sourceBitmap == null || sourceBitmap.width < 10 || sourceBitmap.height < 10) {
            null
        } else {
            runCatching {
                val padX = (track.box.width * 0.25f)
                val padY = (track.box.height * 0.25f)
                val x = ((track.box.left - padX) * sourceBitmap.width).toInt().coerceIn(0, sourceBitmap.width - 2)
                val y = ((track.box.top - padY) * sourceBitmap.height).toInt().coerceIn(0, sourceBitmap.height - 2)
                val r = ((track.box.right + padX) * sourceBitmap.width).toInt().coerceIn(x + 1, sourceBitmap.width)
                val b = ((track.box.bottom + padY) * sourceBitmap.height).toInt().coerceIn(y + 1, sourceBitmap.height)
                Bitmap.createBitmap(sourceBitmap, x, y, (r - x).coerceAtLeast(1), (b - y).coerceAtLeast(1))
            }.getOrNull()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = GlassModalBackdrop,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header with real cropped object snapshot
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .border(1.5.dp, currentAccent, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (croppedBitmap != null) {
                        val img = remember(croppedBitmap) { croppedBitmap.asImageBitmap() }
                        Image(
                            bitmap = img,
                            contentDescription = "Detected object crop",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(60.dp),
                        )
                    } else {
                        Text(
                            text = track.objectClass.shortLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = currentAccent,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.School,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "CORRECT & TEACH",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = "${track.label}  •  ${track.objectClass.displayName}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = currentAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "Conf %d%% • Src %s • Motion %.2f • Hits %d",
                            (track.confidence * 100).toInt(),
                            track.source.badge,
                            track.motionScore,
                            track.hits,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = "Tap the true object class. Its 12-feature visual signature is saved locally so OpenCV recognizes similar objects on live frames immediately.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // All 6 trainable game classes
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val classes = listOf(
                    GameObjectClass.PLAYER_SHIP,
                    GameObjectClass.WHITE_SPHERE,
                    GameObjectClass.GRAY_SPHERE,
                    GameObjectClass.ENEMY,
                    GameObjectClass.OBSTACLE,
                    GameObjectClass.UI_ELEMENT,
                )
                classes.forEach { targetClass ->
                    val accent = tactical.colorFor(targetClass)
                    val isCurrent = track.objectClass == targetClass
                    Surface(
                        onClick = { onAssignClass(targetClass) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isCurrent) accent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(
                            width = if (isCurrent) 1.4.dp else 1.dp,
                            color = if (isCurrent) accent else Color.White.copy(alpha = 0.22f),
                        ),
                        modifier = Modifier.testTag("correct_class_${targetClass.name.lowercase()}"),
                    ) {
                        Text(
                            text = targetClass.displayName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = accent,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        )
                    }
                }
            }

            // Secondary actions: False Positive Suppression + Target Pin
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onSuppressFalsePositive,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("suppress_object_button"),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, tactical.alert.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = tactical.alert),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Block,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Ignore Noise",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        softWrap = false,
                    )
                }

                OutlinedButton(
                    onClick = onTogglePin,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sheet_pin_target_button"),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, tactical.active.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = tactical.active),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GpsFixed,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isPinned) "Unpin" else "Pin Target",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
