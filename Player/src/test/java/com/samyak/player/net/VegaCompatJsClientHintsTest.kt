package com.samyak.player.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VegaCompatJsClientHintsTest {

    @Test
    fun buildCompatJs_alignsClientHintsWithUserAgent() {
        val desktopJs = VegaCompatJs.buildCompatJs(
            defaultUserAgent = Http403RetryPlanner.DESKTOP_CHROME_USER_AGENT,
            isTv = false
        )
        assertFalse(desktopJs.contains("\${"))
        assertTrue(desktopJs.contains("\"sec-ch-ua-platform\": \"Windows\""))
        assertTrue(desktopJs.contains("\"sec-ch-ua-mobile\": \"?0\""))
        assertTrue(desktopJs.contains("window.__vegaHttpFetch"))
        assertTrue(desktopJs.contains("window.__vegaOnHttpFetch"))
        assertTrue(desktopJs.contains("httpFetchAsync"))

        val mobileJs = VegaCompatJs.buildCompatJs(
            defaultUserAgent = Http403RetryPlanner.ANDROID_CHROME_USER_AGENT,
            isTv = false
        )
        assertTrue(mobileJs.contains("\"sec-ch-ua-platform\": \"Android\""))
        assertTrue(mobileJs.contains("\"sec-ch-ua-mobile\": \"?1\""))
    }
}
