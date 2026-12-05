package com.example.model

import androidx.annotation.StringRes
import com.example.R

enum class ScanFilter(
    val key: String,
    val label: String,
    @StringRes val labelRes: Int
) {
    ORIGINAL("original", "Original", R.string.filter_original),
    ENHANCED_COLOR("enhanced_color", "Color mejorado", R.string.filter_enhanced_color),
    DOCUMENT("document", "Documento", R.string.filter_document),
    BLACK_AND_WHITE("black_white", "Blanco y negro", R.string.filter_black_white),
    GRAYSCALE("grayscale", "Escala de grises", R.string.filter_grayscale),
    PHOTO("photo", "Foto", R.string.filter_photo),
    WHITEBOARD("whiteboard", "Pizarra", R.string.filter_whiteboard),
    HIGH_CONTRAST("high_contrast", "Alto contraste", R.string.filter_high_contrast);

    companion object {
        fun fromKey(key: String?): ScanFilter =
            entries.firstOrNull { it.key == key } ?: DOCUMENT
    }
}

enum class ExportFormat(
    val key: String,
    val extension: String,
    val mimeType: String,
    val title: String,
    val description: String,
    val requiresOcr: Boolean
) {
    PDF(
        key = "pdf",
        extension = "pdf",
        mimeType = "application/pdf",
        title = "PDF (.pdf)",
        description = "Documento multipágina listo para compartir e imprimir",
        requiresOcr = false
    ),
    DOCX(
        key = "docx",
        extension = "docx",
        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        title = "Word (.docx)",
        description = "Documento editable de Microsoft Word con títulos, párrafos y tablas",
        requiresOcr = true
    ),
    DOC(
        key = "doc",
        extension = "doc",
        mimeType = "application/msword",
        title = "Word clásico (.doc)",
        description = "Formato compatible con versiones antiguas de Microsoft Word",
        requiresOcr = true
    ),
    RTF(
        key = "rtf",
        extension = "rtf",
        mimeType = "application/rtf",
        title = "Documento enriquecido (.rtf)",
        description = "Texto con formato básico compatible con cualquier editor",
        requiresOcr = true
    ),
    TXT(
        key = "txt",
        extension = "txt",
        mimeType = "text/plain",
        title = "Texto plano (.txt)",
        description = "Texto extraído mediante OCR sin formato adicional",
        requiresOcr = true
    ),
    JPG(
        key = "jpg",
        extension = "jpg",
        mimeType = "image/jpeg",
        title = "Imagen JPG (.jpg)",
        description = "Exporta cada página como fotografía ligera",
        requiresOcr = false
    ),
    PNG(
        key = "png",
        extension = "png",
        mimeType = "image/png",
        title = "Imagen PNG (.png)",
        description = "Exporta cada página sin pérdida de calidad",
        requiresOcr = false
    );

    companion object {
        fun fromKey(key: String?): ExportFormat =
            entries.firstOrNull { it.key == key } ?: PDF
    }
}

enum class PageSizeOption(
    val key: String,
    val label: String,
    val widthPt: Int,
    val heightPt: Int
) {
    A4("a4", "A4 (210 × 297 mm)", 595, 842),
    A3("a3", "A3 (297 × 420 mm)", 842, 1191),
    LETTER("letter", "Carta (8.5 × 11 in)", 612, 792),
    LEGAL("legal", "Legal (8.5 × 14 in)", 612, 1008),
    ORIGINAL("original", "Tamaño original", 0, 0);

    companion object {
        fun fromKey(key: String?): PageSizeOption =
            entries.firstOrNull { it.key == key } ?: A4
    }
}

