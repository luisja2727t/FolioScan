package com.example.engine

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.model.ExportFormat
import com.example.model.ExportQuality
import com.example.model.OcrBlockType
import com.example.model.PageSizeOption
import com.example.model.StructuredOcrDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

data class ExportResult(
    val files: List<File>,
    val primaryFile: File,
    val format: ExportFormat,
    val totalBytes: Long
)

/**
 * Genuine multi-format export engine:
 * - PDF (.pdf) via Android native PdfDocument (with A4, A3, Letter, Legal, Original + quality compression)
 * - Word (.docx) via standards-compliant ECMA-376 OpenXML ZIP archive (titles, subtitles, paragraphs, tables)
 * - Legacy Word (.doc) via Word-compatible RTF 1.9 stream with Unicode & table support
 * - Rich Text (.rtf) via full RTF 1.9 specification with Unicode escapes
 * - Plain Text (.txt) in UTF-8
 * - Images (.jpg, .png)
 * - Native Android PrintManager integration & FileProvider sharing
 */
object DocumentExportEngine {

    suspend fun exportDocument(
        outputDir: File,
        fileName: String,
        format: ExportFormat,
        imagePaths: List<String>,
        structuredOcr: StructuredOcrDocument?,
        pageSize: PageSizeOption,
        quality: ExportQuality
    ): ExportResult = withContext(Dispatchers.IO) {
        outputDir.mkdirs()
        val safeBase = sanitizeFileName(fileName)

        when (format) {
            ExportFormat.PDF -> {
                val outFile = File(outputDir, "$safeBase.pdf")
                generatePdf(imagePaths, outFile, pageSize, quality)
                ExportResult(listOf(outFile), outFile, format, outFile.length())
            }

            ExportFormat.DOCX -> {
                val doc = structuredOcr ?: StructuredOcrDocument.fromEditedText(safeBase, "")
                val outFile = File(outputDir, "$safeBase.docx")
                generateDocx(doc, outFile)
                ExportResult(listOf(outFile), outFile, format, outFile.length())
            }

            ExportFormat.DOC -> {
                val doc = structuredOcr ?: StructuredOcrDocument.fromEditedText(safeBase, "")
                val outFile = File(outputDir, "$safeBase.doc")
                generateRtfOrDoc(doc, outFile, isLegacyDoc = true)
                ExportResult(listOf(outFile), outFile, format, outFile.length())
            }

            ExportFormat.RTF -> {
                val doc = structuredOcr ?: StructuredOcrDocument.fromEditedText(safeBase, "")
                val outFile = File(outputDir, "$safeBase.rtf")
                generateRtfOrDoc(doc, outFile, isLegacyDoc = false)
                ExportResult(listOf(outFile), outFile, format, outFile.length())
            }

            ExportFormat.TXT -> {
                val doc = structuredOcr ?: StructuredOcrDocument.fromEditedText(safeBase, "")
                val outFile = File(outputDir, "$safeBase.txt")
                generateTxt(doc, outFile)
                ExportResult(listOf(outFile), outFile, format, outFile.length())
            }

            ExportFormat.JPG -> {
                val files = exportImages(imagePaths, outputDir, safeBase, isPng = false, quality = quality)
                val primary = files.first()
                ExportResult(files, primary, format, files.sumOf { it.length() })
            }

            ExportFormat.PNG -> {
                val files = exportImages(imagePaths, outputDir, safeBase, isPng = true, quality = quality)
                val primary = files.first()
                ExportResult(files, primary, format, files.sumOf { it.length() })
            }
        }
    }

