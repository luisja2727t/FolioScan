package com.example.engine

import com.example.data.local.DocumentWithPages
import com.example.model.DocumentQuad
import com.example.model.ExportQuality
import com.example.model.PageSizeOption
import com.example.model.ScanFilter
import com.example.model.WorkingPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class PdfCompressionReport(
    val outputFile: File,
    val originalBytes: Long,
    val compressedBytes: Long
)

/**
 * Complete offline PDF toolset operating on local library documents:
 * - Merge multiple documents into a new combined PDF document
 * - Split a document by selected page indices (1-based)
 * - Compress PDF with selectable quality and real before/after byte report
 * - Change PDF page size (A4, A3, Carta, Legal, Original)
 */
object PdfToolsEngine {

    suspend fun mergeDocuments(
        documents: List<DocumentWithPages>,
        workingDir: File
    ): List<WorkingPage> = withContext(Dispatchers.IO) {
        workingDir.mkdirs()
        val combined = mutableListOf<WorkingPage>()
        documents.forEach { dwp ->
            dwp.orderedPages.forEach { page ->
                val newId = UUID.randomUUID().toString().take(8)
                val origDest = File(workingDir, "merge_${newId}_orig.jpg")
                val procDest = File(workingDir, "merge_${newId}_proc.jpg")
                val origSrc = File(page.originalImagePath)
                val procSrc = File(page.processedImagePath)
                if (origSrc.exists()) origSrc.copyTo(origDest, overwrite = true)
                if (procSrc.exists()) procSrc.copyTo(procDest, overwrite = true)
                else if (origDest.exists()) origDest.copyTo(procDest, overwrite = true)

                combined.add(
                    WorkingPage(
                        id = newId,
                        originalImagePath = origDest.absolutePath,
                        processedImagePath = procDest.absolutePath,
                        quad = DocumentQuad.fromSerializedString(page.quadSerialized),
                        filter = ScanFilter.fromKey(page.filterKey),
                        brightness = page.brightness,
                        contrast = page.contrast,
                        rotation90 = page.rotation90,
                        freeRotation = page.freeRotation,
                        ocrText = page.ocrText
                    )
                )
            }
        }
        combined
    }

    suspend fun splitPages(
        source: DocumentWithPages,
        selectedZeroBasedIndices: Set<Int>,
        workingDir: File
    ): List<WorkingPage> = withContext(Dispatchers.IO) {
        workingDir.mkdirs()
        source.orderedPages.filterIndexed { index, _ -> index in selectedZeroBasedIndices }.map { page ->
            val newId = UUID.randomUUID().toString().take(8)
            val origDest = File(workingDir, "split_${newId}_orig.jpg")
            val procDest = File(workingDir, "split_${newId}_proc.jpg")
            val origSrc = File(page.originalImagePath)
            val procSrc = File(page.processedImagePath)
            if (origSrc.exists()) origSrc.copyTo(origDest, overwrite = true)
            if (procSrc.exists()) procSrc.copyTo(procDest, overwrite = true)
            else if (origDest.exists()) origDest.copyTo(procDest, overwrite = true)

            WorkingPage(
                id = newId,
                originalImagePath = origDest.absolutePath,
                processedImagePath = procDest.absolutePath,
                quad = DocumentQuad.fromSerializedString(page.quadSerialized),
                filter = ScanFilter.fromKey(page.filterKey),
                brightness = page.brightness,
                contrast = page.contrast,
                rotation90 = page.rotation90,
                freeRotation = page.freeRotation,
                ocrText = page.ocrText
            )
        }
    }

    suspend fun compressDocumentPdf(
        source: DocumentWithPages,
        exportsDir: File,
        pageSize: PageSizeOption,
        targetQuality: ExportQuality
    ): PdfCompressionReport = withContext(Dispatchers.IO) {
        val imagePaths = source.orderedPages.map { it.processedImagePath }
        val existingPdf = source.document.exportedPdfPath.takeIf { it.isNotBlank() }?.let(::File)
        val baselineBytes = if (existingPdf != null && existingPdf.exists()) {
            existingPdf.length()
        } else {
            // Measure high-quality baseline if no PDF was saved yet
            val highTemp = File(exportsDir, "_baseline_${System.currentTimeMillis()}.pdf")
            DocumentExportEngine.generatePdf(imagePaths, highTemp, pageSize, ExportQuality.HIGH)
            val len = highTemp.length()
            highTemp.delete()
            len
        }

        val safeName = DocumentExportEngine.sanitizeFileName("${source.document.title}_comprimido")
        val outFile = File(exportsDir, "$safeName.pdf")
        DocumentExportEngine.generatePdf(imagePaths, outFile, pageSize, targetQuality)

        PdfCompressionReport(
            outputFile = outFile,
            originalBytes = baselineBytes,
            compressedBytes = outFile.length()
        )
    }

    suspend fun resizeDocumentPdf(
        source: DocumentWithPages,
        exportsDir: File,
        newPageSize: PageSizeOption,
        quality: ExportQuality
    ): File = withContext(Dispatchers.IO) {
        val imagePaths = source.orderedPages.map { it.processedImagePath }
        val safeName = DocumentExportEngine.sanitizeFileName("${source.document.title}_${newPageSize.key.uppercase()}")
        val outFile = File(exportsDir, "$safeName.pdf")
        DocumentExportEngine.generatePdf(imagePaths, outFile, newPageSize, quality)
        outFile
    }
}
