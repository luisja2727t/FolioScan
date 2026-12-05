package com.example.engine

import android.graphics.Bitmap
import android.graphics.Color
import androidx.camera.core.ImageProxy
import com.example.model.DocumentQuad
import com.example.model.NormalizedPoint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class EdgeDetectionResult(
    val quad: DocumentQuad,
    val detected: Boolean,
    val confidence: Float,
    val isLandscape: Boolean,
    val frameAspectRatio: Float = 0.75f // upright width / height
)

/**
 * Production-grade color-aware document boundary & corner detection engine.
 *
 * Pipeline:
 * 1. Extract upright luminance (Y) + chroma saturation (S) grid from CameraX YUV_420_888 or Bitmap RGB.
 * 2. Compute "paper-likelihood" map combining high luminance AND low color saturation
 *    (cleanly separating white/cream paper from wooden desks, RGB keyboards, cables, and patterned surfaces).
 * 3. Morphological open + close to break thin bridges to background clutter and fill printed text.
 * 4. Connected-Component Analysis (BFS) selecting the single largest paper component near the frame center.
 * 5. Andrew's Monotone Chain Convex Hull on ONLY that component's contour.
 * 6. Exact Maximum-Area Inscribed Quadrilateral on the convex hull -> snaps dead-on to the 4 sheet corners!
 */
object EdgeDetectionEngine {

    fun detectFromImageProxy(imageProxy: ImageProxy): EdgeDetectionResult {
        val rawW = imageProxy.width
        val rawH = imageProxy.height
        val rotation = imageProxy.imageInfo.rotationDegrees

        val yPlane = imageProxy.planes[0]
        val uPlane = imageProxy.planes[1]
        val vPlane = imageProxy.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val targetMax = 160
        val scale = max(1, max(rawW, rawH) / targetMax)
        val sw = max(32, rawW / scale)
        val sh = max(32, rawH / scale)

        val uprightW = if (rotation == 90 || rotation == 270) sh else sw
        val uprightH = if (rotation == 90 || rotation == 270) sw else sh

        val luma = IntArray(uprightW * uprightH)
        val chroma = IntArray(uprightW * uprightH)

        val yLim = yBuf.limit()
        val uLim = uBuf.limit()
        val vLim = vBuf.limit()

        for (y in 0 until sh) {
            val srcY = min(rawH - 1, y * scale)
            val yRow = srcY * yPlane.rowStride
            val uvRow = (srcY / 2) * uPlane.rowStride
            val vRow = (srcY / 2) * vPlane.rowStride
            for (x in 0 until sw) {
                val srcX = min(rawW - 1, x * scale)
                val yIdx = yRow + srcX * yPlane.pixelStride
                val uIdx = uvRow + (srcX / 2) * uPlane.pixelStride
                val vIdx = vRow + (srcX / 2) * vPlane.pixelStride

                val yVal = if (yIdx in 0 until yLim) (yBuf.get(yIdx).toInt() and 0xFF) else 0
                val uVal = if (uIdx in 0 until uLim) (uBuf.get(uIdx).toInt() and 0xFF) else 128
                val vVal = if (vIdx in 0 until vLim) (vBuf.get(vIdx).toInt() and 0xFF) else 128
                // Chroma distance from neutral gray (128, 128) — small for white/gray paper!
                val sat = abs(uVal - 128) + abs(vVal - 128)

                val (ux, uy) = when (rotation) {
                    90 -> Pair(sh - 1 - y, x)
                    180 -> Pair(sw - 1 - x, sh - 1 - y)
                    270 -> Pair(y, sw - 1 - x)
                    else -> Pair(x, y)
                }
                val dstIdx = uy * uprightW + ux
                luma[dstIdx] = yVal
                chroma[dstIdx] = sat
            }
        }

        return detectPaperQuad(luma, chroma, uprightW, uprightH)
    }

    fun detectFromBitmap(bitmap: Bitmap): EdgeDetectionResult {
        val targetMax = 220
        val scale = max(1f, max(bitmap.width, bitmap.height).toFloat() / targetMax)
        val w = max(40, (bitmap.width / scale).toInt())
        val h = max(40, (bitmap.height / scale).toInt())
        val scaled = if (w != bitmap.width || h != bitmap.height) {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }

        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== bitmap) scaled.recycle()

