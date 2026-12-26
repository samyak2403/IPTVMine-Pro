package com.samyak.iptvminepro

import com.samyak.iptvminepro.ui.components.LANDSCAPE_CARD_RATIO
import com.samyak.iptvminepro.ui.components.PORTRAIT_CARD_RATIO
import com.samyak.iptvminepro.ui.components.SQUARE_CARD_RATIO
import com.samyak.iptvminepro.ui.components.resolveCardAspectRatio
import org.junit.Assert.assertEquals
import org.junit.Test

class MovieCardAspectRatioTest {

    @Test
    fun `resolveCardAspectRatio snaps intrinsic dimensions to landscape, square, and portrait`() {
        assertEquals(LANDSCAPE_CARD_RATIO, resolveCardAspectRatio(1280f, 720f), 0.001f)
        assertEquals(LANDSCAPE_CARD_RATIO, resolveCardAspectRatio(526f, 298f), 0.001f)
        assertEquals(SQUARE_CARD_RATIO, resolveCardAspectRatio(500f, 500f), 0.001f)
        assertEquals(PORTRAIT_CARD_RATIO, resolveCardAspectRatio(400f, 600f), 0.001f)
    }

    @Test
    fun `resolveCardAspectRatio falls back to valid hint or portrait default`() {
        assertEquals(LANDSCAPE_CARD_RATIO, resolveCardAspectRatio(0f, 0f, 16f / 9f), 0.001f)
        assertEquals(SQUARE_CARD_RATIO, resolveCardAspectRatio(0f, 0f, 1.0f), 0.001f)
        assertEquals(PORTRAIT_CARD_RATIO, resolveCardAspectRatio(0f, 0f, null), 0.001f)
        assertEquals(PORTRAIT_CARD_RATIO, resolveCardAspectRatio(0f, 0f, Float.NaN), 0.001f)
        assertEquals(PORTRAIT_CARD_RATIO, resolveCardAspectRatio(0f, 0f, -1f), 0.001f)
        assertEquals(PORTRAIT_CARD_RATIO, resolveCardAspectRatio(0f, 0f, 0f), 0.001f)
    }

    @Test
    fun `resolveCardAspectRatio prefers intrinsic size over hint`() {
        assertEquals(PORTRAIT_CARD_RATIO, resolveCardAspectRatio(400f, 600f, 16f / 9f), 0.001f)
        assertEquals(LANDSCAPE_CARD_RATIO, resolveCardAspectRatio(1280f, 720f, 0.7f), 0.001f)
    }
}
