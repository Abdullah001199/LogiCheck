package com.abdullahaziz.logicheck.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abdullahaziz.logicheck.data.InventoryItem
import com.abdullahaziz.logicheck.data.ReviewSheet
import com.abdullahaziz.logicheck.export.PermitFormatter
import com.abdullahaziz.logicheck.ui.theme.LocalLogiCheckColors

/**
 * The checklist screen, laid out like the HTML sheet he designed: a summary card with the counters,
 * a progress bar, the filters, and a table whose header and rows are read right to left with the
 * checkbox, row number, code, name, batch and quantity each in their own column.
 */
@Composable
fun ReviewScreen(
    activeSheet: ReviewSheet?,
    sheetsCount: Int,
    items: List<InventoryItem>,
    searchQuery: String,
    filter: ReviewFilter,
    onSearchChange: (String) -> Unit,
    onFilterChange: (ReviewFilter) -> Unit,
    onOpenSheetPicker: () -> Unit,
    onToggleItem: (InventoryItem) -> Unit,
    onEditItem: (InventoryItem) -> Unit,
    onPickImages: () -> Unit,
    onCaptureCamera: () -> Unit,
    onAddManual: () -> Unit,
    onExportHtml: () -> Unit = {},
    onClearMarks: () -> Unit = {}
) {
    val extras = LocalLogiCheckColors.current
    var showSeparators by remember { mutableStateOf(true) }

    val totalCount = items.size
    val completedCount = items.count { it.isCompleted }
    val pendingCount = totalCount - completedCount
    val totalQty = items.sumOf { it.effectiveQty }
    val completedQty = items.filter { it.isCompleted }.sumOf { it.effectiveQty }
    val percent = if (totalCount == 0) 0 else (completedCount * 100) / totalCount

    val filteredItems = remember(items, searchQuery, filter) {
        val q = searchQuery.trim()
        items.filter { item ->
            val matchesFilter = when (filter) {
                ReviewFilter.ALL -> true
                ReviewFilter.PENDING -> !item.isCompleted
                ReviewFilter.COMPLETED -> item.isCompleted
            }
            val matchesSearch = q.isEmpty() ||
                item.code.contains(q, ignoreCase = true) ||
                item.description.contains(q, ignoreCase = true) ||
                item.batch.contains(q, ignoreCase = true)
            matchesFilter && matchesSearch
        }
    }

    if (items.isEmpty()) {
        EmptyReview(onPickImages = onPickImages, onCaptureCamera = onCaptureCamera, onAddManual = onAddManual)
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp)
    ) {
        Spacer(Modifier.height(8.dp))

        // Summary card: title, the two actions, the counters and the progress bar.
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extras.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "قائمة مراجعة الأصناف ($totalCount صنفاً)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "اضغط على أي صف أو مربع اختيار لتحديد الصنف الذي تمت مراجعته. جميع الصفوف معروضة بشكل منفصل كما في الصور تماماً.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onExportHtml,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = extras.success,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("تحميل كملف HTML", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onClearMarks,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, extras.warning),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            "مسح جميع العلامات",
                            style = MaterialTheme.typography.labelMedium,
                            color = extras.warning
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    CounterCard("إجمالي الأصناف", PermitFormatter.formatNumber(totalCount.toLong()), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                    CounterCard("تمت مراجعته", PermitFormatter.formatNumber(completedCount.toLong()), extras.success, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    CounterCard("متبقي للمراجعة", PermitFormatter.formatNumber(pendingCount.toLong()), extras.warning, Modifier.weight(1f))
                    CounterCard("الكميات المراجعة (Q)", PermitFormatter.formatNumber(completedQty), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                CounterCard(
                    "إجمالي الكميات (Q)",
                    PermitFormatter.formatNumber(totalQty),
                    MaterialTheme.colorScheme.onSurface,
                    Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "نسبة إنجاز المراجعة",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$percent% ($completedCount / $totalCount)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = extras.success
                    )
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { if (totalCount == 0) 0f else completedCount.toFloat() / totalCount.toFloat() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(6.dp)),
                    color = extras.success,
                    trackColor = extras.elevated,
                    strokeCap = StrokeCap.Round
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Filters and the separators toggle, as in the sheet.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterPill("الكل ($totalCount)", filter == ReviewFilter.ALL) { onFilterChange(ReviewFilter.ALL) }
            FilterPill("لم يتم مراجعته ($pendingCount)", filter == ReviewFilter.PENDING) { onFilterChange(ReviewFilter.PENDING) }
            FilterPill("تمت مراجعته ($completedCount)", filter == ReviewFilter.COMPLETED) { onFilterChange(ReviewFilter.COMPLETED) }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(
                onClick = { showSeparators = !showSeparators },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (showSeparators) "إخفاء فواصل الصفحات" else "إظهار فواصل الصفحات",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("بحث فوري بالكود (C) أو الاسم (D) أو التشغيلة (B)...", style = MaterialTheme.typography.labelSmall) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "مسح")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedBorderColor = extras.border
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        // The table itself: a fixed header and a scrolling body, both read right to left.
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extras.border),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            val horizontal = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(horizontal)
            ) {
                TableHeader()
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    if (filteredItems.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .width(TableWidth)
                                    .padding(vertical = 28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "لا توجد أصناف مطابقة",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    } else {
                        val multiPage = filteredItems.any { it.page > 0 }
                        var lastPage = Int.MIN_VALUE
                        filteredItems.forEachIndexed { position, item ->
                            if (multiPage && item.page != lastPage) {
                                lastPage = item.page
                                val firstRow = position + 1
                                val count = filteredItems.count { it.page == item.page }
                                if (showSeparators) {
                                    item(key = "page_${item.page}_${item.id}") {
                                        PageSeparatorRow(
                                            pageNumber = item.page + 1,
                                            firstRow = firstRow,
                                            lastRow = firstRow + count - 1,
                                            count = count
                                        )
                                    }
                                }
                            }
                            item(key = item.id) {
                                TableRow(item = item, onToggle = { onToggleItem(item) }, onEdit = { onEditItem(item) })
                            }
                        }
                    }
                }
            }
        }
    }
}