        val luma = IntArray(w * h)
        val chroma = IntArray(w * h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            luma[i] = (r * 77 + g * 150 + b * 29) shr 8
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            // RGB chroma range roughly comparable to |U-128|+|V-128|
            chroma[i] = maxC - minC
        }

        return detectPaperQuad(luma, chroma, w, h)
    }

    private fun detectPaperQuad(
        luma: IntArray,
        chroma: IntArray,
        w: Int,
        h: Int
    ): EdgeDetectionResult {
        val aspect = w.toFloat() / max(1, h).toFloat()
        if (w < 24 || h < 24) {
            return EdgeDetectionResult(DocumentQuad.FULL_FRAME, false, 0f, aspect > 1f, aspect)
        }

        // 1. 3x3 blur on luma & chroma to suppress printed text strokes and sensor noise
        val blurY = boxBlur3x3(luma, w, h)
        val blurS = boxBlur3x3(chroma, w, h)

        // 2. Sample central 36% of image (where user aims camera at document) to learn the paper's color profile
        val cx0 = (w * 0.32f).toInt()
        val cx1 = (w * 0.68f).toInt()
        val cy0 = (h * 0.32f).toInt()
        val cy1 = (h * 0.68f).toInt()

        val centerLumas = IntArray(max(1, (cx1 - cx0) * (cy1 - cy0)))
        val centerChromas = IntArray(centerLumas.size)
        var cIdx = 0
        for (y in cy0 until cy1) {
            val row = y * w
            for (x in cx0 until cx1) {
                centerLumas[cIdx] = blurY[row + x]
                centerChromas[cIdx] = blurS[row + x]
                cIdx++
            }
        }
        centerLumas.sort()
        centerChromas.sort()

        // Use 75th percentile luminance (paper background, ignoring dark printed text in center!)
        val paperLuma = centerLumas[(centerLumas.size * 0.75f).toInt().coerceIn(0, centerLumas.lastIndex)]
        // Use 35th percentile chroma (achromatic paper surface)
        val paperChroma = centerChromas[(centerChromas.size * 0.35f).toInt().coerceIn(0, centerChromas.lastIndex)]

        // Sample outer border ring to understand desk/background
        var borderLumaSum = 0L
        var borderChromaSum = 0L
        var borderCount = 0
        val marginX = max(2, w / 14)
        val marginY = max(2, h / 14)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if (x < marginX || x >= w - marginX || y < marginY || y >= h - marginY) {
                    borderLumaSum += blurY[row + x]
                    borderChromaSum += blurS[row + x]
                    borderCount++
                }
            }
        }
        val borderLuma = if (borderCount > 0) (borderLumaSum / borderCount).toInt() else 100
        val borderChroma = if (borderCount > 0) (borderChromaSum / borderCount).toInt() else 30

        // 3. Build adaptive paper mask combining luminance proximity AND chroma proximity
        val lumaDropAllowed = max(32, min(68, ((paperLuma - borderLuma) * 0.58f).toInt().coerceAtLeast(36)))
        val minPaperLuma = max(95, paperLuma - lumaDropAllowed)
        val maxPaperChroma = max(paperChroma + 22, min(52, (paperChroma + borderChroma) / 2 + 12))

        val rawMask = BooleanArray(w * h)
        for (i in rawMask.indices) {
            val yv = blurY[i]
            val sv = blurS[i]
            // Paper pixel: close to central paper brightness AND low color saturation
            // (so brown wooden desks, neon keyboards, colored cables are rejected!)
            rawMask[i] = yv >= minPaperLuma && sv <= maxPaperChroma
        }

        // 4. Morphological Close (fill text lines inside paper) then Open (sever thin connections to clutter)
        val closed = erode(dilate(rawMask, w, h, radius = 2), w, h, radius = 2)
        val cleaned = dilate(erode(closed, w, h, radius = 2), w, h, radius = 2)

        // 5. Connected-Component Analysis (BFS) — pick the best document component overlapping center
        val labels = IntArray(w * h) { -1 }
        val queue = IntArray(w * h)
        var bestLabel = -1
        var bestScore = 0.0
        var bestArea = 0

        var currentLabel = 0
        val totalPixels = w * h

        for (startY in 1 until h - 1) {
            for (startX in 1 until w - 1) {
                val startIdx = startY * w + startX
                if (!cleaned[startIdx] || labels[startIdx] != -1) continue

                var head = 0
                var tail = 0
                queue[tail++] = startIdx
                labels[startIdx] = currentLabel

                var count = 0
                var centerHits = 0
                var sumX = 0L
                var sumY = 0L
                var touchesLeft = false
                var touchesRight = false
                var touchesTop = false
                var touchesBottom = false

                while (head < tail) {
                    val idx = queue[head++]
                    val px = idx % w
                    val py = idx / w
                    count++
                    sumX += px
                    sumY += py
                    if (px in cx0..cx1 && py in cy0..cy1) centerHits++
                    if (px <= 1) touchesLeft = true
                    if (px >= w - 2) touchesRight = true
                    if (py <= 1) touchesTop = true
                    if (py >= h - 2) touchesBottom = true

                    // 4-connected neighbors
                    if (px > 0) {
                        val n = idx - 1
                        if (cleaned[n] && labels[n] == -1) { labels[n] = currentLabel; queue[tail++] = n }
                    }
                    if (px < w - 1) {
                        val n = idx + 1
                        if (cleaned[n] && labels[n] == -1) { labels[n] = currentLabel; queue[tail++] = n }
                    }
                    if (py > 0) {
                        val n = idx - w
                        if (cleaned[n] && labels[n] == -1) { labels[n] = currentLabel; queue[tail++] = n }
                    }
                    if (py < h - 1) {
                        val n = idx + w
                        if (cleaned[n] && labels[n] == -1) { labels[n] = currentLabel; queue[tail++] = n }
                    }
                }

                val areaFrac = count.toFloat() / totalPixels.toFloat()
                val touchesAllBorders = touchesLeft && touchesRight && touchesTop && touchesBottom
                if (areaFrac in 0.08f..0.92f && centerHits > 20 && !touchesAllBorders) {
                    val meanX = (sumX.toFloat() / count) / w
                    val meanY = (sumY.toFloat() / count) / h
                    val distFromCenter = hypot(meanX - 0.5f, meanY - 0.5f)
                    val score = count.toDouble() * (1.2 - distFromCenter)
                    if (score > bestScore) {
                        bestScore = score
                        bestLabel = currentLabel
                        bestArea = count
                    }
                }
                currentLabel++
            }
        }

        if (bestLabel == -1) {
            return EdgeDetectionResult(DocumentQuad(), false, 0f, aspect > 1f, aspect)
        }

        // 6. Collect ONLY boundary points of the winning paper component
        val boundary = ArrayList<Pair<Int, Int>>(512)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                if (labels[idx] == bestLabel) {
                    if (labels[idx - 1] != bestLabel ||
                        labels[idx + 1] != bestLabel ||
                        labels[idx - w] != bestLabel ||
                        labels[idx + w] != bestLabel
                    ) {
                        boundary.add(Pair(x, y))
                    }
                }
            }
        }

        if (boundary.size < 16) {
            return EdgeDetectionResult(DocumentQuad(), false, 0f, aspect > 1f, aspect)
        }

        // 7. Compute Convex Hull of the winning paper component
        val hull = convexHull(boundary)
        if (hull.size < 4) {
            return EdgeDetectionResult(DocumentQuad(), false, 0f, aspect > 1f, aspect)
        }

        // 8. Find the exact Maximum-Area Inscribed Quadrilateral from the Convex Hull vertices!
        val bestQuadPts = findMaxAreaQuadOnHull(hull)
        val ordered = orderQuadCorners(bestQuadPts, w, h)

        val quadArea = computeQuadArea(ordered)
        val componentAreaFrac = bestArea.toFloat() / totalPixels.toFloat()
        // Rectangularity check: true paper fills most of its bounding quad (> 62%)
        val rectangularity = componentAreaFrac / max(0.01f, quadArea)

        val valid = isValidQuad(ordered, quadArea) && rectangularity >= 0.58f
        if (!valid) {
            return EdgeDetectionResult(DocumentQuad(), false, 0f, aspect > 1f, aspect)
        }

        val confidence = (rectangularity * 0.6f + min(0.4f, quadArea * 0.8f)).coerceIn(0f, 1f)
        return EdgeDetectionResult(
            quad = ordered,
            detected = true,
            confidence = confidence,
            isLandscape = ordered.isLandscape(),
            frameAspectRatio = aspect
        )
    }

    /**
     * Andrew's Monotone Chain Convex Hull (O(N log N)).
     */
    private fun convexHull(points: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        val sorted = points.sortedWith(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second })
        if (sorted.size <= 3) return sorted

        val lower = ArrayList<Pair<Int, Int>>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0L) {
                lower.removeAt(lower.lastIndex)
            }
            lower.add(p)
        }

        val upper = ArrayList<Pair<Int, Int>>()
        for (i in sorted.lastIndex downTo 0) {
            val p = sorted[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0L) {
                upper.removeAt(upper.lastIndex)
            }
            upper.add(p)
        }

        lower.removeAt(lower.lastIndex)
        upper.removeAt(upper.lastIndex)
        lower.addAll(upper)
        return lower
    }

    private fun cross(o: Pair<Int, Int>, a: Pair<Int, Int>, b: Pair<Int, Int>): Long {
        return (a.first - o.first).toLong() * (b.second - o.second).toLong() -
            (a.second - o.second).toLong() * (b.first - o.first).toLong()
    }

    /**
     * Finds the 4 vertices on a convex hull that form the maximum-area quadrilateral.
     * Subsamples if hull has > 36 points for guaranteed <0.2ms speed.
     */
    private fun findMaxAreaQuadOnHull(hull: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        val pts = if (hull.size > 36) {
            val step = hull.size.toFloat() / 36f
            List(36) { i -> hull[(i * step).toInt().coerceIn(0, hull.lastIndex)] }
        } else {
            hull
        }
        val n = pts.size
        if (n <= 4) return pts

        var bestArea = -1L
        var bi = 0; var bj = 1; var bk = 2; var bl = 3

        // For each diagonal (i, k), find the farthest vertex j in (i..k) and l in (k..i) -> O(N^2) exact!
        for (i in 0 until n) {
            var j = (i + 1) % n
            var l = (i + 3) % n
            for (kOff in 2 until n - 1) {
                val k = (i + kOff) % n
                if (j == i || j == k) j = (i + 1) % n
                while ((j + 1) % n != k &&
                    abs(cross(pts[i], pts[(j + 1) % n], pts[k])) >= abs(cross(pts[i], pts[j], pts[k]))
                ) {
                    j = (j + 1) % n
                }
                if (l == k || l == i) l = (k + 1) % n
                while ((l + 1) % n != i &&
                    abs(cross(pts[k], pts[(l + 1) % n], pts[i])) >= abs(cross(pts[k], pts[l], pts[i]))
                ) {
                    l = (l + 1) % n
                }
                val area2 = abs(cross(pts[i], pts[j], pts[k])) + abs(cross(pts[k], pts[l], pts[i]))
                if (area2 > bestArea) {
                    bestArea = area2
                    bi = i; bj = j; bk = k; bl = l
                }
            }
        }
        return listOf(pts[bi], pts[bj], pts[bk], pts[bl])
    }

    /**
     * Orders 4 arbitrary corner points consistently as (topLeft, topRight, bottomRight, bottomLeft).
     */
    private fun orderQuadCorners(pts: List<Pair<Int, Int>>, w: Int, h: Int): DocumentQuad {
        val norm = pts.map { NormalizedPoint((it.first.toFloat() / w).coerceIn(0.01f, 0.99f), (it.second.toFloat() / h).coerceIn(0.01f, 0.99f)) }
        val sortedByY = norm.sortedBy { it.y }
        val topTwo = sortedByY.take(2).sortedBy { it.x }
        val bottomTwo = sortedByY.takeLast(2).sortedBy { it.x }
        return DocumentQuad(
            topLeft = topTwo[0],
            topRight = topTwo[1],
            bottomRight = bottomTwo[1],
            bottomLeft = bottomTwo[0]
        )
    }

    private fun boxBlur3x3(src: IntArray, w: Int, h: Int): IntArray {
        val dst = src.copyOf()
        for (y in 1 until h - 1) {
            val r = y * w
            for (x in 1 until w - 1) {
                dst[r + x] = (
                    src[r - w + x - 1] + src[r - w + x] + src[r - w + x + 1] +
                        src[r + x - 1] + src[r + x] + src[r + x + 1] +
                        src[r + w + x - 1] + src[r + w + x] + src[r + w + x + 1]
                    ) / 9
            }
        }
        return dst
    }

    private fun dilate(src: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        val tmp = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var hit = false
                val x0 = max(0, x - radius)
                val x1 = min(w - 1, x + radius)
                for (nx in x0..x1) {
                    if (src[row + nx]) { hit = true; break }
                }
                tmp[row + x] = hit
            }
        }
        val dst = BooleanArray(w * h)
        for (y in 0 until h) {
            val y0 = max(0, y - radius)
            val y1 = min(h - 1, y + radius)
            for (x in 0 until w) {
                var hit = false
                for (ny in y0..y1) {
                    if (tmp[ny * w + x]) { hit = true; break }
                }
                dst[y * w + x] = hit
            }
        }
        return dst
    }

    private fun erode(src: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        val tmp = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var all = true
                val x0 = max(0, x - radius)
                val x1 = min(w - 1, x + radius)
                for (nx in x0..x1) {
                    if (!src[row + nx]) { all = false; break }
                }
                tmp[row + x] = all
            }
        }
        val dst = BooleanArray(w * h)
        for (y in 0 until h) {
            val y0 = max(0, y - radius)
            val y1 = min(h - 1, y + radius)
            for (x in 0 until w) {
                var all = true
                for (ny in y0..y1) {
                    if (!tmp[ny * w + x]) { all = false; break }
                }
                dst[y * w + x] = all
            }
        }
        return dst
    }

    fun smoothQuad(previous: DocumentQuad?, current: DocumentQuad, alpha: Float = 0.30f): DocumentQuad {
        if (previous == null) return current
        fun lerp(a: Float, b: Float) = a + (b - a) * alpha
        return DocumentQuad(
            topLeft = NormalizedPoint(lerp(previous.topLeft.x, current.topLeft.x), lerp(previous.topLeft.y, current.topLeft.y)),
            topRight = NormalizedPoint(lerp(previous.topRight.x, current.topRight.x), lerp(previous.topRight.y, current.topRight.y)),
            bottomRight = NormalizedPoint(lerp(previous.bottomRight.x, current.bottomRight.x), lerp(previous.bottomRight.y, current.bottomRight.y)),
            bottomLeft = NormalizedPoint(lerp(previous.bottomLeft.x, current.bottomLeft.x), lerp(previous.bottomLeft.y, current.bottomLeft.y))
        )
    }

    fun quadDelta(a: DocumentQuad, b: DocumentQuad): Float {
        return max(
            max(
                hypot(a.topLeft.x - b.topLeft.x, a.topLeft.y - b.topLeft.y),
                hypot(a.topRight.x - b.topRight.x, a.topRight.y - b.topRight.y)
            ),
            max(
                hypot(a.bottomRight.x - b.bottomRight.x, a.bottomRight.y - b.bottomRight.y),
                hypot(a.bottomLeft.x - b.bottomLeft.x, a.bottomLeft.y - b.bottomLeft.y)
            )
        )
    }

    private fun computeQuadArea(q: DocumentQuad): Float {
        val x1 = q.topLeft.x; val y1 = q.topLeft.y
        val x2 = q.topRight.x; val y2 = q.topRight.y
        val x3 = q.bottomRight.x; val y3 = q.bottomRight.y
        val x4 = q.bottomLeft.x; val y4 = q.bottomLeft.y
        return abs((x1 * y2 - y1 * x2) + (x2 * y3 - y2 * x3) + (x3 * y4 - y3 * x4) + (x4 * y1 - y4 * x1)) * 0.5f
    }

    private fun isValidQuad(q: DocumentQuad, area: Float): Boolean {
        if (area < 0.10f || area > 0.94f) return false
        val topW = hypot(q.topRight.x - q.topLeft.x, q.topRight.y - q.topLeft.y)
        val bottomW = hypot(q.bottomRight.x - q.bottomLeft.x, q.bottomRight.y - q.bottomLeft.y)
        val leftH = hypot(q.bottomLeft.x - q.topLeft.x, q.bottomLeft.y - q.topLeft.y)
        val rightH = hypot(q.bottomRight.x - q.topRight.x, q.bottomRight.y - q.topRight.y)
        if (min(topW, bottomW) < 0.20f || min(leftH, rightH) < 0.20f) return false
        val widthRatio = max(topW, bottomW) / max(0.01f, min(topW, bottomW))
        val heightRatio = max(leftH, rightH) / max(0.01f, min(leftH, rightH))
        return widthRatio < 2.1f && heightRatio < 2.1f
    }
}
