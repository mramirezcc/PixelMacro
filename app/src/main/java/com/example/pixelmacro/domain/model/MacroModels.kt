@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.example.pixelmacro.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator
import java.util.UUID

/**
 * Categoría modular para aplicar colores y reglas de encaje (Type-Safe Snapping) en el editor.
 */
enum class BlockCategory(val label: String) {
    CONTROL("CONTROL"),
    CONDICION("CONDICION"),
    GESTO("GESTO"),
    VARIABLE("VARIABLE")
}

enum class VariableType(val label: String) {
    POINT("Punto (X, Y)"),
    COLOR("Color (#RRGGBB)"),
    INT("Entero"),
    TIMER("Temporizador (ms)")
}

enum class CompareOp(val symbol: String) {
    EQUALS("=="),
    NOT_EQUALS("!="),
    GREATER_THAN(">"),
    GREATER_OR_EQUAL(">="),
    LESS_THAN("<"),
    LESS_OR_EQUAL("<=")
}

/**
 * Macro completa portable entre resoluciones mediante coordenadas normalizadas [0.0, 1.0].
 */
@Serializable
data class Macro(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val id: String = newId("macro"),
    val name: String,
    val description: String = "",
    val referenceWidth: Int = 1080,
    val referenceHeight: Int = 2400,
    val maxIterations: Int = DEFAULT_MAX_ITERATIONS,
    val maxDurationMs: Long = 0L,
    val variables: List<MacroVariable> = emptyList(),
    val blocks: List<MacroBlock> = emptyList()
) {
    fun countAllBlocks(): Int = blocks.sumOf { it.countSelfAndChildren() }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val DEFAULT_MAX_ITERATIONS = 100_000

        fun newId(prefix: String = "id"): String =
            "${prefix}_${UUID.randomUUID().toString().substring(0, 8)}"
    }
}

/**
 * Variables reutilizables declaradas en la cabecera de la macro.
 */
@Serializable
@JsonClassDiscriminator("varType")
sealed interface MacroVariable {
    val name: String
    val variableType: VariableType

    @Serializable
    @SerialName("POINT")
    data class PointVar(
        override val name: String,
        val xNorm: Double = 0.5,
        val yNorm: Double = 0.5
    ) : MacroVariable {
        override val variableType: VariableType get() = VariableType.POINT
    }

    @Serializable
    @SerialName("COLOR")
    data class ColorVar(
        override val name: String,
        val hex: String = "#FFFFFF"
    ) : MacroVariable {
        override val variableType: VariableType get() = VariableType.COLOR
    }

    @Serializable
    @SerialName("INT")
    data class IntVar(
        override val name: String,
        val initialValue: Int = 0
    ) : MacroVariable {
        override val variableType: VariableType get() = VariableType.INT
    }

    @Serializable
    @SerialName("TIMER")
    data class TimerVar(
        override val name: String
    ) : MacroVariable {
        override val variableType: VariableType get() = VariableType.TIMER
    }
}

/**
 * Referencia a una coordenada normalizada (literal o vinculada a una variable POINT).
 */
@Serializable
@JsonClassDiscriminator("mode")
sealed interface PointRef {
    @Serializable
    @SerialName("LITERAL")
    data class Literal(
        val xNorm: Double = 0.5,
        val yNorm: Double = 0.5
    ) : PointRef

    @Serializable
    @SerialName("VAR")
    data class Variable(
        val varName: String
    ) : PointRef
}

/**
 * Referencia a un color objetivo (literal #RRGGBB o vinculada a una variable COLOR).
 */
@Serializable
@JsonClassDiscriminator("mode")
sealed interface ColorRef {
    @Serializable
    @SerialName("LITERAL")
    data class Literal(
        val hex: String = "#FFFFFF"
    ) : ColorRef

    @Serializable
    @SerialName("VAR")
    data class Variable(
        val varName: String
    ) : ColorRef
}

/**
 * Expresiones booleanas (categoría CONDICION). Solo pueden insertarse dentro de IF_ELSE, WHILE o operadores lógicos.
 */
@Serializable
@JsonClassDiscriminator("type")
sealed interface ConditionNode {
    val category: BlockCategory get() = BlockCategory.CONDICION

    @Serializable
    @SerialName("PIXEL_MATCH")
    data class PixelMatch(
        val point: PointRef = PointRef.Literal(),
        val color: ColorRef = ColorRef.Literal(),
        val tolerancePercent: Int = 10,
        val negate: Boolean = false
    ) : ConditionNode

    @Serializable
    @SerialName("TIMER_COMPARE")
    data class TimerCompare(
        val timerName: String = "",
        val operator: CompareOp = CompareOp.GREATER_THAN,
        val thresholdMs: Long = 1000L
    ) : ConditionNode

    @Serializable
    @SerialName("VAR_COMPARE")
    data class VarCompare(
        val varName: String = "",
        val operator: CompareOp = CompareOp.EQUALS,
        val value: Int = 0
    ) : ConditionNode

    @Serializable
    @SerialName("AND")
    data class And(
        val left: ConditionNode = PixelMatch(),
        val right: ConditionNode = PixelMatch()
    ) : ConditionNode

