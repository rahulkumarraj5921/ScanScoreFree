package com.freeomr.scanscore.data.scanner

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.freeomr.scanscore.data.security.ClientRateLimiter
import com.freeomr.scanscore.data.security.NetworkSecurityGuard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume

enum class EsclInputSource(val pwgValue: String, val label: String) {
    ADF("Feeder", "ADF (Paper Feeder)"),
    PLATEN("Platen", "Flatbed Glass")
}

data class EsclSourceCapabilities(
    val minWidthUnits: Int = 0,
    val maxWidthUnits: Int = 2550,
    val minHeightUnits: Int = 0,
    val maxHeightUnits: Int = 3550,
    val supportedResolutions: List<Int> = listOf(300),
    val supportedColorModes: List<String> = listOf("RGB24", "Grayscale8"),
    val supportedFormats: List<String> = listOf("image/jpeg"),
    val supportedIntents: List<String> = emptyList()
)

data class EsclScannerCapabilities(
    val makeAndModel: String = "Mopria / eSCL Scanner",
    val serialNumber: String = "",
    val platen: EsclSourceCapabilities? = null,
    val adf: EsclSourceCapabilities? = null,
    val adfSupportsDuplex: Boolean = false
)

data class EsclJobStatusInfo(
    val jobUri: String = "",
    val jobState: String = "",
    val imagesCompleted: Int = 0,
    val imagesToTransfer: Int = 0
)

data class EsclScannerStatus(
    val state: String = "Idle",
    val adfState: String = "",
    val jobs: List<EsclJobStatusInfo> = emptyList()
) {
    val isAdfEmpty: Boolean
        get() = adfState.equals("ScannerAdfEmpty", ignoreCase = true)

    val isAdfLoaded: Boolean
        get() = adfState.equals("ScannerAdfLoaded", ignoreCase = true)

    val hasAdfError: Boolean
        get() = adfState.contains("Jam", ignoreCase = true) ||
            adfState.contains("DoorOpen", ignoreCase = true) ||
            adfState.contains("Error", ignoreCase = true)

    fun findJob(jobUrl: String): EsclJobStatusInfo? {
        if (jobs.isEmpty()) return null
        val normalizedTarget = jobUrl.trimEnd('/')
        val jobTail = normalizedTarget.substringAfterLast('/')
        val exact = jobs.firstOrNull { j ->
            val u = j.jobUri.trimEnd('/')
            u.isNotEmpty() && (u.equals(normalizedTarget, ignoreCase = true) ||
                u.substringAfterLast('/').equals(jobTail, ignoreCase = true))
        }
        if (exact != null) return exact
        // Some printer firmwares omit JobUri or rewrite its prefix; fall back safely to the sole job or sole active job
        if (jobs.size == 1) return jobs[0]
        val activeJobs = jobs.filter {
            it.jobState.equals("Processing", ignoreCase = true) ||
                it.jobState.equals("Pending", ignoreCase = true) ||
                it.imagesToTransfer > 0
        }
        return if (activeJobs.size == 1) activeJobs[0] else null
    }
}

data class DiscoveredEsclScanner(
    val id: String,
    val name: String,
    val hostAddress: String,
    val baseUrl: String,
    val capabilities: EsclScannerCapabilities,
    val status: EsclScannerStatus? = null,
    val isManual: Boolean = false
)

data class EsclResolvedScanConfig(
    val inputSource: EsclInputSource,
    val widthUnits: Int,
    val heightUnits: Int,
    val dpi: Int,
    val colorMode: String,
    val documentFormat: String,
    val duplex: Boolean? = null,
    val intent: String = "Photo"
)

/**
 * Pure Kotlin/DOM Mopria / AirScan (eSCL / PWG 5100.15) XML parser & request builder.
 * Works identically on Android devices and JVM unit tests with zero external dependencies.
 */
object EsclProtocol {

