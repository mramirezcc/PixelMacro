package com.example.pixelmacro.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    private val captureMutex = Mutex()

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
            .setContentText("Lectura de colores en pantalla lista para tus macros y gotero.")
            .setSmallIcon(R.drawable.ic_notification_pixelmacro)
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

    private fun createConfiguredImageReader(width: Int, height: Int): ImageReader {
        // RNF-01: máximo 2 imágenes en cola y lectura directa bajo demanda sin listener continuo
        return ImageReader.newInstance(
            width,
            height,
            PixelFormat.RGBA_8888,
            2
        )
    }

    private fun setupVirtualDisplay() {
        val reader = createConfiguredImageReader(screenWidth, screenHeight)
        imageReader = reader

        // RNF-02: VirtualDisplay inicia con surface = null para evitar composición GPU continua en reposo
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "PixelMacro_VirtualDisplay",
            screenWidth,
            screenHeight,
            screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            null,
            null,
            null
        )
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (mediaProjection == null || virtualDisplay == null) return

        val oldW = screenWidth
        val oldH = screenHeight
        val oldDensity = screenDensity
        calculateScreenMetrics()

        if (screenWidth != oldW || screenHeight != oldH || screenDensity != oldDensity) {
            val oldReader = imageReader
            val newReader = createConfiguredImageReader(screenWidth, screenHeight)
            imageReader = newReader
            virtualDisplay?.setSurface(null)
            virtualDisplay?.resize(screenWidth, screenHeight, screenDensity)
            drainImageReader(oldReader)
            oldReader?.close()
            Log.i(TAG, "VirtualDisplay redimensionado a ${screenWidth}x${screenHeight} (${screenDensity}dpi)")
        }
    }

    private fun drainImageReader(reader: ImageReader?) {
        if (reader == null) return
        try {
            while (true) {
                val stale = reader.acquireLatestImage() ?: break
                stale.close()
            }
        } catch (_: Exception) {
        }
    }

    private fun readPixelFromImage(image: Image, x: Int, y: Int): Int? {
        val clampedX = x.coerceIn(0, image.width - 1)
        val clampedY = y.coerceIn(0, image.height - 1)
        return try {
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
        }
    }

    /**
     * Conecta temporalmente el ImageReader al VirtualDisplay para extraer un único frame fresco,
     * cierra el Image en finally (RNF-01) y vuelve a desconectar la superficie (0 FPS en reposo, RNF-02).
     */
    private suspend fun <T> withSingleFrame(action: (Image) -> T): T? =
        withContext(Dispatchers.Default) {
            captureMutex.withLock {
                val reader = imageReader ?: return@withContext null
                val vd = virtualDisplay ?: return@withContext null

                drainImageReader(reader)
                try {
                    vd.setSurface(reader.surface)

                    var image: Image? = null
                    for (attempt in 1..8) {
                        image = try {
                            reader.acquireLatestImage()
                        } catch (e: Exception) {
                            Log.w(TAG, "Error adquiriendo frame de ImageReader: ${e.message}")
                            null
                        }
                        if (image != null) break
                        delay(16L)
                    }

                    // Reintento único reconectando superficie si la pantalla estaba completamente estática
                    if (image == null) {
                        vd.setSurface(null)
                        delay(16L)
                        vd.setSurface(reader.surface)
                        for (attempt in 1..6) {
                            image = try {
                                reader.acquireLatestImage()
                            } catch (_: Exception) {
                                null
                            }
                            if (image != null) break
                            delay(20L)
                        }
                    }

                    if (image == null) {
                        Log.w(TAG, "No se pudo adquirir ningún frame de ImageReader.")
                        return@withContext null
                    }

                    try {
                        action(image)
                    } finally {
                        image.close() // Liberación determinista inmediata (RNF-01)
                    }
                } finally {
                    try {
                        vd.setSurface(null)
                    } catch (_: Exception) {
                    }
                    drainImageReader(reader)
                }
            }
        }

    /**
     * Extrae el color de un píxel en las coordenadas (x, y) de forma estrictamente On-Demand.
     */
    suspend fun getPixelColor(x: Int, y: Int): Int? = withSingleFrame { image ->
        readPixelFromImage(image, x, y)
    }

    /**
     * Lee múltiples píxeles sobre el mismo frame para condiciones compuestas (AND / OR),
     * cerrando el Image inmediatamente al terminar.
     */
    suspend fun getPixelColorsInSameFrame(points: List<Pair<Int, Int>>): List<Int?>? {
        if (points.isEmpty()) return emptyList()
        return withSingleFrame { image ->
            points.map { (px, py) -> readPixelFromImage(image, px, py) }
        }
    }

    private fun releaseCaptureResources() {
        try {
            virtualDisplay?.setSurface(null)
        } catch (_: Exception) {
        }
        virtualDisplay?.release()
        virtualDisplay = null

        drainImageReader(imageReader)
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
