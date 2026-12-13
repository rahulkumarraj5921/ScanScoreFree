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

    const val WARPED_WIDTH = 900
    const val WARPED_HEIGHT = 1274 // 900 * 842 / 595
    const val HALF_WARPED_WIDTH = 900
    const val HALF_WARPED_HEIGHT = 637 // 900 * 421 / 595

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
    fun detectCornersOnly(
        pixels: IntArray,
        width: Int,
        height: Int,
        expectedHalfSheet: Boolean? = null
    ): List<NormalizedPoint> {
        if (width < 120 || height < 120 || pixels.size.toLong() < width.toLong() * height) return emptyList()
        val found = findCornerQuad(pixels, width, height, targetShort = 320f, expectedHalfSheet = expectedHalfSheet)
            ?: return emptyList()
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
        targetShort: Float,
        expectedHalfSheet: Boolean? = null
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

        // Pass 1: Crisp solid squares (strictest shape & area match)
        var blobs = findCornerCandidates(binary, gray, dw, dh, minFill = 0.56f, minContrast = 35f, maxAspect = 1.48f)
        var quadDown = selectBestCornerQuad(blobs, dw, dh, expectedHalfSheet, areaFactor = 0.34f)

        // Pass 2: Cross-erosion severs thin 1-2px border lines accidentally bridging corner squares
        if (quadDown == null) {
            val eroded = erodeCross3(binary, dw, dh)
            blobs = findCornerCandidates(
                eroded, gray, dw, dh,
                minFill = 0.52f, minContrast = 28f, maxAspect = 1.52f,
                minSideOverride = max(3, (min(dw, dh) * 0.008f).toInt())
            )
            quadDown = selectBestCornerQuad(blobs, dw, dh, expectedHalfSheet, areaFactor = 0.18f)
        }

        // Pass 3: Slightly relaxed fill/contrast without erosion
        if (quadDown == null) {
            blobs = findCornerCandidates(binary, gray, dw, dh, minFill = 0.45f, minContrast = 24f, maxAspect = 1.55f)
            quadDown = selectBestCornerQuad(blobs, dw, dh, expectedHalfSheet, areaFactor = 0.30f)
        }

        // Pass 4: Soft adaptive threshold + erosion fallback for dim indoor lighting
        if (quadDown == null) {
            val softBinary = adaptiveThreshold(gray, integral, dw, dh, thresholdMul = 0.85f, minDelta = 10f, maxLum = 205)
            blobs = findCornerCandidates(softBinary, gray, dw, dh, minFill = 0.44f, minContrast = 18f, maxAspect = 1.55f)
            quadDown = selectBestCornerQuad(blobs, dw, dh, expectedHalfSheet, areaFactor = 0.28f)
            if (quadDown == null) {
                val erodedSoft = erodeCross3(softBinary, dw, dh)
                blobs = findCornerCandidates(
                    erodedSoft, gray, dw, dh,
                    minFill = 0.48f, minContrast = 22f, maxAspect = 1.55f,
                    minSideOverride = max(3, (min(dw, dh) * 0.008f).toInt())
                )
                quadDown = selectBestCornerQuad(blobs, dw, dh, expectedHalfSheet, areaFactor = 0.16f)
            }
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
        if (width < 120 || height < 120 || pixels.size.toLong() < width.toLong() * height) {
            return OmrReadResult(
                success = false,
                errorMessage = "Image resolution (${width}x${height}) is too small for OMR detection. Use a sharper image."
            )
        }

        val layout = OmrTemplateGeometry.computeLayout(spec)
        val detected = findCornerQuad(
            pixels = pixels,
            width = width,
            height = height,
            targetShort = 440f,
            expectedHalfSheet = layout.isHalfSheet
        ) ?: return OmrReadResult(
            success = false,
            errorMessage = "Could not find all 4 black corner squares. Keep the entire ${
                if (layout.isHalfSheet) "${spec.questionCount}Q cut half-sheet" else "A4 OMR sheet"
            } flat, bright, and uncropped inside the frame."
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
        if (tlLum + 25f < brLum && tlLum < 155f) {
            rotated180 = true
            ordered = listOf(ordered[2], ordered[3], ordered[0], ordered[1])
            canonToSrc = PerspectiveMath.solveHomography(canonicalCorners, ordered)
                ?: return OmrReadResult(success = false, errorMessage = "Unable to solve rotated transform")
        }

        // Post-homography sanity check: verify warped corners & orientation dot match the expected sheet layout
        val validCornerCount = verifyWarpedCorners(pixels, width, height, canonToSrc, layout, canonW, canonH)
        if (validCornerCount < 3) {
            return OmrReadResult(
                success = false,
                errorMessage = "Corner marks could not be aligned cleanly ($validCornerCount/4 verified). Ensure this photo matches a ${spec.questionCount}Q OMR sheet and all 4 corners are clearly visible."
            )
        }
        val finalBrLum = if (rotated180) {
            sampleCircleLuminanceFull(
                pixels, width, height, canonToSrc,
                layout.orientationDotBR.x * canonW,
                layout.orientationDotBR.y * canonH,
                layout.orientationDotRadius * canonW * 0.75f
            )
        } else brLum
        val finalTlLum = if (rotated180) {
            sampleCircleLuminanceFull(
                pixels, width, height, canonToSrc,
                layout.orientationDotCheckTL.x * canonW,
                layout.orientationDotCheckTL.y * canonH,
                layout.orientationDotRadius * canonW * 0.75f
            )
        } else tlLum
        if (finalBrLum > min(200f, finalTlLum * 0.80f) || (finalTlLum - finalBrLum) < 22f) {
            return OmrReadResult(
                success = false,
                errorMessage = if (layout.isHalfSheet) {
                    "This image does not match a cut 50Q half-sheet layout. If you printed 2 sheets on 1 A4 page, cut along the dotted line first (or check the selected exam matches the printed sheet)."
                } else {
                    "Template mismatch or blurry sheet: orientation marker not found. Check that the selected exam (${spec.questionCount}Q) matches the printed OMR sheet."
                }
            )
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
        var activeLayout = layout
        var finalWarpedPixels = warpedPixels
        var samplePixels = finalWarpedPixels ?: pixels
        var sampleW = if (finalWarpedPixels != null) canonW else width
        var sampleH = if (finalWarpedPixels != null) canonH else height
        var sampleHMatrix: DoubleArray? = if (finalWarpedPixels != null) null else canonToSrc

        // Compatibility guard for v1.6.0 pre-printed 50Q slips: compare zero-shift printed-ring alignment across all 3 columns
        if (layout.isHalfSheet) {
            val currentFit = scoreLayoutRingFit(samplePixels, sampleW, sampleH, sampleHMatrix, layout, canonW, canonH)
            val legacyLayout = OmrTemplateGeometry.computeLegacyV16HalfSheetLayout(spec)
            val legacyCanonCorners = listOf(
                PerspectiveMath.Point2D(legacyLayout.cornerTL.x * canonW, legacyLayout.cornerTL.y * canonH),
                PerspectiveMath.Point2D(legacyLayout.cornerTR.x * canonW, legacyLayout.cornerTR.y * canonH),
                PerspectiveMath.Point2D(legacyLayout.cornerBR.x * canonW, legacyLayout.cornerBR.y * canonH),
                PerspectiveMath.Point2D(legacyLayout.cornerBL.x * canonW, legacyLayout.cornerBL.y * canonH)
            )
            val legacyH = PerspectiveMath.solveHomography(legacyCanonCorners, ordered)
            if (legacyH != null) {
                val legacyFit = scoreLayoutRingFit(pixels, width, height, legacyH, legacyLayout, canonW, canonH)
                if (legacyFit > 45f && legacyFit > currentFit + 25f) {
                    activeLayout = legacyLayout
                    canonToSrc = legacyH
                    if (produceWarpedImage) {
                        finalWarpedPixels = PerspectiveMath.warpPerspectiveArgb(pixels, width, height, legacyH, canonW, canonH)
                        samplePixels = finalWarpedPixels
                        sampleW = canonW
                        sampleH = canonH
                        sampleHMatrix = null
                    } else {
                        sampleHMatrix = legacyH
                    }
                }
            }
        }

        val (rollNumber, rollConfidence) = readRollNumber(
            samplePixels, sampleW, sampleH, sampleHMatrix, activeLayout, canonW, canonH
        )
        val (detectedSet, setConfidence) = readPaperSet(
            samplePixels, sampleW, sampleH, sampleHMatrix, activeLayout, canonW, canonH
        )
        val questionReads = readQuestions(
            samplePixels, sampleW, sampleH, sampleHMatrix, activeLayout, canonW, canonH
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
            warpedPixels = finalWarpedPixels,
            warpedWidth = if (finalWarpedPixels != null) canonW else 0,
            warpedHeight = if (finalWarpedPixels != null) canonH else 0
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

    private fun erodeCross3(binary: ByteArray, w: Int, h: Int): ByteArray {
        val out = ByteArray(w * h)
        for (y in 1 until (h - 1)) {
            val row = y * w
            val prev = (y - 1) * w
            val next = (y + 1) * w
            for (x in 1 until (w - 1)) {
                val idx = row + x
                if (binary[idx] == 1.toByte() &&
                    binary[idx - 1] == 1.toByte() &&
                    binary[idx + 1] == 1.toByte() &&
                    binary[prev + x] == 1.toByte() &&
                    binary[next + x] == 1.toByte()
                ) {
                    out[idx] = 1
                }
            }
        }
        return out
    }

    private fun verifyWarpedCorners(
        pixels: IntArray,
        width: Int,
        height: Int,
        canonToSrc: DoubleArray,
        layout: OmrTemplateLayout,
        canonW: Int,
        canonH: Int
    ): Int {
        val corners = listOf(layout.cornerTL, layout.cornerTR, layout.cornerBR, layout.cornerBL)
        val pt = FloatArray(2)
        val cRad = (layout.cornerSize * canonW * 0.28f).coerceAtLeast(2.2f)
        val stepPx = layout.cornerSize * canonW * 0.90f
        val quietOffsets = arrayOf(
            floatArrayOf(stepPx, 0f),
            floatArrayOf(-stepPx, 0f),
            floatArrayOf(0f, stepPx),
            floatArrayOf(0f, -stepPx)
        )
        val quietSamples = FloatArray(4)
        var verified = 0
        corners.forEach { corner ->
            val cx = corner.x * canonW
            val cy = corner.y * canonH
            val coreLum = sampleCircleLuminanceFull(pixels, width, height, canonToSrc, cx, cy, cRad)
            for (k in 0 until 4) {
                PerspectiveMath.project(canonToSrc, cx + quietOffsets[k][0], cy + quietOffsets[k][1], pt)
                quietSamples[k] = samplePixelLuminanceBilinear(pixels, width, height, pt[0], pt[1])
            }
            quietSamples.sort()
            // At least 3 of the 4 cardinal sides around an isolated black fiducial square must be bright white quiet zone
            if (coreLum < 165f && (quietSamples[1] - coreLum) >= 22f && quietSamples[3] >= 100f) {
                verified++
            }
        }
        return verified
    }

    private fun findCornerCandidates(
        binary: ByteArray,
        gray: IntArray,
        w: Int,
        h: Int,
        minFill: Float,
        minContrast: Float,
        maxAspect: Float = 1.62f,
        minSideOverride: Int? = null
    ): List<CandidateBlob> {
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        val minDim = min(w, h)
        val minSide = minSideOverride ?: max(4, (minDim * 0.011f).toInt())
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
                if (aspect > maxAspect) continue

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

    private fun selectBestCornerQuad(
        blobs: List<CandidateBlob>,
        w: Int,
        h: Int,
        expectedHalfSheet: Boolean? = null,
        areaFactor: Float = 0.25f
    ): List<CandidateBlob>? {
        if (blobs.size < 4) return null

        val maxDist = hypot(w.toFloat(), h.toFloat()).coerceAtLeast(1f)
        val maxArea = (blobs.maxOfOrNull { it.area } ?: 1).toFloat().coerceAtLeast(1f)
        val imgArea = (w * h).toFloat()

        fun rankForCorner(list: List<CandidateBlob>, cornerX: Float, cornerY: Float): List<CandidateBlob> {
            return list.sortedByDescending { b ->
                val proximity = 1f - (hypot(b.cx - cornerX, b.cy - cornerY) / maxDist)
                val sizeTerm = (b.area / maxArea).coerceIn(0f, 1f)
                b.score * 0.35f + proximity * 0.30f + sizeTerm * 0.35f
            }.take(8)
        }

        fun evalSplit(splitX: Float, splitY: Float, x0: Float, y0: Float, x1: Float, y1: Float): Pair<List<CandidateBlob>, Float>? {
            val tlCands = rankForCorner(blobs.filter { it.cx < splitX && it.cy < splitY }, x0, y0)
            val trCands = rankForCorner(blobs.filter { it.cx >= splitX && it.cy < splitY }, x1, y0)
            val brCands = rankForCorner(blobs.filter { it.cx >= splitX && it.cy >= splitY }, x1, y1)
            val blCands = rankForCorner(blobs.filter { it.cx < splitX && it.cy >= splitY }, x0, y1)
            if (tlCands.isEmpty() || trCands.isEmpty() || brCands.isEmpty() || blCands.isEmpty()) return null

            var bestQuad: List<CandidateBlob>? = null
            var bestScore = -1f
            for (tl in tlCands) {
                for (tr in trCands) {
                    for (br in brCands) {
                        for (bl in blCands) {
                            val quadArea = quadArea(tl, tr, br, bl)
                            val areaFrac = quadArea / imgArea
                            if (areaFrac < 0.08f) continue
                            if (!isConvexQuad(tl, tr, br, bl)) continue

                            val sizes = listOf(tl.area, tr.area, br.area, bl.area)
                            val maxA = sizes.max().toFloat()
                            val minA = sizes.min().toFloat().coerceAtLeast(1f)
                            if (maxA / minA > 2.8f) continue

                            val topW = hypot(tr.cx - tl.cx, tr.cy - tl.cy)
                            val botW = hypot(br.cx - bl.cx, br.cy - bl.cy)
                            val leftH = hypot(bl.cx - tl.cx, bl.cy - tl.cy)
                            val rightH = hypot(br.cx - tr.cx, br.cy - tr.cy)
                            if (min(topW, botW) < w * 0.16f || min(leftH, rightH) < h * 0.16f) continue

                            val wRatio = max(topW, botW) / min(topW, botW).coerceAtLeast(1f)
                            val hRatio = max(leftH, rightH) / min(leftH, rightH).coerceAtLeast(1f)
                            if (wRatio > 1.40f || hRatio > 1.40f) continue

                            // Reject sheared false diamonds: diagonals must balance & corner angles near 90 deg
                            val diag1 = hypot(br.cx - tl.cx, br.cy - tl.cy)
                            val diag2 = hypot(bl.cx - tr.cx, bl.cy - tr.cy)
                            val diagRatio = max(diag1, diag2) / min(diag1, diag2).coerceAtLeast(1f)
                            if (diagRatio > 1.32f) continue

                            if (!hasReasonableCornerAngles(tl, tr, br, bl)) continue

                            val quadW = (topW + botW) * 0.5f
                            val quadH = (leftH + rightH) * 0.5f
                            val quadAspect = max(quadW, quadH) / min(quadW, quadH).coerceAtLeast(1f)
                            if (quadAspect < 1.10f || quadAspect > 2.02f) continue

                            // Scale-invariant corner size check: reject tiny text letters masquerading as corners
                            val expSide = if (expectedHalfSheet == true) {
                                max(quadW, quadH) * 0.024f
                            } else {
                                min(quadW, quadH) * 0.026f
                            }
                            val expArea = (expSide * expSide).coerceAtLeast(16f)
                            val avgArea = sizes.average().toFloat()
                            if (avgArea < expArea * areaFactor) continue

                            val avgBlobScore = (tl.score + tr.score + br.score + bl.score) * 0.25f
                            val symScore = 1f - ((wRatio - 1f) + (hRatio - 1f) + (diagRatio - 1f)) * 0.35f
                            val sizeConsistency = 1f - ((maxA / minA - 1f) / 2f).coerceIn(0f, 1f)
                            val totalScore = avgBlobScore * 0.40f +
                                areaFrac.coerceAtMost(0.9f) * 0.30f +
                                symScore * 0.20f +
                                sizeConsistency * 0.10f

                            if (totalScore > bestScore) {
                                bestScore = totalScore
                                bestQuad = listOf(tl, tr, br, bl)
                            }
                        }
                    }
                }
            }
            return bestQuad?.let { it to bestScore }
        }

        // Primary split around image center
        val centerRes = evalSplit(w * 0.5f, h * 0.5f, 0f, 0f, w.toFloat(), h.toFloat())
        if (centerRes != null) return centerRes.first

        // Secondary split around bounding box of strong square blobs (handles letterboxed screenshots & off-center sheets)
        val strongBlobs = blobs.filter { it.area >= max(18, (min(w, h) * 0.014f).let { s -> (s * s).toInt() }) }
        val ref = if (strongBlobs.size >= 4) strongBlobs else blobs
        val minBx = ref.minOf { it.cx }
        val maxBx = ref.maxOf { it.cx }
        val minBy = ref.minOf { it.cy }
        val maxBy = ref.maxOf { it.cy }
        return evalSplit((minBx + maxBx) * 0.5f, (minBy + maxBy) * 0.5f, minBx, minBy, maxBx, maxBy)?.first
    }

    private fun hasReasonableCornerAngles(tl: CandidateBlob, tr: CandidateBlob, br: CandidateBlob, bl: CandidateBlob): Boolean {
        val pts = listOf(tl, tr, br, bl)
        for (i in 0 until 4) {
            val prev = pts[(i + 3) % 4]
            val curr = pts[i]
            val next = pts[(i + 1) % 4]
            val ux = prev.cx - curr.cx
            val uy = prev.cy - curr.cy
            val vx = next.cx - curr.cx
            val vy = next.cy - curr.cy
            val len1 = hypot(ux, uy)
            val len2 = hypot(vx, vy)
            if (len1 < 1f || len2 < 1f) return false
            val cosTheta = abs((ux * vx + uy * vy) / (len1 * len2))
            if (cosTheta > 0.42f) return false // angle outside ~65..115 deg
        }
        return true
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

    /**
     * Sub-pixel corner square centroid via bounded 4-connected flood-fill from the darkest core pixel,
     * preventing adjacent outer L-brackets or header borders from pulling the centroid outward.
     */
    private fun refineCornerCenter(
        pixels: IntArray,
        width: Int,
        height: Int,
        approxX: Float,
        approxY: Float,
        radius: Int
    ): PerspectiveMath.Point2D {
        val cx0 = approxX.roundToInt().coerceIn(0, width - 1)
        val cy0 = approxY.roundToInt().coerceIn(0, height - 1)
        val safeRad = radius.coerceAtLeast(5)
        val xStart = max(0, cx0 - safeRad)
        val xEnd = min(width - 1, cx0 + safeRad)
        val yStart = max(0, cy0 - safeRad)
        val yEnd = min(height - 1, cy0 + safeRad)
        val winW = xEnd - xStart + 1
        val winH = yEnd - yStart + 1
        if (winW <= 2 || winH <= 2) return PerspectiveMath.Point2D(approxX, approxY)

        val lums = IntArray(winW * winH)
        var minL = 255
        var maxL = 0
        val seedRad = max(2, safeRad / 3)
        var seedMinL = 256
        var seedLx = cx0 - xStart
        var seedLy = cy0 - yStart

        for (y in yStart..yEnd) {
            val row = y * width
            val wy = y - yStart
            val wRow = wy * winW
            for (x in xStart..xEnd) {
                val c = pixels[row + x]
                val lum = (77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)) ushr 8
                val wx = x - xStart
                lums[wRow + wx] = lum
                if (lum < minL) minL = lum
                if (lum > maxL) maxL = lum
                if (abs(x - cx0) <= seedRad && abs(y - cy0) <= seedRad && lum < seedMinL) {
                    seedMinL = lum
                    seedLx = wx
                    seedLy = wy
                }
            }
        }
        val thresh = minL + ((maxL - minL) * 0.44f)
        if (seedMinL > thresh) return PerspectiveMath.Point2D(approxX, approxY)

        val visited = BooleanArray(winW * winH)
        val queue = IntArray(winW * winH)
        var head = 0
        var tail = 0
        val seedIdx = seedLy * winW + seedLx
        queue[tail++] = seedIdx
        visited[seedIdx] = true

        var sumX = 0.0
        var sumY = 0.0
        var count = 0
        val dx = intArrayOf(1, -1, 0, 0)
        val dy = intArrayOf(0, 0, 1, -1)

        while (head < tail) {
            val idx = queue[head++]
            val wx = idx % winW
            val wy = idx / winW
            sumX += (xStart + wx)
            sumY += (yStart + wy)
            count++
            for (d in 0 until 4) {
                val nx = wx + dx[d]
                val ny = wy + dy[d]
                if (nx in 0 until winW && ny in 0 until winH) {
                    val nIdx = ny * winW + nx
                    if (!visited[nIdx] && lums[nIdx] <= thresh) {
                        visited[nIdx] = true
                        queue[tail++] = nIdx
                    }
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

    private fun samplePixelLuminanceBilinear(pixels: IntArray, w: Int, h: Int, x: Float, y: Float): Float {
        val cx = x.coerceIn(0f, (w - 1).toFloat())
        val cy = y.coerceIn(0f, (h - 1).toFloat())
        val x0 = cx.toInt().coerceIn(0, max(0, w - 2))
        val y0 = cy.toInt().coerceIn(0, max(0, h - 2))
        val x1 = min(w - 1, x0 + 1)
        val y1 = min(h - 1, y0 + 1)
        val fx = (cx - x0).coerceIn(0f, 1f)
        val fy = (cy - y0).coerceIn(0f, 1f)

        val c00 = pixels[y0 * w + x0]
        val c10 = pixels[y0 * w + x1]
        val c01 = pixels[y1 * w + x0]
        val c11 = pixels[y1 * w + x1]

        val l00 = (77 * ((c00 ushr 16) and 0xFF) + 150 * ((c00 ushr 8) and 0xFF) + 29 * (c00 and 0xFF)) ushr 8
        val l10 = (77 * ((c10 ushr 16) and 0xFF) + 150 * ((c10 ushr 8) and 0xFF) + 29 * (c10 and 0xFF)) ushr 8
        val l01 = (77 * ((c01 ushr 16) and 0xFF) + 150 * ((c01 ushr 8) and 0xFF) + 29 * (c01 and 0xFF)) ushr 8
        val l11 = (77 * ((c11 ushr 16) and 0xFF) + 150 * ((c11 ushr 8) and 0xFF) + 29 * (c11 and 0xFF)) ushr 8

        val top = l00 + (l10 - l00) * fx
        val bot = l01 + (l11 - l01) * fx
        return top + (bot - top) * fy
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
     * Multi-feature bubble fill scorer: combines normalized mean darkness inside the inner core [0..0.72r]
     * and outer annulus moat [0.45r..0.72r] relative to an 8-point local paper-white estimate, cleanly
     * clear of both bold black centered letters (A-E / 0-9) and the thick black outer circle stroke.
     */
    private fun sampleBubbleFill(
        pixels: IntArray,
        w: Int,
        h: Int,
        canonToSrc: DoubleArray?,
        slot: BubbleSlot,
        canonW: Int,
        canonH: Int,
        dxPx: Float = 0f,
        dyPx: Float = 0f
    ): Float {
        val cx = slot.cx * canonW + dxPx
        val cy = slot.cy * canonH + dyPx
        val rPx = slot.radius * canonW

        // 8-point local paper white reference outside the circular border
        val pt = FloatArray(2)
        val outerD = rPx * 1.28f
        val outerCard = rPx * 1.36f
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
                refs[i] = samplePixelLuminanceBilinear(pixels, w, h, pt[0], pt[1])
            } else {
                refs[i] = samplePixelLuminanceBilinear(pixels, w, h, rx, ry)
            }
        }
        refs.sort()
        // 6th sample (~75th percentile) resists neighbor marks while accurately reflecting local lighting
        val paperWhite = refs[5].coerceAtLeast(80f)
        val darkCutoff = min(paperWhite * 0.74f, paperWhite - 22f)

        val rOuter = max(2.2f, rPx * 0.67f)
        val rOuterSq = rOuter * rOuter
        val rInnerVoidSq = (rPx * 0.44f) * (rPx * 0.44f)
        val step = max(0.45f, rOuter / 6.5f)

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
                        samplePixelLuminanceBilinear(pixels, w, h, pt[0], pt[1])
                    } else {
                        samplePixelLuminanceBilinear(pixels, w, h, cx + dx, cy + dy)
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
        // Pure outer annulus moat (0.48..0.72r) stays clear of bold black letters (A-E / 0-9) and outer circle ring
        return (ringScore * 0.96f + fullScore * 0.04f).coerceIn(0f, 1f)
    }

    private fun readLum(pixels: IntArray, w: Int, h: Int, canonToSrc: DoubleArray?, cx: Float, cy: Float, pt: FloatArray): Float {
        return if (canonToSrc != null) {
            PerspectiveMath.project(canonToSrc, cx, cy, pt)
            samplePixelLuminanceBilinear(pixels, w, h, pt[0], pt[1])
        } else {
            samplePixelLuminanceBilinear(pixels, w, h, cx, cy)
        }
    }

    private fun scoreLayoutRingFit(
        pixels: IntArray,
        w: Int,
        h: Int,
        canonToSrc: DoubleArray?,
        layout: OmrTemplateLayout,
        canonW: Int,
        canonH: Int
    ): Float {
        val sampleSlots = ArrayList<BubbleSlot>(18)
        for (c in 0 until layout.columnCount) {
            val base = c * layout.rowsPerColumn
            val end = min(layout.questionRows.size, (c + 1) * layout.rowsPerColumn)
            if (base >= end) continue
            val picks = listOf(base, (base + end) / 2, end - 1).distinct()
            for (rIdx in picks) {
                val bs = layout.questionRows[rIdx].bubbles
                sampleSlots.add(bs.first())
                sampleSlots.add(bs.last())
            }
        }
        if (sampleSlots.isEmpty()) return 0f
        val pt = FloatArray(2)
        val cos8 = floatArrayOf(1f, 0.7071f, 0f, -0.7071f, -1f, -0.7071f, 0f, 0.7071f)
        val sin8 = floatArrayOf(0f, 0.7071f, 1f, 0.7071f, 0f, -0.7071f, -1f, 0.7071f)
        val scores = FloatArray(sampleSlots.size)
        for (i in sampleSlots.indices) {
            val s = sampleSlots[i]
            val cx = s.cx * canonW
            val cy = s.cy * canonH
            val rPx = s.radius * canonW
            var ringSum = 0f
            var inSum = 0f
            var outSum = 0f
            for (k in 0 until 8) {
                ringSum += readLum(pixels, w, h, canonToSrc, cx + cos8[k] * (rPx * 0.95f), cy + sin8[k] * (rPx * 0.95f), pt)
                inSum += readLum(pixels, w, h, canonToSrc, cx + cos8[k] * (rPx * 0.56f), cy + sin8[k] * (rPx * 0.56f), pt)
                outSum += readLum(pixels, w, h, canonToSrc, cx + cos8[k] * (rPx * 1.24f), cy + sin8[k] * (rPx * 1.24f), pt)
            }
            scores[i] = min(inSum * 0.125f, outSum * 0.125f) - (ringSum * 0.125f)
        }
        scores.sort()
        val takeFrom = (scores.size * 0.55f).toInt().coerceIn(0, scores.lastIndex)
        var sum = 0f
        for (i in takeFrom until scores.size) sum += scores[i]
        return sum / (scores.size - takeFrom)
    }

    /**
     * Sub-pixel printed-ring calibrator: samples 12 angles per hollow ring across [-maxShift..+maxShift]
     * using bilinear luminance to snap warped/curved columns dead-center within <= 0.5px.
     */
    private fun calibrateSlotGroupOffset(
        pixels: IntArray,
        w: Int,
        h: Int,
        canonToSrc: DoubleArray?,
        slots: List<BubbleSlot>,
        canonW: Int,
        canonH: Int,
        maxShiftX: Int = 8,
        maxShiftY: Int = 6
    ): Pair<Float, Float> {
        if (slots.isEmpty()) return 0f to 0f
        val pt = FloatArray(2)
        val cos12 = floatArrayOf(1f, 0.866025f, 0.5f, 0f, -0.5f, -0.866025f, -1f, -0.866025f, -0.5f, 0f, 0.5f, 0.866025f)
        val sin12 = floatArrayOf(0f, 0.5f, 0.866025f, 1f, 0.866025f, 0.5f, 0f, -0.5f, -0.866025f, -1f, -0.866025f, -0.5f)
        val slotScores = FloatArray(slots.size)

        fun evalShift(dx: Float, dy: Float): Float {
            var count = 0
            for (s in slots) {
                val cx = s.cx * canonW + dx
                val cy = s.cy * canonH + dy
                val rPx = s.radius * canonW
                val rRing = rPx * 1.00f
                val rIn = rPx * 0.62f
                val rOut = rPx * 1.24f
                var ringSum = 0f
                var inSum = 0f
                var outSum = 0f
                for (k in 0 until 12) {
                    val ca = cos12[k]
                    val sa = sin12[k]
                    ringSum += readLum(pixels, w, h, canonToSrc, cx + ca * rRing, cy + sa * rRing, pt)
                    inSum += readLum(pixels, w, h, canonToSrc, cx + ca * rIn, cy + sa * rIn, pt)
                    outSum += readLum(pixels, w, h, canonToSrc, cx + ca * rOut, cy + sa * rOut, pt)
                }
                val inv12 = 1f / 12f
                val ringAvg = ringSum * inv12
                val inAvg = inSum * inv12
                val outAvg = outSum * inv12
                slotScores[count++] = min(inAvg, outAvg) - ringAvg
            }
            if (count == 0) return -999f
            slotScores.sort()
            // Trimmed upper half [50%..92%] ignores filled student bubbles while rejecting stray border artifacts
            val takeFrom = (count * 0.50f).toInt().coerceIn(0, count - 1)
            val takeTo = (count * 0.92f).toInt().coerceIn(takeFrom + 1, count)
            var sum = 0f
            val n = takeTo - takeFrom
            for (i in takeFrom until takeTo) sum += slotScores[i]
            return (sum / n) - 0.32f * (dx * dx + dy * dy)
        }

        val zeroScore = evalShift(0f, 0f)
        var bestDx = 0
        var bestDy = 0
        var bestScore = zeroScore

        var dx = -maxShiftX
        while (dx <= maxShiftX) {
            var dy = -maxShiftY
            while (dy <= maxShiftY) {
                val sc = evalShift(dx.toFloat(), dy.toFloat())
                if (sc > bestScore) {
                    bestScore = sc
                    bestDx = dx
                    bestDy = dy
                }
                dy += 2
            }
            dx += 2
        }

        val centerDx = bestDx
        val centerDy = bestDy
        for (rx in (centerDx - 1)..(centerDx + 1)) {
            for (ry in (centerDy - 1)..(centerDy + 1)) {
                if (rx in -maxShiftX..maxShiftX && ry in -maxShiftY..maxShiftY) {
                    val sc = evalShift(rx.toFloat(), ry.toFloat())
                    if (sc > bestScore) {
                        bestScore = sc
                        bestDx = rx
                        bestDy = ry
                    }
                }
            }
        }

        // Gentle hysteresis keeps perfectly centered grids locked at (0,0) while snapping >=1.5px drift
        return if ((bestDx != 0 || bestDy != 0) && bestScore > max(18f, zeroScore + 4.5f)) {
            bestDx.toFloat() to bestDy.toFloat()
        } else {
            0f to 0f
        }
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

        val rollSampleSlots = layout.rollColumns.flatMap { listOf(it[0], it[5], it[9]) }
        val (rDx, rDy) = calibrateSlotGroupOffset(pixels, w, h, canonToSrc, rollSampleSlots, canonW, canonH, maxShiftX = 6, maxShiftY = 6)

        for (colSlots in layout.rollColumns) {
            val fills = colSlots.map { sampleBubbleFill(pixels, w, h, canonToSrc, it, canonW, canonH, rDx, rDy) }
            val minFill = fills.minOrNull() ?: 0f
            val indexed = fills.mapIndexed { idx, v -> idx to v }.sortedByDescending { it.second }
            val best = indexed[0]
            val second = indexed.getOrNull(1)?.second ?: 0f
            val deltaFromBase = best.second - minFill
            val margin = best.second - second

            if (best.second >= 0.22f && deltaFromBase >= 0.14f && margin >= 0.065f) {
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
        val (sDx, sDy) = calibrateSlotGroupOffset(pixels, w, h, canonToSrc, layout.setBubbles, canonW, canonH, maxShiftX = 6, maxShiftY = 6)
        val fills = layout.setBubbles.map { sampleBubbleFill(pixels, w, h, canonToSrc, it, canonW, canonH, sDx, sDy) }
        val minFill = fills.minOrNull() ?: 0f
        val indexed = fills.mapIndexed { idx, v -> idx to v }.sortedByDescending { it.second }
        val best = indexed[0]
        val second = indexed.getOrNull(1)?.second ?: 0f
        return if (best.second >= 0.21f && (best.second - minFill) >= 0.13f) {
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
        // Multi-anchor printed-ring calibration every ~5 rows, pinned near column ends to track paper curl/bow within <=0.5px
        val rowOffsets = Array(layout.questionRows.size) { 0f to 0f }
        for (colIdx in 0 until layout.columnCount) {
            val startIdx = colIdx * layout.rowsPerColumn
            val endIdx = min(layout.questionRows.size, (colIdx + 1) * layout.rowsPerColumn)
            if (startIdx >= endIdx) continue
            val colLen = endIdx - startIdx
            if (colLen <= 5) {
                val slots = (startIdx until endIdx).flatMap { layout.questionRows[it].bubbles }
                val shift = calibrateSlotGroupOffset(pixels, w, h, canonToSrc, slots, canonW, canonH)
                for (r in startIdx until endIdx) rowOffsets[r] = shift
            } else {
                val anchorCenters = ArrayList<Float>()
                val anchorShifts = ArrayList<Pair<Float, Float>>()
                // Boundary-pinned 3-row windows at top & bottom plus ~5-row interior segments
                val segStarts = ArrayList<Pair<Int, Int>>()
                segStarts.add(startIdx to min(endIdx, startIdx + 3))
                var cur = startIdx + 3
                while (cur < endIdx - 3) {
                    val segEnd = min(endIdx - 3, cur + 5)
                    if (segEnd > cur) segStarts.add(cur to segEnd)
                    cur = segEnd
                }
                val tailStart = max(startIdx + 3, endIdx - 3)
                if (tailStart < endIdx) {
                    segStarts.add(tailStart to endIdx)
                }

                for ((s0, s1) in segStarts) {
                    val step = max(1, (s1 - s0) / 3)
                    val slots = ArrayList<BubbleSlot>(15)
                    var r = s0
                    while (r < s1) {
                        slots.addAll(layout.questionRows[r].bubbles)
                        r += step
                    }
                    anchorCenters.add((s0 + s1 - 1) * 0.5f)
                    anchorShifts.add(calibrateSlotGroupOffset(pixels, w, h, canonToSrc, slots, canonW, canonH))
                }

                for (rowIdx in startIdx until endIdx) {
                    val rf = rowIdx.toFloat()
                    var aIdx = 0
                    while (aIdx + 1 < anchorCenters.size && rf > anchorCenters[aIdx + 1]) {
                        aIdx++
                    }
                    if (aIdx + 1 < anchorCenters.size) {
                        val c0 = anchorCenters[aIdx]
                        val c1 = anchorCenters[aIdx + 1]
                        val span = (c1 - c0).coerceAtLeast(1f)
                        val t = ((rf - c0) / span).coerceIn(0f, 1f)
                        val (dx0, dy0) = anchorShifts[aIdx]
                        val (dx1, dy1) = anchorShifts[aIdx + 1]
                        rowOffsets[rowIdx] = (dx0 + (dx1 - dx0) * t) to (dy0 + (dy1 - dy0) * t)
                    } else {
                        rowOffsets[rowIdx] = anchorShifts.last()
                    }
                }
            }
        }

        val allRowFills = layout.questionRows.mapIndexed { rowIdx, row ->
            val (dx, dy) = rowOffsets[rowIdx]
            row.bubbles.map { sampleBubbleFill(pixels, w, h, canonToSrc, it, canonW, canonH, dx, dy) }
        }
        // Sheet-wide empty-bubble baseline (30th percentile of row minimums) resists rows where all bubbles are filled
        val rowMins = allRowFills.mapNotNull { it.minOrNull() }.sorted()
        val sheetBlankRef = if (rowMins.isNotEmpty()) {
            rowMins[(rowMins.size * 0.30f).toInt().coerceIn(0, rowMins.lastIndex)].coerceAtMost(0.24f)
        } else 0.06f

        return layout.questionRows.mapIndexed { rowIdx, row ->
            val fills = allRowFills[rowIdx]
            val rowMin = fills.minOrNull() ?: 0f
            val effectiveBlank = min(rowMin, sheetBlankRef + 0.03f)
            val sorted = fills.mapIndexed { idx, v -> idx to v }.sortedByDescending { it.second }
            val bestVal = sorted[0].second
            val secondVal = sorted.getOrNull(1)?.second ?: 0f

            // Primary filled bubbles clearly darker than both empty baseline and noise floor
            val primaryMarked = fills.mapIndexedNotNull { idx, v ->
                if (v >= 0.22f && (v - effectiveBlank) >= 0.135f) idx else null
            }

            // Secondary multi-mark pass: ONLY activated when a primary filled bubble already exists in this row,
            // preventing blank/shadowed rows from falsely triggering MULTI.
            val secondaryMarked = if (primaryMarked.isNotEmpty()) {
                fills.mapIndexedNotNull { idx, v ->
                    if (v >= 0.195f && (v - effectiveBlank) >= 0.105f) idx else null
                }
            } else {
                emptyList()
            }

            var marked = when {
                primaryMarked.isNotEmpty() && secondaryMarked.size > primaryMarked.size -> secondaryMarked
                primaryMarked.isNotEmpty() -> primaryMarked
                else -> emptyList()
            }

            // Anti-tie guard: if top two bubbles are strongly filled (>0.22) and nearly tied, treat as MULTI
            if (marked.size == 1 && (bestVal - secondVal) < 0.07f && secondVal >= (effectiveBlank + 0.085f) && sorted.size > 1) {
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
