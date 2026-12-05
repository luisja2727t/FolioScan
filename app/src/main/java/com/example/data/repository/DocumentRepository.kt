package com.example.data.repository

import android.content.Context
import com.example.data.local.DocumentEntity
import com.example.data.local.DocumentWithPages
import com.example.data.local.FolderEntity
import com.example.data.local.PageEntity
import com.example.data.local.ScannerDao
import com.example.model.WorkingPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class DocumentRepository(
    private val context: Context,
    private val dao: ScannerDao
) {
    val allFolders: Flow<List<FolderEntity>> = dao.observeAllFolders()
    val allDocuments: Flow<List<DocumentEntity>> = dao.observeAllDocuments()

    fun documentsDir(): File = File(context.filesDir, "documents").apply { mkdirs() }
    fun exportsDir(): File = File(context.filesDir, "exports").apply { mkdirs() }
    fun workingDir(): File = File(context.cacheDir, "working").apply { mkdirs() }
    fun sharedCacheDir(): File = File(context.cacheDir, "shared").apply { mkdirs() }

    fun observeDocumentWithPages(documentId: Long): Flow<DocumentWithPages?> =
        dao.observeDocumentWithPages(documentId)

    suspend fun getDocumentWithPages(documentId: Long): DocumentWithPages? =
        dao.getDocumentWithPages(documentId)

    suspend fun createFolder(name: String, colorArgb: Long = 0xFF1B6EF3L): Long {
        val clean = name.trim()
        if (clean.isEmpty()) return -1L
        return dao.insertFolder(FolderEntity(name = clean, colorArgb = colorArgb))
    }

    suspend fun renameFolder(folder: FolderEntity, newName: String) {
        val clean = newName.trim()
        if (clean.isNotEmpty()) {
            dao.updateFolder(folder.copy(name = clean))
        }
    }

    suspend fun deleteFolder(folderId: Long) {
        dao.deleteFolderById(folderId)
    }

    suspend fun saveWorkingDocument(
        existingDocumentId: Long?,
        title: String,
        folderId: Long?,
        pages: List<WorkingPage>,
        exportedPdfPath: String = "",
        extractedTextOverride: String? = null
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existingDoc = existingDocumentId?.let { dao.getDocumentById(it) }
        val docId = if (existingDoc != null) {
            dao.updateDocument(
                existingDoc.copy(
                    title = title.ifBlank { existingDoc.title },
                    folderId = folderId,
                    updatedAt = now,
                    pageCount = pages.size
                )
            )
            existingDoc.id
        } else {
            dao.insertDocument(
                DocumentEntity(
                    title = title.ifBlank { "Documento escaneado" },
                    folderId = folderId,
                    createdAt = now,
                    updatedAt = now,
                    pageCount = pages.size
                )
            )
        }

        val docFolder = File(documentsDir(), "doc_$docId").apply { mkdirs() }
        val persistedPages = mutableListOf<PageEntity>()
        val keepFiles = mutableSetOf<String>()

        pages.forEachIndexed { index, wp ->
            val origSrc = File(wp.originalImagePath)
            val procSrc = File(wp.processedImagePath)

            val origDest = File(docFolder, "page_${wp.id}_orig.jpg")
            val procDest = File(docFolder, "page_${wp.id}_proc.jpg")

            if (origSrc.exists() && origSrc.absolutePath != origDest.absolutePath) {
                origSrc.copyTo(origDest, overwrite = true)
            }
            if (procSrc.exists() && procSrc.absolutePath != procDest.absolutePath) {
                procSrc.copyTo(procDest, overwrite = true)
            } else if (!procDest.exists() && origDest.exists()) {
                origDest.copyTo(procDest, overwrite = true)
            }

            keepFiles.add(origDest.absolutePath)
            keepFiles.add(procDest.absolutePath)

            persistedPages.add(
                PageEntity(
                    documentId = docId,
                    pageOrder = index,
                    originalImagePath = origDest.absolutePath,
                    processedImagePath = procDest.absolutePath,
                    filterKey = wp.filter.key,
                    brightness = wp.brightness,
                    contrast = wp.contrast,
                    rotation90 = wp.rotation90,
                    freeRotation = wp.freeRotation,
                    quadSerialized = wp.quad.toSerializedString(),
                    ocrText = wp.ocrText
                )
            )
        }

        dao.deletePagesForDocument(docId)
        dao.insertPages(persistedPages)

        // Clean orphan page images in this document's folder
        docFolder.listFiles()?.forEach { file ->
            if (file.absolutePath !in keepFiles && !file.name.endsWith(".pdf")) {
                file.delete()
            }
        }

        val combinedOcr = extractedTextOverride ?: persistedPages
            .mapNotNull { it.ocrText.takeIf(String::isNotBlank) }
            .joinToString("\n\n")

        val finalPdfPath = exportedPdfPath.ifBlank { existingDoc?.exportedPdfPath.orEmpty() }
        val totalSize = calculateDirectorySize(docFolder) +
            (finalPdfPath.takeIf { it.isNotBlank() }?.let { File(it).takeIf(File::exists)?.length() } ?: 0L)

        val refreshedDoc = dao.getDocumentById(docId)
        if (refreshedDoc != null) {
            dao.updateDocument(
                refreshedDoc.copy(
                    title = title.ifBlank { refreshedDoc.title },
                    folderId = folderId,
                    updatedAt = now,
                    pageCount = persistedPages.size,
                    coverImagePath = persistedPages.firstOrNull()?.processedImagePath.orEmpty(),
                    extractedText = combinedOcr.ifBlank { refreshedDoc.extractedText },
                    exportedPdfPath = finalPdfPath,
                    fileSizeBytes = totalSize
                )
            )
        }

        docId
    }

    suspend fun renameDocument(documentId: Long, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isNotEmpty()) {
            dao.renameDocument(documentId, clean)
        }
    }

    suspend fun moveDocumentToFolder(documentId: Long, folderId: Long?) {
        dao.moveDocumentToFolder(documentId, folderId)
    }

    suspend fun toggleFavorite(documentId: Long, isFavorite: Boolean) {
        dao.setDocumentFavorite(documentId, isFavorite)
    }

    suspend fun updateDocumentOcr(documentId: Long, fullText: String, perPageText: Map<Long, String> = emptyMap()) {
        withContext(Dispatchers.IO) {
            if (perPageText.isNotEmpty()) {
                val pages = dao.getPagesForDocument(documentId)
                pages.forEach { page ->
                    val updated = perPageText[page.id]
                    if (updated != null) {
                        dao.updatePage(page.copy(ocrText = updated))
                    }
                }
            }
            dao.updateDocumentOcrText(documentId, fullText)
        }
    }

    suspend fun updateDocumentPdfPath(documentId: Long, pdfPath: String) = withContext(Dispatchers.IO) {
        val doc = dao.getDocumentById(documentId) ?: return@withContext
        val docFolder = File(documentsDir(), "doc_$documentId")
        val size = calculateDirectorySize(docFolder) + (File(pdfPath).takeIf(File::exists)?.length() ?: 0L)
        dao.updateDocument(
            doc.copy(
                exportedPdfPath = pdfPath,
                fileSizeBytes = size,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteDocument(documentId: Long) = withContext(Dispatchers.IO) {
        val doc = dao.getDocumentById(documentId)
        dao.deleteDocumentById(documentId)
        File(documentsDir(), "doc_$documentId").deleteRecursively()
        if (doc != null && doc.exportedPdfPath.isNotBlank()) {
            File(doc.exportedPdfPath).delete()
        }
    }

    suspend fun deletePageFromDocument(documentId: Long, pageId: Long) = withContext(Dispatchers.IO) {
        val remaining = dao.getPagesForDocument(documentId).filter { it.id != pageId }
        if (remaining.isEmpty()) {
            deleteDocument(documentId)
            return@withContext
        }
        dao.deletePageById(pageId)
        remaining.forEachIndexed { idx, p ->
            dao.updatePage(p.copy(pageOrder = idx))
        }
        val doc = dao.getDocumentById(documentId) ?: return@withContext
        dao.updateDocument(
            doc.copy(
                pageCount = remaining.size,
                coverImagePath = remaining.first().processedImagePath,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun reorderPages(documentId: Long, orderedPageIds: List<Long>) = withContext(Dispatchers.IO) {
        val current = dao.getPagesForDocument(documentId).associateBy { it.id }
        val reordered = orderedPageIds.mapIndexedNotNull { idx, id ->
            current[id]?.copy(pageOrder = idx)
        }
        reordered.forEach { dao.updatePage(it) }
        val doc = dao.getDocumentById(documentId) ?: return@withContext
        dao.updateDocument(
            doc.copy(
                pageCount = reordered.size,
                coverImagePath = reordered.firstOrNull()?.processedImagePath.orEmpty(),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun getLocalStorageUsageBytes(): Long = withContext(Dispatchers.IO) {
        calculateDirectorySize(documentsDir()) +
            calculateDirectorySize(exportsDir()) +
            calculateDirectorySize(workingDir()) +
            calculateDirectorySize(sharedCacheDir())
    }

    suspend fun clearTemporaryCache(): Long = withContext(Dispatchers.IO) {
        val freed = calculateDirectorySize(workingDir()) + calculateDirectorySize(sharedCacheDir())
        workingDir().deleteRecursively()
        workingDir().mkdirs()
        sharedCacheDir().deleteRecursively()
        sharedCacheDir().mkdirs()
        freed
    }

    private fun calculateDirectorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
