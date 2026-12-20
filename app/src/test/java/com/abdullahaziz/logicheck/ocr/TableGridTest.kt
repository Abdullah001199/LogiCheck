package com.abdullahaziz.logicheck.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TableGridTest {

    private fun syntheticTable(
        width: Int = 400,
        height: Int = 260,
        rows: List<Int> = listOf(20, 70, 120, 170, 220),
        cols: List<Int> = listOf(30, 150, 280, 390)
    ): Array<BooleanArray> {
        val dark = Array(height) { BooleanArray(width) }
        for (y in rows) for (x in 0 until width) dark[y][x] = true
        for (x in cols) for (y in rows.first()..rows.last()) dark[y][x] = true
        return dark
    }

    @Test
    fun findsThePrintedGridOfATable() {
        val dark = syntheticTable()
        val grid = TableGrid.detect(dark, 400, 260)

        assertEquals(5, grid.horizontalLines.size)
        assertEquals(4, grid.verticalLines.size)
        assertTrue(grid.hasRows)
        assertTrue(grid.hasColumns)
        assertEquals(4, grid.rowBands.size)
        assertEquals(3, grid.columnBands.size)

        // detected lines land within a few pixels of where they were drawn
        assertEquals(20.0, grid.horizontalLines.first().toDouble(), 3.0)
        assertEquals(220.0, grid.horizontalLines.last().toDouble(), 3.0)
        assertEquals(30.0, grid.verticalLines.first().toDouble(), 3.0)
    }

    @Test
    fun tiltedRulesAreStillFound() {
        // simulate a 2 degree tilt: each row of the rule is shifted a few pixels
        val width = 400
        val height = 260
        val dark = Array(height) { BooleanArray(width) }
        val rows = listOf(20, 70, 120, 170, 220)
        rows.forEach { base ->
            for (x in 0 until width) {
                val y = base + (x * 0.008).toInt()
                if (y in 0 until height) dark[y][x] = true
            }
        }
        listOf(30, 150, 280, 390).forEach { base ->
            for (y in 20..220) {
                val x = base + ((y - 20) * 0.008).toInt()
                if (x in 0 until width) dark[y][x] = true
            }
        }

        val grid = TableGrid.detect(dark, width, height)
        assertTrue("rows found: ${grid.horizontalLines}", grid.horizontalLines.size >= 4)
        assertTrue("columns found: ${grid.verticalLines}", grid.verticalLines.size >= 3)
    }

    @Test
    fun returnsNothingWhenThereIsNoTable() {
        val dark = Array(200) { BooleanArray(300) }
        val grid = TableGrid.detect(dark, 300, 200)
        assertTrue(grid.horizontalLines.isEmpty())
        assertTrue(grid.verticalLines.isEmpty())
    }
}
