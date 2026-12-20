package com.example.pixelmacro.util

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Preferencias de comportamiento de PixelMacro persistidas en SharedPreferences.
 */
object AppPreferences {

    private const val PREFS_NAME = "pixelmacro_prefs"
    private const val KEY_AUTO_STOP_CAPTURE = "auto_stop_capture_on_finish"

    private var initialized = false

    private val _autoStopCaptureOnFinish = MutableStateFlow(false)
    val autoStopCaptureOnFinish: StateFlow<Boolean> = _autoStopCaptureOnFinish.asStateFlow()

    fun init(context: Context) {
        if (initialized) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _autoStopCaptureOnFinish.value = prefs.getBoolean(KEY_AUTO_STOP_CAPTURE, false)
        initialized = true
    }

    fun setAutoStopCaptureOnFinish(context: Context, enabled: Boolean) {
        init(context)
        _autoStopCaptureOnFinish.value = enabled
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_STOP_CAPTURE, enabled)
            .apply()
    }
}
