package com.example.pixelmacro.ui.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdsClick
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pixelmacro.capture.ScreenCaptureManager
import com.example.pixelmacro.gesture.GestureManager
import com.example.pixelmacro.gesture.GestureResult
import com.example.pixelmacro.overlay.OverlayManager
import com.example.pixelmacro.util.PermissionStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    permissionStatus: PermissionStatus,
    onNavigateToPermissions: () -> Unit,
    onCreateMacro: () -> Unit,
    onLaunchOverlay: () -> Unit,
    onRequestStartCapture: () -> Unit,
    onStopCapture: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val context = LocalContext.current

    // Estado reactivo de captura de pantalla (Sprint 3)
    val isCapturing by ScreenCaptureManager.isCapturing.collectAsState()

    // Estado reactivo de la barra flotante (Sprint 4)
    val isOverlayShowing by OverlayManager.isShowing.collectAsState()

    // Estados para el banco de pruebas de gestos (Sprint 2)
    var targetCoordinates by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var targetTapCount by remember { mutableIntStateOf(0) }
    var testCountdown by remember { mutableIntStateOf(-1) }
    var testStatusText by remember { mutableStateOf<String?>(null) }
    var isTestSuccess by remember { mutableStateOf(false) }

    // Estados para el banco de pruebas de captura y gotero (Sprint 3)
    var inputX by remember { mutableStateOf("540") }
    var inputY by remember { mutableStateOf("960") }
    var capturedColorInt by remember { mutableStateOf<Int?>(null) }
    var captureStatusText by remember { mutableStateOf<String?>(null) }
    var tolerancePercent by remember { mutableFloatStateOf(10f) }
    var compareTargetHex by remember { mutableStateOf("#2E7D32") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "PixelMacro",
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    IconButton(onClick = onNavigateToPermissions) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = "Estado de Permisos",
                            tint = if (permissionStatus.areCriticalGranted) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onCreateMacro,
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(imageVector = Icons.Default.Add, contentDescription = "Crear Macro")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Tarjeta de inicio rápido de Overlay (Sprint 4)
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isOverlayShowing) Color(0xFFE8F5E9) else MaterialTheme.colorScheme.primaryContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isOverlayShowing) Color(0xFF2E7D32) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(46.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .fillMaxSize()
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Modo Overlay (Game Turbo)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isOverlayShowing) Color(0xFF1B5E20) else MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = if (isOverlayShowing) "La barra lateral está visible en tu pantalla." else "Abre el menú flotante lateral para usar tus macros sobre tu juego.",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isOverlayShowing) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }

                    if (isOverlayShowing) {
                        OutlinedButton(
                            onClick = { OverlayManager.stopOverlay(context) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Stop, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "Cerrar Barra Flotante", color = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        Button(
                            onClick = onLaunchOverlay,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "Iniciar Barra Flotante y Minimizar")
                        }
                    }
                }
            }

            // --- BANCO DE PRUEBAS DE CAPTURA Y GOTERO (SPRINT 3) ---
            OutlinedCard(
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isCapturing) Color(0xFFE8F5E9) else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Colorize,
                                contentDescription = null,
                                tint = if (isCapturing) Color(0xFF2E7D32) else MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(9.dp)
                                    .fillMaxSize()
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Captura de Pantalla y Gotero",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isCapturing) "Servicio Activo (On-Demand)" else "Servicio Inactivo",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isCapturing) Color(0xFF2E7D32) else MaterialTheme.colorScheme.outline,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Text(
                        text = "Permite extraer colores de píxeles bajo demanda sin guardar imágenes en disco ni consumir GPU constante.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Control de activación / desactivación de MediaProjection
                    if (!isCapturing) {
                        Button(
                            onClick = onRequestStartCapture,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.CameraAlt, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "Iniciar Captura de Pantalla")
                        }
                    } else {
                        // Sección de prueba de Gotero
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = inputX,
                                onValueChange = { inputX = it.filter { char -> char.isDigit() } },
                                label = { Text("Coord X") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            OutlinedTextField(
                                value = inputY,
                                onValueChange = { inputY = it.filter { char -> char.isDigit() } },
                                label = { Text("Coord Y") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }

                        // Presets rápidos de coordenadas
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    val coords = targetCoordinates
                                    if (coords != null) {
                                        inputX = coords.first.toString()
                                        inputY = coords.second.toString()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(text = "Usar Objetivo", fontSize = 12.sp)
                            }

                            FilledTonalButton(
                                onClick = {
                                    inputX = "540"
                                    inputY = "960"
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(text = "Centro (540, 960)", fontSize = 12.sp)
                            }
                        }

                        // Botón para inspeccionar el píxel
                        Button(
                            onClick = {
                                val x = inputX.toIntOrNull() ?: 0
                                val y = inputY.toIntOrNull() ?: 0
                                coroutineScope.launch {
                                    captureStatusText = "Extrayendo frame y analizando píxel en ($x, $y)..."
                                    val color = ScreenCaptureManager.getPixelColor(x, y)
                                    if (color != null) {
                                        capturedColorInt = color
                                        captureStatusText = "Píxel leído exitosamente."
                                    } else {
                                        captureStatusText = "Error: no se pudo obtener el fotograma."
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Colorize, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "Inspeccionar Color en ($inputX, $inputY)")
                        }

                        // Visualizador del color extraído
                        capturedColorInt?.let { color ->
                            val hexString = ScreenCaptureManager.toHexString(color)
                            val composeColor = Color(color)

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .background(composeColor, RoundedCornerShape(12.dp))
                                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                                    )

                                    Spacer(modifier = Modifier.width(14.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = hexString,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        Text(
                                            text = "RGB: (${android.graphics.Color.red(color)}, ${android.graphics.Color.green(color)}, ${android.graphics.Color.blue(color)})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            // Prueba de tolerancia y comparación condicional
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = "Prueba de Condición: IF (Pixel == Target Color)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = compareTargetHex,
                                        onValueChange = { compareTargetHex = it },
                                        label = { Text("Color Objetivo (HEX)") },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Tolerancia: ${tolerancePercent.toInt()}%",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Slider(
                                    value = tolerancePercent,
                                    onValueChange = { tolerancePercent = it },
                                    valueRange = 0f..40f
                                )

                                val targetColorInt = ScreenCaptureManager.parseHexColor(compareTargetHex)
                                val isMatch = ScreenCaptureManager.isColorMatch(color, targetColorInt, tolerancePercent.toInt())

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            color = if (isMatch) Color(0xFFE8F5E9) else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .padding(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isMatch) Icons.Default.Check else Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (isMatch) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isMatch) "¡Coincidencia detectada! (Condición Cumplida)" else "Colores diferentes (Fuera de tolerancia)",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isMatch) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }

                        // Botón para detener la captura
                        OutlinedButton(
                            onClick = onStopCapture,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Stop, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "Detener Captura de Pantalla", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            // --- BANCO DE PRUEBAS DE GESTOS (SPRINT 2) ---
            OutlinedCard(
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Gesture,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .fillMaxSize()
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Banco de Pruebas de Gestos",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Sprint 2: Validación de Accesibilidad",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }

                    Text(
                        text = "Verifica que el servicio inyecte toques y gestos reales sin intervención de tu dedo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Botón Objetivo (Target) que será tocado por el servicio de accesibilidad
                    val targetBgColor by animateColorAsState(
                        targetValue = if (targetTapCount > 0) Color(0xFF2E7D32) else MaterialTheme.colorScheme.primaryContainer,
                        label = "targetColor"
                    )

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = targetBgColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coordinates ->
                                val position = coordinates.positionInWindow()
                                val centerX = (position.x + coordinates.size.width / 2f).toInt()
                                val centerY = (position.y + coordinates.size.height / 2f).toInt()
                                targetCoordinates = Pair(centerX, centerY)
                            }
                    ) {
                        Button(
                            onClick = {
                                targetTapCount++
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Transparent,
                                contentColor = if (targetTapCount > 0) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(imageVector = Icons.Default.AdsClick, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (targetTapCount == 0) {
                                    "Botón Objetivo (Toques recibidos: 0)"
                                } else {
                                    "¡Toque recibido! Total: $targetTapCount"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Mensaje de estado de la prueba de gestos
                    AnimatedVisibility(visible = testStatusText != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = if (isTestSuccess) Color(0xFFE8F5E9) else MaterialTheme.colorScheme.errorContainer,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .padding(12.dp)
                        ) {
                            Icon(
                                imageVector = if (isTestSuccess) Icons.Default.Check else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = if (isTestSuccess) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = testStatusText.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isTestSuccess) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onErrorContainer,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // Botones de acción de prueba de gestos
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val coords = targetCoordinates ?: return@FilledTonalButton
                                coroutineScope.launch {
                                    testStatusText = null
                                    for (i in 3 downTo 1) {
                                        testCountdown = i
                                        testStatusText = "Simulando toque en $i segundos..."
                                        delay(1000L)
                                    }
                                    testCountdown = 0
                                    testStatusText = "Inyectando tap en (${coords.first}, ${coords.second})..."

                                    val result = GestureManager.tap(
                                        x = coords.first,
                                        y = coords.second,
                                        durationMs = 50L,
                                        jitterRadius = 2
                                    )

                                    when (result) {
                                        is GestureResult.Success -> {
                                            isTestSuccess = true
                                            testStatusText = "¡Gesto simulado con éxito por Accesibilidad!"
                                        }
                                        is GestureResult.ServiceNotConnected -> {
                                            isTestSuccess = false
                                            testStatusText = "Error: El servicio de accesibilidad está inactivo."
                                        }
                                        is GestureResult.Failed -> {
                                            isTestSuccess = false
                                            testStatusText = "Error: ${result.reason}"
                                        }
                                    }
                                    testCountdown = -1
                                }
                            },
                            enabled = testCountdown == -1 && permissionStatus.isAccessibilityGranted,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (testCountdown > 0) "$testCountdown s..." else "Probar Tap",
                                fontSize = 13.sp
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                val coords = targetCoordinates ?: return@OutlinedButton
                                coroutineScope.launch {
                                    testStatusText = "Iniciando Swipe en 2 segundos..."
                                    delay(2000L)

                                    val result = GestureManager.swipe(
                                        startX = coords.first,
                                        startY = coords.second + 300,
                                        endX = coords.first,
                                        endY = coords.second - 300,
                                        durationMs = 350L
                                    )

                                    when (result) {
                                        is GestureResult.Success -> {
                                            isTestSuccess = true
                                            testStatusText = "¡Swipe ejecutado con éxito!"
                                        }
                                        is GestureResult.ServiceNotConnected -> {
                                            isTestSuccess = false
                                            testStatusText = "Error: Servicio de accesibilidad inactivo."
                                        }
                                        is GestureResult.Failed -> {
                                            isTestSuccess = false
                                            testStatusText = "Error al ejecutar el swipe."
                                        }
                                    }
                                }
                            },
                            enabled = testCountdown == -1 && permissionStatus.isAccessibilityGranted,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(imageVector = Icons.Default.Swipe, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Probar Swipe", fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}
