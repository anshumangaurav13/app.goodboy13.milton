package app.goodboy13.milton

import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.core.gl.SmudgePath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class SmudgePathTest {

    @Test
    fun ignoresSubpixelJitterZeroStrengthAndNonFiniteInput() {
        var emits = 0
        val zero = SmudgePath(10f, 10f, 1f, 40f, 0f) { emits++ }
        zero.move(100f, 100f, 1f)
        zero.flush()
        assertEquals(0, emits)

        val jitter = SmudgePath(10f, 10f, 0.8f, 40f, 0.8f) { emits++ }
        jitter.move(10.1f, 10.1f, 0.8f)
        jitter.move(10.2f, 10.0f, 0.8f)
        jitter.move(Float.NaN, 50f, 0.8f)
        jitter.move(50f, Float.POSITIVE_INFINITY, 0.8f)
        jitter.move(50f, 50f, Float.NaN)
        jitter.flush()
        assertEquals(0, emits)
    }

    @Test
    fun clampsRadiusAndBoundsEachFlushedBatch() {
        var maxCount = 0
        var batches = 0
        var maxSpan = 0
        val path = SmudgePath(0f, 0f, 1f, 5000f, 0.8f) { batch ->
            batches++
            maxCount = maxOf(maxCount, batch.count)
            maxSpan = maxOf(maxSpan, batch.right - batch.left, batch.bottom - batch.top)
            assertTrue(batch.count in 1..SmudgePath.MAX_STEPS)
        }
        assertEquals(500f, path.radius, 0.001f)
        path.move(2500f, 0f, 1f)
        path.flush()
        assertTrue(batches >= 4)
        assertTrue(maxCount <= SmudgePath.MAX_STEPS)
        assertTrue("Expected compact batch bounds, got $maxSpan", maxSpan <= 1400)

        val tiny = SmudgePath(0f, 0f, 1f, 0.1f, 0.8f) {}
        assertEquals(1f, tiny.radius, 0.001f)
    }

    @Test
    fun higherPressureProducesLongerPull() {
        fun totalPull(pressure: Float): Float {
            var sum = 0f
            val path = SmudgePath(0f, 0f, pressure, 100f, 0.8f) { batch ->
                for (i in 0 until batch.count) {
                    val o = i * 4
                    sum += hypot(batch.steps[o + 2], batch.steps[o + 3])
                }
            }
            path.move(120f, 0f, pressure)
            path.flush()
            return sum
        }
        assertTrue(totalPull(1f) > totalPull(0.15f))
    }

    @Test
    fun smudgePresetIsRegisteredInDefaults() {
        val preset = BrushDefaults.PRESETS[BrushType.SMUDGE]
        assertEquals(BrushDefaults.SMUDGE, preset)
        assertTrue(BrushDefaults.getDefaultSize(BrushType.SMUDGE) in 1f..1000f)
        assertTrue(BrushDefaults.getDefaultOpacity(BrushType.SMUDGE) in 0.01f..1f)
    }
}
