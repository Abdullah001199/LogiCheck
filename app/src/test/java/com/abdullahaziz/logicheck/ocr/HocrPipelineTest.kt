package com.abdullahaziz.logicheck.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end test of the OCR half that runs on the device: real hOCR produced by
 * Tesseract for a photo-like image of an Arabic stock sheet, through [HocrParser]
 * (which is what turns Tesseract's output into words) and [SheetParser].
 */
class HocrPipelineTest {

    private fun pageHtml(): String {
        val stream = javaClass.classLoader!!.getResourceAsStream("sheet_page.hocr")
            ?: error("hocr fixture missing")
        return stream.bufferedReader().readText()
    }

    @Test
    fun readsWordsWithTheirPositions() {
        val words = HocrParser.parse(pageHtml())

        assertTrue("expected a page full of words, got ${words.size}", words.size >= 40)
        assertTrue("words must carry coordinates", words.all { it.w > 0 && it.h > 0 })
        assertTrue("words must be grouped into lines", words.map { it.line }.distinct().size >= 5)
        assertTrue("confidence must be parsed", words.any { it.conf > 50 })
    }

    @Test
    fun turnsThePageIntoSixInventoryRows() {
        val rows = SheetParser.parse(HocrParser.parse(pageHtml())).rows

        assertEquals(6, rows.size)
        assertEquals(
            listOf("22000505", "22000505", "21000022", "22000826", "21000022", "22000505"),
            rows.map { it.code }
        )
        assertEquals(listOf(20000L, 15000L, 8000L, 12000L, 9500L, 3000L), rows.map { it.qtyValue })
        assertEquals(
            listOf("1874026", "1875026", "1874026", "1901026", "1902026", "1903026"),
            rows.map { it.batch }
        )
        assertTrue(rows.none { it.needsReview })
    }
}
