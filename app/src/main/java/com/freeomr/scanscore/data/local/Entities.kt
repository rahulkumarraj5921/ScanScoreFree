package com.freeomr.scanscore.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.freeomr.scanscore.domain.model.AttendanceStatus
import com.freeomr.scanscore.domain.model.CancelMode
import com.freeomr.scanscore.domain.model.DifficultyLevel
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.ExamSection
import com.freeomr.scanscore.domain.model.MarkingScheme
import com.freeomr.scanscore.domain.model.McqQuestion
import com.freeomr.scanscore.domain.model.SectionScore
import com.freeomr.scanscore.domain.model.TopicScore
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken

object JsonCodec {
    val gson: Gson = Gson()

    fun toSectionsJson(sections: List<ExamSection>): String = gson.toJson(sections)
    fun fromSectionsJson(json: String): List<ExamSection> =
        runCatching {
            gson.fromJson<List<ExamSection>>(json, object : TypeToken<List<ExamSection>>() {}.type)
        }.getOrNull() ?: emptyList()

    private fun cancelMapToJsonObject(map: Map<Int, CancelMode>): JsonObject {
        val obj = JsonObject()
        map.toSortedMap().forEach { (q, mode) ->
            obj.addProperty(q.toString(), mode.name)
        }
        return obj
    }

    private fun parseCancelMapObject(obj: JsonObject): Map<Int, CancelMode> {
        val out = LinkedHashMap<Int, CancelMode>()
        for ((k, v) in obj.entrySet()) {
            val q = k.toIntOrNull() ?: continue
            val modeName = runCatching { v.asString }.getOrNull() ?: continue
            val mode = runCatching { CancelMode.valueOf(modeName) }.getOrNull() ?: continue
            out[q] = mode
        }
        return out
    }

    fun toCancelledConfigJson(
        globalMap: Map<Int, CancelMode>,
        bySetMap: Map<String, Map<Int, CancelMode>>
    ): String {
        val nonEmptySets = bySetMap
            .mapKeys { it.key.trim().uppercase() }
            .filter { (k, v) -> k.isNotBlank() && v.isNotEmpty() }
        if (nonEmptySets.isEmpty()) {
            return cancelMapToJsonObject(globalMap).toString()
        }
        val root = JsonObject()
        root.add("global", cancelMapToJsonObject(globalMap))
        val setsObj = JsonObject()
        nonEmptySets.toSortedMap().forEach { (setCode, qMap) ->
            setsObj.add(setCode, cancelMapToJsonObject(qMap))
        }
        root.add("sets", setsObj)
        return root.toString()
    }

    fun fromCancelledConfigJson(json: String): Pair<Map<Int, CancelMode>, Map<String, Map<Int, CancelMode>>> {
        val emptyResult: Pair<Map<Int, CancelMode>, Map<String, Map<Int, CancelMode>>> =
            emptyMap<Int, CancelMode>() to emptyMap()
        if (json.isBlank()) return emptyResult
        return runCatching<Pair<Map<Int, CancelMode>, Map<String, Map<Int, CancelMode>>>> {
            val root = JsonParser.parseString(json)
            if (!root.isJsonObject) return@runCatching emptyResult
            val obj = root.asJsonObject
            val hasEnvelope = (obj.has("global") && obj.get("global").isJsonObject) ||
                (obj.has("sets") && obj.get("sets").isJsonObject)
            if (hasEnvelope) {
                val globalMap = obj.get("global")
                    ?.takeIf { it.isJsonObject }
                    ?.asJsonObject
                    ?.let(::parseCancelMapObject)
                    .orEmpty()
                val bySet = LinkedHashMap<String, Map<Int, CancelMode>>()
                val setsObj = obj.get("sets")?.takeIf { it.isJsonObject }?.asJsonObject
                setsObj?.entrySet()?.forEach { (rawSet, elem) ->
                    if (elem.isJsonObject) {
                        val setCode = rawSet.trim().uppercase()
                        val parsed = parseCancelMapObject(elem.asJsonObject)
                        if (setCode.isNotBlank() && parsed.isNotEmpty()) {
                            bySet[setCode] = parsed
                        }
                    }
                }
                globalMap to (bySet as Map<String, Map<Int, CancelMode>>)
            } else {
                parseCancelMapObject(obj) to emptyMap()
            }
        }.getOrNull() ?: emptyResult
    }

