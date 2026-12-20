package com.freeomr.scanscore.domain.omr

import com.freeomr.scanscore.domain.model.CancelMode
import com.freeomr.scanscore.domain.model.ClassAnalysisSummary
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.ExamSection
import com.freeomr.scanscore.domain.model.GradedResult
import com.freeomr.scanscore.domain.model.QuestionEvalStatus
import com.freeomr.scanscore.domain.model.QuestionEvaluation
import com.freeomr.scanscore.domain.model.QuestionItemDiagnostic
import com.freeomr.scanscore.domain.model.SectionScore
import com.freeomr.scanscore.domain.model.TopicScore
import kotlin.math.roundToInt

/**
 * Pure Kotlin deterministic OMR grading & analytics engine.
 * Supports fractional negative marking, Option E unattempted rules,
 * multi-section marking (NEET/JEE), defective question cancellation,
 * topic mastery breakdown, and class item diagnostics.
 */
object GradingEngine {

    fun grade(
        exam: ExamConfig,
        answerKey: Map<Int, Int>,
        markedAnswers: Map<Int, List<Int>>,
        topicTags: Map<Int, String> = emptyMap(),
        setCode: String? = null
    ): GradedResult {
        val activeCancelled = if (setCode != null) exam.cancelledQuestionsForSet(setCode) else exam.cancelledQuestions
        val scheme = exam.markingScheme
        val sections = exam.sections.ifEmpty {
            listOf(
                ExamSection(
                    name = exam.subject.ifBlank { "General" },
                    startQuestion = 1,
                    endQuestion = exam.questionCount,
                    positiveMarks = scheme.positiveMarks,
                    negativeMarks = scheme.negativeMarks,
                    subjectTag = exam.subject
                )
            )
        }

        fun sectionFor(qNum: Int): ExamSection {
            return sections.firstOrNull { qNum in it.startQuestion..it.endQuestion }
                ?: sections.first()
        }

        // Compute base max marks & redistributed bonus per valid question if REDISTRIBUTE cancellations exist
        val questionPosMarks = DoubleArray(exam.questionCount + 1)
        val questionNegMarks = DoubleArray(exam.questionCount + 1)
        var baseTotalMax = 0.0
        var cancelledRedistributePool = 0.0
        var activeNonCancelledCount = 0

        for (q in 1..exam.questionCount) {
            val sec = sectionFor(q)
            val pos = sec.positiveMarks ?: scheme.positiveMarks
            val neg = sec.negativeMarks ?: scheme.negativeMarks
            questionPosMarks[q] = pos
            questionNegMarks[q] = neg
            baseTotalMax += pos
            val cancelMode = activeCancelled[q]
            if (cancelMode == CancelMode.REDISTRIBUTE) {
                cancelledRedistributePool += pos
            } else if (cancelMode == null) {
                activeNonCancelledCount++
            }
        }

        val bonusPerActiveQuestion = if (cancelledRedistributePool > 0.0 && activeNonCancelledCount > 0) {
            cancelledRedistributePool / activeNonCancelledCount
        } else 0.0

        val evaluations = ArrayList<QuestionEvaluation>(exam.questionCount)
        var totalScore = 0.0
        var correctCount = 0
        var wrongCount = 0
        var skippedCount = 0
        var multiCount = 0
        var cancelledAwarded = 0

        for (q in 1..exam.questionCount) {
            val sec = sectionFor(q)
            val topic = topicTags[q]?.ifBlank { sec.subjectTag.ifBlank { sec.name } }
                ?: sec.subjectTag.ifBlank { sec.name }
            val marked = markedAnswers[q] ?: emptyList()
            val correctOpt = answerKey[q]
            val cancelMode = activeCancelled[q]
            val effectivePos = questionPosMarks[q] + bonusPerActiveQuestion
            val neg = questionNegMarks[q]

            val status: QuestionEvalStatus
            val marks: Double

            when {
                cancelMode == CancelMode.GIVE_TO_ALL -> {
                    status = QuestionEvalStatus.CANCELLED_AWARDED
                    marks = questionPosMarks[q]
                    cancelledAwarded++
                }
                cancelMode == CancelMode.REDISTRIBUTE -> {
                    status = QuestionEvalStatus.CANCELLED_AWARDED
                    marks = 0.0
                    cancelledAwarded++
                }
                marked.isEmpty() -> {
                    status = QuestionEvalStatus.SKIPPED
                    marks = scheme.unattemptedMarks
                    skippedCount++
                }
                marked.size > 1 -> {
                    status = QuestionEvalStatus.MULTI_MARKED
                    marks = if (scheme.multiMarkCountsAsWrong) -neg else 0.0
                    multiCount++
                    if (scheme.multiMarkCountsAsWrong) wrongCount++
                }
                exam.optionCount == 5 && scheme.optionEUnattemptedRule && marked[0] == 4 -> {
                    status = QuestionEvalStatus.UNATTEMPTED_E
                    marks = scheme.unattemptedMarks
                    skippedCount++
                }
                correctOpt == null -> {
                    status = QuestionEvalStatus.SKIPPED
                    marks = 0.0
                    skippedCount++
                }
                marked[0] == correctOpt -> {
                    status = QuestionEvalStatus.CORRECT
                    marks = effectivePos
                    correctCount++
                }
                else -> {
                    status = QuestionEvalStatus.WRONG
                    marks = -neg
                    wrongCount++
                }
            }

            totalScore += marks
            evaluations.add(
                QuestionEvaluation(
                    questionNumber = q,
                    markedOptions = marked,
                    correctOption = correctOpt,
                    status = status,
                    marksAwarded = marks,
                    sectionName = sec.name,
                    topicTag = topic
                )
            )
        }

        val maxScore = baseTotalMax.coerceAtLeast(0.0)
        val percentage = if (maxScore > 0.0) ((totalScore / maxScore) * 100.0).coerceIn(-100.0, 100.0) else 0.0

        val sectionScores = sections.map { sec ->
            val secEvals = evaluations.filter { it.questionNumber in sec.startQuestion..sec.endQuestion }
            val secPos = sec.positiveMarks ?: scheme.positiveMarks
            val secMax = secEvals.size * secPos
            SectionScore(
                sectionName = sec.name,
                totalQuestions = secEvals.size,
                correct = secEvals.count { it.status == QuestionEvalStatus.CORRECT },
                wrong = secEvals.count { it.status == QuestionEvalStatus.WRONG || it.status == QuestionEvalStatus.MULTI_MARKED },
                skipped = secEvals.count { it.status == QuestionEvalStatus.SKIPPED || it.status == QuestionEvalStatus.UNATTEMPTED_E },
                score = secEvals.sumOf { it.marksAwarded },
                maxScore = secMax
            )
        }

        val topicScores = evaluations
            .groupBy { it.topicTag }
            .map { (topic, list) ->
                val corr = list.count { it.status == QuestionEvalStatus.CORRECT }
                val wrg = list.count { it.status == QuestionEvalStatus.WRONG || it.status == QuestionEvalStatus.MULTI_MARKED }
                val skp = list.count { it.status == QuestionEvalStatus.SKIPPED || it.status == QuestionEvalStatus.UNATTEMPTED_E }
                val acc = if (list.isNotEmpty()) (corr.toDouble() / list.size) * 100.0 else 0.0
                TopicScore(
                    topic = topic,
                    totalQuestions = list.size,
                    correct = corr,
                    wrong = wrg,
                    skipped = skp,
                    accuracyPercent = acc
                )
            }
            .sortedByDescending { it.totalQuestions }

        return GradedResult(
            totalScore = roundScore(totalScore),
            maxScore = roundScore(maxScore),
            percentage = roundScore(percentage),
            letterGrade = computeLetterGrade(percentage),
            passed = percentage >= exam.passPercentage,
            correctCount = correctCount,
            wrongCount = wrongCount,
            skippedCount = skippedCount,
            multiMarkedCount = multiCount,
            cancelledAwardedCount = cancelledAwarded,
            evaluations = evaluations,
            sectionScores = sectionScores,
            topicScores = topicScores
        )
    }

