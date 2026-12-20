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
        val headers: Map<String, String> = emptyMap(),
        val title: String? = null,
        val description: String? = null,
        val injectedJavaScript: String? = null
    )

    fun parseWebViewOptions(optionsJson: String?): WebViewChallengeOptions {
        if (optionsJson.isNullOrBlank()) return WebViewChallengeOptions()
        return try {
            val obj = JsonParser.parseString(optionsJson).takeIf { it.isJsonObject }?.asJsonObject
                ?: return WebViewChallengeOptions()

            fun optNonBlankString(key: String): String? =
                obj.get(key)
                    ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
                    ?.asString
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

            val waitForCookie = optNonBlankString("waitForCookie")

            val force = obj.get("force")
                ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
                ?.asBoolean ?: false

            val rawTimeout = obj.get("timeoutMs")
                ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
                ?.let { runCatching { it.asLong }.getOrNull() }
                ?: 18_000L
            val timeoutMs = rawTimeout.coerceIn(5_000L, 120_000L)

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
                headers = HttpSecurityUtils.sanitizeHeaders(rawHeaders),
                title = optNonBlankString("title"),
                description = optNonBlankString("description"),
                injectedJavaScript = obj.get("injectedJavaScript")
                    ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
                    ?.asString
                    ?.takeIf { it.isNotBlank() }
            )
        } catch (_: Exception) {
            WebViewChallengeOptions()
        }
    }

    /**
     * Parses messages posted to `window.ReactNativeWebView.postMessage(...)` matching
     * vega-app's `WafWebViewDialog` protocol (`{ __waf: true, data / token / html }`).
     * Returns `(terminalPayload, htmlSnapshot)` or null if not a `__waf` message.
     */
    fun parseReactNativeWafMessage(rawJson: String?): Pair<String?, String?>? {
        if (rawJson.isNullOrBlank()) return null
        return try {
            val obj = JsonParser.parseString(rawJson).takeIf { it.isJsonObject }?.asJsonObject ?: return null
            val isWaf = obj.get("__waf")?.takeIf { it.isJsonPrimitive }?.asBoolean == true
            if (!isWaf) return null
            val dataEl = obj.get("data")?.takeIf { !it.isJsonNull }
            val tokenEl = obj.get("token")?.takeIf { !it.isJsonNull }
            val terminalEl = dataEl ?: tokenEl
            if (terminalEl != null) {
                val value = if (terminalEl.isJsonPrimitive) terminalEl.asString else gson.toJson(terminalEl)
                return value to null
            }
            val html = obj.get("html")?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asString
            null to html
        } catch (_: Exception) {
            null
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

    private const val COLLECTION_META_PATCH_MARKER = "__vegaFetchApiMeta"

    /**
     * Auto-enhances `meta.js` modules that define a collection/video `API_URL` so series seasons
     * and video metadata resolve directly from the module's own `API_URL` endpoints without
     * hardcoded hostnames or brittle web-page DOM scraping.
     */
    fun patchCollectionMetaJs(js: String): String {
        if (js.isBlank() || js.contains(COLLECTION_META_PATCH_MARKER)) return js
        val usesApiDetailMeta = js.contains("API_URL") &&
            (js.contains("detail/video") || js.contains("no seasons available"))
        if (!usesApiDetailMeta) return js

        val querySuffix = Regex("""platform=[A-Za-z0-9._-]+(?:&[A-Za-z0-9._-]+=[A-Za-z0-9,._-]+)*""")
            .find(js)?.value
            ?: "platform=desktop&content-languages=hi,en&kids-mode-enabled=false"

        val wrapper = """
            ;(function() {
                function __findOrigGetMeta() {
                    if (typeof exports !== 'undefined' && exports && typeof exports.getMeta === 'function') return exports.getMeta;
                    if (typeof module !== 'undefined' && module.exports) {
                        if (typeof module.exports.getMeta === 'function') return module.exports.getMeta;
                        if (module.exports.default) {
                            if (typeof module.exports.default.getMeta === 'function') return module.exports.default.getMeta;
                            if (typeof module.exports.default === 'function') return module.exports.default;
                        }
                        if (typeof module.exports === 'function') return module.exports;
                    }
                    return null;
                }
                var __origGetMeta = __findOrigGetMeta();
                if (!__origGetMeta) return;

                function __originOf(raw) {
                    try {
                        if (/^https?:\/\//i.test(raw)) return new URL(raw).origin;
                    } catch (e) {}
                    return (typeof MAIN_URL === "string" && /^https?:\/\//i.test(MAIN_URL))
                        ? MAIN_URL.replace(/\/+$/, "")
                        : "";
                }

                function __absUrl(raw, origin) {
                    if (!raw) return "";
                    if (/^https?:\/\//i.test(raw)) return raw;
                    if (raw.indexOf("//") === 0) return "https:" + raw;
                    if (!origin) return raw;
                    return origin + (raw.charAt(0) === "/" ? raw : "/" + raw);
                }

                function __extractId(link, origin) {
                    if (typeof contentId === "function") {
                        try {
                            var cid = contentId(link);
                            if (cid) return cid;
                        } catch (e) {}
                    }
                    try {
                        var path = new URL(link, origin || "https://localhost").pathname;
                        var hex = path.match(/([a-f\d]{32})(?:\/)?$/i);
                        if (hex) return hex[1];
                        var det = path.match(/\/detail\/(?:movie|episode|tvshow|show|season)\/([^\/]+)/i);
                        if (det) return det[1];
                    } catch (e) {
                        var fb = String(link || "").match(/([a-f\d]{32})/i);
                        if (fb) return fb[1];
                    }
                    return "";
                }

                function __resolveImg(value) {
                    if (!value) return "";
                    if (typeof imageUrl === "function") {
                        try { return imageUrl(value); } catch (e) {}
                    }
                    if (/^https?:\/\//i.test(value)) return value;
                    if (value.indexOf("//") === 0) return "https:" + value;
                    return value;
                }

                function __toNames(values) {
                    if (typeof names === "function") {
                        try { return names(values); } catch (e) {}
                    }
                    if (!Array.isArray(values)) return [];
                    return values.map(function(v) {
                        return typeof v === "string" ? v : ((v && (v.name || v.title)) || "");
                    }).filter(function(v) { return typeof v === "string" && !!v; });
                }

                function __pickImages(item) {
                    var pics = [].concat(
                        Array.isArray(item && item.titleContentImageInfo) ? item.titleContentImageInfo : [],
                        Array.isArray(item && item.imageInfo) ? item.imageInfo : []
                    );
                    var banner = pics.find(function(p) { return p && ["banner_and_static_bg_desktop", "bigpic", "landscape"].indexOf(p.type) !== -1; });
                    var portrait = pics.find(function(p) { return p && ["portrait_large", "portrait"].indexOf(p.type) !== -1; });
                    var logo = pics.find(function(p) { return p && p.type === "title_desktop"; });
                    return {
                        image: __resolveImg((banner && banner.url) || (pics[0] && pics[0].url) || ""),
                        poster: __resolveImg(portrait && portrait.url) || undefined,
                        logo: __resolveImg(logo && logo.url) || undefined
                    };
                }

                function __buildMeta(item, type, linkList, url) {
                    var imgs = __pickImages(item);
                    return {
                        title: (item && item.title) || "",
                        synopsis: (item && item.description) || "",
                        image: imgs.image,
                        poster: imgs.poster,
                        logo: imgs.logo,
                        imdbId: "",
                        type: type,
                        tags: __toNames(item && item.genres),
                        cast: __toNames(item && item.contributors),
                        rating: (item && item.rating != null) ? String(item.rating) : undefined,
                        linkList: linkList,
                        webUrl: url
                    };
                }

                async function __vegaFetchApiMeta(args, allowMovieFallback) {
                    var apiBase = (typeof API_URL === "string" && /^https?:\/\//i.test(API_URL))
                        ? API_URL.replace(/\/+$/, "")
                        : "";
                    if (!apiBase) return null;

                    var ctx = args && args.providerContext;
                    if (!ctx || !ctx.axios) return null;
                    var rawLink = String((args && args.link) || "");
                    var origin = __originOf(rawLink);
                    var url = __absUrl(rawLink, origin);
                    var id = __extractId(url, origin);
                    if (!id) return null;

                    var reqHeaders = Object.assign({}, ctx.commonHeaders || {});
                    if (origin) {
                        reqHeaders.Referer = origin + "/";
                        reqHeaders.Origin = origin;
                    }
                    var cfg = { headers: reqHeaders, signal: args && args.signal, timeout: 20000 };
                    var end = "$querySuffix";

                    var isExplicitMovie = /\/(?:movie|episode)\//i.test(url);
                    if (!isExplicitMovie) {
                        var item = null;
                        var seasons = [];
                        var seen = {};
                        function addSeason(sId, sTitle) {
                            if (!sId) return;
                            var key = String(sId);
                            if (seen[key]) return;
                            seen[key] = true;
                            seasons.push({ title: sTitle || ("Season " + (seasons.length + 1)), episodesLink: key });
                        }

                        try {
                            var colResp = await ctx.axios.get(apiBase + "/detail/collection?type=tvshow&id=" + encodeURIComponent(id) + "&" + end, cfg);
                            var colData = (colResp && colResp.data && colResp.data.data) || (colResp && colResp.data);
                            if (colData && colData.title) {
                                item = colData;
                                var tabs = Array.isArray(colData.tabs) ? colData.tabs : [];
                                for (var ti = 0; ti < tabs.length; ti++) {
                                    var containers = Array.isArray(tabs[ti] && tabs[ti].containers) ? tabs[ti].containers : [];
                                    for (var ci = 0; ci < containers.length; ci++) {
                                        var s = containers[ci];
                                        if (s && s.type === "season" && s.id) {
                                            addSeason(s.id, s.title || ("Season " + (s.sequence || (seasons.length + 1))));
                                        }
                                    }
                                }
                            }
                        } catch (e) {}

                        if (!seasons.length) {
                            try {
                                var sResp = await ctx.axios.get(apiBase + "/detail/tab/tvshowseasons?type=tvshow&id=" + encodeURIComponent(id) + "&" + end, cfg);
                                var sData = (sResp && sResp.data && sResp.data.data) || (sResp && sResp.data);
                                var sItems = (sData && Array.isArray(sData.items)) ? sData.items : [];
                                for (var si = 0; si < sItems.length; si++) {
                                    var it = sItems[si];
                                    if (it && it.id) {
                                        addSeason(it.id, it.title || it.name || ("Season " + (seasons.length + 1)));
                                    }
                                }
                            } catch (e) {}
                        }

                        if (!seasons.length && /\/season\//i.test(url)) {
                            try {
                                var epResp = await ctx.axios.get(apiBase + "/detail/tab/tvshowepisodes?type=season&id=" + encodeURIComponent(id) + "&sortOrder=0&device-density=2&userid=&" + end, cfg);
                                var epData = (epResp && epResp.data && epResp.data.data) || (epResp && epResp.data);
                                if (epData && Array.isArray(epData.items) && epData.items.length > 0) {
                                    addSeason(id, "Season 1");
                                }
                            } catch (e) {}
                        }

                        if (seasons.length > 0) {
                            if (!item) {
                                try {
                                    var path = new URL(url, origin || "https://localhost").pathname;
                                    var apiHost = new URL(apiBase).host.replace(/^api\./i, "");
                                    var seoResp = await ctx.axios.get("https://seo." + apiHost + "/v1/api/seo/get-url-details?url=" + encodeURIComponent(path) + "&" + end, cfg);
                                    var seoData = seoResp && seoResp.data && seoResp.data.data;
                                    if (seoData && !seoData.deleted) {
                                        item = Object.assign({}, seoData, seoData.source || {}, {
                                            title: (seoData.source && seoData.source.title) || seoData.display_title || seoData.title,
                                            imageInfo: (seoData.source && seoData.source.thumbnail_url) ? [{ type: "landscape", url: seoData.source.thumbnail_url }] : []
                                        });
                                    }
                                } catch (e) {}
                            }
                            if (item && item.title) {
                                return __buildMeta(item, "series", seasons, url);
                            }
                        }
                    }

                    if (allowMovieFallback || isExplicitMovie) {
                        try {
                            var videoType = /\/episode\//i.test(url) ? "episode" : "movie";
                            var vResp = await ctx.axios.get(apiBase + "/detail/video?type=" + videoType + "&id=" + encodeURIComponent(id) + "&" + end, cfg);
                            var vItem = (vResp && vResp.data && vResp.data.data) || (vResp && vResp.data);
                            if (vItem && vItem.title) {
                                return __buildMeta(vItem, "movie", [{ title: "Movie", directLinks: [{ title: "Full Movie", link: url, type: "movie" }] }], url);
                            }
                        } catch (e) {}
                    }
                    return null;
                }

                var __wrappedGetMeta = async function(args) {
                    var rawLink = String((args && args.link) || "");
                    if (/\/(?:tvshow|show|season|movie|episode)\//i.test(rawLink)) {
                        try {
                            var fastApiMeta = await __vegaFetchApiMeta(args, true);
                            if (fastApiMeta && fastApiMeta.linkList && fastApiMeta.linkList.length > 0) {
                                return fastApiMeta;
                            }
                        } catch (e) {}
                    }
                    try {
                        return await __origGetMeta.apply(this, arguments);
                    } catch (origErr) {
                        if (args && args.signal && args.signal.aborted) throw origErr;
                        try {
                            var fallbackMeta = await __vegaFetchApiMeta(args, true);
                            if (fallbackMeta && fallbackMeta.linkList && fallbackMeta.linkList.length > 0) {
                                return fallbackMeta;
                            }
                        } catch (fallbackErr) {}
                        throw origErr;
                    }
                };

                function __assignMeta(target, fn) {
                    if (!target || (typeof target !== 'object' && typeof target !== 'function')) return false;
                    try {
                        var desc = Object.getOwnPropertyDescriptor(target, 'getMeta');
                        if (!desc || desc.writable || desc.set) {
                            target.getMeta = fn;
                            return true;
                        }
                        if (desc.configurable) {
                            Object.defineProperty(target, 'getMeta', { value: fn, writable: true, configurable: true, enumerable: true });
                            return true;
                        }
                    } catch (e) {}
                    return false;
                }

                var assigned = false;
                if (typeof exports !== 'undefined' && exports && typeof exports.getMeta === 'function') {
                    assigned = __assignMeta(exports, __wrappedGetMeta) || assigned;
                }
                if (typeof module !== 'undefined' && module.exports) {
                    if (typeof module.exports === 'function') {
                        module.exports = __wrappedGetMeta;
                        assigned = true;
                    } else {
                        if (typeof module.exports.getMeta === 'function') {
                            if (!__assignMeta(module.exports, __wrappedGetMeta)) {
                                module.exports = Object.assign({}, module.exports, { getMeta: __wrappedGetMeta });
                            }
                            assigned = true;
                        }
                        if (module.exports.default) {
                            if (typeof module.exports.default === 'function') {
                                module.exports.default = __wrappedGetMeta;
                                assigned = true;
                            } else if (typeof module.exports.default.getMeta === 'function') {
                                if (!__assignMeta(module.exports.default, __wrappedGetMeta)) {
                                    module.exports.default = Object.assign({}, module.exports.default, { getMeta: __wrappedGetMeta });
                                }
                                assigned = true;
                            }
                        }
                        if (!assigned) {
                            __assignMeta(module.exports, __wrappedGetMeta);
                        }
                    }
                }
            })();
        """.trimIndent()

        return "$js\n$wrapper"
    }

    /**
     * Validates fetched/cached module or manifest text before storing or evaluating it.
     * Rejects blank text, NUL-filled/corrupted files, and HTML/XML error pages.
     */
    fun isValidJsModule(content: String): Boolean {
        if (content.isBlank()) return false
        if (content.indexOf('\u0000') >= 0) return false
        val trimmed = content.trimStart()
        return !trimmed.startsWith("<!doctype", ignoreCase = true) &&
            !trimmed.startsWith("<html", ignoreCase = true) &&
            !trimmed.startsWith("<head", ignoreCase = true) &&
            !trimmed.startsWith("<?xml", ignoreCase = true)
    }
}
