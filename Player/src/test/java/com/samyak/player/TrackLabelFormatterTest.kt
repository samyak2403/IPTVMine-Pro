package com.samyak.player

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackLabelFormatterTest {

    @Test
    fun `audio tracks with site watermark label show real language and channels`() {
        assertEquals(
            "Hindi (5.1)",
            TrackLabelFormatter.format("hi", "HDHub4u.Ag", channelCount = 6, trackIndex = 0, isAudio = true)
        )
        assertEquals(
            "English (5.1)",
            TrackLabelFormatter.format("eng", "HDHub4u.Ag", channelCount = 6, trackIndex = 1, isAudio = true)
        )
    }

    @Test
    fun `subtitle track with SDH and site watermark shows language with SDH`() {
        assertEquals(
            "English (SDH)",
            TrackLabelFormatter.format("en", "[SDH] HDHub4u.Ag", channelCount = 0, trackIndex = 0, isAudio = false)
        )
        assertEquals(
            "Hindi",
            TrackLabelFormatter.format("hin", "Vegamovies.NL", channelCount = 0, trackIndex = 1, isAudio = false)
        )
    }

    @Test
    fun `unknown language falls back to cleaned label or track index`() {
        assertEquals(
            "Director's Commentary (Stereo)",
            TrackLabelFormatter.format("und", "Director's Commentary", channelCount = 2, trackIndex = 0, isAudio = true)
        )
        assertEquals(
            "Track 2",
            TrackLabelFormatter.format(null, "HDHub4u.Ag", channelCount = 0, trackIndex = 1, isAudio = false)
        )
    }
}
