package com.samyak.player.drm

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64

class KodiDrmParserTest {

    @Test
    fun parseKodiPropLine_handlesEqualsInJsonAndLegacyValues() {
        val drmLine =
            """#KODIPROP:inputstream.adaptive.drm={"org.w3.clearkey":{"license":{"keyids":{"e4cce7421f2843fe94915343372ba185":"a55effc1eb5ccf1af1c4f09abbb1cd39"}}}}"""
        val parsedDrm = KodiDrmParser.parseKodiPropLine(drmLine)
        assertNotNull(parsedDrm)
        assertEquals("inputstream.adaptive.drm", parsedDrm!!.first)
        assertTrue(parsedDrm.second.startsWith("{"))

        val legacyLine =
            "#kodiprop:inputstream.adaptive.drm_legacy=com.widevine.alpha|https://lic.example.com/auth?token=abc==|User-Agent=Test%2F1.0"
        val parsedLegacy = KodiDrmParser.parseKodiPropLine(legacyLine)
        assertNotNull(parsedLegacy)
        assertEquals("inputstream.adaptive.drm_legacy", parsedLegacy!!.first)
        assertEquals(
            "com.widevine.alpha|https://lic.example.com/auth?token=abc==|User-Agent=Test%2F1.0",
            parsedLegacy.second
        )

        assertNull(KodiDrmParser.parseKodiPropLine("#EXTINF:-1,Channel"))
        assertNull(KodiDrmParser.parseKodiPropLine("#KODIPROP:invalid_no_equals"))
    }

    @Test
    fun issue23Examples_drmJsonAndDrmLegacyProduceValidClearKeyJwk() {
        val jsonProp =
            """{"org.w3.clearkey":{"license":{"keyids":{"e4cce7421f2843fe94915343372ba185":"a55effc1eb5ccf1af1c4f09abbb1cd39"}}}}"""
        val legacyProp =
            "org.w3.clearkey|e4cce7421f2843fe94915343372ba185:a55effc1eb5ccf1af1c4f09abbb1cd39"

        val fromJson = KodiDrmParser.parseDrmJson(jsonProp) { true }
        val fromLegacy = KodiDrmParser.parseDrmLegacy(legacyProp) { true }

        assertNotNull(fromJson)
        assertNotNull(fromLegacy)
        assertEquals(KodiDrmParser.CLEARKEY_UUID, fromJson!!.uuid)
        assertEquals(KodiDrmParser.CLEARKEY_UUID, fromLegacy!!.uuid)
        assertNull(fromJson.licenseUrl)
        assertEquals(fromJson.clearKeyJson, fromLegacy.clearKeyJson)

        val jwk = JsonParser.parseString(fromJson.clearKeyJson!!).asJsonObject
        assertEquals("temporary", jwk.get("type").asString)
        val keys = jwk.getAsJsonArray("keys")
        assertEquals(1, keys.size())
        val entry = keys[0].asJsonObject
        assertEquals("oct", entry.get("kty").asString)
        // Base64url without '=' padding for 16 bytes -> 22 chars
        val kid = entry.get("kid").asString
        val k = entry.get("k").asString
        assertEquals(22, kid.length)
        assertEquals(22, k.length)
        assertFalse(kid.contains('='))
        assertFalse(k.contains('='))
        val expectedKid = Base64.getUrlEncoder().withoutPadding().encodeToString(
            "e4cce7421f2843fe94915343372ba185".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        )
        val expectedKey = Base64.getUrlEncoder().withoutPadding().encodeToString(
            "a55effc1eb5ccf1af1c4f09abbb1cd39".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        )
        assertEquals(expectedKid, kid)
        assertEquals(expectedKey, k)
    }

    @Test
    fun clearKey_supportsMultiplePairsHyphensAndDataUri() {
        val legacyMulti =
            "org.w3.clearkey|00010203-0405-0607-0809-0a0b0c0d0e0f:00112233445566778899aabbccddeeff,11111111111111111111111111111111:22222222222222222222222222222222"
        val cfgMulti = KodiDrmParser.parseDrmLegacy(legacyMulti) { true }
        assertNotNull(cfgMulti?.clearKeyJson)
        val keys = JsonParser.parseString(cfgMulti!!.clearKeyJson!!).asJsonObject.getAsJsonArray("keys")
        assertEquals(2, keys.size())

        val rawJwk = """{"keys":[{"kty":"oct","k":"pV7_wetczxrxwg-au7HNOQ","kid":"5MznQh8oQ_6UkVNDNyuxhQ"}],"type":"temporary"}"""
        val b64 = Base64.getEncoder().encodeToString(rawJwk.toByteArray(StandardCharsets.UTF_8))
        val dataUri = "data:application/json;base64,$b64"

        val fromLegacyData = KodiDrmParser.parseDrmLegacy("org.w3.clearkey|$dataUri") { true }
        val fromJsonData = KodiDrmParser.parseDrmJson(
            """{"org.w3.clearkey":{"license":{"server_url":"$dataUri"}}}"""
        ) { true }
        assertNotNull(fromLegacyData?.clearKeyJson)
        assertEquals(fromLegacyData?.clearKeyJson, fromJsonData?.clearKeyJson)
    }

