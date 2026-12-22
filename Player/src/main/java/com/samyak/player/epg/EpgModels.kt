package com.samyak.player.epg

/**
 * A single XMLTV `<programme>` entry parsed for a channel.
 */
data class EpgProgramme(
    val channelId: String,
    val title: String,
    val startMs: Long,
    val stopMs: Long,
    val description: String? = null
)
