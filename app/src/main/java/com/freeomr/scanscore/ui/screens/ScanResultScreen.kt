package com.freeomr.scanscore.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.AnswerKeyEntity
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.JsonCodec
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.domain.model.NormalizedPoint
import com.freeomr.scanscore.domain.omr.GradingEngine
import com.freeomr.scanscore.domain.omr.OmrTemplateGeometry
import com.freeomr.scanscore.domain.omr.OmrVisionEngine
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.theme.ScanColors
import java.io.File

@Composable
fun ScanResultScreen(
    examEntity: ExamEntity,
    scanEntity: ScanResultEntity,
    answerKeys: List<AnswerKeyEntity>,
    onClose: () -> Unit,
    onSaveDraft: (() -> Unit)? = null,
    onDownloadPdf: (() -> Unit)? = null,
    onShareImage: (() -> Unit)? = null,
    onRescan: () -> Unit,
    onNextStudent: () -> Unit,
    onUpdateScan: (rollNumber: String?, setCode: String?, marked: Map<Int, List<Int>>?, studentName: String?) -> Unit
) {
    val exam = remember(examEntity) { examEntity.toDomain() }
    val layout = remember(exam) { OmrTemplateGeometry.computeLayout(exam.toTemplateSpec()) }
    val markedMap = remember(scanEntity.markedOptionsJson) {
        JsonCodec.fromMarkedOptionsJson(scanEntity.markedOptionsJson).toMutableMap()
    }
    val doubtfulSet = remember(scanEntity.doubtfulQuestionsJson) {
        JsonCodec.fromIntListJson(scanEntity.doubtfulQuestionsJson).toSet()
    }
    val activeKey = remember(answerKeys, scanEntity.detectedSetCode) {
        val exact = answerKeys.firstOrNull { it.setCode == scanEntity.detectedSetCode }
        val exactMap = exact?.let { JsonCodec.fromAnswersJson(it.answersJson) }.orEmpty()
        if (exactMap.isNotEmpty()) {
            exactMap
        } else {
            answerKeys.firstOrNull { it.setCode == "A" }
                ?.let { JsonCodec.fromAnswersJson(it.answersJson) }
                ?: emptyMap()
        }
    }

    val warpedBitmap by produceState<Bitmap?>(initialValue = null, key1 = scanEntity.imagePath) {
        value = if (scanEntity.imagePath.isNotBlank()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val f = File(scanEntity.imagePath)
                    if (f.exists()) {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(f.absolutePath, bounds)
                        var sample = 1
                        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                        while (maxDim / (sample * 2) >= 1280) sample *= 2
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                        BitmapFactory.decodeFile(f.absolutePath, opts)?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                    } else null
                }.getOrNull()
            }
        } else null
    }

    val calibratedRowOffsets by produceState<List<NormalizedPoint>>(
        initialValue = emptyList(),
        key1 = warpedBitmap,
        key2 = exam.questionCount
    ) {
        val bmp = warpedBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        value = if (bmp != null) {
            withContext(Dispatchers.Default) {
                try {
                    val w = bmp.width
                    val h = bmp.height
                    val px = IntArray(w * h)
                    bmp.getPixels(px, 0, w, 0, 0, w, h)
                    OmrVisionEngine.calibrateQuestionRowOffsets(px, w, h, exam.toTemplateSpec())
                } catch (_: OutOfMemoryError) {
                    System.gc()
                    emptyList()
                } catch (_: Throwable) {
                    emptyList()
                }
            }
        } else emptyList()
    }

    var showRollEditDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScanColors.SageBackground)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Close")
            }
            Text(
                text = "Scan Results",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (onDownloadPdf != null) {
                IconButton(onClick = onDownloadPdf) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Download Result PDF", tint = ScanColors.WrongRed)
                }
            }
            if (onShareImage != null) {
                IconButton(onClick = onShareImage) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share Report Card Image", tint = ScanColors.EmeraldPrimary)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Score Card (mirrors scan-result.webp)
            item {
                ScanCard {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (scanEntity.passed) ScanColors.PassGreenSoft else ScanColors.WrongRedSoft,
                                modifier = Modifier.padding(end = 14.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = GradingEngine.formatScore(scanEntity.totalScore),
                                        fontSize = 30.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (scanEntity.passed) ScanColors.PassGreen else ScanColors.WrongRed
                                    )
                                    Text(
                                        text = "/ ${GradingEngine.formatScore(scanEntity.maxScore)}",
                                        fontSize = 14.sp,
                                        color = ScanColors.MutedText,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(exam.title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text(scanEntity.studentNameSnapshot, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = ScanColors.EmeraldPrimary)
                                Text(exam.subject, fontSize = 12.5.sp, color = ScanColors.MutedText)
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { showRollEditDialog = true },
                                shape = RoundedCornerShape(50),
                                color = ScanColors.SoftSurface,
                                border = BorderStroke(1.dp, ScanColors.BorderSage)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(scanEntity.rollNumber.ifBlank { "Roll?" }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(13.dp))
                                }
                            }
                            StatusPill("Set ${scanEntity.detectedSetCode}", ScanColors.SetPurpleSoft, ScanColors.SetPurple)
                            StatusPill("${GradingEngine.formatScore(scanEntity.percentage)}% • ${scanEntity.letterGrade}", ScanColors.PassGreenSoft, ScanColors.PassGreen)
                            if (onSaveDraft != null) {
                                StatusPill("Not saved", ScanColors.AmberWarnSoft, ScanColors.AmberWarn, icon = Icons.Rounded.Schedule)
                            } else {
                                StatusPill("Saved", ScanColors.EmeraldSoft, ScanColors.EmeraldPrimary, icon = Icons.Rounded.CheckCircle)
                            }
                        }
                    }
                }
            }

            // 3-Column Summary
            item {
                ScanCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        SummaryStat(scanEntity.correctCount.toString(), "Correct", ScanColors.PassGreen)
                        SummaryStat(scanEntity.wrongCount.toString(), "Wrong", ScanColors.WrongRed)
                        if (scanEntity.multiMarkedCount > 0) {
                            SummaryStat(scanEntity.multiMarkedCount.toString(), "Multi (Wrong)", ScanColors.AmberWarn)
                        }
                        SummaryStat(scanEntity.skippedCount.toString(), "Skipped", ScanColors.MutedText)
                    }
                }
            }

            // Warped Scanned Sheet Visual Review with Green/Red/Amber Rings
            val activeWarpedBmp = warpedBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            if (activeWarpedBmp != null) {
                item {
                    ScanCard {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Scanned Sheet", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    LegendDot("Correct", ScanColors.PassGreen)
                                    LegendDot("Wrong", ScanColors.WrongRed)
                                    LegendDot("Multi/Doubt", ScanColors.AmberWarn)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(layout.sheetAspectWOverH)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, ScanColors.BorderSage, RoundedCornerShape(10.dp))
                            ) {
                                Image(
                                    bitmap = activeWarpedBmp.asImageBitmap(),
                                    contentDescription = "Scanned OMR Sheet",
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    for (row in layout.questionRows) {
                                        val marked = markedMap[row.questionNumber].orEmpty()
                                        val correct = activeKey[row.questionNumber]
                                        val isDoubt = row.questionNumber in doubtfulSet
                                        val rowOff = calibratedRowOffsets.getOrNull(row.questionNumber - 1)
                                        val offX = rowOff?.x ?: 0f
                                        val offY = rowOff?.y ?: 0f

                                        row.bubbles.forEachIndexed { optIdx, slot ->
                                            val cx = (slot.cx + offX) * size.width
                                            val cy = (slot.cy + offY) * size.height
                                            val r = slot.radius * size.width * 1.04f
                                            when {
                                                marked.size > 1 && optIdx in marked -> {
                                                    drawCircle(ScanColors.AmberWarn.copy(alpha = 0.42f), radius = r, center = Offset(cx, cy))
                                                    drawCircle(ScanColors.AmberWarn, radius = r, center = Offset(cx, cy), style = Stroke(2.6f))
                                                }
                                                optIdx in marked && correct != null && optIdx == correct -> {
                                                    drawCircle(ScanColors.PassGreen.copy(alpha = 0.44f), radius = r, center = Offset(cx, cy))
                                                    drawCircle(ScanColors.PassGreen, radius = r, center = Offset(cx, cy), style = Stroke(2.6f))
                                                }
                                                optIdx in marked && correct != null && optIdx != correct -> {
                                                    drawCircle(ScanColors.WrongRed.copy(alpha = 0.44f), radius = r, center = Offset(cx, cy))
                                                    drawCircle(ScanColors.WrongRed, radius = r, center = Offset(cx, cy), style = Stroke(2.6f))
                                                }
                                                optIdx in marked && correct == null -> {
                                                    drawCircle(ScanColors.EmeraldPrimary.copy(alpha = 0.40f), radius = r, center = Offset(cx, cy))
                                                    drawCircle(ScanColors.EmeraldPrimary, radius = r, center = Offset(cx, cy), style = Stroke(2.6f))
                                                }
                                                optIdx == correct && optIdx !in marked -> {
                                                    drawCircle(ScanColors.PassGreen.copy(alpha = 0.72f), radius = r, center = Offset(cx, cy), style = Stroke(2.2f))
                                                }
                                                isDoubt -> {
                                                    drawCircle(ScanColors.AmberWarn.copy(alpha = 0.45f), radius = r, center = Offset(cx, cy), style = Stroke(1.8f))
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

            // Tap-to-Correct Bubble Grid
            item {
                Text("Tap any bubble to manually correct answers", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = ScanColors.InkText)
            }
            items(exam.questionCount, key = { it + 1 }) { idx ->
                val qNum = idx + 1
                val marked = markedMap[qNum].orEmpty()
                val correct = activeKey[qNum]
                val isDoubt = qNum in doubtfulSet

                ScanCard(
                    containerColor = if (isDoubt) ScanColors.AmberWarnSoft else ScanColors.CardWhite
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isMulti = marked.size > 1
                        Column(modifier = Modifier.width(66.dp)) {
                            Text("Q$qNum", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            if (correct != null) {
                                Text("Key: ${'A' + correct}", fontSize = 11.sp, color = ScanColors.MutedText)
                            }
                            if (isMulti) {
                                Text("MULTI • Wrong", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ScanColors.WrongRed)
                            }
                        }
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (opt in 0 until exam.optionCount) {
                                val isMarked = opt in marked
                                val isKey = correct == opt
                                val bg = when {
                                    isMulti && isMarked -> ScanColors.WrongRed
                                    isMarked && isKey -> ScanColors.PassGreen
                                    isMarked && correct != null -> ScanColors.WrongRed
                                    isMarked -> ScanColors.EmeraldPrimary
                                    else -> Color.Transparent
                                }
                                val borderClr = when {
                                    isKey && isMulti -> ScanColors.PassGreen
                                    bg != Color.Transparent -> bg
                                    isKey -> ScanColors.PassGreen
                                    else -> ScanColors.BorderSage
                                }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(bg)
                                        .border(1.5.dp, borderClr, CircleShape)
                                        .clickable {
                                            val updated = markedMap.toMutableMap()
                                            if (marked.size == 1 && marked[0] == opt) {
                                                updated[qNum] = emptyList()
                                            } else {
                                                updated[qNum] = listOf(opt)
                                            }
                                            onUpdateScan(null, null, updated, null)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = ('A' + opt).toString(),
                                        color = if (bg != Color.Transparent) Color.White else ScanColors.InkText,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Buttons Bar cleanly padded above system nav bar
        Surface(
            color = Color.White,
            border = BorderStroke(1.dp, ScanColors.BorderSage)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onSaveDraft != null) {
                    Button(
                        onClick = onSaveDraft,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ScanColors.EmeraldPrimary,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.BookmarkAdded, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save result", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                } else if (onDownloadPdf != null) {
                    Button(
                        onClick = onDownloadPdf,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ScanColors.EmeraldPrimary,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Download Result PDF", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onRescan,
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ScanColors.BorderSage)
                    ) {
                        Icon(Icons.Rounded.Refresh, null, tint = ScanColors.InkText, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Rescan sheet", color = ScanColors.InkText, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = onNextStudent,
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ScanColors.PassGreen,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.DocumentScanner, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (onSaveDraft != null) "Save & Next" else "Next student", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showRollEditDialog) {
        var rollText by remember { mutableStateOf(scanEntity.rollNumber) }
        var nameText by remember { mutableStateOf(scanEntity.studentNameSnapshot) }
        var setText by remember { mutableStateOf(scanEntity.detectedSetCode) }

        AlertDialog(
            onDismissRequest = { showRollEditDialog = false },
            title = { Text("Edit Candidate & Set") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = rollText,
                        onValueChange = { rollText = it },
                        label = { Text("Roll Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { nameText = it },
                        label = { Text("Student Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = setText,
                        onValueChange = { if (it.length <= 1) setText = it.uppercase() },
                        label = { Text("Paper Set (A–J)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateScan(rollText.trim(), setText.trim().ifBlank { "A" }, null, nameText.trim())
                        showRollEditDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ScanColors.EmeraldPrimary,
                        contentColor = Color.White
                    )
                ) { Text("Update", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showRollEditDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SummaryStat(value: String, label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = color)
        Text(label, fontSize = 12.5.sp, color = ScanColors.MutedText)
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Text(label, fontSize = 11.5.sp, color = ScanColors.MutedText)
    }
}
