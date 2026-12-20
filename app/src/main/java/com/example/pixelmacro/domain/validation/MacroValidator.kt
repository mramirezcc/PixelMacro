package com.example.pixelmacro.domain.validation

import com.example.pixelmacro.domain.model.ColorRef
import com.example.pixelmacro.domain.model.ConditionNode
import com.example.pixelmacro.domain.model.Macro
import com.example.pixelmacro.domain.model.MacroBlock
import com.example.pixelmacro.domain.model.MacroVariable
import com.example.pixelmacro.domain.model.PointRef
import com.example.pixelmacro.domain.model.VariableType

data class ValidationResult(
    val errors: List<String>
) {
    val isValid: Boolean get() = errors.isEmpty()
}

/**
 * Valida reglas de esquema, rangos numéricos y consistencia de referencias de variables en una Macro.
 */
object MacroValidator {

    private val HEX_COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")

    fun validate(macro: Macro): ValidationResult {
        val errors = mutableListOf<String>()

        if (macro.schemaVersion !in 1..Macro.CURRENT_SCHEMA_VERSION) {
            errors += "Versión de archivo (${macro.schemaVersion}) no compatible con esta app."
        }
        if (macro.id.isBlank()) {
            errors += "La macro no tiene un identificador válido."
        }
        if (macro.name.isBlank()) {
            errors += "El nombre de la macro no puede estar vacío."
        }
        if (macro.referenceWidth <= 0 || macro.referenceHeight <= 0) {
            errors += "La resolución de referencia (${macro.referenceWidth}x${macro.referenceHeight}) debe ser positiva."
        }
        if (macro.maxIterations < 0) {
            errors += "El límite de iteraciones (${macro.maxIterations}) no puede ser negativo."
        }
        if (macro.maxDurationMs < 0L) {
            errors += "El tiempo límite (${macro.maxDurationMs}) no puede ser negativo."
        }

        val varMap = mutableMapOf<String, MacroVariable>()
        macro.variables.forEachIndexed { index, variable ->
            if (variable.name.isBlank()) {
                errors += "La variable #${index + 1} tiene nombre vacío."
            } else if (varMap.containsKey(variable.name)) {
                errors += "Nombre de variable duplicado: '${variable.name}'."
            } else {
                varMap[variable.name] = variable
            }

            when (variable) {
                is MacroVariable.PointVar -> {
                    if (variable.xNorm !in 0.0..1.0 || variable.yNorm !in 0.0..1.0) {
                        errors += "Variable POINT '${variable.name}': coordenadas fuera de rango [0.0, 1.0]."
                    }
                }
                is MacroVariable.ColorVar -> {
                    if (!HEX_COLOR_REGEX.matches(variable.hex)) {
                        errors += "Variable COLOR '${variable.name}': formato HEX inválido ('${variable.hex}')."
                    }
                }
                is MacroVariable.IntVar, is MacroVariable.TimerVar -> Unit
            }
        }

        validateBlockList(macro.blocks, varMap, errors, path = "raíz")

        return ValidationResult(errors)
    }

    private fun validateBlockList(
        blocks: List<MacroBlock>,
        varMap: Map<String, MacroVariable>,
        errors: MutableList<String>,
        path: String
    ) {
        blocks.forEachIndexed { index, block ->
            val label = "bloque '${block.id}' (#${index + 1} en $path)"
            if (block.id.isBlank()) {
                errors += "El bloque #${index + 1} en $path tiene id vacío."
            }

            when (block) {
                is MacroBlock.IfElse -> {
                    validateCondition(block.condition, varMap, errors, label)
                    validateBlockList(block.thenBlocks, varMap, errors, "${block.id}.THEN")
                    validateBlockList(block.elseBlocks, varMap, errors, "${block.id}.ELSE")
                }
                is MacroBlock.While -> {
                    if (block.tickDelayMs < 30L) {
                        errors += "$label (WHILE): la pausa entre ciclos debe ser al menos 30 ms."
                    }
                    validateCondition(block.condition, varMap, errors, label)
                    validateBlockList(block.bodyBlocks, varMap, errors, "${block.id}.DO")
                }
                is MacroBlock.Repeat -> {
                    if (block.countVarName != null) {
                        validateVarReference(block.countVarName, VariableType.INT, varMap, errors, label)
                    } else if (block.count < 1) {
                        errors += "$label (REPEAT): el número de repeticiones debe ser al menos 1."
                    }
                    validateBlockList(block.bodyBlocks, varMap, errors, "${block.id}.DO")
                }
                is MacroBlock.Wait -> {
                    if (block.durationMs < 1L) {
                        errors += "$label (WAIT): la duración debe ser al menos 1 ms."
                    }
                    if (block.randomVarianceMs < 0L) {
                        errors += "$label (WAIT): la variación aleatoria no puede ser negativa."
                    }
                }
                is MacroBlock.Break, is MacroBlock.Stop -> Unit
                is MacroBlock.Tap -> {
                    validatePointRef(block.point, varMap, errors, "$label (TAP)")
                    if (block.durationMs < 1L) {
                        errors += "$label (TAP): la duración debe ser al menos 1 ms."
                    }
                    if (block.jitterRadius < 0) {
                        errors += "$label (TAP): la variación aleatoria no puede ser negativa."
                    }
                }
                is MacroBlock.LongPress -> {
                    validatePointRef(block.point, varMap, errors, "$label (LONG_PRESS)")
                    if (block.durationMs < 1L) {
                        errors += "$label (LONG_PRESS): la duración debe ser al menos 1 ms."
                    }
                }
                is MacroBlock.Swipe -> {
                    validatePointRef(block.start, varMap, errors, "$label (SWIPE inicio)")
                    validatePointRef(block.end, varMap, errors, "$label (SWIPE fin)")
                    if (block.durationMs < 1L) {
                        errors += "$label (SWIPE): la duración debe ser al menos 1 ms."
                    }
                }
                is MacroBlock.SetIntVar -> {
                    validateVarReference(block.varName, VariableType.INT, varMap, errors, "$label (VAR_SET)")
                }
                is MacroBlock.IncrementIntVar -> {
                    validateVarReference(block.varName, VariableType.INT, varMap, errors, "$label (VAR_INC)")
                }
                is MacroBlock.StartTimer -> {
                    validateVarReference(block.timerName, VariableType.TIMER, varMap, errors, "$label (TIMER_START)")
                }
                is MacroBlock.ResetTimer -> {
                    validateVarReference(block.timerName, VariableType.TIMER, varMap, errors, "$label (TIMER_RESET)")
                }
            }
        }
    }

