package com.freeomr.scanscore.domain.model

enum class CancelMode {
    GIVE_TO_ALL,
    REDISTRIBUTE
}

enum class BubbleState {
    EMPTY,
    FILLED,
    MULTI,
    DOUBTFUL
}

enum class AttendanceStatus {
    PRESENT,
    ABSENT
}

enum class ExamPreset(
    val displayName: String,
    val questionCount: Int,
    val optionCount: Int,
    val positiveMarks: Double,
    val negativeMarks: Double,
    val rollDigits: Int,
    val setCount: Int,
    val optionEUnattemptedRule: Boolean,
    val description: String
) {
    QUICK_20(
        displayName = "Quick Quiz (20 Q)",
        questionCount = 20,
        optionCount = 4,
        positiveMarks = 1.0,
        negativeMarks = 0.0,
        rollDigits = 4,
        setCount = 1,
        optionEUnattemptedRule = false,
        description = "20 MCQs, 4 options (A-D), no negative marks"
    ),
    STANDARD_50(
        displayName = "Standard Test (50 Q)",
        questionCount = 50,
        optionCount = 4,
        positiveMarks = 1.0,
        negativeMarks = 0.25,
        rollDigits = 6,
        setCount = 2,
        optionEUnattemptedRule = false,
        description = "50 MCQs, A-D, +1 / -0.25 (1/4), Sets A-B"
    ),
    CLASSIC_100(
        displayName = "Classic 100 (100 Q)",
        questionCount = 100,
        optionCount = 4,
        positiveMarks = 1.0,
        negativeMarks = 0.25,
        rollDigits = 6,
        setCount = 4,
        optionEUnattemptedRule = false,
        description = "100 MCQs, A-D, +1 / -0.25, Sets A-D"
    ),
    NEET_180(
        displayName = "NEET Pattern (180 Q)",
        questionCount = 180,
        optionCount = 4,
        positiveMarks = 4.0,
        negativeMarks = 1.0,
        rollDigits = 6,
        setCount = 4,
        optionEUnattemptedRule = false,
        description = "180 MCQs (Phy/Chem/Bio), +4 / -1, Sets A-D"
    ),
    JEE_90(
        displayName = "JEE Pattern (75 Q)",
        questionCount = 75,
        optionCount = 4,
        positiveMarks = 4.0,
        negativeMarks = 1.0,
        rollDigits = 6,
        setCount = 4,
        optionEUnattemptedRule = false,
        description = "75 MCQs (Phy/Chem/Math), +4 / -1, Sets A-D"
    ),
    COMPETITIVE_5OPT(
        displayName = "State PSC / 5-Option (100 Q)",
        questionCount = 100,
        optionCount = 5,
        positiveMarks = 1.0,
        negativeMarks = 1.0 / 3.0,
        rollDigits = 6,
        setCount = 4,
        optionEUnattemptedRule = true,
        description = "100 MCQs, A-E, -1/3 penalty, E = Unattempted"
    ),
    MEGA_200(
        displayName = "Full Mock 200 (200 Q)",
        questionCount = 200,
        optionCount = 4,
        positiveMarks = 1.0,
        negativeMarks = 0.25,
        rollDigits = 6,
        setCount = 4,
        optionEUnattemptedRule = false,
        description = "Max density 200 MCQs on single A4 sheet"
    )
}

data class MarkingScheme(
    val positiveMarks: Double = 1.0,
    val negativeMarks: Double = 0.0,
    val unattemptedMarks: Double = 0.0,
    val multiMarkCountsAsWrong: Boolean = true,
    val optionEUnattemptedRule: Boolean = false
)

data class ExamSection(
    val name: String,
    val startQuestion: Int,
    val endQuestion: Int,
    val positiveMarks: Double? = null,
    val negativeMarks: Double? = null,
    val subjectTag: String = ""
)

data class OmrTemplateSpec(
    val questionCount: Int,
    val optionCount: Int = 4,
    val rollDigits: Int = 6,
    val setCount: Int = 1
) {
    init {
        require(questionCount in 1..200) { "Question count must be between 1 and 200" }
        require(optionCount in 4..5) { "Option count must be 4 or 5" }
        require(rollDigits in 2..8) { "Roll digits must be between 2 and 8" }
        require(setCount in 1..10) { "Set count must be between 1 and 10" }
    }
}

