package com.samyak.iptvminepro.utils

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class SocialPlatform(val displayName: String) {
    INSTAGRAM("Instagram"),
    TWITTER("X (Twitter)"),
    FACEBOOK("Facebook"),
    YOUTUBE("YouTube"),
    TIKTOK("TikTok"),
    WEBSITE("Official Website"),
    IMDB("IMDb"),
    WIKIPEDIA("Wikipedia")
}

data class SocialAccount(
    val platform: SocialPlatform,
    val handle: String,
    val url: String
)

data class PersonCreditWork(
    val title: String,
    val role: String = "",
    val year: String = "",
    val posterUrl: String = ""
)

data class PersonDetails(
    val name: String,
    val subtitle: String = "",
    val imageUrl: String = "",
    val biography: String = "",
    val birthday: String = "",
    val placeOfBirth: String = "",
    val nationality: String = "",
    val knownFor: String = "",
    val socialAccounts: List<SocialAccount> = emptyList(),
    val knownWorks: List<PersonCreditWork> = emptyList()
)

/**
 * Fetches full actor/crew biography, personal info, filmography, and official social media accounts
 * by combining IMDb Suggestions, Wikidata SPARQL, Wikipedia REST Summary, and optional TMDB API v3.
 */
object PersonDetailResolver {
    private val client = OkHttpClient.Builder()
        .dns(com.samyak.player.dns.DnsPreferenceManager.appDns)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private const val WIKIMEDIA_UA = "IPTVMinePro/1.0 (https://github.com/samyak2403/IPTVMine-Pro)"
    private const val BROWSER_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    suspend fun fetchPersonDetails(
        name: String,
        initialImageUrl: String = "",
        initialRole: String = "",
        tmdbApiKey: String = ""
    ): PersonDetails = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            return@withContext PersonDetails(name = name)
        }

        val imdbSuggestion = fetchImdbPersonSuggestion(cleanName)
        val nmId = imdbSuggestion?.imdbId.orEmpty()

        val (wikidataResult, tmdbResult) = coroutineScope {
            val wdJob = async { fetchFromWikidata(nmId = nmId, name = cleanName) }
            val tmdbJob = async {
                val key = tmdbApiKey.trim()
                if (key.isNotEmpty()) fetchFromTmdb(apiKey = key, nmId = nmId, name = cleanName) else null
            }
            wdJob.await() to tmdbJob.await()
        }

        val wikiUrl = wikidataResult?.wikipediaUrl.orEmpty()
        val wikiTitle = wikiUrl.substringAfter("/wiki/", "").ifBlank { cleanName.replace(' ', '_') }
        val wikiSummary = fetchWikipediaSummary(wikiTitle)

        val resolvedImage = listOf(
            initialImageUrl,
            tmdbResult?.imageUrl.orEmpty(),
            imdbSuggestion?.imageUrl.orEmpty(),
            wikidataResult?.imageUrl.orEmpty(),
            wikiSummary?.imageUrl.orEmpty()
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        val resolvedBio = listOf(
            tmdbResult?.biography.orEmpty(),
            wikiSummary?.extract.orEmpty()
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        val resolvedSubtitle = listOf(
            wikidataResult?.description.orEmpty(),
            tmdbResult?.knownFor.orEmpty(),
            imdbSuggestion?.knownForText.orEmpty(),
            initialRole
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        val resolvedBirthday = tmdbResult?.birthday?.ifBlank { wikidataResult?.birthday.orEmpty() }
            ?: wikidataResult?.birthday.orEmpty()
        val resolvedBirthPlace = tmdbResult?.placeOfBirth?.ifBlank { wikidataResult?.birthPlace.orEmpty() }
            ?: wikidataResult?.birthPlace.orEmpty()
        val resolvedNationality = wikidataResult?.nationality.orEmpty()
        val resolvedKnownFor = tmdbResult?.knownFor?.ifBlank { imdbSuggestion?.knownForText.orEmpty() }
            ?: imdbSuggestion?.knownForText.orEmpty()

        val socials = buildSocialAccounts(
            wikidata = wikidataResult,
            tmdb = tmdbResult,
            nmId = nmId,
            wikipediaUrl = wikiSummary?.pageUrl?.ifBlank { wikiUrl }.orEmpty()
        )

        PersonDetails(
            name = cleanName,
            subtitle = resolvedSubtitle,
            imageUrl = resolvedImage,
            biography = resolvedBio,
            birthday = formatBirthday(resolvedBirthday),
            placeOfBirth = resolvedBirthPlace,
            nationality = resolvedNationality,
            knownFor = resolvedKnownFor,
            socialAccounts = socials,
            knownWorks = tmdbResult?.knownWorks.orEmpty()
        )
    }

    private data class ImdbSuggestionInfo(
        val imdbId: String,
        val imageUrl: String,
        val knownForText: String
    )

    private data class WikidataPersonInfo(
        val description: String = "",
        val birthday: String = "",
        val birthPlace: String = "",
        val nationality: String = "",
        val imageUrl: String = "",
        val imdbId: String = "",
        val website: String = "",
        val instagram: String = "",
        val twitter: String = "",
        val facebook: String = "",
        val youtube: String = "",
        val tiktok: String = "",
        val wikipediaUrl: String = ""
    )

    private data class WikipediaSummaryInfo(
        val extract: String = "",
        val imageUrl: String = "",
        val pageUrl: String = ""
    )

    private data class TmdbPersonInfo(
        val imageUrl: String = "",
        val biography: String = "",
        val birthday: String = "",
        val placeOfBirth: String = "",
        val knownFor: String = "",
        val homepage: String = "",
        val imdbId: String = "",
        val instagram: String = "",
        val twitter: String = "",
        val facebook: String = "",
        val youtube: String = "",
        val tiktok: String = "",
        val knownWorks: List<PersonCreditWork> = emptyList()
    )

    private fun buildSocialAccounts(
        wikidata: WikidataPersonInfo?,
        tmdb: TmdbPersonInfo?,
        nmId: String,
        wikipediaUrl: String
    ): List<SocialAccount> {
        val list = mutableListOf<SocialAccount>()
        val seenPlatforms = mutableSetOf<SocialPlatform>()

        fun add(platform: SocialPlatform, rawHandle: String, urlBuilder: (String) -> String) {
            val clean = rawHandle.trim().removePrefix("@").trim('/')
            if (clean.isBlank() || platform in seenPlatforms) return
            seenPlatforms.add(platform)
            val displayHandle = when (platform) {
                SocialPlatform.INSTAGRAM, SocialPlatform.TWITTER, SocialPlatform.TIKTOK -> "@$clean"
                else -> clean
            }
            list.add(SocialAccount(platform = platform, handle = displayHandle, url = urlBuilder(clean)))
        }

        val ig = tmdb?.instagram?.ifBlank { wikidata?.instagram.orEmpty() } ?: wikidata?.instagram.orEmpty()
        add(SocialPlatform.INSTAGRAM, ig) { "https://www.instagram.com/$it/" }

        val tw = tmdb?.twitter?.ifBlank { wikidata?.twitter.orEmpty() } ?: wikidata?.twitter.orEmpty()
        add(SocialPlatform.TWITTER, tw) { "https://x.com/$it" }

        val fb = tmdb?.facebook?.ifBlank { wikidata?.facebook.orEmpty() } ?: wikidata?.facebook.orEmpty()
        add(SocialPlatform.FACEBOOK, fb) { "https://www.facebook.com/$it" }

        val yt = tmdb?.youtube?.ifBlank { wikidata?.youtube.orEmpty() } ?: wikidata?.youtube.orEmpty()
        if (yt.isNotBlank()) {
            val ytUrl = when {
                yt.startsWith("http") -> yt
                yt.startsWith("UC") -> "https://www.youtube.com/channel/$yt"
                yt.startsWith("@") -> "https://www.youtube.com/$yt"
                else -> "https://www.youtube.com/@$yt"
            }
            seenPlatforms.add(SocialPlatform.YOUTUBE)
            list.add(SocialAccount(SocialPlatform.YOUTUBE, "YouTube Channel", ytUrl))
        }

        val tt = tmdb?.tiktok?.ifBlank { wikidata?.tiktok.orEmpty() } ?: wikidata?.tiktok.orEmpty()
        add(SocialPlatform.TIKTOK, tt) { "https://www.tiktok.com/@$it" }

        val website = tmdb?.homepage?.ifBlank { wikidata?.website.orEmpty() } ?: wikidata?.website.orEmpty()
        if (website.startsWith("http")) {
            seenPlatforms.add(SocialPlatform.WEBSITE)
            val hostLabel = runCatching { java.net.URI(website).host?.removePrefix("www.") }.getOrNull().orEmpty()
            list.add(SocialAccount(SocialPlatform.WEBSITE, hostLabel.ifBlank { "Website" }, website))
        }

        val resolvedImdb = tmdb?.imdbId?.ifBlank { wikidata?.imdbId.orEmpty() }?.ifBlank { nmId }
            ?: wikidata?.imdbId?.ifBlank { nmId }
            ?: nmId
        if (resolvedImdb.startsWith("nm")) {
            seenPlatforms.add(SocialPlatform.IMDB)
            list.add(SocialAccount(SocialPlatform.IMDB, resolvedImdb, "https://www.imdb.com/name/$resolvedImdb/"))
        }

        if (wikipediaUrl.startsWith("http")) {
            seenPlatforms.add(SocialPlatform.WIKIPEDIA)
            list.add(SocialAccount(SocialPlatform.WIKIPEDIA, "en.wikipedia.org", wikipediaUrl))
        }

        return list
    }

    private fun fetchImdbPersonSuggestion(name: String): ImdbSuggestionInfo? {
        val clean = name.trim().lowercase(Locale.US)
        if (clean.length < 2) return null
        return try {
            val firstChar = if (clean[0] in 'a'..'z' || clean[0] in '0'..'9') clean[0] else 'x'
            val encoded = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
            val root = getJson("https://v3.sg.media-imdb.com/suggestion/$firstChar/$encoded.json")
                ?: return null
            val list = root.optArray("d") ?: return null
            var fallback: ImdbSuggestionInfo? = null
            for (el in list) {
                if (!el.isJsonObject) continue
                val obj = el.asJsonObject
                val id = obj.optStr("id")
                if (!id.startsWith("nm")) continue
                val label = obj.optStr("l")
                val image = obj.optObj("i")?.optStr("imageUrl").orEmpty()
                val known = obj.optStr("s")
                val info = ImdbSuggestionInfo(imdbId = id, imageUrl = image, knownForText = known)
                if (label.equals(name.trim(), ignoreCase = true)) {
                    return info
                }
                if (fallback == null) fallback = info
            }
            fallback
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFromWikidata(nmId: String, name: String): WikidataPersonInfo? {
        if (nmId.startsWith("nm")) {
            val byImdb = queryWikidataSparql("?item wdt:P345 \"$nmId\".")
            if (byImdb != null) return byImdb
        }
        val escapedName = name.replace("\\", "\\\\").replace("\"", "\\\"")
        return queryWikidataSparql("?item rdfs:label \"$escapedName\"@en . ?item wdt:P31 wd:Q5.")
    }

    private fun queryWikidataSparql(subjectClause: String): WikidataPersonInfo? {
        val sparql = """
            SELECT ?desc ?dob ?birthPlaceLabel ?countryLabel ?pic ?imdb ?website ?ig ?tw ?fb ?yt ?tt ?article WHERE {
              $subjectClause
              OPTIONAL { ?item schema:description ?desc. FILTER(LANG(?desc) = "en") }
              OPTIONAL { ?item wdt:P569 ?dob. }
              OPTIONAL { ?item wdt:P19 ?birthPlace. }
              OPTIONAL { ?item wdt:P27 ?country. }
              OPTIONAL { ?item wdt:P18 ?pic. }
              OPTIONAL { ?item wdt:P345 ?imdb. }
              OPTIONAL { ?item wdt:P856 ?website. }
              OPTIONAL { ?item wdt:P2003 ?ig. }
              OPTIONAL { ?item wdt:P2002 ?tw. }
              OPTIONAL { ?item wdt:P2013 ?fb. }
              OPTIONAL { ?item wdt:P2397 ?yt. }
              OPTIONAL { ?item wdt:P7085 ?tt. }
              OPTIONAL { ?article schema:about ?item ; schema:isPartOf <https://en.wikipedia.org/>. }
              SERVICE wikibase:label { bd:serviceParam wikibase:language "en,mul". }
            } LIMIT 1
        """.trimIndent()

        val encoded = URLEncoder.encode(sparql, "UTF-8")
        val root = getJson(
            url = "https://query.wikidata.org/sparql?format=json&query=$encoded",
            accept = "application/sparql-results+json",
            userAgent = WIKIMEDIA_UA
        ) ?: return null

        val row = root.optObj("results")?.optArray("bindings")?.firstOrNull()
            ?.takeIf { it.isJsonObject }?.asJsonObject ?: return null

        fun col(key: String): String = row.optObj(key)?.optStr("value").orEmpty()
        fun cleanLabel(key: String): String = col(key).takeUnless { it.matches(Regex("^Q\\d+$")) }.orEmpty()

        return WikidataPersonInfo(
            description = col("desc"),
            birthday = col("dob"),
            birthPlace = cleanLabel("birthPlaceLabel"),
            nationality = cleanLabel("countryLabel"),
            imageUrl = CinemetaExtrasResolver.normalizeWikimediaImageUrl(col("pic")),
            imdbId = col("imdb"),
            website = col("website"),
            instagram = col("ig"),
            twitter = col("tw"),
            facebook = col("fb"),
            youtube = col("yt"),
            tiktok = col("tt"),
            wikipediaUrl = col("article")
        )
    }

    private fun fetchWikipediaSummary(articleTitle: String): WikipediaSummaryInfo? {
        if (articleTitle.isBlank()) return null
        return try {
            val encodedTitle = URLEncoder.encode(articleTitle, "UTF-8").replace("+", "%20")
            val root = getJson(
                url = "https://en.wikipedia.org/api/rest_v1/page/summary/$encodedTitle",
                userAgent = WIKIMEDIA_UA
            ) ?: return null
            if (root.optStr("type") == "disambiguation") return null
            val extract = root.optStr("extract")
            val imageUrl = root.optObj("thumbnail")?.optStr("source").orEmpty()
            val pageUrl = root.optObj("content_urls")?.optObj("desktop")?.optStr("page").orEmpty()
            if (extract.isBlank() && imageUrl.isBlank()) return null
            WikipediaSummaryInfo(extract = extract, imageUrl = imageUrl, pageUrl = pageUrl)
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFromTmdb(apiKey: String, nmId: String, name: String): TmdbPersonInfo? {
        return try {
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
            var personId = 0L
            if (nmId.startsWith("nm")) {
                val findRoot = getJson(
                    "https://api.themoviedb.org/3/find/$nmId?api_key=$encodedKey&external_source=imdb_id"
                )
                personId = findRoot?.optArray("person_results")
                    ?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.optLong("id") ?: 0L
            }
            if (personId <= 0L) {
                val encodedQuery = URLEncoder.encode(name, "UTF-8")
                val searchRoot = getJson(
                    "https://api.themoviedb.org/3/search/person?api_key=$encodedKey&query=$encodedQuery"
                )
                personId = searchRoot?.optArray("results")
                    ?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.optLong("id") ?: 0L
            }
            if (personId <= 0L) return null

            val details = getJson(
                "https://api.themoviedb.org/3/person/$personId?api_key=$encodedKey&append_to_response=external_ids,combined_credits&language=en-US"
            ) ?: return null

            val ext = details.optObj("external_ids")
            val profile = details.optStr("profile_path").let { p ->
                if (p.startsWith("/")) "https://image.tmdb.org/t/p/w500$p" else ""
            }
            val works = details.optObj("combined_credits")?.optArray("cast")
                ?.mapNotNull { el ->
                    if (!el.isJsonObject) return@mapNotNull null
                    val obj = el.asJsonObject
                    val workTitle = obj.optStr("title").ifBlank { obj.optStr("name") }
                    if (workTitle.isBlank()) return@mapNotNull null
                    val poster = obj.optStr("poster_path").let { p ->
                        if (p.startsWith("/")) "https://image.tmdb.org/t/p/w342$p" else ""
                    }
                    val year = obj.optStr("release_date").ifBlank { obj.optStr("first_air_date") }.take(4)
                    PersonCreditWork(
                        title = workTitle,
                        role = obj.optStr("character"),
                        year = year,
                        posterUrl = poster
                    )
                }.orEmpty().distinctBy { it.title.lowercase(Locale.US) }.take(12)

            TmdbPersonInfo(
                imageUrl = profile,
                biography = details.optStr("biography"),
                birthday = details.optStr("birthday"),
                placeOfBirth = details.optStr("place_of_birth"),
                knownFor = details.optStr("known_for_department"),
                homepage = details.optStr("homepage"),
                imdbId = ext?.optStr("imdb_id").orEmpty(),
                instagram = ext?.optStr("instagram_id").orEmpty(),
                twitter = ext?.optStr("twitter_id").orEmpty(),
                facebook = ext?.optStr("facebook_id").orEmpty(),
                youtube = ext?.optStr("youtube_id").orEmpty(),
                tiktok = ext?.optStr("tiktok_id").orEmpty(),
                knownWorks = works
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun formatBirthday(raw: String): String {
        val datePart = raw.substringBefore("T").trim()
        if (!Regex("\\d{4}-\\d{2}-\\d{2}").matches(datePart)) return datePart
        return try {
            val parts = datePart.split("-")
            val months = listOf(
                "Jan", "Feb", "Mar", "Apr", "May", "Jun",
                "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
            )
            val m = parts[1].toIntOrNull()?.let { months.getOrNull(it - 1) } ?: parts[1]
            val d = parts[2].toIntOrNull() ?: parts[2]
            "$d $m ${parts[0]}"
        } catch (_: Exception) {
            datePart
        }
    }

    private fun getJson(
        url: String,
        accept: String? = null,
        userAgent: String = BROWSER_UA
    ): JsonObject? {
        return try {
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
            if (accept != null) builder.header("Accept", accept)
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body.string()
                val parsed = JsonParser.parseString(body)
                if (parsed.isJsonObject) parsed.asJsonObject else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun JsonObject.optObj(key: String): JsonObject? {
        val el = get(key) ?: return null
        return if (el.isJsonObject) el.asJsonObject else null
    }

    private fun JsonObject.optArray(key: String): JsonArray? {
        val el = get(key) ?: return null
        return if (el.isJsonArray) el.asJsonArray else null
    }

    private fun JsonObject.optStr(key: String): String {
        val el = get(key) ?: return ""
        return if (el.isJsonPrimitive && el.asJsonPrimitive.isString) el.asString.trim() else ""
    }

    private fun JsonObject.optLong(key: String): Long {
        val el = get(key) ?: return 0L
        return if (el.isJsonPrimitive && el.asJsonPrimitive.isNumber) el.asLong else 0L
    }
}
