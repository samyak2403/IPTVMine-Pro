package com.samyak.iptvminepro.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.model.Provider
import com.samyak.iptvminepro.model.ProviderType
import com.samyak.iptvminepro.model.VegaProvider
import com.samyak.iptvminepro.provider.ExtensionRepository
import com.samyak.iptvminepro.provider.ProviderRepository
import com.samyak.iptvminepro.provider.VegaProviderRunner
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun ExtensionsScreen(
    onNavigateBack: () -> Unit
) {
    ExtensionsScaffold(onNavigateBack = onNavigateBack)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExtensionsScaffold(
    onNavigateBack: () -> Unit,
    topBarActions: @Composable RowScope.(installedCount: Int) -> Unit = {},
    bottomBar: @Composable (installedCount: Int) -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val providerRepository = remember { ProviderRepository(context) }
    val extensionRepository = remember { ExtensionRepository.getInstance(context) }
    val runner = remember { VegaProviderRunner(context) }
    DisposableEffect(Unit) { onDispose { runner.destroy() } }

    var isLoading by remember { mutableStateOf(true) }
    var allExtensions by remember { mutableStateOf<List<VegaProvider>>(emptyList()) }
    var hasAppliedInitialTab by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val tabs = listOf(stringResource(id = R.string.tab_installed), stringResource(id = R.string.tab_available))

    var vegaProviders by remember { mutableStateOf<List<Provider>>(emptyList()) }
    var selectedSource by remember { mutableStateOf<Provider?>(null) }
    var isDropdownExpanded by remember { mutableStateOf(false) }
    var reloadTrigger by remember { mutableIntStateOf(0) }

    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current

    // Collect reactive flow of installed extensions
    val installedExtensionsState by extensionRepository.installedExtensionsFlow.collectAsState()

    val installedExtensions = remember(allExtensions, installedExtensionsState) {
        allExtensions.filter { it.value in installedExtensionsState }
    }
    val installedCount = installedExtensions.size
    val availableExtensions = remember(allExtensions) {
        allExtensions.filter { !it.disabled }
    }

    val normalizedQuery = searchQuery.trim()
    val filteredInstalled = remember(installedExtensions, normalizedQuery) {
        if (normalizedQuery.isEmpty()) installedExtensions
        else installedExtensions.filter {
            it.display_name.contains(normalizedQuery, ignoreCase = true) ||
                it.type.contains(normalizedQuery, ignoreCase = true)
        }
    }
    val filteredAvailable = remember(availableExtensions, normalizedQuery) {
        if (normalizedQuery.isEmpty()) availableExtensions
        else availableExtensions.filter {
            it.display_name.contains(normalizedQuery, ignoreCase = true) ||
                it.type.contains(normalizedQuery, ignoreCase = true)
        }
    }

    // Load active VEGA sources (checked in Manage Providers) and preserve user's selected source
    LaunchedEffect(reloadTrigger) {
        val activeProviders = providerRepository.getProviders()
            .filter { it.isActive && it.safeType == ProviderType.VEGA }
        vegaProviders = activeProviders
        val currentUrl = selectedSource?.url
        val resolved = if (currentUrl != null) {
            activeProviders.firstOrNull { it.url == currentUrl }
                ?: providerRepository.getPreferredActiveVegaProvider(activeProviders)
        } else {
            providerRepository.getPreferredActiveVegaProvider(activeProviders)
        }
        selectedSource = resolved
        if (resolved != null && resolved.url != providerRepository.getSelectedVegaProviderUrl()) {
            providerRepository.setSelectedVegaProviderUrl(resolved.url)
        }
    }

    // Load extensions when source changes or user requests reload
    LaunchedEffect(selectedSource, reloadTrigger) {
        val source = selectedSource
        if (source != null) {
            isLoading = true
            val manifestList = mutableListOf<VegaProvider>()
            try {
                val manifest = runner.fetchManifest(source.url)
                manifestList.addAll(manifest)
            } catch (e: Exception) {
                android.util.Log.e("ExtensionsScreen", "Failed to fetch manifest", e)
            }
            val distinctManifest = manifestList.distinctBy { it.value }
            allExtensions = distinctManifest

            if (!hasAppliedInitialTab) {
                hasAppliedInitialTab = true
                val countInstalled = distinctManifest.count { it.value in installedExtensionsState }
                val countAvailable = distinctManifest.count { !it.disabled }
                if (countInstalled == 0 && countAvailable > 0) {
                    pagerState.scrollToPage(1)
                }
            }
            isLoading = false
        } else {
            allExtensions = emptyList()
            isLoading = false
        }
    }

    var lastHapticPage by remember { mutableIntStateOf(pagerState.currentPage) }
    LaunchedEffect(pagerState.currentPage) {
        if (lastHapticPage != pagerState.currentPage) {
            lastHapticPage = pagerState.currentPage
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val topBarBg = when {
        isBlackTheme -> Color.Black
        isDarkTheme -> Color(0xFF141416)
        else -> MaterialTheme.colorScheme.primary
    }
    val topBarContent = if (isBlackTheme || isDarkTheme) Color.White else MaterialTheme.colorScheme.onPrimary

    Scaffold(
        containerColor = when {
            isBlackTheme -> Color.Black
            isDarkTheme -> Color(0xFF0E0E10)
            else -> Color(0xFFF6F7F9)
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = if (isBlackTheme || isDarkTheme) Color(0xFF222228) else Color(0xFF1E293B),
                    contentColor = Color.White,
                    actionColor = MaterialTheme.colorScheme.primary
                )
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.title_extensions),
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.desc_back)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        reloadTrigger++
                    }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Extensions"
                        )
                    }
                    topBarActions(installedCount)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = topBarBg,
                    titleContentColor = topBarContent,
                    navigationIconContentColor = topBarContent,
                    actionIconContentColor = topBarContent
                )
            )
        },
        bottomBar = { bottomBar(installedCount) }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Provider Source Selector
            if (vegaProviders.isNotEmpty()) {
                val chevronRotation by animateFloatAsState(
                    targetValue = if (isDropdownExpanded) 180f else 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "sourceChevron"
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isDropdownExpanded = !isDropdownExpanded
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = when {
                            isBlackTheme -> Color(0xFF111114)
                            isDarkTheme -> Color(0xFF1A1A1F)
                            else -> Color.White
                        },
                        border = BorderStroke(
                            width = if (isDropdownExpanded) 1.25.dp else 0.75.dp,
                            color = when {
                                isDropdownExpanded -> MaterialTheme.colorScheme.primary
                                isBlackTheme -> Color.White.copy(alpha = 0.09f)
                                isDarkTheme -> Color.White.copy(alpha = 0.10f)
                                else -> Color(0xFFE2E8F0)
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Provider Source",
                                    style = MaterialTheme.typography.labelSmall,
                                    letterSpacing = 0.2.sp,
                                    color = if (isDropdownExpanded) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = selectedSource?.title ?: "Select Source",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = "Select Provider Source",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.rotate(chevronRotation)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = isDropdownExpanded,
                        enter = expandVertically(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) + fadeIn(),
                        exit = shrinkVertically(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) + fadeOut()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = when {
                                isBlackTheme -> Color(0xFF141418)
                                isDarkTheme -> Color(0xFF1E1E24)
                                else -> Color.White
                            },
                            shadowElevation = 6.dp,
                            border = BorderStroke(
                                0.75.dp,
                                if (isBlackTheme || isDarkTheme) Color.White.copy(alpha = 0.10f) else Color(0xFFE2E8F0)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                vegaProviders.forEachIndexed { index, provider ->
                                    val isSelected = selectedSource?.url == provider.url
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                selectedSource = provider
                                                providerRepository.setSelectedVegaProviderUrl(provider.url)
                                                isDropdownExpanded = false
                                            }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = provider.title,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = provider.url,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (isSelected) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    if (index < vegaProviders.lastIndex) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Apple-style Segmented Tab Switcher synced 1:1 with HorizontalPager
            AppleSegmentedControl(
                tabs = tabs,
                counts = listOf(installedExtensions.size, availableExtensions.size),
                selectedPage = pagerState.currentPage,
                pageFraction = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f),
                isBlackTheme = isBlackTheme,
                isDarkTheme = isDarkTheme,
                onSelectTab = { targetIndex ->
                    scope.launch {
                        pagerState.animateScrollToPage(
                            page = targetIndex,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )

            // Compact inline search filter pill when extensions are present
            if (!isLoading && allExtensions.isNotEmpty()) {
                ExtensionSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    totalCount = if (pagerState.currentPage == 0) installedExtensions.size else availableExtensions.size,
                    isBlackTheme = isBlackTheme,
                    isDarkTheme = isDarkTheme,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp)
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize()
                ) { pageIndex ->
                    val currentData = if (pageIndex == 0) filteredInstalled else filteredAvailable
                    val baseDataEmpty = if (pageIndex == 0) installedExtensions.isEmpty() else availableExtensions.isEmpty()

                    if (currentData.isEmpty()) {
                        ExtensionEmptyState(
                            isInstalledTab = pageIndex == 0,
                            hasNoProviders = vegaProviders.isEmpty(),
                            hasActiveSearch = normalizedQuery.isNotEmpty() && !baseDataEmpty,
                            searchQuery = normalizedQuery,
                            canRetry = allExtensions.isEmpty() && selectedSource != null,
                            onBrowseAvailable = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch {
                                    pagerState.animateScrollToPage(
                                        page = 1,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                                }
                            },
                            onClearSearch = { searchQuery = "" },
                            onRetry = { reloadTrigger++ }
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(currentData, key = { it.value }) { extension ->
                                val isItemInstalled = extension.value in installedExtensionsState
                                ExtensionItem(
                                    extension = extension,
                                    isInstalled = isItemInstalled,
                                    onAction = { install ->
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        extensionRepository.setExtensionInstalled(extension.value, install)
                                        scope.launch {
                                            snackbarHostState.currentSnackbarData?.dismiss()
                                            val result = snackbarHostState.showSnackbar(
                                                message = if (install) {
                                                    "Installed ${extension.display_name}"
                                                } else {
                                                    "Removed ${extension.display_name}"
                                                },
                                                actionLabel = "Undo",
                                                duration = SnackbarDuration.Short
                                            )
                                            if (result == SnackbarResult.ActionPerformed) {
                                                extensionRepository.setExtensionInstalled(extension.value, !install)
                                            }
                                        }
                                    },
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                        placementSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        ),
                                        fadeOutSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppleSegmentedControl(
    tabs: List<String>,
    counts: List<Int>,
    selectedPage: Int,
    pageFraction: Float,
    isBlackTheme: Boolean,
    isDarkTheme: Boolean,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val trackColor = when {
        isBlackTheme -> Color(0xFF141418)
        isDarkTheme -> Color(0xFF1A1A20)
        else -> Color(0xFFE6E8EC)
    }
    val trackBorder = when {
        isBlackTheme -> BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f))
        isDarkTheme -> BorderStroke(0.75.dp, Color.White.copy(alpha = 0.09f))
        else -> null
    }
    val thumbColor = when {
        isBlackTheme -> Color(0xFF24242B)
        isDarkTheme -> Color(0xFF2B2B33)
        else -> Color.White
    }
    val thumbBorder = when {
        isBlackTheme || isDarkTheme -> BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f))
        else -> null
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = trackColor,
        border = trackBorder,
        modifier = modifier.height(44.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
        ) {
            val segmentWidth = maxWidth / tabs.size.coerceAtLeast(1)

            // Sliding segmented thumb tracking horizontal pager offset 1:1
            Surface(
                shape = RoundedCornerShape(11.dp),
                color = thumbColor,
                border = thumbBorder,
                modifier = Modifier
                    .offset { IntOffset((segmentWidth.toPx() * pageFraction).roundToInt(), 0) }
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .then(
                        if (!isBlackTheme && !isDarkTheme) {
                            Modifier.shadow(2.dp, RoundedCornerShape(11.dp))
                        } else {
                            Modifier
                        }
                    )
            ) {}

            Row(modifier = Modifier.fillMaxSize()) {
                tabs.forEachIndexed { index, title ->
                    val activeAmount = (1f - kotlin.math.abs(pageFraction - index)).coerceIn(0f, 1f)
                    val interactionSource = remember { MutableInteractionSource() }
                    val isPressed by interactionSource.collectIsPressedAsState()
                    val pressScale by animateFloatAsState(
                        targetValue = if (isPressed) 0.96f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessHigh
                        ),
                        label = "segmentPress$index"
                    )

                    val activeText = if (isBlackTheme || isDarkTheme) Color.White else Color(0xFF0F172A)
                    val inactiveText = if (isBlackTheme || isDarkTheme) Color(0xFF8E8E98) else Color(0xFF64748B)
                    val labelColor = lerp(inactiveText, activeText, activeAmount)

                    val badgeBg by animateColorAsState(
                        targetValue = if (selectedPage == index) {
                            MaterialTheme.colorScheme.primary.copy(alpha = if (isBlackTheme || isDarkTheme) 0.22f else 0.14f)
                        } else {
                            if (isBlackTheme || isDarkTheme) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)
                        },
                        label = "badgeBg$index"
                    )
                    val badgeTextColor by animateColorAsState(
                        targetValue = if (selectedPage == index) MaterialTheme.colorScheme.primary else inactiveText,
                        label = "badgeText$index"
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(11.dp))
                            .graphicsLayer {
                                scaleX = pressScale
                                scaleY = pressScale
                            }
                            .semantics {
                                role = Role.Tab
                                selected = selectedPage == index
                            }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onSelectTab(index) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = title,
                                fontSize = 13.5.sp,
                                fontWeight = if (activeAmount > 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                                letterSpacing = (-0.1).sp,
                                color = labelColor,
                                maxLines = 1
                            )
                            val count = counts.getOrElse(index) { 0 }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = badgeBg
                            ) {
                                Text(
                                    text = count.toString(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFeatureSettings = "tnum",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp
                                    ),
                                    color = badgeTextColor,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtensionSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    totalCount: Int,
    isBlackTheme: Boolean,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val containerColor = when {
        isBlackTheme -> Color(0xFF111114)
        isDarkTheme -> Color(0xFF1A1A1F)
        else -> Color.White
    }
    val borderColor = when {
        isBlackTheme -> Color.White.copy(alpha = 0.08f)
        isDarkTheme -> Color.White.copy(alpha = 0.09f)
        else -> Color(0xFFE2E8F0)
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(0.75.dp, borderColor),
        modifier = modifier.height(40.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = if (totalCount > 0) "Search $totalCount extensions" else "Search extensions",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
                        .clickable { onQueryChange("") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ExtensionEmptyState(
    isInstalledTab: Boolean,
    hasNoProviders: Boolean,
    hasActiveSearch: Boolean,
    searchQuery: String,
    canRetry: Boolean,
    onBrowseAvailable: () -> Unit,
    onClearSearch: () -> Unit,
    onRetry: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (hasActiveSearch) Icons.Default.Search else Icons.Outlined.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = when {
                    hasNoProviders -> "No Vega Sources Added"
                    hasActiveSearch -> "No Results for \"$searchQuery\""
                    isInstalledTab -> "No Extensions Installed"
                    else -> "No Extensions Available"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = when {
                    hasNoProviders -> "Add an active Vega repository source in Manage Providers first."
                    hasActiveSearch -> "Try another extension name or clear your filter."
                    isInstalledTab -> "Install providers from Available to start streaming."
                    else -> "Try refreshing or picking a different provider source."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            when {
                hasActiveSearch -> {
                    FilledTonalButton(
                        onClick = onClearSearch,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text("Clear Search", fontWeight = FontWeight.SemiBold)
                    }
                }
                canRetry -> {
                    FilledTonalButton(
                        onClick = onRetry,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text("Retry Loading", fontWeight = FontWeight.SemiBold)
                    }
                }
                isInstalledTab && !hasNoProviders -> {
                    FilledTonalButton(
                        onClick = onBrowseAvailable,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text("Browse Available", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun ExtensionItem(
    extension: VegaProvider,
    isInstalled: Boolean,
    onAction: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val actionInteraction = remember { MutableInteractionSource() }
    val isActionPressed by actionInteraction.collectIsPressedAsState()
    val actionScale by animateFloatAsState(
        targetValue = if (isActionPressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "actionScale"
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                isBlackTheme -> Color(0xFF111114)
                isDarkTheme -> MaterialTheme.colorScheme.surface
                else -> Color.White
            }
        ),
        border = when {
            isBlackTheme -> BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f))
            isDarkTheme -> BorderStroke(0.75.dp, Color.White.copy(alpha = 0.09f))
            else -> BorderStroke(0.75.dp, Color(0xFFE2E8F0))
        },
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (isBlackTheme || isDarkTheme) 0.dp else 1.5.dp
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Extension Logo
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = when {
                    isBlackTheme -> Color(0xFF1B1B20)
                    isDarkTheme -> MaterialTheme.colorScheme.surfaceVariant
                    else -> Color(0xFFF8FAFC)
                },
                border = BorderStroke(
                    0.75.dp,
                    when {
                        isBlackTheme -> Color.White.copy(alpha = 0.10f)
                        isDarkTheme -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        else -> Color(0xFFE2E8F0)
                    }
                ),
                modifier = Modifier.size(48.dp)
            ) {
                val iconUrl = remember(extension.icon) {
                    val raw = extension.icon.trim()
                    when {
                        raw.isBlank() -> ""
                        raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true) -> raw
                        raw.startsWith("//") -> "https:$raw"
                        else -> raw
                    }
                }

                if (iconUrl.isNotBlank()) {
                    SubcomposeAsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(iconUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = "${extension.display_name} logo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp)),
                        loading = {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        },
                        error = {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Extension,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Extension,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = extension.display_name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isInstalled) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = stringResource(id = R.string.tab_installed),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "v${extension.version} • ${extension.type}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (isInstalled) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.error.copy(alpha = if (isBlackTheme || isDarkTheme) 0.14f else 0.10f),
                    modifier = Modifier
                        .size(38.dp)
                        .graphicsLayer {
                            scaleX = actionScale
                            scaleY = actionScale
                        }
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = actionInteraction,
                            indication = null,
                            onClick = { onAction(false) }
                        )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = stringResource(id = R.string.btn_uninstall),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = if (isBlackTheme || isDarkTheme) 0.18f else 0.12f),
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = actionScale
                            scaleY = actionScale
                        }
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = actionInteraction,
                            indication = null,
                            onClick = { onAction(true) }
                        )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = stringResource(id = R.string.btn_install),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
