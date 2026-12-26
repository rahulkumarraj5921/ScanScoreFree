package com.freeomr.scanscore.domain.model

import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.data.local.SchoolClassEntity
import com.freeomr.scanscore.data.local.StudentEntity
import com.freeomr.scanscore.domain.omr.GradingEngine

enum class MessageChannel(val storageKey: String, val label: String) {
    SMS("sms", "SMS"),
    WHATSAPP("whatsapp", "WhatsApp");

    companion object {
        fun fromStorageKey(raw: String?): MessageChannel =
            entries.firstOrNull { it.storageKey.equals(raw?.trim(), ignoreCase = true) } ?: SMS
    }
}

enum class MessageLanguagePreset(val label: String, val template: String) {
    HINDI("हिंदी", ResultMessageTemplate.DEFAULT_TEMPLATE_HINDI),
    HINGLISH("Hinglish", ResultMessageTemplate.DEFAULT_TEMPLATE_HINGLISH),
    ENGLISH("English", ResultMessageTemplate.DEFAULT_TEMPLATE_ENGLISH)
}

data class MessagePlaceholder(
    val token: String,
    val label: String
)

/**
 * Pure Kotlin message template renderer, cursor-aware placeholder inserter,
 * strict class-scoped phone resolver, and phone normalizer for Play Store-safe
 * SMS / WhatsApp result messaging.
 */
object ResultMessageTemplate {

    const val DEFAULT_TEMPLATE_HINDI: String =
        "नमस्ते {name},\n" +
            "{coaching} की परीक्षा {exam} का आपका परिणाम जारी हो गया है।\n" +
            "रोल नं: {roll} | सेट: {set}\n" +
            "अंक: {score}/{max} ({percent}%) | रैंक: #{rank} | ग्रेड: {grade}\n" +
            "सही: {correct} | गलत: {wrong} | छोड़े गए: {skipped}\n" +
            "स्थिति: {status}\n" +
            "संपर्क: {phone}\n" +
            "पता: {address}"

    const val DEFAULT_TEMPLATE_HINGLISH: String =
        "Namaste {name},\n" +
            "{coaching} ke exam {exam} ka aapka result aa gaya hai.\n" +
            "Roll No: {roll} | Set: {set}\n" +
            "Marks: {score}/{max} ({percent}%) | Rank: #{rank} | Grade: {grade}\n" +
            "Sahi: {correct} | Galat: {wrong} | Chhode: {skipped}\n" +
            "Status: {status}\n" +
            "Sampark: {phone}\n" +
            "Pata: {address}"

    const val DEFAULT_TEMPLATE_ENGLISH: String =
        "Hello {name},\n" +
            "Your result for {exam} ({coaching}) is out!\n" +
            "Roll No: {roll} | Set: {set}\n" +
            "Score: {score}/{max} ({percent}%) | Rank: #{rank} | Grade: {grade}\n" +
            "Correct: {correct} | Wrong: {wrong} | Skipped: {skipped}\n" +
            "Status: {status}\n" +
            "Contact: {phone}\n" +
            "Address: {address}"

    const val DEFAULT_TEMPLATE: String = DEFAULT_TEMPLATE_HINDI

    val placeholders: List<MessagePlaceholder> = listOf(
        MessagePlaceholder("{name}", "नाम"),
        MessagePlaceholder("{roll}", "रोल नं"),
        MessagePlaceholder("{score}", "अंक"),
        MessagePlaceholder("{max}", "पूर्णांक"),
        MessagePlaceholder("{percent}", "%"),
        MessagePlaceholder("{rank}", "रैंक"),
        MessagePlaceholder("{grade}", "ग्रेड"),
        MessagePlaceholder("{status}", "स्थिति"),
        MessagePlaceholder("{correct}", "सही"),
        MessagePlaceholder("{wrong}", "गलत"),
        MessagePlaceholder("{skipped}", "छोड़े"),
        MessagePlaceholder("{set}", "सेट"),
        MessagePlaceholder("{exam}", "परीक्षा"),
        MessagePlaceholder("{subject}", "विषय"),
        MessagePlaceholder("{class}", "कक्षा"),
        MessagePlaceholder("{coaching}", "कोचिंग"),
        MessagePlaceholder("{phone}", "फ़ोन"),
        MessagePlaceholder("{address}", "पता")
    )

