package com.jarvis.assistant.control

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.Executors

/** Shizuku shell bridge. Commands run only after an explicit user action. */
object ShizukuBridge {
    const val REQUEST_CODE = 2407
    enum class Status { NOT_RUNNING, PERMISSION_REQUIRED, CONNECTED_ADB, CONNECTED_ROOT, UNAVAILABLE }

    private val executor = Executors.newSingleThreadExecutor()
    private val mutableStatus = MutableStateFlow(Status.UNAVAILABLE)
    val status: StateFlow<Status> = mutableStatus.asStateFlow()
    val isConnected: Boolean
        get() = mutableStatus.value == Status.CONNECTED_ADB || mutableStatus.value == Status.CONNECTED_ROOT
    @Volatile private var registered = false

    private val binderReceived = Shizuku.OnBinderReceivedListener { refreshStatus() }
    private val binderDead = Shizuku.OnBinderDeadListener { mutableStatus.value = rootStatusOrUnavailable() }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
        if (requestCode == REQUEST_CODE) refreshStatus()
    }

    @Synchronized fun register() {
        if (!registered) {
            runCatching {
                Shizuku.addBinderReceivedListenerSticky(binderReceived)
                Shizuku.addBinderDeadListener(binderDead)
                Shizuku.addRequestPermissionResultListener(permissionListener)
                registered = true
            }
        }
        refreshStatus()
    }

    @Synchronized fun unregister() {
        if (!registered) return
        runCatching { Shizuku.removeBinderReceivedListener(binderReceived) }
        runCatching { Shizuku.removeBinderDeadListener(binderDead) }
        runCatching { Shizuku.removeRequestPermissionResultListener(permissionListener) }
        registered = false
    }

    fun refreshStatus() {
        executor.execute {
            mutableStatus.value = runCatching {
                when {
                    !Shizuku.pingBinder() -> rootStatusOrUnavailable()
                    Shizuku.isPreV11() -> Status.PERMISSION_REQUIRED
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> Status.CONNECTED_ADB
                    else -> Status.PERMISSION_REQUIRED
                }
            }.getOrElse { rootStatusOrUnavailable() }
        }
    }

    private fun rootStatusOrUnavailable(): Status =
        if (rootAvailable()) Status.CONNECTED_ROOT else Status.NOT_RUNNING

    fun requestPermission(activity: Activity) {
        runCatching {
            if (!Shizuku.pingBinder()) openShizukuApp(activity)
            else if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) Shizuku.requestPermission(REQUEST_CODE)
        }.onFailure { mutableStatus.value = Status.UNAVAILABLE }
    }

    /**
     * Called only from a user tap on the JARVIS Setup card, never at app start.
     * Registers the binder listeners. addBinderReceivedListenerSticky also delivers a binder
     * that arrived before registration. Every Shizuku call inside register() is wrapped in runCatching.
     */
    fun activateOnDemand(context: Context) {
        register()
    }

    fun openShizukuApp(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api") ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    suspend fun execute(command: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(command.isNotBlank()) { "Command is empty." }
            val process = when (mutableStatus.value) {
                Status.CONNECTED_ADB -> Shizuku.newProcess(arrayOf("sh", "-c", command), null, null)
                Status.CONNECTED_ROOT -> Runtime.getRuntime().exec(arrayOf("su", "-c", command))
                else -> error("Shizuku permission or Root access is required for this action.")
            }
            val output = BufferedReader(InputStreamReader(process.inputStream)).readText()
            val error = BufferedReader(InputStreamReader(process.errorStream)).readText()
            val exitCode = process.waitFor()
            check(exitCode == 0) { error.ifBlank { "Privileged command failed ($exitCode)" } }
            output
        }
    }

    /** Opens a long-running privileged process (used by the touch counter). Null when Shizuku or root is not connected. */
    fun openStream(command: String): Process? = runCatching {
        when (mutableStatus.value) {
            Status.CONNECTED_ADB -> Shizuku.newProcess(arrayOf("sh", "-c", command), null, null)
            Status.CONNECTED_ROOT -> Runtime.getRuntime().exec(arrayOf("su", "-c", command))
            else -> null
        }
    }.getOrNull()

    private fun rootAvailable(): Boolean = runCatching {
        val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor() == 0 && output.contains("uid=0")
    }.getOrDefault(false)
}
