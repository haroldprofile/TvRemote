package com.harold.tvremote

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Crisp haptic pulses for remote button presses and IR blaster transmissions. */
object Haptics {
    fun vibrateTap(context: Context) = pulse(context, 18L)
    fun vibrateIrBlast(context: Context) = pulse(context, 28L)

    @Suppress("DEPRECATION")
    private fun pulse(context: Context, durationMs: Long) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: RuntimeException) {
            // Never crash if vibration is unavailable or denied.
        }
    }
}
