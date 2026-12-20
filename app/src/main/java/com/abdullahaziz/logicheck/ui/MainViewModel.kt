package com.abdullahaziz.logicheck.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.abdullahaziz.logicheck.BuildConfig
import com.abdullahaziz.logicheck.LogiCheckApp
import com.abdullahaziz.logicheck.data.BackupManager
import com.abdullahaziz.logicheck.data.DispatchPermit
import com.abdullahaziz.logicheck.data.DispatchPermitItem
import com.abdullahaziz.logicheck.data.InventoryItem
import com.abdullahaziz.logicheck.data.MergedDispatchRow
import com.abdullahaziz.logicheck.data.ParsedItemDraft
import com.abdullahaziz.logicheck.ocr.GeminiOcr
import com.abdullahaziz.logicheck.data.ReviewSheet
import com.abdullahaziz.logicheck.data.ThemeMode
import com.abdullahaziz.logicheck.export.PermitFormatter
import com.abdullahaziz.logicheck.ocr.OfflineOcrEngine
import com.abdullahaziz.logicheck.ocr.TesseractOcr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AppTab {
    REVIEW,
    DISPATCH,
    HISTORY
}

enum class ReviewFilter {
    ALL,
    PENDING,
    COMPLETED
}

data class ScanSessionState(
    val drafts: List<ParsedItemDraft> = emptyList(),
    val processedImages: Int = 0,
    val failedImages: Int = 0,
    val detectedGrandTotal: Long? = null,
    val errorDetail: String? = null,
    val diagnostics: String? = null,
    val appVersion: String = ""
)

