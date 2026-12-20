package com.example.pixelmacro.engine

import com.example.pixelmacro.domain.model.ColorRef
import com.example.pixelmacro.domain.model.Macro
import com.example.pixelmacro.domain.model.MacroVariable
import com.example.pixelmacro.domain.model.PointRef
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Contexto en memoria para una ejecución activa de macro: variables, cronómetros,
 * escalador de coordenadas y señales de flujo (BREAK / STOP).
 */
class MacroExecutionContext(
    macro: Macro,
    screenWidth: Int,
    screenHeight: Int,
    private val elapsedRealtimeProvider: () -> Long
) {
    val scaler = CoordinateScaler(screenWidth, screenHeight)

    private val pointVars: Map<String, MacroVariable.PointVar> = macro.variables
        .filterIsInstance<MacroVariable.PointVar>()
        .associateBy { it.name }

    private val colorVars: Map<String, MacroVariable.ColorVar> = macro.variables
        .filterIsInstance<MacroVariable.ColorVar>()
        .associateBy { it.name }

    private val intVars: MutableMap<String, Int> = macro.variables
        .filterIsInstance<MacroVariable.IntVar>()
        .associate { it.name to it.initialValue }
        .toMutableMap()

    private val timerStartMs: MutableMap<String, Long> = mutableMapOf()

    @Volatile
    var breakSignal: Boolean = false

    @Volatile
    var stopSignal: Boolean = false

    var iterationCount: Int = 0

    fun resolvePoint(ref: PointRef): Pair<Int, Int> {
        return when (ref) {
            is PointRef.Literal -> scaler.toScreenPoint(ref.xNorm, ref.yNorm)
            is PointRef.Variable -> {
                val variable = pointVars[ref.varName]
                    ?: throw IllegalStateException("Variable POINT no encontrada: '${ref.varName}'")
                scaler.toScreenPoint(variable.xNorm, variable.yNorm)
            }
        }
    }

    fun resolveColor(ref: ColorRef): Int {
        val hex = when (ref) {
            is ColorRef.Literal -> ref.hex
            is ColorRef.Variable -> {
                colorVars[ref.varName]?.hex
                    ?: throw IllegalStateException("Variable COLOR no encontrada: '${ref.varName}'")
            }
        }
        return parseRgbHex(hex)
    }

    fun getInt(varName: String): Int {
        return intVars[varName]
            ?: throw IllegalStateException("Variable INT no encontrada: '$varName'")
    }

    fun setInt(varName: String, value: Int) {
        if (!intVars.containsKey(varName)) {
            throw IllegalStateException("Variable INT no encontrada: '$varName'")
        }
        intVars[varName] = value
    }

    fun incrementInt(varName: String, delta: Int) {
        setInt(varName, getInt(varName) + delta)
    }

    fun startTimer(timerName: String) {
        timerStartMs.putIfAbsent(timerName, elapsedRealtimeProvider())
    }

    fun resetTimer(timerName: String) {
        timerStartMs[timerName] = elapsedRealtimeProvider()
    }

    fun getTimerElapsedMs(timerName: String): Long {
        val started = timerStartMs[timerName] ?: return 0L
        return (elapsedRealtimeProvider() - started).coerceAtLeast(0L)
    }

    companion object {
        private const val MAX_RGB_DISTANCE = 441.6729559

        fun parseRgbHex(hex: String): Int {
            val clean = hex.trim().removePrefix("#")
            val rgb = clean.toIntOrNull(16) ?: 0x000000
            return (0xFF shl 24) or (rgb and 0xFFFFFF)
        }

        /**
         * Compara dos colores usando distancia euclidiana RGB (compatible tanto con Android como con JVM).
         */
        fun isColorMatch(actualColor: Int, targetColor: Int, tolerancePercent: Int): Boolean {
            val r1 = (actualColor ushr 16) and 0xFF
            val g1 = (actualColor ushr 8) and 0xFF
            val b1 = actualColor and 0xFF

            val r2 = (targetColor ushr 16) and 0xFF
            val g2 = (targetColor ushr 8) and 0xFF
            val b2 = targetColor and 0xFF

            val distance = sqrt(
                (r1 - r2).toDouble().pow(2) +
                    (g1 - g2).toDouble().pow(2) +
                    (b1 - b2).toDouble().pow(2)
            )
            val percent = (distance / MAX_RGB_DISTANCE) * 100.0
            return percent <= tolerancePercent
        }
    }
}
