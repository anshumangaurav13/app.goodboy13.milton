package app.goodboy13.milton

import app.goodboy13.milton.core.layer.LayerManager
import app.goodboy13.milton.core.memory.TileBudget
import app.goodboy13.milton.core.model.WorldRect
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TileBudgetTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun budgetsScaleWithDeviceMemoryAndRespectPressure() {
        assertEquals(96, TileBudget.slices(8L shl 30, true))
        assertEquals(128, TileBudget.slices(2L shl 30, false))
        assertEquals(256, TileBudget.slices(8L shl 30, false))
        assertEquals(384, TileBudget.slices(24L shl 30, false))
    }

    @Test fun multipleLayersShareOneEvictionLimitAndRetainVisibleTiles() {
        val manager = LayerManager(temp.newFolder(), maxResidentTilesPerLayer = 2)
        try {
            manager.addLayer()
            manager.addLayer()
            for (layer in manager.layers) {
                for (i in 0..2) {
                    val tile = layer.tileMap.getOrCreateTile(i, 0)
                    tile.initGl()
                    tile.hasContent = true
                }
            }
            manager.trimAllToBudget(WorldRect(0f, 0f, 300f, 300f))
            assertEquals(4, manager.layers.sumOf { it.tileMap.onDiskCount })
            assertEquals(5, manager.layers.sumOf { it.tileMap.residentCount })
            for (layer in manager.layers) {
                assertTrue(layer.tileMap.getExistingTile(0, 0)!!.isResident)
            }
        } finally {
            manager.releaseAll()
        }
    }
}
