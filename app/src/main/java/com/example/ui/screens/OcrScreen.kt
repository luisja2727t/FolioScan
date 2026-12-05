package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.model.ExportFormat
import com.example.model.OcrLanguage
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.OcrUiState

@Composable
fun OcrScreen(
    state: OcrUiState,
    onLanguageSelected: (OcrLanguage) -> Unit,
    onTextChanged: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onExportFormat: (ExportFormat) -> Unit,
    onCopyFeedback: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var editMode by remember { mutableStateOf(true) }

    val matchCount = remember(state.editableText, state.searchQuery) {
        val q = state.searchQuery.trim()
        if (q.isEmpty()) 0
        else Regex(Regex.escape(q), RegexOption.IGNORE_CASE).findAll(state.editableText).count()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("ocr_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Reconocimiento OCR local", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = state.documentTitle.ifBlank { "Texto extraído" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = { editMode = !editMode },
                modifier = Modifier.testTag("ocr_toggle_edit_mode")
            ) {
                Icon(
                    imageVector = if (editMode) Icons.Filled.Visibility else Icons.Filled.Edit,
                    contentDescription = if (editMode) "Modo lectura y selección" else "Modo edición"
                )
            }
            IconButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("FolioScan OCR", state.editableText))
                    onCopyFeedback("Texto copiado al portapapeles")
                },
                enabled = state.editableText.isNotBlank(),
                modifier = Modifier.testTag("ocr_copy_btn")
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copiar todo el texto")
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Language selector
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(OcrLanguage.entries) { lang ->
                    FilterChip(
                        selected = state.language == lang,
                        onClick = { onLanguageSelected(lang) },
                        label = { Text(lang.displayName) },
                        modifier = Modifier.testTag("ocr_lang_${lang.code}")
                    )
                }
            }

            // Word search within recognized text
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Buscar palabra dentro del texto…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.searchQuery.isNotBlank()) {
                            Text(
                                text = "$matchCount",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Filled.Close, contentDescription = "Limpiar")
                            }
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ocr_search_input")
            )

            // Main OCR Result / Editor Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (state.isRunning) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text("Reconociendo texto en local…", style = MaterialTheme.typography.bodyMedium)
                    }
                } else if (!editMode || state.searchQuery.isNotBlank()) {
                    // Selectable & Search-Highlighted Reader View
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val highlighted = remember(state.editableText, state.searchQuery) {
                            val q = state.searchQuery.trim()
                            buildAnnotatedString {
                                if (q.isEmpty()) {
                                    append(state.editableText)
                                } else {
                                    val regex = Regex(Regex.escape(q), RegexOption.IGNORE_CASE)
                                    var lastIndex = 0
                                    regex.findAll(state.editableText).forEach { match ->
                                        append(state.editableText.substring(lastIndex, match.range.first))
                                        withStyle(
                                            SpanStyle(
                                                background = WarningAmber.copy(alpha = 0.4f),
                                                fontWeight = FontWeight.Bold
                                            )
                                        ) {
                                            append(state.editableText.substring(match.range))
                                        }
                                        lastIndex = match.range.last + 1
                                    }
                                    append(state.editableText.substring(lastIndex))
                                }
                            }
                        }
                        SelectionContainer {
                            Text(
                                text = highlighted,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(16.dp)
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = state.editableText,
                        onValueChange = onTextChanged,
                        label = { Text("Texto reconocido (editable)") },
                        placeholder = { Text("Aquí aparecerá el texto reconocido del documento…") },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("ocr_text_editor")
                    )
                }
            }

            state.error?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        // Bottom Direct Export Bar (DOCX / DOC / RTF / TXT)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onExportFormat(ExportFormat.DOCX) },
                        enabled = state.editableText.isNotBlank() && !state.isRunning,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ocr_export_docx_btn")
                    ) {
                        Icon(Icons.Filled.Description, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Word (.docx)")
                    }
                    OutlinedButton(
                        onClick = { onExportFormat(ExportFormat.DOC) },
                        enabled = state.editableText.isNotBlank() && !state.isRunning,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ocr_export_doc_btn")
                    ) {
                        Text("Word (.doc)")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onExportFormat(ExportFormat.RTF) },
                        enabled = state.editableText.isNotBlank() && !state.isRunning,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ocr_export_rtf_btn")
                    ) {
                        Text("Enriquecido (.rtf)")
                    }
                    OutlinedButton(
                        onClick = { onExportFormat(ExportFormat.TXT) },
                        enabled = state.editableText.isNotBlank() && !state.isRunning,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ocr_export_txt_btn")
                    ) {
                        Text("Texto (.txt)")
                    }
                }
            }
        }
    }
}
