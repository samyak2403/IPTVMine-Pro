package com.samyak.iptvminepro

import com.samyak.iptvminepro.model.isPlayableMediaUrl
import com.samyak.iptvminepro.utils.TitleUtils
import org.junit.Assert.*
import org.junit.Test

class TitleUtilsAndStreamTest {

    @Test
    fun testTitleCleaningAndSearchExtraction() {
        val raw1 = "Pathaan [Hindi] (2023) 1080p WEB-DL"
        val clean1 = TitleUtils.getSearchableTitle(raw1)
        assertEquals("Pathaan", clean1)

        val raw2 = "Loki Season 2 [Multi Audio]"
        val clean2 = TitleUtils.getSearchableTitle(raw2)
        assertEquals("Loki", clean2)

        val raw3 = "Stranger Things S04 Episode 01 [Dual Audio]"
        val clean3 = TitleUtils.getSearchableTitle(raw3)
        assertEquals("Stranger Things", clean3)

        val raw4 = "Deadpool & Wolverine (2024)"
        val clean4 = TitleUtils.getSearchableTitle(raw4)
        assertEquals("Deadpool & Wolverine", clean4)

        val raw5 = "Money Heist: Part 5 [Hindi-English]"
        val clean5 = TitleUtils.getSearchableTitle(raw5)
        assertEquals("Money Heist", clean5)
    }

    @Test
    fun testIsPlayableMediaUrl() {
        assertTrue(isPlayableMediaUrl("https://example.com/stream.m3u8"))
        assertTrue(isPlayableMediaUrl("https://example.com/video.mp4?token=123"))
        assertTrue(isPlayableMediaUrl("https://example.com/video.mkv#t=10"))
        assertTrue(isPlayableMediaUrl("https://example.com/hls/live/manifest.m3u8"))
        assertTrue(isPlayableMediaUrl("https://pixeldrain.com/api/file/xyz123"))
        assertTrue(isPlayableMediaUrl("https://pixeldrain.dev/api/file/xyz123"))
        assertTrue(isPlayableMediaUrl("https://worker-stream.workers.dev/file"))
        assertTrue(isPlayableMediaUrl("https://pub-cdn.r2.dev/movie.mp4"))
        assertTrue(isPlayableMediaUrl("https://fastdl.beer/dl/video123"))
        assertTrue(isPlayableMediaUrl("https://hubcdn.club/stream/xyz"))
        
        assertFalse(isPlayableMediaUrl("https://officialmoviebox.com/movies/pathaan-detail-r0p639744"))
        assertFalse(isPlayableMediaUrl("https://vegamovies.lease/download/index.html"))
        assertFalse(isPlayableMediaUrl("https://fastdl.beer/embed?download=fd2U60Db2FW879C5rXfjCsl2q"))
        assertFalse(isPlayableMediaUrl("https://hubcdn.club/file/3idccgkMCXyCAKwdRlS7OrKp6"))
        assertFalse(isPlayableMediaUrl(""))
        assertFalse(isPlayableMediaUrl(null))
    }

    @Test
    fun testMojibakeRepairInCleanTitle() {
        assertEquals(
            "Season 2 \u2022 2160p \u2022 WEB-DL \u2022 H265 \u2022 DoVi-HDR",
            TitleUtils.cleanTitle("Season 2 \u00E2\u0080\u00A2 2160p \u00E2\u0080\u00A2 WEB-DL \u00E2\u0080\u00A2 H265 \u00E2\u0080\u00A2 DoVi-HDR")
        )
        assertEquals(
            "Season 1 \u2022 Hindi-English \u2022 480p",
            TitleUtils.cleanTitle("Season 1 â¢ Hindi-English â¢ 480p")
        )
    }

    @Test
    fun testExtractEpisodeBadgeMeta() {
        val stickMeta = TitleUtils.extractEpisodeBadgeMeta(
            episodeTitle = "Episode-05 6.39 GB",
            seasonTitle = "Season 2 â¢ 2160p â¢ WEB-DL â¢ H265 â¢ DoVi-HDR"
        )
        assertEquals("Episode-05", stickMeta.displayTitle)
        assertEquals("2160p", stickMeta.qualityBadge)
        assertEquals("S02", stickMeta.seasonLabel)
        assertEquals("EP 05", stickMeta.episodeLabel)
        assertEquals(2, stickMeta.seasonNumber)
        assertEquals(5, stickMeta.episodeNumber)
        assertEquals("6.39 GB", stickMeta.bottomRightTag)

        val structuredMeta = TitleUtils.extractEpisodeBadgeMeta(
            episodeTitle = "The Sunset Journey",
            seasonTitle = "Season 1",
            rawSeasonNumber = "1",
            rawEpisodeNumber = "4",
            rawDuration = "42:18"
        )
        assertEquals("The Sunset Journey", structuredMeta.displayTitle)
        assertEquals("HD", structuredMeta.qualityBadge)
        assertEquals("S01", structuredMeta.seasonLabel)
        assertEquals("EP 04", structuredMeta.episodeLabel)
        assertEquals("42:18", structuredMeta.bottomRightTag)
    }

