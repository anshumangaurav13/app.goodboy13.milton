package app.goodboy13.milton.core.constants

import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.model.BezierControlPoints
import app.goodboy13.milton.core.model.PressureCurveDefaults

/**
 * Encapsulates the complete default configuration for a drawing or manipulation tool.
 */
data class ToolPreset(
    val size: Float,
    val opacity: Float,
    val stabilizer: Float,
    val hardness: Float,
    val tilt: Float,
    val flow: Float = 1.0f,
    val spacing: Float,
    val brushMode: Int = 0,
    val isEraser: Boolean = false,
    val sizeBezier: BezierControlPoints = PressureCurveDefaults.STANDARD,
    val sizeVelocityBezier: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    val opacityBezier: BezierControlPoints = PressureCurveDefaults.STANDARD,
    val opacityVelocityBezier: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    val hardnessBezier: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    val hardnessVelocityBezier: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    val flowBezier: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    val flowVelocityBezier: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    val tiltBezier: BezierControlPoints = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
    val grainType: Int = 1,
    val grainScale: Float = 1.0f,
    val grainDepth: Float = 0.60f,
    val wetness: Float = 0.0f,
    val multiply: Float = 0.0f
)

/**
 * Single Source of Truth for all brush presets, dynamics, and fallback parameters.
 */
object BrushDefaults {

