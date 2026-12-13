package com.freeomr.scanscore.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.freeomr.scanscore.data.local.ExamEntity
import com.freeomr.scanscore.data.local.ScanResultEntity
import com.freeomr.scanscore.domain.model.NormalizedPoint
import com.freeomr.scanscore.domain.model.OmrReadResult
import com.freeomr.scanscore.domain.omr.GradingEngine
import com.freeomr.scanscore.domain.omr.OmrVisionEngine
import com.freeomr.scanscore.ui.components.StatusPill
import com.freeomr.scanscore.ui.theme.ScanColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun ScannerScreen(
    examEntity: ExamEntity,
    isKeyScanMode: Boolean = false,
    onBack: () -> Unit,
    onSaveScan: suspend (OmrReadResult) -> ScanResultEntity?,
    onKeyScanned: (Map<Int, Int>) -> Unit = {},
    onOpenScanResult: (Long) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val exam = remember(examEntity) { examEntity.toDomain() }
    val spec = remember(exam) { exam.toTemplateSpec() }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var torchEnabled by remember { mutableStateOf(false) }
    var autoCaptureEnabled by remember { mutableStateOf(!isKeyScanMode) }
    var isProcessingCapture by remember { mutableStateOf(false) }
    var statusTip by remember {
        mutableStateOf("Align all 4 black corner squares inside camera view")
    }
    var detectedCorners by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var latestScan by remember { mutableStateOf<ScanResultEntity?>(null) }
    val recentScans = remember { mutableStateListOf<ScanResultEntity>() }
    var lastAutoCaptureMs by remember { mutableLongStateOf(0L) }
    var stableCornerStreak by remember { mutableStateOf(0) }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val isAnalyzing = remember { AtomicBoolean(false) }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
        }
    }

    suspend fun processBitmapAndSave(bitmap: Bitmap) {
        isProcessingCapture = true
        try {
            val outcome = withContext(Dispatchers.Default) {
                val w = bitmap.width
                val h = bitmap.height
                val pixels = IntArray(w * h)
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                OmrVisionEngine.analyze(pixels, w, h, spec, produceWarpedImage = true)
            }
            if (!outcome.success) {
                statusTip = outcome.errorMessage ?: "Could not detect all 4 corner markers"
                return
            }
            if (isKeyScanMode) {
                val keyMap = outcome.questionReads
                    .mapNotNull { r -> r.selectedOption?.let { opt -> r.questionNumber to opt } }
                    .toMap()
                onKeyScanned(keyMap)
                statusTip = "Detected ${keyMap.size} answers for Key Sheet!"
                onBack()
                return
            }

            val saved = onSaveScan(outcome)
            if (saved != null) {
                latestScan = saved
                recentScans.add(0, saved)
                statusTip = "Saved • Place next sheet"
            }
        } finally {
            isProcessingCapture = false
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { loadOrientedBitmapFromUri(context, uri) }
                if (bmp != null) {
                    processBitmapAndSave(bmp)
                    bmp.recycle()
                } else {
                    statusTip = "Unable to decode selected image"
                }
            }
        }
    }

    fun triggerShutterCapture() {
        val capture = imageCaptureRef ?: return
        if (isProcessingCapture) return
        isProcessingCapture = true
        capture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    scope.launch {
                        try {
                            val bmp = withContext(Dispatchers.Default) { imageProxyToRotatedBitmap(image) }
                            if (bmp != null) {
                                processBitmapAndSave(bmp)
                                bmp.recycle()
                            } else {
                                statusTip = "Capture failed, try again"
                            }
                        } finally {
                            image.close()
                            isProcessingCapture = false
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    isProcessingCapture = false
                    statusTip = "Capture error: ${exception.message}"
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (hasCameraPermission) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener({
                        val cameraProvider = cameraProviderFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val capture = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                            .build()
                        imageCaptureRef = capture

                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()

                        analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                            if (!isAnalyzing.compareAndSet(false, true)) {
                                imageProxy.close()
                                return@setAnalyzer
                            }
                            try {
                                val bmp = imageProxyToRotatedBitmap(imageProxy)
                                if (bmp != null) {
                                    val w = bmp.width
                                    val h = bmp.height
                                    val pixels = IntArray(w * h)
                                    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
                                    bmp.recycle()

                                    val quickResult = OmrVisionEngine.analyze(
                                        pixels = pixels,
                                        width = w,
                                        height = h,
                                        spec = spec,
                                        produceWarpedImage = false
                                    )
                                    ContextCompat.getMainExecutor(ctx).execute {
                                        if (quickResult.success) {
                                            detectedCorners = quickResult.detectedCornersNormalized
                                            stableCornerStreak++
                                            val now = System.currentTimeMillis()
                                            if (autoCaptureEnabled &&
                                                !isProcessingCapture &&
                                                stableCornerStreak >= 3 &&
                                                (now - lastAutoCaptureMs) > 2200L
                                            ) {
                                                lastAutoCaptureMs = now
                                                stableCornerStreak = 0
                                                triggerShutterCapture()
                                            }
                                        } else {
                                            detectedCorners = emptyList()
                                            stableCornerStreak = 0
                                        }
                                    }
                                }
                            } finally {
                                imageProxy.close()
                                isAnalyzing.set(false)
                            }
                        }

                        runCatching {
                            cameraProvider.unbindAll()
                            val cam = cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                capture,
                                analysis
                            )
                            cameraRef = cam
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                }
            )
        } else {
            // Permission not granted fallback with gallery import option
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    "Camera permission is required to scan OMR sheets live.",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    colors = ButtonDefaults.buttonColors(containerColor = ScanColors.PassGreen)
                ) {
                    Text("Grant Camera Permission")
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { galleryLauncher.launch("image/*") },
                    colors = ButtonDefaults.buttonColors(containerColor = ScanColors.EmeraldPrimary)
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Import OMR Image from Gallery")
                }
            }
        }

        // Live Green Quad + Corner Overlay (mirrors scan.webp)
        if (detectedCorners.size == 4) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pts = detectedCorners.map { Offset(it.x * size.width, it.y * size.height) }
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    lineTo(pts[1].x, pts[1].y)
                    lineTo(pts[2].x, pts[2].y)
                    lineTo(pts[3].x, pts[3].y)
                    close()
                }
                drawPath(path, color = Color(0xFF22C55E), style = Stroke(width = 6f))
                pts.forEach { pt ->
                    drawCircle(color = Color(0xFF22C55E), radius = 16f, center = pt)
                    drawCircle(color = Color.White, radius = 7f, center = pt)
                }
            }
        }

        // Top HUD + Floating Live Result Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isKeyScanMode) "Scan Filled Answer Key" else exam.title,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isKeyScanMode) "Capture teacher's filled OMR key sheet" else "${recentScans.size} saved",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 12.5.sp
                    )
                }
                IconButton(
                    onClick = {
                        torchEnabled = !torchEnabled
                        cameraRef?.cameraControl?.enableTorch(torchEnabled)
                    }
                ) {
                    Icon(
                        if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        contentDescription = "Flash",
                        tint = if (torchEnabled) Color(0xFFFACC15) else Color.White
                    )
                }
                Surface(
                    onClick = onBack,
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.18f)
                ) {
                    Text(
                        text = "Finish",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }

            // Floating Live Result Banner (exact scan.webp style!)
            latestScan?.let { saved ->
                Surface(
                    onClick = { onOpenScanResult(saved.id) },
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xE6101B16),
                    border = BorderStroke(1.5.dp, Color(0xFF22C55E))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF22C55E))
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Roll: ${saved.rollNumber} • ${saved.studentNameSnapshot}",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            StatusPill("SET ${saved.detectedSetCode}", ScanColors.SetPurple, Color.White)
                            Spacer(Modifier.width(6.dp))
                            Text("SAVED", color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            IconButton(onClick = { latestScan = null }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Rounded.Close, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = GradingEngine.formatScore(saved.totalScore),
                                    color = Color(0xFF22C55E),
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = " / ${GradingEngine.formatScore(saved.maxScore)}",
                                    color = Color.White.copy(alpha = 0.8f),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatusPill("✓ ${saved.correctCount}", Color(0xFF166534), Color(0xFFBBF7D0))
                                StatusPill("✕ ${saved.wrongCount}", Color(0xFF7F1D1D), Color(0xFFFECACA))
                            }
                        }
                    }
                }
            } ?: Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xAA000000),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text(
                    text = statusTip,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }

        // Bottom Recent Feed + Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (recentScans.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(recentScans.take(5), key = { it.id }) { item ->
                        Surface(
                            onClick = { onOpenScanResult(item.id) },
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xCC111815)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF4ADE80), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.studentNameSnapshot, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("Roll ${item.rollNumber}", color = Color.White.copy(alpha = 0.7f), fontSize = 11.5.sp)
                                        StatusPill("Set ${item.detectedSetCode}", ScanColors.SetPurple, Color.White)
                                    }
                                }
                                Text(
                                    "${GradingEngine.formatScore(item.totalScore)}/${GradingEngine.formatScore(item.maxScore)}",
                                    color = Color(0xFF4ADE80),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.6f))
                            }
                        }
                    }
                }
            }

            // Bottom Control Row: Auto Switch, Big Shutter Button, Import Gallery Photo
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Switch(
                        checked = autoCaptureEnabled,
                        onCheckedChange = { autoCaptureEnabled = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = ScanColors.PassGreen)
                    )
                    Text("Auto", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                Surface(
                    onClick = { triggerShutterCapture() },
                    shape = CircleShape,
                    color = Color.White,
                    border = BorderStroke(5.dp, ScanColors.EmeraldPrimary),
                    modifier = Modifier.size(74.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isProcessingCapture) {
                            CircularProgressIndicator(
                                color = ScanColors.EmeraldPrimary,
                                modifier = Modifier.size(30.dp),
                                strokeWidth = 3.dp
                            )
                        } else {
                            Icon(
                                Icons.Rounded.CameraAlt,
                                contentDescription = "Capture OMR",
                                tint = ScanColors.EmeraldPrimary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { galleryLauncher.launch("image/*") }
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Import Photo", tint = Color.White)
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text("Gallery", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun imageProxyToRotatedBitmap(imageProxy: ImageProxy): Bitmap? {
    val bmp = runCatching { imageProxy.toBitmap() }.getOrNull() ?: return null
    val rot = imageProxy.imageInfo.rotationDegrees
    if (rot == 0) return bmp
    val matrix = Matrix().apply { postRotate(rot.toFloat()) }
    val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
    if (rotated != bmp) bmp.recycle()
    return rotated
}

private fun loadOrientedBitmapFromUri(context: Context, uri: Uri): Bitmap? {
    return runCatching {
        val orientation = context.contentResolver.openInputStream(uri)?.use { input ->
            ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val raw = context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input)
        } ?: return null

        val angle = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (angle == 0f) return raw
        val matrix = Matrix().apply { postRotate(angle) }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (rotated != raw) raw.recycle()
        rotated
    }.getOrNull()
}
