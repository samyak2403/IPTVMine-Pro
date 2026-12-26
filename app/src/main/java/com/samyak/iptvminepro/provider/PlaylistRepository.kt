package com.samyak.iptvminepro.provider

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.samyak.iptvminepro.model.UserPlaylist
import com.samyak.iptvminepro.utils.PlaylistUtils

object PlaylistRepository {
    private const val PREFS_NAME = "iptv_user_playlists"
    private const val KEY_PLAYLISTS = "playlists"
    private val gson = Gson()

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Synchronized
    fun getPlaylists(context: Context): List<UserPlaylist> {
        val json = getPrefs(context).getString(KEY_PLAYLISTS, null) ?: return emptyList()
        val type = object : TypeToken<List<UserPlaylist>>() {}.type
        return try {
            gson.fromJson<List<UserPlaylist>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun createPlaylist(context: Context, name: String, iconKey: String): UserPlaylist? {
        val trimmed = PlaylistUtils.normalizeName(name)
        if (trimmed.isEmpty()) return null
        val playlist = UserPlaylist(name = trimmed, iconKey = iconKey)
        val current = getPlaylists(context).toMutableList()
        current.add(0, playlist)
        getPrefs(context).edit().putString(KEY_PLAYLISTS, gson.toJson(current)).apply()
        return playlist
    }

    @Synchronized
    fun deletePlaylist(context: Context, id: String) {
        val current = getPlaylists(context).toMutableList()
        if (current.removeAll { it.id == id }) {
            getPrefs(context).edit().putString(KEY_PLAYLISTS, gson.toJson(current)).apply()
        }
    }

    @Synchronized
    fun replacePlaylists(context: Context, list: List<UserPlaylist>) {
        getPrefs(context).edit().putString(KEY_PLAYLISTS, gson.toJson(list)).apply()
    }
}
