package com.abdullahaziz.logicheck.ocr

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import com.googlecode.tesseract.android.TessBaseAPI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Reads a printed stock sheet the way a person does: find the table, then read it column
 * by column.
 *
 * Nothing here is tied to a particular sheet. The rows and columns come from the rules
 * printed on the page itself (see [TableGrid]); which column holds the code, the name,
 * the batch and the quantity is decided from the content of the cells, not from their
 * position. If the page has no table, [scan] returns nothing and the caller falls back to
 * plain text-line parsing.
 */
object PageScanner {

    private const val WORK_MAX_WIDTH = 2000

    data class Result(val rows: List<SheetRow>, val diagnostics: String)

    fun scan(engine: TessBaseAPI, source: Bitmap): Result {
        val work = scaleToWidth(source, WORK_MAX_WIDTH)
        val angle = estimateSkew(work)
        val page = if (abs(angle) >= 0.25f) rotate(work, angle) ?: work else work
        if (page !== work && !work.isRecycled) work.recycle()

        val dark = binarize(page)
        val grid = TableGrid.detect(dark, page.width, page.height)
        val diag = "grid: rows=${grid.rowBands.size} cols=${grid.columnBands.size} angle=$angle"
        if (!grid.hasRows || !grid.hasColumns || grid.rowBands.size < 2) {
            if (page !== source && !page.isRecycled) page.recycle()
            return Result(emptyList(), "$diag (no table)")
        }

        // Read each column strip once; Tesseract gets a narrow band of one column, which is
        // far more reliable than asking it to lay out a whole page of small text.
        val columnTexts = mutableListOf<Map<Int, String>>()
        for (band in grid.columnBands) {
            val x0 = (band.first + 2).coerceAtLeast(0)
            val x1 = (band.last - 2).coerceAtMost(page.width - 1)
            if (x1 - x0 < 12) {
                columnTexts.add(emptyMap())
                continue
            }
            val top = (grid.horizontalLines.first() + 1).coerceAtLeast(0)
            val bottom = (grid.horizontalLines.last() - 1).coerceAtMost(page.height - 1)
            if (bottom - top < 12) {
                columnTexts.add(emptyMap())
                continue
            }
            val strip = Bitmap.createBitmap(page, x0, top, x1 - x0, bottom - top)
            val cells = readStrip(engine, strip, grid.horizontalLines.map { it - top })
            if (!strip.isRecycled) strip.recycle()
            columnTexts.add(cells)
        }

        val rowCount = grid.rowBands.size
        val rows = List(rowCount) { index ->
            columnTexts.map { col -> col[index]?.trim().orEmpty() }
        }

        val typed = typeColumns(rows)
        val out = rows.mapIndexed { index, cells ->
            SheetRow(
                code = digitsOf(cells.getOrElse(typed.code) { "" }),
                description = cells.getOrElse(typed.name) { "" }.trim(),
                batch = cells.getOrElse(typed.batch) { "" }.trim(),
                qtyText = digitsOf(cells.getOrElse(typed.qty) { "" }),
                needsReview = digitsOf(cells.getOrElse(typed.code) { "" }).length < 6 ||
                    digitsOf(cells.getOrElse(typed.qty) { "" }).isEmpty(),
                warning = null,
                codeDoubtful = digitsOf(cells.getOrElse(typed.code) { "" }).length < 6,
                batchDoubtful = cells.getOrElse(typed.batch) { "" }.trim().isEmpty(),
                qtyDoubtful = digitsOf(cells.getOrElse(typed.qty) { "" }).isEmpty()
            )
        }.filter { it.code.isNotEmpty() || it.qtyText.isNotEmpty() }

        val summary = "$diag | rows=${out.size} cols=${typed.code}/${typed.name}/${typed.batch}/${typed.qty}"
        if (page !== source && !page.isRecycled) page.recycle()
        return Result(out, summary)
    }

