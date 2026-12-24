package com.freeomr.scanscore.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.AnswerKeyDraftStore
import com.freeomr.scanscore.data.local.AnswerKeyEntity
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.JsonCodec
import com.freeomr.scanscore.domain.model.CancelMode
import com.freeomr.scanscore.domain.omr.OfflineMcqEngine
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.theme.ScanTheme

@Composable
fun AnswerKeyScreen(
    examEntity: ExamEntity,
    existingKeys: List<AnswerKeyEntity>,
    keysLoaded: Boolean = true,
    scannedKeyAnswers: Map<Int, Int>?,
    onConsumeScannedKey: () -> Unit,
    onBack: () -> Unit,
    onScanKeySheet: () -> Unit,
    onToggleCancelQuestion: (Int, CancelMode?, String?) -> Unit,
    onSaveKey: (setCode: String, answers: Map<Int, Int>, topicTags: Map<Int, String>) -> Unit
) {
    val context = LocalContext.current
    val draftStore = remember(context) { AnswerKeyDraftStore(context) }

    val exam = remember(examEntity) { examEntity.toDomain() }
    val setLabels = remember(exam) { exam.setLabels() }
    var activeSet by rememberSaveable(exam.id) { mutableStateOf(setLabels.firstOrNull() ?: "A") }
    if (activeSet !in setLabels && setLabels.isNotEmpty()) {
        activeSet = setLabels.first()
    }

    val answersMap = remember(exam.id) { mutableStateMapOf<Int, Int>() }
    val topicMap = remember(exam.id) { mutableStateMapOf<Int, String>() }
    var baselineAnswers by remember(exam.id) { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var baselineTopics by remember(exam.id) { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var hydratedForSet by remember(exam.id) { mutableStateOf<String?>(null) }
    var restoredDraftBanner by remember(exam.id) { mutableStateOf(false) }
    var draftSetCodes by remember(exam.id) {
        mutableStateOf(setLabels.filter { draftStore.hasDraft(exam.id, it) }.toSet())
    }

    var showBulkPasteDialog by remember { mutableStateOf(false) }
    var showUnsavedExitDialog by remember { mutableStateOf(false) }
    var editingTopicForQ by remember { mutableStateOf<Int?>(null) }
    var cancellingQ by remember { mutableStateOf<Int?>(null) }

    // Hydrate once per set switch after Room keys finish loading.
    // Never keyed on examEntity or background existingKeys emissions so unsaved edits are never wiped.
    LaunchedEffect(exam.id, activeSet, keysLoaded) {
        if (!keysLoaded) return@LaunchedEffect
        val found = existingKeys.firstOrNull { it.setCode == activeSet }
        val savedAnswers = found?.let { JsonCodec.fromAnswersJson(it.answersJson) }.orEmpty()
        val savedTopics = found?.let { JsonCodec.fromTopicTagsJson(it.topicTagsJson) }.orEmpty()
        baselineAnswers = savedAnswers
        baselineTopics = savedTopics

        val draft = draftStore.loadDraft(exam.id, activeSet)
        val draftHasChanges = draft != null && (draft.answers != savedAnswers || draft.topicTags != savedTopics)
        answersMap.clear()
        topicMap.clear()
        if (draftHasChanges) {
            answersMap.putAll(draft.answers)
            topicMap.putAll(draft.topicTags)
            restoredDraftBanner = true
            draftSetCodes = draftSetCodes + activeSet
        } else {
            if (draft != null) {
                draftStore.clearDraft(exam.id, activeSet)
                draftSetCodes = draftSetCodes - activeSet
            }
            answersMap.putAll(savedAnswers)
            topicMap.putAll(savedTopics)
            restoredDraftBanner = false
        }
        hydratedForSet = activeSet
    }

    val currentAnswersSnapshot = answersMap.toMap()
    val currentTopicsSnapshot = topicMap.toMap()
    val hasUnsavedChanges = hydratedForSet == activeSet &&
        (currentAnswersSnapshot != baselineAnswers || currentTopicsSnapshot != baselineTopics)

    // Auto-persist unsaved edits on every change so accidental back/tab switch/kill never loses work.
    LaunchedEffect(exam.id, activeSet, hydratedForSet, currentAnswersSnapshot, currentTopicsSnapshot) {
        if (hydratedForSet != activeSet) return@LaunchedEffect
        if (currentAnswersSnapshot != baselineAnswers || currentTopicsSnapshot != baselineTopics) {
            draftStore.saveDraft(exam.id, activeSet, currentAnswersSnapshot, currentTopicsSnapshot)
            if (activeSet !in draftSetCodes) draftSetCodes = draftSetCodes + activeSet
        } else {
            draftStore.clearDraft(exam.id, activeSet)
            if (activeSet in draftSetCodes) draftSetCodes = draftSetCodes - activeSet
            restoredDraftBanner = false
        }
    }

    LaunchedEffect(scannedKeyAnswers, hydratedForSet, activeSet) {
        if (hydratedForSet == activeSet && scannedKeyAnswers != null && scannedKeyAnswers.isNotEmpty()) {
            answersMap.putAll(scannedKeyAnswers)
            onConsumeScannedKey()
        }
    }

    val handleBackAttempt = {
        if (hasUnsavedChanges) {
            showUnsavedExitDialog = true
        } else {
            onBack()
        }
    }

    BackHandler(enabled = true) {
        handleBackAttempt()
    }

    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = handleBackAttempt) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = colorScheme.onBackground)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Answer Key • Set $activeSet", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colorScheme.onBackground)
                Text(
                    buildString {
                        append("${answersMap.size} / ${exam.questionCount} answered")
                        if (hasUnsavedChanges) append(" • Unsaved")
                    },
                    fontSize = 12.5.sp,
                    color = if (hasUnsavedChanges) palette.amberFg else colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = { onSaveKey(activeSet, currentAnswersSnapshot, currentTopicsSnapshot) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary
                )
            ) {
                Icon(Icons.Rounded.Check, null, tint = colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save", color = colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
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
                    val hasDraft = setCode in draftSetCodes
                    val suffix = when {
                        hasDraft -> " •"
                        hasSaved -> " ✓"
                        else -> ""
                    }
                    FilterChip(
                        selected = activeSet == setCode,
                        onClick = { activeSet = setCode },
                        label = { Text("Set $setCode$suffix") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colorScheme.tertiary,
                            selectedLabelColor = colorScheme.onTertiary
                        )
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }

        if (restoredDraftBanner && hasUnsavedChanges) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
                color = palette.amberBg,
                border = BorderStroke(1.dp, palette.amberBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Unsaved draft restored for Set $activeSet",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            draftStore.clearDraft(exam.id, activeSet)
                            draftSetCodes = draftSetCodes - activeSet
                            answersMap.clear()
                            answersMap.putAll(baselineAnswers)
                            topicMap.clear()
                            topicMap.putAll(baselineTopics)
                            restoredDraftBanner = false
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("Discard", fontSize = 12.sp, color = palette.redFg, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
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
                border = BorderStroke(1.dp, colorScheme.primary)
            ) {
                Icon(Icons.Rounded.DocumentScanner, null, modifier = Modifier.size(17.dp), tint = colorScheme.primary)
                Spacer(Modifier.width(6.dp))
                Text("Scan Key Sheet", color = colorScheme.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = { showBulkPasteDialog = true },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colorScheme.outline)
            ) {
                Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(17.dp), tint = colorScheme.onSurface)
                Spacer(Modifier.width(6.dp))
                Text("Paste Key", color = colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(exam.questionCount, key = { it + 1 }) { zeroIdx ->
                val qNum = zeroIdx + 1
                val selectedOpt = answersMap[qNum]
                val setCancel = exam.cancelledQuestionsBySet[activeSet]?.get(qNum)
                val globalCancel = exam.cancelledQuestions[qNum]
                val cancelMode = setCancel ?: globalCancel
                val cancelScopeBadge = when {
                    setCancel != null && setLabels.size > 1 ->
                        if (setCancel == CancelMode.GIVE_TO_ALL) "Bonus $activeSet" else "Redist $activeSet"
                    globalCancel != null && setLabels.size > 1 ->
                        if (globalCancel == CancelMode.GIVE_TO_ALL) "Bonus All" else "Redist All"
                    cancelMode != null ->
                        if (cancelMode == CancelMode.GIVE_TO_ALL) "Bonus" else "Redist"
                    else -> null
                }
                val topic = topicMap[qNum].orEmpty()

                ScanCard(
                    containerColor = if (cancelMode != null) palette.amberBg else colorScheme.surface,
                    borderColor = if (cancelMode != null) palette.amberBorder else colorScheme.outline
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.width(54.dp)) {
                            Text("Q$qNum", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = colorScheme.onSurface)
                            if (cancelScopeBadge != null) {
                                Text(cancelScopeBadge, fontSize = 9.5.sp, color = palette.amberFg, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            } else if (topic.isNotBlank()) {
                                Text(topic, fontSize = 10.sp, color = colorScheme.primary, maxLines = 1)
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
                                        .background(if (isSel) colorScheme.primary else Color.Transparent)
                                        .border(
                                            width = 1.5.dp,
                                            color = if (isSel) colorScheme.primary else colorScheme.outline,
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            if (isSel) answersMap.remove(qNum) else answersMap[qNum] = opt
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = letter,
                                        color = if (isSel) colorScheme.onPrimary else colorScheme.onSurface,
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
                                tint = if (topic.isNotBlank()) colorScheme.primary else colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = { cancellingQ = qNum }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Rounded.Block,
                                contentDescription = "Cancel faulty question",
                                tint = if (cancelMode != null) palette.amberFg else colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showUnsavedExitDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedExitDialog = false },
            title = { Text("Unsaved Answer Key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Set $activeSet has unsaved changes. Your draft is auto-saved — choose what to do:",
                        fontSize = 13.5.sp,
                        color = colorScheme.onSurface
                    )
                    Surface(
                        onClick = {
                            showUnsavedExitDialog = false
                            onSaveKey(activeSet, currentAnswersSnapshot, currentTopicsSnapshot)
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = colorScheme.primary
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Rounded.Save, null, modifier = Modifier.size(16.dp), tint = colorScheme.onPrimary)
                            Spacer(Modifier.width(6.dp))
                            Text("Save & Exit", color = colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Surface(
                        onClick = {
                            showUnsavedExitDialog = false
                            onBack()
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = colorScheme.primaryContainer
                    ) {
                        Text(
                            "Keep Draft & Exit (continue later)",
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                    Surface(
                        onClick = {
                            draftStore.clearDraft(exam.id, activeSet)
                            draftSetCodes = draftSetCodes - activeSet
                            showUnsavedExitDialog = false
                            onBack()
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = palette.redBg
                    ) {
                        Text(
                            "Discard Changes & Exit",
                            color = palette.redFg,
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showUnsavedExitDialog = false }) {
                    Text("Stay & Edit")
                }
            }
        )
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
                        color = colorScheme.onSurfaceVariant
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
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary
                    )
                ) {
                    Text("Apply", color = colorScheme.onPrimary, fontWeight = FontWeight.Bold)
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
        val setCancel = exam.cancelledQuestionsBySet[activeSet]?.get(qNum)
        val globalCancel = exam.cancelledQuestions[qNum]
        val isMultiSet = setLabels.size > 1
        val targetScope: String? = if (isMultiSet) activeSet else null

        AlertDialog(
            onDismissRequest = { cancellingQ = null },
            title = {
                Text(if (isMultiSet) "Bonus / Cancel Q$qNum (Set $activeSet)" else "Cancel Defective Q$qNum")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (isMultiSet) {
                            when {
                                globalCancel != null -> "Currently applied to ALL sets. Restore ALL sets first if you want bonus marks for Set $activeSet only."
                                setCancel != null -> "Currently applied to Set $activeSet only. Other sets are unaffected."
                                else -> "Choose whether bonus/cancel marks apply to Set $activeSet only or to all sets:"
                            }
                        } else {
                            "If a printed question is faulty, choose how marks should be handled:"
                        },
                        fontSize = 13.sp,
                        color = colorScheme.onSurface
                    )
                    Surface(
                        onClick = { onToggleCancelQuestion(qNum, CancelMode.GIVE_TO_ALL, targetScope); cancellingQ = null },
                        shape = RoundedCornerShape(10.dp),
                        color = if (setCancel == CancelMode.GIVE_TO_ALL || (!isMultiSet && globalCancel == CancelMode.GIVE_TO_ALL)) colorScheme.primaryContainer else colorScheme.surfaceVariant
                    ) {
                        Text(
                            if (isMultiSet) "Give full marks to Set $activeSet only" else "Give full marks to all students",
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            color = colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Surface(
                        onClick = { onToggleCancelQuestion(qNum, CancelMode.REDISTRIBUTE, targetScope); cancellingQ = null },
                        shape = RoundedCornerShape(10.dp),
                        color = if (setCancel == CancelMode.REDISTRIBUTE || (!isMultiSet && globalCancel == CancelMode.REDISTRIBUTE)) colorScheme.primaryContainer else colorScheme.surfaceVariant
                    ) {
                        Text(
                            if (isMultiSet) "Redistribute marks in Set $activeSet only" else "Redistribute marks across remaining questions",
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            color = colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (isMultiSet) {
                        Surface(
                            onClick = { onToggleCancelQuestion(qNum, CancelMode.GIVE_TO_ALL, null); cancellingQ = null },
                            shape = RoundedCornerShape(10.dp),
                            color = if (globalCancel == CancelMode.GIVE_TO_ALL) colorScheme.primaryContainer else colorScheme.surfaceVariant
                        ) {
                            Text(
                                "Give full marks to ALL sets",
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                fontSize = 13.sp,
                                color = colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Surface(
                            onClick = { onToggleCancelQuestion(qNum, CancelMode.REDISTRIBUTE, null); cancellingQ = null },
                            shape = RoundedCornerShape(10.dp),
                            color = if (globalCancel == CancelMode.REDISTRIBUTE) colorScheme.primaryContainer else colorScheme.surfaceVariant
                        ) {
                            Text(
                                "Redistribute marks in ALL sets",
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                fontSize = 13.sp,
                                color = colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    if (setCancel != null && isMultiSet) {
                        Surface(
                            onClick = { onToggleCancelQuestion(qNum, null, activeSet); cancellingQ = null },
                            shape = RoundedCornerShape(10.dp),
                            color = palette.redBg
                        ) {
                            Text(
                                "Restore Q$qNum for Set $activeSet",
                                color = palette.redFg,
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (globalCancel != null) {
                        Surface(
                            onClick = { onToggleCancelQuestion(qNum, null, null); cancellingQ = null },
                            shape = RoundedCornerShape(10.dp),
                            color = palette.redBg
                        ) {
                            Text(
                                if (isMultiSet) "Restore Q$qNum for ALL sets" else "Restore Q$qNum to normal grading",
                                color = palette.redFg,
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                fontWeight = FontWeight.SemiBold
                            )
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
