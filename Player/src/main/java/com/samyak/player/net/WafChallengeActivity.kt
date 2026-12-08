package com.samyak.player.net

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Interactive WAF / Cloudflare Turnstile challenge modal matching vega-app's
 * `WafWebViewDialog` when headless auto-solving encounters a human verification gate.
 */
class WafChallengeActivity : AppCompatActivity() {

    data class ChallengeResult(
        val html: String,
        val cookies: String,
        val finalUrl: String,
        val cancelled: Boolean = false
    )

    private data class PendingRequest(
        val url: String,
        val options: VegaCookieUtils.WebViewChallengeOptions,
        val userAgent: String,
        val initialCookieVal: String?,
        val future: CompletableFuture<ChallengeResult>
    )

    companion object {
        private const val EXTRA_REQUEST_ID = "extra_request_id"
        private val pendingRequests = ConcurrentHashMap<String, PendingRequest>()

        fun awaitInteractiveChallenge(
            context: Context,
            url: String,
            options: VegaCookieUtils.WebViewChallengeOptions,
            userAgent: String,
            initialCookieVal: String?
        ): ChallengeResult? {
            val requestId = UUID.randomUUID().toString()
            val future = CompletableFuture<ChallengeResult>()
            pendingRequests[requestId] = PendingRequest(
                url = url,
                options = options,
                userAgent = userAgent,
                initialCookieVal = initialCookieVal,
                future = future
            )
            return try {
                val intent = Intent(context.applicationContext, WafChallengeActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(EXTRA_REQUEST_ID, requestId)
                }
                context.applicationContext.startActivity(intent)
                future.get(options.timeoutMs.coerceIn(10_000L, 120_000L), TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
                null
            } finally {
                pendingRequests.remove(requestId)?.future?.cancel(false)
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val settled = AtomicBoolean(false)
    private val pageLoaded = AtomicBoolean(false)
    private val latestHtml = AtomicReference("")
    private val latestUrl = AtomicReference("")

    private var webView: WebView? = null
    private var requestId: String? = null
    private var request: PendingRequest? = null
    private var pollRunnable: Runnable? = null
    private var timeoutRunnable: Runnable? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestId = intent.getStringExtra(EXTRA_REQUEST_ID)
        val req = requestId?.let { pendingRequests[it] }
        if (req == null) {
            finish()
            return
        }
        request = req
        latestUrl.set(req.url)

        val dp = { v: Int ->
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#B3000000"))
            setPadding(dp(16), dp(24), dp(16), dp(24))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#181A20"))
                cornerRadius = dp(16).toFloat()
            }
            clipToOutline = true
        }
        val maxW = minOf((resources.displayMetrics.widthPixels * 0.94f).toInt(), dp(680))
        val maxH = (resources.displayMetrics.heightPixels * 0.84f).toInt()
        root.addView(card, FrameLayout.LayoutParams(maxW, maxH, Gravity.CENTER))

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(12), dp(10))
            setBackgroundColor(Color.parseColor("#20232C"))
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleView = TextView(this).apply {
            text = req.options.title ?: "Verify you are human"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val descView = TextView(this).apply {
            text = req.options.description ?: "Complete the challenge below, then tap Done."
            setTextColor(Color.parseColor("#B0B5C0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        titleCol.addView(titleView)
        titleCol.addView(descView)

        fun focusBg(baseColor: Int): StateListDrawable {
            val focused = GradientDrawable().apply {
                setColor(baseColor)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(2), Color.WHITE)
            }
            val normal = GradientDrawable().apply {
                setColor(baseColor)
                cornerRadius = dp(8).toFloat()
            }
            return StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), focused)
                addState(intArrayOf(), normal)
            }
        }

        val closeBtn = Button(this).apply {
            text = "Close"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = focusBg(Color.TRANSPARENT)
            setOnClickListener { finishWithResult(cancelled = true) }
        }
        header.addView(titleCol)
        header.addView(closeBtn)
        card.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val wv = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.loadsImagesAutomatically = true
            settings.userAgentString = req.userAgent
            isFocusable = true
            isFocusableInTouchMode = true
        }
        webView = wv
        val cm = runCatching { CookieManager.getInstance() }.getOrNull()
        cm?.let {
            it.setAcceptCookie(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                it.setAcceptThirdPartyCookies(wv, true)
            }
        }

        wv.addJavascriptInterface(object {
            @JavascriptInterface
            fun postMessage(rawJson: String?) {
                val parsed = VegaCookieUtils.parseReactNativeWafMessage(rawJson) ?: return
                val (terminalData, htmlSnap) = parsed
                if (!htmlSnap.isNullOrBlank()) {
                    latestHtml.set(htmlSnap)
                }
                if (terminalData != null) {
                    latestHtml.set(terminalData)
                    mainHandler.post { finishWithResult(cancelled = false) }
                }
            }
        }, "ReactNativeWebView")

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, webReq: WebResourceRequest?): Boolean {
                val target = webReq?.url?.toString() ?: return true
                return !HttpSecurityUtils.isAllowedHttpUrl(target)
            }