    /**
     * Reads the page row by row: each printed row band is cut out on its own, enlarged, and read
     * as a single line. On photographed sheets a whole row in one pass beats a narrow column
     * strip, because Tesseract sees the words in their real order. The tokens are then typed by
     * what they look like, not by where they sit: the longest run of digits is the code, a token
     * carrying a date separator is the batch, and the number after the batch is the quantity.
     */
    fun scanRows(engine: TessBaseAPI, source: Bitmap): Result {
        val work = scaleToWidth(source, WORK_MAX_WIDTH)
        val angle = estimateSkew(work)
        val page = if (abs(angle) >= 0.25f) rotate(work, angle) ?: work else work
        if (page !== work && !work.isRecycled) work.recycle()

        val dark = binarize(page)
        val grid = TableGrid.detect(dark, page.width, page.height)
        val diag = "rowstrips: rows=${grid.rowBands.size} angle=$angle"
        if (grid.rowBands.size < 2) {
            if (page !== source && !page.isRecycled) page.recycle()
            return Result(emptyList(), "$diag (no rows)")
        }

        val out = mutableListOf<SheetRow>()
        for (band in grid.rowBands) {
            val top = (band.first + 2).coerceAtLeast(0)
            val bottom = (band.last - 2).coerceAtMost(page.height - 1)
            if (bottom - top < 8) continue
            val strip = Bitmap.createBitmap(page, 0, top, page.width, bottom - top)
            val enlarged = Bitmap.createScaledBitmap(strip, strip.width * 2, strip.height * 2, true)
            if (!strip.isRecycled) strip.recycle()
            val text = readLine(engine, enlarged)
            if (!enlarged.isRecycled) enlarged.recycle()
            val row = typeRow(text)
            if (row != null) out.add(row)
        }

        val summary = "$diag | rows=${out.size}"
        if (page !== source && !page.isRecycled) page.recycle()
        return Result(out, summary)
    }

