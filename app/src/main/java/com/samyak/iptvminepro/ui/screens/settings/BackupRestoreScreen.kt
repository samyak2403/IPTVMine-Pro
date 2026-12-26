package com.samyak.iptvminepro.ui.screens.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.model.AppBackup
import com.samyak.iptvminepro.model.BackupRestoreMode
import com.samyak.iptvminepro.model.BackupSummary
import com.samyak.iptvminepro.provider.AppBackupManager
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.iptvminepro.utils.AppBackupUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun BackupRestoreScreen(
    onBackupRestored: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current

    val screenBackground = when {
        isBlackTheme -> Color.Black
        isDarkTheme -> Color(0xFF0F0F12)
        else -> MaterialTheme.colorScheme.background
    }
    val cardBackground = when {
        isBlackTheme -> Color(0xFF141416)
        isDarkTheme -> Color(0xFF1C1C1E)
        else -> Color.White
    }
    val cardBorderColor = when {
        isBlackTheme -> Color(0xFF262629)
        isDarkTheme -> Color(0xFF2C2C2E)
        else -> Color(0xFFE5E5EA)
    }

    val accentBlue = Color(0xFF007AFF)
    val accentTeal = Color(0xFF26A69A)
    val accentGreen = Color(0xFF34C759)
    val accentRed = Color(0xFFFF3B30)

    var refreshTick by remember { mutableIntStateOf(0) }
    val currentSummary = remember(context, refreshTick) {
        AppBackupManager.getCurrentSummary(context)
    }

    var isBusy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var pendingBackup by remember { mutableStateOf<AppBackup?>(null) }
    var selectedRestoreMode by remember { mutableStateOf(BackupRestoreMode.MERGE) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            statusMessage = null
            val result = withContext(Dispatchers.IO) {
                AppBackupManager.exportToUri(context, uri)
            }
            isBusy = false
            result.onSuccess { summary ->
                val msg = "Backup exported (${summary.providersCount} providers, ${summary.extensionsCount} extensions, ${summary.playlistsCount} playlists)."
                statusMessage = msg
                statusIsError = false
                Toast.makeText(context, "Backup exported successfully", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                val msg = err.message ?: "Failed to export backup"
                statusMessage = msg
                statusIsError = true
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            statusMessage = null
            val result = withContext(Dispatchers.IO) {
                AppBackupManager.readFromUri(context, uri)
            }
            isBusy = false
            result.onSuccess { backup ->
                selectedRestoreMode = BackupRestoreMode.MERGE
                pendingBackup = backup
            }.onFailure { err ->
                val msg = err.message ?: "Invalid backup file"
                statusMessage = msg
                statusIsError = true
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground)
            .verticalScroll(scrollState)
            .padding(16.dp)
    ) {
        // Overview card
        Surface(
            color = cardBackground,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, cardBorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentBlue.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.SettingsBackupRestore,
                        contentDescription = null,
                        tint = accentBlue,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Backup & Restore",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Save or restore providers, extensions, playlists, favourites, watch history, recent channels, and app settings as a JSON file. Private Space PIN and hidden items are excluded for privacy.",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (statusMessage != null) {
            Spacer(modifier = Modifier.height(14.dp))
            val bannerTint = if (statusIsError) accentRed else accentGreen
            Surface(
                color = bannerTint.copy(alpha = 0.12f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, bannerTint.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (statusIsError) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = bannerTint,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = statusMessage.orEmpty(),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Current Data summary
        SectionHeader("CURRENT DATA")
        Surface(
            color = cardBackground,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, cardBorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                SummaryRow("Providers", currentSummary.providersCount.toString())
                SummaryDivider(cardBorderColor)
                SummaryRow("Installed Extensions", currentSummary.extensionsCount.toString())
                SummaryDivider(cardBorderColor)
                SummaryRow("Playlists", currentSummary.playlistsCount.toString())
                SummaryDivider(cardBorderColor)
                SummaryRow("Favourites", currentSummary.favouritesCount.toString())
                SummaryDivider(cardBorderColor)
                SummaryRow("Watch History", currentSummary.watchHistoryCount.toString())
                SummaryDivider(cardBorderColor)
                SummaryRow("Recent TV Channels", currentSummary.recentChannelsCount.toString())
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Export card
        SectionHeader("EXPORT")
        Surface(
            color = cardBackground,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, cardBorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Save a backup copy of your setup to device storage, Google Drive, or anywhere you choose.",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = {
                        exportLauncher.launch(AppBackupUtils.buildDefaultFileName())
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = accentTeal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Upload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Export Backup (.json)", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Restore card
        SectionHeader("RESTORE")
        Surface(
            color = cardBackground,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, cardBorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Import a previously exported JSON backup file. You can choose to merge with existing data or replace everything before restoring.",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedButton(
                    onClick = {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, accentBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = null,
                        tint = accentBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Import Backup (.json)",
                        color = accentBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }

    // Confirm restore dialog
    val backupToRestore = pendingBackup
    if (backupToRestore != null) {
        val summary = remember(backupToRestore) { AppBackupUtils.summarize(backupToRestore) }
        RestoreConfirmationDialog(
            summary = summary,
            selectedMode = selectedRestoreMode,
            onModeSelected = { selectedRestoreMode = it },
            onDismiss = { pendingBackup = null },
            onConfirm = {
                val mode = selectedRestoreMode
                pendingBackup = null
                scope.launch {
                    isBusy = true
                    statusMessage = null
                    val result = withContext(Dispatchers.IO) {
                        runCatching { AppBackupManager.restore(context, backupToRestore, mode) }
                    }
                    isBusy = false
                    result.onSuccess { restored ->
                        refreshTick++
                        onBackupRestored()
                        val modeLabel = if (mode == BackupRestoreMode.MERGE) "merged" else "restored"
                        statusMessage = "Backup $modeLabel (${restored.providersCount} providers, ${restored.extensionsCount} extensions, ${restored.playlistsCount} playlists)."
                        statusIsError = false
                        Toast.makeText(context, "Backup $modeLabel successfully", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        val msg = err.message ?: "Failed to restore backup"
                        statusMessage = msg
                        statusIsError = true
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SummaryDivider(color: Color) {
    HorizontalDivider(color = color.copy(alpha = 0.7f), thickness = 0.75.dp)
}

@Composable
private fun RestoreConfirmationDialog(
    summary: BackupSummary,
    selectedMode: BackupRestoreMode,
    onModeSelected: (BackupRestoreMode) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val exportedDate = remember(summary.exportedAt) {
        if (summary.exportedAt > 0L) {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(Date(summary.exportedAt))
        } else {
            "Unknown date"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Restore Backup?",
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = buildString {
                        append("Exported: $exportedDate")
                        if (summary.appVersion.isNotBlank()) {
                            append(" (v${summary.appVersion})")
                        }
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text("Providers: ${summary.providersCount}", fontSize = 13.sp)
                    Text("Extensions: ${summary.extensionsCount}", fontSize = 13.sp)
                    Text("Playlists: ${summary.playlistsCount}", fontSize = 13.sp)
                    Text("Favourites: ${summary.favouritesCount}", fontSize = 13.sp)
                    Text("Watch History: ${summary.watchHistoryCount}", fontSize = 13.sp)
                    Text("Recent TV Channels: ${summary.recentChannelsCount}", fontSize = 13.sp)
                    Text("Settings included: ${if (summary.hasSettings) "Yes" else "No"}", fontSize = 13.sp)
                }

                Spacer(modifier = Modifier.height(2.dp))

                RestoreModeOptionRow(
                    title = "Merge (Recommended)",
                    subtitle = "Keep existing items and add missing ones",
                    selected = selectedMode == BackupRestoreMode.MERGE,
                    onClick = { onModeSelected(BackupRestoreMode.MERGE) }
                )
                RestoreModeOptionRow(
                    title = "Replace All",
                    subtitle = "Overwrite current data with backup contents",
                    selected = selectedMode == BackupRestoreMode.REPLACE,
                    onClick = { onModeSelected(BackupRestoreMode.REPLACE) }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26A69A))
            ) {
                Text("Restore")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun RestoreModeOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick
        )
        Spacer(modifier = Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
