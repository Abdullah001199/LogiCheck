package com.abdullahaziz.logicheck.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.abdullahaziz.logicheck.R
import com.abdullahaziz.logicheck.data.InventoryItem
import com.abdullahaziz.logicheck.data.MergedDispatchRow
import com.abdullahaziz.logicheck.export.HtmlExporter
import com.abdullahaziz.logicheck.export.PdfExporter
import com.abdullahaziz.logicheck.export.PermitFormatter
import com.abdullahaziz.logicheck.ui.theme.LocalLogiCheckColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogiCheckAppShell(viewModel: MainViewModel) {
    val context = LocalContext.current
    val keyStore = remember { com.abdullahaziz.logicheck.data.SecureKeyStore(context) }
    var hasGeminiKey by remember { mutableStateOf(keyStore.hasApiKey) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val extras = LocalLogiCheckColors.current

    val themeMode by viewModel.themeMode.collectAsState()
    val sheets by viewModel.sheets.collectAsState()
    val activeSheet by viewModel.activeSheet.collectAsState()
    val activeSheetId by viewModel.activeSheetId.collectAsState()
    val activeItems by viewModel.activeItems.collectAsState()
    val permits by viewModel.permits.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val reviewFilter by viewModel.reviewFilter.collectAsState()
    val dispatchSelectedIds by viewModel.dispatchSelectedIds.collectAsState()
    val dispatchMergedRows by viewModel.dispatchMergedRows.collectAsState()
    val permitNumber by viewModel.permitNumber.collectAsState()
    val driverName by viewModel.driverName.collectAsState()
    val permitNotes by viewModel.permitNotes.collectAsState()
    val ocrProgress by viewModel.ocrProgress.collectAsState()
    val scanSession by viewModel.scanSession.collectAsState()

    var currentTab by remember { mutableStateOf(AppTab.REVIEW) }
    var showSettings by remember { mutableStateOf(false) }
    var showAddSourceDialog by remember { mutableStateOf(false) }
    var showSheetPicker by remember { mutableStateOf(false) }
    var showAddManualDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<InventoryItem?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Multi-image picker (works offline with zero storage permissions!)
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.scanImages(uris)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            viewModel.scanImages(listOf(uri))
        }
        pendingCameraUri = null
    }

    fun launchCameraCapture() {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "scan_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingCameraUri = uri
        cameraLauncher.launch(uri)
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCameraCapture()
        else viewModel.emitMessage("يجب السماح بصلاحية الكاميرا للتصوير المباشر")
    }

    fun requestCamera() {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) launchCameraCapture() else cameraPermLauncher.launch(Manifest.permission.CAMERA)
    }

    fun openGallery() {
        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    // JSON Backup Export / Import
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = viewModel.exportBackupJson()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        }
                    }
                    viewModel.emitMessage("تم حفظ النسخة الاحتياطية بنجاح")
                } catch (_: Exception) {
                    viewModel.emitMessage("تعذر حفظ ملف النسخة الاحتياطية")
                }
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }
                    if (!json.isNullOrBlank()) {
                        viewModel.importBackupJson(json)
                    } else {
                        viewModel.emitMessage("الملف فارغ")
                    }
                } catch (_: Exception) {
                    viewModel.emitMessage("تعذر قراءة الملف")
                }
            }
        }
    }

    fun shareText(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "مشاركة إذن الخروج"))
    }

    fun exportAndSharePdf(
        number: String,
        driver: String,
        notes: String,
        createdAt: Long,
        rows: List<MergedDispatchRow>
    ) {
        scope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    PdfExporter.exportPermitPdf(context, number, driver, notes, createdAt, rows)
                }
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "تصدير / طباعة PDF"))
            } catch (_: Exception) {
                viewModel.emitMessage("تعذر إنشاء ملف PDF")
            }
        }
    }

    // Full-screen Settings route
    if (showSettings) {
        SettingsScreen(
            themeMode = themeMode,
            onThemeChange = viewModel::setThemeMode,
            onExportBackup = { exportBackupLauncher.launch("LogiCheck_Backup.json") },
            onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
            onClearAllData = viewModel::clearAllData,
            onRunSelfTest = {
                viewModel.runOcrSelfTest()
                showSettings = false
            },
            hasGeminiKey = hasGeminiKey,
            onSaveGeminiKey = { key ->
                keyStore.apiKey = key
                hasGeminiKey = keyStore.hasApiKey
            },
            onClearGeminiKey = {
                keyStore.apiKey = null
                hasGeminiKey = false
            },
            onTestGeminiKey = { viewModel.testGeminiKey() },
            onBack = { showSettings = false }
        )
        return
    }

    // Full-screen OCR Scan Verification route
    val currentScan = scanSession
    if (currentScan != null) {
        ScanPreviewScreen(
            session = currentScan,
            hasActiveSheet = activeSheet != null,
            onUpdateDraft = viewModel::updateScanDraft,
            onRemoveDraft = viewModel::removeScanDraft,
            onAddBlankDraft = viewModel::addEmptyScanDraft,
            onCommit = { createNew, title ->
                viewModel.commitScanDrafts(createNew, title)
                currentTab = AppTab.REVIEW
            },
            onDiscard = viewModel::discardScanSession
        )
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.app_logo),
                            contentDescription = "LogiCheck",
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = when (currentTab) {
                                AppTab.REVIEW -> "LogiCheck"
                                AppTab.DISPATCH -> "إذن الخروج"
                                AppTab.HISTORY -> "السجل"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { openGallery() }) {
                        Icon(
                            Icons.Rounded.PhotoLibrary,
                            contentDescription = "رفع صور",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = "الإعدادات"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            if (currentTab == AppTab.REVIEW) {
                FloatingActionButton(
                    onClick = { showAddSourceDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "إضافة")
                }
            }
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extras.border)
            ) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = currentTab == AppTab.REVIEW,
                        onClick = { currentTab = AppTab.REVIEW },
                        icon = { Icon(Icons.Rounded.FactCheck, contentDescription = null) },
                        label = { Text("المراجعة", fontWeight = FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                    NavigationBarItem(
                        selected = currentTab == AppTab.DISPATCH,
                        onClick = { currentTab = AppTab.DISPATCH },
                        icon = { Icon(Icons.Rounded.ReceiptLong, contentDescription = null) },
                        label = { Text("إذن الخروج", fontWeight = FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                    NavigationBarItem(
                        selected = currentTab == AppTab.HISTORY,
                        onClick = { currentTab = AppTab.HISTORY },
                        icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                        label = { Text("السجل", fontWeight = FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            AnimatedContent(targetState = currentTab, label = "tab_switch") { tab ->
                when (tab) {
                    AppTab.REVIEW -> ReviewScreen(
                        activeSheet = activeSheet,
                        sheetsCount = sheets.size,
                        items = activeItems,
                        searchQuery = searchQuery,
                        filter = reviewFilter,
                        onSearchChange = viewModel::setSearchQuery,
                        onFilterChange = viewModel::setReviewFilter,
                        onOpenSheetPicker = { showSheetPicker = true },
                        onToggleItem = viewModel::toggleItemCompleted,
                        onEditItem = { editingItem = it },
                        onPickImages = { openGallery() },
                        onCaptureCamera = { requestCamera() },
                        onAddManual = { showAddManualDialog = true },
                        onExportHtml = {
                            scope.launch {
                                try {
                                    val uri = withContext(Dispatchers.IO) {
                                        HtmlExporter.exportChecklistHtml(
                                            context,
                                            activeSheet?.title ?: "قائمة المراجعة",
                                            activeItems
                                        )
                                    }
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/html"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "تحميل كملف HTML"))
                                } catch (_: Exception) {
                                    viewModel.emitMessage("تعذر إنشاء ملف HTML")
                                }
                            }
                        },
                        onClearMarks = viewModel::clearAllMarks
                    )

                    AppTab.DISPATCH -> DispatchScreen(
                        availableItems = activeItems,
                        selectedIds = dispatchSelectedIds,
                        mergedRows = dispatchMergedRows,
                        permitNumber = permitNumber,
                        driverName = driverName,
                        notes = permitNotes,
                        onPermitNumberChange = viewModel::setPermitNumber,
                        onDriverNameChange = viewModel::setDriverName,
                        onNotesChange = viewModel::setPermitNotes,
                        onConfirmSelection = viewModel::setDispatchSelection,
                        onOverrideQty = viewModel::overrideDispatchQty,
                        onRemoveCode = viewModel::removeDispatchCode,
                        onClearDraft = viewModel::clearDispatchDraft,
                        onSavePermit = viewModel::saveCurrentPermit,
                        onShareText = {
                            shareText(
                                PermitFormatter.buildShareText(
                                    permitNumber = permitNumber,
                                    driverName = driverName,
                                    notes = permitNotes,
                                    createdAt = System.currentTimeMillis(),
                                    rows = dispatchMergedRows
                                )
                            )
                        },
                        onExportPdf = {
                            exportAndSharePdf(
                                number = permitNumber,
                                driver = driverName,
                                notes = permitNotes,
                                createdAt = System.currentTimeMillis(),
                                rows = dispatchMergedRows
                            )
                        }
                    )

                    AppTab.HISTORY -> HistoryScreen(
                        permits = permits,
                        sheets = sheets,
                        activeSheetId = activeSheetId,
                        onLoadPermitItems = viewModel::loadPermitItems,
                        onSharePermit = { permit, items ->
                            shareText(PermitFormatter.buildShareTextFromSaved(permit, items))
                        },
                        onExportPermitPdf = { permit, items ->
                            val rows = items.map {
                                MergedDispatchRow(
                                    code = it.code,
                                    description = it.description,
                                    batches = it.batches.split(",").map { b -> b.trim() }.filter { b -> b.isNotBlank() },
                                    mergedCount = it.mergedCount,
                                    totalQty = it.totalQty
                                )
                            }
                            exportAndSharePdf(
                                number = permit.permitNumber,
                                driver = permit.driverName,
                                notes = permit.notes,
                                createdAt = permit.createdAt,
                                rows = rows
                            )
                        },
                        onDeletePermit = viewModel::deletePermit,
                        onSelectSheet = { id ->
                            viewModel.selectSheet(id)
                            currentTab = AppTab.REVIEW
                        },
                        onRenameSheet = viewModel::renameSheet,
                        onDeleteSheet = viewModel::deleteSheet
                    )
                }
            }
        }
    }

    if (showAddSourceDialog) {
        AddSourceSheetDialog(
            onDismiss = { showAddSourceDialog = false },
            onPickImages = { openGallery() },
            onCaptureCamera = { requestCamera() },
            onAddManual = { showAddManualDialog = true }
        )
    }

    if (showSheetPicker) {
        SheetPickerDialog(
            sheets = sheets,
            activeSheetId = activeSheetId,
            onDismiss = { showSheetPicker = false },
            onSelect = { viewModel.selectSheet(it) },
            onCreateNew = { title -> viewModel.createEmptySheet(title) }
        )
    }

    if (showAddManualDialog) {
        ItemEditDialog(
            title = "إضافة صنف يدوياً",
            initialCode = "",
            initialDesc = "",
            initialBatch = "",
            initialRequiredQty = "",
            showActualQty = false,
            showDelete = false,
            onDismiss = { showAddManualDialog = false },
            onSave = { code, desc, batch, req, _ ->
                viewModel.addManualItem(code, desc, batch, req)
            }
        )
    }

    editingItem?.let { item ->
        ItemEditDialog(
            title = "تعديل الصنف",
            initialCode = item.code,
            initialDesc = item.description,
            initialBatch = item.batch,
            initialRequiredQty = item.requiredQty.toString(),
            initialActualQty = item.actualQty?.toString(),
            showActualQty = true,
            showDelete = true,
            onDismiss = { editingItem = null },
            onDelete = { viewModel.deleteItem(item) },
            onSave = { code, desc, batch, req, act ->
                viewModel.updateItem(item, code, desc, batch, req, act)
            }
        )
    }

    // Automatic OCR processing overlay
    if (ocrProgress.isRunning) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extras.border)
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(34.dp), strokeWidth = 3.dp)
                    Column {
                        Text("جاري قراءة الجداول...", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "صورة ${ocrProgress.done} من ${ocrProgress.total}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
