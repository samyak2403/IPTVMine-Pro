package com.samyak.iptvminepro.download

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.yield
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class DownloadQueueTest {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build()
    private val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    private val threads = Executors.newCachedThreadPool()
    private val release = CountDownLatch(1)
    private val deleted = LinkedBlockingQueue<String>()
    private val requests = LinkedBlockingQueue<String>()
    private val calls = ConcurrentHashMap<String, Call>()
    private val factory = Call.Factory { request ->
        client.newCall(request).also { calls[request.url.encodedPath.drop(1)] = it }
    }

    @After fun stop() {
        release.countDown()
        scope.cancel()
        client.dispatcher.cancelAll()
        server.close()
        threads.shutdownNow()
        client.connectionPool.evictAll()
    }

    private fun task(id: String) = DownloadTask(
        id, id, "http://127.0.0.1:${server.localPort}/$id", null,
        File(folder.root, id).path, 0f, "", DownloadStatus.PENDING, 0L, 0L, 0L
    )

    private fun queue(
        network: Call.Factory = factory,
        save: (List<DownloadTask>) -> Unit = {},
        start: () -> Unit = {},
        publish: suspend (File, (String) -> Unit) -> String? = { _, _ -> null },
        backoff: suspend (Long) -> Unit = {}
    ) = DownloadQueue(scope, network, save, start, publish, { path ->
        if (!path.startsWith("content://")) File(path).delete()
        deleted.add(path)
    }, backoff)

    private class Exchange(val socket: Socket) {
        val body = socket.getOutputStream()
        val path: String
        var range: String? = null

        init {
            val input = socket.getInputStream().bufferedReader()
            path = input.readLine().split(' ')[1].removePrefix("/")
            while (true) {
                val line = input.readLine() ?: break
                if (line.isBlank()) break
                if (line.startsWith("Range:", ignoreCase = true)) range = line.substringAfter(':').trim()
            }
        }

        fun headers(code: Int, length: Int) {
            body.write("HTTP/1.1 $code Test\r\nContent-Length: $length\r\nConnection: close\r\n\r\n".toByteArray())
        }

        fun reply(text: String = "ok", code: Int = 200) {
            val bytes = text.toByteArray()
            headers(code, bytes.size)
            body.write(bytes)
        }
    }

    private fun serve(handler: (Exchange) -> Unit) {
        threads.execute {
            while (!server.isClosed) {
                val socket = try {
                    server.accept()
                } catch (e: SocketException) {
                    if (server.isClosed) break else throw e
                }
                threads.execute {
                    socket.use {
                        it.soTimeout = 5000
                        val exchange = Exchange(it)
                        requests.add(exchange.path)
                        handler(exchange)
                    }
                }
            }
        }
    }

    private fun DownloadQueue.await(id: String, status: DownloadStatus) = runBlocking {
        withTimeout(5000) { tasks.first { list -> list.any { it.id == id && it.status == status } } }
    }

    private fun awaitCleanup(id: String) {
        val path = task(id).savePath
        assertEquals(path, deleted.poll(5, TimeUnit.SECONDS))
        assertFalse(File(path).exists())
    }

    private fun stallBodies(disconnect: CountDownLatch? = null) = serve { exchange ->
        exchange.headers(200, 2)
        exchange.body.write(1)
        exchange.body.flush()
        if (exchange.path == "1" && disconnect != null) {
            // This connection must close while the server is still withholding the final byte.
            try {
                if (exchange.socket.getInputStream().read() == -1) disconnect.countDown()
            } catch (_: SocketException) {
                disconnect.countDown() // A TCP reset also terminates the request.
            }
        } else if (release.await(15, TimeUnit.SECONDS)) {
            exchange.body.write(2)
        }
    }

    private fun fillPermits(queue: DownloadQueue, disconnect: CountDownLatch? = null) {
        stallBodies(disconnect)
        val ids = (1..5).map { it.toString() }
        ids.forEach { queue.enqueue(task(it)) }
        assertEquals(ids.toSet(), ids.map { requests.poll(5, TimeUnit.SECONDS) }.toSet())
        // A byte on disk proves every real worker reached its response body.
        runBlocking {
            withTimeout(5000) {
                while (ids.any { File(task(it).savePath).length() != 1L }) yield()
            }
        }
    }

    @Test fun stalledBodyReleasesPermitForSixthRequest() {
        val queue = queue()
        val disconnected = CountDownLatch(1)
        fillPermits(queue, disconnected)
        queue.enqueue(task("6"))
        assertEquals(DownloadStatus.PENDING, queue.tasks.value.last().status)
        assertFalse(calls.containsKey("6"))
        val start = System.nanoTime()
        queue.cancel("1")
        assertEquals("6", requests.poll(2, TimeUnit.SECONDS))
        val elapsed = System.nanoTime() - start
        println("queue-release-ms=" + elapsed / 1_000_000.0)
        assertTrue(elapsed < TimeUnit.SECONDS.toNanos(2))
        assertTrue(calls.getValue("1").isCanceled())
        assertTrue(disconnected.await(2, TimeUnit.SECONDS))
        awaitCleanup("1")
        for (id in 2..5) assertFalse(calls.getValue(id.toString()).isCanceled())
        release.countDown()
        for (id in 2..6) queue.await(id.toString(), DownloadStatus.COMPLETED)
        assertFalse(File(task("1").savePath).exists())
        assertEquals(5, queue.tasks.value.size)
    }

    @Test fun cancelledWaiterDoesNotAcquireOrRequest() {
        val queue = queue()
        fillPermits(queue)
        queue.enqueue(task("queued"))
        queue.cancel("queued")
        queue.cancel("queued")
        awaitCleanup("queued")
        release.countDown()
        for (id in 1..5) queue.await(id.toString(), DownloadStatus.COMPLETED)
        assertFalse(calls.containsKey("queued"))
        assertTrue(deleted.isEmpty())
    }

    @Test fun cancellationBeforeLazyStartDeletesRestoredPartial() {
        val task = task("partial")
        File(task.savePath).writeText("partial")
        lateinit var queue: DownloadQueue
        queue = queue(start = { queue.cancel(task.id) })
        queue.restore(listOf(task.copy(status = DownloadStatus.DOWNLOADING)))
        awaitCleanup(task.id)
        queue.restore(listOf(task))
        assertTrue(queue.tasks.value.isEmpty())
        assertTrue(calls.isEmpty())
    }

    @Test fun cancellationBeforeCallRegistrationPreventsExecution() {
        val created = CountDownLatch(1)
        val queue = queue(network = Call.Factory {
            factory.newCall(it).also {
                created.countDown()
                release.await(5, TimeUnit.SECONDS)
            }
        })
        queue.enqueue(task("early"))
        assertTrue(created.await(5, TimeUnit.SECONDS))
        queue.cancel("early")
        release.countDown()
        awaitCleanup("early")
        assertFalse(calls.getValue("early").isExecuted())
    }

    @Test fun blockedHeadersAndDuplicateScheduling() {
        serve { release.await(10, TimeUnit.SECONDS) }
        val queue = queue()
        val item = task("headers")
        queue.restore(listOf(item, item))
        queue.restore(listOf(item))
        queue.enqueue(item)
        assertEquals(item.id, requests.poll(5, TimeUnit.SECONDS))
        assertEquals(1, queue.tasks.value.size)
        queue.cancel(item.id)
        awaitCleanup(item.id)
        assertTrue(calls.getValue(item.id).isCanceled())
        assertTrue(requests.isEmpty())
        assertTrue(queue.tasks.value.isEmpty())
    }

    @Test fun cancelledBackoffNeverRetries() {
        val attempts = AtomicInteger()
        val waiting = CountDownLatch(1)
        val queue = queue(network = Call.Factory {
            attempts.incrementAndGet()
            throw java.net.SocketException("reset")
        }, backoff = {
            waiting.countDown()
            awaitCancellation()
        })
        queue.enqueue(task("backoff"))
        assertTrue(waiting.await(5, TimeUnit.SECONDS))
        queue.cancel("backoff")
        awaitCleanup("backoff")
        assertEquals(1, attempts.get())
        assertTrue(queue.tasks.value.isEmpty())
    }

    @Test fun transientFailureRetriesThreeTimesThenManualRetrySucceeds() {
        val attempts = AtomicInteger()
        val delays = LinkedBlockingQueue<Long>()
        serve { it.reply() }
        val queue = queue(network = Call.Factory {
            if (attempts.incrementAndGet() <= 3) throw java.net.SocketException("reset")
            factory.newCall(it)
        }, backoff = { delays.add(it) })
        queue.enqueue(task("retry"))
        queue.await("retry", DownloadStatus.FAILED)
        assertEquals(listOf(1000L, 2000L), delays.toList())
        queue.retry("retry")
        queue.retry("retry")
        queue.await("retry", DownloadStatus.COMPLETED)
        assertEquals(4, attempts.get())
        assertEquals("ok", File(task("retry").savePath).readText())
    }

    @Test fun resume206AppendsAnd416RestartsOnlyOnce() {
        val ranges = LinkedBlockingQueue<String>()
        serve { exchange ->
            val range = exchange.range
            ranges.add(range ?: "none")
            when {
                exchange.path == "resume" -> exchange.reply("def", 206)
                range != null -> exchange.reply("bad range", 416)
                else -> exchange.reply("fresh")
            }
        }
        val queue = queue()
        for (id in listOf("resume", "restart")) {
            File(task(id).savePath).writeText("abc")
            queue.enqueue(task(id))
            queue.await(id, DownloadStatus.COMPLETED)
        }
        assertEquals(listOf("bytes=3-", "bytes=3-", "none"), ranges.toList())
        assertEquals("abcdef", File(task("resume").savePath).readText())
        assertEquals("fresh", File(task("restart").savePath).readText())
    }

    @Test fun cancelWinsDuringPublicationAndLateWorkerCannotCommit() {
        val inserted = CountDownLatch(1)
        serve { it.reply() }
        val queue = queue(publish = { _, register ->
            register("content://test/1")
            inserted.countDown()
            release.await(5, TimeUnit.SECONDS)
            "content://test/1"
        })
        queue.enqueue(task("publishing"))
        assertTrue(inserted.await(5, TimeUnit.SECONDS))
        queue.cancel("publishing")
        queue.cancel("publishing")
        assertTrue(deleted.isEmpty())
        release.countDown()
        assertEquals("content://test/1", deleted.poll(5, TimeUnit.SECONDS))
        awaitCleanup("publishing")
        assertTrue(queue.tasks.value.isEmpty())
    }

    @Test fun completedFileSurvivesLateCancelUntilExplicitDeletion() {
        serve { it.reply() }
        val queue = queue()
        queue.enqueue(task("done"))
        queue.await("done", DownloadStatus.COMPLETED)
        queue.cancel("done")
        assertEquals(DownloadStatus.COMPLETED, queue.tasks.value.single().status)
        assertEquals("ok", File(task("done").savePath).readText())
        queue.deleteCompleted("done")
        awaitCleanup("done")
    }

    @Test fun serializedWritesCannotRestoreCancelledTaskDuringConcurrentProgress() {
        val firstWrite = CountDownLatch(1)
        val resumeWrite = CountDownLatch(1)
        val saves = LinkedBlockingQueue<List<String>>()
        val writers = AtomicInteger()
        val maxWriters = AtomicInteger()
        val queue = queue(save = { snapshot ->
            maxWriters.accumulateAndGet(writers.incrementAndGet(), ::maxOf)
            firstWrite.countDown()
            resumeWrite.await(10, TimeUnit.SECONDS)
            saves.add(snapshot.map { it.id })
            writers.decrementAndGet()
        })
        stallBodies()
        queue.enqueue(task("cancel"))
        assertTrue(firstWrite.await(5, TimeUnit.SECONDS))
        assertEquals("cancel", requests.poll(5, TimeUnit.SECONDS))
        repeat(4) { queue.enqueue(task("other$it")) }
        repeat(4) { assertNotNull(requests.poll(5, TimeUnit.SECONDS)) }
        queue.cancel("cancel")
        release.countDown()
        awaitCleanup("cancel")
        repeat(4) { queue.await("other$it", DownloadStatus.COMPLETED) }
        resumeWrite.countDown()
        assertEquals(listOf("cancel"), saves.poll(5, TimeUnit.SECONDS))
        // 5 enqueues, 5 starts, 1 cancellation and 4 completions.
        repeat(14) {
            assertEquals(listOf("other0", "other1", "other2", "other3"), saves.poll(5, TimeUnit.SECONDS))
        }
        assertEquals(1, maxWriters.get())
        assertTrue(queue.tasks.value.all { it.progress == 1f && it.status == DownloadStatus.COMPLETED })
    }
}
