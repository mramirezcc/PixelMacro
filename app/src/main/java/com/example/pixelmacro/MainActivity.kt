package com.example.pixelmacro

import android.app.Activity
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.pixelmacro.capture.ScreenCaptureManager
import com.example.pixelmacro.data.repository.MacroRepository
import com.example.pixelmacro.domain.model.Macro
import com.example.pixelmacro.overlay.OverlayManager
import com.example.pixelmacro.ui.dashboard.DebugBenchScreen
import com.example.pixelmacro.ui.editor.MacroEditorScreen
import com.example.pixelmacro.ui.macros.MainMacrosScreen
import com.example.pixelmacro.ui.permissions.PermissionsScreen
import com.example.pixelmacro.ui.theme.PixelMacroTheme
import com.example.pixelmacro.util.PermissionManager
import com.example.pixelmacro.util.PermissionStatus

enum class AppScreen {
    PERMISSIONS,
    MACROS,
    EDITOR,
    DEBUG_BENCH
}

class MainActivity : ComponentActivity() {

    private var permissionStatus by mutableStateOf(
        PermissionStatus(
            isOverlayGranted = false,
            isAccessibilityGranted = false,
            isNotificationGranted = false,
            isBatteryOptimizationIgnored = false
        )
    )

    private var currentScreen by mutableStateOf(AppScreen.PERMISSIONS)
    private var editingMacro by mutableStateOf<Macro?>(null)

    // Lanzador para solicitar el consentimiento de captura de pantalla (MediaProjection)
    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            ScreenCaptureManager.startCapture(this, result.resultCode, result.data!!)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        MacroRepository.init(this)
        refreshPermissions()
        // Si ya tiene los permisos críticos, arranca directo en la lista de macros
        if (permissionStatus.areCriticalGranted) {
            currentScreen = AppScreen.MACROS
        }

        val bounds = windowManager.currentWindowMetrics.bounds
        val refWidth = bounds.width().coerceAtLeast(1)
        val refHeight = bounds.height().coerceAtLeast(1)

        fun launchOverlayOrRequestPermission() {
            if (permissionStatus.isOverlayGranted) {
                OverlayManager.startOverlay(this@MainActivity)
                moveTaskToBack(true)
            } else {
                currentScreen = AppScreen.PERMISSIONS
            }
        }

        setContent {
            PixelMacroTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    when (currentScreen) {
                        AppScreen.PERMISSIONS -> {
                            PermissionsScreen(
                                status = permissionStatus,
                                onRequestOverlay = { PermissionManager.openOverlaySettings(this) },
                                onRequestAccessibility = { PermissionManager.openAccessibilitySettings(this) },
                                onRequestNotification = { PermissionManager.openNotificationSettings(this) },
                                onRequestBattery = { PermissionManager.requestIgnoreBatteryOptimizations(this) },
                                onContinue = { currentScreen = AppScreen.MACROS }
                            )
                        }
                        AppScreen.MACROS -> {
                            MainMacrosScreen(
                                permissionStatus = permissionStatus,
                                referenceWidth = refWidth,
                                referenceHeight = refHeight,
                                onEditMacro = { macro ->
                                    editingMacro = macro
                                    currentScreen = AppScreen.EDITOR
                                },
                                onLaunchOverlay = { launchOverlayOrRequestPermission() },
                                onNavigateToPermissions = { currentScreen = AppScreen.PERMISSIONS },
                                onNavigateToDebugBench = { currentScreen = AppScreen.DEBUG_BENCH }
                            )
                        }
                        AppScreen.EDITOR -> {
                            val target = editingMacro
                            if (target == null) {
                                currentScreen = AppScreen.MACROS
                            } else {
                                MacroEditorScreen(
                                    initialMacro = target,
                                    onBack = {
                                        editingMacro = null
                                        currentScreen = AppScreen.MACROS
                                    }
                                )
                            }
                        }
                        AppScreen.DEBUG_BENCH -> {
                            BackHandler { currentScreen = AppScreen.MACROS }
                            DebugBenchScreen(
                                permissionStatus = permissionStatus,
                                onBack = { currentScreen = AppScreen.MACROS },
                                onNavigateToPermissions = { currentScreen = AppScreen.PERMISSIONS },
                                onLaunchOverlay = { launchOverlayOrRequestPermission() },
                                onRequestStartCapture = { requestScreenCapture() },
                                onStopCapture = { ScreenCaptureManager.stopCapture(this) }
                            )
                        }
                    }
                }
            }
        }
    }

    fun requestScreenCapture() {
        val mpManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(mpManager.createScreenCaptureIntent())
    }

    override fun onResume() {
        super.onResume()
        // Se refresca automáticamente cuando el usuario regresa desde Ajustes del Sistema
        refreshPermissions()
    }

    private fun refreshPermissions() {
        permissionStatus = PermissionManager.checkAllPermissions(this)
    }
}
