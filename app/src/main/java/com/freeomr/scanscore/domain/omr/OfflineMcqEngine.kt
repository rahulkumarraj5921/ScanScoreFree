package com.freeomr.scanscore.domain.omr

import com.freeomr.scanscore.domain.model.DifficultyLevel
import com.freeomr.scanscore.domain.model.GeneratedPaperSet
import com.freeomr.scanscore.domain.model.McqQuestion
import com.freeomr.scanscore.domain.model.MultiSetPaperBundle
import com.freeomr.scanscore.domain.model.ShuffledQuestionItem
import kotlin.random.Random

/**
 * 100% offline Question Bank shuffler & multi-set (A..D) exam paper generator.
 * Deterministic seeding ensures reprints match already-printed papers.
 */
object OfflineMcqEngine {

    fun generateMultiSetPaper(
        title: String,
        subject: String,
        className: String,
        questions: List<McqQuestion>,
        setCount: Int = 4,
        shuffleQuestions: Boolean = true,
        shuffleOptions: Boolean = true,
        seed: Long = System.currentTimeMillis()
    ): MultiSetPaperBundle {
        val count = setCount.coerceIn(1, 10)
        val sets = (0 until count).map { setIdx ->
            val setCode = ('A' + setIdx).toString()
            val rng = Random(seed + setIdx * 7919L)

            val orderedQuestions = if (setIdx == 0 || !shuffleQuestions) {
                questions.mapIndexed { idx, q -> (idx + 1) to q }
            } else {
                questions.mapIndexed { idx, q -> (idx + 1) to q }.shuffled(rng)
            }

            val items = orderedQuestions.mapIndexed { newIdx, (origNum, q) ->
                val optIndices = q.options.indices.toList()
                val permutedOptIndices = if (setIdx == 0 || !shuffleOptions) {
                    optIndices
                } else {
                    optIndices.shuffled(rng)
                }
                val newOptions = permutedOptIndices.map { q.options[it] }
                val newCorrectIndex = permutedOptIndices.indexOf(q.correctIndex).coerceAtLeast(0)

                ShuffledQuestionItem(
                    setQuestionNumber = newIdx + 1,
                    originalQuestionId = q.id,
                    originalQuestionNumber = origNum,
                    stem = q.stem,
                    options = newOptions,
                    correctOptionIndex = newCorrectIndex,
                    subject = q.subject,
                    topic = q.topic.ifBlank { q.chapter.ifBlank { q.subject } }
                )
            }

            GeneratedPaperSet(
                setCode = setCode,
                items = items,
                answerKey = items.associate { it.setQuestionNumber to it.correctOptionIndex }
            )
        }

        return MultiSetPaperBundle(
            title = title,
            subject = subject,
            className = className,
            sets = sets,
            seed = seed
        )
    }

    /**
     * Parses pasted bulk MCQ text or answer key strings (e.g. "1:A, 2:B, 3:C" or "ABCDACBD") offline.
     */
    fun parseAnswerKeyText(raw: String, questionCount: Int, optionCount: Int): Map<Int, Int> {
        val result = linkedMapOf<Int, Int>()
        val maxOptChar = ('A' + optionCount - 1)
        val cleaned = raw.trim().uppercase()
        if (cleaned.isEmpty()) return result

        // Check numbered format first: "1:A", "1. B", "1-C", "1) D"
        val numberedRegex = Regex("""(\d{1,3})\s*[:.\-)\s]+\s*([A-$maxOptChar])""")
        val numberedMatches = numberedRegex.findAll(cleaned).toList()
        if (numberedMatches.isNotEmpty()) {
            for (m in numberedMatches) {
                val qNum = m.groupValues[1].toIntOrNull() ?: continue
                val opt = m.groupValues[2][0] - 'A'
                if (qNum in 1..questionCount && opt in 0 until optionCount) {
                    result[qNum] = opt
                }
            }
            if (result.isNotEmpty()) return result
        }

        // Fallback: sequential letters like "ABCD ABCD" or "A,B,C,D"
        val letters = cleaned.filter { it in 'A'..maxOptChar }
        letters.take(questionCount).forEachIndexed { idx, ch ->
            result[idx + 1] = ch - 'A'
        }
        return result
    }

