package app.goodboy13.milton.core.constants

import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.brush.TipRotation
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
    val multiply: Float = 0.0f,
    val pooling: Float = 0.0f,
    val skip: Float = 0.0f,
    val jitter: Float = 0.0f,
    val paperBite: Float = 0.0f
)

/**
 * Single Source of Truth for all brush presets, dynamics, and fallback parameters.
 */
object BrushDefaults {

    const val DEFAULT_PARTICLE_NOISE = 0.38f
    const val DEFAULT_MIN_DENSITY = 0.24f
    const val DEFAULT_MAX_DENSITY = 0.80f

    // Default viewport zoom is 0.5x (50%), so world-space sizes are scaled 2x for 1:1 screen-px parity.
    val PEN = ToolPreset(
        size = 60.0f,
        opacity = 1.0f,
        stabilizer = 0.0f,
        hardness = 0.94f,
        tilt = 0.0f,
        spacing = 0.10f,
        brushMode = 0,
        isEraser = false,
        sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.15f),
        opacityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 1.0f),
        tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
        pooling = 0.12f,
        skip = 0.0f,
        jitter = 0.02f,
        paperBite = 0.0f
    )

    val PENCIL = ToolPreset(
        size = 28.0f,
        opacity = 0.48f,
        stabilizer = 0.0f,
        hardness = 0.64f,
        tilt = 0.70f,
        flow = 1.0f,
        spacing = 0.12f,
        brushMode = 1,
        isEraser = false,
        sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.24f),
        sizeVelocityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 0.85f),
        opacityBezier = PressureCurveDefaults.linearRange(0.10f, 1.0f),
        hardnessBezier = PressureCurveDefaults.linearRange(0.66f, 1.0f),
        flowBezier = PressureCurveDefaults.linearRange(DEFAULT_MIN_DENSITY, DEFAULT_MAX_DENSITY),
        tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
        grainType = GRAIN_MEDIUM,
        grainScale = 0.82f,
        grainDepth = 0.70f,
        pooling = 0.16f,
        skip = 0.28f,
        jitter = 0.14f,
        paperBite = 0.55f
    )

    val PAINTBRUSH = ToolPreset(
        size = 120.0f,
        opacity = 1.0f,
        stabilizer = 0.0f,
        hardness = 0.90f,
        tilt = 0.0f,
        flow = 1.0f,
        spacing = 0.035f,
        brushMode = 2,
        isEraser = false,
        sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.25f, maxPercent = 1.0f),
        opacityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 1.0f),
        flowBezier = PressureCurveDefaults.linearRange(1.0f, 1.0f),
        tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
        grainType = GRAIN_SMOOTH,
        grainScale = 1.0f,
        grainDepth = 0.0f,
        wetness = 0.0f,
        multiply = 0.0f,
        pooling = 0.0f,
        skip = 0.0f,
        jitter = 0.0f,
        paperBite = 0.0f
    )

    val ERASER = ToolPreset(
        size = 240.0f,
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
        size = 48.0f,
        opacity = 1.0f,
        stabilizer = 0.0f,
        hardness = 1.0f,
        tilt = 0.0f,
        spacing = 0.10f,
        brushMode = 0,
        isEraser = false
    )

    val LIQUIFY = ToolPreset(
        size = 300.0f,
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
    fun getDefaultPooling(type: BrushType): Float = getPreset(type).pooling
    fun getDefaultSkip(type: BrushType): Float = getPreset(type).skip
    fun getDefaultJitter(type: BrushType): Float = getPreset(type).jitter
    fun getDefaultPaperBite(type: BrushType): Float = getPreset(type).paperBite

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

    const val DEFAULT_WETNESS = 0.0f
    const val DEFAULT_MULTIPLY = 0.0f
    const val DEFAULT_POOLING = 0.0f
    const val DEFAULT_SKIP = 0.0f
    const val DEFAULT_JITTER = 0.0f
    const val DEFAULT_PAPER_BITE = 0.0f
    const val DEFAULT_GRAPHITE_PRESET = "Sketch Pencil"
    const val DEFAULT_PAINT_PRESET = "Solid Round"

    val SKETCH_ROTATION = TipRotation(followStylus = true)
    val PAINT_ROTATION = TipRotation(followStylus = true)

    val GRAPHITE_PRESETS: List<GraphitePreset> = listOf(
        // Keep fresh installs and reselecting Sketch Pencil on the same dynamics.
        GraphitePreset(
            name = DEFAULT_GRAPHITE_PRESET,
            tip = BrushTip.GRAPHITE,
            tipRotation = SKETCH_ROTATION,
            size = PENCIL.size,
            opacity = PENCIL.opacity,
            hardness = PENCIL.hardness,
            particleNoise = DEFAULT_PARTICLE_NOISE,
            grainDepth = PENCIL.grainDepth,
            grainType = PENCIL.grainType,
            grainScale = PENCIL.grainScale,
            minDensity = DEFAULT_MIN_DENSITY,
            maxDensity = DEFAULT_MAX_DENSITY,
            tilt = PENCIL.tilt,
            sizeBezier = PENCIL.sizeBezier,
            sizeVelocityBezier = PENCIL.sizeVelocityBezier,
            opacityBezier = PENCIL.opacityBezier,
            hardnessBezier = PENCIL.hardnessBezier,
            flowBezier = PENCIL.flowBezier,
            tiltBezier = PENCIL.tiltBezier,
            pooling = PENCIL.pooling,
            skip = PENCIL.skip,
            jitter = PENCIL.jitter,
            paperBite = PENCIL.paperBite
        ),
        GraphitePreset(
            name = "Hard Pencil",
            tip = BrushTip.GRAPHITE,
            size = 16f,
            opacity = 0.33f,
            hardness = 0.82f,
            particleNoise = 0.18f,
            grainDepth = 0.42f,
            grainType = GRAIN_SMOOTH,
            grainScale = 0.8f,
            minDensity = 0.26f,
            maxDensity = 0.63f,
            tilt = 0.25f,
            sizeBezier = PressureCurveDefaults.linearRange(0.32f, 1f),
            opacityBezier = PressureCurveDefaults.linearRange(0.085f, 1f),
            pooling = 0.06f,
            skip = 0.18f,
            jitter = 0.06f,
            paperBite = 0.45f
        ),
        GraphitePreset(
            name = "Soft Graphite",
            tip = BrushTip.FLAT_LEAD,
            tipRotation = TipRotation(followStylus = true),
            size = 52f,
            opacity = 0.56f,
            hardness = 0.49f,
            particleNoise = 0.54f,
            grainDepth = 0.78f,
            grainType = GRAIN_MEDIUM,
            grainScale = 0.85f,
            minDensity = 0.24f,
            maxDensity = 0.87f,
            tilt = 0.92f,
            sizeBezier = PressureCurveDefaults.linearRange(0.21f, 1f),
            opacityBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.12f),
            hardnessBezier = PressureCurveDefaults.linearRange(0.55f, 1f),
            pooling = 0.24f,
            skip = 0.36f,
            jitter = 0.18f,
            paperBite = 0.62f
        ),
        // Drawing / Line Art: razor-clean technical inker with smooth taper
        GraphitePreset(
            name = "Fine Ink",
            size = 20.0f,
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
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.16f),
            opacityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.92f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(1.0f, 1.0f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.0f),
            pooling = 0.04f,
            skip = 0.0f,
            jitter = 0.0f,
            paperBite = 0.0f
        ),
        // Oil-based ballpoint pen: translucent pressure-driven buildup, crisp peak bite,
        // cold dry start, high-speed railroading, and corner/slow-stop socket ink pooling
        GraphitePreset(
            name = "Ball Pen",
            tip = BrushTip.BALLPOINT,
            tipRotation = TipRotation.DEFAULT,
            size = 13.0f,
            opacity = 0.98f,
            hardness = 0.90f,
            particleNoise = 0.20f,
            grainDepth = 0.52f,
            grainType = GRAIN_SMOOTH,
            grainScale = 1.25f,
            minDensity = 0.80f,
            maxDensity = 1.0f,
            tilt = 0.0f,
            flow = 1.0f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.56f, maxPercent = 1.0f),
            sizeVelocityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 0.88f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.38f, maxPercent = 1.0f),
            opacityVelocityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 0.88f),
            hardnessBezier = PressureCurveDefaults.linearRange(0.80f, 1.0f),
            flowBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.80f, maxPercent = 1.0f),
            flowVelocityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 0.82f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.0f),
            wetness = 0.0f,
            multiply = 0.88f,
            pooling = 0.52f,
            skip = 0.52f,
            jitter = 0.11f,
            paperBite = 0.45f
        ),
        // Expressive Drawing: comic/calligraphy ink brush with dramatic pressure swell & fast-flick point
        GraphitePreset(
            name = "Brush Pen",
            tip = BrushTip.POINTED,
            tipRotation = TipRotation(followStylus = true),
            size = 56.0f,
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
            sizeBezier = PressureCurveDefaults.linearRange(0.08f, 1f),
            sizeVelocityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 1.0f, maxPercent = 0.45f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.65f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.75f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 0.50f),
            pooling = 0.34f,
            skip = 0.38f,
            jitter = 0.08f,
            paperBite = 0.18f
        ),
        // Tonal Drawing & Shading: textured rough-paper charcoal with wide tilt shading
        GraphitePreset(
            name = "Charcoal",
            tip = BrushTip.CHARCOAL,
            tipRotation = TipRotation(followStylus = true),
            size = 80.0f,
            opacity = 0.58f,
            hardness = 0.28f,
            particleNoise = 0.82f,
            grainDepth = 0.88f,
            grainType = GRAIN_ROUGH,
            grainScale = 1.25f,
            minDensity = 0.28f,
            maxDensity = 0.92f,
            tilt = 1.05f,
            flow = 1.0f,
            stabilizer = 0.0f,
            sizeBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.35f),
            opacityBezier = PressureCurveDefaults.linearRange(0.11f, 1f),
            hardnessBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.45f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.28f, 0.92f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            pooling = 0.22f,
            skip = 0.56f,
            jitter = 0.30f,
            paperBite = 0.85f
        )
    )

    val PAINT_PRESETS: List<GraphitePreset> = listOf(
        GraphitePreset(
            name = DEFAULT_PAINT_PRESET,
            tip = BrushTip.ROUND,
            tipRotation = TipRotation.DEFAULT,
            size = PAINTBRUSH.size,
            opacity = PAINTBRUSH.opacity,
            hardness = PAINTBRUSH.hardness,
            particleNoise = 0.0f,
            grainDepth = 0.0f,
            grainType = GRAIN_SMOOTH,
            grainScale = 1.0f,
            minDensity = 1.0f,
            maxDensity = 1.0f,
            tilt = 0.0f,
            flow = 1.0f,
            spacing = 0.035f,
            sizeBezier = PAINTBRUSH.sizeBezier,
            opacityBezier = PAINTBRUSH.opacityBezier,
            flowBezier = PAINTBRUSH.flowBezier,
            tiltBezier = PAINTBRUSH.tiltBezier
        ),
        GraphitePreset(
            name = "Soft Round",
            tip = BrushTip.ROUND,
            tipRotation = TipRotation.DEFAULT,
            size = 200.0f,
            opacity = 0.85f,
            hardness = 0.25f,
            particleNoise = 0.0f,
            grainDepth = 0.0f,
            grainType = GRAIN_SMOOTH,
            grainScale = 1.0f,
            minDensity = 0.20f,
            maxDensity = 1.0f,
            tilt = 0.0f,
            flow = 0.35f,
            spacing = 0.03f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.45f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.12f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.25f, 1.0f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.0f)
        ),
        GraphitePreset(
            name = "Airbrush",
            tip = BrushTip.ROUND,
            tipRotation = TipRotation.DEFAULT,
            size = 320.0f,
            opacity = 0.65f,
            hardness = 0.05f,
            particleNoise = 0.0f,
            grainDepth = 0.0f,
            grainType = GRAIN_SMOOTH,
            grainScale = 1.0f,
            minDensity = 0.12f,
            maxDensity = 1.0f,
            tilt = 0.0f,
            flow = 0.20f,
            spacing = 0.025f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.60f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.06f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.18f, 1.0f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.0f)
        ),
        GraphitePreset(
            name = "Opaque Gouache",
            tip = BrushTip.FILBERT,
            tipRotation = PAINT_ROTATION,
            size = 140.0f,
            opacity = 1.0f,
            hardness = 0.84f,
            particleNoise = 0.0f,
            grainDepth = 0.18f,
            grainType = GRAIN_WATERCOLOR,
            grainScale = 1.15f,
            minDensity = 0.65f,
            maxDensity = 1.0f,
            tilt = 0.45f,
            flow = 0.94f,
            spacing = 0.04f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.35f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.55f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.65f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f)
        ),
        GraphitePreset(
            name = "Flat Bristle",
            tip = BrushTip.FLAT_BRUSH,
            tipRotation = PAINT_ROTATION,
            size = 160.0f,
            opacity = 1.0f,
            hardness = 0.78f,
            particleNoise = 0.0f,
            grainDepth = 0.22f,
            grainType = GRAIN_CANVAS,
            grainScale = 1.25f,
            minDensity = 0.60f,
            maxDensity = 1.0f,
            tilt = 0.65f,
            flow = 0.92f,
            spacing = 0.04f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.35f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.45f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.60f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f)
        ),
        GraphitePreset(
            name = "Round Bristle",
            tip = BrushTip.ROUND_BRISTLE,
            tipRotation = PAINT_ROTATION,
            size = 135.0f,
            opacity = 0.96f,
            hardness = 0.74f,
            particleNoise = 0.0f,
            grainDepth = 0.20f,
            grainType = GRAIN_CANVAS,
            grainScale = 1.20f,
            minDensity = 0.55f,
            maxDensity = 1.0f,
            tilt = 0.55f,
            flow = 0.88f,
            spacing = 0.04f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.30f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.35f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.55f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f)
        ),
        GraphitePreset(
            name = "Filbert Oil",
            tip = BrushTip.FILBERT,
            tipRotation = PAINT_ROTATION,
            size = 150.0f,
            opacity = 0.95f,
            hardness = 0.76f,
            particleNoise = 0.0f,
            grainDepth = 0.24f,
            grainType = GRAIN_CANVAS,
            grainScale = 1.35f,
            minDensity = 0.55f,
            maxDensity = 1.0f,
            tilt = 0.60f,
            flow = 0.88f,
            spacing = 0.04f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.32f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.35f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.55f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            wetness = 0.18f
        ),
        GraphitePreset(
            name = "Palette Knife",
            tip = BrushTip.PALETTE_KNIFE,
            tipRotation = PAINT_ROTATION,
            size = 180.0f,
            opacity = 1.0f,
            hardness = 0.95f,
            particleNoise = 0.0f,
            grainDepth = 0.10f,
            grainType = GRAIN_CANVAS,
            grainScale = 1.30f,
            minDensity = 0.85f,
            maxDensity = 1.0f,
            tilt = 0.70f,
            flow = 1.0f,
            spacing = 0.035f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.45f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.85f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(1.0f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f)
        ),
        GraphitePreset(
            name = "Chisel Marker",
            tip = BrushTip.CHISEL,
            tipRotation = PAINT_ROTATION,
            size = 90.0f,
            opacity = 0.50f,
            hardness = 0.88f,
            particleNoise = 0.0f,
            grainDepth = 0.0f,
            grainType = GRAIN_SMOOTH,
            grainScale = 1.0f,
            minDensity = 0.85f,
            maxDensity = 1.0f,
            tilt = 0.25f,
            flow = 0.95f,
            spacing = 0.035f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.65f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.38f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.85f, 1.0f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.50f),
            multiply = 0.88f
        ),
        GraphitePreset(
            name = "Watercolor",
            tip = BrushTip.FILBERT,
            tipRotation = PAINT_ROTATION,
            size = 160.0f,
            opacity = 0.45f,
            hardness = 0.52f,
            particleNoise = 0.0f,
            grainDepth = 0.35f,
            grainType = GRAIN_WATERCOLOR,
            grainScale = 1.15f,
            minDensity = 0.30f,
            maxDensity = 0.90f,
            tilt = 0.50f,
            flow = 0.48f,
            spacing = 0.04f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.40f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.14f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.30f, 0.90f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            wetness = 0.72f,
            multiply = 0.48f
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
    val spacing: Float = BrushDefaults.PENCIL.spacing,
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
    val pooling: Float = 0.0f,
    val skip: Float = 0.0f,
    val jitter: Float = 0.0f,
    val paperBite: Float = 0.0f,
    val tip: BrushTip = BrushTip.ROUND,
    val tipRotation: TipRotation = TipRotation.DEFAULT,
    val isCustom: Boolean = false
)
