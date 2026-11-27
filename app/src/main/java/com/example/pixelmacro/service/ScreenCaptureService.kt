package com.example.pixelmacro.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.pixelmacro.MainActivity
import com.example.pixelmacro.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Servicio en primer plano para la captura de pantalla bajo demanda (On-Demand).
 * No realiza captura continua a 60 FPS: mantiene el ImageReader preparado
 * y solo extrae un único frame cuando el motor de macros o el gotero lo solicitan.
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var screenWidth: Int = 1080
    private var screenHeight: Int = 2400
    private var screenDensity: Int = 420

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                if (resultCode != 0 && resultData != null) {
                    initForegroundService()
                    initMediaProjection(resultCode, resultData)
                } else {
                    Log.e(TAG, "No se recibieron datos de resultado válidos para MediaProjection.")
                    stopSelf()
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Captura de Pantalla PixelMacro",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Canal activo para inspección de píxeles y gotero en pantalla"
            setShowBadge(false)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(channel)
    }

    private fun initForegroundService() {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("PixelMacro: Captura Activa")
            .setContentText("Servicio preparado para lectura de píxeles en tiempo real.")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun initMediaProjection(resultCode: Int, data: Intent) {
        val mpManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = mpManager.getMediaProjection(resultCode, data)

        if (mediaProjection == null) {
            Log.e(TAG, "Error: getMediaProjection retornó null.")
            stopSelf()
            return
        }

        // Registrar callback para detectar cuando el sistema revoca o finaliza la captura
        mediaProjection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                super.onStop()
                Log.i(TAG, "MediaProjection detenido por el sistema o usuario.")
                releaseCaptureResources()
                _isCapturing.value = false
            }
        }, null)

        calculateScreenMetrics()
        setupVirtualDisplay()
        _isCapturing.value = true
        Log.i(TAG, "MediaProjection y VirtualDisplay inicializados correctamente.")
    }

    private fun calculateScreenMetrics() {
        val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = windowManager.currentWindowMetrics
        screenWidth = metrics.bounds.width()
        screenHeight = metrics.bounds.height()
        screenDensity = resources.configuration.densityDpi
    }

    private fun setupVirtualDisplay() {
        // Formato RGBA_8888 con buffer máximo de 2 para consumo ultra ligero de memoria
        imageReader = ImageReader.newInstance(
            screenWidth,
            screenHeight,
            PixelFormat.RGBA_8888,
            2
        )

        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "PixelMacro_VirtualDisplay",
            screenWidth,
            screenHeight,
            screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            null
        )
    }

    /**
     * Extrae el color de un píxel en las coordenadas (x, y) de forma On-Demand.
     * Adquiere el último frame disponible, lee el buffer y libera inmediatamente la imagen.
     */
    suspend fun getPixelColor(x: Int, y: Int): Int? = withContext(Dispatchers.Default) {
        val reader = imageReader ?: return@withContext null

        val clampedX = x.coerceIn(0, screenWidth - 1)
        val clampedY = y.coerceIn(0, screenHeight - 1)

        // Intento con reintento breve por si el frame está transicionando
        var image: Image? = null
        for (attempt in 1..4) {
            image = reader.acquireLatestImage()
            if (image != null) break
            delay(20L)
        }

        if (image == null) {
            Log.w(TAG, "No se pudo adquirir ningún frame de ImageReader.")
            return@withContext null
        }

        try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride

            val offset = clampedY * rowStride + clampedX * pixelStride
            buffer.position(offset)

            val r = buffer.get().toInt() and 0xFF
            val g = buffer.get().toInt() and 0xFF
            val b = buffer.get().toInt() and 0xFF
            val a = buffer.get().toInt() and 0xFF

            Color.argb(a, r, g, b)
        } catch (e: Exception) {
            Log.e(TAG, "Error leyendo píxel en ($clampedX, $clampedY): ${e.message}")
            null
        } finally {
            image.close() // Liberación estricta del frame en memoria
        }
    }

    private fun releaseCaptureResources() {
        virtualDisplay?.release()
        virtualDisplay = null

        imageReader?.close()
        imageReader = null

        mediaProjection?.stop()
        mediaProjection = null
    }

    override fun onDestroy() {
        super.onDestroy()
        releaseCaptureResources()
        instance = null
        _isCapturing.value = false
        Log.i(TAG, "ScreenCaptureService destruido.")
    }

    companion object {
        private const val TAG = "ScreenCaptureService"
        private const val CHANNEL_ID = "pixel_macro_screen_capture"
        private const val NOTIFICATION_ID = 2001

        const val ACTION_START = "com.example.pixelmacro.action.START_CAPTURE"
        const val ACTION_STOP = "com.example.pixelmacro.action.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private var instance: ScreenCaptureService? = null
        private val _isCapturing = MutableStateFlow(false)
        val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

        fun isReady(): Boolean = instance != null && _isCapturing.value

        fun getInstance(): ScreenCaptureService? = instance
    }
}
