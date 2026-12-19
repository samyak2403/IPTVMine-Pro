package com.samyak.player.net

import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ForwardingExtractor
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.text.SubtitleParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekableMatroskaExtractorTest {

    @Test
    fun `parseSegmentHeader finds chained SeekHead offset while skipping direct Cues absence`() {
        // Minimal EBML + Segment(52) + SeekHead(17) pointing to ID_SEEK_HEAD at rel 0x3F13C1FB
        val header = byteArrayOf(
            0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x80.toByte(), // EBML(0)
            0x18, 0x53, 0x80.toByte(), 0x67,
            0x01, 0x00, 0x00, 0x00, 0x3F, 0x13, 0xC2.toByte(), 0x4E, // Segment size
            0x11, 0x4D, 0x9B.toByte(), 0x74, 0x91.toByte(),          // SeekHead size 17
            0x4D, 0xBB.toByte(), 0x8E.toByte(),                      // Seek size 14
            0x53, 0xAB.toByte(), 0x84.toByte(), 0x11, 0x4D, 0x9B.toByte(), 0x74,
            0x53, 0xAC.toByte(), 0x84.toByte(), 0x3F, 0x13, 0xC1.toByte(), 0xFB.toByte()
        )

        val info = SeekableMatroskaExtractor.parseSegmentHeader(header, header.size)
        assertNotNull(info)
        assertEquals(17L, info!!.segmentContentPos)
        assertEquals(-1L, info.cuesRelPos)
        assertEquals(0x3F13C1FBL, info.nextSeekHeadRelPos)
    }

    @Test
    fun `parseSeekHeadElement extracts EOF Cues offset and parseCuesPayload builds SeekPoints`() {
        // SeekHead #2 pointing to Cues (0x1C53BB6B) at 0x3F11DE47
        val seekHead2 = byteArrayOf(
            0x11, 0x4D, 0x9B.toByte(), 0x74, 0x91.toByte(),          // SeekHead size 17
            0x4D, 0xBB.toByte(), 0x8E.toByte(),                      // Seek size 14
            0x53, 0xAB.toByte(), 0x84.toByte(), 0x1C, 0x53, 0xBB.toByte(), 0x6B,
            0x53, 0xAC.toByte(), 0x84.toByte(), 0x3F, 0x11, 0xDE.toByte(), 0x47
        )
        val parsedHead = SeekableMatroskaExtractor.parseSeekHeadElement(seekHead2, 0, seekHead2.size)
        assertNotNull(parsedHead)
        assertEquals(0x3F11DE47L, parsedHead!!.cuesRelPos)

        // Two CuePoints: t=0ms -> cluster 34254; t=6000ms -> cluster 233910
        val cuesPayload = byteArrayOf(
            0xBB.toByte(), 0x90.toByte(),
            0xB3.toByte(), 0x81.toByte(), 0x00,
            0xB7.toByte(), 0x8B.toByte(),
            0xF7.toByte(), 0x81.toByte(), 0x01,
            0xF1.toByte(), 0x82.toByte(), 0x85.toByte(), 0xCE.toByte(),
            0xF0.toByte(), 0x82.toByte(), 0x18, 0x22,

            0xBB.toByte(), 0x91.toByte(),
            0xB3.toByte(), 0x82.toByte(), 0x17, 0x70,
            0xB7.toByte(), 0x8B.toByte(),
            0xF7.toByte(), 0x81.toByte(), 0x01,
            0xF1.toByte(), 0x83.toByte(), 0x03, 0x91.toByte(), 0xB6.toByte(),
            0xF0.toByte(), 0x81.toByte(), 0x04
        )

        val cues = SeekableMatroskaExtractor.parseCuesPayload(cuesPayload, segmentContentPos = 52L)
        assertNotNull(cues)
        assertArrayEquals(longArrayOf(34306L, 233962L), cues!!.first)
        assertArrayEquals(longArrayOf(0L, 6_000_000L), cues.second)
    }

    @Test
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun `wrapFactory wraps ForwardingExtractor over MatroskaExtractor in SeekableMatroskaExtractor`() {
        val matroska = MatroskaExtractor(SubtitleParser.Factory.UNSUPPORTED)
        val forwarded = object : ForwardingExtractor(matroska) {}
        val wrappedFactory = SeekableMatroskaExtractor.wrapFactory(ExtractorsFactory { arrayOf<Extractor>(forwarded) })
        val extractors = wrappedFactory.createExtractors()
        assertTrue(
            "Expected SeekableMatroskaExtractor around forwarded MatroskaExtractor",
            extractors.single() is SeekableMatroskaExtractor
        )
    }
}
