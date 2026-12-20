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
                warning = null
            )
        }.filter { it.code.isNotEmpty() || it.qtyText.isNotEmpty() }

        val summary = "$diag | rows=${out.size} cols=${typed.code}/${typed.name}/${typed.batch}/${typed.qty}"
        if (page !== source && !page.isRecycled) page.recycle()
        return Result(out, summary)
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
