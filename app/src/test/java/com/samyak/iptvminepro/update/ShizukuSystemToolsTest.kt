package com.samyak.iptvminepro.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuSystemToolsTest {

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
