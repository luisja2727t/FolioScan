package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Filter
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.engine.EdgeDetectionEngine
import com.example.engine.ImageProcessingEngine
import com.example.model.DocumentQuad
import com.example.model.NormalizedPoint
import com.example.model.ScanFilter
import com.example.ui.components.RenameDocumentDialog
import com.example.ui.theme.CobaltPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.viewmodel.WorkingSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class EditorTab(val label: String) {
    FILTERS("Filtros"),
    CROP("Recortar"),
    ADJUST("Ajustes"),
    PAGES("Páginas")
}

@Composable
fun PageEditorScreen(
    session: WorkingSessionState,
    onRenameDocument: (String) -> Unit,
    onSelectPage: (Int) -> Unit,
    onUpdateQuad: (DocumentQuad) -> Unit,
    onSelectFilter: (ScanFilter) -> Unit,
    onApplyFilterToAll: (ScanFilter) -> Unit,
    onRotate90: (Int) -> Unit,
    onUpdateAdjustments: (brightness: Float, contrast: Float, freeRotation: Float) -> Unit,
    onDuplicatePage: () -> Unit,
    onDeletePage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onAddPageFromCamera: () -> Unit,
    onAddPageFromGallery: () -> Unit,
    onRetakePage: (String) -> Unit,
    onSaveAndExport: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeTab by remember(session.openCropFirst) {
        mutableStateOf(if (session.openCropFirst) EditorTab.CROP else EditorTab.FILTERS)
    }
    var compareOriginal by remember { mutableStateOf(false) }
    var fullScreenPreview by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }

    val currentPage = session.pages.getOrNull(session.selectedPageIndex)

    if (currentPage == null) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("No hay páginas en esta sesión", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onAddPageFromCamera) { Text("Escanear página") }
                    OutlinedButton(onClick = onBack) { Text("Volver") }
                }
            }
        }
        return
    }

    // HorizontalPager synced bidirectionally with session.selectedPageIndex so adjacent pages peek in!
    val pagerState = rememberPagerState(
        initialPage = session.selectedPageIndex.coerceIn(0, session.pages.lastIndex),
        pageCount = { session.pages.size }
    )

    // Pager -> ViewModel selection sync
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { pageIdx ->
                if (pageIdx != session.selectedPageIndex && pageIdx in session.pages.indices) {
                    compareOriginal = false
                    onSelectPage(pageIdx)
                }
            }
    }

    // ViewModel selection -> Pager sync (when user taps thumbnail in Páginas tab, duplicates, deletes, or uses < >)
    LaunchedEffect(session.selectedPageIndex, session.pages.size) {
        val target = session.selectedPageIndex.coerceIn(0, session.pages.lastIndex.coerceAtLeast(0))
        if (pagerState.currentPage != target && target < session.pages.size) {
            pagerState.animateScrollToPage(target)
        }
    }

    var draftQuad by remember(currentPage.id, currentPage.quad) { mutableStateOf(currentPage.quad) }
    var draftBrightness by remember(currentPage.id, currentPage.brightness) { mutableFloatStateOf(currentPage.brightness) }
    var draftContrast by remember(currentPage.id, currentPage.contrast) { mutableFloatStateOf(currentPage.contrast) }
    var draftFreeRotation by remember(currentPage.id, currentPage.freeRotation) { mutableFloatStateOf(currentPage.freeRotation) }

    // Render cropped miniature previews for all 8 filters
    val filterPreviews = remember(currentPage.id) { mutableStateMapOf<ScanFilter, Bitmap>() }
    LaunchedEffect(
        currentPage.id,
        currentPage.originalImagePath,
        currentPage.quad,
        currentPage.rotation90,
        currentPage.freeRotation
    ) {
        filterPreviews.clear()
        ScanFilter.entries.forEach { filter ->
            val bmp = ImageProcessingEngine.renderFilterPreview(
                originalPath = currentPage.originalImagePath,
                quad = currentPage.quad,
                rotation90 = currentPage.rotation90,
                freeRotation = currentPage.freeRotation,
                filter = filter,
                maxSize = 150
            )
            if (bmp != null) {
                filterPreviews[filter] = bmp
            }
        }
    }

    val currentPreviewRequest = remember(
        currentPage.processedImagePath,
        currentPage.originalImagePath,
        currentPage.version,
        compareOriginal
    ) {
        val targetPath = if (compareOriginal) currentPage.originalImagePath else currentPage.processedImagePath
        val key = "${targetPath}_v${currentPage.version}_orig$compareOriginal"
        ImageRequest.Builder(context)
            .data(File(targetPath))
            .memoryCacheKey(key)
            .diskCacheKey(key)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E141C))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top App Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("editor_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = Color.White)
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showRenameDialog = true }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = session.title.ifBlank { "Editor de páginas" },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Página ${session.selectedPageIndex + 1} de ${session.pages.size} · ${currentPage.filter.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { showRenameDialog = true },
                    modifier = Modifier.testTag("editor_rename_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Cambiar nombre",
                        tint = Color.White
                    )
                }

                Button(
                    onClick = onSaveAndExport,
                    enabled = !session.isBusy,
                    modifier = Modifier.testTag("editor_save_export_btn")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Guardar")
                }
            }

            // Main Live Peeking HorizontalPager / Precision Crop Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                if (activeTab == EditorTab.CROP) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        InteractiveQuadCropView(
                            imagePath = currentPage.originalImagePath,
                            quad = draftQuad,
                            onQuadChange = { draftQuad = it }
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Peeking HorizontalPager so adjacent pages are visibly peeking on left/right edges!
                        val horizontalPeek = if (session.pages.size > 1) 28.dp else 14.dp
                        HorizontalPager(
                            state = pagerState,
                            contentPadding = PaddingValues(horizontal = horizontalPeek),
                            pageSpacing = 12.dp,
                            beyondViewportPageCount = 1,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("editor_pages_pager")
                        ) { pageIdx ->
                            val page = session.pages[pageIdx]
                            val isCurrent = pageIdx == pagerState.currentPage
                            val pageReq = remember(
                                page.processedImagePath,
                                page.originalImagePath,
                                page.version,
                                compareOriginal,
                                isCurrent
                            ) {
                                val path = if (isCurrent && compareOriginal) page.originalImagePath else page.processedImagePath
                                val k = "${path}_v${page.version}_cmp${isCurrent && compareOriginal}"
                                ImageRequest.Builder(context)
                                    .data(File(path))
                                    .memoryCacheKey(k)
                                    .diskCacheKey(k)
                                    .crossfade(false)
                                    .build()
                            }

                            val pageOffset = abs(
                                (pagerState.currentPage - pageIdx) + pagerState.currentPageOffsetFraction
                            ).coerceIn(0f, 1f)
                            val cardScale = 1f - pageOffset * 0.055f
                            val cardAlpha = 1f - pageOffset * 0.35f

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = cardScale
                                        scaleY = cardScale
                                        alpha = cardAlpha
                                    }
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF141D29))
                                    .border(
                                        width = if (isCurrent) 1.dp else 0.5.dp,
                                        color = if (isCurrent) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        if (isCurrent) {
                                            fullScreenPreview = true
                                        } else {
                                            scope.launch { pagerState.animateScrollToPage(pageIdx) }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncImage(
                                    model = pageReq,
                                    contentDescription = "Vista preliminar página ${pageIdx + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(6.dp)
                                )

                                // Top-right Fullscreen icon on active page
                                if (isCurrent) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.58f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(10.dp)
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .clickable { fullScreenPreview = true }
                                            .testTag("editor_fullscreen_preview_btn")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Filled.Fullscreen,
                                                contentDescription = "Ampliar vista preliminar",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                // Subtle bottom-left badge on peeking / active card
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.Black.copy(alpha = 0.56f),
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = if (isCurrent && compareOriginal) {
                                            "Original"
                                        } else {
                                            "Pág. ${pageIdx + 1} · ${page.filter.label}"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.92f),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // Compact CamScanner-style Quick Controls Bar directly below preview: [< 1/3 >] + [Comparar]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Spacer to visually center the page pill when needed
                            Spacer(modifier = Modifier.width(4.dp))

                            // Quick Page Switcher Pill (<  1 / N  >)
                            Surface(
                                shape = RoundedCornerShape(99.dp),
                                color = Color(0xFF1B2636),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier.testTag("editor_page_switcher_pill")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    IconButton(
                                        enabled = session.selectedPageIndex > 0,
                                        onClick = {
                                            val prev = (session.selectedPageIndex - 1).coerceAtLeast(0)
                                            scope.launch { pagerState.animateScrollToPage(prev) }
                                        },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .testTag("editor_prev_page_btn")
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                            contentDescription = "Página anterior",
                                            tint = if (session.selectedPageIndex > 0) Color.White else Color.White.copy(alpha = 0.3f)
                                        )
                                    }

                                    Text(
                                        text = "${session.selectedPageIndex + 1} / ${session.pages.size}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    )

                                    IconButton(
                                        enabled = session.selectedPageIndex < session.pages.lastIndex,
                                        onClick = {
                                            val next = (session.selectedPageIndex + 1).coerceAtMost(session.pages.lastIndex)
                                            scope.launch { pagerState.animateScrollToPage(next) }
                                        },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .testTag("editor_next_page_btn")
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = "Página siguiente",
                                            tint = if (session.selectedPageIndex < session.pages.lastIndex) Color.White else Color.White.copy(alpha = 0.3f)
                                        )
                                    }
                                }
                            }

                            // Compare Original Pill
                            Surface(
                                shape = RoundedCornerShape(99.dp),
                                color = if (compareOriginal) CobaltPrimary else Color(0xFF1B2636),
                                border = BorderStroke(
                                    1.dp,
                                    if (compareOriginal) CyanTertiary else Color.White.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .clickable { compareOriginal = !compareOriginal }
                                    .testTag("editor_compare_original_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Filled.Compare, null, tint = Color.White, modifier = Modifier.size(15.dp))
                                    Text(
                                        text = if (compareOriginal) "Original" else "Comparar",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                if (session.isBusy) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.Black.copy(alpha = 0.78f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = CyanTertiary,
                                strokeWidth = 2.5.dp
                            )
                            Text("Procesando documento…", color = Color.White, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // Bottom Tool Panel
            Surface(
                color = Color(0xFF151E2B),
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (activeTab) {
                        EditorTab.FILTERS -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Modo de escaneo",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White
                                    )
                                    if (session.pages.size > 1) {
                                        TextButton(
                                            onClick = { onApplyFilterToAll(currentPage.filter) },
                                            modifier = Modifier.testTag("editor_apply_filter_all_btn")
                                        ) {
                                            Text("Aplicar a todas (${session.pages.size})", color = CyanTertiary)
                                        }
                                    }
                                }

                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(ScanFilter.entries) { filter ->
                                        val selected = currentPage.filter == filter
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .width(74.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    compareOriginal = false
                                                    onSelectFilter(filter)
                                                }
                                                .testTag("editor_filter_${filter.key}")
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 68.dp, height = 78.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color(0xFF223044))
                                                    .border(
                                                        width = if (selected) 2.5.dp else 1.dp,
                                                        color = if (selected) CyanTertiary else Color.White.copy(alpha = 0.14f),
                                                        shape = RoundedCornerShape(10.dp)
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                val thumb = filterPreviews[filter]
                                                if (thumb != null && !thumb.isRecycled) {
                                                    Image(
                                                        bitmap = thumb.asImageBitmap(),
                                                        contentDescription = filter.label,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = filter.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) CyanTertiary else Color.White.copy(alpha = 0.85f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        EditorTab.CROP -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Arrastra las 4 esquinas azules sobre los bordes de la hoja",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.78f)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                val auto = withContext(Dispatchers.IO) {
                                                    val bmp = ImageProcessingEngine.decodeSampledBitmapFromFile(
                                                        File(currentPage.originalImagePath),
                                                        600
                                                    )
                                                    bmp?.let {
                                                        val res = EdgeDetectionEngine.detectFromBitmap(it)
                                                        it.recycle()
                                                        if (res.detected) res.quad else DocumentQuad()
                                                    } ?: DocumentQuad()
                                                }
                                                draftQuad = auto
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("editor_auto_crop_btn")
                                    ) {
                                        Icon(Icons.Filled.AutoFixHigh, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Auto", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = { draftQuad = DocumentQuad.FULL_FRAME },
                                        modifier = Modifier.weight(0.9f)
                                    ) {
                                        Text("Todo", maxLines = 1)
                                    }
                                    Button(
                                        onClick = {
                                            compareOriginal = false
                                            onUpdateQuad(draftQuad)
                                            activeTab = EditorTab.FILTERS
                                        },
                                        modifier = Modifier
                                            .weight(1.4f)
                                            .testTag("editor_apply_crop_btn")
                                    ) {
                                        Text("Aplicar recorte", maxLines = 1)
                                    }
                                }
                            }
                        }

                        EditorTab.ADJUST -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onRotate90(-90) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("editor_rotate_left_btn")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.RotateLeft, null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("-90°")
                                    }
                                    OutlinedButton(
                                        onClick = { onRotate90(90) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("editor_rotate_right_btn")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.RotateRight, null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("+90°")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            draftBrightness = 0f
                                            draftContrast = 1f
                                            draftFreeRotation = 0f
                                            onUpdateAdjustments(0f, 1f, 0f)
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Restablecer", maxLines = 1)
                                    }
                                }

                                EditorSliderRow(
                                    label = "Giro libre (${draftFreeRotation.roundToInt()}°)",
                                    value = draftFreeRotation,
                                    range = -45f..45f,
                                    onValueChange = { draftFreeRotation = it },
                                    onFinished = { onUpdateAdjustments(draftBrightness, draftContrast, draftFreeRotation) }
                                )
                                EditorSliderRow(
                                    label = "Brillo (${draftBrightness.roundToInt()})",
                                    value = draftBrightness,
                                    range = -80f..80f,
                                    onValueChange = { draftBrightness = it },
                                    onFinished = { onUpdateAdjustments(draftBrightness, draftContrast, draftFreeRotation) }
                                )
                                EditorSliderRow(
                                    label = "Contraste (${String.format("%.2f", draftContrast)}×)",
                                    value = draftContrast,
                                    range = 0.5f..1.8f,
                                    onValueChange = { draftContrast = it },
                                    onFinished = { onUpdateAdjustments(draftBrightness, draftContrast, draftFreeRotation) }
                                )
                            }
                        }

                        EditorTab.PAGES -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    itemsIndexed(session.pages, key = { _, p -> p.id }) { idx, page ->
                                        val selected = idx == session.selectedPageIndex
                                        val thumbReq = remember(page.processedImagePath, page.version) {
                                            val k = "thumb_${page.processedImagePath}_v${page.version}"
                                            ImageRequest.Builder(context)
                                                .data(File(page.processedImagePath))
                                                .memoryCacheKey(k)
                                                .diskCacheKey(k)
                                                .build()
                                        }
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    compareOriginal = false
                                                    onSelectPage(idx)
                                                }
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 64.dp, height = 82.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color(0xFF223044))
                                                    .border(
                                                        width = if (selected) 2.5.dp else 1.dp,
                                                        color = if (selected) CyanTertiary else Color.White.copy(alpha = 0.2f),
                                                        shape = RoundedCornerShape(8.dp)
                                                    )
                                            ) {
                                                AsyncImage(
                                                    model = thumbReq,
                                                    contentDescription = "Página ${idx + 1}",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                Surface(
                                                    color = Color.Black.copy(alpha = 0.72f),
                                                    shape = RoundedCornerShape(4.dp),
                                                    modifier = Modifier
                                                        .align(Alignment.TopStart)
                                                        .padding(4.dp)
                                                ) {
                                                    Text(
                                                        text = "${idx + 1}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color.White,
                                                        modifier = Modifier.padding(horizontal = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    item {
                                        PageActionChip(Icons.Filled.AddAPhoto, "Añadir", onAddPageFromCamera, "editor_add_camera_btn")
                                    }
                                    item {
                                        PageActionChip(Icons.Filled.PhotoLibrary, "Galería", onAddPageFromGallery, "editor_add_gallery_btn")
                                    }
                                    item {
                                        PageActionChip(Icons.Filled.Refresh, "Repetir", { onRetakePage(currentPage.id) }, "editor_retake_btn")
                                    }
                                    item {
                                        PageActionChip(Icons.Filled.ContentCopy, "Duplicar", onDuplicatePage, "editor_duplicate_btn")
                                    }
                                    item {
                                        PageActionChip(
                                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                            "Izq.",
                                            {
                                                if (session.selectedPageIndex > 0) {
                                                    onMovePage(session.selectedPageIndex, session.selectedPageIndex - 1)
                                                }
                                            },
                                            "editor_move_left_btn"
                                        )
                                    }
                                    item {
                                        PageActionChip(
                                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            "Der.",
                                            {
                                                if (session.selectedPageIndex < session.pages.lastIndex) {
                                                    onMovePage(session.selectedPageIndex, session.selectedPageIndex + 1)
                                                }
                                            },
                                            "editor_move_right_btn"
                                        )
                                    }
                                    item {
                                        PageActionChip(
                                            Icons.Filled.Delete,
                                            "Eliminar",
                                            { onDeletePage(session.selectedPageIndex) },
                                            "editor_delete_page_btn",
                                            tint = Color(0xFFF87171)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Bottom Mode Selector Tabs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        EditorModeTab(
                            icon = Icons.Filled.Filter,
                            label = "Filtros",
                            selected = activeTab == EditorTab.FILTERS,
                            onClick = { activeTab = EditorTab.FILTERS },
                            testTag = "editor_tab_filters"
                        )
                        EditorModeTab(
                            icon = Icons.Filled.Crop,
                            label = "Recortar",
                            selected = activeTab == EditorTab.CROP,
                            onClick = { activeTab = EditorTab.CROP },
                            testTag = "editor_tab_crop"
                        )
                        EditorModeTab(
                            icon = Icons.Filled.Tune,
                            label = "Ajustes",
                            selected = activeTab == EditorTab.ADJUST,
                            onClick = { activeTab = EditorTab.ADJUST },
                            testTag = "editor_tab_adjust"
                        )
                        EditorModeTab(
                            icon = Icons.Filled.GridView,
                            label = "Páginas (${session.pages.size})",
                            selected = activeTab == EditorTab.PAGES,
                            onClick = { activeTab = EditorTab.PAGES },
                            testTag = "editor_tab_pages"
                        )
                    }
                }
            }
        }

        if (showRenameDialog) {
            RenameDocumentDialog(
                currentTitle = session.title.ifBlank { "Documento escaneado" },
                onDismiss = { showRenameDialog = false },
                onConfirm = { newTitle ->
                    onRenameDocument(newTitle)
                    showRenameDialog = false
                }
            )
        }

        // Full-Screen Zoomable Preview Modal
        if (fullScreenPreview) {
            var fsScale by remember { mutableFloatStateOf(1f) }
            var fsOffset by remember { mutableStateOf(Offset.Zero) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (fsScale > 1.1f) {
                                        fsScale = 1f; fsOffset = Offset.Zero
                                    } else {
                                        fsScale = 2.6f
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val next = (fsScale * zoom).coerceIn(1f, 5f)
                                fsScale = next
                                fsOffset = if (next > 1f) fsOffset + pan else Offset.Zero
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = currentPreviewRequest,
                        contentDescription = "Vista preliminar pantalla completa",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                            .graphicsLayer(
                                scaleX = fsScale,
                                scaleY = fsScale,
                                translationX = fsOffset.x,
                                translationY = fsOffset.y
                            )
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                ) {
                    IconButton(onClick = { fullScreenPreview = false }) {
                        Icon(Icons.Filled.Close, contentDescription = "Cerrar vista completa", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveQuadCropView(
    imagePath: String,
    quad: DocumentQuad,
    onQuadChange: (DocumentQuad) -> Unit
) {
    val context = LocalContext.current
    val aspectRatio = remember(imagePath) {
        ImageProcessingEngine.readImageAspectRatio(File(imagePath)).coerceIn(0.35f, 2.5f)
    }

    var activeCornerIndex by remember { mutableIntStateOf(-1) }
    val currentQuadState = remember { mutableStateOf(quad) }
    currentQuadState.value = quad

    val imageReq = remember(imagePath) {
        ImageRequest.Builder(context)
            .data(File(imagePath))
            .crossfade(false)
            .build()
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val boxAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 0.75f
        val fitModifier = if (aspectRatio > boxAspect) {
            Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
        } else {
            Modifier
                .fillMaxHeight()
                .aspectRatio(aspectRatio)
        }

        Box(
            modifier = fitModifier
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black)
        ) {
            AsyncImage(
                model = imageReq,
                contentDescription = "Imagen original para recortar",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(imagePath) {
                        detectDragGestures(
                            onDragStart = { startOffset ->
                                val q = currentQuadState.value
                                val pts = listOf(
                                    Offset(q.topLeft.x * size.width, q.topLeft.y * size.height),
                                    Offset(q.topRight.x * size.width, q.topRight.y * size.height),
                                    Offset(q.bottomRight.x * size.width, q.bottomRight.y * size.height),
                                    Offset(q.bottomLeft.x * size.width, q.bottomLeft.y * size.height)
                                )
                                var bestIdx = -1
                                var bestDist = Float.MAX_VALUE
                                pts.forEachIndexed { idx, pt ->
                                    val d = hypot(pt.x - startOffset.x, pt.y - startOffset.y)
                                    if (d < bestDist && d < 150f) {
                                        bestDist = d
                                        bestIdx = idx
                                    }
                                }
                                activeCornerIndex = bestIdx
                            },
                            onDragEnd = { activeCornerIndex = -1 },
                            onDragCancel = { activeCornerIndex = -1 },
                            onDrag = { change, dragAmount ->
                                if (activeCornerIndex in 0..3) {
                                    change.consume()
                                    val q = currentQuadState.value
                                    val dx = dragAmount.x / size.width.coerceAtLeast(1)
                                    val dy = dragAmount.y / size.height.coerceAtLeast(1)
                                    fun move(p: NormalizedPoint) = NormalizedPoint(
                                        (p.x + dx).coerceIn(0.01f, 0.99f),
                                        (p.y + dy).coerceIn(0.01f, 0.99f)
                                    )
                                    val updated = when (activeCornerIndex) {
                                        0 -> q.copy(topLeft = move(q.topLeft))
                                        1 -> q.copy(topRight = move(q.topRight))
                                        2 -> q.copy(bottomRight = move(q.bottomRight))
                                        else -> q.copy(bottomLeft = move(q.bottomLeft))
                                    }
                                    onQuadChange(updated)
                                }
                            }
                        )
                    }
            ) {
                val tl = Offset(quad.topLeft.x * size.width, quad.topLeft.y * size.height)
                val tr = Offset(quad.topRight.x * size.width, quad.topRight.y * size.height)
                val br = Offset(quad.bottomRight.x * size.width, quad.bottomRight.y * size.height)
                val bl = Offset(quad.bottomLeft.x * size.width, quad.bottomLeft.y * size.height)

                val quadPath = Path().apply {
                    moveTo(tl.x, tl.y)
                    lineTo(tr.x, tr.y)
                    lineTo(br.x, br.y)
                    lineTo(bl.x, bl.y)
                    close()
                }

                clipPath(quadPath, clipOp = ClipOp.Difference) {
                    drawRect(color = Color.Black.copy(alpha = 0.52f))
                }

                drawPath(quadPath, color = CyanTertiary, style = Stroke(width = 5f))

                val corners = listOf(tl, tr, br, bl)
                corners.forEachIndexed { idx, pt ->
                    val isDragging = idx == activeCornerIndex
                    val radius = if (isDragging) 28f else 20f
                    drawCircle(color = Color.White, radius = radius, center = pt)
                    drawCircle(color = CobaltPrimary, radius = radius - 5f, center = pt)
                    if (isDragging) {
                        drawLine(Color.White, Offset(pt.x - 42f, pt.y), Offset(pt.x + 42f, pt.y), 2.5f)
                        drawLine(Color.White, Offset(pt.x, pt.y - 42f), Offset(pt.x, pt.y + 42f), 2.5f)
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onFinished: () -> Unit
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onFinished,
            valueRange = range
        )
    }
}

@Composable
private fun PageActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    tint: Color = Color.White
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFF223044),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = tint)
        }
    }
}

@Composable
private fun EditorModeTab(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val tint = if (selected) CyanTertiary else Color.White.copy(alpha = 0.65f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag(testTag)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}
