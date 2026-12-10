package com.samyak.player.net

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Shared, pure-JVM parser and filter helpers for Vega meta/episode link payloads.
 * Handles JSON null strings ("null"/"undefined"), alternative field names, object wrappers
 * ({ episodes / linkList / data / links }), and non-destructive promo filtering.
 */
object VegaEpisodeHelper {

    data class ParsedDirectLink(
        val title: String,
        val link: String,
        val type: String,
        val image: String?,
        val duration: String?,
        val date: String?,
        val episodeNumber: String?,
        val seasonNumber: String?
    )

    data class ParsedVegaLink(
        val title: String,
        val episodesLink: String?,
        val directLinks: List<ParsedDirectLink>?,
        val image: String?,
        val duration: String?,
        val date: String?,
        val episodeNumber: String?,
        val seasonNumber: String?
    )

    private val SPAM_NOTICE_PATTERNS = listOf(
        Regex("(?i)\\bjoin\\s+(our\\s+)?telegram\\b"),
        Regex("(?i)\\btelegram\\s+channel\\b"),
        Regex("(?i)^\\s*(note|warning|disclaimer|announcement)\\s*[:\\-]"),
        Regex("(?i)^\\s*how\\s+to\\s+download\\b"),
        Regex("(?i)^\\s*click\\s+here\\s+to\\s+(join|telegram)\\b")
    )

    private val EPISODE_SIGNAL_REGEX = Regex("(?i)\\b(ep(?:isode)?\\s*\\d+|s\\d+e\\d+|e\\d{1,3})\\b")

    fun cleanOptionalField(value: String?): String? {
        val trimmed = value?.trim() ?: return null
        if (trimmed.isEmpty() ||
            trimmed.equals("null", ignoreCase = true) ||
            trimmed.equals("undefined", ignoreCase = true)
        ) {
            return null
        }
        return trimmed
    }

    fun <T> filterRealEpisodes(items: List<T>, getTitle: (T) -> String): List<T> {
        if (items.isEmpty()) return items
        val filtered = items.filter { item ->
            val title = getTitle(item).trim()
            if (EPISODE_SIGNAL_REGEX.containsMatchIn(title)) {
                true
            } else {
                SPAM_NOTICE_PATTERNS.none { it.containsMatchIn(title) }
            }
        }
        return if (filtered.isNotEmpty()) filtered else items
    }

    fun parseEpisodeLinksJson(rawJson: String, cleanTitle: (String) -> String = { it.trim() }): List<ParsedVegaLink> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || trimmed == "null" || trimmed == "undefined") return emptyList()

        val root = try {
            JsonParser.parseString(trimmed)
        } catch (_: Exception) {
            return emptyList()
        }

        val arr = extractLinksArray(root) ?: return emptyList()
        return parseLinkJsonArray(arr, cleanTitle)
    }

    fun parseMetaLinkListArray(rawArrayJson: String, cleanTitle: (String) -> String = { it.trim() }): List<ParsedVegaLink> {
        val root = try {
            JsonParser.parseString(rawArrayJson)
        } catch (_: Exception) {
            return emptyList()
        }
        val arr = extractLinksArray(root) ?: return emptyList()
        return parseLinkJsonArray(arr, cleanTitle)
    }

    private fun extractLinksArray(root: JsonElement): JsonArray? {
        if (root.isJsonArray) return root.asJsonArray
        if (!root.isJsonObject) return null
        val obj = root.asJsonObject
        for (key in listOf("episodes", "linkList", "links", "data", "results", "items")) {
            val child = obj.get(key)
            if (child != null && child.isJsonArray) {
                return child.asJsonArray
            }
        }
        return JsonArray().apply { add(obj) }
    }

    private fun parseLinkJsonArray(arr: JsonArray, cleanTitle: (String) -> String): List<ParsedVegaLink> {
        val links = mutableListOf<ParsedVegaLink>()
        for (el in arr) {
            if (!el.isJsonObject) continue
            val item = el.asJsonObject
            val rawTitle = item.optNonNullString("title", "name", "label") ?: ""
            val episodesLink = item.optLinkString("episodesLink", "episodeLink", "link", "sourceLink", "url", "href", "streamLink")
            val itemImage = item.optNonNullString("image", "thumbnail", "poster", "poster_path")
            val itemDuration = item.optNonNullString("duration", "runtime", "time")
            val itemDate = item.optNonNullString("date", "releaseDate", "airDate", "aired")
            val itemEp = item.optNonNullString("episodeNumber", "episode", "ep", "number")
            val itemSeason = item.optNonNullString("seasonNumber", "season")

            var directLinks: MutableList<ParsedDirectLink>? = null
            val dEl = item.get("directLinks")
            if (dEl != null && dEl.isJsonArray) {
                directLinks = mutableListOf()
                for (dEntry in dEl.asJsonArray) {
                    if (!dEntry.isJsonObject) continue
                    val dObj = dEntry.asJsonObject
                    val dLink = dObj.optLinkString("link", "sourceLink", "url", "href", "streamLink") ?: ""
                    if (dLink.isBlank()) continue
                    directLinks.add(
                        ParsedDirectLink(
                            title = cleanTitle(dObj.optNonNullString("title", "name", "label") ?: ""),
                            link = dLink,
                            type = dObj.optNonNullString("type") ?: "",
                            image = dObj.optNonNullString("image", "thumbnail", "poster") ?: itemImage,
                            duration = dObj.optNonNullString("duration", "runtime", "time") ?: itemDuration,
                            date = dObj.optNonNullString("date", "releaseDate", "airDate") ?: itemDate,
                            episodeNumber = dObj.optNonNullString("episodeNumber", "episode", "ep", "number") ?: itemEp,
                            seasonNumber = dObj.optNonNullString("seasonNumber", "season") ?: itemSeason
                        )
                    )
                }
            }

            if (episodesLink == null && directLinks.isNullOrEmpty() && rawTitle.isBlank()) {
                continue
            }

            links.add(
                ParsedVegaLink(
                    title = cleanTitle(rawTitle),
                    episodesLink = episodesLink,
                    directLinks = directLinks,
                    image = itemImage,
                    duration = itemDuration,
                    date = itemDate,
                    episodeNumber = itemEp,
                    seasonNumber = itemSeason
                )
            )
        }
        return links
    }

    private fun JsonObject.optNonNullString(vararg keys: String): String? {
        for (key in keys) {
            val el = get(key) ?: continue
            if (el.isJsonNull || !el.isJsonPrimitive) continue
            val value = cleanOptionalField(el.asString)
            if (value != null) return value
        }
        return null
    }

    private fun JsonObject.optLinkString(vararg keys: String): String? {
        for (key in keys) {
            val el = get(key) ?: continue
            if (el.isJsonNull) continue
            val raw = when {
                el.isJsonPrimitive -> el.asString
                el.isJsonObject && el.asJsonObject.size() > 0 -> el.toString()
                else -> null
            }
            val value = cleanOptionalField(raw)
            if (value != null) return value
        }
        return null
    }
}
