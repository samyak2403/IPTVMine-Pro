package com.samyak.iptvminepro.utils

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.samyak.iptvminepro.model.isPlayableMediaUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NpRequest
import org.schabi.newpipe.extractor.downloader.Response as NpResponse
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed interface ResolvedTrailer {
    val label: String

    data class Single(
        val url: String,
        override val label: String = "Official Trailer"
    ) : ResolvedTrailer

    data class Merged(
        val videoUrl: String,
        val audioUrl: String,
        override val label: String = "Official Trailer"
    ) : ResolvedTrailer
}

internal sealed interface TrailerCandidate {
    val label: String

    data class DirectUrl(val url: String, override val label: String) : TrailerCandidate
    data class YouTubeId(val id: String, override val label: String) : TrailerCandidate
}

/**
 * Resolves Official Trailer playback streams compatible with Media3 ExoPlayer.
 * Uses Cinemeta metadata (by IMDb ID or title search) to locate trailer candidates,
 * and NewPipeExtractor to extract playable streams for YouTube trailers.
 */
object TrailerResolver {
    private val client = OkHttpClient.Builder()
        .dns(com.samyak.player.dns.DnsPreferenceManager.appDns)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val cache = ConcurrentHashMap<String, ResolvedTrailer>()

    @Volatile
    private var newPipeInitialized = false

    private fun ensureNewPipeInitialized() {
        if (newPipeInitialized) return
        synchronized(this) {
            if (!newPipeInitialized) {
                NewPipe.init(OkHttpNewPipeDownloader(client))
                newPipeInitialized = true
            }
        }
    }

    suspend fun resolveTrailer(
        imdbId: String,
        title: String,
        mediaType: String
    ): ResolvedTrailer? = withContext(Dispatchers.IO) {
        val cleanImdb = imdbId.trim().takeIf { it.startsWith("tt") }
        val searchableTitle = TitleUtils.getSearchableTitle(title).ifBlank { title.trim() }
        val primaryType = if (
            mediaType.contains("series", ignoreCase = true) ||
            mediaType.contains("tv", ignoreCase = true) ||
            mediaType.contains("show", ignoreCase = true)
        ) "series" else "movie"
        val altType = if (primaryType == "series") "movie" else "series"

        val cacheKey = "${cleanImdb.orEmpty()}|${searchableTitle.lowercase()}|$primaryType"
        cache[cacheKey]?.let { return@withContext it }

        val candidates = fetchTrailerCandidates(cleanImdb, searchableTitle, primaryType, altType)
        for (candidate in candidates) {
            val resolved = when (candidate) {
                is TrailerCandidate.DirectUrl -> ResolvedTrailer.Single(candidate.url, candidate.label)
                is TrailerCandidate.YouTubeId -> extractYouTubeTrailer(candidate.id, candidate.label)
            }
            if (resolved != null) {
                cache[cacheKey] = resolved
                return@withContext resolved
            }
        }
        null
    }

    private fun fetchTrailerCandidates(
        cleanImdb: String?,
        searchableTitle: String,
        primaryType: String,
        altType: String
    ): List<TrailerCandidate> {
        val resolvedImdb = cleanImdb
            ?: searchCinemetaImdbId(searchableTitle, primaryType)
            ?: searchCinemetaImdbId(searchableTitle, altType)

        if (!resolvedImdb.isNullOrBlank()) {
            val primaryCandidates = fetchCinemetaTrailers(resolvedImdb, primaryType)
            if (primaryCandidates.isNotEmpty()) return primaryCandidates

            val altCandidates = fetchCinemetaTrailers(resolvedImdb, altType)
            if (altCandidates.isNotEmpty()) return altCandidates
        }
        return emptyList()
    }

    private fun searchCinemetaImdbId(title: String, type: String): String? {
        if (title.isBlank()) return null
        return runCatching {
            val encoded = URLEncoder.encode(title, "UTF-8")
            val body = getJson("https://v3-cinemeta.strem.io/catalog/$type/top/search=$encoded.json")
                ?: return@runCatching null
            val metas = body.getAsJsonArray("metas") ?: return@runCatching null
            for (el in metas) {
                if (!el.isJsonObject) continue
                val item = el.asJsonObject
                val id = item.optString("imdb_id").ifBlank { item.optString("id") }
                if (id.startsWith("tt")) return@runCatching id
            }
            null
        }.getOrNull()
    }

