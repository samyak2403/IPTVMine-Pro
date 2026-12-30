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
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme

@Composable
fun LegalScreen(
    onNavigateToLegal: (String) -> Unit,
    onNavigateToOpenSourceLicenses: () -> Unit
) {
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        SettingsSection(title = stringResource(id = R.string.section_legal)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_privacy_policy),
                icon = Icons.Filled.Security,
                iconTint = Color(0xFF5856D6),
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = { onNavigateToLegal("privacy") }
            )
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_terms_conditions),
                icon = Icons.Filled.Description,
                iconTint = Color(0xFF64748B),
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = { onNavigateToLegal("terms") }
            )
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_disclaimer),
                icon = Icons.Filled.Warning,
                iconTint = Color(0xFFFF9500),
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = { onNavigateToLegal("disclaimer") }
            )
        }

        SettingsSection(title = stringResource(id = R.string.section_open_source)) {
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_open_source_licenses),
                icon = Icons.Filled.Code,
                iconTint = Color(0xFF26A69A),
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToOpenSourceLicenses
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
