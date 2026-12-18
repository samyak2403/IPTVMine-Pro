package com.samyak.iptvminepro

import com.samyak.iptvminepro.model.ProviderLabelSource
import com.samyak.iptvminepro.model.ProviderType
import com.samyak.iptvminepro.utils.ProviderLabelResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderLabelResolverTest {

    @Test
    fun `resolves GitHub raw and repo owners automatically`() {
        val vertex = ProviderLabelResolver.resolve(
            url = "https://raw.githubusercontent.com/vertex2029/vega-providers/refs/heads/main/manifest.json",
            type = ProviderType.VEGA
        )
        assertEquals("VERTEX", vertex.badgeText)
        assertEquals("Vertex", vertex.displayName)
        assertEquals(ProviderLabelSource.REPOSITORY_OWNER, vertex.source)

        val vega = ProviderLabelResolver.resolve(
            url = "https://raw.githubusercontent.com/vega-org/vega-providers/refs/heads/main/manifest.json",
            type = ProviderType.VEGA
        )
        assertEquals("VEGA", vega.badgeText)
        assertEquals("Vega", vega.displayName)
        assertEquals(0xFF8B5CF6L, vega.accentHex)

        val samyak = ProviderLabelResolver.resolve(
            url = "https://github.com/samyak2403/IPTVMine-Pro",
            type = ProviderType.VEGA
        )
        assertEquals("SAMYAK", samyak.badgeText)
        assertEquals(ProviderLabelSource.REPOSITORY_OWNER, samyak.source)
    }

    @Test
    fun `resolves jsDelivr, github_io, and at-identifiers`() {
        val jsdelivr = ProviderLabelResolver.resolve(
            url = "https://cdn.jsdelivr.net/gh/vega-org/vega-providers@main/manifest.json",
            type = ProviderType.VEGA
        )
        assertEquals("VEGA", jsdelivr.badgeText)

        val pages = ProviderLabelResolver.resolve(
            url = "https://iptv-org.github.io/iptv/index.m3u",
            type = ProviderType.IPTV
        )
        assertEquals("IPTV", pages.badgeText)
        assertEquals(0xFF26A69AL, pages.accentHex)

        val handle = ProviderLabelResolver.resolve(
            url = "@vertex2029",
            type = ProviderType.VEGA
        )
        assertEquals("VERTEX", handle.badgeText)
        assertEquals(ProviderLabelSource.IDENTIFIER, handle.source)
    }

    @Test
    fun `resolves standard domains and ccTLDs while ignoring generic subdomains`() {
        val domain = ProviderLabelResolver.resolve(
            url = "https://cdn.moviesmod.co.in/urls.json",
            type = ProviderType.VEGA
        )
        assertEquals("MOVIESMOD", domain.badgeText)
        assertEquals(ProviderLabelSource.HOST_DOMAIN, domain.source)

        val ipFallback = ProviderLabelResolver.resolve(
            url = "http://192.168.1.50:8080/sports/playlist.m3u",
            type = ProviderType.IPTV
        )
        assertEquals("SPORTS", ipFallback.badgeText)
        assertEquals(ProviderLabelSource.PATH_SEGMENT, ipFallback.source)
    }

    @Test
    fun `falls back to provider type when URL is empty or has no descriptive segment`() {
        val empty = ProviderLabelResolver.resolve(url = "", type = ProviderType.VEGA)
        assertEquals("VEGA", empty.badgeText)
        assertEquals(ProviderLabelSource.TYPE_FALLBACK, empty.source)

        val ipOnly = ProviderLabelResolver.resolve(url = "http://127.0.0.1/v2/12345", type = ProviderType.IPTV)
        assertEquals("IPTV", ipOnly.badgeText)
        assertEquals(ProviderLabelSource.TYPE_FALLBACK, ipOnly.source)
        assertTrue(ipOnly.badgeText.isNotEmpty())
    }
}