    private fun fetchCinemetaTrailers(imdbId: String, type: String): List<TrailerCandidate> {
        return runCatching {
            val root = getJson("https://v3-cinemeta.strem.io/meta/$type/$imdbId.json")
                ?: return@runCatching emptyList()
            parseCinemetaTrailerCandidates(root)
        }.getOrDefault(emptyList())
    }

    internal fun parseCinemetaTrailerCandidates(root: JsonObject): List<TrailerCandidate> {
        val meta = root.optObject("meta") ?: return emptyList()
        val ordered = LinkedHashMap<String, TrailerCandidate>()

        fun addOrUpgrade(key: String, candidate: TrailerCandidate) {
            val existing = ordered[key]
            if (existing == null || candidatePriority(candidate) < candidatePriority(existing)) {
                ordered[key] = candidate
            }
        }

        meta.getAsJsonArray("trailerStreams")?.forEach { el ->
            if (!el.isJsonObject) return@forEach
            val obj = el.asJsonObject
            val label = obj.optString("title").ifBlank { obj.optString("name") }
                .ifBlank { "Official Trailer" }.trim()
            val directUrl = obj.optString("url").trim()
            if (directUrl.isNotBlank() && isPlayableMediaUrl(directUrl)) {
                addOrUpgrade("url:$directUrl", TrailerCandidate.DirectUrl(directUrl, label))
            }
            val ytId = obj.optString("ytId").trim()
            if (ytId.isNotBlank()) {
                addOrUpgrade("yt:$ytId", TrailerCandidate.YouTubeId(ytId, label))
            }
        }

        meta.getAsJsonArray("trailers")?.forEach { el ->
            if (!el.isJsonObject) return@forEach
            val obj = el.asJsonObject
            val typeLabel = obj.optString("type").trim()
            val label = if (typeLabel.equals("Trailer", ignoreCase = true)) {
                "Official Trailer"
            } else {
                typeLabel.ifBlank { "Official Trailer" }
            }
            val source = obj.optString("source").trim()
            if (source.isNotBlank()) {
                if (source.startsWith("http", ignoreCase = true) && isPlayableMediaUrl(source)) {
                    addOrUpgrade("url:$source", TrailerCandidate.DirectUrl(source, label))
                } else {
                    addOrUpgrade("yt:$source", TrailerCandidate.YouTubeId(source, label))
                }
            }
        }

        return ordered.values.sortedBy { candidatePriority(it) }
    }

    private fun candidatePriority(candidate: TrailerCandidate): Int {
        val lower = candidate.label.lowercase()
        val typeBias = when {
            lower.contains("official") && lower.contains("trailer") -> 0
            lower.contains("trailer") -> 1
            else -> 2
        }
        val directBias = if (candidate is TrailerCandidate.DirectUrl) 0 else 1
        return typeBias * 10 + directBias
    }

