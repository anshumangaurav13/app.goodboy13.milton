package app.goodboy13.milton

import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.ui.state.BrushParamKey
import app.goodboy13.milton.ui.state.BrushPresetDiff
import app.goodboy13.milton.ui.state.BrushStudioSessionMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushPresetDiffTest {
    @Test fun detectsModifiedParametersWithoutMutatingPreset() {
        val base = BrushDefaults.GRAPHITE_PRESETS.first()
        val exact = BrushPresetDiff.compute(
            preset = base,
            brushSize = base.size,
            brushOpacity = base.opacity,
            brushHardness = base.hardness,
            brushFlow = base.flow,
            brushSpacing = base.spacing,
            brushTilt = base.tilt,
            tip = base.tip,
            tipRotation = base.tipRotation,
            grainType = base.grainType,
            grainScale = base.grainScale,
            grainDepth = base.grainDepth,
            grainRotation = base.grainRotation,
            particleNoise = base.particleNoise,
            paperBite = base.paperBite,
            wetness = base.wetness,
            colorMix = base.colorMix,
            impasto = base.impasto,
            multiply = base.multiply,
            pooling = base.pooling,
            skip = base.skip,
            jitter = base.jitter,
            sizeBezier = base.sizeBezier,
            sizeVelBezier = base.sizeVelocityBezier,
            opacityBezier = base.opacityBezier,
            opacityVelBezier = base.opacityVelocityBezier,
            hardnessBezier = base.hardnessBezier,
            hardnessVelBezier = base.hardnessVelocityBezier,
            flowBezier = base.flowBezier,
            flowVelBezier = base.flowVelocityBezier,
            tiltBezier = base.tiltBezier
        )
        assertFalse(exact.isModified)
        assertEquals(0, exact.modifiedCount)

        val modified = BrushPresetDiff.compute(
            preset = base,
            brushSize = base.size + 12f,
            brushOpacity = (base.opacity * 0.5f).coerceAtLeast(0.05f),
            brushHardness = base.hardness,
            brushFlow = base.flow,
            brushSpacing = base.spacing,
            brushTilt = base.tilt,
            tip = base.tip,
            tipRotation = base.tipRotation,
            grainType = base.grainType,
            grainScale = base.grainScale,
            grainDepth = base.grainDepth,
            grainRotation = base.grainRotation,
            particleNoise = base.particleNoise,
            paperBite = base.paperBite,
            wetness = base.wetness,
            colorMix = base.colorMix,
            impasto = base.impasto,
            multiply = base.multiply,
            pooling = base.pooling,
            skip = base.skip,
            jitter = base.jitter,
            sizeBezier = base.sizeBezier,
            sizeVelBezier = base.sizeVelocityBezier,
            opacityBezier = base.opacityBezier,
            opacityVelBezier = base.opacityVelocityBezier,
            hardnessBezier = base.hardnessBezier,
            hardnessVelBezier = base.hardnessVelocityBezier,
            flowBezier = base.flowBezier,
            flowVelBezier = base.flowVelocityBezier,
            tiltBezier = base.tiltBezier
        )
        assertTrue(modified.isModified)
        assertTrue(modified.isChanged(BrushParamKey.SIZE))
        assertTrue(modified.isChanged(BrushParamKey.OPACITY))
        assertFalse(modified.isChanged(BrushParamKey.HARDNESS))
    }

    @Test fun sessionMemoryPreservesMultipleOpenSectionsAndScroll() {
        var mem = BrushStudioSessionMemory()
        mem = mem.toggle("advanced").toggle("texture").copy(scrollOffsetPx = 240)
        assertTrue(mem.isOpen("advanced"))
        assertTrue(mem.isOpen("texture"))
        assertEquals(240, mem.scrollOffsetPx)
        mem = mem.toggle("texture")
        assertTrue(mem.isOpen("advanced"))
        assertFalse(mem.isOpen("texture"))
    }
}
