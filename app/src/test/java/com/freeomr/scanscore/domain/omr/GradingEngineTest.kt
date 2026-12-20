package com.freeomr.scanscore.domain.omr

import com.freeomr.scanscore.data.local.AnswerKeyDraftStore
import com.freeomr.scanscore.data.local.JsonCodec
import com.freeomr.scanscore.domain.model.CancelMode
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.ExamSection
import com.freeomr.scanscore.domain.model.MarkingScheme
import com.freeomr.scanscore.domain.model.QuestionEvalStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class GradingEngineTest {

    @Test
    fun `grades fractional negative marks and Option E unattempted rule`() {
        val exam = ExamConfig(
            title = "PSC Mock",
            subject = "GS",
            questionCount = 5,
            optionCount = 5,
            markingScheme = MarkingScheme(
                positiveMarks = 1.0,
                negativeMarks = 0.25,
                optionEUnattemptedRule = true
            )
        )
        val key = mapOf(1 to 0, 2 to 1, 3 to 2, 4 to 3, 5 to 0)
        val marked = mapOf(
            1 to listOf(0),       // Correct (+1.0)
            2 to listOf(2),       // Wrong (-0.25)
            3 to listOf(4),       // Option E = Unattempted (0.0)
            4 to listOf(0, 3),    // Multi-mark = Wrong (-0.25)
            5 to emptyList()      // Blank = Skipped (0.0)
        )

        val result = GradingEngine.grade(exam, key, marked)
        assertEquals(0.5, result.totalScore, 0.001)
        assertEquals(5.0, result.maxScore, 0.001)
        assertEquals(1, result.correctCount)
        assertEquals(2, result.wrongCount)
        assertEquals(2, result.skippedCount)
        assertEquals(QuestionEvalStatus.UNATTEMPTED_E, result.evaluations[2].status)
    }

    @Test
    fun `handles section marks and defective question cancellation`() {
        val exam = ExamConfig(
            title = "Mini NEET",
            subject = "Science",
            questionCount = 4,
            sections = listOf(
                ExamSection("Physics", 1, 2, positiveMarks = 4.0, negativeMarks = 1.0),
                ExamSection("Biology", 3, 4, positiveMarks = 4.0, negativeMarks = 1.0)
            ),
            cancelledQuestions = mapOf(2 to CancelMode.GIVE_TO_ALL)
        )
        val key = mapOf(1 to 0, 2 to 1, 3 to 2, 4 to 3)
        val marked = mapOf(
            1 to listOf(0), // +4
            2 to listOf(3), // wrong answer, but Q2 cancelled GIVE_TO_ALL -> +4
            3 to listOf(0), // -1
            4 to emptyList() // 0
        )

        val result = GradingEngine.grade(exam, key, marked)
        assertEquals(7.0, result.totalScore, 0.001)
        assertEquals(1, result.cancelledAwardedCount)
        assertEquals(2, result.sectionScores.size)
        assertEquals(8.0, result.sectionScores[0].score, 0.001)
        assertEquals(-1.0, result.sectionScores[1].score, 0.001)
    }

    @Test
    fun `computes class analysis median and item diagnostics`() {
        val exam = ExamConfig(title = "Quiz", subject = "Math", questionCount = 2)
        val key = mapOf(1 to 0, 2 to 1)
        val r1 = GradingEngine.grade(exam, key, mapOf(1 to listOf(0), 2 to listOf(1))) to key // 2
        val r2 = GradingEngine.grade(exam, key, mapOf(1 to listOf(0), 2 to listOf(0))) to key // 1
        val r3 = GradingEngine.grade(exam, key, mapOf(1 to listOf(1), 2 to listOf(0))) to key // 0

        val summary = GradingEngine.computeClassAnalysis(exam, listOf(r1, r2, r3))
        assertEquals(3, summary.totalGraded)
        assertEquals(1.0, summary.averageScore, 0.001)
        assertEquals(1.0, summary.medianScore, 0.001)
        assertEquals(2.0, summary.highestScore, 0.001)
        assertEquals(0.0, summary.lowestScore, 0.001)
    }

    @Test
    fun `streams class analysis for 10000 students cleanly in bounded memory`() {
        val exam = ExamConfig(
            title = "Mega Mock Test",
            subject = "Physics",
            questionCount = 50,
            optionCount = 4,
            passPercentage = 40.0,
            markingScheme = MarkingScheme(positiveMarks = 1.0, negativeMarks = 0.25)
        )
        val key = (1..50).associateWith { it % 4 }
        val topics = (1..50).associateWith { if (it <= 25) "Mechanics" else "Optics" }
        val keysBySet = mapOf("A" to (key to topics))

        val highAns = (1..50).associateWith { listOf(it % 4) } // 50.0 marks (pass)
        val zeroAns = (1..50).associateWith { emptyList<Int>() } // 0.0 marks (fail)
        val batch = ArrayList<GradingEngine.StreamingScanInput>(10_000)
        for (i in 0 until 10_000) {
            batch.add(
                GradingEngine.StreamingScanInput(
                    detectedSetCode = "A",
                    markedAnswers = if (i % 2 == 0) highAns else zeroAns
                )
            )
        }

        val summary = GradingEngine.computeClassAnalysisStreaming(exam, batch, keysBySet)
        assertEquals(10_000, summary.totalGraded)
        assertEquals(5_000, summary.passCount)
        assertEquals(50.0, summary.passRatePercent, 0.01)
        assertEquals(25.0, summary.averageScore, 0.01)
        assertEquals(25.0, summary.medianScore, 0.01)
        assertEquals(50.0, summary.highestScore, 0.01)
        assertEquals(0.0, summary.lowestScore, 0.01)
        assertEquals(50, summary.itemDiagnostics.size)
        assertEquals(2, summary.topicMastery.size)
    }

    @Test
    fun `per-set GIVE_TO_ALL bonus only awards marks to the defective set`() {
        val exam = ExamConfig(
            title = "4-Set Test",
            subject = "Science",
            questionCount = 4,
            setCount = 4,
            markingScheme = MarkingScheme(positiveMarks = 2.0, negativeMarks = 0.5),
            cancelledQuestionsBySet = mapOf(
                "B" to mapOf(2 to CancelMode.GIVE_TO_ALL)
            )
        )
        val key = mapOf(1 to 0, 2 to 1, 3 to 2, 4 to 3)
        // Student marks Q2 WRONG (option 3 instead of 1); Q1, Q3, Q4 correct
        val marked = mapOf(1 to listOf(0), 2 to listOf(3), 3 to listOf(2), 4 to listOf(3))

        val resA = GradingEngine.grade(exam, key, marked, setCode = "A")
        val resB = GradingEngine.grade(exam, key, marked, setCode = "B")
        val resC = GradingEngine.grade(exam, key, marked, setCode = "C")
        val resD = GradingEngine.grade(exam, key, marked, setCode = "D")

        assertEquals(5.5, resA.totalScore, 0.001)
        assertEquals(0, resA.cancelledAwardedCount)
        assertEquals(QuestionEvalStatus.WRONG, resA.evaluations[1].status)

        assertEquals(8.0, resB.totalScore, 0.001)
        assertEquals(1, resB.cancelledAwardedCount)
        assertEquals(QuestionEvalStatus.CANCELLED_AWARDED, resB.evaluations[1].status)

        assertEquals(5.5, resC.totalScore, 0.001)
        assertEquals(0, resC.cancelledAwardedCount)
        assertEquals(5.5, resD.totalScore, 0.001)
        assertEquals(0, resD.cancelledAwardedCount)
    }

    @Test
    fun `per-set REDISTRIBUTE and streaming analytics isolate bonus marks per set`() {
        val exam = ExamConfig(
            title = "4-Set Redistribute",
            subject = "Math",
            questionCount = 4,
            setCount = 4,
            markingScheme = MarkingScheme(positiveMarks = 1.0, negativeMarks = 0.0),
            cancelledQuestionsBySet = mapOf(
                "B" to mapOf(4 to CancelMode.REDISTRIBUTE)
            )
        )
        val key = mapOf(1 to 0, 2 to 0, 3 to 0, 4 to 0)
        // 3 correct (Q1-Q3), Q4 wrong -> Set A = 3.0; Set B redistributes Q4 (+1/3 each to Q1-Q3) = 4.0
        val marked = mapOf(1 to listOf(0), 2 to listOf(0), 3 to listOf(0), 4 to listOf(1))

        val resA = GradingEngine.grade(exam, key, marked, setCode = "A")
        val resB = GradingEngine.grade(exam, key, marked, setCode = "B")
        assertEquals(3.0, resA.totalScore, 0.001)
        assertEquals(4.0, resB.totalScore, 0.001)

        val keysBySet = mapOf(
            "A" to (key to emptyMap<Int, String>()),
            "B" to (key to emptyMap<Int, String>())
        )
        val summary = GradingEngine.computeClassAnalysisStreaming(
            exam = exam,
            scans = listOf(
                GradingEngine.StreamingScanInput(detectedSetCode = "A", markedAnswers = marked),
                GradingEngine.StreamingScanInput(detectedSetCode = "B", markedAnswers = marked)
            ),
            keysBySet = keysBySet
        )
        assertEquals(3.5, summary.averageScore, 0.001)
        assertEquals(4.0, summary.highestScore, 0.001)
        assertEquals(3.0, summary.lowestScore, 0.001)
        assertEquals(true, summary.itemDiagnostics[3].isCancelled)
        assertEquals(false, summary.itemDiagnostics[0].isCancelled)
    }

    @Test
    fun `JsonCodec preserves legacy flat cancelled JSON and round-trips per-set bonus rules`() {
        val legacyJson = """{"2":"GIVE_TO_ALL","5":"REDISTRIBUTE"}"""
        val (legacyGlobal, legacySets) = JsonCodec.fromCancelledConfigJson(legacyJson)
        assertEquals(mapOf(2 to CancelMode.GIVE_TO_ALL, 5 to CancelMode.REDISTRIBUTE), legacyGlobal)
        assertEquals(emptyMap<String, Map<Int, CancelMode>>(), legacySets)

        val encoded = JsonCodec.toCancelledConfigJson(
            globalMap = mapOf(1 to CancelMode.GIVE_TO_ALL),
            bySetMap = mapOf(
                "b" to mapOf(12 to CancelMode.GIVE_TO_ALL),
                "D" to mapOf(7 to CancelMode.REDISTRIBUTE)
            )
        )
        val (decodedGlobal, decodedSets) = JsonCodec.fromCancelledConfigJson(encoded)
        assertEquals(mapOf(1 to CancelMode.GIVE_TO_ALL), decodedGlobal)
        assertEquals(
            mapOf(
                "B" to mapOf(12 to CancelMode.GIVE_TO_ALL),
                "D" to mapOf(7 to CancelMode.REDISTRIBUTE)
            ),
            decodedSets
        )
    }

    @Test
    fun `AnswerKeyDraftStore encodes and decodes unsaved answers and topic tags cleanly`() {
        val raw = AnswerKeyDraftStore.encodeDraftJson(
            answers = mapOf(1 to 0, 15 to 2, 50 to 3),
            topicTags = mapOf(1 to "Optics", 15 to "   ", 50 to "Mechanics"),
            updatedAt = 123456L
        )
        val decoded = AnswerKeyDraftStore.decodeDraftJson(raw)
        assertEquals(mapOf(1 to 0, 15 to 2, 50 to 3), decoded?.answers)
        assertEquals(mapOf(1 to "Optics", 50 to "Mechanics"), decoded?.topicTags)
        assertEquals(123456L, decoded?.updatedAt)
        assertEquals(null, AnswerKeyDraftStore.decodeDraftJson("{broken"))
    }
}