    fun generatePdf(
        imagePaths: List<String>,
        outputFile: File,
        pageSize: PageSizeOption,
        quality: ExportQuality
    ): File {
        outputFile.parentFile?.mkdirs()
        val pdfDocument = PdfDocument()
        try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            imagePaths.forEachIndexed { index, path ->
                val srcFile = File(path)
                val rawBmp = ImageProcessingEngine.decodeSampledBitmapFromFile(
                    srcFile,
                    quality.maxDimensionPx
                ) ?: return@forEachIndexed

                // Re-encode through JPEG compression when quality < 95 to genuinely compress PDF size
                val compressedBmp = if (quality != ExportQuality.HIGH) {
                    val baos = ByteArrayOutputStream()
                    rawBmp.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, baos)
                    rawBmp.recycle()
                    val bytes = baos.toByteArray()
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                } else {
                    rawBmp
                }

                val isLandscape = compressedBmp.width > compressedBmp.height
                val (pageW, pageH) = if (pageSize == PageSizeOption.ORIGINAL) {
                    val scale = min(1f, 1200f / maxOf(compressedBmp.width, compressedBmp.height).toFloat())
                    Pair(
                        (compressedBmp.width * scale).roundToInt().coerceAtLeast(200),
                        (compressedBmp.height * scale).roundToInt().coerceAtLeast(200)
                    )
                } else {
                    if (isLandscape) {
                        Pair(pageSize.heightPt, pageSize.widthPt)
                    } else {
                        Pair(pageSize.widthPt, pageSize.heightPt)
                    }
                }

                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create()
                val page = pdfDocument.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                val margin = if (pageSize == PageSizeOption.ORIGINAL) 0f else 18f
                val availW = pageW - margin * 2f
                val availH = pageH - margin * 2f
                val scale = min(availW / compressedBmp.width.toFloat(), availH / compressedBmp.height.toFloat())
                val drawW = compressedBmp.width * scale
                val drawH = compressedBmp.height * scale
                val left = (pageW - drawW) / 2f
                val top = (pageH - drawH) / 2f

                canvas.drawBitmap(
                    compressedBmp,
                    Rect(0, 0, compressedBmp.width, compressedBmp.height),
                    RectF(left, top, left + drawW, top + drawH),
                    paint
                )
                pdfDocument.finishPage(page)
                compressedBmp.recycle()
            }

