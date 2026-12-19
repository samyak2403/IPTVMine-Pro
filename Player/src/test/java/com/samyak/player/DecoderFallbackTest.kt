package com.samyak.player

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecoderFallbackTest {

    @Test
    fun videoDecoderFailure_switchesToFfmpegOnce_thenStops() {
        assertEquals(
            C.TRACK_TYPE_VIDEO,
            PlayerActivity.decideSoftwareDecoderFallback(
                rendererTrackType = C.TRACK_TYPE_VIDEO,
                videoIsFfmpeg = false,
                audioIsFfmpeg = false
            )
        )
        assertNull(
            PlayerActivity.decideSoftwareDecoderFallback(
                rendererTrackType = C.TRACK_TYPE_VIDEO,
                videoIsFfmpeg = true,
                audioIsFfmpeg = false
            )
        )
    }

    @Test
    fun audioDecoderFailure_switchesAudioToFfmpegOnce_independentlyOfVideo() {
        assertEquals(
            C.TRACK_TYPE_AUDIO,
            PlayerActivity.decideSoftwareDecoderFallback(
                rendererTrackType = C.TRACK_TYPE_AUDIO,
                videoIsFfmpeg = true,
                audioIsFfmpeg = false
            )
        )
        assertNull(
            PlayerActivity.decideSoftwareDecoderFallback(
                rendererTrackType = C.TRACK_TYPE_AUDIO,
                videoIsFfmpeg = true,
                audioIsFfmpeg = true
            )
        )
    }

    @Test
    fun unknownRendererFailure_triesVideoThenAudioBeforeGivingUp() {
        assertEquals(
            C.TRACK_TYPE_VIDEO,
            PlayerActivity.decideSoftwareDecoderFallback(
                rendererTrackType = null,
                videoIsFfmpeg = false,
                audioIsFfmpeg = false
            )
        )
        assertEquals(
            C.TRACK_TYPE_AUDIO,
            PlayerActivity.decideSoftwareDecoderFallback(
                rendererTrackType = null,
                videoIsFfmpeg = true,
                audioIsFfmpeg = false
            )
        )
        assertNull(
            PlayerActivity.decideSoftwareDecoderFallback(
                rendererTrackType = null,
                videoIsFfmpeg = true,
                audioIsFfmpeg = true
            )
        )
    }

    @Test
    fun ffmpegExtractorFallback_runsOnceWhenAvailableAndConfigured() {
        assertTrue(
            PlayerActivity.shouldTryFfmpegExtractorFallback(
                streamUrl = "https://example.com/stream.mkv",
                alreadyTried = false,
                hasDataSourceFactory = true,
                ffmpegAvailable = true
            )
        )
        assertFalse(
            PlayerActivity.shouldTryFfmpegExtractorFallback(
                streamUrl = "https://example.com/stream.mkv",
                alreadyTried = true,
                hasDataSourceFactory = true,
                ffmpegAvailable = true
            )
        )
        assertFalse(
            PlayerActivity.shouldTryFfmpegExtractorFallback(
                streamUrl = "",
                alreadyTried = false,
                hasDataSourceFactory = true,
                ffmpegAvailable = true
            )
        )
    }
}