    @Serializable
    @SerialName("OR")
    data class Or(
        val left: ConditionNode = PixelMatch(),
        val right: ConditionNode = PixelMatch()
    ) : ConditionNode

    @Serializable
    @SerialName("NOT")
    data class Not(
        val operand: ConditionNode = PixelMatch()
    ) : ConditionNode
}

/**
 * Sentencias ejecutables dentro de la secuencia principal o ramas (CONTROL, GESTO, VARIABLE).
 */
@Serializable
@JsonClassDiscriminator("type")
sealed interface MacroBlock {
    val id: String
    val category: BlockCategory

    fun countSelfAndChildren(): Int = when (this) {
        is IfElse -> 1 + thenBlocks.sumOf { it.countSelfAndChildren() } + elseBlocks.sumOf { it.countSelfAndChildren() }
        is While -> 1 + bodyBlocks.sumOf { it.countSelfAndChildren() }
        is Repeat -> 1 + bodyBlocks.sumOf { it.countSelfAndChildren() }
        else -> 1
    }

    // --- CONTROL ---

    @Serializable
    @SerialName("IF_ELSE")
    data class IfElse(
        override val id: String = Macro.newId("blk"),
        val condition: ConditionNode = ConditionNode.PixelMatch(),
        val thenBlocks: List<MacroBlock> = emptyList(),
        val elseBlocks: List<MacroBlock> = emptyList()
    ) : MacroBlock {
        override val category: BlockCategory get() = BlockCategory.CONTROL
    }

    @Serializable
    @SerialName("WHILE")
    data class While(
        override val id: String = Macro.newId("blk"),
        val condition: ConditionNode = ConditionNode.PixelMatch(),
        val bodyBlocks: List<MacroBlock> = emptyList(),
        val tickDelayMs: Long = 50L
    ) : MacroBlock {
        override val category: BlockCategory get() = BlockCategory.CONTROL
    }

    @Serializable
    @SerialName("REPEAT")
    data class Repeat(
        override val id: String = Macro.newId("blk"),
        val count: Int = 3,
        val countVarName: String? = null,
        val bodyBlocks: List<MacroBlock> = emptyList()
    ) : MacroBlock {
        override val category: BlockCategory get() = BlockCategory.CONTROL
    }

    @Serializable
    @SerialName("WAIT")
    data class Wait(
        override val id: String = Macro.newId("blk"),
        val durationMs: Long = 500L,
        val randomVarianceMs: Long = 0L
    ) : MacroBlock {
        override val category: BlockCategory get() = BlockCategory.CONTROL
    }

    @Serializable
    @SerialName("BREAK")
    data class Break(
        override val id: String = Macro.newId("blk")
    ) : MacroBlock {
        override val category: BlockCategory get() = BlockCategory.CONTROL
    }

    @Serializable
    @SerialName("STOP")
    data class Stop(
        override val id: String = Macro.newId("blk")
    ) : MacroBlock {
        override val category: BlockCategory get() = BlockCategory.CONTROL
    }

    // --- GESTO ---

    @Serializable
    @SerialName("TAP")
    data class Tap(
        override val id: String = Macro.newId("blk"),
        val point: PointRef = PointRef.Literal(),
        val durationMs: Long = 50L,
        val jitterRadius: Int = 0
    ) : MacroBlock {
        override val category: BlockCategory get() = BlockCategory.GESTO
    }

    @Serializable
    @SerialName("LONG_PRESS")
    data class LongPress(
        override val id: String = Macro.newId("blk"),
        val point: PointRef = PointRef.Literal(),
        val durationMs: Long = 800L
    ) : MacroBlock {
        override val category: BlockCategory get() = BlockCategory.GESTO
    }

    @Serializable
    @SerialName("SWIPE")
    data class Swipe(
        override val id: String = Macro.newId("blk"),
        val start: PointRef = PointRef.Literal(0.5, 0.7),
        val end: PointRef = PointRef.Literal(0.5, 0.3),
        val durationMs: Long = 300L
    ) : MacroBlock {
        override val category: BlockCategory get() = BlockCategory.GESTO
    }

    // --- VARIABLE (Mutaciones en tiempo de ejecución) ---

    @Serializable
    @SerialName("VAR_SET")
    data class SetIntVar(
        override val id: String = Macro.newId("blk"),
        val varName: String = "",
        val value: Int = 0
    ) : MacroBlock {
        override val category: BlockCategory get() = BlockCategory.VARIABLE
    }

    @Serializable
    @SerialName("VAR_INC")
    data class IncrementIntVar(
        override val id: String = Macro.newId("blk"),
        val varName: String = "",
        val delta: Int = 1
    ) : MacroBlock {
        override val category: BlockCategory get() = BlockCategory.VARIABLE
    }

    @Serializable
    @SerialName("TIMER_START")
    data class StartTimer(
        override val id: String = Macro.newId("blk"),
        val timerName: String = ""
    ) : MacroBlock {
        override val category: BlockCategory get() = BlockCategory.VARIABLE
    }

    @Serializable
    @SerialName("TIMER_RESET")
    data class ResetTimer(
        override val id: String = Macro.newId("blk"),
        val timerName: String = ""
    ) : MacroBlock {
        override val category: BlockCategory get() = BlockCategory.VARIABLE
    }
}
