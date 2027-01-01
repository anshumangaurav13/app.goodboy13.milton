package app.goodboy13.milton

import app.goodboy13.milton.core.layer.LayerManager
import app.goodboy13.milton.core.model.WorldRect
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerRestoreTest {
    private val layers = LayerManager()
    private val bounds = WorldRect(0f, 0f, 500f, 500f)

    @After fun release() = layers.releaseAll()

    private fun deferActiveTile() {
        val map = layers.activeLayer.tileMap
        map.getOrCreateTile(0, 0).isOnDisk = true
        map.getVisibleTiles(bounds, maxRestores = 0)
        assertTrue(map.hasPendingRestores)
    }

    @Test fun hidingAGroupPausesPendingRestoresUntilVisibleAgain() {
        val layer = layers.activeLayer
        val group = layers.createGroup("Paint", listOf(layer.id))
        deferActiveTile()
        assertTrue(layers.hasPendingRestores)
        layers.setGroupVisibility(group.id, false)
        assertFalse(layers.hasPendingRestores)
        assertTrue(layer.tileMap.hasPendingRestores)
        layers.setGroupVisibility(group.id, true)
        assertTrue(layers.hasPendingRestores)
        layers.setLayerOpacity(layer.id, 0.1f)
        layers.setGroupOpacity(group.id, 0.005f)
        assertFalse(layers.hasPendingRestores)
        layers.setGroupOpacity(group.id, 0.5f)
        assertTrue(layers.hasPendingRestores)
    }

    @Test fun hiddenBaseSuppressesItsClippedLayerButNotOtherLayers() {
        val base = layers.activeLayer
        val mask = checkNotNull(layers.addLayer("Mask"))
        layers.setLayerClippingMask(mask.id, true)
        deferActiveTile()
        layers.setLayerVisibility(base.id, false)
        assertFalse(layers.hasPendingRestores)
        checkNotNull(layers.addLayer("Visible"))
        deferActiveTile()
        assertTrue(layers.hasPendingRestores)
        layers.setLayerVisibility(layers.activeLayerId, false)
        assertFalse(layers.hasPendingRestores)
        layers.setLayerVisibility(base.id, true)
        assertTrue(layers.hasPendingRestores)
    }
}
