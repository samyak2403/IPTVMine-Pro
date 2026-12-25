package com.samyak.iptvminepro.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import java.util.UUID

data class UserPlaylist(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val iconKey: String = "playlist",
    val createdAt: Long = System.currentTimeMillis()
)

data class PlaylistIconOption(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val tint: Color
)
