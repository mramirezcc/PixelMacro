package com.example.pixelmacro.data.json

import com.example.pixelmacro.domain.model.ColorRef
import com.example.pixelmacro.domain.model.ConditionNode
import com.example.pixelmacro.domain.model.Macro
import com.example.pixelmacro.domain.model.MacroBlock
import com.example.pixelmacro.domain.model.MacroVariable
import com.example.pixelmacro.domain.model.PointRef
import com.example.pixelmacro.domain.validation.MacroValidator
import kotlinx.serialization.json.Json

/**
 * Serializador y validador JSON portable para guardar, exportar e importar macros.
 */
object MacroJsonCodec {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(macro: Macro): String = json.encodeToString(macro)

    fun decodeAndValidate(rawJson: String): Result<Macro> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("El JSON está vacío."))
        }

        val parsed = try {
            json.decodeFromString<Macro>(trimmed)
        } catch (e: Exception) {
            return Result.failure(
                IllegalArgumentException("JSON inválido: ${e.message ?: "error de sintaxis"}")
            )
        }

        val validation = MacroValidator.validate(parsed)
        if (!validation.isValid) {
            return Result.failure(
                IllegalArgumentException(validation.errors.joinToString("\n• ", prefix = "• "))
            )
        }

        return Result.success(parsed)
    }

    /**
     * Genera una macro de ejemplo lista para editar o probar.
     */
    fun createExampleMacro(referenceWidth: Int = 1080, referenceHeight: Int = 2400): Macro {
        return Macro(
            id = Macro.newId("macro"),
            name = "Auto Farm Idle #1",
            description = "Detecta botón blanco y desliza; si no, espera 2s y pulsa.",
            referenceWidth = referenceWidth,
            referenceHeight = referenceHeight,
            variables = listOf(
                MacroVariable.PointVar(name = "btn_confirmar", xNorm = 0.5, yNorm = 0.75),
                MacroVariable.ColorVar(name = "color_blanco", hex = "#FFFFFF"),
                MacroVariable.TimerVar(name = "t_espera")
            ),
            blocks = listOf(
                MacroBlock.IfElse(
                    condition = ConditionNode.PixelMatch(
                        point = PointRef.Variable("btn_confirmar"),
                        color = ColorRef.Variable("color_blanco"),
                        tolerancePercent = 10,
                        negate = false
                    ),
                    thenBlocks = listOf(
                        MacroBlock.Swipe(
                            start = PointRef.Literal(0.5, 0.7),
                            end = PointRef.Literal(0.5, 0.3),
                            durationMs = 300L
                        )
                    ),
                    elseBlocks = listOf(
                        MacroBlock.Wait(durationMs = 2000L),
                        MacroBlock.Tap(
                            point = PointRef.Variable("btn_confirmar"),
                            durationMs = 50L,
                            jitterRadius = 3
                        )
                    )
                )
            )
        )
    }
}
