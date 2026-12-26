package com.samyak.player.net

import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RangeFallbackHttpDataSourceTest {

    @After
    fun tearDown() {
        RangeFallbackHttpDataSource.clearLearnedUrls()
    }

    @Test
    fun shouldAttemptRangeFallback_matchesOnly403OnUnboundedOrLargeGet() {
        val unset = C.LENGTH_UNSET.toLong()
        assertTrue(RangeFallbackHttpDataSource.shouldAttemptRangeFallback(403, DataSpec.HTTP_METHOD_GET, unset))
        assertTrue(
            RangeFallbackHttpDataSource.shouldAttemptRangeFallback(
                403,
                DataSpec.HTTP_METHOD_GET,
                RangeFallbackHttpDataSource.CHUNK_SIZE + 1L
            )
        )

        assertFalse(
            RangeFallbackHttpDataSource.shouldAttemptRangeFallback(
                403,
                DataSpec.HTTP_METHOD_GET,
                RangeFallbackHttpDataSource.CHUNK_SIZE
            )
        )
        assertFalse(RangeFallbackHttpDataSource.shouldAttemptRangeFallback(403, DataSpec.HTTP_METHOD_HEAD, unset))
        assertFalse(RangeFallbackHttpDataSource.shouldAttemptRangeFallback(403, DataSpec.HTTP_METHOD_POST, unset))
        assertFalse(RangeFallbackHttpDataSource.shouldAttemptRangeFallback(404, DataSpec.HTTP_METHOD_GET, unset))
    }

    @Test
    fun parseContentRange_parsesValidHeadersAndRejectsMalformedOnes() {
        assertArrayEquals(
            longArrayOf(0L, 1048575L, 3145728L),
            RangeFallbackHttpDataSource.parseContentRange("bytes 0-1048575/3145728")
        )
        assertArrayEquals(
            longArrayOf(1048576L, 2500000L, 2500001L),
            RangeFallbackHttpDataSource.parseContentRange("  bytes 1048576-2500000/2500001  ")
        )
        assertNull(RangeFallbackHttpDataSource.parseContentRange(null))
        assertNull(RangeFallbackHttpDataSource.parseContentRange("bytes */1000"))
        assertNull(RangeFallbackHttpDataSource.parseContentRange("bytes 0-10/*"))
        assertNull(RangeFallbackHttpDataSource.parseContentRange("invalid"))
    }

    @Test
    fun isValidBoundedRangeResponse_enforces206ExactChunkAndTotalLength() {
        val chunk = RangeFallbackHttpDataSource.CHUNK_SIZE
        val total = chunk * 2 + 500_000L

        assertTrue(
            RangeFallbackHttpDataSource.isValidBoundedRangeResponse(
                responseCode = 206,
                range = longArrayOf(0L, chunk - 1L, total),
                position = 0L,
                requestedLength = chunk,
                learn = true,
                knownTotalLength = 0L
            )
        )

        // Final partial chunk with learn = false must still match exact remaining tail.
        val tailStart = chunk * 2
        assertTrue(
            RangeFallbackHttpDataSource.isValidBoundedRangeResponse(
                responseCode = 206,
                range = longArrayOf(tailStart, total - 1L, total),
                position = tailStart,
                requestedLength = chunk,
                learn = false,
                knownTotalLength = total
            )
        )

        // Reject HTTP 200 (ignoring Range), total-length drift, and short/mismatched ends.
        assertFalse(
            RangeFallbackHttpDataSource.isValidBoundedRangeResponse(
                responseCode = 200,
                range = longArrayOf(0L, chunk - 1L, total),
                position = 0L,
                requestedLength = chunk,
                learn = true,
                knownTotalLength = 0L
            )
        )
        assertFalse(
            RangeFallbackHttpDataSource.isValidBoundedRangeResponse(
                responseCode = 206,
                range = longArrayOf(tailStart, total - 1L, total + 1L),
                position = tailStart,
                requestedLength = chunk,
                learn = false,
                knownTotalLength = total
            )
        )
        assertFalse(
            RangeFallbackHttpDataSource.isValidBoundedRangeResponse(
                responseCode = 206,
                range = longArrayOf(0L, 100L, total),
                position = 0L,
                requestedLength = chunk,
                learn = true,
                knownTotalLength = 0L
            )
        )
    }

    @Test
    fun computeRequestedRemaining_andLearnedUrlCache_behaveSafely() {
        val unset = C.LENGTH_UNSET.toLong()
        assertEquals(1500L, RangeFallbackHttpDataSource.computeRequestedRemaining(2000L, 500L, unset))
        assertEquals(400L, RangeFallbackHttpDataSource.computeRequestedRemaining(2000L, 500L, 400L))
        assertEquals(0L, RangeFallbackHttpDataSource.computeRequestedRemaining(2000L, 2500L, unset))

        assertEquals(RangeFallbackHttpDataSource.CHUNK_SIZE, RangeFallbackHttpDataSource.probeChunkLength(unset))
        assertEquals(
            RangeFallbackHttpDataSource.LARGE_CHUNK_SIZE,
            RangeFallbackHttpDataSource.probeChunkLength(unset, RangeFallbackHttpDataSource.LARGE_CHUNK_SIZE)
        )
        assertEquals(4096L, RangeFallbackHttpDataSource.probeChunkLength(4096L))

        for (i in 0..135) {
            RangeFallbackHttpDataSource.rememberBoundedUrl(
                "https://cdn.example.com/$i.mp4",
                1000L + i,
                RangeFallbackHttpDataSource.LARGE_CHUNK_SIZE
            )
        }
        assertEquals(1135L, RangeFallbackHttpDataSource.learnedTotalLength("https://cdn.example.com/135.mp4"))
        assertEquals(
            RangeFallbackHttpDataSource.LARGE_CHUNK_SIZE,
            RangeFallbackHttpDataSource.learnedChunkSize("https://cdn.example.com/135.mp4")
        )
    }
}
