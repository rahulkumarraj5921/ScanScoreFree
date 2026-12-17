package com.freeomr.scanscore.data.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.security.MessageDigest
import java.security.SecureRandom

data class AppLockConfig(
    val enabled: Boolean = false,
    val lockEntireApp: Boolean = false,
    val biometricEnabled: Boolean = true,
    val sessionTimeoutMinutes: Int = 5,
    val failedAttempts: Int = 0,
    val lockoutUntilElapsedMs: Long = 0L
) {
    fun remainingLockoutSeconds(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Int {
        val diff = lockoutUntilElapsedMs - nowElapsedMs
        return if (diff > 0L) ((diff + 999L) / 1000L).toInt() else 0
    }
}

sealed class PinVerifyResult {
    data object Success : PinVerifyResult()
    data class WrongPin(val attemptsRemainingBeforeLockout: Int, val lockedOutSeconds: Int) : PinVerifyResult()
    data class LockedOut(val remainingSeconds: Int) : PinVerifyResult()
}

data class AttemptOutcome(
    val matched: Boolean,
    val newFailedAttempts: Int,
    val newLockoutUntilElapsedMs: Long,
    val remainingLockoutSeconds: Int,
    val attemptsBeforeLockout: Int
)

/**
 * Pure Kotlin cryptographic and rate-limiting helpers for the offline Teacher / Answer Key PIN.
 * Zero external dependencies and JVM unit-testable.
 */
object AppLockCrypto {
    const val MAX_FAILED_ATTEMPTS = 5
    const val LOCKOUT_DURATION_MS = 30_000L
    private const val HASH_ITERATIONS = 16_000
    private val secureRandom = SecureRandom()

    fun isValidPin(pin: String): Boolean {
        return pin.length in 4..6 && pin.all { it in '0'..'9' }
    }

    fun generateSaltHex(byteCount: Int = 16): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return bytesToHex(bytes)
    }

    fun hashPin(pin: String, saltHex: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var current = digest.digest("$saltHex:$pin:ScanScoreTeacherLock".toByteArray(Charsets.UTF_8))
        repeat(HASH_ITERATIONS) {
            digest.reset()
            digest.update(current)
            digest.update(saltHex.toByteArray(Charsets.UTF_8))
            current = digest.digest()
        }
        return bytesToHex(current)
    }

    fun verifyPinHash(pin: String, saltHex: String, expectedHashHex: String): Boolean {
        if (!isValidPin(pin) || saltHex.isBlank() || expectedHashHex.isBlank()) return false
        val actualBytes = hexToBytes(hashPin(pin, saltHex)) ?: return false
        val expectedBytes = hexToBytes(expectedHashHex) ?: return false
        return MessageDigest.isEqual(actualBytes, expectedBytes)
    }

    fun evaluateAttempt(
        pin: String,
        saltHex: String,
        expectedHashHex: String,
        currentFailedAttempts: Int,
        currentLockoutUntilElapsedMs: Long,
        nowElapsedMs: Long
    ): AttemptOutcome {
        if (nowElapsedMs < currentLockoutUntilElapsedMs) {
            val remSec = ((currentLockoutUntilElapsedMs - nowElapsedMs + 999L) / 1000L).toInt().coerceAtLeast(1)
            return AttemptOutcome(
                matched = false,
                newFailedAttempts = currentFailedAttempts,
                newLockoutUntilElapsedMs = currentLockoutUntilElapsedMs,
                remainingLockoutSeconds = remSec,
                attemptsBeforeLockout = 0
            )
        }

        val matched = verifyPinHash(pin, saltHex, expectedHashHex)
        if (matched) {
            return AttemptOutcome(
                matched = true,
                newFailedAttempts = 0,
                newLockoutUntilElapsedMs = 0L,
                remainingLockoutSeconds = 0,
                attemptsBeforeLockout = MAX_FAILED_ATTEMPTS
            )
        }

        val nextFails = currentFailedAttempts + 1
        return if (nextFails >= MAX_FAILED_ATTEMPTS) {
            val untilMs = nowElapsedMs + LOCKOUT_DURATION_MS
            AttemptOutcome(
                matched = false,
                newFailedAttempts = 0,
                newLockoutUntilElapsedMs = untilMs,
                remainingLockoutSeconds = (LOCKOUT_DURATION_MS / 1000L).toInt(),
                attemptsBeforeLockout = 0
            )
        } else {
            AttemptOutcome(
                matched = false,
                newFailedAttempts = nextFails,
                newLockoutUntilElapsedMs = 0L,
                remainingLockoutSeconds = 0,
                attemptsBeforeLockout = MAX_FAILED_ATTEMPTS - nextFails
            )
        }
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val hexChars = CharArray(bytes.size * 2)
        val digits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hexChars[i * 2] = digits[v ushr 4]
            hexChars[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hexChars)
    }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = hex[i * 2].digitToIntOrNull(16) ?: return null
            val lo = hex[i * 2 + 1].digitToIntOrNull(16) ?: return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}

