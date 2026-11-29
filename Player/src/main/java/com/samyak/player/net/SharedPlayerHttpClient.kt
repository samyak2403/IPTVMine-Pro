package com.samyak.player.net

import okhttp3.ConnectionPool
import okhttp3.CookieJar
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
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
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                var lastException: Exception? = null
                for (attempt in 0..1) {
                    try {
                        val response = chain.proceed(chain.request())
                        if (response.isSuccessful || attempt == 1 || response.code in 400..499) {
                            return@addInterceptor response
                        }
                        response.close()
                    } catch (e: Exception) {
                        lastException = e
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
            .build()

    fun newDnsDohClient(dns: Dns): OkHttpClient =
        sharedBaseClient.newBuilder()
            .dns(dns)
            .connectTimeout(1500, TimeUnit.MILLISECONDS)
            .readTimeout(1500, TimeUnit.MILLISECONDS)
            .callTimeout(2000, TimeUnit.MILLISECONDS)
            .build()

    fun evictConnections() {
        sharedConnectionPool.evictAll()
    }
}
