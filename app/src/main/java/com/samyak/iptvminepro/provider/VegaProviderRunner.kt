package com.samyak.iptvminepro.provider

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.util.Log
import com.samyak.iptvminepro.model.*
import com.samyak.iptvminepro.utils.TitleUtils.cleanTitle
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

    // Sync cookie jar with WebView's CookieManager to share Cloudflare clearance sessions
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
                        // Ignore parse exceptions
                    }
                }
            }
            return cookies
        }
    }

    private val appDns: Dns = com.samyak.iptvminepro.network.DnsPreferenceManager.getDns(context)

    internal val probeHttpClient: OkHttpClient
        get() = httpClient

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

        internal fun toJsDelivrMirror(rawGithubUrl: String): String? {
            val match = Regex(
                "^https?://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/(?:refs/heads/)?([^/]+)/?$",
                RegexOption.IGNORE_CASE
            ).find(rawGithubUrl.trim().removeSuffix("/")) ?: return null
            val (owner, repo, branch) = match.destructured
            return "https://cdn.jsdelivr.net/gh/$owner/$repo@$branch"
        }

        internal fun buildRepoUrlsFromResolved(resolvedRepo: String): List<String> {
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

        internal fun patchCinemetaMetaJs(js: String): String {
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
    }

    // Dynamic base URLs mapping shared across runner instances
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
        activeVegaProviderUrls().firstOrNull { !it.lowercase().substringBefore("?").substringBefore("#").endsWith(".json") }
            ?: activeVegaProviderUrls().firstOrNull().orEmpty()

    private fun mergeBaseUrlEntries(entries: Map<String, ProviderDetectionEngine.ScraperEndpoint>) {
        for ((key, ep) in entries) {
            if (ep.url.isNotBlank()) {
                baseUrls[key] = ep.url
                if (ep.name.isNotBlank()) {
                    baseUrls.putIfAbsent(ep.name, ep.url)
                }
            }
        }
    }

    private fun buildBaseUrlCandidateSources(): List<String> {
        val sources = linkedSetOf<String>()

        // Inspect active VEGA providers configured by the user (e.g. movies.json, custom repos)
        for (rawUrl in activeVegaProviderUrls()) {
            val lowerPath = rawUrl.lowercase().substringBefore("?").substringBefore("#")
            if (lowerPath.endsWith(".json")) {
                sources.add(rawUrl)
                toJsDelivrMirror(rawUrl)?.let { sources.add(it) }
            } else {
                for (repo in buildRepoUrls(rawUrl)) {
                    sources.add("$repo/urls.json")
                    sources.add("$repo/modflix.json")
                    sources.add("$repo/movies.json")
                }
            }
        }

        return sources.toList()
    }

    private fun ensureBaseUrlsFetched() {
        // Seed any endpoints already discovered by ProviderDetectionEngine
        val preDiscovered = ProviderDetectionEngine.getDiscoveredBaseUrls()
        if (preDiscovered.isNotEmpty()) {
            synchronized(baseUrlsLock) {
                for ((k, v) in preDiscovered) {
                    baseUrls.putIfAbsent(k, v)
                }
            }
        }
        if (baseUrlsFetched) return
        synchronized(baseUrlsLock) {
            if (baseUrlsFetched) return
            val candidateSources = buildBaseUrlCandidateSources()
            var loaded = false
            for (source in candidateSources) {
                try {
                    val request = Request.Builder().url(source).build()
                    httpClient.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            val body = response.body?.string() ?: ""
                            val detected = ProviderDetectionEngine.classifyContent(body, source)
                            if (detected.sourceKind == ProviderDetectionEngine.SourceKind.VOD_SCRAPER_MAP &&
                                detected.scraperEntries.isNotEmpty()
                            ) {
                                mergeBaseUrlEntries(detected.scraperEntries)
                                ProviderDetectionEngine.recordDiscoveredEndpoints(detected.scraperEntries)
                                loaded = true
                                Log.d(TAG, "Loaded ${baseUrls.size} base URLs from $source")
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to fetch scraper map from $source: ${e.message}")
                }
                if (loaded) break
            }
            if (loaded) {
                baseUrlsFetched = true
            } else {
                Log.w(TAG, "No dynamic VOD scraper base-URL JSON sources loaded")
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
        // Always allocate a fresh readiness gate after detaching the old WebView
        webViewReady = CompletableDeferred()

        // Safely destroy old webView if exists to avoid memory and execution leaks
        previousWebView?.let { oldWebView ->
            try {
                oldWebView.stopLoading()
                oldWebView.webViewClient = WebViewClient()
                oldWebView.clearHistory()
                oldWebView.clearCache(true)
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
                // Signal that the WebView is ready for JS evaluation
                webViewReady.complete(Unit)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                return true
            }

            @Suppress("DeprecatedCallableMember")
            override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                if (webView !== view) return
                Log.w(TAG, "WebView load error: $description")
                // Signal completion to avoid blocking the coroutine chain
                webViewReady.complete(Unit)
            }

            override fun onReceivedSslError(view: WebView?, handler: android.webkit.SslErrorHandler?, error: android.net.http.SslError?) {
                Log.w(TAG, "WebView SSL error: $error")
                handler?.cancel()
                if (webView !== view) return
                // Signal completion to avoid blocking the coroutine chain
                webViewReady.complete(Unit)
            }

            override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                if (webView !== view) return true
                val didCrash = detail?.didCrash() ?: false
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
        
        // Load page with pre-injected compatibility layer so providerContext is available immediately
        val initHtml = """
            <!DOCTYPE html>
            <html>
            <head>
                <script>
                    ${com.samyak.player.net.VegaCompatJs.buildCompatJs(CHROME_USER_AGENT, isTv = false)}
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
        val ready = withTimeoutOrNull(15_000) { webViewReady.await() }
        if (ready == null) {
            Log.w(TAG, "WebView readiness gate timed out after 15s, proceeding with evaluation")
            // Mark as complete so future evaluation requests in the chain don't block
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

        // Wait for WebView to be ready (page loaded) before evaluating JS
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
            val result = withTimeoutOrNull(30_000) { deferred.await() }
            if (result == null) {
                Log.e(TAG, "JS evaluation timed out after 30s, resetting WebView for clean reload")
                bridge.removeCallback(callbackId)
                deferred.cancel()
                withContext(Dispatchers.Main) {
                    setupWebView()
                }
                throw Exception("JS evaluation timed out")
            }
            result
        } catch (e: CancellationException) {
            bridge.removeCallback(callbackId)
            deferred.cancel()
            throw e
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
            val isTimeout = e is TimeoutCancellationException ||
                e.cause is TimeoutCancellationException ||
                e.message?.contains("timed out", ignoreCase = true) == true
            if (!isCompatInjected && !isTimeout) {
                Log.w(TAG, "WebView reset during call for $providerValue; reloading scraper and retrying once")
                loadScraperInternal(repoUrl, providerValue, requireEpisodes)
                evalJsAsync(jsCode)
            } else {
                throw e
            }
        }
    }

    private suspend fun evalJsDirect(jsCode: String) {
        // Wait for WebView to be ready before evaluating JS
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

    private fun cleanTypeScript(tsCode: String): String {
        var js = tsCode

        // Remove single-line ts-ignore / ts-expect-error comments
        js = js.replace(Regex("//\\s*@ts-(?:ignore|expect-error).*"), "")

        // Remove import statements (single and multi-line)
        js = js.replace(Regex("import\\s+\\{[^}]*\\}\\s+from\\s+['\"][^'\"]*['\"];?"), "")
        js = js.replace(Regex("import\\s+\\*\\s+as\\s+\\w+\\s+from\\s+['\"][^'\"]*['\"];?"), "")
        js = js.replace(Regex("import\\s+\\w+\\s+from\\s+['\"][^'\"]*['\"];?"), "")
        js = js.replace(Regex("import\\s+['\"][^'\"]*['\"];?"), "")

        // Remove export keywords (keep the declarations)
        js = js.replace(Regex("\\bexport\\s+default\\s+"), "")
        js = js.replace(Regex("\\bexport\\s+async\\s+function\\b"), "async function")
        js = js.replace(Regex("\\bexport\\s+function\\b"), "function")
        js = js.replace(Regex("\\bexport\\s+const\\b"), "const")
        js = js.replace(Regex("\\bexport\\s+let\\b"), "let")
        js = js.replace(Regex("\\bexport\\s+var\\b"), "var")
        js = js.replace(Regex("\\bexport\\s+"), "")

        // Remove full interface blocks (multi-line)
        js = js.replace(Regex("\\binterface\\s+\\w+[^{]*\\{[^}]*\\}"), "")

        // Remove type alias declarations
        js = js.replace(Regex("\\btype\\s+\\w+\\s*=[^;]+;"), "")

        // Remove inline type annotation blocks after destructured params
        js = js.replace(Regex("\\}\\s*:\\s*\\{[^}]*\\}\\s*\\)\\s*:\\s*[^=>{)]+\\s*=>"), "}) =>")
        js = js.replace(Regex("\\}\\s*:\\s*\\{[^}]*\\}\\s*\\)\\s*:\\s*[^{)]+\\s*\\{"), "}) {")
        js = js.replace(Regex("\\}\\s*:\\s*\\{[^}]*\\}\\s*\\)"), "})")

        // Remove return type annotations on functions/arrows
        js = js.replace(Regex("\\)\\s*:\\s*Promise\\s*<[^>]*>\\s*=>"), ") =>")
        js = js.replace(Regex("\\)\\s*:\\s*Promise\\s*<[^>]*>\\s*\\{"), ") {")
        js = js.replace(Regex("\\)\\s*:\\s*[A-Za-z_][A-Za-z0-9_]*(?:\\[\\])?\\s*=>"), ") =>")
        js = js.replace(Regex("\\)\\s*:\\s*[A-Za-z_][A-Za-z0-9_]*(?:\\[\\])?\\s*\\{"), ") {")

        // Remove generic type annotations from variable declarations
        js = js.replace(Regex(":\\s*(?:Record|Map|Set|Array|Promise)\\s*<[^>]*>\\s*(?=\\s*[=,);])"), "")
        js = js.replace(Regex(":\\s*[A-Za-z_][A-Za-z0-9_]*\\s*<[^>]*>\\s*(?=\\s*[=,);])"), "")
        js = js.replace(Regex(":\\s*[A-Za-z_][A-Za-z0-9_|\\s]*\\[\\]\\s*(?=\\s*[=,);])"), "")
        js = js.replace(Regex(":\\s*\\b(?:string|number|boolean|any|void|never|undefined|null|object)\\b(?:\\s*\\|\\s*\\b(?:string|number|boolean|any|void|never|undefined|null|object)\\b)*\\s*(?=\\s*[=,);])"), "")
        
        // Remove type annotations from function parameters
        js = js.replace(Regex("(\\.\\.\\.)[a-zA-Z_][a-zA-Z0-9_]*)\\s*:\\s*(?:Array|Record|Map|Set)\\s*<[^>]*>"), "$1")
        js = js.replace(Regex("(\\.\\.\\.)[a-zA-Z_][a-zA-Z0-9_]*)\\s*:\\s*[A-Za-z_][A-Za-z0-9_|\\s]*(?:\\[\\])?"), "$1")
        
        // Remove remaining simple param/variable type annotations
        js = js.replace(Regex("([a-zA-Z_][a-zA-Z0-9_]*)\\s*:\\s*(?:string|number|boolean|any|void|AbortSignal|ProviderContext|Post|Info|Stream|Link|Content|TextTracks)(?:\\[\\])?\\s*(?=[,)\\n])"), "$1")
        
        // Remove non-null assertion operator
        js = js.replace(Regex("!(?=\\.)"), "")
        js = js.replace(Regex("!(?=\\[)"), "")

        return js
    }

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

    @Suppress("unused")
    private fun getCompatJs(): String {
        return """
            // Helper parsing and query functions for cheerio polyfill
            function splitByComma(str) {
                const parts = [];
                let current = "";
                let inQuote = null;
                let parenDepth = 0;
                for (let i = 0; i < str.length; i++) {
                    const char = str[i];
                    if (inQuote) {
                        if (char === inQuote && (i === 0 || str[i - 1] !== '\\')) {
                            inQuote = null;
                        }
                        current += char;
                    } else {
                        if ((char === '"' || char === "'") && (i === 0 || str[i - 1] !== '\\')) {
                            inQuote = char;
                            current += char;
                        } else if (char === '(') {
                            parenDepth++;
                            current += char;
                        } else if (char === ')') {
                            parenDepth--;
                            current += char;
                        } else if (char === ',' && parenDepth === 0) {
                            parts.push(current.trim());
                            current = "";
                        } else {
                            current += char;
                        }
                    }
                }
                if (current) {
                    parts.push(current.trim());
                }
                return parts;
            }

            function safeQuery(root, selector) {
                if (!selector) return [];
                const parts = splitByComma(selector);
                if (parts.length > 1) {
                    const results = [];
                    const seen = new Set();
                    parts.forEach(part => {
                        const elms = safeQuery(root, part);
                        elms.forEach(el => {
                            if (!seen.has(el)) {
                                seen.add(el);
                                results.push(el);
                            }
                        });
                    });
                    return results;
                }
                
                selector = selector.trim();
                
                // 1. Check for :not(:contains(...)) first
                const notContainsRegex = /:not\(:contains\((['"]?)(.*?)\1\)\)/;
                const notMatch = selector.match(notContainsRegex);
                if (notMatch) {
                    const fullMatch = notMatch[0];
                    const excludeText = notMatch[2];
                    const matchIndex = selector.indexOf(fullMatch);
                    
                    let leftPart = selector.substring(0, matchIndex).trim();
                    let rightPart = selector.substring(matchIndex + fullMatch.length).trim();
                    
                    if (!leftPart) {
                        leftPart = "*";
                    }
                    
                    let leftElements = safeQuery(root, leftPart);
                    // Filter elements that DO NOT contain excludeText
                    let filteredElements = leftElements.filter(el => {
                        const text = el.textContent || "";
                        return !text.includes(excludeText);
                    });
                    
                    if (!rightPart) {
                        return filteredElements;
                    }
                    
                    // Check if rightPart starts with a combinator (space, >, +, ~)
                    const firstChar = rightPart[0];
                    const isCombinator = firstChar === ' ' || firstChar === '>' || firstChar === '+' || firstChar === '~';
                    if (isCombinator) {
                        const finalResults = [];
                        const seen = new Set();
                        filteredElements.forEach(el => {
                            const rightElements = safeQuery(el, rightPart);
                            rightElements.forEach(rel => {
                                if (!seen.has(rel)) {
                                    seen.add(rel);
                                    finalResults.push(rel);
                                }
                            });
                        });
                        return finalResults;
                    } else {
                        // It is a compound filter on the same element
                        return filteredElements.filter(el => safeMatches(el, rightPart, root.ownerDocument || root));
                    }
                }
                
                // 2. Check for standard :contains(...)
                const containsRegex = /:contains\((['"]?)(.*?)\1\)/;
                const match = selector.match(containsRegex);
                if (!match) {
                    try {
                        return root.querySelectorAll ? Array.from(root.querySelectorAll(selector)) : [];
                    } catch (e) {
                        console.warn("Failed querySelectorAll for selector:", selector, e);
                        return [];
                    }
                }
                
                const fullMatch = match[0];
                const searchText = match[2];
                const matchIndex = selector.indexOf(fullMatch);
                
                let leftPart = selector.substring(0, matchIndex).trim();
                let rightPart = selector.substring(matchIndex + fullMatch.length).trim();
                
                if (!leftPart) {
                    leftPart = "*";
                }
                
                let leftElements = safeQuery(root, leftPart);
                let filteredElements = leftElements.filter(el => {
                    const text = el.textContent || "";
                    return text.includes(searchText);
                });
                
                if (!rightPart) {
                    return filteredElements;
                }
                
                // Check if rightPart starts with a combinator (space, >, +, ~)
                const firstChar = rightPart[0];
                const isCombinator = firstChar === ' ' || firstChar === '>' || firstChar === '+' || firstChar === '~';
                if (isCombinator) {
                    const finalResults = [];
                    const seen = new Set();
                    filteredElements.forEach(el => {
                        const rightElements = safeQuery(el, rightPart);
                        rightElements.forEach(rel => {
                            if (!seen.has(rel)) {
                                seen.add(rel);
                                finalResults.push(rel);
                            }
                        });
                    });
                    return finalResults;
                } else {
                    // It is a compound filter on the same element
                    return filteredElements.filter(el => safeMatches(el, rightPart, root.ownerDocument || root));
                }
            }

            function safeMatches(el, selector, doc) {
                if (!el || !selector) return false;
                try {
                    if (!selector.includes(':contains')) {
                        return el.matches(selector);
                    }
                    const simpleContainsRegex = /^([^:\s]+):contains\((['"]?)(.*?)\1\)$/;
                    const match = selector.trim().match(simpleContainsRegex);
                    if (match) {
                        const baseSelector = match[1];
                        const text = match[3];
                        return el.matches(baseSelector) && (el.textContent || "").includes(text);
                    }
                    const allMatched = safeQuery(doc || el.ownerDocument || document, selector);
                    return allMatched.includes(el);
                } catch (e) {
                    return false;
                }
            }

            // Polyfill process environment to prevent crashes in scrapers
            window.process = window.process || { env: {} };

            // Base64 encode/decode
            window.atob = window.atob || function(str) { 
                return window.AndroidBridge.atob(str);
            };
            window.btoa = window.btoa || function(str) {
                return window.AndroidBridge.btoa(str);
            };

            window.vegaModules = {};

            // Crypto polyfill for expo-crypto compatibility
            window.Crypto = window.Crypto || {
                digestStringAsync: async function(algorithm, data) {
                    return window.AndroidBridge.digestString(algorithm, data);
                },
                CryptoDigestAlgorithm: {
                    SHA1: 'SHA-1',
                    SHA256: 'SHA-256',
                    SHA384: 'SHA-384',
                    SHA512: 'SHA-512',
                    MD5: 'MD5'
                }
            };

            // Polyfill fetch to use AndroidBridge for HTTP requests
            window.fetch = async function(url, options) {
                try {
                    // Convert relative URLs to absolute
                    if (typeof url === 'string' && !url.startsWith('http')) {
                        if (url.startsWith('//')) {
                            url = 'https:' + url;
                        } else if (url.startsWith('/')) {
                            url = window.location.origin + url;
                        }
                    }
                    
                    let method = 'GET';
                    let headers = {};
                    let data = null;
                    
                    if (options) {
                        method = options.method || 'GET';
                        if (options.headers) {
                            if (options.headers instanceof Headers) {
                                options.headers.forEach((value, key) => {
                                    headers[key] = value;
                                });
                            } else if (typeof options.headers === 'object') {
                                headers = Object.assign({}, options.headers);
                            }
                        }
                        data = options.body;
                    }
                    
                    const responseStr = await window.AndroidBridge.httpFetch(
                        url, 
                        method, 
                        JSON.stringify(headers), 
                        data ? (typeof data === 'string' ? data : JSON.stringify(data)) : null
                    );
                    
                    const responseObj = JSON.parse(responseStr);
                    const bodyText = responseObj.body || '';
                    
                    const responseHeaders = new Headers();
                    if (responseObj.headers) {
                        for (const [k, v] of Object.entries(responseObj.headers)) {
                            if (Array.isArray(v)) {
                                v.forEach(item => responseHeaders.append(k, item));
                            } else if (v !== null && v !== undefined) {
                                responseHeaders.set(k, String(v));
                            }
                        }
                    }
                    
                    const finalUrl = responseObj.url || url;
                    return {
                        ok: responseObj.status >= 200 && responseObj.status < 300,
                        status: responseObj.status,
                        statusText: responseObj.status >= 200 && responseObj.status < 300 ? 'OK' : 'Error',
                        headers: responseHeaders,
                        url: finalUrl,
                        redirected: !!(responseObj.url && responseObj.url !== url),
                        text: async () => bodyText,
                        json: async () => JSON.parse(bodyText),
                        arrayBuffer: async () => {
                            const encoder = new TextEncoder();
                            return encoder.encode(bodyText).buffer;
                        },
                        blob: async () => new Blob([bodyText]),
                        clone: function() {
                            return Object.assign({}, this);
                        }
                    };
                } catch (e) {
                    console.error("fetch failed via AndroidBridge:", e);
                    throw new TypeError('Failed to fetch: ' + (e.message || e));
                }
            };

            window.providerContext = {
                getBaseUrl: async function(name) {
                    return window.AndroidBridge.getBaseUrl(name);
                },
                openWebView: async function(url, options) {
                    try {
                        const optStr = options ? JSON.stringify(options) : "{}";
                        const res = await window.AndroidBridge.openWebView(url, optStr);
                        return JSON.parse(res);
                    } catch (e) {
                        console.warn("openWebView error:", e);
                        return { data: "", cookies: "", cookie: "", cookieMap: {}, userAgent: "", url: url };
                    }
                },
                kvStore: {
                    get: async function(key) {
                        try {
                            const val = window.AndroidBridge.kvGet(key);
                            if (val === null || val === undefined || val === '') return null;
                            try { return JSON.parse(val); } catch(e) { return val; }
                        } catch(e) { return null; }
                    },
                    set: async function(key, val) {
                        try {
                            const str = (typeof val === 'string') ? val : JSON.stringify(val);
                            window.AndroidBridge.kvSet(key, str);
                        } catch(e) {}
                    },
                    delete: async function(key) {
                        try { window.AndroidBridge.kvDelete(key); } catch(e) {}
                    },
                    remove: async function(key) {
                        try { window.AndroidBridge.kvDelete(key); } catch(e) {}
                    },
                    clear: async function() {
                        try { window.AndroidBridge.kvClear(); } catch(e) {}
                    }
                },
                axios: async function(configOrUrl, config) {
                    let url = "";
                    let method = "GET";
                    let headers = {};
                    let data = null;
                    let cfg = {};
                    if (typeof configOrUrl === 'string') {
                        url = configOrUrl;
                        if (config) {
                            cfg = config;
                            method = config.method || "GET";
                            headers = config.headers || {};
                            data = config.data || null;
                        }
                    } else if (configOrUrl) {
                        cfg = configOrUrl;
                        url = configOrUrl.url || "";
                        method = configOrUrl.method || "GET";
                        headers = configOrUrl.headers || {};
                        data = configOrUrl.data || null;
                    }

                    // Handle maxRedirects === 0 (vital for vegadrive, gofile, hubcloud 302 Location extraction)
                    if (cfg && (cfg.maxRedirects === 0 || cfg.maxRedirects === '0')) {
                        headers['x-max-redirects'] = '0';
                    }

                    // Handle params — append query parameters to URL (critical for Gofile, Movy, etc.)
                    const params = (cfg && cfg.params) || {};
                    if (typeof params === 'object' && Object.keys(params).length > 0) {
                        const separator = url.includes('?') ? '&' : '?';
                        const queryParts = [];
                        for (const [k, v] of Object.entries(params)) {
                            if (v !== null && v !== undefined) {
                                queryParts.push(encodeURIComponent(k) + '=' + encodeURIComponent(String(v)));
                            }
                        }
                        if (queryParts.length > 0) {
                            url = url + separator + queryParts.join('&');
                        }
                    }

                    try {
                        const responseStr = await window.AndroidBridge.httpFetch(
                            url, 
                            method, 
                            JSON.stringify(headers), 
                            data ? (typeof data === 'string' ? data : JSON.stringify(data)) : null
                        );
                        const parsedRes = JSON.parse(responseStr);
                        
                        // Try to parse body as JSON if possible, otherwise return as string
                        let responseData = parsedRes.body;
                        try {
                            responseData = JSON.parse(parsedRes.body);
                        } catch(e) {
                            // body is not JSON, keep as string
                        }
                        
                        const validateStatus = (cfg && cfg.validateStatus) || (status => status >= 200 && status < 300);
                        if (!validateStatus(parsedRes.status)) {
                            const err = new Error('Request failed with status code ' + parsedRes.status + ': ' + (typeof responseData === 'string' ? responseData.substring(0, 100) : ''));
                            err.response = {
                                data: responseData,
                                status: parsedRes.status,
                                headers: parsedRes.headers || {}
                            };
                            throw err;
                        }
                        
                        const resolvedUrl = parsedRes.url || url;
                        return {
                            data: responseData,
                            status: parsedRes.status,
                            headers: parsedRes.headers || {},
                            config: cfg,
                            url: resolvedUrl,
                            request: { responseURL: resolvedUrl }
                        };
                    } catch (e) {
                        // Downgrade 404/stream errors to warnings — they are expected for unavailable content
                        if (e && e.response && (e.response.status === 404 || e.response.status === 403)) {
                            console.warn("axios fetch failed (" + (e.response && e.response.status) + "):", e.message || e);
                        } else {
                            console.error("axios fetch failed: ", e);
                        }
                        throw e;
                    }
                },
                cheerio: {
                    load: function(html) {
                        const safeHtml = html;
                        const parser = new DOMParser();
                        const doc = parser.parseFromString(safeHtml, 'text/html');
                        
                        const selectorFn = function(selector, context) {
                            if (typeof selector === 'string') {
                                if (selector.trim().startsWith('<')) {
                                    const tempDiv = doc.createElement('div');
                                    tempDiv.innerHTML = selector;
                                    return wrapElements(Array.from(tempDiv.childNodes), doc);
                                }
                                
                                let elements;
                                if (context) {
                                    let rawContext;
                                    if (typeof context === 'string') {
                                        const tempDiv = doc.createElement('div');
                                        tempDiv.innerHTML = context;
                                        rawContext = tempDiv;
                                    } else if (context.jquery) {
                                        rawContext = context[0]?._el || context[0];
                                    } else if (context.length !== undefined) {
                                        rawContext = context[0]?._el || context[0];
                                    } else if (context._el) {
                                        rawContext = context._el;
                                    } else {
                                        rawContext = context;
                                    }
                                    if (rawContext) {
                                        elements = safeQuery(rawContext, selector);
                                    } else if (rawContext && rawContext.length && rawContext[0]) {
                                        elements = safeQuery(rawContext[0], selector);
                                    } else if (rawContext && rawContext._el) {
                                        elements = safeQuery(rawContext._el, selector);
                                    } else {
                                        elements = [];
                                    }
                                } else {
                                    elements = safeQuery(doc, selector);
                                }
                                return wrapElements(elements, doc);
                            }
                            if (selector instanceof Node || selector instanceof Element) {
                                return wrapElements([selector], doc);
                            }
                            if (selector && selector._el) {
                                return wrapElements([selector._el], doc);
                            }
                            if (Array.isArray(selector)) {
                                return wrapElements(selector.map(s => s._el || s).filter(Boolean), doc);
                            }
                            if (selector && selector.length !== undefined && selector.toArray) {
                                // already a wrapped object
                                return selector;
                            }
                            return wrapElements([], doc);
                        };
                        
                        selectorFn.html = function() {
                            return doc.documentElement.innerHTML;
                        };
                        selectorFn.root = function() {
                            return wrapElements([doc.documentElement], doc);
                        };
                        
                        return selectorFn;
                    }
                },
                commonHeaders: {
                    "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                }
            };

            window.providerContext.providerValue = '';
            window.providerContext.axios.get = (url, config) => window.providerContext.axios(url, { ...config, method: 'GET' });
            window.providerContext.axios.post = (url, data, config) => window.providerContext.axios(url, { ...config, method: 'POST', data });
            window.providerContext.axios.put = (url, data, config) => window.providerContext.axios(url, { ...config, method: 'PUT', data });
            window.providerContext.axios.delete = (url, config) => window.providerContext.axios(url, { ...config, method: 'DELETE' });
            window.providerContext.axios.head = (url, config) => window.providerContext.axios(url, { ...config, method: 'HEAD' });
            window.providerContext.axios.patch = (url, data, config) => window.providerContext.axios(url, { ...config, method: 'PATCH', data });
            window.providerContext.axios.request = (config) => window.providerContext.axios(config);

            function createMockNode(el) {
                if (!el) return null;
                if (el._mockNode) return el._mockNode;
                
                const type = el.nodeType === 1 ? 'tag' : (el.nodeType === 3 ? 'text' : 'comment');
                const mockNode = {
                    _el: el,
                    type: type,
                    attribs: {},
                    get children() {
                        return Array.from(el.childNodes).map(child => createMockNode(child)).filter(Boolean);
                    },
                    get parent() {
                        return createMockNode(el.parentNode);
                    },
                    get prev() {
                        return createMockNode(el.previousSibling);
                    },
                    get next() {
                        return createMockNode(el.nextSibling);
                    }
                };
                
                if (type === 'tag') {
                    mockNode.name = el.localName || el.tagName?.toLowerCase() || '';
                } else {
                    mockNode.data = el.nodeValue || el.textContent || '';
                }
                
                if (el.attributes) {
                    for (let attr of el.attributes) {
                        mockNode.attribs[attr.name] = attr.value;
                    }
                }
                
                el._mockNode = mockNode;
                return mockNode;
            }

             function wrapElements(elements, doc, prevObject) {
                const wrapped = {
                    length: elements.length,
                    prevObject: prevObject || null,
                    end: function() {
                        return this.prevObject || wrapElements([], doc);
                    },
                    [Symbol.iterator]: function*() {
                        for (let i = 0; i < this.length; i++) {
                            yield this[i];
                        }
                    },
                    text: function() {
                        if (elements.length === 0) return "";
                        return Array.from(elements).map(el => el.textContent).join(" ").trim();
                    },
                    attr: function(name, value) {
                        if (elements.length === 0) return value !== undefined ? this : undefined;
                        if (!name) return undefined;
                        if (value !== undefined) {
                            elements.forEach(el => el.setAttribute(name, value));
                            return this;
                        }
                        return elements[0].getAttribute(name) || undefined;
                    },
                    find: function(selector) {
                        const found = [];
                        elements.forEach(el => {
                            safeQuery(el, selector).forEach(subEl => {
                                found.push(subEl);
                            });
                        });
                        return wrapElements(found, doc, this);
                    },
                    next: function(selector) {
                        const nextEls = [];
                        elements.forEach(el => {
                            let next = el.nextElementSibling;
                            while (next) {
                                if (!selector || safeMatches(next, selector, doc)) {
                                    nextEls.push(next);
                                    break;
                                }
                                next = next.nextElementSibling;
                            }
                        });
                        return wrapElements(nextEls, doc, this);
                    },
                    prev: function(selector) {
                        const prevEls = [];
                        elements.forEach(el => {
                            let prev = el.previousElementSibling;
                            while (prev) {
                                if (!selector || safeMatches(prev, selector, doc)) {
                                    prevEls.push(prev);
                                    break;
                                }
                                prev = prev.previousElementSibling;
                            }
                        });
                        return wrapElements(prevEls, doc, this);
                    },
                    nextUntil: function(selector) {
                        const els = [];
                        elements.forEach(el => {
                            let next = el.nextElementSibling;
                            while (next) {
                                if (selector && safeMatches(next, selector, doc)) break;
                                els.push(next);
                                next = next.nextElementSibling;
                            }
                        });
                        return wrapElements(els, doc, this);
                    },
                    nextAll: function(selector) {
                        const nextEls = [];
                        elements.forEach(el => {
                            let next = el.nextElementSibling;
                            while (next) {
                                if (!selector || safeMatches(next, selector, doc)) {
                                    nextEls.push(next);
                                }
                                next = next.nextElementSibling;
                            }
                        });
                        const uniqueEls = Array.from(new Set(nextEls));
                        return wrapElements(uniqueEls, doc, this);
                    },
                    prevAll: function(selector) {
                        const prevEls = [];
                        elements.forEach(el => {
                            let prev = el.previousElementSibling;
                            while (prev) {
                                if (!selector || safeMatches(prev, selector, doc)) {
                                    prevEls.push(prev);
                                }
                                prev = prev.previousElementSibling;
                            }
                        });
                        const uniqueEls = Array.from(new Set(prevEls));
                        return wrapElements(uniqueEls, doc, this);
                    },
                    parents: function(selector) {
                        const parentsEls = [];
                        elements.forEach(el => {
                            let par = el.parentElement;
                            while (par) {
                                if (!selector || safeMatches(par, selector, doc)) {
                                    parentsEls.push(par);
                                }
                                par = par.parentElement;
                            }
                        });
                        const uniqueEls = Array.from(new Set(parentsEls));
                        return wrapElements(uniqueEls, doc, this);
                    },
                    clone: function() {
                        const cloned = elements.map(el => el.cloneNode(true));
                        return wrapElements(cloned, doc, this);
                    },
                    closest: function(selector) {
                        const closestEls = [];
                        elements.forEach(el => {
                            if (el.closest) {
                                const closest = el.closest(selector);
                                if (closest) closestEls.push(closest);
                            }
                        });
                        return wrapElements(closestEls, doc, this);
                    },
                    parent: function() {
                        const parents = [];
                        elements.forEach(el => {
                            if (el.parentElement) parents.push(el.parentElement);
                        });
                        return wrapElements(parents, doc, this);
                    },
                    children: function(selector) {
                        const childEls = [];
                        elements.forEach(el => {
                            if (el.children) {
                                Array.from(el.children).forEach(child => {
                                    if (!selector || safeMatches(child, selector, doc)) {
                                        childEls.push(child);
                                    }
                                });
                            }
                        });
                        return wrapElements(childEls, doc, this);
                    },
                    first: function() {
                        return wrapElements(elements.length > 0 ? [elements[0]] : [], doc, this);
                    },
                    last: function() {
                        return wrapElements(elements.length > 0 ? [elements[elements.length - 1]] : [], doc, this);
                    },
                    eq: function(index) {
                        return wrapElements(index >= 0 && index < elements.length ? [elements[index]] : [], doc, this);
                    },
                    each: function(callback) {
                        elements.forEach((el, idx) => {
                            const mockNode = createMockNode(el);
                            callback.call(mockNode, idx, mockNode);
                        });
                        return this;
                    },
                    map: function(callback) {
                        const res = Array.from(elements).map((el, idx) => {
                            const mockNode = createMockNode(el);
                            return callback.call(mockNode, idx, mockNode);
                        });
                        
                        function wrapMapResult(arr) {
                            const nativeSlice = arr.slice;
                            arr.get = function(index) {
                                if (index === undefined) return arr;
                                return arr[index];
                            };
                            arr.toArray = function() { return arr; };
                            arr.slice = function(start, end) {
                                return wrapMapResult(nativeSlice.call(arr, start, end));
                            };
                            return arr;
                        }
                        
                        return wrapMapResult(res);
                    },
                    filter: function(selector) {
                        if (typeof selector === 'string') {
                            return wrapElements(elements.filter(el => safeMatches(el, selector, doc)), doc, this);
                        } else if (typeof selector === 'function') {
                            return wrapElements(elements.filter((el, idx) => {
                                const mockNode = createMockNode(el);
                                return selector.call(mockNode, idx, mockNode);
                            }), doc, this);
                        }
                        return this;
                    },
                    html: function() {
                        if (elements.length === 0) return "";
                        return elements[0].innerHTML;
                    },
                    val: function() {
                        if (elements.length === 0) return undefined;
                        return elements[0].value;
                    },
                    hasClass: function(className) {
                        return elements.some(el => el.classList && el.classList.contains(className));
                    },
                    is: function(selector) {
                        return elements.some(el => safeMatches(el, selector, doc));
                    },
                    toArray: function() {
                        return Array.from(elements).map(el => wrapElements([el], doc, this));
                    },
                    get: function(index) {
                        if (index === undefined) {
                            return elements.map(el => createMockNode(el));
                        }
                        return createMockNode(elements[index]);
                    },
                    data: function(name, value) {
                        if (name === undefined) {
                            if (elements.length === 0) return {};
                            const dataObj = {};
                            const el = elements[0];
                            if (el.attributes) {
                                for (let attr of el.attributes) {
                                    if (attr.name.startsWith('data-')) {
                                        const key = attr.name.substring(5).replace(/-([a-z])/g, g => g[1].toUpperCase());
                                        dataObj[key] = attr.value;
                                    }
                                }
                            }
                            return dataObj;
                        }
                        if (value !== undefined) {
                            const attrName = 'data-' + name.replace(/([A-Z])/g, '-$1').toLowerCase();
                            elements.forEach(el => {
                                if (el.setAttribute) el.setAttribute(attrName, value);
                            });
                            return this;
                        }
                        const attrName = 'data-' + name.replace(/([A-Z])/g, '-$1').toLowerCase();
                        return this.attr(attrName);
                    },
                    contents: function() {
                        const allNodes = [];
                        elements.forEach(el => {
                            Array.from(el.childNodes).forEach(child => allNodes.push(child));
                        });
                        return wrapElements(allNodes, doc, this);
                    },
                    siblings: function(selector) {
                        const siblingEls = [];
                        elements.forEach(el => {
                            if (el.parentElement) {
                                Array.from(el.parentElement.children).forEach(sibling => {
                                    if (sibling !== el && (!selector || safeMatches(sibling, selector, doc))) {
                                        siblingEls.push(sibling);
                                    }
                                });
                            }
                        });
                        return wrapElements(siblingEls, doc, this);
                    },
                    addClass: function(className) {
                        elements.forEach(el => el.classList && el.classList.add(className));
                        return this;
                    },
                    removeClass: function(className) {
                        elements.forEach(el => el.classList && el.classList.remove(className));
                        return this;
                    },
                    remove: function() {
                        elements.forEach(el => el.parentNode && el.parentNode.removeChild(el));
                        return this;
                    },
                    replaceWith: function(content) {
                        elements.forEach(el => {
                            if (typeof content === 'string') {
                                const tempDiv = doc.createElement('div');
                                tempDiv.innerHTML = content;
                                while (tempDiv.firstChild) {
                                    el.parentNode.insertBefore(tempDiv.firstChild, el);
                                }
                                el.parentNode.removeChild(el);
                            }
                        });
                        return this;
                    },
                    not: function(selector) {
                        if (typeof selector === 'string') {
                            return wrapElements(elements.filter(el => !safeMatches(el, selector, doc)), doc, this);
                        }
                        return this;
                    },
                    index: function() {
                        if (elements.length === 0) return -1;
                        const el = elements[0];
                        if (!el.parentElement) return -1;
                        return Array.from(el.parentElement.children).indexOf(el);
                    },
                    slice: function(start, end) {
                        return wrapElements(Array.from(elements).slice(start, end), doc, this);
                    }
                };
                
                wrapped.attribs = {};
                for (let i = 0; i < elements.length; i++) {
                    const el = elements[i];
                    if (el) {
                        const mockNode = createMockNode(el);
                        wrapped[i] = mockNode;
                        if (i === 0) {
                            wrapped.attribs = mockNode.attribs;
                        }
                    }
                }
                return wrapped;
            }
        """.trimIndent()
    }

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

        val compatJs = com.samyak.player.net.VegaCompatJs.buildCompatJs(CHROME_USER_AGENT, isTv = false)
        evalJsAsync(compatJs + "\nwindow.AndroidBridge.onResult('__CALLBACK_ID__', 'ok');")
        isCompatInjected = true
    }

    internal fun buildRepoUrls(repoUrl: String): List<String> {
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
        val resolvedRepo = resolveRepoUrl(repoUrl).ifBlank { resolveRepoUrl(firstActiveVegaRepoUrl()) }
        if (resolvedRepo.isBlank()) {
            Log.w(TAG, "No Vega repository URL configured for $providerValue")
            return
        }
        val cacheKey = "${resolvedRepo}::${providerValue}"
        // BUG-002 fix: sanitize providerValue before embedding in JS to prevent code injection
        val safeProviderValue = providerValue
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\r", "\\r")
            .replace("\n", "\\n")
        val checkEpisodes = requireEpisodes && !missingEpisodesModules.contains(cacheKey)
        // Skip if already verified in JS memory with required modules loaded
        if (loadedScrapers.contains(cacheKey)) {
            val isActuallyLoaded = try {
                val check = evalJsAsync("""
                    const m = (typeof window.vegaModules !== 'undefined') ? window.vegaModules['$safeProviderValue'] : null;
                    const epLoaded = !${checkEpisodes} || !!m['episodes'];
                    const isReady = !!m && (!!m['catalog'] || !!m['posts']) && !!m['stream'] && epLoaded;
                    window.AndroidBridge.onResult('__CALLBACK_ID__', isReady ? '1' : '0');
                """.trimIndent())
                check == "1"
            } catch (e: Exception) {
                false
            }

            if (isActuallyLoaded) {
                // Still update providerValue on context safely
                evalJsDirect("""
                    if (typeof window.providerContext === 'undefined') { window.providerContext = {}; }
                    window.providerContext.providerValue = '$safeProviderValue';
                """.trimIndent())
                return
            } else {
                Log.w(TAG, "Scraper $providerValue missing required modules in JS runtime. Reloading...")
                loadedScrapers.remove(cacheKey)
            }
        }

        // Pre-warm dynamic base URLs on IO before JS calls getBaseUrl() on the JavaBridge thread
        withContext(Dispatchers.IO) { ensureBaseUrlsFetched() }

        injectCompatibilityLayer()

        // Set the providerValue on the context so scrapers can access it safely
        evalJsDirect("""
            if (typeof window.providerContext === 'undefined') { window.providerContext = {}; }
            window.providerContext.providerValue = '$safeProviderValue';
        """.trimIndent())

        // Priority order of repositories (including jsDelivr mirrors) to fetch scraper modules in parallel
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

        val loadedModules = mutableSetOf<String>()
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
                val escapedProviderValue = providerValue.replace("\\", "\\\\").replace("'", "\\'")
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
                loadedModules.addAll(pendingLoaded)
                Log.d(TAG, "Loaded modules in parallel for $providerValue: $loadedModules")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to evaluate module batch for $providerValue: ${e.message}")
            }
        }
        if ("catalog" in loadedModules || "posts" in loadedModules) {
            loadedScrapers.add("${resolvedRepo}::${providerValue}")
        }
    }

    suspend fun loadScraper(repoUrl: String, providerValue: String) = runnerMutex.withLock {
        loadScraperInternal(repoUrl, providerValue)
    }

    suspend fun fetchManifest(repoUrl: String): List<VegaProvider> {
        val trimmedInput = repoUrl.trim()
        val lowerPath = trimmedInput.lowercase().substringBefore("?").substringBefore("#")

        // Support direct .json sources (e.g. movies.json VOD scraper map or direct manifest.json URL)
        if (lowerPath.endsWith(".json") && !lowerPath.endsWith("/manifest.json")) {
            val directCandidates = listOfNotNull(trimmedInput, toJsDelivrMirror(trimmedInput)).distinct()
            for (directUrl in directCandidates) {
                try {
                    val request = Request.Builder().url(directUrl).build()
                    val jsonText = withContext(Dispatchers.IO) {
                        httpClient.newCall(request).execute().use { response ->
                            if (!response.isSuccessful) return@use ""
                            response.body?.string() ?: ""
                        }
                    }
                    if (jsonText.isNotBlank()) {
                        val detected = ProviderDetectionEngine.classifyContent(jsonText, directUrl)
                        if (detected.sourceKind == ProviderDetectionEngine.SourceKind.VOD_MANIFEST &&
                            detected.manifestEntries.isNotEmpty()
                        ) {
                            return detected.manifestEntries
                        }
                        if (detected.sourceKind == ProviderDetectionEngine.SourceKind.VOD_SCRAPER_MAP &&
                            detected.scraperEntries.isNotEmpty()
                        ) {
                            return handleVodScraperMapDetection(directUrl, detected.scraperEntries)
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Direct JSON manifest check failed for $directUrl: ${e.message}")
                }
            }
        }

        val reposToTry = buildRepoUrls(repoUrl)
        return fetchManifestFromRepoRoots(reposToTry)
    }

    private suspend fun handleVodScraperMapDetection(
        sourceUrl: String,
        entries: Map<String, ProviderDetectionEngine.ScraperEndpoint>
    ): List<VegaProvider> {
        synchronized(baseUrlsLock) {
            mergeBaseUrlEntries(entries)
            baseUrlsFetched = true
        }
        ProviderDetectionEngine.recordDiscoveredEndpoints(entries)
        val candidateRepos = (buildRepoUrlsFromResolved(sourceUrl) + activeVegaProviderUrls()
            .filter { !it.lowercase().substringBefore("?").substringBefore("#").endsWith(".json") }
            .flatMap { buildRepoUrls(it) })
            .distinct()
        val baseManifest = if (candidateRepos.isNotEmpty()) {
            runCatching { fetchManifestFromRepoRoots(candidateRepos) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        return mapScraperEntriesToProviders(entries, baseManifest)
    }

    private fun mapScraperEntriesToProviders(
        entries: Map<String, ProviderDetectionEngine.ScraperEndpoint>,
        baseManifest: List<VegaProvider>
    ): List<VegaProvider> {
        val matched = linkedMapOf<String, VegaProvider>()
        for ((key, ep) in entries) {
            val existing = baseManifest.firstOrNull {
                it.value.equals(key, ignoreCase = true) ||
                    it.display_name.equals(ep.name, ignoreCase = true) ||
                    it.display_name.equals(key, ignoreCase = true)
            }
            if (existing != null) {
                matched[existing.value] = existing.copy(
                    display_name = ep.name.ifBlank { existing.display_name }
                )
            } else {
                matched[key] = VegaProvider(
                    display_name = ep.name.ifBlank { key },
                    value = key,
                    version = "1.0",
                    type = "global"
                )
            }
        }
        return matched.values.toList()
    }

    private suspend fun fetchManifestFromRepoRoots(reposToTry: List<String>): List<VegaProvider> {
        var lastException: Exception? = null
        for (repo in reposToTry) {
            try {
                val url = if (repo.lowercase().endsWith(".json")) repo else "$repo/manifest.json"
                val request = Request.Builder().url(url).build()
                val jsonText = withContext(Dispatchers.IO) {
                    httpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) throw Exception("Failed to fetch manifest from $url: code ${response.code}")
                        response.body?.string() ?: "[]"
                    }
                }
                val detected = ProviderDetectionEngine.classifyContent(jsonText, url)
                if (detected.sourceKind == ProviderDetectionEngine.SourceKind.VOD_SCRAPER_MAP &&
                    detected.scraperEntries.isNotEmpty()
                ) {
                    return handleVodScraperMapDetection(url, detected.scraperEntries)
                }
                val arr = JSONArray(jsonText)
                val list = mutableListOf<VegaProvider>()
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val rawIcon = item.optString("icon", "").trim()
                    val resolvedIcon = when {
                        rawIcon.isBlank() -> ""
                        rawIcon.startsWith("http://", ignoreCase = true) || rawIcon.startsWith("https://", ignoreCase = true) -> rawIcon
                        rawIcon.startsWith("//") -> "https:$rawIcon"
                        rawIcon.startsWith("/") -> "${repo.trimEnd('/')}$rawIcon"
                        else -> "${repo.trimEnd('/')}/$rawIcon"
                    }
                    list.add(VegaProvider(
                        display_name = item.optString("display_name", ""),
                        value = item.optString("value", ""),
                        version = item.optString("version", ""),
                        icon = resolvedIcon,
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
            (async function() {
                try {
                    window.providerGlobal = window.__vegaGetProviderGlobal('$providerValue');
                    const localContext = window.__vegaMakeLocalContext('$providerValue');
                    let mod = (window.vegaModules && window.vegaModules['$providerValue']) ? window.vegaModules['$providerValue']['catalog'] : null;
                    mod = mod || {};
                    let catalogArr = [];
                    let genresArr = [];
                    if (typeof mod === 'function') {
                        const res = await mod({ providerContext: localContext, signal: window.__vegaCreateSignal() });
                        if (Array.isArray(res)) { catalogArr = res; }
                        else if (res) { catalogArr = res.catalog || []; genresArr = res.genres || []; }
                    } else if (typeof mod.getCatalog === 'function') {
                        const res = await mod.getCatalog({ providerContext: localContext, signal: window.__vegaCreateSignal() });
                        if (Array.isArray(res)) { catalogArr = res; }
                        else if (res) { catalogArr = res.catalog || []; genresArr = res.genres || []; }
                    } else if (mod.catalog) {
                        catalogArr = typeof mod.catalog === 'function' ? await mod.catalog({ providerContext: localContext, signal: window.__vegaCreateSignal() }) : mod.catalog;
                    } else if (mod.default) {
                        if (typeof mod.default === 'function') {
                            const res = await mod.default({ providerContext: localContext, signal: window.__vegaCreateSignal() });
                            if (Array.isArray(res)) { catalogArr = res; }
                            else if (res) { catalogArr = res.catalog || []; genresArr = res.genres || []; }
                        } else if (typeof mod.default.getCatalog === 'function') {
                            const res = await mod.default.getCatalog({ providerContext: localContext, signal: window.__vegaCreateSignal() });
                            if (Array.isArray(res)) { catalogArr = res; }
                            else if (res) { catalogArr = res.catalog || []; genresArr = res.genres || []; }
                        } else if (mod.default.catalog) {
                            catalogArr = typeof mod.default.catalog === 'function' ? await mod.default.catalog({ providerContext: localContext, signal: window.__vegaCreateSignal() }) : mod.default.catalog;
                        } else if (Array.isArray(mod.default)) {
                            catalogArr = mod.default;
                        }
                    } else if (Array.isArray(mod)) {
                        catalogArr = mod;
                    }
                    if (!genresArr.length && mod.genres) {
                        genresArr = typeof mod.genres === 'function' ? await mod.genres({ providerContext: localContext, signal: window.__vegaCreateSignal() }) : mod.genres;
                    } else if (!genresArr.length && mod.default && mod.default.genres) {
                        genresArr = typeof mod.default.genres === 'function' ? await mod.default.genres({ providerContext: localContext, signal: window.__vegaCreateSignal() }) : mod.default.genres;
                    }
                    window.AndroidBridge.onResult('__CALLBACK_ID__', JSON.stringify({ catalog: Array.isArray(catalogArr) ? catalogArr : [], genres: Array.isArray(genresArr) ? genresArr : [] }));
                } catch(e) {
                    console.error("getCatalog error:", e);
                    window.AndroidBridge.onResult('__CALLBACK_ID__', JSON.stringify({ catalog: [], genres: [] }));
                }
            })();
        """.trimIndent()
        
        val jsonStr = evalJsWithWebViewRecovery(repoUrl, providerValue, jsCode = jsCode)
        val obj = JSONObject(jsonStr)
        val catalogArr = obj.optJSONArray("catalog") ?: JSONArray()
        val genresArr = obj.optJSONArray("genres") ?: JSONArray()
        
        val catalog = mutableListOf<VegaCatalog>()
        for (i in 0 until catalogArr.length()) {
            val item = catalogArr.getJSONObject(i)
            catalog.add(VegaCatalog(item.optString("title", ""), item.optString("filter", "")))
        }
        
        val genres = mutableListOf<VegaCatalog>()
        for (i in 0 until genresArr.length()) {
            val item = genresArr.getJSONObject(i)
            genres.add(VegaCatalog(item.optString("title", ""), item.optString("filter", "")))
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
                val cachedCats = MovieCacheStore.getInstance(context).getCategories(repoUrl, providerValue)
                val cachedDefault = cachedCats?.firstOrNull()?.filter
                if (!cachedDefault.isNullOrBlank()) {
                    actualFilter = cachedDefault
                } else {
                    val (catalog, _) = getCatalogInternal(repoUrl, providerValue)
                    val defaultFilter = catalog.firstOrNull()?.filter
                    if (!defaultFilter.isNullOrBlank()) {
                        actualFilter = defaultFilter
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error resolving default catalog filter for $providerValue: ${e.message}")
            }
            if (actualFilter.isBlank()) {
                actualFilter = when (providerValue) {
                    "autoEmbed" -> "/top/catalog/movie/top.json"
                    "kissKh" -> "/api/DramaList/List?type=0&sub=0&country=0&status=0&order=2"
                    else -> ""
                }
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
                image = item.optString("image", "")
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
                image = item.optString("image", "")
            ))
        }
        posts
    }

    private suspend fun resolveVertexProvider(repoUrl: String): com.vertex.providerengine.provider.Provider? =
        withContext(Dispatchers.IO) {
            if (!repoUrl.startsWith("vertex://")) return@withContext null
            val providerId = repoUrl.removePrefix("vertex://")
            val engine = VertexEngineManager.getInstance(context)
            engine.registry.getById(providerId)
                ?: engine.configStore.getById(providerId)?.let { engine.registry.registerFromConfig(it) }
        }

    suspend fun getMeta(repoUrl: String, providerValue: String, link: String): VegaMeta {
        resolveVertexProvider(repoUrl)?.let { vertexProvider ->
            val meta = withContext(Dispatchers.IO) { vertexProvider.getMetadata(link).data }
                ?: return VegaMeta("", "", "", "", "movie", emptyList())
            val isSeries = meta.contentType == com.vertex.providerengine.models.ContentType.SERIES ||
                meta.seasonUrls.isNotEmpty()
            val mappedLinks = when {
                meta.seasonUrls.isNotEmpty() -> meta.seasonUrls.map { season ->
                    VegaLink(
                        title = season.title,
                        episodesLink = season.seasonUrl,
                        seasonNumber = season.seasonNumber.toString()
                    )
                }
                meta.linkList.isNotEmpty() -> meta.linkList.map { group ->
                    VegaLink(
                        title = group.title,
                        episodesLink = group.episodesLink,
                        directLinks = group.directLinks.map { dl ->
                            VegaDirectLink(title = dl.title, link = dl.link, type = dl.type)
                        }
                    )
                }
                meta.discoveredStreams.isNotEmpty() -> listOf(
                    VegaLink(
                        title = "Watch Now",
                        directLinks = meta.discoveredStreams.map { s ->
                            VegaDirectLink(
                                title = listOfNotNull(s.server.takeIf { it.isNotBlank() }, s.quality).joinToString(" ").ifBlank { s.format.name },
                                link = s.url,
                                type = if (s.format == com.vertex.providerengine.models.StreamFormat.HLS) "hls" else "mp4"
                            )
                        }
                    )
                )
                meta.isCategoryListing && meta.listingPosts.isNotEmpty() -> listOf(
                    VegaLink(
                        title = meta.title.ifBlank { "Items" },
                        directLinks = meta.listingPosts.map { p ->
                            VegaDirectLink(
                                title = p.title,
                                link = p.contentUrl,
                                type = "movie",
                                image = p.imageUrl
                            )
                        }
                    )
                )
                else -> listOf(
                    VegaLink(
                        title = "Play",
                        directLinks = listOf(
                            VegaDirectLink(
                                title = meta.title.ifBlank { "Stream" },
                                link = meta.sourceUrl ?: link,
                                type = if (isSeries) "series" else "movie"
                            )
                        )
                    )
                )
            }
            return VegaMeta(
                title = meta.title,
                synopsis = meta.description.orEmpty(),
                image = meta.poster ?: meta.backdrop ?: "",
                imdbId = meta.imdbId.orEmpty(),
                type = if (isSeries) "series" else "movie",
                linkList = mappedLinks
            )
        }
        return getVegaMeta(repoUrl, providerValue, link)
    }

    private suspend fun getVegaMeta(repoUrl: String, providerValue: String, link: String): VegaMeta = runnerMutex.withLock {
        loadScraperInternal(repoUrl, providerValue)
        val safeLink = link.replace("\\", "\\\\").replace("'", "\\'")
        val jsCode = """
            try {
                if (!window.providerContext) {
                    window.providerContext = {};
                }
                const mod = (window.vegaModules && window.vegaModules['$providerValue']) ? window.vegaModules['$providerValue']['meta'] : null;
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
                window.providerGlobal = window.__vegaGetProviderGlobal('$providerValue');
                const localContext = window.__vegaMakeLocalContext('$providerValue');
                const res = await fn({ link: '$safeLink', provider: '$providerValue', providerValue: '$providerValue', signal: window.__vegaCreateSignal(), providerContext: localContext });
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
                return VegaMeta(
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
                    .map(::toAppVegaLink)
            )
        }
        
        return VegaMeta(
            title = cleanTitle(obj.optString("title", "")),
            synopsis = obj.optString("synopsis", ""),
            image = obj.optString("image", ""),
            imdbId = obj.optString("imdbId", ""),
            type = obj.optString("type", "movie"),
            linkList = linkList
        )
    }

    suspend fun getStream(
        repoUrl: String,
        providerValue: String,
        link: String,
        type: String,
        probeStreams: Boolean = true
    ): List<VegaStream> {
        // Direct playable media shortcut (.m3u8, .mp4, .mkv, .ts, etc.)
        val cleanL = link.trim().lowercase()
        val isDirectMedia = cleanL.endsWith(".m3u8") || cleanL.endsWith(".mp4") ||
            cleanL.endsWith(".mkv") || cleanL.endsWith(".ts") || cleanL.endsWith(".mpd") ||
            cleanL.contains(".m3u8?") || cleanL.contains(".mp4?") || cleanL.contains(".mkv?")
        if (isDirectMedia) {
            return attachJarCookies(listOf(VegaStream("Direct Source", link.trim(), "mp4", "HD")))
        }
        resolveVertexProvider(repoUrl)?.let { vertexProvider ->
            val streams = withContext(Dispatchers.IO) {
                vertexProvider.getStreams(link).data.orEmpty()
                    .filter { it.format != com.vertex.providerengine.models.StreamFormat.EMBED }
            }
            return streams.map { s ->
                VegaStream(
                    server = s.server.ifBlank { s.format.name },
                    link = s.url,
                    type = s.format.name.lowercase(),
                    quality = s.quality?.takeIf { it.isNotBlank() } ?: "Auto",
                    headers = s.headers.takeIf { it.isNotEmpty() }
                )
            }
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
        // Returns (streams, isHardNetworkOrHttpError) so HTTP timeouts/403/5xx fail fast
        // without wasting another 15s repeating the exact same broken link under alternateType.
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
            // Use safeProviderValue (already escaped above) so the JS key matches
            // what loadScraperInternal stored in window.vegaModules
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

        // 3. Fallback: if empty without a hard network/timeout failure, retry with alternate type
        if (streams.isEmpty() && !hardFail) {
            val alternateType = if (type.equals("movie", ignoreCase = true)) "series" else "movie"
            Log.d(TAG, "No streams for type '$type', retrying with alternate type '$alternateType'")
            val altRes = resolveWithJs(alternateType)
            streams = altRes.first
            hardFail = altRes.second
        }

        // Auto-recovery retry: if still empty without hard network/timeout failure, reload scraper once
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
        if (!probeStreams || prioritized.size <= 1) return prioritized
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

    private fun toAppVegaLink(parsed: com.samyak.player.net.VegaEpisodeHelper.ParsedVegaLink): VegaLink =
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

    suspend fun getEpisodes(repoUrl: String, providerValue: String, url: String): List<VegaLink> {
        resolveVertexProvider(repoUrl)?.let { vertexProvider ->
            val cleanInputUrl = com.samyak.player.net.VegaEpisodeHelper.cleanOptionalField(url) ?: return emptyList()
            val eps = withContext(Dispatchers.IO) { vertexProvider.getEpisodes(cleanInputUrl).data.orEmpty() }
            return eps.map { ep ->
                VegaLink(
                    title = ep.title,
                    episodesLink = ep.episodeUrl,
                    directLinks = listOf(
                        VegaDirectLink(
                            title = ep.title,
                            link = ep.episodeUrl,
                            type = "series",
                            image = ep.thumbnail,
                            duration = ep.duration,
                            episodeNumber = ep.episodeNumber?.toString(),
                            seasonNumber = ep.seasonNumber?.toString()
                        )
                    ),
                    image = ep.thumbnail,
                    duration = ep.duration,
                    episodeNumber = ep.episodeNumber?.toString(),
                    seasonNumber = ep.seasonNumber?.toString()
                )
            }
        }
        return getVegaEpisodes(repoUrl, providerValue, url)
    }

    private suspend fun getVegaEpisodes(repoUrl: String, providerValue: String, url: String): List<VegaLink> = runnerMutex.withLock {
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
                .map(::toAppVegaLink)
        }

        loadScraperInternal(repoUrl, providerValue, requireEpisodes = true)
        var links = try {
            runEpisodesJs()
        } catch (e: Exception) {
            Log.w(TAG, "First getEpisodes pass failed for $providerValue: ${e.message}")
            emptyList()
        }

        // Retry once after evicting module cache if empty or failed
        if (links.isEmpty()) {
            val resolvedRepo = resolveRepoUrl(repoUrl).ifBlank { resolveRepoUrl(firstActiveVegaRepoUrl()) }
            val cacheKey = "${resolvedRepo}::${providerValue}"
            if (!missingEpisodesModules.contains(cacheKey)) {
                Log.w(TAG, "No episodes returned for $providerValue, reloading scraper and retrying once...")
                loadedScrapers.remove(cacheKey)
                loadScraperInternal(repoUrl, providerValue, requireEpisodes = true)
                links = runEpisodesJs()
            }
        }

        return@withLock links
    }

    fun destroy() {
        mainHandler.post {
            webView?.let { oldWebView ->
                // BUG-019 fix: separate try/catch blocks so destroy() always runs even if clearCache throws
                try {
                    oldWebView.stopLoading()
                    oldWebView.clearHistory()
                } catch (e: Exception) {
                    Log.w(TAG, "Error stopping/clearing WebView history: ${e.message}")
                }
                try {
                    oldWebView.clearCache(true)
                } catch (e: Exception) {
                    Log.w(TAG, "Error clearing WebView cache: ${e.message}")
                }
                try {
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
                // Find the closing of this assignment (next "\")"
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
        
        // 1. Broaden the container to support standard WordPress entry-content classes
        patched = patched.replace(
            "container=$(\".page-body\")",
            "container=$(\".entry-content, .post-inner, .post-content, .page-body, .page-content, article, #content\")"
        )
        
        // 2. Fix the title selector which was hardcoded to Google search result attributes
        patched = patched.replace(
            "title=container.find('h2[data-ved=\"2ahUKEwjL0NrBk4vnAhWlH7cAHRCeAlwQ3B0oATAfegQIFBAM\"],h2[data-ved=\"2ahUKEwiP0pGdlermAhUFYVAKHV8tAmgQ3B0oATAZegQIDhAM\"]').text()",
            "title=($(\"h1.entry-title, h1.post-title, h1.title, .entry-title, h1\").first().text().trim() || container.find(\"h2\").first().text().trim() || \"\")"
        )
        
        // 3. Fallback for image sourcing
        patched = patched.replace(
            "image=container.find('img[decoding=\"async\"]').attr(\"src\")||\"\"",
            "image=(container.find('img[decoding=\"async\"]').attr(\"src\") || container.find('img[data-lazy-src]').attr('data-lazy-src') || container.find('img').first().attr('src') || \"\")"
        )
        
        // 4. Fallback for synopsis
        patched = patched.replace(
            "synopsis=container.find('strong:contains(\"DESCRIPTION\")').parent().text().replace(\"DESCRIPTION:\",\"\")",
            "synopsis=(container.find('strong:contains(\"DESCRIPTION\"), strong:contains(\"PLOT\"), strong:contains(\"Synopsis\"), strong:contains(\"Story\")').parent().text().replace(/DESCRIPTION:|PLOT:|Synopsis:|Story:/gi, \"\").trim() || container.find('.synopsis').text().trim() || \"\")"
        )
        
        return patched
    }

    private fun patchVegaMetaJs(js: String): String {
        var patched = js
        
        // 1. Broaden the title selector to support standard entry-title and h1 classes
        patched = patched.replace(
            "let title=$(\"h1.post-title\").text().trim();",
            "let title=$(\"h1.entry-title, h1.post-title, h1.title, .entry-title, h1\").first().text().trim();"
        )
        
        // 2. Prevent crash if 'list' is undefined when no hr is found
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
        // Cap verification polling and challenge timeouts so ad-gated mirrors fail fast instead of hitting the 30s WebView timeout
        patched = patched.replace(Regex("Date\\.now\\(\\)\\s*-\\s*startTime\\s*<\\s*45e3"), "Date.now() - startTime < 10e3")
        patched = patched.replace(Regex("(maxWaitMs\\s*=[^;]*?:\\s*)45e3\\b"), "$18e3")
        patched = patched.replace(Regex("(maxWaitingClickPolls\\s*=[^;]*?:\\s*)5\\b"), "$11")
        patched = patched.replace(Regex("timeoutMs\\s*:\\s*12e4\\b"), "timeoutMs:10e3")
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

