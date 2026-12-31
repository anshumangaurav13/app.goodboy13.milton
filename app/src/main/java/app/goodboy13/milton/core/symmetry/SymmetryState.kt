package app.goodboy13.milton.core.symmetry

import app.goodboy13.milton.core.brush.TipRotation
import app.goodboy13.milton.core.memory.NativeDabRingBuffer
import app.goodboy13.milton.core.model.Vec2
import org.json.JSONObject

enum class SymmetryMode {
    OFF,
    VERTICAL,
    HORIZONTAL
}

data class SymmetryState(
    val mode: SymmetryMode = SymmetryMode.OFF,
    val axisWorld: Float = 0f,
    val isEditingAxis: Boolean = false
) {
    val isActive: Boolean get() = mode != SymmetryMode.OFF

    fun sanitized(): SymmetryState = copy(
        axisWorld = if (axisWorld.isFinite()) axisWorld else 0f,
        isEditingAxis = isEditingAxis && mode != SymmetryMode.OFF
    )

    fun toJson(): JSONObject = JSONObject()
        .put("mode", mode.name)
        .put("axisWorld", axisWorld.toDouble())

    companion object {
        fun fromJson(obj: JSONObject?): SymmetryState {
            if (obj == null) return SymmetryState()
            val modeName = obj.optString("mode", SymmetryMode.OFF.name)
            val mode = SymmetryMode.entries.firstOrNull { it.name == modeName } ?: SymmetryMode.OFF
            val axis = obj.optDouble("axisWorld", 0.0).toFloat()
            return SymmetryState(
                mode = mode,
                axisWorld = if (axis.isFinite()) axis else 0f,
                isEditingAxis = false
            )
        }
    }
}

/**
 * Pure world-space mirror transforms for symmetry strokes and axis projection.
 * Works identically across negative coordinates, rotated views, flipped views, and axis crossings.
 */
object SymmetryMath {
    fun mirrorPoint(x: Float, y: Float, mode: SymmetryMode, axisWorld: Float): Vec2 = when (mode) {
        SymmetryMode.OFF -> Vec2(x, y)
        SymmetryMode.VERTICAL -> Vec2(2f * axisWorld - x, y)
        SymmetryMode.HORIZONTAL -> Vec2(x, 2f * axisWorld - y)
    }

    fun mirrorDirection(dirX: Float, dirY: Float, mode: SymmetryMode): Vec2 = when (mode) {
        SymmetryMode.OFF -> Vec2(dirX, dirY)
        SymmetryMode.VERTICAL -> Vec2(-dirX, dirY)
        SymmetryMode.HORIZONTAL -> Vec2(dirX, -dirY)
    }

    fun mirrorBrushMode(brushMode: Int, mode: SymmetryMode): Int {
        if (mode == SymmetryMode.OFF) return brushMode
        val base = brushMode and 0xFFFF
        val degrees = TipRotation.fromMode(brushMode)
        val mirrored = when (mode) {
            SymmetryMode.VERTICAL -> (180f - degrees).mod(360f)
            SymmetryMode.HORIZONTAL -> (-degrees).mod(360f)
            SymmetryMode.OFF -> degrees
        }
        return base or (TipRotation.encode(mirrored) shl 16)
    }

    /**
     * Appends mirrored copies of `[startHead, startHead + primaryCount)` into [ringBuffer].
     * Returns the number of mirrored dabs appended.
     */
    fun appendMirroredDabs(
        ringBuffer: NativeDabRingBuffer,
        startHead: Long,
        primaryCount: Int,
        state: SymmetryState
    ): Int {
        if (!state.isActive || primaryCount <= 0) return 0
        val mode = state.mode
        val axis = state.axisWorld
        for (i in 0 until primaryCount) {
            val slot = ringBuffer.slotOf(startHead + i)
            val x = ringBuffer.getXBySlot(slot)
            val y = ringBuffer.getYBySlot(slot)
            val mx = if (mode == SymmetryMode.VERTICAL) 2f * axis - x else x
            val my = if (mode == SymmetryMode.HORIZONTAL) 2f * axis - y else y
            val dirX = ringBuffer.getDirXBySlot(slot)
            val dirY = ringBuffer.getDirYBySlot(slot)
            val mDirX = if (mode == SymmetryMode.VERTICAL) -dirX else dirX
            val mDirY = if (mode == SymmetryMode.HORIZONTAL) -dirY else dirY
            val mMode = mirrorBrushMode(ringBuffer.getBrushModeBySlot(slot), mode)

            ringBuffer.pushDab(
                x = mx,
                y = my,
                radius = ringBuffer.getRadiusBySlot(slot),
                alpha = ringBuffer.getAlphaBySlot(slot),
                colorRgb = ringBuffer.getColorRgbBySlot(slot),
                hardness = ringBuffer.getHardnessBySlot(slot),
                brushMode = mMode,
                pressure = ringBuffer.getPressureBySlot(slot),
                tilt = ringBuffer.getTiltBySlot(slot),
                isEraser = ringBuffer.isEraserBySlot(slot),
                flow = ringBuffer.getFlowBySlot(slot),
                arcLength = ringBuffer.getArcLengthBySlot(slot),
                skipFactor = ringBuffer.getSkipFactorBySlot(slot),
                poolFactor = ringBuffer.getPoolFactorBySlot(slot),
                dirX = mDirX,
                dirY = mDirY
            )
        }
        return primaryCount
    }
}
