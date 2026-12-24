package com.freeomr.scanscore.data.local

import android.content.Context

/**
 * User-selected appearance mode persisted privately in SharedPreferences.
 * Defaults to [SYSTEM] so the app automatically matches Android's Light / Dark setting.
 */
enum class AppThemeMode(
    val storageKey: String,
    val label: String
) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromStorageKey(raw: String?): AppThemeMode {
            val normalized = raw?.trim()?.lowercase()
            return entries.firstOrNull { it.storageKey == normalized } ?: SYSTEM
        }
    }
}

class ThemePreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readThemeMode(): AppThemeMode =
        AppThemeMode.fromStorageKey(prefs.getString(KEY_THEME_MODE, null))

    fun saveThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.storageKey).apply()
    }

    companion object {
        private const val PREFS_NAME = "scanscore_ui_prefs"
        private const val KEY_THEME_MODE = "app_theme_mode"
    }
}
