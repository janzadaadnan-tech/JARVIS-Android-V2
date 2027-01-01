package com.jarvis.assistant.automation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** The exact Android screen for a missing permission, with a short instruction. */
data class PermissionScreen(val action: String, val needsPackage: Boolean, val guidance: String)

object PermissionGuide {
    const val ACCESSIBILITY = "jarvis.permission.ACCESSIBILITY"
    const val NOTIFICATION_ACCESS = "jarvis.permission.NOTIFICATION_ACCESS"

    fun screenFor(permission: String): PermissionScreen = when (permission) {
        ACCESSIBILITY -> PermissionScreen(
            Settings.ACTION_ACCESSIBILITY_SETTINGS, false, "Turn on JARVIS in Accessibility, then say the command again."
        )
        NOTIFICATION_ACCESS -> PermissionScreen(
            "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS", false, "Allow notification access for JARVIS."
        )
        Manifest.permission.WRITE_SETTINGS -> PermissionScreen(
            Settings.ACTION_MANAGE_WRITE_SETTINGS, true, "Allow JARVIS to modify system settings."
        )
        Manifest.permission.SYSTEM_ALERT_WINDOW -> PermissionScreen(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true, "Allow display over other apps so apps can open from the background."
        )
        else -> PermissionScreen(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true,
            "Open Permissions and allow ${permission.substringAfterLast('.').replace('_', ' ').lowercase()}."
        )
    }

    fun open(context: Context, permission: String): Boolean {
        val screen = screenFor(permission)
        val intent = Intent(screen.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (screen.needsPackage) intent.data = Uri.parse("package:${context.packageName}")
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}
