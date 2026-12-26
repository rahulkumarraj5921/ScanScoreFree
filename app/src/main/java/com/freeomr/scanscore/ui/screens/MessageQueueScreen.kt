package com.freeomr.scanscore.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhoneDisabled
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.domain.model.MessageChannel
import com.freeomr.scanscore.domain.model.ResultMessageTemplate
import com.freeomr.scanscore.domain.omr.GradingEngine
import com.freeomr.scanscore.ui.components.QueueStudentMessageItem
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.theme.ScanTheme
import com.freeomr.scanscore.ui.theme.ScanTouchTargets

/**
 * Full-screen dedicated Result Message Queue (replaces cramped modal dialog).
 * WhatsApp sends each student's checked OMR sheet image + custom Hindi message caption
 * directly to their saved phone number; SIM SMS opens pre-filled SMS safely with no SEND_SMS permission.
 */
@Composable
fun MessageQueueScreen(
    examTitle: String,
    coachingName: String,
    items: List<QueueStudentMessageItem>,
    selectedChannel: MessageChannel,
    countryCode: String,
    sendingScanId: Long? = null,
    onBack: () -> Unit,
    onSelectChannel: (MessageChannel) -> Unit,
    onEditTemplate: () -> Unit,
    onSendStudent: (QueueStudentMessageItem, MessageChannel) -> Unit,
    onToggleSent: (QueueStudentMessageItem, Boolean) -> Unit,
    onResetAllSent: () -> Unit,
    onOpenStudentsList: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    var filterTab by rememberSaveable { mutableIntStateOf(0) } // 0=Pending, 1=Sent, 2=No Phone, 3=All

    val readyPending = remember(items, selectedChannel, countryCode) {
        items.filter { !it.isSent && ResultMessageTemplate.isValidPhoneForChannel(it.phone, selectedChannel, countryCode) }
    }
    val sentItems = remember(items) { items.filter { it.isSent } }
    val missingPhoneItems = remember(items, selectedChannel, countryCode) {
        items.filter { !ResultMessageTemplate.isValidPhoneForChannel(it.phone, selectedChannel, countryCode) }
    }
    val nextUp = readyPending.firstOrNull()
    val isBusy = sendingScanId != null

    val shownItems = when (filterTab) {
        0 -> readyPending
        1 -> sentItems
        2 -> missingPhoneItems
        else -> items
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .navigationBarsPadding()
    ) {
        // Spacious Full-Screen Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = colorScheme.onBackground)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Send Result Messages",
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
        }

        // Channel Toggle Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MessageChannel.entries.forEach { ch ->
                val active = selectedChannel == ch
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = ScanTouchTargets.MinSize)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectChannel(ch) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) colorScheme.primary else colorScheme.surface,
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
                            text = if (ch == MessageChannel.SMS) "SIM SMS (Free)" else "WhatsApp + OMR",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) colorScheme.onPrimary else colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Hero Send Next Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (nextUp != null) colorScheme.primaryContainer else colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, if (nextUp != null) colorScheme.primary.copy(alpha = 0.35f) else colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (nextUp != null) {
                        "Next: ${nextUp.scan.studentNameSnapshot} (Roll ${nextUp.scan.rollNumber}) • ${nextUp.phone}"
                    } else if (missingPhoneItems.isNotEmpty() && sentItems.isEmpty()) {
                        "Add student phone numbers in Class & Student Roll List to send."
                    } else {
                        "All valid students in queue are marked sent!"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = if (selectedChannel == MessageChannel.WHATSAPP) Icons.Rounded.Image else Icons.Rounded.Sms,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (selectedChannel == MessageChannel.WHATSAPP) {
                            "Sends this student's Checked OMR Sheet image + Hindi score caption directly to their WhatsApp."
                        } else {
                            "Play Store-safe queue: opens pre-filled SMS for this student. Tap Send & return for next."
                        },
                        fontSize = 11.4.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 15.5.sp
                    )
                }
                if (nextUp != null) {
                    val loadingNext = sendingScanId == nextUp.scan.id
                    Button(
                        onClick = { if (!isBusy) onSendStudent(nextUp, selectedChannel) },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = ScanTouchTargets.MinSize),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary
                        )
                    ) {
                        if (loadingNext) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Preparing Checked OMR Sheet...", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        } else {
                            Icon(
                                imageVector = if (selectedChannel == MessageChannel.SMS) Icons.Rounded.Sms else Icons.AutoMirrored.Rounded.Send,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (selectedChannel == MessageChannel.WHATSAPP) {
                                    "Send Next OMR on WhatsApp (${readyPending.size} left)"
                                } else {
                                    "Send Next via SMS (${readyPending.size} left)"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            )
                        }
                    }
                } else if (missingPhoneItems.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onOpenStudentsList,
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

        Spacer(Modifier.height(10.dp))

        // Filter Chips + Reset Sent Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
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
                    color = if (active) colorScheme.primary else colorScheme.surface,
                    border = BorderStroke(1.dp, if (active) colorScheme.primary else colorScheme.outline)
                ) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) colorScheme.onPrimary else colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
            if (sentItems.isNotEmpty()) {
                TextButton(onClick = onResetAllSent) {
                    Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(16.dp), tint = Color(0xFFDC2626))
                    Spacer(Modifier.width(3.dp))
                    Text("Reset Sent", fontSize = 12.sp, color = Color(0xFFDC2626), fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Full-Height Scrollable Queue List
        if (shownItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = when (filterTab) {
                        0 -> "No pending students with valid phone numbers."
                        1 -> "No students sent yet."
                        2 -> "Every scanned student has a valid phone number!"
                        else -> "No scanned students yet."
                    },
                    fontSize = 13.5.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(shownItems, key = { it.scan.id }) { row ->
                    val hasValidPhone = ResultMessageTemplate.isValidPhoneForChannel(row.phone, selectedChannel, countryCode)
                    val isThisLoading = sendingScanId == row.scan.id
                    Surface(
                        shape = RoundedCornerShape(15.dp),
                        color = if (row.scan.id == nextUp?.scan?.id && !row.isSent) colorScheme.primaryContainer.copy(alpha = 0.45f) else colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (row.scan.id == nextUp?.scan?.id && !row.isSent) colorScheme.primary else colorScheme.outline
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(13.dp),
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
                                        fontSize = 14.5.sp,
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "Score ${GradingEngine.formatScore(row.scan.totalScore)}/${GradingEngine.formatScore(row.scan.maxScore)} • Rank #${row.rank}",
                                        fontSize = 12.sp,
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
                                fontSize = 12.2.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (hasValidPhone) colorScheme.primary else colorScheme.error
                            )
                            Text(
                                text = row.renderedMessage.replace('\n', ' '),
                                fontSize = 11.5.sp,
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
                                        onClick = { if (!isBusy) onSendStudent(row, selectedChannel) },
                                        enabled = !isBusy,
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 40.dp)
                                    ) {
                                        if (isThisLoading) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                            Spacer(Modifier.width(6.dp))
                                            Text("Loading...", fontSize = 12.sp)
                                        } else {
                                            Icon(
                                                imageVector = if (row.isSent) Icons.Rounded.Refresh else Icons.AutoMirrored.Rounded.Send,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = when {
                                                    row.isSent && selectedChannel == MessageChannel.WHATSAPP -> "Resend OMR"
                                                    row.isSent -> "Resend SMS"
                                                    selectedChannel == MessageChannel.WHATSAPP -> "Send OMR"
                                                    else -> "Send SMS"
                                                },
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                } else {
                                    TextButton(onClick = onOpenStudentsList) {
                                        Text("Add Phone", fontSize = 12.sp, color = colorScheme.primary, fontWeight = FontWeight.SemiBold)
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