    @Test
    fun widevine_parsesServerUrlHeadersParamsAndSessionFlags() {
        val drmJson = """
            {
              "com.widevine.alpha": {
                "force_single_session": false,
                "license": {
                  "server_url": "https://license.example.com/acquire",
                  "req_params": "?device=android",
                  "req_headers": "User-Agent=CustomAgent%2F1.0&X-Auth=secret123&Host=evil.com"
                }
              }
            }
        """.trimIndent()

        val cfg = KodiDrmParser.parseDrmJson(drmJson) { true }
        assertNotNull(cfg)
        assertEquals(KodiDrmParser.WIDEVINE_UUID, cfg!!.uuid)
        assertEquals("https://license.example.com/acquire?device=android", cfg.licenseUrl)
        assertTrue(cfg.multiSession)
        assertEquals("CustomAgent/1.0", cfg.licenseHeaders["User-Agent"])
        assertEquals("secret123", cfg.licenseHeaders["X-Auth"])
        assertFalse(cfg.licenseHeaders.containsKey("Host"))

        val legacy = KodiDrmParser.parseDrmLegacy(
            "com.widevine.alpha|https://license.example.com/wv|Authorization=Bearer%20tok"
        ) { true }
        assertNotNull(legacy)
        assertEquals(KodiDrmParser.WIDEVINE_UUID, legacy!!.uuid)
        assertEquals("https://license.example.com/wv", legacy.licenseUrl)
        assertEquals("Bearer tok", legacy.licenseHeaders["Authorization"])
        assertFalse(legacy.multiSession)
    }

    @Test
    fun multiDrm_respectsPriorityAndSchemeSupport() {
        val multiJson = """
            {
              "com.microsoft.playready": {
                "priority": 1,
                "license": { "server_url": "https://pr.example.com/lic" }
              },
              "com.widevine.alpha": {
                "priority": 2,
                "license": { "server_url": "https://wv.example.com/lic" }
              },
              "none": {
                "license": { "req_headers": "User-Agent=Ignored" }
              }
            }
        """.trimIndent()

        // When both are supported, priority 1 (PlayReady) wins
        val prFirst = KodiDrmParser.parseDrmJson(multiJson) { true }
        assertEquals(KodiDrmParser.PLAYREADY_UUID, prFirst?.uuid)

        // When PlayReady is unsupported on device, Widevine is selected
        val wvFallback = KodiDrmParser.parseDrmJson(multiJson) { uuid ->
            uuid != KodiDrmParser.PLAYREADY_UUID
        }
        assertEquals(KodiDrmParser.WIDEVINE_UUID, wvFallback?.uuid)
        assertEquals("https://wv.example.com/lic", wvFallback?.licenseUrl)
    }

    @Test
    fun resolveDrmConfig_prefersDrmOverDrmLegacyOverOldProps() {
        val props = mapOf(
            "inputstream.adaptive.license_type" to "com.microsoft.playready",
            "inputstream.adaptive.license_key" to "https://old.example.com/lic",
            "inputstream.adaptive.drm_legacy" to "com.widevine.alpha|https://legacy.example.com/lic",
            "inputstream.adaptive.drm" to """{"org.w3.clearkey":{"license":{"server_url":"https://new.example.com/ck"}}}"""
        )

        val resolved = KodiDrmParser.resolveDrmConfig(props) { true }
        assertEquals(KodiDrmParser.CLEARKEY_UUID, resolved?.uuid)
        assertEquals("https://new.example.com/ck", resolved?.licenseUrl)

        val legacyOnly = KodiDrmParser.resolveDrmConfig(
            props - "inputstream.adaptive.drm"
        ) { true }
        assertEquals(KodiDrmParser.WIDEVINE_UUID, legacyOnly?.uuid)
        assertEquals("https://legacy.example.com/lic", legacyOnly?.licenseUrl)

        val oldOnly = KodiDrmParser.resolveDrmConfig(
            props - "inputstream.adaptive.drm" - "inputstream.adaptive.drm_legacy"
        ) { true }
        assertEquals(KodiDrmParser.PLAYREADY_UUID, oldOnly?.uuid)
        assertEquals("https://old.example.com/lic", oldOnly?.licenseUrl)
    }

    @Test
    fun noneAndMalformedInputs_returnNullSafely() {
        assertNull(KodiDrmParser.parseDrmJson("""{"none":{"license":{"req_headers":"User-Agent=UA"}}}""") { true })
        assertNull(KodiDrmParser.parseDrmJson("not json") { true })
        assertNull(KodiDrmParser.parseDrmLegacy("unknown.drm|https://example.com") { true })
        assertNull(KodiDrmParser.buildClearKeyJwkJson(mapOf("not-hex" to "zzzz")))
    }
}
