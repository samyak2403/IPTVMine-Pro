package com.samyak.player.net

import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.UnknownHostException
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Concurrently probes stream candidates with a tiny bounded range (`0-511`) so the
 * fastest healthy CDN plays first while keeping warm sockets in the shared OkHttp
 * ConnectionPool and preserving all fallback candidates.
 */
object FastStreamSelector {

    private const val MAX_RACE_CANDIDATES = 6
    private const val DEFAULT_PROBE_TIMEOUT_MS = 1800L
    private const val PRIORITY_BIAS_MS = 60L

    data class Candidate<T>(
        val item: T,
        val url: String,
        val headers: Map<String, String>? = null,
        val basePriority: Int = 0
    )

    internal enum class ProbeTier(val rank: Int) {
        FAST_LIVE(0),
        RECOVERABLE(1),
        DEAD(2)
    }

    internal data class ProbeOutcome<T>(
        val candidate: Candidate<T>,
        val tier: ProbeTier,
        val latencyMs: Long
    )

    private val threadSeq = AtomicInteger(0)
    private val probeExecutor = Executors.newCachedThreadPool { r ->
        Thread(r, "fast-stream-probe-${threadSeq.incrementAndGet()}").apply { isDaemon = true }
    }

    fun <T> rankFastest(
        candidates: List<Candidate<T>>,
        httpClient: OkHttpClient,
        probeTimeoutMs: Long = DEFAULT_PROBE_TIMEOUT_MS
    ): List<T> {
        if (candidates.size <= 1) {
            return candidates.map { it.item }
        }
        val (rankedOutcomes, tail) = probeAndSort(candidates, httpClient, probeTimeoutMs)
        return rankedOutcomes.map { it.candidate.item } + tail
    }

    /**
     * Probes even a single candidate and filters out candidates proven unreachable/dead
     * (e.g. ConnectException / UnknownHostException / 404 / HTML error pages).
     */
    fun <T> filterReachable(
        candidates: List<Candidate<T>>,
        httpClient: OkHttpClient,
        probeTimeoutMs: Long = DEFAULT_PROBE_TIMEOUT_MS
    ): List<T> {
        if (candidates.isEmpty()) return emptyList()
        val (rankedOutcomes, tail) = probeAndSort(candidates, httpClient, probeTimeoutMs)
        val reachable = rankedOutcomes
            .filter { it.tier != ProbeTier.DEAD }
            .map { it.candidate.item }
        return reachable + tail
    }

