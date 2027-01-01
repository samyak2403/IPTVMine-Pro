package com.samyak.iptvminepro.provider

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.samyak.iptvminepro.model.Channel

/**
 * Persists user-favourited Live TV channels (keyed by streamUrl) so they can be
 * accessed immediately without scrolling large M3U playlists.
 */
object FavouriteChannelsRepository {
    private const val PREFS_NAME = "iptv_favourite_channels"
    private const val KEY_CHANNELS = "favourite_channels"
    private val gson = Gson()
    private val changeCounter = mutableIntStateOf(0)

    @Synchronized
    fun getFavouriteChannels(context: Context): List<Channel> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_CHANNELS, null) ?: return emptyList()
        val type = object : TypeToken<List<Channel>>() {}.type
        return try {
            gson.fromJson<List<Channel>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun isFavourite(context: Context, streamUrl: String): Boolean {
        if (streamUrl.isBlank()) return false
        return getFavouriteChannels(context).any { it.streamUrl == streamUrl }
    }

    @Synchronized
    fun toggleFavourite(context: Context, channel: Channel): Boolean {
        if (channel.streamUrl.isBlank()) return false
        val current = getFavouriteChannels(context).toMutableList()
        val removed = current.removeAll { it.streamUrl == channel.streamUrl }
        val added = !removed
        if (added) {
            current.add(0, channel)
        }
        save(context, current)
        return added
    }

    @Synchronized
    fun removeFavourite(context: Context, streamUrl: String) {
        if (streamUrl.isBlank()) return
        val current = getFavouriteChannels(context).toMutableList()
        if (current.removeAll { it.streamUrl == streamUrl }) {
            save(context, current)
        }
    }

    @Composable
    fun observeFavouriteChannels(context: Context): State<List<Channel>> {
        val version = changeCounter.intValue
        return remember(context, version) {
            androidx.compose.runtime.mutableStateOf(getFavouriteChannels(context))
        }
    }

    private fun save(context: Context, list: List<Channel>) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CHANNELS, gson.toJson(list)).apply()
        changeCounter.intValue++
    }
}
