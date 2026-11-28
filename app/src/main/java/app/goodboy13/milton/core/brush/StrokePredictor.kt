package app.goodboy13.milton.core.brush

import app.goodboy13.milton.core.gl.StrokePrediction
import kotlin.math.hypot
import kotlin.math.max

/**
 * Pure, zero-side-effect cubic Hermite stroke predictor.
 *
 * Bridges the StreamLine smoothing lag gap from the last committed smoothed point `(P1)`
 * up to the physical stylus nib `(raw)` with an optional short kinematic lookahead `(P2)`
 * so the artist can see where stabilized ink will settle in real time.
 */
object StrokePredictor {

    /**
     * Builds a transient [StrokePrediction] segment from a 12-float [state] snapshot produced
     * by [BrushEngine.fill_prediction_state] / [BrushEngine.getPredictionState]:
     * `[0..1] smoothedX/Y`, `[2..3] rawX/Y`, `[4..5] tanX/Y`, `[6..7] velX/Y`,
     * `[8] radius`, `[9] alpha`, `[10] hardness`, `[11] flow`.
     */
    fun buildPrediction(
        state: FloatArray,
        stabilizer: Float,
        zoom: Float,
        colorRgb: Int,
        brushMode: Int,
        pressure: Float
    ): StrokePrediction? {
        if (state.size < 12) return null

        val smoothedX = state[0]
        val smoothedY = state[1]
        val rawX = state[2]
        val rawY = state[3]
        val tanX = state[4]
        val tanY = state[5]
        val velX = state[6]
        val velY = state[7]
        val radius = state[8].coerceAtLeast(0.5f)
        val alpha = state[9].coerceIn(0.0f, 1.0f)
        val hardness = state[10].coerceIn(0.01f, 0.99f)
        val flow = state[11].coerceIn(0.0f, 1.0f)

        if (alpha <= 0.005f) return null

        val safeZoom = max(zoom, 0.05f)
        val speed = hypot(velX, velY)
        val speedScreen = speed * safeZoom
        val clampedStab = stabilizer.coerceIn(0f, 1f)

        // Subtle kinematic lead (~14ms at 0% StreamLine, tapering to ~6ms at 100% StreamLine)
        var extX = 0f
        var extY = 0f
        if (speedScreen > 80f && speed > 1e-4f) {
            val leadSec = 0.014f * (1.0f - 0.55f * clampedStab)
            extX = velX * leadSec
            extY = velY * leadSec
            val extLen = hypot(extX, extY)
            val maxExt = max(radius * 3.2f, 36f / safeZoom)
            if (extLen > maxExt && extLen > 1e-4f) {
                val scale = maxExt / extLen
                extX *= scale
                extY *= scale
            }
        }

        val p2x = rawX + extX
        val p2y = rawY + extY
        val dx = p2x - smoothedX
        val dy = p2y - smoothedY
        val chord = hypot(dx, dy)

        if (chord < 1.5f / safeZoom) return null

        val chordUx = dx / chord
        val chordUy = dy / chord

        val tanLen = hypot(tanX, tanY)
        val t1x: Float
        val t1y: Float
        if (tanLen > 1e-4f) {
            val ux = tanX / tanLen
            val uy = tanY / tanLen
            val dot = ux * chordUx + uy * chordUy
            if (dot > -0.2f) {
                val scale = chord * 0.85f
                t1x = ux * scale
                t1y = uy * scale
            } else {
                t1x = dx
                t1y = dy
            }
        } else {
            t1x = dx
            t1y = dy
        }

        val t2x: Float
        val t2y: Float
        if (speed > 1e-4f) {
            val vUx = velX / speed
            val vUy = velY / speed
            val vDot = vUx * chordUx + vUy * chordUy
            if (vDot > 0.1f) {
                val scale = chord * 0.85f
                t2x = vUx * scale
                t2y = vUy * scale
            } else {
                t2x = dx
                t2y = dy
            }
        } else {
            t2x = dx
            t2y = dy
        }

        return StrokePrediction(
            p1x = smoothedX,
            p1y = smoothedY,
            p2x = p2x,
            p2y = p2y,
            t1x = t1x,
            t1y = t1y,
            t2x = t2x,
            t2y = t2y,
            radius = radius,
            alpha = alpha,
            hardness = hardness,
            flow = flow,
            colorRgb = colorRgb,
            brushMode = brushMode,
            pressure = pressure
        )
    }
}
