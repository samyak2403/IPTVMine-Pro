package com.samyak.player.drm

import android.media.MediaDrm
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.samyak.player.net.HttpSecurityUtils
import com.samyak.player.net.StreamUrlParser
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Parses Kodi InputStream Adaptive `#KODIPROP` DRM directives into [DrmConfig]:
 * - `#KODIPROP:inputstream.adaptive.drm=<JSON>`
 * - `#KODIPROP:inputstream.adaptive.drm_legacy=<keySystem>[|<licenseUrlOrKeyIds>[|<headers>]]`
 * - `#KODIPROP:inputstream.adaptive.license_type` + `#KODIPROP:inputstream.adaptive.license_key`
 */
object KodiDrmParser {

    private const val KODIPROP_PREFIX = "#KODIPROP:"
    private const val PROP_DRM = "inputstream.adaptive.drm"
    private const val PROP_DRM_LEGACY = "inputstream.adaptive.drm_legacy"
    private const val PROP_LICENSE_TYPE = "inputstream.adaptive.license_type"
    private const val PROP_LICENSE_KEY = "inputstream.adaptive.license_key"

    val CLEARKEY_UUID: UUID = UUID.fromString("e2719d58-a985-b3c9-781a-b030af78d30e")
    val WIDEVINE_UUID: UUID = UUID.fromString("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed")
    val PLAYREADY_UUID: UUID = UUID.fromString("9a04f079-9840-4286-ab92-e65be0885f95")
    val WISEPLAY_UUID: UUID = UUID.fromString("3d5e6d35-9b9a-41e8-b843-dd3c6e72c42c")

    private val defaultSchemeCheck: (UUID) -> Boolean = { uuid ->
        try {
            MediaDrm.isCryptoSchemeSupported(uuid)
        } catch (_: Throwable) {
            true
        }
    }

    /**
     * Parses a `#KODIPROP:key=value` line into a lowercased key and trimmed value.
     */
    fun parseKodiPropLine(line: String): Pair<String, String>? {
        val trimmed = line.trim()
        if (!trimmed.startsWith(KODIPROP_PREFIX, ignoreCase = true)) return null
        val directive = trimmed.substring(KODIPROP_PREFIX.length).trim()
        val eqIdx = directive.indexOf('=')
        if (eqIdx <= 0) return null
        val key = directive.substring(0, eqIdx).trim().lowercase()
        val value = directive.substring(eqIdx + 1).trim()
        if (key.isEmpty() || value.isEmpty()) return null
        return key to value
    }

    /**
     * Resolves collected `#KODIPROP` properties for a channel into a single [DrmConfig].
     * Follows InputStream Adaptive precedence: `drm` > `drm_legacy` > `license_type`/`license_key`.
     */
    fun resolveDrmConfig(
        props: Map<String, String>,
        isSchemeSupported: (UUID) -> Boolean = defaultSchemeCheck
    ): DrmConfig? {
        if (props.isEmpty()) return null

        props[PROP_DRM]?.let { drmJson ->
            parseDrmJson(drmJson, isSchemeSupported)?.let { return it }
        }

        props[PROP_DRM_LEGACY]?.let { legacySpec ->
            parseDrmLegacy(legacySpec, isSchemeSupported)?.let { return it }
        }

        val licenseType = props[PROP_LICENSE_TYPE]
        if (!licenseType.isNullOrBlank()) {
            val licenseKey = props[PROP_LICENSE_KEY].orEmpty()
            val combined = if (licenseKey.isNotEmpty()) "$licenseType|$licenseKey" else licenseType
            parseDrmLegacy(combined, isSchemeSupported)?.let { return it }
        }

        return null
    }