    fun computeClassAnalysis(
        exam: ExamConfig,
        gradedResults: List<Pair<GradedResult, Map<Int, Int>>>, // (GradedResult, answerKeyUsed)
        topicTags: Map<Int, String> = emptyMap()
    ): ClassAnalysisSummary {
        if (gradedResults.isEmpty()) {
            return ClassAnalysisSummary(
                totalGraded = 0,
                averageScore = 0.0,
                averagePercent = 0.0,
                medianScore = 0.0,
                highestScore = 0.0,
                lowestScore = 0.0,
                passCount = 0,
                passRatePercent = 0.0,
                itemDiagnostics = emptyList(),
                topicMastery = emptyList()
            )
        }

        val scores = gradedResults.map { it.first.totalScore }.sorted()
        val avgScore = scores.average()
        val avgPercent = gradedResults.map { it.first.percentage }.average()
        val median = if (scores.size % 2 == 1) {
            scores[scores.size / 2]
        } else {
            (scores[scores.size / 2 - 1] + scores[scores.size / 2]) / 2.0
        }
        val passCount = gradedResults.count { it.first.passed }
        val passRate = (passCount.toDouble() / gradedResults.size) * 100.0

        val itemDiagnostics = (1..exam.questionCount).map { q ->
            val optCounts = IntArray(exam.optionCount)
            var corr = 0
            var wrg = 0
            var skp = 0
            var firstKey: Int? = null
            var topic = topicTags[q] ?: exam.subject

            for ((res, key) in gradedResults) {
                if (firstKey == null) firstKey = key[q]
                val ev = res.evaluations.getOrNull(q - 1) ?: continue
                topic = ev.topicTag
                for (opt in ev.markedOptions) {
                    if (opt in 0 until exam.optionCount) optCounts[opt]++
                }
                when (ev.status) {
                    QuestionEvalStatus.CORRECT -> corr++
                    QuestionEvalStatus.WRONG, QuestionEvalStatus.MULTI_MARKED -> wrg++
                    QuestionEvalStatus.SKIPPED, QuestionEvalStatus.UNATTEMPTED_E -> skp++
                    QuestionEvalStatus.CANCELLED_AWARDED -> {}
                }
            }
            val totalResp = gradedResults.size
            val acc = if (totalResp > 0) (corr.toDouble() / totalResp) * 100.0 else 0.0
            QuestionItemDiagnostic(
                questionNumber = q,
                correctOption = firstKey,
                topicTag = topic,
                totalResponses = totalResp,
                correctCount = corr,
                wrongCount = wrg,
                skippedCount = skp,
                optionCounts = optCounts.toList(),
                accuracyPercent = roundScore(acc),
                isCancelled = exam.isQuestionCancelledInAnySet(q)
            )
        }

        val topicMastery = gradedResults
            .flatMap { it.first.evaluations }
            .groupBy { it.topicTag }
            .map { (topic, evals) ->
                val corr = evals.count { it.status == QuestionEvalStatus.CORRECT }
                val wrg = evals.count { it.status == QuestionEvalStatus.WRONG || it.status == QuestionEvalStatus.MULTI_MARKED }
                val skp = evals.count { it.status == QuestionEvalStatus.SKIPPED || it.status == QuestionEvalStatus.UNATTEMPTED_E }
                TopicScore(
                    topic = topic,
                    totalQuestions = evals.size,
                    correct = corr,
                    wrong = wrg,
                    skipped = skp,
                    accuracyPercent = if (evals.isNotEmpty()) roundScore((corr.toDouble() / evals.size) * 100.0) else 0.0
                )
            }
            .sortedBy { it.accuracyPercent }

        return ClassAnalysisSummary(
            totalGraded = gradedResults.size,
            averageScore = roundScore(avgScore),
            averagePercent = roundScore(avgPercent),
            medianScore = roundScore(median),
            highestScore = scores.last(),
            lowestScore = scores.first(),
            passCount = passCount,
            passRatePercent = roundScore(passRate),
            itemDiagnostics = itemDiagnostics,
            topicMastery = topicMastery
        )
    }

