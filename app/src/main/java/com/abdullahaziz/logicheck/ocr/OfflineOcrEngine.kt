package com.abdullahaziz.logicheck.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import com.abdullahaziz.logicheck.data.ParsedItemDraft
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class BatchOcrSummary(
    val items: List<ParsedItemDraft>,
    val processedImages: Int,
    val failedImages: Int,
    val detectedGrandTotal: Long?,
    val errorDetail: String? = null,
    val diagnostics: String? = null
)

/**
 * Fully offline OCR pipeline: decode one photo at a time, read it with the bundled
 * Tesseract model (Arabic + English), turn the hOCR into table rows, and keep the reason
 * for any failure so the user sees something actionable instead of a silent
 * "could not read image".
 *
 * A page is read with up to three passes (normal, rotated 90 degrees, and automatic
 * layout) and the best result wins, because a photo taken sideways or of a sheet with
 * merged cells otherwise comes back empty.
 */
object OfflineOcrEngine {

    private data class Pass(val rotation: Float, val pageSegMode: Int)

    private val PASSES = listOf(
        Pass(0f, TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK),
        Pass(90f, TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK),
        Pass(0f, TessBaseAPI.PageSegMode.PSM_AUTO)
    )

    suspend fun processImages(
        context: Context,
        uris: List<Uri>,
        apiKey: String? = null,
        onProgress: (done: Int, total: Int) -> Unit
    ): BatchOcrSummary = withContext(Dispatchers.Default) {
        val items = mutableListOf<ParsedItemDraft>()
        var nextTempId = 1L
        var processed = 0
        var failed = 0
        var detectedTotal: Long? = null
        var lastError: String? = null
        val trace = mutableListOf<String>()

        val engine = when (val result = TesseractOcr.engine(context)) {
            is TesseractOcr.EngineResult.Failed -> {
                return@withContext BatchOcrSummary(
                    items = emptyList(),
                    processedImages = 0,
                    failedImages = uris.size,
                    detectedGrandTotal = null,
                    errorDetail = result.reason,
                    diagnostics = TesseractOcr.diagnostics(context) + " | images=" + uris.size
                )
            }
            is TesseractOcr.EngineResult.Ready -> result.api
        }

        uris.forEachIndexed { index, uri ->
            if (!apiKey.isNullOrBlank()) {
                val bytes = readBytes(context, uri)
                if (bytes != null) {
                    val gemini = GeminiOcr.readSheet(apiKey, bytes, index)
                    trace.add("img${index + 1}=${gemini.detail}")
                    if (!gemini.ok) lastError = "تعذر القراءة عبر Gemini: ${gemini.detail.removePrefix("gemini:")}"
                    if (gemini.rows.isNotEmpty()) {
                        gemini.rows.forEach { row ->
                            items.add(
                                ParsedItemDraft(
                                    tempId = nextTempId++,
                                    code = row.code,
                                    description = row.description,
                                    batch = row.batch,
                                    qtyText = row.qtyText,
                                    needsReview = row.needsReview,
                                    warningReason = row.warning,
                                    page = index,
                                    codeDoubtful = row.codeDoubtful,
                                    batchDoubtful = row.batchDoubtful,
                                    qtyDoubtful = row.qtyDoubtful
                                )
                            )
                        }
                        processed++
                        onProgress(index + 1, uris.size)
                        return@forEachIndexed
                    }
                }
            }
            when (val loaded = ImagePreprocessor.loadForOcr(context, uri)) {
                is ImagePreprocessor.Load.Failed -> {
                    failed++
                    lastError = loaded.reason
                    trace.add("img${index + 1}=load-failed:${loaded.reason}")
                }
                is ImagePreprocessor.Load.Ok -> {
                    try {
                        val reading = readBest(engine, loaded.bitmap)
                        val parsed = reading.parsed
                        trace.add("img${index + 1}=${reading.trace}")
                        if (parsed == null || parsed.rows.isEmpty()) {
                            failed++
                            lastError = "لم يتم التعرف على صفوف في الصورة"
                            trace.add("img${index + 1}=no-rows")
                        } else {
                            trace.add("img${index + 1}=rows:${parsed.rows.size}")
                            parsed.rows.forEach { row ->
                                items.add(
                                    ParsedItemDraft(
                                        tempId = nextTempId++,
                                        code = row.code,
                                        description = row.description,
                                        batch = row.batch,
                                        qtyText = row.qtyText,
                                        needsReview = row.needsReview,
                                        warningReason = row.warning,
                                        page = index,
                                        codeDoubtful = row.codeDoubtful,
                                        batchDoubtful = row.batchDoubtful,
                                        qtyDoubtful = row.qtyDoubtful
                                    )
                                )
                            }
                            parsed.grandTotal?.let { detectedTotal = it }
                            processed++
                        }
                    } catch (t: Throwable) {
                        failed++
                        lastError = "خطأ أثناء القراءة: ${t.message ?: t.javaClass.simpleName}"
                        trace.add("img${index + 1}=crash:${t.javaClass.simpleName}:${t.message}")
                    } finally {
                        if (!loaded.bitmap.isRecycled) loaded.bitmap.recycle()
                    }
                }
            }
            onProgress(index + 1, uris.size)
        }

        val diagnostics = buildString {
            append(TesseractOcr.diagnostics(context))
            append(" | ok=").append(processed).append(" failed=").append(failed)
            trace.take(3).forEach { append(" | ").append(it) }
        }

        BatchOcrSummary(
            items = items,
            processedImages = processed,
            failedImages = failed,
            detectedGrandTotal = detectedTotal,
            errorDetail = lastError,
            diagnostics = diagnostics
        )
    }

