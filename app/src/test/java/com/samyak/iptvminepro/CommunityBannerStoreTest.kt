package com.samyak.iptvminepro

import com.samyak.iptvminepro.ui.components.CommunityBannerStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityBannerStoreTest {

    @Test
    fun defaultBanners_containsMultipleUniqueHttpsEntries() {
        val banners = CommunityBannerStore.defaultBanners
        assertTrue(banners.size >= 2)
        assertEquals(banners.size, banners.map { it.id }.toSet().size)
        assertTrue(banners.all { it.title.isNotBlank() && it.url.startsWith("https://") })
    }

    @Test
    fun visibleBanners_filtersDismissedAndPreservesOrder() {
        val banners = CommunityBannerStore.defaultBanners
        val remaining = CommunityBannerStore.visibleBanners(banners, setOf("telegram"))
        assertEquals(banners.drop(1).map { it.id }, remaining.map { it.id })
    }

    @Test
    fun visibleBanners_returnsEmptyWhenAllDismissed() {
        val banners = CommunityBannerStore.defaultBanners
        val allIds = banners.map { it.id }.toSet()
        assertTrue(CommunityBannerStore.visibleBanners(banners, allIds).isEmpty())
    }
}
