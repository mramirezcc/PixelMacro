package com.example.pixelmacro.ui.editor

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pixelmacro.data.repository.MacroRepository
import com.example.pixelmacro.domain.model.BlockCategory
import com.example.pixelmacro.domain.model.Macro
import com.example.pixelmacro.domain.model.MacroBlock
import com.example.pixelmacro.domain.validation.MacroValidator
import com.example.pixelmacro.ui.macros.ExportMacroDialog
import kotlin.math.roundToInt

private sealed interface DropZoneKey {
    data class StatementTarget(val location: BlockLocation) : DropZoneKey
    data class StatementAt(val location: BlockLocation, val index: Int, val blockId: String) : DropZoneKey
    data class ConditionTarget(val blockId: String) : DropZoneKey
}

private sealed interface DragPayload {
    val category: BlockCategory
    val label: String

    data class ExistingBlock(val block: MacroBlock) : DragPayload {
        override val category: BlockCategory get() = block.category
        override val label: String get() = block::class.simpleName ?: "Bloque"
    }

    data class PaletteTemplate(val template: PaletteBlockTemplate) : DragPayload {
        override val category: BlockCategory get() = template.category
        override val label: String get() = template.title
    }
}

private fun categoryAccentColor(category: BlockCategory): Color = when (category) {
    BlockCategory.CONTROL -> Color(0xFFF59E0B)
    BlockCategory.CONDICION -> Color(0xFF6366F1)
    BlockCategory.GESTO -> Color(0xFF10B981)
    BlockCategory.VARIABLE -> Color(0xFFA855F7)
}