    private fun validateCondition(
        condition: ConditionNode,
        varMap: Map<String, MacroVariable>,
        errors: MutableList<String>,
        ownerLabel: String
    ) {
        when (condition) {
            is ConditionNode.PixelMatch -> {
                validatePointRef(condition.point, varMap, errors, "$ownerLabel -> Color en píxel")
                validateColorRef(condition.color, varMap, errors, "$ownerLabel -> Color en píxel")
                if (condition.tolerancePercent !in 0..100) {
                    errors += "$ownerLabel -> Color en píxel: la tolerancia (${condition.tolerancePercent}%) debe estar entre 0 y 100."
                }
            }
            is ConditionNode.TimerCompare -> {
                validateVarReference(condition.timerName, VariableType.TIMER, varMap, errors, "$ownerLabel -> Temporizador")
                if (condition.thresholdMs < 0L) {
                    errors += "$ownerLabel -> Temporizador: el tiempo umbral no puede ser negativo."
                }
            }
            is ConditionNode.VarCompare -> {
                validateVarReference(condition.varName, VariableType.INT, varMap, errors, "$ownerLabel -> VAR_COMPARE")
            }
            is ConditionNode.And -> {
                validateCondition(condition.left, varMap, errors, "$ownerLabel (AND izq.)")
                validateCondition(condition.right, varMap, errors, "$ownerLabel (AND der.)")
            }
            is ConditionNode.Or -> {
                validateCondition(condition.left, varMap, errors, "$ownerLabel (OR izq.)")
                validateCondition(condition.right, varMap, errors, "$ownerLabel (OR der.)")
            }
            is ConditionNode.Not -> {
                validateCondition(condition.operand, varMap, errors, "$ownerLabel (NOT)")
            }
        }
    }

    private fun validatePointRef(
        ref: PointRef,
        varMap: Map<String, MacroVariable>,
        errors: MutableList<String>,
        ownerLabel: String
    ) {
        when (ref) {
            is PointRef.Literal -> {
                if (ref.xNorm !in 0.0..1.0 || ref.yNorm !in 0.0..1.0) {
                    errors += "$ownerLabel: coordenadas normalizadas (${ref.xNorm}, ${ref.yNorm}) fuera de rango [0.0, 1.0]."
                }
            }
            is PointRef.Variable -> {
                validateVarReference(ref.varName, VariableType.POINT, varMap, errors, ownerLabel)
            }
        }
    }

    private fun validateColorRef(
        ref: ColorRef,
        varMap: Map<String, MacroVariable>,
        errors: MutableList<String>,
        ownerLabel: String
    ) {
        when (ref) {
            is ColorRef.Literal -> {
                if (!HEX_COLOR_REGEX.matches(ref.hex)) {
                    errors += "$ownerLabel: color HEX inválido ('${ref.hex}')."
                }
            }
            is ColorRef.Variable -> {
                validateVarReference(ref.varName, VariableType.COLOR, varMap, errors, ownerLabel)
            }
        }
    }

    private fun validateVarReference(
        varName: String,
        expectedType: VariableType,
        varMap: Map<String, MacroVariable>,
        errors: MutableList<String>,
        ownerLabel: String
    ) {
        if (varName.isBlank()) {
            errors += "$ownerLabel: falta seleccionar variable de tipo ${expectedType.name}."
            return
        }
        val variable = varMap[varName]
        if (variable == null) {
            errors += "$ownerLabel: referencia a variable inexistente '$varName'."
        } else if (variable.variableType != expectedType) {
            errors += "$ownerLabel: la variable '$varName' es ${variable.variableType.name}, se esperaba ${expectedType.name}."
        }
    }
}
