package com.freeomr.scanscore.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.domain.model.ExamConfig
import com.freeomr.scanscore.domain.model.MessageChannel
import com.freeomr.scanscore.domain.model.MessageLanguagePreset
import com.freeomr.scanscore.domain.model.ResultMessageTemplate
import com.freeomr.scanscore.ui.theme.ScanTheme
import com.freeomr.scanscore.ui.theme.ScanTouchTargets

data class QueueStudentMessageItem(
    val scan: ScanResultEntity,
    val rank: Int,
    val phone: String,
    val isSent: Boolean,
    val renderedMessage: String
)

/**
 * Custom per-coaching message template editor with clickable placeholder chips,
 * live preview, default send channel (SMS / WhatsApp), and country code setting.
 */
@Composable
fun ResultMessageTemplateDialog(
    coachingName: String,
    coachingPhone: String = "",
    coachingAddress: String = "",
    initialTemplate: String,
    initialChannel: MessageChannel,
    initialCountryCode: String,
    previewExam: ExamConfig? = null,
    previewScan: ScanResultEntity? = null,
    previewRank: Int = 1,
    onSave: (template: String, channel: MessageChannel, countryCode: String) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    var draftValue by remember {
        mutableStateOf(
            TextFieldValue(
                text = initialTemplate,
                selection = TextRange(initialTemplate.length)
            )
        )
    }
    var draftChannel by remember { mutableStateOf(initialChannel) }
    var draftCountryCode by remember { mutableStateOf(initialCountryCode) }

    val sampleExam = remember(previewExam) {
        previewExam ?: ExamConfig(
            id = 0L,
            title = "Weekly Test 01",
            subject = "Physics",
            className = "Class 10",
            questionCount = 50
        )
    }
    val sampleScan = remember(previewScan) {
        previewScan ?: ScanResultEntity(
            id = 0L,
            examId = sampleExam.id,
            studentNameSnapshot = "राहुल कुमार",
            rollNumber = "102",
            detectedSetCode = "A",
            correctCount = 42,
            wrongCount = 6,
            skippedCount = 2,
            totalScore = 42.0,
            maxScore = 50.0,
            percentage = 84.0,
            passed = true,
            letterGrade = "A"
        )
    }
    val previewText = remember(draftValue.text, coachingName, coachingPhone, coachingAddress, sampleExam, sampleScan, previewRank) {
        ResultMessageTemplate.renderMessage(
            template = draftValue.text,
            coachingName = coachingName,
            exam = sampleExam,
            scan = sampleScan,
            rank = previewRank,
            coachingPhone = coachingPhone,
            coachingAddress = coachingAddress
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            shape = RoundedCornerShape(22.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.dp, colorScheme.outline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Message, null, tint = colorScheme.primary, modifier = Modifier.size(21.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Custom Result Message", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = colorScheme.onSurface)
                        Text(
                            "For ${coachingName.ifBlank { "ScanScore Free" }} • Auto-fills student marks",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colorScheme.onSurfaceVariant)
                    }
                }

                // Channel selector + Country code
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MessageChannel.entries.forEach { ch ->
                        val active = draftChannel == ch
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = ScanTouchTargets.MinSize)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { draftChannel = ch },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) colorScheme.primary else colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (active) colorScheme.primary else colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (ch == MessageChannel.SMS) Icons.Rounded.Sms else Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    tint = if (active) colorScheme.onPrimary else colorScheme.onSurface,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = ch.label,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) colorScheme.onPrimary else colorScheme.onSurface
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = draftCountryCode,
                        onValueChange = { draftCountryCode = it.filter { c -> c.isDigit() }.take(4) },
                        label = { Text("+Code", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(84.dp)
                    )
                }

                // Language Preset Switcher (Hindi default / Hinglish / English)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Rounded.Translate, null, tint = colorScheme.primary, modifier = Modifier.size(15.dp))
                        Text("Message Language Preset", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MessageLanguagePreset.entries.forEach { preset ->
                            val isSelected = draftValue.text.trim() == preset.template.trim()
                            Surface(
                                onClick = {
                                    draftValue = TextFieldValue(
                                        text = preset.template,
                                        selection = TextRange(preset.template.length)
                                    )
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, if (isSelected) colorScheme.primary else colorScheme.outline)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)) {
                                    Text(
                                        text = preset.label,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Place cursor in message, then tap placeholder to insert:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ResultMessageTemplate.placeholders.forEach { ph ->
                            Surface(
                                onClick = {
                                    val (updatedText, newCursor) = ResultMessageTemplate.insertPlaceholderAtSelection(
                                        text = draftValue.text,
                                        selStart = draftValue.selection.start,
                                        selEnd = draftValue.selection.end,
                                        token = ph.token
                                    )
                                    draftValue = TextFieldValue(
                                        text = updatedText,
                                        selection = TextRange(newCursor)
                                    )
                                },
                                shape = RoundedCornerShape(50),
                                color = colorScheme.primaryContainer,
                                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.25f))
                            ) {
                                Text(
                                    text = "${ph.label} ${ph.token}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = draftValue,
                    onValueChange = { draftValue = it },
                    label = { Text("Coaching Message Template") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 152.dp, max = 230.dp),
                    maxLines = 10,
                    shape = RoundedCornerShape(14.dp)
                )

                // Live Preview Box
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.passBg,
                    border = BorderStroke(1.dp, palette.passFg.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Live Preview (${sampleScan.studentNameSnapshot} • Roll ${sampleScan.rollNumber})",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.passFg
                        )
                        Text(
                            text = previewText,
                            fontSize = 12.5.sp,
                            color = colorScheme.onSurface,
                            lineHeight = 18.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            val def = ResultMessageTemplate.DEFAULT_TEMPLATE_HINDI
                            draftValue = TextFieldValue(text = def, selection = TextRange(def.length))
                        }
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset Hindi", fontSize = 12.5.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(12.dp)) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                onSave(
                                    draftValue.text.ifBlank { ResultMessageTemplate.DEFAULT_TEMPLATE_HINDI },
                                    draftChannel,
                                    ResultMessageTemplate.sanitizeCountryCode(draftCountryCode)
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colorScheme.primary,
                                contentColor = colorScheme.onPrimary
                            )
                        ) {
                            Text("Save", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
