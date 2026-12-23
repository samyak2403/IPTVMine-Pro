package com.samyak.iptvminepro.provider

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.samyak.iptvminepro.download.DownloadTask
import com.samyak.player.WatchHistoryEntry
import com.samyak.player.WatchHistoryRepository
import com.samyak.player.net.HttpSecurityUtils
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class PrivateSpaceItemType(val label: String) {
    DOWNLOADED_VIDEO("Downloaded Video"),
    LOCAL_VIDEO("Local Video"),
    FAVOURITE_OR_HISTORY("Saved Item"),
    STREAM_URL("Private Stream")
}

data class PrivateSpaceItem(
    val id: String,
    val title: String,
    val streamUrl: String,
    val type: PrivateSpaceItemType,
    val localFilePath: String? = null,
    val imageUrl: String = "",
    val providerUrl: String = "",
    val scraperValue: String = "",
    val sizeBytes: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
)

object PrivateSpaceRepository {

    private const val TAG = "PrivateSpaceRepository"
    private const val PREFS_NAME = "iptv_private_space_secure"
    private const val FALLBACK_PREFS_NAME = "iptv_private_space_prefs"
    private const val KEY_PIN = "private_pin"
    private const val KEY_RECOVERY_CODE = "private_recovery_code"
    private const val KEY_ITEMS = "private_items"
    private const val VAULT_DIR = "private_space"
    const val RECOVERY_FILE_NAME = "IPTVMinePro_PrivateSpace_Recovery.txt"

    private val gson = Gson()
    private val random = SecureRandom()
    private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val RECOVERY_LINE_REGEX = Regex("""Recovery\s*Code\s*:\s*([A-Za-z0-9-]+)""", RegexOption.IGNORE_CASE)
    private val RECOVERY_TOKEN_REGEX = Regex("""IPTV-[A-Za-z0-9]{4}-[A-Za-z0-9]{4}-[A-Za-z0-9]{4}""", RegexOption.IGNORE_CASE)

    private fun getPrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context.applicationContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context.applicationContext,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Log.w(TAG, "EncryptedSharedPreferences unavailable, falling back to private prefs: ${e.message}")
            context.applicationContext.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    @Synchronized
    fun isPinSet(context: Context): Boolean {
        val pin = getPrefs(context).getString(KEY_PIN, null)
        return !pin.isNullOrBlank() && pin.length == 4
    }

    @Synchronized
    fun verifyPin(context: Context, pin: String): Boolean {
        val stored = getPrefs(context).getString(KEY_PIN, null) ?: return false
        return stored == pin.trim()
    }

    @Synchronized
    fun setupPin(context: Context, pin: String): String {
        val cleanPin = pin.trim()
        require(cleanPin.length == 4 && cleanPin.all { it.isDigit() }) {
            "PIN must be 4 digits"
        }
        val code = generateRecoveryCode()
        getPrefs(context).edit()
            .putString(KEY_PIN, cleanPin)
            .putString(KEY_RECOVERY_CODE, code)
            .apply()
        return code
    }

    @Synchronized
    fun getRecoveryCode(context: Context): String? =
        getPrefs(context).getString(KEY_RECOVERY_CODE, null)

