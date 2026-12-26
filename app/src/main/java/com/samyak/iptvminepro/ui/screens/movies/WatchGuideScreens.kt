package com.samyak.iptvminepro.ui.screens.movies

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.samyak.iptvminepro.model.FlowchartRow
import com.samyak.iptvminepro.model.ProviderType
import com.samyak.iptvminepro.model.WatchGuideCollection
import com.samyak.iptvminepro.model.WatchGuideFilter
import com.samyak.iptvminepro.model.WatchGuideMovie
import com.samyak.iptvminepro.model.WatchGuidePhase
import com.samyak.iptvminepro.provider.ExtensionRepository
import com.samyak.iptvminepro.provider.ProviderRepository
import com.samyak.iptvminepro.provider.VegaProviderRunner
import com.samyak.iptvminepro.ui.screens.settings.TmdbApiKeyPreferenceManager
import com.samyak.iptvminepro.ui.screens.settings.rememberReducedMotionEnabled
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.iptvminepro.ui.viewmodel.HomeViewModel
import com.samyak.iptvminepro.ui.viewmodel.MovieSearchViewModel
import com.samyak.iptvminepro.utils.CategoryBannerUtils
import com.samyak.iptvminepro.utils.WatchGuideCatalog
import com.samyak.iptvminepro.utils.WatchGuideResolver
import com.samyak.player.WatchHistoryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 100% automatic Watch Guide discovery & search screen.
 * Combines live Cinemeta / IMDb discovery with the user's active Vega provider.
 */