    @Test
    fun testNuxtRegexExtractionPattern() {
        val sampleHtml = """
            <!DOCTYPE html>
            <html>
            <head><title>MovieBox</title></head>
            <body>
            <script id="__NUXT_DATA__" type="application/json">
            [{"hasResource":true,"id":"r0p639744","title":"Pathaan"},1]
            </script>
            <div>Page Content</div>
            </body>
            </html>
        """.trimIndent()

        val regex = Regex("""<script[^>]*id="__NUXT_DATA__"[^>]*>([\s\S]*?)<\/script>""", RegexOption.IGNORE_CASE)
        val match = regex.find(sampleHtml)
        assertNotNull(match)
        val extractedJson = match!!.groupValues[1].trim()
        assertTrue(extractedJson.contains("\"hasResource\":true"))
        assertTrue(extractedJson.contains("\"id\":\"r0p639744\""))
    }

    @Test
    fun testVegaRepoJsDelivrMirrorFallback() {
        val sampleRepo = "https://raw.githubusercontent.com/example-org/custom-providers/refs/heads/main"
        val mirror = com.samyak.iptvminepro.provider.VegaProviderRunner.toJsDelivrMirror(sampleRepo)
        assertEquals("https://cdn.jsdelivr.net/gh/example-org/custom-providers@main", mirror)

        val urls = com.samyak.iptvminepro.provider.VegaProviderRunner.buildRepoUrlsFromResolved(sampleRepo)
        assertTrue(urls.contains(sampleRepo))
        assertTrue(urls.contains("https://cdn.jsdelivr.net/gh/example-org/custom-providers@main"))
    }

    @Test
    fun testEpisodeMetadataExtractsActualTitlesAndThumbnails() {
        val cinemetaJson = """
            {
              "meta": {
                "videos": [
                  {
                    "name": "Final Call",
                    "season": 1,
                    "episode": 1,
                    "thumbnail": "https://episodes.metahub.space/tt19854762/1/1/w780.jpg"
                  },
                  {
                    "name": "3 Degrees",
                    "season": 1,
                    "number": 2,
                    "thumbnail": "https://episodes.metahub.space/tt19854762/1/2/w780.jpg"
                  }
                ]
              }
            }
        """.trimIndent()
        val cinemetaRoot = com.google.gson.JsonParser.parseString(cinemetaJson).asJsonObject
        val parsedCinemeta = com.samyak.iptvminepro.utils.EpisodeThumbnailResolver.parseCinemetaEpisodes(cinemetaRoot)
        assertEquals("Final Call", parsedCinemeta[1 to 1]?.title)
        assertEquals("https://episodes.metahub.space/tt19854762/1/1/w780.jpg", parsedCinemeta[1 to 1]?.thumbnailUrl)
        assertEquals("3 Degrees", parsedCinemeta[1 to 2]?.title)

        val tvMazeJson = """
            {
              "_embedded": {
                "episodes": [
                  {
                    "season": 1,
                    "number": 3,
                    "name": "Draw a Blank",
                    "image": { "medium": "https://static.tvmaze.com/uploads/images/medium_landscape/123.jpg" }
                  }
                ]
              }
            }
        """.trimIndent()
        val tvMazeRoot = com.google.gson.JsonParser.parseString(tvMazeJson).asJsonObject
        val parsedTvMaze = com.samyak.iptvminepro.utils.EpisodeThumbnailResolver.parseTvMazeEpisodes(tvMazeRoot)
        assertEquals("Draw a Blank", parsedTvMaze[1 to 3]?.title)
        assertEquals("https://static.tvmaze.com/uploads/images/medium_landscape/123.jpg", parsedTvMaze[1 to 3]?.thumbnailUrl)
    }

