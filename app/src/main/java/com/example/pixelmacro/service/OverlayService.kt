package com.example.pixelmacro.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.pixelmacro.MainActivity
import com.example.pixelmacro.R
import com.example.pixelmacro.overlay.OverlayLifecycleOwner
import com.example.pixelmacro.overlay.ui.OverlayContent
import com.example.pixelmacro.overlay.ui.OverlayMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

/**
 * Servicio en primer plano responsable de renderizar la interfaz flotante (Overlay)
 * montada en el WindowManager con soporte completo de Jetpack Compose.
 */
class OverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var composeView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var currentMode by mutableStateOf(OverlayMode.HANDLE)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannel()
        initForegroundService()
        initOverlayWindow()
        _isShowing.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Barra Flotante Game Turbo",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Mantiene activa la barra lateral de control sobre juegos"
            setShowBadge(false)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(channel)
    }

    private fun initForegroundService() {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("PixelMacro: Barra Lateral Activa")
            .setContentText("Desliza la pestaña en el borde de tu pantalla para abrir los controles.")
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
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun initOverlayWindow() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        lifecycleOwner = OverlayLifecycleOwner().apply {
            onCreate()
        }

        var windowX = 0f
        var windowY = 450f

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = windowX.roundToInt()
            y = windowY.roundToInt()
        }
        layoutParams = params

        composeView = ComposeView(this).apply {
            lifecycleOwner?.attachToView(this)
            setContent {
                OverlayContent(
                    currentMode = currentMode,
                    onModeChange = { newMode ->
                        currentMode = newMode
                        if (newMode == OverlayMode.HANDLE) {
                            windowX = 0f
                            params.x = 0 // Encajar de nuevo al borde lateral
                            windowManager?.updateViewLayout(this@apply, params)
                        }
                    },
                    onMoveWindow = { deltaX, deltaY ->
                        windowX += deltaX
                        windowY += deltaY
                        params.x = windowX.roundToInt()
                        params.y = windowY.roundToInt()
                        windowManager?.updateViewLayout(this@apply, params)
                    },
                    onOpenApp = {
                        val intent = Intent(this@OverlayService, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                        startActivity(intent)
                        currentMode = OverlayMode.HANDLE
                    },
                    onCloseOverlay = {
                        stopSelf()
                    },
                    getWindowScreenOrigin = {
                        val location = IntArray(2)
                        getLocationOnScreen(location)
                        Pair(location[0], location[1])
                    }
                )
            }
        }

        try {
            windowManager?.addView(composeView, params)
            Log.i(TAG, "ComposeView montada con éxito en WindowManager.")
        } catch (e: Exception) {
            Log.e(TAG, "Error montando overlay en WindowManager: ${e.message}")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        composeView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (e: Exception) {
                Log.w(TAG, "Error removiendo ComposeView: ${e.message}")
            }
        }
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
        composeView = null
        windowManager = null
        instance = null
        _isShowing.value = false
        Log.i(TAG, "OverlayService destruido.")
    }

    companion object {
        private const val TAG = "OverlayService"
        private const val CHANNEL_ID = "pixel_macro_overlay_channel"
        private const val NOTIFICATION_ID = 2002

        const val ACTION_STOP = "com.example.pixelmacro.action.STOP_OVERLAY"

        private var instance: OverlayService? = null
        private val _isShowing = MutableStateFlow(false)
        val isShowing: StateFlow<Boolean> = _isShowing.asStateFlow()

        fun isRunning(): Boolean = instance != null && _isShowing.value

        fun stop(context: Context) {
            val intent = Intent(context, OverlayService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
