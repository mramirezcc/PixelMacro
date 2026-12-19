package com.example.pixelmacro.ui.editor

import com.example.pixelmacro.domain.model.BlockCategory
import com.example.pixelmacro.domain.model.ColorRef
import com.example.pixelmacro.domain.model.ConditionNode
import com.example.pixelmacro.domain.model.Macro
import com.example.pixelmacro.domain.model.MacroBlock
import com.example.pixelmacro.domain.model.MacroVariable
import com.example.pixelmacro.domain.model.PointRef
import kotlin.math.roundToInt

enum class BranchSlot {
    ROOT,
    THEN,
    ELSE,
    BODY
}

/**
 * Identifica un contenedor de sentencias dentro del árbol de bloques de una macro.
 */
data class BlockLocation(
    val parentId: String? = null,
    val branch: BranchSlot = BranchSlot.ROOT
)

/**
 * Ranura actualmente seleccionada en el editor para inserción Tap-to-Insert y Type-Safe Snapping.
 */
sealed interface EditorSelection {
    data class StatementSlot(val location: BlockLocation = BlockLocation()) : EditorSelection
    data class ConditionSlot(val blockId: String) : EditorSelection
}

/**
 * Plantillas disponibles en el carril inferior del editor modular.
 */
enum class PaletteBlockTemplate(
    val category: BlockCategory,
    val title: String,
    val shortHint: String
) {
    // CONTROL
    IF_ELSE(BlockCategory.CONTROL, "IF / ELSE", "Bifurcación condicional"),
    WHILE(BlockCategory.CONTROL, "WHILE", "Bucle condicional"),
    REPEAT(BlockCategory.CONTROL, "REPEAT", "Repetir N veces"),
    WAIT(BlockCategory.CONTROL, "WAIT", "Esperar ms"),
    BREAK(BlockCategory.CONTROL, "BREAK", "Salir del bucle"),
    STOP(BlockCategory.CONTROL, "STOP", "Detener macro"),

    // CONDICION
    PIXEL_MATCH(BlockCategory.CONDICION, "PIXEL ==", "Comparar color píxel"),
    TIMER_COMPARE(BlockCategory.CONDICION, "TIMER", "Comparar cronómetro"),
    VAR_COMPARE(BlockCategory.CONDICION, "VAR", "Comparar entero"),
    AND(BlockCategory.CONDICION, "AND", "Ambas condiciones"),
    OR(BlockCategory.CONDICION, "OR", "Cualquiera de dos"),
    NOT(BlockCategory.CONDICION, "NOT", "Negar condición"),

    // GESTO
    TAP(BlockCategory.GESTO, "TAP", "Toque en pantalla"),
    LONG_PRESS(BlockCategory.GESTO, "LONG PRESS", "Mantener pulsado"),
    SWIPE(BlockCategory.GESTO, "SWIPE", "Deslizar entre puntos"),

    // VARIABLE
    VAR_SET(BlockCategory.VARIABLE, "SET VAR", "Asignar entero"),
    VAR_INC(BlockCategory.VARIABLE, "INC VAR", "Sumar/restar entero"),
    TIMER_START(BlockCategory.VARIABLE, "START TIMER", "Iniciar cronómetro"),
    TIMER_RESET(BlockCategory.VARIABLE, "RESET TIMER", "Reiniciar cronómetro");

    fun createStatementBlock(variables: List<MacroVariable>): MacroBlock? {
        val firstPoint = variables.filterIsInstance<MacroVariable.PointVar>().firstOrNull()
        val firstColor = variables.filterIsInstance<MacroVariable.ColorVar>().firstOrNull()
        val firstInt = variables.filterIsInstance<MacroVariable.IntVar>().firstOrNull()
        val firstTimer = variables.filterIsInstance<MacroVariable.TimerVar>().firstOrNull()

        val defaultPoint: PointRef = if (firstPoint != null) PointRef.Variable(firstPoint.name) else PointRef.Literal(0.5, 0.5)
        val defaultColor: ColorRef = if (firstColor != null) ColorRef.Variable(firstColor.name) else ColorRef.Literal("#FFFFFF")

        return when (this) {
            IF_ELSE -> MacroBlock.IfElse(
                condition = ConditionNode.PixelMatch(point = defaultPoint, color = defaultColor)
            )
            WHILE -> MacroBlock.While(
                condition = ConditionNode.PixelMatch(point = defaultPoint, color = defaultColor),
                tickDelayMs = 50L
            )
            REPEAT -> MacroBlock.Repeat(count = 3)
            WAIT -> MacroBlock.Wait(durationMs = 500L)
            BREAK -> MacroBlock.Break()
            STOP -> MacroBlock.Stop()
            TAP -> MacroBlock.Tap(point = defaultPoint)
            LONG_PRESS -> MacroBlock.LongPress(point = defaultPoint)
            SWIPE -> MacroBlock.Swipe(
                start = defaultPoint,
                end = PointRef.Literal(0.5, 0.3),
                durationMs = 300L
            )
            VAR_SET -> MacroBlock.SetIntVar(varName = firstInt?.name.orEmpty(), value = 0)
            VAR_INC -> MacroBlock.IncrementIntVar(varName = firstInt?.name.orEmpty(), delta = 1)
            TIMER_START -> MacroBlock.StartTimer(timerName = firstTimer?.name.orEmpty())
            TIMER_RESET -> MacroBlock.ResetTimer(timerName = firstTimer?.name.orEmpty())
            PIXEL_MATCH, TIMER_COMPARE, VAR_COMPARE, AND, OR, NOT -> null
        }
    }

    fun createConditionNode(
        existing: ConditionNode?,
        variables: List<MacroVariable>
    ): ConditionNode? {
        val firstPoint = variables.filterIsInstance<MacroVariable.PointVar>().firstOrNull()
        val firstColor = variables.filterIsInstance<MacroVariable.ColorVar>().firstOrNull()
        val firstInt = variables.filterIsInstance<MacroVariable.IntVar>().firstOrNull()
        val firstTimer = variables.filterIsInstance<MacroVariable.TimerVar>().firstOrNull()

        val defaultPoint: PointRef = if (firstPoint != null) PointRef.Variable(firstPoint.name) else PointRef.Literal(0.5, 0.5)
        val defaultColor: ColorRef = if (firstColor != null) ColorRef.Variable(firstColor.name) else ColorRef.Literal("#FFFFFF")
        val base = existing ?: ConditionNode.PixelMatch(point = defaultPoint, color = defaultColor)

        return when (this) {
            PIXEL_MATCH -> ConditionNode.PixelMatch(point = defaultPoint, color = defaultColor)
            TIMER_COMPARE -> ConditionNode.TimerCompare(timerName = firstTimer?.name.orEmpty())
            VAR_COMPARE -> ConditionNode.VarCompare(varName = firstInt?.name.orEmpty())
            AND -> ConditionNode.And(left = base, right = ConditionNode.PixelMatch(point = defaultPoint, color = defaultColor))
            OR -> ConditionNode.Or(left = base, right = ConditionNode.PixelMatch(point = defaultPoint, color = defaultColor))
            NOT -> ConditionNode.Not(operand = base)
            else -> null
        }
    }
}