    fun starterQuestionBank(): List<McqQuestion> = listOf(
        McqQuestion(
            board = "CBSE / Competitive",
            className = "Class 10",
            subject = "Science",
            chapter = "Light",
            topic = "Refraction",
            difficulty = DifficultyLevel.EASY,
            stem = "What is the SI unit of power of a lens?",
            options = listOf("Watt", "Dioptre", "Meter", "Hertz"),
            correctIndex = 1,
            explanation = "Power of a lens P = 1/f (in meters), measured in Dioptre (D)."
        ),
        McqQuestion(
            board = "CBSE / Competitive",
            className = "Class 10",
            subject = "Science",
            chapter = "Electricity",
            topic = "Ohm's Law",
            difficulty = DifficultyLevel.EASY,
            stem = "Which instrument is used to measure electric current in a circuit?",
            options = listOf("Voltmeter", "Galvanometer", "Ammeter", "Rheostat"),
            correctIndex = 2,
            explanation = "An ammeter is connected in series to measure electric current in amperes."
        ),
        McqQuestion(
            board = "CBSE / Competitive",
            className = "Class 10",
            subject = "Science",
            chapter = "Acids, Bases and Salts",
            topic = "pH Scale",
            difficulty = DifficultyLevel.MEDIUM,
            stem = "A solution turns red litmus blue. Its pH is likely to be:",
            options = listOf("1", "4", "5", "10"),
            correctIndex = 3,
            explanation = "Bases turn red litmus blue and have pH > 7."
        ),
        McqQuestion(
            board = "CBSE / Competitive",
            className = "Class 10",
            subject = "Mathematics",
            chapter = "Quadratic Equations",
            topic = "Discriminant",
            difficulty = DifficultyLevel.MEDIUM,
            stem = "For equal real roots of ax^2 + bx + c = 0, the discriminant b^2 - 4ac equals:",
            options = listOf("Greater than 0", "Less than 0", "0", "1"),
            correctIndex = 2,
            explanation = "Roots are real and equal when D = b^2 - 4ac = 0."
        ),
        McqQuestion(
            board = "CBSE / Competitive",
            className = "Class 10",
            subject = "Mathematics",
            chapter = "Trigonometry",
            topic = "Identities",
            difficulty = DifficultyLevel.EASY,
            stem = "What is the value of sin^2(30 deg) + cos^2(30 deg)?",
            options = listOf("0", "0.5", "1", "2"),
            correctIndex = 2,
            explanation = "sin^2(theta) + cos^2(theta) = 1 for all angles."
        ),
        McqQuestion(
            board = "NEET / Biology",
            className = "Class 12",
            subject = "Biology",
            chapter = "Cell Biology",
            topic = "Organelles",
            difficulty = DifficultyLevel.EASY,
            stem = "Which organelle is known as the powerhouse of the cell?",
            options = listOf("Ribosome", "Golgi apparatus", "Mitochondria", "Lysosome"),
            correctIndex = 2,
            explanation = "Mitochondria generate ATP via aerobic cellular respiration."
        ),
        McqQuestion(
            board = "NEET / Chemistry",
            className = "Class 11",
            subject = "Chemistry",
            chapter = "Atomic Structure",
            topic = "Quantum Numbers",
            difficulty = DifficultyLevel.MEDIUM,
            stem = "The maximum number of electrons in a shell with principal quantum number n is:",
            options = listOf("n^2", "2n", "2n^2", "4n + 2"),
            correctIndex = 2,
            explanation = "Each shell holds at most 2n^2 electrons."
        ),
        McqQuestion(
            board = "General / Competitive",
            className = "All",
            subject = "English",
            chapter = "Grammar",
            topic = "Tenses & Voice",
            difficulty = DifficultyLevel.EASY,
            stem = "Choose the correct passive voice: 'The teacher praised the student.'",
            options = listOf(
                "The student is praised by the teacher.",
                "The student was praised by the teacher.",
                "The student had praised the teacher.",
                "The student will be praised by the teacher."
            ),
            correctIndex = 1
        ),
        McqQuestion(
            board = "General / Competitive",
            className = "All",
            subject = "General Knowledge",
            chapter = "Indian Polity",
            topic = "Constitution",
            difficulty = DifficultyLevel.MEDIUM,
            stem = "Who is the ex-officio Chairman of the Rajya Sabha in India?",
            options = listOf("Prime Minister", "President", "Vice President", "Speaker of Lok Sabha"),
            correctIndex = 2
        ),
        McqQuestion(
            board = "JEE / Physics",
            className = "Class 11",
            subject = "Physics",
            chapter = "Laws of Motion",
            topic = "Momentum",
            difficulty = DifficultyLevel.MEDIUM,
            stem = "Rate of change of linear momentum of a body is directly proportional to:",
            options = listOf("Velocity", "Applied force", "Mass", "Displacement"),
            correctIndex = 1,
            explanation = "Newton's second law: F = dp/dt."
        )
    )
}
