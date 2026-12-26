package com.samyak.iptvminepro.provider

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

data class FavouriteItem(
    val title: String,
    val link: String,
    val imageUrl: String,
    val type: String,
    val providerUrl: String,
    val scraperValue: String,
    val addedAt: Long = System.currentTimeMillis()
)

object FavouritesRepository {
    private const val PREFS_NAME = "iptv_favourites"
    private const val KEY_FAVOURITES = "favourite_items"
    private val gson = Gson()

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun normalizeLink(link: String): String = link.split('#')[0]

    @Synchronized
    fun getFavourites(context: Context): List<FavouriteItem> {
        val json = getPrefs(context).getString(KEY_FAVOURITES, null) ?: return emptyList()
        val type = object : TypeToken<List<FavouriteItem>>() {}.type
        return try {
            gson.fromJson<List<FavouriteItem>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun isFavourite(context: Context, link: String): Boolean {
        val key = normalizeLink(link)
        if (key.isBlank()) return false
        return getFavourites(context).any { normalizeLink(it.link) == key }
    }

    @Synchronized
    fun toggleFavourite(context: Context, item: FavouriteItem): Boolean {
        val key = normalizeLink(item.link)
        if (key.isBlank()) return false
        val current = getFavourites(context).toMutableList()
        val removed = current.removeAll { normalizeLink(it.link) == key }
        val added = !removed
        if (added) {
            current.add(0, item.copy(link = key, addedAt = System.currentTimeMillis()))
        }
        getPrefs(context).edit().putString(KEY_FAVOURITES, gson.toJson(current)).apply()
        return added
    }

    @Synchronized
    fun removeFavourite(context: Context, link: String) {
        val key = normalizeLink(link)
        if (key.isBlank()) return
        val current = getFavourites(context).toMutableList()
        if (current.removeAll { normalizeLink(it.link) == key }) {
            getPrefs(context).edit().putString(KEY_FAVOURITES, gson.toJson(current)).apply()
        }
    }

    @Synchronized
    fun replaceFavourites(context: Context, list: List<FavouriteItem>) {
        getPrefs(context).edit().putString(KEY_FAVOURITES, gson.toJson(list)).apply()
    }
}
