package com.samyak.player.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VegaCookieUtilsTest {

    @Test
    fun `parseWebViewOptions clamps timeout and sanitizes headers`() {
        val json = """
            {
              "waitForCookie": "cf_clearance",
              "force": true,
              "timeoutMs": 999999,
              "title": "Verify access",
              "description": "Tap checkbox",
              "injectedJavaScript": "window.test=1;",
              "headers": {
                "User-Agent": "CustomUA/1.0",
                "Evil\r\nHeader": "x",
                "Host": "attacker.example"
              }
            }
        """.trimIndent()

        val parsed = VegaCookieUtils.parseWebViewOptions(json)
        assertEquals("cf_clearance", parsed.waitForCookie)
        assertTrue(parsed.force)
        assertEquals(120_000L, parsed.timeoutMs)
        assertEquals("Verify access", parsed.title)
        assertEquals("Tap checkbox", parsed.description)
        assertEquals("window.test=1;", parsed.injectedJavaScript)
        assertEquals("CustomUA/1.0", parsed.headers["User-Agent"])
        assertFalse(parsed.headers.containsKey("Host"))
    }

    @Test
    fun `parseReactNativeWafMessage extracts terminal token or data and html`() {
        val tokenMsg = VegaCookieUtils.parseReactNativeWafMessage("""{"__waf":true,"token":"abc123"}""")
        assertEquals("abc123" to null, tokenMsg)

        val htmlMsg = VegaCookieUtils.parseReactNativeWafMessage("""{"__waf":true,"html":"<html>ok</html>"}""")
        assertEquals(null to "<html>ok</html>", htmlMsg)

        assertNull(VegaCookieUtils.parseReactNativeWafMessage("""{"other":true}"""))
    }

    @Test
    fun `cookie parsing and matching handles base64 equals and attributes`() {
        val header = "session=abc=123==; cf_clearance=xyz999; empty="
        val map = VegaCookieUtils.parseCookieHeaderToMap(header)
        assertEquals("abc=123==", map["session"])
        assertEquals("xyz999", map["cf_clearance"])
        assertTrue(VegaCookieUtils.hasCookie(header, "cf_clearance"))
        assertFalse(VegaCookieUtils.hasCookie(header, "empty"))
        assertFalse(VegaCookieUtils.hasCookie(header, "missing"))

        val extracted = VegaCookieUtils.extractSetCookiePairs(
            listOf(
                "cf_clearance=token==1; Path=/; HttpOnly; Secure",
                "__cf_bm=abc; Max-Age=1800"
            )
        )
        assertEquals("token==1", extracted["cf_clearance"])
        assertEquals("abc", extracted["__cf_bm"])
        assertEquals("cf_clearance=token==1; __cf_bm=abc", VegaCookieUtils.buildCookieString(extracted))
    }

    @Test
    fun `looksLikeWafChallenge identifies Cloudflare and ignores normal HTML`() {
        assertTrue(
            VegaCookieUtils.looksLikeWafChallenge(
                statusCode = 403,
                headers = mapOf("cf-mitigated" to "challenge"),
                body = "<html><title>Just a moment...</title></html>"
            )
        )
        assertTrue(
            VegaCookieUtils.looksLikeWafChallenge(
                statusCode = 503,
                headers = mapOf("cf-ray" to "12345-BOM"),
                body = "Please wait"
            )
        )
        assertFalse(
            VegaCookieUtils.looksLikeWafChallenge(
                statusCode = 200,
                headers = mapOf("content-type" to "text/html"),
                body = "<html><title>Season 1 Episodes</title><body><h3>Episode 1</h3></body></html>"
            )
        )
    }

    @Test
    fun `decodeEvaluateJavascriptString unescapes JSON string literal`() {
        val encoded = "\"\\u003Chtml><body>Hello\\n\\\"World\\\"</body>\\u003C/html>\""
        val decoded = VegaCookieUtils.decodeEvaluateJavascriptString(encoded)
        assertEquals("<html><body>Hello\n\"World\"</body></html>", decoded)
        assertEquals("", VegaCookieUtils.decodeEvaluateJavascriptString("null"))
    }

    @Test
    fun `resolveVegaRepoUrl normalizes github mirrors manifests and shorthands`() {
        assertEquals(
            "https://raw.githubusercontent.com/vega-org/vega-providers/refs/heads/main",
            VegaCookieUtils.resolveVegaRepoUrl("@vega")
        )
        assertEquals(
            "https://raw.githubusercontent.com/vertex2029/vertex-providers/refs/heads/dev",
            VegaCookieUtils.resolveVegaRepoUrl("https://github.com/vertex2029/vertex-providers/tree/dev/manifest.json")
        )
        assertEquals(
            "https://codeberg.org/user/repo/raw/branch/main",
            VegaCookieUtils.resolveVegaRepoUrl("https://codeberg.org/user/repo/src/branch/main/manifest.json")
        )
        assertEquals(
            "https://gitlab.com/user/repo/-/raw/v2",
            VegaCookieUtils.resolveVegaRepoUrl("https://gitlab.com/user/repo/-/blob/v2/manifest.json")
        )
        val parsed = VegaCookieUtils.parseWebViewOptions(null)
        assertNull(parsed.waitForCookie)
        assertFalse(parsed.force)
    }

    @Test
    fun `patchCollectionMetaJs auto-enhances API_URL meta modules once without hardcoded hosts`() {
        assertEquals("", VegaCookieUtils.patchCollectionMetaJs(""))
        assertEquals("   ", VegaCookieUtils.patchCollectionMetaJs("   "))

        val unrelated = "exports.getMeta = async function() { return {}; };"
        assertEquals(unrelated, VegaCookieUtils.patchCollectionMetaJs(unrelated))

        val sample = "var API_URL='https://api.example.com/v1/web'; /* detail/video */ exports.getMeta = async function() { throw new Error('no seasons available for this show'); };"
        val patched = VegaCookieUtils.patchCollectionMetaJs(sample)
        assertTrue(patched.startsWith(sample))
        assertTrue(patched.contains("detail/collection?type=tvshow"))
        assertTrue(patched.contains("detail/tab/tvshowseasons"))
        assertTrue(patched.contains("__vegaFetchApiMeta"))
        assertFalse(patched.contains("mxplayer.in"))
        assertEquals(patched, VegaCookieUtils.patchCollectionMetaJs(patched))
    }

    @Test
    fun `isValidJsModule rejects blank NUL-corrupted and HTML responses while accepting valid JS`() {
        assertFalse(VegaCookieUtils.isValidJsModule(""))
        assertFalse(VegaCookieUtils.isValidJsModule("   \n\t  "))
        assertFalse(VegaCookieUtils.isValidJsModule("\u0000".repeat(9519)))
        assertFalse(VegaCookieUtils.isValidJsModule("exports.getMeta = 1;\u0000"))
        assertFalse(VegaCookieUtils.isValidJsModule("<!DOCTYPE html><html><body>502 Bad Gateway</body></html>"))
        assertFalse(VegaCookieUtils.isValidJsModule("  <html lang=\"en\">404</html>"))
        assertFalse(VegaCookieUtils.isValidJsModule("<?xml version=\"1.0\"?><Error/>"))

        assertTrue(VegaCookieUtils.isValidJsModule("// @vertex-provider mxplayer\nexports.getMeta = async () => ({});"))
        assertTrue(VegaCookieUtils.isValidJsModule("\"use strict\";module.exports={getMeta:async()=>({})};"))
    }
}
