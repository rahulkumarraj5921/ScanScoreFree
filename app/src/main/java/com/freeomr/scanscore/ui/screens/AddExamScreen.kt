package com.freeomr.scanscore.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.SchoolClassEntity
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.ExamPreset
import com.freeomr.scanscore.domain.model.ExamSection
import com.freeomr.scanscore.domain.model.MarkingScheme
import com.freeomr.scanscore.ui.components.ScanCard

@Composable
fun AddExamScreen(
    existingExam: ExamEntity? = null,
    existingClasses: List<SchoolClassEntity> = emptyList(),
    onBack: () -> Unit,
    onSave: (ExamConfig) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("General") }
    var className by remember { mutableStateOf("") }
    var questionCountText by remember { mutableStateOf("100") }
    var optionCount by remember { mutableIntStateOf(4) }
    var setCount by remember { mutableIntStateOf(1) }
    var rollDigits by remember { mutableIntStateOf(6) }
    var positiveMarksText by remember { mutableStateOf("1") }
    var negativeMarksText by remember { mutableStateOf("0.25") }
    var optionEUnattempted by remember { mutableStateOf(false) }
    var passPctText by remember { mutableStateOf("40") }
    val sections = remember { mutableStateListOf<ExamSection>() }

    LaunchedEffect(existingExam) {
        existingExam?.toDomain()?.let { cfg ->
            title = cfg.title
            subject = cfg.subject
            className = cfg.className
            questionCountText = cfg.questionCount.toString()
            optionCount = cfg.optionCount
            setCount = cfg.setCount
            rollDigits = cfg.rollDigits
            positiveMarksText = cfg.markingScheme.positiveMarks.toString()
            negativeMarksText = cfg.markingScheme.negativeMarks.toString()
            optionEUnattempted = cfg.markingScheme.optionEUnattemptedRule
            passPctText = cfg.passPercentage.toString()
            sections.clear()
            sections.addAll(cfg.sections)
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = colorScheme.onBackground)
            }
            Text(
                text = if (existingExam == null) "Create Exam" else "Edit Exam",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onBackground
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Presets row
            if (existingExam == null) {
                item {
                    Text("Quick Exam Pattern Presets", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExamPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = questionCountText == preset.questionCount.toString() && optionCount == preset.optionCount,
                                onClick = {
                                    if (title.isBlank()) title = preset.displayName.substringBefore(" (")
                                    questionCountText = preset.questionCount.toString()
                                    optionCount = preset.optionCount
                                    positiveMarksText = preset.positiveMarks.toString()
                                    negativeMarksText = String.format(java.util.Locale.US, "%.4f", preset.negativeMarks).trimEnd('0').trimEnd('.')
                                    rollDigits = preset.rollDigits
                                    setCount = preset.setCount
                                    optionEUnattempted = preset.optionEUnattemptedRule
                                    sections.clear()
                                    if (preset == ExamPreset.NEET_180) {
                                        sections.addAll(
                                            listOf(
                                                ExamSection("Physics", 1, 45, 4.0, 1.0, "Physics"),
                                                ExamSection("Chemistry", 46, 90, 4.0, 1.0, "Chemistry"),
                                                ExamSection("Biology", 91, 180, 4.0, 1.0, "Biology")
                                            )
                                        )
                                    } else if (preset == ExamPreset.JEE_90) {
                                        sections.addAll(
                                            listOf(
                                                ExamSection("Physics", 1, 25, 4.0, 1.0, "Physics"),
                                                ExamSection("Chemistry", 26, 50, 4.0, 1.0, "Chemistry"),
                                                ExamSection("Mathematics", 51, 75, 4.0, 1.0, "Mathematics")
                                            )
                                        )
                                    }
                                },
                                label = { Text(preset.displayName, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colorScheme.primary,
                                    selectedLabelColor = colorScheme.onPrimary
                                )
                            )
                        }
                    }
                }
            }

            // Exam Details Card
            item {
                ScanCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Exam Details", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colorScheme.onSurface)
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Exam Name (e.g. Monthly Mock Test)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = subject,
                                onValueChange = { subject = it },
                                label = { Text("Subject") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = className,
                                onValueChange = { className = it },
                                label = { Text("Class / Batch") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (existingClasses.isNotEmpty()) {
                            Text(
                                "Pick Saved Class (auto-fills student names on scan):",
                                fontSize = 11.5.sp,
                                color = colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                existingClasses.forEach { cls ->
                                    val selected = className.trim().equals(cls.name.trim(), ignoreCase = true)
                                    FilterChip(
                                        selected = selected,
                                        onClick = { className = cls.name },
                                        label = { Text(cls.name, fontSize = 12.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = colorScheme.primary,
                                            selectedLabelColor = colorScheme.onPrimary
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // OMR Sheet Configuration Card
            item {
                ScanCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("OMR Sheet Layout (A4)", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colorScheme.onSurface)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = questionCountText,
                                onValueChange = { if (it.all(Char::isDigit) && it.length <= 3) questionCountText = it },
                                label = { Text("Questions (1–200)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = passPctText,
                                onValueChange = { passPctText = it },
                                label = { Text("Pass %") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Text("Options per Question", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(4 to "4 Options (A–D)", 5 to "5 Options (A–E)").forEach { (opt, lbl) ->
                                FilterChip(
                                    selected = optionCount == opt,
                                    onClick = { optionCount = opt },
                                    label = { Text(lbl) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colorScheme.primary,
                                        selectedLabelColor = colorScheme.onPrimary
                                    )
                                )
                            }
                        }

                        if (optionCount == 5) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Option E = Unattempted Rule", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                    Text("For competitive exams: filling E avoids negative penalty", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = optionEUnattempted, onCheckedChange = { optionEUnattempted = it })
                            }
                        }

                        Text("Question Paper Sets (Auto-detected on scan): $setCount (${if (setCount == 1) "Set A" else "Sets A–${'A' + setCount - 1}"})", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(1, 2, 4, 6, 8, 10).forEach { s ->
                                FilterChip(
                                    selected = setCount == s,
                                    onClick = { setCount = s },
                                    label = { Text(if (s == 1) "1 Set" else "$s Sets") }
                                )
                            }
                        }

                        Text("Roll Number Digits: $rollDigits digits", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(2, 3, 4, 5, 6, 7, 8).forEach { d ->
                                FilterChip(
                                    selected = rollDigits == d,
                                    onClick = { rollDigits = d },
                                    label = { Text("$d") }
                                )
                            }
                        }
                    }
                }
            }

            // Marking & Negative Marking Card
            item {
                ScanCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Marking & Fractional Negative Marking", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colorScheme.onSurface)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = positiveMarksText,
                                onValueChange = { positiveMarksText = it },
                                label = { Text("Correct (+)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = negativeMarksText,
                                onValueChange = { negativeMarksText = it },
                                label = { Text("Wrong Penalty (-)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text("Quick Negative Presets", fontSize = 12.5.sp, color = colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "0" to "None",
                                "0.25" to "1/4 (0.25)",
                                "0.3333" to "1/3 (0.33)",
                                "0.5" to "1/2 (0.5)",
                                "1" to "-1"
                            ).forEach { (valStr, lbl) ->
                                FilterChip(
                                    selected = negativeMarksText == valStr,
                                    onClick = { negativeMarksText = valStr },
                                    label = { Text(lbl, fontSize = 12.sp) }
                                )
                            }
                        }
                    }
                }
            }

            // Sections Card
            item {
                ScanCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Subject Sections (Optional)", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colorScheme.onSurface)
                                Text("Per-section marks & subject analytics", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                            }
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val qMax = questionCountText.toIntOrNull()?.coerceIn(1, 200) ?: 100
                                    val prevEnd = sections.lastOrNull()?.endQuestion ?: 0
                                    val start = (prevEnd + 1).coerceAtMost(qMax)
                                    sections.add(
                                        ExamSection(
                                            name = "Section ${sections.size + 1}",
                                            startQuestion = start,
                                            endQuestion = qMax,
                                            positiveMarks = positiveMarksText.toDoubleOrNull() ?: 1.0,
                                            negativeMarks = negativeMarksText.toDoubleOrNull() ?: 0.0
                                        )
                                    )
                                },
                                label = { Text("+ Add Section") }
                            )
                        }

                        sections.forEachIndexed { idx, sec ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedTextField(
                                    value = sec.name,
                                    onValueChange = { if (idx in sections.indices) sections[idx] = sec.copy(name = it, subjectTag = it) },
                                    label = { Text("Subject") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.4f)
                                )
                                OutlinedTextField(
                                    value = sec.startQuestion.toString(),
                                    onValueChange = {
                                        val s = it.toIntOrNull() ?: 1
                                        if (idx in sections.indices) sections[idx] = sec.copy(startQuestion = s)
                                    },
                                    label = { Text("From") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(0.7f)
                                )
                                OutlinedTextField(
                                    value = sec.endQuestion.toString(),
                                    onValueChange = {
                                        val e = it.toIntOrNull() ?: sec.startQuestion
                                        if (idx in sections.indices) sections[idx] = sec.copy(endQuestion = e)
                                    },
                                    label = { Text("To") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(0.7f)
                                )
                                IconButton(onClick = { if (idx in sections.indices) sections.removeAt(idx) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        val qCount = (questionCountText.toIntOrNull() ?: 100).coerceIn(1, 200)
                        val pos = (positiveMarksText.toDoubleOrNull() ?: 1.0).coerceAtLeast(0.0)
                        val neg = (negativeMarksText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                        val passPct = (passPctText.toDoubleOrNull() ?: 40.0).coerceIn(0.0, 100.0)
                        val finalTitle = title.trim().ifBlank { "$subject Test ($qCount Q)" }
                        val config = (existingExam?.toDomain() ?: ExamConfig(title = finalTitle, subject = subject)).copy(
                            title = finalTitle,
                            subject = subject.trim().ifBlank { "General" },
                            className = className.trim(),
                            questionCount = qCount,
                            optionCount = optionCount,
                            setCount = setCount,
                            rollDigits = rollDigits,
                            markingScheme = MarkingScheme(
                                positiveMarks = pos,
                                negativeMarks = neg,
                                optionEUnattemptedRule = optionEUnattempted && optionCount == 5
                            ),
                            sections = sections.toList(),
                            passPercentage = passPct
                        )
                        onSave(config)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = if (existingExam == null) "Save Exam & Set Answer Key" else "Save Changes",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onPrimary
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
