package com.samyak.player.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Http403RetryPlannerAndUrlParserTest {

    @Test
    fun retryPlanner_generatesOrderedNonRepeatingAttempts() {
        val streamUrl = "https://cdn.streamhost.example/live/1080.m3u8"
        val pageUrl = "https://moviesite.example/watch/123#Episode%201"
        val initialHeaders = mapOf(
            "Cookie" to "session=ok; cf_clearance=stale123; __cf_bm=staleBm",
            "User-Agent" to Http403RetryPlanner.DESKTOP_CHROME_USER_AGENT
        )
        val attempted = mutableSetOf(
            Http403RetryPlanner.signatureOf(initialHeaders, Http403RetryPlanner.DESKTOP_CHROME_USER_AGENT)
        )

        // 1. Stream-origin Referer without Origin
        val step1 = Http403RetryPlanner.nextAttempt(streamUrl, pageUrl, initialHeaders, null, attempted)
        assertNotNull(step1)
        assertEquals("https://cdn.streamhost.example/", step1!!.headers["Referer"])
        assertFalse(step1.headers.containsKey("Origin"))
        assertFalse(step1.evictWafCookies)
        attempted.add(step1.signature)

        // 2. Page-origin Referer without Origin
        val step2 = Http403RetryPlanner.nextAttempt(streamUrl, pageUrl, initialHeaders, null, attempted)
        assertNotNull(step2)
        assertEquals("https://moviesite.example/", step2!!.headers["Referer"])
        assertFalse(step2.headers.containsKey("Origin"))
        attempted.add(step2.signature)

        // 3. Stream-origin Referer + Origin + Desktop Chrome UA
        val step3 = Http403RetryPlanner.nextAttempt(streamUrl, pageUrl, initialHeaders, null, attempted)
        assertNotNull(step3)
        assertEquals("https://cdn.streamhost.example/", step3!!.headers["Referer"])
        assertEquals("https://cdn.streamhost.example", step3.headers["Origin"])
        assertEquals(Http403RetryPlanner.DESKTOP_CHROME_USER_AGENT, step3.userAgent)
        attempted.add(step3.signature)

        // 4. Clean Mobile Chrome UA with Origin/Referer and stale WAF cookies stripped
        val step4 = Http403RetryPlanner.nextAttempt(streamUrl, pageUrl, initialHeaders, null, attempted)
        assertNotNull(step4)
        assertEquals(Http403RetryPlanner.ANDROID_CHROME_USER_AGENT, step4!!.userAgent)
        assertFalse(step4.headers.containsKey("Origin"))
        assertFalse(step4.headers.containsKey("Referer"))
        assertTrue(step4.evictWafCookies)
        val cleanedCookie = step4.headers["Cookie"] ?: ""
        assertTrue(cleanedCookie.contains("session=ok"))
        assertFalse(cleanedCookie.contains("cf_clearance"))
        assertFalse(cleanedCookie.contains("__cf_bm"))
        attempted.add(step4.signature)

        // 5. Exhausted -> null
        assertNull(Http403RetryPlanner.nextAttempt(streamUrl, pageUrl, initialHeaders, null, attempted))
    }

    @Test
    fun retryPlanner_skipsRepoHostsAsPageReferer() {
        val streamUrl = "https://cdn.streamhost.example/movie.mp4"
        val githubMeta = "https://raw.githubusercontent.com/user/repo/main/index.json"
        val attempted = HashSet<String>()

        val step1 = Http403RetryPlanner.nextAttempt(streamUrl, githubMeta, emptyMap(), null, attempted)!!
        attempted.add(step1.signature)
        val step2 = Http403RetryPlanner.nextAttempt(streamUrl, githubMeta, emptyMap(), null, attempted)!!

        // Since raw.githubusercontent.com is excluded, step2 goes directly to Referer + Origin.
        assertEquals("https://cdn.streamhost.example", step2.headers["Origin"])
    }

    @Test
    fun streamUrlParser_handlesPipeHeadersAndExtVlcOptRoundTrip() {
        val piped = "https://edge.example.com/hls/master.m3u8|User-Agent=Custom%20Player%2F2.0&Referer=https%3A%2F%2Fportal.example%2F&Origin=https://portal.example"
        val parsed = StreamUrlParser.splitUrlAndHeaders(piped)
        assertEquals("https://edge.example.com/hls/master.m3u8", parsed.url)
        assertEquals("Custom Player/2.0", parsed.headers["User-Agent"])
        assertEquals("https://portal.example/", parsed.headers["Referer"])
        assertEquals("https://portal.example", parsed.headers["Origin"])

        val optHeaders = LinkedHashMap<String, String>()
        listOf(
            "#EXTVLCOPT:http-user-agent=\"VLC/3.0.18\"",
            "#EXTVLCOPT:http-referrer=https://embed.example/",
            "#EXTVLCOPT:http-origin=https://embed.example",
            "#EXTVLCOPT:network-caching=1000"
        ).forEach { line ->
            StreamUrlParser.parseExtVlcOptLine(line)?.let { (k, v) -> optHeaders[k] = v }
        }
        assertEquals(3, optHeaders.size)

        val serialized = StreamUrlParser.appendPipeHeaders("https://edge.example.com/live.ts", optHeaders)
        val roundTripped = StreamUrlParser.splitUrlAndHeaders(serialized)
        assertEquals("https://edge.example.com/live.ts", roundTripped.url)
        assertEquals("VLC/3.0.18", roundTripped.headers["User-Agent"])
        assertEquals("https://embed.example/", roundTripped.headers["Referer"])
        assertEquals("https://embed.example", roundTripped.headers["Origin"])
    }
}
