package com.abdullahaziz.logicheck.ocr

import android.graphics.Bitmap
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Optional second recogniser: Google's on-device Latin text model, which is usually stronger
 * than Tesseract on clean printed English tables. It is not a replacement - the app keeps
 * whichever reader scored better on the page - and it stays Latin-only, so Arabic sheets keep
 * going through Tesseract.
 *
 * The words come back with their bounding boxes, so they feed the same layout parser as the
 * Tesseract output and no separate row/column logic is needed here.
 */
object MlKitOcr {

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun readWords(bitmap: Bitmap): List<OcrWord> {
        val image = InputImage.fromBitmap(bitmap, 0)
        val text = try {
            recognizer.process(image).await()
        } catch (_: Throwable) {
            return emptyList()
        }
        val words = mutableListOf<OcrWord>()
        var line = 0
        for (block in text.textBlocks) {
            for (textLine in block.lines) {
                line++
                for (element in textLine.elements) {
                    val box = element.boundingBox ?: continue
                    val value = element.text.trim()
                    if (value.isEmpty()) continue
                    words.add(
                        OcrWord(
                            line = line,
                            x = box.left,
                            y = box.top,
                            w = box.width(),
                            h = box.height(),
                            conf = 90,
                            text = value
                        )
                    )
                }
            }
        }
        return words
    }

    /** Reads one small crop and returns its text as a single string. */
    suspend fun readText(bitmap: Bitmap): String =
        readWords(bitmap).sortedBy { it.x }.joinToString(" ") { it.text }.trim()

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { result -> if (continuation.isActive) continuation.resume(result) }
        addOnFailureListener { error -> if (continuation.isActive) continuation.resumeWithException(error) }
        addOnCanceledListener { continuation.cancel() }
    }
}
