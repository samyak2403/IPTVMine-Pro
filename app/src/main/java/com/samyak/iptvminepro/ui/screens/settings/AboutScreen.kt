package com.samyak.iptvminepro.ui.screens.settings

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.update.GitHubApkRelease
import com.samyak.iptvminepro.update.ShizukuAppUpdater
import com.samyak.iptvminepro.update.ShizukuStatus
import java.util.Locale
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

private sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val tagName: String) : UpdateUiState
    data class Available(val release: GitHubApkRelease) : UpdateUiState
    data class Downloading(val release: GitHubApkRelease, val progress: Int) : UpdateUiState
    data object Installing : UpdateUiState
    data class Success(val message: String) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

@Composable
fun AboutScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
    val versionName = packageInfo.versionName ?: ""
    val versionCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
        packageInfo.longVersionCode
    } else {
        @Suppress("DEPRECATION")
        packageInfo.versionCode.toLong()
    }

    var shizukuStatus by remember { mutableStateOf(ShizukuAppUpdater.getShizukuStatus()) }
    var updateState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }

    DisposableEffect(Unit) {
        val receivedListener = Shizuku.OnBinderReceivedListener {
            shizukuStatus = ShizukuAppUpdater.getShizukuStatus()
        }
        val deadListener = Shizuku.OnBinderDeadListener {
            shizukuStatus = ShizukuStatus.NOT_RUNNING
        }
        val permissionListener =
            Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
                if (requestCode == ShizukuAppUpdater.SHIZUKU_PERMISSION_REQUEST_CODE) {
                    shizukuStatus = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        ShizukuStatus.READY
                    } else {
                        ShizukuAppUpdater.getShizukuStatus()
                    }
                }
            }

        runCatching {
            Shizuku.addBinderReceivedListenerSticky(receivedListener)
            Shizuku.addBinderDeadListener(deadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
        }

        onDispose {
            runCatching {
                Shizuku.removeBinderReceivedListener(receivedListener)
                Shizuku.removeBinderDeadListener(deadListener)
                Shizuku.removeRequestPermissionResultListener(permissionListener)
            }
        }
    }

    val appIcon = remember(context) {
        val drawable = context.packageManager.getApplicationIcon(context.packageName)
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 120
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 120
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        bitmap.asImageBitmap()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            bitmap = appIcon,
            contentDescription = stringResource(id = R.string.about_app_logo_desc),
            modifier = Modifier.size(112.dp)
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = stringResource(id = R.string.app_name),
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = stringResource(id = R.string.about_version, versionName, versionCode),
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(28.dp))

        AppUpdatesCard(
            shizukuStatus = shizukuStatus,
            updateState = updateState,
            onRequestShizuku = {
                ShizukuAppUpdater.requestPermission()
                shizukuStatus = ShizukuAppUpdater.getShizukuStatus()
            },
            onCheckUpdates = {
                shizukuStatus = ShizukuAppUpdater.getShizukuStatus()
                updateState = UpdateUiState.Checking
                scope.launch {
                    val result = ShizukuAppUpdater.fetchLatestRelease(versionName)
                    updateState = result.fold(
                        onSuccess = { release ->
                            when {
                                release == null -> UpdateUiState.Error(
                                    context.getString(R.string.about_no_apk_found)
                                )
                                ShizukuAppUpdater.isUpdateAvailable(release.tagName, versionName) ->
                                    UpdateUiState.Available(release)
                                else -> UpdateUiState.UpToDate(release.tagName)
                            }
                        },
                        onFailure = { err ->
                            UpdateUiState.Error(err.message ?: "Failed to check updates")
                        }
                    )
                }
            },
            onSilentInstall = { release ->
                scope.launch {
                    updateState = UpdateUiState.Downloading(release, 0)
                    val downloadResult = ShizukuAppUpdater.downloadApk(context, release) { pct ->
                        updateState = UpdateUiState.Downloading(release, pct)
                    }
                    downloadResult.fold(
                        onSuccess = { apkFile ->
                            updateState = UpdateUiState.Installing
                            val installResult = ShizukuAppUpdater.installApkSilentlyWithShizuku(apkFile)
                            updateState = installResult.fold(
                                onSuccess = {
                                    UpdateUiState.Success(
                                        context.getString(R.string.about_install_success)
                                    )
                                },
                                onFailure = { err ->
                                    UpdateUiState.Error(err.message ?: "Shizuku install failed")
                                }
                            )
                        },
                        onFailure = { err ->
                            updateState = UpdateUiState.Error(err.message ?: "APK download failed")
                        }
                    )
                }
            },
            onOpenReleasePage = { url ->
                ShizukuAppUpdater.openReleaseUrl(context, url)
            }
        )

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = stringResource(id = R.string.about_tagline),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = stringResource(
                id = R.string.about_copyright,
                java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            ),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
        )
    }
}

