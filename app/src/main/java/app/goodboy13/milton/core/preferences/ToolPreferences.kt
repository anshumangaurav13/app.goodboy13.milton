package app.goodboy13.milton.core.preferences

import android.content.Context
import android.content.SharedPreferences
import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.brush.TipRotation
import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.core.constants.ColorWheelMode
import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.model.BezierControlPoints
import app.goodboy13.milton.core.model.PressureCurveDefaults

/**
 * Persists and restores brush tool parameters, pressure curves, and recent colors
 * across application restarts using Android SharedPreferences.
 */
object ToolPreferences {

    private const val PREFS_NAME = "milton_tool_preferences"

    private const val KEY_ACTIVE_BRUSH_TYPE = "active_brush_type"
    private const val KEY_BRUSH_COLOR = "brush_color"
    private const val KEY_RECENT_COLORS = "recent_colors"
    private const val KEY_STABILIZER = "stabilizer"
    private const val KEY_STROKE_PREDICTION = "stroke_prediction_enabled"
    private const val KEY_COLOR_WHEEL_MODE = "color_wheel_mode"

    // Default values from single source of truth
    val DEFAULT_RECENT_COLORS = PaletteDefaults.DEFAULT_RECENT_COLORS

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun saveActiveBrushType(context: Context, type: BrushType) {
        getPrefs(context).edit().putString(KEY_ACTIVE_BRUSH_TYPE, type.name).apply()
    }

    fun loadActiveBrushType(context: Context): BrushType {
        val name = getPrefs(context).getString(KEY_ACTIVE_BRUSH_TYPE, BrushType.PENCIL.name)
        return try {
            BrushType.valueOf(name ?: BrushType.PENCIL.name)
        } catch (_: Exception) {
            BrushType.PENCIL
        }
    }

    // --- Per-Tool Size ---
    fun saveToolSize(context: Context, type: BrushType, size: Float) {
        getPrefs(context).edit().putFloat("size_${type.name}", size).apply()
    }

    fun loadToolSize(context: Context, type: BrushType, defaultSize: Float = BrushDefaults.getDefaultSize(type)): Float {
        return getPrefs(context).getFloat("size_${type.name}", defaultSize)
    }

    // --- Per-Tool Opacity ---
    fun saveToolOpacity(context: Context, type: BrushType, opacity: Float) {
        getPrefs(context).edit().putFloat("opacity_${type.name}", opacity).apply()
    }

    fun loadToolOpacity(context: Context, type: BrushType, defaultOpacity: Float = BrushDefaults.getDefaultOpacity(type)): Float {
        return getPrefs(context).getFloat("opacity_${type.name}", defaultOpacity)
    }

    // --- Global stroke stabilization ---
    fun loadStabilizer(context: Context): Float {
        val prefs = getPrefs(context)
        if (prefs.contains(KEY_STABILIZER)) {
            return prefs.getFloat(KEY_STABILIZER, BrushDefaults.DEFAULT_STABILIZER)
        }

        // Carry over the last active tool once, honoring the old zero-default migration.
        val active = loadActiveBrushType(context)
        val previous = prefs.getFloat("stabilizer_${active.name}", BrushDefaults.DEFAULT_STABILIZER)
        val oldDefault = !prefs.getBoolean("migrated_stabilizer_zero_v1", false) &&
            previous in listOf(0.10f, 0.08f, 0.05f, 0.06f, 0.03f)
        val initial = if (oldDefault) BrushDefaults.DEFAULT_STABILIZER else previous.coerceIn(0f, 1f)
        val editor = prefs.edit().putFloat(KEY_STABILIZER, initial)
        for (type in BrushType.entries) editor.remove("stabilizer_${type.name}")
        editor.remove("migrated_stabilizer_zero_v1").apply()
        return initial
    }

    fun saveStabilizer(context: Context, stabilizer: Float) {
        getPrefs(context).edit().putFloat(KEY_STABILIZER, stabilizer).apply()
    }

    // --- Per-Tool Hardness (Graphite Grade) ---
    fun saveToolHardness(context: Context, type: BrushType, hardness: Float) {
        getPrefs(context).edit().putFloat("hardness_${type.name}", hardness).apply()
    }

