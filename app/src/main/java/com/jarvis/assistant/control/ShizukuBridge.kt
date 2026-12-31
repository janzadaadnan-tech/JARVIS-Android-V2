package com.jarvis.assistant.control

import android.app.Activity
import android.content.ComponentName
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
     * Lazy entry point, called only from a user tap on the JARVIS Setup card.
     * The ShizukuProvider is declared disabled in the manifest, so nothing Shizuku-related
     * runs at app start. Enabling it here makes the provider reachable.
     *
     * Shizuku delivers its binder through this provider only when the Shizuku server starts
     * (it sends the binder to packages that have an enabled provider at that moment). So after
     * the first enable the user must Stop and Start the Shizuku service once; the card says so.
     */
    fun activateOnDemand(context: Context) {
        runCatching {
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context.packageName, "rikka.shizuku.ShizukuProvider"),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        register()
    }

    /** True once the provider has been enabled by [activateOnDemand] (persists across launches). */
    fun providerEnabled(context: Context): Boolean = runCatching {
        context.packageManager.getComponentEnabledSetting(
            ComponentName(context.packageName, "rikka.shizuku.ShizukuProvider")
        ) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }.getOrDefault(false)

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

    private fun rootAvailable(): Boolean = runCatching {
        val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor() == 0 && output.contains("uid=0")
    }.getOrDefault(false)
}
