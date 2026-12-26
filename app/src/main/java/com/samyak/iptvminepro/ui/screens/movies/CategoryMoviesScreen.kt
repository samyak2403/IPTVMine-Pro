package com.samyak.iptvminepro.ui.screens.movies

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import com.samyak.iptvminepro.R
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.samyak.iptvminepro.model.VegaPost
import com.samyak.iptvminepro.ui.components.GridShimmerPlaceholder
import com.samyak.iptvminepro.ui.components.MovieCard
import com.samyak.iptvminepro.ui.components.MovieListItem
import com.samyak.iptvminepro.ui.screens.settings.CategoryViewMode
import com.samyak.iptvminepro.ui.screens.settings.GridLayoutPreferenceManager
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.viewmodel.CategoryMoviesViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryMoviesScreen(
    categoryName: String,
    categoryFilter: String,
    providerUrl: String,
    scraperValue: String,
    navController: NavController,
    onMovieClick: (VegaPost) -> Unit
) {
    val isBlackTheme = LocalIsBlackTheme.current
    val context = LocalContext.current
    val movieColumns by GridLayoutPreferenceManager.observeMovieColumns(context)
    val viewMode by GridLayoutPreferenceManager.observeCategoryViewMode(context)
    val isListMode = viewMode == CategoryViewMode.LIST
    var showViewModeDialog by remember { mutableStateOf(false) }

    // ViewModel scoped to this NavBackStackEntry — survives back-nav from MovieDetail
    val viewModel: CategoryMoviesViewModel = viewModel()

    // Trigger initial load; no-op on back-navigation when data is already cached
    LaunchedEffect(Unit) {
        viewModel.initIfNeeded()
    }

    // Collect state from ViewModel
    val movies by viewModel.movies.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val hasMore by viewModel.hasMore.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val isSearchActive by viewModel.isSearchActive.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()

    // Show error as Toast
    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearError()
        }
    }

    // Grid scroll state at composable top level — preserves scroll position across back-nav
    val gridState = rememberLazyGridState()

    // Infinite scroll trigger
    val shouldLoadMore = remember {
        derivedStateOf {
            val lastVisibleItem = gridState.layoutInfo.visibleItemsInfo.lastOrNull()
                ?: return@derivedStateOf false
            lastVisibleItem.index >= gridState.layoutInfo.totalItemsCount - 6
        }
    }

    LaunchedEffect(shouldLoadMore.value, movies.size, isLoading, hasMore) {
        if (shouldLoadMore.value && hasMore && !isLoading && movies.isNotEmpty()) {
            viewModel.loadMovies(true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (isSearchActive) {
                        TextField(
                            value = searchQuery,
                            onValueChange = { viewModel.setSearchQuery(it) },
                            placeholder = { Text("Search in $categoryName...", color = Color.White.copy(alpha = 0.6f)) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                cursorColor = Color.White
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { viewModel.submitSearch() }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(categoryName, fontWeight = FontWeight.Bold)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    if (isSearchActive) {
                        IconButton(onClick = {
                            if (searchQuery.isNotEmpty()) {
                                viewModel.clearSearchQuery()
                            } else {
                                viewModel.deactivateSearch()
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close Search"
                            )
                        }
                    } else {
                        IconButton(onClick = { viewModel.activateSearch() }) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_search),
                                contentDescription = "Search"
                            )
                        }
                        IconButton(onClick = { showViewModeDialog = true }) {
                            Icon(
                                painter = painterResource(
                                    id = if (isListMode) R.drawable.ic_list else R.drawable.ic_category
                                ),
                                contentDescription = "View Mode"
                            )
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
        },
        content = { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background)
            ) {
                if (movies.isEmpty() && !isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No movies or shows found",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 16.sp
                        )
                    }
                } else if (movies.isEmpty() && isLoading) {
                    // Initial load: show shimmer skeleton grid instead of a plain spinner
                    GridShimmerPlaceholder(
                        modifier = Modifier.fillMaxSize(),
                        columns = if (isListMode) 1 else movieColumns,
                        rows = 5
                    )
                } else {
                    val isLandscapeGrid = com.samyak.iptvminepro.ui.components.CardAspectRatioCache.isLandscapeList(movies)
                    val effectiveColumns = if (isLandscapeGrid) minOf(movieColumns, 2) else movieColumns
                    val displayColumns = if (isListMode) 1 else effectiveColumns
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(displayColumns),
                        state = gridState,
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(if (isListMode) 12.dp else 16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(movies) { _, movie ->
                            if (isListMode) {
                                MovieListItem(
                                    movie = movie,
                                    onClick = { onMovieClick(movie) }
                                )
                            } else {
                                MovieCard(
                                    movie = movie,
                                    onClick = { onMovieClick(movie) }
                                )
                            }
                        }

                        if (isLoading && movies.isNotEmpty()) {
                            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(displayColumns) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = Color(0xFF26A69A),
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    )

    if (showViewModeDialog) {
        AlertDialog(
            onDismissRequest = { showViewModeDialog = false },
            title = {
                Text(
                    text = "View Mode",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ViewModeOptionRow(
                        label = "List",
                        painter = painterResource(id = R.drawable.ic_list),
                        selected = isListMode,
                        onClick = {
                            GridLayoutPreferenceManager.setCategoryViewMode(context, CategoryViewMode.LIST)
                            showViewModeDialog = false
                        }
                    )
                    ViewModeOptionRow(
                        label = "Grid",
                        painter = painterResource(id = R.drawable.ic_category),
                        selected = !isListMode,
                        onClick = {
                            GridLayoutPreferenceManager.setCategoryViewMode(context, CategoryViewMode.GRID)
                            showViewModeDialog = false
                        }
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showViewModeDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ViewModeOptionRow(
    label: String,
    painter: Painter,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        } else {
            Color.Transparent
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painter,
                contentDescription = null,
                tint = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f)
            )
            RadioButton(
                selected = selected,
                onClick = null
            )
        }
    }
}
