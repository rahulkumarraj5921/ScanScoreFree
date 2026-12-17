package com.freeomr.scanscore.data.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TeacherLockCryptoTest {

    @Test
    fun isValidPin_acceptsFourToSixDigitsAndRejectsInvalid() {
        assertTrue(AppLockCrypto.isValidPin("0000"))
        assertTrue(AppLockCrypto.isValidPin("1234"))
        assertTrue(AppLockCrypto.isValidPin("12345"))
        assertTrue(AppLockCrypto.isValidPin("987654"))

        assertFalse(AppLockCrypto.isValidPin(""))
        assertFalse(AppLockCrypto.isValidPin("123"))
        assertFalse(AppLockCrypto.isValidPin("1234567"))
        assertFalse(AppLockCrypto.isValidPin("12a4"))
        assertFalse(AppLockCrypto.isValidPin("12 4"))
    }

    @Test
    fun hashAndVerifyPin_saltedUniqueAndVerifiesAccurately() {
        val saltA = AppLockCrypto.generateSaltHex()
        val saltB = AppLockCrypto.generateSaltHex()
        assertEquals(32, saltA.length)
        assertNotEquals(saltA, saltB)

        val hashA = AppLockCrypto.hashPin("4829", saltA)
        val hashB = AppLockCrypto.hashPin("4829", saltB)
        assertNotEquals(hashA, hashB)
        assertEquals(64, hashA.length)

        assertTrue(AppLockCrypto.verifyPinHash("4829", saltA, hashA))
        assertFalse(AppLockCrypto.verifyPinHash("4820", saltA, hashA))
        assertFalse(AppLockCrypto.verifyPinHash("4829", saltB, hashA))
        assertFalse(AppLockCrypto.verifyPinHash("4829", "", hashA))
    }

    @Test
    fun evaluateAttempt_locksOutAfterFiveFailuresAndResetsOnSuccess() {
        val salt = AppLockCrypto.generateSaltHex()
        val hash = AppLockCrypto.hashPin("246810", salt)
        var fails = 0
        var lockUntil = 0L
        val baseTime = 1_000_000L

        for (attempt in 1..4) {
            val outcome = AppLockCrypto.evaluateAttempt("0000", salt, hash, fails, lockUntil, baseTime + attempt * 100L)
            assertFalse(outcome.matched)
            assertEquals(5 - attempt, outcome.attemptsBeforeLockout)
            assertEquals(0, outcome.remainingLockoutSeconds)
            fails = outcome.newFailedAttempts
            lockUntil = outcome.newLockoutUntilElapsedMs
        }

        // 5th consecutive wrong try triggers 30s lockout
        val fifth = AppLockCrypto.evaluateAttempt("9999", salt, hash, fails, lockUntil, baseTime + 500L)
        assertFalse(fifth.matched)
        assertEquals(0, fifth.attemptsBeforeLockout)
        assertEquals(30, fifth.remainingLockoutSeconds)
        assertEquals(baseTime + 500L + 30_000L, fifth.newLockoutUntilElapsedMs)

        // Correct PIN during active lockout must still be blocked cleanly
        val duringLockout = AppLockCrypto.evaluateAttempt(
            "246810",
            salt,
            hash,
            fifth.newFailedAttempts,
            fifth.newLockoutUntilElapsedMs,
            baseTime + 10_500L
        )
        assertFalse(duringLockout.matched)
        assertEquals(20, duringLockout.remainingLockoutSeconds)

        // Correct PIN right after lockout expiry succeeds and clears failure counter
        val afterLockout = AppLockCrypto.evaluateAttempt(
            "246810",
            salt,
            hash,
            duringLockout.newFailedAttempts,
            duringLockout.newLockoutUntilElapsedMs,
            baseTime + 30_501L
        )
        assertTrue(afterLockout.matched)
        assertEquals(0, afterLockout.newFailedAttempts)
        assertEquals(0L, afterLockout.newLockoutUntilElapsedMs)
    }
}
