package com.samyak.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NextEpisodeAutoplayTest {
    @Test
    fun endedAdvancesWithoutACompletedCountdown() {
        // An ended player is not playing, even if its position is inside the countdown window.
        // Zero remaining time and unknown duration also have no active countdown.
        assertTrue(shouldAdvance(ended = true))
    }

    @Test
    fun playingCountdownCanAdvanceBeforeEnd() {
        assertTrue(shouldAdvance(countdownFinished = true))
        assertFalse(shouldAdvance())
    }

    @Test
    fun endedDoesNotAdvanceAgainAfterCountdownAttempt() {
        assertTrue(shouldAdvance(countdownFinished = true))
        assertFalse(shouldAdvance(ended = true, alreadyAttempted = true))
    }

    @Test
    fun resolutionInProgressBlocksBothTriggers() {
        assertFalse(shouldAdvance(ended = true, isResolving = true))
        assertFalse(shouldAdvance(countdownFinished = true, isResolving = true))
    }

    @Test
    fun priorAttemptBlocksFurtherAutomaticTriggersEvenAfterResolutionStops() {
        assertFalse(shouldAdvance(countdownFinished = true, alreadyAttempted = true))
        assertFalse(shouldAdvance(ended = true, alreadyAttempted = true))
    }

    private fun shouldAdvance(
        ended: Boolean = false,
        countdownFinished: Boolean = false,
        alreadyAttempted: Boolean = false,
        isResolving: Boolean = false
    ): Boolean = PlayerActivity.shouldAutoAdvanceNextEpisode(
        ended, countdownFinished, alreadyAttempted, isResolving
    )
}
