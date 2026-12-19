package com.abdullahaziz.logicheck.data

import android.content.Context

class SettingsPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("logicheck_prefs", Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.key))
        set(value) {
            prefs.edit().putString(KEY_THEME_MODE, value.key).apply()
        }

    var activeSheetId: Long
        get() = prefs.getLong(KEY_ACTIVE_SHEET_ID, -1L)
        set(value) {
            prefs.edit().putLong(KEY_ACTIVE_SHEET_ID, value).apply()
        }

    companion object {
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_ACTIVE_SHEET_ID = "active_sheet_id"
    }
}
