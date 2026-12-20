package com.abdullahaziz.logicheck.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Loads a photo once, at a size Tesseract can read, and converts it to the high-contrast
 * grayscale it reads best.
 *
 * The image is read from the content URI into memory exactly once and decoded from those
 * bytes, because a picker URI's stream cannot always be reopened, and because
 * BitmapFactory returns null for a bounds-only decode, which previously made every image
 * look unreadable.
 */
object ImagePreprocessor {

    private const val MAX_EDGE = 2400
    private const val MIN_EDGE = 1400
    private const val MAX_BYTES = 40 * 1024 * 1024

    sealed class Load {
        data class Ok(val bitmap: Bitmap) : Load()
        data class Failed(val reason: String) : Load()
    }

    fun loadForOcr(context: Context, uri: Uri): Load {
        val authority = uri.authority ?: "?"

        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (t: Throwable) {
            return Load.Failed("تعذر فتح الصورة: ${t.javaClass.simpleName}: ${t.message}")
        } ?: return Load.Failed("تعذر فتح الصورة: لا يوجد وصول للملف ($authority)")

        if (bytes.isEmpty()) return Load.Failed("ملف الصورة فارغ ($authority)")
        if (bytes.size > MAX_BYTES) {
            return Load.Failed("حجم الصورة كبير جداً (${bytes.size / (1024 * 1024)}MB)")
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            val mime = bounds.outMimeType ?: "غير معروف"
            return Load.Failed("صيغة الصورة غير مدعومة ($mime، ${bytes.size / 1024}KB)")
        }

        val decoded = decodeSampled(bytes, bounds.outWidth, bounds.outHeight)
            ?: return Load.Failed(
                "تعذر فك ترميز الصورة (${bounds.outWidth}x${bounds.outHeight}، " +
                    "${bounds.outMimeType ?: "?"}، ${bytes.size / 1024}KB)"
            )

        var bitmap = applyOrientation(decoded, readOrientation(bytes))
        if (bitmap !== decoded && !decoded.isRecycled) decoded.recycle()

        bitmap = upscaleIfTiny(bitmap)
        bitmap = toHighContrastGray(bitmap)
        return Load.Ok(bitmap)
    }

    private fun decodeSampled(bytes: ByteArray, width: Int, height: Int): Bitmap? {
        var sample = 1
        while (max(width, height) / sample > MAX_EDGE) sample *= 2

        repeat(4) {
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            try {
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                if (bitmap != null) return bitmap
            } catch (_: OutOfMemoryError) {
                // retry with a bigger sample size below
            } catch (_: Throwable) {
                return null
            }
            sample *= 2
        }
        return null
    }

    private fun readOrientation(bytes: ByteArray): Int = try {
        ByteArrayInputStream(bytes).use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }
    } catch (_: Throwable) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun applyOrientation(source: Bitmap, orientation: Int): Bitmap {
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
            else -> return source
        }
        return try {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        } catch (_: OutOfMemoryError) {
            source
        }
    }

    /** Small photos read badly; Tesseract likes roughly 300 dpi, so nudge tiny images up. */
    private fun upscaleIfTiny(source: Bitmap): Bitmap {
        val largest = max(source.width, source.height)
        if (largest >= MIN_EDGE) return source
        val factor = min(2.5f, MIN_EDGE.toFloat() / largest.toFloat())
        val target = Bitmap.createScaledBitmap(
            source,
            (source.width * factor).toInt().coerceAtLeast(1),
            (source.height * factor).toInt().coerceAtLeast(1),
            true
        )
        if (target !== source && !source.isRecycled) source.recycle()
        return target
    }

    private fun toHighContrastGray(source: Bitmap): Bitmap {
        val matrix = ColorMatrix().apply {
            setSaturation(0f)
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        1.6f, 0f, 0f, 0f, -40f,
                        0f, 1.6f, 0f, 0f, -40f,
                        0f, 0f, 1.6f, 0f, -40f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        val output = try {
            Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        } catch (_: OutOfMemoryError) {
            return source
        }
        val canvas = Canvas(output)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        if (!source.isRecycled) source.recycle()
        return output
    }
}
