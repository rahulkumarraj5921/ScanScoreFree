package com.freeomr.scanscore.domain.omr

import com.freeomr.scanscore.domain.model.BubbleSlot
import com.freeomr.scanscore.domain.model.BubbleState
import com.freeomr.scanscore.domain.model.NormalizedPoint
import com.freeomr.scanscore.domain.model.OmrReadResult
import com.freeomr.scanscore.domain.model.OmrTemplateLayout
import com.freeomr.scanscore.domain.model.OmrTemplateSpec
import com.freeomr.scanscore.domain.model.QuestionBubbleRead
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin on-device Computer Vision OMR scanner.
 * Operates on raw ARGB pixel arrays so it works identically on Android Bitmaps,
 * CameraX frames, and pure JVM unit tests.
 */
object OmrVisionEngine {

    const val WARPED_WIDTH = 740
    const val WARPED_HEIGHT = 1047 // 740 * 842 / 595
    const val HALF_WARPED_WIDTH = 850
    const val HALF_WARPED_HEIGHT = 601 // 850 * 421 / 595

    private data class CandidateBlob(
        val cx: Float,
        val cy: Float,
        val width: Int,
        val height: Int,
        val area: Int,
        val fillRatio: Float,
        val contrast: Float,
        val score: Float
    )

    private data class QuadDetection(
        val quad: List<CandidateBlob>,
        val downScale: Float
    )

    /**
     * Ultra-fast corner-only detector for CameraX live preview locking (no warp or bubble reads).
     */
    fun detectCornersOnly(pixels: IntArray, width: Int, height: Int): List<NormalizedPoint> {
        if (width < 120 || height < 120 || pixels.size < width * height) return emptyList()
        val found = findCornerQuad(pixels, width, height, targetShort = 340f) ?: return emptyList()
        return found.quad.map { blob ->
            NormalizedPoint(
                x = ((blob.cx / found.downScale) / width.toFloat()).coerceIn(0f, 1f),
                y = ((blob.cy / found.downScale) / height.toFloat()).coerceIn(0f, 1f)
            )
        }
    }

    private fun findCornerQuad(
        pixels: IntArray,
        width: Int,
        height: Int,
        targetShort: Float
    ): QuadDetection? {
        val shortDim = min(width, height).toFloat()
        val downScale = if (shortDim > targetShort) targetShort / shortDim else 1f
        val dw = max(120, (width * downScale).roundToInt())
        val dh = max(120, (height * downScale).roundToInt())

        val gray = IntArray(dw * dh)
        for (y in 0 until dh) {
            val sy = min(height - 1, (y / downScale).toInt())
            val srcRow = sy * width
            val dstRow = y * dw
            for (x in 0 until dw) {
                val sx = min(width - 1, (x / downScale).toInt())
                val c = pixels[srcRow + sx]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                gray[dstRow + x] = (77 * r + 150 * g + 29 * b) ushr 8
            }
        }

        val integral = buildIntegral(gray, dw, dh)
        val binary = adaptiveThreshold(gray, integral, dw, dh, thresholdMul = 0.77f, minDelta = 16f, maxLum = 185)
        var blobs = findCornerCandidates(binary, gray, dw, dh, minFill = 0.52f, minContrast = 35f)
        var quadDown = selectBestCornerQuad(blobs, dw, dh)
        if (quadDown == null) {
            blobs = findCornerCandidates(binary, gray, dw, dh, minFill = 0.42f, minContrast = 24f)
            quadDown = selectBestCornerQuad(blobs, dw, dh)
        }
        if (quadDown == null) {
            // 3rd pass for dim / low-contrast indoor lighting
            val softBinary = adaptiveThreshold(gray, integral, dw, dh, thresholdMul = 0.85f, minDelta = 10f, maxLum = 210)
            blobs = findCornerCandidates(softBinary, gray, dw, dh, minFill = 0.36f, minContrast = 17f)
            quadDown = selectBestCornerQuad(blobs, dw, dh)
        }
        return quadDown?.let { QuadDetection(it, downScale) }
    }

