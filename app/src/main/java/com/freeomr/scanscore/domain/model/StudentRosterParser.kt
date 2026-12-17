package com.freeomr.scanscore.domain.model

import com.freeomr.scanscore.data.local.SchoolClassEntity
import com.freeomr.scanscore.data.local.StudentEntity

data class ParsedStudentRow(
    val rollNumber: String,
    val name: String,
    val parentPhone: String = ""
)

data class RosterParseResult(
    val rows: List<ParsedStudentRow>,
    val skippedLines: Int,
    val detectedFormat: String
)

/**
 * Offline CSV / bulk-text parser and class-scoped roll matcher for student directories.
 */
object StudentRosterParser {

    fun normalizeRollNumber(roll: String): String {
        return roll.trim().replace(" ", "")
    }

    fun stripLeadingZeros(roll: String): String {
        val clean = normalizeRollNumber(roll)
        if (clean.isEmpty()) return ""
        return clean.trimStart('0').ifEmpty { "0" }
    }

    fun rollsMatch(rollA: String, rollB: String): Boolean {
        val cleanA = normalizeRollNumber(rollA)
        val cleanB = normalizeRollNumber(rollB)
        if (cleanA.isEmpty() || cleanB.isEmpty()) return false
        if (cleanA.equals(cleanB, ignoreCase = true)) return true
        return stripLeadingZeros(cleanA).equals(stripLeadingZeros(cleanB), ignoreCase = true)
    }

    fun compareRollNumbers(a: String, b: String): Int {
        val cleanA = normalizeRollNumber(a)
        val cleanB = normalizeRollNumber(b)
        val numA = cleanA.toLongOrNull()
        val numB = cleanB.toLongOrNull()
        if (numA != null && numB != null) {
            val cmp = numA.compareTo(numB)
            if (cmp != 0) return cmp
        }
        return cleanA.compareTo(cleanB, ignoreCase = true)
    }

    /**
     * Resolves a student record strictly scoped by workspace and, when specified on the exam,
     * the matching Class/Batch name so Roll "01" from Class 9 never leaks into Class 10 results.
     */
    fun findStudentMatch(
        scannedRoll: String,
        workspaceId: Long,
        examClassName: String,
        classesInWorkspace: List<SchoolClassEntity>,
        studentsByClassId: Map<Long, List<StudentEntity>>
    ): StudentEntity? {
        val cleanRoll = normalizeRollNumber(scannedRoll)
        if (cleanRoll.isEmpty()) return null

        val trimmedClass = examClassName.trim()
        val workspaceClasses = classesInWorkspace.filter { it.workspaceId == workspaceId }
        val matchingNamedClasses = if (trimmedClass.isNotEmpty()) {
            workspaceClasses.filter { it.name.trim().equals(trimmedClass, ignoreCase = true) }
        } else {
            emptyList()
        }

        val candidateClasses = when {
            trimmedClass.isNotEmpty() && matchingNamedClasses.isNotEmpty() -> matchingNamedClasses
            else -> workspaceClasses
        }

        val candidateStudents = candidateClasses.flatMap { cls ->
            studentsByClassId[cls.id].orEmpty()
        }

        // Exact roll match first (e.g. "005" == "005"), then leading-zero stripped match ("005" == "5")
        return candidateStudents.firstOrNull {
            normalizeRollNumber(it.rollNumber).equals(cleanRoll, ignoreCase = true)
        } ?: candidateStudents.firstOrNull {
            rollsMatch(it.rollNumber, cleanRoll)
        }
    }

