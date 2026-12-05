package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.DocumentWithPages
import com.example.data.local.FolderEntity
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.MoveToFolderDialog
import com.example.ui.components.RenameDocumentDialog
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.WarningAmber
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun DocumentDetailScreen(
    documentWithPages: DocumentWithPages?,
    folders: List<FolderEntity>,
    onBack: () -> Unit,
    onEditPages: (Long) -> Unit,
    onExport: (Long) -> Unit,
    onOcr: (Long) -> Unit,
    onSharePdf: (Long) -> Unit,
    onPrint: (Long) -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: (String) -> Unit,
    onMoveFolder: (Long?) -> Unit,
    onDeleteDocument: () -> Unit
) {
    if (documentWithPages == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Text("Cargando documento…", color = Color.White)
        }
        return
    }

    val doc = documentWithPages.document
    val pages = documentWithPages.orderedPages
    val pagerState = rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })
    val scope = rememberCoroutineScope()

    var immersiveMode by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showMove by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0F16))
    ) {
        // Full-Screen Swipeable Zoomable Page Viewer
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { pageIdx ->
            val page = pages.getOrNull(pageIdx)
            if (page != null) {
                var scale by remember(page.id) { mutableFloatStateOf(1f) }
                var offset by remember(page.id) { mutableStateOf(Offset.Zero) }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(page.id) {
                            detectTapGestures(
                                onTap = { immersiveMode = !immersiveMode },
                                onDoubleTap = {
                                    if (scale > 1.1f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.4f
                                    }
                                }
                            )
                        }
                        .pointerInput(page.id) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                scale = nextScale
                                offset = if (nextScale > 1f) offset + pan else Offset.Zero
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = File(page.processedImagePath),
                        contentDescription = "${doc.title} — página ${pageIdx + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = if (immersiveMode) 8.dp else 72.dp, horizontal = 8.dp)
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                }
            }
        }

        // Top Bar Overlay
        AnimatedVisibility(
            visible = !immersiveMode,
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("detail_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = Color.White)
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showRename = true }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = doc.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Página ${pagerState.currentPage + 1} de ${pages.size.coerceAtLeast(1)} · Pantalla completa",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { showRename = true },
                    modifier = Modifier.testTag("detail_rename_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Cambiar nombre",
                        tint = Color.White
                    )
                }

                IconButton(onClick = onToggleFavorite, modifier = Modifier.testTag("detail_fav_btn")) {
                    Icon(
                        imageVector = if (doc.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = "Favorito",
                        tint = if (doc.isFavorite) WarningAmber else Color.White
                    )
                }

                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("detail_more_btn")) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Más opciones", tint = Color.White)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Renombrar") },
                            leadingIcon = { Icon(Icons.Filled.Edit, null) },
                            onClick = { menuOpen = false; showRename = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Mover a carpeta") },
                            leadingIcon = { Icon(Icons.Filled.DriveFileMove, null) },
                            onClick = { menuOpen = false; showMove = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Imprimir") },
                            leadingIcon = { Icon(Icons.Filled.Print, null) },
                            onClick = { menuOpen = false; onPrint(doc.id) }
                        )
                        DropdownMenuItem(
                            text = { Text("Eliminar documento", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menuOpen = false; showDelete = true }
                        )
                    }
                }
            }
        }

        // Bottom Thumbnail Strip + Primary Document Actions
        AnimatedVisibility(
            visible = !immersiveMode,
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = Color(0xFF131C28).copy(alpha = 0.96f),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(top = 10.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (pages.size > 1) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                                val selected = idx == pagerState.currentPage
                                Box(
                                    modifier = Modifier
                                        .size(width = 44.dp, height = 56.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) CyanTertiary else Color.White.copy(alpha = 0.2f),
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                        .clickable {
                                            scope.launch { pagerState.animateScrollToPage(idx) }
                                        }
                                ) {
                                    AsyncImage(
                                        model = File(page.processedImagePath),
                                        contentDescription = "Ir a página ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        DetailActionItem(Icons.Filled.Tune, "Editar", { onEditPages(doc.id) }, "detail_edit_btn")
                        DetailActionItem(Icons.Filled.TextFields, "OCR", { onOcr(doc.id) }, "detail_ocr_btn")
                        DetailActionItem(Icons.Filled.FileUpload, "Exportar", { onExport(doc.id) }, "detail_export_btn")
                        DetailActionItem(Icons.Filled.Share, "Compartir", { onSharePdf(doc.id) }, "detail_share_btn")
                        DetailActionItem(Icons.Filled.Print, "Imprimir", { onPrint(doc.id) }, "detail_print_btn")
                    }
                }
            }
        }
    }

    if (showRename) {
        RenameDocumentDialog(
            currentTitle = doc.title,
            onDismiss = { showRename = false },
            onConfirm = { newTitle ->
                onRename(newTitle)
                showRename = false
            }
        )
    }

    if (showMove) {
        MoveToFolderDialog(
            folders = folders,
            currentFolderId = doc.folderId,
            onDismiss = { showMove = false },
            onSelectFolder = { fId ->
                onMoveFolder(fId)
                showMove = false
            }
        )
    }

    if (showDelete) {
        ConfirmDeleteDialog(
            title = "Eliminar documento",
            message = "¿Deseas eliminar «${doc.title}» de manera definitiva?",
            onDismiss = { showDelete = false },
            onConfirm = {
                showDelete = false
                onDeleteDocument()
            }
        )
    }
}

@Composable
private fun DetailActionItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.88f))
    }
}