    fun analyze(
        pixels: IntArray,
        width: Int,
        height: Int,
        spec: OmrTemplateSpec,
        produceWarpedImage: Boolean = true
    ): OmrReadResult {
        if (width < 120 || height < 120 || pixels.size < width * height) {
            return OmrReadResult(success = false, errorMessage = "Image resolution too small for OMR detection")
        }

        val layout = OmrTemplateGeometry.computeLayout(spec)
        val detected = findCornerQuad(pixels, width, height, targetShort = 460f)
            ?: return OmrReadResult(
                success = false,
                errorMessage = "Hold camera steady over the full OMR sheet so all 4 black corner markers are visible"
            )
        val quadDown = detected.quad
        val downScale = detected.downScale

        // Map corners back to original full-resolution pixel coordinates and refine sub-pixel centroid
        val fullGrayWindowRadius = max(6, ((quadDown.firstOrNull()?.width ?: 12) / downScale * 0.75f).roundToInt())
        val cornersFull = quadDown.map { blob ->
            refineCornerCenter(
                pixels = pixels,
                width = width,
                height = height,
                approxX = blob.cx / downScale,
                approxY = blob.cy / downScale,
                radius = fullGrayWindowRadius
            )
        }

        val canonW = if (layout.isHalfSheet) HALF_WARPED_WIDTH else WARPED_WIDTH
        val canonH = if (layout.isHalfSheet) HALF_WARPED_HEIGHT else WARPED_HEIGHT

        var ordered = cornersFull // [TL, TR, BR, BL]
        val topLen = hypot(ordered[1].x - ordered[0].x, ordered[1].y - ordered[0].y)
        val botLen = hypot(ordered[2].x - ordered[3].x, ordered[2].y - ordered[3].y)
        val leftLen = hypot(ordered[3].x - ordered[0].x, ordered[3].y - ordered[0].y)
        val rightLen = hypot(ordered[2].x - ordered[1].x, ordered[2].y - ordered[1].y)
        val avgW = (topLen + botLen) * 0.5f
        val avgH = (leftLen + rightLen) * 0.5f

        // Auto-rotate 90°/270° if a landscape half-sheet was placed vertically (or vice versa)
        if ((layout.isHalfSheet && avgH > avgW * 1.12f) || (!layout.isHalfSheet && avgW > avgH * 1.12f)) {
            ordered = listOf(ordered[1], ordered[2], ordered[3], ordered[0])
        }

        val canonicalCorners = listOf(
            PerspectiveMath.Point2D(layout.cornerTL.x * canonW, layout.cornerTL.y * canonH),
            PerspectiveMath.Point2D(layout.cornerTR.x * canonW, layout.cornerTR.y * canonH),
            PerspectiveMath.Point2D(layout.cornerBR.x * canonW, layout.cornerBR.y * canonH),
            PerspectiveMath.Point2D(layout.cornerBL.x * canonW, layout.cornerBL.y * canonH)
        )

        // Solve canonical-pixel -> full-source-pixel homography
        var canonToSrc = PerspectiveMath.solveHomography(canonicalCorners, ordered)
            ?: return OmrReadResult(success = false, errorMessage = "Unable to compute perspective transform")

        // Check orientation marker (BR vs TL) to detect 180-degree rotated sheet
        val brLum = sampleCircleLuminanceFull(
            pixels, width, height, canonToSrc,
            layout.orientationDotBR.x * canonW,
            layout.orientationDotBR.y * canonH,
            layout.orientationDotRadius * canonW * 0.75f
        )
        val tlLum = sampleCircleLuminanceFull(
            pixels, width, height, canonToSrc,
            layout.orientationDotCheckTL.x * canonW,
            layout.orientationDotCheckTL.y * canonH,
            layout.orientationDotRadius * canonW * 0.75f
        )

        var rotated180 = false
        if (tlLum + 25f < brLum && tlLum < 145f) {
            rotated180 = true
            ordered = listOf(ordered[2], ordered[3], ordered[0], ordered[1])
            canonToSrc = PerspectiveMath.solveHomography(canonicalCorners, ordered)
                ?: return OmrReadResult(success = false, errorMessage = "Unable to solve rotated transform")
        }

        // Compute image quality score from corner contrast & aspect sanity
        val avgContrast = quadDown.map { it.contrast }.average().toFloat()
        val qualityScore = (avgContrast / 150f).coerceIn(0.15f, 1.0f)

        val warpedPixels = if (produceWarpedImage) {
            PerspectiveMath.warpPerspectiveArgb(
                srcPixels = pixels,
                srcW = width,
                srcH = height,
                dstToSrcH = canonToSrc,
                dstW = canonW,
                dstH = canonH
            )
        } else null

        // Sample & classify directly from bilinear-warped canonical buffer when present (faster + smooths noise)
        val samplePixels = warpedPixels ?: pixels
        val sampleW = if (warpedPixels != null) canonW else width
        val sampleH = if (warpedPixels != null) canonH else height
        val sampleHMatrix: DoubleArray? = if (warpedPixels != null) null else canonToSrc

        val (rollNumber, rollConfidence) = readRollNumber(
            samplePixels, sampleW, sampleH, sampleHMatrix, layout, canonW, canonH
        )
        val (detectedSet, setConfidence) = readPaperSet(
            samplePixels, sampleW, sampleH, sampleHMatrix, layout, canonW, canonH
        )
        val questionReads = readQuestions(
            samplePixels, sampleW, sampleH, sampleHMatrix, layout, canonW, canonH
        )
        val doubtful = questionReads
            .filter { it.state == BubbleState.DOUBTFUL || it.state == BubbleState.MULTI }
            .map { it.questionNumber }

        val normalizedDetectedCorners = ordered.map {
            NormalizedPoint(
                x = (it.x / width.toFloat()).coerceIn(0f, 1f),
                y = (it.y / height.toFloat()).coerceIn(0f, 1f)
            )
        }

        return OmrReadResult(
            success = true,
            rollNumber = rollNumber,
            rollConfidence = rollConfidence,
            detectedSetCode = detectedSet,
            setConfidence = setConfidence,
            questionReads = questionReads,
            doubtfulQuestions = doubtful,
            imageQualityScore = qualityScore,
            rotated180 = rotated180,
            detectedCornersNormalized = normalizedDetectedCorners,
            warpedPixels = warpedPixels,
            warpedWidth = if (warpedPixels != null) canonW else 0,
            warpedHeight = if (warpedPixels != null) canonH else 0
        )
    }

