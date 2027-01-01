package com.samyak.iptvminepro.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.model.UserPlaylist
import com.samyak.iptvminepro.provider.FavouriteChannelsRepository
import com.samyak.iptvminepro.provider.FavouritesRepository
import com.samyak.iptvminepro.provider.PlaylistRepository
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.iptvminepro.utils.PlaylistUtils

@Composable
fun PlaylistScreen(
    onNavigateToFavourites: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scrollState = rememberScrollState()
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val isDarkSurface = isBlackTheme || isDarkTheme
    val reducedMotion = rememberReducedMotionEnabled()

    var favouritesCount by remember {
        mutableIntStateOf(
            FavouritesRepository.getFavourites(context).size +
                FavouriteChannelsRepository.getFavouriteChannels(context).size
        )
    }
    var playlists by remember {
        mutableStateOf(PlaylistRepository.getPlaylists(context))
    }
    var showCreateDialog by remember { mutableStateOf(false) }
    var playlistToDelete by remember { mutableStateOf<UserPlaylist?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                favouritesCount = FavouritesRepository.getFavourites(context).size +
                    FavouriteChannelsRepository.getFavouriteChannels(context).size
                playlists = PlaylistRepository.getPlaylists(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            SettingsSection(title = stringResource(id = R.string.setting_playlist)) {
                SettingsNavigationCard(
                    title = stringResource(id = R.string.setting_favourites),
                    icon = Icons.Filled.Favorite,
                    iconTint = Color(0xFFFF2D55),
                    trailingText = if (favouritesCount > 0) "$favouritesCount" else null,
                    cardBackground = cardBackground,
                    cardBorderColor = cardBorderColor,
                    isBlackTheme = isDarkSurface,
                    reducedMotion = reducedMotion,
                    onClick = onNavigateToFavourites
                )
            }

            if (playlists.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                SettingsSection(title = stringResource(id = R.string.playlist_section_my_playlists)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        playlists.forEach { playlist ->
                            val iconOption = PlaylistUtils.resolveIcon(playlist.iconKey)
                            SettingsNavigationCard(
                                title = playlist.name,
                                icon = iconOption.icon,
                                iconTint = iconOption.tint,
                                cardBackground = cardBackground,
                                cardBorderColor = cardBorderColor,
                                isBlackTheme = isDarkSurface,
                                reducedMotion = reducedMotion,
                                onClick = { playlistToDelete = playlist }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(96.dp))
        }

        ExtendedFloatingActionButton(
            onClick = { showCreateDialog = true },
            icon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                    contentDescription = null
                )
            },
            text = {
                Text(
                    text = stringResource(id = R.string.playlist_create_button),
                    fontWeight = FontWeight.SemiBold
                )
            },
            containerColor = Color(0xFF26A69A),
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(16.dp)
        )
    }

    if (showCreateDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, iconKey ->
                PlaylistRepository.createPlaylist(context, name, iconKey)
                playlists = PlaylistRepository.getPlaylists(context)
                showCreateDialog = false
            }
        )
    }

    playlistToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { playlistToDelete = null },
            title = { Text(stringResource(id = R.string.playlist_delete_dialog_title)) },
            text = { Text("Remove \"${target.name}\" from your playlists?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        PlaylistRepository.deletePlaylist(context, target.id)
                        playlists = PlaylistRepository.getPlaylists(context)
                        playlistToDelete = null
                    }
                ) {
                    Text(
                        text = stringResource(id = R.string.playlist_delete_action),
                        color = Color(0xFFFF3B30),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { playlistToDelete = null }) {
                    Text(stringResource(id = android.R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, iconKey: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedIconKey by remember { mutableStateOf(PlaylistUtils.defaultIconKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                contentDescription = null,
                tint = Color(0xFF26A69A)
            )
        },
        title = {
            Text(
                text = stringResource(id = R.string.playlist_create_dialog_title),
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(id = R.string.playlist_name_label)) },
                    placeholder = { Text(stringResource(id = R.string.playlist_name_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(id = R.string.playlist_choose_icon),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PlaylistUtils.iconOptions.chunked(4).forEach { rowOptions ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowOptions.forEach { option ->
                                val isSelected = option.key == selectedIconKey
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (isSelected) option.tint
                                            else option.tint.copy(alpha = 0.14f)
                                        )
                                        .then(
                                            if (isSelected) {
                                                Modifier.border(
                                                    width = 2.dp,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    shape = RoundedCornerShape(12.dp)
                                                )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clickable { selectedIconKey = option.key },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = option.icon,
                                        contentDescription = option.label,
                                        tint = if (isSelected) Color.White else option.tint,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, selectedIconKey) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26A69A))
            ) {
                Text(stringResource(id = R.string.playlist_create_action), color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = android.R.string.cancel))
            }
        }
    )
}
