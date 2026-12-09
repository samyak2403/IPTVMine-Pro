package com.samyak.iptvminepro

import com.vertex.providerengine.VertexProviderEngine
import com.vertex.providerengine.models.CatalogItem
import com.vertex.providerengine.models.DiscoveryReport
import com.vertex.providerengine.models.MediaPost
import com.vertex.providerengine.models.ProviderInfo
import com.vertex.providerengine.models.ProviderStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VertexEngineIntegrationTest {

    @Test
    fun `vertex engine stores config and serves catalog and posts for home screen`() = runBlocking {
        val engine = VertexProviderEngine.createInMemory(allowLoopbackForTesting = true)
        val report = DiscoveryReport(
            providerInfo = ProviderInfo(
                id = "example_site",
                name = "Example",
                baseUrl = "https://example.org",
                normalizedDomain = "example.org",
                status = ProviderStatus.ACTIVE
            ),
            normalizedBaseUrl = "https://example.org",
            adapterId = "generic_dynamic",
            catalogs = listOf(
                CatalogItem(
                    id = "all_items",
                    title = "Home",
                    category = "Home",
                    filter = "https://example.org",
                    isHome = true
                )
            ),
            initialPosts = listOf(
                MediaPost(
                    id = "p1",
                    title = "Sample Movie",
                    contentUrl = "https://example.org/watch/1"
                )
            ),
            isSupported = true
        )

        val config = engine.discoveryEngine.toProviderConfig(report)
        engine.configStore.save(config)
        val provider = engine.registry.registerFromConfig(config)

        assertEquals(1, engine.configStore.getAll().size)
        val catalogs = provider.getCatalog().data.orEmpty()
        assertTrue(catalogs.any { it.isHome })
        assertEquals("Sample Movie", config.lastReport?.initialPosts?.firstOrNull()?.title)
    }
}
