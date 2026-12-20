package com.abdullahaziz.logicheck.ocr

import kotlin.math.abs

/**
 * Turns a page of recognised words into inventory rows.
 *
 * The parser is layout-agnostic: it finds the code column from where long pure-digit
 * tokens line up, then treats the numeric token furthest from that column in the same
 * row as the quantity, the remaining numeric token as the batch, and everything else as
 * the Arabic description. That works for right-to-left Arabic sheets as well as
 * left-to-right ones, and it does not depend on the column order the sheet happens to use.
 */
object SheetParser {

    private val HEADER_WORDS = listOf(
        "الكود", "كود", "الصنف", "صنف", "الاسم", "اسم", "التشغيلة", "تشغيلة",
        "الكمية", "كمية", "البيان", "بيان", "الرصيد", "رصيد", "الوحدة", "وحدة"
    )

    private val TOTAL_WORDS = listOf(
        "الاجمالي", "الإجمالي", "اجمالي", "إجمالي", "المجموع", "مجموع", "total", "grand"
    )

    /** Very common words on a pharmaceutical stock sheet, used to work out text direction. */
    private val COMMON_WORDS = listOf(
        "مجم", "اقراص", "أقراص", "كبسولات", "شراب", "امبول", "أمبول", "مرهم",
        "نقط", "لبوس", "فيال", "فيشة", "كيس", "علبة"
    )

    private val DIGIT_MAP = mapOf(
        'O' to '0', 'o' to '0', 'D' to '0', 'Q' to '0',
        'I' to '1', 'l' to '1', '|' to '1', '!' to '1', 'i' to '1',
        'S' to '5', 's' to '5', 'B' to '8', 'Z' to '2', 'z' to '2'
    )

