package com.samyak.iptvminepro.utils

import android.util.LruCache
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.samyak.iptvminepro.model.WatchGuideCollection
import com.samyak.iptvminepro.model.WatchGuideFilter
import com.samyak.iptvminepro.model.WatchGuideMovie
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ResolvedWatchGuide(
    val collection: WatchGuideCollection,
    val initialPhaseIndex: Int
)

/**
 * 100% live & automatic Watch Guide resolver (zero hardcoded lists, zero JSON files, zero Wikidata):
 * - MCUAPI (`mcuapi.up.railway.app`) for live canonical MCU Phases 1–6 (movies & TV series)
 * - Keyless TMDB Collections Stremio addon for live franchise collections worldwide
 * - Cinemeta live catalogs & search (discovery + standalone similar fallback)
 * - IMDb Suggestions (ID resolution & search fallback)
 * - Optional official TMDB API v3 Collections (when user configured a TMDB API key)
 */
object WatchGuideResolver {

    private const val MCU_API_BASE = "https://mcuapi.up.railway.app/api/v1"
    private const val CTMDB_BASE = "https://61ab9c85a149-tmdb-collections.baby-beamup.club/e30="

    private val client = OkHttpClient.Builder()
        .dns(com.samyak.player.dns.DnsPreferenceManager.appDns)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val imdbIdRegex = Regex("tt\\d+")
    @Volatile
    private var cachedMcuGuide: WatchGuideCollection? = null
    private val guideCache = LruCache<String, WatchGuideCollection>(40)
    private val discoveryCache = LruCache<String, List<WatchGuideMovie>>(30)
    private val featuredGuidesCache = LruCache<String, List<WatchGuideCollection>>(20)

    suspend fun fetchFeaturedGuides(
        filter: WatchGuideFilter,
        query: String
    ): List<WatchGuideCollection> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        val cacheKey = "${filter.name}\u0000${cleanQuery.lowercase(Locale.US)}"
        featuredGuidesCache.get(cacheKey)?.let { return@withContext it }

        val result = coroutineScope {
            val mcuDeferred = async { fetchMcuGuide() }
            val ctmdbDeferred = if (filter != WatchGuideFilter.WEB_SERIES) {
                async { fetchCtmdbCatalog(cleanQuery) }
            } else {
                null
            }

            val mcuGuide = mcuDeferred.await()
            val ctmdbItems = ctmdbDeferred?.await().orEmpty()

            val merged = mutableListOf<WatchGuideCollection>()
            val seenIds = LinkedHashSet<String>()

            if (mcuGuide != null) {
                val needle = cleanQuery.lowercase(Locale.US)
                val matchesQuery = needle.isEmpty() ||
                    "mcu".contains(needle) ||
                    "marvel".contains(needle) ||
                    "avengers".contains(needle) ||
                    needle.contains("mcu") ||
                    needle.contains("marvel") ||
                    mcuGuide.phases.any { phase ->
                        phase.title.lowercase(Locale.US).contains(needle) ||
                            phase.movies.any { it.title.lowercase(Locale.US).contains(needle) }
                    }
                if (matchesQuery && seenIds.add(mcuGuide.id)) {
                    merged.add(mcuGuide)
                }
            }

            for (item in ctmdbItems) {
                if (seenIds.add(item.id)) {
                    merged.add(item)
                }
                if (merged.size >= 20) break
            }
            merged
        }

