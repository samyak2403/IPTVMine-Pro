package com.samyak.player.net

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Inspects wrapped/suppressed exception chains (e.g. ExoPlayer -> HttpDataSourceException ->
 * IOException -> ExecutionException -> ConnectException) without missing nested network causes.
 */
object NetworkErrorUtils {

    fun hasCauseInChain(root: Throwable?, predicate: (Throwable) -> Boolean): Boolean {
        if (root == null) return false
        val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        val queue = ArrayDeque<Throwable>()
        queue.addLast(root)
        while (queue.isNotEmpty() && visited.size < 32) {
            val current = queue.removeFirst()
            if (!visited.add(current)) continue
            if (predicate(current)) return true
            current.cause?.let { queue.addLast(it) }
            current.suppressed.forEach { queue.addLast(it) }
        }
        return false
    }

    fun isUnknownHost(throwable: Throwable?): Boolean =
        hasCauseInChain(throwable) { t ->
            t is UnknownHostException ||
                t.message?.contains("Unable to resolve host", ignoreCase = true) == true
        }

    fun isHostUnreachable(throwable: Throwable?): Boolean =
        hasCauseInChain(throwable) { t ->
            t is UnknownHostException ||
                t is ConnectException ||
                t is SocketTimeoutException ||
                t is NoRouteToHostException ||
                t.message?.contains("Unable to resolve host", ignoreCase = true) == true ||
                t.message?.contains("Failed to connect", ignoreCase = true) == true ||
                t.message?.contains("ECONNREFUSED", ignoreCase = true) == true ||
                t.message?.contains("timeout", ignoreCase = true) == true
        }
}
