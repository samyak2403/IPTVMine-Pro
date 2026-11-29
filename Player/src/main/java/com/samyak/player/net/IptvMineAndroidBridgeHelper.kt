package com.samyak.player.net

import android.content.Context
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Shared Android HTTP, CookieJar/CookieManager, and WebView WAF-challenge helper
 * for IPTVMine provider bridges in both `:app` and `:television`.
 */
object IptvMineAndroidBridgeHelper {

    private const val TAG = "IptvMineBridgeHelper"
    private val httpThreadSeq = AtomicInteger(0)
    private val asyncHttpExecutor: ExecutorService = Executors.newFixedThreadPool(8) { r ->
        Thread(r, "vega-bridge-http-${httpThreadSeq.incrementAndGet()}").apply { isDaemon = true }
    }

    fun evictWafCookies(url: String) {
        try {
            val cm = CookieManager.getInstance()
            val trimmed = url.trim()
            cm.setCookie(trimmed, "cf_clearance=; Max-Age=0; path=/")
            cm.setCookie(trimmed, "__cf_bm=; Max-Age=0; path=/")
            val uri = runCatching { URI(trimmed) }.getOrNull()
            val scheme = uri?.scheme ?: "https"
            val host = uri?.host
            if (!host.isNullOrBlank()) {
                val root = "$scheme://$host/"
                cm.setCookie(root, "cf_clearance=; Max-Age=0; path=/")
                cm.setCookie(root, "__cf_bm=; Max-Age=0; path=/")
                cm.setCookie(trimmed, "cf_clearance=; Domain=.$host; Max-Age=0; path=/")
            }
            cm.flush()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to evict WAF cookies for $url: ${e.message}")
        }
    }

    fun getCookiesJson(url: String): String {
        if (!HttpSecurityUtils.isAllowedHttpUrl(url)) return "{}"
        return try {
            val cm = CookieManager.getInstance()
            val map = VegaCookieUtils.parseCookieHeaderToMap(cm.getCookie(url.trim()))
            JSONObject(map).toString()
        } catch (_: Exception) {
            "{}"
        }
    }

    fun kvKeysJson(context: Context): String {
        return try {
            val prefs = context.getSharedPreferences("vega_kv_store", Context.MODE_PRIVATE)
            JSONArray(prefs.all.keys.toList()).toString()
        } catch (_: Exception) {
            "[]"
        }
    }