    fun parseCsvOrText(rawInput: String): RosterParseResult {
        val cleanedInput = rawInput.removePrefix("\uFEFF")
        val lines = cleanedInput.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (lines.isEmpty()) {
            return RosterParseResult(emptyList(), skippedLines = 0, detectedFormat = "Empty")
        }

        var rollColIdx = 0
        var nameColIdx = 1
        var phoneColIdx = 2
        var startIdx = 0
        var detectedFormat = "Auto (Roll, Name)"

        val firstTokens = splitFlexibleLine(lines.first())
        if (looksLikeHeader(firstTokens)) {
            startIdx = 1
            val mapped = detectHeaderColumns(firstTokens)
            rollColIdx = mapped.rollIdx
            nameColIdx = mapped.nameIdx
            phoneColIdx = mapped.phoneIdx
            detectedFormat = "Header CSV (${firstTokens.joinToString(" | ")})"
        }

        val parsed = LinkedHashMap<String, ParsedStudentRow>()
        var skipped = 0

        for (i in startIdx until lines.size) {
            val line = lines[i]
            val parts = splitFlexibleLine(line)
            if (parts.size < 2) {
                skipped++
                continue
            }

            val rowCandidate = if (startIdx == 1) {
                extractWithColumnMap(parts, rollColIdx, nameColIdx, phoneColIdx)
            } else {
                extractHeuristic(parts)
            }

            if (rowCandidate == null) {
                skipped++
                continue
            }

            val dedupKey = stripLeadingZeros(rowCandidate.rollNumber).ifEmpty { rowCandidate.rollNumber.lowercase() }
            parsed[dedupKey] = rowCandidate
        }

        return RosterParseResult(
            rows = parsed.values.toList(),
            skippedLines = skipped,
            detectedFormat = detectedFormat
        )
    }

    fun buildSampleCsvContent(): String = buildString {
        appendLine("Roll No,Student Name,Parent Phone")
        appendLine("001,Rahul Kumar,9876543210")
        appendLine("002,Priya Sharma,9876543211")
        appendLine("003,Aman Verma,9876543212")
        appendLine("004,Neha Kumari,")
    }

    private data class HeaderMap(val rollIdx: Int, val nameIdx: Int, val phoneIdx: Int)

    private fun detectHeaderColumns(tokens: List<String>): HeaderMap {
        var rollIdx = -1
        var nameIdx = -1
        var phoneIdx = -1
        tokens.forEachIndexed { idx, raw ->
            val t = raw.lowercase().replace("_", "").replace(" ", "").replace(".", "")
            when {
                rollIdx == -1 && (t.contains("roll") || t == "regno" || t == "id") -> rollIdx = idx
                nameIdx == -1 && (t.contains("name") || t == "student") -> nameIdx = idx
                phoneIdx == -1 && (t.contains("phone") || t.contains("mobile") || t.contains("whatsapp") || t.contains("contact")) -> phoneIdx = idx
            }
        }
        if (rollIdx == -1 && nameIdx >= 0) {
            rollIdx = if (nameIdx == 0) 1 else 0
        }
        if (nameIdx == -1 && rollIdx >= 0) {
            nameIdx = if (rollIdx == 0) 1 else 0
        }
        if (rollIdx == -1) rollIdx = 0
        if (nameIdx == -1) nameIdx = 1
        return HeaderMap(rollIdx, nameIdx, phoneIdx)
    }

    private fun looksLikeHeader(tokens: List<String>): Boolean {
        if (tokens.size < 2) return false
        val joined = tokens.joinToString(" ").lowercase()
        val hasRollKeyword = joined.contains("roll") || joined.contains("reg")
        val hasNameKeyword = joined.contains("name") || joined.contains("student")
        return hasRollKeyword && hasNameKeyword
    }

    private fun extractWithColumnMap(
        parts: List<String>,
        rollIdx: Int,
        nameIdx: Int,
        phoneIdx: Int
    ): ParsedStudentRow? {
        val rawRoll = parts.getOrNull(rollIdx)?.trim().orEmpty()
        val rawName = parts.getOrNull(nameIdx)?.trim().orEmpty()
        val cleanRoll = normalizeRollNumber(rawRoll)
        if (cleanRoll.isEmpty() || rawName.isEmpty()) return null
        val phone = if (phoneIdx in parts.indices) sanitizePhone(parts[phoneIdx]) else ""
        return ParsedStudentRow(
            rollNumber = cleanRoll,
            name = rawName,
            parentPhone = phone
        )
    }

