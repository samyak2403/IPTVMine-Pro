package com.samyak.player.cast

import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.Player

internal class CastController(
    @Suppress("UNUSED_PARAMETER") activity: AppCompatActivity,
    private val host: CastHost
) {
    val isCasting: Boolean
        get() = false

    val activePlayer: Player?
        get() = null

    fun setup() {
        host.castBtn.visibility = View.GONE
    }

    fun loadMedia(@Suppress("UNUSED_PARAMETER") startPositionMs: Long) {}

    fun recordPosition(@Suppress("UNUSED_PARAMETER") positionMs: Long) {}

    fun cleanup() {}
}
