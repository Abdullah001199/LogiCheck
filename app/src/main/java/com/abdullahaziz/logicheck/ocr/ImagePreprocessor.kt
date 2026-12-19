package com.abdullahaziz.logicheck.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlin.math.max

/**
 * Automatic offline image enhancement applied silently before OCR:
 * - EXIF upright orientation correction
 * - Safe downsampling (max 2200px edge) to prevent OOM on large camera shots
 * - Grayscale + automatic percentile contrast stretch for clearer table text
 * - Skew-angle rotation helper used in the automatic second OCR pass
 */
object ImagePreprocessor {

    private const val MAX_DIMENSION = 2200

    fun loadAndEnhance(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: return null

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DIMENSION)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val upright = applyExifOrientation(rawBitmap, orientation)
        if (upright !== rawBitmap) rawBitmap.recycle()

        val scaled = scaleDownIfNeeded(upright, MAX_DIMENSION)
        if (scaled !== upright) upright.recycle()

        val enhanced = autoContrastGrayscale(scaled)
        if (enhanced !== scaled) scaled.recycle()

        return enhanced
    }

    fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val largest = max(width, height)
        while ((largest / inSampleSize) > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val targetW = max(1, (bitmap.width * ratio).toInt())
        val targetH = max(1, (bitmap.height * ratio).toInt())
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun autoContrastGrayscale(source: Bitmap): Bitmap {
        val histogram = IntArray(256)
        val stepX = max(1, source.width / 160)
        val stepY = max(1, source.height / 160)
        var total = 0

        var y = 0
        while (y < source.height) {
            var x = 0
            while (x < source.width) {
                val px = source.getPixel(x, y)
                val lum = ((0.299 * Color.red(px)) + (0.587 * Color.green(px)) + (0.114 * Color.blue(px)))
                    .toInt()
                    .coerceIn(0, 255)
                histogram[lum]++
                total++
                x += stepX
            }
            y += stepY
        }

        val lowTarget = (total * 0.03).toInt()
        val highTarget = (total * 0.97).toInt()
        var acc = 0
        var low = 0
        var high = 255
        for (i in 0..255) {
            acc += histogram[i]
            if (acc >= lowTarget) {
                low = i
                break
            }
        }
        acc = 0
        for (i in 0..255) {
            acc += histogram[i]
            if (acc >= highTarget) {
                high = i
                break
            }
        }

        val span = max(40, high - low)
        val contrast = (240f / span).coerceIn(1.1f, 2.0f)
        val translate = (-low * contrast + 8f).coerceIn(-120f, 40f)

        val grayMatrix = ColorMatrix().apply { setSaturation(0f) }
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        grayMatrix.postConcat(contrastMatrix)

        val output = Bitmap.createBitmap(
            max(1, source.width),
            max(1, source.height),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(output)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(grayMatrix)
        }
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }
}
