package com.samyak.iptvminepro.ui.screens.settings

import android.provider.Settings as AndroidSettings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.model.ProviderType
import com.samyak.iptvminepro.network.DnsMode
import com.samyak.iptvminepro.network.DnsPreferenceManager
import com.samyak.iptvminepro.provider.ProviderRepository
import com.samyak.iptvminepro.ui.theme.AppThemeMode
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.iptvminepro.ui.theme.ThemePreferenceManager
import com.samyak.television.data.StartupTab
import com.samyak.television.data.StartupTabPreferenceManager
import kotlinx.coroutines.launch

// Semantic accent colors for squircle icon badges
private val BadgeTeal = Color(0xFF26A69A)
private val BadgeBlue = Color(0xFF007AFF)
private val BadgeGreen = Color(0xFF34C759)
private val BadgeOrange = Color(0xFFFF9500)
private val BadgePurple = Color(0xFFAF52DE)
private val BadgeIndigo = Color(0xFF5856D6)
private val BadgeCyan = Color(0xFF32ADE6)
private val BadgePink = Color(0xFFFF2D55)
private val BadgeRed = Color(0xFFFF3B30)
private val BadgeSlate = Color(0xFF64748B)
private val BadgeGray = Color(0xFF8E8E93)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onNavigateToProviders: () -> Unit,
    onNavigateToExtensions: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onNavigateToContributors: () -> Unit,
    onNavigateToDownloads: () -> Unit,
    onNavigateToBugReport: () -> Unit,
    onNavigateToWatchHistory: () -> Unit,
    onNavigateToLegal: (String) -> Unit,
    onNavigateToSupport: () -> Unit,
    onNavigateToDonate: () -> Unit,
    onNavigateToDnsSettings: () -> Unit,
    onNavigateToDetailBackgroundSettings: () -> Unit,
    onNavigateToTmdbApiKeySettings: () -> Unit,
    onNavigateToGridLayoutSettings: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val isDarkSurface = isBlackTheme || isDarkTheme
    val reducedMotion = rememberReducedMotionEnabled()

    val providerRepo = remember { ProviderRepository(context) }
    val providers = providerRepo.getProviders()
    val activeProvidersCount = providers.count { it.isActive }
    val hasActiveVegaProvider = providers.any { it.isActive && it.safeType == ProviderType.VEGA }
    val currentDnsMode = DnsPreferenceManager.getMode(context)

    val appVersion = remember(context) {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    val screenBackground = when {
        isBlackTheme -> Color(0xFF000000)
        isDarkTheme -> Color(0xFF0F0F12)
        else -> Color(0xFFF2F2F7)
    }
    val cardBackground = when {
        isBlackTheme -> Color(0xFF141416)
        isDarkTheme -> Color(0xFF1C1C1E)
        else -> Color(0xFFFFFFFF)
    }
    val cardBorderColor = when {
        isBlackTheme -> Color(0xFF262629)
        isDarkTheme -> Color(0xFF2C2C2E)
        else -> Color(0xFFE5E5EA)
    }

    val themeMode by ThemePreferenceManager.observeThemeMode(context)
    val isBlackThemePref by ThemePreferenceManager.observeBlackTheme(context)
    val startupTab by StartupTabPreferenceManager.observeStartupTab(context)
    val detailBackgroundMode by DetailBackgroundPreferenceManager.observeMode(context)
    val customTmdbKey by TmdbApiKeyPreferenceManager.observeApiKey(context)
    val tvColumns by GridLayoutPreferenceManager.observeTvColumns(context)
    val movieColumns by GridLayoutPreferenceManager.observeMovieColumns(context)
    var showStartupTabSheet by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        SettingsHeader(
            activeProvidersCount = activeProvidersCount,
            dnsMode = currentDnsMode,
            isBlackTheme = isDarkSurface
        )

        Spacer(modifier = Modifier.height(18.dp))

        // 1. Content
        SettingsSection(title = stringResource(id = R.string.section_content)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_manage_providers),
                icon = Icons.AutoMirrored.Filled.List,
                iconTint = BadgeTeal,
                trailingText = if (activeProvidersCount > 0) "$activeProvidersCount active" else "None",
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToProviders
            )
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_downloads),
                icon = Icons.Filled.Download,
                iconTint = BadgeGreen,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToDownloads
            )
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_watch_history),
                icon = Icons.Filled.History,
                iconTint = BadgeOrange,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToWatchHistory
            )
            if (hasActiveVegaProvider) {
                SettingsNavigationCard(
                    title = stringResource(id = R.string.setting_extensions),
                    icon = Icons.Filled.Extension,
                    iconTint = BadgePurple,
                    cardBackground = cardBackground,
                    cardBorderColor = cardBorderColor,
                    isBlackTheme = isDarkSurface,
                    reducedMotion = reducedMotion,
                    onClick = onNavigateToExtensions
                )
            }
        }

        // 2. Appearance
        SettingsSection(title = stringResource(id = R.string.section_appearance)) {
            ThemeModeCard(
                title = stringResource(id = R.string.setting_theme_mode),
                subtitle = stringResource(id = R.string.desc_theme_mode),
                selectedMode = themeMode,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isDarkSurface = isDarkSurface,
                reducedMotion = reducedMotion,
                onSelectMode = { mode ->
                    ThemePreferenceManager.setThemeMode(context, mode)
                }
            )
            SettingsToggleCard(
                title = stringResource(id = R.string.setting_material_black_theme),
                subtitle = stringResource(id = R.string.desc_material_black_theme),
                icon = Icons.Filled.DarkMode,
                iconTint = BadgeIndigo,
                checked = isBlackThemePref,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                reducedMotion = reducedMotion,
                onCheckedChange = { checked ->
                    ThemePreferenceManager.setBlackTheme(context, checked)
                    if (checked && !isDarkTheme) {
                        ThemePreferenceManager.setThemeMode(context, AppThemeMode.DARK)
                    }
                }
            )
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_startup_tab),
                subtitle = stringResource(id = R.string.desc_startup_tab),
                icon = Icons.Filled.Tab,
                iconTint = BadgeCyan,
                trailingText = startupTab.label,
                statusDotColor = BadgeCyan,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = { showStartupTabSheet = true }
            )
        }

        // 3. Details & Trailer
        SettingsSection(title = stringResource(id = R.string.section_detail_screen)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_detail_background),
                subtitle = stringResource(id = R.string.desc_detail_background),
                icon = Icons.Filled.SmartDisplay,
                iconTint = BadgePink,
                trailingText = detailBackgroundMode.title,
                statusDotColor = BadgePink,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToDetailBackgroundSettings
            )
        }

        // 3b. Metadata
        SettingsSection(title = stringResource(id = R.string.section_metadata)) {
            val hasCustomKey = customTmdbKey.isNotBlank()
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_tmdb_api_key),
                subtitle = stringResource(id = R.string.desc_tmdb_api_key),
                icon = Icons.Filled.Key,
                iconTint = BadgeCyan,
                trailingText = if (hasCustomKey) "Custom" else "Default",
                statusDotColor = if (hasCustomKey) BadgeGreen else BadgeGray,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToTmdbApiKeySettings
            )
        }

        // 3c. Layout
        SettingsSection(title = stringResource(id = R.string.section_layout)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_grid_layout),
                subtitle = stringResource(id = R.string.desc_grid_layout),
                icon = Icons.Filled.GridView,
                iconTint = BadgeIndigo,
                trailingText = "TV $tvColumns • Movies $movieColumns",
                statusDotColor = BadgeIndigo,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToGridLayoutSettings
            )
        }

        // 4. Network
        SettingsSection(title = stringResource(id = R.string.section_network)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_dns_over_https),
                subtitle = stringResource(id = R.string.desc_dns_over_https),
                icon = Icons.Filled.VpnLock,
                iconTint = if (currentDnsMode == DnsMode.OFF) BadgeOrange else BadgeGreen,
                trailingText = currentDnsMode.title,
                statusDotColor = if (currentDnsMode == DnsMode.OFF) BadgeOrange else BadgeGreen,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToDnsSettings
            )
        }

        // 5. About Us
        SettingsSection(title = stringResource(id = R.string.section_about)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_about_app),
                icon = Icons.Filled.Info,
                iconTint = BadgeGray,
                trailingText = if (appVersion.isNotBlank()) "v$appVersion" else null,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToAbout
            )
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_report_bug),
                icon = Icons.Filled.BugReport,
                iconTint = BadgeRed,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToBugReport
            )
        }

        // 5b. Contributors
        SettingsSection(title = stringResource(id = R.string.section_contributors)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_contributors),
                subtitle = stringResource(id = R.string.desc_contributors),
                icon = Icons.Filled.Groups,
                iconTint = BadgeTeal,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToContributors
            )
        }

        // 6. Support & Community
        SettingsSection(title = stringResource(id = R.string.section_support)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_support),
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                iconTint = BadgeBlue,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToSupport
            )
        }

        // 7. Donate
        SettingsSection(title = stringResource(id = R.string.section_donate)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_donate),
                icon = Icons.Filled.Favorite,
                iconTint = BadgePink,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToDonate
            )
        }

        // 8. Legal
        SettingsSection(title = stringResource(id = R.string.section_legal)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_privacy_policy),
                icon = Icons.Filled.Security,
                iconTint = BadgeIndigo,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = { onNavigateToLegal("privacy") }
            )
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_terms_conditions),
                icon = Icons.Filled.Description,
                iconTint = BadgeSlate,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = { onNavigateToLegal("terms") }
            )
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_disclaimer),
                icon = Icons.Filled.Warning,
                iconTint = BadgeOrange,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = { onNavigateToLegal("disclaimer") }
            )
        }

        if (appVersion.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${stringResource(id = R.string.app_name)} • v$appVersion",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }

        Spacer(modifier = Modifier.height(28.dp))
    }

    if (showStartupTabSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showStartupTabSheet = false },
            sheetState = sheetState,
            containerColor = cardBackground,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            StartupTabSheetContent(
                selectedTab = startupTab,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isBlackTheme,
                isDarkTheme = isDarkTheme,
                reducedMotion = reducedMotion,
                onSelect = { tab ->
                    StartupTabPreferenceManager.setStartupTab(context, tab)
                    scope.launch {
                        sheetState.hide()
                        showStartupTabSheet = false
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsHeader(
    activeProvidersCount: Int,
    dnsMode: DnsMode,
    isBlackTheme: Boolean
) {
    val providerSummary = when (activeProvidersCount) {
        0 -> "No active providers"
        1 -> "1 active provider"
        else -> "$activeProvidersCount active providers"
    }
    val dnsSummary = if (dnsMode == DnsMode.OFF) "Standard DNS" else "DoH: ${dnsMode.title}"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
    ) {
        Text(
            text = "Settings",
            fontSize = 30.sp,
            lineHeight = 34.sp,
            letterSpacing = (-0.6).sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val pillBg = if (isBlackTheme) Color(0xFF1C1C1E) else Color(0xFFE5E5EA).copy(alpha = 0.7f)
            StatusPill(
                text = providerSummary,
                dotColor = if (activeProvidersCount > 0) BadgeTeal else BadgeGray,
                backgroundColor = pillBg
            )
            StatusPill(
                text = dnsSummary,
                dotColor = if (dnsMode == DnsMode.OFF) BadgeOrange else BadgeGreen,
                backgroundColor = pillBg
            )
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    dotColor: Color,
    backgroundColor: Color
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(100.dp))
            .background(backgroundColor)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title.uppercase(),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.6.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            modifier = Modifier
                .padding(start = 6.dp, bottom = 8.dp)
                .semantics { heading() }
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
        Spacer(modifier = Modifier.height(22.dp))
    }
}

@Composable
private fun SettingsItemCard(
    cardBackground: Color,
    cardBorderColor: Color,
    role: Role,
    reducedMotion: Boolean,
    stateDesc: String? = null,
    onClick: () -> Unit,
    content: @Composable RowScope.(isPressed: Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    val pressScale by animateFloatAsState(
        targetValue = when {
            reducedMotion -> 1f
            isPressed -> 0.985f
            isFocused -> 1.01f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "CardPressScale"
    )
    val highlightAlpha by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.06f
            isFocused -> 0.08f
            else -> 0f
        },
        animationSpec = tween(durationMillis = if (isPressed) 50 else 150),
        label = "CardHighlight"
    )

    val cardShape = RoundedCornerShape(14.dp)
    val borderColor = if (isFocused) MaterialTheme.colorScheme.primary else cardBorderColor
    val borderWidth = if (isFocused) 1.5.dp else 0.5.dp

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .scale(pressScale)
            .border(borderWidth, borderColor, cardShape),
        shape = cardShape,
        color = cardBackground,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = highlightAlpha))
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = role
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
                .then(
                    if (stateDesc != null) {
                        Modifier.semantics { stateDescription = stateDesc }
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            content(isPressed)
        }
    }
}