    fun loadToolHardness(context: Context, type: BrushType, defaultHardness: Float = BrushDefaults.getDefaultHardness(type)): Float {
        return getPrefs(context).getFloat("hardness_${type.name}", defaultHardness)
    }

    // --- Per-Tool Spacing ---
    fun saveToolSpacing(context: Context, type: BrushType, spacing: Float) {
        getPrefs(context).edit().putFloat("spacing_${type.name}", spacing).apply()
    }

    fun loadToolSpacing(context: Context, type: BrushType, defaultSpacing: Float = BrushDefaults.getDefaultSpacing(type)): Float {
        return getPrefs(context).getFloat("spacing_${type.name}", defaultSpacing)
    }

    // --- Per-Tool Tilt Sensitivity / Effect ---
    fun saveToolTilt(context: Context, type: BrushType, tilt: Float) {
        getPrefs(context).edit().putFloat("tilt_${type.name}", tilt).apply()
    }

    fun loadToolTilt(context: Context, type: BrushType, defaultTilt: Float = BrushDefaults.getDefaultTilt(type)): Float {
        return getPrefs(context).getFloat("tilt_${type.name}", defaultTilt)
    }

    // --- Per-Tool Flow ---
    fun saveToolFlow(context: Context, type: BrushType, flow: Float) {
        getPrefs(context).edit().putFloat("flow_${type.name}", flow).apply()
    }

    fun loadToolFlow(context: Context, type: BrushType, defaultFlow: Float = BrushDefaults.getDefaultFlow(type)): Float {
        return getPrefs(context).getFloat("flow_${type.name}", defaultFlow)
    }

    private fun saveBezier(context: Context, keyPrefix: String, type: BrushType, curve: BezierControlPoints) {
        val p = type.name
        getPrefs(context).edit()
            .putFloat("${keyPrefix}_cp1x_$p", curve.cp1x)
            .putFloat("${keyPrefix}_cp1y_$p", curve.cp1y)
            .putFloat("${keyPrefix}_cp2x_$p", curve.cp2x)
            .putFloat("${keyPrefix}_cp2y_$p", curve.cp2y)
            .putFloat("${keyPrefix}_min_$p", curve.minPercent)
            .putFloat("${keyPrefix}_max_$p", curve.maxPercent)
            .apply()
    }

    private fun loadBezier(context: Context, keyPrefix: String, type: BrushType, defaultCurve: BezierControlPoints): BezierControlPoints {
        val p = type.name
        val prefs = getPrefs(context)
        if (!prefs.contains("${keyPrefix}_cp1x_$p")) return defaultCurve
        return BezierControlPoints(
            cp1x = prefs.getFloat("${keyPrefix}_cp1x_$p", defaultCurve.cp1x),
            cp1y = prefs.getFloat("${keyPrefix}_cp1y_$p", defaultCurve.cp1y),
            cp2x = prefs.getFloat("${keyPrefix}_cp2x_$p", defaultCurve.cp2x),
            cp2y = prefs.getFloat("${keyPrefix}_cp2y_$p", defaultCurve.cp2y),
            minPercent = prefs.getFloat("${keyPrefix}_min_$p", defaultCurve.minPercent),
            maxPercent = prefs.getFloat("${keyPrefix}_max_$p", defaultCurve.maxPercent)
        )
    }

    // --- Per-Tool Bezier Curves (Pressure, Velocity, Tilt) ---
    fun saveToolSizeBezier(context: Context, type: BrushType, curve: BezierControlPoints) {
        saveBezier(context, "size_bezier", type, curve)
    }
    fun loadToolSizeBezier(context: Context, type: BrushType, defaultCurve: BezierControlPoints = BrushDefaults.getDefaultSizeBezier(type)): BezierControlPoints {
        return loadBezier(context, "size_bezier", type, defaultCurve)
    }