    private fun <T> probeAndSort(
        candidates: List<Candidate<T>>,
        httpClient: OkHttpClient,
        probeTimeoutMs: Long
    ): Pair<List<ProbeOutcome<T>>, List<T>> {
        val headCount = minOf(candidates.size, MAX_RACE_CANDIDATES)
        val toProbe = candidates.take(headCount)
        val tail = candidates.drop(headCount).map { it.item }

        val probeClient = httpClient.newBuilder()
            .connectTimeout(probeTimeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(probeTimeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(probeTimeoutMs, TimeUnit.MILLISECONDS)
            .build()

        val activeCalls = java.util.Collections.synchronizedList(ArrayList<Call>(headCount))
        val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(probeTimeoutMs + 250L)

        val futures: List<Pair<Candidate<T>, Future<ProbeOutcome<T>>>> = toProbe.map { cand ->
            val future = probeExecutor.submit(Callable {
                probeSingle(cand, probeClient, activeCalls)
            })
            cand to future
        }

        val outcomes = ArrayList<ProbeOutcome<T>>(headCount)
        for ((cand, future) in futures) {
            val remainingNs = (deadlineNanos - System.nanoTime()).coerceAtLeast(1L)
            val outcome = try {
                future.get(remainingNs, TimeUnit.NANOSECONDS)
            } catch (_: Exception) {
                future.cancel(true)
                ProbeOutcome(cand, ProbeTier.RECOVERABLE, Long.MAX_VALUE / 4)
            }
            outcomes.add(outcome)
        }

        // Cancel any sluggish in-flight probes once the race budget finishes.
        synchronized(activeCalls) {
            for (call in activeCalls) {
                if (!call.isCanceled()) call.cancel()
            }
        }

        val sortedOutcomes = outcomes.sortedWith(
            compareBy<ProbeOutcome<T>> { it.tier.rank }
                .thenBy { outcome ->
                    if (outcome.tier == ProbeTier.FAST_LIVE) {
                        outcome.latencyMs + outcome.candidate.basePriority * PRIORITY_BIAS_MS
                    } else {
                        outcome.candidate.basePriority.toLong()
                    }
                }
                .thenBy { it.candidate.basePriority }
        )

        return sortedOutcomes to tail
    }

    private fun <T> probeSingle(
        candidate: Candidate<T>,
        probeClient: OkHttpClient,
        activeCalls: MutableList<Call>
    ): ProbeOutcome<T> {
        val parsed = StreamUrlParser.splitUrlAndHeaders(candidate.url)
        val cleanUrl = parsed.url.trim()
        if (!HttpSecurityUtils.isAllowedHttpUrl(cleanUrl)) {
            val tier = if (cleanUrl.startsWith("rtmp://", true) || cleanUrl.startsWith("rtmps://", true)) {
                ProbeTier.FAST_LIVE
            } else {
                ProbeTier.DEAD
            }
            return ProbeOutcome(candidate, tier, 0L)
        }

        val merged = LinkedHashMap<String, String>()
        candidate.headers?.forEach { (k, v) -> merged[k] = v }
        parsed.headers.forEach { (k, v) -> merged[k] = v }
        val (canonicalHeaders, userAgent) = Http403RetryPlanner.canonicalize(merged, null)

        val pathLower = cleanUrl.substringBefore('?').substringBefore('#').lowercase()
        val isPlaylistUrl = pathLower.endsWith(".m3u8") || pathLower.endsWith(".m3u")

        val reqBuilder = Request.Builder()
            .url(cleanUrl)
            .header("Accept", "*/*")
            .header("User-Agent", userAgent)
        if (!isPlaylistUrl) {
            reqBuilder.header("Range", "bytes=0-511")
        }
        for ((k, v) in canonicalHeaders) {
            runCatching { reqBuilder.header(k, v) }
        }

        val call = probeClient.newCall(reqBuilder.build())
        activeCalls.add(call)
        val startNs = System.nanoTime()

        return try {
            call.execute().use { response ->
                val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs).coerceAtLeast(1L)
                val code = response.code
                val contentType = (response.header("Content-Type") ?: "").lowercase()
                val buf = ByteArray(if (isPlaylistUrl) 8192 else 512)
                var read = 0
                val body = response.body
                if (body != null && code in 200..299) {
                    val stream = body.byteStream()
                    while (read < buf.size) {
                        val n = stream.read(buf, read, buf.size - read)
                        if (n <= 0) break
                        read += n
                    }
                    // Drain any tiny remaining bytes (<= 2KB) so HTTP/1.1 connection stays pooled cleanly.
                    val drain = ByteArray(512)
                    var drained = 0
                    while (drained < 2048) {
                        val extra = stream.read(drain)
                        if (extra <= 0) break
                        drained += extra
                    }
                }
                val headLower = if (read > 0) String(buf, 0, read, Charsets.ISO_8859_1).trimStart().lowercase() else ""
                val tier = classifyProbeResponse(code, contentType, headLower, isPlaylist = isPlaylistUrl)
                ProbeOutcome(candidate, tier, elapsedMs)
            }
        } catch (e: UnknownHostException) {
            ProbeOutcome(candidate, ProbeTier.DEAD, Long.MAX_VALUE / 4)
        } catch (e: ConnectException) {
            ProbeOutcome(candidate, ProbeTier.DEAD, Long.MAX_VALUE / 4)
        } catch (_: InterruptedIOException) {
            ProbeOutcome(candidate, ProbeTier.RECOVERABLE, Long.MAX_VALUE / 4)
        } catch (_: Exception) {
            ProbeOutcome(candidate, ProbeTier.RECOVERABLE, Long.MAX_VALUE / 4)
        }
    }

    internal fun classifyProbeResponse(
        statusCode: Int,
        contentTypeLower: String,
        headLower: String,
        isPlaylist: Boolean = false
    ): ProbeTier {
        if (statusCode in 200..299) {
            val isHtml = (contentTypeLower.startsWith("text/html") || contentTypeLower.contains("xhtml")) &&
                (headLower.startsWith("<!doctype html") || headLower.startsWith("<html") || headLower.contains("<head"))
            val isErrorJson = contentTypeLower.contains("json") &&
                (headLower.contains("limit") || headLower.contains("expired") || headLower.contains("error"))
            if (isHtml || isErrorJson || headLower.startsWith("<!doctype html") || headLower.startsWith("<html")) {
                return ProbeTier.DEAD
            }
            val playlistResponse = isPlaylist ||
                contentTypeLower.contains("mpegurl") ||
                headLower.startsWith("#extm3u")
            if (playlistResponse) {
                val isEmpty = headLower.isBlank()
                val missingManifestHeader = !headLower.contains("#extm3u")
                val isPlaceholderStream = headLower.contains("220884") ||
                    headLower.contains("only valid users allowed")
                if (isEmpty || missingManifestHeader || isPlaceholderStream) {
                    return ProbeTier.DEAD
                }
            }
            return ProbeTier.FAST_LIVE
        }
        if (statusCode == 401 || statusCode == 403) {
            return ProbeTier.RECOVERABLE
        }
        return ProbeTier.DEAD
    }
}
