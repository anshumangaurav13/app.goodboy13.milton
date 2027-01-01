package app.goodboy13.milton

import app.goodboy13.milton.core.history.TileDelta
import app.goodboy13.milton.core.history.UndoManager
import app.goodboy13.milton.core.layer.LayerManager
import app.goodboy13.milton.core.tile.TileCoord
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupHistoryTest {
    private val layers = LayerManager()
    private val history = UndoManager()

    @After fun release() {
        history.release()
        layers.releaseAll()
    }

    private fun addLayer(name: String) {
        val active = layers.activeLayerId
        val layer = checkNotNull(layers.addLayer(name))
        history.pushAddLayer(layer.id, name, 1f, true, layers.layers.indexOf(layer), active)
    }

    private fun groupActiveLayer() {
        val before = layers.captureGroupSnapshot()
        layers.createGroup("Ink", listOf(layers.activeLayerId))
        history.pushGroupChange(before, layers.captureGroupSnapshot())
    }

    @Test fun newGroupAfterUndoDiscardsAbandonedLayerEvenAfterReplayingTheGroup() {
        addLayer("Abandoned")
        assertTrue(history.undo(layers))
        groupActiveLayer()
        assertFalse(history.canRedo)
        assertFalse(history.redo(layers))
        assertTrue(history.undo(layers))
        assertNull(layers.activeLayer.groupId)
        assertTrue(history.redo(layers))
        assertEquals(layers.groups.single().id, layers.activeLayer.groupId)
        assertFalse(history.redo(layers))
        assertEquals("Layer 1", layers.layers.single().name)
    }

    @Test fun olderGroupExpiresWhenLayerEditsFillTheHistory() {
        groupActiveLayer()
        repeat(history.maxHistorySize / 2 + 1) {
            addLayer("Temporary")
            val layer = layers.activeLayer
            assertTrue(layers.deleteLayer(layer.id))
            history.pushDeleteLayer(layer.id, layer.name, 1f, true, 1, layer.id, emptyMap())
        }
        repeat(history.maxHistorySize) { assertTrue(history.undo(layers)) }
        assertFalse(history.canUndo)
        assertFalse(history.undo(layers))
        assertEquals(layers.groups.single().id, layers.layers.single().groupId)
        repeat(history.maxHistorySize) { assertTrue(history.redo(layers)) }
        assertFalse(history.canRedo)
    }

    @Test fun groupEditsEvictOlderLayerAndGroupActionsInOrder() {
        addLayer("Retained")
        groupActiveLayer()
        val id = layers.groups.single().id
        repeat(history.maxHistorySize) { index ->
            val before = layers.captureGroupSnapshot()
            layers.renameGroup(id, "Name $index")
            history.pushGroupChange(before, layers.captureGroupSnapshot())
        }
        repeat(history.maxHistorySize) { assertTrue(history.undo(layers)) }
        assertEquals("Ink", layers.groups.single().name)
        assertFalse(history.canUndo)
        assertFalse(history.undo(layers))
        assertEquals("Retained", layers.activeLayer.name)
        addLayer("New branch")
        assertFalse(history.redo(layers))
        assertTrue(history.undo(layers))
        assertFalse(history.canUndo)
    }

    @Test fun mixedUndoAndRedoRestoreTheRightGroupAndLayer() {
        addLayer("Paint")
        groupActiveLayer()
        addLayer("Outline")
        assertTrue(history.undo(layers))
        assertEquals(layers.groups.single().id, layers.activeLayer.groupId)
        assertTrue(history.undo(layers))
        assertTrue(layers.groups.isEmpty())
        assertTrue(history.undo(layers))
        assertEquals("Layer 1", layers.layers.single().name)
        assertTrue(history.redo(layers))
        assertNull(layers.activeLayer.groupId)
        assertTrue(history.redo(layers))
        assertEquals(layers.groups.single().id, layers.activeLayer.groupId)
        assertTrue(history.redo(layers))
        assertEquals("Outline", layers.activeLayer.name)
        assertFalse(history.canRedo)
    }

    @Test fun singleMapHistoryCannotSkipAGroupOrReplayAnAbandonedStroke() {
        val layer = layers.activeLayer
        val map = layer.tileMap
        val pixels = ByteArray(TileCoord.TILE_SIZE * TileCoord.TILE_SIZE * 4) { 0xff.toByte() }
        val tile = map.getOrCreateTile(0, 0)
        tile.writePixels(pixels)
        tile.hasContent = true
        history.pushStroke(listOf(TileDelta(layer.id, tile.coord, null, UndoManager.compress(pixels))))
        groupActiveLayer()
        assertFalse(history.undo(map))
        assertTrue(history.undo(layers))
        assertTrue(history.undo(map))
        assertFalse(tile.hasContent)
        assertTrue(history.redo(layers))
        assertTrue(tile.hasContent)
        assertFalse(history.redo(map))
        assertTrue(history.undo(layers))
        groupActiveLayer()
        assertFalse(history.redo(map))
        assertFalse(tile.hasContent)
    }

    @Test fun deletingADuplicateDoesNotOverwriteItsOriginalFlags() {
        groupActiveLayer()
        val source = layers.activeLayer
        layers.setLayerAlphaLocked(source.id, true)
        val copy = checkNotNull(layers.duplicateLayerMetadataOnly(source.id))
        history.pushDuplicateLayer(
            copy.id, copy.name, 1f, true, 1, source.id, copy.isAlphaLocked, false, copy.groupId, emptyMap()
        )
        layers.setLayerAlphaLocked(copy.id, false)
        assertTrue(layers.deleteLayer(copy.id))
        history.pushDeleteLayer(copy.id, copy.name, 1f, true, 1, copy.id, emptyMap(), groupId = copy.groupId)
        assertTrue(history.undo(layers))
        assertFalse(layers.activeLayer.isAlphaLocked)
        assertTrue(history.undo(layers))
        assertTrue(history.redo(layers))
        assertEquals(copy.id, layers.activeLayerId)
        assertEquals(source.groupId, layers.activeLayer.groupId)
        assertTrue(layers.activeLayer.isAlphaLocked)
    }
}
