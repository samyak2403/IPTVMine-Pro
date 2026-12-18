package com.samyak.iptvminepro.utils

import com.samyak.iptvminepro.model.ProviderLabel
import com.samyak.iptvminepro.model.ProviderLabelSource
import com.samyak.iptvminepro.model.ProviderType

/**
 * Automatically derives a concise source label (e.g. VEGA, VERTEX, SAMYAK, IPTV)
 * from any provider URL or identifier using structural URL rules.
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

    private val IP_REGEX = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val TRAILING_DIGITS_REGEX = Regex("""^([a-zA-Z]{3,})\d+$""")
    private val NON_DESCRIPTIVE_SEGMENT_REGEX = Regex("""^(?:\d+|v\d+|[a-f0-9]{16,})$""", RegexOption.IGNORE_CASE)

    fun resolve(url: String, type: ProviderType = ProviderType.IPTV): ProviderLabel {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return fallbackLabel(type)

        if (trimmed.startsWith("@")) {
            val cleaned = cleanCandidate(trimmed.removePrefix("@").substringBefore("/"))
            if (cleaned.isNotEmpty()) {
                return buildLabel(cleaned, ProviderLabelSource.IDENTIFIER)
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
                return buildLabel(cleaned, ProviderLabelSource.REPOSITORY_OWNER)
            }
        }

        if (host.isNotEmpty() && host != "localhost" && !IP_REGEX.matches(host)) {
            val domainToken = extractPrimaryDomainLabel(host)
            val cleaned = cleanCandidate(domainToken)
            if (cleaned.isNotEmpty()) {
                return buildLabel(cleaned, ProviderLabelSource.HOST_DOMAIN)
            }
        }

        extractStructuralPathLabel(pathSegments)?.let { labelToken ->
            return buildLabel(labelToken, ProviderLabelSource.PATH_SEGMENT)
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

    /**
     * Extracts the registrable domain label structurally without a hardcoded subdomain list:
     * handles multi-label ccTLDs (e.g. `.co.in`, `.com.au`) by checking for a 2-char TLD
     * preceded by a short (<= 3 char) registry label.
     */
    private fun extractPrimaryDomainLabel(host: String): String {
        val parts = host.split('.').filter { it.isNotBlank() }
        return when {
            parts.size >= 3 && parts.last().length == 2 && parts[parts.size - 2].length <= 3 ->
                parts[parts.size - 3]
            parts.size >= 2 -> parts[parts.size - 2]
            parts.size == 1 -> parts[0]
            else -> ""
        }
    }

    /**
     * Selects a label structurally from URL path segments without hardcoded filename blacklists:
     * prefers descriptive directory segments over leaf files with extensions (e.g. `/sports/playlist.m3u` -> `SPORTS`),
     * and skips purely numeric, version (`v2`), or hash-like segments.
     */
    private fun extractStructuralPathLabel(segments: List<String>): String? {
        if (segments.isEmpty()) return null
        val lastIsFile = segments.last().contains('.')
        val directories = if (lastIsFile && segments.size > 1) segments.dropLast(1) else segments

        val directoryCandidate = directories.asReversed()
            .mapNotNull { seg -> cleanPathSegment(seg) }
            .firstOrNull()
        if (directoryCandidate != null) return directoryCandidate

        if (lastIsFile) {
            return cleanPathSegment(segments.last().substringBeforeLast('.'))
        }
        return null
    }

    private fun cleanPathSegment(rawSegment: String): String? {
        val base = rawSegment.trim()
        if (base.isEmpty() || NON_DESCRIPTIVE_SEGMENT_REGEX.matches(base)) return null
        val cleaned = cleanCandidate(base)
        return cleaned.takeIf { it.length >= 2 && !NON_DESCRIPTIVE_SEGMENT_REGEX.matches(it) }
    }

    internal fun cleanCandidate(raw: String): String {
        val tokens = raw.trim()
            .split('-', '_', '.', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() && !NON_DESCRIPTIVE_SEGMENT_REGEX.matches(it) }
            .map { token ->
                TRAILING_DIGITS_REGEX.matchEntire(token)?.groupValues?.get(1) ?: token
            }

        if (tokens.isEmpty()) return ""

        val result = if (tokens.first().length >= 3) {
            tokens.first()
        } else {
            tokens.joinToString("-")
        }
        return result.take(16).trimEnd('-')
    }

    private fun buildLabel(
        token: String,
        source: ProviderLabelSource
    ): ProviderLabel {
        val upper = token.uppercase()
        val display = token.split('-').joinToString("-") { part ->
            part.lowercase().replaceFirstChar { it.uppercase() }
        }
        val colorHex = when (upper) {
            "VEGA" -> COLOR_VEGA
            "IPTV" -> COLOR_IPTV
            "VIDEO" -> COLOR_VIDEO
            else -> PALETTE_HEX[(upper.hashCode() and 0x7fffffff) % PALETTE_HEX.size]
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
