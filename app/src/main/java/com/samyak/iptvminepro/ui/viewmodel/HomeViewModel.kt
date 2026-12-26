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
import com.samyak.iptvminepro.provider.MovieCacheStore
import com.samyak.iptvminepro.provider.ProviderRepository
import com.samyak.iptvminepro.provider.VegaProviderRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
    private val cacheStore = MovieCacheStore.getInstance(context)

    override fun onCleared() {
        super.onCleared()
        runner.destroy()
    }

    // ── Exposed state ───────────────────────────────────────────────────────────

    private val _isMoviesLoading = MutableStateFlow(false)
    val isMoviesLoading: StateFlow<Boolean> = _isMoviesLoading.asStateFlow()

    private val _moviesByCategory = MutableStateFlow<Map<VegaCatalog, List<VegaPost>>>(emptyMap())
    val moviesByCategory: StateFlow<Map<VegaCatalog, List<VegaPost>>> = _moviesByCategory.asStateFlow()

    private val _selectedProvider = MutableStateFlow<Provider?>(null)
    val selectedProvider: StateFlow<Provider?> = _selectedProvider.asStateFlow()

    private val _selectedScraper = MutableStateFlow<VegaProvider?>(null)
    val selectedScraper: StateFlow<VegaProvider?> = _selectedScraper.asStateFlow()

    private val _loadingCategories = MutableStateFlow<Set<String>>(emptySet())
    val loadingCategories: StateFlow<Set<String>> = _loadingCategories.asStateFlow()

    // ── Load guard ──────────────────────────────────────────────────────────────

    /** The extension set and active provider signature used for the last successful load. */
    private var lastLoadedExtensions: Set<String>? = null
    private var lastLoadedProviderSignature: Pair<List<String>, String?>? = null
    private var inFlightExtensions: Set<String>? = null
    private var inFlightProviderSignature: Pair<List<String>, String?>? = null
    private var loadJob: Job? = null
    private val nextPageByFilter = mutableMapOf<String, Int>()
    private val exhaustedFilters = mutableSetOf<String>()
    private val categoryLoadJobs = mutableMapOf<String, Job>()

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

        internal fun appendUniquePosts(
            existing: List<VegaPost>,
            incoming: List<VegaPost>
        ): Pair<List<VegaPost>, Boolean> {
            if (incoming.isEmpty()) return Pair(existing, false)
            val seen = existing.map { it.link }.toMutableSet()
            val fresh = mutableListOf<VegaPost>()
            for (post in incoming) {
                if (seen.add(post.link)) {
                    fresh.add(post)
                }
            }
            return if (fresh.isEmpty()) {
                Pair(existing, false)
            } else {
                Pair(existing + fresh, true)
            }
        }
    }

    private fun resetCategoryPagination() {
        categoryLoadJobs.values.forEach { it.cancel() }
        categoryLoadJobs.clear()
        nextPageByFilter.clear()
        exhaustedFilters.clear()
        _loadingCategories.value = emptySet()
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
            resetCategoryPagination()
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
        resetCategoryPagination()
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
                            if (catalogs.isEmpty()) {
                                val posts = runner.getPosts(provider.url, scraper.value, filter = "", page = 1)
                                if (posts.isNotEmpty()) {
                                    _selectedProvider.value = provider
                                    _selectedScraper.value = scraper
                                    val unique = posts.distinctBy { it.link }
                                    postsMap[VegaCatalog("Featured", "")] = unique
                                    nextPageByFilter[""] = 2
                                    _moviesByCategory.value = postsMap.toMap()
                                    break
                                }
                            } else {
                                _selectedProvider.value = provider
                                _selectedScraper.value = scraper
                                cacheStore.putCategories(provider.url, scraper.value, catalogs)
                                for (cat in catalogs) {
                                    try {
                                        val posts = runner.getPosts(provider.url, scraper.value, filter = cat.filter, page = 1)
                                        if (posts.isNotEmpty()) {
                                            val unique = posts.distinctBy { it.link }
                                            postsMap[cat] = unique
                                            cacheStore.putMovies(provider.url, scraper.value, cat.filter, unique)
                                            nextPageByFilter[cat.filter] = 2
                                            Log.d("HomeViewModel", "Loaded category: ${cat.title} (${unique.size} items)")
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

    fun loadMoreForCategory(catalog: VegaCatalog) {
        val provider = _selectedProvider.value ?: return
        val scraper = _selectedScraper.value ?: return
        val filter = catalog.filter
        if (filter in exhaustedFilters) return
        if (categoryLoadJobs[filter]?.isActive == true) return
        val nextPage = nextPageByFilter[filter] ?: 2

        val job = viewModelScope.launch {
            _loadingCategories.value = _loadingCategories.value + filter
            try {
                val incoming = runner.getPosts(provider.url, scraper.value, filter = filter, page = nextPage)
                val currentMap = LinkedHashMap(_moviesByCategory.value)
                val key = currentMap.keys.firstOrNull { it.filter == filter } ?: return@launch
                val existing = currentMap[key].orEmpty()
                val (merged, hasNew) = appendUniquePosts(existing, incoming)
                Log.d("HomeViewModel", "loadMore ${catalog.title} p=$nextPage: incoming=${incoming.size}, total=${merged.size}, hasNew=$hasNew")
                if (hasNew) {
                    currentMap[key] = merged
                    _moviesByCategory.value = currentMap
                    nextPageByFilter[filter] = nextPage + 1
                } else {
                    exhaustedFilters.add(filter)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("HomeViewModel", "Failed loading page $nextPage for ${catalog.title}: ${e.message}")
            } finally {
                _loadingCategories.value = _loadingCategories.value - filter
                categoryLoadJobs.remove(filter)
            }
        }
        categoryLoadJobs[filter] = job
    }
}
