package com.example.pixelmacro.gesture

import com.example.pixelmacro.service.MacroAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface GestureResult {
    data object Success : GestureResult
    data object ServiceNotConnected : GestureResult
    data class Failed(val reason: String = "El sistema rechazó el gesto") : GestureResult
}

object GestureManager {

    /**
     * Comprueba si el motor de gestos está disponible.
     */
    fun isReady(): Boolean = MacroAccessibilityService.isConnected()

    /**
     * Ejecuta una pulsación (tap) con opción de jitter.
     */
    suspend fun tap(
        x: Int,
        y: Int,
        durationMs: Long = 50L,
        jitterRadius: Int = 0
    ): GestureResult = withContext(Dispatchers.Default) {
        val service = MacroAccessibilityService.getInstance()
            ?: return@withContext GestureResult.ServiceNotConnected

        val success = if (jitterRadius > 0) {
            service.performTapWithJitter(x, y, jitterRadius, durationMs)
        } else {
            service.performTap(x, y, durationMs)
        }

        if (success) GestureResult.Success else GestureResult.Failed()
    }

    /**
     * Ejecuta una pulsación larga (Long Press).
     */
    suspend fun longPress(
        x: Int,
        y: Int,
        durationMs: Long = 800L
    ): GestureResult = withContext(Dispatchers.Default) {
        val service = MacroAccessibilityService.getInstance()
            ?: return@withContext GestureResult.ServiceNotConnected

        val success = service.performLongPress(x, y, durationMs)
        if (success) GestureResult.Success else GestureResult.Failed()
    }

    /**
     * Ejecuta un desplazamiento táctil (swipe).
     */
    suspend fun swipe(
        startX: Int,
        startY: Int,
        endX: Int,
        endY: Int,
        durationMs: Long = 300L
    ): GestureResult = withContext(Dispatchers.Default) {
        val service = MacroAccessibilityService.getInstance()
            ?: return@withContext GestureResult.ServiceNotConnected

        val success = service.performSwipe(startX, startY, endX, endY, durationMs)
        if (success) GestureResult.Success else GestureResult.Failed()
    }
}
