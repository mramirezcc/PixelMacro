package com.example.pixelmacro.engine

import android.os.SystemClock
import com.example.pixelmacro.capture.ScreenCaptureManager
import com.example.pixelmacro.domain.model.CompareOp
import com.example.pixelmacro.domain.model.ConditionNode
import com.example.pixelmacro.domain.model.Macro
import com.example.pixelmacro.domain.model.MacroBlock
import com.example.pixelmacro.domain.validation.MacroValidator
import com.example.pixelmacro.gesture.GestureManager
import com.example.pixelmacro.gesture.GestureResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import kotlin.random.Random
import java.util.IdentityHashMap

/**
 * Estados observables del ciclo de vida del motor de ejecución.
 */
sealed interface ExecutionState {
    data object Idle : ExecutionState

    data class Running(
        val macroId: String,
        val macroName: String,
        val currentBlockId: String?,
        val iterationCount: Int
    ) : ExecutionState

    data class Paused(
        val macroId: String,
        val macroName: String,
        val currentBlockId: String?,
        val iterationCount: Int
    ) : ExecutionState

    data class Error(
        val macroId: String,
        val macroName: String,
        val reason: String
    ) : ExecutionState
}

interface MacroActionExecutor {
    fun isReady(): Boolean
    suspend fun tap(x: Int, y: Int, durationMs: Long, jitterRadius: Int): GestureResult
    suspend fun longPress(x: Int, y: Int, durationMs: Long): GestureResult
    suspend fun swipe(startX: Int, startY: Int, endX: Int, endY: Int, durationMs: Long): GestureResult
}

interface MacroScreenReader {
    fun isReady(): Boolean
    suspend fun getPixelColorsInSameFrame(points: List<Pair<Int, Int>>): List<Int?>?
}

private class MacroAbortException(message: String) : RuntimeException(message)

/**
 * Intérprete asíncrono de bloques de macro con soporte para pausa cooperativa,
 * reutilización de frame en condiciones compuestas y parada inmediata (Kill-Switch).
 */