    fun saveToolSizeVelocityBezier(context: Context, type: BrushType, curve: BezierControlPoints) = saveBezier(context, "size_vel_bezier", type, curve)
    fun loadToolSizeVelocityBezier(context: Context, type: BrushType, defaultCurve: BezierControlPoints = BrushDefaults.getDefaultSizeVelocityBezier(type)) = loadBezier(context, "size_vel_bezier", type, defaultCurve)

    fun saveToolOpacityBezier(context: Context, type: BrushType, curve: BezierControlPoints) = saveBezier(context, "opacity_bezier", type, curve)
    fun loadToolOpacityBezier(context: Context, type: BrushType, defaultCurve: BezierControlPoints = BrushDefaults.getDefaultOpacityBezier(type)) = loadBezier(context, "opacity_bezier", type, defaultCurve)

    fun saveToolOpacityVelocityBezier(context: Context, type: BrushType, curve: BezierControlPoints) = saveBezier(context, "opacity_vel_bezier", type, curve)
    fun loadToolOpacityVelocityBezier(context: Context, type: BrushType, defaultCurve: BezierControlPoints = BrushDefaults.getDefaultOpacityVelocityBezier(type)) = loadBezier(context, "opacity_vel_bezier", type, defaultCurve)

    fun saveToolHardnessBezier(context: Context, type: BrushType, curve: BezierControlPoints) = saveBezier(context, "hardness_bezier", type, curve)
    fun loadToolHardnessBezier(context: Context, type: BrushType, defaultCurve: BezierControlPoints = BrushDefaults.getDefaultHardnessBezier(type)) = loadBezier(context, "hardness_bezier", type, defaultCurve)

    fun saveToolHardnessVelocityBezier(context: Context, type: BrushType, curve: BezierControlPoints) {
        saveBezier(context, "hardness_vel_bezier", type, curve)
    }
    fun loadToolHardnessVelocityBezier(context: Context, type: BrushType, defaultCurve: BezierControlPoints = BrushDefaults.getDefaultHardnessVelocityBezier(type)) = loadBezier(context, "hardness_vel_bezier", type, defaultCurve)

    fun saveToolFlowBezier(context: Context, type: BrushType, curve: BezierControlPoints) = saveBezier(context, "flow_bezier", type, curve)
    fun loadToolFlowBezier(context: Context, type: BrushType, defaultCurve: BezierControlPoints = BrushDefaults.getDefaultFlowBezier(type)) = loadBezier(context, "flow_bezier", type, defaultCurve)

    fun saveToolFlowVelocityBezier(context: Context, type: BrushType, curve: BezierControlPoints) = saveBezier(context, "flow_vel_bezier", type, curve)
    fun loadToolFlowVelocityBezier(context: Context, type: BrushType, defaultCurve: BezierControlPoints = BrushDefaults.getDefaultFlowVelocityBezier(type)) = loadBezier(context, "flow_vel_bezier", type, defaultCurve)

    fun saveToolTiltBezier(context: Context, type: BrushType, curve: BezierControlPoints) = saveBezier(context, "tilt_bezier", type, curve)
    fun loadToolTiltBezier(context: Context, type: BrushType, defaultCurve: BezierControlPoints = BrushDefaults.getDefaultTiltBezier(type)) = loadBezier(context, "tilt_bezier", type, defaultCurve)

    // --- Per-Tool Grain / Paper Texture ---
    fun saveTipRotation(context: Context, rotation: TipRotation) {
        getPrefs(context).edit()
            .putFloat("tip_degrees", rotation.degrees)
            .putBoolean("tip_follow_stylus", rotation.followStylus)
            .apply()
    }

    fun loadTipRotation(context: Context, fallback: TipRotation): TipRotation {
        val prefs = getPrefs(context)
        return TipRotation.restore(
            prefs.getFloat("tip_degrees", fallback.degrees),
            prefs.getBoolean("tip_follow_stylus", fallback.followStylus)
        )
    }

    fun savePencilTip(context: Context, tip: BrushTip) {
        getPrefs(context).edit().putString("pencil_tip", tip.name).apply()
    }

    fun loadPencilTip(context: Context, fallback: BrushTip): BrushTip =
        BrushTip.fromName(getPrefs(context).getString("pencil_tip", fallback.name))

