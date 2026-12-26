package com.samyak.iptvminepro.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.network.DnsMode
import com.samyak.iptvminepro.network.DnsPreferenceManager
import com.samyak.iptvminepro.provider.PrivateSpaceRepository
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.iptvminepro.update.ShizukuAppUpdater
import com.samyak.iptvminepro.update.ShizukuStatus
import com.samyak.iptvminepro.update.ShizukuSystemTools
import com.samyak.iptvminepro.update.rememberShizukuStatus
import kotlinx.coroutines.launch

@Composable
fun MoreSettingsScreen(
    onNavigateToDetailBackgroundSettings: () -> Unit,
    onNavigateToTmdbApiKeySettings: () -> Unit,
    onNavigateToGridLayoutSettings: () -> Unit,
    onNavigateToDnsSettings: () -> Unit,
    onNavigateToBackupRestore: () -> Unit,
    onNavigateToPrivateSpaceRecovery: () -> Unit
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
    val scope = rememberCoroutineScope()
    val shizukuStatus by rememberShizukuStatus()
    var isBatteryExempt by remember { mutableStateOf(ShizukuSystemTools.isIgnoringBatteryOptimizations(context)) }
    var isUpdatingBattery by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var isPrivatePinSet by remember { mutableStateOf(PrivateSpaceRepository.isPinSet(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isPrivatePinSet = PrivateSpaceRepository.isPinSet(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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

        // 5. Background & Power (Shizuku)
        SettingsSection(title = "Power & Background (Shizuku)") {
            val statusTint = if (isBatteryExempt) Color(0xFF34C759) else Color(0xFFFF9500)
            val statusText = when {
                isUpdatingBattery -> "Updating..."
                isBatteryExempt -> "Unrestricted"
                else -> "Optimized"
            }
            val subtitleText = when (shizukuStatus) {
                ShizukuStatus.NOT_RUNNING -> "Exempt app from Doze so downloads run smoothly. Start Shizuku to toggle."
                ShizukuStatus.PERMISSION_REQUIRED -> "Tap to grant Shizuku permission for background download exemption."
                ShizukuStatus.READY -> if (isBatteryExempt) {
                    "Exempt from Doze throttling via Shizuku. Tap to restore default."
                } else {
                    "Tap to exempt background downloads from Doze via Shizuku."
                }
            }
            SettingsNavigationCard(
                title = "Unrestricted Background",
                subtitle = subtitleText,
                icon = Icons.Filled.BatteryChargingFull,
                iconTint = statusTint,
                trailingText = statusText,
                statusDotColor = statusTint,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = {
                    if (isUpdatingBattery) return@SettingsNavigationCard
                    when (shizukuStatus) {
                        ShizukuStatus.NOT_RUNNING -> {
                            Toast.makeText(context, "Start Shizuku first to toggle battery optimization", Toast.LENGTH_SHORT).show()
                        }
                        ShizukuStatus.PERMISSION_REQUIRED -> {
                            ShizukuAppUpdater.requestPermission()
                        }
                        ShizukuStatus.READY -> {
                            scope.launch {
                                isUpdatingBattery = true
                                val targetExempt = !isBatteryExempt
                                val result = ShizukuSystemTools.setBatteryOptimizationExempt(context, targetExempt)
                                isUpdatingBattery = false
                                isBatteryExempt = ShizukuSystemTools.isIgnoringBatteryOptimizations(context)
                                result.onSuccess { exempt ->
                                    Toast.makeText(
                                        context,
                                        if (exempt) "Added to battery whitelist via Shizuku" else "Restored default battery optimization",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Shizuku command failed", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                }
            )
        }

        // 6. Backup & Restore
        SettingsSection(title = "Backup & Restore") {
            SettingsNavigationCard(
                title = "Backup & Restore",
                subtitle = "Export or import providers, playlists, history, and settings",
                icon = Icons.Filled.SettingsBackupRestore,
                iconTint = Color(0xFF007AFF),
                trailingText = "JSON",
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToBackupRestore
            )
        }

        // 7. Private Space
        SettingsSection(title = stringResource(id = R.string.section_private_space)) {
            val pinTint = if (isPrivatePinSet) Color(0xFF34C759) else Color(0xFF8E8E93)
            SettingsNavigationCard(
                title = stringResource(id = R.string.setting_recover_private_pin),
                subtitle = stringResource(id = R.string.desc_recover_private_pin),
                icon = Icons.Filled.Key,
                iconTint = Color(0xFFFF9500),
                trailingText = if (isPrivatePinSet) "PIN set" else "Not set",
                statusDotColor = pinTint,
                cardBackground = cardBackground,
                cardBorderColor = cardBorderColor,
                isBlackTheme = isDarkSurface,
                reducedMotion = reducedMotion,
                onClick = onNavigateToPrivateSpaceRecovery
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
