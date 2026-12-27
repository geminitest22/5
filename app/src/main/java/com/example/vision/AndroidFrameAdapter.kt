package com.example.vision

import android.graphics.Bitmap
import android.media.Image
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt

data class PixelFrame(
    val pixels: IntArray,
    val width: Int,
    val height: Int,
    val sourceWidth: Int,
    val sourceHeight: Int,
) {
    val aspectRatio: Float
        get() = if (sourceHeight > 0) sourceWidth.toFloat() / sourceHeight.toFloat() else 9f / 16f
}

/**
 * Converts Android [Bitmap] and [ImageReader] RGBA_8888 frames into compact ARGB pixel buffers
 * suitable for high-FPS on-device detection.
 */
object AndroidFrameAdapter {

    fun fromBitmap(bitmap: Bitmap, targetWidth: Int): PixelFrame {
        val srcW = bitmap.width
        val srcH = bitmap.height
        val safeTargetW = targetWidth.coerceIn(120, max(120, srcW))
        val scaledBitmap = if (srcW > safeTargetW) {
            val scale = safeTargetW.toFloat() / srcW.toFloat()
            val targetH = (srcH * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, safeTargetW, targetH, true)
        } else {
            bitmap
        }

        val w = scaledBitmap.width
        val h = scaledBitmap.height
        val pixels = IntArray(w * h)
        scaledBitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        if (scaledBitmap !== bitmap) {
            scaledBitmap.recycle()
        }

        return PixelFrame(
            pixels = pixels,
            width = w,
            height = h,
            sourceWidth = srcW,
            sourceHeight = srcH,
        )
    }

    /**
     * Extracts a scaled ARGB thumbnail [Bitmap] and downscaled [PixelFrame] directly from an
     * [ImageReader] RGBA_8888 image while handling row stride padding.
     */
    fun fromRgbaImage(
        image: Image,
        analysisWidth: Int,
        previewWidth: Int = 540,
    ): Pair<Bitmap, PixelFrame> {
        val (preview, _, frame) = fromRgbaImageWithOcr(
            image = image,
            analysisWidth = analysisWidth,
            previewWidth = previewWidth,
            includeOcrBitmap = false,
        )
        return preview to frame
    }

    /**
     * Returns (previewBitmap, optionalHighResOcrBitmap, pixelFrame).
     * When [includeOcrBitmap] is true, the caller takes ownership of the returned OCR bitmap
     * and must recycle it when done. This preserves crisp text for ML Kit OCR instead of
     * running OCR on the 540px UI thumbnail.
     */
    fun fromRgbaImageWithOcr(
        image: Image,
        analysisWidth: Int,
        previewWidth: Int = 540,
        includeOcrBitmap: Boolean = false,
    ): Triple<Bitmap, Bitmap?, PixelFrame> {
        val plane = image.planes[0]
        val buffer: ByteBuffer = plane.buffer
        buffer.rewind()
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val paddedWidth = image.width + rowPadding / pixelStride

        val fullBitmap = Bitmap.createBitmap(
            paddedWidth,
            image.height,
            Bitmap.Config.ARGB_8888,
        )
        fullBitmap.copyPixelsFromBuffer(buffer)

        val cropped = if (paddedWidth != image.width) {
            Bitmap.createBitmap(fullBitmap, 0, 0, image.width, image.height).also {
                fullBitmap.recycle()
            }
        } else {
            fullBitmap
        }

        val ocrBitmap = if (includeOcrBitmap) cropped else null

        val previewBitmap = if (cropped.width > previewWidth) {
            val scale = previewWidth.toFloat() / cropped.width.toFloat()
            val targetH = (cropped.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(cropped, previewWidth, targetH, true).also {
                if (!includeOcrBitmap) {
                    cropped.recycle()
                }
            }
        } else {
            if (includeOcrBitmap) {
                cropped.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                cropped
            }
        }

        val frame = fromBitmap(previewBitmap, analysisWidth).copy(
            sourceWidth = image.width,
            sourceHeight = image.height,
        )
        return Triple(previewBitmap, ocrBitmap, frame)
    }

    fun maskPixelsToBitmap(maskPixels: IntArray, width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0 || maskPixels.size < width * height) return null
        return Bitmap.createBitmap(maskPixels, width, height, Bitmap.Config.ARGB_8888)
    }
}
