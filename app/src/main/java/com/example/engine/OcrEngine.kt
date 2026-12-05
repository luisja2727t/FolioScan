package com.example.engine

import android.graphics.Rect
import com.example.model.OcrBlockType
import com.example.model.OcrLanguage
import com.example.model.StructuredOcrBlock
import com.example.model.StructuredOcrDocument
import com.example.model.StructuredOcrPage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max

/**
 * 100% On-device OCR engine using ML Kit Text Recognition.
 * Analyzes bounding boxes to preserve titles, subtitles, paragraphs, and table structures
 * so exported Word (.docx/.doc) and RTF files maintain document layout.
 */
object OcrEngine {

    suspend fun recognizePages(
        title: String,
        imagePaths: List<String>,
        language: OcrLanguage = OcrLanguage.SPANISH
    ): StructuredOcrDocument = withContext(Dispatchers.Default) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val pages = imagePaths.mapIndexed { idx, path ->
                val file = File(path)
                val bitmap = ImageProcessingEngine.decodeSampledBitmapFromFile(file, 2000)
                if (bitmap == null) {
                    StructuredOcrPage(idx, "", emptyList())
                } else {
                    try {
                        val image = InputImage.fromBitmap(bitmap, 0)
                        val visionText = suspendCancellableCoroutine<Text> { cont ->
                            recognizer.process(image)
                                .addOnSuccessListener { result ->
                                    if (cont.isActive) cont.resume(result)
                                }
                                .addOnFailureListener { err ->
                                    if (cont.isActive) cont.resumeWithException(err)
                                }
                        }
                        analyzePageLayout(idx, visionText, bitmap.width, language)
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
            StructuredOcrDocument(title = title, pages = pages)
        } finally {
            recognizer.close()
        }
    }

    private fun analyzePageLayout(
        pageIndex: Int,
        visionText: Text,
        pageWidth: Int,
        @Suppress("UNUSED_PARAMETER") language: OcrLanguage
    ): StructuredOcrPage {
        val allLines = visionText.textBlocks.flatMap { it.lines }
            .filter { it.text.isNotBlank() }

        if (allLines.isEmpty()) {
            return StructuredOcrPage(pageIndex, visionText.text.trim(), emptyList())
        }

        val heights = allLines.mapNotNull { it.boundingBox?.height()?.takeIf { h -> h > 0 } }.sorted()
        val medianHeight = if (heights.isNotEmpty()) heights[heights.size / 2].toFloat() else 24f

        // Group lines into horizontal rows (lines whose vertical centers are close)
        val sortedByY = allLines.sortedBy { it.boundingBox?.top ?: 0 }
        val visualRows = mutableListOf<MutableList<Text.Line>>()

        for (line in sortedByY) {
            val box = line.boundingBox
            if (box == null) {
                visualRows.add(mutableListOf(line))
                continue
            }
            val centerY = (box.top + box.bottom) / 2f
            val matchingRow = visualRows.lastOrNull()?.let { row ->
                val refBox = row.first().boundingBox
                if (refBox != null) {
                    val refCenterY = (refBox.top + refBox.bottom) / 2f
                    val tolerance = max(medianHeight * 0.55f, 10f)
                    if (abs(centerY - refCenterY) <= tolerance) row else null
                } else null
            }
            if (matchingRow != null) {
                matchingRow.add(line)
            } else {
                visualRows.add(mutableListOf(line))
            }
        }

        visualRows.forEach { row -> row.sortBy { it.boundingBox?.left ?: 0 } }

        // Convert visual rows into structured blocks (detecting tables, titles, subtitles, paragraphs)
        val blocks = mutableListOf<StructuredOcrBlock>()
        var i = 0
        while (i < visualRows.size) {
            // Detect table sequences: >= 2 consecutive rows each containing >= 2 clearly separated columns
            if (isTableRow(visualRows[i], pageWidth) &&
                i + 1 < visualRows.size &&
                isTableRow(visualRows[i + 1], pageWidth)
            ) {
                val tableRows = mutableListOf<List<String>>()
                while (i < visualRows.size && isTableRow(visualRows[i], pageWidth)) {
                    tableRows.add(visualRows[i].map { it.text.trim() })
                    i++
                }
                val maxCols = tableRows.maxOfOrNull { it.size } ?: 1
                val normalized = tableRows.map { row ->
                    if (row.size < maxCols) row + List(maxCols - row.size) { "" } else row
                }
                blocks.add(
                    StructuredOcrBlock(
                        type = OcrBlockType.TABLE,
                        text = normalized.joinToString("\n") { it.joinToString(" | ") },
                        tableRows = normalized
                    )
                )
                continue
            }

            val row = visualRows[i]
            val lineText = row.joinToString(" ") { it.text.trim() }.trim()
            val rowHeight = row.mapNotNull { it.boundingBox?.height() }.average().toFloat()
            val isFirstZone = i <= 2
            val isShort = lineText.length <= 72
            val isAllUpper = lineText.length in 4..60 &&
                lineText.any { it.isLetter() } &&
                lineText == lineText.uppercase()

            when {
                isShort && (rowHeight >= medianHeight * 1.42f || (isFirstZone && rowHeight >= medianHeight * 1.24f)) -> {
                    blocks.add(StructuredOcrBlock(OcrBlockType.TITLE, lineText))
                    i++
                }
                isShort && (rowHeight >= medianHeight * 1.18f || isAllUpper) -> {
                    blocks.add(StructuredOcrBlock(OcrBlockType.SUBTITLE, lineText))
                    i++
                }
                else -> {
                    val paragraph = StringBuilder(lineText)
                    var prevBox: Rect? = row.first().boundingBox
                    i++
                    while (i < visualRows.size && !isTableRow(visualRows[i], pageWidth)) {
                        val nextRow = visualRows[i]
                        val nextText = nextRow.joinToString(" ") { it.text.trim() }.trim()
                        val nextHeight = nextRow.mapNotNull { it.boundingBox?.height() }.average().toFloat()
                        val nextBox = nextRow.first().boundingBox

                        // Break paragraph if large vertical gap or next line looks like a heading
                        val verticalGap = if (prevBox != null && nextBox != null) {
                            (nextBox.top - prevBox.bottom).toFloat()
                        } else 0f
                        val isHeadingNext = nextText.length <= 70 && nextHeight >= medianHeight * 1.22f
                        if (verticalGap > medianHeight * 1.15f || isHeadingNext) {
                            break
                        }

                        if (paragraph.endsWith("-")) {
                            paragraph.deleteCharAt(paragraph.length - 1)
                            paragraph.append(nextText)
                        } else {
                            paragraph.append(" ").append(nextText)
                        }
                        prevBox = nextBox
                        i++
                    }
                    blocks.add(StructuredOcrBlock(OcrBlockType.PARAGRAPH, paragraph.toString().trim()))
                }
            }
        }

        val rawText = blocks.joinToString("\n\n") { it.text }.ifBlank { visionText.text.trim() }
        return StructuredOcrPage(
            pageIndex = pageIndex,
            rawText = rawText,
            blocks = blocks
        )
    }

    private fun isTableRow(row: List<Text.Line>, pageWidth: Int): Boolean {
        if (row.size < 2) return false
        val minGap = max(24, (pageWidth * 0.045f).toInt())
        var clearGaps = 0
        for (idx in 0 until row.size - 1) {
            val leftBox = row[idx].boundingBox ?: continue
            val rightBox = row[idx + 1].boundingBox ?: continue
            if (rightBox.left - leftBox.right >= minGap) {
                clearGaps++
            }
        }
        return clearGaps >= 1
    }
}
