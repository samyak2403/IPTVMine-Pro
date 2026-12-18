package com.samyak.iptvminepro.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.network.DnsMode
import com.samyak.iptvminepro.network.DnsPreferenceManager
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme

@Composable
fun MoreSettingsScreen(
    onNavigateToDetailBackgroundSettings: () -> Unit,
    onNavigateToTmdbApiKeySettings: () -> Unit,
    onNavigateToGridLayoutSettings: () -> Unit,
    onNavigateToDnsSettings: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val isDarkSurface = isBlackTheme || isDarkTheme
    val reducedMotion = rememberReducedMotionEnabled()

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

    val detailBackgroundMode by DetailBackgroundPreferenceManager.observeMode(context)
    val customTmdbKey by TmdbApiKeyPreferenceManager.observeApiKey(context)
    val tvColumns by GridLayoutPreferenceManager.observeTvColumns(context)
    val movieColumns by GridLayoutPreferenceManager.observeMovieColumns(context)
    val currentDnsMode = DnsPreferenceManager.getMode(context)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        // 1. Details & Trailer
        SettingsSection(title = stringResource(id = R.string.section_detail_screen)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_detail_background),
                icon = Icons.Filled.SmartDisplay,
                iconTint = Color(0xFFFF2D55),
                trailingText = detailBackgroundMode.title,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToDetailBackgroundSettings
            )
        }

        // 2. Metadata
        SettingsSection(title = stringResource(id = R.string.section_metadata)) {
            val hasCustomKey = customTmdbKey.isNotBlank()
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_tmdb_api_key),
                icon = Icons.Filled.Key,
                iconTint = Color(0xFF32ADE6),
                trailingText = if (hasCustomKey) "Custom" else "Default",
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToTmdbApiKeySettings
            )
        }

        // 3. Layout
        SettingsSection(title = stringResource(id = R.string.section_layout)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_grid_layout),
                icon = Icons.Filled.GridView,
                iconTint = Color(0xFF5856D6),
                trailingText = "TV $tvColumns • Movies $movieColumns",
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToGridLayoutSettings
            )
        }

        // 4. Network
        SettingsSection(title = stringResource(id = R.string.section_network)) {
            val dnsTint = if (currentDnsMode == DnsMode.OFF) Color(0xFFFF9500) else Color(0xFF34C759)
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_dns_over_https),
                subtitle = stringResource(id = R.string.desc_dns_over_https),
                icon = Icons.Filled.VpnLock,
                iconTint = dnsTint,
                trailingText = currentDnsMode.title,
                statusDotColor = dnsTint,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToDnsSettings
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
