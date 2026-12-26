package com.samyak.iptvminepro.ui.screens.settings

import android.provider.Settings as AndroidSettings
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.model.ProviderType
import com.samyak.iptvminepro.network.DnsMode
import com.samyak.iptvminepro.network.DnsPreferenceManager
import com.samyak.iptvminepro.provider.ProviderRepository
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.iptvminepro.ui.theme.ThemePreferenceManager

// Semantic accent colors for squircle icon badges
private val BadgeTeal = Color(0xFF26A69A)
private val BadgeBlue = Color(0xFF007AFF)
private val BadgeGreen = Color(0xFF34C759)
private val BadgeOrange = Color(0xFFFF9500)
private val BadgePurple = Color(0xFFAF52DE)
private val BadgeIndigo = Color(0xFF5856D6)
private val BadgePink = Color(0xFFFF2D55)
private val BadgeGray = Color(0xFF8E8E93)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onNavigateToProviders: () -> Unit,
    onNavigateToExtensions: () -> Unit,
    onNavigateToContributors: () -> Unit,
    onNavigateToDownloads: () -> Unit,
    onNavigateToWatchHistory: () -> Unit,
    onNavigateToPlaylist: () -> Unit,
    onNavigateToPrivateSpace: () -> Unit,
    onNavigateToWatchGuide: () -> Unit = {},
    onNavigateToLegal: () -> Unit,
    onNavigateToDonate: () -> Unit,
    onNavigateToHelp: () -> Unit,
    onNavigateToMoreSettings: () -> Unit,
    onNavigateToThemeSettings: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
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

        // Quick access 3-card row: Downloads, Watch History, Playlist
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SettingsQuickActionCard(
                title = stringResource(id = R.string.setting_downloads),
                icon = Icons.Filled.Download,
                iconTint = BadgeGreen,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                onClick = onNavigateToDownloads
            )
            SettingsQuickActionCard(
                title = stringResource(id = R.string.setting_watch_history),
                icon = Icons.Filled.History,
                iconTint = BadgeOrange,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                onClick = onNavigateToWatchHistory
            )
            SettingsQuickActionCard(
                title = stringResource(id = R.string.setting_playlist),
                icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                iconTint = BadgePurple,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                onClick = onNavigateToPlaylist
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Private Space box matching the Downloads quick-action card below Downloads
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SettingsQuickActionCard(
                title = stringResource(id = R.string.setting_private_space),
                icon = Icons.Filled.Lock,
                iconTint = BadgeIndigo,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                onClick = onNavigateToPrivateSpace
            )
            SettingsQuickActionCard(
                title = "Watch Guide",
                icon = Icons.Filled.AccountTree,
                iconTint = BadgeTeal,
                badge = "BETA",
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                onClick = onNavigateToWatchGuide
            )
            Spacer(modifier = Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(22.dp))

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
            val themeStatusText = if (isBlackThemePref && isDarkTheme) {
                "${themeMode.label} • Black"
            } else {
                themeMode.label
            }
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_theme_settings),
                icon = Icons.Filled.BrightnessMedium,
                iconTint = BadgeTeal,
                trailingText = themeStatusText,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToThemeSettings
            )
        }

        // 3. More Settings
        SettingsSection(title = stringResource(id = R.string.section_more_settings)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_more_settings),
                icon = Icons.Filled.Tune,
                iconTint = BadgeIndigo,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToMoreSettings
            )
        }

        // 5. Help
        SettingsSection(title = stringResource(id = R.string.section_help)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_help),
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                iconTint = BadgeBlue,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToHelp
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
                title = stringResource(id = R.string.section_legal),
                icon = Icons.Filled.Gavel,
                iconTint = BadgeIndigo,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToLegal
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
internal fun SettingsSection(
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
internal fun SettingsNavigationCard(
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
private fun SettingsQuickActionCard(
    title: String,
    icon: ImageVector,
    iconTint: Color,
    cardBackground: Color,
    cardBorderColor: Color,
    isBlackTheme: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    badge: String? = null,
    onClick: (() -> Unit)?
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isClickable = onClick != null

    val pressScale by animateFloatAsState(
        targetValue = when {
            !isClickable || reducedMotion -> 1f
            isPressed -> 0.97f
            isFocused -> 1.01f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "QuickActionScale"
    )
    val highlightAlpha by animateFloatAsState(
        targetValue = when {
            !isClickable -> 0f
            isPressed -> 0.06f
            isFocused -> 0.08f
            else -> 0f
        },
        animationSpec = tween(durationMillis = if (isPressed) 50 else 150),
        label = "QuickActionHighlight"
    )

    val cardShape = RoundedCornerShape(14.dp)
    val borderColor = if (isClickable && isFocused) MaterialTheme.colorScheme.primary else cardBorderColor
    val borderWidth = if (isClickable && isFocused) 1.5.dp else 0.5.dp

    Surface(
        modifier = modifier
            .scale(pressScale)
            .border(borderWidth, borderColor, cardShape),
        shape = cardShape,
        color = cardBackground,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = highlightAlpha))
                .then(
                    if (onClick != null) {
                        Modifier.clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Button
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onClick()
                        }
                    } else {
                        Modifier.alpha(0.7f)
                    }
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(iconTint.copy(alpha = if (isBlackTheme) 0.22f else 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = title,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!badge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 7.dp, end = 7.dp)
                        .clip(CircleShape)
                        .background(iconTint.copy(alpha = if (isBlackTheme) 0.22f else 0.13f))
                        .border(
                            width = 0.5.dp,
                            color = iconTint.copy(alpha = if (isBlackTheme) 0.42f else 0.28f),
                            shape = CircleShape
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = badge.uppercase(),
                        fontSize = 8.5.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        color = iconTint,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
internal fun rememberReducedMotionEnabled(): Boolean {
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