private val CheckboxWidth = 46.dp
private val IndexWidth = 44.dp
private val CodeWidth = 112.dp
private val NameWidth = 210.dp
private val BatchWidth = 96.dp
private val QtyWidth = 92.dp
private val TableWidth = CheckboxWidth + IndexWidth + CodeWidth + NameWidth + BatchWidth + QtyWidth

@Composable
private fun CounterCard(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    val extras = LocalLogiCheckColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = extras.elevated,
        border = BorderStroke(1.dp, extras.border),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            LtrText(
                text = value,
                color = valueColor,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val extras = LocalLogiCheckColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.onSurface else extras.elevated,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.onSurface else extras.border),
        modifier = Modifier.clip(RoundedCornerShape(10.dp))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier
                .combinedClickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun TableHeader() {
    Row(
        modifier = Modifier
            .width(TableWidth)
            .background(MaterialTheme.colorScheme.onSurface)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("تم", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.surface, textAlign = TextAlign.Center, modifier = Modifier.width(CheckboxWidth))
        Text("#", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.surface, textAlign = TextAlign.Center, modifier = Modifier.width(IndexWidth))
        Text("C (الكود)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.surface, textAlign = TextAlign.Center, modifier = Modifier.width(CodeWidth))
        Text("D (اسم الصنف / الوصف)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.surface, modifier = Modifier.width(NameWidth).padding(start = 6.dp))
        Text("B (التشغيلة)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.surface, textAlign = TextAlign.Center, modifier = Modifier.width(BatchWidth))
        Text("Q (الكمية)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.surface, textAlign = TextAlign.Center, modifier = Modifier.width(QtyWidth))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TableRow(item: InventoryItem, onToggle: () -> Unit, onEdit: () -> Unit) {
    val extras = LocalLogiCheckColors.current
    val background = when {
        item.isCompleted -> extras.successContainer
        item.needsReview -> extras.warningContainer
        else -> MaterialTheme.colorScheme.surface
    }
    Row(
        modifier = Modifier
            .width(TableWidth)
            .background(background)
            .combinedClickable(onClick = onToggle, onLongClick = onEdit)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.width(CheckboxWidth), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (item.isCompleted) extras.success else MaterialTheme.colorScheme.surface)
                    .then(
                        if (item.isCompleted) Modifier
                        else Modifier.background(MaterialTheme.colorScheme.surface)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (item.isCompleted) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "تمت مراجعته",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(4.dp))
                            .background(extras.elevated)
                    )
                }
            }
        }
        Box(modifier = Modifier.width(IndexWidth), contentAlignment = Alignment.Center) {
            LtrText(
                text = "${item.orderIndex}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
        }
        Box(modifier = Modifier.width(CodeWidth), contentAlignment = Alignment.Center) {
            LtrText(
                text = item.code.ifBlank { "-" },
                color = when {
                    item.isCompleted -> extras.success
                    item.codeDoubtful -> extras.warning
                    else -> MaterialTheme.colorScheme.primary
                },
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelMedium
            )
        }
        Text(
            text = item.description.ifBlank { "بدون اسم" },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .width(NameWidth)
                .padding(start = 6.dp, end = 4.dp)
        )
        Box(modifier = Modifier.width(BatchWidth), contentAlignment = Alignment.Center) {
            LtrText(
                text = item.batch.ifBlank { "?" },
                color = if (item.batchDoubtful) extras.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
        }
        Box(modifier = Modifier.width(QtyWidth), contentAlignment = Alignment.Center) {
            LtrText(
                text = PermitFormatter.formatNumber(item.effectiveQty),
                color = if (item.hasVariance || item.qtyDoubtful) extras.warning else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
private fun PageSeparatorRow(pageNumber: Int, firstRow: Int, lastRow: Int, count: Int) {
    val extras = LocalLogiCheckColors.current
    Row(
        modifier = Modifier
            .width(TableWidth)
            .background(extras.elevated)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "الصفحة $pageNumber — الصفوف من $firstRow إلى $lastRow ($count صنفاً)",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
    }
}

@Composable
private fun EmptyReview(onPickImages: () -> Unit, onCaptureCamera: () -> Unit, onAddManual: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "لا توجد أصناف للمراجعة",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "ارفع صور الجداول أو صوّرها مباشرة لبدء المراجعة",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(22.dp))
        Button(onClick = onPickImages, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("رفع صور الجداول", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onCaptureCamera, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Icon(Icons.Rounded.CameraAlt, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("التقاط بالكاميرا")
        }
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = onAddManual) { Text("إضافة صنف يدوياً") }
    }
}
