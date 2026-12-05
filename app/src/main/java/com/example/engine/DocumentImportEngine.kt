package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Xml
import com.example.model.DocumentQuad
import com.example.model.ScanFilter
import com.example.model.WorkingPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.ZipInputStream

data class ImportedDocumentResult(
    val suggestedTitle: String,
    val pages: List<WorkingPage>,
    val extractedText: String
)

/**
 * Genuine file importer supporting PDF, DOCX, DOC, RTF, TXT, JPG, and PNG from Android storage (SAF / Photo Picker).
 */
object DocumentImportEngine {

    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        workingDir: File,
        autoDetectEdgesForImages: Boolean,
        defaultFilter: ScanFilter
    ): ImportedDocumentResult? = withContext(Dispatchers.IO) {
        workingDir.mkdirs()
        val displayName = resolveDisplayName(context, uri)
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val baseTitle = displayName.substringBeforeLast('.').ifBlank { "Documento importado" }

        when {
            mime == "application/pdf" || ext == "pdf" -> {
                importPdf(context, uri, workingDir, baseTitle)
            }
            mime.contains("wordprocessingml") || ext == "docx" -> {
                importDocx(context, uri, workingDir, baseTitle)
            }
            mime == "application/msword" || ext == "doc" || mime.contains("rtf") || ext == "rtf" -> {
                importDocOrRtf(context, uri, workingDir, baseTitle)
            }
            mime.startsWith("text/") || ext == "txt" -> {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                renderTextDocumentToWorkingPages(text, workingDir, baseTitle)
            }
            mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp") -> {
                importSingleImage(context, uri, workingDir, baseTitle, autoDetectEdgesForImages, defaultFilter)
            }
            else -> null
        }
    }

    suspend fun importImages(
        context: Context,
        uris: List<Uri>,
        workingDir: File,
        autoDetectEdges: Boolean,
        defaultFilter: ScanFilter
    ): List<WorkingPage> = withContext(Dispatchers.IO) {
        workingDir.mkdirs()
        uris.mapNotNull { uri ->
            val pageId = UUID.randomUUID().toString().take(8)
            val origFile = File(workingDir, "imp_${pageId}_orig.jpg")
            val procFile = File(workingDir, "imp_${pageId}_proc.jpg")
            val ok = ImageProcessingEngine.copyUriToWorkingFile(context, uri, origFile)
            if (!ok) return@mapNotNull null

            val quad = if (autoDetectEdges) {
                val bmp = ImageProcessingEngine.decodeSampledBitmapFromFile(origFile, 600)
                val res = bmp?.let {
                    val detected = EdgeDetectionEngine.detectFromBitmap(it)
                    it.recycle()
                    if (detected.detected) detected.quad else DocumentQuad.FULL_FRAME
                } ?: DocumentQuad.FULL_FRAME
                res
            } else {
                DocumentQuad.FULL_FRAME
            }

            ImageProcessingEngine.processPageToFile(
                originalPath = origFile.absolutePath,
                outputFile = procFile,
                quad = quad,
                filter = defaultFilter
            )

            WorkingPage(
                id = pageId,
                originalImagePath = origFile.absolutePath,
                processedImagePath = procFile.absolutePath,
                quad = quad,
                filter = defaultFilter
            )
        }
    }

    private suspend fun importSingleImage(
        context: Context,
        uri: Uri,
        workingDir: File,
        title: String,
        autoDetectEdges: Boolean,
        defaultFilter: ScanFilter
    ): ImportedDocumentResult? {
        val pages = importImages(context, listOf(uri), workingDir, autoDetectEdges, defaultFilter)
        if (pages.isEmpty()) return null
        return ImportedDocumentResult(title, pages, "")
    }

    private fun importPdf(
        context: Context,
        uri: Uri,
        workingDir: File,
        title: String
    ): ImportedDocumentResult? {
        val tempPdf = File(workingDir, "import_${System.currentTimeMillis()}.pdf")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempPdf).use { out -> input.copyTo(out) }
            } ?: return null

            val pfd = android.os.ParcelFileDescriptor.open(tempPdf, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            val pages = mutableListOf<WorkingPage>()
            pfd.use { fd ->
                PdfRenderer(fd).use { renderer ->
                    val maxPages = renderer.pageCount.coerceAtMost(40)
                    for (i in 0 until maxPages) {
                        renderer.openPage(i).use { page ->
                            val scale = (1400f / maxOf(page.width, page.height).coerceAtLeast(1)).coerceIn(1f, 2.5f)
                            val bmpW = (page.width * scale).toInt().coerceIn(300, 1800)
                            val bmpH = (page.height * scale).toInt().coerceIn(300, 2400)
                            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(bitmap)
                            canvas.drawColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            val pageId = UUID.randomUUID().toString().take(8)
                            val origFile = File(workingDir, "pdf_${pageId}_orig.jpg")
                            val procFile = File(workingDir, "pdf_${pageId}_proc.jpg")
                            ImageProcessingEngine.saveBitmapJpeg(bitmap, origFile, 90)
                            origFile.copyTo(procFile, overwrite = true)
                            bitmap.recycle()

                            pages.add(
                                WorkingPage(
                                    id = pageId,
                                    originalImagePath = origFile.absolutePath,
                                    processedImagePath = procFile.absolutePath,
                                    quad = DocumentQuad.FULL_FRAME,
                                    filter = ScanFilter.ORIGINAL
                                )
                            )
                        }
                    }
                }
            }
            tempPdf.delete()
            return if (pages.isNotEmpty()) ImportedDocumentResult(title, pages, "") else null
        } catch (_: Exception) {
            tempPdf.delete()
            return null
        }
    }

    /**
     * Parses a real OpenXML .docx archive (word/document.xml) using ZipInputStream + XmlPullParser.
     */
    private fun importDocx(
        context: Context,
        uri: Uri,
        workingDir: File,
        title: String
    ): ImportedDocumentResult? {
        val textBuilder = StringBuilder()
        try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ZipInputStream(stream).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (entry.name == "word/document.xml") {
                            val parser = Xml.newPullParser()
                            parser.setInput(zip, "UTF-8")
                            var event = parser.eventType
                            while (event != XmlPullParser.END_DOCUMENT) {
                                when (event) {
                                    XmlPullParser.START_TAG -> {
                                        val localName = parser.name.substringAfter(':')
                                        when (localName) {
                                            "t" -> textBuilder.append(parser.nextText())
                                            "tab" -> textBuilder.append("    ")
                                            "br" -> textBuilder.append("\n")
                                        }
                                    }
                                    XmlPullParser.END_TAG -> {
                                        val localName = parser.name.substringAfter(':')
                                        if (localName == "p") textBuilder.append("\n")
                                        if (localName == "tc") textBuilder.append(" | ")
                                        if (localName == "tr") textBuilder.append("\n")
                                    }
                                }
                                event = parser.next()
                            }
                            break
                        }
                        entry = zip.nextEntry
                    }
                }
            }
        } catch (_: Exception) {
            return null
        }

        val extracted = textBuilder.toString().replace(Regex("\\n{3,}"), "\n\n").trim()
        return renderTextDocumentToWorkingPages(
            text = extracted.ifBlank { "(Documento DOCX sin texto extraíble)" },
            workingDir = workingDir,
            title = title
        )
    }

    /**
     * Parses RTF / Word-compatible .doc files and extracts readable text from legacy .doc streams.
     */
    private fun importDocOrRtf(
        context: Context,
        uri: Uri,
        workingDir: File,
        title: String
    ): ImportedDocumentResult? {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val header = rawBytes.take(16).toByteArray().toString(StandardCharsets.US_ASCII)
        val extracted = if (header.startsWith("{\\rtf")) {
            parseRtfToPlainText(String(rawBytes, StandardCharsets.ISO_8859_1))
        } else {
            extractReadableTextFromBinaryDoc(rawBytes)
        }
        return renderTextDocumentToWorkingPages(
            text = extracted.ifBlank { "(Documento DOC importado)" },
            workingDir = workingDir,
            title = title
        )
    }

    private fun parseRtfToPlainText(rtf: String): String {
        val out = StringBuilder()
        var i = 0
        var skipGroupDepth = 0
        val len = rtf.length
        while (i < len) {
            val ch = rtf[i]
            when (ch) {
                '{' -> {
                    val lookahead = rtf.substring(i, minOf(len, i + 18))
                    if (skipGroupDepth > 0 ||
                        lookahead.startsWith("{\\fonttbl") ||
                        lookahead.startsWith("{\\colortbl") ||
                        lookahead.startsWith("{\\stylesheet") ||
                        lookahead.startsWith("{\\info") ||
                        lookahead.startsWith("{\\*")
                    ) {
                        skipGroupDepth++
                    }
                    i++
                }
                '}' -> {
                    if (skipGroupDepth > 0) skipGroupDepth--
                    i++
                }
                '\\' -> {
                    i++
                    if (i >= len) break
                    val next = rtf[i]
                    if (next == '\\' || next == '{' || next == '}') {
                        if (skipGroupDepth == 0) out.append(next)
                        i++
                    } else if (next == '\'') {
                        if (i + 2 < len) {
                            val hex = rtf.substring(i + 1, i + 3).toIntOrNull(16)
                            if (hex != null && skipGroupDepth == 0) out.append(hex.toChar())
                            i += 3
                        } else i++
                    } else if (next == 'u' && i + 1 < len && (rtf[i + 1].isDigit() || rtf[i + 1] == '-')) {
                        var j = i + 1
                        if (rtf[j] == '-') j++
                        while (j < len && rtf[j].isDigit()) j++
                        val code = rtf.substring(i + 1, j).toIntOrNull()
                        if (code != null && skipGroupDepth == 0) {
                            val charCode = if (code < 0) code + 65536 else code
                            out.append(charCode.toChar())
                        }
                        if (j < len && rtf[j] == ' ') j++
                        if (j < len && rtf[j] == '?') j++
                        i = j
                    } else {
                        val start = i
                        while (i < len && rtf[i].isLetter()) i++
                        val word = rtf.substring(start, i)
                        if (i < len && (rtf[i] == '-' || rtf[i].isDigit())) {
                            if (rtf[i] == '-') i++
                            while (i < len && rtf[i].isDigit()) i++
                        }
                        if (i < len && rtf[i] == ' ') i++
                        if (skipGroupDepth == 0) {
                            when (word) {
                                "par", "line", "row" -> out.append("\n")
                                "page" -> out.append("\n\n")
                                "cell", "tab" -> out.append(" | ")
                            }
                        }
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (skipGroupDepth == 0) out.append(ch)
                    i++
                }
            }
        }
        return out.toString().replace(Regex("\\n{3,}"), "\n\n").trim()
    }

    private fun extractReadableTextFromBinaryDoc(bytes: ByteArray): String {
        val sb = StringBuilder()
        val currentRun = StringBuilder()
        var i = 0
        // Scan UTF-16LE sequences commonly stored in Word binary streams, falling back to ASCII
        while (i + 1 < bytes.size) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt() and 0xFF
            val ch = ((hi shl 8) or lo).toChar()
            if (hi == 0 && (ch in ' '..'~' || ch in '\u00C0'..'\u00FF' || ch == '\n' || ch == '\r')) {
                currentRun.append(if (ch == '\r') '\n' else ch)
                i += 2
            } else {
                if (currentRun.length >= 12) {
                    sb.append(currentRun.toString().trim()).append("\n")
                }
                currentRun.clear()
                i += 2
            }
        }
        if (currentRun.length >= 12) sb.append(currentRun.toString().trim())
        val utf16Res = sb.toString().trim()
        if (utf16Res.length >= 20) return utf16Res

        val ascii = StringBuilder()
        val run = StringBuilder()
        for (b in bytes) {
            val c = (b.toInt() and 0xFF).toChar()
            if (c in ' '..'~' || c in '\u00C0'..'\u00FF' || c == '\n') {
                run.append(c)
            } else {
                if (run.length >= 12) ascii.append(run.toString().trim()).append("\n")
                run.clear()
            }
        }
        if (run.length >= 12) ascii.append(run.toString().trim())
        return ascii.toString().trim()
    }

    /**
     * Renders extracted text from DOCX/DOC/RTF/TXT into crisp A4 document page bitmaps
     * so they display cleanly in the viewer and can be converted to PDF/JPG/PNG as well.
     */
    private fun renderTextDocumentToWorkingPages(
        text: String,
        workingDir: File,
        title: String
    ): ImportedDocumentResult {
        val pageW = 1240
        val pageH = 1754
        val pad = 96
        val contentW = pageW - pad * 2
        val maxContentH = pageH - pad * 2 - 48

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#18202B")
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 40f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val fullLayout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, contentW)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(10f, 1.12f)
            .build()

        val pages = mutableListOf<WorkingPage>()
        var lineStart = 0
        var pageNum = 0
        val totalLines = fullLayout.lineCount.coerceAtLeast(1)

        while (lineStart < totalLines && pageNum < 30) {
            val bmp = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)

            var yCursor = pad.toFloat()
            if (pageNum == 0) {
                canvas.drawText(title.take(42), pad.toFloat(), yCursor + 36f, titlePaint)
                yCursor += 74f
                val divider = Paint().apply { color = Color.parseColor("#E2E8F0"); strokeWidth = 2f }
                canvas.drawLine(pad.toFloat(), yCursor, (pageW - pad).toFloat(), yCursor, divider)
                yCursor += 36f
            }

            val pageTextBuilder = StringBuilder()
            val startTop = fullLayout.getLineTop(lineStart)
            var lineEnd = lineStart
            while (lineEnd < totalLines) {
                val lineBottom = fullLayout.getLineBottom(lineEnd)
                if ((lineBottom - startTop) + (yCursor - pad) > maxContentH && lineEnd > lineStart) {
                    break
                }
                val s = fullLayout.getLineStart(lineEnd)
                val e = fullLayout.getLineEnd(lineEnd)
                pageTextBuilder.append(text.substring(s, e))
                lineEnd++
            }

            val chunk = pageTextBuilder.toString()
            val pageLayout = StaticLayout.Builder.obtain(chunk, 0, chunk.length, textPaint, contentW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(10f, 1.12f)
                .build()

            canvas.save()
            canvas.translate(pad.toFloat(), yCursor)
            pageLayout.draw(canvas)
            canvas.restore()

            val pageId = UUID.randomUUID().toString().take(8)
            val origFile = File(workingDir, "doc_${pageId}_orig.jpg")
            val procFile = File(workingDir, "doc_${pageId}_proc.jpg")
            ImageProcessingEngine.saveBitmapJpeg(bmp, origFile, 90)
            origFile.copyTo(procFile, overwrite = true)
            bmp.recycle()

            pages.add(
                WorkingPage(
                    id = pageId,
                    originalImagePath = origFile.absolutePath,
                    processedImagePath = procFile.absolutePath,
                    quad = DocumentQuad.FULL_FRAME,
                    filter = ScanFilter.ORIGINAL,
                    ocrText = chunk.trim()
                )
            )
            lineStart = lineEnd
            pageNum++
        }

        return ImportedDocumentResult(title, pages, text)
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx) ?: "archivo"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "archivo"
    }
}
