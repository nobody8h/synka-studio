package com.synka.studio.system

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

/**
 * One place for every Shizuku check Synka needs.
 *
 * Key idea: Shizuku runs with ADB-shell rights. Shell may grant "development" permissions,
 * so ONE Shizuku session lets Synka grant itself WRITE_SECURE_SETTINGS permanently.
 * After that, true system B&W / Night Light / Extra Dim work through Settings.Secure
 * even after reboot, without Shizuku running.
 */
object ShizukuSetup {

    private const val TAG = "SynkaShizuku"
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val PERMISSION_REQUEST_CODE = 7311
    private const val SHIZUKU_DOWNLOAD_URL = "https://shizuku.rikka.app/download/"

    enum class Status {
        NOT_INSTALLED,
        NOT_RUNNING,
        OUTDATED,
        NEEDS_PERMISSION,
        READY
    }

    fun status(context: Context): Status {
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!running) {
            return if (isInstalled(context)) Status.NOT_RUNNING else Status.NOT_INSTALLED
        }
        if (runCatching { Shizuku.isPreV11() }.getOrDefault(true)) return Status.OUTDATED
        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return if (granted) Status.READY else Status.NEEDS_PERMISSION
    }

    @Suppress("DEPRECATION")
    fun isInstalled(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    }.getOrDefault(false)

    fun hasSecureSettings(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED

    fun adbGrantCommand(context: Context): String =
        "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"

    /** Opens Shizuku if installed, otherwise its official download page. */
    fun openOrGetShizuku(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        val intent = launch ?: Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_DOWNLOAD_URL))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { Log.w(TAG, "Cannot open Shizuku: ${it.message}") }
    }

    /**
     * Shows Shizuku's own "Allow Synka?" dialog.
     * Returns false when the user previously chose "Deny forever" (must allow inside Shizuku app).
     */
    fun requestPermission(): Boolean = runCatching {
        if (Shizuku.shouldShowRequestPermissionRationale()) {
            false
        } else {
            Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
            true
        }
    }.getOrDefault(false)

    /**
     * Runs `pm grant <pkg> WRITE_SECURE_SETTINGS` as the shell user through Shizuku.
     * Requires Status.READY. Safe to call repeatedly.
     */
    suspend fun grantSecureSettings(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        if (hasSecureSettings(context)) return@withContext Result.success(Unit)
        runCatching {
            val (code, output) = runShellCommand(
                arrayOf(
                    "pm", "grant", context.packageName,
                    "android.permission.WRITE_SECURE_SETTINGS"
                )
            )
            if (!hasSecureSettings(context)) {
                val detail = output.trim().ifEmpty { "exit code $code" }
                throw IllegalStateException("Grant failed: $detail")
            }
        }.onFailure { Log.w(TAG, "WRITE_SECURE_SETTINGS self-grant failed", it) }
    }

    /**
     * Shizuku 13 keeps newProcess() private (it recommends UserService for long jobs).
     * For a single short command, reflection is the smallest reliable option.
     */
    private fun runShellCommand(cmd: Array<String>): Pair<Int, String> {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        method.isAccessible = true
        val process = method.invoke(null, cmd, null, null) as Process
        val finished = process.waitFor(15, TimeUnit.SECONDS)
        val out = runCatching { process.inputStream.bufferedReader().readText() }.getOrDefault("")
        val err = runCatching { process.errorStream.bufferedReader().readText() }.getOrDefault("")
        if (!finished) {
            runCatching { process.destroy() }
            return -1 to "Timed out. $out $err"
        }
        return process.exitValue() to (out + err)
    }
}
