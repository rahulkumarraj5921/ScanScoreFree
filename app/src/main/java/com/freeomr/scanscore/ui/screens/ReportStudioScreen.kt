package com.freeomr.scanscore.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.export.ReportOptions
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.domain.model.AttendanceStatus
import com.freeomr.scanscore.domain.omr.GradingEngine
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.theme.ScanColors

/**
 * Clean 1-step PDF Export screen for single Student Report Card, Class Merit List,
 * or All Students batch PDF without redundant steps or paywalls.
 */
@Composable
fun ReportStudioScreen(
    examEntity: ExamEntity,
    scans: List<ScanResultEntity>,
    workspace: WorkspaceEntity?,
    initialScanId: Long? = null,
    onClose: () -> Unit,
    onGeneratePdf: (options: ReportOptions, audience: String, selectedScan: ScanResultEntity?) -> Unit,
    checkedOmrExportProgress: String? = null,
    onGenerateCheckedOmrPdf: ((options: ReportOptions) -> Unit)? = null
) {
    val presentScans = remember(scans) {
        scans.filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }
            .sortedByDescending { it.totalScore }
    }
    var audience by remember { mutableStateOf("STUDENT") } // STUDENT, CLASS, ALL
    var classSortBy by remember { mutableStateOf("RANK") } // RANK, ROLL, NAME
    var selectedScan by remember(initialScanId, presentScans) {
        mutableStateOf(presentScans.firstOrNull { it.id == initialScanId } ?: presentScans.firstOrNull())
    }
    var includeOrgBranding by remember { mutableStateOf(true) }
    var showStudentPicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScanColors.SageBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = ScanColors.InkText)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Download Result PDF", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ScanColors.InkText)
                Text(
                    "${examEntity.title} • ${presentScans.size} graded sheet(s)",
                    fontSize = 12.sp,
                    color = ScanColors.MutedText
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("Select PDF Type", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = ScanColors.MutedText)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudienceOptionRow(
                        label = "Single Student Result Card",
                        subtitle = "Detailed marks, rank, accuracy & answer review",
                        icon = Icons.Rounded.Person,
                        selected = audience == "STUDENT"
                    ) { audience = "STUDENT" }
                    AudienceOptionRow(
                        label = "Class Merit List PDF",
                        subtitle = "All students ranked in one clean table",
                        icon = Icons.Rounded.Groups,
                        selected = audience == "CLASS"
                    ) { audience = "CLASS" }
                    AudienceOptionRow(
                        label = "All Students Report Cards",
                        subtitle = "Multi-page PDF with every student's card",
                        icon = Icons.Rounded.Groups,
                        selected = audience == "ALL"
                    ) { audience = "ALL" }
                    if (onGenerateCheckedOmrPdf != null) {
                        AudienceOptionRow(
                            label = "All Checked OMR Sheets (Preview)",
                            subtitle = "Every student's scanned sheet with green/red rings",
                            icon = Icons.AutoMirrored.Rounded.FactCheck,
                            selected = audience == "CHECKED_OMR"
                        ) { audience = "CHECKED_OMR" }
                    }
                }
            }

            if (audience == "CLASS" || audience == "CHECKED_OMR") {
                item {
                    ScanCard(containerColor = ScanColors.SoftSurface) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (audience == "CHECKED_OMR") "Sort Checked OMR PDF By" else "Sort Class List PDF By",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ScanColors.InkText
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("RANK" to "Merit Rank", "ROLL" to "Roll No", "NAME" to "Name A–Z").forEach { (key, label) ->
                                    val active = classSortBy == key
                                    Surface(
                                        onClick = { classSortBy = key },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (active) ScanColors.EmeraldPrimary else ScanColors.CardWhite,
                                        border = androidx.compose.foundation.BorderStroke(
                                            1.dp,
                                            if (active) ScanColors.EmeraldPrimary else ScanColors.BorderSage
                                        )
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (active) Color.White else ScanColors.InkText,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (audience == "STUDENT") {
                item {
                    if (presentScans.isEmpty()) {
                        ScanCard(containerColor = ScanColors.AmberWarnSoft, borderColor = ScanColors.AmberWarn) {
                            Text(
                                "No scanned OMR sheets yet for this exam. Scan a student sheet first to generate a Result PDF.",
                                fontSize = 13.sp,
                                color = ScanColors.InkText,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    } else {
                        ScanCard(onClick = { showStudentPicker = true }) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Student", fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, color = ScanColors.InkText)
                                Spacer(Modifier.weight(1f))
                                val sel = selectedScan
                                val summaryText = if (sel != null) {
                                    val displayName = sel.studentNameSnapshot.takeIf { it.isNotBlank() } ?: "Student"
                                    "$displayName • Roll ${sel.rollNumber} (${GradingEngine.formatScore(sel.percentage)}%)"
                                } else {
                                    "Choose student"
                                }
                                Text(summaryText, color = ScanColors.EmeraldPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Rounded.ChevronRight, null, tint = ScanColors.MutedText)
                            }
                        }
                    }
                }
            }

            if (workspace?.isOrganisation == true) {
                item {
                    ScanCard(containerColor = ScanColors.SoftSurface) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ScanColors.CardWhite,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.School,
                                    contentDescription = null,
                                    tint = ScanColors.EmeraldPrimary,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Include Coaching Header & Logo", fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, color = ScanColors.InkText)
                                Text(workspace.name, fontSize = 12.sp, color = ScanColors.MutedText)
                            }
                            Switch(
                                checked = includeOrgBranding,
                                onCheckedChange = { includeOrgBranding = it },
                                colors = SwitchDefaults.colors(checkedTrackColor = ScanColors.EmeraldPrimary)
                            )
                        }
                    }
                }
            }
        }

        Surface(shadowElevation = 8.dp, color = ScanColors.CardWhite) {
            val isExportingChecked = audience == "CHECKED_OMR" && checkedOmrExportProgress != null
            val canGenerate = presentScans.isNotEmpty() &&
                (audience != "STUDENT" || selectedScan != null) &&
                !isExportingChecked
            val btnLabel = when {
                presentScans.isEmpty() -> "Scan a Sheet First"
                isExportingChecked -> checkedOmrExportProgress ?: "Preparing Checked OMR..."
                audience == "CHECKED_OMR" -> "Download All Checked OMR PDF"
                audience == "CLASS" -> "Download Class Merit List PDF"
                audience == "ALL" -> "Download All Report Cards PDF"
                else -> "Download Student Result PDF"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val opts = ReportOptions(includeOrgBranding = includeOrgBranding, classSortBy = classSortBy)
                        if (audience == "CHECKED_OMR" && onGenerateCheckedOmrPdf != null) {
                            onGenerateCheckedOmrPdf(opts)
                        } else {
                            onGeneratePdf(opts, audience, selectedScan)
                        }
                    },
                    enabled = canGenerate,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ScanColors.EmeraldPrimary,
                        contentColor = Color.White,
                        disabledContainerColor = ScanColors.BorderSage,
                        disabledContentColor = ScanColors.MutedText
                    )
                ) {
                    Icon(
                        Icons.Rounded.PictureAsPdf,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (canGenerate) Color.White else ScanColors.MutedText
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = btnLabel,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = if (canGenerate) Color.White else ScanColors.MutedText
                    )
                }
            }
        }
    }

    if (showStudentPicker) {
        var studentQuery by remember { mutableStateOf("") }
        val filteredStudents = remember(presentScans, studentQuery) {
            val q = studentQuery.trim().lowercase()
            val list = if (q.isEmpty()) presentScans else presentScans.filter {
                it.studentNameSnapshot.lowercase().contains(q) || it.rollNumber.lowercase().contains(q)
            }
            list.take(200)
        }
        AlertDialog(
            onDismissRequest = { showStudentPicker = false },
            title = { Text("Select Student (${presentScans.size})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = studentQuery,
                        onValueChange = { studentQuery = it },
                        placeholder = { Text("Search name or roll...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(modifier = Modifier.height(240.dp)) {
                        items(filteredStudents.size, key = { filteredStudents[it].id }) { idx ->
                            val s = filteredStudents[idx]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedScan = s
                                        showStudentPicker = false
                                    }
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "${s.studentNameSnapshot.ifBlank { "Student" }} (Roll ${s.rollNumber})",
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${GradingEngine.formatScore(s.percentage)}%",
                                    color = ScanColors.EmeraldPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStudentPicker = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun AudienceOptionRow(
    label: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    ScanCard(
        onClick = onClick,
        containerColor = if (selected) ScanColors.EmeraldSoft else ScanColors.CardWhite,
        borderColor = if (selected) ScanColors.EmeraldPrimary else ScanColors.BorderSage
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = if (selected) ScanColors.EmeraldPrimary else ScanColors.MutedText)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    label,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = if (selected) ScanColors.EmeraldDark else ScanColors.InkText
                )
                Text(
                    subtitle,
                    fontSize = 12.sp,
                    color = ScanColors.MutedText
                )
            }
            RadioButton(
                selected = selected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(selectedColor = ScanColors.EmeraldPrimary)
            )
        }
    }
}
