package com.abdullahaziz.logicheck.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.abdullahaziz.logicheck.data.InventoryItem
import com.abdullahaziz.logicheck.data.ParsedItemDraft
import com.abdullahaziz.logicheck.data.ReviewSheet
import com.abdullahaziz.logicheck.export.PermitFormatter
import com.abdullahaziz.logicheck.ui.theme.LocalLogiCheckColors

/** Renders codes, batch numbers (e.g. 1599/26), and numbers safely LTR inside RTL Arabic UI. */
@Composable
fun LtrText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontFamily: FontFamily? = FontFamily.Monospace,
    fontWeight: FontWeight? = null,
    maxLines: Int = 1,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            text = text,
            modifier = modifier,
            color = color,
            fontFamily = fontFamily,
            fontWeight = fontWeight,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            style = style
        )
    }
}

@Composable
fun AddSourceSheetDialog(
    onDismiss: () -> Unit,
    onPickImages: () -> Unit,
    onCaptureCamera: () -> Unit,
    onAddManual: () -> Unit
) {
    val extras = LocalLogiCheckColors.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extras.border)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "إضافة أصناف",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                    }
                }
                Spacer(Modifier.height(12.dp))
                SourceOptionRow(
                    icon = Icons.Rounded.PhotoLibrary,
                    title = "رفع صور من المعرض",
                    subtitle = "صورة أو عدة صور معاً",
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = { onDismiss(); onPickImages() }
                )
                Spacer(Modifier.height(8.dp))
                SourceOptionRow(
                    icon = Icons.Rounded.CameraAlt,
                    title = "التقاط صورة بالكاميرا",
                    subtitle = "تصوير مباشر للورقة",
                    tint = extras.success,
                    onClick = { onDismiss(); onCaptureCamera() }
                )
                Spacer(Modifier.height(8.dp))
                SourceOptionRow(
                    icon = Icons.Rounded.NoteAdd,
                    title = "إضافة صنف يدوياً",
                    subtitle = "إدخال كود واسم وكمية",
                    tint = extras.warning,
                    onClick = { onDismiss(); onAddManual() }
                )
            }
        }
    }
}

@Composable
private fun SourceOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit
) {
    val extras = LocalLogiCheckColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = extras.elevated,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun ItemEditDialog(
    title: String,
    initialCode: String,
    initialDesc: String,
    initialBatch: String,
    initialRequiredQty: String,
    initialActualQty: String? = null,
    showActualQty: Boolean,
    showDelete: Boolean,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onSave: (code: String, desc: String, batch: String, requiredQty: Long, actualQty: Long?) -> Unit
) {
    var code by remember { mutableStateOf(initialCode) }
    var desc by remember { mutableStateOf(initialDesc) }
    var batch by remember { mutableStateOf(initialBatch) }
    var reqQty by remember { mutableStateOf(initialRequiredQty) }
    var actQty by remember { mutableStateOf(initialActualQty.orEmpty()) }
    val extras = LocalLogiCheckColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (showDelete && onDelete != null) {
                    IconButton(onClick = { onDelete(); onDismiss() }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف", tint = extras.danger)
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("الكود") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("اسم الصنف") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = batch,
                    onValueChange = { batch = it },
                    label = { Text("التشغيلة (اختياري)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = reqQty,
                        onValueChange = { reqQty = it.filter { ch -> ch.isDigit() } },
                        label = { Text("الكمية المطلوبة") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    if (showActualQty) {
                        OutlinedTextField(
                            value = actQty,
                            onValueChange = { actQty = it.filter { ch -> ch.isDigit() } },
                            label = { Text("الفعلية (اختياري)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val req = reqQty.toLongOrNull() ?: 0L
                    val act = actQty.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()
                    onSave(code, desc, batch, req, act)
                    onDismiss()
                }
            ) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
fun DraftEditDialog(
    draft: ParsedItemDraft,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (code: String, desc: String, batch: String, qtyText: String) -> Unit
) {
    ItemEditDialog(
        title = "تعديل الصف المستخرج",
        initialCode = draft.code,
        initialDesc = draft.description,
        initialBatch = draft.batch,
        initialRequiredQty = draft.qtyText,
        showActualQty = false,
        showDelete = true,
        onDismiss = onDismiss,
        onDelete = onDelete,
        onSave = { c, d, b, r, _ -> onSave(c, d, b, if (r > 0) r.toString() else "") }
    )
}

@Composable
fun ItemSelectorDialog(
    items: List<InventoryItem>,
    initialSelectedIds: Set<Long>,
    onDismiss: () -> Unit,
    onConfirm: (Set<Long>) -> Unit
) {
    var selected by remember { mutableStateOf(initialSelectedIds) }
    var query by remember { mutableStateOf("") }
    val extras = LocalLogiCheckColors.current

    val filtered = remember(items, query) {
        val q = query.trim()
        if (q.isEmpty()) items else items.filter {
            it.code.contains(q, ignoreCase = true) ||
                it.description.contains(q, ignoreCase = true) ||
                it.batch.contains(q, ignoreCase = true)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .heightIn(max = 680.dp),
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
                        "تحديد أصناف إذن الخروج",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                    }
                }

                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("بحث بالكود أو الاسم...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))

                // Optional manual helper chips inside selector only
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = { selected = items.filter { it.isCompleted }.map { it.id }.toSet() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("المكتمل فقط", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { selected = items.map { it.id }.toSet() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("الكل", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { selected = emptySet() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("مسح", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = extras.border)

                LazyColumn(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(min = 120.dp, max = 380.dp)
                ) {
                    items(filtered, key = { it.id }) { item ->
                        val isChecked = item.id in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = if (isChecked) selected - item.id else selected + item.id
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isChecked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                contentDescription = null,
                                tint = if (isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LtrText(
                                        text = item.code.ifBlank { "-" },
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    if (item.isCompleted) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "مكتمل",
                                            color = extras.success,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                Text(
                                    text = item.description.ifBlank { "-" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (item.batch.isNotBlank()) {
                                    LtrText(
                                        text = item.batch,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            LtrText(
                                text = PermitFormatter.formatNumber(item.effectiveQty),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        HorizontalDivider(color = extras.border.copy(alpha = 0.5f))
                    }
                }

                Spacer(Modifier.height(12.dp))

                Button(
                    onClick = { onConfirm(selected) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("تأكيد الاختيار (${selected.size} صف)", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun SheetPickerDialog(
    sheets: List<ReviewSheet>,
    activeSheetId: Long,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit,
    onCreateNew: (String) -> Unit
) {
    var newTitle by remember { mutableStateOf("") }
    val extras = LocalLogiCheckColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("قوائم المراجعة", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (sheets.isEmpty()) {
                    Text(
                        "لا توجد قوائم بعد.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                        items(sheets, key = { it.id }) { sheet ->
                            val active = sheet.id == activeSheetId
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (active) MaterialTheme.colorScheme.primaryContainer else extras.elevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelect(sheet.id); onDismiss() }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        sheet.title,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        PermitFormatter.formatDateOnly(sheet.createdAt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = extras.border)
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    placeholder = { Text("اسم قائمة جديدة...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onCreateNew(newTitle); onDismiss() }) {
                Text("إنشاء قائمة")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        }
    )
}