/**
 * Stores Teacher & Answer Key Lock preferences privately in Context.MODE_PRIVATE SharedPreferences,
 * keeping security credentials isolated from the Room database and JSON backup exports.
 */
class TeacherLockManager(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readConfig(): AppLockConfig {
        val hasHash = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()
        val enabled = prefs.getBoolean(KEY_ENABLED, false) && hasHash
        return AppLockConfig(
            enabled = enabled,
            lockEntireApp = prefs.getBoolean(KEY_LOCK_ENTIRE_APP, false),
            biometricEnabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true),
            sessionTimeoutMinutes = prefs.getInt(KEY_TIMEOUT_MINUTES, 5),
            failedAttempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0),
            lockoutUntilElapsedMs = readSanitizedLockoutUntil()
        )
    }

    fun setPinAndEnable(pin: String): AppLockConfig {
        require(AppLockCrypto.isValidPin(pin)) { "PIN must be 4 to 6 digits." }
        val salt = AppLockCrypto.generateSaltHex()
        val hash = AppLockCrypto.hashPin(pin, salt)
        prefs.edit()
            .putString(KEY_PIN_SALT, salt)
            .putString(KEY_PIN_HASH, hash)
            .putBoolean(KEY_ENABLED, true)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL_ELAPSED, 0L)
            .apply()
        return readConfig()
    }

    fun verifyPin(pin: String): Pair<PinVerifyResult, AppLockConfig> {
        val now = SystemClock.elapsedRealtime()
        val salt = prefs.getString(KEY_PIN_SALT, "") ?: ""
        val hash = prefs.getString(KEY_PIN_HASH, "") ?: ""
        val currentFails = prefs.getInt(KEY_FAILED_ATTEMPTS, 0)
        val lockoutUntil = readSanitizedLockoutUntil(now)

        val outcome = AppLockCrypto.evaluateAttempt(
            pin = pin,
            saltHex = salt,
            expectedHashHex = hash,
            currentFailedAttempts = currentFails,
            currentLockoutUntilElapsedMs = lockoutUntil,
            nowElapsedMs = now
        )

        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, outcome.newFailedAttempts)
            .putLong(KEY_LOCKOUT_UNTIL_ELAPSED, outcome.newLockoutUntilElapsedMs)
            .apply()

        val updatedConfig = readConfig()
        val result = when {
            outcome.matched -> PinVerifyResult.Success
            now < lockoutUntil -> PinVerifyResult.LockedOut(outcome.remainingLockoutSeconds)
            outcome.remainingLockoutSeconds > 0 -> PinVerifyResult.WrongPin(0, outcome.remainingLockoutSeconds)
            else -> PinVerifyResult.WrongPin(outcome.attemptsBeforeLockout, 0)
        }
        return result to updatedConfig
    }

    fun clearLockoutAfterExternalAuth(): AppLockConfig {
        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL_ELAPSED, 0L)
            .apply()
        return readConfig()
    }

    fun updateLockEntireApp(enabled: Boolean): AppLockConfig {
        prefs.edit().putBoolean(KEY_LOCK_ENTIRE_APP, enabled).apply()
        return readConfig()
    }

    fun updateBiometricEnabled(enabled: Boolean): AppLockConfig {
        prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
        return readConfig()
    }

    fun updateSessionTimeoutMinutes(minutes: Int): AppLockConfig {
        prefs.edit().putInt(KEY_TIMEOUT_MINUTES, minutes.coerceIn(0, 60)).apply()
        return readConfig()
    }

    fun disableLock(): AppLockConfig {
        prefs.edit()
            .putBoolean(KEY_ENABLED, false)
            .putBoolean(KEY_LOCK_ENTIRE_APP, false)
            .remove(KEY_PIN_SALT)
            .remove(KEY_PIN_HASH)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL_ELAPSED, 0L)
            .apply()
        return readConfig()
    }

    /**
     * Guards against stale SystemClock.elapsedRealtime values left behind across a device reboot.
     */
    private fun readSanitizedLockoutUntil(now: Long = SystemClock.elapsedRealtime()): Long {
        val stored = prefs.getLong(KEY_LOCKOUT_UNTIL_ELAPSED, 0L)
        if (stored == 0L) return 0L
        if (stored <= now || (stored - now) > AppLockCrypto.LOCKOUT_DURATION_MS * 2L) {
            prefs.edit().putLong(KEY_LOCKOUT_UNTIL_ELAPSED, 0L).apply()
            return 0L
        }
        return stored
    }

    companion object {
        private const val PREFS_NAME = "scanscore_teacher_lock_prefs"
        private const val KEY_ENABLED = "lock_enabled"
        private const val KEY_LOCK_ENTIRE_APP = "lock_entire_app"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_TIMEOUT_MINUTES = "timeout_minutes"
        private const val KEY_PIN_SALT = "pin_salt_hex"
        private const val KEY_PIN_HASH = "pin_hash_hex"
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        private const val KEY_LOCKOUT_UNTIL_ELAPSED = "lockout_until_elapsed_ms"
    }
}

