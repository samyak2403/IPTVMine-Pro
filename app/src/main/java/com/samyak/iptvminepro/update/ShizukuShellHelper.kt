package com.samyak.iptvminepro.update

import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.shizuku.server.IRemoteProcess
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku
import java.io.File
import kotlin.concurrent.thread

data class ShizukuCommandResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val combinedOutput: String
        get() = listOf(stdout.trim(), stderr.trim())
            .filter { it.isNotEmpty() }
            .joinToString("\n")
}

object ShizukuShellHelper {

    suspend fun runCommand(
        command: Array<String>,
        stdinFile: File? = null
    ): Result<ShizukuCommandResult> = withContext(Dispatchers.IO) {
        var process: IRemoteProcess? = null
        try {
            if (ShizukuAppUpdater.getShizukuStatus() != ShizukuStatus.READY) {
                return@withContext Result.failure(
                    IllegalStateException("Shizuku permission is required or service is not running")
                )
            }

            val service = IShizukuService.Stub.asInterface(Shizuku.getBinder())
                ?: return@withContext Result.failure(
                    IllegalStateException("Shizuku binder unavailable")
                )

            process = service.newProcess(command, null, null)
                ?: return@withContext Result.failure(
                    IllegalStateException("Failed to start Shizuku process")
                )

            val stdoutBuilder = StringBuilder()
            val stderrBuilder = StringBuilder()

            val stdoutThread = thread(start = true, name = "shizuku-stdout") {
                ParcelFileDescriptor.AutoCloseInputStream(process.inputStream)
                    .bufferedReader()
                    .use { reader -> stdoutBuilder.append(reader.readText()) }
            }
            val stderrThread = thread(start = true, name = "shizuku-stderr") {
                ParcelFileDescriptor.AutoCloseInputStream(process.errorStream)
                    .bufferedReader()
                    .use { reader -> stderrBuilder.append(reader.readText()) }
            }

            if (stdinFile != null) {
                ParcelFileDescriptor.AutoCloseOutputStream(process.outputStream).use { out ->
                    stdinFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                    out.flush()
                }
            } else {
                runCatching { process.outputStream.close() }
            }

            val exitCode = process.waitFor()
            stdoutThread.join(3000)
            stderrThread.join(3000)

            Result.success(
                ShizukuCommandResult(
                    exitCode = exitCode,
                    stdout = stdoutBuilder.toString(),
                    stderr = stderrBuilder.toString()
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            try {
                process?.destroy()
            } catch (_: Throwable) {
            }
        }
    }
}

@Composable
fun rememberShizukuStatus(): State<ShizukuStatus> {
    val statusState = remember { mutableStateOf(ShizukuAppUpdater.getShizukuStatus()) }

    DisposableEffect(Unit) {
        val receivedListener = Shizuku.OnBinderReceivedListener {
            statusState.value = ShizukuAppUpdater.getShizukuStatus()
        }
        val deadListener = Shizuku.OnBinderDeadListener {
            statusState.value = ShizukuStatus.NOT_RUNNING
        }
        val permissionListener =
            Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
                if (requestCode == ShizukuAppUpdater.SHIZUKU_PERMISSION_REQUEST_CODE) {
                    statusState.value = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        ShizukuStatus.READY
                    } else {
                        ShizukuAppUpdater.getShizukuStatus()
                    }
                }
            }

        runCatching {
            Shizuku.addBinderReceivedListenerSticky(receivedListener)
            Shizuku.addBinderDeadListener(deadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
        }

        onDispose {
            runCatching {
                Shizuku.removeBinderReceivedListener(receivedListener)
                Shizuku.removeBinderDeadListener(deadListener)
                Shizuku.removeRequestPermissionResultListener(permissionListener)
            }
        }
    }

    return statusState
}
