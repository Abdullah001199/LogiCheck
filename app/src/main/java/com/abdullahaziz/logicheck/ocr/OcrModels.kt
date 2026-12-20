package com.abdullahaziz.logicheck.ocr

/**
 * One recognised word with its position on the page.
 * Produced by [HocrParser] from Tesseract's hOCR output and consumed by [SheetParser].
 * Deliberately free of Android types so it can be unit-tested on the JVM.
 */
data class OcrWord(
    val line: Int,
    val x: Int,
    val y: Int,
    val w: Int,
    val h: Int,
    val conf: Int,
    val text: String
) {
    val centerX: Int get() = x + w / 2
}

/** One parsed table row. */
data class SheetRow(
    val code: String,
    val description: String,
    val batch: String,
    val qtyText: String,
    val needsReview: Boolean,
    val warning: String?,
    val codeDoubtful: Boolean = false,
    val batchDoubtful: Boolean = false,
    val qtyDoubtful: Boolean = false
) {
    val qtyValue: Long get() = qtyText.replace(",", "").replace(" ", "").trim().toLongOrNull() ?: 0L
}

data class SheetParseResult(
    val rows: List<SheetRow>,
    val grandTotal: Long?,
    /** True when the OCR engine returned Arabic in visual (reversed) order, as Tesseract 4/5 does. */
    val arabicReversed: Boolean
)
