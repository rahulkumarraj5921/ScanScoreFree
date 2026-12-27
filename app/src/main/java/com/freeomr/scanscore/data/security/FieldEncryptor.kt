package com.freeomr.scanscore.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Field-level AES-256-GCM encryption backed by the Android Keystore hardware/TEE keystore.
 *
 * Stored ciphertext format: `enc:v1:<Base64-NO_WRAP(iv[12] || ciphertext_with_128bit_tag)>`
 * Backward-compatible: legacy plaintext values without the `enc:v1:` prefix are returned
 * unchanged on read and automatically upgraded to encrypted storage on the next save.
 */
object FieldEncryptor {

    internal const val PREFIX = "enc:v1:"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "scanscore_field_aes256_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val GCM_TAG_LENGTH_BITS = 128

    private val keyLock = Any()

    fun isEncrypted(value: String): Boolean = value.startsWith(PREFIX)

    fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        if (isEncrypted(plaintext)) return plaintext
        return runCatching {
            val key = getOrCreateKey() ?: return plaintext
            val blob = encryptBytesWithKey(plaintext.toByteArray(Charsets.UTF_8), key)
            PREFIX + Base64.encodeToString(blob, Base64.NO_WRAP)
        }.getOrElse {
            // Avoid losing coaching settings or crashing on damaged OEM Keystore ROMs;
            // unencrypted fallback intentionally omits the enc:v1: prefix.
            plaintext
        }
    }

    fun decrypt(raw: String): String {
        if (raw.isEmpty()) return ""
        if (!isEncrypted(raw)) return raw
        return runCatching {
            val key = getExistingKey() ?: return ""
            val encoded = raw.removePrefix(PREFIX)
            val blob = Base64.decode(encoded, Base64.NO_WRAP)
            String(decryptBytesWithKey(blob, key), Charsets.UTF_8)
        }.getOrDefault("")
    }

    /**
     * Pure JCE AES-GCM encryption helper (lets Android Keystore generate a fresh random IV
     * when randomizedEncryptionRequired = true). JVM unit-testable without Robolectric.
     */
    internal fun encryptBytesWithKey(plaintext: ByteArray, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        if (iv == null || iv.size != GCM_IV_LENGTH_BYTES) {
            throw IllegalStateException("Unexpected AES-GCM IV length: ${iv?.size ?: -1}")
        }
        val ciphertext = cipher.doFinal(plaintext)
        val out = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, out, 0, iv.size)
        System.arraycopy(ciphertext, 0, out, iv.size, ciphertext.size)
        return out
    }

    /**
     * Pure JCE AES-GCM decryption helper with 128-bit authentication tag verification.
     */
    internal fun decryptBytesWithKey(blob: ByteArray, key: SecretKey): ByteArray {
        if (blob.size <= GCM_IV_LENGTH_BYTES) {
            throw IllegalArgumentException("Encrypted field payload is too short")
        }
        val iv = blob.copyOfRange(0, GCM_IV_LENGTH_BYTES)
        val ciphertext = blob.copyOfRange(GCM_IV_LENGTH_BYTES, blob.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun getExistingKey(): SecretKey? = synchronized(keyLock) {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun getOrCreateKey(): SecretKey? = synchronized(keyLock) {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        keyGenerator.generateKey()
    }
}
