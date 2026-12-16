package com.samyak.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.util.Log

/** Owns one default-network registration. All state and delivery belong to [handler]. */
internal class PlaybackConnectivityMonitor(
    context: Context,
    private val handler: Handler,
    private val onNetworkChanged: (PlaybackNetworkState.Snapshot<Network>) -> Unit
) {
    private val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private var callback: ConnectivityManager.NetworkCallback? = null
    private var state = PlaybackNetworkState<Network>()
    private var delivered: PlaybackNetworkState.Snapshot<Network>? = null

    private val reconcileUnknown = Runnable {
        val network = state.snapshot.network
        if (callback != null && network != null && state.snapshot.reachability == PlaybackNetworkState.Reachability.UNKNOWN) {
            // API 24–25 do not guarantee the initial capabilities callback order.
            if (manager?.activeNetwork == network) readCapabilities(network)
            publish()
        }
    }

    fun start() {
        if (callback != null || manager == null) return
        val registration = object : ConnectivityManager.NetworkCallback() {
            private fun deliver(update: () -> Unit) {
                handler.post {
                    if (callback !== this) return@post
                    update()
                    publish()
                }
            }

            override fun onAvailable(network: Network) = deliver {
                state.available(network)
                handler.removeCallbacks(reconcileUnknown)
                handler.postDelayed(reconcileUnknown, 500)
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                val internet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                deliver { state.capabilities(network, internet, validated) }
            }

            override fun onLost(network: Network) = deliver { state.lost(network) }
        }
        callback = registration
        try {
            manager.registerDefaultNetworkCallback(registration)
        } catch (error: RuntimeException) {
            callback = null
            Log.w("PlaybackConnectivity", "Could not observe the default network", error)
            return
        }

        // Bootstrap API 24–25 as well as starts with no default network. Callback payloads
        // subsequently take precedence. Avoid querying ConnectivityManager from a callback.
        val network = manager.activeNetwork
        if (network == null) {
            state.noDefault()
        } else {
            state.available(network)
            readCapabilities(network)
            handler.postDelayed(reconcileUnknown, 500)
        }
        publish()
    }

    fun stop() {
        val registration = callback ?: return
        callback = null
        handler.removeCallbacks(reconcileUnknown)
        state = PlaybackNetworkState()
        delivered = null
        try {
            manager?.unregisterNetworkCallback(registration)
        } catch (error: RuntimeException) {
            Log.w("PlaybackConnectivity", "Could not unregister the default network callback", error)
        }
    }

    private fun readCapabilities(network: Network) {
        manager?.getNetworkCapabilities(network)?.let {
            state.capabilities(
                network, it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                it.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            )
        }
    }

    private fun publish() {
        if (delivered == state.snapshot) return
        delivered = state.snapshot
        onNetworkChanged(state.snapshot)
    }
}
