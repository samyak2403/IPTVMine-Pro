package com.samyak.player

import com.samyak.player.EpisodeResolutionSession.Operation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeResolutionSessionTest {
    private val session = EpisodeResolutionSession()

    @Test
    fun lateCallbacksAfterEpisodeChangeCannotConsumeNewRequests() {
        for (operation in Operation.entries) {
            val outgoing = session.begin(operation)
            session.invalidateAll()
            val incoming = session.begin(operation)

            assertFalse(session.consume(operation, outgoing))
            assertTrue(session.consume(operation, incoming))
            assertFalse(session.consume(operation, incoming))
        }
    }

    @Test
    fun prefetchRemainsValidAcrossSameEpisodeMirrorChange() {
        val prefetch = session.begin(Operation.PREFETCH)
        val refresh = session.begin(Operation.REFRESH)

        // A mirror refresh has its own request slot and does not invalidate playback ownership.
        assertTrue(session.consume(Operation.REFRESH, refresh))
        assertTrue(session.consume(Operation.PREFETCH, prefetch))
    }

    @Test
    fun invalidatingPrefetchLeavesOtherOperationsValid() {
        val prefetch = session.begin(Operation.PREFETCH)
        val advance = session.begin(Operation.ADVANCE)
        session.invalidate(Operation.PREFETCH)

        assertFalse(session.consume(Operation.PREFETCH, prefetch))
        assertTrue(session.consume(Operation.ADVANCE, advance))
    }
}
