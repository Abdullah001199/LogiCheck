package com.abdullahaziz.logicheck.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ThemeMode(val key: String) {
    DARK("dark"),
    LIGHT("light"),
    SYSTEM("system");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: DARK
    }
}

@Entity(tableName = "review_sheets")
data class ReviewSheet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val expectedTotal: Long? = null
)

@Entity(
    tableName = "inventory_items",
    foreignKeys = [
        ForeignKey(
            entity = ReviewSheet::class,
            parentColumns = ["id"],
            childColumns = ["sheetId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sheetId")]
)
data class InventoryItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sheetId: Long,
    val orderIndex: Int,
    val code: String,
    val description: String,
    val batch: String,
    val requiredQty: Long,
    val actualQty: Long? = null,
    val isCompleted: Boolean = false,
    val needsReview: Boolean = false,
    val page: Int = 0,
    val codeDoubtful: Boolean = false,
    val batchDoubtful: Boolean = false,
    val qtyDoubtful: Boolean = false
) {
    val effectiveQty: Long
        get() = actualQty ?: requiredQty

    val hasVariance: Boolean
        get() = actualQty != null && actualQty != requiredQty
}

@Entity(tableName = "dispatch_permits")
data class DispatchPermit(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val permitNumber: String,
    val driverName: String,
    val notes: String,
    val createdAt: Long = System.currentTimeMillis(),
    val totalLines: Int,
    val totalQty: Long
)

@Entity(
    tableName = "dispatch_permit_items",
    foreignKeys = [
        ForeignKey(
            entity = DispatchPermit::class,
            parentColumns = ["id"],
            childColumns = ["permitId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("permitId")]
)
data class DispatchPermitItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val permitId: Long,
    val code: String,
    val description: String,
    val batches: String,
    val mergedCount: Int,
    val totalQty: Long
)

/** Transient draft row displayed in the Scan Verification screen before saving to Room. */
data class ParsedItemDraft(
    val tempId: Long,
    val code: String,
    val description: String,
    val batch: String,
    val qtyText: String,
    val needsReview: Boolean,
    val warningReason: String? = null,
    val page: Int = 0,
    val codeDoubtful: Boolean = false,
    val batchDoubtful: Boolean = false,
    val qtyDoubtful: Boolean = false
) {
    val qtyValue: Long
        get() = qtyText.replace(",", "").replace(" ", "").trim().toLongOrNull() ?: 0L
}

/** Transient merged row shown in the Dispatch Permit editor before saving. */
data class MergedDispatchRow(
    val code: String,
    val description: String,
    val batches: List<String>,
    val mergedCount: Int,
    val totalQty: Long
)