/**
 * Operaciones puras e inmutables sobre el árbol de bloques del editor.
 */
object MacroBlockTreeOps {

    fun insertBlockAt(
        blocks: List<MacroBlock>,
        location: BlockLocation,
        newBlock: MacroBlock,
        index: Int? = null
    ): List<MacroBlock> {
        if (location.parentId == null) {
            val mutable = blocks.toMutableList()
            val pos = (index ?: mutable.size).coerceIn(0, mutable.size)
            mutable.add(pos, newBlock)
            return mutable
        }

        return blocks.map { block ->
            if (block.id == location.parentId) {
                when (block) {
                    is MacroBlock.IfElse -> when (location.branch) {
                        BranchSlot.THEN -> {
                            val list = block.thenBlocks.toMutableList()
                            val pos = (index ?: list.size).coerceIn(0, list.size)
                            list.add(pos, newBlock)
                            block.copy(thenBlocks = list)
                        }
                        BranchSlot.ELSE -> {
                            val list = block.elseBlocks.toMutableList()
                            val pos = (index ?: list.size).coerceIn(0, list.size)
                            list.add(pos, newBlock)
                            block.copy(elseBlocks = list)
                        }
                        else -> block
                    }
                    is MacroBlock.While -> if (location.branch == BranchSlot.BODY) {
                        val list = block.bodyBlocks.toMutableList()
                        val pos = (index ?: list.size).coerceIn(0, list.size)
                        list.add(pos, newBlock)
                        block.copy(bodyBlocks = list)
                    } else block
                    is MacroBlock.Repeat -> if (location.branch == BranchSlot.BODY) {
                        val list = block.bodyBlocks.toMutableList()
                        val pos = (index ?: list.size).coerceIn(0, list.size)
                        list.add(pos, newBlock)
                        block.copy(bodyBlocks = list)
                    } else block
                    else -> block
                }
            } else {
                recurseChildren(block) { children, branch ->
                    if (branch == BranchSlot.THEN || branch == BranchSlot.ELSE || branch == BranchSlot.BODY) {
                        insertBlockAt(children, location, newBlock, index)
                    } else {
                        children
                    }
                }
            }
        }
    }

