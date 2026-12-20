package com.example.pixelmacro.ui.editor

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pixelmacro.capture.EyedropperCaptureStore
import com.example.pixelmacro.capture.ScreenCaptureManager
import com.example.pixelmacro.domain.model.ColorRef
import com.example.pixelmacro.domain.model.CompareOp
import com.example.pixelmacro.domain.model.ConditionNode
import com.example.pixelmacro.domain.model.MacroBlock
import com.example.pixelmacro.domain.model.MacroVariable
import com.example.pixelmacro.domain.model.PointRef
import com.example.pixelmacro.domain.model.VariableType
import kotlin.math.roundToInt

/**
 * Contenido del BottomSheet para administrar las variables de la macro (POINT, COLOR, INT, TIMER).
 */
@Composable
fun VariablesSheetContent(
    variables: List<MacroVariable>,
    referenceWidth: Int,
    referenceHeight: Int,
    onVariablesChange: (List<MacroVariable>) -> Unit,
    onLaunchEyedropper: () -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val latestSample by EyedropperCaptureStore.latestSample.collectAsState()
    var newType by remember { mutableStateOf(VariableType.POINT) }
    var newName by remember { mutableStateOf("") }
    var newPxX by remember { mutableStateOf((referenceWidth / 2).toString()) }
    var newPxY by remember { mutableStateOf((referenceHeight / 2).toString()) }
    var newHex by remember { mutableStateOf("#FFFFFF") }
    var newIntVal by remember { mutableStateOf("0") }
    var formError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Variables de la Macro",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            FilledTonalButton(
                onClick = onLaunchEyedropper,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Default.Colorize, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Gotero", fontSize = 12.sp)
            }
        }

        latestSample?.let { sample ->
            OutlinedCard(
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .background(
                                    Color(ScreenCaptureManager.parseHexColor(sample.hex)),
                                    RoundedCornerShape(6.dp)
                                )
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Último Gotero: (${sample.xPx}, ${sample.yPx}) • ${sample.hex}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                newPxX = sample.xPx.toString()
                                newPxY = sample.yPx.toString()
                                newHex = sample.hex
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Rellenar campos", fontSize = 11.sp)
                        }
                        Button(
                            onClick = {
                                val existingNames = variables.map { it.name }.toSet()
                                var idx = 1
                                while ("punto_$idx" in existingNames || "color_$idx" in existingNames) {
                                    idx++
                                }
                                val pointVar = MacroVariable.PointVar(
                                    name = "punto_$idx",
                                    xNorm = sample.xNorm,
                                    yNorm = sample.yNorm
                                )
                                val colorVar = MacroVariable.ColorVar(
                                    name = "color_$idx",
                                    hex = sample.hex
                                )
                                onVariablesChange(variables + pointVar + colorVar)
                                Toast.makeText(
                                    context,
                                    "Creadas punto_$idx y color_$idx",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Crear POINT+COLOR", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        if (variables.isEmpty()) {
            Text(
                text = "Sin variables declaradas. Agrega puntos, colores, enteros o temporizadores reutilizables.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            variables.forEach { variable ->
                OutlinedCard(
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (variable is MacroVariable.ColorVar) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .background(
                                        Color(ScreenCaptureManager.parseHexColor(variable.hex)),
                                        RoundedCornerShape(6.dp)
                                    )
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${variable.name} (${variable.variableType.name})",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            val detail = when (variable) {
                                is MacroVariable.PointVar -> {
                                    val px = (variable.xNorm * referenceWidth).roundToInt()
                                    val py = (variable.yNorm * referenceHeight).roundToInt()
                                    "($px, $py) px • norm (${String.format("%.3f", variable.xNorm)}, ${String.format("%.3f", variable.yNorm)})"
                                }
                                is MacroVariable.ColorVar -> variable.hex
                                is MacroVariable.IntVar -> "Inicial: ${variable.initialValue}"
                                is MacroVariable.TimerVar -> "Cronómetro en ms"
                            }
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = { onVariablesChange(variables.filterNot { it.name == variable.name }) }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Eliminar variable",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        Text(
            text = "Agregar Nueva Variable",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            VariableType.entries.forEach { type ->
                FilterChip(
                    selected = newType == type,
                    onClick = {
                        newType = type
                        formError = null
                    },
                    label = { Text(type.name, fontSize = 11.sp) }
                )
            }
        }

        OutlinedTextField(
            value = newName,
            onValueChange = {
                newName = it
                formError = null
            },
            label = { Text("Nombre (ej. btn_atacar)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        when (newType) {
            VariableType.POINT -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newPxX,
                        onValueChange = { newPxX = it.filter { ch -> ch.isDigit() } },
                        label = { Text("X (px / $referenceWidth)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = newPxY,
                        onValueChange = { newPxY = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Y (px / $referenceHeight)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            VariableType.COLOR -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(
                                Color(ScreenCaptureManager.parseHexColor(newHex)),
                                RoundedCornerShape(8.dp)
                            )
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    )
                    OutlinedTextField(
                        value = newHex,
                        onValueChange = { newHex = it.uppercase() },
                        label = { Text("Color HEX (#RRGGBB)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                                .primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                            if (!clip.isNullOrBlank()) {
                                newHex = if (clip.startsWith("#")) clip.uppercase() else "#${clip.uppercase()}"
                            } else {
                                Toast.makeText(context, "Portapapeles vacío", Toast.LENGTH_SHORT).show()
                            }
                        }
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = "Pegar color")
                    }
                }
            }
            VariableType.INT -> {
                OutlinedTextField(
                    value = newIntVal,
                    onValueChange = { newIntVal = it.filterIndexed { i, c -> c.isDigit() || (i == 0 && c == '-') } },
                    label = { Text("Valor inicial") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            VariableType.TIMER -> Unit
        }

        formError?.let {
            Text(text = it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f)) {
                Text("Cerrar")
            }
            Button(
                onClick = {
                    val trimmedName = newName.trim()
                    if (trimmedName.isBlank()) {
                        formError = "Ingresa un nombre válido."
                        return@Button
                    }
                    if (variables.any { it.name == trimmedName }) {
                        formError = "Ya existe una variable llamada '$trimmedName'."
                        return@Button
                    }
                    val created = when (newType) {
                        VariableType.POINT -> {
                            val px = (newPxX.toIntOrNull() ?: 0).coerceIn(0, referenceWidth)
                            val py = (newPxY.toIntOrNull() ?: 0).coerceIn(0, referenceHeight)
                            MacroVariable.PointVar(
                                name = trimmedName,
                                xNorm = (px.toDouble() / referenceWidth.coerceAtLeast(1)).coerceIn(0.0, 1.0),
                                yNorm = (py.toDouble() / referenceHeight.coerceAtLeast(1)).coerceIn(0.0, 1.0)
                            )
                        }
                        VariableType.COLOR -> {
                            val cleanHex = if (newHex.startsWith("#")) newHex else "#$newHex"
                            if (!Regex("^#[0-9A-Fa-f]{6}$").matches(cleanHex)) {
                                formError = "Formato esperado: #RRGGBB"
                                return@Button
                            }
                            MacroVariable.ColorVar(name = trimmedName, hex = cleanHex.uppercase())
                        }
                        VariableType.INT -> {
                            MacroVariable.IntVar(name = trimmedName, initialValue = newIntVal.toIntOrNull() ?: 0)
                        }
                        VariableType.TIMER -> {
                            MacroVariable.TimerVar(name = trimmedName)
                        }
                    }
                    onVariablesChange(variables + created)
                    newName = ""
                    formError = null
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Agregar")
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

/**
 * Contenido del BottomSheet para editar los parámetros de un bloque o su condición.
 */
@Composable
fun BlockParamsSheetContent(
    block: MacroBlock,
    variables: List<MacroVariable>,
    referenceWidth: Int,
    referenceHeight: Int,
    onLaunchEyedropper: () -> Unit = {},
    onSave: (MacroBlock) -> Unit,
    onCancel: () -> Unit
) {
    var edited by remember(block) { mutableStateOf(block) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Editar Bloque (${block.category.label})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        when (val current = edited) {
            is MacroBlock.IfElse -> {
                Text(
                    text = "Condición del IF",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                ConditionEditor(
                    node = current.condition,
                    variables = variables,
                    referenceWidth = referenceWidth,
                    referenceHeight = referenceHeight,
                    onLaunchEyedropper = onLaunchEyedropper,
                    onChange = { edited = current.copy(condition = it) }
                )
            }

            is MacroBlock.While -> {
                OutlinedTextField(
                    value = current.tickDelayMs.toString(),
                    onValueChange = { txt ->
                        val v = txt.filter(Char::isDigit).toLongOrNull() ?: 30L
                        edited = current.copy(tickDelayMs = v)
                    },
                    label = { Text("Pausa entre ciclos (ms, mín. 30)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Condición del WHILE",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                ConditionEditor(
                    node = current.condition,
                    variables = variables,
                    referenceWidth = referenceWidth,
                    referenceHeight = referenceHeight,
                    onLaunchEyedropper = onLaunchEyedropper,
                    onChange = { edited = current.copy(condition = it) }
                )
            }

            is MacroBlock.Repeat -> {
                val intVars = variables.filterIsInstance<MacroVariable.IntVar>()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = current.countVarName == null,
                        onClick = { edited = current.copy(countVarName = null) },
                        label = { Text("Cantidad fija") }
                    )
                    FilterChip(
                        selected = current.countVarName != null,
                        enabled = intVars.isNotEmpty(),
                        onClick = {
                            val first = intVars.firstOrNull()?.name ?: return@FilterChip
                            edited = current.copy(countVarName = first)
                        },
                        label = { Text("Variable INT") }
                    )
                }

                if (current.countVarName == null) {
                    OutlinedTextField(
                        value = current.count.toString(),
                        onValueChange = { txt ->
                            val c = txt.filter(Char::isDigit).toIntOrNull() ?: 1
                            edited = current.copy(count = c.coerceAtLeast(1))
                        },
                        label = { Text("Repeticiones (>= 1)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    VariablePickerRow(
                        label = "Variable contador",
                        options = intVars.map { it.name },
                        selected = current.countVarName,
                        onSelect = { edited = current.copy(countVarName = it) }
                    )
                }
            }

            is MacroBlock.Wait -> {
                OutlinedTextField(
                    value = current.durationMs.toString(),
                    onValueChange = { txt ->
                        val ms = txt.filter(Char::isDigit).toLongOrNull() ?: 1L
                        edited = current.copy(durationMs = ms)
                    },
                    label = { Text("Duración (ms)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = current.randomVarianceMs.toString(),
                    onValueChange = { txt ->
                        val v = txt.filter(Char::isDigit).toLongOrNull() ?: 0L
                        edited = current.copy(randomVarianceMs = v)
                    },
                    label = { Text("Variación aleatoria ±ms (opcional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            is MacroBlock.Break -> {
                Text("Sale del bucle WHILE o REPEAT más cercano.", style = MaterialTheme.typography.bodyMedium)
            }

            is MacroBlock.Stop -> {
                Text("Finaliza por completo la ejecución de la macro.", style = MaterialTheme.typography.bodyMedium)
            }

            is MacroBlock.Tap -> {
                PointRefEditor(
                    title = "Punto de Toque",
                    ref = current.point,
                    pointVars = variables.filterIsInstance<MacroVariable.PointVar>(),
                    referenceWidth = referenceWidth,
                    referenceHeight = referenceHeight,
                    onLaunchEyedropper = onLaunchEyedropper,
                    onChange = { edited = current.copy(point = it) }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = current.durationMs.toString(),
                        onValueChange = { txt ->
                            val d = txt.filter(Char::isDigit).toLongOrNull() ?: 50L
                            edited = current.copy(durationMs = d)
                        },
                        label = { Text("Duración (ms)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = current.jitterRadius.toString(),
                        onValueChange = { txt ->
                            val j = txt.filter(Char::isDigit).toIntOrNull() ?: 0
                            edited = current.copy(jitterRadius = j)
                        },
                        label = { Text("Jitter (px)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            is MacroBlock.LongPress -> {
                PointRefEditor(
                    title = "Punto de Pulsación",
                    ref = current.point,
                    pointVars = variables.filterIsInstance<MacroVariable.PointVar>(),
                    referenceWidth = referenceWidth,
                    referenceHeight = referenceHeight,
                    onLaunchEyedropper = onLaunchEyedropper,
                    onChange = { edited = current.copy(point = it) }
                )
                OutlinedTextField(
                    value = current.durationMs.toString(),
                    onValueChange = { txt ->
                        val d = txt.filter(Char::isDigit).toLongOrNull() ?: 800L
                        edited = current.copy(durationMs = d)
                    },
                    label = { Text("Duración (ms)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            is MacroBlock.Swipe -> {
                PointRefEditor(
                    title = "Punto Inicial",
                    ref = current.start,
                    pointVars = variables.filterIsInstance<MacroVariable.PointVar>(),
                    referenceWidth = referenceWidth,
                    referenceHeight = referenceHeight,
                    onLaunchEyedropper = onLaunchEyedropper,
                    onChange = { edited = current.copy(start = it) }
                )
                PointRefEditor(
                    title = "Punto Final",
                    ref = current.end,
                    pointVars = variables.filterIsInstance<MacroVariable.PointVar>(),
                    referenceWidth = referenceWidth,
                    referenceHeight = referenceHeight,
                    onLaunchEyedropper = onLaunchEyedropper,
                    onChange = { edited = current.copy(end = it) }
                )
                OutlinedTextField(
                    value = current.durationMs.toString(),
                    onValueChange = { txt ->
                        val d = txt.filter(Char::isDigit).toLongOrNull() ?: 300L
                        edited = current.copy(durationMs = d)
                    },
                    label = { Text("Duración del deslizamiento (ms)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            is MacroBlock.SetIntVar -> {
                val intVars = variables.filterIsInstance<MacroVariable.IntVar>().map { it.name }
                VariablePickerRow(
                    label = "Variable INT",
                    options = intVars,
                    selected = current.varName,
                    onSelect = { edited = current.copy(varName = it) }
                )
                OutlinedTextField(
                    value = current.value.toString(),
                    onValueChange = { txt ->
                        val v = txt.filterIndexed { i, c -> c.isDigit() || (i == 0 && c == '-') }.toIntOrNull() ?: 0
                        edited = current.copy(value = v)
                    },
                    label = { Text("Nuevo valor") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            is MacroBlock.IncrementIntVar -> {
                val intVars = variables.filterIsInstance<MacroVariable.IntVar>().map { it.name }
                VariablePickerRow(
                    label = "Variable INT",
                    options = intVars,
                    selected = current.varName,
                    onSelect = { edited = current.copy(varName = it) }
                )
                OutlinedTextField(
                    value = current.delta.toString(),
                    onValueChange = { txt ->
                        val v = txt.filterIndexed { i, c -> c.isDigit() || (i == 0 && c == '-') }.toIntOrNull() ?: 1
                        edited = current.copy(delta = v)
                    },
                    label = { Text("Incremento (puede ser negativo)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            is MacroBlock.StartTimer -> {
                val timers = variables.filterIsInstance<MacroVariable.TimerVar>().map { it.name }
                VariablePickerRow(
                    label = "Temporizador a iniciar",
                    options = timers,
                    selected = current.timerName,
                    onSelect = { edited = current.copy(timerName = it) }
                )
            }

            is MacroBlock.ResetTimer -> {
                val timers = variables.filterIsInstance<MacroVariable.TimerVar>().map { it.name }
                VariablePickerRow(
                    label = "Temporizador a reiniciar",
                    options = timers,
                    selected = current.timerName,
                    onSelect = { edited = current.copy(timerName = it) }
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text("Cancelar")
            }
            Button(
                onClick = {
                    val sanitized = when (val b = edited) {
                        is MacroBlock.While -> b.copy(tickDelayMs = b.tickDelayMs.coerceAtLeast(30L))
                        is MacroBlock.Wait -> b.copy(durationMs = b.durationMs.coerceAtLeast(1L))
                        is MacroBlock.Tap -> b.copy(durationMs = b.durationMs.coerceAtLeast(1L))
                        is MacroBlock.LongPress -> b.copy(durationMs = b.durationMs.coerceAtLeast(1L))
                        is MacroBlock.Swipe -> b.copy(durationMs = b.durationMs.coerceAtLeast(1L))
                        else -> b
                    }
                    onSave(sanitized)
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Aplicar")
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
fun ConditionEditor(
    node: ConditionNode,
    variables: List<MacroVariable>,
    referenceWidth: Int,
    referenceHeight: Int,
    onLaunchEyedropper: () -> Unit = {},
    onChange: (ConditionNode) -> Unit,
    depth: Int = 0
) {
    val pointVars = variables.filterIsInstance<MacroVariable.PointVar>()
    val colorVars = variables.filterIsInstance<MacroVariable.ColorVar>()
    val timerVars = variables.filterIsInstance<MacroVariable.TimerVar>()
    val intVars = variables.filterIsInstance<MacroVariable.IntVar>()

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (depth % 2 == 0) 0.45f else 0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val typeItems = listOf("PIXEL", "TIMER", "VAR", "AND", "OR", "NOT")
            val currentTag = when (node) {
                is ConditionNode.PixelMatch -> "PIXEL"
                is ConditionNode.TimerCompare -> "TIMER"
                is ConditionNode.VarCompare -> "VAR"
                is ConditionNode.And -> "AND"
                is ConditionNode.Or -> "OR"
                is ConditionNode.Not -> "NOT"
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                typeItems.forEach { tag ->
                    FilterChip(
                        selected = currentTag == tag,
                        onClick = {
                            if (currentTag == tag) return@FilterChip
                            val updated = when (tag) {
                                "PIXEL" -> ConditionNode.PixelMatch()
                                "TIMER" -> ConditionNode.TimerCompare(timerName = timerVars.firstOrNull()?.name.orEmpty())
                                "VAR" -> ConditionNode.VarCompare(varName = intVars.firstOrNull()?.name.orEmpty())
                                "AND" -> ConditionNode.And(left = node, right = ConditionNode.PixelMatch())
                                "OR" -> ConditionNode.Or(left = node, right = ConditionNode.PixelMatch())
                                else -> ConditionNode.Not(operand = node)
                            }
                            onChange(updated)
                        },
                        label = { Text(tag, fontSize = 11.sp) }
                    )
                }
            }

            when (node) {
                is ConditionNode.PixelMatch -> {
                    PointRefEditor(
                        title = "Coordenada",
                        ref = node.point,
                        pointVars = pointVars,
                        referenceWidth = referenceWidth,
                        referenceHeight = referenceHeight,
                        onLaunchEyedropper = onLaunchEyedropper,
                        onChange = { onChange(node.copy(point = it)) }
                    )
                    ColorRefEditor(
                        ref = node.color,
                        colorVars = colorVars,
                        onLaunchEyedropper = onLaunchEyedropper,
                        onChange = { onChange(node.copy(color = it)) }
                    )
                    Text(
                        text = "Tolerancia euclidiana: ${node.tolerancePercent}%",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = node.tolerancePercent.toFloat(),
                        onValueChange = { onChange(node.copy(tolerancePercent = it.roundToInt().coerceIn(0, 100))) },
                        valueRange = 0f..100f
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Negar condición (!=)", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = node.negate,
                            onCheckedChange = { onChange(node.copy(negate = it)) }
                        )
                    }
                }

                is ConditionNode.TimerCompare -> {
                    VariablePickerRow(
                        label = "Cronómetro",
                        options = timerVars.map { it.name },
                        selected = node.timerName,
                        onSelect = { onChange(node.copy(timerName = it)) }
                    )
                    CompareOpPicker(
                        selected = node.operator,
                        onSelect = { onChange(node.copy(operator = it)) }
                    )
                    OutlinedTextField(
                        value = node.thresholdMs.toString(),
                        onValueChange = { txt ->
                            val v = txt.filter(Char::isDigit).toLongOrNull() ?: 0L
                            onChange(node.copy(thresholdMs = v))
                        },
                        label = { Text("Umbral (ms)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                is ConditionNode.VarCompare -> {
                    VariablePickerRow(
                        label = "Variable INT",
                        options = intVars.map { it.name },
                        selected = node.varName,
                        onSelect = { onChange(node.copy(varName = it)) }
                    )
                    CompareOpPicker(
                        selected = node.operator,
                        onSelect = { onChange(node.copy(operator = it)) }
                    )
                    OutlinedTextField(
                        value = node.value.toString(),
                        onValueChange = { txt ->
                            val v = txt.filterIndexed { i, c -> c.isDigit() || (i == 0 && c == '-') }.toIntOrNull() ?: 0
                            onChange(node.copy(value = v))
                        },
                        label = { Text("Valor a comparar") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                is ConditionNode.And -> {
                    Text("Operando Izquierdo (AND)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    ConditionEditor(node.left, variables, referenceWidth, referenceHeight, onLaunchEyedropper, { onChange(node.copy(left = it)) }, depth + 1)
                    Text("Operando Derecho (AND)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    ConditionEditor(node.right, variables, referenceWidth, referenceHeight, onLaunchEyedropper, { onChange(node.copy(right = it)) }, depth + 1)
                }

                is ConditionNode.Or -> {
                    Text("Operando Izquierdo (OR)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    ConditionEditor(node.left, variables, referenceWidth, referenceHeight, onLaunchEyedropper, { onChange(node.copy(left = it)) }, depth + 1)
                    Text("Operando Derecho (OR)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    ConditionEditor(node.right, variables, referenceWidth, referenceHeight, onLaunchEyedropper, { onChange(node.copy(right = it)) }, depth + 1)
                }

                is ConditionNode.Not -> {
                    Text("Negación (NOT)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    ConditionEditor(node.operand, variables, referenceWidth, referenceHeight, onLaunchEyedropper, { onChange(node.copy(operand = it)) }, depth + 1)
                }
            }
        }
    }
}

@Composable
private fun PointRefEditor(
    title: String,
    ref: PointRef,
    pointVars: List<MacroVariable.PointVar>,
    referenceWidth: Int,
    referenceHeight: Int,
    onLaunchEyedropper: () -> Unit = {},
    onChange: (PointRef) -> Unit
) {
    val latestSample by EyedropperCaptureStore.latestSample.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = ref is PointRef.Literal,
                onClick = { if (ref !is PointRef.Literal) onChange(PointRef.Literal(0.5, 0.5)) },
                label = { Text("Coordenada (px)", fontSize = 11.sp) }
            )
            FilterChip(
                selected = ref is PointRef.Variable,
                enabled = pointVars.isNotEmpty(),
                onClick = {
                    val name = pointVars.firstOrNull()?.name ?: return@FilterChip
                    onChange(PointRef.Variable(name))
                },
                label = { Text("Variable POINT", fontSize = 11.sp) }
            )
            FilterChip(
                selected = false,
                onClick = onLaunchEyedropper,
                leadingIcon = { Icon(Icons.Default.Colorize, contentDescription = null, modifier = Modifier.size(14.dp)) },
                label = { Text("Gotero", fontSize = 11.sp) }
            )
            latestSample?.let { sample ->
                FilterChip(
                    selected = false,
                    onClick = { onChange(PointRef.Literal(sample.xNorm, sample.yNorm)) },
                    label = { Text("Usar (${sample.xPx}, ${sample.yPx})", fontSize = 11.sp) }
                )
            }
        }

        when (ref) {
            is PointRef.Literal -> {
                var pxX by remember(ref) { mutableStateOf((ref.xNorm * referenceWidth).roundToInt().toString()) }
                var pxY by remember(ref) { mutableStateOf((ref.yNorm * referenceHeight).roundToInt().toString()) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pxX,
                        onValueChange = { txt ->
                            val clean = txt.filter(Char::isDigit)
                            pxX = clean
                            val x = (clean.toIntOrNull() ?: 0).coerceIn(0, referenceWidth)
                            onChange(ref.copy(xNorm = (x.toDouble() / referenceWidth.coerceAtLeast(1)).coerceIn(0.0, 1.0)))
                        },
                        label = { Text("X (px)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = pxY,
                        onValueChange = { txt ->
                            val clean = txt.filter(Char::isDigit)
                            pxY = clean
                            val y = (clean.toIntOrNull() ?: 0).coerceIn(0, referenceHeight)
                            onChange(ref.copy(yNorm = (y.toDouble() / referenceHeight.coerceAtLeast(1)).coerceIn(0.0, 1.0)))
                        },
                        label = { Text("Y (px)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            is PointRef.Variable -> {
                VariablePickerRow(
                    label = "Punto guardado",
                    options = pointVars.map { it.name },
                    selected = ref.varName,
                    onSelect = { onChange(PointRef.Variable(it)) }
                )
            }
        }
    }
}

@Composable
private fun ColorRefEditor(
    ref: ColorRef,
    colorVars: List<MacroVariable.ColorVar>,
    onLaunchEyedropper: () -> Unit = {},
    onChange: (ColorRef) -> Unit
) {
    val context = LocalContext.current
    val latestSample by EyedropperCaptureStore.latestSample.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "Color Objetivo", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = ref is ColorRef.Literal,
                onClick = { if (ref !is ColorRef.Literal) onChange(ColorRef.Literal("#FFFFFF")) },
                label = { Text("HEX Literal", fontSize = 11.sp) }
            )
            FilterChip(
                selected = ref is ColorRef.Variable,
                enabled = colorVars.isNotEmpty(),
                onClick = {
                    val name = colorVars.firstOrNull()?.name ?: return@FilterChip
                    onChange(ColorRef.Variable(name))
                },
                label = { Text("Variable COLOR", fontSize = 11.sp) }
            )
            FilterChip(
                selected = false,
                onClick = onLaunchEyedropper,
                leadingIcon = { Icon(Icons.Default.Colorize, contentDescription = null, modifier = Modifier.size(14.dp)) },
                label = { Text("Gotero", fontSize = 11.sp) }
            )
            latestSample?.let { sample ->
                FilterChip(
                    selected = false,
                    onClick = { onChange(ColorRef.Literal(sample.hex)) },
                    label = { Text("Usar ${sample.hex}", fontSize = 11.sp) }
                )
            }
        }

        when (ref) {
            is ColorRef.Literal -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(
                                Color(ScreenCaptureManager.parseHexColor(ref.hex)),
                                RoundedCornerShape(8.dp)
                            )
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    )
                    OutlinedTextField(
                        value = ref.hex,
                        onValueChange = { onChange(ColorRef.Literal(it.uppercase())) },
                        label = { Text("HEX (#RRGGBB)") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                                .primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                            if (!clip.isNullOrBlank()) {
                                val normalized = if (clip.startsWith("#")) clip.uppercase() else "#${clip.uppercase()}"
                                onChange(ColorRef.Literal(normalized))
                            }
                        }
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = "Pegar HEX")
                    }
                }
            }
            is ColorRef.Variable -> {
                VariablePickerRow(
                    label = "Color guardado",
                    options = colorVars.map { it.name },
                    selected = ref.varName,
                    onSelect = { onChange(ColorRef.Variable(it)) }
                )
            }
        }
    }
}

@Composable
private fun VariablePickerRow(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelSmall)
        if (options.isEmpty()) {
            Text(
                text = "No hay variables compatibles declaradas (créalas desde el botón Variables).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                options.forEach { name ->
                    FilterChip(
                        selected = selected == name,
                        onClick = { onSelect(name) },
                        label = { Text(name, fontSize = 11.sp) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CompareOpPicker(
    selected: CompareOp,
    onSelect: (CompareOp) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CompareOp.entries.forEach { op ->
            FilterChip(
                selected = selected == op,
                onClick = { onSelect(op) },
                label = { Text(op.symbol, fontFamily = FontFamily.Monospace) }
            )
        }
    }
}
