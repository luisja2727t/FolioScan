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
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.preferences.UserPreferences
import com.example.model.ExportQuality
import com.example.model.OcrLanguage
import com.example.model.PageSizeOption
import com.example.model.ScanFilter
import com.example.model.ThemeMode
import com.example.ui.components.formatFileSize
import com.example.ui.theme.SuccessGreen

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    storageUsageBytes: Long,
    onThemeModeChange: (ThemeMode) -> Unit,
    onAutoDetectChange: (Boolean) -> Unit,
    onAutoCaptureChange: (Boolean) -> Unit,
    onDefaultFilterChange: (ScanFilter) -> Unit,
    onDefaultPageSizeChange: (PageSizeOption) -> Unit,
    onDefaultQualityChange: (ExportQuality) -> Unit,
    onDefaultOcrLanguageChange: (OcrLanguage) -> Unit,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showFilterDialog by remember { mutableStateOf(false) }
    var showPageSizeDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showOcrLangDialog by remember { mutableStateOf(false) }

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
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Ajustes",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Personaliza el escáner, exportación y privacidad local",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Privacy Guarantee Card
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(SuccessGreen.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = SuccessGreen)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "100% privado y sin cuentas",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Sin login, sin registro ni servidores externos. Tus escaneos, PDFs y texto OCR permanecen siempre en este dispositivo.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }

            // Appearance
            item {
                SettingsGroup(title = "Apariencia") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Tema de interfaz", style = MaterialTheme.typography.titleSmall)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ThemeMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = preferences.themeMode == mode,
                                    onClick = { onThemeModeChange(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = idx,
                                        count = ThemeMode.entries.size
                                    ),
                                    modifier = Modifier.testTag("theme_mode_${mode.key}")
                                ) {
                                    Text(mode.label)
                                }
                            }
                        }
                    }
                }
            }

            // Scanner Defaults
            item {
                SettingsGroup(title = "Escáner inteligente") {
                    SettingsSwitchRow(
                        title = "Detección automática de bordes",
                        subtitle = "Identifica y recorta automáticamente el contorno de cada hoja",
                        checked = preferences.autoDetectEdges,
                        onCheckedChange = onAutoDetectChange,
                        testTag = "pref_auto_detect_switch"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsSwitchRow(
                        title = "Captura automática",
                        subtitle = "Dispara automáticamente al mantener el documento estable",
                        checked = preferences.autoCapture,
                        onCheckedChange = onAutoCaptureChange,
                        testTag = "pref_auto_capture_switch"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsSelectRow(
                        title = "Modo de escaneo predeterminado",
                        value = preferences.defaultFilter.label,
                        onClick = { showFilterDialog = true },
                        testTag = "pref_default_filter"
                    )
                }
            }

            // Export & OCR Defaults
            item {
                SettingsGroup(title = "Exportación y OCR") {
                    SettingsSelectRow(
                        title = "Tamaño de página PDF",
                        value = preferences.defaultPageSize.label,
                        onClick = { showPageSizeDialog = true },
                        testTag = "pref_page_size"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsSelectRow(
                        title = "Calidad predeterminada",
                        value = "${preferences.defaultQuality.label} · ${preferences.defaultQuality.description}",
                        onClick = { showQualityDialog = true },
                        testTag = "pref_quality"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsSelectRow(
                        title = "Idioma OCR predeterminado",
                        value = preferences.defaultOcrLanguage.displayName,
                        onClick = { showOcrLangDialog = true },
                        testTag = "pref_ocr_language"
                    )
                }
            }

            // Local Storage
            item {
                SettingsGroup(title = "Almacenamiento local") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text("Espacio ocupado", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = formatFileSize(storageUsageBytes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onClearCache,
                            colors = ButtonDefaults.outlinedButtonColors(),
                            modifier = Modifier.testTag("settings_clear_cache_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CleaningServices,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Limpiar caché")
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showFilterDialog) {
        OptionPickerDialog(
            title = "Filtro predeterminado",
            options = ScanFilter.entries.map { it.label },
            selectedIndex = ScanFilter.entries.indexOf(preferences.defaultFilter),
            onSelect = { idx ->
                onDefaultFilterChange(ScanFilter.entries[idx])
                showFilterDialog = false
            },
            onDismiss = { showFilterDialog = false }
        )
    }

    if (showPageSizeDialog) {
        OptionPickerDialog(
            title = "Tamaño de página PDF",
            options = PageSizeOption.entries.map { it.label },
            selectedIndex = PageSizeOption.entries.indexOf(preferences.defaultPageSize),
            onSelect = { idx ->
                onDefaultPageSizeChange(PageSizeOption.entries[idx])
                showPageSizeDialog = false
            },
            onDismiss = { showPageSizeDialog = false }
        )
    }

    if (showQualityDialog) {
        OptionPickerDialog(
            title = "Calidad de exportación",
            options = ExportQuality.entries.map { "${it.label} — ${it.description}" },
            selectedIndex = ExportQuality.entries.indexOf(preferences.defaultQuality),
            onSelect = { idx ->
                onDefaultQualityChange(ExportQuality.entries[idx])
                showQualityDialog = false
            },
            onDismiss = { showQualityDialog = false }
        )
    }

    if (showOcrLangDialog) {
        OptionPickerDialog(
            title = "Idioma OCR predeterminado",
            options = OcrLanguage.entries.map { it.displayName },
            selectedIndex = OcrLanguage.entries.indexOf(preferences.defaultOcrLanguage),
            onSelect = { idx ->
                onDefaultOcrLanguageChange(OcrLanguage.entries[idx])
                showOcrLangDialog = false
            },
            onDismiss = { showOcrLangDialog = false }
        )
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingsSelectRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    testTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun OptionPickerDialog(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEachIndexed { idx, label ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(idx) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = idx == selectedIndex, onClick = { onSelect(idx) })
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        }
    )
}
