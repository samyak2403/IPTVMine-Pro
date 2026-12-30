package com.samyak.iptvminepro.ui.screens.provider

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.model.Provider
import com.samyak.iptvminepro.model.ProviderType
import com.samyak.iptvminepro.provider.ChannelsProvider
import com.samyak.iptvminepro.provider.ProviderRepository
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.iptvminepro.utils.ProviderLabelResolver
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderListScreen(
    viewModel: ChannelsProvider = viewModel(),
    onNavigateBack: () -> Unit,
    onAddProvider: () -> Unit,
    onProviderClick: (Provider) -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val repository = remember { ProviderRepository(context) }
    val providers by viewModel.providers.observeAsState(emptyList())
    var editingProvider by remember { mutableStateOf<Provider?>(null) }
    val providerChannelCounts by viewModel.providerChannelCounts.observeAsState(emptyMap())
    val isLoading by viewModel.isLoading.observeAsState(false)

    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current

    if (editingProvider != null) {
        AddProviderScreen(
            onProviderAdded = { _ ->
                editingProvider = null
                viewModel.fetchM3UFile(forceRefresh = true)
            },
            onNavigateBack = { editingProvider = null },
            editUrl = editingProvider!!.url
        )
    } else {
        val fabInteraction = remember { MutableInteractionSource() }
        val isFabPressed by fabInteraction.collectIsPressedAsState()
        val fabScale by animateFloatAsState(
            targetValue = if (isFabPressed) 0.94f else 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessHigh
            ),
            label = "providerFabScale"
        )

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
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAddProvider()
                    },
                    interactionSource = fabInteraction,
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                    modifier = Modifier.graphicsLayer {
                        scaleX = fabScale
                        scaleY = fabScale
                    }
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(id = R.string.desc_add_provider)
                    )
                }
            }
        ) { paddingValues ->
            if (providers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.size(60.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Layers,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(id = R.string.msg_no_providers),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Add an M3U playlist or Vega extension repository to get started.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        FilledTonalButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onAddProvider()
                            },
                            shape = RoundedCornerShape(50)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(id = R.string.desc_add_provider),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            } else {
                val activeCount = providers.count { it.isActive }
                val totalChannels = providerChannelCounts.values.sum()

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Apple-style Summary Header with two tabular-figure metric tiles
                    item(key = "provider_summary") {
                        ProviderSummaryCard(
                            activeCount = activeCount,
                            totalCount = providers.size,
                            totalChannels = totalChannels,
                            isBlackTheme = isBlackTheme,
                            isDarkTheme = isDarkTheme
                        )
                    }

                    items(providers, key = { it.url }) { provider ->
                        val channelCount = if (provider.isActive) {
                            providerChannelCounts[provider.url] ?: provider.channelCount
                        } else {
                            provider.channelCount
                        }
                        val statusText = when {
                            provider.safeType == ProviderType.VEGA -> "VOD Scraper"
                            provider.safeType == ProviderType.VIDEO -> "Direct Video"
                            provider.isActive && channelCount == 0 && isLoading -> stringResource(id = R.string.loading)
                            else -> stringResource(id = R.string.total_channels_count, channelCount)
                        }

                        ProviderCard(
                            provider = provider,
                            statusText = statusText,
                            isBlackTheme = isBlackTheme,
                            isDarkTheme = isDarkTheme,
                            onCardClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onProviderClick(provider)
                            },
                            onToggleActive = { isChecked ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                repository.updateProvider(provider.copy(isActive = isChecked))
                                viewModel.refreshProviders()
                                viewModel.fetchM3UFile(forceRefresh = true)
                            },
                            onCopyUrl = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                clipboard.setText(AnnotatedString(provider.url))
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar(
                                        message = "Copied ${provider.title} URL",
                                        duration = SnackbarDuration.Short
                                    )
                                }
                            },
                            onEdit = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                editingProvider = provider
                            },
                            onDelete = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                repository.removeProvider(provider.url)
                                viewModel.refreshProviders()
                                viewModel.fetchM3UFile(forceRefresh = true)
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    val result = snackbarHostState.showSnackbar(
                                        message = "Removed ${provider.title}",
                                        actionLabel = "Undo",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        repository.addProvider(provider)
                                        viewModel.refreshProviders()
                                        viewModel.fetchM3UFile(forceRefresh = true)
                                    }
                                }
                            },
                            modifier = Modifier.animateItem(
                                fadeInSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                placementSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                ),
                                fadeOutSpec = spring(stiffness = Spring.StiffnessMediumLow)
                            )
                        )
                    }

                    // Bottom clearance for circular FAB
                    item(key = "bottom_spacer") {
                        Spacer(modifier = Modifier.height(72.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderSummaryCard(
    activeCount: Int,
    totalCount: Int,
    totalChannels: Int,
    isBlackTheme: Boolean,
    isDarkTheme: Boolean
) {
    val cardColor = when {
        isBlackTheme -> Color(0xFF111114)
        isDarkTheme -> MaterialTheme.colorScheme.surface
        else -> Color.White
    }
    val borderColor = when {
        isBlackTheme -> Color.White.copy(alpha = 0.08f)
        isDarkTheme -> Color.White.copy(alpha = 0.09f)
        else -> Color(0xFFE2E8F0)
    }
    val tileColor = when {
        isBlackTheme -> Color(0xFF19191F)
        isDarkTheme -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        else -> Color(0xFFF3F5F8)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardColor,
        border = BorderStroke(0.75.dp, borderColor),
        shadowElevation = if (isBlackTheme || isDarkTheme) 0.dp else 1.5.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Layers,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(id = R.string.title_provider_summary),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.1).sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tileColor,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(
                            text = stringResource(id = R.string.label_active_providers).trimEnd(':'),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(id = R.string.active_providers_count, activeCount, totalCount),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (activeCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tileColor,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(
                            text = stringResource(id = R.string.label_total_active_channels).trimEnd(':'),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(id = R.string.total_channels_count, totalChannels),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderCard(
    provider: Provider,
    statusText: String,
    isBlackTheme: Boolean,
    isDarkTheme: Boolean,
    onCardClick: () -> Unit,
    onToggleActive: (Boolean) -> Unit,
    onCopyUrl: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Optimistic switch state: responds instantly on touch-down/tap and re-syncs when LiveData updates
    var isActiveState by remember(provider.url, provider.isActive) {
        mutableStateOf(provider.isActive)
    }

    val resolvedLabel = remember(provider.url, provider.safeType) {
        ProviderLabelResolver.resolve(provider.url, provider.safeType)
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
    val borderColor by animateColorAsState(
        targetValue = when {
            isActiveState -> MaterialTheme.colorScheme.primary.copy(alpha = if (isBlackTheme || isDarkTheme) 0.34f else 0.28f)
            isBlackTheme -> Color.White.copy(alpha = 0.08f)
            isDarkTheme -> Color.White.copy(alpha = 0.09f)
            else -> Color(0xFFE2E8F0)
        },
        label = "providerCardBorder"
    )

    val editInteraction = remember { MutableInteractionSource() }
    val editPressed by editInteraction.collectIsPressedAsState()
    val editScale by animateFloatAsState(
        targetValue = if (editPressed) 0.92f else 1f,
        animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessHigh),
        label = "editScale"
    )

    val deleteInteraction = remember { MutableInteractionSource() }
    val deletePressed by deleteInteraction.collectIsPressedAsState()
    val deleteScale by animateFloatAsState(
        targetValue = if (deletePressed) 0.92f else 1f,
        animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessHigh),
        label = "deleteScale"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(0.75.dp, borderColor),
        shadowElevation = if (isBlackTheme || isDarkTheme) 0.dp else 1.5.dp,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onCardClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            // Header row: Type Avatar + Name + Badges + iOS-proportion Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(11.dp),
                    color = typeColor.copy(alpha = if (isBlackTheme || isDarkTheme) 0.16f else 0.12f),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = typeIcon,
                            contentDescription = null,
                            tint = typeColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = provider.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        color = if (isActiveState) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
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
                        isActiveState = isChecked
                        onToggleActive(isChecked)
                    }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            HorizontalDivider(
                thickness = 0.5.dp,
                color = if (isBlackTheme || isDarkTheme) {
                    Color.White.copy(alpha = 0.06f)
                } else {
                    Color.Black.copy(alpha = 0.06f)
                }
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Footer row: Full-width single-line URL (tap to copy) + Tactile Edit & Remove buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onCopyUrl)
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy URL",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = provider.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = if (isBlackTheme || isDarkTheme) 0.15f else 0.10f),
                    modifier = Modifier
                        .size(34.dp)
                        .graphicsLayer {
                            scaleX = editScale
                            scaleY = editScale
                        }
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = editInteraction,
                            indication = null,
                            onClick = onEdit
                        )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = stringResource(id = R.string.desc_edit),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.error.copy(alpha = if (isBlackTheme || isDarkTheme) 0.14f else 0.10f),
                    modifier = Modifier
                        .size(34.dp)
                        .graphicsLayer {
                            scaleX = deleteScale
                            scaleY = deleteScale
                        }
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = deleteInteraction,
                            indication = null,
                            onClick = onDelete
                        )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(id = R.string.desc_delete),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProviderToggleSwitch(
    checked: Boolean,
    isDarkSurface: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val trackColor by animateColorAsState(
        targetValue = when {
            checked -> MaterialTheme.colorScheme.primary
            isDarkSurface -> Color(0xFF39393D)
            else -> Color(0xFFD1D1D6)
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "providerSwitchTrack"
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (isPressed) 29.dp else 25.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "providerSwitchThumbWidth"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 50.dp - 2.dp - thumbWidth else 2.dp,
        animationSpec = spring(
            dampingRatio = 0.85f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "providerSwitchThumbOffset"
    )

    Box(
        modifier = Modifier
            .width(50.dp)
            .height(29.dp)
            .clip(CircleShape)
            .background(trackColor)
            .semantics { stateDescription = if (checked) "On" else "Off" }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(thumbWidth)
                .height(25.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}
