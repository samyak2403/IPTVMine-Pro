package com.samyak.iptvminepro.provider

import android.content.Context
import android.util.Log
import com.samyak.iptvminepro.model.VegaDirectLink
import com.samyak.iptvminepro.model.VegaLink
import com.samyak.iptvminepro.model.VegaMeta
import com.samyak.iptvminepro.model.VegaPost
import com.samyak.iptvminepro.model.VegaStream
import com.samyak.iptvminepro.model.isPlayableMediaUrl
import com.samyak.iptvminepro.utils.TitleUtils
import com.samyak.player.net.FastStreamSelector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object VegaStreamFallbackEngine {
    private const val TAG = "VegaFallbackEngine"

    data class FallbackResult(
        val selectedStream: VegaStream,
        val allStreams: List<VegaStream>,
        val serverTitle: String,
        val providerValue: String,
        val isFallback: Boolean,
        val message: String?
    )

    /**
     * Goal-seeking automatic server & extension resolver.
     * Retries mirrors, alternate servers, and cross-extension providers automatically until
     * a playable stream is found (or all fail). Stops the moment the goal is achieved.
     */
    suspend fun resolveWithAutoFallback(
        context: Context,
        runner: VegaProviderRunner,
        initialLink: String,
        initialType: String,
        itemTitle: String,
        movieTitle: String,
        currentMeta: VegaMeta?,
        currentProviderUrl: String,
        currentScraperValue: String,
        onStatusUpdate: ((String) -> Unit)? = null
    ): FallbackResult? {
        val safeInitialType = when {
            initialType.equals("series", ignoreCase = true) -> "series"
            initialType.equals("movie", ignoreCase = true) -> "movie"
            else -> "movie"
        }
        val repoUrl = currentProviderUrl.ifBlank {
            ProviderRepository(context).getProviders()
                .firstOrNull { it.isActive && it.safeType == com.samyak.iptvminepro.model.ProviderType.VEGA }
                ?.url
                .orEmpty()
        }

        var lastResortFallback: FallbackResult? = null

        suspend fun resolvePlayable(
            scraper: String,
            link: String,
            type: String,
            serverTitle: String,
            isFallback: Boolean,
            message: String?
        ): FallbackResult? {
            val raw = tryResolveLink(runner, repoUrl, scraper, link, type)
            if (raw.isEmpty()) return null
            val reachable = filterReachableStreams(raw, runner)
            if (reachable.isNotEmpty()) {
                return FallbackResult(
                    selectedStream = reachable[0],
                    allStreams = reachable,
                    serverTitle = serverTitle,
                    providerValue = scraper,
                    isFallback = isFallback,
                    message = message
                )
            }
            if (lastResortFallback == null) {
                lastResortFallback = FallbackResult(
                    selectedStream = raw[0],
                    allStreams = raw,
                    serverTitle = serverTitle,
                    providerValue = scraper,
                    isFallback = isFallback,
                    message = message
                )
            }
            return null
        }

        // 1. Direct attempt on chosen link
        onStatusUpdate?.invoke("Resolving stream links...")
        resolvePlayable(
            scraper = currentScraperValue,
            link = initialLink,
            type = safeInitialType,
            serverTitle = "Direct Link",
            isFallback = false,
            message = null
        )?.let { return it }

        if (repoUrl.startsWith("vertex://")) return lastResortFallback

        // 2. Try other direct links under the same server
        val allServers = currentMeta?.linkList ?: emptyList()
        val currentServer = allServers.firstOrNull { server ->
            server.directLinks?.any { it.link == initialLink } == true
        }

        if (currentServer != null && !currentServer.directLinks.isNullOrEmpty()) {
            for (dLink in currentServer.directLinks) {
                if (dLink.link == initialLink || dLink.link.isBlank()) continue
                val displayTitle = dLink.title.ifBlank { currentServer.title }
                onStatusUpdate?.invoke("Auto-trying mirror: $displayTitle...")
                Log.d(TAG, "Trying mirror directLink: ${dLink.link}")
                resolvePlayable(
                    scraper = currentScraperValue,
                    link = dLink.link,
                    type = dLink.type.ifBlank { safeInitialType },
                    serverTitle = displayTitle,
                    isFallback = true,
                    message = "Auto-connected to mirror: $displayTitle"
                )?.let { return it }
            }
        }

        // 3. Try other servers under the same movie/show
        val otherServers = allServers.filter { it != currentServer }
        for (server in otherServers) {
            val dLinks = server.directLinks ?: emptyList()
            for (dLink in dLinks) {
                if (dLink.link.isBlank()) continue
                val displayTitle = server.title
                onStatusUpdate?.invoke("Auto-trying server: $displayTitle...")
                Log.d(TAG, "Trying server: $displayTitle -> ${dLink.link}")
                resolvePlayable(
                    scraper = currentScraperValue,
                    link = dLink.link,
                    type = dLink.type.ifBlank { safeInitialType },
                    serverTitle = displayTitle,
                    isFallback = true,
                    message = "Auto-switched to server: $displayTitle"
                )?.let { return it }
            }

            // If series and has episodesLink
            if (!server.episodesLink.isNullOrBlank()) {
                try {
                    onStatusUpdate?.invoke("Checking server episodes: ${server.title}...")
                    val episodes = withTimeoutOrNull(10_000) {
                        runner.getEpisodes(repoUrl, currentScraperValue, server.episodesLink)
                    }
                    val matchedEp = episodes?.firstOrNull { ep ->
                        val epTitle = ep.title.lowercase()
                        val targetTitle = itemTitle.lowercase()
                        epTitle == targetTitle || (targetTitle.contains("episode") && epTitle.contains(targetTitle.substringAfter("episode").trim().take(4)))
                    }
                    val epTargets = buildList {
                        matchedEp?.directLinks?.filter { it.link.isNotBlank() }?.forEach {
                            add(it.link to it.type.ifBlank { safeInitialType })
                        }
                        if (!matchedEp?.episodesLink.isNullOrBlank()) {
                            add(matchedEp!!.episodesLink!! to "series")
                        }
                    }.distinctBy { it.first }
                    for ((epLink, epType) in epTargets) {
                        resolvePlayable(
                            scraper = currentScraperValue,
                            link = epLink,
                            type = epType,
                            serverTitle = "${server.title} - ${matchedEp?.title.orEmpty()}".trim(' ', '-'),
                            isFallback = true,
                            message = "Auto-switched to server: ${server.title}"
                        )?.let { return it }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed resolving server episodes: ${e.message}")
                }
            }
        }

        // 4. Cross-Extension Automatic Fallback (for MovieBox Web and all other extensions!)
        val installedExtensions = ExtensionRepository.getInstance(context).getInstalledExtensions()
            .filter { !it.equals(currentScraperValue, ignoreCase = true) }

        if (installedExtensions.isNotEmpty()) {
            val cleanTitle = TitleUtils.getSearchableTitle(movieTitle).ifBlank { TitleUtils.getSearchableTitle(itemTitle) }
            if (cleanTitle.isNotBlank()) {
                val priorityOrder = listOf(
                    "vega", "autoEmbed", "drive", "mod", "uhd", "4khdhub",
                    "1cinevood", "katmovies", "cncverse", "Moviesmod", "UhdMovies",
                    "Katmovie", "hdhub", "TopMovies", "Multi", "movieBoxWeb"
                )
                val sortedExtensions = installedExtensions.sortedBy { ext ->
                    val idx = priorityOrder.indexOfFirst { it.equals(ext, ignoreCase = true) }
                    if (idx >= 0) idx else 999
                }

                for (ext in sortedExtensions) {
                    onStatusUpdate?.invoke("Searching in $ext...")
                    val searchResults: List<VegaPost> = try {
                        withTimeoutOrNull(10_000) {
                            runner.getSearchPosts(repoUrl, ext, cleanTitle, 1)
                        } ?: emptyList()
                    } catch (e: Exception) {
                        Log.w(TAG, "Search failed for $ext: ${e.message}")
                        emptyList()
                    }
                    if (searchResults.isEmpty()) continue

                    val matchedPost = findBestMatchingPost(cleanTitle, searchResults) ?: continue

                    onStatusUpdate?.invoke("Found in $ext, loading streams...")
                    val extMeta = try {
                        withTimeoutOrNull(10_000) {
                            runner.getMeta(repoUrl, ext, matchedPost.link)
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "getMeta failed for $ext: ${e.message}")
                        null
                    } ?: continue

                    for (server in extMeta.linkList) {
                        for (dLink in server.directLinks ?: emptyList()) {
                            if (dLink.link.isBlank()) continue
                            resolvePlayable(
                                scraper = ext,
                                link = dLink.link,
                                type = dLink.type.ifBlank { safeInitialType },
                                serverTitle = "$ext - ${server.title}",
                                isFallback = true,
                                message = "Auto-connected via $ext (${server.title})"
                            )?.let { return it }
                        }

                        if (!server.episodesLink.isNullOrBlank()) {
                            try {
                                val episodes = withTimeoutOrNull(15_000) {
                                    runner.getEpisodes(repoUrl, ext, server.episodesLink)
                                }
                                val matchedEp = episodes?.firstOrNull { ep ->
                                    val epTitle = ep.title.lowercase()
                                    val targetTitle = itemTitle.lowercase()
                                    epTitle == targetTitle || (targetTitle.contains("episode") && epTitle.contains(targetTitle.substringAfter("episode").trim().take(4)))
                                } ?: episodes?.firstOrNull()
                                val epTargets = buildList {
                                    matchedEp?.directLinks?.filter { it.link.isNotBlank() }?.forEach {
                                        add(it.link to it.type.ifBlank { safeInitialType })
                                    }
                                    if (!matchedEp?.episodesLink.isNullOrBlank()) {
                                        add(matchedEp!!.episodesLink!! to "series")
                                    }
                                }.distinctBy { it.first }
                                for ((epLink, epType) in epTargets) {
                                    resolvePlayable(
                                        scraper = ext,
                                        link = epLink,
                                        type = epType,
                                        serverTitle = "$ext - ${matchedEp?.title.orEmpty()}".trim(' ', '-'),
                                        isFallback = true,
                                        message = "Auto-connected via $ext"
                                    )?.let { return it }
                                }
                            } catch (e: Exception) {
                                Log.w(TAG, "Episodes failed on $ext: ${e.message}")
                            }
                        }
                    }
                }
            }
        }

        // 5. Final fallback if link itself is a direct media URL
        if (isPlayableMediaUrl(initialLink) &&
            !initialLink.contains("pixeldrain", ignoreCase = true) && !initialLink.contains("pdrain", ignoreCase = true)) {
            val ext = initialLink.substringBefore('?').substringBefore('#').substringAfterLast('.', "mp4").lowercase()
            val directStream = VegaStream("Direct Source", initialLink, ext, "HD")
            return FallbackResult(
                selectedStream = directStream,
                allStreams = listOf(directStream),
                serverTitle = "Direct Source",
                providerValue = currentScraperValue,
                isFallback = false,
                message = null
            )
        }

        return lastResortFallback
    }

    private suspend fun filterReachableStreams(
        streams: List<VegaStream>,
        runner: VegaProviderRunner
    ): List<VegaStream> {
        if (streams.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            FastStreamSelector.filterReachable(
                candidates = streams.mapIndexed { index, stream ->
                    FastStreamSelector.Candidate(
                        item = stream,
                        url = stream.link,
                        headers = stream.headers,
                        basePriority = index
                    )
                },
                httpClient = runner.probeHttpClient,
                probeTimeoutMs = 2000L
            )
        }
    }

    private suspend fun tryResolveLink(
        runner: VegaProviderRunner,
        repoUrl: String,
        scraperValue: String,
        link: String,
        type: String
    ): List<VegaStream> {
        if (link.isBlank()) return emptyList()

        // VegaProviderRunner.getStream already retries alternate types and ranks live servers by speed.
        var streams = try {
            withTimeoutOrNull(25_000) {
                runner.getStream(repoUrl, scraperValue, link, type, probeStreams = false).filter { it.link.isNotBlank() }
            } ?: emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }

        if (streams.isEmpty() && isPlayableMediaUrl(link) &&
            !link.contains("pixeldrain", ignoreCase = true) && !link.contains("pdrain", ignoreCase = true)) {
            val ext = link.substringBefore('?').substringBefore('#').substringAfterLast('.', "mp4").lowercase()
            streams = listOf(VegaStream("Direct Source", link, ext, "HD"))
        }

        return streams
    }

    private val NOISE_TITLE_TOKENS = setOf(
        "the", "a", "an", "of", "in", "on", "to", "and", "for", "with", "from",
        "hindi", "english", "tamil", "telugu", "malayalam", "kannada", "korean",
        "dubbed", "dual", "multi", "audio", "season", "series", "movie", "full",
        "hd", "web", "dl", "bluray", "webrip", "hdrip", "480p", "720p", "1080p", "2160p", "4k"
    )

    internal fun findBestMatchingPost(cleanTitle: String, searchResults: List<VegaPost>): VegaPost? {
        if (cleanTitle.isBlank() || searchResults.isEmpty()) return null
        val targetNorm = normalizeForMatch(TitleUtils.getSearchableTitle(cleanTitle).ifBlank { cleanTitle })
        if (targetNorm.isBlank()) return null

        val rawTokens = targetNorm.split(" ").filter { it.isNotBlank() }
        val significantTokens = rawTokens.filter { it.length > 1 && it !in NOISE_TITLE_TOKENS }
            .ifEmpty { rawTokens }

        var bestPost: VegaPost? = null
        var bestScore = 0
        for (post in searchResults) {
            val postClean = TitleUtils.getSearchableTitle(post.title).ifBlank { post.title }
            val postNorm = normalizeForMatch(postClean)
            if (postNorm.isBlank()) continue

            if (postNorm == targetNorm) return post

            val postTokens = postNorm.split(" ").filter { it.isNotBlank() }.toSet()
            val matchedCount = significantTokens.count { token -> token in postTokens }
            val requiredCount = if (significantTokens.size <= 2) {
                significantTokens.size
            } else {
                ((significantTokens.size + 1) / 2).coerceAtLeast(2)
            }
            if (matchedCount < requiredCount) continue

            val score = matchedCount * 10 + (if (postNorm.contains(targetNorm)) 5 else 0)
            if (score > bestScore) {
                bestScore = score
                bestPost = post
            }
        }
        return bestPost
    }

    private fun normalizeForMatch(value: String): String = value
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
}
