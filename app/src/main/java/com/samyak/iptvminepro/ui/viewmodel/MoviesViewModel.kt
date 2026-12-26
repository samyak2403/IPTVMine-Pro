package com.samyak.iptvminepro.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.samyak.iptvminepro.model.*
import com.samyak.iptvminepro.provider.ExtensionRepository
import com.samyak.iptvminepro.provider.MovieCacheStore
import com.samyak.iptvminepro.provider.ProviderRepository
import com.samyak.iptvminepro.provider.VegaProviderRunner
import com.samyak.iptvminepro.ui.components.CardAspectRatioCache
import com.samyak.iptvminepro.utils.CategoryBannerUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MoviesViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val repository = ProviderRepository(context)
    private val runner = VegaProviderRunner(context)
    private val extensionRepo = ExtensionRepository.getInstance(context)
    private val cacheStore = MovieCacheStore.getInstance(context)

    override fun onCleared() {
        super.onCleared()
        runner.destroy()
    }

    // ── Providers ──────────────────────────────────────────────────────────────
    val vegaProvidersList: List<Provider>
        get() = repository.getProviders().filter { it.isActive && it.safeType == ProviderType.VEGA }

    private val _selectedProvider = MutableStateFlow<Provider?>(repository.getPreferredActiveVegaProvider())
    val selectedProvider: StateFlow<Provider?> = _selectedProvider.asStateFlow()

    // ── Scrapers ───────────────────────────────────────────────────────────────
    private val _scrapers = MutableStateFlow<List<VegaProvider>>(emptyList())
    val scrapers: StateFlow<List<VegaProvider>> = _scrapers.asStateFlow()

    private val _selectedScraper = MutableStateFlow<VegaProvider?>(null)
    val selectedScraper: StateFlow<VegaProvider?> = _selectedScraper.asStateFlow()

    private val _isScrapersLoading = MutableStateFlow(false)
    val isScrapersLoading: StateFlow<Boolean> = _isScrapersLoading.asStateFlow()

    // ── Categories ─────────────────────────────────────────────────────────────
    private val _categories = MutableStateFlow<List<VegaCatalog>>(emptyList())
    val categories: StateFlow<List<VegaCatalog>> = _categories.asStateFlow()

    private val _selectedCategory = MutableStateFlow<VegaCatalog?>(null)
    val selectedCategory: StateFlow<VegaCatalog?> = _selectedCategory.asStateFlow()

    // ── Category Banners ───────────────────────────────────────────────────────
    private val _categoryBanners = MutableStateFlow<Map<String, CategoryBanner>>(emptyMap())
    val categoryBanners: StateFlow<Map<String, CategoryBanner>> = _categoryBanners.asStateFlow()

    // ── Movies ─────────────────────────────────────────────────────────────────
    private val _movies = MutableStateFlow<List<VegaPost>>(emptyList())
    val movies: StateFlow<List<VegaPost>> = _movies.asStateFlow()

    private val _page = MutableStateFlow(1)
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _hasMore = MutableStateFlow(true)
    val hasMore: StateFlow<Boolean> = _hasMore.asStateFlow()

    // ── Search ─────────────────────────────────────────────────────────────────
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    // ── Error ──────────────────────────────────────────────────────────────────
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    // Guard: true once the very first load has been triggered
    private var dataLoaded = false

    // Track which extension set was used for the last load.
    // When extensions change (install/uninstall), we reload scrapers automatically.
    private var lastInstalledExtensions: Set<String>? = null
    private var scrapersLoadJob: Job? = null
    private var catalogLoadJob: Job? = null
    private var moviesLoadJob: Job? = null
    private var bannerLoadJob: Job? = null
    private val attemptedBannerKeys = mutableSetOf<String>()
    private var lastBannerScopeKey: String? = null

    init {
        // Observe installed extensions for real-time updates.
        // When the user installs or uninstalls an extension from Settings,
        // the scraper tabs and movies update immediately — no manual refresh needed.
        viewModelScope.launch {
            extensionRepo.installedExtensionsFlow.collect { installed ->
                val previous = lastInstalledExtensions
                if (previous != null && previous != installed) {
                    syncSelectedProvider(vegaProvidersList)
                    lastInstalledExtensions = installed
                    launchScrapersLoad(installed = installed)
                }
            }
        }
    }

    // ── Public actions ─────────────────────────────────────────────────────────

    /**
     * Refreshes providers from repo and triggers init if provider changed or data isn't loaded yet.
     */
    fun refreshProvidersAndInit(initialCategoryTitle: String? = null) {
        syncSelectedProvider(vegaProvidersList)
        if (_categories.value.isEmpty() || _movies.value.isEmpty() || _scrapers.value.isEmpty()) {
            dataLoaded = false
        }
        initIfNeeded(initialCategoryTitle)
    }

    /**
     * Called from the Composable. Triggers the first load only once.
     * Safe to call on every recomposition / back-navigation.
     */
    fun initIfNeeded(initialCategoryTitle: String? = null) {
        val provider = syncSelectedProvider(vegaProvidersList)
        val installed = extensionRepo.installedExtensionsFlow.value

        if (provider == null || installed.isEmpty()) {
            scrapersLoadJob?.cancel()
            catalogLoadJob?.cancel()
            moviesLoadJob?.cancel()
            clearExtensionContent()
            lastInstalledExtensions = installed
            dataLoaded = true
            return
        }

        // Immediate Cache Memory Store Restore (0ms!)
        val cachedRawScrapers = cacheStore.getScrapers(provider.url)
        val cachedScrapers = if (cachedRawScrapers != null) {
            HomeViewModel.filterAndSortInstalledScrapers(cachedRawScrapers, installed)
        } else {
            emptyList()
        }
        if (cachedScrapers.isNotEmpty() && _scrapers.value.isEmpty()) {
            _scrapers.value = cachedScrapers
            val firstScraper = cachedScrapers.first()
            if (_selectedScraper.value == null) {
                _selectedScraper.value = firstScraper
            }
            val cachedCats = cacheStore.getCategories(provider.url, firstScraper.value)
            if (!cachedCats.isNullOrEmpty() && _categories.value.isEmpty()) {
                _categories.value = cachedCats
                val targetCat = if (initialCategoryTitle != null) {
                    cachedCats.find { it.title == initialCategoryTitle } ?: cachedCats.first()
                } else {
                    cachedCats.first()
                }
                _selectedCategory.value = targetCat
                val cachedPosts = cacheStore.getMovies(provider.url, firstScraper.value, targetCat.filter)
                if (!cachedPosts.isNullOrEmpty() && _movies.value.isEmpty()) {
                    _movies.value = cachedPosts
                    _page.value = 2
                    _isLoading.value = false
                }
            }
        }

        if (_movies.value.isNotEmpty() && _categories.value.isNotEmpty() && _scrapers.value.isNotEmpty()) {
            val extensionsChanged = lastInstalledExtensions != installed
            lastInstalledExtensions = installed
            if (!dataLoaded || extensionsChanged) {
                dataLoaded = true
                launchScrapersLoad(installed = installed, initialCategoryTitle = initialCategoryTitle)
            }
            return
        }
        if (dataLoaded && scrapersLoadJob?.isActive == true && lastInstalledExtensions == installed) {
            return
        }
        dataLoaded = true
        lastInstalledExtensions = installed
        launchScrapersLoad(
            installed = installed,
            initialCategoryTitle = initialCategoryTitle
        )
    }

    fun selectProvider(provider: Provider) {
        if (_selectedProvider.value?.url == provider.url) return
        _selectedProvider.value = provider
        repository.setSelectedVegaProviderUrl(provider.url)
        _searchQuery.value = ""
        scrapersLoadJob?.cancel()
        catalogLoadJob?.cancel()
        moviesLoadJob?.cancel()
        resetCategoryBanners()
        clearExtensionContent()
        _hasMore.value = true
        dataLoaded = false       // Allow re-init for new provider
        initIfNeeded()
    }

    fun selectScraper(scraper: VegaProvider) {
        if (_selectedScraper.value?.value == scraper.value) {
            if (_movies.value.isEmpty() && !_isLoading.value) {
                loadCatalogAndMovies(allowScraperFallback = false)
            }
            return
        }
        _selectedScraper.value = scraper
        _searchQuery.value = ""
        moviesLoadJob?.cancel()
        resetCategoryBanners()

        // Instant Cache Memory lookup: populate categories and movies immediately,
        // or clear stale data from the previous scraper while the new one loads.
        val provider = _selectedProvider.value
        val cachedCats = provider?.let { cacheStore.getCategories(it.url, scraper.value) }
        if (!cachedCats.isNullOrEmpty()) {
            _categories.value = cachedCats
            val targetCat = cachedCats.firstOrNull()
            _selectedCategory.value = targetCat
            val cachedMovies = if (targetCat != null) {
                cacheStore.getMovies(provider.url, scraper.value, targetCat.filter)
            } else null
            if (!cachedMovies.isNullOrEmpty()) {
                _movies.value = cachedMovies
                _page.value = 2
                _isLoading.value = false
            } else {
                _movies.value = emptyList()
            }
        } else {
            _categories.value = emptyList()
            _selectedCategory.value = null
            _movies.value = emptyList()
        }
        loadCatalogAndMovies(allowScraperFallback = false)
    }

    fun retryCurrentScraper() {
        val installed = extensionRepo.installedExtensionsFlow.value
        lastInstalledExtensions = installed
        if (_selectedScraper.value == null) {
            launchScrapersLoad(installed = installed)
        } else {
            loadCatalogAndMovies(allowScraperFallback = false)
        }
    }

    fun selectCategory(category: VegaCatalog) {
        if (_selectedCategory.value?.filter == category.filter) return
        _selectedCategory.value = category
        moviesLoadJob?.cancel()

        // Instant Cache Memory lookup for category filter
        val provider = _selectedProvider.value
        val scraper = _selectedScraper.value
        if (provider != null && scraper != null) {
            val cachedMovies = cacheStore.getMovies(provider.url, scraper.value, category.filter)
            if (!cachedMovies.isNullOrEmpty()) {
                _movies.value = cachedMovies
                _isLoading.value = false
            }
        }
        loadMovies(isNextPage = false)
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun submitSearch() {
        loadMovies(isNextPage = false)
    }

    fun clearSearch() {
        _searchQuery.value = ""
        loadMovies(isNextPage = false)
    }

    fun loadMovies(isNextPage: Boolean) {
        val provider = _selectedProvider.value ?: return
        val scraper = _selectedScraper.value ?: return
        if (isNextPage) {
            if (_isLoading.value || moviesLoadJob?.isActive == true || catalogLoadJob?.isActive == true || !_hasMore.value) {
                return
            }
        } else {
            moviesLoadJob?.cancel()
            catalogLoadJob?.cancel()
            _page.value = 1
            _hasMore.value = true
        }

        val requestPage = if (isNextPage) _page.value else 1
        moviesLoadJob = viewModelScope.launch {
            val filter = _selectedCategory.value?.filter ?: ""
            if (!isNextPage) {
                val cached = if (_searchQuery.value.isBlank()) cacheStore.getMovies(provider.url, scraper.value, filter) else null
                if (!cached.isNullOrEmpty()) {
                    _movies.value = cached
                    _page.value = 2
                    _isLoading.value = false
                } else if (_movies.value.isEmpty()) {
                    _isLoading.value = true
                }
            } else {
                _isLoading.value = true
            }
            try {
                val newMovies = if (_searchQuery.value.isNotBlank()) {
                    runner.getSearchPosts(provider.url, scraper.value, _searchQuery.value.trim(), requestPage)
                } else {
                    runner.getPosts(provider.url, scraper.value, filter, requestPage)
                }
                if (newMovies.isEmpty()) {
                    if (!isNextPage && _movies.value.isEmpty()) {
                        _movies.value = emptyList()
                    }
                    _hasMore.value = false
                } else if (isNextPage) {
                    val (merged, hasNew) = HomeViewModel.appendUniquePosts(_movies.value, newMovies)
                    Log.d("MoviesViewModel", "loadMovies '$filter' p=$requestPage: incoming=${newMovies.size}, total=${merged.size}, hasNew=$hasNew")
                    if (hasNew) {
                        _movies.value = merged
                        _page.value = requestPage + 1
                    } else {
                        _hasMore.value = false
                    }
                } else {
                    val unique = newMovies.distinctBy { it.link }
                    _movies.value = unique
                    _page.value = 2
                    if (_searchQuery.value.isBlank()) {
                        cacheStore.putMovies(provider.url, scraper.value, filter, unique)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("MoviesViewModel", "Error loading movies", e)
                _error.value = e.message
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun clearError() {
        _error.value = null
    }

    /**
     * Resolves the best unique banner image for each loaded movie category.
     * Uses MovieCacheStore first for 0ms display, then sequentially fetches page 1
     * for any uncached category so CategoryScreen fills in progressively.
     */
    fun loadCategoryBanners() {
        val provider = _selectedProvider.value ?: return
        val scraper = _selectedScraper.value ?: return
        val catalogs = _categories.value
        if (catalogs.isEmpty()) return

        val scopeKey = "${provider.url}\u0000${scraper.value}"
        if (scopeKey != lastBannerScopeKey) {
            resetCategoryBanners()
            lastBannerScopeKey = scopeKey
        }

        val cachedPostsByKey = linkedMapOf<String, List<VegaPost>>()
        for (catalog in catalogs) {
            val cached = cacheStore.getMovies(provider.url, scraper.value, catalog.filter)
            if (!cached.isNullOrEmpty()) {
                cachedPostsByKey[CategoryBannerUtils.categoryKey(catalog)] = cached
            }
        }

        if (cachedPostsByKey.isNotEmpty()) {
            val cachedBanners = CategoryBannerUtils.selectBannersForCatalogs(
                catalogs = catalogs,
                postsByCategoryKey = cachedPostsByKey,
                knownAspectRatios = CardAspectRatioCache::get
            )
            if (cachedBanners.isNotEmpty()) {
                val merged = LinkedHashMap(_categoryBanners.value)
                var changed = false
                for ((key, banner) in cachedBanners) {
                    if (merged[key]?.imageUrl != banner.imageUrl || merged[key] == null) {
                        merged[key] = banner
                        changed = true
                    }
                }
                if (changed) {
                    _categoryBanners.value = merged
                }
            }
        }

        val missingCatalogs = catalogs.filter { catalog ->
            val key = CategoryBannerUtils.categoryKey(catalog)
            !_categoryBanners.value.containsKey(key) && key !in attemptedBannerKeys
        }
        if (missingCatalogs.isEmpty() || bannerLoadJob?.isActive == true) return

        bannerLoadJob = viewModelScope.launch {
            for (catalog in missingCatalogs) {
                if (_selectedProvider.value?.url != provider.url ||
                    _selectedScraper.value?.value != scraper.value
                ) {
                    return@launch
                }
                val key = CategoryBannerUtils.categoryKey(catalog)
                attemptedBannerKeys.add(key)
                try {
                    val posts = runner.getPosts(provider.url, scraper.value, catalog.filter, 1)
                    if (posts.isEmpty()) continue
                    val unique = posts.distinctBy { it.link }
                    cacheStore.putMovies(provider.url, scraper.value, catalog.filter, unique)

                    if (_selectedProvider.value?.url != provider.url ||
                        _selectedScraper.value?.value != scraper.value
                    ) {
                        return@launch
                    }
                    val usedUrls = _categoryBanners.value.values.map { it.imageUrl }.toSet()
                    val banner = CategoryBannerUtils.selectBestBannerForPosts(
                        categoryKey = key,
                        posts = unique,
                        usedImageUrls = usedUrls,
                        knownAspectRatios = CardAspectRatioCache::get
                    )
                    if (banner != null) {
                        val updated = LinkedHashMap(_categoryBanners.value)
                        updated[key] = banner
                        _categoryBanners.value = updated
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("MoviesViewModel", "Error loading banner for ${catalog.title}: ${e.message}")
                }
            }
        }
    }

    // ── Private helpers ────────────────────────────────────────────────────────

    private fun resetCategoryBanners() {
        bannerLoadJob?.cancel()
        bannerLoadJob = null
        attemptedBannerKeys.clear()
        lastBannerScopeKey = null
        _categoryBanners.value = emptyMap()
    }

    private fun syncSelectedProvider(activeProviders: List<Provider>): Provider? {
        if (activeProviders.isEmpty()) {
            if (_selectedProvider.value != null) {
                _selectedProvider.value = null
                clearExtensionContent()
                dataLoaded = false
            }
            return null
        }
        val current = _selectedProvider.value
        val preferred = repository.getPreferredActiveVegaProvider(activeProviders)
        val currentStillActive = current != null && activeProviders.any { it.url == current.url }
        val shouldSwitch = !currentStillActive || (preferred != null && current.url != preferred.url)
        if (shouldSwitch) {
            _selectedProvider.value = preferred ?: activeProviders.first()
            clearExtensionContent()
            _hasMore.value = true
            dataLoaded = false
        }
        return _selectedProvider.value
    }

    private fun clearExtensionContent() {
        resetCategoryBanners()
        _scrapers.value = emptyList()
        _selectedScraper.value = null
        _categories.value = emptyList()
        _selectedCategory.value = null
        _movies.value = emptyList()
        _hasMore.value = false
    }

    private fun launchScrapersLoad(
        installed: Set<String>,
        initialCategoryTitle: String? = null
    ) {
        scrapersLoadJob?.cancel()
        catalogLoadJob?.cancel()
        moviesLoadJob?.cancel()
        resetCategoryBanners()
        scrapersLoadJob = viewModelScope.launch {
            loadScrapers(installed = installed, initialCategoryTitle = initialCategoryTitle)
        }
    }

    private suspend fun loadScrapers(
        installed: Set<String>,
        initialCategoryTitle: String? = null
    ) {
        val activeProviders = vegaProvidersList
        if (activeProviders.isEmpty() || installed.isEmpty()) {
            clearExtensionContent()
            return
        }
        val orderedProviders = HomeViewModel.orderProvidersByPreference(activeProviders, _selectedProvider.value?.url)
        if (_scrapers.value.isEmpty()) {
            _isScrapersLoading.value = true
        }
        try {
            var resolvedProvider: Provider? = null
            var filteredScrapers: List<VegaProvider> = emptyList()
            var lastError: Exception? = null

            for (candidateProvider in orderedProviders) {
                try {
                    val manifest = runner.fetchManifest(candidateProvider.url)
                    val matched = HomeViewModel.filterAndSortInstalledScrapers(manifest, installed)
                    if (matched.isNotEmpty()) {
                        resolvedProvider = candidateProvider
                        filteredScrapers = matched
                        cacheStore.putScrapers(candidateProvider.url, manifest)
                        break
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("MoviesViewModel", "Error fetching manifest from ${candidateProvider.url}: ${e.message}")
                    lastError = e
                }
            }

            if (resolvedProvider == null || filteredScrapers.isEmpty()) {
                clearExtensionContent()
                if (lastError != null) {
                    _error.value = lastError.message ?: "Failed to load extensions"
                    lastInstalledExtensions = null
                    dataLoaded = false
                }
                return
            }

            if (_selectedProvider.value?.url != resolvedProvider.url) {
                _selectedProvider.value = resolvedProvider
                repository.setSelectedVegaProviderUrl(resolvedProvider.url)
            }
            _scrapers.value = filteredScrapers
            Log.d("MoviesViewModel", "Scrapers loaded: ${filteredScrapers.size}")

            val current = _selectedScraper.value
            val currentMatched = current?.let { cur -> filteredScrapers.firstOrNull { it.value == cur.value } }
            if (currentMatched == null) {
                _selectedScraper.value = filteredScrapers.first()
                _categories.value = emptyList()
                _selectedCategory.value = null
                _movies.value = emptyList()
                loadCatalogAndMovies(initialCategoryTitle, allowScraperFallback = true)
            } else if (_movies.value.isEmpty() || _categories.value.isEmpty()) {
                if (!_isLoading.value) {
                    loadCatalogAndMovies(initialCategoryTitle, allowScraperFallback = true)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("MoviesViewModel", "Error loading scrapers", e)
            _error.value = e.message ?: "Failed to load extensions"
            lastInstalledExtensions = null
            dataLoaded = false
            if (_scrapers.value.isEmpty()) {
                clearExtensionContent()
            }
        } finally {
            _isScrapersLoading.value = false
        }
    }

    private fun loadCatalogAndMovies(
        initialCategoryTitle: String? = null,
        allowScraperFallback: Boolean = false
    ) {
        val provider = _selectedProvider.value ?: return
        val primaryScraper = _selectedScraper.value ?: return

        catalogLoadJob?.cancel()
        moviesLoadJob?.cancel()
        catalogLoadJob = viewModelScope.launch {
            if (_movies.value.isEmpty()) {
                _isLoading.value = true
            }
            _page.value = 1
            _hasMore.value = true

            val candidates = if (allowScraperFallback) {
                listOf(primaryScraper) + _scrapers.value.filter { it.value != primaryScraper.value }
            } else {
                listOf(primaryScraper)
            }

            var loadedAny = false
            var lastError: Exception? = null
            try {
                for (scraper in candidates) {
                    try {
                        val (catList, _) = runner.getCatalog(provider.url, scraper.value)
                        val targetCat = if (initialCategoryTitle != null) {
                            catList.find { it.title == initialCategoryTitle } ?: catList.firstOrNull()
                        } else if (scraper.value == _selectedScraper.value?.value) {
                            _selectedCategory.value?.let { cur ->
                                catList.find { it.filter == cur.filter }
                            } ?: catList.firstOrNull()
                        } else {
                            catList.firstOrNull()
                        }

                        val filter = targetCat?.filter ?: ""
                        val newMovies = runner.getPosts(provider.url, scraper.value, filter, 1)
                        Log.d("MoviesViewModel", "Loaded ${catList.size} categories, ${newMovies.size} movies for ${scraper.display_name}")

                        if (newMovies.isNotEmpty() || !allowScraperFallback || scraper == candidates.last()) {
                            _selectedScraper.value = scraper
                            if (catList.isNotEmpty()) {
                                _categories.value = catList
                                cacheStore.putCategories(provider.url, scraper.value, catList)
                            } else {
                                _categories.value = emptyList()
                            }
                            _selectedCategory.value = targetCat

                            if (newMovies.isEmpty()) {
                                if (_movies.value.isEmpty()) {
                                    _hasMore.value = false
                                }
                            } else {
                                val unique = newMovies.distinctBy { it.link }
                                _movies.value = unique
                                _page.value = 2
                                cacheStore.putMovies(provider.url, scraper.value, filter, unique)
                                loadedAny = true
                            }
                            break
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("MoviesViewModel", "Error loading catalog/movies for ${scraper.value}: ${e.message}")
                        lastError = e
                    }
                }

                if (!loadedAny && _movies.value.isEmpty()) {
                    if (lastError != null) {
                        _error.value = lastError.message ?: "Failed to load ${primaryScraper.display_name}"
                    }
                    if (_categories.value.isEmpty()) {
                        _selectedCategory.value = null
                    }
                    dataLoaded = false
                }
            } finally {
                _isLoading.value = false
            }
        }
    }
}
