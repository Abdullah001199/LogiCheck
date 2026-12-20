package com.abdullahaziz.logicheck.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abdullahaziz.logicheck.data.ParsedItemDraft
import com.abdullahaziz.logicheck.export.PermitFormatter
import com.abdullahaziz.logicheck.ui.theme.LocalLogiCheckColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanPreviewScreen(
    session: ScanSessionState,
    hasActiveSheet: Boolean,
    onUpdateDraft: (Long, String, String, String, String) -> Unit,
    onRemoveDraft: (Long) -> Unit,
    onAddBlankDraft: () -> Unit,
    onCommit: (createNewSheet: Boolean, newSheetTitle: String) -> Unit,
    onDiscard: () -> Unit
) {
    val extras = LocalLogiCheckColors.current
    val context = LocalContext.current
    var editingDraft by remember { mutableStateOf<ParsedItemDraft?>(null) }
    var sheetTitle by remember { mutableStateOf("") }

    val warningCount = remember(session.drafts) { session.drafts.count { it.needsReview } }
    val parsedSum = remember(session.drafts) { session.drafts.sumOf { it.qtyValue } }
    val grandTotal = session.detectedGrandTotal

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = { Text("مراجعة البيانات المستخرجة", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onDiscard) {
                        Icon(Icons.Rounded.Close, contentDescription = "إلغاء")
                    }
                },
                actions = {
                    IconButton(onClick = onAddBlankDraft) {
                        Icon(Icons.Rounded.Add, contentDescription = "إضافة صف")
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extras.border)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    OutlinedTextField(
                        value = sheetTitle,
                        onValueChange = { sheetTitle = it },
                        placeholder = { Text("اسم قائمة جديدة (اختياري)") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (hasActiveSheet) {
                            OutlinedButton(
                                onClick = { onCommit(false, sheetTitle) },
                                enabled = session.drafts.isNotEmpty(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("إضافة للحالية", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Button(
                            onClick = { onCommit(true, sheetTitle) },
                            enabled = session.drafts.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("حفظ كقائمة جديدة", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp)
        ) {
            Spacer(Modifier.height(10.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extras.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "الصور: ${session.processedImages} • الصفوف: ${session.drafts.size}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (warningCount > 0) {
                            Text(
                                "يحتاج مراجعة: $warningCount",
                                style = MaterialTheme.typography.labelMedium,
                                color = extras.warning,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "مجموع الكميات المقروءة: ${PermitFormatter.formatNumber(parsedSum)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (session.failedImages > 0) {
                        Text(
                            "تعذر قراءة ${session.failedImages} صورة",
                            style = MaterialTheme.typography.labelSmall,
                            color = extras.danger
                        )
                    }
                    session.errorDetail?.let { detail ->
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "السبب: $detail",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = extras.border)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "الإصدار ${session.appVersion}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = {
                            val report = "LogiCheck ${session.appVersion}\n" +
                                "images=${session.processedImages} rows=${session.drafts.size} failed=${session.failedImages}\n" +
                                "error=${session.errorDetail ?: "-"}\n" +
                                "diag=${session.diagnostics ?: "-"}"
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("LogiCheck diagnostics", report))
                        }) {
                            Text("نسخ التشخيص", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    session.diagnostics?.let { diag ->
                        Text(
                            diag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (grandTotal != null) {
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = extras.border)
                        Spacer(Modifier.height(8.dp))
                        val diff = parsedSum - grandTotal
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (diff == 0L) Icons.Rounded.Verified else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = if (diff == 0L) extras.success else extras.warning,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (diff == 0L) {
                                    "مطابق تماماً لإجمالي الورقة (${PermitFormatter.formatNumber(grandTotal)})"
                                } else {
                                    "إجمالي الورقة ${PermitFormatter.formatNumber(grandTotal)} — فرق: ${if (diff > 0) "+" else ""}${PermitFormatter.formatNumber(diff)}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (diff == 0L) extras.success else extras.warning,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(session.drafts, key = { _, d -> d.tempId }) { idx, draft ->
                    val bg = if (draft.needsReview) extras.warningContainer else MaterialTheme.colorScheme.surface
                    val border = if (draft.needsReview) extras.warning.copy(alpha = 0.7f) else extras.border
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = bg,
                        border = BorderStroke(1.dp, border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { editingDraft = draft }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LtrText(
                                        text = "#${idx + 1}",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    LtrText(
                                        text = draft.code.ifBlank { "بدون كود" },
                                        color = if (draft.code.isBlank()) extras.warning else MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                                Text(
                                    text = draft.description.ifBlank { "بدون اسم" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (draft.batch.isNotBlank()) {
                                        LtrText(
                                            text = "Q: ${draft.batch}",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                    if (!draft.warningReason.isNullOrBlank()) {
                                        Text(
                                            text = draft.warningReason,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extras.warning,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            LtrText(
                                text = if (draft.qtyValue > 0) PermitFormatter.formatNumber(draft.qtyValue) else "0",
                                fontWeight = FontWeight.Bold,
                                color = if (draft.qtyValue <= 0) extras.warning else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.titleMedium
                            )
                            IconButton(
                                onClick = { onRemoveDraft(draft.tempId) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "حذف",
                                    tint = extras.danger,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    editingDraft?.let { target ->
        DraftEditDialog(
            draft = target,
            onDismiss = { editingDraft = null },
            onDelete = { onRemoveDraft(target.tempId) },
            onSave = { c, d, b, q -> onUpdateDraft(target.tempId, c, d, b, q) }
        )
    }
}
