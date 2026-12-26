package com.samyak.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Player4kTuningTest {

    @Test
    fun computeTargetBufferBytes_capsHeapSafelyAcrossDeviceClasses() {
        val mb = 1024 * 1024
        // Data saver stays lean
        assertEquals(16 * mb, PlayerActivity.computeTargetBufferBytes(512L * mb, isDataSaving = true))
        // Low-heap box (128 MB) hits 64 MB floor
        assertEquals(64 * mb, PlayerActivity.computeTargetBufferBytes(128L * mb, isDataSaving = false))
        // Standard largeHeap device (576 MB) gets 1/3 = 192 MB
        assertEquals(192 * mb, PlayerActivity.computeTargetBufferBytes(576L * mb, isDataSaving = false))
        // Mid-tier device (300 MB) gets 1/3 = 100 MB
        assertEquals(100 * mb, PlayerActivity.computeTargetBufferBytes(300L * mb, isDataSaving = false))
        // High-heap flagship (1024 MB) hits 192 MB cap
        assertEquals(192 * mb, PlayerActivity.computeTargetBufferBytes(1024L * mb, isDataSaving = false))
    }

    @Test
    fun shouldDisableRemoteThumbnailExtractor_detects4kAndQhdAndUnknownDimensions() {
        assertTrue(PlayerActivity.shouldDisableRemoteThumbnailExtractor(0, 0, "Movie", "https://cdn.example.com/stream"))
        assertTrue(PlayerActivity.shouldDisableRemoteThumbnailExtractor(3840, 2160, null, null))
        assertTrue(PlayerActivity.shouldDisableRemoteThumbnailExtractor(2560, 1440, null, null))
        assertTrue(
            PlayerActivity.shouldDisableRemoteThumbnailExtractor(
                1920, 1080, "Movie 2025 - 4K HDR", "https://cdn.example.com/movie.mkv"
            )
        )
        assertTrue(
            PlayerActivity.shouldDisableRemoteThumbnailExtractor(
                1920, 1080, null, "https://cdn.example.com/Movie.2025.2160p.WEB-DL.HEVC.mkv"
            )
        )
        assertTrue(
            PlayerActivity.shouldDisableRemoteThumbnailExtractor(
                1920, 1080, "UHD Remux", "https://cdn.example.com/stream"
            )
        )

        assertFalse(
            PlayerActivity.shouldDisableRemoteThumbnailExtractor(
                1920, 1080, "Movie - 1080p", "https://cdn.example.com/movie_1080p.mp4"
            )
        )
        assertFalse(
            PlayerActivity.shouldDisableRemoteThumbnailExtractor(
                1280, 720, "Channel HD", "https://cdn.example.com/live/720p.m3u8"
            )
        )
    }

    @Test
    fun computeProgressPollDelayMs_reducesMainThreadPollingWhenControlsHidden() {
        assertEquals(
            250L,
            PlayerActivity.computeProgressPollDelayMs(
                isPlaying = false,
                controllerVisible = true,
                nextEpisodeOverlayVisible = false
            )
        )
        assertEquals(
            100L,
            PlayerActivity.computeProgressPollDelayMs(
                isPlaying = true,
                controllerVisible = true,
                nextEpisodeOverlayVisible = false
            )
        )
        assertEquals(
            100L,
            PlayerActivity.computeProgressPollDelayMs(
                isPlaying = true,
                controllerVisible = false,
                nextEpisodeOverlayVisible = true
            )
        )
        assertEquals(
            500L,
            PlayerActivity.computeProgressPollDelayMs(
                isPlaying = true,
                controllerVisible = false,
                nextEpisodeOverlayVisible = false
            )
        )
    }
}
