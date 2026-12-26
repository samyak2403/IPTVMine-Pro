package com.samyak.iptvminepro.utils

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.samyak.iptvminepro.model.FlowchartRow
import com.samyak.iptvminepro.model.PhaseWatchProgress
import com.samyak.iptvminepro.model.VegaPost
import com.samyak.iptvminepro.model.WatchGuideCollection
import com.samyak.iptvminepro.model.WatchGuideMovie
import com.samyak.iptvminepro.model.WatchGuidePhase
import com.samyak.player.WatchHistoryEntry
import java.util.Locale

/**
 * Pure JVM helpers and live API parsers for Watch Guide.
 * Contains zero hardcoded movie or web-series lists and zero JSON catalog files.
 */
object WatchGuideCatalog {

    private val seriesTitleRegex = Regex(
        "(?i)\\b(?:season\\s*\\d*|s\\d{1,2}(?:\\s*[-–]\\s*s?\\d{1,2}|e\\d{1,3})?|episode\\s*\\d*|ep\\s*\\d+|web\\s*series|tv\\s*series|complete\\s*series|all\\s*seasons)\\b"
    )
    private val ctmdbIdRegex = Regex("ctmdb\\.\\d+")
    private val phaseNames = mapOf(
        1 to "Phase One",
        2 to "Phase Two",
        3 to "Phase Three",
        4 to "Phase Four",
        5 to "Phase Five",
        6 to "Phase Six"
    )

    fun metahubPoster(imdbId: String): String =
        "https://images.metahub.space/poster/medium/$imdbId/img"

    /**
     * Parses live MCUAPI `/movies` and `/tvshows` JSON payloads into a 6-phase
     * [WatchGuideCollection] with movies and TV series sorted chronologically per phase.
     */
    fun parseMcuApiGuide(
        moviesRoot: JsonObject?,
        tvRoot: JsonObject?
    ): WatchGuideCollection? {
        data class Entry(
            val phase: Int,
            val releaseDate: String,
            val movie: WatchGuideMovie
        )

        val entries = mutableListOf<Entry>()

        fun consume(root: JsonObject?, isSeries: Boolean) {
            val data = root?.optArray("data") ?: return
            for (el in data) {
                if (!el.isJsonObject) continue
                val obj = el.asJsonObject
                val isMcu = obj.optNullableBool("is_mcu")
                if (isMcu == false) continue
                val phase = obj.optInt("phase", -1)
                if (phase !in 1..6) continue
                val rawTitle = obj.optStr("title")
                if (rawTitle.isBlank()) continue

                val season = obj.optInt("season", 0)
                val title = if (isSeries && season > 1 && !rawTitle.contains("season", ignoreCase = true)) {
                    "$rawTitle Season $season"
                } else {
                    rawTitle
                }
                val releaseDate = obj.optStr("release_date")
                val year = releaseDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
                val imdbId = obj.optStr("imdb_id").takeIf { it.startsWith("tt") }.orEmpty()
                val coverUrl = obj.optStr("cover_url")
                val posterUrl = if (imdbId.isNotEmpty()) metahubPoster(imdbId) else coverUrl

                entries.add(
                    Entry(
                        phase = phase,
                        releaseDate = releaseDate,
                        movie = WatchGuideMovie(
                            title = title,
                            year = year,
                            imdbId = imdbId,
                            posterUrl = posterUrl,
                            isSeries = isSeries
                        )
                    )
                )
            }
        }

        consume(moviesRoot, isSeries = false)
        consume(tvRoot, isSeries = true)

        if (entries.isEmpty()) return null

        val grouped = entries.groupBy { it.phase }.toSortedMap()
        val sortedPhaseNums = grouped.keys.toList()
        val phases = sortedPhaseNums.mapIndexed { idx, phaseNum ->
            val phaseEntries = grouped[phaseNum].orEmpty().sortedWith(
                compareBy<Entry> { it.releaseDate.ifBlank { "9999-99-99" } }
                    .thenBy { it.movie.title.lowercase(Locale.US) }
            )
            val movies = phaseEntries.map { it.movie }
            val years = movies.mapNotNull { it.year.toIntOrNull() }.sorted()
            val yearSpan = when {
                years.isEmpty() -> ""
                years.first() == years.last() -> "${years.first()}"
                else -> "${years.first()} – ${years.last()}"
            }
            val hasMovies = movies.any { !it.isSeries }
            val hasSeries = movies.any { it.isSeries }
            val kindLabel = when {
                hasMovies && hasSeries -> "Movies & Series"
                hasSeries -> "Web Series"
                else -> "Movies"
            }
            val nextPhaseNum = sortedPhaseNums.getOrNull(idx + 1)
            WatchGuidePhase(
                phaseNumber = phaseNum,
                title = phaseNames[phaseNum] ?: "Phase $phaseNum",
                subtitle = listOf(yearSpan, kindLabel).filter { it.isNotEmpty() }.joinToString(" • "),
                nextPhaseLabel = nextPhaseNum?.let { "Continue to Phase $it" },
                movies = movies
            )
        }

        val totalItems = phases.sumOf { it.movies.size }
        return WatchGuideCollection(
            id = "mcu",
            title = "MCU Viewing Guide",
            subtitle = "Marvel Cinematic Universe • $totalItems titles",
            keywords = listOf("marvel", "mcu", "avengers"),
            phases = phases
        )
    }

