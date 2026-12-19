package com.example.pixelmacro.overlay.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pixelmacro.capture.ScreenCaptureManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class OverlayMode {
    HANDLE,      // Pestaña lateral retraída
    DRAWER,      // Panel de control estilo Game Turbo
    EYEDROPPER   // Herramienta de gotero flotante
}

@Composable
fun OverlayContent(
    currentMode: OverlayMode,
    onModeChange: (OverlayMode) -> Unit,
    onMoveWindow: (deltaX: Float, deltaY: Float) -> Unit,
    onOpenApp: () -> Unit,
    onCloseOverlay: () -> Unit,
    getWindowScreenOrigin: () -> Pair<Int, Int>
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    when (currentMode) {
        OverlayMode.HANDLE -> {
            // Pestaña lateral translúcida sin efecto de oscurecimiento al presionar
            val interactionSource = remember { MutableInteractionSource() }
            Surface(
                shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp),
                color = Color(0xDD1E1E2E),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .width(34.dp)
                    .height(68.dp)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onMoveWindow(0f, dragAmount.y)
                            }
                        )
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null
                    ) {
                        onModeChange(OverlayMode.DRAWER)
                    }
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Expandir menú Game Turbo",
                        tint = Color(0xFF64B5F6),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        OverlayMode.DRAWER -> {
            // Panel expandido estilo Game Turbo
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xF2181825),
                shadowElevation = 12.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x33FFFFFF)),
                modifier = Modifier
                    .width(280.dp)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onMoveWindow(dragAmount.x, dragAmount.y)
                            }
                        )
                    }
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Barra superior del drawer
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(Color(0xFF4CAF50), CircleShape)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Game Turbo Bar",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { onModeChange(OverlayMode.HANDLE) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ChevronLeft,
                                contentDescription = "Colapsar",
                                tint = Color.LightGray
                            )
                        }
                    }

                    // Selector y estado de Macro
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x22FFFFFF),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Macro Activa",
                                    color = Color.Gray,
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = "Auto Farm Idle #1",
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }

                            Text(
                                text = "LISTA",
                                color = Color(0xFF64B5F6),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }

                    // Controles de reproducción Play / Pause / Stop
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                Toast.makeText(context, "Ejecutando macro...", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(imageVector = Icons.Default.PlayArrow, contentDescription = "Iniciar", tint = Color.White)
                        }

                        FilledTonalButton(
                            onClick = {
                                Toast.makeText(context, "Macro en pausa", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFF424242)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(imageVector = Icons.Default.Pause, contentDescription = "Pausar", tint = Color.White)
                        }

                        Button(
                            onClick = {
                                Toast.makeText(context, "Macro detenida", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(imageVector = Icons.Default.Stop, contentDescription = "Detener", tint = Color.White)
                        }
                    }

                    // Herramientas adicionales
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Abrir Gotero
                        FilledTonalButton(
                            onClick = {
                                if (ScreenCaptureManager.isReady()) {
                                    onModeChange(OverlayMode.EYEDROPPER)
                                } else {
                                    Toast.makeText(context, "Inicia primero el servicio de captura en la app", Toast.LENGTH_LONG).show()
                                }
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0x3364B5F6)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(imageVector = Icons.Default.Colorize, contentDescription = null, tint = Color(0xFF64B5F6), modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "Modo Gotero en Pantalla", color = Color(0xFF64B5F6), fontSize = 13.sp)
                        }

                        // Volver a la App principal
                        OutlinedButton(
                            onClick = onOpenApp,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                tint = Color.LightGray,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Abrir PixelMacro", color = Color.LightGray, fontSize = 13.sp)
                        }

                        // Cerrar Overlay
                        OutlinedButton(
                            onClick = onCloseOverlay,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = null, tint = Color(0xFFEF5350), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Cerrar Barra Lateral", color = Color(0xFFEF5350), fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        OverlayMode.EYEDROPPER -> {
            // Lupa y mirilla de gotero interactiva
            var currentHex by remember { mutableStateOf("#FFFFFF") }
            var currentColorInt by remember { mutableIntStateOf(android.graphics.Color.WHITE) }
            var targetX by remember { mutableIntStateOf(0) }
            var targetY by remember { mutableIntStateOf(0) }
            var crosshairCenterInWindow by remember { mutableStateOf<Offset?>(null) }
            var sampleJob by remember { mutableStateOf<Job?>(null) }

            DisposableEffect(Unit) {
                onDispose {
                    sampleJob?.cancel()
                }
            }

            // Actualiza el color usando el centro real de la mirilla en pantalla
            fun updateColorUnderCrosshair(waitForFrameMs: Long = 60L) {
                sampleJob?.cancel()
                sampleJob = coroutineScope.launch {
                    if (waitForFrameMs > 0L) {
                        delay(waitForFrameMs)
                    }
                    val centerInWindow = crosshairCenterInWindow ?: return@launch
                    val (winX, winY) = getWindowScreenOrigin()
                    val sampleX = winX + centerInWindow.x.roundToInt()
                    val sampleY = winY + centerInWindow.y.roundToInt()
                    targetX = sampleX
                    targetY = sampleY

                    val color = ScreenCaptureManager.getPixelColor(sampleX, sampleY)
                    if (color != null) {
                        currentColorInt = color
                        currentHex = ScreenCaptureManager.toHexString(color)
                    }
                }
            }

            LaunchedEffect(crosshairCenterInWindow != null) {
                if (crosshairCenterInWindow != null) {
                    updateColorUnderCrosshair(waitForFrameMs = 80L)
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onMoveWindow(dragAmount.x, dragAmount.y)
                            },
                            onDragEnd = {
                                updateColorUnderCrosshair(waitForFrameMs = 80L)
                            }
                        )
                    }
            ) {
                // Tarjeta con información del color bajo la mirilla
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xEE1E1E2E),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x44FFFFFF)),
                    shadowElevation = 8.dp,
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .background(Color(currentColorInt), RoundedCornerShape(6.dp))
                                    .border(1.dp, Color.White, RoundedCornerShape(6.dp))
                            )
                            Text(
                                text = currentHex,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.sp
                            )
                        }

                        Text(
                            text = "Posición: ($targetX, $targetY)",
                            color = Color.LightGray,
                            fontSize = 11.sp
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            // Botón copiar
                            FilledTonalButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("PixelMacro Color", currentHex))
                                    Toast.makeText(context, "Color $currentHex copiado", Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(imageVector = Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(text = "Copiar", fontSize = 11.sp)
                            }

                            // Botón volver
                            Button(
                                onClick = { onModeChange(OverlayMode.DRAWER) },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(text = "Volver", fontSize = 11.sp)
                            }
                        }
                    }
                }

                // Mirilla central con centro transparente para no obstruir el píxel objetivo
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .onGloballyPositioned { coordinates ->
                            val pos = coordinates.positionInWindow()
                            val center = Offset(
                                pos.x + coordinates.size.width / 2f,
                                pos.y + coordinates.size.height / 2f
                            )
                            if (crosshairCenterInWindow != center) {
                                crosshairCenterInWindow = center
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val outerRadius = size.minDimension / 2f - 2.dp.toPx()
                        val gapRadius = 6.dp.toPx()

                        // Anillo exterior con contorno oscuro para contraste en fondos claros/oscuros
                        drawCircle(
                            color = Color(0xAA000000),
                            radius = outerRadius,
                            center = Offset(cx, cy),
                            style = Stroke(width = 3.dp.toPx())
                        )
                        drawCircle(
                            color = Color.White,
                            radius = outerRadius,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.5.dp.toPx())
                        )

                        // Guías de mira que dejan el centro completamente libre/transparente
                        val tickColor = Color.Red
                        val tickWidth = 1.5.dp.toPx()
                        drawLine(tickColor, Offset(cx, cy - outerRadius), Offset(cx, cy - gapRadius), strokeWidth = tickWidth)
                        drawLine(tickColor, Offset(cx, cy + gapRadius), Offset(cx, cy + outerRadius), strokeWidth = tickWidth)
                        drawLine(tickColor, Offset(cx - outerRadius, cy), Offset(cx - gapRadius, cy), strokeWidth = tickWidth)
                        drawLine(tickColor, Offset(cx + gapRadius, cy), Offset(cx + outerRadius, cy), strokeWidth = tickWidth)
                    }
                }
            }
        }
    }
}
