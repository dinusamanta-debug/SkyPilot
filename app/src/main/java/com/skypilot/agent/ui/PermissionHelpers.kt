package com.skypilot.agent.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.skypilot.agent.accessibility.SkyPilotAccessibilityService
import com.skypilot.agent.core.PermissionStatus
import com.skypilot.agent.core.SessionState

object PermissionHelpers {

    fun refresh(context: Context) {
        val accessibility = SkyPilotAccessibilityService.instance != null || isAccessibilityEnabledInSettings(context)
        val overlay = Settings.canDrawOverlays(context)
        val mic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true

        SessionState.updatePermissions(
            PermissionStatus(
                accessibilityEnabled = accessibility,
                overlayGranted = overlay,
                micGranted = mic,
                notificationsGranted = notif
            )
        )
    }

    private fun isAccessibilityEnabledInSettings(context: Context): Boolean {
        val expected = "${context.packageName}/${SkyPilotAccessibilityService::class.java.canonicalName}"
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    fun openAccessibilitySettings(context: Context) {
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    fun openOverlaySettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
    }
}
