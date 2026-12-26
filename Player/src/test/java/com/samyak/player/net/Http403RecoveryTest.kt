package com.samyak.player.net

import com.samyak.player.PlayerActivity
import com.samyak.player.StreamOption
import com.samyak.player.StreamRecoveryPosition
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Http403RecoveryTest {

    @Test
    fun playerCookieJar_evictWafCookiesSuppressesParentAndSystemWafUntilRenewed() {
        assertEquals(
            listOf(".cdn.example.com", ".example.com"),
            PlayerCookieJar.candidateWafCookieDomains("cdn.example.com")
        )
        assertEquals(emptyList<String>(), PlayerCookieJar.candidateWafCookieDomains("127.0.0.1"))

        val evictedUrls = mutableListOf<String>()
        var sysCookies: String? = "cf_clearance=staleToken; __cf_bm=staleBm; session=keep"
        val jar = PlayerCookieJar(
            systemCookieProvider = { sysCookies },
            wafCookieEvictor = { evictedUrls.add(it) }
        )
        val streamUrl = "https://cdn.example.com/live/video.mp4".toHttpUrl()

        // Before eviction, system WAF cookies are sent.
        val initialNames = jar.loadForRequest(streamUrl).map { it.name }.toSet()
        assertTrue(initialNames.contains("cf_clearance"))
        assertTrue(initialNames.contains("__cf_bm"))
        assertTrue(initialNames.contains("session"))

        // After eviction, even if Android CookieManager still lags and returns stale WAF cookies,
        // loadForRequest must suppress them while preserving non-WAF session cookies.
        jar.evictWafCookies(streamUrl.toString())
        assertEquals(listOf(streamUrl.toString()), evictedUrls)

        val afterEvictNames = jar.loadForRequest(streamUrl).map { it.name }.toSet()
        assertFalse(afterEvictNames.contains("cf_clearance"))
        assertFalse(afterEvictNames.contains("__cf_bm"))
        assertTrue(afterEvictNames.contains("session"))

        // Once the server sends a fresh cf_clearance cookie, it is accepted again.
        val fresh = Cookie.Builder()
            .name("cf_clearance")
            .value("freshToken")
            .hostOnlyDomain(streamUrl.host)
            .path("/")
            .expiresAt(System.currentTimeMillis() + 60_000L)
            .build()
        jar.saveFromResponse(streamUrl, listOf(fresh))

        val renewed = jar.loadForRequest(streamUrl).associate { it.name to it.value }
        assertEquals("freshToken", renewed["cf_clearance"])
        assertEquals("keep", renewed["session"])
    }

    @Test
    fun streamRecoveryPosition_allowsDistinctHeaderRetryVariantsWithinGlobalCap() {
        val recovery = StreamRecoveryPosition()
        val url = "https://cdn.example.com/movie.mkv"
        recovery.capture(positionMs = 120_000L, durationMs = 600_000L, dynamic = false)

        // All 4 distinct Http403RetryPlanner header/UA/cookie strategies must be allowed.
        for (i in 1..4) {
            assertNull("Expected variant $i to be reserved", recovery.reserveReplacement(url, variant = "sig-$i"))
        }
        assertEquals(4, recovery.attemptCount)

        // Default target limit (variant = null) still protects against unvaried loops.
        assertNull(recovery.reserveReplacement(url))
        assertNull(recovery.reserveReplacement(url))
        assertTrue(recovery.isExhausted)
        assertEquals("episode_limit", recovery.reserveReplacement(url, variant = "sig-5"))
    }

    @Test
    fun probeForbidden_defersNonPlaylist403ToRangeFallbackUnlessExplicitWafChallenge() {
        assertTrue(PlayerActivity.isPlaylistLikeUrl("https://edge.example.com/master.m3u8?token=abc"))
        assertTrue(PlayerActivity.isPlaylistLikeUrl("https://edge.example.com/manifest.mpd"))
        assertFalse(PlayerActivity.isPlaylistLikeUrl("https://edge.example.com/movie.mkv?token=abc"))

        // Empty-body 403 on Cloudflare-fronted CDN must still defer to RangeFallbackHttpDataSource.
        assertFalse(
            PlayerActivity.isExplicitWafChallenge(
                headers = mapOf("Server" to "cloudflare", "CF-Ray" to "abc123"),
                body = ""
            )
        )
        assertTrue(
            PlayerActivity.shouldDeferProbeForbiddenToRangeFallback(
                statusCode = 403,
                isPlaylistUrl = false,
                isExplicitWafChallenge = false
            )
        )

        // Explicit Cloudflare HTML challenge must go straight to 403 recovery.
        assertTrue(
            PlayerActivity.isExplicitWafChallenge(
                headers = mapOf("cf-mitigated" to "challenge"),
                body = ""
            )
        )
        assertTrue(
            PlayerActivity.isExplicitWafChallenge(
                headers = emptyMap(),
                body = "<html><head><title>Just a moment...</title></head></html>"
            )
        )
        assertFalse(
            PlayerActivity.shouldDeferProbeForbiddenToRangeFallback(
                statusCode = 403,
                isPlaylistUrl = false,
                isExplicitWafChallenge = true
            )
        )

        // Playlists and 401 auth errors should go straight to 403 recovery.
        assertFalse(PlayerActivity.shouldDeferProbeForbiddenToRangeFallback(403, true, false))
        assertFalse(PlayerActivity.shouldDeferProbeForbiddenToRangeFallback(401, false, false))
    }

    @Test
    fun selectRefreshedStreamCandidates_keepsSameUrlWhenHeadersChangedAndPrefersNewUrls() {
        val failedUrl = "https://cdn.example.com/movie.mp4"
        val failedHeaders = mapOf("Referer" to "https://old.example/", "Cookie" to "cf_clearance=old")
        val failedSig = Http403RetryPlanner.signatureOf(failedHeaders, null)

        val sameHeaders = StreamOption(failedUrl, HashMap(failedHeaders), "Same Dead")
        val refreshedHeaders = StreamOption(
            failedUrl,
            hashMapOf("Referer" to "https://new.example/", "Cookie" to "cf_clearance=fresh"),
            "Same URL Fresh Headers"
        )
        val newMirror = StreamOption("https://mirror.example.com/movie.mp4", HashMap(), "Mirror")
        val pixeldrain = StreamOption("https://pixeldrain.com/api/file/xyz", HashMap(), "Blocked")

        val selected = PlayerActivity.selectRefreshedStreamCandidates(
            candidates = listOf(pixeldrain, sameHeaders, refreshedHeaders, newMirror),
            failedUrl = failedUrl,
            failedSignature = failedSig
        )

        assertEquals(listOf(newMirror, refreshedHeaders), selected)
    }

    @Test
    fun shouldRetryProbeWithoutRange_retriesRangeRejectionsOnlyOnNonPlaylists() {
        for (code in listOf(400, 401, 403, 405, 416)) {
            assertTrue("Expected retry for HTTP $code", PlayerActivity.shouldRetryProbeWithoutRange(code, isPlaylistUrl = false, includeRange = true))
            assertFalse(PlayerActivity.shouldRetryProbeWithoutRange(code, isPlaylistUrl = true, includeRange = true))
            assertFalse(PlayerActivity.shouldRetryProbeWithoutRange(code, isPlaylistUrl = false, includeRange = false))
        }
        assertFalse(PlayerActivity.shouldRetryProbeWithoutRange(404, isPlaylistUrl = false, includeRange = true))
        assertFalse(PlayerActivity.shouldRetryProbeWithoutRange(429, isPlaylistUrl = false, includeRange = true))
        assertFalse(PlayerActivity.shouldRetryProbeWithoutRange(509, isPlaylistUrl = false, includeRange = true))
    }

    @Test
    fun classifyProbeResponse_avoidsFalseHtmlOnBinaryMediaAndRoutesWafChallengesTo403Recovery() {
        // Explicit WAF challenge served as 200 or 503 HTML must route to 403 recovery (header/cookie/refresh).
        val wafBody = "<html><head><title>Just a moment...</title></head></html>".toByteArray(Charsets.ISO_8859_1)
        assertEquals(
            PlayerActivity.ProbeResult.FORBIDDEN,
            PlayerActivity.classifyProbeResponse(200, "text/html", emptyMap(), wafBody, wafBody.size, isPlaylistUrl = false, includeRange = false)
        )
        assertEquals(
            PlayerActivity.ProbeResult.FORBIDDEN,
            PlayerActivity.classifyProbeResponse(503, "text/html", emptyMap(), wafBody, wafBody.size, isPlaylistUrl = false, includeRange = false)
        )

        // Regular HTML error page remains HTML (so probeAndPrepare moves to next mirror / refresh).
        val htmlErr = "<html><body>Link expired</body></html>".toByteArray(Charsets.ISO_8859_1)
        assertEquals(
            PlayerActivity.ProbeResult.HTML,
            PlayerActivity.classifyProbeResponse(200, "text/html", emptyMap(), htmlErr, htmlErr.size, isPlaylistUrl = false, includeRange = false)
        )

        // Binary stream containing "limit" bytes must NOT be misclassified as a daily-limit page.
        val fakeMkvWithText = "\u001A\u0045\u00DF\u00A3title=daily limit exceeded".toByteArray(Charsets.ISO_8859_1)
        assertEquals(
            PlayerActivity.ProbeResult.UNKNOWN,
            PlayerActivity.classifyProbeResponse(200, "application/octet-stream", emptyMap(), fakeMkvWithText, fakeMkvWithText.size, isPlaylistUrl = false, includeRange = false)
        )
        assertEquals(
            PlayerActivity.ProbeResult.MP4,
            PlayerActivity.classifyProbeResponse(200, "video/mp4", emptyMap(), fakeMkvWithText, fakeMkvWithText.size, isPlaylistUrl = false, includeRange = false)
        )

        // Actual rate/quota limit stays classified as HTML (never bypassed; triggers fallback source).
        val limitJson = """{"message":"daily_limit_exceeded"}""".toByteArray(Charsets.ISO_8859_1)
        assertEquals(
            PlayerActivity.ProbeResult.HTML,
            PlayerActivity.classifyProbeResponse(429, "application/json", emptyMap(), limitJson, limitJson.size, isPlaylistUrl = false, includeRange = false)
        )
        assertEquals(
            PlayerActivity.ProbeResult.HTML,
            PlayerActivity.classifyProbeResponse(509, "text/plain", emptyMap(), ByteArray(0), 0, isPlaylistUrl = false, includeRange = false)
        )

        // Empty-body 403 on Cloudflare-fronted CDN defers to RangeFallbackHttpDataSource.
        assertEquals(
            PlayerActivity.ProbeResult.UNKNOWN,
            PlayerActivity.classifyProbeResponse(403, "", mapOf("Server" to "cloudflare"), ByteArray(0), 0, isPlaylistUrl = false, includeRange = false)
        )

        // Valid HLS manifest is detected cleanly.
        val hls = "#EXTM3U\n#EXT-X-VERSION:3\n".toByteArray(Charsets.ISO_8859_1)
        assertEquals(
            PlayerActivity.ProbeResult.HLS,
            PlayerActivity.classifyProbeResponse(200, "text/plain", emptyMap(), hls, hls.size, isPlaylistUrl = false, includeRange = false)
        )

        // HTML/text/JSON 403 must NOT defer to RangeFallbackHttpDataSource (avoids 22s stalls).
        val html403 = "<html><head><title>403 Forbidden</title></head></html>".toByteArray(Charsets.ISO_8859_1)
        assertEquals(
            PlayerActivity.ProbeResult.FORBIDDEN,
            PlayerActivity.classifyProbeResponse(403, "text/html;charset=UTF-8", emptyMap(), html403, html403.size, isPlaylistUrl = false, includeRange = false)
        )
        assertFalse(
            RangeFallbackHttpDataSource.shouldAttemptRangeFallback(
                responseCode = 403,
                httpMethod = androidx.media3.datasource.DataSpec.HTTP_METHOD_GET,
                dataSpecLength = androidx.media3.common.C.LENGTH_UNSET.toLong(),
                headerFields = mapOf("Content-Type" to listOf("text/html;charset=UTF-8"))
            )
        )
        assertTrue(
            RangeFallbackHttpDataSource.shouldAttemptRangeFallback(
                responseCode = 403,
                httpMethod = androidx.media3.datasource.DataSpec.HTTP_METHOD_GET,
                dataSpecLength = androidx.media3.common.C.LENGTH_UNSET.toLong(),
                headerFields = mapOf("Content-Type" to listOf("application/octet-stream"))
            )
        )

        // Media3 fail-fast policy skips retrying non-transient HTTP errors.
        for (code in listOf(401, 403, 404, 410, 429, 509)) {
            assertFalse("Expected no Media3 retry for $code", PlayerActivity.shouldRetryMedia3LoadError(code))
        }
        assertTrue(PlayerActivity.shouldRetryMedia3LoadError(500))
        assertTrue(PlayerActivity.shouldRetryMedia3LoadError(503))

        // Diagnostic snippet extracts title and redacts URLs.
        assertEquals(
            "403 Forbidden <url>",
            PlayerActivity.extractDiagnosticSnippet("<html><head><title>403 Forbidden https://secret.example/tok?a=1</title></head></html>")
        )
    }
}
