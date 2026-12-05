package com.samyak.iptvminepro.ui.screens.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.MutableStateFlow

enum class DetailBackgroundMode(
    val key: String,
    val title: String,
    val description: String
) {
    TRAILER(
        key = "official_trailer",
        title = "Official Trailer",
        description = "Auto-plays the official trailer muted in the detail header with a speaker button. Falls back to the image if no trailer is available."
    ),
    IMAGE(
        key = "image",
        title = "Image",
        description = "Displays only the static backdrop image in the detail header without loading or playing trailer video."
    );

    companion object {
        fun fromKey(key: String?): DetailBackgroundMode {
            return entries.firstOrNull { it.key == key } ?: TRAILER
        }
    }
}

object DetailBackgroundPreferenceManager {
    private const val PREFS_NAME = "app_settings"
    private const val KEY_DETAIL_BACKGROUND_MODE = "detail_background_mode"

    private var _modeFlow: MutableStateFlow<DetailBackgroundMode>? = null

    private fun getPrefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun getOrCreateFlow(context: Context): MutableStateFlow<DetailBackgroundMode> {
        val current = _modeFlow
        if (current != null) return current
        val initial = getMode(context)
        return MutableStateFlow(initial).also { _modeFlow = it }
    }

    fun getMode(context: Context): DetailBackgroundMode {
        val raw = getPrefs(context).getString(KEY_DETAIL_BACKGROUND_MODE, DetailBackgroundMode.TRAILER.key)
        return DetailBackgroundMode.fromKey(raw)
    }

    fun setMode(context: Context, mode: DetailBackgroundMode) {
        getPrefs(context).edit().putString(KEY_DETAIL_BACKGROUND_MODE, mode.key).apply()
        getOrCreateFlow(context).value = mode
    }

    @Composable
    fun observeMode(context: Context): State<DetailBackgroundMode> {
        val flow = remember(context) { getOrCreateFlow(context) }
        return flow.collectAsState()
    }
}
