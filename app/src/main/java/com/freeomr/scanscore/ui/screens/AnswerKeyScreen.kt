package com.freeomr.scanscore.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.AnswerKeyEntity
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.JsonCodec
import com.freeomr.scanscore.domain.model.CancelMode
import com.freeomr.scanscore.domain.omr.OfflineMcqEngine
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.theme.ScanColors

@Composable
fun AnswerKeyScreen(
    examEntity: ExamEntity,
    existingKeys: List<AnswerKeyEntity>,
    scannedKeyAnswers: Map<Int, Int>?,
    onConsumeScannedKey: () -> Unit,
    onBack: () -> Unit,
    onScanKeySheet: () -> Unit,
    onToggleCancelQuestion: (Int, CancelMode?) -> Unit,
    onSaveKey: (setCode: String, answers: Map<Int, Int>, topicTags: Map<Int, String>) -> Unit
) {
    val exam = remember(examEntity) { examEntity.toDomain() }
    val setLabels = remember(exam) { exam.setLabels() }
    var activeSet by remember { mutableStateOf(setLabels.firstOrNull() ?: "A") }

    val answersMap = remember { mutableStateMapOf<Int, Int>() }
    val topicMap = remember { mutableStateMapOf<Int, String>() }
    var showBulkPasteDialog by remember { mutableStateOf(false) }
    var editingTopicForQ by remember { mutableStateOf<Int?>(null) }
    var cancellingQ by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(activeSet, existingKeys) {
        val found = existingKeys.firstOrNull { it.setCode == activeSet }
        answersMap.clear()
        topicMap.clear()
        if (found != null) {
            answersMap.putAll(JsonCodec.fromAnswersJson(found.answersJson))
            topicMap.putAll(JsonCodec.fromTopicTagsJson(found.topicTagsJson))
        }
    }

    LaunchedEffect(scannedKeyAnswers) {
        if (scannedKeyAnswers != null && scannedKeyAnswers.isNotEmpty()) {
            answersMap.putAll(scannedKeyAnswers)
            onConsumeScannedKey()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScanColors.SageBackground)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Answer Key • Set $activeSet", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("${answersMap.size} / ${exam.questionCount} answered", fontSize = 12.5.sp, color = ScanColors.MutedText)
            }
            Button(
                onClick = { onSaveKey(activeSet, answersMap.toMap(), topicMap.toMap()) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ScanColors.EmeraldPrimary,
                    contentColor = Color.White
                )
            ) {
                Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }

        // Set Tabs
        if (setLabels.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                setLabels.forEach { setCode ->
                    val hasSaved = existingKeys.any { it.setCode == setCode && JsonCodec.fromAnswersJson(it.answersJson).isNotEmpty() }
                    FilterChip(
                        selected = activeSet == setCode,
                        onClick = { activeSet = setCode },
                        label = { Text("Set $setCode" + if (hasSaved) " ✓" else "") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ScanColors.SetPurple,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }

        // Action Bar: Scan Filled Sheet / Paste Text
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onScanKeySheet,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ScanColors.EmeraldPrimary)
            ) {
                Icon(Icons.Rounded.DocumentScanner, null, modifier = Modifier.size(17.dp), tint = ScanColors.EmeraldPrimary)
                Spacer(Modifier.width(6.dp))
                Text("Scan Key Sheet", color = ScanColors.EmeraldPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = { showBulkPasteDialog = true },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ScanColors.BorderSage)
            ) {
                Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(17.dp), tint = ScanColors.InkText)
                Spacer(Modifier.width(6.dp))
                Text("Paste Key", color = ScanColors.InkText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(exam.questionCount, key = { it + 1 }) { zeroIdx ->
                val qNum = zeroIdx + 1
                val selectedOpt = answersMap[qNum]
                val cancelMode = exam.cancelledQuestions[qNum]
                val topic = topicMap[qNum].orEmpty()

                ScanCard(
                    containerColor = if (cancelMode != null) ScanColors.AmberWarnSoft else ScanColors.CardWhite
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.width(46.dp)) {
                            Text("Q$qNum", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ScanColors.InkText)
                            if (topic.isNotBlank()) {
                                Text(topic, fontSize = 10.sp, color = ScanColors.EmeraldPrimary, maxLines = 1)
                            }
                        }

                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            for (opt in 0 until exam.optionCount) {
                                val isSel = selectedOpt == opt
                                val letter = ('A' + opt).toString()
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(if (isSel) ScanColors.EmeraldPrimary else Color.Transparent)
                                        .border(
                                            width = 1.5.dp,
                                            color = if (isSel) ScanColors.EmeraldPrimary else ScanColors.BorderSage,
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            if (isSel) answersMap.remove(qNum) else answersMap[qNum] = opt
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = letter,
                                        color = if (isSel) Color.White else ScanColors.InkText,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp
                                    )
                                }
                            }
                        }

                        IconButton(onClick = { editingTopicForQ = qNum }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Label,
                                contentDescription = "Topic tag",
                                tint = if (topic.isNotBlank()) ScanColors.EmeraldPrimary else ScanColors.MutedText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = { cancellingQ = qNum }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Rounded.Block,
                                contentDescription = "Cancel faulty question",
                                tint = if (cancelMode != null) ScanColors.AmberWarn else ScanColors.MutedText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBulkPasteDialog) {
        var rawText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBulkPasteDialog = false },
            title = { Text("Paste Answer Key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste either numbered ('1:A, 2:B, 3:C') or continuous letters ('ABCDABCD').",
                        fontSize = 13.sp,
                        color = ScanColors.MutedText
                    )
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        minLines = 4,
                        maxLines = 8,
                        placeholder = { Text("1:A, 2:C, 3:B, 4:D...") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = OfflineMcqEngine.parseAnswerKeyText(rawText, exam.questionCount, exam.optionCount)
                        answersMap.putAll(parsed)
                        showBulkPasteDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ScanColors.EmeraldPrimary,
                        contentColor = Color.White
                    )
                ) {
                    Text("Apply", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkPasteDialog = false }) { Text("Cancel") }
            }
        )
    }

    editingTopicForQ?.let { qNum ->
        var topicDraft by remember(qNum) { mutableStateOf(topicMap[qNum].orEmpty()) }
        AlertDialog(
            onDismissRequest = { editingTopicForQ = null },
            title = { Text("Topic Tag for Q$qNum") },
            text = {
                OutlinedTextField(
                    value = topicDraft,
                    onValueChange = { topicDraft = it },
                    label = { Text("Topic / Chapter (e.g. Trigonometry)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (topicDraft.isBlank()) topicMap.remove(qNum) else topicMap[qNum] = topicDraft.trim()
                        editingTopicForQ = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingTopicForQ = null }) { Text("Close") }
            }
        )
    }

    cancellingQ?.let { qNum ->
        val currentCancel = exam.cancelledQuestions[qNum]
        AlertDialog(
            onDismissRequest = { cancellingQ = null },
            title = { Text("Cancel Defective Q$qNum") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("If a printed question is faulty, choose how marks should be handled:", fontSize = 13.sp)
                    Surface(
                        onClick = { onToggleCancelQuestion(qNum, CancelMode.GIVE_TO_ALL); cancellingQ = null },
                        shape = RoundedCornerShape(10.dp),
                        color = if (currentCancel == CancelMode.GIVE_TO_ALL) ScanColors.EmeraldSoft else ScanColors.SoftSurface
                    ) {
                        Text("Give full marks to all students", modifier = Modifier.fillMaxWidth().padding(12.dp), fontWeight = FontWeight.SemiBold)
                    }
                    Surface(
                        onClick = { onToggleCancelQuestion(qNum, CancelMode.REDISTRIBUTE); cancellingQ = null },
                        shape = RoundedCornerShape(10.dp),
                        color = if (currentCancel == CancelMode.REDISTRIBUTE) ScanColors.EmeraldSoft else ScanColors.SoftSurface
                    ) {
                        Text("Redistribute marks across remaining questions", modifier = Modifier.fillMaxWidth().padding(12.dp), fontWeight = FontWeight.SemiBold)
                    }
                    if (currentCancel != null) {
                        Surface(
                            onClick = { onToggleCancelQuestion(qNum, null); cancellingQ = null },
                            shape = RoundedCornerShape(10.dp),
                            color = ScanColors.WrongRedSoft
                        ) {
                            Text("Restore Q$qNum to normal grading", color = ScanColors.WrongRed, modifier = Modifier.fillMaxWidth().padding(12.dp), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { cancellingQ = null }) { Text("Close") }
            }
        )
    }
}