class MacroRunner(
    private val actionExecutor: MacroActionExecutor,
    private val screenReader: MacroScreenReader,
    private val elapsedRealtimeProvider: () -> Long,
    dispatcher: CoroutineDispatcher = Dispatchers.Default
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val runLock = Any()

    private var activeJob: Job? = null
    private var activeMacroId: String = ""
    private var activeMacroName: String = ""
    private var activeBlockId: String? = null
    private var activeIterationCount: Int = 0

    private val isPausedFlow = MutableStateFlow(false)

    private val _state = MutableStateFlow<ExecutionState>(ExecutionState.Idle)
    val state: StateFlow<ExecutionState> = _state.asStateFlow()

    fun start(
        macro: Macro,
        screenWidth: Int,
        screenHeight: Int,
        maxIterations: Int = macro.maxIterations,
        maxDurationMs: Long = macro.maxDurationMs,
        startupDelayMs: Long = DEFAULT_STARTUP_DELAY_MS
    ) {
        val validation = MacroValidator.validate(macro)
        if (!validation.isValid) {
            _state.value = ExecutionState.Error(
                macroId = macro.id,
                macroName = macro.name,
                reason = "Macro inválida: ${validation.errors.first()}"
            )
            return
        }

        if (!actionExecutor.isReady()) {
            _state.value = ExecutionState.Error(
                macroId = macro.id,
                macroName = macro.name,
                reason = "El Servicio de Accesibilidad está desconectado."
            )
            return
        }

        if (macroRequiresScreenCapture(macro) && !screenReader.isReady()) {
            _state.value = ExecutionState.Error(
                macroId = macro.id,
                macroName = macro.name,
                reason = "La captura de pantalla no está activa. Concede el permiso para leer colores en pantalla."
            )
            return
        }

        synchronized(runLock) {
            activeJob?.cancel()
            isPausedFlow.value = false
            activeMacroId = macro.id
            activeMacroName = macro.name
            activeBlockId = null
            activeIterationCount = 0

            _state.value = ExecutionState.Running(
                macroId = macro.id,
                macroName = macro.name,
                currentBlockId = null,
                iterationCount = 0
            )

            activeJob = scope.launch {
                val context = MacroExecutionContext(
                    macro = macro,
                    screenWidth = screenWidth,
                    screenHeight = screenHeight,
                    elapsedRealtimeProvider = elapsedRealtimeProvider
                )
                try {
                    if (startupDelayMs > 0L) {
                        delayWithPauseSupport(startupDelayMs)
                    }
                    val startedAtMs = elapsedRealtimeProvider()
                    executeBlockList(macro.blocks, context, maxIterations, maxDurationMs, startedAtMs)
                    if (_state.value !is ExecutionState.Error) {
                        _state.value = ExecutionState.Idle
                    }
                } catch (_: CancellationException) {
                    if (_state.value !is ExecutionState.Error) {
                        _state.value = ExecutionState.Idle
                    }
                } catch (e: MacroAbortException) {
                    _state.value = ExecutionState.Error(
                        macroId = macro.id,
                        macroName = macro.name,
                        reason = e.message ?: "Ejecución interrumpida."
                    )
                } catch (e: Exception) {
                    _state.value = ExecutionState.Error(
                        macroId = macro.id,
                        macroName = macro.name,
                        reason = e.message ?: "Error inesperado durante la ejecución."
                    )
                } finally {
                    isPausedFlow.value = false
                    synchronized(runLock) {
                        activeJob = null
                    }
                }
            }
        }
    }

    fun pause() {
        val current = _state.value
        if (current is ExecutionState.Running) {
            isPausedFlow.value = true
            _state.value = ExecutionState.Paused(
                macroId = current.macroId,
                macroName = current.macroName,
                currentBlockId = current.currentBlockId,
                iterationCount = current.iterationCount
            )
        }
    }

    fun resume() {
        val current = _state.value
        if (current is ExecutionState.Paused) {
            isPausedFlow.value = false
            _state.value = ExecutionState.Running(
                macroId = current.macroId,
                macroName = current.macroName,
                currentBlockId = current.currentBlockId,
                iterationCount = current.iterationCount
            )
        }
    }

    fun togglePause() {
        when (_state.value) {
            is ExecutionState.Running -> pause()
            is ExecutionState.Paused -> resume()
            else -> Unit
        }
    }

    fun stop(errorReason: String? = null) {
        synchronized(runLock) {
            val macroId = activeMacroId
            val macroName = activeMacroName
            isPausedFlow.value = false
            if (errorReason != null && (_state.value is ExecutionState.Running || _state.value is ExecutionState.Paused)) {
                _state.value = ExecutionState.Error(
                    macroId = macroId,
                    macroName = macroName,
                    reason = errorReason
                )
            } else {
                _state.value = ExecutionState.Idle
            }
            activeJob?.cancel()
            activeJob = null
        }
    }

    fun clearError() {
        if (_state.value is ExecutionState.Error) {
            _state.value = ExecutionState.Idle
        }
    }

    private suspend fun awaitIfPaused() {
        if (isPausedFlow.value) {
            isPausedFlow.first { !it }
        }
    }

    private fun updateRunningBlock(blockId: String, iterationCount: Int) {
        activeBlockId = blockId
        activeIterationCount = iterationCount
        if (!isPausedFlow.value && _state.value is ExecutionState.Running) {
            _state.value = ExecutionState.Running(
                macroId = activeMacroId,
                macroName = activeMacroName,
                currentBlockId = blockId,
                iterationCount = iterationCount
            )
        }
    }

    private fun checkSafetyLimits(
        ctx: MacroExecutionContext,
        maxIterations: Int,
        maxDurationMs: Long,
        startedAtMs: Long
    ) {
        if (maxIterations > 0 && ctx.iterationCount >= maxIterations) {
            throw MacroAbortException("Límite máximo de iteraciones ($maxIterations) alcanzado.")
        }
        if (maxDurationMs > 0L && (elapsedRealtimeProvider() - startedAtMs) >= maxDurationMs) {
            throw MacroAbortException("Tiempo límite de ejecución (${maxDurationMs / 1000L}s) alcanzado.")
        }
    }

    private suspend fun executeBlockList(
        blocks: List<MacroBlock>,
        ctx: MacroExecutionContext,
        maxIterations: Int,
        maxDurationMs: Long,
        startedAtMs: Long
    ) {
        for (block in blocks) {
            if (!coroutineContext.isActive || ctx.stopSignal || ctx.breakSignal) return
            awaitIfPaused()
            if (!coroutineContext.isActive || ctx.stopSignal || ctx.breakSignal) return
            if (maxDurationMs > 0L && (elapsedRealtimeProvider() - startedAtMs) >= maxDurationMs) {
                throw MacroAbortException("Tiempo límite de ejecución (${maxDurationMs / 1000L}s) alcanzado.")
            }

            updateRunningBlock(block.id, ctx.iterationCount)

            when (block) {
                is MacroBlock.IfElse -> {
                    val matched = evaluateConditionTree(block.condition, ctx)
                    val branch = if (matched) block.thenBlocks else block.elseBlocks
                    executeBlockList(branch, ctx, maxIterations, maxDurationMs, startedAtMs)
                }

                is MacroBlock.While -> {
                    val safeDelay = block.tickDelayMs.coerceAtLeast(30L)
                    while (coroutineContext.isActive && !ctx.stopSignal) {
                        awaitIfPaused()
                        if (!coroutineContext.isActive || ctx.stopSignal) return
                        checkSafetyLimits(ctx, maxIterations, maxDurationMs, startedAtMs)

                        if (!evaluateConditionTree(block.condition, ctx)) break

                        ctx.iterationCount += 1
                        updateRunningBlock(block.id, ctx.iterationCount)
                        executeBlockList(block.bodyBlocks, ctx, maxIterations, maxDurationMs, startedAtMs)

                        if (ctx.breakSignal) {
                            ctx.breakSignal = false
                            break
                        }
                        if (ctx.stopSignal) return

                        delayWithPauseSupport(safeDelay, maxDurationMs, startedAtMs)
                    }
                }

                is MacroBlock.Repeat -> {
                    val targetCount = if (block.countVarName != null) {
                        ctx.getInt(block.countVarName).coerceAtLeast(0)
                    } else {
                        block.count.coerceAtLeast(1)
                    }
                    for (i in 0 until targetCount) {
                        if (!coroutineContext.isActive || ctx.stopSignal) return
                        awaitIfPaused()
                        checkSafetyLimits(ctx, maxIterations, maxDurationMs, startedAtMs)
                        ctx.iterationCount += 1
                        updateRunningBlock(block.id, ctx.iterationCount)
                        executeBlockList(block.bodyBlocks, ctx, maxIterations, maxDurationMs, startedAtMs)

                        if (ctx.breakSignal) {
                            ctx.breakSignal = false
                            break
                        }
                    }
                }

                is MacroBlock.Wait -> {
                    val variance = block.randomVarianceMs.coerceAtLeast(0L)
                    val delta = if (variance > 0L) Random.nextLong(-variance, variance + 1L) else 0L
                    val actualMs = (block.durationMs + delta).coerceAtLeast(1L)
                    delayWithPauseSupport(actualMs, maxDurationMs, startedAtMs)
                }

                is MacroBlock.Break -> {
                    ctx.breakSignal = true
                    return
                }

                is MacroBlock.Stop -> {
                    ctx.stopSignal = true
                    return
                }

                is MacroBlock.Tap -> {
                    val (x, y) = ctx.resolvePoint(block.point)
                    val res = actionExecutor.tap(x, y, block.durationMs, block.jitterRadius)
                    checkGestureResult(res)
                }

                is MacroBlock.LongPress -> {
                    val (x, y) = ctx.resolvePoint(block.point)
                    val res = actionExecutor.longPress(x, y, block.durationMs)
                    checkGestureResult(res)
                }

                is MacroBlock.Swipe -> {
                    val (sx, sy) = ctx.resolvePoint(block.start)
                    val (ex, ey) = ctx.resolvePoint(block.end)
                    val res = actionExecutor.swipe(sx, sy, ex, ey, block.durationMs)
                    checkGestureResult(res)
                }

                is MacroBlock.SetIntVar -> ctx.setInt(block.varName, block.value)
                is MacroBlock.IncrementIntVar -> ctx.incrementInt(block.varName, block.delta)
                is MacroBlock.StartTimer -> ctx.startTimer(block.timerName)
                is MacroBlock.ResetTimer -> ctx.resetTimer(block.timerName)
            }
        }
    }

    private suspend fun delayWithPauseSupport(
        totalMs: Long,
        maxDurationMs: Long = 0L,
        startedAtMs: Long = 0L
    ) {
        var remaining = totalMs
        while (remaining > 0L && coroutineContext.isActive) {
            awaitIfPaused()
            if (maxDurationMs > 0L && (elapsedRealtimeProvider() - startedAtMs) >= maxDurationMs) {
                throw MacroAbortException("Tiempo límite de ejecución (${maxDurationMs / 1000L}s) alcanzado.")
            }
            val slice = remaining.coerceAtMost(50L)
            delay(slice)
            remaining -= slice
        }
    }

    private fun checkGestureResult(result: GestureResult) {
        when (result) {
            is GestureResult.Success -> Unit
            is GestureResult.ServiceNotConnected ->
                throw MacroAbortException("Servicio de Accesibilidad desconectado.")
            is GestureResult.Failed ->
                throw MacroAbortException(result.reason)
        }
    }

    private suspend fun evaluateConditionTree(
        root: ConditionNode,
        ctx: MacroExecutionContext
    ): Boolean {
        val pixelPoints = mutableListOf<Pair<Int, Int>>()
        val nodeToSampleIndex = IdentityHashMap<ConditionNode.PixelMatch, Int>()

        fun collectPixelNodes(node: ConditionNode) {
            when (node) {
                is ConditionNode.PixelMatch -> {
                    val idx = pixelPoints.size
                    pixelPoints.add(ctx.resolvePoint(node.point))
                    nodeToSampleIndex[node] = idx
                }
                is ConditionNode.And -> {
                    collectPixelNodes(node.left)
                    collectPixelNodes(node.right)
                }
                is ConditionNode.Or -> {
                    collectPixelNodes(node.left)
                    collectPixelNodes(node.right)
                }
                is ConditionNode.Not -> collectPixelNodes(node.operand)
                is ConditionNode.TimerCompare, is ConditionNode.VarCompare -> Unit
            }
        }

        collectPixelNodes(root)

        val sampledColors: List<Int?> = if (pixelPoints.isNotEmpty()) {
            if (!screenReader.isReady()) {
                throw MacroAbortException("Servicio de captura de pantalla no disponible.")
            }
            screenReader.getPixelColorsInSameFrame(pixelPoints)
                ?: throw MacroAbortException("No se pudo leer la pantalla en este momento.")
        } else {
            emptyList()
        }

        fun eval(node: ConditionNode): Boolean = when (node) {
            is ConditionNode.PixelMatch -> {
                val idx = nodeToSampleIndex.getValue(node)
                val actualColor = sampledColors[idx]
                    ?: throw MacroAbortException("Error leyendo píxel en pantalla.")
                val targetColor = ctx.resolveColor(node.color)
                val matched = MacroExecutionContext.isColorMatch(
                    actualColor = actualColor,
                    targetColor = targetColor,
                    tolerancePercent = node.tolerancePercent
                )
                if (node.negate) !matched else matched
            }
            is ConditionNode.TimerCompare -> {
                compareLong(ctx.getTimerElapsedMs(node.timerName), node.thresholdMs, node.operator)
            }
            is ConditionNode.VarCompare -> {
                compareLong(ctx.getInt(node.varName).toLong(), node.value.toLong(), node.operator)
            }
            is ConditionNode.And -> eval(node.left) && eval(node.right)
            is ConditionNode.Or -> eval(node.left) || eval(node.right)
            is ConditionNode.Not -> !eval(node.operand)
        }

        return eval(root)
    }

    private fun compareLong(actual: Long, expected: Long, op: CompareOp): Boolean = when (op) {
        CompareOp.EQUALS -> actual == expected
        CompareOp.NOT_EQUALS -> actual != expected
        CompareOp.GREATER_THAN -> actual > expected
        CompareOp.GREATER_OR_EQUAL -> actual >= expected
        CompareOp.LESS_THAN -> actual < expected
        CompareOp.LESS_OR_EQUAL -> actual <= expected
    }

    companion object {
        const val DEFAULT_MAX_ITERATIONS = Macro.DEFAULT_MAX_ITERATIONS
        const val DEFAULT_STARTUP_DELAY_MS = 350L

        fun macroRequiresScreenCapture(macro: Macro): Boolean =
            blocksRequireScreenCapture(macro.blocks)

        private fun blocksRequireScreenCapture(blocks: List<MacroBlock>): Boolean {
            return blocks.any { block ->
                when (block) {
                    is MacroBlock.IfElse -> conditionRequiresCapture(block.condition) ||
                        blocksRequireScreenCapture(block.thenBlocks) ||
                        blocksRequireScreenCapture(block.elseBlocks)
                    is MacroBlock.While -> conditionRequiresCapture(block.condition) ||
                        blocksRequireScreenCapture(block.bodyBlocks)
                    is MacroBlock.Repeat -> blocksRequireScreenCapture(block.bodyBlocks)
                    else -> false
                }
            }
        }

        private fun conditionRequiresCapture(node: ConditionNode): Boolean = when (node) {
            is ConditionNode.PixelMatch -> true
            is ConditionNode.And -> conditionRequiresCapture(node.left) || conditionRequiresCapture(node.right)
            is ConditionNode.Or -> conditionRequiresCapture(node.left) || conditionRequiresCapture(node.right)
            is ConditionNode.Not -> conditionRequiresCapture(node.operand)
            is ConditionNode.TimerCompare, is ConditionNode.VarCompare -> false
        }
    }
}