data class ExamConfig(
    val id: Long = 0L,
    val workspaceId: Long = 1L,
    val title: String,
    val subject: String,
    val className: String = "",
    val questionCount: Int = 100,
    val optionCount: Int = 4,
    val setCount: Int = 1,
    val rollDigits: Int = 6,
    val markingScheme: MarkingScheme = MarkingScheme(),
    val sections: List<ExamSection> = emptyList(),
    val cancelledQuestions: Map<Int, CancelMode> = emptyMap(),
    val cancelledQuestionsBySet: Map<String, Map<Int, CancelMode>> = emptyMap(),
    val passPercentage: Double = 40.0,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toTemplateSpec(): OmrTemplateSpec = OmrTemplateSpec(
        questionCount = questionCount.coerceIn(1, 200),
        optionCount = optionCount.coerceIn(4, 5),
        rollDigits = rollDigits.coerceIn(2, 8),
        setCount = setCount.coerceIn(1, 10)
    )

    fun setLabels(): List<String> = (0 until setCount.coerceIn(1, 10)).map {
        ('A' + it).toString()
    }

    fun cancelledQuestionsForSet(setCode: String): Map<Int, CancelMode> {
        val normalized = setCode.trim().uppercase().ifBlank { "A" }
        val setSpecific = cancelledQuestionsBySet[normalized].orEmpty()
        if (cancelledQuestions.isEmpty()) return setSpecific
        if (setSpecific.isEmpty()) return cancelledQuestions
        val merged = LinkedHashMap<Int, CancelMode>(cancelledQuestions.size + setSpecific.size)
        merged.putAll(cancelledQuestions)
        merged.putAll(setSpecific)
        return merged
    }

    fun isQuestionCancelledInAnySet(questionNumber: Int): Boolean =
        cancelledQuestions.containsKey(questionNumber) ||
            cancelledQuestionsBySet.values.any { it.containsKey(questionNumber) }
}

data class NormalizedPoint(
    val x: Float,
    val y: Float
)

data class BubbleSlot(
    val cx: Float,
    val cy: Float,
    val radius: Float
)

data class QuestionRowLayout(
    val questionNumber: Int,
    val bubbles: List<BubbleSlot>
)

data class OmrTemplateLayout(
    val spec: OmrTemplateSpec,
    val cornerTL: NormalizedPoint,
    val cornerTR: NormalizedPoint,
    val cornerBR: NormalizedPoint,
    val cornerBL: NormalizedPoint,
    val cornerSize: Float,
    val orientationDotBR: NormalizedPoint,
    val orientationDotCheckTL: NormalizedPoint,
    val orientationDotRadius: Float,
    val headerBottomY: Float,
    val candidateSectionBottomY: Float,
    val rollColumns: List<List<BubbleSlot>>,
    val setBubbles: List<BubbleSlot>,
    val questionRows: List<QuestionRowLayout>,
    val columnCount: Int,
    val rowsPerColumn: Int,
    val isHalfSheet: Boolean = false,
    val sheetAspectWOverH: Float = 595f / 842f
)

data class QuestionBubbleRead(
    val questionNumber: Int,
    val selectedOption: Int?, // 0=A, 1=B, ..., null if empty or multi
    val markedOptions: List<Int>,
    val state: BubbleState,
    val optionScores: List<Float>,
    val confidence: Float
)

data class OmrReadResult(
    val success: Boolean,
    val errorMessage: String? = null,
    val rollNumber: String = "",
    val rollConfidence: Float = 0f,
    val detectedSetCode: String = "A",
    val setConfidence: Float = 1f,
    val questionReads: List<QuestionBubbleRead> = emptyList(),
    val doubtfulQuestions: List<Int> = emptyList(),
    val imageQualityScore: Float = 0f,
    val rotated180: Boolean = false,
    val detectedCornersNormalized: List<NormalizedPoint> = emptyList(),
    val warpedPixels: IntArray? = null,
    val warpedWidth: Int = 0,
    val warpedHeight: Int = 0
)

enum class QuestionEvalStatus {
    CORRECT,
    WRONG,
    SKIPPED,
    MULTI_MARKED,
    UNATTEMPTED_E,
    CANCELLED_AWARDED
}

data class QuestionEvaluation(
    val questionNumber: Int,
    val markedOptions: List<Int>,
    val correctOption: Int?, // 0..4
    val status: QuestionEvalStatus,
    val marksAwarded: Double,
    val sectionName: String,
    val topicTag: String
)

data class SectionScore(
    val sectionName: String,
    val totalQuestions: Int,
    val correct: Int,
    val wrong: Int,
    val skipped: Int,
    val score: Double,
    val maxScore: Double
)

data class TopicScore(
    val topic: String,
    val totalQuestions: Int,
    val correct: Int,
    val wrong: Int,
    val skipped: Int,
    val accuracyPercent: Double
)

data class GradedResult(
    val totalScore: Double,
    val maxScore: Double,
    val percentage: Double,
    val letterGrade: String,
    val passed: Boolean,
    val correctCount: Int,
    val wrongCount: Int,
    val skippedCount: Int,
    val multiMarkedCount: Int,
    val cancelledAwardedCount: Int,
    val evaluations: List<QuestionEvaluation>,
    val sectionScores: List<SectionScore>,
    val topicScores: List<TopicScore>
)

data class QuestionItemDiagnostic(
    val questionNumber: Int,
    val correctOption: Int?,
    val topicTag: String,
    val totalResponses: Int,
    val correctCount: Int,
    val wrongCount: Int,
    val skippedCount: Int,
    val optionCounts: List<Int>,
    val accuracyPercent: Double,
    val isCancelled: Boolean
)

data class ClassAnalysisSummary(
    val totalGraded: Int,
    val averageScore: Double,
    val averagePercent: Double,
    val medianScore: Double,
    val highestScore: Double,
    val lowestScore: Double,
    val passCount: Int,
    val passRatePercent: Double,
    val itemDiagnostics: List<QuestionItemDiagnostic>,
    val topicMastery: List<TopicScore>
)
