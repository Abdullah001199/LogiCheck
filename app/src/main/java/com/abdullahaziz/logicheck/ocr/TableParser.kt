package com.abdullahaziz.logicheck.ocr

import android.graphics.Rect
import com.abdullahaziz.logicheck.data.ParsedItemDraft
import kotlin.math.abs
import kotlin.math.max

data class OcrLineSegment(
    val text: String,
    val box: Rect
)

data class ParsedTableResult(
    val items: List<ParsedItemDraft>,
    val detectedGrandTotal: Long?
)

/**
 * Reconstructs warehouse table rows from ML Kit line bounding boxes:
 * - Supports standard 4-column layout: Code | Description | Batch | Quantity
 * - Automatically skips column headers and extracts Grand Total for verification
 * - Flags suspicious/incomplete rows so the user can fix them quickly
 */
object TableParser {

    private val PURE_CODE_REGEX = Regex("""^[A-Za-z0-9\-/]{4,16}$""")
    private val NUMERIC_CODE_REGEX = Regex("""^\d{5,14}$""")
    private val LEADING_CODE_SPLIT = Regex("""^(\d{5,14})\s+(.+)$""")
    private val NUMBER_REGEX = Regex("""^\d{1,3}(?:[,. ]\d{3})+$|^\d+$""")
    private val BATCH_LIKE_REGEX = Regex(
        """^(?:\(?blank\)?|-|\d{1,7}/\d{1,4}|\d{1,2}/\d{1,2}/\d{2,4}|\d{1,2}-[A-Za-z]{3}(?:-\d{2,4})?|\d{1,8})$""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_QTY_SPLIT = Regex("""^(.+?)\s+(\d{1,3}(?:[,.]\d{3})+|\d+)$""")
    private val TRAILING_BATCH_QTY_SPLIT = Regex(
        """^(.+?)\s+(\(?blank\)?|\d{1,7}/\d{1,4}|\d{1,2}/\d{1,2}/\d{2,4}|\d{1,2}-[A-Za-z]{3}(?:-\d{2,4})?)\s+(\d{1,3}(?:[,.]\d{3})+|\d+)$""",
        RegexOption.IGNORE_CASE
    )
    private val HEADER_NOISE_REGEX = Regex(
        """^(?:c|d|b|q|sum\s+of\s+b|qty|quantity|batch|code|item|description|total|page\s*\d+)$""",
        RegexOption.IGNORE_CASE
    )
    private val TOTAL_LINE_REGEX = Regex("""^total\s+\d.*""", RegexOption.IGNORE_CASE)
    private val ANY_INT_REGEX = Regex("""\d{1,3}(?:[,.]\d{3})+|\d+""")

    fun parseLines(
        segments: List<OcrLineSegment>,
        imageWidth: Int,
        startTempId: Long = 1L
    ): ParsedTableResult {
        val cleaned = segments
            .map { it.copy(text = normalizeRawText(it.text)) }
            .filter { it.text.isNotBlank() && it.text.any { ch -> ch.isLetterOrDigit() } }

        if (cleaned.isEmpty()) {
            return ParsedTableResult(emptyList(), null)
        }

        val heights = cleaned.map { max(1, it.box.height()) }.sorted()
        val medianHeight = heights[heights.size / 2]
        val yTolerance = max(12f, medianHeight * 0.65f)

        val sortedByY = cleaned.sortedBy { it.box.centerY() }
        val rowBuckets = mutableListOf<MutableList<OcrLineSegment>>()
        val rowAnchors = mutableListOf<Float>()

        for (seg in sortedByY) {
            val cy = seg.box.centerY().toFloat()
            var bestRowIdx = -1
            var bestDist = Float.MAX_VALUE
            for (idx in rowAnchors.indices) {
                val dist = abs(cy - rowAnchors[idx])
                if (dist <= yTolerance && dist < bestDist) {
                    bestDist = dist
                    bestRowIdx = idx
                }
            }
            if (bestRowIdx >= 0) {
                val bucket = rowBuckets[bestRowIdx]
                bucket.add(seg)
                rowAnchors[bestRowIdx] = bucket.map { it.box.centerY() }.average().toFloat()
            } else {
                rowBuckets.add(mutableListOf(seg))
                rowAnchors.add(cy)
            }
        }

        val drafts = mutableListOf<ParsedItemDraft>()
        var grandTotal: Long? = null
        var nextId = startTempId

        val sortedBuckets = rowBuckets.zip(rowAnchors).sortedBy { it.second }.map { it.first }
        for (bucket in sortedBuckets) {
            val rowCells = bucket.sortedBy { it.box.left }
            val fullLine = rowCells.joinToString(" ") { it.text }.trim()

            if (fullLine.contains("grand total", ignoreCase = true) ||
                fullLine.contains("grandtotal", ignoreCase = true) ||
                TOTAL_LINE_REGEX.matches(fullLine)
            ) {
                val maybeTotal = extractLastPositiveLong(fullLine)
                if (maybeTotal != null && maybeTotal > 0) {
                    grandTotal = maybeTotal
                }
                continue
            }

            if (isHeaderRow(rowCells)) continue

            val tokens = expandCells(rowCells)
            if (tokens.isEmpty()) continue

            val parsed = parseRowTokens(tokens, rowCells, imageWidth, nextId)
            if (parsed != null) {
                drafts.add(parsed)
                nextId++
            }
        }

        return ParsedTableResult(drafts, grandTotal)
    }

    private fun isHeaderRow(cells: List<OcrLineSegment>): Boolean {
        val compact = cells.joinToString(" ") { it.text.trim() }
        if (compact.equals("C D Q Sum of B", ignoreCase = true)) return true
        if (compact.equals("C D B Q", ignoreCase = true)) return true
        val headerMatches = cells.count { cell ->
            HEADER_NOISE_REGEX.matches(cell.text.trim())
        }
        return headerMatches >= 2 || (cells.size == 1 && HEADER_NOISE_REGEX.matches(cells[0].text.trim()))
    }

    private fun expandCells(cells: List<OcrLineSegment>): List<String> {
        val result = mutableListOf<String>()
        for (cell in cells) {
            val raw = cell.text.trim()
                .replace("|", " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (raw.isBlank()) continue

            val leadMatch = LEADING_CODE_SPLIT.matchEntire(raw)
            if (result.isEmpty() && leadMatch != null) {
                result.add(leadMatch.groupValues[1])
                result.add(leadMatch.groupValues[2].trim())
                continue
            }

            val bqMatch = TRAILING_BATCH_QTY_SPLIT.matchEntire(raw)
            if (bqMatch != null && !NUMERIC_CODE_REGEX.matches(raw)) {
                result.add(bqMatch.groupValues[1].trim())
                result.add(bqMatch.groupValues[2].trim())
                result.add(bqMatch.groupValues[3].trim())
                continue
            }

            result.add(raw)
        }
        return result.filter { it.isNotBlank() }
    }

    private fun parseRowTokens(
        tokens: List<String>,
        rawCells: List<OcrLineSegment>,
        imageWidth: Int,
        tempId: Long
    ): ParsedItemDraft? {
        if (tokens.size == 1) {
            val only = tokens[0]
            if (only.length < 4 || !LEADING_CODE_SPLIT.matches(only)) return null
        }

        val working = tokens.toMutableList()
        var code = ""
        var batch = ""
        var qtyRaw = ""
        val warnings = mutableListOf<String>()

        // 1. Extract rightmost quantity
        val last = working.last()
        val cleanedLast = parseIntegerToken(last)
        if (cleanedLast != null) {
            qtyRaw = cleanedLast.toString()
            working.removeAt(working.lastIndex)
        } else {
            val trailSplit = TRAILING_QTY_SPLIT.matchEntire(last)
            if (trailSplit != null) {
                val parsedQty = parseIntegerToken(trailSplit.groupValues[2])
                if (parsedQty != null) {
                    working[working.lastIndex] = trailSplit.groupValues[1].trim()
                    qtyRaw = parsedQty.toString()
                }
            }
        }

        // 2. Extract leftmost code
        if (working.isNotEmpty()) {
            val first = working.first().trim()
            val normFirst = fixCommonCodeOcr(first)
            if (NUMERIC_CODE_REGEX.matches(normFirst)) {
                code = normFirst
                working.removeAt(0)
            } else if (PURE_CODE_REGEX.matches(first) && first.any { it.isDigit() } && working.size >= 2) {
                code = first
                working.removeAt(0)
            } else {
                val m = LEADING_CODE_SPLIT.matchEntire(first)
                if (m != null) {
                    code = m.groupValues[1]
                    working[0] = m.groupValues[2].trim()
                }
            }
        }

        // 3. Extract batch
        if (working.size >= 2) {
            val maybeBatch = working.last().trim()
            val batchCellLooksRight = rawCells.lastOrNull()?.let {
                it.box.left > imageWidth * 0.55f
            } ?: true
            if (BATCH_LIKE_REGEX.matches(maybeBatch) ||
                maybeBatch.equals("(blank)", ignoreCase = true) ||
                maybeBatch.equals("blank", ignoreCase = true) ||
                (maybeBatch.length <= 14 && batchCellLooksRight && !maybeBatch.contains(" "))
            ) {
                batch = normalizeBatch(maybeBatch)
                working.removeAt(working.lastIndex)
            }
        }

        val description = working.joinToString(" ").replace(Regex("""\s+"""), " ").trim()

        if (code.isBlank() && qtyRaw.isBlank() && description.length < 5) {
            return null
        }

        if (code.isBlank()) {
            warnings.add("الكود غير واضح")
        } else if (!PURE_CODE_REGEX.matches(code)) {
            warnings.add("راجع الكود")
        }
        if (description.length < 3) {
            warnings.add("الاسم غير مكتمل")
        }
        val qtyLong = qtyRaw.toLongOrNull()
        if (qtyLong == null || qtyLong <= 0L) {
            warnings.add("راجع الكمية")
        }

        return ParsedItemDraft(
            tempId = tempId,
            code = code,
            description = description,
            batch = batch,
            qtyText = qtyRaw,
            needsReview = warnings.isNotEmpty(),
            warningReason = warnings.takeIf { it.isNotEmpty() }?.joinToString(" • ")
        )
    }

    private fun normalizeRawText(text: String): String {
        val arabicDigits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val idx = arabicDigits.indexOf(ch)
            sb.append(if (idx >= 0) ('0' + idx) else ch)
        }
        return sb.toString()
            .replace('\u00A0', ' ')
            .replace('–', '-')
            .replace('—', '-')
            .trim()
    }

    private fun normalizeBatch(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.equals("(blank)", ignoreCase = true) ||
            trimmed.equals("blank", ignoreCase = true) ||
            trimmed.equals("(b1ank)", ignoreCase = true)
        ) {
            return "(blank)"
        }
        return trimmed
    }

    private fun fixCommonCodeOcr(raw: String): String {
        val t = raw.trim()
        if (t.length in 5..14 && t.count { it.isDigit() } >= t.length - 2) {
            return t.replace('O', '0')
                .replace('o', '0')
                .replace('I', '1')
                .replace('l', '1')
                .replace('S', '5')
        }
        return t
    }

    private fun parseIntegerToken(token: String): Long? {
        val t = token.trim()
            .replace("O", "0")
            .replace("o", "0")
            .replace("l", "1")
        if (!NUMBER_REGEX.matches(t)) return null
        val digitsOnly = t.replace(",", "")
            .replace(".", "")
            .replace(" ", "")
        return digitsOnly.toLongOrNull()
    }

    private fun extractLastPositiveLong(line: String): Long? {
        val matches = ANY_INT_REGEX.findAll(line).toList()
        return matches.lastOrNull()?.value?.let { parseIntegerToken(it) }
    }
}
