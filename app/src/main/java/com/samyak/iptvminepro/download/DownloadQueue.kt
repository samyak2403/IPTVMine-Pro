package com.samyak.iptvminepro.download

import com.samyak.player.net.HttpSecurityUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** One owner per task. No network or disk operations run under the state lock. */
internal class DownloadQueue(
    private val scope: CoroutineScope,
    private val client: Call.Factory,
    private val persist: (List<DownloadTask>) -> Unit,
    private val startService: () -> Unit,
    private val publish: suspend (File, (String) -> Unit) -> String?,
    private val delete: (String) -> Unit,
    private val backoff: suspend (Long) -> Unit = { delay(it) }
) {
    // Object identity distinguishes successive retries of the same task ID.
    private class Execution(val task: DownloadTask) {
        lateinit var job: Job
        var call: Call? = null
        var cancelled = false
        var pendingUri: String? = null
    }

    private val lock = Any()
    private val executions = mutableMapOf<String, Execution>()
    private val semaphore = Semaphore(5)
    private val writes = Mutex()
    private val state = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = state
    private var restored = false

    private fun save() {
        scope.launch {
            // Read the latest immutable snapshot only after gaining exclusive writer access.
            writes.withLock { persist(state.value) }
        }
    }

    fun restore(saved: List<DownloadTask>) {
        val workers = synchronized(lock) {
            if (restored) return
            restored = true
            state.value = saved.distinctBy { it.id }.map {
                if (it.status == DownloadStatus.DOWNLOADING) it.copy(status = DownloadStatus.PENDING, speed = "")
                else it
            }
            state.value.filter { it.status == DownloadStatus.PENDING }.map(::register)
        }
        if (workers.isNotEmpty()) {
            save()
            startService()
            workers.forEach { it.start() }
        }
    }

    fun enqueue(task: DownloadTask) {
        val job = synchronized(lock) {
            if (state.value.any { it.id == task.id } || executions.containsKey(task.id)) return
            state.value = state.value + task
            register(task)
        }
        save()
        startService()
        job.start()
    }

    fun retry(id: String) {
        val job = synchronized(lock) {
            val failed = state.value.find { it.id == id && it.status == DownloadStatus.FAILED } ?: return
            val pending = failed.copy(status = DownloadStatus.PENDING, speed = "")
            replace(pending)
            register(pending)
        }
        save()
        startService()
        job.start()
    }

    // Called under lock before a worker can acquire a permit.
    private fun register(task: DownloadTask): Job {
        val owner = Execution(task)
        val job = scope.launch(start = CoroutineStart.LAZY) { runTask(owner) }
        owner.job = job
        executions[task.id] = owner
        job.invokeOnCompletion {
            // Also runs when cancellation prevents a lazy job from entering its body.
            val cleanup = synchronized(lock) {
                if (executions[task.id] !== owner) return@invokeOnCompletion
                if (!owner.cancelled) executions.remove(task.id)
                owner.cancelled
            }
            if (cleanup) scope.launch {
                try {
                    owner.pendingUri?.let(delete)
                } finally {
                    try {
                        delete(task.savePath)
                    } finally {
                        synchronized(lock) {
                            if (executions[task.id] === owner) executions.remove(task.id)
                        }
                    }
                }
            }
        }
        return job
    }

    fun cancel(id: String) {
        val (owner, call) = synchronized(lock) {
            val task = state.value.find { it.id == id } ?: return
            if (task.status == DownloadStatus.COMPLETED) return
            val current = executions[id]
            current?.cancelled = true
            state.value = state.value.filterNot { it.id == id }
            current to current?.call
        }
        owner?.job?.cancel()
        call?.cancel()
        save()
    }

    fun deleteCompleted(id: String) {
        val task = synchronized(lock) {
            val completed = state.value.find { it.id == id && it.status == DownloadStatus.COMPLETED } ?: return
            state.value = state.value.filterNot { it.id == id }
            completed
        }
        save()
        scope.launch { delete(task.savePath) }
    }

    private fun replace(task: DownloadTask) {
        state.value = state.value.map { if (it.id == task.id) task else it }
    }

    private fun checkOwner(owner: Execution) {
        if (owner.cancelled || executions[owner.task.id] !== owner) throw CancellationException()
    }

    private fun update(owner: Execution, transform: (DownloadTask) -> DownloadTask) {
        synchronized(lock) {
            checkOwner(owner)
            replace(transform(state.value.first { it.id == owner.task.id }))
        }
    }

    private suspend fun runTask(owner: Execution) = semaphore.withPermit {
        update(owner) { it.copy(status = DownloadStatus.DOWNLOADING) }
        save()
        val file = File(owner.task.savePath)
        val success = try {
            performDownload(owner)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
        currentCoroutineContext().ensureActive()
        val uri = if (success) publish(file) { owner.pendingUri = it } else null
        synchronized(lock) {
            // Completion and cancellation have a single winner, even after MediaStore publication.
            checkOwner(owner)
            val task = state.value.first { it.id == owner.task.id }
            replace(if (success) task.copy(
                status = DownloadStatus.COMPLETED, savePath = uri ?: task.savePath, speed = ""
            ) else task.copy(status = DownloadStatus.FAILED))
            executions.remove(task.id)
        }
        save()
        if (uri != null) delete(file.path)
    }

    private suspend fun performDownload(owner: Execution): Boolean {
        for (attempt in 1..3) {
            currentCoroutineContext().ensureActive()
            try {
                return performDownloadOnce(owner)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                synchronized(lock) { checkOwner(owner) }
                if (attempt == 3 || !isTransientError(e)) return false
                backoff(1000L * attempt)
            }
        }
        return false
    }

    private suspend fun performDownloadOnce(owner: Execution, restart416: Boolean = true): Boolean {
        val task = owner.task
        if (!HttpSecurityUtils.isAllowedHttpUrl(task.downloadUrl)) return false
        val file = File(task.savePath)
        val existingLength = file.length()
        val builder = Request.Builder().url(task.downloadUrl.trim())
        HttpSecurityUtils.sanitizeHeaders(task.headers.orEmpty()).forEach { (key, value) ->
            try {
                builder.addHeader(key, value)
            } catch (_: IllegalArgumentException) {
                // Ignore invalid provider headers.
            }
        }
        if (existingLength > 0) builder.addHeader("Range", "bytes=$existingLength-")
        val call = client.newCall(builder.build())
        synchronized(lock) {
            checkOwner(owner)
            owner.call = call
        }
        try {
            currentCoroutineContext().ensureActive()
            call.execute().use { response ->
                currentCoroutineContext().ensureActive()
                if (response.isSuccessful) {
                    val offset = if (response.code == 206) existingLength else 0L
                    val body = response.body
                    body.byteStream().use { input ->
                        currentCoroutineContext().ensureActive()
                        FileOutputStream(file, offset > 0).use { output ->
                            copyBody(owner, input, output, offset, offset + body.contentLength())
                        }
                    }
                    return true
                }
                if (response.code != 416 || !restart416) return false
            }
        } catch (e: IOException) {
            if (call.isCanceled()) throw CancellationException("Download cancelled").apply { initCause(e) }
            throw e
        } finally {
            synchronized(lock) { if (owner.call === call) owner.call = null }
        }
        // Retry a rejected range exactly once, after closing the first response.
        currentCoroutineContext().ensureActive()
        if (file.exists() && !file.delete()) throw IOException("Cannot reset partial download")
        return performDownloadOnce(owner, restart416 = false)
    }

    private suspend fun copyBody(
        owner: Execution,
        input: java.io.InputStream,
        output: FileOutputStream,
        offset: Long,
        totalLength: Long
    ) {
        val context = currentCoroutineContext()
        val buffer = ByteArray(8192)
        var downloaded = offset
        var lastUpdate = System.currentTimeMillis()
        var lastDownloaded = downloaded
        while (true) {
            context.ensureActive()
            val count = input.read(buffer)
            context.ensureActive()
            if (count == -1) break
            output.write(buffer, 0, count)
            downloaded += count
            val now = System.currentTimeMillis()
            val elapsed = now - lastUpdate
            if (elapsed >= 500) {
                val progress = if (totalLength > 0) downloaded.toFloat() / totalLength else 0f
                val speed = formatSpeed((downloaded - lastDownloaded) * 1000L / elapsed)
                update(owner) {
                    it.copy(progress = progress, downloadedBytes = downloaded, totalBytes = totalLength, speed = speed)
                }
                lastUpdate = now
                lastDownloaded = downloaded
            }
        }
        output.flush()
        context.ensureActive()
        update(owner) {
            it.copy(progress = 1f, downloadedBytes = downloaded, totalBytes = downloaded, speed = "")
        }
    }

    private fun isTransientError(e: Throwable): Boolean {
        if (e is java.net.SocketException ||
            e is java.net.SocketTimeoutException ||
            e is java.io.InterruptedIOException ||
            e is java.net.UnknownHostException) {
            return true
        }
        val msg = (e.message ?: "").lowercase()
        return msg.contains("connection reset") ||
            msg.contains("reset by peer") ||
            msg.contains("unexpected end of stream") ||
            msg.contains("timeout") ||
            msg.contains("timed out") ||
            msg.contains("connection abort") ||
            msg.contains("failed to connect") ||
            msg.contains("stream was reset")
    }

    private fun formatSpeed(bytesPerSec: Long): String {
        val kb = bytesPerSec / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format("%.1f MB/s", mb)
            kb >= 1.0 -> String.format("%.0f KB/s", kb)
            else -> "$bytesPerSec B/s"
        }
    }
}
