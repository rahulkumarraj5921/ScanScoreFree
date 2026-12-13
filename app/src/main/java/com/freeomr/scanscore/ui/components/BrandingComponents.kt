package com.freeomr.scanscore.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.BuildConfig
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.ui.theme.ScanColors
import kotlinx.coroutines.delay
import java.io.File

object DeveloperInfo {
    const val NAME = "Rahul Kumar Raj"
    const val EMAIL = "rahulkumarrajak592@gmail.com"
}

@Composable
fun ScanScoreBrandLogo(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        // Rounded outer badge
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF1557A0), Color(0xFF154738))
            ),
            cornerRadius = CornerRadius(w * 0.24f, h * 0.24f),
            size = Size(w, h)
        )

        // Inner white OMR sheet card
        val sheetL = w * 0.22f
        val sheetT = h * 0.16f
        val sheetW = w * 0.56f
        val sheetH = h * 0.68f
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(sheetL, sheetT),
            size = Size(sheetW, sheetH),
            cornerRadius = CornerRadius(w * 0.08f, h * 0.08f)
        )

        // Top sheet header bar
        drawRect(
            color = Color(0xFF1557A0),
            topLeft = Offset(sheetL + sheetW * 0.14f, sheetT + sheetH * 0.12f),
            size = Size(sheetW * 0.72f, sheetH * 0.12f)
        )

        // Bubble grid (3x3)
        val dotR = w * 0.042f
        for (r in 0 until 3) {
            for (c in 0 until 3) {
                val cx = sheetL + sheetW * (0.24f + c * 0.26f)
                val cy = sheetT + sheetH * (0.38f + r * 0.19f)
                val isMarked = (r == 0 && c == 2) || (r == 1 && c == 1) || (r == 2 && c == 0)
                if (isMarked) {
                    drawCircle(color = Color(0xFF1A9E5A), radius = dotR * 1.15f, center = Offset(cx, cy))
                } else {
                    drawCircle(
                        color = Color(0xFF94A3B8),
                        radius = dotR,
                        center = Offset(cx, cy),
                        style = Stroke(width = w * 0.02f)
                    )
                }
            }
        }

        // Laser scan bar
        drawRect(
            color = Color(0xFF22C55E),
            topLeft = Offset(w * 0.13f, h * 0.49f),
            size = Size(w * 0.74f, h * 0.045f)
        )
    }
}

@Composable
fun CoachingAvatar(
    workspace: WorkspaceEntity?,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val logoBmp = remember(workspace?.logoPath) {
        val p = workspace?.logoPath
        if (!p.isNullOrBlank() && File(p).exists()) {
            runCatching { BitmapFactory.decodeFile(p) }.getOrNull()
        } else null
    }

    if (logoBmp != null) {
        Image(
            bitmap = logoBmp.asImageBitmap(),
            contentDescription = "Coaching Logo",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape)
        )
    } else {
        ScanScoreBrandLogo(
            size = size,
            modifier = modifier
                .clip(RoundedCornerShape(12.dp))
                .border(1.5.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
        )
    }
}

@Composable
fun BrandSplashScreen(
    workspace: WorkspaceEntity?,
    onFinished: () -> Unit
) {
    val scale = remember { Animatable(0.84f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        alpha.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
        scale.animateTo(1f, animationSpec = tween(480, easing = FastOutSlowInEasing))
        delay(1350L)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF0E3328), Color(0xFF154738), Color(0xFF1557A0))
                )
            )
            .clickable { onFinished() }
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .scale(scale.value)
                .alpha(alpha.value),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ScanScoreBrandLogo(size = 96.dp)
            Spacer(Modifier.height(18.dp))
            Text(
                text = "ScanScore Free",
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Offline OMR Scanner • 50–200 Q • Report Studio",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 13.5.sp,
                textAlign = TextAlign.Center
            )
            if (workspace?.isOrganisation == true && workspace.name.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                ) {
                    Text(
                        text = workspace.name,
                        color = Color(0xFFBFDBFE),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Developer Name & Email Card shown clearly on app open
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .alpha(alpha.value),
            shape = RoundedCornerShape(18.dp),
            color = Color.White.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.Code,
                        contentDescription = null,
                        tint = Color(0xFF86EFAC),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Developed by ${DeveloperInfo.NAME}",
                        color = Color.White,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.Email,
                        contentDescription = null,
                        tint = Color(0xFFBFDBFE),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = DeveloperInfo.EMAIL,
                        color = Color(0xFFE0F2FE),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "v${BuildConfig.VERSION_NAME} • Tap anywhere to continue",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
fun DeveloperCreditCard(modifier: Modifier = Modifier) {
    ScanCard(
        modifier = modifier,
        containerColor = Color.White,
        borderColor = ScanColors.BorderSage
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = ScanColors.EmeraldSoft,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Person,
                        contentDescription = null,
                        tint = ScanColors.EmeraldPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "Developer: ${DeveloperInfo.NAME}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = ScanColors.InkText
                    )
                    Icon(
                        Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = ScanColors.PassGreen,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = DeveloperInfo.EMAIL,
                    fontSize = 12.5.sp,
                    color = ScanColors.EmeraldPrimary,
                    fontWeight = FontWeight.Medium
                )
            }
            StatusPill("v${BuildConfig.VERSION_NAME}", ScanColors.SoftSurface, ScanColors.MutedText)
        }
    }
}
