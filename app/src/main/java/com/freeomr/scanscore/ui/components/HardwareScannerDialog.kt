package com.freeomr.scanscore.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.data.scanner.BatchOmrImportEngine
import com.freeomr.scanscore.data.scanner.BatchScanSummary
import com.freeomr.scanscore.data.scanner.DiscoveredEsclScanner
import com.freeomr.scanscore.data.scanner.EsclInputSource
import com.freeomr.scanscore.data.scanner.EsclNetworkClient
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.OmrReadResult
import com.freeomr.scanscore.domain.omr.GradingEngine
import com.freeomr.scanscore.ui.theme.ScanColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HardwareScannerDialog(
    exam: ExamConfig,
    onDismiss: () -> Unit,
    onSaveScan: suspend (OmrReadResult) -> ScanResultEntity?,
    onExportResultPdf: (audience: String, batchScans: List<ScanResultEntity>?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val spec = remember(exam) { exam.toTemplateSpec() }
    val isHalfSheet = spec.questionCount <= 50

    val scanners = remember { mutableStateListOf<DiscoveredEsclScanner>() }
    var selectedScanner by remember { mutableStateOf<DiscoveredEsclScanner?>(null) }
    var selectedSource by remember { mutableStateOf(EsclInputSource.ADF) }
    var splitTwoPerA4 by remember { mutableStateOf(false) }
    var autoGeneratePdf by remember { mutableStateOf(true) }
    var autoPdfAudience by remember { mutableStateOf("CLASS") } // "CLASS" or "ALL"

    var manualHost by remember { mutableStateOf("") }
    var isDiscovering by remember { mutableStateOf(false) }
    var isConnectingManual by remember { mutableStateOf(false) }
    var isScanningJob by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    var liveStatus by remember { mutableStateOf("Searching Wi-Fi Mopria / AirScan (eSCL) scanners...") }
    var liveGradedCount by remember { mutableIntStateOf(0) }
    var liveErrorText by remember { mutableStateOf<String?>(null) }
    var lastSummary by remember { mutableStateOf<BatchScanSummary?>(null) }

    fun refreshDiscovery() {
        if (isScanningJob || isDiscovering) return
        scope.launch {
            isDiscovering = true
            liveErrorText = null
            liveStatus = "Searching same Wi-Fi network for Mopria / eSCL scanners..."
            try {
                val found = EsclNetworkClient.discoverWifiScanners(
                    context = context,
                    timeoutMs = 4200L,
                    onScannerFound = { scanner ->
                        scope.launch(Dispatchers.Main) {
                            val idx = scanners.indexOfFirst { it.id == scanner.id }
                            if (idx >= 0) scanners[idx] = scanner else scanners.add(scanner)
                            if (selectedScanner == null) {
                                selectedScanner = scanner
                                selectedSource = if (scanner.capabilities.adf != null) EsclInputSource.ADF else EsclInputSource.PLATEN
                            }
                        }
                    }
                )
                found.forEach { s ->
                    if (scanners.none { it.id == s.id }) scanners.add(s)
                }
                if (selectedScanner == null && scanners.isNotEmpty()) {
                    val first = scanners.first()
                    selectedScanner = first
                    selectedSource = if (first.capabilities.adf != null) EsclInputSource.ADF else EsclInputSource.PLATEN
                }
                liveStatus = if (scanners.isEmpty()) {
                    "No Wi-Fi eSCL scanner auto-found. Enter printer IP below or import ADF PDF."
                } else {
                    "Found ${scanners.size} Wi-Fi scanner(s). Select ADF or Flatbed and start."
                }
            } catch (_: Throwable) {
                liveStatus = "Wi-Fi scan discovery unavailable. Enter printer IP or import ADF PDF."
            } finally {
                isDiscovering = false
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshDiscovery()
    }

    DisposableEffect(Unit) {
        onDispose {
            activeJob?.cancel()
        }
    }

    fun finishBatchAndAutoExport(summary: BatchScanSummary) {
        lastSummary = summary
        if (summary.savedCount > 0) {
            liveStatus = "This Scan: ${summary.savedCount} sheet(s) graded at Full-HD accuracy."
            if (autoGeneratePdf) {
                onExportResultPdf(autoPdfAudience, summary.savedScans)
            }
        } else {
            liveErrorText = summary.failedNotes.firstOrNull() ?: "No valid OMR sheets detected in the scanned pages."
            liveStatus = "Scan finished (0 valid sheets saved)."
        }
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null && !isScanningJob) {
            val job = scope.launch {
                isScanningJob = true
                liveErrorText = null
                liveGradedCount = 0
                lastSummary = null
                liveStatus = "Opening multi-page scanner PDF..."
                try {
                    val summary = BatchOmrImportEngine.processPdfUri(
                        context = context,
                        uri = uri,
                        spec = spec,
                        splitTwoPerA4For50Q = splitTwoPerA4,
                        saveScan = onSaveScan,
                        onStatus = { status ->
                            scope.launch(Dispatchers.Main) { liveStatus = status }
                        }
                    )
                    liveGradedCount = summary.savedCount
                    finishBatchAndAutoExport(summary)
                } catch (_: CancellationException) {
                    liveStatus = "PDF batch scan cancelled."
                } catch (t: Throwable) {
                    liveErrorText = t.localizedMessage ?: "Failed to process PDF batch"
                } finally {
                    isScanningJob = false
                    activeJob = null
                }
            }
            activeJob = job
        }
    }

    val multiImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty() && !isScanningJob) {
            val job = scope.launch {
                isScanningJob = true
                liveErrorText = null
                liveGradedCount = 0
                lastSummary = null
                liveStatus = "Starting batch scan of ${uris.size} photo(s)..."
                try {
                    val summary = BatchOmrImportEngine.processImageUris(
                        context = context,
                        uris = uris,
                        spec = spec,
                        splitTwoPerA4For50Q = splitTwoPerA4,
                        saveScan = onSaveScan,
                        onStatus = { status ->
                            scope.launch(Dispatchers.Main) { liveStatus = status }
                        }
                    )
                    liveGradedCount = summary.savedCount
                    finishBatchAndAutoExport(summary)
                } catch (_: CancellationException) {
                    liveStatus = "Photo batch scan cancelled."
                } catch (t: Throwable) {
                    liveErrorText = t.localizedMessage ?: "Failed to process scanned photos"
                } finally {
                    isScanningJob = false
                    activeJob = null
                }
            }
            activeJob = job
        }
    }

    fun startEsclScannerJob(scanner: DiscoveredEsclScanner) {
        if (isScanningJob) return
        val job = scope.launch {
            isScanningJob = true
            liveErrorText = null
            liveGradedCount = 0
            lastSummary = null
            val allSaved = ArrayList<ScanResultEntity>()
            val allFails = ArrayList<String>()
            var pulledPages = 0
            var evalTotal = 0

            try {
                val jobResult = EsclNetworkClient.executeScanJob(
                    scanner = scanner,
                    preferredSource = selectedSource,
                    onProgressStatus = { msg ->
                        scope.launch(Dispatchers.Main) { liveStatus = msg }
                    },
                    onDocumentPage = { doc ->
                        pulledPages = doc.pageNumber
                        val pageSummary = BatchOmrImportEngine.processDocumentBytes(
                            context = context,
                            pageLabel = "Sheet #${doc.pageNumber}",
                            bytes = doc.bytes,
                            mimeType = doc.mimeType,
                            spec = spec,
                            splitTwoPerA4For50Q = splitTwoPerA4,
                            saveScan = onSaveScan,
                            onStatus = { msg ->
                                scope.launch(Dispatchers.Main) { liveStatus = msg }
                            }
                        )
                        evalTotal += pageSummary.evaluatedSheets
                        allSaved.addAll(pageSummary.savedScans)
                        allFails.addAll(pageSummary.failedNotes)
                        withContext(Dispatchers.Main) {
                            liveGradedCount = allSaved.size
                        }
                    }
                )
                jobResult.onSuccess {
                    finishBatchAndAutoExport(
                        BatchScanSummary(
                            sourceLabel = scanner.name,
                            totalInputPages = pulledPages,
                            evaluatedSheets = evalTotal,
                            savedCount = allSaved.size,
                            failedNotes = allFails,
                            savedScans = allSaved
                        )
                    )
                }.onFailure { err ->
                    if (allSaved.isNotEmpty()) {
                        finishBatchAndAutoExport(
                            BatchScanSummary(
                                sourceLabel = scanner.name,
                                totalInputPages = pulledPages,
                                evaluatedSheets = evalTotal,
                                savedCount = allSaved.size,
                                failedNotes = allFails + (err.localizedMessage ?: "Stopped mid-job"),
                                savedScans = allSaved
                            )
                        )
                    } else {
                        liveErrorText = err.localizedMessage ?: "Could not pull sheets from Wi-Fi scanner"
                        liveStatus = "Wi-Fi scan did not complete."
                    }
                }
            } catch (_: CancellationException) {
                if (allSaved.isNotEmpty()) {
                    lastSummary = BatchScanSummary(
                        sourceLabel = scanner.name,
                        totalInputPages = pulledPages,
                        evaluatedSheets = evalTotal,
                        savedCount = allSaved.size,
                        failedNotes = allFails,
                        savedScans = allSaved
                    )
                }
                liveStatus = "Stopped scan after ${allSaved.size} sheet(s)."
            } finally {
                isScanningJob = false
                activeJob = null
            }
        }
        activeJob = job
    }

    Dialog(
        onDismissRequest = { if (!isScanningJob) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp)
                .heightIn(max = 720.dp),
            shape = RoundedCornerShape(22.dp),
            color = ScanColors.CardWhite
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ScanColors.EmeraldDark)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Print, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "ADF & Wi-Fi Printer Scanner",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            "${exam.title} • ${exam.questionCount}Q (${if (isHalfSheet) "Cut Half-A4 or Split" else "Full A4"})",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { if (!isScanningJob) onDismiss() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Section 1: Wi-Fi Mopria / AirScan (eSCL) Discovery & Connect
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ScanColors.SoftSurface,
                        border = BorderStroke(1.dp, ScanColors.BorderSage)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.Wifi, null, tint = ScanColors.EmeraldPrimary, modifier = Modifier.size(18.dp))
                                    Text("Mopria / AirScan (eSCL) Wi-Fi", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = ScanColors.InkText)
                                }
                                TextButton(
                                    onClick = { refreshDiscovery() },
                                    enabled = !isDiscovering && !isScanningJob
                                ) {
                                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Refresh", fontSize = 12.sp)
                                }
                            }

                            if (isDiscovering) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = ScanColors.EmeraldPrimary)
                            }

                            if (scanners.isNotEmpty()) {
                                scanners.forEach { scanner ->
                                    val isSel = selectedScanner?.id == scanner.id
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !isScanningJob) {
                                                selectedScanner = scanner
                                                selectedSource = if (scanner.capabilities.adf != null) EsclInputSource.ADF else EsclInputSource.PLATEN
                                            },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSel) ScanColors.EmeraldSoft else Color.White,
                                        border = BorderStroke(1.2.dp, if (isSel) ScanColors.EmeraldPrimary else ScanColors.BorderSage)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                if (isSel) Icons.Rounded.CheckCircle else Icons.Rounded.Print,
                                                contentDescription = null,
                                                tint = if (isSel) ScanColors.EmeraldPrimary else ScanColors.MutedText,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(scanner.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                val capsTag = buildString {
                                                    append(scanner.hostAddress)
                                                    if (scanner.capabilities.adf != null) append(" • ADF")
                                                    if (scanner.capabilities.platen != null) append(" • Flatbed")
                                                    scanner.status?.let { st ->
                                                        if (st.isAdfLoaded) append(" • Sheets Ready")
                                                        else if (st.isAdfEmpty && scanner.capabilities.adf != null) append(" • ADF Empty")
                                                    }
                                                }
                                                Text(capsTag, fontSize = 11.sp, color = ScanColors.MutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }

                            // Manual IP Connect fallback
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = manualHost,
                                    onValueChange = { manualHost = it },
                                    placeholder = { Text("Printer IP e.g. 192.168.1.45", fontSize = 12.sp) },
                                    singleLine = true,
                                    enabled = !isScanningJob && !isConnectingManual,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = Color.White,
                                        unfocusedContainerColor = Color.White,
                                        focusedBorderColor = ScanColors.EmeraldPrimary
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        val input = manualHost.trim()
                                        if (input.isNotEmpty() && !isConnectingManual && !isScanningJob) {
                                            scope.launch {
                                                isConnectingManual = true
                                                liveErrorText = null
                                                val res = EsclNetworkClient.connectManual(input)
                                                res.onSuccess { connected ->
                                                    val idx = scanners.indexOfFirst { it.id == connected.id }
                                                    if (idx >= 0) scanners[idx] = connected else scanners.add(0, connected)
                                                    selectedScanner = connected
                                                    selectedSource = if (connected.capabilities.adf != null) EsclInputSource.ADF else EsclInputSource.PLATEN
                                                    liveStatus = "Connected to ${connected.name} (${connected.baseUrl})"
                                                }.onFailure { err ->
                                                    liveErrorText = err.localizedMessage
                                                }
                                                isConnectingManual = false
                                            }
                                        }
                                    },
                                    enabled = manualHost.isNotBlank() && !isConnectingManual && !isScanningJob,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
                                ) {
                                    if (isConnectingManual) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                    } else {
                                        Text("Connect", fontSize = 12.sp, color = Color.White)
                                    }
                                }
                            }

                            selectedScanner?.let { active ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (active.capabilities.adf != null) {
                                        FilterChip(
                                            selected = selectedSource == EsclInputSource.ADF,
                                            onClick = { if (!isScanningJob) selectedSource = EsclInputSource.ADF },
                                            label = { Text("ADF Paper Feeder", fontSize = 12.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = ScanColors.EmeraldPrimary,
                                                selectedLabelColor = Color.White
                                            )
                                        )
                                    }
                                    if (active.capabilities.platen != null) {
                                        FilterChip(
                                            selected = selectedSource == EsclInputSource.PLATEN,
                                            onClick = { if (!isScanningJob) selectedSource = EsclInputSource.PLATEN },
                                            label = { Text("Flatbed Glass", fontSize = 12.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = ScanColors.EmeraldPrimary,
                                                selectedLabelColor = Color.White
                                            )
                                        )
                                    }
                                }

                                if (isScanningJob) {
                                    Button(
                                        onClick = { activeJob?.cancel() },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ScanColors.WrongRed)
                                    ) {
                                        Icon(Icons.Rounded.Stop, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Stop Scanner Job ($liveGradedCount saved)", color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                } else {
                                    Button(
                                        onClick = { startEsclScannerJob(active) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ScanColors.PassGreen)
                                    ) {
                                        Icon(Icons.Rounded.DocumentScanner, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Start 300 DPI ${selectedSource.label} Scan", color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    // Section 2: Scan Settings & Auto Result PDF
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, ScanColors.BorderSage)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isHalfSheet) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Split Uncut 2-per-A4 (50Q)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(
                                            if (splitTwoPerA4) "ON: Splits full A4 into Top + Bottom student slips"
                                            else "OFF: Keep OFF for pre-cut 50Q half-sheets",
                                            fontSize = 11.sp,
                                            color = ScanColors.MutedText
                                        )
                                    }
                                    Switch(
                                        checked = splitTwoPerA4,
                                        onCheckedChange = { if (!isScanningJob) splitTwoPerA4 = it },
                                        colors = SwitchDefaults.colors(checkedTrackColor = ScanColors.EmeraldPrimary)
                                    )
                                }
                                HorizontalDivider(color = ScanColors.BorderSage)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto-Generate Result PDF", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("Opens full ranked Result PDF automatically after scan", fontSize = 11.sp, color = ScanColors.MutedText)
                                }
                                Switch(
                                    checked = autoGeneratePdf,
                                    onCheckedChange = { if (!isScanningJob) autoGeneratePdf = it },
                                    colors = SwitchDefaults.colors(checkedTrackColor = ScanColors.EmeraldPrimary)
                                )
                            }

                            if (autoGeneratePdf) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = autoPdfAudience == "CLASS",
                                        onClick = { autoPdfAudience = "CLASS" },
                                        label = { Text("Class Merit PDF", fontSize = 12.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ScanColors.EmeraldSoft,
                                            selectedLabelColor = ScanColors.EmeraldDark
                                        )
                                    )
                                    FilterChip(
                                        selected = autoPdfAudience == "ALL",
                                        onClick = { autoPdfAudience = "ALL" },
                                        label = { Text("All Student Cards PDF", fontSize = 12.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ScanColors.EmeraldSoft,
                                            selectedLabelColor = ScanColors.EmeraldDark
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // Section 3: Any USB / PC / Printer App Batch Import (Multi-Page PDF or Multiple Photos)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ScanColors.SoftSurface,
                        border = BorderStroke(1.dp, ScanColors.BorderSage)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Or Import Batch PDF / Photos (USB / Any Scanner)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ScanColors.InkText)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                                    enabled = !isScanningJob,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, ScanColors.EmeraldPrimary)
                                ) {
                                    Icon(Icons.Rounded.PictureAsPdf, null, tint = ScanColors.WrongRed, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Scanner PDF", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ScanColors.InkText)
                                }
                                OutlinedButton(
                                    onClick = { multiImageLauncher.launch("image/*") },
                                    enabled = !isScanningJob,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, ScanColors.EmeraldPrimary)
                                ) {
                                    Icon(Icons.Rounded.PhotoLibrary, null, tint = ScanColors.EmeraldPrimary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Batch Photos", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ScanColors.InkText)
                                }
                            }
                        }
                    }

                    // Live Status / Error / Completion Box
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (liveErrorText != null) Color(0xFFFEF2F2) else ScanColors.EmeraldSoft,
                        border = BorderStroke(1.dp, if (liveErrorText != null) Color(0xFFFCA5A5) else ScanColors.BorderSage)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isScanningJob) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ScanColors.EmeraldPrimary)
                                } else if (liveErrorText != null) {
                                    Icon(Icons.Rounded.WarningAmber, null, tint = ScanColors.WrongRed, modifier = Modifier.size(18.dp))
                                } else {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = ScanColors.EmeraldPrimary, modifier = Modifier.size(18.dp))
                                }
                                Text(
                                    liveStatus,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ScanColors.InkText
                                )
                            }
                            liveErrorText?.let { err ->
                                Text(err, fontSize = 11.5.sp, color = ScanColors.WrongRed)
                            }
                            lastSummary?.let { summary ->
                                if (summary.failedNotes.isNotEmpty()) {
                                    summary.failedNotes.take(4).forEach { note ->
                                        Text("• $note", fontSize = 11.sp, color = ScanColors.AmberWarn)
                                    }
                                    if (summary.failedNotes.size > 4) {
                                        Text("• +${summary.failedNotes.size - 4} more unreadable page(s)", fontSize = 11.sp, color = ScanColors.MutedText)
                                    }
                                }
                                if (summary.savedCount > 0) {
                                    summary.savedScans.take(5).forEachIndexed { idx, scanItem ->
                                        Text(
                                            "✓ #${idx + 1}: Roll ${scanItem.rollNumber.ifBlank { "—" }} • Set ${scanItem.detectedSetCode} • ${GradingEngine.formatScore(scanItem.totalScore)}/${GradingEngine.formatScore(scanItem.maxScore)} (✓${scanItem.correctCount} ✕${scanItem.wrongCount})",
                                            fontSize = 11.sp,
                                            color = ScanColors.EmeraldDark
                                        )
                                    }
                                    if (summary.savedScans.size > 5) {
                                        Text(
                                            "+${summary.savedScans.size - 5} more sheet(s) in this scan",
                                            fontSize = 11.sp,
                                            color = ScanColors.MutedText
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { onExportResultPdf("CLASS", summary.savedScans) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
                                        ) {
                                            Text("This Scan PDF (${summary.savedCount})", fontSize = 11.5.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { onExportResultPdf("ALL", summary.savedScans) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, ScanColors.EmeraldPrimary)
                                        ) {
                                            Text("Scorecards (${summary.savedCount})", fontSize = 11.5.sp, color = ScanColors.EmeraldPrimary, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    TextButton(
                                        onClick = { onExportResultPdf("CLASS", null) },
                                        modifier = Modifier.align(Alignment.CenterHorizontally)
                                    ) {
                                        Text("Or Export Combined Full Exam PDF", fontSize = 11.sp, color = ScanColors.EmeraldDark)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