    fun parseDrmJson(
        rawJson: String,
        isSchemeSupported: (UUID) -> Boolean = defaultSchemeCheck
    ): DrmConfig? {
        val root = try {
            JsonParser.parseString(rawJson.trim())
        } catch (_: Exception) {
            return null
        }
        if (!root.isJsonObject) return null
        val obj = root.asJsonObject

        data class Candidate(val priority: Int, val order: Int, val config: DrmConfig)

        val candidates = ArrayList<Candidate>()
        var order = 0
        for ((keySystem, element) in obj.entrySet()) {
            if (keySystem.equals("none", ignoreCase = true)) continue
            val uuid = keySystemToUuid(keySystem) ?: continue
            if (!isSchemeSupported(uuid)) continue
            val cfgObj = element.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
            val priority = cfgObj.optInt("priority") ?: Int.MAX_VALUE
            val forceSingle = cfgObj.optBoolean("force_single_session")
            val multiSession = forceSingle == false

            val licenseObj = cfgObj.optObject("license")
            val rawServerUrl = licenseObj?.optString("server_url")?.trim()
            val reqParams = licenseObj?.optString("req_params").orEmpty()
            val headers = parseHeadersElement(licenseObj?.get("req_headers"))

            var licenseUrl: String? = null
            var clearKeyJson: String? = null

            if (uuid == CLEARKEY_UUID) {
                val keyIdsObj = licenseObj?.optObject("keyids")
                if (keyIdsObj != null && keyIdsObj.size() > 0) {
                    val pairs = LinkedHashMap<String, String>()
                    for ((kid, keyEl) in keyIdsObj.entrySet()) {
                        val keyVal = keyEl.takeIf { it.isJsonPrimitive }?.asString?.trim()
                        if (!keyVal.isNullOrEmpty()) pairs[kid] = keyVal
                    }
                    clearKeyJson = buildClearKeyJwkJson(pairs)
                }
            }

            if (clearKeyJson == null && !rawServerUrl.isNullOrEmpty()) {
                if (uuid == CLEARKEY_UUID && rawServerUrl.startsWith("data:", ignoreCase = true)) {
                    clearKeyJson = parseDataUriClearKeyJson(rawServerUrl)
                } else {
                    val fullUrl = if (reqParams.isNotEmpty()) "$rawServerUrl$reqParams" else rawServerUrl
                    licenseUrl = HttpSecurityUtils.normalizeHttpUrl(fullUrl)
                }
            }

            candidates.add(
                Candidate(
                    priority = priority,
                    order = order++,
                    config = DrmConfig(
                        schemeUuid = uuid.toString(),
                        licenseUrl = licenseUrl,
                        licenseHeaders = HashMap(headers),
                        clearKeyJson = clearKeyJson,
                        multiSession = multiSession
                    )
                )
            )
        }

        return candidates
            .sortedWith(compareBy<Candidate> { if (it.priority <= 0) Int.MAX_VALUE else it.priority }.thenBy { it.order })
            .firstOrNull()
            ?.config
    }

    fun parseDrmLegacy(
        rawSpec: String,
        isSchemeSupported: (UUID) -> Boolean = defaultSchemeCheck
    ): DrmConfig? {
        val parts = rawSpec.trim().split('|', limit = 3)
        val keySystem = parts.getOrNull(0)?.trim().orEmpty()
        if (keySystem.isEmpty() || keySystem.equals("none", ignoreCase = true)) return null
        val uuid = keySystemToUuid(keySystem) ?: return null
        if (!isSchemeSupported(uuid)) return null

        val target = parts.getOrNull(1)?.trim().orEmpty()
        val rawHeaders = parts.getOrNull(2)?.trim().orEmpty()
        val headers = if (rawHeaders.isNotEmpty()) StreamUrlParser.parseQueryHeaders(rawHeaders) else emptyMap()

        var licenseUrl: String? = null
        var clearKeyJson: String? = null

        if (target.isNotEmpty()) {
            when {
                uuid == CLEARKEY_UUID && target.startsWith("data:", ignoreCase = true) -> {
                    clearKeyJson = parseDataUriClearKeyJson(target)
                }
                uuid == CLEARKEY_UUID && target.startsWith("{") -> {
                    clearKeyJson = normalizeInlineClearKeyJson(target)
                }
                target.startsWith("http://", ignoreCase = true) ||
                    target.startsWith("https://", ignoreCase = true) -> {
                    licenseUrl = HttpSecurityUtils.normalizeHttpUrl(target)
                }
                uuid == CLEARKEY_UUID && target.contains(':') -> {
                    val pairs = LinkedHashMap<String, String>()
                    for (entry in target.split(',')) {
                        val colon = entry.indexOf(':')
                        if (colon <= 0 || colon == entry.lastIndex) continue
                        val kid = entry.substring(0, colon).trim()
                        val key = entry.substring(colon + 1).trim()
                        if (kid.isNotEmpty() && key.isNotEmpty()) pairs[kid] = key
                    }
                    clearKeyJson = buildClearKeyJwkJson(pairs)
                }
            }
        }

        return DrmConfig(
            schemeUuid = uuid.toString(),
            licenseUrl = licenseUrl,
            licenseHeaders = HashMap(headers),
            clearKeyJson = clearKeyJson,
            multiSession = false
        )
    }

    fun keySystemToUuid(rawKeySystem: String): UUID? = when (rawKeySystem.trim().lowercase()) {
        "com.widevine.alpha", "widevine" -> WIDEVINE_UUID
        "org.w3.clearkey", "clearkey" -> CLEARKEY_UUID
        "com.microsoft.playready", "playready" -> PLAYREADY_UUID
        "com.huawei.wiseplay", "wiseplay" -> WISEPLAY_UUID
        else -> null
    }

