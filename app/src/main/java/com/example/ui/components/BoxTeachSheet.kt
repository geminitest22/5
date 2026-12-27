package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.bot.BonusBoxKind
import com.example.bot.BoxTeachDraft
import com.example.core.TrackedObject
import com.example.ui.theme.GlassModalBackdrop
import com.example.ui.theme.LocalTacticalColors
import kotlin.math.roundToInt

/**
 * Interactive Liquid Glass bottom sheet shown whenever the user taps on a Space Aces screenshot
 * or captured frame to teach Bonus Kutusu, Hediye Paketi, or Palladium crates—or to suppress
 * a false-positive background glow/star.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoxTeachSheet(
    draft: BoxTeachDraft,
    onTeachKind: (BonusBoxKind) -> Unit,
    onSuppressNoise: () -> Unit,
    onOpenObjectCorrection: ((TrackedObject) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val tactical = LocalTacticalColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val proto = draft.candidate
    val sampledColor = remember(proto.meanR, proto.meanG, proto.meanB) {
        Color(proto.meanR, proto.meanG, proto.meanB)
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
                .padding(bottom = 28.dp)
                .testTag("box_teach_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF070D19))
                        .border(1.5.dp, tactical.auroraCyan.copy(alpha = 0.7f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = draft.cropBitmap
                    if (bmp != null && !bmp.isRecycled) {
                        val img = remember(bmp) { bmp.asImageBitmap() }
                        Image(
                            bitmap = img,
                            contentDescription = "Seçilen kutu önizlemesi",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(68.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(sampledColor),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.School,
                            contentDescription = null,
                            tint = tactical.auroraCyan,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "KUTU TANIT & ÖĞRET",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = tactical.auroraCyan,
                        )
                    }

                    Text(
                        text = "Önerilen: ${draft.suggestedKind.displayLabel}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(sampledColor)
                                .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                        )
                        Text(
                            text = "RGB(${proto.meanR},${proto.meanG},${proto.meanB}) • Konum (%${(draft.normX * 100f).roundToInt()}, %${(draft.normY * 100f).roundToInt()})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Text(
                text = "Dokunduğunuz noktanın renk ve kontrast imzası kaydedilir. Sadece öğrettiğiniz veya tanıdığınız kutulara uçulup TOPLA tuşuna basılır.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // 1. Bonus Kutusu
            LiquidGlassButton(
                onClick = { onTeachKind(BonusBoxKind.BLUE_BONUS) },
                accentColor = tactical.auroraCyan,
                contentColor = Color(0xFF03141E),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("teach_box_bonus"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Inventory2,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                )
                Text(
                    text = "Bonus Kutusu Olarak Öğret",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
            }

            // 2. Hediye Paketi
            LiquidGlassButton(
                onClick = { onTeachKind(BonusBoxKind.GIFT_BOX) },
                accentColor = Color(0xFFF472B6),
                contentColor = Color(0xFF1F0616),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("teach_box_gift"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CardGiftcard,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                )
                Text(
                    text = "Hediye Paketi Olarak Öğret",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
            }

            // 3. Palladium
            LiquidGlassButton(
                onClick = { onTeachKind(BonusBoxKind.PALLADIUM) },
                accentColor = Color(0xFFF59E0B),
                contentColor = Color(0xFF1C0E02),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("teach_box_palladium"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Diamond,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                )
                Text(
                    text = "Palladium Olarak Öğret",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
            }

            // Secondary row: False positive suppression + optional OpenCV object fallback
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onSuppressNoise,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("teach_box_suppress"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, tactical.alert.copy(alpha = 0.65f)),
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
                        text = "Kutu Değil — Yoksay",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val track = draft.nearbyTrack
                if (track != null && onOpenObjectCorrection != null) {
                    OutlinedButton(
                        onClick = { onOpenObjectCorrection(track) },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("teach_box_fallback_object"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Nesne",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
