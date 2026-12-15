package com.freeomr.scanscore.data.export

import org.junit.Assert.assertEquals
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
}
