package com.freeomr.scanscore.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemePreferencesTest {

    @Test
    fun parsesKnownModesCaseInsensitively() {
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageKey("system"))
        assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromStorageKey("LIGHT"))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromStorageKey("  Dark "))
    }

    @Test
    fun fallsBackToSystemForMissingOrUnknownValues() {
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageKey(null))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageKey(""))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageKey("amoled_unknown"))
    }
}
