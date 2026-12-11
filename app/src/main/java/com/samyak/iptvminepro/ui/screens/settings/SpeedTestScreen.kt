package com.samyak.iptvminepro.ui.screens.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.network.DnsPreferenceManager
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink

private const val CLOUDFLARE_PING_URL = "https://speed.cloudflare.com/__down?bytes=0"
private const val CLOUDFLARE_DOWN_URL = "https://speed.cloudflare.com/__down?bytes=15000000"
private const val CLOUDFLARE_UP_URL = "https://speed.cloudflare.com/__up"
private const val SPEED_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
private const val MAX_GAUGE_MBPS = 150f

private fun speedRequest(url: String): Request.Builder =
    Request.Builder()
        .url(url)
        .header("User-Agent", SPEED_USER_AGENT)
        .header("Referer", "https://speed.cloudflare.com/")
        .header("Origin", "https://speed.cloudflare.com")
        .header("Cache-Control", "no-store")

enum class SpeedTestPhase {
    IDLE,
    PING,
    DOWNLOAD,
    UPLOAD,
    FINISHED,
    ERROR
}

internal fun calculateMbps(bytes: Long, durationMs: Long): Float {
    if (bytes <= 0L || durationMs <= 0L) return 0f
    return ((bytes * 8.0) / (durationMs / 1000.0) / 1_000_000.0).toFloat()
}

internal fun calculateJitterMs(samples: List<Long>): Long {
    if (samples.size < 2) return 0L
    var deltaSum = 0L
    for (i in 1 until samples.size) {
        deltaSum += abs(samples[i] - samples[i - 1])
    }
    return deltaSum / (samples.size - 1)
}

internal fun evaluateStreamingReadiness(downloadMbps: Float?, pingMs: Long?): String {
    val dl = downloadMbps ?: return ""
    return when {
        dl >= 25f && (pingMs == null || pingMs <= 120L) -> "4K UHD IPTV & HDR Streaming Ready"
        dl >= 10f -> "Full HD (1080p) Streaming Ready"
        dl >= 4f -> "HD (720p) Streaming Ready"
        else -> "Low Bandwidth · Best at SD / Adaptive"
    }
}

