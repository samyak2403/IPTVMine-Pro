package com.samyak.player.dns

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.samyak.player.net.SharedPlayerHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.FutureTask

enum class DnsMode(
    val key: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val defaultUrl: String
) {
    CLOUDFLARE(
        key = "cloudflare",
        title = "Cloudflare (1.1.1.1)",
        subtitle = "Fast, privacy-first DNS resolver with zero logging",
        badge = "Recommended",
        defaultUrl = "https://1.1.1.1/dns-query"
    ),
    GOOGLE(
        key = "google",
        title = "Google (8.8.8.8)",
        subtitle = "Reliable, globally distributed public DNS by Google",
        badge = "Reliable",
        defaultUrl = "https://dns.google/dns-query"
    ),
    ADGUARD(
        key = "adguard",
        title = "AdGuard DNS",
        subtitle = "Privacy protection with built-in ad and tracker blocking",
        badge = "Ad-Blocking",
        defaultUrl = "https://dns.adguard-dns.com/dns-query"
    ),
    CUSTOM(
        key = "custom",
        title = "Custom Resolver",
        subtitle = "User-defined DNS over HTTPS (DoH) URL",
        badge = "Custom",
        defaultUrl = ""
    ),
    OFF(
        key = "off",
        title = "Off (System Default)",
        subtitle = "Use default DNS provided by your ISP or device",
        badge = "Default",
        defaultUrl = ""
    );

    companion object {
        fun fromKey(key: String?): DnsMode {
            return entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: CLOUDFLARE
        }
    }
}

internal sealed class DohLookupResult {
    data class Resolved(val addresses: List<InetAddress>, val ttlMs: Long) : DohLookupResult()
    data object NxDomain : DohLookupResult()
    data class TransportError(val reason: String) : DohLookupResult()
}

object DnsPreferenceManager {
    private const val TAG = "DnsPreferenceManager"
    private const val PREFS_NAME = "dns_preferences"
    private const val KEY_DNS_MODE = "dns_mode"
    private const val KEY_CUSTOM_URL = "custom_doh_url"

    private const val MIN_CACHE_TTL_MS = 60 * 1000L // 1 minute
    private const val CACHE_TTL_MS = 5 * 60 * 1000L // 5 minutes
    private val DNS_MESSAGE_MEDIA_TYPE = "application/dns-message".toMediaType()
    private const val USER_AGENT = "IPTVMinePro-DoH/1.0"

