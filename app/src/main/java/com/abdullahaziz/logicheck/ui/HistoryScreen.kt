package com.abdullahaziz.logicheck.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.abdullahaziz.logicheck.data.DispatchPermit
import com.abdullahaziz.logicheck.data.DispatchPermitItem
import com.abdullahaziz.logicheck.data.ReviewSheet
import com.abdullahaziz.logicheck.export.PermitFormatter
import com.abdullahaziz.logicheck.ui.theme.LocalLogiCheckColors

private enum class HistoryTab { PERMITS, SHEETS }

@Composable
fun HistoryScreen(
    permits: List<DispatchPermit>,
    sheets: List<ReviewSheet>,
    activeSheetId: Long,
    onLoadPermitItems: suspend (Long) -> List<DispatchPermitItem>,
    onSharePermit: (DispatchPermit, List<DispatchPermitItem>) -> Unit,
    onExportPermitPdf: (DispatchPermit, List<DispatchPermitItem>) -> Unit,
    onDeletePermit: (DispatchPermit) -> Unit,
    onSelectSheet: (Long) -> Unit,
    onRenameSheet: (ReviewSheet, String) -> Unit,
    onDeleteSheet: (ReviewSheet) -> Unit
) {
    val extras = LocalLogiCheckColors.current
    var subTab by remember { mutableStateOf(HistoryTab.PERMITS) }
    var viewingPermit by remember { mutableStateOf<DispatchPermit?>(null) }
    var viewingPermitItems by remember { mutableStateOf<List<DispatchPermitItem>>(emptyList()) }
    var renamingSheet by remember { mutableStateOf<ReviewSheet?>(null) }

    LaunchedEffect(viewingPermit) {
        val p = viewingPermit
        viewingPermitItems = if (p != null) onLoadPermitItems(p.id) else emptyList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = subTab == HistoryTab.PERMITS,
                onClick = { subTab = HistoryTab.PERMITS },
                label = { Text("أذون الخروج (${permits.size})", fontWeight = FontWeight.SemiBold) },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    1.dp,
                    if (subTab == HistoryTab.PERMITS) MaterialTheme.colorScheme.primary else extras.border
                ),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
            FilterChip(
                selected = subTab == HistoryTab.SHEETS,
                onClick = { subTab = HistoryTab.SHEETS },
                label = { Text("قوائم المراجعة (${sheets.size})", fontWeight = FontWeight.SemiBold) },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    1.dp,
                    if (subTab == HistoryTab.SHEETS) MaterialTheme.colorScheme.primary else extras.border
                ),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }

        Spacer(Modifier.height(8.dp))

        if (subTab == HistoryTab.PERMITS) {
            if (permits.isEmpty()) {
                EmptyHistoryBox(icon = Icons.Rounded.History, text = "لا توجد أذون خروج محفوظة بعد")
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(permits, key = { it.id }) { permit ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, extras.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { viewingPermit = permit }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "إذن: ${permit.permitNumber}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = buildString {
                                            append(PermitFormatter.formatDateTime(permit.createdAt))
                                            if (permit.driverName.isNotBlank()) append(" • ${permit.driverName}")
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "${permit.totalLines} صنف • إجمالي الكمية: ${PermitFormatter.formatNumber(permit.totalQty)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                IconButton(onClick = { onDeletePermit(permit) }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "حذف",
                                        tint = extras.danger
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (sheets.isEmpty()) {
                EmptyHistoryBox(icon = Icons.Rounded.FolderOpen, text = "لا توجد قوائم مراجعة محفوظة")
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(sheets, key = { it.id }) { sheet ->
                        val isActive = sheet.id == activeSheetId
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (isActive) MaterialTheme.colorScheme.primary else extras.border
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectSheet(sheet.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sheet.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = PermitFormatter.formatDateTime(sheet.createdAt) +
                                            if (isActive) " • نشطة حالياً" else "",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { renamingSheet = sheet }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "إعادة تسمية")
                                }
                                IconButton(onClick = { onDeleteSheet(sheet) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف", tint = extras.danger)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    viewingPermit?.let { permit ->
        Dialog(onDismissRequest = { viewingPermit = null }) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extras.border)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "إذن ${permit.permitNumber}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = { viewingPermit = null }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                        }
                    }
                    if (permit.driverName.isNotBlank()) {
                        Text("السائق / المستلم: ${permit.driverName}", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (permit.notes.isNotBlank()) {
                        Text("ملاحظات: ${permit.notes}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = extras.border)
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        items(viewingPermitItems, key = { it.id }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    LtrText(
                                        text = item.code.ifBlank { "-" },
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Text(item.description, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                                    if (item.batches.isNotBlank()) {
                                        LtrText(
                                            text = "Batches: ${item.batches}",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                                LtrText(
                                    text = PermitFormatter.formatNumber(item.totalQty),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                            HorizontalDivider(color = extras.border.copy(alpha = 0.5f))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onSharePermit(permit, viewingPermitItems) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("مشاركة")
                        }
                        Button(
                            onClick = { onExportPermitPdf(permit, viewingPermitItems) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("PDF")
                        }
                    }
                }
            }
        }
    }

    renamingSheet?.let { sheet ->
        var text by remember(sheet) { mutableStateOf(sheet.title) }
        AlertDialog(
            onDismissRequest = { renamingSheet = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("تعديل اسم القائمة", style = MaterialTheme.typography.titleMedium) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = { onRenameSheet(sheet, text); renamingSheet = null }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { renamingSheet = null }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun EmptyHistoryBox(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(46.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
