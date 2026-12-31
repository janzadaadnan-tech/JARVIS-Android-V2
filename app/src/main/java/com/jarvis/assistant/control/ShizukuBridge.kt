package com.jarvis.assistant.control

import android.app.Activity
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.Executors

/** User-consented Shizuku shell with an explicit rooted-su fallback. */
object ShizukuBridge {
    const val REQUEST_CODE = 2407
    enum class Status { NOT_RUNNING, PERMISSION_REQUIRED, CONNECTED, ROOT_AVAILABLE, UNAVAILABLE }
    @Volatile private var binderAlive = false
    @Volatile private var permissionGranted = false
    private val executor = Executors.newSingleThreadExecutor()
    private val binderReceived = Shizuku.OnBinderReceivedListener { binderAlive = true }
    private val binderDead = Shizuku.OnBinderDeadListener { binderAlive = false; permissionGranted = false }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, result ->
        if (requestCode == REQUEST_CODE) permissionGranted = result == PackageManager.PERMISSION_GRANTED
    }
    fun register() {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceived)
            Shizuku.addBinderDeadListener(binderDead)
            Shizuku.addRequestPermissionResultListener(permissionListener)
            binderAlive = Shizuku.pingBinder()
            permissionGranted = binderAlive && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }
    }
    fun unregister() {
        runCatching { Shizuku.removeBinderReceivedListener(binderReceived) }
        runCatching { Shizuku.removeBinderDeadListener(binderDead) }
        runCatching { Shizuku.removeRequestPermissionResultListener(permissionListener) }
    }
    fun status(): Status = runCatching {
        when {
            !Shizuku.pingBinder() -> if (rootAvailable()) Status.ROOT_AVAILABLE else Status.NOT_RUNNING
            Shizuku.isPreV11() -> Status.PERMISSION_REQUIRED
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> Status.CONNECTED
            else -> Status.PERMISSION_REQUIRED
        }
    }.getOrElse { if (rootAvailable()) Status.ROOT_AVAILABLE else Status.UNAVAILABLE }
    fun requestPermission(activity: Activity) {
        runCatching { if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) Shizuku.requestPermission(REQUEST_CODE) }
    }
    fun execute(command: String, callback: (Result<String>) -> Unit) {
        require(command.isNotBlank())
        executor.execute {
            val result = runCatching {
                val process = if (status() == Status.CONNECTED) {
                    Shizuku.newProcess(arrayOf("sh", "-c", command), null, null)
                } else {
                    Runtime.getRuntime().exec(arrayOf("su", "-c", command))
                }
                val output = BufferedReader(InputStreamReader(process.inputStream)).readText()
                val error = BufferedReader(InputStreamReader(process.errorStream)).readText()
                val exitCode = process.waitFor()
                check(exitCode == 0) { error.ifBlank { "Privileged command failed ($exitCode)" } }
                output
            }
            callback(result)
        }
    }
    private fun rootAvailable(): Boolean = runCatching {
        val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor() == 0 && output.contains("uid=0")
    }.getOrDefault(false)
}