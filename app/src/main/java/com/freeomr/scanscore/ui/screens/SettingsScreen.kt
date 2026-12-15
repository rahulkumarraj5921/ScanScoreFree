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
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.ui.components.DeveloperCreditCard
import com.freeomr.scanscore.ui.components.ScanCard
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.components.WhatsAppChannelCard
import com.freeomr.scanscore.ui.theme.ScanColors

@Composable
fun SettingsScreen(
    examsCount: Int,
    scansCount: Int,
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
                            "Stored locally: $examsCount exams • $scansCount scanned sheets",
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
                            "Save a complete copy of all your exams, answer keys, and scanned results to your phone or Drive.",
                            fontSize = 12.5.sp,
                            color = ScanColors.MutedText
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onExportBackup,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ScanColors.EmeraldPrimary,
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Rounded.Backup, null, tint = Color.White, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Export Backup", color = Color.White, fontWeight = FontWeight.SemiBold)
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
                            Text("App Manual, OMR Guide & Help", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Complete user manual, PDF printing guide & troubleshooting", fontSize = 12.5.sp, color = ScanColors.MutedText)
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
            accent = Color(0xFFD97706),
            bgTint = Color(0xFFFEF3C7)
        ),
        GuideStepItem(
            stepNo = "2",
            title = "Create Exam & Choose Pattern",
            summary = "Tap Add Exam on Home or + New Exam on the Exams tab.",
            bullets = listOf(
                "Choose Questions (1–200): 1–50 Q generates compact 2-per-A4 Half Sheets; 51–200 Q generates adaptive Full-A4 sheets.",
                "Select Options per question (4 or 5) and Set codes (A only, or up to Sets A–J).",
                "Select Roll Number Digits (2 to 8 digits) — 2 & 3 digits auto-group cleanly for fast shading.",
                "Set Positive (+), Negative (–), Unattempted marks, Passing %, and optional Subject Sections."
            ),
            icon = Icons.Rounded.EditNote,
            accent = Color(0xFF1A9E5A),
            bgTint = Color(0xFFE6F5EC)
        ),
        GuideStepItem(
            stepNo = "3",
            title = "Download & Print OMR Sheet PDF",
            summary = "Tap Print OMR on Home or open Exams -> Menu -> Print A4 OMR Sheet PDF.",
            bullets = listOf(
                "Print PDF on plain white A4 paper at 100% scale (do not shrink or crop edges).",
                "Keep all 4 solid black corner squares and the bottom-right black circle clean and dark.",
                "For <= 50 Q sheets: cut horizontally along the middle dotted scissor line (Copy 1 Top & Copy 2 Bottom) before distributing & scanning."
            ),
            icon = Icons.Rounded.Print,
            accent = Color(0xFF0284C7),
            bgTint = Color(0xFFE0F2FE)
        ),
        GuideStepItem(
            stepNo = "4",
            title = "Set Official Answer Key",
            summary = "Open Exams -> Set Key on any exam before or after scanning.",
            bullets = listOf(
                "Manual Tap Grid: tap A/B/C/D/E bubbles directly per question.",
                "Bulk Paste Key: paste formatted text like '1A 2B 3C 4D...' or continuous 'ABCD...' string.",
                "Scan Key Sheet: scan a teacher-marked OMR sheet to auto-fill the key.",
                "If your exam uses multiple Sets (B, C, D...), save keys per Set or let unfilled Sets fall back safely."
            ),
            icon = Icons.Rounded.Key,
            accent = Color(0xFF7C3AED),
            bgTint = Color(0xFFF3E8FF)
        ),
        GuideStepItem(
            stepNo = "5",
            title = "Scan Student Sheets (Auto, Manual & Gallery)",
            summary = "Tap Quick Scan button on Home or Scan on any exam card.",
            bullets = listOf(
                "Auto Mode: Hold camera steady over sheet until the green 4-corner lock turns crisp and auto-captures in Full HD!",
                "Manual Mode: Clean viewfinder with zero auto-lock popup — align all 4 corners inside the frame and tap the circular Shutter button.",
                "Gallery Button: Import clear saved sheet photos from your phone Gallery anytime.",
                "Preview / Save & Next: Every scan immediately shows green/red/amber bubbles with 1-tap override before saving."
            ),
            icon = Icons.Rounded.DocumentScanner,
            accent = ScanColors.EmeraldPrimary,
            bgTint = ScanColors.EmeraldSoft
        ),
        GuideStepItem(
            stepNo = "6",
            title = "Check Analytics & Export Result PDF",
            summary = "Open Analytics on Home or Results on an exam card.",
            bullets = listOf(
                "Inspect Class Average, Topper, Question Difficulty Accuracy, and Sort by Score or Roll No.",
                "Tap Download Result PDF or Export PDF to generate Full-HD Student Report Cards, Class Merit List PDF, or All Students pack with question-by-question response grid.",
                "Export Excel-ready CSV files or share instant Report Card images on WhatsApp."
            ),
            icon = Icons.Rounded.PictureAsPdf,
            accent = Color(0xFF0F766E),
            bgTint = Color(0xFFCCFBF1)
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
            body = "Each 50Q PDF puts 2 student sheets on 1 A4 page (Copy 1 Top / Copy 2 Bottom). Cut cleanly along the middle scissor line before scanning one slip at a time.",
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
            title = "Even Classroom Lighting Without Half-Sheet Shadows",
            body = "Avoid harsh window sunlight across half the paper. Turn on the top Flash button inside Scanner in low light, and wait 0.5s for sharp focus.",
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
            question = "Scan Result shows wrong answers or 0 Correct?",
            causeAndFix = "Check that you saved the Answer Key for the scanned Set (e.g., Set A or Set B) in Exams -> Answer Key. Also verify detectedSet & Roll No pills at the top of Scan Result — you can tap the Set pill or any bubble right on the preview to fix and auto-regrade immediately.",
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
            causeAndFix = "Re-download the OMR PDF from the latest version (2–8 roll digits and 20–200Q layouts are verified overlap-free). For Gallery scans, pick sharp high-resolution uncropped images showing all 4 corners completely.",
            badge = "PDF & Gallery"
        ),
        HelpFaqItem(
            question = "How do I move my exams & results to a new phone?",
            causeAndFix = "Everything in ScanScore Free stays 100% offline on your device with zero login required. Open Settings -> Export Backup to save a complete JSON file, then use Restore on any phone.",
            badge = "Offline Backup"
        )
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScanColors.SageBackground)
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Scan Tips, OMR Guide & Help", fontSize = 18.5.sp, fontWeight = FontWeight.Bold, color = ScanColors.InkText)
                Text("Step-by-step app manual, printing rules & error fixes", fontSize = 12.sp, color = ScanColors.MutedText)
            }
        }

        // 3-Tab Switcher Bar
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFFE6ECE8),
            border = BorderStroke(1.dp, ScanColors.BorderSage)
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
                            .clickable { selectedTab = idx },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) ScanColors.EmeraldPrimary else Color.Transparent
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (selected) Color.White else ScanColors.InkText,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) Color.White else ScanColors.InkText,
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
                        ScanCard(containerColor = ScanColors.EmeraldSoft) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.CameraAlt, null, tint = ScanColors.EmeraldPrimary, modifier = Modifier.size(26.dp))
                                Column {
                                    Text("Complete App Workflow (6 Easy Steps)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = ScanColors.EmeraldDark)
                                    Text("Create exam -> Print PDF -> Set key -> Scan in Full HD -> Export Result PDF", fontSize = 12.sp, color = ScanColors.EmeraldPrimary)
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
                                        Text(step.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = ScanColors.InkText)
                                        Text(step.summary, fontSize = 12.sp, color = ScanColors.MutedText)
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
                                        Text(line, fontSize = 12.5.sp, color = ScanColors.InkText, lineHeight = 17.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    item {
                        ScanCard(containerColor = Color(0xFFE0F2FE), borderColor = Color(0xFFBAE6FD)) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCut, null, tint = Color(0xFF0369A1), modifier = Modifier.size(26.dp))
                                Column {
                                    Text("OMR Sheet Printing & Scanning Rules", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF0C4A6E))
                                    Text("Follow these best practices for 100% consistent detection accuracy", fontSize = 12.sp, color = Color(0xFF0369A1))
                                }
                            }
                        }
                    }
                    items(omrRules.size) { idx ->
                        val rule = omrRules[idx]
                        ScanCard(
                            containerColor = if (rule.isWarning) Color(0xFFFFFBEB) else ScanColors.CardWhite,
                            borderColor = if (rule.isWarning) Color(0xFFFDE68A) else ScanColors.BorderSage
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                                Icon(
                                    imageVector = if (rule.isWarning) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = if (rule.isWarning) ScanColors.AmberWarn else ScanColors.PassGreen,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(rule.title, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = ScanColors.InkText)
                                    Spacer(Modifier.height(4.dp))
                                    Text(rule.body, fontSize = 12.8.sp, color = ScanColors.MutedText, lineHeight = 18.sp)
                                }
                            }
                        }
                    }
                }
                else -> {
                    item {
                        ScanCard(containerColor = ScanColors.EmeraldSoft) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.HelpOutline, null, tint = ScanColors.EmeraldPrimary, modifier = Modifier.size(26.dp))
                                Column {
                                    Text("Error Check & Troubleshooting Help", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = ScanColors.EmeraldDark)
                                    Text("Quick fixes for scanning errors, wrong keys, PDF & roll issues", fontSize = 12.sp, color = ScanColors.EmeraldPrimary)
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
                                    StatusPill(faq.badge, ScanColors.EmeraldSoft, ScanColors.EmeraldPrimary)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(faq.question, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = ScanColors.InkText)
                                Spacer(Modifier.height(5.dp))
                                Text(faq.causeAndFix, fontSize = 12.8.sp, color = ScanColors.MutedText, lineHeight = 18.sp)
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
