package app.goodboy13.milton.core.history

import android.opengl.GLES30
import app.goodboy13.milton.core.constants.CanvasConstants
import app.goodboy13.milton.core.memory.DirectBufferPool
import app.goodboy13.milton.core.tile.RasterTile
import app.goodboy13.milton.core.tile.TileChanges
import app.goodboy13.milton.core.tile.TileCoord

/**
 * Retain at most eight existing after-images. Keys are unique per tile and do not
 * reference the document. The compressor and autosave only read published arrays.
 */
internal class TileSnapshots(private val capacity: Int = 8) {
    private val recent = LinkedHashMap<TileChanges, ByteArray>()
    var bytesRead = 0L
        private set

    fun before(tile: RasterTile): ByteArray {
        val damage = tile.changes
        val previous = recent.remove(damage)
        if (previous != null && damage.isClean) return previous
        return readFull(tile).also { damage.reset() }
    }

    fun after(tile: RasterTile, before: ByteArray?): ByteArray {
        val damage = tile.changes
        val image = if (before != null && before.size == CanvasConstants.TILE_BYTE_SIZE &&
            !damage.isClean && damage.width * damage.height < TileCoord.TILE_SIZE * TileCoord.TILE_SIZE / 2
        ) {
            readPatch(tile, before, damage)
        } else {
            readFull(tile)
        }
        damage.reset()
        recent[damage] = image
        if (recent.size > capacity) recent.remove(recent.keys.first())
        return image
    }

    private fun readPatch(tile: RasterTile, before: ByteArray, damage: TileChanges): ByteArray =
        DirectBufferPool.useBuffer { buffer ->
            tile.bindFboDirect()
            GLES30.glReadPixels(damage.left, damage.bottom, damage.width, damage.height,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buffer)
            if (GLES30.glGetError() != GLES30.GL_NO_ERROR) return readFull(tile)
            val pixels = before.copyOf()
            buffer.rewind()
            val stride = TileCoord.TILE_SIZE * 4
            val rowBytes = damage.width * 4
            var offset = damage.bottom * stride + damage.left * 4
            repeat(damage.height) {
                buffer.get(pixels, offset, rowBytes)
                offset += stride
            }
            bytesRead += rowBytes * damage.height
            pixels
        }

    private fun readFull(tile: RasterTile): ByteArray = DirectBufferPool.useBuffer { buffer ->
        tile.readPixelsDirect(buffer)
        val pixels = ByteArray(CanvasConstants.TILE_BYTE_SIZE)
        buffer.get(pixels)
        bytesRead += pixels.size
        pixels
    }

    fun clear() = recent.clear()
}
