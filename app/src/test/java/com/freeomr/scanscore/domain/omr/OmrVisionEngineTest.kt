package com.freeomr.scanscore.domain.omr

import com.freeomr.scanscore.data.export.OmrPdfGenerator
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
                assertEquals("Calibrated answer mismatch Q$q (state=${r.state}, marked=${r.markedOptions}, scores=${r.optionScores.map { "%.2f".format(it) }})", expected[q]!!.first(), r.selectedOption)
            } else {
                assertEquals("Blank Q$q must stay EMPTY even with 6px grid shift (marked=${r.markedOptions}, scores=${r.optionScores.map { "%.2f".format(it) }})", BubbleState.EMPTY, r.state)
            }
        }
    }

    @Test
    fun `scans dark high-contrast OMR PDFs with bold black glyphs, L-brackets, and blue ballpoint pen at 100 percent accuracy`() {
        val configs = listOf(
            OmrTemplateSpec(questionCount = 50, optionCount = 4, rollDigits = 6, setCount = 2),
            OmrTemplateSpec(questionCount = 100, optionCount = 4, rollDigits = 4, setCount = 4),
            OmrTemplateSpec(questionCount = 200, optionCount = 5, rollDigits = 6, setCount = 4)
        )

        for (spec in configs) {
            // 1. Blank dark-printed sheet with pure #000000 bold A-E/0-9 letters + thick brackets + dark header bars
            val (blankPx, bw, bh) = renderSyntheticSheet(
                spec = spec,
                rollDigitsStr = "",
                setIndex = -1,
                answers = emptyMap(),
                skewX = 12f,
                skewY = 8f,
                rotate180 = false,
                shadowGradient = true,
                darkPrintMode = true,
                inkBleedBlur = true
            )
            val blankRead = OmrVisionEngine.analyze(blankPx, bw, bh, spec, produceWarpedImage = true)
            assertTrue("Dark blank ${spec.questionCount}Q scan failed: ${blankRead.errorMessage}", blankRead.success)
            val falseMarks = blankRead.questionReads.filter { it.state != BubbleState.EMPTY }
            assertTrue(
                "Dark blank ${spec.questionCount}Q must have 0 false marks, got ${falseMarks.take(5).map { "Q${it.questionNumber}:${it.state}" }}",
                falseMarks.isEmpty()
            )

            // 2. Filled dark-printed sheet using lighter blue ballpoint ink + multi-mark + blanks
            val expectedRoll = "074291".take(spec.rollDigits)
            val expectedSet = spec.setCount - 1
            val answers = (1..spec.questionCount).associateWith { q ->
                when (q) {
                    7 -> listOf(0, 1) // Multi-mark A & B
                    spec.questionCount - 2 -> emptyList() // Intentionally skipped
                    else -> listOf((q * 3 + 2) % spec.optionCount)
                }
            }
            val (filledPx, fw, fh) = renderSyntheticSheet(
                spec = spec,
                rollDigitsStr = expectedRoll,
                setIndex = expectedSet,
                answers = answers,
                skewX = 14f,
                skewY = 10f,
                rotate180 = false,
                shadowGradient = true,
                bubbleFillColor = 0xFF1D4ED8.toInt(), // Blue ballpoint pen under indoor shadow
                darkPrintMode = true,
                inkBleedBlur = true
            )
            val filledRead = OmrVisionEngine.analyze(filledPx, fw, fh, spec, produceWarpedImage = true)
            assertTrue("Dark filled ${spec.questionCount}Q scan failed: ${filledRead.errorMessage}", filledRead.success)
            assertEquals("Roll mismatch on dark ${spec.questionCount}Q", expectedRoll, filledRead.rollNumber)
            assertEquals("Set mismatch on dark ${spec.questionCount}Q", ('A' + expectedSet).toString(), filledRead.detectedSetCode)

            for (q in 1..spec.questionCount) {
                val r = filledRead.questionReads[q - 1]
                when (q) {
                    7 -> assertEquals("Q7 multi mismatch on ${spec.questionCount}Q", BubbleState.MULTI, r.state)
                    spec.questionCount - 2 -> assertEquals("Skipped Q mismatch on ${spec.questionCount}Q", BubbleState.EMPTY, r.state)
                    else -> {
                        assertEquals("Answer mismatch Q$q on ${spec.questionCount}Q (state=${r.state}, marked=${r.markedOptions}, scores=${r.optionScores.map { "%.2f".format(it) }})", answers[q]!!.first(), r.selectedOption)
                        assertEquals("State mismatch Q$q on ${spec.questionCount}Q", BubbleState.FILLED, r.state)
                    }
                }
            }
        }
    }

    @Test
    fun `compensates non-linear middle-of-column paper curl on 100Q dark sheet without Q89 false multi-mark`() {
        val spec = OmrTemplateSpec(questionCount = 100, optionCount = 4, rollDigits = 4, setCount = 4)
        val answers = (1..100).associateWith { q ->
            if (q <= 35) listOf(q % 4) else emptyList()
        }
        val (px, w, h) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = "1234",
            setIndex = 0,
            answers = answers,
            skewX = 10f,
            skewY = 8f,
            rotate180 = false,
            shadowGradient = true,
            darkPrintMode = true,
            inkBleedBlur = true,
            middlePaperBowXNorm = 0.0085f // ~7.6px horizontal curl bowing outward near middle/Q89!
        )

        val read = OmrVisionEngine.analyze(px, w, h, spec, produceWarpedImage = true)
        assertTrue("Curved-paper 100Q scan failed: ${read.errorMessage}", read.success)
        for (q in 1..100) {
            val r = read.questionReads[q - 1]
            if (q <= 35) {
                assertEquals("Curved Q$q answer mismatch (state=${r.state}, marked=${r.markedOptions}, scores=${r.optionScores.map { "%.2f".format(it) }})", q % 4, r.selectedOption)
                assertEquals("Curved Q$q state mismatch", BubbleState.FILLED, r.state)
            } else {
                assertEquals("Curved blank Q$q must stay EMPTY (was ${r.state}, marked=${r.markedOptions}, scores=${r.optionScores.map { "%.2f".format(it) }})", BubbleState.EMPTY, r.state)
            }
        }
    }

    @Test
    fun `full-HD 50Q and 100Q sparse sheets with heavy B-D printed glyphs and shadow spots score 100 percent without false MULTI`() {
        // Test 1: 50Q Cut Half-Sheet (sparse answers Q4..Q10 = B, Q25..Q33 = A, rest BLANK — exact repro of user scenario)
        val spec50 = OmrTemplateSpec(questionCount = 50, optionCount = 4, rollDigits = 6, setCount = 2)
        val answers50 = (1..50).associateWith { q ->
            when {
                q in 4..10 -> listOf(1)   // B
                q in 25..33 -> listOf(0)  // A
                else -> emptyList()       // BLANK (including Q1..3, Q11..24, Q34..50)
            }
        }
        val (px50, w50, h50) = renderSyntheticSheet(
            spec = spec50,
            rollDigitsStr = "012345",
            setIndex = 1,
            answers = answers50,
            skewX = 22f,
            skewY = 16f,
            rotate180 = false,
            shadowGradient = true,
            bubbleFillColor = 0xFF1D4ED8.toInt(),
            darkPrintMode = true,
            inkBleedBlur = true,
            fullHdRes = true,
            heavyBoldBDLetters = true
        )
        val res50 = OmrVisionEngine.analyze(px50, w50, h50, spec50, produceWarpedImage = true)
        assertTrue("Full-HD 50Q scan failed: ${res50.errorMessage}", res50.success)
        assertEquals(OmrVisionEngine.HALF_WARPED_WIDTH, res50.warpedWidth)
        assertEquals("012345", res50.rollNumber)
        assertEquals("B", res50.detectedSetCode)
        for (q in 1..50) {
            val r = res50.questionReads[q - 1]
            val exp = answers50[q].orEmpty()
            if (exp.isEmpty()) {
                assertEquals("50Q blank Q$q must be EMPTY (got ${r.state} marked=${r.markedOptions})", BubbleState.EMPTY, r.state)
            } else {
                assertEquals("50Q Q$q answer mismatch", exp.first(), r.selectedOption)
                assertEquals("50Q Q$q state mismatch", BubbleState.FILLED, r.state)
            }
        }

        // Test 2: 100Q A4 Full-HD sheet (partially answered Q1..Q30 + Q89 blank, with heavy bold B/D glyphs + divider lines)
        val spec100 = OmrTemplateSpec(questionCount = 100, optionCount = 4, rollDigits = 4, setCount = 4)
        val answers100 = (1..100).associateWith { q ->
            when {
                q == 15 -> listOf(0, 1) // deliberate double mark
                q <= 30 -> listOf((q * 2 + 1) % 4)
                else -> emptyList()     // Q31..Q100 (incl. Q89) completely blank
            }
        }
        val (px100, w100, h100) = renderSyntheticSheet(
            spec = spec100,
            rollDigitsStr = "8042",
            setIndex = 2,
            answers = answers100,
            skewX = 26f,
            skewY = 18f,
            rotate180 = false,
            shadowGradient = true,
            bubbleFillColor = 0xFF2563EB.toInt(),
            darkPrintMode = true,
            inkBleedBlur = true,
            fullHdRes = true,
            heavyBoldBDLetters = true
        )
        val res100 = OmrVisionEngine.analyze(px100, w100, h100, spec100, produceWarpedImage = true)
        assertTrue("Full-HD 100Q scan failed: ${res100.errorMessage}", res100.success)
        assertEquals(OmrVisionEngine.WARPED_WIDTH, res100.warpedWidth)
        assertEquals("8042", res100.rollNumber)
        assertEquals("C", res100.detectedSetCode)
        for (q in 1..100) {
            val r = res100.questionReads[q - 1]
            when {
                q == 15 -> assertEquals("100Q Q15 must be MULTI", BubbleState.MULTI, r.state)
                q <= 30 -> {
                    assertEquals("100Q Q$q mismatch", answers100[q]!!.first(), r.selectedOption)
                    assertEquals("100Q Q$q state mismatch", BubbleState.FILLED, r.state)
                }
                else -> assertEquals("100Q blank Q$q must stay EMPTY (got ${r.state} marked=${r.markedOptions})", BubbleState.EMPTY, r.state)
            }
        }
    }

    @Test
    fun `reads 2-digit and 3-digit roll numbers accurately across 50Q half-sheet and 100Q A4`() {
        val spec50Roll2 = OmrTemplateSpec(questionCount = 50, optionCount = 4, rollDigits = 2, setCount = 2)
        val ans50 = (1..50).associateWith { listOf(it % 4) }
        val (px2, w2, h2) = renderSyntheticSheet(
            spec = spec50Roll2,
            rollDigitsStr = "47",
            setIndex = 1,
            answers = ans50,
            skewX = 12f,
            skewY = 8f,
            rotate180 = false,
            shadowGradient = true,
            bubbleFillColor = 0xFF1D4ED8.toInt(),
            darkPrintMode = true,
            inkBleedBlur = true,
            fullHdRes = true
        )
        val res2 = OmrVisionEngine.analyze(px2, w2, h2, spec50Roll2, produceWarpedImage = true)
        assertTrue("50Q 2-digit roll scan failed: ${res2.errorMessage}", res2.success)
        assertEquals("47", res2.rollNumber)
        assertEquals("B", res2.detectedSetCode)
        for (q in 1..50) {
            assertEquals("50Q roll2 Q$q mismatch", ans50[q]!!.first(), res2.questionReads[q - 1].selectedOption)
        }

        val spec100Roll3 = OmrTemplateSpec(questionCount = 100, optionCount = 4, rollDigits = 3, setCount = 4)
        val ans100 = (1..100).associateWith { listOf((it + 1) % 4) }
        val (px3, w3, h3) = renderSyntheticSheet(
            spec = spec100Roll3,
            rollDigitsStr = "385",
            setIndex = 3,
            answers = ans100,
            skewX = 14f,
            skewY = 10f,
            rotate180 = false,
            shadowGradient = true,
            bubbleFillColor = 0xFF1D4ED8.toInt(),
            darkPrintMode = true,
            inkBleedBlur = true,
            fullHdRes = true
        )
        val res3 = OmrVisionEngine.analyze(px3, w3, h3, spec100Roll3, produceWarpedImage = true)
        assertTrue("100Q 3-digit roll scan failed: ${res3.errorMessage}", res3.success)
        assertEquals("385", res3.rollNumber)
        assertEquals("D", res3.detectedSetCode)
        for (q in 1..100) {
            assertEquals("100Q roll3 Q$q mismatch", ans100[q]!!.first(), res3.questionReads[q - 1].selectedOption)
        }

        // Verify compact centered 2-digit Roll also scans cleanly on dense 200Q A4 sheet
        val spec200Roll2 = OmrTemplateSpec(questionCount = 200, optionCount = 5, rollDigits = 2, setCount = 5)
        val ans200 = (1..200).associateWith { listOf(it % 5) }
        val (px200, w200, h200) = renderSyntheticSheet(
            spec = spec200Roll2,
            rollDigitsStr = "94",
            setIndex = 4,
            answers = ans200,
            skewX = 8f,
            skewY = 6f,
            rotate180 = false,
            shadowGradient = true,
            bubbleFillColor = 0xFF1D4ED8.toInt(),
            darkPrintMode = true,
            inkBleedBlur = true,
            fullHdRes = true
        )
        val res200 = OmrVisionEngine.analyze(px200, w200, h200, spec200Roll2, produceWarpedImage = false)
        assertTrue("200Q 2-digit roll scan failed: ${res200.errorMessage}", res200.success)
        assertEquals("94", res200.rollNumber)
        assertEquals("E", res200.detectedSetCode)
    }

    @Test
    fun `detectCornersOnly rejects textured burlap cloth with diamond dark knots while locking genuine OMR sheets`() {
        val bw = 480
        val bh = 640
        val cloth = IntArray(bw * bh) { idx ->
            val x = idx % bw
            val y = idx / bw
            val weave = if (((x / 4) + (y / 4)) % 2 == 0) 0xFF7D6349.toInt() else 0xFF684F37.toInt()
            weave
        }
        // Inject 4 dark square-ish knots arranged as a ~45-degree diamond (similar to textured cloth/bori photo)
        val knots = listOf(190 to 120, 410 to 270, 260 to 530, 35 to 380)
        for ((kx, ky) in knots) {
            for (y in (ky - 8)..(ky + 8)) {
                for (x in (kx - 8)..(kx + 8)) {
                    if (x in 0 until bw && y in 0 until bh) {
                        cloth[y * bw + x] = 0xFF1E1710.toInt()
                    }
                }
            }
        }
        assertTrue(
            "detectCornersOnly must reject non-OMR burlap cloth for 50Q",
            OmrVisionEngine.detectCornersOnly(cloth, bw, bh, expectedHalfSheet = true).isEmpty()
        )
        assertTrue(
            "detectCornersOnly must reject non-OMR burlap cloth for 100Q",
            OmrVisionEngine.detectCornersOnly(cloth, bw, bh, expectedHalfSheet = false).isEmpty()
        )
    }

    @Test
    fun `repeated scans under varied lighting and skew yield identical answers and never flip blank Set`() {
        val spec = OmrTemplateSpec(questionCount = 50, optionCount = 4, rollDigits = 3, setCount = 2)
        val answers = (1..50).associateWith { q ->
            if (q % 7 == 0) emptyList() else listOf((q * 3 + 1) % 4)
        }
        val runs = listOf(
            Triple(0f, 0f, false),
            Triple(18f, 12f, true),
            Triple(28f, 19f, true)
        ).map { (sx, sy, shadow) ->
            val (px, w, h) = renderSyntheticSheet(
                spec = spec,
                rollDigitsStr = "025",
                setIndex = -1, // blank Set row must stay "A" stably
                answers = answers,
                skewX = sx,
                skewY = sy,
                rotate180 = false,
                shadowGradient = shadow,
                bubbleFillColor = 0xFF2563EB.toInt(),
                darkPrintMode = true,
                inkBleedBlur = true,
                fullHdRes = true,
                heavyBoldBDLetters = true
            )
            OmrVisionEngine.analyze(px, w, h, spec, produceWarpedImage = false)
        }

        runs.forEachIndexed { idx, res ->
            assertTrue("Run $idx failed: ${res.errorMessage}", res.success)
            assertEquals("Run $idx Set flipped away from A", "A", res.detectedSetCode)
            assertEquals("Run $idx Roll mismatch", "025", res.rollNumber)
            for (q in 1..50) {
                val r = res.questionReads[q - 1]
                val exp = answers[q].orEmpty()
                if (exp.isEmpty()) {
                    assertEquals("Run $idx Q$q should stay EMPTY", BubbleState.EMPTY, r.state)
                } else {
                    assertEquals("Run $idx Q$q answer mismatch", exp.first(), r.selectedOption)
                    assertEquals("Run $idx Q$q state mismatch", BubbleState.FILLED, r.state)
                }
            }
        }
    }

    @Test
    fun `blank and filled curved 50Q half-sheets with 5-row dividers and dim indoor lighting read at 100 percent accuracy`() {
        val spec = OmrTemplateSpec(questionCount = 50, optionCount = 4, rollDigits = 3, setCount = 2)

        // Scenario 1: Completely blank 50Q sheet with upper vertical paper bow (-13px), dim indoor lighting, bold glyphs, and 5-row divider lines (exact sheet2 reproducer)
        val (blankPx, blankW, blankH) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = "",
            setIndex = -1,
            answers = emptyMap(),
            skewX = 8f,
            skewY = 6f,
            rotate180 = false,
            shadowGradient = true,
            darkPrintMode = true,
            inkBleedBlur = true,
            fullHdRes = true,
            heavyBoldBDLetters = true,
            drawFiveRowDividers = true,
            upperBowYNorm = -0.0135f,
            paperLuminanceScale = 0.78f
        )
        val blankRes = OmrVisionEngine.analyze(blankPx, blankW, blankH, spec, produceWarpedImage = false)
        assertTrue("Curved blank 50Q scan failed: ${blankRes.errorMessage}", blankRes.success)
        for (q in 1..50) {
            val read = blankRes.questionReads[q - 1]
            assertEquals("False mark on blank Q$q (${read.markedOptions})", BubbleState.EMPTY, read.state)
        }

        // Scenario 2: Filled 50Q sheet under same curved upper bow, dim indoor lighting & 5-row dividers
        val filledAnswers = (1..50).associateWith { q ->
            when {
                q == 5 || q == 23 -> listOf(1, 3) // intentional multi-mark crossing divider rows
                q == 6 || q == 39 -> emptyList()  // intentional skipped rows right next to 5-row divider
                else -> listOf((q * 3) % 4)
            }
        }
        val (filledPx, filledW, filledH) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = "412",
            setIndex = 1,
            answers = filledAnswers,
            skewX = 12f,
            skewY = 8f,
            rotate180 = false,
            shadowGradient = true,
            bubbleFillColor = 0xFF1D4ED8.toInt(),
            darkPrintMode = true,
            inkBleedBlur = true,
            fullHdRes = true,
            heavyBoldBDLetters = true,
            drawFiveRowDividers = true,
            upperBowYNorm = -0.0135f,
            paperLuminanceScale = 0.78f
        )
        val filledRes = OmrVisionEngine.analyze(filledPx, filledW, filledH, spec, produceWarpedImage = false)
        assertTrue("Curved filled 50Q scan failed: ${filledRes.errorMessage}", filledRes.success)
        assertEquals("412", filledRes.rollNumber)
        assertEquals("B", filledRes.detectedSetCode)
        for (q in 1..50) {
            val read = filledRes.questionReads[q - 1]
            val exp = filledAnswers[q].orEmpty()
            when {
                exp.size > 1 -> assertEquals("Q$q should be MULTI", BubbleState.MULTI, read.state)
                exp.isEmpty() -> assertEquals("Q$q should stay EMPTY", BubbleState.EMPTY, read.state)
                else -> {
                    assertEquals("Q$q state mismatch", BubbleState.FILLED, read.state)
                    assertEquals("Q$q answer mismatch", exp.first(), read.selectedOption)
                }
            }
        }

        // Scenario 3: Blank & filled 100Q A4 sheet with upper vertical bow (-11px), 5-row dividers & dim lighting
        val spec100 = OmrTemplateSpec(questionCount = 100, optionCount = 4, rollDigits = 3, setCount = 2)
        val (blank100Px, b100W, b100H) = renderSyntheticSheet(
            spec = spec100,
            rollDigitsStr = "",
            setIndex = -1,
            answers = emptyMap(),
            skewX = 10f,
            skewY = 8f,
            rotate180 = false,
            shadowGradient = true,
            darkPrintMode = true,
            inkBleedBlur = true,
            fullHdRes = true,
            heavyBoldBDLetters = true,
            drawFiveRowDividers = true,
            upperBowYNorm = -0.0085f,
            paperLuminanceScale = 0.78f
        )
        val blank100Res = OmrVisionEngine.analyze(blank100Px, b100W, b100H, spec100, produceWarpedImage = false)
        assertTrue("Curved blank 100Q scan failed: ${blank100Res.errorMessage}", blank100Res.success)
        for (q in 1..100) {
            val read = blank100Res.questionReads[q - 1]
            assertEquals("False mark on blank 100Q Q$q (${read.markedOptions})", BubbleState.EMPTY, read.state)
        }
    }

    @Test
    fun `rejects missing cropped TR corner instead of misgrading and keeps Full-HD 50Q blank Q22 and Q45 clean`() {
        val spec = OmrTemplateSpec(questionCount = 50, optionCount = 4, rollDigits = 3, setCount = 2)
        // Part A: Full-HD 1920+ blank 50Q half-sheet with strong upper bow (-18px) and 5-row dividers
        val (cleanPx, cleanW, cleanH) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = "",
            setIndex = -1,
            answers = emptyMap(),
            skewX = 16f,
            skewY = 10f,
            rotate180 = false,
            shadowGradient = true,
            darkPrintMode = true,
            inkBleedBlur = true,
            fullHdRes = true,
            heavyBoldBDLetters = true,
            drawFiveRowDividers = true,
            upperBowYNorm = -0.0155f,
            paperLuminanceScale = 0.78f
        )
        val cleanRes = OmrVisionEngine.analyze(cleanPx, cleanW, cleanH, spec, produceWarpedImage = true)
        assertTrue("Full-HD 50Q half-sheet scan failed: ${cleanRes.errorMessage}", cleanRes.success)
        assertEquals(1920, cleanRes.warpedWidth)
        assertEquals(1358, cleanRes.warpedHeight)
        for (q in 1..50) {
            val read = cleanRes.questionReads[q - 1]
            assertEquals("Blank 50Q Q$q should be EMPTY (got ${read.state} ${read.markedOptions})", BubbleState.EMPTY, read.state)
        }

        // Part B: If TR corner square is physically occluded/cropped out of photo (reproducing clipped handheld TR corner),
        // engine must reject rather than silently locking MARKS bar & misgrading Q22/Q45
        val occludedPx = cleanPx.copyOf()
        for (y in 0 until (cleanH * 0.22f).toInt()) {
            val row = y * cleanW
            for (x in (cleanW * 0.86f).toInt() until cleanW) {
                occludedPx[row + x] = 0xFFCBD5E1.toInt()
            }
        }
        assertTrue("detectCornersOnly must refuse incomplete 3-corner crop", OmrVisionEngine.detectCornersOnly(occludedPx, cleanW, cleanH, true).isEmpty())
        val occludedRes = OmrVisionEngine.analyze(occludedPx, cleanW, cleanH, spec, produceWarpedImage = false)
        assertTrue("analyze must refuse incomplete 3-corner crop instead of false-grading", !occludedRes.success)

        // Part C: Heavy localized shadow over TR corner while still visible -> multi-pass / corner relock recovers 4/4 corners cleanly
        val shadowedTrPx = cleanPx.copyOf()
        for (y in 0 until (cleanH * 0.20f).toInt()) {
            val row = y * cleanW
            for (x in (cleanW * 0.85f).toInt() until cleanW) {
                val c = shadowedTrPx[row + x]
                val r = (((c ushr 16) and 0xFF) * 0.62f).toInt()
                val g = (((c ushr 8) and 0xFF) * 0.62f).toInt()
                val b = ((c and 0xFF) * 0.62f).toInt()
                shadowedTrPx[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val shadowedRes = OmrVisionEngine.analyze(shadowedTrPx, cleanW, cleanH, spec, produceWarpedImage = false)
        assertTrue("Shadowed TR Full-HD 50Q recovery failed: ${shadowedRes.errorMessage}", shadowedRes.success)
        for (q in 1..50) {
            val read = shadowedRes.questionReads[q - 1]
            assertEquals("Shadowed TR blank 50Q Q$q should stay EMPTY", BubbleState.EMPTY, read.state)
        }
    }

    @Test
    fun `validates full PDF sheet layout bounds across 20Q to 200Q with 2 to 8 roll digits and 1 to 10 sets`() {
        val qCounts = listOf(20, 50, 75, 100, 150, 180, 200)
        val rollDigitsList = listOf(2, 3, 4, 6, 8)
        val setCounts = listOf(1, 2, 4, 5, 10)
        val optCounts = listOf(4, 5)
        for (qCount in qCounts) {
            for (optCount in optCounts) {
                for (rDigits in rollDigitsList) {
                    for (sCount in setCounts) {
                        val spec = OmrTemplateSpec(questionCount = qCount, optionCount = optCount, rollDigits = rDigits, setCount = sCount)
                        val layout = OmrTemplateGeometry.computeLayout(spec)
                        assertEquals(qCount, layout.questionRows.size)
                        assertEquals(rDigits, layout.rollColumns.size)
                        assertEquals(if (sCount <= 1) 0 else sCount, layout.setBubbles.size)

                        // Every roll bubble must stay strictly inside panel bounds with non-overlapping columns & compact 2-3 digit centering
                        layout.rollColumns.forEachIndexed { idx, col ->
                            assertEquals(10, col.size)
                            col.forEachIndexed { digit, b ->
                                assertTrue(b.cx - b.radius > 0.05f && b.cx + b.radius < 0.95f)
                                assertTrue(b.cy - b.radius > layout.headerBottomY && b.cy + b.radius < 0.90f)
                                if (digit > 0) {
                                    val prevY = col[digit - 1].cy
                                    assertTrue("Roll vertical overlap q=$qCount digits=$rDigits", (b.cy - prevY) > b.radius * 1.3f)
                                }
                            }
                            if (idx > 0) {
                                val prev = layout.rollColumns[idx - 1].first()
                                val cur = col.first()
                                assertTrue("Roll columns overlap for q=$qCount digits=$rDigits", cur.cx - prev.cx > cur.radius * 2.1f)
                                if (rDigits < 4) {
                                    // Compact grouping keeps 2-3 digit roll columns visually close (not 80-125pt stranded apart)
                                    assertTrue("2-3 digit roll gap too wide for q=$qCount digits=$rDigits", cur.cx - prev.cx <= 0.072f)
                                }
                            }
                        }

                        // Compact 2-3 digit roll grids must stay centered inside their container
                        if (rDigits < 4) {
                            val rollCenter = (layout.rollColumns.first().first().cx + layout.rollColumns.last().first().cx) * 0.5f
                            val expectedCenter = if (layout.isHalfSheet) (0.074f + 0.342f) * 0.5f else (0.522f + 0.938f) * 0.5f
                            assertTrue("2-3 digit roll columns must be centered", kotlin.math.abs(rollCenter - expectedCenter) < 0.002f)
                        }

                        // Set bubbles must stay strictly clear of left border, candidate bounds, and each other
                        layout.setBubbles.forEachIndexed { sIdx, sb ->
                            val sbRY = sb.radius * layout.sheetAspectWOverH
                            assertTrue("Set bubble clips left border for q=$qCount", sb.cx - sb.radius > 0.080f)
                            assertTrue("Set bubble clips candidate top for q=$qCount sets=$sCount", sb.cy - sbRY > layout.headerBottomY)
                            assertTrue("Set bubble clips candidate bottom for q=$qCount sets=$sCount", sb.cy + sbRY < layout.candidateSectionBottomY)
                            if (sIdx > 0 && (sIdx % 5 != 0)) {
                                val prevS = layout.setBubbles[sIdx - 1]
                                assertTrue("Set bubbles overlap q=$qCount sets=$sCount", sb.cx - prevS.cx > sb.radius * 2.1f)
                            }
                        }

                        // Every question bubble stays strictly below header/candidate panel, non-overlapping horizontally & above footer
                        layout.questionRows.forEach { row ->
                            row.bubbles.forEachIndexed { oIdx, b ->
                                val bRY = b.radius * layout.sheetAspectWOverH
                                assertTrue("Bubble top clips above section for q=$qCount", b.cy - bRY > if (layout.isHalfSheet) layout.headerBottomY else layout.candidateSectionBottomY)
                                assertTrue("Bubble bottom clips footer for q=$qCount", b.cy + bRY < 0.922f)
                                if (oIdx > 0) {
                                    val prevO = row.bubbles[oIdx - 1]
                                    assertTrue("Option bubbles overlap for q=$qCount opt=$optCount", b.cx - prevO.cx > b.radius * 2.1f)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `printer ADF edge-cropped grayscale sheet with light desaturated ink reads at 100 percent accuracy`() {
        listOf(50, 100).forEach { qCount ->
            val spec = OmrTemplateSpec(questionCount = qCount, optionCount = 4, rollDigits = 3, setCount = 4)
            val expectedRoll = if (qCount == 50) "027" else "314"
            val expectedSet = 1 // B
            val expectedAnswers = (1..qCount).associateWith { listOf((it * 3 + 1) % 4) }

            // Printer Grayscale8 / washed blue ballpoint pen (zero blue chroma, lum ~ 142) + heavy black printed B/D glyphs
            val (rawPx, rawW, rawH) = renderSyntheticSheet(
                spec = spec,
                rollDigitsStr = expectedRoll,
                setIndex = expectedSet,
                answers = expectedAnswers,
                skewX = 0f,
                skewY = 0f,
                rotate180 = false,
                shadowGradient = false,
                bubbleFillColor = 0xFF8C8C8C.toInt(),
                darkPrintMode = true,
                heavyBoldBDLetters = true,
                drawFiveRowDividers = true,
                fullHdRes = true
            )

            // Simulate tight printer ADF trim (~1.6% trimmed off edges + 6px dark scanner roller border touching edge)
            val trimX = (rawW * 0.016f).roundToInt()
            val trimY = (rawH * 0.016f).roundToInt()
            val w = rawW - trimX * 2
            val h = rawH - trimY * 2
            val printerPixels = IntArray(w * h)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val isRollerEdge = x < 6 || y < 6 || x >= w - 6 || y >= h - 6
                    printerPixels[y * w + x] = if (isRollerEdge) 0xFF1F2937.toInt() else rawPx[(y + trimY) * rawW + (x + trimX)]
                }
            }

            val res = OmrVisionEngine.analyze(printerPixels, w, h, spec, produceWarpedImage = false)
            assertTrue("Printer ${qCount}Q sheet should not be dropped: ${res.errorMessage}", res.success)
            assertEquals("Printer ${qCount}Q roll mismatch", expectedRoll, res.rollNumber)
            assertEquals("Printer ${qCount}Q set mismatch", "B", res.detectedSetCode)
            for (q in 1..qCount) {
                val read = res.questionReads[q - 1]
                assertEquals("Printer ${qCount}Q Q$q mismatch (state=${read.state})", expectedAnswers[q]!!.first(), read.selectedOption)
            }
        }
    }

    @Test
    fun `printer desaturated light grayscale pen and dark ADF bottom backing on 50Q half-sheet remain accurate`() {
        val spec = OmrTemplateSpec(questionCount = 50, optionCount = 4, rollDigits = 3, setCount = 2)
        val expectedRoll = "108"
        val expectedAnswers = (1..50).associateWith { listOf((it + 1) % 4) }

        // Desaturated printer scan of lighter blue pen (#9CA3AF -> lum ~157, blueInkRatio = 0)
        val (slipPx, slipW, slipH) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = expectedRoll,
            setIndex = 1,
            answers = expectedAnswers,
            skewX = 0f,
            skewY = 0f,
            rotate180 = false,
            shadowGradient = false,
            bubbleFillColor = 0xFF9CA3AF.toInt(),
            darkPrintMode = true,
            heavyBoldBDLetters = true,
            drawFiveRowDividers = true,
            fullHdRes = true
        )

        // Mount cut 50Q slip at top half of portrait A4 ADF frame with dark black scanner backing below
        val a4W = slipW
        val a4H = (slipW * 1.415f).roundToInt()
        val fullPage = IntArray(a4W * a4H) { 0xFF1A1F26.toInt() }
        for (y in 0 until minOf(slipH, a4H)) {
            System.arraycopy(slipPx, y * slipW, fullPage, y * a4W, slipW)
        }

        val res = OmrVisionEngine.analyze(fullPage, a4W, a4H, spec, produceWarpedImage = false)
        assertTrue("Full A4 ADF image with cut 50Q + black backing must not fail: ${res.errorMessage}", res.success)
        assertEquals(expectedRoll, res.rollNumber)
        for (q in 1..50) {
            val read = res.questionReads[q - 1]
            assertEquals("Light grayscale printer Q$q mismatch (state=${read.state})", expectedAnswers[q]!!.first(), read.selectedOption)
        }
    }

    @Test
    fun `three-corner rescue recovers 100 percent accuracy when one corner square is bridged to dark feeder border streak`() {
        val spec = OmrTemplateSpec(
            questionCount = 50,
            optionCount = 4,
            rollDigits = 3,
            setCount = 4
        )
        val expectedRoll = "357"
        val expectedAnswers = (1..50).associateWith { listOf((it + 1) % 4) }

        val (slipPx, slipW, slipH) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = expectedRoll,
            setIndex = 2,
            answers = expectedAnswers,
            skewX = 0f,
            skewY = 0f,
            rotate180 = false,
            shadowGradient = false,
            bubbleFillColor = 0xFF1D4ED8.toInt(),
            darkPrintMode = true,
            heavyBoldBDLetters = true,
            drawFiveRowDividers = true,
            fullHdRes = true
        )

        // Draw a thick black feeder roller/edge streak touching ONLY the TL corner square out to the left edge
        // so Pass 1..4 isolated blob finder cannot isolate TL as a square, triggering 3-corner rescue + relocateSingleMissingCorner
        val dirtyPx = slipPx.copyOf()
        val tlYMin = (slipH * 0.044f).roundToInt()
        val tlYMax = (slipH * 0.068f).roundToInt()
        val tlBridgeEndX = (slipW * 0.032f).roundToInt()
        for (y in tlYMin..tlYMax) {
            val row = y * slipW
            for (x in 0..tlBridgeEndX) {
                dirtyPx[row + x] = 0xFF0A0A0A.toInt()
            }
        }
        val tlBridgeBottomY = (slipH * 0.056f).roundToInt()
        val tlXMin = (slipW * 0.026f).roundToInt()
        val tlXMax = (slipW * 0.042f).roundToInt()
        for (y in 0..tlBridgeBottomY) {
            val row = y * slipW
            for (x in tlXMin..tlXMax) {
                dirtyPx[row + x] = 0xFF0A0A0A.toInt()
            }
        }

        val res = OmrVisionEngine.analyze(dirtyPx, slipW, slipH, spec, produceWarpedImage = false)
        assertTrue("3-corner rescue must recover sheet when TL square bridges to border: ${res.errorMessage}", res.success)
        assertEquals(expectedRoll, res.rollNumber)
        for (q in 1..50) {
            val read = res.questionReads[q - 1]
            assertEquals("Rescued 50Q Q$q mismatch", expectedAnswers[q]!!.first(), read.selectedOption)
        }
    }

    @Test
    fun `50Q A4 PDF placement guarantees at least 1cm center cutting space and preserves Half-A4 aspect ratio`() {
        val placement = OmrPdfGenerator.computeHalfSheetA4Placement()
        val oneCmInPt = 72f / 2.54f // ~28.346 pt

        assertTrue(
            "Gap between Copy 1 box and Copy 2 box (${placement.boxGapPt} pt) must be >= 1 cm ($oneCmInPt pt)",
            placement.boxGapPt >= oneCmInPt
        )
        assertTrue(
            "Gap between Copy 1 boundary and Copy 2 boundary (${placement.boundaryGapPt} pt) must be >= 1.5 cm",
            placement.boundaryGapPt >= oneCmInPt * 1.5f
        )
        assertTrue(
            "Each half's boundary clearance from center cut line must be >= 0.8 cm",
            placement.copy1CutMarginPt >= oneCmInPt * 0.8f && placement.copy2CutMarginPt >= oneCmInPt * 0.8f
        )
        assertEquals(595f / 421f, placement.slipWidth / placement.slipHeight, 0.0005f)
        assertTrue("Left/right margin must clear printer non-printable edge", placement.offsetX >= 14f)
    }

    @Test
    fun `Full-HD 50Q 2-per-A4 sheet with 1cm center cutting space grades both Copy 1 and Copy 2 at 100 percent accuracy`() {
        val spec = OmrTemplateSpec(questionCount = 50, optionCount = 4, rollDigits = 3, setCount = 4)
        val roll1 = "148"
        val roll2 = "692"
        val answers1 = (1..50).associateWith { listOf(it % 4) }
        val answers2 = (1..50).associateWith { listOf((it * 3 + 2) % 4) }

        val (slip1Px, slipW, slipH) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = roll1,
            setIndex = 1,
            answers = answers1,
            skewX = 0f,
            skewY = 0f,
            rotate180 = false,
            shadowGradient = false,
            bubbleFillColor = 0xFF1D4ED8.toInt(),
            darkPrintMode = true,
            heavyBoldBDLetters = true,
            drawFiveRowDividers = true,
            fullHdRes = true
        )
        val (slip2Px, _, _) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = roll2,
            setIndex = 2,
            answers = answers2,
            skewX = 0f,
            skewY = 0f,
            rotate180 = false,
            shadowGradient = false,
            bubbleFillColor = 0xFF1D4ED8.toInt(),
            darkPrintMode = true,
            heavyBoldBDLetters = true,
            drawFiveRowDividers = true,
            fullHdRes = true
        )

        val placement = OmrPdfGenerator.computeHalfSheetA4Placement()
        val pageW = 1692
        val pageH = (pageW * 842f / 595f).roundToInt() // Full-HD composite A4 page
        val a4Px = IntArray(pageW * pageH) { 0xFFFFFFFF.toInt() }

        fun stampSlip(srcPx: IntArray, dstTopPt: Float) {
            val dstLeftPx = ((placement.offsetX / 595f) * pageW).roundToInt()
            val dstW = ((placement.slipWidth / 595f) * pageW).roundToInt()
            val dstTopPx = ((dstTopPt / 842f) * pageH).roundToInt()
            val dstH = ((placement.slipHeight / 842f) * pageH).roundToInt()
            for (dy in 0 until dstH) {
                val py = dstTopPx + dy
                if (py !in 0 until pageH) continue
                val sy = (dy * slipH / dstH).coerceIn(0, slipH - 1)
                for (dx in 0 until dstW) {
                    val px = dstLeftPx + dx
                    if (px !in 0 until pageW) continue
                    val sx = (dx * slipW / dstW).coerceIn(0, slipW - 1)
                    a4Px[py * pageW + px] = srcPx[sy * slipW + sx]
                }
            }
        }

        stampSlip(slip1Px, placement.copy1TopY)
        stampSlip(slip2Px, placement.copy2TopY)

        // Draw dashed center scissor cut line right at placement.cutLineY (midY = 421pt)
        val cutY = ((placement.cutLineY / 842f) * pageH).roundToInt()
        for (y in (cutY - 2)..(cutY + 2)) {
            if (y !in 0 until pageH) continue
            for (x in 20 until (pageW - 20)) {
                if ((x / 24) % 2 == 0) a4Px[y * pageW + x] = 0xFF111111.toInt()
            }
        }

        // Test Copy 1 even with generous 5mm off-center crop below the dashed line (y in 0..0.522)
        val topCropH = (pageH * 0.522f).roundToInt()
        val topCropPx = a4Px.copyOfRange(0, topCropH * pageW)
        val res1 = OmrVisionEngine.analyze(topCropPx, pageW, topCropH, spec, produceWarpedImage = true)
        assertTrue("Copy 1 (1cm center gutter) must scan cleanly: ${res1.errorMessage}", res1.success)
        assertEquals(1920, res1.warpedWidth)
        assertEquals(1358, res1.warpedHeight)
        assertEquals(roll1, res1.rollNumber)
        assertEquals("B", res1.detectedSetCode)
        for (q in 1..50) {
            assertEquals("Copy 1 Q$q mismatch", answers1[q]!!.first(), res1.questionReads[q - 1].selectedOption)
        }

        // Test Copy 2 even with generous 5mm off-center crop above the dashed line (y in 0.478..1.0)
        val botStartY = (pageH * 0.478f).roundToInt()
        val botCropH = pageH - botStartY
        val botCropPx = a4Px.copyOfRange(botStartY * pageW, pageH * pageW)
        val res2 = OmrVisionEngine.analyze(botCropPx, pageW, botCropH, spec, produceWarpedImage = true)
        assertTrue("Copy 2 (1cm center gutter) must scan cleanly: ${res2.errorMessage}", res2.success)
        assertEquals(1920, res2.warpedWidth)
        assertEquals(1358, res2.warpedHeight)
        assertEquals(roll2, res2.rollNumber)
        assertEquals("C", res2.detectedSetCode)
        for (q in 1..50) {
            assertEquals("Copy 2 Q$q mismatch", answers2[q]!!.first(), res2.questionReads[q - 1].selectedOption)
        }
    }

    @Test
    fun `heavy bold 0 to 9 roll digits inside empty circles never trigger false roll readings across 50Q and 100Q`() {
        listOf(
            OmrTemplateSpec(questionCount = 50, optionCount = 4, rollDigits = 3, setCount = 2) to "409",
            OmrTemplateSpec(questionCount = 100, optionCount = 4, rollDigits = 6, setCount = 4) to "059218"
        ).forEach { (spec, expectedRoll) ->
            val (px, w, h) = renderSyntheticSheet(
                spec = spec,
                rollDigitsStr = expectedRoll,
                setIndex = 1,
                answers = emptyMap(),
                skewX = 0f,
                skewY = 0f,
                rotate180 = false,
                shadowGradient = false,
                bubbleFillColor = 0xFF1D4ED8.toInt(),
                darkPrintMode = true,
                heavyBoldBDLetters = true,
                fullHdRes = true
            )
            val res = OmrVisionEngine.analyze(px, w, h, spec, produceWarpedImage = false)
            assertTrue("${spec.questionCount}Q bold roll digits test failed: ${res.errorMessage}", res.success)
            assertEquals("${spec.questionCount}Q roll mismatch", expectedRoll, res.rollNumber)
        }
    }

    @Test
    fun `Full-HD 100Q bowed sheet with 2-digit roll tracks top row bow accurately for grading and overlay alignment`() {
        val spec = OmrTemplateSpec(questionCount = 100, optionCount = 4, rollDigits = 2, setCount = 4)
        val expectedRoll = "46"
        val expectedAnswers = (1..100).associateWith { listOf((it * 3 + 1) % 4) }

        val (px, w, h) = renderSyntheticSheet(
            spec = spec,
            rollDigitsStr = expectedRoll,
            setIndex = 1, // Set B
            answers = expectedAnswers,
            skewX = 14f,
            skewY = 8f,
            rotate180 = false,
            shadowGradient = true,
            bubbleFillColor = 0xFF1E293B.toInt(),
            darkPrintMode = true,
            heavyBoldBDLetters = true,
            drawFiveRowDividers = true,
            middlePaperBowXNorm = 0.0045f,
            upperBowYNorm = 0.0075f,
            fullHdRes = true
        )

        // Confirm crisp Full-A4 live Auto corner locking at 440p
        val corners = OmrVisionEngine.detectCornersOnly(px, w, h, expectedHalfSheet = false)
        assertEquals("100Q Full-A4 detectCornersOnly must lock all 4 corners", 4, corners.size)

        val res = OmrVisionEngine.analyze(px, w, h, spec, produceWarpedImage = true)
        assertTrue("100Q bowed sheet scan failed: ${res.errorMessage}", res.success)
        assertEquals(1440, res.warpedWidth)
        assertEquals(2038, res.warpedHeight)
        assertEquals(expectedRoll, res.rollNumber)
        assertEquals("B", res.detectedSetCode)
        for (q in 1..100) {
            val read = res.questionReads[q - 1]
            assertEquals("100Q bowed Q$q mismatch (state=${read.state})", expectedAnswers[q]!!.first(), read.selectedOption)
        }

        val offsets = OmrVisionEngine.calibrateQuestionRowOffsets(res.warpedPixels!!, res.warpedWidth, res.warpedHeight, spec)
        assertEquals(100, offsets.size)
        // Row 0 in each column (Q1, Q26, Q51, Q76) must track downward bow instead of sitting at raw uncalibrated 0
        listOf(0, 25, 50, 75).forEach { idx ->
            assertTrue("Expected positive downward Y calibration on Q${idx + 1}, got ${offsets[idx].y}", offsets[idx].y >= 0.003f)
        }
    }

    @Test
    fun `100Q real-world canonical logo, camera distance, blur, light blue ink, and occluded corner safety`() {
        val spec = OmrTemplateSpec(questionCount = 100, optionCount = 4, rollDigits = 2, setCount = 4)
        val answers = (1..100).associateWith { listOf((it * 3 + 1) % 4) }
        val failures = ArrayList<String>()

        fun downscaleNearest(src: IntArray, sw: Int, sh: Int, targetShort: Int): Triple<IntArray, Int, Int> {
            val scale = targetShort.toFloat() / minOf(sw, sh).toFloat()
            val dw = (sw * scale).roundToInt()
            val dh = (sh * scale).roundToInt()
            val out = IntArray(dw * dh)
            for (y in 0 until dh) {
                val sy = (y / scale).toInt().coerceIn(0, sh - 1)
                for (x in 0 until dw) {
                    val sx = (x / scale).toInt().coerceIn(0, sw - 1)
                    out[y * dw + x] = src[sy * sw + sx]
                }
            }
            return Triple(out, dw, dh)
        }

        fun stampFrameOnDesk(sheetPx: IntArray, sw: Int, sh: Int, frameW: Int, frameH: Int, sheetWFrac: Float, deskColor: Int): IntArray {
            val out = IntArray(frameW * frameH) { deskColor }
            val dstW = (frameW * sheetWFrac).roundToInt()
            val dstH = (dstW * sh.toFloat() / sw.toFloat()).roundToInt()
            val ox = (frameW - dstW) / 2
            val oy = (frameH - dstH) / 2
            for (y in 0 until dstH) {
                val py = oy + y
                if (py !in 0 until frameH) continue
                val sy = (y * sh / dstH).coerceIn(0, sh - 1)
                for (x in 0 until dstW) {
                    val px = ox + x
                    if (px !in 0 until frameW) continue
                    val sx = (x * sw / dstW).coerceIn(0, sw - 1)
                    out[py * frameW + px] = sheetPx[sy * sw + sx]
                }
            }
            return out
        }

        fun stampCanonicalAppLogoOnUnSkewedSheet(sheetPx: IntArray, sw: Int, sh: Int): IntArray {
            // Exact OmrPdfGenerator.kt v1.9.27 drawHeaderCard geometry for 100Q:
            // hdrLeft=0.055*595=32.725, hdrTop=0.062*842=52.204, hdrBot=0.136*842=114.512
            // logoPad=4.5, logoSize=44 -> cx=32.725+4.5+22=59.225 (0.09954*W), cy=83.358 (0.09900*H), r=22 (0.03697*W)
            val out = sheetPx.copyOf()
            val lcx = 0.09954f * sw
            val lcy = 0.09900f * sh
            val lr = 0.03697f * sw
            val rInt = lr.roundToInt() + 1
            for (y in ((lcy - rInt).toInt())..((lcy + rInt).toInt())) {
                if (y !in 0 until sh) continue
                for (x in ((lcx - rInt).toInt())..((lcx + rInt).toInt())) {
                    if (x !in 0 until sw) continue
                    if (hypot(x - lcx, y - lcy) <= lr) {
                        out[y * sw + x] = 0xFF103F4E.toInt()
                    }
                }
            }
            return out
        }

        fun blurBox3(src: IntArray, w: Int, h: Int, passes: Int): IntArray {
            var cur = src.copyOf()
            repeat(passes) {
                val next = cur.copyOf()
                for (y in 1 until (h - 1)) {
                    val ro = y * w
                    for (x in 1 until (w - 1)) {
                        var sr = 0; var sg = 0; var sb = 0
                        for (dy in -1..1) for (dx in -1..1) {
                            val c = cur[(y + dy) * w + x + dx]
                            sr += (c ushr 16) and 0xFF; sg += (c ushr 8) and 0xFF; sb += c and 0xFF
                        }
                        next[ro + x] = (0xFF shl 24) or ((sr / 9) shl 16) or ((sg / 9) shl 8) or (sb / 9)
                    }
                }
                cur = next
            }
            return cur
        }

        // Base un-skewed Full-HD 100Q sheet + exact v1.9.27 default dark circular app logo inside brandRect
        val (rawS, swR, shR) = renderSyntheticSheet(
            spec = spec, rollDigitsStr = "46", setIndex = 1, answers = answers,
            skewX = 0f, skewY = 0f, rotate180 = false, shadowGradient = true,
            bubbleFillColor = 0xFF1D4ED8.toInt(), darkPrintMode = true,
            inkBleedBlur = true, fullHdRes = true, heavyBoldBDLetters = true,
            drawFiveRowDividers = true, paperLuminanceScale = 0.78f
        )
        val rawWithLogo = stampCanonicalAppLogoOnUnSkewedSheet(rawS, swR, shR)

        // Case A: Exact v1.9.27 sheet (logo properly inside header) at 62% camera distance on grey desk
        val deskA = stampFrameOnDesk(rawWithLogo, swR, shR, 1200, 1600, sheetWFrac = 0.62f, deskColor = 0xFF6B7280.toInt())
        val (prevA, pwA, phA) = downscaleNearest(deskA, 1200, 1600, 440)
        val cornersA = OmrVisionEngine.detectCornersOnly(prevA, pwA, phA, expectedHalfSheet = false)
        if (cornersA.size != 4) failures.add("CaseA(62%+canonicalLogo+dim+440p-NN): detectCornersOnly=${cornersA.size}")
        val resA = OmrVisionEngine.analyze(deskA, 1200, 1600, spec, produceWarpedImage = true)
        if (!resA.success) failures.add("CaseA analyze FAILED: ${resA.errorMessage}")
        else {
            val wrong = (1..100).count { resA.questionReads[it - 1].selectedOption != answers[it]!!.first() }
            if (wrong > 0 || resA.rollNumber != "46" || resA.detectedSetCode != "B") {
                failures.add("CaseA wrong=$wrong/100 roll=${resA.rollNumber} set=${resA.detectedSetCode}")
            }
        }

        // Case A2: Same sheet at 52% camera distance (holding phone higher to fit full A4!)
        val deskA2 = stampFrameOnDesk(rawWithLogo, swR, shR, 1200, 1600, sheetWFrac = 0.52f, deskColor = 0xFF6B7280.toInt())
        val (prevA2, pwA2, phA2) = downscaleNearest(deskA2, 1200, 1600, 440)
        val cornersA2 = OmrVisionEngine.detectCornersOnly(prevA2, pwA2, phA2, expectedHalfSheet = false)
        if (cornersA2.size != 4) failures.add("CaseA2(52%+canonicalLogo+dim+440p-NN): detectCornersOnly=${cornersA2.size}")
        val resA2 = OmrVisionEngine.analyze(deskA2, 1200, 1600, spec, produceWarpedImage = false)
        if (!resA2.success) failures.add("CaseA2 analyze FAILED: ${resA2.errorMessage}")
        else {
            val wrong = (1..100).count { resA2.questionReads[it - 1].selectedOption != answers[it]!!.first() }
            if (wrong > 0 || resA2.rollNumber != "46" || resA2.detectedSetCode != "B") {
                failures.add("CaseA2 wrong=$wrong/100 roll=${resA2.rollNumber} set=${resA2.detectedSetCode}")
            }
        }

        // Case B: Sheet at 72% width + 2x soft focus blur + dark desk + canonical app logo
        val deskB = blurBox3(stampFrameOnDesk(rawWithLogo, swR, shR, 1200, 1600, sheetWFrac = 0.72f, deskColor = 0xFF475569.toInt()), 1200, 1600, 2)
        val (prevB, pwB, phB) = downscaleNearest(deskB, 1200, 1600, 440)
        val cornersB = OmrVisionEngine.detectCornersOnly(prevB, pwB, phB, expectedHalfSheet = false)
        if (cornersB.size != 4) failures.add("CaseB(72%+blur2x+canonicalLogo+440p-NN): detectCornersOnly=${cornersB.size}")
        val resB = OmrVisionEngine.analyze(deskB, 1200, 1600, spec, produceWarpedImage = false)
        if (!resB.success) failures.add("CaseB analyze FAILED: ${resB.errorMessage}")
        else {
            val bad = (1..100).filter { resB.questionReads[it - 1].selectedOption != answers[it]!!.first() }
            if (bad.isNotEmpty() || resB.rollNumber != "46" || resB.detectedSetCode != "B") {
                val sample = bad.take(6).joinToString("; ") { q ->
                    val r = resB.questionReads[q - 1]
                    "Q$q(exp=${answers[q]!!.first()},got=${r.selectedOption},st=${r.state},m=${r.markedOptions},sc=${r.optionScores.map { "%.2f".format(it) }})"
                }
                failures.add("CaseB wrong=${bad.size}/100 roll=${resB.rollNumber} set=${resB.detectedSetCode} sample=[$sample]")
            }
        }

        // Case C: Glare-washed / lighter grey-blue ballpoint ink (#6E7F99) on dim paper + skew
        val (sC, swC, shC) = renderSyntheticSheet(
            spec = spec, rollDigitsStr = "46", setIndex = 1, answers = answers,
            skewX = 14f, skewY = 10f, rotate180 = false, shadowGradient = true,
            bubbleFillColor = 0xFF6E7F99.toInt(), darkPrintMode = true,
            inkBleedBlur = true, fullHdRes = true, heavyBoldBDLetters = true,
            drawFiveRowDividers = true, paperLuminanceScale = 0.80f
        )
        val resC = OmrVisionEngine.analyze(sC, swC, shC, spec, produceWarpedImage = false)
        if (!resC.success) failures.add("CaseC analyze FAILED: ${resC.errorMessage}")
        else {
            val wrong = (1..100).count { resC.questionReads[it - 1].selectedOption != answers[it]!!.first() }
            val empty = resC.questionReads.count { it.state == BubbleState.EMPTY }
            if (wrong > 0 || empty > 0) failures.add("CaseC wrong=$wrong/100 empty=$empty roll=${resC.rollNumber} set=${resC.detectedSetCode}")
        }

        // Case D: Full-frame 100Q sheet with 2% tight margin + dark desk + canonical app logo
        val deskD = stampFrameOnDesk(rawWithLogo, swR, shR, 1200, 1600, sheetWFrac = 0.96f, deskColor = 0xFF1F2937.toInt())
        val (prevD, pwD, phD) = downscaleNearest(deskD, 1200, 1600, 440)
        val cornersD = OmrVisionEngine.detectCornersOnly(prevD, pwD, phD, expectedHalfSheet = false)
        if (cornersD.size != 4) failures.add("CaseD(96%+darkDesk+canonicalLogo+440p-NN): detectCornersOnly=${cornersD.size}")
        val resD = OmrVisionEngine.analyze(deskD, 1200, 1600, spec, produceWarpedImage = false)
        if (!resD.success) failures.add("CaseD analyze FAILED: ${resD.errorMessage}")
        else {
            val wrong = (1..100).count { resD.questionReads[it - 1].selectedOption != answers[it]!!.first() }
            if (wrong > 0 || resD.rollNumber != "46" || resD.detectedSetCode != "B") {
                failures.add("CaseD wrong=$wrong/100 roll=${resD.rollNumber} set=${resD.detectedSetCode}")
            }
        }

        // Case E: v1.9.27 dark circular logo WITHOUT skew + dark blobs near TL (Roll/Name ink) + slight TL occlusion
        // Verifies analyze() never false-locks onto the dark app logo as TL corner!
        val deskE = stampFrameOnDesk(rawWithLogo, swR, shR, 1200, 1600, sheetWFrac = 0.65f, deskColor = 0xFF6B7280.toInt())
        val oxE = (1200 - (1200 * 0.65f).roundToInt()) / 2
        val oyE = (1600 - ((1200 * 0.65f) * shR / swR).roundToInt()) / 2
        val occludedE = deskE.copyOf()
        // Cover real TL square with skin/finger tone so ONLY the dark circular logo + 3 real corners remain!
        for (y in (oyE + 25)..(oyE + 60)) for (x in (oxE + 20)..(oxE + 60)) {
            if (y in 0 until 1600 && x in 0 until 1200) occludedE[y * 1200 + x] = 0xFFD9A98C.toInt()
        }
        val resE = OmrVisionEngine.analyze(occludedE, 1200, 1600, spec, produceWarpedImage = false)
        if (resE.success) failures.add("CaseE(occluded TL + dark logo): FALSE ACCEPT! roll=${resE.rollNumber} set=${resE.detectedSetCode} corners=${resE.detectedCornersNormalized.map { "(%.3f,%.3f)".format(it.x, it.y) }}")

        // Case F: Very dim indoor lighting (0.52 luminance scale) + 100Q canonical logo
        val (dimRaw, dwR, dhR) = renderSyntheticSheet(
            spec = spec, rollDigitsStr = "46", setIndex = 1, answers = answers,
            skewX = 0f, skewY = 0f, rotate180 = false, shadowGradient = true,
            bubbleFillColor = 0xFF1D4ED8.toInt(), darkPrintMode = true,
            inkBleedBlur = true, fullHdRes = true, heavyBoldBDLetters = true,
            drawFiveRowDividers = true, paperLuminanceScale = 0.52f
        )
        val dimDesk = stampFrameOnDesk(stampCanonicalAppLogoOnUnSkewedSheet(dimRaw, dwR, dhR), dwR, dhR, 1200, 1600, sheetWFrac = 0.68f, deskColor = 0xFF475569.toInt())
        val (prevF, pwF, phF) = downscaleNearest(dimDesk, 1200, 1600, 440)
        val cornersF = OmrVisionEngine.detectCornersOnly(prevF, pwF, phF, expectedHalfSheet = false)
        if (cornersF.size != 4) failures.add("CaseF(dim0.52+68%+logo+440p-NN): detectCornersOnly=${cornersF.size}")
        val resF = OmrVisionEngine.analyze(dimDesk, 1200, 1600, spec, produceWarpedImage = false)
        if (!resF.success) failures.add("CaseF analyze FAILED: ${resF.errorMessage}")
        else {
            val wrong = (1..100).count { resF.questionReads[it - 1].selectedOption != answers[it]!!.first() }
            if (wrong > 0 || resF.rollNumber != "46" || resF.detectedSetCode != "B") {
                failures.add("CaseF wrong=$wrong/100 roll=${resF.rollNumber} set=${resF.detectedSetCode}")
            }
        }

        // Case G: Realistic 100Q sheet where student only marked 20 bubbles lightly in blue, with 80 blank, at 68% width + blur2x
        val answersG = (1..100).associateWith { q -> if (q <= 20) listOf((q + 1) % 4) else emptyList() }
        val (rawG, gwR, ghR) = renderSyntheticSheet(
            spec = spec, rollDigitsStr = "46", setIndex = 1, answers = answersG,
            skewX = 0f, skewY = 0f, rotate180 = false, shadowGradient = true,
            bubbleFillColor = 0xFF3B82F6.toInt(), darkPrintMode = true,
            inkBleedBlur = true, fullHdRes = true, heavyBoldBDLetters = true,
            drawFiveRowDividers = true, paperLuminanceScale = 0.72f
        )
        val deskG = blurBox3(stampFrameOnDesk(stampCanonicalAppLogoOnUnSkewedSheet(rawG, gwR, ghR), gwR, ghR, 1200, 1600, sheetWFrac = 0.68f, deskColor = 0xFF6B7280.toInt()), 1200, 1600, 1)
        val (prevG, pwG, phG) = downscaleNearest(deskG, 1200, 1600, 440)
        val cornersG = OmrVisionEngine.detectCornersOnly(prevG, pwG, phG, expectedHalfSheet = false)
        if (cornersG.size != 4) failures.add("CaseG(blue3B82F6+blur+logo+440p-NN): detectCornersOnly=${cornersG.size}")
        val resG = OmrVisionEngine.analyze(deskG, 1200, 1600, spec, produceWarpedImage = false)
        if (!resG.success) failures.add("CaseG analyze FAILED: ${resG.errorMessage}")
        else {
            val bad = (1..100).filter {
                val exp = answersG[it]!!.firstOrNull()
                resG.questionReads[it - 1].selectedOption != exp
            }
            if (bad.isNotEmpty() || resG.rollNumber != "46" || resG.detectedSetCode != "B") {
                val sample = bad.take(6).joinToString("; ") { q ->
                    val r = resG.questionReads[q - 1]
                    "Q$q(exp=${answersG[q]!!.firstOrNull()},got=${r.selectedOption},st=${r.state},m=${r.markedOptions},sc=${r.optionScores.map { "%.2f".format(it) }})"
                }
                failures.add("CaseG wrong=${bad.size}/100 roll=${resG.rollNumber} set=${resG.detectedSetCode} sample=[$sample]")
            }
        }

        // Case H: Blurred 100Q sheet with an intentional partial double-mark on Q15 (A filled + B half-filled)
        // Must NOT hide the real double-mark while suppressing blurred bold printed 'B'/'D' glyphs on all other rows!
        val answersH = (1..100).associateWith { listOf((it * 3 + 1) % 4) }
        val (rawH, hwR, hhR) = renderSyntheticSheet(
            spec = spec, rollDigitsStr = "46", setIndex = 1, answers = answersH,
            skewX = 0f, skewY = 0f, rotate180 = false, shadowGradient = true,
            bubbleFillColor = 0xFF1D4ED8.toInt(), darkPrintMode = true,
            inkBleedBlur = true, fullHdRes = true, heavyBoldBDLetters = true,
            drawFiveRowDividers = true, paperLuminanceScale = 0.78f,
            partialExtraMarks = mapOf(15 to 1) // Q15: C=2 filled by (15*3+1)%4=2 + partial B=1
        )
        val deskH = blurBox3(stampFrameOnDesk(stampCanonicalAppLogoOnUnSkewedSheet(rawH, hwR, hhR), hwR, hhR, 1200, 1600, sheetWFrac = 0.72f, deskColor = 0xFF475569.toInt()), 1200, 1600, 2)
        val resH = OmrVisionEngine.analyze(deskH, 1200, 1600, spec, produceWarpedImage = false)
        if (!resH.success) failures.add("CaseH analyze FAILED: ${resH.errorMessage}")
        else {
            val q15 = resH.questionReads[14]
            if (q15.state != BubbleState.MULTI || !q15.markedOptions.containsAll(listOf(1, 2))) {
                failures.add("CaseH Q15 partial double-mark missed! state=${q15.state} marked=${q15.markedOptions} sc=${q15.optionScores.map { "%.2f".format(it) }}")
            }
            val badOther = (1..100).filter { it != 15 && resH.questionReads[it - 1].selectedOption != answersH[it]!!.first() }
            if (badOther.isNotEmpty()) {
                failures.add("CaseH other wrong=${badOther.size}/99")
            }
        }

        assertTrue("100Q regression failures:\n${failures.joinToString("\n")}", failures.isEmpty())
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
        shiftGridYNorm: Float = 0f,
        darkPrintMode: Boolean = false,
        inkBleedBlur: Boolean = false,
        middlePaperBowXNorm: Float = 0f,
        fullHdRes: Boolean = false,
        heavyBoldBDLetters: Boolean = false,
        drawFiveRowDividers: Boolean = false,
        upperBowYNorm: Float = 0f,
        paperLuminanceScale: Float = 1.0f
    ): Triple<IntArray, Int, Int> {
        val layout = OmrTemplateGeometry.computeLayout(spec)
        val w = when {
            fullHdRes && layout.isHalfSheet -> 1600
            fullHdRes -> 1414
            layout.isHalfSheet -> 900
            darkPrintMode && spec.questionCount > 150 -> 1132 // Realistic 1600px phone photo for dense 200Q sheet
            else -> 850
        }
        val h = when {
            fullHdRes && layout.isHalfSheet -> 1132
            fullHdRes -> 2000
            layout.isHalfSheet -> 637
            darkPrintMode && spec.questionCount > 150 -> 1600
            else -> 1203
        }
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
            val stroke = (r * 0.16f).coerceIn(0.85f, 1.30f)
            val rInt = r.roundToInt() + 2
            for (y in ((cy - rInt).toInt())..((cy + rInt).toInt())) {
                if (y !in 0 until h) continue
                for (x in ((cx - rInt).toInt())..((cx + rInt).toInt())) {
                    if (x !in 0 until w) continue
                    val d = hypot(x - cx, y - cy)
                    if (d >= r - stroke && d <= r + 0.5f) {
                        sheet[y * w + x] = color
                    }
                }
            }
        }

        fun fillBox(x0: Int, y0: Int, x1: Int, y1: Int, color: Int) {
            for (y in y0..y1) {
                if (y !in 0 until h) continue
                for (x in x0..x1) {
                    if (x !in 0 until w) continue
                    sheet[y * w + x] = color
                }
            }
        }

        // Draw crisp 5x7 bold bitmap glyph centered at (cxNorm, cyNorm) inside [0..0.41r]
        fun drawBitmapGlyph(cxNorm: Float, cyNorm: Float, rNorm: Float, ch: Char, color: Int) {
            val rows = when (ch) {
                'A' -> arrayOf("01110", "11011", "11011", "11111", "11011", "11011", "11011")
                'B' -> arrayOf("11110", "11011", "11011", "11110", "11011", "11011", "11110")
                'C' -> arrayOf("01111", "11000", "11000", "11000", "11000", "11000", "01111")
                'D' -> arrayOf("11110", "11011", "11011", "11011", "11011", "11011", "11110")
                'E' -> arrayOf("11111", "11000", "11000", "11110", "11000", "11000", "11111")
                '0' -> arrayOf("01110", "11011", "11011", "11011", "11011", "11011", "01110")
                '8' -> arrayOf("01110", "11011", "11011", "01110", "11011", "11011", "01110")
                else -> arrayOf("01110", "11011", "11011", "01110", "11011", "11011", "01110")
            }
            val cx = cxNorm * w
            val cy = cyNorm * h
            val rPx = rNorm * w
            val gh = rPx * 0.64f
            val gw = rPx * 0.50f
            val gx0 = cx - gw * 0.5f
            val gy0 = cy - gh * 0.5f
            val xStart = (gx0 - 1).toInt().coerceIn(0, w - 1)
            val xEnd = (gx0 + gw + 1).toInt().coerceIn(0, w - 1)
            val yStart = (gy0 - 1).toInt().coerceIn(0, h - 1)
            val yEnd = (gy0 + gh + 1).toInt().coerceIn(0, h - 1)
            for (y in yStart..yEnd) {
                val ry = kotlin.math.floor(((y - gy0) / gh * 7f).toDouble()).toInt()
                if (ry !in 0 until 7) continue
                val rowStr = rows[ry]
                for (x in xStart..xEnd) {
                    val rx = kotlin.math.floor(((x - gx0) / gw * 5f).toDouble()).toInt()
                    if (rx in 0 until 5 && rowStr[rx] == '1') {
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

        if (darkPrintMode) {
            // Thick black outer L-brackets, dark MARKS / header bars near corners, and grid borders
            val fL = ((if (layout.isHalfSheet) 0.008f else 0.012f) * w).roundToInt()
            val fT = ((if (layout.isHalfSheet) 0.014f else 0.010f) * h).roundToInt()
            val fR = ((if (layout.isHalfSheet) 0.992f else 0.988f) * w).roundToInt()
            val fB = ((if (layout.isHalfSheet) 0.986f else 0.990f) * h).roundToInt()
            val arm = (0.068f * w).roundToInt()
            val thick = ((if (layout.isHalfSheet) 3.4f else 4.0f) * (w / 595f)).roundToInt()
            fillBox(fL, fT, fL + arm, fT + thick, 0xFF000000.toInt())
            fillBox(fL, fT, fL + thick, fT + arm, 0xFF000000.toInt())
            fillBox(fR - arm, fT, fR, fT + thick, 0xFF000000.toInt())
            fillBox(fR - thick, fT, fR, fT + arm, 0xFF000000.toInt())
            fillBox(fR - arm, fB - thick, fR, fB, 0xFF000000.toInt())
            fillBox(fR - thick, fB - arm, fR, fB, 0xFF000000.toInt())
            fillBox(fL, fB - thick, fL + arm, fB, 0xFF000000.toInt())
            fillBox(fL, fB - arm, fL + thick, fB, 0xFF000000.toInt())

            // Dark MARKS box right next to TR corner fiducial (tests quiet-zone safety on Half-A4!)
            val hdrTop = ((if (layout.isHalfSheet) 0.054f else 0.062f) * h).roundToInt()
            val hdrRight = ((if (layout.isHalfSheet) 0.932f else 0.945f) * w).roundToInt()
            val marksBarH = ((if (layout.isHalfSheet) 10.5f else 13f) * (h / (if (layout.isHalfSheet) 421f else 842f))).roundToInt()
            val marksW = ((if (layout.isHalfSheet) 48f else 56f) * (w / 595f)).roundToInt()
            fillBox(hdrRight - marksW, hdrTop, hdrRight, hdrTop + marksBarH, 0xFF0B3D78.toInt())
        }

        val ringColor = if (darkPrintMode) 0xFF000000.toInt() else 0xFF205040.toInt()

        // Roll number bubbles
        layout.rollColumns.forEachIndexed { colIdx, colSlots ->
            val targetDigit = rollDigitsStr.getOrNull(colIdx)?.digitToIntOrNull() ?: -1
            colSlots.forEachIndexed { digit, slot ->
                drawCircleRing(slot.cx, slot.cy, slot.radius, ringColor)
                if (darkPrintMode && digit != targetDigit) {
                    drawBitmapGlyph(slot.cx, slot.cy, slot.radius, if (digit == 0) '0' else '8', 0xFF000000.toInt())
                }
                if (digit == targetDigit) {
                    drawCircleFilled(slot.cx, slot.cy, slot.radius * 0.85f, bubbleFillColor)
                }
            }
        }

        // Set bubbles
        layout.setBubbles.forEachIndexed { idx, slot ->
            drawCircleRing(slot.cx, slot.cy, slot.radius, ringColor)
            if (darkPrintMode && idx != setIndex) {
                drawBitmapGlyph(slot.cx, slot.cy, slot.radius, ('A' + (idx % 5)), 0xFF000000.toInt())
            }
            if (idx == setIndex) {
                drawCircleFilled(slot.cx, slot.cy, slot.radius * 0.85f, bubbleFillColor)
            }
        }

        // Question bubbles
        layout.questionRows.forEach { row ->
            val marked = answers[row.questionNumber].orEmpty()
            val extraPartial = partialExtraMarks[row.questionNumber]
            val rowInCol = (row.questionNumber - 1) % layout.rowsPerColumn
            val colFrac = rowInCol.toFloat() / (layout.rowsPerColumn - 1).coerceAtLeast(1)
            val bowX = if (middlePaperBowXNorm != 0f) {
                middlePaperBowXNorm * kotlin.math.sin(colFrac * kotlin.math.PI).toFloat()
            } else 0f
            val bowY = if (upperBowYNorm != 0f) {
                // Realistic upper-grid paper curl tapering cleanly toward bottom anchor rows
                upperBowYNorm * ((1f - colFrac) * (1f - colFrac))
            } else 0f
            row.bubbles.forEachIndexed { optIdx, rawSlot ->
                val slot = rawSlot.copy(cx = rawSlot.cx + shiftGridXNorm + bowX, cy = rawSlot.cy + shiftGridYNorm + bowY)
                drawCircleRing(slot.cx, slot.cy, slot.radius, ringColor)
                if ((darkPrintMode || heavyBoldBDLetters) && optIdx !in marked) {
                    drawBitmapGlyph(slot.cx, slot.cy, slot.radius, ('A' + optIdx), 0xFF000000.toInt())
                }
                if ((simulatedPrintedLetters || heavyBoldBDLetters) && optIdx !in marked) {
                    // Simulate asymmetric bold Roboto B/D ink extending slightly into inner moat on empty bubbles
                    val glyphFrac = when (optIdx) {
                        1 -> if (heavyBoldBDLetters) 0.44f else 0.36f // Heavy B
                        3 -> if (heavyBoldBDLetters) 0.43f else 0.34f // Heavy D
                        0 -> if (heavyBoldBDLetters) 0.31f else 0.26f // A
                        else -> if (heavyBoldBDLetters) 0.26f else 0.20f // C/E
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
            if (drawFiveRowDividers && rowInCol % 5 == 4 && rowInCol + 1 < layout.rowsPerColumn && row.questionNumber < spec.questionCount) {
                val nextRow = layout.questionRows.getOrNull(row.questionNumber)
                if (nextRow != null) {
                    val nextColFrac = ((nextRow.questionNumber - 1) % layout.rowsPerColumn).toFloat() / (layout.rowsPerColumn - 1).coerceAtLeast(1)
                    val nextBowY = if (upperBowYNorm != 0f) upperBowYNorm * ((1f - nextColFrac) * (1f - nextColFrac)) else 0f
                    val cyCur = (row.bubbles.first().cy + shiftGridYNorm + bowY) * h
                    val cyNext = (nextRow.bubbles.first().cy + shiftGridYNorm + nextBowY) * h
                    val divY = ((cyCur + cyNext) * 0.5f).roundToInt()
                    val colIdx = (row.questionNumber - 1) / layout.rowsPerColumn
                    val gridStartX = if (layout.isHalfSheet) 0.363f else 0.055f
                    val gridColW = ((if (layout.isHalfSheet) 0.930f else 0.945f) - gridStartX) / layout.columnCount
                    val x0 = ((gridStartX + colIdx * gridColW) * w + 4).roundToInt()
                    val x1 = ((gridStartX + (colIdx + 1) * gridColW) * w - 4).roundToInt()
                    fillBox(x0, divY - 1, x1, divY, 0xFF475569.toInt())
                }
            }
        }

        // Simulate real printer ink bleed + optical softness (3x3 box blur weighted)
        if (inkBleedBlur) {
            val blurred = sheet.copyOf()
            for (y in 1 until (h - 1)) {
                val rOff = y * w
                for (x in 1 until (w - 1)) {
                    var sr = 0; var sg = 0; var sb = 0
                    for (dy in -1..1) {
                        val rowB = (y + dy) * w
                        for (dx in -1..1) {
                            val wt = if (dx == 0 && dy == 0) 4 else 1
                            val c = sheet[rowB + x + dx]
                            sr += ((c ushr 16) and 0xFF) * wt
                            sg += ((c ushr 8) and 0xFF) * wt
                            sb += (c and 0xFF) * wt
                        }
                    }
                    blurred[rOff + x] = (0xFF shl 24) or ((sr / 12) shl 16) or ((sg / 12) shl 8) or (sb / 12)
                }
            }
            System.arraycopy(blurred, 0, sheet, 0, sheet.size)
        }

        // Optional shadow gradient + indoor paper dimming to test adaptive paper baseline invariance
        if (shadowGradient || paperLuminanceScale < 0.99f) {
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val shade = (if (shadowGradient) 1f - (x.toFloat() / w) * 0.25f - (y.toFloat() / h) * 0.15f else 1f) * paperLuminanceScale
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
