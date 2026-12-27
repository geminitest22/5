package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.CaptureStatus
import com.example.core.ClassificationSource
import com.example.core.FrameAnalysisSnapshot
import com.example.core.GameObjectClass
import com.example.core.VisionConfig
import com.example.bot.BonusBoxHit
import com.example.bot.BonusBoxKind
import com.example.bot.BotConfig
import com.example.bot.PortalDetection
import com.example.bot.PortalSource
import com.example.bot.VisualEnemyHit
import com.example.ocr.NpcOcrConfig
import com.example.ocr.NpcOcrSnapshot
import com.example.ocr.TargetingMode
import com.example.ui.theme.LocalTacticalColors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun LiveAnalysisViewport(
    bitmap: Bitmap?,
    maskBitmap: Bitmap?,
    orientationLabel: String,
    snapshot: FrameAnalysisSnapshot,
    config: VisionConfig,
    status: CaptureStatus,
    npcOcrSnapshot: NpcOcrSnapshot = NpcOcrSnapshot(),
    npcOcrConfig: NpcOcrConfig = NpcOcrConfig(),
    botConfig: BotConfig = BotConfig(),
    visualEnemyHit: VisualEnemyHit? = null,
    bonusBoxHit: BonusBoxHit? = null,
    detectedPortals: List<PortalDetection> = emptyList(),
    currentMapName: String? = null,
    radiationDanger: Boolean = false,
    onTapNormalized: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tactical = LocalTacticalColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val activeColor = tactical.active
    val pausedColor = tactical.paused

    val aspectRatio = remember(bitmap, snapshot.aspectRatio) {
        if (bitmap != null && bitmap.height > 0) {
            (bitmap.width.toFloat() / bitmap.height.toFloat()).coerceIn(0.45f, 2.2f)
        } else {
            16f / 10f
        }
    }

    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 24f
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }
    }
    val badgeBgPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
    }

    val borderColor = when {
        radiationDanger -> tactical.alert.copy(alpha = 0.90f)
        snapshot.lockedTarget != null -> activeColor.copy(alpha = 0.78f)
        status == CaptureStatus.PAUSED -> pausedColor.copy(alpha = 0.68f)
        status == CaptureStatus.CAPTURING -> primaryColor.copy(alpha = 0.68f)
        else -> Color.White.copy(alpha = 0.34f)
    }

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.56f),
            borderColor,
            Color.White.copy(alpha = 0.14f),
            borderColor.copy(alpha = 0.52f),
        )
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0x99060E1C))
            .border(1.2.dp, borderBrush, RoundedCornerShape(24.dp))
            .testTag("live_analysis_viewport")
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (size.width > 0 && size.height > 0) {
                        onTapNormalized(
                            (offset.x / size.width.toFloat()).coerceIn(0f, 1f),
                            (offset.y / size.height.toFloat()).coerceIn(0f, 1f),
                        )
                    }
                }
            },
    ) {
        val activeBitmap = if (config.showDetectionMask && maskBitmap != null) maskBitmap else bitmap
        if (activeBitmap != null) {
            val imageBitmap = remember(activeBitmap) { activeBitmap.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = stringResource(R.string.cd_live_frame_preview),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val previewPainter = if (LocalInspectionMode.current) {
                painterResource(R.drawable.img_orbital_backdrop_1798307851694)
            } else null
            AsyncImage(
                model = R.drawable.img_orbital_backdrop_1798307851694,
                contentDescription = stringResource(R.string.cd_orbital_backdrop),
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0x66070B12), Color(0xAA070B12), Color(0xCC070B12))
                        )
                    )
            )
        }

        // Autonomous Multi-Class Overlay Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            val gridColor = primaryColor.copy(alpha = 0.10f)
            for (i in 1..3) {
                val gx = w * (i / 4f)
                val gy = h * (i / 4f)
                drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            }

            // Corner HUD framing brackets
            val br = 22.dp.toPx().coerceAtMost(minOf(w, h) * 0.14f)
            val bracketColor = primaryColor.copy(alpha = 0.55f)
            val bs = 2.dp.toPx()
            drawLine(bracketColor, Offset(0f, br), Offset(0f, 0f), bs)
            drawLine(bracketColor, Offset(0f, 0f), Offset(br, 0f), bs)
            drawLine(bracketColor, Offset(w - br, 0f), Offset(w, 0f), bs)
            drawLine(bracketColor, Offset(w, 0f), Offset(w, br), bs)
            drawLine(bracketColor, Offset(0f, h - br), Offset(0f, h), bs)
            drawLine(bracketColor, Offset(0f, h), Offset(br, h), bs)
            drawLine(bracketColor, Offset(w - br, h), Offset(w, h), bs)
            drawLine(bracketColor, Offset(w, h - br), Offset(w, h), bs)

            val autoShipX = snapshot.detectedShipAnchorX
            val autoShipY = snapshot.detectedShipAnchorY
            val useShipAnchor = config.useAutoShipAnchor && autoShipX != null && autoShipY != null
            val anchorOffset = if (useShipAnchor) {
                Offset(autoShipX * w, autoShipY * h)
            } else {
                Offset(config.anchorX * w, config.anchorY * h)
            }

            // Intercept guidance vector
            val locked = snapshot.lockedTarget
            if (config.showAnchorAndVector && locked != null && bitmap != null) {
                drawLine(
                    color = activeColor.copy(alpha = 0.92f),
                    start = anchorOffset,
                    end = Offset(locked.targetX * w, locked.targetY * h),
                    strokeWidth = 2.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
                )
            }

            // Anchor reticle (highlights emerald when auto-locked to detected player ship)
            if (config.showAnchorAndVector && bitmap != null) {
                val anchorColor = if (useShipAnchor) activeColor else primaryColor.copy(alpha = 0.72f)
                val r = 9.dp.toPx()
                drawCircle(
                    color = anchorColor,
                    radius = r,
                    center = anchorOffset,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
                drawLine(anchorColor, Offset(anchorOffset.x - r - 6f, anchorOffset.y), Offset(anchorOffset.x + r + 6f, anchorOffset.y), 1.2.dp.toPx())
                drawLine(anchorColor, Offset(anchorOffset.x, anchorOffset.y - r - 6f), Offset(anchorOffset.x, anchorOffset.y + r + 6f), 1.2.dp.toPx())
            }

            // Draw all recognized multi-class game objects
            for (track in snapshot.trackedObjects) {
                val left = track.box.left * w
                val top = track.box.top * h
                val right = track.box.right * w
                val bottom = track.box.bottom * h
                val boxW = (right - left).coerceAtLeast(8f)
                val boxH = (bottom - top).coerceAtLeast(8f)
                val cx = track.centerX * w
                val cy = track.centerY * h

                val boxColor = if (track.isLockedTarget) activeColor else tactical.colorFor(track.objectClass)
                val isUnknown = track.objectClass == GameObjectClass.UNKNOWN

                if (config.showBoundingBoxes) {
                    val strokeW = if (track.isLockedTarget || track.objectClass == GameObjectClass.PLAYER_SHIP) {
                        2.5.dp.toPx()
                    } else {
                        1.7.dp.toPx()
                    }
                    val dashEffect = if (isUnknown || track.objectClass == GameObjectClass.UI_ELEMENT) {
                        PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    } else null
                    drawRect(
                        color = boxColor.copy(alpha = if (track.missedFrames > 0) 0.42f else 0.92f),
                        topLeft = Offset(left, top),
                        size = Size(boxW, boxH),
                        style = Stroke(width = strokeW, pathEffect = dashEffect),
                    )

                    if (track.isLockedTarget) {
                        val dR = maxOf(boxW, boxH) * 0.68f
                        val diamond = Path().apply {
                            moveTo(cx, cy - dR)
                            lineTo(cx + dR, cy)
                            lineTo(cx, cy + dR)
                            lineTo(cx - dR, cy)
                            close()
                        }
                        drawPath(
                            path = diamond,
                            color = activeColor.copy(alpha = 0.55f),
                            style = Stroke(width = 1.4.dp.toPx()),
                        )
                    }
                }

                // Velocity arrow
                if (config.showVelocityVectors && (abs(track.velocityX) > 0.002f || abs(track.velocityY) > 0.002f)) {
                    val endX = (cx + track.velocityX * w * 3.5f).coerceIn(0f, w)
                    val endY = (cy + track.velocityY * h * 3.5f).coerceIn(0f, h)
                    drawLine(boxColor.copy(alpha = 0.85f), Offset(cx, cy), Offset(endX, endY), strokeWidth = 1.8.dp.toPx())
                    val angle = atan2(endY - cy, endX - cx)
                    val headLen = 9f
                    drawLine(boxColor, Offset(endX, endY), Offset(endX - headLen * cos(angle - 0.5f), endY - headLen * sin(angle - 0.5f)), 1.8.dp.toPx())
                    drawLine(boxColor, Offset(endX, endY), Offset(endX - headLen * cos(angle + 0.5f), endY - headLen * sin(angle + 0.5f)), 1.8.dp.toPx())
                }

                // Label badge (Class + conf% + LRN marker when user-trained)
                if (config.showLabels) {
                    val confPct = (track.confidence * 100f).toInt()
                    val srcTag = if (track.source == ClassificationSource.LEARNED) "★" else ""
                    val text = "${track.objectClass.shortLabel}$srcTag $confPct%"
                    val textW = labelPaint.measureText(text)
                    val padH = 7f
                    val pillH = 28f
                    val pillLeft = left.coerceIn(2f, (w - textW - padH * 2f).coerceAtLeast(2f))
                    val pillTop = (top - pillH - 3f).let { if (it < 4f) bottom + 3f else it }
                        .coerceIn(2f, (h - pillH - 2f).coerceAtLeast(2f))

                    badgeBgPaint.color = Color(0xDC070B12).toArgb()
                    drawContext.canvas.nativeCanvas.drawRoundRect(
                        pillLeft,
                        pillTop,
                        pillLeft + textW + padH * 2f,
                        pillTop + pillH,
                        7f,
                        7f,
                        badgeBgPaint,
                    )
                    labelPaint.color = boxColor.toArgb()
                    drawContext.canvas.nativeCanvas.drawText(
                        text,
                        pillLeft + padH,
                        pillTop + pillH - 7f,
                        labelPaint,
                    )
                }
            }

            // NPC OCR ROI boundary & matched green boxes + Y-offset tap crosshair
            if (npcOcrConfig.targetingMode == TargetingMode.NPC_OCR && bitmap != null) {
                val roiLeft = npcOcrConfig.roiMarginHorizontal * w
                val roiTop = npcOcrConfig.roiMarginVertical * h
                val roiW = (1f - npcOcrConfig.roiMarginHorizontal * 2f).coerceAtLeast(0.1f) * w
                val roiH = (1f - npcOcrConfig.roiMarginVertical * 2f).coerceAtLeast(0.1f) * h
                drawRect(
                    color = activeColor.copy(alpha = 0.28f),
                    topLeft = Offset(roiLeft, roiTop),
                    size = Size(roiW, roiH),
                    style = Stroke(
                        width = 1.2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                    ),
                )

                val srcH = npcOcrSnapshot.sourceHeight.takeIf { it > 0 }?.toFloat() ?: h
                val offsetNormY = npcOcrConfig.yOffsetPx.toFloat() / srcH

                for (npc in npcOcrSnapshot.detections) {
                    val left = npc.box.left * w
                    val top = npc.box.top * h
                    val right = npc.box.right * w
                    val bottom = npc.box.bottom * h
                    val boxW = (right - left).coerceAtLeast(10f)
                    val boxH = (bottom - top).coerceAtLeast(10f)
                    val cx = npc.centerX * w
                    val cy = npc.centerY * h
                    val tapY = ((npc.centerY + offsetNormY).coerceIn(0.02f, 0.98f)) * h

                    // Green bounding box around recognized NPC name
                    drawRect(
                        color = activeColor,
                        topLeft = Offset(left, top),
                        size = Size(boxW, boxH),
                        style = Stroke(width = if (npc.isPrimaryTarget) 2.6.dp.toPx() else 1.8.dp.toPx()),
                    )

                    // Connector line from NPC name center to tap offset point
                    drawLine(
                        color = activeColor.copy(alpha = 0.85f),
                        start = Offset(cx, cy),
                        end = Offset(cx, tapY),
                        strokeWidth = 1.6.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f),
                    )

                    // Tap target crosshair at (centerX, centerY + yOffset)
                    val targetR = if (npc.isPrimaryTarget) 11.dp.toPx() else 8.dp.toPx()
                    drawCircle(
                        color = activeColor.copy(alpha = 0.24f),
                        radius = targetR,
                        center = Offset(cx, tapY),
                    )
                    drawCircle(
                        color = activeColor,
                        radius = targetR,
                        center = Offset(cx, tapY),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                    drawCircle(
                        color = activeColor,
                        radius = 3.dp.toPx(),
                        center = Offset(cx, tapY),
                    )
                    drawLine(activeColor, Offset(cx - targetR - 5f, tapY), Offset(cx + targetR + 5f, tapY), 1.4.dp.toPx())
                    drawLine(activeColor, Offset(cx, tapY - targetR - 5f), Offset(cx, tapY + targetR + 5f), 1.4.dp.toPx())

                    // Label pill above matched NPC text
                    val fuzzyTag = if (npc.editDistance > 0) " ~${npc.editDistance}" else ""
                    val labelText = "NPC: ${npc.matchedTargetName}$fuzzyTag"
                    val textW = labelPaint.measureText(labelText)
                    val padH = 8f
                    val pillH = 28f
                    val pillLeft = left.coerceIn(2f, (w - textW - padH * 2f).coerceAtLeast(2f))
                    val pillTop = (top - pillH - 4f).let { if (it < 4f) bottom + 4f else it }
                        .coerceIn(2f, (h - pillH - 2f).coerceAtLeast(2f))

                    badgeBgPaint.color = Color(0xE6061A14).toArgb()
                    drawContext.canvas.nativeCanvas.drawRoundRect(
                        pillLeft,
                        pillTop,
                        pillLeft + textW + padH * 2f,
                        pillTop + pillH,
                        7f,
                        7f,
                        badgeBgPaint,
                    )
                    labelPaint.color = activeColor.toArgb()
                    drawContext.canvas.nativeCanvas.drawText(
                        labelText,
                        pillLeft + padH,
                        pillTop + pillH - 7f,
                        labelPaint,
                    )
                }
            }

            // DarkBot calibrated Minimap patrol box & Fire button crosshair
            val mmLeft = botConfig.minimapLeft * w
            val mmTop = botConfig.minimapTop * h
            val mmW = (botConfig.minimapRight - botConfig.minimapLeft).coerceAtLeast(0.05f) * w
            val mmH = (botConfig.minimapBottom - botConfig.minimapTop).coerceAtLeast(0.05f) * h
            if (botConfig.patrolEnabled) {
                drawRect(
                    color = primaryColor.copy(alpha = 0.55f),
                    topLeft = Offset(mmLeft, mmTop),
                    size = Size(mmW, mmH),
                    style = Stroke(
                        width = 1.6.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f),
                    ),
                )
            }
            if (botConfig.autoFireEnabled) {
                val fx = botConfig.fireButtonX * w
                val fy = botConfig.fireButtonY * h
                val fireCol = tactical.alert.copy(alpha = 0.8f)
                drawCircle(fireCol, radius = 12.dp.toPx(), center = Offset(fx, fy), style = Stroke(width = 1.8.dp.toPx()))
                drawLine(fireCol, Offset(fx - 18f, fy), Offset(fx + 18f, fy), 1.4.dp.toPx())
                drawLine(fireCol, Offset(fx, fy - 18f), Offset(fx, fy + 18f), 1.4.dp.toPx())
            }
            if (botConfig.collectBoxesEnabled && botConfig.useCollectButton) {
                val bx = botConfig.collectButtonX * w
                val by = botConfig.collectButtonY * h
                val collectCol = Color(0xFFFACC15).copy(alpha = 0.78f)
                drawCircle(collectCol, radius = 10.dp.toPx(), center = Offset(bx, by), style = Stroke(width = 1.6.dp.toPx()))
                drawLine(collectCol, Offset(bx - 14f, by), Offset(bx + 14f, by), 1.2.dp.toPx())
                drawLine(collectCol, Offset(bx, by - 14f), Offset(bx, by + 14f), 1.2.dp.toPx())
            }

            // Visual Red-Bar Enemy Hit overlay
            if (visualEnemyHit != null && bitmap != null) {
                val ew = (visualEnemyHit.widthNorm * w).coerceAtLeast(24f)
                val eh = (visualEnemyHit.heightNorm * h).coerceAtLeast(10f)
                val el = visualEnemyHit.centerX * w - ew * 0.5f
                val et = visualEnemyHit.centerY * h - eh * 0.5f
                drawRect(
                    color = tactical.alert,
                    topLeft = Offset(el, et),
                    size = Size(ew, eh),
                    style = Stroke(width = 2.dp.toPx()),
                )
            }

            // Detected Space Aces Bonus / Cargo Box reticle
            if (botConfig.collectBoxesEnabled && bonusBoxHit != null && bitmap != null) {
                val bw = (bonusBoxHit.widthNorm * w).coerceAtLeast(18.dp.toPx())
                val bh = (bonusBoxHit.heightNorm * h).coerceAtLeast(18.dp.toPx())
                val bx = bonusBoxHit.centerX * w
                val by = bonusBoxHit.centerY * h
                val boxColor = when (bonusBoxHit.kind) {
                    BonusBoxKind.BLUE_BONUS -> tactical.auroraCyan
                    BonusBoxKind.GIFT_BOX -> Color(0xFFF472B6)
                    BonusBoxKind.PALLADIUM -> Color(0xFFF59E0B)
                    BonusBoxKind.GOLD_CARGO -> Color(0xFFFACC15)
                }
                drawRect(
                    color = boxColor.copy(alpha = 0.22f),
                    topLeft = Offset(bx - bw * 0.5f, by - bh * 0.5f),
                    size = Size(bw, bh),
                )
                drawRect(
                    color = boxColor,
                    topLeft = Offset(bx - bw * 0.5f, by - bh * 0.5f),
                    size = Size(bw, bh),
                    style = Stroke(width = 2.dp.toPx()),
                )
                val tag = "${bonusBoxHit.kind.shortLabel} ${(bonusBoxHit.confidence * 100).toInt()}%"
                val textW = labelPaint.measureText(tag)
                val padH = 7f
                val pillH = 26f
                val pillLeft = (bx - textW * 0.5f - padH).coerceIn(4f, (w - textW - padH * 2f).coerceAtLeast(4f))
                val pillTop = (by - bh * 0.5f - pillH - 4f).let { if (it < 4f) by + bh * 0.5f + 4f else it }
                    .coerceIn(2f, (h - pillH - 2f).coerceAtLeast(2f))
                badgeBgPaint.color = Color(0xE607111F).toArgb()
                drawContext.canvas.nativeCanvas.drawRoundRect(
                    pillLeft,
                    pillTop,
                    pillLeft + textW + padH * 2f,
                    pillTop + pillH,
                    7f,
                    7f,
                    badgeBgPaint,
                )
                labelPaint.color = boxColor.toArgb()
                drawContext.canvas.nativeCanvas.drawText(tag, pillLeft + padH, pillTop + pillH - 6f, labelPaint)
            }

            // Detected Space Aces Jump Portals (Playfield vortex rings + Minimap portal markers)
            if (botConfig.portalDetectionEnabled && bitmap != null) {
                val portalCyan = tactical.auroraCyan
                val portalViolet = tactical.auroraViolet
                for (portal in detectedPortals) {
                    val px = portal.centerX * w
                    val py = portal.centerY * h
                    if (portal.source == PortalSource.MINIMAP_MARKER) {
                        val pr = (portal.radiusNorm * w).coerceIn(5.dp.toPx(), 12.dp.toPx())
                        drawCircle(
                            color = portalCyan.copy(alpha = 0.25f),
                            radius = pr,
                            center = Offset(px, py),
                        )
                        drawCircle(
                            color = portalCyan,
                            radius = pr,
                            center = Offset(px, py),
                            style = Stroke(width = 1.6.dp.toPx()),
                        )
                    } else {
                        val pr = (portal.radiusNorm * w).coerceIn(18.dp.toPx(), minOf(w, h) * 0.22f)
                        drawCircle(
                            color = portalCyan.copy(alpha = 0.14f),
                            radius = pr,
                            center = Offset(px, py),
                        )
                        drawCircle(
                            color = portalCyan,
                            radius = pr,
                            center = Offset(px, py),
                            style = Stroke(
                                width = 2.2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 6f), 0f),
                            ),
                        )
                        drawCircle(
                            color = portalViolet.copy(alpha = 0.85f),
                            radius = (pr * 0.72f).coerceAtLeast(10.dp.toPx()),
                            center = Offset(px, py),
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                        val tick = 7.dp.toPx()
                        drawLine(portalCyan, Offset(px - pr - tick, py), Offset(px - pr + tick, py), 1.6.dp.toPx())
                        drawLine(portalCyan, Offset(px + pr - tick, py), Offset(px + pr + tick, py), 1.6.dp.toPx())
                        drawLine(portalCyan, Offset(px, py - pr - tick), Offset(px, py - pr + tick), 1.6.dp.toPx())
                        drawLine(portalCyan, Offset(px, py + pr - tick), Offset(px, py + pr + tick), 1.6.dp.toPx())

                        val dest = portal.destinationLabel?.let { "PORTAL → $it" } ?: "PORTAL (${(portal.confidence * 100).toInt()}%)"
                        val textW = labelPaint.measureText(dest)
                        val padH = 8f
                        val pillH = 28f
                        val pillLeft = (px - textW * 0.5f - padH).coerceIn(4f, (w - textW - padH * 2f).coerceAtLeast(4f))
                        val pillTop = (py - pr - pillH - 6f).let { if (it < 4f) py + pr + 6f else it }
                            .coerceIn(2f, (h - pillH - 2f).coerceAtLeast(2f))
                        badgeBgPaint.color = Color(0xE6051628).toArgb()
                        drawContext.canvas.nativeCanvas.drawRoundRect(
                            pillLeft,
                            pillTop,
                            pillLeft + textW + padH * 2f,
                            pillTop + pillH,
                            8f,
                            8f,
                            badgeBgPaint,
                        )
                        labelPaint.color = portalCyan.toArgb()
                        drawContext.canvas.nativeCanvas.drawText(
                            dest,
                            pillLeft + padH,
                            pillTop + pillH - 7f,
                            labelPaint,
                        )
                    }
                }
            }
        }

        // Autonomous idle state
        if (bitmap == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Radar,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Autonomous Vision Standby",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tap Start to grant MediaProjection permission and detect ship, spheres, enemies, obstacles, and HUD elements live on screen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }

        // Top-left engine + source badge
        if (bitmap != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                shape = RoundedCornerShape(6.dp),
                color = Color(0xD2070B12),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = when {
                            config.showDetectionMask -> "MASK VIEW"
                            snapshot.isFromPhoto -> "CALIBRATION IMG"
                            else -> "LIVE $orientationLabel"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (snapshot.isFromPhoto || config.showDetectionMask) primaryColor else activeColor,
                    )
                    val mapSuffix = currentMapName?.let { " • $it" } ?: ""
                    val portalSuffix = if (detectedPortals.isNotEmpty()) " • PRT:${detectedPortals.size}" else ""
                    Text(
                        text = "• ${snapshot.trackedObjects.size} OBJ$mapSuffix$portalSuffix • ${snapshot.engineType.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (status == CaptureStatus.PAUSED) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(10.dp),
                shape = RoundedCornerShape(8.dp),
                color = tactical.pausedContainer.copy(alpha = 0.92f),
            ) {
                Text(
                    text = "Paused — tap any bounding box to correct its class and train the learner",
                    style = MaterialTheme.typography.labelSmall,
                    color = tactical.paused,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        } else if (bitmap != null && snapshot.isFromPhoto) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(10.dp),
                shape = RoundedCornerShape(10.dp),
                color = Color(0xDE071426),
                border = androidx.compose.foundation.BorderStroke(1.dp, tactical.auroraCyan.copy(alpha = 0.55f)),
            ) {
                Text(
                    text = "Öğretmek için resimde Bonus, Hediye Paketi veya Palladium kutusunun üstüne dokunun",
                    style = MaterialTheme.typography.labelSmall,
                    color = tactical.auroraCyan,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
    }
}
