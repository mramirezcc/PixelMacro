package com.example.pixelmacro.overlay.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandMore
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pixelmacro.R
import com.example.pixelmacro.capture.EyedropperCaptureStore
import com.example.pixelmacro.capture.ScreenCaptureManager
import com.example.pixelmacro.data.repository.MacroRepository
import com.example.pixelmacro.engine.ExecutionState
import com.example.pixelmacro.engine.MacroEngine
import com.example.pixelmacro.gesture.GestureManager
import com.example.pixelmacro.util.AppPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class OverlayMode {
    HANDLE,          // Pestaña lateral retraída
    DRAWER,          // Panel de control flotante
    EYEDROPPER,      // Herramienta de gotero flotante
    RUNNING_COMPACT  // Botón compacto de parada durante ejecución
}

@Composable
fun OverlayContent(
    currentMode: OverlayMode,
    onModeChange: (OverlayMode) -> Unit,
    onMoveWindow: (deltaX: Float, deltaY: Float) -> Unit,
    onOpenApp: () -> Unit,
    onRequestScreenCapture: (openEyedropperAfter: Boolean) -> Unit,
    onCloseOverlay: () -> Unit,
    getWindowScreenOrigin: () -> Pair<Int, Int>,
    getScreenBounds: () -> Pair<Int, Int>
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val executionState by MacroEngine.state.collectAsState()
    val isCapturing by ScreenCaptureManager.isCapturing.collectAsState()
    val autoStopCapture by AppPreferences.autoStopCaptureOnFinish.collectAsState()
    val macros by MacroRepository.macros.collectAsState()
    val activeMacroId by MacroRepository.activeMacroId.collectAsState()
    val activeMacro = macros.firstOrNull { it.id == activeMacroId } ?: macros.firstOrNull()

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
                        contentDescription = "Expandir barra flotante",
                        tint = Color(0xFF64B5F6),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        OverlayMode.DRAWER -> {
            // Panel expandido de control
            var showMacroSelector by remember { mutableStateOf(false) }
            val isRunning = executionState is ExecutionState.Running
            val isPaused = executionState is ExecutionState.Paused
            val isExecuting = isRunning || isPaused

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xF2181825),
                shadowElevation = 12.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x33FFFFFF)),
                modifier = Modifier
                    .width(284.dp)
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
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Barra superior del drawer
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val indicatorColor = when (executionState) {
                            is ExecutionState.Running -> Color(0xFF4CAF50)
                            is ExecutionState.Paused -> Color(0xFFFFB300)
                            is ExecutionState.Error -> Color(0xFFEF5350)
                            is ExecutionState.Idle -> Color(0xFF64B5F6)
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF8B00DB),
                            modifier = Modifier.size(24.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.pixelmacro_logo),
                                contentDescription = "PixelMacro",
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "PixelMacro",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .background(indicatorColor, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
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

                    // Selector rápido y estado de Macro Activa
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x22FFFFFF),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isExecuting && macros.isNotEmpty()) {
                                showMacroSelector = !showMacroSelector
                            }
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Macro Activa",
                                        color = Color.Gray,
                                        fontSize = 11.sp
                                    )
                                    Text(
                                        text = activeMacro?.name ?: "Sin macros guardadas",
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                val statusLabel = when (val st = executionState) {
                                    is ExecutionState.Running -> "CORRIENDO #${st.iterationCount}"
                                    is ExecutionState.Paused -> "PAUSADA"
                                    is ExecutionState.Error -> "ERROR"
                                    is ExecutionState.Idle -> if (activeMacro != null) "LISTA" else "VACÍA"
                                }
                                val statusColor = when (executionState) {
                                    is ExecutionState.Running -> Color(0xFF81C784)
                                    is ExecutionState.Paused -> Color(0xFFFFCA28)
                                    is ExecutionState.Error -> Color(0xFFEF5350)
                                    is ExecutionState.Idle -> Color(0xFF64B5F6)
                                }

                                Text(
                                    text = statusLabel,
                                    color = statusColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                )

                                if (!isExecuting && macros.size > 1) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Default.ExpandMore,
                                        contentDescription = "Cambiar macro",
                                        tint = Color.LightGray,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            if (showMacroSelector && macros.isNotEmpty() && !isExecuting) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 140.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    macros.forEach { item ->
                                        val selected = item.id == activeMacro?.id
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(
                                                    if (selected) Color(0x3364B5F6) else Color(0x14FFFFFF),
                                                    RoundedCornerShape(8.dp)
                                                )
                                                .clickable {
                                                    MacroRepository.setActiveMacro(context, item.id)
                                                    showMacroSelector = false
                                                }
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = item.name,
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = Color(0xFF64B5F6),
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Aviso de error del motor si ocurrió
                    if (executionState is ExecutionState.Error) {
                        val err = executionState as ExecutionState.Error
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0x33EF5350),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x66EF5350)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = err.reason,
                                    color = Color(0xFFFFCDD2),
                                    fontSize = 11.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { MacroEngine.clearError() },
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Cerrar error",
                                        tint = Color(0xFFFFCDD2),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Controles reales de reproducción Play / Pause / Stop
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val macro = activeMacro
                                when {
                                    macro == null -> {
                                        Toast.makeText(context, "Crea o activa una macro en la app", Toast.LENGTH_SHORT).show()
                                    }
                                    isPaused -> MacroEngine.resume()
                                    !GestureManager.isReady() -> {
                                        Toast.makeText(context, "Activa el Servicio de Accesibilidad primero", Toast.LENGTH_LONG).show()
                                    }
                                    MacroEngine.macroRequiresScreenCapture(macro) && !ScreenCaptureManager.isReady() -> {
                                        Toast.makeText(context, "Se requiere permiso de captura de pantalla", Toast.LENGTH_SHORT).show()
                                        onRequestScreenCapture(false)
                                    }
                                    else -> {
                                        val (w, h) = getScreenBounds()
                                        MacroEngine.start(macro, w, h)
                                    }
                                }
                            },
                            enabled = !isRunning,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(imageVector = Icons.Default.PlayArrow, contentDescription = "Iniciar", tint = Color.White)
                        }

                        FilledTonalButton(
                            onClick = { MacroEngine.togglePause() },
                            enabled = isExecuting,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (isPaused) Color(0xFFF59E0B) else Color(0xFF424242)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(imageVector = Icons.Default.Pause, contentDescription = "Pausar", tint = Color.White)
                        }

                        Button(
                            onClick = { MacroEngine.stop() },
                            enabled = isExecuting || executionState is ExecutionState.Error,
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
                                    Toast.makeText(context, "Concede captura de pantalla para usar el gotero", Toast.LENGTH_SHORT).show()
                                    onRequestScreenCapture(true)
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

                        // Detener captura en reposo (RNF-02) sin cerrar el overlay
                        if (isCapturing && !isExecuting) {
                            OutlinedButton(
                                onClick = {
                                    ScreenCaptureManager.stopCapture(context)
                                    Toast.makeText(context, "Captura de pantalla detenida", Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(imageVector = Icons.Default.Stop, contentDescription = null, tint = Color(0xFFFFB300), modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = "Detener Captura", color = Color(0xFFFFB300), fontSize = 13.sp)
                            }
                        }

                        // Opción para detener captura automáticamente al terminar macro
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x14FFFFFF), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Detener captura al terminar",
                                color = Color.LightGray,
                                fontSize = 11.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = autoStopCapture,
                                onCheckedChange = { enabled ->
                                    AppPreferences.setAutoStopCaptureOnFinish(context, enabled)
                                }
                            )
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

        OverlayMode.RUNNING_COMPACT -> {
            // Barra flotante compacta con botón de parada siempre accesible
            val isPaused = executionState is ExecutionState.Paused
            val macroTitle = when (val st = executionState) {
                is ExecutionState.Running -> "${st.macroName} #${st.iterationCount}"
                is ExecutionState.Paused -> "${st.macroName} (Pausa)"
                else -> activeMacro?.name ?: "Macro"
            }

            Surface(
                shape = RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp, topStart = 12.dp, bottomStart = 12.dp),
                color = Color(0xEE181825),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (isPaused) Color(0xAAFFB300) else Color(0xAA4CAF50)
                ),
                shadowElevation = 10.dp,
                modifier = Modifier.pointerInput(Unit) {
                    detectDragGestures(
                        onDrag = { change, dragAmount ->
                            change.consume()
                            onMoveWindow(dragAmount.x, dragAmount.y)
                        }
                    )
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(
                                if (isPaused) Color(0xFFFFB300) else Color(0xFF4CAF50),
                                CircleShape
                            )
                    )
                    Text(
                        text = macroTitle,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(86.dp)
                    )
                    IconButton(
                        onClick = { MacroEngine.togglePause() },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = if (isPaused) "Reanudar" else "Pausar",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Button(
                        onClick = { MacroEngine.stop() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = "Detener macro",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(text = "STOP", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(
                        onClick = { onModeChange(OverlayMode.DRAWER) },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = "Abrir barra",
                            tint = Color.LightGray,
                            modifier = Modifier.size(16.dp)
                        )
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
            var lastLiveSampleMs by remember { mutableLongStateOf(0L) }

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
                                val now = System.currentTimeMillis()
                                if (now - lastLiveSampleMs >= 120L) {
                                    lastLiveSampleMs = now
                                    updateColorUnderCrosshair(waitForFrameMs = 0L)
                                }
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
                            // Botón copiar HEX
                            FilledTonalButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("PixelMacro Color", currentHex))
                                    Toast.makeText(context, "Color $currentHex copiado", Toast.LENGTH_SHORT).show()
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(imageVector = Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(text = "Copiar", fontSize = 11.sp)
                            }

                            // Botón guardar muestra para el Editor (POINT + COLOR)
                            FilledTonalButton(
                                onClick = {
                                    val (w, h) = getScreenBounds()
                                    EyedropperCaptureStore.recordSample(
                                        xPx = targetX,
                                        yPx = targetY,
                                        screenWidth = w,
                                        screenHeight = h,
                                        hex = currentHex
                                    )
                                    Toast.makeText(
                                        context,
                                        "Guardado para Editor: ($targetX, $targetY) $currentHex",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(imageVector = Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(text = "Guardar", fontSize = 11.sp)
                            }

                            // Botón volver
                            Button(
                                onClick = { onModeChange(OverlayMode.DRAWER) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(3.dp))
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