    fun toCancelledJson(map: Map<Int, CancelMode>): String = toCancelledConfigJson(map, emptyMap())
    fun fromCancelledJson(json: String): Map<Int, CancelMode> = fromCancelledConfigJson(json).first

    fun toAnswersJson(map: Map<Int, Int>): String = gson.toJson(map)
    fun fromAnswersJson(json: String): Map<Int, Int> =
        runCatching {
            gson.fromJson<Map<Int, Int>>(json, object : TypeToken<Map<Int, Int>>() {}.type)
        }.getOrNull() ?: emptyMap()

    fun toTopicTagsJson(map: Map<Int, String>): String = gson.toJson(map)
    fun fromTopicTagsJson(json: String): Map<Int, String> =
        runCatching {
            gson.fromJson<Map<Int, String>>(json, object : TypeToken<Map<Int, String>>() {}.type)
        }.getOrNull() ?: emptyMap()

    fun toMarkedOptionsJson(map: Map<Int, List<Int>>): String = gson.toJson(map)
    fun fromMarkedOptionsJson(json: String): Map<Int, List<Int>> =
        runCatching {
            gson.fromJson<Map<Int, List<Int>>>(json, object : TypeToken<Map<Int, List<Int>>>() {}.type)
        }.getOrNull() ?: emptyMap()

    fun toIntListJson(list: List<Int>): String = gson.toJson(list)
    fun fromIntListJson(json: String): List<Int> =
        runCatching {
            gson.fromJson<List<Int>>(json, object : TypeToken<List<Int>>() {}.type)
        }.getOrNull() ?: emptyList()

    fun toStringListJson(list: List<String>): String = gson.toJson(list)
    fun fromStringListJson(json: String): List<String> =
        runCatching {
            gson.fromJson<List<String>>(json, object : TypeToken<List<String>>() {}.type)
        }.getOrNull() ?: emptyList()

    fun toSectionScoresJson(list: List<SectionScore>): String = gson.toJson(list)
    fun fromSectionScoresJson(json: String): List<SectionScore> =
        runCatching {
            gson.fromJson<List<SectionScore>>(json, object : TypeToken<List<SectionScore>>() {}.type)
        }.getOrNull() ?: emptyList()

    fun toTopicScoresJson(list: List<TopicScore>): String = gson.toJson(list)
    fun fromTopicScoresJson(json: String): List<TopicScore> =
        runCatching {
            gson.fromJson<List<TopicScore>>(json, object : TypeToken<List<TopicScore>>() {}.type)
        }.getOrNull() ?: emptyList()
}

@Entity(tableName = "workspaces")
data class WorkspaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val isOrganisation: Boolean = false,
    val tagline: String = "",
    val logoPath: String = "",
    val accentColorHex: Long = 0xFF154738,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "exams",
    indices = [Index("workspaceId")]
)
data class ExamEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val workspaceId: Long = 1L,
    val title: String,
    val subject: String,
    val className: String = "",
    val questionCount: Int = 100,
    val optionCount: Int = 4,
    val setCount: Int = 1,
    val rollDigits: Int = 6,
    val positiveMarks: Double = 1.0,
    val negativeMarks: Double = 0.0,
    val unattemptedMarks: Double = 0.0,
    val multiMarkCountsAsWrong: Boolean = true,
    val optionEUnattemptedRule: Boolean = false,
    val sectionsJson: String = "[]",
    val cancelledQuestionsJson: String = "{}",
    val passPercentage: Double = 40.0,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): ExamConfig {
        val (globalCancelled, bySetCancelled) = JsonCodec.fromCancelledConfigJson(cancelledQuestionsJson)
        return ExamConfig(
            id = id,
            workspaceId = workspaceId,
            title = title,
            subject = subject,
            className = className,
            questionCount = questionCount,
            optionCount = optionCount,
            setCount = setCount,
            rollDigits = rollDigits,
            markingScheme = MarkingScheme(
                positiveMarks = positiveMarks,
                negativeMarks = negativeMarks,
                unattemptedMarks = unattemptedMarks,
                multiMarkCountsAsWrong = multiMarkCountsAsWrong,
                optionEUnattemptedRule = optionEUnattemptedRule
            ),
            sections = JsonCodec.fromSectionsJson(sectionsJson),
            cancelledQuestions = globalCancelled,
            cancelledQuestionsBySet = bySetCancelled,
            passPercentage = passPercentage,
            createdAt = createdAt
        )
    }

    companion object {
        fun fromDomain(config: ExamConfig): ExamEntity = ExamEntity(
            id = config.id,
            workspaceId = config.workspaceId,
            title = config.title,
            subject = config.subject,
            className = config.className,
            questionCount = config.questionCount,
            optionCount = config.optionCount,
            setCount = config.setCount,
            rollDigits = config.rollDigits,
            positiveMarks = config.markingScheme.positiveMarks,
            negativeMarks = config.markingScheme.negativeMarks,
            unattemptedMarks = config.markingScheme.unattemptedMarks,
            multiMarkCountsAsWrong = config.markingScheme.multiMarkCountsAsWrong,
            optionEUnattemptedRule = config.markingScheme.optionEUnattemptedRule,
            sectionsJson = JsonCodec.toSectionsJson(config.sections),
            cancelledQuestionsJson = JsonCodec.toCancelledConfigJson(
                config.cancelledQuestions,
                config.cancelledQuestionsBySet
            ),
            passPercentage = config.passPercentage,
            createdAt = config.createdAt
        )
    }
}

