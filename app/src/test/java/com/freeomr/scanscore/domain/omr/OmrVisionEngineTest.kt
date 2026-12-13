package com.freeomr.scanscore.domain.omr

import com.freeomr.scanscore.domain.model.BubbleState
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.MarkingScheme
import com.freeomr.scanscore.domain.model.OmrTemplateSpec
import com.freeomr.scanscore.domain.model.QuestionEvalStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.roundToInt

class OmrVisionEngineTest {

    @Test
    fun `detects 100-question 4-option sheet with roll number and set C`() {
        val spec = OmrTemplateSpec(questionCount = 100, optionCount = 4, rollDigits = 6, setCount = 4)
        val expectedRoll = "042719"
        val expectedSet = 2 // C
        val expectedAnswers = (1..100).associateWith { (it * 3 + 1) % 4 }

        val (pixels, w, h) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = expectedRoll,
            setIndex = expectedSet,
            answers = expectedAnswers.mapValues { listOf(it.value) },
            skewX = 24f,
            skewY = 16f,
            rotate180 = false,
            shadowGradient = true
        )

        val result = OmrVisionEngine.analyze(pixels, w, h, spec, produceWarpedImage = true)
        assertTrue("Expected scan success: ${result.errorMessage}", result.success)
        assertEquals(expectedRoll, result.rollNumber)
        assertEquals("C", result.detectedSetCode)
        assertEquals(100, result.questionReads.size)

