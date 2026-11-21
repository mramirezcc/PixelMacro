package com.example.pixelmacro.util

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.pixelmacro.service.MacroAccessibilityService

data class PermissionStatus(
    val isOverlayGranted: Boolean,
    val isAccessibilityGranted: Boolean,
    val isNotificationGranted: Boolean,
    val isBatteryOptimizationIgnored: Boolean
) {
    val areCriticalGranted: Boolean
        get() = isOverlayGranted && isAccessibilityGranted
}

object PermissionManager {

    /**
     * Verifica el permiso de superposición sobre otras aplicaciones (Overlay).
     */
    fun hasOverlayPermission(context: Context): Boolean {
        return Settings.canDrawOverlays(context)
    }

    /**
     * Verifica si el servicio de accesibilidad de PixelMacro está activo en los ajustes del sistema.
     */
    fun hasAccessibilityPermission(context: Context, serviceClassName: String = "MacroAccessibilityService"): Boolean {
        if (MacroAccessibilityService.isConnected()) {
            return true
        }

        val expectedServiceName = "${context.packageName}/$serviceClassName"
        val expectedFullServiceName = "${context.packageName}/com.example.pixelmacro.service.$serviceClassName"

        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        return enabledServices.split(":").any { service ->
            service.equals(expectedServiceName, ignoreCase = true) ||
            service.equals(expectedFullServiceName, ignoreCase = true) ||
            service.contains(context.packageName, ignoreCase = true)
        }
    }

    /**
     * Verifica el permiso de notificaciones (requerido para servicios en primer plano en Android 13+).
     */
    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * Verifica si la app está excluida de las optimizaciones de batería agresivas de Android (Doze Mode).
     */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
    }

    /**
     * Obtiene el estado actual consolidado de todos los permisos.
     */
    fun checkAllPermissions(context: Context): PermissionStatus {
        return PermissionStatus(
            isOverlayGranted = hasOverlayPermission(context),
            isAccessibilityGranted = hasAccessibilityPermission(context),
            isNotificationGranted = hasNotificationPermission(context),
            isBatteryOptimizationIgnored = isIgnoringBatteryOptimizations(context)
        )
    }

    // --- Intent Launchers para abrir la configuración del sistema ---

    fun openOverlaySettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }

    fun openNotificationSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }
    }

    fun requestIgnoreBatteryOptimizations(context: Context) {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            // Fallback general de configuración de batería
            val fallbackIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(fallbackIntent)
        }
    }
}
