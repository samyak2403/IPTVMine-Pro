package com.samyak.iptvminepro.utils

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.samyak.iptvminepro.model.AppBackup
import com.samyak.iptvminepro.model.AppBackupSettings
import com.samyak.iptvminepro.model.BackupSummary
import com.samyak.iptvminepro.model.Channel
import com.samyak.iptvminepro.model.Provider
import com.samyak.iptvminepro.model.ProviderType
import com.samyak.iptvminepro.model.UserPlaylist
import com.samyak.iptvminepro.provider.FavouriteItem
import com.samyak.player.WatchHistoryEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Pure JVM serializer, validator, and merge engine for JSON backups.
 */
object AppBackupUtils {
    private val prettyGson: Gson = GsonBuilder().setPrettyPrinting().create()

    private class RawAppBackup {
        var format: String? = null
        var version: Int? = null
        var exportedAt: Long? = null
        var appVersion: String? = null
        var providers: List<RawProvider?>? = null
        var selectedVegaProviderUrl: String? = null
        var installedExtensions: List<String?>? = null
        var playlists: List<RawPlaylist?>? = null
        var favourites: List<RawFavourite?>? = null
        var watchHistory: List<RawWatchHistory?>? = null
        var recentChannels: List<RawChannel?>? = null
        var settings: AppBackupSettings? = null
    }

    private class RawProvider {
        var title: String? = null
        var url: String? = null
        var userAgent: String? = null
        var isActive: Boolean? = null
        var channelCount: Int? = null
        var type: String? = null
    }

    private class RawPlaylist {
        var id: String? = null
        var name: String? = null
        var iconKey: String? = null
        var createdAt: Long? = null
    }

    private class RawFavourite {
        var title: String? = null
        var link: String? = null
        var imageUrl: String? = null
        var type: String? = null
        var providerUrl: String? = null
        var scraperValue: String? = null
        var addedAt: Long? = null
    }

    private class RawWatchHistory {
        var title: String? = null
        var link: String? = null
        var streamUrl: String? = null
        var imageUrl: String? = null
        var providerUrl: String? = null
        var scraperValue: String? = null
        var position: Long? = null
        var duration: Long? = null
        var lastWatched: Long? = null
    }

    private class RawChannel {
        var name: String? = null
        var logoUrl: String? = null
        var streamUrl: String? = null
        var streamType: String? = null
        var category: String? = null
        var team1: String? = null
        var team2: String? = null
        var status: String? = null
        var startTime: String? = null
        var tvgId: String? = null
    }

    fun toJson(backup: AppBackup): String = prettyGson.toJson(backup)

