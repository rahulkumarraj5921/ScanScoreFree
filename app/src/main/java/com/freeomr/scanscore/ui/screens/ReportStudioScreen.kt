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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.export.ReportOptions
import com.freeomr.scanscore.data.export.ReportTemplateStyle
import com.freeomr.scanscore.data.export.ReportTitleType
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.domain.model.AttendanceStatus
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.theme.ScanColors

/**
 * 2-step Report Studio mirroring ScanScore's report.webp (100% unlocked free).
 */
@Composable
fun ReportStudioScreen(
    examEntity: ExamEntity,
    scans: List<ScanResultEntity>,
    workspace: WorkspaceEntity?,
    initialScanId: Long? = null,
    onClose: () -> Unit,
    onEditOrg: () -> Unit,
    onGeneratePdf: (options: ReportOptions, audience: String, selectedScan: ScanResultEntity?) -> Unit
) {
    val presentScans by produceState(initialValue = emptyList<ScanResultEntity>(), key1 = scans) {
        value = withContext(Dispatchers.Default) {
            scans.filter { it.attendanceStatus != AttendanceStatus.ABSENT.name }.sortedByDescending { it.totalScore }
        }
    }
    var step by remember { mutableIntStateOf(1) }
    var audience by remember { mutableStateOf("STUDENT") } // STUDENT, CLASS, ALL
    var selectedScan by remember(initialScanId, presentScans) {
        mutableStateOf(presentScans.firstOrNull { it.id == initialScanId } ?: presentScans.firstOrNull())
    }
    var docTitle by remember { mutableStateOf(ReportTitleType.REPORT_CARD) }
    var templateStyle by remember { mutableStateOf(ReportTemplateStyle.CLASSIC_EMERALD) }
    var includeOrgBranding by remember { mutableStateOf(true) }
    var includeSubjectsMastery by remember { mutableStateOf(true) }
    var includeTopicsBreakdown by remember { mutableStateOf(true) }
    var showLetterGrades by remember { mutableStateOf(true) }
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
                Icon(Icons.Rounded.Close, contentDescription = "Close")
            }
            Text("Report Studio", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            StatusPill("$step / 2", ScanColors.EmeraldSoft, ScanColors.EmeraldPrimary)
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (step == 1) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Content", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        StatusPill("1 of 2", ScanColors.EmeraldSoft, ScanColors.EmeraldPrimary)
                    }
                }

                item {
                    Text("Report Audience", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = ScanColors.MutedText)
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudienceOptionRow("Student", Icons.Rounded.Person, audience == "STUDENT") { audience = "STUDENT" }
                        AudienceOptionRow("Class", Icons.Rounded.Groups, audience == "CLASS") { audience = "CLASS" }
                        AudienceOptionRow("All Students", Icons.Rounded.Groups, audience == "ALL") { audience = "ALL" }
                    }
                }

                if (audience == "STUDENT") {
                    item {
                        ScanCard(onClick = { showStudentPicker = true }) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Selected Student", fontWeight = FontWeight.Bold)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        selectedScan?.let { "${it.studentNameSnapshot} • Roll ${it.rollNumber}" }
                                            ?: "No scanned students",
                                        color = ScanColors.MutedText
                                    )
                                    Icon(Icons.Rounded.ChevronRight, null, tint = ScanColors.MutedText)
                                }
                            }
                        }
                    }
                }

                item {
                    Text("Document Title", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = ScanColors.MutedText)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReportTitleType.entries.forEach { t ->
                            FilterChip(
                                selected = docTitle == t,
                                onClick = { docTitle = t },
                                label = { Text(t.title, fontSize = 12.5.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ScanColors.EmeraldSoft,
                                    selectedLabelColor = ScanColors.EmeraldDark
                                )
                            )
                        }
                    }
                }

                // White-label Org Branding Card (100% Free!)
                item {
                    ScanCard(containerColor = ScanColors.EmeraldSoft.copy(alpha = 0.7f)) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.White,
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.School, null, tint = ScanColors.EmeraldPrimary)
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        workspace?.takeIf { it.isOrganisation }?.name ?: "My Coaching / School",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                    Text("On this report (Free Branding)", fontSize = 12.sp, color = ScanColors.EmeraldPrimary)
                                }
                                Switch(
                                    checked = includeOrgBranding,
                                    onCheckedChange = { includeOrgBranding = it },
                                    colors = SwitchDefaults.colors(checkedTrackColor = ScanColors.EmeraldPrimary)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "✎ Edit in organisation settings",
                                color = ScanColors.EmeraldDark,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                modifier = Modifier.clickable(onClick = onEditOrg)
                            )
                        }
                    }
                }

                item {
                    Text("Sections & Mastery", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = ScanColors.MutedText)
                    Spacer(Modifier.height(6.dp))
                    ToggleRow("Subjects Mastery", includeSubjectsMastery) { includeSubjectsMastery = it }
                    ToggleRow("Topics Breakdown", includeTopicsBreakdown) { includeTopicsBreakdown = it }
                    ToggleRow("Show Letter Grades", showLetterGrades) { showLetterGrades = it }
                }
            } else {
                // STEP 2: Choose Template
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Choose Template", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        StatusPill("2 of 2", ScanColors.EmeraldSoft, ScanColors.EmeraldPrimary)
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ReportTemplateStyle.entries.forEach { style ->
                            val selected = templateStyle == style
                            ScanCard(
                                onClick = { templateStyle = style },
                                containerColor = if (selected) ScanColors.EmeraldSoft else ScanColors.CardWhite,
                                borderColor = if (selected) ScanColors.EmeraldPrimary else ScanColors.BorderSage
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.PictureAsPdf, null, tint = ScanColors.EmeraldPrimary)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(style.label, fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                                        Text(
                                            when (style) {
                                                ReportTemplateStyle.CLASSIC_EMERALD -> "Full school header, score badge, mastery bars & rank"
                                                ReportTemplateStyle.MINIMAL_ACADEMIC -> "Clean ink-saving slate layout for fast printing"
                                                ReportTemplateStyle.COMPACT_COMPETITIVE -> "High-contrast percentile & negative mark breakdown"
                                            },
                                            fontSize = 12.5.sp,
                                            color = ScanColors.MutedText
                                        )
                                    }
                                    RadioButton(
                                        selected = selected,
                                        onClick = { templateStyle = style },
                                        colors = RadioButtonDefaults.colors(selectedColor = ScanColors.EmeraldPrimary)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom CTA
        Surface(
            color = Color.White,
            border = BorderStroke(1.dp, ScanColors.BorderSage)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (step == 2) {
                    TextButton(onClick = { step = 1 }, modifier = Modifier.height(50.dp)) {
                        Text("Back", fontWeight = FontWeight.SemiBold)
                    }
                }
                Button(
                    onClick = {
                        if (step == 1) {
                            step = 2
                        } else {
                            val opts = ReportOptions(
                                documentTitle = docTitle,
                                templateStyle = templateStyle,
                                includeOrgBranding = includeOrgBranding,
                                includeSubjectMastery = includeSubjectsMastery,
                                includeTopicBreakdown = includeTopicsBreakdown,
                                showLetterGrades = showLetterGrades
                            )
                            onGeneratePdf(opts, audience, selectedScan)
                        }
                    },
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
                ) {
                    Text(
                        text = if (step == 1) "Next: Choose Template" else "Generate & Open PDF (${examEntity.title})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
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
                                Text("${s.studentNameSnapshot} (Roll ${s.rollNumber})", fontWeight = FontWeight.SemiBold)
                                Text("${s.percentage}%", color = ScanColors.EmeraldPrimary, fontWeight = FontWeight.Bold)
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
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = if (selected) ScanColors.EmeraldPrimary else ScanColors.MutedText)
            Spacer(Modifier.width(12.dp))
            Text(
                label,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = if (selected) ScanColors.EmeraldDark else ScanColors.InkText,
                modifier = Modifier.weight(1f)
            )
            RadioButton(
                selected = selected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(selectedColor = ScanColors.EmeraldPrimary)
            )
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = ScanColors.EmeraldPrimary)
        )
    }
}
