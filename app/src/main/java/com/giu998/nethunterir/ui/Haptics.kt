package com.giu998.nethunterir.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.View
import android.view.HapticFeedbackConstants

/** Feedback aptico breve, con fallback per Android 7/8. */
class Haptics(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun tap(source: View) {
        source.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        val device = vibrator ?: return
        if (!device.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                device.vibrate(VibrationEffect.createOneShot(24, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                device.vibrate(24)
            }
        } catch (_: RuntimeException) {
            // Il feedback haptico è opzionale: non deve mai interrompere la trasmissione.
        }
    }
}
