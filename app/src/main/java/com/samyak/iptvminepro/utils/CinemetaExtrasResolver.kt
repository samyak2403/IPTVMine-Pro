package com.samyak.iptvminepro.utils

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class CreditPerson(
    val name: String,
    val role: String = "",
    val imageUrl: String = ""
)

data class SimilarTitle(
    val imdbId: String,
    val title: String,
    val posterUrl: String = "",
    val rating: String = "",
    val year: String = ""
)

data class MovieExtras(
    val cast: List<CreditPerson> = emptyList(),
    val crew: List<CreditPerson> = emptyList(),
    val photos: List<String> = emptyList(),
    val similar: List<SimilarTitle> = emptyList(),
    val rating: String = ""
)

/**
 * Fetches Cast, Crew, and Photo URLs by combining Cinemeta (top-billed cast & photos),
 * Wikidata SPARQL (full cast with character roles & crew), TVMaze (series cast),
 * and IMDb Suggestions (IMDb ID fallback & person headshots).
 */
object CinemetaExtrasResolver {
    private val client = OkHttpClient.Builder()
        .dns(com.samyak.player.dns.DnsPreferenceManager.appDns)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val imdbIdRegex = Regex("tt\\d+")
    private val rawWikidataIdRegex = Regex("^Q\\d+$")
    private val personImageCache = ConcurrentHashMap<String, String>()

    suspend fun fetchExtras(
        imdbId: String,
        title: String,
        isSeries: Boolean,
        tmdbApiKey: String = ""
    ): MovieExtras = withContext(Dispatchers.IO) {
        val primaryType = if (isSeries) "series" else "movie"
        val altType = if (isSeries) "movie" else "series"
        val searchableTitle = TitleUtils.getSearchableTitle(title).ifBlank { title.trim() }

        val resolvedImdb = imdbIdRegex.find(imdbId)?.value
            ?: searchCinemetaImdbId(searchableTitle, primaryType)
            ?: searchCinemetaImdbId(searchableTitle, altType)
            ?: searchImdbSuggestionId(searchableTitle)

        val cleanTmdbKey = tmdbApiKey.trim()
        if (cleanTmdbKey.isNotEmpty() && !resolvedImdb.isNullOrBlank()) {
            val tmdbExtras = fetchFromTmdb(
                apiKey = cleanTmdbKey,
                imdbId = resolvedImdb,
                preferTv = isSeries
            )
            if (tmdbExtras != null && (tmdbExtras.cast.isNotEmpty() || tmdbExtras.photos.isNotEmpty() || tmdbExtras.rating.isNotEmpty())) {
                return@withContext tmdbExtras
            }
        }

        if (resolvedImdb.isNullOrBlank()) {
            return@withContext MovieExtras()
        }

        val (cinemetaResult, wikidataResult, tvMazeData) = coroutineScope {
            val cinemetaDeferred = async {
                val primaryMeta = fetchCinemetaMeta(resolvedImdb, primaryType)
                val fallbackMeta = if (
                    primaryMeta == null ||
                    (parseCast(primaryMeta).isEmpty() && parseCrew(primaryMeta).isEmpty())
                ) {
                    fetchCinemetaMeta(resolvedImdb, altType)
                } else {
                    null
                }
                val meta = primaryMeta ?: fallbackMeta
                val resolvedType = if (primaryMeta != null) primaryType else altType
                if (meta == null) {
                    CinemetaMetaResult(resolvedType = resolvedType)
                } else {
                    CinemetaMetaResult(
                        cast = parseCast(meta).ifEmpty { fallbackMeta?.let(::parseCast).orEmpty() },
                        crew = parseCrew(meta).ifEmpty { fallbackMeta?.let(::parseCrew).orEmpty() },
                        photos = parsePhotos(meta).ifEmpty { fallbackMeta?.let(::parsePhotos).orEmpty() },
                        genres = parseGenres(meta).ifEmpty { fallbackMeta?.let(::parseGenres).orEmpty() },
                        resolvedType = resolvedType,
                        rating = parseRating(meta).ifEmpty { fallbackMeta?.let(::parseRating).orEmpty() }
                    )
                }
            }
            val wikidataDeferred = async { fetchWikidataCredits(resolvedImdb) }
            val tvMazeDeferred = async {
                if (isSeries) fetchTvMazeShowData(resolvedImdb) else emptyList<CreditPerson>() to ""
            }
            Triple(cinemetaDeferred.await(), wikidataDeferred.await(), tvMazeDeferred.await())
        }

        val cinemetaCast = cinemetaResult.cast
        val cinemetaCrew = cinemetaResult.crew
        val photos = cinemetaResult.photos
        val genres = cinemetaResult.genres
        val resolvedType = cinemetaResult.resolvedType
        val cinemetaRating = cinemetaResult.rating
        val (tvMazeCast, tvMazeRating) = tvMazeData
        val (wikidataCast, wikidataCrew) = wikidataResult

        // Merge in priority order: TVMaze (series roles+images) / Cinemeta (top-billed) + Wikidata (full cast)
        val mergedCast = mergeCredits(
            primary = if (tvMazeCast.isNotEmpty()) tvMazeCast else cinemetaCast,
            secondary = if (tvMazeCast.isNotEmpty()) cinemetaCast + wikidataCast else wikidataCast
        ).take(32)

        val mergedCrew = mergeCredits(
            primary = cinemetaCrew,
            secondary = wikidataCrew
        ).take(20)

        val (enrichedCast, enrichedCrew, similarTitles) = coroutineScope {
            val castJob = async { enrichPersonImages(mergedCast, maxLookups = 24) }
            val crewJob = async { enrichPersonImages(mergedCrew, maxLookups = 12) }
            val similarJob = async {
                fetchSimilarTitles(
                    currentImdbId = resolvedImdb,
                    currentTitle = title,
                    type = resolvedType,
                    genres = genres
                )
            }
            Triple(castJob.await(), crewJob.await(), similarJob.await())
        }

        MovieExtras(
            cast = enrichedCast,
            crew = enrichedCrew,
            photos = photos,
            similar = similarTitles,
            rating = cinemetaRating.ifEmpty { tvMazeRating }
        )
    }

