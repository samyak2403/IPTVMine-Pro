package com.samyak.player.net

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Playback-scoped OkHttp CookieJar paired with an explicit-Cookie seeding interceptor.
 *
 * Why both:
 *  1) OkHttp's BridgeInterceptor overwrites any request-level `Cookie` header whenever `CookieJar.loadForRequest`
 *     returns cookies. Seeding explicit caller cookies into the jar before BridgeInterceptor runs ensures
 *     scraper-supplied `Cookie` headers survive while still letting 302 redirect `Set-Cookie` responses
 *     update or append cookies on redirect hops.
 *  2) Falls back cleanly to Android's `CookieManager` (where scraper/WebView WAF clearance cookies like
 *     `cf_clearance` are stored) when a stream doesn't override those cookie names.
 */
class PlayerCookieJar(
    private val systemCookieProvider: (String) -> String? = { url ->
        runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
    },
    private val wafCookieEvictor: (String) -> Unit = { url ->
        runCatching {
            val cm = CookieManager.getInstance()
            val cleanUrl = url.trim()
            for (name in WAF_COOKIE_NAMES) {
                cm.setCookie(cleanUrl, "$name=; Max-Age=0; path=/")
            }
            val parsed = cleanUrl.toHttpUrlOrNull()
            if (parsed != null) {
                val root = "${parsed.scheme}://${parsed.host}/"
                for (name in WAF_COOKIE_NAMES) {
                    cm.setCookie(root, "$name=; Max-Age=0; path=/")
                }
                for (domain in candidateWafCookieDomains(parsed.host)) {
                    for (name in WAF_COOKIE_NAMES) {
                        cm.setCookie(root, "$name=; Domain=$domain; Max-Age=0; path=/")
                    }
                }
            }
            cm.flush()
        }
    }
) : CookieJar {

    companion object {
        private val WAF_COOKIE_NAMES = setOf("cf_clearance", "__cf_bm")

        internal fun candidateWafCookieDomains(rawHost: String): List<String> {
            val host = rawHost.trim().lowercase(Locale.ROOT).trim('.')
            if (host.isEmpty() || host.all { it.isDigit() || it == '.' }) return emptyList()
            val parts = host.split('.').filter { it.isNotEmpty() }
            if (parts.size < 2) return emptyList()
            val domains = ArrayList<String>(parts.size - 1)
            for (i in 0..(parts.size - 2)) {
                domains.add(".${parts.subList(i, parts.size).joinToString(".")}")
            }
            return domains
        }
    }

    private val sessionCookies = ConcurrentHashMap<String, ConcurrentHashMap<String, Cookie>>()
    private val explicitCookies = ConcurrentHashMap<String, ConcurrentHashMap<String, Cookie>>()
    private val evictedWafHosts = ConcurrentHashMap.newKeySet<String>()

    /**
     * Application interceptor that seeds explicit `Cookie` header entries from the outgoing
     * request so OkHttp's `BridgeInterceptor` merges rather than clobbers them, and cleans out
     * empty explicit markers when no header was provided.
     */
    fun explicitCookieInterceptor(): Interceptor = Interceptor { chain ->
        val request = chain.request()
        val explicitHeader = request.header("Cookie")
        if (!explicitHeader.isNullOrBlank()) {
            seedExplicitCookies(request.url, explicitHeader)
        }
        chain.proceed(request)
    }

    internal fun seedExplicitCookies(url: HttpUrl, rawCookieHeader: String) {
        val pairs = VegaCookieUtils.parseCookieHeaderToMap(rawCookieHeader)
        if (pairs.isEmpty()) return
        val hostMap = explicitCookies.getOrPut(url.host.lowercase()) { ConcurrentHashMap() }
        for ((name, value) in pairs) {
            val built = runCatching {
                Cookie.Builder()
                    .name(name)
                    .value(value)
                    .hostOnlyDomain(url.host)
                    .path("/")
                    .build()
            }.getOrNull() ?: continue
            hostMap[name] = built
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val hostMap = sessionCookies.getOrPut(url.host.lowercase()) { ConcurrentHashMap() }
        val now = System.currentTimeMillis()
        for (cookie in cookies) {
            val domainKey = cookie.domain.lowercase()
            val targetMap = if (domainKey == url.host.lowercase()) {
                hostMap
            } else {
                sessionCookies.getOrPut(domainKey) { ConcurrentHashMap() }
            }
            if (cookie.expiresAt <= now) {
                targetMap.remove(cookie.name)
            } else {
                targetMap[cookie.name] = cookie
                if (cookie.name.lowercase(Locale.ROOT) in WAF_COOKIE_NAMES) {
                    evictedWafHosts.remove(url.host.lowercase(Locale.ROOT))
                    evictedWafHosts.remove(domainKey.trimStart('.'))
                }
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val merged = LinkedHashMap<String, Cookie>()
        val suppressSystemWaf = isWafEvictedForHost(url.host)

        // 1. System / WebView CookieManager (lowest priority; includes WAF cookies from scrapers)
        val systemHeader = systemCookieProvider(url.toString())
        if (!systemHeader.isNullOrBlank()) {
            for ((name, value) in VegaCookieUtils.parseCookieHeaderToMap(systemHeader)) {
                if (suppressSystemWaf && name.lowercase(Locale.ROOT) in WAF_COOKIE_NAMES) {
                    continue
                }
                runCatching {
                    Cookie.Builder()
                        .name(name)
                        .value(value)
                        .hostOnlyDomain(url.host)
                        .path("/")
                        .build()
                }.getOrNull()?.let { merged[name] = it }
            }
        }

        // 2. Explicit cookies passed in channel_headers / stream headers
        explicitCookies[url.host.lowercase()]?.values?.forEach { cookie ->
            if (cookie.matches(url)) {
                merged[cookie.name] = cookie
            }
        }

        // 3. Server Set-Cookie values captured during this playback session (highest priority)
        for ((_, domainMap) in sessionCookies) {
            val iterator = domainMap.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                val cookie = entry.value
                if (cookie.expiresAt <= now) {
                    iterator.remove()
                } else if (cookie.matches(url)) {
                    merged[cookie.name] = cookie
                }
            }
        }

        return merged.values.toList()
    }

    private fun isWafEvictedForHost(rawHost: String): Boolean {
        val host = rawHost.lowercase(Locale.ROOT).trim('.')
        return evictedWafHosts.any { evicted ->
            host == evicted || host.endsWith(".$evicted")
        }
    }

    fun evictWafCookies(url: String) {
        val parsed = url.trim().toHttpUrlOrNull()
        if (parsed != null) {
            evictedWafHosts.add(parsed.host.lowercase(Locale.ROOT))
        }
        for ((_, map) in sessionCookies) {
            WAF_COOKIE_NAMES.forEach { map.remove(it) }
        }
        for ((_, map) in explicitCookies) {
            WAF_COOKIE_NAMES.forEach { map.remove(it) }
        }
        wafCookieEvictor(url)
    }

    fun clearSession() {
        sessionCookies.clear()
        explicitCookies.clear()
        evictedWafHosts.clear()
    }
}
