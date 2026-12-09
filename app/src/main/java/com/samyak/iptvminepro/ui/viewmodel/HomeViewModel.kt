package com.samyak.iptvminepro.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.samyak.iptvminepro.model.Provider
import com.samyak.iptvminepro.model.ProviderType
import com.samyak.iptvminepro.model.VegaCatalog
import com.samyak.iptvminepro.model.VegaPost
import com.samyak.iptvminepro.model.VegaProvider
import com.samyak.iptvminepro.provider.ExtensionRepository
import com.samyak.iptvminepro.provider.ProviderRepository
import com.samyak.iptvminepro.provider.VegaProviderRunner
import com.samyak.iptvminepro.provider.VertexEngineManager
import com.vertex.providerengine.models.CatalogItem
import com.vertex.providerengine.models.MediaPost
import com.vertex.providerengine.models.ProviderConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VertexHomeSection(
    val providerId: String,
    val providerName: String,
    val catalog: CatalogItem,
    val posts: List<MediaPost>
)

/**
 * Activity-scoped ViewModel that caches the Home screen VOD movie data.
 *
 * Survives back-navigation from MovieDetailScreen so the Home screen returns
 * instantly without showing the ProgressBar or making any network request.
 */
class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val runner = VegaProviderRunner(context)
    private val providerRepo = ProviderRepository(context)
    private val vertexEngine by lazy { VertexEngineManager.getInstance(context) }

    override fun onCleared() {
        super.onCleared()
        runner.destroy()
    }

    // ── Exposed state ───────────────────────────────────────────────────────────

    private val _isMoviesLoading = MutableStateFlow(false)
    val isMoviesLoading: StateFlow<Boolean> = _isMoviesLoading.asStateFlow()

    private val _moviesByCategory = MutableStateFlow<Map<VegaCatalog, List<VegaPost>>>(emptyMap())
    val moviesByCategory: StateFlow<Map<VegaCatalog, List<VegaPost>>> = _moviesByCategory.asStateFlow()

    private val _isVertexLoading = MutableStateFlow(false)
    val isVertexLoading: StateFlow<Boolean> = _isVertexLoading.asStateFlow()

    private val _vertexSections = MutableStateFlow<List<VertexHomeSection>>(emptyList())
    val vertexSections: StateFlow<List<VertexHomeSection>> = _vertexSections.asStateFlow()

    private val _selectedProvider = MutableStateFlow<Provider?>(null)
    val selectedProvider: StateFlow<Provider?> = _selectedProvider.asStateFlow()

    private val _selectedScraper = MutableStateFlow<VegaProvider?>(null)
    val selectedScraper: StateFlow<VegaProvider?> = _selectedScraper.asStateFlow()

    // ── Load guard ──────────────────────────────────────────────────────────────

    /** The extension set and active provider signature used for the last successful load. */
    private var lastLoadedExtensions: Set<String>? = null
    private var lastLoadedProviderSignature: Pair<List<String>, String?>? = null
    private var inFlightExtensions: Set<String>? = null
    private var inFlightProviderSignature: Pair<List<String>, String?>? = null
    private var loadJob: Job? = null

    private var vertexLoadJob: Job? = null
    private var lastVertexSignature: List<Pair<String, Long?>>? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            vertexEngine.configStore.observeAll().collect { configs ->
                loadVertexWebsites(configs)
            }
        }
    }

    private fun loadVertexWebsites(configs: List<ProviderConfig>, forceRefresh: Boolean = false) {
        val enabled = configs.filter { it.enabled }
        val signature = enabled.map { it.id to it.lastSuccessfulDiscovery }
        if (!forceRefresh && signature == lastVertexSignature && _vertexSections.value.isNotEmpty()) {
            return
        }

        if (enabled.isEmpty()) {
            vertexLoadJob?.cancel()
            vertexEngine.registry.syncConfigs(emptyList())
            _isVertexLoading.value = false
            _vertexSections.value = emptyList()
            lastVertexSignature = signature
            return
        }

        vertexLoadJob?.cancel()
        vertexLoadJob = viewModelScope.launch(Dispatchers.IO) {
            vertexEngine.registry.syncConfigs(enabled)
            _isVertexLoading.value = true
            try {
                val sections = mutableListOf<VertexHomeSection>()
                for (config in enabled) {
                    val provider = vertexEngine.registry.getById(config.id)
                        ?: vertexEngine.registry.registerFromConfig(config)
                    val catalogRes = if (forceRefresh) provider.refreshCatalog() else provider.getCatalog()
                    val catalogs = catalogRes.data.orEmpty()
                        .ifEmpty { config.lastReport?.catalogs.orEmpty() }
                        .take(6)

                    if (catalogs.isEmpty()) {
                        val posts = provider.getPosts(
                            filter = config.baseUrl,
                            page = 1,
                            forceRefresh = forceRefresh
                        ).data?.items.orEmpty()
                            .ifEmpty { config.lastReport?.initialPosts.orEmpty() }
                        if (posts.isNotEmpty()) {
                            sections.add(
                                VertexHomeSection(
                                    providerId = config.id,
                                    providerName = config.name,
                                    catalog = CatalogItem(
                                        id = "home_${config.id}",
                                        title = "Home",
                                        category = "Home",
                                        filter = config.baseUrl,
                                        isHome = true
                                    ),
                                    posts = posts.take(15)
                                )
                            )
                            _vertexSections.value = sections.toList()
                        }
                    } else {
                        for (cat in catalogs) {
                            try {
                                val posts = if (cat.isHome && !forceRefresh &&
                                    config.lastReport?.initialPosts?.isNotEmpty() == true
                                ) {
                                    config.lastReport!!.initialPosts
                                } else {
                                    provider.getPosts(
                                        filter = cat.filter,
                                        page = 1,
                                        forceRefresh = forceRefresh
                                    ).data?.items.orEmpty()
                                }
                                if (posts.isNotEmpty()) {
                                    sections.add(
                                        VertexHomeSection(
                                            providerId = config.id,
                                            providerName = config.name,
                                            catalog = cat,
                                            posts = posts.take(15)
                                        )
                                    )
                                    _vertexSections.value = sections.toList()
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w("HomeViewModel", "Vertex category failed (${cat.title}): ${e.message}")
                            }
                        }
                    }
                }
                _vertexSections.value = sections.toList()
                lastVertexSignature = if (sections.isNotEmpty()) signature else null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("HomeViewModel", "Error loading Vertex websites: ${e.message}", e)
            } finally {
                _isVertexLoading.value = false
            }
        }
    }

    companion object {
        internal fun orderProvidersByPreference(
            activeProviders: List<Provider>,
            preferredUrl: String?
        ): List<Provider> {
            if (activeProviders.isEmpty() || preferredUrl.isNullOrBlank()) return activeProviders
            val preferred = activeProviders.firstOrNull { it.url == preferredUrl } ?: return activeProviders
            return listOf(preferred) + activeProviders.filter { it.url != preferredUrl }
        }

        internal fun filterAndSortInstalledScrapers(
            manifest: List<VegaProvider>,
            installedExtensions: Set<String>
        ): List<VegaProvider> {
            if (manifest.isEmpty() || installedExtensions.isEmpty()) return emptyList()
            val normalizedInstalled = installedExtensions.map { it.trim().lowercase() }.toSet()
            return manifest
                .filter { it.value in installedExtensions || it.value.trim().lowercase() in normalizedInstalled }
                .sortedBy { it.disabled }
        }
    }

    /**
     * Loads VOD movies for the Home screen, but ONLY when necessary:
     *
     *  1. [installedExtensions] and active providers unchanged AND data already present  →  instant return
     *  2. Matching request already in-flight  →  skip duplicate work
     *  3. Otherwise  →  try active VEGA providers (preferred first), then installed scrapers
     */
    fun loadMoviesIfNeeded(installedExtensions: Set<String>) {
        val activeVegaProviders = providerRepo.getProviders()
            .filter { it.isActive && it.safeType == ProviderType.VEGA }
        val preferred = providerRepo.getPreferredActiveVegaProvider(activeVegaProviders)
        val providerSignature = activeVegaProviders.map { it.url } to preferred?.url

        if (activeVegaProviders.isEmpty() || installedExtensions.isEmpty()) {
            loadJob?.cancel()
            _isMoviesLoading.value = false
            _moviesByCategory.value = emptyMap()
            _selectedProvider.value = preferred
            _selectedScraper.value = null
            lastLoadedExtensions = installedExtensions
            lastLoadedProviderSignature = providerSignature
            return
        }

        // Guard 1: same extensions + same providers + data already cached → return instantly
        if (installedExtensions == lastLoadedExtensions &&
            providerSignature == lastLoadedProviderSignature &&
            _moviesByCategory.value.isNotEmpty()
        ) {
            return
        }
        // Guard 2: identical request already in-flight
        if (loadJob?.isActive == true &&
            installedExtensions == inFlightExtensions &&
            providerSignature == inFlightProviderSignature
        ) {
            return
        }

        loadJob?.cancel()
        inFlightExtensions = installedExtensions
        inFlightProviderSignature = providerSignature
        val orderedProviders = orderProvidersByPreference(activeVegaProviders, preferred?.url)

        loadJob = viewModelScope.launch {
            _isMoviesLoading.value = true
            try {
                val postsMap = linkedMapOf<VegaCatalog, List<VegaPost>>()
                var matchedAnyInstalled = false

                for (provider in orderedProviders) {
                    val manifest = try {
                        runner.fetchManifest(provider.url)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("HomeViewModel", "Failed fetching manifest from ${provider.url}: ${e.message}")
                        continue
                    }

                    val installed = filterAndSortInstalledScrapers(manifest, installedExtensions)
                    if (installed.isEmpty()) continue
                    matchedAnyInstalled = true

                    for (scraper in installed) {
                        try {
                            val (catalogs, _) = runner.getCatalog(provider.url, scraper.value)
                            val catalogsToFetch = catalogs.take(6)
                            if (catalogsToFetch.isEmpty()) {
                                val posts = runner.getPosts(provider.url, scraper.value, filter = "", page = 1)
                                if (posts.isNotEmpty()) {
                                    _selectedProvider.value = provider
                                    _selectedScraper.value = scraper
                                    postsMap[VegaCatalog("Featured", "")] = posts.take(15)
                                    _moviesByCategory.value = postsMap.toMap()
                                    break
                                }
                            } else {
                                _selectedProvider.value = provider
                                _selectedScraper.value = scraper
                                for (cat in catalogsToFetch) {
                                    try {
                                        val posts = runner.getPosts(provider.url, scraper.value, filter = cat.filter, page = 1)
                                        if (posts.isNotEmpty()) {
                                            postsMap[cat] = posts.take(15)
                                            Log.d("HomeViewModel", "Loaded category: ${cat.title} (${posts.size} items)")
                                            _moviesByCategory.value = postsMap.toMap()
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        Log.w("HomeViewModel", "Skipping failed category ${cat.title} (${scraper.value}): ${e.message}")
                                        if (postsMap.isEmpty() && e.message?.contains("timed out", ignoreCase = true) == true) {
                                            break
                                        }
                                    }
                                }
                                if (postsMap.isNotEmpty()) break
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w("HomeViewModel", "Failed loading home VOD from ${scraper.value}: ${e.message}")
                        }
                    }

                    if (postsMap.isNotEmpty()) break
                }

                if (postsMap.isEmpty()) {
                    if (!matchedAnyInstalled) {
                        Log.w("HomeViewModel", "No installed scraper found in active provider manifests")
                    }
                    _moviesByCategory.value = emptyMap()
                    lastLoadedExtensions = null
                    lastLoadedProviderSignature = null
                } else {
                    lastLoadedExtensions = installedExtensions
                    lastLoadedProviderSignature = providerSignature
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("HomeViewModel", "Error loading home VOD movies: ${e.message}", e)
                _moviesByCategory.value = emptyMap()
                lastLoadedExtensions = null
                lastLoadedProviderSignature = null
            } finally {
                _isMoviesLoading.value = false
            }
        }
    }
}
