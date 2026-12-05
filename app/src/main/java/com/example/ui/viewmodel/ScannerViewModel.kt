package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.DocumentEntity
import com.example.data.local.DocumentWithPages
import com.example.data.local.FolioDatabase
import com.example.data.local.FolderEntity
import com.example.data.preferences.UserPreferences
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.repository.DocumentRepository
import com.example.engine.DocumentExportEngine
import com.example.engine.DocumentImportEngine
import com.example.engine.EdgeDetectionEngine
import com.example.engine.ExportResult
import com.example.engine.ImageProcessingEngine
import com.example.engine.OcrEngine
import com.example.engine.PdfCompressionReport
import com.example.engine.PdfToolsEngine
import com.example.model.DocumentQuad
import com.example.model.ExportFormat
import com.example.model.ExportQuality
import com.example.model.OcrLanguage
import com.example.model.PageSizeOption
import com.example.model.ScanFilter
import com.example.model.SortOrder
import com.example.model.StructuredOcrDocument
import com.example.model.ThemeMode
import com.example.model.WorkingPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class PdfToolMode(val title: String, val subtitle: String) {
    MERGE("Combinar PDFs", "Une varios documentos en un solo PDF multipágina"),
    SPLIT("Dividir PDF", "Selecciona las páginas que deseas extraer en un nuevo documento"),
    REORDER("Reordenar y eliminar páginas", "Organiza el orden o elimina hojas de cualquier documento"),
    COMPRESS("Comprimir PDF", "Reduce el peso del archivo ajustando la compresión"),
    RESIZE("Cambiar tamaño de página", "Convierte el documento a A4, A3, Carta, Legal u Original")
}

data class WorkingSessionState(
    val existingDocumentId: Long? = null,
    val title: String = "",
    val folderId: Long? = null,
    val pages: List<WorkingPage> = emptyList(),
    val selectedPageIndex: Int = 0,
    val isBusy: Boolean = false,
    val retakePageId: String? = null,
    val openCropFirst: Boolean = false
)

data class OcrUiState(
    val documentId: Long? = null,
    val documentTitle: String = "",
    val language: OcrLanguage = OcrLanguage.SPANISH,
    val isRunning: Boolean = false,
    val editableText: String = "",
    val searchQuery: String = "",
    val structuredDoc: StructuredOcrDocument? = null,
    val error: String? = null
)

data class ExportUiState(
    val sourceDocumentId: Long? = null,
    val isFromWorkingSession: Boolean = false,
    val fileName: String = "",
    val folderId: Long? = null,
    val format: ExportFormat = ExportFormat.PDF,
    val pageSize: PageSizeOption = PageSizeOption.A4,
    val quality: ExportQuality = ExportQuality.HIGH,
    val ocrLanguage: OcrLanguage = OcrLanguage.SPANISH,
    val ocrPreviewText: String = "",
    val isPreparingOcr: Boolean = false,
    val isExporting: Boolean = false,
    val lastResult: ExportResult? = null
)

