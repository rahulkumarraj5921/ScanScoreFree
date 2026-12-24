package com.freeomr.scanscore.ui.components

import android.app.Activity
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.data.scanner.EsclInputSource
import com.freeomr.scanscore.data.scanner.HardwareScanCoordinator
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.OmrReadResult
import com.freeomr.scanscore.domain.omr.GradingEngine
import com.freeomr.scanscore.ui.theme.ScanColors
import com.freeomr.scanscore.ui.theme.ScanTheme

@Composable
fun HardwareScannerDialog(
    exam: ExamConfig,
    onDismiss: () -> Unit,
    @Suppress("UNUSED_PARAMETER")
    onSaveScan: (suspend (OmrReadResult) -> ScanResultEntity?)? = null,
    onExportResultPdf: (audience: String, batchScans: List<ScanResultEntity>?) -> Unit,
    onLiveSheetSaved: ((ScanResultEntity) -> Unit)? = null
) {
    val context = LocalContext.current
    val spec = remember(exam) { exam.toTemplateSpec() }
    val isHalfSheet = spec.questionCount <= 50

    val scanState by HardwareScanCoordinator.state.collectAsStateWithLifecycle()
    var manualHost by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(exam.id) {
        HardwareScanCoordinator.bindExam(exam.id)
        if (scanState.scanners.isEmpty() && !scanState.isDiscovering && !scanState.isScanningJob) {
            HardwareScanCoordinator.refreshDiscovery(context)
        }
    }

    DisposableEffect(onLiveSheetSaved) {
        HardwareScanCoordinator.setLiveSheetSavedListener(onLiveSheetSaved)
        onDispose {
            HardwareScanCoordinator.setLiveSheetSavedListener(null)
        }
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null && !scanState.isScanningJob) {
            HardwareScanCoordinator.startPdfBatchScan(context, exam, uri)
        }
    }

    val multiImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty() && !scanState.isScanningJob) {
            HardwareScanCoordinator.startImageBatchScan(context, exam, uris)
        }
    }

    val isScanningJob = scanState.isScanningJob
    val scanners = scanState.scanners
    val selectedScanner = scanState.selectedScanner
    val selectedSource = scanState.selectedSource
    val splitTwoPerA4 = scanState.splitTwoPerA4
    val autoGeneratePdf = scanState.autoGeneratePdf
    val autoPdfAudience = scanState.autoPdfAudience
    val isDiscovering = scanState.isDiscovering
    val isConnectingManual = scanState.isConnectingManual
    val liveStatus = scanState.liveStatus
    val liveGradedCount = scanState.liveGradedCount
    val liveErrorText = scanState.liveErrorText
    val lastSummary = scanState.lastSummary

    Dialog(
        onDismissRequest = { if (!isScanningJob) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // Prevent automatic screen timeout / dim both on Dialog window and Host Activity window
        val dialogView = LocalView.current
        DisposableEffect(dialogView, isScanningJob) {
            dialogView.keepScreenOn = true
            val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
            val activityWindow = (context as? Activity)?.window
            dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activityWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose {
                dialogView.keepScreenOn = false
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activityWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        val colorScheme = MaterialTheme.colorScheme
        val palette = ScanTheme.colors
        val headerPulseTransition = rememberInfiniteTransition(label = "scannerPopupPulse")
        val radarScale by headerPulseTransition.animateFloat(
            initialValue = 0.90f,
            targetValue = 1.24f,
            animationSpec = infiniteRepeatable(
                animation = tween(1100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "radarScale"
        )
        val badgeText = when {
            isScanningJob -> "SCANNING"
            isDiscovering -> "SEARCHING"
            liveErrorText != null -> "ERROR"
            lastSummary != null -> "DONE"
            else -> "READY"
        }
        val badgeColor = when {
            isScanningJob -> Color(0xFF4ADE80)
            isDiscovering -> Color(0xFF7DD3FC)
            liveErrorText != null -> Color(0xFFFCA5A5)
            lastSummary != null -> palette.headerMintAccent
            else -> palette.headerMintAccent
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp)
                .heightIn(max = 730.dp),
            shape = RoundedCornerShape(26.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.dp, colorScheme.outline),
            shadowElevation = 18.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Sleek Emerald-to-Blue Gradient Header with Live Status Pill & Radar Pulse
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(palette.headerStart, palette.headerEnd, Color(0xFF1557A0))
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
                        if (isScanningJob || isDiscovering) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .graphicsLayer {
                                        scaleX = radarScale
                                        scaleY = radarScale
                                    }
                                    .clip(CircleShape)
                                    .background(badgeColor.copy(alpha = 0.28f))
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(13.dp),
                            color = Color.White.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Print, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
                            }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(
                                "ADF & Wi-Fi Scanner",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = badgeText,
                                    color = badgeColor,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.6.sp,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            "${exam.title} • ${exam.questionCount}Q (${if (isHalfSheet) "Cut Half-A4 or Split" else "Full A4"})",
                            color = Color.White.copy(alpha = 0.84f),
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
                        color = colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, colorScheme.outline)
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
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    StepNumberBadge("1")
                                    Icon(Icons.Rounded.Wifi, null, tint = colorScheme.primary, modifier = Modifier.size(17.dp))
                                    Text("Mopria / AirScan (eSCL) Wi-Fi", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = colorScheme.onSurface)
                                }
                                TextButton(
                                    onClick = { HardwareScanCoordinator.refreshDiscovery(context) },
                                    enabled = !isDiscovering && !isScanningJob
                                ) {
                                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Refresh", fontSize = 12.sp)
                                }
                            }

                            if (isDiscovering) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colorScheme.primary)
                            }

                            if (scanners.isNotEmpty()) {
                                scanners.forEach { scanner ->
                                    val isSel = selectedScanner?.id == scanner.id
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !isScanningJob) {
                                                HardwareScanCoordinator.selectScanner(scanner)
                                            },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSel) colorScheme.primaryContainer else colorScheme.surface,
                                        border = BorderStroke(1.2.dp, if (isSel) colorScheme.primary else colorScheme.outline)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                if (isSel) Icons.Rounded.CheckCircle else Icons.Rounded.Print,
                                                contentDescription = null,
                                                tint = if (isSel) colorScheme.primary else colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(scanner.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                val capsTag = buildString {
                                                    append(scanner.hostAddress)
                                                    if (scanner.capabilities.adf != null) append(" • ADF")
                                                    if (scanner.capabilities.platen != null) append(" • Flatbed")
                                                    scanner.status?.let { st ->
                                                        if (st.isAdfLoaded) append(" • Sheets Ready")
                                                        else if (st.isAdfEmpty && scanner.capabilities.adf != null) append(" • ADF Empty")
                                                    }
                                                }
                                                Text(capsTag, fontSize = 11.sp, color = colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                        focusedContainerColor = colorScheme.surface,
                                        unfocusedContainerColor = colorScheme.surface,
                                        focusedBorderColor = colorScheme.primary,
                                        unfocusedBorderColor = colorScheme.outline
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        val input = manualHost.trim()
                                        if (input.isNotEmpty() && !isConnectingManual && !isScanningJob) {
                                            HardwareScanCoordinator.connectManual(input)
                                        }
                                    },
                                    enabled = manualHost.isNotBlank() && !isConnectingManual && !isScanningJob,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colorScheme.primary,
                                        contentColor = colorScheme.onPrimary
                                    )
                                ) {
                                    if (isConnectingManual) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colorScheme.onPrimary)
                                    } else {
                                        Text("Connect", fontSize = 12.sp, color = colorScheme.onPrimary)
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
                                            onClick = { if (!isScanningJob) HardwareScanCoordinator.selectSource(EsclInputSource.ADF) },
                                            label = { Text("ADF Paper Feeder", fontSize = 12.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = colorScheme.primary,
                                                selectedLabelColor = colorScheme.onPrimary
                                            )
                                        )
                                    }
                                    if (active.capabilities.platen != null) {
                                        FilterChip(
                                            selected = selectedSource == EsclInputSource.PLATEN,
                                            onClick = { if (!isScanningJob) HardwareScanCoordinator.selectSource(EsclInputSource.PLATEN) },
                                            label = { Text("Flatbed Glass", fontSize = 12.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = colorScheme.primary,
                                                selectedLabelColor = colorScheme.onPrimary
                                            )
                                        )
                                    }
                                }

                                if (isScanningJob) {
                                    Button(
                                        onClick = { HardwareScanCoordinator.stopActiveScan() },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ScanColors.WrongRed,
                                            contentColor = Color.White
                                        )
                                    ) {
                                        Icon(Icons.Rounded.Stop, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Stop Scanner Job ($liveGradedCount saved)", color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                } else {
                                    Button(
                                        onClick = { HardwareScanCoordinator.startEsclScan(context, exam, active) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ScanColors.PassGreenText,
                                            contentColor = Color.White
                                        )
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
                        color = colorScheme.surface,
                        border = BorderStroke(1.dp, colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                StepNumberBadge("2")
                                Text("Scan Options & Auto Result PDF", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colorScheme.onSurface)
                            }
                            if (isHalfSheet) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Split Uncut 2-per-A4 (50Q)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colorScheme.onSurface)
                                        Text(
                                            if (splitTwoPerA4) "ON: Splits full A4 into Top + Bottom student slips"
                                            else "OFF: Keep OFF for pre-cut 50Q half-sheets",
                                            fontSize = 11.sp,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = splitTwoPerA4,
                                        onCheckedChange = { if (!isScanningJob) HardwareScanCoordinator.setSplitTwoPerA4(it) },
                                        colors = SwitchDefaults.colors(checkedTrackColor = colorScheme.primary)
                                    )
                                }
                                HorizontalDivider(color = colorScheme.outline)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto-Generate Result PDF", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colorScheme.onSurface)
                                    Text("Opens full ranked Result PDF automatically after scan", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = autoGeneratePdf,
                                    onCheckedChange = { if (!isScanningJob) HardwareScanCoordinator.setAutoGeneratePdf(it) },
                                    colors = SwitchDefaults.colors(checkedTrackColor = colorScheme.primary)
                                )
                            }

                            if (autoGeneratePdf) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = autoPdfAudience == "CLASS",
                                        onClick = { HardwareScanCoordinator.setAutoPdfAudience("CLASS") },
                                        label = { Text("Class Merit PDF", fontSize = 12.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = colorScheme.primaryContainer,
                                            selectedLabelColor = colorScheme.onPrimaryContainer
                                        )
                                    )
                                    FilterChip(
                                        selected = autoPdfAudience == "ALL",
                                        onClick = { HardwareScanCoordinator.setAutoPdfAudience("ALL") },
                                        label = { Text("All Student Cards PDF", fontSize = 12.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = colorScheme.primaryContainer,
                                            selectedLabelColor = colorScheme.onPrimaryContainer
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // Section 3: Any USB / PC / Printer App Batch Import (Multi-Page PDF or Multiple Photos)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                StepNumberBadge("3")
                                Text("Import Batch PDF / Photos (USB / Any Scanner)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colorScheme.onSurface)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                                    enabled = !isScanningJob,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, colorScheme.primary)
                                ) {
                                    Icon(Icons.Rounded.PictureAsPdf, null, tint = colorScheme.error, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Scanner PDF", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                                }
                                OutlinedButton(
                                    onClick = { multiImageLauncher.launch("image/*") },
                                    enabled = !isScanningJob,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, colorScheme.primary)
                                ) {
                                    Icon(Icons.Rounded.PhotoLibrary, null, tint = colorScheme.primary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Batch Photos", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                                }
                            }
                        }
                    }

                    // Live Status / Error / Completion Box
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (liveErrorText != null) palette.redBg else colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, if (liveErrorText != null) palette.redBorder else colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isScanningJob) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colorScheme.primary)
                                } else if (liveErrorText != null) {
                                    Icon(Icons.Rounded.WarningAmber, null, tint = palette.redFg, modifier = Modifier.size(18.dp))
                                } else {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                                Text(
                                    liveStatus,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (liveErrorText != null) palette.redFg else colorScheme.onPrimaryContainer
                                )
                            }
                            if (isScanningJob) {
                                Text(
                                    "Screen stays awake & background service keeps scanning even if phone locks.",
                                    fontSize = 11.sp,
                                    color = colorScheme.primary
                                )
                            }
                            liveErrorText?.let { err ->
                                Text(err, fontSize = 11.5.sp, color = palette.redFg)
                            }
                            lastSummary?.let { summary ->
                                val hasSkipped = summary.failedNotes.isNotEmpty()
                                val hasDups = summary.duplicateCount > 0
                                val hasConflicts = summary.rollConflictNotes.isNotEmpty()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ScannerStatChip(
                                        label = "Pages",
                                        value = summary.totalInputPages.toString(),
                                        bgColor = colorScheme.surface,
                                        fgColor = colorScheme.onSurface,
                                        borderColor = colorScheme.outline,
                                        modifier = Modifier.weight(1f)
                                    )
                                    ScannerStatChip(
                                        label = "Graded",
                                        value = summary.savedCount.toString(),
                                        bgColor = palette.passBg,
                                        fgColor = palette.passFg,
                                        borderColor = palette.passFg.copy(alpha = 0.25f),
                                        modifier = Modifier.weight(1f)
                                    )
                                    ScannerStatChip(
                                        label = "Dup Skip",
                                        value = summary.duplicateCount.toString(),
                                        bgColor = if (hasDups) palette.blueBg else colorScheme.surface,
                                        fgColor = if (hasDups) palette.blueFg else colorScheme.onSurfaceVariant,
                                        borderColor = if (hasDups) palette.blueBorder else colorScheme.outline,
                                        modifier = Modifier.weight(1f)
                                    )
                                    ScannerStatChip(
                                        label = "Skipped",
                                        value = summary.failedNotes.size.toString(),
                                        bgColor = if (hasSkipped || hasConflicts) palette.amberBg else colorScheme.surface,
                                        fgColor = if (hasSkipped || hasConflicts) palette.amberFg else colorScheme.onSurfaceVariant,
                                        borderColor = if (hasSkipped || hasConflicts) palette.amberBorder else colorScheme.outline,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (hasDups) {
                                    summary.duplicateNotes.take(3).forEach { note ->
                                        Text("↺ $note", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                                    }
                                    if (summary.duplicateNotes.size > 3) {
                                        Text("↺ +${summary.duplicateNotes.size - 3} more duplicate(s) skipped", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (hasConflicts) {
                                    summary.rollConflictNotes.take(3).forEach { note ->
                                        Text("⚠ $note", fontSize = 11.sp, color = palette.amberFg)
                                    }
                                    if (summary.rollConflictNotes.size > 3) {
                                        Text("⚠ +${summary.rollConflictNotes.size - 3} more roll conflict warning(s)", fontSize = 11.sp, color = palette.amberFg)
                                    }
                                }
                                if (hasSkipped) {
                                    summary.failedNotes.take(4).forEach { note ->
                                        Text("• $note", fontSize = 11.sp, color = palette.amberFg)
                                    }
                                    if (summary.failedNotes.size > 4) {
                                        Text("• +${summary.failedNotes.size - 4} more unreadable page(s)", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (summary.savedCount > 0) {
                                    summary.savedScans.take(5).forEachIndexed { idx, scanItem ->
                                        Text(
                                            "✓ #${idx + 1}: Roll ${scanItem.rollNumber.ifBlank { "—" }} • Set ${scanItem.detectedSetCode} • ${GradingEngine.formatScore(scanItem.totalScore)}/${GradingEngine.formatScore(scanItem.maxScore)} (✓${scanItem.correctCount} ✕${scanItem.wrongCount})",
                                            fontSize = 11.sp,
                                            color = colorScheme.onPrimaryContainer
                                        )
                                    }
                                    if (summary.savedScans.size > 5) {
                                        Text(
                                            "+${summary.savedScans.size - 5} more sheet(s) in this scan",
                                            fontSize = 11.sp,
                                            color = colorScheme.onSurfaceVariant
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
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = colorScheme.primary,
                                                contentColor = colorScheme.onPrimary
                                            )
                                        ) {
                                            Text("This Scan PDF (${summary.savedCount})", fontSize = 11.5.sp, color = colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { onExportResultPdf("ALL", summary.savedScans) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, colorScheme.primary)
                                        ) {
                                            Text("Scorecards (${summary.savedCount})", fontSize = 11.5.sp, color = colorScheme.primary, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    TextButton(
                                        onClick = { onExportResultPdf("CLASS", null) },
                                        modifier = Modifier.align(Alignment.CenterHorizontally)
                                    ) {
                                        Text("Or Export All Exam Scans PDF (Batch + History)", fontSize = 11.sp, color = colorScheme.onPrimaryContainer)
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

@Composable
private fun StepNumberBadge(num: String) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = colorScheme.primary,
        modifier = Modifier.size(20.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = num,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = colorScheme.onPrimary
            )
        }
    }
}

@Composable
private fun ScannerStatChip(
    label: String,
    value: String,
    bgColor: Color,
    fgColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = fgColor,
                maxLines = 1
            )
            Text(
                text = label,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = fgColor.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
