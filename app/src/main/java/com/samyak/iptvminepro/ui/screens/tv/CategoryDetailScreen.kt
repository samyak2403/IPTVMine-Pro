package com.samyak.iptvminepro.ui.screens.tv

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.res.stringResource
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.provider.ChannelsProvider
import com.samyak.iptvminepro.provider.FavouriteChannelsRepository
import com.samyak.iptvminepro.ui.components.ChannelCard

@Composable
fun CategoryDetailScreen(
    categoryName: String,
    viewModel: ChannelsProvider = viewModel()
) {
    val channels by viewModel.channels.observeAsState(emptyList())
    val currentPrograms by viewModel.currentPrograms.observeAsState(emptyMap())
    val isLoading by viewModel.isLoading.observeAsState(false)
    val context = androidx.compose.ui.platform.LocalContext.current
    val tvColumns by com.samyak.iptvminepro.ui.screens.settings.GridLayoutPreferenceManager.observeTvColumns(context)
    val favouriteChannels by FavouriteChannelsRepository.observeFavouriteChannels(context)
    val favouriteChannelUrls = remember(favouriteChannels) {
        favouriteChannels.map { it.streamUrl }.toSet()
    }

    val filteredChannels = remember(channels, categoryName) {
        channels.filter { it.category == categoryName }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (filteredChannels.isEmpty() && !isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.msg_no_channels_in_category),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    fontSize = 16.sp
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
                items(filteredChannels) { channel ->
                    val currentProgram = currentPrograms[channel.tvgId]?.title
                    val isFav = channel.streamUrl in favouriteChannelUrls
                    ChannelCard(
                        channel = channel,
                        currentProgram = currentProgram,
                        isFavourite = isFav,
                        onFavouriteToggle = {
                            val added = FavouriteChannelsRepository.toggleFavourite(context, channel)
                            Toast.makeText(
                                context,
                                if (added) "Added to Favourites" else "Removed from Favourites",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onClick = {
                            com.samyak.iptvminepro.provider.RecentChannelsRepository.launchChannelPlayer(
                                context,
                                channel,
                                currentProgram = currentProgram
                            )
                        }
                    )
                }
            }
        }

        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
