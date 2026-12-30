package com.spatialdex.privilege

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.Display
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Audited entry point for elevated capabilities (constitution §VI).
 * UI and Filament must not call Shizuku directly.
 */
class PrivilegeGateway {
    private val _status = MutableStateFlow(PrivilegeStatus())
    val status: StateFlow<PrivilegeStatus> = _status.asStateFlow()

    private val binderListener =
        Shizuku.OnBinderReceivedListener { refresh() }

    private val deadListener =
        Shizuku.OnBinderDeadListener {
            _status.value =
                PrivilegeStatus(
                    PrivilegeTier.Unprivileged,
                    "Shizuku binder died",
                )
        }

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            Log.i(TAG, "Shizuku permission result=$grantResult")
            refresh()
        }

    fun start() {
        try {
            Shizuku.addBinderReceivedListener(binderListener)
            Shizuku.addBinderDeadListener(deadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
        } catch (t: Throwable) {
            Log.w(TAG, "Shizuku listeners unavailable", t)
        }
        refresh()
    }

    fun stop() {
        try {
            Shizuku.removeBinderReceivedListener(binderListener)
            Shizuku.removeBinderDeadListener(deadListener)
            Shizuku.removeRequestPermissionResultListener(permissionListener)
        } catch (_: Throwable) {
        }
    }

    // TODO: cleanup privilege recovery. After HDMI unplug the latest session
    // logged ShizukuRemoteProcess dead and dropped to Unprivileged, which
    // blocks the next elevated launch until Shizuku is restarted.
    fun refresh() {
        val next =
            try {
                if (!Shizuku.pingBinder()) {
                    PrivilegeStatus(
                        PrivilegeTier.Unprivileged,
                        "Shizuku not running — VirtualDisplay still available",
                    )
                } else if (Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    PrivilegeStatus(
                        PrivilegeTier.ShizukuGranted,
                        "Shizuku granted",
                    )
                } else {
                    PrivilegeStatus(
                        PrivilegeTier.ShizukuDenied,
                        "Shizuku connected — grant permission for elevated launch/inject",
                    )
                }
            } catch (t: Throwable) {
                PrivilegeStatus(
                    PrivilegeTier.Unprivileged,
                    "Shizuku unavailable: ${t.message}",
                )
            }
        if (next != _status.value) {
            Log.i(TAG, "privilege ${next.tier}: ${next.message}")
        }
        _status.value = next
    }

    fun requestShizukuPermission() {
        try {
            if (!Shizuku.pingBinder()) {
                Log.w(TAG, "requestShizukuPermission skipped — Shizuku binder not running")
                return
            }
            if (Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(REQ_SHIZUKU)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "requestShizukuPermission failed", t)
        }
    }

    fun isElevated(): Boolean = _status.value.tier == PrivilegeTier.ShizukuGranted

    /** Run a shell command via Shizuku when elevated. */
    fun execShell(cmd: Array<String>): Result<String> {
        if (!isElevated()) {
            return Result.failure(SecurityException("Shizuku not granted"))
        }
        return try {
            val process = newShizukuProcess(cmd)
            val stdout = process.inputStream.bufferedReader().use(BufferedReader::readText)
            val stderr = process.errorStream.bufferedReader().use(BufferedReader::readText)
            val code = process.waitFor()
            val combined = (stdout + "\n" + stderr).trim()
            if (code != 0) {
                Result.failure(RuntimeException(combined.ifBlank { "exit=$code" }))
            } else {
                Result.success(combined)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Start [app] on [displayId]. Prefers Shizuku `am start --display` (required on Samsung
     * for foreign apps); falls back to unprivileged [ActivityOptions.setLaunchDisplayId].
     */
    fun startActivityOnDisplay(
        context: Context,
        app: LaunchableApp,
        displayId: Int,
    ): Result<Unit> {
        if (displayId < 0 || displayId == Display.DEFAULT_DISPLAY) {
            return Result.failure(IllegalArgumentException("Invalid launch displayId=$displayId"))
        }
        if (isElevated()) {
            return startViaShizukuShell(app, displayId)
        }
        return startUnprivileged(context, app, displayId)
    }

    private fun startViaShizukuShell(
        app: LaunchableApp,
        displayId: Int,
    ): Result<Unit> =
        try {
            val component = ComponentName(app.packageName, app.activityName).flattenToShortString()
            // Note: `--activity-new-task` is NOT a valid am flag (causes "unknown option").
            val cmd =
                arrayOf(
                    "am",
                    "start",
                    "--display",
                    displayId.toString(),
                    "--activity-multiple-task",
                    "-n",
                    component,
                    "-a",
                    Intent.ACTION_MAIN,
                    "-c",
                    Intent.CATEGORY_LAUNCHER,
                )
            Log.i(TAG, "Shizuku am start --display $displayId -n $component")
            val process = newShizukuProcess(cmd)
            val stdout = process.inputStream.bufferedReader().use(BufferedReader::readText)
            val stderr = process.errorStream.bufferedReader().use(BufferedReader::readText)
            val code = process.waitFor()
            val combined = (stdout + "\n" + stderr).trim()
            if (code != 0 ||
                combined.contains("Error:", ignoreCase = true) ||
                combined.contains("Exception", ignoreCase = true) ||
                combined.contains("unknown option", ignoreCase = true)
            ) {
                val msg = combined.ifBlank { "am start exit=$code" }
                Log.e(TAG, "Shizuku launch failed: $msg")
                Result.failure(SecurityException(msg))
            } else {
                Log.i(TAG, "Shizuku launch ok: $combined")
                Result.success(Unit)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Shizuku launch exception", t)
            Result.failure(t)
        }

    private fun startUnprivileged(
        context: Context,
        app: LaunchableApp,
        displayId: Int,
    ): Result<Unit> {
        val intent =
            Intent.makeMainActivity(ComponentName(app.packageName, app.activityName)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            }
        // Samsung/AOSP: setLaunchDisplayId for foreign apps needs elevated identity.
        return try {
            val options =
                android.app.ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
            context.startActivity(intent, options.toBundle())
            Log.i(TAG, "Unprivileged setLaunchDisplayId launch display=$displayId")
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.e(TAG, "Unprivileged launch denied display=$displayId", t)
            Result.failure(
                SecurityException(
                    "Permission denied launchDisplayId=$displayId — start Shizuku and Grant " +
                        "(required to open other apps on the VirtualDisplay)",
                    t,
                ),
            )
        }
    }

    companion object {
        private const val TAG = "PrivilegeGateway"
        private const val REQ_SHIZUKU = 1001

        /** `Shizuku.newProcess` is private in API 13; invoke via reflection. */
        private fun newShizukuProcess(cmd: Array<String>): Process {
            val method =
                Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java,
                )
            method.isAccessible = true
            return method.invoke(null, cmd, null, null) as Process
        }
    }
}
