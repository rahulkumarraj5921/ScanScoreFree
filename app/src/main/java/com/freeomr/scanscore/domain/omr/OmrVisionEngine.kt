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

    const val WARPED_WIDTH = 1440
    const val WARPED_HEIGHT = 2038 // 1440 * 842 / 595
    const val HALF_WARPED_WIDTH = 1920
    const val HALF_WARPED_HEIGHT = 1358 // 1920 * 421 / 595

    private data class BubbleMetrics(
        val moatScore: Float,
        val coreScore: Float,
        val moatCoverage: Float,
        val coreCoverage: Float,
        val moatQuadrantsHit: Int,
        val hasOppositeSpan: Boolean,
        val blueInkRatio: Float,
        val combinedScore: Float
    )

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
     * Ultra-fast verified corner detector for CameraX live preview locking:
     * rejects diamond false locks and non-OMR textures by checking bright-paper quiet zones
     * and the asymmetric BR orientation marker.
     */
    fun detectCornersOnly(
        pixels: IntArray,
        width: Int,
        height: Int,
        expectedHalfSheet: Boolean? = null
    ): List<NormalizedPoint> {
        if (width < 120 || height < 120 || pixels.size.toLong() < width.toLong() * height) return emptyList()
        val candidateQuads = findCornerQuadCandidates(
            pixels,
            width,
            height,
            targetShort = if (expectedHalfSheet == false) 560f else 320f,
            expectedHalfSheet = expectedHalfSheet
        )
        if (candidateQuads.isEmpty()) return emptyList()

        val layoutsToCheck = when (expectedHalfSheet) {
            true -> listOf(OmrTemplateGeometry.computeLayout(OmrTemplateSpec(questionCount = 50)))
            false -> listOf(OmrTemplateGeometry.computeLayout(OmrTemplateSpec(questionCount = 100)))
            null -> listOf(
                OmrTemplateGeometry.computeLayout(OmrTemplateSpec(questionCount = 100)),
                OmrTemplateGeometry.computeLayout(OmrTemplateSpec(questionCount = 50))
            )
        }

        for (found in candidateQuads) {
            val refineRad = max(5, ((found.quad.firstOrNull()?.width ?: 10) / found.downScale * 0.65f).roundToInt())
            val rawPts = found.quad.map { blob ->
                refineCornerCenter(
                    pixels = pixels,
                    width = width,
                    height = height,
                    approxX = blob.cx / found.downScale,
                    approxY = blob.cy / found.downScale,
                    radius = refineRad
                )
            }
            // Reject ~45-degree diamond locks that cannot be a real horizontally/vertically framed sheet
            val edx = abs(rawPts[1].x - rawPts[0].x)
            val edy = abs(rawPts[1].y - rawPts[0].y)
            if (min(edx, edy) > max(edx, edy) * 0.62f) continue

            val topLen = hypot(rawPts[1].x - rawPts[0].x, rawPts[1].y - rawPts[0].y)
            val botLen = hypot(rawPts[2].x - rawPts[3].x, rawPts[2].y - rawPts[3].y)
            val leftLen = hypot(rawPts[3].x - rawPts[0].x, rawPts[3].y - rawPts[0].y)
            val rightLen = hypot(rawPts[2].x - rawPts[1].x, rawPts[2].y - rawPts[1].y)
            val avgW = (topLen + botLen) * 0.5f
            val avgH = (leftLen + rightLen) * 0.5f

            for (layout in layoutsToCheck) {
                val cw = if (layout.isHalfSheet) HALF_WARPED_WIDTH else WARPED_WIDTH
                val ch = if (layout.isHalfSheet) HALF_WARPED_HEIGHT else WARPED_HEIGHT
                var ordered = rawPts
                if ((layout.isHalfSheet && avgH > avgW * 1.12f) || (!layout.isHalfSheet && avgW > avgH * 1.12f)) {
                    ordered = listOf(ordered[1], ordered[2], ordered[3], ordered[0])
                }
                val canonCorners = listOf(
                    PerspectiveMath.Point2D(layout.cornerTL.x * cw, layout.cornerTL.y * ch),
                    PerspectiveMath.Point2D(layout.cornerTR.x * cw, layout.cornerTR.y * ch),
                    PerspectiveMath.Point2D(layout.cornerBR.x * cw, layout.cornerBR.y * ch),
                    PerspectiveMath.Point2D(layout.cornerBL.x * cw, layout.cornerBL.y * ch)
                )
                var hMat = PerspectiveMath.solveHomography(canonCorners, ordered) ?: continue
                var brLum = sampleCircleLuminanceFull(pixels, width, height, hMat, layout.orientationDotBR.x * cw, layout.orientationDotBR.y * ch, layout.orientationDotRadius * cw * 0.75f)
                var tlLum = sampleCircleLuminanceFull(pixels, width, height, hMat, layout.orientationDotCheckTL.x * cw, layout.orientationDotCheckTL.y * ch, layout.orientationDotRadius * cw * 0.75f)
                if (tlLum + 25f < brLum && tlLum < 155f) {
                    ordered = listOf(ordered[2], ordered[3], ordered[0], ordered[1])
                    hMat = PerspectiveMath.solveHomography(canonCorners, ordered) ?: continue
                    brLum = sampleCircleLuminanceFull(pixels, width, height, hMat, layout.orientationDotBR.x * cw, layout.orientationDotBR.y * ch, layout.orientationDotRadius * cw * 0.75f)
                    tlLum = sampleCircleLuminanceFull(pixels, width, height, hMat, layout.orientationDotCheckTL.x * cw, layout.orientationDotCheckTL.y * ch, layout.orientationDotRadius * cw * 0.75f)
                }
                var flags = verifyWarpedCorners(pixels, width, height, hMat, layout, cw, ch)
                if (flags.count { it } == 3) {
                    val missIdx = flags.indexOfFirst { !it }
                    val relocated = relocateSingleMissingCorner(pixels, width, height, ordered, missIdx, layout)
                    if (relocated != null) {
                        val relH = PerspectiveMath.solveHomography(canonCorners, relocated)
                        if (relH != null) {
                            val relFlags = verifyWarpedCorners(pixels, width, height, relH, layout, cw, ch)
                            if (relFlags.count { it } == 4) {
                                ordered = relocated
                                hMat = relH
                                flags = relFlags
                                brLum = sampleCircleLuminanceFull(pixels, width, height, hMat, layout.orientationDotBR.x * cw, layout.orientationDotBR.y * ch, layout.orientationDotRadius * cw * 0.75f)
                                tlLum = sampleCircleLuminanceFull(pixels, width, height, hMat, layout.orientationDotCheckTL.x * cw, layout.orientationDotCheckTL.y * ch, layout.orientationDotRadius * cw * 0.75f)
                            }
                        }
                    }
                }
                if (flags.count { it } == 4 &&
                    brLum <= min(198f, tlLum * 0.82f) &&
                    (tlLum - brLum) >= 22f
                ) {
                    return ordered.map { pt ->
                        NormalizedPoint(
                            x = (pt.x / width.toFloat()).coerceIn(0f, 1f),
                            y = (pt.y / height.toFloat()).coerceIn(0f, 1f)
                        )
                    }
                }
            }
        }
        return emptyList()
    }

    private fun findCornerQuadCandidates(
        pixels: IntArray,
        width: Int,
        height: Int,
        targetShort: Float,
        expectedHalfSheet: Boolean? = null
    ): List<QuadDetection> {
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
        val visited = BooleanArray(dw * dh)
        val queue = IntArray(dw * dh)
        val results = ArrayList<QuadDetection>(4)

        fun addIfNovel(quad: List<CandidateBlob>?) {
            if (quad == null) return
            val isDuplicate = results.any { existing ->
                existing.quad.zip(quad).all { (a, b) ->
                    hypot(a.cx - b.cx, a.cy - b.cy) < 4f
                }
            }
            if (!isDuplicate) results.add(QuadDetection(quad, downScale))
        }

        // Pass 1: Crisp solid squares (strictest shape & area match)
        val blobsPass1 = findCornerCandidates(binary, gray, dw, dh, minFill = 0.56f, minContrast = 35f, maxAspect = 1.48f, visited = visited, queue = queue)
        addIfNovel(selectBestCornerQuad(blobsPass1, dw, dh, expectedHalfSheet, areaFactor = 0.34f))

        // Pass 2: Cross-erosion severs thin 1-2px border lines accidentally bridging corner squares
        val eroded = erodeCross3(binary, dw, dh)
        val blobsPass2 = findCornerCandidates(
            eroded, gray, dw, dh,
            minFill = 0.52f, minContrast = 28f, maxAspect = 1.54f,
            minSideOverride = max(4, (min(dw, dh) * 0.009f).toInt()),
            visited = visited, queue = queue
        )
        addIfNovel(selectBestCornerQuad(blobsPass2, dw, dh, expectedHalfSheet, areaFactor = 0.18f))

        // Pass 3: Relaxed fill/contrast & perspective aspect tolerance
        val blobsPass3 = findCornerCandidates(binary, gray, dw, dh, minFill = 0.45f, minContrast = 24f, maxAspect = 1.65f, visited = visited, queue = queue)
        addIfNovel(selectBestCornerQuad(blobsPass3, dw, dh, expectedHalfSheet, areaFactor = 0.28f))

        // Pass 4: Soft adaptive threshold + erosion fallback for dim indoor lighting & oblique foreshortening
        if (results.isEmpty() || targetShort >= 500f) {
            val softBinary = adaptiveThreshold(gray, integral, dw, dh, thresholdMul = 0.85f, minDelta = 10f, maxLum = 205)
            val blobsPass4 = findCornerCandidates(softBinary, gray, dw, dh, minFill = 0.44f, minContrast = 18f, maxAspect = 1.68f, visited = visited, queue = queue)
            addIfNovel(selectBestCornerQuad(blobsPass4, dw, dh, expectedHalfSheet, areaFactor = 0.26f))
            if (results.isEmpty()) {
                val erodedSoft = erodeCross3(softBinary, dw, dh)
                val blobsPass5 = findCornerCandidates(
                    erodedSoft, gray, dw, dh,
                    minFill = 0.48f, minContrast = 22f, maxAspect = 1.68f,
                    minSideOverride = max(4, (min(dw, dh) * 0.009f).toInt()),
                    visited = visited, queue = queue
                )
                addIfNovel(selectBestCornerQuad(blobsPass5, dw, dh, expectedHalfSheet, areaFactor = 0.16f))
            }
            // Pass 5: Add 3-corner geometric rescue candidate when a corner was bridged/smudged out of blob list
            // or mistakenly matched to a feeder streak/bubble by Pass 1..4.
            if (targetShort >= 500f) {
                addIfNovel(selectBestThreeCornerRescueQuad(blobsPass1, dw, dh, expectedHalfSheet, areaFactor = 0.30f))
                if (results.isEmpty()) {
                    addIfNovel(selectBestThreeCornerRescueQuad(blobsPass3, dw, dh, expectedHalfSheet, areaFactor = 0.24f))
                    addIfNovel(selectBestThreeCornerRescueQuad(blobsPass4, dw, dh, expectedHalfSheet, areaFactor = 0.22f))
                    addIfNovel(selectBestThreeCornerRescueQuad(blobsPass2, dw, dh, expectedHalfSheet, areaFactor = 0.16f))
                }
            }
        }
        return results
    }

    private data class ResolvedHomography(
        val ordered: List<PerspectiveMath.Point2D>,
        val canonToSrc: DoubleArray,
        val rotated180: Boolean,
        val validCornerCount: Int,
        val avgContrast: Float,
        val ringFitScore: Float
    )

    private fun relocateSingleMissingCorner(
        pixels: IntArray,
        width: Int,
        height: Int,
        ordered: List<PerspectiveMath.Point2D>,
        missIdx: Int,
        layout: OmrTemplateLayout
    ): List<PerspectiveMath.Point2D>? {
        val adj1 = ordered[(missIdx + 1) % 4]
        val opp = ordered[(missIdx + 2) % 4]
        val adj2 = ordered[(missIdx + 3) % 4]
        val predX = adj1.x + adj2.x - opp.x
        val predY = adj1.y + adj2.y - opp.y

        val spanW = max(hypot(adj1.x - predX, adj1.y - predY), hypot(adj2.x - opp.x, adj2.y - opp.y))
        val spanH = max(hypot(adj2.x - predX, adj2.y - predY), hypot(adj1.x - opp.x, adj1.y - opp.y))
        val estSidePx = (layout.cornerSize * if (layout.isHalfSheet) max(spanW, spanH) else min(spanW, spanH)).coerceIn(10f, 120f)
        val searchRad = (max(spanW, spanH) * 0.048f).coerceIn(18f, estSidePx * 2.2f)
        val step = max(2.2f, estSidePx * 0.22f)
        val cRad = (estSidePx * 0.30f).coerceAtLeast(2.5f)
        val qOff = (estSidePx * 0.88f).coerceAtLeast(5f)

        var bestX = predX
        var bestY = predY
        var bestScore = -999f
        var sy = predY - searchRad
        while (sy <= predY + searchRad) {
            if (sy in cRad..(height - 1f - cRad)) {
                var sx = predX - searchRad
                while (sx <= predX + searchRad) {
                    if (sx in cRad..(width - 1f - cRad)) {
                        val centerL = (
                            samplePixelLuminanceBilinear(pixels, width, height, sx, sy) +
                                samplePixelLuminanceBilinear(pixels, width, height, sx - cRad, sy - cRad) +
                                samplePixelLuminanceBilinear(pixels, width, height, sx + cRad, sy - cRad) +
                                samplePixelLuminanceBilinear(pixels, width, height, sx - cRad, sy + cRad) +
                                samplePixelLuminanceBilinear(pixels, width, height, sx + cRad, sy + cRad)
                            ) * 0.2f
                        if (centerL < 155f) {
                            val qs = floatArrayOf(
                                samplePixelLuminanceBilinear(pixels, width, height, sx + qOff, sy),
                                samplePixelLuminanceBilinear(pixels, width, height, sx - qOff, sy),
                                samplePixelLuminanceBilinear(pixels, width, height, sx, sy + qOff),
                                samplePixelLuminanceBilinear(pixels, width, height, sx, sy - qOff)
                            )
                            qs.sort()
                            val contrast = qs[1] - centerL
                            if (contrast >= 22f && qs[1] >= centerL * 1.35f && qs[3] >= 72f) {
                                val distPen = hypot(sx - predX, sy - predY) * 0.12f
                                val sc = contrast - distPen
                                if (sc > bestScore) {
                                    bestScore = sc
                                    bestX = sx
                                    bestY = sy
                                }
                            }
                        }
                    }
                    sx += step
                }
            }
            sy += step
        }
        if (bestScore < 15f) return null
        val refined = refineCornerCenter(
            pixels, width, height,
            approxX = bestX, approxY = bestY,
            radius = max(6, (estSidePx * 0.72f).roundToInt())
        )
        // Reject jumps that distort corner spacing past realistic perspective skew
        if (hypot(refined.x - predX, refined.y - predY) > searchRad * 1.15f) return null
        return ordered.mapIndexed { idx, pt -> if (idx == missIdx) refined else pt }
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
        val candidates = findCornerQuadCandidates(
            pixels = pixels,
            width = width,
            height = height,
            targetShort = 800f,
            expectedHalfSheet = layout.isHalfSheet
        )
        if (candidates.isEmpty()) {
            return OmrReadResult(
                success = false,
                errorMessage = "Could not find all 4 black corner squares. Keep the entire ${
                    if (layout.isHalfSheet) "${spec.questionCount}Q cut half-sheet" else "A4 OMR sheet"
                } flat, bright, and uncropped inside the frame."
            )
        }

        val canonW = if (layout.isHalfSheet) HALF_WARPED_WIDTH else WARPED_WIDTH
        val canonH = if (layout.isHalfSheet) HALF_WARPED_HEIGHT else WARPED_HEIGHT
        val canonicalCorners = listOf(
            PerspectiveMath.Point2D(layout.cornerTL.x * canonW, layout.cornerTL.y * canonH),
            PerspectiveMath.Point2D(layout.cornerTR.x * canonW, layout.cornerTR.y * canonH),
            PerspectiveMath.Point2D(layout.cornerBR.x * canonW, layout.cornerBR.y * canonH),
            PerspectiveMath.Point2D(layout.cornerBL.x * canonW, layout.cornerBL.y * canonH)
        )

        var bestResolved: ResolvedHomography? = null
        var bestValidCount = 0
        var orientationFailed = false
        var ringFitFailed = false

        for (detected in candidates) {
            val quadDown = detected.quad
            val downScale = detected.downScale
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

            var ordered = cornersFull // [TL, TR, BR, BL]
            val topLen = hypot(ordered[1].x - ordered[0].x, ordered[1].y - ordered[0].y)
            val botLen = hypot(ordered[2].x - ordered[3].x, ordered[2].y - ordered[3].y)
            val leftLen = hypot(ordered[3].x - ordered[0].x, ordered[3].y - ordered[0].y)
            val rightLen = hypot(ordered[2].x - ordered[1].x, ordered[2].y - ordered[1].y)
            val avgW = (topLen + botLen) * 0.5f
            val avgH = (leftLen + rightLen) * 0.5f

            if ((layout.isHalfSheet && avgH > avgW * 1.12f) || (!layout.isHalfSheet && avgW > avgH * 1.12f)) {
                ordered = listOf(ordered[1], ordered[2], ordered[3], ordered[0])
            }

            var canonToSrcCandidate = PerspectiveMath.solveHomography(canonicalCorners, ordered) ?: continue
            val brLum = sampleCircleLuminanceFull(
                pixels, width, height, canonToSrcCandidate,
                layout.orientationDotBR.x * canonW,
                layout.orientationDotBR.y * canonH,
                layout.orientationDotRadius * canonW * 0.75f
            )
            val tlLum = sampleCircleLuminanceFull(
                pixels, width, height, canonToSrcCandidate,
                layout.orientationDotCheckTL.x * canonW,
                layout.orientationDotCheckTL.y * canonH,
                layout.orientationDotRadius * canonW * 0.75f
            )

            var rotated180 = false
            if (tlLum + 25f < brLum && tlLum < 155f) {
                rotated180 = true
                ordered = listOf(ordered[2], ordered[3], ordered[0], ordered[1])
                canonToSrcCandidate = PerspectiveMath.solveHomography(canonicalCorners, ordered) ?: continue
            }

            var flags = verifyWarpedCorners(pixels, width, height, canonToSrcCandidate, layout, canonW, canonH)
            var validCount = flags.count { it }
            if (validCount == 3) {
                val missIdx = flags.indexOfFirst { !it }
                val relocated = relocateSingleMissingCorner(pixels, width, height, ordered, missIdx, layout)
                if (relocated != null) {
                    val relH = PerspectiveMath.solveHomography(canonicalCorners, relocated)
                    if (relH != null) {
                        val relFlags = verifyWarpedCorners(pixels, width, height, relH, layout, canonW, canonH)
                        if (relFlags.count { it } == 4) {
                            ordered = relocated
                            canonToSrcCandidate = relH
                            flags = relFlags
                            validCount = 4
                        }
                    }
                }
            }
            if (validCount > bestValidCount) bestValidCount = validCount
            if (validCount < 4) continue

            val finalBrLum = sampleCircleLuminanceFull(
                pixels, width, height, canonToSrcCandidate,
                layout.orientationDotBR.x * canonW,
                layout.orientationDotBR.y * canonH,
                layout.orientationDotRadius * canonW * 0.75f
            )
            val finalTlLum = sampleCircleLuminanceFull(
                pixels, width, height, canonToSrcCandidate,
                layout.orientationDotCheckTL.x * canonW,
                layout.orientationDotCheckTL.y * canonH,
                layout.orientationDotRadius * canonW * 0.75f
            )
            if (finalBrLum > min(200f, finalTlLum * 0.80f) || (finalTlLum - finalBrLum) < 22f) {
                orientationFailed = true
                continue
            }

            var ringFit = scoreLayoutRingFit(pixels, width, height, canonToSrcCandidate, layout, canonW, canonH)
            if (ringFit < 12f) {
                // Bounded grid-shift probe lets genuinely shifted legacy sheets pass while rejecting fake mid-sheet bubble quads
                val probeSlots = ArrayList<BubbleSlot>(12)
                for (c in 0 until layout.columnCount) {
                    val base = c * layout.rowsPerColumn
                    val end = min(layout.questionRows.size, (c + 1) * layout.rowsPerColumn)
                    if (base >= end) continue
                    probeSlots.add(layout.questionRows[base].bubbles.first())
                    probeSlots.add(layout.questionRows[(base + end) / 2].bubbles.last())
                    probeSlots.add(layout.questionRows[end - 1].bubbles.first())
                }
                val (pdx, pdy) = calibrateSlotGroupOffset(
                    pixels, width, height, canonToSrcCandidate, probeSlots, canonW, canonH,
                    maxShiftX = 18, maxShiftY = 16, priorWeight = 0.05f, minImprovement = 2.0f
                )
                if (pdx != 0f || pdy != 0f) {
                    ringFit = max(ringFit, scoreLayoutRingFit(pixels, width, height, canonToSrcCandidate, layout, canonW, canonH, pdx, pdy))
                }
            }
            if (ringFit < 12f) {
                ringFitFailed = true
                continue
            }
            val resolved = ResolvedHomography(
                ordered = ordered,
                canonToSrc = canonToSrcCandidate,
                rotated180 = rotated180,
                validCornerCount = validCount,
                avgContrast = quadDown.map { it.contrast }.average().toFloat(),
                ringFitScore = ringFit
            )
            if (bestResolved == null || resolved.ringFitScore > bestResolved.ringFitScore) {
                bestResolved = resolved
            }
            // Fast-path: strict 4/4 corners + crisp hollow bubble ring match found on Pass 1
            if (ringFit >= 24f) break
        }

        if (bestResolved == null) {
            return OmrReadResult(
                success = false,
                errorMessage = when {
                    bestValidCount < 4 -> "Corner marks could not be aligned cleanly ($bestValidCount/4 verified). Ensure this photo matches a ${spec.questionCount}Q OMR sheet and all 4 black corner squares are clearly visible."
                    orientationFailed && layout.isHalfSheet -> "This image does not match a cut 50Q half-sheet layout. If you printed 2 sheets on 1 A4 page, cut along the dotted line first (or check the selected exam matches the printed sheet)."
                    ringFitFailed -> "Could not align the ${spec.questionCount}Q bubble grid cleanly. Ensure all 4 outer black corner squares are visible and uncovered."
                    else -> "Template mismatch or blurry sheet: orientation marker not found. Check that the selected exam (${spec.questionCount}Q) matches the printed OMR sheet."
                }
            )
        }

        var ordered = bestResolved.ordered
        var canonToSrc = bestResolved.canonToSrc
        val rotated180 = bestResolved.rotated180
        val avgContrast = bestResolved.avgContrast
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
                if (legacyFit > 48f && currentFit < 28f && legacyFit > currentFit + 32f) {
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
    ): BooleanArray {
        val corners = listOf(layout.cornerTL, layout.cornerTR, layout.cornerBR, layout.cornerBL)
        val pt = FloatArray(2)
        val halfSide = layout.cornerSize * canonW * 0.5f
        val cRad = (halfSide * 0.55f).coerceAtLeast(2.2f)
        val innerOff = (halfSide * 0.44f).coerceAtLeast(2.0f)
        val innerOffsets = arrayOf(
            floatArrayOf(-innerOff, -innerOff),
            floatArrayOf(innerOff, -innerOff),
            floatArrayOf(-innerOff, innerOff),
            floatArrayOf(innerOff, innerOff)
        )
        val sqCornerOff = (halfSide * 0.78f).coerceAtLeast(3.0f)
        val sqCornerOffsets = arrayOf(
            floatArrayOf(-sqCornerOff, -sqCornerOff),
            floatArrayOf(sqCornerOff, -sqCornerOff),
            floatArrayOf(-sqCornerOff, sqCornerOff),
            floatArrayOf(sqCornerOff, sqCornerOff)
        )
        val stepPx = layout.cornerSize * canonW * 0.78f
        val quietOffsets = arrayOf(
            floatArrayOf(stepPx, 0f),
            floatArrayOf(-stepPx, 0f),
            floatArrayOf(0f, stepPx),
            floatArrayOf(0f, -stepPx)
        )
        val quietSamples = FloatArray(4)
        return BooleanArray(4) { idx ->
            val corner = corners[idx]
            val cx = corner.x * canonW
            val cy = corner.y * canonH
            val coreLum = sampleCircleLuminanceFull(pixels, width, height, canonToSrc, cx, cy, cRad)
            val inwardQuadIdx = when (idx) {
                0 -> 3 // TL -> (+innerOff, +innerOff), rejects outer L-bracket elbow
                1 -> 2 // TR -> (-innerOff, +innerOff)
                2 -> 0 // BR -> (-innerOff, -innerOff)
                else -> 1 // BL -> (+innerOff, -innerOff)
            }
            var darkInnerCorners = 0
            var inwardInnerDark = false
            for (q in 0 until 4) {
                PerspectiveMath.project(canonToSrc, cx + innerOffsets[q][0], cy + innerOffsets[q][1], pt)
                val iqLum = samplePixelLuminanceBilinear(pixels, width, height, pt[0], pt[1])
                if (iqLum < 175f && iqLum <= coreLum + 42f) {
                    darkInnerCorners++
                    if (q == inwardQuadIdx) inwardInnerDark = true
                }
            }
            for (k in 0 until 4) {
                PerspectiveMath.project(canonToSrc, cx + quietOffsets[k][0], cy + quietOffsets[k][1], pt)
                quietSamples[k] = samplePixelLuminanceBilinear(pixels, width, height, pt[0], pt[1])
            }
            val inwardX = if (idx == 0 || idx == 3) quietSamples[0] else quietSamples[1]
            val inwardY = if (idx == 0 || idx == 1) quietSamples[2] else quietSamples[3]
            val paperRef = max(inwardX, inwardY)
            // True solid corner squares stay dark out near (±0.78s, ±0.78s), rejecting round filled bubbles & circular logos
            var darkSquareCorners = 0
            for (q in 0 until 4) {
                PerspectiveMath.project(canonToSrc, cx + sqCornerOffsets[q][0], cy + sqCornerOffsets[q][1], pt)
                val sqLum = samplePixelLuminanceBilinear(pixels, width, height, pt[0], pt[1])
                if (paperRef - sqLum >= 16f && sqLum < 185f) {
                    darkSquareCorners++
                }
            }
            val minSqCorners = if (width >= 700) 3 else 2
            val inwardWhiteOk = (inwardX - coreLum) >= 26f && inwardX >= coreLum * 1.40f && inwardX >= 80f &&
                (inwardY - coreLum) >= 26f && inwardY >= coreLum * 1.40f && inwardY >= 80f
            quietSamples.sort()
            val ringQuietOk = (quietSamples[1] - coreLum) >= 22f && quietSamples[1] >= coreLum * 1.35f && quietSamples[3] >= 72f
            // Solid 4-corner fiducial square (rejecting L-brackets/bubbles/logos) with clean white quiet zones or inward paper margins
            coreLum < 162f && inwardInnerDark && darkInnerCorners >= 3 && darkSquareCorners >= minSqCorners &&
                (ringQuietOk || (inwardWhiteOk && darkInnerCorners == 4))
        }
    }

    private fun findCornerCandidates(
        binary: ByteArray,
        gray: IntArray,
        w: Int,
        h: Int,
        minFill: Float,
        minContrast: Float,
        maxAspect: Float = 1.62f,
        minSideOverride: Int? = null,
        visited: BooleanArray = BooleanArray(w * h),
        queue: IntArray = IntArray(w * h)
    ): List<CandidateBlob> {
        visited.fill(false)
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
                if (contrast < minContrast || outerMean < if (minContrast < 30f) 68f else 82f) continue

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

    /**
     * Synthesizes a predicted 4th corner from 3 clean orthogonal corner squares so
     * relocateSingleMissingCorner + verifyWarpedCorners can recover 4/4 alignment when 1 corner
     * square was bridged to a border, darkened by roller smudge, or scuffed.
     */
    private fun selectBestThreeCornerRescueQuad(
        blobs: List<CandidateBlob>,
        w: Int,
        h: Int,
        expectedHalfSheet: Boolean? = null,
        areaFactor: Float = 0.24f
    ): List<CandidateBlob>? {
        val pool = blobs.sortedByDescending { it.area * it.score }.take(18)
        if (pool.size < 3) return null
        val imgArea = (w * h).toFloat()
        val minSpan = min(w, h) * 0.16f

        var bestRescued: List<CandidateBlob>? = null
        var bestScore = -1f

        for (iPivot in pool.indices) {
            val pivot = pool[iPivot]
            for (i1 in pool.indices) {
                if (i1 == iPivot) continue
                val a1 = pool[i1]
                for (i2 in (i1 + 1) until pool.size) {
                    if (i2 == iPivot) continue
                    val a2 = pool[i2]

                    val ux = a1.cx - pivot.cx
                    val uy = a1.cy - pivot.cy
                    val vx = a2.cx - pivot.cx
                    val vy = a2.cy - pivot.cy
                    val d1 = hypot(ux, uy)
                    val d2 = hypot(vx, vy)
                    if (d1 < minSpan || d2 < minSpan) continue

                    val cosTheta = abs(ux * vx + uy * vy) / (d1 * d2)
                    if (cosTheta > 0.28f) continue

                    val quadAspect = max(d1, d2) / min(d1, d2)
                    if (quadAspect < 1.12f || quadAspect > 1.98f) continue

                    val areaFrac = (d1 * d2) / imgArea
                    if (areaFrac < 0.08f) continue

                    val sizes = listOf(pivot.area, a1.area, a2.area)
                    val maxA = sizes.max().toFloat()
                    val minA = sizes.min().toFloat().coerceAtLeast(1f)
                    if (maxA / minA > 2.5f) continue

                    val expSide = if (expectedHalfSheet == true) {
                        max(d1, d2) * 0.024f
                    } else {
                        min(d1, d2) * 0.026f
                    }
                    val expArea = (expSide * expSide).coerceAtLeast(16f)
                    val avgArea = sizes.average().toFloat()
                    if (avgArea < expArea * areaFactor) continue

                    val predX = a1.cx + a2.cx - pivot.cx
                    val predY = a1.cy + a2.cy - pivot.cy
                    if (predX < -w * 0.04f || predX > w * 1.04f || predY < -h * 0.04f || predY > h * 1.04f) continue

                    val avgSide = kotlin.math.sqrt(avgArea).roundToInt().coerceAtLeast(4)
                    val predBlob = CandidateBlob(
                        cx = predX,
                        cy = predY,
                        width = avgSide,
                        height = avgSide,
                        area = avgArea.roundToInt(),
                        fillRatio = 0.55f,
                        contrast = minOf(pivot.contrast, a1.contrast, a2.contrast),
                        score = (pivot.score + a1.score + a2.score) / 3f
                    )
                    val cross = ux * vy - uy * vx
                    val cwCycle = if (cross >= 0f) {
                        listOf(pivot, a1, predBlob, a2)
                    } else {
                        listOf(pivot, a2, predBlob, a1)
                    }
                    val tlIdx = cwCycle.indices.minByOrNull { idx -> cwCycle[idx].cx + cwCycle[idx].cy } ?: 0
                    val ordered = List(4) { k -> cwCycle[(tlIdx + k) % 4] }

                    val avgBlobScore = (pivot.score + a1.score + a2.score) / 3f
                    val orthoScore = 1f - (cosTheta / 0.28f)
                    val total = avgBlobScore * 0.45f + areaFrac.coerceAtMost(0.9f) * 0.30f + orthoScore * 0.25f
                    if (total > bestScore) {
                        bestScore = total
                        bestRescued = ordered
                    }
                }
            }
        }
        return bestRescued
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
        val centerLx = cx0 - xStart
        val centerLy = cy0 - yStart
        val seedIdx = seedLy * winW + seedLx
        val maxFloodDist = max(5, (safeRad * 0.85f).roundToInt())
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
                if (nx in 0 until winW && ny in 0 until winH &&
                    abs(nx - centerLx) <= maxFloodDist && abs(ny - centerLy) <= maxFloodDist
                ) {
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

    private fun samplePixelLumAndBMinusR(pixels: IntArray, w: Int, h: Int, x: Float, y: Float, out: FloatArray) {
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

        val r00 = (c00 ushr 16) and 0xFF; val g00 = (c00 ushr 8) and 0xFF; val b00 = c00 and 0xFF
        val r10 = (c10 ushr 16) and 0xFF; val g10 = (c10 ushr 8) and 0xFF; val b10 = c10 and 0xFF
        val r01 = (c01 ushr 16) and 0xFF; val g01 = (c01 ushr 8) and 0xFF; val b01 = c01 and 0xFF
        val r11 = (c11 ushr 16) and 0xFF; val g11 = (c11 ushr 8) and 0xFF; val b11 = c11 and 0xFF

        val w00 = (1f - fx) * (1f - fy)
        val w10 = fx * (1f - fy)
        val w01 = (1f - fx) * fy
        val w11 = fx * fy

        val r = r00 * w00 + r10 * w10 + r01 * w01 + r11 * w11
        val g = g00 * w00 + g10 * w10 + g01 * w01 + g11 * w11
        val b = b00 * w00 + b10 * w10 + b01 * w01 + b11 * w11
        out[0] = (0.299f * r + 0.587f * g + 0.114f * b)
        out[1] = b - r
    }

    /**
     * Multi-feature bubble fill scorer: samples pure outer moat [0.44r..0.74r] (clear of bold letters
     * A-E/0-9 and outer ring stroke) + interior core [0..0.74r] + lighting-normalized blue ink chroma +
     * 4-quadrant fill symmetry relative to an 8-point local paper-white reference inside row whitespace.
     */
    private fun sampleBubbleMetrics(
        pixels: IntArray,
        w: Int,
        h: Int,
        canonToSrc: DoubleArray?,
        slot: BubbleSlot,
        canonW: Int,
        canonH: Int,
        dxPx: Float = 0f,
        dyPx: Float = 0f
    ): BubbleMetrics {
        val cx = slot.cx * canonW + dxPx
        val cy = slot.cy * canonH + dyPx
        val rPx = slot.radius * canonW

        // 8-point local paper white + ambient color-cast reference safely clear of 5-row dividers & neighbor bubbles
        val pt = FloatArray(2)
        val pxVals = FloatArray(2)
        val outerD = rPx * 1.22f
        val outerCard = rPx * 1.25f
        val refs = FloatArray(8)
        val refBlueDiffs = FloatArray(8)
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
                samplePixelLumAndBMinusR(pixels, w, h, pt[0], pt[1], pxVals)
            } else {
                samplePixelLumAndBMinusR(pixels, w, h, rx, ry, pxVals)
            }
            refs[i] = pxVals[0]
            refBlueDiffs[i] = pxVals[1]
        }
        refs.sort()
        refBlueDiffs.sort()
        // 80th percentile (~7th point) resists neighbor ink AND divider lines while matching local illumination
        val paperWhite = refs[6].coerceAtLeast(80f)
        val paperBminusR = (refBlueDiffs[3] + refBlueDiffs[4]) * 0.5f
        val darkCutoff = min(paperWhite * 0.76f, paperWhite - 22f)

        val rOuter = max(2.6f, rPx * 0.67f)
        val rOuterSq = rOuter * rOuter
        val rInnerVoidSq = (rPx * 0.44f) * (rPx * 0.44f)
        val step = max(0.45f, rOuter / 7.0f)

        var lumSum = 0f
        var darkCount = 0
        var blueCount = 0
        var totalCount = 0
        var ringLumSum = 0f
        var ringDarkCount = 0
        var ringTotalCount = 0
        val qDark = IntArray(4)
        val qTotal = IntArray(4)

        var dy = -rOuter
        while (dy <= rOuter) {
            var dx = -rOuter
            while (dx <= rOuter) {
                val d2 = dx * dx + dy * dy
                if (d2 <= rOuterSq) {
                    if (canonToSrc != null) {
                        PerspectiveMath.project(canonToSrc, cx + dx, cy + dy, pt)
                        samplePixelLumAndBMinusR(pixels, w, h, pt[0], pt[1], pxVals)
                    } else {
                        samplePixelLumAndBMinusR(pixels, w, h, cx + dx, cy + dy, pxVals)
                    }
                    val lum = pxVals[0]
                    val blueExcess = (pxVals[1] - paperBminusR).coerceAtLeast(0f)
                    val isBlueInk = blueExcess >= 22f && lum < (paperWhite - 8f)
                    val isDark = lum < darkCutoff || isBlueInk

                    lumSum += lum
                    if (isDark) darkCount++
                    if (isBlueInk) blueCount++
                    totalCount++

                    if (d2 >= rInnerVoidSq) {
                        ringLumSum += lum
                        if (isDark) ringDarkCount++
                        ringTotalCount++
                        val qIdx = (if (dx >= 0f) 1 else 0) + (if (dy >= 0f) 2 else 0)
                        qTotal[qIdx]++
                        if (isDark) qDark[qIdx]++
                    }
                }
                dx += step
            }
            dy += step
        }
        if (totalCount == 0) {
            return BubbleMetrics(0f, 0f, 0f, 0f, 0, false, 0f, 0f)
        }

        val fullMeanDarkness = ((paperWhite - (lumSum / totalCount)) / paperWhite).coerceIn(0f, 1f)
        val fullDarkCoverage = (darkCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
        val blueInkRatio = (blueCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
        val coreScore = (fullMeanDarkness * 0.45f + fullDarkCoverage * 0.55f + blueInkRatio * 0.20f).coerceIn(0f, 1f)
        if (ringTotalCount == 0) {
            return BubbleMetrics(coreScore, coreScore, fullDarkCoverage, fullDarkCoverage, 4, true, blueInkRatio, coreScore)
        }

        val ringMeanDarkness = ((paperWhite - (ringLumSum / ringTotalCount)) / paperWhite).coerceIn(0f, 1f)
        val ringDarkCoverage = (ringDarkCount.toFloat() / ringTotalCount.toFloat()).coerceIn(0f, 1f)
        var quadsHit = 0
        for (q in 0 until 4) {
            if (qTotal[q] > 0 && (qDark[q].toFloat() / qTotal[q].toFloat()) >= 0.24f) {
                quadsHit++
            }
        }
        val topCov = (qDark[0] + qDark[1]).toFloat() / max(1, qTotal[0] + qTotal[1])
        val botCov = (qDark[2] + qDark[3]).toFloat() / max(1, qTotal[2] + qTotal[3])
        val leftCov = (qDark[0] + qDark[2]).toFloat() / max(1, qTotal[0] + qTotal[2])
        val rightCov = (qDark[1] + qDark[3]).toFloat() / max(1, qTotal[1] + qTotal[3])
        val hasFullAxisSpan = min(topCov, botCov) >= 0.10f && min(leftCov, rightCov) >= 0.10f
        val hasHalfFillSpan = (min(topCov, botCov) >= 0.32f && max(leftCov, rightCov) >= 0.48f) ||
            (min(leftCov, rightCov) >= 0.32f && max(topCov, botCov) >= 0.48f)
        val hasOppositeSpan = hasFullAxisSpan || hasHalfFillSpan
        val moatScore = (ringMeanDarkness * 0.50f + ringDarkCoverage * 0.50f + blueInkRatio * 0.22f).coerceIn(0f, 1f)
        val combinedScore = (moatScore * 0.80f + coreScore * 0.20f).coerceIn(0f, 1f)
        return BubbleMetrics(
            moatScore = moatScore,
            coreScore = coreScore,
            moatCoverage = ringDarkCoverage,
            coreCoverage = fullDarkCoverage,
            moatQuadrantsHit = quadsHit,
            hasOppositeSpan = hasOppositeSpan,
            blueInkRatio = blueInkRatio,
            combinedScore = combinedScore
        )
    }

    private fun hasInkBody(m: BubbleMetrics): Boolean =
        (m.blueInkRatio >= 0.14f && m.coreCoverage >= 0.20f) ||
            (m.moatQuadrantsHit >= 3 && m.hasOppositeSpan && m.moatCoverage >= 0.24f && m.coreCoverage >= 0.30f) ||
            (m.moatQuadrantsHit >= 2 && m.hasOppositeSpan && m.moatCoverage >= 0.34f && m.coreCoverage >= 0.40f)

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
        canonH: Int,
        dxPx: Float = 0f,
        dyPx: Float = 0f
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
            val cx = s.cx * canonW + dxPx
            val cy = s.cy * canonH + dyPx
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
     * Sub-pixel printed-ring calibrator: samples 16 angles per hollow ring using 0.72r inner moat
     * (safely outside printed letters) vs 1.00r ring vs 1.23r whitespace, bounded proportionally
     * around an optional column-global prior so noisy 3-row segments never jump onto wrong features.
     */
    private fun calibrateSlotGroupOffset(
        pixels: IntArray,
        w: Int,
        h: Int,
        canonToSrc: DoubleArray?,
        slots: List<BubbleSlot>,
        canonW: Int,
        canonH: Int,
        maxShiftX: Int = 9,
        maxShiftY: Int = 7,
        priorDx: Int = 0,
        priorDy: Int = 0,
        priorWeight: Float = 0.24f,
        stepSize: Int = 2,
        searchRadiusX: Int? = null,
        searchRadiusY: Int? = null,
        maxSearchSpanY: Int? = null,
        minImprovement: Float = 3.2f
    ): Pair<Float, Float> {
        if (slots.isEmpty()) return priorDx.toFloat() to priorDy.toFloat()
        val avgRPx = (slots.map { it.radius }.average().toFloat() * canonW).coerceAtLeast(4f)
        val effMaxX = min(maxShiftX, (avgRPx * 1.15f).roundToInt().coerceAtLeast(6))
        val effMaxY = min(maxShiftY, (avgRPx * 1.15f).roundToInt().coerceAtLeast(6))
        val cxPrior = priorDx.coerceIn(-effMaxX, effMaxX)
        val cyPrior = priorDy.coerceIn(-effMaxY, effMaxY)
        // Normalize quadratic prior penalty by bubble radius so 1440px Full-HD scans keep exact scale invariance vs 900px
        val pxScale = (avgRPx / 10f).coerceAtLeast(0.6f)
        val invPxScaleSq = 1f / (pxScale * pxScale)

        val pt = FloatArray(2)
        val cos16 = floatArrayOf(
            1f, 0.92388f, 0.70711f, 0.38268f, 0f, -0.38268f, -0.70711f, -0.92388f,
            -1f, -0.92388f, -0.70711f, -0.38268f, 0f, 0.38268f, 0.70711f, 0.92388f
        )
        val sin16 = floatArrayOf(
            0f, 0.38268f, 0.70711f, 0.92388f, 1f, 0.92388f, 0.70711f, 0.38268f,
            0f, -0.38268f, -0.70711f, -0.92388f, -1f, -0.92388f, -0.70711f, -0.38268f
        )
        // Sample outer background only at horizontal/diagonal angles to completely avoid 5-row vertical divider lines
        val horizDiagAngles = intArrayOf(0, 1, 2, 6, 7, 8, 9, 10, 14, 15)
        val slotScores = FloatArray(slots.size)

        fun evalShift(dx: Float, dy: Float): Float {
            var count = 0
            for (s in slots) {
                val cx = s.cx * canonW + dx
                val cy = s.cy * canonH + dy
                val rPx = s.radius * canonW
                val rRing = rPx * 1.00f
                val rIn = rPx * 0.72f
                val rOut = rPx * 1.19f
                var ringSum = 0f
                var inSum = 0f
                var outSum = 0f
                for (k in 0 until 16) {
                    val ca = cos16[k]
                    val sa = sin16[k]
                    ringSum += readLum(pixels, w, h, canonToSrc, cx + ca * rRing, cy + sa * rRing, pt)
                    inSum += readLum(pixels, w, h, canonToSrc, cx + ca * rIn, cy + sa * rIn, pt)
                }
                for (k in horizDiagAngles) {
                    outSum += readLum(pixels, w, h, canonToSrc, cx + cos16[k] * rOut, cy + sin16[k] * rOut, pt)
                }
                val ringAvg = ringSum * (1f / 16f)
                val inAvg = inSum * (1f / 16f)
                val outAvg = outSum * (1f / horizDiagAngles.size)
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
            val ddx = dx - cxPrior
            val ddy = dy - cyPrior
            return (sum / n) - priorWeight * (ddx * ddx + ddy * ddy) * invPxScaleSq
        }

        val priorScore = evalShift(cxPrior.toFloat(), cyPrior.toFloat())
        var bestDx = cxPrior
        var bestDy = cyPrior
        var bestScore = priorScore

        val spanX = searchRadiusX?.coerceIn(1, effMaxX)
            ?: if (priorWeight < 0.24f) min(effMaxX, (avgRPx * 1.05f).roundToInt().coerceAtLeast(8)) else effMaxX
        val spanY = searchRadiusY?.coerceIn(1, effMaxY)
            ?: maxSearchSpanY?.coerceIn(1, effMaxY)
            ?: if (priorWeight < 0.24f) min(effMaxY, (avgRPx * 1.05f).roundToInt().coerceAtLeast(8)) else effMaxY
        val effStep = stepSize.coerceIn(1, 2)
        var dx = (cxPrior - spanX).coerceAtLeast(-effMaxX)
        val dxMax = (cxPrior + spanX).coerceAtMost(effMaxX)
        while (dx <= dxMax) {
            var dy = (cyPrior - spanY).coerceAtLeast(-effMaxY)
            val dyMax = (cyPrior + spanY).coerceAtMost(effMaxY)
            while (dy <= dyMax) {
                val sc = evalShift(dx.toFloat(), dy.toFloat())
                if (sc > bestScore) {
                    bestScore = sc
                    bestDx = dx
                    bestDy = dy
                }
                dy += effStep
            }
            dx += effStep
        }

        val centerDx = bestDx
        val centerDy = bestDy
        for (rx in (centerDx - 1)..(centerDx + 1)) {
            for (ry in (centerDy - 1)..(centerDy + 1)) {
                if (rx in -effMaxX..effMaxX && ry in -effMaxY..effMaxY) {
                    val sc = evalShift(rx.toFloat(), ry.toFloat())
                    if (sc > bestScore) {
                        bestScore = sc
                        bestDx = rx
                        bestDy = ry
                    }
                }
            }
        }

        val reqGain = max(minImprovement, priorScore * 0.14f)
        return if ((bestDx != cxPrior || bestDy != cyPrior) && bestScore > max(11f, priorScore + reqGain)) {
            bestDx.toFloat() to bestDy.toFloat()
        } else {
            cxPrior.toFloat() to cyPrior.toFloat()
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
        val rollAvgRPx = (rollSampleSlots.map { it.radius }.average().toFloat() * canonW).coerceAtLeast(4f)
        val (rDx, rDy) = calibrateSlotGroupOffset(
            pixels, w, h, canonToSrc, rollSampleSlots, canonW, canonH,
            maxShiftX = (rollAvgRPx * 1.30f).roundToInt().coerceIn(14, 24),
            maxShiftY = (rollAvgRPx * 1.15f).roundToInt().coerceIn(12, 22),
            priorWeight = 0.14f
        )

        for (colSlots in layout.rollColumns) {
            val metrics = colSlots.map { sampleBubbleMetrics(pixels, w, h, canonToSrc, it, canonW, canonH, rDx, rDy) }
            val fills = metrics.map { it.combinedScore }
            val minFill = fills.minOrNull() ?: 0f
            val indexed = fills.mapIndexed { idx, v -> idx to v }.sortedByDescending { it.second }
            val best = indexed[0]
            val second = indexed.getOrNull(1)?.second ?: 0f
            val deltaFromBase = best.second - minFill
            val margin = best.second - second

            if (best.second >= 0.22f && deltaFromBase >= 0.14f && margin >= 0.065f && hasInkBody(metrics[best.first])) {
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
        val setAvgRPx = (layout.setBubbles.map { it.radius }.average().toFloat() * canonW).coerceAtLeast(4f)
        val (sDx, sDy) = calibrateSlotGroupOffset(
            pixels, w, h, canonToSrc, layout.setBubbles, canonW, canonH,
            maxShiftX = (setAvgRPx * 0.90f).roundToInt().coerceIn(7, 14),
            maxShiftY = (setAvgRPx * 0.80f).roundToInt().coerceIn(6, 12),
            priorWeight = 0.22f
        )
        val metrics = layout.setBubbles.map { sampleBubbleMetrics(pixels, w, h, canonToSrc, it, canonW, canonH, sDx, sDy) }
        val fills = metrics.map { it.combinedScore }
        val minFill = fills.minOrNull() ?: 0f
        val indexed = fills.mapIndexed { idx, v -> idx to v }.sortedByDescending { it.second }
        val best = indexed[0]
        val second = indexed.getOrNull(1)?.second ?: 0f
        val margin = best.second - second
        return if (best.second >= 0.25f && (best.second - minFill) >= 0.15f && margin >= 0.085f && hasInkBody(metrics[best.first])) {
            ('A' + best.first).toString() to (margin / 0.3f).coerceIn(0.4f, 1f)
        } else {
            "A" to 0.3f
        }
    }

    /**
     * Computes normalized per-row (dx, dy) ring-alignment offsets on an already-warped OMR bitmap
     * so ScanResultScreen overlays match the exact calibrated bubble centers used during grading.
     */
    fun calibrateQuestionRowOffsets(
        pixels: IntArray,
        width: Int,
        height: Int,
        spec: OmrTemplateSpec
    ): List<NormalizedPoint> {
        if (width < 200 || height < 200 || pixels.size.toLong() < width.toLong() * height) return emptyList()
        val layout = OmrTemplateGeometry.computeLayout(spec)
        val rowOffsets = computeQuestionRowOffsets(pixels, width, height, null, layout, width, height)
        val invW = 1f / width.toFloat()
        val invH = 1f / height.toFloat()
        return rowOffsets.map { (dx, dy) -> NormalizedPoint(dx * invW, dy * invH) }
    }

    private fun computeQuestionRowOffsets(
        pixels: IntArray,
        w: Int,
        h: Int,
        canonToSrc: DoubleArray?,
        layout: OmrTemplateLayout,
        canonW: Int,
        canonH: Int
    ): Array<Pair<Float, Float>> {
        // Two-stage printed-ring calibration: column-wide anchor resists single-row artifacts while overlapping
        // 4-row windows smoothly track curved/bowed paper along tall columns.
        val rowOffsets = Array(layout.questionRows.size) { 0f to 0f }
        val isHundredQ = !layout.isHalfSheet && layout.spec.questionCount in 51..100
        val baseRowStepPx = if (layout.rowsPerColumn >= 2 && layout.questionRows.size >= 2) {
            abs(layout.questionRows[1].bubbles.first().cy - layout.questionRows[0].bubbles.first().cy) * canonH
        } else 28f
        val segMaxShiftY = (baseRowStepPx * (if (isHundredQ) 0.50f else 0.44f))
            .roundToInt()
            .coerceIn(8, if (isHundredQ) 24 else 28)
        for (colIdx in 0 until layout.columnCount) {
            val startIdx = colIdx * layout.rowsPerColumn
            val endIdx = min(layout.questionRows.size, (colIdx + 1) * layout.rowsPerColumn)
            if (startIdx >= endIdx) continue
            val colLen = endIdx - startIdx

            val colSampleStep = max(1, colLen / 8)
            val colSampleSlots = ArrayList<BubbleSlot>(36)
            var cr = startIdx
            while (cr < endIdx) {
                colSampleSlots.addAll(layout.questionRows[cr].bubbles)
                cr += colSampleStep
            }
            val colAvgRPx = (colSampleSlots.map { it.radius }.average().toFloat() * canonW).coerceAtLeast(4f)
            val colMaxShiftX = (colAvgRPx * 1.40f).roundToInt().coerceIn(16, 30)
            val colSpanY = if (isHundredQ) segMaxShiftY else null
            val (colDxF, colDyF) = calibrateSlotGroupOffset(
                pixels, w, h, canonToSrc, colSampleSlots, canonW, canonH,
                maxShiftX = colMaxShiftX, maxShiftY = segMaxShiftY, priorDx = 0, priorDy = 0, priorWeight = 0.14f,
                maxSearchSpanY = colSpanY
            )
            val colDx = colDxF.roundToInt()
            val colDy = colDyF.roundToInt()

            if (colLen <= 5) {
                for (r in startIdx until endIdx) rowOffsets[r] = colDxF to colDyF
            } else {
                // Boundary-pinned 3-row end anchors + overlapping 4-row interior segments track curved paper tightly
                val segStarts = ArrayList<Pair<Int, Int>>()
                segStarts.add(startIdx to min(endIdx, startIdx + 3))
                var cur = startIdx + 3
                while (cur < endIdx - 3) {
                    val segEnd = min(endIdx - 3, cur + 4)
                    if (segEnd > cur) segStarts.add(cur to segEnd)
                    cur = segEnd
                }
                val tailStart = max(startIdx + 3, endIdx - 3)
                if (tailStart < endIdx) {
                    segStarts.add(tailStart to endIdx)
                }

                val segPriorWeight = if (colAvgRPx < 11.8f) 0.18f else 0.09f
                val segMinImprove = if (colAvgRPx < 11.8f) 5.2f else 3.4f
                val anchorCenters = ArrayList<Float>(segStarts.size)
                val rawAnchorShifts = ArrayList<Pair<Float, Float>>(segStarts.size)
                for ((s0, s1) in segStarts) {
                    val step = max(1, (s1 - s0) / 4)
                    val slots = ArrayList<BubbleSlot>(20)
                    var r = s0
                    while (r < s1) {
                        slots.addAll(layout.questionRows[r].bubbles)
                        r += step
                    }
                    anchorCenters.add((s0 + s1 - 1) * 0.5f)
                    rawAnchorShifts.add(
                        calibrateSlotGroupOffset(
                            pixels, w, h, canonToSrc, slots, canonW, canonH,
                            maxShiftX = colMaxShiftX, maxShiftY = segMaxShiftY,
                            priorDx = colDx, priorDy = colDy, priorWeight = segPriorWeight,
                            maxSearchSpanY = colSpanY,
                            minImprovement = segMinImprove
                        )
                    )
                }

                // 3-point median smooth removes isolated single-window outliers while preserving smooth curl
                val anchorShifts = ArrayList<Pair<Float, Float>>(rawAnchorShifts.size)
                for (i in rawAnchorShifts.indices) {
                    if (i == 0 || i == rawAnchorShifts.lastIndex || rawAnchorShifts.size < 3) {
                        anchorShifts.add(rawAnchorShifts[i])
                    } else {
                        val xs = floatArrayOf(rawAnchorShifts[i - 1].first, rawAnchorShifts[i].first, rawAnchorShifts[i + 1].first).also { it.sort() }
                        val ys = floatArrayOf(rawAnchorShifts[i - 1].second, rawAnchorShifts[i].second, rawAnchorShifts[i + 1].second).also { it.sort() }
                        anchorShifts.add(xs[1] to ys[1])
                    }
                }

                // Track column curl smoothly all the way to the top/bottom boundary rows with bounded slope extrapolation
                val maxExtrapStep = if (isHundredQ) {
                    min(6.5f * (colAvgRPx / 15f), colAvgRPx * 0.46f)
                } else {
                    min(4.2f * (colAvgRPx / 15f), colAvgRPx * 0.35f)
                }
                fun extrapolateEdgeShift(cBase: Float, cNbr: Float, sBase: Pair<Float, Float>, sNbr: Pair<Float, Float>, rf: Float): Pair<Float, Float> {
                    val t = ((rf - cBase) / (cNbr - cBase).let { if (abs(it) < 1f) (if (it < 0f) -1f else 1f) else it }).coerceIn(-0.65f, 0f)
                    val stepX = ((sNbr.first - sBase.first) * t).coerceIn(-maxExtrapStep, maxExtrapStep)
                    val stepY = ((sNbr.second - sBase.second) * t).coerceIn(-maxExtrapStep, maxExtrapStep)
                    return (sBase.first + stepX) to (sBase.second + stepY)
                }
                for (rowIdx in startIdx until endIdx) {
                    val rf = rowIdx.toFloat()
                    val baseShift = when {
                        anchorCenters.size >= 2 && rf < anchorCenters.first() ->
                            extrapolateEdgeShift(anchorCenters[0], anchorCenters[1], anchorShifts[0], anchorShifts[1], rf)
                        anchorCenters.size >= 2 && rf > anchorCenters.last() -> {
                            val last = anchorCenters.lastIndex
                            extrapolateEdgeShift(anchorCenters[last], anchorCenters[last - 1], anchorShifts[last], anchorShifts[last - 1], rf)
                        }
                        else -> {
                            var aIdx = 0
                            while (aIdx + 1 < anchorCenters.size && rf > anchorCenters[aIdx + 1]) aIdx++
                            if (aIdx + 1 < anchorCenters.size) {
                                val span = (anchorCenters[aIdx + 1] - anchorCenters[aIdx]).coerceAtLeast(1f)
                                val t = ((rf - anchorCenters[aIdx]) / span).coerceIn(0f, 1f)
                                val (dx0, dy0) = anchorShifts[aIdx]
                                val (dx1, dy1) = anchorShifts[aIdx + 1]
                                (dx0 + (dx1 - dx0) * t) to (dy0 + (dy1 - dy0) * t)
                            } else {
                                anchorShifts.last()
                            }
                        }
                    }
                    // Fine per-row micro-alignment on 50Q/100Q sheets eliminates residual local paper buckle
                    // while skipping high-density 150Q/200Q tiny bubbles where 4-row anchors already stay exact.
                    val fineRad = when {
                        colAvgRPx >= 18f -> 3
                        isHundredQ && colAvgRPx >= 13f -> 4
                        else -> 2
                    }
                    val fineMinImprove = if (isHundredQ && colAvgRPx >= 13f) 4.2f else 5.5f
                    rowOffsets[rowIdx] = if (colAvgRPx >= 11.8f) {
                        calibrateSlotGroupOffset(
                            pixels = pixels,
                            w = w,
                            h = h,
                            canonToSrc = canonToSrc,
                            slots = layout.questionRows[rowIdx].bubbles,
                            canonW = canonW,
                            canonH = canonH,
                            maxShiftX = max(abs(baseShift.first.roundToInt()) + fineRad, 6).coerceAtMost(colMaxShiftX + fineRad),
                            maxShiftY = min(segMaxShiftY, abs(baseShift.second.roundToInt()) + fineRad).coerceAtLeast(6),
                            priorDx = baseShift.first.roundToInt(),
                            priorDy = baseShift.second.roundToInt(),
                            priorWeight = 0.08f,
                            stepSize = 1,
                            searchRadiusX = fineRad,
                            searchRadiusY = fineRad,
                            minImprovement = fineMinImprove
                        )
                    } else {
                        baseShift
                    }
                }
            }
        }
        return rowOffsets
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
        val rowOffsets = computeQuestionRowOffsets(pixels, w, h, canonToSrc, layout, canonW, canonH)

        val allMetrics = layout.questionRows.mapIndexed { rowIdx, row ->
            val (dx, dy) = rowOffsets[rowIdx]
            row.bubbles.map { sampleBubbleMetrics(pixels, w, h, canonToSrc, it, canonW, canonH, dx, dy) }
        }
        val allRowFills = allMetrics.map { row -> row.map { it.combinedScore } }
        // Sheet-wide empty-bubble baseline (30th percentile of row minimums) resists rows where all bubbles are filled
        val rowMins = allRowFills.mapNotNull { it.minOrNull() }.sorted()
        val sheetBlankRef = if (rowMins.isNotEmpty()) {
            rowMins[(rowMins.size * 0.30f).toInt().coerceIn(0, rowMins.lastIndex)].coerceAtMost(0.24f)
        } else 0.06f

        // Per-option-letter blank reference learns any blurred/bold printed glyph weight ('B','D')
        // from unselected/blank occurrences while falling back tightly on all-'A' sheets.
        val optCount = layout.spec.optionCount
        val minLearnSamples = max(3, allRowFills.size / 6)
        val optBlankRef = FloatArray(optCount) { optIdx ->
            val unselectedVals = ArrayList<Float>(allRowFills.size)
            for (rowFills in allRowFills) {
                val v = rowFills.getOrNull(optIdx) ?: continue
                val rowMax = rowFills.maxOrNull() ?: 0f
                val isBlankRow = rowMax <= 0.34f
                val clearlyBelowWinner = (rowMax - v) >= 0.25f && v <= 0.38f
                if (isBlankRow || clearlyBelowWinner) {
                    unselectedVals.add(v)
                }
            }
            if (unselectedVals.size >= minLearnSamples) {
                unselectedVals.sort()
                val pct35 = unselectedVals[(unselectedVals.size * 0.35f).toInt().coerceIn(0, unselectedVals.lastIndex)]
                min(pct35, sheetBlankRef + 0.25f)
            } else {
                val colVals = allRowFills.mapNotNull { it.getOrNull(optIdx) }.sorted()
                val pct20 = if (colVals.isNotEmpty()) {
                    colVals[(colVals.size * 0.20f).toInt().coerceIn(0, colVals.lastIndex)]
                } else sheetBlankRef
                min(pct20, sheetBlankRef + 0.085f)
            }
        }

        return layout.questionRows.mapIndexed { rowIdx, row ->
            val metrics = allMetrics[rowIdx]
            val fills = allRowFills[rowIdx]
            val rowMin = fills.minOrNull() ?: 0f
            val effectiveSheetBlank = min(rowMin, sheetBlankRef + 0.03f)
            val optionDeltas = fills.mapIndexed { optIdx, v ->
                val baseForOpt = max(effectiveSheetBlank, min(optBlankRef[optIdx], rowMin + 0.25f))
                (v - baseForOpt).coerceAtLeast(0f)
            }
            val sorted = optionDeltas.mapIndexed { idx, d -> idx to d }.sortedByDescending { it.second }
            val bestIdx = sorted[0].first
            val bestDelta = sorted[0].second
            val secondDelta = sorted.getOrNull(1)?.second ?: 0f

            // Clear single-winner fallback prevents borderline pen marks from flipping between FILLED and SKIPPED across scans
            var primaryMarked = metrics.mapIndexedNotNull { idx, m ->
                if (m.combinedScore >= 0.22f && optionDeltas[idx] >= 0.145f && hasInkBody(m)) idx else null
            }
            if (primaryMarked.isEmpty()) {
                val bestM = metrics[bestIdx]
                val hasClearCenterOrBlueInk = hasInkBody(bestM) ||
                    (bestM.hasOppositeSpan && bestM.coreCoverage >= 0.36f) ||
                    (bestM.blueInkRatio >= 0.14f && bestM.coreCoverage >= 0.20f)
                if (bestM.combinedScore >= 0.21f && bestDelta >= 0.128f && (bestDelta - secondDelta) >= 0.085f && hasClearCenterOrBlueInk) {
                    primaryMarked = listOf(bestIdx)
                }
            }

            // Secondary multi-mark pass ONLY when row already has a confirmed mark, requiring genuine ink body
            val secondaryMarked = if (primaryMarked.isNotEmpty()) {
                metrics.mapIndexedNotNull { idx, m ->
                    if (m.combinedScore >= 0.20f && optionDeltas[idx] >= 0.112f && hasInkBody(m)) idx else null
                }
            } else {
                emptyList()
            }

            var marked = when {
                primaryMarked.isNotEmpty() && secondaryMarked.size > primaryMarked.size -> secondaryMarked
                primaryMarked.isNotEmpty() -> primaryMarked
                else -> emptyList()
            }

            // Anti-tie guard: if top two bubbles both show clear ink and nearly tie, classify as MULTI
            if (marked.size == 1 && (bestDelta - secondDelta) < 0.065f && secondDelta >= 0.098f && sorted.size > 1) {
                val secIdx = sorted[1].first
                if (hasInkBody(metrics[secIdx])) {
                    marked = listOf(marked[0], secIdx).distinct().sorted()
                }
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
                    val margin = bestDelta - secondDelta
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
                    val bestM = metrics[bestIdx]
                    val bestRaw = bestM.combinedScore
                    val hasSoftInk = (bestM.blueInkRatio >= 0.14f && bestM.coreCoverage >= 0.18f) ||
                        (bestM.moatQuadrantsHit >= 3 && bestM.hasOppositeSpan && bestM.coreCoverage >= 0.28f)
                    if (bestRaw >= 0.20f && bestDelta >= 0.110f && (bestDelta - secondDelta) >= 0.070f && hasSoftInk) {
                        state = BubbleState.DOUBTFUL
                        selected = bestIdx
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
