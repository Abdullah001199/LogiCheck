package com.abdullahaziz.logicheck.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abdullahaziz.logicheck.data.InventoryItem
import com.abdullahaziz.logicheck.data.ReviewSheet
import com.abdullahaziz.logicheck.export.PermitFormatter
import com.abdullahaziz.logicheck.ui.theme.LocalLogiCheckColors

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
    onAddManual: () -> Unit
) {
    val extras = LocalLogiCheckColors.current

    val totalCount = items.size
    val completedCount = remember(items) { items.count { it.isCompleted } }
    val pendingCount = totalCount - completedCount
    val totalQty = remember(items) { items.sumOf { it.effectiveQty } }
    val completedQty = remember(items) { items.filter { it.isCompleted }.sumOf { it.effectiveQty } }
    val progressTarget = if (totalCount == 0) 0f else completedCount.toFloat() / totalCount.toFloat()
    var showPageSeparators by remember { mutableStateOf(true) }
    val animatedProgress by animateFloatAsState(targetValue = progressTarget, label = "review_progress")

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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Inventory2,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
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
            Button(
                onClick = onPickImages,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("رفع صور الجداول", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onCaptureCamera,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("التقاط بالكاميرا")
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onAddManual) {
                Text("إضافة صنف يدوياً")
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
    ) {
        Spacer(Modifier.height(6.dp))

        // Compact sheet switcher + progress summary
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extras.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenSheetPicker)
                            .padding(vertical = 2.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeSheet?.title ?: "القائمة الحالية",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            Icons.Rounded.ArrowDropDown,
                            contentDescription = "تبديل القائمة",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (completedCount == totalCount) extras.successContainer else MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "$completedCount / $totalCount مكتمل (${(progressTarget * 100).toInt()}%)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (completedCount == totalCount) extras.success else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = if (completedCount == totalCount) extras.success else MaterialTheme.colorScheme.primary,
                    trackColor = extras.elevated,
                    strokeCap = StrokeCap.Round
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "إجمالي الكمية: ${PermitFormatter.formatNumber(totalQty)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "تمت مراجعة: ${PermitFormatter.formatNumber(completedQty)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.success
                    )
                }
                if (activeSheet?.expectedTotal != null) {
                    val diff = totalQty - activeSheet.expectedTotal
                    if (diff != 0L) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "فرق عن إجمالي الورقة (${PermitFormatter.formatNumber(activeSheet.expectedTotal)}): ${if (diff > 0) "+" else ""}${PermitFormatter.formatNumber(diff)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = extras.warning,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Search input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("بحث بالكود أو الاسم أو التشغيلة...") },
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

        // Filter chips (All / Pending / Completed)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReviewFilterChip(
                label = "الكل ($totalCount)",
                selected = filter == ReviewFilter.ALL,
                onClick = { onFilterChange(ReviewFilter.ALL) }
            )
            ReviewFilterChip(
                label = "المتبقي ($pendingCount)",
                selected = filter == ReviewFilter.PENDING,
                onClick = { onFilterChange(ReviewFilter.PENDING) }
            )
            ReviewFilterChip(
                label = "المكتمل ($completedCount)",
                selected = filter == ReviewFilter.COMPLETED,
                onClick = { onFilterChange(ReviewFilter.COMPLETED) }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { showPageSeparators = !showPageSeparators },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
            ) {
                Text(
                    text = if (showPageSeparators) "إخفاء فواصل الصفحات" else "إظهار فواصل الصفحات",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = "C = الكود   D = الصنف   B = التشغيلة   Q = الكمية",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }

        Spacer(Modifier.height(2.dp))

        // Unmerged original-order list
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (filteredItems.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "لا توجد أصناف مطابقة",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            } else {
                val multiPage = filteredItems.any { it.page > 0 }
                var lastPage = Int.MIN_VALUE
                var firstRowOnPage = 0
                filteredItems.forEachIndexed { position, item ->
                    if (multiPage && item.page != lastPage) {
                        lastPage = item.page
                        firstRowOnPage = position + 1
                        val pageNumber = item.page + 1
                        val pageCount = filteredItems.count { it.page == item.page }
                        if (showPageSeparators) {
                            item(key = "page_${item.page}") {
                                PageSeparatorRow(
                                    pageNumber = pageNumber,
                                    firstRow = firstRowOnPage,
                                    lastRow = firstRowOnPage + pageCount - 1
                                )
                            }
                        }
                    }
                    item(key = item.id) {
                        InventoryRowCard(
                            item = item,
                            onToggle = { onToggleItem(item) },
                            onEdit = { onEditItem(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PageSeparatorRow(pageNumber: Int, firstRow: Int, lastRow: Int) {
    val extras = LocalLogiCheckColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = extras.border)
        Text(
            text = if (firstRow == lastRow) "الصفحة $pageNumber — الصف $firstRow" else "الصفحة $pageNumber — الصفوف من $firstRow إلى $lastRow",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
        HorizontalDivider(modifier = Modifier.weight(1f), color = extras.border)
    }
}

@Composable
private fun ReviewFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val extras = LocalLogiCheckColors.current
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        },
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else extras.border),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            containerColor = MaterialTheme.colorScheme.surface
        )
    )
}

@Composable
private fun InventoryRowCard(
    item: InventoryItem,
    onToggle: () -> Unit,
    onEdit: () -> Unit
) {
    val extras = LocalLogiCheckColors.current
    val bgColor by animateColorAsState(
        targetValue = when {
            item.isCompleted -> extras.successContainer
            item.needsReview -> extras.warningContainer
            else -> MaterialTheme.colorScheme.surface
        },
        label = "row_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            item.isCompleted -> extras.success.copy(alpha = 0.55f)
            item.needsReview -> extras.warning.copy(alpha = 0.7f)
            else -> extras.border
        },
        label = "row_border"
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (item.isCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (item.isCompleted) "مكتمل" else "غير مكتمل",
                tint = if (item.isCompleted) extras.success else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(extras.elevated)
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        LtrText(
                            text = "#${item.orderIndex}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Spacer(Modifier.width(6.dp))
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
                    if (item.needsReview && !item.isCompleted) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = "يحتاج مراجعة",
                            tint = extras.warning,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = item.description.ifBlank { "بدون اسم" },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDecoration = if (item.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    color = if (item.isCompleted) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (item.batch.isNotBlank()) {
                        LtrText(
                            text = "B: ${item.batch.ifBlank { "?" }}",
                            color = if (item.batchDoubtful) extras.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (item.hasVariance) {
                        Text(
                            text = "المطلوب ${PermitFormatter.formatNumber(item.requiredQty)} ← الفعلي ${PermitFormatter.formatNumber(item.effectiveQty)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = extras.warning,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            Column(horizontalAlignment = Alignment.End) {
                LtrText(
                    text = PermitFormatter.formatNumber(item.effectiveQty),
                    fontWeight = FontWeight.Bold,
                    color = when {
                        item.hasVariance -> extras.warning
                        item.qtyDoubtful -> extras.warning
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    style = MaterialTheme.typography.titleMedium
                )
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "تعديل",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}
