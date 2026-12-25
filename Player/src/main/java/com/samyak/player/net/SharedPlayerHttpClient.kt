package com.samyak.player.net

import android.os.Looper
import com.samyak.player.dns.DnsPreferenceManager
import okhttp3.ConnectionPool
import okhttp3.CookieJar
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp ConnectionPool, Dispatcher, and HTTP/2 client configuration across
 * provider scraping, fast stream racing, and ExoPlayer playback so TLS sessions and
 * TCP sockets stay warm instead of handshaking per screen or retry.
 */
object SharedPlayerHttpClient {

    private const val DEFAULT_USER_AGENT = Http403RetryPlanner.DESKTOP_CHROME_USER_AGENT

    private val sharedConnectionPool = ConnectionPool(12, 5, TimeUnit.MINUTES)

    private val sharedDispatcher = Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = 12
    }

    private val sharedBaseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedConnectionPool)
            .dispatcher(sharedDispatcher)
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun newPlaybackClient(dns: Dns, cookieJar: PlayerCookieJar): OkHttpClient =
        sharedBaseClient.newBuilder()
            .dns(dns)
            .cookieJar(cookieJar)
            .addInterceptor(cookieJar.explicitCookieInterceptor())
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

    fun newProviderClient(
        dns: Dns,
        cookieJar: CookieJar,
        defaultUserAgent: String = DEFAULT_USER_AGENT
    ): OkHttpClient =
        sharedBaseClient.newBuilder()
            .dns(dns)
            .cookieJar(cookieJar)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .withRetryAndUserAgent(defaultUserAgent)
            .build()

    fun newImageClient(
        dns: Dns,
        defaultUserAgent: String = DEFAULT_USER_AGENT
    ): OkHttpClient =
        sharedBaseClient.newBuilder()
            .dns(dns)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .withRetryAndUserAgent(defaultUserAgent)
            .build()

    private fun OkHttpClient.Builder.withRetryAndUserAgent(
        defaultUserAgent: String
    ): OkHttpClient.Builder = this
        .addInterceptor { chain ->
            var lastException: Exception? = null
            for (attempt in 0..1) {
                try {
                    val req = if (attempt > 0) {
                        chain.request().newBuilder().header("Connection", "close").build()
                    } else {
                        chain.request()
                    }
                    val response = chain.proceed(req)
                    if (response.isSuccessful || attempt == 1 || response.code in 400..499) {
                        return@addInterceptor response
                    }
                    response.close()
                } catch (e: Exception) {
                    lastException = e
                    if (attempt == 0 && !chain.call().isCanceled() && isConnectFailure(e)) {
                        DnsPreferenceManager.markHostForSystemFallback(chain.request().url.host)
                    }
                }
            }
            throw lastException ?: Exception("Request failed after retry")
        }
        .addInterceptor { chain ->
            val original = chain.request()
            if (original.header("User-Agent") != null) {
                chain.proceed(original)
            } else {
                chain.proceed(
                    original.newBuilder()
                        .header("User-Agent", defaultUserAgent)
                        .build()
                )
            }
        }

    private fun isConnectFailure(throwable: Throwable): Boolean {
        val seen = mutableSetOf<Throwable>()
        var current: Throwable? = throwable
        while (current != null && seen.add(current)) {
            if (current is ConnectException || current is NoRouteToHostException) {
                return true
            }
            if (current.suppressed.any { isConnectFailure(it) }) {
                return true
            }
            current = current.cause
        }
        return false
    }

    fun newDnsDohClient(dns: Dns): OkHttpClient =
        sharedBaseClient.newBuilder()
            .dns(dns)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()

    fun evictConnections() {
        val isMainThread = runCatching { Looper.myLooper() == Looper.getMainLooper() }.getOrDefault(false)
        if (isMainThread) {
            sharedDispatcher.executorService.execute {
                runCatching { sharedConnectionPool.evictAll() }
            }
        } else {
            runCatching { sharedConnectionPool.evictAll() }
        }
    }
}