    internal fun mergeCredits(
        primary: List<CreditPerson>,
        secondary: List<CreditPerson>
    ): List<CreditPerson> {
        val byKey = LinkedHashMap<String, CreditPerson>()
        fun addOrEnrich(person: CreditPerson) {
            val cleanName = person.name.trim()
            if (cleanName.isBlank()) return
            val key = cleanName.lowercase(Locale.US)
            val existing = byKey[key]
            if (existing == null) {
                byKey[key] = person.copy(name = cleanName)
            } else {
                byKey[key] = existing.copy(
                    role = existing.role.ifBlank { person.role },
                    imageUrl = existing.imageUrl.ifBlank { person.imageUrl }
                )
            }
        }
        primary.forEach(::addOrEnrich)
        secondary.forEach(::addOrEnrich)
        return byKey.values.toList()
    }

    private fun fetchWikidataCredits(imdbId: String): Pair<List<CreditPerson>, List<CreditPerson>> {
        if (!imdbIdRegex.matches(imdbId)) return emptyList<CreditPerson>() to emptyList()
        val sparql = """
            SELECT ?kind ?personLabel ?roleLabel ?pic WHERE {
              {
                SELECT ?kind ?person ?role ?pic WHERE {
                  ?film wdt:P345 "$imdbId".
                  ?film p:P161 ?stmt.
                  ?stmt ps:P161 ?person.
                  BIND("cast" AS ?kind)
                  OPTIONAL { ?stmt pq:P453 ?role. }
                  OPTIONAL { ?person wdt:P18 ?pic. }
                } LIMIT 40
              } UNION {
                SELECT ?kind ?person ?roleLabel ?pic WHERE {
                  ?film wdt:P345 "$imdbId".
                  VALUES (?prop ?roleLabel) {
                    (wdt:P57 "Director")
                    (wdt:P58 "Writer")
                    (wdt:P162 "Producer")
                    (wdt:P344 "Cinematographer")
                    (wdt:P86 "Composer")
                  }
                  ?film ?prop ?person.
                  BIND("crew" AS ?kind)
                  OPTIONAL { ?person wdt:P18 ?pic. }
                } LIMIT 25
              }
              SERVICE wikibase:label { bd:serviceParam wikibase:language "en,mul". }
            }
        """.trimIndent()

        val encodedQuery = URLEncoder.encode(sparql, "UTF-8")
        val url = "https://query.wikidata.org/sparql?format=json&query=$encodedQuery"
        val root = getJson(
            url = url,
            accept = "application/sparql-results+json",
            userAgent = "IPTVMinePro/1.0 (https://github.com/samyak2403/IPTVMine-Pro)"
        ) ?: return emptyList<CreditPerson>() to emptyList()

        return parseWikidataCredits(root)
    }

