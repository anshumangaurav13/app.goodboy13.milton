package app.goodboy13.milton.ui.components

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

data class LinearRgb(val r: Float, val g: Float, val b: Float)

data class Oklab(val l: Float, val a: Float, val b: Float)

data class Oklch(val l: Float, val c: Float, val hDeg: Float)

data class GamutCusp(val l: Float, val c: Float)

/**
 * Pure-Kotlin OKLab / OKLCH color space conversions and exact sRGB gamut math
 * following Björn Ottosson's D65 reference definitions.
 */
object OklabColorSpace {
    /** Symmetric range for OKLab a and b axes covering all of sRGB (a ∈ [-0.234, +0.275], b ∈ [-0.312, +0.199]). */
    const val OKLAB_AB_BOUND = 0.32f
    const val EPS_CHROMA = 1e-4f
    private const val GAMUT_BISECTION_ITERS = 18

    private const val TWO_PI_RAD = 2.0 * PI

    fun normalizeHueDeg(hDeg: Float): Float {
        if (!hDeg.isFinite()) return 0f
        var h = hDeg % 360f
        if (h < 0f) h += 360f
        return h
    }

    fun srgbToLinear(c: Float): Float {
        val x = c.coerceIn(0f, 1f)
        return if (x <= 0.04045f) {
            x / 12.92f
        } else {
            ((x + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
        }
    }

    fun linearToSrgb(c: Float): Float {
        val x = c.coerceIn(0f, 1f)
        return if (x <= 0.0031308f) {
            12.92f * x
        } else {
            (1.055 * x.toDouble().pow(1.0 / 2.4) - 0.055).toFloat()
        }
    }

    fun linearSrgbToOklab(r: Float, g: Float, b: Float): Oklab {
        val l = 0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b
        val m = 0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b
        val s = 0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b

        val l_ = cbrt(l)
        val m_ = cbrt(m)
        val s_ = cbrt(s)

        return Oklab(
            l = 0.2104542553f * l_ + 0.7936177850f * m_ - 0.0040720468f * s_,
            a = 1.9779984951f * l_ - 2.4285922050f * m_ + 0.4505937099f * s_,
            b = 0.0259040371f * l_ + 0.7827717662f * m_ - 0.8086757660f * s_
        )
    }

    fun oklabToLinearSrgb(l: Float, a: Float, b: Float): LinearRgb {
        val l_ = l + 0.3963377774f * a + 0.2158037573f * b
        val m_ = l - 0.1055613458f * a - 0.0638541728f * b
        val s_ = l - 0.0894841775f * a - 1.2914855480f * b

        val l3 = l_ * l_ * l_
        val m3 = m_ * m_ * m_
        val s3 = s_ * s_ * s_

        return LinearRgb(
            r = 4.0767416621f * l3 - 3.3077115913f * m3 + 0.2309699292f * s3,
            g = -1.2684380046f * l3 + 2.6097574011f * m3 - 0.3413193965f * s3,
            b = -0.0041960863f * l3 - 0.7034186147f * m3 + 1.7076147010f * s3
        )
    }

    fun isInLinearSrgbGamut(rgb: LinearRgb, eps: Float = 1e-5f): Boolean {
        return rgb.r >= -eps && rgb.r <= 1f + eps &&
            rgb.g >= -eps && rgb.g <= 1f + eps &&
            rgb.b >= -eps && rgb.b <= 1f + eps
    }

    fun oklabToOklch(lab: Oklab, fallbackHueDeg: Float = 0f): Oklch {
        val c = hypot(lab.a, lab.b)
        val h = if (c > EPS_CHROMA) {
            normalizeHueDeg(Math.toDegrees(atan2(lab.b.toDouble(), lab.a.toDouble())).toFloat())
        } else {
            normalizeHueDeg(fallbackHueDeg)
        }
        return Oklch(l = lab.l.coerceIn(0f, 1f), c = c.coerceAtLeast(0f), hDeg = h)
    }

    fun oklchToOklab(lch: Oklch): Oklab {
        val rad = Math.toRadians(normalizeHueDeg(lch.hDeg).toDouble())
        val c = lch.c.coerceAtLeast(0f)
        return Oklab(
            l = lch.l.coerceIn(0f, 1f),
            a = c * cos(rad).toFloat(),
            b = c * sin(rad).toFloat()
        )
    }

    fun rgbIntToOklab(argb: Int): Oklab {
        val r = srgbToLinear(((argb ushr 16) and 0xFF) / 255f)
        val g = srgbToLinear(((argb ushr 8) and 0xFF) / 255f)
        val b = srgbToLinear((argb and 0xFF) / 255f)
        return linearSrgbToOklab(r, g, b)
    }

    fun rgbIntToOklch(argb: Int, fallbackHueDeg: Float = 0f): Oklch {
        return oklabToOklch(rgbIntToOklab(argb), fallbackHueDeg = fallbackHueDeg)
    }

    fun linearSrgbToRgbInt(rgb: LinearRgb): Int {
        val r = (linearToSrgb(rgb.r) * 255f).roundToInt().coerceIn(0, 255)
        val g = (linearToSrgb(rgb.g) * 255f).roundToInt().coerceIn(0, 255)
        val b = (linearToSrgb(rgb.b) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Converts OKLCH to an in-gamut ARGB sRGB int by clipping chroma along
     * constant perceptual lightness L and hue hDeg.
     */
    fun oklchToRgbInt(l: Float, c: Float, hDeg: Float): Int {
        val clampedL = l.coerceIn(0f, 1f)
        if (clampedL <= 1e-5f) return 0xFF000000.toInt()
        if (clampedL >= 1f - 1e-5f) return 0xFFFFFFFF.toInt()
        val normH = normalizeHueDeg(hDeg)
        val rad = Math.toRadians(normH.toDouble())
        val aUnit = cos(rad).toFloat()
        val bUnit = sin(rad).toFloat()
        val reqC = c.coerceAtLeast(0f)
        val direct = oklabToLinearSrgb(clampedL, reqC * aUnit, reqC * bUnit)
        if (isInLinearSrgbGamut(direct, eps = 1e-4f)) {
            return linearSrgbToRgbInt(direct)
        }
        val maxC = maxChromaAtLightness(clampedL, aUnit, bUnit)
        val mappedC = reqC.coerceAtMost(maxC)
        return linearSrgbToRgbInt(oklabToLinearSrgb(clampedL, mappedC * aUnit, mappedC * bUnit))
    }

    fun oklchToRgbInt(lch: Oklch): Int = oklchToRgbInt(lch.l, lch.c, lch.hDeg)

    fun oklabToRgbInt(lab: Oklab): Int = oklchToRgbInt(oklabToOklch(lab))

    /**
     * Clips (a, b) radially onto the sRGB gamut boundary at fixed perceptual lightness [l].
     * Preserves lightness and hue angle while pulling out-of-gamut points onto the edge.
     */
    fun clampAbToGamut(l: Float, a: Float, b: Float): Pair<Float, Float> {
        val clampedL = l.coerceIn(0f, 1f)
        if (clampedL <= EPS_CHROMA || clampedL >= 1f - EPS_CHROMA) return 0f to 0f
        val c = hypot(a, b)
        if (c <= EPS_CHROMA) return a to b
        val aUnit = a / c
        val bUnit = b / c
        val maxC = maxChromaAtLightness(clampedL, aUnit, bUnit)
        return if (c <= maxC) {
            a to b
        } else {
            (aUnit * maxC) to (bUnit * maxC)
        }
    }

    /**
     * Computes maximum saturation S = C / L where the channel hits 0 for
     * unit chromaticity vector (aUnit, bUnit), using Björn Ottosson's fitted
     * quadratic + Halley/Newton refinement.
     */
    fun computeMaxSaturation(aUnit: Float, bUnit: Float): Float {
        val k0: Float
        val k1: Float
        val k2: Float
        val k3: Float
        val k4: Float
        val wl: Float
        val wm: Float
        val ws: Float

        if (-1.88170328f * aUnit - 0.80936493f * bUnit > 1f) {
            // Red hits 0 first
            k0 = 1.19086277f; k1 = 1.76576728f; k2 = 0.59662641f; k3 = 0.75515197f; k4 = 0.56771245f
            wl = 4.0767416621f; wm = -3.3077115913f; ws = 0.2309699292f
        } else if (1.81444104f * aUnit - 1.19445276f * bUnit > 1f) {
            // Green hits 0 first
            k0 = 0.73956515f; k1 = -0.45954404f; k2 = 0.08285427f; k3 = 0.12541070f; k4 = 0.14503204f
            wl = -1.2684380046f; wm = 2.6097574011f; ws = -0.3413193965f
        } else {
            // Blue hits 0 first
            k0 = 1.35733652f; k1 = -0.00915799f; k2 = -1.15130210f; k3 = -0.50559606f; k4 = 0.00692167f
            wl = -0.0041960863f; wm = -0.7034186147f; ws = 1.7076147010f
        }

        var sat = k0 + k1 * aUnit + k2 * bUnit + k3 * aUnit * aUnit + k4 * aUnit * bUnit

        val kl = 0.3963377774f * aUnit + 0.2158037573f * bUnit
        val km = -0.1055613458f * aUnit - 0.0638541728f * bUnit
        val ks = -0.0894841775f * aUnit - 1.2914855480f * bUnit

        // Two Newton iterations drive boundary error below 1e-6.
        repeat(2) {
            val l_ = 1f + sat * kl
            val m_ = 1f + sat * km
            val s_ = 1f + sat * ks

            val l = l_ * l_ * l_
            val m = m_ * m_ * m_
            val s = s_ * s_ * s_

            val f = wl * l + wm * m + ws * s
            val fDer = 3f * (wl * kl * l_ * l_ + wm * km * m_ * m_ + ws * ks * s_ * s_)
            if (kotlin.math.abs(fDer) > 1e-7f) {
                sat -= f / fDer
            }
        }
        return sat.coerceAtLeast(0f)
    }

    /**
     * Exact sRGB gamut cusp (maximum chroma and its lightness) for unit hue direction (aUnit, bUnit).
     */
    fun findCusp(aUnit: Float, bUnit: Float): GamutCusp {
        val sat = computeMaxSaturation(aUnit, bUnit)
        val rgbAt1 = oklabToLinearSrgb(1f, sat * aUnit, sat * bUnit)
        val maxChannel = max(rgbAt1.r, max(rgbAt1.g, rgbAt1.b)).coerceAtLeast(1e-6f)
        val lCusp = cbrt(1f / maxChannel)
        val cCusp = lCusp * sat
        return GamutCusp(l = lCusp, c = cCusp)
    }

    fun findCuspForHue(hDeg: Float): GamutCusp {
        val rad = Math.toRadians(normalizeHueDeg(hDeg).toDouble())
        return findCusp(cos(rad).toFloat(), sin(rad).toFloat())
    }

    /**
     * Exact maximum in-gamut sRGB chroma at lightness L ∈ [0, 1] along unit hue (aUnit, bUnit).
     *
     * - For L <= cusp.l, the lower sRGB boundary (min(r,g,b) == 0) is an exact straight ray
     *   from (0, 0) to (cusp.l, cusp.c) because OKLab is homogeneous of degree 1 in cbrt(RGB).
     *   Using this closed form also avoids the slight inward bow near pure blue where constant-L
     *   bisection would otherwise stop short of #0000FF.
     * - For L > cusp.l, the upper sRGB boundary (max(r,g,b) == 1) is solved by bisection on
     *   [0, cusp.c] to < 2e-6 error.
     */
    fun maxChromaAtLightness(
        l: Float,
        aUnit: Float,
        bUnit: Float,
        cusp: GamutCusp = findCusp(aUnit, bUnit)
    ): Float {
        if (l <= 0f || l >= 1f) return 0f
        if (l <= cusp.l) {
            return if (cusp.l > EPS_CHROMA) (cusp.c * (l / cusp.l)).coerceAtLeast(0f) else 0f
        }
        var lo = 0f
        var hi = cusp.c
        repeat(GAMUT_BISECTION_ITERS) {
            val mid = (lo + hi) * 0.5f
            val rgb = oklabToLinearSrgb(l, mid * aUnit, mid * bUnit)
            if (rgb.r <= 1f && rgb.g <= 1f && rgb.b <= 1f) {
                lo = mid
            } else {
                hi = mid
            }
        }
        return lo
    }

    fun maxChromaAtLightness(l: Float, hDeg: Float): Float {
        val rad = Math.toRadians(normalizeHueDeg(hDeg).toDouble())
        return maxChromaAtLightness(l, cos(rad).toFloat(), sin(rad).toFloat())
    }

    /**
     * Returns the full-vividness cusp ARGB color for a given OKLCH hue angle.
     * Used to build the perceptually uniform outer hue ring.
     */
    fun cuspColorRgbInt(hDeg: Float): Int {
        val rad = Math.toRadians(normalizeHueDeg(hDeg).toDouble())
        val aUnit = cos(rad).toFloat()
        val bUnit = sin(rad).toFloat()
        val cusp = findCusp(aUnit, bUnit)
        return linearSrgbToRgbInt(oklabToLinearSrgb(cusp.l, cusp.c * aUnit, cusp.c * bUnit))
    }

    /**
     * Precomputed sweep gradient stops around 0..360° in OKLCH hue angle.
     */
    fun hueRingStops(stopCount: Int = 24): List<Int> {
        val n = stopCount.coerceAtLeast(6)
        return List(n + 1) { i ->
            val h = (i.toFloat() / n.toFloat()) * 360f
            cuspColorRgbInt(h)
        }
    }

    /**
     * Shortest-arc helper for converting an angle in radians to [0, 360).
     */
    fun angleRadToHueDeg(dy: Float, dx: Float): Float {
        val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        return normalizeHueDeg(deg)
    }

    /**
     * Linearly interpolates a hue angle along the circle for smooth sliders.
     */
    fun hueDegToRad(hDeg: Float): Double {
        return (normalizeHueDeg(hDeg).toDouble() / 360.0) * TWO_PI_RAD
    }
}

/**
 * Coordinate mapping for the true OKLab a × b chromaticity square at fixed lightness L:
 * - Horizontal axis: nx = 0 -> a = -OKLAB_AB_BOUND (green), nx = 1 -> a = +OKLAB_AB_BOUND (red)
 * - Vertical axis:   ny = 0 -> b = +OKLAB_AB_BOUND (yellow), ny = 1 -> b = -OKLAB_AB_BOUND (blue)
 * - Center (0.5, 0.5): neutral gray (a = 0, b = 0)
 *
 * Out-of-gamut touches clamp radially along constant L and hue angle onto the sRGB boundary.
 */
object ColorOklabAbMapping {
    fun touchToAb(nx: Float, ny: Float, l: Float): Pair<Float, Float> {
        val rawA = (nx.coerceIn(0f, 1f) * 2f - 1f) * OklabColorSpace.OKLAB_AB_BOUND
        val rawB = (1f - ny.coerceIn(0f, 1f) * 2f) * OklabColorSpace.OKLAB_AB_BOUND
        return OklabColorSpace.clampAbToGamut(l, rawA, rawB)
    }

    fun abToCoordinates(l: Float, a: Float, b: Float): Pair<Float, Float> {
        val (clampedA, clampedB) = OklabColorSpace.clampAbToGamut(l, a, b)
        val nx = ((clampedA / OklabColorSpace.OKLAB_AB_BOUND) + 1f) * 0.5f
        val ny = (1f - (clampedB / OklabColorSpace.OKLAB_AB_BOUND)) * 0.5f
        return nx.coerceIn(0f, 1f) to ny.coerceIn(0f, 1f)
    }
}

/**
 * Coordinate mapping for the OKLCH C × L gamut-slice square at fixed hue H:
 * - Vertical axis: ny = 0 -> White (L = 1.0), ny = 1 -> Black (L = 0.0)
 * - Horizontal axis: nx = 0 -> Neutral gray (C = 0), nx = 1 -> Hue cusp chroma (C = cusp.c)
 *
 * Out-of-gamut touches clamp cleanly along constant lightness L so dragging the right edge
 * rides the exact sRGB gamut curve.
 */
object ColorOklchMapping {
    fun touchToLc(nx: Float, ny: Float, hDeg: Float): Pair<Float, Float> {
        val l = (1f - ny.coerceIn(0f, 1f)).coerceIn(0f, 1f)
        val rad = Math.toRadians(OklabColorSpace.normalizeHueDeg(hDeg).toDouble())
        val aUnit = cos(rad).toFloat()
        val bUnit = sin(rad).toFloat()
        val cusp = OklabColorSpace.findCusp(aUnit, bUnit)
        val maxCAtL = OklabColorSpace.maxChromaAtLightness(l, aUnit, bUnit, cusp = cusp)
        val rawC = nx.coerceIn(0f, 1f) * cusp.c
        val c = rawC.coerceIn(0f, maxCAtL)
        return l to c
    }

    fun lcToCoordinates(l: Float, c: Float, hDeg: Float): Pair<Float, Float> {
        val clampedL = l.coerceIn(0f, 1f)
        val rad = Math.toRadians(OklabColorSpace.normalizeHueDeg(hDeg).toDouble())
        val aUnit = cos(rad).toFloat()
        val bUnit = sin(rad).toFloat()
        val cusp = OklabColorSpace.findCusp(aUnit, bUnit)
        val maxCAtL = OklabColorSpace.maxChromaAtLightness(clampedL, aUnit, bUnit, cusp = cusp)
        val effC = c.coerceIn(0f, maxCAtL)
        val nx = if (cusp.c > OklabColorSpace.EPS_CHROMA) {
            (effC / cusp.c).coerceIn(0f, 1f)
        } else {
            0f
        }
        val ny = (1f - clampedL).coerceIn(0f, 1f)
        return nx to ny
    }
}
