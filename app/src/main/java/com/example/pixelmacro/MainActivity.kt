package com.example.pixelmacro

import android.app.Activity
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.pixelmacro.capture.ScreenCaptureManager
import com.example.pixelmacro.overlay.OverlayManager
import com.example.pixelmacro.ui.dashboard.DashboardScreen
import com.example.pixelmacro.ui.permissions.PermissionsScreen
import com.example.pixelmacro.ui.theme.PixelMacroTheme
import com.example.pixelmacro.util.PermissionManager
import com.example.pixelmacro.util.PermissionStatus

enum class AppScreen {
    PERMISSIONS,
    DASHBOARD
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

        refreshPermissions()
        // Si ya tiene los permisos críticos, arranca directo en el Dashboard
        if (permissionStatus.areCriticalGranted) {
            currentScreen = AppScreen.DASHBOARD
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
                                onContinue = { currentScreen = AppScreen.DASHBOARD }
                            )
                        }
                        AppScreen.DASHBOARD -> {
                            DashboardScreen(
                                permissionStatus = permissionStatus,
                                onNavigateToPermissions = { currentScreen = AppScreen.PERMISSIONS },
                                onCreateMacro = { /* Sprint 6: Navegar al editor */ },
                                onLaunchOverlay = {
                                    if (permissionStatus.isOverlayGranted) {
                                        OverlayManager.startOverlay(this@MainActivity)
                                        moveTaskToBack(true)
                                    } else {
                                        currentScreen = AppScreen.PERMISSIONS
                                    }
                                },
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