    internal fun parseWikidataCredits(root: JsonObject): Pair<List<CreditPerson>, List<CreditPerson>> {
        val bindings = root.optObj("results")?.optArray("bindings")
            ?: return emptyList<CreditPerson>() to emptyList()

        val cast = mutableListOf<CreditPerson>()
        val crew = mutableListOf<CreditPerson>()

        for (el in bindings) {
            if (!el.isJsonObject) continue
            val row = el.asJsonObject
            val kind = row.optObj("kind")?.optStr("value").orEmpty()
            val name = row.optObj("personLabel")?.optStr("value").orEmpty()
            if (name.isBlank() || rawWikidataIdRegex.matches(name)) continue

            val rawRole = row.optObj("roleLabel")?.optStr("value").orEmpty()
            val role = if (rawWikidataIdRegex.matches(rawRole)) "" else rawRole
            val rawPic = row.optObj("pic")?.optStr("value").orEmpty()
            val imageUrl = normalizeWikimediaImageUrl(rawPic)

            val person = CreditPerson(name = name, role = role, imageUrl = imageUrl)
            if (kind == "cast") {
                cast.add(person)
            } else if (kind == "crew") {
                crew.add(person)
            }
        }

        return mergeCredits(cast, emptyList()) to mergeCredits(crew, emptyList())
    }