@Composable
private fun SettingsIconBadge(
    icon: ImageVector,
    tint: Color
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(tint),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ThemeModeCard(
    title: String,
    subtitle: String,
    selectedMode: AppThemeMode,
    cardBackground: Color,
    cardBorderColor: Color,
    isDarkSurface: Boolean,
    reducedMotion: Boolean,
    onSelectMode: (AppThemeMode) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val cardShape = RoundedCornerShape(14.dp)
    val modes = AppThemeMode.entries
    val selectedIndex = modes.indexOf(selectedMode).coerceAtLeast(0)
    val trackColor = if (isDarkSurface) Color(0xFF2C2C2E) else Color(0x1F767680)
    val thumbColor = if (isDarkSurface) Color(0xFF48484A) else Color.White

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(0.5.dp, cardBorderColor, cardShape),
        shape = cardShape,
        color = cardBackground,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SettingsIconBadge(icon = Icons.Filled.BrightnessMedium, tint = BadgeTeal)
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 15.5.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        fontSize = 12.5.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(trackColor)
                    .padding(2.dp)
            ) {
                val segmentWidth = maxWidth / modes.size
                val indicatorOffset by animateDpAsState(
                    targetValue = segmentWidth * selectedIndex,
                    animationSpec = if (reducedMotion) {
                        tween(durationMillis = 120)
                    } else {
                        spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    },
                    label = "themeModeIndicator"
                )

                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(segmentWidth)
                        .fillMaxHeight()
                        .shadow(
                            elevation = if (isDarkSurface) 0.dp else 2.dp,
                            shape = RoundedCornerShape(7.dp),
                            ambientColor = Color.Black.copy(alpha = 0.08f),
                            spotColor = Color.Black.copy(alpha = 0.12f)
                        )
                        .clip(RoundedCornerShape(7.dp))
                        .background(thumbColor)
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    modes.forEach { mode ->
                        val isSelected = mode == selectedMode
                        val interactionSource = remember { MutableInteractionSource() }
                        val isPressed by interactionSource.collectIsPressedAsState()
                        val pressScale by animateFloatAsState(
                            targetValue = if (!reducedMotion && isPressed) 0.96f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessHigh
                            ),
                            label = "themeModePress"
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .scale(pressScale)
                                .clip(RoundedCornerShape(7.dp))
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    role = Role.RadioButton
                                ) {
                                    if (!isSelected) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectMode(mode)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.label,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsNavigationCard(
    title: String,
    icon: ImageVector,
    iconTint: Color,
    cardBackground: Color,
    cardBorderColor: Color,
    isBlackTheme: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null,
    trailingText: String? = null,
    statusDotColor: Color? = null,
    reducedMotion: Boolean = false
) {
    val badgeText = if (!subtitle.isNullOrBlank() && !trailingText.isNullOrBlank()) trailingText else null
    val badgeBg = if (isBlackTheme) Color(0xFF222225) else Color(0xFFF2F2F7)

    SettingsItemCard(
        cardBackground = cardBackground,
        cardBorderColor = cardBorderColor,
        role = Role.Button,
        reducedMotion = reducedMotion,
        onClick = onClick
    ) {
        SettingsIconBadge(icon = icon, tint = iconTint)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.5.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (badgeText != null) {
                Spacer(modifier = Modifier.height(8.dp))
                StatusPill(
                    text = badgeText,
                    dotColor = statusDotColor ?: iconTint,
                    backgroundColor = badgeBg
                )
            }
        }
        if (badgeText == null && !trailingText.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (statusDotColor != null) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = trailingText,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = stringResource(id = R.string.desc_navigate),
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SettingsToggleCard(
    title: String,
    icon: ImageVector,
    iconTint: Color,
    checked: Boolean,
    cardBackground: Color,
    cardBorderColor: Color,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    reducedMotion: Boolean = false
) {
    SettingsItemCard(
        cardBackground = cardBackground,
        cardBorderColor = cardBorderColor,
        role = Role.Switch,
        reducedMotion = reducedMotion,
        stateDesc = if (checked) "On" else "Off",
        onClick = { onCheckedChange(!checked) }
    ) { isPressed ->
        SettingsIconBadge(icon = icon, tint = iconTint)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.5.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        ApplePillSwitch(
            checked = checked,
            isRowPressed = isPressed,
            reducedMotion = reducedMotion
        )
    }
}

@Composable
private fun ApplePillSwitch(
    checked: Boolean,
    isRowPressed: Boolean,
    reducedMotion: Boolean
) {
    val isDarkSurface = LocalIsBlackTheme.current || LocalIsDarkTheme.current
    val trackColor by animateColorAsState(
        targetValue = when {
            checked -> MaterialTheme.colorScheme.primary
            isDarkSurface -> Color(0xFF39393D)
            else -> Color(0xFFD1D1D6)
        },
        animationSpec = if (reducedMotion) tween(120) else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "SwitchTrackColor"
    )

    // Subtle thumb width expansion on press, matching iOS switch physicality
    val thumbWidth by animateDpAsState(
        targetValue = if (isRowPressed && !reducedMotion) 29.dp else 25.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "SwitchThumbWidth"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) {
            50.dp - 2.dp - thumbWidth
        } else {
            2.dp
        },
        animationSpec = if (reducedMotion) tween(100) else spring(
            dampingRatio = 0.85f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "SwitchThumbOffset"
    )

    Box(
        modifier = Modifier
            .width(50.dp)
            .height(29.dp)
            .clip(CircleShape)
            .background(trackColor),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(thumbWidth)
                .height(25.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
private fun StartupTabSheetContent(
    selectedTab: StartupTab,
    cardBorderColor: Color,
    isBlackTheme: Boolean,
    isDarkTheme: Boolean,
    reducedMotion: Boolean,
    onSelect: (StartupTab) -> Unit
) {
    val sheetItemBg = when {
        isBlackTheme -> Color(0xFF1C1C1E)
        isDarkTheme -> Color(0xFF262629)
        else -> Color(0xFFF2F2F7)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Text(
            text = stringResource(id = R.string.title_select_startup_tab),
            fontSize = 20.sp,
            letterSpacing = (-0.3).sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(id = R.string.desc_startup_tab),
            fontSize = 13.5.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        Spacer(modifier = Modifier.height(16.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StartupTab.entries.forEach { tab ->
                val isSelected = selectedTab == tab
                val (tabIcon, tabTint) = when (tab) {
                    StartupTab.HOME -> Icons.Filled.Home to BadgeTeal
                    StartupTab.LIVE_TV -> Icons.Filled.LiveTv to BadgeBlue
                    StartupTab.MOVIES -> Icons.Filled.Movie to BadgePurple
                    StartupTab.CATEGORIES -> Icons.Rounded.Category to BadgeOrange
                }

                SettingsItemCard(
                    cardBackground = sheetItemBg,
                    cardBorderColor = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else cardBorderColor,
                    role = Role.RadioButton,
                    reducedMotion = reducedMotion,
                    stateDesc = if (isSelected) "Selected" else "Not selected",
                    onClick = { onSelect(tab) }
                ) {
                    SettingsIconBadge(icon = tabIcon, tint = tabTint)
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = tab.label,
                        fontSize = 16.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Selected",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            AndroidSettings.Global.getFloat(
                context.contentResolver,
                AndroidSettings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }
}
