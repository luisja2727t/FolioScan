package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.model.ExportFormat
import com.example.ui.screens.CameraScannerScreen
import com.example.ui.screens.DocumentDetailScreen
import com.example.ui.screens.DocumentsScreen
import com.example.ui.screens.ExportScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.OcrScreen
import com.example.ui.screens.PageEditorScreen
import com.example.ui.screens.PdfToolsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.FolioScanTheme
import com.example.ui.viewmodel.ScannerViewModel

object Routes {
    const val HOME = "home"
    const val DOCUMENTS = "documents"
    const val TOOLS = "tools"
    const val SETTINGS = "settings"
    const val SCANNER = "scanner"
    const val EDITOR = "editor"
    const val DETAIL = "detail"
    const val EXPORT = "export"
    const val OCR = "ocr"
    const val PDF_TOOL = "pdf_tool"
}

private data class TopLevelNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val TOP_LEVEL_ITEMS = listOf(
    TopLevelNavItem(Routes.HOME, "Inicio", Icons.Filled.Home, Icons.Outlined.Home),
    TopLevelNavItem(Routes.DOCUMENTS, "Documentos", Icons.Filled.FolderCopy, Icons.Outlined.FolderCopy),
    TopLevelNavItem(Routes.TOOLS, "Herramientas", Icons.Filled.Build, Icons.Outlined.Build),
    TopLevelNavItem(Routes.SETTINGS, "Ajustes", Icons.Filled.Settings, Icons.Outlined.Settings)
)