    /**
     * Memory-bounded O(Q + Topics + N_double) aggregator designed for 10,000+ scanned sheets.
     * Avoids allocating N * Q QuestionEvaluation objects in memory.
     */
    data class StreamingScanInput(
        val detectedSetCode: String,
        val markedAnswers: Map<Int, List<Int>>,
        val cachedScore: Double? = null,
        val cachedPercent: Double? = null,
        val cachedPassed: Boolean? = null
    )

    private class TopicAccumulator {
        var total = 0
        var correct = 0
        var wrong = 0
        var skipped = 0
    }

    fun computeClassAnalysisStreaming(
        exam: ExamConfig,
        scans: List<StreamingScanInput>,
        keysBySet: Map<String, Pair<Map<Int, Int>, Map<Int, String>>>
    ): ClassAnalysisSummary {
        if (scans.isEmpty()) {
            return ClassAnalysisSummary(
                totalGraded = 0,
                averageScore = 0.0,
                averagePercent = 0.0,
                medianScore = 0.0,
                highestScore = 0.0,
                lowestScore = 0.0,
                passCount = 0,
                passRatePercent = 0.0,
                itemDiagnostics = emptyList(),
                topicMastery = emptyList()
            )
        }

        val scheme = exam.markingScheme
        val sections = exam.sections.ifEmpty {
            listOf(
                ExamSection(
                    name = exam.subject.ifBlank { "General" },
                    startQuestion = 1,
                    endQuestion = exam.questionCount,
                    positiveMarks = scheme.positiveMarks,
                    negativeMarks = scheme.negativeMarks,
                    subjectTag = exam.subject
                )
            )
        }
        val qPos = DoubleArray(exam.questionCount + 1)
        val qNeg = DoubleArray(exam.questionCount + 1)
        val qSecName = Array(exam.questionCount + 1) { exam.subject.ifBlank { "General" } }
        var baseMax = 0.0
        for (q in 1..exam.questionCount) {
            val sec = sections.firstOrNull { q in it.startQuestion..it.endQuestion } ?: sections.first()
            val pos = sec.positiveMarks ?: scheme.positiveMarks
            val neg = sec.negativeMarks ?: scheme.negativeMarks
            qPos[q] = pos
            qNeg[q] = neg
            qSecName[q] = sec.subjectTag.ifBlank { sec.name }
            baseMax += pos
        }
        val maxScore = baseMax.coerceAtLeast(0.0)
        // Per-set cancellation cache (at most 10 sets) avoids allocating anything inside the 10,000-student loop
        val setCancelCache = HashMap<String, Pair<Map<Int, CancelMode>, Double>>()
        fun cancelConfigForSet(rawSetCode: String): Pair<Map<Int, CancelMode>, Double> {
            val key = rawSetCode.trim().uppercase().ifBlank { "A" }
            return setCancelCache.getOrPut(key) {
                val active = exam.cancelledQuestionsForSet(key)
                var pool = 0.0
                var activeNonCancelled = 0
                for (q in 1..exam.questionCount) {
                    val c = active[q]
                    if (c == CancelMode.REDISTRIBUTE) pool += qPos[q]
                    else if (c == null) activeNonCancelled++
                }
                val bonus = if (pool > 0.0 && activeNonCancelled > 0) pool / activeNonCancelled else 0.0
                active to bonus
            }
        }

        val n = scans.size
        val scores = DoubleArray(n)
        var scoreSum = 0.0
        var pctSum = 0.0
        var highest = Double.NEGATIVE_INFINITY
        var lowest = Double.POSITIVE_INFINITY
        var passCount = 0

        val qCorrect = IntArray(exam.questionCount + 1)
        val qWrong = IntArray(exam.questionCount + 1)
        val qSkipped = IntArray(exam.questionCount + 1)
        val optCounts = IntArray((exam.questionCount + 1) * exam.optionCount)
        val topicAccMap = HashMap<String, TopicAccumulator>()

        val fallbackPair = keysBySet["A"] ?: (emptyMap<Int, Int>() to emptyMap())

        for (i in 0 until n) {
            val s = scans[i]
            val pair = keysBySet[s.detectedSetCode] ?: fallbackPair
            val key = pair.first
            val topics = pair.second
            val (activeCancelled, bonusPerActive) = cancelConfigForSet(s.detectedSetCode)

            var studentScore = 0.0
            for (q in 1..exam.questionCount) {
                val marked = s.markedAnswers[q]
                if (marked != null) {
                    for (m in marked.indices) {
                        val opt = marked[m]
                        if (opt in 0 until exam.optionCount) {
                            optCounts[q * exam.optionCount + opt]++
                        }
                    }
                }
                val correctOpt = key[q]
                val cancelMode = activeCancelled[q]
                val topicName = topics[q]?.ifBlank { qSecName[q] } ?: qSecName[q]
                val acc = topicAccMap.getOrPut(topicName) { TopicAccumulator() }
                acc.total++

                when {
                    cancelMode == CancelMode.GIVE_TO_ALL -> studentScore += qPos[q]
                    cancelMode == CancelMode.REDISTRIBUTE -> {}
                    marked.isNullOrEmpty() -> {
                        studentScore += scheme.unattemptedMarks
                        qSkipped[q]++
                        acc.skipped++
                    }
                    marked.size > 1 -> {
                        if (scheme.multiMarkCountsAsWrong) studentScore -= qNeg[q]
                        qWrong[q]++
                        acc.wrong++
                    }
                    exam.optionCount == 5 && scheme.optionEUnattemptedRule && marked[0] == 4 -> {
                        studentScore += scheme.unattemptedMarks
                        qSkipped[q]++
                        acc.skipped++
                    }
                    correctOpt == null -> {
                        qSkipped[q]++
                        acc.skipped++
                    }
                    marked[0] == correctOpt -> {
                        studentScore += qPos[q] + bonusPerActive
                        qCorrect[q]++
                        acc.correct++
                    }
                    else -> {
                        studentScore -= qNeg[q]
                        qWrong[q]++
                        acc.wrong++
                    }
                }
            }

            val finalScore = s.cachedScore ?: roundScore(studentScore)
            val finalPct = s.cachedPercent ?: if (maxScore > 0.0) roundScore(((finalScore / maxScore) * 100.0).coerceIn(-100.0, 100.0)) else 0.0
            val passed = s.cachedPassed ?: (finalPct >= exam.passPercentage)

            scores[i] = finalScore
            scoreSum += finalScore
            pctSum += finalPct
            if (finalScore > highest) highest = finalScore
            if (finalScore < lowest) lowest = finalScore
            if (passed) passCount++
        }

        scores.sort()
        val median = if (n % 2 == 1) scores[n / 2] else (scores[n / 2 - 1] + scores[n / 2]) * 0.5
        val primaryKey = keysBySet["A"]?.first ?: keysBySet.values.firstOrNull()?.first ?: emptyMap()
        val primaryTopics = keysBySet["A"]?.second ?: keysBySet.values.firstOrNull()?.second ?: emptyMap()

        val itemDiagnostics = (1..exam.questionCount).map { q ->
            val opts = (0 until exam.optionCount).map { optCounts[q * exam.optionCount + it] }
            QuestionItemDiagnostic(
                questionNumber = q,
                correctOption = primaryKey[q],
                topicTag = primaryTopics[q]?.ifBlank { qSecName[q] } ?: qSecName[q],
                totalResponses = n,
                correctCount = qCorrect[q],
                wrongCount = qWrong[q],
                skippedCount = qSkipped[q],
                optionCounts = opts,
                accuracyPercent = roundScore((qCorrect[q].toDouble() / n) * 100.0),
                isCancelled = exam.isQuestionCancelledInAnySet(q)
            )
        }

        val topicMastery = topicAccMap.map { (topic, acc) ->
            TopicScore(
                topic = topic,
                totalQuestions = acc.total,
                correct = acc.correct,
                wrong = acc.wrong,
                skipped = acc.skipped,
                accuracyPercent = if (acc.total > 0) roundScore((acc.correct.toDouble() / acc.total) * 100.0) else 0.0
            )
        }.sortedBy { it.accuracyPercent }

        return ClassAnalysisSummary(
            totalGraded = n,
            averageScore = roundScore(scoreSum / n),
            averagePercent = roundScore(pctSum / n),
            medianScore = roundScore(median),
            highestScore = roundScore(highest),
            lowestScore = roundScore(lowest),
            passCount = passCount,
            passRatePercent = roundScore((passCount.toDouble() / n) * 100.0),
            itemDiagnostics = itemDiagnostics,
            topicMastery = topicMastery
        )
    }

    fun computeLetterGrade(percentage: Double): String = when {
        percentage >= 90.0 -> "A+"
        percentage >= 80.0 -> "A"
        percentage >= 70.0 -> "B+"
        percentage >= 60.0 -> "B"
        percentage >= 50.0 -> "C"
        percentage >= 40.0 -> "D"
        else -> "F"
    }

    fun roundScore(value: Double): Double = (value * 100.0).roundToInt() / 100.0

    fun formatScore(value: Double): String {
        val rounded = roundScore(value)
        return if (rounded == rounded.toLong().toDouble()) {
            rounded.toLong().toString()
        } else {
            rounded.toString()
        }
    }
}
