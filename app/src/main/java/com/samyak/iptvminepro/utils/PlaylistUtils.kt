package com.samyak.iptvminepro.utils

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.graphics.Color
import com.samyak.iptvminepro.model.PlaylistIconOption

object PlaylistUtils {
    val iconOptions: List<PlaylistIconOption> = listOf(
        PlaylistIconOption("playlist", "Playlist", Icons.AutoMirrored.Filled.PlaylistPlay, Color(0xFF26A69A)),
        PlaylistIconOption("movie", "Movies", Icons.Filled.Movie, Color(0xFF5856D6)),
        PlaylistIconOption("tv", "Live TV", Icons.Filled.LiveTv, Color(0xFF007AFF)),
        PlaylistIconOption("star", "Top Picks", Icons.Filled.Star, Color(0xFFFF9500)),
        PlaylistIconOption("bookmark", "Watch Later", Icons.Filled.Bookmark, Color(0xFF34C759)),
        PlaylistIconOption("music", "Music", Icons.Filled.MusicNote, Color(0xFFAF52DE)),
        PlaylistIconOption("gaming", "Gaming", Icons.Filled.SportsEsports, Color(0xFFFF3B30)),
        PlaylistIconOption("folder", "Collection", Icons.Filled.Folder, Color(0xFF00A8E8))
    )

    val defaultIconKey: String
        get() = iconOptions.first().key

    fun resolveIcon(key: String): PlaylistIconOption {
        return iconOptions.firstOrNull { it.key == key } ?: iconOptions.first()
    }

    fun normalizeName(raw: String): String = raw.trim()
}
