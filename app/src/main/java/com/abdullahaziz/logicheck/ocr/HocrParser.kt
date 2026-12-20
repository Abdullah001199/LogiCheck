package com.abdullahaziz.logicheck.ocr

/**
 * Minimal, dependency-free reader for the hOCR that Tesseract produces.
 *
 * Only two things are needed from it: the text of every word and where that word sits,
 * grouped by text line. Keeping this out of the Android layer means the whole
 * OCR -> table pipeline can be tested on the JVM with a captured hOCR fixture.
 */
object HocrParser {

    private val LINE_MARKER = Regex("class=['\"]ocr_line['\"]")
    private val WORD_REGEX = Regex(
        "class=['\"]ocrx_word['\"][^>]*?title=['\"]bbox (\\d+) (\\d+) (\\d+) (\\d+); x_wconf (\\d+)['\"][^>]*>(.*?)</span>",
        RegexOption.DOT_MATCHES_ALL
    )
    private val TAG_REGEX = Regex("<[^>]+>")

    fun parse(html: String): List<OcrWord> {
        if (html.isBlank()) return emptyList()
        val words = mutableListOf<OcrWord>()
        val starts = LINE_MARKER.findAll(html).map { it.range.first }.toList()
        if (starts.isEmpty()) {
            // No line markup: treat every word as its own line.
            WORD_REGEX.findAll(html).forEachIndexed { index, m ->
                addWord(words, m, index)
            }
            return words
        }
        starts.forEachIndexed { lineNo, start ->
            val end = if (lineNo + 1 < starts.size) starts[lineNo + 1] else html.length
            val segment = html.substring(start, end)
            WORD_REGEX.findAll(segment).forEach { m ->
                addWord(words, m, lineNo)
            }
        }
        return words
    }

    private fun addWord(out: MutableList<OcrWord>, match: MatchResult, line: Int) {
        val text = unescape(TAG_REGEX.replace(match.groupValues[6], "")).trim()
        if (text.isEmpty()) return
        out.add(
            OcrWord(
                line = line,
                x = match.groupValues[1].toIntOrNull() ?: return,
                y = match.groupValues[2].toIntOrNull() ?: return,
                w = (match.groupValues[3].toIntOrNull() ?: return) - (match.groupValues[1].toIntOrNull() ?: 0),
                h = (match.groupValues[4].toIntOrNull() ?: return) - (match.groupValues[2].toIntOrNull() ?: 0),
                conf = match.groupValues[5].toIntOrNull() ?: 0,
                text = text
            )
        )
    }

    private fun unescape(text: String): String = text
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")
}