    private fun buildIntegral(gray: IntArray, w: Int, h: Int): LongArray {
        val integral = LongArray((w + 1) * (h + 1))
        val stride = w + 1
        for (y in 0 until h) {
            var rowSum = 0L
            val gRow = y * w
            val iRow = (y + 1) * stride
            val prevRow = y * stride
            for (x in 0 until w) {
                rowSum += gray[gRow + x]
                integral[iRow + x + 1] = integral[prevRow + x + 1] + rowSum
            }
        }
        return integral
    }

    private fun regionMean(integral: LongArray, w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int): Float {
        val cx0 = x0.coerceIn(0, w - 1)
        val cy0 = y0.coerceIn(0, h - 1)
        val cx1 = x1.coerceIn(cx0, w - 1)
        val cy1 = y1.coerceIn(cy0, h - 1)
        val stride = w + 1
        val sum = integral[(cy1 + 1) * stride + (cx1 + 1)] -
            integral[cy0 * stride + (cx1 + 1)] -
            integral[(cy1 + 1) * stride + cx0] +
            integral[cy0 * stride + cx0]
        val area = ((cx1 - cx0 + 1) * (cy1 - cy0 + 1)).coerceAtLeast(1)
        return sum.toFloat() / area
    }

    private fun adaptiveThreshold(
        gray: IntArray,
        integral: LongArray,
        w: Int,
        h: Int,
        thresholdMul: Float = 0.77f,
        minDelta: Float = 16f,
        maxLum: Int = 185
    ): ByteArray {
        val out = ByteArray(w * h)
        val rad = max(10, min(w, h) / 22)
        for (y in 0 until h) {
            val y0 = y - rad
            val y1 = y + rad
            val row = y * w
            for (x in 0 until w) {
                val lum = gray[row + x]
                if (lum > maxLum) continue
                val mean = regionMean(integral, w, h, x - rad, y0, x + rad, y1)
                if (lum < mean * thresholdMul && lum < mean - minDelta) {
                    out[row + x] = 1
                }
            }
        }
        return out
    }

