package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DocumentEntity
import com.example.ui.theme.CobaltPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.PdfToolMode

private enum class PickerAction {
    OCR,
    EXPORT_WORD,
    PRINT
}

@Composable
fun ToolsScreen(
    documents: List<DocumentEntity>,
    onScanDocument: () -> Unit,
    onImagesToPdf: () -> Unit,
    onImportDocumentFile: () -> Unit,
    onExtractTextFromPdfImport: () -> Unit,
    onOpenPdfTool: (PdfToolMode) -> Unit,
    onRunOcrOnDocument: (Long) -> Unit,
    onExportDocumentToWord: (Long) -> Unit,
    onPrintDocument: (Long) -> Unit,
    onNotifyEmptyLibrary: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingPicker by remember { mutableStateOf<PickerAction?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Herramientas",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Conversión, OCR local y utilidades PDF sin conexión",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Category 1: Escaneo e Importación
            item {
                ToolCategorySection(title = "Escaneo e importación") {
                    ToolRowPair(
                        first = ToolDescriptor(
                            icon = Icons.Filled.DocumentScanner,
                            title = "Escanear documento",
                            subtitle = "Cámara inteligente",
                            tint = CobaltPrimary,
                            testTag = "tool_scan",
                            onClick = onScanDocument
                        ),
                        second = ToolDescriptor(
                            icon = Icons.Filled.Image,
                            title = "Imágenes a PDF",
                            subtitle = "Desde galería",
                            tint = CyanTertiary,
                            testTag = "tool_images_to_pdf",
                            onClick = onImagesToPdf
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ToolFullWidthCard(
                        icon = Icons.Filled.UploadFile,
                        title = "Importar PDF, Word o Imagen",
                        subtitle = "Abre archivos .pdf, .docx, .doc, .rtf, .jpg y .png desde tu Android",
                        tint = SuccessGreen,
                        testTag = "tool_import_any",
                        onClick = onImportDocumentFile
                    )
                }
            }

            // Category 2: OCR y Conversión
            item {
                ToolCategorySection(title = "Reconocimiento OCR y Word") {
                    ToolRowPair(
                        first = ToolDescriptor(
                            icon = Icons.Filled.TextFields,
                            title = "Extraer texto (OCR)",
                            subtitle = "Reconocimiento local",
                            tint = CobaltPrimary,
                            testTag = "tool_ocr_doc",
                            onClick = {
                                if (documents.isEmpty()) onNotifyEmptyLibrary()
                                else pendingPicker = PickerAction.OCR
                            }
                        ),
                        second = ToolDescriptor(
                            icon = Icons.Filled.Description,
                            title = "Escaneo a Word",
                            subtitle = "Editable .docx / .doc",
                            tint = Color(0xFF2563EB),
                            testTag = "tool_scan_to_word",
                            onClick = {
                                if (documents.isEmpty()) onNotifyEmptyLibrary()
                                else pendingPicker = PickerAction.EXPORT_WORD
                            }
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ToolFullWidthCard(
                        icon = Icons.Filled.PictureAsPdf,
                        title = "Extraer texto de PDF externo",
                        subtitle = "Importa un PDF del dispositivo y reconoce su contenido mediante OCR",
                        tint = WarningAmber,
                        testTag = "tool_extract_pdf_text",
                        onClick = onExtractTextFromPdfImport
                    )
                }
            }

            // Category 3: Herramientas PDF
            item {
                ToolCategorySection(title = "Herramientas PDF") {
                    ToolRowPair(
                        first = ToolDescriptor(
                            icon = Icons.AutoMirrored.Filled.MergeType,
                            title = "Combinar PDFs",
                            subtitle = "Unir documentos",
                            tint = Color(0xFFE11D48),
                            testTag = "tool_pdf_merge",
                            onClick = { onOpenPdfTool(PdfToolMode.MERGE) }
                        ),
                        second = ToolDescriptor(
                            icon = Icons.AutoMirrored.Filled.CallSplit,
                            title = "Dividir PDF",
                            subtitle = "Extraer páginas",
                            tint = Color(0xFF7C3AED),
                            testTag = "tool_pdf_split",
                            onClick = { onOpenPdfTool(PdfToolMode.SPLIT) }
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ToolRowPair(
                        first = ToolDescriptor(
                            icon = Icons.Filled.Reorder,
                            title = "Reordenar páginas",
                            subtitle = "Mover o eliminar",
                            tint = CobaltPrimary,
                            testTag = "tool_pdf_reorder",
                            onClick = { onOpenPdfTool(PdfToolMode.REORDER) }
                        ),
                        second = ToolDescriptor(
                            icon = Icons.Filled.Compress,
                            title = "Comprimir PDF",
                            subtitle = "Reducir tamaño",
                            tint = SuccessGreen,
                            testTag = "tool_pdf_compress",
                            onClick = { onOpenPdfTool(PdfToolMode.COMPRESS) }
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ToolRowPair(
                        first = ToolDescriptor(
                            icon = Icons.Filled.AspectRatio,
                            title = "Tamaño de página",
                            subtitle = "A4, A3, Carta, Legal",
                            tint = CyanTertiary,
                            testTag = "tool_pdf_resize",
                            onClick = { onOpenPdfTool(PdfToolMode.RESIZE) }
                        ),
                        second = ToolDescriptor(
                            icon = Icons.Filled.Print,
                            title = "Imprimir documento",
                            subtitle = "Impresión nativa",
                            tint = MaterialTheme.colorScheme.secondary,
                            testTag = "tool_print_doc",
                            onClick = {
                                if (documents.isEmpty()) onNotifyEmptyLibrary()
                                else pendingPicker = PickerAction.PRINT
                            }
                        )
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    pendingPicker?.let { action ->
        val dialogTitle = when (action) {
            PickerAction.OCR -> "Selecciona documento para OCR"
            PickerAction.EXPORT_WORD -> "Selecciona documento para Word (.docx)"
            PickerAction.PRINT -> "Selecciona documento para imprimir"
        }
        AlertDialog(
            onDismissRequest = { pendingPicker = null },
            title = { Text(dialogTitle) },
            text = {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.height(280.dp)
                ) {
                    items(documents.size) { index ->
                        val doc = documents[index]
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .clickable {
                                    pendingPicker = null
                                    when (action) {
                                        PickerAction.OCR -> onRunOcrOnDocument(doc.id)
                                        PickerAction.EXPORT_WORD -> onExportDocumentToWord(doc.id)
                                        PickerAction.PRINT -> onPrintDocument(doc.id)
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Filled.Description, null, tint = MaterialTheme.colorScheme.primary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = doc.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${doc.pageCount} pág.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingPicker = null }) { Text("Cancelar") }
            }
        )
    }
}

private data class ToolDescriptor(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val tint: Color,
    val testTag: String,
    val onClick: () -> Unit
)

@Composable
private fun ToolCategorySection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        content()
    }
}

@Composable
private fun ToolRowPair(first: ToolDescriptor, second: ToolDescriptor) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ToolTileCard(first, Modifier.weight(1f))
        ToolTileCard(second, Modifier.weight(1f))
    }
}

@Composable
private fun ToolTileCard(tool: ToolDescriptor, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = tool.onClick)
            .testTag(tool.testTag),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tool.tint.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = tool.title,
                    tint = tool.tint,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = tool.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = tool.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ToolFullWidthCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(24.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
