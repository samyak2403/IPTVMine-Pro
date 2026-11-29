package com.samyak.player.net

import com.google.gson.Gson
import com.google.gson.JsonParser
import java.net.URI
import java.util.Locale

/**
 * Pure JVM utilities for VEGA provider cookie parsing, WAF challenge detection,
 * WebView option parsing, JavaScript result decoding, and repository URL resolution.
 *
 * Shared cleanly between mobile (`:app`) and TV (`:television`) runners and covered
 * by JVM unit tests in `:Player`.
 */
object VegaCookieUtils {

    private val gson = Gson()

    data class WebViewChallengeOptions(
        val waitForCookie: String? = null,
        val force: Boolean = false,
        val timeoutMs: Long = 18_000L,
        val headers: Map<String, String> = emptyMap()
    )

    fun parseWebViewOptions(optionsJson: String?): WebViewChallengeOptions {
        if (optionsJson.isNullOrBlank()) return WebViewChallengeOptions()
        return try {
            val obj = JsonParser.parseString(optionsJson).takeIf { it.isJsonObject }?.asJsonObject
                ?: return WebViewChallengeOptions()

            val waitForCookie = obj.get("waitForCookie")
                ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
                ?.asString
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

            val force = obj.get("force")
                ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
                ?.asBoolean ?: false

            val rawTimeout = obj.get("timeoutMs")
                ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
                ?.let { runCatching { it.asLong }.getOrNull() }
                ?: 18_000L
            val timeoutMs = rawTimeout.coerceIn(5_000L, 25_000L)

            val rawHeaders = linkedMapOf<String, String>()
            val headersObj = obj.get("headers")?.takeIf { it.isJsonObject }?.asJsonObject
            if (headersObj != null) {
                for (key in headersObj.keySet()) {
                    val valueEl = headersObj.get(key)
                    if (valueEl != null && !valueEl.isJsonNull && valueEl.isJsonPrimitive) {
                        rawHeaders[key] = valueEl.asString
                    }
                }
            }

            WebViewChallengeOptions(
                waitForCookie = waitForCookie,
                force = force,
                timeoutMs = timeoutMs,
                headers = HttpSecurityUtils.sanitizeHeaders(rawHeaders)
            )
        } catch (_: Exception) {
            WebViewChallengeOptions()
        }
    }

    fun parseCookieHeaderToMap(cookieHeader: String?): Map<String, String> {
        if (cookieHeader.isNullOrBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (part in cookieHeader.split(";")) {
            val trimmed = part.trim()
            if (trimmed.isEmpty()) continue
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx <= 0) continue
            val name = trimmed.substring(0, eqIdx).trim()
            val value = trimmed.substring(eqIdx + 1).trim()
            if (name.isNotEmpty()) {
                result[name] = value
            }
        }
        return result
    }

    fun extractSetCookiePairs(setCookieHeaders: List<String>): Map<String, String> {
        if (setCookieHeaders.isEmpty()) return emptyMap()
        val cookies = linkedMapOf<String, String>()
        for (header in setCookieHeaders) {
            val pairPart = header.substringBefore(";").trim()
            val eqIdx = pairPart.indexOf('=')
            if (eqIdx <= 0) continue
            val name = pairPart.substring(0, eqIdx).trim()
            val value = pairPart.substring(eqIdx + 1).trim()
            if (name.isNotEmpty()) {
                cookies[name] = value
            }
        }
        return cookies
    }