    private fun findCornerCandidates(
        binary: ByteArray,
        gray: IntArray,
        w: Int,
        h: Int,
        minFill: Float,
        minContrast: Float
    ): List<CandidateBlob> {
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        val minDim = min(w, h)
        val minSide = max(4, (minDim * 0.011f).toInt())
        val maxSide = max(16, (minDim * 0.095f).toInt())
        val candidates = ArrayList<CandidateBlob>(32)

        val dx = intArrayOf(1, -1, 0, 0)
        val dy = intArrayOf(0, 0, 1, -1)

        for (y in 2 until (h - 2)) {
            val rowOffset = y * w
            for (x in 2 until (w - 2)) {
                val startIdx = rowOffset + x
                if (binary[startIdx] == 0.toByte() || visited[startIdx]) continue

                var head = 0
                var tail = 0
                queue[tail++] = startIdx
                visited[startIdx] = true

                var minX = x; var maxX = x
                var minY = y; var maxY = y
                var sumX = 0L; var sumY = 0L
                var area = 0
                var lumSum = 0L

                while (head < tail) {
                    val idx = queue[head++]
                    val px = idx % w
                    val py = idx / w
                    area++
                    sumX += px
                    sumY += py
                    lumSum += gray[idx]
                    if (px < minX) minX = px
                    if (px > maxX) maxX = px
                    if (py < minY) minY = py
                    if (py > maxY) maxY = py

                    if (area > maxSide * maxSide * 2) continue

                    for (d in 0 until 4) {
                        val nx = px + dx[d]
                        val ny = py + dy[d]
                        if (nx in 0 until w && ny in 0 until h) {
                            val nIdx = ny * w + nx
                            if (!visited[nIdx] && binary[nIdx] == 1.toByte()) {
                                visited[nIdx] = true
                                queue[tail++] = nIdx
                            }
                        }
                    }
                }

                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                if (bw !in minSide..maxSide || bh !in minSide..maxSide) continue

                val aspect = max(bw, bh).toFloat() / min(bw, bh).toFloat()
                if (aspect > 1.70f) continue

                val fillRatio = area.toFloat() / (bw * bh).toFloat()
                if (fillRatio < minFill) continue

                // Check quiet-zone bright ring around the candidate square
                val pad = max(2, max(bw, bh) / 2)
                var ringSum = 0L
                var ringCount = 0
                val rx0 = max(0, minX - pad)
                val rx1 = min(w - 1, maxX + pad)
                val ry0 = max(0, minY - pad)
                val ry1 = min(h - 1, maxY + pad)

                for (ry in ry0..ry1) {
                    val rOff = ry * w
                    for (rx in rx0..rx1) {
                        if (rx in (minX - 1)..(maxX + 1) && ry in (minY - 1)..(maxY + 1)) continue
                        ringSum += gray[rOff + rx]
                        ringCount++
                    }
                }
                if (ringCount == 0) continue
                val outerMean = ringSum.toFloat() / ringCount
                val innerMean = lumSum.toFloat() / area
                val contrast = outerMean - innerMean
                if (contrast < minContrast || outerMean < 85f) continue

                val squareness = 1f - ((aspect - 1f) / 0.7f).coerceIn(0f, 1f)
                val score = fillRatio * 0.45f + squareness * 0.35f + (contrast / 180f).coerceAtMost(1f) * 0.20f
                candidates.add(
                    CandidateBlob(
                        cx = sumX.toFloat() / area,
                        cy = sumY.toFloat() / area,
                        width = bw,
                        height = bh,
                        area = area,
                        fillRatio = fillRatio,
                        contrast = contrast,
                        score = score
                    )
                )
            }
        }

        return candidates
    }