    internal fun buildClearKeyJwkJson(keyIds: Map<String, String>): String? {
        if (keyIds.isEmpty()) return null
        val keysJson = StringBuilder("[")
        var count = 0
        for ((rawKid, rawKey) in keyIds) {
            val kidBytes = decodeHex(rawKid) ?: continue
            val keyBytes = decodeHex(rawKey) ?: continue
            if (count > 0) keysJson.append(',')
            keysJson.append("{\"kty\":\"oct\",\"k\":\"")
                .append(base64UrlNoPadEncode(keyBytes))
                .append("\",\"kid\":\"")
                .append(base64UrlNoPadEncode(kidBytes))
                .append("\"}")
            count++
        }
        keysJson.append(']')
        if (count == 0) return null
        return "{\"keys\":$keysJson,\"type\":\"temporary\"}"
    }

    internal fun parseDataUriClearKeyJson(dataUri: String): String? {
        val commaIdx = dataUri.indexOf(',')
        if (commaIdx <= 0 || commaIdx == dataUri.lastIndex) return null
        val meta = dataUri.substring(0, commaIdx).lowercase()
        val payload = dataUri.substring(commaIdx + 1).trim()
        val rawJson = if (meta.contains(";base64")) {
            val decoded = decodeBase64(payload) ?: return null
            String(decoded, StandardCharsets.UTF_8)
        } else {
            payload
        }
        return normalizeInlineClearKeyJson(rawJson)
    }

    private fun normalizeInlineClearKeyJson(rawJson: String): String? {
        return try {
            val el = JsonParser.parseString(rawJson.trim())
            if (el.isJsonObject && el.asJsonObject.has("keys")) el.asJsonObject.toString() else null
        } catch (_: Exception) {
            null
        }
    }

    private fun parseHeadersElement(element: JsonElement?): Map<String, String> {
        if (element == null || element.isJsonNull) return emptyMap()
        if (element.isJsonPrimitive) {
            return StreamUrlParser.parseQueryHeaders(element.asString)
        }
        if (element.isJsonObject) {
            val raw = LinkedHashMap<String, String>()
            for ((k, v) in element.asJsonObject.entrySet()) {
                if (v.isJsonPrimitive) raw[k] = v.asString
            }
            return HttpSecurityUtils.sanitizeHeaders(raw)
        }
        return emptyMap()
    }

    private fun JsonObject.optObject(key: String): JsonObject? {
        val el = get(key) ?: return null
        return if (el.isJsonObject) el.asJsonObject else null
    }

    private fun JsonObject.optString(key: String): String? {
        val el = get(key) ?: return null
        return if (el.isJsonPrimitive && el.asJsonPrimitive.isString) el.asString else null
    }

    private fun JsonObject.optInt(key: String): Int? {
        val el = get(key) ?: return null
        return try {
            if (el.isJsonPrimitive && el.asJsonPrimitive.isNumber) el.asInt else null
        } catch (_: Exception) {
            null
        }
    }

    private fun JsonObject.optBoolean(key: String): Boolean? {
        val el = get(key) ?: return null
        return try {
            if (el.isJsonPrimitive && el.asJsonPrimitive.isBoolean) el.asBoolean else null
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeHex(raw: String): ByteArray? {
        val hex = raw.trim().replace("-", "")
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = hex[i * 2].digitToIntOrNull(16) ?: return null
            val lo = hex[i * 2 + 1].digitToIntOrNull(16) ?: return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private const val BASE64_URL_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private fun base64UrlNoPadEncode(bytes: ByteArray): String {
        val out = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i++].toInt() and 0xFF
            val hasB1 = i < bytes.size
            val b1 = if (hasB1) bytes[i++].toInt() and 0xFF else 0
            val hasB2 = i < bytes.size
            val b2 = if (hasB2) bytes[i++].toInt() and 0xFF else 0

            out.append(BASE64_URL_ALPHABET[b0 ushr 2])
            out.append(BASE64_URL_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (hasB1) out.append(BASE64_URL_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            if (hasB2) out.append(BASE64_URL_ALPHABET[b2 and 0x3F])
        }
        return out.toString()
    }

    private fun decodeBase64(input: String): ByteArray? {
        val clean = input.filterNot { it.isWhitespace() }
        if (clean.isEmpty()) return null
        val out = ArrayList<Byte>((clean.length * 3) / 4)
        var buffer = 0
        var bits = 0
        for (ch in clean) {
            if (ch == '=') break
            val v = when (ch) {
                in 'A'..'Z' -> ch.code - 'A'.code
                in 'a'..'z' -> ch.code - 'a'.code + 26
                in '0'..'9' -> ch.code - '0'.code + 52
                '+', '-' -> 62
                '/', '_' -> 63
                else -> return null
            }
            buffer = (buffer shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.add(((buffer ushr bits) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }
}
