package com.samyak.iptvminepro.provider

import android.content.Context
import com.samyak.iptvminepro.network.DnsPreferenceManager
import com.vertex.providerengine.VertexProviderEngine
import com.vertex.providerengine.discovery.AndroidSandboxedWebViewRenderer
import com.vertex.providerengine.network.HttpClientFactory
import com.vertex.providerengine.network.RequestManager
import com.vertex.providerengine.provider.ProviderDiscoveryEngine
import com.vertex.providerengine.provider.ProviderFactory
import com.vertex.providerengine.provider.ProviderRegistry
import com.vertex.providerengine.storage.ProviderConfigStore
import okhttp3.OkHttpClient

class VertexEngineInstance(
    val httpClient: OkHttpClient,
    val playbackHttpClient: OkHttpClient,
    val configStore: ProviderConfigStore,
    val requestManager: RequestManager,
    val providerFactory: ProviderFactory,
    val registry: ProviderRegistry,
    val discoveryEngine: ProviderDiscoveryEngine
)

object VertexEngineManager {
    @Volatile
    private var instance: VertexEngineInstance? = null

    fun getInstance(context: Context): VertexEngineInstance {
        return instance ?: synchronized(this) {
            instance ?: createWithAppDns(context.applicationContext).also { instance = it }
        }
    }

    private fun createWithAppDns(appContext: Context): VertexEngineInstance {
        val base = VertexProviderEngine.create(appContext)
        val httpClient = HttpClientFactory.create(
            connectTimeoutSeconds = 25L,
            readTimeoutSeconds = 30L,
            writeTimeoutSeconds = 20L,
            customDns = DnsPreferenceManager.getDns(appContext)
        )
        val playbackHttpClient = HttpClientFactory.createPlaybackClient(httpClient, allowHttp = true)
        val requestManager = RequestManager(httpClient = httpClient, cache = base.cache)
        val spaRenderer = AndroidSandboxedWebViewRenderer(appContext)
        val factory = ProviderFactory(
            requestManager = requestManager,
            spaRenderer = spaRenderer
        )
        val registry = ProviderRegistry(factory = factory)
        val discovery = ProviderDiscoveryEngine(
            requestManager = requestManager,
            providerFactory = factory,
            spaRenderer = spaRenderer
        )
        return VertexEngineInstance(
            httpClient = httpClient,
            playbackHttpClient = playbackHttpClient,
            configStore = base.configStore,
            requestManager = requestManager,
            providerFactory = factory,
            registry = registry,
            discoveryEngine = discovery
        )
    }
}
