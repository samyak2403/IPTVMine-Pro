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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.ThemePreferenceManager
import com.samyak.iptvminepro.ui.theme.UiModePreferenceManager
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
    onNavigateToDownloads: () -> Unit,
    onNavigateToBugReport: () -> Unit,
    onNavigateToWatchHistory: () -> Unit,
    onNavigateToLegal: (String) -> Unit,
    onNavigateToSupport: () -> Unit,
    onNavigateToDonate: () -> Unit,
    onNavigateToDnsSettings: () -> Unit,
    onNavigateToDetailBackgroundSettings: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val isBlackTheme = LocalIsBlackTheme.current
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

    // Apple-inspired grouped surface palette tuned for both Light and AMOLED Black themes
    val screenBackground = if (isBlackTheme) Color(0xFF000000) else Color(0xFFF2F2F7)
    val groupBackground = if (isBlackTheme) Color(0xFF141416) else Color(0xFFFFFFFF)
    val groupBorderColor = if (isBlackTheme) Color(0xFF262629) else Color(0xFFE5E5EA)
    val dividerColor = if (isBlackTheme) Color(0xFF262629) else Color(0xFFE5E5EA)

    val isBlackThemePref by ThemePreferenceManager.observeBlackTheme(context)
    val uiMode by UiModePreferenceManager.observeUiMode(context)
    val isTvMode = UiModePreferenceManager.isTvMode(context)
    val startupTab by StartupTabPreferenceManager.observeStartupTab(context)
    val detailBackgroundMode by DetailBackgroundPreferenceManager.observeMode(context)
    var showStartupTabSheet by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        // Large title header with compact live status summary for immediate wayfinding
        SettingsHeader(
            activeProvidersCount = activeProvidersCount,
            dnsMode = currentDnsMode,
            isBlackTheme = isBlackTheme
        )

        Spacer(modifier = Modifier.height(18.dp))

        // 1. Content & Library
        SettingsGroupHeader(title = stringResource(id = R.string.section_content))
        SettingsGroupCard(
            backgroundColor = groupBackground,
            borderColor = groupBorderColor
        ) {
            SettingsNavigationRow(
                title = stringResource(id = R.string.setting_manage_providers),
                icon = Icons.AutoMirrored.Filled.List,
                iconTint = BadgeTeal,
                trailingText = if (activeProvidersCount > 0) "$activeProvidersCount active" else "None",
                reducedMotion = reducedMotion,
                onClick = onNavigateToProviders
            )
            SettingsInsetDivider(color = dividerColor)
            SettingsNavigationRow(
                title = stringResource(id = R.string.setting_downloads),
                icon = Icons.Filled.Download,
                iconTint = BadgeGreen,
                reducedMotion = reducedMotion,
                onClick = onNavigateToDownloads
            )
            SettingsInsetDivider(color = dividerColor)
            SettingsNavigationRow(
                title = stringResource(id = R.string.setting_watch_history),
                icon = Icons.Filled.History,
                iconTint = BadgeOrange,
                reducedMotion = reducedMotion,
                onClick = onNavigateToWatchHistory
            )
            if (hasActiveVegaProvider) {
                SettingsInsetDivider(color = dividerColor)
                SettingsNavigationRow(
                    title = stringResource(id = R.string.setting_extensions),
                    icon = Icons.Filled.Extension,
                    iconTint = BadgePurple,
                    reducedMotion = reducedMotion,
                    onClick = onNavigateToExtensions
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // 2. Appearance & Playback
        SettingsGroupHeader(title = stringResource(id = R.string.section_appearance))
        SettingsGroupCard(
            backgroundColor = groupBackground,
            borderColor = groupBorderColor
        ) {
            SettingsToggleRow(
                title = stringResource(id = R.string.setting_material_black_theme),
                subtitle = stringResource(id = R.string.desc_material_black_theme),
                icon = Icons.Filled.DarkMode,
                iconTint = BadgeIndigo,
                checked = isBlackThemePref,
                reducedMotion = reducedMotion,
                onCheckedChange = { checked ->
                    ThemePreferenceManager.setBlackTheme(context, checked)
                }
            )
            SettingsInsetDivider(color = dividerColor)
            SettingsToggleRow(
                title = stringResource(id = R.string.setting_tv_ui_mode),
                subtitle = if (uiMode == UiModePreferenceManager.MODE_AUTO) {
                    "Auto (${if (isTvMode) "TV" else "Mobile"}) • " + stringResource(id = R.string.desc_tv_ui_mode)
                } else {
                    stringResource(id = R.string.desc_tv_ui_mode)
                },
                icon = Icons.Filled.Tv,
                iconTint = BadgeBlue,
                checked = isTvMode,
                reducedMotion = reducedMotion,
                onCheckedChange = { checked ->
                    UiModePreferenceManager.setTvMode(context, checked)
                }
            )
            SettingsInsetDivider(color = dividerColor)
            SettingsNavigationRow(
                title = stringResource(id = R.string.setting_startup_tab),
                subtitle = stringResource(id = R.string.desc_startup_tab),
                icon = Icons.Filled.Tab,
                iconTint = BadgeCyan,
                trailingText = startupTab.label,
                reducedMotion = reducedMotion,
                onClick = { showStartupTabSheet = true }
            )
            SettingsInsetDivider(color = dividerColor)
            SettingsNavigationRow(
                title = stringResource(id = R.string.setting_detail_background),
                subtitle = stringResource(id = R.string.desc_detail_background),
                icon = Icons.Filled.SmartDisplay,
                iconTint = BadgePink,
                trailingText = detailBackgroundMode.title,
                reducedMotion = reducedMotion,
                onClick = onNavigateToDetailBackgroundSettings
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // 3. Network & Privacy
        SettingsGroupHeader(title = stringResource(id = R.string.section_network))
        SettingsGroupCard(
            backgroundColor = groupBackground,
            borderColor = groupBorderColor
        ) {
            SettingsNavigationRow(
                title = stringResource(id = R.string.setting_dns_over_https),
                subtitle = stringResource(id = R.string.desc_dns_over_https),
                icon = Icons.Filled.VpnLock,
                iconTint = if (currentDnsMode == DnsMode.OFF) BadgeOrange else BadgeGreen,
                trailingText = currentDnsMode.title,
                statusDotColor = if (currentDnsMode == DnsMode.OFF) BadgeOrange else BadgeGreen,
                reducedMotion = reducedMotion,
                onClick = onNavigateToDnsSettings
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // 4. Support & About
        SettingsGroupHeader(title = stringResource(id = R.string.section_support))
        SettingsGroupCard(
            backgroundColor = groupBackground,
            borderColor = groupBorderColor
        ) {
            SettingsNavigationRow(
                title = stringResource(id = R.string.setting_support),
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                iconTint = BadgeBlue,
                reducedMotion = reducedMotion,
                onClick = onNavigateToSupport
            )
            SettingsInsetDivider(color = dividerColor)
            SettingsNavigationRow(
                title = stringResource(id = R.string.setting_report_bug),
                icon = Icons.Filled.BugReport,
                iconTint = BadgeRed,
                reducedMotion = reducedMotion,
                onClick = onNavigateToBugReport
            )
            SettingsInsetDivider(color = dividerColor)
            SettingsNavigationRow(
                title = stringResource(id = R.string.setting_donate),
                icon = Icons.Filled.Favorite,
                iconTint = BadgePink,
                reducedMotion = reducedMotion,
                onClick = onNavigateToDonate
            )
            SettingsInsetDivider(color = dividerColor)
            SettingsNavigationRow(
                title = stringResource(id = R.string.setting_about_app),
                icon = Icons.Filled.Info,
                iconTint = BadgeGray,
                trailingText = if (appVersion.isNotBlank()) "v$appVersion" else null,
                reducedMotion = reducedMotion,
                onClick = onNavigateToAbout
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // 5. Legal
        SettingsGroupHeader(title = stringResource(id = R.string.section_legal))
        SettingsGroupCard(
            backgroundColor = groupBackground,
            borderColor = groupBorderColor
        ) {
            SettingsNavigationRow(
                title = stringResource(id = R.string.setting_privacy_policy),
                icon = Icons.Filled.Security,
                iconTint = BadgeIndigo,
                reducedMotion = reducedMotion,
                onClick = { onNavigateToLegal("privacy") }
            )
            SettingsInsetDivider(color = dividerColor)
            SettingsNavigationRow(
                title = stringResource(id = R.string.setting_terms_conditions),
                icon = Icons.Filled.Description,
                iconTint = BadgeSlate,
                reducedMotion = reducedMotion,
                onClick = { onNavigateToLegal("terms") }
            )
            SettingsInsetDivider(color = dividerColor)
            SettingsNavigationRow(
                title = stringResource(id = R.string.setting_disclaimer),
                icon = Icons.Filled.Warning,
                iconTint = BadgeOrange,
                reducedMotion = reducedMotion,
                onClick = { onNavigateToLegal("disclaimer") }
            )
        }

        // Quiet version footer
        if (appVersion.isNotBlank()) {
            Spacer(modifier = Modifier.height(24.dp))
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
            containerColor = groupBackground,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            StartupTabSheetContent(
                selectedTab = startupTab,
                groupBorderColor = groupBorderColor,
                dividerColor = dividerColor,
                isBlackTheme = isBlackTheme,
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
private fun SettingsGroupHeader(title: String) {
    Text(
        text = title.uppercase(),
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.6.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
        modifier = Modifier
            .padding(start = 12.dp, bottom = 8.dp)
            .semantics { heading() }
    )
}

@Composable
private fun SettingsGroupCard(
    backgroundColor: Color,
    borderColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(0.5.dp, borderColor, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        color = backgroundColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(content = content)
    }
}

@Composable
private fun SettingsInsetDivider(color: Color) {
    HorizontalDivider(
        modifier = Modifier.padding(start = 60.dp),
        thickness = 0.5.dp,
        color = color
    )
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
private fun SettingsNavigationRow(
    title: String,
    icon: ImageVector,
    iconTint: Color,
    onClick: () -> Unit,
    subtitle: String? = null,
    trailingText: String? = null,
    statusDotColor: Color? = null,
    reducedMotion: Boolean = false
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
        label = "RowPressScale"
    )
    val highlightAlpha by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.08f
            isFocused -> 0.10f
            else -> 0f
        },
        animationSpec = tween(durationMillis = if (isPressed) 50 else 150),
        label = "RowHighlight"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(pressScale)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = highlightAlpha))
            .then(
                if (isFocused) {
                    Modifier.border(
                        width = 1.5.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(12.dp)
                    )
                } else {
                    Modifier
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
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
                maxLines = 1,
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
        if (!trailingText.isNullOrBlank()) {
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
private fun SettingsToggleRow(
    title: String,
    icon: ImageVector,
    iconTint: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    reducedMotion: Boolean = false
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
        label = "ToggleRowPressScale"
    )
    val highlightAlpha by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.08f
            isFocused -> 0.10f
            else -> 0f
        },
        animationSpec = tween(durationMillis = if (isPressed) 50 else 150),
        label = "ToggleRowHighlight"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(pressScale)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = highlightAlpha))
            .then(
                if (isFocused) {
                    Modifier.border(
                        width = 1.5.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(12.dp)
                    )
                } else {
                    Modifier
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
            .semantics {
                stateDescription = if (checked) "On" else "Off"
            }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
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
                maxLines = 1,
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
    val isBlackTheme = LocalIsBlackTheme.current
    val trackColor by animateColorAsState(
        targetValue = when {
            checked -> MaterialTheme.colorScheme.primary
            isBlackTheme -> Color(0xFF39393D)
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
    groupBorderColor: Color,
    dividerColor: Color,
    isBlackTheme: Boolean,
    reducedMotion: Boolean,
    onSelect: (StartupTab) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val containerColor = if (isBlackTheme) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)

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

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(0.5.dp, groupBorderColor, RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            color = containerColor
        ) {
            Column {
                StartupTab.entries.forEachIndexed { index, tab ->
                    val isSelected = selectedTab == tab
                    val interactionSource = remember { MutableInteractionSource() }
                    val isPressed by interactionSource.collectIsPressedAsState()
                    val isFocused by interactionSource.collectIsFocusedAsState()

                    val rowScale by animateFloatAsState(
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
                        label = "SheetRowScale"
                    )

                    val (tabIcon, tabTint) = when (tab) {
                        StartupTab.HOME -> Icons.Filled.Home to BadgeTeal
                        StartupTab.LIVE_TV -> Icons.Filled.LiveTv to BadgeBlue
                        StartupTab.MOVIES -> Icons.Filled.Movie to BadgePurple
                        StartupTab.CATEGORIES -> Icons.Rounded.Category to BadgeOrange
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .scale(rowScale)
                            .background(
                                when {
                                    isPressed -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                    isFocused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else -> Color.Transparent
                                }
                            )
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.RadioButton
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(tab)
                            }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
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

                    if (index < StartupTab.entries.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 60.dp),
                            thickness = 0.5.dp,
                            color = dividerColor
                        )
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
