package com.samyak.iptvminepro.ui.components

import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalContext
import com.samyak.iptvminepro.model.VegaPost
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme

internal const val PORTRAIT_CARD_RATIO = 0.7f
internal const val SQUARE_CARD_RATIO = 1f
internal const val LANDSCAPE_CARD_RATIO = 16f / 9f

/**
 * Automatically snaps a card's aspect ratio to clean UI buckets (portrait poster,
 * square, or 16:9 landscape banner) using loaded intrinsic image dimensions first,
 * falling back to the scraper-provided [hintAspectRatio], then [PORTRAIT_CARD_RATIO].
 */
internal fun resolveCardAspectRatio(
    intrinsicWidth: Float = 0f,
    intrinsicHeight: Float = 0f,
    hintAspectRatio: Float? = null
): Float {
    val raw = when {
        intrinsicWidth > 0f && intrinsicHeight > 0f &&
            intrinsicWidth.isFinite() && intrinsicHeight.isFinite() -> intrinsicWidth / intrinsicHeight
        hintAspectRatio != null && hintAspectRatio.isFinite() && hintAspectRatio > 0f -> hintAspectRatio
        else -> return PORTRAIT_CARD_RATIO
    }
    return when {
        raw >= 1.25f -> LANDSCAPE_CARD_RATIO
        raw >= 0.90f -> SQUARE_CARD_RATIO
        else -> PORTRAIT_CARD_RATIO
    }
}

internal object CardAspectRatioCache {
    private val cache = LruCache<String, Float>(400)
    private var version by mutableIntStateOf(0)

    fun normalizeUrl(url: String): String = if (url.startsWith("//")) "https:$url" else url

    fun get(url: String): Float? = if (url.isBlank()) null else cache.get(url)

    fun put(url: String, ratio: Float) {
        if (url.isBlank()) return
        val prev = cache.get(url)
        if (prev == null || kotlin.math.abs(prev - ratio) > 0.01f) {
            cache.put(url, ratio)
            version++
        }
    }

    /**
     * Reads [version] so Compose recomposes rows/grids automatically once image dimensions load.
     */
    fun isLandscapeList(posts: List<VegaPost>): Boolean {
        @Suppress("UNUSED_VARIABLE")
        val observedVersion = version
        val sample = posts.take(6)
        if (sample.isEmpty()) return false
        return sample.any { post ->
            val hint = post.aspectRatio ?: get(normalizeUrl(post.image))
            resolveCardAspectRatio(hintAspectRatio = hint) >= 1.25f
        }
    }
}

@Composable
fun MovieCard(
    movie: VegaPost,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null
) {
    val isBlackTheme = LocalIsBlackTheme.current
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (isFocused) 1.05f else 1.0f, label = "movieCardScale")
    val context = LocalContext.current

    val resolvedImageUrl = remember(movie.image) {
        CardAspectRatioCache.normalizeUrl(movie.image)
    }

    var targetRatio by remember(resolvedImageUrl, movie.aspectRatio) {
        mutableFloatStateOf(
            CardAspectRatioCache.get(resolvedImageUrl)
                ?: resolveCardAspectRatio(hintAspectRatio = movie.aspectRatio)
        )
    }
    val cardAspectRatio by animateFloatAsState(
        targetValue = targetRatio,
        label = "movieCardAspectRatio"
    )

    val refererHeader = remember(resolvedImageUrl) {
        try {
            val uri = android.net.Uri.parse(resolvedImageUrl)
            val host = uri.host
            if (host != null) {
                val parts = host.split(".")
                if (parts.size >= 2) {
                    val domain = parts.takeLast(2).joinToString(".")
                    "https://$domain/"
                } else {
                    "https://$host/"
                }
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .onFocusChanged { isFocused = it.isFocused }
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(cardAspectRatio), // Auto-detected poster/square/banner ratio
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isBlackTheme) Color(0xFF121212) else Color(0xFF1D1B26)
            ),
            border = when {
                isFocused -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                isBlackTheme -> BorderStroke(1.dp, Color(0xFF262626))
                else -> null
            },
            elevation = CardDefaults.cardElevation(
                defaultElevation = if (isFocused) 8.dp else 2.dp
            )
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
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
                    contentDescription = movie.title,
                    contentScale = ContentScale.Crop,
                    onSuccess = { state ->
                        val size = state.painter.intrinsicSize
                        if (size.width > 0f && size.height > 0f &&
                            size.width.isFinite() && size.height.isFinite()
                        ) {
                            val resolved = resolveCardAspectRatio(size.width, size.height, movie.aspectRatio)
                            if (kotlin.math.abs(targetRatio - resolved) > 0.01f) {
                                targetRatio = resolved
                            }
                            CardAspectRatioCache.put(resolvedImageUrl, resolved)
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF2C2A36))
                )

                if (!badgeText.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFFE50914))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = badgeText,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = movie.title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

@Composable
fun MovieListItem(
    movie: VegaPost,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isBlackTheme = LocalIsBlackTheme.current
    val context = LocalContext.current

    val resolvedImageUrl = remember(movie.image) {
        CardAspectRatioCache.normalizeUrl(movie.image)
    }

    var targetRatio by remember(resolvedImageUrl, movie.aspectRatio) {
        mutableFloatStateOf(
            CardAspectRatioCache.get(resolvedImageUrl)
                ?: resolveCardAspectRatio(hintAspectRatio = movie.aspectRatio)
        )
    }
    val cardAspectRatio by animateFloatAsState(
        targetValue = targetRatio,
        label = "movieListAspectRatio"
    )

    val refererHeader = remember(resolvedImageUrl) {
        try {
            val uri = android.net.Uri.parse(resolvedImageUrl)
            val host = uri.host
            if (host != null) {
                val parts = host.split(".")
                if (parts.size >= 2) {
                    val domain = parts.takeLast(2).joinToString(".")
                    "https://$domain/"
                } else {
                    "https://$host/"
                }
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Card(
            modifier = Modifier
                .height(88.dp)
                .aspectRatio(cardAspectRatio),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isBlackTheme) Color(0xFF121212) else Color(0xFF1D1B26)
            ),
            border = if (isBlackTheme) BorderStroke(1.dp, Color(0xFF262626)) else null,
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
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
                contentDescription = movie.title,
                contentScale = ContentScale.Crop,
                onSuccess = { state ->
                    val size = state.painter.intrinsicSize
                    if (size.width > 0f && size.height > 0f &&
                        size.width.isFinite() && size.height.isFinite()
                    ) {
                        val resolved = resolveCardAspectRatio(size.width, size.height, movie.aspectRatio)
                        if (kotlin.math.abs(targetRatio - resolved) > 0.01f) {
                            targetRatio = resolved
                        }
                        CardAspectRatioCache.put(resolvedImageUrl, resolved)
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF2C2A36))
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Text(
            text = movie.title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