    @Synchronized
    fun recoverPin(context: Context, rawFileTextOrCode: String): Result<String> {
        val prefs = getPrefs(context)
        val storedPin = prefs.getString(KEY_PIN, null)
        val storedCode = prefs.getString(KEY_RECOVERY_CODE, null)
        if (storedPin.isNullOrBlank() || storedCode.isNullOrBlank()) {
            return Result.failure(IllegalStateException("Private Space PIN has not been set up yet."))
        }
        val extracted = extractRecoveryCode(rawFileTextOrCode)
            ?: return Result.failure(IllegalArgumentException("No valid recovery code found in the selected file or input."))
        if (!extracted.equals(storedCode, ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Recovery code does not match this Private Space."))
        }
        return Result.success(storedPin)
    }

    internal fun generateRecoveryCode(): String {
        fun chunk(): String = buildString(4) {
            repeat(4) { append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)]) }
        }
        return "IPTV-${chunk()}-${chunk()}-${chunk()}"
    }

    internal fun extractRecoveryCode(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        RECOVERY_TOKEN_REGEX.find(trimmed)?.let { return it.value.uppercase(Locale.US) }
        RECOVERY_LINE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let {
            val cleaned = it.trim().uppercase(Locale.US)
            if (cleaned.isNotEmpty()) return cleaned
        }
        return trimmed.lines().firstOrNull { it.isNotBlank() }?.trim()?.uppercase(Locale.US)
    }

    fun buildRecoveryFileContent(recoveryCode: String, createdAtMs: Long = System.currentTimeMillis()): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(createdAtMs))
        return buildString {
            appendLine("IPTVMine Pro — Private Space Recovery File")
            appendLine("==========================================")
            appendLine("Created: $dateStr")
            appendLine("Recovery Code: $recoveryCode")
            appendLine()
            appendLine("Note: This recovery code file will be used for PIN recovery in case you forget your PIN.")
            appendLine("You may recover your PIN from Settings -> Private Space -> Recover Private Space PIN also.")
        }
    }

    fun saveRecoveryFileToDownloads(context: Context, recoveryCode: String): Result<String> {
        return try {
            val contentBytes = buildRecoveryFileContent(recoveryCode).toByteArray(Charsets.UTF_8)
            val fileName = RECOVERY_FILE_NAME
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return Result.failure(IllegalStateException("Unable to create file in Downloads"))
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(contentBytes)
                } ?: return Result.failure(IllegalStateException("Unable to write recovery file"))
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Result.success("Downloads/$fileName")
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!dir.exists()) dir.mkdirs()
                val target = File(dir, fileName)
                FileOutputStream(target).use { it.write(contentBytes) }
                Result.success(target.absolutePath)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save recovery file to Downloads", e)
            Result.failure(e)
        }
    }

    @Synchronized
    fun getItems(context: Context): List<PrivateSpaceItem> {
        val json = getPrefs(context).getString(KEY_ITEMS, null) ?: return emptyList()
        val type = object : TypeToken<List<PrivateSpaceItem>>() {}.type
        return try {
            gson.fromJson<List<PrivateSpaceItem>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    private fun saveItems(context: Context, items: List<PrivateSpaceItem>) {
        getPrefs(context).edit().putString(KEY_ITEMS, gson.toJson(items)).apply()
    }

    @Synchronized
    private fun prependItem(context: Context, item: PrivateSpaceItem): PrivateSpaceItem {
        val current = getItems(context).toMutableList()
        current.removeAll { it.id == item.id }
        current.add(0, item)
        saveItems(context, current)
        return item
    }

    private fun vaultDir(context: Context): File {
        val dir = File(context.filesDir, VAULT_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun importDownloadedVideo(context: Context, task: DownloadTask): Result<PrivateSpaceItem> {
        return try {
            val id = UUID.randomUUID().toString()
            val safeName = task.title.replace("[\\\\/:*?\"<>|]".toRegex(), "_").ifBlank { "video" }
            val ext = task.savePath.substringAfterLast('.', "").takeIf { it.length in 2..5 } ?: "mp4"
            val destFile = File(vaultDir(context), "${safeName}_$id.$ext")

            val srcPath = task.savePath
            if (srcPath.startsWith("content://")) {
                context.contentResolver.openInputStream(Uri.parse(srcPath))?.use { input ->
                    FileOutputStream(destFile).use { output -> input.copyTo(output) }
                } ?: return Result.failure(IllegalStateException("Unable to read downloaded file"))
            } else {
                val srcFile = File(srcPath)
                if (!srcFile.exists()) {
                    return Result.failure(IllegalStateException("Downloaded file no longer exists"))
                }
                FileInputStream(srcFile).use { input ->
                    FileOutputStream(destFile).use { output -> input.copyTo(output) }
                }
            }

            val item = PrivateSpaceItem(
                id = id,
                title = task.title,
                streamUrl = Uri.fromFile(destFile).toString(),
                type = PrivateSpaceItemType.DOWNLOADED_VIDEO,
                localFilePath = destFile.absolutePath,
                sizeBytes = destFile.length()
            )
            prependItem(context, item)
            Result.success(item)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to import downloaded video", e)
            Result.failure(e)
        }
    }

    fun importLocalVideo(context: Context, uri: Uri): Result<PrivateSpaceItem> {
        return try {
            val resolver = context.contentResolver
            var displayName = "Private Video"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        displayName = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: displayName
                    }
                }
            }
            val id = UUID.randomUUID().toString()
            val cleanTitle = displayName.substringBeforeLast('.').ifBlank { displayName }
            val ext = displayName.substringAfterLast('.', "").takeIf { it.length in 2..5 } ?: "mp4"
            val safeName = cleanTitle.replace("[\\\\/:*?\"<>|]".toRegex(), "_")
            val destFile = File(vaultDir(context), "${safeName}_$id.$ext")

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output -> input.copyTo(output) }
            } ?: return Result.failure(IllegalStateException("Unable to read selected video"))

            val item = PrivateSpaceItem(
                id = id,
                title = cleanTitle,
                streamUrl = Uri.fromFile(destFile).toString(),
                type = PrivateSpaceItemType.LOCAL_VIDEO,
                localFilePath = destFile.absolutePath,
                sizeBytes = destFile.length()
            )
            prependItem(context, item)
            Result.success(item)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to import local video", e)
            Result.failure(e)
        }
    }

    fun addFromHistory(context: Context, entry: WatchHistoryEntry, removeFromHistory: Boolean = true): PrivateSpaceItem {
        val item = PrivateSpaceItem(
            id = UUID.randomUUID().toString(),
            title = entry.title.ifBlank { "Private Video" },
            streamUrl = entry.streamUrl.ifBlank { entry.link },
            type = PrivateSpaceItemType.FAVOURITE_OR_HISTORY,
            imageUrl = entry.imageUrl
        )
        prependItem(context, item)
        if (removeFromHistory && entry.link.isNotBlank()) {
            WatchHistoryRepository.deleteEntry(context, entry.link)
        }
        return item
    }

    fun addFromFavourite(context: Context, fav: FavouriteItem, removeFromFavourites: Boolean = true): PrivateSpaceItem {
        val item = PrivateSpaceItem(
            id = UUID.randomUUID().toString(),
            title = fav.title.ifBlank { "Private Favourite" },
            streamUrl = fav.link,
            type = PrivateSpaceItemType.FAVOURITE_OR_HISTORY,
            imageUrl = fav.imageUrl,
            providerUrl = fav.providerUrl,
            scraperValue = fav.scraperValue
        )
        prependItem(context, item)
        if (removeFromFavourites && fav.link.isNotBlank()) {
            FavouritesRepository.removeFavourite(context, fav.link)
        }
        return item
    }

    fun addStreamUrl(context: Context, rawTitle: String, rawUrl: String): Result<PrivateSpaceItem> {
        val normalized = HttpSecurityUtils.normalizeHttpUrl(rawUrl)
            ?: return Result.failure(IllegalArgumentException("Enter a valid http:// or https:// stream URL"))
        val title = rawTitle.trim().ifBlank {
            normalized.substringAfterLast('/').substringBefore('?').ifBlank { "Private Stream" }
        }
        val item = PrivateSpaceItem(
            id = UUID.randomUUID().toString(),
            title = title,
            streamUrl = normalized,
            type = PrivateSpaceItemType.STREAM_URL
        )
        prependItem(context, item)
        return Result.success(item)
    }

    @Synchronized
    fun removeItem(context: Context, id: String) {
        val current = getItems(context).toMutableList()
        val removed = current.filter { it.id == id }
        if (current.removeAll { it.id == id }) {
            saveItems(context, current)
            for (entry in removed) {
                val path = entry.localFilePath ?: continue
                try {
                    val f = File(path)
                    if (f.exists()) f.delete()
                } catch (_: Exception) {}
            }
        }
    }

    /**
     * Erases all stored Private Space items (including imported files) and clears the PIN
     * and recovery code so the user can set up Private Space from scratch.
     */
    @Synchronized
    fun resetPrivateSpace(context: Context) {
        val appContext = context.applicationContext
        for (entry in getItems(appContext)) {
            val path = entry.localFilePath ?: continue
            try {
                File(path).takeIf { it.exists() }?.delete()
            } catch (_: Exception) {}
        }
        try {
            val dir = File(appContext.filesDir, VAULT_DIR)
            if (dir.exists()) dir.deleteRecursively()
        } catch (_: Exception) {}
        getPrefs(appContext).edit()
            .remove(KEY_PIN)
            .remove(KEY_RECOVERY_CODE)
            .remove(KEY_ITEMS)
            .apply()
        appContext.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_PIN)
            .remove(KEY_RECOVERY_CODE)
            .remove(KEY_ITEMS)
            .apply()
    }
}
