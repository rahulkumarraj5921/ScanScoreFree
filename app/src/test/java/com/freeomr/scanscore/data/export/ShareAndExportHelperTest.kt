package com.freeomr.scanscore.data.export

import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.domain.model.AttendanceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareAndExportHelperTest {

    @Test
    fun `sanitizes unsafe path separators blanks and long labels safely`() {
        assertEquals("Student", ShareAndExportHelper.sanitizeFilenamePart("", "Student"))
        assertEquals("Student", ShareAndExportHelper.sanitizeFilenamePart("///...", "Student"))
        assertEquals("10_A_25", ShareAndExportHelper.sanitizeFilenamePart("10/A 25", "Student"))

        val long = ShareAndExportHelper.sanitizeFilenamePart("VeryLongStudentNameWithExtraCharacters12345", "Student")
        assertTrue(long.length <= 28)
        assertEquals("VeryLongStudentNameWithExtra", long)
    }

    @Test
    fun `validates external https links and channel deep link uri safely`() {
        assertTrue(ShareAndExportHelper.isSafeExternalUrl("https://whatsapp.com/channel/0029Vb9htA39WtBwbX0EVL2u"))
        assertTrue(ShareAndExportHelper.isSafeExternalUrl("https://www.whatsapp.com/channel/0029Vb9htA39WtBwbX0EVL2u"))
        assertTrue(ShareAndExportHelper.isSafeExternalUrl("  http://example.com  "))
        assertFalse(ShareAndExportHelper.isSafeExternalUrl("javascript:alert(1)"))
        assertFalse(ShareAndExportHelper.isSafeExternalUrl(""))

        assertEquals(
            "whatsapp://channel/0029Vb9htA39WtBwbX0EVL2u",
            ShareAndExportHelper.buildWhatsAppChannelNativeUriString(" 0029Vb9htA39WtBwbX0EVL2u ")
        )
        assertEquals(
            "whatsapp://channel/0029Vb9htA39WtBwbX0EVL2u",
            ShareAndExportHelper.buildWhatsAppChannelNativeUriString("0029Vb9htA39WtBwbX0EVL2u/../../")
        )
    }

    @Test
    fun `escapes CSV cells against formula injection and embedded quotes`() {
        assertEquals("'=1+1", ShareAndExportHelper.escapeCsvCell("=1+1"))
        assertEquals("'+cmd|' /C calc'!A0", ShareAndExportHelper.escapeCsvCell("+cmd|' /C calc'!A0"))
        assertEquals("'-SUM(A1:A2)", ShareAndExportHelper.escapeCsvCell("-SUM(A1:A2)"))
        assertEquals("'@HYPERLINK(\"\"http://x\"\")", ShareAndExportHelper.escapeCsvCell("@HYPERLINK(\"http://x\")"))
        assertEquals("Rahul \"\"Topper\"\" Kumar", ShareAndExportHelper.escapeCsvCell("Rahul \"Topper\" Kumar"))
        assertEquals("0012", ShareAndExportHelper.escapeCsvCell("0012"))
    }

    @Test
    fun `checked OMR PDF helpers scale resolution, sort scans, and classify preview rings accurately`() {
        assertEquals(1440, ReportPdfGenerator.computeCheckedOmrTargetMaxDim(32))
        assertEquals(1200, ReportPdfGenerator.computeCheckedOmrTargetMaxDim(80))
        assertEquals(1000, ReportPdfGenerator.computeCheckedOmrTargetMaxDim(200))

        val s1 = ScanResultEntity(id = 1L, examId = 1L, rollNumber = "10", studentNameSnapshot = "Aman", totalScore = 70.0)
        val s2 = ScanResultEntity(id = 2L, examId = 1L, rollNumber = "2", studentNameSnapshot = "Zoya", totalScore = 80.0)
        val s3 = ScanResultEntity(id = 3L, examId = 1L, rollNumber = "5", studentNameSnapshot = "Bina", totalScore = 90.0)
        val sAbs = ScanResultEntity(id = 4L, examId = 1L, rollNumber = "1", studentNameSnapshot = "Absent", attendanceStatus = AttendanceStatus.ABSENT.name)

        val (byRank, ranks) = ReportPdfGenerator.sortScansForCheckedExport(listOf(s1, s2, s3, sAbs), "RANK")
        assertEquals(listOf(3L, 2L, 1L), byRank.map { it.id }) // scores: 90, 80, 70
        assertEquals(1, ranks[3L])
        assertEquals(2, ranks[2L])
        assertEquals(3, ranks[1L])

        val (byRoll, _) = ReportPdfGenerator.sortScansForCheckedExport(listOf(s1, s2, s3, sAbs), "ROLL")
        assertEquals(listOf(2L, 3L, 1L), byRoll.map { it.id }) // natural numeric: 2, 5, 10

        val (byName, _) = ReportPdfGenerator.sortScansForCheckedExport(listOf(s1, s2, s3, sAbs), "NAME")
        assertEquals(listOf(1L, 3L, 2L), byName.map { it.id }) // Aman, Bina, Zoya

        // Exact parity with ScanResultScreen preview ring colors
        assertEquals(CheckedBubbleRing.MULTI_MARKED, ReportPdfGenerator.classifyCheckedBubble(0, listOf(0, 2), 0, false))
        assertEquals(CheckedBubbleRing.CORRECT, ReportPdfGenerator.classifyCheckedBubble(1, listOf(1), 1, false))
        assertEquals(CheckedBubbleRing.WRONG, ReportPdfGenerator.classifyCheckedBubble(2, listOf(2), 1, false))
        assertEquals(CheckedBubbleRing.MARKED_NO_KEY, ReportPdfGenerator.classifyCheckedBubble(0, listOf(0), null, false))
        assertEquals(CheckedBubbleRing.MISSED_KEY, ReportPdfGenerator.classifyCheckedBubble(1, listOf(2), 1, false))
        assertEquals(CheckedBubbleRing.DOUBTFUL, ReportPdfGenerator.classifyCheckedBubble(3, emptyList(), 1, true))
        assertEquals(CheckedBubbleRing.NONE, ReportPdfGenerator.classifyCheckedBubble(3, emptyList(), 1, false))
    }
}
