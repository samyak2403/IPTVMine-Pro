package com.samyak.player.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VegaCompatJsTest {

    @Test
    fun `buildCompatJs exposes complete vega providerContext and runtime globals`() {
        val js = VegaCompatJs.buildCompatJs("Mozilla/5.0 TestAgent", isTv = false)

        // Ensure no unresolved Kotlin template placeholders leaked into JS
        assertFalse(js.contains("\${"))
        assertTrue(js.contains("Mozilla/5.0 TestAgent"))

        // Runtime globals required by vega, mod, multi, kartoons2, 1cinevood
        assertTrue(js.contains("window.__vegaExecModule"))
        assertTrue(js.contains("window.__vegaGetProviderGlobal"))
        assertTrue(js.contains("window.__vegaRequire"))
        assertTrue(js.contains("window.__vegaCreateSignal"))
        assertTrue(js.contains("'providerGlobal'"))

        // providerContext API parity with vega-app
        assertTrue(js.contains("getCookies: async function"))
        assertTrue(js.contains("kvKeys"))
        assertTrue(js.contains("instance.create ="))
        assertTrue(js.contains("interceptors"))
        assertTrue(js.contains("evictWafCookies"))
        assertTrue(js.contains("cfg.responseType !== 'text'"))
        assertTrue(js.contains("res: { responseUrl: resolvedUrl }"))
        assertTrue(js.contains("err.isAxiosError = true"))
        assertTrue(js.contains("add: function(selector, context)"))
        assertTrue(js.contains("options.redirect === 'manual'"))

        assertTrue(IptvMineAndroidBridgeHelper.isLargeOrStreamingBinaryResponse(200, "video/x-matroska", -1L))
        assertTrue(IptvMineAndroidBridgeHelper.isLargeOrStreamingBinaryResponse(200, "application/octet-stream", 1024L))
        assertTrue(IptvMineAndroidBridgeHelper.isLargeOrStreamingBinaryResponse(200, "text/plain", 5L * 1024L * 1024L))
        assertFalse(IptvMineAndroidBridgeHelper.isLargeOrStreamingBinaryResponse(200, "text/html; charset=utf-8", 2048L))
        assertFalse(IptvMineAndroidBridgeHelper.isLargeOrStreamingBinaryResponse(403, "text/html", 2048L))
    }

    @Test
    fun `buildCompatJs preserves leading whitespace before post-contains combinators`() {
        val compact = VegaCompatJs.buildCompatJs("Mozilla/5.0 TestAgent", isTv = true)
            .replace(Regex("\\s+"), " ")

        assertTrue(compact.contains("const hasLeadingSpace = /^\\s/.test(rawRight || \"\");"))
        assertTrue(compact.contains("const isCombinator = hasLeadingSpace || firstChar === '>'"))
        // .next(selector) checks immediate sibling rather than scanning arbitrarily far ahead
        val nextMethod = compact
            .substringAfter("next: function(selector)")
            .substringBefore("prev: function(selector)")
        assertTrue(nextMethod.contains("const next = el.nextElementSibling;"))
        assertFalse(nextMethod.contains("while (next)"))
    }
}
