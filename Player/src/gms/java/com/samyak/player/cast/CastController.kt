package com.samyak.player.cast

import android.net.Uri
import android.util.Log
import android.view.View
import android.widget.SeekBar
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.media3.cast.CastPlayer
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.Cast
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.samyak.player.R

@OptIn(UnstableApi::class)
internal class CastController(
    private val activity: AppCompatActivity,
    private val host: CastHost
) {
    private var castContext: CastContext? = null
    private var castPlayer: CastPlayer? = null
    private var activeCastSession: CastSession? = null
    private var isCastingActive = false
    private var lastCastPositionMs = 0L
    private var castSessionManagerListener: SessionManagerListener<CastSession>? = null
    private var castVolumeListener: Cast.Listener? = null
    private var isUpdatingCastSeekBar = false

    val isCasting: Boolean
        get() = isCastingActive && castPlayer != null

    val activePlayer: Player?
        get() = if (isCastingActive) castPlayer else null

    fun setup() {
        try {
            if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(activity) != ConnectionResult.SUCCESS) {
                host.castBtn.visibility = View.GONE
                return
            }
        } catch (_: Exception) {
            host.castBtn.visibility = View.GONE
            return
        }

        host.castVolumeSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && !isUpdatingCastSeekBar) {
                    try {
                        activeCastSession?.volume = (progress / 100.0).coerceIn(0.0, 1.0)
                    } catch (e: Exception) {
                        Log.w(TAG, "Error setting Cast volume", e)
                    }
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        try {
            CastContext.getSharedInstance(activity, ContextCompat.getMainExecutor(activity))
                .addOnSuccessListener { ctx ->
                    if (!host.isHostAlive()) return@addOnSuccessListener
                    castContext = ctx
                    try {
                        CastButtonFactory.setUpMediaRouteButton(activity, host.castBtn)
                        host.castBtn.visibility = View.VISIBLE
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to bind MediaRouteButton", e)
                        host.castBtn.visibility = View.GONE
                    }

                    try {
                        castPlayer = CastPlayer.Builder(activity).build().apply {
                            addListener(object : Player.Listener {
                                override fun onIsPlayingChanged(isPlaying: Boolean) {
                                    if (isCastingActive) host.onCastIsPlayingChanged(isPlaying)
                                }

                                override fun onPlaybackStateChanged(state: Int) {
                                    if (!isCastingActive) return
                                    when (state) {
                                        Player.STATE_READY -> host.onCastReady(isPlaying)
                                        Player.STATE_BUFFERING -> host.progressBar.visibility = View.VISIBLE
                                        Player.STATE_ENDED -> host.onCastEnded()
                                        Player.STATE_IDLE -> host.progressBar.visibility = View.GONE
                                    }
                                }

                                override fun onPlayerError(error: PlaybackException) {
                                    if (isCastingActive) {
                                        host.progressBar.visibility = View.GONE
                                        Toast.makeText(
                                            activity,
                                            "Cast error: ${error.localizedMessage ?: "Unable to cast this stream"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            })
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to initialize CastPlayer", e)
                    }

                    val listener = object : SessionManagerListener<CastSession> {
                        override fun onSessionStarting(session: CastSession) {}
                        override fun onSessionStarted(session: CastSession, sessionId: String) {
                            onCastSessionConnected(session)
                        }
                        override fun onSessionStartFailed(session: CastSession, error: Int) {
                            onCastSessionDisconnected()
                        }
                        override fun onSessionEnding(session: CastSession) {}
                        override fun onSessionEnded(session: CastSession, error: Int) {
                            onCastSessionDisconnected()
                        }
                        override fun onSessionResuming(session: CastSession, sessionId: String) {}
                        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
                            onCastSessionConnected(session)
                        }
                        override fun onSessionResumeFailed(session: CastSession, error: Int) {
                            onCastSessionDisconnected()
                        }
                        override fun onSessionSuspended(session: CastSession, reason: Int) {
                            onCastSessionDisconnected()
                        }
                    }
                    castSessionManagerListener = listener
                    ctx.sessionManager.addSessionManagerListener(listener, CastSession::class.java)

                    ctx.sessionManager.currentCastSession?.takeIf { it.isConnected }?.let { current ->
                        onCastSessionConnected(current)
                    }
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Cast unavailable on this device: ${e.message}")
                    if (host.isHostAlive()) {
                        host.castBtn.visibility = View.GONE
                    }
                }
        } catch (e: Exception) {
            Log.w(TAG, "Cast initialization skipped: ${e.message}")
            host.castBtn.visibility = View.GONE
        }
    }

    fun loadMedia(startPositionMs: Long) {
        val cp = castPlayer ?: return
        val url = host.channelStreamUrl?.takeIf { it.isNotBlank() } ?: return
        val castStart = if (host.isLiveStream || startPositionMs <= 0L) C.TIME_UNSET else startPositionMs
        cp.setMediaItem(buildCastMediaItem(url), castStart)
        cp.prepare()
        cp.play()
    }

    fun recordPosition(positionMs: Long) {
        if (isCastingActive && positionMs > 0L) {
            lastCastPositionMs = positionMs
        }
    }

    private fun buildCastMediaItem(url: String): MediaItem {
        val baseItem = host.createBaseMediaItem(url)
        val mime = baseItem.localConfiguration?.mimeType ?: when {
            host.isLiveStream || url.contains(".m3u8", ignoreCase = true) -> MimeTypes.APPLICATION_M3U8
            url.contains(".mpd", ignoreCase = true) -> MimeTypes.APPLICATION_MPD
            else -> MimeTypes.VIDEO_MP4
        }
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(host.channelName ?: activity.getString(R.string.app_name))
        host.movieImageUrl?.let { artwork ->
            try {
                metaBuilder.setArtworkUri(Uri.parse(artwork))
            } catch (_: Exception) {
            }
        }
        return baseItem.buildUpon()
            .setMimeType(mime)
            .setMediaMetadata(metaBuilder.build())
            .build()
    }

    private fun onCastSessionConnected(session: CastSession) {
        if (!host.isHostAlive()) return
        val startPos = host.currentLocalPositionMs
        lastCastPositionMs = startPos
        host.pauseLocalPlayer()

        detachCastVolumeListener()
        activeCastSession = session
        isCastingActive = true

        val volListener = object : Cast.Listener() {
            override fun onVolumeChanged() {
                activity.runOnUiThread {
                    if (!host.isHostAlive() || !isCastingActive) return@runOnUiThread
                    val volPercent = ((activeCastSession?.volume ?: 0.5) * 100.0).toInt().coerceIn(0, 100)
                    isUpdatingCastSeekBar = true
                    host.castVolumeSeekBar.progress = volPercent
                    isUpdatingCastSeekBar = false
                }
            }
        }
        castVolumeListener = volListener
        try {
            session.addCastListener(volListener)
        } catch (_: Exception) {
        }

        val deviceName = session.castDevice?.friendlyName ?: "Cast Device"
        host.castStatusText.text = "Casting to $deviceName"
        host.castStatusContainer.visibility = View.VISIBLE
        host.castVolumeContainer.visibility = View.VISIBLE
        isUpdatingCastSeekBar = true
        host.castVolumeSeekBar.progress = (session.volume * 100.0).toInt().coerceIn(0, 100)
        isUpdatingCastSeekBar = false

        castPlayer?.let { cp ->
            host.attachPlayerToView(cp)
            loadMedia(startPos)
        }
        host.progressBar.visibility = View.GONE
        host.onCastIsPlayingChanged(true)
        host.startProgressUpdates()
    }

    private fun onCastSessionDisconnected() {
        val wasCasting = isCastingActive
        val resumePos = castPlayer?.currentPosition?.takeIf { it > 0L } ?: lastCastPositionMs
        detachCastVolumeListener()
        activeCastSession = null
        isCastingActive = false

        host.castStatusContainer.visibility = View.GONE
        host.castVolumeContainer.visibility = View.GONE

        if (!wasCasting || !host.isHostAlive()) return
        host.resumeLocalPlayerAt(resumePos)
    }

    private fun detachCastVolumeListener() {
        val listener = castVolumeListener ?: return
        try {
            activeCastSession?.removeCastListener(listener)
        } catch (_: Exception) {
        }
        castVolumeListener = null
    }

    fun cleanup() {
        detachCastVolumeListener()
        val sessionListener = castSessionManagerListener
        if (sessionListener != null) {
            try {
                castContext?.sessionManager?.removeSessionManagerListener(sessionListener, CastSession::class.java)
            } catch (_: Exception) {
            }
            castSessionManagerListener = null
        }
        try {
            castPlayer?.release()
        } catch (_: Exception) {
        }
        castPlayer = null
        activeCastSession = null
        isCastingActive = false
    }

    private companion object {
        private const val TAG = "CastController"
    }
}