    private data class CacheEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long
    )

    @Volatile
    private var appContext: Context? = null

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val inFlightLookups = ConcurrentHashMap<String, FutureTask<DohLookupResult>>()
    private val systemFallbackHosts = ConcurrentHashMap<String, Long>()

    private val bootstrapHosts = setOf(
        "1.1.1.1", "1.0.0.1", "cloudflare-dns.com", "one.one.one.one",
        "8.8.8.8", "8.8.4.4", "dns.google",
        "94.140.14.14", "94.140.15.15", "dns.adguard-dns.com",
        "dns.quad9.net",
        "dns.nextdns.io",
        "doh.opendns.com",
        "dns.mullvad.net"
    )

    private val bootstrapIpMap: Map<String, List<String>> = mapOf(
        "cloudflare-dns.com" to listOf("104.16.249.249", "104.16.248.249", "1.1.1.1", "1.0.0.1"),
        "one.one.one.one" to listOf("104.16.249.249", "104.16.248.249", "1.1.1.1", "1.0.0.1"),
        "dns.google" to listOf("8.8.8.8", "8.8.4.4"),
        "dns.adguard-dns.com" to listOf("94.140.14.14", "94.140.15.15"),
        "dns.quad9.net" to listOf("9.9.9.9", "149.112.112.112"),
        "dns.nextdns.io" to listOf("45.90.28.0", "45.90.30.0"),
        "doh.opendns.com" to listOf("208.67.222.222", "208.67.220.220"),
        "dns.mullvad.net" to listOf("194.242.2.2")
    )

    // Bootstrap DNS that provides hardcoded IP addresses for DoH domain names.
    // Prevents ISPs from blocking the resolution of DoH endpoints themselves.
    private val bootstrapDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val lower = hostname.trim().lowercase()
            DohWireCodec.parseLiteralIp(lower)?.let { return listOf(it) }
            val pinned = bootstrapIpMap[lower]
            if (pinned != null) {
                val parsed = pinned.mapNotNull { DohWireCodec.parseLiteralIp(it) }
                if (parsed.isNotEmpty()) return parsed
            }
            return try {
                Dns.SYSTEM.lookup(hostname)
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    // Dedicated client with bootstrapDns + shared pool to avoid circular lookup deadlock
    private val internalClient: OkHttpClient by lazy {
        SharedPlayerHttpClient.newDnsDohClient(bootstrapDns)
    }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getMode(context: Context): DnsMode {
        init(context)
        val key = getPrefs(context).getString(KEY_DNS_MODE, DnsMode.CLOUDFLARE.key)
        return DnsMode.fromKey(key)
    }

    fun setMode(context: Context, mode: DnsMode) {
        init(context)
        getPrefs(context).edit().putString(KEY_DNS_MODE, mode.key).apply()
        clearCache()
        logDebug("DNS mode changed to: ${mode.name}")
    }

    fun getCustomUrl(context: Context): String {
        init(context)
        return getPrefs(context).getString(KEY_CUSTOM_URL, "") ?: ""
    }

    fun setCustomUrl(context: Context, url: String) {
        init(context)
        getPrefs(context).edit().putString(KEY_CUSTOM_URL, url.trim()).apply()
        clearCache()
        logDebug("Custom DoH URL changed to: $url")
    }

    /**
     * Validates and normalizes a user-supplied custom DoH endpoint URL.
     * Returns null when blank, malformed, containing whitespace, or not using https://.
     */
    fun validateCustomDohUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it.isWhitespace() }) return null
        val httpUrl = trimmed.toHttpUrlOrNull() ?: return null
        if (!httpUrl.scheme.equals("https", ignoreCase = true)) return null
        if (httpUrl.host.isBlank()) return null
        return httpUrl.toString()
    }

    fun clearCache() {
        cache.clear()
        systemFallbackHosts.clear()
        runCatching { SharedPlayerHttpClient.evictConnections() }
    }

    /**
     * Temporarily routes [hostname] through system DNS after a DoH-resolved IP fails at connect time.
     */
    fun markHostForSystemFallback(hostname: String) {
        val lower = hostname.trim().lowercase()
        if (lower.isEmpty() || isBootstrapOrIp(lower)) return
        systemFallbackHosts[lower] = System.currentTimeMillis()
        cache.keys.removeIf { it.endsWith(":$lower") }
    }

    internal fun isSystemFallbackActive(hostname: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val lower = hostname.trim().lowercase()
        val ts = systemFallbackHosts[lower] ?: return false
        if (nowMs - ts < CACHE_TTL_MS) return true
        systemFallbackHosts.remove(lower, ts)
        return false
    }

    /**
     * Singleton dynamic OkHttp Dns implementation that always honors the current user preference.
     * Falls back to system DNS only if [init] has not been called yet.
     */
    val appDns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val trimmed = hostname.trim()
            DohWireCodec.parseLiteralIp(trimmed)?.let { return listOf(it) }

            val ctx = appContext ?: return preferIpv4(Dns.SYSTEM.lookup(trimmed))
            val mode = getMode(ctx)
            if (mode == DnsMode.OFF) {
                return preferIpv4(Dns.SYSTEM.lookup(trimmed))
            }

            val lower = trimmed.lowercase()
            // Resolve bootstrap DoH hostnames via pinned IPs, never ISP system DNS
            if (bootstrapHosts.contains(lower)) {
                val pinned = preferIpv4(bootstrapDns.lookup(lower))
                if (pinned.isNotEmpty()) return pinned
                throw UnknownHostException("Unable to resolve bootstrap host $trimmed")
            }

            if (isSystemFallbackActive(lower)) {
                val sys = runCatching {
                    preferIpv4(Dns.SYSTEM.lookup(trimmed))
                        .filter {
                            !it.isLoopbackAddress &&
                                !it.isAnyLocalAddress &&
                                !it.isLinkLocalAddress &&
                                !it.isSiteLocalAddress
                        }
                }.getOrDefault(emptyList())
                if (sys.isNotEmpty()) {
                    return sys
                }
            }

            // Check in-memory cache first
            val cacheKey = "${mode.key}:$lower"
            val now = System.currentTimeMillis()
            val cached = cache[cacheKey]
            if (cached != null && now < cached.expiresAtMs) {
                return cached.addresses
            }

            // Coalesce concurrent DoH lookups for the same host to avoid duplicate requests
            val task = FutureTask(Callable<DohLookupResult> {
                val existing = cache[cacheKey]
                val currentNow = System.currentTimeMillis()
                if (existing != null && currentNow < existing.expiresAtMs) {
                    return@Callable DohLookupResult.Resolved(
                        addresses = existing.addresses,
                        ttlMs = (existing.expiresAtMs - currentNow).coerceAtLeast(MIN_CACHE_TTL_MS)
                    )
                }

                val customUrl = getCustomUrl(ctx)
                val primary = performDohLookup(mode, trimmed, customUrl, maxUrls = 2)
                when (primary) {
                    is DohLookupResult.Resolved -> {
                        val ordered = preferIpv4(primary.addresses)
                        cache[cacheKey] = CacheEntry(ordered, System.currentTimeMillis() + primary.ttlMs)
                        return@Callable DohLookupResult.Resolved(ordered, primary.ttlMs)
                    }
                    is DohLookupResult.NxDomain -> {
                        // Honor authoritative NXDOMAIN / ad-block responses without leaking to fallbacks
                        return@Callable DohLookupResult.NxDomain
                    }
                    is DohLookupResult.TransportError -> {
                        logWarn("DoH lookup failed for $trimmed using ${mode.name}: ${primary.reason}")
                    }
                }

                val backupModes = buildList {
                    if (mode != DnsMode.GOOGLE) add(DnsMode.GOOGLE)
                    if (mode != DnsMode.CLOUDFLARE) add(DnsMode.CLOUDFLARE)
                }
                for (backupMode in backupModes) {
                    when (val backup = performDohLookup(backupMode, trimmed, "", maxUrls = 1)) {
                        is DohLookupResult.Resolved -> {
                            val ordered = preferIpv4(backup.addresses)
                            cache[cacheKey] = CacheEntry(ordered, System.currentTimeMillis() + backup.ttlMs)
                            return@Callable DohLookupResult.Resolved(ordered, backup.ttlMs)
                        }
                        is DohLookupResult.NxDomain -> {
                            return@Callable DohLookupResult.NxDomain
                        }
                        is DohLookupResult.TransportError -> {
                            logWarn("Backup DoH lookup failed for $trimmed using ${backupMode.name}: ${backup.reason}")
                        }
                    }
                }
                primary
            })

            val inFlight = inFlightLookups.putIfAbsent(cacheKey, task) ?: task
            if (inFlight === task) {
                try {
                    task.run()
                } finally {
                    inFlightLookups.remove(cacheKey, task)
                }
            }

            val result = try {
                inFlight.get()
            } catch (e: Exception) {
                DohLookupResult.TransportError(e.message ?: "Lookup interrupted")
            }

            return when (result) {
                is DohLookupResult.Resolved -> preferIpv4(result.addresses)
                is DohLookupResult.NxDomain -> throw UnknownHostException("Domain not resolved by ${mode.title}: $trimmed")
                is DohLookupResult.TransportError -> preferIpv4(Dns.SYSTEM.lookup(trimmed))
            }
        }
    }

    /**
     * Initializes [appContext] and returns the shared dynamic DoH [Dns] instance.
     */
    fun getDns(context: Context): Dns {
        init(context)
        return appDns
    }

    internal fun preferIpv4(addresses: List<InetAddress>): List<InetAddress> {
        if (addresses.size <= 1) return addresses
        val (ipv4, other) = addresses.partition { it is Inet4Address }
        return if (ipv4.isEmpty()) addresses else ipv4 + other
    }

    private fun isBootstrapOrIp(hostname: String): Boolean {
        val lower = hostname.trim().lowercase()
        if (bootstrapHosts.contains(lower)) return true
        return DohWireCodec.parseLiteralIp(lower) != null
    }

    private fun performDohLookup(
        mode: DnsMode,
        hostname: String,
        customUrl: String,
        maxUrls: Int = 3
    ): DohLookupResult {
        val candidateUrls: List<String> = when (mode) {
            DnsMode.CLOUDFLARE -> listOf(
                "https://1.1.1.1/dns-query",
                "https://cloudflare-dns.com/dns-query",
                "https://1.0.0.1/dns-query"
            )
            DnsMode.GOOGLE -> listOf(
                "https://8.8.8.8/dns-query",
                "https://dns.google/dns-query",
                "https://8.8.4.4/dns-query"
            )
            DnsMode.ADGUARD -> listOf(
                "https://dns.adguard-dns.com/dns-query",
                "https://94.140.14.14/dns-query"
            )
            DnsMode.CUSTOM -> {
                val validated = validateCustomDohUrl(customUrl)
                    ?: return DohLookupResult.TransportError("Invalid custom DoH URL")
                listOf(validated)
            }
            DnsMode.OFF -> return DohLookupResult.TransportError("DoH is disabled")
        }

        var lastError = DohLookupResult.TransportError("No DoH candidates available")

        for (endpointUrl in candidateUrls.take(maxUrls)) {
            val isJsonPath = endpointUrl.substringBefore('?').lowercase().endsWith("/resolve")
            val result = if (isJsonPath) {
                when (val jsonRes = queryJsonDoh(endpointUrl, hostname)) {
                    is DohLookupResult.Resolved, is DohLookupResult.NxDomain -> jsonRes
                    is DohLookupResult.TransportError -> {
                        when (val wireRes = queryWireDoh(endpointUrl, hostname).first) {
                            is DohLookupResult.Resolved, is DohLookupResult.NxDomain -> wireRes
                            is DohLookupResult.TransportError -> jsonRes
                        }
                    }
                }
            } else {
                val (wireRes, shouldFallbackToJson) = queryWireDoh(endpointUrl, hostname)
                when {
                    wireRes is DohLookupResult.Resolved || wireRes is DohLookupResult.NxDomain -> wireRes
                    shouldFallbackToJson -> {
                        when (val jsonRes = queryJsonDoh(endpointUrl, hostname)) {
                            is DohLookupResult.Resolved, is DohLookupResult.NxDomain -> jsonRes
                            is DohLookupResult.TransportError -> wireRes
                        }
                    }
                    else -> wireRes
                }
            }

            when (result) {
                is DohLookupResult.Resolved, is DohLookupResult.NxDomain -> return result
                is DohLookupResult.TransportError -> lastError = result
            }
        }

        return lastError
    }

    /**
     * Executes an RFC 8484 binary POST query (`application/dns-message`).
     * Returns Pair(result, shouldTryJsonFallback).
     */
    private fun queryWireDoh(endpointUrl: String, hostname: String): Pair<DohLookupResult, Boolean> {
        val (aResult, fallbackToJson) = executeSingleWireQuery(endpointUrl, hostname, DohWireCodec.TYPE_A)
        when (aResult) {
            is DohLookupResult.Resolved -> return aResult to false
            is DohLookupResult.NxDomain -> return aResult to false
            is DohLookupResult.TransportError -> {
                if (fallbackToJson) return aResult to true
                // Only proceed to AAAA when A returned NOERROR with empty answers
                if (aResult.reason != "NOERROR_EMPTY") return aResult to false
            }
        }

        val (aaaaResult, _) = executeSingleWireQuery(endpointUrl, hostname, DohWireCodec.TYPE_AAAA)
        return when (aaaaResult) {
            is DohLookupResult.Resolved -> aaaaResult to false
            is DohLookupResult.NxDomain -> aaaaResult to false
            is DohLookupResult.TransportError -> {
                if (aaaaResult.reason == "NOERROR_EMPTY") {
                    DohLookupResult.NxDomain to false
                } else {
                    aaaaResult to false
                }
            }
        }
    }

    private fun executeSingleWireQuery(
        endpointUrl: String,
        hostname: String,
        qtype: Int
    ): Pair<DohLookupResult, Boolean> {
        val wireQuery = DohWireCodec.encodeQuery(hostname, qtype)
            ?: return DohLookupResult.NxDomain to false
        val request = Request.Builder()
            .url(endpointUrl)
            .post(wireQuery.toRequestBody(DNS_MESSAGE_MEDIA_TYPE))
            .header("Accept", "application/dns-message")
            .header("User-Agent", USER_AGENT)
            .build()

        return try {
            internalClient.newCall(request).execute().use { response ->
                val code = response.code
                if (!response.isSuccessful) {
                    val tryJson = code == 400 || code == 405 || code == 415 || code == 501
                    logWarn("Wire DoH HTTP $code from $endpointUrl")
                    return@use DohLookupResult.TransportError("HTTP $code") to tryJson
                }
                val bytes = response.body.bytes()
                val decoded = DohWireCodec.decodeResponse(bytes)
                if (decoded == null) {
                    logWarn("Wire DoH invalid DNS message from $endpointUrl")
                    return@use DohLookupResult.TransportError("Invalid DNS wire response") to true
                }
                if (decoded.rcode == DohWireCodec.RCODE_NXDOMAIN) {
                    return@use DohLookupResult.NxDomain to false
                }
                if (decoded.rcode != DohWireCodec.RCODE_NOERROR) {
                    return@use DohLookupResult.TransportError("DNS rcode ${decoded.rcode}") to false
                }
                if (decoded.addresses.isEmpty()) {
                    return@use DohLookupResult.TransportError("NOERROR_EMPTY") to false
                }
                val nonZero = decoded.addresses.filter { !it.isAnyLocalAddress }
                if (nonZero.isEmpty()) {
                    // Explicit 0.0.0.0 / :: sinkhole response (e.g., AdGuard/NextDNS blocking)
                    return@use DohLookupResult.NxDomain to false
                }
                val ttlMs = (decoded.minTtlSeconds * 1000L).coerceIn(MIN_CACHE_TTL_MS, CACHE_TTL_MS)
                DohLookupResult.Resolved(nonZero, ttlMs) to false
            }
        } catch (e: Exception) {
            logWarn("Wire DoH request failed ($endpointUrl): ${e.message}")
            DohLookupResult.TransportError(e.message ?: "Wire DoH error") to false
        }
    }

    private fun queryJsonDoh(endpointUrl: String, hostname: String): DohLookupResult {
        val aResult = executeSingleJsonQuery(endpointUrl, hostname, "A")
        when (aResult) {
            is DohLookupResult.Resolved -> return aResult
            is DohLookupResult.NxDomain -> return aResult
            is DohLookupResult.TransportError -> {
                if (aResult.reason != "NOERROR_EMPTY") return aResult
            }
        }
        val aaaaResult = executeSingleJsonQuery(endpointUrl, hostname, "AAAA")
        return when (aaaaResult) {
            is DohLookupResult.Resolved -> aaaaResult
            is DohLookupResult.NxDomain -> aaaaResult
            is DohLookupResult.TransportError -> {
                if (aaaaResult.reason == "NOERROR_EMPTY") DohLookupResult.NxDomain else aaaaResult
            }
        }
    }

    private fun executeSingleJsonQuery(
        endpointUrl: String,
        hostname: String,
        recordType: String
    ): DohLookupResult {
        val encodedHost = URLEncoder.encode(hostname, "UTF-8")
        val delimiter = if (endpointUrl.contains('?')) "&" else "?"
        val queryUrl = "${endpointUrl}${delimiter}name=${encodedHost}&type=${recordType}"

        val request = Request.Builder()
            .url(queryUrl)
            .header("Accept", "application/dns-json")
            .header("User-Agent", USER_AGENT)
            .build()

        return try {
            internalClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    logWarn("JSON DoH HTTP ${response.code} from $queryUrl")
                    return@use DohLookupResult.TransportError("HTTP ${response.code}")
                }
                val body = response.body.string()
                val json = JSONObject(body)
                val status = json.optInt("Status", 0)
                if (status == DohWireCodec.RCODE_NXDOMAIN) {
                    return@use DohLookupResult.NxDomain
                }
                if (status != DohWireCodec.RCODE_NOERROR) {
                    return@use DohLookupResult.TransportError("DNS JSON status $status")
                }

                val addresses = mutableListOf<InetAddress>()
                var minTtlSeconds = Long.MAX_VALUE
                val answer = json.optJSONArray("Answer")
                if (answer != null) {
                    for (i in 0 until answer.length()) {
                        val obj = answer.optJSONObject(i) ?: continue
                        val type = obj.optInt("type", 0)
                        if (type == DohWireCodec.TYPE_A || type == DohWireCodec.TYPE_AAAA) {
                            val data = obj.optString("data", "").trim()
                            val parsed = DohWireCodec.parseLiteralIp(data)
                            if (parsed != null) {
                                addresses.add(parsed)
                                val ttl = obj.optLong("TTL", 0L)
                                if (ttl > 0L && ttl < minTtlSeconds) {
                                    minTtlSeconds = ttl
                                }
                            }
                        }
                    }
                }
                if (addresses.isEmpty()) {
                    return@use DohLookupResult.TransportError("NOERROR_EMPTY")
                }
                val nonZero = addresses.filter { !it.isAnyLocalAddress }
                if (nonZero.isEmpty()) {
                    return@use DohLookupResult.NxDomain
                }
                val ttlMs = if (minTtlSeconds != Long.MAX_VALUE) {
                    (minTtlSeconds * 1000L).coerceIn(MIN_CACHE_TTL_MS, CACHE_TTL_MS)
                } else {
                    CACHE_TTL_MS
                }
                DohLookupResult.Resolved(nonZero, ttlMs)
            }
        } catch (e: Exception) {
            logWarn("JSON DoH request failed ($queryUrl): ${e.message}")
            DohLookupResult.TransportError(e.message ?: "JSON DoH error")
        }
    }

    /**
     * Tests connectivity and measures latency of a specific DoH resolver mode.
     * Returns Pair(success: Boolean, latencyMs: Long).
     * If customUrl is required but invalid, returns Pair(false, -1L).
     */
    suspend fun testDns(mode: DnsMode, customUrl: String? = null): Pair<Boolean, Long> = withContext(Dispatchers.IO) {
        if (mode == DnsMode.OFF) {
            val start = System.currentTimeMillis()
            return@withContext try {
                val addresses = Dns.SYSTEM.lookup("google.com")
                Pair(addresses.isNotEmpty(), System.currentTimeMillis() - start)
            } catch (_: Exception) {
                Pair(false, 0L)
            }
        }

        val validatedCustomUrl = if (mode == DnsMode.CUSTOM) {
            validateCustomDohUrl(customUrl.orEmpty()) ?: return@withContext Pair(false, -1L)
        } else {
            ""
        }

        val start = System.currentTimeMillis()
        try {
            var result = performDohLookup(mode, "google.com", validatedCustomUrl)
            if (result !is DohLookupResult.Resolved) {
                result = performDohLookup(mode, "cloudflare.com", validatedCustomUrl)
            }
            val elapsed = System.currentTimeMillis() - start
            if (result is DohLookupResult.Resolved && result.addresses.isNotEmpty()) {
                Pair(true, elapsed)
            } else {
                Pair(false, 0L)
            }
        } catch (e: Exception) {
            logWarn("DNS test failed for ${mode.name}: ${e.message}")
            Pair(false, 0L)
        }
    }

    private fun logDebug(msg: String) {
        runCatching { Log.d(TAG, msg) }
    }

    private fun logWarn(msg: String) {
        runCatching { Log.w(TAG, msg) }
    }
}
