package com.jarvis.assistant.youtube

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

data class YouTubeBridgeStatus(
    val studioAppInstalled: Boolean,
    val oauthConfigured: Boolean = false,
    val requiresExternalOAuthSetup: Boolean = true,
    val summary: String
)

/**
 * Honest YouTube Creator integration.
 * Opening YouTube Studio (app or web) works immediately. Direct video upload, editing, deletion,
 * and channel analytics via YouTube Data API v3 require an external Google Cloud OAuth 2.0 Client ID
 * and app signing SHA-1 fingerprint setup, so those actions are intentionally NOT faked.
 */
object YouTubeChannelBridge {

    private const val STUDIO_PACKAGE = "com.google.android.apps.youtube.creator"
    private const val STUDIO_WEB_URL = "https://studio.youtube.com"

    fun checkStatus(context: Context): YouTubeBridgeStatus {
        val installed = isStudioAppInstalled(context)
        val summary = if (installed) {
            "YouTube Studio app detected. Direct Data API upload/stats requires external Google Cloud OAuth Client ID setup."
        } else {
            "YouTube Studio app not installed; web Studio link is available. Data API upload/stats requires external OAuth setup."
        }
        return YouTubeBridgeStatus(
            studioAppInstalled = installed,
            oauthConfigured = false,
            requiresExternalOAuthSetup = true,
            summary = summary
        )
    }

    fun isStudioAppInstalled(context: Context): Boolean = try {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(STUDIO_PACKAGE, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(STUDIO_PACKAGE, 0)
        }
        true
    } catch (_: Exception) {
        false
    }

    fun openYouTubeStudio(context: Context): Result<String> {
        return try {
            val launch = context.packageManager.getLaunchIntentForPackage(STUDIO_PACKAGE)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                Result.success("Opened YouTube Studio app.")
            } else {
                val web = Intent(Intent.ACTION_VIEW, Uri.parse(STUDIO_WEB_URL)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(web)
                Result.success("Opened YouTube Studio in browser.")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
