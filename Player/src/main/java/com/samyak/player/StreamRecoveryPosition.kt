package com.samyak.player

/** In-memory resume state for one playback. Reset when selecting a different episode or item. */
internal class StreamRecoveryPosition {
    data class Request(val positionMs: Long, val originalDurationMs: Long) {
        fun rejectionReason(durationMs: Long, seekable: Boolean, dynamic: Boolean): String? = when {
            dynamic -> "dynamic_timeline"
            !seekable -> "unseekable"
            durationMs <= 0 -> "unknown_duration"
            positionMs >= durationMs -> "outside_duration"
            originalDurationMs > 0 && kotlin.math.abs(originalDurationMs - durationMs) > MAX_DURATION_DIFFERENCE_MS ->
                "duration_mismatch"
            else -> null
        }

        companion object {
            private const val MAX_DURATION_DIFFERENCE_MS = 5_000L
        }
    }

    private data class AttemptKey(
        val stream: String,
        val positionMs: Long?,
        val variant: String? = null
    )

    private val attemptsByTarget = mutableMapOf<AttemptKey, Int>()
    var attemptCount = 0
        private set
    val isRecovering: Boolean get() = attemptCount > 0
    val isExhausted: Boolean get() = attemptCount >= MAX_ATTEMPTS
    private var restoring: Request? = null

    var latestRequestedSeekMs: Long? = null
        private set
    var pending: Request? = null
        private set

    fun seekRequested(positionMs: Long) {
        if (restoring?.positionMs != positionMs) restoring = null
        latestRequestedSeekMs = positionMs
    }

    fun playbackProgressed() {
        latestRequestedSeekMs = null
    }

    fun capture(positionMs: Long, durationMs: Long, dynamic: Boolean): Request? {
        if (dynamic) {
            pending = null
            restoring = null
            latestRequestedSeekMs = null
            return null
        }
        val previous = pending ?: restoring
        val requested = latestRequestedSeekMs ?: previous?.positionMs
        val target = requested ?: positionMs.takeIf { it > 0 }
        pending = target?.takeIf { it >= 0L }?.let { Request(it, previous?.originalDurationMs ?: durationMs) }
        restoring = null
        latestRequestedSeekMs = null
        return pending
    }

    fun takePending(): Request? = pending.also { pending = null }

    fun reserveReplacement(stream: String, variant: String? = null): String? {
        if (pending == null && !isRecovering) return null
        if (isExhausted) return "episode_limit"
        val key = AttemptKey(stream, pending?.positionMs, variant)
        val count = attemptsByTarget[key] ?: 0
        if (count >= MAX_ATTEMPTS_PER_TARGET) return "stream_target_limit"
        attemptsByTarget[key] = count + 1
        attemptCount++
        return null
    }

    fun markRestoreRequested(request: Request) {
        restoring = request
    }

    fun confirmRecoveryPlayback(positionMs: Long): Boolean {
        val request = restoring ?: return false
        // A READY callback, or the position reported immediately after seekTo(), is not progress.
        if (positionMs - request.positionMs < 100L) return false
        clear()
        return true
    }

    fun initialPosition(historyPosition: () -> Long): Long =
        if (pending != null) 0L else historyPosition()

    fun clear() {
        pending = null
        restoring = null
        latestRequestedSeekMs = null
        attemptsByTarget.clear()
        attemptCount = 0
    }

    private companion object {
        const val MAX_ATTEMPTS = 6
        const val MAX_ATTEMPTS_PER_TARGET = 2
    }
}
