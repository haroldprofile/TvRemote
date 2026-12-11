package com.harold.tvremote

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.Surface
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Watches which app is in the foreground. While one of the packages chosen in
 * Settings ([AppStore.forceRotatePackages]) is foreground, the device rotation
 * is locked to 180° (upside down) via system settings; when the user leaves
 * that app, auto-rotate is restored.
 *
 * Requires: WRITE_SETTINGS ("Modify system settings") granted by the user, and
 * this service enabled in Android Accessibility settings. Does nothing if the
 * WRITE_SETTINGS grant is missing.
 */
class ForceRotateAccessibilityService : AccessibilityService() {

    private var currentlyFlipped = false

    override fun onServiceConnected() {
        val info = serviceInfo
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
            AccessibilityEvent.TYPE_WINDOWS_CHANGED
        info.feedbackType = 0 // no spoken/haptic feedback
        info.notificationTimeout = 100
        serviceInfo = info
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) return

        val pkg = foregroundPackage() ?: return
        val shouldFlip = pkg in AppStore(this).forceRotatePackages
        if (shouldFlip == currentlyFlipped) return
        if (!setSystemRotation(flipped = shouldFlip)) return
        currentlyFlipped = shouldFlip
    }

    override fun onInterrupt() {
        restoreRotation()
    }

    override fun onDestroy() {
        restoreRotation()
        super.onDestroy()
    }

    /** Package of the focused app window, or null if none can be determined. */
    private fun foregroundPackage(): String? {
        val focused = try {
            windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused }
        } catch (_: SecurityException) {
            null
        }
        val pkg = focused?.root?.packageName?.toString()
        if (!pkg.isNullOrBlank()) return pkg

        // Fallback: active window's root package.
        return try {
            rootInActiveWindow?.packageName?.toString()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Locks rotation to 180° (flipped=true) or restores auto-rotate.
     * Returns false when the WRITE_SETTINGS grant is missing.
     */
    private fun setSystemRotation(flipped: Boolean): Boolean {
        if (!Settings.System.canWrite(this)) return false
        return try {
            if (flipped) {
                Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
                Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, Surface.ROTATION_180)
            } else {
                restoreRotationInternal()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun restoreRotation() {
        if (!currentlyFlipped) return
        try {
            restoreRotationInternal()
        } catch (_: Exception) {
            // Nothing sensible to do; next foreground check will reconcile.
        }
        currentlyFlipped = false
    }

    private fun restoreRotationInternal() {
        Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
    }

    companion object {
        /** True when this service is enabled by the user in Accessibility settings. */
        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, ForceRotateAccessibilityService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
        }

        /** True when "Modify system settings" (WRITE_SETTINGS) has been granted. */
        fun canWriteSettings(context: Context): Boolean = Settings.System.canWrite(context)
    }
}
