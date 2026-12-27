package com.freeomr.scanscore.data.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Arrays
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class NetworkSecurityAndFieldCryptoTest {

    @Test
    fun `validateEsclUrl blocks SSRF metadata, loopback, obfuscated IPs, userinfo, and public WAN hosts`() {
        val blocked = listOf(
            "",
            "file:///etc/passwd",
            "ftp://192.168.1.10/eSCL",
            "http://169.254.169.254/latest/meta-data/",
            "http://169.254.0.1/eSCL",
            "http://[fd00:ec2::254]/latest/meta-data/",
            "http://metadata.google.internal/computeMetadata/v1/",
            "http://127.0.0.1/eSCL",
            "http://127.0.0.1:8080/eSCL",
            "http://localhost/eSCL",
            "http://[::1]/eSCL",
            "http://[::ffff:127.0.0.1]/eSCL",
            "http://[::ffff:169.254.169.254]/eSCL",
            "http://0.0.0.0/eSCL",
            "http://[::]/eSCL",
            "http://2130706433/eSCL",
            "http://0x7f000001/eSCL",
            "http://0177.0.0.1/eSCL",
            "http://224.0.0.1/eSCL",
            "http://8.8.8.8/eSCL",
            "http://evil.com/eSCL",
            "http://169.254.169.254.nip.io/eSCL",
            "http://admin:pass@192.168.1.45/eSCL",
            "http://192.168.1.45:99999/eSCL"
        )
        blocked.forEach { url ->
            assertFalse("Expected URL to be blocked: $url", NetworkSecurityGuard.validateEsclUrl(url))
        }
        assertTrue(NetworkSecurityGuard.validateEsclUrl("http://127.0.0.1:8080/eSCL", allowLoopbackForTesting = true))
        assertFalse(NetworkSecurityGuard.validateEsclUrl("http://169.254.169.254/latest", allowLoopbackForTesting = true))
    }

    @Test
    fun `validateEsclUrl allows private LAN IPv4, IPv6 ULA or link-local, and local hostnames`() {
        val allowed = listOf(
            "http://192.168.1.45/eSCL",
            "https://192.168.0.120:443/eSCL",
            "http://10.0.0.12:8080/eSCL",
            "http://172.16.5.20/Scan",
            "http://172.31.255.1/eSCL",
            "http://hp-laserjet.local/eSCL",
            "http://epson.lan:8080/eSCL",
            "http://canon.home.arpa/eSCL",
            "http://hp-officejet/eSCL",
            "http://[fe80::1]/eSCL",
            "http://[fd12:3456:789a::1]:8080/eSCL"
        )
        allowed.forEach { url ->
            assertTrue("Expected LAN URL to be allowed: $url", NetworkSecurityGuard.validateEsclUrl(url))
        }
    }

    @Test
    fun `isSameOrigin enforces scheme, host, and effective port`() {
        assertTrue(
            NetworkSecurityGuard.isSameOrigin(
                "http://192.168.1.45:80/eSCL/ScanJobs",
                "http://192.168.1.45/eSCL/ScanJobs/42"
            )
        )
        assertTrue(
            NetworkSecurityGuard.isSameOrigin(
                "https://HP-PRINTER.local:443/eSCL/ScanJobs",
                "https://hp-printer.local/eSCL/ScanJobs/9"
            )
        )
        assertFalse(
            NetworkSecurityGuard.isSameOrigin(
                "http://192.168.1.45:8080/eSCL/ScanJobs",
                "http://169.254.169.254/latest/meta-data/"
            )
        )
        assertFalse(
            NetworkSecurityGuard.isSameOrigin(
                "http://192.168.1.45:8080/eSCL/ScanJobs",
                "https://192.168.1.45:8080/eSCL/ScanJobs/42"
            )
        )
        assertFalse(
            NetworkSecurityGuard.isSameOrigin(
                "http://192.168.1.45:8080/eSCL/ScanJobs",
                "http://192.168.1.45:9090/eSCL/ScanJobs/42"
            )
        )
    }

    @Test
    fun `isAllowedUpdateUrl allows only official HTTPS GitHub hosts`() {
        assertTrue(NetworkSecurityGuard.isAllowedUpdateUrl("https://api.github.com/repos/rahulkumarraj5921/ScanScoreFree/releases/latest"))
        assertTrue(NetworkSecurityGuard.isAllowedUpdateUrl("https://github.com/rahulkumarraj5921/ScanScoreFree/releases/download/v1.9.35/app.apk"))
        assertTrue(NetworkSecurityGuard.isAllowedUpdateUrl("https://objects.githubusercontent.com/some/asset"))
        assertTrue(NetworkSecurityGuard.isAllowedUpdateUrl("https://release-assets.githubusercontent.com/some/asset"))

        assertFalse(NetworkSecurityGuard.isAllowedUpdateUrl("http://api.github.com/repos/rahulkumarraj5921/ScanScoreFree/releases/latest"))
        assertFalse(NetworkSecurityGuard.isAllowedUpdateUrl("https://evil.com/app.apk"))
        assertFalse(NetworkSecurityGuard.isAllowedUpdateUrl("https://github.com.evil.com/app.apk"))
        assertFalse(NetworkSecurityGuard.isAllowedUpdateUrl("https://user:pass@github.com/app.apk"))
        assertFalse(NetworkSecurityGuard.isAllowedUpdateUrl("https://github.com:8443/app.apk"))
    }

    @Test
    fun `ClientRateLimiter enforces cooldown and sliding window limits deterministically`() {
        var now = 1_000L
        val limiter = ClientRateLimiter(
            minIntervalMs = 500L,
            maxCallsPerWindow = 3,
            windowMs = 5_000L,
            clockMs = { now }
        )

        assertTrue(limiter.tryAcquire())       // t=1000 (#1)
        assertFalse(limiter.tryAcquire())      // t=1000 (cooldown)
        now = 1_400L
        assertFalse(limiter.tryAcquire())      // t=1400 (cooldown)
        now = 1_500L
        assertTrue(limiter.tryAcquire())       // t=1500 (#2)
        now = 2_000L
        assertTrue(limiter.tryAcquire())       // t=2000 (#3)
        now = 3_000L
        assertFalse(limiter.tryAcquire())      // t=3000 (window full: 3 in 5s)
        now = 6_000L
        assertTrue(limiter.tryAcquire())       // t=6000 (t=1000 expired)
    }

    @Test
    fun `FieldEncryptor AES-256-GCM round-trips, uses unique IVs, rejects tampering, and passes through legacy plaintext`() {
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
        val key: SecretKey = keyGen.generateKey()

        val sample = "+91 98765 43210 | बोरिंग रोड, पटना".toByteArray(Charsets.UTF_8)
        val enc1 = FieldEncryptor.encryptBytesWithKey(sample, key)
        val enc2 = FieldEncryptor.encryptBytesWithKey(sample, key)

        assertFalse("Each encryption must produce a fresh random IV/ciphertext", Arrays.equals(enc1, enc2))
        assertArrayEquals(sample, FieldEncryptor.decryptBytesWithKey(enc1, key))
        assertArrayEquals(sample, FieldEncryptor.decryptBytesWithKey(enc2, key))

        // Tamper one ciphertext byte -> GCM authentication tag must fail
        val tampered = enc1.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
        var threwAuthFailure = false
        try {
            FieldEncryptor.decryptBytesWithKey(tampered, key)
        } catch (_: AEADBadTagException) {
            threwAuthFailure = true
        }
        assertTrue("Expected AEADBadTagException on tampered ciphertext", threwAuthFailure)

        // Legacy plaintext without enc:v1: prefix passes through unchanged for smooth upgrades
        assertEquals("9876543210", FieldEncryptor.decrypt("9876543210"))
        assertFalse(FieldEncryptor.isEncrypted("9876543210"))
        assertTrue(FieldEncryptor.isEncrypted("enc:v1:YWJj"))
    }
}
