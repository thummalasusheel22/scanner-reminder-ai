package com.example.data

import android.content.Context
import android.content.SharedPreferences

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class ScannerEngineMode {
    AUTO,          // Uses Gemini AI when online, falls back to on-device ML Kit OCR
    OFFLINE_ONLY   // Strictly 100% On-Device ML Kit OCR (zero network calls)
}

class AppSettings(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("scan_reminder_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_DEFAULT_MINUTES_BEFORE = "default_minutes_before"
        private const val KEY_NOTIFICATIONS_ENABLED = "notifications_enabled"
        private const val KEY_FIRST_RUN_SEEDED = "first_run_seeded"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_SCANNER_ENGINE = "scanner_engine_mode"
        private const val KEY_FORCE_OFFLINE = "force_offline_mode"
    }

    var defaultReminderMinutesBefore: Int
        get() = prefs.getInt(KEY_DEFAULT_MINUTES_BEFORE, 10)
        set(value) = prefs.edit().putInt(KEY_DEFAULT_MINUTES_BEFORE, value).apply()

    var notificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFICATIONS_ENABLED, value).apply()

    var isFirstRunSeeded: Boolean
        get() = prefs.getBoolean(KEY_FIRST_RUN_SEEDED, false)
        set(value) = prefs.edit().putBoolean(KEY_FIRST_RUN_SEEDED, value).apply()

    var themeMode: ThemeMode
        get() {
            val name = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
            return try {
                ThemeMode.valueOf(name)
            } catch (e: Exception) {
                ThemeMode.SYSTEM
            }
        }
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.name).apply()

    var scannerEngineMode: ScannerEngineMode
        get() {
            val name = prefs.getString(KEY_SCANNER_ENGINE, ScannerEngineMode.AUTO.name) ?: ScannerEngineMode.AUTO.name
            return try {
                ScannerEngineMode.valueOf(name)
            } catch (e: Exception) {
                ScannerEngineMode.AUTO
            }
        }
        set(value) = prefs.edit().putString(KEY_SCANNER_ENGINE, value.name).apply()

    var forceOfflineMode: Boolean
        get() = prefs.getBoolean(KEY_FORCE_OFFLINE, false)
        set(value) = prefs.edit().putBoolean(KEY_FORCE_OFFLINE, value).apply()
}

