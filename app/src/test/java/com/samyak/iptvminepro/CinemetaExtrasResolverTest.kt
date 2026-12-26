package com.samyak.iptvminepro

import com.google.gson.JsonParser
import com.samyak.iptvminepro.utils.CinemetaExtrasResolver
import com.samyak.iptvminepro.utils.CreditPerson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CinemetaExtrasResolverTest {

    @Test
    fun `mergeCredits keeps primary order, enriches roles and images, and appends remaining cast`() {
        val cinemeta = listOf(
            CreditPerson(name = "Suriya"),
            CreditPerson(name = "Silambarasan TR"),
            CreditPerson(name = "Naslen")
        )
        val wikidata = listOf(
            CreditPerson(name = "Nazriya Nazim", role = "Lead", imageUrl = "https://example.com/nazriya.jpg"),
            CreditPerson(name = "Suriya", role = "Hero", imageUrl = "https://example.com/suriya.jpg"),
            CreditPerson(name = "Anandaraj", imageUrl = "https://example.com/anandaraj.jpg"),
            CreditPerson(name = "John Vijay"),
            CreditPerson(name = "Lal")
        )

        val merged = CinemetaExtrasResolver.mergeCredits(cinemeta, wikidata)

        assertEquals(7, merged.size)
        assertEquals("Suriya", merged[0].name)
        assertEquals("Hero", merged[0].role)
        assertEquals("https://example.com/suriya.jpg", merged[0].imageUrl)
        assertTrue(merged.any { it.name == "Nazriya Nazim" })
        assertTrue(merged.any { it.name == "Anandaraj" })
        assertTrue(merged.any { it.name == "Lal" })
    }

    @Test
    fun `parseWikidataCredits filters Q-ids and tif images, normalizes commons urls`() {
        val json = """
            {
              "results": {
                "bindings": [
                  {
                    "kind": {"value": "cast"},
                    "personLabel": {"value": "Leonardo DiCaprio"},
                    "roleLabel": {"value": "Dominick Cobb"},
                    "pic": {"value": "http://commons.wikimedia.org/wiki/Special:FilePath/Leo.jpg"}
                  },
                  {
                    "kind": {"value": "cast"},
                    "personLabel": {"value": "Q123351"},
                    "roleLabel": {"value": "Miles"}
                  },
                  {
                    "kind": {"value": "cast"},
                    "personLabel": {"value": "Michael Caine"},
                    "pic": {"value": "http://commons.wikimedia.org/wiki/Special:FilePath/Caine.tif"}
                  },
                  {
                    "kind": {"value": "crew"},
                    "personLabel": {"value": "Christopher Nolan"},
                    "roleLabel": {"value": "Director"}
                  }
                ]
              }
            }
        """.trimIndent()

        val (cast, crew) = CinemetaExtrasResolver.parseWikidataCredits(
            JsonParser.parseString(json).asJsonObject
        )

        assertEquals(2, cast.size)
        assertEquals("https://commons.wikimedia.org/wiki/Special:FilePath/Leo.jpg?width=400", cast[0].imageUrl)
        assertEquals("Dominick Cobb", cast[0].role)
        assertFalse(cast.any { it.name == "Q123351" })
        assertEquals("", cast[1].imageUrl)
        assertEquals(1, crew.size)
        assertEquals("Christopher Nolan", crew[0].name)
        assertEquals("Director", crew[0].role)
    }

    @Test
    fun `parseCrew handles JsonNull fields safely`() {
        val json = """
            {
              "credits_crew": null,
              "director": null,
              "writer": ["Jithu Madhavan"]
            }
        """.trimIndent()

        val crew = CinemetaExtrasResolver.parseCrew(JsonParser.parseString(json).asJsonObject)
        assertEquals(1, crew.size)
        assertEquals("Jithu Madhavan", crew[0].name)
        assertEquals("Writer", crew[0].role)
    }

    @Test
    fun `parseSimilarTitles ranks by genre overlap and excludes current title`() {
        val json = """
            {
              "metas": [
                {
                  "imdb_id": "tt1375666",
                  "name": "Inception",
                  "genres": ["Action", "Sci-Fi"],
                  "imdbRating": "8.8"
                },
                {
                  "imdb_id": "tt0816692",
                  "name": "Interstellar",
                  "genres": ["Adventure", "Drama", "Sci-Fi"],
                  "imdbRating": "8.7",
                  "releaseInfo": "2014"
                },
                {
                  "imdb_id": "tt0133093",
                  "name": "The Matrix",
                  "genres": ["Action", "Sci-Fi"],
                  "imdbRating": "8.7",
                  "releaseInfo": "1999"
                }
              ]
            }
        """.trimIndent()

        val similar = CinemetaExtrasResolver.parseSimilarTitles(
            root = JsonParser.parseString(json).asJsonObject,
            currentImdbId = "tt1375666",
            currentTitle = "Inception",
            targetGenres = listOf("Action", "Sci-Fi")
        )

        assertEquals(2, similar.size)
        assertEquals("The Matrix", similar[0].title)
        assertEquals("Interstellar", similar[1].title)
        assertFalse(similar.any { it.imdbId == "tt1375666" })
    }

    @Test
    fun `formatRating and parseRating format valid scores as X dot Y slash 10`() {
        assertEquals("8.7/10", CinemetaExtrasResolver.formatRating("8.7"))
        assertEquals("8.7/10", CinemetaExtrasResolver.formatRating("8.74"))
        assertEquals("8.0/10", CinemetaExtrasResolver.formatRating("8"))
        assertEquals("8.7/10", CinemetaExtrasResolver.formatRating("8.7/10"))
        assertEquals("", CinemetaExtrasResolver.formatRating(null))
        assertEquals("", CinemetaExtrasResolver.formatRating(""))
        assertEquals("", CinemetaExtrasResolver.formatRating("N/A"))
        assertEquals("", CinemetaExtrasResolver.formatRating("0"))
        assertEquals("", CinemetaExtrasResolver.formatRating("-1"))
        assertEquals("", CinemetaExtrasResolver.formatRating("11.5"))

        val imdbNumeric = JsonParser.parseString("""{"imdbRating": 8.7}""").asJsonObject
        assertEquals("8.7/10", CinemetaExtrasResolver.parseRating(imdbNumeric))

        val voteFallback = JsonParser.parseString("""{"imdbRating": "", "vote_average": 8.65}""").asJsonObject
        assertEquals("8.7/10", CinemetaExtrasResolver.parseRating(voteFallback))
    }

    @Test
    fun `live fetchExtras for Suriya 47 and Inception returns more than 3 cast members`() = runBlocking {
        val suriyaExtras = CinemetaExtrasResolver.fetchExtras(
            imdbId = "tt38192494",
            title = "Suriya 47",
            isSeries = false
        )
        assertTrue(
            "Expected > 3 cast for Suriya 47, got ${suriyaExtras.cast.size}: ${suriyaExtras.cast}",
            suriyaExtras.cast.size > 3
        )
        assertTrue(suriyaExtras.crew.isNotEmpty())
        assertTrue("Expected similar titles for Suriya 47", suriyaExtras.similar.isNotEmpty())

        val inceptionExtras = CinemetaExtrasResolver.fetchExtras(
            imdbId = "tt1375666",
            title = "Inception",
            isSeries = false
        )
        assertTrue(
            "Expected > 3 cast for Inception, got ${inceptionExtras.cast.size}",
            inceptionExtras.cast.size > 3
        )
        assertTrue("Expected similar titles for Inception", inceptionExtras.similar.isNotEmpty())
    }
}
