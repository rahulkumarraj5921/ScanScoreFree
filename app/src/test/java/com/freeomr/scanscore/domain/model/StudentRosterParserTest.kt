package com.freeomr.scanscore.domain.model

import com.freeomr.scanscore.data.local.SchoolClassEntity
import com.freeomr.scanscore.data.local.StudentEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudentRosterParserTest {

    @Test
    fun parseCsvOrText_supportsHeadersBomQuotesAndReversedColumns() {
        val csv = """
            ${'\uFEFF'}Student Name,Roll No,Parent Phone
            "Verma, Aman",001,9876543210
            Priya Sharma,002,9123456789
            InvalidSingleColumn
            Rahul Kumar,001,
        """.trimIndent()

        val result = StudentRosterParser.parseCsvOrText(csv)
        assertEquals(2, result.rows.size)
        assertEquals(1, result.skippedLines)
        // Dedup by normalized roll keeps latest non-blank row and preserves existing leading zero format
        assertEquals("001", result.rows[0].rollNumber)
        assertEquals("Rahul Kumar", result.rows[0].name)
        assertEquals("002", result.rows[1].rollNumber)
        assertEquals("Priya Sharma", result.rows[1].name)
        assertEquals("9123456789", result.rows[1].parentPhone)
    }

    @Test
    fun parseCsvOrText_supportsDashTabAndSpacePasteFormats() {
        val pasted = """
            01 - Rahul Raj
            02	Priya Kumari
            03 Ankit Kumar
            1, 004, Neha Devi
        """.trimIndent()

        val result = StudentRosterParser.parseCsvOrText(pasted)
        assertEquals(4, result.rows.size)
        assertEquals(0, result.skippedLines)
        assertEquals("01" to "Rahul Raj", result.rows[0].rollNumber to result.rows[0].name)
        assertEquals("02" to "Priya Kumari", result.rows[1].rollNumber to result.rows[1].name)
        assertEquals("03" to "Ankit Kumar", result.rows[2].rollNumber to result.rows[2].name)
        assertEquals("004" to "Neha Devi", result.rows[3].rollNumber to result.rows[3].name)
    }

    @Test
    fun compareRollNumbers_sortsNumericallyBeforeLexically() {
        val sorted = listOf("10", "002", "1", "025", "5")
            .sortedWith { a, b -> StudentRosterParser.compareRollNumbers(a, b) }
        assertEquals(listOf("1", "002", "5", "10", "025"), sorted)
    }

    @Test
    fun findStudentMatch_enforcesStrictClassAndWorkspaceIsolation() {
        val cls9 = SchoolClassEntity(id = 10L, workspaceId = 2L, name = "Class 9")
        val cls10 = SchoolClassEntity(id = 11L, workspaceId = 2L, name = "Class 10")
        val personalCls = SchoolClassEntity(id = 12L, workspaceId = 1L, name = "Class 10")

        val byClass = mapOf(
            10L to listOf(
                StudentEntity(id = 1L, classId = 10L, name = "Sohan Nine", rollNumber = "005"),
                StudentEntity(id = 2L, classId = 10L, name = "Karan NineOnly", rollNumber = "009")
            ),
            11L to listOf(
                StudentEntity(id = 3L, classId = 11L, name = "Rahul Ten", rollNumber = "5"),
                StudentEntity(id = 4L, classId = 11L, name = "Pooja Ten", rollNumber = "012")
            ),
            12L to listOf(
                StudentEntity(id = 5L, classId = 12L, name = "Other Workspace Student", rollNumber = "005")
            )
        )
        val classes = listOf(cls9, cls10, personalCls)

        // Exact Class 10 match with leading-zero tolerance ("005" scanned matches "5" in Class 10, NOT Class 9 or Personal)
        val m1 = StudentRosterParser.findStudentMatch("005", workspaceId = 2L, examClassName = "Class 10", classesInWorkspace = classes, studentsByClassId = byClass)
        assertNotNull(m1)
        assertEquals("Rahul Ten", m1!!.name)

        // Class 10 exam must NOT pull Roll 009 from Class 9 when Roll 009 isn't in Class 10
        val leakCheck = StudentRosterParser.findStudentMatch("009", workspaceId = 2L, examClassName = "Class 10", classesInWorkspace = classes, studentsByClassId = byClass)
        assertNull(leakCheck)

        // Blank exam class falls back cleanly across same workspace classes only
        val blankClassMatch = StudentRosterParser.findStudentMatch("009", workspaceId = 2L, examClassName = "", classesInWorkspace = classes, studentsByClassId = byClass)
        assertNotNull(blankClassMatch)
        assertEquals("Karan NineOnly", blankClassMatch!!.name)

        // Sample CSV contains valid header + parseable rows
        val sample = StudentRosterParser.buildSampleCsvContent()
        val parsedSample = StudentRosterParser.parseCsvOrText(sample)
        assertTrue(parsedSample.rows.size >= 4)
    }
}
