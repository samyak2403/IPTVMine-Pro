package com.samyak.iptvminepro

import com.google.gson.JsonParser
import com.samyak.iptvminepro.model.FlowchartRow
import com.samyak.iptvminepro.model.VegaPost
import com.samyak.iptvminepro.model.WatchGuideMovie
import com.samyak.iptvminepro.utils.WatchGuideCatalog
import com.samyak.player.WatchHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchGuideCatalogTest {

    @Test
    fun `parseMcuApiGuide groups phases formats multi season series and keeps undated titles`() {
        val moviesJson = """
            {
              "data": [
                {"title": "Iron Man", "release_date": "2008-05-02", "phase": 1, "imdb_id": "tt0371746", "cover_url": "https://c/im1.jpg", "is_mcu": true},
                {"title": "Avengers: Secret Wars", "release_date": "2027-12-17", "phase": 6, "imdb_id": "tt21361444", "cover_url": "https://c/sw.jpg", "is_mcu": true},
                {"title": "Non MCU Film", "release_date": "2005-01-01", "phase": null, "imdb_id": "tt0000001", "is_mcu": false}
              ]
            }
        """.trimIndent()
        val tvJson = """
            {
              "data": [
                {"title": "Loki", "release_date": "2023-10-05", "phase": 5, "season": 2, "imdb_id": "tt9140554", "cover_url": "https://c/loki2.jpg", "is_mcu": true},
                {"title": "VisionQuest", "release_date": "2026-10-13", "phase": 6, "season": 1, "imdb_id": null, "cover_url": "https://c/vq.jpg", "is_mcu": true}
              ]
            }
        """.trimIndent()

        val guide = WatchGuideCatalog.parseMcuApiGuide(
            moviesRoot = JsonParser.parseString(moviesJson).asJsonObject,
            tvRoot = JsonParser.parseString(tvJson).asJsonObject
        )

        assertNotNull(guide)
        guide!!
        assertEquals("mcu", guide.id)
        assertEquals(3, guide.phases.size)
        assertEquals(listOf("Phase One", "Phase Five", "Phase Six"), guide.phases.map { it.title })
        assertEquals(4, guide.totalItems)

        val im1 = guide.phases[0].movies.first()
        assertEquals(WatchGuideCatalog.metahubPoster("tt0371746"), im1.posterUrl)
        assertFalse(im1.isSeries)

        val loki2 = guide.phases[1].movies.first()
        assertEquals("Loki Season 2", loki2.title)
        assertTrue(loki2.isSeries)

        val vq = guide.phases[2].movies.first { it.title == "VisionQuest" }
        assertEquals("https://c/vq.jpg", vq.posterUrl)
        assertTrue(vq.isSeries)
        assertEquals("Continue to Phase 5", guide.phases[0].nextPhaseLabel)
        assertNull(guide.phases[2].nextPhaseLabel)
    }

    @Test
    fun `parseCtmdbCatalog parses preview items and filters invalid rows`() {
        val json = """
            {
              "metas": [
                {"id": "ctmdb.1241", "name": "Harry Potter Collection", "poster": "https://p/hp.jpg", "genres": ["Adventure", "Fantasy"]},
                {"id": "bad.1", "name": "Ignore Me"}
              ]
            }
        """.trimIndent()
        val list = WatchGuideCatalog.parseCtmdbCatalog(JsonParser.parseString(json).asJsonObject)
        assertEquals(1, list.size)
        assertEquals("ctmdb.1241", list[0].id)
        assertEquals("Harry Potter Collection", list[0].title)
        assertEquals("Adventure • Fantasy", list[0].subtitle)
        assertEquals("https://p/hp.jpg", list[0].phases.first().movies.first().posterUrl)
    }

    @Test
    fun `parseCtmdbCollectionIdFromStreams extracts collection id`() {
        val hit = """{"streams": [{"externalUrl": "stremio:///detail/movie/ctmdb.404609"}]}"""
        val miss = """{"streams": [{"externalUrl": "https://example.com"}]}"""
        assertEquals("ctmdb.404609", WatchGuideCatalog.parseCtmdbCollectionIdFromStreams(JsonParser.parseString(hit).asJsonObject))
        assertNull(WatchGuideCatalog.parseCtmdbCollectionIdFromStreams(JsonParser.parseString(miss).asJsonObject))
    }

    @Test
    fun `parseCtmdbCollectionMeta sorts chronologically and rejects single item collections`() {
        val json = """
            {
              "meta": {
                "id": "ctmdb.404609",
                "name": "John Wick Collection",
                "videos": [
                  {"id": "tt4425200", "title": "John Wick: Chapter 2", "released": "2017-02-10T00:00:00.000Z", "episode": 2, "thumbnail": "https://t/2.jpg"},
                  {"id": "tt2911666", "title": "John Wick", "released": "2014-10-24T00:00:00.000Z", "episode": 1, "thumbnail": "https://t/1.jpg"}
                ]
              }
            }
        """.trimIndent()
        val col = WatchGuideCatalog.parseCtmdbCollectionMeta(JsonParser.parseString(json).asJsonObject)
        assertNotNull(col)
        col!!
        assertEquals("ctmdb.404609", col.id)
        assertEquals(2, col.totalItems)
        assertEquals("John Wick", col.phases.first().movies[0].title)
        assertEquals(WatchGuideCatalog.metahubPoster("tt2911666"), col.phases.first().movies[0].posterUrl)
        assertEquals("John Wick: Chapter 2", col.phases.first().movies[1].title)

        val single = """{"meta": {"id": "ctmdb.1", "name": "Solo", "videos": [{"id": "tt1", "title": "Only One"}]}}"""
        assertNull(WatchGuideCatalog.parseCtmdbCollectionMeta(JsonParser.parseString(single).asJsonObject))
    }

    @Test
    fun `partitionIntoPhases handles single phase multi phase and small trailing remainders`() {
        val four = (1..4).map { WatchGuideMovie("M$it", year = "${2000 + it}") }
        val p4 = WatchGuideCatalog.partitionIntoPhases(four)
        assertEquals(1, p4.size)
        assertEquals("Viewing Order", p4[0].title)
        assertNull(p4[0].nextPhaseLabel)

        val twelve = (1..12).map { WatchGuideMovie("M$it", year = "${2000 + it}") }
        val p12 = WatchGuideCatalog.partitionIntoPhases(twelve)
        assertEquals(1, p12.size)

        val twenty = (1..20).map { WatchGuideMovie("M$it", year = "${2000 + it}") }
        val p20 = WatchGuideCatalog.partitionIntoPhases(twenty)
        assertEquals(2, p20.size)
        assertEquals("Phase 1", p20[0].title)
        assertEquals("Continue to Phase 2", p20[0].nextPhaseLabel)
        assertEquals(9, p20[0].movies.size)
        assertEquals(11, p20[1].movies.size)
        assertNull(p20[1].nextPhaseLabel)

        val twentyEight = (1..28).map { WatchGuideMovie("M$it", year = "${2000 + it}") }
        val p28 = WatchGuideCatalog.partitionIntoPhases(twentyEight)
        assertEquals(3, p28.size)
        assertEquals(9, p28[0].movies.size)
        assertEquals(9, p28[1].movies.size)
        assertEquals(10, p28[2].movies.size)
    }

    @Test
    fun `findInitialPhaseIndex locates seed by imdbId or normalized title`() {
        val movies = (1..20).map { WatchGuideMovie("Title $it", imdbId = "tt000$it") }
        val phases = WatchGuideCatalog.partitionIntoPhases(movies)
        assertEquals(0, WatchGuideCatalog.findInitialPhaseIndex(phases, "tt0002", ""))
        assertEquals(1, WatchGuideCatalog.findInitialPhaseIndex(phases, "tt00014", ""))
        assertEquals(1, WatchGuideCatalog.findInitialPhaseIndex(phases, "", "title 15"))
        assertEquals(0, WatchGuideCatalog.findInitialPhaseIndex(phases, "tt99999", "Unknown"))
    }

    @Test
    fun `buildFlowchartRows matches exact 5-row Figma topology for 9 items`() {
        val movies = (1..9).map { WatchGuideMovie(title = "Item $it") }
        val rows = WatchGuideCatalog.buildFlowchartRows(movies)

        assertEquals(5, rows.size)
        assertTrue(rows[0] is FlowchartRow.Centered && (rows[0] as FlowchartRow.Centered).step == 1)
        val row1 = rows[1] as FlowchartRow.PairRow
        assertEquals(2, row1.leftStep)
        assertEquals(3, row1.rightStep)
        assertFalse(row1.rightToLeft)
        val row2 = rows[2] as FlowchartRow.PairRow
        assertEquals(5, row2.leftStep)
        assertEquals(4, row2.rightStep)
        assertTrue(row2.rightToLeft)
        val row3 = rows[3] as FlowchartRow.TripleRow
        assertEquals(6, row3.startStep)
        val row4 = rows[4] as FlowchartRow.Centered
        assertEquals(9, row4.step)
    }

    @Test
    fun `buildFlowchartRows preserves every item for arbitrary sizes`() {
        listOf(0, 1, 2, 4, 6, 7, 11).forEach { count ->
            val movies = (1..count).map { WatchGuideMovie(title = "M$it") }
            val rows = WatchGuideCatalog.buildFlowchartRows(movies)
            val flattened = rows.flatMap { row ->
                when (row) {
                    is FlowchartRow.Centered -> listOf(row.movie.title)
                    is FlowchartRow.PairRow -> listOf(row.left.title, row.right.title)
                    is FlowchartRow.TripleRow -> listOf(row.first.title, row.second.title, row.third.title)
                }
            }.toSet()
            assertEquals("Count mismatch for size=$count", movies.map { it.title }.toSet(), flattened)
        }
    }

    @Test
    fun `buildSearchQueries adds prefix fallback and strips stray punctuation`() {
        assertEquals(
            listOf("Money Heist Korea Joint Economic Area", "Money Heist"),
            WatchGuideCatalog.buildSearchQueries("Money Heist: Korea - Joint Economic Area")
        )
        assertEquals(listOf("Thunderbolts"), WatchGuideCatalog.buildSearchQueries("Thunderbolts*"))
        assertEquals(listOf("What If"), WatchGuideCatalog.buildSearchQueries("What If...? Season 2"))
        assertTrue("Deadpool Wolverine" in WatchGuideCatalog.buildSearchQueries("Deadpool & Wolverine"))
    }

    @Test
    fun `looksLikeSeriesTitle and pickBestProviderMatch handle series preference and reject mismatches`() {
        assertTrue(WatchGuideCatalog.looksLikeSeriesTitle("Loki Season 2 Hindi"))
        assertTrue(WatchGuideCatalog.looksLikeSeriesTitle("Breaking Bad S01-S05 Complete"))
        assertFalse(WatchGuideCatalog.looksLikeSeriesTitle("Iron Man (2008)"))

        val candidates = listOf(
            VegaPost("The Boys (2019)", "https://p/movie", ""),
            VegaPost("The Boys Season 1-4 Dual Audio", "https://p/series", "")
        )
        assertEquals(
            "https://p/series",
            WatchGuideCatalog.pickBestProviderMatch("The Boys", candidates, preferSeries = true)?.link
        )
        assertEquals(
            "https://p/movie",
            WatchGuideCatalog.pickBestProviderMatch("The Boys", candidates, preferSeries = false)?.link
        )
        assertNull(
            WatchGuideCatalog.pickBestProviderMatch(
                "VisionQuest",
                listOf(VegaPost("Unrelated Movie 2025", "https://p/bad", ""))
            )
        )
    }

    @Test
    fun `computePhaseProgress tracks watched ratio links titles and nextUpStep`() {
        val movies = listOf(
            WatchGuideMovie(title = "Iron Man", postLink = "https://p/im1"),
            WatchGuideMovie(title = "The Incredible Hulk", postLink = "https://p/hulk"),
            WatchGuideMovie(title = "Iron Man 2", postLink = "https://p/im2")
        )
        val history = listOf(
            WatchHistoryEntry("Unrelated", "https://p/im1", "", "", "", "", position = 75, duration = 100, lastWatched = 1L),
            WatchHistoryEntry("The Incredible Hulk 2008 Hindi", "https://p/other", "", "", "", "", position = 90_000, duration = 0, lastWatched = 2L),
            WatchHistoryEntry("Iron Man 2", "https://p/im2", "", "", "", "", position = 20, duration = 100, lastWatched = 3L)
        )

        val progress = WatchGuideCatalog.computePhaseProgress(movies, history)
        assertEquals(setOf(1, 2), progress.watchedSteps)
        assertEquals(3, progress.nextUpStep)

        val completeHistory = history + WatchHistoryEntry(
            "Iron Man 2", "https://p/im2", "", "", "", "", position = 95, duration = 100, lastWatched = 4L
        )
        val completeProgress = WatchGuideCatalog.computePhaseProgress(movies, completeHistory)
        assertEquals(setOf(1, 2, 3), completeProgress.watchedSteps)
        assertNull(completeProgress.nextUpStep)
    }
}
