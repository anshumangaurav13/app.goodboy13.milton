package app.goodboy13.milton.ui.components

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Coordinate mapping for the inner color square:
 * - Top-left (0, 0): Pure White (S=0, V=1)
 * - Bottom-left (0, 1): Pure Black (S=0, V=0)
 * - Entire right edge (1, y): Pure Hue (S=1, V=1)
 * - Top edge (x, 0): Tint ramp from White to Pure Hue (V=1, S=x)
 * - Bottom edge (x, 1): Shade ramp from Black to Pure Hue (V=x, S=1)
 */
object ColorSquareMapping {
    fun touchToSv(nx: Float, ny: Float): Pair<Float, Float> {
        val x = nx.coerceIn(0f, 1f)
        val y = ny.coerceIn(0f, 1f)
        val v = (1f - y * (1f - x)).coerceIn(0f, 1f)
        val s = if (v > 0.001f) (x / v).coerceIn(0f, 1f) else 0f
        return Pair(s, v)
    }

    fun svToCoordinates(saturation: Float, value: Float, fallbackY: Float = 0.5f): Pair<Float, Float> {
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val x = (s * v).coerceIn(0f, 1f)
        val y = if (x < 0.999f) {
            ((1f - v) / (1f - x)).coerceIn(0f, 1f)
        } else {
            fallbackY.coerceIn(0f, 1f)
        }
        return Pair(x, y)
    }
}

/**
 * Barycentric HSV mapping for the rotating equilateral SV triangle inside a Hue ring:
 * - Pure Hue vertex at `hueDeg` (S=1, V=1)
 * - White vertex at `hueDeg - 120°` (S=0, V=1)
 * - Black vertex at `hueDeg + 120°` (S=0, V=0)
 */
object ColorTriangleMapping {
    private const val TWO_THIRDS_PI = (2.0 * PI / 3.0)

    data class TriangleVertices(
        val hueX: Float, val hueY: Float,
        val whiteX: Float, val whiteY: Float,
        val blackX: Float, val blackY: Float
    )

    data class BarycentricWeights(
        val wHue: Float,
        val wWhite: Float,
        val wBlack: Float
    )

    fun vertices(hueDeg: Float, cx: Float, cy: Float, radius: Float): TriangleVertices {
        val aHue = Math.toRadians(hueDeg.toDouble())
        val aWhite = aHue - TWO_THIRDS_PI
        val aBlack = aHue + TWO_THIRDS_PI
        return TriangleVertices(
            hueX = cx + radius * cos(aHue).toFloat(),
            hueY = cy + radius * sin(aHue).toFloat(),
            whiteX = cx + radius * cos(aWhite).toFloat(),
            whiteY = cy + radius * sin(aWhite).toFloat(),
            blackX = cx + radius * cos(aBlack).toFloat(),
            blackY = cy + radius * sin(aBlack).toFloat()
        )
    }

    private fun projectOntoSegment(
        px: Float, py: Float,
        ax: Float, ay: Float,
        bx: Float, by: Float
    ): Pair<Float, Float> {
        val abx = bx - ax
        val aby = by - ay
        val lenSq = abx * abx + aby * aby
        if (lenSq < 1e-8f) return 0f to ((px - ax) * (px - ax) + (py - ay) * (py - ay))
        val t = (((px - ax) * abx + (py - ay) * aby) / lenSq).coerceIn(0f, 1f)
        val cx = ax + t * abx
        val cy = ay + t * aby
        val dx = px - cx
        val dy = py - cy
        return t to (dx * dx + dy * dy)
    }

    fun pointToWeights(px: Float, py: Float, v: TriangleVertices): BarycentricWeights {
        val denom = (v.whiteY - v.blackY) * (v.hueX - v.blackX) +
            (v.blackX - v.whiteX) * (v.hueY - v.blackY)
        if (abs(denom) < 1e-6f) return BarycentricWeights(1f, 0f, 0f)

        val wHue = ((v.whiteY - v.blackY) * (px - v.blackX) +
            (v.blackX - v.whiteX) * (py - v.blackY)) / denom
        val wWhite = ((v.blackY - v.hueY) * (px - v.blackX) +
            (v.hueX - v.blackX) * (py - v.blackY)) / denom
        val wBlack = 1f - wHue - wWhite

        if (wHue >= 0f && wWhite >= 0f && wBlack >= 0f) {
            return BarycentricWeights(wHue, wWhite, wBlack)
        }

        // Clamp onto nearest edge of the triangle for smooth perimeter dragging
        val (tHW, dHW) = projectOntoSegment(px, py, v.hueX, v.hueY, v.whiteX, v.whiteY)
        val (tWB, dWB) = projectOntoSegment(px, py, v.whiteX, v.whiteY, v.blackX, v.blackY)
        val (tBH, dBH) = projectOntoSegment(px, py, v.blackX, v.blackY, v.hueX, v.hueY)

        return when {
            dHW <= dWB && dHW <= dBH -> BarycentricWeights(1f - tHW, tHW, 0f)
            dWB <= dBH -> BarycentricWeights(0f, 1f - tWB, tWB)
            else -> BarycentricWeights(tBH, 0f, 1f - tBH)
        }
    }

