package com.jarvis.assistant.security

import android.app.KeyguardManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.jarvis.assistant.data.security.SecureStore
import org.json.JSONArray
import org.json.JSONObject

enum class SecurityRiskLevel {
    LOW, MEDIUM, HIGH
}

data class SecurityFinding(
    val id: String,
    val title: String,
    val level: SecurityRiskLevel,
    val description: String,
    val recommendation: String,
    val packageName: String? = null
)

data class SecurityScanReport(
    val scannedAppCount: Int,
    val findings: List<SecurityFinding>,
    val permissionChangesDetected: Int,
    val deviceLockSecure: Boolean,
    val encryptionActive: Boolean,
    val scannedAtMillis: Long = System.currentTimeMillis()
) {
    val highRiskCount: Int get() = findings.count { it.level == SecurityRiskLevel.HIGH }
    val mediumRiskCount: Int get() = findings.count { it.level == SecurityRiskLevel.MEDIUM }
}

/**
 * Owner-consent, on-device security auditor.
 * Strictly inspects app permissions and security posture on the owner's own phone —
 * never monitors other users or exfiltrates installed app lists to any server.
 */
class SmartSecurityScanner(private val context: Context) {

    private val secureStore = SecureStore(context)

    fun runScan(encryptionActive: Boolean): SecurityScanReport {
        val findings = mutableListOf<SecurityFinding>()
        val pm = context.packageManager

        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val deviceLockSecure = runCatching { keyguard?.isDeviceSecure == true }.getOrDefault(false)
        if (!deviceLockSecure) {
            findings += SecurityFinding(
                id = "no_screen_lock",
                title = "Device Screen Lock Not Set",
                level = SecurityRiskLevel.HIGH,
                description = "No PIN, pattern, password, or biometric lock protects this phone.",
                recommendation = "Set a screen lock in Android Settings → Security to protect JARVIS memory and apps."
            )
        }

        if (!encryptionActive) {
            findings += SecurityFinding(
                id = "encryption_fallback",
                title = "Hardware Keystore Encryption Inactive",
                level = SecurityRiskLevel.MEDIUM,
                description = "Android Keystore AES-256-GCM encryption could not be verified on this device.",
                recommendation = "Enable a secure screen lock and restart JARVIS."
            )
        }

        val canInstallUnknown = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { pm.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            false
        }
        if (canInstallUnknown) {
            findings += SecurityFinding(
                id = "install_unknown_apps",
                title = "Install Unknown Apps Enabled for JARVIS",
                level = SecurityRiskLevel.LOW,
                description = "JARVIS is allowed to hand off signed APK updates to the Android package installer.",
                recommendation = "Keep this enabled only when installing verified releases from your own repository."
            )
        }

        val previousSnapshot = loadPermissionSnapshot()
        val currentSnapshot = mutableMapOf<String, Set<String>>()
        var permissionChanges = 0
        var scannedCount = 0

        val packages = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
            }
        }.getOrElse { emptyList() }

        for (pkg in packages) {
            val appInfo = pkg.applicationInfo ?: continue
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystem || pkg.packageName == context.packageName) continue
            scannedCount++

            val granted = mutableSetOf<String>()
            val req = pkg.requestedPermissions
            val flags = pkg.requestedPermissionsFlags
            if (req != null && flags != null) {
                for (i in req.indices) {
                    val isGranted = i < flags.size &&
                        (flags[i] and android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                    if (isGranted && req[i] in MONITORED_PERMISSIONS) {
                        granted += req[i]
                    }
                }
            }

            currentSnapshot[pkg.packageName] = granted
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg.packageName)

            val riskReasons = evaluatePermissionRisk(granted)
            if (riskReasons.isNotEmpty()) {
                val level = if (riskReasons.size >= 2) SecurityRiskLevel.HIGH else SecurityRiskLevel.MEDIUM
                findings += SecurityFinding(
                    id = "risk_${pkg.packageName}",
                    title = "$label (${riskReasons.first()})",
                    level = level,
                    description = "Granted sensitive combo: ${granted.joinToString(", ") { shortPerm(it) }}.",
                    recommendation = "Open Android App Info for $label if you do not trust these permissions.",
                    packageName = pkg.packageName
                )
            }

            val prevPerms = previousSnapshot[pkg.packageName]
            if (prevPerms != null) {
                val newlyAdded = granted - prevPerms
                if (newlyAdded.isNotEmpty()) {
                    permissionChanges += newlyAdded.size
                    findings += SecurityFinding(
                        id = "delta_${pkg.packageName}",
                        title = "New permissions granted to $label",
                        level = SecurityRiskLevel.MEDIUM,
                        description = "Newly granted since last scan: ${newlyAdded.joinToString(", ") { shortPerm(it) }}.",
                        recommendation = "Review recent app updates or permission prompts for $label.",
                        packageName = pkg.packageName
                    )
                }
            }
        }

        savePermissionSnapshot(currentSnapshot)

        val sortedFindings = findings.sortedByDescending { it.level.ordinal }
        return SecurityScanReport(
            scannedAppCount = scannedCount,
            findings = sortedFindings,
            permissionChangesDetected = permissionChanges,
            deviceLockSecure = deviceLockSecure,
            encryptionActive = encryptionActive
        )
    }

    private fun loadPermissionSnapshot(): Map<String, Set<String>> {
        val raw = secureStore.getString(KEY_PERM_SNAPSHOT) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { pkg ->
                    val arr = obj.optJSONArray(pkg) ?: JSONArray()
                    val perms = buildSet {
                        for (i in 0 until arr.length()) {
                            add(arr.getString(i))
                        }
                    }
                    put(pkg, perms)
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun savePermissionSnapshot(snapshot: Map<String, Set<String>>) {
        runCatching {
            val obj = JSONObject()
            snapshot.entries.take(150).forEach { (pkg, perms) ->
                val arr = JSONArray()
                perms.forEach { arr.put(it) }
                obj.put(pkg, arr)
            }
            secureStore.putString(KEY_PERM_SNAPSHOT, obj.toString())
        }
    }

    companion object {
        private const val KEY_PERM_SNAPSHOT = "security_perm_snapshot"

        val MONITORED_PERMISSIONS: Set<String> = setOf(
            "android.permission.CAMERA",
            "android.permission.RECORD_AUDIO",
            "android.permission.READ_CONTACTS",
            "android.permission.READ_SMS",
            "android.permission.SEND_SMS",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.SYSTEM_ALERT_WINDOW",
            "android.permission.BIND_ACCESSIBILITY_SERVICE",
            "android.permission.INTERNET",
            "android.permission.REQUEST_INSTALL_PACKAGES"
        )

        fun evaluatePermissionRisk(granted: Set<String>): List<String> {
            val reasons = mutableListOf<String>()
            val hasNet = "android.permission.INTERNET" in granted
            if ("android.permission.SYSTEM_ALERT_WINDOW" in granted &&
                "android.permission.BIND_ACCESSIBILITY_SERVICE" in granted
            ) {
                reasons += "Overlay + Accessibility combo"
            }
            if ("android.permission.READ_SMS" in granted && hasNet &&
                "android.permission.SEND_SMS" in granted
            ) {
                reasons += "SMS read/send + Internet"
            }
            if ("android.permission.CAMERA" in granted &&
                "android.permission.RECORD_AUDIO" in granted &&
                "android.permission.READ_CONTACTS" in granted && hasNet
            ) {
                reasons += "Camera + Mic + Contacts + Internet"
            }
            if ("android.permission.REQUEST_INSTALL_PACKAGES" in granted && hasNet) {
                reasons += "Can install external APKs"
            }
            return reasons
        }

        private fun shortPerm(permission: String): String =
            permission.substringAfterLast('.')
    }
}
