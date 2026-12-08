package com.samyak.player.net

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Sanitizes untrusted HTTP request URLs and headers from remote scrapers or playlists
 * to block request-framing headers (Content-Length, Transfer-Encoding), hop-by-hop headers,
 * Host overrides, CRLF header injection, and non-HTTP(S) URL schemes.
 */
object HttpSecurityUtils {

    private val BLOCKED_HEADER_NAMES = setOf(
        "content-length",
        "transfer-encoding",
        "host",
        "connection",
        "keep-alive",
        "upgrade",
        "te",
        "trailer",
        "proxy-connection",
        "proxy-authenticate",
        "proxy-authorization",
        "http2-settings"
    )

    private val VALID_HEADER_NAME_REGEX = Regex("^[!#$%&'*+.^_`|~0-9A-Za-z-]+$")

    fun isBlockedHeaderName(rawName: String): Boolean {
        val name = rawName.trim()
        if (name.isEmpty() || name.startsWith(":")) return true
        if (!VALID_HEADER_NAME_REGEX.matches(name)) return true
        return name.lowercase() in BLOCKED_HEADER_NAMES
    }

    fun sanitizeHeaderEntry(rawName: String, rawValue: String): Pair<String, String>? {
        val name = rawName.trim()
        if (isBlockedHeaderName(name)) return null
        if (containsForbiddenControlChar(name) || containsLineBreak(rawValue)) return null

        val cleanedValue = rawValue
            .trim()
            .filterNot { ch -> (ch.code < 0x20 && ch != '\t') || ch.code == 0x7F }
        return name to cleanedValue
    }

    fun sanitizeHeaders(rawHeaders: Map<String, String>): Map<String, String> {
        if (rawHeaders.isEmpty()) return emptyMap()
        val sanitized = LinkedHashMap<String, String>(rawHeaders.size)
        for ((k, v) in rawHeaders) {
            val pair = sanitizeHeaderEntry(k, v) ?: continue
            sanitized[pair.first] = pair.second
        }
        return sanitized
    }

    fun sanitizeUserAgent(rawUserAgent: String?): String? {
        if (rawUserAgent.isNullOrBlank() || containsLineBreak(rawUserAgent)) return null
        val cleaned = rawUserAgent
            .trim()
            .filterNot { ch -> (ch.code < 0x20 && ch != '\t') || ch.code == 0x7F }
        return cleaned.takeIf { it.isNotEmpty() }
    }

    fun isAllowedHttpUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || containsForbiddenControlChar(trimmed) || trimmed.any { it.isWhitespace() }) {
            return false
        }
        val parsed = trimmed.toHttpUrlOrNull() ?: return false
        return (parsed.scheme == "http" || parsed.scheme == "https") && parsed.host.isNotBlank()
    }

    /**
     * Percent-encodes literal spaces in provider URLs (e.g. unencoded `?q=foo bar` queries)
     * before validating with [isAllowedHttpUrl], while still rejecting CRLF/control characters.
     */
    fun normalizeHttpUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || containsForbiddenControlChar(trimmed)) return null
        if (trimmed.any { it.isWhitespace() && it != ' ' }) return null
        val encoded = if (' ' in trimmed) trimmed.replace(" ", "%20") else trimmed
        return encoded.takeIf { isAllowedHttpUrl(it) }
    }

    /**
     * Resolves an appropriate HTTP `Referer` header for image hosts that hotlink-gate requests.
     */
    fun resolveImageReferer(rawUrl: String): String? {
        val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return null
        val host = parsed.host.lowercase()
        if (host == "imgcdn.kim" || host.endsWith(".imgcdn.kim")) {
            return "https://net52.cc/"
        }
        val parts = host.split('.')
        val domain = if (parts.size >= 2) parts.takeLast(2).joinToString(".") else host
        return "https://$domain/"
    }

    private fun containsLineBreak(s: String): Boolean =
        s.any { it == '\r' || it == '\n' || it == '\u0000' }

    private fun containsForbiddenControlChar(s: String): Boolean =
        s.any { ch -> (ch.code < 0x20 && ch != '\t') || ch.code == 0x7F }
}