    private fun containsDevanagari(text: String): Boolean =
        text.any { it in '\u0900'..'\u097F' }

    /**
     * Inserts a placeholder token exactly at the current cursor/selection range
     * instead of appending to the end of the template, returning updated text and cursor index.
     */
    fun insertPlaceholderAtSelection(
        text: String,
        selStart: Int,
        selEnd: Int,
        token: String
    ): Pair<String, Int> {
        val start = minOf(selStart, selEnd).coerceIn(0, text.length)
        val end = maxOf(selStart, selEnd).coerceIn(0, text.length)
        val before = text.substring(0, start)
        val after = text.substring(end)

        val needLeadingSpace = before.isNotEmpty() && !before.last().isWhitespace() &&
            before.last() !in charArrayOf('(', '[', '{', ':', ',', '/', '|', '-')
        val needTrailingSpace = after.isNotEmpty() && !after.first().isWhitespace() &&
            after.first() !in charArrayOf(')', ']', '}', '.', ',', '!', '?', ':', ';', '/', '|', '-')

        val inserted = buildString {
            if (needLeadingSpace) append(' ')
            append(token)
            if (needTrailingSpace) append(' ')
        }
        val newText = before + inserted + after
        val cursorAfterToken = start + (if (needLeadingSpace) 1 else 0) + token.length
        return newText to cursorAfterToken
    }

    fun renderMessage(
        template: String,
        coachingName: String,
        exam: ExamConfig,
        scan: ScanResultEntity,
        rank: Int,
        coachingPhone: String = "",
        coachingAddress: String = ""
    ): String {
        val effectiveTemplate = template.ifBlank { DEFAULT_TEMPLATE_HINDI }
        val isHindi = containsDevanagari(effectiveTemplate)
        val cleanCoaching = coachingName.trim().ifBlank { "ScanScore Free" }
        val cleanName = scan.studentNameSnapshot.trim().ifBlank { if (isHindi) "छात्र" else "Student" }
        val cleanRoll = scan.rollNumber.trim().ifBlank { "-" }
        val cleanClass = exam.className.trim().ifBlank { "-" }
        val cleanSubject = exam.subject.trim().ifBlank { if (isHindi) "सामान्य" else "General" }
        val cleanExam = exam.title.trim().ifBlank { if (isHindi) "OMR परीक्षा" else "OMR Test" }
        val cleanPhone = coachingPhone.trim()
        val cleanAddress = coachingAddress.trim()
        val statusText = when {
            isHindi && scan.passed -> "उत्तीर्ण"
            isHindi && !scan.passed -> "सुधार आवश्यक"
            scan.passed -> "Passed"
            else -> "Needs Improvement"
        }
        val rankText = if (rank > 0) rank.toString() else "-"

        val values = mapOf(
            "{coaching}" to cleanCoaching,
            "{name}" to cleanName,
            "{roll}" to cleanRoll,
            "{exam}" to cleanExam,
            "{subject}" to cleanSubject,
            "{class}" to cleanClass,
            "{set}" to scan.detectedSetCode.ifBlank { "A" },
            "{score}" to GradingEngine.formatScore(scan.totalScore),
            "{max}" to GradingEngine.formatScore(scan.maxScore),
            "{percent}" to GradingEngine.formatScore(scan.percentage),
            "{grade}" to scan.letterGrade.ifBlank { "-" },
            "{rank}" to rankText,
            "{correct}" to scan.correctCount.toString(),
            "{wrong}" to scan.wrongCount.toString(),
            "{skipped}" to scan.skippedCount.toString(),
            "{status}" to statusText,
            "{phone}" to cleanPhone,
            "{address}" to cleanAddress
        )

        val cleanedLines = ArrayList<String>()
        for (rawLine in effectiveTemplate.lines()) {
            val onlyMissingPhone = rawLine.contains("{phone}") && cleanPhone.isEmpty() && !rawLine.contains("{name}") && !rawLine.contains("{score}")
            val onlyMissingAddress = rawLine.contains("{address}") && cleanAddress.isEmpty() && !rawLine.contains("{name}") && !rawLine.contains("{score}")
            if (onlyMissingPhone || onlyMissingAddress) {
                continue
            }
            var line = rawLine
            for ((token, replacement) in values) {
                line = line.replace(token, replacement)
            }
            cleanedLines.add(line.trimEnd())
        }
        return cleanedLines.joinToString("\n").trim()
    }