    @Test
    fun testTrailerCandidateParsingAndPriority() {
        val json = """
            {
              "meta": {
                "trailerStreams": [
                  { "title": "Teaser", "ytId": "teaser123" },
                  { "title": "Official Trailer", "url": "https://cdn.example.com/trailer.mp4" },
                  { "title": "Panchayat", "ytId": "AHMEtNAZTP4" }
                ],
                "trailers": [
                  { "source": "AHMEtNAZTP4", "type": "Trailer" },
                  { "source": "YLvE3XxZiwE", "type": "Trailer" }
                ]
              }
            }
        """.trimIndent()
        val root = com.google.gson.JsonParser.parseString(json).asJsonObject
        val candidates = com.samyak.iptvminepro.utils.TrailerResolver.parseCinemetaTrailerCandidates(root)

        // Direct playable Official Trailer URL comes first, deduplicating duplicate ytId
        assertEquals(4, candidates.size)
        val first = candidates[0] as com.samyak.iptvminepro.utils.TrailerCandidate.DirectUrl
        assertEquals("https://cdn.example.com/trailer.mp4", first.url)

        val ytIds = candidates.filterIsInstance<com.samyak.iptvminepro.utils.TrailerCandidate.YouTubeId>().map { it.id }
        assertEquals(listOf("AHMEtNAZTP4", "YLvE3XxZiwE", "teaser123"), ytIds)

        assertEquals(720, com.samyak.iptvminepro.utils.TrailerResolver.parseResolutionHeight("720p"))
        assertEquals(1080, com.samyak.iptvminepro.utils.TrailerResolver.parseResolutionHeight("1080p60"))
        assertEquals(0, com.samyak.iptvminepro.utils.TrailerResolver.parseResolutionHeight(null))
    }

    @Test
    fun testDetailBackgroundModeDefaultsAndParsing() {
        assertEquals(
            com.samyak.iptvminepro.ui.screens.settings.DetailBackgroundMode.TRAILER,
            com.samyak.iptvminepro.ui.screens.settings.DetailBackgroundMode.fromKey(null)
        )
        assertEquals(
            com.samyak.iptvminepro.ui.screens.settings.DetailBackgroundMode.TRAILER,
            com.samyak.iptvminepro.ui.screens.settings.DetailBackgroundMode.fromKey("official_trailer")
        )
        assertEquals(
            com.samyak.iptvminepro.ui.screens.settings.DetailBackgroundMode.IMAGE,
            com.samyak.iptvminepro.ui.screens.settings.DetailBackgroundMode.fromKey("image")
        )
    }

    @Test
    fun testPatchCinemetaMetaJsGuardsMetaAndAltType() {
        val driveLikeJs = """
            // uses cinemeta
            function getMeta(type) {
                if("series"===type){
                    return "series";
                }
                return "movie";
            }
        """.trimIndent()
        val patched = com.samyak.iptvminepro.provider.VegaProviderRunner.patchCinemetaMetaJs(driveLikeJs)
        assertTrue(patched.contains("typeof meta !== \"undefined\" && meta"))
        assertFalse(patched.contains("|| (meta &&"))
    }

    @Test
    fun testResumeLabelAndSeasonEpisodeExtraction() {
        // Movie always shows "Resume"
        assertEquals("Resume", TitleUtils.formatResumeLabel(isSeries = false, seasonNumber = null, episodeNumber = null))
        assertEquals("Resume", TitleUtils.formatResumeLabel(isSeries = false, seasonNumber = 1, episodeNumber = 1))

        // Standard "Season X - Episode Y"
        val (s1, e1) = TitleUtils.extractSeasonAndEpisode("Season 1 - Episode 1 (1080p)")
        assertEquals(1, s1)
        assertEquals(1, e1)
        assertEquals("Resume S1 E1", TitleUtils.formatResumeLabel(isSeries = true, seasonNumber = s1, episodeNumber = e1))

        // Compact S02E05 without whitespace
        val (s2, e2) = TitleUtils.extractSeasonAndEpisode("Money.Heist.S02E05.1080p.WEB-DL")
        assertEquals(2, s2)
        assertEquals(5, e2)
        assertEquals("Resume S2 E5", TitleUtils.formatResumeLabel(isSeries = true, seasonNumber = s2, episodeNumber = e2))

        // DirectLink playlist format: "Show - Season 03 [Hindi] (EP 09)"
        val (s3, e3) = TitleUtils.extractSeasonAndEpisode("Stranger Things - Season 03 [Hindi] (EP 09)")
        assertEquals(3, s3)
        assertEquals(9, e3)
        assertEquals("Resume S3 E9", TitleUtils.formatResumeLabel(isSeries = true, seasonNumber = s3, episodeNumber = e3))

        // Bare episode number after season separator: "Season 2 - 04 (V-Cloud)"
        val (s4, e4) = TitleUtils.extractSeasonAndEpisode("Season 2 - 04 (V-Cloud)")
        assertEquals(2, s4)
        assertEquals(4, e4)
        assertEquals("Resume S2 E4", TitleUtils.formatResumeLabel(isSeries = true, seasonNumber = s4, episodeNumber = e4))

        // Single-season series without explicit season number defaults to S1
        val (s5, e5) = TitleUtils.extractSeasonAndEpisode("Complete Series [720p] - Episode 07")
        assertNull(s5)
        assertEquals(7, e5)
        assertEquals("Resume S1 E7", TitleUtils.formatResumeLabel(isSeries = true, seasonNumber = s5, episodeNumber = e5))

        // Quality / file size strings do not false-positive as bare episode numbers
        val (s6, e6) = TitleUtils.extractSeasonAndEpisode("Proxies - 480p [500MB] (V-Cloud)")
        assertNull(s6)
        assertNull(e6)
        assertEquals("Resume", TitleUtils.formatResumeLabel(isSeries = true, seasonNumber = s6, episodeNumber = e6))

        // Raw positive integer parsing for scraper metadata fields
        assertEquals(2, TitleUtils.parsePositiveInt("02"))
        assertNull(TitleUtils.parsePositiveInt("0"))
        assertNull(TitleUtils.parsePositiveInt(null))
    }