    private fun selectBestCornerQuad(blobs: List<CandidateBlob>, w: Int, h: Int): List<CandidateBlob>? {
        if (blobs.size < 4) return null

        val midX = w * 0.5f
        val midY = h * 0.5f
        val maxDist = hypot(w.toFloat(), h.toFloat()).coerceAtLeast(1f)
        val maxArea = (blobs.maxOfOrNull { it.area } ?: 1).toFloat().coerceAtLeast(1f)

        fun rankForCorner(list: List<CandidateBlob>, cornerX: Float, cornerY: Float): List<CandidateBlob> {
            return list.sortedByDescending { b ->
                val proximity = 1f - (hypot(b.cx - cornerX, b.cy - cornerY) / maxDist)
                val sizeTerm = (b.area / maxArea).coerceIn(0f, 1f)
                b.score * 0.35f + proximity * 0.45f + sizeTerm * 0.20f
            }.take(8)
        }

        val tlCands = rankForCorner(blobs.filter { it.cx < midX && it.cy < midY }, 0f, 0f)
        val trCands = rankForCorner(blobs.filter { it.cx >= midX && it.cy < midY }, w.toFloat(), 0f)
        val brCands = rankForCorner(blobs.filter { it.cx >= midX && it.cy >= midY }, w.toFloat(), h.toFloat())
        val blCands = rankForCorner(blobs.filter { it.cx < midX && it.cy >= midY }, 0f, h.toFloat())

        if (tlCands.isEmpty() || trCands.isEmpty() || brCands.isEmpty() || blCands.isEmpty()) {
            return null
        }

        var bestQuad: List<CandidateBlob>? = null
        var bestQuadScore = -1f
        val imgArea = (w * h).toFloat()

        for (tl in tlCands) {
            for (tr in trCands) {
                for (br in brCands) {
                    for (bl in blCands) {
                        val quadArea = quadArea(tl, tr, br, bl)
                        val areaFrac = quadArea / imgArea
                        if (areaFrac < 0.12f) continue
                        if (!isConvexQuad(tl, tr, br, bl)) continue

                        // Check size consistency of the 4 corner squares
                        val sizes = listOf(tl.area, tr.area, br.area, bl.area)
                        val maxA = sizes.max().toFloat()
                        val minA = sizes.min().toFloat().coerceAtLeast(1f)
                        if (maxA / minA > 3.2f) continue

                        val topW = hypot(tr.cx - tl.cx, tr.cy - tl.cy)
                        val botW = hypot(br.cx - bl.cx, br.cy - bl.cy)
                        val leftH = hypot(bl.cx - tl.cx, bl.cy - tl.cy)
                        val rightH = hypot(br.cx - tr.cx, br.cy - tr.cy)
                        if (min(topW, botW) < w * 0.2f || min(leftH, rightH) < h * 0.2f) continue

                        val wRatio = max(topW, botW) / min(topW, botW).coerceAtLeast(1f)
                        val hRatio = max(leftH, rightH) / min(leftH, rightH).coerceAtLeast(1f)
                        if (wRatio > 1.45f || hRatio > 1.45f) continue

                        val avgBlobScore = (tl.score + tr.score + br.score + bl.score) * 0.25f
                        val symScore = 1f - ((wRatio - 1f) + (hRatio - 1f)) * 0.5f
                        val totalScore = avgBlobScore * 0.45f + areaFrac.coerceAtMost(0.9f) * 0.35f + symScore * 0.20f

                        if (totalScore > bestQuadScore) {
                            bestQuadScore = totalScore
                            bestQuad = listOf(tl, tr, br, bl)
                        }
                    }
                }
            }
        }
        return bestQuad
    }

    private fun quadArea(tl: CandidateBlob, tr: CandidateBlob, br: CandidateBlob, bl: CandidateBlob): Float {
        val sum1 = tl.cx * tr.cy + tr.cx * br.cy + br.cx * bl.cy + bl.cx * tl.cy
        val sum2 = tl.cy * tr.cx + tr.cy * br.cx + br.cy * bl.cx + bl.cy * tl.cx
        return abs(sum1 - sum2) * 0.5f
    }

