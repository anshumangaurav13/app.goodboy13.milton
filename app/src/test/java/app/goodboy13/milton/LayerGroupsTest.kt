package app.goodboy13.milton

import app.goodboy13.milton.core.layer.LayerGroup
import app.goodboy13.milton.core.layer.LayerManager
import app.goodboy13.milton.core.storage.DocumentMetadata
import app.goodboy13.milton.core.storage.LayerDescriptor
import app.goodboy13.milton.ui.components.LayerDisplayRow
import app.goodboy13.milton.ui.components.computeReorderedBottomToTopIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerGroupsTest {
    @Test fun groupsPersistInDocumentMetadataAndDefaultEmpty() {
        val meta = DocumentMetadata(title = "Groups")
        meta.groups.add(LayerGroup(10L, "BG", 0.7f, isVisible = true, isCollapsed = true))
        meta.layers.add(LayerDescriptor(1L, "Sky", 1f, true, emptyList(), groupId = 10L))
        meta.layers.add(LayerDescriptor(2L, "Hero", 1f, true, emptyList(), groupId = null))

        val restored = DocumentMetadata.fromJson(meta.toJson())
        assertEquals(1, restored.groups.size)
        assertEquals(LayerGroup(10L, "BG", 0.7f, isVisible = true, isCollapsed = true), restored.groups[0])
        assertEquals(10L, restored.layers[0].groupId)
        assertNull(restored.layers[1].groupId)

        val legacy = """{"title":"Old","layers":[{"id":1,"name":"Layer 1","opacity":1.0,"isVisible":true,"tiles":[]}]}"""
        val legacyMeta = DocumentMetadata.fromJson(legacy)
        assertTrue(legacyMeta.groups.isEmpty())
        assertNull(legacyMeta.layers.single().groupId)
    }

    @Test fun createToggleReorderUngroupAndLayerCapWorkCleanly() {
        val manager = LayerManager(cacheBaseDir = null)
        val l1 = manager.activeLayer
        val l2 = manager.addLayer("L2")!!
        val l3 = manager.addLayer("L3")!!

        val group = manager.createGroup("Ink", listOf(l1.id, l2.id))
        assertNotNull(group)
        assertEquals(group.id, l1.groupId)
        assertEquals(group.id, l2.groupId)
        assertNull(l3.groupId)

        manager.setGroupCollapsed(group.id, true)
        assertTrue(manager.getGroup(group.id)!!.isCollapsed)
        manager.setGroupVisibility(group.id, false)
        assertFalse(manager.getGroup(group.id)!!.isVisible)
        manager.setGroupOpacity(group.id, 0.45f)
        assertEquals(0.45f, manager.getGroup(group.id)!!.opacity, 0.001f)

        // Move group [l1, l2] above l3 preserving internal stacking order
        assertTrue(manager.moveGroupUp(group.id))
        assertEquals(listOf(l3.id, l1.id, l2.id), manager.layers.map { it.id })

        // Move group back down
        assertTrue(manager.moveGroupDown(group.id))
        assertEquals(listOf(l1.id, l2.id, l3.id), manager.layers.map { it.id })

        // Ungroup leaves layers and order intact
        manager.ungroup(group.id)
        assertNull(manager.getGroup(group.id))
        assertNull(l1.groupId)
        assertNull(l2.groupId)
        assertEquals(listOf(l1.id, l2.id, l3.id), manager.layers.map { it.id })
    }

    @Test fun duplicateRespects16LayerLimitAndIsIndependent() {
        val manager = LayerManager(cacheBaseDir = null)
        val src = manager.activeLayer
        manager.setLayerOpacity(src.id, 0.65f)
        manager.setLayerAlphaLocked(src.id, true)
        val dup = manager.duplicateLayerMetadataOnly(src.id)
        assertNotNull(dup)
        assertEquals("${src.name} Copy", dup!!.name)
        assertEquals(0.65f, dup.opacity, 0.001f)
        assertTrue(dup.isAlphaLocked)
        assertTrue(dup.id != src.id)

        // Mutating duplicate does not affect source
        manager.renameLayer(dup.id, "Renamed")
        manager.setLayerAlphaLocked(dup.id, false)
        assertTrue(src.isAlphaLocked)
        assertEquals("Layer 1", src.name)

        // Fill up to 16 layers and confirm duplicate returns null at limit
        while (manager.canAddLayer()) {
            assertNotNull(manager.addLayer())
        }
        assertEquals(LayerManager.MAX_LAYERS, manager.layers.size)
        assertNull(manager.duplicateLayerMetadataOnly(src.id))
    }

    @Test fun groupActionsUndoAndRedoInChronologicalOrder() {
        val manager = LayerManager(cacheBaseDir = null)
        val undo = app.goodboy13.milton.core.history.UndoManager()
        val l1 = manager.activeLayer
        val l2 = manager.addLayer("L2")!!

        val beforeCreate = manager.captureGroupSnapshot()
        val group = manager.createGroup("Group A", listOf(l1.id, l2.id))
        val afterCreate = manager.captureGroupSnapshot()
        undo.pushGroupChange(beforeCreate, afterCreate)
        assertTrue(undo.canUndo)

        assertTrue(undo.undo(manager))
        assertNull(manager.getGroup(group.id))
        assertNull(l1.groupId)
        assertNull(l2.groupId)
        assertTrue(undo.canRedo)

        assertTrue(undo.redo(manager))
        assertNotNull(manager.getGroup(group.id))
        assertEquals(group.id, l1.groupId)
        assertEquals(group.id, l2.groupId)
        undo.release()
    }

    @Test fun dragReorderMapsDisplaySlotsAccuratelyWithCollapsedAndExpandedGroups() {
        val manager = LayerManager(cacheBaseDir = null)
        val l1 = manager.activeLayer
        val l2 = manager.addLayer("L2")!!
        val l3 = manager.addLayer("L3")!!
        val l4 = manager.addLayer("L4")!!
        val group = manager.createGroup("G1", listOf(l2.id, l3.id))
        val reversed = manager.layers.reversed() // [l4, l3(G1), l2(G1), l1]

        // Collapsed displayRows: [0]=L4, [1]=GroupHeader(G1), [2]=L1
        val collapsedRows = listOf<LayerDisplayRow>(
            LayerDisplayRow.LayerItem(l4, 0, false),
            LayerDisplayRow.GroupHeader(group.copy(isCollapsed = true), 2),
            LayerDisplayRow.LayerItem(l1, 3, false)
        )
        // Drag top L4 below collapsed group (slot 2 = before L1) -> keeps [L2, L3] together above L4
        assertEquals(
            listOf(l1.id, l4.id, l2.id, l3.id),
            computeReorderedBottomToTopIds(reversed, collapsedRows, l4.id, dropDisplaySlot = 2)
        )
        // Drag bottom L1 above collapsed group (slot 1 = before GroupHeader G1)
        assertEquals(
            listOf(l2.id, l3.id, l1.id, l4.id),
            computeReorderedBottomToTopIds(reversed, collapsedRows, l1.id, dropDisplaySlot = 1)
        )
        // Drag bottom L1 below collapsed group into its own spot (slot 2) -> unchanged
        assertEquals(
            listOf(l1.id, l2.id, l3.id, l4.id),
            computeReorderedBottomToTopIds(reversed, collapsedRows, l1.id, dropDisplaySlot = 2)
        )
        // Drag top L4 to very bottom (slot 3 = displayRows.size)
        assertEquals(
            listOf(l4.id, l1.id, l2.id, l3.id),
            computeReorderedBottomToTopIds(reversed, collapsedRows, l4.id, dropDisplaySlot = 3)
        )

        // Expanded displayRows: [0]=L4, [1]=GroupHeader(G1), [2]=L3, [3]=L2, [4]=L1
        val expandedRows = listOf<LayerDisplayRow>(
            LayerDisplayRow.LayerItem(l4, 0, false),
            LayerDisplayRow.GroupHeader(group.copy(isCollapsed = false), 2),
            LayerDisplayRow.LayerItem(l3, 1, true),
            LayerDisplayRow.LayerItem(l2, 2, true),
            LayerDisplayRow.LayerItem(l1, 3, false)
        )
        // Drag L3 below L2 inside expanded group (slot 4 = before L1)
        assertEquals(
            listOf(l1.id, l3.id, l2.id, l4.id),
            computeReorderedBottomToTopIds(reversed, expandedRows, l3.id, dropDisplaySlot = 4)
        )
    }
}
