package com.jarvis.assistant.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.data.model.PhoneActionResult
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

class AppUpdateManager(
    private val context: Context
) {

    fun getInstalledVersionInfo(): Pair<String, Int> {
        return try {
            val info = getPackageInfoCompat(context.packageName, 0)
            val vName = info.versionName ?: "2.0"
            val vCode = getLongVersionCodeCompat(info).toInt()
            vName to vCode
        } catch (_: Exception) {
            "2.0" to 1
        }
    }

    fun getInstalledCertSha256(): String? {
        return try {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            val info = getPackageInfoCompat(context.packageName, flags)
            extractFirstCertSha256(info)
        } catch (_: Exception) {
            null
        }
    }

    fun checkForUpdates(
        currentVersionName: String,
        currentVersionCode: Int,
        releaseApiUrl: String = JarvisConfig.GITHUB_LATEST_RELEASE_URL
    ): AppUpdateState {
        if (!isAllowedGitHubUrl(releaseApiUrl)) {
            return AppUpdateState.Error("Update URL is not an allowed GitHub HTTPS endpoint.")
        }

        var connection: HttpURLConnection? = null
        return try {
            connection = openValidatedConnection(
                startUrl = releaseApiUrl,
                acceptHeader = "application/vnd.github+json",
                userAgent = "JARVIS-Android-V2/$currentVersionName"
            )
            val code = connection.responseCode
            when (code) {
                HttpURLConnection.HTTP_OK -> {
                    val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val release = parseReleaseJson(body)
                        ?: return AppUpdateState.NoReleasesYet(
                            currentVersionName = currentVersionName,
                            currentVersionCode = currentVersionCode,
                            message = "Latest GitHub Release does not contain an APK asset yet."
                        )
                    if (isUpdateAvailable(currentVersionName, currentVersionCode, release)) {
                        AppUpdateState.UpdateAvailable(currentVersionName, currentVersionCode, release)
                    } else {
                        AppUpdateState.UpToDate(currentVersionName, currentVersionCode, release)
                    }
                }
                HttpURLConnection.HTTP_NOT_FOUND -> AppUpdateState.NoReleasesYet(
                    currentVersionName = currentVersionName,
                    currentVersionCode = currentVersionCode,
                    message = "No public GitHub Release found yet for ${JarvisConfig.GITHUB_OWNER}/${JarvisConfig.GITHUB_REPO}. If the repo is private, open Releases in your browser or make a release public."
                )
                HttpURLConnection.HTTP_FORBIDDEN, 429 -> AppUpdateState.Error(
                    "GitHub rate limit reached. Please try again in a few minutes or open Releases in your browser."
                )
                else -> AppUpdateState.Error(
                    "Could not check GitHub Releases (HTTP $code). Please try again later."
                )
            }
        } catch (e: Exception) {
            AppUpdateState.Error(
                "Update check failed: ${e.localizedMessage ?: "Check your internet connection."}"
            )
        } finally {
            connection?.disconnect()
        }
    }

    fun downloadAndVerifyApk(
        release: ReleaseInfo,
        currentVersionCode: Int,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<Pair<File, ApkVerificationResult.Valid>> {
        if (!isAllowedGitHubUrl(release.apkDownloadUrl)) {
            return Result.failure(IllegalArgumentException("Refused to download APK from an untrusted URL."))
        }

        val updatesDir = File(context.cacheDir, UPDATES_CACHE_DIR).apply { mkdirs() }
        // Remove stale previously downloaded APKs so cache stays small.
        updatesDir.listFiles()?.forEach { old ->
            if (old.isFile && old.name.endsWith(".apk", ignoreCase = true)) {
                old.delete()
            }
        }

        val safeName = sanitizeApkFileName(release.apkName)
        val tempFile = File(updatesDir, "$safeName.part")
        val targetFile = File(updatesDir, safeName)

        // Strict path confinement check inside cache/updates/.
        val dirCanonical = updatesDir.canonicalPath + File.separator
        if (!targetFile.canonicalPath.startsWith(dirCanonical) || !tempFile.canonicalPath.startsWith(dirCanonical)) {
            return Result.failure(SecurityException("Invalid update file path."))
        }

        var connection: HttpURLConnection? = null
        return try {
            val (installedName, _) = getInstalledVersionInfo()
            connection = openValidatedConnection(
                startUrl = release.apkDownloadUrl,
                acceptHeader = "application/octet-stream",
                userAgent = "JARVIS-Android-V2/$installedName"
            )
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                return Result.failure(IllegalStateException("APK download failed (HTTP $code)."))
            }

            val contentLength = connection.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes
            if (contentLength > JarvisConfig.MAX_UPDATE_APK_BYTES) {
                return Result.failure(IllegalStateException("APK file exceeds the maximum allowed size."))
            }

            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        downloaded += read
                        if (downloaded > JarvisConfig.MAX_UPDATE_APK_BYTES) {
                            throw IllegalStateException("Download aborted: APK exceeded size limit.")
                        }
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                        onProgress(downloaded, contentLength)
                    }
                    output.fd.sync()
                }
            }

            if (downloaded < 1024L) {
                tempFile.delete()
                return Result.failure(IllegalStateException("Downloaded file is too small to be a valid APK."))
            }

            val computedSha256 = digest.digest().toHex()
            val expectedSha256 = release.apkSha256?.lowercase()?.removePrefix("sha256:")?.trim()
            if (!expectedSha256.isNullOrEmpty() && computedSha256 != expectedSha256) {
                tempFile.delete()
                return Result.failure(
                    SecurityException("APK checksum verification failed. The download may be incomplete or altered.")
                )
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            when (val verification = verifyDownloadedApk(targetFile, currentVersionCode)) {
                is ApkVerificationResult.Valid -> Result.success(targetFile to verification)
                is ApkVerificationResult.Invalid -> {
                    targetFile.delete()
                    Result.failure(IllegalStateException(verification.reason))
                }
            }
        } catch (e: Exception) {
            tempFile.delete()
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    fun verifyDownloadedApk(apkFile: File, currentVersionCode: Int): ApkVerificationResult {
        if (!apkFile.exists() || apkFile.length() < 1024L) {
            return ApkVerificationResult.Invalid("Update APK file is missing or incomplete.")
        }

        val pm = context.packageManager
        val archiveInfo = getPackageArchiveInfoCompat(pm, apkFile.absolutePath, includeSignatures = true)
            ?: return ApkVerificationResult.Invalid("Downloaded file is not a valid Android APK.")

        if (archiveInfo.packageName != context.packageName) {
            return ApkVerificationResult.Invalid(
                "Update rejected: package ID (${archiveInfo.packageName}) does not match ${context.packageName}."
            )
        }

        val archiveVersionCode = getLongVersionCodeCompat(archiveInfo)
        val archiveVersionName = archiveInfo.versionName ?: "unknown"
        if (archiveVersionCode <= currentVersionCode.toLong()) {
            return ApkVerificationResult.Invalid(
                "Downloaded APK versionCode ($archiveVersionCode) is not newer than installed ($currentVersionCode)."
            )
        }

        val installedCert = getInstalledCertSha256()
        val archiveCert = extractFirstCertSha256(archiveInfo)
        val certMatched: Boolean? = if (installedCert != null && archiveCert != null) {
            installedCert.equals(archiveCert, ignoreCase = true)
        } else {
            null
        }

        if (certMatched == false) {
            return ApkVerificationResult.Invalid(
                "Signing certificate mismatch: this APK was signed with a different key than your installed JARVIS app. Android cannot update in place without uninstalling. Rebuild using the same signing keystore."
            )
        }

        return ApkVerificationResult.Valid(
            archiveVersionCode = archiveVersionCode,
            archiveVersionName = archiveVersionName,
            certMatched = certMatched
        )
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(): PhoneActionResult {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (startActivitySafe(intent)) {
                PhoneActionResult.Success("Enable \"Allow from this source\" for JARVIS, then return and tap Install Update.")
            } else {
                PhoneActionResult.Failed("Could not open Install Unknown Apps settings on this device.")
            }
        } else {
            PhoneActionResult.Success("Android install permission is already available on this OS version.")
        }
    }

    fun launchApkInstaller(apkFilePath: String): PhoneActionResult {
        val updatesDir = File(context.cacheDir, UPDATES_CACHE_DIR)
        val apkFile = File(apkFilePath)
        val dirCanonical = updatesDir.canonicalPath + File.separator
        if (!apkFile.exists() || !apkFile.canonicalPath.startsWith(dirCanonical)) {
            return PhoneActionResult.Failed("Update APK is no longer available. Please download it again.")
        }

        if (!canRequestPackageInstalls()) {
            openInstallPermissionSettings()
            return PhoneActionResult.NeedsPermission(
                "android.permission.REQUEST_INSTALL_PACKAGES",
                "Allow JARVIS to install app updates in Android Settings, then return and tap Install Update."
            )
        }

        return try {
            val authority = "${context.packageName}.fileprovider"
            val apkUri = FileProvider.getUriForFile(context, authority, apkFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (startActivitySafe(installIntent)) {
                PhoneActionResult.Success("Opened Android installer. Confirm Update to keep all your JARVIS memories, tasks, and settings.")
            } else {
                PhoneActionResult.Failed("No Android package installer available to open the update.")
            }
        } catch (e: Exception) {
            PhoneActionResult.Failed("Could not launch installer: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    fun openReleasesPage(url: String = JarvisConfig.GITHUB_RELEASES_PAGE_URL): PhoneActionResult {
        if (!isAllowedGitHubUrl(url)) {
            return PhoneActionResult.Failed("Invalid releases URL.")
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (startActivitySafe(intent)) {
            PhoneActionResult.Success("Opened GitHub Releases in your browser.")
        } else {
            PhoneActionResult.Failed("No browser available to open GitHub Releases.")
        }
    }

    private fun openValidatedConnection(
        startUrl: String,
        acceptHeader: String,
        userAgent: String
    ): HttpURLConnection {
        var currentUrl = startUrl
        var redirects = 0
        while (redirects <= MAX_REDIRECTS) {
            if (!isAllowedGitHubUrl(currentUrl)) {
                throw SecurityException("Blocked redirect to untrusted host.")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = JarvisConfig.UPDATE_CONNECT_TIMEOUT_MS
                readTimeout = JarvisConfig.UPDATE_READ_TIMEOUT_MS
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("User-Agent", userAgent)
            }
            val status = conn.responseCode
            if (status in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect missing Location header.")
                }
                currentUrl = URI(currentUrl).resolve(location).toString()
                redirects++
                continue
            }
            return conn
        }
        throw IllegalStateException("Too many redirects while contacting GitHub.")
    }

    @Suppress("DEPRECATION")
    private fun getPackageInfoCompat(pkgName: String, flags: Int): PackageInfo {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            context.packageManager.getPackageInfo(pkgName, flags)
        }
    }

    @Suppress("DEPRECATION")
    private fun getPackageArchiveInfoCompat(
        pm: PackageManager,
        archivePath: String,
        includeSignatures: Boolean
    ): PackageInfo? {
        val flags = if (includeSignatures) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
        } else {
            0
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(archivePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(archivePath, flags)
        }
    }

    private fun startActivitySafe(intent: Intent): Boolean {
        return try {
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val UPDATES_CACHE_DIR = "updates"
        private const val MAX_REDIRECTS = 5

        private val ALLOWED_GITHUB_HOSTS = setOf(
            "api.github.com",
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "github-releases.githubusercontent.com"
        )

        private val VERSION_CODE_REGEX = Regex(
            """(?i)(?:versioncode|version_code|build)\s*[:=#]?\s*(\d{1,9})"""
        )
        private val TAG_BUILD_SUFFIX_REGEX = Regex(
            """(?i)[-_+]b(\d{1,9})$"""
        )
        private val SHA256_HEX_REGEX = Regex("""(?i)\b([0-9a-f]{64})\b""")

        internal fun isAllowedGitHubUrl(rawUrl: String): Boolean {
            return try {
                val uri = URI(rawUrl.trim())
                val scheme = uri.scheme?.lowercase() ?: return false
                val host = uri.host?.lowercase() ?: return false
                if (scheme != "https") return false
                if (uri.userInfo != null) return false
                host in ALLOWED_GITHUB_HOSTS
            } catch (_: Exception) {
                false
            }
        }

        internal fun sanitizeApkFileName(rawName: String): String {
            val base = rawName.substringAfterLast('/').substringAfterLast('\\')
            val cleaned = base.replace(Regex("""[^A-Za-z0-9._\-]"""), "_").take(100)
            val withExt = if (cleaned.endsWith(".apk", ignoreCase = true)) cleaned else "$cleaned.apk"
            return withExt.ifBlank { "jarvis-update.apk" }
        }

        internal fun normalizeVersion(raw: String): String {
            val withoutPrefix = raw.trim().removePrefix("v").removePrefix("V")
            return withoutPrefix
                .substringBefore('-')
                .substringBefore('+')
                .trim()
                .ifEmpty { raw.trim() }
        }

        internal fun compareSemanticVersions(local: String, remote: String): Int {
            val localParts = normalizeVersion(local).split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
            val remoteParts = normalizeVersion(remote).split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
            val maxLen = maxOf(localParts.size, remoteParts.size)
            for (i in 0 until maxLen) {
                val l = localParts.getOrElse(i) { 0 }
                val r = remoteParts.getOrElse(i) { 0 }
                if (r != l) return r.compareTo(l)
            }
            return 0
        }

        internal fun isUpdateAvailable(
            currentVersionName: String,
            currentVersionCode: Int,
            release: ReleaseInfo
        ): Boolean {
            if (release.versionCode != null) {
                return release.versionCode > currentVersionCode
            }
            return compareSemanticVersions(currentVersionName, release.versionName) > 0
        }

        internal fun parseReleaseJson(jsonString: String): ReleaseInfo? {
            return try {
                val root = JSONObject(jsonString)
                if (root.optBoolean("draft", false)) return null
                val tagName = root.optString("tag_name", "").trim()
                if (tagName.isEmpty()) return null

                val body = root.optString("body", "").trim()
                val htmlUrl = root.optString("html_url", JarvisConfig.GITHUB_RELEASES_PAGE_URL)
                    .takeIf { isAllowedGitHubUrl(it) } ?: JarvisConfig.GITHUB_RELEASES_PAGE_URL
                val publishedAt = root.optString("published_at", "")

                val assets = root.optJSONArray("assets") ?: return null
                var chosenName = ""
                var chosenUrl = ""
                var chosenSize = 0L
                var chosenDigest: String? = null
                var bestScore = -1

                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "").trim()
                    val downloadUrl = asset.optString("browser_download_url", "").trim()
                    if (!name.endsWith(".apk", ignoreCase = true)) continue
                    if (!isAllowedGitHubUrl(downloadUrl)) continue

                    val lower = name.lowercase()
                    val score = when {
                        lower.contains("jarvis") && lower.contains("release") -> 4
                        lower.contains("jarvis") && !lower.contains("debug") -> 3
                        lower.contains("release") -> 2
                        !lower.contains("debug") -> 1
                        else -> 0
                    }
                    if (score > bestScore) {
                        bestScore = score
                        chosenName = name
                        chosenUrl = downloadUrl
                        chosenSize = asset.optLong("size", 0L)
                        val apiDigest = asset.optString("digest", "").trim()
                        chosenDigest = if (apiDigest.startsWith("sha256:", ignoreCase = true)) {
                            SHA256_HEX_REGEX.find(apiDigest)?.groupValues?.get(1)?.lowercase()
                        } else {
                            null
                        }
                    }
                }

                if (chosenUrl.isEmpty()) return null

                val bodyVersionCode = VERSION_CODE_REGEX.find(body)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: TAG_BUILD_SUFFIX_REGEX.find(tagName)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: TAG_BUILD_SUFFIX_REGEX.find(chosenName.removeSuffix(".apk"))?.groupValues?.getOrNull(1)?.toIntOrNull()

                val fallbackSha256 = chosenDigest ?: Regex("""(?i)sha-?256\s*[:=]\s*([0-9a-f]{64})""")
                    .find(body)?.groupValues?.getOrNull(1)?.lowercase()

                ReleaseInfo(
                    tagName = tagName,
                    versionName = normalizeVersion(tagName),
                    versionCode = bodyVersionCode,
                    releaseNotes = body,
                    apkName = chosenName,
                    apkDownloadUrl = chosenUrl,
                    apkSizeBytes = chosenSize,
                    apkSha256 = fallbackSha256,
                    htmlUrl = htmlUrl,
                    publishedAt = publishedAt
                )
            } catch (_: Exception) {
                null
            }
        }

        internal fun getLongVersionCodeCompat(info: PackageInfo): Long {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        }

        internal fun extractFirstCertSha256(info: PackageInfo): String? {
            return try {
                val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val signingInfo = info.signingInfo
                    if (signingInfo != null) {
                        val signers = if (signingInfo.hasMultipleSigners()) {
                            signingInfo.apkContentsSigners
                        } else {
                            signingInfo.signingCertificateHistory
                        }
                        signers?.firstOrNull()?.toByteArray()
                    } else {
                        @Suppress("DEPRECATION")
                        info.signatures?.firstOrNull()?.toByteArray()
                    }
                } else {
                    @Suppress("DEPRECATION")
                    info.signatures?.firstOrNull()?.toByteArray()
                } ?: return null

                MessageDigest.getInstance("SHA-256").digest(certBytes).toHex()
            } catch (_: Exception) {
                null
            }
        }

        internal fun formatCertFingerprintShort(sha256Hex: String?): String {
            if (sha256Hex.isNullOrBlank() || sha256Hex.length < 16) return "Unavailable"
            val upper = sha256Hex.uppercase()
            return "${upper.take(8)}...${upper.takeLast(8)}"
        }

        internal fun formatBytes(bytes: Long): String {
            return when {
                bytes <= 0L -> "Unknown size"
                bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes.toDouble() / (1024.0 * 1024.0))
                bytes >= 1024L -> String.format("%.0f KB", bytes.toDouble() / 1024.0)
                else -> "$bytes B"
            }
        }

        private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    }
}
