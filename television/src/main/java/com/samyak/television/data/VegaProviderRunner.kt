package com.samyak.television.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.util.Log
import com.samyak.television.model.*
import com.samyak.television.utils.TitleUtils.cleanTitle
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class VegaProviderRunner(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var webView: WebView? = null
    @Volatile
    private var webViewReady = CompletableDeferred<Unit>()
    private val bridge = AndroidBridge()
    private val runnerMutex = Mutex()

    @Volatile
    private var currentUserAgent: String = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private val cookieJar = object : CookieJar {
        private val cookieManager = android.webkit.CookieManager.getInstance()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val urlString = url.toString()
            cookies.forEach { cookie ->
                cookieManager.setCookie(urlString, cookie.toString())
            }
            cookieManager.flush()
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val urlString = url.toString()
            val cookieString = cookieManager.getCookie(urlString) ?: ""
            if (cookieString.isEmpty()) return emptyList()
            
            val cookies = mutableListOf<Cookie>()
            val cookiePairs = cookieString.split(";")
            cookiePairs.forEach { pair ->
                val trimmed = pair.trim()
                if (trimmed.isNotEmpty()) {
                    try {
                        val cookie = Cookie.parse(url, trimmed)
                        if (cookie != null) {
                            cookies.add(cookie)
                        }
                    } catch (e: Exception) {
                        // Ignore
                    }
                }
            }
            return cookies
        }
    }

    private val appDns: Dns = com.samyak.player.dns.DnsPreferenceManager.getDns(context)

    private val httpClient: OkHttpClient = com.samyak.player.net.SharedPlayerHttpClient.newProviderClient(
        dns = appDns,
        cookieJar = cookieJar,
        defaultUserAgent = CHROME_USER_AGENT
    )

    companion object {
        private const val TAG = "VegaProviderRunner"
        private const val CHROME_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        private const val BASE_URL_CACHE_TTL_MS = 15 * 60 * 1000L
        private const val MODULE_CACHE_TTL_MS = 6 * 60 * 60 * 1000L

        private val sharedBaseUrls = java.util.concurrent.ConcurrentHashMap<String, String>()
        private val sharedBaseUrlsFetchedAt = java.util.concurrent.atomic.AtomicLong(0L)
        private val sharedBaseUrlsLock = Any()
        private val sharedFileCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()
    }

    private val baseUrls: MutableMap<String, String>
        get() = sharedBaseUrls
    private var baseUrlsFetched: Boolean
        get() = sharedBaseUrls.isNotEmpty() &&
            (System.currentTimeMillis() - sharedBaseUrlsFetchedAt.get()) < BASE_URL_CACHE_TTL_MS
        set(value) {
            sharedBaseUrlsFetchedAt.set(if (value) System.currentTimeMillis() else 0L)
        }
    private val baseUrlsLock: Any
        get() = sharedBaseUrlsLock

    private fun activeVegaProviderUrls(): List<String> = try {
        ProviderRepository(context).getProviders()
            .filter { it.isActive && it.safeType == ProviderType.VEGA }
            .map { it.url.trim() }
            .filter { it.isNotBlank() }
    } catch (_: Exception) {
        emptyList()
    }

    private fun firstActiveVegaRepoUrl(): String =
        activeVegaProviderUrls().firstOrNull().orEmpty()

    private fun buildBaseUrlCandidateSources(): List<String> {
        val sources = linkedSetOf<String>()
        for (rawUrl in activeVegaProviderUrls()) {
            val lowerPath = rawUrl.lowercase().substringBefore("?").substringBefore("#")
            if (lowerPath.endsWith(".json")) {
                sources.add(rawUrl)
            } else {
                val repo = resolveRepoUrl(rawUrl).removeSuffix("/")
                if (repo.isNotBlank()) {
                    sources.add("$repo/urls.json")
                    sources.add("$repo/modflix.json")
                    sources.add("$repo/movies.json")
                }
            }
        }
        return sources.toList()
    }

    private fun ensureBaseUrlsFetched() {
        if (baseUrlsFetched) return
        synchronized(baseUrlsLock) {
            if (baseUrlsFetched) return
            val sources = buildBaseUrlCandidateSources()
            if (sources.isEmpty()) return
            var loaded = false
            for (source in sources) {
                try {
                    val request = Request.Builder().url(source).build()
                    httpClient.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            val body = response.body?.string() ?: "{}"
                            val json = JSONObject(body)
                            for (key in json.keys()) {
                                try {
                                    val obj = json.getJSONObject(key)
                                    val url = obj.optString("url", "")
                                    if (url.isNotEmpty()) baseUrls[key] = url
                                } catch (_: Exception) { /* skip malformed entries */ }
                            }
                            if (baseUrls.isNotEmpty()) {
                                loaded = true
                                Log.d(TAG, "Loaded ${baseUrls.size} base URLs from $source")
                            }
                        } else {
                            Log.w(TAG, "modflix source returned ${response.code}: $source")
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to fetch modflix from $source: ${e.message}")
                }
                if (loaded) break
            }
            if (loaded) {
                baseUrlsFetched = true
            } else {
                Log.w(TAG, "All modflix sources failed")
            }
        }
    }

    init {
        mainHandler.post {
            setupWebView()
        }
    }

    private fun setupWebView() {
        val previousWebView = webView
        webView = null
        isCompatInjected = false
        loadedScrapers.clear()
        webViewReady = CompletableDeferred()

        // Safely destroy old webView if exists to avoid memory and execution leaks
        previousWebView?.let { oldWebView ->
            try {
                oldWebView.stopLoading()
                oldWebView.webViewClient = WebViewClient()
                oldWebView.clearHistory()
                try { oldWebView.clearCache(true) } catch (e: Exception) { Log.w(TAG, "clearCache error: ${e.message}") }
                oldWebView.onPause()
                oldWebView.destroy()
            } catch (e: Exception) {
                Log.w(TAG, "Error destroying old WebView: ${e.message}")
            }
        }

        val webViewInstance = WebView(context.applicationContext)
        webViewInstance.settings.javaScriptEnabled = true
        webViewInstance.settings.domStorageEnabled = true
        webViewInstance.settings.allowContentAccess = true
        webViewInstance.settings.mediaPlaybackRequiresUserGesture = false
        webViewInstance.addJavascriptInterface(bridge, "AndroidBridge")
        webViewInstance.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                if (webView !== view) return
                Log.d(TAG, "Headless WebView loaded: $url")
                isCompatInjected = true
                webViewReady.complete(Unit)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                return true
            }

            @Suppress("DeprecatedCallableMember")
            override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                if (webView !== view) return
                Log.w(TAG, "WebView load error: $description")
                webViewReady.complete(Unit)
            }

            override fun onReceivedSslError(view: WebView?, handler: android.webkit.SslErrorHandler?, error: android.net.http.SslError?) {
                Log.w(TAG, "WebView SSL error: $error")
                handler?.cancel()
                if (webView !== view) return
                webViewReady.complete(Unit)
            }

            override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                if (webView !== view) return true
                val didCrash = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    detail?.didCrash() ?: false
                } else {
                    true
                }
                Log.w(TAG, "Headless WebView render process gone (didCrash=$didCrash). Recovering WebView...")
                isCompatInjected = false
                loadedScrapers.clear()
                bridge.clearPendingCallbacks()
                mainHandler.post {
                    setupWebView()
                }
                return true
            }
        }
        webViewInstance.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage?): Boolean {
                if (consoleMessage != null) {
                    val msg = "[WebView Console] ${consoleMessage.message()} -- From line ${consoleMessage.lineNumber()} of ${consoleMessage.sourceId()}"
                    if (consoleMessage.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                        Log.e(TAG, msg)
                    } else if (consoleMessage.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.WARNING) {
                        Log.w(TAG, msg)
                    } else {
                        Log.d(TAG, msg)
                    }
                }
                return true
            }
        }
        
        val initHtml = """
            <!DOCTYPE html>
            <html>
            <head>
                <script>
                    ${getCompatJs()}
                    console.log("Headless JS environment ready with providerContext");
                </script>
            </head>
            <body></body>
            </html>
        """.trimIndent()
        webView = webViewInstance
        webViewInstance.loadDataWithBaseURL("https://raw.githubusercontent.com/", initHtml, "text/html", "UTF-8", null)
    }

    private suspend fun awaitWebViewReady() {
        try {
            withTimeout(15_000) { webViewReady.await() }
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "WebView readiness gate timed out after 15s, proceeding with evaluation")
            webViewReady.complete(Unit)
        }
    }

    // Helper to evaluate JS and await the result cleanly without wiping loaded scrapers on JS script errors
    private suspend fun evalJsAsync(jsCode: String): String {
        val deferred = CompletableDeferred<String>()
        val callbackId = bridge.registerCallback(deferred)
        val processedJs = jsCode.replace("__CALLBACK_ID__", callbackId)

        val wrappedJs = """
            (async function() {
                try {
                    $processedJs
                } catch(err) {
                    console.error("JS Error:", err);
                    window.AndroidBridge.onError('$callbackId', err.message || err.toString());
                }
            })();
        """.trimIndent()

        awaitWebViewReady()

        withContext(Dispatchers.Main) {
            if (webView == null) {
                setupWebView()
                withContext(Dispatchers.Default) {
                    awaitWebViewReady()
                }
            }
            webView?.evaluateJavascript(wrappedJs, null)
        }

        return try {
            withTimeout(30_000) { deferred.await() }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "JS evaluation timed out after 30s, resetting WebView for clean reload")
            bridge.removeCallback(callbackId)
            deferred.cancel()
            withContext(Dispatchers.Main) {
                setupWebView()
            }
            throw Exception("JS evaluation timed out", e)
        } catch (e: Exception) {
            bridge.removeCallback(callbackId)
            deferred.cancel()
            throw e
        }
    }

    private suspend fun evalJsWithWebViewRecovery(
        repoUrl: String,
        providerValue: String,
        requireEpisodes: Boolean = false,
        jsCode: String
    ): String {
        return try {
            evalJsAsync(jsCode)
        } catch (e: Exception) {
            if (!isCompatInjected) {
                Log.w(TAG, "WebView reset during call for $providerValue; reloading scraper and retrying once")
                loadScraperInternal(repoUrl, providerValue, requireEpisodes)
                evalJsAsync(jsCode)
            } else {
                throw e
            }
        }
    }

    private suspend fun evalJsDirect(jsCode: String) {
        awaitWebViewReady()
        withContext(Dispatchers.Main) {
            if (webView == null) {
                setupWebView()
                withContext(Dispatchers.Default) {
                    awaitWebViewReady()
                }
            }
            webView?.evaluateJavascript(jsCode, null)
        }
    }

    fun resolveRepoUrl(input: String): String =
        com.samyak.player.net.VegaCookieUtils.resolveVegaRepoUrl(input)

    private val scraperCacheDir by lazy {
        java.io.File(context.cacheDir, "vega_scraper_cache").apply { mkdirs() }
    }

    private fun getCacheFileForUrl(url: String): java.io.File {
        val hash = try {
            val md = java.security.MessageDigest.getInstance("MD5")
            val digest = md.digest(url.toByteArray())
            digest.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            url.replace("[^a-zA-Z0-9]".toRegex(), "_").takeLast(64)
        }
        return java.io.File(scraperCacheDir, "mod_$hash.js")
    }

    private suspend fun fetchFile(fileUrl: String): String {
        val now = System.currentTimeMillis()
        val memCached = sharedFileCache[fileUrl]
        if (memCached != null && (now - memCached.second) < MODULE_CACHE_TTL_MS && memCached.first.isNotBlank()) {
            return memCached.first
        }

        val cacheFile = getCacheFileForUrl(fileUrl)
        if (cacheFile.exists() && cacheFile.length() > 0 && (now - cacheFile.lastModified() < MODULE_CACHE_TTL_MS)) {
            try {
                val cached = cacheFile.readText()
                if (cached.isNotBlank()) {
                    sharedFileCache[fileUrl] = cached to cacheFile.lastModified()
                    return cached
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to read cache for $fileUrl: ${e.message}")
            }
        }

        val request = Request.Builder().url(fileUrl).build()
        return withContext(Dispatchers.IO) {
            try {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        if (cacheFile.exists() && cacheFile.length() > 0) {
                            Log.w(TAG, "Fetch $fileUrl returned ${response.code}, using disk cache fallback")
                            return@withContext cacheFile.readText().also {
                                if (it.isNotBlank()) sharedFileCache[fileUrl] = it to System.currentTimeMillis()
                            }
                        }
                        throw Exception("Failed to fetch $fileUrl: code ${response.code}")
                    }
                    val body = response.body?.string() ?: ""
                    if (body.isNotBlank()) {
                        sharedFileCache[fileUrl] = body to System.currentTimeMillis()
                        try {
                            cacheFile.writeText(body)
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to write scraper cache for $fileUrl: ${e.message}")
                        }
                    }
                    body
                }
            } catch (e: Exception) {
                if (cacheFile.exists() && cacheFile.length() > 0) {
                    Log.w(TAG, "Fetch $fileUrl failed (${e.message}), using disk cache fallback")
                    return@withContext cacheFile.readText().also {
                        if (it.isNotBlank()) sharedFileCache[fileUrl] = it to System.currentTimeMillis()
                    }
                }
                throw e
            }
        }
    }

    @Volatile
    private var isCompatInjected = false

    private fun getCompatJs(): String =
        com.samyak.player.net.VegaCompatJs.buildCompatJs(CHROME_USER_AGENT, isTv = true)

    private suspend fun injectCompatibilityLayer() {
        if (isCompatInjected) {
            try {
                val check = evalJsAsync("""
                    const exists = (typeof window.providerContext !== 'undefined' && !!window.providerContext && !!window.providerContext.axios);
                    window.AndroidBridge.onResult('__CALLBACK_ID__', exists ? '1' : '0');
                """.trimIndent())
                if (check == "1") return
            } catch (e: Exception) {
                // Check failed, re-inject below
            }
        }

        val compatJs = getCompatJs()
        evalJsAsync(compatJs + "\nwindow.AndroidBridge.onResult('__CALLBACK_ID__', 'ok');")
        isCompatInjected = true
    }

    private fun toJsDelivrMirror(rawGithubUrl: String): String? {
        val match = Regex(
            "^https?://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/(?:refs/heads/)?([^/]+)/?$",
            RegexOption.IGNORE_CASE
        ).find(rawGithubUrl.trim().removeSuffix("/")) ?: return null
        val (owner, repo, branch) = match.destructured
        return "https://cdn.jsdelivr.net/gh/$owner/$repo@$branch"
    }

    private fun buildRepoUrlsFromResolved(resolvedRepo: String): List<String> {
        val trimmed = resolvedRepo.trim().removeSuffix("/")
        if (trimmed.isBlank()) return emptyList()
        val cleanRoot = if (trimmed.lowercase().substringBefore("?").substringBefore("#").endsWith(".json")) {
            trimmed.substringBeforeLast("/", "").removeSuffix("/")
        } else {
            trimmed
        }
        if (cleanRoot.isBlank()) return emptyList()
        val candidates = linkedSetOf<String>()
        candidates.add(cleanRoot)
        toJsDelivrMirror(cleanRoot)?.let { candidates.add(it) }
        return candidates.toList()
    }

    private fun buildRepoUrls(repoUrl: String): List<String> {
        val candidates = linkedSetOf<String>()
        candidates.addAll(buildRepoUrlsFromResolved(resolveRepoUrl(repoUrl)))
        for (active in activeVegaProviderUrls()) {
            candidates.addAll(buildRepoUrlsFromResolved(resolveRepoUrl(active)))
        }
        return candidates.toList()
    }

    private val loadedScrapers = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val missingEpisodesModules = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private suspend fun loadScraperInternal(
        repoUrl: String,
        providerValue: String,
        requireEpisodes: Boolean = false
    ) {
        val escapedProviderValue = providerValue
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\r", "\\r")
            .replace("\n", "\\n")
        val resolvedRepo = resolveRepoUrl(repoUrl).ifBlank { resolveRepoUrl(firstActiveVegaRepoUrl()) }
        if (resolvedRepo.isBlank()) {
            Log.w(TAG, "No Vega repository URL configured for $providerValue")
            return
        }
        val cacheKey = "${resolvedRepo}::${providerValue}"
        val checkEpisodes = requireEpisodes && !missingEpisodesModules.contains(cacheKey)
        if (loadedScrapers.contains(cacheKey)) {
            val isActuallyLoaded = try {
                val check = evalJsAsync("""
                    const m = (typeof window.vegaModules !== 'undefined') ? window.vegaModules['$escapedProviderValue'] : null;
                    const epLoaded = !${checkEpisodes} || !!(m && m['episodes']);
                    const isReady = !!m && (!!m['catalog'] || !!m['posts']) && !!m['stream'] && epLoaded;
                    window.AndroidBridge.onResult('__CALLBACK_ID__', isReady ? '1' : '0');
                """.trimIndent())
                check == "1"
            } catch (e: Exception) {
                false
            }

            if (isActuallyLoaded) {
                evalJsDirect("""
                    if (typeof window.providerContext === 'undefined') { window.providerContext = {}; }
                    window.providerContext.providerValue = '$escapedProviderValue';
                """.trimIndent())
                return
            } else {
                Log.w(TAG, "Scraper $providerValue missing required modules from JS runtime. Reloading...")
                loadedScrapers.remove(cacheKey)
            }
        }
        
        withContext(Dispatchers.IO) { ensureBaseUrlsFetched() }

        injectCompatibilityLayer()
        evalJsDirect("""
            if (typeof window.providerContext === 'undefined') { window.providerContext = {}; }
            window.providerContext.providerValue = '$escapedProviderValue';
        """.trimIndent())
        
        val reposToTry = buildRepoUrls(resolvedRepo)

        val modules = listOf("catalog", "posts", "meta", "stream", "episodes")
        val fetchedModules = coroutineScope {
            modules.map { module ->
                async(Dispatchers.IO) {
                    var js: String? = null
                    var lastErr: Exception? = null
                    var anyNon404Failure = false
                    for (repo in reposToTry) {
                        try {
                            val fileUrl = "$repo/dist/$providerValue/$module.js"
                            val content = fetchFile(fileUrl)
                            if (content.isNotBlank()) {
                                js = content
                                break
                            }
                        } catch (e: Exception) {
                            lastErr = e
                            if (e.message?.contains("code 404") != true) {
                                anyNon404Failure = true
                            }
                        }
                    }
                    Triple(module, js, Pair(lastErr, anyNon404Failure))
                }
            }.awaitAll()
        }

        val batchJs = StringBuilder()
        val pendingLoaded = mutableListOf<String>()
        for ((module, rawJs, errInfo) in fetchedModules) {
            val (lastErr, anyNon404Failure) = errInfo
            var js = rawJs
            if (js == null) {
                if (module == "episodes" && !anyNon404Failure) {
                    missingEpisodesModules.add(cacheKey)
                }
                if (lastErr?.message?.contains("code 404") == true) {
                    Log.d(TAG, "Module $module not found for $providerValue (optional)")
                } else {
                    Log.w(TAG, "Failed to load module $module for $providerValue: ${lastErr?.message}")
                }
                continue
            }
            if (module == "episodes") {
                missingEpisodesModules.remove(cacheKey)
            }

            try {
                if (providerValue.equals("vega", ignoreCase = true) && module == "stream") {
                    js = patchVegaStreamJs(js)
                }
                if (providerValue.equals("vega", ignoreCase = true) && module == "meta") {
                    js = patchVegaMetaJs(js)
                }
                if ((providerValue.equals("hdhub", ignoreCase = true) || providerValue.equals("hdhub4u", ignoreCase = true)) && module == "meta") {
                    js = patchHdhubMetaJs(js)
                }
                if ((providerValue.equals("hdhub", ignoreCase = true) || providerValue.equals("hdhub4u", ignoreCase = true)) && module == "stream") {
                    js = patchHdhubStreamJs(js)
                }
                if (providerValue.contains("netflixMirror", ignoreCase = true) || providerValue.contains("netmirror", ignoreCase = true)) {
                    js = patchNetmirrorJs(js)
                }
                if (module == "meta" && (
                    providerValue.contains("torrentio", ignoreCase = true) ||
                        providerValue.contains("everything", ignoreCase = true) ||
                        js.contains("CINEMETA_BASE_URL", ignoreCase = true) ||
                        js.contains("cinemeta", ignoreCase = true)
                    )
                ) {
                    js = patchCinemetaMetaJs(js)
                }
                if (providerValue.equals("kissKh", ignoreCase = true) && module == "posts") {
                    js = patchKissKhPostsJs(js)
                }
                if (providerValue.equals("movieBoxWeb", ignoreCase = true) && module == "stream") {
                    js = patchMovieBoxWebStreamJs(js)
                }
                if (module == "meta") {
                    js = com.samyak.player.net.VegaCookieUtils.patchCollectionMetaJs(js)
                }
                val escapedModule = module.replace("\\", "\\\\").replace("'", "\\'")
                val base64Js = android.util.Base64.encodeToString(js.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
                batchJs.append("window.__vegaExecModule('")
                    .append(escapedProviderValue)
                    .append("', '")
                    .append(escapedModule)
                    .append("', '")
                    .append(base64Js)
                    .append("');\n")
                pendingLoaded.add(module)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to prepare module $module: ${e.message}")
            }
        }
        if (batchJs.isNotEmpty()) {
            try {
                evalJsAsync(batchJs.toString() + "window.AndroidBridge.onResult('__CALLBACK_ID__', 'ok');")
                Log.d(TAG, "Loaded modules in parallel for $providerValue: $pendingLoaded")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to evaluate module batch for $providerValue: ${e.message}")
            }
        }
        loadedScrapers.add("${resolvedRepo}::${providerValue}")
    }

    suspend fun loadScraper(repoUrl: String, providerValue: String) = runnerMutex.withLock {
        loadScraperInternal(repoUrl, providerValue)
    }

    suspend fun fetchManifest(repoUrl: String): List<VegaProvider> {
        val resolvedRepo = resolveRepoUrl(repoUrl).ifBlank { resolveRepoUrl(firstActiveVegaRepoUrl()) }
        val reposToTry = listOf(resolvedRepo)

        var lastException: Exception? = null
        for (repo in reposToTry) {
            try {
                val url = "$repo/manifest.json"
                val request = Request.Builder().url(url).build()
                val jsonText = withContext(Dispatchers.IO) {
                    httpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) throw Exception("Failed to fetch manifest from $url: code ${response.code}")
                        response.body?.string() ?: "[]"
                    }
                }
                val arr = JSONArray(jsonText)
                val list = mutableListOf<VegaProvider>()
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    list.add(VegaProvider(
                        display_name = item.optString("display_name", ""),
                        value = item.optString("value", ""),
                        version = item.optString("version", ""),
                        icon = item.optString("icon", ""),
                        type = item.optString("type", "global"),
                        disabled = item.optBoolean("disabled", false)
                    ))
                }
                if (list.isNotEmpty()) {
                    Log.d(TAG, "Successfully fetched ${list.size} providers from $repo")
                    return list
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to fetch manifest from $repo: ${e.message}")
                lastException = e
            }
        }
        throw lastException ?: Exception("Failed to fetch manifest from all sources")
    }

    private suspend fun getCatalogInternal(repoUrl: String, providerValue: String): Pair<List<VegaCatalog>, List<VegaCatalog>> {
        loadScraperInternal(repoUrl, providerValue)
        val jsCode = """
            window.providerGlobal = window.__vegaGetProviderGlobal('$providerValue');
            const localContext = window.__vegaMakeLocalContext('$providerValue');
            var mod = (window.vegaModules['$providerValue'] || {})['catalog'] || {};
            async function getCatData() {
                var c = [];
                var g = [];
                if (typeof mod === 'function') {
                    try { var res = await mod({ providerContext: localContext, signal: window.__vegaCreateSignal() }); if (res) { c = res.catalog || []; g = res.genres || []; } } catch(e){}
                } else if (mod) {
                    if (typeof mod.getCatalog === 'function') {
                        try { var res = await mod.getCatalog({ providerContext: localContext, signal: window.__vegaCreateSignal() }); if (res) { c = res.catalog || []; g = res.genres || []; } } catch(e){}
                    } else if (mod.default && typeof mod.default.getCatalog === 'function') {
                        try { var res = await mod.default.getCatalog({ providerContext: localContext, signal: window.__vegaCreateSignal() }); if (res) { c = res.catalog || []; g = res.genres || []; } } catch(e){}
                    } else {
                        c = mod.catalog || (mod.default && mod.default.catalog) || [];
                        g = mod.genres || (mod.default && mod.default.genres) || [];
                    }
                }
                return { catalog: Array.isArray(c) ? c : [], genres: Array.isArray(g) ? g : [] };
            }
            getCatData().then(function(res) {
                window.AndroidBridge.onResult('__CALLBACK_ID__', JSON.stringify(res));
            }).catch(function(e) {
                window.AndroidBridge.onResult('__CALLBACK_ID__', JSON.stringify({ catalog: [], genres: [] }));
            });
        """.trimIndent()
        
        val jsonStr = evalJsWithWebViewRecovery(repoUrl, providerValue, jsCode = jsCode)
        val obj = JSONObject(jsonStr)
        val catalogArr = obj.getJSONArray("catalog")
        val genresArr = obj.getJSONArray("genres")
        
        val catalog = mutableListOf<VegaCatalog>()
        for (i in 0 until catalogArr.length()) {
            val item = catalogArr.getJSONObject(i)
            catalog.add(VegaCatalog(item.getString("title"), item.optString("filter", "")))
        }
        
        val genres = mutableListOf<VegaCatalog>()
        for (i in 0 until genresArr.length()) {
            val item = genresArr.getJSONObject(i)
            genres.add(VegaCatalog(item.getString("title"), item.optString("filter", "")))
        }
        
        return Pair(catalog, genres)
    }

    suspend fun getCatalog(repoUrl: String, providerValue: String): Pair<List<VegaCatalog>, List<VegaCatalog>> = runnerMutex.withLock {
        getCatalogInternal(repoUrl, providerValue)
    }

    suspend fun getPosts(repoUrl: String, providerValue: String, filter: String, page: Int): List<VegaPost> = runnerMutex.withLock {
        loadScraperInternal(repoUrl, providerValue)
        var actualFilter = filter
        if (actualFilter.isBlank()) {
            try {
                val (catalog, _) = getCatalogInternal(repoUrl, providerValue)
                val defaultFilter = catalog.firstOrNull()?.filter
                if (!defaultFilter.isNullOrBlank()) {
                    actualFilter = defaultFilter
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error resolving default catalog filter for $providerValue: ${e.message}")
            }
        }
        if (actualFilter.isBlank()) {
            actualFilter = when (providerValue) {
                "autoEmbed" -> "/top/catalog/movie/top.json"
                "kissKh" -> "/api/DramaList/List?type=0&sub=0&country=0&status=0&order=2"
                "drive" -> ""
                else -> ""
            }
        }
        // Escape backslashes first, then single quotes in filter to prevent JS syntax error
        val safeFilter = actualFilter.replace("\\", "\\\\").replace("'", "\\'")
        val jsCode = """
            try {
                if (!window.providerContext) {
                    window.providerContext = {};
                }
                const mod = (window.vegaModules && window.vegaModules['$providerValue']) ? window.vegaModules['$providerValue']['posts'] : null;
                if (!mod) {
                    window.AndroidBridge.onResult('__CALLBACK_ID__', '[]');
                    return;
                }
                let fn = null;
                if (typeof mod === 'function') {
                    fn = mod;
                } else if (mod) {
                    if (typeof mod.getPosts === 'function') {
                        fn = mod.getPosts;
                    } else if (mod.default && typeof mod.default === 'function') {
                        fn = mod.default;
                    } else if (mod.default && typeof mod.default.getPosts === 'function') {
                        fn = mod.default.getPosts;
                    } else if (typeof mod.default === 'object' && mod.default) {
                        fn = mod.default.getPosts || mod.default;
                    } else {
                        fn = mod;
                    }
                }
                if (typeof fn !== 'function') {
                    window.AndroidBridge.onResult('__CALLBACK_ID__', '[]');
                    return;
                }
                let resolvedFilter = '$safeFilter';
                if (!resolvedFilter) {
                    try {
                        const catMod = (window.vegaModules && window.vegaModules['$providerValue']) ? window.vegaModules['$providerValue']['catalog'] : null;
                        const catList = (catMod && (catMod.catalog || (catMod.default && catMod.default.catalog))) || [];
                        if (Array.isArray(catList) && catList.length > 0 && catList[0] && catList[0].filter) {
                            resolvedFilter = catList[0].filter;
                        }
                    } catch(e) {}
                }
                window.providerGlobal = window.__vegaGetProviderGlobal('$providerValue');
                const localContext = window.__vegaMakeLocalContext('$providerValue');
                const res = await fn({ filter: resolvedFilter, page: $page, provider: '$providerValue', providerValue: '$providerValue', signal: window.__vegaCreateSignal(), providerContext: localContext });
                window.AndroidBridge.onResult('__CALLBACK_ID__', JSON.stringify(res || []));
            } catch(e) {
                console.error("Error in getPosts:", e);
                window.AndroidBridge.onError('__CALLBACK_ID__', e.stack || e.message || e.toString());
            }
        """.trimIndent()
        
        val jsonStr = evalJsWithWebViewRecovery(repoUrl, providerValue, jsCode = jsCode)
        val arr = JSONArray(jsonStr)
        val posts = mutableListOf<VegaPost>()
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            posts.add(VegaPost(
                title = cleanTitle(item.optString("title", "")),
                link = item.optString("link", ""),
                image = item.optString("image", ""),
                aspectRatio = item.optDouble("aspectRatio", Double.NaN)
                    .takeIf { it.isFinite() && it > 0.0 }
                    ?.toFloat()
            ))
        }
        posts
    }

    suspend fun getSearchPosts(repoUrl: String, providerValue: String, query: String, page: Int): List<VegaPost> = runnerMutex.withLock {
        loadScraperInternal(repoUrl, providerValue)
        val quotedQuery = JSONObject.quote(query)
        val jsCode = """
            try {
                if (!window.providerContext) {
                    window.providerContext = {};
                }
                const mod = (window.vegaModules && window.vegaModules['$providerValue']) ? window.vegaModules['$providerValue']['posts'] : null;
                let fn = null;
                let isSearchPosts = true;
                if (mod) {
                    if (typeof mod.getSearchPosts === 'function') {
                        fn = mod.getSearchPosts;
                    } else if (mod.default && typeof mod.default.getSearchPosts === 'function') {
                        fn = mod.default.getSearchPosts;
                    } else if (typeof mod.getPosts === 'function') {
                        fn = mod.getPosts;
                        isSearchPosts = false;
                    } else if (mod.default && typeof mod.default.getPosts === 'function') {
                        fn = mod.default.getPosts;
                        isSearchPosts = false;
                    } else if (mod.default && typeof mod.default === 'function') {
                        fn = mod.default;
                    }
                }
                if (fn) {
                    window.providerGlobal = window.__vegaGetProviderGlobal('$providerValue');
                    const localContext = window.__vegaMakeLocalContext('$providerValue');
                    const queryStr = $quotedQuery;
                    const args = isSearchPosts
                        ? { searchQuery: queryStr, page: $page, providerValue: '$providerValue', signal: window.__vegaCreateSignal(), providerContext: localContext }
                        : { filter: queryStr, page: $page, providerValue: '$providerValue', signal: window.__vegaCreateSignal(), providerContext: localContext };
                    const res = await fn(args);
                    window.AndroidBridge.onResult('__CALLBACK_ID__', JSON.stringify(res || []));
                } else {
                    window.AndroidBridge.onResult('__CALLBACK_ID__', '[]');
                }
            } catch(e) {
                console.error("Error in getSearchPosts:", e);
                window.AndroidBridge.onError('__CALLBACK_ID__', e.stack || e.message || e.toString());
            }
        """.trimIndent()
        
        val jsonStr = evalJsWithWebViewRecovery(repoUrl, providerValue, jsCode = jsCode)
        val arr = JSONArray(jsonStr)
        val posts = mutableListOf<VegaPost>()
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            posts.add(VegaPost(
                title = cleanTitle(item.optString("title", "")),
                link = item.optString("link", ""),
                image = item.optString("image", ""),
                aspectRatio = item.optDouble("aspectRatio", Double.NaN)
                    .takeIf { it.isFinite() && it > 0.0 }
                    ?.toFloat()
            ))
        }
        posts
    }

    suspend fun getMeta(repoUrl: String, providerValue: String, link: String): VegaMeta = runnerMutex.withLock {
        loadScraperInternal(repoUrl, providerValue)
        val safeLink = link
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\r", "\\r")
            .replace("\n", "\\n")
        val escapedPV = providerValue
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\r", "\\r")
            .replace("\n", "\\n")
        val jsCode = """
            try {
                if (!window.providerContext) {
                    window.providerContext = {};
                }
                const mod = (window.vegaModules && window.vegaModules['$escapedPV']) ? window.vegaModules['$escapedPV']['meta'] : null;
                let fn = null;
                if (typeof mod === 'function') {
                    fn = mod;
                } else if (mod) {
                    if (typeof mod.getMeta === 'function') {
                        fn = mod.getMeta;
                    } else if (mod.default && typeof mod.default === 'function') {
                        fn = mod.default;
                    } else if (mod.default && typeof mod.default.getMeta === 'function') {
                        fn = mod.default.getMeta;
                    } else if (typeof mod.default === 'object' && mod.default) {
                        fn = mod.default.getMeta || mod.default;
                    } else {
                        fn = mod;
                    }
                }
                if (!fn) {
                    window.AndroidBridge.onResult('__CALLBACK_ID__', '{}');
                    return;
                }
                window.providerGlobal = window.__vegaGetProviderGlobal('$escapedPV');
                const localContext = window.__vegaMakeLocalContext('$escapedPV');
                const res = await fn({ link: '$safeLink', provider: '$escapedPV', providerValue: '$escapedPV', signal: window.__vegaCreateSignal(), providerContext: localContext });
                window.AndroidBridge.onResult('__CALLBACK_ID__', JSON.stringify(res || {}));
            } catch(e) {
                console.error("Error in getMeta:", e);
                window.AndroidBridge.onError('__CALLBACK_ID__', e.stack || e.message || e.toString());
            }
        """.trimIndent()
        
        val jsonStr = try {
            evalJsWithWebViewRecovery(repoUrl, providerValue, jsCode = jsCode)
        } catch (e: Exception) {
            val imdbMatch = Regex("tt\\d+").find(link)
            if (imdbMatch != null && (providerValue.contains("torrentio", ignoreCase = true) || providerValue.contains("everything", ignoreCase = true))) {
                Log.w(TAG, "getMeta failed for $providerValue, providing fallback VegaMeta: ${e.message}")
                val imdbId = imdbMatch.value
                val isSeries = link.contains("series", ignoreCase = true)
                val type = if (isSeries) "series" else "movie"
                val payload = JSONObject().apply {
                    put("title", imdbId)
                    put("imdbId", imdbId)
                    put("type", type)
                }.toString()
                return@withLock VegaMeta(
                    title = imdbId,
                    synopsis = "Metadata unavailable from Cinemeta. Streams may still be available.",
                    image = "",
                    imdbId = imdbId,
                    type = type,
                    linkList = listOf(
                        VegaLink(
                            title = if (isSeries) "Episodes" else "Movie",
                            episodesLink = null,
                            directLinks = listOf(
                                VegaDirectLink(
                                    title = imdbId,
                                    link = payload,
                                    type = type
                                )
                            )
                        )
                    )
                )
            }
            throw e
        }
        val obj = JSONObject(jsonStr)
        
        val linkList = mutableListOf<VegaLink>()
        if (obj.has("linkList") && !obj.isNull("linkList")) {
            val linkListArr = obj.getJSONArray("linkList")
            linkList.addAll(
                com.samyak.player.net.VegaEpisodeHelper
                    .parseMetaLinkListArray(linkListArr.toString(), ::cleanTitle)
                    .map(::toTvVegaLink)
            )
        }
        
        VegaMeta(
            title = cleanTitle(obj.optString("title", "")),
            synopsis = obj.optString("synopsis", ""),
            image = obj.optString("image", ""),
            imdbId = obj.optString("imdbId", ""),
            type = obj.optString("type", "movie"),
            linkList = linkList
        )
    }

    suspend fun getStream(repoUrl: String, providerValue: String, link: String, type: String): List<VegaStream> {
        // Direct playable media shortcut (.m3u8, .mp4, .mkv, .ts, etc.)
        val cleanL = link.trim().lowercase()
        val isDirectMedia = cleanL.endsWith(".m3u8") || cleanL.endsWith(".mp4") ||
            cleanL.endsWith(".mkv") || cleanL.endsWith(".ts") || cleanL.endsWith(".mpd") ||
            cleanL.contains(".m3u8?") || cleanL.contains(".mp4?") || cleanL.contains(".mkv?")
        if (isDirectMedia) {
            return attachJarCookies(listOf(VegaStream("Direct Source", link.trim(), "mp4", "HD")))
        }

        // Check if link is a JSON string with a direct playable media URL inside
        if (link.trim().startsWith("{") && link.trim().endsWith("}")) {
            try {
                val json = JSONObject(link.trim())
                val directUrl = json.optString("url", "").ifBlank { json.optString("link", "") }
                if (directUrl.isNotBlank()) {
                    val parsed = com.samyak.player.net.StreamUrlParser.splitUrlAndHeaders(directUrl)
                    val cleanUrl = parsed.url
                    val c = cleanUrl.lowercase()
                    if (c.endsWith(".m3u8") || c.endsWith(".mp4") || c.endsWith(".mkv") || c.endsWith(".mpd") ||
                        c.contains(".m3u8?") || c.contains(".mp4?") || c.contains(".mkv?")) {
                        val serverName = json.optString("title", json.optString("server", "Direct Server"))
                        val mergedHeaders = LinkedHashMap<String, String>(parsed.headers)
                        extractJsonHeaders(json.optJSONObject("headers")).forEach { (k, v) -> mergedHeaders[k] = v }
                        return attachJarCookies(listOf(VegaStream(serverName, cleanUrl, "mp4", "HD", mergedHeaders.ifEmpty { null })))
                    }
                }
            } catch (_: Exception) {}
        }

        val resolvedFromJs = runnerMutex.withLock {
            loadScraperInternal(repoUrl, providerValue)

        // Helper to evaluate scraper stream module for a specific type.
        // Returns pairs of (streams, hardFail) so HTTP 403/5xx/timeouts fail fast without repeating dead hosts.
        suspend fun resolveWithJs(targetType: String): Pair<List<VegaStream>, Boolean> {
            val safeLink = link
                .replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\r", "\\r")
                .replace("\n", "\\n")
            val safeType = targetType
                .replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\r", "\\r")
                .replace("\n", "\\n")
            // Escape providerValue to match what loadScraperInternal stored in window.vegaModules
            val escapedPV = providerValue
                .replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\r", "\\r")
                .replace("\n", "\\n")
            val jsCode = """
                try {
                    if (!window.providerContext) {
                        window.providerContext = {};
                    }
                    // Ensure providerValue is set for scrapers that read it
                    window.providerContext.providerValue = '$escapedPV';
                    window.providerGlobal = window.__vegaGetProviderGlobal('$escapedPV');
                    const mod = (window.vegaModules && window.vegaModules['$escapedPV']) ? window.vegaModules['$escapedPV']['stream'] : null;
                    if (!mod) {
                        console.warn('Stream module not found for provider: $escapedPV');
                        window.AndroidBridge.onResult('__CALLBACK_ID__', '[]');
                        return;
                    }
                    const fn = window.__vegaResolveExport(mod, ['getStream'], true);
                    if (!fn) {
                        console.warn('No getStream function found in stream module for: $escapedPV');
                        window.AndroidBridge.onResult('__CALLBACK_ID__', '[]');
                        return;
                    }
                    const localContext = window.__vegaMakeLocalContext('$escapedPV');
                    const res = await fn({ link: '$safeLink', type: '$safeType', isDownload: false, signal: window.__vegaCreateSignal(), providerContext: localContext });
                    const resultArr = Array.isArray(res) ? res : (res ? [res] : []);
                    window.AndroidBridge.onResult('__CALLBACK_ID__', JSON.stringify(resultArr));
                } catch(e) {
                    const msg = String((e && e.message) || e || '');
                    const status = e && e.response && e.response.status;
                    const hardFail = status === 400 || status === 403 || (typeof status === 'number' && status >= 500) ||
                        /timeout|ECONNREFUSED|ENOTFOUND|network|HTTP 5\d\d|HTTP 403|Disallowed or invalid URL/i.test(msg);
                    console.error("Error in getStream for $escapedPV:", msg);
                    window.AndroidBridge.onResult('__CALLBACK_ID__', JSON.stringify({ __vegaError: true, hardFail: hardFail, message: msg }));
                }
            """.trimIndent()
            
            return try {
                val jsonStr = evalJsWithWebViewRecovery(repoUrl, providerValue, jsCode = jsCode).trim()
                if (jsonStr.startsWith("{")) {
                    val obj = JSONObject(jsonStr)
                    if (obj.optBoolean("__vegaError", false)) {
                        return emptyList<VegaStream>() to obj.optBoolean("hardFail", false)
                    }
                }
                val arr = JSONArray(jsonStr)
                val streams = mutableListOf<VegaStream>()
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val sLink = item.optString("link", "")
                    if (sLink.isNotBlank()) {
                        val parsed = com.samyak.player.net.StreamUrlParser.splitUrlAndHeaders(sLink)
                        val headersMap = LinkedHashMap<String, String>(parsed.headers)
                        extractJsonHeaders(item.optJSONObject("headers")).forEach { (k, v) -> headersMap[k] = v }
                        streams.add(VegaStream(
                            server = item.optString("server", ""),
                            link = parsed.url,
                            type = item.optString("type", ""),
                            quality = item.optString("quality", ""),
                            headers = headersMap
                        ))
                    }
                }
                streams to false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "getStream resolution failed for type '$targetType': ${e.message}")
                emptyList<VegaStream>() to false
            }
        }

        // First attempt with requested type
        var (streams, hardFail) = resolveWithJs(type)

        // 3. Fallback: if empty without a hard network/timeout failure, retry with alternate type (movie <-> series)
        if (streams.isEmpty() && !hardFail) {
            val alternateType = if (type.equals("movie", ignoreCase = true)) "series" else "movie"
            Log.d(TAG, "No streams for type '$type', retrying with alternate type '$alternateType'")
            val altRes = resolveWithJs(alternateType)
            streams = altRes.first
            hardFail = altRes.second
        }

        // Auto-recovery retry: if still empty without a hard network/timeout failure, re-inject/reload the scraper and retry once
        if (streams.isEmpty() && !hardFail) {
            val resolvedRepo = resolveRepoUrl(repoUrl).ifBlank { resolveRepoUrl(firstActiveVegaRepoUrl()) }
            Log.w(TAG, "No streams found on first pass for $providerValue. Evicting module cache and retrying...")
            loadedScrapers.remove("${resolvedRepo}::${providerValue}")
            try {
                loadScraperInternal(repoUrl, providerValue)
                val retry1 = resolveWithJs(type)
                streams = retry1.first
                if (streams.isEmpty() && !retry1.second) {
                    val alternateType = if (type.equals("movie", ignoreCase = true)) "series" else "movie"
                    streams = resolveWithJs(alternateType).first
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Scraper retry failed: ${e.message}")
            }
        }
            streams
        }

        // Fallback: if scraper returned nothing and link is a genuine playable media stream (not an HTML webpage)
        val streams = if (resolvedFromJs.isEmpty() && isPlayableMediaUrl(link) &&
            !link.contains("pixeldrain", ignoreCase = true) && !link.contains("pdrain", ignoreCase = true)) {
            Log.d(TAG, "Scraper returned 0 streams, link is playable media: $link")
            val ext = link.substringBefore('?').substringBefore('#').substringAfterLast('.', "mp4").lowercase()
            listOf(VegaStream("Direct Source", link, ext, "HD"))
        } else {
            resolvedFromJs
        }

        val prioritized = prioritizeStreams(attachJarCookies(streams))
        if (prioritized.size <= 1) return prioritized
        return withContext(Dispatchers.IO) {
            com.samyak.player.net.FastStreamSelector.rankFastest(
                candidates = prioritized.mapIndexed { index, stream ->
                    com.samyak.player.net.FastStreamSelector.Candidate(
                        item = stream,
                        url = stream.link,
                        headers = stream.headers,
                        basePriority = index
                    )
                },
                httpClient = httpClient
            )
        }
    }

    private fun extractJsonHeaders(hObj: JSONObject?): Map<String, String> {
        if (hObj == null) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (key in hObj.keys()) {
            if (!hObj.isNull(key)) {
                val value = hObj.optString(key, "").trim()
                if (value.isNotEmpty()) {
                    result[key] = value
                }
            }
        }
        return result
    }

    private fun attachJarCookies(streams: List<VegaStream>): List<VegaStream> {
        if (streams.isEmpty()) return streams
        val cm = try {
            android.webkit.CookieManager.getInstance()
        } catch (_: Exception) {
            null
        } ?: return streams

        return streams.map { stream ->
            val cleanLink = stream.link.trim()
            val existingHeaders = stream.headers
            val hasExplicitCookie = existingHeaders?.keys?.any { it.equals("Cookie", ignoreCase = true) } == true
            val jarCookie = if (!hasExplicitCookie &&
                (cleanLink.startsWith("http://", ignoreCase = true) || cleanLink.startsWith("https://", ignoreCase = true))
            ) {
                runCatching { cm.getCookie(cleanLink) }.getOrNull()?.trim()
            } else {
                null
            }
            if (jarCookie.isNullOrEmpty()) {
                stream
            } else {
                val updated = LinkedHashMap<String, String>(existingHeaders?.size?.plus(1) ?: 1)
                if (existingHeaders != null) updated.putAll(existingHeaders)
                updated["Cookie"] = jarCookie
                stream.copy(headers = updated)
            }
        }
    }

    private fun toTvVegaLink(parsed: com.samyak.player.net.VegaEpisodeHelper.ParsedVegaLink): VegaLink =
        VegaLink(
            title = parsed.title,
            episodesLink = parsed.episodesLink,
            directLinks = parsed.directLinks?.map { dl ->
                VegaDirectLink(
                    title = dl.title,
                    link = dl.link,
                    type = dl.type,
                    image = dl.image,
                    duration = dl.duration,
                    date = dl.date,
                    episodeNumber = dl.episodeNumber,
                    seasonNumber = dl.seasonNumber
                )
            },
            image = parsed.image,
            duration = parsed.duration,
            date = parsed.date,
            episodeNumber = parsed.episodeNumber,
            seasonNumber = parsed.seasonNumber
        )

    suspend fun getEpisodes(repoUrl: String, providerValue: String, url: String): List<VegaLink> = runnerMutex.withLock {
        val cleanInputUrl = com.samyak.player.net.VegaEpisodeHelper.cleanOptionalField(url) ?: return@withLock emptyList()

        suspend fun runEpisodesJs(): List<VegaLink> {
            val safeUrl = cleanInputUrl
                .replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\r", "\\r")
                .replace("\n", "\\n")
            val escapedPV = providerValue
                .replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\r", "\\r")
                .replace("\n", "\\n")
            val jsCode = """
                try {
                    if (!window.providerContext) {
                        window.providerContext = {};
                    }
                    window.providerContext.providerValue = '$escapedPV';
                    window.providerGlobal = window.__vegaGetProviderGlobal('$escapedPV');
                    const localContext = window.__vegaMakeLocalContext('$escapedPV');
                    const mod = (window.vegaModules && window.vegaModules['$escapedPV']) ? window.vegaModules['$escapedPV']['episodes'] : null;
                    if (!mod) {
                        window.AndroidBridge.onResult('__CALLBACK_ID__', '[]');
                        return;
                    }
                    const fn = window.__vegaResolveExport(mod, ['getEpisodes', 'getEpisodeLinks'], true);
                    if (!fn) {
                        window.AndroidBridge.onResult('__CALLBACK_ID__', '[]');
                        return;
                    }
                    let res = null;
                    try {
                        res = await fn({
                            url: '$safeUrl',
                            link: '$safeUrl',
                            episodesLink: '$safeUrl',
                            providerValue: '$escapedPV',
                            signal: window.__vegaCreateSignal(),
                            providerContext: localContext
                        });
                    } catch (objErr) {
                        if (objErr instanceof TypeError) {
                            res = await fn('$safeUrl', localContext);
                        } else {
                            throw objErr;
                        }
                    }
                    if (Array.isArray(res) && res.length === 0) {
                        try {
                            const positional = await fn('$safeUrl', localContext);
                            if (Array.isArray(positional) && positional.length > 0) {
                                res = positional;
                            }
                        } catch (_) {}
                    }
                    window.AndroidBridge.onResult('__CALLBACK_ID__', JSON.stringify(res || []));
                } catch(e) {
                    console.error("Error in getEpisodes:", e);
                    window.AndroidBridge.onError('__CALLBACK_ID__', e.stack || e.message || e.toString());
                }
            """.trimIndent()
            val jsonStr = evalJsWithWebViewRecovery(repoUrl, providerValue, jsCode = jsCode)
            return com.samyak.player.net.VegaEpisodeHelper
                .parseEpisodeLinksJson(jsonStr, ::cleanTitle)
                .map(::toTvVegaLink)
        }

        loadScraperInternal(repoUrl, providerValue, requireEpisodes = true)
        var firstPassError: Exception? = null
        var links = try {
            runEpisodesJs()
        } catch (e: Exception) {
            firstPassError = e
            Log.w(TAG, "First getEpisodes pass failed for $providerValue: ${e.message}")
            emptyList()
        }

        if (links.isEmpty()) {
            val resolvedRepo = resolveRepoUrl(repoUrl).ifBlank { resolveRepoUrl(firstActiveVegaRepoUrl()) }
            val cacheKey = "${resolvedRepo}::${providerValue}"
            if (!missingEpisodesModules.contains(cacheKey)) {
                Log.w(TAG, "No episodes returned for $providerValue, reloading scraper and retrying once...")
                loadedScrapers.remove(cacheKey)
                loadScraperInternal(repoUrl, providerValue, requireEpisodes = true)
                links = runEpisodesJs()
            } else if (firstPassError != null) {
                throw firstPassError
            }
        }

        links
    }

    fun destroy() {
        mainHandler.post {
            webView?.let { oldWebView ->
                try {
                    oldWebView.stopLoading()
                    oldWebView.clearHistory()
                    try { oldWebView.clearCache(true) } catch (e: Exception) { Log.w(TAG, "clearCache error: ${e.message}") }
                    oldWebView.loadUrl("about:blank")
                    oldWebView.onPause()
                    oldWebView.destroy()
                } catch (e: Exception) {
                    Log.w(TAG, "Error destroying WebView in destroy(): ${e.message}")
                }
            }
            webView = null
        }
        bridge.clearPendingCallbacks()
        isCompatInjected = false
        loadedScrapers.clear()
    }

    fun getBaseUrl(name: String): String {
        ensureBaseUrlsFetched()
        val cleanName = name.trim()
        var url = baseUrls[cleanName]
        if (url == null) {
            url = baseUrls.entries.firstOrNull { it.key.equals(cleanName, ignoreCase = true) }?.value
        }
        return url ?: "https://$cleanName.com"
    }

    inner class AndroidBridge {
        private val callbacks = java.util.concurrent.ConcurrentHashMap<String, CompletableDeferred<String>>()
        private val callbackIdCounter = java.util.concurrent.atomic.AtomicLong(0)

        fun clearPendingCallbacks() {
            callbacks.values.forEach { deferred ->
                if (deferred.isActive) {
                    deferred.completeExceptionally(Exception("WebView execution interrupted or renderer reset"))
                }
            }
            callbacks.clear()
        }

        fun removeCallback(callbackId: String): CompletableDeferred<String>? {
            return callbacks.remove(callbackId)
        }

        fun registerCallback(deferred: CompletableDeferred<String>): String {
            val id = "cb_${callbackIdCounter.incrementAndGet()}"
            callbacks[id] = deferred
            return id
        }

        @JavascriptInterface
        fun onResult(callbackId: String, resultJson: String) {
            val deferred = callbacks.remove(callbackId)
            deferred?.complete(resultJson)
        }

        @JavascriptInterface
        fun onError(callbackId: String, errorMsg: String) {
            val deferred = callbacks.remove(callbackId)
            deferred?.completeExceptionally(Exception(errorMsg))
        }

        @JavascriptInterface
        fun getBaseUrl(name: String): String {
            return this@VegaProviderRunner.getBaseUrl(name)
        }

        @JavascriptInterface
        fun atob(str: String): String {
            return try {
                String(android.util.Base64.decode(str, android.util.Base64.DEFAULT))
            } catch (e: Exception) {
                ""
            }
        }

        @JavascriptInterface
        fun btoa(str: String): String {
            return try {
                android.util.Base64.encodeToString(str.toByteArray(), android.util.Base64.NO_WRAP)
            } catch (e: Exception) {
                ""
            }
        }

        @JavascriptInterface
        fun digestString(algorithm: String, data: String): String {
            return try {
                val algo = when (algorithm.uppercase().replace("-", "")) {
                    "SHA1" -> "SHA-1"
                    "SHA256" -> "SHA-256"
                    "SHA384" -> "SHA-384"
                    "SHA512" -> "SHA-512"
                    "MD5" -> "MD5"
                    else -> algorithm
                }
                val digest = java.security.MessageDigest.getInstance(algo)
                val hash = digest.digest(data.toByteArray())
                hash.joinToString("") { "%02x".format(it) }
            } catch (e: Exception) {
                Log.e(TAG, "digestString error: ${e.message}")
                ""
            }
        }

        @JavascriptInterface
        fun kvGet(key: String): String? {
            val prefs = context.getSharedPreferences("vega_kv_store", Context.MODE_PRIVATE)
            return prefs.getString(key, null)
        }

        @JavascriptInterface
        fun kvSet(key: String, value: String) {
            val prefs = context.getSharedPreferences("vega_kv_store", Context.MODE_PRIVATE)
            prefs.edit().putString(key, value).apply()
        }

        @JavascriptInterface
        fun kvDelete(key: String) {
            val prefs = context.getSharedPreferences("vega_kv_store", Context.MODE_PRIVATE)
            prefs.edit().remove(key).apply()
        }

        @JavascriptInterface
        fun kvKeys(): String = com.samyak.player.net.IptvMineAndroidBridgeHelper.kvKeysJson(context)

        @JavascriptInterface
        fun kvClear() {
            val prefs = context.getSharedPreferences("vega_kv_store", Context.MODE_PRIVATE)
            prefs.edit().clear().apply()
        }

        @JavascriptInterface
        fun getCookies(url: String): String = com.samyak.player.net.IptvMineAndroidBridgeHelper.getCookiesJson(url)

        @JavascriptInterface
        fun evictWafCookies(url: String) = com.samyak.player.net.IptvMineAndroidBridgeHelper.evictWafCookies(url)

        @JavascriptInterface
        fun httpFetch(url: String, method: String, headersJson: String, bodyData: String?): String =
            com.samyak.player.net.IptvMineAndroidBridgeHelper.executeHttpFetch(
                httpClient = httpClient,
                url = url,
                method = method,
                headersJson = headersJson,
                bodyData = bodyData
            )

        @JavascriptInterface
        fun httpFetchAsync(reqId: String, url: String, method: String, headersJson: String, bodyData: String?) {
            val targetWebView = webView
            com.samyak.player.net.IptvMineAndroidBridgeHelper.executeHttpFetchAsync(
                mainHandler = mainHandler,
                httpClient = httpClient,
                reqId = reqId,
                url = url,
                method = method,
                headersJson = headersJson,
                bodyData = bodyData
            ) { script ->
                if (webView === targetWebView) {
                    targetWebView?.evaluateJavascript(script, null)
                }
            }
        }

        @JavascriptInterface
        fun openWebView(url: String, optionsJson: String): String =
            com.samyak.player.net.IptvMineAndroidBridgeHelper.resolveOpenWebView(
                context = context,
                mainHandler = mainHandler,
                httpClient = httpClient,
                defaultUserAgent = CHROME_USER_AGENT,
                url = url,
                optionsJson = optionsJson
            )

        @JavascriptInterface
        fun openWebViewAsync(reqId: String, url: String, optionsJson: String) {
            val targetWebView = webView
            com.samyak.player.net.IptvMineAndroidBridgeHelper.executeOpenWebViewAsync(
                context = context,
                mainHandler = mainHandler,
                httpClient = httpClient,
                defaultUserAgent = CHROME_USER_AGENT,
                reqId = reqId,
                url = url,
                optionsJson = optionsJson
            ) { script ->
                if (webView === targetWebView) {
                    targetWebView?.evaluateJavascript(script, null)
                }
            }
        }
    }

    private fun patchVegaStreamJs(js: String): String {
        var patched = js
        
        // 1. Prevent unhandled 403 from terminating stream resolution when openWebView solver is absent.
        //    The minified code reads: if(!openWebView)throw console.log(`hubcloudExtractor: 403 ...`),error;
        //    We replace the throw with a graceful return of whatever streams were collected so far.
        patched = patched.replace(
            "if(!openWebView)throw console.log(`hubcloudExtractor: 403 Forbidden for \${link}, but openWebView solver is not available!`),error",
            "if(!openWebView){console.log('hubcloud 403 solver unavailable, continuing with collected streams...');return streamLinks}"
        )
        // Also handle the second 403 throw inside vcloud link fetch
        patched = patched.replace(
            "if(403!==(null==(_b=error.response)?void 0:_b.status)||!openWebView)throw error",
            "if(403!==(null==(_b=error.response)?void 0:_b.status)){throw error}else{console.log('hubcloud vcloud 403, skipping...')}"
        )
        
        // 2. Clear the hardcoded stale cf_clearance cookie that causes 403 responses.
        //    The minified code sets headers.Cookie to a hardcoded expired clearance token.
        //    We replace it with a minimal cookie that won't trigger WAF rejection.
        val staleCookiePrefix = "headers.Cookie||(headers.Cookie=\"ext_name=ojplmecpdpgccookcobabopnaifgidhf"
        if (patched.contains(staleCookiePrefix)) {
            // Find and replace the entire hardcoded cookie assignment
            val cookieStart = patched.indexOf(staleCookiePrefix)
            if (cookieStart >= 0) {
                // Find the closing of this assignment (next ")," or "))")
                val afterCookie = patched.indexOf("\")", cookieStart + staleCookiePrefix.length)
                if (afterCookie > cookieStart) {
                    val oldCookie = patched.substring(cookieStart, afterCookie + 2)
                    patched = patched.replace(oldCookie, "headers.Cookie=(headers.Cookie||\"\")")
                }
            }
        }

        // 3. Inject a no-op openWebView stub so scrapers that check for it don't throw.
        //    We inject this at the start of hubcloudExtractor.
        patched = patched.replace(
            "const baseUrl=link.split(\"/\").slice(0,3).join(\"/\"),streamLinks=[],openWebView=null==providerContext?void 0:providerContext.openWebView",
            "const baseUrl=link.split(\"/\").slice(0,3).join(\"/\"),streamLinks=[],openWebView=(null==providerContext?void 0:providerContext.openWebView)||null"
        )

        // 4. Wrap the final throwProviderError in hubcloudExtractor to return empty instead of throwing,
        //    so fallback engine can try other servers.
        patched = patched.replace(
            "throwProviderError(\"HubCloud\",`extract \${link}`,error)",
            "console.warn('HubCloud extract failed:',error&&error.message||error);return[]"
        )

        // 5. Decode direct Google CDN / GDrive video links embedded in ?link= query parameters
        patched = patched.replace(
            "newLink.includes(\"?link=\")&&(newLink=newLink.split(\"?link=\")[1]||newLink)",
            "newLink.includes(\"?link=\")&&(newLink=decodeURIComponent(newLink.split(\"?link=\")[1]||newLink))"
        )
        
        // 6. Wrap the Gofile wt.obf.js execution (new Function) in try-catch for WebView CSP safety
        patched = patched.replace(
            "const runner=new Function(\"navigator\",\"window\",\"document\",\"location\",`\${code}\\nreturn generateWT;`)",
            "let runner;try{runner=new Function(\"navigator\",\"window\",\"document\",\"location\",`\${code}\\nreturn generateWT;`)}catch(e){console.warn('gofile wt.obf.js Function() failed:',e);return accountToken=>accountToken}"
        )

        // 7. Wrap vegadriveExtractor calls in try-catch so failures don't propagate
        patched = patched.replace(
            "throwProviderError(\"Vega\",\"stream\",error)",
            "console.warn('Vega stream error:',error&&error.message||error);return[]"
        )

        return patched
    }

    private fun patchHdhubMetaJs(js: String): String {
        var patched = js
        patched = patched.replace(
            "container=$(\".page-body\")",
            "container=$(\".entry-content, .post-inner, .post-content, .page-body, .page-content, article, #content\")"
        )
        patched = patched.replace(
            "title=container.find('h2[data-ved=\"2ahUKEwjL0NrBk4vnAhWlH7cAHRCeAlwQ3B0oATAfegQIFBAM\"],h2[data-ved=\"2ahUKEwiP0pGdlermAhUFYVAKHV8tAmgQ3B0oATAZegQIDhAM\"]').text()",
            "title=($(\"h1.entry-title, h1.post-title, h1.title, .entry-title, h1\").first().text().trim() || container.find(\"h2\").first().text().trim() || \"\")"
        )
        patched = patched.replace(
            "image=container.find('img[decoding=\"async\"]').attr(\"src\")||\"\"",
            "image=(container.find('img[decoding=\"async\"]').attr(\"src\") || container.find('img[data-lazy-src]').attr('data-lazy-src') || container.find('img').first().attr('src') || \"\")"
        )
        patched = patched.replace(
            "synopsis=container.find('strong:contains(\"DESCRIPTION\")').parent().text().replace(\"DESCRIPTION:\",\"\")",
            "synopsis=(container.find('strong:contains(\"DESCRIPTION\"), strong:contains(\"PLOT\"), strong:contains(\"Synopsis\"), strong:contains(\"Story\")').parent().text().replace(/DESCRIPTION:|PLOT:|Synopsis:|Story:/gi, \"\").trim() || container.find('.synopsis').text().trim() || \"\")"
        )
        return patched
    }

    private fun patchVegaMetaJs(js: String): String {
        var patched = js
        patched = patched.replace(
            "let title=$(\"h1.post-title\").text().trim();",
            "let title=$(\"h1.entry-title, h1.post-title, h1.title, .entry-title, h1\").first().text().trim();"
        )
        patched = patched.replace(
            "return list.each((index,element)=>{",
            "if(list){list.each((index,element)=>{"
        )
        patched = patched.replace(
            "}),{title:title,synopsis:synopsis,image:image,imdbId:imdbId,type:type,linkList:links}",
            "});}return {title:title,synopsis:synopsis,image:image,imdbId:imdbId,type:type,linkList:links}"
        )
        return patched
    }

    private fun patchHdhubStreamJs(js: String): String {
        var patched = js
        // Add safety check to prevent TypeErrors when redirectLinkText.match returns null
        val target = "redirectLinkText.match(/href=\"(https:\\/\\/hubcloud\\.[^\\/]+\\/drive\\/[^\"]+)\"/)[1]"
        val replacement = "(redirectLinkText.match(/href=\"(https:\\/\\/hubcloud\\.[^\\/]+\\/drive\\/[^\"]+)\"/)||[])[1]"
        patched = patched.replace(target, replacement)
        return patched
    }

    private fun patchNetmirrorJs(js: String): String {
        var patched = js
        // Reduce verify polling from 45s to 15s so it never freezes the app if verification is slow
        patched = patched.replace(Regex("Date\\.now\\(\\)\\s*-\\s*startTime\\s*<\\s*45e3"), "Date.now() - startTime < 15e3")
        return patched
    }

    private fun patchCinemetaMetaJs(js: String): String {
        var patched = js

        // 1. Normalize Cinemeta meta object:
        // Cinemeta returns { meta: { id: "tt...", name: "..." } } where id contains the IMDb ID, but imdb_id is undefined.
        // Scrapers like Torrentio and Everything do `if (!meta.name || meta.imdb_id !== imdbId)` which throws "Cinemeta returned invalid metadata".
        val metaAssign = "const meta=null==(_a=response.data)?void 0:_a.meta;"
        val metaReplacement = """
            let meta=null==(_a=response.data)?void 0:_a.meta;
            if(meta){
                if(!meta.imdb_id&&meta.id) meta.imdb_id=meta.id;
                if(!meta.id&&meta.imdb_id) meta.id=meta.imdb_id;
                if(!meta.name&&meta.title) meta.name=meta.title;
                if(!meta.name) meta.name=imdbId;
                if(!meta.imdb_id) meta.imdb_id=imdbId;
            }
        """.trimIndent()
        patched = patched.replace(metaAssign, metaReplacement)

        // 2. Prevent false negatives in the validation check
        patched = patched.replace(
            "meta.imdb_id!==imdbId",
            "((meta.imdb_id||meta.id||'')!==imdbId && meta.imdb_id!==imdbId && false)"
        )

        // 3. Relax cache check to accept either imdb_id or id
        patched = patched.replace(
            "cached.imdb_id===imdbId",
            "(cached.imdb_id===imdbId||cached.id===imdbId)"
        )

        // 4. Auto-fallback between movie and series in getCinemetaMeta if primary 404s/fails
        patched = patched.replace(
            "const url=`${'$'}{CINEMETA_BASE_URL}/${'$'}{\"series\"===type?\"series\":\"movie\"}/${'$'}{imdbId}.json`,",
            "const primaryType=(\"series\"===type?\"series\":\"movie\"), altType=(\"series\"===type?\"movie\":\"series\"), url=`${'$'}{CINEMETA_BASE_URL}/${'$'}{primaryType}/${'$'}{imdbId}.json`,"
        )
        patched = patched.replace(
            "request=providerContext.axios.get(url).then(response=>{",
            "request=providerContext.axios.get(url).catch(err=>{ const fbAlt=(typeof altType!==\"undefined\"?altType:(\"series\"===type?\"movie\":\"series\")); return providerContext.axios.get(`${'$'}{CINEMETA_BASE_URL}/${'$'}{fbAlt}/${'$'}{imdbId}.json`); }).then(response=>{"
        )

        // 5. Auto-detect series when Cinemeta returns a series payload or contains video episodes
        patched = patched.replace(
            "if(\"series\"===type){",
            "const effectiveIsSeries = (\"series\" === type || (typeof meta !== \"undefined\" && meta && (meta.type === \"series\" || (Array.isArray(meta.videos) && meta.videos.length > 0)))); if(effectiveIsSeries){"
        )

        // 6. Graceful fallback on getMeta failure instead of throwing unhandled error to UI
        val fallbackBlock = """
            catch(err){
                console.warn("Cinemeta metadata failed, using fallback:", (err && err.message) || err);
                try {
                    const fbMatches = link.match(/tt\d+/);
                    const fbId = (fbMatches && fbMatches[0]) || link;
                    const fbType = (/\bseries\b/i.test(link) || (err && err.message && /\bseries\b/i.test(err.message))) ? "series" : "movie";
                    return {
                        title: fbId,
                        synopsis: "Metadata could not be loaded from Cinemeta. Streams may still be available.",
                        image: "",
                        poster: "",
                        imdbId: fbId,
                        type: fbType,
                        linkList: [{
                            title: fbType === "series" ? "Episodes" : "Movie",
                            directLinks: [{
                                title: fbId,
                                type: fbType,
                                link: JSON.stringify({ title: fbId, imdbId: fbId, type: fbType })
                            }]
                        }]
                    };
                } catch(fallbackErr) {
                    throw err;
                }
            }
        """.trimIndent()

        patched = patched.replace("catch(err){throwProviderError(\"Torrentio\",\"metadata\",err)}", fallbackBlock)
        patched = patched.replace("catch(err){throwProviderError(\"Everything\",\"metadata\",err)}", fallbackBlock)

        return patched
    }

    private fun patchKissKhPostsJs(js: String): String {
        var patched = js
        // 1. Ensure page argument is received from caller
        patched = patched.replace(
            "{filter:filter,signal:signal,providerContext:providerContext}",
            "{filter:filter,page:page,signal:signal,providerContext:providerContext}"
        )
        // 2. Build clean URL with filter fallback, pageSize=100, and page pagination
        patched = patched.replace(
            "url=`\${baseUrl+filter}&type=0`",
            """url=((baseUrl, filter, page) => {
                let f = (filter && filter.trim()) || '/api/DramaList/List?type=0&sub=0&country=0&status=0&order=2';
                if (!f.startsWith('/')) f = '/' + f;
                const p = (typeof page !== 'undefined' && page && page > 1) ? page : 1;
                const sep = f.includes('?') ? '&' : '?';
                return `${'$'}{baseUrl}${'$'}{f}${'$'}{sep}pageSize=100&page=${'$'}{p}&type=0`;
            })(baseUrl, filter, typeof page !== 'undefined' ? page : 1)""".trimIndent()
        )
        // 3. Fallback simple replace if obfuscated differently
        patched = patched.replace(
            "baseUrl+filter",
            "baseUrl + (filter || '/api/DramaList/List?type=0&sub=0&country=0&status=0&order=2')"
        )
        return patched
    }

    private fun patchMovieBoxWebStreamJs(js: String): String {
        var patched = js
        // 1. Resilient Nuxt data deserialization with regex fallback
        patched = patched.replace(
            "const serialized=cheerio.load(html)(\"#__NUXT_DATA__\").text();return serialized?decodeNuxtData(JSON.parse(serialized)):null",
            """
            let serialized = "";
            try { serialized = cheerio.load(html)("#__NUXT_DATA__").text(); } catch(e) {}
            if (!serialized) {
                const m = (html || "").match(/<script[^>]*id="__NUXT_DATA__"[^>]*>([\s\S]*?)<\/script>/i);
                if (m) serialized = m[1];
            }
            try {
                return serialized ? decodeNuxtData(JSON.parse(serialized)) : null;
            } catch(e) {
                const m = (html || "").match(/<script[^>]*id="__NUXT_DATA__"[^>]*>([\s\S]*?)<\/script>/i);
                if (m) {
                    try { return decodeNuxtData(JSON.parse(m[1])); } catch(err) {}
                }
                return null;
            }
            """.trimIndent()
        )

        // 2. Fallback to API base or mobile mirror when officialmoviebox returns 404 or empty
        patched = patched.replace(
            "const playUrl=absoluteUrl(apiBase,`/wefeed-h5api-bff/subject/play?",
            "const playUrl=absoluteUrl((apiBase && !apiBase.includes('localhost')) ? apiBase : 'https://officialmoviebox.com', `/wefeed-h5api-bff/subject/play?"
        )

        // 3. Prevent unhandled playback limit exception from blocking stream resolution
        patched = patched.replace(
            "if(err instanceof MovieBoxPlaybackLimitError)throw err;",
            "if(err instanceof MovieBoxPlaybackLimitError){ console.warn('[movieBoxWeb] Playback limit hit:', err.message); return null; }"
        )

        return patched
    }
}

