package app.goodboy13.milton.core.brush

import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.model.BezierControlPoints
import app.goodboy13.milton.core.model.PressureCurveDefaults

/**
 * A single stamped raster dab in world coordinates.
 */
data class BrushDab(
    val x: Float,
    val y: Float,
    val radius: Float,
    val alpha: Float,
    val colorRgb: Int,
    val isEraser: Boolean = false,
    val hardness: Float = 0.85f,
    val brushMode: Int = 0, // Packed engine and tip, see BrushTip.pack
    val pressure: Float = 0.5f,
    val tilt: Float = 0.0f,
    val strokeId: Long = 0L,
    val flow: Float = 1.0f,
    val arcLength: Float = 0.0f,
    val skipFactor: Float = 0.0f,
    val poolFactor: Float = 0.0f,
    val dirX: Float = 1.0f,
    val dirY: Float = 0.0f
)

enum class BrushType(val displayName: String) {
    PEN("Pen"),
    PENCIL("Sketch"),
    PAINTBRUSH("Paint"),
    ERASER("Eraser"),
    LASSO("Lasso"),
    LIQUIFY("Liquify")
}

data class BrushProperties(
    var brushType: BrushType = BrushType.PENCIL,
    var size: Float = BrushDefaults.getDefaultSize(BrushType.PENCIL),
    var colorRgb: Int = PaletteDefaults.DEFAULT_BRUSH_COLOR,
    var opacity: Float = BrushDefaults.getDefaultOpacity(BrushType.PENCIL),
    var spacing: Float = BrushDefaults.getDefaultSpacing(BrushType.PENCIL),
    var hardness: Float = BrushDefaults.getDefaultHardness(BrushType.PENCIL),
    var tilt: Float = BrushDefaults.getDefaultTilt(BrushType.PENCIL),
    var flow: Float = BrushDefaults.getDefaultFlow(BrushType.PENCIL),
    var isEraser: Boolean = BrushDefaults.getDefaultIsEraser(BrushType.PENCIL),
    var brushMode: Int = BrushDefaults.getDefaultBrushMode(BrushType.PENCIL),
    var sizeBezierConfig: BezierControlPoints = BrushDefaults.getDefaultSizeBezier(BrushType.PENCIL),
    var sizeVelocityBezierConfig: BezierControlPoints = BrushDefaults.getDefaultSizeVelocityBezier(BrushType.PENCIL),
    var opacityBezierConfig: BezierControlPoints = BrushDefaults.getDefaultOpacityBezier(BrushType.PENCIL),
    var opacityVelocityBezierConfig: BezierControlPoints = BrushDefaults.getDefaultOpacityVelocityBezier(BrushType.PENCIL),
    var hardnessBezierConfig: BezierControlPoints = BrushDefaults.getDefaultHardnessBezier(BrushType.PENCIL),
    var hardnessVelocityBezierConfig: BezierControlPoints = BrushDefaults.getDefaultHardnessVelocityBezier(BrushType.PENCIL),
    var flowBezierConfig: BezierControlPoints = BrushDefaults.getDefaultFlowBezier(BrushType.PENCIL),
    var flowVelocityBezierConfig: BezierControlPoints = BrushDefaults.getDefaultFlowVelocityBezier(BrushType.PENCIL),
    var tiltBezierConfig: BezierControlPoints = BrushDefaults.getDefaultTiltBezier(BrushType.PENCIL),
    var grainType: Int = BrushDefaults.getDefaultGrainType(BrushType.PENCIL),
    var grainScale: Float = BrushDefaults.getDefaultGrainScale(BrushType.PENCIL),
    var grainDepth: Float = BrushDefaults.getDefaultGrainDepth(BrushType.PENCIL),
    var grainRotation: Float = BrushDefaults.getDefaultGrainRotation(BrushType.PENCIL),
    var particleNoise: Float = BrushDefaults.DEFAULT_PARTICLE_NOISE,
    var minDensity: Float = BrushDefaults.DEFAULT_MIN_DENSITY,
    var maxDensity: Float = BrushDefaults.DEFAULT_MAX_DENSITY,
    var wetness: Float = BrushDefaults.getDefaultWetness(BrushType.PENCIL),
    var multiply: Float = BrushDefaults.getDefaultMultiply(BrushType.PENCIL),
    var pooling: Float = BrushDefaults.getDefaultPooling(BrushType.PENCIL),
    var skip: Float = BrushDefaults.getDefaultSkip(BrushType.PENCIL),
    var jitter: Float = BrushDefaults.getDefaultJitter(BrushType.PENCIL),
    var paperBite: Float = BrushDefaults.getDefaultPaperBite(BrushType.PENCIL),
    var colorMix: Float = BrushDefaults.getDefaultColorMix(BrushType.PENCIL),
    var impasto: Float = BrushDefaults.getDefaultImpasto(BrushType.PENCIL),
    var activePreset: String = BrushDefaults.DEFAULT_GRAPHITE_PRESET,
    var activePaintPreset: String = BrushDefaults.DEFAULT_PAINT_PRESET,
    var pencilTip: BrushTip = BrushTip.GRAPHITE,
    var pencilRotation: TipRotation = BrushDefaults.SKETCH_ROTATION,
    var paintTip: BrushTip = BrushTip.ROUND,
    var paintRotation: TipRotation = BrushDefaults.PAINT_ROTATION
) {
    val tip: BrushTip
        get() = when (brushType) {
            BrushType.PENCIL -> pencilTip
            BrushType.PAINTBRUSH -> paintTip
            else -> BrushTip.ROUND
        }

    val tipRotation: TipRotation
        get() = when {
            brushType == BrushType.PENCIL && tip != BrushTip.ROUND && tip != BrushTip.BALLPOINT -> pencilRotation
            brushType == BrushType.PAINTBRUSH && tip != BrushTip.ROUND && tip != BrushTip.BALLPOINT -> paintRotation
            else -> TipRotation.DEFAULT
        }

    val dabMode: Int get() = tip.pack(brushMode)

    // The size curve sets taper. Keep a sub-pixel floor for continuous hairlines.
    val minRadius: Float
        get() = if (brushType == BrushType.PENCIL || brushType == BrushType.PAINTBRUSH) 0.75f else (size * 0.10f).coerceIn(1.2f, 20f)

    // Legacy alias
    var bezierConfig: BezierControlPoints
        get() = sizeBezierConfig
        set(value) { sizeBezierConfig = value }

    private val savedSizes = BrushType.values().associateWith { BrushDefaults.getDefaultSize(it) }.toMutableMap()
    private val savedOpacities = BrushType.values().associateWith { BrushDefaults.getDefaultOpacity(it) }.toMutableMap()
    private val savedTilts = BrushType.values().associateWith { BrushDefaults.getDefaultTilt(it) }.toMutableMap()
    private val savedFlows = BrushType.values().associateWith { BrushDefaults.getDefaultFlow(it) }.toMutableMap()
    private val savedHardnesses = BrushType.values().associateWith { BrushDefaults.getDefaultHardness(it) }.toMutableMap()
    private val savedSpacings = BrushType.values().associateWith { BrushDefaults.getDefaultSpacing(it) }.toMutableMap()
    private val savedSizeBeziers = BrushType.values().associateWith { BrushDefaults.getDefaultSizeBezier(it) }.toMutableMap()
    private val savedSizeVelocityBeziers = BrushType.values().associateWith { BrushDefaults.getDefaultSizeVelocityBezier(it) }.toMutableMap()
    private val savedOpacityBeziers = BrushType.values().associateWith { BrushDefaults.getDefaultOpacityBezier(it) }.toMutableMap()
    private val savedOpacityVelocityBeziers = BrushType.values().associateWith { BrushDefaults.getDefaultOpacityVelocityBezier(it) }.toMutableMap()
    private val savedHardnessBeziers = BrushType.values().associateWith { BrushDefaults.getDefaultHardnessBezier(it) }.toMutableMap()
    private val savedHardnessVelocityBeziers = BrushType.values().associateWith { BrushDefaults.getDefaultHardnessVelocityBezier(it) }.toMutableMap()
    private val savedFlowBeziers = BrushType.values().associateWith { BrushDefaults.getDefaultFlowBezier(it) }.toMutableMap()
    private val savedFlowVelocityBeziers = BrushType.values().associateWith { BrushDefaults.getDefaultFlowVelocityBezier(it) }.toMutableMap()
    private val savedTiltBeziers = BrushType.values().associateWith { BrushDefaults.getDefaultTiltBezier(it) }.toMutableMap()
    private val savedGrainTypes = BrushType.values().associateWith { BrushDefaults.getDefaultGrainType(it) }.toMutableMap()
    private val savedGrainScales = BrushType.values().associateWith { BrushDefaults.getDefaultGrainScale(it) }.toMutableMap()
    private val savedGrainDepths = BrushType.values().associateWith { BrushDefaults.getDefaultGrainDepth(it) }.toMutableMap()
    private val savedGrainRotations = BrushType.values().associateWith { BrushDefaults.getDefaultGrainRotation(it) }.toMutableMap()
    private val savedParticleNoises = BrushType.values().associateWith { BrushDefaults.DEFAULT_PARTICLE_NOISE }.toMutableMap()
    private val savedMinDensities = BrushType.values().associateWith { BrushDefaults.DEFAULT_MIN_DENSITY }.toMutableMap()
    private val savedMaxDensities = BrushType.values().associateWith { BrushDefaults.DEFAULT_MAX_DENSITY }.toMutableMap()
    private val savedWetnesses = BrushType.values().associateWith { BrushDefaults.getDefaultWetness(it) }.toMutableMap()
    private val savedMultiplies = BrushType.values().associateWith { BrushDefaults.getDefaultMultiply(it) }.toMutableMap()
    private val savedPoolings = BrushType.values().associateWith { BrushDefaults.getDefaultPooling(it) }.toMutableMap()
    private val savedSkips = BrushType.values().associateWith { BrushDefaults.getDefaultSkip(it) }.toMutableMap()
    private val savedJitters = BrushType.values().associateWith { BrushDefaults.getDefaultJitter(it) }.toMutableMap()
    private val savedPaperBites = BrushType.values().associateWith { BrushDefaults.getDefaultPaperBite(it) }.toMutableMap()
    private val savedColorMixes = BrushType.values().associateWith { BrushDefaults.getDefaultColorMix(it) }.toMutableMap()
    private val savedImpastos = BrushType.values().associateWith { BrushDefaults.getDefaultImpasto(it) }.toMutableMap()

    fun applyGraphitePreset(preset: app.goodboy13.milton.core.constants.GraphitePreset) {
        if (brushType == BrushType.PAINTBRUSH) {
            activePaintPreset = preset.name
            paintTip = preset.tip
            paintRotation = preset.tipRotation
        } else {
            activePreset = preset.name
            pencilTip = preset.tip
            pencilRotation = preset.tipRotation
        }
        size = preset.size
        opacity = preset.opacity
        spacing = preset.spacing.coerceIn(0.02f, 0.35f)
        hardness = preset.hardness
        particleNoise = preset.particleNoise
        grainDepth = preset.grainDepth
        grainType = preset.grainType
        grainScale = preset.grainScale
        grainRotation = preset.grainRotation
        minDensity = preset.minDensity
        maxDensity = preset.maxDensity
        wetness = preset.wetness
        multiply = preset.multiply
        pooling = preset.pooling
        skip = preset.skip
        jitter = preset.jitter
        paperBite = preset.paperBite
        colorMix = preset.colorMix
        impasto = preset.impasto
        tilt = preset.tilt
        flow = preset.flow
        sizeBezierConfig = preset.sizeBezier
        sizeVelocityBezierConfig = preset.sizeVelocityBezier
        opacityBezierConfig = preset.opacityBezier
        opacityVelocityBezierConfig = preset.opacityVelocityBezier
        hardnessBezierConfig = preset.hardnessBezier
        hardnessVelocityBezierConfig = preset.hardnessVelocityBezier
        flowBezierConfig = preset.flowBezier
        flowVelocityBezierConfig = preset.flowVelocityBezier
        tiltBezierConfig = preset.tiltBezier
    }

    fun applyPreset(type: BrushType, saveCurrentFirst: Boolean = true) {
        if (saveCurrentFirst) {
            savedSizes[brushType] = size
            savedOpacities[brushType] = opacity
            savedTilts[brushType] = tilt
            savedFlows[brushType] = flow
            savedHardnesses[brushType] = hardness
            savedSpacings[brushType] = spacing
            savedSizeBeziers[brushType] = sizeBezierConfig
            savedSizeVelocityBeziers[brushType] = sizeVelocityBezierConfig
            savedOpacityBeziers[brushType] = opacityBezierConfig
            savedOpacityVelocityBeziers[brushType] = opacityVelocityBezierConfig
            savedHardnessBeziers[brushType] = hardnessBezierConfig
            savedHardnessVelocityBeziers[brushType] = hardnessVelocityBezierConfig
            savedFlowBeziers[brushType] = flowBezierConfig
            savedFlowVelocityBeziers[brushType] = flowVelocityBezierConfig
            savedTiltBeziers[brushType] = tiltBezierConfig
            savedGrainTypes[brushType] = grainType
            savedGrainScales[brushType] = grainScale
            savedGrainDepths[brushType] = grainDepth
            savedGrainRotations[brushType] = grainRotation
            savedParticleNoises[brushType] = particleNoise
            savedMinDensities[brushType] = minDensity
            savedMaxDensities[brushType] = maxDensity
            savedWetnesses[brushType] = wetness
            savedMultiplies[brushType] = multiply
            savedPoolings[brushType] = pooling
            savedSkips[brushType] = skip
            savedJitters[brushType] = jitter
            savedPaperBites[brushType] = paperBite
            savedColorMixes[brushType] = colorMix
            savedImpastos[brushType] = impasto
        }

        brushType = type
        size = savedSizes[type] ?: BrushDefaults.getDefaultSize(type)
        opacity = savedOpacities[type] ?: BrushDefaults.getDefaultOpacity(type)
        tilt = savedTilts[type] ?: BrushDefaults.getDefaultTilt(type)
        flow = savedFlows[type] ?: BrushDefaults.getDefaultFlow(type)
        hardness = savedHardnesses[type] ?: BrushDefaults.getDefaultHardness(type)
        sizeBezierConfig = savedSizeBeziers[type] ?: BrushDefaults.getDefaultSizeBezier(type)
        sizeVelocityBezierConfig = savedSizeVelocityBeziers[type] ?: BrushDefaults.getDefaultSizeVelocityBezier(type)
        opacityBezierConfig = savedOpacityBeziers[type] ?: BrushDefaults.getDefaultOpacityBezier(type)
        opacityVelocityBezierConfig = savedOpacityVelocityBeziers[type] ?: BrushDefaults.getDefaultOpacityVelocityBezier(type)
        hardnessBezierConfig = savedHardnessBeziers[type] ?: BrushDefaults.getDefaultHardnessBezier(type)
        hardnessVelocityBezierConfig = savedHardnessVelocityBeziers[type] ?: BrushDefaults.getDefaultHardnessVelocityBezier(type)
        flowBezierConfig = savedFlowBeziers[type] ?: BrushDefaults.getDefaultFlowBezier(type)
        flowVelocityBezierConfig = savedFlowVelocityBeziers[type] ?: BrushDefaults.getDefaultFlowVelocityBezier(type)
        tiltBezierConfig = savedTiltBeziers[type] ?: BrushDefaults.getDefaultTiltBezier(type)
        grainType = savedGrainTypes[type] ?: BrushDefaults.getDefaultGrainType(type)
        grainScale = savedGrainScales[type] ?: BrushDefaults.getDefaultGrainScale(type)
        grainDepth = savedGrainDepths[type] ?: BrushDefaults.getDefaultGrainDepth(type)
        grainRotation = savedGrainRotations[type] ?: BrushDefaults.getDefaultGrainRotation(type)
        particleNoise = savedParticleNoises[type] ?: BrushDefaults.DEFAULT_PARTICLE_NOISE
        minDensity = savedMinDensities[type] ?: BrushDefaults.DEFAULT_MIN_DENSITY
        maxDensity = savedMaxDensities[type] ?: BrushDefaults.DEFAULT_MAX_DENSITY
        wetness = savedWetnesses[type] ?: BrushDefaults.getDefaultWetness(type)
        multiply = savedMultiplies[type] ?: BrushDefaults.getDefaultMultiply(type)
        pooling = savedPoolings[type] ?: BrushDefaults.getDefaultPooling(type)
        skip = savedSkips[type] ?: BrushDefaults.getDefaultSkip(type)
        jitter = savedJitters[type] ?: BrushDefaults.getDefaultJitter(type)
        paperBite = savedPaperBites[type] ?: BrushDefaults.getDefaultPaperBite(type)
        colorMix = savedColorMixes[type] ?: BrushDefaults.getDefaultColorMix(type)
        impasto = savedImpastos[type] ?: BrushDefaults.getDefaultImpasto(type)

        val preset = BrushDefaults.getPreset(type)
        spacing = if (type == BrushType.PAINTBRUSH) {
            savedSpacings[type] ?: preset.spacing
        } else {
            preset.spacing
        }
        brushMode = preset.brushMode
        isEraser = preset.isEraser
    }

    fun loadPreferences(context: android.content.Context) {
        for (t in BrushType.values()) {
            savedSizes[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolSize(context, t, savedSizes[t] ?: BrushDefaults.getDefaultSize(t))
            savedOpacities[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolOpacity(context, t, savedOpacities[t] ?: BrushDefaults.getDefaultOpacity(t))
            savedTilts[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolTilt(context, t, savedTilts[t] ?: BrushDefaults.getDefaultTilt(t))
            savedFlows[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolFlow(context, t, savedFlows[t] ?: BrushDefaults.getDefaultFlow(t))
            savedHardnesses[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolHardness(context, t, savedHardnesses[t] ?: BrushDefaults.getDefaultHardness(t))
            savedSpacings[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolSpacing(context, t, savedSpacings[t] ?: BrushDefaults.getDefaultSpacing(t))
            savedSizeBeziers[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolSizeBezier(context, t, savedSizeBeziers[t] ?: BrushDefaults.getDefaultSizeBezier(t))
            savedSizeVelocityBeziers[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolSizeVelocityBezier(context, t, savedSizeVelocityBeziers[t] ?: BrushDefaults.getDefaultSizeVelocityBezier(t))
            savedOpacityBeziers[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolOpacityBezier(context, t, savedOpacityBeziers[t] ?: BrushDefaults.getDefaultOpacityBezier(t))
            savedOpacityVelocityBeziers[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolOpacityVelocityBezier(context, t, savedOpacityVelocityBeziers[t] ?: BrushDefaults.getDefaultOpacityVelocityBezier(t))
            savedHardnessBeziers[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolHardnessBezier(context, t, savedHardnessBeziers[t] ?: BrushDefaults.getDefaultHardnessBezier(t))
            savedHardnessVelocityBeziers[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolHardnessVelocityBezier(context, t, savedHardnessVelocityBeziers[t] ?: BrushDefaults.getDefaultHardnessVelocityBezier(t))
            val minD = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolMinDensity(context, t, savedMinDensities[t] ?: BrushDefaults.DEFAULT_MIN_DENSITY)
            val maxD = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolMaxDensity(context, t, savedMaxDensities[t] ?: BrushDefaults.DEFAULT_MAX_DENSITY)
            savedMinDensities[t] = minD
            savedMaxDensities[t] = maxD
            val fallbackFlowBezier = if (t == BrushType.PENCIL) {
                PressureCurveDefaults.linearRange(minD, maxD)
            } else {
                savedFlowBeziers[t] ?: BrushDefaults.getDefaultFlowBezier(t)
            }
            savedFlowBeziers[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolFlowBezier(context, t, fallbackFlowBezier)
            savedFlowVelocityBeziers[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolFlowVelocityBezier(context, t, savedFlowVelocityBeziers[t] ?: BrushDefaults.getDefaultFlowVelocityBezier(t))
            savedTiltBeziers[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolTiltBezier(context, t, savedTiltBeziers[t] ?: BrushDefaults.getDefaultTiltBezier(t))
            savedGrainTypes[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolGrainType(context, t, savedGrainTypes[t] ?: BrushDefaults.getDefaultGrainType(t))
            savedGrainScales[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolGrainScale(context, t, savedGrainScales[t] ?: BrushDefaults.getDefaultGrainScale(t))
            savedGrainDepths[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolGrainDepth(context, t, savedGrainDepths[t] ?: BrushDefaults.getDefaultGrainDepth(t))
            savedGrainRotations[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolGrainRotation(context, t, savedGrainRotations[t] ?: BrushDefaults.getDefaultGrainRotation(t))
            savedParticleNoises[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolParticleNoise(context, t, savedParticleNoises[t] ?: BrushDefaults.DEFAULT_PARTICLE_NOISE)
            savedWetnesses[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolWetness(context, t, savedWetnesses[t] ?: BrushDefaults.getDefaultWetness(t))
            savedMultiplies[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolMultiply(context, t, savedMultiplies[t] ?: BrushDefaults.getDefaultMultiply(t))
            savedPoolings[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolPooling(context, t, savedPoolings[t] ?: BrushDefaults.getDefaultPooling(t))
            savedSkips[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolSkip(context, t, savedSkips[t] ?: BrushDefaults.getDefaultSkip(t))
            savedJitters[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolJitter(context, t, savedJitters[t] ?: BrushDefaults.getDefaultJitter(t))
            savedPaperBites[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolPaperBite(context, t, savedPaperBites[t] ?: BrushDefaults.getDefaultPaperBite(t))
            savedColorMixes[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolColorMix(context, t, savedColorMixes[t] ?: BrushDefaults.getDefaultColorMix(t))
            savedImpastos[t] = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolImpasto(context, t, savedImpastos[t] ?: BrushDefaults.getDefaultImpasto(t))
        }
        val loadedPreset = app.goodboy13.milton.core.preferences.ToolPreferences.loadToolActivePreset(
            context,
            BrushDefaults.DEFAULT_GRAPHITE_PRESET
        )
        val customPresets = app.goodboy13.milton.core.preferences.ToolPreferences.loadCustomPresets(context)
        val selected = (BrushDefaults.GRAPHITE_PRESETS + customPresets).firstOrNull { it.name == loadedPreset }
        val loadedPaintPreset = app.goodboy13.milton.core.preferences.ToolPreferences.loadActivePaintPreset(
            context,
            BrushDefaults.DEFAULT_PAINT_PRESET
        )
        val customPaintPresets = app.goodboy13.milton.core.preferences.ToolPreferences.loadCustomPaintPresets(context)
        val selectedPaint = (BrushDefaults.PAINT_PRESETS + customPaintPresets).firstOrNull { it.name == loadedPaintPreset }
        val active = app.goodboy13.milton.core.preferences.ToolPreferences.loadActiveBrushType(context)

        activePreset = selected?.name ?: BrushDefaults.DEFAULT_GRAPHITE_PRESET
        if (selected == null) {
            app.goodboy13.milton.core.preferences.ToolPreferences.saveToolActivePreset(context, activePreset)
            pencilTip = BrushTip.GRAPHITE
            pencilRotation = BrushDefaults.SKETCH_ROTATION
        } else {
            pencilTip = app.goodboy13.milton.core.preferences.ToolPreferences.loadPencilTip(context, selected.tip)
            pencilRotation = app.goodboy13.milton.core.preferences.ToolPreferences.loadTipRotation(context, selected.tipRotation)
        }
        activePaintPreset = selectedPaint?.name ?: BrushDefaults.DEFAULT_PAINT_PRESET
        if (selectedPaint == null) {
            app.goodboy13.milton.core.preferences.ToolPreferences.saveActivePaintPreset(context, activePaintPreset)
            paintTip = BrushTip.ROUND
            paintRotation = BrushDefaults.PAINT_ROTATION
        } else {
            paintTip = app.goodboy13.milton.core.preferences.ToolPreferences.loadPaintTip(context, selectedPaint.tip)
            paintRotation = app.goodboy13.milton.core.preferences.ToolPreferences.loadPaintTipRotation(context, selectedPaint.tipRotation)
        }
        applyPreset(active, saveCurrentFirst = false)
    }

    fun savePreferences(context: android.content.Context) {
        savedSizes[brushType] = size
        savedOpacities[brushType] = opacity
        savedTilts[brushType] = tilt
        savedFlows[brushType] = flow
        savedHardnesses[brushType] = hardness
        savedSpacings[brushType] = spacing
        savedSizeBeziers[brushType] = sizeBezierConfig
        savedSizeVelocityBeziers[brushType] = sizeVelocityBezierConfig
        savedOpacityBeziers[brushType] = opacityBezierConfig
        savedOpacityVelocityBeziers[brushType] = opacityVelocityBezierConfig
        savedHardnessBeziers[brushType] = hardnessBezierConfig
        savedHardnessVelocityBeziers[brushType] = hardnessVelocityBezierConfig
        savedFlowBeziers[brushType] = flowBezierConfig
        savedFlowVelocityBeziers[brushType] = flowVelocityBezierConfig
        savedTiltBeziers[brushType] = tiltBezierConfig
        savedGrainTypes[brushType] = grainType
        savedGrainScales[brushType] = grainScale
        savedGrainDepths[brushType] = grainDepth
        savedGrainRotations[brushType] = grainRotation
        savedParticleNoises[brushType] = particleNoise
        savedMinDensities[brushType] = minDensity
        savedMaxDensities[brushType] = maxDensity
        savedWetnesses[brushType] = wetness
        savedMultiplies[brushType] = multiply
        savedPoolings[brushType] = pooling
        savedSkips[brushType] = skip
        savedJitters[brushType] = jitter
        savedPaperBites[brushType] = paperBite
        savedColorMixes[brushType] = colorMix
        savedImpastos[brushType] = impasto
        app.goodboy13.milton.core.preferences.ToolPreferences.saveToolActivePreset(context, activePreset)
        app.goodboy13.milton.core.preferences.ToolPreferences.saveActivePaintPreset(context, activePaintPreset)
        app.goodboy13.milton.core.preferences.ToolPreferences.savePencilTip(context, pencilTip)
        app.goodboy13.milton.core.preferences.ToolPreferences.saveTipRotation(context, pencilRotation)
        app.goodboy13.milton.core.preferences.ToolPreferences.savePaintTip(context, paintTip)
        app.goodboy13.milton.core.preferences.ToolPreferences.savePaintTipRotation(context, paintRotation)
        app.goodboy13.milton.core.preferences.ToolPreferences.saveActiveBrushType(context, brushType)
        for (t in BrushType.values()) {
            savedSizes[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolSize(context, t, it) }
            savedOpacities[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolOpacity(context, t, it) }
            savedTilts[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolTilt(context, t, it) }
            savedFlows[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolFlow(context, t, it) }
            savedHardnesses[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolHardness(context, t, it) }
            savedSpacings[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolSpacing(context, t, it) }
            savedSizeBeziers[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolSizeBezier(context, t, it) }
            savedSizeVelocityBeziers[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolSizeVelocityBezier(context, t, it) }
            savedOpacityBeziers[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolOpacityBezier(context, t, it) }
            savedOpacityVelocityBeziers[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolOpacityVelocityBezier(context, t, it) }
            savedHardnessBeziers[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolHardnessBezier(context, t, it) }
            savedHardnessVelocityBeziers[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolHardnessVelocityBezier(context, t, it) }
            savedFlowBeziers[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolFlowBezier(context, t, it) }
            savedFlowVelocityBeziers[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolFlowVelocityBezier(context, t, it) }
            savedTiltBeziers[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolTiltBezier(context, t, it) }
            savedGrainTypes[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolGrainType(context, t, it) }
            savedGrainScales[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolGrainScale(context, t, it) }
            savedGrainDepths[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolGrainDepth(context, t, it) }
            savedGrainRotations[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolGrainRotation(context, t, it) }
            savedParticleNoises[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolParticleNoise(context, t, it) }
            savedMinDensities[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolMinDensity(context, t, it) }
            savedMaxDensities[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolMaxDensity(context, t, it) }
            savedWetnesses[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolWetness(context, t, it) }
            savedMultiplies[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolMultiply(context, t, it) }
            savedPoolings[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolPooling(context, t, it) }
            savedSkips[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolSkip(context, t, it) }
            savedJitters[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolJitter(context, t, it) }
            savedPaperBites[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolPaperBite(context, t, it) }
            savedColorMixes[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolColorMix(context, t, it) }
            savedImpastos[t]?.let { app.goodboy13.milton.core.preferences.ToolPreferences.saveToolImpasto(context, t, it) }
        }
    }
}