        for (q in 1..100) {
            val read = result.questionReads[q - 1]
            assertEquals("Mismatch at Q$q", expectedAnswers[q], read.selectedOption)
            assertEquals(BubbleState.FILLED, read.state)
        }
    }

    @Test
    fun `automatically corrects 180-degree upside-down sheet and detects multi-marks`() {
        val spec = OmrTemplateSpec(questionCount = 50, optionCount = 5, rollDigits = 4, setCount = 2)
        val expectedRoll = "1905"
        val answers = mutableMapOf<Int, List<Int>>()
        for (q in 1..50) {
            answers[q] = when (q) {
                10 -> listOf(0, 2) // multi-mark A & C
                25 -> emptyList()  // blank
                else -> listOf(q % 5)
            }
        }

        val (pixels, w, h) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = expectedRoll,
            setIndex = 1, // Set B
            answers = answers,
            skewX = 10f,
            skewY = 12f,
            rotate180 = true,
            shadowGradient = false
        )

        val result = OmrVisionEngine.analyze(pixels, w, h, spec, produceWarpedImage = false)
        assertTrue("Expected scan success on 180-rotated sheet: ${result.errorMessage}", result.success)
        assertTrue("Should detect 180 rotation", result.rotated180)
        assertEquals(expectedRoll, result.rollNumber)
        assertEquals("B", result.detectedSetCode)

        val q10 = result.questionReads[9]
        assertEquals(BubbleState.MULTI, q10.state)
        assertEquals(listOf(0, 2), q10.markedOptions)

        val q25 = result.questionReads[24]
        assertEquals(BubbleState.EMPTY, q25.state)

        for (q in 1..50) {
            if (q != 10 && q != 25) {
                assertEquals("Mismatch at Q$q", q % 5, result.questionReads[q - 1].selectedOption)
            }
        }
    }

    @Test
    fun `handles high-density 200-question 5-option layout accurately`() {
        val spec = OmrTemplateSpec(questionCount = 200, optionCount = 5, rollDigits = 6, setCount = 1)
        val answers = (1..200).associateWith { listOf((it + 2) % 5) }

        val (pixels, w, h) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = "550123",
            setIndex = 0,
            answers = answers,
            skewX = 0f,
            skewY = 0f,
            rotate180 = false,
            shadowGradient = true
        )

        val result = OmrVisionEngine.analyze(pixels, w, h, spec, produceWarpedImage = false)
        assertTrue("Expected 200Q scan success: ${result.errorMessage}", result.success)
        assertEquals("550123", result.rollNumber)
        for (q in 1..200) {
            assertEquals("Q$q mismatch", (q + 2) % 5, result.questionReads[q - 1].selectedOption)
        }
    }

    @Test
    fun `detects 150-question compressed layout with light pencil marks and skew`() {
        val spec = OmrTemplateSpec(questionCount = 150, optionCount = 4, rollDigits = 6, setCount = 4)
        val answers = (1..150).associateWith { listOf((it + 1) % 4) }

        val (pixels, w, h) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = "010299",
            setIndex = 3, // Set D
            answers = answers,
            skewX = 18f,
            skewY = 14f,
            rotate180 = false,
            shadowGradient = true,
            bubbleFillColor = 0xFF4B5563.toInt() // lighter HB pencil shade
        )

        val result = OmrVisionEngine.analyze(pixels, w, h, spec, produceWarpedImage = false)
        assertTrue("Expected 150Q scan success: ${result.errorMessage}", result.success)
        assertEquals("010299", result.rollNumber)
        assertEquals("D", result.detectedSetCode)
        for (q in 1..150) {
            assertEquals("150Q mismatch at Q$q", (q + 1) % 4, result.questionReads[q - 1].selectedOption)
        }
    }

    @Test
    fun `adaptive layout geometry never overlaps across 50, 100, 150, 200 questions`() {
        listOf(20, 50, 100, 150, 200).forEach { count ->
            val layout = OmrTemplateGeometry.computeLayout(OmrTemplateSpec(questionCount = count, optionCount = 5))
            assertEquals(count, layout.questionRows.size)
            assertTrue(layout.questionRows.last().bubbles.first().cy < 0.92f)
            if (count <= 50) {
                assertTrue("Expected half-sheet mode for $count Q", layout.isHalfSheet)
                assertEquals(3, layout.columnCount)
                val maxRollX = layout.rollColumns.flatten().maxOf { it.cx + it.radius }
                val minQBoxX = layout.questionRows.first().bubbles.first().cx - layout.questionRows.first().bubbles.first().radius
                assertTrue("Half-sheet Roll columns ($maxRollX) must stay cleanly left of Questions ($minQBoxX)", maxRollX < minQBoxX)
                assertTrue(layout.questionRows.first().bubbles.first().cy > layout.headerBottomY + 0.02f)
            } else {
                assertTrue(!layout.isHalfSheet)
                assertEquals(4, layout.columnCount)
                assertTrue(layout.questionRows.first().bubbles.first().cy > layout.candidateSectionBottomY + 0.01f)
            }
        }
    }

    @Test
    fun `scans cut half-A4 50Q sheet cleanly across 0, 90, 180, and 270 degree orientations`() {
        val spec = OmrTemplateSpec(questionCount = 50, optionCount = 4, rollDigits = 6, setCount = 4)
        val expectedRoll = "481209"
        val answers = (1..50).associateWith { q ->
            when (q) {
                12 -> listOf(1, 3) // multi-mark B & D
                33 -> emptyList()  // blank
                else -> listOf((q * 3) % 4)
            }
        }
        listOf(0, 90, 180, 270).forEach { angle ->
            val (pixels, w, h) = renderSyntheticSheet(
                spec = spec,
                rollDigitsStr = expectedRoll,
                setIndex = 1, // Set B
                answers = answers,
                skewX = 10f,
                skewY = 8f,
                rotate180 = false,
                shadowGradient = true,
                simulatedPrintedLetters = true,
                rotateDegrees = angle
            )
            val result = OmrVisionEngine.analyze(pixels, w, h, spec, produceWarpedImage = true)
            assertTrue("Expected 50Q half-sheet scan success at ${angle}°: ${result.errorMessage}", result.success)
            assertEquals("Warped width mismatch at ${angle}°", OmrVisionEngine.HALF_WARPED_WIDTH, result.warpedWidth)
            assertEquals("Warped height mismatch at ${angle}°", OmrVisionEngine.HALF_WARPED_HEIGHT, result.warpedHeight)
            assertEquals("Roll mismatch at ${angle}°", expectedRoll, result.rollNumber)
            assertEquals("Set mismatch at ${angle}°", "B", result.detectedSetCode)
            assertEquals(BubbleState.MULTI, result.questionReads[11].state)
            assertEquals(BubbleState.EMPTY, result.questionReads[32].state)
            for (q in 1..50) {
                if (q != 12 && q != 33) {
                    assertEquals("Mismatch at ${angle}° Q$q", (q * 3) % 4, result.questionReads[q - 1].selectedOption)
                }
            }
        }
    }

    @Test
    fun `rejects partial second marks and all-filled rows as MULTI and grades strictly wrong`() {
        val spec = OmrTemplateSpec(questionCount = 50, optionCount = 4, rollDigits = 6, setCount = 1)
        val answers = (1..50).associateWith { q ->
            when (q) {
                5 -> listOf(0, 1, 2, 3) // All 4 bubbles colored
                10 -> listOf(0)         // Will add half-filled / X-crossed 2nd bubble B (index 1) below
                else -> listOf(0)       // Clean single answer A
            }
        }
        val (pixels, w, h) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = "123456",
            setIndex = 0,
            answers = answers,
            skewX = 8f,
            skewY = 8f,
            rotate180 = false,
            shadowGradient = true,
            simulatedPrintedLetters = true,
            partialExtraMarks = mapOf(10 to 1) // Half-fill + X mark on Q10 option B while A is fully filled
        )

        val corners = OmrVisionEngine.detectCornersOnly(pixels, w, h)
        assertEquals("Fast detectCornersOnly must find 4 corners", 4, corners.size)

        val read = OmrVisionEngine.analyze(pixels, w, h, spec, produceWarpedImage = true)
        assertTrue("Expected scan success: ${read.errorMessage}", read.success)

        val q5 = read.questionReads[4]
        assertEquals("All-4-filled Q5 must be MULTI", BubbleState.MULTI, q5.state)
        assertNull(q5.selectedOption)
        assertEquals(listOf(0, 1, 2, 3), q5.markedOptions)

        val q10 = read.questionReads[9]
        assertEquals("Partially double-marked Q10 must be MULTI", BubbleState.MULTI, q10.state)
        assertNull(q10.selectedOption)
        assertTrue("Q10 markedOptions should include both 0 and 1, was ${q10.markedOptions}", q10.markedOptions.containsAll(listOf(0, 1)))

        // Single clean marks with printed letters inside empty bubbles must still be FILLED (no false multi-mark)
        val q1 = read.questionReads[0]
        assertEquals(BubbleState.FILLED, q1.state)
        assertEquals(0, q1.selectedOption)
        assertEquals(listOf(0), q1.markedOptions)

        // Strict grading check: key is all 0 (A), so Q5 & Q10 MUST be MULTI_MARKED (Wrong with -0.25), NEVER Correct!
        val exam = ExamConfig(
            title = "Strict Multi Test",
            subject = "Math",
            questionCount = 50,
            optionCount = 4,
            markingScheme = MarkingScheme(positiveMarks = 1.0, negativeMarks = 0.25, multiMarkCountsAsWrong = true)
        )
        val key = (1..50).associateWith { 0 }
        val markedMap = read.questionReads.associate { it.questionNumber to it.markedOptions }
        val graded = GradingEngine.grade(exam, key, markedMap)

        val unexpected = graded.evaluations.filter {
            it.questionNumber != 5 && it.questionNumber != 10 && it.status != QuestionEvalStatus.CORRECT
        }.map { ev ->
            val r = read.questionReads[ev.questionNumber - 1]
            "Q${ev.questionNumber}:${ev.status}:${r.state}:marked=${r.markedOptions}:scores=${r.optionScores.map { "%.3f".format(it) }}"
        }
        assertEquals("Unexpected non-correct questions: $unexpected", 48, graded.correctCount)
        assertEquals(2, graded.wrongCount)
        assertEquals(2, graded.multiMarkedCount)
        assertEquals(QuestionEvalStatus.MULTI_MARKED, graded.evaluations[4].status)
        assertEquals(QuestionEvalStatus.MULTI_MARKED, graded.evaluations[9].status)
        assertEquals(47.5, graded.totalScore, 0.001)
    }

    @Test
    fun `completely blank 100Q sheet with bold printed A B C D glyphs returns 100 percent EMPTY and 0 wrong`() {
        val spec = OmrTemplateSpec(questionCount = 100, optionCount = 4, rollDigits = 4, setCount = 1)
        val (pixels, w, h) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = "",
            setIndex = -1,
            answers = emptyMap(),
            skewX = 6f,
            skewY = 6f,
            rotate180 = false,
            shadowGradient = true,
            simulatedPrintedLetters = true
        )

        val corners = OmrVisionEngine.detectCornersOnly(pixels, w, h)
        assertEquals("Fast detectCornersOnly must find 4 corners", 4, corners.size)

        val read = OmrVisionEngine.analyze(pixels, w, h, spec, produceWarpedImage = true)
        assertTrue("Expected blank scan success: ${read.errorMessage}", read.success)
        assertEquals("Blank roll columns should default to 0000", "0000", read.rollNumber)

        val nonEmpty = read.questionReads.filter { it.state != BubbleState.EMPTY }.map { r ->
            "Q${r.questionNumber}:${r.state}:marked=${r.markedOptions}:scores=${r.optionScores.map { "%.3f".format(it) }}"
        }
        assertTrue("Expected all 100 blank questions EMPTY, got non-empty: $nonEmpty", nonEmpty.isEmpty())

        val exam = ExamConfig(
            title = "Blank Sheet Test",
            subject = "Maths",
            questionCount = 100,
            optionCount = 4,
            rollDigits = 4,
            markingScheme = MarkingScheme(positiveMarks = 1.0, negativeMarks = 0.25)
        )
        val key = (1..100).associateWith { 0 }
        val graded = GradingEngine.grade(exam, key, read.questionReads.associate { it.questionNumber to it.markedOptions })
        assertEquals(0, graded.correctCount)
        assertEquals(0, graded.wrongCount)
        assertEquals(0, graded.multiMarkedCount)
        assertEquals(100, graded.skippedCount)
        assertEquals(0.0, graded.totalScore, 0.001)
    }

    @Test
    fun `blank 50Q cut half-sheet returns all empty and rejects non-OMR noise or template mismatch`() {
        val spec50 = OmrTemplateSpec(questionCount = 50, optionCount = 4, rollDigits = 6, setCount = 2)
        val (blankPx, bw, bh) = renderSyntheticSheet(
            spec = spec50,
            rollDigitsStr = "",
            setIndex = -1,
            answers = emptyMap(),
            skewX = 8f,
            skewY = 6f,
            rotate180 = false,
            shadowGradient = true,
            simulatedPrintedLetters = true
        )
        val blankRes = OmrVisionEngine.analyze(blankPx, bw, bh, spec50, produceWarpedImage = true)
        assertTrue("Blank 50Q half-sheet failed: ${blankRes.errorMessage}", blankRes.success)
        assertTrue(
            "All 50 blank questions must be EMPTY",
            blankRes.questionReads.all { it.state == BubbleState.EMPTY }
        )

        // Random text/noise non-OMR gallery image must fail cleanly with informative error message (never false diamond warp)
        val nw = 600
        val nh = 800
        val noise = IntArray(nw * nh) { 0xFFFFFFFF.toInt() }
        // Draw random rectangular diamond blobs inside center (similar to UI buttons/avatars)
        val pts = listOf(190 to 250, 420 to 210, 320 to 560, 120 to 490)
        for ((bx, by) in pts) {
            for (y in (by - 12)..(by + 12)) {
                for (x in (bx - 12)..(bx + 12)) {
                    noise[y * nw + x] = 0xFF1557A0.toInt()
                }
            }
        }
        val noiseRes = OmrVisionEngine.analyze(noise, nw, nh, spec50, produceWarpedImage = false)
        assertTrue("Non-OMR noise must return success=false", !noiseRes.success)
        assertTrue(!noiseRes.errorMessage.isNullOrBlank())

        // Mismatched 100Q full-sheet scanned into a 50Q half-sheet exam must fail cleanly
        val spec100 = OmrTemplateSpec(questionCount = 100, optionCount = 4, rollDigits = 6, setCount = 1)
        val (px100, w100, h100) = renderSyntheticSheet(
            spec = spec100,
            rollDigitsStr = "000001",
            setIndex = 0,
            answers = (1..100).associateWith { listOf(0) },
            skewX = 0f,
            skewY = 0f,
            rotate180 = false,
            shadowGradient = false
        )
        val mismatchRes = OmrVisionEngine.analyze(px100, w100, h100, spec50, produceWarpedImage = false)
        assertTrue("100Q full-sheet must be rejected when scanning as 50Q half-sheet", !mismatchRes.success)
        assertTrue(!mismatchRes.errorMessage.isNullOrBlank())
    }

    @Test
    fun `calibrates shifted question grid automatically without false empty-row marks`() {
        val spec50 = OmrTemplateSpec(questionCount = 50, optionCount = 4, rollDigits = 6, setCount = 2)
        val expected = (1..50).associateWith { q ->
            if (q <= 25) listOf((q * 2) % 4) else emptyList()
        }
        val (px, w, h) = renderSyntheticSheet(
            spec = spec50,
            rollDigitsStr = "304912",
            setIndex = 1,
            answers = expected,
            skewX = 6f,
            skewY = 4f,
            rotate180 = false,
            shadowGradient = true,
            simulatedPrintedLetters = true,
            shiftGridXNorm = -0.0065f, // ~5.8px shift simulating legacy print margin or lens bow
            shiftGridYNorm = 0.0050f
        )

        val read = OmrVisionEngine.analyze(px, w, h, spec50, produceWarpedImage = false)
        assertTrue("Calibrated 50Q scan failed: ${read.errorMessage}", read.success)
        for (q in 1..50) {
            val r = read.questionReads[q - 1]
            if (q <= 25) {
                assertEquals("Calibrated answer mismatch Q$q", expected[q]!!.first(), r.selectedOption)
            } else {
                assertEquals("Blank Q$q must stay EMPTY even with 6px grid shift", BubbleState.EMPTY, r.state)
            }
        }
    }

    private fun renderSyntheticSheet(
        spec: OmrTemplateSpec,
        rollDigitsStr: String,
        setIndex: Int,
        answers: Map<Int, List<Int>>,
        skewX: Float,
        skewY: Float,
        rotate180: Boolean,
        shadowGradient: Boolean,
        bubbleFillColor: Int = 0xFF1E293B.toInt(),
        simulatedPrintedLetters: Boolean = false,
        partialExtraMarks: Map<Int, Int> = emptyMap(),
        rotateDegrees: Int = if (rotate180) 180 else 0,
        shiftGridXNorm: Float = 0f,
        shiftGridYNorm: Float = 0f
    ): Triple<IntArray, Int, Int> {
        val layout = OmrTemplateGeometry.computeLayout(spec)
        val w = if (layout.isHalfSheet) 900 else 850
        val h = if (layout.isHalfSheet) 637 else 1203
        val sheet = IntArray(w * h) { 0xFFFDFDFD.toInt() }

        fun drawRect(cxNorm: Float, cyNorm: Float, sideNorm: Float, color: Int) {
            val half = (sideNorm * w * 0.5f).roundToInt()
            val cx = (cxNorm * w).roundToInt()
            val cy = (cyNorm * h).roundToInt()
            for (y in (cy - half)..(cy + half)) {
                if (y !in 0 until h) continue
                for (x in (cx - half)..(cx + half)) {
                    if (x !in 0 until w) continue
                    sheet[y * w + x] = color
                }
            }
        }

        fun drawCircleFilled(cxNorm: Float, cyNorm: Float, rNorm: Float, color: Int) {
            val cx = cxNorm * w
            val cy = cyNorm * h
            val r = rNorm * w
            val rInt = r.roundToInt() + 1
            for (y in ((cy - rInt).toInt())..((cy + rInt).toInt())) {
                if (y !in 0 until h) continue
                for (x in ((cx - rInt).toInt())..((cx + rInt).toInt())) {
                    if (x !in 0 until w) continue
                    if (hypot(x - cx, y - cy) <= r) {
                        sheet[y * w + x] = color
                    }
                }
            }
        }

        fun drawCircleRing(cxNorm: Float, cyNorm: Float, rNorm: Float, color: Int) {
            val cx = cxNorm * w
            val cy = cyNorm * h
            val r = rNorm * w
            val rInt = r.roundToInt() + 2
            for (y in ((cy - rInt).toInt())..((cy + rInt).toInt())) {
                if (y !in 0 until h) continue
                for (x in ((cx - rInt).toInt())..((cx + rInt).toInt())) {
                    if (x !in 0 until w) continue
                    val d = hypot(x - cx, y - cy)
                    if (d >= r - 1.3f && d <= r + 0.5f) {
                        sheet[y * w + x] = color
                    }
                }
            }
        }

        // Draw 4 solid black corner squares + orientation dot
        listOf(layout.cornerTL, layout.cornerTR, layout.cornerBR, layout.cornerBL).forEach {
            drawRect(it.x, it.y, layout.cornerSize, 0xFF111111.toInt())
        }
        drawCircleFilled(layout.orientationDotBR.x, layout.orientationDotBR.y, layout.orientationDotRadius, 0xFF111111.toInt())

        // Roll number bubbles
        layout.rollColumns.forEachIndexed { colIdx, colSlots ->
            val targetDigit = rollDigitsStr.getOrNull(colIdx)?.digitToIntOrNull() ?: -1
            colSlots.forEachIndexed { digit, slot ->
                drawCircleRing(slot.cx, slot.cy, slot.radius, 0xFF205040.toInt())
                if (digit == targetDigit) {
                    drawCircleFilled(slot.cx, slot.cy, slot.radius * 0.85f, bubbleFillColor)
                }
            }
        }

        // Set bubbles
        layout.setBubbles.forEachIndexed { idx, slot ->
            drawCircleRing(slot.cx, slot.cy, slot.radius, 0xFF205040.toInt())
            if (idx == setIndex) {
                drawCircleFilled(slot.cx, slot.cy, slot.radius * 0.85f, bubbleFillColor)
            }
        }

        // Question bubbles
        layout.questionRows.forEach { row ->
            val marked = answers[row.questionNumber].orEmpty()
            val extraPartial = partialExtraMarks[row.questionNumber]
            row.bubbles.forEachIndexed { optIdx, rawSlot ->
                val slot = rawSlot.copy(cx = rawSlot.cx + shiftGridXNorm, cy = rawSlot.cy + shiftGridYNorm)
                drawCircleRing(slot.cx, slot.cy, slot.radius, 0xFF205040.toInt())
                if (simulatedPrintedLetters && optIdx !in marked) {
                    // Simulate asymmetric bold black printed letters (B and D noticeably denser than C, just like real PDFs)
                    val glyphFrac = when (optIdx) {
                        1 -> 0.36f // B
                        3 -> 0.34f // D
                        0 -> 0.26f // A
                        else -> 0.20f // C/E
                    }
                    drawCircleFilled(slot.cx, slot.cy, slot.radius * glyphFrac, 0xFF111827.toInt())
                }
                if (optIdx in marked) {
                    drawCircleFilled(slot.cx, slot.cy, slot.radius * 0.85f, bubbleFillColor)
                } else if (extraPartial == optIdx) {
                    // Half-shaded lighter blue/pencil mark inside second bubble
                    val cx = slot.cx * w
                    val cy = slot.cy * h
                    val r = slot.radius * w * 0.78f
                    val rInt = r.roundToInt() + 1
                    for (y in ((cy - rInt).toInt())..((cy + rInt).toInt())) {
                        if (y !in 0 until h) continue
                        for (x in ((cx - rInt).toInt())..(cx.toInt())) {
                            if (x !in 0 until w) continue
                            if (hypot(x - cx, y - cy) <= r) {
                                sheet[y * w + x] = 0xFF64748B.toInt()
                            }
                        }
                    }
                }
            }
        }

        // Optional shadow gradient to test adaptive paper baseline invariance
        if (shadowGradient) {
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val shade = 1f - (x.toFloat() / w) * 0.25f - (y.toFloat() / h) * 0.15f
                    val c = sheet[y * w + x]
                    val r = (((c ushr 16) and 0xFF) * shade).roundToInt().coerceIn(0, 255)
                    val g = (((c ushr 8) and 0xFF) * shade).roundToInt().coerceIn(0, 255)
                    val b = ((c and 0xFF) * shade).roundToInt().coerceIn(0, 255)
                    sheet[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }

        // Arbitrary 0/90/180/270 degree rotation
        val effectiveRot = if (rotate180 && rotateDegrees == 0) 180 else ((rotateDegrees % 360) + 360) % 360
        val rotW: Int
        val rotH: Int
        val workSheet: IntArray
        when (effectiveRot) {
            90 -> {
                rotW = h; rotH = w
                workSheet = IntArray(rotW * rotH)
                for (ry in 0 until rotH) for (rx in 0 until rotW) {
                    workSheet[ry * rotW + rx] = sheet[(h - 1 - rx) * w + ry]
                }
            }
            180 -> {
                rotW = w; rotH = h
                workSheet = IntArray(w * h) { idx -> sheet[w * h - 1 - idx] }
            }
            270 -> {
                rotW = h; rotH = w
                workSheet = IntArray(rotW * rotH)
                for (ry in 0 until rotH) for (rx in 0 until rotW) {
                    workSheet[ry * rotW + rx] = sheet[rx * w + (w - 1 - ry)]
                }
            }
            else -> {
                rotW = w; rotH = h; workSheet = sheet
            }
        }

        if (skewX == 0f && skewY == 0f) {
            return Triple(workSheet, rotW, rotH)
        }

        // Place sheet inside slightly larger dark background canvas with perspective skew
        val outW = rotW + 120
        val outH = rotH + 140
        val dstPts = listOf(
            PerspectiveMath.Point2D(60f + skewX, 70f),
            PerspectiveMath.Point2D(outW - 60f - skewX, 70f + skewY),
            PerspectiveMath.Point2D(outW - 40f, outH - 70f),
            PerspectiveMath.Point2D(40f, outH - 70f - skewY)
        )
        val srcPts = listOf(
            PerspectiveMath.Point2D(0f, 0f),
            PerspectiveMath.Point2D((rotW - 1).toFloat(), 0f),
            PerspectiveMath.Point2D((rotW - 1).toFloat(), (rotH - 1).toFloat()),
            PerspectiveMath.Point2D(0f, (rotH - 1).toFloat())
        )
        val hDstToSrc = PerspectiveMath.solveHomography(dstPts, srcPts)!!
        val warped = IntArray(outW * outH) { 0xFF334155.toInt() }
        val pt = FloatArray(2)
        for (y in 0 until outH) {
            for (x in 0 until outW) {
                PerspectiveMath.project(hDstToSrc, x.toFloat(), y.toFloat(), pt)
                val sx = pt[0].roundToInt()
                val sy = pt[1].roundToInt()
                if (sx in 0 until rotW && sy in 0 until rotH) {
                    warped[y * outW + x] = workSheet[sy * rotW + sx]
                }
            }
        }
        return Triple(warped, outW, outH)
    }
}
