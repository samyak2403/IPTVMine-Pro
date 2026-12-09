package com.samyak.iptvminepro.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemeMode(val key: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromKey(key: String?): AppThemeMode {
            return entries.firstOrNull { it.key == key } ?: SYSTEM
        }
    }
}

object ThemePreferenceManager {
    private const val PREFS_NAME = "app_settings"
    private const val KEY_MATERIAL_BLACK_THEME = "theme_material_black"
    private const val KEY_THEME_MODE = "theme_mode"

    private var _blackThemeFlow: MutableStateFlow<Boolean>? = null
    private var _themeModeFlow: MutableStateFlow<AppThemeMode>? = null

    private fun getPrefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun getOrCreateFlow(context: Context): MutableStateFlow<Boolean> {
        val currentFlow = _blackThemeFlow
        if (currentFlow != null) {
            return currentFlow
        }
        val initial = isBlackTheme(context)
        val newFlow = MutableStateFlow(initial)
        _blackThemeFlow = newFlow
        return newFlow
    }

    private fun getOrCreateThemeModeFlow(context: Context): MutableStateFlow<AppThemeMode> {
        val currentFlow = _themeModeFlow
        if (currentFlow != null) {
            return currentFlow
        }
        val initial = getThemeMode(context)
        val newFlow = MutableStateFlow(initial)
        _themeModeFlow = newFlow
        return newFlow
    }

    fun isBlackTheme(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_MATERIAL_BLACK_THEME, false)
    }

    fun setBlackTheme(context: Context, enabled: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_MATERIAL_BLACK_THEME, enabled).apply()
        getOrCreateFlow(context).value = enabled
    }

    fun getBlackThemeFlow(context: Context): StateFlow<Boolean> {
        return getOrCreateFlow(context).asStateFlow()
    }

    @Composable
    fun observeBlackTheme(context: Context): State<Boolean> {
        val flow = remember(context) { getOrCreateFlow(context) }
        return flow.collectAsState()
    }

    fun getThemeMode(context: Context): AppThemeMode {
        val prefs = getPrefs(context)
        val stored = prefs.getString(KEY_THEME_MODE, null)
        if (stored != null) {
            return AppThemeMode.fromKey(stored)
        }
        // Preserve existing Material Black preference if user enabled it before ThemeMode existed
        return if (prefs.getBoolean(KEY_MATERIAL_BLACK_THEME, false)) {
            AppThemeMode.DARK
        } else {
            AppThemeMode.SYSTEM
        }
    }

    fun setThemeMode(context: Context, mode: AppThemeMode) {
        getPrefs(context).edit().putString(KEY_THEME_MODE, mode.key).apply()
        getOrCreateThemeModeFlow(context).value = mode
    }

    @Composable
    fun observeThemeMode(context: Context): State<AppThemeMode> {
        val flow = remember(context) { getOrCreateThemeModeFlow(context) }
        return flow.collectAsState()
    }
}
