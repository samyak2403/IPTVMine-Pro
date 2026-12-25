package com.samyak.iptvminepro.update

import android.content.Context
import android.os.PowerManager

object ShizukuSystemTools {
    private val SENSITIVE_HEADER_REGEX = Regex(
        "(?i)(?:(authorization|cookie|set-cookie)\\s*[:=]\\s*[^\\r\\n]+|(token|password|passwd|secret|api[_-]?key|auth)\\s*[:=]\\s*[^\\s&;,\"'}]+)"
    )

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
