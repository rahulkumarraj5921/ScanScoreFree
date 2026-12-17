package com.freeomr.scanscore.data.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
