package com.samyak.iptvminepro.ui.screens.settings

import android.content.Intent
import android.net.Uri
import android.text.TextUtils
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.player.dns.DnsPreferenceManager
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private val licenseHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .dns(DnsPreferenceManager.appDns)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
}

private fun isAllowedWebUrl(rawUrl: String): Boolean {
    val scheme = Uri.parse(rawUrl).scheme?.lowercase()
    return scheme == "https" || scheme == "http"
}

private suspend fun fetchLicenseText(url: String): String? = withContext(Dispatchers.IO) {
    if (!isAllowedWebUrl(url)) return@withContext null
    runCatching {
        val request = Request.Builder().url(url).build()
        licenseHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext null
            response.body.string().trim().takeIf { it.isNotEmpty() }
        }
    }.getOrNull()
}

private fun buildLicenseHtml(
    title: String,
    author: String,
    licenseType: String,
    url: String,
    fullText: String?,
    isLoading: Boolean,
    isBlackTheme: Boolean,
    isDarkTheme: Boolean
): String {
    val bg = when {
        isBlackTheme -> "#000000"
        isDarkTheme -> "#0F0F12"
        else -> "#FFFFFF"
    }
    val text = if (isBlackTheme || isDarkTheme) "#F2F2F7" else "#1C1C1E"
    val muted = if (isBlackTheme || isDarkTheme) "#A1A1AA" else "#6B7280"
    val divider = if (isBlackTheme || isDarkTheme) "#262629" else "#E5E5EA"
    val accent = "#26A69A"

    val meta = listOf(author, licenseType).filter { it.isNotBlank() }.joinToString(" · ")
    val sourceLinkHtml = if (isAllowedWebUrl(url)) {
        val safeUrl = TextUtils.htmlEncode(url)
        """<p class="meta"><a href="$safeUrl">$safeUrl</a></p>"""
    } else {
        ""
    }
    val bodyHtml = when {
        fullText != null -> """<pre>${TextUtils.htmlEncode(fullText)}</pre>"""
        isLoading -> """<p class="muted">Loading license…</p>"""
        else -> """<p class="muted">Unable to load license text. Please check your internet connection and tap Retry.</p>"""
    }

    return """
        <!DOCTYPE html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
          <style>
            body {
              margin: 0;
              padding: 16px;
              background: $bg;
              color: $text;
              font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
              font-size: 14px;
              line-height: 1.5;
            }
            h1 {
              margin: 0 0 4px 0;
              font-size: 20px;
              line-height: 1.25;
              font-weight: 700;
            }
            .meta {
              margin: 2px 0;
              color: $muted;
              font-size: 13px;
              word-break: break-all;
            }
            a {
              color: $accent;
              text-decoration: none;
            }
            hr {
              border: none;
              border-top: 1px solid $divider;
              margin: 14px 0;
            }
            .muted {
              color: $muted;
              margin: 8px 0;
            }
            pre {
              margin: 0;
              font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
              font-size: 12.5px;
              line-height: 1.55;
              white-space: pre-wrap;
              word-wrap: break-word;
              color: $text;
            }
          </style>
        </head>
        <body>
          <h1>${TextUtils.htmlEncode(title.ifBlank { licenseType })}</h1>
          ${if (meta.isNotBlank()) """<p class="meta">${TextUtils.htmlEncode(meta)}</p>""" else ""}
          $sourceLinkHtml
          <hr />
          $bodyHtml
        </body>
        </html>
    """.trimIndent()
}

@Composable
fun LicenseWebViewScreen(
    title: String,
    author: String,
    licenseType: String,
    url: String
) {
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current

    var retryKey by remember { mutableIntStateOf(0) }
    var isLoading by remember(url, retryKey) { mutableStateOf(isAllowedWebUrl(url)) }
    var fullLicenseText by remember(url, retryKey) { mutableStateOf<String?>(null) }
    var fetchFailed by remember(url, retryKey) { mutableStateOf(!isAllowedWebUrl(url)) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(url, retryKey) {
        if (!isAllowedWebUrl(url)) {
            isLoading = false
            fetchFailed = true
            return@LaunchedEffect
        }
        isLoading = true
        fetchFailed = false
        val fetched = fetchLicenseText(url)
        fullLicenseText = fetched
        fetchFailed = fetched == null
        isLoading = false
    }

    val htmlContent = remember(title, author, licenseType, url, fullLicenseText, isLoading, isBlackTheme, isDarkTheme) {
        buildLicenseHtml(
            title = title,
            author = author,
            licenseType = licenseType,
            url = url,
            fullText = fullLicenseText,
            isLoading = isLoading,
            isBlackTheme = isBlackTheme,
            isDarkTheme = isDarkTheme
        )
    }

    LaunchedEffect(htmlContent, webViewRef) {
        webViewRef?.loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                webViewClient = WebViewClient()
                destroy()
            }
            webViewRef = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = false
                    settings.domStorageEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val targetUri = request?.url ?: return true
                            val scheme = targetUri.scheme?.lowercase()
                            if (scheme == "https" || scheme == "http") {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, targetUri))
                                }
                            }
                            return true
                        }
                    }

                    loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
                    webViewRef = this
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.TopCenter)
            )
        }

        if (fetchFailed && isAllowedWebUrl(url)) {
            Button(
                onClick = { retryKey++ },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
            ) {
                Text(text = stringResource(id = R.string.btn_retry))
            }
        }
    }
}
