package com.samyak.player.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VegaEpisodeHelperTest {

    @Test
    fun `parseEpisodeLinksJson ignores literal JSON null episodesLink and supports directLinks`() {
        val raw = """
            [
              {
                "title": "Season 1",
                "episodesLink": null,
                "directLinks": [
                  {
                    "title": "Episode 1",
                    "link": "https://stream.example.com/ep1",
                    "type": "series"
                  }
                ]
              },
              {
                "name": "Episode 2 - Download Link",
                "episodeLink": "https://stream.example.com/ep2",
                "season": 1,
                "episode": 2
              }
            ]
        """.trimIndent()

        val links = VegaEpisodeHelper.parseEpisodeLinksJson(raw)
        assertEquals(2, links.size)
        assertNull(links[0].episodesLink)
        assertEquals(1, links[0].directLinks?.size)
        assertEquals("https://stream.example.com/ep1", links[0].directLinks?.first()?.link)

        assertEquals("Episode 2 - Download Link", links[1].title)
        assertEquals("https://stream.example.com/ep2", links[1].episodesLink)
        assertEquals("1", links[1].seasonNumber)
        assertEquals("2", links[1].episodeNumber)
    }

    @Test
    fun `parseEpisodeLinksJson unwraps object container responses`() {
        val raw = """
            {
              "episodes": [
                {
                  "title": "Episode 01",
                  "sourceLink": "https://cdn.example.com/s01e01"
                }
              ]
            }
        """.trimIndent()

        val links = VegaEpisodeHelper.parseEpisodeLinksJson(raw)
        assertEquals(1, links.size)
        assertEquals("Episode 01", links[0].title)
        assertEquals("https://cdn.example.com/s01e01", links[0].episodesLink)
    }

    @Test
    fun `filterRealEpisodes preserves download-titled and Death Note episodes while removing spam`() {
        val titles = listOf(
            "Join our Telegram Channel",
            "Note: Use VPN if blocked",
            "Download Episode 1",
            "Death Note - Ep 02"
        )
        val filtered = VegaEpisodeHelper.filterRealEpisodes(titles) { it }
        assertEquals(listOf("Download Episode 1", "Death Note - Ep 02"), filtered)

        val onlyNoticeEpisodes = listOf("Download Episode 1", "Click here Episode 2")
        assertEquals(onlyNoticeEpisodes, VegaEpisodeHelper.filterRealEpisodes(onlyNoticeEpisodes) { it })
    }

    @Test
    fun `parseEpisodeLinksJson preserves structured object links without dropping episodes`() {
        val raw = """
            [
              {
                "title": "Episode 1",
                "link": {
                  "hubcloud": "https://hubcloud.example.com/ep1",
                  "vegadrive": "https://vegadrive.example.com/ep1"
                }
              },
              {
                "title": "Episode 2",
                "link": "https://hubcloud.example.com/ep2"
              }
            ]
        """.trimIndent()

        val links = VegaEpisodeHelper.parseEpisodeLinksJson(raw)
        assertEquals(2, links.size)
        assertEquals("Episode 1", links[0].title)
        assertEquals("{\"hubcloud\":\"https://hubcloud.example.com/ep1\",\"vegadrive\":\"https://vegadrive.example.com/ep1\"}", links[0].episodesLink)
        assertEquals("Episode 2", links[1].title)
        assertEquals("https://hubcloud.example.com/ep2", links[1].episodesLink)
    }
}
