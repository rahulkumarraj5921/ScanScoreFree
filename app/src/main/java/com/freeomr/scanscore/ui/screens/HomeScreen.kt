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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Groups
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
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.ui.components.CoachingAvatar
import com.freeomr.scanscore.ui.components.DeveloperCreditCard
import com.freeomr.scanscore.ui.components.WhatsAppChannelCard
import com.freeomr.scanscore.ui.theme.ScanColors
import com.freeomr.scanscore.ui.theme.ScanSpacing
import com.freeomr.scanscore.ui.theme.ScanTouchTargets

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
    val colorScheme = MaterialTheme.colorScheme
    val gridItems = listOf(
        HomeTileItem("Add Exam", Icons.Rounded.AddCircle, ScanColors.PassGreenText, ScanColors.PassGreenSoft, onAddExam),
        HomeTileItem("Exams", Icons.Rounded.Description, ScanColors.AmberWarnText, ScanColors.AmberWarnSoft, onOpenExams),
        HomeTileItem("Print OMR", Icons.Rounded.Print, ScanColors.TilePrintFg, ScanColors.TilePrintBg, onPrintOmr),
        HomeTileItem("Analytics", Icons.Rounded.BarChart, ScanColors.PassGreenText, ScanColors.TileAnalyticsBg, onOpenAnalytics),
        HomeTileItem("Manage Org", Icons.Rounded.School, ScanColors.AmberWarnText, ScanColors.TileOrgBg, onManageOrg),
        HomeTileItem("Scan tips", Icons.Rounded.Lightbulb, ScanColors.TileTipsFg, ScanColors.TileTipsBg, onOpenScanTips)
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background),
        contentPadding = PaddingValues(bottom = ScanSpacing.Xl)
    ) {
        // Deep Emerald Curved Top Header (tokens from MASTER.md)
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
                    .padding(horizontal = ScanSpacing.Lg, vertical = 14.dp)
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
                        IconButton(
                            onClick = onOpenBackup,
                            modifier = Modifier.size(ScanTouchTargets.MinSize)
                        ) {
                            Icon(Icons.Rounded.Menu, contentDescription = "Backup & Settings", tint = Color.White)
                        }

                        // Zero paywalls badge (48dp touch area via heightIn)
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .clickable(onClick = onManageOrg)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = ScanSpacing.Md, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Verified,
                                    contentDescription = null,
                                    tint = ScanColors.HeaderMintAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "All Features Free • Offline",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(ScanTouchTargets.MinSize)
                                .clip(CircleShape)
                                .clickable(onClick = onManageOrg),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.Business,
                                        contentDescription = "Manage workspace",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ScanSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CoachingAvatar(workspace = workspace, size = 44.dp)
                        Spacer(Modifier.width(ScanSpacing.Md))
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
                    Spacer(Modifier.height(ScanSpacing.Xs))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = ScanColors.HeaderMintAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Unlimited OMR scanning • Zero ads • Zero paywalls",
                            color = Color.White.copy(alpha = 0.90f),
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
                    .padding(horizontal = ScanSpacing.Lg),
                shape = MaterialTheme.shapes.medium,
                color = colorScheme.surface,
                border = BorderStroke(1.dp, colorScheme.outline)
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = ScanTouchTargets.MinSize)
                            .clickable(onClick = onOpenNeedHelp)
                            .padding(vertical = ScanSpacing.Md, horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(ScanSpacing.Sm))
                        Text("Need help?", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = colorScheme.onSurface)
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(ScanTouchTargets.MinSize)
                            .background(colorScheme.outline)
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = ScanTouchTargets.MinSize)
                            .clickable(onClick = onOpenOmrGuide)
                            .padding(vertical = ScanSpacing.Md, horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(ScanSpacing.Sm))
                        Text("OMR Guide", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = colorScheme.onSurface)
                    }
                }
            }
        }

        // 3x2 Feature Grid
        item {
            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier.padding(horizontal = ScanSpacing.Lg),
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
                                    .heightIn(min = ScanTouchTargets.MinSize)
                                    .clickable(onClick = item.onClick),
                                shape = MaterialTheme.shapes.large,
                                color = colorScheme.surface,
                                border = BorderStroke(1.dp, colorScheme.outline)
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 14.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(ScanSpacing.Md))
                                            .background(item.bgTint),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = item.icon,
                                            contentDescription = null,
                                            tint = item.iconTint,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(ScanSpacing.Sm))
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
                                        color = colorScheme.onSurface,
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
            Spacer(Modifier.height(ScanSpacing.Md))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ScanSpacing.Lg)
                    .heightIn(min = ScanTouchTargets.MinSize)
                    .clickable(onClick = onOpenStudents),
                shape = MaterialTheme.shapes.large,
                color = colorScheme.surface,
                border = BorderStroke(1.dp, colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = ScanSpacing.Md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(ScanSpacing.Md))
                            .background(colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Groups,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(ScanSpacing.Md))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Class & Student Roll List",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = if (studentsCount > 0) "$classesCount classes • $studentsCount students • Auto-fill names on scan"
                            else "Add / Upload CSV (Roll No + Name) for automatic PDF lists",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant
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
                    .padding(horizontal = ScanSpacing.Lg),
                shape = RoundedCornerShape(18.dp),
                color = ScanColors.PromoSurface,
                border = BorderStroke(1.dp, ScanColors.PromoBorder)
            ) {
                Row(
                    modifier = Modifier.padding(ScanSpacing.Lg),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Scan.\nEvaluate.\nSave Time.",
                            style = MaterialTheme.typography.titleLarge,
                            color = ScanColors.EmeraldDark,
                            lineHeight = 24.sp
                        )
                        Spacer(Modifier.height(ScanSpacing.Sm))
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
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clickable(onClick = onAddExam)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = ScanSpacing.Sm),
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
                        shape = MaterialTheme.shapes.large,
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
                    .padding(horizontal = ScanSpacing.Lg)
                    .height(54.dp),
                shape = MaterialTheme.shapes.large,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary
                )
            ) {
                Icon(Icons.Rounded.DocumentScanner, contentDescription = null, tint = colorScheme.onPrimary)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Scan an answer sheet",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onPrimary
                )
            }
        }

        // Official WhatsApp Channel Banner + Developer Credit Banner on Home Screen
        item {
            Spacer(Modifier.height(14.dp))
            WhatsAppChannelCard(
                modifier = Modifier.padding(horizontal = ScanSpacing.Lg)
            )
            Spacer(Modifier.height(ScanSpacing.Md))
            DeveloperCreditCard(
                modifier = Modifier.padding(horizontal = ScanSpacing.Lg)
            )
        }
    }
}
