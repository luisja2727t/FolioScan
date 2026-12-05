package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.FolderEntity
import com.example.model.ExportFormat
import com.example.model.ExportQuality
import com.example.model.OcrLanguage
import com.example.model.PageSizeOption
import com.example.ui.components.formatFileSize
import com.example.ui.theme.CobaltPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.ExportUiState

@Composable
fun ExportScreen(
    state: ExportUiState,
    folders: List<FolderEntity>,
    onFileNameChange: (String) -> Unit,
    onFolderChange: (Long?) -> Unit,
    onFormatChange: (ExportFormat) -> Unit,
    onPageSizeChange: (PageSizeOption) -> Unit,
    onQualityChange: (ExportQuality) -> Unit,
    onOcrLanguageChange: (OcrLanguage) -> Unit,
    onOcrTextChange: (String) -> Unit,
    onReRunOcr: () -> Unit,
    onSaveAndExport: (shareAfter: Boolean) -> Unit,
    onSaveToDeviceUri: (android.net.Uri) -> Unit,
    onDoneGoLibrary: () -> Unit,
    onBack: () -> Unit
) {
    val createDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(state.format.mimeType)
    ) { uri ->
        if (uri != null) onSaveToDeviceUri(uri)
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
            IconButton(onClick = onBack, modifier = Modifier.testTag("export_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Guardar y exportar", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Elige formato, calidad y carpeta de destino",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. Document Name & Folder
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = state.fileName,
                        onValueChange = onFileNameChange,
                        label = { Text("Nombre del archivo") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_filename_input")
                    )

                    Text("Carpeta de destino", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = state.folderId == null,
                                onClick = { onFolderChange(null) },
                                label = { Text("Principal") }
                            )
                        }
                        items(folders, key = { it.id }) { folder ->
                            FilterChip(
                                selected = state.folderId == folder.id,
                                onClick = { onFolderChange(folder.id) },
                                label = { Text(folder.name) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Folder,
                                        null,
                                        tint = Color(folder.colorArgb),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // 2. All 7 Export Formats with Icons & Descriptions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Formato de exportación", style = MaterialTheme.typography.titleMedium)
                    ExportFormat.entries.forEach { format ->
                        val selected = state.format == format
                        val (icon, tint) = formatIconAndTint(format)
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { onFormatChange(format) }
                                .testTag("export_format_${format.key}")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(tint.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(icon, contentDescription = format.title, tint = tint, modifier = Modifier.size(22.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(format.title, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = format.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = "Seleccionado",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3A. PDF / Image Quality & Page Size Options
            if (!state.format.requiresOcr) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (state.format == ExportFormat.PDF) {
                            Text("Tamaño de página", style = MaterialTheme.typography.titleSmall)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(PageSizeOption.entries) { sizeOpt ->
                                    FilterChip(
                                        selected = state.pageSize == sizeOpt,
                                        onClick = { onPageSizeChange(sizeOpt) },
                                        label = { Text(sizeOpt.label) },
                                        modifier = Modifier.testTag("export_pagesize_${sizeOpt.key}")
                                    )
                                }
                            }
                        }

                        if (state.format != ExportFormat.PNG) {
                            Text("Calidad de exportación", style = MaterialTheme.typography.titleSmall)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExportQuality.entries.forEach { q ->
                                    val selected = state.quality == q
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(MaterialTheme.shapes.small)
                                            .clickable { onQualityChange(q) }
                                            .testTag("export_quality_${q.key}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = q.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                                else MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "${q.jpegQuality}%",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3B. Editable OCR Review for Word (.docx / .doc) / RTF / TXT
            if (state.format.requiresOcr) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Revisión previa del texto OCR",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "Usa # para títulos, ## para subtítulos y | para tablas",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = onReRunOcr, enabled = !state.isPreparingOcr) {
                                    Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Re-OCR")
                                }
                            }

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(OcrLanguage.entries) { lang ->
                                    FilterChip(
                                        selected = state.ocrLanguage == lang,
                                        onClick = { onOcrLanguageChange(lang) },
                                        label = { Text(lang.displayName) }
                                    )
                                }
                            }

                            if (state.isPreparingOcr) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(
                                    text = "Reconociendo texto, párrafos y tablas localmente…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                OutlinedTextField(
                                    value = state.ocrPreviewText,
                                    onValueChange = onOcrTextChange,
                                    label = { Text("Texto editable antes de exportar") },
                                    minLines = 6,
                                    maxLines = 12,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("export_ocr_editor")
                                )
                            }
                        }
                    }
                }
            }

            // 4. Success Export Result Card (Save to Android storage via SAF or open library)
            state.lastResult?.let { result ->
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = SuccessGreen.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.CheckCircle, null, tint = SuccessGreen)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Exportado: ${result.primaryFile.name}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${result.files.size} archivo(s) · ${formatFileSize(result.totalBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { createDocLauncher.launch(result.primaryFile.name) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_save_to_storage_btn")
                                ) {
                                    Icon(Icons.Filled.SaveAlt, null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Guardar archivo")
                                }
                                Button(
                                    onClick = onDoneGoLibrary,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Ir a biblioteca")
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }

        // Bottom Sticky Export Actions
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onSaveAndExport(false) },
                    enabled = !state.isExporting && !state.isPreparingOcr,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_save_only_btn")
                ) {
                    if (state.isExporting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Save, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Guardar")
                    }
                }
                Button(
                    onClick = { onSaveAndExport(true) },
                    enabled = !state.isExporting && !state.isPreparingOcr,
                    modifier = Modifier
                        .weight(1.25f)
                        .testTag("export_and_share_btn")
                ) {
                    Icon(Icons.Filled.Share, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Exportar y compartir")
                }
            }
        }
    }
}

private fun formatIconAndTint(format: ExportFormat): Pair<ImageVector, Color> = when (format) {
    ExportFormat.PDF -> Icons.Filled.PictureAsPdf to Color(0xFFDC2626)
    ExportFormat.DOCX -> Icons.Filled.Description to CobaltPrimary
    ExportFormat.DOC -> Icons.Filled.Description to Color(0xFF2563EB)
    ExportFormat.RTF -> Icons.AutoMirrored.Filled.Article to Color(0xFF7C3AED)
    ExportFormat.TXT -> Icons.Filled.TextFields to Color(0xFF475569)
    ExportFormat.JPG -> Icons.Filled.Image to SuccessGreen
    ExportFormat.PNG -> Icons.Filled.Image to CyanTertiary
}