    val PEN = ToolPreset(
        size = 30.0f,
        opacity = 1.0f,
        stabilizer = 0.0f,
        hardness = 0.94f,
        tilt = 0.0f,
        spacing = 0.10f,
        brushMode = 0,
        isEraser = false,
        sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.15f),
        opacityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 1.0f),
        tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f)
    )

    val PENCIL = ToolPreset(
        size = 24.0f,
        opacity = 0.30f,
        stabilizer = 0.0f,
        hardness = 0.10f,
        tilt = 0.50f,
        flow = 1.0f,
        spacing = 0.12f,
        brushMode = 1,
        isEraser = false,
        sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.40f),
        opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.25f),
        flowBezier = PressureCurveDefaults.linearRange(0.24f, 0.60f),
        tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f)
    )

    val PAINTBRUSH = ToolPreset(
        size = 250.0f,
        opacity = 0.60f,
        stabilizer = 0.0f,
        hardness = 0.70f,
        tilt = 0.20f,
        spacing = 0.08f,
        brushMode = 2,
        isEraser = false,
        sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.45f),
        opacityBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.25f),
        tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f)
    )

    val ERASER = ToolPreset(
        size = 120.0f,
        opacity = 1.0f,
        stabilizer = 0.0f,
        hardness = 0.85f,
        tilt = 0.0f,
        spacing = 0.10f,
        brushMode = 0,
        isEraser = true,
        sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.45f),
        opacityBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f),
        tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f)
    )



    val LASSO = ToolPreset(
        size = 24.0f,
        opacity = 1.0f,
        stabilizer = 0.0f,
        hardness = 1.0f,
        tilt = 0.0f,
        spacing = 0.10f,
        brushMode = 0,
        isEraser = false
    )

    val LIQUIFY = ToolPreset(
        size = 150.0f,
        opacity = 1.0f,
        stabilizer = 0.0f,
        hardness = 0.70f,
        tilt = 0.0f,
        spacing = 0.10f,
        brushMode = 0,
        isEraser = false
    )

    val PRESETS: Map<BrushType, ToolPreset> = mapOf(
        BrushType.PEN to PEN,
        BrushType.PENCIL to PENCIL,
        BrushType.PAINTBRUSH to PAINTBRUSH,
        BrushType.ERASER to ERASER,
        BrushType.LASSO to LASSO,
        BrushType.LIQUIFY to LIQUIFY
    )

    fun getPreset(type: BrushType): ToolPreset = PRESETS[type] ?: PENCIL

    fun getDefaultSize(type: BrushType): Float = getPreset(type).size
    fun getDefaultOpacity(type: BrushType): Float = getPreset(type).opacity
    fun getDefaultStabilizer(type: BrushType): Float = getPreset(type).stabilizer
    fun getDefaultHardness(type: BrushType): Float = getPreset(type).hardness
    fun getDefaultTilt(type: BrushType): Float = getPreset(type).tilt
    fun getDefaultFlow(type: BrushType): Float = getPreset(type).flow
    fun getDefaultSpacing(type: BrushType): Float = getPreset(type).spacing
    fun getDefaultBrushMode(type: BrushType): Int = getPreset(type).brushMode
    fun getDefaultIsEraser(type: BrushType): Boolean = getPreset(type).isEraser
    fun getDefaultSizeBezier(type: BrushType): BezierControlPoints = getPreset(type).sizeBezier
    fun getDefaultSizeVelocityBezier(type: BrushType): BezierControlPoints = getPreset(type).sizeVelocityBezier
    fun getDefaultOpacityBezier(type: BrushType): BezierControlPoints = getPreset(type).opacityBezier
    fun getDefaultOpacityVelocityBezier(type: BrushType): BezierControlPoints = getPreset(type).opacityVelocityBezier
    fun getDefaultHardnessBezier(type: BrushType): BezierControlPoints = getPreset(type).hardnessBezier
    fun getDefaultHardnessVelocityBezier(type: BrushType): BezierControlPoints = getPreset(type).hardnessVelocityBezier
    fun getDefaultFlowBezier(type: BrushType): BezierControlPoints = getPreset(type).flowBezier
    fun getDefaultFlowVelocityBezier(type: BrushType): BezierControlPoints = getPreset(type).flowVelocityBezier
    fun getDefaultTiltBezier(type: BrushType): BezierControlPoints = getPreset(type).tiltBezier
    fun getDefaultGrainType(type: BrushType): Int = getPreset(type).grainType
    fun getDefaultGrainScale(type: BrushType): Float = getPreset(type).grainScale
    fun getDefaultGrainDepth(type: BrushType): Float = getPreset(type).grainDepth
    fun getDefaultWetness(type: BrushType): Float = getPreset(type).wetness
    fun getDefaultMultiply(type: BrushType): Float = getPreset(type).multiply

    const val GRAIN_SMOOTH = 0
    const val GRAIN_MEDIUM = 1
    const val GRAIN_ROUGH = 2
    const val GRAIN_CANVAS = 3
    const val GRAIN_LAID = 4

    val GRAIN_NAMES = listOf("Smooth", "Medium", "Rough", "Canvas", "Laid")

    const val DEFAULT_PARTICLE_NOISE = 0.35f
    const val DEFAULT_MIN_DENSITY = 0.24f
    const val DEFAULT_MAX_DENSITY = 0.60f
    const val DEFAULT_WETNESS = 0.0f
    const val DEFAULT_MULTIPLY = 0.0f
    const val DEFAULT_GRAPHITE_PRESET = "2B Lead"

    val GRAPHITE_PRESETS: List<GraphitePreset> = listOf(
        GraphitePreset(
            name = "2B Lead",
            size = 24.0f,
            opacity = 0.35f,
            hardness = 0.50f,
            particleNoise = 0.35f,
            grainDepth = 0.60f,
            grainType = GRAIN_MEDIUM,
            grainScale = 1.0f,
            minDensity = 0.24f,
            maxDensity = 0.60f,
            tilt = 0.60f,
            flow = 1.0f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.35f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.20f, maxPercent = 0.95f),
            flowBezier = PressureCurveDefaults.linearRange(0.24f, 0.60f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f)
        ),
        GraphitePreset(
            name = "Tech Pen",
            size = 12.0f,
            opacity = 1.0f,
            hardness = 0.96f,
            particleNoise = 0.0f,
            grainDepth = 0.0f,
            grainType = GRAIN_SMOOTH,
            grainScale = 1.0f,
            minDensity = 1.0f,
            maxDensity = 1.0f,
            tilt = 0.0f,
            flow = 1.0f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.20f),
            opacityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(1.0f, 1.0f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.0f)
        ),
        GraphitePreset(
            name = "Ballpoint",
            size = 8.0f,
            opacity = 0.70f,
            hardness = 0.85f,
            particleNoise = 0.05f,
            grainDepth = 0.15f,
            grainType = GRAIN_MEDIUM,
            grainScale = 0.8f,
            minDensity = 0.12f,
            maxDensity = 0.95f,
            tilt = 0.0f,
            flow = 1.0f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.60f),
            opacityBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.15f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.12f, 0.95f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.0f)
        ),
        GraphitePreset(
            name = "Charcoal",
            size = 50.0f,
            opacity = 0.55f,
            hardness = 0.35f,
            particleNoise = 0.85f,
            grainDepth = 0.85f,
            grainType = GRAIN_ROUGH,
            grainScale = 1.2f,
            minDensity = 0.30f,
            maxDensity = 0.90f,
            tilt = 1.20f,
            flow = 1.0f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.40f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.25f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.30f, 0.90f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.10f, maxPercent = 1.0f)
        ),
        GraphitePreset(
            name = "Soft Wash",
            size = 120.0f,
            opacity = 0.18f,
            hardness = 0.10f,
            particleNoise = 0.0f,
            grainDepth = 0.25f,
            grainType = GRAIN_MEDIUM,
            grainScale = 1.5f,
            minDensity = 0.10f,
            maxDensity = 0.40f,
            tilt = 0.0f,
            flow = 1.0f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.50f),
            opacityBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.10f, maxPercent = 0.60f),
            flowBezier = PressureCurveDefaults.linearRange(0.10f, 0.40f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.0f),
            wetness = 0.35f
        ),
        GraphitePreset(
            name = "Wet Ink",
            size = 32.0f,
            opacity = 0.60f,
            hardness = 0.78f,
            particleNoise = 0.12f,
            grainDepth = 0.55f,
            grainType = GRAIN_MEDIUM,
            grainScale = 1.1f,
            minDensity = 0.32f,
            maxDensity = 0.88f,
            tilt = 0.35f,
            flow = 0.85f,
            stabilizer = 0.12f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.30f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.35f, maxPercent = 0.95f),
            flowBezier = PressureCurveDefaults.linearRange(0.32f, 0.88f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            wetness = 0.75f
        )
    )
}

/**
 * First-class physical configuration for the unified graphite pencil engine,
 * encapsulating size, opacity, hardness, grain texture, flow dynamics, and pressure/velocity curves.
 */
data class GraphitePreset(
    val name: String,
    val size: Float,
    val opacity: Float,
    val hardness: Float,
    val particleNoise: Float,
    val grainDepth: Float,
    val grainType: Int,
    val grainScale: Float = 1.0f,
    val minDensity: Float,
    val maxDensity: Float,
    val tilt: Float,
    val flow: Float = 1.0f,
    val stabilizer: Float = 0.0f,
    val sizeBezier: BezierControlPoints = PressureCurveDefaults.STANDARD,
    val sizeVelocityBezier: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    val opacityBezier: BezierControlPoints = PressureCurveDefaults.STANDARD,
    val opacityVelocityBezier: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    val hardnessBezier: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    val hardnessVelocityBezier: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    val flowBezier: BezierControlPoints = PressureCurveDefaults.linearRange(minDensity, maxDensity),
    val flowVelocityBezier: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    val tiltBezier: BezierControlPoints = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
    val wetness: Float = 0.0f,
    val multiply: Float = 0.0f,
    val isCustom: Boolean = false
)