    /**
     * Runs the whole pipeline on a sheet bundled inside the APK, so the engine can be
     * checked on a device without any photo of the user's own.
     */
    suspend fun processSample(context: Context, assetName: String = "sample_sheet.jpg"): BatchOcrSummary =
        withContext(Dispatchers.Default) {
            val engine = when (val result = TesseractOcr.engine(context)) {
                is TesseractOcr.EngineResult.Failed -> return@withContext BatchOcrSummary(
                    emptyList(), 0, 1, null, result.reason, TesseractOcr.diagnostics(context)
                )
                is TesseractOcr.EngineResult.Ready -> result.api
            }
            val bitmap = try {
                context.assets.open(assetName).use { BitmapFactory.decodeStream(it) }
            } catch (t: Throwable) {
                null
            } ?: return@withContext BatchOcrSummary(
                emptyList(), 0, 1, null,
                "تعذر فتح الصورة التجريبية", TesseractOcr.diagnostics(context)
            )

            try {
                val reading = readBest(engine, bitmap)
                val parsed = reading.parsed
                val drafts = parsed?.rows.orEmpty().mapIndexed { index, row ->
                    ParsedItemDraft(
                        tempId = index + 1L,
                        code = row.code,
                        description = row.description,
                        batch = row.batch,
                        qtyText = row.qtyText,
                        needsReview = row.needsReview,
                        warningReason = row.warning,
                        codeDoubtful = row.codeDoubtful,
                        batchDoubtful = row.batchDoubtful,
                        qtyDoubtful = row.qtyDoubtful
                    )
                }
                BatchOcrSummary(
                    items = drafts,
                    processedImages = if (drafts.isEmpty()) 0 else 1,
                    failedImages = if (drafts.isEmpty()) 1 else 0,
                    detectedGrandTotal = parsed?.grandTotal,
                    errorDetail = if (drafts.isEmpty()) "لم يتم التعرف على صفوف في الصورة التجريبية" else null,
                    diagnostics = "self-test | " + TesseractOcr.diagnostics(context) + " | " + reading.trace
                )
            } catch (t: Throwable) {
                BatchOcrSummary(
                    emptyList(), 0, 1, null,
                    "خطأ في الاختبار: ${t.javaClass.simpleName}: ${t.message}",
                    TesseractOcr.diagnostics(context)
                )
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }

    /** Reads the picked image once, as the bytes that go to the recogniser. */
    private fun readBytes(context: Context, uri: Uri): ByteArray? = try {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    } catch (_: Throwable) {
        null
    }

    private data class Reading(val parsed: SheetParseResult?, val trace: String)

    /**
     * Reads one page several ways and keeps the reading that produced the most usable rows.
     * The cell reader is expensive (one recognition per cell), so it only runs when the cheaper
     * readers could not make sense of most of the page.
     */
    private suspend fun readBest(engine: TessBaseAPI, bitmap: Bitmap): Reading {
        val tableRows = try {
            PageScanner.scan(engine, bitmap).rows
        } catch (_: Throwable) {
            emptyList()
        }
        val stripRows = try {
            PageScanner.scanRows(engine, bitmap).rows
        } catch (_: Throwable) {
            emptyList()
        }
        val mlKitRows = try {
            SheetParser.parse(MlKitOcr.readWords(bitmap)).rows
        } catch (_: Throwable) {
            emptyList()
        }
        val textParsed = try {
            readPage(engine, bitmap)
        } catch (_: Throwable) {
            null
        }
        val textRows = textParsed?.rows.orEmpty()

        val tableScore = quality(tableRows)
        val stripScore = quality(stripRows)
        val mlKitScore = quality(mlKitRows)
        val textScore = quality(textRows)
        val detectedRows = maxOf(tableRows.size, stripRows.size, textRows.size, 1)
        val alreadyGood = maxOf(tableScore, stripScore, textScore) >= (detectedRows / 2)
        val cellRows = if (alreadyGood) emptyList() else try {
            PageScanner.scanCells(engine, bitmap).rows
        } catch (_: Throwable) {
            emptyList()
        }
        val cellScore = quality(cellRows)

        val best = maxOf(tableScore, stripScore, textScore, mlKitScore, cellScore)
        val parsed = when {
            best == 0 -> textParsed ?: SheetParseResult(tableRows, null, false)
            cellScore == best -> SheetParseResult(cellRows, null, false)
            mlKitScore == best -> SheetParseResult(mlKitRows, null, false)
            stripScore == best -> SheetParseResult(stripRows, null, false)
            tableScore == best -> SheetParseResult(tableRows, null, false)
            else -> textParsed
        }
        val winner = when {
            best == 0 -> "none"
            cellScore == best -> "cells"
            mlKitScore == best -> "mlkit"
            stripScore == best -> "strips"
            tableScore == best -> "table"
            else -> "text"
        }
        val trace = "table:${tableRows.size}/$tableScore strips:${stripRows.size}/$stripScore " +
            "text:${textRows.size}/$textScore mlkit:${mlKitRows.size}/$mlKitScore " +
            "cells:${cellRows.size}/$cellScore pick=$winner rows=${parsed?.rows?.size ?: 0}"
        return Reading(parsed, trace)
    }

    /**
     * How usable a page reading is: rows that carry both a long numeric code and a positive
     * quantity are the ones the user can act on without fixing them.
     */
    private fun quality(rows: List<SheetRow>): Int = rows.count { row ->
        row.code.count { it.isDigit() } >= 6 && (row.qtyText.toLongOrNull() ?: 0L) > 0L
    }

    private fun readPage(engine: TessBaseAPI, bitmap: Bitmap): SheetParseResult? {
        var best: SheetParseResult? = null
        for (pass in PASSES) {
            val page = if (pass.rotation == 0f) bitmap else rotate(bitmap, pass.rotation) ?: continue
            val parsed = try {
                engine.setPageSegMode(pass.pageSegMode)
                engine.clear()
                engine.setImage(page)
                SheetParser.parse(HocrParser.parse(engine.getHOCRText(0).orEmpty()))
            } finally {
                if (page !== bitmap && !page.isRecycled) page.recycle()
            }
            if (best == null || parsed.rows.size > (best?.rows?.size ?: 0)) best = parsed
            if ((best?.rows?.size ?: 0) >= 3) break
        }
        return best
    }

    private fun rotate(source: Bitmap, degrees: Float): Bitmap? = try {
        val matrix = Matrix().apply { postRotate(degrees) }
        Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Throwable) {
        null
    }
}
