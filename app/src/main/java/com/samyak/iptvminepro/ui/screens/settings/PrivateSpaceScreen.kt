package com.samyak.iptvminepro.ui.screens.settings

import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.samyak.slidingbutton.SlideToConfirmButton
import com.samyak.slidingbutton.SlideToConfirmDefaults
import com.samyak.iptvminepro.download.DownloadManager
import com.samyak.iptvminepro.download.DownloadStatus
import com.samyak.iptvminepro.provider.FavouritesRepository
import com.samyak.iptvminepro.provider.PrivateSpaceItem
import com.samyak.iptvminepro.provider.PrivateSpaceItemType
import com.samyak.iptvminepro.provider.PrivateSpaceRepository
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.player.PlayerActivity
import com.samyak.player.WatchHistoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class PrivateSpaceStage {
    LOCKED,
    VAULT,
    SETUP_CREATE_PIN,
    SETUP_RECOVERY
}

private enum class PrivateAddOption(
    val title: String,
    val subtitle: String,
    val tint: Color,
    val icon: ImageVector
) {
    DOWNLOADED_VIDEOS(
        title = "Downloaded Videos",
        subtitle = "Move completed downloads into Private Space",
        tint = Color(0xFF34C759),
        icon = Icons.Filled.Download
    ),
    LOCAL_VIDEO(
        title = "Local Video Files",
        subtitle = "Import a video file from device storage",
        tint = Color(0xFF007AFF),
        icon = Icons.Filled.VideoLibrary
    ),
    FAVOURITES_HISTORY(
        title = "Favourites & Watch History",
        subtitle = "Move items from Favourites or Watch History",
        tint = Color(0xFFFF9500),
        icon = Icons.Filled.History
    ),
    STREAM_URL(
        title = "Private Stream / URL",
        subtitle = "Add a private IPTV channel or stream link",
        tint = Color(0xFF5856D6),
        icon = Icons.Filled.Link
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateSpaceScreen(
    navController: NavController,
    onNavigateToRecovery: () -> Unit,
    startUnlocked: Boolean = false
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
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

    var isPinSet by remember { mutableStateOf(PrivateSpaceRepository.isPinSet(context)) }
    var stage by rememberSaveable {
        mutableStateOf(
            if (isPinSet && !startUnlocked) PrivateSpaceStage.LOCKED else PrivateSpaceStage.VAULT
        )
    }
    var items by remember { mutableStateOf(PrivateSpaceRepository.getItems(context)) }
    var isImporting by remember { mutableStateOf(false) }

    // Setup / PIN state
    var enteredPin by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var createdPinDisplay by remember { mutableStateOf("") }
    var generatedRecoveryCode by remember { mutableStateOf("") }
    var recoverySavedMessage by remember { mutableStateOf<String?>(null) }

    // Add flow state
    var showAddOptionsSheet by remember { mutableStateOf(false) }
    var pendingAddOption by remember { mutableStateOf<PrivateAddOption?>(null) }
    var activePickerOption by remember { mutableStateOf<PrivateAddOption?>(null) }

    val pinShakeOffset = remember { Animatable(0f) }

    fun triggerPinShake() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (reducedMotion) return
        scope.launch {
            for (target in listOf(-18f, 18f, -12f, 12f, -5f, 0f)) {
                pinShakeOffset.animateTo(
                    targetValue = target,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
                )
            }
        }
    }

    val localVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isImporting = true
            val result = withContext(Dispatchers.IO) {
                PrivateSpaceRepository.importLocalVideo(context, uri)
            }
            isImporting = false
            result.onSuccess {
                items = PrivateSpaceRepository.getItems(context)
                Toast.makeText(context, "Added to Private Space", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "Unable to import video", Toast.LENGTH_LONG).show()
            }
        }
    }

    val saveRecoveryAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        if (uri == null || generatedRecoveryCode.isBlank()) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                try {
                    val bytes = PrivateSpaceRepository.buildRecoveryFileContent(generatedRecoveryCode)
                        .toByteArray(Charsets.UTF_8)
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } != null
                } catch (_: Exception) {
                    false
                }
            }
            if (saved) {
                recoverySavedMessage = "Recovery code file saved."
                Toast.makeText(context, "Recovery code file saved", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Failed to save recovery file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun launchAddOption(option: PrivateAddOption) {
        when (option) {
            PrivateAddOption.LOCAL_VIDEO -> localVideoLauncher.launch(arrayOf("video/*"))
            PrivateAddOption.DOWNLOADED_VIDEOS,
            PrivateAddOption.FAVOURITES_HISTORY,
            PrivateAddOption.STREAM_URL -> activePickerOption = option
        }
    }

    BackHandler(enabled = stage == PrivateSpaceStage.SETUP_CREATE_PIN || stage == PrivateSpaceStage.SETUP_RECOVERY) {
        if (stage == PrivateSpaceStage.SETUP_CREATE_PIN) {
            enteredPin = ""
            pinError = null
            pendingAddOption = null
            stage = PrivateSpaceStage.VAULT
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground)
    ) {
        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                } else {
                    fadeIn(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) togetherWith
                        fadeOut(tween(140))
                }
            },
            label = "privateSpaceStage"
        ) { currentStage ->
            when (currentStage) {
                PrivateSpaceStage.LOCKED -> {
                    PinEntryScreen(
                        eyebrow = "Private Space",
                        title = "Enter PIN",
                        subtitle = "Enter your 4-digit PIN to access Private Space",
                        pin = enteredPin,
                        errorMessage = pinError,
                        shakeOffsetPx = pinShakeOffset.value,
                        cardBackground = cardBackground,
                        cardBorderColor = cardBorderColor,
                        isDarkSurface = isDarkSurface,
                        reducedMotion = reducedMotion,
                        onDigit = { digit ->
                            if (enteredPin.length < 4) {
                                pinError = null
                                val next = enteredPin + digit
                                enteredPin = next
                                if (next.length == 4) {
                                    if (PrivateSpaceRepository.verifyPin(context, next)) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        enteredPin = ""
                                        pinError = null
                                        items = PrivateSpaceRepository.getItems(context)
                                        stage = PrivateSpaceStage.VAULT
                                    } else {
                                        enteredPin = ""
                                        pinError = "Incorrect PIN. Try again or recover from Settings."
                                        triggerPinShake()
                                    }
                                }
                            }
                        },
                        onBackspace = {
                            if (enteredPin.isNotEmpty()) {
                                enteredPin = enteredPin.dropLast(1)
                                pinError = null
                            }
                        },
                        footerActionLabel = "Forgot PIN? Recover PIN",
                        onFooterAction = onNavigateToRecovery
                    )
                }

                PrivateSpaceStage.SETUP_CREATE_PIN -> {
                    PinEntryScreen(
                        eyebrow = "Set up your Private Space",
                        title = "Create PIN",
                        subtitle = "This PIN is required to access your Private Space",
                        pin = enteredPin,
                        errorMessage = pinError,
                        shakeOffsetPx = pinShakeOffset.value,
                        cardBackground = cardBackground,
                        cardBorderColor = cardBorderColor,
                        isDarkSurface = isDarkSurface,
                        reducedMotion = reducedMotion,
                        primaryActionLabel = "Set PIN",
                        primaryActionEnabled = enteredPin.length == 4,
                        onPrimaryAction = {
                            if (enteredPin.length == 4) {
                                val pinCopy = enteredPin
                                val code = PrivateSpaceRepository.setupPin(context, pinCopy)
                                isPinSet = true
                                createdPinDisplay = pinCopy
                                generatedRecoveryCode = code
                                recoverySavedMessage = null
                                enteredPin = ""
                                pinError = null
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                stage = PrivateSpaceStage.SETUP_RECOVERY
                            }
                        },
                        onDigit = { digit ->
                            if (enteredPin.length < 4) {
                                pinError = null
                                enteredPin += digit
                            }
                        },
                        onBackspace = {
                            if (enteredPin.isNotEmpty()) {
                                enteredPin = enteredPin.dropLast(1)
                            }
                        },
                        footerActionLabel = "Cancel",
                        onFooterAction = {
                            enteredPin = ""
                            pendingAddOption = null
                            stage = PrivateSpaceStage.VAULT
                        }
                    )
                }

                PrivateSpaceStage.SETUP_RECOVERY -> {
                    PinCreatedRecoveryScreen(
                        pin = createdPinDisplay,
                        recoveryCode = generatedRecoveryCode,
                        savedMessage = recoverySavedMessage,
                        cardBackground = cardBackground,
                        cardBorderColor = cardBorderColor,
                        isDarkSurface = isDarkSurface,
                        onDownloadFile = {
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    PrivateSpaceRepository.saveRecoveryFileToDownloads(context, generatedRecoveryCode)
                                }
                                result.onSuccess { path ->
                                    recoverySavedMessage = "Saved to $path"
                                    Toast.makeText(context, "Recovery file saved to $path", Toast.LENGTH_LONG).show()
                                }.onFailure {
                                    saveRecoveryAsLauncher.launch(PrivateSpaceRepository.RECOVERY_FILE_NAME)
                                }
                            }
                        },
                        onSaveAs = {
                            saveRecoveryAsLauncher.launch(PrivateSpaceRepository.RECOVERY_FILE_NAME)
                        },
                        onContinue = {
                            stage = PrivateSpaceStage.VAULT
                            val pending = pendingAddOption
                            pendingAddOption = null
                            if (pending != null) {
                                launchAddOption(pending)
                            }
                        }
                    )
                }

                PrivateSpaceStage.VAULT -> {
                    PrivateVaultContent(
                        items = items,
                        isPinSet = isPinSet,
                        isImporting = isImporting,
                        isDarkSurface = isDarkSurface,
                        reducedMotion = reducedMotion,
                        onLockClick = {
                            if (isPinSet) {
                                enteredPin = ""
                                pinError = null
                                stage = PrivateSpaceStage.LOCKED
                            }
                        },
                        onOpenItem = { item ->
                            if (item.providerUrl.isNotBlank() && item.scraperValue.isNotBlank()) {
                                val encodedLink = Uri.encode(item.streamUrl)
                                val encodedProvider = Uri.encode(item.providerUrl)
                                val encodedScraper = Uri.encode(item.scraperValue)
                                navController.navigate(
                                    "movie_detail?link=$encodedLink&providerUrl=$encodedProvider&scraperValue=$encodedScraper"
                                )
                            } else {
                                val playUri = item.localFilePath?.let { path ->
                                    val file = java.io.File(path)
                                    if (file.exists()) Uri.fromFile(file).toString() else item.streamUrl
                                } ?: item.streamUrl
                                PlayerActivity.start(context, item.title, playUri)
                            }
                        },
                        onDeleteItem = { item ->
                            PrivateSpaceRepository.removeItem(context, item.id)
                            items = PrivateSpaceRepository.getItems(context)
                            Toast.makeText(context, "Removed from Private Space", Toast.LENGTH_SHORT).show()
                        },
                        onAddClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showAddOptionsSheet = true
                        }
                    )
                }
            }
        }
    }

    // Floating '+' Add Option Picker Sheet
    if (showAddOptionsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAddOptionsSheet = false },
            sheetState = sheetState,
            containerColor = cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Add to Private Space",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (isPinSet) {
                        "Choose what to add privately"
                    } else {
                        "Select an option to set up your Private Space PIN"
                    },
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                )
                Spacer(modifier = Modifier.height(16.dp))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrivateAddOption.entries.forEach { option ->
                        SettingsNavigationCard(
                            title = option.title,
                            subtitle = option.subtitle,
                            icon = option.icon,
                            iconTint = option.tint,
                            cardBackground = if (isDarkSurface) Color(0xFF1F1F23) else Color(0xFFF7F7FA),
                            cardBorderColor = cardBorderColor,
                            isBlackTheme = isDarkSurface,
                            reducedMotion = reducedMotion,
                            onClick = {
                                showAddOptionsSheet = false
                                if (!isPinSet) {
                                    pendingAddOption = option
                                    enteredPin = ""
                                    pinError = null
                                    stage = PrivateSpaceStage.SETUP_CREATE_PIN
                                } else {
                                    launchAddOption(option)
                                }
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    // Downloaded Videos Picker
    if (activePickerOption == PrivateAddOption.DOWNLOADED_VIDEOS) {
        val tasks by DownloadManager.downloadTasks.collectAsState()
        val completed = remember(tasks) {
            tasks.filter { it.status == DownloadStatus.COMPLETED }.sortedByDescending { it.addedAt }
        }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activePickerOption = null },
            sheetState = sheetState,
            containerColor = cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Move Downloaded Video",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Selected videos are moved into Private Space and hidden from Downloads.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                )
                Spacer(modifier = Modifier.height(14.dp))
                if (completed.isEmpty()) {
                    Text(
                        text = "No completed downloads available.",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                    ) {
                        items(completed, key = { it.id }) { task ->
                            SettingsNavigationCard(
                                title = task.title,
                                subtitle = Formatter.formatFileSize(context, task.totalBytes),
                                icon = Icons.Filled.Download,
                                iconTint = Color(0xFF34C759),
                                cardBackground = if (isDarkSurface) Color(0xFF1F1F23) else Color(0xFFF7F7FA),
                                cardBorderColor = cardBorderColor,
                                isBlackTheme = isDarkSurface,
                                reducedMotion = reducedMotion,
                                onClick = {
                                    activePickerOption = null
                                    scope.launch {
                                        isImporting = true
                                        val res = withContext(Dispatchers.IO) {
                                            PrivateSpaceRepository.importDownloadedVideo(context, task)
                                        }
                                        isImporting = false
                                        res.onSuccess {
                                            DownloadManager.deleteTask(task.id)
                                            items = PrivateSpaceRepository.getItems(context)
                                            Toast.makeText(context, "Moved to Private Space", Toast.LENGTH_SHORT).show()
                                        }.onFailure { err ->
                                            Toast.makeText(context, err.message ?: "Failed to move video", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Favourites & Watch History Picker
    if (activePickerOption == PrivateAddOption.FAVOURITES_HISTORY) {
        val favourites = remember { FavouritesRepository.getFavourites(context) }
        val history = remember { WatchHistoryRepository.getWatchHistory(context) }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activePickerOption = null },
            sheetState = sheetState,
            containerColor = cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Move from Favourites or History",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tap an item to move it into Private Space.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                )
                Spacer(modifier = Modifier.height(14.dp))
                if (favourites.isEmpty() && history.isEmpty()) {
                    Text(
                        text = "No Favourites or Watch History items found.",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                    ) {
                        items(favourites, key = { "fav_${it.link}" }) { fav ->
                            SettingsNavigationCard(
                                title = fav.title,
                                subtitle = "Favourite • ${fav.type}",
                                icon = Icons.Filled.Lock,
                                iconTint = Color(0xFFFF2D55),
                                cardBackground = if (isDarkSurface) Color(0xFF1F1F23) else Color(0xFFF7F7FA),
                                cardBorderColor = cardBorderColor,
                                isBlackTheme = isDarkSurface,
                                reducedMotion = reducedMotion,
                                onClick = {
                                    PrivateSpaceRepository.addFromFavourite(context, fav, removeFromFavourites = true)
                                    items = PrivateSpaceRepository.getItems(context)
                                    activePickerOption = null
                                    Toast.makeText(context, "Moved to Private Space", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                        items(history, key = { "hist_${it.link}" }) { entry ->
                            SettingsNavigationCard(
                                title = entry.title.ifBlank { "Watched Video" },
                                subtitle = "Watch History",
                                icon = Icons.Filled.History,
                                iconTint = Color(0xFFFF9500),
                                cardBackground = if (isDarkSurface) Color(0xFF1F1F23) else Color(0xFFF7F7FA),
                                cardBorderColor = cardBorderColor,
                                isBlackTheme = isDarkSurface,
                                reducedMotion = reducedMotion,
                                onClick = {
                                    PrivateSpaceRepository.addFromHistory(context, entry, removeFromHistory = true)
                                    items = PrivateSpaceRepository.getItems(context)
                                    activePickerOption = null
                                    Toast.makeText(context, "Moved to Private Space", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Private Stream / URL Dialog
    if (activePickerOption == PrivateAddOption.STREAM_URL) {
        var titleInput by remember { mutableStateOf("") }
        var urlInput by remember { mutableStateOf("") }
        var urlError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { activePickerOption = null },
            title = { Text("Add Private Stream") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Title (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = {
                            urlInput = it
                            urlError = null
                        },
                        label = { Text("Stream or Playlist URL") },
                        placeholder = { Text("https://...") },
                        singleLine = true,
                        isError = urlError != null,
                        supportingText = urlError?.let { err -> { Text(err) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        PrivateSpaceRepository.addStreamUrl(context, titleInput, urlInput)
                            .onSuccess {
                                items = PrivateSpaceRepository.getItems(context)
                                activePickerOption = null
                                Toast.makeText(context, "Added to Private Space", Toast.LENGTH_SHORT).show()
                            }
                            .onFailure { err ->
                                urlError = err.message ?: "Invalid URL"
                            }
                    }
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { activePickerOption = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PrivateVaultContent(
    items: List<PrivateSpaceItem>,
    isPinSet: Boolean,
    isImporting: Boolean,
    isDarkSurface: Boolean,
    reducedMotion: Boolean,
    onLockClick: () -> Unit,
    onOpenItem: (PrivateSpaceItem) -> Unit,
    onDeleteItem: (PrivateSpaceItem) -> Unit,
    onAddClick: () -> Unit
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val fabScale by animateFloatAsState(
        targetValue = if (!reducedMotion && isPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
        label = "fabScale"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val pillBg = if (isDarkSurface) Color(0xFF1C1C1E) else Color(0xFFE5E5EA).copy(alpha = 0.75f)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .background(pillBg)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isPinSet) Color(0xFF34C759) else Color(0xFFFF9500))
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = if (isPinSet) "PIN Protected • ${items.size} items" else "PIN not set • Tap + to set up",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                    )
                }

                if (isPinSet) {
                    TextButton(onClick = onLockClick) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = "Lock",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Lock", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (isImporting) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Moving into Private Space...",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                    )
                }
            }

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xFF5856D6).copy(alpha = if (isDarkSurface) 0.22f else 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = Color(0xFF5856D6),
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Private Space",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Tap the + button to add downloaded videos, local files, favourites, or private streams.",
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.62f)
                        )
                    }
                }
            } else {
                val movieColumns by GridLayoutPreferenceManager.observeMovieColumns(context)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(movieColumns),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(bottom = 92.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    gridItems(items, key = { it.id }) { item ->
                        PrivateSpaceItemCard(
                            item = item,
                            formattedSize = if (item.sizeBytes > 0L) Formatter.formatFileSize(context, item.sizeBytes) else null,
                            isBlackTheme = isDarkSurface,
                            onOpen = { onOpenItem(item) },
                            onDelete = { onDeleteItem(item) }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onAddClick,
            interactionSource = interactionSource,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(20.dp)
                .scale(fabScale)
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "Add to Private Space"
            )
        }
    }
}

@Composable
private fun PrivateSpaceItemCard(
    item: PrivateSpaceItem,
    formattedSize: String?,
    isBlackTheme: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (isFocused) 1.05f else 1.0f, label = "privateCardScale")

    val (icon, tint) = when (item.type) {
        PrivateSpaceItemType.DOWNLOADED_VIDEO -> Icons.Filled.Download to Color(0xFF34C759)
        PrivateSpaceItemType.LOCAL_VIDEO -> Icons.Filled.VideoLibrary to Color(0xFF007AFF)
        PrivateSpaceItemType.FAVOURITE_OR_HISTORY -> Icons.Filled.History to Color(0xFFFF9500)
        PrivateSpaceItemType.STREAM_URL -> Icons.Filled.Link to Color(0xFF5856D6)
    }

    val resolvedImageUrl = remember(item.imageUrl) {
        val img = item.imageUrl
        if (img.startsWith("//")) "https:$img" else img
    }
    val refererHeader = remember(resolvedImageUrl) {
        try {
            val host = Uri.parse(resolvedImageUrl).host
            if (host != null) {
                val parts = host.split(".")
                if (parts.size >= 2) "https://${parts.takeLast(2).joinToString(".")}/" else "https://$host/"
            } else null
        } catch (_: Exception) {
            null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .onFocusChanged { isFocused = it.isFocused }
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.7f),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isBlackTheme) Color(0xFF121212) else Color(0xFF1D1B26)
            ),
            border = when {
                isFocused -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                isBlackTheme -> BorderStroke(1.dp, Color(0xFF262626))
                else -> null
            },
            elevation = CardDefaults.cardElevation(
                defaultElevation = if (isFocused) 8.dp else 2.dp
            )
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Styled poster fallback for local videos & custom stream URLs without poster artwork
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    tint.copy(alpha = 0.28f),
                                    Color(0xFF1D1B26)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint.copy(alpha = 0.9f),
                        modifier = Modifier.size(34.dp)
                    )
                }

                if (resolvedImageUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(resolvedImageUrl)
                            .apply {
                                addHeader(
                                    "User-Agent",
                                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                                )
                                if (refererHeader != null) {
                                    addHeader("Referer", refererHeader)
                                }
                            }
                            .crossfade(true)
                            .build(),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f))
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Remove",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }

                val badgeText = formattedSize ?: item.type.label
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = item.title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

@Composable
private fun PinEntryScreen(
    eyebrow: String,
    title: String,
    subtitle: String,
    pin: String,
    errorMessage: String?,
    shakeOffsetPx: Float,
    cardBackground: Color,
    cardBorderColor: Color,
    isDarkSurface: Boolean,
    reducedMotion: Boolean,
    primaryActionLabel: String? = null,
    primaryActionEnabled: Boolean = false,
    onPrimaryAction: (() -> Unit)? = null,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    footerActionLabel: String,
    onFooterAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(Color(0xFF5856D6).copy(alpha = if (isDarkSurface) 0.24f else 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = Color(0xFF5856D6),
                modifier = Modifier.size(26.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = eyebrow.uppercase(),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.7.sp,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = title,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(26.dp))

        // 4 PIN indicators
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.offset { IntOffset(shakeOffsetPx.roundToInt(), 0) }
        ) {
            repeat(4) { index ->
                val filled = index < pin.length
                val dotScale by animateFloatAsState(
                    targetValue = if (filled) 1f else 0.45f,
                    animationSpec = if (reducedMotion) tween(100) else spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessHigh
                    ),
                    label = "pinDot$index"
                )
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(cardBackground)
                        .border(
                            width = if (filled) 1.5.dp else 0.8.dp,
                            color = when {
                                errorMessage != null -> MaterialTheme.colorScheme.error
                                filled -> MaterialTheme.colorScheme.primary
                                else -> cardBorderColor
                            },
                            shape = RoundedCornerShape(14.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .scale(dotScale)
                            .clip(CircleShape)
                            .background(
                                if (filled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
                            )
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp),
            contentAlignment = Alignment.Center
        ) {
            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Tactile Apple-style numeric keypad
        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("", "0", "BACK")
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.widthIn(max = 290.dp)
        ) {
            rows.forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.forEach { key ->
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            when (key) {
                                "" -> Spacer(modifier = Modifier.size(66.dp))
                                "BACK" -> KeypadButton(
                                    cardBackground = Color.Transparent,
                                    cardBorderColor = Color.Transparent,
                                    reducedMotion = reducedMotion,
                                    onClick = onBackspace
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Backspace,
                                        contentDescription = "Backspace",
                                        tint = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                else -> KeypadButton(
                                    cardBackground = cardBackground,
                                    cardBorderColor = cardBorderColor,
                                    reducedMotion = reducedMotion,
                                    onClick = { onDigit(key) }
                                ) {
                                    Text(
                                        text = key,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (primaryActionLabel != null && onPrimaryAction != null) {
            Spacer(modifier = Modifier.height(22.dp))
            Button(
                onClick = onPrimaryAction,
                enabled = primaryActionEnabled,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 320.dp)
                    .height(50.dp)
            ) {
                Text(
                    text = primaryActionLabel,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        TextButton(onClick = onFooterAction) {
            Text(
                text = footerActionLabel,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun KeypadButton(
    modifier: Modifier = Modifier,
    cardBackground: Color,
    cardBorderColor: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (!reducedMotion && isPressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
        label = "keypadScale"
    )

    Surface(
        shape = CircleShape,
        color = cardBackground,
        border = if (cardBorderColor != Color.Transparent) BorderStroke(0.5.dp, cardBorderColor) else null,
        modifier = modifier
            .size(66.dp)
            .scale(scale)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            content()
        }
    }
}

@Composable
private fun PinCreatedRecoveryScreen(
    pin: String,
    recoveryCode: String,
    savedMessage: String?,
    cardBackground: Color,
    cardBorderColor: Color,
    isDarkSurface: Boolean,
    onDownloadFile: () -> Unit,
    onSaveAs: () -> Unit,
    onContinue: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF34C759).copy(alpha = if (isDarkSurface) 0.22f else 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = Color(0xFF34C759),
                modifier = Modifier.size(32.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Private Space PIN Set",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Download your recovery code file now to keep access safe.",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        // PIN & Recovery Code summary card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cardBackground,
            border = BorderStroke(0.5.dp, cardBorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Your PIN is: $pin",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "RECOVERY CODE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = recoveryCode,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Note card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFFFF9500).copy(alpha = if (isDarkSurface) 0.16f else 0.10f),
            border = BorderStroke(0.5.dp, Color(0xFFFF9500).copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Note: This recovery code file will be used for PIN recovery in case you forget your PIN. You may recover your PIN from Settings also.",
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                modifier = Modifier.padding(14.dp)
            )
        }

        if (!savedMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = savedMessage,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFF34C759),
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        Button(
            onClick = onDownloadFile,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Download Recovery Code File", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedButton(
            onClick = onSaveAs,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("Save Copy to Another Location", fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }

        Spacer(modifier = Modifier.height(14.dp))

        Button(
            onClick = onContinue,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isDarkSurface) Color(0xFF2C2C2E) else Color(0xFFE5E5EA),
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("Continue to Private Space", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.width(6.dp))
            Icon(Icons.Filled.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun PrivateSpaceRecoveryScreen(
    onNavigateToPrivateSpaceUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val isDarkSurface = isBlackTheme || isDarkTheme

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

    var isPinSet by remember { mutableStateOf(PrivateSpaceRepository.isPinSet(context)) }
    var showLostRecoveryView by rememberSaveable { mutableStateOf(false) }
    var recoveryInput by remember { mutableStateOf("") }
    var recoveredPin by remember { mutableStateOf<String?>(null) }
    var recoveryError by remember { mutableStateOf<String?>(null) }
    var newPinInput by remember { mutableStateOf("") }
    var newRecoveryCode by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = showLostRecoveryView) {
        showLostRecoveryView = false
    }

    val openRecoveryFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val content = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                } catch (_: Exception) {
                    null
                }
            }
            if (content.isNullOrBlank()) {
                recoveryError = "Could not read selected recovery file."
            } else {
                recoveryInput = content
                PrivateSpaceRepository.recoverPin(context, content)
                    .onSuccess { pin ->
                        recoveredPin = pin
                        recoveryError = null
                    }
                    .onFailure { err ->
                        recoveredPin = null
                        recoveryError = err.message ?: "Invalid recovery file"
                    }
            }
        }
    }

    if (showLostRecoveryView && isPinSet) {
        LostRecoveryCodeResetView(
            screenBackground = screenBackground,
            cardBackground = cardBackground,
            cardBorderColor = cardBorderColor,
            isDarkSurface = isDarkSurface,
            onBackToRecovery = { showLostRecoveryView = false },
            onConfirmReset = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        PrivateSpaceRepository.resetPrivateSpace(context)
                    }
                    isPinSet = false
                    showLostRecoveryView = false
                    recoveryInput = ""
                    recoveredPin = null
                    recoveryError = null
                    newPinInput = ""
                    newRecoveryCode = null
                    Toast.makeText(context, "Private Space erased and reset", Toast.LENGTH_LONG).show()
                }
            }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground)
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFFF9500).copy(alpha = if (isDarkSurface) 0.22f else 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Key,
                contentDescription = null,
                tint = Color(0xFFFF9500),
                modifier = Modifier.size(28.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Recover Private Space PIN",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Select your downloaded recovery code file or paste your recovery code below.",
            fontSize = 13.5.sp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        if (!isPinSet) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cardBackground,
                border = BorderStroke(0.5.dp, cardBorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Private Space PIN has not been set up yet.",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = onNavigateToPrivateSpaceUnlocked) {
                        Text("Open Private Space")
                    }
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cardBackground,
                border = BorderStroke(0.5.dp, cardBorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    OutlinedButton(
                        onClick = { openRecoveryFileLauncher.launch(arrayOf("text/plain", "*/*")) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Select Recovery Code File")
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = recoveryInput,
                        onValueChange = {
                            recoveryInput = it
                            recoveryError = null
                        },
                        label = { Text("Or paste Recovery Code") },
                        placeholder = { Text("IPTV-XXXX-XXXX-XXXX") },
                        maxLines = 4,
                        isError = recoveryError != null,
                        supportingText = recoveryError?.let { err -> { Text(err) } },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = {
                            PrivateSpaceRepository.recoverPin(context, recoveryInput)
                                .onSuccess { pin ->
                                    recoveredPin = pin
                                    recoveryError = null
                                }
                                .onFailure { err ->
                                    recoveredPin = null
                                    recoveryError = err.message ?: "Invalid recovery code"
                                }
                        },
                        enabled = recoveryInput.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Recover PIN", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            TextButton(onClick = { showLostRecoveryView = true }) {
                Text(
                    text = "Lost my recovery code?",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.error
                )
            }

            recoveredPin?.let { pin ->
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cardBackground,
                    border = BorderStroke(1.dp, Color(0xFF34C759).copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Your PIN is: $pin",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF34C759)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = onNavigateToPrivateSpaceUnlocked,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open Private Space")
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        OutlinedTextField(
                            value = newPinInput,
                            onValueChange = { raw ->
                                newPinInput = raw.filter { it.isDigit() }.take(4)
                            },
                            label = { Text("Reset to a new 4-digit PIN (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                val nextCode = PrivateSpaceRepository.setupPin(context, newPinInput)
                                recoveredPin = newPinInput
                                newRecoveryCode = nextCode
                                newPinInput = ""
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        PrivateSpaceRepository.saveRecoveryFileToDownloads(context, nextCode)
                                    }
                                }
                                Toast.makeText(context, "New PIN saved & recovery file updated", Toast.LENGTH_LONG).show()
                            },
                            enabled = newPinInput.length == 4,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Update PIN & Download New Recovery File")
                        }
                        newRecoveryCode?.let { code ->
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "New Recovery Code: $code",
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LostRecoveryCodeResetView(
    screenBackground: Color,
    cardBackground: Color,
    cardBorderColor: Color,
    isDarkSurface: Boolean,
    onBackToRecovery: () -> Unit,
    onConfirmReset: () -> Unit
) {
    val acknowledgments = listOf(
        "I lost my Private Space PIN and recovery code file.",
        "I understand all saved videos, favourites, watch history, and streams inside Private Space will be permanently deleted.",
        "I want to erase Private Space and set up a new PIN from scratch."
    )
    var checkedStates by rememberSaveable { mutableStateOf(List(acknowledgments.size) { false }) }
    val allChecked = checkedStates.all { it }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground)
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.error.copy(alpha = if (isDarkSurface) 0.22f else 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(28.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Lost Recovery Code?",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Without your PIN or recovery code file, the only way to regain access is to erase Private Space and start over.",
            fontSize = 13.5.sp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = cardBackground,
            border = BorderStroke(0.5.dp, cardBorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                acknowledgments.forEachIndexed { index, label ->
                    val checked = checkedStates[index]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                checkedStates = checkedStates.toMutableList().also {
                                    it[index] = !checked
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { next ->
                                checkedStates = checkedStates.toMutableList().also {
                                    it[index] = next
                                }
                            }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = label,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        val sliderColors = SlideToConfirmDefaults.colors(
            trackColor = if (isDarkSurface) Color(0xFF3B1518) else Color(0xFFFDECEC),
            progressTrackColor = Color(0xFFB3261E),
            thumbColor = MaterialTheme.colorScheme.error,
            thumbIconColor = Color.White,
            textColor = if (isDarkSurface) Color(0xFFE89A96) else Color(0xFF8C1D18),
            completedTrackColor = Color(0xFF601410),
            completedThumbColor = Color(0xFFF9DEDC),
            completedThumbIconColor = Color(0xFF601410),
            trackBorderColor = if (isDarkSurface) Color(0xFF2B0E11) else Color(0xFFF2B8B5)
        )

        SlideToConfirmButton(
            onSlideComplete = onConfirmReset,
            text = "Slide to Erase & Reset",
            textStyle = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            ),
            enabled = allChecked,
            colors = sliderColors,
            progressGradient = Brush.horizontalGradient(
                listOf(Color(0xFFE25C54), Color(0xFFB3261E))
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))

        TextButton(onClick = onBackToRecovery) {
            Text("Back to PIN Recovery", fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}
