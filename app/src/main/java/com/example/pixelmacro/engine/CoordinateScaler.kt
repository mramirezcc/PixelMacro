package com.example.pixelmacro.engine

import kotlin.math.roundToInt

/**
 * Adapta coordenadas normalizadas [0.0, 1.0] a píxeles reales del dispositivo actual
 * y viceversa, permitiendo portabilidad de macros entre distintas resoluciones.
 */
class CoordinateScaler(
    val screenWidth: Int,
    val screenHeight: Int
) {
    fun toScreenPoint(xNorm: Double, yNorm: Double): Pair<Int, Int> {
        val w = screenWidth.coerceAtLeast(1)
        val h = screenHeight.coerceAtLeast(1)
        val x = (xNorm.coerceIn(0.0, 1.0) * (w - 1)).roundToInt().coerceIn(0, w - 1)
        val y = (yNorm.coerceIn(0.0, 1.0) * (h - 1)).roundToInt().coerceIn(0, h - 1)
        return Pair(x, y)
    }

    companion object {
        fun toNormalized(xPx: Int, yPx: Int, screenWidth: Int, screenHeight: Int): Pair<Double, Double> {
            val w = screenWidth.coerceAtLeast(1)
            val h = screenHeight.coerceAtLeast(1)
            val xNorm = (xPx.toDouble() / w.toDouble()).coerceIn(0.0, 1.0)
            val yNorm = (yPx.toDouble() / h.toDouble()).coerceIn(0.0, 1.0)
            return Pair(xNorm, yNorm)
        }
    }
}
