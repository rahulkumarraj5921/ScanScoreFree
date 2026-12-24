package com.freeomr.scanscore.ui.components

import android.app.Activity
import android.os.CancellationSignal
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.freeomr.scanscore.data.security.AppLockConfig
import com.freeomr.scanscore.data.security.BiometricHelper
import com.freeomr.scanscore.data.security.PinVerifyResult
import com.freeomr.scanscore.ui.theme.ScanColors
import com.freeomr.scanscore.ui.theme.ScanTheme
import kotlinx.coroutines.delay

@Composable
fun SetupOrChangePinDialog(
    isChangingExisting: Boolean,
    titleOverride: String? = null,
    onDismiss: () -> Unit,
    onSavePin: (String) -> Unit
) {
    var step by remember { mutableIntStateOf(1) }
    var firstPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val activePin = if (step == 1) firstPin else confirmPin

    fun handleDigit(digit: String) {
        errorMsg = null
        if (step == 1) {
            if (firstPin.length < 6) firstPin += digit
        } else {
            if (confirmPin.length < 6) confirmPin += digit
        }
    }

    fun handleBackspace() {
        errorMsg = null
        if (step == 1) {
            if (firstPin.isNotEmpty()) firstPin = firstPin.dropLast(1)
        } else {
            if (confirmPin.isNotEmpty()) confirmPin = confirmPin.dropLast(1)
        }
    }

    fun handleSubmitStep() {
        if (step == 1) {
            if (firstPin.length < 4) {
                errorMsg = "Enter at least 4 digits (4–6 digits)"
            } else {
                step = 2
                confirmPin = ""
                errorMsg = null
            }
        } else {
            when {
                confirmPin.length < 4 -> errorMsg = "Re-enter your full PIN"
                confirmPin != firstPin -> {
                    errorMsg = "PINs did not match. Try again."
                    confirmPin = ""
                }
                else -> onSavePin(firstPin)
            }
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    val shakeOffset = remember { Animatable(0f) }
    LaunchedEffect(errorMsg) {
        if (errorMsg != null) {
            shakeOffset.snapTo(0f)
            shakeOffset.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 320
                    -16f at 50
                    16f at 110
                    -10f at 170
                    10f at 230
                    0f at 320
                }
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            shape = RoundedCornerShape(28.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.dp, colorScheme.outline),
            shadowElevation = 16.dp
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                VaultHeroHeader(
                    title = titleOverride ?: if (isChangingExisting) "Change Teacher PIN" else "Set Teacher & Key PIN",
                    subtitle = if (step == 1) "Choose a secure 4–6 digit offline PIN" else "Re-enter the same ${firstPin.length}-digit PIN",
                    badgeText = "STEP $step OF 2",
                    isShield = true,
                    showCloseButton = true,
                    onClose = onDismiss
                )

                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    PinDotsRow(
                        pinLength = activePin.length,
                        hasError = errorMsg != null,
                        shakeX = shakeOffset.value,
                        onBackspace = ::handleBackspace
                    )

                    Spacer(Modifier.height(9.dp))
                    val err = errorMsg
                    if (err != null) {
                        Text(
                            text = err,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.redFg,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Text(
                            text = if (step == 1) "Protects Answer Keys, Exam Edits & Backups offline"
                            else "Confirm your PIN to activate Teacher Lock",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    PinKeypadGrid(
                        canSubmit = activePin.length in 4..6,
                        biometricAvailable = false,
                        onDigit = ::handleDigit,
                        onBiometric = {},
                        onSubmit = ::handleSubmitStep
                    )

                    if (step == 2) {
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = {
                                step = 1
                                firstPin = ""
                                confirmPin = ""
                                errorMsg = null
                            }
                        ) {
                            Text("Start Over", color = colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PinUnlockDialog(
    reasonTitle: String,
    reasonSubtitle: String,
    config: AppLockConfig,
    biometricAvailable: Boolean,
    onVerifyPin: (String) -> PinVerifyResult,
    onBiometricAuthenticated: () -> Unit,
    onDeviceCredentialRecovered: () -> Unit,
    onLaunchingExternalAuth: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(24.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.dp, colorScheme.outline),
            shadowElevation = 14.dp
        ) {
            LockChallengeContent(
                title = reasonTitle,
                subtitle = reasonSubtitle,
                config = config,
                biometricAvailable = biometricAvailable,
                showCloseButton = true,
                onVerifyPin = onVerifyPin,
                onBiometricAuthenticated = onBiometricAuthenticated,
                onDeviceCredentialRecovered = onDeviceCredentialRecovered,
                onLaunchingExternalAuth = onLaunchingExternalAuth,
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
fun FullAppLockOverlay(
    config: AppLockConfig,
    biometricAvailable: Boolean,
    onVerifyPin: (String) -> PinVerifyResult,
    onBiometricAuthenticated: () -> Unit,
    onDeviceCredentialRecovered: () -> Unit,
    onLaunchingExternalAuth: () -> Unit
) {
    val context = LocalContext.current
    BackHandler {
        (context as? Activity)?.moveTaskToBack(true)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF061B15), Color(0xFF0E3328), Color(0xFF0B2430))
                )
            )
            .systemBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        // Subtle ambient emerald radial glow behind vault card
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF22C55E).copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.30f),
                    radius = size.width * 0.65f
                ),
                radius = size.width * 0.65f,
                center = Offset(size.width * 0.5f, size.height * 0.30f)
            )
        }
        val colorScheme = MaterialTheme.colorScheme
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            shape = RoundedCornerShape(28.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.dp, colorScheme.outline),
            shadowElevation = 20.dp
        ) {
            LockChallengeContent(
                title = "ScanScore Free Locked",
                subtitle = "Enter your Teacher PIN or verify Biometric to open",
                config = config,
                biometricAvailable = biometricAvailable,
                showCloseButton = false,
                onVerifyPin = onVerifyPin,
                onBiometricAuthenticated = onBiometricAuthenticated,
                onDeviceCredentialRecovered = onDeviceCredentialRecovered,
                onLaunchingExternalAuth = onLaunchingExternalAuth,
                onDismiss = {}
            )
        }
    }
}

@Composable
private fun LockChallengeContent(
    title: String,
    subtitle: String,
    config: AppLockConfig,
    biometricAvailable: Boolean,
    showCloseButton: Boolean,
    onVerifyPin: (String) -> PinVerifyResult,
    onBiometricAuthenticated: () -> Unit,
    onDeviceCredentialRecovered: () -> Unit,
    onLaunchingExternalAuth: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val canRecoverWithPhoneLock = remember { BiometricHelper.canConfirmDeviceCredential(context) }

    var pin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var errorShakeSeq by remember { mutableIntStateOf(0) }
    var lockoutSeconds by remember { mutableIntStateOf(config.remainingLockoutSeconds()) }
    var activeSignal by remember { mutableStateOf<CancellationSignal?>(null) }
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(errorShakeSeq) {
        if (errorShakeSeq > 0) {
            shakeOffset.snapTo(0f)
            shakeOffset.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 320
                    -16f at 50
                    16f at 110
                    -10f at 170
                    10f at 230
                    0f at 320
                }
            )
        }
    }

    val deviceCredentialLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            onDeviceCredentialRecovered()
        }
    }

    LaunchedEffect(config.lockoutUntilElapsedMs) {
        lockoutSeconds = config.remainingLockoutSeconds()
        while (lockoutSeconds > 0) {
            delay(1000L)
            lockoutSeconds = config.remainingLockoutSeconds()
            if (lockoutSeconds == 0) {
                errorMsg = null
            }
        }
    }

    fun launchBiometric() {
        val hostActivity = activity ?: return
        activeSignal?.cancel()
        activeSignal = BiometricHelper.showBiometricPrompt(
            activity = hostActivity,
            title = title,
            subtitle = "Verify fingerprint or face to unlock",
            onSuccess = {
                activeSignal = null
                onBiometricAuthenticated()
            },
            onUsePin = {
                activeSignal = null
            },
            onError = { msg ->
                activeSignal = null
                errorMsg = msg
            }
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            activeSignal?.cancel()
            activeSignal = null
        }
    }

    // Automatically prompt biometric once when dialog opens cleanly and not locked out
    LaunchedEffect(config.enabled, config.biometricEnabled, biometricAvailable) {
        if (config.biometricEnabled && biometricAvailable && lockoutSeconds == 0 && activity != null) {
            delay(120L)
            launchBiometric()
        }
    }

    fun attemptVerify() {
        if (lockoutSeconds > 0) return
        if (pin.length < 4) {
            errorMsg = "Enter 4–6 digit PIN"
            return
        }
        when (val res = onVerifyPin(pin)) {
            PinVerifyResult.Success -> {
                pin = ""
                errorMsg = null
            }
            is PinVerifyResult.WrongPin -> {
                pin = ""
                errorShakeSeq++
                if (res.lockedOutSeconds > 0) {
                    lockoutSeconds = res.lockedOutSeconds
                    errorMsg = "Too many wrong PINs. Wait ${res.lockedOutSeconds}s or use Biometric."
                } else {
                    errorMsg = "Incorrect PIN (${res.attemptsRemainingBeforeLockout} tries left)"
                }
            }
            is PinVerifyResult.LockedOut -> {
                pin = ""
                errorShakeSeq++
                lockoutSeconds = res.remainingSeconds
                errorMsg = "Temporarily locked. Try again in ${res.remainingSeconds}s."
            }
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        VaultHeroHeader(
            title = title,
            subtitle = subtitle,
            badgeText = if (lockoutSeconds > 0) "LOCKED ${lockoutSeconds}s" else "OFFLINE VAULT",
            isShield = false,
            showCloseButton = showCloseButton,
            onClose = onDismiss
        )

        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PinDotsRow(
                pinLength = pin.length,
                hasError = errorMsg != null || lockoutSeconds > 0,
                shakeX = shakeOffset.value,
                onBackspace = {
                    if (lockoutSeconds == 0 && pin.isNotEmpty()) {
                        pin = pin.dropLast(1)
                        errorMsg = null
                    }
                }
            )

            Spacer(Modifier.height(9.dp))

            val err = errorMsg
            when {
                lockoutSeconds > 0 -> {
                    Text(
                        text = "PIN locked for ${lockoutSeconds}s after 5 wrong tries",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.redFg,
                        textAlign = TextAlign.Center
                    )
                }
                err != null -> {
                    Text(
                        text = err,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.redFg,
                        textAlign = TextAlign.Center
                    )
                }
                else -> {
                    Text(
                        text = "Tap PIN digits then press Check (✓) to unlock",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            PinKeypadGrid(
                canSubmit = lockoutSeconds == 0 && pin.length in 4..6,
                biometricAvailable = config.biometricEnabled && biometricAvailable && lockoutSeconds == 0,
                onDigit = { digit ->
                    if (lockoutSeconds == 0 && pin.length < 6) {
                        pin += digit
                        errorMsg = null
                    }
                },
                onBiometric = { launchBiometric() },
                onSubmit = { attemptVerify() }
            )

            if (config.biometricEnabled && biometricAvailable && lockoutSeconds == 0) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    onClick = { launchBiometric() },
                    shape = RoundedCornerShape(50),
                    color = colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Fingerprint, null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text("Unlock with Fingerprint / Face", fontSize = 13.sp, color = colorScheme.onPrimaryContainer, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (canRecoverWithPhoneLock) {
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = {
                        val intent = BiometricHelper.createDeviceCredentialConfirmIntent(
                            context = context,
                            title = "Reset Teacher PIN",
                            description = "Verify your phone screen lock to unlock & set a new ScanScore PIN"
                        )
                        if (intent != null) {
                            onLaunchingExternalAuth()
                            deviceCredentialLauncher.launch(intent)
                        }
                    }
                ) {
                    Icon(Icons.Rounded.LockReset, null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Forgot PIN? Verify Phone Lock", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                }
            } else {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Set a phone screen lock in Android Settings to enable Forgot-PIN reset.",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun VaultHeroHeader(
    title: String,
    subtitle: String,
    badgeText: String,
    isShield: Boolean,
    showCloseButton: Boolean,
    onClose: () -> Unit
) {
    val palette = ScanTheme.colors
    val infinite = rememberInfiniteTransition(label = "vaultPulse")
    val haloScale by infinite.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "vaultHalo"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(
                    colors = listOf(palette.headerStart, palette.headerEnd, Color(0xFF1557A0))
                )
            )
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        if (showCloseButton) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(40.dp)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White.copy(alpha = 0.88f))
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = if (showCloseButton) 26.dp else 0.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, palette.headerMintAccent.copy(alpha = 0.35f))
            ) {
                Text(
                    text = badgeText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = palette.headerMintAccent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(60.dp)) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .graphicsLayer {
                            scaleX = haloScale
                            scaleY = haloScale
                        }
                        .clip(CircleShape)
                        .background(palette.headerMintAccent.copy(alpha = 0.18f))
                )
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.16f),
                    border = BorderStroke(1.5.dp, palette.headerMintAccent.copy(alpha = 0.55f)),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isShield) Icons.Rounded.Shield else Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.82f),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun PinDotsRow(
    pinLength: Int,
    hasError: Boolean = false,
    shakeX: Float = 0f,
    onBackspace: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val palette = ScanTheme.colors
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (hasError) palette.redBg else colorScheme.surfaceVariant,
        border = BorderStroke(1.2.dp, if (hasError) palette.redBorder else colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = shakeX }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.width(34.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val displaySlots = maxOf(4, pinLength)
                repeat(displaySlots) { idx ->
                    val filled = idx < pinLength
                    val dotScale by animateFloatAsState(
                        targetValue = if (filled) 1.18f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "dotScale$idx"
                    )
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .graphicsLayer {
                                scaleX = dotScale
                                scaleY = dotScale
                            }
                            .clip(CircleShape)
                            .background(
                                when {
                                    filled && hasError -> colorScheme.error
                                    filled -> colorScheme.primary
                                    else -> colorScheme.outline
                                }
                            )
                    )
                }
            }
            IconButton(
                onClick = onBackspace,
                modifier = Modifier.size(34.dp),
                enabled = pinLength > 0
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.Backspace,
                    contentDescription = "Backspace",
                    tint = if (pinLength > 0) colorScheme.onSurface else colorScheme.outline,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun PinKeypadGrid(
    canSubmit: Boolean,
    biometricAvailable: Boolean,
    onDigit: (String) -> Unit,
    onBiometric: () -> Unit,
    onSubmit: () -> Unit
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9")
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        rows.forEach { rowDigits ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                rowDigits.forEach { d ->
                    DigitCircleKey(label = d, onClick = { onDigit(d) })
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val colorScheme = MaterialTheme.colorScheme
            val palette = ScanTheme.colors
            if (biometricAvailable) {
                val bioInteraction = remember { MutableInteractionSource() }
                val bioPressed by bioInteraction.collectIsPressedAsState()
                val bioScale by animateFloatAsState(
                    targetValue = if (bioPressed) 0.91f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "bioScale"
                )
                Surface(
                    modifier = Modifier
                        .size(width = 72.dp, height = 56.dp)
                        .graphicsLayer { scaleX = bioScale; scaleY = bioScale }
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(interactionSource = bioInteraction, indication = null) { onBiometric() },
                    shape = RoundedCornerShape(18.dp),
                    color = colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.30f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Fingerprint,
                            contentDescription = "Use Biometric",
                            tint = colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            } else {
                Spacer(Modifier.size(width = 72.dp, height = 56.dp))
            }

            DigitCircleKey(label = "0", onClick = { onDigit("0") })

            val okInteraction = remember { MutableInteractionSource() }
            val okPressed by okInteraction.collectIsPressedAsState()
            val okScale by animateFloatAsState(
                targetValue = if (okPressed && canSubmit) 0.91f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "okScale"
            )
            Surface(
                modifier = Modifier
                    .size(width = 72.dp, height = 56.dp)
                    .graphicsLayer { scaleX = okScale; scaleY = okScale }
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(enabled = canSubmit, interactionSource = okInteraction, indication = null) { onSubmit() },
                shape = RoundedCornerShape(18.dp),
                color = if (canSubmit) colorScheme.primary else palette.segmentTrack,
                border = if (canSubmit) null else BorderStroke(1.dp, colorScheme.outline)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "Confirm PIN",
                        tint = if (canSubmit) colorScheme.onPrimary else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DigitCircleKey(
    label: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "keyScale$label"
    )
    Surface(
        modifier = Modifier
            .size(width = 72.dp, height = 56.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(18.dp))
            .clickable(interactionSource = interactionSource, indication = null) { onClick() },
        shape = RoundedCornerShape(18.dp),
        color = if (pressed) colorScheme.primaryContainer else colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, if (pressed) colorScheme.primary.copy(alpha = 0.45f) else colorScheme.outline)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = if (pressed) colorScheme.onPrimaryContainer else colorScheme.onSurface
            )
        }
    }
}
