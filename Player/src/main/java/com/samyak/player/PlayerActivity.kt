package com.samyak.player

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Rational
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.media.AudioManager
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderManager
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderMode
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegMediaSourceFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegSubtitleExtractorsFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.withFfmpegSubtitles
import com.samyak.player.audio.DolbyAtmosDetector
import com.samyak.player.dns.DnsPreferenceManager
import com.samyak.player.drm.DrmConfig
import com.samyak.player.net.Http403RetryPlanner
import com.samyak.player.net.HttpSecurityUtils
import com.samyak.player.net.NetworkErrorUtils
import com.samyak.player.net.PlayerCookieJar
import com.samyak.player.net.RangeFallbackHttpDataSource
import com.samyak.player.net.SharedPlayerHttpClient
import com.samyak.player.net.StreamUrlParser
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DefaultDrmSessionManagerProvider
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.samyak.doubletapplayerview.DoubleTapPlayerView
import com.samyak.doubletapplayerview.youtube.YouTubeOverlay
import com.samyak.player.R
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL


@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    // ExoPlayer is built on the activity main looper.
    private val connectivityHandler = Handler(Looper.getMainLooper())
    private val connectivityRecovery = PlaybackRecoveryCoordinator()
    private val connectivityMonitor by lazy {
        PlaybackConnectivityMonitor(this, connectivityHandler) {
            connectivityRecovery.updateNetwork(it, SystemClock.elapsedRealtime())
            scheduleConnectivityRecovery()
        }
    }
    private val connectivityCheck = Runnable { evaluateConnectivityRecovery() }
    private lateinit var connectivityStatus: TextView
    private var playbackStarted = false
    private var ownsPlayback = false
    private var preparationGeneration = 0L
    private var deferredRecovery: DeferredRecovery? = null
    private var terminalNetworkError: PlaybackException? = null
    private var retryDeadlineMs: Long? = null
    private var lifecycleResumePosition: Long? = null

    private data class DeferredRecovery(
        val retry: () -> Unit,
        val exhausted: () -> Unit
    )

    private lateinit var playerView: DoubleTapPlayerView
    private lateinit var youtubeOverlay: YouTubeOverlay
    private lateinit var progressBar: ProgressBar
    private lateinit var errorTextView: TextView

    private val playerCookieJar by lazy { PlayerCookieJar() }

    private val playerOkHttpClient: OkHttpClient by lazy {
        SharedPlayerHttpClient.newPlaybackClient(
            dns = DnsPreferenceManager.getDns(applicationContext),
            cookieJar = playerCookieJar
        )
    }

    private val probeHttpClient: OkHttpClient by lazy {
        playerOkHttpClient.newBuilder()
            .callTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    // YouTube-style seek bar with image preview
    private var youtubeTimeBar: com.samyak.iptvminetimebar.YouTubeTimeBar? = null
    private var youtubeTimeBarPreview: com.samyak.iptvminetimebar.YouTubeTimeBarPreview? = null
    private val seekThumbnailProvider = SeekThumbnailProvider()
    private val pixelCopyHandler = Handler(Looper.getMainLooper())
    private var pixelCopyInFlight = false
    private var lastPixelCopyMs = 0L
    private var thumbnailIntervalMs = THUMBNAIL_INTERVAL_MS
    private var isUserScrubbing = false


    // Brightness and volume gesture controls
    private lateinit var brightnessControlPanel: LinearLayout
    private lateinit var brightnessProgressBar: ProgressBar
    private lateinit var brightnessText: TextView
    private lateinit var volumeControlPanel: LinearLayout
    private lateinit var volumeProgressBar: ProgressBar
    private lateinit var volumeText: TextView
    private lateinit var swipeGestureDetector: GestureDetector
    private var volumeAccumulator = 0f
    private var isScrolling = false
    private val hidePanelsHandler = Handler(Looper.getMainLooper())
    private val hidePanelsRunnable = Runnable {
        brightnessControlPanel.visibility = View.GONE
        volumeControlPanel.visibility = View.GONE
    }
    private lateinit var backBtn: ImageButton
    private lateinit var playPauseBtn: ImageButton
    private lateinit var fullScreenBtn: ImageButton
    private lateinit var lockBtn: ImageButton
    private lateinit var unlockBtn: ImageButton
    private var isScreenLocked = false
    private val lockOverlayHandler = Handler(Looper.getMainLooper())
    private val hideUnlockBtnRunnable = Runnable {
        if (::unlockBtn.isInitialized) unlockBtn.visibility = View.GONE
    }
    private lateinit var prevEpisodeCenterBtn: ImageButton
    private lateinit var prevBtn: ImageButton
    private lateinit var nextBtn: ImageButton
    private lateinit var nextEpisodeCenterBtn: ImageButton
    private lateinit var nextEpisodeBtn: ImageButton
    private lateinit var nextEpisodeOverlay: View
    private lateinit var nextEpisodeFillProgress: ProgressBar
    private lateinit var nextEpisodeText: TextView
    private var hasAutoPlayedNextEpisode = false
    private lateinit var dolbyAtmosBadge: View
    private val dolbyAtmosHandler = Handler(Looper.getMainLooper())
    private val hideDolbyAtmosRunnable = Runnable { hideDolbyAtmosBadgeAnimated() }
    private var lastAnnouncedAtmosTrackKey: String? = null
    private lateinit var videoTitle: TextView
    private lateinit var videoSubtitle: TextView
    private lateinit var videoTitleChevron: ImageView
    private lateinit var titleContainer: View
    private lateinit var moreBtn: ImageButton
    private lateinit var exoLiveText: TextView
    private lateinit var topController: LinearLayout
    private lateinit var bottomController: LinearLayout
    private lateinit var videoQualityBtn: ImageButton
    private lateinit var lockAction: View
    private lateinit var fitAction: View
    private lateinit var fitLabel: TextView
    private lateinit var speedAction: View
    private lateinit var speedLabel: TextView
    private lateinit var sidePanelOverlay: View
    private lateinit var sidePanelScroll: View
    private lateinit var sidePanelContent: LinearLayout
    private lateinit var bottomSubtitleAction: View
    private lateinit var episodesAction: View
    private lateinit var nextEpisodeAction: View
    private lateinit var bottomQualityAction: View
    private lateinit var qualityLabel: TextView
    private lateinit var pipAction: View

    private var channelName: String? = null
    private var channelStreamUrl: String? = null
    private var playbackPosition = 0L
    private val streamRecovery = StreamRecoveryPosition()
    private val episodeResolution = EpisodeResolutionSession()
    private var hasRetriedPositionReset = false
    private var isFullScreen = false
    private var playWhenReady = true
    private var playbackState = Player.STATE_IDLE

    private var currentScaleMode = SCALE_MODE_FIT
    private var progressBarHandler: Handler? = null
    private var progressBarRunnable: Runnable? = null
    private var isLiveStream = false
    private val supportedFormats = mutableMapOf<String, String>()
    private var isTvMode = false
    private var controllerHideHandler: Handler? = null
    private var controllerHideRunnable: Runnable? = null
    private val TV_CONTROLLER_TIMEOUT = 5000L
    private val TV_SEEK_INCREMENT = 10000L

    // Picture-in-Picture
    private var isInPipMode = false
    private var pipReceiver: BroadcastReceiver? = null

    // Player listener reference for proper cleanup
    private var playerListener: Player.Listener? = null
    private var exoProgressView: View? = null
    private var exoPositionView: View? = null
    private var exoDurationView: View? = null

    // Track selector for quality control
    private var trackSelector: DefaultTrackSelector? = null
    private var decoderManager: DecoderManager? = null
    private var mediaDataSourceFactory: androidx.media3.datasource.DataSource.Factory? = null
    private var hasTriedFfmpegExtractorFallback = false
    private var isDataSavingEnabled = false

    // Next-episode playback state.
    private var episodeList: ArrayList<EpisodeItem> = arrayListOf()
    private var currentEpisodeIndex: Int = -1
    private var providerUrl: String? = null
    private var scraperValue: String? = null
    private var isResolvingNextEpisode = false
    private var streamCandidates: ArrayList<StreamOption> = arrayListOf()
    private var currentStreamIndex = 0
    private var qualityChoices: ArrayList<QualityChoice> = arrayListOf()
    private var currentQualityIndex = -1
    private var isSwitchingQuality = false
    private var triedHeaderWorkaround = false
    private val attemptedHeaderSignatures = HashSet<String>()
    private var hasRefreshedCurrentStream = false
    private var isRefreshingCurrentStream = false
    private var hasTriedNetworkReset = false
    private var prefetchedEpisodeIndex: Int = -1
    private var prefetchedEpisodeLink: String? = null
    private var prefetchedEpisodeStreams: ArrayList<StreamOption>? = null
    private var isPrefetchingNextEpisode = false
    private val episodeThumbCache = android.util.LruCache<String, android.graphics.Bitmap>(24)
    private var requestHeaders: Map<String, String> = emptyMap()
    private var requestUserAgent: String? = null
    private var activeDrmConfig: DrmConfig? = null
    private var currentProgramTitle: String? = null

    // Cascading format-retry state. Used when ExoPlayer cannot recognize the
    // container of an extension-less IPTV stream (ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED).
    // We re-prepare the stream forcing each known MIME type until one plays.
    private var formatRetryIndex = -1
    private val formatRetryMimeTypes: List<String?> by lazy {
        listOf(
            "application/x-mpegURL",        // HLS - most common for IPTV
            "video/mp2t",                   // raw MPEG-TS
            "application/dash+xml",         // DASH
            "application/vnd.ms-sstr+xml",  // SmoothStreaming
            "video/mp4",                    // progressive MP4
            null                            // auto-detect (last resort)
        )
    }

    companion object {
        private const val TAG = "PlayerActivity"
        private const val CONNECTIVITY_RETRY_TIMEOUT_MS = 10_000L
        private const val INCREMENT_MILLIS = 5000L
        private const val NEXT_EPISODE_OVERLAY_THRESHOLD_MS = 10_000L
        private const val NEXT_EPISODE_PREFETCH_THRESHOLD_MS = 120_000L
        private const val THUMBNAIL_INTERVAL_MS = 10_000L
        private const val MAX_PREFETCH_FRAMES = 160L
        private const val PREVIEW_CAPTURE_WIDTH = 320
        private const val CHROME_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        private const val SCALE_MODE_FIT = 0
        private const val SCALE_MODE_FILL = 1
        private const val SCALE_MODE_ZOOM = 2
        private const val DOLBY_ATMOS_BADGE_DURATION_MS = 3500L
        private val HIGH_RES_HINT_REGEX = Regex("(?i)(?:^|[^a-z0-9])(4k|2160p|uhd)(?:[^a-z0-9]|$)")

        internal fun shouldDisableRemoteThumbnailExtractor(
            videoWidth: Int,
            videoHeight: Int,
            streamLabel: String?,
            streamUrl: String?
        ): Boolean {
            // Defer remote HTTP thumbnail extraction until real video dimensions are known
            // so 4K streams without a URL/title tag never race on startup.
            if (videoWidth <= 0 || videoHeight <= 0) return true
            if (videoWidth >= 2560 || videoHeight >= 1440) return true
            if (!streamLabel.isNullOrBlank() && HIGH_RES_HINT_REGEX.containsMatchIn(streamLabel)) return true
            if (!streamUrl.isNullOrBlank() && HIGH_RES_HINT_REGEX.containsMatchIn(streamUrl)) return true
            return false
        }

        internal fun computeTargetBufferBytes(maxHeapBytes: Long, isDataSaving: Boolean): Int {
            if (isDataSaving) return 16 * 1024 * 1024
            val thirdHeap = maxHeapBytes / 3L
            val minBytes = 64L * 1024L * 1024L
            val maxBytes = 192L * 1024L * 1024L
            return thirdHeap.coerceIn(minBytes, maxBytes).toInt()
        }

        internal fun computeProgressPollDelayMs(
            isPlaying: Boolean,
            controllerVisible: Boolean,
            nextEpisodeOverlayVisible: Boolean
        ): Long = when {
            !isPlaying -> 250L
            controllerVisible || nextEpisodeOverlayVisible -> 100L
            else -> 500L
        }

        internal fun isPlaylistLikeUrl(url: String): Boolean {
            val pathLower = url.substringBefore('?').substringBefore('#').lowercase()
            return pathLower.endsWith(".m3u8") || pathLower.endsWith(".m3u") || pathLower.endsWith(".mpd")
        }

        internal fun isExplicitWafChallenge(
            headers: Map<String, String>,
            body: String
        ): Boolean {
            val cfMitigated = headers.entries.firstOrNull {
                it.key.equals("cf-mitigated", ignoreCase = true)
            }?.value
            if (!cfMitigated.isNullOrBlank() && cfMitigated.contains("challenge", ignoreCase = true)) {
                return true
            }
            val lower = body.take(8_192).lowercase()
            return lower.contains("<title>just a moment") ||
                lower.contains("just a moment...</title>") ||
                lower.contains("attention required! | cloudflare") ||
                lower.contains("/cdn-cgi/challenge-platform/") ||
                lower.contains("window._cf_chl_opt") ||
                lower.contains("enable javascript and cookies to continue") ||
                lower.contains("cf-browser-verification") ||
                lower.contains("ddos-guard")
        }

        internal fun shouldDeferProbeForbiddenToRangeFallback(
            statusCode: Int,
            isPlaylistUrl: Boolean,
            isExplicitWafChallenge: Boolean,
            contentTypeLower: String = ""
        ): Boolean {
            if (statusCode != 403 || isPlaylistUrl || isExplicitWafChallenge) return false
            val isTextOrErrorBody = contentTypeLower.contains("html") ||
                contentTypeLower.startsWith("text/") ||
                contentTypeLower.contains("json") ||
                contentTypeLower.contains("xml")
            return !isTextOrErrorBody
        }

        internal fun shouldRetryMedia3LoadError(statusCode: Int): Boolean =
            statusCode !in setOf(401, 403, 404, 410, 429, 509)

        internal fun extractDiagnosticSnippet(body: String, maxLen: Int = 120): String {
            if (body.isBlank()) return ""
            val titleMatch = Regex("(?is)<title[^>]*>(.*?)</title>").find(body)
            val raw = titleMatch?.groupValues?.getOrNull(1) ?: body
            return raw
                .replace(Regex("https?://\\S+"), "<url>")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(maxLen)
        }

        internal fun shouldRetryProbeWithoutRange(
            statusCode: Int,
            isPlaylistUrl: Boolean,
            includeRange: Boolean
        ): Boolean = includeRange && !isPlaylistUrl &&
            (statusCode == 400 || statusCode == 401 || statusCode == 403 || statusCode == 405 || statusCode == 416)

        internal fun classifyProbeResponse(
            statusCode: Int,
            contentType: String,
            headers: Map<String, String>,
            bytes: ByteArray,
            bytesRead: Int,
            isPlaylistUrl: Boolean,
            includeRange: Boolean
        ): ProbeResult {
            val contentTypeLower = contentType.lowercase()
            val head = if (bytesRead > 0) String(bytes, 0, bytesRead, Charsets.ISO_8859_1) else ""
            val headTrim = head.trimStart()
            val headLower = headTrim.lowercase()
            val isBinaryMediaType = contentTypeLower.startsWith("video/") ||
                contentTypeLower.startsWith("audio/") ||
                contentTypeLower.contains("octet-stream")
            val isWafChallenge = isExplicitWafChallenge(headers = headers, body = head)

            if (statusCode == 401 || statusCode == 403) {
                if (!includeRange && shouldDeferProbeForbiddenToRangeFallback(
                        statusCode = statusCode,
                        isPlaylistUrl = isPlaylistUrl,
                        isExplicitWafChallenge = isWafChallenge,
                        contentTypeLower = contentTypeLower
                    )
                ) {
                    return ProbeResult.UNKNOWN
                }
                return ProbeResult.FORBIDDEN
            }

            if ((statusCode == 200 || statusCode == 503) && isWafChallenge) {
                return ProbeResult.FORBIDDEN
            }

            when {
                contentTypeLower.contains("mpegurl") || contentTypeLower.contains("vnd.apple.mpegurl") -> return ProbeResult.HLS
                contentTypeLower.contains("dash+xml") -> return ProbeResult.DASH
                contentTypeLower.contains("mp2t") -> return ProbeResult.TS
                contentTypeLower.startsWith("video/mp4") || contentTypeLower.startsWith("audio/mp4") -> return ProbeResult.MP4
                (contentTypeLower.startsWith("text/html") || contentTypeLower.contains("xhtml")) &&
                    (headLower.startsWith("<!doctype html") || headLower.startsWith("<html") ||
                        headLower.contains("<head") || headLower.contains("<body")) -> return ProbeResult.HTML
            }

            if (bytesRead > 0) {
                if (headTrim.startsWith("#EXTM3U")) return ProbeResult.HLS
                if (headLower.startsWith("<mpd") || headLower.contains("urn:mpeg:dash:schema")) return ProbeResult.DASH
                if (headLower.startsWith("<!doctype html") || headLower.startsWith("<html")) return ProbeResult.HTML
                if (bytes[0] == 0x47.toByte() && bytesRead > 188 && bytes[188] == 0x47.toByte()) return ProbeResult.TS
                if (bytesRead > 8 && bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
                    bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()
                ) return ProbeResult.MP4
            }

            val isLimitOrErrorPayload = !isBinaryMediaType && (
                headLower.contains("daily_limit_exceeded") ||
                    headLower.contains("daily limit") ||
                    headLower.contains("limit exceeded") ||
                    headLower.contains("download limit") ||
                    headLower.contains("too many requests") ||
                    headLower.contains("rate limit") ||
                    headLower.contains("quota exceeded") ||
                    headLower.contains("bandwidth limit") ||
                    (contentTypeLower.contains("json") && headLower.contains("\"message\"") &&
                        (headLower.contains("limit") || headLower.contains("error")))
                )

            if (isLimitOrErrorPayload || statusCode == 429 || statusCode == 509) {
                return ProbeResult.HTML
            }

            if (statusCode >= 400 &&
                (headLower.startsWith("<!doctype html") || headLower.startsWith("<html") ||
                    contentTypeLower.startsWith("text/") || contentTypeLower.contains("json") || isLimitOrErrorPayload)
            ) {
                return ProbeResult.HTML
            }

            return ProbeResult.UNKNOWN
        }

        internal fun selectRefreshedStreamCandidates(
            candidates: List<StreamOption>,
            failedUrl: String?,
            failedSignature: String
        ): List<StreamOption> {
            val usable = candidates.filterNot {
                it.url.isBlank() ||
                    it.url.contains("pixeldrain", ignoreCase = true) ||
                    it.url.contains("pdrain", ignoreCase = true)
            }
            if (usable.isEmpty()) return emptyList()
            val differentUrl = usable.filter { it.url != failedUrl }
            val sameUrlNewHeaders = usable.filter {
                it.url == failedUrl &&
                    Http403RetryPlanner.signatureOf(it.headers ?: emptyMap(), null) != failedSignature
            }
            return differentUrl + sameUrlNewHeaders
        }

        // PiP Actions
        private const val ACTION_PIP_PLAY = "com.samyak2403.iptvmine.PIP_PLAY"
        private const val ACTION_PIP_PAUSE = "com.samyak2403.iptvmine.PIP_PAUSE"
        private const val PIP_REQUEST_CODE = 101

        internal fun shouldAutoAdvanceNextEpisode(
            ended: Boolean,
            countdownFinished: Boolean,
            alreadyAttempted: Boolean,
            isResolving: Boolean
        ): Boolean = !alreadyAttempted && !isResolving && (ended || countdownFinished)

        /**
         * Determines which track type should fall back to FFmpeg after a decoder error,
         * or null when the failing track is already using FFmpeg.
         */
        internal fun decideSoftwareDecoderFallback(
            rendererTrackType: Int?,
            videoIsFfmpeg: Boolean,
            audioIsFfmpeg: Boolean
        ): Int? = when (rendererTrackType) {
            C.TRACK_TYPE_VIDEO -> if (!videoIsFfmpeg) C.TRACK_TYPE_VIDEO else null
            C.TRACK_TYPE_AUDIO -> if (!audioIsFfmpeg) C.TRACK_TYPE_AUDIO else null
            else -> when {
                !videoIsFfmpeg -> C.TRACK_TYPE_VIDEO
                !audioIsFfmpeg -> C.TRACK_TYPE_AUDIO
                else -> null
            }
        }

        internal fun shouldTryFfmpegExtractorFallback(
            streamUrl: String?,
            alreadyTried: Boolean,
            hasDataSourceFactory: Boolean,
            ffmpegAvailable: Boolean
        ): Boolean = !alreadyTried &&
            hasDataSourceFactory &&
            ffmpegAvailable &&
            !streamUrl.isNullOrBlank()

        /**
         * Checks whether the device hardware/platform decoders support HEVC Main 10 (10-bit).
         */
        @JvmStatic
        fun isHevcMain10Supported(): Boolean {
            return try {
                val codecs = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
                codecs.any { info ->
                    !info.isEncoder &&
                    info.supportedTypes.any { it.equals("video/hevc", ignoreCase = true) } &&
                    try {
                        info.getCapabilitiesForType("video/hevc")?.profileLevels?.any {
                            it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
                        } == true
                    } catch (e: Exception) {
                        false
                    }
                }
            } catch (e: Exception) {
                false
            }
        }

        fun start(
            context: Context,
            name: String,
            streamUrl: String,
            headers: Map<String, String>? = null,
            watchHistoryEnabled: Boolean = false,
            movieLink: String? = null,
            movieImage: String? = null,
            providerUrl: String? = null,
            scraperValue: String? = null,
            episodes: ArrayList<EpisodeItem>? = null,
            episodeIndex: Int = -1,
            streamFallbacks: ArrayList<StreamOption>? = null,
            qualityChoices: ArrayList<QualityChoice>? = null,
            qualityIndex: Int = -1,
            drmConfig: DrmConfig? = null,
            currentProgram: String? = null
        ) {
            val intent = Intent(context, PlayerActivity::class.java).apply {
                putExtra("channel_name", name)
                putExtra("channel_stream_url", streamUrl)
                putExtra("watch_history_enabled", watchHistoryEnabled)
                putExtra("movie_link", movieLink)
                putExtra("movie_image", movieImage)
                putExtra("provider_url", providerUrl)
                putExtra("scraper_value", scraperValue)
                if (!currentProgram.isNullOrBlank()) {
                    putExtra("channel_program", currentProgram)
                }
                if (drmConfig != null) {
                    putExtra("drm_config", drmConfig as android.os.Parcelable)
                }
                if (episodes != null && episodes.isNotEmpty()) {
                    putExtra("episodes", episodes)
                    putExtra("episode_index", episodeIndex)
                }
                if (streamFallbacks != null && streamFallbacks.isNotEmpty()) {
                    putExtra("stream_fallbacks", streamFallbacks)
                }
                if (qualityChoices != null && qualityChoices.isNotEmpty()) {
                    putExtra("quality_choices", qualityChoices)
                    putExtra("quality_index", qualityIndex)
                }
                if (headers != null) {
                    val bundle = Bundle()
                    for ((k, v) in headers) {
                        bundle.putString(k, v)
                    }
                    putExtra("channel_headers", bundle)
                }
            }
            context.startActivity(intent)
        }
    }

    private fun normalizeUrl(url: String): String {
        val trimmed = url.trim()
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("file:/", ignoreCase = true) ||
            trimmed.startsWith("content:/", ignoreCase = true) ||
            trimmed.startsWith("/") -> trimmed
            !trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true) &&
            !trimmed.startsWith("rtmp://", ignoreCase = true) &&
            trimmed.isNotEmpty() -> "https://$trimmed"
            else -> trimmed
        }
    }

    private fun extractIntentHeaders(intent: Intent?): HashMap<String, String> {
        val headersMap = HashMap<String, String>()
        intent?.getBundleExtra("channel_headers")?.let { b ->
            for (k in b.keySet()) b.getString(k)?.let { headersMap[k] = it }
        }
        return headersMap
    }

    private fun writeIntentHeaders(targetIntent: Intent?, headers: Map<String, String>?) {
        if (targetIntent == null) return
        if (!headers.isNullOrEmpty()) {
            val bundle = Bundle()
            for ((k, v) in headers) bundle.putString(k, v)
            targetIntent.putExtra("channel_headers", bundle)
        } else {
            targetIntent.removeExtra("channel_headers")
        }
    }

    private fun mergeStreamUrlAndHeaders(
        rawUrl: String,
        baseHeaders: Map<String, String>?
    ): Pair<String, HashMap<String, String>> {
        val parsed = StreamUrlParser.splitUrlAndHeaders(rawUrl)
        val merged = LinkedHashMap<String, String>()
        val seenLower = HashMap<String, String>()
        fun putCaseInsensitive(rawKey: String, rawValue: String) {
            val pair = if (rawKey.equals("User-Agent", ignoreCase = true)) {
                HttpSecurityUtils.sanitizeUserAgent(rawValue)?.let { "User-Agent" to it }
            } else {
                HttpSecurityUtils.sanitizeHeaderEntry(rawKey, rawValue)
            } ?: return
            if (pair.second.isEmpty()) return
            val lower = pair.first.lowercase()
            seenLower[lower]?.let { prev -> merged.remove(prev) }
            seenLower[lower] = pair.first
            merged[pair.first] = pair.second
        }
        baseHeaders?.forEach { (k, v) -> putCaseInsensitive(k, v) }
        parsed.headers.forEach { (k, v) -> putCaseInsensitive(k, v) }
        return normalizeUrl(parsed.url) to HashMap(merged)
    }

    private fun normalizeStreamOption(option: StreamOption): StreamOption {
        val (cleanUrl, mergedHeaders) = mergeStreamUrlAndHeaders(option.url, option.headers)
        return StreamOption(cleanUrl, mergedHeaders, option.label)
    }

    private fun parseIntentData(intent: Intent?) {
        connectivityRecovery.newEpisode()
        lifecycleResumePosition = null
        playWhenReady = true
        streamRecovery.clear()
        hasAutoPlayedNextEpisode = false
        isResolvingNextEpisode = false
        channelName = intent?.getStringExtra("channel_name")
        currentProgramTitle = intent?.getStringExtra("channel_program")
        activeDrmConfig = if (intent != null) {
            IntentCompat.getParcelableExtra(intent, "drm_config", DrmConfig::class.java)
        } else {
            null
        }
        val initialHeaders = extractIntentHeaders(intent)
        val rawUrl = intent?.getStringExtra("channel_stream_url")
        if (rawUrl != null) {
            val (cleanUrl, mergedHeaders) = mergeStreamUrlAndHeaders(rawUrl, initialHeaders)
            channelStreamUrl = cleanUrl
            intent?.putExtra("channel_stream_url", cleanUrl)
            writeIntentHeaders(intent, mergedHeaders)
        } else {
            channelStreamUrl = null
        }

        // Next-episode playlist + alternate stream mirrors.
        providerUrl = intent?.getStringExtra("provider_url")
        scraperValue = intent?.getStringExtra("scraper_value")
        currentEpisodeIndex = intent?.getIntExtra("episode_index", -1) ?: -1
        @Suppress("UNCHECKED_CAST", "DEPRECATION")
        val eps = intent?.getSerializableExtra("episodes") as? ArrayList<EpisodeItem>
        episodeList = eps ?: arrayListOf()
        @Suppress("UNCHECKED_CAST", "DEPRECATION")
        val qChoices = intent?.getSerializableExtra("quality_choices") as? ArrayList<QualityChoice>
        qualityChoices = qChoices ?: arrayListOf()
        currentQualityIndex = intent?.getIntExtra("quality_index", -1) ?: -1
        isSwitchingQuality = false
        @Suppress("UNCHECKED_CAST", "DEPRECATION")
        val fallbacks = intent?.getSerializableExtra("stream_fallbacks") as? ArrayList<StreamOption>
        streamCandidates = ArrayList((fallbacks ?: emptyList()).map(::normalizeStreamOption))
        if (streamCandidates.isEmpty() && !channelStreamUrl.isNullOrBlank()) {
            streamCandidates.add(StreamOption(channelStreamUrl!!, extractIntentHeaders(intent)))
        }

        // Filter out Pixeldrain links so they are not used
        val filteredCandidates = ArrayList(streamCandidates.filterNot {
            it.url.contains("pixeldrain", ignoreCase = true) || it.url.contains("pdrain", ignoreCase = true)
        })
        if (filteredCandidates.isNotEmpty()) {
            streamCandidates = filteredCandidates
            val matchedIndex = channelStreamUrl?.let { cur ->
                filteredCandidates.indexOfFirst { it.url == cur }
            } ?: -1
            if (matchedIndex >= 0) {
                currentStreamIndex = matchedIndex
                if (extractIntentHeaders(intent).isEmpty() && !filteredCandidates[matchedIndex].headers.isNullOrEmpty()) {
                    writeIntentHeaders(intent, filteredCandidates[matchedIndex].headers)
                }
            } else {
                currentStreamIndex = 0
                val first = streamCandidates[0]
                channelStreamUrl = first.url
                intent?.putExtra("channel_stream_url", first.url)
                if (!first.headers.isNullOrEmpty()) {
                    writeIntentHeaders(intent, first.headers)
                }
            }
        } else {
            currentStreamIndex = 0
        }
        triedHeaderWorkaround = false
        attemptedHeaderSignatures.clear()
        hasRefreshedCurrentStream = false
        isRefreshingCurrentStream = false
        hasTriedNetworkReset = false
        clearPrefetchedNextEpisode()
        clearPrefetchedNextEpisode()
        playbackPosition = 0L
        hasRetriedPositionReset = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        episodeResolution.invalidateAll()
        Log.d(TAG, "onNewIntent received with new stream intent")
        try {
            try {
                decoderManager?.detach()
            } catch (e: Exception) {
                Log.e(TAG, "Error detaching decoder manager", e)
            }
            decoderManager = null
            stopProgressBarUpdates()
            releasePlayer()
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing old player in onNewIntent", e)
        }

        setIntent(intent)
        parseIntentData(intent)

        if (channelStreamUrl.isNullOrBlank()) {
            Log.e(TAG, "No valid channel stream url received in onNewIntent")
            showError("Invalid stream link: empty or blank")
            return
        }

        errorTextView.visibility = View.GONE
        progressBar.visibility = View.VISIBLE
        channelName?.let {
            if (it.isNotEmpty()) {
                videoTitle.text = it
                videoTitle.isSelected = true
            }
        }

        if (ownsPlayback) setupPlayer()
        if (::nextEpisodeAction.isInitialized) nextEpisodeAction.isEnabled = true
        updateNextEpisodeButtonVisibility()
        updateTopSubtitle()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyEdgeToEdgeCutoutMode()
        setContentView(R.layout.activity_player)

        parseIntentData(intent)

        // Detect TV mode
        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as android.app.UiModeManager
        isTvMode = uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

        initializeSupportedFormats()
        initializeViews()

        if (channelStreamUrl.isNullOrBlank()) {
            Log.e(TAG, "No valid channel stream url received")
            showError("Invalid stream link: empty or blank")
            return
        }

        setupBackButton()
        setupFullScreenButton()
        setupPlayPauseButton()
        setupNavigationButtons()

        isFullScreen = true
        // Don't change orientation on TV - it's always landscape
        if (!isTvMode) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        setupFullscreenWithNotch()
        updateFullscreenButtonIcon()

        channelName?.let {
            if (it.isNotEmpty()) {
                videoTitle.text = it
                videoTitle.isSelected = true
            }
        }
        updateTopSubtitle()

        // Setup TV-specific features
        if (isTvMode) {
            setupTvNavigation()
            setupTvControllerAutoHide()
        }

        // Setup PiP receiver
        setupPipReceiver()
    }

    private fun initializeViews() {
        playerView = findViewById(R.id.playerView)
        youtubeOverlay = findViewById(R.id.youtube_overlay)
        progressBar = findViewById(R.id.progressBar)
        errorTextView = findViewById(R.id.errorTextView)
        connectivityStatus = findViewById(R.id.connectivityStatus)
        nextEpisodeOverlay = findViewById(R.id.nextEpisodeOverlay)
        nextEpisodeFillProgress = findViewById(R.id.nextEpisodeFillProgress)
        nextEpisodeText = findViewById(R.id.nextEpisodeText)
        nextEpisodeOverlay.setOnClickListener { playNextEpisode() }
        sidePanelOverlay = findViewById(R.id.sidePanelOverlay)
        sidePanelScroll = findViewById(R.id.sidePanelScroll)
        sidePanelContent = findViewById(R.id.sidePanelContent)
        sidePanelOverlay.setOnClickListener { hideSidePanelOverlay() }
        dolbyAtmosBadge = findViewById(R.id.dolbyAtmosBadge)
        unlockBtn = findViewById(R.id.unlockBtn)
        unlockBtn.setOnClickListener { toggleScreenLock(false) }

        // Volume and brightness control overlays
        brightnessControlPanel = findViewById(R.id.brightness_control_panel)
        brightnessProgressBar = findViewById(R.id.brightness_progressbar)
        brightnessText = findViewById(R.id.brightness_text)
        volumeControlPanel = findViewById(R.id.volume_control_panel)
        volumeProgressBar = findViewById(R.id.volume_progressbar)
        volumeText = findViewById(R.id.volume_text)

        setupSwipeGestures()

        backBtn = playerView.findViewById(R.id.backBtn)
        playPauseBtn = playerView.findViewById(R.id.playPauseBtn)
        fullScreenBtn = playerView.findViewById(R.id.fullScreenBtn)
        lockBtn = playerView.findViewById(R.id.lockBtn)
        lockAction = playerView.findViewById(R.id.lockAction)
        lockAction.setOnClickListener { toggleScreenLock(true) }
        fitAction = playerView.findViewById(R.id.fitAction)
        fitLabel = playerView.findViewById(R.id.fitLabel)
        speedAction = playerView.findViewById(R.id.speedAction)
        speedLabel = playerView.findViewById(R.id.speedLabel)
        speedAction.setOnClickListener { showPlaybackSpeedDialog() }
        bottomSubtitleAction = playerView.findViewById(R.id.bottomSubtitleAction)
        bottomSubtitleAction.setOnClickListener { showSubtitleTrackSelector() }
        episodesAction = playerView.findViewById(R.id.episodesAction)
        episodesAction.setOnClickListener { showEpisodesSelector() }
        nextEpisodeAction = playerView.findViewById(R.id.nextEpisodeAction)
        bottomQualityAction = playerView.findViewById(R.id.bottomQualityAction)
        qualityLabel = playerView.findViewById(R.id.qualityLabel)
        pipAction = playerView.findViewById(R.id.pipAction)

        prevEpisodeCenterBtn = playerView.findViewById(R.id.prevEpisodeCenterBtn)
        prevBtn = playerView.findViewById(R.id.prevBtn)
        nextBtn = playerView.findViewById(R.id.nextBtn)
        nextEpisodeCenterBtn = playerView.findViewById(R.id.nextEpisodeCenterBtn)
        nextEpisodeBtn = playerView.findViewById(R.id.nextEpisodeBtn)
        videoTitle = playerView.findViewById(R.id.videoTitle)
        videoSubtitle = playerView.findViewById(R.id.videoSubtitle)
        videoTitleChevron = playerView.findViewById(R.id.videoTitleChevron)
        titleContainer = playerView.findViewById(R.id.titleContainer)
        titleContainer.setOnClickListener {
            if (episodeList.isNotEmpty()) showEpisodesSelector()
        }
        moreBtn = playerView.findViewById(R.id.moreBtn)
        moreBtn.setOnClickListener { showMoreOptionsMenu(it) }
        exoLiveText = playerView.findViewById(R.id.exo_live_text)
        topController = playerView.findViewById(R.id.topController)
        bottomController = playerView.findViewById(R.id.bottomController)
        videoQualityBtn = playerView.findViewById(R.id.videoQualityBtn)

        // Enable the scrubber handle on the YouTube-style time bar (hidden by default)
        setupYouTubeTimeBar()

        // Setup PiP button
        setupPipButton()

        // Setup video quality button
        setupVideoQualityButton()

        // Hide unnecessary buttons on TV
        if (isTvMode) {
            fitAction.visibility = View.GONE
        }

        applyApplePressFeedback(
            backBtn, moreBtn, prevEpisodeCenterBtn, prevBtn, playPauseBtn, nextBtn, nextEpisodeCenterBtn,
            lockAction, fitAction, speedAction, bottomSubtitleAction, episodesAction,
            nextEpisodeAction, bottomQualityAction, pipAction
        )

        updateScaleMode()
    }

    /**
     * Wires the [com.samyak.iptvminetimebar.YouTubeTimeBar] and its image preview into the player.
     * The time bar is auto-bound by Media3 via the shared `exo_progress` id; here we enable the
     * scrubber handle and connect the preview popup that shows a thumbnail + timestamp on seek.
     */
    private fun setupYouTubeTimeBar() {
        youtubeTimeBar = playerView.findViewById(androidx.media3.ui.R.id.exo_progress)
        youtubeTimeBarPreview = playerView.findViewById(R.id.youtube_preview)

        youtubeTimeBar?.showScrubber()

        val preview = youtubeTimeBarPreview ?: return
        youtubeTimeBar?.timeBarPreview(preview)

        // Drive seeking explicitly so the bar always controls playback, regardless of how Media3
        // binds a custom TimeBar. While the user drags we stop pushing playback position to the
        // bar (see updateProgressBar) so the scrubber follows the finger, and seek on release.
        youtubeTimeBar?.addListener(object : androidx.media3.ui.TimeBar.OnScrubListener {
            override fun onScrubStart(timeBar: androidx.media3.ui.TimeBar, position: Long) {
                isUserScrubbing = true
                playerView.showController()
            }

            override fun onScrubMove(timeBar: androidx.media3.ui.TimeBar, position: Long) {
                isUserScrubbing = true
                playerView.showController()
            }

            override fun onScrubStop(
                timeBar: androidx.media3.ui.TimeBar,
                position: Long,
                canceled: Boolean
            ) {
                isUserScrubbing = false
                if (!canceled) {
                    val p = activePlaybackPlayer()
                    val dur = p?.duration ?: C.TIME_UNSET
                    val safePos = if (dur > 0 && dur != C.TIME_UNSET) {
                        position.coerceIn(0L, (dur - 2000L).coerceAtLeast(0L))
                    } else {
                        position.coerceAtLeast(0L)
                    }
                    p?.let { requestPlaybackSeek(it, safePos) }
                }
            }
        })

        // No chapter data for IPTV/VOD content, so just show the timestamp under the thumbnail.
        preview.useTitle(false)
        preview.durationPerFrame(thumbnailIntervalMs)
        preview.previewListener(object : com.samyak.iptvminetimebar.YouTubeTimeBarPreview.Listener {
            override fun loadThumbnail(imageView: android.widget.ImageView, position: Long) {
                if (isHighResCurrentStream()) {
                    captureCurrentVideoFrame(imageView)
                    return
                }
                seekThumbnailProvider.loadThumbnail(
                    imageView,
                    position,
                    thumbnailIntervalMs
                ) { iv -> captureCurrentVideoFrame(iv) }
            }
        })
    }

    private fun isHighResCurrentStream(): Boolean {
        val size = player?.videoSize
        val activeQualityLabel = qualityChoices.getOrNull(currentQualityIndex)?.label
            ?: streamCandidates.getOrNull(currentStreamIndex)?.label
            ?: channelName
        return shouldDisableRemoteThumbnailExtractor(
            videoWidth = size?.width ?: 0,
            videoHeight = size?.height ?: 0,
            streamLabel = activeQualityLabel,
            streamUrl = channelStreamUrl
        )
    }

    /**
     * Once the duration is known, sizes the thumbnail grid so the whole movie is covered by a
     * bounded number of frames, then prefetches them in the background so scrubbing is instant.
     */
    private fun prepareThumbnailGrid() {
        val p = player ?: return
        val dur = p.duration
        if (isLiveStream || dur == C.TIME_UNSET || dur <= 0) return

        thumbnailIntervalMs = (dur / MAX_PREFETCH_FRAMES).coerceAtLeast(THUMBNAIL_INTERVAL_MS)
        youtubeTimeBarPreview?.durationPerFrame(thumbnailIntervalMs)

        // Prefetching opens a second connection and a second hardware decoder. Skip it for
        // Data Saver or 4K/QHD streams so playback keeps full bandwidth and smooth frame pacing.
        if (isHighResCurrentStream()) {
            seekThumbnailProvider.cancelPrefetch()
        } else if (!isDataSavingEnabled) {
            seekThumbnailProvider.startPrefetch(dur, thumbnailIntervalMs)
        }
    }

    /**
     * Captures the currently rendered video frame and shows it in [imageView]. This guarantees the
     * seek preview always displays a real image, even for HLS/live sources where per-position frame
     * extraction isn't possible. Throttled so rapid scrubbing doesn't spam the GPU copy.
     */
    private fun captureCurrentVideoFrame(imageView: android.widget.ImageView) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (pixelCopyInFlight || now - lastPixelCopyMs < 150L) return

        val surface = playerView.videoSurfaceView ?: return
        try {
            val width = surface.width
            val height = surface.height
            if (width <= 0 || height <= 0) return

            // Downscale the capture so we never allocate a full 1080p+ bitmap on every scrub tick
            // (that churns memory and can OOM). PixelCopy scales the surface into the dest bitmap.
            val targetWidth = width.coerceAtMost(PREVIEW_CAPTURE_WIDTH)
            val targetHeight = (height.toLong() * targetWidth / width).toInt().coerceAtLeast(1)

            when (surface) {
                is android.view.SurfaceView -> {
                    val holderSurface = surface.holder?.surface
                    if (holderSurface == null || !holderSurface.isValid) return
                    val bmp = android.graphics.Bitmap.createBitmap(
                        targetWidth, targetHeight, android.graphics.Bitmap.Config.ARGB_8888
                    )
                    pixelCopyInFlight = true
                    lastPixelCopyMs = now
                    android.view.PixelCopy.request(surface, bmp, { result ->
                        pixelCopyInFlight = false
                        if (result == android.view.PixelCopy.SUCCESS && !isDestroyed && !isFinishing) {
                            imageView.setImageBitmap(bmp)
                        }
                    }, pixelCopyHandler)
                }
                is android.view.TextureView -> {
                    lastPixelCopyMs = now
                    surface.getBitmap(targetWidth, targetHeight)?.let { imageView.setImageBitmap(it) }
                }
                else -> { /* unsupported surface type */ }
            }
        } catch (e: Exception) {
            pixelCopyInFlight = false
            Log.d(TAG, "Current-frame capture failed: ${e.message}")
        }
    }

    /**
     * Builds the HTTP header map used for off-screen frame extraction. Mirrors the headers
     * ExoPlayer plays with (custom request headers + a User-Agent) so the extra connection that
     * [MediaMetadataRetriever] opens isn't rejected with a 403 by Vega/IPTV hosts.
     */
    private fun buildThumbnailHeaders(): Map<String, String> {
        val map = HashMap<String, String>()
        map.putAll(requestHeaders)
        if (!map.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
            map["User-Agent"] = requestUserAgent ?: CHROME_USER_AGENT
        }
        return map
    }

    private fun setupPipButton() {
        if (!::pipAction.isInitialized) return
        // Hide PiP button on TV (not supported)
        if (isTvMode) {
            pipAction.visibility = View.GONE
            return
        }

        // Check if PiP is supported
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            pipAction.visibility = View.VISIBLE
            pipAction.setOnClickListener {
                enterPipMode()
            }
        } else {
            pipAction.visibility = View.GONE
        }
    }

    private fun activePlaybackPlayer(): Player? = player

    private fun toggleScreenLock(locked: Boolean) {
        isScreenLocked = locked
        playerView.useController = !locked
        playerView.isDoubleTapEnabled = !locked
        if (locked) {
            hideSidePanelOverlay(immediate = true)
            playerView.hideController()
            brightnessControlPanel.visibility = View.GONE
            volumeControlPanel.visibility = View.GONE
            showUnlockButtonBriefly()
        } else {
            lockOverlayHandler.removeCallbacks(hideUnlockBtnRunnable)
            if (::unlockBtn.isInitialized) unlockBtn.visibility = View.GONE
            playerView.showController()
        }
    }

    private fun showUnlockButtonBriefly() {
        if (!::unlockBtn.isInitialized) return
        lockOverlayHandler.removeCallbacks(hideUnlockBtnRunnable)
        unlockBtn.visibility = View.VISIBLE
        lockOverlayHandler.postDelayed(hideUnlockBtnRunnable, 3000L)
    }

    private fun updateDolbyAtmosBadge(tracks: Tracks?) {
        if (!::dolbyAtmosBadge.isInitialized || tracks == null) {
            hideDolbyAtmosBadgeImmediate()
            return
        }
        val selectedAtmosKey = DolbyAtmosDetector.getSelectedAtmosTrackKey(tracks)
        val isSupported = DolbyAtmosDetector.isDeviceDolbyAtmosSupported(this)
        if (DolbyAtmosDetector.shouldShowDolbyAtmosBadge(selectedAtmosKey, isSupported)) {
            if (selectedAtmosKey != lastAnnouncedAtmosTrackKey) {
                lastAnnouncedAtmosTrackKey = selectedAtmosKey
                showDolbyAtmosBadgeAnimated()
            }
        } else {
            lastAnnouncedAtmosTrackKey = null
            hideDolbyAtmosBadgeImmediate()
        }
    }

    private fun showDolbyAtmosBadgeAnimated() {
        dolbyAtmosHandler.removeCallbacks(hideDolbyAtmosRunnable)
        dolbyAtmosBadge.animate().cancel()
        val slideOffsetPx = 12f * resources.displayMetrics.density
        dolbyAtmosBadge.alpha = 0f
        dolbyAtmosBadge.translationY = -slideOffsetPx
        dolbyAtmosBadge.visibility = View.VISIBLE
        dolbyAtmosBadge.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(300L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        dolbyAtmosHandler.postDelayed(hideDolbyAtmosRunnable, DOLBY_ATMOS_BADGE_DURATION_MS)
    }

    private fun hideDolbyAtmosBadgeAnimated() {
        if (!::dolbyAtmosBadge.isInitialized || dolbyAtmosBadge.visibility != View.VISIBLE) return
        val slideOffsetPx = 8f * resources.displayMetrics.density
        dolbyAtmosBadge.animate().cancel()
        dolbyAtmosBadge.animate()
            .alpha(0f)
            .translationY(-slideOffsetPx)
            .setDuration(320L)
            .withEndAction {
                dolbyAtmosBadge.visibility = View.GONE
            }
            .start()
    }

    private fun hideDolbyAtmosBadgeImmediate() {
        dolbyAtmosHandler.removeCallbacks(hideDolbyAtmosRunnable)
        if (!::dolbyAtmosBadge.isInitialized) return
        dolbyAtmosBadge.animate().cancel()
        dolbyAtmosBadge.visibility = View.GONE
    }

    private fun getAvailableAudioTracks(): List<Pair<Int, String>> =
        getTracksOfType(C.TRACK_TYPE_AUDIO, isAudio = true)

    private fun getTracksOfType(trackType: Int, isAudio: Boolean): List<Pair<Int, String>> {
        val tracks = mutableListOf<Pair<Int, String>>()
        var flatIndex = 0
        player?.currentTracks?.groups?.forEachIndexed { groupIndex, group ->
            if (group.type == trackType) {
                for (trackIndex in 0 until group.length) {
                    val format = group.getTrackFormat(trackIndex)
                    val trackName = TrackLabelFormatter.format(
                        languageCode = format.language,
                        rawLabel = format.label,
                        channelCount = format.channelCount,
                        trackIndex = flatIndex,
                        isAudio = isAudio
                    )
                    tracks.add(Pair(groupIndex, trackName))
                    flatIndex++
                }
            }
        }
        return tracks
    }

    private fun showAudioTrackSelector() {
        showSubtitleAndAudioOverlay()
    }

    private fun getCurrentAudioTrackIndex(): Int {
        var currentIndex = 0
        player?.currentTracks?.groups?.forEachIndexed { groupIndex, group ->
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (trackIndex in 0 until group.length) {
                    if (group.isTrackSelected(trackIndex)) {
                        return currentIndex
                    }
                    currentIndex++
                }
            }
        }
        return 0
    }

    private fun selectAudioTrack(trackIndex: Int) {
        player?.let { exoPlayer ->
            var currentIndex = 0
            exoPlayer.currentTracks.groups.forEachIndexed { groupIndex, group ->
                if (group.type == C.TRACK_TYPE_AUDIO) {
                    for (i in 0 until group.length) {
                        if (currentIndex == trackIndex) {
                            trackSelector?.setParameters(
                                trackSelector!!.buildUponParameters()
                                    .setOverrideForType(
                                        TrackSelectionOverride(group.mediaTrackGroup, i)
                                    )
                            )
                            val trackName = getAvailableAudioTracks().getOrNull(trackIndex)?.second ?: "Track ${trackIndex + 1}"
                            Toast.makeText(this, "Audio: $trackName", Toast.LENGTH_SHORT).show()
                            return
                        }
                        currentIndex++
                    }
                }
            }
        }
    }

    private fun updateSubtitleButtonVisibility() {
        val subtitleTrackCount = player?.let { getAvailableSubtitleTracks().size } ?: 0
        if (::bottomSubtitleAction.isInitialized) {
            bottomSubtitleAction.alpha = if (subtitleTrackCount > 0) 1.0f else 0.65f
        }
    }

    private fun getAvailableSubtitleTracks(): List<Pair<Int, String>> =
        getTracksOfType(C.TRACK_TYPE_TEXT, isAudio = false)

    private fun getCurrentSubtitleTrackIndex(): Int {
        val parameters = trackSelector?.parameters ?: return 0
        if (parameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) {
            return 0 // "Off"
        }
        var currentIndex = 1 // 0 is "Off"
        player?.currentTracks?.groups?.forEachIndexed { groupIndex, group ->
            if (group.type == C.TRACK_TYPE_TEXT) {
                for (trackIndex in 0 until group.length) {
                    if (group.isTrackSelected(trackIndex)) {
                        return currentIndex
                    }
                    currentIndex++
                }
            }
        }
        return 0 // Default to "Off" if none is selected
    }

    private fun showSubtitleTrackSelector() {
        showSubtitleAndAudioOverlay()
    }

    private fun showSubtitleAndAudioOverlay() {
        if (!::sidePanelOverlay.isInitialized || !::sidePanelContent.isInitialized) return
        val density = resources.displayMetrics.density
        val subtitleTracks = getAvailableSubtitleTracks()
        val audioTracks = getAvailableAudioTracks()

        showSidePanelOverlay(
            desiredWidthDp = 460,
            startPaddingDp = 76,
            topPaddingDp = 28,
            gravity = android.view.Gravity.TOP
        ) { container ->
            val columns = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.TOP
            }

            val subtitleCol = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                orientation = LinearLayout.VERTICAL
            }
            val audioCol = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (16 * density).toInt()
                }
                orientation = LinearLayout.VERTICAL
            }

            var firstSelected: View? = null

            fun populateSubtitleColumn() {
                subtitleCol.removeAllViews()
                subtitleCol.addView(createSidePanelHeader("Subtitle"))
                val selectedIndex = getCurrentSubtitleTrackIndex()
                val offItem = createSidePanelItem("Turn off", selectedIndex == 0) {
                    selectSubtitleTrack(-1)
                    populateSubtitleColumn()
                }
                if (selectedIndex == 0 && firstSelected == null) firstSelected = offItem
                subtitleCol.addView(offItem)

                subtitleTracks.forEachIndexed { idx, (_, name) ->
                    val isSelected = selectedIndex == idx + 1
                    val item = createSidePanelItem(name, isSelected) {
                        selectSubtitleTrack(idx)
                        populateSubtitleColumn()
                    }
                    if (isSelected && firstSelected == null) firstSelected = item
                    subtitleCol.addView(item)
                }
            }

            fun populateAudioColumn() {
                audioCol.removeAllViews()
                audioCol.addView(createSidePanelHeader("Audio"))
                if (audioTracks.isEmpty()) {
                    audioCol.addView(
                        createSidePanelItem("Default", isSelected = false, enabled = false) {}
                    )
                    return
                }
                val selectedIndex = getCurrentAudioTrackIndex()
                audioTracks.forEachIndexed { idx, (_, name) ->
                    val isSelected = selectedIndex == idx
                    val item = createSidePanelItem(name, isSelected) {
                        selectAudioTrack(idx)
                        populateAudioColumn()
                    }
                    if (isSelected && firstSelected == null) firstSelected = item
                    audioCol.addView(item)
                }
            }

            populateSubtitleColumn()
            populateAudioColumn()
            columns.addView(subtitleCol)
            columns.addView(audioCol)
            container.addView(columns)
            firstSelected
        }
    }

    private fun selectSubtitleTrack(trackIndex: Int) {
        player?.let { exoPlayer ->
            val builder = trackSelector?.buildUponParameters() ?: return
            if (trackIndex < 0) {
                // "Off" selected
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                trackSelector?.setParameters(builder)
                Toast.makeText(this, "Subtitles: Off", Toast.LENGTH_SHORT).show()
            } else {
                var currentIndex = 0
                exoPlayer.currentTracks.groups.forEachIndexed { groupIndex, group ->
                    if (group.type == C.TRACK_TYPE_TEXT) {
                        for (i in 0 until group.length) {
                            if (currentIndex == trackIndex) {
                                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(
                                        TrackSelectionOverride(group.mediaTrackGroup, i)
                                    )
                                trackSelector?.setParameters(builder)
                                val trackName = getAvailableSubtitleTracks().getOrNull(trackIndex)?.second ?: "Track ${trackIndex + 1}"
                                Toast.makeText(this, "Subtitles: $trackName", Toast.LENGTH_SHORT).show()
                                return
                            }
                            currentIndex++
                        }
                    }
                }
            }
        }
    }

    private data class VideoQualityOption(
        val group: Tracks.Group,
        val trackIndex: Int,
        val height: Int,
        val bitrate: Int,
        val label: String
    )

    private fun setupVideoQualityButton() {
        bottomQualityAction.setOnClickListener {
            showVideoQualitySelector()
        }
    }

    private fun updateVideoQualityButtonVisibility() {
        val qualityCount = maxOf(
            getAvailableVideoQualities().size,
            qualityChoices.size,
            streamCandidates.size
        )
        if (::bottomQualityAction.isInitialized) {
            bottomQualityAction.alpha = if (qualityCount > 1) 1.0f else 0.65f
        }
    }

    private fun getAvailableVideoQualities(): List<VideoQualityOption> {
        val rawTracks = mutableListOf<Triple<Tracks.Group, Int, androidx.media3.common.Format>>()
        player?.currentTracks?.groups?.forEach { group ->
            if (group.type == C.TRACK_TYPE_VIDEO) {
                for (trackIndex in 0 until group.length) {
                    if (group.isTrackSupported(trackIndex)) {
                        rawTracks.add(Triple(group, trackIndex, group.getTrackFormat(trackIndex)))
                    }
                }
            }
        }
        val heightCounts = rawTracks.groupingBy { it.third.height }.eachCount()
        return rawTracks.mapIndexed { index, (group, trackIndex, format) ->
            val height = format.height.coerceAtLeast(0)
            val bitrate = format.bitrate.coerceAtLeast(0)
            val hasDuplicateHeight = height > 0 && (heightCounts[height] ?: 0) > 1
            val label = when {
                height > 0 && hasDuplicateHeight && bitrate > 0 -> "${height}p (${formatBitrate(bitrate)})"
                height > 0 -> "${height}p"
                bitrate > 0 -> formatBitrate(bitrate)
                else -> "Quality ${index + 1}"
            }
            VideoQualityOption(group, trackIndex, height, bitrate, label)
        }.sortedWith(compareByDescending<VideoQualityOption> { it.height }.thenByDescending { it.bitrate })
    }

    private fun formatBitrate(bitrate: Int): String {
        return if (bitrate >= 1_000_000) {
            String.format(java.util.Locale.US, "%.1f Mbps", bitrate / 1_000_000.0)
        } else {
            "${bitrate / 1_000} kbps"
        }
    }

    private fun getCurrentVideoQualityIndex(qualities: List<VideoQualityOption>): Int {
        val overrides = trackSelector?.parameters?.overrides ?: return 0
        val matchedIndex = qualities.indexOfFirst { option ->
            overrides[option.group.mediaTrackGroup]?.trackIndices?.contains(option.trackIndex) == true
        }
        return if (matchedIndex >= 0) matchedIndex + 1 else 0
    }

    private fun showVideoQualitySelector() {
        val qualities = getAvailableVideoQualities()
        val hasAdaptiveVariants = qualities.size > 1
        val hasProviderChoices = qualityChoices.size > 1
        val hasMirrorChoices = streamCandidates.size > 1

        if (qualities.isEmpty() && !hasProviderChoices && !hasMirrorChoices) {
            Toast.makeText(this, "No video qualities available", Toast.LENGTH_SHORT).show()
            return
        }

        val currentAdaptiveIndex = getCurrentVideoQualityIndex(qualities)
        val activeAutoLabel = qualities.firstOrNull { it.group.isTrackSelected(it.trackIndex) }?.label
        val autoLabel = when {
            isDataSavingEnabled -> "Auto (Data Saver)"
            activeAutoLabel != null -> "Auto ($activeAutoLabel)"
            else -> "Auto"
        }
        val panelWidthDp = if (hasProviderChoices) 340 else 280
        val startPadDp = if (hasProviderChoices) 48 else 56

        showSidePanelOverlay(
            desiredWidthDp = panelWidthDp,
            startPaddingDp = startPadDp,
            topPaddingDp = 28,
            gravity = android.view.Gravity.TOP
        ) { container ->
            val panelView = layoutInflater.inflate(
                R.layout.layout_quality_side_panel,
                container,
                false
            ) as LinearLayout
            var selectedView: View? = null

            fun addOption(label: String, isSelected: Boolean, onClick: () -> Unit) {
                val item = createSidePanelItem(label, isSelected, textSizeSp = 17f, onClick = onClick)
                if (isSelected && selectedView == null) selectedView = item
                panelView.addView(item)
            }

            if (hasAdaptiveVariants) {
                addOption(autoLabel, currentAdaptiveIndex == 0) {
                    selectVideoQuality(0, qualities)
                    hideSidePanelOverlay()
                }
                qualities.forEachIndexed { index, option ->
                    addOption(option.label, currentAdaptiveIndex == index + 1) {
                        selectVideoQuality(index + 1, qualities)
                        hideSidePanelOverlay()
                    }
                }
            }

            if (hasProviderChoices) {
                if (hasAdaptiveVariants) {
                    panelView.addView(createSidePanelHeader("Stream Quality"))
                }
                qualityChoices.forEachIndexed { index, choice ->
                    addOption(choice.label, index == currentQualityIndex) {
                        hideSidePanelOverlay()
                        if (index != currentQualityIndex) {
                            switchProviderQuality(index)
                        }
                    }
                }
            } else if (!hasAdaptiveVariants && hasMirrorChoices) {
                streamCandidates.forEachIndexed { index, option ->
                    val label = option.label ?: "Source ${index + 1}"
                    addOption(label, index == currentStreamIndex) {
                        hideSidePanelOverlay()
                        if (index != currentStreamIndex) {
                            switchStreamCandidate(index)
                        }
                    }
                }
            } else if (!hasAdaptiveVariants && qualities.isNotEmpty()) {
                addOption(autoLabel, currentAdaptiveIndex == 0) {
                    selectVideoQuality(0, qualities)
                    hideSidePanelOverlay()
                }
                qualities.forEachIndexed { index, option ->
                    addOption(option.label, currentAdaptiveIndex == index + 1) {
                        selectVideoQuality(index + 1, qualities)
                        hideSidePanelOverlay()
                    }
                }
            }

            container.addView(panelView)
            selectedView
        }
    }

    private fun shortQualityBadge(label: String): String {
        val match = Regex("(?i)(4K|2160p|1440p|1080p|720p|480p|360p|240p)").find(label)
        return match?.value ?: "Quality"
    }

    private fun switchStreamCandidate(targetIndex: Int) {
        val target = streamCandidates.getOrNull(targetIndex) ?: return
        val resumePos = player?.currentPosition?.takeIf { it > 0L } ?: 0L
        streamRecovery.clear()
        connectivityRecovery.newEpisode()
        lifecycleResumePosition = resumePos
        currentStreamIndex = targetIndex
        triedHeaderWorkaround = false
        attemptedHeaderSignatures.clear()
        target.label?.let {
            if (::qualityLabel.isInitialized) qualityLabel.text = shortQualityBadge(it)
        }
        applyStreamAndReload(target.url, target.headers, preserveRetryHistory = false)
    }

    private fun switchProviderQuality(targetIndex: Int) {
        if (isSwitchingQuality) return
        val choice = qualityChoices.getOrNull(targetIndex) ?: return
        val resolver = StreamResolverHolder.resolver
        if (resolver == null) {
            Toast.makeText(this, "Stream resolver unavailable", Toast.LENGTH_SHORT).show()
            return
        }

        val resumePos = player?.currentPosition?.takeIf { it > 0L } ?: 0L
        isSwitchingQuality = true
        progressBar.visibility = View.VISIBLE
        Toast.makeText(this, "Switching to ${choice.label}...", Toast.LENGTH_SHORT).show()

        val token = episodeResolution.begin(EpisodeResolutionSession.Operation.ADVANCE)
        resolver.resolve(
            providerUrl ?: "",
            scraperValue ?: "",
            choice.link,
            choice.type
        ) { streams, error ->
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (!episodeResolution.consume(EpisodeResolutionSession.Operation.ADVANCE, token)) return@runOnUiThread
                isSwitchingQuality = false
                val normalized = ArrayList(
                    (streams ?: emptyList())
                        .map(::normalizeStreamOption)
                        .filterNot {
                            it.url.contains("pixeldrain", ignoreCase = true) ||
                                it.url.contains("pdrain", ignoreCase = true)
                        }
                )
                val first = normalized.firstOrNull()
                if (first == null || first.url.isBlank()) {
                    progressBar.visibility = View.GONE
                    Toast.makeText(this, error ?: "Couldn't load ${choice.label}", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }

                streamRecovery.clear()
                connectivityRecovery.newEpisode()
                lifecycleResumePosition = resumePos
                currentQualityIndex = targetIndex
                intent?.putExtra("quality_index", targetIndex)
                streamCandidates = normalized
                currentStreamIndex = 0
                triedHeaderWorkaround = false
                attemptedHeaderSignatures.clear()
                if (::qualityLabel.isInitialized) {
                    qualityLabel.text = shortQualityBadge(choice.label)
                }
                applyStreamAndReload(first.url, first.headers, preserveRetryHistory = false)
            }
        }
    }

    private fun selectVideoQuality(which: Int, qualities: List<VideoQualityOption>) {
        val selector = trackSelector ?: return
        val builder = selector.buildUponParameters()
        if (which == 0) {
            builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            selector.setParameters(builder)
            if (::qualityLabel.isInitialized) qualityLabel.text = "Quality"
            Toast.makeText(this, getString(R.string.auto_quality_enabled), Toast.LENGTH_SHORT).show()
        } else {
            val selected = qualities.getOrNull(which - 1) ?: return
            builder.setOverrideForType(
                TrackSelectionOverride(selected.group.mediaTrackGroup, selected.trackIndex)
            )
            selector.setParameters(builder)
            if (::qualityLabel.isInitialized) qualityLabel.text = selected.label
            Toast.makeText(this, getString(R.string.quality_changed, selected.label), Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupPlayer() {
        try {
            // Check data saving mode preference
            val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
            isDataSavingEnabled = prefs.getBoolean("data_saving_enabled", false)

            val rawHeaders = extractIntentHeaders(intent)
            val (headersMap, effectiveUserAgent) = Http403RetryPlanner.canonicalize(rawHeaders, null)

            val upstreamHttpFactory = OkHttpDataSource.Factory(playerOkHttpClient)
            upstreamHttpFactory.setUserAgent(effectiveUserAgent)
            if (headersMap.isNotEmpty()) {
                upstreamHttpFactory.setDefaultRequestProperties(headersMap)
            }
            val httpDataSourceFactory = RangeFallbackHttpDataSource.Factory(upstreamHttpFactory)

            // Persist canonical headers for the background content probe and 403 header retry.
            requestHeaders = headersMap
            requestUserAgent = effectiveUserAgent
            attemptedHeaderSignatures.add(Http403RetryPlanner.signatureOf(headersMap, effectiveUserAgent))

            // Setup track selector: allow 4K/UHD tracks to exceed phone viewport and renderer
            // capability hints when Data Saver is off so hardware decoders play native 4K smoothly.
            trackSelector = DefaultTrackSelector(this).apply {
                val paramsBuilder = buildUponParameters()
                if (isDataSavingEnabled) {
                    paramsBuilder
                        .setExceedRendererCapabilitiesIfNecessary(false)
                        .setMaxVideoSizeSd()
                        .setMaxVideoBitrate(800_000)
                        .setForceLowestBitrate(true)
                } else {
                    paramsBuilder
                        .clearViewportSizeConstraints()
                        .setExceedVideoConstraintsIfNecessary(true)
                        .setExceedRendererCapabilitiesIfNecessary(true)
                }
                setParameters(paramsBuilder)
            }

            val dataSourceFactory = androidx.media3.datasource.DefaultDataSource.Factory(this, httpDataSourceFactory)

            // Route rtmp:// (and rtmps://) to the RTMP data source, everything else to the
            // default one, so HTTP, file, content and RTMP live streams all work.
            val rtmpAwareFactory = RtmpAwareDataSourceFactory(
                dataSourceFactory,
                androidx.media3.datasource.rtmp.RtmpDataSource.Factory()
            )
            mediaDataSourceFactory = rtmpAwareFactory

            // Maximise progressive-container support: constant-bitrate seeking for
            // MP3/ADTS/AMR, full MPEG-TS audio stream detection (AC-3/E-AC-3/DTS),
            // NextLib native subtitle/font extraction (ASS/SSA libass, PGS, VobSub, DVB),
            // and chained SeekHead -> Cues Matroska seeking for EOF-tagged MKVs.
            val baseExtractorsFactory = androidx.media3.extractor.DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(true)
                .setConstantBitrateSeekingAlwaysEnabled(true)
                .setTsExtractorFlags(
                    androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS
                )
            val subtitleExtractorsFactory = FfmpegSubtitleExtractorsFactory(baseExtractorsFactory)
            val extractorsFactory = com.samyak.player.net.SeekableMatroskaExtractor.wrapFactory(subtitleExtractorsFactory)

            // Buffer tuning for smooth 4K/HDR playback with a heap-safe byte cap so high-bitrate
            // streams never stall between GOPs or trigger GC pauses / OutOfMemoryError.
            val targetBufferBytes = computeTargetBufferBytes(
                maxHeapBytes = Runtime.getRuntime().maxMemory(),
                isDataSaving = isDataSavingEnabled
            )
            val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    if (isDataSavingEnabled) 15_000 else 20_000,   // min buffer
                    if (isDataSavingEnabled) 30_000 else 50_000,   // max buffer
                    1_500,                                         // fast playback start
                    if (isDataSavingEnabled) 3_000 else 2_500      // snappy rebuffer resume
                )
                .setBackBuffer(5_000, /* retainBackBufferFromKeyframe = */ false)
                .setTargetBufferBytes(targetBufferBytes)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()

            // Prefer platform/hardware MediaCodec for video so FFmpeg never hijacks 4K HEVC/DV
            // into slow CPU decoding (tryFallbackToSoftwareDecoder still switches to FFMPEG on error).
            // Keep audio on AUTO so TrueHD/DTS/E-AC-3 decode seamlessly via FFmpeg when needed.
            val manager = DecoderManager(DecoderMode.SYSTEM, DecoderMode.AUTO)
            decoderManager = manager
            val renderersFactory = NextRenderersFactory(this)
                .setDecoderManager(manager)
                .setMediaCodecSelector(buildHardwarePreferredMediaCodecSelector())
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
                .setEnableDecoderFallback(true)
                .forceEnableMediaCodecAsynchronousQueueing()

            val failFastErrorPolicy = object : androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy() {
                override fun getRetryDelayMsFor(
                    loadErrorInfo: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo
                ): Long {
                    val httpEx = loadErrorInfo.exception as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
                    if (httpEx != null && !shouldRetryMedia3LoadError(httpEx.responseCode)) {
                        return C.TIME_UNSET
                    }
                    return super.getRetryDelayMsFor(loadErrorInfo)
                }
            }

            player = ExoPlayer.Builder(this, renderersFactory)
                .setTrackSelector(trackSelector!!)
                .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS)
                .setSeekBackIncrementMs(10000)
                .setSeekForwardIncrementMs(10000)
                .setHandleAudioBecomingNoisy(true)
                .setAudioAttributes(
                    androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    /* handleAudioFocus = */ true
                )
                .setLoadControl(loadControl)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(rtmpAwareFactory, extractorsFactory)
                        .setLoadErrorHandlingPolicy(failFastErrorPolicy)
                        .setDrmSessionManagerProvider(buildDrmSessionManagerProvider(httpDataSourceFactory))
                        .withFfmpegSubtitles(rtmpAwareFactory)
                )
                .build()
            manager.attach(player!!)

            playerView.player = player
            playerView.keepScreenOn = true

            // Style subtitles for better readability over video.
            try {
                playerView.subtitleView?.setStyle(
                    androidx.media3.ui.CaptionStyleCompat(
                        android.graphics.Color.WHITE,
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                        androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        android.graphics.Color.BLACK,
                        null
                    )
                )
                playerView.subtitleView?.setApplyEmbeddedStyles(false)
                playerView.subtitleView?.setApplyEmbeddedFontSizes(false)
            } catch (e: Exception) {
                Log.e(TAG, "Error styling subtitles", e)
            }
            playerView.controllerHideOnTouch = true
            playerView.controllerShowTimeoutMs = 3000
            playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)

            youtubeOverlay
                .player(player!!)
                .playerView(playerView)
                .performListener(object : YouTubeOverlay.PerformListener {
                    override fun onAnimationStart() {
                        youtubeOverlay.visibility = View.VISIBLE
                    }

                    override fun onAnimationEnd() {
                        youtubeOverlay.visibility = View.GONE
                    }
                })

            val mediaItem = detectAndCreateMediaItem(channelStreamUrl ?: "")

            // Point the seek-preview thumbnail extractor at the current stream, including the
            // same User-Agent/Referer headers ExoPlayer uses (Vega VOD links reject requests
            // without them, which is why frame extraction returned nothing before).
            seekThumbnailProvider.setSource(channelStreamUrl, buildThumbnailHeaders())

            // Create and store listener reference for proper cleanup
            val listenerPlayer = player
            playerListener = object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (listenerPlayer !== player) return
                    this@PlayerActivity.playbackState = state
                    if (state == Player.STATE_READY || state == Player.STATE_ENDED) {
                        deferredRecovery = null
                        terminalNetworkError = null
                        retryDeadlineMs = null
                    }
                    scheduleConnectivityRecovery()
                    when (state) {
                        Player.STATE_READY -> {
                            listenerPlayer?.takeIf { it === player }?.let(::restoreStreamRecoveryPosition)
                            if (!streamRecovery.isRecovering) resetPlaybackRetryState()
                            // Now that the timeline is known, resolve real live status
                            // so VOD content keeps its seek bar and only true live
                            // streams show the LIVE badge.
                            checkIfLiveStream()
                            prepareThumbnailGrid()
                            progressBar.visibility = View.GONE
                            playerView.visibility = View.VISIBLE
                            startProgressBarUpdates()
                            updatePlayPauseButton(player?.isPlaying == true)
                            updateSubtitleButtonVisibility()
                            updateVideoQualityButtonVisibility()
                            updateDolbyAtmosBadge(player?.currentTracks)
                            updateTopSubtitle()
                        }
                        Player.STATE_BUFFERING -> {
                            progressBar.visibility = View.VISIBLE
                        }
                        Player.STATE_ENDED -> {
                            updatePlayPauseButton(false)
                            maybeShowNextEpisodeOverlay()
                        }
                        Player.STATE_IDLE -> {
                            stopProgressBarUpdates()
                        }
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (listenerPlayer === player) updatePlayPauseButton(isPlaying)
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (listenerPlayer === player) scheduleConnectivityRecovery()
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int
                ) {
                    if (listenerPlayer === player &&
                        reason == Player.DISCONTINUITY_REASON_SEEK
                    ) {
                        recordPlaybackSeek(newPosition.positionMs)
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (listenerPlayer !== player) return
                    retryDeadlineMs = null
                    if (isDecoderError(error)) {
                        if (tryFallbackToSoftwareDecoder(error)) return
                        Log.e("PlayerActivity", "Decoder error ${error.errorCodeName}: ${error.message}")
                        onDecoderUnsupported()
                    } else {
                        if (isConnectivityError(error) && shouldDeferConnectivityFailure()) {
                            deferredRecovery = DeferredRecovery(
                                retry = { retryCurrentSource(listenerPlayer) },
                                exhausted = { handlePlayerError(error) }
                            )
                            scheduleConnectivityRecovery()
                        } else {
                            handlePlayerError(error)
                        }
                    }
                }

                override fun onTracksChanged(tracks: Tracks) {
                    updateSubtitleButtonVisibility()
                    updateVideoQualityButtonVisibility()
                    updateDolbyAtmosBadge(tracks)
                    updateTopSubtitle()
                }

                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (shouldDisableRemoteThumbnailExtractor(
                            videoWidth = videoSize.width,
                            videoHeight = videoSize.height,
                            streamLabel = channelName,
                            streamUrl = channelStreamUrl
                        )
                    ) {
                        seekThumbnailProvider.cancelPrefetch()
                    } else {
                        prepareThumbnailGrid()
                    }
                    updateTopSubtitle()
                }

                override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                    // Timeline now reflects whether the stream is live (dynamic) or VOD.
                    checkIfLiveStream()
                }
            }

            val watchHistoryEnabled = intent?.getBooleanExtra("watch_history_enabled", false) ?: false
            val movieLink = intent?.getStringExtra("movie_link")
            val resumePosition = lifecycleResumePosition
            lifecycleResumePosition = null
            val startPosition = streamRecovery.initialPosition {
                if (resumePosition != null) {
                    resumePosition
                } else if (watchHistoryEnabled && !movieLink.isNullOrBlank()) {
                    WatchHistoryRepository.getProgress(this, movieLink)
                } else {
                    0L
                }
            }

            player?.apply {
                addListener(playerListener!!)
                setPlayWhenReady(this@PlayerActivity.playWhenReady)
            }

            // Probe the stream's real content type on a background thread before
            // preparing. Extension-less IPTV/scraper links often lack a usable
            // Content-Type, making ExoPlayer fall back to a progressive source and fail.
            // The probe forces the correct MediaSource (HLS/DASH/TS) and detects dead
            // links that return an HTML page instead of media.
            probeAndPrepare(channelStreamUrl ?: "", mediaItem, startPosition)
            scheduleConnectivityRecovery()

            setupProgressBarHandler()
            checkIfLiveStream()
            playbackState = player?.playbackState ?: Player.STATE_IDLE

        } catch (e: Exception) {
            Log.e(TAG, "Error setting up player", e)
            showError("Error setting up player: ${e.message}")
        }
    }

    private fun applyEdgeToEdgeCutoutMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            window.attributes = lp
        }
    }

    @SuppressLint("ObsoleteSdkInt")
    private fun setupFullscreenWithNotch() {
        try {
            applyEdgeToEdgeCutoutMode()
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            Log.d(TAG, "Fullscreen with notch support set up successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error setting up fullscreen with notch support", e)
        }
    }

    private fun updateScaleMode() {
        playerView.resizeMode = when (currentScaleMode) {
            SCALE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            SCALE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        if (::fitLabel.isInitialized) {
            fitLabel.text = when (currentScaleMode) {
                SCALE_MODE_FILL -> "Fill"
                SCALE_MODE_ZOOM -> "Zoom"
                else -> "Fit"
            }
        }
    }

    private fun buildHardwarePreferredMediaCodecSelector(): MediaCodecSelector =
        MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            val primary = MediaCodecUtil.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                .sortedWith(
                    compareBy<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> {
                        when {
                            it.hardwareAccelerated -> 0
                            !it.softwareOnly -> 1
                            else -> 2
                        }
                    }
                )
            if (mimeType.equals(MimeTypes.VIDEO_DOLBY_VISION, ignoreCase = true) &&
                primary.none { it.hardwareAccelerated }
            ) {
                val hevcHw = runCatching {
                    MediaCodecUtil.getDecoderInfos(
                        MimeTypes.VIDEO_H265,
                        requiresSecureDecoder,
                        requiresTunnelingDecoder
                    ).filter { it.hardwareAccelerated }
                }.getOrDefault(emptyList())
                if (hevcHw.isNotEmpty()) {
                    return@MediaCodecSelector primary + hevcHw.filter { hw -> primary.none { it.name == hw.name } }
                }
            }
            primary
        }

    private fun setupProgressBarHandler() {
        try {
            progressBarHandler = Handler(Looper.getMainLooper())
            progressBarRunnable = object : Runnable {
                override fun run() {
                    if (!isFinishing && !isDestroyed) {
                        updateProgressBar()
                        if (!isFinishing && !isDestroyed && progressBarHandler != null) {
                            val delay = computeProgressPollDelayMs(
                                isPlaying = activePlaybackPlayer()?.isPlaying == true,
                                controllerVisible = playerView.isControllerFullyVisible,
                                nextEpisodeOverlayVisible = ::nextEpisodeOverlay.isInitialized &&
                                    nextEpisodeOverlay.visibility == View.VISIBLE
                            )
                            progressBarHandler?.postDelayed(this, delay)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error setting up progress bar handler", e)
        }
    }

    private fun updateProgressBar() {
        try {
            activePlaybackPlayer()?.let {
                val requestedSeek = streamRecovery.latestRequestedSeekMs
                if (it.isPlaying && streamRecovery.confirmRecoveryPlayback(it.currentPosition)) {
                    resetPlaybackRetryState()
                }
                if (requestedSeek != null && it.isPlaying && it.currentPosition > 0L &&
                    kotlin.math.abs(it.currentPosition - requestedSeek) <= 1_000L
                ) {
                    streamRecovery.playbackProgressed()
                }
                val progressView = exoProgressView
                    ?: playerView.findViewById<View>(androidx.media3.ui.R.id.exo_progress)?.also { exoProgressView = it }
                val positionView = exoPositionView
                    ?: playerView.findViewById<View>(androidx.media3.ui.R.id.exo_position)?.also { exoPositionView = it }
                val durationView = exoDurationView
                    ?: playerView.findViewById<View>(androidx.media3.ui.R.id.exo_duration)?.also { exoDurationView = it }
                if (isLiveStream) {
                    if (progressView != null && progressView.visibility != View.GONE) progressView.visibility = View.GONE
                    if (positionView != null && positionView.visibility != View.GONE) positionView.visibility = View.GONE
                    if (durationView != null && durationView.visibility != View.GONE) durationView.visibility = View.GONE
                    updateLiveIndicator()
                } else {
                    if (progressView != null && progressView.visibility != View.VISIBLE) progressView.visibility = View.VISIBLE
                    if (positionView != null && positionView.visibility != View.VISIBLE) positionView.visibility = View.VISIBLE
                    if (durationView != null && durationView.visibility != View.VISIBLE) durationView.visibility = View.VISIBLE
                    if (exoLiveText.visibility != View.GONE) exoLiveText.visibility = View.GONE

                    // Drive the YouTube time bar directly so it always shows progress and stays
                    // seekable, even if Media3 didn't auto-bind the custom view. Skip while the
                    // user is dragging so the scrubber tracks the finger instead of the playhead.
                    if (!isUserScrubbing) {
                        youtubeTimeBar?.let { bar ->
                            val dur = it.duration
                            if (dur != C.TIME_UNSET && dur > 0) {
                                bar.setDuration(dur)
                                if (it.isCurrentMediaItemSeekable && !bar.isEnabled) {
                                    bar.isEnabled = true
                                }
                            }
                            bar.setPosition(it.currentPosition)
                            bar.setBufferedPosition(it.bufferedPosition)
                        }
                    }
                }
            }
            maybeShowNextEpisodeOverlay()
        } catch (e: Exception) {
            Log.e(TAG, "Error updating progress bar", e)
        }
    }

    private fun hasPreviousEpisode(): Boolean {
        return StreamResolverHolder.resolver != null && currentEpisodeIndex > 0 && currentEpisodeIndex < episodeList.size
    }

    private fun hasNextEpisode(): Boolean {
        return StreamResolverHolder.resolver != null &&
                currentEpisodeIndex in 0 until (episodeList.size - 1)
    }

    private fun updateNextEpisodeButtonVisibility() {
        val hasNext = hasNextEpisode()
        val hasPrev = hasPreviousEpisode()
        val hasEpisodes = episodeList.isNotEmpty()
        if (::nextEpisodeAction.isInitialized) {
            nextEpisodeAction.visibility = if (hasNext) View.VISIBLE else View.GONE
        }
        if (::episodesAction.isInitialized) {
            episodesAction.visibility = if (hasEpisodes) View.VISIBLE else View.GONE
        }
        if (::videoTitleChevron.isInitialized) {
            videoTitleChevron.visibility = if (hasEpisodes) View.VISIBLE else View.GONE
        }
        if (::nextEpisodeCenterBtn.isInitialized) {
            nextEpisodeCenterBtn.alpha = if (hasNext) 1.0f else 0.45f
        }
        if (::prevEpisodeCenterBtn.isInitialized) {
            prevEpisodeCenterBtn.alpha = if (hasPrev || player != null) 1.0f else 0.45f
        }
    }

    /**
     * Disney+/Hotstar style: surface the "Next Episode" overlay during the last 10 seconds of a VOD
     * episode (or once ended) with a countdown filling progress effect and auto-play.
     */
    private fun maybeShowNextEpisodeOverlay() {
        if (!::nextEpisodeOverlay.isInitialized) return
        if (streamRecovery.pending != null || !hasNextEpisode()) {
            if (nextEpisodeOverlay.visibility != View.GONE) nextEpisodeOverlay.visibility = View.GONE
            return
        }
        val p = player
        if (p == null) {
            nextEpisodeOverlay.visibility = View.GONE
            return
        }
        val duration = p.duration
        val isVod = duration != C.TIME_UNSET && duration > 0 && !p.isCurrentMediaItemDynamic
        val remaining = if (isVod) duration - p.currentPosition else Long.MAX_VALUE
        if (isVod && remaining in 1..NEXT_EPISODE_PREFETCH_THRESHOLD_MS && !isResolvingNextEpisode) {
            prefetchNextEpisodeIfNeeded()
        }
        val nearEnd = isVod && remaining in 1..NEXT_EPISODE_OVERLAY_THRESHOLD_MS
        val ended = p.playbackState == Player.STATE_ENDED
        // Strictly show only during the last 10 seconds (nearEnd) or when playback has ended.
        // Never show while buffering/fetching or during regular playback!
        val show = !isResolvingNextEpisode && (nearEnd || ended) && p.playbackState != Player.STATE_BUFFERING

        if (show) {
            if (nextEpisodeOverlay.visibility != View.VISIBLE) {
                nextEpisodeOverlay.visibility = View.VISIBLE
            }
            if (::nextEpisodeFillProgress.isInitialized && ::nextEpisodeText.isInitialized) {
                if (ended) {
                    nextEpisodeFillProgress.progress = 1000
                    nextEpisodeText.text = getString(R.string.next_episode_btn)
                } else if (nearEnd) {
                    val elapsedInWindow = (NEXT_EPISODE_OVERLAY_THRESHOLD_MS - remaining).coerceAtLeast(0L)
                    val progressRatio = (elapsedInWindow.toFloat() / NEXT_EPISODE_OVERLAY_THRESHOLD_MS).coerceIn(0f, 1f)
                    nextEpisodeFillProgress.progress = (progressRatio * 1000).toInt()

                    val secondsLeft = ((remaining + 999L) / 1000L).coerceIn(1L, 10L)
                    nextEpisodeText.text = "${getString(R.string.next_episode_btn)} (${secondsLeft}s)"
                }

                if (shouldAutoAdvanceNextEpisode(
                        ended = ended,
                        countdownFinished = nearEnd && remaining <= 350L && p.isPlaying,
                        alreadyAttempted = hasAutoPlayedNextEpisode,
                        isResolving = isResolvingNextEpisode
                    )
                ) {
                    hasAutoPlayedNextEpisode = true
                    playNextEpisode()
                }
            }
        } else if (nextEpisodeOverlay.visibility != View.GONE) {
            nextEpisodeOverlay.visibility = View.GONE
        }
    }

    private fun clearPrefetchedNextEpisode() {
        episodeResolution.invalidate(EpisodeResolutionSession.Operation.PREFETCH)
        prefetchedEpisodeIndex = -1
        prefetchedEpisodeLink = null
        prefetchedEpisodeStreams = null
        isPrefetchingNextEpisode = false
    }

    private fun prefetchNextEpisodeIfNeeded() {
        if (isPrefetchingNextEpisode || !hasNextEpisode()) return
        val resolver = StreamResolverHolder.resolver ?: return
        val nextIndex = currentEpisodeIndex + 1
        val nextEpisode = episodeList.getOrNull(nextIndex) ?: return
        if (prefetchedEpisodeIndex == nextIndex &&
            prefetchedEpisodeLink == nextEpisode.link &&
            !prefetchedEpisodeStreams.isNullOrEmpty()
        ) {
            return
        }

        isPrefetchingNextEpisode = true
        val resolutionToken = episodeResolution.begin(EpisodeResolutionSession.Operation.PREFETCH)
        resolver.resolve(
            providerUrl ?: "",
            scraperValue ?: "",
            nextEpisode.link,
            nextEpisode.type
        ) { streams, _ ->
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (!episodeResolution.consume(EpisodeResolutionSession.Operation.PREFETCH, resolutionToken)) return@runOnUiThread
                isPrefetchingNextEpisode = false
                if (currentEpisodeIndex + 1 != nextIndex ||
                    episodeList.getOrNull(nextIndex)?.link != nextEpisode.link
                ) return@runOnUiThread
                val normalized = ArrayList(
                    (streams ?: emptyList())
                        .map(::normalizeStreamOption)
                        .filterNot {
                            it.url.contains("pixeldrain", ignoreCase = true) ||
                                it.url.contains("pdrain", ignoreCase = true)
                        }
                )
                if (normalized.isNotEmpty()) {
                    prefetchedEpisodeIndex = nextIndex
                    prefetchedEpisodeLink = nextEpisode.link
                    prefetchedEpisodeStreams = normalized
                    Log.d(TAG, "Prefetched ${normalized.size} stream(s) for ${nextEpisode.title}")
                }
            }
        }
    }

    private fun playNextEpisode() {
        if (!hasNextEpisode()) {
            Toast.makeText(this, "No next episode available", Toast.LENGTH_SHORT).show()
            return
        }
        playEpisodeAt(currentEpisodeIndex + 1)
    }

    private fun playEpisodeAt(targetIndex: Int) {
        if (isResolvingNextEpisode) return
        val resolver = StreamResolverHolder.resolver ?: return
        val targetEpisode = episodeList.getOrNull(targetIndex) ?: return

        val cachedStreams = if (prefetchedEpisodeIndex == targetIndex && prefetchedEpisodeLink == targetEpisode.link) {
            prefetchedEpisodeStreams?.takeIf { it.isNotEmpty() }
        } else null
        val resolutionToken = episodeResolution.begin(EpisodeResolutionSession.Operation.ADVANCE)
        clearPrefetchedNextEpisode()

        if (cachedStreams != null) {
            hasAutoPlayedNextEpisode = true
            if (::nextEpisodeAction.isInitialized) nextEpisodeAction.isEnabled = true
            nextEpisodeOverlay.visibility = View.GONE
            streamCandidates = ArrayList(cachedStreams)
            currentStreamIndex = 0
            val first = streamCandidates[0]
            loadEpisodeInPlace(targetIndex, targetEpisode.title, first.url, first.headers)
            return
        }

        isResolvingNextEpisode = true
        hasAutoPlayedNextEpisode = true
        if (::nextEpisodeAction.isInitialized) nextEpisodeAction.isEnabled = false
        nextEpisodeOverlay.visibility = View.GONE
        progressBar.visibility = View.VISIBLE
        errorTextView.visibility = View.GONE
        Toast.makeText(this, "Loading ${targetEpisode.title}...", Toast.LENGTH_SHORT).show()

        resolver.resolve(
            providerUrl ?: "",
            scraperValue ?: "",
            targetEpisode.link,
            targetEpisode.type
        ) { streams, error ->
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (!episodeResolution.consume(EpisodeResolutionSession.Operation.ADVANCE, resolutionToken)) return@runOnUiThread
                isResolvingNextEpisode = false
                if (::nextEpisodeAction.isInitialized) nextEpisodeAction.isEnabled = true
                val normalized = ArrayList((streams ?: emptyList()).map(::normalizeStreamOption))
                val first = normalized.firstOrNull()
                if (first == null || first.url.isBlank()) {
                    progressBar.visibility = View.GONE
                    Toast.makeText(this, error ?: "Couldn't load episode", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                streamCandidates = normalized
                currentStreamIndex = 0
                loadEpisodeInPlace(targetIndex, targetEpisode.title, first.url, first.headers)
            }
        }
    }

    private fun showEpisodesSelector() {
        if (episodeList.isEmpty()) {
            Toast.makeText(this, "No episodes available", Toast.LENGTH_SHORT).show()
            return
        }
        val movieImageUrl = intent?.getStringExtra("movie_image")?.takeIf { it.isNotBlank() }
        val activeColor = android.graphics.Color.parseColor("#2DD4BF")
        val normalColor = android.graphics.Color.parseColor("#F5FFFFFF")
        val epNumberRegex = Regex("(?i)\\b(?:episode|ep)\\s*(\\d+)\\b")

        showSidePanelOverlay(
            desiredWidthDp = 460,
            startPaddingDp = 56,
            topPaddingDp = 20,
            gravity = android.view.Gravity.TOP
        ) { container ->
            val listLayout = layoutInflater.inflate(
                R.layout.layout_episode_side_panel,
                container,
                false
            ) as LinearLayout
            val thumbTargetsByUrl = linkedMapOf<String, MutableList<ImageView>>()
            var selectedRow: View? = null

            episodeList.forEachIndexed { idx, ep ->
                val row = layoutInflater.inflate(R.layout.item_episode_side_row, listLayout, false)
                val thumbView = row.findViewById<ImageView>(R.id.episodeThumb).apply {
                    clipToOutline = true
                }
                val titleView = row.findViewById<TextView>(R.id.episodeTitle)
                val subtitleView = row.findViewById<TextView>(R.id.episodeSubtitle)

                val rawTitle = ep.title.trim()
                val epMatch = epNumberRegex.find(rawTitle)
                val headline = when {
                    rawTitle.isEmpty() -> "Episode ${idx + 1}"
                    epMatch != null -> "Episode ${epMatch.groupValues[1]}"
                    else -> "Episode ${idx + 1}"
                }
                val isSelected = idx == currentEpisodeIndex
                val epDesc = ep.description?.trim()?.takeIf { it.isNotBlank() }
                val baseSubtitle = when {
                    epDesc != null -> epDesc
                    rawTitle.isNotEmpty() && !rawTitle.equals(headline, ignoreCase = true) -> rawTitle
                    isSelected -> "Now Playing"
                    else -> "Episode ${idx + 1} of ${episodeList.size}"
                }
                val subtitle = if (isSelected && baseSubtitle != "Now Playing") {
                    "Now Playing • $baseSubtitle"
                } else {
                    baseSubtitle
                }

                titleView.text = headline
                titleView.setTextColor(if (isSelected) activeColor else normalColor)
                subtitleView.text = subtitle

                val thumbUrl = ep.thumbnailUrl?.trim()?.takeIf { it.isNotBlank() } ?: movieImageUrl
                if (thumbUrl != null) {
                    thumbView.tag = thumbUrl
                    thumbTargetsByUrl.getOrPut(thumbUrl) { mutableListOf() }.add(thumbView)
                }
                applyApplePressFeedback(row)
                row.setOnClickListener {
                    hideSidePanelOverlay()
                    if (idx != currentEpisodeIndex) {
                        playEpisodeAt(idx)
                    }
                }
                if (isSelected) selectedRow = row
                listLayout.addView(row)
            }

            container.addView(listLayout)
            thumbTargetsByUrl.forEach { (url, targets) ->
                loadEpisodeThumbInto(url, targets)
            }
            selectedRow?.let { target ->
                sidePanelScroll.post {
                    if (sidePanelScroll is android.widget.ScrollView) {
                        val scroll = sidePanelScroll as android.widget.ScrollView
                        val y = (target.top - (scroll.height / 3)).coerceAtLeast(0)
                        scroll.smoothScrollTo(0, y)
                    }
                }
            }
            selectedRow
        }
    }

    private fun loadEpisodeThumbInto(url: String, targets: List<ImageView>) {
        episodeThumbCache.get(url)?.let { bmp ->
            targets.forEach { iv ->
                if (iv.tag == url) iv.setImageBitmap(bmp)
            }
            return
        }
        Thread {
            try {
                val request = okhttp3.Request.Builder()
                    .url(url)
                    .header("User-Agent", requestUserAgent ?: CHROME_USER_AGENT)
                    .build()
                playerOkHttpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val bytes = resp.body.bytes()
                    val opts = android.graphics.BitmapFactory.Options().apply {
                        inSampleSize = 2
                    }
                    val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        ?: return@use
                    episodeThumbCache.put(url, bmp)
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        targets.forEach { iv ->
                            if (iv.isAttachedToWindow && iv.tag == url) iv.setImageBitmap(bmp)
                        }
                    }
                }
            } catch (_: Exception) {
                // Keep clean rounded placeholder on failure
            }
        }.start()
    }

    /**
     * Switches the current player to a newly resolved episode without recreating the
     * Activity. Saves the outgoing episode's position, swaps stream + headers, and
     * rebuilds playback through the existing setup path.
     */
    private fun loadEpisodeInPlace(index: Int, title: String, url: String, headers: Map<String, String>?) {
        episodeResolution.invalidateAll()
        releasePlayer()
        connectivityRecovery.newEpisode()
        lifecycleResumePosition = null
        playWhenReady = true
        streamRecovery.clear()
        isUserScrubbing = false
        hasAutoPlayedNextEpisode = false
        currentEpisodeIndex = index
        qualityChoices = arrayListOf()
        currentQualityIndex = -1
        isSwitchingQuality = false
        channelName = title
        val (cleanUrl, mergedHeaders) = mergeStreamUrlAndHeaders(url, headers)
        channelStreamUrl = cleanUrl
        playbackPosition = 0L
        hasRetriedPositionReset = false
        formatRetryIndex = -1
        hasTriedFfmpegExtractorFallback = false
        triedHeaderWorkaround = false
        attemptedHeaderSignatures.clear()
        hasRefreshedCurrentStream = false
        isRefreshingCurrentStream = false
        hasTriedNetworkReset = false
        clearPrefetchedNextEpisode()

        intent.putExtra("channel_name", title)
        intent.putExtra("channel_stream_url", cleanUrl)
        intent.putExtra("episode_index", index)
        val baseMovieLink = intent.getStringExtra("movie_link")?.substringBefore('#')
        if (!baseMovieLink.isNullOrBlank()) {
            intent.putExtra("movie_link", "$baseMovieLink#${Uri.encode(title)}")
        }
        writeIntentHeaders(intent, mergedHeaders)

        errorTextView.visibility = View.GONE
        playerView.visibility = View.VISIBLE
        progressBar.visibility = View.VISIBLE
        nextEpisodeOverlay.visibility = View.GONE
        if (::videoTitle.isInitialized) videoTitle.text = title

        setupPlayer()
        updateNextEpisodeButtonVisibility()
        updateTopSubtitle()
        Toast.makeText(this, "Playing $title", Toast.LENGTH_SHORT).show()
    }

    private fun updateLiveIndicator() {
        runOnUiThread {
            if (isLiveStream) {
                exoLiveText.visibility = View.VISIBLE
                player?.let { player ->
                    if (player.isCurrentMediaItemLive) {
                        val currentPosition = player.currentPosition
                        val duration = player.duration

                        if (duration > 0 && duration - currentPosition < 10000) {
                            exoLiveText.text = "LIVE"
                            exoLiveText.setBackgroundResource(R.drawable.live_indicator_background)
                        } else {
                            val behindLiveMs = duration - currentPosition
                            exoLiveText.text = formatTimeBehindLive(behindLiveMs)
                            exoLiveText.setBackgroundResource(R.drawable.live_indicator_background)
                            exoLiveText.setTextColor(
                                ContextCompat.getColor(this@PlayerActivity, android.R.color.holo_orange_light)
                            )
                        }
                    } else {
                        exoLiveText.text = "LIVE"
                        exoLiveText.setBackgroundResource(R.drawable.live_indicator_background)
                        exoLiveText.setTextColor(
                            ContextCompat.getColor(this, android.R.color.white)
                        )
                    }
                }
            } else {
                exoLiveText.visibility = View.GONE
            }
        }
    }

    private fun formatTimeBehindLive(millis: Long): String {
        return if (millis < 60000) {
            "${millis / 1000}s behind"
        } else {
            "${millis / 60000}m behind"
        }
    }

    private fun startProgressBarUpdates() {
        progressBarHandler?.let { handler ->
            progressBarRunnable?.let { runnable ->
                handler.removeCallbacks(runnable)
                handler.post(runnable)
            }
        }
    }

    private fun stopProgressBarUpdates() {
        try {
            progressBarHandler?.let { handler ->
                progressBarRunnable?.let { runnable ->
                    handler.removeCallbacks(runnable)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping progress bar updates", e)
        }
    }

    private fun playStream(url: String) {
        try {
            if (player == null) {
                setupPlayer()
                return
            }

            Log.d(TAG, "Attempting to play stream: $url")
            checkIfLiveStream()

            val mediaItem = detectAndCreateMediaItem(url)
            seekThumbnailProvider.setSource(url, buildThumbnailHeaders())
            player?.apply {
                clearMediaItems()
                setMediaItem(mediaItem)
                prepare()
            }

            playPauseBtn.setImageResource(R.drawable.pause_icon)
        } catch (e: Exception) {
            Log.e(TAG, "Error playing stream", e)
            showError("Error playing stream: ${e.message}")
        }
    }

    private fun checkIfLiveStream() {
        try {
            // Determine live status from ExoPlayer's actual timeline rather than guessing
            // from URL keywords. A dynamic (growing) window means a genuine live stream;
            // VOD content (e.g. an episode served over HLS) is not dynamic and must keep
            // its seek bar. Falls back to false until the timeline is known.
            isLiveStream = player?.isCurrentMediaItemDynamic ?: false

            if (isLiveStream) {
                exoLiveText.visibility = View.VISIBLE
            } else {
                exoLiveText.visibility = View.GONE
            }
            updateProgressBar()
        } catch (e: Exception) {
            Log.e(TAG, "Error checking if live stream", e)
            isLiveStream = false
        }
    }

    private fun setupFullScreenButton() {
        fitAction.setOnClickListener {
            currentScaleMode = (currentScaleMode + 1) % 3
            updateScaleMode()

            val scaleModeName = when (currentScaleMode) {
                SCALE_MODE_FILL -> "Fill"
                SCALE_MODE_ZOOM -> "Zoom"
                else -> "Fit"
            }
            Toast.makeText(this, "Scale Mode: $scaleModeName", Toast.LENGTH_SHORT).show()
        }

        fitAction.setOnLongClickListener {
            toggleFullscreen()
            true
        }
    }

    private fun toggleFullscreen() {
        isFullScreen = !isFullScreen
        try {
            if (isFullScreen) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                setupFullscreenWithNotch()
            } else {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    window.setDecorFitsSystemWindows(true)
                    window.insetsController?.show(
                        WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()
                    )
                } else {
                    @Suppress("DEPRECATION")
                    window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
                    @Suppress("DEPRECATION")
                    window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
                }
            }
            updateFullscreenButtonIcon()
            Log.d(TAG, "Toggled fullscreen mode: ${if (isFullScreen) "enabled" else "disabled"}")
        } catch (e: Exception) {
            Log.e(TAG, "Error toggling fullscreen mode", e)
        }
    }

    private fun updateFullscreenButtonIcon() {
        fullScreenBtn.setImageResource(R.drawable.ic_player_fit)
    }

    private fun initializeSupportedFormats() {
        supportedFormats.apply {
            put("m3u8", "application/x-mpegURL")
            put("mpd", "application/dash+xml")
            put("ism", "application/vnd.ms-sstr+xml")
            put("ts", "video/mp2t")
            put("mp4", "video/mp4")
            put("webm", "video/webm")
            put("mkv", "video/x-matroska")
            put("avi", "video/x-msvideo")
            put("mov", "video/quicktime")
            put("flv", "video/x-flv")
            put("wmv", "video/x-ms-wmv")
            put("3gp", "video/3gpp")
        }
    }

    internal enum class ProbeResult { HLS, DASH, TS, MP4, HTML, FORBIDDEN, UNKNOWN }

    /**
     * Probes the stream URL on a background thread to determine its real content type,
     * then prepares the player with the correct MediaSource. Falls back to [fallbackItem]
     * when the type can't be determined. If the server returns an HTML page (dead/expired
     * link) it tries the next mirror or shows a clear error.
     */
    private fun probeAndPrepare(url: String, fallbackItem: MediaItem, startPosition: Long) {
        val requestedPlayer = player ?: return
        val generation = ++preparationGeneration
        val source = PlaybackRecoveryCoordinator.classify(url)
        if (connectivityRecovery.hasNoDefault(source)) {
            deferProbe(url, fallbackItem, startPosition)
            return
        }
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)) {
            prepareWithItem(fallbackItem, startPosition)
            return
        }
        val mimeHint = fallbackItem.localConfiguration?.mimeType
        if (mimeHint == "application/x-mpegURL" || mimeHint == "application/dash+xml") {
            prepareWithItem(fallbackItem, startPosition)
            return
        }
        Thread {
            var probeException: Exception? = null
            val result = try {
                probeContent(url)
            } catch (e: Exception) {
                Log.w(TAG, "Content probe failed: ${e.message}")
                probeException = e
                ProbeResult.UNKNOWN
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (!ownsPlayback || requestedPlayer !== player || generation != preparationGeneration) return@runOnUiThread
                if (NetworkErrorUtils.isHostUnreachable(probeException) && shouldDeferConnectivityFailure()) {
                    deferProbe(url, fallbackItem, startPosition)
                    return@runOnUiThread
                }
                Log.d(TAG, "Content probe result: $result")
                if (result == ProbeResult.FORBIDDEN) {
                    Log.w(TAG, "Content probe hit HTTP 401/403. Running 403 recovery...")
                    if (handle403Recovery()) return@runOnUiThread
                    showError("Stream blocked by the server (403). Try another source.")
                    return@runOnUiThread
                }
                if (result == ProbeResult.HTML) {
                    Log.w(TAG, "Content probe detected non-media / limit page. Trying next stream candidate...")
                    if (tryNextStreamCandidate()) return@runOnUiThread
                    if (tryRefreshCurrentStream(
                            "Source unavailable, trying another server...",
                            "This link is not a playable video. The server returned an error, daily limit reached, or stream expired. Try another source."
                        )
                    ) return@runOnUiThread
                    showError("This link is not a playable video. The server returned an error, daily limit reached, or stream expired. Try another source.")
                    return@runOnUiThread
                }

                // If host is completely unreachable during probe, switch candidates or refresh from fallback servers
                if (NetworkErrorUtils.isHostUnreachable(probeException)) {
                    Log.w(TAG, "Host unreachable during probe (${probeException?.message}), trying next candidate...")
                    if (tryNextStreamCandidate()) return@runOnUiThread
                    if (!hasTriedNetworkReset) {
                        hasTriedNetworkReset = true
                        DnsPreferenceManager.clearCache()
                    } else if (tryRefreshCurrentStream("Connection failed, trying another server...", "Unable to reach stream server. Try another source.")) {
                        return@runOnUiThread
                    }
                }

                val mime = when (result) {
                    ProbeResult.HLS -> "application/x-mpegURL"
                    ProbeResult.DASH -> "application/dash+xml"
                    ProbeResult.TS -> "video/mp2t"
                    ProbeResult.MP4 -> "video/mp4"
                    else -> null
                }
                val item = if (mime != null) {
                    buildMediaItem(url, mime)
                } else {
                    fallbackItem
                }
                prepareWithItem(item, startPosition)
            }
        }.apply { isDaemon = true }.start()
    }

    private fun recordPlaybackSeek(positionMs: Long) {
        if (streamRecovery.latestRequestedSeekMs != positionMs) {
            streamRecovery.seekRequested(positionMs)
        }
    }

    private fun requestPlaybackSeek(activePlayer: Player, positionMs: Long) {
        recordPlaybackSeek(positionMs)
        activePlayer.seekTo(positionMs)
    }

    private fun restoreStreamRecoveryPosition(activePlayer: Player) {
        val pending = streamRecovery.takePending() ?: return
        val recovery = streamRecovery.latestRequestedSeekMs?.let { pending.copy(positionMs = it) } ?: pending
        val durationMs = activePlayer.duration
        val rejection = recovery.rejectionReason(
            durationMs,
            activePlayer.isCurrentMediaItemSeekable,
            activePlayer.isCurrentMediaItemDynamic
        )
        if (rejection != null) return

        streamRecovery.markRestoreRequested(recovery)
        requestPlaybackSeek(activePlayer, recovery.positionMs)
    }

    private fun prepareWithItem(item: MediaItem, startPosition: Long) {
        player?.apply {
            val target = streamRecovery.latestRequestedSeekMs ?: startPosition
            if (target > 0L || streamRecovery.latestRequestedSeekMs == 0L) {
                setMediaItem(item, target)
            } else {
                setMediaItem(item)
            }
            prepare()
        }
    }

    private fun probeContent(url: String): ProbeResult {
        if (!com.samyak.player.net.HttpSecurityUtils.isAllowedHttpUrl(url)) {
            return ProbeResult.UNKNOWN
        }
        val cleanUrl = url.trim()
        val isPlaylist = isPlaylistLikeUrl(cleanUrl)
        val (firstResult, retryWithoutRange) = executeProbeRequest(
            cleanUrl = cleanUrl,
            includeRange = !isPlaylist,
            isPlaylist = isPlaylist
        )
        if (retryWithoutRange) {
            // Some CDNs reject tiny `Range: bytes=0-8191` probes (400/401/403/405/416) while
            // allowing normal GET or bounded 4 MB/1 MB ranges via RangeFallbackHttpDataSource.
            Log.d(TAG, "Ranged probe rejected; retrying probe without Range header.")
            return executeProbeRequest(cleanUrl, includeRange = false, isPlaylist = false).first
        }
        return firstResult
    }

    private fun executeProbeRequest(
        cleanUrl: String,
        includeRange: Boolean,
        isPlaylist: Boolean
    ): Pair<ProbeResult, Boolean> {
        val reqBuilder = Request.Builder()
            .url(cleanUrl)
            .header("Accept", "*/*")
            .header("User-Agent", com.samyak.player.net.HttpSecurityUtils.sanitizeUserAgent(requestUserAgent) ?: CHROME_USER_AGENT)
        if (includeRange) {
            reqBuilder.header("Range", "bytes=0-8191")
        }

        for ((k, v) in com.samyak.player.net.HttpSecurityUtils.sanitizeHeaders(requestHeaders)) {
            if (!includeRange && k.equals("Range", ignoreCase = true)) continue
            try { reqBuilder.header(k, v) } catch (_: Exception) {}
        }

        probeHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            val status = response.code
            val contentType = response.header("Content-Type") ?: ""
            val body = response.body
            val contentLength = body.contentLength()
            val buf = ByteArray(1024)
            val read = try {
                body.byteStream().use { stream ->
                    val count = readUpTo(stream, buf)
                    // Drain tiny bounded responses so OkHttp returns the warm socket to the pool.
                    if (status == 206 || contentLength in 0..16_384L) {
                        drainUpTo(stream, 8192)
                    }
                    count
                }
            } catch (_: Exception) { 0 }

            val respHeaderMap = LinkedHashMap<String, String>()
            for (name in response.headers.names()) {
                response.header(name)?.let { respHeaderMap[name] = it }
            }

            if (shouldRetryProbeWithoutRange(status, isPlaylist, includeRange)) {
                return ProbeResult.UNKNOWN to true
            }

            val result = classifyProbeResponse(
                statusCode = status,
                contentType = contentType,
                headers = respHeaderMap,
                bytes = buf,
                bytesRead = read,
                isPlaylistUrl = isPlaylist,
                includeRange = includeRange
            )
            if (result == ProbeResult.FORBIDDEN || result == ProbeResult.HTML) {
                val snippet = if (read > 0 && (contentType.contains("html", true) || contentType.contains("text/", true) || contentType.contains("json", true))) {
                    extractDiagnosticSnippet(String(buf, 0, read, Charsets.ISO_8859_1))
                } else ""
                val host = runCatching { Uri.parse(cleanUrl).host.orEmpty() }.getOrDefault("")
                val server = response.header("Server") ?: ""
                val cfMitigated = response.header("cf-mitigated") ?: ""
                val hasCfRay = !response.header("cf-ray").isNullOrBlank()
                Log.w(TAG, "Probe classified HTTP $status host=$host contentType=$contentType server=$server cfRay=$hasCfRay cfMitigated=$cfMitigated as $result snippet='$snippet'")
            } else if (status == 403) {
                Log.w(TAG, "Probe received HTTP 403 (contentType=$contentType). Deferring to RangeFallbackHttpDataSource.")
            }
            return result to false
        }
    }

    private fun readUpTo(input: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val r = input.read(buf, total, buf.size - total)
            if (r == -1) break
            total += r
        }
        return total
    }

    private fun drainUpTo(input: InputStream, maxBytes: Int) {
        val scratch = ByteArray(1024)
        var drained = 0
        while (drained < maxBytes) {
            val toRead = minOf(scratch.size, maxBytes - drained)
            val r = input.read(scratch, 0, toRead)
            if (r <= 0) break
            drained += r
        }
    }

    private fun buildDrmSessionManagerProvider(
        httpDataSourceFactory: androidx.media3.datasource.DataSource.Factory
    ): DrmSessionManagerProvider {
        val defaultProvider = DefaultDrmSessionManagerProvider().apply {
            setDrmHttpDataSourceFactory(httpDataSourceFactory)
        }
        val drmConfig = activeDrmConfig
        val clearKeyBytes = drmConfig?.clearKeyJson?.toByteArray(Charsets.UTF_8)
        if (drmConfig == null || clearKeyBytes == null || drmConfig.uuid != C.CLEARKEY_UUID) {
            return defaultProvider
        }
        val clearKeyManager = DefaultDrmSessionManager.Builder()
            .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
            .setMultiSession(drmConfig.multiSession)
            .build(LocalMediaDrmCallback(clearKeyBytes))
        return DrmSessionManagerProvider { mediaItem ->
            if (mediaItem.localConfiguration?.drmConfiguration?.scheme == C.CLEARKEY_UUID) {
                clearKeyManager
            } else {
                defaultProvider.get(mediaItem)
            }
        }
    }

    private fun buildMediaItem(url: String, mimeType: String? = null): MediaItem {
        val builder = MediaItem.Builder().setUri(Uri.parse(url))
        mimeType?.let { builder.setMimeType(it) }
        activeDrmConfig?.let { drm ->
            val drmBuilder = MediaItem.DrmConfiguration.Builder(drm.uuid)
                .setMultiSession(drm.multiSession)
            if (!drm.licenseUrl.isNullOrEmpty()) {
                drmBuilder.setLicenseUri(drm.licenseUrl)
                drmBuilder.setForceDefaultLicenseUri(true)
            }
            if (drm.licenseHeaders.isNotEmpty()) {
                drmBuilder.setLicenseRequestHeaders(drm.licenseHeaders)
            }
            builder.setDrmConfiguration(drmBuilder.build())
        }
        return builder.build()
    }

    private fun detectAndCreateMediaItem(url: String): MediaItem {
        if (!url.startsWith("http") && !url.startsWith("rtmp")) {
            Log.w(TAG, "Invalid URL scheme: $url")
        }

        val extension = url.substringAfterLast('.', "").lowercase()
        val containsFormat = getFormatIdentifierFromUrl(url)

        val detectedFormat = when {
            containsFormat.isNotEmpty() && supportedFormats.containsKey(containsFormat) -> {
                Log.d(TAG, "Format detected from URL: $containsFormat")
                supportedFormats[containsFormat]
            }
            extension.isNotEmpty() && supportedFormats.containsKey(extension) -> {
                Log.d(TAG, "Format detected from extension: $extension")
                supportedFormats[extension]
            }
            url.contains("/hls/") || url.contains("playlist") || url.contains("manifest") -> {
                Log.d(TAG, "HLS format inferred from URL pattern")
                supportedFormats["m3u8"]
            }
            url.contains("/dash/") -> {
                Log.d(TAG, "DASH format inferred from URL pattern")
                supportedFormats["mpd"]
            }
            else -> {
                Log.d(TAG, "No specific format detected, using auto-detection")
                null
            }
        }

        detectedFormat?.let {
            Log.d(TAG, "Setting MIME type: $it")
        }

        // Do NOT infer live status from URL keywords. ExoPlayer auto-detects live
        // streams from the HLS/DASH manifest and applies the correct windowing.
        // Forcing live configuration onto VOD content breaks seeking and hides the
        // seek bar. Actual live status is resolved later via isCurrentMediaItemDynamic.

        return buildMediaItem(url, detectedFormat)
    }

    private fun getFormatIdentifierFromUrl(url: String): String {
        val formatIdentifiers = listOf(
            "format=m3u8", "format=mpd", "format=hls", "format=dash", "format=mp4",
            "type=m3u8", "type=mpd", "type=hls", "type=dash", "type=mp4",
            "playlist_type=m3u8", "stream_type=hls",
            "/hls/", "/dash/", "/m3u8/", "/mpd/"
        )

        for (identifier in formatIdentifiers) {
            if (url.lowercase().contains(identifier.lowercase())) {
                return if (identifier.contains("=")) {
                    identifier.substringAfter('=')
                } else {
                    identifier.replace("/", "")
                }
            }
        }
        return ""
    }

    private fun tryHttpsUrl(httpUrl: String): String {
        return if (httpUrl.startsWith("http://")) {
            "https://" + httpUrl.substring(7)
        } else {
            httpUrl
        }
    }

    private fun createAlternativeMediaItem(url: String): MediaItem? {
        if (!url.startsWith("http://")) {
            return null
        }
        val httpsUrl = tryHttpsUrl(url)
        return detectAndCreateMediaItem(httpsUrl)
    }

    private fun onDecoderUnsupported() {
        if (isFinishing || isDestroyed) return

        progressBar.visibility = View.GONE
        player?.pause()

        val streamUrl = channelStreamUrl
        errorTextView.text = "This video uses a format (10-bit HEVC) that your device can't play in the built-in player."
        errorTextView.visibility = View.VISIBLE
        playerView.visibility = View.GONE
        errorTextView.setOnClickListener {
            errorTextView.visibility = View.GONE
            playerView.visibility = View.VISIBLE
            progressBar.visibility = View.VISIBLE
            hasRetriedPositionReset = false
            playbackPosition = 0L
            player?.apply {
                seekToDefaultPosition()
                prepare()
                play()
            }
        }

        val dialog = android.app.AlertDialog.Builder(this)
            .setMessage("This video uses a format (10-bit HEVC) that your device can't play in the built-in player.")
            .setPositiveButton("Open in another player") { dialogInterface, _ ->
                dialogInterface.dismiss()
                if (!streamUrl.isNullOrBlank()) {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(Uri.parse(streamUrl), "video/*")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(Intent.createChooser(intent, "Open with"))
                    } catch (e: ActivityNotFoundException) {
                        Toast.makeText(this, "No other video player installed", Toast.LENGTH_LONG).show()
                    } catch (e: Exception) {
                        Log.e(TAG, "Error opening external player", e)
                        Toast.makeText(this, "No other video player installed", Toast.LENGTH_LONG).show()
                    }
                } else {
                    Toast.makeText(this, "No other video player installed", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Close") { dialogInterface, _ ->
                dialogInterface.dismiss()
                finish()
            }
            .setOnCancelListener {
                finish()
            }
            .create()

        dialog.setOnShowListener {
            val positiveBtn = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            positiveBtn?.isFocusable = true
            positiveBtn?.isFocusableInTouchMode = true
            positiveBtn?.requestFocus()
            val negativeBtn = dialog.getButton(DialogInterface.BUTTON_NEGATIVE)
            negativeBtn?.isFocusable = true
            negativeBtn?.isFocusableInTouchMode = true
        }

        try {
            dialog.show()
        } catch (e: Exception) {
            Log.e(TAG, "Error showing unsupported decoder dialog", e)
        }
    }

    private fun resetPlaybackRetryState() {
        formatRetryIndex = -1
        hasTriedFfmpegExtractorFallback = false
        triedHeaderWorkaround = false
        attemptedHeaderSignatures.clear()
        hasRefreshedCurrentStream = false
        hasRetriedPositionReset = false
        hasTriedNetworkReset = false
    }

    private fun showRecoveryExhausted() {
        showError("Unable to resume playback after trying alternate streams. Try another quality or provider.")
    }

    private fun isDecoderError(error: PlaybackException): Boolean {
        return error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
    }

    /**
     * Switches the failing track type (video or audio) from hardware/platform MediaCodec
     * to NextLib's bundled FFmpeg software decoder and re-prepares the current item.
     */
    private fun tryFallbackToSoftwareDecoder(error: PlaybackException): Boolean {
        val activePlayer = player ?: return false
        val manager = decoderManager ?: return false
        if (!FfmpegLibrary.isAvailable()) return false

        val exoError = error as? ExoPlaybackException
        val rendererTrackType = if (
            exoError != null &&
            exoError.type == ExoPlaybackException.TYPE_RENDERER &&
            exoError.rendererIndex in 0 until activePlayer.rendererCount
        ) {
            activePlayer.getRendererType(exoError.rendererIndex)
        } else {
            null
        }

        val targetTrackType = decideSoftwareDecoderFallback(
            rendererTrackType = rendererTrackType,
            videoIsFfmpeg = manager.videoMode == DecoderMode.FFMPEG,
            audioIsFfmpeg = manager.audioMode == DecoderMode.FFMPEG
        ) ?: return false

        val resumePosition = if (!activePlayer.isCurrentMediaItemLive) {
            activePlayer.currentPosition.takeIf { it > 0L } ?: playbackPosition
        } else {
            0L
        }

        progressBar.visibility = View.VISIBLE
        errorTextView.visibility = View.GONE
        playerView.visibility = View.VISIBLE

        if (targetTrackType == C.TRACK_TYPE_AUDIO) {
            Log.w(TAG, "Audio decoder failed (${error.errorCodeName}); falling back to FFmpeg software decoder")
            manager.selectAudioDecoder(DecoderMode.FFMPEG)
        } else {
            Log.w(TAG, "Video decoder failed (${error.errorCodeName}); falling back to FFmpeg software decoder")
            manager.selectVideoDecoder(DecoderMode.FFMPEG)
        }

        // DecoderManager.select() skips prepare() when playbackState is already STATE_IDLE (as in onPlayerError).
        if (resumePosition > 0L) {
            activePlayer.seekTo(resumePosition)
        }
        if (activePlayer.playbackState == Player.STATE_IDLE) {
            activePlayer.prepare()
        }
        activePlayer.playWhenReady = playWhenReady
        return true
    }

    private fun handlePlayerError(error: PlaybackException) {
        if (isDecoderError(error)) {
            if (tryFallbackToSoftwareDecoder(error)) return
            Log.e("PlayerActivity", "Decoder error ${error.errorCodeName}: ${error.message}")
            onDecoderUnsupported()
            return
        }

        Log.e(TAG, "Playback error: ${error.errorCodeName}", error)
        if (streamRecovery.isExhausted) {
            showRecoveryExhausted()
            return
        }

        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            Log.d(TAG, "Handling ERROR_CODE_BEHIND_LIVE_WINDOW - seeking to live edge")
            player?.apply {
                seekToDefaultPosition()
                prepare()
            }
            Toast.makeText(this, "Reconnecting to live stream...", Toast.LENGTH_SHORT).show()
            return
        }

        if (error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE) {
            Log.w(TAG, "Handling ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE (currentPos=${player?.currentPosition}, playbackPos=$playbackPosition)")
            if (!hasRetriedPositionReset) {
                hasRetriedPositionReset = true
                playbackPosition = 0L
                Log.d(TAG, "Attempting recovery by restarting from beginning (position 0)")
                player?.apply {
                    seekToDefaultPosition()
                    prepare()
                }
                Toast.makeText(this, "Stream position out of range, restarting...", Toast.LENGTH_SHORT).show()
                return
            }
            if (tryNextStreamCandidate()) return
            tryNextFormat()
            return
        }

        val errorCause = error.cause?.message ?: error.message ?: "Unknown error"
        Log.e(TAG, "Error details: $errorCause")

        var cleartextError = false
        var hlsParsingError = false
        var formatError = false
        var sourceError = false

        try {
            cleartextError = error.errorCode == PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ||
                error.cause?.cause?.message?.contains("Cleartext HTTP traffic") == true
        } catch (e: Exception) {
            Log.e(TAG, "Error checking for cleartext error", e)
        }

        try {
            hlsParsingError = error.cause?.message?.let {
                it.contains("Input does not start with the #EXTM3U header") ||
                it.contains("contentIsMalformed=true")
            } == true
        } catch (e: Exception) {
            Log.e(TAG, "Error checking for HLS parsing error", e)
        }

        try {
            formatError = error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
                error.cause?.message?.let { it.contains("Format") || it.contains("No decoder") } == true
        } catch (e: Exception) {
            Log.e(TAG, "Error checking for format error", e)
        }

        try {
            sourceError = error.errorCodeName == "ERROR_CODE_IO_UNSPECIFIED" ||
                    error.errorCodeName == "ERROR_CODE_IO_BAD_HTTP_STATUS"
        } catch (e: Exception) {
            Log.e(TAG, "Error checking for source error", e)
        }

        // Detect the "unrecognized container" case that is common for extension-less
        // IPTV streams. ExoPlayer defaults to a progressive (extractor) source and none
        // of the extractors can read an HLS/TS/DASH stream, producing this error.
        var containerUnsupported = false
        try {
            containerUnsupported =
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ||
                error.cause?.message?.contains("UnrecognizedInputFormatException") == true ||
                error.cause?.message?.contains("None of the available extractors") == true
        } catch (e: Exception) {
            Log.e(TAG, "Error checking for container unsupported error", e)
        }

        // HTTP 403 Forbidden: the host is rejecting the request, usually because it
        // wants a Referer/Origin or a browser User-Agent. Retry once with those headers
        // before falling back to other mirrors. Cascading MIME types can't fix this.
        var forbiddenError = false
        try {
            val cause = error.cause
            val httpCode = if (cause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
                cause.responseCode
            } else -1
            forbiddenError = error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS &&
                (httpCode == 403 || httpCode == 401 ||
                 (httpCode == -1 && (error.cause?.message?.contains("403") == true ||
                                     error.cause?.message?.contains("401") == true)))
        } catch (e: Exception) {
            Log.e(TAG, "Error checking for 403", e)
        }

        val isNetworkOrHostError = isConnectivityError(error) || NetworkErrorUtils.isHostUnreachable(error)

        val httpCode = (error.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode ?: -1
        val isRateLimit = httpCode == 429 || httpCode == 509 ||
            error.message?.contains("429", ignoreCase = true) == true ||
            error.cause?.message?.contains("429", ignoreCase = true) == true ||
            error.cause?.message?.contains("limit", ignoreCase = true) == true ||
            error.cause?.message?.contains("quota", ignoreCase = true) == true ||
            error.cause?.message?.contains("bandwidth", ignoreCase = true) == true

        val isHttpServerError = (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS && httpCode != 401 && httpCode != 403) ||
            isRateLimit ||
            (httpCode in listOf(400, 404, 408, 410, 429, 500, 502, 503, 504, 509, 520, 521, 522, 523, 524))

        if (!forbiddenError && (isNetworkOrHostError || isHttpServerError)) {
            Log.w(TAG, "Stream failed with network/server error (${error.errorCodeName}: ${error.cause?.message}, HTTP $httpCode). Attempting recovery...")
            if (tryNextStreamCandidate()) return
            if (isNetworkOrHostError && !hasTriedNetworkReset && !channelStreamUrl.isNullOrBlank()) {
                hasTriedNetworkReset = true
                DnsPreferenceManager.clearCache()
                applyStreamAndReload(channelStreamUrl!!, requestHeaders, preserveRetryHistory = true, preserveNetworkReset = true)
                return
            }
            if (tryRefreshCurrentStream("Connection failed, trying another server...", "Network connection failed. Try another source or check DNS settings.")) {
                return
            }
        }

        when {
            cleartextError && channelStreamUrl?.startsWith("http://") == true -> {
                Log.d(TAG, "Attempting to use HTTPS instead of HTTP")
                val httpsUrl = tryHttpsUrl(channelStreamUrl ?: "")
                playStream(httpsUrl)
                return
            }
            forbiddenError -> {
                Log.d(TAG, "401/403 Forbidden - running multi-stage recovery")
                if (handle403Recovery()) return
                // Fall through to show the error below.
            }
            hlsParsingError -> {
                if (streamRecovery.isRecovering) {
                    if (!tryNextStreamCandidate()) tryNextFormat()
                    return
                }
                if (channelStreamUrl?.lowercase()?.endsWith(".m3u8") == true) {
                    Log.d(TAG, "HLS parsing failed, trying direct media without format hint")
                    val genericMediaItem = buildMediaItem(channelStreamUrl ?: "")
                    player?.apply {
                        clearMediaItems()
                        setMediaItem(genericMediaItem)
                        prepare()
                    }
                    return
                } else {
                    Log.d(TAG, "HLS parsing failed, trying raw URI")
                    val nonHlsMediaItem = buildMediaItem(channelStreamUrl ?: "")
                    player?.apply {
                        clearMediaItems()
                        setMediaItem(nonHlsMediaItem)
                        prepare()
                    }
                    return
                }
            }
            formatError -> {
                Log.d(TAG, "Format/source error, trying alternative format")
                tryAlternativeFormat(channelStreamUrl ?: "")
                return
            }
            containerUnsupported -> {
                Log.d(TAG, "Container unsupported, cascading through known stream formats")
                tryNextFormat()
                return
            }
            sourceError -> {
                if (tryNextStreamCandidate()) return
                tryAlternativeFormat(channelStreamUrl ?: "")
                return
            }
        }

        val isUnknownHost = NetworkErrorUtils.isUnknownHost(error)
        if (isNetworkOrHostError && !forbiddenError) terminalNetworkError = error

        errorTextView.visibility = View.VISIBLE
        playerView.visibility = View.GONE
        errorTextView.setOnClickListener {
            errorTextView.visibility = View.GONE
            playerView.visibility = View.VISIBLE
            progressBar.visibility = View.VISIBLE
            hasRetriedPositionReset = false
            hasTriedNetworkReset = false
            hasRefreshedCurrentStream = false
            playbackPosition = 0L
            DnsPreferenceManager.clearCache()
            val retryUrl = channelStreamUrl
            if (!retryUrl.isNullOrBlank()) {
                applyStreamAndReload(retryUrl, requestHeaders, preserveRetryHistory = false)
            } else {
                player?.apply {
                    seekToDefaultPosition()
                    prepare()
                }
            }
        }

        errorTextView.text = when {
            forbiddenError -> "This source refused the connection (403). It may be expired or region-locked. Try another quality or provider."
            hlsParsingError -> "Invalid stream format. This stream may not be available."
            cleartextError -> "Insecure connection not allowed. Try using an HTTPS stream or check app settings."
            formatError -> "This media format is not supported on your device."
            isUnknownHost -> "Unable to reach stream server (host not found). The stream domain may be expired, offline, or blocked."
            error.errorCodeName == "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED" ||
            error.errorCodeName == "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT" ->
                "Network connection failed. The server is unreachable or timed out. Please try another source or check DNS settings."
            error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ->
                "Playback position is out of range or this stream ended. Tap here to restart from beginning."
            error.errorCode == PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED ->
                "This stream's DRM scheme is not supported on your device."
            error.errorCode == PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED ->
                "DRM provisioning failed on this device."
            error.errorCode == PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED ->
                "Failed to acquire DRM license for this stream."
            error.errorCode == PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION ||
            error.errorCode == PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR ->
                "DRM decryption failed for this stream."
            error.errorCodeName == "ERROR_CODE_AUDIO_TRACK_INIT_FAILED" ->
                "Audio format not supported by your device."
            else -> "Playback error: ${error.errorCodeName}"
        }
    }

    /**
     * Cascades through known streaming container MIME types one at a time.
     * Each attempt re-prepares the player forcing a specific MIME type, which selects
     * the correct MediaSource (HLS/DASH/SS/Progressive). If that attempt also fails,
     * onPlayerError routes back here to try the next format. When all formats are
     * exhausted a final error is shown.
     */
    private fun tryNextFormat() {
        val streamUrl = channelStreamUrl
        if (streamUrl.isNullOrBlank()) {
            showFormatExhaustedError()
            return
        }

        formatRetryIndex++

        if (formatRetryIndex >= formatRetryMimeTypes.size) {
            if (tryFfmpegMediaSourceFallback(streamUrl)) return
            Log.e(TAG, "Exhausted all format options for stream")
            showFormatExhaustedError()
            return
        }

        val mimeType = formatRetryMimeTypes[formatRetryIndex]
        Log.d(TAG, "Format retry ${formatRetryIndex + 1}/${formatRetryMimeTypes.size}: ${mimeType ?: "auto-detect"}")

        try {
            errorTextView.visibility = View.GONE
            playerView.visibility = View.VISIBLE
            progressBar.visibility = View.VISIBLE

            player?.apply {
                clearMediaItems()
                setMediaItem(buildMediaItem(streamUrl, mimeType))
                prepare()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error preparing format ${mimeType ?: "auto-detect"}: ${e.message}", e)
            // Advance to the next format immediately if this one threw synchronously
            tryNextFormat()
        }
    }

    private fun tryFfmpegMediaSourceFallback(streamUrl: String): Boolean {
        val dataSources = mediaDataSourceFactory
        val activePlayer = player
        if (!shouldTryFfmpegExtractorFallback(
                streamUrl = streamUrl,
                alreadyTried = hasTriedFfmpegExtractorFallback,
                hasDataSourceFactory = dataSources != null && activePlayer != null,
                ffmpegAvailable = FfmpegLibrary.isAvailable()
            )
        ) {
            return false
        }
        hasTriedFfmpegExtractorFallback = true
        return try {
            Log.d(TAG, "Falling back to FFmpeg progressive container extractor")
            val mediaSource = FfmpegMediaSourceFactory(dataSources!!).createMediaSource(
                MediaItem.fromUri(Uri.parse(streamUrl))
            )
            errorTextView.visibility = View.GONE
            playerView.visibility = View.VISIBLE
            progressBar.visibility = View.VISIBLE
            activePlayer!!.apply {
                clearMediaItems()
                setMediaSource(mediaSource)
                prepare()
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error preparing FFmpeg media source fallback: ${e.message}", e)
            false
        }
    }

    private fun showFormatExhaustedError() {
        formatRetryIndex = -1
        hasTriedFfmpegExtractorFallback = false
        // Before giving up, try the next mirror/quality for this item, if any.
        if (tryNextStreamCandidate()) return
        errorTextView.visibility = View.VISIBLE
        playerView.visibility = View.GONE
        errorTextView.setOnClickListener {
            errorTextView.visibility = View.GONE
            playerView.visibility = View.VISIBLE
            progressBar.visibility = View.VISIBLE
            hasRetriedPositionReset = false
            playbackPosition = 0L
            player?.apply {
                seekToDefaultPosition()
                prepare()
                play()
            }
        }
        progressBar.visibility = View.GONE
        errorTextView.text = "Unable to play this stream. The source may be expired or unsupported. Try another quality or provider."
    }

    private fun handle403Recovery(): Boolean {
        if (retryWithEnhancedHeaders()) return true
        if (tryNextStreamCandidate()) return true
        if (tryRefreshCurrentStream("Refreshing expired stream link...", "Stream blocked by the server (403). Try another source.")) return true
        return false
    }

    /** Falls back to the next stream mirror/quality for the current item. */
    private fun tryNextStreamCandidate(): Boolean {
        if (currentStreamIndex + 1 >= streamCandidates.size) return false
        currentStreamIndex++
        triedHeaderWorkaround = false // give the new mirror its own header recovery sequence
        attemptedHeaderSignatures.clear()
        val next = streamCandidates[currentStreamIndex]
        Log.d(TAG, "Falling back to stream ${currentStreamIndex + 1}/${streamCandidates.size}")
        Toast.makeText(this, "Trying another source...", Toast.LENGTH_SHORT).show()
        applyStreamAndReload(next.url, next.headers, preserveRetryHistory = false)
        return true
    }

    /**
     * Retries the current stream after a 401/403 using ordered header/UA/cookie strategies
     * without repeating a header combination that has already failed.
     */
    private fun retryWithEnhancedHeaders(): Boolean {
        val url = channelStreamUrl
        if (url.isNullOrBlank()) return false

        attemptedHeaderSignatures.add(Http403RetryPlanner.signatureOf(requestHeaders, requestUserAgent))
        val attempt = Http403RetryPlanner.nextAttempt(
            streamUrl = url,
            pageUrl = intent?.getStringExtra("movie_link"),
            currentHeaders = requestHeaders,
            currentUserAgent = requestUserAgent,
            attemptedSignatures = attemptedHeaderSignatures
        ) ?: return false

        attemptedHeaderSignatures.add(attempt.signature)
        triedHeaderWorkaround = true
        if (attempt.evictWafCookies) {
            playerCookieJar.evictWafCookies(url)
        }
        val enhanced = HashMap<String, String>(attempt.headers.size + 1)
        enhanced.putAll(attempt.headers)
        enhanced["User-Agent"] = attempt.userAgent
        return applyStreamAndReload(
            url = url,
            headers = enhanced,
            preserveRetryHistory = true,
            recoveryVariant = attempt.signature,
            showExhaustedOnLimit = false
        )
    }

    private fun tryRefreshCurrentStream(
        toastMessage: String,
        failureMessage: String
    ): Boolean {
        if (hasRefreshedCurrentStream || isRefreshingCurrentStream) return false
        val resolver = StreamResolverHolder.resolver ?: return false
        val pUrl = providerUrl?.takeIf { it.isNotBlank() } ?: return false
        val sVal = scraperValue?.takeIf { it.isNotBlank() } ?: return false
        val currentEp = episodeList.getOrNull(currentEpisodeIndex)
        val resolveLink = currentEp?.link?.takeIf { it.isNotBlank() }
            ?: intent?.getStringExtra("movie_link")?.substringBefore('#')?.takeIf { it.isNotBlank() }
            ?: return false
        val resolveType = currentEp?.type?.takeIf { it.isNotBlank() } ?: "movie"

        hasRefreshedCurrentStream = true
        isRefreshingCurrentStream = true
        terminalNetworkError = null
        progressBar.visibility = View.VISIBLE
        errorTextView.visibility = View.GONE
        Toast.makeText(this, toastMessage, Toast.LENGTH_SHORT).show()

        val resolutionToken = episodeResolution.begin(EpisodeResolutionSession.Operation.REFRESH)
        resolver.resolve(pUrl, sVal, resolveLink, resolveType) { streams, _ ->
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (!episodeResolution.consume(EpisodeResolutionSession.Operation.REFRESH, resolutionToken)) return@runOnUiThread
                isRefreshingCurrentStream = false
                val failedSignature = Http403RetryPlanner.signatureOf(requestHeaders, requestUserAgent)
                val refreshed = ArrayList(
                    selectRefreshedStreamCandidates(
                        candidates = (streams ?: emptyList()).map(::normalizeStreamOption),
                        failedUrl = channelStreamUrl,
                        failedSignature = failedSignature
                    )
                )
                val first = refreshed.firstOrNull()
                if (first == null || first.url.isBlank()) {
                    progressBar.visibility = View.GONE
                    showError(failureMessage)
                    return@runOnUiThread
                }
                streamCandidates = refreshed
                currentStreamIndex = 0
                triedHeaderWorkaround = false
                attemptedHeaderSignatures.clear()
                applyStreamAndReload(first.url, first.headers, preserveRetryHistory = false)
            }
        }
        return true
    }

    /** Rebuilds the player when a mirror or header change needs a new data source. */
    private fun applyStreamAndReload(
        url: String,
        headers: Map<String, String>?,
        preserveRetryHistory: Boolean = false,
        preserveNetworkReset: Boolean = false,
        recoveryVariant: String? = null,
        showExhaustedOnLimit: Boolean = true
    ): Boolean {
        player?.let { activePlayer ->
            streamRecovery.capture(
                activePlayer.currentPosition, activePlayer.duration, activePlayer.isCurrentMediaItemDynamic
            )
        }
        val (cleanUrl, mergedHeaders) = mergeStreamUrlAndHeaders(url, headers)
        val recoveryLimit = streamRecovery.reserveReplacement(cleanUrl, recoveryVariant)
        if (recoveryLimit != null) {
            if (showExhaustedOnLimit) showRecoveryExhausted()
            return false
        }
        releasePlayer()
        isUserScrubbing = false
        channelStreamUrl = cleanUrl
        formatRetryIndex = -1
        hasTriedFfmpegExtractorFallback = false
        playbackPosition = 0L
        hasRetriedPositionReset = false
        if (!preserveNetworkReset) {
            hasTriedNetworkReset = false
        }
        if (!preserveRetryHistory) {
            triedHeaderWorkaround = false
            attemptedHeaderSignatures.clear()
        }
        intent.putExtra("channel_stream_url", cleanUrl)
        writeIntentHeaders(intent, mergedHeaders)
        errorTextView.visibility = View.GONE
        playerView.visibility = View.VISIBLE
        progressBar.visibility = View.VISIBLE
        if (::bottomQualityAction.isInitialized) bottomQualityAction.alpha = 0.65f
        lastAnnouncedAtmosTrackKey = null
        hideDolbyAtmosBadgeImmediate()
        setupPlayer()
        return true
    }

    private fun tryAlternativeFormat(streamUrl: String) {
        // Delegate to the cascading format retry which handles failures sequentially.
        tryNextFormat()
    }

    private fun setupBackButton() {
        backBtn.setOnClickListener {
            Log.d(TAG, "Back button clicked")
            finish()
        }
    }

    private fun setupPlayPauseButton() {
        playPauseBtn.setOnClickListener {
            activePlaybackPlayer()?.let {
                if (it.isPlaying) {
                    it.pause()
                    playPauseBtn.setImageResource(R.drawable.play_icon)
                } else {
                    it.play()
                    playPauseBtn.setImageResource(R.drawable.pause_icon)
                }
            }
        }
        // Long-press to change playback speed.
        playPauseBtn.setOnLongClickListener {
            showPlaybackSpeedDialog()
            true
        }
    }

    private fun showPlaybackSpeedDialog() {
        val p = player ?: return
        val speeds = floatArrayOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        val current = p.playbackParameters.speed

        showSidePanelOverlay(desiredWidthDp = 240, startPaddingDp = 64) { container ->
            var activeView: View? = null
            speeds.forEach { speed ->
                val isNormal = kotlin.math.abs(speed - 1.0f) < 0.01f
                val isSelected = kotlin.math.abs(speed - current) < 0.01f
                val label = if (isNormal) "Normal" else "${speed}x"
                val item = createSidePanelItem(label, isSelected, textSizeSp = 18f) {
                    player?.setPlaybackSpeed(speed)
                    if (::speedLabel.isInitialized) {
                        speedLabel.text = if (isNormal) "Speed" else "${speed}x"
                    }
                    hideSidePanelOverlay()
                    Toast.makeText(this@PlayerActivity, "Speed: $label", Toast.LENGTH_SHORT).show()
                }
                if (isSelected) activeView = item
                container.addView(item)
            }
            activeView
        }
    }

    private fun createSidePanelHeader(title: String): TextView {
        val density = resources.displayMetrics.density
        return TextView(this).apply {
            text = title
            textSize = 19f
            setTextColor(android.graphics.Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding((10 * density).toInt(), 0, (10 * density).toInt(), (10 * density).toInt())
        }
    }

    private fun createSidePanelItem(
        label: String,
        isSelected: Boolean,
        textSizeSp: Float = 16f,
        enabled: Boolean = true,
        onClick: () -> Unit
    ): TextView {
        val density = resources.displayMetrics.density
        val padV = (9 * density).toInt()
        val padH = (10 * density).toInt()
        val activeColor = android.graphics.Color.parseColor("#2DD4BF")
        val inactiveColor = if (enabled) {
            android.graphics.Color.parseColor("#F2FFFFFF")
        } else {
            android.graphics.Color.parseColor("#80FFFFFF")
        }
        return TextView(this).apply {
            text = label
            textSize = textSizeSp
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(if (isSelected) activeColor else inactiveColor)
            setTypeface(null, if (isSelected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            setPadding(padH, padV, padH, padV)
            if (enabled) {
                setBackgroundResource(R.drawable.bg_player_pill_ripple)
                isClickable = true
                isFocusable = true
                applyApplePressFeedback(this)
                setOnClickListener { onClick() }
            }
        }
    }

    private fun showSidePanelOverlay(
        desiredWidthDp: Int,
        startPaddingDp: Int,
        topPaddingDp: Int = 16,
        gravity: Int = android.view.Gravity.CENTER_VERTICAL,
        buildContent: (LinearLayout) -> View?
    ) {
        if (!::sidePanelOverlay.isInitialized || !::sidePanelScroll.isInitialized || !::sidePanelContent.isInitialized) return
        val density = resources.displayMetrics.density
        val maxPanelPx = (resources.displayMetrics.widthPixels * 0.65f).toInt()
        val widthPx = minOf((desiredWidthDp * density).toInt(), maxPanelPx)
        sidePanelScroll.layoutParams = (sidePanelScroll.layoutParams as android.widget.FrameLayout.LayoutParams).apply {
            width = widthPx
        }
        sidePanelContent.gravity = gravity
        sidePanelContent.setPadding(
            (startPaddingDp * density).toInt(),
            (topPaddingDp * density).toInt(),
            (28 * density).toInt(),
            (16 * density).toInt()
        )
        sidePanelContent.removeAllViews()
        val focusTarget = buildContent(sidePanelContent)

        playerView.hideController()
        sidePanelOverlay.animate().cancel()
        sidePanelScroll.animate().cancel()
        sidePanelOverlay.alpha = 0f
        sidePanelOverlay.visibility = View.VISIBLE
        sidePanelScroll.translationX = 32f * density
        sidePanelOverlay.animate().alpha(1f).setDuration(180L).start()
        sidePanelScroll.animate()
            .translationX(0f)
            .setDuration(200L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        focusTarget?.requestFocus()
    }

    private fun hideSidePanelOverlay(immediate: Boolean = false) {
        if (!::sidePanelOverlay.isInitialized || sidePanelOverlay.visibility != View.VISIBLE) return
        sidePanelOverlay.animate().cancel()
        sidePanelScroll.animate().cancel()
        if (immediate) {
            sidePanelOverlay.visibility = View.GONE
            sidePanelOverlay.alpha = 1f
            sidePanelScroll.translationX = 0f
            return
        }
        val slideOutPx = 24f * resources.displayMetrics.density
        sidePanelScroll.animate().translationX(slideOutPx).setDuration(150L).start()
        sidePanelOverlay.animate()
            .alpha(0f)
            .setDuration(150L)
            .withEndAction {
                sidePanelOverlay.visibility = View.GONE
                sidePanelOverlay.alpha = 1f
                sidePanelScroll.translationX = 0f
            }
            .start()
    }

    private fun setupNavigationButtons() {
        prevBtn.setOnClickListener {
            activePlaybackPlayer()?.let {
                val newPosition = maxOf(0, it.currentPosition - 10000)
                requestPlaybackSeek(it, newPosition)
            }
        }

        nextBtn.setOnClickListener {
            activePlaybackPlayer()?.let {
                val dur = it.duration
                val safeMax = if (dur > 0 && dur != C.TIME_UNSET) (dur - 2000L).coerceAtLeast(0L) else Long.MAX_VALUE
                val newPosition = minOf(safeMax, it.currentPosition + 10000L)
                requestPlaybackSeek(it, newPosition)
            }
        }

        prevEpisodeCenterBtn.setOnClickListener {
            if (hasPreviousEpisode()) {
                playEpisodeAt(currentEpisodeIndex - 1)
            } else {
                player?.let { requestPlaybackSeek(it, 0L) }
            }
        }

        nextEpisodeCenterBtn.setOnClickListener {
            playNextEpisode()
        }

        nextEpisodeAction.setOnClickListener { playNextEpisode() }
        updateNextEpisodeButtonVisibility()
    }

    private fun showMoreOptionsMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        val repeatTitle = when (player?.repeatMode) {
            Player.REPEAT_MODE_ONE -> "Repeat: One"
            Player.REPEAT_MODE_ALL -> "Repeat: All"
            else -> "Repeat: Off"
        }
        popup.menu.add(0, 1, 0, repeatTitle)
        popup.menu.add(0, 2, 1, "Audio Track")
        popup.menu.add(0, 3, 2, "Playback Speed")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> toggleRepeatMode()
                2 -> showAudioTrackSelector()
                3 -> showPlaybackSpeedDialog()
            }
            true
        }
        popup.show()
    }

    private fun toggleRepeatMode() {
        player?.let {
            when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> {
                    it.repeatMode = Player.REPEAT_MODE_ONE
                    Toast.makeText(this, "Repeat One", Toast.LENGTH_SHORT).show()
                }
                Player.REPEAT_MODE_ONE -> {
                    it.repeatMode = Player.REPEAT_MODE_ALL
                    Toast.makeText(this, "Repeat All", Toast.LENGTH_SHORT).show()
                }
                else -> {
                    it.repeatMode = Player.REPEAT_MODE_OFF
                    Toast.makeText(this, "Repeat Off", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun applyApplePressFeedback(vararg views: View) {
        val overshoot = OvershootInterpolator(1.4f)
        views.forEach { view ->
            view.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.animate().cancel()
                        v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(75L).start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().cancel()
                        v.animate().scaleX(1f).scaleY(1f).setDuration(180L).setInterpolator(overshoot).start()
                    }
                }
                false
            }
        }
    }

    private fun updateTopSubtitle() {
        if (!::videoSubtitle.isInitialized) return
        val parts = mutableListOf<String>()
        if (episodeList.isNotEmpty() && currentEpisodeIndex >= 0) {
            parts.add("Ep ${currentEpisodeIndex + 1}/${episodeList.size}")
        }
        val p = player
        if (isLiveStream) {
            parts.add("LIVE")
        } else if (p != null && p.duration != C.TIME_UNSET && p.duration > 0) {
            val sb = StringBuilder()
            val fmt = java.util.Formatter(sb, java.util.Locale.getDefault())
            parts.add(androidx.media3.common.util.Util.getStringForTime(sb, fmt, p.duration))
        }
        val height = p?.videoSize?.height ?: 0
        if (height > 0) {
            parts.add("${height}p")
        }
        currentProgramTitle?.takeIf { it.isNotBlank() }?.let {
            parts.add(it)
        }
        if (parts.isEmpty()) {
            videoSubtitle.visibility = View.GONE
        } else {
            videoSubtitle.text = parts.joinToString(" • ")
            videoSubtitle.visibility = View.VISIBLE
        }
    }

    /**
     * Setup TV-specific D-pad navigation
     */
    private fun setupTvNavigation() {
        // Setup focus animations for all buttons
        // Animation setup removed as TvUtils is not present

        // Set initial focus to play/pause button
        playPauseBtn.requestFocus()

        Log.d(TAG, "TV navigation setup complete")
    }

    /**
     * Setup auto-hide for TV controller
     */
    private fun setupTvControllerAutoHide() {
        controllerHideHandler = Handler(Looper.getMainLooper())
        controllerHideRunnable = Runnable {
            if (!isFinishing && !isDestroyed) {
                playerView.hideController()
            }
        }
    }

    /**
     * Reset the controller auto-hide timer
     */
    private fun resetControllerHideTimer() {
        controllerHideHandler?.removeCallbacks(controllerHideRunnable!!)
        controllerHideHandler?.postDelayed(controllerHideRunnable!!, TV_CONTROLLER_TIMEOUT)
    }

    /**
     * Handle D-pad and media key events for TV
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (!isTvMode) {
            return super.onKeyDown(keyCode, event)
        }

        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (::sidePanelOverlay.isInitialized && sidePanelOverlay.visibility == View.VISIBLE) {
                hideSidePanelOverlay()
                return true
            }
            finish()
            return true
        }

        // Show controller on any key press
        if (!playerView.isControllerFullyVisible) {
            playerView.showController()
            resetControllerHideTimer()
        } else {
            resetControllerHideTimer()
        }

        when (keyCode) {
            // Media control keys
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                togglePlayPause()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                player?.play()
                updatePlayPauseButton(true)
                return true
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                player?.pause()
                updatePlayPauseButton(false)
                return true
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                seekForward()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                seekBackward()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_STOP -> {
                player?.stop()
                return true
            }

            // D-pad navigation when controller is hidden
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (!playerView.isControllerFullyVisible) {
                    togglePlayPause()
                    return true
                }
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (!playerView.isControllerFullyVisible) {
                    seekBackward()
                    showSeekFeedback(-TV_SEEK_INCREMENT)
                    return true
                }
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (!playerView.isControllerFullyVisible) {
                    seekForward()
                    showSeekFeedback(TV_SEEK_INCREMENT)
                    return true
                }
            }
        }

        return super.onKeyDown(keyCode, event)
    }

    /**
     * Toggle play/pause state
     */
    private fun togglePlayPause() {
        activePlaybackPlayer()?.let {
            if (it.isPlaying) {
                it.pause()
                playPauseBtn.setImageResource(R.drawable.play_icon)
            } else {
                it.play()
                playPauseBtn.setImageResource(R.drawable.pause_icon)
            }
        }
    }

    /**
     * Seek forward by TV_SEEK_INCREMENT
     */
    private fun seekForward() {
        activePlaybackPlayer()?.let {
            val dur = it.duration
            val safeMax = if (dur > 0 && dur != C.TIME_UNSET) (dur - 2000L).coerceAtLeast(0L) else Long.MAX_VALUE
            val newPosition = minOf(safeMax, it.currentPosition + TV_SEEK_INCREMENT)
            requestPlaybackSeek(it, newPosition)
        }
    }

    /**
     * Seek backward by TV_SEEK_INCREMENT
     */
    private fun seekBackward() {
        activePlaybackPlayer()?.let {
            val newPosition = maxOf(0, it.currentPosition - TV_SEEK_INCREMENT)
            requestPlaybackSeek(it, newPosition)
        }
    }

    /**
     * Show visual feedback for seek operations on TV
     */
    private fun showSeekFeedback(seekAmount: Long) {
        val direction = if (seekAmount > 0) "+" else ""
        val seconds = seekAmount / 1000
        Toast.makeText(this, "${direction}${seconds}s", Toast.LENGTH_SHORT).show()
    }

    /**
     * Enter Picture-in-Picture mode
     */
    fun enterPipMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                val params = buildPipParams()
                enterPictureInPictureMode(params)
            } else {
                Toast.makeText(this, "PiP not supported", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "PiP requires Android 8.0+", Toast.LENGTH_SHORT).show()
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(): PictureInPictureParams {
        val aspectRatio = Rational(16, 9)
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(aspectRatio)

        // Add play/pause action
        val actions = ArrayList<RemoteAction>()
        val isPlaying = player?.isPlaying == true

        val actionIntent = Intent(if (isPlaying) ACTION_PIP_PAUSE else ACTION_PIP_PLAY)
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            PIP_REQUEST_CODE,
            actionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val icon = Icon.createWithResource(
            this,
            if (isPlaying) R.drawable.pause_icon else R.drawable.play_icon
        )
        val title = if (isPlaying) "Pause" else "Play"

        actions.add(RemoteAction(icon, title, title, pendingIntent))
        builder.setActions(actions)

        return builder.build()
    }

    private fun setupPipReceiver() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            pipReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    when (intent?.action) {
                        ACTION_PIP_PLAY -> {
                            player?.play()
                            updatePipActions()
                        }
                        ACTION_PIP_PAUSE -> {
                            player?.pause()
                            updatePipActions()
                        }
                    }
                }
            }

            val filter = IntentFilter().apply {
                addAction(ACTION_PIP_PLAY)
                addAction(ACTION_PIP_PAUSE)
            }
            // ContextCompat applies RECEIVER_NOT_EXPORTED only on API 33+ and registers
            // correctly on Android 12 (where that flag isn't a valid registerReceiver arg).
            androidx.core.content.ContextCompat.registerReceiver(
                this,
                pipReceiver,
                filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun updatePipActions() {
        if (isInPipMode) {
            setPictureInPictureParams(buildPipParams())
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
        if (!playbackStarted && !isInPipMode) stopPlaybackOwnership()
        scheduleConnectivityRecovery()

        if (isInPictureInPictureMode) {
            // Hide controls in PiP
            hideSidePanelOverlay(immediate = true)
            playerView.useController = false
            topController.visibility = View.GONE
            bottomController.visibility = View.GONE
            if (::unlockBtn.isInitialized) unlockBtn.visibility = View.GONE
        } else {
            // Show controls when exiting PiP (unless screen is locked)
            playerView.useController = !isScreenLocked
            topController.visibility = View.VISIBLE
            bottomController.visibility = View.VISIBLE
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Auto-enter PiP when user presses home (if playing)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && player?.isPlaying == true && !isTvMode) {
            enterPipMode()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        try {
            super.onConfigurationChanged(newConfig)
            when (newConfig.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> setupFullscreenWithNotch()
                Configuration.ORIENTATION_PORTRAIT -> showSystemUi()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error handling configuration change", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        try {
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
            )
            supportActionBar?.hide()
        } catch (e: Exception) {
            Log.e(TAG, "Error hiding system UI", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun showSystemUi() {
        try {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
            supportActionBar?.show()
        } catch (e: Exception) {
            Log.e(TAG, "Error showing system UI", e)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        try {
            super.onSaveInstanceState(outState)
            channelName?.let {
                outState.putString("channel_name", it)
            }
            channelStreamUrl?.let {
                outState.putString("channel_stream_url", it)
            }
            updateStartPosition()
        } catch (e: Exception) {
            Log.e(TAG, "Error saving instance state", e)
        }
    }

    private fun updateStartPosition() {
        try {
            activePlaybackPlayer()?.let {
                playbackPosition = it.currentPosition
                playWhenReady = it.playWhenReady

                if (intent?.getBooleanExtra("watch_history_enabled", false) == true) {
                    val title = intent?.getStringExtra("channel_name") ?: ""
                    val mLink = intent?.getStringExtra("movie_link") ?: ""
                    val mImage = intent?.getStringExtra("movie_image") ?: ""
                    val pUrl = intent?.getStringExtra("provider_url") ?: ""
                    val sVal = intent?.getStringExtra("scraper_value") ?: ""

                    if (mLink.isNotEmpty() && it.duration > 0) {
                        WatchHistoryRepository.saveProgress(
                            context = this,
                            title = title,
                            link = mLink,
                            streamUrl = channelStreamUrl ?: "",
                            imageUrl = mImage,
                            providerUrl = pUrl,
                            scraperValue = sVal,
                            position = playbackPosition,
                            duration = it.duration
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error updating start position", e)
        }
    }

    override fun onStart() {
        super.onStart()
        playbackStarted = true
        if (!ownsPlayback && !channelStreamUrl.isNullOrBlank()) {
            ownsPlayback = true
            connectivityMonitor.start()
            setupPlayer()
        }
    }

    override fun onStop() {
        super.onStop()
        playbackStarted = false
        if (!isInPipMode) stopPlaybackOwnership()
    }

    private fun stopPlaybackOwnership() {
        if (!ownsPlayback) return
        ownsPlayback = false
        connectivityMonitor.stop()
        connectivityRecovery.stopObserving()
        episodeResolution.invalidateAll()
        isRefreshingCurrentStream = false
        if (isResolvingNextEpisode) {
            isResolvingNextEpisode = false
            hasAutoPlayedNextEpisode = false
            if (::nextEpisodeAction.isInitialized) nextEpisodeAction.isEnabled = true
        }
        clearPrefetchedNextEpisode()
        player?.let { active ->
            if (!active.isCurrentMediaItemDynamic && active.currentMediaItem != null) {
                lifecycleResumePosition = streamRecovery.latestRequestedSeekMs ?: active.currentPosition
            }
        }
        releasePlayer()
        connectivityStatus.visibility = View.GONE
    }

    private fun scheduleConnectivityRecovery() {
        connectivityHandler.removeCallbacks(connectivityCheck)
        if (ownsPlayback) connectivityHandler.post(connectivityCheck)
    }

    private fun isConnectivityError(error: PlaybackException): Boolean =
        error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            (error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED && NetworkErrorUtils.isHostUnreachable(error))

    private fun shouldDeferConnectivityFailure(): Boolean = ownsPlayback &&
        connectivityRecovery.shouldDeferFailure(
            PlaybackRecoveryCoordinator.classify(channelStreamUrl), SystemClock.elapsedRealtime()
        )

    private fun deferProbe(url: String, item: MediaItem, position: Long) {
        deferredRecovery = DeferredRecovery(
            retry = { probeAndPrepare(url, item, position) },
            exhausted = { showRecoveryExhausted() }
        )
        scheduleConnectivityRecovery()
    }

    private fun evaluateConnectivityRecovery() {
        val active = player ?: return
        if (!ownsPlayback || isFinishing || isDestroyed) return
        val pending = deferredRecovery
        val source = PlaybackRecoveryCoordinator.classify(channelStreamUrl)
        val now = SystemClock.elapsedRealtime()
        val deadline = retryDeadlineMs
        if (deadline != null) {
            when {
                connectivityRecovery.isUnavailable(source) || !active.playWhenReady ||
                    active.playbackState != Player.STATE_BUFFERING -> retryDeadlineMs = null
                now < deadline -> {
                    connectivityHandler.postDelayed(connectivityCheck, deadline - now)
                    return
                }
                else -> {
                    retryDeadlineMs = null
                    if (!streamRecovery.isExhausted &&
                        (tryNextStreamCandidate() || tryRefreshCurrentStream(
                            getString(R.string.playback_reconnecting), getString(R.string.playback_recovery_failed)
                        ))) return
                    if (active.playbackState == Player.STATE_BUFFERING) active.stop()
                    showRecoveryExhausted()
                    return
                }
            }
        }
        val playback = when {
            pending != null -> PlaybackRecoveryCoordinator.Playback.FAILED
            active.playbackState == Player.STATE_BUFFERING && active.playWhenReady && !isRefreshingCurrentStream ->
                PlaybackRecoveryCoordinator.Playback.BUFFERING
            active.playbackState == Player.STATE_ENDED -> PlaybackRecoveryCoordinator.Playback.INACTIVE
            else -> PlaybackRecoveryCoordinator.Playback.HEALTHY
        }
        val decision = connectivityRecovery.decide(
            source, playback, now, terminalNetworkError != null
        )
        connectivityStatus.visibility = if (decision.offline && !isInPipMode) View.VISIBLE else View.GONE
        when (decision.action) {
            PlaybackRecoveryCoordinator.Action.RETRY -> {
                deferredRecovery = null
                terminalNetworkError = null
                if (pending != null) pending.retry() else retryCurrentSource(active)
            }
            PlaybackRecoveryCoordinator.Action.EXHAUSTED -> {
                deferredRecovery = null
                terminalNetworkError = null
                if (pending != null) {
                    pending.exhausted()
                } else if (active.playerError != null || active.playbackState == Player.STATE_BUFFERING) {
                    if (active.playbackState == Player.STATE_BUFFERING) active.stop()
                    showRecoveryExhausted()
                }
            }
            PlaybackRecoveryCoordinator.Action.NONE -> Unit
        }
        decision.delayMs?.let { connectivityHandler.postDelayed(connectivityCheck, it) }
    }

    private fun retryCurrentSource(active: ExoPlayer?) {
        if (active == null || active !== player || active.currentMediaItem == null) return
        ++preparationGeneration
        Log.d(TAG, "Retrying the current source after a network change (playWhenReady=${active.playWhenReady})")
        errorTextView.visibility = View.GONE
        playerView.visibility = View.VISIBLE
        val dynamic = active.isCurrentMediaItemDynamic || active.isCurrentMediaItemLive
        // stop() keeps the playlist and position while cancelling a stalled load.
        if (active.playbackState == Player.STATE_BUFFERING) active.stop()
        val outstanding = streamRecovery.latestRequestedSeekMs
        when (PlaybackRecoveryCoordinator.seekForRetry(dynamic, outstanding)) {
            PlaybackRecoveryCoordinator.Seek.LIVE_EDGE -> active.seekToDefaultPosition()
            PlaybackRecoveryCoordinator.Seek.OUTSTANDING -> outstanding?.let {
                if (it != active.currentPosition) active.seekTo(it)
            }
            PlaybackRecoveryCoordinator.Seek.KEEP -> Unit
        }
        active.prepare()
        if (active.playWhenReady) {
            retryDeadlineMs = SystemClock.elapsedRealtime() + CONNECTIVITY_RETRY_TIMEOUT_MS
            scheduleConnectivityRecovery()
        }
    }

    private fun releasePlayer() {
        ++preparationGeneration
        connectivityRecovery.sourceReplaced()
        deferredRecovery = null
        terminalNetworkError = null
        retryDeadlineMs = null
        connectivityHandler.removeCallbacks(connectivityCheck)
        try {
            try {
                decoderManager?.detach()
            } catch (e: Exception) {
                Log.e(TAG, "Error detaching decoder manager", e)
            }
            decoderManager = null
            mediaDataSourceFactory = null
            stopProgressBarUpdates()
            player?.let { exoPlayer ->
                try {
                    // Remove all listeners first
                    playerListener?.let { listener ->
                        exoPlayer.removeListener(listener)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error removing listener", e)
                }

                try {
                    updateStartPosition()
                } catch (e: Exception) {
                    Log.e(TAG, "Error updating start position during release", e)
                }

                try {
                    exoPlayer.stop()
                } catch (e: Exception) {
                    Log.e(TAG, "Error stopping player", e)
                }

                try {
                    exoPlayer.clearMediaItems()
                } catch (e: Exception) {
                    Log.e(TAG, "Error clearing media items", e)
                }

                try {
                    exoPlayer.release()
                } catch (e: Exception) {
                    Log.e(TAG, "Error releasing player", e)
                }
                player = null
            }
            playerView.player = null
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing player", e)
        }
    }

    override fun onDestroy() {
        episodeResolution.invalidateAll()
        try {
            stopPlaybackOwnership()
            connectivityHandler.removeCallbacksAndMessages(null)
            try {
                decoderManager?.detach()
            } catch (e: Exception) {
                Log.e(TAG, "Error detaching decoder manager", e)
            }
            decoderManager = null
            stopProgressBarUpdates()
            releasePlayer()
            exoProgressView = null
            exoPositionView = null
            exoDurationView = null
            playerCookieJar.clearSession()
            seekThumbnailProvider.release()
            hidePanelsHandler.removeCallbacksAndMessages(null)
            dolbyAtmosHandler.removeCallbacksAndMessages(null)
            lockOverlayHandler.removeCallbacksAndMessages(null)
            progressBarHandler?.removeCallbacksAndMessages(null)
            progressBarHandler = null
            progressBarRunnable = null

            // Clean up TV controller handler
            controllerHideHandler?.removeCallbacksAndMessages(null)
            controllerHideHandler = null
            controllerHideRunnable = null

            // Unregister PiP receiver
            pipReceiver?.let {
                try {
                    unregisterReceiver(it)
                } catch (e: Exception) {
                    Log.e(TAG, "Error unregistering PiP receiver", e)
                }
            }
            pipReceiver = null

            super.onDestroy()
        } catch (e: Exception) {
            Log.e(TAG, "Error in onDestroy", e)
            super.onDestroy()
        }
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (::sidePanelOverlay.isInitialized && sidePanelOverlay.visibility == View.VISIBLE) {
            hideSidePanelOverlay()
            return
        }
        super.onBackPressed()
    }

    private fun updatePlayPauseButton(isPlaying: Boolean) {
        if (isFinishing || isDestroyed) return
        try {
            playPauseBtn.setImageResource(
                if (isPlaying) R.drawable.pause_icon else R.drawable.play_icon
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error updating play/pause button", e)
        }
    }

    private fun showError(message: String) {
        errorTextView.visibility = View.VISIBLE
        errorTextView.text = message
        playerView.visibility = View.GONE
        progressBar.visibility = View.GONE
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupSwipeGestures() {
        swipeGestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                volumeAccumulator = 0f
                isScrolling = false
                return true
            }

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                isScrolling = true
                val startEvent = e1 ?: return false
                val viewWidth = playerView.width

                // Disney+ Hotstar UI: Left 50% = Brightness, Right 50% = Volume
                if (startEvent.x < viewWidth * 0.5f) {
                    adjustBrightness(distanceY)
                } else {
                    adjustVolume(distanceY)
                }
                return true
            }
        })

        playerView.setOnTouchListener { _, event ->
            if (isScreenLocked) {
                if (event.action == MotionEvent.ACTION_UP) {
                    showUnlockButtonBriefly()
                }
                return@setOnTouchListener true
            }
            swipeGestureDetector.onTouchEvent(event)

            val action = event.action
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                val wasScrolling = isScrolling
                if (isScrolling) {
                    hidePanelsWithDelay()
                }
                isScrolling = false
                wasScrolling
            } else {
                isScrolling
            }
        }
    }

    private fun adjustBrightness(distanceY: Float) {
        val layoutParams = window.attributes
        var currentBrightness = layoutParams.screenBrightness

        if (currentBrightness < 0) {
            currentBrightness = try {
                android.provider.Settings.System.getInt(
                    contentResolver,
                    android.provider.Settings.System.SCREEN_BRIGHTNESS
                ) / 255f
            } catch (e: Exception) {
                0.5f
            }
        }

        val delta = distanceY / playerView.height
        var newBrightness = currentBrightness + delta
        newBrightness = newBrightness.coerceIn(0.01f, 1.0f)

        layoutParams.screenBrightness = newBrightness
        window.attributes = layoutParams

        showBrightnessPanel((newBrightness * 100).toInt())
    }

    private fun adjustVolume(distanceY: Float) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

        val delta = (distanceY / playerView.height) * maxVolume
        volumeAccumulator += delta

        val volumeChange = volumeChangeForScroll(volumeAccumulator)
        if (volumeChange != 0) {
            var newVolume = currentVolume + volumeChange
            newVolume = newVolume.coerceIn(0, maxVolume)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVolume, 0)
            volumeAccumulator -= volumeChange
            showVolumePanel(newVolume, maxVolume)
        } else {
            showVolumePanel(currentVolume, maxVolume)
        }
    }

    private fun volumeChangeForScroll(accumulator: Float): Int {
        return if (accumulator >= 1.0f) {
            accumulator.toInt()
        } else if (accumulator <= -1.0f) {
            accumulator.toInt()
        } else {
            0
        }
    }

    private fun showBrightnessPanel(percentage: Int) {
        hidePanelsHandler.removeCallbacks(hidePanelsRunnable)

        volumeControlPanel.visibility = View.GONE
        brightnessControlPanel.visibility = View.VISIBLE

        brightnessProgressBar.progress = percentage
        brightnessText.text = "$percentage%"
    }

    private fun showVolumePanel(volume: Int, maxVolume: Int) {
        hidePanelsHandler.removeCallbacks(hidePanelsRunnable)

        brightnessControlPanel.visibility = View.GONE
        volumeControlPanel.visibility = View.VISIBLE

        val percentage = ((volume.toFloat() / maxVolume) * 100).toInt()
        volumeProgressBar.progress = percentage
        volumeText.text = "$percentage%"
    }

    private fun hidePanelsWithDelay() {
        hidePanelsHandler.removeCallbacks(hidePanelsRunnable)
        hidePanelsHandler.postDelayed(hidePanelsRunnable, 1000L)
    }
}

/**
 * Top-level helper in :Player checking whether the device supports HEVC Main 10 (10-bit).
 */
fun isHevcMain10Supported(): Boolean = PlayerActivity.isHevcMain10Supported()

/**
 * Formats audio and subtitle track labels prioritizing the resolved ISO language name
 * (e.g. "Hindi", "English") and stripping site-watermark domains from muxed track titles.
 */
internal object TrackLabelFormatter {
    private val DOMAIN_WATERMARK_REGEX =
        Regex("(?i)(?:https?://)?\\b[a-z0-9-]*[a-z][a-z0-9-]*(?:\\.[a-z]{2,})+\\b")
    private val EMPTY_BRACKETS_REGEX = Regex("\\(\\s*\\)|\\[\\s*\\]|\\{\\s*\\}")
    private val WRAPPED_BRACKETS_REGEX = Regex("^\\[([^\\]]+)\\]$")
    private val MULTI_SPACE_REGEX = Regex("\\s{2,}")

    private val ISO_3_TO_2 = mapOf(
        "hin" to "hi", "eng" to "en", "fre" to "fr", "fra" to "fr",
        "ger" to "de", "deu" to "de", "chi" to "zh", "zho" to "zh",
        "dut" to "nl", "nld" to "nl", "rum" to "ro", "ron" to "ro",
        "cze" to "cs", "ces" to "cs", "gre" to "el", "ell" to "el",
        "per" to "fa", "fas" to "fa", "tam" to "ta", "tel" to "te",
        "mal" to "ml", "kan" to "kn", "ben" to "bn", "mar" to "mr",
        "pan" to "pa", "guj" to "gu", "urd" to "ur", "jpn" to "ja",
        "kor" to "ko", "spa" to "es", "ita" to "it", "por" to "pt",
        "rus" to "ru", "ara" to "ar", "tur" to "tr", "tha" to "th",
        "vie" to "vi", "ind" to "id", "pol" to "pl", "ukr" to "uk"
    )

    fun resolveLanguageName(languageCode: String?): String? {
        val raw = languageCode?.trim()?.replace('_', '-') ?: return null
        if (raw.isEmpty() || raw.equals("und", ignoreCase = true) || raw.equals("unknown", ignoreCase = true)) {
            return null
        }
        val base = raw.substringBefore('-').lowercase(java.util.Locale.ROOT)
        val mapped = ISO_3_TO_2[base]
        val normalizedTag = if (mapped != null) mapped else raw
        return try {
            val locale = java.util.Locale.forLanguageTag(normalizedTag)
            val display = locale.getDisplayLanguage(java.util.Locale.ENGLISH)
            if (display.isBlank() || display.equals(normalizedTag, ignoreCase = true) || display.equals(base, ignoreCase = true)) {
                null
            } else {
                display
            }
        } catch (_: Exception) {
            null
        }
    }

    fun cleanTrackLabel(rawLabel: String?): String {
        if (rawLabel.isNullOrBlank()) return ""
        var cleaned = DOMAIN_WATERMARK_REGEX.replace(rawLabel, "")
        cleaned = EMPTY_BRACKETS_REGEX.replace(cleaned, "")
        cleaned = cleaned.trim().trim('-', '|', '•', '_', ':', '/')
        cleaned = MULTI_SPACE_REGEX.replace(cleaned, " ")
        WRAPPED_BRACKETS_REGEX.matchEntire(cleaned)?.let { match ->
            cleaned = match.groupValues[1].trim()
        }
        return cleaned
    }

    fun format(
        languageCode: String?,
        rawLabel: String?,
        channelCount: Int,
        trackIndex: Int,
        isAudio: Boolean
    ): String {
        val langName = resolveLanguageName(languageCode)
        val cleanedLabel = cleanTrackLabel(rawLabel)
        val channelText = if (isAudio && channelCount > 0) {
            when (channelCount) {
                1 -> "Mono"
                2 -> "Stereo"
                6 -> "5.1"
                8 -> "7.1"
                else -> "${channelCount}ch"
            }
        } else {
            null
        }

        val baseName = when {
            langName != null -> {
                val redundant = cleanedLabel.isEmpty() ||
                    cleanedLabel.equals(langName, ignoreCase = true) ||
                    (channelText != null && cleanedLabel.equals(channelText, ignoreCase = true))
                if (redundant) {
                    langName
                } else if (cleanedLabel.length <= 12) {
                    "$langName ($cleanedLabel)"
                } else {
                    "$langName • $cleanedLabel"
                }
            }
            cleanedLabel.isNotEmpty() -> cleanedLabel
            else -> "Track ${trackIndex + 1}"
        }

        return if (channelText != null && !baseName.contains(channelText, ignoreCase = true)) {
            "$baseName ($channelText)"
        } else {
            baseName
        }
    }
}