    private fun isConvexQuad(tl: CandidateBlob, tr: CandidateBlob, br: CandidateBlob, bl: CandidateBlob): Boolean {
        val pts = listOf(tl, tr, br, bl)
        var sign = 0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.cx - a.cx) * (c.cy - b.cy) - (b.cy - a.cy) * (c.cx - b.cx)
            val s = if (cross > 0f) 1 else if (cross < 0f) -1 else 0
            if (s == 0) return false
            if (sign == 0) sign = s else if (sign != s) return false
        }
        return true
    }

    private fun refineCornerCenter(
        pixels: IntArray,
        width: Int,
        height: Int,
        approxX: Float,
        approxY: Float,
        radius: Int
    ): PerspectiveMath.Point2D {
        val cx0 = approxX.roundToInt()
        val cy0 = approxY.roundToInt()
        val xStart = max(0, cx0 - radius)
        val xEnd = min(width - 1, cx0 + radius)
        val yStart = max(0, cy0 - radius)
        val yEnd = min(height - 1, cy0 + radius)

        var minL = 255
        var maxL = 0
        for (y in yStart..yEnd) {
            val row = y * width
            for (x in xStart..xEnd) {
                val c = pixels[row + x]
                val lum = (77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)) ushr 8
                if (lum < minL) minL = lum
                if (lum > maxL) maxL = lum
            }
        }
        val thresh = minL + ((maxL - minL) * 0.42f)
        var sumX = 0.0
        var sumY = 0.0
        var count = 0
        for (y in yStart..yEnd) {
            val row = y * width
            for (x in xStart..xEnd) {
                val c = pixels[row + x]
                val lum = (77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)) ushr 8
                if (lum <= thresh) {
                    sumX += x
                    sumY += y
                    count++
                }
            }
        }
        return if (count > 4) {
            PerspectiveMath.Point2D((sumX / count).toFloat(), (sumY / count).toFloat())
        } else {
            PerspectiveMath.Point2D(approxX, approxY)
        }
    }

    private fun samplePixelLuminance(pixels: IntArray, w: Int, h: Int, x: Float, y: Float): Float {
        val ix = x.roundToInt().coerceIn(0, w - 1)
        val iy = y.roundToInt().coerceIn(0, h - 1)
        val c = pixels[iy * w + ix]
        return ((77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)) ushr 8).toFloat()
    }

    private fun sampleCircleLuminanceFull(
        pixels: IntArray,
        w: Int,
        h: Int,
        canonToSrc: DoubleArray,
        canonCx: Float,
        canonCy: Float,
        canonRadius: Float
    ): Float {
        val pt = FloatArray(2)
        val r = max(2f, canonRadius)
        val step = max(1f, r / 3.5f)
        var sum = 0f
        var count = 0
        var dy = -r
        while (dy <= r) {
            var dx = -r
            while (dx <= r) {
                if (dx * dx + dy * dy <= r * r) {
                    PerspectiveMath.project(canonToSrc, canonCx + dx, canonCy + dy, pt)
                    sum += samplePixelLuminance(pixels, w, h, pt[0], pt[1])
                    count++
                }
                dx += step
            }
            dy += step
        }
        return if (count > 0) sum / count else 255f
    }

    /**
     * Multi-feature bubble fill scorer: combines normalized mean darkness inside the inner core
     * with the fraction of darkened core pixels relative to an 8-point local paper-white estimate.
     */
    private fun sampleBubbleFill(
        pixels: IntArray,
        w: Int,
        h: Int,
        canonToSrc: DoubleArray?,
        slot: BubbleSlot,
        canonW: Int,
        canonH: Int
    ): Float {
        val cx = slot.cx * canonW
        val cy = slot.cy * canonH
        val rPx = slot.radius * canonW

        // 8-point local paper white reference outside the circular border
        val pt = FloatArray(2)
        val outerD = rPx * 1.28f
        val outerCard = rPx * 1.35f
        val refs = FloatArray(8)
        val offsets = arrayOf(
            floatArrayOf(-outerD, -outerD),
            floatArrayOf(outerD, -outerD),
            floatArrayOf(-outerD, outerD),
            floatArrayOf(outerD, outerD),
            floatArrayOf(0f, -outerCard),
            floatArrayOf(0f, outerCard),
            floatArrayOf(-outerCard, 0f),
            floatArrayOf(outerCard, 0f)
        )
        for (i in 0 until 8) {
            val rx = cx + offsets[i][0]
            val ry = cy + offsets[i][1]
            if (canonToSrc != null) {
                PerspectiveMath.project(canonToSrc, rx, ry, pt)
                refs[i] = samplePixelLuminance(pixels, w, h, pt[0], pt[1])
            } else {
                refs[i] = samplePixelLuminance(pixels, w, h, rx, ry)
            }
        }
        refs.sort()
        // 6th sample (~75th percentile) resists neighbor marks while accurately reflecting local lighting
        val paperWhite = refs[5].coerceAtLeast(80f)
        val darkCutoff = paperWhite * 0.72f

        val rOuter = max(2f, rPx * 0.68f)
        val rOuterSq = rOuter * rOuter
        val rInnerVoidSq = (rPx * 0.42f) * (rPx * 0.42f)
        val step = max(0.45f, rOuter / 6.0f)

        var lumSum = 0f
        var darkCount = 0
        var totalCount = 0
        var ringLumSum = 0f
        var ringDarkCount = 0
        var ringTotalCount = 0

        var dy = -rOuter
        while (dy <= rOuter) {
            var dx = -rOuter
            while (dx <= rOuter) {
                val d2 = dx * dx + dy * dy
                if (d2 <= rOuterSq) {
                    val lum = if (canonToSrc != null) {
                        PerspectiveMath.project(canonToSrc, cx + dx, cy + dy, pt)
                        samplePixelLuminance(pixels, w, h, pt[0], pt[1])
                    } else {
                        samplePixelLuminance(pixels, w, h, cx + dx, cy + dy)
                    }
                    lumSum += lum
                    if (lum < darkCutoff) darkCount++
                    totalCount++
                    if (d2 >= rInnerVoidSq) {
                        ringLumSum += lum
                        if (lum < darkCutoff) ringDarkCount++
                        ringTotalCount++
                    }
                }
                dx += step
            }
            dy += step
        }
        if (totalCount == 0) return 0f

        val fullMeanDarkness = ((paperWhite - (lumSum / totalCount)) / paperWhite).coerceIn(0f, 1f)
        val fullDarkCoverage = (darkCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
        val fullScore = (fullMeanDarkness * 0.60f + fullDarkCoverage * 0.40f).coerceIn(0f, 1f)
        if (ringTotalCount == 0) return fullScore

        val ringMeanDarkness = ((paperWhite - (ringLumSum / ringTotalCount)) / paperWhite).coerceIn(0f, 1f)
        val ringDarkCoverage = (ringDarkCount.toFloat() / ringTotalCount.toFloat()).coerceIn(0f, 1f)
        val ringScore = (ringMeanDarkness * 0.55f + ringDarkCoverage * 0.45f).coerceIn(0f, 1f)
        // Outer annulus moat (0.42..0.68r) avoids centered printed letters (A-E / 0-9) while capturing real ink/pencil marks
        return (ringScore * 0.85f + fullScore * 0.15f).coerceIn(0f, 1f)
    }

    private fun readRollNumber(
        pixels: IntArray,
        w: Int,
        h: Int,
        canonToSrc: DoubleArray?,
        layout: OmrTemplateLayout,
        canonW: Int,
        canonH: Int
    ): Pair<String, Float> {
        val sb = StringBuilder()
        var totalConf = 0f
        var filledDigits = 0

        for (colSlots in layout.rollColumns) {
            val fills = colSlots.map { sampleBubbleFill(pixels, w, h, canonToSrc, it, canonW, canonH) }
            val minFill = fills.minOrNull() ?: 0f
            val indexed = fills.mapIndexed { idx, v -> idx to v }.sortedByDescending { it.second }
            val best = indexed[0]
            val second = indexed.getOrNull(1)?.second ?: 0f
            val deltaFromBase = best.second - minFill
            val margin = best.second - second

            if (best.second >= 0.21f && deltaFromBase >= 0.13f && margin >= 0.06f) {
                sb.append(best.first)
                totalConf += (margin / 0.35f).coerceIn(0.4f, 1f)
                filledDigits++
            } else {
                sb.append('0')
            }
        }
        val avgConf = if (filledDigits > 0) totalConf / layout.rollColumns.size else 0f
        return sb.toString() to avgConf
    }

    private fun readPaperSet(
        pixels: IntArray,
        w: Int,
        h: Int,
        canonToSrc: DoubleArray?,
        layout: OmrTemplateLayout,
        canonW: Int,
        canonH: Int
    ): Pair<String, Float> {
        if (layout.setBubbles.isEmpty()) return "A" to 1f
        val fills = layout.setBubbles.map { sampleBubbleFill(pixels, w, h, canonToSrc, it, canonW, canonH) }
        val minFill = fills.minOrNull() ?: 0f
        val indexed = fills.mapIndexed { idx, v -> idx to v }.sortedByDescending { it.second }
        val best = indexed[0]
        val second = indexed.getOrNull(1)?.second ?: 0f
        return if (best.second >= 0.20f && (best.second - minFill) >= 0.12f) {
            ('A' + best.first).toString() to ((best.second - second) / 0.3f).coerceIn(0.4f, 1f)
        } else {
            "A" to 0.3f
        }
    }

    private fun readQuestions(
        pixels: IntArray,
        w: Int,
        h: Int,
        canonToSrc: DoubleArray?,
        layout: OmrTemplateLayout,
        canonW: Int,
        canonH: Int
    ): List<QuestionBubbleRead> {
        val allRowFills = layout.questionRows.map { row ->
            row.bubbles.map { sampleBubbleFill(pixels, w, h, canonToSrc, it, canonW, canonH) }
        }
        // Sheet-wide empty-bubble baseline (30th percentile of row minimums) resists rows where all bubbles are filled
        val rowMins = allRowFills.mapNotNull { it.minOrNull() }.sorted()
        val sheetBlankRef = if (rowMins.isNotEmpty()) {
            rowMins[(rowMins.size * 0.30f).toInt().coerceIn(0, rowMins.lastIndex)].coerceAtMost(0.16f)
        } else 0.06f

        return layout.questionRows.mapIndexed { rowIdx, row ->
            val fills = allRowFills[rowIdx]
            val rowMin = fills.minOrNull() ?: 0f
            val effectiveBlank = min(rowMin, sheetBlankRef + 0.035f)
            val sorted = fills.mapIndexed { idx, v -> idx to v }.sortedByDescending { it.second }
            val bestVal = sorted[0].second
            val secondVal = sorted.getOrNull(1)?.second ?: 0f

            // Primary filled bubbles clearly above both absolute darkness and empty baseline
            val primaryMarked = fills.mapIndexedNotNull { idx, v ->
                if (v >= 0.21f && (v - effectiveBlank) >= 0.125f) idx else null
            }

            // Secondary multi-mark pass: catch partial fills, lighter pen/pencil marks, ticks, or crosses on extra bubbles
            val secondaryMarked = fills.mapIndexedNotNull { idx, v ->
                if (v >= 0.195f && (v - effectiveBlank) >= 0.105f) idx else null
            }

            var marked = when {
                primaryMarked.isNotEmpty() && secondaryMarked.size > primaryMarked.size -> secondaryMarked
                primaryMarked.isNotEmpty() -> primaryMarked
                secondaryMarked.size > 1 -> secondaryMarked
                else -> emptyList()
            }

            // Anti-tie guard: if top two bubbles are nearly tied and noticeably darker than blank, treat as MULTI
            if (marked.size == 1 && (bestVal - secondVal) < 0.07f && secondVal >= (effectiveBlank + 0.075f) && sorted.size > 1) {
                marked = listOf(marked[0], sorted[1].first).distinct().sorted()
            }

            val state: BubbleState
            val selected: Int?
            val confidence: Float

            when {
                marked.size > 1 -> {
                    state = BubbleState.MULTI
                    selected = null
                    confidence = 0.25f
                }
                marked.size == 1 -> {
                    val margin = bestVal - secondVal
                    if (margin < 0.06f) {
                        state = BubbleState.DOUBTFUL
                        selected = marked[0]
                        confidence = 0.45f
                    } else {
                        state = BubbleState.FILLED
                        selected = marked[0]
                        confidence = (margin / 0.35f).coerceIn(0.6f, 1.0f)
                    }
                }
                else -> {
                    // Check if there is a single borderline faint pencil mark worth flagging as DOUBTFUL
                    if (bestVal >= 0.17f && (bestVal - effectiveBlank) >= 0.095f && (bestVal - secondVal) >= 0.065f) {
                        state = BubbleState.DOUBTFUL
                        selected = sorted[0].first
                        confidence = 0.35f
                    } else {
                        state = BubbleState.EMPTY
                        selected = null
                        confidence = 0.9f
                    }
                }
            }

            QuestionBubbleRead(
                questionNumber = row.questionNumber,
                selectedOption = selected,
                markedOptions = marked,
                state = state,
                optionScores = fills,
                confidence = confidence
            )
        }
    }
}
