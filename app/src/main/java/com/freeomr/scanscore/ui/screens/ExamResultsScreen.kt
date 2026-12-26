package com.freeomr.scanscore.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults.SecondaryIndicator
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.domain.model.AttendanceStatus
import com.freeomr.scanscore.domain.model.CancelMode
import com.freeomr.scanscore.domain.model.ClassAnalysisSummary
import com.freeomr.scanscore.domain.model.StudentRosterParser
import com.freeomr.scanscore.domain.omr.GradingEngine
import com.freeomr.scanscore.ui.components.EmptyStateBox
import com.freeomr.scanscore.ui.components.MetricTile
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.theme.ScanTheme
import com.freeomr.scanscore.ui.theme.ScanTouchTargets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ResultSortMode(val label: String) {
    RANK("Rank"),
    ROLL("Roll No"),
    NAME("Name A–Z"),
    NEWEST("Latest")
}

@Composable
fun ExamResultsScreen(
    examEntity: ExamEntity,
    scans: List<ScanResultEntity>,
    analysis: ClassAnalysisSummary?,
    onBack: () -> Unit,
    onOpenReportStudio: (Long?) -> Unit,
    onDownloadStudentPdf: (ScanResultEntity) -> Unit,
    onShareStudentImage: (ScanResultEntity) -> Unit,
    onOpenScanResult: (Long) -> Unit,
    onScanMore: () -> Unit,
    onExportCsv: () -> Unit,
    onMarkRollAbsent: (rollNumber: String, name: String) -> Unit,
    onToggleCancelQuestion: (Int, CancelMode?) -> Unit,
    onDeleteScan: (ScanResultEntity) -> Unit,
    onOpenHardwareScanner: (() -> Unit)? = null,
    onOpenStudentsList: (() -> Unit)? = null,
    onSyncStudentNames: (() -> Unit)? = null,
    checkedOmrExportProgress: String? = null,
    onDownloadAllCheckedOmr: (() -> Unit)? = null,
    sentMessageCount: Int = 0,
    onOpenMessageQueue: (() -> Unit)? = null,
    onSendSingleMessage: ((ScanResultEntity) -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    val exam = remember(examEntity) { examEntity.toDomain() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(ResultSortMode.RANK) }
    var showAttendanceDialog by remember { mutableStateOf(false) }

    val splitState by produceState(
        initialValue = Triple(emptyList<ScanResultEntity>(), emptyList<ScanResultEntity>(), emptyMap<Long, Int>()),
        key1 = scans
    ) {
        value = withContext(Dispatchers.Default) {
            val present = ArrayList<ScanResultEntity>(scans.size)
            val absent = ArrayList<ScanResultEntity>()
            for (s in scans) {
                if (s.attendanceStatus == AttendanceStatus.ABSENT.name) absent.add(s) else present.add(s)
            }
            val ranks = present.sortedByDescending { it.totalScore }.mapIndexed { idx, s -> s.id to (idx + 1) }.toMap()
            Triple(present, absent, ranks)
        }
    }
    val presentScans = splitState.first
    val absentScans = splitState.second
    val rankedIds = splitState.third

    val filteredList by produceState(
        initialValue = presentScans,
        key1 = presentScans,
        key2 = searchQuery,
        key3 = sortMode
    ) {
        value = withContext(Dispatchers.Default) {
            val q = searchQuery.trim().lowercase()
            val list = if (q.isEmpty()) presentScans else presentScans.filter {
                it.studentNameSnapshot.lowercase().contains(q) || it.rollNumber.lowercase().contains(q)
            }
            when (sortMode) {
                ResultSortMode.RANK -> list.sortedByDescending { it.totalScore }
                ResultSortMode.ROLL -> list.sortedWith { a, b -> StudentRosterParser.compareRollNumbers(a.rollNumber, b.rollNumber) }
                ResultSortMode.NAME -> list.sortedWith(
                    compareBy<ScanResultEntity> { it.studentNameSnapshot.lowercase(Locale.getDefault()) }
                        .thenComparator { a, b -> StudentRosterParser.compareRollNumbers(a.rollNumber, b.rollNumber) }
                )
                ResultSortMode.NEWEST -> list.sortedByDescending { it.scannedAt }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        // Header (mirrors rank.webp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = colorScheme.onBackground)
            }
            Text(
                text = exam.title,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                onClick = { onOpenReportStudio(null) },
                modifier = Modifier.heightIn(min = 44.dp),
                shape = RoundedCornerShape(10.dp),
                color = colorScheme.surface,
                border = BorderStroke(1.dp, colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Rounded.PictureAsPdf, null, tint = colorScheme.error, modifier = Modifier.size(16.dp))
                    Text("Export PDF", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colorScheme.onSurface)
                }
            }
            IconButton(onClick = onExportCsv) {
                Icon(Icons.Rounded.FileDownload, contentDescription = "Export CSV", tint = colorScheme.primary)
            }
            if (onOpenHardwareScanner != null) {
                IconButton(onClick = onOpenHardwareScanner) {
                    Icon(Icons.Rounded.Print, contentDescription = "Wi-Fi / ADF Scanner", tint = colorScheme.primary)
                }
            }
        }

        // Export & Share banner
        Surface(
            onClick = onExportCsv,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ScanTouchTargets.MinSize)
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(12.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.dp, colorScheme.outline)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Share, null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Export CSV spreadsheet & share full marks",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (onDownloadAllCheckedOmr != null) {
            val isExportingChecked = checkedOmrExportProgress != null
            val canDownloadChecked = presentScans.isNotEmpty() && !isExportingChecked
            Spacer(Modifier.height(6.dp))
            Surface(
                onClick = { if (canDownloadChecked) onDownloadAllCheckedOmr() },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ScanTouchTargets.MinSize)
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(12.dp),
                color = if (presentScans.isNotEmpty()) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, if (presentScans.isNotEmpty()) colorScheme.primary.copy(alpha = 0.35f) else colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.AutoMirrored.Rounded.FactCheck,
                            contentDescription = null,
                            tint = if (presentScans.isNotEmpty()) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = checkedOmrExportProgress ?: "Download All Checked OMR Sheets PDF (${presentScans.size})",
                                fontSize = 12.8.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (presentScans.isNotEmpty()) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isExportingChecked) "Generating preview sheets with green/red rings..."
                                else "All students' preview-checked sheets together • 1 per page",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isExportingChecked) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colorScheme.primary
                            )
                        } else {
                            Icon(
                                Icons.Rounded.PictureAsPdf,
                                contentDescription = null,
                                tint = if (presentScans.isNotEmpty()) colorScheme.error else colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    if (isExportingChecked) {
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = colorScheme.primary
                        )
                    }
                }
            }
        }

        if (onOpenMessageQueue != null) {
            Spacer(Modifier.height(6.dp))
            Surface(
                onClick = { if (presentScans.isNotEmpty()) onOpenMessageQueue() },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ScanTouchTargets.MinSize)
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(12.dp),
                color = if (presentScans.isNotEmpty()) colorScheme.surface else colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, if (presentScans.isNotEmpty()) colorScheme.primary.copy(alpha = 0.4f) else colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Sms,
                        contentDescription = null,
                        tint = if (presentScans.isNotEmpty()) colorScheme.primary else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (sentMessageCount > 0) {
                                "Send Result Messages ($sentMessageCount/${presentScans.size} sent)"
                            } else {
                                "Send Result Messages (SMS / WhatsApp)"
                            },
                            fontSize = 12.8.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (presentScans.isNotEmpty()) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Custom coaching template • 1-tap queue for all students",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    StatusPill(
                        "Send",
                        if (presentScans.isNotEmpty()) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                        if (presentScans.isNotEmpty()) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Tabs: Students (N) | Class analysis
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = colorScheme.background,
            contentColor = colorScheme.primary,
            indicator = { tabPositions ->
                SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                    color = colorScheme.primary
                )
            }
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Students (${presentScans.size})", fontWeight = FontWeight.SemiBold) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Class analysis", fontWeight = FontWeight.SemiBold) }
            )
        }

        if (selectedTab == 0) {
            // STUDENTS RANK LIST TAB
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search name or roll") },
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = colorScheme.surface,
                                unfocusedContainerColor = colorScheme.surface,
                                focusedBorderColor = colorScheme.primary,
                                unfocusedBorderColor = colorScheme.outline
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            onClick = {
                                val entries = ResultSortMode.entries
                                sortMode = entries[(entries.indexOf(sortMode) + 1) % entries.size]
                            },
                            modifier = Modifier.heightIn(min = ScanTouchTargets.MinSize),
                            shape = RoundedCornerShape(14.dp),
                            color = colorScheme.surface,
                            border = BorderStroke(1.dp, colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.SwapVert, null, modifier = Modifier.size(18.dp), tint = colorScheme.onSurface)
                                Text(sortMode.label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                            }
                        }
                    }
                }

                if (onSyncStudentNames != null || onOpenStudentsList != null) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onSyncStudentNames != null) {
                                Surface(
                                    onClick = onSyncStudentNames,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = ScanTouchTargets.MinSize),
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.primaryContainer,
                                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.25f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(Icons.Rounded.Sync, null, tint = colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            if (exam.className.isNotBlank()) "Match Names (${exam.className})" else "Match Class Names",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (onOpenStudentsList != null) {
                                Surface(
                                    onClick = onOpenStudentsList,
                                    modifier = Modifier.heightIn(min = ScanTouchTargets.MinSize),
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.surface,
                                    border = BorderStroke(1.dp, colorScheme.outline)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Rounded.Groups, null, tint = colorScheme.onSurface, modifier = Modifier.size(16.dp))
                                        Text("Class List", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                    }
                }

                // Summary Strip: Class Avg | Top Score | Pass Rate
                item {
                    val avgPctStr = analysis?.let { "${GradingEngine.formatScore(it.averagePercent)}%" } ?: "…"
                    val avgScoreStr = analysis?.let { GradingEngine.formatScore(it.averageScore) } ?: "…"
                    val highStr = analysis?.let { GradingEngine.formatScore(it.highestScore) } ?: "…"
                    val passPctStr = analysis?.let { "${GradingEngine.formatScore(it.passRatePercent)}%" } ?: "…"
                    val passSubStr = analysis?.let { "${it.passCount} of ${it.totalGraded}" } ?: "${presentScans.size} sheets"
                    ScanCard(containerColor = colorScheme.surface, borderColor = colorScheme.outline) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Class Avg", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                                Text(
                                    avgPctStr,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = colorScheme.primary
                                )
                                Text(
                                    "$avgScoreStr/${GradingEngine.formatScore(exam.questionCount * exam.markingScheme.positiveMarks)}",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Top Score", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                                Text(
                                    highStr,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = palette.passFg
                                )
                                Text("marks", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Pass Rate", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                                Text(
                                    passPctStr,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = palette.amberFg
                                )
                                Text(passSubStr, fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                if (filteredList.isEmpty()) {
                    item {
                        EmptyStateBox(
                            icon = Icons.Rounded.DocumentScanner,
                            title = "No scanned sheets yet",
                            description = "Scan answer sheets using the camera or pick sheet photos from gallery.",
                            actionButton = {
                                Button(
                                    onClick = onScanMore,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colorScheme.primary,
                                        contentColor = colorScheme.onPrimary
                                    )
                                ) {
                                    Text("Scan Sheets Now", color = colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                                }
                                if (onOpenHardwareScanner != null) {
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(
                                        onClick = onOpenHardwareScanner,
                                        border = BorderStroke(1.dp, colorScheme.primary)
                                    ) {
                                        Icon(Icons.Rounded.Print, null, tint = colorScheme.primary, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Wi-Fi Printer / ADF Scanner", color = colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        )
                    }
                } else {
                    itemsIndexed(filteredList, key = { _, item -> item.id }) { _, scan ->
                        val rank = rankedIds[scan.id] ?: 1
                        RankedStudentCard(
                            scan = scan,
                            rank = rank,
                            onInspect = { onOpenScanResult(scan.id) },
                            onViewReport = { onDownloadStudentPdf(scan) },
                            onWhatsApp = { onShareStudentImage(scan) },
                            onSendMessage = onSendSingleMessage?.let { cb -> { cb(scan) } },
                            onDelete = { onDeleteScan(scan) }
                        )
                    }
                }
            }
        }

        if (onOpenMessageQueue != null) {
            Spacer(Modifier.height(6.dp))
            Surface(
                onClick = { if (presentScans.isNotEmpty()) onOpenMessageQueue() },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ScanTouchTargets.MinSize)
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(12.dp),
                color = if (presentScans.isNotEmpty()) colorScheme.surface else colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, if (presentScans.isNotEmpty()) colorScheme.primary.copy(alpha = 0.4f) else colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Sms,
                        contentDescription = null,
                        tint = if (presentScans.isNotEmpty()) colorScheme.primary else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (sentMessageCount > 0) {
                                "Send Result Messages ($sentMessageCount/${presentScans.size} sent)"
                            } else {
                                "Send Result Messages (SMS / WhatsApp)"
                            },
                            fontSize = 12.8.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (presentScans.isNotEmpty()) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Custom coaching template • 1-tap queue for all students",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    StatusPill(
                        "Send",
                        if (presentScans.isNotEmpty()) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                        if (presentScans.isNotEmpty()) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            // CLASS ANALYSIS & ITEM DIAGNOSTICS TAB (mirrors analysis.webp)
            val totalStudentsCount = presentScans.size + absentScans.size
            val awaitingCount = 0

            if (analysis == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = colorScheme.primary)
                        Text("Computing class & item diagnostics...", color = colorScheme.onSurfaceVariant, fontSize = 13.5.sp)
                    }
                }
            } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Class Average Highlight Card
                item {
                    ScanCard(containerColor = colorScheme.surface, borderColor = colorScheme.outline) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Class average", fontSize = 13.5.sp, color = colorScheme.onSurfaceVariant)
                                Text(exam.subject, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Text(
                                    "${GradingEngine.formatScore(analysis.averagePercent)}%",
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = colorScheme.onSurface
                                )
                                Text("${analysis.totalGraded} students", color = colorScheme.primary, fontWeight = FontWeight.SemiBold)
                            }
                            Text(
                                "${GradingEngine.formatScore(analysis.averageScore)} average marks",
                                fontSize = 13.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { (analysis.averagePercent / 100.0).toFloat().coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                                color = colorScheme.primary,
                                trackColor = colorScheme.primaryContainer
                            )
                        }
                    }
                }

                // Class overview 2x2 grid
                item {
                    Text("Class overview", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colorScheme.onBackground)
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricTile(
                                title = "Average",
                                value = GradingEngine.formatScore(analysis.averageScore),
                                subtitle = "${GradingEngine.formatScore(analysis.averagePercent)}%",
                                icon = Icons.Rounded.BarChart,
                                iconTint = colorScheme.primary,
                                iconBg = colorScheme.primaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            MetricTile(
                                title = "Median",
                                value = GradingEngine.formatScore(analysis.medianScore),
                                subtitle = "middle",
                                icon = Icons.AutoMirrored.Rounded.ShowChart,
                                iconTint = palette.blueFg,
                                iconBg = palette.blueBg,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricTile(
                                title = "Highest",
                                value = GradingEngine.formatScore(analysis.highestScore),
                                subtitle = "top",
                                icon = Icons.AutoMirrored.Rounded.TrendingUp,
                                iconTint = palette.passFg,
                                iconBg = palette.passBg,
                                modifier = Modifier.weight(1f)
                            )
                            MetricTile(
                                title = "Lowest",
                                value = GradingEngine.formatScore(analysis.lowestScore),
                                subtitle = "min",
                                icon = Icons.AutoMirrored.Rounded.TrendingDown,
                                iconTint = palette.amberFg,
                                iconBg = palette.amberBg,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Attendance Card
                item {
                    ScanCard(containerColor = colorScheme.surface, borderColor = colorScheme.outline) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Surface(shape = RoundedCornerShape(10.dp), color = palette.blueBg, modifier = Modifier.size(38.dp)) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.HowToReg, null, tint = palette.blueFg)
                                        }
                                    }
                                    Column {
                                        Text("Attendance", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                                        Text("${presentScans.size} of $totalStudentsCount sat this exam", fontSize = 12.5.sp, color = colorScheme.onSurfaceVariant)
                                    }
                                }
                                TextButton(onClick = { showAttendanceDialog = true }) {
                                    Text("Take attendance", fontWeight = FontWeight.SemiBold, color = colorScheme.primary)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("● Graded: ${presentScans.size}", fontSize = 12.5.sp, color = palette.passFg, fontWeight = FontWeight.SemiBold)
                                Text("● Awaiting: $awaitingCount", fontSize = 12.5.sp, color = palette.amberFg, fontWeight = FontWeight.SemiBold)
                                Text("● Absent: ${absentScans.size}", fontSize = 12.5.sp, color = colorScheme.error, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Topic Mastery Breakdown (100% Free!)
                if (analysis.topicMastery.isNotEmpty()) {
                    item {
                        Text("Topic Mastery & Weakness Map", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colorScheme.onBackground)
                    }
                    item {
                        ScanCard(containerColor = colorScheme.surface, borderColor = colorScheme.outline) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                analysis.topicMastery.forEach { t ->
                                    Column {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(t.topic, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = colorScheme.onSurface)
                                            Text(
                                                "${GradingEngine.formatScore(t.accuracyPercent)}% (${t.correct}/${t.totalQuestions})",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (t.accuracyPercent >= 60.0) palette.passFg else colorScheme.error
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        LinearProgressIndicator(
                                            progress = { (t.accuracyPercent / 100.0).toFloat().coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                                            color = if (t.accuracyPercent >= 60.0) palette.passFg else palette.amberFg,
                                            trackColor = colorScheme.surfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Item Analysis & Diagnostics
                if (analysis.itemDiagnostics.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Assessment, null, tint = palette.amberFg, modifier = Modifier.size(20.dp))
                            Text("Item Analysis & Diagnostics", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colorScheme.onBackground)
                        }
                    }
                    itemsIndexed(analysis.itemDiagnostics, key = { _, d -> d.questionNumber }) { _, diag ->
                        ScanCard(
                            containerColor = if (diag.isCancelled) palette.amberBg else colorScheme.surface,
                            borderColor = if (diag.isCancelled) palette.amberBorder else colorScheme.outline
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Q${diag.questionNumber} • Key: ${diag.correctOption?.let { ('A' + it).toString() } ?: "-"}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = colorScheme.onSurface
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "${GradingEngine.formatScore(diag.accuracyPercent)}% correct",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (diag.accuracyPercent >= 50.0) palette.passFg else colorScheme.error
                                        )
                                        IconButton(
                                            onClick = {
                                                onToggleCancelQuestion(
                                                    diag.questionNumber,
                                                    if (diag.isCancelled) null else CancelMode.GIVE_TO_ALL
                                                )
                                            },
                                            modifier = Modifier.size(ScanTouchTargets.MinSize)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Block,
                                                contentDescription = if (diag.isCancelled) {
                                                    "Q${diag.questionNumber} cancelled, tap to restore"
                                                } else {
                                                    "Cancel faulty Q${diag.questionNumber}"
                                                },
                                                tint = if (diag.isCancelled) palette.amberFg else colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    diag.optionCounts.forEachIndexed { optIdx, cnt ->
                                        val isKey = diag.correctOption == optIdx
                                        Text(
                                            "${'A' + optIdx}: $cnt",
                                            fontSize = 12.sp,
                                            fontWeight = if (isKey) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isKey) palette.passFg else colorScheme.onSurfaceVariant
                                        )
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

    if (showAttendanceDialog) {
        var absentRoll by remember { mutableStateOf("") }
        var absentName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAttendanceDialog = false },
            title = { Text("Exam Attendance") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Graded: ${presentScans.size} • Marked Absent: ${absentScans.size}",
                        fontSize = 13.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = absentRoll,
                        onValueChange = { absentRoll = it },
                        label = { Text("Absent Roll Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = absentName,
                        onValueChange = { absentName = it },
                        label = { Text("Student Name (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (absentRoll.isNotBlank()) {
                                onMarkRollAbsent(absentRoll.trim(), absentName.trim())
                                absentRoll = ""
                                absentName = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary
                        ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = ScanTouchTargets.MinSize)
                    ) {
                        Text("Mark Roll Absent", color = colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                    }
                    if (absentScans.isNotEmpty()) {
                        LazyColumn(modifier = Modifier.height(140.dp)) {
                            itemsIndexed(absentScans) { _, ab ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${ab.studentNameSnapshot} (Roll ${ab.rollNumber})", fontSize = 13.sp, color = colorScheme.onSurface, modifier = Modifier.weight(1f))
                                    IconButton(
                                        onClick = { onDeleteScan(ab) },
                                        modifier = Modifier.size(ScanTouchTargets.MinSize)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = "Remove Roll ${ab.rollNumber} from absent list",
                                            tint = colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAttendanceDialog = false }) { Text("Done") }
            }
        )
    }
}

@Composable
private fun RankedStudentCard(
    scan: ScanResultEntity,
    rank: Int,
    onInspect: () -> Unit,
    onViewReport: () -> Unit,
    onWhatsApp: () -> Unit,
    onSendMessage: (() -> Unit)? = null,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    var menuOpen by remember { mutableStateOf(false) }
    val timeFmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()) }

    val medalColor = when (rank) {
        1 -> palette.medalGoldFg
        2 -> palette.medalSilverFg
        3 -> palette.medalBronzeFg
        else -> colorScheme.onSurfaceVariant
    }
    val medalBg = when (rank) {
        1 -> palette.medalGoldBg
        2 -> palette.medalSilverBg
        3 -> palette.medalBronzeBg
        else -> colorScheme.surfaceVariant
    }
    val scoreColor = when {
        scan.percentage >= 75.0 -> palette.passFg
        scan.percentage >= 40.0 -> palette.amberFg
        else -> colorScheme.error
    }

    ScanCard(onClick = onInspect, containerColor = colorScheme.surface, borderColor = colorScheme.outline) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(medalBg),
                    contentAlignment = Alignment.Center
                ) {
                    Text("#$rank", fontWeight = FontWeight.ExtraBold, color = medalColor, fontSize = 14.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        scan.studentNameSnapshot,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusPill("Roll ${scan.rollNumber}", colorScheme.surfaceVariant, colorScheme.onSurface)
                        StatusPill("Set ${scan.detectedSetCode}", palette.purpleBg, palette.purpleFg)
                        Text(timeFmt.format(Date(scan.scannedAt)), fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${GradingEngine.formatScore(scan.totalScore)}/${GradingEngine.formatScore(scan.maxScore)}",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        color = scoreColor
                    )
                    StatusPill(
                        "${GradingEngine.formatScore(scan.percentage)}%",
                        scoreColor.copy(alpha = 0.14f),
                        scoreColor
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "More options for ${scan.studentNameSnapshot}",
                            tint = colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Inspect / Correct Bubbles") }, onClick = { menuOpen = false; onInspect() })
                        DropdownMenuItem(text = { Text("Share on WhatsApp") }, onClick = { menuOpen = false; onWhatsApp() })
                        if (onSendMessage != null) {
                            DropdownMenuItem(text = { Text("Send Score Message (SMS/WA)") }, onClick = { menuOpen = false; onSendMessage() })
                        }
                        DropdownMenuItem(
                            text = { Text("Delete Scan", color = colorScheme.error) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = colorScheme.error) },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { (scan.percentage / 100.0).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                color = scoreColor,
                trackColor = colorScheme.surfaceVariant
            )

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onSendMessage != null) {
                    OutlinedButton(
                        onClick = onSendMessage,
                        modifier = Modifier.heightIn(min = ScanTouchTargets.MinSize),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        border = BorderStroke(1.dp, colorScheme.outline)
                    ) {
                        Icon(Icons.Rounded.Sms, null, modifier = Modifier.size(15.dp), tint = colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                        Text("Msg", fontSize = 12.sp, color = colorScheme.primary, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = onWhatsApp,
                    modifier = Modifier.heightIn(min = ScanTouchTargets.MinSize),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    border = BorderStroke(1.dp, colorScheme.outline)
                ) {
                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(15.dp), tint = colorScheme.primary)
                    Spacer(Modifier.width(4.dp))
                    Text("Card", fontSize = 12.sp, color = colorScheme.primary, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onViewReport,
                    modifier = Modifier.heightIn(min = ScanTouchTargets.MinSize),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    border = BorderStroke(1.dp, colorScheme.outline)
                ) {
                    Icon(Icons.Rounded.PictureAsPdf, null, modifier = Modifier.size(15.dp), tint = colorScheme.error)
                    Spacer(Modifier.width(4.dp))
                    Text("PDF", fontSize = 12.sp, color = colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}
