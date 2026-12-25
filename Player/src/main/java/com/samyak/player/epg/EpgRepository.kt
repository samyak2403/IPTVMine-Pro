package com.samyak.player.epg

import android.util.Log
import com.samyak.player.net.HttpSecurityUtils
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Fetches, decompresses (`.xz`, `.gz`, or plain XML), and caches XMLTV programme schedules
 * per set of EPG URLs so playlist reloads and screen transitions avoid redundant downloads.
 */
object EpgRepository {

    private const val TAG = "EpgRepository"
    private const val CACHE_TTL_MS = 30 * 60 * 1000L
    private const val MAX_COMPRESSED_BYTES = 25L * 1024 * 1024L
    private const val WINDOW_LOOKBACK_MS = 6 * 60 * 60 * 1000L
    private const val WINDOW_LOOKAHEAD_MS = 24 * 60 * 60 * 1000L

    private data class CacheEntry(
        val fetchedAtMs: Long,
        val programmesByChannelLower: Map<String, List<EpgProgramme>>
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(com.samyak.player.dns.DnsPreferenceManager.appDns)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * Loads EPG feeds from [epgUrls] for [channelIds] and returns a map of original `tvg-id`
     * (and lowercased fallback keys) to the currently airing [EpgProgramme].
     */
    fun loadCurrentPrograms(
        epgUrls: List<String>,
        channelIds: Set<String>,
        nowMs: Long = System.currentTimeMillis(),
        forceRefresh: Boolean = false
    ): Map<String, EpgProgramme> {
        val cleanUrls = epgUrls.map { it.trim() }
            .filter { HttpSecurityUtils.isAllowedHttpUrl(it) }
            .distinct()
        val cleanIds = channelIds.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanUrls.isEmpty() || cleanIds.isEmpty()) return emptyMap()

        val cacheKey = cleanUrls.sorted().joinToString("|")
        val existing = cache[cacheKey]
        val programmesByLower = if (!forceRefresh && existing != null && (nowMs - existing.fetchedAtMs) < CACHE_TTL_MS) {
            existing.programmesByChannelLower
        } else {
            val filterLower = cleanIds.map { it.lowercase(Locale.US) }.toSet()
            val merged = LinkedHashMap<String, MutableList<EpgProgramme>>()
            for (url in cleanUrls) {
                try {
                    val parsed = fetchSingleFeed(
                        url = url,
                        channelIdsFilterLower = filterLower,
                        windowStartMs = nowMs - WINDOW_LOOKBACK_MS,
                        windowEndMs = nowMs + WINDOW_LOOKAHEAD_MS
                    )
                    for ((chLower, list) in parsed) {
                        merged.getOrPut(chLower) { ArrayList() }.addAll(list)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to load EPG feed $url: ${e.message}")
                }
            }
            for (list in merged.values) {
                list.sortBy { it.startMs }
            }
            if (merged.isNotEmpty()) {
                cache[cacheKey] = CacheEntry(nowMs, merged)
            }
            merged
        }

        return resolveCurrentByChannelId(programmesByLower, cleanIds, nowMs)
    }

    internal fun resolveCurrentByChannelId(
        programmesByLower: Map<String, List<EpgProgramme>>,
        channelIds: Collection<String>,
        nowMs: Long
    ): Map<String, EpgProgramme> {
        if (programmesByLower.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, EpgProgramme>()
        for (id in channelIds) {
            val current = XmltvParser.currentProgramme(programmesByLower[id.lowercase(Locale.US)], nowMs)
            if (current != null) {
                out[id] = current
            }
        }
        return out
    }

    private fun fetchSingleFeed(
        url: String,
        channelIdsFilterLower: Set<String>,
        windowStartMs: Long,
        windowEndMs: Long
    ): Map<String, List<EpgProgramme>> {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "IPTVmine/1.0 (Android)")
            .header("Accept", "*/*")
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            val body = response.body
            val contentLength = body.contentLength()
            if (contentLength > MAX_COMPRESSED_BYTES) {
                throw IllegalStateException("EPG response too large ($contentLength bytes)")
            }
            body.byteStream().use { raw ->
                XmltvParser.openDecompressedStream(raw, url).use { xmlStream ->
                    return XmltvParser.parseXmltv(
                        inputStream = xmlStream,
                        channelIdsFilterLower = channelIdsFilterLower,
                        windowStartMs = windowStartMs,
                        windowEndMs = windowEndMs
                    )
                }
            }
        }
    }
}
