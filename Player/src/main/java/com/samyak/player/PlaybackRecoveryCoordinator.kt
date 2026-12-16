package com.samyak.player

import java.net.URI

/** Reduces default-network callbacks, including late events for an old default. */
internal class PlaybackNetworkState<N : Any> {
    enum class Reachability { UNKNOWN, OFFLINE, UNVALIDATED, USABLE }

    data class Snapshot<N>(
        val network: N?,
        val reachability: Reachability
    )

    var snapshot = Snapshot<N>(null, Reachability.UNKNOWN)
        private set

    fun available(network: N) {
        if (snapshot.network != network) snapshot = Snapshot(network, Reachability.UNKNOWN)
    }

    fun capabilities(network: N, internet: Boolean, validated: Boolean) {
        if (snapshot.network == network) {
            snapshot = Snapshot(network, if (internet && validated) Reachability.USABLE else Reachability.UNVALIDATED)
        }
    }

    fun lost(network: N) {
        if (snapshot.network == network) snapshot = Snapshot(null, Reachability.OFFLINE)
    }

    fun noDefault() {
        snapshot = Snapshot(null, Reachability.OFFLINE)
    }
}

/** A single activity-looper policy. Time is supplied by the caller for deterministic tests. */
internal class PlaybackRecoveryCoordinator(
    private val graceMs: Long = 2_000,
    private val cooldownMs: Long = 3_000,
    private val maxAttempts: Int = 3,
    private val handoffWindowMs: Long = 60_000
) {
    enum class Source { LOCAL, LAN, INTERNET }
    enum class Playback { HEALTHY, BUFFERING, FAILED, INACTIVE }
    enum class Action { NONE, RETRY, EXHAUSTED }
    enum class Seek { KEEP, OUTSTANDING, LIVE_EDGE }
    data class Decision(val offline: Boolean = false, val action: Action = Action.NONE, val delayMs: Long? = null)

    private var route: PlaybackNetworkState.Snapshot<*>? = null
    private var routeChangedAt = 0L
    private var handoffPending = false
    private var bufferingSince: Long? = null
    private var attemptedAt: Long? = null
    private var attempts = 0

    fun updateNetwork(snapshot: PlaybackNetworkState.Snapshot<*>, now: Long) {
        if (route == snapshot) return
        handoffPending = route != null
        route = snapshot
        routeChangedAt = now
        bufferingSince = null
    }

    fun shouldDeferFailure(source: Source, now: Long): Boolean {
        if (source == Source.LOCAL) return false
        return isOffline(source) || (handoffPending && now - routeChangedAt < graceMs)
    }

    fun decide(source: Source, playback: Playback, now: Long, terminalFailure: Boolean = false): Decision {
        if (source == Source.LOCAL || playback == Playback.INACTIVE) return Decision()
        val graceRemaining = graceMs - (now - routeChangedAt)
        if (isOffline(source)) {
            return if (graceRemaining > 0) Decision(delayMs = graceRemaining) else Decision(offline = true)
        }
        if (handoffPending && now - routeChangedAt >= handoffWindowMs) handoffPending = false
        if (!handoffPending && playback != Playback.FAILED) return Decision()
        if (handoffPending && graceRemaining > 0) return Decision(delayMs = graceRemaining)
        if (source == Source.INTERNET && route?.reachability == PlaybackNetworkState.Reachability.UNKNOWN) {
            return Decision()
        }
        if (playback == Playback.HEALTHY && !terminalFailure) {
            bufferingSince = null
            return Decision()
        }
        if (playback == Playback.BUFFERING) {
            val since = bufferingSince ?: now.also { bufferingSince = it }
            val stallGrace = graceMs - (now - since)
            if (stallGrace > 0) return Decision(delayMs = stallGrace)
        }
        val cooldownRemaining = attemptedAt?.let { cooldownMs - (now - it) } ?: 0
        if (attempts < maxAttempts && cooldownRemaining > 0) return Decision(delayMs = cooldownRemaining)
        handoffPending = false
        if (attempts >= maxAttempts) return Decision(action = Action.EXHAUSTED)
        attemptedAt = now
        attempts++
        return Decision(action = Action.RETRY)
    }

    fun stopObserving() {
        route = null
        handoffPending = false
        bufferingSince = null
    }

    fun sourceReplaced() {
        handoffPending = false
        bufferingSince = null
    }

    fun newEpisode() {
        sourceReplaced()
        attemptedAt = null
        attempts = 0
    }

    fun hasNoDefault(source: Source): Boolean =
        source == Source.INTERNET && route?.reachability == PlaybackNetworkState.Reachability.OFFLINE

    fun isUnavailable(source: Source): Boolean = isOffline(source)

    private fun isOffline(source: Source): Boolean =
        source == Source.INTERNET && route?.reachability in setOf(
            PlaybackNetworkState.Reachability.OFFLINE, PlaybackNetworkState.Reachability.UNVALIDATED
        )

    companion object {
        fun seekForRetry(dynamic: Boolean, outstanding: Long?): Seek = when {
            dynamic -> Seek.LIVE_EDGE
            outstanding != null -> Seek.OUTSTANDING
            else -> Seek.KEEP
        }

        fun classify(url: String?): Source {
            val uri = runCatching { URI(url.orEmpty()) }.getOrNull() ?: return Source.LOCAL
            if (uri.scheme?.lowercase() !in setOf("http", "https", "rtsp", "rtsps", "rtmp", "rtmps", "udp")) {
                return Source.LOCAL
            }
            val host = uri.host?.lowercase()?.trim('[', ']')?.trimEnd('.') ?: return Source.INTERNET
            if (host == "localhost" || '.' !in host && ':' !in host || host.endsWith(".local") ||
                host.endsWith(".home.arpa") || host == "::1" ||
                (':' in host && (host.startsWith("fc") || host.startsWith("fd") || host.startsWith("fe80:")))
            ) return Source.LAN
            val octets = host.split('.').mapNotNull(String::toIntOrNull)
            if (octets.size == 4 && (octets[0] == 10 || octets[0] == 127 || octets[0] in 224..239 ||
                    octets[0] == 172 && octets[1] in 16..31 ||
                    octets[0] == 192 && octets[1] == 168 ||
                    octets[0] == 169 && octets[1] == 254)) return Source.LAN
            return Source.INTERNET
        }
    }
}
