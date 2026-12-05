package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.DocumentEntity
import com.example.data.local.DocumentWithPages
import com.example.model.ExportQuality
import com.example.model.PageSizeOption
import com.example.ui.components.formatFileSize
import com.example.ui.theme.SuccessGreen
import com.example.ui.viewmodel.PdfToolMode
import com.example.ui.viewmodel.PdfToolUiState
import java.io.File

@Composable
fun PdfToolsScreen(
    toolState: PdfToolUiState,
    documents: List<DocumentEntity>,
    loadDocumentPages: suspend (Long) -> DocumentWithPages?,
    onMergeDocuments: (List<Long>, String) -> Unit,
    onSplitDocument: (Long, Set<Int>, String) -> Unit,
    onReorderPages: (Long, List<Long>) -> Unit,
    onDeletePage: (Long, Long) -> Unit,
    onCompressDocument: (Long, ExportQuality) -> Unit,
    onResizeDocument: (Long, PageSizeOption) -> Unit,
    onShareGeneratedPdf: (File) -> Unit,
    onBack: () -> Unit
) {
    // Merge state
    val selectedMergeIds = remember { mutableStateListOf<Long>() }
    var mergeTitle by remember { mutableStateOf("PDF Combinado") }

    // Single-document tool state (Split / Reorder / Compress / Resize)
    var selectedDocId by remember(documents) { mutableStateOf(documents.firstOrNull()?.id) }
    var loadedDocWithPages by remember { mutableStateOf<DocumentWithPages?>(null) }
    var selectedSplitIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var splitTitle by remember { mutableStateOf("PDF Dividido") }
    var targetCompression by remember { mutableStateOf(ExportQuality.COMPACT) }
    var targetPageSize by remember { mutableStateOf(PageSizeOption.A4) }

    LaunchedEffect(selectedDocId, documents) {
        val id = selectedDocId
        loadedDocWithPages = if (id != null) loadDocumentPages(id) else null
        loadedDocWithPages?.let { dwp ->
            splitTitle = "${dwp.document.title} (Selección)"
            selectedSplitIndices = if (dwp.orderedPages.isNotEmpty()) setOf(0) else emptySet()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("pdftool_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(toolState.mode.title, style = MaterialTheme.typography.titleLarge)
                Text(
                    text = toolState.mode.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (documents.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Primero escanea o importa al menos un documento para usar esta herramienta PDF.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (toolState.mode) {
                PdfToolMode.MERGE -> {
                    item {
                        OutlinedTextField(
                            value = mergeTitle,
                            onValueChange = { mergeTitle = it },
                            label = { Text("Nombre del PDF combinado") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("merge_title_input")
                        )
                    }
                    item {
                        Text(
                            text = "Selecciona 2 o más documentos en el orden deseado (${selectedMergeIds.size} seleccionados):",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    items(documents, key = { it.id }) { doc ->
                        val orderIdx = selectedMergeIds.indexOf(doc.id)
                        val checked = orderIdx >= 0
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (checked) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable {
                                    if (checked) selectedMergeIds.remove(doc.id) else selectedMergeIds.add(doc.id)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (checked) selectedMergeIds.remove(doc.id) else selectedMergeIds.add(doc.id)
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(doc.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${doc.pageCount} pág.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (checked) {
                                    Surface(shape = RoundedCornerShape(99.dp), color = MaterialTheme.colorScheme.primary) {
                                        Text(
                                            text = "#${orderIdx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                PdfToolMode.SPLIT -> {
                    item {
                        DocumentSelectorRow(
                            documents = documents,
                            selectedDocId = selectedDocId,
                            onSelect = { selectedDocId = it }
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = splitTitle,
                            onValueChange = { splitTitle = it },
                            label = { Text("Nombre del nuevo PDF extraído") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    loadedDocWithPages?.let { dwp ->
                        val pages = dwp.orderedPages
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Páginas a extraer (${selectedSplitIndices.size}/${pages.size})",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(
                                        selected = false,
                                        onClick = { selectedSplitIndices = pages.indices.filter { it % 2 == 0 }.toSet() },
                                        label = { Text("Impares") }
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = { selectedSplitIndices = pages.indices.toSet() },
                                        label = { Text("Todas") }
                                    )
                                }
                            }
                        }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                                    val isSelected = idx in selectedSplitIndices
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                selectedSplitIndices = if (isSelected) {
                                                    selectedSplitIndices - idx
                                                } else {
                                                    selectedSplitIndices + idx
                                                }
                                            }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(width = 86.dp, height = 114.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .border(
                                                    width = if (isSelected) 3.dp else 1.dp,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.outlineVariant,
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                        ) {
                                            AsyncImage(
                                                model = File(page.processedImagePath),
                                                contentDescription = "Página ${idx + 1}",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            if (isSelected) {
                                                Icon(
                                                    Icons.Filled.CheckCircle,
                                                    contentDescription = "Seleccionada",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(4.dp)
                                                        .size(22.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text("Pág. ${idx + 1}", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }

                PdfToolMode.REORDER -> {
                    item {
                        DocumentSelectorRow(
                            documents = documents,
                            selectedDocId = selectedDocId,
                            onSelect = { selectedDocId = it }
                        )
                    }
                    loadedDocWithPages?.let { dwp ->
                        val pages = dwp.orderedPages
                        itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    AsyncImage(
                                        model = File(page.processedImagePath),
                                        contentDescription = "Página ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(width = 48.dp, height = 62.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Text(
                                        text = "Página ${idx + 1}",
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        enabled = idx > 0,
                                        onClick = {
                                            val ids = pages.map { it.id }.toMutableList()
                                            val moved = ids.removeAt(idx)
                                            ids.add(idx - 1, moved)
                                            onReorderPages(dwp.document.id, ids)
                                        }
                                    ) {
                                        Icon(Icons.Filled.ArrowUpward, contentDescription = "Subir página")
                                    }
                                    IconButton(
                                        enabled = idx < pages.lastIndex,
                                        onClick = {
                                            val ids = pages.map { it.id }.toMutableList()
                                            val moved = ids.removeAt(idx)
                                            ids.add(idx + 1, moved)
                                            onReorderPages(dwp.document.id, ids)
                                        }
                                    ) {
                                        Icon(Icons.Filled.ArrowDownward, contentDescription = "Bajar página")
                                    }
                                    IconButton(
                                        onClick = { onDeletePage(dwp.document.id, page.id) }
                                    ) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = "Eliminar página",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                PdfToolMode.COMPRESS -> {
                    item {
                        DocumentSelectorRow(
                            documents = documents,
                            selectedDocId = selectedDocId,
                            onSelect = { selectedDocId = it }
                        )
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Nivel de compresión", style = MaterialTheme.typography.titleSmall)
                            listOf(ExportQuality.MEDIUM, ExportQuality.COMPACT).forEach { q ->
                                val selected = targetCompression == q
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.medium)
                                        .clickable { targetCompression = q }
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text("${q.label} (JPEG ${q.jpegQuality}%)", style = MaterialTheme.typography.titleSmall)
                                        Text(q.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    toolState.compressionReport?.let { report ->
                        item {
                            val savedPct = if (report.originalBytes > 0) {
                                (((report.originalBytes - report.compressedBytes).toDouble() / report.originalBytes) * 100)
                                    .toInt()
                                    .coerceIn(0, 99)
                            } else 0
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = SuccessGreen.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Compresión completada (-$savedPct%)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${formatFileSize(report.originalBytes)} → ${formatFileSize(report.compressedBytes)}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    Button(onClick = { onShareGeneratedPdf(report.outputFile) }) {
                                        Icon(Icons.Filled.Share, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Compartir")
                                    }
                                }
                            }
                        }
                    }
                }

                PdfToolMode.RESIZE -> {
                    item {
                        DocumentSelectorRow(
                            documents = documents,
                            selectedDocId = selectedDocId,
                            onSelect = { selectedDocId = it }
                        )
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Nuevo tamaño de página", style = MaterialTheme.typography.titleSmall)
                            PageSizeOption.entries.forEach { opt ->
                                val selected = targetPageSize == opt
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.medium)
                                        .clickable { targetPageSize = opt }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(opt.label, style = MaterialTheme.typography.titleSmall)
                                        if (selected) {
                                            Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    toolState.lastGeneratedFile?.let { file ->
                        item {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = SuccessGreen.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("PDF generado", style = MaterialTheme.typography.titleSmall)
                                        Text("${file.name} · ${formatFileSize(file.length())}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    Button(onClick = { onShareGeneratedPdf(file) }) {
                                        Icon(Icons.Filled.Share, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Compartir")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Primary Execute Action (not needed for Reorder since edits apply immediately)
        if (toolState.mode != PdfToolMode.REORDER) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp)
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Button(
                        enabled = !toolState.isRunning && when (toolState.mode) {
                            PdfToolMode.MERGE -> selectedMergeIds.size >= 2
                            PdfToolMode.SPLIT -> selectedDocId != null && selectedSplitIndices.isNotEmpty()
                            PdfToolMode.COMPRESS -> selectedDocId != null
                            PdfToolMode.RESIZE -> selectedDocId != null
                            PdfToolMode.REORDER -> false
                        },
                        onClick = {
                            when (toolState.mode) {
                                PdfToolMode.MERGE -> onMergeDocuments(selectedMergeIds.toList(), mergeTitle)
                                PdfToolMode.SPLIT -> selectedDocId?.let { onSplitDocument(it, selectedSplitIndices, splitTitle) }
                                PdfToolMode.COMPRESS -> selectedDocId?.let { onCompressDocument(it, targetCompression) }
                                PdfToolMode.RESIZE -> selectedDocId?.let { onResizeDocument(it, targetPageSize) }
                                PdfToolMode.REORDER -> Unit
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pdftool_execute_btn")
                    ) {
                        if (toolState.isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            val label = when (toolState.mode) {
                                PdfToolMode.MERGE -> "Combinar ${selectedMergeIds.size} documentos"
                                PdfToolMode.SPLIT -> "Extraer ${selectedSplitIndices.size} páginas"
                                PdfToolMode.COMPRESS -> "Comprimir PDF ahora"
                                PdfToolMode.RESIZE -> "Aplicar tamaño ${targetPageSize.key.uppercase()}"
                                PdfToolMode.REORDER -> ""
                            }
                            Text(label)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentSelectorRow(
    documents: List<DocumentEntity>,
    selectedDocId: Long?,
    onSelect: (Long) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Selecciona el documento", style = MaterialTheme.typography.titleSmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(documents, key = { it.id }) { doc ->
                FilterChip(
                    selected = doc.id == selectedDocId,
                    onClick = { onSelect(doc.id) },
                    label = { Text("${doc.title} (${doc.pageCount}p)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Filled.Description, null, modifier = Modifier.size(16.dp)) }
                )
            }
        }
    }
}
