package com.samyak.iptvminepro

import com.samyak.iptvminepro.model.Provider
import com.samyak.iptvminepro.model.ProviderType
import com.samyak.iptvminepro.model.VegaPost
import com.samyak.iptvminepro.model.VegaProvider
import com.samyak.iptvminepro.provider.VegaStreamFallbackEngine
import com.samyak.iptvminepro.ui.viewmodel.HomeViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionLoadingLogicTest {

    @Test
    fun `orderProvidersByPreference puts preferred provider first and keeps others`() {
        val p1 = Provider(title = "Repo A", url = "https://example.com/a", type = ProviderType.VEGA)
        val p2 = Provider(title = "Repo B", url = "https://example.com/b", type = ProviderType.VEGA)
        val p3 = Provider(title = "Repo C", url = "https://example.com/c", type = ProviderType.VEGA)

        val ordered = HomeViewModel.orderProvidersByPreference(listOf(p1, p2, p3), "https://example.com/b")
        assertEquals(listOf(p2, p1, p3), ordered)

        val fallbackOrder = HomeViewModel.orderProvidersByPreference(listOf(p1, p2), "https://missing.example")
        assertEquals(listOf(p1, p2), fallbackOrder)
    }

    @Test
    fun `filterAndSortInstalledScrapers matches case-insensitively and prioritizes enabled scrapers`() {
        val manifest = listOf(
            VegaProvider(display_name = "DisabledExt", value = "disabledExt", version = "1.0", disabled = true),
            VegaProvider(display_name = "Vega", value = "vega", version = "1.0", disabled = false),
            VegaProvider(display_name = "NotInstalled", value = "other", version = "1.0", disabled = false),
            VegaProvider(display_name = "HDHub", value = "HDHub4u", version = "1.0", disabled = false)
        )

        val result = HomeViewModel.filterAndSortInstalledScrapers(
            manifest = manifest,
            installedExtensions = setOf("disabledExt", "vega", "hdhub4u ")
        )

        assertEquals(listOf("vega", "HDHub4u", "disabledExt"), result.map { it.value })
    }

    @Test
    fun `filterAndSortInstalledScrapers returns empty when nothing installed`() {
        val manifest = listOf(
            VegaProvider(display_name = "Vega", value = "vega", version = "1.0")
        )
        assertTrue(HomeViewModel.filterAndSortInstalledScrapers(manifest, emptySet()).isEmpty())
    }

    @Test
    fun `findBestMatchingPost rejects unrelated titles and noise-only matches`() {
        val darkPost = VegaPost(
            title = "Dark (Season 1) Hindi Dubbed 1080p",
            link = "/dark-season-1",
            image = ""
        )
        val luciferPost = VegaPost(
            title = "Lucifer (Season 1-6) Hindi-English 720p",
            link = "/lucifer",
            image = ""
        )

        assertNull(VegaStreamFallbackEngine.findBestMatchingPost("Lucifer", listOf(darkPost)))
        assertEquals(
            luciferPost,
            VegaStreamFallbackEngine.findBestMatchingPost("Lucifer [Hindi]", listOf(darkPost, luciferPost))
        )
    }

    @Test
    fun `appendUniquePosts appends fresh items, skips duplicates, and detects repeated pages`() {
        val p1 = VegaPost(title = "Movie 1", link = "/m1", image = "")
        val p2 = VegaPost(title = "Movie 2", link = "/m2", image = "")
        val p3 = VegaPost(title = "Movie 3", link = "/m3", image = "")
        val p4 = VegaPost(title = "Movie 4", link = "/m4", image = "")

        val (merged, hasNew) = HomeViewModel.appendUniquePosts(
            existing = listOf(p1, p2),
            incoming = listOf(p2, p3, p3, p4)
        )
        assertTrue(hasNew)
        assertEquals(listOf(p1, p2, p3, p4), merged)

        val (repeated, repeatedHasNew) = HomeViewModel.appendUniquePosts(
            existing = merged,
            incoming = listOf(p1, p2, p3, p4)
        )
        assertFalse(repeatedHasNew)
        assertEquals(merged, repeated)
    }
}
