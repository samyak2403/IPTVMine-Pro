package com.samyak.player.net

import java.net.URI
import java.util.Locale

/**
 * Generates ordered, non-duplicate HTTP header recovery strategies when playback
 * encounters an HTTP 403/401 Forbidden response.
 */
object Http403RetryPlanner {

    const val DESKTOP_CHROME_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    const val ANDROID_CHROME_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    private val NON_REFERER_META_HOSTS = setOf(
        "raw.githubusercontent.com",
        "github.com",
        "cdn.jsdelivr.net",
        "codeberg.org",
        "gitlab.com",
        "bitbucket.org",
        "v3-cinemeta.strem.io",
        "cinemeta-live.strem.io",
        "www.imdb.com",
        "imdb.com",
        "api.themoviedb.org"
    )

    data class RetryAttempt(
        val headers: Map<String, String>,
        val userAgent: String,
        val evictWafCookies: Boolean,
        val signature: String
    )

    fun canonicalize(
        headers: Map<String, String>,
        userAgent: String?
    ): Pair<Map<String, String>, String> {
        val cleanHeaders = LinkedHashMap<String, String>()
        val seenLower = HashMap<String, String>()
        var extractedUa = HttpSecurityUtils.sanitizeUserAgent(userAgent)

        for ((k, v) in headers) {
            if (k.equals("User-Agent", ignoreCase = true)) {
                if (extractedUa == null) {
                    extractedUa = HttpSecurityUtils.sanitizeUserAgent(v)
                }
                continue
            }
            val pair = HttpSecurityUtils.sanitizeHeaderEntry(k, v) ?: continue
            val lower = pair.first.lowercase(Locale.ROOT)
            seenLower[lower]?.let { prevKey -> cleanHeaders.remove(prevKey) }
            seenLower[lower] = pair.first
            cleanHeaders[pair.first] = pair.second
        }

        val finalUa = extractedUa ?: DESKTOP_CHROME_USER_AGENT
        return cleanHeaders to finalUa
    }

    fun signatureOf(headers: Map<String, String>, userAgent: String?): String {
        val (cleanHeaders, finalUa) = canonicalize(headers, userAgent)
        val sorted = cleanHeaders.entries
            .sortedBy { it.key.lowercase(Locale.ROOT) }
            .joinToString("&") { "${it.key.lowercase(Locale.ROOT)}=${it.value}" }
        return "ua=$finalUa|$sorted"
    }

    fun nextAttempt(
        streamUrl: String,
        pageUrl: String?,
        currentHeaders: Map<String, String>,
        currentUserAgent: String?,
        attemptedSignatures: Set<String>
    ): RetryAttempt? {
        val (baseHeaders, baseUa) = canonicalize(currentHeaders, currentUserAgent)
        val streamOrigin = extractOrigin(streamUrl)
        val pageOrigin = extractPageOrigin(pageUrl, streamOrigin)

        val candidates = buildList {
            // 1. Hotlink / Referer without Origin: many CDNs allow Referer on <video> GETs but
            // reject an explicit Origin header when not issuing a CORS preflight.
            if (streamOrigin != null) {
                val noOriginSameRef = withoutKeys(baseHeaders, "origin", "referer").apply {
                    put("Referer", "$streamOrigin/")
                }
                add(Triple(noOriginSameRef, baseUa, false))
            }

            // 2. Provider/origin page Referer (without Origin) when stream was scraped from a web page.
            if (pageOrigin != null) {
                val pageRef = withoutKeys(baseHeaders, "origin", "referer").apply {
                    put("Referer", "$pageOrigin/")
                }
                add(Triple(pageRef, baseUa, false))
            }

            // 3. Stream-origin Referer + Origin + browser UA (for CORS-enforced HLS/segment hosts).
            if (streamOrigin != null) {
                val refAndOrigin = withoutKeys(baseHeaders, "origin", "referer").apply {
                    put("Referer", "$streamOrigin/")
                    put("Origin", streamOrigin)
                }
                add(Triple(refAndOrigin, DESKTOP_CHROME_USER_AGENT, false))
            }

            // 4. Clean fallback: strip Referer & Origin (some signed CDNs reject mismatched Referer),
            // drop stale WAF clearance cookies, and use Mobile Android Chrome UA (per vega-app).
            val cleanNoWaf = stripWafCookies(withoutKeys(baseHeaders, "origin", "referer"))
            add(Triple(cleanNoWaf, ANDROID_CHROME_USER_AGENT, true))
        }

        for ((headers, ua, evictWaf) in candidates) {
            val (normHeaders, normUa) = canonicalize(headers, ua)
            val sig = signatureOf(normHeaders, normUa)
            if (sig !in attemptedSignatures) {
                return RetryAttempt(
                    headers = normHeaders,
                    userAgent = normUa,
                    evictWafCookies = evictWaf,
                    signature = sig
                )
            }
        }
        return null
    }

    private fun extractOrigin(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        return try {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host ?: return null
            val portSuffix = if (uri.port != -1 &&
                !((scheme == "http" && uri.port == 80) || (scheme == "https" && uri.port == 443))
            ) ":${uri.port}" else ""
            "$scheme://$host$portSuffix"
        } catch (_: Exception) {
            null
        }
    }

    private fun extractPageOrigin(pageUrl: String?, streamOrigin: String?): String? {
        val cleanPageUrl = pageUrl?.substringBefore('#')?.trim() ?: return null
        val origin = extractOrigin(cleanPageUrl) ?: return null
        if (origin.equals(streamOrigin, ignoreCase = true)) return null
        val host = runCatching { URI(origin).host?.lowercase(Locale.ROOT) }.getOrNull() ?: return null
        if (host in NON_REFERER_META_HOSTS) return null
        return origin
    }

    private fun withoutKeys(source: Map<String, String>, vararg keysToRemove: String): MutableMap<String, String> {
        val removeSet = keysToRemove.map { it.lowercase(Locale.ROOT) }.toSet()
        val copy = LinkedHashMap<String, String>(source.size)
        for ((k, v) in source) {
            if (k.lowercase(Locale.ROOT) !in removeSet) {
                copy[k] = v
            }
        }
        return copy
    }

    private fun stripWafCookies(source: Map<String, String>): MutableMap<String, String> {
        val copy = LinkedHashMap<String, String>(source.size)
        for ((k, v) in source) {
            if (k.equals("Cookie", ignoreCase = true)) {
                val filtered = VegaCookieUtils.parseCookieHeaderToMap(v)
                    .filterKeys { !it.equals("cf_clearance", ignoreCase = true) && !it.equals("__cf_bm", ignoreCase = true) }
                val rebuilt = VegaCookieUtils.buildCookieString(filtered)
                if (rebuilt.isNotEmpty()) {
                    copy[k] = rebuilt
                }
            } else {
                copy[k] = v
            }
        }
        return copy
    }
}
