package com.abdullahaziz.logicheck.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fixtures are real Tesseract output (Arabic + English) captured from a photo-like image
 * of a printed stock sheet, so these tests exercise the same text and word positions the
 * app will see on the phone.
 */
class SheetParserTest {

    private fun fixtureWords(): List<OcrWord> {
        val stream = javaClass.classLoader!!.getResourceAsStream("sheet_ocr_fixture.tsv")
            ?: error("fixture missing")
        return stream.bufferedReader().readLines()
            .filter { it.isNotBlank() }
            .map { line ->
                val f = line.split("\t")
                OcrWord(
                    line = f[0].toInt(),
                    x = f[1].toInt(),
                    y = f[2].toInt(),
                    w = f[3].toInt(),
                    h = f[4].toInt(),
                    conf = f[5].toInt(),
                    text = f[6]
                )
            }
    }

    @Test
    fun parsesEveryRowOfTheArabicSheet() {
        val result = SheetParser.parse(fixtureWords())

        assertEquals("all data rows are recovered", 6, result.rows.size)
        assertEquals(
            listOf("22000505", "22000505", "21000022", "22000826", "21000022", "22000505"),
            result.rows.map { it.code }
        )
        assertEquals(
            listOf("1874026", "1875026", "1874026", "1901026", "1902026", "1903026"),
            result.rows.map { it.batch }
        )
        assertEquals(
            listOf(20000L, 15000L, 8000L, 12000L, 9500L, 3000L),
            result.rows.map { it.qtyValue }
        )
        assertTrue("arabic is reported as reversed by tesseract 4-style output", result.arabicReversed)
        // The name only reads correctly once the visual-order text is flipped back.
        assertTrue(
            "description is readable arabic: ${result.rows.last().description}",
            result.rows.last().description.contains("باراسيتامول")
        )
        assertFalse(
            "description must not stay reversed",
            result.rows.last().description.contains("لوماتيساراب")
        )
        assertTrue(result.rows.all { it.description.length > 3 })
    }

    @Test
    fun skipsHeaderLineAndPicksUpGrandTotal() {
        val words = listOf(
            OcrWord(0, 1400, 100, 120, 40, 90, "الكود"),
            OcrWord(0, 1000, 100, 120, 40, 90, "الصنف"),
            OcrWord(0, 400, 100, 120, 40, 90, "الكمية"),
            OcrWord(1, 1400, 200, 200, 40, 95, "22000505"),
            OcrWord(1, 900, 200, 300, 40, 80, "باراسيتامول"),
            OcrWord(1, 400, 200, 100, 40, 95, "20000"),
            OcrWord(2, 1400, 300, 200, 40, 95, "الاجمالي"),
            OcrWord(2, 400, 300, 120, 40, 95, "745650")
        )

        val result = SheetParser.parse(words)

        assertEquals(1, result.rows.size)
        assertEquals("22000505", result.rows.first().code)
        assertEquals(20000L, result.rows.first().qtyValue)
        assertEquals(745650L, result.grandTotal)
        assertFalse("logical-order arabic must not be flipped", result.arabicReversed)
        assertEquals("باراسيتامول", result.rows.first().description)
    }

    @Test
    fun handlesLeftToRightSheetsToo() {
        val words = listOf(
            OcrWord(0, 100, 100, 200, 40, 95, "22000505"),
            OcrWord(0, 500, 100, 300, 40, 80, "PARACETAMOL 500"),
            OcrWord(0, 1100, 100, 200, 40, 95, "1874/26"),
            OcrWord(0, 1600, 100, 120, 40, 95, "20000")
        )

        val result = SheetParser.parse(words)

        assertEquals(1, result.rows.size)
        val row = result.rows.first()
        assertEquals("22000505", row.code)
        assertEquals(20000L, row.qtyValue)
        assertEquals("1874/26", row.batch)
        assertTrue(row.description.contains("PARACETAMOL"))
        assertFalse(row.needsReview)
    }
}