    fun touchToSv(px: Float, py: Float, hueDeg: Float, cx: Float, cy: Float, radius: Float): Pair<Float, Float> {
        val verts = vertices(hueDeg, cx, cy, radius)
        val weights = pointToWeights(px, py, verts)
        val value = (weights.wHue + weights.wWhite).coerceIn(0f, 1f)
        val sat = if (value > 0.001f) (weights.wHue / value).coerceIn(0f, 1f) else 0f
        return sat to value
    }

    fun svToPoint(
        hueDeg: Float,
        saturation: Float,
        value: Float,
        cx: Float,
        cy: Float,
        radius: Float
    ): Pair<Float, Float> {
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val wHue = v * s
        val wWhite = v * (1f - s)
        val wBlack = 1f - v
        val verts = vertices(hueDeg, cx, cy, radius)
        val x = wHue * verts.hueX + wWhite * verts.whiteX + wBlack * verts.blackX
        val y = wHue * verts.hueY + wWhite * verts.whiteY + wBlack * verts.blackY
        return x to y
    }
}

/**
 * Polar HSV mapping for a continuous Color Circle (Disc):
 * - Angle around center = Hue [0..360)
 * - Radial distance = Saturation [0..1]
 */
object ColorCircleMapping {
    fun touchToHueSat(dx: Float, dy: Float, radius: Float): Pair<Float, Float> {
        val r = radius.coerceAtLeast(1f)
        var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        if (angle < 0f) angle += 360f
        val sat = (hypot(dx, dy) / r).coerceIn(0f, 1f)
        return angle to sat
    }

    fun hueSatToOffset(hueDeg: Float, saturation: Float, cx: Float, cy: Float, radius: Float): Pair<Float, Float> {
        val s = saturation.coerceIn(0f, 1f)
        val rad = Math.toRadians(hueDeg.toDouble())
        val x = cx + radius * s * cos(rad).toFloat()
        val y = cy + radius * s * sin(rad).toFloat()
        return x to y
    }
}

/**
 * HSL-mapped Diamond inside a Hue ring:
 * - Top (0, -1): Pure White (S=0, V=1)
 * - Bottom (0, +1): Pure Black (S=0, V=0)
 * - Left (-1, 0): 50% Mid-Gray (S=0, V=0.5)
 * - Right (+1, 0): Pure Vivid Hue (S=1, V=1)
 */
object ColorDiamondMapping {
    fun clampToDiamond(nx: Float, ny: Float): Pair<Float, Float> {
        if (abs(nx) + abs(ny) <= 1f) return nx to ny
        // Project onto the nearest of the 4 diamond edges: |x| + |y| = 1
        val edges = arrayOf(
            floatArrayOf(0f, -1f, 1f, 0f),
            floatArrayOf(1f, 0f, 0f, 1f),
            floatArrayOf(0f, 1f, -1f, 0f),
            floatArrayOf(-1f, 0f, 0f, -1f)
        )
        var bestX = 0f
        var bestY = 0f
        var bestDistSq = Float.MAX_VALUE
        for (e in edges) {
            val ax = e[0]
            val ay = e[1]
            val bx = e[2]
            val by = e[3]
            val abx = bx - ax
            val aby = by - ay
            val lenSq = abx * abx + aby * aby
            val t = (((nx - ax) * abx + (ny - ay) * aby) / lenSq).coerceIn(0f, 1f)
            val px = ax + t * abx
            val py = ay + t * aby
            val dSq = (nx - px) * (nx - px) + (ny - py) * (ny - py)
            if (dSq < bestDistSq) {
                bestDistSq = dSq
                bestX = px
                bestY = py
            }
        }
        return bestX to bestY
    }

