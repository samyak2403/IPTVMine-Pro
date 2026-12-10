package com.samyak.iptvminepro.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material3.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.model.Provider
import com.samyak.iptvminepro.model.ProviderType
import com.samyak.iptvminepro.model.VegaProvider
import com.samyak.iptvminepro.provider.ExtensionRepository
import com.samyak.iptvminepro.provider.ProviderRepository
import com.samyak.iptvminepro.provider.VegaProviderRunner
import kotlinx.coroutines.launch

@Composable
fun ExtensionsScreen(
    onNavigateBack: () -> Unit
) {
    ExtensionsScaffold(onNavigateBack = onNavigateBack)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExtensionsScaffold(
    onNavigateBack: () -> Unit,
    topBarActions: @Composable RowScope.(installedCount: Int) -> Unit = {},
    bottomBar: @Composable (installedCount: Int) -> Unit = {}
) {
    val context = LocalContext.current
    val providerRepository = remember { ProviderRepository(context) }
    val extensionRepository = remember { ExtensionRepository.getInstance(context) }
    val runner = remember { VegaProviderRunner(context) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { runner.destroy() } }
    
    var isLoading by remember { mutableStateOf(true) }
    var allExtensions by remember { mutableStateOf<List<VegaProvider>>(emptyList()) }
    var selectedTabIndex by remember { mutableStateOf(0) }
    val tabs = listOf(stringResource(id = R.string.tab_installed), stringResource(id = R.string.tab_available))
    
    var vegaProviders by remember { mutableStateOf<List<Provider>>(emptyList()) }
    var selectedSource by remember { mutableStateOf<Provider?>(null) }
    var isDropdownExpanded by remember { mutableStateOf(false) }
    
    var showSuccessDialog by remember { mutableStateOf(false) }
    var successExtensionName by remember { mutableStateOf("") }
    var reloadTrigger by remember { mutableIntStateOf(0) }

    // Collect reactive flow of installed extensions
    val installedExtensionsState by extensionRepository.installedExtensionsFlow.collectAsState()
    
    val installedExtensions = remember(allExtensions, installedExtensionsState) {
        allExtensions.filter { it.value in installedExtensionsState }
    }
    val installedCount = installedExtensions.size
    val availableExtensions = remember(allExtensions) {
        allExtensions.filter { !it.disabled }
    }

    // Load active VEGA sources (checked in Manage Providers) and preserve user's selected source
    LaunchedEffect(reloadTrigger) {
        val activeProviders = providerRepository.getProviders()
            .filter { it.isActive && it.safeType == ProviderType.VEGA }
        vegaProviders = activeProviders
        val currentUrl = selectedSource?.url
        val resolved = if (currentUrl != null) {
            activeProviders.firstOrNull { it.url == currentUrl }
                ?: providerRepository.getPreferredActiveVegaProvider(activeProviders)
        } else {
            providerRepository.getPreferredActiveVegaProvider(activeProviders)
        }
        selectedSource = resolved
        if (resolved != null && resolved.url != providerRepository.getSelectedVegaProviderUrl()) {
            providerRepository.setSelectedVegaProviderUrl(resolved.url)
        }
    }

    // Load extensions when source changes or user requests reload
    LaunchedEffect(selectedSource, reloadTrigger) {
        val source = selectedSource
        if (source != null) {
            isLoading = true
            val manifestList = mutableListOf<VegaProvider>()
            try {
                val manifest = runner.fetchManifest(source.url)
                manifestList.addAll(manifest)
            } catch (e: Exception) {
                android.util.Log.e("ExtensionsScreen", "Failed to fetch manifest", e)
            }
            val distinctManifest = manifestList.distinctBy { it.value }
            allExtensions = distinctManifest
            
            val installedCount = distinctManifest.count { it.value in installedExtensionsState }
            val availableCount = distinctManifest.count { !it.disabled }
            if (installedCount == 0 && availableCount > 0) {
                selectedTabIndex = 1 // Switch to available tab if none are installed
            }
            isLoading = false
        } else {
            allExtensions = emptyList()
            isLoading = false
        }
    }
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(id = R.string.title_extensions)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.desc_back)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { reloadTrigger++ }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Extensions"
                        )
                    }
                    topBarActions(installedCount)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        bottomBar = { bottomBar(installedCount) }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Provider Source Selector
            if (vegaProviders.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Surface(
                        onClick = { isDropdownExpanded = !isDropdownExpanded },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (isDropdownExpanded) 1.5.dp else 1.dp,
                            color = if (isDropdownExpanded) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Provider Source",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isDropdownExpanded) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = selectedSource?.title ?: "Select Source",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = "Select Provider Source",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.rotate(if (isDropdownExpanded) 180f else 0f)
                            )
                        }
                    }

                    AnimatedVisibility(visible = isDropdownExpanded) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            shadowElevation = 4.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                vegaProviders.forEachIndexed { index, provider ->
                                    val isSelected = selectedSource?.url == provider.url
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedSource = provider
                                                providerRepository.setSelectedVegaProviderUrl(provider.url)
                                                isDropdownExpanded = false
                                            }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = provider.title,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = provider.url,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (isSelected) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    if (index < vegaProviders.lastIndex) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            TabRow(selectedTabIndex = selectedTabIndex) {
                tabs.forEachIndexed { index, title ->
                    val count = if (index == 0) installedExtensions.size else availableExtensions.size
                    Tab(
                        selected = selectedTabIndex == index,
                        onClick = { selectedTabIndex = index },
                        text = { Text(if (count > 0) "$title ($count)" else title) }
                    )
                }
            }
            
            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                val currentData = if (selectedTabIndex == 0) installedExtensions else availableExtensions
                
                if (currentData.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Text(
                                text = when {
                                    vegaProviders.isEmpty() -> "No Vega Providers added yet. Go to Playlists to add a Vega source."
                                    selectedTabIndex == 0 -> "No extensions installed"
                                    else -> "No extensions available"
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (allExtensions.isEmpty() && selectedSource != null) {
                                Button(onClick = { reloadTrigger++ }) {
                                    Text("Retry Loading Extensions")
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(currentData, key = { it.value }) { extension ->
                            val isItemInstalled = extension.value in installedExtensionsState
                            ExtensionItem(
                                extension = extension,
                                isInstalled = isItemInstalled,
                                onAction = { installed ->
                                    extensionRepository.setExtensionInstalled(extension.value, installed)
                                    if (installed) {
                                        successExtensionName = extension.display_name
                                        showSuccessDialog = true
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSuccessDialog) {
        AlertDialog(
            onDismissRequest = { showSuccessDialog = false },
            title = { Text(text = "Extension Installed") },
            text = { Text(text = "$successExtensionName has been installed successfully!") },
            confirmButton = {
                TextButton(onClick = { showSuccessDialog = false }) {
                    Text("OK")
                }
            }
        )
    }
}

@Composable
fun ExtensionItem(
    extension: VegaProvider,
    isInstalled: Boolean,
    onAction: (Boolean) -> Unit
) {
    val isBlackTheme = com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme.current
    val isDarkTheme = com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                isBlackTheme -> Color(0xFF121212)
                isDarkTheme -> MaterialTheme.colorScheme.surface
                else -> Color.White
            }
        ),
        border = when {
            isBlackTheme -> BorderStroke(1.dp, Color(0xFF242424))
            isDarkTheme -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            else -> null
        },
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Extension Logo
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = when {
                    isBlackTheme -> Color(0xFF1E1E1E)
                    isDarkTheme -> MaterialTheme.colorScheme.surfaceVariant
                    else -> Color(0xFFF8FAFC)
                },
                border = BorderStroke(
                    1.dp,
                    when {
                        isBlackTheme -> Color(0xFF2E2E2E)
                        isDarkTheme -> MaterialTheme.colorScheme.outline
                        else -> Color(0xFFE2E8F0)
                    }
                ),
                modifier = Modifier.size(48.dp)
            ) {
                val iconUrl = remember(extension.icon) {
                    val raw = extension.icon.trim()
                    when {
                        raw.isBlank() -> ""
                        raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true) -> raw
                        raw.startsWith("//") -> "https:$raw"
                        else -> raw
                    }
                }

                if (iconUrl.isNotBlank()) {
                    SubcomposeAsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(iconUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = "${extension.display_name} logo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp)),
                        loading = {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        },
                        error = {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Extension,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Extension,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = extension.display_name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isInstalled) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Installed",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "v${extension.version} • ${extension.type}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = { onAction(!isInstalled) },
                colors = IconButtonDefaults.iconButtonColors(
                    contentColor = if (isInstalled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            ) {
                Icon(
                    imageVector = if (isInstalled) Icons.Default.Delete else Icons.Default.Download,
                    contentDescription = if (isInstalled) stringResource(id = R.string.btn_uninstall) else stringResource(id = R.string.btn_install)
                )
            }
        }
    }
}