    fun savePaintTip(context: Context, tip: BrushTip) {
        getPrefs(context).edit().putString("paint_tip", tip.name).apply()
    }

    fun loadPaintTip(context: Context, fallback: BrushTip): BrushTip =
        BrushTip.fromName(getPrefs(context).getString("paint_tip", fallback.name))

    fun savePaintTipRotation(context: Context, rotation: TipRotation) {
        getPrefs(context).edit()
            .putFloat("paint_tip_degrees", rotation.degrees)
            .putBoolean("paint_tip_follow_stylus", rotation.followStylus)
            .apply()
    }

    fun loadPaintTipRotation(context: Context, fallback: TipRotation): TipRotation {
        val prefs = getPrefs(context)
        return TipRotation.restore(
            prefs.getFloat("paint_tip_degrees", fallback.degrees),
            prefs.getBoolean("paint_tip_follow_stylus", fallback.followStylus)
        )
    }

    fun saveToolGrainType(context: Context, type: BrushType, grainType: Int) {
        getPrefs(context).edit().putInt("grain_type_${type.name}", grainType).apply()
    }

    fun loadToolGrainType(context: Context, type: BrushType, defaultType: Int = BrushDefaults.getDefaultGrainType(type)): Int {
        return getPrefs(context).getInt("grain_type_${type.name}", defaultType)
    }

    fun saveToolGrainScale(context: Context, type: BrushType, grainScale: Float) {
        getPrefs(context).edit().putFloat("grain_scale_${type.name}", grainScale).apply()
    }

    fun loadToolGrainScale(context: Context, type: BrushType, defaultScale: Float = BrushDefaults.getDefaultGrainScale(type)): Float {
        return getPrefs(context).getFloat("grain_scale_${type.name}", defaultScale)
    }

    fun saveToolGrainDepth(context: Context, type: BrushType, grainDepth: Float) {
        getPrefs(context).edit().putFloat("grain_depth_${type.name}", grainDepth).apply()
    }

    fun loadToolGrainDepth(context: Context, type: BrushType, defaultDepth: Float = BrushDefaults.getDefaultGrainDepth(type)): Float {
        return getPrefs(context).getFloat("grain_depth_${type.name}", defaultDepth)
    }

    fun saveToolGrainRotation(context: Context, type: BrushType, grainRotation: Float) {
        getPrefs(context).edit().putFloat("grain_rotation_${type.name}", grainRotation).apply()
    }

    fun loadToolGrainRotation(context: Context, type: BrushType, defaultRotation: Float = BrushDefaults.getDefaultGrainRotation(type)): Float {
        return getPrefs(context).getFloat("grain_rotation_${type.name}", defaultRotation)
    }

    // --- Per-Tool Physical / Graphite Parameters ---
    fun saveToolParticleNoise(context: Context, type: BrushType, noise: Float) {
        getPrefs(context).edit().putFloat("particle_noise_${type.name}", noise).apply()
    }

    fun loadToolParticleNoise(context: Context, type: BrushType, defaultNoise: Float = BrushDefaults.DEFAULT_PARTICLE_NOISE): Float {
        return getPrefs(context).getFloat("particle_noise_${type.name}", defaultNoise)
    }

    fun saveToolMinDensity(context: Context, type: BrushType, density: Float) {
        getPrefs(context).edit().putFloat("min_density_${type.name}", density).apply()
    }

    fun loadToolMinDensity(context: Context, type: BrushType, defaultDensity: Float = BrushDefaults.DEFAULT_MIN_DENSITY): Float {
        return getPrefs(context).getFloat("min_density_${type.name}", defaultDensity)
    }

    fun saveToolMaxDensity(context: Context, type: BrushType, density: Float) {
        getPrefs(context).edit().putFloat("max_density_${type.name}", density).apply()
    }

    fun loadToolMaxDensity(context: Context, type: BrushType, defaultDensity: Float = BrushDefaults.DEFAULT_MAX_DENSITY): Float {
        return getPrefs(context).getFloat("max_density_${type.name}", defaultDensity)
    }

