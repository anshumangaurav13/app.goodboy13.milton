package app.goodboy13.milton

import app.goodboy13.milton.core.brush.BrushEngine
import app.goodboy13.milton.core.brush.BrushProperties
import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.brush.TipMasks
import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.core.preferences.ToolPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushTipTest {
    @Test
    fun nativeDabsRetainTipThroughInterpolationWithoutLosingFlowOrTilt() {
        val props = BrushProperties(pooling = 0f, skip = 0f, jitter = 0f)
        val engine = BrushEngine(props)
        try {
            for (tip in BrushTip.entries) {
                props.pencilTip = tip
                val first = engine.startStroke(0f, 0f, 1f, 0L, 0.8f).single()
                assertEquals(tip, BrushTip.fromMode(first.brushMode))
                assertEquals(1, first.brushMode and 255)
                assertTrue(first.radius > props.size * 0.5f)
                assertEquals(0.8f, first.flow, 0.001f)
                val more = engine.addPoint(100f, 20f, 0.5f, 35L, 0.2f)
                assertTrue(more.isNotEmpty())
                assertTrue(more.all { it.brushMode == first.brushMode })
                engine.endStroke()
            }
        } finally {
            engine.release()
        }
    }

    @Test
    fun lightPencilStrokesAreFinerAndDepositLessThanFirmStrokes() {
        val props = BrushProperties()
        val engine = BrushEngine(props)
        try {
            for (preset in BrushDefaults.GRAPHITE_PRESETS.take(3)) {
                props.applyGraphitePreset(preset)
                val light = engine.startStroke(0f, 0f, 0.1f).single()
                val firm = engine.startStroke(0f, 0f, 0.95f).single()
                assertTrue(light.radius >= 0.75f && light.radius < firm.radius * 0.5f)
                assertTrue(light.alpha * light.flow < firm.alpha * firm.flow * 0.25f)
            }
        } finally {
            engine.release()
        }
    }

    @Test
    fun customTipSurvivesEraserAndLegacyPresetsRemainRound() {
        val props = BrushProperties(pencilTip = BrushTip.FLAT_LEAD)
        props.applyPreset(BrushType.ERASER)
        assertEquals(BrushTip.ROUND, props.tip)
        props.applyPreset(BrushType.PENCIL)
        assertEquals(BrushTip.FLAT_LEAD, props.tip)
        val old = ToolPreferences.deserializePresets("""[{"name":"Old"},{"name":"Other","tip":"UNKNOWN"}]""")
        assertEquals(listOf(BrushTip.ROUND, BrushTip.ROUND), old.map { it.tip })
    }

    @Test
    fun selectingAPresetReplacesTheOverrideAndRestoresItsSpacing() {
        val props = BrushProperties()
        props.applyPreset(BrushType.PAINTBRUSH)
        props.applyGraphitePreset(BrushDefaults.PAINT_PRESETS.first { it.name == "Chisel Marker" })
        assertEquals(BrushTip.CHISEL, props.tip)
        assertEquals(0.035f, props.spacing, 0.0001f)
        assertEquals(BrushTip.CHISEL, props.paintTip)
        props.applyPreset(BrushType.PENCIL)
        props.pencilTip = BrushTip.BRISTLE
        props.applyGraphitePreset(BrushDefaults.GRAPHITE_PRESETS.first { it.name == "Sketch Pencil" })
        assertEquals(BrushTip.GRAPHITE, props.tip)
        assertEquals(props.spacing, props.tip.spacing(props.spacing), 0f)
        props.applyGraphitePreset(BrushDefaults.GRAPHITE_PRESETS.first { it.name == "Soft Graphite" })
        assertEquals(BrushTip.FLAT_LEAD, props.tip)
        // Paint preset & tip stayed isolated from Sketch switches.
        props.applyPreset(BrushType.PAINTBRUSH)
        assertEquals(BrushTip.CHISEL, props.tip)
        assertEquals("Chisel Marker", props.activePaintPreset)
    }

    @Test
    fun chiselHasDirectionalCoverageAndAllTipsRespectTileBounds() {
        fun chisel(x: Float, y: Float) = TipMasks.coverage(BrushTip.CHISEL, x, y, 0.9f)
        assertTrue(chisel(0.6f, -0.35f) > 0.95f)
        assertEquals(0f, chisel(0.35f, 0.6f), 0f)
        for (tip in BrushTip.entries) {
            val center = TipMasks.coverage(tip, 0f, 0f, 0.5f)
            assertTrue("Expected center coverage > 0.25 for $tip, got $center", center > 0.25f)
            for (row in -50..50) for (col in -50..50) {
                val x = row / 50f
                val y = col / 50f
                val soft = TipMasks.coverage(tip, x, y, 0.2f)
                val hard = TipMasks.coverage(tip, x, y, 0.95f)
                assertTrue(soft in 0f..hard && hard <= 1f)
                if (x * x + y * y >= 1f) assertEquals(0f, hard, 0f)
            }
        }
    }
}
