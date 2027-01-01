package app.goodboy13.milton.core.gl

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sqrt

/** A stroke in canvas pixels. Pressure controls pickup while the footprint stays predictable. */
internal class SmudgePath(
    startX: Float,
    startY: Float,
    pressure: Float,
    size: Float,
    strength: Float,
    private val emit: (SmudgePath) -> Unit
) {
    companion object {
        const val MAX_STEPS = 8
    }

    val radius = (size * 0.5f).coerceIn(1f, 500f)
    private val gain = strength.coerceIn(0f, 1f)
    private var x = startX
    private var y = startY
    private var force = pressure.coerceIn(0f, 1f)
    private var distance = 0f

    // Each vec4 holds the center and displacement of a short sweep, in world coordinates.
    val steps = FloatArray(4 * MAX_STEPS)
    var count = 0
        private set
    private var minX = x
    private var minY = y
    private var maxX = x
    private var maxY = y
    val left get() = floor(minX - radius).toInt()
    val top get() = floor(minY - radius).toInt()
    val right get() = ceil(maxX + radius).toInt()
    val bottom get() = ceil(maxY + radius).toInt()

    fun move(toX: Float, toY: Float, pressure: Float) {
        if (!toX.isFinite() || !toY.isFinite() || !pressure.isFinite() || gain == 0f) return
        val dx = toX - x
        val dy = toY - y
        val length = hypot(dx, dy)
        if (length < 0.35f) return // accumulate subpixel jitter, never smear a stationary pen
        val n = ceil(length / (radius * 0.36f).coerceAtLeast(1f)).toInt()
        val step = length / n
        val sx = dx / n
        val sy = dy / n
        val startX = x
        val startY = y
        val target = pressure.coerceIn(0f, 1f)
        for (i in 1..n) {
            if (count == MAX_STEPS || distance + step > radius * 0.72f) flush()
            val nx = if (i == n) toX else startX + sx * i
            val ny = if (i == n) toY else startY + sy * i
            force += (target - force) * (step / (step + 0.12f * radius))
            val pull = gain * (0.28f + 0.72f * sqrt(force))
            val offset = count * 4
            steps[offset] = x + (nx - x) * 0.5f
            steps[offset + 1] = y + (ny - y) * 0.5f
            steps[offset + 2] = (nx - x) * pull
            steps[offset + 3] = (ny - y) * pull
            minX = minOf(minX, nx)
            minY = minOf(minY, ny)
            maxX = maxOf(maxX, nx)
            maxY = maxOf(maxY, ny)
            x = nx
            y = ny
            distance += step
            count++
        }
    }

    fun flush() {
        if (count == 0) return
        emit(this)
        count = 0
        distance = 0f
        minX = x
        minY = y
        maxX = x
        maxY = y
    }
}
