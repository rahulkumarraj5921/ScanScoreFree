package com.freeomr.scanscore.data.scanner

import com.freeomr.scanscore.domain.model.BubbleState
import com.freeomr.scanscore.domain.model.NormalizedPoint
import com.freeomr.scanscore.domain.model.OmrReadResult
import com.freeomr.scanscore.domain.model.QuestionBubbleRead
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class EsclProtocolTest {

    @Test
    fun `parses Mopria eSCL ScannerCapabilities with ADF and Platen cleanly and picks 300 DPI RGB JPEG`() {
        val sampleXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <scan:ScannerCapabilities xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm" xmlns:scan="http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05">
              <pwg:Version>2.62</pwg:Version>
              <pwg:MakeAndModel>HP LaserJet Pro MFP M428fdw</pwg:MakeAndModel>
              <pwg:SerialNumber>VNC4K12345</pwg:SerialNumber>
              <scan:Platen>
                <scan:PlatenInputCaps>
                  <scan:MinWidth>16</scan:MinWidth>
                  <scan:MaxWidth>2550</scan:MaxWidth>
                  <scan:MinHeight>16</scan:MinHeight>
                  <scan:MaxHeight>3508</scan:MaxHeight>
                  <scan:SettingProfiles>
                    <scan:SettingProfile>
                      <scan:ColorModes>
                        <scan:ColorMode>Grayscale8</scan:ColorMode>
                        <scan:ColorMode>RGB24</scan:ColorMode>
                      </scan:ColorModes>
                      <scan:DocumentFormats>
                        <pwg:DocumentFormat>application/pdf</pwg:DocumentFormat>
                        <pwg:DocumentFormat>image/jpeg</pwg:DocumentFormat>
                      </scan:DocumentFormats>
                      <scan:SupportedResolutions>
                        <scan:DiscreteResolutions>
                          <scan:DiscreteResolution>
                            <scan:XResolution>200</scan:XResolution>
                            <scan:YResolution>200</scan:YResolution>
                          </scan:DiscreteResolution>
                          <scan:DiscreteResolution>
                            <scan:XResolution>300</scan:XResolution>
                            <scan:YResolution>300</scan:YResolution>
                          </scan:DiscreteResolution>
                        </scan:DiscreteResolutions>
                      </scan:SupportedResolutions>
                    </scan:SettingProfile>
                  </scan:SettingProfiles>
                </scan:PlatenInputCaps>
              </scan:Platen>
              <scan:Adf>
                <scan:AdfSimplexInputCaps>
                  <scan:MinWidth>16</scan:MinWidth>
                  <scan:MaxWidth>2550</scan:MaxWidth>
                  <scan:MinHeight>16</scan:MinHeight>
                  <scan:MaxHeight>4200</scan:MaxHeight>
                  <scan:SettingProfiles>
                    <scan:SettingProfile>
                      <scan:ColorModes>
                        <scan:ColorMode>RGB24</scan:ColorMode>
                      </scan:ColorModes>
                      <scan:DocumentFormats>
                        <pwg:DocumentFormat>image/jpeg</pwg:DocumentFormat>
                      </scan:DocumentFormats>
                      <scan:SupportedResolutions>
                        <scan:DiscreteResolutions>
                          <scan:DiscreteResolution>
                            <scan:XResolution>150</scan:XResolution>
                            <scan:YResolution>150</scan:YResolution>
                          </scan:DiscreteResolution>
                          <scan:DiscreteResolution>
                            <scan:XResolution>300</scan:XResolution>
                            <scan:YResolution>300</scan:YResolution>
                          </scan:DiscreteResolution>
                          <scan:DiscreteResolution>
                            <scan:XResolution>600</scan:XResolution>
                            <scan:YResolution>600</scan:YResolution>
                          </scan:DiscreteResolution>
                        </scan:DiscreteResolutions>
                      </scan:SupportedResolutions>
                    </scan:SettingProfile>
                  </scan:SettingProfiles>
                </scan:AdfSimplexInputCaps>
                <scan:AdfOptions>
                  <scan:AdfOption>Duplex</scan:AdfOption>
                </scan:AdfOptions>
              </scan:Adf>
            </scan:ScannerCapabilities>
        """.trimIndent()

        val caps = EsclProtocol.parseCapabilitiesXml(sampleXml)
        assertEquals("HP LaserJet Pro MFP M428fdw", caps.makeAndModel)
        assertEquals("VNC4K12345", caps.serialNumber)
        assertNotNull(caps.platen)
        assertNotNull(caps.adf)
        assertTrue(caps.adfSupportsDuplex)

        val adfCfg = EsclProtocol.pickScanConfig(caps, EsclInputSource.ADF)
        assertEquals(EsclInputSource.ADF, adfCfg.inputSource)
        assertEquals(300, adfCfg.dpi)
        assertEquals("RGB24", adfCfg.colorMode)
        assertEquals("image/jpeg", adfCfg.documentFormat)
        assertEquals(2550, adfCfg.widthUnits)
        assertEquals(3550, adfCfg.heightUnits)

        val settingsXml = EsclProtocol.buildScanSettingsXml(adfCfg)
        assertTrue(settingsXml.contains("<pwg:InputSource>Feeder</pwg:InputSource>"))
        assertTrue(settingsXml.contains("<scan:Duplex>false</scan:Duplex>"))
        assertTrue(settingsXml.contains("<scan:XResolution>300</scan:XResolution>"))
        assertTrue(settingsXml.contains("<scan:ColorMode>RGB24</scan:ColorMode>"))

        val simplexOnlyCaps = caps.copy(adfSupportsDuplex = false)
        val simplexCfg = EsclProtocol.pickScanConfig(simplexOnlyCaps, EsclInputSource.ADF)
        assertFalse(EsclProtocol.buildScanSettingsXml(simplexCfg).contains("Duplex"))
    }

    @Test
    fun `parses ScannerStatus ADF loaded empty and jam states accurately`() {
        val loaded = EsclProtocol.parseStatusXml(
            "<scan:ScannerStatus xmlns:pwg=\"http://www.pwg.org/schemas/2010/12/sm\" xmlns:scan=\"http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05\"><pwg:State>Idle</pwg:State><scan:AdfState>ScannerAdfLoaded</scan:AdfState></scan:ScannerStatus>"
        )
        assertTrue(loaded.isAdfLoaded)
        assertFalse(loaded.isAdfEmpty)
        assertFalse(loaded.hasAdfError)

        val empty = EsclProtocol.parseStatusXml(
            "<scan:ScannerStatus xmlns:pwg=\"http://www.pwg.org/schemas/2010/12/sm\" xmlns:scan=\"http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05\"><pwg:State>Idle</pwg:State><scan:AdfState>ScannerAdfEmpty</scan:AdfState></scan:ScannerStatus>"
        )
        assertTrue(empty.isAdfEmpty)

        val jam = EsclProtocol.parseStatusXml(
            "<scan:ScannerStatus xmlns:pwg=\"http://www.pwg.org/schemas/2010/12/sm\" xmlns:scan=\"http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05\"><pwg:State>Stopped</pwg:State><scan:AdfState>ScannerAdfJam</scan:AdfState></scan:ScannerStatus>"
        )
        assertTrue(jam.hasAdfError)
    }

    @Test
    fun `normalizes manual printer IPs ports paths and ScanJob Location headers safely`() {
        val cands = EsclProtocol.candidateUrlsForManualHost("192.168.1.45")
        assertEquals("http://192.168.1.45/eSCL", cands.first())
        assertTrue("http://192.168.1.45:8080/eSCL" in cands)
        assertTrue("https://192.168.1.45/eSCL" in cands)

        assertEquals(
            "http://192.168.1.45:8080/eSCL/ScanJobs/42",
            EsclProtocol.resolveJobLocationUrl("http://192.168.1.45:8080/eSCL/ScanJobs", "/eSCL/ScanJobs/42")
        )
        assertEquals(
            "http://192.168.1.45:8080/eSCL/ScanJobs/42",
            EsclProtocol.resolveJobLocationUrl("http://192.168.1.45:8080/eSCL/ScanJobs", "42")
        )
        var rejectedCrossOrigin = false
        try {
            EsclProtocol.resolveJobLocationUrl("http://192.168.1.45:8080/eSCL/ScanJobs", "http://169.254.169.254/latest/meta-data/")
        } catch (_: SecurityException) {
            rejectedCrossOrigin = true
        }
        assertTrue("Expected cross-origin Location header hijack to be rejected", rejectedCrossOrigin)
    }

    @Test
    fun `executes full multi-page ADF eSCL job over HTTP with 503 warmup retry and 404 completion`() = runBlocking {
        val page1Bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0x03)
        val page2Bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x04, 0x05, 0x06)
        val docPullCount = AtomicInteger(0)
        val deleteCalled = AtomicBoolean(false)
        val running = AtomicBoolean(true)

        val capsXml = """
            <scan:ScannerCapabilities xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm" xmlns:scan="http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05">
              <pwg:MakeAndModel>Test Epson ADF Wi-Fi</pwg:MakeAndModel>
              <scan:Adf><scan:AdfSimplexInputCaps><scan:MaxWidth>2550</scan:MaxWidth><scan:MaxHeight>3508</scan:MaxHeight></scan:AdfSimplexInputCaps></scan:Adf>
            </scan:ScannerCapabilities>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val statusXml = """
            <scan:ScannerStatus xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm" xmlns:scan="http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05">
              <pwg:State>Idle</pwg:State>
              <scan:AdfState>ScannerAdfLoaded</scan:AdfState>
            </scan:ScannerStatus>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(isDaemon = true) {
            while (running.get()) {
                val client = runCatching { serverSocket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    client.use { sock ->
                        val input = BufferedInputStream(sock.getInputStream())
                        val out = sock.getOutputStream()
                        val headerSb = StringBuilder()
                        var prev4 = 0
                        while (true) {
                            val b = input.read()
                            if (b == -1) break
                            headerSb.append(b.toChar())
                            prev4 = ((prev4 shl 8) or (b and 0xFF))
                            if (prev4 == 0x0D0A0D0A) break
                        }
                        val lines = headerSb.toString().split("\r\n")
                        val requestLine = lines.firstOrNull().orEmpty().split(' ')
                        val method = requestLine.getOrElse(0) { "" }
                        val path = requestLine.getOrElse(1) { "" }
                        val contentLength = lines.firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
                        if (contentLength > 0) {
                            val skipped = ByteArray(contentLength)
                            var read = 0
                            while (read < contentLength) {
                                val r = input.read(skipped, read, contentLength - read)
                                if (r <= 0) break
                                read += r
                            }
                        }

                        fun writeHttp(status: String, headers: String, body: ByteArray) {
                            val hdr = "HTTP/1.1 $status\r\n${headers}Content-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                            out.write(hdr.toByteArray(Charsets.US_ASCII))
                            if (body.isNotEmpty()) out.write(body)
                            out.flush()
                        }

                        when {
                            method == "GET" && path == "/eSCL/ScannerCapabilities" ->
                                writeHttp("200 OK", "Content-Type: text/xml\r\n", capsXml)
                            method == "GET" && path == "/eSCL/ScannerStatus" ->
                                writeHttp("200 OK", "Content-Type: text/xml\r\n", statusXml)
                            method == "POST" && path == "/eSCL/ScanJobs" ->
                                writeHttp("201 Created", "Location: /eSCL/ScanJobs/99\r\n", ByteArray(0))
                            method == "GET" && path == "/eSCL/ScanJobs/99/NextDocument" -> {
                                when (docPullCount.incrementAndGet()) {
                                    1 -> writeHttp("503 Service Unavailable", "", ByteArray(0))
                                    2 -> writeHttp("200 OK", "Content-Type: image/jpeg\r\n", page1Bytes)
                                    3 -> writeHttp("200 OK", "Content-Type: image/jpeg\r\n", page2Bytes)
                                    else -> writeHttp("404 Not Found", "", ByteArray(0))
                                }
                            }
                            method == "DELETE" && path.startsWith("/eSCL/ScanJobs/99") -> {
                                deleteCalled.set(true)
                                writeHttp("200 OK", "", ByteArray(0))
                            }
                            else -> writeHttp("404 Not Found", "", ByteArray(0))
                        }
                    }
                }
            }
        }

        try {
            val port = serverSocket.localPort
            // Default production mode blocks loopback SSRF targets
            assertTrue(EsclNetworkClient.connectManual("127.0.0.1:$port").exceptionOrNull() is SecurityException)
            val connectRes = EsclNetworkClient.connectManual("127.0.0.1:$port", allowLoopbackForTesting = true)
            assertTrue("Expected manual connect to mock eSCL server: ${connectRes.exceptionOrNull()}", connectRes.isSuccess)
            val scanner = connectRes.getOrThrow()
            assertEquals("Test Epson ADF Wi-Fi", scanner.name)
            assertTrue(scanner.status?.isAdfLoaded == true)

            val receivedPages = ArrayList<EsclScannedDocument>()
            val scanRes = EsclNetworkClient.executeScanJob(
                scanner = scanner,
                preferredSource = EsclInputSource.ADF,
                onProgressStatus = {},
                allowLoopbackForTesting = true,
                onDocumentPage = { doc -> receivedPages.add(doc) }
            )
            assertTrue("Expected ADF eSCL job to succeed: ${scanRes.exceptionOrNull()}", scanRes.isSuccess)
            assertEquals(2, scanRes.getOrThrow())
            assertEquals(2, receivedPages.size)
            assertEquals(page1Bytes.toList(), receivedPages[0].bytes.toList())
            assertEquals(page2Bytes.toList(), receivedPages[1].bytes.toList())
            assertTrue("Cleanup DELETE must run after job", deleteCalled.get())
        } finally {
            running.set(false)
            runCatching { serverSocket.close() }
            runCatching { serverThread.join(1000) }
        }
    }

    @Test
    fun `prefers Photo intent when allowed and automatically retries 400 with Document intent and buffered disk queue`() = runBlocking {
        val postedXmlBodies = Collections.synchronizedList(ArrayList<String>())
        val totalPagesToSend = 5
        val docPullCount = AtomicInteger(0)
        val running = AtomicBoolean(true)

        val capsXml = """
            <scan:ScannerCapabilities xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm" xmlns:scan="http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05">
              <pwg:MakeAndModel>Canon ADF Photo/Doc</pwg:MakeAndModel>
              <scan:Adf>
                <scan:AdfSimplexInputCaps>
                  <scan:MaxWidth>2550</scan:MaxWidth>
                  <scan:MaxHeight>3508</scan:MaxHeight>
                  <scan:SupportedIntents>
                    <scan:Intent>Document</scan:Intent>
                    <scan:Intent>Photo</scan:Intent>
                  </scan:SupportedIntents>
                </scan:AdfSimplexInputCaps>
                <scan:AdfOptions>
                  <scan:AdfOption>Duplex</scan:AdfOption>
                </scan:AdfOptions>
              </scan:Adf>
            </scan:ScannerCapabilities>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val statusXml = """
            <scan:ScannerStatus xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm" xmlns:scan="http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05">
              <pwg:State>Idle</pwg:State>
              <scan:AdfState>ScannerAdfLoaded</scan:AdfState>
            </scan:ScannerStatus>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(isDaemon = true) {
            while (running.get()) {
                val client = runCatching { serverSocket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    client.use { sock ->
                        val input = BufferedInputStream(sock.getInputStream())
                        val out = sock.getOutputStream()
                        val headerSb = StringBuilder()
                        var prev4 = 0
                        while (true) {
                            val b = input.read()
                            if (b == -1) break
                            headerSb.append(b.toChar())
                            prev4 = ((prev4 shl 8) or (b and 0xFF))
                            if (prev4 == 0x0D0A0D0A) break
                        }
                        val lines = headerSb.toString().split("\r\n")
                        val requestLine = lines.firstOrNull().orEmpty().split(' ')
                        val method = requestLine.getOrElse(0) { "" }
                        val path = requestLine.getOrElse(1) { "" }
                        val contentLength = lines.firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
                        val bodyBytes = ByteArray(contentLength)
                        var read = 0
                        while (read < contentLength) {
                            val r = input.read(bodyBytes, read, contentLength - read)
                            if (r <= 0) break
                            read += r
                        }
                        val bodyStr = String(bodyBytes, Charsets.UTF_8)

                        fun writeHttp(status: String, headers: String, body: ByteArray) {
                            val hdr = "HTTP/1.1 $status\r\n${headers}Content-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                            out.write(hdr.toByteArray(Charsets.US_ASCII))
                            if (body.isNotEmpty()) out.write(body)
                            out.flush()
                        }

                        when {
                            method == "GET" && path == "/eSCL/ScannerCapabilities" ->
                                writeHttp("200 OK", "Content-Type: text/xml\r\n", capsXml)
                            method == "GET" && path == "/eSCL/ScannerStatus" ->
                                writeHttp("200 OK", "Content-Type: text/xml\r\n", statusXml)
                            method == "POST" && path == "/eSCL/ScanJobs" -> {
                                postedXmlBodies.add(bodyStr)
                                if (bodyStr.contains("<scan:Intent>Photo</scan:Intent>")) {
                                    writeHttp("400 Bad Request", "", "Unsupported intent".toByteArray(Charsets.UTF_8))
                                } else {
                                    writeHttp("201 Created", "Location: /eSCL/ScanJobs/101\r\n", ByteArray(0))
                                }
                            }
                            method == "GET" && path == "/eSCL/ScanJobs/101/NextDocument" -> {
                                val n = docPullCount.incrementAndGet()
                                if (n <= totalPagesToSend) {
                                    writeHttp("200 OK", "Content-Type: image/jpeg\r\n", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), n.toByte()))
                                } else {
                                    writeHttp("404 Not Found", "", ByteArray(0))
                                }
                            }
                            method == "DELETE" && path.startsWith("/eSCL/ScanJobs/101") ->
                                writeHttp("200 OK", "", ByteArray(0))
                            else -> writeHttp("404 Not Found", "", ByteArray(0))
                        }
                    }
                }
            }
        }

        val tempCacheDir = Files.createTempDirectory("escl_queue_test").toFile()
        try {
            val scanner = EsclNetworkClient.connectManual("127.0.0.1:${serverSocket.localPort}", allowLoopbackForTesting = true).getOrThrow()
            val cfg = EsclProtocol.pickScanConfig(scanner.capabilities, EsclInputSource.ADF)
            assertEquals("Photo", cfg.intent)

            val received = ArrayList<EsclScannedDocument>()
            val res = EsclNetworkClient.executeScanJob(
                scanner = scanner,
                preferredSource = EsclInputSource.ADF,
                cacheDir = tempCacheDir,
                onProgressStatus = {},
                allowLoopbackForTesting = true,
                onDocumentPage = { doc ->
                    delay(15)
                    received.add(doc)
                }
            )
            assertTrue("Expected fallback job to succeed: ${res.exceptionOrNull()}", res.isSuccess)
            assertEquals(totalPagesToSend, res.getOrThrow())
            assertEquals(totalPagesToSend, received.size)
            assertEquals(listOf(1, 2, 3, 4, 5), received.map { it.pageNumber })
            assertEquals(listOf(1.toByte(), 2.toByte(), 3.toByte(), 4.toByte(), 5.toByte()), received.map { it.bytes[2] })
            assertTrue("First attempt should try Photo", postedXmlBodies.first().contains("<scan:Intent>Photo</scan:Intent>"))
            assertTrue("Fallback attempt should use Document", postedXmlBodies.last().contains("<scan:Intent>Document</scan:Intent>"))
            val leftover = tempCacheDir.listFiles().orEmpty().filter { it.name.startsWith("escl_q_") }
            assertTrue("All temporary disk queue files must be deleted cleanly", leftover.isEmpty())
        } finally {
            running.set(false)
            runCatching { serverSocket.close() }
            runCatching { serverThread.join(1000) }
            tempCacheDir.deleteRecursively()
        }
    }

    @Test
    fun `BatchHalfSheetHelper distinguishes Top vs Bottom half-sheets and deduplicates Middle overlap`() {
        fun makeRead(minY: Float, maxY: Float) = OmrReadResult(
            success = true,
            detectedCornersNormalized = listOf(
                NormalizedPoint(0.1f, minY),
                NormalizedPoint(0.9f, minY),
                NormalizedPoint(0.9f, maxY),
                NormalizedPoint(0.1f, maxY)
            )
        )

        val topCenter = BatchHalfSheetHelper.computeMappedCenterY(makeRead(0.10f, 0.90f), 0f, 0.50f)
        val bottomCenter = BatchHalfSheetHelper.computeMappedCenterY(makeRead(0.10f, 0.90f), 0.50f, 0.50f)
        val overlappingMidCenter = BatchHalfSheetHelper.computeMappedCenterY(makeRead(0.05f, 0.45f), 0.24f, 0.52f)

        assertNotNull(topCenter)
        assertNotNull(bottomCenter)
        assertNotNull(overlappingMidCenter)

        assertEquals(0.25f, topCenter!!, 0.01f)
        assertEquals(0.75f, bottomCenter!!, 0.01f)

        val accepted = listOf(topCenter)
        assertFalse(
            "Top (0.25) and Bottom (0.75) are distinct half-sheets and must both be saved",
            BatchHalfSheetHelper.isDuplicateHalfSheetCenter(accepted, bottomCenter)
        )
        assertTrue(
            "Middle crop overlapping the same Top half-sheet (~0.37 vs 0.25) must be deduplicated",
            BatchHalfSheetHelper.isDuplicateHalfSheetCenter(accepted, overlappingMidCenter)
        )
    }

    @Test
    fun `parses JobInfo elements and recovers all 32 ADF pages across transient 404 Processing lag and 503 pauses`() = runBlocking {
        val statusWithJobsXml = """
            <scan:ScannerStatus xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm" xmlns:scan="http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05">
              <pwg:State>Processing</pwg:State>
              <scan:AdfState>ScannerAdfLoaded</scan:AdfState>
              <scan:Jobs>
                <scan:JobInfo>
                  <pwg:JobUri>/eSCL/ScanJobs/320</pwg:JobUri>
                  <pwg:JobState>Processing</pwg:JobState>
                  <scan:ImagesCompleted>31</scan:ImagesCompleted>
                  <scan:ImagesToTransfer>1</scan:ImagesToTransfer>
                </scan:JobInfo>
              </scan:Jobs>
            </scan:ScannerStatus>
        """.trimIndent()
        val parsed = EsclProtocol.parseStatusXml(statusWithJobsXml)
        assertEquals(1, parsed.jobs.size)
        val matchedJob = parsed.findJob("http://192.168.1.50/eSCL/ScanJobs/320")
        assertNotNull(matchedJob)
        assertEquals("Processing", matchedJob!!.jobState)
        assertEquals(31, matchedJob.imagesCompleted)
        assertEquals(1, matchedJob.imagesToTransfer)

        val totalTarget = 32
        val sentPages = AtomicInteger(0)
        val gapAfter12 = AtomicInteger(0)
        val busyAfter27 = AtomicInteger(0)
        val gapBefore32 = AtomicInteger(0)
        val running = AtomicBoolean(true)

        val capsBytes = """
            <scan:ScannerCapabilities xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm" xmlns:scan="http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05">
              <pwg:MakeAndModel>Canon 32-Sheet ADF</pwg:MakeAndModel>
              <scan:Adf><scan:AdfSimplexInputCaps><scan:MaxWidth>2550</scan:MaxWidth><scan:MaxHeight>3508</scan:MaxHeight></scan:AdfSimplexInputCaps></scan:Adf>
            </scan:ScannerCapabilities>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        fun buildStatus(completed: Int): ByteArray {
            val done = completed >= totalTarget && gapBefore32.get() >= 1
            val jobState = if (done) "Completed" else "Processing"
            val toTransfer = if (done) 0 else (totalTarget - completed).coerceAtLeast(1)
            val adf = if (done) "ScannerAdfEmpty" else "ScannerAdfLoaded"
            return """
                <scan:ScannerStatus xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm" xmlns:scan="http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05">
                  <pwg:State>${if (done) "Idle" else "Processing"}</pwg:State>
                  <scan:AdfState>$adf</scan:AdfState>
                  <scan:Jobs>
                    <scan:JobInfo>
                      <pwg:JobUri>/eSCL/ScanJobs/320</pwg:JobUri>
                      <pwg:JobState>$jobState</pwg:JobState>
                      <scan:ImagesCompleted>$completed</scan:ImagesCompleted>
                      <scan:ImagesToTransfer>$toTransfer</scan:ImagesToTransfer>
                    </scan:JobInfo>
                  </scan:Jobs>
                </scan:ScannerStatus>
            """.trimIndent().toByteArray(Charsets.UTF_8)
        }

        val serverSocket = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(isDaemon = true) {
            while (running.get()) {
                val client = runCatching { serverSocket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    client.use { sock ->
                        val input = BufferedInputStream(sock.getInputStream())
                        val out = sock.getOutputStream()
                        val headerSb = StringBuilder()
                        var prev4 = 0
                        while (true) {
                            val b = input.read()
                            if (b == -1) break
                            headerSb.append(b.toChar())
                            prev4 = ((prev4 shl 8) or (b and 0xFF))
                            if (prev4 == 0x0D0A0D0A) break
                        }
                        val lines = headerSb.toString().split("\r\n")
                        val requestLine = lines.firstOrNull().orEmpty().split(' ')
                        val method = requestLine.getOrElse(0) { "" }
                        val path = requestLine.getOrElse(1) { "" }
                        val contentLength = lines.firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
                        if (contentLength > 0) {
                            val skipped = ByteArray(contentLength)
                            var read = 0
                            while (read < contentLength) {
                                val r = input.read(skipped, read, contentLength - read)
                                if (r <= 0) break
                                read += r
                            }
                        }
                        fun writeHttp(status: String, headers: String, body: ByteArray) {
                            val hdr = "HTTP/1.1 $status\r\n${headers}Content-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                            out.write(hdr.toByteArray(Charsets.US_ASCII))
                            if (body.isNotEmpty()) out.write(body)
                            out.flush()
                        }

                        when {
                            method == "GET" && path == "/eSCL/ScannerCapabilities" ->
                                writeHttp("200 OK", "Content-Type: text/xml\r\n", capsBytes)
                            method == "GET" && path == "/eSCL/ScannerStatus" ->
                                writeHttp("200 OK", "Content-Type: text/xml\r\n", buildStatus(sentPages.get()))
                            method == "POST" && path == "/eSCL/ScanJobs" ->
                                writeHttp("201 Created", "Location: /eSCL/ScanJobs/320\r\n", ByteArray(0))
                            method == "GET" && path == "/eSCL/ScanJobs/320/NextDocument" -> {
                                val cur = sentPages.get()
                                when {
                                    cur == 12 && gapAfter12.getAndIncrement() < 1 ->
                                        writeHttp("404 Not Found", "", ByteArray(0))
                                    cur == 27 && busyAfter27.getAndIncrement() < 1 ->
                                        writeHttp("503 Service Unavailable", "Retry-After: 1\r\n", ByteArray(0))
                                    cur == 31 && gapBefore32.getAndIncrement() < 1 ->
                                        writeHttp("404 Not Found", "", ByteArray(0))
                                    cur < totalTarget -> {
                                        val pg = sentPages.incrementAndGet()
                                        writeHttp("200 OK", "Content-Type: image/jpeg\r\n", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), pg.toByte()))
                                    }
                                    else -> writeHttp("404 Not Found", "", ByteArray(0))
                                }
                            }
                            method == "DELETE" && path.startsWith("/eSCL/ScanJobs/320") ->
                                writeHttp("200 OK", "", ByteArray(0))
                            else -> writeHttp("404 Not Found", "", ByteArray(0))
                        }
                    }
                }
            }
        }

        val tempCacheDir = Files.createTempDirectory("escl_32_test").toFile()
        try {
            val scanner = EsclNetworkClient.connectManual("127.0.0.1:${serverSocket.localPort}", allowLoopbackForTesting = true).getOrThrow()
            val received = ArrayList<EsclScannedDocument>(32)
            val res = EsclNetworkClient.executeScanJob(
                scanner = scanner,
                preferredSource = EsclInputSource.ADF,
                cacheDir = tempCacheDir,
                onProgressStatus = {},
                allowLoopbackForTesting = true,
                onDocumentPage = { doc ->
                    delay(10)
                    received.add(doc)
                }
            )
            assertTrue("Expected 32-page ADF scan to recover all pages: ${res.exceptionOrNull()}", res.isSuccess)
            assertEquals(32, res.getOrThrow())
            assertEquals(32, received.size)
            assertEquals((1..32).toList(), received.map { it.pageNumber })
            assertEquals((1..32).map { it.toByte() }, received.map { it.bytes[2] })
        } finally {
            running.set(false)
            runCatching { serverSocket.close() }
            runCatching { serverThread.join(1000) }
            tempCacheDir.deleteRecursively()
        }
    }

    @Test
    fun `skips exact duplicate HTTP replay pages and keeps pulling remaining unique ADF sheets`() = runBlocking {
        val page1 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x11, 0x22, 0x33)
        val page2 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x44, 0x55, 0x66)
        val page3 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x77, 0x88.toByte(), 0x99.toByte())
        val pullStep = AtomicInteger(0)
        val dupCallbackCount = AtomicInteger(0)
        val running = AtomicBoolean(true)

        val capsBytes = """
            <scan:ScannerCapabilities xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm" xmlns:scan="http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05">
              <pwg:MakeAndModel>Dup Replay ADF</pwg:MakeAndModel>
              <scan:Adf><scan:AdfSimplexInputCaps><scan:MaxWidth>2550</scan:MaxWidth><scan:MaxHeight>3508</scan:MaxHeight></scan:AdfSimplexInputCaps></scan:Adf>
            </scan:ScannerCapabilities>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        fun buildStatusBytes(jobStarted: Boolean): ByteArray {
            val adfState = if (jobStarted) "ScannerAdfEmpty" else "ScannerAdfLoaded"
            val state = if (jobStarted) "Idle" else "Idle"
            val jobBlock = if (jobStarted) {
                """
                  <scan:Jobs>
                    <scan:JobInfo>
                      <pwg:JobUri>/eSCL/ScanJobs/555</pwg:JobUri>
                      <pwg:JobState>Completed</pwg:JobState>
                      <scan:ImagesCompleted>3</scan:ImagesCompleted>
                      <scan:ImagesToTransfer>0</scan:ImagesToTransfer>
                    </scan:JobInfo>
                  </scan:Jobs>
                """.trimIndent()
            } else ""
            return """
                <scan:ScannerStatus xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm" xmlns:scan="http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05">
                  <pwg:State>$state</pwg:State>
                  <scan:AdfState>$adfState</scan:AdfState>
                  $jobBlock
                </scan:ScannerStatus>
            """.trimIndent().toByteArray(Charsets.UTF_8)
        }

        val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(isDaemon = true) {
            while (running.get()) {
                val client = runCatching { serverSocket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    client.use { sock ->
                        val input = BufferedInputStream(sock.getInputStream())
                        val out = sock.getOutputStream()
                        val headerSb = StringBuilder()
                        var prev4 = 0
                        while (true) {
                            val b = input.read()
                            if (b == -1) break
                            headerSb.append(b.toChar())
                            prev4 = ((prev4 shl 8) or (b and 0xFF))
                            if (prev4 == 0x0D0A0D0A) break
                        }
                        val lines = headerSb.toString().split("\r\n")
                        val requestLine = lines.firstOrNull().orEmpty().split(' ')
                        val method = requestLine.getOrElse(0) { "" }
                        val path = requestLine.getOrElse(1) { "" }
                        val contentLength = lines.firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
                        if (contentLength > 0) {
                            val skipped = ByteArray(contentLength)
                            var read = 0
                            while (read < contentLength) {
                                val r = input.read(skipped, read, contentLength - read)
                                if (r <= 0) break
                                read += r
                            }
                        }
                        fun writeHttp(status: String, headers: String, body: ByteArray) {
                            val hdr = "HTTP/1.1 $status\r\n${headers}Content-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                            out.write(hdr.toByteArray(Charsets.US_ASCII))
                            if (body.isNotEmpty()) out.write(body)
                            out.flush()
                        }
                        when {
                            method == "GET" && path == "/eSCL/ScannerCapabilities" ->
                                writeHttp("200 OK", "Content-Type: text/xml\r\n", capsBytes)
                            method == "GET" && path == "/eSCL/ScannerStatus" ->
                                writeHttp("200 OK", "Content-Type: text/xml\r\n", buildStatusBytes(pullStep.get() > 0))
                            method == "POST" && path == "/eSCL/ScanJobs" ->
                                writeHttp("201 Created", "Location: /eSCL/ScanJobs/555\r\n", ByteArray(0))
                            method == "GET" && path == "/eSCL/ScanJobs/555/NextDocument" -> {
                                when (pullStep.incrementAndGet()) {
                                    1 -> writeHttp("200 OK", "Content-Type: image/jpeg\r\n", page1)
                                    2 -> writeHttp("200 OK", "Content-Type: image/jpeg\r\n", page2)
                                    3 -> writeHttp("200 OK", "Content-Type: image/jpeg\r\n", page2) // firmware replay dup!
                                    4 -> writeHttp("200 OK", "Content-Type: image/jpeg\r\n", ByteArray(0)) // empty 200 glitch while imagesCompleted=3 > pulled=2
                                    5 -> writeHttp("200 OK", "Content-Type: image/jpeg\r\n", page3)
                                    else -> writeHttp("404 Not Found", "", ByteArray(0))
                                }
                            }
                            method == "DELETE" && path.startsWith("/eSCL/ScanJobs/555") ->
                                writeHttp("200 OK", "", ByteArray(0))
                            else -> writeHttp("404 Not Found", "", ByteArray(0))
                        }
                    }
                }
            }
        }

        try {
            val scanner = EsclNetworkClient.connectManual("127.0.0.1:${serverSocket.localPort}", allowLoopbackForTesting = true).getOrThrow()
            val received = ArrayList<EsclScannedDocument>()
            val res = EsclNetworkClient.executeScanJob(
                scanner = scanner,
                preferredSource = EsclInputSource.ADF,
                onProgressStatus = {},
                onDuplicatePageSkipped = { c -> dupCallbackCount.set(c) },
                allowLoopbackForTesting = true,
                onDocumentPage = { doc -> received.add(doc) }
            )
            assertTrue("Expected replay-guarded scan to succeed: ${res.exceptionOrNull()}", res.isSuccess)
            assertEquals(3, res.getOrThrow())
            assertEquals(1, dupCallbackCount.get())
            assertEquals(listOf(0x11.toByte(), 0x44.toByte(), 0x77.toByte()), received.map { it.bytes[2] })
        } finally {
            running.set(false)
            runCatching { serverSocket.close() }
            runCatching { serverThread.join(1000) }
        }
    }

    @Test
    fun `BatchScanDeduplicator blocks duplicates safely without dropping distinct or conflicted students`() {
        fun makeRead(
            roll: String,
            setCode: String,
            answers: List<Int>,
            warpedPatternSeed: Int = 0
        ): OmrReadResult {
            val w = 32
            val h = 32
            val px = IntArray(w * h) { idx ->
                val x = idx % w
                val y = idx / w
                val v = ((x * 7 + y * 5 + warpedPatternSeed * 37) and 0xFF)
                (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
            return OmrReadResult(
                success = true,
                rollNumber = roll,
                detectedSetCode = setCode,
                questionReads = answers.mapIndexed { i, opt ->
                    QuestionBubbleRead(
                        questionNumber = i + 1,
                        selectedOption = if (opt >= 0) opt else null,
                        markedOptions = if (opt >= 0) listOf(opt) else emptyList(),
                        state = if (opt >= 0) BubbleState.FILLED else BubbleState.EMPTY,
                        optionScores = List(4) { o -> if (o == opt) 0.9f else 0.05f },
                        confidence = 0.95f
                    )
                },
                warpedPixels = px,
                warpedWidth = w,
                warpedHeight = h
            )
        }

        val dedup = BatchScanDeduplicator()
        // Raw bytes dedup
        assertEquals(null, dedup.checkAndRecordRawBytes("Sheet #1", byteArrayOf(1, 2, 3, 4)))
        assertEquals("Sheet #1", dedup.checkAndRecordRawBytes("Sheet #2", byteArrayOf(1, 2, 3, 4)))

        val baseAns = List(50) { it % 4 }
        val oneBubbleDiff = baseAns.toMutableList().apply { this[10] = (this[10] + 1) % 4 }
        val differentAns = List(50) { (it + 2) % 4 }

        // First valid Roll 46 Set B accepted
        val r1 = makeRead("46", "B", baseAns, warpedPatternSeed = 1)
        assertTrue(dedup.inspectRead("Sheet #1", r1) is DuplicateCheckVerdict.Unique)
        dedup.recordAccepted("Sheet #1", r1)

        // Exact & 1-bubble-diff re-scan of Roll 046 Set B -> DUPLICATE
        val r2 = makeRead("046", "B", oneBubbleDiff, warpedPatternSeed = 2)
        assertTrue(dedup.inspectRead("Sheet #2", r2) is DuplicateCheckVerdict.Duplicate)

        // Different student mistakenly bubbling Roll 46 with different answers -> ROLL_CONFLICT (KEPT!)
        val r3 = makeRead("46", "B", differentAns, warpedPatternSeed = 3)
        assertTrue(dedup.inspectRead("Sheet #3", r3) is DuplicateCheckVerdict.RollConflict)
        dedup.recordAccepted("Sheet #3", r3)

        // Two distinct blank-roll ("000") students with different sheet images -> BOTH KEPT!
        val b1 = makeRead("000", "A", baseAns, warpedPatternSeed = 10)
        val b2 = makeRead("000", "A", baseAns, warpedPatternSeed = 25)
        assertTrue(dedup.inspectRead("Sheet #4", b1) is DuplicateCheckVerdict.Unique)
        dedup.recordAccepted("Sheet #4", b1)
        assertTrue(dedup.inspectRead("Sheet #5", b2) is DuplicateCheckVerdict.Unique)

        // Same blank-roll physical sheet re-scanned (same warped dHash + answers) -> DUPLICATE!
        val b1Replay = makeRead("000", "A", baseAns, warpedPatternSeed = 10)
        assertTrue(dedup.inspectRead("Sheet #6", b1Replay) is DuplicateCheckVerdict.Duplicate)
    }

    @Test
    fun `BatchHalfSheetHelper isDuplicateHalfSheet catches vertical overlap across skewed crops`() {
        val existingRanges = listOf(0.08f to 0.48f)
        val existingCenters = listOf(0.28f)
        // Skewed slip overlapping ~60% vertically even though center shifted by 0.25f
        assertTrue(
            BatchHalfSheetHelper.isDuplicateHalfSheet(
                existingRanges = existingRanges,
                existingCentersY = existingCenters,
                candidateRange = 0.24f to 0.82f,
                candidateCenterY = 0.53f
            )
        )
        // Distinct bottom 50Q half-sheet has zero overlap and large center separation
        assertFalse(
            BatchHalfSheetHelper.isDuplicateHalfSheet(
                existingRanges = existingRanges,
                existingCentersY = existingCenters,
                candidateRange = 0.54f to 0.94f,
                candidateCenterY = 0.74f
            )
        )
    }
}
