package com.samyak.iptvminepro.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.samyak.iptvminepro.provider.ProviderRepository
import com.samyak.iptvminepro.model.ProviderType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import androidx.compose.ui.res.stringResource
import com.samyak.iptvminepro.R

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.widget.Toast
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color
import com.samyak.iptvminepro.network.DnsPreferenceManager
import com.samyak.iptvminepro.network.DnsMode
import com.samyak.iptvminepro.ui.theme.ThemePreferenceManager
import com.samyak.iptvminepro.ui.theme.UiModePreferenceManager
import com.samyak.television.data.StartupTab
import com.samyak.television.data.StartupTabPreferenceManager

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
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val providerRepo = remember { ProviderRepository(context) }
    val hasActiveVegaProvider = providerRepo.getProviders().any { it.isActive && it.safeType == ProviderType.VEGA }
    val currentDnsMode = DnsPreferenceManager.getMode(context)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        
        SettingsSectionTitle(title = stringResource(id = R.string.section_content))
        SettingsItem(
            title = stringResource(id = R.string.setting_manage_providers),
            icon = Icons.AutoMirrored.Filled.List,
            onClick = onNavigateToProviders
        )
        SettingsItem(
            title = stringResource(id = R.string.setting_downloads),
            icon = Icons.Filled.Download,
            onClick = onNavigateToDownloads
        )
        SettingsItem(
            title = stringResource(id = R.string.setting_watch_history),
            icon = Icons.Filled.History,
            onClick = onNavigateToWatchHistory
        )
        if (hasActiveVegaProvider) {
            SettingsItem(
                title = stringResource(id = R.string.setting_extensions),
                icon = Icons.Filled.Extension,
                onClick = onNavigateToExtensions
            )
        }

        SettingsSectionTitle(title = stringResource(id = R.string.section_appearance))
        val isBlackTheme by ThemePreferenceManager.observeBlackTheme(context)
        SettingsSwitchItem(
            title = stringResource(id = R.string.setting_material_black_theme),
            subtitle = stringResource(id = R.string.desc_material_black_theme),
            icon = Icons.Filled.DarkMode,
            checked = isBlackTheme,
            onCheckedChange = { checked ->
                ThemePreferenceManager.setBlackTheme(context, checked)
            }
        )
        val uiMode by UiModePreferenceManager.observeUiMode(context)
        val isTvMode = UiModePreferenceManager.isTvMode(context)
        SettingsSwitchItem(
            title = stringResource(id = R.string.setting_tv_ui_mode),
            subtitle = if (uiMode == UiModePreferenceManager.MODE_AUTO) {
                "Auto (${if (isTvMode) "TV" else "Mobile"}) • " + stringResource(id = R.string.desc_tv_ui_mode)
            } else {
                stringResource(id = R.string.desc_tv_ui_mode)
            },
            icon = Icons.Filled.Tv,
            checked = isTvMode,
            onCheckedChange = { checked ->
                UiModePreferenceManager.setTvMode(context, checked)
            }
        )
        val startupTab by StartupTabPreferenceManager.observeStartupTab(context)
        var showStartupTabDialog by remember { mutableStateOf(false) }
        SettingsItem(
            title = stringResource(id = R.string.setting_startup_tab),
            subtitle = "${startupTab.label} • ${stringResource(id = R.string.desc_startup_tab)}",
            icon = Icons.Filled.Tab,
            onClick = { showStartupTabDialog = true }
        )
        if (showStartupTabDialog) {
            AlertDialog(
                onDismissRequest = { showStartupTabDialog = false },
                title = {
                    Text(
                        text = stringResource(id = R.string.title_select_startup_tab),
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        StartupTab.entries.forEach { tab ->
                            val isSelected = startupTab == tab
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        StartupTabPreferenceManager.setStartupTab(context, tab)
                                        showStartupTabDialog = false
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = {
                                        StartupTabPreferenceManager.setStartupTab(context, tab)
                                        showStartupTabDialog = false
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = tab.label,
                                    fontSize = 16.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showStartupTabDialog = false }) {
                        Text(text = "Cancel")
                    }
                }
            )
        }

        SettingsSectionTitle(title = stringResource(id = R.string.section_detail_screen))
        val detailBackgroundMode by DetailBackgroundPreferenceManager.observeMode(context)
        SettingsItem(
            title = stringResource(id = R.string.setting_detail_background),
            subtitle = "${detailBackgroundMode.title} • ${stringResource(id = R.string.desc_detail_background)}",
            icon = Icons.Filled.SmartDisplay,
            onClick = onNavigateToDetailBackgroundSettings
        )

        SettingsSectionTitle(title = stringResource(id = R.string.section_network))
        SettingsItem(
            title = stringResource(id = R.string.setting_dns_over_https),
            icon = Icons.Filled.VpnLock,
            subtitle = "${currentDnsMode.title} • ${stringResource(id = R.string.desc_dns_over_https)}",
            onClick = onNavigateToDnsSettings
        )

        SettingsSectionTitle(title = stringResource(id = R.string.section_about))
        SettingsItem(
            title = stringResource(id = R.string.setting_about_app),
            icon = Icons.Filled.Info,
            onClick = onNavigateToAbout
        )
        SettingsItem(
            title = stringResource(id = R.string.setting_report_bug),
            icon = Icons.Filled.BugReport,
            onClick = onNavigateToBugReport
        )

        SettingsSectionTitle(title = stringResource(id = R.string.section_support))
        SettingsItem(
            title = stringResource(id = R.string.setting_support),
            icon = Icons.Filled.HelpOutline,
            onClick = onNavigateToSupport
        )

        SettingsSectionTitle(title = stringResource(id = R.string.section_donate))
        SettingsItem(
            title = stringResource(id = R.string.setting_donate),
            icon = Icons.Filled.Favorite,
            onClick = onNavigateToDonate
        )


        SettingsSectionTitle(title = stringResource(id = R.string.section_legal))
        SettingsItem(
            title = stringResource(id = R.string.setting_privacy_policy),
            icon = Icons.Filled.Security,
            onClick = { onNavigateToLegal("privacy") }
        )
        SettingsItem(
            title = stringResource(id = R.string.setting_terms_conditions),
            icon = Icons.Filled.Description,
            onClick = { onNavigateToLegal("terms") }
        )
        SettingsItem(
            title = stringResource(id = R.string.setting_disclaimer),
            icon = Icons.Filled.Warning,
            onClick = { onNavigateToLegal("disclaimer") }
        )
        
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        color = MaterialTheme.colorScheme.primary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp)
    )
}

@Composable
fun SettingsItem(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    subtitle: String? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = stringResource(id = R.string.desc_navigate),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
fun SettingsSwitchItem(
    title: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onCheckedChange(!checked) }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
        }
    }
}
