package es.soutullo.blitter.android

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/**
 * The vibrations of the app. They are not the ones of the system for touching the screen, which are off in many phones: the
 * user turns these off in the app.
 */
internal class Vibrations(context: Context) {
    private val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(VibratorManager::class.java).defaultVibrator else context.getSystemService(Vibrator::class.java)
    val possible = vibrator?.hasVibrator() == true

    /** False if the app has none for [type]. */
    @SuppressLint("InlinedApi")
    fun play(type: HapticFeedbackType): Boolean = when (type) {
        HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff -> play(VibrationEffect.EFFECT_CLICK, 20)
        HapticFeedbackType.SegmentTick -> play(VibrationEffect.EFFECT_TICK, 10)
        HapticFeedbackType.LongPress -> play(VibrationEffect.EFFECT_HEAVY_CLICK, 35)
        HapticFeedbackType.Confirm -> play(VibrationEffect.EFFECT_DOUBLE_CLICK, 60)
        else -> false
    }

    /** [effect] is the one of each phone. Before Android 10 there were none, only for how many [milliseconds]. */
    private fun play(effect: Int, milliseconds: Long): Boolean {
        val vibrator = vibrator ?: return true
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                vibrator.vibrate(VibrationEffect.createPredefined(effect), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> vibrator.vibrate(VibrationEffect.createPredefined(effect))
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> vibrator.vibrate(VibrationEffect.createOneShot(milliseconds, VibrationEffect.DEFAULT_AMPLITUDE))
            else -> @Suppress("DEPRECATION") vibrator.vibrate(milliseconds)
        }
        return true
    }
}