@Composable
fun SpeedTestScreen() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val isDark = isBlackTheme || isDarkTheme

    val pageBackground = when {
        isBlackTheme -> Color.Black
        isDarkTheme -> Color(0xFF0E0E10)
        else -> Color(0xFFF5F6F8)
    }
    val cardColor = when {
        isBlackTheme -> Color(0xFF111114)
        isDarkTheme -> MaterialTheme.colorScheme.surface
        else -> Color.White
    }
    val borderColor = when {
        isBlackTheme -> Color.White.copy(alpha = 0.08f)
        isDarkTheme -> Color.White.copy(alpha = 0.09f)
        else -> Color(0xFFE2E8F0)
    }

    val activeDnsMode = remember { DnsPreferenceManager.getMode(context) }

    var phase by remember { mutableStateOf(SpeedTestPhase.IDLE) }
    var liveSpeedMbps by remember { mutableFloatStateOf(0f) }
    var pingMs by remember { mutableStateOf<Long?>(null) }
    var jitterMs by remember { mutableStateOf<Long?>(null) }
    var downloadMbps by remember { mutableStateOf<Float?>(null) }
    var uploadMbps by remember { mutableStateOf<Float?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    val chartSamples = remember { mutableStateListOf<Float>() }
    val downloadChartSamples = remember { mutableStateListOf<Float>() }

    DisposableEffect(Unit) {
        onDispose {
            activeJob?.cancel()
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val emerald = Color(0xFF1B8A5A)
    val violet = Color(0xFF8B5CF6)
    val sky = Color(0xFF0EA5E9)

    val phaseAccent by animateColorAsState(
        targetValue = when (phase) {
            SpeedTestPhase.IDLE -> primaryColor
            SpeedTestPhase.PING -> sky
            SpeedTestPhase.DOWNLOAD -> primaryColor
            SpeedTestPhase.UPLOAD -> violet
            SpeedTestPhase.FINISHED -> emerald
            SpeedTestPhase.ERROR -> MaterialTheme.colorScheme.error
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "phaseAccent"
    )

    val gaugeProgress by animateFloatAsState(
        targetValue = (liveSpeedMbps / MAX_GAUGE_MBPS).coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "gaugeProgress"
    )

    fun startSpeedTest() {
        activeJob?.cancel()
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        errorMessage = null
        pingMs = null
        jitterMs = null
        downloadMbps = null
        uploadMbps = null
        liveSpeedMbps = 0f
        chartSamples.clear()
        downloadChartSamples.clear()

        activeJob = scope.launch {
            val client = OkHttpClient.Builder()
                .dns(DnsPreferenceManager.getDns(context))
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .build()

            try {
                // 1. Latency & Jitter (warm up TLS/connection first, then measure 4 probes)
                phase = SpeedTestPhase.PING
                val rtts = mutableListOf<Long>()
                withContext(Dispatchers.IO) {
                    runCatching {
                        client.newCall(speedRequest(CLOUDFLARE_PING_URL).build()).execute().use {
                            it.body.bytes()
                        }
                    }
                    repeat(4) {
                        if (!isActive) return@withContext
                        val startNs = System.nanoTime()
                        client.newCall(speedRequest(CLOUDFLARE_PING_URL).build()).execute().use { resp ->
                            if (!resp.isSuccessful) error("Ping check failed (HTTP ${resp.code})")
                            resp.body.bytes()
                        }
                        val rttMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                        rtts.add(rttMs)
                        val median = rtts.sorted()[rtts.size / 2]
                        val jitter = calculateJitterMs(rtts)
                        withContext(Dispatchers.Main) {
                            pingMs = median
                            jitterMs = jitter
                        }
                    }
                }

                // 2. Download throughput (up to ~5s)
                phase = SpeedTestPhase.DOWNLOAD
                chartSamples.clear()
                val dlAvg = withContext(Dispatchers.IO) {
                    val call = client.newCall(speedRequest(CLOUDFLARE_DOWN_URL).build())
                    var totalBytes = 0L
                    val startMs = System.currentTimeMillis()
                    var lastSampleMs = startMs
                    var bytesSinceSample = 0L

                    call.execute().use { resp ->
                        if (!resp.isSuccessful) error("Download test failed (HTTP ${resp.code})")
                        val stream = resp.body.byteStream()
                        val buf = ByteArray(32 * 1024)
                        while (isActive) {
                            val now = System.currentTimeMillis()
                            if (now - startMs >= 5_000L) break
                            val read = stream.read(buf)
                            if (read == -1) break
                            totalBytes += read
                            bytesSinceSample += read
                            val delta = now - lastSampleMs
                            if (delta >= 120L) {
                                val instantMbps = calculateMbps(bytesSinceSample, delta)
                                lastSampleMs = now
                                bytesSinceSample = 0L
                                withContext(Dispatchers.Main) {
                                    liveSpeedMbps = instantMbps
                                    if (chartSamples.size < 45) {
                                        chartSamples.add(instantMbps)
                                        downloadChartSamples.add(instantMbps)
                                    }
                                }
                            }
                        }
                    }
                    calculateMbps(totalBytes, (System.currentTimeMillis() - startMs).coerceAtLeast(1L))
                }
                downloadMbps = dlAvg
                liveSpeedMbps = dlAvg

                // 3. Upload throughput (~3.5 MB payload)
                phase = SpeedTestPhase.UPLOAD
                liveSpeedMbps = 0f
                chartSamples.clear()
                val ulAvg = withContext(Dispatchers.IO) {
                    val totalUploadBytes = 3 * 1024 * 1024L
                    val chunk = ByteArray(32 * 1024)
                    val uploadStartMs = System.currentTimeMillis()
                    var sentTotal = 0L
                    var lastSampleMs = uploadStartMs
                    var sentSinceSample = 0L

                    val body = object : RequestBody() {
                        override fun contentType() = "application/octet-stream".toMediaType()
                        override fun contentLength(): Long = totalUploadBytes
                        override fun writeTo(sink: BufferedSink) {
                            while (sentTotal < totalUploadBytes && isActive) {
                                val remaining = (totalUploadBytes - sentTotal).toInt()
                                val toWrite = minOf(chunk.size, remaining)
                                sink.write(chunk, 0, toWrite)
                                sentTotal += toWrite
                                sentSinceSample += toWrite
                                val now = System.currentTimeMillis()
                                val delta = now - lastSampleMs
                                if (delta >= 120L) {
                                    val instantMbps = calculateMbps(sentSinceSample, delta)
                                    lastSampleMs = now
                                    sentSinceSample = 0L
                                    // Post lightweight UI sample safely without blocking sink
                                    scope.launch(Dispatchers.Main) {
                                        if (phase == SpeedTestPhase.UPLOAD) {
                                            liveSpeedMbps = instantMbps
                                            if (chartSamples.size < 45) {
                                                chartSamples.add(instantMbps)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val req = speedRequest(CLOUDFLARE_UP_URL)
                        .post(body)
                        .build()

                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("Upload test failed (HTTP ${resp.code})")
                    }
                    calculateMbps(
                        sentTotal,
                        (System.currentTimeMillis() - uploadStartMs).coerceAtLeast(1L)
                    )
                }
                uploadMbps = ulAvg
                liveSpeedMbps = dlAvg
                // Show Download stability curve matching the summary readout
                if (downloadChartSamples.size >= 2) {
                    chartSamples.clear()
                    chartSamples.addAll(downloadChartSamples)
                }
                phase = SpeedTestPhase.FINISHED
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            } catch (_: CancellationException) {
                phase = SpeedTestPhase.IDLE
                liveSpeedMbps = 0f
            } catch (t: Throwable) {
                errorMessage = t.message ?: "Network speed test failed"
                phase = SpeedTestPhase.ERROR
            }
        }
    }

    fun stopSpeedTest() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        activeJob?.cancel()
        activeJob = null
        phase = SpeedTestPhase.IDLE
        liveSpeedMbps = 0f
    }

    val isRunning = phase == SpeedTestPhase.PING ||
        phase == SpeedTestPhase.DOWNLOAD ||
        phase == SpeedTestPhase.UPLOAD

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBackground)
            .verticalScroll(scrollState)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Unified Speedometer & Stability Hero Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
            shape = RoundedCornerShape(20.dp),
            color = cardColor,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = if (isDark) 0.dp else 1.5.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header: Active DNS + Live Phase Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "DNS: ${activeDnsMode.title}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    PhaseBadgePill(phase = phase, accent = phaseAccent)
                }

                // Arc Speedometer Gauge
                Box(
                    modifier = Modifier
                        .size(216.dp)
                        .padding(top = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val trackColor = borderColor
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = 14.dp.toPx()
                        val inset = strokePx / 2f
                        val arcSize = Size(size.width - strokePx, size.height - strokePx)
                        val startAngle = 145f
                        val maxSweep = 250f

                        drawArc(
                            color = trackColor,
                            startAngle = startAngle,
                            sweepAngle = maxSweep,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )

                        if (gaugeProgress > 0f) {
                            drawArc(
                                color = phaseAccent,
                                startAngle = startAngle,
                                sweepAngle = maxSweep * gaugeProgress,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(top = 12.dp)
                    ) {
                        val displayedMbps = when {
                            phase == SpeedTestPhase.FINISHED && downloadMbps != null ->
                                String.format(Locale.US, "%.1f", downloadMbps)
                            phase == SpeedTestPhase.IDLE && downloadMbps == null -> "0.0"
                            else -> String.format(Locale.US, "%.1f", liveSpeedMbps)
                        }
                        Text(
                            text = displayedMbps,
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1).sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = "Mbps",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Real-time Stability Sparkline during active download/upload
                if (chartSamples.size >= 2) {
                    SpeedSparkline(
                        samples = chartSamples,
                        lineColor = phaseAccent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                    )
                }

                // Inline Result / Error Banner
                AnimatedContent(
                    targetState = Triple(phase, errorMessage, evaluateStreamingReadiness(downloadMbps, pingMs)),
                    transitionSpec = {
                        fadeIn(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) togetherWith fadeOut(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    },
                    label = "speedStatusBanner"
                ) { (currentPhase, err, readiness) ->
                    when {
                        currentPhase == SpeedTestPhase.FINISHED && readiness.isNotEmpty() -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = emerald.copy(alpha = 0.09f),
                                border = BorderStroke(0.5.dp, emerald.copy(alpha = 0.25f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = emerald,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = readiness,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = emerald
                                    )
                                }
                            }
                        }
                        currentPhase == SpeedTestPhase.ERROR && err != null -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                                border = BorderStroke(
                                    0.5.dp,
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.25f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = err,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                        else -> Box(Modifier.fillMaxWidth())
                    }
                }

                // Tactile Spring Start / Stop Button
                TactileSpeedButton(
                    onClick = { if (isRunning) stopSpeedTest() else startSpeedTest() },
                    containerColor = if (isRunning) MaterialTheme.colorScheme.surfaceVariant else primaryColor,
                    contentColor = if (isRunning) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(
                        imageVector = when {
                            isRunning -> Icons.Rounded.Stop
                            phase == SpeedTestPhase.FINISHED -> Icons.Rounded.Refresh
                            else -> Icons.Rounded.PlayArrow
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            isRunning -> "Stop Speed Test"
                            phase == SpeedTestPhase.FINISHED -> "Run Test Again"
                            else -> "Start Speed Test"
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Inset Grouped Telemetry Metrics Card
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "CONNECTION METRICS",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = cardColor,
                border = BorderStroke(1.dp, borderColor),
                shadowElevation = if (isDark) 0.dp else 1.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SpeedMetricRow(
                        icon = Icons.Rounded.ArrowDownward,
                        iconTint = primaryColor,
                        label = "Download Speed",
                        value = downloadMbps?.let { String.format(Locale.US, "%.1f Mbps", it) }
                            ?: if (phase == SpeedTestPhase.DOWNLOAD) {
                                String.format(Locale.US, "%.1f Mbps", liveSpeedMbps)
                            } else "—"
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 56.dp),
                        thickness = 0.5.dp,
                        color = borderColor
                    )
                    SpeedMetricRow(
                        icon = Icons.Rounded.ArrowUpward,
                        iconTint = violet,
                        label = "Upload Speed",
                        value = uploadMbps?.let { String.format(Locale.US, "%.1f Mbps", it) }
                            ?: if (phase == SpeedTestPhase.UPLOAD) {
                                String.format(Locale.US, "%.1f Mbps", liveSpeedMbps)
                            } else "—"
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 56.dp),
                        thickness = 0.5.dp,
                        color = borderColor
                    )
                    SpeedMetricRow(
                        icon = Icons.Rounded.NetworkPing,
                        iconTint = sky,
                        label = "Ping / Jitter",
                        value = when {
                            pingMs != null && jitterMs != null -> "${pingMs} ms / ${jitterMs} ms"
                            pingMs != null -> "${pingMs} ms"
                            else -> "—"
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PhaseBadgePill(phase: SpeedTestPhase, accent: Color) {
    val label = when (phase) {
        SpeedTestPhase.IDLE -> "Ready"
        SpeedTestPhase.PING -> "Latency"
        SpeedTestPhase.DOWNLOAD -> "Downloading"
        SpeedTestPhase.UPLOAD -> "Uploading"
        SpeedTestPhase.FINISHED -> "Complete"
        SpeedTestPhase.ERROR -> "Failed"
    }
    Surface(
        shape = RoundedCornerShape(100.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(0.5.dp, accent.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent
            )
        }
    }
}

@Composable
private fun SpeedSparkline(
    samples: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (samples.size < 2) return@Canvas
        val maxVal = (samples.maxOrNull() ?: 10f).coerceAtLeast(10f)
        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()

        samples.forEachIndexed { index, value ->
            val x = index * stepX
            val y = size.height - ((value / maxVal).coerceIn(0f, 1f) * (size.height - 6.dp.toPx())) - 3.dp.toPx()
            if (index == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(lineColor.copy(alpha = 0.22f), Color.Transparent)
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun SpeedMetricRow(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun TactileSpeedButton(
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "tactileSpeedButtonScale"
    )

    Button(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp
        ),
        contentPadding = PaddingValues(horizontal = 16.dp),
        content = content
    )
}
