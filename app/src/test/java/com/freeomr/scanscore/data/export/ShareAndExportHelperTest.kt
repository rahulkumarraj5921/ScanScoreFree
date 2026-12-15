package com.freeomr.scanscore.data.export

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
}
