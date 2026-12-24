package com.freeomr.scanscore.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeomr.scanscore.BuildConfig
import com.freeomr.scanscore.R
import com.freeomr.scanscore.data.export.ShareAndExportHelper
import com.freeomr.scanscore.data.local.WorkspaceEntity
import com.freeomr.scanscore.ui.theme.ScanColors
import com.freeomr.scanscore.ui.theme.ScanTheme
import kotlinx.coroutines.delay
import java.io.File

object DeveloperInfo {
    const val NAME = "Rahul Kumar Raj"
    const val EMAIL = "rahulkumarrajak592@gmail.com"
    const val WHATSAPP_CHANNEL_CODE = "0029Vb9htA39WtBwbX0EVL2u"
    const val WHATSAPP_CHANNEL_URL = "https://www.whatsapp.com/channel/0029Vb9htA39WtBwbX0EVL2u"
    const val WHATSAPP_CHANNEL_SHARE_URL = "https://whatsapp.com/channel/0029Vb9htA39WtBwbX0EVL2u"
}

@Composable
fun DeveloperAvatar(
    size: Dp = 44.dp,
    ringColor: Color = ScanColors.EmeraldPrimary,
    modifier: Modifier = Modifier
) {
    Image(
        painter = painterResource(R.drawable.developer_avatar),
        contentDescription = DeveloperInfo.NAME,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .border(1.8.dp, ringColor, CircleShape)
    )
}

