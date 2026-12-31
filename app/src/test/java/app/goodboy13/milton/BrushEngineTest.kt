package app.goodboy13.milton

import app.goodboy13.milton.core.brush.BrushDab
import app.goodboy13.milton.core.brush.BrushEngine
import app.goodboy13.milton.core.brush.BrushProperties
import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.core.preferences.ToolPreferences
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushEngineTest {

    @Test
    fun testStartStrokeGeneratesInitialDab() {
        val engine = BrushEngine(BrushProperties(size = 20f))
        val dabs = engine.startStroke(100f, 200f, 0.5f)

        assertTrue(dabs.isNotEmpty())
        val first = dabs[0]
        assertTrue(first.x == 100f)
        assertTrue(first.y == 200f)
        assertTrue(first.radius > 0f)
    }

    @Test
    fun testStrokeInterpolation() {
        val engine = BrushEngine(BrushProperties(size = 20f, spacing = 0.2f))
        engine.startStroke(0f, 0f, 1f)
        val dabs = engine.addPoint(100f, 0f, 1f)

        // Over 100 pixels with radius 10 and spacing 0.2 (step = 4px), we should get around 25 dabs
        assertTrue(dabs.size >= 15)
        // Verify points move along X
        assertTrue(dabs.first().x > 0f)
        assertTrue(dabs.last().x <= 100f)
    }

    @Test
    fun testMicroMovementInterpolation() {
        // High frequency events (e.g. 240Hz stylus) where each event moves only 0.5px
        val engine = BrushEngine(BrushProperties(size = 20f, spacing = 0.15f))
        engine.startStroke(0f, 0f, 1f)

        var totalDabs = 0
        // Move 100px in 200 micro-steps of 0.5px each
        for (i in 1..200) {
            val dabs = engine.addPoint(i * 0.5f, 0f, 1f)
            totalDabs += dabs.size
        }

        // With radius 10 and spacing 0.15, stepSize is 3.0px. Over 100px, expect ~33 dabs
        assertTrue("Expected ~33 dabs across micro-movements but got $totalDabs", totalDabs in 30..35)
    }

    @Test
    fun testBrushPresetsApplyCorrectProperties() {
        val props = BrushProperties()
        props.applyPreset(app.goodboy13.milton.core.brush.BrushType.PEN)
        assertTrue(props.hardness > 0.90f)
        assertTrue(!props.isEraser)
        assertTrue(props.brushMode == 0)
        assertTrue(props.size == 60.0f)
        assertTrue(props.opacity == 1.0f)
        assertTrue(props.sizeBezierConfig.minPercent == 0.15f)
        assertTrue(props.opacityBezierConfig.minPercent == 1.0f)

        props.applyPreset(app.goodboy13.milton.core.brush.BrushType.PENCIL)
        assertEquals("Sketch", props.brushType.displayName)
        assertEquals(0.64f, props.hardness, 0.001f)
        assertEquals(0.12f, props.spacing, 0.001f)
        assertTrue(!props.isEraser)
        assertTrue(props.brushMode == 1)
        assertEquals(28.0f, props.size, 0.001f)
        assertEquals(0.48f, props.opacity, 0.001f)
        assertEquals(0.24f, props.sizeBezierConfig.minPercent, 0.001f)
        assertEquals(0.10f, props.opacityBezierConfig.minPercent, 0.001f)

        props.applyPreset(app.goodboy13.milton.core.brush.BrushType.PAINTBRUSH)
        assertEquals("Paint", props.brushType.displayName)
        assertEquals(0.90f, props.hardness, 0.001f)
        assertEquals(0.035f, props.spacing, 0.001f)
        assertTrue(!props.isEraser)
        assertEquals(2, props.brushMode)
        assertEquals(120.0f, props.size, 0.001f)
        assertEquals(1.0f, props.opacity, 0.001f)
        assertEquals(0.25f, props.bezierConfig.minPercent, 0.001f)

        props.applyPreset(app.goodboy13.milton.core.brush.BrushType.ERASER)
        assertTrue(props.isEraser)
        assertTrue(props.brushMode == 0)
        assertTrue(props.size == 240.0f)
        assertTrue(props.sizeBezierConfig.minPercent == 0.45f)
        assertTrue(props.opacity == 1.0f)
        assertTrue(props.opacityBezierConfig.minPercent == 0.0f)
    }

    @Test
    fun testLinearOpacityCalculation() {
        val pencilProps = BrushProperties(
            opacity = 0.40f,
            opacityBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR.copy(minPercent = 0.20f),
            pooling = 0f,
            skip = 0f,
            jitter = 0f
        )
        val engine = BrushEngine(pencilProps)
        val dabsLow = engine.startStroke(0f, 0f, 0.01f)
        // At near zero pressure, opacity should be minPercent (0.20), NOT 0.40 * 0.20 = 0.08
        assertEquals(0.20f, dabsLow.first().alpha, 0.02f)

        val dabsHigh = engine.startStroke(0f, 0f, 1.0f)
        // At full pressure, opacity should be max opacity (0.40)
        assertEquals(0.40f, dabsHigh.first().alpha, 0.02f)
    }

    @Test
    fun testDirectPressureResponseNoEma() {
        // Without EMA, a pressure step should immediately reflect on the next dab
        val engine = BrushEngine(BrushProperties(size = 20f, spacing = 0.5f))
        engine.startStroke(0f, 0f, 0.2f)
        val dabs = engine.addPoint(50f, 0f, 0.9f)

        assertTrue(dabs.isNotEmpty())
        // The last dab in the step should reach maximum radius corresponding to 0.9f pressure immediately
        val lastRadius = dabs.last().radius
        val expectedRadius = 10f * 0.9f
        assertTrue(
            "Expected dab radius near $expectedRadius, got $lastRadius",
            kotlin.math.abs(lastRadius - expectedRadius) < 1.0f
        )
    }

    @Test
    fun testStabilizerStopsAtSmoothedPositionOnLift() {
        val engine = BrushEngine(BrushProperties(size = 20f, spacing = 0.1f))
        engine.stabilizer = 0.5f
        engine.startStroke(0f, 0f, 1f, 0L)

        // Abrupt jump to (100, 0) over 100ms
        val dabs = engine.addPoint(100f, 0f, 1f, 100L)
        assertTrue(dabs.isNotEmpty())
        val lastX = dabs.last().x
        assertTrue("Expected smoothed position < 80f, got $lastX", lastX < 80f)

        // Ending stroke leaves the stroke cleanly at wherever streamline reached (no straight tail snap)
        val endDabs = engine.endStroke()
        assertTrue("Expected no catch-up tail dabs on pen lift, got ${endDabs.size}", endDabs.isEmpty())
    }

    @Test
    fun stabilizerSurvivesToolAndPresetChanges() {
        val engine = BrushEngine()
        fun strokeLag(): Float {
            val state = FloatArray(12)
            engine.startStroke(0f, 0f, 1f, 0L)
            engine.addPoint(100f, 0f, 1f, 16L)
            assertTrue(engine.getPredictionState(state))
            engine.endStroke()
            return state[2] - state[0] // Raw stylus X minus stabilized X.
        }

        assertEquals(0f, strokeLag(), 0.001f)
        engine.stabilizer = 0.62f
        val lag = strokeLag()
        assertTrue(lag > 0f)
        engine.properties.applyPreset(BrushType.PEN)
        assertEquals(lag, strokeLag(), 0.001f)
        engine.properties.applyPreset(BrushType.ERASER)
        assertEquals(lag, strokeLag(), 0.001f)
        engine.properties.applyPreset(BrushType.PAINTBRUSH)
        engine.properties.applyGraphitePreset(BrushDefaults.PAINT_PRESETS.first())
        assertEquals(lag, strokeLag(), 0.001f)
        engine.properties.applyPreset(BrushType.PENCIL)
        val legacy = ToolPreferences.deserializePresets("""[{"name":"Old Inker","stabilizer":0.1}]""").single()
        engine.properties.applyGraphitePreset(legacy)
        assertEquals(lag, strokeLag(), 0.001f)

        engine.stabilizer = 0f
        engine.properties.applyGraphitePreset(BrushDefaults.GRAPHITE_PRESETS.first())
        assertEquals(0f, strokeLag(), 0.001f)
    }

    @Test
    fun testStabilizerRateInvariance() {
        // High polling rate (10 steps of 4ms = 40ms) vs 1 step of 40ms
        val engineFast = BrushEngine(BrushProperties(size = 20f, spacing = 0.1f))
        engineFast.stabilizer = 0.15f
        engineFast.startStroke(0f, 0f, 1f, 0L)
        var lastFastX = 0f
        for (i in 1..10) {
            val dabs = engineFast.addPoint(100f, 0f, 1f, i * 4L)
            if (dabs.isNotEmpty()) lastFastX = dabs.last().x
        }

        val engineSlow = BrushEngine(BrushProperties(size = 20f, spacing = 0.1f))
        engineSlow.stabilizer = 0.15f
        engineSlow.startStroke(0f, 0f, 1f, 0L)
        val dabsSlow = engineSlow.addPoint(100f, 0f, 1f, 40L)
        val lastSlowX = if (dabsSlow.isNotEmpty()) dabsSlow.last().x else 0f

        // Positions should be closely aligned regardless of sampling frequency
        org.junit.Assert.assertEquals(lastSlowX, lastFastX, 2.0f)
    }

    @Test
    fun testTiltRadiusScaling() {
        val pencilProps = BrushProperties(
            brushType = BrushType.PENCIL,
            size = 20f,
            tilt = 0.50f,
            sizeBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f),
            tiltBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 1.0f),
            pooling = 0f,
            skip = 0f,
            jitter = 0f
        )
        val engine = BrushEngine(pencilProps)
        // Upright stylus: tilt = 0f
        val dabsUpright = engine.startStroke(0f, 0f, 1f, 0L, tilt = 0f)
        assertEquals(10f, dabsUpright.first().radius, 0.01f)

        // Fully tilted stylus: tilt = 1f
        // tiltResponse = 1.0f, tiltScale = 1.0 + 1.0 * (0.5 * 3.5) = 2.75f
        val dabsTilted = engine.startStroke(0f, 0f, 1f, 0L, tilt = 1.0f)
        val expectedRadius = 10f * (1.0f + 0.5f * 3.5f)
        assertEquals(expectedRadius, dabsTilted.first().radius, 0.01f)
    }

    @Test
    fun testDiscreteLeadGradeMapping() {
        assertEquals("HB", app.goodboy13.milton.ui.components.LEAD_GRADES[9])
        assertEquals("9H", app.goodboy13.milton.ui.components.LEAD_GRADES.first())
        assertEquals("9B", app.goodboy13.milton.ui.components.LEAD_GRADES.last())
        assertEquals(19, app.goodboy13.milton.ui.components.LEAD_GRADES.size)

        // HB should map to ~0.45f hardness
        val hbHardness = app.goodboy13.milton.ui.components.gradeToHardness(9)
        assertEquals(0.45f, hbHardness, 0.01f)

        // 2B (index 11)
        val b2Hardness = app.goodboy13.milton.ui.components.gradeToHardness(11)
        val b2Index = app.goodboy13.milton.ui.components.hardnessToGradeIndex(b2Hardness)
        assertEquals(11, b2Index)
    }

    @Test
    fun testNonAllocatingDestinationListDabs() {
        val engine = BrushEngine(BrushProperties(size = 20f, spacing = 0.2f))
        val dabs = mutableListOf<BrushDab>()

        engine.startStroke(0f, 0f, 1f, 0L, 0f, dabs)
        assertEquals(1, dabs.size)

        engine.addPoint(50f, 0f, 1f, 10L, 0f, dabs)
        assertTrue(dabs.size > 1)

        val beforeEnd = dabs.size
        engine.endStroke(dabs)
        assertTrue(dabs.size >= beforeEnd)
    }

    @Test
    fun testUnifiedGraphitePresets() {
        val presets = app.goodboy13.milton.core.constants.BrushDefaults.GRAPHITE_PRESETS
        assertEquals(
            listOf(
                "Sketch Pencil", "Hard Pencil", "Soft Graphite", "Mech 0.5", "HB Classic", "Carpenter",
                "Fine Ink", "Ball Pen", "Brush Pen",
                "Fountain Fine", "Fountain Flex", "Fountain Stub", "Dip Nib", "Rough Inker", "Dry Brush Ink",
                "Charcoal", "Vine Charcoal", "Conté Crayon"
            ),
            presets.map { it.name }
        )

        val props = BrushProperties()

        // 1. Sketch Pencil
        val sketchPencil = presets.first { it.name == "Sketch Pencil" }
        props.applyGraphitePreset(sketchPencil)
        assertEquals("Sketch Pencil", props.activePreset)
        assertEquals(28.0f, props.size, 0.001f)
        assertEquals(0.64f, props.hardness, 0.001f)
        assertEquals(0.38f, props.particleNoise, 0.001f)
        assertEquals(0.70f, props.grainDepth, 0.001f)
        assertEquals(0.24f, props.minDensity, 0.001f)
        assertEquals(0.80f, props.maxDensity, 0.001f)
        assertEquals(0.70f, props.tilt, 0.001f)
        assertEquals(0.16f, props.pooling, 0.001f)
        assertEquals(0.28f, props.skip, 0.001f)
        assertEquals(0.14f, props.jitter, 0.001f)
        assertEquals(0.55f, props.paperBite, 0.001f)

        // 2. Fine Ink
        val fineInk = presets.first { it.name == "Fine Ink" }
        props.applyGraphitePreset(fineInk)
        assertEquals("Fine Ink", props.activePreset)
        assertEquals(0.96f, props.hardness, 0.001f)
        assertEquals(0.0f, props.particleNoise, 0.001f)
        assertEquals(0.0f, props.grainDepth, 0.001f)
        assertEquals(1.0f, props.minDensity, 0.001f)
        assertEquals(1.0f, props.maxDensity, 0.001f)
        assertEquals(0.0f, props.skip, 0.001f)
        assertEquals(0.0f, props.jitter, 0.001f)

        // 2b. Ball Pen (oil-based ballpoint: rigid ball, peak bite, pooling, skipping, jitter, multiply)
        val ballPen = presets.first { it.name == "Ball Pen" }
        props.applyGraphitePreset(ballPen)
        assertEquals("Ball Pen", props.activePreset)
        assertEquals(BrushTip.BALLPOINT, props.tip)
        assertEquals(13.0f, props.size, 0.001f)
        assertEquals(0.98f, props.opacity, 0.001f)
        assertEquals(0.90f, props.hardness, 0.001f)
        assertEquals(0.52f, props.grainDepth, 0.001f)
        assertEquals(0.80f, props.minDensity, 0.001f)
        assertEquals(1.0f, props.maxDensity, 0.001f)
        assertEquals(0.88f, props.multiply, 0.001f)
        assertEquals(0.52f, props.pooling, 0.001f)
        assertEquals(0.52f, props.skip, 0.001f)
        assertEquals(0.11f, props.jitter, 0.001f)
        assertEquals(0.45f, props.paperBite, 0.001f)
        assertEquals(0.0f, props.tilt, 0.001f)
        assertEquals(0.56f, props.sizeBezierConfig.minPercent, 0.001f)
        assertEquals(0.38f, props.opacityBezierConfig.minPercent, 0.001f)
        assertEquals(0.20f, props.opacityBezierConfig.cp1x, 0.001f)
        assertEquals(0.80f, props.flowBezierConfig.minPercent, 0.001f)

        // 3. Brush Pen (pressure swell + velocity flick taper + dry-brush skip + ink pooling)
        val brushPen = presets.first { it.name == "Brush Pen" }
        props.applyGraphitePreset(brushPen)
        assertEquals("Brush Pen", props.activePreset)
        assertEquals(56.0f, props.size, 0.001f)
        assertEquals(0.08f, props.sizeBezierConfig.minPercent, 0.001f)
        assertEquals(0.45f, props.sizeVelocityBezierConfig.maxPercent, 0.001f)
        assertTrue(props.pooling > 0f && props.skip > 0f && props.jitter > 0f && props.paperBite > 0f)

        // 4. Charcoal
        val charcoal = presets.first { it.name == "Charcoal" }
        props.applyGraphitePreset(charcoal)
        assertEquals("Charcoal", props.activePreset)
        assertEquals(0.28f, props.hardness, 0.001f)
        assertEquals(0.82f, props.particleNoise, 0.001f)
        assertEquals(0.88f, props.grainDepth, 0.001f)
        assertEquals(1.25f, props.grainScale, 0.001f)
        assertEquals(0.85f, props.paperBite, 0.001f)
        assertTrue(props.skip > 0.4f && props.jitter > 0.2f)

        // Verify Fountain & ink additions
        val fountainFlex = presets.first { it.name == "Fountain Flex" }
        props.applyGraphitePreset(fountainFlex)
        assertEquals(BrushTip.FOUNTAIN_NIB, props.tip)
        assertTrue(props.wetness > 0.15f && props.multiply > 0.6f && props.pooling > 0.3f)

        val fountainStub = presets.first { it.name == "Fountain Stub" }
        props.applyGraphitePreset(fountainStub)
        assertEquals(BrushTip.STUB_NIB, props.tip)
        assertEquals(35f, props.tipRotation.degrees, 0.01f)
        assertFalse(props.tipRotation.followStylus)

        val vineCharcoal = presets.first { it.name == "Vine Charcoal" }
        props.applyGraphitePreset(vineCharcoal)
        assertEquals(BrushTip.DRY_CHARCOAL, props.tip)

        // Verify rearranged Paint engine presets independently.
        val paintPresets = app.goodboy13.milton.core.constants.BrushDefaults.PAINT_PRESETS
        assertEquals(
            listOf(
                "Solid Round",
                "Soft Round",
                "Airbrush",
                "Opaque Gouache",
                "Dry Gouache",
                "Acrylic Flat",
                "Flat Bristle",
                "Round Bristle",
                "Filbert Oil",
                "Palette Knife",
                "Oil Blender",
                "Chisel Marker",
                "Watercolor",
                "WC Soft",
                "WC Detail",
                "WC Dry"
            ),
            paintPresets.map { it.name }
        )
        props.applyPreset(BrushType.PAINTBRUSH)
        props.applyGraphitePreset(paintPresets.first { it.name == "Solid Round" })
        assertEquals("Solid Round", props.activePaintPreset)
        assertEquals(1.0f, props.opacity, 0.001f)
        assertEquals(1.0f, props.flow, 0.001f)
        assertEquals(0.035f, props.spacing, 0.001f)
        assertEquals(0.0f, props.colorMix, 0.001f)
        assertEquals(0.0f, props.impasto, 0.001f)

        props.applyGraphitePreset(paintPresets.first { it.name == "Chisel Marker" })
        assertEquals("Chisel Marker", props.activePaintPreset)
        assertEquals(BrushTip.CHISEL, props.tip)
        assertEquals(0.88f, props.multiply, 0.001f)
        assertEquals(0.0f, props.wetness, 0.001f)

        props.applyGraphitePreset(paintPresets.first { it.name == "Airbrush" })
        assertEquals(0.05f, props.hardness, 0.001f)
        assertEquals(0.025f, props.spacing, 0.001f)
        assertEquals(0.20f, props.flow, 0.001f)

        props.applyGraphitePreset(paintPresets.first { it.name == "Watercolor" })
        assertEquals(0.78f, props.wetness, 0.001f)
        assertEquals(0.65f, props.colorMix, 0.001f)
        assertEquals(0.0f, props.impasto, 0.001f)
        assertEquals(0.20f, props.multiply, 0.001f)

        props.applyGraphitePreset(paintPresets.first { it.name == "Filbert Oil" })
        assertEquals(app.goodboy13.milton.core.constants.BrushDefaults.GRAIN_CANVAS, props.grainType)
        assertEquals(BrushTip.FILBERT, props.tip)
        assertEquals(0.0f, props.wetness, 0.001f)
        assertTrue(props.colorMix > 0.5f && props.impasto > 0.5f)

        props.applyGraphitePreset(paintPresets.first { it.name == "Palette Knife" })
        assertEquals(BrushTip.PALETTE_KNIFE, props.tip)
        assertTrue(props.impasto >= 0.9f && props.colorMix > 0.3f)
    }

    @Test
    fun testCustomPresetSerialization() {
        val custom = app.goodboy13.milton.core.constants.GraphitePreset(
            name = "Studio Inker",
            tip = BrushTip.POINTED,
            size = 45.0f,
            opacity = 0.90f,
            hardness = 0.92f,
            particleNoise = 0.02f,
            grainType = 1,
            grainScale = 1.25f,
            grainDepth = 0.10f,
            minDensity = 0.40f,
            maxDensity = 0.98f,
            tilt = 0.65f,
            flow = 0.75f,
            wetness = 0.62f,
            multiply = 0.84f,
            pooling = 0.52f,
            skip = 0.34f,
            jitter = 0.18f,
            paperBite = 0.71f,
            colorMix = 0.64f,
            impasto = 0.78f,
            sizeBezier = app.goodboy13.milton.core.model.PressureCurveDefaults.FIRM,
            sizeVelocityBezier = app.goodboy13.milton.core.model.PressureCurveDefaults.SOFT.copy(minPercent = 1.0f, maxPercent = 0.30f),
            opacityBezier = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR,
            opacityVelocityBezier = app.goodboy13.milton.core.model.PressureCurveDefaults.FIRM.copy(minPercent = 1.0f, maxPercent = 0.40f),
            hardnessBezier = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR.copy(minPercent = 0.25f, maxPercent = 1.0f),
            hardnessVelocityBezier = app.goodboy13.milton.core.model.PressureCurveDefaults.NEUTRAL,
            flowBezier = app.goodboy13.milton.core.model.PressureCurveDefaults.linearRange(0.40f, 0.98f),
            flowVelocityBezier = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 0.50f),
            tiltBezier = app.goodboy13.milton.core.model.PressureCurveDefaults.SOFT,
            isCustom = true
        )

        val serialized = ToolPreferences.serializePresets(listOf(custom))
        assertFalse(JSONArray(serialized).getJSONObject(0).has("stabilizer"))
        val deserialized = ToolPreferences.deserializePresets(serialized)

        assertEquals(1, deserialized.size)
        val loaded = deserialized[0]
        assertEquals("Studio Inker", loaded.name)
        assertEquals(BrushTip.POINTED, loaded.tip)
        assertEquals(45.0f, loaded.size, 0.001f)
        assertEquals(0.90f, loaded.opacity, 0.001f)
        assertEquals(0.92f, loaded.hardness, 0.001f)
        assertEquals(0.02f, loaded.particleNoise, 0.001f)
        assertEquals(1, loaded.grainType)
        assertEquals(1.25f, loaded.grainScale, 0.001f)
        assertEquals(0.10f, loaded.grainDepth, 0.001f)
        assertEquals(0.40f, loaded.minDensity, 0.001f)
        assertEquals(0.98f, loaded.maxDensity, 0.001f)
        assertEquals(0.65f, loaded.tilt, 0.001f)
        assertEquals(0.75f, loaded.flow, 0.001f)
        assertEquals(0.62f, loaded.wetness, 0.001f)
        assertEquals(0.84f, loaded.multiply, 0.001f)
        assertEquals(0.52f, loaded.pooling, 0.001f)
        assertEquals(0.34f, loaded.skip, 0.001f)
        assertEquals(0.18f, loaded.jitter, 0.001f)
        assertEquals(0.71f, loaded.paperBite, 0.001f)
        assertEquals(0.64f, loaded.colorMix, 0.001f)
        assertEquals(0.78f, loaded.impasto, 0.001f)
        assertTrue(loaded.isCustom)

        val legacy = app.goodboy13.milton.core.preferences.ToolPreferences.deserializePresets("""[{"name":"Legacy"}]""").single()
        assertEquals(0.0f, legacy.pooling, 0.001f)
        assertEquals(0.0f, legacy.skip, 0.001f)
        assertEquals(0.0f, legacy.jitter, 0.001f)
        assertEquals(0.0f, legacy.paperBite, 0.001f)
        assertEquals(0.0f, legacy.colorMix, 0.001f)
        assertEquals(0.0f, legacy.impasto, 0.001f)
        assertEquals(custom.sizeBezier.cp1x, loaded.sizeBezier.cp1x, 0.001f)
        assertEquals(custom.sizeBezier.cp2y, loaded.sizeBezier.cp2y, 0.001f)
        assertEquals(0.30f, loaded.sizeVelocityBezier.maxPercent, 0.001f)
        assertEquals(custom.opacityBezier.minPercent, loaded.opacityBezier.minPercent, 0.001f)
        assertEquals(0.40f, loaded.opacityVelocityBezier.maxPercent, 0.001f)
        assertEquals(0.25f, loaded.hardnessBezier.minPercent, 0.001f)
        assertEquals(0.40f, loaded.flowBezier.minPercent, 0.001f)
        assertEquals(0.50f, loaded.flowVelocityBezier.maxPercent, 0.001f)
        assertEquals(custom.tiltBezier.maxPercent, loaded.tiltBezier.maxPercent, 0.001f)
    }

    @Test
    fun testVelocitySizeOpacityHardnessAndFlowViaJni() {
        val props = BrushProperties(
            brushType = BrushType.PENCIL,
            size = 40f,
            opacity = 1.0f,
            hardness = 0.80f,
            flow = 0.50f,
            spacing = 0.2f,
            sizeBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.NEUTRAL,
            sizeVelocityBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 0.25f),
            opacityBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.NEUTRAL,
            opacityVelocityBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 0.30f),
            hardnessBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR.copy(minPercent = 0.25f, maxPercent = 1.0f),
            hardnessVelocityBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.NEUTRAL,
            flowBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.linearRange(0.20f, 0.80f),
            flowVelocityBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.NEUTRAL,
            pooling = 0f,
            skip = 0f,
            jitter = 0f
        )
        val engine = BrushEngine(props)
        val startDabs = engine.startStroke(0f, 0f, 0.01f, 0L)
        assertTrue(startDabs.isNotEmpty())
        assertEquals(0.20f, startDabs.first().hardness, 0.03f)
        assertEquals(0.10f, startDabs.first().flow, 0.03f)

        var lastDab = startDabOrFallback(startDabs)
        for (i in 1..10) {
            val dabs = engine.addPoint(i * 40f, 0f, 1.0f, i * 10L)
            if (dabs.isNotEmpty()) lastDab = dabs.last()
        }
        assertTrue("Expected fast velocity to taper radius (< 12f), got ${lastDab.radius}", lastDab.radius < 12f)
        assertTrue("Expected fast velocity to taper alpha (< 0.6f), got ${lastDab.alpha}", lastDab.alpha < 0.6f)
        assertEquals(0.80f, lastDab.hardness, 0.03f)
        assertEquals(0.40f, lastDab.flow, 0.03f)
    }

    private fun startDabOrFallback(dabs: List<BrushDab>): BrushDab = dabs.first()

    @Test
    fun testDabShaderPhysicalParams() {
        val shader = app.goodboy13.milton.core.gl.DabShader()
        assertEquals(0.35f, shader.particleNoise, 0.001f)
        assertEquals(0.24f, shader.minDensity, 0.001f)
        assertEquals(0.60f, shader.maxDensity, 0.001f)

        shader.setPhysicalParams(0.85f, 0.10f, 0.90f)
        assertEquals(0.85f, shader.particleNoise, 0.001f)
        assertEquals(0.10f, shader.minDensity, 0.001f)
        assertEquals(0.90f, shader.maxDensity, 0.001f)

        assertEquals(0.0f, shader.wetness, 0.001f)
        shader.setWetness(0.72f)
        assertEquals(0.72f, shader.wetness, 0.001f)

        assertEquals(0.0f, shader.multiply, 0.001f)
        shader.setMultiply(0.88f)
        assertEquals(0.88f, shader.multiply, 0.001f)

        assertEquals(0.0f, shader.paperBite, 0.001f)
        shader.setPaperBite(0.68f)
        assertEquals(0.68f, shader.paperBite, 0.001f)

        assertEquals(0.0f, shader.colorMix, 0.001f)
        shader.setColorMix(0.74f)
        assertEquals(0.74f, shader.colorMix, 0.001f)

        assertEquals(0.0f, shader.impasto, 0.001f)
        shader.setImpasto(0.82f)
        assertEquals(0.82f, shader.impasto, 0.001f)
    }

    @Test
    fun testBallPenKinematicsViaJni() {
        val props = BrushProperties()
        props.applyGraphitePreset(app.goodboy13.milton.core.constants.BrushDefaults.GRAPHITE_PRESETS.first { it.name == "Ball Pen" })
        val engine = BrushEngine(props)
        try {
            val start = engine.startStroke(0f, 0f, 0.15f, 0L).single()
            assertEquals(BrushTip.BALLPOINT, BrushTip.fromMode(start.brushMode))
            assertTrue("Expected cold start skip > 0, got ${start.skipFactor}", start.skipFactor > 0.15f)
            assertTrue("Expected subtle initial pooling >= 0", start.poolFactor >= 0f)

            var prevPool = 0f
            for (i in 1..8) {
                val dabs = engine.addPoint(i * 10f, 0f, 0.75f, i * 20L)
                if (dabs.isNotEmpty()) prevPool = dabs.last().poolFactor
            }
            val rev = engine.addPoint(70f, 0f, 0.75f, 180L)
            assertTrue(rev.isNotEmpty())
            assertTrue("Expected reversal pooling spike: prev=$prevPool, rev=${rev.first().poolFactor}", rev.first().poolFactor > prevPool + 0.1f)
        } finally {
            engine.release()
        }
    }

    @Test
    fun testVelocityCurvesCalibratedForFastEma() {
        val soft = app.goodboy13.milton.core.model.PressureCurveDefaults.SOFT
        val allPresets = BrushDefaults.GRAPHITE_PRESETS + BrushDefaults.PAINT_PRESETS
        for (preset in allPresets) {
            val curves = listOf(
                preset.sizeVelocityBezier,
                preset.opacityVelocityBezier,
                preset.hardnessVelocityBezier,
                preset.flowVelocityBezier
            )
            for (c in curves) {
                assertFalse(
                    "Preset ${preset.name} uses overly front-loaded SOFT velocity curve",
                    c.cp1x == soft.cp1x && c.cp1y == soft.cp1y && c.cp2x == soft.cp2x && c.cp2y == soft.cp2y
                )
            }
        }
        val sketch = BrushDefaults.GRAPHITE_PRESETS.first { it.name == BrushDefaults.DEFAULT_GRAPHITE_PRESET }
        assertEquals(BrushDefaults.PENCIL.sizeVelocityBezier, sketch.sizeVelocityBezier)
        assertEquals(BrushDefaults.PENCIL.opacityVelocityBezier, sketch.opacityVelocityBezier)

        // Technical/utility brushes stay speed-independent
        for (name in listOf("Mech 0.5", "Fine Ink", "Solid Round", "Soft Round", "Airbrush")) {
            val p = allPresets.first { it.name == name }
            val neutral = app.goodboy13.milton.core.model.PressureCurveDefaults.NEUTRAL
            assertEquals(neutral, p.sizeVelocityBezier)
            assertEquals(neutral, p.opacityVelocityBezier)
            assertEquals(neutral, p.flowVelocityBezier)
        }
    }

    @Test
    fun testPenHardnessPersistence() {
        val props = BrushProperties()
        props.applyPreset(BrushType.PEN)
        props.hardness = 0.55f
        props.applyPreset(BrushType.PENCIL)
        props.applyPreset(BrushType.PEN)
        assertEquals(0.55f, props.hardness, 0.001f)
    }
}
