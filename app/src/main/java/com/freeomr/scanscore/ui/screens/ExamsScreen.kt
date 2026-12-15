package com.freeomr.scanscore.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.AnswerKeyEntity
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.JsonCodec
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.domain.model.AttendanceStatus
import com.freeomr.scanscore.ui.components.EmptyStateBox
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.theme.ScanColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ExamSortMode(val label: String) {
    NEWEST("Newest"),
    NAME("Name"),
    MOST_SCANNED("Most scanned")
}

@Composable
fun ExamsScreen(
    exams: List<ExamEntity>,
    answerKeys: List<AnswerKeyEntity>,
    scanCountsByExam: Map<Long, Int>,
    onBack: (() -> Unit)? = null,
    onCreateExam: () -> Unit,
    onEditExam: (Long) -> Unit,
    onSetAnswerKey: (Long) -> Unit,
    onScanExam: (Long) -> Unit,
    onOpenResults: (Long) -> Unit,
    onPrintOmrPdf: (ExamEntity) -> Unit,
    onDuplicateExam: (ExamEntity) -> Unit,
    onDeleteExam: (ExamEntity) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(ExamSortMode.NEWEST) }

    val examHasKeyMap = remember(answerKeys) {
        answerKeys.groupBy { it.examId }.mapValues { (_, list) ->
            list.any { JsonCodec.fromAnswersJson(it.answersJson).isNotEmpty() }
        }
    }

    val filtered = remember(exams, query, sortMode, scanCountsByExam) {
        val q = query.trim().lowercase()
        val list = if (q.isEmpty()) exams else exams.filter {
            it.title.lowercase().contains(q) || it.subject.lowercase().contains(q) || it.className.lowercase().contains(q)
        }
        when (sortMode) {
            ExamSortMode.NEWEST -> list.sortedByDescending { it.createdAt }
            ExamSortMode.NAME -> list.sortedBy { it.title.lowercase() }
            ExamSortMode.MOST_SCANNED -> list.sortedByDescending { scanCountsByExam[it.id] ?: 0 }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScanColors.SageBackground)
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            }
            Text(
                text = "Exams",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = ScanColors.InkText,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onCreateExam,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ScanColors.EmeraldPrimary),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp), tint = ScanColors.EmeraldPrimary)
                Spacer(Modifier.width(4.dp))
                Text("New Exam", color = ScanColors.EmeraldPrimary, fontWeight = FontWeight.SemiBold)
            }
        }

        // Search & Sort row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search exams") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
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
                    val entries = ExamSortMode.entries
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
                    Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp), tint = ScanColors.InkText)
                    Text(sortMode.label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (filtered.isEmpty()) {
            EmptyStateBox(
                icon = Icons.Rounded.Description,
                title = if (exams.isEmpty()) "No exams created yet" else "No matching exams",
                description = "Create an MCQ exam (10 to 200 questions, Sets A–J, custom negative marking), print its A4 OMR sheet, and start scanning.",
                actionButton = {
                    Button(
                        onClick = onCreateExam,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ScanColors.EmeraldPrimary,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(6.dp))
                        Text("Create First Exam", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered, key = { it.id }) { exam ->
                    val hasAnswerKey = examHasKeyMap[exam.id] == true
                    val scannedCount = scanCountsByExam[exam.id] ?: 0

                    ExamListCard(
                        exam = exam,
                        hasAnswerKey = hasAnswerKey,
                        scannedCount = scannedCount,
                        onOpenResults = { onOpenResults(exam.id) },
                        onScan = { onScanExam(exam.id) },
                        onSetKey = { onSetAnswerKey(exam.id) },
                        onPrintOmr = { onPrintOmrPdf(exam) },
                        onEdit = { onEditExam(exam.id) },
                        onDuplicate = { onDuplicateExam(exam) },
                        onDelete = { onDeleteExam(exam) }
                    )
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun ExamListCard(
    exam: ExamEntity,
    hasAnswerKey: Boolean,
    scannedCount: Int,
    onOpenResults: () -> Unit,
    onScan: () -> Unit,
    onSetKey: () -> Unit,
    onPrintOmr: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    ScanCard {
        Column {
            // Top accent strip (Emerald = Ready, Amber = Answer key needed)
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.32f)
                    .height(5.dp)
                    .background(
                        color = if (hasAnswerKey) ScanColors.EmeraldPrimary else ScanColors.AmberWarn,
                        shape = RoundedCornerShape(bottomEnd = 8.dp)
                    )
            )

            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ScanColors.EmeraldSoft,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Description,
                                contentDescription = null,
                                tint = ScanColors.EmeraldPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = exam.title,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = ScanColors.InkText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(exam.subject)
                                if (exam.className.isNotBlank()) append(" • ${exam.className}")
                            },
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ScanColors.EmeraldPrimary
                        )
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("Set / Edit Answer Key") },
                                leadingIcon = { Icon(Icons.Rounded.Key, null) },
                                onClick = { menuExpanded = false; onSetKey() }
                            )
                            DropdownMenuItem(
                                text = { Text("Print A4 OMR Sheet PDF") },
                                leadingIcon = { Icon(Icons.Rounded.Print, null) },
                                onClick = { menuExpanded = false; onPrintOmr() }
                            )
                            DropdownMenuItem(
                                text = { Text("Edit Exam Settings") },
                                leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                onClick = { menuExpanded = false; onEdit() }
                            )
                            DropdownMenuItem(
                                text = { Text("Duplicate Exam") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                onClick = { menuExpanded = false; onDuplicate() }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete Exam", color = ScanColors.WrongRed) },
                                leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = ScanColors.WrongRed) },
                                onClick = { menuExpanded = false; onDelete() }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Metadata strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.Quiz, null, modifier = Modifier.size(14.dp), tint = ScanColors.MutedText)
                        Text("${exam.questionCount} Q (${exam.optionCount} opt)", fontSize = 12.sp, color = ScanColors.MutedText)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.DocumentScanner, null, modifier = Modifier.size(14.dp), tint = ScanColors.MutedText)
                        Text(
                            if (scannedCount == 0) "No sheets" else "$scannedCount scanned",
                            fontSize = 12.sp,
                            color = ScanColors.MutedText
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.CalendarToday, null, modifier = Modifier.size(13.dp), tint = ScanColors.MutedText)
                        Text(dateFormat.format(Date(exam.createdAt)), fontSize = 12.sp, color = ScanColors.MutedText)
                    }
                }

                if (exam.setCount > 1 || exam.negativeMarks > 0.0) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (exam.setCount > 1) {
                            StatusPill("Sets A–${'A' + exam.setCount - 1}", ScanColors.SetPurpleSoft, ScanColors.SetPurple)
                        }
                        if (exam.negativeMarks > 0.0) {
                            StatusPill("+${exam.positiveMarks} / -${String.format(Locale.US, "%.2f", exam.negativeMarks)}", ScanColors.SoftSurface, ScanColors.MutedText)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Action Buttons Row (mirrors exams.webp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasAnswerKey) {
                        OutlinedButton(
                            onClick = onOpenResults,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ScanColors.BorderSage)
                        ) {
                            Icon(Icons.Rounded.BarChart, null, modifier = Modifier.size(18.dp), tint = ScanColors.InkText)
                            Spacer(Modifier.width(6.dp))
                            Text("Results ($scannedCount)", color = ScanColors.InkText, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onSetKey,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ScanColors.AmberWarn)
                        ) {
                            Icon(Icons.Rounded.WarningAmber, null, modifier = Modifier.size(18.dp), tint = ScanColors.AmberWarn)
                            Spacer(Modifier.width(4.dp))
                            Text("Key needed", color = ScanColors.AmberWarn, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = onPrintOmr,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ScanColors.BorderSage),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Rounded.Print, contentDescription = "Print OMR PDF", tint = ScanColors.InkText, modifier = Modifier.size(18.dp))
                    }

                    if (hasAnswerKey) {
                        Button(
                            onClick = onScan,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ScanColors.EmeraldPrimary,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.DocumentScanner, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Button(
                            onClick = onSetKey,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ScanColors.AmberWarn,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.Key, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Set key", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
