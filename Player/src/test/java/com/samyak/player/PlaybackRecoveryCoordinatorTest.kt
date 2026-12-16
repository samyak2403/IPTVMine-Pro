package com.samyak.player

import com.samyak.player.PlaybackNetworkState.Reachability
import com.samyak.player.PlaybackRecoveryCoordinator.Action
import com.samyak.player.PlaybackRecoveryCoordinator.Playback
import com.samyak.player.PlaybackRecoveryCoordinator.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRecoveryCoordinatorTest {
    private val policy = PlaybackRecoveryCoordinator(graceMs = 100, cooldownMs = 200, maxAttempts = 2)

    private fun route(name: String?, reachability: Reachability, time: Long) =
        policy.updateNetwork(PlaybackNetworkState.Snapshot(name, reachability), time)

    @Test
    fun startsOfflineAndRetriesOnlyAfterValidation() {
        route(null, Reachability.OFFLINE, 0)
        assertTrue(policy.hasNoDefault(Source.INTERNET))
        assertTrue(policy.shouldDeferFailure(Source.INTERNET, 5))
        assertEquals(95L, policy.decide(Source.INTERNET, Playback.FAILED, 5).delayMs)
        assertTrue(policy.decide(Source.INTERNET, Playback.FAILED, 100).offline)

        route("wifi", Reachability.UNKNOWN, 120)
        assertEquals(Action.NONE, policy.decide(Source.INTERNET, Playback.FAILED, 230).action)
        route("wifi", Reachability.UNVALIDATED, 240)
        assertTrue(policy.decide(Source.INTERNET, Playback.FAILED, 340).offline)
        route("wifi", Reachability.USABLE, 350)
        assertEquals(Action.RETRY, policy.decide(Source.INTERNET, Playback.FAILED, 450).action)
    }

    @Test
    fun healthyHandoffDoesNotRestartAndStalledHandoffRetriesOnce() {
        route("wifi", Reachability.USABLE, 0)
        route("cell", Reachability.USABLE, 10)
        assertEquals(Action.NONE, policy.decide(Source.INTERNET, Playback.HEALTHY, 110).action)
        // The existing buffer can hide a broken route for several seconds.
        assertEquals(100L, policy.decide(Source.INTERNET, Playback.BUFFERING, 5_000).delayMs)
        assertEquals(Action.RETRY, policy.decide(Source.INTERNET, Playback.BUFFERING, 5_100).action)
        assertEquals(Action.NONE, policy.decide(Source.INTERNET, Playback.BUFFERING, 5_101).action)
    }

    @Test
    fun duplicateAndStaleNetworkEventsDoNotChangeTheDefault() {
        val state = PlaybackNetworkState<String>()
        state.available("wifi")
        state.capabilities("wifi", internet = true, validated = true)
        state.available("wifi")
        assertEquals(Reachability.USABLE, state.snapshot.reachability)
        state.available("cell")
        state.lost("wifi")
        state.capabilities("wifi", internet = true, validated = true)
        assertEquals(PlaybackNetworkState.Snapshot("cell", Reachability.UNKNOWN), state.snapshot)
        state.capabilities("cell", internet = true, validated = false)
        assertEquals(Reachability.UNVALIDATED, state.snapshot.reachability)
        state.capabilities("cell", internet = false, validated = true)
        assertEquals(Reachability.UNVALIDATED, state.snapshot.reachability)
        state.capabilities("cell", internet = true, validated = true)
        assertEquals(Reachability.USABLE, state.snapshot.reachability)
    }

    @Test
    fun flappingAndDuplicateAttemptsShareEpisodeBudget() {
        route("wifi", Reachability.USABLE, 0)
        route("cell", Reachability.USABLE, 100)
        route("cell", Reachability.USABLE, 190)
        assertEquals(Action.RETRY, policy.decide(Source.INTERNET, Playback.FAILED, 200).action)
        assertEquals(199L, policy.decide(Source.INTERNET, Playback.FAILED, 201).delayMs)
        route(null, Reachability.OFFLINE, 210)
        route("wifi", Reachability.USABLE, 250)
        assertEquals(Action.RETRY, policy.decide(Source.INTERNET, Playback.FAILED, 400).action)
        route("cell", Reachability.USABLE, 500)
        assertEquals(Action.EXHAUSTED, policy.decide(Source.INTERNET, Playback.FAILED, 600).action)
    }

    @Test
    fun episodeChangeClearsHandoffAndBudgetAndStopDropsNetworkState() {
        route("wifi", Reachability.USABLE, 0)
        assertEquals(Action.RETRY, policy.decide(Source.INTERNET, Playback.FAILED, 100).action)
        route("cell", Reachability.USABLE, 150)
        policy.newEpisode()
        assertEquals(Action.NONE, policy.decide(Source.INTERNET, Playback.BUFFERING, 250).action)
        assertEquals(Action.RETRY, policy.decide(Source.INTERNET, Playback.FAILED, 250).action)
        route(null, Reachability.OFFLINE, 300)
        policy.stopObserving()
        assertFalse(policy.shouldDeferFailure(Source.INTERNET, 301))
        assertEquals(Action.NONE, policy.decide(Source.INTERNET, Playback.HEALTHY, 301).action)
    }

    @Test
    fun pausedOrLocalPlaybackDoesNotNeedAStallRestart() {
        route("wifi", Reachability.USABLE, 0)
        route("cell", Reachability.USABLE, 10)
        // A paused player which has not failed is not considered a buffering stall.
        assertEquals(Action.NONE, policy.decide(Source.INTERNET, Playback.HEALTHY, 110).action)
        route(null, Reachability.OFFLINE, 120)
        assertEquals(Action.NONE, policy.decide(Source.LOCAL, Playback.FAILED, 230).action)
        assertFalse(policy.shouldDeferFailure(Source.LOCAL, 230))
        assertFalse(policy.hasNoDefault(Source.LAN))
        assertFalse(policy.decide(Source.LAN, Playback.HEALTHY, 230).offline)
        route("lan", Reachability.UNVALIDATED, 300)
        assertFalse(policy.decide(Source.LAN, Playback.HEALTHY, 400).offline)
        assertTrue(policy.decide(Source.INTERNET, Playback.HEALTHY, 400).offline)
    }

    @Test
    fun failedPausedPlayerCanPrepareAndRetainTheMostRecentSeekIncludingZero() {
        val position = StreamRecoveryPosition()
        position.seekRequested(12_000L)
        position.seekRequested(0L)
        route(null, Reachability.OFFLINE, 0)
        route("wifi", Reachability.USABLE, 120)
        assertEquals(Action.RETRY, policy.decide(Source.INTERNET, Playback.FAILED, 220).action)
        assertEquals(0L, position.latestRequestedSeekMs)
        assertEquals(PlaybackRecoveryCoordinator.Seek.OUTSTANDING,
            PlaybackRecoveryCoordinator.seekForRetry(false, position.latestRequestedSeekMs))
        assertEquals(PlaybackRecoveryCoordinator.Seek.LIVE_EDGE,
            PlaybackRecoveryCoordinator.seekForRetry(true, position.latestRequestedSeekMs))
    }

    @Test
    fun replacingPlayerCancelsPendingStallWithoutRenewingBudget() {
        route("wifi", Reachability.USABLE, 0)
        assertEquals(Action.RETRY, policy.decide(Source.INTERNET, Playback.FAILED, 100).action)
        route("cell", Reachability.USABLE, 150)
        policy.sourceReplaced()
        assertEquals(Action.NONE, policy.decide(Source.INTERNET, Playback.BUFFERING, 300).action)
        assertEquals(Action.RETRY, policy.decide(Source.INTERNET, Playback.FAILED, 300).action)
        assertEquals(Action.EXHAUSTED, policy.decide(Source.INTERNET, Playback.FAILED, 500).action)
    }

    @Test
    fun localAndLanSourceClassificationDoesNotRequirePublicInternet() {
        assertEquals(Source.LOCAL, PlaybackRecoveryCoordinator.classify("content://downloads/23"))
        assertEquals(Source.LOCAL, PlaybackRecoveryCoordinator.classify("file:///sdcard/movie.mp4"))
        assertEquals(Source.LAN, PlaybackRecoveryCoordinator.classify("http://192.168.1.12/live"))
        assertEquals(Source.LAN, PlaybackRecoveryCoordinator.classify("http://tuner.local/live"))
        assertEquals(Source.LAN, PlaybackRecoveryCoordinator.classify("rtsp://[fd00::1]/live"))
        assertEquals(Source.INTERNET, PlaybackRecoveryCoordinator.classify("https://provider.example/live"))
    }
}
