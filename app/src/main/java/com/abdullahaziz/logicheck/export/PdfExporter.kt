package com.abdullahaziz.logicheck.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.abdullahaziz.logicheck.data.MergedDispatchRow
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/**
 * Native offline multi-page PDF generator for Dispatch Permits.
 * Uses StaticLayout with RTL text direction so Arabic glyphs shape correctly.
 */
object PdfExporter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 32f

    fun exportPermitPdf(
        context: Context,
        permitNumber: String,
        driverName: String,
        notes: String,
        createdAt: Long,
        rows: List<MergedDispatchRow>
    ): Uri {
        val document = PdfDocument()
        val contentWidth = PAGE_WIDTH - (MARGIN * 2)

        val colIdxW = 30f
        val colCodeW = 86f
        val colQtyW = 72f
        val colBatchW = 95f
        val colDescW = contentWidth - colIdxW - colCodeW - colQtyW - colBatchW

        val xIdx = PAGE_WIDTH - MARGIN - colIdxW
        val xCode = xIdx - colCodeW
        val xDesc = xCode - colDescW
        val xBatch = xDesc - colBatchW
        val xQty = MARGIN

        val headerBgPaint = Paint().apply { color = Color.parseColor("#192A3D") }
        val tableHeaderPaint = Paint().apply { color = Color.parseColor("#243B53") }
        val zebraPaint = Paint().apply { color = Color.parseColor("#F1F5F9") }
        val borderPaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            isFakeBoldText = true
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 10f
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 10f
        }
        val thPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 9.5f
            isFakeBoldText = true
        }
        val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 9f
        }
        val boldCellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 9.5f
            isFakeBoldText = true
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 9f
        }

        var pageNumber = 1
        var page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = page.canvas

        fun drawPageHeader(): Float {
            canvas.drawRect(MARGIN, MARGIN, PAGE_WIDTH - MARGIN, MARGIN + 58f, headerBgPaint)
            drawTextBox(canvas, "إذن خروج مخزن — LogiCheck", MARGIN + 14f, MARGIN + 10f, contentWidth - 28f, titlePaint, true)
            val dateStr = "التاريخ: ${PermitFormatter.formatDateOnly(createdAt)}" +
                if (permitNumber.isNotBlank()) "   |   رقم الإذن: $permitNumber" else ""
            drawTextBox(canvas, dateStr, MARGIN + 14f, MARGIN + 36f, contentWidth - 28f, subtitlePaint, true)

            var y = MARGIN + 68f
            if (driverName.isNotBlank() || notes.isNotBlank()) {
                val infoLines = buildString {
                    if (driverName.isNotBlank()) append("السائق / المستلم: $driverName")
                    if (driverName.isNotBlank() && notes.isNotBlank()) append("   •   ")
                    if (notes.isNotBlank()) append("ملاحظات: $notes")
                }
                y += drawTextBox(canvas, infoLines, MARGIN + 4f, y, contentWidth - 8f, metaPaint, true) + 8f
            }
            return y
        }

        fun drawTableHeader(yTop: Float): Float {
            val h = 24f
            canvas.drawRect(MARGIN, yTop, PAGE_WIDTH - MARGIN, yTop + h, tableHeaderPaint)
            drawTextBox(canvas, "#", xIdx + 2f, yTop + 6f, colIdxW - 4f, thPaint, true, Layout.Alignment.ALIGN_CENTER)
            drawTextBox(canvas, "الكود", xCode + 4f, yTop + 6f, colCodeW - 8f, thPaint, true, Layout.Alignment.ALIGN_CENTER)
            drawTextBox(canvas, "اسم الصنف", xDesc + 4f, yTop + 6f, colDescW - 8f, thPaint, true, Layout.Alignment.ALIGN_CENTER)
            drawTextBox(canvas, "التشغيلات", xBatch + 4f, yTop + 6f, colBatchW - 8f, thPaint, true, Layout.Alignment.ALIGN_CENTER)
            drawTextBox(canvas, "الكمية", xQty + 4f, yTop + 6f, colQtyW - 8f, thPaint, true, Layout.Alignment.ALIGN_CENTER)
            return yTop + h
        }

        var cursorY = drawTableHeader(drawPageHeader())

        rows.forEachIndexed { index, row ->
            val descText = if (row.mergedCount > 1) {
                "${row.description}\n(مجمع من ${row.mergedCount} صفوف)"
            } else {
                row.description.ifBlank { "-" }
            }
            val batchText = if (row.batches.isEmpty()) "(blank)" else row.batches.joinToString(", ")
            val codeText = row.code.ifBlank { "-" }
            val qtyText = PermitFormatter.formatNumber(row.totalQty)

            val hDesc = measureTextHeight(descText, colDescW - 8f, cellPaint, false)
            val hBatch = measureTextHeight(batchText, colBatchW - 8f, cellPaint, false)
            val rowH = max(24f, max(hDesc, hBatch) + 10f)

            if (cursorY + rowH > PAGE_HEIGHT - 90f) {
                document.finishPage(page)
                pageNumber++
                page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
                canvas = page.canvas
                cursorY = drawTableHeader(MARGIN + 10f)
            }

            if (index % 2 == 1) {
                canvas.drawRect(MARGIN, cursorY, PAGE_WIDTH - MARGIN, cursorY + rowH, zebraPaint)
            }
            canvas.drawRect(MARGIN, cursorY, PAGE_WIDTH - MARGIN, cursorY + rowH, borderPaint)
            canvas.drawLine(xIdx, cursorY, xIdx, cursorY + rowH, borderPaint)
            canvas.drawLine(xCode, cursorY, xCode, cursorY + rowH, borderPaint)
            canvas.drawLine(xDesc, cursorY, xDesc, cursorY + rowH, borderPaint)
            canvas.drawLine(xBatch, cursorY, xBatch, cursorY + rowH, borderPaint)

            drawTextBox(canvas, "${index + 1}", xIdx + 2f, cursorY + 6f, colIdxW - 4f, cellPaint, false, Layout.Alignment.ALIGN_CENTER)
            drawTextBox(canvas, codeText, xCode + 4f, cursorY + 6f, colCodeW - 8f, boldCellPaint, false, Layout.Alignment.ALIGN_CENTER)
            drawTextBox(canvas, descText, xDesc + 4f, cursorY + 5f, colDescW - 8f, cellPaint, false, Layout.Alignment.ALIGN_NORMAL)
            drawTextBox(canvas, batchText, xBatch + 4f, cursorY + 5f, colBatchW - 8f, cellPaint, false, Layout.Alignment.ALIGN_CENTER)
            drawTextBox(canvas, qtyText, xQty + 4f, cursorY + 6f, colQtyW - 8f, boldCellPaint, false, Layout.Alignment.ALIGN_CENTER)

            cursorY += rowH
        }

        if (cursorY + 92f > PAGE_HEIGHT - MARGIN) {
            document.finishPage(page)
            pageNumber++
            page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            canvas = page.canvas
            cursorY = MARGIN + 12f
        }

        cursorY += 8f
        canvas.drawRect(MARGIN, cursorY, PAGE_WIDTH - MARGIN, cursorY + 28f, headerBgPaint)
        val totalSummary = "إجمالي الأصناف (بعد الدمج): ${rows.size}     |     إجمالي الكمية: ${PermitFormatter.formatNumber(rows.sumOf { it.totalQty })}"
        drawTextBox(canvas, totalSummary, MARGIN + 10f, cursorY + 8f, contentWidth - 20f, thPaint, true, Layout.Alignment.ALIGN_CENTER)

        cursorY += 48f
        drawTextBox(canvas, "توقيع أمين المخزن: ___________________", PAGE_WIDTH - MARGIN - 220f, cursorY, 220f, metaPaint, true)
        drawTextBox(canvas, "توقيع المستلم / السائق: ___________________", MARGIN, cursorY, 230f, metaPaint, true)

        drawTextBox(
            canvas,
            "تم الإنشاء أوفلاين بواسطة LogiCheck — صفحة $pageNumber",
            MARGIN,
            PAGE_HEIGHT - MARGIN - 10f,
            contentWidth,
            footerPaint,
            true,
            Layout.Alignment.ALIGN_CENTER
        )

        document.finishPage(page)

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeNo = permitNumber.replace(Regex("""[^A-Za-z0-9_\-]"""), "").ifBlank { "${System.currentTimeMillis()}" }
        val outFile = File(exportDir, "LogiCheck_Permit_$safeNo.pdf")
        FileOutputStream(outFile).use { fos ->
            document.writeTo(fos)
        }
        document.close()

        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
    }

    private fun measureTextHeight(text: String, width: Float, paint: TextPaint, rtl: Boolean): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, max(10, width.toInt()))
            .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        return layout.height.toFloat()
    }

    private fun drawTextBox(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        width: Float,
        paint: TextPaint,
        rtl: Boolean,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    ): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, max(10, width.toInt()))
            .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setAlignment(alignment)
            .build()
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
        return layout.height.toFloat()
    }
}