            override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                if (!loadedUrl.isNullOrBlank() && HttpSecurityUtils.isAllowedHttpUrl(loadedUrl)) {
                    latestUrl.set(loadedUrl)
                }
                pageLoaded.set(true)
                val customJs = req.options.injectedJavaScript
                if (!customJs.isNullOrBlank()) {
                    view?.evaluateJavascript("$customJs\n;true;", null)
                }
            }

            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                handler?.cancel()
            }
        }

        card.addView(wv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(Color.parseColor("#20232C"))
        }
        val reloadBtn = Button(this).apply {
            text = "Reload"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = focusBg(Color.parseColor("#2E3340"))
            setOnClickListener { wv.reload() }
        }
        val doneBtn = Button(this).apply {
            text = "Done"
            isAllCaps = false
            setTextColor(Color.BLACK)
            background = focusBg(Color.parseColor("#4ADE80"))
            setOnClickListener {
                captureHtmlAndFinish()
            }
        }
        footer.addView(reloadBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dp(10)
        })
        footer.addView(doneBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(footer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishWithResult(cancelled = true)
            }
        })

        val loadHeaders = linkedMapOf<String, String>()
        for ((k, v) in req.options.headers) {
            if (!k.equals("Cookie", ignoreCase = true) && !k.equals("User-Agent", ignoreCase = true)) {
                loadHeaders[k] = v
            }
        }
        if (loadHeaders.isEmpty()) wv.loadUrl(req.url) else wv.loadUrl(req.url, loadHeaders)

        val poll = object : Runnable {
            override fun run() {
                if (settled.get()) return
                val curUrl = wv.url?.takeIf { HttpSecurityUtils.isAllowedHttpUrl(it) } ?: latestUrl.get()
                latestUrl.set(curUrl)
                wv.evaluateJavascript("(function(){try{return document.documentElement?document.documentElement.outerHTML:'';}catch(e){return '';}})()") { raw ->
                    if (settled.get()) return@evaluateJavascript
                    val html = VegaCookieUtils.decodeEvaluateJavascriptString(raw)
                    if (html.isNotBlank()) latestHtml.set(html)

                    val cookieHeader = runCatching {
                        cm?.getCookie(curUrl) ?: cm?.getCookie(req.url)
                    }.getOrNull().orEmpty()
                    val cookieMap = VegaCookieUtils.parseCookieHeaderToMap(cookieHeader)
                    val waitName = req.options.waitForCookie
                    val hasTargetCookie = if (waitName.isNullOrBlank()) {
                        false
                    } else {
                        val currentVal = cookieMap[waitName]
                        !currentVal.isNullOrBlank() && (!req.options.force || currentVal != req.initialCookieVal)
                    }
                    val stillChallenge = VegaCookieUtils.looksLikeWafChallenge(200, emptyMap(), html)
                    if (pageLoaded.get() && hasTargetCookie && !stillChallenge && html.isNotBlank()) {
                        finishWithResult(cancelled = false)
                    } else if (!settled.get()) {
                        mainHandler.postDelayed(this, 650L)
                    }
                }
            }
        }
        pollRunnable = poll
        mainHandler.postDelayed(poll, 800L)

        val timeout = Runnable {
            if (!settled.get()) finishWithResult(cancelled = true)
        }
        timeoutRunnable = timeout
        mainHandler.postDelayed(timeout, req.options.timeoutMs.coerceIn(10_000L, 120_000L))
    }

    private fun captureHtmlAndFinish() {
        val wv = webView
        if (wv == null) {
            finishWithResult(cancelled = false)
            return
        }
        wv.evaluateJavascript("(function(){try{return document.documentElement?document.documentElement.outerHTML:'';}catch(e){return '';}})()") { raw ->
            val html = VegaCookieUtils.decodeEvaluateJavascriptString(raw)
            if (html.isNotBlank()) latestHtml.set(html)
            finishWithResult(cancelled = false)
        }
    }

    private fun finishWithResult(cancelled: Boolean) {
        if (!settled.compareAndSet(false, true)) return
        pollRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }

        val req = request
        val finalUrl = latestUrl.get().ifBlank { req?.url.orEmpty() }
        val cm = runCatching { CookieManager.getInstance() }.getOrNull()
        val cookies = runCatching {
            cm?.flush()
            cm?.getCookie(finalUrl) ?: cm?.getCookie(req?.url.orEmpty())
        }.getOrNull().orEmpty()

        req?.future?.complete(
            ChallengeResult(
                html = latestHtml.get(),
                cookies = cookies,
                finalUrl = finalUrl,
                cancelled = cancelled
            )
        )
        requestId?.let { pendingRequests.remove(it) }
        finish()
    }

    override fun onDestroy() {
        pollRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        if (!settled.get()) {
            finishWithResult(cancelled = true)
        }
        webView?.let { wv ->
            runCatching {
                wv.stopLoading()
                wv.loadUrl("about:blank")
                wv.destroy()
            }
        }
        webView = null
        super.onDestroy()
    }
}
