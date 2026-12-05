package com.samyak.iptvminepro.provider

import com.samyak.iptvminepro.R
import android.content.Context
import com.samyak.player.StreamOption
import com.samyak.player.StreamResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Bridges the standalone Player module to the app's scraper engine so the player's
 * "Next Episode" button can turn a provider episode link into playable stream
 * candidates. Registered into [com.samyak.player.StreamResolverHolder] at app startup.
 */
class VegaStreamResolver(context: Context) : StreamResolver {

    private val appContext = context.applicationContext
    private val runner by lazy { VegaProviderRunner(appContext) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun resolve(
        providerUrl: String,
        scraperValue: String,
        link: String,
        type: String,
        callback: (streams: List<StreamOption>?, error: String?) -> Unit
    ) {
        if (link.isBlank()) {
            callback(null, appContext.getString(R.string.i18n_invalid_episode_link))
            return
        }
        scope.launch {
            try {
                val fallbackRes = VegaStreamFallbackEngine.resolveWithAutoFallback(
                    context = appContext,
                    runner = runner,
                    initialLink = link,
                    initialType = type,
                    itemTitle = link,
                    movieTitle = link,
                    currentMeta = null,
                    currentProviderUrl = providerUrl,
                    currentScraperValue = scraperValue
                )
                if (fallbackRes != null && fallbackRes.allStreams.isNotEmpty()) {
                    callback(fallbackRes.allStreams.map { StreamOption(it.link, HashMap(it.headers ?: emptyMap())) }, null)
                } else if (link.startsWith("http://", ignoreCase = true) || link.startsWith("https://", ignoreCase = true)) {
                    callback(listOf(StreamOption(link, HashMap())), null)
                } else {
                    callback(null, appContext.getString(R.string.i18n_no_stream_links_found))
                }
            } catch (e: Exception) {
                if (link.startsWith("http://", ignoreCase = true) || link.startsWith("https://", ignoreCase = true)) {
                    callback(listOf(StreamOption(link, HashMap())), null)
                } else {
                    callback(null, e.message ?: appContext.getString(R.string.i18n_error_resolving_stream))
                }
            }
        }
    }
}
