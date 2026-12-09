package com.samyak.iptvminepro.utils

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class CreditPerson(
    val name: String,
    val role: String = "",
    val imageUrl: String = ""
)

data class MovieExtras(
    val cast: List<CreditPerson> = emptyList(),
    val crew: List<CreditPerson> = emptyList(),
    val photos: List<String> = emptyList()
)

/**
 * Fetches Cast, Crew, and Photo URLs from Cinemeta using IMDb ID (or title search fallback).
 */
object CinemetaExtrasResolver {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    suspend fun fetchExtras(
        imdbId: String,
        title: String,
        isSeries: Boolean
    ): MovieExtras = withContext(Dispatchers.IO) {
        val type = if (isSeries) "series" else "movie"
        val cleanImdb = imdbId.trim().takeIf { it.startsWith("tt") }
            ?: searchImdbId(TitleUtils.getSearchableTitle(title), type)
            ?: return@withContext MovieExtras()

        val root = getJson("https://v3-cinemeta.strem.io/meta/$type/$cleanImdb.json")
            ?: return@withContext MovieExtras()
        val meta = root.getAsJsonObject("meta") ?: return@withContext MovieExtras()

        MovieExtras(
            cast = parseCast(meta),
            crew = parseCrew(meta),
            photos = parsePhotos(meta)
        )
    }

    private fun searchImdbId(title: String, type: String): String? {
        if (title.isBlank()) return null
        return try {
            val encoded = URLEncoder.encode(title, "UTF-8")
            val root = getJson("https://v3-cinemeta.strem.io/catalog/$type/top/search=$encoded.json")
                ?: return null
            val metas = root.getAsJsonArray("metas") ?: return null
            for (el in metas) {
                if (!el.isJsonObject) continue
                val item = el.asJsonObject
                val id = item.optStr("imdb_id").ifBlank { item.optStr("id") }
                if (id.startsWith("tt")) return id
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun parseCast(meta: JsonObject): List<CreditPerson> {
        val creditsCast = meta.getAsJsonArray("credits_cast")
        if (creditsCast != null && creditsCast.size() > 0) {
            return creditsCast.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val obj = el.asJsonObject
                val name = obj.optStr("name")
                if (name.isBlank()) return@mapNotNull null
                val character = obj.optStr("character")
                val profile = obj.optStr("profile_path").let { path ->
                    when {
                        path.startsWith("http") -> path
                        path.startsWith("/") -> "https://image.tmdb.org/t/p/w185$path"
                        else -> ""
                    }
                }
                CreditPerson(name = name, role = character, imageUrl = profile)
            }
        }
        return meta.getAsJsonArray("cast").toStringList().map { CreditPerson(name = it) }
    }

    private fun parseCrew(meta: JsonObject): List<CreditPerson> {
        val creditsCrew = meta.getAsJsonArray("credits_crew")
        if (creditsCrew != null && creditsCrew.size() > 0) {
            return creditsCrew.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val obj = el.asJsonObject
                val name = obj.optStr("name")
                if (name.isBlank()) return@mapNotNull null
                val role = obj.optStr("job").ifBlank { obj.optStr("department") }
                val profile = obj.optStr("profile_path").let { path ->
                    when {
                        path.startsWith("http") -> path
                        path.startsWith("/") -> "https://image.tmdb.org/t/p/w185$path"
                        else -> ""
                    }
                }
                CreditPerson(name = name, role = role, imageUrl = profile)
            }
        }
        val directors = meta.getAsJsonArray("director").toStringList()
            .map { CreditPerson(name = it, role = "Director") }
        val writers = meta.getAsJsonArray("writer").toStringList()
            .map { CreditPerson(name = it, role = "Writer") }
        return directors + writers
    }

    private fun parsePhotos(meta: JsonObject): List<String> {
        val urls = linkedSetOf<String>()
        listOf("background", "poster").forEach { key ->
            val url = meta.optStr(key)
            if (url.startsWith("http")) urls.add(url)
        }
        meta.getAsJsonArray("videos")?.forEach { el ->
            if (el.isJsonObject) {
                val thumb = el.asJsonObject.optStr("thumbnail")
                if (thumb.startsWith("http")) urls.add(thumb)
            }
        }
        return urls.toList()
    }

    private fun getJson(url: String): JsonObject? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "IPTVMinePro/1.0")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val parsed = JsonParser.parseString(body)
                if (parsed.isJsonObject) parsed.asJsonObject else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun JsonObject.optStr(key: String): String {
        val el = get(key) ?: return ""
        return if (el.isJsonPrimitive && el.asJsonPrimitive.isString) el.asString.trim() else ""
    }

    private fun JsonArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return mapNotNull { el ->
            if (el.isJsonPrimitive && el.asJsonPrimitive.isString) {
                el.asString.trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }
        }
    }
}
