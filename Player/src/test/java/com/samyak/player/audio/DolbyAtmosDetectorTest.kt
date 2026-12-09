package com.samyak.player.audio

import androidx.media3.common.MimeTypes
import com.samyak.player.audio.DolbyAtmosDetector.AudioTrackDescriptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DolbyAtmosDetectorTest {

    @Test
    fun `strict Atmos track format matches only Atmos tracks and rejects plain AC3 or EAC3`() {
        assertTrue(DolbyAtmosDetector.isAtmosTrackFormat(MimeTypes.AUDIO_E_AC3_JOC, null, null))
        assertTrue(DolbyAtmosDetector.isAtmosTrackFormat(MimeTypes.AUDIO_AC4, "ac-4.02.01", "English (Dolby Atmos)"))
        assertTrue(DolbyAtmosDetector.isAtmosTrackFormat("audio/eac3", "ec+3.joc", null))
        assertTrue(DolbyAtmosDetector.isAtmosTrackFormat(MimeTypes.AUDIO_TRUEHD, null, "English Atmos 7.1"))

        assertFalse(DolbyAtmosDetector.isAtmosTrackFormat(MimeTypes.AUDIO_E_AC3, "ec-3", "English 5.1"))
        assertFalse(DolbyAtmosDetector.isAtmosTrackFormat(MimeTypes.AUDIO_AC3, "ac-3", "English 5.1"))
        assertFalse(DolbyAtmosDetector.isAtmosTrackFormat(MimeTypes.AUDIO_AAC, "mp4a.40.2", "Stereo"))
        assertFalse(DolbyAtmosDetector.isAtmosTrackFormat(MimeTypes.AUDIO_TRUEHD, null, "English 7.1"))
    }

    @Test
    fun `selected track helper inspects only selected audio track and gates on device support`() {
        val stereoSelectedTracks = listOf(
            AudioTrackDescriptor("1", MimeTypes.AUDIO_AAC, "mp4a.40.2", "en", null, isSelected = true),
            AudioTrackDescriptor("2", MimeTypes.AUDIO_E_AC3_JOC, "ec+3", "en", "English Dolby Atmos", isSelected = false)
        )
        assertNull(DolbyAtmosDetector.findSelectedAtmosTrackKey(stereoSelectedTracks))
        assertFalse(
            DolbyAtmosDetector.shouldShowDolbyAtmosBadge(
                DolbyAtmosDetector.findSelectedAtmosTrackKey(stereoSelectedTracks),
                isDeviceSupported = true
            )
        )

        val atmosSelectedTracks = listOf(
            AudioTrackDescriptor("1", MimeTypes.AUDIO_AAC, "mp4a.40.2", "en", null, isSelected = false),
            AudioTrackDescriptor("2", MimeTypes.AUDIO_E_AC3_JOC, "ec+3", "en", "English Dolby Atmos", isSelected = true)
        )
        val atmosKey = DolbyAtmosDetector.findSelectedAtmosTrackKey(atmosSelectedTracks)
        assertNotNull(atmosKey)
        assertEquals("2|audio/eac3-joc|ec+3|en|English Dolby Atmos", atmosKey)

        // Show badge ONLY when BOTH track is Atmos AND device supports Atmos
        assertTrue(DolbyAtmosDetector.shouldShowDolbyAtmosBadge(atmosKey, isDeviceSupported = true))
        assertFalse(DolbyAtmosDetector.shouldShowDolbyAtmosBadge(atmosKey, isDeviceSupported = false))
    }
}
