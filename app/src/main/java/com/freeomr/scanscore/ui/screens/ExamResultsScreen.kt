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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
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
import com.freeomr.scanscore.ui.theme.ScanColors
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
    onDownloadAllCheckedOmr: (() -> Unit)? = null
) {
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
            .background(ScanColors.SageBackground)
    ) {
        // Header (mirrors rank.webp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = exam.title,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                onClick = { onOpenReportStudio(null) },
                shape = RoundedCornerShape(10.dp),
                color = ScanColors.CardWhite,
                border = BorderStroke(1.dp, ScanColors.BorderSage)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Rounded.PictureAsPdf, null, tint = ScanColors.WrongRed, modifier = Modifier.size(16.dp))
                    Text("Export PDF", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
            IconButton(onClick = onExportCsv) {
                Icon(Icons.Rounded.FileDownload, contentDescription = "Export CSV", tint = ScanColors.EmeraldPrimary)
            }
            if (onOpenHardwareScanner != null) {
                IconButton(onClick = onOpenHardwareScanner) {
                    Icon(Icons.Rounded.Print, contentDescription = "Wi-Fi / ADF Scanner", tint = ScanColors.EmeraldPrimary)
                }
            }
        }

        // Export & Share banner
        Surface(
            onClick = onExportCsv,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(12.dp),
            color = ScanColors.CardWhite,
            border = BorderStroke(1.dp, ScanColors.BorderSage)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Share, null, tint = ScanColors.EmeraldPrimary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Export CSV spreadsheet & share full marks",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ScanColors.EmeraldPrimary,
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
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(12.dp),
                color = if (presentScans.isNotEmpty()) ScanColors.EmeraldSoft else ScanColors.SoftSurface,
                border = BorderStroke(1.dp, if (presentScans.isNotEmpty()) ScanColors.EmeraldPrimary.copy(alpha = 0.35f) else ScanColors.BorderSage)
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.FactCheck,
                            contentDescription = null,
                            tint = if (presentScans.isNotEmpty()) ScanColors.EmeraldDark else ScanColors.MutedText,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = checkedOmrExportProgress ?: "Download All Checked OMR Sheets PDF (${presentScans.size})",
                                fontSize = 12.8.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (presentScans.isNotEmpty()) ScanColors.EmeraldDark else ScanColors.MutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isExportingChecked) "Generating preview sheets with green/red rings..."
                                else "All students' preview-checked sheets together • 1 per page",
                                fontSize = 11.sp,
                                color = ScanColors.MutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isExportingChecked) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = ScanColors.EmeraldPrimary
                            )
                        } else {
                            Icon(
                                Icons.Rounded.PictureAsPdf,
                                contentDescription = null,
                                tint = if (presentScans.isNotEmpty()) ScanColors.WrongRed else ScanColors.MutedText,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    if (isExportingChecked) {
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = ScanColors.EmeraldPrimary
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Tabs: Students (N) | Class analysis
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = ScanColors.SageBackground,
            contentColor = ScanColors.EmeraldPrimary,
            indicator = { tabPositions ->
                SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                    color = ScanColors.EmeraldPrimary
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
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = Color.White,
                                focusedBorderColor = ScanColors.EmeraldPrimary,
                                unfocusedBorderColor = ScanColors.BorderSage
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            onClick = {
                                val entries = ResultSortMode.entries
                                sortMode = entries[(entries.indexOf(sortMode) + 1) % entries.size]
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, ScanColors.BorderSage)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.SwapVert, null, modifier = Modifier.size(18.dp))
                                Text(sortMode.label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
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
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    color = ScanColors.EmeraldSoft,
                                    border = BorderStroke(1.dp, ScanColors.EmeraldPrimary.copy(alpha = 0.25f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(Icons.Rounded.Sync, null, tint = ScanColors.EmeraldPrimary, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            if (exam.className.isNotBlank()) "Match Names (${exam.className})" else "Match Class Names",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = ScanColors.EmeraldPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (onOpenStudentsList != null) {
                                Surface(
                                    onClick = onOpenStudentsList,
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, ScanColors.BorderSage)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Rounded.Groups, null, tint = ScanColors.InkText, modifier = Modifier.size(16.dp))
                                        Text("Class List", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ScanColors.InkText)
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
                    ScanCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Class Avg", fontSize = 12.sp, color = ScanColors.MutedText)
                                Text(
                                    avgPctStr,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ScanColors.EmeraldPrimary
                                )
                                Text(
                                    "$avgScoreStr/${GradingEngine.formatScore(exam.questionCount * exam.markingScheme.positiveMarks)}",
                                    fontSize = 11.sp,
                                    color = ScanColors.MutedText
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Top Score", fontSize = 12.sp, color = ScanColors.MutedText)
                                Text(
                                    highStr,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ScanColors.PassGreen
                                )
                                Text("marks", fontSize = 11.sp, color = ScanColors.MutedText)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Pass Rate", fontSize = 12.sp, color = ScanColors.MutedText)
                                Text(
                                    passPctStr,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ScanColors.AmberWarn
                                )
                                Text(passSubStr, fontSize = 11.sp, color = ScanColors.MutedText)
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
                                        containerColor = ScanColors.EmeraldPrimary,
                                        contentColor = Color.White
                                    )
                                ) {
                                    Text("Scan Sheets Now", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                if (onOpenHardwareScanner != null) {
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(
                                        onClick = onOpenHardwareScanner,
                                        border = BorderStroke(1.dp, ScanColors.EmeraldPrimary)
                                    ) {
                                        Icon(Icons.Rounded.Print, null, tint = ScanColors.EmeraldPrimary, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Wi-Fi Printer / ADF Scanner", color = ScanColors.EmeraldPrimary, fontWeight = FontWeight.SemiBold)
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
                            onDelete = { onDeleteScan(scan) }
                        )
                    }
                }
            }
        } else {
            // CLASS ANALYSIS & ITEM DIAGNOSTICS TAB (mirrors analysis.webp)
            val totalStudentsCount = presentScans.size + absentScans.size
            val awaitingCount = 0

            if (analysis == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = ScanColors.EmeraldPrimary)
                        Text("Computing class & item diagnostics...", color = ScanColors.MutedText, fontSize = 13.5.sp)
                    }
                }
            } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Class Average Highlight Card
                item {
                    ScanCard {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Class average", fontSize = 13.5.sp, color = ScanColors.MutedText)
                                Text(exam.subject, fontWeight = FontWeight.Bold, color = ScanColors.EmeraldPrimary)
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
                                    color = ScanColors.InkText
                                )
                                Text("${analysis.totalGraded} students", color = ScanColors.EmeraldPrimary, fontWeight = FontWeight.SemiBold)
                            }
                            Text(
                                "${GradingEngine.formatScore(analysis.averageScore)} average marks",
                                fontSize = 13.sp,
                                color = ScanColors.MutedText
                            )
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { (analysis.averagePercent / 100.0).toFloat().coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                                color = ScanColors.EmeraldPrimary,
                                trackColor = ScanColors.EmeraldSoft
                            )
                        }
                    }
                }

                // Class overview 2x2 grid
                item {
                    Text("Class overview", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricTile(
                                title = "Average",
                                value = GradingEngine.formatScore(analysis.averageScore),
                                subtitle = "${GradingEngine.formatScore(analysis.averagePercent)}%",
                                icon = Icons.Rounded.BarChart,
                                iconTint = ScanColors.EmeraldPrimary,
                                iconBg = ScanColors.EmeraldSoft,
                                modifier = Modifier.weight(1f)
                            )
                            MetricTile(
                                title = "Median",
                                value = GradingEngine.formatScore(analysis.medianScore),
                                subtitle = "middle",
                                icon = Icons.AutoMirrored.Rounded.ShowChart,
                                iconTint = ScanColors.InfoBlue,
                                iconBg = ScanColors.InfoBlueSoft,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricTile(
                                title = "Highest",
                                value = GradingEngine.formatScore(analysis.highestScore),
                                subtitle = "top",
                                icon = Icons.AutoMirrored.Rounded.TrendingUp,
                                iconTint = ScanColors.PassGreen,
                                iconBg = ScanColors.PassGreenSoft,
                                modifier = Modifier.weight(1f)
                            )
                            MetricTile(
                                title = "Lowest",
                                value = GradingEngine.formatScore(analysis.lowestScore),
                                subtitle = "min",
                                icon = Icons.AutoMirrored.Rounded.TrendingDown,
                                iconTint = ScanColors.AmberWarn,
                                iconBg = ScanColors.AmberWarnSoft,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Attendance Card
                item {
                    ScanCard {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Surface(shape = RoundedCornerShape(10.dp), color = ScanColors.InfoBlueSoft, modifier = Modifier.size(38.dp)) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.HowToReg, null, tint = ScanColors.InfoBlue)
                                        }
                                    }
                                    Column {
                                        Text("Attendance", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        Text("${presentScans.size} of $totalStudentsCount sat this exam", fontSize = 12.5.sp, color = ScanColors.MutedText)
                                    }
                                }
                                TextButton(onClick = { showAttendanceDialog = true }) {
                                    Text("Take attendance", fontWeight = FontWeight.SemiBold, color = ScanColors.EmeraldPrimary)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("● Graded: ${presentScans.size}", fontSize = 12.5.sp, color = ScanColors.PassGreen, fontWeight = FontWeight.SemiBold)
                                Text("● Awaiting: $awaitingCount", fontSize = 12.5.sp, color = ScanColors.AmberWarn, fontWeight = FontWeight.SemiBold)
                                Text("● Absent: ${absentScans.size}", fontSize = 12.5.sp, color = ScanColors.WrongRed, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Topic Mastery Breakdown (100% Free!)
                if (analysis.topicMastery.isNotEmpty()) {
                    item {
                        Text("Topic Mastery & Weakness Map", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    item {
                        ScanCard {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                analysis.topicMastery.forEach { t ->
                                    Column {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(t.topic, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                            Text(
                                                "${GradingEngine.formatScore(t.accuracyPercent)}% (${t.correct}/${t.totalQuestions})",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (t.accuracyPercent >= 60.0) ScanColors.PassGreen else ScanColors.WrongRed
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        LinearProgressIndicator(
                                            progress = { (t.accuracyPercent / 100.0).toFloat().coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                                            color = if (t.accuracyPercent >= 60.0) ScanColors.PassGreen else ScanColors.AmberWarn,
                                            trackColor = ScanColors.SoftSurface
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
                            Icon(Icons.Rounded.Assessment, null, tint = ScanColors.AmberWarn, modifier = Modifier.size(20.dp))
                            Text("Item Analysis & Diagnostics", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                    }
                    itemsIndexed(analysis.itemDiagnostics, key = { _, d -> d.questionNumber }) { _, diag ->
                        ScanCard(
                            containerColor = if (diag.isCancelled) ScanColors.AmberWarnSoft else ScanColors.CardWhite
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
                                        fontSize = 14.sp
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "${GradingEngine.formatScore(diag.accuracyPercent)}% correct",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (diag.accuracyPercent >= 50.0) ScanColors.PassGreen else ScanColors.WrongRed
                                        )
                                        IconButton(
                                            onClick = {
                                                onToggleCancelQuestion(
                                                    diag.questionNumber,
                                                    if (diag.isCancelled) null else CancelMode.GIVE_TO_ALL
                                                )
                                            },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Block,
                                                contentDescription = "Cancel faulty question",
                                                tint = if (diag.isCancelled) ScanColors.AmberWarn else ScanColors.MutedText,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    diag.optionCounts.forEachIndexed { optIdx, cnt ->
                                        val isKey = diag.correctOption == optIdx
                                        Text(
                                            "${'A' + optIdx}: $cnt",
                                            fontSize = 12.sp,
                                            fontWeight = if (isKey) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isKey) ScanColors.PassGreen else ScanColors.MutedText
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
                        color = ScanColors.MutedText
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
                            containerColor = ScanColors.EmeraldPrimary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Mark Roll Absent", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    if (absentScans.isNotEmpty()) {
                        LazyColumn(modifier = Modifier.height(140.dp)) {
                            itemsIndexed(absentScans) { _, ab ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${ab.studentNameSnapshot} (Roll ${ab.rollNumber})", fontSize = 13.sp)
                                    IconButton(onClick = { onDeleteScan(ab) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = ScanColors.WrongRed, modifier = Modifier.size(16.dp))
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
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val timeFmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()) }

    val medalColor = when (rank) {
        1 -> Color(0xFFD97706)
        2 -> Color(0xFF64748B)
        3 -> Color(0xFFB45309)
        else -> ScanColors.MutedText
    }
    val medalBg = when (rank) {
        1 -> Color(0xFFFEF3C7)
        2 -> Color(0xFFF1F5F9)
        3 -> Color(0xFFFFEDD5)
        else -> ScanColors.SoftSurface
    }
    val scoreColor = when {
        scan.percentage >= 75.0 -> ScanColors.PassGreen
        scan.percentage >= 40.0 -> ScanColors.AmberWarn
        else -> ScanColors.WrongRed
    }

    ScanCard(onClick = onInspect) {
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusPill("Roll ${scan.rollNumber}", ScanColors.SoftSurface, ScanColors.InkText)
                        StatusPill("Set ${scan.detectedSetCode}", ScanColors.SetPurpleSoft, ScanColors.SetPurple)
                        Text(timeFmt.format(Date(scan.scannedAt)), fontSize = 11.sp, color = ScanColors.MutedText)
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
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Inspect / Correct Bubbles") }, onClick = { menuOpen = false; onInspect() })
                        DropdownMenuItem(text = { Text("Share on WhatsApp") }, onClick = { menuOpen = false; onWhatsApp() })
                        DropdownMenuItem(
                            text = { Text("Delete Scan", color = ScanColors.WrongRed) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = ScanColors.WrongRed) },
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
                trackColor = ScanColors.SoftSurface
            )

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onWhatsApp,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, ScanColors.BorderSage)
                ) {
                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(15.dp), tint = ScanColors.EmeraldPrimary)
                    Spacer(Modifier.width(5.dp))
                    Text("WhatsApp", fontSize = 12.5.sp, color = ScanColors.EmeraldPrimary, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onViewReport,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, ScanColors.BorderSage)
                ) {
                    Icon(Icons.Rounded.PictureAsPdf, null, modifier = Modifier.size(15.dp), tint = ScanColors.WrongRed)
                    Spacer(Modifier.width(5.dp))
                    Text("Result PDF", fontSize = 12.5.sp, color = ScanColors.InkText, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
