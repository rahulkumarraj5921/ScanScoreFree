package com.freeomr.scanscore.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.AppThemeMode
import com.freeomr.scanscore.data.security.AppLockConfig
import com.freeomr.scanscore.ui.components.DeveloperCreditCard
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.components.WhatsAppChannelCard
import com.freeomr.scanscore.ui.theme.ScanTheme
import com.freeomr.scanscore.ui.theme.ScanTouchTargets

@Composable
fun SettingsScreen(
    examsCount: Int,
    scansCount: Int,
    classesCount: Int,
    studentsCount: Int,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    onSelectThemeMode: (AppThemeMode) -> Unit = {},
    lockConfig: AppLockConfig,
    biometricAvailable: Boolean,
    isSessionUnlocked: Boolean,
    onSetupOrEnablePin: () -> Unit,
    onChangePin: () -> Unit,
    onDisableLock: () -> Unit,
    onToggleLockEntireApp: (Boolean) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onSelectTimeoutMinutes: (Int) -> Unit,
    onLockNow: () -> Unit,
    onManageOrg: () -> Unit,
    onOpenStudents: () -> Unit,
    onExportBackup: () -> Unit,
    onRequestRestore: (launchPicker: () -> Unit) -> Unit,
    onRestoreBackup: (Uri) -> Unit,
    onOpenScanTips: () -> Unit,
    onOpenMessageTemplate: (() -> Unit)? = null,
    currentVersionName: String = "1.9.33",
    isCheckingUpdate: Boolean = false,
    onCheckForUpdates: (() -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onRestoreBackup(uri)
    }
    var showPrivacyDialog by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        Text(
            text = "Settings & Offline Data",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ScanCard(containerColor = colorScheme.primaryContainer) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Verified, null, tint = colorScheme.primary)
                            Text("ScanScore Free Edition", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colorScheme.onPrimaryContainer)
                        }
                        Text(
                            "100% offline • No subscriptions • No scan limits • No AI credit packs • No ads. Everything runs locally on your phone.",
                            fontSize = 13.sp,
                            color = colorScheme.onPrimaryContainer
                        )
                        Text(
                            "Stored locally: $examsCount exams • $scansCount scanned sheets",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.primary
                        )
                    }
                }
            }

            // Appearance / Theme Mode (System / Light / Dark)
            item {
                ScanCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.primaryContainer
                            ) {
                                Icon(
                                    imageVector = when (themeMode) {
                                        AppThemeMode.DARK -> Icons.Rounded.DarkMode
                                        AppThemeMode.LIGHT -> Icons.Rounded.LightMode
                                        AppThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                                    },
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.padding(8.dp).size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Appearance & Theme", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                                Text(
                                    when (themeMode) {
                                        AppThemeMode.SYSTEM -> "Following Android system Light / Dark mode"
                                        AppThemeMode.LIGHT -> "Always use clean Light theme"
                                        AppThemeMode.DARK -> "Always use low-glare Dark theme"
                                    },
                                    fontSize = 12.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = palette.segmentTrack,
                            border = BorderStroke(1.dp, colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val options = listOf(
                                    Triple(AppThemeMode.SYSTEM, "System", Icons.Rounded.BrightnessAuto),
                                    Triple(AppThemeMode.LIGHT, "Light", Icons.Rounded.LightMode),
                                    Triple(AppThemeMode.DARK, "Dark", Icons.Rounded.DarkMode)
                                )
                                options.forEach { (mode, label, icon) ->
                                    val isActive = themeMode == mode
                                    Surface(
                                        onClick = { onSelectThemeMode(mode) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = ScanTouchTargets.MinSize)
                                            .semantics {
                                                role = Role.RadioButton
                                                selected = isActive
                                            },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isActive) colorScheme.primary else Color.Transparent
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = null,
                                                tint = if (isActive) colorScheme.onPrimary else colorScheme.onSurface,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = label,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isActive) colorScheme.onPrimary else colorScheme.onSurface,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                ScanCard(onClick = onManageOrg) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Business, null, tint = colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Organisation & White-Label Branding", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                            Text("Set school/coaching name, tagline & logo on PDFs", fontSize = 12.5.sp, color = colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                ScanCard(onClick = onOpenStudents) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Groups, null, tint = colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Class & Student Roll List (CSV / Paste)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                            Text(
                                "$classesCount classes • $studentsCount students • Auto-fill student names by Roll No",
                                fontSize = 12.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                ScanCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (lockConfig.enabled) colorScheme.primaryContainer else colorScheme.surfaceVariant
                                ) {
                                    Icon(
                                        Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = if (lockConfig.enabled) colorScheme.primary else colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(8.dp).size(20.dp)
                                    )
                                }
                                Column {
                                    Text("Answer Key & App Lock", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                                    Text(
                                        if (lockConfig.enabled) {
                                            if (lockConfig.lockEntireApp) "Full App + Answer Keys protected"
                                            else "Answer Keys, Exam Edits & Backups locked"
                                        } else {
                                            "PIN & Biometric teacher security (100% offline)"
                                        },
                                        fontSize = 12.sp,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            StatusPill(
                                text = if (lockConfig.enabled) "ON" else "OFF",
                                backgroundColor = if (lockConfig.enabled) palette.passBg else colorScheme.surfaceVariant,
                                textColor = if (lockConfig.enabled) palette.passFg else colorScheme.onSurfaceVariant
                            )
                        }

                        if (!lockConfig.enabled) {
                            Text(
                                "Lock Official Answer Keys, Key Scanning, Exam Edits, Cancelled Questions, and Backup Restore with a 4–6 digit PIN & Fingerprint.",
                                fontSize = 12.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onSetupOrEnablePin,
                                modifier = Modifier.fillMaxWidth().heightIn(min = ScanTouchTargets.MinSize),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colorScheme.primary,
                                    contentColor = colorScheme.onPrimary
                                )
                            ) {
                                Icon(Icons.Rounded.Lock, null, tint = colorScheme.onPrimary, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Set Teacher PIN & Enable Lock", color = colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onChangePin,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Change PIN", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colorScheme.onSurface)
                                }
                                OutlinedButton(
                                    onClick = onDisableLock,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.55f))
                                ) {
                                    Text("Turn Off Lock", color = colorScheme.error, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                            }

                            HorizontalDivider(color = colorScheme.outline)

                            // Mode toggle: Answer Key / Teacher Controls vs Full App Lock
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text("Lock Entire App on Launch", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = colorScheme.onSurface)
                                    Text(
                                        if (lockConfig.lockEntireApp) "Asks PIN/Biometric immediately when opening ScanScore Free"
                                        else "Recommended: App opens fast; only Answer Keys & Teacher controls ask PIN",
                                        fontSize = 11.8.sp,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = lockConfig.lockEntireApp,
                                    onCheckedChange = onToggleLockEntireApp,
                                    colors = SwitchDefaults.colors(checkedTrackColor = colorScheme.primary)
                                )
                            }

                            // Biometric toggle
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Fingerprint,
                                        contentDescription = null,
                                        tint = if (biometricAvailable) colorScheme.primary else colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column {
                                        Text("Fingerprint / Face Unlock", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = colorScheme.onSurface)
                                        Text(
                                            if (biometricAvailable) "Unlock quickly alongside your PIN"
                                            else "Enroll Fingerprint/Face in phone Settings to enable",
                                            fontSize = 11.8.sp,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = lockConfig.biometricEnabled && biometricAvailable,
                                    enabled = biometricAvailable,
                                    onCheckedChange = onToggleBiometric,
                                    colors = SwitchDefaults.colors(checkedTrackColor = colorScheme.primary)
                                )
                            }

                            // Auto-lock timer pills
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Auto-Relock Timeout", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colorScheme.onSurface)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(0 to "On Exit", 5 to "5 Min", 15 to "15 Min").forEach { (mins, label) ->
                                        val active = lockConfig.sessionTimeoutMinutes == mins
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = ScanTouchTargets.MinSize)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onSelectTimeoutMinutes(mins) },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (active) colorScheme.primary else colorScheme.surfaceVariant,
                                            border = BorderStroke(1.dp, if (active) colorScheme.primary else colorScheme.outline)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = label,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (active) colorScheme.onPrimary else colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
                                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (isSessionUnlocked) {
                                OutlinedButton(
                                    onClick = onLockNow,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Lock Teacher Session Now", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }

            item {
                ScanCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Offline Backup & Restore (JSON)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                        Text(
                            "Save a complete copy of all your exams, answer keys, and scanned results to your phone or Drive.",
                            fontSize = 12.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onExportBackup,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colorScheme.primary,
                                    contentColor = colorScheme.onPrimary
                                )
                            ) {
                                Icon(Icons.Rounded.Backup, null, tint = colorScheme.onPrimary, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Export Backup", color = colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = {
                                    onRequestRestore {
                                        restorePicker.launch(arrayOf("application/json", "*/*"))
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Restore, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Restore")
                            }
                        }
                    }
                }
            }

            if (onOpenMessageTemplate != null) {
                item {
                    ScanCard(onClick = onOpenMessageTemplate) {
                        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Sms, null, tint = colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Result Message Template (SMS / WA)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                                Text("Customize coaching message for student marks • Play Store safe", fontSize = 12.5.sp, color = colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item {
                ScanCard(onClick = onOpenScanTips) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lightbulb, null, tint = palette.amberFg)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("App Manual, OMR Guide & Help", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                            Text("Complete user manual, PDF printing guide & troubleshooting", fontSize = 12.5.sp, color = colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            if (onCheckForUpdates != null) {
                item {
                    ScanCard(onClick = { if (!isCheckingUpdate) onCheckForUpdates() }) {
                        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.SystemUpdate, null, tint = colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Check for App Updates", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                                Text(
                                    text = if (isCheckingUpdate) "Checking latest release..." else "Current v$currentVersionName • Safe update (keeps all data & backups)",
                                    fontSize = 12.5.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                ScanCard(onClick = { showPrivacyDialog = true }) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PrivacyTip, null, tint = colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Privacy Policy & Data Safety", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                            Text("100% offline • No ads, no tracking, no cloud backup", fontSize = 12.5.sp, color = colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                WhatsAppChannelCard()
            }

            item {
                DeveloperCreditCard()
            }
        }
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            icon = { Icon(Icons.Rounded.PrivacyTip, null, tint = colorScheme.primary) },
            title = { Text("Privacy & Offline Data", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "ScanScore Free runs 100% offline on your device. We do not collect analytics, show ads, create accounts, or upload student sheets to any developer server.",
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Text(
                        "• Camera: Used only when you scan OMR sheets or Answer Keys.\n" +
                            "• Local Storage / Photo Picker: Used only for OMR imports, CSV/JSON backups, logos, and PDF exports you choose.\n" +
                            "• Wi-Fi / Local Network: Used only when you connect to a Mopria / AirScan (eSCL) scanner on your own Wi-Fi.\n" +
                            "• Biometric / App Lock: Verified locally by Android; PIN hashes stay private on this device.\n" +
                            "• Auto Cloud Backup: Disabled so student records and PIN hashes are never uploaded automatically.\n" +
                            "• External Links: WhatsApp Channel and share sheets open only when you tap them.\n" +
                            "• Data Deletion: Delete exams/students anytime in-app, or uninstall/clear app data to remove everything permanently.",
                        fontSize = 12.2.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 17.5.sp
                    )
                    Text(
                        "Support & Privacy Contact: rahulkumarrajak592@gmail.com",
                        fontSize = 12.2.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.primary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

private data class GuideStepItem(
    val stepNo: String,
    val title: String,
    val summary: String,
    val bullets: List<String>,
    val icon: ImageVector,
    val accent: Color,
    val bgTint: Color
)

private data class OmrRuleItem(
    val title: String,
    val body: String,
    val isWarning: Boolean = false
)

private data class HelpFaqItem(
    val question: String,
    val causeAndFix: String,
    val badge: String
)

@Composable
fun ScanTipsScreen(
    initialTab: Int = 0,
    onBack: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    LaunchedEffect(initialTab) {
        selectedTab = initialTab.coerceIn(0, 2)
    }

    val manualSteps = listOf(
        GuideStepItem(
            stepNo = "1",
            title = "Setup Coaching / School Identity (Optional)",
            summary = "Open Home -> Manage Org to customize white-label PDF & Result headers.",
            bullets = listOf(
                "Enter Coaching / School Name, Tagline, Logo image, and Accent Color.",
                "Switch between Personal & Coaching workspaces using the bottom toggle on Home.",
                "Your name & logo automatically print on every OMR PDF & Student Report Card PDF."
            ),
            icon = Icons.Rounded.School,
            accent = palette.amberFg,
            bgTint = palette.amberBg
        ),
        GuideStepItem(
            stepNo = "2",
            title = "Add Class & Student Roll List (Optional Auto-Naming)",
            summary = "Open Home -> Class & Student Roll List (or Settings) to upload your batch list.",
            bullets = listOf(
                "Create Classes / Batches (e.g. Class 10, NEET Batch A) and upload CSV / Excel file or paste 'Roll No, Name' lines.",
                "Pick the same Class / Batch name inside Add Exam so scans match strictly from that class's Roll No directory.",
                "Live Auto, Manual, Gallery, PDF batch & Wi-Fi ADF scans automatically fill Student Names and let you export PDF lists sorted by Merit Rank, Roll No, or Name (A–Z)."
            ),
            icon = Icons.Rounded.Groups,
            accent = palette.passFg,
            bgTint = palette.passBg
        ),
        GuideStepItem(
            stepNo = "3",
            title = "Create Exam & Choose Pattern",
            summary = "Tap Add Exam on Home or + New Exam on the Exams tab.",
            bullets = listOf(
                "Choose Questions (1–200): 1–50 Q generates compact 2-per-A4 Half Sheets; 51–200 Q generates adaptive Full-A4 sheets.",
                "Select Options per question (4 or 5) and Set codes (A only, or up to Sets A–J).",
                "Select Roll Number Digits (2 to 8 digits) — 2 & 3 digits auto-group cleanly for fast shading.",
                "Set Positive (+), Negative (–), Unattempted marks, Passing %, Class / Batch, and optional Subject Sections."
            ),
            icon = Icons.Rounded.EditNote,
            accent = palette.passFg,
            bgTint = palette.tileAnalyticsBg
        ),
        GuideStepItem(
            stepNo = "4",
            title = "Download & Print OMR Sheet PDF",
            summary = "Tap Print OMR on Home or open Exams -> Menu -> Print A4 OMR Sheet PDF.",
            bullets = listOf(
                "Print PDF on plain white A4 paper at 100% scale (do not shrink or crop edges).",
                "Keep all 4 solid black corner squares and the bottom-right black circle clean and dark.",
                "For <= 50 Q sheets: cut horizontally along the middle dotted scissor line (Copy 1 Top & Copy 2 Bottom) before distributing & scanning."
            ),
            icon = Icons.Rounded.Print,
            accent = palette.tilePrintFg,
            bgTint = palette.tilePrintBg
        ),
        GuideStepItem(
            stepNo = "5",
            title = "Set Official Answer Key",
            summary = "Open Exams -> Set Key on any exam before or after scanning.",
            bullets = listOf(
                "Manual Tap Grid: tap A/B/C/D/E bubbles directly per question.",
                "Bulk Paste Key: paste formatted text like '1A 2B 3C 4D...' or continuous 'ABCD...' string.",
                "Scan Key Sheet: scan a teacher-marked OMR sheet to auto-fill the key.",
                "If your exam uses multiple Sets (B, C, D...), save keys per Set or let unfilled Sets fall back safely."
            ),
            icon = Icons.Rounded.Key,
            accent = palette.purpleFg,
            bgTint = palette.purpleBg
        ),
        GuideStepItem(
            stepNo = "6",
            title = "Scan Student Sheets (Camera, Batch Gallery/PDF & Wi-Fi ADF)",
            summary = "Scan via phone Camera, import multi-page PDFs/Gallery photos, or connect a Wi-Fi ADF Printer.",
            bullets = listOf(
                "Auto Mode: Hold camera steady over all 4 corner marks until the green frame locks and captures in Full HD.",
                "Manual Mode: Clean viewfinder without auto-popup — align all 4 corners and tap the circular Shutter button.",
                "Gallery & Multi-Page PDF Batch: Tap Gallery in Scanner to pick multiple student photos or a multi-page OMR PDF at once.",
                "Wi-Fi Printer / ADF (eSCL / Mopria): Open Exams -> Results -> Wi-Fi Printer / ADF to discover your Wi-Fi scanner on the same router/hotspot, pick ADF Feeder or Flatbed (200–300 DPI), and auto-grade every scanned sheet.",
                "Preview / Save & Next: Every scan shows green/red/amber bubbles with 1-tap override before saving."
            ),
            icon = Icons.Rounded.DocumentScanner,
            accent = colorScheme.primary,
            bgTint = colorScheme.primaryContainer
        ),
        GuideStepItem(
            stepNo = "7",
            title = "Check Analytics & Export Batch / Class Result PDF",
            summary = "Open Analytics on Home, Results on an exam card, or Export right after a batch scan.",
            bullets = listOf(
                "Inspect Class Average, Topper, Question Difficulty Accuracy, and Sort by Rank, Roll No, or Name (A–Z).",
                "Choose 'This Scan' (only the latest batch) or 'All Saved', and order Class Merit PDF by Merit Rank, Roll No, or Name.",
                "Export Full-HD Student Report Cards, Class Result List PDF, Excel CSV, or share Report Card images directly on WhatsApp."
            ),
            icon = Icons.Rounded.PictureAsPdf,
            accent = palette.tileTipsFg,
            bgTint = palette.tileTipsBg
        ),
        GuideStepItem(
            stepNo = "8",
            title = "Protect Answer Keys with Teacher Lock (PIN / Biometric)",
            summary = "Open Settings -> Answer Key & App Lock to prevent students from viewing or altering keys.",
            bullets = listOf(
                "Set a 4–6 digit offline Teacher PIN and toggle Fingerprint / Face Unlock if available.",
                "Default Teacher Mode: Camera scanning stays instant, while Answer Keys, Key Scanner, Exam Edits/Deletes, Cancel Question, and Backup Restore require PIN/Biometric.",
                "Full App Lock (Optional): Lock the entire app on launch/resume, plus automatic screenshot block while Answer Keys are open."
            ),
            icon = Icons.Rounded.Shield,
            accent = colorScheme.primary,
            bgTint = colorScheme.primaryContainer
        )
    )

    val omrRules = listOf(
        OmrRuleItem(
            title = "Always Print at 100% Scale on Matte White A4",
            body = "Avoid glossy photo paper (creates glare) and disable 'Shrink to Printable Area' in print settings so all 4 solid black corner squares stay dark and intact.",
            isWarning = false
        ),
        OmrRuleItem(
            title = "50Q Half-A4 Sheets: Cut Along Dotted Line First",
            body = "Each 50Q PDF puts 2 student sheets on 1 A4 page (Copy 1 Top / Copy 2 Bottom) with a 1+ cm safe gap around the middle scissor line so borders never get cut. Cut along the center line before scanning one slip at a time.",
            isWarning = true
        ),
        OmrRuleItem(
            title = "Keep 4 Corner Squares & Orientation Dot Clear",
            body = "Never cover, punch holes over, or staple across the 4 solid black corner squares or the small black circle on the bottom-right. They lock Full-HD perspective.",
            isWarning = true
        ),
        OmrRuleItem(
            title = "Use Dark Blue/Black Ballpoint Pen & Fill Completely",
            body = "Fill the chosen circle neatly inside the ring. Partial ticks, crosses, light pencil outlines, or stray dots around bubbles can cause misses.",
            isWarning = false
        ),
        OmrRuleItem(
            title = "Avoid Marking Multiple Bubbles per Question",
            body = "If a student shades two circles in the same row, the engine flags MULTI (Wrong). You can manually review/override any amber row on the Scan Result screen.",
            isWarning = true
        ),
        OmrRuleItem(
            title = "Even Classroom Lighting & Wi-Fi ADF Stack Alignment",
            body = "For phone camera, avoid half-sheet window shadows and use low-light Flash when needed. For Wi-Fi ADF/Flatbed scanners, align dry flat sheets neatly in the feeder at 200–300 DPI.",
            isWarning = false
        ),
        OmrRuleItem(
            title = "Match 2–8 Digit Roll No & Set Code Before Scanning",
            body = "Ensure the student shades 1 bubble per column in the Roll No grid (2–8 digits) and shades their Set (A/B/C/D) if the exam has multiple sets.",
            isWarning = false
        )
    )

    val helpFaqs = listOf(
        HelpFaqItem(
            question = "Scanner says corner marks couldn't align / Auto mode doesn't capture?",
            causeAndFix = "Make sure all 4 black corner squares are visible inside the camera frame with white margin, the selected Exam matches your sheet (50Q Half-A4 vs 100Q–200Q Full-A4), and 50Q top/bottom slips are cut apart. Tip: Switch to Manual Mode pill on Scanner if lighting has harsh glare.",
            badge = "Corner Lock"
        ),
        HelpFaqItem(
            question = "Wi-Fi Printer / ADF Scanner not found or shows extra old pages?",
            causeAndFix = "Connect both your phone and Mopria / AirScan (eSCL) Wi-Fi printer to the same Wi-Fi network (or printer Direct Wi-Fi) and tap Refresh or enter the printer IP manually (e.g. 192.168.1.50). Only feed the new papers in the tray — each batch counts only pages scanned during that job.",
            badge = "Wi-Fi ADF"
        ),
        HelpFaqItem(
            question = "Scan Result shows wrong answers or 0 Correct?",
            causeAndFix = "Check that you saved the Answer Key for the scanned Set (e.g., Set A or Set B) in Exams -> Answer Key. Also verify detected Set & Roll No pills at the top of Scan Result — you can tap the Set pill or any bubble right on the preview to fix and auto-regrade immediately.",
            badge = "Answer Key"
        ),
        HelpFaqItem(
            question = "Why is a blank bubble or heavy letter flagged as Multi / Wrong?",
            causeAndFix = "Heavy ink smudges, eraser marks, or shadows on curved paper corners can resemble ink inside a bubble. Flatten folded paper before capturing and tap any flagged amber/red bubble on the Scan Result preview to clear or update it in 1 tap.",
            badge = "Multi / Doubt"
        ),
        HelpFaqItem(
            question = "Roll Number read as 0000 or wrong digit?",
            causeAndFix = "Verify that Exam's Roll Digits setting (2 to 8) matches the printed OMR sheet and students darkened exactly one bubble per column rather than only writing digits inside the top boxes.",
            badge = "Roll Number"
        ),
        HelpFaqItem(
            question = "PDF looks cramped or Gallery scan fails?",
            causeAndFix = "Re-download the OMR PDF from the latest version (2–8 roll digits and 20–200Q layouts are verified overlap-free). For Gallery or PDF batch scans, pick sharp high-resolution uncropped images showing all 4 corners completely.",
            badge = "PDF & Gallery"
        ),
        HelpFaqItem(
            question = "Forgot my Teacher PIN or want to protect Answer Keys?",
            causeAndFix = "Open Settings -> Answer Key & App Lock to set a 4–6 digit offline PIN + Biometric lock. If you forget your PIN, tap 'Forgot PIN? Verify Phone Lock' on the unlock pad to verify your Android screen lock and set a new PIN without losing any exam data.",
            badge = "PIN Security"
        ),
        HelpFaqItem(
            question = "How do I move my exams & results to a new phone?",
            causeAndFix = "Everything in ScanScore Free stays 100% offline on your device with zero login required. Open Settings -> Export Backup (PIN-protected when lock is ON) to save a JSON file, then use Restore on your new phone.",
            badge = "Offline Backup"
        )
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        // Top Header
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
                Text("Scan Tips, OMR Guide & Help", fontSize = 18.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onBackground)
                Text("Step-by-step app manual, printing rules & error fixes", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
            }
        }

        // 3-Tab Switcher Bar
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(16.dp),
            color = palette.segmentTrack,
            border = BorderStroke(1.dp, colorScheme.outline)
        ) {
            Row(
                modifier = Modifier.padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val tabs = listOf(
                    Triple("App Manual", Icons.AutoMirrored.Rounded.MenuBook, 0),
                    Triple("OMR Guide", Icons.Rounded.AutoAwesome, 1),
                    Triple("Need Help?", Icons.AutoMirrored.Rounded.HelpOutline, 2)
                )
                tabs.forEach { (label, icon, idx) ->
                    val selected = selectedTab == idx
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = ScanTouchTargets.MinSize)
                            .clickable { selectedTab = idx },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) colorScheme.primary else Color.Transparent
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (selected) colorScheme.onPrimary else colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) colorScheme.onPrimary else colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (selectedTab) {
                0 -> {
                    item {
                        ScanCard(containerColor = colorScheme.primaryContainer) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.CameraAlt, null, tint = colorScheme.primary, modifier = Modifier.size(26.dp))
                                Column {
                                    Text("Complete App Workflow (8 Easy Steps)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onPrimaryContainer)
                                    Text("Create exam -> Print PDF -> Set key -> Scan in Full HD -> Export Result PDF", fontSize = 12.sp, color = colorScheme.primary)
                                }
                            }
                        }
                    }
                    items(manualSteps.size) { idx ->
                        val step = manualSteps[idx]
                        ScanCard {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(step.bgTint),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = step.stepNo,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 15.sp,
                                            color = step.accent
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(step.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                                        Text(step.summary, fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                                    }
                                    Icon(step.icon, contentDescription = null, tint = step.accent, modifier = Modifier.size(22.dp))
                                }
                                Spacer(Modifier.height(8.dp))
                                step.bullets.forEach { line ->
                                    Row(
                                        modifier = Modifier.padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text("•", fontWeight = FontWeight.Bold, color = step.accent, fontSize = 13.sp)
                                        Spacer(Modifier.width(6.dp))
                                        Text(line, fontSize = 12.5.sp, color = colorScheme.onSurface, lineHeight = 17.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    item {
                        ScanCard(containerColor = palette.tilePrintBg, borderColor = palette.blueBorder) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCut, null, tint = palette.tilePrintFg, modifier = Modifier.size(26.dp))
                                Column {
                                    Text("OMR Sheet Printing & Scanning Rules", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = palette.tilePrintFg)
                                    Text("Follow these best practices for 100% consistent detection accuracy", fontSize = 12.sp, color = palette.tilePrintFg)
                                }
                            }
                        }
                    }
                    items(omrRules.size) { idx ->
                        val rule = omrRules[idx]
                        ScanCard(
                            containerColor = if (rule.isWarning) palette.amberBg else colorScheme.surface,
                            borderColor = if (rule.isWarning) palette.amberBorder else colorScheme.outline
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                                Icon(
                                    imageVector = if (rule.isWarning) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = if (rule.isWarning) palette.amberFg else palette.passFg,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(rule.title, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = colorScheme.onSurface)
                                    Spacer(Modifier.height(4.dp))
                                    Text(rule.body, fontSize = 12.8.sp, color = if (rule.isWarning) colorScheme.onSurface else colorScheme.onSurfaceVariant, lineHeight = 18.sp)
                                }
                            }
                        }
                    }
                }
                else -> {
                    item {
                        ScanCard(containerColor = colorScheme.primaryContainer) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.HelpOutline, null, tint = colorScheme.primary, modifier = Modifier.size(26.dp))
                                Column {
                                    Text("Error Check & Troubleshooting Help", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onPrimaryContainer)
                                    Text("Quick fixes for scanning errors, wrong keys, PDF & roll issues", fontSize = 12.sp, color = colorScheme.primary)
                                }
                            }
                        }
                    }
                    items(helpFaqs.size) { idx ->
                        val faq = helpFaqs[idx]
                        ScanCard {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusPill(faq.badge, colorScheme.primaryContainer, colorScheme.onPrimaryContainer)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(faq.question, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = colorScheme.onSurface)
                                Spacer(Modifier.height(5.dp))
                                Text(faq.causeAndFix, fontSize = 12.8.sp, color = colorScheme.onSurfaceVariant, lineHeight = 18.sp)
                            }
                        }
                    }
                    item {
                        WhatsAppChannelCard()
                    }
                    item {
                        DeveloperCreditCard()
                    }
                }
            }
        }
    }
}
