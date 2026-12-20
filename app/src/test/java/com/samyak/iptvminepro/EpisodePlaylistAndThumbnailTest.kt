package com.samyak.iptvminepro

import com.google.gson.JsonParser
import com.samyak.iptvminepro.model.VegaDirectLink
import com.samyak.iptvminepro.model.VegaLink
import com.samyak.iptvminepro.ui.screens.movies.buildDirectEpisodePlaylist
import com.samyak.iptvminepro.ui.screens.movies.buildEpisodePlaylist
import com.samyak.iptvminepro.ui.screens.movies.enrichEpisodePlaylist
import com.samyak.iptvminepro.utils.EpisodeMetadata
import com.samyak.iptvminepro.utils.EpisodeThumbnailResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodePlaylistAndThumbnailTest {

    @Test
    fun `parseCinemetaEpisodes and parseTvMazeEpisodes extract thumbnails titles and descriptions`() {
        val cinemetaJson = JsonParser.parseString(
            """
            {
              "meta": {
                "videos": [
                  {
                    "season": 1,
                    "episode": 1,
                    "name": "Pilot",
                    "overview": "First episode synopsis.",
                    "thumbnail": "https://img.example.com/s1e1.jpg"
                  }
                ]
              }
            }
            """.trimIndent()
        ).asJsonObject

        val cinemetaParsed = EpisodeThumbnailResolver.parseCinemetaEpisodes(cinemetaJson)
        val cEp = cinemetaParsed[1 to 1]
        assertEquals("https://img.example.com/s1e1.jpg", cEp?.thumbnailUrl)
        assertEquals("Pilot", cEp?.title)
        assertEquals("First episode synopsis.", cEp?.description)

        val tvmazeJson = JsonParser.parseString(
            """
            {
              "_embedded": {
                "episodes": [
                  {
                    "season": 1,
                    "number": 2,
                    "name": "The Second",
                    "summary": "<p>Two heroes <b>collide</b>.</p>",
                    "image": { "medium": "https://img.example.com/tvmaze_s1e2.jpg" }
                  }
                ]
              }
            }
            """.trimIndent()
        ).asJsonObject

        val tvmazeParsed = EpisodeThumbnailResolver.parseTvMazeEpisodes(tvmazeJson)
        val tEp = tvmazeParsed[1 to 2]
        assertEquals("https://img.example.com/tvmaze_s1e2.jpg", tEp?.thumbnailUrl)
        assertEquals("The Second", tEp?.title)
        assertEquals("Two heroes collide.", tEp?.description)
    }

    @Test
    fun `buildEpisodePlaylist and buildDirectEpisodePlaylist preserve per-episode thumbs and enrich missing ones`() {
        val metaMap = mapOf(
            (1 to 1) to EpisodeMetadata(
                thumbnailUrl = "https://cdn.example.com/meta_ep1.jpg",
                title = "Ep One Title",
                description = "Ep One Overview"
            ),
            (1 to 2) to EpisodeMetadata(
                thumbnailUrl = "https://cdn.example.com/meta_ep2.jpg",
                title = "Ep Two Title",
                description = "Ep Two Overview"
            )
        )

        val episodes = listOf(
            VegaLink(
                title = "Episode 1",
                episodesLink = "ep1_link",
                image = "https://provider.example.com/ep1_shot.jpg"
            ),
            VegaLink(
                title = "Episode 2",
                episodesLink = "ep2_link",
                image = null
            )
        )

        val playlist = buildEpisodePlaylist(
            episodes = episodes,
            seasonTitle = "Season 1",
            resolveType = { it },
            episodeMetadata = metaMap,
            basePageLink = "https://provider.example.com/show"
        )
        assertEquals("https://provider.example.com/ep1_shot.jpg", playlist[0].thumbnailUrl)
        assertEquals("Ep One Overview", playlist[0].description)
        assertEquals("https://cdn.example.com/meta_ep2.jpg", playlist[1].thumbnailUrl)
        assertEquals("Ep Two Overview", playlist[1].description)

        val unenriched = buildDirectEpisodePlaylist(
            movieTitle = "Show",
            cleanSeasonTitle = "Season 1",
            directLinks = listOf(
                VegaDirectLink(title = "Episode 1", link = "d1", type = "series", image = "/thumbs/e1.jpg"),
                VegaDirectLink(title = "Episode 2", link = "d2", type = "series", image = null)
            ),
            resolveType = { it },
            basePageLink = "https://provider.example.com/show"
        )
        assertEquals("https://provider.example.com/thumbs/e1.jpg", unenriched[0].thumbnailUrl)
        assertNull(unenriched[1].thumbnailUrl)

        val enriched = enrichEpisodePlaylist(unenriched, metaMap, "https://provider.example.com/show")
        assertEquals("https://provider.example.com/thumbs/e1.jpg", enriched[0].thumbnailUrl)
        assertEquals("https://cdn.example.com/meta_ep2.jpg", enriched[1].thumbnailUrl)
        assertEquals("Ep Two Overview", enriched[1].description)
    }
}
