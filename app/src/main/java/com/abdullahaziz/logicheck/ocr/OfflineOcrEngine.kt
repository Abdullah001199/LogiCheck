package com.abdullahaziz.logicheck.ocr

import android.content.Context
import android.net.Uri
import com.abdullahaziz.logicheck.data.ParsedItemDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class BatchOcrSummary(
    val items: List<ParsedItemDraft>,
    val processedImages: Int,
    val failedImages: Int,
    val detectedGrandTotal: Long?,
    val errorDetail: String? = null
)

/**
 * Fully offline OCR pipeline: decode one photo at a time, read it with the bundled
 * Tesseract model (Arabic + English), turn the hOCR into table rows, and keep the
 * reason for any failure so the user sees something actionable instead of a silent
 * "could not read image".
 */
object OfflineOcrEngine {

    suspend fun processImages(
        context: Context,
        uris: List<Uri>,
        onProgress: (done: Int, total: Int) -> Unit
    ): BatchOcrSummary = withContext(Dispatchers.Default) {
        val items = mutableListOf<ParsedItemDraft>()
        var nextTempId = 1L
        var processed = 0
        var failed = 0
        var detectedTotal: Long? = null
        var lastError: String? = null

        val engine = when (val result = TesseractOcr.engine(context)) {
            is TesseractOcr.EngineResult.Failed -> {
                return@withContext BatchOcrSummary(
                    items = emptyList(),
                    processedImages = 0,
                    failedImages = uris.size,
                    detectedGrandTotal = null,
                    errorDetail = result.reason
                )
            }
            is TesseractOcr.EngineResult.Ready -> result.api
        }

        uris.forEachIndexed { index, uri ->
            when (val loaded = ImagePreprocessor.loadForOcr(context, uri)) {
                is ImagePreprocessor.Load.Failed -> {
                    failed++
                    lastError = loaded.reason
                }
                is ImagePreprocessor.Load.Ok -> {
                    try {
                        engine.clear()
                        engine.setImage(loaded.bitmap)
                        val hocr = engine.getHOCRText(0)
                        val words = HocrParser.parse(hocr.orEmpty())
                        if (words.isEmpty()) {
                            failed++
                            lastError = "لم يتم التعرف على أي نص في الصورة"
                        } else {
                            val parsed = SheetParser.parse(words)
                            parsed.rows.forEach { row ->
                                items.add(
                                    ParsedItemDraft(
                                        tempId = nextTempId++,
                                        code = row.code,
                                        description = row.description,
                                        batch = row.batch,
                                        qtyText = row.qtyText,
                                        needsReview = row.needsReview,
                                        warningReason = row.warning
                                    )
                                )
                            }
                            if (parsed.grandTotal != null) detectedTotal = parsed.grandTotal
                            processed++
                        }
                    } catch (t: Throwable) {
                        failed++
                        lastError = "خطأ أثناء القراءة: ${t.message ?: t.javaClass.simpleName}"
                    } finally {
                        if (!loaded.bitmap.isRecycled) loaded.bitmap.recycle()
                    }
                }
            }
            onProgress(index + 1, uris.size)
        }

        BatchOcrSummary(
            items = items,
            processedImages = processed,
            failedImages = failed,
            detectedGrandTotal = detectedTotal,
            errorDetail = lastError
        )
    }
}
