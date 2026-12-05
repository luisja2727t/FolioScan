package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.example.model.DocumentQuad
import com.example.model.ScanFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * High-precision native document image processing engine:
 * - EXIF-aware decoding & Matrix.setPolyToPoly perspective warping
 * - Chroma-aware white balance + smooth global/local illumination flattening:
 *   whitens neutral paper & deepens dark text while keeping portraits, skin tones,
 *   stamps, and vibrant colored graphics smooth, vivid, and completely free of posterization.
 */
object ImageProcessingEngine {

    suspend fun copyUriToWorkingFile(
        context: Context,
        uri: Uri,
        destFile: File,
        maxDimension: Int = 2200
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val bitmap = decodeSampledBitmapFromUri(context, uri, maxDimension) ?: return@withContext false
            saveBitmapJpeg(bitmap, destFile, 92)
            bitmap.recycle()
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun normalizeCapturedFile(
        file: File,
        maxDimension: Int = 2200
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val bitmap = decodeSampledBitmapFromFile(file, maxDimension) ?: return@withContext false
            saveBitmapJpeg(bitmap, file, 92)
            bitmap.recycle()
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun processPageToFile(
        originalPath: String,
        outputFile: File,
        quad: DocumentQuad,
        filter: ScanFilter,
        brightness: Float = 0f,
        contrast: Float = 1f,
        rotation90: Int = 0,
        freeRotation: Float = 0f,
        maxDimension: Int = 1800
    ): Boolean = withContext(Dispatchers.IO) {
        val src = decodeSampledBitmapFromFile(File(originalPath), maxDimension) ?: return@withContext false
        try {
            val warped = warpPerspective(src, quad)
            if (warped !== src) src.recycle()

            val rotated = applyRotations(warped, rotation90, freeRotation)
            if (rotated !== warped) warped.recycle()

            val filtered = applyScanFilter(rotated, filter, brightness, contrast)
            if (filtered !== rotated) rotated.recycle()

            outputFile.parentFile?.mkdirs()
            saveBitmapJpeg(filtered, outputFile, 92)
            filtered.recycle()
            true
        } catch (_: Exception) {
            if (!src.isRecycled) src.recycle()
            false
        }
    }

    suspend fun renderFilterPreview(
        originalPath: String,
        quad: DocumentQuad,
        rotation90: Int,
        freeRotation: Float,
        filter: ScanFilter,
        maxSize: Int = 220
    ): Bitmap? = withContext(Dispatchers.IO) {
        val raw = decodeSampledBitmapFromFile(File(originalPath), maxSize * 2) ?: return@withContext null
        try {
            val warped = warpPerspective(raw, quad, maxOutputDim = maxSize)
            if (warped !== raw) raw.recycle()
            val rotated = applyRotations(warped, rotation90, freeRotation)
            if (rotated !== warped) warped.recycle()
            val out = applyScanFilter(rotated, filter, 0f, 1f)
            if (out !== rotated) rotated.recycle()
            out
        } catch (_: Exception) {
            if (!raw.isRecycled) raw.recycle()
            null
        }
    }

    fun warpPerspective(source: Bitmap, quad: DocumentQuad, maxOutputDim: Int = 2200): Bitmap {
        val w = source.width.toFloat()
        val h = source.height.toFloat()

        val tlX = quad.topLeft.x * w
        val tlY = quad.topLeft.y * h
        val trX = quad.topRight.x * w
        val trY = quad.topRight.y * h
        val brX = quad.bottomRight.x * w
        val brY = quad.bottomRight.y * h
        val blX = quad.bottomLeft.x * w
        val blY = quad.bottomLeft.y * h

        val topWidth = hypot(trX - tlX, trY - tlY)
        val bottomWidth = hypot(brX - blX, brY - blY)
        val leftHeight = hypot(blX - tlX, blY - tlY)
        val rightHeight = hypot(brX - trX, brY - trY)

        var rawW = max(topWidth, bottomWidth).coerceAtLeast(64f)
        var rawH = max(leftHeight, rightHeight).coerceAtLeast(64f)

        val longest = max(rawW, rawH)
        if (longest > maxOutputDim) {
            val scale = maxOutputDim / longest
            rawW *= scale
            rawH *= scale
        }

        val dstW = rawW.roundToInt().coerceAtLeast(64)
        val dstH = rawH.roundToInt().coerceAtLeast(64)

        val srcPoly = floatArrayOf(tlX, tlY, trX, trY, brX, brY, blX, blY)
        val dstPoly = floatArrayOf(0f, 0f, dstW.toFloat(), 0f, dstW.toFloat(), dstH.toFloat(), 0f, dstH.toFloat())

        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(srcPoly, 0, dstPoly, 0, 4)
        if (!ok) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val output = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return output
    }

    fun applyRotations(source: Bitmap, rotation90: Int, freeRotation: Float): Bitmap {
        val totalDegrees = ((rotation90 % 360) + 360) % 360 + freeRotation
        if (totalDegrees == 0f) return source

        val matrix = Matrix().apply { postRotate(totalDegrees) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun applyScanFilter(
        source: Bitmap,
        filter: ScanFilter,
        brightness: Float,
        contrast: Float
    ): Bitmap {
        val base = when (filter) {
            ScanFilter.ORIGINAL -> source.copy(Bitmap.Config.ARGB_8888, true)
            ScanFilter.ENHANCED_COLOR -> applyChromaAwareColorScan(
                source = source,
                localShadowStrength = 0.42f,
                paperLiftStrength = 0.65f,
                inkDarkenStrength = 0.28f,
                vibranceBoost = 1.24f,
                sharpenAmount = 0.30f
            )
            ScanFilter.DOCUMENT -> applyChromaAwareColorScan(
                source = source,
                localShadowStrength = 0.62f,
                paperLiftStrength = 0.88f,
                inkDarkenStrength = 0.48f,
                vibranceBoost = 1.18f,
                sharpenAmount = 0.42f
            )
            ScanFilter.BLACK_AND_WHITE -> applyCrispBlackAndWhite(source)
            ScanFilter.GRAYSCALE -> applyGrayscaleEnhance(
                source = source,
                inkGamma = 1.85f,
                whiteKnee = 0.94f,
                sharpenAmount = 0.35f
            )
            ScanFilter.PHOTO -> applyColorMatrix(
                source,
                buildEnhancedColorMatrix(saturation = 1.10f, contrast = 1.07f, brightness = 3f)
            )
            ScanFilter.WHITEBOARD -> applyChromaAwareColorScan(
                source = source,
                localShadowStrength = 0.72f,
                paperLiftStrength = 0.90f,
                inkDarkenStrength = 0.42f,
                vibranceBoost = 1.38f,
                sharpenAmount = 0.45f
            )
            ScanFilter.HIGH_CONTRAST -> applyGrayscaleEnhance(
                source = source,
                inkGamma = 2.85f,
                whiteKnee = 0.91f,
                sharpenAmount = 0.60f
            )
        }

        if (brightness == 0f && contrast == 1f) return base

        val adjusted = applyColorMatrix(
            base,
            buildBrightnessContrastMatrix(brightness = brightness, contrast = contrast)
        )
        base.recycle()
        return adjusted
    }

    /**
     * CamScanner-grade chroma-aware document & color scan enhancement:
     *
     * 1. Estimates BOTH global paper white-point (90th percentile per channel) AND smooth local
     *    paper illumination (very wide morphological-max + smooth blur). Blending them removes
     *    uneven shadows & warm/yellow lighting cast WITHOUT eating into photos, faces, or stamps!
     * 2. Uses smooth continuous curves (NO hard binary white cutoff!) so portraits & skin tones
     *    never develop harsh white posterized patches.
     * 3. Protects saturated colors (red headers, orange logos, blue flags, security backgrounds,
     *    skin tones) from ink darkening, boosting their vibrance cleanly while deepening neutral
     *    black text and gently lifting neutral paper to crisp white.
     */
    private fun applyChromaAwareColorScan(
        source: Bitmap,
        localShadowStrength: Float,
        paperLiftStrength: Float,
        inkDarkenStrength: Float,
        vibranceBoost: Float,
        sharpenAmount: Float
    ): Bitmap {
        val w = source.width
        val h = source.height
        val srcPx = IntArray(w * h)
        source.getPixels(srcPx, 0, w, 0, 0, w, h)

        // 1. Global per-channel 90th-percentile white point (learns true neutral paper tint under room light)
        val histR = IntArray(256)
        val histG = IntArray(256)
        val histB = IntArray(256)
        val step = max(1, srcPx.size / 12000)
        var sampleCount = 0
        var idx = 0
        while (idx < srcPx.size) {
            val p = srcPx[idx]
            histR[(p shr 16) and 0xFF]++
            histG[(p shr 8) and 0xFF]++
            histB[p and 0xFF]++
            sampleCount++
            idx += step
        }
        val globalWhiteR = percentileFromHist(histR, sampleCount, 0.90f).coerceIn(135, 255).toFloat()
        val globalWhiteG = percentileFromHist(histG, sampleCount, 0.90f).coerceIn(135, 255).toFloat()
        val globalWhiteB = percentileFromHist(histB, sampleCount, 0.90f).coerceIn(135, 255).toFloat()

        // 2. Smooth low-frequency local illumination surface (large kernel so faces/photos stay intact)
        val localBg = estimateSmoothColorBackground(source)

        val outPx = IntArray(w * h)
        val lumaBuf = IntArray(w * h)

        for (i in srcPx.indices) {
            val sp = srcPx[i]
            val sr = ((sp shr 16) and 0xFF).toFloat()
            val sg = ((sp shr 8) and 0xFF).toFloat()
            val sb = (sp and 0xFF).toFloat()

            val bp = localBg[i]
            val lr = ((bp shr 16) and 0xFF).toFloat().coerceAtLeast(95f)
            val lg = ((bp shr 8) and 0xFF).toFloat().coerceAtLeast(95f)
            val lb = (bp and 0xFF).toFloat().coerceAtLeast(95f)

            // Blend local paper illumination with global paper white to prevent hollowing out portraits
            val refR = globalWhiteR * (1f - localShadowStrength) + lr * localShadowStrength
            val refG = globalWhiteG * (1f - localShadowStrength) + lg * localShadowStrength
            val refB = globalWhiteB * (1f - localShadowStrength) + lb * localShadowStrength

            // Gentle capped white-balance normalization (eliminates yellow/blue ambient lighting cast)
            val gainR = (250f / refR).coerceIn(0.85f, 1.48f)
            val gainG = (250f / refG).coerceIn(0.85f, 1.48f)
            val gainB = (250f / refB).coerceIn(0.85f, 1.48f)

            var r = (sr * gainR).coerceIn(0f, 255f)
            var g = (sg * gainG).coerceIn(0f, 255f)
            var b = (sb * gainB).coerceIn(0f, 255f)

            // Compute normalized luminance & chromaticity (saturation)
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val chroma = maxC - minC
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            val normLuma = luma / 255f

            // Neutrality weight: 1.0 for pure gray/black/white paper & ink, 0.0 for vivid color/skin
            val neutralWeight = (1f - (chroma / 38f)).coerceIn(0f, 1f)

            // A) Smooth neutral paper lift (ONLY lifts bright near-neutral pixels smoothly — zero white holes on faces!)
            val paperLiftFactor = if (normLuma > 0.78f && neutralWeight > 0.05f) {
                val t = ((normLuma - 0.78f) / 0.22f).coerceIn(0f, 1f)
                // Smoothstep curve t*t*(3 - 2*t) for completely seamless transition
                val smooth = t * t * (3f - 2f * t)
                smooth * neutralWeight * paperLiftStrength
            } else 0f

            if (paperLiftFactor > 0f) {
                r += (255f - r) * paperLiftFactor
                g += (255f - g) * paperLiftFactor
                b += (255f - b) * paperLiftFactor
            }

            // B) Crisp dark-ink deepening (primarily deepens dark/mid neutral ink, leaves bright colors & skin natural!)
            val postLuma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            if (postLuma < 0.76f) {
                val darkWeight = ((0.76f - postLuma) / 0.76f).coerceIn(0f, 1f)
                // Protect colored areas (orange butterfly, pink title, skin) from darkening into muddy brown!
                val inkProtection = 0.30f + 0.70f * neutralWeight
                val darkenFactor = (1f - darkWeight * inkDarkenStrength * inkProtection).coerceIn(0.45f, 1f)
                r *= darkenFactor
                g *= darkenFactor
                b *= darkenFactor
            }

            // C) Natural vibrance boost on colorful regions (keeps red, blue, orange, yellow vivid like CamScanner!)
            if (chroma > 6f) {
                val curLuma = 0.299f * r + 0.587f * g + 0.114f * b
                // Gentle vibrance: boosts moderately saturated colors more, avoids clipping already-vivid pixels
                val satLevel = (chroma / 255f).coerceIn(0f, 1f)
                val effectiveBoost = 1f + (vibranceBoost - 1f) * (1f - satLevel * 0.45f)
                r = (curLuma + (r - curLuma) * effectiveBoost).coerceIn(0f, 255f)
                g = (curLuma + (g - curLuma) * effectiveBoost).coerceIn(0f, 255f)
                b = (curLuma + (b - curLuma) * effectiveBoost).coerceIn(0f, 255f)
            }

            val ir = r.roundToInt().coerceIn(0, 255)
            val ig = g.roundToInt().coerceIn(0, 255)
            val ib = b.roundToInt().coerceIn(0, 255)
            lumaBuf[i] = (ir * 77 + ig * 150 + ib * 29) shr 8
            outPx[i] = (0xFF shl 24) or (ir shl 16) or (ig shl 8) or ib
        }

        // Subtle luminance unsharp mask for razor-sharp printed text without noise artifacts
        if (sharpenAmount > 0.05f && w >= 8 && h >= 8) {
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val i = row + x
                    val center = lumaBuf[i]
                    val avg = (lumaBuf[i - 1] + lumaBuf[i + 1] + lumaBuf[i - w] + lumaBuf[i + w]) shr 2
                    val detail = center - avg
                    if (detail > 2 || detail < -2) {
                        val boost = (detail * sharpenAmount).roundToInt()
                        val p = outPx[i]
                        val r = (((p shr 16) and 0xFF) + boost).coerceIn(0, 255)
                        val g = (((p shr 8) and 0xFF) + boost).coerceIn(0, 255)
                        val b = ((p and 0xFF) + boost).coerceIn(0, 255)
                        outPx[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Estimates a very smooth per-channel color background surface (low spatial resolution + 3x3 max + blur)
     * so shadows across a page flatten smoothly without distorting portraits or colored blocks.
     */
    private fun estimateSmoothColorBackground(source: Bitmap): IntArray {
        val w = source.width
        val h = source.height
        // Low grid (14..28 cells) ensures large smooth paper gradients while preserving photo regions!
        val bgW = max(10, min(26, w / 48))
        val bgH = max(10, min(26, h / 48))

        val small = Bitmap.createScaledBitmap(source, bgW, bgH, true)
        val sPx = IntArray(bgW * bgH)
        small.getPixels(sPx, 0, bgW, 0, 0, bgW, bgH)
        small.recycle()

        // 3x3 per-channel dilation (jumps over text & thin borders)
        val dil = IntArray(bgW * bgH)
        for (y in 0 until bgH) {
            for (x in 0 until bgW) {
                var mr = 0; var mg = 0; var mb = 0
                for (ny in max(0, y - 1)..min(bgH - 1, y + 1)) {
                    val row = ny * bgW
                    for (nx in max(0, x - 1)..min(bgW - 1, x + 1)) {
                        val p = sPx[row + nx]
                        val r = (p shr 16) and 0xFF
                        val g = (p shr 8) and 0xFF
                        val b = p and 0xFF
                        if (r > mr) mr = r
                        if (g > mg) mg = g
                        if (b > mb) mb = b
                    }
                }
                dil[y * bgW + x] = (0xFF shl 24) or (mr shl 16) or (mg shl 8) or mb
            }
        }

        // Two passes of 3x3 smoothing for silky continuous illumination gradient
        var cur = dil
        repeat(2) {
            val next = IntArray(bgW * bgH)
            for (y in 0 until bgH) {
                for (x in 0 until bgW) {
                    var sr = 0; var sg = 0; var sb = 0; var cnt = 0
                    for (ny in max(0, y - 1)..min(bgH - 1, y + 1)) {
                        val row = ny * bgW
                        for (nx in max(0, x - 1)..min(bgW - 1, x + 1)) {
                            val p = cur[row + nx]
                            sr += (p shr 16) and 0xFF
                            sg += (p shr 8) and 0xFF
                            sb += p and 0xFF
                            cnt++
                        }
                    }
                    next[y * bgW + x] = (0xFF shl 24) or ((sr / cnt) shl 16) or ((sg / cnt) shl 8) or (sb / cnt)
                }
            }
            cur = next
        }

        val bgSmall = Bitmap.createBitmap(bgW, bgH, Bitmap.Config.ARGB_8888)
        bgSmall.setPixels(cur, 0, bgW, 0, 0, bgW, bgH)
        val bgFull = Bitmap.createScaledBitmap(bgSmall, w, h, true)
        bgSmall.recycle()

        val fullPx = IntArray(w * h)
        bgFull.getPixels(fullPx, 0, w, 0, 0, w, h)
        bgFull.recycle()
        return fullPx
    }

    private fun estimatePaperBackgroundLuma(source: Bitmap): IntArray {
        val colorBg = estimateSmoothColorBackground(source)
        return IntArray(colorBg.size) { i ->
            val p = colorBg[i]
            ((((p shr 16) and 0xFF) * 77 + ((p shr 8) and 0xFF) * 150 + (p and 0xFF) * 29) shr 8)
                .coerceAtLeast(72)
        }
    }

    private fun applyGrayscaleEnhance(
        source: Bitmap,
        inkGamma: Float,
        whiteKnee: Float,
        sharpenAmount: Float
    ): Bitmap {
        val w = source.width
        val h = source.height
        val bgLuma = estimatePaperBackgroundLuma(source)
        val srcPx = IntArray(w * h)
        source.getPixels(srcPx, 0, w, 0, 0, w, h)

        val lumaOut = IntArray(w * h)
        for (i in srcPx.indices) {
            val sp = srcPx[i]
            val sLuma = (((sp shr 16) and 0xFF) * 77 + ((sp shr 8) and 0xFF) * 150 + (sp and 0xFF) * 29) shr 8
            val ratio = (sLuma.toFloat() / bgLuma[i].toFloat()).coerceIn(0f, 1.1f)
            val v = if (ratio >= whiteKnee) {
                255
            } else {
                val t = (ratio / whiteKnee).coerceIn(0f, 1f)
                (t.pow(inkGamma) * 255f).roundToInt().coerceIn(0, 255)
            }
            lumaOut[i] = v
        }

        val outPx = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                val v = if (sharpenAmount > 0.05f && x in 1 until w - 1 && y in 1 until h - 1) {
                    val c = lumaOut[i]
                    val avg = (lumaOut[i - 1] + lumaOut[i + 1] + lumaOut[i - w] + lumaOut[i + w]) shr 2
                    (c + ((c - avg) * sharpenAmount).roundToInt()).coerceIn(0, 255)
                } else {
                    lumaOut[i]
                }
                outPx[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyCrispBlackAndWhite(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val bgLuma = estimatePaperBackgroundLuma(source)

        val srcPx = IntArray(w * h)
        source.getPixels(srcPx, 0, w, 0, 0, w, h)
        val outPx = IntArray(w * h)

        for (i in srcPx.indices) {
            val sp = srcPx[i]
            val sLuma = (((sp shr 16) and 0xFF) * 77 + ((sp shr 8) and 0xFF) * 150 + (sp and 0xFF) * 29) shr 8
            val ratio = sLuma.toFloat() / bgLuma[i].toFloat()

            val v = when {
                ratio <= 0.80f -> 0
                ratio >= 0.93f -> 255
                else -> (((ratio - 0.80f) / 0.13f).pow(1.45f) * 255f).roundToInt().coerceIn(0, 255)
            }
            outPx[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    private fun percentileFromHist(hist: IntArray, total: Int, fraction: Float): Int {
        val target = (total * fraction).roundToInt().coerceIn(1, total)
        var acc = 0
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= target) return v
        }
        return 240
    }

    private fun applyColorMatrix(source: Bitmap, matrix: ColorMatrix): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private fun buildEnhancedColorMatrix(saturation: Float, contrast: Float, brightness: Float): ColorMatrix {
        val sat = ColorMatrix().apply { setSaturation(saturation) }
        val bc = buildBrightnessContrastMatrix(brightness, contrast)
        sat.postConcat(bc)
        return sat
    }

    private fun buildBrightnessContrastMatrix(brightness: Float, contrast: Float): ColorMatrix {
        val c = contrast.coerceIn(0.4f, 2.2f)
        val t = (-0.5f * c + 0.5f) * 255f + brightness
        return ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    fun decodeSampledBitmapFromFile(file: File, maxDimension: Int): Bitmap? {
        if (!file.exists()) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null

        val sample = computeInSampleSize(opts.outWidth, opts.outHeight, maxDimension)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
        val exifAngle = readExifRotation(file)
        return if (exifAngle != 0) {
            val rotated = applyRotations(raw, exifAngle, 0f)
            if (rotated !== raw) raw.recycle()
            rotated
        } else {
            raw
        }
    }

    fun decodeSampledBitmapFromUri(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        val sample = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDimension)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val exifAngle = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                exifOrientationToDegrees(
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                )
            } ?: 0
        } catch (_: Exception) {
            0
        }

        return if (exifAngle != 0) {
            val rotated = applyRotations(raw, exifAngle, 0f)
            if (rotated !== raw) raw.recycle()
            rotated
        } else {
            raw
        }
    }

    fun readImageAspectRatio(file: File): Float {
        if (!file.exists()) return 0.75f
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return 0.75f
        val exif = readExifRotation(file)
        return if (exif == 90 || exif == 270) {
            opts.outHeight.toFloat() / opts.outWidth.toFloat()
        } else {
            opts.outWidth.toFloat() / opts.outHeight.toFloat()
        }
    }

    fun saveBitmapJpeg(bitmap: Bitmap, dest: File, quality: Int = 92) {
        dest.parentFile?.mkdirs()
        FileOutputStream(dest).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(30, 100), out)
        }
    }

    fun saveBitmapPng(bitmap: Bitmap, dest: File) {
        dest.parentFile?.mkdirs()
        FileOutputStream(dest).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun computeInSampleSize(w: Int, h: Int, maxDim: Int): Int {
        var sample = 1
        val longest = max(w, h)
        while (longest / sample > maxDim * 2) {
            sample *= 2
        }
        return sample
    }

    private fun readExifRotation(file: File): Int = try {
        val exif = ExifInterface(file.absolutePath)
        exifOrientationToDegrees(
            exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        )
    } catch (_: Exception) {
        0
    }

    private fun exifOrientationToDegrees(orientation: Int): Int = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
}
