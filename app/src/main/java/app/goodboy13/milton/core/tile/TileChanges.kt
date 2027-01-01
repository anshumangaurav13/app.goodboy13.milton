package app.goodboy13.milton.core.tile

import kotlin.math.ceil
import kotlin.math.floor

/** Damage since the last snapshot, in bottom-left GL pixel coordinates. GL thread only. */
internal class TileChanges {
    private val size = TileCoord.TILE_SIZE
    var left = 0
        private set
    var bottom = 0
        private set
    private var right = size
    private var top = size
    val width get() = (right - left).coerceAtLeast(0)
    val height get() = (top - bottom).coerceAtLeast(0)
    val isClean get() = width == 0 || height == 0

    fun reset() {
        left = size
        bottom = size
        right = 0
        top = 0
    }

    fun invalidate() {
        left = 0
        bottom = 0
        right = size
        top = size
    }

    fun includeRect(x0: Int, y0: Int, x1: Int, y1: Int) {
        left = minOf(left, x0)
        bottom = minOf(bottom, y0)
        right = maxOf(right, x1)
        top = maxOf(top, y1)
    }

    fun includeDab(x: Float, y: Float, radius: Float) {
        // Match the committed quad, including its 2 px AA pad and a rounding guard.
        val pad = radius + 3f
        left = minOf(left, floor(x - pad).toInt().coerceAtLeast(0))
        bottom = minOf(bottom, floor(size - y - pad).toInt().coerceAtLeast(0))
        right = maxOf(right, ceil(x + pad).toInt().coerceAtMost(size))
        top = maxOf(top, ceil(size - y + pad).toInt().coerceAtMost(size))
    }
}