    /**
     * Reads the table cell by cell. Row bands come from the printed rules; column bands come
     * from where the words on the page actually line up, so no vertical rules are needed (many
     * printed sheets have none). Each cell is cropped on its own, enlarged and read alone, so a
     * value can never be pulled from the neighbouring column - which is what merged the batch and
     * the quantity into the code before.
     *
     * Arabic comes back from Tesseract in visual order, so text cells are flipped back to the
     * order a reader expects.
     */
    suspend fun scanCells(engine: TessBaseAPI, source: Bitmap): Result {
        val work = scaleToWidth(source, WORK_MAX_WIDTH)
        val angle = estimateSkew(work)
        val page = if (abs(angle) >= 0.25f) rotate(work, angle) ?: work else work
        if (page !== work && !work.isRecycled) work.recycle()

        val dark = binarize(page)
        val grid = TableGrid.detect(dark, page.width, page.height)
        if (grid.rowBands.size < 2) {
            if (page !== source && !page.isRecycled) page.recycle()
            return Result(emptyList(), "cells: no rows")
        }

        val words = try {
            engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
            engine.clear()
            engine.setImage(page)
            HocrParser.parse(engine.getHOCRText(0).orEmpty())
        } catch (_: Throwable) {
            emptyList()
        }
        if (words.isEmpty()) {
            if (page !== source && !page.isRecycled) page.recycle()
            return Result(emptyList(), "cells: no words")
        }

        // Columns: where words sit in a vertical band, grouped with a gap threshold. The band is
        // padded by half the median word height so a cell is never clipped at its edge.
        val tolerance = page.width * 0.03
        val bands = mutableListOf<MutableList<OcrWord>>()
        for (w in words.sortedBy { it.centerX }) {
            val last = bands.lastOrNull()
            if (last != null && abs(w.centerX - last.last().centerX) <= tolerance) last.add(w)
            else bands.add(mutableListOf(w))
        }
        val columns = bands
            .filter { it.size >= 3 }
            .map { band -> band.minOf { it.x }..band.maxOf { it.x + it.w } }
            .sortedBy { it.first }
        if (columns.size < 2) {
            if (page !== source && !page.isRecycled) page.recycle()
            return Result(emptyList(), "cells: no columns")
        }

        val margin = (page.width * 0.012f).toInt().coerceAtLeast(6)
        fun readCell(column: IntRange, top: Int, bottom: Int, whitelist: String?): String {
            val x0 = (column.first - margin).coerceIn(0, page.width - 1)
            val x1 = (column.last + margin).coerceIn(x0 + 1, page.width)
            val y0 = (top + 2).coerceIn(0, page.height - 1)
            val y1 = (bottom - 2).coerceIn(y0 + 1, page.height)
            if (x1 - x0 < 10 || y1 - y0 < 8) return ""
            val crop = try {
                Bitmap.createBitmap(page, x0, y0, x1 - x0, y1 - y0)
            } catch (_: Throwable) {
                return ""
            }
            val big = try {
                Bitmap.createScaledBitmap(crop, crop.width * 3, crop.height * 3, true)
            } catch (_: Throwable) {
                crop
            }
            if (big !== crop && !crop.isRecycled) crop.recycle()
            val text = try {
                engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
                engine.clear()
                engine.setImage(big)
                if (whitelist != null) {
                    engine.setVariable(TessBaseAPI.VAR_CHAR_WHITELIST, whitelist)
                } else {
                    engine.setVariable(TessBaseAPI.VAR_CHAR_WHITELIST, "")
                }
                engine.getUTF8Text().orEmpty().trim()
            } catch (_: Throwable) {
                ""
            } finally {
                if (!big.isRecycled) big.recycle()
            }
            return text
        }

        val rowBands = grid.rowBands.filter { it.last - it.first >= 8 }
        // First pass: every cell as plain text, so the columns can be typed by what they hold.
        val firstPass = rowBands.map { band ->
            columns.map { column -> readCell(column, band.first, band.last, null) }
        }

        fun digitsOfCell(text: String) = text.filter { it.isDigit() }
        fun isNumericCell(text: String): Boolean {
            val digits = digitsOfCell(text)
            return digits.isNotEmpty() && digits.length >= (text.replace(" ", "").length * 0.7).toInt()
        }
        val stats = columns.indices.map { index ->
            val cells = firstPass.mapNotNull { it.getOrNull(index) }.filter { it.isNotBlank() }
            val numeric = cells.count { isNumericCell(it) }
            val digits = cells.filter { isNumericCell(it) }.map { digitsOfCell(it).length }.sorted()
            Triple(
                index,
                if (cells.isEmpty()) 0.0 else numeric.toDouble() / cells.size,
                if (digits.isEmpty()) 0 else digits[digits.size / 2]
            )
        }
        val numericColumns = stats.filter { it.second >= 0.6 && it.third >= 2 }
        val codeColumn = numericColumns.maxByOrNull { it.third }?.first ?: -1
        val slashColumn = columns.indices
            .filter { index -> index != codeColumn && firstPass.any { it.getOrNull(index)?.contains('/') == true } }
            .maxByOrNull { index -> firstPass.count { it.getOrNull(index)?.contains('/') == true } }
            ?: -1
        val qtyColumn = numericColumns
            .filter { it.first != codeColumn && it.first != slashColumn }
            .maxByOrNull { it.first }?.first
            ?: -1
        val nameColumn = columns.indices
            .filter { it != codeColumn && it != slashColumn && it != qtyColumn }
            .maxByOrNull { index -> firstPass.count { it.getOrNull(index)?.any { ch -> ch.isLetter() } == true } }
            ?: -1

        val out = mutableListOf<SheetRow>()
        rowBands.forEachIndexed { index, band ->
            val raw = firstPass.getOrElse(index) { emptyList() }
            fun cellAt(column: Int, whitelist: String? = null): String {
                if (column < 0 || column >= raw.size) return ""
                val text = raw[column]
                // Re-read a damaged numeric cell with a digits-only whitelist before giving up on it.
                if (whitelist != null && (text.isBlank() || digitsOfCell(text).length < 4)) {
                    return readCell(columns[column], band.first, band.last, whitelist)
                }
                return text
            }
            val code = digitsOfCell(cellAt(codeColumn, "0123456789"))
            val batch = cellAt(slashColumn, "0123456789/-.").replace(" ", "")
                .replace(Regex("^[^0-9]+|[^0-9]+$"), "")
            val qty = digitsOfCell(cellAt(qtyColumn, "0123456789,."))
            val name = cellAt(nameColumn)
                .split(' ')
                .filter { it.isNotBlank() }
                .joinToString(" ") { flipArabic(it) }
            if (code.isEmpty() && qty.isEmpty() && name.isEmpty()) return@forEachIndexed
            val warnings = mutableListOf<String>()
            if (code.length < 6) warnings.add("الكود غير واضح")
            if (batch.isEmpty()) warnings.add("التشغيلة غير واضحة")
            if (qty.isEmpty()) warnings.add("راجع الكمية")
            out.add(
                SheetRow(
                    code = code,
                    description = name,
                    batch = batch,
                    qtyText = qty,
                    needsReview = warnings.isNotEmpty(),
                    warning = warnings.takeIf { it.isNotEmpty() }?.joinToString(" • "),
                    codeDoubtful = code.length < 6,
                    batchDoubtful = batch.isEmpty(),
                    qtyDoubtful = qty.isEmpty()
                )
            )
        }

        val summary = "cells: rows=${rowBands.size} cols=${columns.size} " +
            "roles=$codeColumn/$nameColumn/$slashColumn/$qtyColumn out=${out.size}"
        if (page !== source && !page.isRecycled) page.recycle()
        return Result(out, summary)
    }

