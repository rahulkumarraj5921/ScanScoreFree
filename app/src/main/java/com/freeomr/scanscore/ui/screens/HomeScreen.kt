package com.freeomr.scanscore.ui.screens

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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.ui.components.CoachingAvatar
import com.freeomr.scanscore.ui.components.DeveloperCreditCard
import com.freeomr.scanscore.ui.components.WhatsAppChannelCard
import com.freeomr.scanscore.ui.theme.ScanColors

private data class HomeTileItem(
    val title: String,
    val icon: ImageVector,
    val iconTint: Color,
    val bgTint: Color,
    val onClick: () -> Unit
)

@Composable
fun HomeScreen(
    workspace: WorkspaceEntity?,
    exams: List<ExamEntity>,
    totalScansCount: Int,
    classesCount: Int = 0,
    studentsCount: Int = 0,
    onAddExam: () -> Unit,
    onOpenExams: () -> Unit,
    onManageOrg: () -> Unit,
    onOpenStudents: () -> Unit = {},
    onOpenAnalytics: () -> Unit,
    onPrintOmr: () -> Unit,
    onOpenScanTips: () -> Unit,
    onOpenOmrGuide: () -> Unit = onOpenScanTips,
    onOpenNeedHelp: () -> Unit = onOpenScanTips,
    onOpenBackup: () -> Unit,
    onQuickScan: () -> Unit
) {
    val gridItems = listOf(
        HomeTileItem("Add Exam", Icons.Rounded.AddCircle, Color(0xFF1A9E5A), Color(0xFFE6F5EC), onAddExam),
        HomeTileItem("Exams", Icons.Rounded.Description, Color(0xFFE08B00), Color(0xFFFFF3DC), onOpenExams),
        HomeTileItem("Print OMR", Icons.Rounded.Print, Color(0xFF0284C7), Color(0xFFE0F2FE), onPrintOmr),
        HomeTileItem("Analytics", Icons.Rounded.BarChart, Color(0xFF059669), Color(0xFFD1FAE5), onOpenAnalytics),
        HomeTileItem("Manage Org", Icons.Rounded.School, Color(0xFFD97706), Color(0xFFFEF3C7), onManageOrg),
        HomeTileItem("Scan tips", Icons.Rounded.Lightbulb, Color(0xFF0D9488), Color(0xFFCCFBF1), onOpenScanTips)
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ScanColors.SageBackground),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Deep Emerald Curved Top Header (matching ScanScore's home.webp)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(ScanColors.EmeraldDark, ScanColors.EmeraldPrimary)
                        ),
                        shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onOpenBackup) {
                            Icon(Icons.Rounded.Menu, contentDescription = "Backup & Settings", tint = Color.White)
                        }

                        // Zero paywalls badge replacing paid AI credits pill
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                            modifier = Modifier.clickable(onClick = onManageOrg)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Verified,
                                    contentDescription = null,
                                    tint = Color(0xFF86EFAC),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "All Features Free • Offline",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier
                                .size(38.dp)
                                .clickable(onClick = onManageOrg)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Business,
                                    contentDescription = "Workspace",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CoachingAvatar(workspace = workspace, size = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (workspace?.isOrganisation == true && workspace.name.isNotBlank()) {
                                workspace.name
                            } else {
                                "ScanScore Free"
                            },
                            color = Color.White,
                            fontSize = 23.sp,
                            lineHeight = 27.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF86EFAC),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Unlimited OMR scanning • Zero ads • Zero paywalls",
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 12.5.sp
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }

        // Quick help split bar
        item {
            Spacer(Modifier.height(14.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(14.dp),
                color = ScanColors.CardWhite,
                border = BorderStroke(1.dp, ScanColors.BorderSage)
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenNeedHelp)
                            .padding(vertical = 12.dp, horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = null,
                            tint = ScanColors.EmeraldPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Need help?", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(44.dp)
                            .background(ScanColors.BorderSage)
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenOmrGuide)
                            .padding(vertical = 12.dp, horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = ScanColors.WrongRed,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("OMR Guide", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                }
            }
        }

        // 3x3 Feature Grid
        item {
            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                gridItems.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { item ->
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(onClick = item.onClick),
                                shape = RoundedCornerShape(16.dp),
                                color = ScanColors.CardWhite,
                                border = BorderStroke(1.dp, ScanColors.BorderSage)
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 14.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(item.bgTint),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = item.icon,
                                            contentDescription = item.title,
                                            tint = item.iconTint,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = item.title,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ScanColors.InkText,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Student Class & Roll Directory card
        item {
            Spacer(Modifier.height(12.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clickable(onClick = onOpenStudents),
                shape = RoundedCornerShape(16.dp),
                color = ScanColors.CardWhite,
                border = BorderStroke(1.dp, ScanColors.BorderSage)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ScanColors.EmeraldSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Groups,
                            contentDescription = "Class & Student Roll List",
                            tint = ScanColors.EmeraldPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Class & Student Roll List",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = ScanColors.InkText
                        )
                        Text(
                            text = if (studentsCount > 0) "$classesCount classes • $studentsCount students • Auto-fill names on scan"
                            else "Add / Upload CSV (Roll No + Name) for automatic PDF lists",
                            fontSize = 12.sp,
                            color = ScanColors.MutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = ScanColors.MutedText
                    )
                }
            }
        }

        // Promo / Summary Banner Card
        item {
            Spacer(Modifier.height(14.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFFDCEEE4),
                border = BorderStroke(1.dp, Color(0xFFBBD9C9))
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Scan.\nEvaluate.\nSave Time.",
                            style = MaterialTheme.typography.titleLarge,
                            color = ScanColors.EmeraldDark,
                            lineHeight = 24.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "${exams.size} exams • $totalScansCount scanned sheets",
                            fontSize = 12.5.sp,
                            color = ScanColors.EmeraldPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = ScanColors.EmeraldPrimary,
                            modifier = Modifier.clickable(onClick = onAddExam)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Get Started", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ScanColors.EmeraldPrimary,
                        modifier = Modifier.size(88.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.DocumentScanner,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(46.dp)
                            )
                        }
                    }
                }
            }
        }

        // Primary Scan Answer Sheet CTA
        item {
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onQuickScan,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ScanColors.EmeraldPrimary,
                    contentColor = Color.White
                )
            ) {
                Icon(Icons.Rounded.DocumentScanner, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Scan an answer sheet",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        // Official WhatsApp Channel Banner + Developer Credit Banner on Home Screen
        item {
            Spacer(Modifier.height(14.dp))
            WhatsAppChannelCard(
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(12.dp))
            DeveloperCreditCard(
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}
