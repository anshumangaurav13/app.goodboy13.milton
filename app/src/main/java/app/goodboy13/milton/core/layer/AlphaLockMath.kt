package app.goodboy13.milton.core.layer

import kotlin.math.roundToInt

/**
 * CPU reference implementation of Milton's per-layer Alpha Lock compositing rules.
 * Mirrors `StrokeCompositeShader.WET_INK_GLSL` (`alphaLock == 1`):
 * - Transparent destination pixels (`dst.a == 0`) remain strictly `(0, 0, 0, 0)`.
 * - Partially or fully opaque destination pixels preserve their exact alpha (`out.a == dst.a`).
 * - Incoming strokes blend inside existing alpha (Porter-Duff SrcAtop) with optional multiply.
 * - Eraser strokes are an explicit no-op when alpha is locked so edge alpha is preserved.
 */
object AlphaLockMath {
    fun compositePremulPixel(
        dstR: Int, dstG: Int, dstB: Int, dstA: Int,
        srcR: Int, srcG: Int, srcB: Int, srcA: Int,
        multiply: Float = 0f
    ): IntArray {
        if (dstA <= 0) return intArrayOf(0, 0, 0, 0)
        if (srcA <= 0) return intArrayOf(dstR, dstG, dstB, dstA)

        val dA = dstA / 255f
        val sA = srcA / 255f
        val dr = (dstR / 255f) / dA
        val dg = (dstG / 255f) / dA
        val db = (dstB / 255f) / dA
        val sr = (srcR / 255f) / sA
        val sg = (srcG / 255f) / sA
        val sb = (srcB / 255f) / sA
        val mult = multiply.coerceIn(0f, 1f)

        val br = sr * (1f - mult) + (dr * sr) * mult
        val bg = sg * (1f - mult) + (dg * sg) * mult
        val bb = sb * (1f - mult) + (db * sb) * mult

        val outR = ((dr * (1f - sA) + br * sA) * dA).coerceIn(0f, dA)
        val outG = ((dg * (1f - sA) + bg * sA) * dA).coerceIn(0f, dA)
        val outB = ((db * (1f - sA) + bb * sA) * dA).coerceIn(0f, dA)

        return intArrayOf(
            (outR * 255f).roundToInt().coerceIn(0, dstA),
            (outG * 255f).roundToInt().coerceIn(0, dstA),
            (outB * 255f).roundToInt().coerceIn(0, dstA),
            dstA
        )
    }

    fun shouldAllowEraser(isAlphaLocked: Boolean): Boolean = !isAlphaLocked
}