    fun removeBlockById(
        blocks: List<MacroBlock>,
        blockId: String
    ): Pair<List<MacroBlock>, MacroBlock?> {
        var removed: MacroBlock? = null
        val updated = buildList {
            for (block in blocks) {
                if (block.id == blockId) {
                    removed = block
                } else {
                    val newBlock = when (block) {
                        is MacroBlock.IfElse -> {
                            val (t, r1) = removeBlockById(block.thenBlocks, blockId)
                            if (r1 != null) removed = r1
                            val (e, r2) = removeBlockById(block.elseBlocks, blockId)
                            if (r2 != null) removed = r2
                            block.copy(thenBlocks = t, elseBlocks = e)
                        }
                        is MacroBlock.While -> {
                            val (b, r) = removeBlockById(block.bodyBlocks, blockId)
                            if (r != null) removed = r
                            block.copy(bodyBlocks = b)
                        }
                        is MacroBlock.Repeat -> {
                            val (b, r) = removeBlockById(block.bodyBlocks, blockId)
                            if (r != null) removed = r
                            block.copy(bodyBlocks = b)
                        }
                        else -> block
                    }
                    add(newBlock)
                }
            }
        }
        return Pair(updated, removed)
    }

    fun updateBlockById(
        blocks: List<MacroBlock>,
        blockId: String,
        transform: (MacroBlock) -> MacroBlock
    ): List<MacroBlock> {
        return blocks.map { block ->
            if (block.id == blockId) {
                transform(block)
            } else {
                recurseChildren(block) { children, _ ->
                    updateBlockById(children, blockId, transform)
                }
            }
        }
    }