@Entity(
    tableName = "answer_keys",
    primaryKeys = ["examId", "setCode"],
    foreignKeys = [
        ForeignKey(
            entity = ExamEntity::class,
            parentColumns = ["id"],
            childColumns = ["examId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class AnswerKeyEntity(
    val examId: Long,
    val setCode: String,
    val answersJson: String = "{}",
    val topicTagsJson: String = "{}",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "school_classes",
    indices = [Index("workspaceId")]
)
data class SchoolClassEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val workspaceId: Long = 1L,
    val name: String,
    val section: String = "",
    val subject: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "students",
    foreignKeys = [
        ForeignKey(
            entity = SchoolClassEntity::class,
            parentColumns = ["id"],
            childColumns = ["classId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("classId"), Index("rollNumber")]
)
data class StudentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val classId: Long,
    val name: String,
    val rollNumber: String,
    val parentPhone: String = "",
    val notes: String = ""
)

@Entity(
    tableName = "scan_results",
    foreignKeys = [
        ForeignKey(
            entity = ExamEntity::class,
            parentColumns = ["id"],
            childColumns = ["examId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("examId"), Index("rollNumber")]
)
data class ScanResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val examId: Long,
    val studentId: Long? = null,
    val studentNameSnapshot: String = "",
    val rollNumber: String,
    val detectedSetCode: String = "A",
    val scannedAt: Long = System.currentTimeMillis(),
    val imagePath: String = "",
    val markedOptionsJson: String = "{}",
    val doubtfulQuestionsJson: String = "[]",
    val correctCount: Int = 0,
    val wrongCount: Int = 0,
    val skippedCount: Int = 0,
    val multiMarkedCount: Int = 0,
    val cancelledAwardedCount: Int = 0,
    val totalScore: Double = 0.0,
    val maxScore: Double = 0.0,
    val percentage: Double = 0.0,
    val letterGrade: String = "F",
    val passed: Boolean = false,
    val attendanceStatus: String = AttendanceStatus.PRESENT.name,
    val sectionScoresJson: String = "[]",
    val topicScoresJson: String = "[]"
)

@Entity(tableName = "mcq_items")
data class McqItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val board: String = "General",
    val className: String = "All",
    val subject: String,
    val chapter: String = "",
    val topic: String = "",
    val difficulty: String = DifficultyLevel.MEDIUM.name,
    val stem: String,
    val optionsJson: String,
    val correctIndex: Int,
    val explanation: String = ""
) {
    fun toDomain(): McqQuestion = McqQuestion(
        id = id,
        board = board,
        className = className,
        subject = subject,
        chapter = chapter,
        topic = topic,
        difficulty = runCatching { DifficultyLevel.valueOf(difficulty) }.getOrDefault(DifficultyLevel.MEDIUM),
        stem = stem,
        options = JsonCodec.fromStringListJson(optionsJson),
        correctIndex = correctIndex,
        explanation = explanation
    )

    companion object {
        fun fromDomain(q: McqQuestion): McqItemEntity = McqItemEntity(
            id = q.id,
            board = q.board,
            className = q.className,
            subject = q.subject,
            chapter = q.chapter,
            topic = q.topic,
            difficulty = q.difficulty.name,
            stem = q.stem,
            optionsJson = JsonCodec.toStringListJson(q.options),
            correctIndex = q.correctIndex,
            explanation = q.explanation
        )
    }
}