    fun saveToolWetness(context: Context, type: BrushType, wetness: Float) {
        getPrefs(context).edit().putFloat("wetness_${type.name}", wetness).apply()
    }

    fun loadToolWetness(context: Context, type: BrushType, defaultWetness: Float = BrushDefaults.getDefaultWetness(type)): Float {
        return getPrefs(context).getFloat("wetness_${type.name}", defaultWetness)
    }

    fun saveToolMultiply(context: Context, type: BrushType, multiply: Float) {
        getPrefs(context).edit().putFloat("multiply_${type.name}", multiply).apply()
    }

    fun loadToolMultiply(context: Context, type: BrushType, defaultMultiply: Float = BrushDefaults.getDefaultMultiply(type)): Float {
        return getPrefs(context).getFloat("multiply_${type.name}", defaultMultiply)
    }

    fun saveToolPooling(context: Context, type: BrushType, pooling: Float) {
        getPrefs(context).edit().putFloat("pooling_${type.name}", pooling).apply()
    }

    fun loadToolPooling(context: Context, type: BrushType, defaultPooling: Float = BrushDefaults.getDefaultPooling(type)): Float {
        return getPrefs(context).getFloat("pooling_${type.name}", defaultPooling)
    }

    fun saveToolSkip(context: Context, type: BrushType, skip: Float) {
        getPrefs(context).edit().putFloat("skip_${type.name}", skip).apply()
    }

    fun loadToolSkip(context: Context, type: BrushType, defaultSkip: Float = BrushDefaults.getDefaultSkip(type)): Float {
        return getPrefs(context).getFloat("skip_${type.name}", defaultSkip)
    }

    fun saveToolJitter(context: Context, type: BrushType, jitter: Float) {
        getPrefs(context).edit().putFloat("jitter_${type.name}", jitter).apply()
    }

    fun loadToolJitter(context: Context, type: BrushType, defaultJitter: Float = BrushDefaults.getDefaultJitter(type)): Float {
        return getPrefs(context).getFloat("jitter_${type.name}", defaultJitter)
    }

    fun saveToolPaperBite(context: Context, type: BrushType, paperBite: Float) {
        getPrefs(context).edit().putFloat("paper_bite_${type.name}", paperBite).apply()
    }

    fun loadToolPaperBite(context: Context, type: BrushType, defaultPaperBite: Float = BrushDefaults.getDefaultPaperBite(type)): Float {
        return getPrefs(context).getFloat("paper_bite_${type.name}", defaultPaperBite)
    }

    fun saveToolColorMix(context: Context, type: BrushType, colorMix: Float) {
        getPrefs(context).edit().putFloat("color_mix_${type.name}", colorMix).apply()
    }

    fun loadToolColorMix(context: Context, type: BrushType, defaultColorMix: Float = BrushDefaults.getDefaultColorMix(type)): Float {
        return getPrefs(context).getFloat("color_mix_${type.name}", defaultColorMix)
    }

    fun saveToolImpasto(context: Context, type: BrushType, impasto: Float) {
        getPrefs(context).edit().putFloat("impasto_${type.name}", impasto).apply()
    }

    fun loadToolImpasto(context: Context, type: BrushType, defaultImpasto: Float = BrushDefaults.getDefaultImpasto(type)): Float {
        return getPrefs(context).getFloat("impasto_${type.name}", defaultImpasto)
    }

    fun saveToolActivePreset(context: Context, preset: String) {
        getPrefs(context).edit().putString("active_graphite_preset", preset).apply()
    }

    fun loadToolActivePreset(context: Context, defaultPreset: String = BrushDefaults.DEFAULT_GRAPHITE_PRESET): String {
        return getPrefs(context).getString("active_graphite_preset", defaultPreset) ?: defaultPreset
    }

    fun saveActivePaintPreset(context: Context, preset: String) {
        getPrefs(context).edit().putString("active_paint_preset", preset).apply()
    }

    fun loadActivePaintPreset(context: Context, defaultPreset: String = BrushDefaults.DEFAULT_PAINT_PRESET): String {
        return getPrefs(context).getString("active_paint_preset", defaultPreset) ?: defaultPreset
    }

