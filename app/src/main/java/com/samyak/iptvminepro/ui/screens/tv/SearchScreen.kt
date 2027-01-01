package com.samyak.iptvminepro.ui.screens.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.res.stringResource
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.model.Channel
import com.samyak.iptvminepro.provider.ChannelsProvider
import com.samyak.iptvminepro.ui.components.CategoryChip
import android.widget.Toast
import com.samyak.iptvminepro.provider.FavouriteChannelsRepository
import com.samyak.iptvminepro.ui.components.ChannelCard
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: ChannelsProvider = viewModel(),
    onChannelClick: (Channel) -> Unit = {},
    onBack: () -> Unit = {}
) {
    val isBlackTheme = LocalIsBlackTheme.current
    val channels by viewModel.filteredChannels.observeAsState(emptyList())
    val currentPrograms by viewModel.currentPrograms.observeAsState(emptyMap())
    val allChannels by viewModel.channels.observeAsState(emptyList())
    val categories by viewModel.categories.observeAsState(emptyList())
    val context = androidx.compose.ui.platform.LocalContext.current
    val tvColumns by com.samyak.iptvminepro.ui.screens.settings.GridLayoutPreferenceManager.observeTvColumns(context)
    val favouriteChannels by FavouriteChannelsRepository.observeFavouriteChannels(context)
    val favouriteChannelUrls = remember(favouriteChannels) {
        favouriteChannels.map { it.streamUrl }.toSet()
    }
    val isLoading by viewModel.isLoading.observeAsState(false)
    val errorMessage by viewModel.error.observeAsState(null)

    var searchQuery by remember { mutableStateOf("") }
    val categoryAll = stringResource(id = R.string.category_all)
    var selectedCategory by remember { mutableStateOf(categoryAll) }

    LaunchedEffect(categoryAll) {
        if (selectedCategory != categoryAll && !categories.contains(selectedCategory)) {
             selectedCategory = categoryAll
        }
    }

    LaunchedEffect(Unit) {
        viewModel.loadIfNeeded()
    }

    LaunchedEffect(searchQuery, selectedCategory, allChannels) {
        viewModel.filterChannelsByQueryAndCategory(searchQuery, selectedCategory)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    TextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { 
                            Text(
                                text = stringResource(id = R.string.placeholder_search_channels),
                                color = Color.White.copy(alpha = 0.7f)
                            ) 
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = Color.White
                        ),
                        singleLine = true
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(id = R.string.desc_back))
                    }
                },
                actions = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = stringResource(id = R.string.desc_clear))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (isBlackTheme) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primary,
                    titleContentColor = if (isBlackTheme) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = if (isBlackTheme) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = if (isBlackTheme) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {

            // Category Chips
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp, horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categories) { category ->
                    CategoryChip(
                        category = category,
                        isSelected = category == selectedCategory,
                        onClick = {
                            selectedCategory = category
                            viewModel.filterChannelsByQueryAndCategory(searchQuery, selectedCategory)
                        }
                    )
                }
            }

            // Content Area
            Box(modifier = Modifier.fillMaxSize()) {
                if (isLoading && channels.isEmpty()) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (!errorMessage.isNullOrEmpty() && channels.isEmpty()) {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(id = R.drawable.undraw_files_missing_ntwe),
                            contentDescription = stringResource(id = R.string.desc_error),
                            modifier = Modifier.size(200.dp).padding(bottom = 16.dp)
                        )
                        Text(
                            text = errorMessage!!,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                } else if (channels.isEmpty() && !isLoading) {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(id = R.drawable.undraw_files_missing_ntwe),
                            contentDescription = stringResource(id = R.string.desc_no_channels),
                            modifier = Modifier.size(200.dp).padding(bottom = 16.dp)
                        )
                        Text(
                            text = stringResource(id = R.string.msg_no_channels),
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(tvColumns),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(channels) { channel ->
                            val isFav = channel.streamUrl in favouriteChannelUrls
                            ChannelCard(
                                channel = channel,
                                currentProgram = currentPrograms[channel.tvgId]?.title,
                                isFavourite = isFav,
                                onFavouriteToggle = {
                                    val added = FavouriteChannelsRepository.toggleFavourite(context, channel)
                                    Toast.makeText(
                                        context,
                                        if (added) "Added to Favourites" else "Removed from Favourites",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onClick = { onChannelClick(channel) }
                            )
                        }
                    }
                }
                
                // Overlay loading indicator for background fetches
                if (isLoading && channels.isNotEmpty()) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
