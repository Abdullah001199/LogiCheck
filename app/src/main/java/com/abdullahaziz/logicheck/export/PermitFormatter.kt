package com.abdullahaziz.logicheck.export

import com.abdullahaziz.logicheck.data.DispatchPermit
import com.abdullahaziz.logicheck.data.DispatchPermitItem
import com.abdullahaziz.logicheck.data.InventoryItem
import com.abdullahaziz.logicheck.data.MergedDispatchRow
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PermitFormatter {

    fun formatNumber(value: Long): String =
        NumberFormat.getIntegerInstance(Locale.US).format(value)

    fun formatDateTime(epochMillis: Long): String =
        SimpleDateFormat("yyyy/MM/dd - hh:mm a", Locale("ar", "EG")).format(Date(epochMillis))

    fun formatDateOnly(epochMillis: Long): String =
        SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(epochMillis))

    /**
     * Merges manually selected review rows by normalized item code for the Dispatch Permit ONLY.
     * The main review checklist remains untouched and unmerged.
     */
    fun mergeByCode(selectedItems: List<InventoryItem>): List<MergedDispatchRow> {
        val grouped = LinkedHashMap<String, MutableList<InventoryItem>>()
        for (item in selectedItems) {
            val key = item.code.trim().uppercase(Locale.ROOT).ifBlank { "NO_CODE_${item.id}" }
            grouped.getOrPut(key) { mutableListOf() }.add(item)
        }
        return grouped.values.map { group ->
            val first = group.first()
            val distinctBatches = group
                .map { it.batch.trim() }
                .filter { it.isNotBlank() && !it.equals("(blank)", ignoreCase = true) }
                .distinct()
            val desc = group.firstOrNull { it.description.isNotBlank() }?.description.orEmpty()
            MergedDispatchRow(
                code = first.code.trim(),
                description = desc,
                batches = distinctBatches,
                mergedCount = group.size,
                totalQty = group.sumOf { it.effectiveQty }
            )
        }
    }

    fun buildShareText(
        permitNumber: String,
        driverName: String,
        notes: String,
        createdAt: Long,
        rows: List<MergedDispatchRow>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("إذن خروج مخزن — LogiCheck")
        if (permitNumber.isNotBlank()) sb.appendLine("رقم الإذن: $permitNumber")
        sb.appendLine("التاريخ: ${formatDateOnly(createdAt)}")
        if (driverName.isNotBlank()) sb.appendLine("السائق / المستلم: $driverName")
        if (notes.isNotBlank()) sb.appendLine("ملاحظات: $notes")
        sb.appendLine("──────────────────")
        rows.forEachIndexed { idx, row ->
            sb.appendLine("${idx + 1}. [${row.code.ifBlank { "-" }}] ${row.description}")
            val mergeNote = if (row.mergedCount > 1) " (مجمع من ${row.mergedCount} صفوف)" else ""
            sb.appendLine("   الكمية: ${formatNumber(row.totalQty)}$mergeNote")
            if (row.batches.isNotEmpty()) {
                sb.appendLine("   التشغيلات: ${row.batches.joinToString(" ، ")}")
            }
        }
        sb.appendLine("──────────────────")
        sb.appendLine("إجمالي الأصناف (بعد الدمج): ${rows.size}")
        sb.appendLine("إجمالي الكمية: ${formatNumber(rows.sumOf { it.totalQty })}")
        return sb.toString().trim()
    }

    fun buildShareTextFromSaved(permit: DispatchPermit, items: List<DispatchPermitItem>): String {
        val rows = items.map {
            MergedDispatchRow(
                code = it.code,
                description = it.description,
                batches = it.batches.split(",").map { b -> b.trim() }.filter { b -> b.isNotBlank() },
                mergedCount = it.mergedCount,
                totalQty = it.totalQty
            )
        }
        return buildShareText(
            permitNumber = permit.permitNumber,
            driverName = permit.driverName,
            notes = permit.notes,
            createdAt = permit.createdAt,
            rows = rows
        )
    }
}