    private fun extractYouTubeTrailer(ytId: String, label: String): ResolvedTrailer? {
        return runCatching {
            ensureNewPipeInitialized()
            val watchUrl = "https://www.youtube.com/watch?v=$ytId"
            val info = StreamInfo.getInfo(ServiceList.YouTube, watchUrl)

            // 1. Adaptive HLS manifest contains synchronized audio + video for ExoPlayer
            val hls = info.hlsUrl
            if (!hls.isNullOrBlank()) {
                return@runCatching ResolvedTrailer.Single(hls, label)
            }

            // 2. Muxed progressive video stream (prefer MP4 around 720p)
            val muxed = info.videoStreams
                .filter { it.isUrl && it.content.isNotBlank() }
                .sortedWith(compareBy<org.schabi.newpipe.extractor.stream.VideoStream> {
                    if (it.format == MediaFormat.MPEG_4) 0 else 1
                }.thenBy {
                    val h = it.height.takeIf { height -> height > 0 }
                        ?: parseResolutionHeight(it.getResolution())
                    when {
                        h == 720 -> 0
                        h in 480..1080 -> 1
                        h > 0 -> 2
                        else -> 3
                    }
                }.thenByDescending {
                    it.height.takeIf { height -> height > 0 }
                        ?: parseResolutionHeight(it.getResolution())
                })
                .firstOrNull()
            if (muxed != null) {
                return@runCatching ResolvedTrailer.Single(muxed.content, label)
            }

            // 3. Separate video-only + audio stream for Media3 MergingMediaSource
            val videoOnly = info.videoOnlyStreams
                .filter {
                    val h = it.height.takeIf { height -> height > 0 }
                        ?: parseResolutionHeight(it.getResolution())
                    it.isUrl && it.content.isNotBlank() && h <= 1080
                }
                .sortedWith(compareBy<org.schabi.newpipe.extractor.stream.VideoStream> {
                    if (it.format == MediaFormat.MPEG_4) 0 else 1
                }.thenBy {
                    val h = it.height.takeIf { height -> height > 0 }
                        ?: parseResolutionHeight(it.getResolution())
                    when {
                        h == 720 -> 0
                        h in 480..1080 -> 1
                        else -> 2
                    }
                }.thenByDescending {
                    it.height.takeIf { height -> height > 0 }
                        ?: parseResolutionHeight(it.getResolution())
                })
                .firstOrNull()

            val audio = info.audioStreams
                .filter { it.isUrl && it.content.isNotBlank() }
                .sortedWith(compareBy<org.schabi.newpipe.extractor.stream.AudioStream> {
                    if (it.format == MediaFormat.M4A) 0 else 1
                }.thenByDescending { it.averageBitrate })
                .firstOrNull()

            if (videoOnly != null && audio != null) {
                ResolvedTrailer.Merged(videoOnly.content, audio.content, label)
            } else {
                null
            }
        }.getOrNull()
    }

    internal fun parseResolutionHeight(resolution: String?): Int {
        if (resolution.isNullOrBlank()) return 0
        val match = Regex("(\\d{3,4})p", RegexOption.IGNORE_CASE).find(resolution)
            ?: Regex("(\\d{3,4})").find(resolution)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    private fun getJson(url: String): JsonObject? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Android) IPTVMinePro")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body.string().takeIf { it.isNotBlank() } ?: return null
            val parsed = JsonParser.parseString(body)
            return if (parsed.isJsonObject) parsed.asJsonObject else null
        }
    }

    private fun JsonObject.optObject(key: String): JsonObject? {
        val el = get(key) ?: return null
        return if (el.isJsonObject) el.asJsonObject else null
    }

    private fun JsonObject.optString(key: String): String {
        val el = get(key) ?: return ""
        return if (el.isJsonPrimitive) el.asString else ""
    }

    private class OkHttpNewPipeDownloader(
        private val okHttpClient: OkHttpClient
    ) : Downloader() {
        override fun execute(request: NpRequest): NpResponse {
            val method = request.httpMethod()
            val bodyBytes = request.dataToSend()
            val requestBody = if (method.equals("POST", ignoreCase = true) || method.equals("PUT", ignoreCase = true)) {
                (bodyBytes ?: ByteArray(0)).toRequestBody(null)
            } else {
                null
            }

            val builder = Request.Builder()
                .url(request.url())
                .method(method, requestBody)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                )

            request.headers().forEach { (name, values) ->
                if (values.isNotEmpty()) {
                    builder.removeHeader(name)
                    values.forEach { value -> builder.addHeader(name, value) }
                }
            }

            okHttpClient.newCall(builder.build()).execute().use { response ->
                if (response.code == 429) {
                    throw ReCaptchaException("reCaptcha Challenge requested", request.url())
                }
                val bodyString = response.body.string()
                return NpResponse(
                    response.code,
                    response.message,
                    response.headers.toMultimap(),
                    bodyString,
                    response.request.url.toString()
                )
            }
        }
    }
}
