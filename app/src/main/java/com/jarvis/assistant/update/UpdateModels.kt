package com.jarvis.assistant.update

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val versionCode: Int?,
    val releaseNotes: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val apkSha256: String?,
    val htmlUrl: String,
    val publishedAt: String
)

sealed class AppUpdateState {
    data object Idle : AppUpdateState()
    data object Checking : AppUpdateState()
    data class UpToDate(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val latest: ReleaseInfo
    ) : AppUpdateState()
    data class UpdateAvailable(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val latest: ReleaseInfo
    ) : AppUpdateState()
    data class Downloading(
        val latest: ReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdateState()
    data class ReadyToInstall(
        val latest: ReleaseInfo,
        val apkFilePath: String,
        val needsInstallPermission: Boolean,
        val verifiedCertMatch: Boolean?
    ) : AppUpdateState()
    data class NoReleasesYet(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val message: String
    ) : AppUpdateState()
    data class Error(
        val message: String,
        val canOpenReleasesPage: Boolean = true
    ) : AppUpdateState()
}

sealed class ApkVerificationResult {
    data class Valid(
        val archiveVersionCode: Long,
        val archiveVersionName: String,
        val certMatched: Boolean?
    ) : ApkVerificationResult()

    data class Invalid(val reason: String) : ApkVerificationResult()
}