    /**
     * Strict phone resolver: verifies scan.studentId still matches the scanned roll inside the
     * current workspace, or falls back to class-scoped StudentRosterParser.findStudentMatch.
     * Never guesses a phone number from a different student/class.
     */
    fun resolveStudentPhone(
        scan: ScanResultEntity,
        workspaceId: Long,
        examClassName: String,
        classesInWorkspace: List<SchoolClassEntity>,
        studentsByClassId: Map<Long, List<StudentEntity>>
    ): String {
        val workspaceClassIds = classesInWorkspace
            .filter { it.workspaceId == workspaceId }
            .map { it.id }
            .toSet()

        val idMatch = scan.studentId?.let { sid ->
            workspaceClassIds.asSequence()
                .flatMap { cid -> studentsByClassId[cid].orEmpty().asSequence() }
                .firstOrNull { st ->
                    st.id == sid && (scan.rollNumber.isBlank() || StudentRosterParser.rollsMatch(st.rollNumber, scan.rollNumber))
                }
        }
        if (idMatch != null && idMatch.parentPhone.isNotBlank()) {
            return idMatch.parentPhone.trim()
        }

        val rollMatch = StudentRosterParser.findStudentMatch(
            scannedRoll = scan.rollNumber,
            workspaceId = workspaceId,
            examClassName = examClassName,
            classesInWorkspace = classesInWorkspace,
            studentsByClassId = studentsByClassId
        )
        return rollMatch?.parentPhone?.trim().orEmpty()
    }

    fun normalizePhoneForSms(rawPhone: String): String? {
        val trimmed = rawPhone.trim()
        if (trimmed.isEmpty()) return null
        val hasLeadingPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length !in 7..15) return null
        return if (hasLeadingPlus) "+$digits" else digits
    }

    fun normalizePhoneForWhatsApp(rawPhone: String, defaultCountryCode: String = "91"): String? {
        val trimmed = rawPhone.trim()
        if (trimmed.isEmpty()) return null
        val cc = defaultCountryCode.filter { it.isDigit() }.ifBlank { "91" }
        val digits = trimmed.filter { it.isDigit() }
        return when {
            digits.length < 7 || digits.length > 15 -> null
            trimmed.startsWith("+") -> digits
            digits.length == 10 -> "$cc$digits"
            digits.length == 11 && digits.startsWith("0") -> "$cc${digits.substring(1)}"
            else -> digits
        }
    }

    fun isValidPhoneForChannel(
        rawPhone: String,
        channel: MessageChannel,
        defaultCountryCode: String = "91"
    ): Boolean = when (channel) {
        MessageChannel.SMS -> normalizePhoneForSms(rawPhone) != null
        MessageChannel.WHATSAPP -> normalizePhoneForWhatsApp(rawPhone, defaultCountryCode) != null
    }

    fun sanitizeCountryCode(raw: String): String =
        raw.filter { it.isDigit() }.take(4).ifBlank { "91" }
}