    fun buildCookieString(cookieMap: Map<String, String>): String {
        if (cookieMap.isEmpty()) return ""
        return cookieMap.entries
            .filter { it.key.isNotBlank() }
            .joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun hasCookie(cookieHeader: String?, cookieName: String?): Boolean {
        val target = cookieName?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val value = parseCookieHeaderToMap(cookieHeader)[target]
        return !value.isNullOrBlank()
    }

    /**
     * Detects Cloudflare / WAF JavaScript or captcha challenges in an HTTP response or WebView HTML.
     */
    fun looksLikeWafChallenge(
        statusCode: Int,
        headers: Map<String, String> = emptyMap(),
        body: String = ""
    ): Boolean {
        val cfMitigated = headers.entries.firstOrNull {
            it.key.equals("cf-mitigated", ignoreCase = true)
        }?.value
        if (!cfMitigated.isNullOrBlank() && cfMitigated.contains("challenge", ignoreCase = true)) {
            return true
        }

        val lowerBody = body.take(24_000).lowercase(Locale.ROOT)
        val hasChallengeMarker =
            lowerBody.contains("<title>just a moment") ||
                lowerBody.contains("just a moment...</title>") ||
                lowerBody.contains("attention required! | cloudflare") ||
                lowerBody.contains("/cdn-cgi/challenge-platform/") ||
                lowerBody.contains("window._cf_chl_opt") ||
                lowerBody.contains("enable javascript and cookies to continue") ||
                lowerBody.contains("cf-browser-verification") ||
                lowerBody.contains("ddos-guard")

        if (hasChallengeMarker) return true

        if (statusCode == 403 || statusCode == 503) {
            val isCloudflareServer = headers.entries.any { (k, v) ->
                k.equals("cf-ray", ignoreCase = true) ||
                    (k.equals("server", ignoreCase = true) && v.contains("cloudflare", ignoreCase = true))
            }
            if (isCloudflareServer || lowerBody.isBlank()) {
                return true
            }
        }

        return false
    }

    /**
     * Unescapes the JSON-encoded string literal returned by `WebView.evaluateJavascript`.
     */
    fun decodeEvaluateJavascriptString(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return try {
            gson.fromJson(raw, String::class.java) ?: ""
        } catch (_: Exception) {
            raw.trim().removeSurrounding("\"")
        }
    }

    /**
     * Normalizes GitHub / Codeberg / GitLab / Bitbucket / raw manifest URLs or `@author` shorthands
     * into the base directory URL serving `manifest.json` and compiled provider bundles.
     */
    fun resolveVegaRepoUrl(input: String, defaultAuthor: String = "vega-org"): String {
        var trimmed = input.trim().removeSuffix("/")
        if (trimmed.isBlank()) return ""

        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            if (trimmed.startsWith("github.com/", ignoreCase = true) ||
                trimmed.startsWith("raw.githubusercontent.com/", ignoreCase = true) ||
                trimmed.startsWith("codeberg.org/", ignoreCase = true) ||
                trimmed.startsWith("gitlab.com/", ignoreCase = true) ||
                trimmed.startsWith("bitbucket.org/", ignoreCase = true)
            ) {
                trimmed = "https://$trimmed"
            }
        }

        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            val uri = try {
                URI(trimmed)
            } catch (_: Exception) {
                null
            }
            val host = uri?.host?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: ""
            val rawSegments = (uri?.path ?: "")
                .split('/')
                .filter { it.isNotBlank() }
                .toMutableList()
            if (rawSegments.lastOrNull()?.equals("manifest.json", ignoreCase = true) == true) {
                rawSegments.removeAt(rawSegments.lastIndex)
            }

            fun normalizeAuthor(author: String): String =
                if (author.equals("vega", ignoreCase = true)) defaultAuthor else author

            return when {
                host == "github.com" && rawSegments.size >= 2 -> {
                    val owner = normalizeAuthor(rawSegments[0])
                    val repo = rawSegments[1]
                    val branch = if (rawSegments.size >= 4 && (rawSegments[2] == "tree" || rawSegments[2] == "blob")) {
                        rawSegments[3]
                    } else {
                        "main"
                    }
                    "https://raw.githubusercontent.com/$owner/$repo/refs/heads/$branch"
                }

                host == "raw.githubusercontent.com" && rawSegments.size >= 3 -> {
                    val owner = normalizeAuthor(rawSegments[0])
                    val repo = rawSegments[1]
                    val rest = rawSegments.drop(2)
                    if (rest.size >= 3 && rest[0] == "refs" && rest[1] == "heads") {
                        "https://raw.githubusercontent.com/$owner/$repo/refs/heads/${rest.drop(2).joinToString("/")}"
                    } else {
                        "https://raw.githubusercontent.com/$owner/$repo/${rest.joinToString("/")}"
                    }
                }

                host == "codeberg.org" && rawSegments.size >= 2 -> {
                    val owner = rawSegments[0]
                    val repo = rawSegments[1]
                    val branch = if (rawSegments.size >= 5 && rawSegments[2] == "raw" && rawSegments[3] == "branch") {
                        rawSegments[4]
                    } else if (rawSegments.size >= 5 && rawSegments[2] == "src" && rawSegments[3] == "branch") {
                        rawSegments[4]
                    } else {
                        "main"
                    }
                    "https://codeberg.org/$owner/$repo/raw/branch/$branch"
                }

                host == "gitlab.com" && rawSegments.size >= 2 -> {
                    val owner = rawSegments[0]
                    val repo = rawSegments[1]
                    val branch = if (rawSegments.size >= 5 && rawSegments[2] == "-" &&
                        (rawSegments[3] == "raw" || rawSegments[3] == "tree" || rawSegments[3] == "blob")
                    ) {
                        rawSegments[4]
                    } else {
                        "main"
                    }
                    "https://gitlab.com/$owner/$repo/-/raw/$branch"
                }

                host == "bitbucket.org" && rawSegments.size >= 2 -> {
                    val owner = rawSegments[0]
                    val repo = rawSegments[1]
                    val branch = if (rawSegments.size >= 4 && (rawSegments[2] == "raw" || rawSegments[2] == "src")) {
                        rawSegments[3]
                    } else {
                        "main"
                    }
                    "https://bitbucket.org/$owner/$repo/raw/$branch"
                }

                else -> {
                    var clean = trimmed
                    if (clean.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT).endsWith("/manifest.json")) {
                        clean = clean.substringBefore('?').substringBefore('#').dropLast("/manifest.json".length)
                    }
                    clean.removeSuffix("/")
                }
            }
        }

        val author = trimmed.removePrefix("@")
        val cleanAuthor = if (author.equals("vega", ignoreCase = true)) defaultAuthor else author
        return "https://raw.githubusercontent.com/$cleanAuthor/vega-providers/refs/heads/main"
    }
}
