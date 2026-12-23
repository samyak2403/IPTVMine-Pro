package com.samyak.iptvminepro

import com.samyak.iptvminepro.provider.PrivateSpaceRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateSpaceRepositoryTest {

    @Test
    fun generateRecoveryCode_matchesExpectedFormat() {
        val code = PrivateSpaceRepository.generateRecoveryCode()
        assertTrue(code.matches(Regex("""^IPTV-[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}$""")))
    }

    @Test
    fun buildAndExtractRecoveryCode_roundTripsFromFullFileAndRawCode() {
        val code = "IPTV-AB23-CD45-EF67"
        val fileText = PrivateSpaceRepository.buildRecoveryFileContent(code, createdAtMs = 1_766_400_000_000L)

        assertTrue(fileText.contains("Recovery Code: $code"))
        assertTrue(fileText.contains("PIN recovery in case you forget your PIN"))
        assertEquals(code, PrivateSpaceRepository.extractRecoveryCode(fileText))
        assertEquals(code, PrivateSpaceRepository.extractRecoveryCode("  iptv-ab23-cd45-ef67  "))
        assertNull(PrivateSpaceRepository.extractRecoveryCode("   "))
    }
}
