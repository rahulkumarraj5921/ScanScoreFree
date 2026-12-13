package com.freeomr.scanscore.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.McqItemEntity
import com.freeomr.scanscore.domain.model.DifficultyLevel
import com.freeomr.scanscore.domain.model.McqQuestion
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.theme.ScanColors

/**
 * 100% Offline MCQ Question Bank & Multi-Set (A–D) Paper + Answer Key Generator.
 * Replaces paid AI-credit paper generation with zero-cost offline assembly & shuffling.
 */
@Composable
fun McqStudioScreen(
    mcqItems: List<McqItemEntity>,
    onAddMcq: (McqQuestion) -> Unit,
    onDeleteMcq: (McqItemEntity) -> Unit,
    onGenerateBundleAndExam: (
        title: String,
        subject: String,
        className: String,
        selected: List<McqQuestion>,
        setCount: Int,
        createExam: Boolean,
        exportPdf: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val selectedIds = remember { mutableStateListOf<Long>() }
    var subjectFilter by remember { mutableStateOf("All") }
    var showAddMcqDialog by remember { mutableStateOf(false) }
    var showGenerateDialog by remember { mutableStateOf(false) }

    val subjects = remember(mcqItems) {
        listOf("All") + mcqItems.map { it.subject }.distinct().sorted()
    }
    val visibleItems = remember(mcqItems, subjectFilter) {
        if (subjectFilter == "All") mcqItems else mcqItems.filter { it.subject == subjectFilter }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScanColors.SageBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Offline MCQ Studio", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text("Build multi-set (A–D) question papers & keys offline", fontSize = 12.5.sp, color = ScanColors.MutedText)
            }
            OutlinedButton(
                onClick = { showAddMcqDialog = true },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ScanColors.EmeraldPrimary)
            ) {
                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp), tint = ScanColors.EmeraldPrimary)
                Spacer(Modifier.width(4.dp))
                Text("Add Q", color = ScanColors.EmeraldPrimary, fontWeight = FontWeight.SemiBold)
            }
        }

        // Quick Select & Generate Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    if (selectedIds.size == visibleItems.size) {
                        selectedIds.clear()
                    } else {
                        selectedIds.clear()
                        selectedIds.addAll(visibleItems.map { it.id })
                    }
                },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(if (selectedIds.size == visibleItems.size && visibleItems.isNotEmpty()) "Unselect All" else "Select All (${visibleItems.size})", fontSize = 12.5.sp)
            }
            Button(
                onClick = { showGenerateDialog = true },
                enabled = selectedIds.isNotEmpty(),
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
            ) {
                Icon(Icons.Rounded.PictureAsPdf, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Generate Paper (${selectedIds.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Subject filter chips
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    subjects.take(5).forEach { subj ->
                        FilterChip(
                            selected = subjectFilter == subj,
                            onClick = { subjectFilter = subj },
                            label = { Text(subj, fontSize = 12.sp) }
                        )
                    }
                }
            }

            items(visibleItems, key = { it.id }) { item ->
                val q = item.toDomain()
                val checked = item.id in selectedIds
                ScanCard(
                    onClick = {
                        if (checked) selectedIds.remove(item.id) else selectedIds.add(item.id)
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { c ->
                                if (c) selectedIds.add(item.id) else selectedIds.remove(item.id)
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill(q.subject, ScanColors.EmeraldSoft, ScanColors.EmeraldDark)
                                if (q.topic.isNotBlank()) {
                                    StatusPill(q.topic, ScanColors.SoftSurface, ScanColors.MutedText)
                                }
                                StatusPill(q.difficulty.label, ScanColors.SetPurpleSoft, ScanColors.SetPurple)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(q.stem, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                            Spacer(Modifier.height(4.dp))
                            q.options.forEachIndexed { idx, optText ->
                                val isCorrect = idx == q.correctIndex
                                Text(
                                    text = "${'A' + idx}. $optText" + if (isCorrect) " ✓" else "",
                                    fontSize = 12.5.sp,
                                    fontWeight = if (isCorrect) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCorrect) ScanColors.PassGreen else ScanColors.MutedText
                                )
                            }
                        }
                        IconButton(onClick = { onDeleteMcq(item) }) {
                            Icon(Icons.Rounded.Delete, null, tint = ScanColors.MutedText)
                        }
                    }
                }
            }
        }
    }

    if (showAddMcqDialog) {
        var subject by remember { mutableStateOf("Science") }
        var topic by remember { mutableStateOf("") }
        var stem by remember { mutableStateOf("") }
        var optA by remember { mutableStateOf("") }
        var optB by remember { mutableStateOf("") }
        var optC by remember { mutableStateOf("") }
        var optD by remember { mutableStateOf("") }
        var correctIdx by remember { mutableIntStateOf(0) }

        AlertDialog(
            onDismissRequest = { showAddMcqDialog = false },
            title = { Text("Add Offline MCQ") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject") }, singleLine = true)
                        OutlinedTextField(value = topic, onValueChange = { topic = it }, label = { Text("Topic / Chapter") }, singleLine = true)
                        OutlinedTextField(value = stem, onValueChange = { stem = it }, label = { Text("Question Stem") }, minLines = 2)
                        OutlinedTextField(value = optA, onValueChange = { optA = it }, label = { Text("Option A") }, singleLine = true)
                        OutlinedTextField(value = optB, onValueChange = { optB = it }, label = { Text("Option B") }, singleLine = true)
                        OutlinedTextField(value = optC, onValueChange = { optC = it }, label = { Text("Option C") }, singleLine = true)
                        OutlinedTextField(value = optD, onValueChange = { optD = it }, label = { Text("Option D") }, singleLine = true)
                        Spacer(Modifier.height(6.dp))
                        Text("Correct Answer:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (0..3).forEach { idx ->
                                FilterChip(
                                    selected = correctIdx == idx,
                                    onClick = { correctIdx = idx },
                                    label = { Text(('A' + idx).toString()) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (stem.isNotBlank() && optA.isNotBlank() && optB.isNotBlank()) {
                            onAddMcq(
                                McqQuestion(
                                    subject = subject.trim().ifBlank { "General" },
                                    topic = topic.trim(),
                                    difficulty = DifficultyLevel.MEDIUM,
                                    stem = stem.trim(),
                                    options = listOf(optA.trim(), optB.trim(), optC.trim().ifBlank { "None" }, optD.trim().ifBlank { "All" }),
                                    correctIndex = correctIdx
                                )
                            )
                            showAddMcqDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
                ) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddMcqDialog = false }) { Text("Cancel") } }
        )
    }

    if (showGenerateDialog) {
        var paperTitle by remember { mutableStateOf("Practice Test") }
        var paperSubject by remember { mutableStateOf(if (subjectFilter == "All") "Mixed" else subjectFilter) }
        var paperClass by remember { mutableStateOf("Class 10") }
        var setCount by remember { mutableIntStateOf(4) }
        var createExam by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { showGenerateDialog = false },
            title = { Text("Generate Multi-Set Paper") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = paperTitle, onValueChange = { paperTitle = it }, label = { Text("Paper Title") }, singleLine = true)
                    OutlinedTextField(value = paperSubject, onValueChange = { paperSubject = it }, label = { Text("Subject") }, singleLine = true)
                    OutlinedTextField(value = paperClass, onValueChange = { paperClass = it }, label = { Text("Class / Batch") }, singleLine = true)
                    Text("Shuffled Sets: $setCount (Sets A–${'A' + setCount - 1})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 2, 4).forEach { s ->
                            FilterChip(selected = setCount == s, onClick = { setCount = s }, label = { Text("$s Sets") })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = createExam, onCheckedChange = { createExam = it })
                        Text("Also save Exam & shuffled Answer Keys in app", fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chosen = mcqItems.filter { it.id in selectedIds }.map { it.toDomain() }
                        onGenerateBundleAndExam(
                            paperTitle.trim().ifBlank { "Offline Paper" },
                            paperSubject.trim(),
                            paperClass.trim(),
                            chosen,
                            setCount,
                            createExam,
                            true
                        )
                        showGenerateDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
                ) { Text("Build PDF") }
            },
            dismissButton = { TextButton(onClick = { showGenerateDialog = false }) { Text("Cancel") } }
        )
    }
}