@Composable
fun FolioScanApp(
    viewModel: ScannerViewModel = viewModel()
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val allDocuments by viewModel.allDocuments.collectAsStateWithLifecycle()
    val filteredDocuments by viewModel.filteredDocuments.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFolderId by viewModel.selectedFolderId.collectAsStateWithLifecycle()
    val favoritesOnly by viewModel.favoritesOnly.collectAsStateWithLifecycle()
    val workingSession by viewModel.workingSession.collectAsStateWithLifecycle()
    val activeDocument by viewModel.activeDocument.collectAsStateWithLifecycle()
    val ocrState by viewModel.ocrState.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val pdfToolState by viewModel.pdfToolState.collectAsStateWithLifecycle()
    val storageUsageBytes by viewModel.storageUsageBytes.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    // Track whether gallery import appends to existing working session or starts fresh
    var appendGalleryToSession by remember { mutableStateOf(false) }
    var importFileTriggersOcr by remember { mutableStateOf(false) }

    // Zero-permission Android Photo Picker (Google Play Policy compliant)
    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importGalleryImages(uris, appendToCurrentSession = appendGalleryToSession) {
                if (navController.currentDestination?.route != Routes.EDITOR) {
                    navController.navigate(Routes.EDITOR)
                }
            }
        }
    }

    // Zero-permission Storage Access Framework file importer (PDF, DOCX, DOC, RTF, TXT, JPG, PNG)
    val fileImporterLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val triggerOcr = importFileTriggersOcr
            importFileTriggersOcr = false
            viewModel.importExternalFile(
                uri = uri,
                openInEditor = false,
                onDocumentCreated = { newDocId ->
                    if (triggerOcr) {
                        viewModel.startOcrForDocument(newDocId)
                        navController.navigate(Routes.OCR)
                    } else {
                        viewModel.openDocument(newDocId)
                        navController.navigate(Routes.DETAIL)
                    }
                }
            )
        }
    }

    fun launchGalleryImport(append: Boolean) {
        appendGalleryToSession = append
        galleryPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    fun launchDocumentImport(pdfOnlyForOcr: Boolean = false) {
        importFileTriggersOcr = pdfOnlyForOcr
        val mimes = if (pdfOnlyForOcr) {
            arrayOf("application/pdf")
        } else {
            arrayOf(
                "application/pdf",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/msword",
                "application/rtf",
                "text/rtf",
                "text/plain",
                "image/jpeg",
                "image/png"
            )
        }
        fileImporterLauncher.launch(mimes)
    }

    FolioScanTheme(themeMode = preferences.themeMode) {
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route ?: Routes.HOME
        val showPrimaryNav = currentRoute in setOf(Routes.HOME, Routes.DOCUMENTS, Routes.TOOLS, Routes.SETTINGS)

        fun navigateTopLevel(route: String) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = if (showPrimaryNav) WindowInsets.safeDrawing else WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (showPrimaryNav && !useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            TOP_LEVEL_ITEMS.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    },
                                    label = { Text(item.label) },
                                    modifier = Modifier.testTag("nav_tab_${item.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (showPrimaryNav && useNavRail) {
                        NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                            TOP_LEVEL_ITEMS.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    },
                                    label = { Text(item.label) },
                                    modifier = Modifier.testTag("nav_rail_${item.route}")
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = Routes.HOME,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(Routes.HOME) {
                            HomeScreen(
                                documents = allDocuments,
                                folders = folders,
                                searchQuery = searchQuery,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onScanClick = {
                                    viewModel.startNewScanSession()
                                    navController.navigate(Routes.SCANNER)
                                },
                                onImportGalleryClick = { launchGalleryImport(append = false) },
                                onImportFileClick = { launchDocumentImport(pdfOnlyForOcr = false) },
                                onOpenSettings = { navigateTopLevel(Routes.SETTINGS) },
                                onSeeAllDocuments = {
                                    viewModel.selectFolderFilter(null)
                                    viewModel.setFavoritesOnly(false)
                                    navigateTopLevel(Routes.DOCUMENTS)
                                },
                                onOpenFavorites = {
                                    viewModel.selectFolderFilter(null)
                                    viewModel.setFavoritesOnly(true)
                                    navigateTopLevel(Routes.DOCUMENTS)
                                },
                                onOpenFolder = { folderId ->
                                    viewModel.setFavoritesOnly(false)
                                    viewModel.selectFolderFilter(folderId)
                                    navigateTopLevel(Routes.DOCUMENTS)
                                },
                                onCreateFolder = viewModel::createFolder,
                                onOpenDocument = { id ->
                                    viewModel.openDocument(id)
                                    navController.navigate(Routes.DETAIL)
                                },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onRenameDocument = viewModel::renameDocument,
                                onMoveDocument = viewModel::moveDocumentToFolder,
                                onExportDocument = { id ->
                                    viewModel.prepareExportFromSavedDocument(id)
                                    navController.navigate(Routes.EXPORT)
                                },
                                onOcrDocument = { id ->
                                    viewModel.startOcrForDocument(id)
                                    navController.navigate(Routes.OCR)
                                },
                                onShareDocument = viewModel::quickShareDocumentAsPdf,
                                onPrintDocument = viewModel::printSavedDocument,
                                onDeleteDocument = viewModel::deleteDocument
                            )
                        }

                        composable(Routes.DOCUMENTS) {
                            DocumentsScreen(
                                documents = filteredDocuments,
                                folders = folders,
                                searchQuery = searchQuery,
                                selectedFolderId = selectedFolderId,
                                favoritesOnly = favoritesOnly,
                                sortOrder = preferences.sortOrder,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onSelectFolder = viewModel::selectFolderFilter,
                                onToggleFavoritesOnly = viewModel::setFavoritesOnly,
                                onChangeSortOrder = viewModel::setSortOrder,
                                onCreateFolder = viewModel::createFolder,
                                onDeleteFolder = viewModel::deleteFolder,
                                onScanClick = {
                                    viewModel.startNewScanSession()
                                    navController.navigate(Routes.SCANNER)
                                },
                                onOpenDocument = { id ->
                                    viewModel.openDocument(id)
                                    navController.navigate(Routes.DETAIL)
                                },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onRenameDocument = viewModel::renameDocument,
                                onMoveDocument = viewModel::moveDocumentToFolder,
                                onExportDocument = { id ->
                                    viewModel.prepareExportFromSavedDocument(id)
                                    navController.navigate(Routes.EXPORT)
                                },
                                onOcrDocument = { id ->
                                    viewModel.startOcrForDocument(id)
                                    navController.navigate(Routes.OCR)
                                },
                                onShareDocument = viewModel::quickShareDocumentAsPdf,
                                onPrintDocument = viewModel::printSavedDocument,
                                onDeleteDocument = viewModel::deleteDocument
                            )
                        }

                        composable(Routes.TOOLS) {
                            ToolsScreen(
                                documents = allDocuments,
                                onScanDocument = {
                                    viewModel.startNewScanSession()
                                    navController.navigate(Routes.SCANNER)
                                },
                                onImagesToPdf = { launchGalleryImport(append = false) },
                                onImportDocumentFile = { launchDocumentImport(pdfOnlyForOcr = false) },
                                onExtractTextFromPdfImport = { launchDocumentImport(pdfOnlyForOcr = true) },
                                onOpenPdfTool = { mode ->
                                    viewModel.setPdfToolMode(mode)
                                    navController.navigate(Routes.PDF_TOOL)
                                },
                                onRunOcrOnDocument = { id ->
                                    viewModel.startOcrForDocument(id)
                                    navController.navigate(Routes.OCR)
                                },
                                onExportDocumentToWord = { id ->
                                    viewModel.prepareExportFromSavedDocument(id, ExportFormat.DOCX)
                                    navController.navigate(Routes.EXPORT)
                                },
                                onPrintDocument = viewModel::printSavedDocument,
                                onNotifyEmptyLibrary = {
                                    viewModel.showMessage("Primero escanea o importa un documento")
                                }
                            )
                        }

                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                preferences = preferences,
                                storageUsageBytes = storageUsageBytes,
                                onThemeModeChange = viewModel::setThemeMode,
                                onAutoDetectChange = viewModel::setAutoDetectEdges,
                                onAutoCaptureChange = viewModel::setAutoCapture,
                                onDefaultFilterChange = viewModel::setDefaultFilter,
                                onDefaultPageSizeChange = viewModel::setDefaultPageSize,
                                onDefaultQualityChange = viewModel::setDefaultQuality,
                                onDefaultOcrLanguageChange = viewModel::setDefaultOcrLanguage,
                                onClearCache = viewModel::clearCache
                            )
                        }

                        composable(Routes.SCANNER) {
                            CameraScannerScreen(
                                workingPages = workingSession.pages,
                                isBusy = workingSession.isBusy,
                                isRetaking = workingSession.retakePageId != null,
                                initialAutoDetect = preferences.autoDetectEdges,
                                initialAutoCapture = preferences.autoCapture,
                                onToggleAutoDetect = viewModel::setAutoDetectEdges,
                                onToggleAutoCapture = viewModel::setAutoCapture,
                                onPhotoCaptured = { file, quad, useAutoEdges ->
                                    val wasRetaking = workingSession.retakePageId != null
                                    val editorBehind = navController.previousBackStackEntry?.destination?.route == Routes.EDITOR
                                    viewModel.addCapturedPhotoFile(file, quad, useAutoEdges) { openEditorNow ->
                                        if (wasRetaking || (openEditorNow && editorBehind)) {
                                            navController.popBackStack()
                                        } else if (openEditorNow) {
                                            navController.navigate(Routes.EDITOR) {
                                                popUpTo(Routes.SCANNER) { inclusive = true }
                                            }
                                        }
                                    }
                                },
                                onPickFromGallery = { launchGalleryImport(append = true) },
                                onFinishScanning = {
                                    navController.navigate(Routes.EDITOR) {
                                        popUpTo(Routes.SCANNER) { inclusive = true }
                                    }
                                },
                                onClose = {
                                    viewModel.setRetakeTarget(null)
                                    navController.popBackStack()
                                }
                            )
                        }

                        composable(Routes.EDITOR) {
                            PageEditorScreen(
                                session = workingSession,
                                onRenameDocument = viewModel::updateWorkingSessionTitle,
                                onSelectPage = viewModel::selectWorkingPage,
                                onUpdateQuad = { quad -> viewModel.updateCurrentPageEdits(quad = quad) },
                                onSelectFilter = { filter -> viewModel.updateCurrentPageEdits(filter = filter) },
                                onApplyFilterToAll = viewModel::applyFilterToAllWorkingPages,
                                onRotate90 = { delta -> viewModel.updateCurrentPageEdits(rotation90Delta = delta) },
                                onUpdateAdjustments = { b, c, rot ->
                                    viewModel.updateCurrentPageEdits(brightness = b, contrast = c, freeRotation = rot)
                                },
                                onDuplicatePage = viewModel::duplicateCurrentWorkingPage,
                                onDeletePage = viewModel::deleteWorkingPage,
                                onMovePage = viewModel::moveWorkingPage,
                                onAddPageFromCamera = {
                                    viewModel.setRetakeTarget(null)
                                    navController.navigate(Routes.SCANNER)
                                },
                                onAddPageFromGallery = { launchGalleryImport(append = true) },
                                onRetakePage = { pageId ->
                                    viewModel.setRetakeTarget(pageId)
                                    navController.navigate(Routes.SCANNER)
                                },
                                onSaveAndExport = {
                                    viewModel.prepareExportFromWorkingSession(ExportFormat.PDF)
                                    navController.navigate(Routes.EXPORT)
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.DETAIL) {
                            DocumentDetailScreen(
                                documentWithPages = activeDocument,
                                folders = folders,
                                onBack = { navController.popBackStack() },
                                onEditPages = { docId ->
                                    viewModel.loadExistingDocumentIntoEditor(docId) {
                                        navController.navigate(Routes.EDITOR)
                                    }
                                },
                                onExport = { docId ->
                                    viewModel.prepareExportFromSavedDocument(docId)
                                    navController.navigate(Routes.EXPORT)
                                },
                                onOcr = { docId ->
                                    viewModel.startOcrForDocument(docId)
                                    navController.navigate(Routes.OCR)
                                },
                                onSharePdf = viewModel::quickShareDocumentAsPdf,
                                onPrint = viewModel::printSavedDocument,
                                onToggleFavorite = {
                                    activeDocument?.document?.let { viewModel.toggleFavorite(it) }
                                },
                                onRename = { newTitle ->
                                    activeDocument?.document?.let { viewModel.renameDocument(it.id, newTitle) }
                                },
                                onMoveFolder = { fId ->
                                    activeDocument?.document?.let { viewModel.moveDocumentToFolder(it.id, fId) }
                                },
                                onDeleteDocument = {
                                    activeDocument?.document?.let { viewModel.deleteDocument(it.id) }
                                    navController.popBackStack()
                                }
                            )
                        }

                        composable(Routes.EXPORT) {
                            ExportScreen(
                                state = exportState,
                                folders = folders,
                                onFileNameChange = viewModel::updateExportFileName,
                                onFolderChange = viewModel::updateExportFolder,
                                onFormatChange = viewModel::updateExportFormat,
                                onPageSizeChange = viewModel::updateExportPageSize,
                                onQualityChange = viewModel::updateExportQuality,
                                onOcrLanguageChange = viewModel::updateExportOcrLanguage,
                                onOcrTextChange = viewModel::updateExportOcrText,
                                onReRunOcr = viewModel::prepareOcrForExport,
                                onSaveAndExport = { shareAfter ->
                                    viewModel.executeSaveAndExport(shareAfter) { docId, res ->
                                        viewModel.openDocument(docId)
                                        viewModel.showMessage("Guardado en biblioteca · ${res.primaryFile.name}")
                                    }
                                },
                                onSaveToDeviceUri = viewModel::saveLastExportToUri,
                                onDoneGoLibrary = {
                                    navController.navigate(Routes.DOCUMENTS) {
                                        popUpTo(Routes.HOME) { inclusive = false }
                                        launchSingleTop = true
                                    }
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.OCR) {
                            OcrScreen(
                                state = ocrState,
                                onLanguageSelected = viewModel::rerunOcrWithLanguage,
                                onTextChanged = viewModel::updateOcrEditableText,
                                onSearchQueryChange = viewModel::updateOcrSearchQuery,
                                onExportFormat = viewModel::exportOcrDirect,
                                onCopyFeedback = viewModel::showMessage,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.PDF_TOOL) {
                            PdfToolsScreen(
                                toolState = pdfToolState,
                                documents = allDocuments,
                                loadDocumentPages = { id -> viewModel.repository.getDocumentWithPages(id) },
                                onMergeDocuments = { ids, title ->
                                    viewModel.executeMergeDocuments(ids, title) { newId ->
                                        viewModel.openDocument(newId)
                                        navController.navigate(Routes.DETAIL) {
                                            popUpTo(Routes.PDF_TOOL) { inclusive = true }
                                        }
                                    }
                                },
                                onSplitDocument = { sourceId, indices, title ->
                                    viewModel.executeSplitDocument(sourceId, indices, title) { newId ->
                                        viewModel.openDocument(newId)
                                        navController.navigate(Routes.DETAIL) {
                                            popUpTo(Routes.PDF_TOOL) { inclusive = true }
                                        }
                                    }
                                },
                                onReorderPages = viewModel::reorderSavedDocumentPages,
                                onDeletePage = viewModel::deletePageFromSavedDocument,
                                onCompressDocument = viewModel::executeCompressDocument,
                                onResizeDocument = viewModel::executeResizeDocument,
                                onShareGeneratedPdf = { file -> viewModel.shareFileDirectly(file, "application/pdf") },
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}
