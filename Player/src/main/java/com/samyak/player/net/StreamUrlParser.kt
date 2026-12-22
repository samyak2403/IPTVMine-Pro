package com.samyak.player.net

import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Parses and serializes pipe-delimited stream headers (e.g. IPTV/Kodi `url|User-Agent=...&Referer=...`).
 */
object StreamUrlParser {

    data class ParsedStreamUrl(
        val url: String,
        val headers: Map<String, String>
    )

    private fun canonicalHeaderName(rawKey: String): String = when (rawKey.trim().lowercase()) {
        "user-agent", "http-user-agent", "useragent" -> "User-Agent"
        "referer", "referrer", "http-referrer", "http-referer" -> "Referer"
        "origin", "http-origin" -> "Origin"
        "cookie", "http-cookie" -> "Cookie"
        "authorization" -> "Authorization"
        else -> rawKey.trim()
    }

    private fun decodePart(value: String): String = try {
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())
    } catch (_: Exception) {
        value
    }

    fun splitUrlAndHeaders(rawUrl: String): ParsedStreamUrl {
        val trimmed = rawUrl.trim()
        val pipeIndex = trimmed.indexOf('|')
        if (pipeIndex <= 0 || pipeIndex == trimmed.lastIndex) {
            return ParsedStreamUrl(trimmed, emptyMap())
        }

        val baseUrl = trimmed.substring(0, pipeIndex).trim()
        val rawSpec = trimmed.substring(pipeIndex + 1).trim()
        if (baseUrl.isEmpty() || rawSpec.isEmpty()) {
            return ParsedStreamUrl(trimmed, emptyMap())
        }

        val parsedHeaders = parseQueryHeaders(rawSpec)

        return if (parsedHeaders.isNotEmpty()) {
            ParsedStreamUrl(baseUrl, parsedHeaders)
        } else {
            ParsedStreamUrl(trimmed, emptyMap())
        }
    }

    fun parseQueryHeaders(rawSpec: String): Map<String, String> {
        val parsedHeaders = LinkedHashMap<String, String>()
        val pairs = rawSpec.split('&')
        for (pair in pairs) {
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0) continue
            val rawKey = decodePart(pair.substring(0, eqIdx))
            val rawVal = decodePart(pair.substring(eqIdx + 1))
            val key = canonicalHeaderName(rawKey)
            if (key.equals("User-Agent", ignoreCase = true)) {
                HttpSecurityUtils.sanitizeUserAgent(rawVal)?.let { parsedHeaders["User-Agent"] = it }
            } else {
                HttpSecurityUtils.sanitizeHeaderEntry(key, rawVal)?.let { (cleanK, cleanV) ->
                    if (cleanV.isNotEmpty()) {
                        parsedHeaders[cleanK] = cleanV
                    }
                }
            }
        }
        return parsedHeaders
    }

    private fun stripOuterQuotes(value: String): String {
        if (value.length >= 2 &&
            ((value.startsWith('"') && value.endsWith('"')) ||
                (value.startsWith('\'') && value.endsWith('\'')))
        ) {
            return value.substring(1, value.length - 1).trim()
        }
        return value
    }

    fun parseExtVlcOptLine(line: String): Pair<String, String>? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("#EXTVLCOPT:", ignoreCase = true)) return null
        val directive = trimmed.substring("#EXTVLCOPT:".length).trim()
        val eqIdx = directive.indexOf('=')
        if (eqIdx <= 0) return null
        val rawKey = directive.substring(0, eqIdx).trim()
        val rawVal = stripOuterQuotes(directive.substring(eqIdx + 1).trim())
        if (!rawKey.startsWith("http-", ignoreCase = true) || rawVal.isEmpty()) return null
        val canonicalKey = canonicalHeaderName(rawKey)
        return if (canonicalKey.equals("User-Agent", ignoreCase = true)) {
            HttpSecurityUtils.sanitizeUserAgent(rawVal)?.let { "User-Agent" to it }
        } else {
            HttpSecurityUtils.sanitizeHeaderEntry(canonicalKey, rawVal)
        }
    }

    fun appendPipeHeaders(streamUrl: String, headers: Map<String, String>): String {
        val cleanUrl = streamUrl.trim()
        if (cleanUrl.isEmpty() || headers.isEmpty() || cleanUrl.contains('|')) {
            return cleanUrl
        }
        val parts = headers.entries.mapNotNull { (k, v) ->
            val key = canonicalHeaderName(k)
            val valTrimmed = v.trim()
            if (key.isEmpty() || valTrimmed.isEmpty()) null
            else "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(valTrimmed, "UTF-8")}"
        }
        return if (parts.isEmpty()) cleanUrl else "$cleanUrl|${parts.joinToString("&")}"
    }
}
