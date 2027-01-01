package app.goodboy13.milton

import android.app.Activity
import android.opengl.EGL14.*
import android.opengl.GLES30.*
import android.os.Bundle
import android.util.Log
import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.gl.GlSceneRenderer
import app.goodboy13.milton.core.gl.GlTexturePool
import app.goodboy13.milton.core.history.UndoManager
import app.goodboy13.milton.core.layer.LayerManager
import app.goodboy13.milton.core.memory.NativeDabRingBuffer
import app.goodboy13.milton.core.memory.TileBudget
import app.goodboy13.milton.core.model.WorldRect
import app.goodboy13.milton.core.tile.TileCoord
import app.goodboy13.milton.core.tile.TileMap
import java.util.zip.CRC32
import kotlin.concurrent.thread
import kotlin.math.sin
import kotlinx.coroutines.runBlocking

/** Isolated device benchmark. Uses an offscreen GLES 3 surface and disposable tiles. */
class RenderBenchmark : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        thread(name = "MiltonBenchmark") {
            try {
                withGl { measure() }
                Log.i(TAG, "PASS")
            } catch (e: Throwable) {
                Log.e(TAG, "FAIL", e)
            } finally {
                runOnUiThread { finish() }
            }
        }
    }

    private fun withGl(block: () -> Unit) {
        val d = eglGetDisplay(EGL_DEFAULT_DISPLAY)
        check(eglInitialize(d, null, 0, null, 0))
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
        val config = intArrayOf(EGL_RENDERABLE_TYPE, 0x40, EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_NONE)
        check(eglChooseConfig(d, config, 0, configs, 0, 1, IntArray(1), 0))
        val ctx = eglCreateContext(d, configs[0], EGL_NO_CONTEXT, intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE), 0)
        val surface = eglCreatePbufferSurface(d, configs[0], intArrayOf(EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE), 0)
        try {
            check(eglMakeCurrent(d, surface, surface, ctx))
            block()
        } finally {
            eglMakeCurrent(d, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT)
            eglDestroySurface(d, surface)
            eglDestroyContext(d, ctx)
            eglTerminate(d)
        }
    }

    private fun measure() {
        val scene = GlSceneRenderer(TileBudget.forDevice(this))
        val tiles = TileMap(cacheDir.resolve("probe"))
        val undo = UndoManager()
        val start = System.nanoTime()
        scene.ensureGlInitialized()
        glFinish()
        Log.i(TAG, "initUs=${(System.nanoTime() - start) / 1000} slices=${GlTexturePool.pooledCount}")
        val tile = tiles.getOrCreateTile(0, 0)
        tile.initGl()
        fun pixels() = CRC32().apply { update(tile.readPixels()) }.value
        try {
            for (tip in BrushTip.entries) {
                val ring = NativeDabRingBuffer(2048)
                val paint = tip in listOf(BrushTip.FILBERT, BrushTip.BRISTLE, BrushTip.ROUND_BRISTLE, BrushTip.FLAT_BRUSH, BrushTip.PALETTE_KNIFE)
                scene.dabShader.setImpasto(if (paint) 0.45f else 0f)
                scene.dabShader.setWetness(if (tip == BrushTip.BRISTLE) 0.7f else 0f)
                scene.dabShader.setMultiply(if (tip == BrushTip.CHARCOAL) 0.3f else 0f)
                repeat(DABS) { i ->
                    val u = i.toFloat() / DABS
                    val pressure = 0.5f + 0.45f * sin(u * 11f)
                    ring.pushDab(54f + 400f * u, 256f + 100f * sin(u * 14f), 3f + pressure * 12f,
                        0.64f, 0x2866ad, 0.65f, tip.pack(if (paint) 2 else 1) or ((i * 3 % 3600) shl 16),
                        pressure, flow = 0.7f, arcLength = i.toFloat(), poolFactor = 0.12f, dirX = 0.8f, dirY = 0.6f)
                }
                val times = LongArray(13)
                for (i in times.indices) {
                    tile.clear()
                    glFinish()
                    val t = System.nanoTime()
                    scene.stampRingDabsIntoTiles(tiles, ring, 0L, DABS)
                    glFinish()
                    times[i] = (System.nanoTime() - t) / 1000
                    check(glGetError() == GL_NO_ERROR)
                }
                val samples = times.drop(2).sorted()
                val before = pixels()
                check(tile.readPixels().any { it != 0.toByte() })
                Log.i(TAG, "$tip crc=$before medianUs=${samples[5]} p90Us=${samples[9]}")
                var autosaved: ByteArray? = null
                undo.onTilesCommittedListener = { deltas ->
                    autosaved = deltas.single().forAutosaveCompressed
                }
                ring.pushDab(307f, 322f, 88f, 1f, 0, isEraser = true)
                scene.stampRingDabsIntoTiles(tiles, ring, DABS.toLong(), 1,
                    onTilesResolved = { undo.capturePreStrokeTiles(1L, it) })
                undo.commitStroke(1L, tiles)
                runBlocking { undo.awaitPendingCommits() }
                val erased = pixels()
                check(before != erased)
                check(UndoManager.decompress(checkNotNull(autosaved)).contentEquals(tile.readPixels()))
                val bytes = undo.readbackBytes
                ring.pushDab(144f, 105f, 12f, 0.9f, 0x981a71, brushMode = tip.pack(if (paint) 2 else 1))
                scene.stampRingDabsIntoTiles(tiles, ring, DABS + 1L, 1,
                    onTilesResolved = { undo.capturePreStrokeTiles(1L, it) })
                undo.commitStroke(1L, tiles)
                runBlocking { undo.awaitPendingCommits() }
                check(UndoManager.decompress(checkNotNull(autosaved)).contentEquals(tile.readPixels()))
                val transferred = undo.readbackBytes - bytes
                if (tip == BrushTip.ROUND) Log.i(TAG, "smallEditBytes=$transferred")
                check(transferred in 1..4096) { "Small edit transferred $transferred bytes" }
                check(undo.undo(tiles))
                check(pixels() == erased)
                undo.undo(tiles)
                check(pixels() == before) { "Undo failed on $tip" }
                undo.redo(tiles)
                check(pixels() == erased) { "Redo failed on $tip" }
                tile.evictToDisk(tiles.cacheDir)
                check(tile.isOnDisk)
                tile.restoreFromDisk(tiles.cacheDir)
                check(pixels() == erased)
            }
            verifyLayerThumbnails(scene)
        } finally {
            undo.release()
            tiles.releaseAll()
            scene.releaseGl()
            GlTexturePool.clear()
        }
    }

    private companion object {
        const val TAG = "MiltonBench"
        const val DABS = 1280
    }
}

