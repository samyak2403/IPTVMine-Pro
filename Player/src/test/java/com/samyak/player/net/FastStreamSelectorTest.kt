package com.samyak.player.net

import com.sun.net.httpserver.HttpServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

class FastStreamSelectorTest {

    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private val singleHitCount = AtomicInteger(0)

    @Before
    fun setUp() {
        singleHitCount.set(0)
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.executor = java.util.concurrent.Executors.newCachedThreadPool()

        server.createContext("/slow-worker.mp4") { exchange ->
            Thread.sleep(450)
            val data = ByteArray(512) { 0x41 }
            exchange.responseHeaders.add("Content-Type", "video/mp4")
            exchange.responseHeaders.add("Content-Range", "bytes 0-511/2000")
            exchange.sendResponseHeaders(206, data.size.toLong())
            exchange.responseBody.use { it.write(data) }
        }
        server.createContext("/fast-hub.mp4") { exchange ->
            val data = ByteArray(512) { 0x42 }
            exchange.responseHeaders.add("Content-Type", "video/mp4")
            exchange.responseHeaders.add("Content-Range", "bytes 0-511/2000")
            exchange.sendResponseHeaders(206, data.size.toLong())
            exchange.responseBody.use { it.write(data) }
        }
        server.createContext("/dead-404.mp4") { exchange ->
            val body = "Not found".toByteArray()
            exchange.sendResponseHeaders(404, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/html-limit.mp4") { exchange ->
            val body = "<!DOCTYPE html><html><body>Daily limit exceeded</body></html>".toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/html")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/protected-403.mp4") { exchange ->
            val body = "Forbidden".toByteArray()
            exchange.sendResponseHeaders(403, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/hang.mp4") { exchange ->
            try {
                Thread.sleep(2000)
                val data = ByteArray(10)
                exchange.sendResponseHeaders(200, data.size.toLong())
                exchange.responseBody.use { it.write(data) }
            } catch (_: Exception) {
            }
        }
        server.createContext("/single.mp4") { exchange ->
            singleHitCount.incrementAndGet()
            exchange.sendResponseHeaders(200, 0)
            exchange.close()
        }

        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun rankFastest_promotesFastLiveMirrorOverSlowHigherPriorityAndDemotesDead() {
        val candidates = listOf(
            FastStreamSelector.Candidate("slow-worker", "$baseUrl/slow-worker.mp4", basePriority = 0),
            FastStreamSelector.Candidate("dead-404", "$baseUrl/dead-404.mp4", basePriority = 1),
            FastStreamSelector.Candidate("fast-hub", "$baseUrl/fast-hub.mp4", basePriority = 2),
            FastStreamSelector.Candidate("html-limit", "$baseUrl/html-limit.mp4", basePriority = 3),
            FastStreamSelector.Candidate("protected-403", "$baseUrl/protected-403.mp4", basePriority = 4)
        )

        val ranked = FastStreamSelector.rankFastest(
            candidates = candidates,
            httpClient = OkHttpClient(),
            probeTimeoutMs = 1500L
        )

        assertEquals(
            listOf("fast-hub", "slow-worker", "protected-403", "dead-404", "html-limit"),
            ranked
        )
    }

    @Test
    fun rankFastest_skipsProbingWhenOnlyOneCandidateExists() {
        val ranked = FastStreamSelector.rankFastest(
            candidates = listOf(FastStreamSelector.Candidate("only", "$baseUrl/single.mp4", basePriority = 0)),
            httpClient = OkHttpClient()
        )
        assertEquals(listOf("only"), ranked)
        assertEquals(0, singleHitCount.get())
    }

    @Test
    fun rankFastest_boundedBudgetPreventsHangingOnTimedOutServer() {
        val candidates = listOf(
            FastStreamSelector.Candidate("hanging", "$baseUrl/hang.mp4", basePriority = 0),
            FastStreamSelector.Candidate("fast-hub", "$baseUrl/fast-hub.mp4", basePriority = 1)
        )

        val startMs = System.currentTimeMillis()
        val ranked = FastStreamSelector.rankFastest(
            candidates = candidates,
            httpClient = OkHttpClient(),
            probeTimeoutMs = 300L
        )
        val elapsedMs = System.currentTimeMillis() - startMs

        assertEquals(listOf("fast-hub", "hanging"), ranked)
        assertTrue("Expected fast race budget (<1200ms), took ${elapsedMs}ms", elapsedMs < 1200L)
    }

    @Test
    fun filterReachable_rejectsSingleConnectionRefusedCandidate() {
        val deadPort = java.net.ServerSocket(0).use { it.localPort }
        val filtered = FastStreamSelector.filterReachable(
            candidates = listOf(
                FastStreamSelector.Candidate("refused", "http://127.0.0.1:$deadPort/video.mp4", basePriority = 0)
            ),
            httpClient = OkHttpClient(),
            probeTimeoutMs = 1000L
        )
        assertEquals(emptyList<String>(), filtered)
    }

    @Test
    fun filterReachable_keepsSingleLiveCandidateAndDropsDeadMirrors() {
        val deadPort = java.net.ServerSocket(0).use { it.localPort }
        val singleLive = FastStreamSelector.filterReachable(
            candidates = listOf(
                FastStreamSelector.Candidate("fast-hub", "$baseUrl/fast-hub.mp4", basePriority = 0)
            ),
            httpClient = OkHttpClient(),
            probeTimeoutMs = 1000L
        )
        assertEquals(listOf("fast-hub"), singleLive)

        val mixed = FastStreamSelector.filterReachable(
            candidates = listOf(
                FastStreamSelector.Candidate("refused", "http://127.0.0.1:$deadPort/video.mp4", basePriority = 0),
                FastStreamSelector.Candidate("dead-404", "$baseUrl/dead-404.mp4", basePriority = 1),
                FastStreamSelector.Candidate("fast-hub", "$baseUrl/fast-hub.mp4", basePriority = 2),
                FastStreamSelector.Candidate("protected-403", "$baseUrl/protected-403.mp4", basePriority = 3)
            ),
            httpClient = OkHttpClient(),
            probeTimeoutMs = 1000L
        )
        assertEquals(listOf("fast-hub", "protected-403"), mixed)
    }
}
