package com.samyak.iptvminepro.utils

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class EpisodeMetadata(
    val thumbnailUrl: String = "",
    val title: String = "",
    val description: String = ""
)

/**
 * Fetches per-episode metadata (actual episode title and still thumbnail) keyed by
 * (seasonNumber, episodeNumber) using Cinemeta (by IMDb ID or title search) with a TVMaze fallback.
 */
object EpisodeThumbnailResolver {
    private val client by lazy {
        OkHttpClient.Builder()
            .dns(com.samyak.player.dns.DnsPreferenceManager.appDns)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    suspend fun fetchEpisodeThumbnails(
        imdbId: String,
        seriesTitle: String
    ): Map<Pair<Int, Int>, String> =
        fetchEpisodeMetadata(imdbId, seriesTitle)
            .mapValues { it.value.thumbnailUrl }
            .filterValues { it.isNotBlank() }

    suspend fun fetchEpisodeMetadata(
        imdbId: String,
        seriesTitle: String
    ): Map<Pair<Int, Int>, EpisodeMetadata> = withContext(Dispatchers.IO) {
        val cleanImdb = imdbId.trim().takeIf { it.startsWith("tt") }
        val searchableTitle = TitleUtils.getSearchableTitle(seriesTitle)

        // 1. Try Cinemeta directly if we have an IMDb ID, otherwise search Cinemeta by title
        val resolvedImdbId = cleanImdb ?: searchCinemetaImdbId(searchableTitle)
        if (!resolvedImdbId.isNullOrBlank()) {
            val cinemetaMeta = fetchFromCinemeta(resolvedImdbId)
            if (cinemetaMeta.isNotEmpty()) {
                return@withContext cinemetaMeta
            }
        }

        // 2. Fallback to TVMaze single-search with embedded episodes
        if (searchableTitle.isNotBlank()) {
            val tvMazeMeta = fetchFromTvMaze(searchableTitle)
            if (tvMazeMeta.isNotEmpty()) {
                return@withContext tvMazeMeta
            }
        }

        emptyMap()
    }

    private fun searchCinemetaImdbId(title: String): String? {
        if (title.isBlank()) return null
        return try {
            val encoded = URLEncoder.encode(title, "UTF-8")
            val body = getJson("https://v3-cinemeta.strem.io/catalog/series/top/search=$encoded.json")
                ?: return null
            val metas = body.getAsJsonArray("metas") ?: return null
            for (el in metas) {
                if (!el.isJsonObject) continue
                val item = el.asJsonObject
                val id = item.optString("imdb_id").ifBlank { item.optString("id") }
                if (id.startsWith("tt")) return id
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFromCinemeta(imdbId: String): Map<Pair<Int, Int>, EpisodeMetadata> {
        return try {
            val root = getJson("https://v3-cinemeta.strem.io/meta/series/$imdbId.json")
                ?: return emptyMap()
            parseCinemetaEpisodes(root)
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun fetchFromTvMaze(title: String): Map<Pair<Int, Int>, EpisodeMetadata> {
        return try {
            val encoded = URLEncoder.encode(title, "UTF-8")
            val root = getJson("https://api.tvmaze.com/singlesearch/shows?q=$encoded&embed=episodes")
                ?: return emptyMap()
            parseTvMazeEpisodes(root)
        } catch (_: Exception) {
            emptyMap()
        }
    }

    internal fun parseCinemetaEpisodes(root: JsonObject): Map<Pair<Int, Int>, EpisodeMetadata> {
        val meta = root.optObject("meta") ?: return emptyMap()
        val videos = meta.getAsJsonArray("videos") ?: return emptyMap()
        val result = HashMap<Pair<Int, Int>, EpisodeMetadata>(videos.size())
        for (el in videos) {
            if (!el.isJsonObject) continue
            val video = el.asJsonObject
            val season = video.optInt("season", -1)
            val episode = video.optInt("episode", -1).let {
                if (it > 0) it else video.optInt("number", -1)
            }
            val thumb = video.optString("thumbnail").trim()
            val title = video.optString("name").ifBlank { video.optString("title") }.trim()
            val desc = video.optString("overview").trim()
            if (season > 0 && episode > 0 && (thumb.isNotBlank() || title.isNotBlank() || desc.isNotBlank())) {
                result[season to episode] = EpisodeMetadata(
                    thumbnailUrl = thumb,
                    title = title,
                    description = desc
                )
            }
        }
        return result
    }

    internal fun parseTvMazeEpisodes(root: JsonObject): Map<Pair<Int, Int>, EpisodeMetadata> {
        val embedded = root.optObject("_embedded") ?: return emptyMap()
        val episodes = embedded.getAsJsonArray("episodes") ?: return emptyMap()
        val result = HashMap<Pair<Int, Int>, EpisodeMetadata>(episodes.size())
        for (el in episodes) {
            if (!el.isJsonObject) continue
            val ep = el.asJsonObject
            val season = ep.optInt("season", -1)
            val episode = ep.optInt("number", -1)
            val epTitle = ep.optString("name").trim()
            val summary = stripHtmlTags(ep.optString("summary"))
            val imageObj = ep.optObject("image")
            val thumb = imageObj?.let {
                it.optString("medium").ifBlank { it.optString("original") }.trim()
            }.orEmpty()
            if (season > 0 && episode > 0 && (thumb.isNotBlank() || epTitle.isNotBlank() || summary.isNotBlank())) {
                result[season to episode] = EpisodeMetadata(
                    thumbnailUrl = thumb,
                    title = epTitle,
                    description = summary
                )
            }
        }
        return result
    }

    private fun stripHtmlTags(html: String): String {
        if (html.isBlank()) return ""
        return html.replace(BLOCK_TAG_REGEX, " ")
            .replace(HTML_TAG_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    private val BLOCK_TAG_REGEX = Regex("(?i)</?(?:p|div|br|li|tr)\\b[^>]*>")
    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val WHITESPACE_REGEX = Regex("\\s+")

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

    private fun JsonObject.optInt(key: String, default: Int): Int {
        val el = get(key) ?: return default
        return if (el.isJsonPrimitive) {
            runCatching { el.asInt }.getOrDefault(default)
        } else {
            default
        }
    }
}
