package app.goodboy13.milton.ui.state

import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.brush.TipRotation
import app.goodboy13.milton.core.constants.GraphitePreset
import app.goodboy13.milton.core.model.BezierControlPoints
import kotlin.math.abs

enum class BrushParamKey {
    SIZE,
    OPACITY,
    HARDNESS,
    FLOW,
    SPACING,
    TILT,
    TIP,
    TIP_ROTATION,
    GRAIN_TYPE,
    GRAIN_SCALE,
    GRAIN_DEPTH,
    GRAIN_ROTATION,
    PARTICLE_NOISE,
    PAPER_BITE,
    WETNESS,
    COLOR_MIX,
    IMPASTO,
    MULTIPLY,
    POOLING,
    SKIP,
    JITTER,
    SIZE_CURVE,
    SIZE_VELOCITY_CURVE,
    OPACITY_CURVE,
    OPACITY_VELOCITY_CURVE,
    HARDNESS_CURVE,
    HARDNESS_VELOCITY_CURVE,
    FLOW_CURVE,
    FLOW_VELOCITY_CURVE,
    TILT_CURVE
}

data class BrushDiffState(
    val preset: GraphitePreset?,
    val modifiedKeys: Set<BrushParamKey> = emptySet()
) {
    val isModified: Boolean get() = modifiedKeys.isNotEmpty()
    val modifiedCount: Int get() = modifiedKeys.size
    fun isChanged(key: BrushParamKey): Boolean = key in modifiedKeys
}

/**
 * Pure diff evaluator comparing live Brush Studio values against the selected [GraphitePreset]
 * so the UI can mark changed parameters, offer per-parameter reset, and reset to the preset
 * without mutating or deleting saved custom presets.
 */
object BrushPresetDiff {
    private const val FLOAT_EPS = 0.002f
    private const val SIZE_EPS = 0.05f

    private fun differs(a: Float, b: Float, eps: Float = FLOAT_EPS): Boolean = abs(a - b) > eps

    private fun differs(a: BezierControlPoints, b: BezierControlPoints): Boolean =
        differs(a.cp1x, b.cp1x) || differs(a.cp1y, b.cp1y) ||
            differs(a.cp2x, b.cp2x) || differs(a.cp2y, b.cp2y) ||
            differs(a.minPercent, b.minPercent) || differs(a.maxPercent, b.maxPercent)

    fun compute(
        preset: GraphitePreset?,
        brushSize: Float,
        brushOpacity: Float,
        brushHardness: Float,
        brushFlow: Float,
        brushSpacing: Float,
        brushTilt: Float,
        tip: BrushTip,
        tipRotation: TipRotation,
        grainType: Int,
        grainScale: Float,
        grainDepth: Float,
        grainRotation: Float,
        particleNoise: Float,
        paperBite: Float,
        wetness: Float,
        colorMix: Float,
        impasto: Float,
        multiply: Float,
        pooling: Float,
        skip: Float,
        jitter: Float,
        sizeBezier: BezierControlPoints,
        sizeVelBezier: BezierControlPoints,
        opacityBezier: BezierControlPoints,
        opacityVelBezier: BezierControlPoints,
        hardnessBezier: BezierControlPoints,
        hardnessVelBezier: BezierControlPoints,
        flowBezier: BezierControlPoints,
        flowVelBezier: BezierControlPoints,
        tiltBezier: BezierControlPoints
    ): BrushDiffState {
        if (preset == null) return BrushDiffState(null, emptySet())
        val changed = mutableSetOf<BrushParamKey>()
        if (differs(brushSize, preset.size, SIZE_EPS)) changed += BrushParamKey.SIZE
        if (differs(brushOpacity, preset.opacity)) changed += BrushParamKey.OPACITY
        if (differs(brushHardness, preset.hardness)) changed += BrushParamKey.HARDNESS
        if (differs(brushFlow, preset.flow)) changed += BrushParamKey.FLOW
        if (differs(brushSpacing, preset.spacing)) changed += BrushParamKey.SPACING
        if (differs(brushTilt, preset.tilt)) changed += BrushParamKey.TILT
        if (tip != preset.tip) changed += BrushParamKey.TIP
        if (tipRotation != preset.tipRotation) changed += BrushParamKey.TIP_ROTATION
        if (grainType != preset.grainType) changed += BrushParamKey.GRAIN_TYPE
        if (differs(grainScale, preset.grainScale)) changed += BrushParamKey.GRAIN_SCALE
        if (differs(grainDepth, preset.grainDepth)) changed += BrushParamKey.GRAIN_DEPTH
        if (differs(grainRotation, preset.grainRotation, 0.25f)) changed += BrushParamKey.GRAIN_ROTATION
        if (differs(particleNoise, preset.particleNoise)) changed += BrushParamKey.PARTICLE_NOISE
        if (differs(paperBite, preset.paperBite)) changed += BrushParamKey.PAPER_BITE
        if (differs(wetness, preset.wetness)) changed += BrushParamKey.WETNESS
        if (differs(colorMix, preset.colorMix)) changed += BrushParamKey.COLOR_MIX
        if (differs(impasto, preset.impasto)) changed += BrushParamKey.IMPASTO
        if (differs(multiply, preset.multiply)) changed += BrushParamKey.MULTIPLY
        if (differs(pooling, preset.pooling)) changed += BrushParamKey.POOLING
        if (differs(skip, preset.skip)) changed += BrushParamKey.SKIP
        if (differs(jitter, preset.jitter)) changed += BrushParamKey.JITTER
        if (differs(sizeBezier, preset.sizeBezier)) changed += BrushParamKey.SIZE_CURVE
        if (differs(sizeVelBezier, preset.sizeVelocityBezier)) changed += BrushParamKey.SIZE_VELOCITY_CURVE
        if (differs(opacityBezier, preset.opacityBezier)) changed += BrushParamKey.OPACITY_CURVE
        if (differs(opacityVelBezier, preset.opacityVelocityBezier)) changed += BrushParamKey.OPACITY_VELOCITY_CURVE
        if (differs(hardnessBezier, preset.hardnessBezier)) changed += BrushParamKey.HARDNESS_CURVE
        if (differs(hardnessVelBezier, preset.hardnessVelocityBezier)) changed += BrushParamKey.HARDNESS_VELOCITY_CURVE
        if (differs(flowBezier, preset.flowBezier)) changed += BrushParamKey.FLOW_CURVE
        if (differs(flowVelBezier, preset.flowVelocityBezier)) changed += BrushParamKey.FLOW_VELOCITY_CURVE
        if (differs(tiltBezier, preset.tiltBezier)) changed += BrushParamKey.TILT_CURVE
        return BrushDiffState(preset, changed)
    }
}

/**
 * Remembered Brush Studio layout state preserved across closing and reopening the popover.
 */
data class BrushStudioSessionMemory(
    val openSections: Set<String> = emptySet(),
    val scrollOffsetPx: Int = 0
) {
    fun toggle(key: String): BrushStudioSessionMemory = copy(
        openSections = if (key in openSections) openSections - key else openSections + key
    )

    fun isOpen(key: String): Boolean = key in openSections
}
