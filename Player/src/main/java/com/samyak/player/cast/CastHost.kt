package com.samyak.player.cast

import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.mediarouter.app.MediaRouteButton

internal interface CastHost {
    val castBtn: MediaRouteButton
    val castStatusContainer: View
    val castStatusText: TextView
    val castVolumeContainer: View
    val castVolumeSeekBar: SeekBar
    val progressBar: View
    val isLiveStream: Boolean
    val channelName: String?
    val channelStreamUrl: String?
    val movieImageUrl: String?
    val currentLocalPositionMs: Long
    fun isHostAlive(): Boolean
    fun createBaseMediaItem(url: String): MediaItem
    fun pauseLocalPlayer()
    fun attachPlayerToView(target: Player?)
    fun resumeLocalPlayerAt(positionMs: Long)
    fun onCastIsPlayingChanged(isPlaying: Boolean)
    fun onCastReady(isPlaying: Boolean)
    fun onCastEnded()
    fun startProgressUpdates()
}
