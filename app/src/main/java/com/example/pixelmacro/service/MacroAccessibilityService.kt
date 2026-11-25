package com.example.pixelmacro.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.random.Random

/**
 * Servicio de Accesibilidad encargado de interactuar con la pantalla
 * e inyectar toques, deslizamientos y gestos de forma programática sin necesidad de Root.
 */
class MacroAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "MacroAccessibilityService conectado.")
        instance = this
        _isRunning.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Reservado para escuchar cambios de ventana o paquetes si es necesario.
    }

    override fun onInterrupt() {
        Log.w(TAG, "MacroAccessibilityService interrumpido por el sistema.")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        Log.i(TAG, "MacroAccessibilityService desconectado.")
        instance = null
        _isRunning.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        _isRunning.value = false
    }

    /**
     * Inyecta una pulsación (tap) en las coordenadas (x, y) con una duración en milisegundos.
     */
    suspend fun performTap(x: Int, y: Int, durationMs: Long = 50L): Boolean =
        suspendCancellableCoroutine { continuation ->
            val path = Path().apply {
                moveTo(x.toFloat(), y.toFloat())
            }

            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(1L))
            val gesture = GestureDescription.Builder().addStroke(stroke).build()

            val dispatched = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    super.onCompleted(gestureDescription)
                    if (continuation.isActive) continuation.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    super.onCancelled(gestureDescription)
                    if (continuation.isActive) continuation.resume(false)
                }
            }, null)

            if (!dispatched && continuation.isActive) {
                continuation.resume(false)
            }
        }

    /**
     * Inyecta una pulsación con variación aleatoria (jitter) en coordenadas y duración,
     * diseñado para evitar la detección por patrones fijos en juegos idle.
     */
    suspend fun performTapWithJitter(
        x: Int,
        y: Int,
        jitterRadius: Int = 3,
        durationMs: Long = 50L
    ): Boolean {
        val offsetX = if (jitterRadius > 0) Random.nextInt(-jitterRadius, jitterRadius + 1) else 0
        val offsetY = if (jitterRadius > 0) Random.nextInt(-jitterRadius, jitterRadius + 1) else 0
        val targetX = (x + offsetX).coerceAtLeast(0)
        val targetY = (y + offsetY).coerceAtLeast(0)

        // Variación ligera en la duración del toque (+- 10%)
        val jitterDuration = (durationMs + Random.nextLong(-5L, 6L)).coerceAtLeast(10L)

        return performTap(targetX, targetY, jitterDuration)
    }

    /**
     * Inyecta una pulsación larga (Long Press).
     */
    suspend fun performLongPress(x: Int, y: Int, durationMs: Long = 800L): Boolean {
        return performTap(x, y, durationMs.coerceAtLeast(400L))
    }

    /**
     * Inyecta un desplazamiento táctil (swipe / scroll) entre dos puntos.
     */
    suspend fun performSwipe(
        startX: Int,
        startY: Int,
        endX: Int,
        endY: Int,
        durationMs: Long = 300L
    ): Boolean = suspendCancellableCoroutine { continuation ->
        val path = Path().apply {
            moveTo(startX.toFloat(), startY.toFloat())
            lineTo(endX.toFloat(), endY.toFloat())
        }

        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(1L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        val dispatched = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                super.onCompleted(gestureDescription)
                if (continuation.isActive) continuation.resume(true)
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                super.onCancelled(gestureDescription)
                if (continuation.isActive) continuation.resume(false)
            }
        }, null)

        if (!dispatched && continuation.isActive) {
            continuation.resume(false)
        }
    }

    companion object {
        private const val TAG = "MacroAccessibility"

        private var instance: MacroAccessibilityService? = null
        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun isConnected(): Boolean = instance != null && _isRunning.value

        fun getInstance(): MacroAccessibilityService? = instance
    }
}
