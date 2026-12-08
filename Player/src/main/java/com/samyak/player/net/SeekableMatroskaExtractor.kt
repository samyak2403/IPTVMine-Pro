package com.samyak.player.net

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.IndexSeekMap
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mkv.MatroskaExtractor
import java.io.EOFException

/**
 * Wraps Media3's [MatroskaExtractor] so MKV releases using a chained `SeekHead -> SeekHead -> Cues`
 * (commonly written by `mkvpropedit` when appending tags at EOF) remain seekable instead of
 * falling back to `SeekMap.Unseekable(durationUs)` and disabling the player SeekBar.
 */
@UnstableApi
class SeekableMatroskaExtractor(
    private val delegate: Extractor
) : Extractor {

    private enum class State {
        INIT,
        MONITORING,
        READING_SEEK_HEAD,
        READING_CUES,
        PASSTHROUGH
    }

    private var realOutput: ExtractorOutput? = null
    private var state: State = State.INIT
    private var hasPeekedHeader: Boolean = false

    private var segmentContentPos: Long = -1L
    private var timecodeScaleNs: Long = DEFAULT_TIMECODE_SCALE_NS
    private var pendingSeekHeadPos: Long = -1L
    private var pendingCuesPos: Long = -1L
    private var resumePos: Long = 0L
    private var pendingDurationUs: Long = C.TIME_UNSET
    private val visitedSeekHeads = HashSet<Long>(4)

    override fun sniff(input: ExtractorInput): Boolean = delegate.sniff(input)

    override fun getUnderlyingImplementation(): Extractor = delegate.underlyingImplementation

    override fun init(output: ExtractorOutput) {
        realOutput = output
        delegate.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = output.track(id, type)

            override fun endTracks() = output.endTracks()

            override fun seekMap(seekMap: SeekMap) {
                if (state == State.MONITORING &&
                    !seekMap.isSeekable &&
                    seekMap.durationUs > 0L &&
                    seekMap.durationUs != C.TIME_UNSET &&
                    segmentContentPos >= 0L &&
                    pendingSeekHeadPos >= 0L
                ) {
                    // Hold Unseekable until we inspect the chained SeekHead -> Cues at EOF.
                    pendingDurationUs = seekMap.durationUs
                } else {
                    state = State.PASSTHROUGH
                    output.seekMap(seekMap)
                }
            }
        })
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (!hasPeekedHeader && input.position == 0L && state == State.INIT) {
            hasPeekedHeader = true
            captureHeaderSeekHead(input)
            state = if (pendingSeekHeadPos >= 0L) State.MONITORING else State.PASSTHROUGH
        }

        return when (state) {
            State.PASSTHROUGH, State.INIT -> delegate.read(input, seekPosition)

            State.MONITORING -> {
                val res = delegate.read(input, seekPosition)
                if (pendingDurationUs != C.TIME_UNSET) {
                    val fileLen = input.length
                    if (fileLen <= 0L || pendingSeekHeadPos >= fileLen) {
                        emitUnseekableFallback()
                        return res
                    }
                    resumePos = if (res == Extractor.RESULT_SEEK) seekPosition.position else input.position
                    state = State.READING_SEEK_HEAD
                    seekPosition.position = pendingSeekHeadPos
                    return Extractor.RESULT_SEEK
                }
                res
            }

            State.READING_SEEK_HEAD -> {
                val nextTarget = resolveNextFromSeekHead(input)
                when {
                    pendingCuesPos >= 0L && pendingCuesPos < input.length -> {
                        state = State.READING_CUES
                        seekPosition.position = pendingCuesPos
                        Extractor.RESULT_SEEK
                    }
                    nextTarget >= 0L && nextTarget < input.length &&
                        visitedSeekHeads.size < MAX_SEEK_HEAD_HOPS &&
                        visitedSeekHeads.add(nextTarget) -> {
                        pendingSeekHeadPos = nextTarget
                        seekPosition.position = nextTarget
                        Extractor.RESULT_SEEK
                    }
                    else -> {
                        emitUnseekableFallback()
                        seekPosition.position = resumePos
                        Extractor.RESULT_SEEK
                    }
                }
            }

            State.READING_CUES -> {
                val seekMap = readAndBuildCuesSeekMap(input)
                if (seekMap != null) {
                    state = State.PASSTHROUGH
                    realOutput?.seekMap(seekMap)
                } else {
                    emitUnseekableFallback()
                }
                seekPosition.position = resumePos
                Extractor.RESULT_SEEK
            }
        }
    }

    override fun seek(position: Long, timeUs: Long) {
        if (state != State.INIT && state != State.PASSTHROUGH) {
            emitUnseekableFallback()
        }
        delegate.seek(position, timeUs)
    }

    override fun release() {
        delegate.release()
    }

    private fun emitUnseekableFallback() {
        state = State.PASSTHROUGH
        if (pendingDurationUs != C.TIME_UNSET) {
            val dur = pendingDurationUs
            pendingDurationUs = C.TIME_UNSET
            realOutput?.seekMap(SeekMap.Unseekable(dur))
        }
    }

    private fun captureHeaderSeekHead(input: ExtractorInput) {
        try {
            val len = input.length
            val toPeek = if (len > 0L) minOf(HEADER_PEEK_BYTES.toLong(), len).toInt() else HEADER_PEEK_BYTES
            val buf = ByteArray(toPeek)
            var totalPeeked = 0
            while (totalPeeked < toPeek) {
                val n = input.peek(buf, totalPeeked, toPeek - totalPeeked)
                if (n <= 0) break
                totalPeeked += n
            }
            if (totalPeeked <= 0) return
            val info = parseSegmentHeader(buf, totalPeeked) ?: return
            segmentContentPos = info.segmentContentPos
            timecodeScaleNs = info.timecodeScaleNs
            if (info.cuesRelPos >= 0L) {
                // Direct SeekHead -> Cues exists, let delegate MatroskaExtractor handle it natively.
                return
            }
            if (info.nextSeekHeadRelPos >= 0L) {
                val abs = segmentContentPos + info.nextSeekHeadRelPos
                if (abs > 0L && visitedSeekHeads.add(abs)) {
                    pendingSeekHeadPos = abs
                }
            }
        } catch (_: Exception) {
            // Best-effort header peek; leave delegate untouched on any parse/IO issue.
        } finally {
            runCatching { input.resetPeekPosition() }
        }
    }

    private fun resolveNextFromSeekHead(input: ExtractorInput): Long {
        val len = input.length
        val remaining = if (len > 0L) (len - input.position).coerceAtLeast(0L) else SEEK_HEAD_READ_BYTES.toLong()
        val toRead = minOf(SEEK_HEAD_READ_BYTES.toLong(), remaining).toInt()
        if (toRead < 8) return -1L
        val buf = ByteArray(toRead)
        val actual = readUpTo(input, buf, toRead)
        if (actual < 8) return -1L

        val parsed = parseSeekHeadElement(buf, 0, actual) ?: return -1L
        if (parsed.cuesRelPos >= 0L) {
            pendingCuesPos = segmentContentPos + parsed.cuesRelPos
            return pendingCuesPos
        }
        return if (parsed.nextSeekHeadRelPos >= 0L) segmentContentPos + parsed.nextSeekHeadRelPos else -1L
    }

    private fun readAndBuildCuesSeekMap(input: ExtractorInput): SeekMap? {
        val header = ByteArray(16)
        val headRead = readUpTo(input, header, 12)
        if (headRead < 5) return null
        val id = readEbmlId(header, 0, headRead) ?: return null
        if (id.value != ID_CUES) return null
        val sizeVint = readEbmlVint(header, id.nextOffset, headRead, clearMarker = true) ?: return null
        val payloadSize = sizeVint.value
        if (payloadSize <= 0L || payloadSize > MAX_CUES_BYTES) return null

        val totalSize = payloadSize.toInt()
        val cuesBytes = ByteArray(totalSize)
        val alreadyRead = headRead - sizeVint.nextOffset
        if (alreadyRead > 0) {
            val copyCount = minOf(alreadyRead, totalSize)
            System.arraycopy(header, sizeVint.nextOffset, cuesBytes, 0, copyCount)
            if (copyCount < totalSize) {
                val rest = readUpTo(input, cuesBytes, totalSize - copyCount, copyCount)
                if (copyCount + rest < totalSize) return null
            }
        } else {
            val read = readUpTo(input, cuesBytes, totalSize)
            if (read < totalSize) return null
        }

        val parsed = parseCuesPayload(cuesBytes, segmentContentPos, timecodeScaleNs) ?: return null
        val (positions, timesUs) = parsed
        if (positions.isEmpty()) return null
        return IndexSeekMap(positions, timesUs, pendingDurationUs)
    }

    private fun readUpTo(input: ExtractorInput, dest: ByteArray, count: Int, startOffset: Int = 0): Int {
        var total = 0
        while (total < count) {
            val n = try {
                input.read(dest, startOffset + total, count - total)
            } catch (_: EOFException) {
                C.RESULT_END_OF_INPUT
            }
            if (n <= 0) break
            total += n
        }
        return total
    }

    companion object {
        private const val HEADER_PEEK_BYTES = 8192
        private const val SEEK_HEAD_READ_BYTES = 4096
        private const val MAX_SEEK_HEAD_HOPS = 3
        private const val MAX_CUES_BYTES = 4L * 1024L * 1024L
        internal const val DEFAULT_TIMECODE_SCALE_NS = 1_000_000L

        private const val ID_SEGMENT = 0x18538067
        private const val ID_SEEK_HEAD = 0x114D9B74
        private const val ID_SEEK = 0x4DBB
        private const val ID_SEEK_ID = 0x53AB
        private const val ID_SEEK_POSITION = 0x53AC
        private const val ID_INFO = 0x1549A966
        private const val ID_TIMECODE_SCALE = 0x2AD7B1
        private const val ID_CUES = 0x1C53BB6B
        private const val ID_CUE_POINT = 0xBB
        private const val ID_CUE_TIME = 0xB3
        private const val ID_CUE_TRACK_POSITIONS = 0xB7
        private const val ID_CUE_CLUSTER_POSITION = 0xF1
        private const val ID_CLUSTER = 0x1F43B675

        fun wrapFactory(delegateFactory: ExtractorsFactory): ExtractorsFactory =
            object : ExtractorsFactory {
                override fun experimentalSetTextTrackTranscodingEnabled(enabled: Boolean): ExtractorsFactory {
                    delegateFactory.experimentalSetTextTrackTranscodingEnabled(enabled)
                    return this
                }

                override fun setSubtitleParserFactory(
                    subtitleParserFactory: androidx.media3.extractor.text.SubtitleParser.Factory
                ): ExtractorsFactory {
                    delegateFactory.setSubtitleParserFactory(subtitleParserFactory)
                    return this
                }

                override fun experimentalSetCodecsToParseWithinGopSampleDependencies(
                    codecsToParseWithinGopSampleDependencies: Int
                ): ExtractorsFactory {
                    delegateFactory.experimentalSetCodecsToParseWithinGopSampleDependencies(
                        codecsToParseWithinGopSampleDependencies
                    )
                    return this
                }

                override fun createExtractors(): Array<Extractor> =
                    wrapExtractors(delegateFactory.createExtractors())

                override fun createExtractors(
                    uri: android.net.Uri,
                    responseHeaders: Map<String, List<String>>
                ): Array<Extractor> =
                    wrapExtractors(delegateFactory.createExtractors(uri, responseHeaders))

                private fun wrapExtractors(extractors: Array<Extractor>): Array<Extractor> =
                    Array(extractors.size) { i ->
                        val ext = extractors[i]
                        if (ext is MatroskaExtractor || ext.underlyingImplementation is MatroskaExtractor) {
                            SeekableMatroskaExtractor(ext)
                        } else {
                            ext
                        }
                    }
            }

        internal data class EbmlVint(val value: Long, val nextOffset: Int)
        internal data class EbmlId(val value: Int, val nextOffset: Int)

        internal data class SegmentHeaderInfo(
            val segmentContentPos: Long,
            val timecodeScaleNs: Long,
            val cuesRelPos: Long,
            val nextSeekHeadRelPos: Long
        )

        internal data class SeekHeadInfo(
            val cuesRelPos: Long,
            val nextSeekHeadRelPos: Long
        )

        internal fun readEbmlVint(
            data: ByteArray,
            offset: Int,
            limit: Int,
            clearMarker: Boolean
        ): EbmlVint? {
            if (offset >= limit) return null
            val first = data[offset].toInt() and 0xFF
            if (first == 0) return null
            var mask = 0x80
            var length = 1
            while (length <= 8 && (first and mask) == 0) {
                mask = mask ushr 1
                length++
            }
            if (length > 8 || offset + length > limit) return null
            var value = if (clearMarker) (first and (mask - 1)).toLong() else first.toLong()
            for (i in 1 until length) {
                value = (value shl 8) or (data[offset + i].toInt() and 0xFF).toLong()
            }
            return EbmlVint(value, offset + length)
        }

        internal fun readEbmlId(data: ByteArray, offset: Int, limit: Int): EbmlId? {
            val vint = readEbmlVint(data, offset, limit, clearMarker = false) ?: return null
            if (vint.nextOffset - offset > 4) return null
            return EbmlId(vint.value.toInt(), vint.nextOffset)
        }

        internal fun readUnsignedInt(data: ByteArray, offset: Int, size: Int): Long {
            if (size <= 0 || size > 8 || offset + size > data.size) return -1L
            var result = 0L
            for (i in 0 until size) {
                result = (result shl 8) or (data[offset + i].toInt() and 0xFF).toLong()
            }
            return result
        }

        internal fun parseSegmentHeader(data: ByteArray, limit: Int): SegmentHeaderInfo? {
            var pos = 0
            var segmentContentPos = -1L
            var timecodeScale = DEFAULT_TIMECODE_SCALE_NS
            var cuesRel = -1L
            var seekHeadRel = -1L

            while (pos < limit) {
                val id = readEbmlId(data, pos, limit) ?: break
                val size = readEbmlVint(data, id.nextOffset, limit, clearMarker = true) ?: break
                val payloadStart = size.nextOffset
                if (id.value == ID_SEGMENT) {
                    segmentContentPos = payloadStart.toLong()
                    pos = payloadStart
                    continue
                }
                val payloadSize = size.value
                if (segmentContentPos >= 0L) {
                    when (id.value) {
                        ID_SEEK_HEAD -> {
                            val end = minOf(limit, payloadStart + payloadSize.toInt().coerceAtLeast(0))
                            val sh = parseSeekHeadPayload(data, payloadStart, end)
                            if (sh.cuesRelPos >= 0L && cuesRel < 0L) cuesRel = sh.cuesRelPos
                            if (sh.nextSeekHeadRelPos >= 0L && seekHeadRel < 0L) seekHeadRel = sh.nextSeekHeadRelPos
                        }
                        ID_INFO -> {
                            val end = minOf(limit, payloadStart + payloadSize.toInt().coerceAtLeast(0))
                            val parsedScale = parseTimecodeScale(data, payloadStart, end)
                            if (parsedScale > 0L) timecodeScale = parsedScale
                        }
                        ID_CLUSTER -> break
                    }
                }
                if (payloadSize < 0L) break
                val next = payloadStart.toLong() + payloadSize
                if (next > limit || next <= pos) break
                pos = next.toInt()
            }

            if (segmentContentPos < 0L) return null
            return SegmentHeaderInfo(segmentContentPos, timecodeScale, cuesRel, seekHeadRel)
        }

        internal fun parseSeekHeadElement(data: ByteArray, offset: Int, limit: Int): SeekHeadInfo? {
            val id = readEbmlId(data, offset, limit) ?: return null
            if (id.value != ID_SEEK_HEAD) return null
            val size = readEbmlVint(data, id.nextOffset, limit, clearMarker = true) ?: return null
            val payloadEnd = minOf(limit.toLong(), size.nextOffset.toLong() + size.value).toInt()
            return parseSeekHeadPayload(data, size.nextOffset, payloadEnd)
        }

        private fun parseSeekHeadPayload(data: ByteArray, start: Int, end: Int): SeekHeadInfo {
            var pos = start
            var cuesRel = -1L
            var seekHeadRel = -1L

            while (pos < end) {
                val id = readEbmlId(data, pos, end) ?: break
                val size = readEbmlVint(data, id.nextOffset, end, clearMarker = true) ?: break
                val subStart = size.nextOffset
                val subEnd = minOf(end.toLong(), subStart.toLong() + size.value).toInt()
                if (id.value == ID_SEEK) {
                    var entryPos = subStart
                    var targetId = -1
                    var targetRelPos = -1L
                    while (entryPos < subEnd) {
                        val subId = readEbmlId(data, entryPos, subEnd) ?: break
                        val subSize = readEbmlVint(data, subId.nextOffset, subEnd, clearMarker = true) ?: break
                        val valStart = subSize.nextOffset
                        val valLen = subSize.value.toInt()
                        if (valLen in 1..8 && valStart + valLen <= subEnd) {
                            when (subId.value) {
                                ID_SEEK_ID -> targetId = readUnsignedInt(data, valStart, valLen).toInt()
                                ID_SEEK_POSITION -> targetRelPos = readUnsignedInt(data, valStart, valLen)
                            }
                        }
                        val nextEntry = valStart.toLong() + subSize.value
                        if (nextEntry <= entryPos || nextEntry > subEnd) break
                        entryPos = nextEntry.toInt()
                    }
                    if (targetRelPos >= 0L) {
                        if (targetId == ID_CUES && cuesRel < 0L) cuesRel = targetRelPos
                        if (targetId == ID_SEEK_HEAD && seekHeadRel < 0L) seekHeadRel = targetRelPos
                    }
                }
                if (subEnd <= pos) break
                pos = subEnd
            }
            return SeekHeadInfo(cuesRel, seekHeadRel)
        }

        private fun parseTimecodeScale(data: ByteArray, start: Int, end: Int): Long {
            var pos = start
            while (pos < end) {
                val id = readEbmlId(data, pos, end) ?: break
                val size = readEbmlVint(data, id.nextOffset, end, clearMarker = true) ?: break
                val valStart = size.nextOffset
                val valLen = size.value.toInt()
                if (id.value == ID_TIMECODE_SCALE && valLen in 1..8 && valStart + valLen <= end) {
                    return readUnsignedInt(data, valStart, valLen)
                }
                val next = valStart.toLong() + size.value
                if (next <= pos || next > end) break
                pos = next.toInt()
            }
            return -1L
        }

        internal fun parseCuesPayload(
            data: ByteArray,
            segmentContentPos: Long,
            timecodeScaleNs: Long = DEFAULT_TIMECODE_SCALE_NS
        ): Pair<LongArray, LongArray>? {
            val scaleNs = if (timecodeScaleNs > 0L) timecodeScaleNs else DEFAULT_TIMECODE_SCALE_NS
            val positions = ArrayList<Long>(256)
            val timesUs = ArrayList<Long>(256)

            var pos = 0
            val limit = data.size
            while (pos < limit) {
                val id = readEbmlId(data, pos, limit) ?: break
                val size = readEbmlVint(data, id.nextOffset, limit, clearMarker = true) ?: break
                val ptStart = size.nextOffset
                val ptEnd = minOf(limit.toLong(), ptStart.toLong() + size.value).toInt()
                if (id.value == ID_CUE_POINT) {
                    var cueTicks = -1L
                    var clusterRel = -1L
                    var cp = ptStart
                    while (cp < ptEnd) {
                        val subId = readEbmlId(data, cp, ptEnd) ?: break
                        val subSize = readEbmlVint(data, subId.nextOffset, ptEnd, clearMarker = true) ?: break
                        val subStart = subSize.nextOffset
                        val subEnd = minOf(ptEnd.toLong(), subStart.toLong() + subSize.value).toInt()
                        when (subId.value) {
                            ID_CUE_TIME -> {
                                val len = subEnd - subStart
                                if (len in 1..8) cueTicks = readUnsignedInt(data, subStart, len)
                            }
                            ID_CUE_TRACK_POSITIONS -> if (clusterRel < 0L) {
                                var tp = subStart
                                while (tp < subEnd) {
                                    val tId = readEbmlId(data, tp, subEnd) ?: break
                                    val tSize = readEbmlVint(data, tId.nextOffset, subEnd, clearMarker = true) ?: break
                                    val tValStart = tSize.nextOffset
                                    val tValLen = tSize.value.toInt()
                                    if (tId.value == ID_CUE_CLUSTER_POSITION && tValLen in 1..8 && tValStart + tValLen <= subEnd) {
                                        clusterRel = readUnsignedInt(data, tValStart, tValLen)
                                        break
                                    }
                                    val tNext = tValStart.toLong() + tSize.value
                                    if (tNext <= tp || tNext > subEnd) break
                                    tp = tNext.toInt()
                                }
                            }
                        }
                        if (subEnd <= cp) break
                        cp = subEnd
                    }
                    if (cueTicks >= 0L && clusterRel >= 0L) {
                        val timeUs = (cueTicks * scaleNs) / 1000L
                        if (timesUs.isEmpty() || timeUs > timesUs.last()) {
                            timesUs.add(timeUs)
                            positions.add(segmentContentPos + clusterRel)
                        }
                    }
                }
                if (ptEnd <= pos) break
                pos = ptEnd
            }

            if (positions.isEmpty()) return null
            return positions.toLongArray() to timesUs.toLongArray()
        }
    }
}
