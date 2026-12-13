package com.freeomr.scanscore.domain.model

enum class DifficultyLevel(val label: String) {
    EASY("Easy"),
    MEDIUM("Medium"),
    HARD("Hard")
}

data class McqQuestion(
    val id: Long = 0L,
    val board: String = "General",
    val className: String = "All",
    val subject: String,
    val chapter: String = "",
    val topic: String = "",
    val difficulty: DifficultyLevel = DifficultyLevel.MEDIUM,
    val stem: String,
    val options: List<String>,
    val correctIndex: Int, // 0..3 or 0..4
    val explanation: String = ""
)

data class ShuffledQuestionItem(
    val setQuestionNumber: Int,
    val originalQuestionId: Long,
    val originalQuestionNumber: Int,
    val stem: String,
    val options: List<String>,
    val correctOptionIndex: Int,
    val subject: String,
    val topic: String
)

data class GeneratedPaperSet(
    val setCode: String, // "A", "B", "C", "D"
    val items: List<ShuffledQuestionItem>,
    val answerKey: Map<Int, Int> // setQuestionNumber -> correctOptionIndex
)

data class MultiSetPaperBundle(
    val title: String,
    val subject: String,
    val className: String,
    val sets: List<GeneratedPaperSet>,
    val seed: Long
)
