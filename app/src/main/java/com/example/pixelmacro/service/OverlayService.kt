package com.example.pixelmacro.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import com.example.pixelmacro.capture.ScreenCaptureManager
import com.example.pixelmacro.data.repository.MacroRepository
import com.example.pixelmacro.engine.ExecutionState
import com.example.pixelmacro.engine.MacroEngine
import com.example.pixelmacro.overlay.OverlayLifecycleOwner
import com.example.pixelmacro.overlay.ui.OverlayContent
import com.example.pixelmacro.overlay.ui.OverlayMode
import com.example.pixelmacro.util.AppPreferences
import com.example.pixelmacro.util.HapticFeedbackHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var windowX = 0f
    private var windowY = 450f

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                MacroEngine.stop("Ejecución detenida al apagar pantalla")
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        AppPreferences.init(this)
        MacroRepository.init(this)
        createNotificationChannel()
        initForegroundService()
        initOverlayWindow()
        registerSafetyObservers()
        _isShowing.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_OPEN_EYEDROPPER -> {
                if (ScreenCaptureManager.isReady()) {
                    currentMode = OverlayMode.EYEDROPPER
                } else {
                    serviceScope.launch {
                        val ready = withTimeoutOrNull(2000L) {
                            ScreenCaptureManager.isCapturing.first { it }
                        } == true
                        currentMode = if (ready) OverlayMode.EYEDROPPER else OverlayMode.DRAWER
                    }
                }
            }
        }
        return START_STICKY
    }

    private fun registerSafetyObservers() {
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(screenOffReceiver, filter)
        }

        // Sincronizar cambios de estado del motor con el modo visual, vibración y auto-detención de captura
        serviceScope.launch {
            var wasExecuting = false
            MacroEngine.state.collect { state ->
                when (state) {
                    is ExecutionState.Running -> {
                        if (!wasExecuting) {
                            HapticFeedbackHelper.pulseStart(this@OverlayService)
                        }
                        wasExecuting = true
                        if (currentMode != OverlayMode.RUNNING_COMPACT) {
                            currentMode = OverlayMode.RUNNING_COMPACT
                            snapWindowToLeftEdge()
                        }
                    }
                    is ExecutionState.Paused -> {
                        wasExecuting = true
                    }
                    is ExecutionState.Idle -> {
                        if (wasExecuting) {
                            HapticFeedbackHelper.pulseStop(this@OverlayService)
                            if (AppPreferences.autoStopCaptureOnFinish.value && ScreenCaptureManager.isReady()) {
                                ScreenCaptureManager.stopCapture(this@OverlayService)
                            }
                        }
                        wasExecuting = false
                        if (currentMode == OverlayMode.RUNNING_COMPACT) {
                            currentMode = OverlayMode.HANDLE
                            snapWindowToLeftEdge()
                        }
                    }
                    is ExecutionState.Error -> {
                        if (wasExecuting) {
                            HapticFeedbackHelper.pulseStop(this@OverlayService)
                            if (AppPreferences.autoStopCaptureOnFinish.value && ScreenCaptureManager.isReady()) {
                                ScreenCaptureManager.stopCapture(this@OverlayService)
                            }
                        }
                        wasExecuting = false
                        if (currentMode == OverlayMode.RUNNING_COMPACT) {
                            currentMode = OverlayMode.DRAWER
                        }
                    }
                }
            }
        }

        // Kill-Switch automático si el servicio de accesibilidad se desconecta
        serviceScope.launch {
            MacroAccessibilityService.isRunning.collect { connected ->
                val state = MacroEngine.state.value
                if (!connected && (state is ExecutionState.Running || state is ExecutionState.Paused)) {
                    MacroEngine.stop("Servicio de Accesibilidad desconectado")
                }
            }
        }

        // Kill-Switch automático si MediaProjection es revocado durante una macro con PIXEL_MATCH
        serviceScope.launch {
            ScreenCaptureManager.isCapturing.collect { capturing ->
                val state = MacroEngine.state.value
                if (!capturing && (state is ExecutionState.Running || state is ExecutionState.Paused)) {
                    val activeMacro = MacroRepository.getActiveMacro()
                    if (activeMacro != null && MacroEngine.macroRequiresScreenCapture(activeMacro)) {
                        MacroEngine.stop("Captura de pantalla detenida")
                    }
                }
            }
        }
    }

    private fun snapWindowToLeftEdge() {
        val params = layoutParams ?: return
        val view = composeView ?: return
        windowX = 0f
        params.x = 0
        try {
            windowManager?.updateViewLayout(view, params)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo reubicar overlay: ${e.message}")
        }
    }

    private fun currentScreenBounds(): Pair<Int, Int> {
        val bounds = windowManager?.currentWindowMetrics?.bounds
        val w = bounds?.width()?.coerceAtLeast(1) ?: resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val h = bounds?.height()?.coerceAtLeast(1) ?: resources.displayMetrics.heightPixels.coerceAtLeast(1)
        return Pair(w, h)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Barra Flotante PixelMacro",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Mantiene activa la barra flotante de control sobre tus aplicaciones"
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
            .setContentTitle("PixelMacro: Barra Flotante Activa")
            .setContentText("Toca la pestaña lateral para abrir los controles de tus macros.")
            .setSmallIcon(R.drawable.ic_notification_pixelmacro)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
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
                        if (newMode == OverlayMode.HANDLE || newMode == OverlayMode.RUNNING_COMPACT) {
                            windowX = 0f
                            params.x = 0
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
                    onRequestScreenCapture = { openEyedropperAfter ->
                        val intent = Intent(this@OverlayService, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            putExtra(MainActivity.EXTRA_REQUEST_CAPTURE_ONLY, true)
                            putExtra(MainActivity.EXTRA_OPEN_EYEDROPPER_AFTER_CAPTURE, openEyedropperAfter)
                        }
                        startActivity(intent)
                        currentMode = OverlayMode.HANDLE
                    },
                    onCloseOverlay = {
                        MacroEngine.stop()
                        if (ScreenCaptureManager.isReady()) {
                            ScreenCaptureManager.stopCapture(this@OverlayService)
                        }
                        stopSelf()
                    },
                    getWindowScreenOrigin = {
                        val location = IntArray(2)
                        getLocationOnScreen(location)
                        Pair(location[0], location[1])
                    },
                    getScreenBounds = { currentScreenBounds() }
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
        MacroEngine.stop()
        if (ScreenCaptureManager.isReady()) {
            ScreenCaptureManager.stopCapture(this)
        }
        serviceScope.cancel()
        try {
            unregisterReceiver(screenOffReceiver)
        } catch (_: Exception) {
        }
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
        const val ACTION_OPEN_EYEDROPPER = "com.example.pixelmacro.action.OPEN_EYEDROPPER"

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
