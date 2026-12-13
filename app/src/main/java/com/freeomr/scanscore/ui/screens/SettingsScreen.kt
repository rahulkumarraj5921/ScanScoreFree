package com.freeomr.scanscore.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.ui.components.DeveloperCreditCard
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.theme.ScanColors

@Composable
fun SettingsScreen(
    examsCount: Int,
    scansCount: Int,
    studentsCount: Int,
    onManageOrg: () -> Unit,
    onExportBackup: () -> Unit,
    onRestoreBackup: (Uri) -> Unit,
    onOpenScanTips: () -> Unit
) {
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onRestoreBackup(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScanColors.SageBackground)
    ) {
        Text(
            text = "Settings & Offline Data",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ScanCard(containerColor = ScanColors.EmeraldSoft) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Verified, null, tint = ScanColors.EmeraldPrimary)
                            Text("ScanScore Free Edition", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = ScanColors.EmeraldDark)
                        }
                        Text(
                            "100% offline • No subscriptions • No scan limits • No AI credit packs • No ads. Everything runs locally on your phone.",
                            fontSize = 13.sp,
                            color = ScanColors.EmeraldPrimary
                        )
                        Text(
                            "Stored locally: $examsCount exams • $scansCount scanned sheets • $studentsCount students",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ScanColors.EmeraldDark
                        )
                    }
                }
            }

            item {
                ScanCard(onClick = onManageOrg) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Business, null, tint = ScanColors.EmeraldPrimary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Organisation & White-Label Branding", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Set school/coaching name, tagline & logo on PDFs", fontSize = 12.5.sp, color = ScanColors.MutedText)
                        }
                    }
                }
            }

            item {
                ScanCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Offline Backup & Restore (JSON)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            "Save a complete copy of all your exams, answer keys, classes, students, and scanned results to your phone or Drive.",
                            fontSize = 12.5.sp,
                            color = ScanColors.MutedText
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onExportBackup,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
                            ) {
                                Icon(Icons.Rounded.Backup, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Export Backup")
                            }
                            OutlinedButton(
                                onClick = { restorePicker.launch(arrayOf("application/json", "*/*")) },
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

            item {
                ScanCard(onClick = onOpenScanTips) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lightbulb, null, tint = ScanColors.AmberWarn)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("OMR Printing & Scanning Guide", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Tips for 99.9% bubble recognition accuracy", fontSize = 12.5.sp, color = ScanColors.MutedText)
                        }
                    }
                }
            }

            item {
                DeveloperCreditCard()
            }
        }
    }
}

@Composable
fun ScanTipsScreen(onBack: () -> Unit) {
    val tips = listOf(
        "Print at 100% Scale on Plain A4" to "Do not use 'Fit to Page' shrinkage if avoidable, and ensure all 4 solid black corner squares remain crisp and uncovered.",
        "Keep All 4 Corner Squares in Frame" to "Hold your phone directly above the sheet (minor angles are fine — the perspective engine automatically straightens it!).",
        "Even Lighting Without Strong Glare" to "Avoid harsh direct shadows across half the sheet. Turn on the camera Flash toggle in dim classrooms.",
        "Blue or Black Ballpoint Pen Works Best" to "Instruct students to darken bubbles cleanly without crossing outside or making stray ticks.",
        "Tap to Correct Doubtful Marks" to "If a student lightly shaded or scribbled two bubbles, the result screen highlights them in amber so you can fix them in one tap.",
        "Batch Auto-Capture Mode" to "Leave Auto ON during scanning: align the sheet until the green quad locks on, wait 1 second for SAVED, and slide the next sheet in!"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScanColors.SageBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("OMR Scanning & Printing Guide", fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(tips.size) { idx ->
                val (title, body) = tips[idx]
                ScanCard {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = ScanColors.PassGreen, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(body, fontSize = 13.sp, color = ScanColors.MutedText)
                        }
                    }
                }
            }
        }
    }
}