    /** Tesseract emits Arabic in visual order; flip it back to reading order. */
    private fun flipArabic(token: String): String {
        if (token.none { it.code in 0x0600..0x06FF }) return token
        return token.reversed()
    }

    private fun readLine(engine: TessBaseAPI, strip: Bitmap): String = try {
        engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
        engine.clear()
        engine.setImage(strip)
        engine.getUTF8Text().orEmpty()
    } catch (_: Throwable) {
        ""
    }

    private fun typeRow(text: String): SheetRow? {
        val tokens = text.split(' ', '\t', '|').map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null

        val numerics = mutableListOf<Pair<String, String>>()
        val texts = mutableListOf<String>()
        for (token in tokens) {
            val digits = digitsOf(token)
            val compact = token.replace(" ", "")
            val hasRealDigit = token.any { it.isDigit() }
            if (hasRealDigit && digits.isNotEmpty() && digits.length >= (compact.length * 0.7).toInt()) {
                numerics.add(token to digits)
            } else {
                texts.add(token)
            }
        }
        if (numerics.isEmpty()) return null

        val code = numerics.filter { it.second.length >= 6 }.maxByOrNull { it.second.length }
        val codeLength = code?.second?.length ?: 0

        var batchToken: String? = null
        for ((token, digits) in numerics) {
            if (code != null && token == code.first) continue
            if (token.any { it == '/' || it == '-' || it == '.' } &&
                digits.length in 3..max(6, codeLength - 1)
            ) {
                batchToken = token
                break
            }
        }

        var qty: String? = null
        if (batchToken != null) {
            // A quantity can be glued to the batch number ("1599/26933").
            val glued = Regex("^(\\d{1,4}[/\\-.]\\d{1,4})(\\d{2,7})$").find(batchToken)
            if (glued != null) {
                batchToken = glued.groupValues[1]
                qty = glued.groupValues[2]
            } else {
                val batchIndex = numerics.indexOfFirst { it.first == batchToken }
                qty = numerics.drop(batchIndex + 1).firstOrNull { it.first != code?.first }?.second
            }
        }
        if (qty == null) {
            qty = numerics.filter { it.first != code?.first && it.first != batchToken }.lastOrNull()?.second
        }
        if (code == null && qty == null) return null

        val name = texts.joinToString(" ") { flipArabic(it) }
            .replace(Regex("\\s+"), " ")
            .trim()
        val cleanBatch = batchToken?.replace(Regex("^[^0-9]+|[^0-9]+$"), "").orEmpty()
        val warnings = mutableListOf<String>()
        if (code == null) warnings.add("الكود غير واضح")
        if (name.length < 3) warnings.add("الاسم غير مكتمل")
        if (qty == null) warnings.add("راجع الكمية")
        return SheetRow(
            code = code?.second.orEmpty(),
            description = name,
            batch = cleanBatch,
            qtyText = qty.orEmpty(),
            needsReview = warnings.isNotEmpty(),
            warning = warnings.takeIf { it.isNotEmpty() }?.joinToString(" • "),
            codeDoubtful = code == null,
            batchDoubtful = cleanBatch.isEmpty(),
            qtyDoubtful = qty == null
        )
    }

    private data class ColumnRoles(val code: Int, val name: Int, val batch: Int, val qty: Int)

    /** Decides which column is which from what it contains, not from where it sits. */
    private fun typeColumns(rows: List<List<String>>): ColumnRoles {
        val columnCount = rows.maxOfOrNull { it.size } ?: 0
        if (columnCount == 0) return ColumnRoles(-1, -1, -1, -1)

        data class Stat(val index: Int, val numericShare: Double, val medianDigits: Double, val letters: Int, val slashes: Int)

        val stats = (0 until columnCount).map { c ->
            val cells = rows.mapNotNull { it.getOrNull(c) }.filter { it.isNotBlank() }
            val digits = cells.map { digitsOf(it).length }
            val numeric = cells.count { isNumeric(it) }
            Stat(
                index = c,
                numericShare = if (cells.isEmpty()) 0.0 else numeric.toDouble() / cells.size,
                medianDigits = if (digits.isEmpty()) 0.0 else digits.sorted()[digits.size / 2].toDouble(),
                letters = cells.sumOf { cell -> cell.count { it.isLetter() } },
                slashes = cells.count { it.contains('/') || it.contains('-') }
            )
        }

        val numericColumns = stats.filter { it.numericShare >= 0.6 && it.medianDigits >= 2 }
        val code = numericColumns.maxByOrNull { it.medianDigits }?.index ?: -1
        val rest = numericColumns.filter { it.index != code }
        val qty = rest.maxByOrNull { it.index }?.index ?: -1
        val batch = rest.filter { it.index != qty }
            .maxByOrNull { it.slashes }?.index
            ?: rest.firstOrNull { it.index != qty }?.index
            ?: -1
        val name = stats.filter { it.index != code && it.index != qty && it.index != batch }
            .maxByOrNull { it.letters }?.index ?: -1
        return ColumnRoles(code, name, batch, qty)
    }

