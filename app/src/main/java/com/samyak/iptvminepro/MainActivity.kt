package com.samyak.iptvminepro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.samyak.iptvminepro.provider.StartupTab
import com.samyak.iptvminepro.provider.StartupTabPreferenceManager
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.samyak.iptvminepro.ui.components.CommunityBannerHost
import com.samyak.iptvminepro.ui.screens.home.HomeScreen
import com.samyak.iptvminepro.ui.screens.common.PlayerScreen
import com.samyak.iptvminepro.ui.screens.tv.CategoryScreen
import com.samyak.iptvminepro.ui.screens.tv.CategoryDetailScreen
import com.samyak.iptvminepro.ui.screens.settings.AboutScreen
import com.samyak.iptvminepro.ui.screens.settings.BugReportScreen
import com.samyak.iptvminepro.ui.screens.settings.ContributorsScreen
import com.samyak.iptvminepro.ui.screens.settings.DeveloperProfileScreen
import com.samyak.iptvminepro.ui.screens.settings.ExtensionsScreen
import com.samyak.iptvminepro.ui.screens.settings.SupportScreen
import com.samyak.iptvminepro.ui.screens.settings.DonateScreen
import com.samyak.iptvminepro.ui.screens.settings.DnsSettingsScreen
import com.samyak.iptvminepro.ui.screens.settings.SpeedTestScreen
import com.samyak.iptvminepro.ui.screens.settings.DetailBackgroundSettingsScreen
import com.samyak.iptvminepro.ui.screens.settings.TmdbApiKeySettingsScreen
import com.samyak.iptvminepro.ui.screens.settings.BackupRestoreScreen
import com.samyak.iptvminepro.ui.screens.settings.GridLayoutSettingsScreen
import com.samyak.iptvminepro.ui.screens.settings.HelpScreen
import com.samyak.iptvminepro.ui.screens.settings.MoreSettingsScreen
import com.samyak.iptvminepro.ui.screens.settings.PrivateSpaceRecoveryScreen
import com.samyak.iptvminepro.ui.screens.settings.PrivateSpaceScreen
import com.samyak.iptvminepro.ui.screens.settings.ThemeSettingsScreen
import com.samyak.iptvminepro.ui.screens.movies.MovieDetailScreen
import com.samyak.iptvminepro.ui.screens.movies.PhotoPreviewScreen
import com.samyak.iptvminepro.ui.screens.movies.ActorDetailScreen
import com.samyak.iptvminepro.ui.screens.movies.CategoryMoviesScreen
import com.samyak.iptvminepro.ui.screens.movies.MovieSearchScreen
import com.samyak.iptvminepro.ui.screens.movies.WatchGuideFlowScreen
import com.samyak.iptvminepro.ui.screens.movies.WatchGuideSearchScreen
import com.samyak.iptvminepro.ui.screens.movies.MoviesScreen
import com.samyak.iptvminepro.ui.screens.settings.DownloadsScreen
import com.samyak.iptvminepro.ui.screens.settings.FavouritesScreen
import com.samyak.iptvminepro.ui.screens.settings.PlaylistScreen
import com.samyak.iptvminepro.ui.screens.settings.WatchHistoryScreen
import com.samyak.iptvminepro.ui.screens.settings.LegalDocumentScreen
import com.samyak.iptvminepro.ui.screens.settings.LegalScreen
import com.samyak.iptvminepro.ui.screens.settings.LicenseWebViewScreen
import com.samyak.iptvminepro.ui.screens.settings.OpenSourceLicensesScreen
import com.samyak.iptvminepro.ui.screens.common.NoInternetScreen
import androidx.navigation.navArgument
import androidx.navigation.NavType
import androidx.lifecycle.viewmodel.compose.viewModel
import com.samyak.iptvminepro.ui.screens.settings.SettingsScreen
import com.samyak.iptvminepro.ui.screens.provider.AddProviderScreen
import com.samyak.iptvminepro.ui.screens.provider.ProviderDetailScreen
import com.samyak.iptvminepro.ui.screens.provider.ProviderListScreen
import com.samyak.iptvminepro.ui.screens.provider.SetupExtensionsScreen
import com.samyak.iptvminepro.ui.theme.IPTVMineProTheme
import com.samyak.iptvminepro.ui.viewmodel.MoviesViewModel
import com.samyak.iptvminepro.ui.viewmodel.HomeViewModel
import com.samyak.iptvminepro.ui.viewmodel.MovieSearchViewModel

import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Info
import com.samyak.iptvminepro.ui.screens.tv.TelevisionScreen
import com.samyak.iptvminepro.ui.screens.provider.AddProviderHelpScreen
import android.content.Context
import androidx.compose.material3.MaterialTheme
import com.psoffritti.taptargetcompose.TapTargetCoordinator
import com.psoffritti.taptargetcompose.TapTargetStyle
import com.psoffritti.taptargetcompose.TextDefinition
import androidx.compose.runtime.livedata.observeAsState
import com.samyak.iptvminepro.model.ProviderType


