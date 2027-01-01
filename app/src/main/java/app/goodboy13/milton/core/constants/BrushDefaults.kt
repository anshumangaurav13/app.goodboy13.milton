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
    val paperBite: Float = 0.0f,
    val colorMix: Float = 0.0f,
    val impasto: Float = 0.0f
)

/**
 * Single Source of Truth for all brush presets, dynamics, and fallback parameters.
 */
object BrushDefaults {

    const val DEFAULT_STABILIZER = 0f
    const val DEFAULT_PARTICLE_NOISE = 0.38f
    const val DEFAULT_MIN_DENSITY = 0.24f
    const val DEFAULT_MAX_DENSITY = 0.80f

    // Default viewport zoom is 0.5x (50%), so world-space sizes are scaled 2x for 1:1 screen-px parity.
    val PEN = ToolPreset(
        size = 60.0f,
        opacity = 1.0f,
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
        hardness = 0.85f,
        tilt = 0.0f,
        spacing = 0.10f,
        brushMode = 0,
        isEraser = true,
        sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.45f),
        opacityBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f),
        tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f)
    )



    val SMUDGE = ToolPreset(
        size = 112f,
        opacity = 0.78f,
        hardness = 0.35f,
        tilt = 0f,
        spacing = 0.10f,
        brushMode = 0,
        isEraser = false
    )

    val LASSO = ToolPreset(
        size = 48.0f,
        opacity = 1.0f,
        hardness = 1.0f,
        tilt = 0.0f,
        spacing = 0.10f,
        brushMode = 0,
        isEraser = false
    )

    val LIQUIFY = ToolPreset(
        size = 300.0f,
        opacity = 1.0f,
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
        BrushType.SMUDGE to SMUDGE,
        BrushType.LASSO to LASSO,
        BrushType.LIQUIFY to LIQUIFY
    )

    fun getPreset(type: BrushType): ToolPreset = PRESETS[type] ?: PENCIL

    fun getDefaultSize(type: BrushType): Float = getPreset(type).size
    fun getDefaultOpacity(type: BrushType): Float = getPreset(type).opacity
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
    fun getDefaultColorMix(type: BrushType): Float = getPreset(type).colorMix
    fun getDefaultImpasto(type: BrushType): Float = getPreset(type).impasto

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
    const val DEFAULT_COLOR_MIX = 0.0f
    const val DEFAULT_IMPASTO = 0.0f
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
        // Precision HB mechanical drafting pencil
        GraphitePreset(
            name = "Mech 0.5",
            tip = BrushTip.GRAPHITE,
            tipRotation = TipRotation.DEFAULT,
            size = 11f,
            opacity = 0.62f,
            hardness = 0.86f,
            particleNoise = 0.14f,
            grainDepth = 0.38f,
            grainType = GRAIN_SMOOTH,
            grainScale = 0.72f,
            minDensity = 0.45f,
            maxDensity = 0.88f,
            tilt = 0.08f,
            sizeBezier = PressureCurveDefaults.linearRange(0.58f, 1.0f),
            opacityBezier = PressureCurveDefaults.linearRange(0.22f, 1.0f),
            hardnessBezier = PressureCurveDefaults.linearRange(0.84f, 1.0f),
            pooling = 0.04f,
            skip = 0.10f,
            jitter = 0.03f,
            paperBite = 0.42f
        ),
        // Balanced everyday HB sketchbook pencil on warm laid paper
        GraphitePreset(
            name = "HB Classic",
            tip = BrushTip.GRAPHITE,
            tipRotation = SKETCH_ROTATION,
            size = 22f,
            opacity = 0.52f,
            hardness = 0.70f,
            particleNoise = 0.30f,
            grainDepth = 0.62f,
            grainType = GRAIN_LAID,
            grainScale = 0.88f,
            minDensity = 0.28f,
            maxDensity = 0.82f,
            tilt = 0.55f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.28f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.linearRange(0.14f, 1.0f),
            hardnessBezier = PressureCurveDefaults.linearRange(0.68f, 1.0f),
            pooling = 0.10f,
            skip = 0.22f,
            jitter = 0.10f,
            paperBite = 0.52f
        ),
        // Wide chisel-flat block-in carpenter pencil for architectural & gesture studies
        GraphitePreset(
            name = "Carpenter",
            tip = BrushTip.FLAT_LEAD,
            tipRotation = SKETCH_ROTATION,
            size = 66f,
            opacity = 0.54f,
            hardness = 0.58f,
            particleNoise = 0.48f,
            grainDepth = 0.80f,
            grainType = GRAIN_ROUGH,
            grainScale = 1.05f,
            minDensity = 0.26f,
            maxDensity = 0.86f,
            tilt = 1.10f,
            sizeBezier = PressureCurveDefaults.linearRange(0.28f, 1.0f),
            opacityBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.14f),
            hardnessBezier = PressureCurveDefaults.linearRange(0.56f, 1.0f),
            pooling = 0.16f,
            skip = 0.38f,
            jitter = 0.16f,
            paperBite = 0.68f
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
        // Everyday F-nib fountain pen with subtle shading ink, capillary edge, and corner pooling
        GraphitePreset(
            name = "Fountain Fine",
            tip = BrushTip.FOUNTAIN_NIB,
            tipRotation = SKETCH_ROTATION,
            size = 22.0f,
            opacity = 0.94f,
            hardness = 0.90f,
            particleNoise = 0.06f,
            grainDepth = 0.24f,
            grainType = GRAIN_LAID,
            grainScale = 0.95f,
            minDensity = 0.72f,
            maxDensity = 1.0f,
            tilt = 0.15f,
            flow = 1.0f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.28f, maxPercent = 1.0f),
            sizeVelocityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 0.72f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.68f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.72f, 1.0f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.35f),
            wetness = 0.16f,
            multiply = 0.66f,
            pooling = 0.28f,
            skip = 0.12f,
            jitter = 0.04f,
            paperBite = 0.22f
        ),
        // Vintage gold flex nib fountain pen: razor hairlines, rich swollen downstrokes & pooled ink sheen
        GraphitePreset(
            name = "Fountain Flex",
            tip = BrushTip.FOUNTAIN_NIB,
            tipRotation = SKETCH_ROTATION,
            size = 42.0f,
            opacity = 0.92f,
            hardness = 0.88f,
            particleNoise = 0.08f,
            grainDepth = 0.28f,
            grainType = GRAIN_LAID,
            grainScale = 0.95f,
            minDensity = 0.65f,
            maxDensity = 1.0f,
            tilt = 0.22f,
            flow = 1.0f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.09f, maxPercent = 1.0f),
            sizeVelocityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 1.0f, maxPercent = 0.56f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.58f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.65f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 0.45f),
            wetness = 0.24f,
            multiply = 0.72f,
            pooling = 0.38f,
            skip = 0.16f,
            jitter = 0.05f,
            paperBite = 0.26f
        ),
        // 1.1mm italic stub fountain nib locked at 35 deg for classic lettering & architectural ink
        GraphitePreset(
            name = "Fountain Stub",
            tip = BrushTip.STUB_NIB,
            tipRotation = TipRotation(degrees = 35f, followStylus = false),
            size = 38.0f,
            opacity = 0.92f,
            hardness = 0.90f,
            particleNoise = 0.05f,
            grainDepth = 0.22f,
            grainType = GRAIN_LAID,
            grainScale = 1.0f,
            minDensity = 0.75f,
            maxDensity = 1.0f,
            tilt = 0.10f,
            flow = 1.0f,
            sizeBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.64f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.66f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.75f, 1.0f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.0f),
            wetness = 0.20f,
            multiply = 0.68f,
            pooling = 0.26f,
            skip = 0.08f,
            jitter = 0.03f,
            paperBite = 0.20f
        ),
        // Steel comic G-Pen dip nib: ultra-sharp hairlines, explosive swell, slight ink starvation & drops
        GraphitePreset(
            name = "Dip Nib",
            tip = BrushTip.POINTED,
            tipRotation = SKETCH_ROTATION,
            size = 34.0f,
            opacity = 1.0f,
            hardness = 0.95f,
            particleNoise = 0.05f,
            grainDepth = 0.08f,
            grainType = GRAIN_SMOOTH,
            grainScale = 0.85f,
            minDensity = 0.82f,
            maxDensity = 1.0f,
            tilt = 0.12f,
            flow = 1.0f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.06f, maxPercent = 1.0f),
            sizeVelocityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 1.0f, maxPercent = 0.50f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.78f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.82f, 1.0f),
            tiltBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 0.25f),
            wetness = 0.12f,
            multiply = 0.45f,
            pooling = 0.32f,
            skip = 0.26f,
            jitter = 0.06f,
            paperBite = 0.14f
        ),
        // Fresco Belgian-style expressive rough editorial inker
        GraphitePreset(
            name = "Rough Inker",
            tip = BrushTip.FOUNTAIN_NIB,
            tipRotation = SKETCH_ROTATION,
            size = 40.0f,
            opacity = 0.96f,
            hardness = 0.84f,
            particleNoise = 0.32f,
            grainDepth = 0.58f,
            grainType = GRAIN_ROUGH,
            grainScale = 1.05f,
            minDensity = 0.62f,
            maxDensity = 1.0f,
            tilt = 0.30f,
            flow = 1.0f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.14f, maxPercent = 1.0f),
            sizeVelocityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 1.0f, maxPercent = 0.52f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.54f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.62f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 0.55f),
            wetness = 0.14f,
            multiply = 0.58f,
            pooling = 0.30f,
            skip = 0.44f,
            jitter = 0.24f,
            paperBite = 0.68f
        ),
        // Sumi split-hair dry brush inking
        GraphitePreset(
            name = "Dry Brush Ink",
            tip = BrushTip.BRISTLE,
            tipRotation = SKETCH_ROTATION,
            size = 76.0f,
            opacity = 0.92f,
            hardness = 0.76f,
            particleNoise = 0.48f,
            grainDepth = 0.84f,
            grainType = GRAIN_ROUGH,
            grainScale = 1.18f,
            minDensity = 0.46f,
            maxDensity = 1.0f,
            tilt = 0.75f,
            flow = 1.0f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.24f, maxPercent = 1.0f),
            sizeVelocityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 0.64f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.36f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.46f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            wetness = 0.08f,
            multiply = 0.40f,
            pooling = 0.18f,
            skip = 0.68f,
            jitter = 0.26f,
            paperBite = 0.80f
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
            sizeBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.35f),
            opacityBezier = PressureCurveDefaults.linearRange(0.11f, 1f),
            hardnessBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.45f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.28f, 0.92f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            pooling = 0.22f,
            skip = 0.56f,
            jitter = 0.30f,
            paperBite = 0.85f
        ),
        // Airy wispy willow/vine stick for light gesture underdrawings
        GraphitePreset(
            name = "Vine Charcoal",
            tip = BrushTip.DRY_CHARCOAL,
            tipRotation = SKETCH_ROTATION,
            size = 92.0f,
            opacity = 0.38f,
            hardness = 0.24f,
            particleNoise = 0.74f,
            grainDepth = 0.86f,
            grainType = GRAIN_LAID,
            grainScale = 1.15f,
            minDensity = 0.18f,
            maxDensity = 0.74f,
            tilt = 1.20f,
            flow = 1.0f,
            sizeBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.40f),
            opacityBezier = PressureCurveDefaults.linearRange(0.08f, 1f),
            hardnessBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.38f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.18f, 0.74f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            pooling = 0.10f,
            skip = 0.52f,
            jitter = 0.28f,
            paperBite = 0.78f
        ),
        // Firm waxy French Conte crayon with crisp edge bite and velvet blacks
        GraphitePreset(
            name = "Conté Crayon",
            tip = BrushTip.DRY_CHARCOAL,
            tipRotation = SKETCH_ROTATION,
            size = 56.0f,
            opacity = 0.72f,
            hardness = 0.52f,
            particleNoise = 0.62f,
            grainDepth = 0.82f,
            grainType = GRAIN_ROUGH,
            grainScale = 1.08f,
            minDensity = 0.34f,
            maxDensity = 0.96f,
            tilt = 0.90f,
            flow = 1.0f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.30f),
            opacityBezier = PressureCurveDefaults.linearRange(0.16f, 1f),
            hardnessBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.55f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.34f, 0.96f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            pooling = 0.16f,
            skip = 0.42f,
            jitter = 0.20f,
            paperBite = 0.86f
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
        // Matte chalky designer's gouache with velvet cotton tooth & subtle opaque lift
        GraphitePreset(
            name = "Opaque Gouache",
            tip = BrushTip.FILBERT,
            tipRotation = PAINT_ROTATION,
            size = 140.0f,
            opacity = 1.0f,
            hardness = 0.84f,
            particleNoise = 0.0f,
            grainDepth = 0.50f,
            grainType = GRAIN_WATERCOLOR,
            grainScale = 1.15f,
            minDensity = 0.65f,
            maxDensity = 1.0f,
            tilt = 0.50f,
            flow = 0.92f,
            spacing = 0.04f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.32f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.55f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.65f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            paperBite = 0.42f,
            colorMix = 0.16f,
            impasto = 0.16f
        ),
        // Broken dry-brush gouache / poster paint skimming rough paper peaks
        GraphitePreset(
            name = "Dry Gouache",
            tip = BrushTip.FLAT_BRUSH,
            tipRotation = PAINT_ROTATION,
            size = 152.0f,
            opacity = 0.96f,
            hardness = 0.72f,
            particleNoise = 0.0f,
            grainDepth = 0.78f,
            grainType = GRAIN_ROUGH,
            grainScale = 1.20f,
            minDensity = 0.40f,
            maxDensity = 1.0f,
            tilt = 0.85f,
            flow = 0.68f,
            spacing = 0.04f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.36f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.30f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.40f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            paperBite = 0.74f,
            colorMix = 0.12f,
            impasto = 0.18f
        ),
        // Firm creamy flat acrylic with satin bristle tracks
        GraphitePreset(
            name = "Acrylic Flat",
            tip = BrushTip.FLAT_BRUSH,
            tipRotation = PAINT_ROTATION,
            size = 148.0f,
            opacity = 0.98f,
            hardness = 0.82f,
            particleNoise = 0.0f,
            grainDepth = 0.46f,
            grainType = GRAIN_CANVAS,
            grainScale = 1.25f,
            minDensity = 0.58f,
            maxDensity = 1.0f,
            tilt = 0.60f,
            flow = 0.90f,
            spacing = 0.038f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.32f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.48f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.58f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            paperBite = 0.36f,
            colorMix = 0.30f,
            impasto = 0.48f
        ),
        // Heavy impasto hog-bristle flat with sculptural ridges & Kubelka-Munk wet mixing
        GraphitePreset(
            name = "Flat Bristle",
            tip = BrushTip.FLAT_BRUSH,
            tipRotation = PAINT_ROTATION,
            size = 160.0f,
            opacity = 1.0f,
            hardness = 0.78f,
            particleNoise = 0.0f,
            grainDepth = 0.54f,
            grainType = GRAIN_CANVAS,
            grainScale = 1.25f,
            minDensity = 0.58f,
            maxDensity = 1.0f,
            tilt = 0.65f,
            flow = 0.88f,
            spacing = 0.04f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.35f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.45f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.58f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            paperBite = 0.48f,
            colorMix = 0.52f,
            impasto = 0.80f
        ),
        // Loaded round bristle bundle for organic impasto brushwork, petals, and foliage
        GraphitePreset(
            name = "Round Bristle",
            tip = BrushTip.ROUND_BRISTLE,
            tipRotation = PAINT_ROTATION,
            size = 135.0f,
            opacity = 0.96f,
            hardness = 0.74f,
            particleNoise = 0.0f,
            grainDepth = 0.48f,
            grainType = GRAIN_CANVAS,
            grainScale = 1.20f,
            minDensity = 0.52f,
            maxDensity = 1.0f,
            tilt = 0.55f,
            flow = 0.86f,
            spacing = 0.04f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.30f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.35f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.52f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            paperBite = 0.42f,
            colorMix = 0.46f,
            impasto = 0.62f
        ),
        // Classic buttery wet-on-wet oil filbert: Kubelka-Munk mixing + combed bristle sheen (zero watercolor rim!)
        GraphitePreset(
            name = "Filbert Oil",
            tip = BrushTip.FILBERT,
            tipRotation = PAINT_ROTATION,
            size = 150.0f,
            opacity = 0.95f,
            hardness = 0.76f,
            particleNoise = 0.0f,
            grainDepth = 0.44f,
            grainType = GRAIN_CANVAS,
            grainScale = 1.35f,
            minDensity = 0.50f,
            maxDensity = 1.0f,
            tilt = 0.60f,
            flow = 0.82f,
            spacing = 0.04f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.30f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.35f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.50f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            wetness = 0.0f,
            paperBite = 0.34f,
            colorMix = 0.64f,
            impasto = 0.66f
        ),
        // Beveled sculptural palette knife with thick scraped ridges & broken canvas planes
        GraphitePreset(
            name = "Palette Knife",
            tip = BrushTip.PALETTE_KNIFE,
            tipRotation = PAINT_ROTATION,
            size = 180.0f,
            opacity = 1.0f,
            hardness = 0.94f,
            particleNoise = 0.0f,
            grainDepth = 0.36f,
            grainType = GRAIN_CANVAS,
            grainScale = 1.30f,
            minDensity = 0.82f,
            maxDensity = 1.0f,
            tilt = 0.70f,
            flow = 1.0f,
            spacing = 0.035f,
            sizeBezier = PressureCurveDefaults.FIRM.copy(minPercent = 0.45f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.LINEAR.copy(minPercent = 0.85f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(1.0f, 1.0f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            paperBite = 0.52f,
            colorMix = 0.42f,
            impasto = 0.92f
        ),
        // Soft painterly glazing & wet-on-wet Kubelka-Munk blending brush
        GraphitePreset(
            name = "Oil Blender",
            tip = BrushTip.FILBERT,
            tipRotation = PAINT_ROTATION,
            size = 175.0f,
            opacity = 0.56f,
            hardness = 0.28f,
            particleNoise = 0.0f,
            grainDepth = 0.28f,
            grainType = GRAIN_CANVAS,
            grainScale = 1.30f,
            minDensity = 0.22f,
            maxDensity = 0.86f,
            tilt = 0.55f,
            flow = 0.34f,
            spacing = 0.032f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.42f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.16f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.22f, 0.86f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            wetness = 0.0f,
            paperBite = 0.18f,
            colorMix = 0.86f,
            impasto = 0.16f
        ),
        // Translucent Copic-style alcohol design marker
        GraphitePreset(
            name = "Chisel Marker",
            tip = BrushTip.CHISEL,
            tipRotation = PAINT_ROTATION,
            size = 90.0f,
            opacity = 0.46f,
            hardness = 0.90f,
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
        // Luminous wet watercolor wash: unified puddle, soft Beer-Lambert coffee-ring & Kubelka-Munk glazing
        GraphitePreset(
            name = "Watercolor",
            tip = BrushTip.FILBERT,
            tipRotation = PAINT_ROTATION,
            size = 160.0f,
            opacity = 0.46f,
            hardness = 0.40f,
            particleNoise = 0.0f,
            grainDepth = 0.62f,
            grainType = GRAIN_WATERCOLOR,
            grainScale = 1.25f,
            minDensity = 0.34f,
            maxDensity = 0.92f,
            tilt = 0.50f,
            flow = 0.58f,
            spacing = 0.035f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.38f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.14f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.34f, 0.92f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            wetness = 0.78f,
            multiply = 0.20f,
            paperBite = 0.35f,
            colorMix = 0.65f
        ),
        // Atmospheric feathered wet-on-wet watercolor bloom wash
        GraphitePreset(
            name = "WC Soft",
            tip = BrushTip.ROUND,
            tipRotation = TipRotation.DEFAULT,
            size = 240.0f,
            opacity = 0.32f,
            hardness = 0.18f,
            particleNoise = 0.0f,
            grainDepth = 0.52f,
            grainType = GRAIN_WATERCOLOR,
            grainScale = 1.40f,
            minDensity = 0.24f,
            maxDensity = 0.80f,
            tilt = 0.30f,
            flow = 0.42f,
            spacing = 0.03f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.45f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.10f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.24f, 0.80f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 0.60f),
            wetness = 0.88f,
            multiply = 0.14f,
            paperBite = 0.25f,
            colorMix = 0.74f
        ),
        // Controlled pointed sable watercolor brush for botanicals, eyes, and crisp glazes
        GraphitePreset(
            name = "WC Detail",
            tip = BrushTip.POINTED,
            tipRotation = PAINT_ROTATION,
            size = 76.0f,
            opacity = 0.68f,
            hardness = 0.66f,
            particleNoise = 0.0f,
            grainDepth = 0.46f,
            grainType = GRAIN_WATERCOLOR,
            grainScale = 1.0f,
            minDensity = 0.42f,
            maxDensity = 0.96f,
            tilt = 0.40f,
            flow = 0.74f,
            spacing = 0.035f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.12f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.22f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.42f, 0.96f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 0.80f),
            wetness = 0.62f,
            multiply = 0.20f,
            paperBite = 0.28f,
            colorMix = 0.50f
        ),
        // Rough cotton dry-brush watercolor leaving crisp sparkling paper highlights
        GraphitePreset(
            name = "WC Dry",
            tip = BrushTip.FLAT_BRUSH,
            tipRotation = PAINT_ROTATION,
            size = 148.0f,
            opacity = 0.58f,
            hardness = 0.58f,
            particleNoise = 0.0f,
            grainDepth = 0.82f,
            grainType = GRAIN_ROUGH,
            grainScale = 1.25f,
            minDensity = 0.34f,
            maxDensity = 0.92f,
            tilt = 0.70f,
            flow = 0.64f,
            spacing = 0.04f,
            sizeBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.34f, maxPercent = 1.0f),
            opacityBezier = PressureCurveDefaults.SOFT.copy(minPercent = 0.18f, maxPercent = 1.0f),
            flowBezier = PressureCurveDefaults.linearRange(0.34f, 0.92f),
            tiltBezier = PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f),
            wetness = 0.52f,
            multiply = 0.16f,
            paperBite = 0.72f,
            colorMix = 0.42f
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
    val colorMix: Float = 0.0f,
    val impasto: Float = 0.0f,
    val tip: BrushTip = BrushTip.ROUND,
    val tipRotation: TipRotation = TipRotation.DEFAULT,
    val isCustom: Boolean = false
)
