package com.samyak.iptvminepro.update

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.samyak.iptvminepro.network.DnsMode
import java.net.URI

sealed interface PrivateDnsTarget {
    data object Opportunistic : PrivateDnsTarget
    data class Hostname(val host: String) : PrivateDnsTarget
}

data class SystemPrivateDnsState(
    val isSupported: Boolean,
    val mode: String,
    val specifier: String
) {
    val summary: String
        get() = ShizukuSystemTools.formatPrivateDnsSummary(isSupported, mode, specifier)
}

object ShizukuSystemTools {
    private val HOSTNAME_REGEX =
        Regex("^[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(\\.[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)+$")
    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
    private val SENSITIVE_HEADER_REGEX = Regex(
        "(?i)(?:(authorization|cookie|set-cookie)\\s*[:=]\\s*[^\\r\\n]+|(token|password|passwd|secret|api[_-]?key|auth)\\s*[:=]\\s*[^\\s&;,\"'}]+)"
    )

    internal fun resolvePrivateDnsTarget(mode: DnsMode, customUrl: String): PrivateDnsTarget? {
        return when (mode) {
            DnsMode.CLOUDFLARE -> PrivateDnsTarget.Hostname("one.one.one.one")
            DnsMode.GOOGLE -> PrivateDnsTarget.Hostname("dns.google")
            DnsMode.ADGUARD -> PrivateDnsTarget.Hostname("dns.adguard-dns.com")
            DnsMode.OFF -> PrivateDnsTarget.Opportunistic
            DnsMode.CUSTOM -> {
                val host = extractValidHostname(customUrl) ?: return null
                PrivateDnsTarget.Hostname(host)
            }
        }
    }

    internal fun extractValidHostname(rawUrlOrHost: String): String? {
        val trimmed = rawUrlOrHost.trim()
        if (trimmed.isEmpty()) return null
        val candidate = if (trimmed.contains("://")) {
            runCatching { URI(trimmed).host }.getOrNull().orEmpty()
        } else {
            trimmed.substringBefore('/').substringBefore(':')
        }.trim().lowercase()

        if (candidate.isEmpty() || candidate.length > 253) return null
        if (IPV4_REGEX.matches(candidate) || candidate.contains(':')) return null
        return candidate.takeIf { HOSTNAME_REGEX.matches(it) }
    }

    internal fun formatPrivateDnsSummary(
        isSupported: Boolean,
        mode: String?,
        specifier: String?
    ): String {
        if (!isSupported) return "Requires Android 9+"
        return when (mode?.lowercase()) {
            "hostname" -> specifier?.takeIf { it.isNotBlank() } ?: "Custom Hostname"
            "off" -> "Disabled"
            "opportunistic", "", null -> "Automatic (Default)"
            else -> mode
        }
    }

    fun getSystemPrivateDnsState(context: Context): SystemPrivateDnsState {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return SystemPrivateDnsState(isSupported = false, mode = "", specifier = "")
        }
        val mode = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_mode").orEmpty()
        }.getOrDefault("")
        val specifier = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_specifier").orEmpty()
        }.getOrDefault("")
        return SystemPrivateDnsState(isSupported = true, mode = mode, specifier = specifier)
    }

    suspend fun applySystemPrivateDns(
        mode: DnsMode,
        customUrl: String
    ): Result<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return Result.failure(UnsupportedOperationException("Private DNS requires Android 9+"))
        }
        val target = resolvePrivateDnsTarget(mode, customUrl)
            ?: return Result.failure(
                IllegalArgumentException("Enter a valid DoH domain hostname (for example, dns.quad9.net)")
            )

        return when (target) {
            is PrivateDnsTarget.Hostname -> {
                val modeRes = ShizukuShellHelper.runCommand(
                    arrayOf("settings", "put", "global", "private_dns_mode", "hostname")
                )
                val modeOut = modeRes.getOrElse { return Result.failure(it) }
                if (modeOut.exitCode != 0) {
                    return Result.failure(
                        IllegalStateException(modeOut.combinedOutput.ifEmpty { "Failed to set private_dns_mode" })
                    )
                }
                val specRes = ShizukuShellHelper.runCommand(
                    arrayOf("settings", "put", "global", "private_dns_specifier", target.host)
                )
                val specOut = specRes.getOrElse { return Result.failure(it) }
                if (specOut.exitCode != 0) {
                    return Result.failure(
                        IllegalStateException(specOut.combinedOutput.ifEmpty { "Failed to set private_dns_specifier" })
                    )
                }
                Result.success(target.host)
            }

            PrivateDnsTarget.Opportunistic -> {
                val modeRes = ShizukuShellHelper.runCommand(
                    arrayOf("settings", "put", "global", "private_dns_mode", "opportunistic")
                )
                val modeOut = modeRes.getOrElse { return Result.failure(it) }
                if (modeOut.exitCode != 0) {
                    return Result.failure(
                        IllegalStateException(modeOut.combinedOutput.ifEmpty { "Failed to reset private_dns_mode" })
                    )
                }
                ShizukuShellHelper.runCommand(
                    arrayOf("settings", "delete", "global", "private_dns_specifier")
                )
                Result.success("Automatic")
            }
        }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
    }

    suspend fun setBatteryOptimizationExempt(
        context: Context,
        exempt: Boolean
    ): Result<Boolean> {
        val pkg = context.packageName
        val op = if (exempt) "+$pkg" else "-$pkg"
        val idleRes = ShizukuShellHelper.runCommand(
            arrayOf("cmd", "deviceidle", "whitelist", op)
        )
        val idleOut = idleRes.getOrElse { return Result.failure(it) }
        if (idleOut.exitCode != 0) {
            return Result.failure(
                IllegalStateException(idleOut.combinedOutput.ifEmpty { "deviceidle whitelist failed" })
            )
        }

        val appOpsMode = if (exempt) "allow" else "default"
        ShizukuShellHelper.runCommand(
            arrayOf("cmd", "appops", "set", pkg, "RUN_ANY_IN_BACKGROUND", appOpsMode)
        )
        return Result.success(exempt)
    }

    internal fun sanitizeLogcatOutput(raw: String, maxChars: Int = 3500): String {
        val scrubbed = raw.lineSequence()
            .map { line ->
                SENSITIVE_HEADER_REGEX.replace(line) { match ->
                    val key = match.groupValues[1].ifEmpty { match.groupValues[2] }
                    "$key=[REDACTED]"
                }
            }
            .joinToString("\n")
            .trim()
        if (scrubbed.length <= maxChars) return scrubbed
        return "...\n" + scrubbed.takeLast(maxChars)
    }

    suspend fun captureRecentPlaybackLogs(): Result<String> {
        val res = ShizukuShellHelper.runCommand(
            arrayOf("logcat", "-d", "-t", "60", "-v", "time")
        )
        val output = res.getOrElse { return Result.failure(it) }
        if (output.exitCode != 0) {
            return Result.failure(
                IllegalStateException(output.combinedOutput.ifEmpty { "logcat exited with ${output.exitCode}" })
            )
        }
        val cleaned = sanitizeLogcatOutput(output.stdout)
        return if (cleaned.isEmpty()) {
            Result.failure(IllegalStateException("No recent logcat lines captured"))
        } else {
            Result.success(cleaned)
        }
    }
}
