package com.samyak.iptvminepro.model

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast

enum class BugReportCategory(val label: String) {
    VIDEO_PLAYBACK("Video Playback Issues"),
    STREAM_LOADING("Stream Loading Errors"),
    EXTENSION_FAILURE("Extension Failure"),
    UI_GLITCH("UI/Layout Glitch"),
    APP_CRASH("App Crash/Freezing"),
    OTHER("Other")
}

data class BugReport(
    val category: String,
    val title: String,
    val description: String,
    val imageUri: Uri? = null
)

object BugReportSender {
    const val FEEDBACK_EMAIL = "samyak24033@gmail.com"

    fun send(context: Context, report: BugReport) {
        val appVersion = try {
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            packageInfo.versionName ?: "Unknown"
        } catch (_: Exception) {
            "Unknown"
        }

        val subject = "[${report.category}] ${report.title}"
        val body = buildString {
            appendLine("Category: ${report.category}")
            appendLine("Title: ${report.title}")
            appendLine()
            appendLine("Description:")
            appendLine(report.description)
            appendLine()
            appendLine("---")
            appendLine("App Version: $appVersion")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})")
        }

        val imageUri = report.imageUri
        val candidates = if (imageUri != null) {
            val sendWithSelector = Intent(Intent.ACTION_SEND).apply {
                type = context.contentResolver.getType(imageUri) ?: "image/*"
                putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                putExtra(Intent.EXTRA_STREAM, imageUri)
                clipData = ClipData.newRawUri(null, imageUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                selector = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            }
            val chooserFallback = Intent.createChooser(
                Intent(sendWithSelector).apply { selector = null },
                "Send feedback via"
            )
            listOf(sendWithSelector, chooserFallback)
        } else {
            val sendToIntent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:")
                putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            val mailtoUri = Uri.parse(
                "mailto:$FEEDBACK_EMAIL?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}"
            )
            val viewFallback = Intent(Intent.ACTION_VIEW, mailtoUri)
            val rfc822Fallback = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "message/rfc822"
                    putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL))
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    putExtra(Intent.EXTRA_TEXT, body)
                },
                "Send feedback via"
            )
            listOf(sendToIntent, viewFallback, rfc822Fallback)
        }

        for (intent in candidates) {
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Try next fallback intent
            }
        }

        Toast.makeText(
            context,
            "No email app found. Please send feedback to $FEEDBACK_EMAIL",
            Toast.LENGTH_LONG
        ).show()
    }
}
