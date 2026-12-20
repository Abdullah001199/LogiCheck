package com.abdullahaziz.logicheck.export

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.abdullahaziz.logicheck.data.InventoryItem
import java.io.File

/**
 * Writes the reviewed sheet as a standalone HTML file, laid out like the sheet he designed:
 * counters at the top, the progress bar, and one table with a checkbox, row number, code, name,
 * batch and quantity, with a separator row for each page.
 */
object HtmlExporter {

    fun exportChecklistHtml(
        context: Context,
        title: String,
        items: List<InventoryItem>
    ): Uri {
        val total = items.size
        val done = items.count { it.isCompleted }
        val pending = total - done
        val totalQty = items.sumOf { it.effectiveQty }
        val doneQty = items.filter { it.isCompleted }.sumOf { it.effectiveQty }
        val percent = if (total == 0) 0 else done * 100 / total

        val builder = StringBuilder()
        builder.append(
            """
<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>$title</title>
<style>
body{font-family:system-ui,-apple-system,'Segoe UI',sans-serif;background:#f4f6f8;margin:0;padding:14px;color:#111}
.card{background:#fff;border:1px solid #dde3e8;border-radius:16px;padding:14px;margin-bottom:12px}
h1{font-size:17px;margin:0 0 6px;text-align:center}
p.sub{font-size:11px;color:#5b6672;margin:0 0 12px;text-align:center}
.counters{display:grid;grid-template-columns:1fr 1fr;gap:8px}
.counter{background:#f4f6f8;border:1px solid #dde3e8;border-radius:12px;padding:10px}
.counter .label{font-size:10px;color:#5b6672}
.counter .value{font-size:18px;font-weight:700;margin-top:4px}
.green{color:#0f9d58}.amber{color:#b26a00}.blue{color:#1a73e8}
.bar{height:8px;background:#e6ebf0;border-radius:6px;margin-top:8px;overflow:hidden}
.bar>i{display:block;height:100%;background:#0f9d58;width:${percent}%}
table{width:100%;border-collapse:collapse;font-size:11px;background:#fff}
th{background:#111;color:#fff;padding:9px 4px;font-weight:700;font-size:10px;white-space:normal;word-break:break-word}
td{padding:8px 4px;border-bottom:1px solid #e6ebf0;vertical-align:middle;word-break:break-word}
tr.done td{background:#e9f7ef}
tr.page td{background:#eef2f6;color:#1a73e8;font-weight:700}
.num{font-variant-numeric:tabular-nums}
</style>
</head>
<body>
<div class="card">
<h1>$title</h1>
<p class="sub">اضغط على أي صف أو مربع اختيار لتحديد الصنف الذي تمت مراجعته. جميع الصفوف معروضة بشكل منفصل كما في الصور تماماً.</p>
<div class="counters">
<div class="counter"><div class="label">إجمالي الأصناف</div><div class="value">$total</div></div>
<div class="counter"><div class="label">تمت مراجعته</div><div class="value green">$done</div></div>
<div class="counter"><div class="label">متبقي للمراجعة</div><div class="value amber">$pending</div></div>
<div class="counter"><div class="label">الكميات المراجعة (Q)</div><div class="value blue">${PermitFormatter.formatNumber(doneQty)}</div></div>
<div class="counter" style="grid-column:1 / -1"><div class="label">إجمالي الكميات (Q)</div><div class="value">${PermitFormatter.formatNumber(totalQty)}</div></div>
</div>
<div style="display:flex;justify-content:space-between;font-size:10px;color:#5b6672;margin-top:10px">
<span>نسبة إنجاز المراجعة</span><span class="green" style="font-weight:700">$percent% ($done / $total)</span>
</div>
<div class="bar"><i></i></div>
</div>
<table>
<thead><tr><th>تم</th><th>#</th><th>C (الكود)</th><th>D (اسم الصنف / الوصف)</th><th>B (التشغيلة)</th><th>Q (الكمية)</th></tr></thead>
<tbody>
"""
        )

        var lastPage = Int.MIN_VALUE
        items.forEachIndexed { index, item ->
            if (item.page != lastPage) {
                lastPage = item.page
                val first = index + 1
                val count = items.count { it.page == item.page }
                builder.append(
                    "<tr class=\"page\"><td colspan=\"6\">الصفحة ${item.page + 1} — الصفوف من $first إلى ${first + count - 1} ($count صنفاً)</td></tr>\n"
                )
            }
            builder.append("<tr class=\"")
                .append(if (item.isCompleted) "done" else "")
                .append("\"><td style=\"text-align:center\">")
                .append(if (item.isCompleted) "✓" else "☐")
                .append("</td><td style=\"text-align:center\">").append(item.orderIndex)
                .append("</td><td style=\"text-align:center\" class=\"num\">").append(escape(item.code))
                .append("</td><td>").append(escape(item.description))
                .append("</td><td style=\"text-align:center\" class=\"num\">").append(escape(item.batch))
                .append("</td><td style=\"text-align:center\" class=\"num\">")
                .append(PermitFormatter.formatNumber(item.effectiveQty))
                .append("</td></tr>\n")
        }
        builder.append("</tbody></table></body></html>")

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "logicheck-checklist.html")
        file.writeText(builder.toString(), Charsets.UTF_8)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
