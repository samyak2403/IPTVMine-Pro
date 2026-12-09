package com.samyak.iptvminepro.ui.screens.settings

import android.os.Environment
import android.os.StatFs
import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.download.DownloadManager
import com.samyak.iptvminepro.download.DownloadStatus
import com.samyak.iptvminepro.download.DownloadTask
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.player.PlayerActivity
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DownloadsScreen(navController: NavController) {
    val context = LocalContext.current
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkSurface = isBlackTheme || LocalIsDarkTheme.current
    val tasks by DownloadManager.downloadTasks.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    val tabTitles = listOf(
        stringResource(id = R.string.tab_downloading),
        stringResource(id = R.string.tab_downloaded)
    )
    val pagerState = rememberPagerState(pageCount = { tabTitles.size })

    val downloadingTasks = remember(tasks) {
        tasks.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PENDING || it.status == DownloadStatus.FAILED }
            .sortedByDescending { it.addedAt }
    }

    val downloadedTasks = remember(tasks) {
        tasks.filter { it.status == DownloadStatus.COMPLETED }
            .sortedByDescending { it.addedAt }
    }

    val storageStats = remember(tasks.size) {
        readDeviceStorageStats()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AppleSegmentedTabs(
            titles = tabTitles,
            counts = listOf(downloadingTasks.size, downloadedTasks.size),
            selectedIndex = pagerState.currentPage,
            pageOffsetFraction = pagerState.currentPage + pagerState.currentPageOffsetFraction,
            onSelect = { index ->
                coroutineScope.launch {
                    pagerState.animateScrollToPage(
                        page = index,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
            },
            isBlackTheme = isDarkSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                if (page == 0) {
                    if (downloadingTasks.isEmpty()) {
                        EmptyDownloadsState(
                            icon = Icons.Outlined.CloudDownload,
                            message = stringResource(id = R.string.no_downloads_active)
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(downloadingTasks, key = { it.id }) { task ->
                                DownloadingItem(
                                    task = task,
                                    onCancel = { DownloadManager.cancelTask(task.id) },
                                    onRetry = { DownloadManager.retryTask(task.id) }
                                )
                            }
                        }
                    }
                } else {
                    if (downloadedTasks.isEmpty()) {
                        EmptyDownloadsState(
                            icon = Icons.Outlined.DownloadDone,
                            message = stringResource(id = R.string.no_downloads_completed)
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(downloadedTasks, key = { it.id }) { task ->
                                DownloadedItem(
                                    task = task,
                                    onPlay = {
                                        val pathOrUri = task.savePath
                                        if (pathOrUri.startsWith("content://")) {
                                            val uri = android.net.Uri.parse(pathOrUri)
                                            var exists = false
                                            try {
                                                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use {
                                                    exists = true
                                                }
                                            } catch (e: Exception) {}
                                            if (exists) {
                                                PlayerActivity.start(context, task.title, pathOrUri)
                                            } else {
                                                Toast.makeText(context, "File does not exist on storage!", Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            val file = File(pathOrUri)
                                            if (file.exists()) {
                                                val localUri = android.net.Uri.fromFile(file).toString()
                                                PlayerActivity.start(context, task.title, localUri)
                                            } else {
                                                Toast.makeText(context, "File does not exist on storage!", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    onDelete = { DownloadManager.deleteTask(task.id) }
                                )
                            }
                        }
                    }
                }
            }
        }

        StorageUsageBar(
            usedBytes = storageStats.first,
            totalBytes = storageStats.second,
            isBlackTheme = isDarkSurface
        )
    }
}

@Composable
private fun AppleSegmentedTabs(
    titles: List<String>,
    counts: List<Int>,
    selectedIndex: Int,
    pageOffsetFraction: Float,
    onSelect: (Int) -> Unit,
    isBlackTheme: Boolean,
    modifier: Modifier = Modifier
) {
    // Apple UIKit UISegmentedControl neutral fill & thumb contrast
    val trackColor = if (isBlackTheme) Color(0xFF1C1C1E) else Color(0x1F767680)
    val thumbColor = if (isBlackTheme) Color(0xFF3A3A3C) else Color.White

    BoxWithConstraints(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(trackColor)
            .padding(2.dp)
    ) {
        val segmentWidth = maxWidth / titles.size
        val clampedOffset = pageOffsetFraction.coerceIn(0f, (titles.size - 1).toFloat())

        Box(
            modifier = Modifier
                .offset(x = segmentWidth * clampedOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .shadow(
                    elevation = if (isBlackTheme) 0.dp else 2.dp,
                    shape = RoundedCornerShape(7.dp),
                    ambientColor = Color.Black.copy(alpha = 0.08f),
                    spotColor = Color.Black.copy(alpha = 0.12f)
                )
                .clip(RoundedCornerShape(7.dp))
                .background(thumbColor)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            titles.forEachIndexed { index, title ->
                val isSelected = selectedIndex == index
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()
                val pressScale by animateFloatAsState(
                    targetValue = if (isPressed) 0.96f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
                    label = "tabPressScale"
                )
                val count = counts.getOrElse(index) { 0 }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .scale(pressScale)
                        .clip(RoundedCornerShape(7.dp))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onSelect(index) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = title,
                            color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 13.sp,
                            letterSpacing = (-0.1).sp,
                            maxLines = 1
                        )
                        if (count > 0) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (isSelected) Color(0xFF26A69A).copy(alpha = 0.16f)
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "$count",
                                    color = if (isSelected) Color(0xFF26A69A) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDownloadsState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    message: String
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = message,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-0.1).sp
        )
    }
}

@Composable
private fun StorageUsageBar(
    usedBytes: Long,
    totalBytes: Long,
    isBlackTheme: Boolean
) {
    val rawProgress = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "storageProgress"
    )
    val accentColor = when {
        rawProgress >= 0.90f -> Color(0xFFFF3B30)
        rawProgress >= 0.75f -> Color(0xFFFF9500)
        else -> Color(0xFF26A69A)
    }
    val surfaceColor = if (isBlackTheme) Color(0xFF121212) else MaterialTheme.colorScheme.surface
    val dividerColor = if (isBlackTheme) Color(0xFF242424) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val trackColor = if (isBlackTheme) Color(0xFF2C2C2E) else Color(0x1F767680)

    Surface(
        color = surfaceColor,
        border = BorderStroke(0.5.dp, dividerColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Smartphone,
                        contentDescription = null,
                        tint = Color(0xFF0A84FF),
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Storage Usage",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-0.1).sp
                    )
                }

                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.SemiBold)) {
                            append(formatStorageGb(usedBytes))
                        }
                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                            append(" / ${formatStorageGb(totalBytes)}")
                        }
                    },
                    fontSize = 13.sp,
                    letterSpacing = (-0.1).sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Continuous pill bar without Material 3 gap or end-stop dot
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(trackColor)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(accentColor)
                )
            }
        }
    }
}

