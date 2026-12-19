package com.abdullahaziz.logicheck.ocr

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.abdullahaziz.logicheck.data.ParsedItemDraft
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.atan2

data class BatchOcrSummary(
    val items: List<ParsedItemDraft>,
    val processedImages: Int,
    val failedImages: Int,
    val detectedGrandTotal: Long?
)

/**
 * 100% offline OCR pipeline backed by ML Kit's bundled Latin text recognizer.
 * Automatically handles EXIF orientation, contrast enhancement, and skew correction
 * without exposing manual controls to the user.
 */
object OfflineOcrEngine {

    suspend fun processImages(
        context: Context,
        uris: List<Uri>,
        onProgress: (done: Int, total: Int) -> Unit
    ): BatchOcrSummary = withContext(Dispatchers.Default) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val allItems = mutableListOf<ParsedItemDraft>()
        var nextTempId = 1L
        var processed = 0
        var failed = 0
        var detectedTotal: Long? = null

        try {
            uris.forEachIndexed { index, uri ->
                var enhanced: Bitmap? = null
                var deskewed: Bitmap? = null
                try {
                    enhanced = ImagePreprocessor.loadAndEnhance(context, uri)
                    if (enhanced == null) {
                        failed++
                    } else {
                        var result = recognizer.process(InputImage.fromBitmap(enhanced, 0)).awaitResult()
                        var activeBitmap = enhanced

                        // Automatic deskew pass if table lines are tilted
                        val skewAngle = estimateSkewDegrees(result)
                        if (abs(skewAngle) in 1.2..20.0) {
                            deskewed = ImagePreprocessor.rotateBitmap(enhanced, -skewAngle.toFloat())
                            activeBitmap = deskewed
                            result = recognizer.process(InputImage.fromBitmap(deskewed, 0)).awaitResult()
                        }

                        val segments = collectSegments(result)
                        val parsed = TableParser.parseLines(
                            segments = segments,
                            imageWidth = activeBitmap.width,
                            startTempId = nextTempId
                        )
                        allItems.addAll(parsed.items)
                        nextTempId += parsed.items.size
                        if (parsed.detectedGrandTotal != null) {
                            detectedTotal = parsed.detectedGrandTotal
                        }
                        processed++
                    }
                } catch (_: Throwable) {
                    failed++
                } finally {
                    deskewed?.let { if (!it.isRecycled) it.recycle() }
                    enhanced?.let { if (!it.isRecycled) it.recycle() }
                }
                onProgress(index + 1, uris.size)
            }
        } finally {
            recognizer.close()
        }

        BatchOcrSummary(
            items = allItems,
            processedImages = processed,
            failedImages = failed,
            detectedGrandTotal = detectedTotal
        )
    }

    private fun collectSegments(text: Text): List<OcrLineSegment> {
        val list = mutableListOf<OcrLineSegment>()
        for (block in text.textBlocks) {
            for (line in block.lines) {
                val box = line.boundingBox ?: continue
                list.add(OcrLineSegment(text = line.text, box = box))
            }
        }
        return list
    }

    private fun estimateSkewDegrees(text: Text): Double {
        val angles = mutableListOf<Double>()
        for (block in text.textBlocks) {
            for (line in block.lines) {
                val pts = line.cornerPoints ?: continue
                if (pts.size < 2) continue
                val dx = (pts[1].x - pts[0].x).toDouble()
                val dy = (pts[1].y - pts[0].y).toDouble()
                if (dx > 80.0) {
                    val deg = Math.toDegrees(atan2(dy, dx))
                    if (abs(deg) <= 25.0) {
                        angles.add(deg)
                    }
                }
            }
        }
        if (angles.size < 3) return 0.0
        angles.sort()
        return angles[angles.size / 2]
    }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { value ->
        if (cont.isActive) cont.resume(value)
    }
    addOnFailureListener { error ->
        if (cont.isActive) cont.resumeWithException(error)
    }
    addOnCanceledListener {
        cont.cancel()
    }
}
