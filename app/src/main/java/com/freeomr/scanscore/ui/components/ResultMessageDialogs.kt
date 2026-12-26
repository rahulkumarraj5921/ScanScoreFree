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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PhoneDisabled
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.freeomr.scanscore.domain.omr.GradingEngine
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

/**
 * Play Store-safe 1-tap SMS / WhatsApp Send Queue.
 * Opens each student's exact pre-filled message without requiring SEND_SMS permission,
 * tracks Sent / Pending / No Phone accurately per scan, and supports Undo/Resend.
 */
@Composable
fun BulkResultMessageQueueDialog(
    examTitle: String,
    coachingName: String,
    items: List<QueueStudentMessageItem>,
    selectedChannel: MessageChannel,
    countryCode: String,
    onSelectChannel: (MessageChannel) -> Unit,
    onEditTemplate: () -> Unit,
    onSendStudent: (QueueStudentMessageItem, MessageChannel) -> Boolean,
    onToggleSent: (QueueStudentMessageItem, Boolean) -> Unit,
    onResetAllSent: () -> Unit,
    onOpenStudentsList: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    var filterTab by remember { mutableIntStateOf(0) } // 0=Pending, 1=Sent, 2=No Phone, 3=All

    val readyPending = remember(items, selectedChannel, countryCode) {
        items.filter { !it.isSent && ResultMessageTemplate.isValidPhoneForChannel(it.phone, selectedChannel, countryCode) }
    }
    val sentItems = remember(items) { items.filter { it.isSent } }
    val missingPhoneItems = remember(items, selectedChannel, countryCode) {
        items.filter { !ResultMessageTemplate.isValidPhoneForChannel(it.phone, selectedChannel, countryCode) }
    }
    val nextUp = readyPending.firstOrNull()

    val shownItems = when (filterTab) {
        0 -> readyPending
        1 -> sentItems
        2 -> missingPhoneItems
        else -> items
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 18.dp),
            shape = RoundedCornerShape(22.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.dp, colorScheme.outline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 680.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Send Result Messages", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = colorScheme.onSurface)
                        Text(
                            "$examTitle • ${coachingName.ifBlank { "ScanScore Free" }}",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onEditTemplate,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 40.dp)
                    ) {
                        Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Edit Msg", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colorScheme.onSurfaceVariant)
                    }
                }

                // Channel toggle
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MessageChannel.entries.forEach { ch ->
                        val active = selectedChannel == ch
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = ScanTouchTargets.MinSize)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectChannel(ch) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) colorScheme.primary else colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (active) colorScheme.primary else colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (ch == MessageChannel.SMS) Icons.Rounded.Sms else Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    tint = if (active) colorScheme.onPrimary else colorScheme.onSurface,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (ch == MessageChannel.SMS) "SIM SMS (Free)" else "WhatsApp",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) colorScheme.onPrimary else colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Safe 1-tap Send Next Hero Banner
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (nextUp != null) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, if (nextUp != null) colorScheme.primary.copy(alpha = 0.35f) else colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (nextUp != null) {
                                "Next: ${nextUp.scan.studentNameSnapshot} (Roll ${nextUp.scan.rollNumber}) • ${nextUp.phone}"
                            } else if (missingPhoneItems.isNotEmpty() && sentItems.isEmpty()) {
                                "Add student phone numbers in Class & Student Roll List to send."
                            } else {
                                "All valid students in queue are marked sent!"
                            },
                            fontSize = 12.8.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Play Store-safe queue: opens pre-filled ${selectedChannel.label} for this exact student. Tap Send inside ${selectedChannel.label} & return for the next student.",
                            fontSize = 11.2.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp
                        )
                        if (nextUp != null) {
                            Button(
                                onClick = { onSendStudent(nextUp, selectedChannel) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = ScanTouchTargets.MinSize),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colorScheme.primary,
                                    contentColor = colorScheme.onPrimary
                                )
                            ) {
                                Icon(
                                    imageVector = if (selectedChannel == MessageChannel.SMS) Icons.Rounded.Sms else Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Send Next via ${selectedChannel.label} (${readyPending.size} left)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp
                                )
                            }
                        } else if (missingPhoneItems.isNotEmpty() && onOpenStudentsList != null) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onOpenStudentsList()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Groups, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add Phone Numbers in Students List", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Filter Tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val tabs = listOf(
                        "Pending (${readyPending.size})" to 0,
                        "Sent (${sentItems.size})" to 1,
                        "No Phone (${missingPhoneItems.size})" to 2,
                        "All (${items.size})" to 3
                    )
                    tabs.forEach { (label, idx) ->
                        val active = filterTab == idx
                        Surface(
                            onClick = { filterTab = idx },
                            shape = RoundedCornerShape(50),
                            color = if (active) colorScheme.primary else colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (active) colorScheme.primary else colorScheme.outline)
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) colorScheme.onPrimary else colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant)

                // Student Queue List
                if (shownItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when (filterTab) {
                                0 -> "No pending students with valid phone numbers."
                                1 -> "No students sent yet."
                                2 -> "Every scanned student has a valid phone number!"
                                else -> "No scanned students yet."
                            },
                            fontSize = 13.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(shownItems, key = { it.scan.id }) { row ->
                            val hasValidPhone = ResultMessageTemplate.isValidPhoneForChannel(row.phone, selectedChannel, countryCode)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (row.scan.id == nextUp?.scan?.id && !row.isSent) colorScheme.primaryContainer.copy(alpha = 0.55f) else colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = BorderStroke(
                                    1.dp,
                                    if (row.scan.id == nextUp?.scan?.id && !row.isSent) colorScheme.primary else colorScheme.outline
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(11.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "${row.scan.studentNameSnapshot} • Roll ${row.scan.rollNumber}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp,
                                                color = colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "Score ${GradingEngine.formatScore(row.scan.totalScore)}/${GradingEngine.formatScore(row.scan.maxScore)} • Rank #${row.rank}",
                                                fontSize = 11.5.sp,
                                                color = colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (row.isSent) {
                                            StatusPill("Sent", palette.passBg, palette.passFg, icon = Icons.Rounded.CheckCircle)
                                        } else if (!hasValidPhone) {
                                            StatusPill("No Phone", palette.redBg, palette.redFg, icon = Icons.Rounded.PhoneDisabled)
                                        } else {
                                            StatusPill("Pending", palette.amberBg, palette.amberFg)
                                        }
                                    }

                                    Text(
                                        text = if (hasValidPhone) "Phone: ${row.phone}" else "Missing/invalid phone in Class Student List",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (hasValidPhone) colorScheme.primary else colorScheme.error
                                    )
                                    Text(
                                        text = row.renderedMessage.replace('\n', ' '),
                                        fontSize = 11.2.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (row.isSent) {
                                            TextButton(onClick = { onToggleSent(row, false) }) {
                                                Icon(Icons.AutoMirrored.Rounded.Undo, null, modifier = Modifier.size(15.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Undo", fontSize = 12.sp)
                                            }
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        if (hasValidPhone) {
                                            OutlinedButton(
                                                onClick = { onSendStudent(row, selectedChannel) },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier.heightIn(min = 38.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (row.isSent) Icons.Rounded.Refresh else Icons.AutoMirrored.Rounded.Send,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    if (row.isSent) "Resend" else "Send ${selectedChannel.label}",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        } else if (onOpenStudentsList != null) {
                                            TextButton(
                                                onClick = {
                                                    onDismiss()
                                                    onOpenStudentsList()
                                                }
                                            ) {
                                                Text("Add Phone", fontSize = 12.sp, color = colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (sentItems.isNotEmpty()) {
                        TextButton(onClick = onResetAllSent) {
                            Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(16.dp), tint = Color(0xFFDC2626))
                            Spacer(Modifier.width(4.dp))
                            Text("Reset Sent (${sentItems.size})", fontSize = 12.sp, color = Color(0xFFDC2626))
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
