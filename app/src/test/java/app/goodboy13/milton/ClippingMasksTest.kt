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
}