/**
 * Platform biometric & device-credential helpers built purely on Android SDK APIs (no extra library).
 */
object BiometricHelper {
    fun canUseBiometric(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bm = context.getSystemService(BiometricManager::class.java) ?: return false
                val res = bm.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
                res == BiometricManager.BIOMETRIC_SUCCESS
            } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                val bm = context.getSystemService(BiometricManager::class.java) ?: return false
                @Suppress("DEPRECATION")
                bm.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
            } else {
                val pm = context.packageManager
                val hasBioFeature = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) ||
                    pm.hasSystemFeature("android.hardware.biometrics.face")
                hasBioFeature && canConfirmDeviceCredential(context)
            }
        }.getOrDefault(false)
    }

    fun canConfirmDeviceCredential(context: Context): Boolean {
        return runCatching {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.isDeviceSecure == true
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun createDeviceCredentialConfirmIntent(
        context: Context,
        title: String,
        description: String
    ): Intent? {
        return runCatching {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            if (km?.isDeviceSecure == true) {
                km.createConfirmDeviceCredentialIntent(title, description)
            } else {
                null
            }
        }.getOrNull()
    }

    fun showBiometricPrompt(
        activity: Activity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onUsePin: () -> Unit,
        onError: (String) -> Unit
    ): CancellationSignal? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onUsePin()
            return null
        }
        return runCatching {
            val executor = ContextCompat.getMainExecutor(activity)
            val signal = CancellationSignal()
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButton("Use PIN", executor) { _, _ ->
                    onUsePin()
                }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setConfirmationRequired(false)
            }
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    when (errorCode) {
                        BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED,
                        BiometricPrompt.BIOMETRIC_ERROR_CANCELED -> onUsePin()
                        else -> onError(errString?.toString()?.ifBlank { null } ?: "Biometric unavailable. Enter your App PIN.")
                    }
                }
            }
            builder.build().authenticate(signal, executor, callback)
            signal
        }.getOrElse {
            onError("Biometric prompt failed. Enter your App PIN.")
            null
        }
    }
}
