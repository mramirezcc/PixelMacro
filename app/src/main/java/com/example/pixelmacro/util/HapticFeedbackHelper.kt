package com.example.pixelmacro.util

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Utilidad de vibración háptica breve para confirmar inicio y parada de macros.
 */
object HapticFeedbackHelper {

    fun pulseStart(context: Context) {
        vibrate(context, VibrationEffect.createOneShot(30L, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    fun pulseStop(context: Context) {
        val timings = longArrayOf(0L, 40L, 45L, 40L)
        val amplitudes = intArrayOf(0, VibrationEffect.DEFAULT_AMPLITUDE, 0, VibrationEffect.DEFAULT_AMPLITUDE)
        vibrate(context, VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    private fun vibrate(context: Context, effect: VibrationEffect) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(effect)
            }
        } catch (_: Exception) {
        }
    }
}