    // --- Custom Presets Serialization ---
    private const val KEY_CUSTOM_PRESETS = "custom_graphite_presets"
    private const val KEY_CUSTOM_PAINT_PRESETS = "custom_paint_presets"

    private fun bezierToJson(curve: BezierControlPoints): org.json.JSONObject =
        org.json.JSONObject().apply {
            put("cp1x", curve.cp1x.toDouble())
            put("cp1y", curve.cp1y.toDouble())
            put("cp2x", curve.cp2x.toDouble())
            put("cp2y", curve.cp2y.toDouble())
            put("min", curve.minPercent.toDouble())
            put("max", curve.maxPercent.toDouble())
        }

    private fun jsonToBezier(obj: org.json.JSONObject?, fallback: BezierControlPoints): BezierControlPoints {
        if (obj == null) return fallback
        return BezierControlPoints(
            cp1x = obj.optDouble("cp1x", fallback.cp1x.toDouble()).toFloat(),
            cp1y = obj.optDouble("cp1y", fallback.cp1y.toDouble()).toFloat(),
            cp2x = obj.optDouble("cp2x", fallback.cp2x.toDouble()).toFloat(),
            cp2y = obj.optDouble("cp2y", fallback.cp2y.toDouble()).toFloat(),
            minPercent = obj.optDouble("min", fallback.minPercent.toDouble()).toFloat(),
            maxPercent = obj.optDouble("max", fallback.maxPercent.toDouble()).toFloat()
        )
    }