@Composable
fun ScanScoreBrandLogo(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        // Smooth Deep Emerald -> Royal Blue diagonal badge (no hard seam)
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF0A2E23), Color(0xFF13483A), Color(0xFF1557A0)),
                start = Offset.Zero,
                end = Offset(w, h)
            ),
            cornerRadius = CornerRadius(w * 0.25f, h * 0.25f),
            size = Size(w, h)
        )

        // Subtle ambient center highlight
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                center = Offset(w * 0.5f, h * 0.48f),
                radius = w * 0.44f
            ),
            radius = w * 0.44f,
            center = Offset(w * 0.5f, h * 0.48f)
        )

        // 4 Camera Scanner Viewfinder Corner Brackets
        val bkStroke = w * 0.036f
        val bkL = w * 0.15f
        val bkR = w * 0.85f
        val bkLen = w * 0.12f
        val mintStroke = Stroke(width = bkStroke, cap = StrokeCap.Round, join = StrokeJoin.Round)

        fun drawBracket(path: Path, color: Color) {
            drawPath(path = path, color = color, style = mintStroke)
        }
        drawBracket(Path().apply { moveTo(bkL, bkL + bkLen); lineTo(bkL, bkL); lineTo(bkL + bkLen, bkL) }, Color(0xFF6EE7B7))
        drawBracket(Path().apply { moveTo(bkR - bkLen, bkL); lineTo(bkR, bkL); lineTo(bkR, bkL + bkLen) }, Color(0xFF7DD3FC))
        drawBracket(Path().apply { moveTo(bkL, bkR - bkLen); lineTo(bkL, bkR); lineTo(bkL + bkLen, bkR) }, Color(0xFF7DD3FC))
        drawBracket(Path().apply { moveTo(bkR - bkLen, bkR); lineTo(bkR, bkR); lineTo(bkR, bkR - bkLen) }, Color(0xFF6EE7B7))

        // Drop shadow + Crisp white A4 OMR card
        val sheetL = w * 0.26f
        val sheetT = h * 0.19f
        val sheetW = w * 0.48f
        val sheetH = h * 0.61f
        drawRoundRect(
            color = Color(0xFF041510).copy(alpha = 0.36f),
            topLeft = Offset(sheetL + w * 0.02f, sheetT + h * 0.025f),
            size = Size(sheetW, sheetH),
            cornerRadius = CornerRadius(w * 0.06f, h * 0.06f)
        )
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(sheetL, sheetT),
            size = Size(sheetW, sheetH),
            cornerRadius = CornerRadius(w * 0.06f, h * 0.06f)
        )

        // Royal Blue header bar inside sheet
        drawRoundRect(
            color = Color(0xFF1557A0),
            topLeft = Offset(sheetL + sheetW * 0.12f, sheetT + sheetH * 0.10f),
            size = Size(sheetW * 0.76f, sheetH * 0.11f),
            cornerRadius = CornerRadius(w * 0.02f, h * 0.02f)
        )

        // 3x3 OMR Bubble Grid
        val dotR = w * 0.039f
        for (r in 0 until 3) {
            for (c in 0 until 3) {
                val cx = sheetL + sheetW * (0.24f + c * 0.26f)
                val cy = sheetT + sheetH * (0.37f + r * 0.20f)
                val isMarked = (r == 0 && c == 2) || (r == 1 && c == 1) || (r == 2 && c == 0)
                if (isMarked) {
                    val markColor = if (r == 1) Color(0xFF16A34A) else Color(0xFF1557A0)
                    drawCircle(color = markColor, radius = dotR * 1.12f, center = Offset(cx, cy))
                } else {
                    drawCircle(
                        color = Color(0xFFCBD5E1),
                        radius = dotR,
                        center = Offset(cx, cy),
                        style = Stroke(width = w * 0.022f)
                    )
                }
            }
        }

        // Glowing Laser Scan Halo + Crisp Beam
        drawRect(
            color = Color(0xFF4ADE80).copy(alpha = 0.28f),
            topLeft = Offset(w * 0.16f, h * 0.455f),
            size = Size(w * 0.68f, h * 0.08f)
        )
        drawLine(
            color = Color(0xFF22C55E),
            start = Offset(w * 0.14f, h * 0.495f),
            end = Offset(w * 0.86f, h * 0.495f),
            strokeWidth = w * 0.032f,
            cap = StrokeCap.Round
        )

        // Bottom-right Verified Check Badge
        val badgeCenter = Offset(w * 0.72f, h * 0.74f)
        drawCircle(color = Color.White, radius = w * 0.118f, center = badgeCenter)
        drawCircle(color = Color(0xFF16A34A), radius = w * 0.095f, center = badgeCenter)
        val checkPath = Path().apply {
            moveTo(badgeCenter.x - w * 0.045f, badgeCenter.y + h * 0.002f)
            lineTo(badgeCenter.x - w * 0.012f, badgeCenter.y + h * 0.036f)
            lineTo(badgeCenter.x + w * 0.050f, badgeCenter.y - h * 0.032f)
        }
        drawPath(
            path = checkPath,
            color = Color.White,
            style = Stroke(width = w * 0.028f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun CoachingAvatar(
    workspace: WorkspaceEntity?,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val logoBmp by produceState<Bitmap?>(initialValue = null, key1 = workspace?.logoPath) {
        value = workspace?.logoPath?.takeIf { it.isNotBlank() }?.let { path ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val f = File(path)
                    if (f.exists()) {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(f.absolutePath, bounds)
                        var sample = 1
                        val rawMax = maxOf(bounds.outWidth, bounds.outHeight)
                        while (rawMax > 0 && rawMax / (sample * 2) >= 256) sample *= 2
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                        BitmapFactory.decodeFile(f.absolutePath, opts)?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                    } else null
                }.getOrNull()
            }
        }
    }

    val currentLogo = logoBmp?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
    if (currentLogo != null) {
        Image(
            bitmap = currentLogo.asImageBitmap(),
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
    val scale = remember { Animatable(0.86f) }
    val alpha = remember { Animatable(0f) }
    val infiniteTransition = rememberInfiniteTransition(label = "splashScan")
    val scanSweep by infiniteTransition.animateFloat(
        initialValue = 0.18f,
        targetValue = 0.82f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scanSweep"
    )

    LaunchedEffect(Unit) {
        alpha.animateTo(1f, animationSpec = tween(380, easing = FastOutSlowInEasing))
        scale.animateTo(1f, animationSpec = tween(460, easing = FastOutSlowInEasing))
        delay(1500L)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF07211A),
                        Color(0xFF0D382C),
                        Color(0xFF114A6B),
                        Color(0xFF1557A0)
                    )
                )
            )
            .clickable { onFinished() }
            .systemBarsPadding()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        // Subtle ambient radial glow layers for depth
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF22C55E).copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.36f),
                    radius = size.width * 0.58f
                ),
                radius = size.width * 0.58f,
                center = Offset(size.width * 0.5f, size.height * 0.36f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF38BDF8).copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(size.width * 0.82f, size.height * 0.78f),
                    radius = size.width * 0.50f
                ),
                radius = size.width * 0.50f,
                center = Offset(size.width * 0.82f, size.height * 0.78f)
            )
        }

        // Top Clean Status Pill
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp)
                .alpha(alpha.value),
            shape = RoundedCornerShape(50),
            color = Color.White.copy(alpha = 0.10f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = Color(0xFF86EFAC),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "100% OFFLINE • FREE FOREVER",
                    color = Color(0xFFDCFCE7),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                )
            }
        }

        // Center Brand Showcase with Animated Scanner Halo
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = 44.dp)
                .scale(scale.value)
                .alpha(alpha.value),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = Color.White.copy(alpha = 0.08f),
                border = BorderStroke(1.5.dp, Color(0xFF6EE7B7).copy(alpha = 0.35f)),
                modifier = Modifier.size(144.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    ScanScoreBrandLogo(size = 110.dp)
                    // Subtle live scanning laser line sweeping across the logo
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val y = size.height * scanSweep
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color(0xFF4ADE80).copy(alpha = 0.38f),
                                    Color.Transparent
                                )
                            ),
                            topLeft = Offset(size.width * 0.08f, y - 5f),
                            size = Size(size.width * 0.84f, 10f)
                        )
                        drawLine(
                            color = Color(0xFF86EFAC).copy(alpha = 0.85f),
                            start = Offset(size.width * 0.12f, y),
                            end = Offset(size.width * 0.88f, y),
                            strokeWidth = 2.5f,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color.White)) { append("ScanScore ") }
                    withStyle(SpanStyle(color = Color(0xFF4ADE80))) { append("Free") }
                },
                fontSize = 33.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "High-Accuracy Offline OMR Evaluation",
                color = Color(0xFFE0F2FE),
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))

            // Compact Feature Chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SplashChip("50–200 Q")
                SplashChip("Strict Multi-Mark")
                SplashChip("PDF Reports")
            }

            if (workspace?.isOrganisation == true && workspace.name.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.13f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CoachingAvatar(workspace = workspace, size = 24.dp)
                        Text(
                            text = workspace.name,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Sleek Developer Credit Card anchored cleanly above system navigation bar
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .alpha(alpha.value),
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF061B16).copy(alpha = 0.56f),
            border = BorderStroke(1.dp, Color(0xFF6EE7B7).copy(alpha = 0.25f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DeveloperAvatar(
                    size = 40.dp,
                    ringColor = Color(0xFF4ADE80).copy(alpha = 0.75f)
                )
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Developed by ${DeveloperInfo.NAME}",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                color = Color(0xFF86EFAC),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Email,
                            contentDescription = null,
                            tint = Color(0xFF7DD3FC),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = DeveloperInfo.EMAIL,
                            color = Color(0xFFBAE6FD),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SplashChip(label: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color(0xFF0A2A22).copy(alpha = 0.55f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
    ) {
        Text(
            text = label,
            color = Color(0xFFECFDF5),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun DeveloperCreditCard(modifier: Modifier = Modifier) {
    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    ScanCard(
        modifier = modifier,
        containerColor = colorScheme.surface,
        borderColor = colorScheme.outline
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DeveloperAvatar(
                size = 44.dp,
                ringColor = colorScheme.primary
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Developer: ${DeveloperInfo.NAME}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = palette.passFg,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = DeveloperInfo.EMAIL,
                    fontSize = 11.5.sp,
                    color = colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            StatusPill("v${BuildConfig.VERSION_NAME}", colorScheme.surfaceVariant, colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun WhatsAppBadgeIcon(size: Dp = 46.dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF25D366), Color(0xFF128C7E))
                )
            )
            .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.62f)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w * 0.51f
            val cy = h * 0.48f
            val r = w * 0.38f

            val bubblePath = Path().apply {
                arcTo(
                    rect = Rect(cx - r, cy - r, cx + r, cy + r),
                    startAngleDegrees = 145f,
                    sweepAngleDegrees = 330f,
                    forceMoveTo = true
                )
                lineTo(cx - r * 1.02f, cy + r * 0.98f)
                close()
            }
            drawPath(
                path = bubblePath,
                color = Color.White,
                style = Stroke(
                    width = w * 0.095f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            val phonePath = Path().apply {
                moveTo(cx - r * 0.30f, cy - r * 0.38f)
                lineTo(cx - r * 0.38f, cy - r * 0.14f)
                cubicTo(
                    cx - r * 0.34f, cy + r * 0.14f,
                    cx - r * 0.14f, cy + r * 0.34f,
                    cx + r * 0.14f, cy + r * 0.38f
                )
                lineTo(cx + r * 0.38f, cy + r * 0.30f)
            }
            drawPath(
                path = phonePath,
                color = Color.White,
                style = Stroke(
                    width = w * 0.115f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

@Composable
fun WhatsAppChannelCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val openChannel = {
        val opened = ShareAndExportHelper.openWhatsAppChannel(
            context = context,
            channelCode = DeveloperInfo.WHATSAPP_CHANNEL_CODE,
            fallbackWebUrl = DeveloperInfo.WHATSAPP_CHANNEL_URL
        )
        if (!opened) {
            ShareAndExportHelper.copyTextToClipboard(
                context = context,
                label = "WhatsApp Channel",
                text = DeveloperInfo.WHATSAPP_CHANNEL_SHARE_URL,
                toastMessage = "Link copied — paste in WhatsApp to join"
            )
        }
    }

    val palette = ScanTheme.colors
    Surface(
        onClick = openChannel,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, palette.waBorder),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(palette.waBgStart, palette.waBgEnd)
                    )
                )
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WhatsAppBadgeIcon(size = 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Official WhatsApp Channel",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = palette.waTitle
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "App updates, OMR tips & instant support",
                        fontSize = 12.sp,
                        color = palette.waSubtitle,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = openChannel,
                    shape = RoundedCornerShape(50),
                    color = palette.waJoinBg
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Join",
                            color = palette.waJoinFg,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = palette.waJoinFg,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = {
                        ShareAndExportHelper.openUrlInBrowser(
                            context = context,
                            url = DeveloperInfo.WHATSAPP_CHANNEL_URL
                        )
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = palette.waChipBg,
                    border = BorderStroke(1.dp, palette.waChipBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = palette.waChipFg,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Open in Browser",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.waChipFg
                        )
                    }
                }
                Surface(
                    onClick = {
                        ShareAndExportHelper.copyTextToClipboard(
                            context = context,
                            label = "WhatsApp Channel Link",
                            text = DeveloperInfo.WHATSAPP_CHANNEL_SHARE_URL,
                            toastMessage = "Channel link copied! Paste in WhatsApp if needed"
                        )
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = palette.waChipBg,
                    border = BorderStroke(1.dp, palette.waChipBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = palette.waChipFg,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Copy Link",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.waChipFg
                        )
                    }
                }
            }
        }
    }
}
