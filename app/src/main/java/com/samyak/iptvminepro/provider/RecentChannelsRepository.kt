package com.samyak.iptvminepro.provider

import android.content.Context
import android.widget.Toast
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.samyak.iptvminepro.model.Channel
import com.samyak.player.PlayerActivity

/**
 * Persists recently watched Live TV channels so they can be resumed quickly
 * from Continue Watching sections on Home and TV Channels screens.
 */
object RecentChannelsRepository {
    private const val PREFS_NAME = "iptv_recent_channels"
    private const val KEY_CHANNELS = "recent_channels"
    private const val MAX_RECENT = 20
    private val gson = Gson()

    @Synchronized
    fun getRecentChannels(context: Context): List<Channel> {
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
    fun recordChannel(context: Context, channel: Channel) {
        if (channel.streamUrl.isBlank()) return
        val updated = mergeChannel(getRecentChannels(context), channel)
        save(context, updated)
    }

    @Synchronized
    fun removeChannel(context: Context, streamUrl: String) {
        val updated = getRecentChannels(context).filterNot { it.streamUrl == streamUrl }
        save(context, updated)
    }

    @Synchronized
    fun replaceRecentChannels(context: Context, channels: List<Channel>) {
        val sanitized = channels.filter { it.streamUrl.isNotBlank() }.take(MAX_RECENT)
        save(context, sanitized)
    }

    fun launchChannelPlayer(
        context: Context,
        channel: Channel,
        currentProgram: String? = null
    ) {
        if (channel.streamUrl.isEmpty()) {
            Toast.makeText(context, "This match is not live yet!", Toast.LENGTH_SHORT).show()
            return
        }
        recordChannel(context, channel)
        PlayerActivity.start(
            context,
            channel.name,
            channel.streamUrl,
            drmConfig = channel.drmConfig,
            currentProgram = currentProgram
        )
    }

    internal fun mergeChannel(
        existing: List<Channel>,
        channel: Channel,
        maxEntries: Int = MAX_RECENT
    ): List<Channel> {
        if (channel.streamUrl.isBlank()) return existing
        val updated = ArrayList<Channel>(existing.size + 1)
        updated.add(channel)
        for (item in existing) {
            if (item.streamUrl != channel.streamUrl) {
                updated.add(item)
            }
        }
        return if (updated.size > maxEntries) updated.subList(0, maxEntries) else updated
    }

    private fun save(context: Context, list: List<Channel>) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CHANNELS, gson.toJson(list)).apply()
    }
}
