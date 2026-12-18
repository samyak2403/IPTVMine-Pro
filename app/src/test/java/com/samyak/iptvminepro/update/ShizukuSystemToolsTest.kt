package com.samyak.iptvminepro.update

import com.samyak.iptvminepro.network.DnsMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuSystemToolsTest {

    @Test
    fun resolvePrivateDnsTarget_mapsBuiltInProvidersAndOff() {
        assertEquals(
            PrivateDnsTarget.Hostname("one.one.one.one"),
            ShizukuSystemTools.resolvePrivateDnsTarget(DnsMode.CLOUDFLARE, "")
        )
        assertEquals(
            PrivateDnsTarget.Hostname("dns.google"),
            ShizukuSystemTools.resolvePrivateDnsTarget(DnsMode.GOOGLE, "")
        )
        assertEquals(
            PrivateDnsTarget.Hostname("dns.adguard-dns.com"),
            ShizukuSystemTools.resolvePrivateDnsTarget(DnsMode.ADGUARD, "")
        )
        assertEquals(
            PrivateDnsTarget.Opportunistic,
            ShizukuSystemTools.resolvePrivateDnsTarget(DnsMode.OFF, "")
        )
    }

    @Test
    fun extractValidHostname_validatesUrlsAndRejectsIpsOrShellChars() {
        assertEquals(
            "dns.quad9.net",
            ShizukuSystemTools.extractValidHostname("https://dns.quad9.net/dns-query")
        )
        assertEquals(
            "dns.nextdns.io",
            ShizukuSystemTools.extractValidHostname("  dns.nextdns.io:853/profile ")
        )
        assertNull(ShizukuSystemTools.extractValidHostname(""))
        assertNull(ShizukuSystemTools.extractValidHostname("https://1.1.1.1/dns-query"))
        assertNull(ShizukuSystemTools.extractValidHostname("dns.google; rm -rf /"))
    }

    @Test
    fun formatPrivateDnsSummary_formatsAllSystemModes() {
        assertEquals(
            "Requires Android 9+",
            ShizukuSystemTools.formatPrivateDnsSummary(false, "hostname", "dns.google")
        )
        assertEquals(
            "dns.google",
            ShizukuSystemTools.formatPrivateDnsSummary(true, "hostname", "dns.google")
        )
        assertEquals(
            "Automatic (Default)",
            ShizukuSystemTools.formatPrivateDnsSummary(true, "opportunistic", "")
        )
        assertEquals(
            "Disabled",
            ShizukuSystemTools.formatPrivateDnsSummary(true, "off", "")
        )
    }

    @Test
    fun sanitizeLogcatOutput_redactsSensitiveHeadersAndTruncates() {
        val raw = "I/Http: Authorization: Bearer secret123\nI/Net: Cookie=abc=xyz; path=/\nI/Player: Ready"
        val cleaned = ShizukuSystemTools.sanitizeLogcatOutput(raw)
        assertFalse(cleaned.contains("secret123"))
        assertFalse(cleaned.contains("abc=xyz"))
        assertTrue(cleaned.contains("Authorization=[REDACTED]"))
        assertTrue(cleaned.contains("Cookie=[REDACTED]"))
        assertTrue(cleaned.contains("I/Player: Ready"))

        val longText = "a".repeat(200)
        val truncated = ShizukuSystemTools.sanitizeLogcatOutput(longText, maxChars = 50)
        assertTrue(truncated.startsWith("...\n"))
        assertEquals(54, truncated.length)
    }
}
