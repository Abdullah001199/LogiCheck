package com.abdullahaziz.logicheck.ocr

/**
 * Finds the printed grid of a stock sheet: the horizontal rules that separate rows and
 * the vertical rules that separate columns.
 *
 * Pure Kotlin over a boolean "is this pixel dark" map, so it can be unit-tested on the
 * JVM. It makes no assumption about the sheet: no fixed column count, no fixed order,
 * no known widths. If a page has no printed rules at all it simply returns empty lists
 * and the caller falls back to text-line parsing.
 */
object TableGrid {

    data class Grid(
        val horizontalLines: List<Int>,
        val verticalLines: List<Int>,
        val width: Int,
        val height: Int
    ) {
        val hasRows: Boolean get() = horizontalLines.size >= 3
        val hasColumns: Boolean get() = verticalLines.size >= 3
        val rowBands: List<IntRange>
            get() = horizontalLines.zipWithNext { a, b -> a..b }
        val columnBands: List<IntRange>
            get() = verticalLines.zipWithNext { a, b -> a..b }
    }

    /** Otsu threshold over a grayscale histogram; returns the cutoff value. */
    fun otsuThreshold(histogram: IntArray, total: Int): Int {
        var sum = 0.0
        for (i in 0 until 256) sum += i.toDouble() * histogram[i]
        var sumB = 0.0
        var wB = 0.0
        var best = -1.0
        var threshold = 128
        for (t in 0 until 256) {
            wB += histogram[t].toDouble()
            if (wB == 0.0) continue
            val wF = total - wB
            if (wF == 0.0) break
            sumB += t.toDouble() * histogram[t]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB * wF * (mB - mF) * (mB - mF)
            if (between > best) {
                best = between
                threshold = t
            }
        }
        return threshold.coerceAtLeast(100)
    }

    /** Masks of pixels that belong to a long horizontal or vertical run of dark pixels. */
    fun lineMasks(dark: Array<BooleanArray>, minHorizontalRun: Int, minVerticalRun: Int): Pair<Array<BooleanArray>, Array<BooleanArray>> {
        val height = dark.size
        val width = if (height > 0) dark[0].size else 0
        val horizontal = Array(height) { BooleanArray(width) }
        val vertical = Array(height) { BooleanArray(width) }

        for (y in 0 until height) {
            var x = 0
            while (x < width) {
                if (dark[y][x]) {
                    var end = x
                    while (end < width && dark[y][end]) end++
                    if (end - x >= minHorizontalRun) {
                        for (i in x until end) horizontal[y][i] = true
                    }
                    x = end
                } else {
                    x++
                }
            }
        }
        for (x in 0 until width) {
            var y = 0
            while (y < height) {
                if (dark[y][x]) {
                    var end = y
                    while (end < height && dark[end][x]) end++
                    if (end - y >= minVerticalRun) {
                        for (i in y until end) vertical[i][x] = true
                    }
                    y = end
                } else {
                    y++
                }
            }
        }
        return horizontal to vertical
    }

    /** Groups neighbouring indices into single line positions. */
    fun groupPositions(indices: List<Int>, gap: Int = 6): List<Int> {
        if (indices.isEmpty()) return emptyList()
        val groups = mutableListOf<MutableList<Int>>()
        for (i in indices) {
            val last = groups.lastOrNull()
            if (last != null && i - last.last() <= gap) last.add(i) else groups.add(mutableListOf(i))
        }
        return groups.map { g -> g.sum() / g.size }
    }

    fun detect(dark: Array<BooleanArray>, width: Int, height: Int): Grid {
        if (width <= 0 || height <= 0) return Grid(emptyList(), emptyList(), width, height)
        val (horizontal, vertical) = lineMasks(
            dark,
            minHorizontalRun = (width / 40).coerceAtLeast(15),
            minVerticalRun = (height / 40).coerceAtLeast(15)
        )

        val hCount = IntArray(height)
        for (y in 0 until height) {
            var c = 0
            val row = horizontal[y]
            for (x in 0 until width) if (row[x]) c++
            hCount[y] = c
        }
        val vCount = IntArray(width)
        for (x in 0 until width) {
            var c = 0
            for (y in 0 until height) if (vertical[y][x]) c++
            vCount[x] = c
        }

        // A printed rule spans a large part of the page; a tilted page spreads it over a few
        // rows, so each row is scored by the best count in a small window around it.
        val hScore = IntArray(height) { y ->
            var best = 0
            for (d in -2..2) {
                val yy = y + d
                if (yy in 0 until height && hCount[yy] > best) best = hCount[yy]
            }
            best
        }
        val vScore = IntArray(width) { x ->
            var best = 0
            for (d in -2..2) {
                val xx = x + d
                if (xx in 0 until width && vCount[xx] > best) best = vCount[xx]
            }
            best
        }
        val hCandidates = (0 until height).filter { y -> hScore[y] > 0.12 * width }
        val vCandidates = (0 until width).filter { x -> vScore[x] > 0.22 * height }

        return Grid(
            horizontalLines = groupPositions(hCandidates),
            verticalLines = groupPositions(vCandidates),
            width = width,
            height = height
        )
    }
}