@Composable
private fun AppUpdatesCard(
    shizukuStatus: ShizukuStatus,
    updateState: UpdateUiState,
    onRequestShizuku: () -> Unit,
    onCheckUpdates: () -> Unit,
    onSilentInstall: (GitHubApkRelease) -> Unit,
    onOpenReleasePage: (String) -> Unit
) {
    val statusColor = when (shizukuStatus) {
        ShizukuStatus.READY -> Color(0xFF1B8A5A)
        ShizukuStatus.PERMISSION_REQUIRED -> Color(0xFFD97706)
        ShizukuStatus.NOT_RUNNING -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusText = when (shizukuStatus) {
        ShizukuStatus.READY -> stringResource(R.string.about_shizuku_ready)
        ShizukuStatus.PERMISSION_REQUIRED -> stringResource(R.string.about_shizuku_permission)
        ShizukuStatus.NOT_RUNNING -> stringResource(R.string.about_shizuku_inactive)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.about_updates_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                    TextButton(onClick = onRequestShizuku) {
                        Text(
                            text = stringResource(R.string.about_shizuku_grant),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = statusColor.copy(alpha = 0.12f)
            ) {
                Text(
                    text = statusText,
                    color = statusColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }

            when (updateState) {
                UpdateUiState.Idle -> Unit
                UpdateUiState.Checking -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.about_checking_updates),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is UpdateUiState.UpToDate -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF1B8A5A),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.about_up_to_date, updateState.tagName),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is UpdateUiState.Available -> {
                    val release = updateState.release
                    val sizeMb = String.format(
                        Locale.US,
                        "%.1f MB",
                        release.apkSizeBytes / (1024f * 1024f)
                    )
                    Text(
                        text = "${stringResource(R.string.about_update_available, release.tagName)} • ${release.apkName} ($sizeMb)",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (shizukuStatus == ShizukuStatus.READY) {
                            Button(
                                onClick = { onSilentInstall(release) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(stringResource(R.string.about_silent_install))
                            }
                        } else {
                            Button(
                                onClick = { onOpenReleasePage(release.htmlUrl) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(stringResource(R.string.about_download_release))
                            }
                        }
                    }
                }
                is UpdateUiState.Downloading -> {
                    Text(
                        text = stringResource(R.string.about_downloading_apk, updateState.progress),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LinearProgressIndicator(
                        progress = { updateState.progress / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                UpdateUiState.Installing -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.about_installing_shizuku),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is UpdateUiState.Success -> {
                    Text(
                        text = updateState.message,
                        fontSize = 13.sp,
                        color = Color(0xFF1B8A5A),
                        fontWeight = FontWeight.Medium
                    )
                }
                is UpdateUiState.Error -> {
                    Text(
                        text = updateState.message,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (updateState !is UpdateUiState.Downloading &&
                updateState != UpdateUiState.Installing &&
                updateState != UpdateUiState.Checking
            ) {
                OutlinedButton(
                    onClick = onCheckUpdates,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.about_check_updates))
                }
            }
        }
    }
}
