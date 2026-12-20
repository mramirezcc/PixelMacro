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
import android.os.Handler
import android.os.HandlerThread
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
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    private val frameLock = Any()
    private var latestImage: Image? = null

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

    private fun ensureCaptureHandler(): Handler {
        val existing = captureHandler
        if (existing != null && captureThread?.isAlive == true) {
            return existing
        }
        val thread = HandlerThread("PixelMacroCaptureThread").apply { start() }
        captureThread = thread
        return Handler(thread.looper).also { captureHandler = it }
    }

    private fun createConfiguredImageReader(width: Int, height: Int): ImageReader {
        val handler = ensureCaptureHandler()
        return ImageReader.newInstance(
            width,
            height,
            PixelFormat.RGBA_8888,
            3
        ).apply {
            setOnImageAvailableListener({ reader ->
                val newImage = try {
                    reader.acquireLatestImage()
                } catch (e: Exception) {
                    Log.w(TAG, "Error adquiriendo frame de ImageReader: ${e.message}")
                    null
                } ?: return@setOnImageAvailableListener

                synchronized(frameLock) {
                    latestImage?.close()
                    latestImage = newImage
                }
            }, handler)
        }
    }

    private fun setupVirtualDisplay() {
        val reader = createConfiguredImageReader(screenWidth, screenHeight)
        imageReader = reader

        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "PixelMacro_VirtualDisplay",
            screenWidth,
            screenHeight,
            screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            captureHandler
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

            synchronized(frameLock) {
                latestImage?.close()
                latestImage = null
            }

            imageReader = newReader
            virtualDisplay?.resize(screenWidth, screenHeight, screenDensity)
            virtualDisplay?.setSurface(newReader.surface)
            oldReader?.setOnImageAvailableListener(null, null)
            oldReader?.close()
            Log.i(TAG, "VirtualDisplay redimensionado a ${screenWidth}x${screenHeight} (${screenDensity}dpi)")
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
     * Extrae el color de un píxel en las coordenadas (x, y) de forma On-Demand.
     * Lee el último frame disponible mantenido por el ImageReader sin bloquear la cola.
     */
    suspend fun getPixelColor(x: Int, y: Int): Int? = withContext(Dispatchers.Default) {
        if (imageReader == null) return@withContext null

        for (attempt in 1..6) {
            synchronized(frameLock) {
                val image = latestImage
                if (image != null) {
                    return@withContext readPixelFromImage(image, x, y)
                }
            }
            delay(25L)
        }

        Log.w(TAG, "No se pudo adquirir ningún frame de ImageReader.")
        null
    }

    /**
     * Lee múltiples píxeles sobre el mismo frame para condiciones compuestas (AND / OR),
     * evitando adquisiciones redundantes en el mismo instante de evaluación.
     */
    suspend fun getPixelColorsInSameFrame(points: List<Pair<Int, Int>>): List<Int?>? =
        withContext(Dispatchers.Default) {
            if (imageReader == null) return@withContext null
            if (points.isEmpty()) return@withContext emptyList()

            for (attempt in 1..6) {
                synchronized(frameLock) {
                    val image = latestImage
                    if (image != null) {
                        return@withContext points.map { (px, py) ->
                            readPixelFromImage(image, px, py)
                        }
                    }
                }
                delay(25L)
            }

            Log.w(TAG, "No se pudo adquirir ningún frame de ImageReader para evaluación compuesta.")
            null
        }

    private fun releaseCaptureResources() {
        virtualDisplay?.release()
        virtualDisplay = null

        imageReader?.setOnImageAvailableListener(null, null)
        imageReader?.close()
        imageReader = null

        synchronized(frameLock) {
            latestImage?.close()
            latestImage = null
        }

        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null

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