    fun executeHttpFetch(
        httpClient: OkHttpClient,
        url: String,
        method: String,
        headersJson: String,
        bodyData: String?
    ): String {
        if (!HttpSecurityUtils.isAllowedHttpUrl(url)) {
            return errorResponseJson(url, 400, "Error: Disallowed or invalid URL")
        }

        val requestBuilder = try {
            Request.Builder().url(url.trim())
        } catch (e: Exception) {
            return errorResponseJson(url, 400, "Error: ${e.message}")
        }

        var contentTypeStr: String? = null
        var followRedirects = true

        try {
            val headers = JSONObject(headersJson)
            for (key in headers.keys()) {
                val value = headers.optString(key, "")
                if (key.equals("content-type", ignoreCase = true)) {
                    val sanitizedCt = HttpSecurityUtils.sanitizeHeaderEntry(key, value)
                    if (sanitizedCt != null) {
                        contentTypeStr = sanitizedCt.second
                        runCatching { requestBuilder.header(sanitizedCt.first, sanitizedCt.second) }
                    }
                    continue
                } else if (key.equals("x-max-redirects", ignoreCase = true) ||
                    key.equals("x-axios-max-redirects", ignoreCase = true)
                ) {
                    if (value.trim() == "0") {
                        followRedirects = false
                    }
                    continue
                }

                val safeHeader = HttpSecurityUtils.sanitizeHeaderEntry(key, value)
                if (safeHeader != null) {
                    runCatching { requestBuilder.header(safeHeader.first, safeHeader.second) }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse headers JSON: ${e.message}")
        }

        val finalMediaType = (contentTypeStr ?: "application/json; charset=utf-8").toMediaTypeOrNull()
        when {
            method.equals("POST", ignoreCase = true) ->
                requestBuilder.post((bodyData ?: "").toRequestBody(finalMediaType))
            method.equals("PUT", ignoreCase = true) ->
                requestBuilder.put((bodyData ?: "").toRequestBody(finalMediaType))
            method.equals("PATCH", ignoreCase = true) ->
                requestBuilder.patch((bodyData ?: "").toRequestBody(finalMediaType))
            method.equals("DELETE", ignoreCase = true) ->
                if (bodyData != null) requestBuilder.delete(bodyData.toRequestBody(finalMediaType))
                else requestBuilder.delete()
            method.equals("HEAD", ignoreCase = true) ->
                requestBuilder.head()
            else ->
                requestBuilder.get()
        }

        val callClient = if (!followRedirects) {
            httpClient.newBuilder().followRedirects(false).followSslRedirects(false).build()
        } else {
            httpClient
        }

        fun runCall(req: Request): Triple<Int, Map<String, String>, JSONObject> {
            return try {
                callClient.newCall(req).execute().use { response ->
                    val responseBody = response.body?.string() ?: ""
                    val responseHeaders = JSONObject()
                    val flatHeaders = linkedMapOf<String, String>()

                    for (name in response.headers.names()) {
                        val lowerName = name.lowercase()
                        val values = response.headers.values(name)
                        if (lowerName == "set-cookie") {
                            val cookieArr = JSONArray()
                            values.forEach { cookieArr.put(it) }
                            responseHeaders.put("set-cookie", cookieArr)
                            responseHeaders.put("Set-Cookie", cookieArr)
                        } else {
                            val singleVal = response.header(name).orEmpty()
                            flatHeaders[lowerName] = singleVal
                            responseHeaders.put(lowerName, singleVal)
                            responseHeaders.put(name, singleVal)
                        }
                    }

                    val result = JSONObject()
                    result.put("status", response.code)
                    result.put("body", responseBody)
                    result.put("headers", responseHeaders)
                    result.put("url", response.request.url.toString())
                    Triple(response.code, flatHeaders, result)
                }
            } catch (e: Exception) {
                Log.e(TAG, "HTTP fetch error: $url: ${e.message}")
                Triple(500, emptyMap(), errorResponseJsonObj(url, 500, "Error: ${e.message}"))
            }
        }

        val baseReq = requestBuilder.build()
        var (statusCode, respHeaders, resultJson) = runCall(baseReq)
        val initialBody = resultJson.optString("body", "")

        // Evict stale Cloudflare/WAF clearance cookies and retry cleanly without stale Cookie header
        if (statusCode == 431 || statusCode == 429 ||
            VegaCookieUtils.looksLikeWafChallenge(statusCode, respHeaders, initialBody)
        ) {
            evictWafCookies(url)
            val retryReq = baseReq.newBuilder().removeHeader("Cookie").removeHeader("cookie").build()
            val retry = runCall(retryReq)
            if (retry.first in 200..399) {
                resultJson = retry.third
            }
        }

        return resultJson.toString()
    }

    /**
     * Executes [executeHttpFetch] off the WebView JavaBridge thread so `Promise.all`
     * calls inside provider scrapers resolve in parallel rather than serially.
     */
    fun executeHttpFetchAsync(
        mainHandler: Handler,
        httpClient: OkHttpClient,
        reqId: String,
        url: String,
        method: String,
        headersJson: String,
        bodyData: String?,
        deliverJs: (String) -> Unit
    ) {
        asyncHttpExecutor.execute {
            val resultJson = try {
                executeHttpFetch(httpClient, url, method, headersJson, bodyData)
            } catch (e: Exception) {
                errorResponseJson(url, 500, "Error: ${e.message}")
            }
            val encoded = android.util.Base64.encodeToString(
                resultJson.toByteArray(Charsets.UTF_8),
                android.util.Base64.NO_WRAP
            )
            val safeId = reqId.replace("\\", "\\\\").replace("'", "\\'")
            val script = "window.__vegaOnHttpFetch && window.__vegaOnHttpFetch('$safeId', '$encoded');"
            mainHandler.post {
                deliverJs(script)
            }
        }
    }

    /**
     * Resolves `providerContext.openWebView(url, options)` using a real isolated Android WebView
     * when Cloudflare/JS challenges or `force=true` require browser JS execution, and syncs all
     * obtained cookies (including HttpOnly `cf_clearance`) back into Android `CookieManager`.
     */
    fun resolveOpenWebView(
        context: Context,
        mainHandler: Handler,
        httpClient: OkHttpClient,
        defaultUserAgent: String,
        url: String,
        optionsJson: String
    ): String {
        val options = VegaCookieUtils.parseWebViewOptions(optionsJson)
        val effectiveUserAgent = HttpSecurityUtils.sanitizeUserAgent(
            options.headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
                ?: defaultUserAgent
        ) ?: defaultUserAgent

        if (!HttpSecurityUtils.isAllowedHttpUrl(url)) {
            return buildWebViewResultJson("", "", emptyMap(), effectiveUserAgent, url)
        }

        val cookieManager = runCatching {
            CookieManager.getInstance().apply { setAcceptCookie(true) }
        }.getOrNull()

        if (options.force && !options.waitForCookie.isNullOrBlank()) {
            evictWafCookies(url)
        }

        // Fast HTTP shortcut when not forced and awaited cookie is already in jar
        if (!options.force && !options.waitForCookie.isNullOrBlank()) {
            val cachedCookieHeader = runCatching { cookieManager?.getCookie(url) }.getOrNull()
            if (VegaCookieUtils.hasCookie(cachedCookieHeader, options.waitForCookie)) {
                val quick = tryOkHttpFetch(httpClient, url, options.headers, effectiveUserAgent)
                if (quick != null && quick.first in 200..399 &&
                    !VegaCookieUtils.looksLikeWafChallenge(quick.first, quick.second, quick.third)
                ) {
                    val latestCookies = runCatching { cookieManager?.getCookie(quick.fourth) }.getOrNull().orEmpty()
                    val cookieMap = VegaCookieUtils.parseCookieHeaderToMap(latestCookies)
                    return buildWebViewResultJson(quick.third, latestCookies, cookieMap, effectiveUserAgent, quick.fourth)
                }
            }
        }

        // Guard against deadlock if somehow called on the main thread
        if (Looper.myLooper() == Looper.getMainLooper()) {
            val fallback = tryOkHttpFetch(httpClient, url, options.headers, effectiveUserAgent)
            val cookieStr = fallback?.let { runCatching { cookieManager?.getCookie(it.fourth) }.getOrNull() }.orEmpty()
            return buildWebViewResultJson(
                data = fallback?.third.orEmpty(),
                cookies = cookieStr,
                cookieMap = VegaCookieUtils.parseCookieHeaderToMap(cookieStr),
                userAgent = effectiveUserAgent,
                finalUrl = fallback?.fourth ?: url
            )
        }

        return runWebViewChallenge(
            context = context,
            mainHandler = mainHandler,
            cookieManager = cookieManager,
            url = url.trim(),
            options = options,
            effectiveUserAgent = effectiveUserAgent
        ) ?: run {
            val fallback = tryOkHttpFetch(httpClient, url, options.headers, effectiveUserAgent)
            val cookieStr = runCatching { cookieManager?.getCookie(fallback?.fourth ?: url) }.getOrNull().orEmpty()
            buildWebViewResultJson(
                data = fallback?.third.orEmpty(),
                cookies = cookieStr,
                cookieMap = VegaCookieUtils.parseCookieHeaderToMap(cookieStr),
                userAgent = effectiveUserAgent,
                finalUrl = fallback?.fourth ?: url
            )
        }
    }

    private fun runWebViewChallenge(
        context: Context,
        mainHandler: Handler,
        cookieManager: CookieManager?,
        url: String,
        options: VegaCookieUtils.WebViewChallengeOptions,
        effectiveUserAgent: String
    ): String? {
        val latch = CountDownLatch(1)
        val finished = AtomicBoolean(false)
        val pageFinishCount = AtomicInteger(0)
        val latestHtml = AtomicReference("")
        val latestUrl = AtomicReference(url)
        val wvRef = AtomicReference<WebView?>(null)
        val initialCookieVal = options.waitForCookie?.let { name ->
            runCatching { VegaCookieUtils.parseCookieHeaderToMap(cookieManager?.getCookie(url))[name] }.getOrNull()
        }

        val loadHeaders = linkedMapOf<String, String>()
        for ((k, v) in options.headers) {
            if (!k.equals("Cookie", ignoreCase = true) && !k.equals("User-Agent", ignoreCase = true)) {
                loadHeaders[k] = v
            }
        }

        val pollRunnable = object : Runnable {
            override fun run() {
                if (finished.get()) return
                val wv = wvRef.get() ?: return
                val curUrl = wv.url?.takeIf { it.startsWith("http", ignoreCase = true) } ?: latestUrl.get()
                latestUrl.set(curUrl)

                wv.evaluateJavascript("(function(){try{return document.documentElement?document.documentElement.outerHTML:'';}catch(e){return '';}})()") { raw ->
                    if (finished.get()) return@evaluateJavascript
                    val html = VegaCookieUtils.decodeEvaluateJavascriptString(raw)
                    if (html.isNotBlank()) {
                        latestHtml.set(html)
                    }
                    val cookieHeader = runCatching {
                        cookieManager?.getCookie(curUrl) ?: cookieManager?.getCookie(url)
                    }.getOrNull().orEmpty()
                    val cookieMap = VegaCookieUtils.parseCookieHeaderToMap(cookieHeader)
                    val waitName = options.waitForCookie
                    val hasTargetCookie = if (waitName.isNullOrBlank()) {
                        true
                    } else {
                        val currentVal = cookieMap[waitName]
                        !currentVal.isNullOrBlank() && (!options.force || currentVal != initialCookieVal)
                    }
                    val stillChallenge = VegaCookieUtils.looksLikeWafChallenge(200, emptyMap(), html)

                    if (pageFinishCount.get() > 0 && hasTargetCookie && !stillChallenge && html.isNotBlank()) {
                        if (finished.compareAndSet(false, true)) {
                            latch.countDown()
                        }
                    } else if (!finished.get()) {
                        mainHandler.postDelayed(this, 450L)
                    }
                }
            }
        }

        mainHandler.post {
            try {
                val wv = WebView(context.applicationContext)
                wvRef.set(wv)
                wv.settings.javaScriptEnabled = true
                wv.settings.domStorageEnabled = true
                wv.settings.databaseEnabled = true
                wv.settings.loadsImagesAutomatically = false
                wv.settings.userAgentString = effectiveUserAgent
                cookieManager?.let {
                    it.setAcceptCookie(true)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        it.setAcceptThirdPartyCookies(wv, true)
                    }
                }

                wv.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val target = request?.url?.toString() ?: return true
                        return !HttpSecurityUtils.isAllowedHttpUrl(target)
                    }

                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                        if (!loadedUrl.isNullOrBlank() && HttpSecurityUtils.isAllowedHttpUrl(loadedUrl)) {
                            latestUrl.set(loadedUrl)
                        }
                        pageFinishCount.incrementAndGet()
                    }

                    override fun onReceivedSslError(
                        view: WebView?,
                        handler: SslErrorHandler?,
                        error: SslError?
                    ) {
                        handler?.cancel()
                    }
                }

                if (loadHeaders.isEmpty()) {
                    wv.loadUrl(url)
                } else {
                    wv.loadUrl(url, loadHeaders)
                }
                mainHandler.postDelayed(pollRunnable, 450L)
            } catch (e: Exception) {
                Log.w(TAG, "Failed creating WAF WebView for $url: ${e.message}")
                if (finished.compareAndSet(false, true)) {
                    latch.countDown()
                }
            }
        }

        val timedOutResult = try {
            latch.await(options.timeoutMs, TimeUnit.MILLISECONDS)
            null
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        } finally {
            finished.set(true)
            mainHandler.post {
                mainHandler.removeCallbacks(pollRunnable)
                wvRef.getAndSet(null)?.let { wv ->
                    runCatching {
                        wv.stopLoading()
                        wv.loadUrl("about:blank")
                        wv.onPause()
                        wv.destroy()
                    }
                }
            }
        }
        @Suppress("UNUSED_VARIABLE")
        val unused = timedOutResult

        val finalUrl = latestUrl.get()
        val finalCookies = runCatching {
            cookieManager?.flush()
            cookieManager?.getCookie(finalUrl) ?: cookieManager?.getCookie(url)
        }.getOrNull().orEmpty()
        val finalHtml = latestHtml.get()

        return if (finalHtml.isNotBlank() || finalCookies.isNotBlank()) {
            buildWebViewResultJson(
                data = finalHtml,
                cookies = finalCookies,
                cookieMap = VegaCookieUtils.parseCookieHeaderToMap(finalCookies),
                userAgent = effectiveUserAgent,
                finalUrl = finalUrl
            )
        } else {
            null
        }
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private fun tryOkHttpFetch(
        httpClient: OkHttpClient,
        url: String,
        headers: Map<String, String>,
        userAgent: String
    ): Quadruple<Int, Map<String, String>, String, String>? {
        return try {
            val reqBuilder = Request.Builder().url(url.trim())
            var hasUa = false
            for ((k, v) in headers) {
                if (k.equals("User-Agent", ignoreCase = true)) {
                    hasUa = true
                    reqBuilder.header("User-Agent", userAgent)
                } else {
                    runCatching { reqBuilder.header(k, v) }
                }
            }
            if (!hasUa) {
                reqBuilder.header("User-Agent", userAgent)
            }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                val flatHeaders = linkedMapOf<String, String>()
                for (name in resp.headers.names()) {
                    flatHeaders[name.lowercase()] = resp.header(name).orEmpty()
                }
                Quadruple(resp.code, flatHeaders, body, resp.request.url.toString())
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun buildWebViewResultJson(
        data: String,
        cookies: String,
        cookieMap: Map<String, String>,
        userAgent: String,
        finalUrl: String
    ): String {
        return JSONObject().apply {
            put("data", data)
            put("cookies", cookies)
            put("cookie", cookies)
            put("cookieMap", JSONObject(cookieMap))
            put("userAgent", userAgent)
            put("url", finalUrl)
        }.toString()
    }

    private fun errorResponseJsonObj(url: String, status: Int, message: String): JSONObject =
        JSONObject().apply {
            put("status", status)
            put("body", message)
            put("headers", JSONObject())
            put("url", url)
        }

    private fun errorResponseJson(url: String, status: Int, message: String): String =
        errorResponseJsonObj(url, status, message).toString()
}