private fun readDeviceStorageStats(): Pair<Long, Long> {
    return try {
        val statFs = StatFs(Environment.getDataDirectory().path)
        val total = statFs.totalBytes
        val available = statFs.availableBytes
        val used = (total - available).coerceAtLeast(0L)
        used to total
    } catch (_: Exception) {
        0L to 0L
    }
}

private fun formatStorageGb(bytes: Long): String {
    if (bytes <= 0L) return "0 GB"
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gb >= 100.0) {
        String.format(Locale.US, "%.0f GB", gb)
    } else {
        String.format(Locale.US, "%.1f GB", gb)
    }
}

@Composable
fun DownloadingItem(
    task: DownloadTask,
    onCancel: () -> Unit,
    onRetry: () -> Unit
) {
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = when {
                isBlackTheme -> Color(0xFF121212)
                isDarkTheme -> MaterialTheme.colorScheme.surface
                else -> Color.White
            }
        ),
        border = if (isBlackTheme || isDarkTheme) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF242424)) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val statusText = when (task.status) {
                        DownloadStatus.PENDING -> "Queued / Pending"
                        DownloadStatus.FAILED -> "Failed"
                        else -> "Downloading..."
                    }
                    val statusColor = when (task.status) {
                        DownloadStatus.PENDING -> Color(0xFFFFB300)
                        DownloadStatus.FAILED -> Color.Red
                        else -> Color(0xFF26A69A)
                    }
                    Text(
                        text = statusText,
                        color = statusColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (task.status == DownloadStatus.FAILED) {
                        IconButton(onClick = onRetry) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Retry Download",
                                tint = Color(0xFF26A69A)
                            )
                        }
                    }
                    IconButton(onClick = onCancel) {
                        Icon(
                            imageVector = Icons.Filled.Cancel,
                            contentDescription = "Cancel Download",
                            tint = Color.Gray
                        )
                    }
                }
            }

            if (task.status == DownloadStatus.DOWNLOADING) {
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { task.progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF26A69A),
                    trackColor = Color.Gray.copy(alpha = 0.2f)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val pct = (task.progress * 100).toInt()
                    val sizeText = if (task.totalBytes > 0) {
                        "${formatBytes(task.downloadedBytes)} / ${formatBytes(task.totalBytes)}"
                    } else {
                        formatBytes(task.downloadedBytes)
                    }
                    Text(
                        text = sizeText,
                        color = Color.Gray,
                        fontSize = 11.sp
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (task.speed.isNotEmpty()) {
                            Text(
                                text = task.speed,
                                color = Color(0xFF26A69A),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = "$pct%",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DownloadedItem(
    task: DownloadTask,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    var showConfirmDelete by remember { mutableStateOf(false) }

    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = when {
                isBlackTheme -> Color(0xFF121212)
                isDarkTheme -> MaterialTheme.colorScheme.surface
                else -> Color.White
            }
        ),
        border = if (isBlackTheme || isDarkTheme) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF242424)) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                val date = Date(task.addedAt)
                val format = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
                val dateStr = format.format(date)
                val sizeText = if (task.totalBytes > 0) formatBytes(task.totalBytes) else "Completed"
                Text(
                    text = "$sizeText • $dateStr",
                    color = Color.Gray,
                    fontSize = 11.sp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .background(Color(0xFF26A69A).copy(alpha = 0.2f), RoundedCornerShape(18.dp))
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onPlay() }
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Play",
                        tint = Color(0xFF26A69A),
                        modifier = Modifier.size(20.dp)
                    )
                }
                
                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .background(Color.Red.copy(alpha = 0.15f), RoundedCornerShape(18.dp))
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { showConfirmDelete = true }
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Delete",
                        tint = Color.Red,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    if (showConfirmDelete) {
        AlertDialog(
            onDismissRequest = { showConfirmDelete = false },
            title = { Text("Delete Download?", color = Color(0xFF1C1C1E)) },
            text = { Text("Are you sure you want to delete this downloaded video from your storage?", color = Color(0xFF3A3A3C)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirmDelete = false
                        onDelete()
                    }
                ) {
                    Text("Delete", color = Color.Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDelete = false }) {
                    Text("Cancel", color = Color(0xFF26A69A))
                }
            },
            containerColor = Color.White
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt()
    if (digitGroups >= units.size) return "$bytes B"
    return String.format(Locale.US, "%.1f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
}