    private fun newDocumentBuilder(): DocumentBuilderFactory =
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { isExpandEntityReferences = false }
        }

    private fun Node.localNameSafe(): String =
        (localName ?: nodeName.substringAfter(':')).trim()

    private fun Element.childElements(localName: String? = null): List<Element> {
        val out = ArrayList<Element>()
        val children = childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n is Element && (localName == null || n.localNameSafe().equals(localName, ignoreCase = true))) {
                out.add(n)
            }
        }
        return out
    }

    private fun Element.firstDescendantText(localName: String): String? {
        val list = getElementsByTagNameNS("*", localName)
        if (list.length > 0) {
            return list.item(0)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
        }
        val all = getElementsByTagName("*")
        for (i in 0 until all.length) {
            val n = all.item(i)
            if (n is Element && n.localNameSafe().equals(localName, ignoreCase = true)) {
                return n.textContent?.trim()?.takeIf { it.isNotEmpty() }
            }
        }
        return null
    }

    private fun Element.allDescendantTexts(localName: String): List<String> {
        val out = LinkedHashSet<String>()
        val list = getElementsByTagNameNS("*", localName)
        for (i in 0 until list.length) {
            list.item(i)?.textContent?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        }
        if (out.isEmpty()) {
            val all = getElementsByTagName("*")
            for (i in 0 until all.length) {
                val n = all.item(i)
                if (n is Element && n.localNameSafe().equals(localName, ignoreCase = true)) {
                    n.textContent?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
                }
            }
        }
        return out.toList()
    }

    fun formatHostForUrl(rawHost: String): String {
        val cleaned = rawHost.trim().substringBefore('%').removeSurrounding("[", "]")
        return if (cleaned.contains(':')) "[$cleaned]" else cleaned
    }

    fun normalizeBaseUrl(
        hostOrUrl: String,
        port: Int = 80,
        rsPath: String = "eSCL",
        useHttps: Boolean = false
    ): String {
        val trimmed = hostOrUrl.trim().trimEnd('/')
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            val parsed = runCatching { URI(trimmed) }.getOrNull()
            if (parsed != null && !parsed.host.isNullOrBlank()) {
                val p = parsed.path?.trim('/').orEmpty()
                val effectivePath = if (p.isEmpty()) rsPath.trim('/') else p
                val portPart = if (parsed.port > 0) ":${parsed.port}" else ""
                val hostPart = formatHostForUrl(parsed.host)
                return "${parsed.scheme.lowercase(Locale.ROOT)}://$hostPart$portPart/$effectivePath"
            }
            return trimmed
        }
        val scheme = if (useHttps) "https" else "http"
        val cleanRs = rsPath.trim('/').ifBlank { "eSCL" }
        // Support "192.168.1.10:8080/eSCL" or "192.168.1.10:8080"
        val splitSlash = trimmed.split('/', limit = 2)
        val authority = splitSlash[0]
        val explicitPath = splitSlash.getOrNull(1)?.trim('/')?.takeIf { it.isNotEmpty() }
        val effectiveRs = explicitPath ?: cleanRs

        // Check host:port carefully (avoid splitting raw IPv6 without brackets)
        val hasSingleColon = authority.count { it == ':' } == 1
        val hostPart: String
        val portPart: Int
        if (authority.startsWith("[")) {
            val closeIdx = authority.indexOf(']')
            val after = if (closeIdx >= 0 && closeIdx + 1 < authority.length) authority.substring(closeIdx + 1) else ""
            hostPart = authority.substring(0, (closeIdx + 1).coerceAtLeast(authority.length))
            portPart = after.removePrefix(":").toIntOrNull() ?: port
        } else if (hasSingleColon) {
            val idx = authority.indexOf(':')
            hostPart = formatHostForUrl(authority.substring(0, idx))
            portPart = authority.substring(idx + 1).toIntOrNull() ?: port
        } else {
            hostPart = formatHostForUrl(authority)
            portPart = port
        }
        val omitPort = (!useHttps && portPart == 80) || (useHttps && portPart == 443)
        return if (omitPort) {
            "$scheme://$hostPart/$effectiveRs"
        } else {
            "$scheme://$hostPart:$portPart/$effectiveRs"
        }
    }

    fun candidateUrlsForManualHost(rawInput: String): List<String> {
        val trimmed = rawInput.trim().trimEnd('/')
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            val list = LinkedHashSet<String>()
            list.add(normalizeBaseUrl(trimmed))
            val uri = runCatching { URI(trimmed) }.getOrNull()
            if (uri != null && !uri.host.isNullOrBlank()) {
                val p = uri.path?.trim('/').orEmpty()
                if (p.isNotEmpty() && !p.equals("eSCL", ignoreCase = true)) {
                    list.add(normalizeBaseUrl(trimmed.substringBefore(uri.path) + "/eSCL"))
                }
            }
            return list.toList()
        }
        if (trimmed.contains('/')) {
            return listOf(
                normalizeBaseUrl("http://$trimmed"),
                normalizeBaseUrl("https://$trimmed")
            ).distinct()
        }
        val hasExplicitPort = trimmed.count { it == ':' } == 1 || trimmed.contains("]:")
        return if (hasExplicitPort) {
            listOf(
                normalizeBaseUrl(trimmed, rsPath = "eSCL", useHttps = false),
                normalizeBaseUrl(trimmed, rsPath = "Scan", useHttps = false),
                normalizeBaseUrl(trimmed, rsPath = "eSCL", useHttps = true)
            ).distinct()
        } else {
            listOf(
                normalizeBaseUrl(trimmed, port = 80, rsPath = "eSCL", useHttps = false),
                normalizeBaseUrl(trimmed, port = 8080, rsPath = "eSCL", useHttps = false),
                normalizeBaseUrl(trimmed, port = 9095, rsPath = "eSCL", useHttps = false),
                normalizeBaseUrl(trimmed, port = 80, rsPath = "Scan", useHttps = false),
                normalizeBaseUrl(trimmed, port = 443, rsPath = "eSCL", useHttps = true)
            ).distinct()
        }
    }

    fun resolveJobLocationUrl(scanJobsUrl: String, locationHeader: String): String {
        val loc = locationHeader.trim()
        val resolved = if (loc.startsWith("http://", ignoreCase = true) || loc.startsWith("https://", ignoreCase = true)) {
            loc.trimEnd('/')
        } else {
            val baseUri = runCatching { URI(scanJobsUrl.trimEnd('/') + "/") }.getOrNull()
                ?: return "${scanJobsUrl.trimEnd('/')}/${loc.trimStart('/')}"
            runCatching {
                if (loc.startsWith("/")) {
                    URI(baseUri.scheme, baseUri.userInfo, baseUri.host, baseUri.port, loc, null, null)
                        .toString()
                        .trimEnd('/')
                } else {
                    baseUri.resolve(loc).toString().trimEnd('/')
                }
            }.getOrElse {
                "${scanJobsUrl.trimEnd('/')}/${loc.trimStart('/')}"
            }
        }
        if (!NetworkSecurityGuard.isSameOrigin(scanJobsUrl, resolved)) {
            throw SecurityException("Rejected cross-origin scanner job Location URL")
        }
        return resolved
    }

    fun parseCapabilitiesXml(xml: String): EsclScannerCapabilities {
        val doc = newDocumentBuilder().newDocumentBuilder()
            .parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        val root = doc.documentElement
        val makeAndModel = root.firstDescendantText("MakeAndModel")
            ?: root.firstDescendantText("ModelName")
            ?: "Mopria / eSCL Scanner"
        val serial = root.firstDescendantText("SerialNumber").orEmpty()

        val platenElem = root.childElements("Platen").firstOrNull()
        val platenCaps = platenElem?.let { elem ->
            val inputCaps = elem.childElements("PlatenInputCaps").firstOrNull() ?: elem
            parseInputCaps(inputCaps)
        }

        val adfElem = root.childElements("Adf").firstOrNull()
        val adfSimplex = adfElem?.let { elem ->
            val inputCaps = elem.childElements("AdfSimplexInputCaps").firstOrNull()
                ?: elem.childElements("AdfInputCaps").firstOrNull()
                ?: elem
            parseInputCaps(inputCaps)
        }
        val hasDuplex = adfElem?.let { elem ->
            elem.childElements("AdfDuplexInputCaps").isNotEmpty() ||
                elem.allDescendantTexts("AdfOption").any { it.contains("Duplex", ignoreCase = true) }
        } ?: false

        return EsclScannerCapabilities(
            makeAndModel = makeAndModel,
            serialNumber = serial,
            platen = platenCaps,
            adf = adfSimplex,
            adfSupportsDuplex = hasDuplex
        )
    }

    private fun parseInputCaps(capsElem: Element): EsclSourceCapabilities {
        val minW = capsElem.firstDescendantText("MinWidth")?.toIntOrNull() ?: 0
        val maxW = capsElem.firstDescendantText("MaxWidth")?.toIntOrNull()?.takeIf { it > 100 } ?: 2550
        val minH = capsElem.firstDescendantText("MinHeight")?.toIntOrNull() ?: 0
        val maxH = capsElem.firstDescendantText("MaxHeight")?.toIntOrNull()?.takeIf { it > 100 } ?: 3550

        val resList = capsElem.allDescendantTexts("XResolution")
            .mapNotNull { it.toIntOrNull() }
            .filter { it in 75..1200 }
            .distinct()
            .sorted()
            .ifEmpty { listOf(300) }

        val colorModes = capsElem.allDescendantTexts("ColorMode")
            .ifEmpty { listOf("RGB24", "Grayscale8") }

        val formats = LinkedHashSet<String>().apply {
            addAll(capsElem.allDescendantTexts("DocumentFormatExt"))
            addAll(capsElem.allDescendantTexts("DocumentFormat"))
        }.toList().ifEmpty { listOf("image/jpeg") }

        val intents = capsElem.allDescendantTexts("Intent").distinct()

        return EsclSourceCapabilities(
            minWidthUnits = minW,
            maxWidthUnits = maxW,
            minHeightUnits = minH,
            maxHeightUnits = maxH,
            supportedResolutions = resList,
            supportedColorModes = colorModes,
            supportedFormats = formats,
            supportedIntents = intents
        )
    }

    fun parseStatusXml(xml: String): EsclScannerStatus {
        val doc = newDocumentBuilder().newDocumentBuilder()
            .parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        val root = doc.documentElement
        val state = root.firstDescendantText("State") ?: "Idle"
        val adfState = root.firstDescendantText("AdfState") ?: ""
        val jobInfos = ArrayList<EsclJobStatusInfo>()
        val jobElems = root.getElementsByTagNameNS("*", "JobInfo")
        if (jobElems.length > 0) {
            for (i in 0 until jobElems.length) {
                val elem = jobElems.item(i) as? Element ?: continue
                jobInfos.add(
                    EsclJobStatusInfo(
                        jobUri = elem.firstDescendantText("JobUri").orEmpty(),
                        jobState = elem.firstDescendantText("JobState").orEmpty(),
                        imagesCompleted = elem.firstDescendantText("ImagesCompleted")?.toIntOrNull() ?: 0,
                        imagesToTransfer = elem.firstDescendantText("ImagesToTransfer")?.toIntOrNull() ?: 0
                    )
                )
            }
        } else {
            val all = root.getElementsByTagName("*")
            for (i in 0 until all.length) {
                val elem = all.item(i) as? Element ?: continue
                if (elem.localNameSafe().equals("JobInfo", ignoreCase = true)) {
                    jobInfos.add(
                        EsclJobStatusInfo(
                            jobUri = elem.firstDescendantText("JobUri").orEmpty(),
                            jobState = elem.firstDescendantText("JobState").orEmpty(),
                            imagesCompleted = elem.firstDescendantText("ImagesCompleted")?.toIntOrNull() ?: 0,
                            imagesToTransfer = elem.firstDescendantText("ImagesToTransfer")?.toIntOrNull() ?: 0
                        )
                    )
                }
            }
        }
        return EsclScannerStatus(state = state, adfState = adfState, jobs = jobInfos)
    }

    fun pickScanConfig(
        caps: EsclScannerCapabilities,
        preferredSource: EsclInputSource
    ): EsclResolvedScanConfig {
        val actualSource = when {
            preferredSource == EsclInputSource.ADF && caps.adf != null -> EsclInputSource.ADF
            preferredSource == EsclInputSource.PLATEN && caps.platen != null -> EsclInputSource.PLATEN
            caps.adf != null -> EsclInputSource.ADF
            else -> EsclInputSource.PLATEN
        }
        val sourceCaps = when (actualSource) {
            EsclInputSource.ADF -> caps.adf ?: caps.platen ?: EsclSourceCapabilities()
            EsclInputSource.PLATEN -> caps.platen ?: caps.adf ?: EsclSourceCapabilities()
        }

        // Prefer 300 DPI for crisp Full-HD OMR scanning (fall back cleanly to >= 200 or max available)
        val dpi = when {
            300 in sourceCaps.supportedResolutions -> 300
            sourceCaps.supportedResolutions.any { it >= 300 } ->
                sourceCaps.supportedResolutions.first { it >= 300 }
            200 in sourceCaps.supportedResolutions -> 200
            else -> sourceCaps.supportedResolutions.lastOrNull() ?: 300
        }

        // Preserve RGB chroma for blue ballpoint ink detection when scanner supports it
        val colorMode = sourceCaps.supportedColorModes.firstOrNull {
            it.equals("RGB24", ignoreCase = true)
        } ?: sourceCaps.supportedColorModes.firstOrNull {
            it.equals("Grayscale8", ignoreCase = true)
        } ?: sourceCaps.supportedColorModes.firstOrNull() ?: "RGB24"

        val format = sourceCaps.supportedFormats.firstOrNull {
            it.equals("image/jpeg", ignoreCase = true)
        } ?: sourceCaps.supportedFormats.firstOrNull {
            it.equals("image/png", ignoreCase = true)
        } ?: sourceCaps.supportedFormats.firstOrNull {
            it.equals("application/pdf", ignoreCase = true)
        } ?: "image/jpeg"

        // Prefer Photo / TextAndGraphic over Document to prevent firmware sharpening & blue-ink bleaching
        val intent = when {
            sourceCaps.supportedIntents.isEmpty() -> "Photo"
            sourceCaps.supportedIntents.any { it.equals("Photo", ignoreCase = true) } ->
                sourceCaps.supportedIntents.first { it.equals("Photo", ignoreCase = true) }
            sourceCaps.supportedIntents.any { it.equals("TextAndGraphic", ignoreCase = true) } ->
                sourceCaps.supportedIntents.first { it.equals("TextAndGraphic", ignoreCase = true) }
            else -> sourceCaps.supportedIntents.firstOrNull() ?: "Document"
        }

        // Use full bed/feeder width (capped near A4 2550x3550 in 1/300" units) so cut A5 or A4 never clips corners
        val widthUnits = sourceCaps.maxWidthUnits.coerceIn(
            sourceCaps.minWidthUnits.coerceAtLeast(300),
            maxOf(sourceCaps.minWidthUnits, minOf(sourceCaps.maxWidthUnits, 2550))
        )
        val heightUnits = sourceCaps.maxHeightUnits.coerceIn(
            sourceCaps.minHeightUnits.coerceAtLeast(300),
            maxOf(sourceCaps.minHeightUnits, minOf(sourceCaps.maxHeightUnits, 3550))
        )

        return EsclResolvedScanConfig(
            inputSource = actualSource,
            widthUnits = widthUnits,
            heightUnits = heightUnits,
            dpi = dpi,
            colorMode = colorMode,
            documentFormat = format,
            duplex = if (caps.adfSupportsDuplex && actualSource == EsclInputSource.ADF) false else null,
            intent = intent
        )
    }

    fun buildScanSettingsXml(config: EsclResolvedScanConfig): String {
        val duplexTag = config.duplex?.let { "\n              <scan:Duplex>$it</scan:Duplex>" } ?: ""
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <scan:ScanSettings xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm" xmlns:scan="http://schemas.hp.com/schemas/imaging/con/eSCL/2014/05">
              <pwg:Version>2.0</pwg:Version>
              <pwg:ScanRegions>
                <pwg:ScanRegion>
                  <pwg:XOffset>0</pwg:XOffset>
                  <pwg:YOffset>0</pwg:YOffset>
                  <pwg:Width>${config.widthUnits}</pwg:Width>
                  <pwg:Height>${config.heightUnits}</pwg:Height>
                  <pwg:ContentRegionUnits>escl:ThreeHundredthsOfInches</pwg:ContentRegionUnits>
                </pwg:ScanRegion>
              </pwg:ScanRegions>
              <pwg:InputSource>${config.inputSource.pwgValue}</pwg:InputSource>$duplexTag
              <scan:Intent>${config.intent}</scan:Intent>
              <scan:ColorMode>${config.colorMode}</scan:ColorMode>
              <scan:XResolution>${config.dpi}</scan:XResolution>
              <scan:YResolution>${config.dpi}</scan:YResolution>
              <pwg:DocumentFormat>${config.documentFormat}</pwg:DocumentFormat>
              <scan:DocumentFormatExt>${config.documentFormat}</scan:DocumentFormatExt>
            </scan:ScanSettings>
        """.trimIndent()
    }
}

data class EsclScannedDocument(
    val pageNumber: Int,
    val bytes: ByteArray,
    val mimeType: String
)

/**
 * Android Wi-Fi Mopria / AirScan (eSCL) network discovery & ADF feeder / Platen scan client.
 */
object EsclNetworkClient {

    private const val SERVICE_HTTP = "_uscan._tcp."
    private const val SERVICE_HTTPS = "_uscans._tcp."
    private val manualConnectLimiter = ClientRateLimiter(
        minIntervalMs = 700L,
        maxCallsPerWindow = 10,
        windowMs = 15_000L
    )
    private val discoveryLimiter = ClientRateLimiter(
        minIntervalMs = 1_500L,
        maxCallsPerWindow = 6,
        windowMs = 20_000L
    )

    suspend fun discoverWifiScanners(
        context: Context,
        timeoutMs: Long = 4000L,
        onScannerFound: (DiscoveredEsclScanner) -> Unit = {}
    ): List<DiscoveredEsclScanner> = withContext(Dispatchers.IO) {
        if (!discoveryLimiter.tryAcquire()) {
            return@withContext emptyList()
        }
        val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
            ?: return@withContext emptyList()
        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = runCatching {
            wifiMgr?.createMulticastLock("ScanScoreFree:EsclMdns")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        val resolveMutex = Mutex()
        val listeners = ArrayList<NsdManager.DiscoveryListener>()

        suspend fun resolveSequential(serviceInfo: NsdServiceInfo): NsdServiceInfo? = resolveMutex.withLock {
            withTimeoutOrNull(2200L) {
                suspendCancellableCoroutine { cont ->
                    @Suppress("DEPRECATION")
                    nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(si: NsdServiceInfo?, errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }

                        override fun onServiceResolved(resolved: NsdServiceInfo?) {
                            if (cont.isActive) cont.resume(resolved)
                        }
                    })
                }
            }
        }

        val pendingQueue = ArrayList<Pair<NsdServiceInfo, Boolean>>()
        val queueLock = Any()

        fun startDiscovery(serviceType: String, useHttps: Boolean) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String?) {}
                override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
                    if (serviceInfo != null) {
                        synchronized(queueLock) {
                            pendingQueue.add(serviceInfo to useHttps)
                        }
                    }
                }
                override fun onServiceLost(serviceInfo: NsdServiceInfo?) {}
                override fun onDiscoveryStopped(serviceType: String?) {}
                override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
            }
            listeners.add(listener)
            runCatching { nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener) }
        }

        startDiscovery(SERVICE_HTTP, false)
        startDiscovery(SERVICE_HTTPS, true)

        try {
            val startedAt = System.currentTimeMillis()
            val processedNames = HashSet<String>()
            val scanners = LinkedHashMap<String, DiscoveredEsclScanner>()
            while (System.currentTimeMillis() - startedAt < timeoutMs) {
                coroutineContext.ensureActive()
                val batch = synchronized(queueLock) {
                    val copy = pendingQueue.toList()
                    pendingQueue.clear()
                    copy
                }
                for ((rawInfo, useHttps) in batch) {
                    val key = "${rawInfo.serviceName}|$useHttps"
                    if (!processedNames.add(key)) continue
                    val resolved = resolveSequential(rawInfo) ?: continue
                    val hostAddr = pickBestHostAddress(resolved) ?: continue
                    val rsBytes = resolved.attributes["rs"]
                    val rsPath = rsBytes?.let { String(it, Charsets.UTF_8) }?.trim()?.ifBlank { "eSCL" } ?: "eSCL"
                    val baseUrl = EsclProtocol.normalizeBaseUrl(
                        hostOrUrl = hostAddr,
                        port = resolved.port.takeIf { it > 0 } ?: if (useHttps) 443 else 80,
                        rsPath = rsPath,
                        useHttps = useHttps
                    )
                    // Avoid duplicates if the same printer announces both _uscan._tcp and _uscans._tcp
                    if (scanners.containsKey(hostAddr)) continue
                    if (!NetworkSecurityGuard.validateEsclUrl(baseUrl, allowLoopbackForTesting = false)) continue
                    val probed = probeBaseUrl(baseUrl, resolved.serviceName, hostAddr, isManual = false, allowLoopbackForTesting = false)
                    val finalScanner = probed ?: if (useHttps) {
                        val httpFallback = EsclProtocol.normalizeBaseUrl(hostAddr, port = 80, rsPath = rsPath, useHttps = false)
                        if (NetworkSecurityGuard.validateEsclUrl(httpFallback, allowLoopbackForTesting = false)) {
                            probeBaseUrl(httpFallback, resolved.serviceName, hostAddr, isManual = false, allowLoopbackForTesting = false)
                        } else null
                    } else null
                    if (finalScanner != null) {
                        scanners[hostAddr] = finalScanner
                        onScannerFound(finalScanner)
                    }
                }
                delay(200L)
            }
            scanners.values.toList()
        } finally {
            listeners.forEach { listener ->
                runCatching { nsd.stopServiceDiscovery(listener) }
            }
            runCatching {
                if (multicastLock?.isHeld == true) multicastLock.release()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun pickBestHostAddress(info: NsdServiceInfo): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val addrs = runCatching { info.hostAddresses }.getOrNull().orEmpty()
            val v4 = addrs.firstOrNull { it is Inet4Address }?.hostAddress
            if (!v4.isNullOrBlank()) return v4
            val any = addrs.firstOrNull()?.hostAddress
            if (!any.isNullOrBlank()) return any.substringBefore('%')
        }
        val legacy: InetAddress? = info.host
        return legacy?.hostAddress?.substringBefore('%')
    }

    suspend fun connectManual(
        rawHostOrUrl: String,
        allowLoopbackForTesting: Boolean = false
    ): Result<DiscoveredEsclScanner> = withContext(Dispatchers.IO) {
        if (!allowLoopbackForTesting && !manualConnectLimiter.tryAcquire()) {
            return@withContext Result.failure(
                IllegalStateException("Too many connection attempts. Wait a second and try again.")
            )
        }
        val candidates = EsclProtocol.candidateUrlsForManualHost(rawHostOrUrl)
        if (candidates.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid Wi-Fi printer IP or eSCL URL (e.g. 192.168.1.45)"))
        }
        val safeCandidates = candidates.filter {
            NetworkSecurityGuard.validateEsclUrl(it, allowLoopbackForTesting = allowLoopbackForTesting)
        }
        if (safeCandidates.isEmpty()) {
            return@withContext Result.failure(
                SecurityException("Blocked unsafe address. Enter a local Wi-Fi printer IP (e.g. 192.168.1.45).")
            )
        }
        var lastError: String? = null
        for (baseUrl in safeCandidates) {
            coroutineContext.ensureActive()
            val host = runCatching { URI(baseUrl).host ?: rawHostOrUrl.trim() }.getOrDefault(rawHostOrUrl.trim())
            val found = probeBaseUrl(baseUrl, "Wi-Fi Scanner ($host)", host, isManual = true, allowLoopbackForTesting = allowLoopbackForTesting)
            if (found != null) {
                return@withContext Result.success(found)
            }
            lastError = "No eSCL response at $baseUrl"
        }
        Result.failure(
            IllegalStateException(
                lastError ?: "Could not connect to Mopria / AirScan (eSCL) scanner at '$rawHostOrUrl'. Confirm both phone and printer are on the same Wi-Fi."
            )
        )
    }

    suspend fun refreshStatus(
        baseUrl: String,
        allowLoopbackForTesting: Boolean = false
    ): EsclScannerStatus? = withContext(Dispatchers.IO) {
        runCatching {
            val statusResp = httpGetBytes("$baseUrl/ScannerStatus", timeoutMs = 4500, allowLoopbackForTesting = allowLoopbackForTesting)
            if (statusResp.first in 200..299) {
                EsclProtocol.parseStatusXml(String(statusResp.second, Charsets.UTF_8))
            } else null
        }.getOrNull()
    }

    private fun probeBaseUrl(
        baseUrl: String,
        fallbackName: String,
        hostAddr: String,
        isManual: Boolean,
        allowLoopbackForTesting: Boolean
    ): DiscoveredEsclScanner? {
        return runCatching {
            val (code, body) = httpGetBytes("$baseUrl/ScannerCapabilities", timeoutMs = 4200, allowLoopbackForTesting = allowLoopbackForTesting)
            if (code !in 200..299 || body.isEmpty()) return@runCatching null
            val xml = String(body, Charsets.UTF_8)
            val caps = EsclProtocol.parseCapabilitiesXml(xml)
            val status = runCatching {
                val (sCode, sBody) = httpGetBytes("$baseUrl/ScannerStatus", timeoutMs = 3000, allowLoopbackForTesting = allowLoopbackForTesting)
                if (sCode in 200..299) EsclProtocol.parseStatusXml(String(sBody, Charsets.UTF_8)) else null
            }.getOrNull()
            DiscoveredEsclScanner(
                id = baseUrl,
                name = caps.makeAndModel.ifBlank { fallbackName },
                hostAddress = hostAddr,
                baseUrl = baseUrl,
                capabilities = caps,
                status = status,
                isManual = isManual
            )
        }.getOrNull()
    }

    private data class QueuedScanPage(
        val pageNumber: Int,
        val bytes: ByteArray?,
        val tempFile: File?,
        val mimeType: String
    )

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = CharArray(digest.size * 2)
        val chars = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            hex[i * 2] = chars[v ushr 4]
            hex[i * 2 + 1] = chars[v and 0x0F]
        }
        return String(hex)
    }

    /**
     * Triggers an ADF / Platen eSCL scan job at 300 DPI and pipelines page pulls into a bounded buffer
     * so printer RAM never stalls or times out while the phone grades previous sheets.
     * Protects against duplicate NextDocument replays (SHA-256) and premature ADF stops on status/network blips.
     */
    suspend fun executeScanJob(
        scanner: DiscoveredEsclScanner,
        preferredSource: EsclInputSource,
        cacheDir: File? = null,
        onProgressStatus: (String) -> Unit,
        onDuplicatePageSkipped: (Int) -> Unit = {},
        allowLoopbackForTesting: Boolean = false,
        onDocumentPage: suspend (EsclScannedDocument) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        var jobUrl: String? = null
        try {
            NetworkSecurityGuard.requireSafeEsclUrl(scanner.baseUrl, allowLoopbackForTesting = allowLoopbackForTesting)
            val baseConfig = EsclProtocol.pickScanConfig(scanner.capabilities, preferredSource)
            onProgressStatus("Checking scanner status (${baseConfig.inputSource.label})...")
            val currentStatus = refreshStatus(scanner.baseUrl, allowLoopbackForTesting = allowLoopbackForTesting)
            if (currentStatus != null) {
                if (currentStatus.hasAdfError && baseConfig.inputSource == EsclInputSource.ADF) {
                    return@withContext Result.failure(IllegalStateException("Printer ADF error: ${currentStatus.adfState}. Clear feeder and retry."))
                }
                if (baseConfig.inputSource == EsclInputSource.ADF && currentStatus.isAdfEmpty) {
                    return@withContext Result.failure(IllegalStateException("Feeder tray is empty. Load OMR sheets into the ADF feeder and tap Scan again."))
                }
            }

            onProgressStatus("Starting ${baseConfig.dpi} DPI scan (${baseConfig.inputSource.label})...")
            val scanJobsEndpoint = "${scanner.baseUrl.trimEnd('/')}/ScanJobs"
            var activeConfig = baseConfig
            var postResult = httpPostXml(scanJobsEndpoint, EsclProtocol.buildScanSettingsXml(activeConfig), timeoutMs = 15000, allowLoopbackForTesting = allowLoopbackForTesting)
            // Fallback cleanly if strict scanner firmware rejects Photo intent or explicit Duplex tag
            if ((postResult.first == 400 || postResult.first == 422) && activeConfig.intent != "Document") {
                activeConfig = activeConfig.copy(intent = "Document")
                postResult = httpPostXml(scanJobsEndpoint, EsclProtocol.buildScanSettingsXml(activeConfig), timeoutMs = 15000, allowLoopbackForTesting = allowLoopbackForTesting)
            }
            if ((postResult.first == 400 || postResult.first == 422) && activeConfig.duplex != null) {
                activeConfig = activeConfig.copy(duplex = null)
                postResult = httpPostXml(scanJobsEndpoint, EsclProtocol.buildScanSettingsXml(activeConfig), timeoutMs = 15000, allowLoopbackForTesting = allowLoopbackForTesting)
            }
            val (postCode, postLocation, postErrBody) = postResult

            if (postCode !in 200..299 || postLocation.isNullOrBlank()) {
                val hint = when (postCode) {
                    503 -> "Scanner is busy or warming up (HTTP 503). Wait a few seconds and retry."
                    409 -> "Paper feeder empty or conflict (HTTP 409). Check sheets in feeder."
                    else -> "Scanner rejected ScanJob (HTTP $postCode${if (postErrBody.isNotBlank()) ": ${postErrBody.take(120)}" else ""})."
                }
                return@withContext Result.failure(IllegalStateException(hint))
            }

            val activeJobUrl = EsclProtocol.resolveJobLocationUrl(scanJobsEndpoint, postLocation)
            jobUrl = activeJobUrl
            val nextDocUrl = "$activeJobUrl/NextDocument"
            val pulledPageNo = AtomicInteger(0)
            val processedPageNo = AtomicInteger(0)
            val pullError = AtomicReference<Throwable?>(null)

            val pageChannel = Channel<QueuedScanPage>(
                capacity = if (cacheDir != null) Channel.UNLIMITED else 8
            )
            coroutineScope {
                val producer = launch(Dispatchers.IO) {
                    var busyRetries = 0
                    var emptyGapRetries = 0
                    var ioRetries = 0
                    var nullStatusRetries = 0
                    var adfLoadedRetries = 0
                    var consecutiveDuplicates = 0
                    val seenDocHashes = HashSet<String>()
                    val duplicatePages = AtomicInteger(0)

                    suspend fun shouldKeepPollingAfterNoPage(): Boolean {
                        if (activeConfig.inputSource == EsclInputSource.PLATEN) return false
                        val st = runCatching { refreshStatus(scanner.baseUrl, allowLoopbackForTesting = allowLoopbackForTesting) }.getOrNull()
                        if (st != null && st.hasAdfError) {
                            pullError.compareAndSet(
                                null,
                                IllegalStateException("Printer ADF stopped after ${pulledPageNo.get()} sheet(s): ${st.adfState}.")
                            )
                            return false
                        }
                        val jobInfo = st?.findJob(activeJobUrl)
                        if (jobInfo?.jobState?.equals("Aborted", ignoreCase = true) == true) {
                            pullError.compareAndSet(
                                null,
                                IllegalStateException("Printer scan job aborted after ${pulledPageNo.get()} sheet(s). Check paper feeder.")
                            )
                            return false
                        }
                        val completedAhead = jobInfo != null && jobInfo.imagesCompleted > pulledPageNo.get()
                        val jobExplicitlyDone = jobInfo != null &&
                            jobInfo.jobState.equals("Completed", ignoreCase = true) &&
                            jobInfo.imagesToTransfer == 0 &&
                            !completedAhead
                        if (jobExplicitlyDone) return false

                        val jobStillRunning = jobInfo != null && (
                            jobInfo.jobState.equals("Processing", ignoreCase = true) ||
                                jobInfo.jobState.equals("Pending", ignoreCase = true) ||
                                jobInfo.imagesToTransfer > 0 ||
                                completedAhead
                            )
                        val scannerStillScanning = st != null && st.jobs.isEmpty() &&
                            st.state.equals("Processing", ignoreCase = true)
                        if ((jobStillRunning || scannerStillScanning) && emptyGapRetries < 80) {
                            emptyGapRetries++
                            return true
                        }
                        if (st == null && pulledPageNo.get() > 0 && nullStatusRetries < 4) {
                            nullStatusRetries++
                            return true
                        }
                        val adfStillLoaded = st != null && st.isAdfLoaded && !st.isAdfEmpty && !st.hasAdfError
                        if (adfStillLoaded && pulledPageNo.get() > 0 && adfLoadedRetries < 4) {
                            adfLoadedRetries++
                            return true
                        }
                        return false
                    }

                    try {
                        while (true) {
                            coroutineContext.ensureActive()
                            val curPulled = pulledPageNo.get()
                            if (curPulled == processedPageNo.get()) {
                                onProgressStatus(
                                    if (curPulled == 0) "Pulling sheet #1 from ${activeConfig.inputSource.label}..."
                                    else "Pulling sheet #${curPulled + 1} (received $curPulled)..."
                                )
                            }
                            val docResp = try {
                                httpGetBytesWithContentType(nextDocUrl, timeoutMs = 120000, allowLoopbackForTesting = allowLoopbackForTesting)
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (t: Throwable) {
                                val st = runCatching { refreshStatus(scanner.baseUrl, allowLoopbackForTesting = allowLoopbackForTesting) }.getOrNull()
                                val jobInfo = st?.findJob(activeJobUrl)
                                val stillActive = jobInfo?.jobState?.let {
                                    it.equals("Processing", ignoreCase = true) || it.equals("Pending", ignoreCase = true)
                                } == true || (jobInfo?.imagesToTransfer ?: 0) > 0
                                if (ioRetries < 3 && (stillActive || st == null || curPulled == 0)) {
                                    ioRetries++
                                    delay(850L)
                                    continue
                                }
                                throw t
                            }
                            when (docResp.code) {
                                in 200..299 -> {
                                    busyRetries = 0
                                    ioRetries = 0
                                    if (docResp.bytes.isNotEmpty()) {
                                        val docHash = sha256Hex(docResp.bytes)
                                        if (!seenDocHashes.add(docHash)) {
                                            val dupCount = duplicatePages.incrementAndGet()
                                            consecutiveDuplicates++
                                            onDuplicatePageSkipped(dupCount)
                                            if (consecutiveDuplicates >= 8) {
                                                pullError.compareAndSet(
                                                    null,
                                                    IllegalStateException("Printer repeatedly re-sent the same page ($dupCount duplicate(s) skipped). Check feeder and retry.")
                                                )
                                                break
                                            }
                                            delay(450L)
                                            continue
                                        }
                                        emptyGapRetries = 0
                                        nullStatusRetries = 0
                                        adfLoadedRetries = 0
                                        consecutiveDuplicates = 0
                                        val nextNo = pulledPageNo.incrementAndGet()
                                        val mime = docResp.contentType.ifBlank { activeConfig.documentFormat }
                                        val tmp = cacheDir?.let { dir ->
                                            File.createTempFile("escl_q_", ".bin", dir).apply {
                                                FileOutputStream(this).use { it.write(docResp.bytes) }
                                            }
                                        }
                                        val queued = QueuedScanPage(
                                            pageNumber = nextNo,
                                            bytes = if (tmp == null) docResp.bytes else null,
                                            tempFile = tmp,
                                            mimeType = mime
                                        )
                                        try {
                                            pageChannel.send(queued)
                                        } catch (ce: CancellationException) {
                                            runCatching { tmp?.delete() }
                                            throw ce
                                        }
                                        if (activeConfig.inputSource == EsclInputSource.PLATEN) break
                                    } else {
                                        if (shouldKeepPollingAfterNoPage()) {
                                            delay(700L)
                                            continue
                                        }
                                        break
                                    }
                                }
                                204, 404, 410 -> {
                                    if (shouldKeepPollingAfterNoPage()) {
                                        delay(700L)
                                        continue
                                    }
                                    break
                                }
                                503 -> {
                                    busyRetries++
                                    if (busyRetries > 160) {
                                        val pulledNow = pulledPageNo.get()
                                        pullError.compareAndSet(
                                            null,
                                            IllegalStateException(
                                                if (pulledNow == 0) "Scanner timed out waiting for page (HTTP 503)."
                                                else "Printer paused/timed out after $pulledNow sheet(s) (HTTP 503). Check remaining sheets in feeder."
                                            )
                                        )
                                        break
                                    }
                                    delay(docResp.retryAfterMs.coerceIn(500L, 5000L))
                                }
                                else -> {
                                    val failedAt = pulledPageNo.get() + 1
                                    pullError.compareAndSet(
                                        null,
                                        IllegalStateException("Failed to fetch scanned page #$failedAt (HTTP ${docResp.code}).")
                                    )
                                    break
                                }
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        pullError.compareAndSet(null, t)
                    } finally {
                        pageChannel.close()
                    }
                }

                try {
                    for (item in pageChannel) {
                        coroutineContext.ensureActive()
                        try {
                            val bytes = item.tempFile?.let { file ->
                                file.readBytes()
                            } ?: item.bytes ?: ByteArray(0)
                            if (bytes.isNotEmpty()) {
                                onDocumentPage(
                                    EsclScannedDocument(
                                        pageNumber = item.pageNumber,
                                        bytes = bytes,
                                        mimeType = item.mimeType
                                    )
                                )
                                processedPageNo.set(item.pageNumber)
                            }
                        } finally {
                            runCatching { item.tempFile?.delete() }
                        }
                    }
                    producer.join()
                } catch (ce: CancellationException) {
                    producer.cancel(ce)
                    while (true) {
                        val leftover = pageChannel.tryReceive().getOrNull() ?: break
                        runCatching { leftover.tempFile?.delete() }
                    }
                    throw ce
                }
            }

            val finalProcessed = processedPageNo.get()
            val err = pullError.get()
            when {
                finalProcessed == 0 && err != null ->
                    Result.failure(IllegalStateException(err.localizedMessage ?: "Wi-Fi scanner communication failed"))
                finalProcessed == 0 ->
                    Result.failure(IllegalStateException("Scanner returned 0 pages. Ensure OMR sheet is properly loaded."))
                err != null ->
                    Result.failure(IllegalStateException("Stopped after $finalProcessed page(s): ${err.localizedMessage ?: "Connection reset"}"))
                else ->
                    Result.success(finalProcessed)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(t.localizedMessage ?: "Wi-Fi scanner communication failed"))
        } finally {
            val activeJob = jobUrl
            if (!activeJob.isNullOrBlank()) {
                runCatching { httpDelete(activeJob, allowLoopbackForTesting = allowLoopbackForTesting) }
            }
        }
    }

    private data class HttpBinaryResponse(
        val code: Int,
        val bytes: ByteArray,
        val contentType: String,
        val retryAfterMs: Long = 900L
    )

    private const val MAX_SCAN_RESPONSE_BYTES = 40 * 1024 * 1024
    private const val MAX_XML_RESPONSE_BYTES = 2 * 1024 * 1024

    private fun readStreamBounded(stream: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw java.io.IOException("Scanner response exceeded safe limit (${maxBytes / (1024 * 1024)} MB)")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun httpGetBytes(
        urlStr: String,
        timeoutMs: Int,
        allowLoopbackForTesting: Boolean
    ): Pair<Int, ByteArray> {
        val r = httpGetBytesWithContentType(urlStr, timeoutMs, allowLoopbackForTesting)
        return r.code to r.bytes
    }

    private fun httpGetBytesWithContentType(
        urlStr: String,
        timeoutMs: Int,
        allowLoopbackForTesting: Boolean
    ): HttpBinaryResponse {
        NetworkSecurityGuard.requireSafeEsclUrl(urlStr, allowLoopbackForTesting = allowLoopbackForTesting)
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = minOf(timeoutMs, 10000)
            readTimeout = timeoutMs
            useCaches = false
            setRequestProperty("Connection", "close")
            setRequestProperty("Accept", "image/jpeg, image/png, application/pdf, text/xml, application/xml, */*")
        }
        return try {
            val code = conn.responseCode
            val cType = conn.contentType.orEmpty().substringBefore(';').trim()
            val retryAfterSec = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
            val retryMs = if (retryAfterSec != null && retryAfterSec > 0L) retryAfterSec * 1000L else 900L
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.use { readStreamBounded(it, MAX_SCAN_RESPONSE_BYTES) } ?: ByteArray(0)
            val expectedLen = conn.contentLengthLong
            if (code == 200 && expectedLen > 0L && bytes.size.toLong() != expectedLen) {
                throw java.io.IOException("Incomplete printer image transfer (${bytes.size}/$expectedLen bytes)")
            }
            HttpBinaryResponse(code, bytes, cType, retryMs)
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPostXml(
        urlStr: String,
        xmlBody: String,
        timeoutMs: Int,
        allowLoopbackForTesting: Boolean
    ): Triple<Int, String?, String> {
        NetworkSecurityGuard.requireSafeEsclUrl(urlStr, allowLoopbackForTesting = allowLoopbackForTesting)
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            doOutput = true
            connectTimeout = minOf(timeoutMs, 10000)
            readTimeout = timeoutMs
            useCaches = false
            setRequestProperty("Connection", "close")
            setRequestProperty("Content-Type", "text/xml; charset=utf-8")
        }
        return try {
            conn.outputStream.use { it.write(xmlBody.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val location = conn.getHeaderField("Location") ?: conn.getHeaderField("location")
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.use { readStreamBounded(it, MAX_XML_RESPONSE_BYTES).toString(Charsets.UTF_8) }
                .orEmpty()
            Triple(code, location, body)
        } finally {
            conn.disconnect()
        }
    }

    private fun httpDelete(urlStr: String, allowLoopbackForTesting: Boolean) {
        NetworkSecurityGuard.requireSafeEsclUrl(urlStr, allowLoopbackForTesting = allowLoopbackForTesting)
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            instanceFollowRedirects = false
            connectTimeout = 2500
            readTimeout = 2500
            setRequestProperty("Connection", "close")
        }
        try {
            runCatching { conn.responseCode }
        } finally {
            conn.disconnect()
        }
    }
}