enum class ExportQuality(
    val key: String,
    val label: String,
    val jpegQuality: Int,
    val maxDimensionPx: Int,
    val description: String
) {
    HIGH("high", "Alta", 92, 2400, "Máxima nitidez para impresión y archivo"),
    MEDIUM("medium", "Media", 76, 1650, "Equilibrio ideal entre nitidez y peso"),
    COMPACT("compact", "Compacta", 54, 1150, "Archivo ligero para envío rápido");

    companion object {
        fun fromKey(key: String?): ExportQuality =
            entries.firstOrNull { it.key == key } ?: HIGH
    }
}

enum class OcrLanguage(
    val code: String,
    val displayName: String
) {
    AUTO("auto", "Automático (Latino)"),
    SPANISH("es", "Español"),
    ENGLISH("en", "Inglés"),
    FRENCH("fr", "Francés"),
    GERMAN("de", "Alemán"),
    PORTUGUESE("pt", "Portugués"),
    ITALIAN("it", "Italiano");

    companion object {
        fun fromCode(code: String?): OcrLanguage =
            entries.firstOrNull { it.code == code } ?: SPANISH
    }
}

enum class SortOrder(val key: String, val label: String) {
    DATE_DESC("date_desc", "Más recientes"),
    MODIFIED_DESC("modified_desc", "Última modificación"),
    NAME_ASC("name_asc", "Nombre (A–Z)");

    companion object {
        fun fromKey(key: String?): SortOrder =
            entries.firstOrNull { it.key == key } ?: DATE_DESC
    }
}

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "Sistema"),
    LIGHT("light", "Claro"),
    DARK("dark", "Oscuro");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

data class NormalizedPoint(
    val x: Float,
    val y: Float
)

/**
 * Four document corners in normalized image space [0f..1f]:
 * topLeft, topRight, bottomRight, bottomLeft.
 */
data class DocumentQuad(
    val topLeft: NormalizedPoint = NormalizedPoint(0.08f, 0.08f),
    val topRight: NormalizedPoint = NormalizedPoint(0.92f, 0.08f),
    val bottomRight: NormalizedPoint = NormalizedPoint(0.92f, 0.92f),
    val bottomLeft: NormalizedPoint = NormalizedPoint(0.08f, 0.92f)
) {
    fun toSerializedString(): String =
        "${topLeft.x},${topLeft.y};${topRight.x},${topRight.y};${bottomRight.x},${bottomRight.y};${bottomLeft.x},${bottomLeft.y}"

    fun isLandscape(): Boolean {
        val topW = kotlin.math.hypot(topRight.x - topLeft.x, topRight.y - topLeft.y)
        val bottomW = kotlin.math.hypot(bottomRight.x - bottomLeft.x, bottomRight.y - bottomLeft.y)
        val leftH = kotlin.math.hypot(bottomLeft.x - topLeft.x, bottomLeft.y - topLeft.y)
        val rightH = kotlin.math.hypot(bottomRight.x - topRight.x, bottomRight.y - topRight.y)
        return (topW + bottomW) > (leftH + rightH) * 1.08f
    }

    companion object {
        val FULL_FRAME = DocumentQuad(
            topLeft = NormalizedPoint(0.02f, 0.02f),
            topRight = NormalizedPoint(0.98f, 0.02f),
            bottomRight = NormalizedPoint(0.98f, 0.98f),
            bottomLeft = NormalizedPoint(0.02f, 0.98f)
        )

        fun fromSerializedString(raw: String?): DocumentQuad {
            if (raw.isNullOrBlank()) return FULL_FRAME
            return try {
                val parts = raw.split(";")
                if (parts.size != 4) return FULL_FRAME
                val pts = parts.map { pair ->
                    val coords = pair.split(",")
                    NormalizedPoint(
                        coords[0].toFloat().coerceIn(0f, 1f),
                        coords[1].toFloat().coerceIn(0f, 1f)
                    )
                }
                DocumentQuad(pts[0], pts[1], pts[2], pts[3])
            } catch (_: Exception) {
                FULL_FRAME
            }
        }
    }
}