    fun touchToSv(nx: Float, ny: Float): Pair<Float, Float> {
        val (cx, cy) = clampToDiamond(nx, ny)
        val lightness = ((1f - cy) * 0.5f).coerceIn(0f, 1f)
        val halfSpan = 1f - abs(cy)
        val sHsl = if (halfSpan > 1e-4f) {
            ((cx / halfSpan + 1f) * 0.5f).coerceIn(0f, 1f)
        } else {
            0f
        }
        val vHsv = (lightness + sHsl * min(lightness, 1f - lightness)).coerceIn(0f, 1f)
        val sHsv = if (vHsv > 1e-4f) {
            (2f * (1f - lightness / vHsv)).coerceIn(0f, 1f)
        } else {
            0f
        }
        return sHsv to vHsv
    }

    fun svToDiamond(saturation: Float, value: Float): Pair<Float, Float> {
        val sHsv = saturation.coerceIn(0f, 1f)
        val vHsv = value.coerceIn(0f, 1f)
        val lightness = (vHsv * (1f - sHsv * 0.5f)).coerceIn(0f, 1f)
        val denom = min(lightness, 1f - lightness)
        val sHsl = if (denom > 1e-4f) {
            ((vHsv - lightness) / denom).coerceIn(0f, 1f)
        } else {
            0f
        }
        val ny = (1f - 2f * lightness).coerceIn(-1f, 1f)
        val nx = ((2f * sHsl - 1f) * (1f - abs(ny))).coerceIn(-1f, 1f)
        return nx to ny
    }
}

/**
 * Honeycomb Hexagonal Color Grid (61 cells across 4 concentric rings):
 * - Center cell (0, 0): Neutral (S=0)
 * - Outer rings 1..4: Stepped saturation (0.25..1.0) and angular hue
 */
object ColorHexagonMapping {
    const val RINGS = 4
    private val SQRT3 = sqrt(3f)

    data class HexCell(
        val q: Int,
        val r: Int,
        val normX: Float,
        val normY: Float,
        val ringDist: Int,
        val hueDeg: Float,
        val saturation: Float
    )

    val cells: List<HexCell> = buildList {
        val maxSpan = 4.5f * SQRT3
        for (q in -RINGS..RINGS) {
            val rMin = max(-RINGS, -q - RINGS)
            val rMax = min(RINGS, -q + RINGS)
            for (r in rMin..rMax) {
                val ringDist = max(abs(q), max(abs(r), abs(-q - r)))
                val nx = (SQRT3 * (q + r * 0.5f)) / maxSpan
                val ny = (1.5f * r) / maxSpan
                var angle = Math.toDegrees(atan2(ny.toDouble(), nx.toDouble())).toFloat()
                if (angle < 0f) angle += 360f
                val sat = if (ringDist == 0) 0f else (ringDist.toFloat() / RINGS.toFloat())
                add(
                    HexCell(
                        q = q,
                        r = r,
                        normX = nx,
                        normY = ny,
                        ringDist = ringDist,
                        hueDeg = if (ringDist == 0) 0f else angle,
                        saturation = sat
                    )
                )
            }
        }
    }

    val cellRadiusFraction: Float = 1f / (4.5f * SQRT3)

    fun findNearestCell(dx: Float, dy: Float, maxRadius: Float): HexCell {
        val r = maxRadius.coerceAtLeast(1f)
        val nx = dx / r
        val ny = dy / r
        var best = cells.first()
        var bestDistSq = Float.MAX_VALUE
        for (cell in cells) {
            val ddx = nx - cell.normX
            val ddy = ny - cell.normY
            val distSq = ddx * ddx + ddy * ddy
            if (distSq < bestDistSq) {
                bestDistSq = distSq
                best = cell
            }
        }
        return best
    }

    fun findCellForHueSat(hueDeg: Float, saturation: Float): HexCell {
        if (saturation < 0.125f) return cells.first { it.ringDist == 0 }
        val rad = Math.toRadians(hueDeg.toDouble())
        val targetDist = (saturation.coerceIn(0f, 1f) * 4f * SQRT3) / (4.5f * SQRT3)
        val tx = targetDist * cos(rad).toFloat()
        val ty = targetDist * sin(rad).toFloat()
        return findNearestCell(tx, ty, 1f)
    }
}