/**
 * Fachada singleton del motor de ejecución conectado a los servicios reales de Android.
 */
object MacroEngine {

    private val defaultRunner = MacroRunner(
        actionExecutor = object : MacroActionExecutor {
            override fun isReady(): Boolean = GestureManager.isReady()

            override suspend fun tap(x: Int, y: Int, durationMs: Long, jitterRadius: Int): GestureResult =
                GestureManager.tap(x, y, durationMs, jitterRadius)

            override suspend fun longPress(x: Int, y: Int, durationMs: Long): GestureResult =
                GestureManager.longPress(x, y, durationMs)

            override suspend fun swipe(startX: Int, startY: Int, endX: Int, endY: Int, durationMs: Long): GestureResult =
                GestureManager.swipe(startX, startY, endX, endY, durationMs)
        },
        screenReader = object : MacroScreenReader {
            override fun isReady(): Boolean = ScreenCaptureManager.isReady()

            override suspend fun getPixelColorsInSameFrame(points: List<Pair<Int, Int>>): List<Int?>? =
                ScreenCaptureManager.getPixelColorsInSameFrame(points)
        },
        elapsedRealtimeProvider = { SystemClock.elapsedRealtime() }
    )

    val state: StateFlow<ExecutionState> = defaultRunner.state

    fun macroRequiresScreenCapture(macro: Macro): Boolean =
        MacroRunner.macroRequiresScreenCapture(macro)

    fun start(
        macro: Macro,
        screenWidth: Int,
        screenHeight: Int,
        startupDelayMs: Long = MacroRunner.DEFAULT_STARTUP_DELAY_MS
    ) = defaultRunner.start(macro, screenWidth, screenHeight, startupDelayMs = startupDelayMs)

    fun pause() = defaultRunner.pause()

    fun resume() = defaultRunner.resume()

    fun togglePause() = defaultRunner.togglePause()

    fun stop(errorReason: String? = null) = defaultRunner.stop(errorReason)

    fun clearError() = defaultRunner.clearError()
}
