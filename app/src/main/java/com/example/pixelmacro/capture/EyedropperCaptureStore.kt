package com.example.pixelmacro.capture

import com.example.pixelmacro.engine.CoordinateScaler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EyedropperSample(
    val xPx: Int,
    val yPx: Int,
    val xNorm: Double,
    val yNorm: Double,
    val hex: String,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Almacén reactivo en memoria para compartir la última muestra del gotero entre el Overlay y el Editor.
 */
object EyedropperCaptureStore {
    private val _latestSample = MutableStateFlow<EyedropperSample?>(null)
    val latestSample: StateFlow<EyedropperSample?> = _latestSample.asStateFlow()

    fun recordSample(
        xPx: Int,
        yPx: Int,
        screenWidth: Int,
        screenHeight: Int,
        hex: String
    ): EyedropperSample {
        val (xNorm, yNorm) = CoordinateScaler.toNormalized(xPx, yPx, screenWidth, screenHeight)
        val sample = EyedropperSample(
            xPx = xPx,
            yPx = yPx,
            xNorm = xNorm,
            yNorm = yNorm,
            hex = hex
        )
        _latestSample.value = sample
        return sample
    }

    fun clear() {
        _latestSample.value = null
    }
}
