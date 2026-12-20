package com.example.pixelmacro

import com.example.pixelmacro.domain.model.ColorRef
import com.example.pixelmacro.domain.model.CompareOp
import com.example.pixelmacro.domain.model.ConditionNode
import com.example.pixelmacro.domain.model.Macro
import com.example.pixelmacro.domain.model.MacroBlock
import com.example.pixelmacro.domain.model.MacroVariable
import com.example.pixelmacro.domain.model.PointRef
import com.example.pixelmacro.engine.CoordinateScaler
import com.example.pixelmacro.engine.ExecutionState
import com.example.pixelmacro.engine.MacroActionExecutor
import com.example.pixelmacro.engine.MacroRunner
import com.example.pixelmacro.engine.MacroScreenReader
import com.example.pixelmacro.gesture.GestureResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MacroEngineTest {

    @Test
    fun coordinateScaler_scalesBetweenResolutions() {
        val scaler = CoordinateScaler(screenWidth = 720, screenHeight = 1600)
        val (x, y) = scaler.toScreenPoint(0.5, 0.25)
        assertEquals(360, x)
        assertEquals(400, y)

        val (nx, ny) = CoordinateScaler.toNormalized(540, 1200, 1080, 2400)
        assertEquals(0.5, nx, 0.001)
        assertEquals(0.5, ny, 0.001)
    }

    @Test
    fun macroRunner_evaluatesCompoundConditionInSingleFrameAndExecutesGestures() = runBlocking {
        val taps = mutableListOf<Pair<Int, Int>>()
        var frameReads = 0
        var fakeTime = 1000L

        val executor = object : MacroActionExecutor {
            override fun isReady(): Boolean = true
            override suspend fun tap(x: Int, y: Int, durationMs: Long, jitterRadius: Int): GestureResult {
                taps.add(Pair(x, y))
                return GestureResult.Success
            }
            override suspend fun longPress(x: Int, y: Int, durationMs: Long): GestureResult = GestureResult.Success
            override suspend fun swipe(startX: Int, startY: Int, endX: Int, endY: Int, durationMs: Long): GestureResult =
                GestureResult.Success
        }

        val reader = object : MacroScreenReader {
            override fun isReady(): Boolean = true
            override suspend fun getPixelColorsInSameFrame(points: List<Pair<Int, Int>>): List<Int?> {
                frameReads += 1
                // Devuelve blanco para el punto 1 y rojo para el punto 2
                return points.mapIndexed { idx, _ -> if (idx == 0) 0xFFFFFFFF.toInt() else 0xFFFF0000.toInt() }
            }
        }

        val macro = Macro(
            name = "Test Compuesta",
            variables = listOf(
                MacroVariable.IntVar(name = "cont", initialValue = 2)
            ),
            blocks = listOf(
                MacroBlock.IfElse(
                    condition = ConditionNode.And(
                        left = ConditionNode.PixelMatch(
                            point = PointRef.Literal(0.5, 0.5),
                            color = ColorRef.Literal("#FFFFFF"),
                            tolerancePercent = 5
                        ),
                        right = ConditionNode.PixelMatch(
                            point = PointRef.Literal(0.25, 0.25),
                            color = ColorRef.Literal("#FF0000"),
                            tolerancePercent = 5
                        )
                    ),
                    thenBlocks = listOf(
                        MacroBlock.Repeat(
                            countVarName = "cont",
                            bodyBlocks = listOf(
                                MacroBlock.Tap(point = PointRef.Literal(0.5, 0.5))
                            )
                        )
                    ),
                    elseBlocks = listOf(
                        MacroBlock.Tap(point = PointRef.Literal(0.0, 0.0))
                    )
                )
            )
        )

        val runner = MacroRunner(executor, reader, { fakeTime })
        runner.start(macro, screenWidth = 1001, screenHeight = 2001, startupDelayMs = 0L)

        // Esperar finalización breve
        for (i in 0 until 40) {
            if (runner.state.value is ExecutionState.Idle) break
            delay(20L)
        }

        assertEquals(ExecutionState.Idle, runner.state.value)
        assertEquals(1, frameReads) // Una sola lectura de frame para los dos PIXEL_MATCH
        assertEquals(listOf(Pair(500, 1000), Pair(500, 1000)), taps)
    }

    @Test
    fun macroRunner_whileWithTimerAndBreakStopsCleanly() = runBlocking {
        var fakeTime = 0L
        val taps = mutableListOf<Pair<Int, Int>>()

        val executor = object : MacroActionExecutor {
            override fun isReady(): Boolean = true
            override suspend fun tap(x: Int, y: Int, durationMs: Long, jitterRadius: Int): GestureResult {
                taps.add(Pair(x, y))
                fakeTime += 600L
                return GestureResult.Success
            }
            override suspend fun longPress(x: Int, y: Int, durationMs: Long): GestureResult = GestureResult.Success
            override suspend fun swipe(startX: Int, startY: Int, endX: Int, endY: Int, durationMs: Long): GestureResult =
                GestureResult.Success
        }

        val reader = object : MacroScreenReader {
            override fun isReady(): Boolean = false
            override suspend fun getPixelColorsInSameFrame(points: List<Pair<Int, Int>>): List<Int?>? = null
        }

        val macro = Macro(
            name = "Test Timer While",
            variables = listOf(MacroVariable.TimerVar("t1")),
            blocks = listOf(
                MacroBlock.StartTimer(timerName = "t1"),
                MacroBlock.While(
                    tickDelayMs = 30L,
                    condition = ConditionNode.TimerCompare(
                        timerName = "t1",
                        operator = CompareOp.LESS_THAN,
                        thresholdMs = 1500L
                    ),
                    bodyBlocks = listOf(
                        MacroBlock.Tap(point = PointRef.Literal(0.5, 0.5))
                    )
                )
            )
        )

        val runner = MacroRunner(executor, reader, { fakeTime })
        runner.start(macro, screenWidth = 1001, screenHeight = 1001, startupDelayMs = 0L)

        for (i in 0 until 50) {
            if (runner.state.value is ExecutionState.Idle) break
            delay(20L)
        }

        assertEquals(ExecutionState.Idle, runner.state.value)
        assertEquals(3, taps.size) // 0->600, 600->1200, 1200->1800 (>= 1500)
    }

    @Test
    fun macroRunner_failsWithErrorWhenCaptureMissingForPixelMatch() {
        val executor = object : MacroActionExecutor {
            override fun isReady(): Boolean = true
            override suspend fun tap(x: Int, y: Int, durationMs: Long, jitterRadius: Int): GestureResult =
                GestureResult.Success
            override suspend fun longPress(x: Int, y: Int, durationMs: Long): GestureResult = GestureResult.Success
            override suspend fun swipe(startX: Int, startY: Int, endX: Int, endY: Int, durationMs: Long): GestureResult =
                GestureResult.Success
        }
        val reader = object : MacroScreenReader {
            override fun isReady(): Boolean = false
            override suspend fun getPixelColorsInSameFrame(points: List<Pair<Int, Int>>): List<Int?>? = null
        }

        val macro = Macro(
            name = "Requiere Captura",
            blocks = listOf(MacroBlock.IfElse(condition = ConditionNode.PixelMatch()))
        )

        val runner = MacroRunner(executor, reader, { 0L })
        runner.start(macro, 1080, 2400, startupDelayMs = 0L)

        assertTrue(runner.state.value is ExecutionState.Error)
    }

    @Test
    fun macroRunner_respectsStartupDelayBeforeFirstAction() = runBlocking {
        var tapTimestamp = 0L
        val executor = object : MacroActionExecutor {
            override fun isReady(): Boolean = true
            override suspend fun tap(x: Int, y: Int, durationMs: Long, jitterRadius: Int): GestureResult {
                tapTimestamp = System.currentTimeMillis()
                return GestureResult.Success
            }
            override suspend fun longPress(x: Int, y: Int, durationMs: Long): GestureResult = GestureResult.Success
            override suspend fun swipe(startX: Int, startY: Int, endX: Int, endY: Int, durationMs: Long): GestureResult =
                GestureResult.Success
        }
        val reader = object : MacroScreenReader {
            override fun isReady(): Boolean = false
            override suspend fun getPixelColorsInSameFrame(points: List<Pair<Int, Int>>): List<Int?>? = null
        }

        val macro = Macro(
            name = "Startup Delay",
            blocks = listOf(MacroBlock.Tap(point = PointRef.Literal(0.5, 0.5)))
        )

        val startMs = System.currentTimeMillis()
        val runner = MacroRunner(executor, reader, { 0L })
        runner.start(macro, 1080, 2400, startupDelayMs = 250L)

        for (i in 0 until 40) {
            if (runner.state.value is ExecutionState.Idle) break
            delay(20L)
        }

        assertEquals(ExecutionState.Idle, runner.state.value)
        assertTrue(tapTimestamp - startMs >= 200L)
    }

    @Test
    fun macroRunner_enforcesPerMacroMaxIterationsAndTimeout() = runBlocking {
        var fakeTime = 0L
        val executor = object : MacroActionExecutor {
            override fun isReady(): Boolean = true
            override suspend fun tap(x: Int, y: Int, durationMs: Long, jitterRadius: Int): GestureResult {
                fakeTime += 500L
                return GestureResult.Success
            }
            override suspend fun longPress(x: Int, y: Int, durationMs: Long): GestureResult = GestureResult.Success
            override suspend fun swipe(startX: Int, startY: Int, endX: Int, endY: Int, durationMs: Long): GestureResult =
                GestureResult.Success
        }
        val reader = object : MacroScreenReader {
            override fun isReady(): Boolean = false
            override suspend fun getPixelColorsInSameFrame(points: List<Pair<Int, Int>>): List<Int?>? = null
        }

        // Caso 1: límite de iteraciones configurado en la macro
        val iterMacro = Macro(
            name = "Iter Limit",
            maxIterations = 2,
            blocks = listOf(
                MacroBlock.Repeat(
                    count = 10,
                    bodyBlocks = listOf(MacroBlock.Tap(point = PointRef.Literal(0.5, 0.5)))
                )
            )
        )
        val runner1 = MacroRunner(executor, reader, { fakeTime })
        runner1.start(iterMacro, 1080, 2400, startupDelayMs = 0L)
        for (i in 0 until 40) {
            if (runner1.state.value is ExecutionState.Error) break
            delay(20L)
        }
        assertTrue(runner1.state.value is ExecutionState.Error)
        assertTrue((runner1.state.value as ExecutionState.Error).reason.contains("iteraciones"))

        // Caso 2: timeout configurado en la macro
        fakeTime = 0L
        val timeoutMacro = Macro(
            name = "Timeout Limit",
            maxIterations = 0,
            maxDurationMs = 1000L,
            blocks = listOf(
                MacroBlock.Repeat(
                    count = 10,
                    bodyBlocks = listOf(MacroBlock.Tap(point = PointRef.Literal(0.5, 0.5)))
                )
            )
        )
        val runner2 = MacroRunner(executor, reader, { fakeTime })
        runner2.start(timeoutMacro, 1080, 2400, startupDelayMs = 0L)
        for (i in 0 until 40) {
            if (runner2.state.value is ExecutionState.Error) break
            delay(20L)
        }
        assertTrue(runner2.state.value is ExecutionState.Error)
        assertTrue((runner2.state.value as ExecutionState.Error).reason.contains("Tiempo límite"))
    }
}
