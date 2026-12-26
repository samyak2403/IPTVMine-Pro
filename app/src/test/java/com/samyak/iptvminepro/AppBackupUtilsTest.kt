package com.samyak.iptvminepro

import com.samyak.iptvminepro.model.AppBackup
import com.samyak.iptvminepro.model.AppBackupSettings
import com.samyak.iptvminepro.model.Channel
import com.samyak.iptvminepro.model.Provider
import com.samyak.iptvminepro.model.ProviderType
import com.samyak.iptvminepro.model.UserPlaylist
import com.samyak.iptvminepro.provider.FavouriteItem
import com.samyak.iptvminepro.utils.AppBackupUtils
import com.samyak.player.WatchHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppBackupUtilsTest {

    @Test
    fun `toJson and parseBackup round-trip preserves all fields`() {
        val original = AppBackup(
            exportedAt = 1_700_000_000_000L,
            appVersion = "1.2.0",
            providers = listOf(
                Provider("Live List", "https://example.com/list.m3u", isActive = true, type = ProviderType.IPTV),
                Provider("Vega Repo", "https://example.com/repo.json", isActive = true, type = ProviderType.VEGA)
            ),
            selectedVegaProviderUrl = "https://example.com/repo.json",
            installedExtensions = listOf("modflix", "vega"),
            playlists = listOf(UserPlaylist(id = "p1", name = "Favorites", iconKey = "star", createdAt = 100L)),
            favourites = listOf(
                FavouriteItem("Movie A", "https://example.com/a", "https://cdn/a.jpg", "movie", "https://example.com/repo.json", "modflix", 200L)
            ),
            watchHistory = listOf(
                WatchHistoryEntry("Movie B", "https://example.com/b", "https://cdn/b.m3u8", "https://cdn/b.jpg", "https://example.com/repo.json", "modflix", 5000L, 10000L, 300L)
            ),
            recentChannels = listOf(
                Channel("News HD", "https://cdn/news.png", "https://stream/news.m3u8", category = "News", tvgId = "news.1")
            ),
            settings = AppBackupSettings(
                themeMode = "dark",
                blackTheme = true,
                uiMode = "MOBILE",
                startupTab = "MOVIES",
                tvColumns = 3,
                movieColumns = 2,
                categoryViewMode = "LIST",
                categoryCardStyle = "BANNER",
                detailBackgroundMode = "image",
                tmdbApiKey = "abc123",
                dnsMode = "cloudflare",
                customDohUrl = ""
            )
        )

        val json = AppBackupUtils.toJson(original)
        val parsed = AppBackupUtils.parseBackup(json)
        assertTrue(parsed.isSuccess)

        val restored = parsed.getOrThrow()
        assertEquals(AppBackup.FORMAT_ID, restored.format)
        assertEquals(AppBackup.CURRENT_VERSION, restored.version)
        assertEquals(original.exportedAt, restored.exportedAt)
        assertEquals(original.appVersion, restored.appVersion)
        assertEquals(original.providers, restored.providers)
        assertEquals(original.selectedVegaProviderUrl, restored.selectedVegaProviderUrl)
        assertEquals(original.installedExtensions, restored.installedExtensions)
        assertEquals(original.playlists, restored.playlists)
        assertEquals(original.favourites, restored.favourites)
        assertEquals(original.watchHistory, restored.watchHistory)
        assertEquals(original.recentChannels, restored.recentChannels)
        assertEquals(original.settings, restored.settings)
    }

    @Test
    fun `parseBackup rejects blank invalid format and unsupported version`() {
        assertTrue(AppBackupUtils.parseBackup("").isFailure)
        assertTrue(AppBackupUtils.parseBackup("   ").isFailure)
        assertTrue(AppBackupUtils.parseBackup("not json").isFailure)
        assertTrue(AppBackupUtils.parseBackup("[1,2,3]").isFailure)
        assertTrue(AppBackupUtils.parseBackup("""{"format":"other","version":1}""").isFailure)
        assertTrue(AppBackupUtils.parseBackup("""{"format":"iptvmine_pro_backup","version":99}""").isFailure)
        assertTrue(AppBackupUtils.parseBackup("""{"format":"iptvmine_pro_backup","version":0}""").isFailure)
    }

    @Test
    fun `parseBackup handles missing fields and filters blank keys safely`() {
        val partialJson = """
            {
              "format": "iptvmine_pro_backup",
              "version": 1,
              "providers": [{"title": "Valid", "url": "https://a.com/1.m3u"}, {"title": "Empty", "url": "  "}],
              "installedExtensions": ["ext1", "", null, "ext1"],
              "playlists": [{"name": "Weekend"}, {"name": "   "}],
              "favourites": [{"title": "Fav", "link": "https://m.com/1#ep2"}],
              "watchHistory": [{"title": "Hist", "link": "https://m.com/h"}],
              "recentChannels": [{"name": "Ch", "streamUrl": "https://tv/1.m3u8"}, {"name": "Bad", "streamUrl": ""}]
            }
        """.trimIndent()

        val parsed = AppBackupUtils.parseBackup(partialJson).getOrThrow()
        assertEquals(1, parsed.providers.size)
        assertEquals(ProviderType.IPTV, parsed.providers.first().safeType)
        assertEquals(listOf("ext1"), parsed.installedExtensions)
        assertEquals(1, parsed.playlists.size)
        assertEquals("https://m.com/1", parsed.favourites.first().link)
        assertEquals(1, parsed.watchHistory.size)
        assertEquals(1, parsed.recentChannels.size)
        assertFalse(parsed.settings.hasAnySetting())
    }

    @Test
    fun `merge helpers deduplicate order and respect caps`() {
        val p1 = Provider("A", "https://a.com")
        val p2 = Provider("B", "https://b.com")
        val mergedProviders = AppBackupUtils.mergeProviders(listOf(p1), listOf(Provider("A-dup", "https://a.com"), p2))
        assertEquals(listOf(p1, p2), mergedProviders)

        assertEquals(
            setOf("ext1", "ext2"),
            AppBackupUtils.mergeExtensions(setOf("ext1"), listOf("ext1", "ext2", "  "))
        )

        val pl1 = UserPlaylist("1", "One")
        val pl2 = UserPlaylist("2", "Two")
        assertEquals(listOf(pl1, pl2), AppBackupUtils.mergePlaylists(listOf(pl1), listOf(UserPlaylist("1", "Dup"), pl2)))

        val f1 = FavouriteItem("A", "https://x/1", "", "movie", "", "", 1L)
        val f2 = FavouriteItem("B", "https://x/2", "", "movie", "", "", 2L)
        assertEquals(listOf(f1, f2), AppBackupUtils.mergeFavourites(listOf(f1), listOf(FavouriteItem("A2", "https://x/1#frag", "", "movie", "", "", 3L), f2)))

        val hOld = WatchHistoryEntry("Old", "https://h/1", "", "", "", "", 10L, 100L, 100L)
        val hNew = WatchHistoryEntry("New", "https://h/1", "", "", "", "", 50L, 100L, 500L)
        val hOther = WatchHistoryEntry("Other", "https://h/2", "", "", "", "", 20L, 100L, 300L)
        assertEquals(
            listOf(hNew, hOther),
            AppBackupUtils.mergeWatchHistory(listOf(hOld), listOf(hNew, hOther), maxEntries = 2)
        )

        val c1 = Channel("C1", "", "https://tv/1")
        val c2 = Channel("C2", "", "https://tv/2")
        val c3 = Channel("C3", "", "https://tv/3")
        assertEquals(
            listOf(c1, c2),
            AppBackupUtils.mergeRecentChannels(listOf(c1), listOf(c1, c2, c3), maxEntries = 2)
        )
    }

    @Test
    fun `buildDefaultFileName and summarize return expected values`() {
        val name = AppBackupUtils.buildDefaultFileName(1_700_000_000_000L)
        assertTrue(Regex("""^IPTVMinePro-backup-\d{4}-\d{2}-\d{2}\.json$""").matches(name))

        val summary = AppBackupUtils.summarize(
            AppBackup(
                appVersion = "1.2.0",
                providers = listOf(Provider("A", "https://a.com")),
                installedExtensions = listOf("e1", "e2"),
                settings = AppBackupSettings(themeMode = "dark")
            )
        )
        assertEquals(1, summary.providersCount)
        assertEquals(2, summary.extensionsCount)
        assertEquals(0, summary.playlistsCount)
        assertTrue(summary.hasSettings)
        assertEquals("1.2.0", summary.appVersion)
    }
}
