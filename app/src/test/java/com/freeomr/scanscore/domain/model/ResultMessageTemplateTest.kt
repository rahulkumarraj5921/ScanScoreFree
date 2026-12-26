package com.freeomr.scanscore.domain.model

import com.freeomr.scanscore.data.export.ShareAndExportHelper
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.data.local.SchoolClassEntity
import com.freeomr.scanscore.data.local.StudentEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultMessageTemplateTest {

    @Test
    fun `renders Hindi default template with localized status and omits blank coaching contact lines`() {
        val exam = ExamConfig(
            id = 7L,
            title = "Weekly Test",
            subject = "Physics",
            className = "Class 10",
            questionCount = 50
        )
        val scan = ScanResultEntity(
            id = 10L,
            examId = 7L,
            studentNameSnapshot = "राहुल कुमार",
            rollNumber = "012",
            detectedSetCode = "A",
            correctCount = 42,
            wrongCount = 6,
            skippedCount = 2,
            totalScore = 42.0,
            maxScore = 50.0,
            percentage = 84.0,
            passed = true,
            letterGrade = "A"
        )

        val msgWithoutContact = ResultMessageTemplate.renderMessage(
            template = ResultMessageTemplate.DEFAULT_TEMPLATE_HINDI,
            coachingName = "सफलता कोचिंग",
            exam = exam,
            scan = scan,
            rank = 1
        )
        assertTrue(msgWithoutContact.contains("नमस्ते राहुल कुमार,"))
        assertTrue(msgWithoutContact.contains("स्थिति: उत्तीर्ण"))
        assertFalse(msgWithoutContact.contains("संपर्क:"))
        assertFalse(msgWithoutContact.contains("पता:"))

        val msgWithContact = ResultMessageTemplate.renderMessage(
            template = ResultMessageTemplate.DEFAULT_TEMPLATE_HINDI,
            coachingName = "सफलता कोचिंग",
            exam = exam,
            scan = scan,
            rank = 1,
            coachingPhone = "9876543210",
            coachingAddress = "Main Road, Patna"
        )
        assertTrue(msgWithContact.contains("संपर्क: 9876543210"))
        assertTrue(msgWithContact.contains("पता: Main Road, Patna"))
    }

    @Test
    fun `renders English placeholders and inserts tokens strictly at cursor selection`() {
        val exam = ExamConfig(
            id = 7L,
            title = "Weekly NEET Test",
            subject = "Biology",
            className = "Batch A",
            questionCount = 50
        )
        val scan = ScanResultEntity(
            id = 10L,
            examId = 7L,
            studentNameSnapshot = "Aman Kumar",
            rollNumber = "012",
            detectedSetCode = "B",
            correctCount = 45,
            wrongCount = 3,
            skippedCount = 2,
            totalScore = 44.25,
            maxScore = 50.0,
            percentage = 88.5,
            passed = true,
            letterGrade = "A+"
        )

        val msg = ResultMessageTemplate.renderMessage(
            template = "{coaching} | {name} (Roll {roll}) | {class} {exam} ({subject}) Set {set}: {score}/{max} ({percent}%) #{rank} [{grade}] C:{correct} W:{wrong} S:{skipped} {status}",
            coachingName = "Safalta Coaching",
            exam = exam,
            scan = scan,
            rank = 2
        )
        assertEquals(
            "Safalta Coaching | Aman Kumar (Roll 012) | Batch A Weekly NEET Test (Biology) Set B: 44.25/50 (88.5%) #2 [A+] C:45 W:3 S:2 Passed",
            msg
        )

        // Cursor in the middle of text (right after "Hello, ")
        val (midText, midCursor) = ResultMessageTemplate.insertPlaceholderAtSelection("Hello, marks done", 7, 7, "{name}")
        assertEquals("Hello, {name} marks done", midText)
        assertEquals(13, midCursor)

        // Cursor immediately after comma keeps compact formatting (no forced space)
        val (csvText, csvCursor) = ResultMessageTemplate.insertPlaceholderAtSelection("Roll,", 5, 5, "{name}")
        assertEquals("Roll,{name}", csvText)
        assertEquals(11, csvCursor)

        // Replacing highlighted range
        val (repText, repCursor) = ResultMessageTemplate.insertPlaceholderAtSelection("Roll: OLD!", 6, 9, "{roll}")
        assertEquals("Roll: {roll}!", repText)
        assertEquals(12, repCursor)
    }

    @Test
    fun `normalizes SMS and WhatsApp phone numbers safely and rejects invalid values`() {
        assertEquals("9876543210", ResultMessageTemplate.normalizePhoneForSms("98765-43210"))
        assertEquals("+919876543210", ResultMessageTemplate.normalizePhoneForSms("+91 98765 43210"))
        assertNull(ResultMessageTemplate.normalizePhoneForSms("12345"))
        assertNull(ResultMessageTemplate.normalizePhoneForSms(""))

        assertEquals("919876543210", ResultMessageTemplate.normalizePhoneForWhatsApp("9876543210", "91"))
        assertEquals("919876543210", ResultMessageTemplate.normalizePhoneForWhatsApp("09876543210", "91"))
        assertEquals("14155551234", ResultMessageTemplate.normalizePhoneForWhatsApp("+1 (415) 555-1234", "91"))
        assertNull(ResultMessageTemplate.normalizePhoneForWhatsApp("abc", "91"))

        val waUrl = ShareAndExportHelper.buildWhatsAppDirectSendUrl("919876543210", "Hello 45/50")
        assertTrue(waUrl.startsWith("https://api.whatsapp.com/send?phone=919876543210&text="))
        assertTrue(waUrl.contains("Hello"))
    }

    @Test
    fun `resolves student phone strictly by workspace and matching roll number`() {
        val c9 = SchoolClassEntity(id = 1L, workspaceId = 1L, name = "Class 9")
        val c10 = SchoolClassEntity(id = 2L, workspaceId = 1L, name = "Class 10")
        val cOtherWs = SchoolClassEntity(id = 3L, workspaceId = 2L, name = "Class 10")

        val students = mapOf(
            1L to listOf(StudentEntity(id = 101L, classId = 1L, name = "Class9 Roll1", rollNumber = "01", parentPhone = "9000000009")),
            2L to listOf(StudentEntity(id = 201L, classId = 2L, name = "Class10 Roll1", rollNumber = "01", parentPhone = "9000000010")),
            3L to listOf(StudentEntity(id = 301L, classId = 3L, name = "OtherWs Roll1", rollNumber = "01", parentPhone = "9999999999"))
        )

        val scanClass10 = ScanResultEntity(id = 1L, examId = 1L, studentId = null, rollNumber = "1", studentNameSnapshot = "Class10 Roll1")
        assertEquals(
            "9000000010",
            ResultMessageTemplate.resolveStudentPhone(scanClass10, 1L, "Class 10", listOf(c9, c10, cOtherWs), students)
        )

        val staleIdScan = ScanResultEntity(id = 2L, examId = 1L, studentId = 101L, rollNumber = "99", studentNameSnapshot = "Unknown")
        assertEquals(
            "",
            ResultMessageTemplate.resolveStudentPhone(staleIdScan, 1L, "Class 10", listOf(c9, c10, cOtherWs), students)
        )
    }
}
