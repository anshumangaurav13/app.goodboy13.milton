package app.goodboy13.milton.ui.components

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class HsvColor(val hDeg: Float, val s: Float, val v: Float)

data class HslColor(val hDeg: Float, val s: Float, val l: Float)

/**
 * Pure-Kotlin HSV and HSL conversions with zero Android framework dependencies.
 */
object HslHsvColorSpace {
    private const val EPS_SAT = 1e-4f

    fun hsvToRgbInt(hDeg: Float, s: Float, v: Float): Int {
        val h = OklabColorSpace.normalizeHueDeg(hDeg)
        val sat = s.coerceIn(0f, 1f)
        val valC = v.coerceIn(0f, 1f)
        val c = valC * sat
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = valC - c
        val (r1, g1, b1) = hueSectorRgb(h, c, x)
        return packRgb(r1 + m, g1 + m, b1 + m)
    }

    fun rgbIntToHsv(argb: Int, fallbackHueDeg: Float = 0f): HsvColor {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val s = if (maxC > EPS_SAT) delta / maxC else 0f
        val h = if (delta > EPS_SAT) computeHueDeg(r, g, b, maxC, delta) else OklabColorSpace.normalizeHueDeg(fallbackHueDeg)
        return HsvColor(hDeg = h, s = s.coerceIn(0f, 1f), v = maxC.coerceIn(0f, 1f))
    }

    fun hslToRgbInt(hDeg: Float, s: Float, l: Float): Int {
        val h = OklabColorSpace.normalizeHueDeg(hDeg)
        val sat = s.coerceIn(0f, 1f)
        val light = l.coerceIn(0f, 1f)
        val c = (1f - abs(2f * light - 1f)) * sat
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = light - c * 0.5f
        val (r1, g1, b1) = hueSectorRgb(h, c, x)
        return packRgb(r1 + m, g1 + m, b1 + m)
    }

    fun rgbIntToHsl(argb: Int, fallbackHueDeg: Float = 0f): HslColor {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val l = (maxC + minC) * 0.5f
        val s = if (delta > EPS_SAT) {
            delta / (1f - abs(2f * l - 1f)).coerceAtLeast(EPS_SAT)
        } else {
            0f
        }
        val h = if (delta > EPS_SAT) computeHueDeg(r, g, b, maxC, delta) else OklabColorSpace.normalizeHueDeg(fallbackHueDeg)
        return HslColor(hDeg = h, s = s.coerceIn(0f, 1f), l = l.coerceIn(0f, 1f))
    }

    private fun computeHueDeg(r: Float, g: Float, b: Float, maxC: Float, delta: Float): Float {
        val raw = when (maxC) {
            r -> ((g - b) / delta) % 6f
            g -> (b - r) / delta + 2f
            else -> (r - g) / delta + 4f
        }
        return OklabColorSpace.normalizeHueDeg(raw * 60f)
    }

    private fun hueSectorRgb(hDeg: Float, c: Float, x: Float): Triple<Float, Float, Float> = when {
        hDeg < 60f -> Triple(c, x, 0f)
        hDeg < 120f -> Triple(x, c, 0f)
        hDeg < 180f -> Triple(0f, c, x)
        hDeg < 240f -> Triple(0f, x, c)
        hDeg < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }

    private fun packRgb(r: Float, g: Float, b: Float): Int {
        val ri = (r.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val gi = (g.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val bi = (b.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
    }
}