    /**
     * Parses keyless TMDB Collections catalog JSON into lightweight preview cards.
     */
    fun parseCtmdbCatalog(root: JsonObject): List<WatchGuideCollection> {
        val metas = root.optArray("metas") ?: return emptyList()
        val result = mutableListOf<WatchGuideCollection>()
        for (el in metas) {
            if (!el.isJsonObject) continue
            val obj = el.asJsonObject
            val id = obj.optStr("id")
            val name = obj.optStr("name")
            if (!id.startsWith("ctmdb.") || name.isBlank()) continue
            val poster = obj.optStr("poster")
            val genres = obj.optArray("genres")?.mapNotNull { g ->
                g.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotEmpty() }
            }.orEmpty()
            val subtitle = genres.take(3).joinToString(" • ").ifBlank { "Movie Collection" }
            result.add(
                WatchGuideCollection(
                    id = id,
                    title = name,
                    subtitle = subtitle,
                    phases = listOf(
                        WatchGuidePhase(
                            phaseNumber = 1,
                            title = "Viewing Order",
                            movies = listOf(
                                WatchGuideMovie(
                                    title = name,
                                    posterUrl = poster,
                                    guideId = id
                                )
                            )
                        )
                    )
                )
            )
        }
        return result
    }

    /**
     * Extracts a `ctmdb.<id>` collection identifier from `/stream/movie/<tt>.json`.
     */
    fun parseCtmdbCollectionIdFromStreams(root: JsonObject): String? {
        val streams = root.optArray("streams") ?: return null
        for (el in streams) {
            if (!el.isJsonObject) continue
            val externalUrl = el.asJsonObject.optStr("externalUrl")
            val match = ctmdbIdRegex.find(externalUrl)?.value
            if (match != null) return match
        }
        return null
    }

    /**
     * Parses a full TMDB Collection meta payload (`/meta/movie/ctmdb.<id>.json`)
     * into a chronologically ordered [WatchGuideCollection].
     */
    fun parseCtmdbCollectionMeta(root: JsonObject): WatchGuideCollection? {
        val meta = root.optObj("meta") ?: return null
        val id = meta.optStr("id")
        val name = meta.optStr("name").ifBlank { "Viewing Guide" }
        val videos = meta.optArray("videos") ?: return null

        data class VideoItem(
            val released: String,
            val episode: Int,
            val movie: WatchGuideMovie
        )

        val seen = LinkedHashSet<String>()
        val items = mutableListOf<VideoItem>()
        for (el in videos) {
            if (!el.isJsonObject) continue
            val v = el.asJsonObject
            val title = v.optStr("title")
            if (title.isBlank()) continue
            val rawId = v.optStr("id")
            val imdbId = rawId.takeIf { it.startsWith("tt") }.orEmpty()
            val dedupeKey = imdbId.ifBlank { normalizeTitle(title) }
            if (dedupeKey.isBlank() || !seen.add(dedupeKey)) continue
            val released = v.optStr("released")
            val year = released.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
            val thumbnail = v.optStr("thumbnail")
            val posterUrl = if (imdbId.isNotEmpty()) metahubPoster(imdbId) else thumbnail
            val episode = v.optInt("episode", Int.MAX_VALUE)

            items.add(
                VideoItem(
                    released = released,
                    episode = episode,
                    movie = WatchGuideMovie(
                        title = title,
                        year = year,
                        imdbId = imdbId,
                        posterUrl = posterUrl,
                        isSeries = false
                    )
                )
            )
        }

        val sortedMovies = items.sortedWith(
            compareBy<VideoItem> { it.released.ifBlank { "9999-99-99" } }
                .thenBy { it.episode }
                .thenBy { it.movie.title.lowercase(Locale.US) }
        ).map { it.movie }

        if (sortedMovies.size < 2) return null

        return WatchGuideCollection(
            id = id.ifBlank { "ctmdb_${normalizeTitle(name)}" },
            title = name,
            subtitle = "${sortedMovies.size} connected titles • Movies",
            phases = partitionIntoPhases(sortedMovies)
        )
    }

    fun looksLikeSeriesTitle(rawTitle: String): Boolean {
        if (rawTitle.isBlank()) return false
        return seriesTitleRegex.containsMatchIn(rawTitle)
    }

    private fun sanitizeQuery(raw: String): String =
        raw.replace(Regex("[*?…]+"), " ")
            .replace("...", " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun buildSearchQueries(title: String): List<String> {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return emptyList()
        val primary = sanitizeQuery(TitleUtils.getSearchableTitle(trimmed).ifBlank { trimmed })
        val result = linkedSetOf<String>()
        if (primary.isNotEmpty()) {
            result.add(primary)
        }
        if (primary.contains('&')) {
            val noAmp = sanitizeQuery(primary.replace('&', ' '))
            if (noAmp.isNotEmpty()) result.add(noAmp)
            val andAmp = sanitizeQuery(primary.replace("&", "and"))
            if (andAmp.isNotEmpty()) result.add(andAmp)
        }
        val prefix = trimmed.substringBefore(':').substringBefore(" - ").trim()
        val cleanPrefix = sanitizeQuery(TitleUtils.getSearchableTitle(prefix).ifBlank { prefix })
        if (cleanPrefix.length >= 3 && !cleanPrefix.equals(primary, ignoreCase = true)) {
            result.add(cleanPrefix)
        }
        return result.toList()
    }

    /**
     * Cross-references a phase's titles with [WatchHistoryEntry] records to determine
     * watched 1-based steps and the first unwatched "Next Up" step.
     */
    fun computePhaseProgress(
        movies: List<WatchGuideMovie>,
        history: List<WatchHistoryEntry>
    ): PhaseWatchProgress {
        if (movies.isEmpty()) {
            return PhaseWatchProgress(watchedSteps = emptySet(), nextUpStep = null)
        }

        val watchedEntries = history.filter { entry ->
            (entry.duration > 0L && entry.position.toDouble() / entry.duration.toDouble() >= 0.70) ||
                (entry.duration <= 0L && entry.position >= 60_000L)
        }
        val watchedLinks = watchedEntries.mapNotNull { it.link.trim().takeIf(String::isNotEmpty) }.toSet()
        val watchedTitles = watchedEntries.mapNotNull { normalizeTitle(it.title).takeIf(String::isNotEmpty) }.toSet()

        val watchedSteps = LinkedHashSet<Int>()
        movies.forEachIndexed { index, movie ->
            val step = index + 1
            val matchedByLink = movie.postLink.isNotBlank() && movie.postLink.trim() in watchedLinks
            val movieNorm = normalizeTitle(movie.title)
            val matchedByTitle = movieNorm.isNotEmpty() && watchedTitles.any { watchedTitle ->
                watchedTitle == movieNorm ||
                    (movieNorm.length >= 4 && watchedTitle.startsWith("$movieNorm "))
            }
            if (matchedByLink || matchedByTitle) {
                watchedSteps.add(step)
            }
        }

        val nextUpStep = (1..movies.size).firstOrNull { it !in watchedSteps }
        return PhaseWatchProgress(
            watchedSteps = watchedSteps,
            nextUpStep = nextUpStep
        )
    }

    /**
     * Automatically partitions a chronological list of titles into clean viewing phases.
     * Lists of <= 12 stay in one phase; larger universes split into [maxPerPhase]-item
     * phases and merge tiny trailing remainders (<= 3) into the preceding phase.
     */
    fun partitionIntoPhases(
        movies: List<WatchGuideMovie>,
        maxPerPhase: Int = 9
    ): List<WatchGuidePhase> {
        if (movies.isEmpty()) return emptyList()
        val safeMax = maxPerPhase.coerceAtLeast(3)

        val chunks: List<List<WatchGuideMovie>> = if (movies.size <= 12) {
            listOf(movies)
        } else {
            val raw = movies.chunked(safeMax).toMutableList()
            if (raw.size >= 2 && raw.last().size <= 3) {
                val tail = raw.removeAt(raw.lastIndex)
                raw[raw.lastIndex] = raw.last() + tail
            }
            raw
        }

        return chunks.mapIndexed { idx, chunk ->
            val phaseNum = idx + 1
            val years = chunk.mapNotNull { it.year.toIntOrNull() }.sorted()
            val yearSpan = when {
                years.isEmpty() -> ""
                years.first() == years.last() -> "${years.first()}"
                else -> "${years.first()} – ${years.last()}"
            }
            val hasMovies = chunk.any { !it.isSeries }
            val hasSeries = chunk.any { it.isSeries }
            val kindLabel = when {
                hasMovies && hasSeries -> "Movies & Series"
                hasSeries -> "Web Series"
                else -> "Movies"
            }
            val subtitle = listOf(yearSpan, kindLabel).filter { it.isNotEmpty() }.joinToString(" • ")
            val isSingle = chunks.size == 1
            WatchGuidePhase(
                phaseNumber = phaseNum,
                title = if (isSingle) "Viewing Order" else "Phase $phaseNum",
                subtitle = subtitle,
                nextPhaseLabel = if (idx < chunks.lastIndex) "Continue to Phase ${phaseNum + 1}" else null,
                movies = chunk
            )
        }
    }

    /**
     * Finds the 0-based phase index containing the seed movie/series by IMDb ID first,
     * then by normalized title. Defaults to 0 if not found.
     */
    fun findInitialPhaseIndex(
        phases: List<WatchGuidePhase>,
        seedImdbId: String,
        seedTitle: String
    ): Int {
        if (phases.isEmpty()) return 0
        if (seedImdbId.isNotBlank()) {
            phases.forEachIndexed { idx, phase ->
                if (phase.movies.any { it.imdbId.equals(seedImdbId, ignoreCase = true) }) {
                    return idx
                }
            }
        }
        val target = normalizeTitle(seedTitle)
        if (target.isNotEmpty()) {
            phases.forEachIndexed { idx, phase ->
                if (phase.movies.any { normalizeTitle(it.title) == target }) {
                    return idx
                }
            }
        }
        return 0
    }

    /**
     * Builds flowchart rows following the exact Figma viewing-guide topology:
     * Centered(1) -> Pair L->R(2, 3) -> Pair R->L(5, 4) -> Triple(6, 7, 8) -> Centered(9).
     * Repeats cleanly for longer phases and preserves every trailing movie.
     */
    fun buildFlowchartRows(movies: List<WatchGuideMovie>): List<FlowchartRow> {
        if (movies.isEmpty()) return emptyList()
        val rows = mutableListOf<FlowchartRow>()
        var idx = 0

        rows.add(FlowchartRow.Centered(step = 1, movie = movies[0]))
        idx = 1

        var cycleSlot = 0
        while (idx < movies.size) {
            val remaining = movies.size - idx
            when (cycleSlot % 4) {
                0 -> { // Pair L -> R
                    if (remaining >= 2) {
                        rows.add(
                            FlowchartRow.PairRow(
                                leftStep = idx + 1,
                                left = movies[idx],
                                rightStep = idx + 2,
                                right = movies[idx + 1],
                                rightToLeft = false
                            )
                        )
                        idx += 2
                    } else {
                        rows.add(FlowchartRow.Centered(step = idx + 1, movie = movies[idx]))
                        idx += 1
                    }
                }
                1 -> { // Pair R -> L
                    if (remaining >= 2) {
                        rows.add(
                            FlowchartRow.PairRow(
                                leftStep = idx + 2,
                                left = movies[idx + 1],
                                rightStep = idx + 1,
                                right = movies[idx],
                                rightToLeft = true
                            )
                        )
                        idx += 2
                    } else {
                        rows.add(FlowchartRow.Centered(step = idx + 1, movie = movies[idx]))
                        idx += 1
                    }
                }
                2 -> { // Triple L -> C -> R
                    if (remaining >= 3) {
                        rows.add(
                            FlowchartRow.TripleRow(
                                startStep = idx + 1,
                                first = movies[idx],
                                second = movies[idx + 1],
                                third = movies[idx + 2]
                            )
                        )
                        idx += 3
                    } else if (remaining == 2) {
                        rows.add(
                            FlowchartRow.PairRow(
                                leftStep = idx + 1,
                                left = movies[idx],
                                rightStep = idx + 2,
                                right = movies[idx + 1],
                                rightToLeft = false
                            )
                        )
                        idx += 2
                    } else {
                        rows.add(FlowchartRow.Centered(step = idx + 1, movie = movies[idx]))
                        idx += 1
                    }
                }
                else -> { // Centered epilogue / bridge
                    rows.add(FlowchartRow.Centered(step = idx + 1, movie = movies[idx]))
                    idx += 1
                }
            }
            cycleSlot++
        }
        return rows
    }

    /**
     * Picks the best matching provider post for [targetTitle], preferring series posts
     * when [preferSeries] is true. Returns null if no candidate genuinely matches.
     */
    fun pickBestProviderMatch(
        targetTitle: String,
        candidates: List<VegaPost>,
        preferSeries: Boolean = false
    ): VegaPost? {
        if (candidates.isEmpty()) return null
        val target = normalizeTitle(targetTitle)
        if (target.isEmpty()) return candidates.first()

        val targetTokens = target.split(' ').filter { it.length >= 3 }.toSet()
        var bestPost: VegaPost? = null
        var bestScore = Int.MIN_VALUE
        for (candidate in candidates) {
            val candNorm = normalizeTitle(candidate.title)
            if (candNorm.isEmpty()) continue
            val titleScore = when {
                candNorm == target -> 100
                candNorm.startsWith(target) -> 65
                target.length >= 3 && candNorm.contains(target) -> 40
                candNorm.length >= 4 && target.contains(candNorm) -> 25
                targetTokens.isNotEmpty() -> {
                    val candTokens = candNorm.split(' ').filter { it.length >= 3 }.toSet()
                    val overlap = targetTokens.count { it in candTokens }
                    if (overlap > 0 && overlap * 2 >= targetTokens.size) 15 + overlap * 5 else 0
                }
                else -> 0
            }
            if (titleScore == 0) continue

            val candidateIsSeries = looksLikeSeriesTitle(candidate.title)
            val totalScore = titleScore + when {
                preferSeries && candidateIsSeries -> 25
                !preferSeries && candidateIsSeries -> -15
                else -> 0
            }
            if (totalScore > bestScore) {
                bestScore = totalScore
                bestPost = candidate
            }
        }
        return bestPost
    }

    internal fun normalizeTitle(raw: String): String {
        val cleaned = TitleUtils.getSearchableTitle(raw).ifBlank { raw }
        return cleaned
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }

    private fun JsonObject.optObj(key: String): JsonObject? =
        get(key)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject.optArray(key: String): JsonArray? =
        get(key)?.takeIf { it.isJsonArray }?.asJsonArray

    private fun JsonObject.optStr(key: String): String =
        get(key)?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asString?.trim().orEmpty()

    private fun JsonObject.optNullableBool(key: String): Boolean? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean

    private fun JsonObject.optInt(key: String, default: Int): Int =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asInt ?: default
}