data class WorkingPage(
    val id: String,
    val existingPageId: Long? = null,
    val originalImagePath: String,
    val processedImagePath: String,
    val quad: DocumentQuad = DocumentQuad.FULL_FRAME,
    val filter: ScanFilter = ScanFilter.DOCUMENT,
    val brightness: Float = 0f,       // -100f..100f
    val contrast: Float = 1f,         // 0.5f..2.0f
    val rotation90: Int = 0,          // 0, 90, 180, 270
    val freeRotation: Float = 0f,     // -45f..45f
    val ocrText: String = "",
    val version: Int = 0
)

enum class OcrBlockType {
    TITLE,
    SUBTITLE,
    PARAGRAPH,
    TABLE
}

data class StructuredOcrBlock(
    val type: OcrBlockType,
    val text: String,
    val tableRows: List<List<String>> = emptyList()
)

data class StructuredOcrPage(
    val pageIndex: Int,
    val rawText: String,
    val blocks: List<StructuredOcrBlock>
)

data class StructuredOcrDocument(
    val title: String,
    val pages: List<StructuredOcrPage>
) {
    fun toEditablePlainText(): String {
        return pages.joinToString("\n\n--- Página ---\n\n") { page ->
            page.blocks.joinToString("\n\n") { block ->
                when (block.type) {
                    OcrBlockType.TITLE -> "# ${block.text}"
                    OcrBlockType.SUBTITLE -> "## ${block.text}"
                    OcrBlockType.PARAGRAPH -> block.text
                    OcrBlockType.TABLE -> block.tableRows.joinToString("\n") { row ->
                        row.joinToString(" | ")
                    }
                }
            }.ifBlank { page.rawText }
        }.trim()
    }

    companion object {
        /**
         * Re-parses user-edited text back into structured blocks (preserving # headings, ## subtitles,
         * and pipe-delimited tables) before generating DOCX / DOC / RTF.
         */
        fun fromEditedText(title: String, editedText: String): StructuredOcrDocument {
            val rawPages = editedText.split(Regex("\\n*---\\s*Página\\s*---\\n*"))
            val pages = rawPages.mapIndexed { idx, pageText ->
                val blocks = mutableListOf<StructuredOcrBlock>()
                val lines = pageText.lines()
                var i = 0
                while (i < lines.size) {
                    val trimmed = lines[i].trim()
                    when {
                        trimmed.isEmpty() -> i++
                        trimmed.startsWith("## ") -> {
                            blocks.add(StructuredOcrBlock(OcrBlockType.SUBTITLE, trimmed.removePrefix("## ").trim()))
                            i++
                        }
                        trimmed.startsWith("# ") -> {
                            blocks.add(StructuredOcrBlock(OcrBlockType.TITLE, trimmed.removePrefix("# ").trim()))
                            i++
                        }
                        trimmed.contains(" | ") -> {
                            val rows = mutableListOf<List<String>>()
                            while (i < lines.size && lines[i].contains(" | ")) {
                                rows.add(lines[i].split("|").map { it.trim() })
                                i++
                            }
                            blocks.add(
                                StructuredOcrBlock(
                                    type = OcrBlockType.TABLE,
                                    text = rows.joinToString("\n") { it.joinToString(" | ") },
                                    tableRows = rows
                                )
                            )
                        }
                        else -> {
                            val paraLines = mutableListOf<String>()
                            while (
                                i < lines.size &&
                                lines[i].trim().isNotEmpty() &&
                                !lines[i].trim().startsWith("# ") &&
                                !lines[i].trim().startsWith("## ") &&
                                !lines[i].contains(" | ")
                            ) {
                                paraLines.add(lines[i].trim())
                                i++
                            }
                            blocks.add(
                                StructuredOcrBlock(
                                    type = OcrBlockType.PARAGRAPH,
                                    text = paraLines.joinToString("\n")
                                )
                            )
                        }
                    }
                }
                StructuredOcrPage(idx, pageText.trim(), blocks)
            }
            return StructuredOcrDocument(title, pages)
        }
    }
}
