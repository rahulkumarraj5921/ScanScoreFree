package com.freeomr.scanscore.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import java.util.concurrent.TimeUnit
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun ScannerScreen(
    examEntity: ExamEntity,
    isKeyScanMode: Boolean = false,
    pendingDraft: ScanResultEntity? = null,
    savedExamCount: Int = 0,
    onBack: () -> Unit,
    onPreparePreviewScan: suspend (OmrReadResult) -> ScanResultEntity?,
    onSaveBatchScan: suspend (OmrReadResult) -> ScanResultEntity?,
    onCommitPendingScan: suspend () -> ScanResultEntity?,
    onDiscardPendingScan: () -> Unit,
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
    var batchModeEnabled by remember { mutableStateOf(false) }
    var soundEnabled by remember { mutableStateOf(true) }
    var isProcessingCapture by remember { mutableStateOf(false) }
    val isHalfSheet = spec.questionCount <= 50
    var statusTip by remember {
        mutableStateOf(
            if (isHalfSheet) "Align cut 50Q half-sheet — show all 4 corner marks"
            else "Align sheet — show all 4 corner marks"
        )
    }
    var detectedCorners by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var batchBannerScan by remember { mutableStateOf<ScanResultEntity?>(null) }
    val recentScans = remember { mutableStateListOf<ScanResultEntity>() }
    var lastAutoCaptureMs by remember { mutableLongStateOf(0L) }
    var stableCornerStreak by remember { mutableIntStateOf(0) }
    var scanProblemDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var lastScanWasFromGallery by remember { mutableStateOf(false) }

    val currentPendingDraft by rememberUpdatedState(pendingDraft)
    val currentAutoEnabled by rememberUpdatedState(autoCaptureEnabled)
    val currentProcessing by rememberUpdatedState(isProcessingCapture)
    val currentScanProblemDialog by rememberUpdatedState(scanProblemDialog)

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    val cameraProviderRef = remember { AtomicReference<ProcessCameraProvider?>(null) }
    val imageAnalysisRef = remember { AtomicReference<ImageAnalysis?>(null) }
    val isDisposed = remember { AtomicBoolean(false) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val guardedAnalysisExecutor = remember {
        Executor { runnable ->
            if (!isDisposed.get() && !analysisExecutor.isShutdown) {
                runCatching { analysisExecutor.execute(runnable) }
            }
        }
    }
    val isAnalyzing = remember { AtomicBoolean(false) }
    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75) }.getOrNull()
    }

    fun playConfirmationBeep() {
        if (soundEnabled && !isDisposed.get()) {
            runCatching { toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 120) }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            isDisposed.set(true)
            runCatching { imageAnalysisRef.getAndSet(null)?.clearAnalyzer() }
            runCatching { cameraProviderRef.getAndSet(null)?.unbindAll() }
            cameraRef = null
            imageCaptureRef = null
            runCatching { analysisExecutor.shutdownNow() }
            runCatching { toneGenerator?.release() }
        }
    }

    suspend fun processBitmapAndGrade(bitmap: Bitmap, showErrorDialog: Boolean) {
        isProcessingCapture = true
        try {
            val outcome = withContext(Dispatchers.Default) {
                try {
                    val scaled = scaleBitmapDown(bitmap, maxDim = 1600)
                    val w = scaled.width
                    val h = scaled.height
                    val pixels = IntArray(w * h)
                    scaled.getPixels(pixels, 0, w, 0, 0, w, h)
                    if (scaled != bitmap) scaled.recycle()
                    OmrVisionEngine.analyze(pixels, w, h, spec, produceWarpedImage = true)
                } catch (oom: OutOfMemoryError) {
                    System.gc()
                    OmrReadResult(
                        success = false,
                        errorMessage = "Device memory was low while decoding this image. Try picking a smaller photo or closing background apps."
                    )
                } catch (t: Throwable) {
                    OmrReadResult(
                        success = false,
                        errorMessage = "Could not process OMR image: ${t.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
            if (!outcome.success) {
                val msg = outcome.errorMessage ?: "Could not detect all 4 black corner marks"
                statusTip = msg
                if (showErrorDialog) {
                    scanProblemDialog = (if (lastScanWasFromGallery) "Gallery Scan Issue" else "Capture Scan Issue") to msg
                }
                return
            }
            playConfirmationBeep()
            if (isKeyScanMode) {
                val keyMap = outcome.questionReads
                    .mapNotNull { r -> r.selectedOption?.let { opt -> r.questionNumber to opt } }
                    .toMap()
                onKeyScanned(keyMap)
                statusTip = "Detected ${keyMap.size} answers for Key Sheet!"
                onBack()
                return
            }

            if (batchModeEnabled) {
                val saved = onSaveBatchScan(outcome)
                if (saved != null) {
                    batchBannerScan = saved
                    recentScans.add(0, saved)
                    if (recentScans.size > 15) {
                        recentScans.removeAt(recentScans.lastIndex)
                    }
                    statusTip = "Saved • Place next sheet"
                } else {
                    scanProblemDialog = "Save Issue" to "Could not save scanned sheet to the database. Please try again."
                }
            } else {
                // Default ScanScore flow: show Preview-first popup before committing to DB
                onPreparePreviewScan(outcome)
                statusTip = "Review score, then tap Preview or Next"
            }
        } catch (t: Throwable) {
            val msg = t.localizedMessage ?: "Unexpected error while evaluating sheet"
            statusTip = msg
            if (showErrorDialog) {
                scanProblemDialog = "Scan Error" to msg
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
                lastScanWasFromGallery = true
                isProcessingCapture = true
                val (bmp, decodeError) = withContext(Dispatchers.IO) {
                    loadOrientedBitmapWithError(context, uri, maxDim = 1600)
                }
                if (bmp != null) {
                    try {
                        processBitmapAndGrade(bmp, showErrorDialog = true)
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                } else {
                    isProcessingCapture = false
                    val err = decodeError ?: "Unable to read the selected image file. Pick a clear JPG/PNG photo of the OMR sheet."
                    statusTip = err
                    scanProblemDialog = "Cannot Open Gallery Image" to err
                }
            }
        }
    }

    fun triggerShutterCapture(fromAutoLock: Boolean = false) {
        val capture = imageCaptureRef ?: return
        if (isDisposed.get() || isProcessingCapture || pendingDraft != null || scanProblemDialog != null) return
        lastScanWasFromGallery = false
        isProcessingCapture = true
        runCatching {
            capture.takePicture(
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        if (isDisposed.get() || !scope.isActive) {
                            runCatching { image.close() }
                            isProcessingCapture = false
                            return
                        }
                        scope.launch {
                            var bmp: Bitmap? = null
                            try {
                                bmp = withContext(Dispatchers.Default + NonCancellable) {
                                    try {
                                        imageProxyToRotatedBitmap(image, maxDim = 1600)
                                    } finally {
                                        runCatching { image.close() }
                                    }
                                }
                                if (!isDisposed.get() && bmp != null) {
                                    processBitmapAndGrade(bmp, showErrorDialog = !fromAutoLock)
                                } else if (!isDisposed.get()) {
                                    statusTip = "Capture failed, try again"
                                    if (!fromAutoLock) {
                                        scanProblemDialog = "Camera Capture Failed" to "Could not decode the camera frame cleanly. Hold the phone steady in good light and try again."
                                    }
                                }
                            } catch (t: Throwable) {
                                if (!isDisposed.get() && !fromAutoLock) {
                                    val msg = t.localizedMessage ?: "Low memory or camera frame error. Try again."
                                    statusTip = msg
                                    scanProblemDialog = "Camera Capture Error" to msg
                                }
                            } finally {
                                runCatching { image.close() }
                                val recycledTarget = bmp
                                if (recycledTarget != null && !recycledTarget.isRecycled) {
                                    recycledTarget.recycle()
                                }
                                isProcessingCapture = false
                            }
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        isProcessingCapture = false
                        if (!isDisposed.get()) {
                            val err = "Capture error: ${exception.message ?: "Camera busy"}"
                            statusTip = err
                            if (!fromAutoLock) {
                                scanProblemDialog = "Camera Error" to err
                            }
                        }
                    }
                }
            )
        }.onFailure { err ->
            isProcessingCapture = false
            if (!isDisposed.get() && !fromAutoLock) {
                scanProblemDialog = "Camera Unavailable" to (err.localizedMessage ?: "Could not capture photo.")
            }
        }
    }

    val laserTransition = rememberInfiniteTransition(label = "scannerLaser")
    val laserProgress by laserTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laserSweep"
    )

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
                        setOnTouchListener { view, event ->
                            if (event.action == MotionEvent.ACTION_UP && view.width > 0 && view.height > 0) {
                                runCatching {
                                    val pt = meteringPointFactory.createPoint(event.x, event.y)
                                    val action = FocusMeteringAction.Builder(pt, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                                        .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                        .build()
                                    cameraRef?.cameraControl?.startFocusAndMetering(action)
                                }
                                view.performClick()
                            }
                            true
                        }
                    }
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener({
                        if (isDisposed.get()) return@addListener
                        val cameraProvider = runCatching { cameraProviderFuture.get() }.getOrNull() ?: return@addListener
                        cameraProviderRef.set(cameraProvider)
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val captureSelector = ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .setResolutionStrategy(
                                ResolutionStrategy(android.util.Size(1600, 1200), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                            )
                            .build()
                        val capture = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                            .setResolutionSelector(captureSelector)
                            .build()
                        imageCaptureRef = capture

                        val analysisSelector = ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .setResolutionStrategy(
                                ResolutionStrategy(android.util.Size(960, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                            )
                            .build()
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setResolutionSelector(analysisSelector)
                            .build()
                        imageAnalysisRef.set(analysis)

                        analysis.setAnalyzer(guardedAnalysisExecutor) { imageProxy ->
                            if (isDisposed.get() || currentPendingDraft != null || currentProcessing || currentScanProblemDialog != null) {
                                imageProxy.close()
                                return@setAnalyzer
                            }
                            if (!isAnalyzing.compareAndSet(false, true)) {
                                imageProxy.close()
                                return@setAnalyzer
                            }
                            try {
                                val bmp = imageProxyToRotatedBitmap(imageProxy, maxDim = 640)
                                if (bmp != null && !isDisposed.get()) {
                                    val w = bmp.width
                                    val h = bmp.height
                                    val pixels = IntArray(w * h)
                                    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
                                    bmp.recycle()

                                    val corners = OmrVisionEngine.detectCornersOnly(
                                        pixels = pixels,
                                        width = w,
                                        height = h,
                                        expectedHalfSheet = isHalfSheet
                                    )
                                    ContextCompat.getMainExecutor(ctx).execute {
                                        if (isDisposed.get()) return@execute
                                        if (corners.size == 4) {
                                            detectedCorners = corners
                                            stableCornerStreak++
                                            val now = System.currentTimeMillis()
                                            if (currentAutoEnabled &&
                                                currentPendingDraft == null &&
                                                !currentProcessing &&
                                                currentScanProblemDialog == null &&
                                                stableCornerStreak >= 2 &&
                                                (now - lastAutoCaptureMs) > 1650L
                                            ) {
                                                lastAutoCaptureMs = now
                                                stableCornerStreak = 0
                                                triggerShutterCapture(fromAutoLock = true)
                                            }
                                        } else {
                                            detectedCorners = emptyList()
                                            stableCornerStreak = 0
                                        }
                                    }
                                } else if (bmp != null && !bmp.isRecycled) {
                                    bmp.recycle()
                                }
                            } catch (_: Throwable) {
                                // Ignore transient frame decode / OOM glitches on live analyzer
                            } finally {
                                runCatching { imageProxy.close() }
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
                            // Initial center continuous AF trigger for fast paper lock
                            if (previewView.width > 0 && previewView.height > 0) {
                                runCatching {
                                    val centerPt = previewView.meteringPointFactory.createPoint(
                                        previewView.width * 0.5f,
                                        previewView.height * 0.5f
                                    )
                                    cam.cameraControl.startFocusAndMetering(
                                        FocusMeteringAction.Builder(centerPt, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE).build()
                                    )
                                }
                            }
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                }
            )
        } else {
            // Permission fallback with instant Gallery import
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    "Camera permission is required for live OMR scanning.",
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

        // Live Green Quad + Corner Lock Dots
        if (detectedCorners.size == 4 && pendingDraft == null) {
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
                    drawCircle(color = Color(0xFF22C55E), radius = 15f, center = pt)
                    drawCircle(color = Color.White, radius = 6.5f, center = pt)
                }
            }
        }

        // ScanScore-Style Registration Target Guide Box with Glowing Laser Sweep
        if (hasCameraPermission && pendingDraft == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = if (isHalfSheet) 18.dp else 28.dp)
                    .padding(bottom = 52.dp)
                    .fillMaxWidth(if (isHalfSheet) 0.92f else 0.84f)
                    .aspectRatio(if (isHalfSheet) 595f / 421f else 595f / 842f)
            ) {
                val locked = detectedCorners.size == 4
                val guideColor = if (locked) Color(0xFF22C55E) else Color.White.copy(alpha = 0.85f)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val arm = size.width * 0.12f
                    val st = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    // 4 Corner L-brackets
                    drawPath(Path().apply { moveTo(0f, arm); lineTo(0f, 0f); lineTo(arm, 0f) }, guideColor, style = st)
                    drawPath(Path().apply { moveTo(size.width - arm, 0f); lineTo(size.width, 0f); lineTo(size.width, arm) }, guideColor, style = st)
                    drawPath(Path().apply { moveTo(0f, size.height - arm); lineTo(0f, size.height); lineTo(arm, size.height) }, guideColor, style = st)
                    drawPath(Path().apply { moveTo(size.width - arm, size.height); lineTo(size.width, size.height); lineTo(size.width, size.height - arm) }, guideColor, style = st)

                    // Timing tick marks matching the A4 sheet perimeter
                    val tickCol = guideColor.copy(alpha = 0.45f)
                    val hStep = size.width / 12f
                    for (i in 2..9) {
                        val tx = i * hStep
                        drawRect(tickCol, topLeft = Offset(tx, 4f), size = Size(hStep * 0.42f, 6f))
                        drawRect(tickCol, topLeft = Offset(tx, size.height - 10f), size = Size(hStep * 0.42f, 6f))
                    }
                    val vStep = size.height / 18f
                    for (i in 2..15) {
                        val ty = i * vStep
                        drawRect(tickCol, topLeft = Offset(4f, ty), size = Size(6f, vStep * 0.42f))
                        drawRect(tickCol, topLeft = Offset(size.width - 10f, ty), size = Size(6f, vStep * 0.42f))
                    }

                    // Active laser sweep beam
                    val ly = size.height * laserProgress
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, Color(0xFF22C55E).copy(alpha = 0.25f), Color.Transparent)
                        ),
                        topLeft = Offset(size.width * 0.04f, ly - 5f),
                        size = Size(size.width * 0.92f, 10f)
                    )
                    drawLine(
                        color = Color(0xFF22C55E).copy(alpha = 0.85f),
                        start = Offset(size.width * 0.04f, ly),
                        end = Offset(size.width * 0.96f, ly),
                        strokeWidth = 2.5f
                    )
                }

                // Bottom-inside guide hint pill matching reference UI
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp, start = 12.dp, end = 12.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = if (locked) Color(0xCC14532D) else Color(0xB3000000)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            if (locked) Icons.Rounded.CheckCircle else Icons.Rounded.CenterFocusStrong,
                            contentDescription = null,
                            tint = if (locked) Color(0xFF86EFAC) else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (locked) "4 corners locked! Capturing..." else statusTip,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Top HUD Bar (Back, Exam title, Batch, Gallery, Beep Sound, Flash, Finish)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    if (pendingDraft != null) onDiscardPendingScan()
                    onBack()
                }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isKeyScanMode) "Scan Filled Answer Key" else "Scan OMR Sheet",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isKeyScanMode) exam.title else "${exam.title} • $savedExamCount saved",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isKeyScanMode) {
                    IconButton(onClick = { batchModeEnabled = !batchModeEnabled }) {
                        Icon(
                            Icons.Rounded.Layers,
                            contentDescription = "Batch Mode",
                            tint = if (batchModeEnabled) Color(0xFF4ADE80) else Color.White
                        )
                    }
                }
                IconButton(onClick = { galleryLauncher.launch("image/*") }) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Import from Gallery", tint = Color.White)
                }
                IconButton(onClick = { soundEnabled = !soundEnabled }) {
                    Icon(
                        if (soundEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                        contentDescription = "Sound",
                        tint = Color.White
                    )
                }
                IconButton(onClick = {
                    torchEnabled = !torchEnabled
                    cameraRef?.cameraControl?.enableTorch(torchEnabled)
                }) {
                    Icon(
                        if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        contentDescription = "Flash",
                        tint = if (torchEnabled) Color(0xFFFACC15) else Color.White
                    )
                }
            }

            // Floating Batch Result Toast (when Batch Mode is ON)
            if (batchModeEnabled) {
                batchBannerScan?.let { saved ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xEB101B16),
                        border = BorderStroke(1.5.dp, Color(0xFF22C55E))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "SAVED • Roll ${saved.rollNumber} • Set ${saved.detectedSetCode}",
                                    color = Color(0xFF86EFAC),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "${GradingEngine.formatScore(saved.totalScore)} / ${GradingEngine.formatScore(saved.maxScore)}  (✓${saved.correctCount}  ✕${saved.wrongCount})",
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            TextButton(onClick = { onOpenScanResult(saved.id) }) {
                                Text("Preview", color = Color(0xFF93C5FD), fontWeight = FontWeight.Bold)
                            }
                            TextButton(onClick = { batchBannerScan = null }) {
                                Text("Next", color = Color(0xFF4ADE80), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Bottom Controls: Auto/Manual Pill + Capture Row + Recent Saved Strip
        if (pendingDraft == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (recentScans.isNotEmpty() && !isKeyScanMode) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        itemsIndexed(recentScans.take(3), key = { idx, item -> "${idx}_${item.id}" }) { _, item ->
                            Surface(
                                onClick = { onOpenScanResult(item.id) },
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xCC111815)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF4ADE80), modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Roll ${item.rollNumber} • Set ${item.detectedSetCode}",
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.5.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "${GradingEngine.formatScore(item.totalScore)}/${GradingEngine.formatScore(item.maxScore)}",
                                        color = Color(0xFF4ADE80),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp
                                    )
                                    Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.6f))
                                }
                            }
                        }
                    }
                }

                // Auto / Manual Mode Switcher Pill (matching original ScanScore)
                if (!isKeyScanMode) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xAA18181B),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                    ) {
                        Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(
                                onClick = { autoCaptureEnabled = true },
                                shape = RoundedCornerShape(50),
                                color = if (autoCaptureEnabled) Color.White else Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.AutoAwesome,
                                        null,
                                        tint = if (autoCaptureEnabled) Color.Black else Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        "Auto",
                                        color = if (autoCaptureEnabled) Color.Black else Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Surface(
                                onClick = { autoCaptureEnabled = false },
                                shape = RoundedCornerShape(50),
                                color = if (!autoCaptureEnabled) Color.White else Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.CameraAlt,
                                        null,
                                        tint = if (!autoCaptureEnabled) Color.Black else Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        "Manual",
                                        color = if (!autoCaptureEnabled) Color.Black else Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = if (autoCaptureEnabled) "The sheet is captured automatically once it lines up" else "Tap the shutter button or pick from Gallery",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.5.sp
                    )
                }

                // Bottom Bar: Batch toggle, Big Capture Shutter, Finish
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { if (!isKeyScanMode) batchModeEnabled = !batchModeEnabled }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Layers,
                            contentDescription = "Batch",
                            tint = if (batchModeEnabled) Color(0xFF4ADE80) else Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (batchModeEnabled) "Batch ON" else "Batch",
                            color = if (batchModeEnabled) Color(0xFF4ADE80) else Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Surface(
                        onClick = { triggerShutterCapture(fromAutoLock = false) },
                        shape = CircleShape,
                        color = Color.White,
                        border = BorderStroke(5.dp, ScanColors.EmeraldPrimary),
                        modifier = Modifier.size(68.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isProcessingCapture) {
                                CircularProgressIndicator(
                                    color = ScanColors.EmeraldPrimary,
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 3.dp
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.CameraAlt,
                                    contentDescription = "Capture OMR",
                                    tint = ScanColors.EmeraldPrimary,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onBack,
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "Finish",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // Simple Preview-Only Post-Scan Popup Card (Appears immediately for both Camera & Gallery scans!)
        AnimatedVisibility(
            visible = pendingDraft != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            pendingDraft?.let { draft ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x99000000))
                        .clickable(enabled = false) {}
                ) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(16.dp),
                        shape = RoundedCornerShape(24.dp),
                        color = Color(0xFF141C19),
                        border = BorderStroke(1.5.dp, Color(0xFF22C55E).copy(alpha = 0.7f))
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Top row: Not saved pill + Roll + Set + Discard X
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    "Not saved",
                                    Color(0xFF422006),
                                    Color(0xFFFCD34D),
                                    icon = Icons.Rounded.Schedule
                                )
                                Spacer(Modifier.width(8.dp))
                                StatusPill("Roll ${draft.rollNumber.ifBlank { "—" }}", Color(0xFF1E293B), Color(0xFFE2E8F0))
                                Spacer(Modifier.width(6.dp))
                                StatusPill("Set ${draft.detectedSetCode}", ScanColors.SetPurple, Color.White)
                                Spacer(Modifier.weight(1f))
                                IconButton(
                                    onClick = {
                                        onDiscardPendingScan()
                                        statusTip = "Discarded • Ready for next sheet"
                                    },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Discard", tint = Color.White.copy(alpha = 0.7f))
                                }
                            }

                            // Big Score & Stats Card
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = exam.title,
                                        color = Color.White.copy(alpha = 0.75f),
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        Text(
                                            text = GradingEngine.formatScore(draft.totalScore),
                                            color = if (draft.passed) Color(0xFF4ADE80) else Color(0xFFF87171),
                                            fontSize = 36.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Text(
                                            text = " / ${GradingEngine.formatScore(draft.maxScore)}",
                                            color = Color.White.copy(alpha = 0.75f),
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(bottom = 5.dp)
                                        )
                                    }
                                }
                                StatusPill(
                                    "${GradingEngine.formatScore(draft.percentage)}% • ${draft.letterGrade}",
                                    if (draft.passed) Color(0xFF14532D) else Color(0xFF7F1D1D),
                                    Color.White
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatusPill("✓ ${draft.correctCount} Correct", Color(0xFF14532D), Color(0xFFBBF7D0))
                                StatusPill("✕ ${draft.wrongCount} Wrong", Color(0xFF7F1D1D), Color(0xFFFECACA))
                                StatusPill("${draft.skippedCount} Skip", Color(0xFF1E293B), Color(0xFFCBD5E1))
                                if (draft.multiMarkedCount > 0) {
                                    StatusPill("${draft.multiMarkedCount} Multi", Color(0xFF451A03), Color(0xFFFDE68A))
                                }
                            }

                            // Two Prominent Action Buttons: Preview & Next (Save & Next) + Discard link
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onOpenScanResult(0L) },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.2.dp, Color(0xFF6EE7B7).copy(alpha = 0.65f))
                                ) {
                                    Icon(Icons.Rounded.Visibility, null, tint = Color(0xFF6EE7B7), modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Preview", color = Color(0xFF6EE7B7), fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val committed = onCommitPendingScan()
                                            if (committed != null) {
                                                recentScans.add(0, committed)
                                                statusTip = "Saved • Ready for next sheet"
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = ScanColors.PassGreen)
                                ) {
                                    Text("Next", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }

                            TextButton(
                                onClick = {
                                    onDiscardPendingScan()
                                    statusTip = "Discarded • Ready for next sheet"
                                },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, null, tint = Color(0xFFFCA5A5), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Discard sheet", color = Color(0xFFFCA5A5), fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            }
        }
        // Clear Gallery / Capture Problem Popup Dialog (shows exact issue & recovery action)
        scanProblemDialog?.let { (errTitle, errMsg) ->
            AlertDialog(
                onDismissRequest = { scanProblemDialog = null },
                icon = {
                    Icon(
                        Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = ScanColors.AmberWarn,
                        modifier = Modifier.size(34.dp)
                    )
                },
                title = { Text(errTitle, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(errMsg, fontSize = 14.sp, color = ScanColors.InkText)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ScanColors.SoftSurface,
                            border = BorderStroke(1.dp, ScanColors.BorderSage)
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("Quick Checklist (${spec.questionCount}Q Exam):", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = ScanColors.EmeraldPrimary)
                                if (isHalfSheet) {
                                    Text("• Print 2-per-A4 & cut along the dotted middle line first", fontSize = 11.5.sp, color = ScanColors.MutedText)
                                    Text("• All 4 solid black corner squares must be inside the photo", fontSize = 11.5.sp, color = ScanColors.MutedText)
                                } else {
                                    Text("• All 4 black corner squares must be uncropped & well lit", fontSize = 11.5.sp, color = ScanColors.MutedText)
                                    Text("• Confirm this exam (${spec.questionCount}Q) matches the printed sheet", fontSize = 11.5.sp, color = ScanColors.MutedText)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            scanProblemDialog = null
                            galleryLauncher.launch("image/*")
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ScanColors.EmeraldPrimary,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pick Another Photo", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { scanProblemDialog = null }) {
                        Text("Use Camera")
                    }
                }
            )
        }
    }
}

private fun scaleBitmapDown(bmp: Bitmap, maxDim: Int): Bitmap {
    val curMax = max(bmp.width, bmp.height)
    if (curMax <= maxDim) return bmp
    val scale = maxDim.toFloat() / curMax.toFloat()
    val nw = max(120, (bmp.width * scale).roundToInt())
    val nh = max(120, (bmp.height * scale).roundToInt())
    return Bitmap.createScaledBitmap(bmp, nw, nh, true)
}

private fun imageProxyToRotatedBitmap(imageProxy: ImageProxy, maxDim: Int): Bitmap? {
    return try {
        val rawBmp: Bitmap? = if (imageProxy.format == ImageFormat.JPEG && imageProxy.planes.isNotEmpty()) {
            val buffer = imageProxy.planes[0].buffer
            buffer.rewind()
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            var sampleSize = 1
            val rawMax = max(boundsOpts.outWidth, boundsOpts.outHeight)
            while (rawMax > 0 && rawMax / (sampleSize * 2) >= maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } else {
            imageProxy.toBitmap()
        }
        val bmp = rawBmp ?: return null
        val rot = imageProxy.imageInfo.rotationDegrees
        val curMax = max(bmp.width, bmp.height).coerceAtLeast(1)
        if (rot == 0 && curMax <= maxDim) return bmp

        val scale = if (curMax > maxDim) maxDim.toFloat() / curMax.toFloat() else 1f
        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rot != 0) postRotate(rot.toFloat())
        }
        val transformed = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        if (transformed != bmp && !bmp.isRecycled) bmp.recycle()
        transformed
    } catch (_: Throwable) {
        null
    }
}