        if (result.isNotEmpty()) {
            featuredGuidesCache.put(cacheKey, result)
        }
        result
    }

    suspend fun fetchDiscoveryItems(
        filter: WatchGuideFilter,
        query: String
    ): List<WatchGuideMovie> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        val cacheKey = "${filter.name}\u0000${cleanQuery.lowercase(Locale.US)}"
        discoveryCache.get(cacheKey)?.let { return@withContext it }

        val result = coroutineScope {
            val wantMovies = filter == WatchGuideFilter.ALL || filter == WatchGuideFilter.MOVIES
            val wantSeries = filter == WatchGuideFilter.ALL || filter == WatchGuideFilter.WEB_SERIES

            val movieDeferred = if (wantMovies) {
                async {
                    if (cleanQuery.isBlank()) {
                        fetchCinemetaCatalog("movie", null)
                    } else {
                        fetchCinemetaCatalog("movie", cleanQuery)
                    }
                }
            } else {
                null
            }
            val seriesDeferred = if (wantSeries) {
                async {
                    if (cleanQuery.isBlank()) {
                        fetchCinemetaCatalog("series", null)
                    } else {
                        fetchCinemetaCatalog("series", cleanQuery)
                    }
                }
            } else {
                null
            }

            val movies = movieDeferred?.await().orEmpty()
            val series = seriesDeferred?.await().orEmpty()

            val merged = mutableListOf<WatchGuideMovie>()
            val seen = LinkedHashSet<String>()
            fun addUnique(item: WatchGuideMovie) {
                val key = item.imdbId.ifBlank { WatchGuideCatalog.normalizeTitle(item.title) }
                if (key.isNotBlank() && seen.add(key)) {
                    merged.add(item)
                }
            }

            val maxLen = maxOf(movies.size, series.size)
            for (i in 0 until maxLen) {
                if (i < movies.size) addUnique(movies[i])
                if (i < series.size) addUnique(series[i])
            }

            if (cleanQuery.isNotBlank() && merged.size < 4) {
                fetchImdbSuggestions(cleanQuery, filter).forEach(::addUnique)
            }

            merged.take(24)
        }

        if (result.isNotEmpty()) {
            discoveryCache.put(cacheKey, result)
        }
        result
    }

    suspend fun resolveViewingGuide(
        seedTitle: String,
        seedImdbId: String = "",
        seedIsSeries: Boolean = false,
        seedLink: String = "",
        seedImageUrl: String = "",
        seedProviderUrl: String = "",
        seedScraperValue: String = "",
        guideId: String = "",
        tmdbApiKey: String = "",
        forceRefresh: Boolean = false
    ): ResolvedWatchGuide = withContext(Dispatchers.IO) {
        val cleanTitle = seedTitle.trim()
        val cleanGuideId = guideId.trim()
        val effectiveIsSeries = seedIsSeries || WatchGuideCatalog.looksLikeSeriesTitle(cleanTitle)
        val primaryType = if (effectiveIsSeries) "series" else "movie"
        val altType = if (effectiveIsSeries) "movie" else "series"
        val searchableTitle = TitleUtils.getSearchableTitle(cleanTitle).ifBlank { cleanTitle }

        val seedMovie = WatchGuideMovie(
            title = cleanTitle.ifBlank { "Viewing Guide" },
            imdbId = imdbIdRegex.find(seedImdbId)?.value.orEmpty(),
            posterUrl = seedImageUrl,
            postLink = seedLink,
            providerUrl = seedProviderUrl,
            scraperValue = seedScraperValue,
            isSeries = effectiveIsSeries,
            guideId = cleanGuideId
        )

        // 1. Direct live MCU guide lookup
        if (cleanGuideId == "mcu") {
            fetchMcuGuide(forceRefresh = forceRefresh)?.let { mcu ->
                val injected = injectSeedMetadata(mcu, seedMovie)
                val initialPhase = if (seedMovie.imdbId.isNotBlank() || cleanTitle.isNotBlank()) {
                    WatchGuideCatalog.findInitialPhaseIndex(injected.phases, seedMovie.imdbId, cleanTitle)
                } else {
                    0
                }
                return@withContext ResolvedWatchGuide(injected, initialPhase)
            }
        }

        // 2. Direct keyless TMDB Collections ID lookup
        if (cleanGuideId.startsWith("ctmdb.")) {
            val cached = if (!forceRefresh) guideCache.get(cleanGuideId) else null
            val col = cached ?: fetchCtmdbCollectionById(cleanGuideId)
            if (col != null) {
                guideCache.put(cleanGuideId, col)
                val injected = injectSeedMetadata(col, seedMovie)
                return@withContext ResolvedWatchGuide(injected, 0)
            }
        }

        // 3. Resolve IMDb ID via Cinemeta / IMDb suggestions
        val resolvedImdb = imdbIdRegex.find(seedImdbId)?.value
            ?: searchCinemetaImdbId(searchableTitle, primaryType)
            ?: searchCinemetaImdbId(searchableTitle, altType)
            ?: searchImdbSuggestionId(searchableTitle)

        val resolvedSeed = seedMovie.copy(
            imdbId = resolvedImdb.orEmpty(),
            posterUrl = seedImageUrl.ifBlank {
                resolvedImdb?.let(WatchGuideCatalog::metahubPoster).orEmpty()
            }
        )

        // 4. Match against live MCU guide (by IMDb ID or normalized title)
        val mcuGuide = fetchMcuGuide(forceRefresh = forceRefresh)
        if (mcuGuide != null) {
            val normSeed = WatchGuideCatalog.normalizeTitle(cleanTitle)
            val mcuPhaseIdx = mcuGuide.phases.indexOfFirst { phase ->
                phase.movies.any { movie ->
                    (!resolvedImdb.isNullOrBlank() && movie.imdbId.equals(resolvedImdb, ignoreCase = true)) ||
                        (normSeed.isNotEmpty() && WatchGuideCatalog.normalizeTitle(movie.title) == normSeed)
                }
            }
            if (mcuPhaseIdx >= 0) {
                val injected = injectSeedMetadata(mcuGuide, resolvedSeed)
                return@withContext ResolvedWatchGuide(injected, mcuPhaseIdx)
            }
        }

        val cacheKey = resolvedImdb?.lowercase(Locale.US)
            ?: WatchGuideCatalog.normalizeTitle(cleanTitle)
        val cached = if (!forceRefresh && cacheKey.isNotBlank()) guideCache.get(cacheKey) else null
        if (cached != null) {
            val injected = injectSeedMetadata(cached, resolvedSeed)
            val initialPhase = WatchGuideCatalog.findInitialPhaseIndex(
                phases = injected.phases,
                seedImdbId = resolvedImdb.orEmpty(),
                seedTitle = cleanTitle
            )
            return@withContext ResolvedWatchGuide(injected, initialPhase)
        }

        val cleanTmdbKey = tmdbApiKey.trim()
        var collection: WatchGuideCollection? = null

        // 5. Keyless TMDB Collections by IMDb ID (and optional official TMDB API v3 fallback)
        if (!resolvedImdb.isNullOrBlank() && !effectiveIsSeries) {
            val ctmdbId = findCtmdbCollectionIdForImdb(resolvedImdb)
            if (ctmdbId != null) {
                collection = fetchCtmdbCollectionById(ctmdbId)
            }
            if (collection == null && cleanTmdbKey.isNotEmpty()) {
                collection = fetchTmdbCollection(cleanTmdbKey, resolvedImdb)
            }
        }

        // 6. Keyless TMDB Collections title search fallback
        if (collection == null && searchableTitle.length >= 2 && !effectiveIsSeries) {
            val firstHit = fetchCtmdbCatalog(searchableTitle).firstOrNull()
            if (firstHit != null) {
                collection = fetchCtmdbCollectionById(firstHit.id)
            }
        }

        // 7. Final fallback (web series & standalone titles): Cinemeta similar titles
        if (collection == null) {
            val extras = CinemetaExtrasResolver.fetchExtras(
                imdbId = resolvedImdb.orEmpty(),
                title = cleanTitle,
                isSeries = effectiveIsSeries,
                tmdbApiKey = cleanTmdbKey
            )
            val related = extras.similar.take(8).map { item ->
                WatchGuideMovie(
                    title = item.title,
                    year = item.year,
                    imdbId = item.imdbId,
                    posterUrl = item.posterUrl.ifBlank {
                        item.imdbId.takeIf { it.startsWith("tt") }?.let(WatchGuideCatalog::metahubPoster).orEmpty()
                    },
                    providerUrl = seedProviderUrl,
                    scraperValue = seedScraperValue,
                    isSeries = effectiveIsSeries
                )
            }
            val items = (listOf(resolvedSeed) + related)
                .distinctBy { it.imdbId.ifBlank { WatchGuideCatalog.normalizeTitle(it.title) } }
            val phases = WatchGuideCatalog.partitionIntoPhases(items)
            collection = WatchGuideCollection(
                id = "related_${cacheKey.ifBlank { "seed" }}",
                title = resolvedSeed.title,
                subtitle = if (related.isNotEmpty()) {
                    "Related viewing order • ${items.size} titles"
                } else {
                    "Viewing order"
                },
                phases = phases
            )
        }

        if (cacheKey.isNotBlank() && collection.totalItems > 1) {
            guideCache.put(cacheKey, collection)
        }

        val injected = injectSeedMetadata(collection, resolvedSeed)
        val initialPhase = WatchGuideCatalog.findInitialPhaseIndex(
            phases = injected.phases,
            seedImdbId = resolvedImdb.orEmpty(),
            seedTitle = cleanTitle
        )
        ResolvedWatchGuide(injected, initialPhase)
    }

    private suspend fun fetchMcuGuide(forceRefresh: Boolean = false): WatchGuideCollection? {
        if (!forceRefresh) {
            cachedMcuGuide?.let { return it }
        }
        return coroutineScope {
            val moviesDeferred = async { getJson("$MCU_API_BASE/movies?page=1&limit=100") }
            val tvDeferred = async { getJson("$MCU_API_BASE/tvshows?page=1&limit=100") }
            val parsed = WatchGuideCatalog.parseMcuApiGuide(
                moviesRoot = moviesDeferred.await(),
                tvRoot = tvDeferred.await()
            )
            if (parsed != null) {
                cachedMcuGuide = parsed
            }
            parsed ?: cachedMcuGuide
        }
    }

    private fun fetchCtmdbCatalog(query: String): List<WatchGuideCollection> {
        val url = if (query.isBlank()) {
            "$CTMDB_BASE/catalog/collections/ctmdb.popular.json"
        } else {
            val encoded = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
            "$CTMDB_BASE/catalog/collections/ctmdb.search/search=$encoded.json"
        }
        val root = getJson(url) ?: return emptyList()
        return WatchGuideCatalog.parseCtmdbCatalog(root)
    }

    private fun fetchCtmdbCollectionById(collectionId: String): WatchGuideCollection? {
        if (!collectionId.startsWith("ctmdb.")) return null
        val root = getJson("$CTMDB_BASE/meta/movie/$collectionId.json") ?: return null
        return WatchGuideCatalog.parseCtmdbCollectionMeta(root)
    }

    private fun findCtmdbCollectionIdForImdb(imdbId: String): String? {
        if (!imdbIdRegex.matches(imdbId)) return null
        val root = getJson("$CTMDB_BASE/stream/movie/$imdbId.json") ?: return null
        return WatchGuideCatalog.parseCtmdbCollectionIdFromStreams(root)
    }

    private fun injectSeedMetadata(
        collection: WatchGuideCollection,
        seed: WatchGuideMovie
    ): WatchGuideCollection {
        if (seed.postLink.isBlank() && seed.posterUrl.isBlank()) return collection
        val seedNorm = WatchGuideCatalog.normalizeTitle(seed.title)
        val updatedPhases = collection.phases.map { phase ->
            phase.copy(
                movies = phase.movies.map { movie ->
                    val sameImdb = seed.imdbId.isNotBlank() &&
                        movie.imdbId.equals(seed.imdbId, ignoreCase = true)
                    val sameTitle = seedNorm.isNotEmpty() &&
                        WatchGuideCatalog.normalizeTitle(movie.title) == seedNorm
                    if (sameImdb || sameTitle) {
                        movie.copy(
                            postLink = seed.postLink.ifBlank { movie.postLink },
                            providerUrl = seed.providerUrl.ifBlank { movie.providerUrl },
                            scraperValue = seed.scraperValue.ifBlank { movie.scraperValue },
                            posterUrl = movie.posterUrl.ifBlank { seed.posterUrl }
                        )
                    } else {
                        movie
                    }
                }
            )
        }
        return collection.copy(phases = updatedPhases)
    }

    private fun fetchTmdbCollection(apiKey: String, imdbId: String): WatchGuideCollection? {
        return try {
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
            val findRoot = getJson(
                "https://api.themoviedb.org/3/find/$imdbId?api_key=$encodedKey&external_source=imdb_id&language=en-US"
            ) ?: return null
            val movieHit = findRoot.optArray("movie_results")
                ?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
                ?: return null
            val movieId = movieHit.optLong("id")
            if (movieId <= 0L) return null

            val details = getJson(
                "https://api.themoviedb.org/3/movie/$movieId?api_key=$encodedKey&language=en-US"
            ) ?: return null
            val collectionObj = details.optObj("belongs_to_collection") ?: return null
            val colId = collectionObj.optLong("id")
            if (colId <= 0L) return null

            val colRoot = getJson(
                "https://api.themoviedb.org/3/collection/$colId?api_key=$encodedKey&language=en-US"
            ) ?: return null
            val name = colRoot.optStr("name").ifBlank { "Viewing Guide" }
            val parts = colRoot.optArray("parts") ?: return null

            val movies = parts.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val obj = el.asJsonObject
                val title = obj.optStr("title")
                if (title.isBlank()) return@mapNotNull null
                val year = obj.optStr("release_date").take(4)
                val poster = obj.optStr("poster_path").let { p ->
                    if (p.startsWith("/")) "https://image.tmdb.org/t/p/w342$p" else ""
                }
                WatchGuideMovie(
                    title = title,
                    year = year,
                    posterUrl = poster,
                    isSeries = false
                )
            }.sortedWith(
                compareBy<WatchGuideMovie> { it.year.toIntOrNull() ?: Int.MAX_VALUE }
                    .thenBy { it.title.lowercase(Locale.US) }
            )

            if (movies.size < 2) return null
            WatchGuideCollection(
                id = "tmdb_col_$colId",
                title = name,
                subtitle = "${movies.size} connected titles • Movies",
                phases = WatchGuideCatalog.partitionIntoPhases(movies)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchCinemetaCatalog(type: String, query: String?): List<WatchGuideMovie> {
        val url = if (query.isNullOrBlank()) {
            "https://v3-cinemeta.strem.io/catalog/$type/top.json"
        } else {
            val encoded = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
            "https://v3-cinemeta.strem.io/catalog/$type/top/search=$encoded.json"
        }
        val root = getJson(url) ?: return emptyList()
        val metas = root.optArray("metas") ?: return emptyList()
        val isSeries = type == "series"
        return metas.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val obj = el.asJsonObject
            val id = obj.optStr("imdb_id").ifBlank { obj.optStr("id") }
            val name = obj.optStr("name")
            if (name.isBlank()) return@mapNotNull null
            val poster = obj.optStr("poster").ifBlank {
                id.takeIf { it.startsWith("tt") }?.let(WatchGuideCatalog::metahubPoster).orEmpty()
            }
            val year = obj.optStr("releaseInfo").ifBlank { obj.optStr("year") }.take(9)
            WatchGuideMovie(
                title = name,
                year = year,
                imdbId = id,
                posterUrl = poster,
                isSeries = isSeries
            )
        }.take(24)
    }

    private fun fetchImdbSuggestions(query: String, filter: WatchGuideFilter): List<WatchGuideMovie> {
        val clean = query.trim().lowercase(Locale.US)
        if (clean.length < 2) return emptyList()
        return try {
            val firstChar = if (clean[0] in 'a'..'z' || clean[0] in '0'..'9') clean[0] else 'x'
            val encoded = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
            val root = getJson("https://v3.sg.media-imdb.com/suggestion/titles/$firstChar/$encoded.json")
                ?: return emptyList()
            val list = root.optArray("d") ?: return emptyList()
            list.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val obj = el.asJsonObject
                val id = obj.optStr("id")
                if (!id.startsWith("tt")) return@mapNotNull null
                val qid = obj.optStr("qid").lowercase(Locale.US)
                val isSeries = qid.contains("series") || qid.contains("tv")
                if (filter == WatchGuideFilter.MOVIES && isSeries) return@mapNotNull null
                if (filter == WatchGuideFilter.WEB_SERIES && !isSeries) return@mapNotNull null
                val title = obj.optStr("l")
                if (title.isBlank()) return@mapNotNull null
                val year = obj.get("y")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                val poster = obj.optObj("i")?.optStr("imageUrl").orEmpty()
                    .ifBlank { WatchGuideCatalog.metahubPoster(id) }
                WatchGuideMovie(
                    title = title,
                    year = year,
                    imdbId = id,
                    posterUrl = poster,
                    isSeries = isSeries
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun searchCinemetaImdbId(title: String, type: String): String? {
        if (title.isBlank()) return null
        return try {
            val encoded = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
            val root = getJson("https://v3-cinemeta.strem.io/catalog/$type/top/search=$encoded.json")
                ?: return null
            val metas = root.optArray("metas") ?: return null
            for (el in metas) {
                if (!el.isJsonObject) continue
                val id = el.asJsonObject.let { it.optStr("imdb_id").ifBlank { it.optStr("id") } }
                if (id.startsWith("tt")) return id
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun searchImdbSuggestionId(title: String): String? {
        val clean = title.trim().lowercase(Locale.US)
        if (clean.length < 2) return null
        return try {
            val firstChar = if (clean[0] in 'a'..'z' || clean[0] in '0'..'9') clean[0] else 'x'
            val encoded = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
            val root = getJson("https://v3.sg.media-imdb.com/suggestion/titles/$firstChar/$encoded.json")
                ?: return null
            val list = root.optArray("d") ?: return null
            for (el in list) {
                if (!el.isJsonObject) continue
                val id = el.asJsonObject.optStr("id")
                if (id.startsWith("tt")) return id
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun getJson(
        url: String,
        accept: String? = null,
        userAgent: String = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    ): JsonObject? {
        return try {
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
            if (accept != null) {
                builder.header("Accept", accept)
            }
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body.string()
                val parsed = JsonParser.parseString(body)
                if (parsed.isJsonObject) parsed.asJsonObject else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun JsonObject.optObj(key: String): JsonObject? =
        get(key)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject.optArray(key: String): JsonArray? =
        get(key)?.takeIf { it.isJsonArray }?.asJsonArray

    private fun JsonObject.optStr(key: String): String =
        get(key)?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asString?.trim().orEmpty()

    private fun JsonObject.optLong(key: String): Long =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asLong ?: 0L
}
