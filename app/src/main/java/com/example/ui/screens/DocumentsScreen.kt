package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.DocumentEntity
import com.example.data.local.FolderEntity
import com.example.model.SortOrder
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.CreateFolderDialog
import com.example.ui.components.DocumentListCard
import com.example.ui.components.MoveToFolderDialog
import com.example.ui.components.RenameDocumentDialog
import com.example.ui.theme.WarningAmber

@Composable
fun DocumentsScreen(
    documents: List<DocumentEntity>,
    folders: List<FolderEntity>,
    searchQuery: String,
    selectedFolderId: Long?,
    favoritesOnly: Boolean,
    sortOrder: SortOrder,
    onSearchQueryChange: (String) -> Unit,
    onSelectFolder: (Long?) -> Unit,
    onToggleFavoritesOnly: (Boolean) -> Unit,
    onChangeSortOrder: (SortOrder) -> Unit,
    onCreateFolder: (String, Long) -> Unit,
    onDeleteFolder: (Long) -> Unit,
    onScanClick: () -> Unit,
    onOpenDocument: (Long) -> Unit,
    onToggleFavorite: (DocumentEntity) -> Unit,
    onRenameDocument: (Long, String) -> Unit,
    onMoveDocument: (Long, Long?) -> Unit,
    onExportDocument: (Long) -> Unit,
    onOcrDocument: (Long) -> Unit,
    onShareDocument: (Long) -> Unit,
    onPrintDocument: (Long) -> Unit,
    onDeleteDocument: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showCreateFolder by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var moveTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var deleteDocTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var deleteFolderTarget by remember { mutableStateOf<FolderEntity?>(null) }

    val folderNames = remember(folders) { folders.associate { it.id to it.name } }
    val activeFolder = remember(folders, selectedFolderId) { folders.firstOrNull { it.id == selectedFolderId } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = activeFolder?.name ?: if (favoritesOnly) "Favoritos" else "Documentos",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${documents.size} ${if (documents.size == 1) "documento" else "documentos"} · ${sortOrder.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (activeFolder != null) {
                        IconButton(
                            onClick = { deleteFolderTarget = activeFolder },
                            modifier = Modifier.testTag("docs_delete_folder_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Eliminar carpeta",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    IconButton(
                        onClick = { showCreateFolder = true },
                        modifier = Modifier.testTag("docs_create_folder_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CreateNewFolder,
                            contentDescription = "Crear carpeta"
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { sortMenuExpanded = true },
                            modifier = Modifier.testTag("docs_sort_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = "Ordenar documentos"
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false }
                        ) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(order.label) },
                                    trailingIcon = {
                                        if (sortOrder == order) {
                                            Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                    },
                                    onClick = {
                                        onChangeSortOrder(order)
                                        sortMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Search
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Buscar por título o texto reconocido…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "Limpiar búsqueda")
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .testTag("docs_search_input")
            )

            // Folder & Favorites Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedFolderId == null && !favoritesOnly,
                        onClick = {
                            onSelectFolder(null)
                            onToggleFavoritesOnly(false)
                        },
                        label = { Text("Todos") },
                        modifier = Modifier.testTag("filter_chip_all")
                    )
                }
                item {
                    FilterChip(
                        selected = favoritesOnly,
                        onClick = { onToggleFavoritesOnly(!favoritesOnly) },
                        label = { Text("Favoritos") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = WarningAmber,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("filter_chip_favorites")
                    )
                }
                items(folders, key = { it.id }) { folder ->
                    FilterChip(
                        selected = selectedFolderId == folder.id,
                        onClick = {
                            onSelectFolder(if (selectedFolderId == folder.id) null else folder.id)
                        },
                        label = { Text(folder.name) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Folder,
                                contentDescription = null,
                                tint = Color(folder.colorArgb),
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("filter_chip_folder_${folder.id}")
                    )
                }
                item {
                    FilterChip(
                        selected = false,
                        onClick = { showCreateFolder = true },
                        label = { Text("Carpeta") },
                        leadingIcon = { Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }

            if (documents.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "No hay documentos aquí",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Escanea un nuevo documento o cambia los filtros para ver toda tu biblioteca.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(documents, key = { it.id }) { doc ->
                        DocumentListCard(
                            document = doc,
                            folderName = doc.folderId?.let { folderNames[it] },
                            onClick = { onOpenDocument(doc.id) },
                            onToggleFavorite = { onToggleFavorite(doc) },
                            onRename = { renameTarget = doc },
                            onMoveFolder = { moveTarget = doc },
                            onExport = { onExportDocument(doc.id) },
                            onOcr = { onOcrDocument(doc.id) },
                            onShare = { onShareDocument(doc.id) },
                            onPrint = { onPrintDocument(doc.id) },
                            onDelete = { deleteDocTarget = doc }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onScanClick,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("docs_scan_fab")
        ) {
            Icon(Icons.Filled.DocumentScanner, contentDescription = "Escanear documento")
        }
    }

    if (showCreateFolder) {
        CreateFolderDialog(
            onDismiss = { showCreateFolder = false },
            onConfirm = { name, color ->
                onCreateFolder(name, color)
                showCreateFolder = false
            }
        )
    }

    renameTarget?.let { doc ->
        RenameDocumentDialog(
            currentTitle = doc.title,
            onDismiss = { renameTarget = null },
            onConfirm = { newTitle ->
                onRenameDocument(doc.id, newTitle)
                renameTarget = null
            }
        )
    }

    moveTarget?.let { doc ->
        MoveToFolderDialog(
            folders = folders,
            currentFolderId = doc.folderId,
            onDismiss = { moveTarget = null },
            onSelectFolder = { fId ->
                onMoveDocument(doc.id, fId)
                moveTarget = null
            }
        )
    }

    deleteDocTarget?.let { doc ->
        ConfirmDeleteDialog(
            title = "Eliminar documento",
            message = "¿Eliminar «${doc.title}» de forma permanente?",
            onDismiss = { deleteDocTarget = null },
            onConfirm = {
                onDeleteDocument(doc.id)
                deleteDocTarget = null
            }
        )
    }

    deleteFolderTarget?.let { folder ->
        ConfirmDeleteDialog(
            title = "Eliminar carpeta",
            message = "Se eliminará la carpeta «${folder.name}». Los documentos dentro se conservarán en la biblioteca principal.",
            onDismiss = { deleteFolderTarget = null },
            onConfirm = {
                onDeleteFolder(folder.id)
                deleteFolderTarget = null
            }
        )
    }
}
