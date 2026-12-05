package com.samyak.television.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.samyak.television.model.Provider
import com.samyak.television.model.ProviderType

class ProviderRepository(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("iptv_providers", Context.MODE_PRIVATE)
    private val gson = Gson()

    companion object {
        private const val TAG = "ProviderRepository"
        private const val KEY_PROVIDERS = "saved_providers"
        private const val KEY_SELECTED_VEGA_PROVIDER_URL = "selected_vega_provider_url"
    }

    fun getSelectedVegaProviderUrl(): String =
        prefs.getString(KEY_SELECTED_VEGA_PROVIDER_URL, "") ?: ""

    fun setSelectedVegaProviderUrl(url: String) {
        prefs.edit().putString(KEY_SELECTED_VEGA_PROVIDER_URL, url).apply()
    }

    fun getProviders(): List<Provider> {
        val json = prefs.getString(KEY_PROVIDERS, null) ?: return emptyList()
        val type = object : TypeToken<List<Provider>>() {}.type
        return try {
            gson.fromJson<List<Provider>>(json, type) ?: emptyList()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to deserialize saved providers (${e.javaClass.simpleName})")
            emptyList()
        }
    }

    fun addProvider(provider: Provider) {
        val currentList = getProviders().toMutableList()
        if (!currentList.any { it.url == provider.url }) {
            currentList.add(provider)
            saveProviders(currentList)
        }
    }

    fun removeProvider(url: String) {
        val currentList = getProviders().toMutableList()
        currentList.removeAll { it.url == url }
        saveProviders(currentList)
    }

    fun updateProvider(provider: Provider) {
        val currentList = getProviders().toMutableList()
        val index = currentList.indexOfFirst { it.url == provider.url }
        if (index != -1) {
            currentList[index] = provider
            saveProviders(currentList)
        }
    }

    private fun saveProviders(list: List<Provider>) {
        prefs.edit().putString(KEY_PROVIDERS, gson.toJson(list)).apply()
    }
}
