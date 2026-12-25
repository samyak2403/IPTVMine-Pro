package com.samyak.iptvminepro.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.AtomicFile
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.samyak.iptvminepro.utils.TitleUtils.cleanTitle
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

object DownloadManager {
    private val gson = Gson()
    private const val FILE_NAME = "downloads.json"
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val client = OkHttpClient.Builder()
        .dns(com.samyak.player.dns.DnsPreferenceManager.appDns)
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private lateinit var appContext: Context
    @Volatile private var initialization: Job? = null
    private val queue = DownloadQueue(
        scope, client, ::saveTasks, { DownloadService.start(appContext) },
        ::saveToPublicStorage, ::deleteFile
    )
    val downloadTasks: StateFlow<List<DownloadTask>> = queue.tasks

    @Synchronized
    fun init(context: Context) {
        if (initialization != null) return
        appContext = context.applicationContext
        initialization = scope.launch { queue.restore(loadTasks()) }
    }

    private fun loadTasks(): List<DownloadTask> {
        val file = AtomicFile(File(appContext.filesDir, FILE_NAME))
        return try {
            val type = object : TypeToken<List<DownloadTask>>() {}.type
            val tasks: List<DownloadTask> = gson.fromJson(file.readFully().decodeToString(), type) ?: emptyList()
            tasks.map { it.copy(title = cleanTitle(it.title)) }
        } catch (_: java.io.FileNotFoundException) {
            emptyList()
        } catch (e: Exception) {
            Log.e("DownloadManager", "Cannot read saved downloads", e)
            emptyList()
        }
    }

    // Called by the queue's serialized IO writer, never on a progress tick.
    private fun saveTasks(tasks: List<DownloadTask>) {
        val file = AtomicFile(File(appContext.filesDir, FILE_NAME))
        try {
            val data = gson.toJson(tasks).encodeToByteArray()
            val output = file.startWrite()
            try {
                output.write(data)
                file.finishWrite(output)
            } catch (e: Exception) {
                file.failWrite(output)
                throw e
            }
        } catch (e: Exception) {
            Log.e("DownloadManager", "Cannot persist downloads", e)
        }
    }

    fun cancelTask(id: String) = queue.cancel(id)

    fun retryTask(id: String) = queue.retry(id)

    fun deleteTask(id: String) = queue.deleteCompleted(id)

    fun download(title: String, downloadUrl: String, headers: Map<String, String>? = null) {
        val ready = initialization ?: return
        scope.launch {
            ready.join()
            val cleanedTitle = cleanTitle(title)
            val extension = downloadUrl.substringAfterLast('.', "").substringBefore('?').lowercase().let {
                if (it.isEmpty() || it.length > 5) "mp4" else it
            }
            val safeTitle = cleanedTitle.replace("[\\\\/:*?\"<>|]".toRegex(), "_")
            val id = UUID.randomUUID().toString()
            val fileName = "${safeTitle}_$id.$extension"
            val downloadDir = appContext.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: appContext.filesDir
            val savePath = File(downloadDir, fileName).absolutePath

            val newTask = DownloadTask(
                id = id,
                title = cleanedTitle,
                downloadUrl = downloadUrl,
                headers = headers,
                savePath = savePath,
                progress = 0f,
                speed = "",
                status = DownloadStatus.PENDING,
                totalBytes = 0L,
                downloadedBytes = 0L,
                addedAt = System.currentTimeMillis()
            )
            queue.enqueue(newTask)
        }
    }

    private fun deleteFile(path: String) {
        try {
            if (path.startsWith("content://")) {
                if (appContext.contentResolver.delete(Uri.parse(path), null, null) == 0) {
                    Log.w("DownloadManager", "No MediaStore row removed")
                }
            } else {
                val file = File(path)
                if (file.exists() && !file.delete()) Log.w("DownloadManager", "Cannot delete download file")
            }
        } catch (e: Exception) {
            Log.e("DownloadManager", "Download cleanup failed", e)
        }
    }

    private suspend fun saveToPublicStorage(srcFile: File, onInserted: (String) -> Unit): String? {
        val context = currentCoroutineContext()
        context.ensureActive()
        val resolver = appContext.contentResolver
        val extension = srcFile.extension.let { if (it.isEmpty()) "mp4" else it }
        val mimeType = when (extension) {
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            else -> "video/mp4"
        }
        val contentValues = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, srcFile.name)
            put(MediaStore.Video.Media.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/IPTVMine Pro")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            } else {
                @Suppress("DEPRECATION")
                val publicDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "IPTVMine Pro")
                if (!publicDir.exists()) {
                    publicDir.mkdirs()
                }
                val destFile = File(publicDir, srcFile.name)
                @Suppress("DEPRECATION")
                put(MediaStore.Video.Media.DATA, destFile.absolutePath)
            }
        }

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        var uri: Uri? = null
        try {
            val destination = resolver.insert(collection, contentValues) ?: return null
            uri = destination
            onInserted(destination.toString())
            context.ensureActive()
            val output = resolver.openOutputStream(destination) ?: throw IOException("Cannot open MediaStore output")
            output.use {
                srcFile.inputStream().use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        context.ensureActive()
                        val count = input.read(buffer)
                        context.ensureActive()
                        if (count == -1) break
                        output.write(buffer, 0, count)
                    }
                }
            }
            context.ensureActive()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(MediaStore.Video.Media.IS_PENDING, 0)
                if (resolver.update(destination, contentValues, null, null) == 0) {
                    throw IOException("Cannot publish MediaStore download")
                }
            }
            context.ensureActive()
            return destination.toString()
        } catch (e: CancellationException) {
            // The execution owns the inserted row until completion wins.
            throw e
        } catch (e: Exception) {
            context.ensureActive()
            Log.w("DownloadManager", "Keeping download in app storage", e)
            uri?.let { deleteFile(it.toString()) }
            return null
        }
    }
}
