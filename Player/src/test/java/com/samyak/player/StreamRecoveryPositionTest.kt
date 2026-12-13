package com.samyak.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamRecoveryPositionTest {
    private val recovery = StreamRecoveryPosition()
    private val episode = MockTimeline(durationMs = 600_000L)

    @Test
    fun sameEpisodeRecoverySurvivesAReplacementThatFailsBeforeReady() {
        episode.capture(positionMs = 120_000L)
        MockTimeline(durationMs = -1L).capture(positionMs = 0L)

        val request = checkNotNull(recovery.takePending())
        assertEquals(120_000L, request.positionMs)
        assertEquals(episode.durationMs, request.originalDurationMs)
        assertNull(episode.rejectionFor(request))
        assertNull(recovery.takePending())
    }

    @Test
    fun nearEndRecoveryPrefersOutstandingSeekOverOldPlaybackPosition() {
        recovery.seekRequested(episode.durationMs - 2_000L)
        episode.capture(positionMs = 200_000L)

        val request = checkNotNull(recovery.takePending())
        assertEquals(598_000L, request.positionMs)
        assertNull(episode.rejectionFor(request))
    }

    @Test
    fun recoveryUsesOnlyPlayerStateWhenWatchHistoryIsDisabled() {
        // The player calls this policy with the same inputs whether history is enabled or not.
        episode.capture(positionMs = 450_000L)
        assertEquals(450_000L, checkNotNull(recovery.takePending()).positionMs)
    }

    @Test
    fun incompatibleReplacementTimelineRejectsRecovery() {
        episode.capture(positionMs = 590_000L)
        val request = checkNotNull(recovery.takePending())
        assertEquals("outside_duration", MockTimeline(580_000L).rejectionFor(request))
        assertEquals("duration_mismatch", MockTimeline(620_000L).rejectionFor(request))
        assertEquals("unseekable", episode.copy(seekable = false).rejectionFor(request))
        assertEquals("dynamic_timeline", episode.copy(dynamic = true).rejectionFor(request))
        assertEquals("unknown_duration", MockTimeline(-1L).rejectionFor(request))
        assertNull(MockTimeline(602_000L).rejectionFor(request))
    }

    @Test
    fun newEpisodeCannotInheritPreviousRecoveryOrSeek() {
        episode.capture(positionMs = 130_000L)
        recovery.seekRequested(150_000L)
        recovery.clear()

        assertNull(recovery.takePending())
        assertNull(recovery.latestRequestedSeekMs)
        assertNull(recovery.capture(0L, episode.durationMs, dynamic = false))
    }

    @Test
    fun completedSeekDoesNotOverrideLaterPlaybackPosition() {
        recovery.seekRequested(100_000L)
        recovery.playbackProgressed()
        episode.capture(positionMs = 150_000L)
        assertEquals(150_000L, checkNotNull(recovery.takePending()).positionMs)
    }

    @Test
    fun repeatedReadyThenRecoverySeekErrorExhaustsSameStreamTarget() {
        val mirror = "https://fixture.invalid/mirror.mkv"
        val target = 598_000L
        episode.capture(target)
        repeat(2) {
            assertNull(recovery.reserveReplacement(mirror))
            val request = checkNotNull(recovery.takePending())
            assertNull(episode.rejectionFor(request))
            recovery.markRestoreRequested(request)
            // The mock replacement was READY at zero and then reports the seek target.
            // Neither observation is playback progress before the simulated source error.
            org.junit.Assert.assertFalse(recovery.confirmRecoveryPlayback(0L))
            org.junit.Assert.assertFalse(recovery.confirmRecoveryPlayback(target))
            episode.capture(0L)
        }
        assertEquals("stream_target_limit", recovery.reserveReplacement(mirror))
        assertEquals(target, recovery.pending?.positionMs)
    }

    @Test
    fun changingRefreshUrlsCannotResetEpisodeLimit() {
        episode.capture(320_000L)
        repeat(6) { index ->
            assertNull(recovery.reserveReplacement("https://fixture.invalid/mirror?refresh=$index"))
            recovery.markRestoreRequested(checkNotNull(recovery.takePending()))
            episode.capture(0L)
        }
        org.junit.Assert.assertTrue(recovery.isExhausted)
        assertEquals("episode_limit", recovery.reserveReplacement("https://fixture.invalid/new-mirror"))
    }

    @Test
    fun recoveredPlaybackProgressClearsRetryBudget() {
        val mirror = "https://fixture.invalid/mirror.mkv"
        episode.capture(120_000L)
        assertNull(recovery.reserveReplacement(mirror))
        recovery.markRestoreRequested(checkNotNull(recovery.takePending()))
        org.junit.Assert.assertFalse(recovery.confirmRecoveryPlayback(120_000L))
        org.junit.Assert.assertTrue(recovery.confirmRecoveryPlayback(120_150L))
        assertEquals(0, recovery.attemptCount)
        episode.capture(125_000L)
        assertNull(recovery.reserveReplacement(mirror))
        assertEquals(125_000L, recovery.pending?.positionMs)
    }

    @Test
    fun explicitZeroOverridesExistingWatchHistory() {
        recovery.seekRequested(0L)
        episode.capture(240_000L)
        assertEquals(0L, recovery.initialPosition { error("History must not be read during recovery") })
        assertEquals(0L, checkNotNull(recovery.takePending()).positionMs)
        assertEquals(240_000L, recovery.initialPosition { 240_000L })
    }

    @Test
    fun replacementUsesTransientPositionWhenHistoryIsDisabled() {
        episode.capture(240_000L)
        assertEquals(0L, recovery.initialPosition { 0L })
        val request = checkNotNull(recovery.takePending())
        assertEquals(240_000L, request.positionMs)
        assertNull(episode.rejectionFor(request))
    }

    private fun MockTimeline.capture(positionMs: Long) =
        recovery.capture(positionMs, durationMs, dynamic)

    private data class MockTimeline(
        val durationMs: Long,
        val seekable: Boolean = true,
        val dynamic: Boolean = false
    ) {
        fun rejectionFor(request: StreamRecoveryPosition.Request): String? =
            request.rejectionReason(durationMs, seekable, dynamic)
    }
}
