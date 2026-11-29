package com.samyak.player.net

import com.sun.net.httpserver.HttpServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

class PlayerCookieJarTest {

    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private val capturedCookies = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        capturedCookies.clear()
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/redirect") { exchange ->
            exchange.responseHeaders.add("Set-Cookie", "token=abc123; Path=/")
            exchange.responseHeaders.add("Location", "/stream.mp4")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/stream.mp4") { exchange ->
            val cookie = exchange.requestHeaders.getFirst("Cookie") ?: ""
            capturedCookies.add(cookie)
            val body = "OK".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun redirect302SetCookie_isPropagatedAcrossRedirectAndFollowUpRequests() {
        val jar = PlayerCookieJar(
            systemCookieProvider = { null },
            wafCookieEvictor = {}
        )
        val client = OkHttpClient.Builder()
            .cookieJar(jar)
            .addInterceptor(jar.explicitCookieInterceptor())
            .followRedirects(true)
            .build()

        client.newCall(Request.Builder().url("$baseUrl/redirect").build()).execute().use { resp ->
            assertEquals(200, resp.code)
        }
        client.newCall(Request.Builder().url("$baseUrl/stream.mp4").build()).execute().use { resp ->
            assertEquals(200, resp.code)
        }

        assertEquals(2, capturedCookies.size)
        assertTrue(capturedCookies[0].contains("token=abc123"))
        assertTrue(capturedCookies[1].contains("token=abc123"))
    }

    @Test
    fun explicitCookieHeader_survivesBridgeInterceptorAndMergesSystemCookies() {
        var evictedUrl: String? = null
        var sysCookies: String? = "cf_clearance=sysClearance; pref=dark"
        val jar = PlayerCookieJar(
            systemCookieProvider = { sysCookies },
            wafCookieEvictor = { evictedUrl = it }
        )
        val client = OkHttpClient.Builder()
            .cookieJar(jar)
            .addInterceptor(jar.explicitCookieInterceptor())
            .build()

        val req = Request.Builder()
            .url("$baseUrl/stream.mp4")
            .header("Cookie", "auth=user99; cf_clearance=explicitClearance")
            .build()
        client.newCall(req).execute().use { resp ->
            assertEquals(200, resp.code)
        }

        val sent = capturedCookies.single()
        assertTrue("Expected auth cookie preserved: $sent", sent.contains("auth=user99"))
        assertTrue("Expected system cookie merged: $sent", sent.contains("pref=dark"))
        assertTrue("Expected explicit clearance to override system: $sent", sent.contains("cf_clearance=explicitClearance"))
        assertFalse(sent.contains("cf_clearance=sysClearance"))

        // Evict stale WAF clearance and verify auth/pref stay while cf_clearance is dropped.
        sysCookies = "pref=dark"
        jar.evictWafCookies("$baseUrl/stream.mp4")
        assertEquals("$baseUrl/stream.mp4", evictedUrl)

        capturedCookies.clear()
        client.newCall(Request.Builder().url("$baseUrl/stream.mp4").build()).execute().use { resp ->
            assertEquals(200, resp.code)
        }
        val afterEvict = capturedCookies.single()
        assertTrue(afterEvict.contains("auth=user99"))
        assertTrue(afterEvict.contains("pref=dark"))
        assertFalse(afterEvict.contains("cf_clearance="))
    }
}
