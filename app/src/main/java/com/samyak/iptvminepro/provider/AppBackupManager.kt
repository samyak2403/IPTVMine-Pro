package com.samyak.iptvminepro.provider

import android.content.Context
import android.net.Uri
import com.samyak.iptvminepro.model.AppBackup
import com.samyak.iptvminepro.model.AppBackupSettings
import com.samyak.iptvminepro.model.BackupRestoreMode
import com.samyak.iptvminepro.model.BackupSummary
import com.samyak.iptvminepro.network.DnsMode
import com.samyak.iptvminepro.network.DnsPreferenceManager
import com.samyak.iptvminepro.ui.screens.settings.CategoryViewMode
import com.samyak.iptvminepro.ui.screens.settings.DetailBackgroundMode
import com.samyak.iptvminepro.ui.screens.settings.DetailBackgroundPreferenceManager
import com.samyak.iptvminepro.ui.screens.settings.GridLayoutPreferenceManager
import com.samyak.iptvminepro.ui.screens.settings.TmdbApiKeyPreferenceManager
import com.samyak.iptvminepro.ui.theme.AppThemeMode
import com.samyak.iptvminepro.ui.theme.ThemePreferenceManager
import com.samyak.iptvminepro.ui.theme.UiModePreferenceManager
import com.samyak.iptvminepro.utils.AppBackupUtils
import com.samyak.player.WatchHistoryRepository
import com.samyak.iptvminepro.provider.StartupTab
import com.samyak.iptvminepro.provider.StartupTabPreferenceManager
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Android SAF-backed manager for creating, exporting, reading, and restoring
 * JSON backups of IPTVMine Pro data and settings.
 *
 * Private Space PIN and hidden items are intentionally excluded for privacy.
 */
object AppBackupManager {
    private const val MAX_BACKUP_BYTES = 10 * 1024 * 1024

    fun createBackup(context: Context): AppBackup {
        val appContext = context.applicationContext
        val providerRepo = ProviderRepository(appContext)
        val extensionRepo = ExtensionRepository.getInstance(appContext)

        val appVersion = try {
            appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName.orEmpty()
        } catch (_: Exception) {
            ""
        }

        val settings = AppBackupSettings(
            themeMode = ThemePreferenceManager.getThemeMode(appContext).key,
            blackTheme = ThemePreferenceManager.isBlackTheme(appContext),
            uiMode = UiModePreferenceManager.getUiMode(appContext),
            startupTab = StartupTabPreferenceManager.getStartupTab(appContext).key,
            tvColumns = GridLayoutPreferenceManager.getTvColumns(appContext),
            movieColumns = GridLayoutPreferenceManager.getMovieColumns(appContext),
            categoryViewMode = GridLayoutPreferenceManager.getCategoryViewMode(appContext).name,
            categoryCardStyle = GridLayoutPreferenceManager.getCategoryCardStyle(appContext).name,
            detailBackgroundMode = DetailBackgroundPreferenceManager.getMode(appContext).key,
            tmdbApiKey = TmdbApiKeyPreferenceManager.getApiKey(appContext),
            dnsMode = DnsPreferenceManager.getMode(appContext).key,
            customDohUrl = DnsPreferenceManager.getCustomUrl(appContext)
        )

        return AppBackup(
            exportedAt = System.currentTimeMillis(),
            appVersion = appVersion,
            providers = providerRepo.getProviders(),
            selectedVegaProviderUrl = providerRepo.getSelectedVegaProviderUrl(),
            installedExtensions = extensionRepo.getInstalledExtensions().sorted(),
            playlists = PlaylistRepository.getPlaylists(appContext),
            favourites = FavouritesRepository.getFavourites(appContext),
            watchHistory = WatchHistoryRepository.getWatchHistory(appContext),
            recentChannels = RecentChannelsRepository.getRecentChannels(appContext),
            settings = settings
        )
    }

    fun getCurrentSummary(context: Context): BackupSummary =
        AppBackupUtils.summarize(createBackup(context))

