package com.samyak.player

/** Owns resolver requests for the current playback item, independently of its stream mirrors. */
internal class EpisodeResolutionSession {
    enum class Operation { PREFETCH, ADVANCE, REFRESH }

    private var serial = 0L
    private val requests = mutableMapOf<Operation, Long>()

    fun begin(operation: Operation): Long = (++serial).also { requests[operation] = it }

    fun consume(operation: Operation, token: Long): Boolean {
        if (requests[operation] != token) return false
        requests.remove(operation)
        return true
    }

    fun invalidate(operation: Operation) {
        requests.remove(operation)
    }

    fun invalidateAll() {
        requests.clear()
    }
}