@Composable
fun WatchGuideSearchScreen(
    viewModel: MovieSearchViewModel,
    onOpenWatchGuide: (WatchGuideMovie) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotionEnabled()

    val screenBackground = when {
        isBlackTheme -> Color.Black
        isDarkTheme -> Color(0xFF0F0F12)
        else -> MaterialTheme.colorScheme.background
    }
    val cardBackground = when {
        isBlackTheme -> Color(0xFF141416)
        isDarkTheme -> Color(0xFF1C1C1E)
        else -> MaterialTheme.colorScheme.surface
    }
    val cardBorderColor = when {
        isBlackTheme -> Color(0xFF262629)
        isDarkTheme -> Color(0xFF2C2C2E)
        else -> Color(0xFFE5E5EA)
    }
    val accent = MaterialTheme.colorScheme.primary

    val extensionRepo = remember(context) { ExtensionRepository.getInstance(context) }
    val installedExtensions by extensionRepo.installedExtensionsFlow.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(installedExtensions) {
        viewModel.initIfNeeded()
    }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.initIfNeeded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedProvider by viewModel.selectedProvider.collectAsState()
    val scrapers by viewModel.scrapers.collectAsState()
    val selectedScraper by viewModel.selectedScraper.collectAsState()
    val movies by viewModel.movies.collectAsState()
    val moviesByScraper by viewModel.moviesByScraper.collectAsState()
    val isProviderLoading by viewModel.isLoading.collectAsState()
    val isScrapersLoading by viewModel.isScrapersLoading.collectAsState()

    var selectedFilter by rememberSaveable { mutableStateOf(WatchGuideFilter.ALL) }
    var featuredGuides by remember { mutableStateOf<List<WatchGuideCollection>>(emptyList()) }
    var discoveryItems by remember { mutableStateOf<List<WatchGuideMovie>>(emptyList()) }
    var isDiscoveryLoading by remember { mutableStateOf(false) }

    LaunchedEffect(searchQuery, selectedFilter) {
        val cleanQuery = searchQuery.trim()
        if (cleanQuery.isNotEmpty()) {
            delay(300)
        }
        isDiscoveryLoading = true
        try {
            coroutineScope {
                val featuredDeferred = async {
                    WatchGuideResolver.fetchFeaturedGuides(selectedFilter, cleanQuery)
                }
                val discoveryDeferred = async {
                    WatchGuideResolver.fetchDiscoveryItems(selectedFilter, cleanQuery)
                }
                featuredGuides = featuredDeferred.await()
                discoveryItems = discoveryDeferred.await()
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            isDiscoveryLoading = false
        }
    }

    val providerEntries = remember(selectedScraper, movies, moviesByScraper, selectedFilter, installedExtensions) {
        val singleScraper = selectedScraper
        val raw = if (singleScraper != null) {
            if (singleScraper.value in installedExtensions) {
                movies.map { it to singleScraper }
            } else {
                emptyList()
            }
        } else {
            val seen = HashSet<String>()
            buildList {
                moviesByScraper.forEach { (scraper, list) ->
                    if (scraper.value !in installedExtensions) return@forEach
                    list.forEach { post ->
                        val key = post.link.ifBlank { post.title.lowercase() }
                        if (seen.add(key)) {
                            add(post to scraper)
                        }
                    }
                }
            }
        }
        when (selectedFilter) {
            WatchGuideFilter.ALL -> raw
            WatchGuideFilter.WEB_SERIES -> {
                val matched = raw.filter { (post, _) -> WatchGuideCatalog.looksLikeSeriesTitle(post.title) }
                if (matched.isNotEmpty()) matched else raw
            }
            WatchGuideFilter.MOVIES -> {
                val matched = raw.filterNot { (post, _) -> WatchGuideCatalog.looksLikeSeriesTitle(post.title) }
                if (matched.isNotEmpty()) matched else raw
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground)
    ) {
        // Apple-style rounded pill search bar
        Surface(
            color = cardBackground,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, cardBorderColor),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search any movie, web series, or franchise...",
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { viewModel.onSearchQueryChanged(it) },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 15.sp
                        ),
                        cursorBrush = SolidColor(accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboardController?.hide()
                                viewModel.submitSearch()
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { viewModel.clearSearch() },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Compact content filter chips (All / Movies / Web Series)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
        ) {
            val filters = listOf(
                WatchGuideFilter.ALL to "All",
                WatchGuideFilter.MOVIES to "Movies",
                WatchGuideFilter.WEB_SERIES to "Web Series"
            )
            items(filters, key = { it.first.name }) { (filter, label) ->
                val isSelected = selectedFilter == filter
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        if (selectedFilter != filter) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedFilter = filter
                        }
                    },
                    label = {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent,
                        selectedLabelColor = Color.White,
                        containerColor = cardBackground,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    border = if (isSelected) null else BorderStroke(1.dp, cardBorderColor),
                    shape = RoundedCornerShape(10.dp)
                )
            }
        }

        if (isDiscoveryLoading || isProviderLoading || isScrapersLoading) {
            LinearProgressIndicator(
                color = accent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (featuredGuides.isNotEmpty()) {
                item(span = { GridItemSpan(3) }) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 2.dp, bottom = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AccountTree,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "VIEWING GUIDES",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.6.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(
                                items = featuredGuides,
                                key = { it.id }
                            ) { guide ->
                                CuratedGuideCard(
                                    guide = guide,
                                    cardBackground = cardBackground,
                                    cardBorderColor = cardBorderColor,
                                    accent = accent,
                                    reducedMotion = reducedMotion,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOpenWatchGuide(
                                            WatchGuideMovie(
                                                title = guide.title,
                                                guideId = guide.id
                                            )
                                        )
                                    }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }
            }

            if (discoveryItems.isNotEmpty()) {
                item(span = { GridItemSpan(3) }) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 2.dp, bottom = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AccountTree,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (searchQuery.isBlank()) "DISCOVER & FRANCHISES" else "WATCH GUIDE MATCHES",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.6.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(
                                items = discoveryItems,
                                key = { it.imdbId.ifBlank { "${it.title}_${it.year}" } }
                            ) { item ->
                                WatchGuidePosterTile(
                                    movie = item,
                                    cardBackground = cardBackground,
                                    cardBorderColor = cardBorderColor,
                                    reducedMotion = reducedMotion,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOpenWatchGuide(item)
                                    },
                                    modifier = Modifier.width(108.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }
            }

            item(span = { GridItemSpan(3) }) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (searchQuery.isBlank()) "FROM YOUR PROVIDER" else "PROVIDER RESULTS",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 2.dp, top = 4.dp)
                    )
                    val activeScrapers = remember(scrapers, installedExtensions) {
                        scrapers.filter { it.value in installedExtensions }
                    }
                    if (activeScrapers.size > 1) {
                        Spacer(modifier = Modifier.height(6.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item(key = "all_scrapers") {
                                val isAllSelected = selectedScraper == null
                                FilterChip(
                                    selected = isAllSelected,
                                    onClick = {
                                        if (!isAllSelected) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.selectAllScrapers()
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = "All",
                                            fontSize = 12.sp,
                                            fontWeight = if (isAllSelected) FontWeight.SemiBold else FontWeight.Medium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent,
                                        selectedLabelColor = Color.White,
                                        containerColor = cardBackground,
                                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    border = if (isAllSelected) null else BorderStroke(1.dp, cardBorderColor),
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                            items(
                                items = activeScrapers,
                                key = { it.value }
                            ) { scraper ->
                                val isSelected = selectedScraper?.value == scraper.value
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        if (!isSelected) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.selectScraper(scraper)
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = scraper.display_name,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent,
                                        selectedLabelColor = Color.White,
                                        containerColor = cardBackground,
                                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    border = if (isSelected) null else BorderStroke(1.dp, cardBorderColor),
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (providerEntries.isEmpty() && !isProviderLoading && !isScrapersLoading) {
                item(span = { GridItemSpan(3) }) {
                    Surface(
                        color = cardBackground,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, cardBorderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Movie,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = when {
                                    viewModel.activeProviders.isEmpty() ->
                                        "Tap any title above to view its franchise order, or add a Vega provider to open details directly."
                                    installedExtensions.isEmpty() ->
                                        "No extensions installed. Install an extension in Settings to browse provider results."
                                    searchQuery.isNotBlank() ->
                                        "No provider results for \"$searchQuery\"."
                                    else ->
                                        "Search any movie or web series to build its viewing guide automatically."
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = providerEntries,
                    key = { index, (post, scraper) ->
                        "${scraper.value}_${post.link.ifBlank { post.title }}_$index"
                    }
                ) { _, (post, scraper) ->
                    val provider = selectedProvider ?: viewModel.activeProviders.firstOrNull()
                    val isSeries = remember(post.title) { WatchGuideCatalog.looksLikeSeriesTitle(post.title) }
                    WatchGuidePosterTile(
                        movie = WatchGuideMovie(
                            title = post.title,
                            posterUrl = post.image,
                            postLink = post.link,
                            providerUrl = provider?.url.orEmpty(),
                            scraperValue = scraper.value,
                            isSeries = isSeries
                        ),
                        cardBackground = cardBackground,
                        cardBorderColor = cardBorderColor,
                        reducedMotion = reducedMotion,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (provider != null) {
                                onOpenWatchGuide(
                                    WatchGuideMovie(
                                        title = post.title,
                                        posterUrl = post.image,
                                        postLink = post.link,
                                        providerUrl = provider.url,
                                        scraperValue = scraper.value,
                                        isSeries = isSeries
                                    )
                                )
                            } else {
                                Toast.makeText(
                                    context,
                                    "No active Vega provider configured",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun CuratedGuideCard(
    guide: WatchGuideCollection,
    cardBackground: Color,
    cardBorderColor: Color,
    accent: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = if (isPressed) Spring.StiffnessHigh else Spring.StiffnessMediumLow
        ),
        label = "curatedGuideCardScale"
    )
    val leadPosterUrl = remember(guide) {
        guide.phases.firstOrNull()?.movies?.firstOrNull()?.posterUrl.orEmpty()
    }
    val countLabel = when {
        guide.phases.size > 1 -> "${guide.phases.size} Phases • ${guide.totalItems} titles"
        guide.totalItems > 1 -> "${guide.totalItems} titles"
        else -> "Collection"
    }

    Surface(
        color = cardBackground,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, cardBorderColor),
        modifier = Modifier
            .width(248.dp)
            .scale(scale)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Card(
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.5.dp, cardBorderColor),
                colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.12f)),
                modifier = Modifier.size(width = 50.dp, height = 74.dp)
            ) {
                var imageFailed by remember(leadPosterUrl) { mutableStateOf(false) }
                if (leadPosterUrl.isNotBlank() && !imageFailed) {
                    PosterImage(
                        url = leadPosterUrl,
                        contentDescription = guide.title,
                        onError = { imageFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccountTree,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = guide.title,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = guide.subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    color = accent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = countLabel,
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchGuidePosterTile(
    movie: WatchGuideMovie,
    cardBackground: Color,
    cardBorderColor: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = if (isPressed) Spring.StiffnessHigh else Spring.StiffnessMediumLow
        ),
        label = "watchGuidePosterTileScale"
    )
    val accent = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Card(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(0.75.dp, cardBorderColor),
            colors = CardDefaults.cardColors(containerColor = cardBackground),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                var imageFailed by remember(movie.posterUrl) { mutableStateOf(false) }
                if (movie.posterUrl.isNotBlank() && !imageFailed) {
                    PosterImage(
                        url = movie.posterUrl,
                        contentDescription = movie.title,
                        onError = { imageFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Movie,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                if (movie.isSeries) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "SERIES",
                            color = accent,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.3.sp
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = movie.title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            lineHeight = 15.sp,
            overflow = TextOverflow.Ellipsis
        )
        if (movie.year.isNotBlank()) {
            Text(
                text = movie.year,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }
}

/**
 * Figma-inspired connected Viewing Guide flowchart screen powered 100% live by
 * MCUAPI (MCU Phases 1–6), keyless TMDB Collections, optional TMDB API v3, and Cinemeta fallback.
 * Uses strictly native app theme colors. Tapping any poster node opens MovieDetailScreen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchGuideFlowScreen(
    seedTitle: String,
    seedImdbId: String = "",
    seedIsSeries: Boolean = false,
    seedLink: String = "",
    seedImageUrl: String = "",
    seedProviderUrl: String = "",
    seedScraperValue: String = "",
    guideId: String = "",
    onBack: () -> Unit,
    onOpenMovieDetail: (link: String, providerUrl: String, scraperValue: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val scrollState = rememberScrollState()
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val isDarkSurface = isBlackTheme || isDarkTheme
    val reducedMotion = rememberReducedMotionEnabled()

    val screenBackground = when {
        isBlackTheme -> Color.Black
        isDarkTheme -> Color(0xFF0F0F12)
        else -> MaterialTheme.colorScheme.background
    }
    val cardBackground = when {
        isBlackTheme -> Color(0xFF141416)
        isDarkTheme -> Color(0xFF1C1C1E)
        else -> MaterialTheme.colorScheme.surface
    }
    val cardBorderColor = when {
        isBlackTheme -> Color(0xFF262629)
        isDarkTheme -> Color(0xFF2C2C2E)
        else -> Color(0xFFE0E0E5)
    }
    val accent = MaterialTheme.colorScheme.primary
    val connectorColor = if (isDarkSurface) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f)
    }

    val runner = remember(context) { VegaProviderRunner(context) }
    DisposableEffect(runner) {
        onDispose { runner.destroy() }
    }

    val effectiveSeedSeries = remember(seedTitle, seedIsSeries) {
        seedIsSeries || WatchGuideCatalog.looksLikeSeriesTitle(seedTitle)
    }

    var collection by remember(guideId, seedTitle, seedImdbId, seedLink) {
        mutableStateOf(
            if (seedTitle.isNotBlank()) {
                WatchGuideCollection(
                    id = "loading",
                    title = seedTitle,
                    subtitle = "Loading viewing guide...",
                    phases = listOf(
                        WatchGuidePhase(
                            phaseNumber = 1,
                            title = "Viewing Order",
                            subtitle = "Finding connected titles...",
                            nextPhaseLabel = null,
                            movies = listOf(
                                WatchGuideMovie(
                                    title = seedTitle,
                                    imdbId = seedImdbId,
                                    posterUrl = seedImageUrl,
                                    postLink = seedLink,
                                    providerUrl = seedProviderUrl,
                                    scraperValue = seedScraperValue,
                                    isSeries = effectiveSeedSeries,
                                    guideId = guideId
                                )
                            )
                        )
                    )
                )
            } else {
                null
            }
        )
    }
    var currentPhaseIndex by rememberSaveable(guideId, seedTitle, seedImdbId, seedLink) {
        mutableIntStateOf(0)
    }
    var isResolvingGuide by remember(guideId, seedTitle, seedImdbId, seedLink) {
        mutableStateOf(true)
    }
    var reloadTrigger by remember { mutableIntStateOf(0) }
    var isChecklistMode by rememberSaveable { mutableStateOf(false) }

    var watchHistory by remember { mutableStateOf(WatchHistoryRepository.getWatchHistory(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                watchHistory = WatchHistoryRepository.getWatchHistory(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(
        guideId,
        seedTitle,
        seedImdbId,
        effectiveSeedSeries,
        seedLink,
        seedImageUrl,
        seedProviderUrl,
        seedScraperValue,
        reloadTrigger
    ) {
        if (guideId.isBlank() && seedTitle.isBlank() && seedImdbId.isBlank()) {
            isResolvingGuide = false
            return@LaunchedEffect
        }
        isResolvingGuide = true
        try {
            val tmdbApiKey = TmdbApiKeyPreferenceManager.getApiKey(context)
            val resolved = WatchGuideResolver.resolveViewingGuide(
                seedTitle = seedTitle,
                seedImdbId = seedImdbId,
                seedIsSeries = effectiveSeedSeries,
                seedLink = seedLink,
                seedImageUrl = seedImageUrl,
                seedProviderUrl = seedProviderUrl,
                seedScraperValue = seedScraperValue,
                guideId = guideId,
                tmdbApiKey = tmdbApiKey,
                forceRefresh = reloadTrigger > 0
            )
            collection = resolved.collection
            currentPhaseIndex = resolved.initialPhaseIndex
        } catch (e: CancellationException) {
            throw e
        } finally {
            isResolvingGuide = false
        }
    }

    val activeCollection = collection
    val activePhase: WatchGuidePhase? = remember(activeCollection, currentPhaseIndex) {
        if (activeCollection != null && activeCollection.phases.isNotEmpty()) {
            activeCollection.phases[currentPhaseIndex.coerceIn(0, activeCollection.phases.lastIndex)]
        } else {
            null
        }
    }

    val progressByPhase = remember(activeCollection, watchHistory) {
        activeCollection?.phases?.map { phase ->
            WatchGuideCatalog.computePhaseProgress(phase.movies, watchHistory)
        }.orEmpty()
    }
    val totalWatched = remember(progressByPhase) {
        progressByPhase.sumOf { it.watchedSteps.size }
    }
    val activePhaseProgress = progressByPhase.getOrNull(
        currentPhaseIndex.coerceIn(0, (progressByPhase.size - 1).coerceAtLeast(0))
    )

    val phaseChipsListState = rememberLazyListState()
    LaunchedEffect(currentPhaseIndex, activeCollection?.phases?.size) {
        val count = activeCollection?.phases?.size ?: 0
        if (count > 1) {
            phaseChipsListState.animateScrollToItem(currentPhaseIndex.coerceIn(0, count - 1))
        }
    }

    val headerTitle = activeCollection?.title ?: seedTitle.ifBlank { "Viewing Guide" }
    val headerSubtitle = when {
        activeCollection != null && activeCollection.totalItems > 1 && activeCollection.phases.size > 1 ->
            "${activePhase?.title ?: "Phase 1"} of ${activeCollection.phases.size} • ${activeCollection.totalItems} titles"
        activeCollection != null && activeCollection.totalItems > 1 ->
            "${activeCollection.totalItems} titles"
        else -> activePhase?.title.orEmpty()
    }

    val installedExtensions by remember(context) {
        ExtensionRepository.getInstance(context)
    }.installedExtensionsFlow.collectAsState()

    var resolvingMovieTitle by remember { mutableStateOf<String?>(null) }

    fun handleMovieTap(movie: WatchGuideMovie) {
        if (resolvingMovieTitle != null) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

        if (installedExtensions.isEmpty()) {
            Toast.makeText(
                context,
                "No extensions installed. Enable an extension in Settings.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (movie.postLink.isNotBlank() &&
            movie.providerUrl.isNotBlank() &&
            movie.scraperValue.isNotBlank() &&
            movie.scraperValue in installedExtensions
        ) {
            onOpenMovieDetail(movie.postLink, movie.providerUrl, movie.scraperValue)
            return
        }

        scope.launch {
            resolvingMovieTitle = movie.title
            try {
                val resolved = withContext(Dispatchers.IO) {
                    val providerRepo = ProviderRepository(context)
                    val installed = ExtensionRepository.getInstance(context).installedExtensionsFlow.value
                    val activeVega = providerRepo.getProviders()
                        .filter { it.isActive && it.safeType == ProviderType.VEGA }
                    if (activeVega.isEmpty() || installed.isEmpty()) return@withContext null

                    val preferredUrl = movie.providerUrl.ifBlank {
                        providerRepo.getPreferredActiveVegaProvider(activeVega)?.url
                    }
                    val orderedProviders = HomeViewModel.orderProvidersByPreference(activeVega, preferredUrl)
                    val queries = WatchGuideCatalog.buildSearchQueries(movie.title)

                    for (provider in orderedProviders) {
                        val manifest = runCatching { runner.fetchManifest(provider.url) }.getOrNull() ?: continue
                        val installedScrapers = HomeViewModel.filterAndSortInstalledScrapers(manifest, installed)
                        val orderedScrapers = if (movie.scraperValue.isNotBlank()) {
                            installedScrapers.sortedByDescending { it.value == movie.scraperValue }
                        } else {
                            installedScrapers
                        }
                        for (scraper in orderedScrapers) {
                            for (query in queries) {
                                val posts = runCatching {
                                    runner.getSearchPosts(provider.url, scraper.value, query, 1)
                                }.getOrNull().orEmpty()
                                val match = WatchGuideCatalog.pickBestProviderMatch(
                                    targetTitle = movie.title,
                                    candidates = posts,
                                    preferSeries = movie.isSeries
                                )
                                if (match != null && match.link.isNotBlank()) {
                                    return@withContext Triple(match.link, provider.url, scraper.value)
                                }
                            }
                        }
                    }
                    null
                }

                if (resolved != null) {
                    onOpenMovieDetail(resolved.first, resolved.second, resolved.third)
                } else {
                    Toast.makeText(
                        context,
                        "Could not find \"${movie.title}\" in your active provider",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                resolvingMovieTitle = null
            }
        }
    }

    Scaffold(
        containerColor = screenBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (isBlackTheme) Color(0xFF0A0A0C) else MaterialTheme.colorScheme.primary,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                ),
                navigationIcon = {
                    FilledIconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .padding(start = 12.dp, end = 8.dp)
                            .size(40.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color.White.copy(alpha = 0.2f),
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
                },
                title = {
                    Column {
                        Text(
                            text = headerTitle,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (headerSubtitle.isNotBlank()) {
                            Text(
                                text = headerSubtitle,
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (activeCollection != null && activeCollection.totalItems > 1) {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isChecklistMode = !isChecklistMode
                                scope.launch { scrollState.animateScrollTo(0) }
                            }
                        ) {
                            Icon(
                                imageVector = if (isChecklistMode) {
                                    Icons.Filled.AccountTree
                                } else {
                                    Icons.AutoMirrored.Filled.FormatListBulleted
                                },
                                contentDescription = if (isChecklistMode) "Flowchart view" else "All phases checklist",
                                tint = Color.White
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(screenBackground)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                if (activeCollection != null && activeCollection.totalItems > 1) {
                    val nextUpMovie: WatchGuideMovie? = if (isChecklistMode) {
                        activeCollection.phases.indices.firstNotNullOfOrNull { pIdx ->
                            val nextStep = progressByPhase.getOrNull(pIdx)?.nextUpStep
                            nextStep?.let { activeCollection.phases[pIdx].movies.getOrNull(it - 1) }
                        }
                    } else {
                        val nextStep = activePhaseProgress?.nextUpStep
                        nextStep?.let { activePhase?.movies?.getOrNull(it - 1) }
                    }
                    WatchGuideProgressCard(
                        watchedCount = totalWatched,
                        totalCount = activeCollection.totalItems,
                        nextUpMovie = nextUpMovie,
                        cardBackground = cardBackground,
                        cardBorderColor = cardBorderColor,
                        accent = accent,
                        reducedMotion = reducedMotion,
                        onNextUpClick = { movie -> handleMovieTap(movie) }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (!isChecklistMode && activeCollection != null && activeCollection.phases.size > 1) {
                    LazyRow(
                        state = phaseChipsListState,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                    ) {
                        items(activeCollection.phases.indices.toList()) { idx ->
                            val phase = activeCollection.phases[idx]
                            val selected = idx == currentPhaseIndex
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (idx != currentPhaseIndex) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentPhaseIndex = idx
                                        scope.launch { scrollState.animateScrollTo(0) }
                                    }
                                },
                                label = {
                                    Text(
                                        text = phase.title,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent,
                                    selectedLabelColor = Color.White,
                                    containerColor = cardBackground,
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                border = if (selected) null else BorderStroke(1.dp, cardBorderColor),
                                shape = RoundedCornerShape(10.dp)
                            )
                        }
                    }
                }

                if (isResolvingGuide) {
                    LinearProgressIndicator(
                        color = accent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }

                if (activePhase == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 64.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No viewing guide found.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 15.sp
                        )
                    }
                } else if (isChecklistMode && activeCollection != null) {
                    WatchGuideChecklistView(
                        collection = activeCollection,
                        progressByPhase = progressByPhase,
                        cardBackground = cardBackground,
                        cardBorderColor = cardBorderColor,
                        accent = accent,
                        reducedMotion = reducedMotion,
                        onMovieClick = ::handleMovieTap
                    )
                } else {
                    AnimatedContent(
                        targetState = activePhase,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                            } else {
                                (fadeIn(tween(240)) + slideInHorizontally { it / 8 }) togetherWith
                                    (fadeOut(tween(160)) + slideOutHorizontally { -it / 8 })
                            }
                        },
                        label = "watchGuidePhaseTransition"
                    ) { phase ->
                        val rows = remember(phase.movies) {
                            WatchGuideCatalog.buildFlowchartRows(phase.movies)
                        }
                        val watchedSteps = activePhaseProgress?.watchedSteps.orEmpty()
                        val nextUpStep = activePhaseProgress?.nextUpStep
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (phase.subtitle.isNotBlank()) {
                                Surface(
                                    color = accent.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = phase.subtitle,
                                        color = accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                            }

                            rows.forEachIndexed { index, row ->
                                FlowchartRowView(
                                    row = row,
                                    watchedSteps = watchedSteps,
                                    nextUpStep = nextUpStep,
                                    connectorColor = connectorColor,
                                    cardBackground = cardBackground,
                                    cardBorderColor = cardBorderColor,
                                    reducedMotion = reducedMotion,
                                    onMovieClick = ::handleMovieTap
                                )

                                if (index < rows.lastIndex) {
                                    FlowchartConnectorStrip(
                                        from = row,
                                        to = rows[index + 1],
                                        lineColor = connectorColor,
                                        accentDotColor = accent,
                                        showMilestoneDot = index == 0
                                    )
                                }
                            }

                            if (!isResolvingGuide && activeCollection != null && activeCollection.totalItems <= 1) {
                                Spacer(modifier = Modifier.height(20.dp))
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        reloadTrigger++
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accent,
                                        contentColor = Color.White
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Retry",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            val hasNextPhase = activeCollection != null &&
                                currentPhaseIndex < activeCollection.phases.lastIndex
                            val nextLabel = phase.nextPhaseLabel
                            if (hasNextPhase && !nextLabel.isNullOrBlank()) {
                                val lastExitFraction = rows.lastOrNull()?.let(::exitAnchorFraction) ?: 0.50f
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(34.dp)
                                ) {
                                    val strokePx = 2.dp.toPx()
                                    val startX = size.width * lastExitFraction
                                    val cx = size.width / 2f
                                    val midY = size.height * 0.52f
                                    val path = Path().apply {
                                        moveTo(startX, 0f)
                                        if (kotlin.math.abs(startX - cx) < 2f) {
                                            lineTo(cx, size.height)
                                        } else {
                                            lineTo(startX, midY)
                                            lineTo(cx, midY)
                                            lineTo(cx, size.height)
                                        }
                                    }
                                    drawPath(
                                        path = path,
                                        color = connectorColor,
                                        style = Stroke(
                                            width = strokePx,
                                            cap = StrokeCap.Round,
                                            join = StrokeJoin.Round
                                        )
                                    )
                                }

                                val nextButtonInteraction = remember { MutableInteractionSource() }
                                val nextPressed by nextButtonInteraction.collectIsPressedAsState()
                                val nextScale by animateFloatAsState(
                                    targetValue = if (nextPressed && !reducedMotion) 0.96f else 1f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = if (nextPressed) Spring.StiffnessHigh else Spring.StiffnessMediumLow
                                    ),
                                    label = "nextPhaseButtonScale"
                                )

                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentPhaseIndex++
                                        scope.launch { scrollState.animateScrollTo(0) }
                                    },
                                    interactionSource = nextButtonInteraction,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accent,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                                    modifier = Modifier.scale(nextScale)
                                ) {
                                    Text(
                                        text = nextLabel,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(28.dp))
                        }
                    }
                }
            }

            val resolving = resolvingMovieTitle
            if (resolving != null) {
                Surface(
                    color = cardBackground,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, cardBorderColor),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 20.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Opening \"$resolving\"...",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private val WatchedGreen = Color(0xFF34C759)

@Composable
private fun WatchGuideProgressCard(
    watchedCount: Int,
    totalCount: Int,
    nextUpMovie: WatchGuideMovie?,
    cardBackground: Color,
    cardBorderColor: Color,
    accent: Color,
    reducedMotion: Boolean,
    onNextUpClick: (WatchGuideMovie) -> Unit
) {
    val targetFraction = if (totalCount > 0) (watchedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "watchGuideProgressBar"
    )

    Surface(
        color = cardBackground,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, cardBorderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$watchedCount of $totalCount watched",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${(targetFraction * 100).toInt()}%",
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (reducedMotion) targetFraction else animatedProgress },
                color = if (watchedCount >= totalCount && totalCount > 0) WatchedGreen else accent,
                trackColor = accent.copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
            )
            if (nextUpMovie != null) {
                Spacer(modifier = Modifier.height(10.dp))
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = if (isPressed && !reducedMotion) 0.98f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = if (isPressed) Spring.StiffnessHigh else Spring.StiffnessMediumLow
                    ),
                    label = "nextUpChipScale"
                )
                Surface(
                    color = accent.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .scale(scale)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onNextUpClick(nextUpMovie) }
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Next Up: ${nextUpMovie.title}",
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchGuideChecklistView(
    collection: WatchGuideCollection,
    progressByPhase: List<com.samyak.iptvminepro.model.PhaseWatchProgress>,
    cardBackground: Color,
    cardBorderColor: Color,
    accent: Color,
    reducedMotion: Boolean,
    onMovieClick: (WatchGuideMovie) -> Unit
) {
    val firstGlobalNext = remember(progressByPhase) {
        progressByPhase.indices.firstNotNullOfOrNull { pIdx ->
            progressByPhase[pIdx].nextUpStep?.let { step -> pIdx to step }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        var globalIndex = 0
        collection.phases.forEachIndexed { pIdx, phase ->
            val phaseProgress = progressByPhase.getOrNull(pIdx)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = accent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    val headerText = listOf(phase.title, phase.subtitle)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    Text(
                        text = headerText,
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                phase.movies.forEachIndexed { mIdx, movie ->
                    globalIndex++
                    val phaseStep = mIdx + 1
                    val isWatched = phaseProgress?.watchedSteps?.contains(phaseStep) == true
                    val isNext = firstGlobalNext?.first == pIdx && firstGlobalNext.second == phaseStep
                    val interactionSource = remember { MutableInteractionSource() }
                    val isPressed by interactionSource.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        targetValue = if (isPressed && !reducedMotion) 0.98f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = if (isPressed) Spring.StiffnessHigh else Spring.StiffnessMediumLow
                        ),
                        label = "checklistRowScale"
                    )

                    Surface(
                        color = cardBackground,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(if (isNext) 1.5.dp else 1.dp, if (isNext) accent else cardBorderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .scale(scale)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onMovieClick(movie) }
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$globalIndex",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Card(
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(0.5.dp, cardBorderColor),
                                colors = CardDefaults.cardColors(containerColor = cardBackground),
                                modifier = Modifier.size(width = 44.dp, height = 66.dp)
                            ) {
                                var imageFailed by remember(movie.posterUrl) { mutableStateOf(false) }
                                if (movie.posterUrl.isNotBlank() && !imageFailed) {
                                    PosterImage(
                                        url = movie.posterUrl,
                                        contentDescription = movie.title,
                                        onError = { imageFailed = true },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(accent.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Movie,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = movie.title,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (movie.year.isNotBlank()) {
                                        Text(
                                            text = movie.year,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 12.sp
                                        )
                                    }
                                    if (movie.isSeries) {
                                        Surface(
                                            color = accent.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(5.dp)
                                        ) {
                                            Text(
                                                text = "SERIES",
                                                color = accent,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            when {
                                isWatched -> {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(WatchedGreen),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = "Watched",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                isNext -> {
                                    Surface(
                                        color = accent,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "NEXT",
                                            color = Color.White,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun FlowchartRowView(
    row: FlowchartRow,
    watchedSteps: Set<Int>,
    nextUpStep: Int?,
    connectorColor: Color,
    cardBackground: Color,
    cardBorderColor: Color,
    reducedMotion: Boolean,
    onMovieClick: (WatchGuideMovie) -> Unit
) {
    when (row) {
        is FlowchartRow.Centered -> {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                FlowchartPosterNode(
                    step = row.step,
                    movie = row.movie,
                    isWatched = row.step in watchedSteps,
                    isNextUp = row.step == nextUpStep,
                    cardBackground = cardBackground,
                    cardBorderColor = cardBorderColor,
                    reducedMotion = reducedMotion,
                    onClick = { onMovieClick(row.movie) },
                    modifier = Modifier.width(116.dp)
                )
            }
        }

        is FlowchartRow.PairRow -> {
            Box(modifier = Modifier.fillMaxWidth()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp)
                        .align(Alignment.Center)
                        .padding(bottom = 24.dp)
                ) {
                    val cy = size.height / 2f
                    drawLine(
                        color = connectorColor,
                        start = Offset(size.width * 0.25f, cy),
                        end = Offset(size.width * 0.75f, cy),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        FlowchartPosterNode(
                            step = row.leftStep,
                            movie = row.left,
                            isWatched = row.leftStep in watchedSteps,
                            isNextUp = row.leftStep == nextUpStep,
                            cardBackground = cardBackground,
                            cardBorderColor = cardBorderColor,
                            reducedMotion = reducedMotion,
                            onClick = { onMovieClick(row.left) },
                            modifier = Modifier.width(116.dp)
                        )
                    }
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        FlowchartPosterNode(
                            step = row.rightStep,
                            movie = row.right,
                            isWatched = row.rightStep in watchedSteps,
                            isNextUp = row.rightStep == nextUpStep,
                            cardBackground = cardBackground,
                            cardBorderColor = cardBorderColor,
                            reducedMotion = reducedMotion,
                            onClick = { onMovieClick(row.right) },
                            modifier = Modifier.width(116.dp)
                        )
                    }
                }
            }
        }

        is FlowchartRow.TripleRow -> {
            Box(modifier = Modifier.fillMaxWidth()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp)
                        .align(Alignment.Center)
                        .padding(bottom = 24.dp)
                ) {
                    val cy = size.height / 2f
                    drawLine(
                        color = connectorColor,
                        start = Offset(size.width * 0.167f, cy),
                        end = Offset(size.width * 0.833f, cy),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    FlowchartPosterNode(
                        step = row.startStep,
                        movie = row.first,
                        isWatched = row.startStep in watchedSteps,
                        isNextUp = row.startStep == nextUpStep,
                        cardBackground = cardBackground,
                        cardBorderColor = cardBorderColor,
                        reducedMotion = reducedMotion,
                        onClick = { onMovieClick(row.first) },
                        modifier = Modifier.weight(1f)
                    )
                    FlowchartPosterNode(
                        step = row.startStep + 1,
                        movie = row.second,
                        isWatched = (row.startStep + 1) in watchedSteps,
                        isNextUp = (row.startStep + 1) == nextUpStep,
                        cardBackground = cardBackground,
                        cardBorderColor = cardBorderColor,
                        reducedMotion = reducedMotion,
                        onClick = { onMovieClick(row.second) },
                        modifier = Modifier.weight(1f)
                    )
                    FlowchartPosterNode(
                        step = row.startStep + 2,
                        movie = row.third,
                        isWatched = (row.startStep + 2) in watchedSteps,
                        isNextUp = (row.startStep + 2) == nextUpStep,
                        cardBackground = cardBackground,
                        cardBorderColor = cardBorderColor,
                        reducedMotion = reducedMotion,
                        onClick = { onMovieClick(row.third) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private fun exitAnchorFraction(row: FlowchartRow): Float = when (row) {
    is FlowchartRow.Centered -> 0.50f
    is FlowchartRow.PairRow -> if (row.rightToLeft) 0.25f else 0.75f
    is FlowchartRow.TripleRow -> 0.833f
}

private fun entryAnchorFraction(row: FlowchartRow): Float = when (row) {
    is FlowchartRow.Centered -> 0.50f
    is FlowchartRow.PairRow -> if (row.rightToLeft) 0.75f else 0.25f
    is FlowchartRow.TripleRow -> 0.167f
}

@Composable
private fun FlowchartConnectorStrip(
    from: FlowchartRow,
    to: FlowchartRow,
    lineColor: Color,
    accentDotColor: Color,
    showMilestoneDot: Boolean
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (showMilestoneDot) 46.dp else 36.dp)
    ) {
        val strokePx = 2.dp.toPx()
        val startX = size.width * exitAnchorFraction(from)
        val endX = size.width * entryAnchorFraction(to)
        val midY = size.height * 0.56f

        val path = Path().apply {
            moveTo(startX, 0f)
            if (kotlin.math.abs(startX - endX) < 2f) {
                lineTo(endX, size.height)
            } else {
                lineTo(startX, midY)
                lineTo(endX, midY)
                lineTo(endX, size.height)
            }
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(
                width = strokePx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        if (showMilestoneDot) {
            val dotCenter = Offset(startX, size.height * 0.28f)
            drawCircle(
                color = accentDotColor.copy(alpha = 0.22f),
                radius = 9.dp.toPx(),
                center = dotCenter
            )
            drawCircle(
                color = accentDotColor,
                radius = 5.dp.toPx(),
                center = dotCenter
            )
        }
    }
}

@Composable
private fun FlowchartPosterNode(
    step: Int,
    movie: WatchGuideMovie,
    isWatched: Boolean,
    isNextUp: Boolean,
    cardBackground: Color,
    cardBorderColor: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = if (isPressed) Spring.StiffnessHigh else Spring.StiffnessMediumLow
        ),
        label = "flowchartPosterScale"
    )
    val accent = MaterialTheme.colorScheme.primary

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Card(
            shape = RoundedCornerShape(12.dp),
            border = if (isNextUp) BorderStroke(2.dp, accent) else BorderStroke(1.dp, cardBorderColor),
            colors = CardDefaults.cardColors(containerColor = cardBackground),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                var imageFailed by remember(movie.posterUrl) { mutableStateOf(false) }
                if (movie.posterUrl.isNotBlank() && !imageFailed) {
                    PosterImage(
                        url = movie.posterUrl,
                        contentDescription = movie.title,
                        onError = { imageFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Movie,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$step",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (movie.isSeries) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "SERIES",
                            color = accent,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.3.sp
                        )
                    }
                }

                if (isWatched) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(WatchedGreen),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Watched",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                } else if (isNextUp) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(accent)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "NEXT",
                            color = Color.White,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.4.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = movie.title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 14.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (movie.year.isNotBlank()) {
            Text(
                text = movie.year,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PosterImage(
    url: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    onError: () -> Unit = {}
) {
    val context = LocalContext.current
    val normalized = remember(url) { CategoryBannerUtils.normalizeImageUrl(url) ?: url }
    val referer = remember(normalized) { CategoryBannerUtils.extractReferer(normalized) }
    AsyncImage(
        model = ImageRequest.Builder(context)
            .data(normalized)
            .apply {
                addHeader(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                )
                if (referer != null) {
                    addHeader("Referer", referer)
                }
            }
            .crossfade(true)
            .build(),
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        alignment = alignment,
        onError = { onError() },
        modifier = modifier
    )
}
