package com.samyak.player.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpSecurityUtilsTest {

    @Test
    fun `sanitizeHeaders blocks framing hop-by-hop Host and pseudo headers`() {
        val raw = linkedMapOf(
            "Content-Length" to "13",
            "Transfer-Encoding" to "chunked",
            "Host" to "evil.internal",
            "Connection" to "keep-alive, Transfer-Encoding",
            "Upgrade" to "h2c",
            "TE" to "trailers",
            "Proxy-Authorization" to "Basic abc",
            ":authority" to "evil.internal",
            "Referer" to "https://valid.example.com/watch",
            "Cookie" to "session=abc123",
            "Origin" to "https://valid.example.com"
        )

        val clean = HttpSecurityUtils.sanitizeHeaders(raw)

        assertFalse(clean.containsKey("Content-Length"))
        assertFalse(clean.containsKey("Transfer-Encoding"))
        assertFalse(clean.containsKey("Host"))
        assertFalse(clean.containsKey("Connection"))
        assertFalse(clean.containsKey("Upgrade"))
        assertFalse(clean.containsKey("TE"))
        assertFalse(clean.containsKey("Proxy-Authorization"))
        assertFalse(clean.containsKey(":authority"))
        assertEquals("https://valid.example.com/watch", clean["Referer"])
        assertEquals("session=abc123", clean["Cookie"])
        assertEquals("https://valid.example.com", clean["Origin"])
    }

    @Test
    fun `sanitizeHeaderEntry and sanitizeUserAgent reject CRLF injection`() {
        assertNull(HttpSecurityUtils.sanitizeHeaderEntry("X-Custom\r\nEvil", "1"))
        assertNull(HttpSecurityUtils.sanitizeHeaderEntry("Referer", "https://a.com\r\nTransfer-Encoding: chunked"))
        assertNull(HttpSecurityUtils.sanitizeHeaderEntry("X-Null", "abc\u0000def"))
        assertNull(HttpSecurityUtils.sanitizeUserAgent("Mozilla/5.0\r\nHost: evil.com"))

        assertEquals(
            "Mozilla/5.0",
            HttpSecurityUtils.sanitizeUserAgent("  Mozilla/5.0  ")
        )
    }

    @Test
    fun `isAllowedHttpUrl allows http and https and rejects unsafe schemes`() {
        assertTrue(HttpSecurityUtils.isAllowedHttpUrl("https://example.com/stream.m3u8"))
        assertTrue(HttpSecurityUtils.isAllowedHttpUrl("http://192.168.1.10:8080/live"))
        assertFalse(HttpSecurityUtils.isAllowedHttpUrl("file:///etc/passwd"))
        assertFalse(HttpSecurityUtils.isAllowedHttpUrl("javascript:alert(1)"))
        assertFalse(HttpSecurityUtils.isAllowedHttpUrl("content://settings/secure"))
        assertFalse(HttpSecurityUtils.isAllowedHttpUrl("https://example.com/a\r\nb"))
        assertFalse(HttpSecurityUtils.isAllowedHttpUrl(""))
    }

    @Test
    fun `normalizeHttpUrl encodes literal spaces in search queries while rejecting control chars`() {
        assertEquals(
            "https://vegamoviez.cv/search.php?q=Kings%20of%20Jo'burg&page=1",
            HttpSecurityUtils.normalizeHttpUrl("https://vegamoviez.cv/search.php?q=Kings of Jo'burg&page=1")
        )
        assertNull(HttpSecurityUtils.normalizeHttpUrl("https://example.com/a\nb"))
        assertNull(HttpSecurityUtils.normalizeHttpUrl("https://example.com/a\tb"))
        assertNull(HttpSecurityUtils.normalizeHttpUrl("file:///etc/passwd"))
    }
}