            FileOutputStream(outputFile).use { fos ->
                pdfDocument.writeTo(fos)
            }
        } finally {
            pdfDocument.close()
        }
        return outputFile
    }

    /**
     * Generates a standards-compliant ECMA-376 OpenXML Word (.docx) file.
     */
    fun generateDocx(doc: StructuredOcrDocument, outputFile: File): File {
        outputFile.parentFile?.mkdirs()

        val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

        val rootRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val docRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
    <w:rPr>
      <w:rFonts w:ascii="Calibri" w:hAnsi="Calibri"/>
      <w:sz w:val="22"/>
      <w:color w:val="1F2937"/>
    </w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:name w:val="heading 1"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:spacing w:before="240" w:after="120"/></w:pPr>
    <w:rPr>
      <w:b/>
      <w:sz w:val="34"/>
      <w:color w:val="111827"/>
    </w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading2">
    <w:name w:val="heading 2"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:spacing w:before="180" w:after="80"/></w:pPr>
    <w:rPr>
      <w:b/>
      <w:sz w:val="26"/>
      <w:color w:val="1B6EF3"/>
    </w:rPr>
  </w:style>
</w:styles>"""

        val bodyBuilder = StringBuilder()
        doc.pages.forEachIndexed { pageIdx, page ->
            if (pageIdx > 0) {
                bodyBuilder.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
            }
            if (page.blocks.isEmpty() && page.rawText.isNotBlank()) {
                page.rawText.lines().forEach { line ->
                    bodyBuilder.append(buildDocxParagraph(line, "Normal"))
                }
            } else {
                page.blocks.forEach { block ->
                    when (block.type) {
                        OcrBlockType.TITLE -> bodyBuilder.append(buildDocxParagraph(block.text, "Heading1"))
                        OcrBlockType.SUBTITLE -> bodyBuilder.append(buildDocxParagraph(block.text, "Heading2"))
                        OcrBlockType.PARAGRAPH -> bodyBuilder.append(buildDocxParagraph(block.text, "Normal"))
                        OcrBlockType.TABLE -> bodyBuilder.append(buildDocxTable(block.tableRows))
                    }
                }
            }
        }

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    $bodyBuilder
    <w:sectPr>
      <w:pgSz w:w="11906" w:h="16838"/>
      <w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440"/>
    </w:sectPr>
  </w:body>
</w:document>"""

        ZipOutputStream(FileOutputStream(outputFile)).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", contentTypesXml)
            writeZipEntry(zip, "_rels/.rels", rootRelsXml)
            writeZipEntry(zip, "word/_rels/document.xml.rels", docRelsXml)
            writeZipEntry(zip, "word/styles.xml", stylesXml)
            writeZipEntry(zip, "word/document.xml", documentXml)
        }
        return outputFile
    }

    private fun buildDocxParagraph(text: String, styleId: String): String {
        val lines = text.lines()
        val runs = lines.mapIndexed { idx, line ->
            val br = if (idx > 0) "<w:br/>" else ""
            """<w:r>$br<w:t xml:space="preserve">${escapeXml(line)}</w:t></w:r>"""
        }.joinToString("")
        return """<w:p><w:pPr><w:pStyle w:val="$styleId"/><w:spacing w:after="120"/></w:pPr>$runs</w:p>"""
    }

    private fun buildDocxTable(rows: List<List<String>>): String {
        if (rows.isEmpty()) return ""
        val colCount = rows.maxOf { it.size }.coerceAtLeast(1)
        val colWidthTwips = 9000 / colCount
        val sb = StringBuilder()
        sb.append(
            """<w:tbl><w:tblPr>
            <w:tblW w:w="9000" w:type="dxa"/>
            <w:tblBorders>
              <w:top w:val="single" w:sz="4" w:space="0" w:color="CBD5E1"/>
              <w:left w:val="single" w:sz="4" w:space="0" w:color="CBD5E1"/>
              <w:bottom w:val="single" w:sz="4" w:space="0" w:color="CBD5E1"/>
              <w:right w:val="single" w:sz="4" w:space="0" w:color="CBD5E1"/>
              <w:insideH w:val="single" w:sz="4" w:space="0" w:color="E2E8F0"/>
              <w:insideV w:val="single" w:sz="4" w:space="0" w:color="E2E8F0"/>
            </w:tblBorders>
            </w:tblPr>"""
        )
        rows.forEachIndexed { rowIdx, row ->
            sb.append("<w:tr>")
            for (c in 0 until colCount) {
                val cellText = row.getOrNull(c).orEmpty()
                val boldTag = if (rowIdx == 0) "<w:rPr><w:b/></w:rPr>" else ""
                sb.append(
                    """<w:tc><w:tcPr><w:tcW w:w="$colWidthTwips" w:type="dxa"/></w:tcPr>
                    <w:p><w:r>$boldTag<w:t xml:space="preserve">${escapeXml(cellText)}</w:t></w:r></w:p></w:tc>"""
                )
            }
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl><w:p/>")
        return sb.toString()
    }

    /**
     * Generates a standards-compliant RTF 1.9 document (also natively opened by Microsoft Word as .doc).
     */
    fun generateRtfOrDoc(doc: StructuredOcrDocument, outputFile: File, isLegacyDoc: Boolean): File {
        outputFile.parentFile?.mkdirs()
        val sb = StringBuilder()
        sb.append("{\\rtf1\\ansi\\ansicpg1252\\deff0\\nouicompat\n")
        sb.append("{\\fonttbl{\\f0\\fnil\\fcharset0 Calibri;}}\n")
        sb.append("{\\colortbl ;\\red17\\green24\\blue39;\\red27\\green110\\blue243;}\n")
        if (isLegacyDoc) {
            sb.append("{\\info{\\title ${escapeRtf(doc.title)}}{\\author FolioScan}}\n")
        }
        sb.append("\\viewkind4\\uc1\\pard\\cf1\\f0\\fs22\n")

        doc.pages.forEachIndexed { pageIdx, page ->
            if (pageIdx > 0) sb.append("\\page\n")
            if (page.blocks.isEmpty() && page.rawText.isNotBlank()) {
                sb.append(escapeRtf(page.rawText)).append("\\par\n")
            } else {
                page.blocks.forEach { block ->
                    when (block.type) {
                        OcrBlockType.TITLE -> {
                            sb.append("\\pard\\sa160\\sb120\\b\\fs34\\cf1 ")
                                .append(escapeRtf(block.text))
                                .append("\\b0\\fs22\\par\n")
                        }
                        OcrBlockType.SUBTITLE -> {
                            sb.append("\\pard\\sa120\\sb100\\b\\fs26\\cf2 ")
                                .append(escapeRtf(block.text))
                                .append("\\b0\\fs22\\cf1\\par\n")
                        }
                        OcrBlockType.PARAGRAPH -> {
                            sb.append("\\pard\\sa120\\fs22\\cf1 ")
                                .append(escapeRtf(block.text))
                                .append("\\par\n")
                        }
                        OcrBlockType.TABLE -> {
                            val colCount = block.tableRows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                            val colWidth = 9000 / colCount
                            block.tableRows.forEachIndexed { rIdx, row ->
                                sb.append("\\trowd\\trgaph108")
                                for (c in 1..colCount) {
                                    sb.append("\\cellx${c * colWidth}")
                                }
                                sb.append("\n")
                                for (c in 0 until colCount) {
                                    val cell = row.getOrNull(c).orEmpty()
                                    if (rIdx == 0) {
                                        sb.append("\\pard\\intbl\\b ").append(escapeRtf(cell)).append("\\b0\\cell ")
                                    } else {
                                        sb.append("\\pard\\intbl ").append(escapeRtf(cell)).append("\\cell ")
                                    }
                                }
                                sb.append("\\row\n")
                            }
                            sb.append("\\pard\\par\n")
                        }
                    }
                }
            }
        }
        sb.append("}")

        outputFile.writeText(sb.toString(), StandardCharsets.US_ASCII)
        return outputFile
    }

    fun generateTxt(doc: StructuredOcrDocument, outputFile: File): File {
        outputFile.parentFile?.mkdirs()
        val content = doc.pages.mapIndexed { idx, page ->
            val body = if (page.blocks.isNotEmpty()) {
                page.blocks.joinToString("\n\n") { it.text }
            } else {
                page.rawText
            }
            if (doc.pages.size > 1) "=== Página ${idx + 1} ===\n\n$body" else body
        }.joinToString("\n\n")
        outputFile.writeText(content, StandardCharsets.UTF_8)
        return outputFile
    }

    private fun exportImages(
        imagePaths: List<String>,
        outputDir: File,
        safeBase: String,
        isPng: Boolean,
        quality: ExportQuality
    ): List<File> {
        val ext = if (isPng) "png" else "jpg"
        return imagePaths.mapIndexedNotNull { idx, path ->
            val bmp = ImageProcessingEngine.decodeSampledBitmapFromFile(File(path), quality.maxDimensionPx)
                ?: return@mapIndexedNotNull null
            val suffix = if (imagePaths.size > 1) "_p${idx + 1}" else ""
            val dest = File(outputDir, "${safeBase}${suffix}.$ext")
            try {
                if (isPng) {
                    ImageProcessingEngine.saveBitmapPng(bmp, dest)
                } else {
                    ImageProcessingEngine.saveBitmapJpeg(bmp, dest, quality.jpegQuality)
                }
                dest
            } finally {
                bmp.recycle()
            }
        }
    }

    fun copyFileToUri(context: Context, sourceFile: File, targetUri: Uri): Boolean {
        return try {
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareFiles(context: Context, files: List<File>, mimeType: String, chooserTitle: String) {
        if (files.isEmpty()) return
        val authority = "${context.packageName}.fileprovider"
        val uris = ArrayList(
            files.map { file ->
                FileProvider.getUriForFile(context, authority, file)
            }
        )

        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun printDocument(
        context: Context,
        jobName: String,
        imagePaths: List<String>,
        pageSize: PageSizeOption
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            private var tempPdf: File? = null

            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(imagePaths.size.coerceAtLeast(1))
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    val out = File(context.cacheDir, "print_temp_${System.currentTimeMillis()}.pdf")
                    tempPdf = out
                    generatePdf(imagePaths, out, pageSize, ExportQuality.HIGH)
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onWriteCancelled()
                        out.delete()
                        return
                    }
                    FileOutputStream(destination.fileDescriptor).use { fos ->
                        out.inputStream().use { input -> input.copyTo(fos) }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                } finally {
                    tempPdf?.delete()
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
    }

    private fun escapeXml(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> if (ch.code >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun escapeRtf(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '{' -> sb.append("\\{")
                '}' -> sb.append("\\}")
                '\n' -> sb.append("\\line ")
                '\r' -> Unit
                else -> {
                    if (ch.code in 32..126) {
                        sb.append(ch)
                    } else {
                        val signed = ch.code.toShort().toInt()
                        sb.append("\\u").append(signed).append("?")
                    }
                }
            }
        }
        return sb.toString()
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").trim('.')
        return cleaned.ifBlank { "FolioScan_${System.currentTimeMillis()}" }
    }
}