    private fun readStrip(engine: TessBaseAPI, strip: Bitmap, lineOffsets: List<Int>): Map<Int, String> {
        val out = mutableMapOf<Int, MutableList<OcrWord>>()
        try {
            engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
            engine.clear()
            engine.setImage(strip)
            val words = HocrParser.parse(engine.getHOCRText(0).orEmpty())
            for (word in words) {
                val y = word.y + word.h / 2
                var band = -1
                for (i in 0 until lineOffsets.size - 1) {
                    if (y >= lineOffsets[i] && y <= lineOffsets[i + 1]) {
                        band = i
                        break
                    }
                }
                if (band >= 0) out.getOrPut(band) { mutableListOf() }.add(word)
            }
        } catch (_: Throwable) {
            return emptyMap()
        }
        return out.mapValues { (_, words) ->
            words.sortedBy { it.x }.joinToString(" ") { it.text }
        }
    }

    private fun isNumeric(text: String): Boolean {
        val digits = digitsOf(text)
        if (digits.isEmpty()) return false
        val compact = text.replace(" ", "")
        return digits.length >= (compact.length * 0.6).toInt()
    }

    private fun digitsOf(text: String): String {
        val builder = StringBuilder()
        for (ch in text) {
            when {
                ch.isDigit() -> builder.append(ch)
                ch == 'O' || ch == 'o' -> builder.append('0')
                ch == 'I' || ch == 'l' || ch == '|' -> builder.append('1')
                ch == 'S' -> builder.append('5')
            }
        }
        return builder.toString()
    }

    private fun scaleToWidth(source: Bitmap, target: Int): Bitmap {
        if (source.width <= target) return source
        val ratio = target.toFloat() / source.width
        return Bitmap.createScaledBitmap(source, target, max(1, (source.height * ratio).roundToInt()), true)
    }

    private fun rotate(source: Bitmap, degrees: Float): Bitmap? = try {
        val matrix = Matrix().apply { postRotate(degrees) }
        Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    } catch (_: Throwable) {
        null
    }

    /**
     * Estimates how far the page is tilted by rotating a small copy and keeping the angle
     * whose horizontal projection is sharpest (text lines line up).
     */
    private fun estimateSkew(source: Bitmap): Float {
        val width = 700
        val small = Bitmap.createScaledBitmap(
            source,
            width,
            max(1, (source.height * width.toFloat() / source.width).roundToInt()),
            true
        )
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        val gray = IntArray(pixels.size) { i ->
            val c = pixels[i]
            (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
        }
        if (!small.isRecycled) small.recycle()

        var bestAngle = 0f
        var bestScore = -1.0
        var angle = -3f
        while (angle <= 3.0001f) {
            val score = projectionScore(gray, width, small.height, angle)
            if (score > bestScore) {
                bestScore = score
                bestAngle = angle
            }
            angle += 0.5f
        }
        return bestAngle
    }

    private fun projectionScore(gray: IntArray, width: Int, height: Int, degrees: Float): Double {
        val rad = Math.toRadians(degrees.toDouble())
        val sin = kotlin.math.sin(rad)
        val cos = kotlin.math.cos(rad)
        val cx = width / 2.0
        val cy = height / 2.0
        val profile = DoubleArray(height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (gray[y * width + x] >= 128) continue
                val dy = (y - cy)
                val dx = (x - cx)
                val ry = (cy + dx * sin + dy * cos).toInt()
                if (ry in 0 until height) profile[ry] += 1.0
            }
        }
        var score = 0.0
        for (i in 1 until height) {
            val d = profile[i] - profile[i - 1]
            score += d * d
        }
        return score
    }

    private fun binarize(bitmap: Bitmap): Array<BooleanArray> {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val histogram = IntArray(256)
        val gray = IntArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            val g = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
            gray[i] = g
            histogram[g]++
        }
        val threshold = TableGrid.otsuThreshold(histogram, gray.size)
        return Array(height) { y ->
            val row = BooleanArray(width)
            val base = y * width
            for (x in 0 until width) row[x] = gray[base + x] < threshold
            row
        }
    }
}
