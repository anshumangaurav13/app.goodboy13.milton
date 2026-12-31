package app.goodboy13.milton

import app.goodboy13.milton.core.layer.LayerCompositing
import app.goodboy13.milton.core.layer.LayerGroup
import app.goodboy13.milton.core.layer.LayerManager
import app.goodboy13.milton.core.storage.DocumentMetadata
import app.goodboy13.milton.core.storage.LayerDescriptor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClippingMasksTest {
    @Test fun resolveBaseAndRenderRunsHandleMissingAndStackedMasks() {
        // [0]=clip(no base), [1]=base, [2]=clip, [3]=clip, [4]=base2
        val flags = listOf(true, false, true, true, false)
        assertNull(LayerCompositing.resolveBaseIndexFromFlags(flags, 0))
        assertNull(LayerCompositing.resolveBaseIndexFromFlags(flags, 1))
        assertEquals(1, LayerCompositing.resolveBaseIndexFromFlags(flags, 2))
        assertEquals(1, LayerCompositing.resolveBaseIndexFromFlags(flags, 3))
        assertNull(LayerCompositing.resolveBaseIndexFromFlags(flags, 4))

        val runs = LayerCompositing.buildRenderRuns(flags)
        assertEquals(3, runs.size)
        assertEquals(LayerCompositing.RenderRun(0, emptyList()), runs[0])
        assertEquals(LayerCompositing.RenderRun(1, listOf(2, 3)), runs[1])
        assertEquals(LayerCompositing.RenderRun(4, emptyList()), runs[2])
    }

    @Test fun srcAtopMergePreservesBaseAlphaAndZeroesTransparent() {
        // Pixel 0: transparent base + opaque red clip -> stays transparent
        // Pixel 1: 50% blue base (0, 0, 128, 128) + opaque red clip (255, 0, 0, 255) -> (128, 0, 0, 128)
        val dst = byteArrayOf(0, 0, 0, 0, 0, 0, 128.toByte(), 128.toByte())
        val src = byteArrayOf(255.toByte(), 0, 0, 255.toByte(), 255.toByte(), 0, 0, 255.toByte())
        LayerCompositing.compositePremulSrcAtop(dst, src, 1.0f, 1.0f)
        assertArrayEquals(
            byteArrayOf(0, 0, 0, 0, 128.toByte(), 0, 0, 128.toByte()),
            dst
        )
    }

    @Test fun clippingFlagPersistsAndDefaultsFalseOnLegacyManifest() {
        val meta = DocumentMetadata(title = "Clip")
        meta.layers.add(LayerDescriptor(1L, "Base", 1.0f, true, emptyList(), isAlphaLocked = false, isClippingMask = false))
        meta.layers.add(LayerDescriptor(2L, "Shade", 0.7f, true, emptyList(), isAlphaLocked = true, isClippingMask = true))
        val restored = DocumentMetadata.fromJson(meta.toJson())
        assertFalse(restored.layers[0].isClippingMask)
        assertTrue(restored.layers[1].isClippingMask)

        val legacy = """{"title":"Old","layers":[{"id":1,"name":"Layer 1","opacity":1.0,"isVisible":true,"tiles":[]}]}"""
        assertFalse(DocumentMetadata.fromJson(legacy).layers.single().isClippingMask)
    }

    @Test fun layerManagerUpdatesClippingOnReorderAndDelete() {
        val manager = LayerManager(cacheBaseDir = null)
        val base = manager.activeLayer
        val shade = manager.addLayer("Shade")!!
        manager.setLayerClippingMask(shade.id, true)
        assertTrue(shade.isClippingMask)
        assertEquals(0, LayerCompositing.resolveBaseIndex(manager.layers, 1))

        // Move shade to bottom -> missing base resolves to null
        manager.moveLayerDown(shade.id)
        assertNull(LayerCompositing.resolveBaseIndex(manager.layers, 0))
    }

    @Test fun groupEffectiveOpacityMultipliesAndHidesCleanly() {
        assertEquals(0f, LayerCompositing.effectiveOpacity(isVisible = true, opacity = 0.8f, groupVisible = false, groupOpacity = 1f), 0.001f)
        assertEquals(0.4f, LayerCompositing.effectiveOpacity(isVisible = true, opacity = 0.8f, groupVisible = true, groupOpacity = 0.5f), 0.001f)
        val parsed = LayerGroup.fromJson(LayerGroup(3L, "Character", 0.6f, isVisible = true, isCollapsed = true).toJson())
        assertEquals(LayerGroup(3L, "Character", 0.6f, isVisible = true, isCollapsed = true), parsed)
    }

    @Test fun partitionForLiveLayerKeepsEveryClipRunIntact() {
        // [0]=orphanClip, [1]=base1, [2]=clip1a, [3]=clip1b, [4]=clip1c, [5]=base2, [6]=clip2a, [7]=normal
        val flags = listOf(true, false, true, true, true, false, true, false)

        // Orphaned clipping mask stays standalone
        assertEquals(
            LayerCompositing.LiveClipPartition.Standalone(belowIndices = emptyList(), aboveIndices = listOf(1, 2, 3, 4, 5, 6, 7)),
            LayerCompositing.partitionForLiveLayer(flags, 0)
        )
        // Base of run 1 keeps clip1a..clip1c inside run, above starts at base2 (no orphan clip!)
        assertEquals(
            LayerCompositing.LiveClipPartition.ClipBase(
                belowIndices = listOf(0),
                clippedAboveIndices = listOf(2, 3, 4),
                aboveIndices = listOf(5, 6, 7)
            ),
            LayerCompositing.partitionForLiveLayer(flags, 1)
        )
        // Middle clipping mask clip1b keeps [base1, clip1a] below in-run and [clip1c] above in-run
        assertEquals(
            LayerCompositing.LiveClipPartition.ClipMask(
                belowIndices = listOf(0),
                baseIndex = 1,
                runBelowIndices = listOf(1, 2),
                runAboveIndices = listOf(4),
                aboveIndices = listOf(5, 6, 7)
            ),
            LayerCompositing.partitionForLiveLayer(flags, 3)
        )
        // Standalone normal layer above run 2
        assertEquals(
            LayerCompositing.LiveClipPartition.Standalone(belowIndices = listOf(0, 1, 2, 3, 4, 5, 6), aboveIndices = emptyList()),
            LayerCompositing.partitionForLiveLayer(flags, 7)
        )
    }

    @Test fun hasVisibleOutputRespectsHiddenBaseHidingClippedStack() {
        val manager = LayerManager(cacheBaseDir = null)
        val hiddenBase = manager.activeLayer
        val visibleClip = manager.addLayer("Clip")!!
        manager.setLayerClippingMask(visibleClip.id, true)
        manager.setLayerVisibility(hiddenBase.id, false)

        assertFalse(LayerCompositing.hasVisibleOutput(manager.layers, manager.groupsMap))
        assertEquals(listOf(1), LayerCompositing.dependentClippedIndices(manager.layers, 0))
        assertEquals(emptyList<Int>(), LayerCompositing.dependentClippedIndices(manager.layers, 1))

        manager.setLayerVisibility(hiddenBase.id, true)
        assertTrue(LayerCompositing.hasVisibleOutput(manager.layers, manager.groupsMap))
    }

    @Test fun liveClipShaderMathMatchesCommittedSrcAtopForSemiTransparentStacks() {
        data class Rgba(val r: Float, val g: Float, val b: Float, val a: Float) {
            fun scale(s: Float) = Rgba(r * s, g * s, b * s, a * s)
        }
        fun over(src: Rgba, dst: Rgba): Rgba {
            val inv = 1f - src.a
            return Rgba(src.r + dst.r * inv, src.g + dst.g * inv, src.b + dst.b * inv, src.a + dst.a * inv)
        }
        fun srcAtop(src: Rgba, dst: Rgba): Rgba {
            val inv = 1f - src.a
            return Rgba(src.r * dst.a + dst.r * inv, src.g * dst.a + dst.g * inv, src.b * dst.a + dst.b * inv, dst.a)
        }
        fun assertRgbaEquals(expected: Rgba, actual: Rgba) {
            assertEquals(expected.r, actual.r, 1e-5f)
            assertEquals(expected.g, actual.g, 1e-5f)
            assertEquals(expected.b, actual.b, 1e-5f)
            assertEquals(expected.a, actual.a, 1e-5f)
        }

        // Semi-transparent white canvas bg, below layer, semi-transparent base (e.g. pencil stroke), 3 clipped layers, above layer
        val bg = Rgba(1f, 1f, 1f, 1f)
        val belowLayer = Rgba(0.2f, 0.3f, 0.1f, 0.4f)
        val below = over(belowLayer, bg)
        val above = Rgba(0.1f, 0.4f, 0.2f, 0.5f)
        val alphas = floatArrayOf(0f, 0.3f, 0.5f, 0.8f, 1f)
        val c1Raw = Rgba(0.8f, 0.1f, 0.1f, 0.9f)
        val c2Raw = Rgba(0.05f, 0.2f, 0.6f, 0.7f)
        val c3Raw = Rgba(0.3f, 0.5f, 0.05f, 0.6f)

        for (baseAlpha in alphas) {
            for (baseOp in floatArrayOf(0.4f, 1f)) {
                val base = Rgba(0.1f * baseAlpha, 0.15f * baseAlpha, 0.2f * baseAlpha, baseAlpha).scale(baseOp)
                for (c2Op in floatArrayOf(0f, 0.5f, 1f)) {
                    val c1 = c1Raw.scale(0.8f)
                    val c2 = c2Raw.scale(c2Op)
                    val c3 = c3Raw.scale(0.6f)

                    // Committed renderCompositeLayerRuns ground truth
                    val committedRun = srcAtop(c3, srcAtop(c2, srcAtop(c1, base)))
                    val committed = over(above, over(committedRun, below))

                    // LiveWetCompositeShader CLIP_MODE_BASE (painting on base)
                    val cAboveForBase = over(c3, over(c2, c1))
                    val liveBaseRun = srcAtop(cAboveForBase, base)
                    val liveBase = over(above, over(liveBaseRun, below))
                    assertRgbaEquals(committed, liveBase)

                    // LiveWetCompositeShader CLIP_MODE_MASK (painting on middle mask c2)
                    val gBelow = srcAtop(c1, base)
                    val liveMaskRun = srcAtop(c3, srcAtop(c2, gBelow))
                    val liveMask = over(above, over(liveMaskRun, below))
                    assertRgbaEquals(committed, liveMask)
                }
            }
        }
    }
}
