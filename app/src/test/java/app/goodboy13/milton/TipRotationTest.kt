package app.goodboy13.milton

import app.goodboy13.milton.core.brush.BrushEngine
import app.goodboy13.milton.core.brush.BrushProperties
import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.brush.TipOrientation
import app.goodboy13.milton.core.brush.TipRotation
import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.core.memory.NativeDabRingBuffer
import app.goodboy13.milton.core.preferences.ToolPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class TipRotationTest {
    private val right = (PI / 2).toFloat()

    @Test
    fun directionalPresetsFollowByDefaultAndCustomOptOutSurvivesSaving() {
        val props = BrushProperties()
        assertTrue(props.tipRotation.followStylus)
        val fixed = setOf("Hard Pencil", "Mech 0.5", "Fine Ink", "Ball Pen", "Fountain Stub", "Soft Airbrush")
        for (preset in BrushDefaults.GRAPHITE_PRESETS) {
            props.applyGraphitePreset(preset)
            assertEquals(preset.name, preset.name !in fixed, props.tipRotation.followStylus)
        }
        val locked = BrushDefaults.GRAPHITE_PRESETS.first().copy(tipRotation = TipRotation(25f, false))
        props.applyGraphitePreset(ToolPreferences.deserializePresets(ToolPreferences.serializePresets(listOf(locked))).single())
        assertEquals(TipRotation(25f, false), props.tipRotation)
    }

    @Test
    fun fixedRotationIgnoresTiltAndCanvasTransform() {
        val tip = TipOrientation()
        tip.begin(BrushTip.CHISEL, TipRotation(35f), true)
        assertEquals(35f, tip.sample(0.6f, right, 45f, true), 0.01f)
        tip.begin(BrushTip.CHISEL, TipRotation(35f, true), false)
        assertEquals(35f, tip.sample(0.6f, 0f, 0f, false), 0.01f)
    }

    @Test
    fun tiltedChiselAlignsItsLongEdgeWithPenPlusOffset() {
        val tip = TipOrientation()
        tip.begin(BrushTip.CHISEL, TipRotation(10f, true), true)
        // The unrotated chisel is cut at -30 degrees.
        assertEquals(40f, tip.sample(0.4f, right, 0f, false), 0.01f)
        assertEquals(355f, tip.sample(0.4f, right, 45f, false), 0.01f)
        assertEquals(175f, tip.sample(0.4f, right, 45f, true), 0.01f)
        tip.begin(BrushTip.BRISTLE, TipRotation(0f, true), true)
        assertEquals(270f, tip.sample(0.4f, right, 0f, false), 0.01f)
    }

    @Test
    fun uprightNoiseHoldsLastDirectionUntilTheNextStroke() {
        val tip = TipOrientation()
        val rotation = TipRotation(15f, true)
        tip.begin(BrushTip.FLAT_LEAD, rotation, true)
        assertEquals(15f, tip.sample(0.02f, -right, 0f, false), 0.01f)
        assertEquals(45f, tip.sample(0.5f, right, 0f, false), 0.01f)
        assertEquals(45f, tip.sample(0.01f, -right, 0f, false), 0.01f)
        assertEquals(45f, tip.sample(0.09f, 0f, 0f, false), 0.01f)
        tip.begin(BrushTip.FLAT_LEAD, rotation, true)
        assertEquals(15f, tip.sample(0f, 0f, 0f, false), 0.01f)
    }

    @Test
    fun nativeDabsInterpolateThroughZeroWithoutChangingShape() {
        val engine = BrushEngine(BrushProperties(pencilTip = BrushTip.CHISEL, pencilRotation = TipRotation(350f)))
        val ring = NativeDabRingBuffer(128)
        try {
            engine.startStroke(0f, 0f, 1f, outRing = ring)
            engine.addPoint(64f, 0f, 1f, outRing = ring, tipDegrees = 10f)
            assertTrue(ring.count > 12)
            for (i in 0 until ring.count) {
                val mode = ring.getBrushMode(i)
                assertEquals(BrushTip.CHISEL, BrushTip.fromMode(mode))
                val actual = TipRotation.fromMode(mode)
                val unwrapped = if (actual < 180f) actual + 360f else actual
                assertEquals(350f + 20f * ring.getX(i) / 64f, unwrapped, 0.06f)
            }
        } finally {
            engine.release()
        }
    }

    @Test
    fun customRotationRoundTripsIndependentlyOfPaperAndResetsOnPresetChange() {
        val preset = BrushDefaults.GRAPHITE_PRESETS.first().copy(
            tipRotation = TipRotation(235f, true), grainRotation = 17f, isCustom = true
        )
        val props = BrushProperties()
        props.applyGraphitePreset(ToolPreferences.deserializePresets(ToolPreferences.serializePresets(listOf(preset))).single())
        assertEquals(17f, props.grainRotation, 0f)
        props.applyPreset(BrushType.ERASER)
        assertEquals(TipRotation.DEFAULT, props.tipRotation)
        props.applyPreset(BrushType.PENCIL)
        assertEquals(preset.tipRotation, props.tipRotation)
        props.applyGraphitePreset(BrushDefaults.GRAPHITE_PRESETS.first())
        assertEquals(TipRotation(0f, true), props.tipRotation)
        val legacy = ToolPreferences.deserializePresets("""[{"name":"Old","tip":"CHISEL"}]""").single()
        assertEquals(TipRotation.DEFAULT, legacy.tipRotation)
    }
}