class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {
            // Downloads work regardless; this only controls whether the progress
            // notification is visible in the status bar (required on Android 13+).
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.samyak.iptvminepro.download.DownloadManager.init(applicationContext)
        // Register the episode stream resolver so the player's "Next Episode" button
        // can resolve provider links to playable streams.
        com.samyak.player.StreamResolverHolder.resolver =
            com.samyak.iptvminepro.provider.VegaStreamResolver(applicationContext)
        requestNotificationPermissionIfNeeded()
        setContent {
            val context = androidx.compose.ui.platform.LocalContext.current
            val themeMode by com.samyak.iptvminepro.ui.theme.ThemePreferenceManager.observeThemeMode(context)
            val isBlackTheme by com.samyak.iptvminepro.ui.theme.ThemePreferenceManager.observeBlackTheme(context)
            IPTVMineProTheme(
                themeMode = themeMode,
                blackTheme = isBlackTheme
            ) {
                MainApp()
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

sealed class Screen(val route: String, val label: String, val icon: @Composable () -> Unit) {
    object Home : Screen("home", "Home", { Icon(painterResource(id = R.drawable.ic_home), contentDescription = null) })
    object Television : Screen("television", "Television", { Icon(Icons.Outlined.Tv, contentDescription = null) })
    object Movies : Screen("movies?category={category}", "Movies", { Icon(Icons.Outlined.Movie, contentDescription = null) })
    object Category : Screen("category", "Category", { Icon(painterResource(id = R.drawable.ic_category), contentDescription = null) })
    object Settings : Screen("settings", "Settings", { Icon(painterResource(id = R.drawable.ic_settings), contentDescription = null) })
    object Player : Screen("player", "Player", { }) // Used for navigation but not in bottom bar
    object AddProvider : Screen("add_provider", "Add Provider", { })
    object AddProviderHelp : Screen("add_provider_help", "Add Provider Sources", { })
    object ProviderList : Screen("provider_list", "Provider List", { })
    object ProviderDetail : Screen("provider_detail?url={url}", "Provider Details", { })
    object EditProvider : Screen("edit_provider?url={url}", "Update Provider", { })
    object VideoList : Screen("video_list", "My Videos", { })
    object CategoryDetail : Screen("category_detail/{categoryName}", "Category Detail", { })
    object About : Screen("about", "About App", { })
    object Contributors : Screen("contributors", "Contributors", { })
    object DeveloperProfile : Screen("developer_profile?login={login}&name={name}&avatarUrl={avatarUrl}&contributions={contributions}", "Developer", { })
    object Extensions : Screen("extensions", "Extensions", { })
    object SetupExtensions : Screen("setup_extensions", "Extensions", { })
    object MovieDetail : Screen("movie_detail?link={link}&providerUrl={providerUrl}&scraperValue={scraperValue}", "Movie Detail", { })
    object PhotoPreview : Screen("photo_preview?initialIndex={initialIndex}&title={title}&fallbackUrl={fallbackUrl}", "Photo Preview", { })
    object ActorDetail : Screen("actor_detail?name={name}&role={role}&imageUrl={imageUrl}", "Actor Detail", { })
    object CategoryMovies : Screen("category_movies?categoryName={categoryName}&categoryFilter={categoryFilter}&providerUrl={providerUrl}&scraperValue={scraperValue}", "Category Movies", { })
    object MovieSearch : Screen("movie_search", "Movie Search", { })
    object WatchGuide : Screen("watch_guide", "Watch Guide", { })
    object WatchGuideFlow : Screen(
        "watch_guide_flow?title={title}&imdbId={imdbId}&isSeries={isSeries}&link={link}&imageUrl={imageUrl}&providerUrl={providerUrl}&scraperValue={scraperValue}&guideId={guideId}",
        "Viewing Guide",
        { }
    )
    object Downloads : Screen("downloads", "Downloads", { })
    object PrivateSpace : Screen("private_space?unlocked={unlocked}", "Private Space", { })
    object PrivateSpaceRecovery : Screen("private_space_recovery", "Recover PIN", { })
    object BugReport : Screen("bug_report", "Report Bug", { })
    object WatchHistory : Screen("watch_history", "Watch History", { })
    object Playlist : Screen("playlist", "Playlist", { })
    object Favourites : Screen("favourites", "Favourites", { })
    object Legal : Screen("legal?docType={docType}", "Legal Information", { })
    object LegalMenu : Screen("legal_menu", "Legal", { })
    object OpenSourceLicenses : Screen("open_source_licenses", "Open Source Licenses", { })
    object LicenseWebView : Screen(
        "license_webview?title={title}&author={author}&licenseType={licenseType}&url={url}",
        "License",
        { }
    )
    object Support : Screen("support", "Support", { })
    object Donate : Screen("donate", "Donate", { })
    object DnsSettings : Screen("dns_settings", "DNS over HTTPS", { })
    object SpeedTest : Screen("speed_test", "Speed Test", { })
    object DetailBackgroundSettings : Screen("detail_background_settings", "Detail Background", { })
    object TmdbApiKeySettings : Screen("tmdb_api_key_settings", "TMDB API Key", { })
    object GridLayoutSettings : Screen("grid_layout_settings", "Cards Per Row", { })
    object BackupRestore : Screen("backup_restore", "Backup & Restore", { })
    object MoreSettings : Screen("more_settings", "More Settings", { })
    object Help : Screen("help", "Help", { })
    object ThemeSettings : Screen("theme_settings", "Theme Settings", { })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainApp() {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val context = androidx.compose.ui.platform.LocalContext.current
    val sharedPrefs = remember(context) { context.getSharedPreferences("app_settings", Context.MODE_PRIVATE) }
    var firstTimeHelp by remember { mutableStateOf(sharedPrefs.getBoolean("first_time_add_provider_help", true)) }
    val showHelpTapTarget = firstTimeHelp && currentRoute == Screen.AddProvider.route

    var tvSearchQuery by rememberSaveable { mutableStateOf("") }
    var isTvSearchActive by rememberSaveable { mutableStateOf(false) }
    val tvSearchFocusRequester = remember { FocusRequester() }
    val bottomBarSelectedFocusRequester = remember { FocusRequester() }
    var isBottomBarFocused by remember { mutableStateOf(false) }
    var isTopBarFocused by remember { mutableStateOf(false) }
    val inputModeManager = LocalInputModeManager.current

    val showBottomBar = currentRoute != null &&
        currentRoute != Screen.AddProvider.route &&
        currentRoute != Screen.AddProviderHelp.route &&
        currentRoute != Screen.ProviderList.route &&
        currentRoute != Screen.ProviderDetail.route &&
        currentRoute != Screen.EditProvider.route &&
        currentRoute != Screen.CategoryDetail.route &&
        currentRoute != Screen.MovieDetail.route &&
        currentRoute != Screen.PhotoPreview.route &&
        currentRoute != Screen.ActorDetail.route &&
        currentRoute != Screen.About.route &&
        currentRoute != Screen.Contributors.route &&
        currentRoute != Screen.DeveloperProfile.route &&
        currentRoute != Screen.Support.route &&
        currentRoute != Screen.Donate.route &&
        currentRoute != Screen.CategoryMovies.route &&
        currentRoute != Screen.Extensions.route &&
        currentRoute != Screen.SetupExtensions.route &&
        currentRoute != Screen.MovieSearch.route &&
        currentRoute != Screen.WatchGuide.route &&
        currentRoute != Screen.WatchGuideFlow.route &&
        currentRoute != Screen.Downloads.route &&
        currentRoute != Screen.PrivateSpace.route &&
        currentRoute != Screen.PrivateSpaceRecovery.route &&
        currentRoute != Screen.BugReport.route &&
        currentRoute != Screen.WatchHistory.route &&
        currentRoute != Screen.Playlist.route &&
        currentRoute != Screen.Favourites.route &&
        currentRoute != Screen.Legal.route &&
        currentRoute != Screen.LegalMenu.route &&
        currentRoute != Screen.OpenSourceLicenses.route &&
        currentRoute != Screen.LicenseWebView.route &&
        currentRoute != Screen.VideoList.route &&
        currentRoute != Screen.DnsSettings.route &&
        currentRoute != Screen.SpeedTest.route &&
        currentRoute != Screen.DetailBackgroundSettings.route &&
        currentRoute != Screen.TmdbApiKeySettings.route &&
        currentRoute != Screen.GridLayoutSettings.route &&
        currentRoute != Screen.BackupRestore.route &&
        currentRoute != Screen.MoreSettings.route &&
        currentRoute != Screen.Help.route &&
        currentRoute != Screen.ThemeSettings.route

    LaunchedEffect(currentRoute) {
        if (currentRoute != Screen.Television.route) {
            isTvSearchActive = false
            tvSearchQuery = ""
        }
    }

    LaunchedEffect(isTvSearchActive) {
        if (isTvSearchActive) {
            tvSearchFocusRequester.requestFocus()
        }
    }

    // Move remote/D-pad focus to the tab bar on Back so users aren't trapped inside long lists.
    BackHandler(
        enabled = showBottomBar &&
            !isBottomBarFocused &&
            inputModeManager.inputMode == InputMode.Keyboard &&
            !(isTvSearchActive && currentRoute == Screen.Television.route)
    ) {
        try {
            bottomBarSelectedFocusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    BackHandler(enabled = isTvSearchActive && currentRoute == Screen.Television.route) {
        isTvSearchActive = false
        tvSearchQuery = ""
    }

    // Hoist resource string so it isn't queried via LocalContext inside the click lambda
    val msgStillOffline = stringResource(id = R.string.msg_still_offline)

    var onWatchHistoryClearClick by remember { mutableStateOf<(() -> Unit)?>(null) }
    var onProviderDetailEditClick by remember { mutableStateOf<(() -> Unit)?>(null) }
    val repository = remember { com.samyak.iptvminepro.provider.ProviderRepository(context) }
    val initialProviders = remember { repository.getProviders() }
    val startupTab by StartupTabPreferenceManager.observeStartupTab(context)
    val channelsViewModel: com.samyak.iptvminepro.provider.ChannelsProvider = viewModel()
    val channels by channelsViewModel.channels.observeAsState(emptyList())
    val providers by channelsViewModel.providers.observeAsState(initialProviders)
    val isLoadingChannels by channelsViewModel.isLoading.observeAsState(false)

    LaunchedEffect(Unit) {
        channelsViewModel.loadIfNeeded()
    }

    val hasActiveIptvProvider = remember(providers) {
        providers.any { it.isActive && it.safeType == ProviderType.IPTV }
    }

    val hasTvChannels = remember(channels, providers, isLoadingChannels, hasActiveIptvProvider, startupTab) {
        StartupTabPreferenceManager.shouldShowTelevisionTab(
            hasActiveIptvProvider = hasActiveIptvProvider,
            hasLoadedChannels = channels.isNotEmpty(),
            isLoadingChannels = isLoadingChannels,
            hasCachedChannelCount = providers.any { it.isActive && it.safeType == ProviderType.IPTV && it.channelCount > 0 },
            startupTab = startupTab
        )
    }

    val items = remember(hasTvChannels) {
        buildList {
            add(Screen.Home)
            if (hasTvChannels) {
                add(Screen.Television)
            }
            add(Screen.Movies)
            add(Screen.Category)
            add(Screen.Settings)
        }
    }

    LaunchedEffect(hasTvChannels, currentRoute) {
        if (!hasTvChannels && currentRoute == Screen.Television.route) {
            navController.navigate(Screen.Home.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
            }
        }
    }

    // Activity-scoped: survives ALL navigation including back from MovieDetail
    val moviesViewModel: MoviesViewModel = viewModel()
    val homeViewModel: HomeViewModel = viewModel()
    val movieSearchViewModel: MovieSearchViewModel = viewModel()
    fun resolveStartRoute(providersList: List<com.samyak.iptvminepro.model.Provider> = repository.getProviders()): String {
        return StartupTabPreferenceManager.resolveMobileStartRoute(
            startupTab = StartupTabPreferenceManager.getStartupTab(context),
            hasAnyProvider = providersList.isNotEmpty(),
            hasActiveIptvProvider = providersList.any { it.isActive && it.safeType == ProviderType.IPTV },
            homeRoute = Screen.Home.route,
            televisionRoute = Screen.Television.route,
            moviesRoute = Screen.Movies.route,
            categoryRoute = Screen.Category.route,
            addProviderRoute = Screen.AddProvider.route
        )
    }
    val startDestination = remember { resolveStartRoute(initialProviders) }

    val isConnected by remember(context) {
        com.samyak.iptvminepro.utils.NetworkUtils.observeConnectivity(context)
    }.collectAsState(initial = com.samyak.iptvminepro.utils.NetworkUtils.isNetworkAvailable(context))

    if (!isConnected) {
        NoInternetScreen(
            onRetry = {
                if (!com.samyak.iptvminepro.utils.NetworkUtils.isNetworkAvailable(context)) {
                    android.widget.Toast.makeText(
                        context,
                        msgStillOffline,
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    } else {
        TapTargetCoordinator(
            showTapTargets = showHelpTapTarget,
            onComplete = {
                sharedPrefs.edit().putBoolean("first_time_add_provider_help", false).apply()
                firstTimeHelp = false
            }
        ) {
            val tapTargetScope = this
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .onPreviewKeyEvent { keyEvent ->
                        if (showBottomBar && keyEvent.type == KeyEventType.KeyDown) {
                            val shouldJumpToTabs = keyEvent.key == Key.Menu ||
                                (isTopBarFocused &&
                                    keyEvent.key == Key.DirectionUp &&
                                    !(currentRoute == Screen.Television.route && isTvSearchActive))
                            if (shouldJumpToTabs) {
                                try {
                                    bottomBarSelectedFocusRequester.requestFocus()
                                } catch (_: Exception) {}
                                true
                            } else {
                                false
                            }
                        } else {
                            false
                        }
                    },
                containerColor = Color.Transparent,
        bottomBar = {
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            if (showBottomBar) {
                val isBlackThemeActive = com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme.current
                val isDarkThemeActive = com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme.current
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            when {
                                isBlackThemeActive -> Color.Black
                                isDarkThemeActive -> Color(0xFF1C1C1E)
                                else -> Color.White
                            }
                        )
                ) {
                    // Thin top border/divider
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(
                                when {
                                    isBlackThemeActive -> Color(0xFF1E1E1E)
                                    isDarkThemeActive -> Color(0xFF2C2C2E)
                                    else -> Color(0xFFE5E7EB)
                                }
                            )
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .height(72.dp)
                            .focusGroup()
                            .onFocusChanged { isBottomBarFocused = it.hasFocus },
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val currentDestination = navBackStackEntry?.destination
                        val hasSelectedTab = items.any { item ->
                            currentDestination?.hierarchy?.any { it.route == item.route } == true
                        }
                        items.forEachIndexed { index, screen ->
                            val selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true
                            val isFocusAnchor = selected || (!hasSelectedTab && index == 0)
                            val interactionSource = remember { MutableInteractionSource() }
                            val isFocused by interactionSource.collectIsFocusedAsState()

                            val scale by animateFloatAsState(
                                targetValue = if (selected) 1f else 0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                ),
                                label = "SelectedIndicatorScale"
                            )
                            val focusScale by animateFloatAsState(
                                targetValue = if (isFocused) 1.12f else 1f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                ),
                                label = "TabFocusScale"
                            )

                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .scale(focusScale)
                                    .then(
                                        if (isFocusAnchor) Modifier.focusRequester(bottomBarSelectedFocusRequester)
                                        else Modifier
                                    )
                                    .focusProperties {
                                        if (index == 0) left = FocusRequester.Cancel
                                        if (index == items.lastIndex) right = FocusRequester.Cancel
                                        down = FocusRequester.Cancel
                                    }
                                    .clip(CircleShape)
                                    .then(
                                        if (isFocused) {
                                            Modifier
                                                .background(
                                                    if (selected) Color(0xFF26A69A)
                                                    else Color(0xFF26A69A).copy(alpha = 0.22f)
                                                )
                                                .border(
                                                    width = 2.dp,
                                                    color = if (selected) {
                                                        if (isBlackThemeActive || isDarkThemeActive) Color.White else Color(0xFF004D40)
                                                    } else {
                                                        Color(0xFF26A69A)
                                                    },
                                                    shape = CircleShape
                                                )
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .semantics {
                                        role = Role.Tab
                                        this.selected = selected
                                        contentDescription = screen.label
                                    }
                                    .clickable(
                                        interactionSource = interactionSource,
                                        indication = LocalIndication.current
                                    ) {
                                        if (!selected) {
                                            navController.navigate(screen.route) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (scale > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .scale(scale)
                                            .clip(CircleShape)
                                            .background(Color(0xFF26A69A))
                                    )
                                }

                                val iconTint = when {
                                    selected -> Color.White
                                    isFocused -> if (isBlackThemeActive || isDarkThemeActive) Color.White else Color(0xFF00695C)
                                    isBlackThemeActive || isDarkThemeActive -> Color(0xFFA5A5A5)
                                    else -> Color(0xFF6B7280)
                                }
                                CompositionLocalProvider(
                                    LocalContentColor provides iconTint
                                ) {
                                    val iconScale = if (selected) 1.05f else 1f
                                    Box(modifier = Modifier.scale(iconScale)) {
                                        screen.icon()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        topBar = {
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = navBackStackEntry?.destination?.route
            val categoryName = navBackStackEntry?.arguments?.getString("categoryName")
            
            if (currentRoute != null && 
                currentRoute != Screen.MovieDetail.route &&
                currentRoute != Screen.PhotoPreview.route &&
                currentRoute != Screen.ActorDetail.route &&
                currentRoute != Screen.CategoryMovies.route &&
                currentRoute != Screen.Extensions.route &&
                currentRoute != Screen.SetupExtensions.route &&
                currentRoute != Screen.MovieSearch.route &&
                currentRoute != Screen.WatchGuideFlow.route &&
                currentRoute != Screen.VideoList.route
            ) {
                Column {
                TopAppBar(
                    modifier = Modifier.onFocusChanged { isTopBarFocused = it.hasFocus },
                    title = {
                        if (currentRoute == Screen.Television.route && isTvSearchActive) {
                            TextField(
                                value = tvSearchQuery,
                                onValueChange = { tvSearchQuery = it },
                                placeholder = {
                                    Text(
                                        text = "Search TV Channels...",
                                        color = Color.White.copy(alpha = 0.7f),
                                        fontSize = 16.sp
                                    )
                                },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    disabledContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    cursorColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(tvSearchFocusRequester)
                            )
                        } else {
                            val title = when (currentRoute) {
                                Screen.Television.route -> "Television"
                                Screen.ProviderList.route -> "Manage Providers"
                                Screen.ProviderDetail.route -> "Provider Details"
                                Screen.EditProvider.route -> "Update Provider"
                                Screen.AddProvider.route -> "Add Provider"
                                Screen.AddProviderHelp.route -> "Add Provider Sources"
                                Screen.About.route -> "About App"
                                Screen.Contributors.route -> "Contributors"
                                Screen.DeveloperProfile.route -> {
                                    val devName = navBackStackEntry?.arguments?.getString("name").orEmpty()
                                    val devLogin = navBackStackEntry?.arguments?.getString("login").orEmpty()
                                    devName.ifBlank { devLogin.ifBlank { "Developer" } }
                                }
                                Screen.Support.route -> "Support"
                                Screen.Donate.route -> "Donate"
                                Screen.DnsSettings.route -> "DNS over HTTPS"
                                Screen.SpeedTest.route -> "Speed Test"
                                Screen.DetailBackgroundSettings.route -> "Detail Background"
                                Screen.TmdbApiKeySettings.route -> "TMDB API Key"
                                Screen.GridLayoutSettings.route -> "Cards Per Row"
                                Screen.BackupRestore.route -> "Backup & Restore"
                                Screen.WatchGuide.route -> "Watch Guide"
                                Screen.MoreSettings.route -> "More Settings"
                                Screen.Help.route -> "Help"
                                Screen.ThemeSettings.route -> "Theme Settings"
                                Screen.CategoryDetail.route -> categoryName ?: "Category"
                                Screen.Downloads.route -> "Downloads"
                                Screen.PrivateSpace.route -> "Private Space"
                                Screen.PrivateSpaceRecovery.route -> "Recover PIN"
                                Screen.BugReport.route -> "Report Bug"
                                Screen.WatchHistory.route -> "Watch History"
                                Screen.Playlist.route -> "Playlist"
                                Screen.Favourites.route -> "Favourites"
                                Screen.Category.route -> "Categories"
                                Screen.Legal.route -> {
                                    val docType = navBackStackEntry?.arguments?.getString("docType") ?: "privacy"
                                    when (docType) {
                                        "privacy" -> "Privacy Policy"
                                        "terms" -> "Terms & Conditions"
                                        "disclaimer" -> "Disclaimer"
                                        else -> "Legal Information"
                                    }
                                }
                                Screen.LegalMenu.route -> "Legal"
                                Screen.OpenSourceLicenses.route -> "Open Source Licenses"
                                Screen.LicenseWebView.route -> navBackStackEntry?.arguments?.getString("title").orEmpty().ifBlank { "License" }
                                else -> "IPTV Mine Pro"
                            }
                            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        }
                    },
                    navigationIcon = {
                        if (currentRoute == Screen.Television.route && isTvSearchActive) {
                            FilledIconButton(
                                onClick = { 
                                    isTvSearchActive = false
                                    tvSearchQuery = ""
                                },
                                modifier = Modifier
                                    .padding(start = 12.dp)
                                    .size(40.dp),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.2f),
                                    contentColor = Color.White
                                ),
                                shape = CircleShape
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Close Search",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else if (currentRoute == Screen.ProviderList.route ||
                            currentRoute == Screen.ProviderDetail.route ||
                            currentRoute == Screen.EditProvider.route ||
                            currentRoute == Screen.AddProvider.route ||
                            currentRoute == Screen.AddProviderHelp.route ||
                            currentRoute == Screen.CategoryDetail.route ||
                            currentRoute == Screen.About.route ||
                            currentRoute == Screen.Contributors.route ||
                            currentRoute == Screen.DeveloperProfile.route ||
                            currentRoute == Screen.Support.route ||
                            currentRoute == Screen.Donate.route ||
                            currentRoute == Screen.Downloads.route ||
                            currentRoute == Screen.PrivateSpace.route ||
                            currentRoute == Screen.PrivateSpaceRecovery.route ||
                            currentRoute == Screen.BugReport.route ||
                            currentRoute == Screen.WatchHistory.route ||
                            currentRoute == Screen.Playlist.route ||
                            currentRoute == Screen.Favourites.route ||
                            currentRoute == Screen.Legal.route ||
                            currentRoute == Screen.LegalMenu.route ||
                            currentRoute == Screen.OpenSourceLicenses.route ||
                            currentRoute == Screen.LicenseWebView.route ||
                            currentRoute == Screen.DnsSettings.route ||
                            currentRoute == Screen.SpeedTest.route ||
                            currentRoute == Screen.DetailBackgroundSettings.route ||
                            currentRoute == Screen.TmdbApiKeySettings.route ||
                            currentRoute == Screen.GridLayoutSettings.route ||
                            currentRoute == Screen.BackupRestore.route ||
                            currentRoute == Screen.WatchGuide.route ||
                            currentRoute == Screen.MoreSettings.route ||
                            currentRoute == Screen.Help.route ||
                            currentRoute == Screen.ThemeSettings.route
                        ) {
                            FilledIconButton(
                                onClick = { navController.popBackStack() },
                                modifier = Modifier
                                    .padding(start = 12.dp, end = 10.dp)
                                    .size(40.dp),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.2f),
                                    contentColor = Color.White
                                ),
                                shape = CircleShape
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    },
                    actions = {
                        if (currentRoute == Screen.WatchHistory.route) {
                            IconButton(onClick = { onWatchHistoryClearClick?.invoke() }) {
                                Icon(Icons.Default.Delete, contentDescription = "Clear All", tint = Color.White)
                            }
                        } else if (currentRoute == Screen.ProviderDetail.route) {
                            IconButton(onClick = { onProviderDetailEditClick?.invoke() }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit Provider", tint = Color.White)
                            }
                        } else if (currentRoute == Screen.AddProvider.route) {
                            IconButton(
                                onClick = { navController.navigate(Screen.AddProviderHelp.route) },
                                modifier = with(tapTargetScope) {
                                    Modifier.tapTarget(
                                        precedence = 0,
                                        title = TextDefinition(
                                            text = "Need Help adding providers?",
                                            textStyle = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        ),
                                        description = TextDefinition(
                                            text = "Tap here to see step-by-step instructions and copy default provider source links.",
                                            textStyle = MaterialTheme.typography.bodyMedium,
                                            color = Color.White.copy(alpha = 0.9f)
                                        ),
                                        tapTargetStyle = TapTargetStyle(
                                            backgroundColor = Color(0xFF26A69A),
                                            tapTargetHighlightColor = Color.White,
                                            backgroundAlpha = 0.95f
                                        )
                                    )
                                }
                            ) {
                                Icon(Icons.Outlined.Info, contentDescription = "Help", tint = Color.White)
                            }
                        } else if (currentRoute == Screen.Television.route) {
                            if (isTvSearchActive) {
                                if (tvSearchQuery.isNotEmpty()) {
                                    IconButton(onClick = { tvSearchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color.White)
                                    }
                                }
                            } else {
                                IconButton(onClick = { isTvSearchActive = true }) {
                                    Icon(painterResource(id = R.drawable.ic_search), contentDescription = "Search TV Channels", tint = Color.White)
                                }
                            }
                        } else if (currentRoute == Screen.DnsSettings.route) {
                            IconButton(onClick = { navController.navigate(Screen.SpeedTest.route) }) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_speed_test),
                                    contentDescription = "Speed Test",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        } else if (currentRoute == Screen.Settings.route) {
                            IconButton(onClick = {
                                try {
                                    context.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            android.net.Uri.parse("https://github.com/samyak2403/IPTVMine-Pro")
                                        )
                                    )
                                } catch (_: Exception) {
                                    android.widget.Toast.makeText(
                                        context,
                                        "No browser app found to open GitHub.",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_github),
                                    contentDescription = "GitHub",
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        } else if (currentRoute != Screen.ProviderList.route &&
                            currentRoute != Screen.ProviderDetail.route &&
                            currentRoute != Screen.EditProvider.route &&
                            currentRoute != Screen.AddProvider.route &&
                            currentRoute != Screen.AddProviderHelp.route &&
                            currentRoute != Screen.CategoryDetail.route &&
                            currentRoute != Screen.About.route &&
                            currentRoute != Screen.Contributors.route &&
                            currentRoute != Screen.DeveloperProfile.route &&
                            currentRoute != Screen.Support.route &&
                            currentRoute != Screen.Donate.route &&
                            currentRoute != Screen.Downloads.route &&
                            currentRoute != Screen.PrivateSpace.route &&
                            currentRoute != Screen.PrivateSpaceRecovery.route &&
                            currentRoute != Screen.BugReport.route &&
                            currentRoute != Screen.WatchHistory.route &&
                            currentRoute != Screen.Playlist.route &&
                            currentRoute != Screen.Favourites.route &&
                            currentRoute != Screen.Legal.route &&
                            currentRoute != Screen.LegalMenu.route &&
                            currentRoute != Screen.OpenSourceLicenses.route &&
                            currentRoute != Screen.LicenseWebView.route &&
                            currentRoute != Screen.DnsSettings.route &&
                            currentRoute != Screen.SpeedTest.route &&
                            currentRoute != Screen.DetailBackgroundSettings.route &&
                            currentRoute != Screen.TmdbApiKeySettings.route &&
                            currentRoute != Screen.GridLayoutSettings.route &&
                            currentRoute != Screen.BackupRestore.route &&
                            currentRoute != Screen.WatchGuide.route &&
                            currentRoute != Screen.MoreSettings.route &&
                            currentRoute != Screen.Help.route &&
                            currentRoute != Screen.ThemeSettings.route
                        ) {
                            IconButton(onClick = { 
                                navController.navigate(Screen.MovieSearch.route)
                            }) {
                                Icon(painterResource(id = R.drawable.ic_search), contentDescription = "Search", tint = Color.White)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = when {
                            com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme.current -> Color.Black
                            com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme.current -> Color(0xFF141416)
                            else -> Color(0xFF26A69A)
                        },
                        titleContentColor = Color.White,
                        actionIconContentColor = Color.White,
                        navigationIconContentColor = Color.White
                    )
                )
                if (showBottomBar) {
                    CommunityBannerHost()
                }
                }
            }
        },
    ) { innerPadding ->
        // Full-screen routes should draw behind the status bar (no top padding)
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route
        val isFullScreenRoute = currentRoute == Screen.MovieDetail.route ||
            currentRoute == Screen.PhotoPreview.route ||
            currentRoute == Screen.ActorDetail.route ||
            currentRoute == Screen.CategoryMovies.route ||
            currentRoute == Screen.Extensions.route ||
            currentRoute == Screen.SetupExtensions.route ||
            currentRoute == Screen.MovieSearch.route ||
            currentRoute == Screen.WatchGuideFlow.route ||
            currentRoute == Screen.VideoList.route

        NavHost(
            navController = navController,
            startDestination = startDestination,
            enterTransition = { fadeIn(animationSpec = tween(140, delayMillis = 60)) },
            exitTransition = { fadeOut(animationSpec = tween(60)) },
            popEnterTransition = { fadeIn(animationSpec = tween(140, delayMillis = 60)) },
            popExitTransition = { fadeOut(animationSpec = tween(60)) },
            modifier = (if (isFullScreenRoute) {
                // No top padding – content extends behind the transparent status bar
                // Full-screen routes are always full-width so start/end = 0
                Modifier.padding(bottom = innerPadding.calculateBottomPadding())
            } else {
                Modifier.padding(innerPadding)
            }).background(androidx.compose.material3.MaterialTheme.colorScheme.background)
        ) {
            composable(Screen.Home.route) {
                val context = androidx.compose.ui.platform.LocalContext.current
                HomeScreen(
                    viewModel = channelsViewModel,
                    homeViewModel = homeViewModel,
                    navController = navController,
                    onChannelClick = { channel ->
                        com.samyak.iptvminepro.provider.RecentChannelsRepository.launchChannelPlayer(
                            context,
                            channel,
                            currentProgram = channelsViewModel.getCurrentProgramTitle(channel.tvgId)
                        )
                    }
                ) 
            }
            composable(Screen.Television.route) {
                val context = androidx.compose.ui.platform.LocalContext.current
                TelevisionScreen(
                    viewModel = channelsViewModel,
                    searchQuery = tvSearchQuery,
                    onChannelClick = { channel ->
                        com.samyak.iptvminepro.provider.RecentChannelsRepository.launchChannelPlayer(
                            context,
                            channel,
                            currentProgram = channelsViewModel.getCurrentProgramTitle(channel.tvgId)
                        )
                    },
                    onAddProviderClick = { navController.navigate(Screen.AddProvider.route) }
                )
            }
            composable(
                route = Screen.Movies.route,
                arguments = listOf(navArgument("category") { 
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                })
            ) { backStackEntry ->
                val category = backStackEntry.arguments?.getString("category")
                MoviesScreen(
                    viewModel = moviesViewModel,
                    initialCategoryTitle = category,
                    onMovieClick = { post, scraper, provider ->
                        val encodedLink = android.net.Uri.encode(post.link)
                        val encodedProviderUrl = android.net.Uri.encode(provider.url)
                        val scraperValue = scraper.value
                        navController.navigate("movie_detail?link=$encodedLink&providerUrl=$encodedProviderUrl&scraperValue=$scraperValue")
                    }
                )
            }
            composable(Screen.Category.route) {
                CategoryScreen(
                    channelsViewModel = channelsViewModel,
                    moviesViewModel = moviesViewModel,
                    onTvCategoryClick = { category ->
                        val encodedCategory = android.net.Uri.encode(category)
                        navController.navigate("category_detail/$encodedCategory")
                    },
                    onMovieCategoryClick = { catalog, provider, scraper ->
                        val encodedTitle = android.net.Uri.encode(catalog.title)
                        val encodedFilter = android.net.Uri.encode(catalog.filter)
                        val encodedProviderUrl = android.net.Uri.encode(provider.url)
                        val scraperValue = scraper.value
                        navController.navigate("category_movies?categoryName=$encodedTitle&categoryFilter=$encodedFilter&providerUrl=$encodedProviderUrl&scraperValue=$scraperValue")
                    }
                )
            }
            composable(
                route = Screen.CategoryDetail.route,
                arguments = listOf(navArgument("categoryName") { type = NavType.StringType })
            ) { backStackEntry ->
                val categoryName = backStackEntry.arguments?.getString("categoryName") ?: ""
                CategoryDetailScreen(
                    viewModel = channelsViewModel,
                    categoryName = categoryName
                )
            }
            composable(Screen.Settings.route) { 
                SettingsScreen(
                    onNavigateToProviders = { navController.navigate(Screen.ProviderList.route) },
                    onNavigateToExtensions = { navController.navigate(Screen.Extensions.route) },
                    onNavigateToContributors = { navController.navigate(Screen.Contributors.route) },
                    onNavigateToDownloads = { navController.navigate(Screen.Downloads.route) },
                    onNavigateToWatchHistory = { navController.navigate(Screen.WatchHistory.route) },
                    onNavigateToPlaylist = { navController.navigate(Screen.Playlist.route) },
                    onNavigateToPrivateSpace = { navController.navigate("private_space?unlocked=false") },
                    onNavigateToWatchGuide = { navController.navigate(Screen.WatchGuide.route) },
                    onNavigateToLegal = { navController.navigate(Screen.LegalMenu.route) },
                    onNavigateToDonate = { navController.navigate(Screen.Donate.route) },
                    onNavigateToHelp = { navController.navigate(Screen.Help.route) },
                    onNavigateToMoreSettings = { navController.navigate(Screen.MoreSettings.route) },
                    onNavigateToThemeSettings = { navController.navigate(Screen.ThemeSettings.route) }
                ) 
            }
            composable(Screen.MoreSettings.route) {
                MoreSettingsScreen(
                    onNavigateToDetailBackgroundSettings = { navController.navigate(Screen.DetailBackgroundSettings.route) },
                    onNavigateToTmdbApiKeySettings = { navController.navigate(Screen.TmdbApiKeySettings.route) },
                    onNavigateToGridLayoutSettings = { navController.navigate(Screen.GridLayoutSettings.route) },
                    onNavigateToDnsSettings = { navController.navigate(Screen.DnsSettings.route) },
                    onNavigateToBackupRestore = { navController.navigate(Screen.BackupRestore.route) },
                    onNavigateToPrivateSpaceRecovery = { navController.navigate(Screen.PrivateSpaceRecovery.route) }
                )
            }
            composable(Screen.Help.route) {
                HelpScreen(
                    onNavigateToSupport = { navController.navigate(Screen.Support.route) },
                    onNavigateToAbout = { navController.navigate(Screen.About.route) },
                    onNavigateToBugReport = { navController.navigate(Screen.BugReport.route) }
                )
            }
            composable(Screen.LegalMenu.route) {
                LegalScreen(
                    onNavigateToLegal = { docType -> navController.navigate("legal?docType=$docType") },
                    onNavigateToOpenSourceLicenses = { navController.navigate(Screen.OpenSourceLicenses.route) }
                )
            }
            composable(Screen.OpenSourceLicenses.route) {
                OpenSourceLicensesScreen(
                    onLicenseClick = { title, author, licenseType, url ->
                        val encodedTitle = android.net.Uri.encode(title)
                        val encodedAuthor = android.net.Uri.encode(author)
                        val encodedLicenseType = android.net.Uri.encode(licenseType)
                        val encodedUrl = android.net.Uri.encode(url)
                        navController.navigate(
                            "license_webview?title=$encodedTitle&author=$encodedAuthor&licenseType=$encodedLicenseType&url=$encodedUrl"
                        )
                    }
                )
            }
            composable(
                route = Screen.LicenseWebView.route,
                arguments = listOf(
                    navArgument("title") {
                        type = NavType.StringType
                        defaultValue = "License"
                    },
                    navArgument("author") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("licenseType") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("url") {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { backStackEntry ->
                val title = backStackEntry.arguments?.getString("title").orEmpty()
                val author = backStackEntry.arguments?.getString("author").orEmpty()
                val licenseType = backStackEntry.arguments?.getString("licenseType").orEmpty()
                val url = backStackEntry.arguments?.getString("url").orEmpty()
                LicenseWebViewScreen(
                    title = title,
                    author = author,
                    licenseType = licenseType,
                    url = url
                )
            }
            composable(Screen.DnsSettings.route) {
                DnsSettingsScreen(
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Screen.SpeedTest.route) {
                SpeedTestScreen()
            }
            composable(Screen.DetailBackgroundSettings.route) {
                DetailBackgroundSettingsScreen()
            }
            composable(Screen.TmdbApiKeySettings.route) {
                TmdbApiKeySettingsScreen()
            }
            composable(Screen.GridLayoutSettings.route) {
                GridLayoutSettingsScreen()
            }
            composable(Screen.BackupRestore.route) {
                BackupRestoreScreen(
                    onBackupRestored = {
                        channelsViewModel.refreshProviders()
                        moviesViewModel.refreshProvidersAndInit()
                    }
                )
            }
            composable(Screen.WatchGuide.route) {
                WatchGuideSearchScreen(
                    viewModel = movieSearchViewModel,
                    onOpenWatchGuide = { movie ->
                        val encodedTitle = android.net.Uri.encode(movie.title)
                        val encodedImdbId = android.net.Uri.encode(movie.imdbId)
                        val encodedLink = android.net.Uri.encode(movie.postLink)
                        val encodedImage = android.net.Uri.encode(movie.posterUrl)
                        val encodedProvider = android.net.Uri.encode(movie.providerUrl)
                        val encodedScraper = android.net.Uri.encode(movie.scraperValue)
                        val encodedGuideId = android.net.Uri.encode(movie.guideId)
                        navController.navigate(
                            "watch_guide_flow?title=$encodedTitle&imdbId=$encodedImdbId&isSeries=${movie.isSeries}&link=$encodedLink&imageUrl=$encodedImage&providerUrl=$encodedProvider&scraperValue=$encodedScraper&guideId=$encodedGuideId"
                        )
                    }
                )
            }
            composable(
                route = Screen.WatchGuideFlow.route,
                arguments = listOf(
                    navArgument("title") { type = NavType.StringType; defaultValue = "" },
                    navArgument("imdbId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("isSeries") { type = NavType.BoolType; defaultValue = false },
                    navArgument("link") { type = NavType.StringType; defaultValue = "" },
                    navArgument("imageUrl") { type = NavType.StringType; defaultValue = "" },
                    navArgument("providerUrl") { type = NavType.StringType; defaultValue = "" },
                    navArgument("scraperValue") { type = NavType.StringType; defaultValue = "" },
                    navArgument("guideId") { type = NavType.StringType; defaultValue = "" }
                )
            ) { backStackEntry ->
                val args = backStackEntry.arguments
                WatchGuideFlowScreen(
                    seedTitle = args?.getString("title").orEmpty(),
                    seedImdbId = args?.getString("imdbId").orEmpty(),
                    seedIsSeries = args?.getBoolean("isSeries") ?: false,
                    seedLink = args?.getString("link").orEmpty(),
                    seedImageUrl = args?.getString("imageUrl").orEmpty(),
                    seedProviderUrl = args?.getString("providerUrl").orEmpty(),
                    seedScraperValue = args?.getString("scraperValue").orEmpty(),
                    guideId = args?.getString("guideId").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onOpenMovieDetail = { link, providerUrl, scraperValue ->
                        val encodedLink = android.net.Uri.encode(link)
                        val encodedProviderUrl = android.net.Uri.encode(providerUrl)
                        val encodedScraper = android.net.Uri.encode(scraperValue)
                        navController.navigate(
                            "movie_detail?link=$encodedLink&providerUrl=$encodedProviderUrl&scraperValue=$encodedScraper"
                        )
                    }
                )
            }
            composable(Screen.ThemeSettings.route) {
                ThemeSettingsScreen()
            }
            composable(Screen.Support.route) {
                SupportScreen(
                    onNavigateToBugReport = { navController.navigate(Screen.BugReport.route) }
                )
            }
            composable(Screen.Donate.route) {
                DonateScreen()
            }
            composable(Screen.Downloads.route) {
                DownloadsScreen(
                    navController = navController
                )
            }
            composable(
                route = Screen.PrivateSpace.route,
                arguments = listOf(navArgument("unlocked") {
                    type = NavType.BoolType
                    defaultValue = false
                })
            ) { backStackEntry ->
                val startUnlocked = backStackEntry.arguments?.getBoolean("unlocked") ?: false
                PrivateSpaceScreen(
                    navController = navController,
                    onNavigateToRecovery = { navController.navigate(Screen.PrivateSpaceRecovery.route) },
                    startUnlocked = startUnlocked
                )
            }
            composable(Screen.PrivateSpaceRecovery.route) {
                PrivateSpaceRecoveryScreen(
                    onNavigateToPrivateSpaceUnlocked = {
                        navController.navigate("private_space?unlocked=true") {
                            popUpTo(Screen.PrivateSpaceRecovery.route) { inclusive = true }
                        }
                    }
                )
            }
            composable(
                route = Screen.MovieDetail.route,
                arguments = listOf(
                    navArgument("link") { type = NavType.StringType },
                    navArgument("providerUrl") { type = NavType.StringType },
                    navArgument("scraperValue") { type = NavType.StringType }
                )
            ) { backStackEntry ->
                val link = backStackEntry.arguments?.getString("link") ?: ""
                val providerUrl = backStackEntry.arguments?.getString("providerUrl") ?: ""
                val scraperValue = backStackEntry.arguments?.getString("scraperValue") ?: ""
                MovieDetailScreen(
                    link = link,
                    providerUrl = providerUrl,
                    scraperValue = scraperValue,
                    navController = navController
                )
            }
            composable(
                route = Screen.PhotoPreview.route,
                arguments = listOf(
                    navArgument("initialIndex") { type = NavType.IntType; defaultValue = 0 },
                    navArgument("title") { type = NavType.StringType; defaultValue = "" },
                    navArgument("fallbackUrl") { type = NavType.StringType; defaultValue = "" }
                )
            ) { backStackEntry ->
                val initialIndex = backStackEntry.arguments?.getInt("initialIndex") ?: 0
                val title = backStackEntry.arguments?.getString("title") ?: ""
                val fallbackUrl = backStackEntry.arguments?.getString("fallbackUrl") ?: ""
                val photos = remember(backStackEntry) {
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.get<ArrayList<String>>("photo_preview_urls")
                        ?.takeIf { it.isNotEmpty() }
                        ?: listOfNotNull(fallbackUrl.takeIf { it.isNotBlank() })
                }
                PhotoPreviewScreen(
                    photos = photos,
                    initialIndex = initialIndex,
                    title = title,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Screen.ActorDetail.route,
                arguments = listOf(
                    navArgument("name") { type = NavType.StringType; defaultValue = "" },
                    navArgument("role") { type = NavType.StringType; defaultValue = "" },
                    navArgument("imageUrl") { type = NavType.StringType; defaultValue = "" }
                )
            ) { backStackEntry ->
                val name = backStackEntry.arguments?.getString("name") ?: ""
                val role = backStackEntry.arguments?.getString("role") ?: ""
                val imageUrl = backStackEntry.arguments?.getString("imageUrl") ?: ""
                ActorDetailScreen(
                    name = name,
                    role = role,
                    imageUrl = imageUrl,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Screen.CategoryMovies.route,
                arguments = listOf(
                    navArgument("categoryName") { type = NavType.StringType },
                    navArgument("categoryFilter") { type = NavType.StringType },
                    navArgument("providerUrl") { type = NavType.StringType },
                    navArgument("scraperValue") { type = NavType.StringType }
                )
            ) { backStackEntry ->
                val categoryName = backStackEntry.arguments?.getString("categoryName") ?: ""
                val categoryFilter = backStackEntry.arguments?.getString("categoryFilter") ?: ""
                val providerUrl = backStackEntry.arguments?.getString("providerUrl") ?: ""
                val scraperValue = backStackEntry.arguments?.getString("scraperValue") ?: ""
                CategoryMoviesScreen(
                    categoryName = categoryName,
                    categoryFilter = categoryFilter,
                    providerUrl = providerUrl,
                    scraperValue = scraperValue,
                    navController = navController,
                    onMovieClick = { post ->
                        val encodedLink = android.net.Uri.encode(post.link)
                        val encodedProviderUrl = android.net.Uri.encode(providerUrl)
                        navController.navigate("movie_detail?link=$encodedLink&providerUrl=$encodedProviderUrl&scraperValue=$scraperValue")
                    }
                )
            }
            composable(Screen.About.route) { AboutScreen() }
            composable(Screen.Contributors.route) {
                ContributorsScreen(
                    onDeveloperClick = { contributor ->
                        val encodedLogin = android.net.Uri.encode(contributor.login)
                        val encodedName = android.net.Uri.encode(contributor.displayName)
                        val encodedAvatar = android.net.Uri.encode(contributor.avatarUrl)
                        navController.navigate(
                            "developer_profile?login=$encodedLogin&name=$encodedName&avatarUrl=$encodedAvatar&contributions=${contributor.contributions}"
                        )
                    }
                )
            }
            composable(
                route = Screen.DeveloperProfile.route,
                arguments = listOf(
                    navArgument("login") { type = NavType.StringType; defaultValue = "" },
                    navArgument("name") { type = NavType.StringType; defaultValue = "" },
                    navArgument("avatarUrl") { type = NavType.StringType; defaultValue = "" },
                    navArgument("contributions") { type = NavType.IntType; defaultValue = 0 }
                )
            ) { backStackEntry ->
                val login = backStackEntry.arguments?.getString("login").orEmpty()
                val name = backStackEntry.arguments?.getString("name").orEmpty()
                val avatarUrl = backStackEntry.arguments?.getString("avatarUrl").orEmpty()
                val contributions = backStackEntry.arguments?.getInt("contributions") ?: 0
                DeveloperProfileScreen(
                    login = login,
                    initialName = name,
                    initialAvatarUrl = avatarUrl,
                    initialContributions = contributions
                )
            }
            composable(Screen.BugReport.route) { BugReportScreen() }
            composable(Screen.WatchHistory.route) {
                WatchHistoryScreen(
                    navController = navController,
                    onClearClickRegistered = { onWatchHistoryClearClick = it }
                )
            }
            composable(Screen.Playlist.route) {
                PlaylistScreen(
                    onNavigateToFavourites = { navController.navigate(Screen.Favourites.route) }
                )
            }
            composable(Screen.Favourites.route) {
                FavouritesScreen(navController = navController)
            }
            composable(
                route = Screen.Legal.route,
                arguments = listOf(
                    navArgument("docType") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = "privacy"
                    }
                )
            ) { backStackEntry ->
                val docType = backStackEntry.arguments?.getString("docType") ?: "privacy"
                LegalDocumentScreen(docType = docType)
            }
            composable(Screen.MovieSearch.route) {
                MovieSearchScreen(
                    navController = navController,
                    viewModel = movieSearchViewModel,
                    onMovieClick = { post, scraper, provider ->
                        val encodedLink = android.net.Uri.encode(post.link)
                        val encodedProviderUrl = android.net.Uri.encode(provider.url)
                        val scraperValue = scraper.value
                        navController.navigate("movie_detail?link=$encodedLink&providerUrl=$encodedProviderUrl&scraperValue=$scraperValue")
                    }
                )
            }
            composable(Screen.Extensions.route) {
                ExtensionsScreen(onNavigateBack = { navController.popBackStack() })
            }
            composable(Screen.SetupExtensions.route) {
                val navigateToStart: () -> Unit = {
                    navController.navigate(resolveStartRoute()) {
                        popUpTo(navController.graph.id) { inclusive = true }
                        launchSingleTop = true
                    }
                }
                BackHandler(enabled = navController.previousBackStackEntry == null) {
                    navigateToStart()
                }
                SetupExtensionsScreen(
                    onNavigateBack = {
                        if (navController.previousBackStackEntry != null) {
                            navController.popBackStack()
                        } else {
                            navigateToStart()
                        }
                    },
                    onContinue = navigateToStart,
                    onSkip = navigateToStart
                )
            }
            composable(Screen.Player.route) { PlayerScreen() }
            composable(Screen.ProviderList.route) {
                ProviderListScreen(
                    viewModel = channelsViewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onAddProvider = { navController.navigate(Screen.AddProvider.route) },
                    onProviderClick = { provider ->
                        val encodedUrl = android.net.Uri.encode(provider.url)
                        navController.navigate("provider_detail?url=$encodedUrl")
                    }
                )
            }
            composable(
                route = Screen.ProviderDetail.route,
                arguments = listOf(navArgument("url") { type = NavType.StringType; defaultValue = "" })
            ) { backStackEntry ->
                val initialUrl = backStackEntry.arguments?.getString("url").orEmpty()
                val updatedUrl by backStackEntry.savedStateHandle
                    .getStateFlow<String?>("updated_provider_url", null)
                    .collectAsState()
                val effectiveUrl = updatedUrl ?: initialUrl
                ProviderDetailScreen(
                    providerUrl = effectiveUrl,
                    viewModel = channelsViewModel,
                    onEditClick = { provider ->
                        val encodedUrl = android.net.Uri.encode(provider.url)
                        navController.navigate("edit_provider?url=$encodedUrl")
                    },
                    onEditCallbackRegistered = { onProviderDetailEditClick = it }
                )
            }
            composable(
                route = Screen.EditProvider.route,
                arguments = listOf(navArgument("url") { type = NavType.StringType; defaultValue = "" })
            ) { backStackEntry ->
                val editUrl = backStackEntry.arguments?.getString("url").orEmpty()
                AddProviderScreen(
                    onProviderAdded = { provider ->
                        channelsViewModel.refreshProviders()
                        channelsViewModel.fetchM3UFile(forceRefresh = true)
                        navController.previousBackStackEntry
                            ?.savedStateHandle
                            ?.set("updated_provider_url", provider.url)
                        navController.popBackStack()
                    },
                    onNavigateBack = { navController.popBackStack() },
                    editUrl = editUrl.takeIf { it.isNotBlank() }
                )
            }
            composable(Screen.VideoList.route) {
                com.samyak.iptvminepro.ui.screens.video.VideoListScreen(
                    viewModel = channelsViewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onAddProviderClick = { navController.navigate(Screen.AddProvider.route) }
                )
            }
            composable(Screen.AddProvider.route) {
                AddProviderScreen(
                    onProviderAdded = { provider ->
                        channelsViewModel.fetchM3UFile(forceRefresh = true)
                        if (provider.safeType == ProviderType.VEGA) {
                            navController.navigate(Screen.SetupExtensions.route) {
                                popUpTo(Screen.AddProvider.route) { inclusive = true }
                            }
                        } else if (navController.previousBackStackEntry == null) {
                            navController.navigate(resolveStartRoute()) {
                                popUpTo(Screen.AddProvider.route) { inclusive = true }
                            }
                        } else {
                            navController.popBackStack()
                        }
                    },
                    onNavigateBack = if (navController.previousBackStackEntry != null) {
                        { navController.popBackStack() }
                    } else null
                )
            }
            composable(Screen.AddProviderHelp.route) {
                AddProviderHelpScreen()
            }
        }
    }
    }
    }
}