data class OcrProgressState(
    val isRunning: Boolean = false,
    val done: Int = 0,
    val total: Int = 0
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LogiCheckApp
    private val db = app.database
    private val prefs = app.settingsPrefs

    private val _themeMode = MutableStateFlow(prefs.themeMode)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _activeSheetId = MutableStateFlow(prefs.activeSheetId)
    val activeSheetId: StateFlow<Long> = _activeSheetId.asStateFlow()

    val sheets: StateFlow<List<ReviewSheet>> = db.reviewSheetDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val permits: StateFlow<List<DispatchPermit>> = db.dispatchPermitDao()
        .observeAllPermits()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeItems: StateFlow<List<InventoryItem>> = _activeSheetId
        .flatMapLatest { id ->
            if (id <= 0L) flowOf(emptyList()) else db.inventoryItemDao().observeBySheet(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeSheet: StateFlow<ReviewSheet?> = combine(sheets, _activeSheetId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Review filter / search
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _reviewFilter = MutableStateFlow(ReviewFilter.ALL)
    val reviewFilter: StateFlow<ReviewFilter> = _reviewFilter.asStateFlow()

    // Dispatch permit state — starts EMPTY by user requirement (strict manual selection!)
    private val _dispatchSelectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val dispatchSelectedIds: StateFlow<Set<Long>> = _dispatchSelectedIds.asStateFlow()

    private val _dispatchQtyOverrides = MutableStateFlow<Map<String, Long>>(emptyMap())
    val dispatchQtyOverrides: StateFlow<Map<String, Long>> = _dispatchQtyOverrides.asStateFlow()

    val dispatchMergedRows: StateFlow<List<MergedDispatchRow>> = combine(
        activeItems,
        _dispatchSelectedIds,
        _dispatchQtyOverrides
    ) { items, selectedIds, overrides ->
        val selected = items.filter { it.id in selectedIds }
        PermitFormatter.mergeByCode(selected).map { row ->
            val key = row.code.trim().uppercase(Locale.ROOT)
            val override = overrides[key]
            if (override != null) row.copy(totalQty = override) else row
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _permitNumber = MutableStateFlow("")
    val permitNumber: StateFlow<String> = _permitNumber.asStateFlow()

    private val _driverName = MutableStateFlow("")
    val driverName: StateFlow<String> = _driverName.asStateFlow()

    private val _permitNotes = MutableStateFlow("")
    val permitNotes: StateFlow<String> = _permitNotes.asStateFlow()

    // OCR scanning state
    private val _ocrProgress = MutableStateFlow(OcrProgressState())
    val ocrProgress: StateFlow<OcrProgressState> = _ocrProgress.asStateFlow()

    private val _scanSession = MutableStateFlow<ScanSessionState?>(null)
    val scanSession: StateFlow<ScanSessionState?> = _scanSession.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            sheets.collect { list ->
                if (list.isEmpty()) {
                    if (_activeSheetId.value != -1L) {
                        _activeSheetId.value = -1L
                        prefs.activeSheetId = -1L
                    }
                } else if (list.none { it.id == _activeSheetId.value }) {
                    val firstId = list.first().id
                    _activeSheetId.value = firstId
                    prefs.activeSheetId = firstId
                }
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.themeMode = mode
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setReviewFilter(filter: ReviewFilter) {
        _reviewFilter.value = filter
    }

    fun selectSheet(sheetId: Long) {
        _activeSheetId.value = sheetId
        prefs.activeSheetId = sheetId
        // Clear manual dispatch selection when switching sheets to avoid cross-sheet confusion
        _dispatchSelectedIds.value = emptySet()
        _dispatchQtyOverrides.value = emptyMap()
    }

    fun createEmptySheet(title: String) {
        val clean = title.trim().ifBlank { defaultSheetTitle() }
        viewModelScope.launch {
            val id = db.reviewSheetDao().insert(ReviewSheet(title = clean))
            selectSheet(id)
            emitMessage("تم إنشاء القائمة: $clean")
        }
    }

    fun renameSheet(sheet: ReviewSheet, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            db.reviewSheetDao().update(sheet.copy(title = clean))
            emitMessage("تم تعديل اسم القائمة")
        }
    }

    fun deleteSheet(sheet: ReviewSheet) {
        viewModelScope.launch {
            db.reviewSheetDao().delete(sheet)
            if (_activeSheetId.value == sheet.id) {
                _dispatchSelectedIds.value = emptySet()
                _dispatchQtyOverrides.value = emptyMap()
            }
            emitMessage("تم حذف القائمة")
        }
    }

    fun toggleItemCompleted(item: InventoryItem) {
        viewModelScope.launch {
            db.inventoryItemDao().setCompleted(item.id, !item.isCompleted)
        }
    }

    fun addManualItem(code: String, description: String, batch: String, requiredQty: Long) {
        viewModelScope.launch {
            val sheetId = ensureActiveSheet()
            val maxIdx = db.inventoryItemDao().getMaxOrderIndex(sheetId)
            db.inventoryItemDao().insert(
                InventoryItem(
                    sheetId = sheetId,
                    orderIndex = maxIdx + 1,
                    code = code.trim(),
                    description = description.trim(),
                    batch = batch.trim(),
                    requiredQty = requiredQty,
                    isCompleted = false,
                    needsReview = false
                )
            )
            emitMessage("تمت إضافة الصنف")
        }
    }

    fun updateItem(
        item: InventoryItem,
        code: String,
        description: String,
        batch: String,
        requiredQty: Long,
        actualQty: Long?
    ) {
        viewModelScope.launch {
            db.inventoryItemDao().update(
                item.copy(
                    code = code.trim(),
                    description = description.trim(),
                    batch = batch.trim(),
                    requiredQty = requiredQty,
                    actualQty = actualQty,
                    needsReview = false
                )
            )
            emitMessage("تم حفظ التعديل")
        }
    }

    fun deleteItem(item: InventoryItem) {
        viewModelScope.launch {
            db.inventoryItemDao().delete(item)
            _dispatchSelectedIds.value = _dispatchSelectedIds.value - item.id
            emitMessage("تم حذف الصنف")
        }
    }

    // OCR Scan / Image Upload
    fun scanImages(uris: List<Uri>) {
        if (uris.isEmpty() || _ocrProgress.value.isRunning) return
        viewModelScope.launch {
            _ocrProgress.value = OcrProgressState(isRunning = true, done = 0, total = uris.size)
            val apiKey = com.abdullahaziz.logicheck.data.SecureKeyStore(app).apiKey
            val summary = OfflineOcrEngine.processImages(app, uris, apiKey) { done, total ->
                _ocrProgress.value = OcrProgressState(isRunning = true, done = done, total = total)
            }
            _ocrProgress.value = OcrProgressState(isRunning = false, done = 0, total = 0)
            _scanSession.value = ScanSessionState(
                drafts = summary.items,
                processedImages = summary.processedImages,
                failedImages = summary.failedImages,
                detectedGrandTotal = summary.detectedGrandTotal,
                errorDetail = summary.errorDetail,
                diagnostics = summary.diagnostics,
                appVersion = appVersionLabel()
            )
            if (summary.items.isEmpty()) {
                emitMessage("لم يتم اكتشاف صفوف واضحة، يمكنك الإضافة أو التعديل يدوياً")
            }
        }
    }

    /** Clears every review mark on the open sheet. */
    fun clearAllMarks() {
        viewModelScope.launch {
            val sheetId = _activeSheetId.value
            if (sheetId <= 0L) return@launch
            db.inventoryItemDao().clearCompleted(sheetId)
            emitMessage("تم مسح جميع العلامات")
        }
    }

    /** Round trip to Gemini with the stored key, so Settings can say connected or not, and why. */
    fun testGeminiKey() {
        viewModelScope.launch {
            val key = com.abdullahaziz.logicheck.data.SecureKeyStore(app).apiKey
            if (key.isNullOrBlank()) {
                emitMessage("لا يوجد مفتاح محفوظ")
                return@launch
            }
            emitMessage("جارٍ اختبار المفتاح...")
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                GeminiOcr.testKey(key)
            }
            emitMessage(result.detail)
        }
    }

    /** Runs the OCR engine once on nothing, so a device that cannot start Tesseract says so out loud. */
    fun runOcrSelfTest() {
        if (_ocrProgress.value.isRunning) return
        viewModelScope.launch {
            _ocrProgress.value = OcrProgressState(isRunning = true, done = 0, total = 1)
            val summary = OfflineOcrEngine.processSample(app)
            _ocrProgress.value = OcrProgressState(isRunning = false, done = 0, total = 0)
            _scanSession.value = ScanSessionState(
                drafts = summary.items,
                processedImages = summary.processedImages,
                failedImages = summary.failedImages,
                detectedGrandTotal = summary.detectedGrandTotal,
                errorDetail = summary.errorDetail,
                diagnostics = summary.diagnostics,
                appVersion = appVersionLabel()
            )
            emitMessage(
                if (summary.items.isEmpty()) "اختبار المحرك: فشل - ${summary.errorDetail ?: "بدون تفاصيل"}"
                else "اختبار المحرك: نجح - قرأ ${summary.items.size} صفوف"
            )
        }
    }

    fun appVersionLabel(): String = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    fun updateScanDraft(tempId: Long, code: String, description: String, batch: String, qtyText: String) {
        val current = _scanSession.value ?: return
        val updated = current.drafts.map { draft ->
            if (draft.tempId == tempId) {
                val qtyLong = qtyText.replace(",", "").trim().toLongOrNull()
                val warn = mutableListOf<String>()
                if (code.trim().isBlank()) warn.add("الكود غير واضح")
                if (description.trim().length < 3) warn.add("الاسم غير مكتمل")
                if (qtyLong == null || qtyLong <= 0L) warn.add("راجع الكمية")
                draft.copy(
                    code = code.trim(),
                    description = description.trim(),
                    batch = batch.trim(),
                    qtyText = qtyText.trim(),
                    needsReview = warn.isNotEmpty(),
                    warningReason = warn.takeIf { it.isNotEmpty() }?.joinToString(" • ")
                )
            } else draft
        }
        _scanSession.value = current.copy(drafts = updated)
    }

    fun removeScanDraft(tempId: Long) {
        val current = _scanSession.value ?: return
        _scanSession.value = current.copy(drafts = current.drafts.filterNot { it.tempId == tempId })
    }

    fun addEmptyScanDraft() {
        val current = _scanSession.value ?: return
        val nextId = (current.drafts.maxOfOrNull { it.tempId } ?: 0L) + 1L
        val blank = ParsedItemDraft(
            tempId = nextId,
            code = "",
            description = "",
            batch = "",
            qtyText = "",
            needsReview = true,
            warningReason = "أدخل البيانات"
        )
        _scanSession.value = current.copy(drafts = current.drafts + blank)
    }

    fun discardScanSession() {
        _scanSession.value = null
    }

    fun commitScanDrafts(createNewSheet: Boolean, newSheetTitle: String) {
        val session = _scanSession.value ?: return
        val validDrafts = session.drafts
        if (validDrafts.isEmpty()) {
            _scanSession.value = null
            return
        }
        viewModelScope.launch {
            val targetSheetId = if (createNewSheet || _activeSheetId.value <= 0L) {
                val title = newSheetTitle.trim().ifBlank { defaultSheetTitle() }
                db.reviewSheetDao().insert(
                    ReviewSheet(title = title, expectedTotal = session.detectedGrandTotal)
                )
            } else {
                val id = _activeSheetId.value
                if (session.detectedGrandTotal != null) {
                    db.reviewSheetDao().getById(id)?.let { existing ->
                        db.reviewSheetDao().update(existing.copy(expectedTotal = session.detectedGrandTotal))
                    }
                }
                id
            }

            val startOrder = db.inventoryItemDao().getMaxOrderIndex(targetSheetId)
            val entities = validDrafts.mapIndexed { idx, d ->
                InventoryItem(
                    sheetId = targetSheetId,
                    orderIndex = startOrder + idx + 1,
                    code = d.code.trim(),
                    description = d.description.trim(),
                    batch = d.batch.trim(),
                    requiredQty = d.qtyValue,
                    isCompleted = false,
                    needsReview = d.needsReview,
                    page = d.page,
                    codeDoubtful = d.codeDoubtful,
                    batchDoubtful = d.batchDoubtful,
                    qtyDoubtful = d.qtyDoubtful
                )
            }
            db.inventoryItemDao().insertAll(entities)
            _scanSession.value = null
            selectSheet(targetSheetId)
            emitMessage("تم استيراد ${entities.size} صنف بنجاح")
        }
    }

    // Dispatch Permit methods (strict manual selection!)
    fun setPermitNumber(value: String) {
        _permitNumber.value = value
    }

    fun setDriverName(value: String) {
        _driverName.value = value
    }

    fun setPermitNotes(value: String) {
        _permitNotes.value = value
    }

    fun setDispatchSelection(selectedIds: Set<Long>) {
        _dispatchSelectedIds.value = selectedIds
        _dispatchQtyOverrides.value = emptyMap()
    }

    fun overrideDispatchQty(code: String, newQty: Long) {
        val key = code.trim().uppercase(Locale.ROOT)
        _dispatchQtyOverrides.value = _dispatchQtyOverrides.value + (key to newQty.coerceAtLeast(0L))
    }

    fun removeDispatchCode(code: String) {
        val targetKey = code.trim().uppercase(Locale.ROOT)
        val remainingIds = activeItems.value
            .filter { it.id in _dispatchSelectedIds.value }
            .filterNot { it.code.trim().uppercase(Locale.ROOT) == targetKey }
            .map { it.id }
            .toSet()
        _dispatchSelectedIds.value = remainingIds
        _dispatchQtyOverrides.value = _dispatchQtyOverrides.value - targetKey
    }

    fun clearDispatchDraft() {
        _dispatchSelectedIds.value = emptySet()
        _dispatchQtyOverrides.value = emptyMap()
        _permitNumber.value = ""
        _driverName.value = ""
        _permitNotes.value = ""
    }

    fun saveCurrentPermit() {
        val rows = dispatchMergedRows.value
        if (rows.isEmpty()) {
            emitMessage("حدد أصنافاً أولاً قبل الحفظ")
            return
        }
        viewModelScope.launch {
            val number = _permitNumber.value.trim().ifBlank {
                "P-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}"
            }
            val permit = DispatchPermit(
                permitNumber = number,
                driverName = _driverName.value.trim(),
                notes = _permitNotes.value.trim(),
                createdAt = System.currentTimeMillis(),
                totalLines = rows.size,
                totalQty = rows.sumOf { it.totalQty }
            )
            val items = rows.map {
                DispatchPermitItem(
                    permitId = 0,
                    code = it.code,
                    description = it.description,
                    batches = it.batches.joinToString(", "),
                    mergedCount = it.mergedCount,
                    totalQty = it.totalQty
                )
            }
            db.dispatchPermitDao().insertPermitWithItems(permit, items)
            emitMessage("تم حفظ إذن الخروج رقم $number في السجل")
            clearDispatchDraft()
        }
    }

    suspend fun loadPermitItems(permitId: Long): List<DispatchPermitItem> =
        withContext(Dispatchers.IO) {
            db.dispatchPermitDao().getItemsForPermit(permitId)
        }

    fun deletePermit(permit: DispatchPermit) {
        viewModelScope.launch {
            db.dispatchPermitDao().deletePermit(permit)
            emitMessage("تم حذف الإذن من السجل")
        }
    }

    // Backup & Maintenance
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        BackupManager.exportToJson(db)
    }

    fun importBackupJson(json: String) {
        viewModelScope.launch {
            try {
                val (sCount, pCount) = withContext(Dispatchers.IO) {
                    BackupManager.importFromJson(db, json)
                }
                emitMessage("تم استيراد $sCount قائمة و $pCount إذن خروج")
            } catch (e: Exception) {
                emitMessage("تعذر الاستيراد: تأكد من صحة ملف النسخة الاحتياطية")
            }
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            db.inventoryItemDao().deleteAll()
            db.reviewSheetDao().deleteAll()
            db.dispatchPermitDao().deleteAll()
            clearDispatchDraft()
            _activeSheetId.value = -1L
            prefs.activeSheetId = -1L
            emitMessage("تم مسح جميع البيانات")
        }
    }

    private suspend fun ensureActiveSheet(): Long {
        val current = _activeSheetId.value
        if (current > 0L && db.reviewSheetDao().getById(current) != null) {
            return current
        }
        val existing = db.reviewSheetDao().getAll().firstOrNull()
        if (existing != null) {
            _activeSheetId.value = existing.id
            prefs.activeSheetId = existing.id
            return existing.id
        }
        val newId = db.reviewSheetDao().insert(ReviewSheet(title = defaultSheetTitle()))
        _activeSheetId.value = newId
        prefs.activeSheetId = newId
        return newId
    }

    private fun defaultSheetTitle(): String =
        "مراجعة ${SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date())}"

    fun emitMessage(msg: String) {
        _messages.tryEmit(msg)
    }
}
