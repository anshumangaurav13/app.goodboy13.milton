package app.goodboy13.milton

import app.goodboy13.milton.core.brush.BrushDab
import app.goodboy13.milton.core.brush.BrushEngine
import app.goodboy13.milton.core.brush.BrushProperties
import app.goodboy13.milton.core.brush.BrushType
import org.junit.Assert.assertEquals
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
        val engine = BrushEngine(BrushProperties(size = 20f, spacing = 0.2f, stabilizer = 0f))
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
        val engine = BrushEngine(BrushProperties(size = 20f, spacing = 0.15f, stabilizer = 0f))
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
        assertTrue(props.size == 30.0f)
        assertTrue(props.opacity == 1.0f)
        assertTrue(props.sizeBezierConfig.minPercent == 0.15f)
        assertTrue(props.opacityBezierConfig.minPercent == 1.0f)

        props.applyPreset(app.goodboy13.milton.core.brush.BrushType.PENCIL)
        assertEquals("Brush", props.brushType.displayName)
        assertEquals(0.48f, props.hardness, 0.001f)
        assertEquals(0.12f, props.spacing, 0.001f)
        assertTrue(!props.isEraser)
        assertTrue(props.brushMode == 1)
        assertEquals(18.0f, props.size, 0.001f)
        assertEquals(0.42f, props.opacity, 0.001f)
        assertEquals(0.35f, props.sizeBezierConfig.minPercent, 0.001f)
        assertEquals(0.18f, props.opacityBezierConfig.minPercent, 0.001f)

        props.applyPreset(app.goodboy13.milton.core.brush.BrushType.PAINTBRUSH)
        assertTrue(props.hardness == 0.70f)
        assertTrue(!props.isEraser)
        assertTrue(props.brushMode == 2)
        assertTrue(props.size == 250.0f)
        assertTrue(props.opacity == 0.60f)
        assertTrue(props.bezierConfig.minPercent == 0.45f)

        props.applyPreset(app.goodboy13.milton.core.brush.BrushType.ERASER)
        assertTrue(props.isEraser)
        assertTrue(props.brushMode == 0)
        assertTrue(props.size == 120.0f)
        assertTrue(props.sizeBezierConfig.minPercent == 0.45f)
        assertTrue(props.opacity == 1.0f)
        assertTrue(props.opacityBezierConfig.minPercent == 0.0f)
    }

    @Test
    fun testLinearOpacityCalculation() {
        val pencilProps = BrushProperties(
            opacity = 0.40f,
            opacityBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR.copy(minPercent = 0.20f)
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
        val engine = BrushEngine(BrushProperties(size = 20f, spacing = 0.5f, stabilizer = 0f))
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
    fun testStabilizerSmoothesMotionAndFlushesOnLift() {
        val engine = BrushEngine(BrushProperties(size = 20f, spacing = 0.1f, stabilizer = 0.5f))
        engine.startStroke(0f, 0f, 1f, 0L)

        // Abrupt jump to (100, 0) over 100ms
        val dabs = engine.addPoint(100f, 0f, 1f, 100L)
        assertTrue(dabs.isNotEmpty())
        val lastX = dabs.last().x
        assertTrue("Expected smoothed position < 80f, got $lastX", lastX < 80f)

        // Ending stroke flushes to the raw endpoint
        val endDabs = engine.endStroke()
        assertTrue(endDabs.isNotEmpty())
        assertTrue("End dab should approach raw endpoint 100f, got ${endDabs.last().x}", endDabs.last().x >= 90f)
    }

    @Test
    fun testDefaultStabilizerValues() {
        val props = BrushProperties()
        // Default tool is Pencil: 0%
        org.junit.Assert.assertEquals(0.0f, props.stabilizer, 0.001f)

        props.applyPreset(BrushType.PEN)
        org.junit.Assert.assertEquals(0.0f, props.stabilizer, 0.001f)

        props.applyPreset(BrushType.PENCIL)
        org.junit.Assert.assertEquals(0.0f, props.stabilizer, 0.001f)

        props.applyPreset(BrushType.PAINTBRUSH)
        org.junit.Assert.assertEquals(0.0f, props.stabilizer, 0.001f)

        props.applyPreset(BrushType.ERASER)
        org.junit.Assert.assertEquals(0.0f, props.stabilizer, 0.001f)
    }

    @Test
    fun testStabilizerRateInvariance() {
        // High polling rate (10 steps of 4ms = 40ms) vs 1 step of 40ms
        val engineFast = BrushEngine(BrushProperties(size = 20f, spacing = 0.1f, stabilizer = 0.15f))
        engineFast.startStroke(0f, 0f, 1f, 0L)
        var lastFastX = 0f
        for (i in 1..10) {
            val dabs = engineFast.addPoint(100f, 0f, 1f, i * 4L)
            if (dabs.isNotEmpty()) lastFastX = dabs.last().x
        }

        val engineSlow = BrushEngine(BrushProperties(size = 20f, spacing = 0.1f, stabilizer = 0.15f))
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
            tiltBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR.copy(minPercent = 0.0f, maxPercent = 1.0f)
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
        assertEquals(8, presets.size)
        assertEquals(
            listOf("Sketch Pencil", "Fine Ink", "Brush Pen", "Charcoal", "Marker", "Soft Airbrush", "Watercolor", "Painterly Oil"),
            presets.map { it.name }
        )

        val props = BrushProperties()

        // 1. Sketch Pencil
        val sketchPencil = presets.first { it.name == "Sketch Pencil" }
        props.applyGraphitePreset(sketchPencil)
        assertEquals("Sketch Pencil", props.activePreset)
        assertEquals(18.0f, props.size, 0.001f)
        assertEquals(0.48f, props.hardness, 0.001f)
        assertEquals(0.30f, props.particleNoise, 0.001f)
        assertEquals(0.62f, props.grainDepth, 0.001f)
        assertEquals(0.22f, props.minDensity, 0.001f)
        assertEquals(0.72f, props.maxDensity, 0.001f)
        assertEquals(0.70f, props.tilt, 0.001f)
        assertEquals(0.0f, props.stabilizer, 0.001f)

        // 2. Fine Ink
        val fineInk = presets.first { it.name == "Fine Ink" }
        props.applyGraphitePreset(fineInk)
        assertEquals("Fine Ink", props.activePreset)
        assertEquals(0.96f, props.hardness, 0.001f)
        assertEquals(0.0f, props.particleNoise, 0.001f)
        assertEquals(0.0f, props.grainDepth, 0.001f)
        assertEquals(1.0f, props.minDensity, 0.001f)
        assertEquals(1.0f, props.maxDensity, 0.001f)

        // 3. Brush Pen (pressure swell + velocity flick taper)
        val brushPen = presets.first { it.name == "Brush Pen" }
        props.applyGraphitePreset(brushPen)
        assertEquals("Brush Pen", props.activePreset)
        assertEquals(28.0f, props.size, 0.001f)
        assertEquals(0.08f, props.sizeBezierConfig.minPercent, 0.001f)
        assertEquals(0.45f, props.sizeVelocityBezierConfig.maxPercent, 0.001f)

        // 4. Charcoal
        val charcoal = presets.first { it.name == "Charcoal" }
        props.applyGraphitePreset(charcoal)
        assertEquals("Charcoal", props.activePreset)
        assertEquals(0.28f, props.hardness, 0.001f)
        assertEquals(0.82f, props.particleNoise, 0.001f)
        assertEquals(0.88f, props.grainDepth, 0.001f)
        assertEquals(1.25f, props.grainScale, 0.001f)

        // 5. Marker (Multiply layering)
        val marker = presets.first { it.name == "Marker" }
        props.applyGraphitePreset(marker)
        assertEquals("Marker", props.activePreset)
        assertEquals(0.90f, props.multiply, 0.001f)
        assertEquals(0.0f, props.wetness, 0.001f)

        // 6. Soft Airbrush
        val airbrush = presets.first { it.name == "Soft Airbrush" }
        props.applyGraphitePreset(airbrush)
        assertEquals("Soft Airbrush", props.activePreset)
        assertEquals(0.05f, props.hardness, 0.001f)
        assertEquals(110.0f, props.size, 0.001f)

        // 7. Watercolor (Wetness + Multiply)
        val watercolor = presets.first { it.name == "Watercolor" }
        props.applyGraphitePreset(watercolor)
        assertEquals("Watercolor", props.activePreset)
        assertEquals(0.80f, props.wetness, 0.001f)
        assertEquals(0.55f, props.multiply, 0.001f)

        // 8. Painterly Oil (Canvas tooth)
        val oil = presets.first { it.name == "Painterly Oil" }
        props.applyGraphitePreset(oil)
        assertEquals("Painterly Oil", props.activePreset)
        assertEquals(app.goodboy13.milton.core.constants.BrushDefaults.GRAIN_CANVAS, props.grainType)
        assertEquals(0.20f, props.wetness, 0.001f)
    }

    @Test
    fun testCustomPresetSerialization() {
        val custom = app.goodboy13.milton.core.constants.GraphitePreset(
            name = "Studio Inker",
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
            stabilizer = 0.08f,
            wetness = 0.62f,
            multiply = 0.84f,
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

        val serialized = app.goodboy13.milton.core.preferences.ToolPreferences.serializePresets(listOf(custom))
        val deserialized = app.goodboy13.milton.core.preferences.ToolPreferences.deserializePresets(serialized)

        assertEquals(1, deserialized.size)
        val loaded = deserialized[0]
        assertEquals("Studio Inker", loaded.name)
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
        assertEquals(0.08f, loaded.stabilizer, 0.001f)
        assertEquals(0.62f, loaded.wetness, 0.001f)
        assertEquals(0.84f, loaded.multiply, 0.001f)
        assertTrue(loaded.isCustom)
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
            stabilizer = 0f,
            sizeBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.NEUTRAL,
            sizeVelocityBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 0.25f),
            opacityBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.NEUTRAL,
            opacityVelocityBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR.copy(minPercent = 1.0f, maxPercent = 0.30f),
            hardnessBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.LINEAR.copy(minPercent = 0.25f, maxPercent = 1.0f),
            hardnessVelocityBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.NEUTRAL,
            flowBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.linearRange(0.20f, 0.80f),
            flowVelocityBezierConfig = app.goodboy13.milton.core.model.PressureCurveDefaults.NEUTRAL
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
    }

    @Test
    fun testStabilizerLiftoffCurvedPathViaJni() {
        val props = BrushProperties(
            size = 16f,
            spacing = 0.15f,
            stabilizer = 0.85f
        )
        val engine = BrushEngine(props)
        var t = 1000L
        engine.startStroke(0f, 0f, 0.9f, t)

        val curvePts = listOf(
            30f to 0f,
            60f to 0f,
            95f to 2f,
            130f to 8f,
            158f to 22f,
            178f to 48f,
            190f to 80f,
            196f to 112f,
            200f to 140f
        )
        var preLiftX = 0f
        var preLiftY = 0f
        for ((px, py) in curvePts) {
            t += 8L
            val dabs = engine.addPoint(px, py, 0.8f, t)
            if (dabs.isNotEmpty()) {
                preLiftX = dabs.last().x
                preLiftY = dabs.last().y
            }
        }

        val flushed = engine.endStroke()
        assertTrue("Expected flushed curved tail dabs, got ${flushed.size}", flushed.size >= 8)

        val cdx = 200f - preLiftX
        val cdy = 140f - preLiftY
        val clen = kotlin.math.hypot(cdx.toDouble(), cdy.toDouble()).toFloat().coerceAtLeast(1f)
        val nx = -cdy / clen
        val ny = cdx / clen
        val maxBow = flushed.maxOf { dab ->
            kotlin.math.abs((dab.x - preLiftX) * nx + (dab.y - preLiftY) * ny)
        }
        assertTrue("Expected curved trajectory bow > 10f instead of straight chord, got $maxBow", maxBow > 10f)
    }
}
