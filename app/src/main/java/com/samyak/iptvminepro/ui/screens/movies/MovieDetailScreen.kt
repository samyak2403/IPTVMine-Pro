package com.samyak.iptvminepro.ui.screens.movies

import android.app.Activity
import android.net.Uri
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.navigation.NavController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.model.*
import com.samyak.iptvminepro.provider.VegaProviderRunner
import com.samyak.iptvminepro.provider.VegaStreamFallbackEngine
import com.samyak.player.PlayerActivity
import com.samyak.iptvminepro.ui.components.MovieDetailShimmerPlaceholder
import com.samyak.player.EpisodeItem
import com.samyak.player.QualityChoice
import com.samyak.player.StreamOption
import com.samyak.iptvminepro.ui.screens.settings.DetailBackgroundMode
import com.samyak.iptvminepro.ui.screens.settings.DetailBackgroundPreferenceManager
import com.samyak.iptvminepro.ui.theme.ColorPrimary
import com.samyak.iptvminepro.ui.theme.ColorPrimaryDark
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.components.SegmentedWatchProgressBar
import com.samyak.player.WatchHistoryEntry
import com.samyak.player.WatchHistoryRepository
import com.samyak.iptvminepro.utils.CinemetaExtrasResolver
import com.samyak.iptvminepro.utils.CreditPerson
import com.samyak.iptvminepro.utils.EpisodeBadgeMeta
import com.samyak.iptvminepro.provider.FavouriteItem
import com.samyak.iptvminepro.provider.FavouritesRepository
import com.samyak.iptvminepro.utils.EpisodeMetadata
import com.samyak.iptvminepro.utils.EpisodeThumbnailResolver
import com.samyak.iptvminepro.utils.MovieExtras
import com.samyak.iptvminepro.utils.SimilarTitle
import com.samyak.iptvminepro.utils.ResolvedTrailer
import com.samyak.iptvminepro.utils.TitleUtils
import com.samyak.iptvminepro.utils.TrailerResolver
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovieDetailScreen(
    link: String,
    providerUrl: String,
    scraperValue: String,
    navController: NavController
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val runner = remember { VegaProviderRunner(context) }
    DisposableEffect(Unit) { onDispose { runner.destroy() } }
    val cleanLink = remember(link) { link.split('#')[0] }

    // Downloads write to app-specific storage + MediaStore (scoped storage), so no
    // runtime permission is needed on Android 10+ (API 29+). Only legacy devices
    // (API <= 28) require WRITE_EXTERNAL_STORAGE. Requiring it on Android 11+ would be a
    // permanent denial (the permission is capped at API 29 in the manifest).
    val storagePermissions = remember { arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) }

    var pendingDownload by remember {
        mutableStateOf<Triple<String, String, Map<String, String>?>?>(null)
    }

    val performDownload: (String, String, Map<String, String>?) -> Unit = { dlUrl, dlTitle, dlHeaders ->
        com.samyak.iptvminepro.download.DownloadManager.download(
            title = dlTitle,
            downloadUrl = dlUrl,
            headers = dlHeaders
        )
        Toast.makeText(context, "Added to downloads queue", Toast.LENGTH_SHORT).show()
    }

    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.values.all { it }
        if (granted) {
            pendingDownload?.let { performDownload(it.first, it.second, it.third) }
        } else {
            Toast.makeText(context, "Storage permission is required to download videos.", Toast.LENGTH_LONG).show()
        }
        pendingDownload = null
    }

    val downloadWithPermissionCheck: (String, String, Map<String, String>?) -> Unit = { dlUrl, dlTitle, dlHeaders ->
        val needsLegacyWrite = android.os.Build.VERSION.SDK_INT <= android.os.Build.VERSION_CODES.P
        val hasPermission = !needsLegacyWrite ||
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            performDownload(dlUrl, dlTitle, dlHeaders)
        } else {
            pendingDownload = Triple(dlUrl, dlTitle, dlHeaders)
            permissionLauncher.launch(storagePermissions)
        }
    }

    var meta by remember { mutableStateOf<VegaMeta?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    var seriesWatchEntries by remember(cleanLink) { mutableStateOf<List<WatchHistoryEntry>>(emptyList()) }
    val latestWatchEntry = remember(seriesWatchEntries) { seriesWatchEntries.firstOrNull() }
    var isFavourite by remember(cleanLink) { mutableStateOf(FavouritesRepository.isFavourite(context, cleanLink)) }
    val detailLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(detailLifecycleOwner, cleanLink, link) {
        fun refreshProgress() {
            seriesWatchEntries = WatchHistoryRepository.getWatchHistory(context).filter {
                it.link == cleanLink || it.link == link || it.link.startsWith("$cleanLink#")
            }
            isFavourite = FavouritesRepository.isFavourite(context, cleanLink)
        }
        refreshProgress()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshProgress()
            }
        }
        detailLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { detailLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Episodes state
    var episodesMap by remember { mutableStateOf<Map<String, List<VegaLink>>>(emptyMap()) }
    var loadingEpisodesLinks by remember { mutableStateOf<Set<String>>(emptySet()) }
    var episodeErrorsMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var episodeMetadata by remember(cleanLink) {
        mutableStateOf<Map<Pair<Int, Int>, EpisodeMetadata>>(emptyMap())
    }

    // Stream resolution state
    var streamsToSelect by remember { mutableStateOf<List<VegaStream>?>(null) }
    var streamsToDownload by remember { mutableStateOf<List<VegaStream>?>(null) }
    var resolvingStream by remember { mutableStateOf(false) }
    var streamStatusText by remember { mutableStateOf("Resolving stream links...") }
    var selectedItemTitle by remember { mutableStateOf("") }
    var selectedEpisodeContext by remember { mutableStateOf<Pair<ArrayList<EpisodeItem>, Int>?>(null) }
    var streamResolutionJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    // Selected season / quality dropdown state
    var selectedLinkIndex by remember(cleanLink) { mutableStateOf(0) }
    var linkDropdownExpanded by remember(cleanLink) { mutableStateOf(false) }

    LaunchedEffect(link) {
        isLoading = true
        error = null
        try {
            val resolvedMeta = runner.getMeta(providerUrl, scraperValue, cleanLink)
            if (resolvedMeta.title.isBlank() && resolvedMeta.linkList.isEmpty()) {
                error = "Failed to load details. The provider might be blocked by your ISP or experiencing downtime. Please try enabling a VPN or Cloudflare WARP, or configure Private DNS (Settings > Network > Private DNS: one.one.one.one) and try again."
            } else {
                meta = resolvedMeta
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Failed to load details"
            android.util.Log.e("MovieDetailScreen", "Error getting meta", e)
        } finally {
            isLoading = false
        }
    }

    val loadEpisodes: (String) -> Unit = { epLink ->
        val cleanEpLink = epLink.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        if (cleanEpLink != null && !loadingEpisodesLinks.contains(cleanEpLink)) {
            scope.launch {
                loadingEpisodesLinks = loadingEpisodesLinks + cleanEpLink
                episodeErrorsMap = episodeErrorsMap - cleanEpLink
                try {
                    val eps = runner.getEpisodes(providerUrl, scraperValue, cleanEpLink)
                    if (eps.isNotEmpty()) {
                        episodesMap = episodesMap + (cleanEpLink to eps)
                    } else {
                        episodesMap = episodesMap - cleanEpLink
                        episodeErrorsMap = episodeErrorsMap + (cleanEpLink to "No episodes found for this source.")
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    episodesMap = episodesMap - cleanEpLink
                    val errMsg = e.message ?: "Failed to load episodes"
                    episodeErrorsMap = episodeErrorsMap + (cleanEpLink to errMsg)
                    Toast.makeText(context, "Failed to load episodes: $errMsg", Toast.LENGTH_SHORT).show()
                } finally {
                    loadingEpisodesLinks = loadingEpisodesLinks - cleanEpLink
                }
            }
        }
    }

    val getResolveType: (String) -> String = { defaultType ->
        val mType = meta?.type?.lowercase() ?: ""
        when {
            mType == "series" || defaultType.equals("series", ignoreCase = true) -> "series"
            mType == "movie" || defaultType.equals("movie", ignoreCase = true) -> "movie"
            defaultType.isNotBlank() -> defaultType
            else -> "movie"
        }
    }

    fun toStreamOptions(streams: List<VegaStream>): ArrayList<StreamOption> =
        ArrayList(streams.map { s ->
            val label = listOf(s.quality.trim(), s.server.trim())
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(" • ")
                .ifEmpty { null }
            StreamOption(s.link, HashMap(s.headers ?: emptyMap()), label)
        })

    fun buildQualityChoicesForLink(
        targetLink: String?,
        episodeTitle: String? = null
    ): Pair<ArrayList<QualityChoice>, Int> {
        val m = meta ?: return Pair(arrayListOf(), -1)
        val choices = ArrayList<QualityChoice>()
        val isSeriesMeta = isMetaSeries(m)
        val targetEpNum = episodeTitle?.let {
            Regex("(?i)\\b(?:episode|ep)\\s*(\\d+)\\b").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }

        m.linkList.forEach { vegaLink ->
            val packLabel = TitleUtils.cleanTitle(vegaLink.title).ifBlank { vegaLink.title }
            val cleanEp = com.samyak.player.net.VegaEpisodeHelper.cleanOptionalField(vegaLink.episodesLink)
            if (isSeriesMeta) {
                val cachedEps = cleanEp?.let { episodesMap[it] }?.let { list ->
                    com.samyak.player.net.VegaEpisodeHelper.filterRealEpisodes(list) { ep -> ep.title }
                }
                if (!cachedEps.isNullOrEmpty()) {
                    val epIdx = findMatchingEpisodeIndex(
                        episodes = cachedEps,
                        cleanSeasonTitle = packLabel,
                        fragment = episodeTitle.orEmpty(),
                        targetEpisode = targetEpNum
                    )
                    if (epIdx >= 0) {
                        val ep = cachedEps[epIdx]
                        val firstDirect = ep.directLinks?.firstOrNull()
                        val epLink = firstDirect?.link ?: ep.episodesLink
                        if (!epLink.isNullOrBlank()) {
                            choices.add(QualityChoice(packLabel, epLink, getResolveType(firstDirect?.type ?: "series")))
                        }
                    }
                } else {
                    val dls = vegaLink.directLinks.orEmpty()
                    if (dls.size == 1) {
                        choices.add(QualityChoice(packLabel, dls[0].link, getResolveType(dls[0].type)))
                    } else if (dls.size > 1 && targetEpNum != null) {
                        val dlIdx = findMatchingDirectEpisodeIndex(
                            movieTitle = m.title,
                            cleanSeasonTitle = packLabel,
                            directLinks = dls,
                            fragment = episodeTitle.orEmpty(),
                            targetEpisode = targetEpNum
                        )
                        if (dlIdx >= 0) {
                            val dl = dls[dlIdx]
                            choices.add(QualityChoice(packLabel, dl.link, getResolveType(dl.type)))
                        }
                    }
                }
            } else {
                val dls = vegaLink.directLinks.orEmpty()
                if (dls.size == 1) {
                    choices.add(QualityChoice(packLabel, dls[0].link, getResolveType(dls[0].type)))
                } else {
                    dls.forEach { dl ->
                        val dlLabel = TitleUtils.cleanTitle(dl.title)
                        val label = if (dlLabel.isNotBlank() && !dlLabel.equals(packLabel, ignoreCase = true)) {
                            "$packLabel • $dlLabel"
                        } else {
                            packLabel
                        }
                        choices.add(QualityChoice(label, dl.link, getResolveType(dl.type)))
                    }
                }
            }
        }
        val activeIdx = targetLink?.let { tgt -> choices.indexOfFirst { it.link == tgt } } ?: -1
        return Pair(choices, activeIdx)
    }

    val launchDirectLink: (VegaDirectLink, String, String?) -> Unit = { directLink, title, overrideMovieLink ->
        streamResolutionJob?.cancel()
        streamResolutionJob = scope.launch {
            resolvingStream = true
            streamStatusText = "Resolving stream links..."
            val targetMovieLink = overrideMovieLink ?: if (isMetaSeries(meta)) {
                "$cleanLink#${android.net.Uri.encode(title)}"
            } else {
                cleanLink
            }
            try {
                val resolveType = getResolveType(directLink.type)
                val fallbackRes = VegaStreamFallbackEngine.resolveWithAutoFallback(
                    context = context,
                    runner = runner,
                    initialLink = directLink.link,
                    initialType = resolveType,
                    itemTitle = title,
                    movieTitle = meta?.title ?: title,
                    currentMeta = meta,
                    currentProviderUrl = providerUrl,
                    currentScraperValue = scraperValue,
                    onStatusUpdate = { status -> streamStatusText = status }
                )

                if (fallbackRes == null) {
                    Toast.makeText(context, "No stream links found", Toast.LENGTH_SHORT).show()
                } else {
                    val selectedStream = fallbackRes.selectedStream
                    val fallbacks = toStreamOptions(fallbackRes.allStreams)
                    val (qualityChoices, qualityIdx) = buildQualityChoicesForLink(directLink.link)
                    if (fallbackRes.message != null) {
                        Toast.makeText(context, fallbackRes.message, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Playing: ${selectedStream.server} - ${selectedStream.quality}", Toast.LENGTH_SHORT).show()
                    }
                    PlayerActivity.start(
                        context = context,
                        name = "$title - ${selectedStream.quality}",
                        streamUrl = selectedStream.link,
                        headers = selectedStream.headers,
                        watchHistoryEnabled = true,
                        movieLink = targetMovieLink,
                        movieImage = meta?.image ?: "",
                        providerUrl = providerUrl,
                        scraperValue = scraperValue,
                        streamFallbacks = fallbacks,
                        qualityChoices = qualityChoices,
                        qualityIndex = qualityIdx
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isPlayableMediaUrl(directLink.link)) {
                    val (qualityChoices, qualityIdx) = buildQualityChoicesForLink(directLink.link)
                    PlayerActivity.start(
                        context = context,
                        name = "$title - HD",
                        streamUrl = directLink.link,
                        headers = null,
                        watchHistoryEnabled = true,
                        movieLink = targetMovieLink,
                        movieImage = meta?.image ?: "",
                        providerUrl = providerUrl,
                        scraperValue = scraperValue,
                        streamFallbacks = arrayListOf(StreamOption(directLink.link, HashMap())),
                        qualityChoices = qualityChoices,
                        qualityIndex = qualityIdx
                    )
                } else {
                    Toast.makeText(context, "No stream links found: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            } finally {
                resolvingStream = false
            }
        }
    }

    val onDirectLinkClick: (VegaDirectLink, String) -> Unit = { directLink, title ->
        launchDirectLink(directLink, title, null)
    }

    val onDownloadLinkClick: (VegaDirectLink, String) -> Unit = { directLink, title ->
        streamResolutionJob?.cancel()
        streamResolutionJob = scope.launch {
            resolvingStream = true
            streamStatusText = "Resolving stream links..."
            try {
                val resolveType = getResolveType(directLink.type)
                val fallbackRes = VegaStreamFallbackEngine.resolveWithAutoFallback(
                    context = context,
                    runner = runner,
                    initialLink = directLink.link,
                    initialType = resolveType,
                    itemTitle = title,
                    movieTitle = meta?.title ?: title,
                    currentMeta = meta,
                    currentProviderUrl = providerUrl,
                    currentScraperValue = scraperValue,
                    onStatusUpdate = { status -> streamStatusText = status }
                )

                if (fallbackRes == null) {
                    Toast.makeText(context, "No stream links found for download", Toast.LENGTH_SHORT).show()
                } else {
                    val streams = fallbackRes.allStreams
                    if (fallbackRes.message != null) {
                        Toast.makeText(context, fallbackRes.message, Toast.LENGTH_SHORT).show()
                    }
                    if (streams.size == 1) {
                        downloadWithPermissionCheck(
                            streams[0].link,
                            "$title - ${streams[0].quality}",
                            streams[0].headers
                        )
                    } else {
                        selectedItemTitle = title
                        streamsToDownload = streams
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isPlayableMediaUrl(directLink.link) &&
                    !directLink.link.contains("pixeldrain", ignoreCase = true) && !directLink.link.contains("pdrain", ignoreCase = true)) {
                    downloadWithPermissionCheck(directLink.link, "$title - HD", null)
                } else {
                    Toast.makeText(context, "No stream links found for download", Toast.LENGTH_SHORT).show()
                }
            } finally {
                resolvingStream = false
            }
        }
    }

    // Resolves and plays an episode from a playlist, passing the whole playlist + index
    // to the player so its "Next Episode" button can advance through the season.
    suspend fun resolveAndPlayEpisodeItem(
        playlist: ArrayList<EpisodeItem>,
        index: Int,
        overrideMovieLink: String? = null
    ) {
        val item = playlist.getOrNull(index) ?: return
        val targetMovieLink = overrideMovieLink ?: "$cleanLink#${android.net.Uri.encode(item.title)}"
        streamStatusText = "Resolving stream links..."
        try {
            val activeMeta = meta
            val needsMetaEnrichment = activeMeta != null &&
                isMetaSeries(activeMeta) &&
                playlist.any { it.thumbnailUrl.isNullOrBlank() || it.description.isNullOrBlank() }

            val (fallbackRes, enrichedMetaMap) = kotlinx.coroutines.coroutineScope {
                val streamDeferred = async {
                    VegaStreamFallbackEngine.resolveWithAutoFallback(
                        context = context,
                        runner = runner,
                        initialLink = item.link,
                        initialType = item.type,
                        itemTitle = item.title,
                        movieTitle = activeMeta?.title ?: item.title,
                        currentMeta = activeMeta,
                        currentProviderUrl = providerUrl,
                        currentScraperValue = scraperValue,
                        onStatusUpdate = { status -> streamStatusText = status }
                    )
                }
                val metaDeferred = if (needsMetaEnrichment && activeMeta != null) {
                    async {
                        if (episodeMetadata.isNotEmpty()) {
                            episodeMetadata
                        } else {
                            withTimeoutOrNull(4_000L) {
                                EpisodeThumbnailResolver.fetchEpisodeMetadata(
                                    imdbId = activeMeta.imdbId,
                                    seriesTitle = activeMeta.title
                                )
                            }.orEmpty()
                        }
                    }
                } else null

                val res = streamDeferred.await()
                val epMeta = runCatching { metaDeferred?.await() }.getOrNull().orEmpty()
                res to epMeta
            }

            val finalPlaylist = if (enrichedMetaMap.isNotEmpty()) {
                enrichEpisodePlaylist(playlist, enrichedMetaMap, cleanLink)
            } else {
                playlist
            }

            if (fallbackRes == null) {
                Toast.makeText(context, "No stream links found", Toast.LENGTH_SHORT).show()
            } else {
                val selectedStream = fallbackRes.selectedStream
                val fallbacks = toStreamOptions(fallbackRes.allStreams)
                val (qualityChoices, qualityIdx) = buildQualityChoicesForLink(item.link, item.title)
                if (fallbackRes.message != null) {
                    Toast.makeText(context, fallbackRes.message, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Playing: ${selectedStream.server} - ${selectedStream.quality}", Toast.LENGTH_SHORT).show()
                }
                PlayerActivity.start(
                    context = context,
                    name = "${item.title} - ${selectedStream.quality}",
                    streamUrl = selectedStream.link,
                    headers = selectedStream.headers,
                    watchHistoryEnabled = true,
                    movieLink = targetMovieLink,
                    movieImage = meta?.image ?: "",
                    providerUrl = providerUrl,
                    scraperValue = scraperValue,
                    episodes = finalPlaylist,
                    episodeIndex = index,
                    streamFallbacks = fallbacks,
                    qualityChoices = qualityChoices,
                    qualityIndex = qualityIdx
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isPlayableMediaUrl(item.link) &&
                !item.link.contains("pixeldrain", ignoreCase = true) && !item.link.contains("pdrain", ignoreCase = true)) {
                val (qualityChoices, qualityIdx) = buildQualityChoicesForLink(item.link, item.title)
                PlayerActivity.start(
                    context = context,
                    name = "${item.title} - HD",
                    streamUrl = item.link,
                    headers = null,
                    watchHistoryEnabled = true,
                    movieLink = targetMovieLink,
                    movieImage = meta?.image ?: "",
                    providerUrl = providerUrl,
                    scraperValue = scraperValue,
                    episodes = playlist,
                    episodeIndex = index,
                    streamFallbacks = arrayListOf(StreamOption(item.link, HashMap())),
                    qualityChoices = qualityChoices,
                    qualityIndex = qualityIdx
                )
            } else {
                Toast.makeText(context, "No stream links found for this episode", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val playEpisodeFromPlaylist: (ArrayList<EpisodeItem>, Int) -> Unit = { playlist, index ->
        if (playlist.getOrNull(index) != null) {
            streamResolutionJob?.cancel()
            streamResolutionJob = scope.launch {
                resolvingStream = true
                try {
                    resolveAndPlayEpisodeItem(playlist, index, overrideMovieLink = null)
                } finally {
                    resolvingStream = false
                }
            }
        }
    }

    val onSelectQualityForTarget: (
        targetLink: String,
        targetType: String,
        title: String,
        playlistContext: Pair<ArrayList<EpisodeItem>, Int>?
    ) -> Unit = { targetLink, targetType, title, playlistContext ->
        streamResolutionJob?.cancel()
        streamResolutionJob = scope.launch {
            resolvingStream = true
            streamStatusText = "Loading available servers..."
            try {
                val fallbackRes = VegaStreamFallbackEngine.resolveWithAutoFallback(
                    context = context,
                    runner = runner,
                    initialLink = targetLink,
                    initialType = getResolveType(targetType),
                    itemTitle = title,
                    movieTitle = meta?.title ?: title,
                    currentMeta = meta,
                    currentProviderUrl = providerUrl,
                    currentScraperValue = scraperValue,
                    onStatusUpdate = { status -> streamStatusText = status }
                )
                val streams = fallbackRes?.allStreams.orEmpty()
                if (streams.isEmpty()) {
                    Toast.makeText(context, "No stream servers found", Toast.LENGTH_SHORT).show()
                } else {
                    selectedItemTitle = title
                    selectedEpisodeContext = playlistContext
                    streamsToSelect = streams
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, "Error loading servers: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                resolvingStream = false
            }
        }
    }


    val isBlackTheme = LocalIsBlackTheme.current

    // Force white status bar icons so they're visible over the dark movie backdrop
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
        }
    }

    // Restore icons appropriately when leaving this screen
    DisposableEffect(isBlackTheme) {
        onDispose {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !isBlackTheme
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isBlackTheme) Color(0xFF000000) else Color(0xFF0F0E13))
    ) {
        if (isLoading) {
            // Skeleton is drawn by the AnimatedVisibility overlay below so it can crossfade out.
        } else if (error != null) {
            val composition by rememberLottieComposition(
                LottieCompositionSpec.RawRes(R.raw.under_maintenance)
            )
            val progress by animateLottieCompositionAsState(
                composition = composition,
                iterations = LottieConstants.IterateForever
            )

            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    LottieAnimation(
                        composition = composition,
                        progress = { progress },
                        modifier = Modifier.size(220.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = error ?: "Unknown error occurred",
                        color = Color.White,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = {
                            isLoading = true
                            error = null
                            scope.launch {
                                try {
                                    val resolvedMeta = runner.getMeta(providerUrl, scraperValue, cleanLink)
                                    if (resolvedMeta.title.isBlank() && resolvedMeta.linkList.isEmpty()) {
                                        error = "Failed to load details. The provider might be blocked by your ISP or experiencing downtime. Please try enabling a VPN or Cloudflare WARP, or configure Private DNS (Settings > Network > Private DNS: one.one.one.one) and try again."
                                    } else {
                                        meta = resolvedMeta
                                    }
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    error = e.message ?: "Failed to load details"
                                } finally {
                                    isLoading = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26A69A))
                    ) {
                        Text("Retry")
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .align(Alignment.TopStart),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledIconButton(
                        onClick = { navController.popBackStack() },
                        modifier = Modifier.size(40.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White
                        ),
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        } else meta?.let { movieMeta ->
            val scrollState = rememberScrollState()
            val isSeries = remember(movieMeta) { isMetaSeries(movieMeta) }

            LaunchedEffect(movieMeta.title, movieMeta.imdbId, isSeries) {
                if (isSeries) {
                    episodeMetadata = EpisodeThumbnailResolver.fetchEpisodeMetadata(
                        imdbId = movieMeta.imdbId,
                        seriesTitle = movieMeta.title
                    )
                }
            }

            // Ensure the season of the most recently watched episode has its episodes loaded
            // even when it isn't the default index 0 season in the dropdown.
            LaunchedEffect(isSeries, latestWatchEntry?.link, movieMeta) {
                val entry = latestWatchEntry ?: return@LaunchedEffect
                if (!isSeries || movieMeta.linkList.isEmpty()) return@LaunchedEffect
                val frag = decodeHistoryFragment(entry.link)
                val (targetS, _) = TitleUtils.extractSeasonAndEpisode(frag, entry.title)
                val matchedIdx = findMatchingSeasonIndex(
                    movieMeta = movieMeta,
                    fragment = frag,
                    entryTitle = entry.title,
                    targetSeason = targetS,
                    fallbackIndex = selectedLinkIndex
                )
                val cleanEp = com.samyak.player.net.VegaEpisodeHelper.cleanOptionalField(
                    movieMeta.linkList.getOrNull(matchedIdx)?.episodesLink
                )
                if (cleanEp != null &&
                    !episodesMap.containsKey(cleanEp) &&
                    !loadingEpisodesLinks.contains(cleanEp)
                ) {
                    loadEpisodes(cleanEp)
                }
            }

            val episodeWatchSnapshot = remember(seriesWatchEntries, movieMeta, episodesMap, isSeries) {
                buildSeriesWatchSnapshot(
                    entries = seriesWatchEntries,
                    movieMeta = movieMeta,
                    episodesMap = episodesMap,
                    isSeries = isSeries,
                    fallbackSeasonIndex = selectedLinkIndex
                )
            }

            val watchProgressFraction = remember(
                isSeries,
                latestWatchEntry,
                episodeWatchSnapshot,
                movieMeta,
                episodesMap,
                episodeMetadata
            ) {
                if (!isSeries) {
                    val entry = latestWatchEntry
                    if (entry != null && entry.duration > 0L) {
                        (entry.position.toFloat() / entry.duration.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                } else {
                    val totalEps = computeTotalSeriesEpisodesForMeta(
                        movieMeta = movieMeta,
                        episodesMap = episodesMap,
                        episodeMetadata = episodeMetadata
                    )
                    TitleUtils.computeSeriesOverallProgress(
                        uniqueEpisodeContributions = episodeWatchSnapshot.uniqueContributions,
                        totalEpisodeCount = totalEps
                    )
                }
            }

            val resolvedImageUrl = remember(movieMeta.image, cleanLink) {
                resolveMediaImageUrl(movieMeta.image, cleanLink)
            }

            val refererHeader = remember(resolvedImageUrl) {
                extractImageReferer(resolvedImageUrl)
            }

            val backgroundMode by DetailBackgroundPreferenceManager.observeMode(context)
            var resolvedTrailer by remember(cleanLink) { mutableStateOf<ResolvedTrailer?>(null) }
            var isTrailerMuted by remember(cleanLink) { mutableStateOf(true) }
            var trailerPlaybackFailed by remember(cleanLink) { mutableStateOf(false) }

            LaunchedEffect(movieMeta.imdbId, movieMeta.title, movieMeta.type, backgroundMode) {
                if (backgroundMode == DetailBackgroundMode.TRAILER) {
                    trailerPlaybackFailed = false
                    if (resolvedTrailer == null) {
                        resolvedTrailer = TrailerResolver.resolveTrailer(
                            imdbId = movieMeta.imdbId,
                            title = movieMeta.title,
                            mediaType = movieMeta.type
                        )
                    }
                }
            }

            val heroVisibleThresholdPx = with(LocalDensity.current) { 360.dp.toPx() }
            val isHeroVisible by remember {
                derivedStateOf { scrollState.value < heroVisibleThresholdPx }
            }

            var movieExtras by remember(cleanLink) { mutableStateOf<MovieExtras?>(null) }
            var isLoadingExtras by remember(cleanLink) { mutableStateOf(false) }

            val tmdbApiKey = remember(context) {
                com.samyak.iptvminepro.ui.screens.settings.TmdbApiKeyPreferenceManager.getApiKey(context)
            }

            LaunchedEffect(movieMeta.title, movieMeta.imdbId, isSeries, tmdbApiKey) {
                isLoadingExtras = true
                try {
                    movieExtras = CinemetaExtrasResolver.fetchExtras(
                        imdbId = movieMeta.imdbId,
                        title = movieMeta.title,
                        isSeries = isSeries,
                        tmdbApiKey = tmdbApiKey
                    )
                } finally {
                    isLoadingExtras = false
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
            ) {
                HeroBackdropWithTrailer(
                    resolvedImageUrl = resolvedImageUrl,
                    refererHeader = refererHeader,
                    resolvedTrailer = resolvedTrailer,
                    backgroundMode = backgroundMode,
                    isMuted = isTrailerMuted,
                    isHeroVisible = isHeroVisible,
                    trailerPlaybackFailed = trailerPlaybackFailed,
                    onToggleMute = { isTrailerMuted = !isTrailerMuted },
                    onTrailerFailed = { trailerPlaybackFailed = true },
                    onBackClick = { navController.popBackStack() }
                )


                // Info Section - overlaps upward into the hero backdrop
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .offset(y = (-90).dp),   // Deeper overlap into tall backdrop
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Small poster card
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .width(110.dp)
                            .height(160.dp)
                            .border(1.dp, Color(0xFF2C2A36), RoundedCornerShape(12.dp)),
                        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(resolvedImageUrl)
                                .apply {
                                    addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                                    if (refererHeader != null) {
                                        addHeader("Referer", refererHeader)
                                    }
                                }
                                .crossfade(true)
                                .build(),
                            contentDescription = movieMeta.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Metadata details
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(top = 64.dp)
                    ) {
                        Text(
                            text = movieMeta.title,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Badge for type (Movie / Series)
                            SuggestionChip(
                                onClick = {},
                                label = { Text(movieMeta.type.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                colors = SuggestionChipDefaults.suggestionChipColors(
                                    labelColor = Color(0xFF26A69A),
                                    containerColor = Color(0xFF26A69A).copy(alpha = 0.15f)
                                ),
                                border = null,
                                modifier = Modifier.height(28.dp)
                            )
                            val ratingText = movieExtras?.rating.orEmpty()
                            if (ratingText.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFFF5C518).copy(alpha = 0.16f),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Star,
                                            contentDescription = "Rating",
                                            tint = Color(0xFFF5C518),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = ratingText,
                                            color = Color(0xFFF5C518),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            Surface(
                                onClick = {
                                    val added = FavouritesRepository.toggleFavourite(
                                        context,
                                        FavouriteItem(
                                            title = movieMeta.title,
                                            link = cleanLink,
                                            imageUrl = resolvedImageUrl,
                                            type = movieMeta.type,
                                            providerUrl = providerUrl,
                                            scraperValue = scraperValue
                                        )
                                    )
                                    isFavourite = added
                                    Toast.makeText(
                                        context,
                                        if (added) "Added to Favourites" else "Removed from Favourites",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                shape = CircleShape,
                                color = if (isFavourite) {
                                    Color(0xFFFF2D55).copy(alpha = 0.18f)
                                } else {
                                    Color.White.copy(alpha = 0.12f)
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isFavourite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                        contentDescription = if (isFavourite) "Remove from Favourites" else "Add to Favourites",
                                        tint = if (isFavourite) Color(0xFFFF2D55) else Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        val progressPercent = when {
                            watchProgressFraction <= 0f -> 0
                            watchProgressFraction >= 0.999f -> 100
                            else -> (watchProgressFraction * 100f).roundToInt().coerceIn(1, 99)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SegmentedWatchProgressBar(
                                progress = watchProgressFraction,
                                segmentHeight = 10.dp,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "$progressPercent%",
                                color = if (progressPercent > 0) Color.White else Color(0xFF9CA3AF),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                var selectedDetailTab by remember(cleanLink) { mutableIntStateOf(0) }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = (-64).dp)
                ) {
                    DetailCapsuleTabs(
                        tabs = listOf("Overview", "Cast", "Crew", "Photos", "Similar"),
                        selectedIndex = selectedDetailTab,
                        onSelect = { selectedDetailTab = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    when (selectedDetailTab) {
                        0 -> {
                            // Synopsis/Description
                            if (movieMeta.synopsis.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                ) {
                                    Text(
                                        text = "Synopsis",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = movieMeta.synopsis,
                                        fontSize = 14.sp,
                                        color = Color(0xFF9CA3AF),
                                        lineHeight = 20.sp
                                    )
                                }
                                Spacer(modifier = Modifier.height(20.dp))
                            }

                            // Links / Season Packages
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                            ) {
                    val movieResumableEntry = if (!isSeries) {
                        latestWatchEntry?.takeIf { it.position > 0L && movieMeta.linkList.isNotEmpty() }
                    } else null

                    val seriesResumeTarget = remember(
                        isSeries,
                        latestWatchEntry,
                        episodeWatchSnapshot,
                        movieMeta,
                        episodesMap,
                        episodeMetadata,
                        selectedLinkIndex
                    ) {
                        if (!isSeries) null else resolveSeriesResumeTarget(
                            latestEntry = latestWatchEntry,
                            snapshot = episodeWatchSnapshot,
                            movieMeta = movieMeta,
                            episodesMap = episodesMap,
                            episodeMetadata = episodeMetadata,
                            fallbackSeasonIndex = selectedLinkIndex
                        )
                    }

                    val ctaLabel = when {
                        movieResumableEntry != null -> "Resume"
                        seriesResumeTarget != null -> seriesResumeTarget.label
                        else -> null
                    }

                    if (ctaLabel != null) {
                        Button(
                            onClick = {
                                if (movieResumableEntry != null) {
                                    var chosenSeasonIdx = -1
                                    var chosenDl: VegaDirectLink? = null
                                    var chosenActionTitle = ""

                                    for ((idx, vl) in movieMeta.linkList.withIndex()) {
                                        val cleanSeason = TitleUtils.cleanTitle(vl.title)
                                        for (dl in vl.directLinks.orEmpty()) {
                                            val cleanDl = TitleUtils.cleanTitle(dl.title)
                                            val actionTitle = "${movieMeta.title} - $cleanSeason ($cleanDl)"
                                            if (movieResumableEntry.title.startsWith(actionTitle, ignoreCase = true) ||
                                                (cleanSeason.isNotBlank() && movieResumableEntry.title.contains(cleanSeason, ignoreCase = true))
                                            ) {
                                                chosenSeasonIdx = idx
                                                chosenDl = dl
                                                chosenActionTitle = actionTitle
                                                break
                                            }
                                        }
                                        if (chosenDl != null) break
                                    }

                                    if (chosenDl == null) {
                                        val fallbackIdx = selectedLinkIndex.coerceIn(0, movieMeta.linkList.lastIndex)
                                        val fallbackVl = movieMeta.linkList[fallbackIdx]
                                        val fallbackDl = fallbackVl.directLinks?.firstOrNull()
                                        if (fallbackDl != null) {
                                            chosenSeasonIdx = fallbackIdx
                                            chosenDl = fallbackDl
                                            chosenActionTitle =
                                                "${movieMeta.title} - ${TitleUtils.cleanTitle(fallbackVl.title)} (${TitleUtils.cleanTitle(fallbackDl.title)})"
                                        } else {
                                            val anyIdx = movieMeta.linkList.indexOfFirst { !it.directLinks.isNullOrEmpty() }
                                            if (anyIdx >= 0) {
                                                val vl = movieMeta.linkList[anyIdx]
                                                val dl = vl.directLinks!!.first()
                                                chosenSeasonIdx = anyIdx
                                                chosenDl = dl
                                                chosenActionTitle =
                                                    "${movieMeta.title} - ${TitleUtils.cleanTitle(vl.title)} (${TitleUtils.cleanTitle(dl.title)})"
                                            }
                                        }
                                    }

                                    val targetDl = chosenDl
                                    if (targetDl != null) {
                                        if (chosenSeasonIdx >= 0) selectedLinkIndex = chosenSeasonIdx
                                        launchDirectLink(targetDl, chosenActionTitle, movieResumableEntry.link)
                                    } else {
                                        Toast.makeText(context, "No streaming sources available.", Toast.LENGTH_SHORT).show()
                                    }
                                } else if (seriesResumeTarget != null) {
                                    val target = seriesResumeTarget
                                    val safeSeasonIdx = target.seasonIndex.coerceIn(0, movieMeta.linkList.lastIndex)
                                    selectedLinkIndex = safeSeasonIdx
                                    val matchedSeason = movieMeta.linkList[safeSeasonIdx]
                                    val cleanSeason = TitleUtils.cleanTitle(matchedSeason.title)
                                    val cleanEp = com.samyak.player.net.VegaEpisodeHelper.cleanOptionalField(
                                        matchedSeason.episodesLink
                                    )

                                    streamResolutionJob?.cancel()
                                    streamResolutionJob = scope.launch {
                                        resolvingStream = true
                                        try {
                                            if (cleanEp != null) {
                                                var rawEps = episodesMap[cleanEp]
                                                if (rawEps == null) {
                                                    streamStatusText = "Loading episode..."
                                                    val fetched = try {
                                                        runner.getEpisodes(providerUrl, scraperValue, cleanEp)
                                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                                        throw e
                                                    } catch (_: Exception) {
                                                        emptyList()
                                                    }
                                                    if (fetched.isNotEmpty()) {
                                                        episodesMap = episodesMap + (cleanEp to fetched)
                                                        rawEps = fetched
                                                    }
                                                }
                                                val filtered = rawEps?.let { list ->
                                                    com.samyak.player.net.VegaEpisodeHelper.filterRealEpisodes(list) { it.title }
                                                }
                                                if (!filtered.isNullOrEmpty()) {
                                                    val playlist = buildEpisodePlaylist(
                                                        episodes = filtered,
                                                        seasonTitle = cleanSeason,
                                                        resolveType = getResolveType,
                                                        episodeMetadata = episodeMetadata,
                                                        basePageLink = cleanLink,
                                                        rawSeasonNumber = matchedSeason.seasonNumber
                                                    )
                                                    if (playlist.isNotEmpty()) {
                                                        val epIdx = if (target.episodeListIndex in filtered.indices && target.matchFragment.isBlank()) {
                                                            target.episodeListIndex
                                                        } else {
                                                            findMatchingEpisodeIndex(
                                                                episodes = filtered,
                                                                cleanSeasonTitle = cleanSeason,
                                                                fragment = target.matchFragment,
                                                                targetEpisode = target.targetEpisodeNumber
                                                            ).let { found ->
                                                                if (found >= 0) found else target.episodeListIndex.coerceIn(0, filtered.lastIndex)
                                                            }
                                                        }
                                                        val matchedEp = filtered[epIdx]
                                                        val targetLink = matchedEp.directLinks?.firstOrNull()?.link
                                                            ?: matchedEp.episodesLink
                                                        val playlistIdx = playlist
                                                            .indexOfFirst { it.link == targetLink }
                                                            .coerceAtLeast(0)
                                                        resolveAndPlayEpisodeItem(
                                                            playlist = playlist,
                                                            index = playlistIdx,
                                                            overrideMovieLink = target.existingEntryLink
                                                        )
                                                        return@launch
                                                    }
                                                }
                                            }

                                            val dls = matchedSeason.directLinks
                                            if (!dls.isNullOrEmpty()) {
                                                val seasonPlaylist = buildDirectEpisodePlaylist(
                                                    movieTitle = movieMeta.title,
                                                    cleanSeasonTitle = cleanSeason,
                                                    directLinks = dls,
                                                    resolveType = getResolveType,
                                                    episodeMetadata = episodeMetadata,
                                                    basePageLink = cleanLink,
                                                    seasonImage = matchedSeason.image,
                                                    rawSeasonNumber = matchedSeason.seasonNumber
                                                )
                                                val dlIdx = if (target.episodeListIndex in dls.indices && target.matchFragment.isBlank()) {
                                                    target.episodeListIndex
                                                } else {
                                                    findMatchingDirectEpisodeIndex(
                                                        movieTitle = movieMeta.title,
                                                        cleanSeasonTitle = cleanSeason,
                                                        directLinks = dls,
                                                        fragment = target.matchFragment,
                                                        targetEpisode = target.targetEpisodeNumber
                                                    ).let { found ->
                                                        if (found >= 0) found else target.episodeListIndex.coerceIn(0, dls.lastIndex)
                                                    }
                                                }
                                                resolveAndPlayEpisodeItem(
                                                    playlist = seasonPlaylist,
                                                    index = dlIdx,
                                                    overrideMovieLink = target.existingEntryLink
                                                )
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    "No episodes found for this source.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        } finally {
                                            resolvingStream = false
                                        }
                                    }
                                }
                            },
                            enabled = !resolvingStream,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ColorPrimary,
                                contentColor = Color.White,
                                disabledContainerColor = ColorPrimary.copy(alpha = 0.5f),
                                disabledContentColor = Color.White.copy(alpha = 0.7f)
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = ctaLabel,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                    }

                    Text(
                        text = if (isSeries) "Seasons & Episodes" else "Stream / Download Options",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    if (movieMeta.linkList.isEmpty()) {
                        Text(
                            text = "No links available for this item.",
                            color = Color(0xFF6B7280),
                            fontSize = 14.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        val safeIndex = selectedLinkIndex.coerceIn(0, movieMeta.linkList.lastIndex)
                        val vegaLink = movieMeta.linkList[safeIndex]
                        val cleanEpLink = com.samyak.player.net.VegaEpisodeHelper.cleanOptionalField(vegaLink.episodesLink)
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (linkDropdownExpanded) 180f else 0f,
                            animationSpec = tween(durationMillis = 180, easing = EmilEaseOut),
                            label = "seasonChevron"
                        )

                        LaunchedEffect(cleanEpLink) {
                            if (cleanEpLink != null &&
                                !episodesMap.containsKey(cleanEpLink) &&
                                !loadingEpisodesLinks.contains(cleanEpLink)
                            ) {
                                loadEpisodes(cleanEpLink)
                            }
                        }

                        // Dropdown selector box matching reference design
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { linkDropdownExpanded = true },
                                color = if (isBlackTheme) Color(0xFF101014) else Color(0xFF18171F),
                                border = BorderStroke(
                                    0.75.dp,
                                    if (linkDropdownExpanded) ColorPrimary.copy(alpha = 0.65f)
                                    else Color.White.copy(alpha = 0.10f)
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = TitleUtils.cleanTitle(vegaLink.title),
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = Color(0xFFF3F4F6),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 8.dp)
                                        )
                                        Icon(
                                            imageVector = Icons.Filled.ArrowDropDown,
                                            contentDescription = if (linkDropdownExpanded) "Collapse" else "Select option",
                                            tint = Color(0xFFE5E7EB),
                                            modifier = Modifier.graphicsLayer {
                                                rotationZ = chevronRotation
                                            }
                                        )
                                    }
                                    if (linkDropdownExpanded) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(2.dp)
                                                .background(ColorPrimary.copy(alpha = 0.85f))
                                        )
                                    }
                                }
                            }

                            DropdownMenu(
                                expanded = linkDropdownExpanded,
                                onDismissRequest = { linkDropdownExpanded = false },
                                containerColor = if (isBlackTheme) Color(0xFF101014) else Color(0xFF18171F),
                                modifier = Modifier.fillMaxWidth(0.92f)
                            ) {
                                movieMeta.linkList.forEachIndexed { idx, item ->
                                    val isSelected = idx == safeIndex
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = TitleUtils.cleanTitle(item.title),
                                                fontSize = 13.5.sp,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (isSelected) ColorPrimary else Color(0xFFE5E7EB),
                                                lineHeight = 19.sp
                                            )
                                        },
                                        onClick = {
                                            selectedLinkIndex = idx
                                            linkDropdownExpanded = false
                                        }
                                    )
                                    if (idx < movieMeta.linkList.lastIndex) {
                                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Column(modifier = Modifier.fillMaxWidth()) {
                                            val rawEpisodes = if (cleanEpLink != null) episodesMap[cleanEpLink] else null
                                            val filteredEpisodes = rawEpisodes?.let { list ->
                                                com.samyak.player.net.VegaEpisodeHelper.filterRealEpisodes(list) { it.title }
                                            }
                                            // 1. If it's a TV show with episode link (and not empty fallback to directLinks)
                                            if (cleanEpLink != null && (loadingEpisodesLinks.contains(cleanEpLink) || !filteredEpisodes.isNullOrEmpty() || vegaLink.directLinks.isNullOrEmpty())) {
                                                if (loadingEpisodesLinks.contains(cleanEpLink)) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(16.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        CircularProgressIndicator(
                                                            color = Color(0xFF26A69A),
                                                            modifier = Modifier.size(24.dp)
                                                        )
                                                    }
                                                } else {
                                                    val episodes = filteredEpisodes
                                                    if (episodes.isNullOrEmpty()) {
                                                        val errDetail = episodeErrorsMap[cleanEpLink]
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 6.dp, vertical = 8.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.SpaceBetween
                                                        ) {
                                                            Text(
                                                                text = errDetail ?: "No episodes loaded.",
                                                                color = Color(0xFF9CA3AF),
                                                                fontSize = 13.sp,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                                                            )
                                                            OutlinedButton(
                                                                onClick = { loadEpisodes(cleanEpLink) },
                                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                                border = BorderStroke(1.dp, EpisodeTealText.copy(alpha = 0.6f))
                                                            ) {
                                                                Text("Retry", color = EpisodeTealText, fontSize = 12.sp)
                                                            }
                                                        }
                                                    } else {
                                                        val cleanSeasonTitle = TitleUtils.cleanTitle(vegaLink.title)
                                                        val episodePlaylist = buildEpisodePlaylist(
                                                            episodes = episodes,
                                                            seasonTitle = cleanSeasonTitle,
                                                            resolveType = getResolveType,
                                                            episodeMetadata = episodeMetadata,
                                                            basePageLink = cleanLink,
                                                            rawSeasonNumber = vegaLink.seasonNumber
                                                        )
                                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                            episodes.forEachIndexed { epListIdx, episodeLink ->
                                                                val firstDirect = episodeLink.directLinks?.firstOrNull()
                                                                val hasEpLink = episodeLink.episodesLink != null
                                                                val hasDirectLinks = firstDirect != null
                                                                val episodeTargetLink = firstDirect?.link ?: episodeLink.episodesLink
                                                                val episodeTargetType = firstDirect?.type ?: "series"
                                                                val epIdx = episodePlaylist.indexOfFirst { it.link == episodeTargetLink }.coerceAtLeast(0)
                                                                val playEpisode = {
                                                                    playEpisodeFromPlaylist(episodePlaylist, epIdx)
                                                                }
                                                                val cleanEpTitle = TitleUtils.cleanTitle(episodeLink.title)
                                                                val epActionTitle = "$cleanSeasonTitle - $cleanEpTitle"
                                                                val badgeMeta = TitleUtils.extractEpisodeBadgeMeta(
                                                                    episodeTitle = episodeLink.title,
                                                                    seasonTitle = cleanSeasonTitle,
                                                                    rawSeasonNumber = episodeLink.seasonNumber ?: vegaLink.seasonNumber,
                                                                    rawEpisodeNumber = episodeLink.episodeNumber,
                                                                    rawDuration = episodeLink.duration,
                                                                    fallbackQualitySource = firstDirect?.title ?: ""
                                                                )
                                                                val matchedEpisodeMeta = if (badgeMeta.seasonNumber != null && badgeMeta.episodeNumber != null) {
                                                                    episodeMetadata[badgeMeta.seasonNumber to badgeMeta.episodeNumber]
                                                                } else null
                                                                val displayBadgeMeta = applyEpisodeMetadata(badgeMeta, matchedEpisodeMeta)
                                                                val effectiveSeasonNum = badgeMeta.seasonNumber
                                                                    ?: TitleUtils.parsePositiveInt(vegaLink.seasonNumber)
                                                                    ?: TitleUtils.extractSeasonAndEpisode(cleanSeasonTitle).first
                                                                    ?: 1
                                                                val effectiveEpisodeNum = badgeMeta.episodeNumber ?: (epListIdx + 1)
                                                                val epWatchState = episodeWatchSnapshot.lookup(
                                                                    seasonNumber = effectiveSeasonNum,
                                                                    episodeNumber = effectiveEpisodeNum,
                                                                    candidateFragments = listOf(
                                                                        epActionTitle,
                                                                        episodePlaylist.getOrNull(epIdx)?.title.orEmpty()
                                                                    )
                                                                )
                                                                val thumbUrl = resolveMediaImageUrl(
                                                                    episodeLink.image?.takeIf { it.isNotBlank() }
                                                                        ?: firstDirect?.image?.takeIf { it.isNotBlank() }
                                                                        ?: matchedEpisodeMeta?.thumbnailUrl?.takeIf { it.isNotBlank() }
                                                                        ?: movieMeta.image,
                                                                    cleanLink
                                                                )

                                                                MobileEpisodeCard(
                                                                    meta = displayBadgeMeta,
                                                                    dateText = episodeLink.date,
                                                                    thumbnailUrl = thumbUrl,
                                                                    isBlackTheme = isBlackTheme,
                                                                    canPlay = hasEpLink || hasDirectLinks,
                                                                    canDownload = hasEpLink || hasDirectLinks,
                                                                    watchProgress = epWatchState?.rawProgress ?: 0f,
                                                                    isWatchedCompleted = epWatchState?.isCompleted ?: false,
                                                                    extraDirectLinks = episodeLink.directLinks.orEmpty(),
                                                                    onPlay = playEpisode,
                                                                    onDownload = {
                                                                        if (firstDirect != null) {
                                                                            onDownloadLinkClick(firstDirect, "$epActionTitle (${TitleUtils.cleanTitle(firstDirect.title)})")
                                                                        } else if (episodeLink.episodesLink != null) {
                                                                            val epLinkForDownload = episodeLink.episodesLink
                                                                            streamResolutionJob?.cancel()
                                                                            streamResolutionJob = scope.launch {
                                                                                resolvingStream = true
                                                                                streamStatusText = "Resolving stream links..."
                                                                                try {
                                                                                    val fallbackRes = VegaStreamFallbackEngine.resolveWithAutoFallback(
                                                                                        context = context,
                                                                                        runner = runner,
                                                                                        initialLink = epLinkForDownload,
                                                                                        initialType = getResolveType("series"),
                                                                                        itemTitle = epActionTitle,
                                                                                        movieTitle = meta?.title ?: cleanSeasonTitle,
                                                                                        currentMeta = meta,
                                                                                        currentProviderUrl = providerUrl,
                                                                                        currentScraperValue = scraperValue,
                                                                                        onStatusUpdate = { status -> streamStatusText = status }
                                                                                    )
                                                                                    val streams = fallbackRes?.allStreams.orEmpty()
                                                                                    if (streams.isEmpty()) {
                                                                                        Toast.makeText(context, "No stream links found for download", Toast.LENGTH_SHORT).show()
                                                                                    } else if (streams.size == 1) {
                                                                                        downloadWithPermissionCheck(
                                                                                            streams[0].link,
                                                                                            "$epActionTitle - ${streams[0].quality}",
                                                                                            streams[0].headers
                                                                                        )
                                                                                    } else {
                                                                                        selectedItemTitle = epActionTitle
                                                                                        streamsToDownload = streams
                                                                                    }
                                                                                } catch (e: kotlinx.coroutines.CancellationException) {
                                                                                    throw e
                                                                                } catch (e: Exception) {
                                                                                    Toast.makeText(context, "Error resolving stream: ${e.message}", Toast.LENGTH_SHORT).show()
                                                                                } finally {
                                                                                    resolvingStream = false
                                                                                }
                                                                            }
                                                                        }
                                                                    },
                                                                    onSelectServer = episodeTargetLink?.let { target ->
                                                                        {
                                                                            onSelectQualityForTarget(
                                                                                target,
                                                                                episodeTargetType,
                                                                                epActionTitle,
                                                                                Pair(episodePlaylist, epIdx)
                                                                            )
                                                                        }
                                                                    },
                                                                    onPlayDirectLink = { directLink ->
                                                                        onDirectLinkClick(directLink, "$epActionTitle (${TitleUtils.cleanTitle(directLink.title)})")
                                                                    },
                                                                    onDownloadDirectLink = { directLink ->
                                                                        onDownloadLinkClick(directLink, "$epActionTitle (${TitleUtils.cleanTitle(directLink.title)})")
                                                                    }
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            // 2. Direct links (Series direct episodes OR Movie resolutions/mirrors)
                                            else if (!vegaLink.directLinks.isNullOrEmpty()) {
                                                val cleanSeasonTitle = TitleUtils.cleanTitle(vegaLink.title)
                                                val isSeriesLinks = movieMeta.type.equals("series", ignoreCase = true) ||
                                                    (vegaLink.directLinks.size > 1 && vegaLink.directLinks.any {
                                                        it.title.contains("episode", ignoreCase = true) ||
                                                        it.title.contains("ep ", ignoreCase = true) ||
                                                        Regex("(?i)\\bep?\\s*\\d{1,3}\\b").containsMatchIn(it.title)
                                                    })
                                                if (isSeriesLinks) {
                                                    val seasonPlaylist = buildDirectEpisodePlaylist(
                                                        movieTitle = movieMeta.title,
                                                        cleanSeasonTitle = cleanSeasonTitle,
                                                        directLinks = vegaLink.directLinks,
                                                        resolveType = getResolveType,
                                                        episodeMetadata = episodeMetadata,
                                                        basePageLink = cleanLink,
                                                        seasonImage = vegaLink.image,
                                                        rawSeasonNumber = vegaLink.seasonNumber
                                                    )
                                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        vegaLink.directLinks.forEachIndexed { dlIndex, directLink ->
                                                            val cleanDlTitle = TitleUtils.cleanTitle(directLink.title)
                                                            val epActionTitle = "${movieMeta.title} - $cleanSeasonTitle ($cleanDlTitle)"
                                                            val badgeMeta = TitleUtils.extractEpisodeBadgeMeta(
                                                                episodeTitle = directLink.title,
                                                                seasonTitle = cleanSeasonTitle,
                                                                rawSeasonNumber = directLink.seasonNumber ?: vegaLink.seasonNumber,
                                                                rawEpisodeNumber = directLink.episodeNumber ?: vegaLink.episodeNumber,
                                                                rawDuration = directLink.duration ?: vegaLink.duration
                                                            )
                                                            val matchedEpisodeMeta = if (badgeMeta.seasonNumber != null && badgeMeta.episodeNumber != null) {
                                                                episodeMetadata[badgeMeta.seasonNumber to badgeMeta.episodeNumber]
                                                            } else null
                                                            val displayBadgeMeta = applyEpisodeMetadata(badgeMeta, matchedEpisodeMeta)
                                                            val effectiveSeasonNum = badgeMeta.seasonNumber
                                                                ?: TitleUtils.parsePositiveInt(vegaLink.seasonNumber)
                                                                ?: TitleUtils.extractSeasonAndEpisode(cleanSeasonTitle).first
                                                                ?: 1
                                                            val effectiveEpisodeNum = badgeMeta.episodeNumber ?: (dlIndex + 1)
                                                            val epWatchState = episodeWatchSnapshot.lookup(
                                                                seasonNumber = effectiveSeasonNum,
                                                                episodeNumber = effectiveEpisodeNum,
                                                                candidateFragments = listOf(epActionTitle)
                                                            )
                                                            val thumbUrl = resolveMediaImageUrl(
                                                                directLink.image?.takeIf { it.isNotBlank() }
                                                                    ?: vegaLink.image?.takeIf { it.isNotBlank() }
                                                                    ?: matchedEpisodeMeta?.thumbnailUrl?.takeIf { it.isNotBlank() }
                                                                    ?: movieMeta.image,
                                                                cleanLink
                                                            )

                                                            MobileEpisodeCard(
                                                                meta = displayBadgeMeta,
                                                                dateText = directLink.date ?: vegaLink.date,
                                                                thumbnailUrl = thumbUrl,
                                                                isBlackTheme = isBlackTheme,
                                                                canPlay = true,
                                                                canDownload = true,
                                                                watchProgress = epWatchState?.rawProgress ?: 0f,
                                                                isWatchedCompleted = epWatchState?.isCompleted ?: false,
                                                                onPlay = { playEpisodeFromPlaylist(seasonPlaylist, dlIndex) },
                                                                onDownload = { onDownloadLinkClick(directLink, epActionTitle) },
                                                                onSelectServer = {
                                                                    onSelectQualityForTarget(
                                                                        directLink.link,
                                                                        directLink.type,
                                                                        epActionTitle,
                                                                        Pair(seasonPlaylist, dlIndex)
                                                                    )
                                                                }
                                                            )
                                                        }
                                                    }
                                                } else {
                                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                        vegaLink.directLinks.forEach { directLink ->
                                                            val cleanDlTitle = TitleUtils.cleanTitle(directLink.title)
                                                            val actionLabel = if (vegaLink.directLinks.size == 1) {
                                                                "Play"
                                                            } else {
                                                                "Play • $cleanDlTitle"
                                                            }
                                                            val fullActionTitle = "${movieMeta.title} - $cleanSeasonTitle ($cleanDlTitle)"
                                                            Surface(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                color = if (isBlackTheme) Color(0xFF101014) else Color(0xFF18171F),
                                                                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f)),
                                                                shape = RoundedCornerShape(14.dp)
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                                ) {
                                                                    Row(
                                                                        modifier = Modifier
                                                                            .weight(1f)
                                                                            .clip(RoundedCornerShape(10.dp))
                                                                            .clickable { onDirectLinkClick(directLink, fullActionTitle) }
                                                                            .padding(vertical = 4.dp),
                                                                        verticalAlignment = Alignment.CenterVertically
                                                                    ) {
                                                                        Box(
                                                                            contentAlignment = Alignment.Center,
                                                                            modifier = Modifier
                                                                                .size(34.dp)
                                                                                .clip(CircleShape)
                                                                                .background(ColorPrimary.copy(alpha = 0.9f))
                                                                        ) {
                                                                            Icon(
                                                                                imageVector = Icons.Filled.PlayArrow,
                                                                                contentDescription = "Play",
                                                                                tint = Color(0xFF101014),
                                                                                modifier = Modifier.size(20.dp)
                                                                            )
                                                                        }
                                                                        Spacer(modifier = Modifier.width(14.dp))
                                                                        Text(
                                                                            text = actionLabel,
                                                                            fontSize = 15.sp,
                                                                            fontWeight = FontWeight.Medium,
                                                                            color = Color(0xFFF3F4F6),
                                                                            maxLines = 1,
                                                                            overflow = TextOverflow.Ellipsis
                                                                        )
                                                                    }
                                                                    Box(
                                                                        contentAlignment = Alignment.Center,
                                                                        modifier = Modifier
                                                                            .size(40.dp)
                                                                            .clip(CircleShape)
                                                                            .clickable { onDownloadLinkClick(directLink, fullActionTitle) }
                                                                    ) {
                                                                        Icon(
                                                                            imageVector = Icons.Filled.Download,
                                                                            contentDescription = "Download",
                                                                            tint = ColorPrimary.copy(alpha = 0.9f),
                                                                            modifier = Modifier.size(22.dp)
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            } else {
                                                Text("No streaming sources available.", color = Color.Gray, fontSize = 13.sp)
                                            }
                                        }
                                }
                            }
                        }
                        1 -> {
                            CreditsSection(
                                title = "Cast",
                                people = movieExtras?.cast.orEmpty(),
                                isLoading = isLoadingExtras,
                                emptyMessage = "No cast information available.",
                                onPersonClick = { person ->
                                    val encodedName = Uri.encode(person.name)
                                    val encodedRole = Uri.encode(person.role)
                                    val encodedImage = Uri.encode(person.imageUrl)
                                    navController.navigate(
                                        "actor_detail?name=$encodedName&role=$encodedRole&imageUrl=$encodedImage"
                                    )
                                },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        2 -> {
                            CreditsSection(
                                title = "Crew",
                                people = movieExtras?.crew.orEmpty(),
                                isLoading = isLoadingExtras,
                                emptyMessage = "No crew information available.",
                                onPersonClick = { person ->
                                    val encodedName = Uri.encode(person.name)
                                    val encodedRole = Uri.encode(person.role)
                                    val encodedImage = Uri.encode(person.imageUrl)
                                    navController.navigate(
                                        "actor_detail?name=$encodedName&role=$encodedRole&imageUrl=$encodedImage"
                                    )
                                },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        3 -> {
                            val photosList = movieExtras?.photos.orEmpty()
                            PhotosSection(
                                photos = photosList,
                                isLoading = isLoadingExtras,
                                onPhotoClick = { index ->
                                    if (index in photosList.indices) {
                                        navController.currentBackStackEntry?.savedStateHandle?.set(
                                            "photo_preview_urls",
                                            ArrayList(photosList)
                                        )
                                        val fallback = Uri.encode(photosList[index])
                                        val encodedTitle = Uri.encode(movieMeta.title)
                                        navController.navigate(
                                            "photo_preview?initialIndex=$index&title=$encodedTitle&fallbackUrl=$fallback"
                                        )
                                    }
                                },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        4 -> {
                            SimilarSection(
                                titles = movieExtras?.similar.orEmpty(),
                                isLoading = isLoadingExtras,
                                onTitleClick = { item ->
                                    if (resolvingStream) return@SimilarSection
                                    scope.launch {
                                        resolvingStream = true
                                        streamStatusText = "Finding \"${item.title}\"..."
                                        try {
                                            val searchResults = runner.getSearchPosts(
                                                repoUrl = providerUrl,
                                                providerValue = scraperValue,
                                                query = TitleUtils.getSearchableTitle(item.title).ifBlank { item.title },
                                                page = 1
                                            )
                                            val targetNorm = TitleUtils.getSearchableTitle(item.title)
                                                .ifBlank { item.title }
                                                .lowercase()
                                            val bestMatch = searchResults.firstOrNull { post ->
                                                val postNorm = TitleUtils.getSearchableTitle(post.title)
                                                    .ifBlank { post.title }
                                                    .lowercase()
                                                postNorm == targetNorm || postNorm.contains(targetNorm)
                                            } ?: searchResults.firstOrNull()
                                            if (bestMatch != null) {
                                                val encodedLink = Uri.encode(bestMatch.link)
                                                val encodedProviderUrl = Uri.encode(providerUrl)
                                                navController.navigate(
                                                    "movie_detail?link=$encodedLink&providerUrl=$encodedProviderUrl&scraperValue=$scraperValue"
                                                )
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    "\"${item.title}\" not found on this provider",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        } catch (e: Exception) {
                                            Toast.makeText(
                                                context,
                                                "Search failed: ${e.message ?: "Unknown error"}",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } finally {
                                            resolvingStream = false
                                        }
                                    }
                                },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(80.dp))
            }
        }

        // Dialog for Stream Selection
        streamsToSelect?.let { streams ->
            AlertDialog(
                onDismissRequest = {
                    streamsToSelect = null
                    selectedEpisodeContext = null
                },
                title = { Text("Select Stream Quality / Server", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        streams.forEach { stream ->
                            val displayName = buildString {
                                append(stream.server)
                                if (stream.quality.isNotEmpty()) {
                                    append(" - ")
                                    append(stream.quality)
                                }
                                if (stream.type.isNotEmpty()) {
                                    append(" (")
                                    append(stream.type)
                                    append(")")
                                }
                            }
                            
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val selected = stream
                                        val allStreams = streamsToSelect ?: listOf(selected)
                                        val reordered = listOf(selected) + allStreams.filter { it != selected }
                                        val fallbacks = toStreamOptions(reordered)
                                        val epCtx = selectedEpisodeContext
                                        streamsToSelect = null
                                        selectedEpisodeContext = null
                                        val mLink = if (epCtx != null || isMetaSeries(meta)) {
                                            "$cleanLink#${android.net.Uri.encode(selectedItemTitle)}"
                                        } else {
                                            cleanLink
                                        }
                                        val activeEpLink = epCtx?.let { (list, idx) -> list.getOrNull(idx)?.link }
                                        val (qualityChoices, qualityIdx) = buildQualityChoicesForLink(
                                            targetLink = activeEpLink,
                                            episodeTitle = if (epCtx != null) selectedItemTitle else null
                                        )
                                        PlayerActivity.start(
                                            context = context,
                                            name = "$selectedItemTitle - ${stream.quality}",
                                            streamUrl = stream.link,
                                            headers = stream.headers,
                                            watchHistoryEnabled = true,
                                            movieLink = mLink,
                                            movieImage = meta?.image ?: "",
                                            providerUrl = providerUrl,
                                            scraperValue = scraperValue,
                                            episodes = epCtx?.first ?: ArrayList(),
                                            episodeIndex = epCtx?.second ?: 0,
                                            streamFallbacks = fallbacks,
                                            qualityChoices = qualityChoices,
                                            qualityIndex = qualityIdx
                                        )
                                    },
                                colors = CardDefaults.cardColors(
                                    containerColor = Color(0xFF2C2A36)
                                ),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = displayName,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "Play",
                                        tint = Color(0xFF26A69A)
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        streamsToSelect = null
                        selectedEpisodeContext = null
                    }) {
                        Text("Cancel", color = Color(0xFF26A69A))
                    }
                },
                containerColor = Color(0xFF16151D),
                shape = RoundedCornerShape(16.dp)
            )
        }

        // Dialog for Download Selection
        streamsToDownload?.let { streams ->
            AlertDialog(
                onDismissRequest = { streamsToDownload = null },
                title = { Text("Select Download Quality / Server", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        streams.forEach { stream ->
                            val displayName = buildString {
                                append(stream.server)
                                if (stream.quality.isNotEmpty()) {
                                    append(" - ")
                                    append(stream.quality)
                                }
                                if (stream.type.isNotEmpty()) {
                                    append(" (")
                                    append(stream.type)
                                    append(")")
                                }
                            }
                            
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        streamsToDownload = null
                                        downloadWithPermissionCheck(
                                            stream.link,
                                            "$selectedItemTitle - ${stream.quality}",
                                            stream.headers
                                        )
                                    },
                                colors = CardDefaults.cardColors(
                                    containerColor = Color(0xFF2C2A36)
                                ),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = displayName,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = "Download",
                                        tint = Color(0xFF26A69A)
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { streamsToDownload = null }) {
                        Text("Cancel", color = Color(0xFF26A69A))
                    }
                },
                containerColor = Color(0xFF16151D),
                shape = RoundedCornerShape(16.dp)
            )
        }

        // Skeleton while details load: appears almost instantly, then crossfades out so the
        // real content resolves in place underneath (opacity only — no slide, no layout jump).
        AnimatedVisibility(
            visible = isLoading,
            enter = fadeIn(animationSpec = tween(durationMillis = 120)),
            exit = fadeOut(animationSpec = tween(durationMillis = 280))
        ) {
            MovieDetailShimmerPlaceholder(
                onBack = { navController.popBackStack() },
                modifier = Modifier.background(if (isBlackTheme) Color(0xFF000000) else Color(0xFF0F0E13))
            )
        }

        // Overlay spinner while resolving stream URL
        if (resolvingStream) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color(0xFF26A69A))
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = streamStatusText,
                        color = Color.White,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailCapsuleTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF141416))
            .border(1.dp, Color(0xFF27272A), RoundedCornerShape(50))
            .padding(4.dp)
    ) {
        val segmentWidth = maxWidth / tabs.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "detailTabIndicator"
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF0A0A0C))
                .border(1.dp, Color(0xFF3F3F46), RoundedCornerShape(50))
        )

        Row(modifier = Modifier.fillMaxSize()) {
            tabs.forEachIndexed { index, title ->
                val isSelected = selectedIndex == index
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()
                val pressScale by animateFloatAsState(
                    targetValue = if (isPressed) 0.96f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
                    label = "detailTabPressScale"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .scale(pressScale)
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onSelect(index) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        color = if (isSelected) Color.White else Color(0xFF9CA3AF),
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        letterSpacing = (-0.1).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CreditsSection(
    title: String,
    people: List<CreditPerson>,
    isLoading: Boolean,
    emptyMessage: String,
    onPersonClick: (CreditPerson) -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        isLoading && people.isEmpty() -> {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = Color(0xFF26A69A),
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.5.dp
                )
            }
        }
        people.isEmpty() -> {
            EmptyDetailTabState(message = emptyMessage, modifier = modifier)
        }
        else -> {
            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                val context = LocalContext.current
                people.chunked(2).forEach { rowPeople ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowPeople.forEach { person ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPersonClick(person) }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.74f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF1A1A20)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = person.name.firstOrNull()?.uppercase() ?: "?",
                                        color = Color(0xFF6B7280),
                                        fontSize = 28.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (person.imageUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(person.imageUrl)
                                                .addHeader(
                                                    "User-Agent",
                                                    "IPTVMinePro/1.0 (https://github.com/samyak2403/IPTVMine-Pro)"
                                                )
                                                .crossfade(true)
                                                .build(),
                                            contentDescription = person.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = person.name,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (person.role.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = person.role,
                                        color = Color(0xFF9CA3AF),
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (rowPeople.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotosSection(
    photos: List<String>,
    isLoading: Boolean,
    onPhotoClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        isLoading && photos.isEmpty() -> {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = Color(0xFF26A69A),
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.5.dp
                )
            }
        }
        photos.isEmpty() -> {
            EmptyDetailTabState(message = "No photos available.", modifier = modifier)
        }
        else -> {
            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                photos.chunked(2).forEachIndexed { rowIndex, rowPhotos ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowPhotos.forEachIndexed { colIndex, url ->
                            val globalIndex = rowIndex * 2 + colIndex
                            AsyncImage(
                                model = url,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF1A1A20))
                                    .clickable { onPhotoClick(globalIndex) }
                            )
                        }
                        if (rowPhotos.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimilarSection(
    titles: List<SimilarTitle>,
    isLoading: Boolean,
    onTitleClick: (SimilarTitle) -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        isLoading && titles.isEmpty() -> {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = Color(0xFF26A69A),
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.5.dp
                )
            }
        }
        titles.isEmpty() -> {
            EmptyDetailTabState(message = "No similar titles available.", modifier = modifier)
        }
        else -> {
            val context = LocalContext.current
            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Similar",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                titles.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowItems.forEach { item ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onTitleClick(item) }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.70f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF1A1A20)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Movie,
                                        contentDescription = null,
                                        tint = Color(0xFF4B5563),
                                        modifier = Modifier.size(36.dp)
                                    )
                                    if (item.posterUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(item.posterUrl)
                                                .crossfade(true)
                                                .build(),
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = item.title,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (item.rating.isNotBlank() || item.year.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (item.rating.isNotBlank()) {
                                            Icon(
                                                imageVector = Icons.Filled.Star,
                                                contentDescription = null,
                                                tint = Color(0xFFF5C518),
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = item.rating,
                                                color = Color(0xFF9CA3AF),
                                                fontSize = 12.sp
                                            )
                                            if (item.year.isNotBlank()) {
                                                Text(
                                                    text = " • ${item.year}",
                                                    color = Color(0xFF9CA3AF),
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        } else {
                                            Text(
                                                text = item.year,
                                                color = Color(0xFF9CA3AF),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDetailTabState(
    message: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            color = Color(0xFF9CA3AF),
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
    }
}


private val EmilEaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
private val EpisodeTealSoftBg = ColorPrimary.copy(alpha = 0.14f)
private val EpisodeTealSoftBorder = ColorPrimary.copy(alpha = 0.34f)
private val EpisodeTealText = Color(0xFF4FD1C5)

private fun applyEpisodeMetadata(
    badgeMeta: EpisodeBadgeMeta,
    metadata: EpisodeMetadata?
): EpisodeBadgeMeta {
    val actualTitle = metadata?.title?.trim().orEmpty()
    if (actualTitle.isBlank()) return badgeMeta
    return badgeMeta.copy(displayTitle = actualTitle)
}

@Composable
private fun MobileEpisodeCard(
    meta: EpisodeBadgeMeta,
    dateText: String?,
    thumbnailUrl: String,
    isBlackTheme: Boolean,
    canPlay: Boolean,
    canDownload: Boolean,
    watchProgress: Float = 0f,
    isWatchedCompleted: Boolean = false,
    extraDirectLinks: List<VegaDirectLink> = emptyList(),
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onSelectServer: (() -> Unit)? = null,
    onPlayDirectLink: ((VegaDirectLink) -> Unit)? = null,
    onDownloadDirectLink: ((VegaDirectLink) -> Unit)? = null
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    val cardInteraction = remember { MutableInteractionSource() }
    val isCardPressed by cardInteraction.collectIsPressedAsState()
    val cardScale by animateFloatAsState(
        targetValue = if (isCardPressed) 0.98f else 1f,
        animationSpec = tween(durationMillis = 140, easing = EmilEaseOut),
        label = "episodeCardScale"
    )

    val downloadInteraction = remember { MutableInteractionSource() }
    val isDownloadPressed by downloadInteraction.collectIsPressedAsState()
    val downloadScale by animateFloatAsState(
        targetValue = if (isDownloadPressed) 0.92f else 1f,
        animationSpec = tween(durationMillis = 120, easing = EmilEaseOut),
        label = "episodeDownloadScale"
    )

    val cardShape = RoundedCornerShape(14.dp)
    val cardBg = if (isBlackTheme) {
        if (isCardPressed) Color(0xFF16161A) else Color(0xFF111215)
    } else {
        if (isCardPressed) Color(0xFF1D1D26) else Color(0xFF17171F)
    }
    val thumbShape = RoundedCornerShape(8.dp)
    val thumbReferer = remember(thumbnailUrl) { extractImageReferer(thumbnailUrl) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = cardScale
                scaleY = cardScale
            }
            .clip(cardShape)
            .background(cardBg)
            .border(0.75.dp, Color.White.copy(alpha = 0.08f), cardShape)
            .clickable(
                interactionSource = cardInteraction,
                indication = ripple(color = Color.White.copy(alpha = 0.08f)),
                enabled = canPlay,
                onClick = onPlay
            )
            .padding(9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(104.dp)
                    .aspectRatio(16f / 9f)
                    .clip(thumbShape)
                    .background(if (isBlackTheme) Color(0xFF18181C) else Color(0xFF21212B))
                    .border(0.5.dp, Color.White.copy(alpha = 0.12f), thumbShape)
            ) {
                if (thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(thumbnailUrl)
                            .apply {
                                addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                                if (thumbReferer != null) {
                                    addHeader("Referer", thumbReferer)
                                }
                            }
                            .crossfade(180)
                            .build(),
                        contentDescription = meta.displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.05f),
                                    Color.Black.copy(alpha = 0.38f)
                                )
                            )
                        )
                )

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(28.dp)
                        .background(Color.Black.copy(alpha = 0.52f), CircleShape)
                        .border(0.75.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Play",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }

                if (watchProgress > 0f || isWatchedCompleted) {
                    val fillFraction = if (isWatchedCompleted) 1f else watchProgress.coerceIn(0.04f, 1f)
                    val barColor = if (isWatchedCompleted) Color(0xFF22C55E) else ColorPrimary
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color.White.copy(alpha = 0.24f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fillFraction)
                                .background(barColor)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = meta.displayTitle,
                        color = Color(0xFFF3F4F6),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 4.dp)
                    )
                    if (canPlay || canDownload || onSelectServer != null) {
                        Box {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .clickable { menuExpanded = true }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "More options",
                                    tint = Color(0xFF9CA3AF),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                                containerColor = if (isBlackTheme) Color(0xFF121215) else Color(0xFF1B1B22)
                            ) {
                                if (canPlay) {
                                    DropdownMenuItem(
                                        text = { Text("Play Episode", color = Color.White, fontSize = 13.sp) },
                                        onClick = {
                                            menuExpanded = false
                                            onPlay()
                                        }
                                    )
                                }
                                if (extraDirectLinks.size > 1 && onPlayDirectLink != null) {
                                    extraDirectLinks.forEach { dl ->
                                        val cleanDlTitle = TitleUtils.cleanTitle(dl.title)
                                        DropdownMenuItem(
                                            text = { Text("Play: $cleanDlTitle", color = Color.White, fontSize = 13.sp) },
                                            onClick = {
                                                menuExpanded = false
                                                onPlayDirectLink(dl)
                                            }
                                        )
                                        if (onDownloadDirectLink != null) {
                                            DropdownMenuItem(
                                                text = { Text("Download: $cleanDlTitle", color = Color(0xFF9CA3AF), fontSize = 12.sp) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onDownloadDirectLink(dl)
                                                }
                                            )
                                        }
                                    }
                                } else if (onSelectServer != null) {
                                    DropdownMenuItem(
                                        text = { Text("Select Quality / Server", color = Color.White, fontSize = 13.sp) },
                                        onClick = {
                                            menuExpanded = false
                                            onSelectServer()
                                        }
                                    )
                                }
                                if (canDownload) {
                                    DropdownMenuItem(
                                        text = { Text("Download", color = Color.White, fontSize = 13.sp) },
                                        onClick = {
                                            menuExpanded = false
                                            onDownload()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                val hasWatchBadge = isWatchedCompleted || watchProgress > 0f
                val hasBadgeMeta = meta.seasonLabel != null ||
                    meta.episodeLabel != null ||
                    hasWatchBadge ||
                    meta.qualityBadge.isNotBlank() ||
                    !meta.bottomRightTag.isNullOrBlank() ||
                    !dateText.isNullOrBlank()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (hasBadgeMeta) {
                        FlowRow(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            if (meta.episodeLabel != null) {
                                Box(
                                    modifier = Modifier
                                        .background(EpisodeTealSoftBg, RoundedCornerShape(6.dp))
                                        .border(0.5.dp, EpisodeTealSoftBorder, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = meta.episodeLabel,
                                        color = EpisodeTealText,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            } else if (!dateText.isNullOrBlank()) {
                                Text(
                                    text = dateText,
                                    color = Color(0xFF9CA3AF),
                                    fontSize = 10.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isWatchedCompleted) {
                                Box(
                                    modifier = Modifier
                                        .background(Color(0xFF22C55E).copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                                        .border(0.5.dp, Color(0xFF22C55E).copy(alpha = 0.38f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "\u2713 Watched",
                                        color = Color(0xFF4ADE80),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            } else if (watchProgress > 0f) {
                                val epPct = (watchProgress * 100f).roundToInt().coerceIn(1, 99)
                                Box(
                                    modifier = Modifier
                                        .background(EpisodeTealSoftBg, RoundedCornerShape(6.dp))
                                        .border(0.5.dp, EpisodeTealSoftBorder, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "$epPct%",
                                        color = EpisodeTealText,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                            if (meta.seasonLabel != null) {
                                Text(
                                    text = meta.seasonLabel,
                                    color = Color(0xFF9CA3AF),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            if (meta.qualityBadge.isNotBlank()) {
                                Text(
                                    text = "\u2022",
                                    color = Color(0xFF4B5563),
                                    fontSize = 10.sp
                                )
                                Text(
                                    text = meta.qualityBadge,
                                    color = Color(0xFFD1D5DB),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                            if (!meta.bottomRightTag.isNullOrBlank()) {
                                Text(
                                    text = "\u2022",
                                    color = Color(0xFF4B5563),
                                    fontSize = 10.sp
                                )
                                Text(
                                    text = meta.bottomRightTag,
                                    color = Color(0xFF9CA3AF),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        }
                    } else if (!canPlay && !canDownload) {
                        Text(
                            text = "No streaming links",
                            color = Color.Gray,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    if (canDownload) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .graphicsLayer {
                                    scaleX = downloadScale
                                    scaleY = downloadScale
                                }
                                .clip(CircleShape)
                                .background(EpisodeTealSoftBg)
                                .border(0.75.dp, EpisodeTealSoftBorder, CircleShape)
                                .clickable(
                                    interactionSource = downloadInteraction,
                                    indication = ripple(color = ColorPrimary.copy(alpha = 0.25f)),
                                    onClick = onDownload
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = "Download Episode",
                                tint = EpisodeTealText,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun resolveMediaImageUrl(rawUrl: String, pageLink: String): String {
    if (rawUrl.startsWith("//")) return "https:$rawUrl"
    if (rawUrl.startsWith("/")) {
        return try {
            val host = runCatching { java.net.URI(pageLink).host }.getOrNull() ?: pageLink.toUri().host
            if (host != null) "https://$host$rawUrl" else rawUrl
        } catch (_: Exception) {
            rawUrl
        }
    }
    return rawUrl
}

private fun extractImageReferer(resolvedUrl: String): String? {
    if (resolvedUrl.isBlank()) return null
    return try {
        val host = resolvedUrl.toUri().host ?: return null
        val parts = host.split(".")
        if (parts.size >= 2) {
            "https://${parts.takeLast(2).joinToString(".")}/"
        } else {
            "https://$host/"
        }
    } catch (_: Exception) {
        null
    }
}

/**
 * Builds an ordered playlist of episodes (within a season) so the player can offer
 * "Next Episode" playback. Each entry carries the unresolved provider link and the
 * resolve type; the player resolves it to a stream on demand via the registered
 * StreamResolver. Episodes that expose neither a direct link nor an episodes link are
 * skipped so indices stay consistent with what is actually playable.
 */
private fun resolveEpisodeExtras(
    episodeTitle: String,
    seasonTitle: String,
    rawSeasonNumber: String?,
    rawEpisodeNumber: String?,
    rawDuration: String?,
    fallbackQualitySource: String,
    primaryImage: String?,
    secondaryImage: String?,
    episodeMetadata: Map<Pair<Int, Int>, EpisodeMetadata>,
    basePageLink: String
): Pair<String?, String?> {
    val badgeMeta = TitleUtils.extractEpisodeBadgeMeta(
        episodeTitle = episodeTitle,
        seasonTitle = seasonTitle,
        rawSeasonNumber = rawSeasonNumber,
        rawEpisodeNumber = rawEpisodeNumber,
        rawDuration = rawDuration,
        fallbackQualitySource = fallbackQualitySource
    )
    val matchedMeta = if (badgeMeta.seasonNumber != null && badgeMeta.episodeNumber != null) {
        episodeMetadata[badgeMeta.seasonNumber to badgeMeta.episodeNumber]
    } else {
        null
    }
    val rawThumb = primaryImage?.takeIf { it.isNotBlank() }
        ?: secondaryImage?.takeIf { it.isNotBlank() }
        ?: matchedMeta?.thumbnailUrl?.takeIf { it.isNotBlank() }
    val thumbUrl = rawThumb
        ?.let { if (basePageLink.isNotBlank()) resolveMediaImageUrl(it, basePageLink) else it }
        ?.takeIf { it.isNotBlank() }
    val description = matchedMeta?.description?.trim()
        ?.ifBlank { matchedMeta.title.trim() }
        ?.takeIf { it.isNotBlank() }
    return thumbUrl to description
}

internal fun buildEpisodePlaylist(
    episodes: List<VegaLink>,
    seasonTitle: String,
    resolveType: (String) -> String,
    episodeMetadata: Map<Pair<Int, Int>, EpisodeMetadata> = emptyMap(),
    basePageLink: String = "",
    rawSeasonNumber: String? = null
): ArrayList<EpisodeItem> {
    val list = ArrayList<EpisodeItem>(episodes.size)
    for (ep in episodes) {
        val dls = ep.directLinks
        val firstDirect = dls?.firstOrNull()
        val link = firstDirect?.link ?: ep.episodesLink ?: continue
        val type = if (firstDirect != null) resolveType(firstDirect.type) else resolveType("series")
        val title = if (firstDirect != null) {
            "$seasonTitle - ${ep.title} (${firstDirect.title})"
        } else {
            "$seasonTitle - ${ep.title}"
        }
        val (thumbUrl, description) = resolveEpisodeExtras(
            episodeTitle = ep.title,
            seasonTitle = seasonTitle,
            rawSeasonNumber = ep.seasonNumber ?: rawSeasonNumber,
            rawEpisodeNumber = ep.episodeNumber,
            rawDuration = ep.duration,
            fallbackQualitySource = firstDirect?.title.orEmpty(),
            primaryImage = ep.image,
            secondaryImage = firstDirect?.image,
            episodeMetadata = episodeMetadata,
            basePageLink = basePageLink
        )
        list.add(
            EpisodeItem(
                title = title,
                link = link,
                type = type,
                thumbnailUrl = thumbUrl,
                description = description
            )
        )
    }
    return list
}

internal fun buildDirectEpisodePlaylist(
    movieTitle: String,
    cleanSeasonTitle: String,
    directLinks: List<VegaDirectLink>,
    resolveType: (String) -> String,
    episodeMetadata: Map<Pair<Int, Int>, EpisodeMetadata> = emptyMap(),
    basePageLink: String = "",
    seasonImage: String? = null,
    rawSeasonNumber: String? = null
): ArrayList<EpisodeItem> {
    val list = ArrayList<EpisodeItem>(directLinks.size)
    for (dl in directLinks) {
        val (thumbUrl, description) = resolveEpisodeExtras(
            episodeTitle = dl.title,
            seasonTitle = cleanSeasonTitle,
            rawSeasonNumber = dl.seasonNumber ?: rawSeasonNumber,
            rawEpisodeNumber = dl.episodeNumber,
            rawDuration = dl.duration,
            fallbackQualitySource = "",
            primaryImage = dl.image,
            secondaryImage = seasonImage,
            episodeMetadata = episodeMetadata,
            basePageLink = basePageLink
        )
        list.add(
            EpisodeItem(
                title = "$movieTitle - $cleanSeasonTitle (${TitleUtils.cleanTitle(dl.title)})",
                link = dl.link,
                type = resolveType(dl.type),
                thumbnailUrl = thumbUrl,
                description = description
            )
        )
    }
    return list
}

internal fun enrichEpisodePlaylist(
    playlist: ArrayList<EpisodeItem>,
    episodeMetadata: Map<Pair<Int, Int>, EpisodeMetadata>,
    basePageLink: String = ""
): ArrayList<EpisodeItem> {
    if (episodeMetadata.isEmpty() || playlist.isEmpty()) return playlist
    val enriched = ArrayList<EpisodeItem>(playlist.size)
    for ((idx, item) in playlist.withIndex()) {
        val (seasonNum, epNum) = TitleUtils.extractSeasonAndEpisode(item.title)
        val matchedMeta = episodeMetadata[(seasonNum ?: 1) to (epNum ?: (idx + 1))]
        if (matchedMeta == null) {
            enriched.add(item)
            continue
        }
        val nextThumb = item.thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: matchedMeta.thumbnailUrl.takeIf { it.isNotBlank() }
                ?.let { if (basePageLink.isNotBlank()) resolveMediaImageUrl(it, basePageLink) else it }
                ?.takeIf { it.isNotBlank() }
        val nextDesc = item.description?.takeIf { it.isNotBlank() }
            ?: matchedMeta.description.trim().ifBlank { matchedMeta.title.trim() }.takeIf { it.isNotBlank() }
        enriched.add(item.copy(thumbnailUrl = nextThumb, description = nextDesc))
    }
    return enriched
}

private fun isMetaSeries(movieMeta: VegaMeta?): Boolean {
    if (movieMeta == null) return false
    return movieMeta.type.equals("series", ignoreCase = true) ||
        movieMeta.linkList.any { it.episodesLink != null } ||
        movieMeta.linkList.any { link ->
            link.directLinks?.any { dl ->
                dl.title.contains("episode", ignoreCase = true) ||
                dl.title.contains("ep ", ignoreCase = true) ||
                Regex("(?i)\\bep?\\s*\\d{1,3}\\b").containsMatchIn(dl.title)
            } == true
        }
}

private fun findMatchingSeasonIndex(
    movieMeta: VegaMeta,
    fragment: String,
    entryTitle: String,
    targetSeason: Int?,
    fallbackIndex: Int
): Int {
    if (movieMeta.linkList.isEmpty()) return 0
    val byTitle = movieMeta.linkList.indexOfFirst { vl ->
        val cleanSeason = TitleUtils.cleanTitle(vl.title)
        cleanSeason.isNotBlank() && (
            fragment.startsWith("$cleanSeason -", ignoreCase = true) ||
            fragment.startsWith("${movieMeta.title} - $cleanSeason", ignoreCase = true) ||
            fragment.contains(cleanSeason, ignoreCase = true) ||
            entryTitle.contains(cleanSeason, ignoreCase = true)
        )
    }
    if (byTitle >= 0) return byTitle

    if (targetSeason != null) {
        val byNumber = movieMeta.linkList.indexOfFirst { vl ->
            val vlSeason = TitleUtils.parsePositiveInt(vl.seasonNumber)
                ?: TitleUtils.extractSeasonAndEpisode(vl.title).first
            vlSeason == targetSeason
        }
        if (byNumber >= 0) return byNumber
    }

    return fallbackIndex.coerceIn(0, movieMeta.linkList.lastIndex)
}

private fun findMatchingEpisodeIndex(
    episodes: List<VegaLink>,
    cleanSeasonTitle: String,
    fragment: String,
    targetEpisode: Int?
): Int {
    if (episodes.isEmpty()) return -1
    if (fragment.isNotBlank()) {
        val exact = episodes.indexOfFirst { ep ->
            val cleanEp = TitleUtils.cleanTitle(ep.title)
            val base = "$cleanSeasonTitle - $cleanEp"
            val rawBase = "$cleanSeasonTitle - ${ep.title}"
            fragment.equals(base, ignoreCase = true) ||
                fragment.equals(rawBase, ignoreCase = true) ||
                fragment.startsWith("$base (", ignoreCase = true) ||
                fragment.startsWith("$rawBase (", ignoreCase = true)
        }
        if (exact >= 0) return exact
    }

    if (targetEpisode != null) {
        val byNumber = episodes.indexOfFirst { ep ->
            val num = TitleUtils.parsePositiveInt(ep.episodeNumber)
                ?: TitleUtils.extractSeasonAndEpisode("$cleanSeasonTitle - ${ep.title}").second
            num == targetEpisode
        }
        if (byNumber >= 0) return byNumber
        if (targetEpisode in 1..episodes.size) return targetEpisode - 1
    }

    return -1
}

private fun findMatchingDirectEpisodeIndex(
    movieTitle: String,
    cleanSeasonTitle: String,
    directLinks: List<VegaDirectLink>,
    fragment: String,
    targetEpisode: Int?
): Int {
    if (directLinks.isEmpty()) return -1
    if (fragment.isNotBlank()) {
        val exact = directLinks.indexOfFirst { dl ->
            val cleanDl = TitleUtils.cleanTitle(dl.title)
            val full = "$movieTitle - $cleanSeasonTitle ($cleanDl)"
            fragment.equals(full, ignoreCase = true) ||
                (cleanDl.isNotBlank() && fragment.endsWith("($cleanDl)", ignoreCase = true))
        }
        if (exact >= 0) return exact
    }

    if (targetEpisode != null) {
        val byNumber = directLinks.indexOfFirst { dl ->
            val num = TitleUtils.parsePositiveInt(dl.episodeNumber)
                ?: TitleUtils.extractSeasonAndEpisode("$cleanSeasonTitle - ${dl.title}").second
            num == targetEpisode
        }
        if (byNumber >= 0) return byNumber
        if (targetEpisode in 1..directLinks.size) return targetEpisode - 1
    }

    return -1
}

private data class EpisodeWatchState(
    val rawProgress: Float,
    val effectiveContribution: Float,
    val isCompleted: Boolean,
    val entryLink: String
)

private class SeriesWatchSnapshot(
    val bySeasonEpisode: Map<Pair<Int, Int>, EpisodeWatchState>,
    val byNormalizedFragment: Map<String, EpisodeWatchState>,
    val uniqueContributions: List<Float>
) {
    fun lookup(
        seasonNumber: Int?,
        episodeNumber: Int?,
        candidateFragments: List<String>
    ): EpisodeWatchState? {
        if (episodeNumber != null) {
            bySeasonEpisode[(seasonNumber ?: 1) to episodeNumber]?.let { return it }
        }
        for (candidate in candidateFragments) {
            val norm = candidate.trim().lowercase()
            if (norm.isEmpty()) continue
            byNormalizedFragment[norm]?.let { return it }
            byNormalizedFragment.entries.firstOrNull { (frag, _) ->
                frag == norm || frag.startsWith("$norm (")
            }?.value?.let { return it }
        }
        return null
    }
}

private data class LocatedHistoryEpisode(
    val seasonIndex: Int,
    val episodeListIndex: Int,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val fragment: String
)

private data class SeriesResumeTarget(
    val label: String,
    val seasonIndex: Int,
    val episodeListIndex: Int,
    val targetSeasonNumber: Int?,
    val targetEpisodeNumber: Int?,
    val existingEntryLink: String?,
    val matchFragment: String
)

private fun decodeHistoryFragment(link: String): String {
    return if (link.contains('#')) {
        try {
            Uri.decode(link.substringAfterLast('#'))
        } catch (_: Exception) {
            link.substringAfterLast('#')
        }
    } else {
        ""
    }
}

private fun locateHistoryEpisode(
    entry: WatchHistoryEntry,
    movieMeta: VegaMeta,
    episodesMap: Map<String, List<VegaLink>>,
    fallbackSeasonIndex: Int
): LocatedHistoryEpisode {
    val fragment = decodeHistoryFragment(entry.link)
    var (sNum, eNum) = TitleUtils.extractSeasonAndEpisode(fragment, entry.title)
    val seasonIdx = findMatchingSeasonIndex(
        movieMeta = movieMeta,
        fragment = fragment,
        entryTitle = entry.title,
        targetSeason = sNum,
        fallbackIndex = fallbackSeasonIndex
    )
    var epListIdx = -1
    val matchedSeason = movieMeta.linkList.getOrNull(seasonIdx)
    if (matchedSeason != null) {
        if (sNum == null) {
            sNum = TitleUtils.parsePositiveInt(matchedSeason.seasonNumber)
                ?: TitleUtils.extractSeasonAndEpisode(matchedSeason.title).first
        }
        val cleanEp = com.samyak.player.net.VegaEpisodeHelper.cleanOptionalField(matchedSeason.episodesLink)
        val cleanSeason = TitleUtils.cleanTitle(matchedSeason.title)
        val loadedEps = cleanEp?.let { episodesMap[it] }?.let { list ->
            com.samyak.player.net.VegaEpisodeHelper.filterRealEpisodes(list) { it.title }
        }
        if (!loadedEps.isNullOrEmpty()) {
            epListIdx = findMatchingEpisodeIndex(loadedEps, cleanSeason, fragment, eNum)
            if (epListIdx >= 0 && eNum == null) {
                val ep = loadedEps[epListIdx]
                eNum = TitleUtils.parsePositiveInt(ep.episodeNumber)
                    ?: TitleUtils.extractSeasonAndEpisode("$cleanSeason - ${ep.title}").second
                    ?: (epListIdx + 1)
            }
        } else if (!matchedSeason.directLinks.isNullOrEmpty()) {
            epListIdx = findMatchingDirectEpisodeIndex(
                movieTitle = movieMeta.title,
                cleanSeasonTitle = cleanSeason,
                directLinks = matchedSeason.directLinks,
                fragment = fragment,
                targetEpisode = eNum
            )
            if (epListIdx >= 0 && eNum == null) {
                val dl = matchedSeason.directLinks[epListIdx]
                eNum = TitleUtils.parsePositiveInt(dl.episodeNumber)
                    ?: TitleUtils.extractSeasonAndEpisode("$cleanSeason - ${dl.title}").second
                    ?: (epListIdx + 1)
            }
        }
    }
    return LocatedHistoryEpisode(
        seasonIndex = seasonIdx,
        episodeListIndex = epListIdx,
        seasonNumber = sNum,
        episodeNumber = eNum,
        fragment = fragment
    )
}

private fun buildSeriesWatchSnapshot(
    entries: List<WatchHistoryEntry>,
    movieMeta: VegaMeta,
    episodesMap: Map<String, List<VegaLink>>,
    isSeries: Boolean,
    fallbackSeasonIndex: Int
): SeriesWatchSnapshot {
    if (!isSeries || entries.isEmpty()) {
        return SeriesWatchSnapshot(emptyMap(), emptyMap(), emptyList())
    }
    val bySeasonEp = LinkedHashMap<Pair<Int, Int>, EpisodeWatchState>()
    val byFragment = LinkedHashMap<String, EpisodeWatchState>()
    val dedupContributions = LinkedHashMap<String, Float>()

    for (entry in entries) {
        if (entry.position <= 0L || entry.duration <= 0L) continue
        val raw = (entry.position.toFloat() / entry.duration.toFloat()).coerceIn(0f, 1f)
        val completed = TitleUtils.isWatchCompleted(entry.position, entry.duration)
        val contribution = TitleUtils.effectiveEpisodeContribution(entry.position, entry.duration)
        val located = locateHistoryEpisode(entry, movieMeta, episodesMap, fallbackSeasonIndex)
        val state = EpisodeWatchState(
            rawProgress = raw,
            effectiveContribution = contribution,
            isCompleted = completed,
            entryLink = entry.link
        )

        val normFrag = located.fragment.trim().lowercase()
        if (normFrag.isNotEmpty()) {
            val prev = byFragment[normFrag]
            if (prev == null || state.effectiveContribution > prev.effectiveContribution) {
                byFragment[normFrag] = state
            }
        }

        val epNum = located.episodeNumber
        if (epNum != null) {
            val seKey = (located.seasonNumber ?: 1) to epNum
            val prev = bySeasonEp[seKey]
            if (prev == null || state.effectiveContribution > prev.effectiveContribution) {
                bySeasonEp[seKey] = state
            }
            val dedupKey = "se:${seKey.first}:${seKey.second}"
            dedupContributions[dedupKey] = maxOf(dedupContributions[dedupKey] ?: 0f, contribution)
        } else if (normFrag.isNotEmpty()) {
            val dedupKey = "frag:$normFrag"
            dedupContributions[dedupKey] = maxOf(dedupContributions[dedupKey] ?: 0f, contribution)
        }
    }

    return SeriesWatchSnapshot(
        bySeasonEpisode = bySeasonEp,
        byNormalizedFragment = byFragment,
        uniqueContributions = dedupContributions.values.toList()
    )
}

private fun computeTotalSeriesEpisodesForMeta(
    movieMeta: VegaMeta,
    episodesMap: Map<String, List<VegaLink>>,
    episodeMetadata: Map<Pair<Int, Int>, EpisodeMetadata>
): Int {
    val availableSeasons = LinkedHashSet<Int>()
    val loadedCountBySeason = HashMap<Int, Int>()
    var unnumberedMaxLoaded = 0

    for (vl in movieMeta.linkList) {
        val seasonNum = TitleUtils.parsePositiveInt(vl.seasonNumber)
            ?: TitleUtils.extractSeasonAndEpisode(vl.title).first
        if (seasonNum != null) {
            availableSeasons.add(seasonNum)
        }

        val cleanEp = com.samyak.player.net.VegaEpisodeHelper.cleanOptionalField(vl.episodesLink)
        val loadedCount = if (cleanEp != null) {
            episodesMap[cleanEp]?.let { list ->
                com.samyak.player.net.VegaEpisodeHelper.filterRealEpisodes(list) { it.title }.size
            } ?: 0
        } else {
            vl.directLinks?.size ?: 0
        }

        if (loadedCount > 0) {
            if (seasonNum != null) {
                loadedCountBySeason[seasonNum] = maxOf(loadedCountBySeason[seasonNum] ?: 0, loadedCount)
            } else {
                unnumberedMaxLoaded = maxOf(unnumberedMaxLoaded, loadedCount)
            }
        }
    }

    val metadataCountBySeason = HashMap<Int, Int>()
    for ((season, _) in episodeMetadata.keys) {
        if (season > 0) {
            metadataCountBySeason[season] = (metadataCountBySeason[season] ?: 0) + 1
        }
    }

    return TitleUtils.estimateTotalSeriesEpisodes(
        availableSeasons = availableSeasons,
        loadedCountBySeason = loadedCountBySeason,
        metadataCountBySeason = metadataCountBySeason,
        unnumberedMaxLoadedCount = unnumberedMaxLoaded,
        fallbackTotalMetadataCount = episodeMetadata.size
    )
}

private fun findSeasonIndexByNumber(movieMeta: VegaMeta, targetSeasonNumber: Int): Int {
    return movieMeta.linkList.indexOfFirst { vl ->
        val vlSeason = TitleUtils.parsePositiveInt(vl.seasonNumber)
            ?: TitleUtils.extractSeasonAndEpisode(vl.title).first
        vlSeason == targetSeasonNumber
    }
}

private fun resolveSeriesResumeTarget(
    latestEntry: WatchHistoryEntry?,
    snapshot: SeriesWatchSnapshot,
    movieMeta: VegaMeta,
    episodesMap: Map<String, List<VegaLink>>,
    episodeMetadata: Map<Pair<Int, Int>, EpisodeMetadata>,
    fallbackSeasonIndex: Int
): SeriesResumeTarget? {
    if (latestEntry == null || latestEntry.position <= 0L || movieMeta.linkList.isEmpty()) {
        return null
    }

    val located = locateHistoryEpisode(latestEntry, movieMeta, episodesMap, fallbackSeasonIndex)
    if (!TitleUtils.isWatchCompleted(latestEntry.position, latestEntry.duration)) {
        return SeriesResumeTarget(
            label = TitleUtils.formatSeriesActionLabel(
                isContinuingNext = false,
                seasonNumber = located.seasonNumber,
                episodeNumber = located.episodeNumber
            ),
            seasonIndex = located.seasonIndex,
            episodeListIndex = located.episodeListIndex.coerceAtLeast(0),
            targetSeasonNumber = located.seasonNumber,
            targetEpisodeNumber = located.episodeNumber,
            existingEntryLink = latestEntry.link,
            matchFragment = located.fragment
        )
    }

    // Current episode is completed (>= 90%): advance to the next episode (or next season's E1).
    val matchedSeason = movieMeta.linkList.getOrNull(located.seasonIndex) ?: return null
    val cleanSeason = TitleUtils.cleanTitle(matchedSeason.title)
    val cleanEp = com.samyak.player.net.VegaEpisodeHelper.cleanOptionalField(matchedSeason.episodesLink)
    val loadedEps = cleanEp?.let { episodesMap[it] }?.let { list ->
        com.samyak.player.net.VegaEpisodeHelper.filterRealEpisodes(list) { it.title }
    }
    val curSeasonNum = located.seasonNumber ?: 1

    fun buildNextTarget(seasonIdx: Int, epIdx: Int, sNum: Int, eNum: Int): SeriesResumeTarget {
        val existingNext = snapshot.bySeasonEpisode[sNum to eNum]
        val hasPartialNext = existingNext != null && !existingNext.isCompleted && existingNext.rawProgress > 0f
        return SeriesResumeTarget(
            label = TitleUtils.formatSeriesActionLabel(
                isContinuingNext = !hasPartialNext,
                seasonNumber = sNum,
                episodeNumber = eNum
            ),
            seasonIndex = seasonIdx,
            episodeListIndex = epIdx,
            targetSeasonNumber = sNum,
            targetEpisodeNumber = eNum,
            existingEntryLink = if (hasPartialNext) existingNext?.entryLink else null,
            matchFragment = ""
        )
    }

    if (!loadedEps.isNullOrEmpty()) {
        val curIdx = if (located.episodeListIndex >= 0) {
            located.episodeListIndex
        } else {
            ((located.episodeNumber ?: 1) - 1)
        }
        val nextIdx = curIdx + 1
        if (nextIdx in loadedEps.indices) {
            val nextEp = loadedEps[nextIdx]
            val nextEpNum = TitleUtils.parsePositiveInt(nextEp.episodeNumber)
                ?: TitleUtils.extractSeasonAndEpisode("$cleanSeason - ${nextEp.title}").second
                ?: (nextIdx + 1)
            return buildNextTarget(located.seasonIndex, nextIdx, curSeasonNum, nextEpNum)
        }
        val nextSeasonNum = curSeasonNum + 1
        val nextSeasonIdx = findSeasonIndexByNumber(movieMeta, nextSeasonNum)
        return if (nextSeasonIdx >= 0) buildNextTarget(nextSeasonIdx, 0, nextSeasonNum, 1) else null
    }

    val dls = matchedSeason.directLinks
    if (cleanEp == null && !dls.isNullOrEmpty()) {
        val curIdx = if (located.episodeListIndex >= 0) {
            located.episodeListIndex
        } else {
            ((located.episodeNumber ?: 1) - 1)
        }
        val nextIdx = curIdx + 1
        if (nextIdx in dls.indices) {
            val nextDl = dls[nextIdx]
            val nextEpNum = TitleUtils.parsePositiveInt(nextDl.episodeNumber)
                ?: TitleUtils.extractSeasonAndEpisode("$cleanSeason - ${nextDl.title}").second
                ?: (nextIdx + 1)
            return buildNextTarget(located.seasonIndex, nextIdx, curSeasonNum, nextEpNum)
        }
        val nextSeasonNum = curSeasonNum + 1
        val nextSeasonIdx = findSeasonIndexByNumber(movieMeta, nextSeasonNum)
        return if (nextSeasonIdx >= 0) buildNextTarget(nextSeasonIdx, 0, nextSeasonNum, 1) else null
    }

    // Episodes for this season are still loading; consult Cinemeta/TVMaze metadata if ready.
    val curEpNum = located.episodeNumber
    if (curEpNum != null && episodeMetadata.isNotEmpty()) {
        val nextEpNum = curEpNum + 1
        if (episodeMetadata.containsKey(curSeasonNum to nextEpNum)) {
            return buildNextTarget(located.seasonIndex, nextEpNum - 1, curSeasonNum, nextEpNum)
        }
        val nextSeasonNum = curSeasonNum + 1
        val nextSeasonIdx = findSeasonIndexByNumber(movieMeta, nextSeasonNum)
        if (nextSeasonIdx >= 0) {
            return buildNextTarget(nextSeasonIdx, 0, nextSeasonNum, 1)
        }
        return null
    }

    return null
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun HeroBackdropWithTrailer(
    resolvedImageUrl: String,
    refererHeader: String?,
    resolvedTrailer: ResolvedTrailer?,
    backgroundMode: DetailBackgroundMode,
    isMuted: Boolean,
    isHeroVisible: Boolean,
    trailerPlaybackFailed: Boolean,
    onToggleMute: () -> Unit,
    onTrailerFailed: () -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var isFirstFrameRendered by remember(resolvedTrailer) { mutableStateOf(false) }

    val trailerHttpClient = remember {
        OkHttpClient.Builder()
            .dns(com.samyak.iptvminepro.network.DnsPreferenceManager.getDns(context))
            .followRedirects(true)
            .build()
    }

    val exoPlayer = remember(resolvedTrailer, trailerPlaybackFailed) {
        if (resolvedTrailer == null || trailerPlaybackFailed) {
            null
        } else {
            val dataSourceFactory = OkHttpDataSource.Factory(trailerHttpClient)
                .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
            val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

            ExoPlayer.Builder(context)
                .setMediaSourceFactory(mediaSourceFactory)
                .build()
                .apply {
                    repeatMode = Player.REPEAT_MODE_ONE
                    videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                    volume = if (isMuted) 0f else 1f
                    when (resolvedTrailer) {
                        is ResolvedTrailer.Single -> {
                            setMediaItem(MediaItem.fromUri(resolvedTrailer.url))
                        }
                        is ResolvedTrailer.Merged -> {
                            val videoSource = mediaSourceFactory.createMediaSource(
                                MediaItem.fromUri(resolvedTrailer.videoUrl)
                            )
                            val audioSource = mediaSourceFactory.createMediaSource(
                                MediaItem.fromUri(resolvedTrailer.audioUrl)
                            )
                            setMediaSource(MergingMediaSource(videoSource, audioSource))
                        }
                    }
                    prepare()
                }
        }
    }

    DisposableEffect(exoPlayer) {
        if (exoPlayer == null) return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                isFirstFrameRendered = true
            }

            override fun onPlayerError(error: PlaybackException) {
                android.util.Log.w("MovieDetailScreen", "Trailer playback failed, falling back to image", error)
                onTrailerFailed()
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    val shouldPlay = backgroundMode == DetailBackgroundMode.TRAILER &&
        isResumed &&
        isHeroVisible &&
        !trailerPlaybackFailed

    LaunchedEffect(exoPlayer, shouldPlay) {
        exoPlayer?.let { player ->
            player.playWhenReady = shouldPlay
            if (shouldPlay) player.play() else player.pause()
        }
    }

    LaunchedEffect(exoPlayer, isMuted) {
        exoPlayer?.volume = if (isMuted) 0f else 1f
    }

    val showTrailerVideo = exoPlayer != null &&
        backgroundMode == DetailBackgroundMode.TRAILER &&
        !trailerPlaybackFailed

    val videoAlpha by animateFloatAsState(
        targetValue = if (showTrailerVideo && isFirstFrameRendered) 1f else 0f,
        animationSpec = tween(durationMillis = 350),
        label = "trailerFade"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(420.dp)
    ) {
        // Static backdrop image: instant load, Image mode, and seamless fallback
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(resolvedImageUrl)
                .apply {
                    addHeader(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                    )
                    if (refererHeader != null) {
                        addHeader("Referer", refererHeader)
                    }
                }
                .crossfade(true)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        if (showTrailerVideo && exoPlayer != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        keepScreenOn = false
                        player = exoPlayer
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = videoAlpha }
            )
        }

        // Subtle gradient – mostly transparent at top, dark at bottom to blend into content
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.05f),
                            0.35f to Color.Black.copy(alpha = 0.10f),
                            0.72f to Color(0xFF0F0E13).copy(alpha = 0.55f),
                            1.0f to Color(0xFF0F0E13)
                        )
                    )
                )
        )

        // Back navigation button
        IconButton(
            onClick = onBackClick,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(top = 4.dp, start = 12.dp)
                .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Color.White
            )
        }

        // Top-right speaker toggle (shown only when trailer is active)
        if (backgroundMode == DetailBackgroundMode.TRAILER && resolvedTrailer != null && !trailerPlaybackFailed) {
            IconButton(
                onClick = onToggleMute,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 4.dp, end = 12.dp)
                    .size(40.dp)
                    .background(Color.Black.copy(alpha = 0.50f), CircleShape)
                    .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            ) {
                Icon(
                    imageVector = if (isMuted) {
                        Icons.AutoMirrored.Filled.VolumeOff
                    } else {
                        Icons.AutoMirrored.Filled.VolumeUp
                    },
                    contentDescription = if (isMuted) "Unmute Trailer" else "Mute Trailer",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
