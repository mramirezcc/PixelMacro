package com.example.pixelmacro.overlay

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.example.pixelmacro.service.OverlayService
import kotlinx.coroutines.flow.StateFlow

object OverlayManager {

    val isShowing: StateFlow<Boolean> = OverlayService.isShowing

    fun isRunning(): Boolean = OverlayService.isRunning()

    fun startOverlay(context: Context) {
        if (!Settings.canDrawOverlays(context)) return

        val intent = Intent(context, OverlayService::class.java)
        context.startForegroundService(intent)
    }

    fun openEyedropper(context: Context) {
        if (!Settings.canDrawOverlays(context)) return

        val intent = Intent(context, OverlayService::class.java).apply {
            action = OverlayService.ACTION_OPEN_EYEDROPPER
        }
        context.startForegroundService(intent)
    }

    fun stopOverlay(context: Context) {
        OverlayService.stop(context)
    }

    fun toggleOverlay(context: Context) {
        if (isRunning()) {
            stopOverlay(context)
        } else {
            startOverlay(context)
        }
    }
}
