package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bot.BonusBoxHit
import com.example.bot.BonusBoxKind
import com.example.ui.theme.LocalCollectorColors

/**
 * Crisp matte card with hairline border — zero frosted glass, zero blur, zero glow.
 */
@Composable
fun MatteCard(
    modifier: Modifier = Modifier,
    borderColor: Color = LocalCollectorColors.current.border,
    containerColor: Color = LocalCollectorColors.current.surface,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content,
        )
    }
}

/**
 * Clean monospaced section heading placed directly above matte cards.
 */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.1.sp,
            ),
            color = LocalCollectorColors.current.inkMuted,
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Big tabular counter cell used in the live Bonus / Hediye / Toplam strip.
 */
@Composable
fun MetricCell(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCollectorColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

/**
 * Tactile crate toggle tile for Bonus Kutusu or Hediye Kutusu.
 */
@Composable
fun CrateToggleTile(
    title: String,
    subtitle: String,
    enabled: Boolean,
    liveCount: Int,
    accent: Color,
    accentContainer: Color,
    icon: ImageVector,
    testTag: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCollectorColors.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = if (enabled) accentContainer else palette.surface,
        border = BorderStroke(
            width = if (enabled) 1.5.dp else 1.dp,
            color = if (enabled) accent else palette.border,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (enabled) accent else palette.surfaceElevated),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = if (enabled) Color.White else palette.inkMuted,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Icon(
                    imageVector = if (enabled) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (enabled) "Açık" else "Kapalı",
                    tint = if (enabled) accent else palette.inkMuted,
                    modifier = Modifier.size(22.dp),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (liveCount > 0) "Ekranda $liveCount adet" else subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (liveCount > 0 && enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Interactive preview canvas displaying either live MediaProjection frames or a picked screenshot
 * with crisp Bonus (cyan) & Hediye (crimson) bounding boxes and tap-to-teach support.
 */
@Composable
fun BoxPreviewCanvas(
    bitmap: Bitmap?,
    detections: List<BonusBoxHit>,
    isPhotoLoaded: Boolean,
    isCapturing: Boolean,
    onTapNormalized: (normX: Float, normY: Float) -> Unit,
    onEmptyClick: () -> Unit,
    modifier: Modifier = Modifier,
    lockedTarget: BonusBoxHit? = null,
) {
    val palette = LocalCollectorColors.current
    val aspect = remember(bitmap) {
        if (bitmap != null && !bitmap.isRecycled && bitmap.height > 0) {
            (bitmap.width.toFloat() / bitmap.height.toFloat()).coerceIn(0.75f, 2.25f)
        } else {
            16f / 9f
        }
    }
    // Rule 4: During live capture, frame ONLY the single currently locked target crate.
    val visibleBoxes = if (isPhotoLoaded) detections else listOfNotNull(lockedTarget)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0A0D12))
            .border(1.dp, palette.borderStrong, RoundedCornerShape(14.dp))
            .testTag("box_preview_canvas"),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null && !bitmap.isRecycled) {
            val img = remember(bitmap) { bitmap.asImageBitmap() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(bitmap) {
                        detectTapGestures { offset ->
                            if (size.width > 0 && size.height > 0) {
                                onTapNormalized(
                                    (offset.x / size.width).coerceIn(0f, 1f),
                                    (offset.y / size.height).coerceIn(0f, 1f),
                                )
                            }
                        }
                    },
            ) {
                Image(
                    bitmap = img,
                    contentDescription = "Canlı veya seçilmiş oyun görüntüsü",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize(),
                )

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = if (!isPhotoLoaded) 3.dp.toPx() else 2.5.dp.toPx()
                    val padPx = 4.dp.toPx()
                    visibleBoxes.forEach { hit ->
                        val color = when (hit.kind) {
                            BonusBoxKind.BLUE_BONUS -> palette.bonus
                            BonusBoxKind.GIFT_BOX -> palette.gift
                            else -> palette.patrol
                        }
                        val boxW = (hit.widthNorm * size.width).coerceAtLeast(22.dp.toPx()) + padPx * 2
                        val boxH = (hit.heightNorm * size.height).coerceAtLeast(22.dp.toPx()) + padPx * 2
                        val left = (hit.centerX * size.width - boxW / 2f).coerceIn(0f, size.width - boxW)
                        val top = (hit.centerY * size.height - boxH / 2f).coerceIn(0f, size.height - boxH)
                        drawRoundRect(
                            color = color.copy(alpha = 0.16f),
                            topLeft = Offset(left, top),
                            size = Size(boxW, boxH),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                        )
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(left, top),
                            size = Size(boxW, boxH),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                            style = Stroke(width = strokePx),
                        )
                        drawCircle(
                            color = color,
                            radius = 3.5.dp.toPx(),
                            center = Offset(hit.centerX * size.width, hit.centerY * size.height),
                        )
                    }
                }

                // Bottom-left compact hint badge
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xD90E1116))
                        .border(1.dp, palette.borderStrong, RoundedCornerShape(8.dp))
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.TouchApp,
                        contentDescription = null,
                        tint = palette.bonus,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = when {
                            isPhotoLoaded -> "Öğretmek için kutuya dokun"
                            lockedTarget != null -> "Kilitli: ${lockedTarget.kind.shortLabel}"
                            else -> "Canlı akış • Kutu aranıyor"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                // Top-right badge summarizing locked target (live) or verified hits (photo)
                if (visibleBoxes.isNotEmpty()) {
                    val bCount = visibleBoxes.count { it.kind == BonusBoxKind.BLUE_BONUS }
                    val gCount = visibleBoxes.count { it.kind == BonusBoxKind.GIFT_BOX }
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xD90E1116))
                            .border(1.dp, palette.borderStrong, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!isPhotoLoaded) {
                            Text(
                                text = "KİLİTLİ • ${visibleBoxes.first().kind.shortLabel}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (visibleBoxes.first().kind == BonusBoxKind.BLUE_BONUS) palette.bonus else palette.gift,
                            )
                        } else {
                            if (bCount > 0) {
                                Text(
                                    text = "BONUS $bCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = palette.bonus,
                                )
                            }
                            if (gCount > 0) {
                                Text(
                                    text = "HEDİYE $gCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = palette.gift,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClick = onEmptyClick)
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.borderStrong, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddPhotoAlternate,
                        contentDescription = null,
                        tint = if (isCapturing) palette.active else palette.bonus,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = if (isCapturing) "Oyun karesi bekleniyor..." else "Önizleme veya Görsel Test",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Başlat ile canlı ekranı yakala veya buraya dokunup Bonus / Hediye ekran görüntüsü test et.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Clickable permission/setup status row with crisp dot indicator and minimum 48.dp touch target.
 */
@Composable
fun StatusActionRow(
    title: String,
    subtitle: String,
    ready: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCollectorColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onAction)
            .padding(vertical = 10.dp, horizontal = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (ready) palette.active else palette.patrol),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = if (ready) palette.active else palette.bonus,
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = if (ready) palette.active else palette.bonus,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