    fun serializePresets(presets: List<app.goodboy13.milton.core.constants.GraphitePreset>): String {
        val arr = org.json.JSONArray()
        for (p in presets) {
            val obj = org.json.JSONObject().apply {
                put("name", p.name)
                put("tip", p.tip.name)
                put("tipDegrees", p.tipRotation.degrees.toDouble())
                put("tipFollowStylus", p.tipRotation.followStylus)
                put("size", p.size.toDouble())
                put("opacity", p.opacity.toDouble())
                put("hardness", p.hardness.toDouble())
                put("particleNoise", p.particleNoise.toDouble())
                put("grainDepth", p.grainDepth.toDouble())
                put("grainType", p.grainType)
                put("grainScale", p.grainScale.toDouble())
                put("grainRotation", p.grainRotation.toDouble())
                put("minDensity", p.minDensity.toDouble())
                put("maxDensity", p.maxDensity.toDouble())
                put("tilt", p.tilt.toDouble())
                put("flow", p.flow.toDouble())
                put("spacing", p.spacing.toDouble())
                put("wetness", p.wetness.toDouble())
                put("multiply", p.multiply.toDouble())
                put("pooling", p.pooling.toDouble())
                put("skip", p.skip.toDouble())
                put("jitter", p.jitter.toDouble())
                put("paperBite", p.paperBite.toDouble())
                put("colorMix", p.colorMix.toDouble())
                put("impasto", p.impasto.toDouble())
                put("isCustom", true)

                put("sizeBezier", bezierToJson(p.sizeBezier))
                put("sizeVelocityBezier", bezierToJson(p.sizeVelocityBezier))
                put("opacityBezier", bezierToJson(p.opacityBezier))
                put("opacityVelocityBezier", bezierToJson(p.opacityVelocityBezier))
                put("hardnessBezier", bezierToJson(p.hardnessBezier))
                put("hardnessVelocityBezier", bezierToJson(p.hardnessVelocityBezier))
                put("flowBezier", bezierToJson(p.flowBezier))
                put("flowVelocityBezier", bezierToJson(p.flowVelocityBezier))
                put("tiltBezier", bezierToJson(p.tiltBezier))
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun deserializePresets(jsonStr: String?): List<app.goodboy13.milton.core.constants.GraphitePreset> {
        if (jsonStr.isNullOrEmpty()) return emptyList()
        val list = mutableListOf<app.goodboy13.milton.core.constants.GraphitePreset>()
        try {
            val arr = org.json.JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val minD = obj.optDouble("minDensity", 0.24).toFloat()
                val maxD = obj.optDouble("maxDensity", 0.60).toFloat()
                val neutral = app.goodboy13.milton.core.model.PressureCurveDefaults.NEUTRAL

                list.add(
                    app.goodboy13.milton.core.constants.GraphitePreset(
                        name = obj.getString("name"),
                        tip = BrushTip.fromName(obj.optString("tip")),
                        tipRotation = TipRotation.restore(
                            obj.optDouble("tipDegrees", 0.0).toFloat(),
                            obj.optBoolean("tipFollowStylus", false)
                        ),
                        size = obj.optDouble("size", 24.0).toFloat(),
                        opacity = obj.optDouble("opacity", 0.35).toFloat(),
                        hardness = obj.optDouble("hardness", 0.50).toFloat(),
                        particleNoise = obj.optDouble("particleNoise", 0.35).toFloat(),
                        grainDepth = obj.optDouble("grainDepth", 0.60).toFloat(),
                        grainType = obj.optInt("grainType", 1),
                        grainScale = obj.optDouble("grainScale", 1.0).toFloat(),
                        grainRotation = obj.optDouble("grainRotation", 0.0).toFloat(),
                        minDensity = minD,
                        maxDensity = maxD,
                        tilt = obj.optDouble("tilt", 0.50).toFloat(),
                        flow = obj.optDouble("flow", 1.0).toFloat(),
                        spacing = obj.optDouble("spacing", BrushDefaults.PENCIL.spacing.toDouble()).toFloat(),
                        sizeBezier = jsonToBezier(obj.optJSONObject("sizeBezier"), app.goodboy13.milton.core.model.PressureCurveDefaults.STANDARD),
                        sizeVelocityBezier = jsonToBezier(obj.optJSONObject("sizeVelocityBezier"), neutral),
                        opacityBezier = jsonToBezier(obj.optJSONObject("opacityBezier"), app.goodboy13.milton.core.model.PressureCurveDefaults.STANDARD),
                        opacityVelocityBezier = jsonToBezier(obj.optJSONObject("opacityVelocityBezier"), neutral),
                        hardnessBezier = jsonToBezier(obj.optJSONObject("hardnessBezier"), neutral),
                        hardnessVelocityBezier = jsonToBezier(obj.optJSONObject("hardnessVelocityBezier"), neutral),
                        flowBezier = jsonToBezier(obj.optJSONObject("flowBezier"), app.goodboy13.milton.core.model.PressureCurveDefaults.linearRange(minD, maxD)),
                        flowVelocityBezier = jsonToBezier(obj.optJSONObject("flowVelocityBezier"), neutral),
                        tiltBezier = jsonToBezier(obj.optJSONObject("tiltBezier"), app.goodboy13.milton.core.model.PressureCurveDefaults.STANDARD.copy(minPercent = 0.0f, maxPercent = 1.0f)),
                        wetness = obj.optDouble("wetness", 0.0).toFloat(),
                        multiply = obj.optDouble("multiply", 0.0).toFloat(),
                        pooling = obj.optDouble("pooling", 0.0).toFloat(),
                        skip = obj.optDouble("skip", 0.0).toFloat(),
                        jitter = obj.optDouble("jitter", 0.0).toFloat(),
                        paperBite = obj.optDouble("paperBite", 0.0).toFloat(),
                        colorMix = obj.optDouble("colorMix", 0.0).toFloat(),
                        impasto = obj.optDouble("impasto", 0.0).toFloat(),
                        isCustom = true
                    )
                )
            }
        } catch (e: Exception) {
            // Ignored in headless tests or logged
        }
        return list
    }

    fun saveCustomPresets(context: Context, presets: List<app.goodboy13.milton.core.constants.GraphitePreset>) {
        val serialized = serializePresets(presets)
        getPrefs(context).edit().putString(KEY_CUSTOM_PRESETS, serialized).apply()
    }

    fun loadCustomPresets(context: Context): List<app.goodboy13.milton.core.constants.GraphitePreset> {
        val str = getPrefs(context).getString(KEY_CUSTOM_PRESETS, null)
        return deserializePresets(str)
    }

    fun saveCustomPaintPresets(context: Context, presets: List<app.goodboy13.milton.core.constants.GraphitePreset>) {
        val serialized = serializePresets(presets)
        getPrefs(context).edit().putString(KEY_CUSTOM_PAINT_PRESETS, serialized).apply()
    }

    fun loadCustomPaintPresets(context: Context): List<app.goodboy13.milton.core.constants.GraphitePreset> {
        val str = getPrefs(context).getString(KEY_CUSTOM_PAINT_PRESETS, null)
        return deserializePresets(str)
    }

    // --- Color ---
    fun saveBrushColor(context: Context, colorRgb: Int) {
        getPrefs(context).edit().putInt(KEY_BRUSH_COLOR, colorRgb).apply()
    }

    fun loadBrushColor(context: Context, defaultColor: Int = PaletteDefaults.DEFAULT_BRUSH_COLOR): Int {
        return getPrefs(context).getInt(KEY_BRUSH_COLOR, defaultColor)
    }

    // --- Color Wheel Mode ---
    fun saveColorWheelMode(context: Context, mode: ColorWheelMode) {
        getPrefs(context).edit().putString(KEY_COLOR_WHEEL_MODE, mode.name).apply()
    }

    fun loadColorWheelMode(context: Context): ColorWheelMode {
        val name = getPrefs(context).getString(KEY_COLOR_WHEEL_MODE, ColorWheelMode.OKLAB.name)
        return try {
            ColorWheelMode.valueOf(name ?: ColorWheelMode.OKLAB.name)
        } catch (_: Exception) {
            ColorWheelMode.OKLAB
        }
    }

    // --- Stroke Prediction ---
    fun saveStrokePredictionEnabled(context: Context, enabled: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_STROKE_PREDICTION, enabled).apply()
    }

    fun loadStrokePredictionEnabled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_STROKE_PREDICTION, false)
    }

    // --- Recent Colors ---
    fun saveRecentColors(context: Context, colors: List<Int>) {
        val str = colors.joinToString(",") { it.toString() }
        getPrefs(context).edit().putString(KEY_RECENT_COLORS, str).apply()
    }

    fun loadRecentColors(context: Context): List<Int> {
        val raw = getPrefs(context).getString(KEY_RECENT_COLORS, null) ?: return DEFAULT_RECENT_COLORS
        return try {
            val list = raw.split(",").mapNotNull { it.trim().toIntOrNull() }
            if (list.isNotEmpty()) list else DEFAULT_RECENT_COLORS
        } catch (_: Exception) {
            DEFAULT_RECENT_COLORS
        }
    }

    // --- Floating Window Workspace Layout ---
    data class PersistedWindowLayout(
        val xDp: Float,
        val yDp: Float,
        val isOpen: Boolean,
        val isMinimized: Boolean,
        val hasSavedPosition: Boolean
    )

    fun saveFloatingWindowLayout(
        context: Context,
        windowKey: String,
        xDp: Float,
        yDp: Float,
        isOpen: Boolean,
        isMinimized: Boolean
    ) {
        getPrefs(context).edit()
            .putFloat("win_x_$windowKey", xDp)
            .putFloat("win_y_$windowKey", yDp)
            .putBoolean("win_open_$windowKey", isOpen)
            .putBoolean("win_min_$windowKey", isMinimized)
            .putBoolean("win_saved_$windowKey", true)
            .apply()
    }

    fun loadFloatingWindowLayout(
        context: Context,
        windowKey: String,
        defaultXDp: Float,
        defaultYDp: Float,
        defaultOpen: Boolean = false
    ): PersistedWindowLayout {
        val prefs = getPrefs(context)
        val hasSaved = prefs.getBoolean("win_saved_$windowKey", false)
        return PersistedWindowLayout(
            xDp = prefs.getFloat("win_x_$windowKey", defaultXDp),
            yDp = prefs.getFloat("win_y_$windowKey", defaultYDp),
            isOpen = prefs.getBoolean("win_open_$windowKey", defaultOpen),
            isMinimized = prefs.getBoolean("win_min_$windowKey", false),
            hasSavedPosition = hasSaved
        )
    }
}
