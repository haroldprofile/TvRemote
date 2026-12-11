package com.harold.tvremote

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Surface
import android.view.accessibility.AccessibilityEvent

/**
 * Watches which app is in the foreground. While one of the packages chosen in
 * Settings ([AppStore.forceRotatePackages]) is foreground, the device rotation
 * is locked to 180° via system settings; when the user leaves that app,
 * auto-rotate is restored.
 *
 * Detection uses the event's own package name first (works even with
 * canRetrieveWindowContent=false, which is required on Samsung One UI),
 * with window/root checks as fallback. A short debounce re-check handles
 * Samsung's split-window announcements where the first event still carries
 * the previous app.
 *
 * Requires: WRITE_SETTINGS granted, and this service enabled in Accessibility.
 */
class ForceRotateAccessibilityService : AccessibilityService() {

    private var currentlyFlipped = false
    private var lastPkg: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val recheck = Runnable { reconcile(lastPkg) }

    override fun onServiceConnected() {
        val info = serviceInfo
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
            AccessibilityEvent.TYPE_WINDOWS_CHANGED
        info.feedbackType = 0
        info.notificationTimeout = 50
        serviceInfo = info
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) return

        // Primary signal: the event's package (no window-content access needed).
        val eventPkg = event.packageName?.toString()?.takeIf { it.isNotBlank() }
        if (eventPkg != null) {
            lastPkg = eventPkg
            reconcile(eventPkg)
            // Samsung often delivers the old app first, then the new one a
            // beat later. Re-reconcile with the freshest known package.
            handler.removeCallbacks(recheck)
            handler.postDelayed(recheck, 350)
            return
        }

        // Fallback: active window root.
        val rootPkg = try {
            rootInActiveWindow?.packageName?.toString()
        } catch (_: Exception) {
            null
        }
        if (!rootPkg.isNullOrBlank()) {
            lastPkg = rootPkg
            reconcile(rootPkg)
        }
    }

    override fun onInterrupt() {
        restoreRotation()
    }

    override fun onDestroy() {
        handler.removeCallbacks(recheck)
        restoreRotation()
        super.onDestroy()
    }

    private fun reconcile(pkg: String?) {
        if (pkg.isNullOrBlank()) return
        // SystemUI / our own window never counts as "user left the app" noise:
        // dialogs and permission sheets keep the underlying app foreground.
        val shouldFlip = pkg in AppStore(this).forceRotatePackages
        if (shouldFlip == currentlyFlipped) return
        val ok = setSystemRotation(flipped = shouldFlip)
        Log.d(TAG, "pkg=$pkg shouldFlip=$shouldFlip applied=$ok canWrite=${Settings.System.canWrite(this)}")
        if (ok) currentlyFlipped = shouldFlip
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
        } catch (e: Exception) {
            Log.w(TAG, "setSystemRotation failed", e)
            false
        }
    }

    private fun restoreRotation() {
        if (!currentlyFlipped) return
        try {
            if (Settings.System.canWrite(this)) restoreRotationInternal()
        } catch (_: Exception) {
        }
        currentlyFlipped = false
    }

    private fun restoreRotationInternal() {
        Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
    }

    companion object {
        private const val TAG = "ForceRotate"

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
