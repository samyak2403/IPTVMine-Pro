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
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme

@Composable
fun HelpScreen(
    onNavigateToSupport: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onNavigateToBugReport: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val isDarkSurface = isBlackTheme || isDarkTheme
    val reducedMotion = rememberReducedMotionEnabled()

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        // 1. Support & Community
        SettingsSection(title = stringResource(id = R.string.section_support)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_support),
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                iconTint = Color(0xFF007AFF),
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToSupport
            )
        }

        // 2. About Us
        SettingsSection(title = stringResource(id = R.string.section_about)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_about_app),
                icon = Icons.Filled.Info,
                iconTint = Color(0xFF8E8E93),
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
                iconTint = Color(0xFFFF3B30),
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToBugReport
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
