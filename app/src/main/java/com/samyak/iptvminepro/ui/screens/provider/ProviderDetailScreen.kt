package com.samyak.iptvminepro.ui.screens.provider

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.model.Provider
import com.samyak.iptvminepro.model.ProviderType
import com.samyak.iptvminepro.provider.ChannelsProvider
import com.samyak.iptvminepro.provider.ProviderRepository
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.iptvminepro.utils.ProviderLabelResolver
import com.samyak.iptvminepro.utils.ProviderQrCardGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ProviderDetailScreen(
    providerUrl: String,
    viewModel: ChannelsProvider,
    onEditClick: (Provider) -> Unit,
    onEditCallbackRegistered: ((() -> Unit)?) -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val repository = remember { ProviderRepository(context) }
    val providers by viewModel.providers.observeAsState(emptyList())
    val providerChannelCounts by viewModel.providerChannelCounts.observeAsState(emptyMap())
    val isLoading by viewModel.isLoading.observeAsState(false)

    val provider = remember(providers, providerUrl) {
        providers.firstOrNull { it.url == providerUrl }
            ?: repository.getProviders().firstOrNull { it.url == providerUrl }
    }

    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val primaryColor = MaterialTheme.colorScheme.primary

    var isSavingQr by remember { mutableStateOf(false) }

    LaunchedEffect(provider) {
        onEditCallbackRegistered(
            if (provider != null) {
                { onEditClick(provider) }
            } else {
                null
            }
        )
    }
    DisposableEffect(Unit) {
        onDispose { onEditCallbackRegistered(null) }
    }

    val resolvedLabel = remember(provider?.url, provider?.safeType) {
        provider?.let { ProviderLabelResolver.resolve(it.url, it.safeType) }
    }

    val channelCount = if (provider != null && provider.isActive) {
        providerChannelCounts[provider.url] ?: provider.channelCount
    } else {
        provider?.channelCount ?: 0
    }
    val statusText = when {
        provider == null -> ""
        provider.safeType == ProviderType.VEGA -> "VOD Scraper"
        provider.safeType == ProviderType.VIDEO -> "Direct Video"
        provider.isActive && channelCount == 0 && isLoading -> stringResource(id = R.string.loading)
        else -> stringResource(id = R.string.total_channels_count, channelCount)
    }

    fun performSaveQrCard(target: Provider, badgeText: String, typeLabel: String, badgeColorInt: Int, status: String) {
        if (isSavingQr) return
        isSavingQr = true
        val accentInt = primaryColor.toArgb()
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val cardBitmap = ProviderQrCardGenerator.renderQrCardBitmap(
                    context = context,
                    provider = target,
                    badgeText = badgeText,
                    typeLabel = typeLabel,
                    badgeColorInt = badgeColorInt,
                    statusText = status,
                    accentColorInt = accentInt
                )
                try {
                    ProviderQrCardGenerator.saveQrCardToGallery(context, cardBitmap, target.title)
                } finally {
                    cardBitmap.recycle()
                }
            }
            isSavingQr = false
            snackbarHostState.currentSnackbarData?.dismiss()
            if (result.isSuccess) {
                snackbarHostState.showSnackbar(
                    message = "QR card saved to Pictures/IPTVMine Pro",
                    duration = SnackbarDuration.Short
                )
            } else {
                snackbarHostState.showSnackbar(
                    message = "Failed to save QR card: ${result.exceptionOrNull()?.localizedMessage ?: "Unknown error"}",
                    duration = SnackbarDuration.Short
                )
            }
        }
    }

    val storagePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && provider != null && resolvedLabel != null) {
            performSaveQrCard(
                target = provider,
                badgeText = resolvedLabel.badgeText,
                typeLabel = resolvedLabel.displayName,
                badgeColorInt = Color(resolvedLabel.accentHex).toArgb(),
                status = statusText
            )
        } else if (!granted) {
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = "Storage permission is required to save the QR card",
                    duration = SnackbarDuration.Short
                )
            }
        }
    }

    fun onDownloadQrClicked() {
        val current = provider ?: return
        val label = resolvedLabel ?: return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            performSaveQrCard(
                target = current,
                badgeText = label.badgeText,
                typeLabel = label.displayName,
                badgeColorInt = Color(label.accentHex).toArgb(),
                status = statusText
            )
        }
    }

    Scaffold(
        containerColor = when {
            isBlackTheme -> Color.Black
            isDarkTheme -> Color(0xFF0E0E10)
            else -> Color(0xFFF6F7F9)
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = if (isBlackTheme || isDarkTheme) Color(0xFF222228) else Color(0xFF1E293B),
                    contentColor = Color.White,
                    actionColor = MaterialTheme.colorScheme.primary
                )
            }
        }
    ) { paddingValues ->
        if (provider == null || resolvedLabel == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Provider not found",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Scaffold
        }

        val labelColor = Color(resolvedLabel.accentHex)
        val typeColor = when (provider.safeType) {
            ProviderType.IPTV -> Color(0xFF26A69A)
            ProviderType.VEGA -> Color(0xFF8B5CF6)
            ProviderType.VIDEO -> Color(0xFFF59E0B)
        }
        val typeIcon = when (provider.safeType) {
            ProviderType.IPTV -> Icons.Outlined.LiveTv
            ProviderType.VEGA -> Icons.Outlined.Movie
            ProviderType.VIDEO -> Icons.Outlined.PlayCircle
        }
        val cardBg = when {
            isBlackTheme -> Color(0xFF111114)
            isDarkTheme -> MaterialTheme.colorScheme.surface
            else -> Color.White
        }
        val cardBorder = when {
            isBlackTheme -> Color.White.copy(alpha = 0.08f)
            isDarkTheme -> Color.White.copy(alpha = 0.09f)
            else -> Color(0xFFE2E8F0)
        }
        val subtleTileBg = when {
            isBlackTheme -> Color(0xFF19191F)
            isDarkTheme -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            else -> Color(0xFFF3F5F8)
        }

        var isActiveState by remember(provider.url, provider.isActive) {
            mutableStateOf(provider.isActive)
        }
        val infoBorderColor by animateColorAsState(
            targetValue = if (isActiveState) {
                MaterialTheme.colorScheme.primary.copy(alpha = if (isBlackTheme || isDarkTheme) 0.34f else 0.28f)
            } else {
                cardBorder
            },
            label = "detailInfoBorder"
        )

        val qrPayload = remember(provider.title, provider.url, provider.userAgent) {
            ProviderQrCardGenerator.buildPayload(provider)
        }
        val qrBitmap = remember(qrPayload) {
            runCatching {
                ProviderQrCardGenerator.generateQrBitmap(context, qrPayload, 560).asImageBitmap()
            }.getOrNull()
        }

        val downloadInteraction = remember { MutableInteractionSource() }
        val downloadPressed by downloadInteraction.collectIsPressedAsState()
        val downloadScale by animateFloatAsState(
            targetValue = if (downloadPressed) 0.97f else 1f,
            animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessHigh),
            label = "downloadQrScale"
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Provider Info Card (mirrors the Manage Providers card with full details)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cardBg,
                border = BorderStroke(0.75.dp, infoBorderColor),
                shadowElevation = if (isBlackTheme || isDarkTheme) 0.dp else 1.5.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = typeColor.copy(alpha = if (isBlackTheme || isDarkTheme) 0.16f else 0.12f),
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = typeIcon,
                                    contentDescription = null,
                                    tint = typeColor,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = provider.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = labelColor.copy(alpha = if (isBlackTheme || isDarkTheme) 0.18f else 0.12f)
                                ) {
                                    Text(
                                        text = resolvedLabel.badgeText,
                                        color = labelColor,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primary.copy(
                                        alpha = if (isBlackTheme || isDarkTheme) 0.16f else 0.10f
                                    )
                                ) {
                                    Text(
                                        text = statusText,
                                        color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        ProviderToggleSwitch(
                            checked = isActiveState,
                            isDarkSurface = isBlackTheme || isDarkTheme,
                            onCheckedChange = { isChecked ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isActiveState = isChecked
                                repository.updateProvider(provider.copy(isActive = isChecked))
                                viewModel.refreshProviders()
                                viewModel.fetchM3UFile(forceRefresh = true)
                            }
                        )
                    }

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = if (isBlackTheme || isDarkTheme) {
                            Color.White.copy(alpha = 0.06f)
                        } else {
                            Color.Black.copy(alpha = 0.06f)
                        }
                    )

                    // URL row (full text + tap to copy)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = subtleTileBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                clipboard.setText(AnnotatedString(provider.url))
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar(
                                        message = "Copied ${provider.title} URL",
                                        duration = SnackbarDuration.Short
                                    )
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "URL",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = provider.url,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Copy URL",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(16.dp)
                            )
                        }
                    }

                    // Optional User-Agent row
                    val userAgent = provider.userAgent?.trim().orEmpty()
                    if (userAgent.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = subtleTileBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    clipboard.setText(AnnotatedString(userAgent))
                                    scope.launch {
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        snackbarHostState.showSnackbar(
                                            message = "Copied User-Agent",
                                            duration = SnackbarDuration.Short
                                        )
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "USER AGENT",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = userAgent,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy User-Agent",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(16.dp)
                                )
                            }
                        }
                    }

                    // Type & Status tiles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = subtleTileBg,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                Text(
                                    text = "Type",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = resolvedLabel.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = subtleTileBg,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                Text(
                                    text = "Status",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (isActiveState) "Active" else "Inactive",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isActiveState) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // QR Code Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cardBg,
                border = BorderStroke(0.75.dp, cardBorder),
                shadowElevation = if (isBlackTheme || isDarkTheme) 0.dp else 1.5.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.QrCode2,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Provider QR Code",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Scan in Add Provider to share or import",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Always render QR code on a crisp white surface for reliable scanning in dark/AMOLED themes
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                        modifier = Modifier.size(236.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (qrBitmap != null) {
                                Image(
                                    bitmap = qrBitmap,
                                    contentDescription = "QR code for ${provider.title}",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit,
                                    filterQuality = FilterQuality.High
                                )
                            } else {
                                Text(
                                    text = "Unable to generate QR code",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF64748B),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = provider.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${resolvedLabel.badgeText}  ·  $statusText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onDownloadQrClicked() },
                            enabled = !isSavingQr && qrBitmap != null,
                            interactionSource = downloadInteraction,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .graphicsLayer {
                                    scaleX = downloadScale
                                    scaleY = downloadScale
                                }
                        ) {
                            if (isSavingQr) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Saving...", fontWeight = FontWeight.SemiBold)
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Save QR Card", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        FilledTonalButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onEditClick(provider)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = stringResource(id = R.string.desc_edit),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(id = R.string.desc_edit),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