    fun moveBlockInParent(
        blocks: List<MacroBlock>,
        location: BlockLocation,
        blockId: String,
        delta: Int
    ): List<MacroBlock> {
        if (location.parentId == null) {
            return shiftInList(blocks, blockId, delta)
        }
        return blocks.map { block ->
            if (block.id == location.parentId) {
                when (block) {
                    is MacroBlock.IfElse -> when (location.branch) {
                        BranchSlot.THEN -> block.copy(thenBlocks = shiftInList(block.thenBlocks, blockId, delta))
                        BranchSlot.ELSE -> block.copy(elseBlocks = shiftInList(block.elseBlocks, blockId, delta))
                        else -> block
                    }
                    is MacroBlock.While -> if (location.branch == BranchSlot.BODY) {
                        block.copy(bodyBlocks = shiftInList(block.bodyBlocks, blockId, delta))
                    } else block
                    is MacroBlock.Repeat -> if (location.branch == BranchSlot.BODY) {
                        block.copy(bodyBlocks = shiftInList(block.bodyBlocks, blockId, delta))
                    } else block
                    else -> block
                }
            } else {
                recurseChildren(block) { children, _ ->
                    moveBlockInParent(children, location, blockId, delta)
                }
            }
        }
    }

    fun moveBlockToLocation(
        blocks: List<MacroBlock>,
        blockId: String,
        target: BlockLocation,
        targetIndex: Int? = null
    ): List<MacroBlock> {
        if (target.parentId == blockId || isDescendant(blocks, blockId, target.parentId)) {
            return blocks
        }

        val (withoutBlock, extracted) = removeBlockById(blocks, blockId)
        if (extracted == null) return blocks

        return insertBlockAt(withoutBlock, target, extracted, targetIndex)
    }

    fun setConditionOnBlock(
        blocks: List<MacroBlock>,
        blockId: String,
        condition: ConditionNode
    ): List<MacroBlock> {
        return updateBlockById(blocks, blockId) { block ->
            when (block) {
                is MacroBlock.IfElse -> block.copy(condition = condition)
                is MacroBlock.While -> block.copy(condition = condition)
                else -> block
            }
        }
    }

    fun findBlockById(blocks: List<MacroBlock>, blockId: String): MacroBlock? {
        for (block in blocks) {
            if (block.id == blockId) return block
            val nested = when (block) {
                is MacroBlock.IfElse -> findBlockById(block.thenBlocks, blockId)
                    ?: findBlockById(block.elseBlocks, blockId)
                is MacroBlock.While -> findBlockById(block.bodyBlocks, blockId)
                is MacroBlock.Repeat -> findBlockById(block.bodyBlocks, blockId)
                else -> null
            }
            if (nested != null) return nested
        }
        return null
    }

    fun isDescendant(
        blocks: List<MacroBlock>,
        ancestorId: String,
        candidateId: String?
    ): Boolean {
        if (candidateId == null) return false
        val ancestor = findBlockById(blocks, ancestorId) ?: return false
        return when (ancestor) {
            is MacroBlock.IfElse -> findBlockById(ancestor.thenBlocks, candidateId) != null ||
                findBlockById(ancestor.elseBlocks, candidateId) != null
            is MacroBlock.While -> findBlockById(ancestor.bodyBlocks, candidateId) != null
            is MacroBlock.Repeat -> findBlockById(ancestor.bodyBlocks, candidateId) != null
            else -> false
        }
    }

    private fun shiftInList(list: List<MacroBlock>, blockId: String, delta: Int): List<MacroBlock> {
        val index = list.indexOfFirst { it.id == blockId }
        if (index < 0) return list
        val targetIndex = (index + delta).coerceIn(0, list.lastIndex)
        if (targetIndex == index) return list
        val mutable = list.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(targetIndex, item)
        return mutable
    }

    private inline fun recurseChildren(
        block: MacroBlock,
        transform: (List<MacroBlock>, BranchSlot) -> List<MacroBlock>
    ): MacroBlock = when (block) {
        is MacroBlock.IfElse -> block.copy(
            thenBlocks = transform(block.thenBlocks, BranchSlot.THEN),
            elseBlocks = transform(block.elseBlocks, BranchSlot.ELSE)
        )
        is MacroBlock.While -> block.copy(bodyBlocks = transform(block.bodyBlocks, BranchSlot.BODY))
        is MacroBlock.Repeat -> block.copy(bodyBlocks = transform(block.bodyBlocks, BranchSlot.BODY))
        else -> block
    }

