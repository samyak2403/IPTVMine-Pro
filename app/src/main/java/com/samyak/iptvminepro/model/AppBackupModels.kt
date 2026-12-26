package com.samyak.iptvminepro.model

import com.samyak.iptvminepro.provider.FavouriteItem
import com.samyak.player.WatchHistoryEntry

enum class BackupRestoreMode {
    MERGE,
    REPLACE
}

data class AppBackupSettings(
    val themeMode: String? = null,
    val blackTheme: Boolean? = null,
    val uiMode: String? = null,
    val startupTab: String? = null,
    val tvColumns: Int? = null,
    val movieColumns: Int? = null,
    val categoryViewMode: String? = null,
    val categoryCardStyle: String? = null,
    val detailBackgroundMode: String? = null,
    val tmdbApiKey: String? = null,
    val dnsMode: String? = null,
    val customDohUrl: String? = null
) {
    fun hasAnySetting(): Boolean =
        themeMode != null ||
            blackTheme != null ||
            uiMode != null ||
            startupTab != null ||
            tvColumns != null ||
            movieColumns != null ||
            categoryViewMode != null ||
            categoryCardStyle != null ||
            detailBackgroundMode != null ||
            tmdbApiKey != null ||
            dnsMode != null ||
            customDohUrl != null
}

data class AppBackup(
    val format: String = FORMAT_ID,
    val version: Int = CURRENT_VERSION,
    val exportedAt: Long = System.currentTimeMillis(),
    val appVersion: String = "",
    val providers: List<Provider> = emptyList(),
    val selectedVegaProviderUrl: String = "",
    val installedExtensions: List<String> = emptyList(),
    val playlists: List<UserPlaylist> = emptyList(),
    val favourites: List<FavouriteItem> = emptyList(),
    val watchHistory: List<WatchHistoryEntry> = emptyList(),
    val recentChannels: List<Channel> = emptyList(),
    val settings: AppBackupSettings = AppBackupSettings()
) {
    companion object {
        const val FORMAT_ID = "iptvmine_pro_backup"
        const val CURRENT_VERSION = 1
    }
}

data class BackupSummary(
    val providersCount: Int,
    val extensionsCount: Int,
    val playlistsCount: Int,
    val favouritesCount: Int,
    val watchHistoryCount: Int,
    val recentChannelsCount: Int,
    val hasSettings: Boolean,
    val exportedAt: Long = 0L,
    val appVersion: String = ""
)