    fun exportToUri(context: Context, uri: Uri): Result<BackupSummary> {
        val appContext = context.applicationContext
        return try {
            val backup = createBackup(appContext)
            val json = AppBackupUtils.toJson(backup)
            val out = appContext.contentResolver.openOutputStream(uri)
                ?: return Result.failure(IllegalStateException("Could not open selected destination file"))
            out.use { stream ->
                stream.write(json.toByteArray(StandardCharsets.UTF_8))
                stream.flush()
            }
            Result.success(AppBackupUtils.summarize(backup))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun readFromUri(context: Context, uri: Uri): Result<AppBackup> {
        val appContext = context.applicationContext
        return try {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: return Result.failure(IllegalStateException("Could not open selected backup file"))
            val bytes = input.use { stream ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(chunk)
                    if (read == -1) break
                    total += read
                    if (total > MAX_BACKUP_BYTES) {
                        return Result.failure(IllegalArgumentException("Backup file is too large (max 10 MB)"))
                    }
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            }
            val json = String(bytes, StandardCharsets.UTF_8)
            AppBackupUtils.parseBackup(json)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun restore(
        context: Context,
        backup: AppBackup,
        mode: BackupRestoreMode
    ): BackupSummary {
        val appContext = context.applicationContext
        val providerRepo = ProviderRepository(appContext)
        val extensionRepo = ExtensionRepository.getInstance(appContext)

        when (mode) {
            BackupRestoreMode.MERGE -> {
                val mergedProviders = AppBackupUtils.mergeProviders(
                    providerRepo.getProviders(),
                    backup.providers
                )
                providerRepo.replaceProviders(mergedProviders)
                if (backup.selectedVegaProviderUrl.isNotBlank() &&
                    providerRepo.getSelectedVegaProviderUrl().isBlank()
                ) {
                    providerRepo.setSelectedVegaProviderUrl(backup.selectedVegaProviderUrl)
                }

                extensionRepo.replaceInstalledExtensions(
                    AppBackupUtils.mergeExtensions(
                        extensionRepo.getInstalledExtensions(),
                        backup.installedExtensions
                    )
                )
                PlaylistRepository.replacePlaylists(
                    appContext,
                    AppBackupUtils.mergePlaylists(
                        PlaylistRepository.getPlaylists(appContext),
                        backup.playlists
                    )
                )
                FavouritesRepository.replaceFavourites(
                    appContext,
                    AppBackupUtils.mergeFavourites(
                        FavouritesRepository.getFavourites(appContext),
                        backup.favourites
                    )
                )
                WatchHistoryRepository.replaceHistory(
                    appContext,
                    AppBackupUtils.mergeWatchHistory(
                        WatchHistoryRepository.getWatchHistory(appContext),
                        backup.watchHistory
                    )
                )
                RecentChannelsRepository.replaceRecentChannels(
                    appContext,
                    AppBackupUtils.mergeRecentChannels(
                        RecentChannelsRepository.getRecentChannels(appContext),
                        backup.recentChannels
                    )
                )
            }

            BackupRestoreMode.REPLACE -> {
                providerRepo.replaceProviders(backup.providers)
                providerRepo.setSelectedVegaProviderUrl(backup.selectedVegaProviderUrl)
                extensionRepo.replaceInstalledExtensions(backup.installedExtensions.toSet())
                PlaylistRepository.replacePlaylists(appContext, backup.playlists)
                FavouritesRepository.replaceFavourites(appContext, backup.favourites)
                WatchHistoryRepository.replaceHistory(appContext, backup.watchHistory)
                RecentChannelsRepository.replaceRecentChannels(appContext, backup.recentChannels)
            }
        }

        applySettings(appContext, backup.settings)
        return AppBackupUtils.summarize(backup)
    }

    private fun applySettings(context: Context, settings: AppBackupSettings) {
        settings.themeMode?.let {
            ThemePreferenceManager.setThemeMode(context, AppThemeMode.fromKey(it))
        }
        settings.blackTheme?.let {
            ThemePreferenceManager.setBlackTheme(context, it)
        }
        settings.uiMode?.let { mode ->
            val normalized = when (mode) {
                UiModePreferenceManager.MODE_TV,
                UiModePreferenceManager.MODE_MOBILE,
                UiModePreferenceManager.MODE_AUTO -> mode
                else -> UiModePreferenceManager.MODE_AUTO
            }
            UiModePreferenceManager.setUiMode(context, normalized)
        }
        settings.startupTab?.let {
            StartupTabPreferenceManager.setStartupTab(context, StartupTab.fromKey(it))
        }
        settings.tvColumns?.let {
            GridLayoutPreferenceManager.setTvColumns(context, it)
        }
        settings.movieColumns?.let {
            GridLayoutPreferenceManager.setMovieColumns(context, it)
        }
        settings.categoryViewMode?.let { raw ->
            val viewMode = runCatching { CategoryViewMode.valueOf(raw) }
                .getOrDefault(CategoryViewMode.GRID)
            GridLayoutPreferenceManager.setCategoryViewMode(context, viewMode)
        }
        settings.categoryCardStyle?.let { raw ->
            GridLayoutPreferenceManager.setCategoryCardStyle(
                context,
                GridLayoutPreferenceManager.parseCategoryCardStyle(raw)
            )
        }
        settings.detailBackgroundMode?.let {
            DetailBackgroundPreferenceManager.setMode(context, DetailBackgroundMode.fromKey(it))
        }
        settings.tmdbApiKey?.let {
            TmdbApiKeyPreferenceManager.setApiKey(context, it)
        }
        settings.customDohUrl?.let { rawUrl ->
            if (rawUrl.isBlank()) {
                DnsPreferenceManager.setCustomUrl(context, "")
            } else {
                DnsPreferenceManager.validateCustomDohUrl(rawUrl)?.let { validUrl ->
                    DnsPreferenceManager.setCustomUrl(context, validUrl)
                }
            }
        }
        settings.dnsMode?.let {
            DnsPreferenceManager.setMode(context, DnsMode.fromKey(it))
        }
    }
}
