package app.goodboy13.milton.core.layer

import kotlin.math.roundToInt

/**
 * Pure stacking-order rules for Clipping Masks and Layer Groups, shared identically by
 * live GL canvas, thumbnails, offscreen export, CPU export, timelapse, eyedropper, and merge down.
 *
 * Clipping Mask semantics:
 * - A clipping mask layer clips against the nearest non-clipping layer strictly below it in stack order.
 * - Multiple consecutive clipping layers above one base all share that same base layer's alpha.
 * - Missing base (no non-clipping layer below): layer renders unclipped (normal) and UI shows a warning state.
 * - Hidden base (`!base.isVisible` or group hidden): entire clipped stack hides (effective opacity 0).
 * - Reorder / delete base: resolved dynamically from current order — no dangling base references.
 */
object LayerCompositing {
    fun effectiveOpacity(layer: Layer, groups: Map<Long, LayerGroup>): Float {
        if (!layer.isVisible) return 0f
        val gId = layer.groupId ?: return layer.opacity.coerceIn(0f, 1f)
        val group = groups[gId] ?: return layer.opacity.coerceIn(0f, 1f)
        if (!group.isVisible) return 0f
        return (layer.opacity * group.opacity).coerceIn(0f, 1f)
    }

    fun effectiveOpacity(
        isVisible: Boolean,
        opacity: Float,
        groupVisible: Boolean = true,
        groupOpacity: Float = 1f
    ): Float {
        if (!isVisible || !groupVisible) return 0f
        return (opacity * groupOpacity).coerceIn(0f, 1f)
    }

    /**
     * Returns the index of the base layer for [layers][layerIndex], or `null` if [layers][layerIndex]
     * is not a clipping mask OR has no non-clipping base layer below it.
     */
    fun resolveBaseIndex(layers: List<Layer>, layerIndex: Int): Int? {
        if (layerIndex !in layers.indices) return null
        if (!layers[layerIndex].isClippingMask) return null
        for (i in layerIndex - 1 downTo 0) {
            if (!layers[i].isClippingMask) return i
        }
        return null
    }

    fun resolveBaseIndexFromFlags(isClippingMaskFlags: List<Boolean>, layerIndex: Int): Int? {
        if (layerIndex !in isClippingMaskFlags.indices) return null
        if (!isClippingMaskFlags[layerIndex]) return null
        for (i in layerIndex - 1 downTo 0) {
            if (!isClippingMaskFlags[i]) return i
        }
        return null
    }

    /**
     * Groups bottom-to-top layers into rendering units so each base + its consecutive clipping masks
     * composite together into an isolated group buffer using Porter-Duff `SRC_ATOP`.
     */
    data class RenderRun(
        val baseIndex: Int,
        val clippedIndices: List<Int>
    )

    fun buildRenderRuns(isClippingMaskFlags: List<Boolean>): List<RenderRun> {
        val runs = mutableListOf<RenderRun>()
        var i = 0
        while (i < isClippingMaskFlags.size) {
            if (isClippingMaskFlags[i]) {
                // Missing base above index 0 or only clipping masks beneath -> render unclipped.
                runs.add(RenderRun(baseIndex = i, clippedIndices = emptyList()))
                i++
                continue
            }
            val clipped = mutableListOf<Int>()
            var j = i + 1
            while (j < isClippingMaskFlags.size && isClippingMaskFlags[j]) {
                clipped.add(j)
                j++
            }
            runs.add(RenderRun(baseIndex = i, clippedIndices = clipped))
            i = j
        }
        return runs
    }

    fun needsCompositeGroupPass(layers: List<Layer>, groups: Map<Long, LayerGroup>): Boolean {
        if (layers.any { it.isClippingMask }) return true
        return groups.values.any { !it.isVisible || it.opacity < 0.999f }
    }

    /**
     * CPU reference SrcAtop composite for premultiplied RGBA8 tiles (used in merge-down and tests).
     * Mirrors GL `glBlendFuncSeparate(GL_DST_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE)`.
     */
    fun compositePremulSrcAtop(
        dstRgba: ByteArray,
        srcRgba: ByteArray,
        dstOpacity: Float,
        srcOpacity: Float
    ) {
        val dScale = dstOpacity.coerceIn(0f, 1f)
        val sScale = srcOpacity.coerceIn(0f, 1f)
        val count = minOf(dstRgba.size, srcRgba.size) / 4
        for (i in 0 until count) {
            val base = i * 4
            val da = ((dstRgba[base + 3].toInt() and 0xFF) / 255f) * dScale
            val dr = ((dstRgba[base].toInt() and 0xFF) / 255f) * dScale
            val dg = ((dstRgba[base + 1].toInt() and 0xFF) / 255f) * dScale
            val db = ((dstRgba[base + 2].toInt() and 0xFF) / 255f) * dScale

            val sa = ((srcRgba[base + 3].toInt() and 0xFF) / 255f) * sScale
            val sr = ((srcRgba[base].toInt() and 0xFF) / 255f) * sScale
            val sg = ((srcRgba[base + 1].toInt() and 0xFF) / 255f) * sScale
            val sb = ((srcRgba[base + 2].toInt() and 0xFF) / 255f) * sScale

            val invSa = 1f - sa
            val outR = (sr * da + dr * invSa).coerceIn(0f, da)
            val outG = (sg * da + dg * invSa).coerceIn(0f, da)
            val outB = (sb * da + db * invSa).coerceIn(0f, da)

            dstRgba[base] = (outR * 255f).roundToInt().coerceIn(0, 255).toByte()
            dstRgba[base + 1] = (outG * 255f).roundToInt().coerceIn(0, 255).toByte()
            dstRgba[base + 2] = (outB * 255f).roundToInt().coerceIn(0, 255).toByte()
            dstRgba[base + 3] = (da * 255f).roundToInt().coerceIn(0, 255).toByte()
        }
    }
}