/** Check actual preview pixels on GLES, including the sample from the clipping base. */
internal fun verifyLayerThumbnails(scene: GlSceneRenderer) {
    val layers = LayerManager()
    try {
        val base = layers.activeLayer
        val ink = checkNotNull(layers.addLayer("Ink"))
        val size = TileCoord.TILE_SIZE
        val bounds = WorldRect(0f, 0f, size.toFloat(), size.toFloat())
        val pixels = ByteArray(size * size * 4) { 0xff.toByte() }
        base.tileMap.getOrCreateTile(0, 0).writePixels(pixels)
        for (i in pixels.indices step 4) {
            pixels[i + 1] = 0x80.toByte()
            pixels[i + 2] = 0x20
        }
        ink.tileMap.getOrCreateTile(0, 0).writePixels(pixels)
        val preview = checkNotNull(scene.captureThumbnail(ink, bounds, 0, 1, 1))
        check(preview.getPixel(preview.width / 2, preview.height / 2) == 0xffff8020.toInt())
        val clipped = checkNotNull(scene.captureThumbnail(ink, bounds, 0, 1, 1, base, 0.5f))
        check((clipped.getPixel(clipped.width / 2, clipped.height / 2) ushr 24) in 127..128)
        check(glGetError() == GL_NO_ERROR)
    } finally {
        layers.releaseAll()
    }
}
