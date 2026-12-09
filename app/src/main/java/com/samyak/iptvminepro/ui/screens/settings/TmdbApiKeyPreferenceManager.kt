package com.samyak.iptvminepro.ui.screens.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.MutableStateFlow

object TmdbApiKeyPreferenceManager {
    private const val PREFS_NAME = "app_settings"
    private const val KEY_TMDB_API_KEY = "tmdb_api_key"

    private var _apiKeyFlow: MutableStateFlow<String>? = null

    private fun getPrefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun getOrCreateFlow(context: Context): MutableStateFlow<String> {
        val current = _apiKeyFlow
        if (current != null) return current
        val initial = getApiKey(context)
        return MutableStateFlow(initial).also { _apiKeyFlow = it }
    }

    fun getApiKey(context: Context): String {
        return getPrefs(context).getString(KEY_TMDB_API_KEY, "")?.trim().orEmpty()
    }

    fun setApiKey(context: Context, key: String) {
        val normalized = key.trim()
        getPrefs(context).edit().apply {
            if (normalized.isEmpty()) remove(KEY_TMDB_API_KEY) else putString(KEY_TMDB_API_KEY, normalized)
        }.apply()
        getOrCreateFlow(context).value = normalized
    }

    fun clearApiKey(context: Context) {
        setApiKey(context, "")
    }

    @Composable
    fun observeApiKey(context: Context): State<String> {
        val flow = remember(context) { getOrCreateFlow(context) }
        return flow.collectAsState()
    }
}