    private fun extractHeuristic(parts: List<String>): ParsedStudentRow? {
        if (parts.size < 2) return null
        val first = parts[0].trim()
        val second = parts[1].trim()

        // If 3 columns start with serial no + roll + name (e.g. "1, 001, Rahul Kumar")
        if (parts.size >= 3 && first.all { it.isDigit() } && second.any { it.isDigit() } && parts[2].any { it.isLetter() }) {
            val roll = normalizeRollNumber(second)
            val name = parts[2].trim()
            val phone = parts.getOrNull(3)?.let(::sanitizePhone).orEmpty()
            if (roll.isNotEmpty() && name.isNotEmpty()) {
                return ParsedStudentRow(roll, name, phone)
            }
        }

        // Handle "Name, RollNo" vs "RollNo, Name"
        val firstIsRoll = looksLikeRollToken(first)
        val secondIsRoll = looksLikeRollToken(second)
        return when {
            firstIsRoll && !secondIsRoll -> {
                val roll = normalizeRollNumber(first)
                val phone = parts.getOrNull(2)?.let(::sanitizePhone).orEmpty()
                if (roll.isNotEmpty() && second.isNotEmpty()) ParsedStudentRow(roll, second, phone) else null
            }
            !firstIsRoll && secondIsRoll -> {
                val roll = normalizeRollNumber(second)
                val phone = parts.getOrNull(2)?.let(::sanitizePhone).orEmpty()
                if (roll.isNotEmpty() && first.isNotEmpty()) ParsedStudentRow(roll, first, phone) else null
            }
            firstIsRoll && secondIsRoll -> {
                val roll = normalizeRollNumber(first)
                val name = parts.getOrNull(2)?.trim().takeIf { !it.isNullOrEmpty() } ?: second
                ParsedStudentRow(roll, name, "")
            }
            else -> {
                val roll = normalizeRollNumber(first)
                val phone = parts.getOrNull(2)?.let(::sanitizePhone).orEmpty()
                if (roll.isNotEmpty() && second.isNotEmpty()) ParsedStudentRow(roll, second, phone) else null
            }
        }
    }

    private fun looksLikeRollToken(token: String): Boolean {
        val clean = token.trim().replace(" ", "")
        if (clean.isEmpty() || clean.length > 14) return false
        val digitCount = clean.count { it.isDigit() }
        val letterCount = clean.count { it.isLetter() }
        return digitCount > 0 && digitCount >= letterCount
    }

    private fun sanitizePhone(raw: String): String {
        return raw.trim().filter { it.isDigit() || it == '+' }.take(16)
    }

    private fun splitFlexibleLine(line: String): List<String> {
        // Primary delimiters: comma CSV (with quoted fields), tab, semicolon, pipe
        if (line.contains(',') || line.contains('\t') || line.contains(';') || line.contains('|')) {
            val delimiter = when {
                line.contains('\t') -> '\t'
                line.contains(',') -> ','
                line.contains(';') -> ';'
                else -> '|'
            }
            return parseDelimitedCsvLine(line, delimiter)
        }

        // Fallback for pasted lines like "001 - Rahul Kumar" or "001 Rahul Kumar"
        val dashIdx = line.indexOf('-')
        if (dashIdx > 0 && dashIdx < line.lastIndex) {
            val left = line.substring(0, dashIdx).trim()
            val right = line.substring(dashIdx + 1).trim()
            if (left.isNotEmpty() && right.isNotEmpty()) return listOf(left, right)
        }

        val firstSpace = line.indexOfFirst { it.isWhitespace() }
        if (firstSpace > 0 && firstSpace < line.lastIndex) {
            val left = line.substring(0, firstSpace).trim()
            val right = line.substring(firstSpace + 1).trim()
            if (left.isNotEmpty() && right.isNotEmpty()) return listOf(left, right)
        }
        return listOf(line)
    }

    private fun parseDelimitedCsvLine(line: String, delimiter: Char): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == delimiter && !inQuotes -> {
                    out.add(sb.toString().trim())
                    sb.clear()
                }
                else -> sb.append(c)
            }
            i++
        }
        out.add(sb.toString().trim())
        return out
    }
}