    fun parseBackup(json: String): Result<AppBackup> {
        if (json.isBlank()) {
            return Result.failure(IllegalArgumentException("Backup file is empty"))
        }
        return try {
            val element = JsonParser.parseString(json)
            if (!element.isJsonObject) {
                return Result.failure(IllegalArgumentException("Invalid backup file format"))
            }
            val raw = prettyGson.fromJson(element, RawAppBackup::class.java)
                ?: return Result.failure(IllegalArgumentException("Invalid backup file content"))

            if (raw.format != AppBackup.FORMAT_ID) {
                return Result.failure(IllegalArgumentException("Unrecognized backup format"))
            }
            val version = raw.version ?: 0
            if (version <= 0 || version > AppBackup.CURRENT_VERSION) {
                return Result.failure(IllegalArgumentException("Unsupported backup version: $version"))
            }

            val providers = raw.providers.orEmpty().mapNotNull { item ->
                val url = item?.url?.trim().orEmpty()
                if (url.isEmpty()) return@mapNotNull null
                val parsedType = item?.type?.let { typeName ->
                    runCatching { ProviderType.valueOf(typeName) }.getOrNull()
                } ?: ProviderType.IPTV
                Provider(
                    title = item?.title?.trim().orEmpty().ifEmpty { url },
                    url = url,
                    userAgent = item?.userAgent,
                    isActive = item?.isActive ?: true,
                    channelCount = (item?.channelCount ?: 0).coerceAtLeast(0),
                    type = parsedType
                )
            }.distinctBy { it.url }

            val extensions = raw.installedExtensions.orEmpty()
                .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
                .distinct()

            val playlists = raw.playlists.orEmpty().mapNotNull { item ->
                val name = item?.name?.trim().orEmpty()
                if (name.isEmpty()) return@mapNotNull null
                UserPlaylist(
                    id = item?.id?.trim().orEmpty().ifEmpty { UUID.randomUUID().toString() },
                    name = name,
                    iconKey = item?.iconKey?.trim().orEmpty().ifEmpty { "playlist" },
                    createdAt = item?.createdAt ?: System.currentTimeMillis()
                )
            }.distinctBy { it.id }

            val favourites = raw.favourites.orEmpty().mapNotNull { item ->
                val link = item?.link?.substringBefore('#')?.trim().orEmpty()
                if (link.isEmpty()) return@mapNotNull null
                FavouriteItem(
                    title = item?.title?.trim().orEmpty(),
                    link = link,
                    imageUrl = item?.imageUrl?.trim().orEmpty(),
                    type = item?.type?.trim().orEmpty(),
                    providerUrl = item?.providerUrl?.trim().orEmpty(),
                    scraperValue = item?.scraperValue?.trim().orEmpty(),
                    addedAt = item?.addedAt ?: System.currentTimeMillis()
                )
            }.distinctBy { it.link }

            val watchHistory = raw.watchHistory.orEmpty().mapNotNull { item ->
                val link = item?.link?.trim().orEmpty()
                if (link.isEmpty()) return@mapNotNull null
                WatchHistoryEntry(
                    title = item?.title?.trim().orEmpty(),
                    link = link,
                    streamUrl = item?.streamUrl?.trim().orEmpty(),
                    imageUrl = item?.imageUrl?.trim().orEmpty(),
                    providerUrl = item?.providerUrl?.trim().orEmpty(),
                    scraperValue = item?.scraperValue?.trim().orEmpty(),
                    position = (item?.position ?: 0L).coerceAtLeast(0L),
                    duration = (item?.duration ?: 0L).coerceAtLeast(0L),
                    lastWatched = item?.lastWatched ?: 0L
                )
            }

            val recentChannels = raw.recentChannels.orEmpty().mapNotNull { item ->
                val streamUrl = item?.streamUrl?.trim().orEmpty()
                if (streamUrl.isEmpty()) return@mapNotNull null
                Channel(
                    name = item?.name?.trim().orEmpty(),
                    logoUrl = item?.logoUrl?.trim().orEmpty(),
                    streamUrl = streamUrl,
                    streamType = item?.streamType?.trim().orEmpty().ifEmpty { "HTTP" },
                    category = item?.category?.trim().orEmpty().ifEmpty { "Uncategorized" },
                    team1 = item?.team1?.trim().orEmpty(),
                    team2 = item?.team2?.trim().orEmpty(),
                    status = item?.status?.trim().orEmpty().ifEmpty { "UNKNOWN" },
                    startTime = item?.startTime?.trim().orEmpty(),
                    drmConfig = null,
                    tvgId = item?.tvgId?.trim().orEmpty()
                )
            }.distinctBy { it.streamUrl }

            Result.success(
                AppBackup(
                    format = AppBackup.FORMAT_ID,
                    version = version,
                    exportedAt = raw.exportedAt ?: 0L,
                    appVersion = raw.appVersion?.trim().orEmpty(),
                    providers = providers,
                    selectedVegaProviderUrl = raw.selectedVegaProviderUrl?.trim().orEmpty(),
                    installedExtensions = extensions,
                    playlists = playlists,
                    favourites = favourites,
                    watchHistory = watchHistory,
                    recentChannels = recentChannels,
                    settings = raw.settings ?: AppBackupSettings()
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Failed to parse backup JSON: ${e.message}", e))
        }
    }

    fun summarize(backup: AppBackup): BackupSummary = BackupSummary(
        providersCount = backup.providers.size,
        extensionsCount = backup.installedExtensions.size,
        playlistsCount = backup.playlists.size,
        favouritesCount = backup.favourites.size,
        watchHistoryCount = backup.watchHistory.size,
        recentChannelsCount = backup.recentChannels.size,
        hasSettings = backup.settings.hasAnySetting(),
        exportedAt = backup.exportedAt,
        appVersion = backup.appVersion
    )

    fun buildDefaultFileName(nowMillis: Long = System.currentTimeMillis()): String {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))
        return "IPTVMinePro-backup-$date.json"
    }

    fun mergeProviders(existing: List<Provider>, incoming: List<Provider>): List<Provider> {
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<Provider>()
        for (provider in existing + incoming) {
            val url = provider.url.trim()
            if (url.isNotEmpty() && seen.add(url)) {
                result.add(provider.copy(url = url))
            }
        }
        return result
    }

    fun mergeExtensions(existing: Set<String>, incoming: List<String>): Set<String> {
        val result = LinkedHashSet<String>()
        existing.map { it.trim() }.filter { it.isNotEmpty() }.forEach(result::add)
        incoming.map { it.trim() }.filter { it.isNotEmpty() }.forEach(result::add)
        return result
    }

    fun mergePlaylists(existing: List<UserPlaylist>, incoming: List<UserPlaylist>): List<UserPlaylist> {
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<UserPlaylist>()
        for (playlist in existing + incoming) {
            if (playlist.id.isNotBlank() && playlist.name.isNotBlank() && seen.add(playlist.id)) {
                result.add(playlist)
            }
        }
        return result
    }

    fun mergeFavourites(existing: List<FavouriteItem>, incoming: List<FavouriteItem>): List<FavouriteItem> {
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<FavouriteItem>()
        for (item in existing + incoming) {
            val key = item.link.substringBefore('#').trim()
            if (key.isNotEmpty() && seen.add(key)) {
                result.add(item.copy(link = key))
            }
        }
        return result
    }

    fun mergeWatchHistory(
        existing: List<WatchHistoryEntry>,
        incoming: List<WatchHistoryEntry>,
        maxEntries: Int = 100
    ): List<WatchHistoryEntry> {
        val byLink = LinkedHashMap<String, WatchHistoryEntry>()
        for (entry in existing + incoming) {
            val link = entry.link.trim()
            if (link.isEmpty()) continue
            val current = byLink[link]
            if (current == null || entry.lastWatched > current.lastWatched) {
                byLink[link] = entry.copy(link = link)
            }
        }
        return byLink.values
            .sortedByDescending { it.lastWatched }
            .take(maxEntries.coerceAtLeast(0))
    }

    fun mergeRecentChannels(
        existing: List<Channel>,
        incoming: List<Channel>,
        maxEntries: Int = 20
    ): List<Channel> {
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<Channel>()
        for (channel in existing + incoming) {
            val url = channel.streamUrl.trim()
            if (url.isNotEmpty() && seen.add(url)) {
                result.add(channel.copy(streamUrl = url))
            }
        }
        return result.take(maxEntries.coerceAtLeast(0))
    }
}
