package com.jarvis.assistant.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import java.io.File
import kotlin.math.roundToInt

data class ExtendedHardwareSnapshot(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val batteryHealthLabel: String,
    val batteryTempCelsius: Float?,
    val batteryVoltageMv: Int?,
    val batteryTechnology: String?,
    val ramTotalMb: Long,
    val ramAvailableMb: Long,
    val ramUsedMb: Long,
    val isLowMemory: Boolean,
    val storageTotalGb: Double,
    val storageUsedGb: Double,
    val storageFreeGb: Double,
    val networkLabel: String,
    val isOnline: Boolean,
    val isMetered: Boolean,
    val cpuCores: Int,
    val cpuAbis: String,
    val cpuThermalStatus: String,
    val deviceManufacturer: String,
    val deviceModel: String,
    val androidRelease: String,
    val sdkInt: Int,
    val uptimeHours: Double,
    val connectedAudioDevices: List<String>,
    val restrictedNotes: List<String>,
    val capturedAtMillis: Long = System.currentTimeMillis()
) {
    val ramUsedPercent: Int
        get() = if (ramTotalMb > 0L) ((ramUsedMb.toDouble() / ramTotalMb) * 100.0).roundToInt().coerceIn(0, 100) else 0

    val storageUsedPercent: Int
        get() = if (storageTotalGb > 0.0) ((storageUsedGb / storageTotalGb) * 100.0).roundToInt().coerceIn(0, 100) else 0
}

/**
 * Collects genuinely accessible Android device diagnostics via documented public APIs.
 * Never claims access to protected kernel fields (e.g., per-core CPU temp, IMEI, MAC address).
 */
object ExtendedHardwareMonitor {

    fun capture(context: Context): ExtendedHardwareSnapshot {
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt().coerceIn(0, 100) else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        val healthCode = batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val healthLabel = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Degraded / Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Hardware Failure"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }

        val rawTemp = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val tempC = if (rawTemp != Int.MIN_VALUE && rawTemp > -500 && rawTemp < 1500) rawTemp / 10f else null

        val rawVolt = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val voltageMv = rawVolt.takeIf { it > 0 }
        val tech = batteryIntent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.takeIf { it.isNotBlank() }

        // RAM via ActivityManager
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val hasMem = runCatching {
            am?.getMemoryInfo(memInfo)
            memInfo.totalMem > 0L
        }.getOrDefault(false)
        val ramTotalMb = if (hasMem) memInfo.totalMem / (1024L * 1024L) else 0L
        val ramAvailMb = if (hasMem) memInfo.availMem / (1024L * 1024L) else 0L
        val ramUsedMb = (ramTotalMb - ramAvailMb).coerceAtLeast(0L)

        // Internal storage via StatFs
        val (totalGb, usedGb, freeGb) = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
            val free = stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
            Triple(total, (total - free).coerceAtLeast(0.0), free)
        }.getOrDefault(Triple(0.0, 0.0, 0.0))

        // Network connectivity
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val (netLabel, isOnline, isMetered) = readNetworkInfo(cm)

        // Connected audio/output devices (public AudioManager API)
        val audioDevices = readConnectedAudioDevices(context)

        // Thermal note (CPU temp files are restricted on modern Android)
        val cpuThermal = readRestrictedCpuTempLabel()

        val restricted = listOf(
            "CPU per-core clock frequency & voltage are restricted by Android SELinux on non-root devices.",
            "IMEI, serial number, and hardware MAC addresses are blocked by Android privacy policy.",
            if (tempC == null) "Battery temperature sensor is unavailable on this runtime." else "Battery temperature is reported via Android BatteryManager."
        )

        return ExtendedHardwareSnapshot(
            batteryPercent = batteryPct.coerceAtLeast(0),
            isCharging = isCharging,
            batteryHealthLabel = healthLabel,
            batteryTempCelsius = tempC,
            batteryVoltageMv = voltageMv,
            batteryTechnology = tech,
            ramTotalMb = ramTotalMb,
            ramAvailableMb = ramAvailMb,
            ramUsedMb = ramUsedMb,
            isLowMemory = hasMem && memInfo.lowMemory,
            storageTotalGb = totalGb,
            storageUsedGb = usedGb,
            storageFreeGb = freeGb,
            networkLabel = netLabel,
            isOnline = isOnline,
            isMetered = isMetered,
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            cpuAbis = Build.SUPPORTED_ABIS.joinToString(", ").ifBlank { "Unavailable" },
            cpuThermalStatus = cpuThermal,
            deviceManufacturer = Build.MANUFACTURER.orEmpty().ifBlank { "Unknown" },
            deviceModel = Build.MODEL.orEmpty().ifBlank { "Android Device" },
            androidRelease = Build.VERSION.RELEASE.orEmpty().ifBlank { "Unknown" },
            sdkInt = Build.VERSION.SDK_INT,
            uptimeHours = SystemClock.elapsedRealtime() / 3_600_000.0,
            connectedAudioDevices = audioDevices,
            restrictedNotes = restricted
        )
    }

    private fun readNetworkInfo(cm: ConnectivityManager?): Triple<String, Boolean, Boolean> {
        if (cm == null) return Triple("Unavailable", false, false)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val active = cm.activeNetwork ?: return Triple("Offline", false, false)
                val caps = cm.getNetworkCapabilities(active) ?: return Triple("Offline", false, false)
                val internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                val label = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                    else -> if (internet) "Connected" else "Offline"
                }
                Triple(label, internet, !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
            } else {
                @Suppress("DEPRECATION")
                val info = cm.activeNetworkInfo
                @Suppress("DEPRECATION")
                Triple(info?.typeName ?: "Offline", info?.isConnected == true, cm.isActiveNetworkMetered)
            }
        } catch (_: Exception) {
            Triple("Unavailable", false, false)
        }
    }

    private fun readConnectedAudioDevices(context: Context): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return emptyList()
        return runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .mapNotNull { info ->
                    val name = info.productName?.toString()?.trim().orEmpty()
                    val typeLabel = when (info.type) {
                        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Audio"
                        AudioDeviceInfo.TYPE_WIRED_HEADSET,
                        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headset"
                        AudioDeviceInfo.TYPE_USB_HEADSET,
                        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB Audio"
                        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone Speaker"
                        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> return@mapNotNull null
                        else -> return@mapNotNull null
                    }
                    if (name.isNotEmpty() && !name.equals(Build.MODEL, ignoreCase = true)) "$typeLabel ($name)" else typeLabel
                }
                .distinct()
        }.getOrDefault(emptyList())
    }

    private fun readRestrictedCpuTempLabel(): String {
        val candidatePaths = listOf(
            "/sys/class/thermal/thermal_zone0/temp",
            "/sys/class/thermal/thermal_zone1/temp"
        )
        for (path in candidatePaths) {
            try {
                val f = File(path)
                if (f.exists() && f.canRead()) {
                    val v = f.readText().trim().toDoubleOrNull() ?: continue
                    val celsius = if (v > 200.0) v / 1000.0 else v
                    if (celsius in 5.0..120.0) {
                        return String.format(java.util.Locale.US, "%.1f°C (sysfs)", celsius)
                    }
                }
            } catch (_: Exception) {
                // Expected on modern Android SELinux policies
            }
        }
        return "Restricted by Android OS"
    }
}
