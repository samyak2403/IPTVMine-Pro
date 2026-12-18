package com.samyak.iptvminepro.utils

import com.samyak.iptvminepro.model.ProviderLabel
import com.samyak.iptvminepro.model.ProviderLabelSource
import com.samyak.iptvminepro.model.ProviderType
import kotlin.math.abs

/**
 * Automatically derives a concise source label (e.g. VEGA, VERTEX, SAMYAK, IPTV)
 * from any provider URL or identifier.
 */
object ProviderLabelResolver {

    private const val COLOR_IPTV = 0xFF26A69AL
    private const val COLOR_VEGA = 0xFF8B5CF6L
    private const val COLOR_VIDEO = 0xFFF59E0BL

    private val PALETTE_HEX = longArrayOf(
        0xFF0A84FFL, // Blue
        0xFF8B5CF6L, // Purple
        0xFF26A69AL, // Teal
        0xFFEC4899L, // Pink
        0xFF6366F1L, // Indigo
        0xFF10B981L, // Emerald
        0xFFF59E0BL, // Amber
        0xFF0EA5E9L  // Sky
    )

    private val GENERIC_SUBDOMAINS = setOf(
        "www", "raw", "cdn", "api", "app", "m", "dl", "files", "stream", "media", "static"
    )

    private val STRIPPABLE_SUFFIX_TOKENS = setOf(
        "org", "dev", "official", "repo", "repos", "provider", "providers",
        "extension", "extensions", "scraper", "scrapers", "app", "tv", "io"
    )

    private val GENERIC_PATH_SEGMENTS = setOf(
        "index", "playlist", "manifest", "urls", "modflix", "channels",
        "movies", "livetv", "master", "video", "stream", "raw", "main", "refs", "heads"
    )

    private val ACRONYMS = setOf("iptv", "vod", "tv", "hd", "uhd", "ott")

    private val IP_REGEX = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val TRAILING_DIGITS_REGEX = Regex("""^([a-zA-Z]{3,})\d+$""")

    fun resolve(url: String, type: ProviderType = ProviderType.IPTV): ProviderLabel {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return fallbackLabel(type)

        if (trimmed.startsWith("@")) {
            val cleaned = cleanCandidate(trimmed.removePrefix("@").substringBefore("/"))
            if (cleaned.isNotEmpty()) {
                return buildLabel(cleaned, ProviderLabelSource.IDENTIFIER, type)
            }
        }

        val withoutQuery = trimmed.substringBefore("?").substringBefore("#")
        val afterScheme = withoutQuery.substringAfter("://", withoutQuery)
        val slashIndex = afterScheme.indexOf('/')
        val hostWithPort = if (slashIndex >= 0) afterScheme.substring(0, slashIndex) else afterScheme
        val host = hostWithPort.substringBefore(':').lowercase()
        val pathSegments = if (slashIndex >= 0) {
            afterScheme.substring(slashIndex + 1).split('/').filter { it.isNotBlank() }
        } else {
            emptyList()
        }

        extractGitHostOwner(host, pathSegments)?.let { owner ->
            val cleaned = cleanCandidate(owner)
            if (cleaned.isNotEmpty()) {
                return buildLabel(cleaned, ProviderLabelSource.REPOSITORY_OWNER, type)
            }
        }

        if (host.isNotEmpty() && host != "localhost" && !IP_REGEX.matches(host)) {
            val domainToken = extractPrimaryDomainLabel(host)
            val cleaned = cleanCandidate(domainToken)
            if (cleaned.isNotEmpty()) {
                return buildLabel(cleaned, ProviderLabelSource.HOST_DOMAIN, type)
            }
        }

        val pathCandidate = pathSegments.asReversed()
            .map { it.substringBeforeLast('.') }
            .firstOrNull { seg ->
                val cleaned = cleanCandidate(seg)
                cleaned.length >= 2 && cleaned.lowercase() !in GENERIC_PATH_SEGMENTS
            }
        if (pathCandidate != null) {
            return buildLabel(cleanCandidate(pathCandidate), ProviderLabelSource.PATH_SEGMENT, type)
        }

        return fallbackLabel(type)
    }

    private fun extractGitHostOwner(host: String, segments: List<String>): String? = when {
        host == "raw.githubusercontent.com" || host == "github.com" || host == "gist.github.com" ->
            segments.firstOrNull()
        host == "cdn.jsdelivr.net" && segments.size >= 2 && segments[0].equals("gh", ignoreCase = true) ->
            segments[1]
        host.endsWith(".github.io") ->
            host.removeSuffix(".github.io")
        host.endsWith(".gitlab.io") ->
            host.removeSuffix(".gitlab.io")
        else -> null
    }

    private val SECOND_LEVEL_CCTLD = setOf("co", "com", "net", "org", "gov", "edu", "ac")

    private fun extractPrimaryDomainLabel(host: String): String {
        val parts = host.split('.').filter { it.isNotBlank() }.toMutableList()
        while (parts.size > 2 && parts.first() in GENERIC_SUBDOMAINS) {
            parts.removeAt(0)
        }
        if (parts.size >= 3 && parts.last().length == 2 && parts[parts.size - 2] in SECOND_LEVEL_CCTLD) {
            parts.removeAt(parts.lastIndex)
        }
        return when {
            parts.size >= 2 -> parts[parts.size - 2]
            parts.size == 1 -> parts[0]
            else -> ""
        }
    }

    internal fun cleanCandidate(raw: String): String {
        val tokens = raw.trim()
            .split('-', '_', '.', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toMutableList()

        while (tokens.size > 1 && tokens.last().lowercase() in STRIPPABLE_SUFFIX_TOKENS) {
            tokens.removeAt(tokens.lastIndex)
        }

        if (tokens.isEmpty()) return ""

        val cleanedTokens = tokens.map { token ->
            TRAILING_DIGITS_REGEX.matchEntire(token)?.groupValues?.get(1) ?: token
        }
        return cleanedTokens.joinToString("-").take(16).trimEnd('-')
    }

    private fun buildLabel(
        token: String,
        source: ProviderLabelSource,
        type: ProviderType
    ): ProviderLabel {
        val upper = token.uppercase()
        val display = if (token.lowercase() in ACRONYMS) {
            upper
        } else {
            token.lowercase().replaceFirstChar { it.uppercase() }
        }
        val colorHex = when (upper) {
            "VEGA" -> COLOR_VEGA
            "IPTV" -> COLOR_IPTV
            "VIDEO" -> COLOR_VIDEO
            else -> PALETTE_HEX[abs(upper.hashCode()) % PALETTE_HEX.size]
        }
        return ProviderLabel(
            badgeText = upper,
            displayName = display,
            source = source,
            accentHex = colorHex
        )
    }

    private fun fallbackLabel(type: ProviderType): ProviderLabel {
        val color = when (type) {
            ProviderType.IPTV -> COLOR_IPTV
            ProviderType.VEGA -> COLOR_VEGA
            ProviderType.VIDEO -> COLOR_VIDEO
        }
        return ProviderLabel(
            badgeText = type.name,
            displayName = type.name,
            source = ProviderLabelSource.TYPE_FALLBACK,
            accentHex = color
        )
    }
}
