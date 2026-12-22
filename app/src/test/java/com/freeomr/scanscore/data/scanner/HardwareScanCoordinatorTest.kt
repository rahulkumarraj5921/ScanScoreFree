package com.freeomr.scanscore.data.scanner

import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.domain.model.ExamConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareScanCoordinatorTest {

    @Test
    fun bindExam_preservesDiscoveredScannersAndResetsIdleErrorState() {
        val scanner = DiscoveredEsclScanner(
            id = "http://192.168.1.50:80/eSCL",
            name = "Office ADF Printer",
            hostAddress = "192.168.1.50",
            baseUrl = "http://192.168.1.50:80/eSCL",
            capabilities = EsclScannerCapabilities(
                makeAndModel = "Office ADF",
                adf = EsclSourceCapabilities(),
                platen = EsclSourceCapabilities()
            )
        )
        HardwareScanCoordinator.selectScanner(scanner)
        HardwareScanCoordinator.bindExam(101L)
        val afterBind = HardwareScanCoordinator.state.value
        assertEquals(101L, afterBind.activeExamId)
        assertEquals(scanner, afterBind.selectedScanner)
        assertEquals(EsclInputSource.ADF, afterBind.selectedSource)
        assertNull(afterBind.liveErrorText)
    }

    @Test
    fun togglesAndAudienceChanges_updateCoordinatorStateCleanly() {
        HardwareScanCoordinator.setSplitTwoPerA4(true)
        HardwareScanCoordinator.setAutoGeneratePdf(false)
        HardwareScanCoordinator.setAutoPdfAudience("ALL")
        val updated = HardwareScanCoordinator.state.value
        assertTrue(updated.splitTwoPerA4)
        assertFalse(updated.autoGeneratePdf)
        assertEquals("ALL", updated.autoPdfAudience)

        // Reset defaults
        HardwareScanCoordinator.setSplitTwoPerA4(false)
        HardwareScanCoordinator.setAutoGeneratePdf(true)
        HardwareScanCoordinator.setAutoPdfAudience("CLASS")
        HardwareScanCoordinator.consumePendingAutoPdf()
        assertNull(HardwareScanCoordinator.state.value.pendingAutoPdf)
    }

    @Test
    fun completeBatch_suppressesAutoPdfWhenAnySheetSkippedAndTriggersWhenComplete() {
        val exam = ExamConfig(id = 77L, title = "Weekly Test", subject = "Math")
        val dummyScans = List(31) { idx ->
            ScanResultEntity(id = (idx + 1).toLong(), examId = 77L, rollNumber = "${100 + idx}")
        }
        HardwareScanCoordinator.setAutoGeneratePdf(true)
        HardwareScanCoordinator.setAutoPdfAudience("CLASS")
        HardwareScanCoordinator.consumePendingAutoPdf()

        // 32 pages pulled, 31 graded, 1 failed -> MUST surface error text and NOT auto-launch PDF over warning
        HardwareScanCoordinator.completeBatch(
            exam,
            BatchScanSummary(
                sourceLabel = "Canon ADF",
                totalInputPages = 32,
                evaluatedSheets = 32,
                savedCount = 31,
                failedNotes = listOf("Sheet #14: Corner marks could not be aligned cleanly"),
                savedScans = dummyScans
            )
        )
        val partialState = HardwareScanCoordinator.state.value
        assertNull("Auto-PDF must wait so skipped sheet error is shown", partialState.pendingAutoPdf)
        assertNotNull(partialState.liveErrorText)
        assertEquals(31, partialState.lastSummary?.savedCount)

        // All 32 pages cleanly graded -> clears error text and triggers auto-PDF
        val fullScans = dummyScans + ScanResultEntity(id = 32L, examId = 77L, rollNumber = "131")
        HardwareScanCoordinator.completeBatch(
            exam,
            BatchScanSummary(
                sourceLabel = "Canon ADF",
                totalInputPages = 32,
                evaluatedSheets = 32,
                savedCount = 32,
                failedNotes = emptyList(),
                savedScans = fullScans
            )
        )
        val cleanState = HardwareScanCoordinator.state.value
        assertNull(cleanState.liveErrorText)
        assertEquals(32, cleanState.pendingAutoPdf?.batchScans?.size)
        HardwareScanCoordinator.consumePendingAutoPdf()
    }

    @Test
    fun completeBatch_reportsSkippedDuplicatesAndExportsCleanDeduplicatedPdf() {
        val exam = ExamConfig(id = 88L, title = "Class Test", subject = "Science")
        val uniqueScans = List(30) { idx ->
            ScanResultEntity(id = (idx + 1).toLong(), examId = 88L, rollNumber = "${201 + idx}")
        }
        HardwareScanCoordinator.setAutoGeneratePdf(true)
        HardwareScanCoordinator.setAutoPdfAudience("CLASS")
        HardwareScanCoordinator.consumePendingAutoPdf()

        HardwareScanCoordinator.completeBatch(
            exam = exam,
            summary = BatchScanSummary(
                sourceLabel = "HP ADF",
                totalInputPages = 32,
                evaluatedSheets = 32,
                savedCount = 30,
                failedNotes = emptyList(),
                savedScans = uniqueScans,
                duplicateCount = 2,
                duplicateNotes = listOf("Sheet #10: Duplicate of Sheet #9 (Roll 209, Set A)")
            )
        )
        val state = HardwareScanCoordinator.state.value
        assertNull(state.liveErrorText)
        assertEquals(2, state.lastSummary?.duplicateCount)
        assertEquals(30, state.pendingAutoPdf?.batchScans?.size)
        assertTrue(state.liveStatus.contains("2 duplicate skipped"))
        HardwareScanCoordinator.consumePendingAutoPdf()
    }
}
