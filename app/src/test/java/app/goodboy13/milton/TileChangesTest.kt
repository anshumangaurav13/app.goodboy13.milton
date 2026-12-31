package app.goodboy13.milton

import app.goodboy13.milton.core.history.TileSnapshots
import app.goodboy13.milton.core.tile.RasterTile
import app.goodboy13.milton.core.tile.TileChanges
import app.goodboy13.milton.core.tile.TileCoord
import org.junit.Assert.*
import org.junit.Test

class TileChangesTest {
    @Test fun accumulatesPaddedDabsAcrossPacketsInGlCoordinates() {
        val damage = TileChanges()
        damage.reset()
        damage.includeDab(32f, 100f, 5f)
        damage.includeDab(64f, 90f, 3f)
        assertEquals(24, damage.left)
        assertEquals(404, damage.bottom)
        assertEquals(46, damage.width)
        assertEquals(24, damage.height)
        damage.includeDab(-2f, 512f, 4f)
        assertEquals(0, damage.left)
        assertEquals(0, damage.bottom)
    }

    @Test fun invalidatingAnImageForcesAFullReadAndDoesNotRetainOtherLayers() {
        val cache = TileSnapshots(capacity = 1)
        val a = RasterTile(TileCoord(0, 0))
        val b = RasterTile(a.coord)
        val data = cache.after(a, null)
        assertSame(data, cache.before(a))
        cache.after(a, data)
        a.changes.invalidate()
        val read = cache.bytesRead
        cache.before(a)
        assertEquals(1048576L, cache.bytesRead - read)
        cache.after(a, null)
        cache.after(b, null)
        val before = cache.bytesRead
        cache.before(a)
        assertEquals(1048576L, cache.bytesRead - before)
    }
}
