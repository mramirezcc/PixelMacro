package com.example.pixelmacro.capture

import android.content.Context
import android.content.Intent
import android.graphics.Color
import com.example.pixelmacro.service.ScreenCaptureService
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.pow
import kotlin.math.sqrt

object ScreenCaptureManager {

    val isCapturing: StateFlow<Boolean> = ScreenCaptureService.isCapturing

    fun isReady(): Boolean = ScreenCaptureService.isReady()

    /**
     * Inicia el ScreenCaptureService con los datos de consentimiento de MediaProjection obtenidos de la Activity.
     */
    fun startCapture(context: Context, resultCode: Int, data: Intent) {
        val intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_START
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
        }
        context.startForegroundService(intent)
    }

    /**
     * Detiene el servicio de captura y libera los recursos de la GPU/pantalla.
     */
    fun stopCapture(context: Context) {
        val intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_STOP
        }
        context.startService(intent)
    }

    /**
     * Extrae el color del píxel en (x, y) de forma On-Demand.
     */
    suspend fun getPixelColor(x: Int, y: Int): Int? {
        val service = ScreenCaptureService.getInstance() ?: return null
        return service.getPixelColor(x, y)
    }

    /**
     * Lee varios puntos desde un único frame capturado (para condiciones compuestas AND/OR).
     */
    suspend fun getPixelColorsInSameFrame(points: List<Pair<Int, Int>>): List<Int?>? {
        val service = ScreenCaptureService.getInstance() ?: return null
        return service.getPixelColorsInSameFrame(points)
    }

    /**
     * Compara dos colores con un umbral de tolerancia porcentual (0% a 100%).
     * Utiliza la distancia euclidiana en el espacio de color RGB.
     */
    fun isColorMatch(actualColor: Int, targetColor: Int, tolerancePercent: Int = 10): Boolean {
        val r1 = Color.red(actualColor)
        val g1 = Color.green(actualColor)
        val b1 = Color.blue(actualColor)

        val r2 = Color.red(targetColor)
        val g2 = Color.green(targetColor)
        val b2 = Color.blue(targetColor)

        // Distancia máxima teórica: sqrt(255^2 + 255^2 + 255^2) ≈ 441.673
        val distance = sqrt(
            (r1 - r2).toDouble().pow(2) +
            (g1 - g2).toDouble().pow(2) +
            (b1 - b2).toDouble().pow(2)
        )

        val maxDistance = 441.6729559
        val currentPercent = (distance / maxDistance) * 100.0

        return currentPercent <= tolerancePercent
    }

    /**
     * Convierte un entero de color a formato Hexadecimal legible: "#RRGGBB".
     */
    fun toHexString(color: Int): String {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        return String.format("#%02X%02X%02X", r, g, b)
    }

    /**
     * Parsea un string HEX a Int Color de forma segura.
     */
    fun parseHexColor(hex: String, defaultColor: Int = Color.BLACK): Int {
        return try {
            val cleanHex = if (!hex.startsWith("#")) "#$hex" else hex
            Color.parseColor(cleanHex)
        } catch (_: Exception) {
            defaultColor
        }
    }
}