private fun loadOrientedBitmapWithError(context: Context, uri: Uri, maxDim: Int = 1600): Pair<Bitmap?, String?> {
    return try {
        val orientation = context.contentResolver.openInputStream(uri)?.use { input ->
            ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, boundsOpts)
        }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
            return null to "Selected file is not a valid image (unable to read width/height). Pick a PNG or JPEG photo."
        }
        if (minOf(boundsOpts.outWidth, boundsOpts.outHeight) < 120) {
            return null to "Selected photo (${boundsOpts.outWidth}x${boundsOpts.outHeight}) is too small. Pick a clearer OMR sheet photo."
        }
        var sampleSize = 1
        val rawMax = max(boundsOpts.outWidth, boundsOpts.outHeight)
        while (rawMax / (sampleSize * 2) >= maxDim) {
            sampleSize *= 2
        }

        var raw: Bitmap? = null
        var attempt = 0
        while (raw == null && attempt < 3) {
            try {
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                raw = context.contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, decodeOpts)
                }
            } catch (_: OutOfMemoryError) {
                System.gc()
                sampleSize *= 2
            }
            attempt++
        }
        if (raw == null) {
            return null to "Could not decode image (file may be corrupted or too large for memory)."
        }

        val angle = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val rotated = if (angle != 0f) {
            val matrix = Matrix().apply { postRotate(angle) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                if (it != raw) raw.recycle()
            }
        } else raw
        val scaled = scaleBitmapDown(rotated, maxDim)
        if (scaled != rotated) rotated.recycle()
        scaled to null
    } catch (t: Throwable) {
        null to "Failed to load selected gallery image: ${t.localizedMessage ?: "Permission or file read error"}"
    }
}