    @Test
    fun testSeriesOverallProgressAndNextEpisodeContinueLabels() {
        // Watching EP 1 to 98% (like Dark S1 E1 in screenshot) counts as 1 completed episode
        assertTrue(TitleUtils.isWatchCompleted(position = 3_410_000L, duration = 3_480_000L))
        assertEquals(1.0f, TitleUtils.effectiveEpisodeContribution(3_410_000L, 3_480_000L), 0.0001f)

        // Mid-episode (40%) is not completed and contributes 0.40f
        assertFalse(TitleUtils.isWatchCompleted(position = 1_200_000L, duration = 3_000_000L))
        assertEquals(0.40f, TitleUtils.effectiveEpisodeContribution(1_200_000L, 3_000_000L), 0.0001f)

        // Short 10-second clip watched for 1 second must NOT prematurely mark completed
        assertFalse(TitleUtils.isWatchCompleted(position = 1_000L, duration = 10_000L))

        // 10-episode single season (with multiple quality mirrors deduplicated to season 1):
        // watching full EP 1 = 10% (0.10f), NOT 98%
        val singleSeasonTotal = TitleUtils.estimateTotalSeriesEpisodes(
            availableSeasons = setOf(1),
            loadedCountBySeason = mapOf(1 to 10),
            metadataCountBySeason = mapOf(1 to 10),
            unnumberedMaxLoadedCount = 0,
            fallbackTotalMetadataCount = 10
        )
        assertEquals(10, singleSeasonTotal)
        assertEquals(
            0.10f,
            TitleUtils.computeSeriesOverallProgress(listOf(1.0f), singleSeasonTotal),
            0.0001f
        )

        // Multi-season series like Dark (S1=10, S2=8, S3=8 -> 26 episodes):
        // watching full EP 1 = 1 / 26 (~3.85%), reaching 100% only when all 26 are completed
        val darkTotal = TitleUtils.estimateTotalSeriesEpisodes(
            availableSeasons = setOf(1, 2, 3),
            loadedCountBySeason = mapOf(1 to 10),
            metadataCountBySeason = mapOf(1 to 10, 2 to 8, 3 to 8),
            unnumberedMaxLoadedCount = 0,
            fallbackTotalMetadataCount = 26
        )
        assertEquals(26, darkTotal)
        assertEquals(
            1f / 26f,
            TitleUtils.computeSeriesOverallProgress(listOf(1.0f), darkTotal),
            0.0001f
        )
        assertEquals(
            1.0f,
            TitleUtils.computeSeriesOverallProgress(List(26) { 1.0f }, darkTotal),
            0.0001f
        )

        // CTA labels for resuming mid-episode vs continuing to next episode
        assertEquals("Resume S1 E1", TitleUtils.formatSeriesActionLabel(isContinuingNext = false, seasonNumber = 1, episodeNumber = 1))
        assertEquals("Continue S1 E2", TitleUtils.formatSeriesActionLabel(isContinuingNext = true, seasonNumber = 1, episodeNumber = 2))
        assertEquals("Continue S2 E1", TitleUtils.formatSeriesActionLabel(isContinuingNext = true, seasonNumber = 2, episodeNumber = 1))
    }
}