    fun parse(words: List<OcrWord>): SheetParseResult {
        if (words.isEmpty()) return SheetParseResult(emptyList(), null, false)

        val reversed = detectReversedArabic(words)

        val lines = words.groupBy { it.line }
            .toSortedMap()
            .values
            .map { line -> line.sortedBy { it.x } }
            .filter { it.isNotEmpty() }

        val pageWidth = words.maxOf { it.x + it.w }
        val bandTolerance = (pageWidth * 0.05).toInt().coerceAtLeast(80)

        // Codes are pure digit runs. Group them into vertical bands and pick the band whose
        // numbers are longest: a code is always the longest number printed on a stock sheet
        // row, while batch numbers are shorter.
        val codeBand: Int? = run {
            val candidates = lines.flatten().filter { word ->
                val text = word.text.trim()
                text.length >= 6 && text.all { it.isDigit() }
            }
            if (candidates.isEmpty()) return@run null
            val bands = mutableListOf<MutableList<OcrWord>>()
            for (word in candidates.sortedBy { it.centerX }) {
                val band = bands.firstOrNull { abs(it.first().centerX - word.centerX) <= bandTolerance }
                if (band != null) band.add(word) else bands.add(mutableListOf(word))
            }
            val best = bands.maxWithOrNull(
                compareBy({ band -> median(band.map { it.text.trim().length }) }, { band -> band.size })
            )
            best?.let { band -> median(band.map { it.centerX }) }
        }

        val rows = mutableListOf<SheetRow>()
        var grandTotal: Long? = null

        for (line in lines) {
            val numerics = mutableListOf<Pair<OcrWord, String>>()
            val texts = mutableListOf<OcrWord>()
            for (word in line) {
                val digits = digitsOf(word.text)
                val numeric = digits.isNotEmpty() && digits.length >= (word.text.length * 0.7).toInt()
                if (numeric) numerics.add(word to digits) else texts.add(word)
            }

            val fixedTexts = texts.map { fixToken(it.text, reversed) }
            val isTotalLine = fixedTexts.any { token ->
                val clean = token.replace(" ", "")
                TOTAL_WORDS.any { clean.contains(it) }
            }
            if (isTotalLine) {
                val biggest = numerics.maxByOrNull { it.second.toLongOrNull() ?: 0L }
                if (biggest != null) grandTotal = biggest.second.toLongOrNull()
                continue
            }

            if (numerics.isEmpty()) continue

            var code: String? = null
            if (codeBand != null) {
                code = numerics
                    .filter { it.second.length >= 6 && abs(it.first.centerX - codeBand) <= bandTolerance }
                    .maxByOrNull { it.first.conf }?.second
            }
            if (code == null) {
                code = numerics.filter { it.second.length >= 6 }
                    .maxByOrNull { it.second.length }?.second
            }

            val used = mutableSetOf<Pair<OcrWord, String>>()
            numerics.firstOrNull { it.second == code }?.let { used.add(it) }

            var qty: String? = null
            val remaining = numerics.filter { it !in used }
            if (remaining.isNotEmpty()) {
                val chosen = if (codeBand != null) {
                    remaining.maxByOrNull { abs(it.first.centerX - codeBand) }
                } else {
                    remaining.minByOrNull { it.second.length }
                }
                qty = chosen?.second
                chosen?.let { used.add(it) }
            }

            var batch: String? = null
            val stillLeft = numerics.filter { it !in used }
            val batchWord = stillLeft.maxByOrNull { it.second.length }
            if (batchWord != null) {
                batch = if (batchWord.first.text.any { c -> c == '/' || c == '-' || c == '.' }) {
                    batchWord.first.text.trim()
                } else {
                    batchWord.second
                }
                used.add(batchWord)
            }

            if (code == null && qty == null) continue

            // Unclassified numbers (e.g. the strength "500" inside a name) belong to the name.
            val descTokens = mutableListOf<Pair<Int, String>>()
            var headerHits = 0
            for (word in texts) {
                val fixed = fixToken(word.text, reversed)
                if (isHeaderWord(fixed)) {
                    headerHits++
                    continue
                }
                descTokens.add(word.x to fixed)
            }
            for (entry in numerics) {
                if (entry in used) continue
                descTokens.add(entry.first.x to entry.second)
            }
            val description = descTokens.sortedByDescending { it.first }
                .joinToString(" ") { it.second }
                .replace(Regex("\\s+"), " ")
                .trim()

            // A line that is really the printed header is not a data row.
            if (qty == null && headerHits >= 2) continue
            if (description.isBlank() && qty == null) continue

            val codeText = code?.trim().orEmpty()
            val qtyLong = qty?.toLongOrNull()
            val warnings = mutableListOf<String>()
            if (codeText.isBlank()) warnings.add("الكود غير واضح")
            if (description.length < 3) warnings.add("الاسم غير مكتمل")
            if (qtyLong == null || qtyLong <= 0L) warnings.add("راجع الكمية")

            rows.add(
                SheetRow(
                    code = codeText,
                    description = description,
                    batch = batch.orEmpty(),
                    qtyText = qtyLong?.toString().orEmpty(),
                    needsReview = warnings.isNotEmpty(),
                    warning = warnings.takeIf { it.isNotEmpty() }?.joinToString(" • "),
                    codeDoubtful = codeText.isBlank() || codeText.length < 6,
                    batchDoubtful = batch.isNullOrBlank(),
                    qtyDoubtful = qtyLong == null || qtyLong <= 0L
                )
            )
        }

        return SheetParseResult(rows, grandTotal, reversed)
    }

    private fun isHeaderWord(token: String): Boolean {
        val clean = token.replace(" ", "").trim()
        if (clean.isEmpty()) return true
        return HEADER_WORDS.any { it == clean }
    }

    /** Tesseract returns Arabic in visual order; decide once per page using words we know are printed. */
    private fun detectReversedArabic(words: List<OcrWord>): Boolean {
        val tokens = words.map { it.text.replace(" ", "") }
        fun score(list: List<String>): Int = tokens.count { token -> list.any { it == token } }

        val headerScore = score(HEADER_WORDS)
        val headerReversedScore = score(HEADER_WORDS.map { it.reversed() })
        if (headerReversedScore != headerScore) return headerReversedScore > headerScore

        val commonScore = score(COMMON_WORDS)
        val commonReversedScore = score(COMMON_WORDS.map { it.reversed() })
        if (commonReversedScore != commonScore) return commonReversedScore > commonScore

        // Unknown page: Tesseract's Arabic model emits visual order, so assume that.
        return true
    }

    private fun fixToken(token: String, reversed: Boolean): String {
        if (!reversed) return token
        return if (token.any { it.code in 0x0600..0x06FF }) token.reversed() else token
    }

    private fun median(values: List<Int>): Int {
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    private fun digitsOf(text: String): String {
        val mapped = StringBuilder()
        for (ch in text) {
            when {
                ch.isDigit() -> mapped.append(ch)
                DIGIT_MAP.containsKey(ch) -> mapped.append(DIGIT_MAP[ch])
                else -> Unit
            }
        }
        return mapped.toString()
    }
}
