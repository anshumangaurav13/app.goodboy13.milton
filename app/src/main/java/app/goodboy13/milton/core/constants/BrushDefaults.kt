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
    val grainRotation: Float = 0.0f,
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
        size = 18.0f,
        opacity = 0.42f,
        stabilizer = 0.0f,
        hardness = 0.48f,
        tilt = 0.70f,
        flow = 1.0f,
        spacing = 0.12f,
        brushMode = 1,
        isEraser = false,
        sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.35f),
        sizeVelocityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 0.85f),
        opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.18f, maxPercent = 0.95f),
        flowBezier = PressureCurveDefaults.linearRange(0.22f, 0.72f),
        tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
        grainType = GRAIN_MEDIUM,
        grainScale = 1.0f,
        grainDepth = 0.62f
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
    fun getDefaultGrainRotation(type: BrushType): Float = getPreset(type).grainRotation
    fun getDefaultWetness(type: BrushType): Float = getPreset(type).wetness
    fun getDefaultMultiply(type: BrushType): Float = getPreset(type).multiply

    const val GRAIN_SMOOTH = 0
    const val GRAIN_MEDIUM = 1
    const val GRAIN_ROUGH = 2
    const val GRAIN_CANVAS = 3
    const val GRAIN_LAID = 4
    const val GRAIN_CROSSHATCH = 5
    const val GRAIN_HALFTONE = 6
    const val GRAIN_STIPPLE = 7
    const val GRAIN_WOODGRAIN = 8
    const val GRAIN_LINEN = 9
    const val GRAIN_WATERCOLOR = 10
    const val GRAIN_HONEYCOMB = 11

    val GRAIN_NAMES = listOf(
        "Smooth",
        "Medium",
        "Rough",
        "Canvas",
        "Laid",
        "Crosshatch",
        "Halftone",
        "Stipple",
        "Woodgrain",
        "Linen",
        "Watercolor",
        "Honeycomb"
    )

    const val DEFAULT_GRAIN_ROTATION = 0.0f

    const val DEFAULT_PARTICLE_NOISE = 0.35f
    const val DEFAULT_MIN_DENSITY = 0.24f
    const val DEFAULT_MAX_DENSITY = 0.60f
    const val DEFAULT_WETNESS = 0.0f
    const val DEFAULT_MULTIPLY = 0.0f
    const val DEFAULT_GRAPHITE_PRESET = "Sketch Pencil"

    val GRAPHITE_PRESETS: List<GraphitePreset> = listOf(
        // 1. Sketching: light, responsive graphite tooth for gesture & construction lines
        GraphitePreset(
            name = "Sketch Pencil",
            size = 18.0f,
            opacity = 0.42f,
            hardness = 0.48f,
            particleNoise = 0.30f,
            grainDepth = 0.62f,
            grainType = GRAIN_MEDIUM,
            grainScale = 1.0f,
            minDensity = 0.22f,
            maxDensity = 0.72f,
            tilt = 0.70f,
            flow = 1.0f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.35f),
            sizeVelocityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 0.85f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.18f, maxPercent = 0.95f),
            flowBezier = PressureCurveDefaults.linearRange(0.22f, 0.72f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f)
        ),
        // 2. Drawing / Line Art: razor-clean technical inker with smooth taper
        GraphitePreset(
            name = "Fine Ink",
            size = 10.0f,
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
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.12f),
            opacityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.92f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(1.0f, 1.0f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.0f)
        ),
        // 3. Expressive Drawing: comic/calligraphy ink brush with dramatic pressure swell & fast-flick point
        GraphitePreset(
            name = "Brush Pen",
            size = 28.0f,
            opacity = 0.98f,
            hardness = 0.88f,
            particleNoise = 0.04f,
            grainDepth = 0.12f,
            grainType = GRAIN_SMOOTH,
            grainScale = 0.9f,
            minDensity = 0.75f,
            maxDensity = 1.0f,
            tilt = 0.25f,
            flow = 1.0f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.08f),
            sizeVelocityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 1.0f, maxPercent = 0.45f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.65f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.75f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 0.50f)
        ),
        // 4. Tonal Drawing & Shading: textured rough-paper charcoal with wide tilt shading
        GraphitePreset(
            name = "Charcoal",
            size = 48.0f,
            opacity = 0.58f,
            hardness = 0.28f,
            particleNoise = 0.82f,
            grainDepth = 0.88f,
            grainType = GRAIN_ROUGH,
            grainScale = 1.25f,
            minDensity = 0.28f,
            maxDensity = 0.92f,
            tilt = 1.35f,
            flow = 1.0f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.35f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.20f, maxPercent = 1.0f),
            hardnessBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.45f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.28f, 0.92f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.15f, maxPercent = 1.0f)
        ),
        // 5. Illustration & Rendering: Copic-style translucent design marker with rich Multiply layering
        GraphitePreset(
            name = "Marker",
            size = 38.0f,
            opacity = 0.45f,
            hardness = 0.78f,
            particleNoise = 0.0f,
            grainDepth = 0.08f,
            grainType = GRAIN_SMOOTH,
            grainScale = 1.0f,
            minDensity = 0.85f,
            maxDensity = 1.0f,
            tilt = 0.20f,
            flow = 0.95f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.65f),
            opacityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.75f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.85f, 1.0f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.50f),
            multiply = 0.90f
        ),
        // 6. Smooth Painting & Gradients: feathery soft airbrush for seamless atmospheric shading
        GraphitePreset(
            name = "Soft Airbrush",
            size = 110.0f,
            opacity = 0.22f,
            hardness = 0.05f,
            particleNoise = 0.0f,
            grainDepth = 0.0f,
            grainType = GRAIN_SMOOTH,
            grainScale = 1.0f,
            minDensity = 0.15f,
            maxDensity = 0.65f,
            tilt = 0.0f,
            flow = 0.70f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.55f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.08f, maxPercent = 0.85f),
            flowBezier = PressureCurveDefaults.linearRange(0.15f, 0.65f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.0f)
        ),
        // 7. Wet Painting: translucent watercolor glaze with capillary valley pooling, drying rim, and Multiply build-up
        GraphitePreset(
            name = "Watercolor",
            size = 64.0f,
            opacity = 0.34f,
            hardness = 0.55f,
            particleNoise = 0.10f,
            grainDepth = 0.65f,
            grainType = GRAIN_MEDIUM,
            grainScale = 1.35f,
            minDensity = 0.28f,
            maxDensity = 0.82f,
            tilt = 0.45f,
            flow = 0.85f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.40f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.25f, maxPercent = 0.90f),
            flowBezier = PressureCurveDefaults.linearRange(0.28f, 0.82f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            wetness = 0.80f,
            multiply = 0.55f
        ),
        // 8. Heavy Studio Painting: rich canvas-textured oil brush for bold opaque brushwork
        GraphitePreset(
            name = "Painterly Oil",
            size = 56.0f,
            opacity = 0.88f,
            hardness = 0.68f,
            particleNoise = 0.14f,
            grainDepth = 0.52f,
            grainType = GRAIN_CANVAS,
            grainScale = 1.40f,
            minDensity = 0.55f,
            maxDensity = 1.0f,
            tilt = 0.50f,
            flow = 0.95f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.30f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.35f, maxPercent = 1.0f),
            hardnessBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.65f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.55f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            wetness = 0.20f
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
    val grainRotation: Float = 0.0f,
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