    fun summarizePoint(ref: PointRef, refW: Int, refH: Int): String = when (ref) {
        is PointRef.Literal -> "(${(ref.xNorm * refW).roundToInt()}, ${(ref.yNorm * refH).roundToInt()})"
        is PointRef.Variable -> ref.varName.ifBlank { "<sin punto>" }
    }

    fun summarizeColor(ref: ColorRef): String = when (ref) {
        is ColorRef.Literal -> ref.hex
        is ColorRef.Variable -> ref.varName.ifBlank { "<sin color>" }
    }

    fun summarizeCondition(node: ConditionNode, refW: Int = 1080, refH: Int = 2400): String = when (node) {
        is ConditionNode.PixelMatch -> {
            val op = if (node.negate) "!=" else "=="
            "PIXEL ${summarizePoint(node.point, refW, refH)} $op ${summarizeColor(node.color)} (±${node.tolerancePercent}%)"
        }
        is ConditionNode.TimerCompare -> {
            val t = node.timerName.ifBlank { "<timer>" }
            "TIMER($t) ${node.operator.symbol} ${node.thresholdMs}ms"
        }
        is ConditionNode.VarCompare -> {
            val v = node.varName.ifBlank { "<var>" }
            "VAR($v) ${node.operator.symbol} ${node.value}"
        }
        is ConditionNode.And -> "(${summarizeCondition(node.left, refW, refH)} AND ${summarizeCondition(node.right, refW, refH)})"
        is ConditionNode.Or -> "(${summarizeCondition(node.left, refW, refH)} OR ${summarizeCondition(node.right, refW, refH)})"
        is ConditionNode.Not -> "NOT (${summarizeCondition(node.operand, refW, refH)})"
    }

    fun summarizeBlock(block: MacroBlock, macro: Macro): Pair<String, String> {
        val w = macro.referenceWidth
        val h = macro.referenceHeight
        return when (block) {
            is MacroBlock.IfElse -> "IF / ELSE" to summarizeCondition(block.condition, w, h)
            is MacroBlock.While -> "WHILE (${block.tickDelayMs}ms)" to summarizeCondition(block.condition, w, h)
            is MacroBlock.Repeat -> {
                val target = block.countVarName?.let { "var $it" } ?: "${block.count} veces"
                "REPEAT" to target
            }
            is MacroBlock.Wait -> {
                val extra = if (block.randomVarianceMs > 0) " ±${block.randomVarianceMs}ms" else ""
                "WAIT" to "${block.durationMs}ms$extra"
            }
            is MacroBlock.Break -> "BREAK" to "Salir del bucle actual"
            is MacroBlock.Stop -> "STOP" to "Detener macro"
            is MacroBlock.Tap -> {
                val jitter = if (block.jitterRadius > 0) " • jitter ${block.jitterRadius}px" else ""
                "TAP" to "${summarizePoint(block.point, w, h)} • ${block.durationMs}ms$jitter"
            }
            is MacroBlock.LongPress -> "LONG PRESS" to "${summarizePoint(block.point, w, h)} • ${block.durationMs}ms"
            is MacroBlock.Swipe -> "SWIPE" to "${summarizePoint(block.start, w, h)} → ${summarizePoint(block.end, w, h)} • ${block.durationMs}ms"
            is MacroBlock.SetIntVar -> "SET VAR" to "${block.varName.ifBlank { "<var>" }} = ${block.value}"
            is MacroBlock.IncrementIntVar -> {
                val sign = if (block.delta >= 0) "+${block.delta}" else "${block.delta}"
                "INC VAR" to "${block.varName.ifBlank { "<var>" }} $sign"
            }
            is MacroBlock.StartTimer -> "START TIMER" to block.timerName.ifBlank { "<timer>" }
            is MacroBlock.ResetTimer -> "RESET TIMER" to block.timerName.ifBlank { "<timer>" }
        }
    }
}
