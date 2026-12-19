package com.example.pixelmacro

import com.example.pixelmacro.data.json.MacroJsonCodec
import com.example.pixelmacro.domain.model.ColorRef
import com.example.pixelmacro.domain.model.ConditionNode
import com.example.pixelmacro.domain.model.Macro
import com.example.pixelmacro.domain.model.MacroBlock
import com.example.pixelmacro.domain.model.MacroVariable
import com.example.pixelmacro.domain.model.PointRef
import com.example.pixelmacro.domain.validation.MacroValidator
import com.example.pixelmacro.ui.editor.BlockLocation
import com.example.pixelmacro.ui.editor.BranchSlot
import com.example.pixelmacro.ui.editor.MacroBlockTreeOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MacroDomainTest {

    @Test
    fun exampleMacro_roundTripsAndValidatesCleanly() {
        val original = MacroJsonCodec.createExampleMacro(1080, 2400)
        val json = MacroJsonCodec.encode(original)

        assertTrue(json.contains("\"schemaVersion\": 1"))
        assertTrue(json.contains("\"type\": \"IF_ELSE\""))
        assertTrue(json.contains("\"varType\": \"POINT\""))

        val decoded = MacroJsonCodec.decodeAndValidate(json)
        assertTrue(decoded.isSuccess)
        assertEquals(original, decoded.getOrThrow())
    }

    @Test
    fun validator_rejectsMissingVariableAndUnsafeWhileDelay() {
        val invalid = Macro(
            name = "Invalida",
            variables = listOf(MacroVariable.ColorVar(name = "c1", hex = "#AABBCC")),
            blocks = listOf(
                MacroBlock.While(
                    tickDelayMs = 10L,
                    condition = ConditionNode.PixelMatch(
                        point = PointRef.Variable("no_existe"),
                        color = ColorRef.Variable("c1"),
                        tolerancePercent = 120
                    )
                )
            )
        )

        val result = MacroValidator.validate(invalid)
        assertFalse(result.isValid)
        assertTrue(result.errors.any { it.contains("tickDelayMs") })
        assertTrue(result.errors.any { it.contains("no_existe") })
        assertTrue(result.errors.any { it.contains("tolerancePercent") })
    }

    @Test
    fun treeOps_insertMoveAndPreventSelfContainment() {
        val ifBlock = MacroBlock.IfElse(id = "if_1")
        val tapBlock = MacroBlock.Tap(id = "tap_1", point = PointRef.Literal(0.5, 0.5))

        var tree = MacroBlockTreeOps.insertBlockAt(emptyList(), BlockLocation(), ifBlock)
        tree = MacroBlockTreeOps.insertBlockAt(tree, BlockLocation("if_1", BranchSlot.THEN), tapBlock)

        val updatedIf = tree.first() as MacroBlock.IfElse
        assertEquals(1, updatedIf.thenBlocks.size)
        assertEquals("tap_1", updatedIf.thenBlocks.first().id)

        // No debe permitir mover el IF dentro de su propia rama THEN
        val blockedMove = MacroBlockTreeOps.moveBlockToLocation(
            tree,
            "if_1",
            BlockLocation("if_1", BranchSlot.THEN)
        )
        assertEquals(tree, blockedMove)

        // Sí permite mover tap_1 desde THEN hacia ELSE
        val movedToElse = MacroBlockTreeOps.moveBlockToLocation(
            tree,
            "tap_1",
            BlockLocation("if_1", BranchSlot.ELSE)
        )
        val afterElse = movedToElse.first() as MacroBlock.IfElse
        assertEquals(0, afterElse.thenBlocks.size)
        assertEquals(1, afterElse.elseBlocks.size)
        assertEquals("tap_1", afterElse.elseBlocks.first().id)

        // Reordenar en raíz usando targetIndex
        val wait1 = MacroBlock.Wait(id = "w1")
        val wait2 = MacroBlock.Wait(id = "w2")
        val wait3 = MacroBlock.Wait(id = "w3")
        val rootList = listOf(wait1, wait2, wait3)
        val movedDown = MacroBlockTreeOps.moveBlockToLocation(rootList, "w1", BlockLocation(), targetIndex = 2)
        assertEquals(listOf("w2", "w3", "w1"), movedDown.map { it.id })
        val movedUp = MacroBlockTreeOps.moveBlockToLocation(movedDown, "w1", BlockLocation(), targetIndex = 0)
        assertEquals(listOf("w1", "w2", "w3"), movedUp.map { it.id })
    }
}