data class PdfToolUiState(
    val mode: PdfToolMode = PdfToolMode.MERGE,
    val isRunning: Boolean = false,
    val compressionReport: PdfCompressionReport? = null,
    val lastGeneratedFile: File? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class ScannerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val database = FolioDatabase.getInstance(appContext)
    val repository = DocumentRepository(appContext, database.scannerDao())
    private val prefsRepo = UserPreferencesRepository(appContext)

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserPreferences()
    )

    val folders: StateFlow<List<FolderEntity>> = repository.allFolders.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val allDocuments: StateFlow<List<DocumentEntity>> = repository.allDocuments.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    // Library filtering & search
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFolderId = MutableStateFlow<Long?>(null)
    val selectedFolderId: StateFlow<Long?> = _selectedFolderId.asStateFlow()

    private val _favoritesOnly = MutableStateFlow(false)
    val favoritesOnly: StateFlow<Boolean> = _favoritesOnly.asStateFlow()

    val filteredDocuments: StateFlow<List<DocumentEntity>> = combine(
        allDocuments,
        searchQuery,
        selectedFolderId,
        favoritesOnly,
        preferences
    ) { docs, query, folderId, favOnly, prefs ->
        val q = query.trim().lowercase()
        val filtered = docs.filter { doc ->
            val matchesFolder = folderId == null || doc.folderId == folderId
            val matchesFav = !favOnly || doc.isFavorite
            val matchesQuery = q.isEmpty() ||
                doc.title.lowercase().contains(q) ||
                doc.extractedText.lowercase().contains(q)
            matchesFolder && matchesFav && matchesQuery
        }
        when (prefs.sortOrder) {
            SortOrder.DATE_DESC -> filtered.sortedByDescending { it.createdAt }
            SortOrder.MODIFIED_DESC -> filtered.sortedByDescending { it.updatedAt }
            SortOrder.NAME_ASC -> filtered.sortedBy { it.title.lowercase() }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    // Active Document Detail
    private val _activeDocumentId = MutableStateFlow<Long?>(null)
    val activeDocument: StateFlow<DocumentWithPages?> = _activeDocumentId
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else repository.observeDocumentWithPages(id)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    // Working scan/edit session
    private val _workingSession = MutableStateFlow(WorkingSessionState())
    val workingSession: StateFlow<WorkingSessionState> = _workingSession.asStateFlow()

    // OCR state
    private val _ocrState = MutableStateFlow(OcrUiState())
    val ocrState: StateFlow<OcrUiState> = _ocrState.asStateFlow()

    // Export state
    private val _exportState = MutableStateFlow(ExportUiState())
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    // PDF tool state
    private val _pdfToolState = MutableStateFlow(PdfToolUiState())
    val pdfToolState: StateFlow<PdfToolUiState> = _pdfToolState.asStateFlow()

    // Global feedback & storage usage
    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _storageUsageBytes = MutableStateFlow(0L)
    val storageUsageBytes: StateFlow<Long> = _storageUsageBytes.asStateFlow()

    init {
        refreshStorageUsage()
    }

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun clearMessage() {
        _snackbarMessage.value = null
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectFolderFilter(folderId: Long?) {
        _selectedFolderId.value = folderId
    }

    fun setFavoritesOnly(only: Boolean) {
        _favoritesOnly.value = only
    }

    fun openDocument(documentId: Long) {
        _activeDocumentId.value = documentId
    }

    // --- Preferences ---
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setAutoDetectEdges(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAutoDetectEdges(enabled) }
    fun setAutoCapture(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAutoCapture(enabled) }
    fun setDefaultFilter(filter: ScanFilter) = viewModelScope.launch { prefsRepo.setDefaultFilter(filter) }
    fun setDefaultPageSize(size: PageSizeOption) = viewModelScope.launch { prefsRepo.setDefaultPageSize(size) }
    fun setDefaultQuality(quality: ExportQuality) = viewModelScope.launch { prefsRepo.setDefaultQuality(quality) }
    fun setDefaultOcrLanguage(lang: OcrLanguage) = viewModelScope.launch { prefsRepo.setDefaultOcrLanguage(lang) }
    fun setSortOrder(order: SortOrder) = viewModelScope.launch { prefsRepo.setSortOrder(order) }

    fun refreshStorageUsage() = viewModelScope.launch {
        _storageUsageBytes.value = repository.getLocalStorageUsageBytes()
    }

    fun clearCache() = viewModelScope.launch {
        val freed = repository.clearTemporaryCache()
        refreshStorageUsage()
        showMessage("Caché liberada (${formatSizeShort(freed)})")
    }

    // --- Folders & Library Management ---
    fun createFolder(name: String, colorArgb: Long = 0xFF1B6EF3L) = viewModelScope.launch {
        val id = repository.createFolder(name, colorArgb)
        if (id > 0) showMessage("Carpeta \"$name\" creada")
    }

    fun deleteFolder(folderId: Long) = viewModelScope.launch {
        if (_selectedFolderId.value == folderId) _selectedFolderId.value = null
        repository.deleteFolder(folderId)
        showMessage("Carpeta eliminada")
    }

    fun renameDocument(documentId: Long, newTitle: String) = viewModelScope.launch {
        repository.renameDocument(documentId, newTitle)
        showMessage("Documento renombrado")
    }

    fun moveDocumentToFolder(documentId: Long, folderId: Long?) = viewModelScope.launch {
        repository.moveDocumentToFolder(documentId, folderId)
        showMessage("Documento movido")
    }

    fun toggleFavorite(document: DocumentEntity) = viewModelScope.launch {
        repository.toggleFavorite(document.id, !document.isFavorite)
    }

    fun deleteDocument(documentId: Long) = viewModelScope.launch {
        repository.deleteDocument(documentId)
        if (_activeDocumentId.value == documentId) _activeDocumentId.value = null
        refreshStorageUsage()
        showMessage("Documento eliminado")
    }

    fun deletePageFromSavedDocument(documentId: Long, pageId: Long) = viewModelScope.launch {
        repository.deletePageFromDocument(documentId, pageId)
        refreshStorageUsage()
        showMessage("Página eliminada")
    }

    fun reorderSavedDocumentPages(documentId: Long, orderedPageIds: List<Long>) = viewModelScope.launch {
        repository.reorderPages(documentId, orderedPageIds)
        showMessage("Orden de páginas actualizado")
    }

    // --- Working Scan & Edit Session ---
    fun startNewScanSession(folderId: Long? = _selectedFolderId.value) {
        val stamp = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault()).format(Date())
        _workingSession.value = WorkingSessionState(
            existingDocumentId = null,
            title = "Escaneo $stamp",
            folderId = folderId,
            pages = emptyList(),
            selectedPageIndex = 0,
            isBusy = false,
            retakePageId = null
        )
    }

    fun loadExistingDocumentIntoEditor(documentId: Long, onReady: () -> Unit) = viewModelScope.launch {
        val dwp = repository.getDocumentWithPages(documentId) ?: return@launch
        val working = dwp.orderedPages.map { p ->
            WorkingPage(
                id = "p_${p.id}",
                existingPageId = p.id,
                originalImagePath = p.originalImagePath,
                processedImagePath = p.processedImagePath,
                quad = DocumentQuad.fromSerializedString(p.quadSerialized),
                filter = ScanFilter.fromKey(p.filterKey),
                brightness = p.brightness,
                contrast = p.contrast,
                rotation90 = p.rotation90,
                freeRotation = p.freeRotation,
                ocrText = p.ocrText
            )
        }
        _workingSession.value = WorkingSessionState(
            existingDocumentId = dwp.document.id,
            title = dwp.document.title,
            folderId = dwp.document.folderId,
            pages = working,
            selectedPageIndex = 0,
            isBusy = false,
            retakePageId = null
        )
        onReady()
    }

    fun setRetakeTarget(pageId: String?) {
        _workingSession.update { it.copy(retakePageId = pageId) }
    }

    fun updateWorkingSessionTitle(newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isBlank()) return
        val existingId = _workingSession.value.existingDocumentId
        _workingSession.update { it.copy(title = trimmed) }
        if (existingId != null) {
            renameDocument(existingId, trimmed)
        }
    }

    fun addCapturedPhotoFile(
        capturedFile: File,
        detectedQuad: DocumentQuad?,
        useAutoEdges: Boolean,
        onDone: ((openEditorImmediately: Boolean) -> Unit)? = null
    ) = viewModelScope.launch {
        _workingSession.update { it.copy(isBusy = true) }
        val prefs = preferences.value
        val workingDir = repository.workingDir()
        val pageId = UUID.randomUUID().toString().take(8)
        val origFile = File(workingDir, "scan_${pageId}_orig.jpg")
        val procFile = File(workingDir, "scan_${pageId}_proc.jpg")

        withContext(Dispatchers.IO) {
            capturedFile.copyTo(origFile, overwrite = true)
            capturedFile.delete()
            ImageProcessingEngine.normalizeCapturedFile(origFile)
        }

        // Run full-color RGB connected-component detector directly on the actual captured photo
        // so slight hand movement during shutter click never shifts the crop box!
        val (quad, autoDetectedSuccessfully) = if (useAutoEdges) {
            val highResQuad = withContext(Dispatchers.IO) {
                val bmp = ImageProcessingEngine.decodeSampledBitmapFromFile(origFile, 640)
                bmp?.let {
                    val res = EdgeDetectionEngine.detectFromBitmap(it)
                    it.recycle()
                    if (res.detected) res.quad else null
                }
            }
            val chosen = highResQuad ?: detectedQuad
            if (chosen != null) Pair(chosen, true) else Pair(DocumentQuad(), false)
        } else {
            // Manual mode: give user a clean inset starting frame to drag onto paper corners immediately
            Pair(DocumentQuad(), false)
        }

        val filter = prefs.defaultFilter
        ImageProcessingEngine.processPageToFile(
            originalPath = origFile.absolutePath,
            outputFile = procFile,
            quad = quad,
            filter = filter
        )

        val newPage = WorkingPage(
            id = pageId,
            originalImagePath = origFile.absolutePath,
            processedImagePath = procFile.absolutePath,
            quad = quad,
            filter = filter,
            version = 1
        )

        val openCrop = !useAutoEdges || !autoDetectedSuccessfully
        val wasRetaking = _workingSession.value.retakePageId != null

        _workingSession.update { session ->
            val retakeId = session.retakePageId
            if (retakeId != null) {
                val idx = session.pages.indexOfFirst { it.id == retakeId }
                val updatedList = if (idx >= 0) {
                    session.pages.toMutableList().apply { this[idx] = newPage }
                } else {
                    session.pages + newPage
                }
                session.copy(
                    pages = updatedList,
                    selectedPageIndex = idx.coerceAtLeast(0),
                    isBusy = false,
                    retakePageId = null,
                    openCropFirst = openCrop
                )
            } else {
                val updated = session.pages + newPage
                session.copy(
                    pages = updated,
                    selectedPageIndex = updated.lastIndex,
                    isBusy = false,
                    openCropFirst = openCrop
                )
            }
        }
        // In Manual mode, open the Editor directly on the Crop tab so the user immediately crops the sheet!
        onDone?.invoke(!useAutoEdges || wasRetaking)
    }

    fun importGalleryImages(uris: List<Uri>, appendToCurrentSession: Boolean, onReady: () -> Unit) =
        viewModelScope.launch {
            if (uris.isEmpty()) return@launch
            if (!appendToCurrentSession) {
                startNewScanSession()
            }
            _workingSession.update { it.copy(isBusy = true) }
            val prefs = preferences.value
            val imported = DocumentImportEngine.importImages(
                context = appContext,
                uris = uris,
                workingDir = repository.workingDir(),
                autoDetectEdges = prefs.autoDetectEdges,
                defaultFilter = prefs.defaultFilter
            )
            if (imported.isEmpty()) {
                _workingSession.update { it.copy(isBusy = false) }
                showMessage("No se pudieron importar las imágenes seleccionadas")
                return@launch
            }
            _workingSession.update { session ->
                val merged = session.pages + imported
                session.copy(
                    pages = merged,
                    selectedPageIndex = if (appendToCurrentSession) merged.lastIndex else 0,
                    isBusy = false
                )
            }
            onReady()
        }

    fun importExternalFile(
        uri: Uri,
        openInEditor: Boolean = false,
        onDocumentCreated: (Long) -> Unit,
        onOpenEditor: () -> Unit = {}
    ) = viewModelScope.launch {
        _workingSession.update { it.copy(isBusy = true) }
        val prefs = preferences.value
        val result = DocumentImportEngine.importFromUri(
            context = appContext,
            uri = uri,
            workingDir = repository.workingDir(),
            autoDetectEdgesForImages = prefs.autoDetectEdges,
            defaultFilter = prefs.defaultFilter
        )
        if (result == null || result.pages.isEmpty()) {
            _workingSession.update { it.copy(isBusy = false) }
            showMessage("No se pudo leer el archivo seleccionado")
            return@launch
        }

        if (openInEditor) {
            _workingSession.value = WorkingSessionState(
                existingDocumentId = null,
                title = result.suggestedTitle,
                folderId = _selectedFolderId.value,
                pages = result.pages,
                selectedPageIndex = 0,
                isBusy = false
            )
            onOpenEditor()
        } else {
            val docId = repository.saveWorkingDocument(
                existingDocumentId = null,
                title = result.suggestedTitle,
                folderId = _selectedFolderId.value,
                pages = result.pages,
                extractedTextOverride = result.extractedText
            )
            val dwp = repository.getDocumentWithPages(docId)
            if (dwp != null) {
                val pdfFile = File(
                    repository.exportsDir(),
                    "${DocumentExportEngine.sanitizeFileName(dwp.document.title)}_${docId}.pdf"
                )
                withContext(Dispatchers.IO) {
                    DocumentExportEngine.generatePdf(
                        dwp.orderedPages.map { it.processedImagePath },
                        pdfFile,
                        prefs.defaultPageSize,
                        prefs.defaultQuality
                    )
                }
                repository.updateDocumentPdfPath(docId, pdfFile.absolutePath)
            }
            _workingSession.update { it.copy(isBusy = false) }
            refreshStorageUsage()
            showMessage("\"${result.suggestedTitle}\" importado (${result.pages.size} pág.)")
            onDocumentCreated(docId)
        }
    }

    fun selectWorkingPage(index: Int) {
        _workingSession.update { session ->
            if (session.pages.isEmpty()) session
            else session.copy(selectedPageIndex = index.coerceIn(0, session.pages.lastIndex))
        }
    }

    fun updateCurrentPageEdits(
        quad: DocumentQuad? = null,
        filter: ScanFilter? = null,
        brightness: Float? = null,
        contrast: Float? = null,
        rotation90Delta: Int? = null,
        freeRotation: Float? = null
    ) = viewModelScope.launch {
        val session = _workingSession.value
        val idx = session.selectedPageIndex
        val page = session.pages.getOrNull(idx) ?: return@launch

        val updatedPage = page.copy(
            quad = quad ?: page.quad,
            filter = filter ?: page.filter,
            brightness = brightness ?: page.brightness,
            contrast = contrast ?: page.contrast,
            rotation90 = if (rotation90Delta != null) ((page.rotation90 + rotation90Delta) % 360 + 360) % 360 else page.rotation90,
            freeRotation = freeRotation ?: page.freeRotation
        )

        _workingSession.update { it.copy(isBusy = true) }

        val procFile = File(repository.workingDir(), "proc_${updatedPage.id}_${System.currentTimeMillis()}.jpg")
        val ok = ImageProcessingEngine.processPageToFile(
            originalPath = updatedPage.originalImagePath,
            outputFile = procFile,
            quad = updatedPage.quad,
            filter = updatedPage.filter,
            brightness = updatedPage.brightness,
            contrast = updatedPage.contrast,
            rotation90 = updatedPage.rotation90,
            freeRotation = updatedPage.freeRotation
        )

        _workingSession.update { current ->
            val list = current.pages.toMutableList()
            if (idx in list.indices) {
                list[idx] = updatedPage.copy(
                    processedImagePath = if (ok) procFile.absolutePath else updatedPage.processedImagePath,
                    version = updatedPage.version + 1
                )
            }
            current.copy(pages = list, isBusy = false)
        }
    }

    fun applyFilterToAllWorkingPages(filter: ScanFilter) = viewModelScope.launch {
        val session = _workingSession.value
        if (session.pages.isEmpty()) return@launch
        _workingSession.update { it.copy(isBusy = true) }

        val updatedList = session.pages.map { page ->
            val procFile = File(repository.workingDir(), "proc_${page.id}_${System.currentTimeMillis()}.jpg")
            val ok = ImageProcessingEngine.processPageToFile(
                originalPath = page.originalImagePath,
                outputFile = procFile,
                quad = page.quad,
                filter = filter,
                brightness = page.brightness,
                contrast = page.contrast,
                rotation90 = page.rotation90,
                freeRotation = page.freeRotation
            )
            page.copy(
                filter = filter,
                processedImagePath = if (ok) procFile.absolutePath else page.processedImagePath,
                version = page.version + 1
            )
        }
        _workingSession.update { it.copy(pages = updatedList, isBusy = false) }
        showMessage("Filtro \"${filter.label}\" aplicado a todas las páginas")
    }

    fun duplicateCurrentWorkingPage() = viewModelScope.launch {
        val session = _workingSession.value
        val idx = session.selectedPageIndex
        val page = session.pages.getOrNull(idx) ?: return@launch
        val newId = UUID.randomUUID().toString().take(8)
        val origCopy = File(repository.workingDir(), "dup_${newId}_orig.jpg")
        val procCopy = File(repository.workingDir(), "dup_${newId}_proc.jpg")
        withContext(Dispatchers.IO) {
            File(page.originalImagePath).takeIf(File::exists)?.copyTo(origCopy, overwrite = true)
            File(page.processedImagePath).takeIf(File::exists)?.copyTo(procCopy, overwrite = true)
        }
        val clone = page.copy(
            id = newId,
            existingPageId = null,
            originalImagePath = origCopy.absolutePath,
            processedImagePath = procCopy.absolutePath,
            version = 1
        )
        _workingSession.update { cur ->
            val list = cur.pages.toMutableList()
            list.add(idx + 1, clone)
            cur.copy(pages = list, selectedPageIndex = idx + 1)
        }
        showMessage("Página duplicada")
    }

    fun deleteWorkingPage(index: Int) {
        _workingSession.update { cur ->
            if (index !in cur.pages.indices) return@update cur
            val list = cur.pages.toMutableList().apply { removeAt(index) }
            val nextIdx = if (list.isEmpty()) 0 else index.coerceIn(0, list.lastIndex)
            cur.copy(pages = list, selectedPageIndex = nextIdx)
        }
    }

    fun moveWorkingPage(fromIndex: Int, toIndex: Int) {
        _workingSession.update { cur ->
            if (fromIndex !in cur.pages.indices || toIndex !in cur.pages.indices || fromIndex == toIndex) {
                return@update cur
            }
            val list = cur.pages.toMutableList()
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            cur.copy(pages = list, selectedPageIndex = toIndex)
        }
    }

    // --- Export Workflow ---
    fun prepareExportFromWorkingSession(initialFormat: ExportFormat = ExportFormat.PDF) {
        val session = _workingSession.value
        val prefs = preferences.value
        val stamp = SimpleDateFormat("dd-MM-yyyy HH-mm", Locale.getDefault()).format(Date())
        _exportState.value = ExportUiState(
            sourceDocumentId = session.existingDocumentId,
            isFromWorkingSession = true,
            fileName = session.title.ifBlank { "Documento $stamp" },
            folderId = session.folderId,
            format = initialFormat,
            pageSize = prefs.defaultPageSize,
            quality = prefs.defaultQuality,
            ocrLanguage = prefs.defaultOcrLanguage
        )
        if (initialFormat.requiresOcr) {
            prepareOcrForExport()
        }
    }

    fun prepareExportFromSavedDocument(documentId: Long, initialFormat: ExportFormat = ExportFormat.PDF) =
        viewModelScope.launch {
            val dwp = repository.getDocumentWithPages(documentId) ?: return@launch
            val prefs = preferences.value
            _exportState.value = ExportUiState(
                sourceDocumentId = dwp.document.id,
                isFromWorkingSession = false,
                fileName = dwp.document.title,
                folderId = dwp.document.folderId,
                format = initialFormat,
                pageSize = prefs.defaultPageSize,
                quality = prefs.defaultQuality,
                ocrLanguage = prefs.defaultOcrLanguage,
                ocrPreviewText = dwp.document.extractedText
            )
            if (initialFormat.requiresOcr && dwp.document.extractedText.isBlank()) {
                prepareOcrForExport()
            }
        }

    fun updateExportFileName(name: String) = _exportState.update { it.copy(fileName = name) }
    fun updateExportFolder(folderId: Long?) = _exportState.update { it.copy(folderId = folderId) }
    fun updateExportQuality(quality: ExportQuality) = _exportState.update { it.copy(quality = quality) }
    fun updateExportPageSize(size: PageSizeOption) = _exportState.update { it.copy(pageSize = size) }
    fun updateExportOcrText(text: String) = _exportState.update { it.copy(ocrPreviewText = text) }

    fun updateExportFormat(format: ExportFormat) {
        _exportState.update { it.copy(format = format, lastResult = null) }
        if (format.requiresOcr && _exportState.value.ocrPreviewText.isBlank()) {
            prepareOcrForExport()
        }
    }

    fun updateExportOcrLanguage(lang: OcrLanguage) {
        _exportState.update { it.copy(ocrLanguage = lang) }
        if (_exportState.value.format.requiresOcr) {
            prepareOcrForExport()
        }
    }

    fun prepareOcrForExport() = viewModelScope.launch {
        val state = _exportState.value
        val imagePaths = resolveExportImagePaths(state)
        if (imagePaths.isEmpty()) return@launch
        _exportState.update { it.copy(isPreparingOcr = true) }
        try {
            val structured = OcrEngine.recognizePages(state.fileName, imagePaths, state.ocrLanguage)
            _exportState.update {
                it.copy(
                    isPreparingOcr = false,
                    ocrPreviewText = structured.toEditablePlainText()
                )
            }
        } catch (_: Exception) {
            _exportState.update { it.copy(isPreparingOcr = false) }
            showMessage("No se pudo extraer texto de las páginas")
        }
    }

    fun executeSaveAndExport(
        shareAfter: Boolean,
        onSavedToLibrary: (Long, ExportResult) -> Unit
    ) = viewModelScope.launch {
        val state = _exportState.value
        val imagePaths = resolveExportImagePaths(state)
        if (imagePaths.isEmpty()) {
            showMessage("No hay páginas para exportar")
            return@launch
        }

        _exportState.update { it.copy(isExporting = true) }
        try {
            var docId = state.sourceDocumentId
            // Always persist working session into library first so it appears immediately
            if (state.isFromWorkingSession) {
                val session = _workingSession.value
                docId = repository.saveWorkingDocument(
                    existingDocumentId = session.existingDocumentId,
                    title = state.fileName.ifBlank { "Documento escaneado" },
                    folderId = state.folderId,
                    pages = session.pages,
                    extractedTextOverride = state.ocrPreviewText.takeIf { it.isNotBlank() }
                )
                _workingSession.update { it.copy(existingDocumentId = docId) }
            } else if (docId != null) {
                repository.renameDocument(docId, state.fileName)
                repository.moveDocumentToFolder(docId, state.folderId)
                if (state.ocrPreviewText.isNotBlank()) {
                    repository.updateDocumentOcr(docId, state.ocrPreviewText)
                }
            }

            // Ensure OCR text is ready for Word/RTF/TXT formats
            val structured = if (state.format.requiresOcr) {
                val rawText = state.ocrPreviewText.ifBlank {
                    OcrEngine.recognizePages(state.fileName, imagePaths, state.ocrLanguage).toEditablePlainText()
                }
                StructuredOcrDocument.fromEditedText(state.fileName, rawText)
            } else {
                null
            }

            val finalPaths = if (docId != null) {
                repository.getDocumentWithPages(docId)?.orderedPages?.map { it.processedImagePath } ?: imagePaths
            } else {
                imagePaths
            }

            val result = DocumentExportEngine.exportDocument(
                outputDir = repository.exportsDir(),
                fileName = state.fileName,
                format = state.format,
                imagePaths = finalPaths,
                structuredOcr = structured,
                pageSize = state.pageSize,
                quality = state.quality
            )

            // Also ensure a PDF copy is attached to the document for quick share/print
            if (docId != null) {
                val pdfPath = if (state.format == ExportFormat.PDF) {
                    result.primaryFile.absolutePath
                } else {
                    val autoPdf = File(
                        repository.exportsDir(),
                        "${DocumentExportEngine.sanitizeFileName(state.fileName)}_${docId}.pdf"
                    )
                    withContext(Dispatchers.IO) {
                        DocumentExportEngine.generatePdf(finalPaths, autoPdf, state.pageSize, state.quality)
                    }
                    autoPdf.absolutePath
                }
                repository.updateDocumentPdfPath(docId, pdfPath)
            }

            _exportState.update {
                it.copy(
                    sourceDocumentId = docId,
                    isExporting = false,
                    lastResult = result
                )
            }
            refreshStorageUsage()

            if (shareAfter) {
                DocumentExportEngine.shareFiles(
                    context = appContext,
                    files = result.files,
                    mimeType = result.format.mimeType,
                    chooserTitle = "Compartir ${result.primaryFile.name}"
                )
            }

            if (docId != null) {
                onSavedToLibrary(docId, result)
            }
        } catch (e: Exception) {
            _exportState.update { it.copy(isExporting = false) }
            showMessage("Error al exportar: ${e.message ?: "inténtalo de nuevo"}")
        }
    }

    fun saveLastExportToUri(uri: Uri) = viewModelScope.launch {
        val file = _exportState.value.lastResult?.primaryFile ?: return@launch
        val ok = withContext(Dispatchers.IO) {
            DocumentExportEngine.copyFileToUri(appContext, file, uri)
        }
        showMessage(if (ok) "Archivo guardado correctamente" else "No se pudo guardar el archivo")
    }

    fun quickShareDocumentAsPdf(documentId: Long) = viewModelScope.launch {
        val dwp = repository.getDocumentWithPages(documentId) ?: return@launch
        val prefs = preferences.value
        val existing = dwp.document.exportedPdfPath.takeIf { it.isNotBlank() }?.let(::File)
        val pdfFile = if (existing != null && existing.exists()) {
            existing
        } else {
            val out = File(
                repository.exportsDir(),
                "${DocumentExportEngine.sanitizeFileName(dwp.document.title)}_${documentId}.pdf"
            )
            withContext(Dispatchers.IO) {
                DocumentExportEngine.generatePdf(
                    dwp.orderedPages.map { it.processedImagePath },
                    out,
                    prefs.defaultPageSize,
                    prefs.defaultQuality
                )
            }
            repository.updateDocumentPdfPath(documentId, out.absolutePath)
            out
        }
        DocumentExportEngine.shareFiles(
            context = appContext,
            files = listOf(pdfFile),
            mimeType = ExportFormat.PDF.mimeType,
            chooserTitle = "Compartir ${dwp.document.title}.pdf"
        )
    }

    fun printSavedDocument(documentId: Long) = viewModelScope.launch {
        val dwp = repository.getDocumentWithPages(documentId) ?: return@launch
        val paths = dwp.orderedPages.map { it.processedImagePath }
        if (paths.isEmpty()) return@launch
        DocumentExportEngine.printDocument(
            context = appContext,
            jobName = dwp.document.title,
            imagePaths = paths,
            pageSize = preferences.value.defaultPageSize
        )
    }

    private suspend fun resolveExportImagePaths(state: ExportUiState): List<String> {
        return if (state.isFromWorkingSession) {
            _workingSession.value.pages.map { it.processedImagePath }
        } else {
            state.sourceDocumentId?.let { repository.getDocumentWithPages(it) }
                ?.orderedPages
                ?.map { it.processedImagePath }
                .orEmpty()
        }
    }

    // --- OCR Screen Actions ---
    fun startOcrForDocument(documentId: Long) = viewModelScope.launch {
        val dwp = repository.getDocumentWithPages(documentId) ?: return@launch
        val lang = preferences.value.defaultOcrLanguage
        _ocrState.value = OcrUiState(
            documentId = dwp.document.id,
            documentTitle = dwp.document.title,
            language = lang,
            isRunning = true,
            editableText = dwp.document.extractedText
        )
        runOcrInternal(dwp, lang)
    }

    fun rerunOcrWithLanguage(language: OcrLanguage) = viewModelScope.launch {
        val docId = _ocrState.value.documentId ?: return@launch
        val dwp = repository.getDocumentWithPages(docId) ?: return@launch
        _ocrState.update { it.copy(language = language, isRunning = true, error = null) }
        runOcrInternal(dwp, language)
    }

    private suspend fun runOcrInternal(dwp: DocumentWithPages, language: OcrLanguage) {
        try {
            val paths = dwp.orderedPages.map { it.processedImagePath }
            val structured = OcrEngine.recognizePages(dwp.document.title, paths, language)
            val editable = structured.toEditablePlainText()
            val perPage = dwp.orderedPages.mapIndexedNotNull { idx, page ->
                structured.pages.getOrNull(idx)?.rawText?.let { page.id to it }
            }.toMap()
            repository.updateDocumentOcr(dwp.document.id, editable, perPage)
            _ocrState.update {
                it.copy(
                    isRunning = false,
                    editableText = editable,
                    structuredDoc = structured,
                    error = if (editable.isBlank()) "No se detectó texto legible en este documento." else null
                )
            }
        } catch (e: Exception) {
            _ocrState.update {
                it.copy(isRunning = false, error = "Error OCR: ${e.message ?: "desconocido"}")
            }
        }
    }

    fun updateOcrEditableText(text: String) {
        _ocrState.update { it.copy(editableText = text) }
        val docId = _ocrState.value.documentId ?: return
        viewModelScope.launch {
            repository.updateDocumentOcr(docId, text)
        }
    }

    fun updateOcrSearchQuery(query: String) {
        _ocrState.update { it.copy(searchQuery = query) }
    }

    fun exportOcrDirect(format: ExportFormat) = viewModelScope.launch {
        val state = _ocrState.value
        val structured = StructuredOcrDocument.fromEditedText(
            state.documentTitle.ifBlank { "Texto OCR" },
            state.editableText
        )
        val result = DocumentExportEngine.exportDocument(
            outputDir = repository.exportsDir(),
            fileName = state.documentTitle.ifBlank { "Texto_OCR" },
            format = format,
            imagePaths = emptyList(),
            structuredOcr = structured,
            pageSize = preferences.value.defaultPageSize,
            quality = preferences.value.defaultQuality
        )
        showMessage("Exportado como ${result.primaryFile.name}")
        DocumentExportEngine.shareFiles(
            context = appContext,
            files = result.files,
            mimeType = format.mimeType,
            chooserTitle = "Compartir ${result.primaryFile.name}"
        )
    }

    // --- PDF Tools ---
    fun setPdfToolMode(mode: PdfToolMode) {
        _pdfToolState.value = PdfToolUiState(mode = mode)
    }

    fun executeMergeDocuments(docIds: List<Long>, outputTitle: String, onCreated: (Long) -> Unit) =
        viewModelScope.launch {
            if (docIds.size < 2) {
                showMessage("Selecciona al menos 2 documentos para combinar")
                return@launch
            }
            _pdfToolState.update { it.copy(isRunning = true) }
            val loaded = docIds.mapNotNull { repository.getDocumentWithPages(it) }
            val mergedPages = PdfToolsEngine.mergeDocuments(loaded, repository.workingDir())
            val title = outputTitle.ifBlank { "PDF Combinado" }
            val newDocId = repository.saveWorkingDocument(
                existingDocumentId = null,
                title = title,
                folderId = _selectedFolderId.value,
                pages = mergedPages
            )
            val prefs = preferences.value
            val dwp = repository.getDocumentWithPages(newDocId)
            if (dwp != null) {
                val pdfOut = File(
                    repository.exportsDir(),
                    "${DocumentExportEngine.sanitizeFileName(title)}_${newDocId}.pdf"
                )
                withContext(Dispatchers.IO) {
                    DocumentExportEngine.generatePdf(
                        dwp.orderedPages.map { it.processedImagePath },
                        pdfOut,
                        prefs.defaultPageSize,
                        prefs.defaultQuality
                    )
                }
                repository.updateDocumentPdfPath(newDocId, pdfOut.absolutePath)
                _pdfToolState.update { it.copy(isRunning = false, lastGeneratedFile = pdfOut) }
            } else {
                _pdfToolState.update { it.copy(isRunning = false) }
            }
            refreshStorageUsage()
            showMessage("Documentos combinados en \"$title\" (${mergedPages.size} pág.)")
            onCreated(newDocId)
        }

    fun executeSplitDocument(
        sourceDocId: Long,
        selectedZeroBasedPages: Set<Int>,
        outputTitle: String,
        onCreated: (Long) -> Unit
    ) = viewModelScope.launch {
        if (selectedZeroBasedPages.isEmpty()) {
            showMessage("Selecciona al menos una página para extraer")
            return@launch
        }
        _pdfToolState.update { it.copy(isRunning = true) }
        val source = repository.getDocumentWithPages(sourceDocId) ?: run {
            _pdfToolState.update { it.copy(isRunning = false) }
            return@launch
        }
        val splitPages = PdfToolsEngine.splitPages(source, selectedZeroBasedPages, repository.workingDir())
        val title = outputTitle.ifBlank { "${source.document.title} (Parte)" }
        val newDocId = repository.saveWorkingDocument(
            existingDocumentId = null,
            title = title,
            folderId = source.document.folderId,
            pages = splitPages
        )
        val prefs = preferences.value
        val dwp = repository.getDocumentWithPages(newDocId)
        if (dwp != null) {
            val pdfOut = File(
                repository.exportsDir(),
                "${DocumentExportEngine.sanitizeFileName(title)}_${newDocId}.pdf"
            )
            withContext(Dispatchers.IO) {
                DocumentExportEngine.generatePdf(
                    dwp.orderedPages.map { it.processedImagePath },
                    pdfOut,
                    prefs.defaultPageSize,
                    prefs.defaultQuality
                )
            }
            repository.updateDocumentPdfPath(newDocId, pdfOut.absolutePath)
            _pdfToolState.update { it.copy(isRunning = false, lastGeneratedFile = pdfOut) }
        } else {
            _pdfToolState.update { it.copy(isRunning = false) }
        }
        refreshStorageUsage()
        showMessage("PDF dividido: \"$title\" (${splitPages.size} pág.)")
        onCreated(newDocId)
    }

    fun executeCompressDocument(sourceDocId: Long, quality: ExportQuality) = viewModelScope.launch {
        val source = repository.getDocumentWithPages(sourceDocId) ?: return@launch
        _pdfToolState.update { it.copy(isRunning = true, compressionReport = null) }
        val report = PdfToolsEngine.compressDocumentPdf(
            source = source,
            exportsDir = repository.exportsDir(),
            pageSize = preferences.value.defaultPageSize,
            targetQuality = quality
        )
        repository.updateDocumentPdfPath(sourceDocId, report.outputFile.absolutePath)
        refreshStorageUsage()
        _pdfToolState.update {
            it.copy(
                isRunning = false,
                compressionReport = report,
                lastGeneratedFile = report.outputFile
            )
        }
        showMessage("PDF comprimido a ${formatSizeShort(report.compressedBytes)}")
    }

    fun executeResizeDocument(sourceDocId: Long, pageSize: PageSizeOption) = viewModelScope.launch {
        val source = repository.getDocumentWithPages(sourceDocId) ?: return@launch
        _pdfToolState.update { it.copy(isRunning = true) }
        val out = PdfToolsEngine.resizeDocumentPdf(
            source = source,
            exportsDir = repository.exportsDir(),
            newPageSize = pageSize,
            quality = preferences.value.defaultQuality
        )
        repository.updateDocumentPdfPath(sourceDocId, out.absolutePath)
        refreshStorageUsage()
        _pdfToolState.update { it.copy(isRunning = false, lastGeneratedFile = out) }
        showMessage("Tamaño cambiado a ${pageSize.label}")
    }

    fun shareFileDirectly(file: File, mimeType: String = "application/pdf") {
        DocumentExportEngine.shareFiles(appContext, listOf(file), mimeType, "Compartir ${file.name}")
    }

    private fun formatSizeShort(bytes: Long): String {
        return when {
            bytes >= 1_048_576L -> String.format(Locale.getDefault(), "%.2f MB", bytes / 1_048_576.0)
            bytes >= 1024L -> String.format(Locale.getDefault(), "%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}