    internal fun normalizeWikimediaImageUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        val httpsUrl = if (trimmed.startsWith("http://")) {
            "https://${trimmed.removePrefix("http://")}"
        } else {
            trimmed
        }
        val lower = httpsUrl.lowercase(Locale.US)
        if (lower.endsWith(".tif") || lower.endsWith(".tiff") ||
            lower.endsWith(".svg") || lower.endsWith(".ogg") ||
            lower.endsWith(".ogv") || lower.endsWith(".webm")
        ) {
            return ""
        }
        return if (httpsUrl.contains("commons.wikimedia.org/wiki/Special:FilePath/") && !httpsUrl.contains("?")) {
            "$httpsUrl?width=400"
        } else {
            httpsUrl
        }
    }

    private fun fetchCinemetaMeta(imdbId: String, type: String): JsonObject? {
        val root = getJson("https://v3-cinemeta.strem.io/meta/$type/$imdbId.json") ?: return null
        return root.optObj("meta")
    }

    private fun searchCinemetaImdbId(title: String, type: String): String? {
        if (title.isBlank()) return null
        return try {
            val encoded = URLEncoder.encode(title, "UTF-8")
            val root = getJson("https://v3-cinemeta.strem.io/catalog/$type/top/search=$encoded.json")
                ?: return null
            val metas = root.optArray("metas") ?: return null
            for (el in metas) {
                if (!el.isJsonObject) continue
                val item = el.asJsonObject
                val id = item.optStr("imdb_id").ifBlank { item.optStr("id") }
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

    private fun fetchTvMazeShowData(imdbId: String): Pair<List<CreditPerson>, String> {
        return try {
            val root = getJson("https://api.tvmaze.com/lookup/shows?imdb=$imdbId&embed=cast")
                ?: return emptyList<CreditPerson>() to ""
            val rating = formatRating(root.optObj("rating")?.optDouble("average")?.takeIf { it > 0.0 }?.toString())
            val embedded = root.optObj("_embedded") ?: return emptyList<CreditPerson>() to rating
            val castArr = embedded.optArray("cast") ?: return emptyList<CreditPerson>() to rating
            val cast = castArr.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val item = el.asJsonObject
                val person = item.optObj("person") ?: return@mapNotNull null
                val name = person.optStr("name")
                if (name.isBlank()) return@mapNotNull null
                val character = item.optObj("character")?.optStr("name").orEmpty()
                val image = person.optObj("image")?.let { img ->
                    img.optStr("medium").ifBlank { img.optStr("original") }
                }.orEmpty()
                CreditPerson(name = name, role = character, imageUrl = image)
            }
            cast to rating
        } catch (_: Exception) {
            emptyList<CreditPerson>() to ""
        }
    }

    internal fun formatRating(raw: String?): String {
        val cleaned = raw?.trim()?.removeSuffix("/10")?.trim().orEmpty()
        if (cleaned.isEmpty()) return ""
        val value = cleaned.toDoubleOrNull() ?: return ""
        if (!value.isFinite() || value <= 0.0 || value > 10.0) return ""
        return String.format(Locale.US, "%.1f/10", value)
    }

    internal fun parseRating(meta: JsonObject): String {
        val imdbEl = meta.get("imdbRating")
        val imdbRaw = when {
            imdbEl == null || !imdbEl.isJsonPrimitive -> ""
            imdbEl.asJsonPrimitive.isString -> imdbEl.asString
            imdbEl.asJsonPrimitive.isNumber -> imdbEl.asDouble.toString()
            else -> ""
        }
        formatRating(imdbRaw).takeIf { it.isNotEmpty() }?.let { return it }

        val voteEl = meta.get("vote_average")
        val voteRaw = when {
            voteEl == null || !voteEl.isJsonPrimitive -> ""
            voteEl.asJsonPrimitive.isString -> voteEl.asString
            voteEl.asJsonPrimitive.isNumber -> voteEl.asDouble.toString()
            else -> ""
        }
        return formatRating(voteRaw)
    }

    private suspend fun enrichPersonImages(
        people: List<CreditPerson>,
        maxLookups: Int
    ): List<CreditPerson> {
        if (people.isEmpty() || people.all { it.imageUrl.isNotBlank() }) return people
        var missingSeen = 0
        return coroutineScope {
            people.map { person ->
                val shouldLookup = person.imageUrl.isBlank() && missingSeen < maxLookups
                if (person.imageUrl.isBlank()) missingSeen++
                async {
                    if (!shouldLookup) return@async person
                    val img = fetchPersonImageFromImdb(person.name)
                    if (img.isNotBlank()) person.copy(imageUrl = img) else person
                }
            }.awaitAll()
        }
    }

    private fun fetchPersonImageFromImdb(name: String): String {
        val clean = name.trim().lowercase(Locale.US)
        if (clean.length < 2) return ""
        personImageCache[clean]?.let { return it }

        val url = try {
            val firstChar = if (clean[0] in 'a'..'z' || clean[0] in '0'..'9') clean[0] else 'x'
            val encoded = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
            val root = getJson("https://v3.sg.media-imdb.com/suggestion/$firstChar/$encoded.json")
                ?: return ""
            val list = root.optArray("d") ?: return ""
            var exactMatch = ""
            var fallbackMatch = ""
            for (el in list) {
                if (!el.isJsonObject) continue
                val obj = el.asJsonObject
                val id = obj.optStr("id")
                if (!id.startsWith("nm")) continue
                val label = obj.optStr("l")
                val imageUrl = obj.optObj("i")?.optStr("imageUrl").orEmpty()
                if (imageUrl.isBlank()) continue
                if (label.equals(name.trim(), ignoreCase = true)) {
                    exactMatch = imageUrl
                    break
                }
                if (fallbackMatch.isBlank()) {
                    fallbackMatch = imageUrl
                }
            }
            exactMatch.ifBlank { fallbackMatch }
        } catch (_: Exception) {
            ""
        }

        if (url.isNotBlank()) {
            personImageCache[clean] = url
        }
        return url
    }

    internal fun parseCast(meta: JsonObject): List<CreditPerson> {
        val creditsCast = meta.optArray("credits_cast")
        if (creditsCast != null && creditsCast.size() > 0) {
            return creditsCast.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val obj = el.asJsonObject
                val name = obj.optStr("name")
                if (name.isBlank()) return@mapNotNull null
                val character = obj.optStr("character")
                val profile = obj.optStr("profile_path").let { path ->
                    when {
                        path.startsWith("http") -> path
                        path.startsWith("/") -> "https://image.tmdb.org/t/p/w342$path"
                        else -> ""
                    }
                }
                CreditPerson(name = name, role = character, imageUrl = profile)
            }
        }
        return meta.optArray("cast").toStringList().map { CreditPerson(name = it) }
    }

    internal fun parseCrew(meta: JsonObject): List<CreditPerson> {
        val creditsCrew = meta.optArray("credits_crew")
        if (creditsCrew != null && creditsCrew.size() > 0) {
            return creditsCrew.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val obj = el.asJsonObject
                val name = obj.optStr("name")
                if (name.isBlank()) return@mapNotNull null
                val role = obj.optStr("job").ifBlank { obj.optStr("department") }
                val profile = obj.optStr("profile_path").let { path ->
                    when {
                        path.startsWith("http") -> path
                        path.startsWith("/") -> "https://image.tmdb.org/t/p/w342$path"
                        else -> ""
                    }
                }
                CreditPerson(name = name, role = role, imageUrl = profile)
            }
        }
        val directors = meta.optArray("director").toStringList()
            .map { CreditPerson(name = it, role = "Director") }
        val writers = meta.optArray("writer").toStringList()
            .map { CreditPerson(name = it, role = "Writer") }
        return mergeCredits(directors, writers)
    }

    private fun fetchFromTmdb(
        apiKey: String,
        imdbId: String,
        preferTv: Boolean
    ): MovieExtras? {
        return try {
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
            val findRoot = getJson(
                "https://api.themoviedb.org/3/find/$imdbId?api_key=$encodedKey&external_source=imdb_id&language=en-US"
            ) ?: return null
            val movieResults = findRoot.optArray("movie_results")
            val tvResults = findRoot.optArray("tv_results")

            val (mediaType, tmdbId) = if (preferTv) {
                val tvId = tvResults?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.optLong("id")
                val mvId = movieResults?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.optLong("id")
                when {
                    tvId != null && tvId > 0L -> "tv" to tvId
                    mvId != null && mvId > 0L -> "movie" to mvId
                    else -> return null
                }
            } else {
                val mvId = movieResults?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.optLong("id")
                val tvId = tvResults?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.optLong("id")
                when {
                    mvId != null && mvId > 0L -> "movie" to mvId
                    tvId != null && tvId > 0L -> "tv" to tvId
                    else -> return null
                }
            }

            val append = if (mediaType == "tv") {
                "aggregate_credits,images,recommendations"
            } else {
                "credits,images,recommendations"
            }
            val details = getJson(
                "https://api.themoviedb.org/3/$mediaType/$tmdbId?api_key=$encodedKey&append_to_response=$append&include_image_language=en,null&language=en-US"
            ) ?: return null

            val creditRoot = if (mediaType == "tv") details.optObj("aggregate_credits") else details.optObj("credits")
            val cast = creditRoot?.optArray("cast")?.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val obj = el.asJsonObject
                val name = obj.optStr("name")
                if (name.isBlank()) return@mapNotNull null
                val role = if (mediaType == "tv") {
                    obj.optArray("roles")?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.optStr("character").orEmpty()
                } else {
                    obj.optStr("character")
                }
                val profile = obj.optStr("profile_path").let { p ->
                    if (p.startsWith("/")) "https://image.tmdb.org/t/p/w342$p" else ""
                }
                CreditPerson(name = name, role = role, imageUrl = profile)
            }.orEmpty().take(32)

            val crew = creditRoot?.optArray("crew")?.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val obj = el.asJsonObject
                val name = obj.optStr("name")
                if (name.isBlank()) return@mapNotNull null
                val role = if (mediaType == "tv") {
                    obj.optArray("jobs")?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.optStr("job")
                        ?: obj.optStr("department")
                } else {
                    obj.optStr("job").ifBlank { obj.optStr("department") }
                }
                val profile = obj.optStr("profile_path").let { p ->
                    if (p.startsWith("/")) "https://image.tmdb.org/t/p/w342$p" else ""
                }
                CreditPerson(name = name, role = role, imageUrl = profile)
            }.orEmpty().let { mergeCredits(it, emptyList()) }.take(20)

            val photos = linkedSetOf<String>()
            details.optStr("backdrop_path").takeIf { it.startsWith("/") }?.let {
                photos.add("https://image.tmdb.org/t/p/w780$it")
            }
            details.optObj("images")?.optArray("backdrops")?.take(12)?.forEach { el ->
                if (el.isJsonObject) {
                    val path = el.asJsonObject.optStr("file_path")
                    if (path.startsWith("/")) photos.add("https://image.tmdb.org/t/p/w780$path")
                }
            }

            val similar = details.optObj("recommendations")?.optArray("results")?.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val obj = el.asJsonObject
                val recTitle = obj.optStr("title").ifBlank { obj.optStr("name") }
                if (recTitle.isBlank()) return@mapNotNull null
                val poster = obj.optStr("poster_path").let { p ->
                    if (p.startsWith("/")) "https://image.tmdb.org/t/p/w342$p" else ""
                }
                val year = obj.optStr("release_date").ifBlank { obj.optStr("first_air_date") }.take(4)
                val ratingVal = obj.optDouble("vote_average")
                val rating = if (ratingVal > 0.0) String.format(Locale.US, "%.1f", ratingVal) else ""
                SimilarTitle(
                    imdbId = "",
                    title = recTitle,
                    posterUrl = poster,
                    rating = rating,
                    year = year
                )
            }.orEmpty().take(16)

            val rating = formatRating(details.optDouble("vote_average").takeIf { it > 0.0 }?.toString())
            MovieExtras(
                cast = cast,
                crew = crew,
                photos = photos.toList(),
                similar = similar,
                rating = rating
            )
        } catch (_: Exception) {
            null
        }
    }

    private data class CinemetaMetaResult(
        val cast: List<CreditPerson> = emptyList(),
        val crew: List<CreditPerson> = emptyList(),
        val photos: List<String> = emptyList(),
        val genres: List<String> = emptyList(),
        val resolvedType: String = "movie",
        val rating: String = ""
    )

    private fun parseGenres(meta: JsonObject): List<String> {
        return meta.optArray("genres").toStringList()
            .ifEmpty { meta.optArray("genre").toStringList() }
    }

    private fun fetchSimilarTitles(
        currentImdbId: String,
        currentTitle: String,
        type: String,
        genres: List<String>
    ): List<SimilarTitle> {
        val primaryGenre = genres.firstOrNull()?.trim().orEmpty()
        val url = if (primaryGenre.isNotEmpty()) {
            val encodedGenre = URLEncoder.encode(primaryGenre, "UTF-8").replace("+", "%20")
            "https://v3-cinemeta.strem.io/catalog/$type/top/genre=$encodedGenre.json"
        } else {
            "https://v3-cinemeta.strem.io/catalog/$type/top.json"
        }
        val root = getJson(url) ?: return emptyList()
        return parseSimilarTitles(
            root = root,
            currentImdbId = currentImdbId,
            currentTitle = currentTitle,
            targetGenres = genres
        )
    }

    internal fun parseSimilarTitles(
        root: JsonObject,
        currentImdbId: String,
        currentTitle: String,
        targetGenres: List<String>
    ): List<SimilarTitle> {
        val metas = root.optArray("metas") ?: return emptyList()
        val normalizedCurrentTitle = TitleUtils.getSearchableTitle(currentTitle)
            .ifBlank { currentTitle.trim() }
            .lowercase(Locale.US)
        val targetGenreSet = targetGenres.map { it.trim().lowercase(Locale.US) }.toSet()

        data class ScoredItem(val item: SimilarTitle, val overlap: Int, val index: Int)

        val scored = mutableListOf<ScoredItem>()
        metas.forEachIndexed { idx, el ->
            if (!el.isJsonObject) return@forEachIndexed
            val obj = el.asJsonObject
            val id = obj.optStr("imdb_id").ifBlank { obj.optStr("id") }
            val name = obj.optStr("name")
            if (name.isBlank()) return@forEachIndexed
            if (currentImdbId.isNotBlank() && id.equals(currentImdbId, ignoreCase = true)) {
                return@forEachIndexed
            }
            if (normalizedCurrentTitle.isNotBlank() &&
                name.trim().lowercase(Locale.US) == normalizedCurrentTitle
            ) {
                return@forEachIndexed
            }
            val poster = obj.optStr("poster")
            val rating = obj.optStr("imdbRating")
            val year = obj.optStr("releaseInfo").ifBlank { obj.optStr("year") }
            val itemGenres = obj.optArray("genres").toStringList()
                .ifEmpty { obj.optArray("genre").toStringList() }
            val overlap = if (targetGenreSet.isEmpty()) 0 else {
                itemGenres.count { it.lowercase(Locale.US) in targetGenreSet }
            }
            scored.add(
                ScoredItem(
                    item = SimilarTitle(
                        imdbId = id,
                        title = name,
                        posterUrl = poster,
                        rating = rating,
                        year = year
                    ),
                    overlap = overlap,
                    index = idx
                )
            )
        }

        return scored
            .sortedWith(compareByDescending<ScoredItem> { it.overlap }.thenBy { it.index })
            .map { it.item }
            .distinctBy { it.imdbId.ifBlank { it.title.lowercase(Locale.US) } }
            .take(16)
    }

    private fun parsePhotos(meta: JsonObject): List<String> {
        val urls = linkedSetOf<String>()
        listOf("background", "poster").forEach { key ->
            val url = meta.optStr(key)
            if (url.startsWith("http")) urls.add(url)
        }
        meta.optArray("videos")?.forEach { el ->
            if (el.isJsonObject) {
                val thumb = el.asJsonObject.optStr("thumbnail")
                if (thumb.startsWith("http")) urls.add(thumb)
            }
        }
        return urls.toList()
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

    private fun JsonObject.optObj(key: String): JsonObject? {
        val el = get(key) ?: return null
        return if (el.isJsonObject) el.asJsonObject else null
    }

    private fun JsonObject.optArray(key: String): JsonArray? {
        val el = get(key) ?: return null
        return if (el.isJsonArray) el.asJsonArray else null
    }

    private fun JsonObject.optStr(key: String): String {
        val el = get(key) ?: return ""
        return if (el.isJsonPrimitive && el.asJsonPrimitive.isString) el.asString.trim() else ""
    }

    private fun JsonObject.optLong(key: String): Long {
        val el = get(key) ?: return 0L
        return if (el.isJsonPrimitive && el.asJsonPrimitive.isNumber) el.asLong else 0L
    }

    private fun JsonObject.optDouble(key: String): Double {
        val el = get(key) ?: return 0.0
        return if (el.isJsonPrimitive && el.asJsonPrimitive.isNumber) el.asDouble else 0.0
    }

    private fun JsonArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return mapNotNull { el ->
            if (el.isJsonPrimitive && el.asJsonPrimitive.isString) {
                el.asString.trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }
        }
    }
}
