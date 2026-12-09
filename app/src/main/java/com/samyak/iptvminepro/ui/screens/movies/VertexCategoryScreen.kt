package com.samyak.iptvminepro.ui.screens.movies

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.model.VegaPost
import com.samyak.iptvminepro.provider.VertexEngineManager
import com.samyak.iptvminepro.ui.components.GridShimmerPlaceholder
import com.samyak.iptvminepro.ui.components.MovieCard
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.vertex.providerengine.models.MediaPost
import com.vertex.providerengine.provider.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VertexCategoryScreen(
    providerId: String,
    categoryTitle: String,
    categoryFilter: String,
    onNavigateBack: () -> Unit,
    onPostClick: (MediaPost) -> Unit
) {
    val context = LocalContext.current
    val isBlackTheme = LocalIsBlackTheme.current
    val engine = remember { VertexEngineManager.getInstance(context) }

    var provider by remember(providerId) { mutableStateOf<Provider?>(null) }
    var posts by remember(providerId, categoryFilter) { mutableStateOf<List<MediaPost>>(emptyList()) }
    var page by remember(providerId, categoryFilter) { mutableIntStateOf(1) }
    var hasMore by remember(providerId, categoryFilter) { mutableStateOf(true) }
    var isLoading by remember(providerId, categoryFilter) { mutableStateOf(true) }
    var loadTrigger by remember(providerId, categoryFilter) { mutableIntStateOf(0) }

    LaunchedEffect(providerId, categoryFilter, loadTrigger) {
        isLoading = true
        try {
            val activeProvider = withContext(Dispatchers.IO) {
                provider ?: (engine.registry.getById(providerId)
                    ?: engine.configStore.getById(providerId)?.let { engine.registry.registerFromConfig(it) })
            }
            provider = activeProvider
            if (activeProvider == null) {
                hasMore = false
                Toast.makeText(context, "Website provider not found", Toast.LENGTH_SHORT).show()
            } else {
                val res = withContext(Dispatchers.IO) {
                    activeProvider.getPosts(filter = categoryFilter, page = page)
                }
                val newItems = res.data?.items.orEmpty()
                if (res.success) {
                    posts = if (page == 1) newItems else (posts + newItems).distinctBy { it.contentUrl }
                    hasMore = res.data?.hasNextPage == true && newItems.isNotEmpty()
                } else {
                    hasMore = false
                    Toast.makeText(context, res.error?.message ?: "Failed to load items", Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            hasMore = false
            Toast.makeText(context, e.message ?: "Failed to load items", Toast.LENGTH_SHORT).show()
        } finally {
            isLoading = false
        }
    }

    val gridState = rememberLazyGridState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf false
            lastVisible.index >= gridState.layoutInfo.totalItemsCount - 6
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore && hasMore && !isLoading && posts.isNotEmpty()) {
            page += 1
            loadTrigger += 1
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = categoryTitle.ifBlank { "Browse" },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (isBlackTheme) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primary,
                    titleContentColor = if (isBlackTheme) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = if (isBlackTheme) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            when {
                posts.isEmpty() && isLoading -> {
                    GridShimmerPlaceholder(modifier = Modifier.fillMaxSize(), columns = 3, rows = 5)
                }
                posts.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No items found",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 16.sp
                        )
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        state = gridState,
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(posts, key = { idx, post -> "${idx}_${post.contentUrl}" }) { _, post ->
                            MovieCard(
                                movie = VegaPost(
                                    title = post.title,
                                    link = post.contentUrl,
                                    image = post.imageUrl.orEmpty()
                                ),
                                onClick = { onPostClick(post) }
                            )
                        }
                        if (isLoading) {
                            item(span = { GridItemSpan(3) }) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = Color(0xFF26A69A),
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
