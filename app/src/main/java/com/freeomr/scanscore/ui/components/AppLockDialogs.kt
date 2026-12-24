package com.freeomr.scanscore.ui.components

import android.app.Activity
import android.os.CancellationSignal
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(shape = CircleShape, color = colorScheme.primaryContainer) {
                            Icon(
                                Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.padding(8.dp).size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = titleOverride ?: if (isChangingExisting) "Change Teacher PIN" else "Set Teacher & Key PIN",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = if (step == 1) "Step 1 of 2 • Choose 4–6 digits" else "Step 2 of 2 • Confirm your PIN",
                                fontSize = 12.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colorScheme.onSurfaceVariant)
                    }
                }

                Spacer(Modifier.height(14.dp))

                PinDotsRow(
                    pinLength = activePin.length,
                    onBackspace = ::handleBackspace
                )

                if (errorMsg != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = errorMsg!!,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (step == 1) "Protects Answer Keys, Exam Edits & Backups offline"
                        else "Enter the same ${firstPin.length}-digit PIN again",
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
                darkSurface = false,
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
                    colors = listOf(Color(0xFF0E3328), Color(0xFF154738), Color(0xFF0B2430))
                )
            )
            .systemBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        val colorScheme = MaterialTheme.colorScheme
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(26.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.dp, colorScheme.outline),
            shadowElevation = 16.dp
        ) {
            LockChallengeContent(
                title = "ScanScore Free Locked",
                subtitle = "Enter your Teacher PIN or verify Biometric to open",
                config = config,
                biometricAvailable = biometricAvailable,
                darkSurface = false,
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
    darkSurface: Boolean,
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
    var lockoutSeconds by remember { mutableIntStateOf(config.remainingLockoutSeconds()) }
    var activeSignal by remember { mutableStateOf<CancellationSignal?>(null) }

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
                if (res.lockedOutSeconds > 0) {
                    lockoutSeconds = res.lockedOutSeconds
                    errorMsg = "Too many wrong PINs. Wait ${res.lockedOutSeconds}s or use Biometric."
                } else {
                    errorMsg = "Incorrect PIN (${res.attemptsRemainingBeforeLockout} tries left)"
                }
            }
            is PinVerifyResult.LockedOut -> {
                pin = ""
                lockoutSeconds = res.remainingSeconds
                errorMsg = "Temporarily locked. Try again in ${res.remainingSeconds}s."
            }
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(shape = CircleShape, color = colorScheme.primaryContainer) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.padding(9.dp).size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = if (darkSurface) Color.White else colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
            if (showCloseButton) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        PinDotsRow(
            pinLength = pin.length,
            onBackspace = {
                if (lockoutSeconds == 0 && pin.isNotEmpty()) {
                    pin = pin.dropLast(1)
                    errorMsg = null
                }
            }
        )

        Spacer(Modifier.height(8.dp))

        when {
            lockoutSeconds > 0 -> {
                Text(
                    text = "PIN locked for ${lockoutSeconds}s after 5 wrong tries",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
            errorMsg != null -> {
                Text(
                    text = errorMsg!!,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.error,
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
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { launchBiometric() },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f))
            ) {
                Icon(Icons.Rounded.Fingerprint, null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Unlock with Fingerprint / Face", fontSize = 13.sp, color = colorScheme.primary, fontWeight = FontWeight.SemiBold)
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

@Composable
private fun PinDotsRow(
    pinLength: Int,
    onBackspace: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.width(28.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val displaySlots = maxOf(4, pinLength)
                repeat(displaySlots) { idx ->
                    val filled = idx < pinLength
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(if (filled) colorScheme.primary else colorScheme.outline)
                    )
                }
            }
            IconButton(
                onClick = onBackspace,
                modifier = Modifier.size(28.dp),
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
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                rowDigits.forEach { d ->
                    DigitCircleKey(label = d, onClick = { onDigit(d) })
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val colorScheme = MaterialTheme.colorScheme
            val palette = ScanTheme.colors
            if (biometricAvailable) {
                Surface(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .clickable { onBiometric() },
                    shape = CircleShape,
                    color = colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.25f))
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
                Spacer(Modifier.size(62.dp))
            }

            DigitCircleKey(label = "0", onClick = { onDigit("0") })

            Surface(
                modifier = Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .clickable(enabled = canSubmit) { onSubmit() },
                shape = CircleShape,
                color = if (canSubmit) colorScheme.primary else palette.segmentTrack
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
    Surface(
        modifier = Modifier
            .size(62.dp)
            .clip(CircleShape)
            .clickable { onClick() },
        shape = CircleShape,
        color = colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, colorScheme.outline)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface
            )
        }
    }
}