/**
 * Editor modular de macros con lista indentada, inserción Tap-to-Insert y Drag & Drop con Type-Safe Snapping.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MacroEditorScreen(
    initialMacro: Macro,
    onLaunchEyedropper: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current

    var macro by remember(initialMacro.id) { mutableStateOf(initialMacro) }
    var hasUnsavedChanges by remember(initialMacro.id) { mutableStateOf(false) }

    var selectedTab by remember { mutableStateOf(BlockCategory.CONTROL) }
    var activeSelection by remember {
        mutableStateOf<EditorSelection>(EditorSelection.StatementSlot(BlockLocation()))
    }

    var editingBlockId by remember { mutableStateOf<String?>(null) }
    var showVariablesSheet by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }
    var validationErrors by remember { mutableStateOf<List<String>?>(null) }

    // Estado de Drag & Drop con Type-Safe Snapping
    var activeDrag by remember { mutableStateOf<DragPayload?>(null) }
    var dragFingerInRoot by remember { mutableStateOf<Offset?>(null) }
    val dropZoneBounds = remember { mutableStateMapOf<DropZoneKey, Rect>() }

    fun isDropCompatible(payload: DragPayload, zone: DropZoneKey): Boolean = when (zone) {
        is DropZoneKey.ConditionTarget -> payload.category == BlockCategory.CONDICION
        is DropZoneKey.StatementTarget -> {
            if (payload.category == BlockCategory.CONDICION) {
                false
            } else if (payload is DragPayload.ExistingBlock) {
                val id = payload.block.id
                zone.location.parentId != id &&
                    !MacroBlockTreeOps.isDescendant(macro.blocks, id, zone.location.parentId)
            } else {
                true
            }
        }
        is DropZoneKey.StatementAt -> {
            if (payload.category == BlockCategory.CONDICION) {
                false
            } else if (payload is DragPayload.ExistingBlock) {
                val id = payload.block.id
                id != zone.blockId &&
                    zone.location.parentId != id &&
                    !MacroBlockTreeOps.isDescendant(macro.blocks, id, zone.location.parentId)
            } else {
                true
            }
        }
    }

    fun findHoveredCompatibleZone(payload: DragPayload?, finger: Offset?): DropZoneKey? {
        if (payload == null || finger == null) return null
        return dropZoneBounds.entries
            .asSequence()
            .filter { (zone, rect) -> rect.contains(finger) && isDropCompatible(payload, zone) }
            .minByOrNull { (_, rect) -> rect.width * rect.height }
            ?.key
    }

    val hoveredCompatibleZone: DropZoneKey? = findHoveredCompatibleZone(activeDrag, dragFingerInRoot)

    fun updateBlocks(newBlocks: List<MacroBlock>) {
        macro = macro.copy(blocks = newBlocks)
        hasUnsavedChanges = true
    }

    fun saveMacro(): Boolean {
        val validation = MacroValidator.validate(macro)
        if (!validation.isValid) {
            validationErrors = validation.errors
            return false
        }
        MacroRepository.saveMacro(context, macro)
        hasUnsavedChanges = false
        Toast.makeText(context, "Macro guardada", Toast.LENGTH_SHORT).show()
        return true
    }

    fun handleTapTemplate(template: PaletteBlockTemplate) {
        if (template.category == BlockCategory.CONDICION) {
            when (val sel = activeSelection) {
                is EditorSelection.ConditionSlot -> {
                    val parent = MacroBlockTreeOps.findBlockById(macro.blocks, sel.blockId)
                    val existingCond = when (parent) {
                        is MacroBlock.IfElse -> parent.condition
                        is MacroBlock.While -> parent.condition
                        else -> null
                    }
                    val newCond = template.createConditionNode(existingCond, macro.variables) ?: return
                    updateBlocks(MacroBlockTreeOps.setConditionOnBlock(macro.blocks, sel.blockId, newCond))
                }
                is EditorSelection.StatementSlot -> {
                    Toast.makeText(
                        context,
                        "Type-Safe: Selecciona la ranura CONDICION de un IF o WHILE.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        } else {
            when (val sel = activeSelection) {
                is EditorSelection.StatementSlot -> {
                    val newBlock = template.createStatementBlock(macro.variables) ?: return
                    updateBlocks(MacroBlockTreeOps.insertBlockAt(macro.blocks, sel.location, newBlock))
                }
                is EditorSelection.ConditionSlot -> {
                    Toast.makeText(
                        context,
                        "Type-Safe: En una ranura de condición solo encajan bloques CONDICION.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    fun completeDragDrop() {
        val payload = activeDrag
        val targetZone = findHoveredCompatibleZone(payload, dragFingerInRoot)
        activeDrag = null
        dragFingerInRoot = null
        if (payload == null || targetZone == null) return

        when (targetZone) {
            is DropZoneKey.StatementTarget -> {
                when (payload) {
                    is DragPayload.ExistingBlock -> {
                        updateBlocks(
                            MacroBlockTreeOps.moveBlockToLocation(
                                macro.blocks,
                                payload.block.id,
                                targetZone.location
                            )
                        )
                    }
                    is DragPayload.PaletteTemplate -> {
                        val newBlock = payload.template.createStatementBlock(macro.variables) ?: return
                        updateBlocks(
                            MacroBlockTreeOps.insertBlockAt(
                                macro.blocks,
                                targetZone.location,
                                newBlock
                            )
                        )
                    }
                }
                activeSelection = EditorSelection.StatementSlot(targetZone.location)
            }
            is DropZoneKey.StatementAt -> {
                when (payload) {
                    is DragPayload.ExistingBlock -> {
                        updateBlocks(
                            MacroBlockTreeOps.moveBlockToLocation(
                                macro.blocks,
                                payload.block.id,
                                targetZone.location,
                                targetZone.index
                            )
                        )
                    }
                    is DragPayload.PaletteTemplate -> {
                        val newBlock = payload.template.createStatementBlock(macro.variables) ?: return
                        updateBlocks(
                            MacroBlockTreeOps.insertBlockAt(
                                macro.blocks,
                                targetZone.location,
                                newBlock,
                                targetZone.index
                            )
                        )
                    }
                }
                activeSelection = EditorSelection.StatementSlot(targetZone.location)
            }
            is DropZoneKey.ConditionTarget -> {
                if (payload is DragPayload.PaletteTemplate) {
                    val parent = MacroBlockTreeOps.findBlockById(macro.blocks, targetZone.blockId)
                    val existing = when (parent) {
                        is MacroBlock.IfElse -> parent.condition
                        is MacroBlock.While -> parent.condition
                        else -> null
                    }
                    val newCond = payload.template.createConditionNode(existing, macro.variables) ?: return
                    updateBlocks(
                        MacroBlockTreeOps.setConditionOnBlock(
                            macro.blocks,
                            targetZone.blockId,
                            newCond
                        )
                    )
                    activeSelection = EditorSelection.ConditionSlot(targetZone.blockId)
                }
            }
        }
    }

    BackHandler(enabled = hasUnsavedChanges) {
        showExitConfirmDialog = true
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (hasUnsavedChanges) {
                                    showExitConfirmDialog = true
                                } else {
                                    onBack()
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Volver"
                            )
                        }
                    },
                    title = {
                        Column(
                            modifier = Modifier.clickable { showRenameDialog = true }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = macro.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Renombrar",
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${macro.countAllBlocks()} bloques • ${if (hasUnsavedChanges) "Sin guardar" else "Guardado"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasUnsavedChanges) Color(0xFFF59E0B) else MaterialTheme.colorScheme.outline
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showVariablesSheet = true }) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Variables (${macro.variables.size})",
                                tint = categoryAccentColor(BlockCategory.VARIABLE)
                            )
                        }
                        IconButton(onClick = { showExportDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.Code,
                                contentDescription = "Exportar JSON"
                            )
                        }
                        IconButton(onClick = { saveMacro() }) {
                            Icon(
                                imageVector = Icons.Default.Save,
                                contentDescription = "Guardar",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                )
            },
            bottomBar = {
                EditorBottomPalette(
                    selectedTab = selectedTab,
                    onTabSelected = { selectedTab = it },
                    activeSelection = activeSelection,
                    onTapTemplate = ::handleTapTemplate,
                    onStartDragTemplate = { template, pos ->
                        activeDrag = DragPayload.PaletteTemplate(template)
                        dragFingerInRoot = pos
                    },
                    onMoveDragTemplate = { pos -> dragFingerInRoot = pos },
                    onEndDragTemplate = { completeDragDrop() }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val rootLocation = BlockLocation()
                val rootZone = DropZoneKey.StatementTarget(rootLocation)
                DisposableEffect(rootZone) {
                    onDispose { dropZoneBounds.remove(rootZone) }
                }

                if (macro.blocks.isEmpty()) {
                    val emptyCompatible = activeDrag?.let { isDropCompatible(it, rootZone) } ?: false
                    val emptyHovered = hoveredCompatibleZone == rootZone
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = when {
                            emptyHovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            emptyCompatible -> Color(0xFF10B981).copy(alpha = 0.12f)
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        },
                        border = if (emptyHovered || emptyCompatible) {
                            BorderStroke(
                                1.5.dp,
                                if (emptyHovered) MaterialTheme.colorScheme.primary else Color(0xFF10B981)
                            )
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coords -> dropZoneBounds[rootZone] = coords.boundsInRoot() }
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Secuencia vacía",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Toca o mantén presionado y arrastra cualquier bloque del panel inferior para insertarlo aquí.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    BlockListTree(
                        blocks = macro.blocks,
                        macro = macro,
                        location = BlockLocation(),
                        depth = 0,
                        activeSelection = activeSelection,
                        activeDrag = activeDrag,
                        hoveredZone = hoveredCompatibleZone,
                        isDropCompatible = ::isDropCompatible,
                        onSelectSlot = { activeSelection = it },
                        onEditBlock = { editingBlockId = it },
                        onMoveBlockDelta = { loc, blockId, delta ->
                            updateBlocks(MacroBlockTreeOps.moveBlockInParent(macro.blocks, loc, blockId, delta))
                        },
                        onDeleteBlock = { blockId ->
                            val (updated, _) = MacroBlockTreeOps.removeBlockById(macro.blocks, blockId)
                            updateBlocks(updated)
                            if (activeSelection is EditorSelection.StatementSlot &&
                                (activeSelection as EditorSelection.StatementSlot).location.parentId == blockId
                            ) {
                                activeSelection = EditorSelection.StatementSlot(BlockLocation())
                            }
                            if (activeSelection is EditorSelection.ConditionSlot &&
                                (activeSelection as EditorSelection.ConditionSlot).blockId == blockId
                            ) {
                                activeSelection = EditorSelection.StatementSlot(BlockLocation())
                            }
                        },
                        onRegisterDropZone = { zone, rect -> dropZoneBounds[zone] = rect },
                        onUnregisterDropZone = { zone -> dropZoneBounds.remove(zone) },
                        onStartDragBlock = { block, pos ->
                            activeDrag = DragPayload.ExistingBlock(block)
                            dragFingerInRoot = pos
                        },
                        onMoveDragBlock = { pos -> dragFingerInRoot = pos },
                        onEndDragBlock = { completeDragDrop() }
                    )

                    // Ranura de inserción al final de la secuencia principal
                    StatementInsertSlot(
                        label = "+ Añadir bloque al final",
                        isSelected = activeSelection == EditorSelection.StatementSlot(rootLocation),
                        isDragCompatible = activeDrag?.let { isDropCompatible(it, rootZone) } ?: false,
                        isHovered = hoveredCompatibleZone == rootZone,
                        onClick = { activeSelection = EditorSelection.StatementSlot(rootLocation) },
                        onBoundsChanged = { dropZoneBounds[rootZone] = it }
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        // Fantasma flotante mientras se arrastra un bloque
        val drag = activeDrag
        val finger = dragFingerInRoot
        if (drag != null && finger != null) {
            val accent = categoryAccentColor(drag.category)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accent,
                shadowElevation = 10.dp,
                modifier = Modifier.offset {
                    IntOffset(
                        (finger.x - 110f).roundToInt(),
                        (finger.y - 60f).roundToInt()
                    )
                }
            ) {
                Text(
                    text = drag.label,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }

    // BottomSheet de edición de bloque
    editingBlockId?.let { id ->
        val block = MacroBlockTreeOps.findBlockById(macro.blocks, id)
        if (block != null) {
            ModalBottomSheet(
                onDismissRequest = { editingBlockId = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                BlockParamsSheetContent(
                    block = block,
                    variables = macro.variables,
                    referenceWidth = macro.referenceWidth,
                    referenceHeight = macro.referenceHeight,
                    onLaunchEyedropper = onLaunchEyedropper,
                    onSave = { updatedBlock ->
                        updateBlocks(MacroBlockTreeOps.updateBlockById(macro.blocks, id) { updatedBlock })
                        editingBlockId = null
                    },
                    onCancel = { editingBlockId = null }
                )
            }
        } else {
            editingBlockId = null
        }
    }

    // BottomSheet de variables
    if (showVariablesSheet) {
        ModalBottomSheet(
            onDismissRequest = { showVariablesSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            VariablesSheetContent(
                variables = macro.variables,
                referenceWidth = macro.referenceWidth,
                referenceHeight = macro.referenceHeight,
                onVariablesChange = { updatedVars ->
                    macro = macro.copy(variables = updatedVars)
                    hasUnsavedChanges = true
                },
                onLaunchEyedropper = onLaunchEyedropper,
                onClose = { showVariablesSheet = false }
            )
        }
    }

    if (showExportDialog) {
        ExportMacroDialog(
            macro = macro,
            onDismiss = { showExportDialog = false }
        )
    }

    if (showRenameDialog) {
        var newName by remember(macro.name) { mutableStateOf(macro.name) }
        var newDesc by remember(macro.description) { mutableStateOf(macro.description) }
        var newMaxIterations by remember(macro.maxIterations) { mutableStateOf(macro.maxIterations.toString()) }
        var newTimeoutSec by remember(macro.maxDurationMs) {
            mutableStateOf((macro.maxDurationMs / 1000L).toString())
        }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Detalles y Límites de la Macro") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Nombre") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newDesc,
                        onValueChange = { newDesc = it },
                        label = { Text("Descripción") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newMaxIterations,
                        onValueChange = { newMaxIterations = it.filter(Char::isDigit) },
                        label = { Text("Máx. iteraciones (0 = sin límite)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newTimeoutSec,
                        onValueChange = { newTimeoutSec = it.filter(Char::isDigit) },
                        label = { Text("Tiempo límite en segundos (0 = sin límite)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsedIter = newMaxIterations.toIntOrNull()?.coerceAtLeast(0) ?: 0
                        val parsedTimeoutMs = (newTimeoutSec.toLongOrNull()?.coerceAtLeast(0L) ?: 0L) * 1000L
                        macro = macro.copy(
                            name = newName.trim(),
                            description = newDesc.trim(),
                            maxIterations = parsedIter,
                            maxDurationMs = parsedTimeoutMs
                        )
                        hasUnsavedChanges = true
                        showRenameDialog = false
                    },
                    enabled = newName.isNotBlank()
                ) {
                    Text("Aceptar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    validationErrors?.let { errs ->
        AlertDialog(
            onDismissRequest = { validationErrors = null },
            title = { Text("Errores de validación") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    errs.forEach { err ->
                        Text(text = "• $err", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { validationErrors = null }) {
                    Text("Entendido")
                }
            }
        )
    }

    if (showExitConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showExitConfirmDialog = false },
            title = { Text("Cambios sin guardar") },
            text = { Text("Tienes cambios pendientes en '${macro.name}'. ¿Qué deseas hacer?") },
            confirmButton = {
                Button(
                    onClick = {
                        if (saveMacro()) {
                            showExitConfirmDialog = false
                            onBack()
                        } else {
                            showExitConfirmDialog = false
                        }
                    }
                ) {
                    Text("Guardar y salir")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            showExitConfirmDialog = false
                            onBack()
                        }
                    ) {
                        Text("Descartar", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { showExitConfirmDialog = false }) {
                        Text("Seguir editando")
                    }
                }
            }
        )
    }
}

@Composable
private fun BlockListTree(
    blocks: List<MacroBlock>,
    macro: Macro,
    location: BlockLocation,
    depth: Int,
    activeSelection: EditorSelection,
    activeDrag: DragPayload?,
    hoveredZone: DropZoneKey?,
    isDropCompatible: (DragPayload, DropZoneKey) -> Boolean,
    onSelectSlot: (EditorSelection) -> Unit,
    onEditBlock: (String) -> Unit,
    onMoveBlockDelta: (BlockLocation, String, Int) -> Unit,
    onDeleteBlock: (String) -> Unit,
    onRegisterDropZone: (DropZoneKey, Rect) -> Unit,
    onUnregisterDropZone: (DropZoneKey) -> Unit,
    onStartDragBlock: (MacroBlock, Offset) -> Unit,
    onMoveDragBlock: (Offset) -> Unit,
    onEndDragBlock: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEachIndexed { index, block ->
            val accent = categoryAccentColor(block.category)
            val (title, subtitle) = MacroBlockTreeOps.summarizeBlock(block, macro)
            var dragOrigin by remember(block.id) { mutableStateOf(Offset.Zero) }
            val latestDragOrigin by rememberUpdatedState(dragOrigin)
            val latestBlock by rememberUpdatedState(block)
            val latestOnStartDrag by rememberUpdatedState(onStartDragBlock)
            val latestOnMoveDrag by rememberUpdatedState(onMoveDragBlock)
            val latestOnEndDrag by rememberUpdatedState(onEndDragBlock)

            val blockZone = DropZoneKey.StatementAt(location, index, block.id)
            DisposableEffect(blockZone) {
                onDispose { onUnregisterDropZone(blockZone) }
            }
            val isBlockDropCompatible = activeDrag?.let { isDropCompatible(it, blockZone) } ?: false
            val isBlockHovered = hoveredZone == blockZone

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isBlockHovered) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (isBlockHovered) 2.dp else 1.dp,
                    color = when {
                        isBlockHovered -> MaterialTheme.colorScheme.primary
                        isBlockDropCompatible -> Color(0xFF10B981).copy(alpha = 0.75f)
                        else -> accent.copy(alpha = 0.45f)
                    }
                ),
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .onGloballyPositioned { coords ->
                                onRegisterDropZone(blockZone, coords.boundsInRoot())
                            }
                            .clickable { onEditBlock(block.id) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(5.dp)
                                .fillMaxHeight()
                                .background(accent)
                        )

                        // Asa de arrastre (Drag & Drop)
                        Box(
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .onGloballyPositioned { coords ->
                                    dragOrigin = coords.positionInRoot()
                                }
                                .pointerInput(block.id) {
                                    var currentFinger = Offset.Zero
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            currentFinger = latestDragOrigin + offset
                                            latestOnStartDrag(latestBlock, currentFinger)
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            currentFinger += dragAmount
                                            latestOnMoveDrag(currentFinger)
                                        },
                                        onDragEnd = { latestOnEndDrag() },
                                        onDragCancel = { latestOnEndDrag() }
                                    )
                                }
                                .padding(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DragIndicator,
                                contentDescription = "Arrastrar bloque",
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 8.dp, horizontal = 6.dp)
                        ) {
                            Text(
                                text = title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = accent
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = { onMoveBlockDelta(location, block.id, -1) },
                            enabled = index > 0,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = "Subir",
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = { onMoveBlockDelta(location, block.id, 1) },
                            enabled = index < blocks.lastIndex,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Bajar",
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = { onDeleteBlock(block.id) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Eliminar",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // Ranuras internas para bloques contenedores (IF_ELSE, WHILE, REPEAT)
                    when (block) {
                        is MacroBlock.IfElse -> {
                            ConditionSlotRow(
                                blockId = block.id,
                                conditionSummary = MacroBlockTreeOps.summarizeCondition(
                                    block.condition,
                                    macro.referenceWidth,
                                    macro.referenceHeight
                                ),
                                isSelected = activeSelection == EditorSelection.ConditionSlot(block.id),
                                activeDrag = activeDrag,
                                hoveredZone = hoveredZone,
                                isDropCompatible = isDropCompatible,
                                onSelect = { onSelectSlot(EditorSelection.ConditionSlot(block.id)) },
                                onEdit = { onEditBlock(block.id) },
                                onRegisterDropZone = onRegisterDropZone,
                                onUnregisterDropZone = onUnregisterDropZone
                            )

                            NestedBranchSection(
                                branchTitle = "ENTONCES",
                                accentColor = accent,
                                childBlocks = block.thenBlocks,
                                macro = macro,
                                childLocation = BlockLocation(block.id, BranchSlot.THEN),
                                depth = depth + 1,
                                activeSelection = activeSelection,
                                activeDrag = activeDrag,
                                hoveredZone = hoveredZone,
                                isDropCompatible = isDropCompatible,
                                onSelectSlot = onSelectSlot,
                                onEditBlock = onEditBlock,
                                onMoveBlockDelta = onMoveBlockDelta,
                                onDeleteBlock = onDeleteBlock,
                                onRegisterDropZone = onRegisterDropZone,
                                onUnregisterDropZone = onUnregisterDropZone,
                                onStartDragBlock = onStartDragBlock,
                                onMoveDragBlock = onMoveDragBlock,
                                onEndDragBlock = onEndDragBlock
                            )

                            NestedBranchSection(
                                branchTitle = "SI NO (ELSE)",
                                accentColor = accent.copy(alpha = 0.75f),
                                childBlocks = block.elseBlocks,
                                macro = macro,
                                childLocation = BlockLocation(block.id, BranchSlot.ELSE),
                                depth = depth + 1,
                                activeSelection = activeSelection,
                                activeDrag = activeDrag,
                                hoveredZone = hoveredZone,
                                isDropCompatible = isDropCompatible,
                                onSelectSlot = onSelectSlot,
                                onEditBlock = onEditBlock,
                                onMoveBlockDelta = onMoveBlockDelta,
                                onDeleteBlock = onDeleteBlock,
                                onRegisterDropZone = onRegisterDropZone,
                                onUnregisterDropZone = onUnregisterDropZone,
                                onStartDragBlock = onStartDragBlock,
                                onMoveDragBlock = onMoveDragBlock,
                                onEndDragBlock = onEndDragBlock
                            )
                        }

                        is MacroBlock.While -> {
                            ConditionSlotRow(
                                blockId = block.id,
                                conditionSummary = MacroBlockTreeOps.summarizeCondition(
                                    block.condition,
                                    macro.referenceWidth,
                                    macro.referenceHeight
                                ),
                                isSelected = activeSelection == EditorSelection.ConditionSlot(block.id),
                                activeDrag = activeDrag,
                                hoveredZone = hoveredZone,
                                isDropCompatible = isDropCompatible,
                                onSelect = { onSelectSlot(EditorSelection.ConditionSlot(block.id)) },
                                onEdit = { onEditBlock(block.id) },
                                onRegisterDropZone = onRegisterDropZone,
                                onUnregisterDropZone = onUnregisterDropZone
                            )

                            NestedBranchSection(
                                branchTitle = "HACER (DO)",
                                accentColor = accent,
                                childBlocks = block.bodyBlocks,
                                macro = macro,
                                childLocation = BlockLocation(block.id, BranchSlot.BODY),
                                depth = depth + 1,
                                activeSelection = activeSelection,
                                activeDrag = activeDrag,
                                hoveredZone = hoveredZone,
                                isDropCompatible = isDropCompatible,
                                onSelectSlot = onSelectSlot,
                                onEditBlock = onEditBlock,
                                onMoveBlockDelta = onMoveBlockDelta,
                                onDeleteBlock = onDeleteBlock,
                                onRegisterDropZone = onRegisterDropZone,
                                onUnregisterDropZone = onUnregisterDropZone,
                                onStartDragBlock = onStartDragBlock,
                                onMoveDragBlock = onMoveDragBlock,
                                onEndDragBlock = onEndDragBlock
                            )
                        }

                        is MacroBlock.Repeat -> {
                            NestedBranchSection(
                                branchTitle = "REPETIR (DO)",
                                accentColor = accent,
                                childBlocks = block.bodyBlocks,
                                macro = macro,
                                childLocation = BlockLocation(block.id, BranchSlot.BODY),
                                depth = depth + 1,
                                activeSelection = activeSelection,
                                activeDrag = activeDrag,
                                hoveredZone = hoveredZone,
                                isDropCompatible = isDropCompatible,
                                onSelectSlot = onSelectSlot,
                                onEditBlock = onEditBlock,
                                onMoveBlockDelta = onMoveBlockDelta,
                                onDeleteBlock = onDeleteBlock,
                                onRegisterDropZone = onRegisterDropZone,
                                onUnregisterDropZone = onUnregisterDropZone,
                                onStartDragBlock = onStartDragBlock,
                                onMoveDragBlock = onMoveDragBlock,
                                onEndDragBlock = onEndDragBlock
                            )
                        }

                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun ConditionSlotRow(
    blockId: String,
    conditionSummary: String,
    isSelected: Boolean,
    activeDrag: DragPayload?,
    hoveredZone: DropZoneKey?,
    isDropCompatible: (DragPayload, DropZoneKey) -> Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onRegisterDropZone: (DropZoneKey, Rect) -> Unit,
    onUnregisterDropZone: (DropZoneKey) -> Unit
) {
    val zone = DropZoneKey.ConditionTarget(blockId)
    DisposableEffect(zone) {
        onDispose { onUnregisterDropZone(zone) }
    }

    val indigo = categoryAccentColor(BlockCategory.CONDICION)
    val compatible = activeDrag?.let { isDropCompatible(it, zone) } ?: false
    val hovered = hoveredZone == zone

    val bgColor = when {
        hovered -> indigo.copy(alpha = 0.25f)
        compatible -> indigo.copy(alpha = 0.14f)
        isSelected -> indigo.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }

    val borderColor = when {
        hovered || isSelected -> indigo
        compatible -> indigo.copy(alpha = 0.7f)
        else -> indigo.copy(alpha = 0.3f)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .onGloballyPositioned { coords -> onRegisterDropZone(zone, coords.boundsInRoot()) }
            .background(bgColor, RoundedCornerShape(8.dp))
            .border(if (hovered || isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(8.dp))
            .clickable { onSelect() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = "CONDICION:",
            color = indigo,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = conditionSummary,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = onEdit,
            modifier = Modifier.size(22.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = "Editar condición",
                tint = indigo,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun NestedBranchSection(
    branchTitle: String,
    accentColor: Color,
    childBlocks: List<MacroBlock>,
    macro: Macro,
    childLocation: BlockLocation,
    depth: Int,
    activeSelection: EditorSelection,
    activeDrag: DragPayload?,
    hoveredZone: DropZoneKey?,
    isDropCompatible: (DragPayload, DropZoneKey) -> Boolean,
    onSelectSlot: (EditorSelection) -> Unit,
    onEditBlock: (String) -> Unit,
    onMoveBlockDelta: (BlockLocation, String, Int) -> Unit,
    onDeleteBlock: (String) -> Unit,
    onRegisterDropZone: (DropZoneKey, Rect) -> Unit,
    onUnregisterDropZone: (DropZoneKey) -> Unit,
    onStartDragBlock: (MacroBlock, Offset) -> Unit,
    onMoveDragBlock: (Offset) -> Unit,
    onEndDragBlock: () -> Unit
) {
    val zone = DropZoneKey.StatementTarget(childLocation)
    DisposableEffect(zone) {
        onDispose { onUnregisterDropZone(zone) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 8.dp, bottom = 8.dp)
    ) {
        Text(
            text = branchTitle,
            color = accentColor,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            modifier = Modifier.padding(vertical = 4.dp)
        )

        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(accentColor.copy(alpha = 0.45f))
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (childBlocks.isNotEmpty()) {
                    BlockListTree(
                        blocks = childBlocks,
                        macro = macro,
                        location = childLocation,
                        depth = depth,
                        activeSelection = activeSelection,
                        activeDrag = activeDrag,
                        hoveredZone = hoveredZone,
                        isDropCompatible = isDropCompatible,
                        onSelectSlot = onSelectSlot,
                        onEditBlock = onEditBlock,
                        onMoveBlockDelta = onMoveBlockDelta,
                        onDeleteBlock = onDeleteBlock,
                        onRegisterDropZone = onRegisterDropZone,
                        onUnregisterDropZone = onUnregisterDropZone,
                        onStartDragBlock = onStartDragBlock,
                        onMoveDragBlock = onMoveDragBlock,
                        onEndDragBlock = onEndDragBlock
                    )
                }

                StatementInsertSlot(
                    label = "+ Añadir en $branchTitle",
                    isSelected = activeSelection == EditorSelection.StatementSlot(childLocation),
                    isDragCompatible = activeDrag?.let { isDropCompatible(it, zone) } ?: false,
                    isHovered = hoveredZone == zone,
                    onClick = { onSelectSlot(EditorSelection.StatementSlot(childLocation)) },
                    onBoundsChanged = { onRegisterDropZone(zone, it) }
                )
            }
        }
    }
}

@Composable
private fun StatementInsertSlot(
    label: String,
    isSelected: Boolean,
    isDragCompatible: Boolean,
    isHovered: Boolean,
    onClick: () -> Unit,
    onBoundsChanged: (Rect) -> Unit
) {
    val highlightColor = when {
        isHovered -> MaterialTheme.colorScheme.primary
        isDragCompatible -> Color(0xFF10B981)
        isSelected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    val bgColor = when {
        isHovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        isDragCompatible -> Color(0xFF10B981).copy(alpha = 0.14f)
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else -> Color.Transparent
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords -> onBoundsChanged(coords.boundsInRoot()) }
            .background(bgColor, RoundedCornerShape(8.dp))
            .border(
                width = if (isSelected || isHovered || isDragCompatible) 1.5.dp else 1.dp,
                color = highlightColor,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 10.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Add,
            contentDescription = null,
            tint = highlightColor,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (isSelected || isHovered) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected || isHovered || isDragCompatible) highlightColor else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorBottomPalette(
    selectedTab: BlockCategory,
    onTabSelected: (BlockCategory) -> Unit,
    activeSelection: EditorSelection,
    onTapTemplate: (PaletteBlockTemplate) -> Unit,
    onStartDragTemplate: (PaletteBlockTemplate, Offset) -> Unit,
    onMoveDragTemplate: (Offset) -> Unit,
    onEndDragTemplate: () -> Unit
) {
    val templates = remember(selectedTab) {
        PaletteBlockTemplate.entries.filter { it.category == selectedTab }
    }

    val selectionLabel = when (activeSelection) {
        is EditorSelection.ConditionSlot -> "Ranura activa: CONDICION (toca o arrastra bloques CONDICION)"
        is EditorSelection.StatementSlot -> {
            val loc = activeSelection.location
            val where = if (loc.parentId == null) "Secuencia principal" else "Rama ${loc.branch.name}"
            "Ranura activa: $where (toca o arrastra bloques)"
        }
    }

    Surface(
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Text(
                text = selectionLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )

            PrimaryTabRow(
                selectedTabIndex = BlockCategory.entries.indexOf(selectedTab),
                containerColor = Color.Transparent
            ) {
                BlockCategory.entries.forEach { category ->
                    val accent = categoryAccentColor(category)
                    Tab(
                        selected = selectedTab == category,
                        onClick = { onTabSelected(category) },
                        text = {
                            Text(
                                text = category.label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selectedTab == category) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                templates.forEach { template ->
                    val accent = categoryAccentColor(template.category)
                    val isCompatibleWithSelection = when (activeSelection) {
                        is EditorSelection.ConditionSlot -> template.category == BlockCategory.CONDICION
                        is EditorSelection.StatementSlot -> template.category != BlockCategory.CONDICION
                    }
                    var chipOrigin by remember(template) { mutableStateOf(Offset.Zero) }
                    val latestChipOrigin by rememberUpdatedState(chipOrigin)
                    val latestOnTap by rememberUpdatedState(onTapTemplate)
                    val latestOnStartDrag by rememberUpdatedState(onStartDragTemplate)
                    val latestOnMoveDrag by rememberUpdatedState(onMoveDragTemplate)
                    val latestOnEndDrag by rememberUpdatedState(onEndDragTemplate)

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Transparent,
                        border = BorderStroke(
                            1.dp,
                            accent.copy(alpha = if (isCompatibleWithSelection) 0.85f else 0.25f)
                        ),
                        modifier = Modifier
                            .onGloballyPositioned { coords -> chipOrigin = coords.positionInRoot() }
                            .pointerInput(template) {
                                detectTapGestures(
                                    onTap = { latestOnTap(template) }
                                )
                            }
                            .pointerInput(template) {
                                var currentFinger = Offset.Zero
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { offset ->
                                        currentFinger = latestChipOrigin + offset
                                        latestOnStartDrag(template, currentFinger)
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        currentFinger += dragAmount
                                        latestOnMoveDrag(currentFinger)
                                    },
                                    onDragEnd = { latestOnEndDrag() },
                                    onDragCancel = { latestOnEndDrag() }
                                )
                            }
                    ) {
                        Column(
                            horizontalAlignment = Alignment.Start,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = template.title,
                                color = accent.copy(alpha = if (isCompatibleWithSelection) 1f else 0.45f),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Text(
                                text = template.shortHint,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = if (isCompatibleWithSelection) 0.9f else 0.45f
                                ),
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
