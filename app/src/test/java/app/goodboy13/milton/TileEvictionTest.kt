package app.goodboy13.milton

import app.goodboy13.milton.core.gl.GlTexturePool
import app.goodboy13.milton.core.tile.RasterTile
import app.goodboy13.milton.core.tile.TileCoord
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TileEvictionTest {
    @get:Rule val temp = TemporaryFolder()
    private val tile = RasterTile(TileCoord(3, 7))

    @Before fun seedPool() {
        // JVM tests stub GL calls. Seed a nonzero pair so ownership is observable.
        GlTexturePool.clear()
        GlTexturePool.release(41, 42)
        tile.initGl()
        tile.hasContent = true
        assertEquals(41, tile.textureId)
    }

    @After fun clearPool() = GlTexturePool.clear()

    @Test fun evictAndRestoreReuseTheSameTexture() {
        val dir = temp.newFolder()
        repeat(3) {
            tile.evictToDisk(dir)
            assertTrue(tile.isOnDisk)
            assertEquals(1, GlTexturePool.pooledCount)
            assertEquals(0, GlTexturePool.activeFallbackCount)
            tile.restoreFromDisk(dir)
            assertTrue(tile.hasContent)
            assertEquals(41, tile.textureId)
            assertEquals(42, tile.fboId)
        }
    }

    @Test fun failedWriteLeavesTheOriginalTileResident() {
        tile.evictToDisk(temp.newFile())
        assertTrue(tile.isResident && tile.hasContent)
        assertEquals(41, tile.textureId)
        assertEquals(0, GlTexturePool.pooledCount)
    }

    @Test fun noCacheKeepsPaintedContentInMemory() {
        tile.evictToDisk(null)
        assertTrue(tile.isResident && tile.hasContent)
        assertEquals(41, tile.textureId)
    }
}
