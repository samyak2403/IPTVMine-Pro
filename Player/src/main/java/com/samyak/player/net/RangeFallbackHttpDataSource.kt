package com.samyak.player.net

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.HttpDataSource.HttpDataSourceException
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.datasource.TransferListener
import java.io.EOFException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

/**
 * Learns bounded-range loading only after an unbounded/large progressive GET
 * is rejected with HTTP 403 and a bounded 1 MB range probe succeeds with HTTP 206.
 *
 * Adapted from `RangeFallbackHttpDataSource` in the reference Vega player.
 */
@UnstableApi
class RangeFallbackHttpDataSource private constructor(
    private val upstream: HttpDataSource
) : HttpDataSource {

    companion object {
        const val CHUNK_SIZE: Long = 1024L * 1024L
        const val LARGE_CHUNK_SIZE: Long = 4L * 1024L * 1024L
        private const val MAX_CACHED_URLS = 128
        private val RANGE_PATTERN: Pattern = Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)")
        private val BOUNDED_URLS = ConcurrentHashMap<String, LearnedRangeConfig>()

        private data class LearnedRangeConfig(val totalLength: Long, val chunkSize: Long)

        fun requiresBoundedRanges(uri: Uri): Boolean =
            BOUNDED_URLS.containsKey(uri.toString())

        internal fun clearLearnedUrls() {
            BOUNDED_URLS.clear()
        }

        internal fun shouldAttemptRangeFallback(
            responseCode: Int,
            httpMethod: Int,
            dataSpecLength: Long,
            headerFields: Map<String, List<String>> = emptyMap()
        ): Boolean {
            if (responseCode != 403 || httpMethod != DataSpec.HTTP_METHOD_GET) return false
            if (dataSpecLength != C.LENGTH_UNSET.toLong() && dataSpecLength <= CHUNK_SIZE) return false
            val contentType = headerFields.entries
                .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                ?.value
                ?.firstOrNull()
                ?.lowercase()
                ?: ""
            if (contentType.contains("html") || contentType.startsWith("text/") || contentType.contains("json")) {
                return false
            }
            return true
        }

        internal fun parseContentRange(headerValue: String?): LongArray? {
            if (headerValue.isNullOrBlank()) return null
            val matcher = RANGE_PATTERN.matcher(headerValue.trim())
            if (!matcher.matches()) return null
            return try {
                longArrayOf(
                    matcher.group(1)!!.toLong(),
                    matcher.group(2)!!.toLong(),
                    matcher.group(3)!!.toLong()
                )
            } catch (_: NumberFormatException) {
                null
            }
        }

        internal fun isValidBoundedRangeResponse(
            responseCode: Int,
            range: LongArray?,
            position: Long,
            requestedLength: Long,
            learn: Boolean,
            knownTotalLength: Long
        ): Boolean {
            if (responseCode != 206 || range == null || range.size < 3) return false
            val expectedLength = minOf(requestedLength, range[2] - position)
            return expectedLength > 0L &&
                range[0] == position &&
                range[2] > position &&
                range[1] >= position &&
                range[1] < range[2] &&
                range[1] - position == expectedLength - 1L &&
                (learn || range[2] == knownTotalLength)
        }

        internal fun computeRequestedRemaining(totalLength: Long, position: Long, specLength: Long): Long {
            val available = (totalLength - position).coerceAtLeast(0L)
            return if (specLength == C.LENGTH_UNSET.toLong()) {
                available
            } else {
                minOf(available, specLength)
            }
        }

        internal fun probeChunkLength(specLength: Long, targetChunkSize: Long = CHUNK_SIZE): Long =
            if (specLength == C.LENGTH_UNSET.toLong()) targetChunkSize else minOf(targetChunkSize, specLength)

        internal fun rememberBoundedUrl(urlKey: String, totalLength: Long, chunkSize: Long = CHUNK_SIZE) {
            if (BOUNDED_URLS.size >= MAX_CACHED_URLS) {
                BOUNDED_URLS.clear()
            }
            BOUNDED_URLS[urlKey] = LearnedRangeConfig(totalLength, chunkSize)
        }

        internal fun learnedTotalLength(urlKey: String): Long? = BOUNDED_URLS[urlKey]?.totalLength

        internal fun learnedChunkSize(urlKey: String): Long? = BOUNDED_URLS[urlKey]?.chunkSize
    }

    private var spec: DataSpec? = null
    private var position: Long = 0L
    private var remaining: Long = 0L
    private var chunkRemaining: Long = 0L
    private var totalLength: Long = 0L
    private var activeChunkSize: Long = CHUNK_SIZE
    private var bounded: Boolean = false
    private var upstreamOpen: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        position = dataSpec.position
        bounded = false
        remaining = 0L
        chunkRemaining = 0L
        activeChunkSize = CHUNK_SIZE

        val urlKey = dataSpec.uri.toString()
        val learned = BOUNDED_URLS[urlKey]
        if (dataSpec.httpMethod == DataSpec.HTTP_METHOD_GET &&
            learned != null &&
            position < learned.totalLength
        ) {
            totalLength = learned.totalLength
            activeChunkSize = learned.chunkSize
            bounded = true
            remaining = computeRequestedRemaining(totalLength, position, dataSpec.length)
            try {
                openChunk(dataSpec, minOf(activeChunkSize, remaining), learn = false)
                return remaining
            } catch (e: HttpDataSourceException) {
                BOUNDED_URLS.remove(urlKey)
                closeUpstreamQuietly()
                throw e
            }
        }

        upstreamOpen = true
        return try {
            upstream.open(dataSpec)
        } catch (original: InvalidResponseCodeException) {
            // Only probe bounded ranges after HTTP 403 on a GET with unset or >1MB length (skip HTML/text errors).
            if (!shouldAttemptRangeFallback(original.responseCode, dataSpec.httpMethod, dataSpec.length, original.headerFields)) {
                throw original
            }

            // Try 4 MB chunks first to minimize RTT stalls on 4K streams; fall back to 1 MB for strict hosts.
            val candidateSizes = if (dataSpec.length == C.LENGTH_UNSET.toLong() || dataSpec.length > CHUNK_SIZE) {
                listOf(LARGE_CHUNK_SIZE, CHUNK_SIZE)
            } else {
                listOf(CHUNK_SIZE)
            }
            var lastProbeFailure: HttpDataSourceException? = null
            for (targetChunk in candidateSizes) {
                try {
                    closeUpstream()
                    val probeLength = probeChunkLength(dataSpec.length, targetChunk)
                    openChunk(dataSpec, probeLength, learn = true)
                    activeChunkSize = targetChunk
                    remaining = computeRequestedRemaining(totalLength, position, dataSpec.length)
                    bounded = true
                    rememberBoundedUrl(urlKey, totalLength, activeChunkSize)
                    return remaining
                } catch (probeFailure: HttpDataSourceException) {
                    closeUpstreamQuietly()
                    lastProbeFailure = probeFailure
                }
            }
            if (lastProbeFailure != null) {
                original.addSuppressed(lastProbeFailure)
            }
            throw original
        }
    }

    private fun openChunk(baseSpec: DataSpec, length: Long, learn: Boolean) {
        upstreamOpen = true
        val chunkSpec = baseSpec.buildUpon()
            .setPosition(position)
            .setLength(length)
            .build()
        upstream.open(chunkSpec)

        val range = responseRange()
        val validRange = isValidBoundedRangeResponse(
            responseCode = upstream.responseCode,
            range = range,
            position = position,
            requestedLength = length,
            learn = learn,
            knownTotalLength = totalLength
        )

        if (!validRange || range == null) {
            BOUNDED_URLS.remove(baseSpec.uri.toString())
            throw HttpDataSourceException.createForIOException(
                IOException("Server did not return the requested bounded range"),
                baseSpec,
                HttpDataSourceException.TYPE_OPEN
            )
        }
        totalLength = range[2]
        chunkRemaining = range[1] - range[0] + 1L
    }

    private fun responseRange(): LongArray? {
        for ((key, values) in upstream.responseHeaders) {
            if (key != null && key.equals("Content-Range", ignoreCase = true) && values.size == 1) {
                return parseContentRange(values[0])
            }
        }
        return null
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (!bounded) {
            return upstream.read(buffer, offset, length)
        }
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT

        val activeSpec = spec ?: throw IOException("Source is not open")
        if (chunkRemaining == 0L) {
            closeUpstream()
            openChunk(activeSpec, minOf(activeChunkSize, remaining), learn = false)
        }

        val toRead = minOf(length.toLong(), chunkRemaining).toInt()
        val read = upstream.read(buffer, offset, toRead)
        if (read == C.RESULT_END_OF_INPUT) {
            throw HttpDataSourceException.createForIOException(
                EOFException("Bounded response ended before the requested bytes"),
                activeSpec,
                HttpDataSourceException.TYPE_READ
            )
        }
        position += read
        remaining -= read
        chunkRemaining -= read
        return read
    }

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun setRequestProperty(name: String, value: String) {
        upstream.setRequestProperty(name, value)
    }

    override fun clearRequestProperty(name: String) {
        upstream.clearRequestProperty(name)
    }

    override fun clearAllRequestProperties() {
        upstream.clearAllRequestProperties()
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseCode(): Int = upstream.responseCode

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    private fun closeUpstream() {
        if (upstreamOpen) {
            upstreamOpen = false
            upstream.close()
        }
    }

    private fun closeUpstreamQuietly() {
        try {
            closeUpstream()
        } catch (_: HttpDataSourceException) {
        }
    }

    override fun close() {
        bounded = false
        spec = null
        closeUpstream()
    }

    class Factory(private val upstream: HttpDataSource.Factory) : HttpDataSource.Factory {
        override fun createDataSource(): HttpDataSource =
            RangeFallbackHttpDataSource(upstream.createDataSource())

        override fun setDefaultRequestProperties(defaultRequestProperties: Map<String, String>): Factory {
            upstream.setDefaultRequestProperties(defaultRequestProperties)
            return this
        }
    }
}
