package app.goodboy13.milton

import app.goodboy13.milton.core.layer.AlphaLockMath
import app.goodboy13.milton.core.layer.LayerManager
import app.goodboy13.milton.core.storage.DocumentMetadata
import app.goodboy13.milton.core.storage.LayerDescriptor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlphaLockTest {
    @Test fun transparentPixelsRemainTransparent() {
        val out = AlphaLockMath.compositePremulPixel(
            dstR = 0, dstG = 0, dstB = 0, dstA = 0,
            srcR = 255, srcG = 0, srcB = 0, srcA = 255
        )
        assertArrayEquals(intArrayOf(0, 0, 0, 0), out)
    }

    @Test fun partialAlphaEdgeRetainsExactAlphaAndValidPremulRgb() {
        // 50% red (premul: 128, 0, 0, 128) painted with opaque blue (0, 0, 255, 255)
        val opaqueOver = AlphaLockMath.compositePremulPixel(
            dstR = 128, dstG = 0, dstB = 0, dstA = 128,
            srcR = 0, srcG = 0, srcB = 255, srcA = 255
        )
        assertArrayEquals(intArrayOf(0, 0, 128, 128), opaqueOver)

        // 50% red painted with 50% green (premul: 0, 128, 0, 128)
        val partialOver = AlphaLockMath.compositePremulPixel(
            dstR = 128, dstG = 0, dstB = 0, dstA = 128,
            srcR = 0, srcG = 128, srcB = 0, srcA = 128
        )
        assertEquals(128, partialOver[3])
        assertTrue(partialOver[0] in 60..66)
        assertTrue(partialOver[1] in 60..66)
        assertTrue(partialOver[0] <= partialOver[3] && partialOver[1] <= partialOver[3] && partialOver[2] <= partialOver[3])
    }

    @Test fun multiplyStaysWithinExistingAlphaAndEraserIsBlocked() {
        // White (128, 128, 128, 128) multiplied by red (255, 0, 0, 255) -> (128, 0, 0, 128)
        val multiplied = AlphaLockMath.compositePremulPixel(
            dstR = 128, dstG = 128, dstB = 128, dstA = 128,
            srcR = 255, srcG = 0, srcB = 0, srcA = 255,
            multiply = 1f
        )
        assertArrayEquals(intArrayOf(128, 0, 0, 128), multiplied)
        assertFalse(AlphaLockMath.shouldAllowEraser(isAlphaLocked = true))
        assertTrue(AlphaLockMath.shouldAllowEraser(isAlphaLocked = false))
    }

    @Test fun alphaLockPersistsInDocumentMetadataAndDefaultsFalseForLegacyJson() {
        val meta = DocumentMetadata(title = "Lock Test")
        meta.layers.add(LayerDescriptor(1L, "Base", 1.0f, true, emptyList(), isAlphaLocked = true))
        meta.layers.add(LayerDescriptor(2L, "Top", 0.5f, true, emptyList(), isAlphaLocked = false))

        val restored = DocumentMetadata.fromJson(meta.toJson())
        assertTrue(restored.layers[0].isAlphaLocked)
        assertFalse(restored.layers[1].isAlphaLocked)

        val legacyJson = """{"title":"Old","layers":[{"id":1,"name":"Layer 1","opacity":1.0,"isVisible":true,"tiles":[]}]}"""
        assertFalse(DocumentMetadata.fromJson(legacyJson).layers.single().isAlphaLocked)
    }

    @Test fun layerManagerUpdatesAndRestoresAlphaLock() {
        val manager = LayerManager(cacheBaseDir = null)
        val id = manager.activeLayerId
        assertFalse(manager.activeLayer.isAlphaLocked)

        manager.setLayerAlphaLocked(id, true)
        assertTrue(manager.activeLayer.isAlphaLocked)

        manager.restoreLayersFromMetadata(
            layersMetadata = listOf(LayerDescriptor(7L, "Inks", 0.8f, true, emptyList(), isAlphaLocked = true)),
            targetActiveId = 7L,
            onLayerRestored = { _, _ -> }
        )
        assertTrue(manager.getLayer(7L)?.isAlphaLocked == true)
    }
}
