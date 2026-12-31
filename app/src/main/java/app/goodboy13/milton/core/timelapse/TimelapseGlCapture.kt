package app.goodboy13.milton.core.timelapse

import android.graphics.Color
import android.opengl.GLES30
import android.opengl.Matrix
import android.util.Log
import app.goodboy13.milton.core.gl.ClipGroupTargets
import app.goodboy13.milton.core.gl.ClipMaskBlitShader
import app.goodboy13.milton.core.gl.GlTexturePool
import app.goodboy13.milton.core.gl.GlSceneRenderer
import app.goodboy13.milton.core.gl.PatchBlitShader
import app.goodboy13.milton.core.gl.TileArrayBlitShader
import app.goodboy13.milton.core.gl.TileBlitShader
import app.goodboy13.milton.core.layer.Layer
import app.goodboy13.milton.core.layer.LayerCompositing
import app.goodboy13.milton.core.layer.LayerGroup
import app.goodboy13.milton.core.native.MiltonNative
import app.goodboy13.milton.core.selection.SelectionState
import app.goodboy13.milton.core.tile.RasterTile
import app.goodboy13.milton.core.tile.TileCoord
import app.goodboy13.milton.core.viewport.Viewport
import java.nio.ByteBuffer
import kotlin.math.floor

/**
 * Callback delivering captured top-down RGBA bytes for background hash/JPEG encoding.
 */
data class CapturedFramePixels(
    val width: Int,
    val height: Int,
    val rgbaBytes: ByteArray,
    val surfaceWidth: Int,
    val surfaceHeight: Int
)

/**
 * GLES 3.0 offscreen sub-rectangle capture helper with 2-slot PBO ping-pong readback.
 * Renders directly in upright screen coordinates (immune to display surface pre-rotation)
 * without touching UI overlays or stalling the stylus front-buffer hot loop.
 */
class TimelapseGlCapture {

    companion object {
        private const val TAG = "TimelapseGlCapture"
        private const val PBO_COUNT = 2
        private const val MAX_POOLED_BUFFERS = 3
    }

    private val bufferPoolLock = Any()
    private val pixelBufferPool = ArrayDeque<ByteArray>()
    @Volatile
    private var pooledByteSize: Int = 0

    private fun obtainBuffer(byteSize: Int): ByteArray {
        synchronized(bufferPoolLock) {
            while (pixelBufferPool.isNotEmpty()) {
                val candidate = pixelBufferPool.removeFirst()
                if (candidate.size == byteSize) {
                    return candidate
                }
            }
        }
        return ByteArray(byteSize)
    }

    /**
     * Returns a finished pixel buffer to the bounded pool to avoid per-stroke GC allocations.
     */
    fun recycleBuffer(buffer: ByteArray) {
        synchronized(bufferPoolLock) {
            if (buffer.size != pooledByteSize || pixelBufferPool.size >= MAX_POOLED_BUFFERS) {
                return
            }
            pixelBufferPool.addLast(buffer)
        }
    }

    private fun clearBufferPool(newByteSize: Int) {
        synchronized(bufferPoolLock) {
            pooledByteSize = newByteSize
            pixelBufferPool.clear()
        }
    }

    private var fboId: Int = 0
    private var texId: Int = 0
    private var allocW: Int = 0
    private var allocH: Int = 0

    private val pboIds = IntArray(PBO_COUNT)
    private val pboPending = BooleanArray(PBO_COUNT)
    private val pboMetaW = IntArray(PBO_COUNT)
    private val pboMetaH = IntArray(PBO_COUNT)
    private val pboMetaSurfW = IntArray(PBO_COUNT)
    private val pboMetaSurfH = IntArray(PBO_COUNT)
    private var writeSlot: Int = 0

    private val identityMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val baseMvp = FloatArray(16)
    private val cropMatrix = FloatArray(16)
    private val subMvp = FloatArray(16)

    private val reusableVisibleTiles = mutableListOf<RasterTile>()
    private val reusableBatchTiles = mutableListOf<RasterTile>()
    private val reusableFallbackTiles = mutableListOf<RasterTile>()
    private val clipGroupTargets = ClipGroupTargets()

    val hasPendingPbo: Boolean
        get() = pboPending[0] || pboPending[1]

    private fun ensureTargets(width: Int, height: Int): Boolean {
        if (fboId != 0 && texId != 0 && allocW == width && allocH == height) {
            return true
        }
        // Flush nothing here; caller is responsible for draining pending PBOs before resizing.
        releaseTargetsOnly()

        val fbos = IntArray(1)
        GLES30.glGenFramebuffers(1, fbos, 0)
        fboId = fbos[0]

        val texs = IntArray(1)
        GLES30.glGenTextures(1, texs, 0)
        texId = texs[0]

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
            width, height, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, texId, 0
        )

        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            Log.e(TAG, "Timelapse capture FBO incomplete: status=$status")
            releaseTargetsOnly()
            return false
        }

        val byteSize = width * height * 4
        clearBufferPool(byteSize)
        GLES30.glGenBuffers(PBO_COUNT, pboIds, 0)
        for (i in 0 until PBO_COUNT) {
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pboIds[i])
            GLES30.glBufferData(GLES30.GL_PIXEL_PACK_BUFFER, byteSize, null, GLES30.GL_STREAM_READ)
            pboPending[i] = false
        }
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)

        allocW = width
        allocH = height
        writeSlot = 0
        return true
    }

    /**
     * Harvests the oldest pending PBO slot (non-blocking if only used on ping-pong, or blocking when flushing).
     */
    fun drainOldestPending(onFrameReady: (CapturedFramePixels) -> Unit): Boolean {
        val readSlot = if (pboPending[writeSlot]) writeSlot else (writeSlot + 1) % PBO_COUNT
        if (!pboPending[readSlot]) return false
        return mapAndEmitSlot(readSlot, onFrameReady)
    }

    /**
     * Synchronously drains all pending PBO slots (used before Pause / Stop / Export / onPause).
     */
    fun flushAllPending(onFrameReady: (CapturedFramePixels) -> Unit) {
        val first = (writeSlot + 1) % PBO_COUNT
        if (pboPending[first]) mapAndEmitSlot(first, onFrameReady)
        if (pboPending[writeSlot]) mapAndEmitSlot(writeSlot, onFrameReady)
    }

    private fun mapAndEmitSlot(slot: Int, onFrameReady: (CapturedFramePixels) -> Unit): Boolean {
        val pbo = pboIds[slot]
        val w = pboMetaW[slot]
        val h = pboMetaH[slot]
        val byteSize = w * h * 4
        if (pbo == 0 || byteSize <= 0) {
            pboPending[slot] = false
            return false
        }

        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pbo)
        val mapped = GLES30.glMapBufferRange(
            GLES30.GL_PIXEL_PACK_BUFFER,
            0,
            byteSize,
            GLES30.GL_MAP_READ_BIT
        ) as? ByteBuffer

        var emitted = false
        if (mapped != null) {
            val copy = obtainBuffer(byteSize)
            mapped.position(0)
            mapped.get(copy, 0, byteSize)
            GLES30.glUnmapBuffer(GLES30.GL_PIXEL_PACK_BUFFER)
            onFrameReady(
                CapturedFramePixels(
                    width = w,
                    height = h,
                    rgbaBytes = copy,
                    surfaceWidth = pboMetaSurfW[slot],
                    surfaceHeight = pboMetaSurfH[slot]
                )
            )
            emitted = true
        } else {
            Log.w(TAG, "Failed to map timelapse PBO slot=$slot")
        }
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
        pboPending[slot] = false
        return emitted
    }

    /**
     * Renders [captureRect] in upright screen coordinates into the capture FBO and issues an
     * asynchronous PBO readback. Must be called strictly on the GL render thread.
     */
    fun captureSubRect(
        captureRect: CaptureRectPx,
        layers: List<Layer>,
        viewport: Viewport,
        backgroundColorRgb: Int,
        selectionState: SelectionState?,
        tileBlitShader: TileBlitShader,
        tileArrayBlitShader: TileArrayBlitShader,
        patchBlitShader: PatchBlitShader,
        restoreFboId: Int,
        restoreWidth: Int,
        restoreHeight: Int,
        onFrameReady: (CapturedFramePixels) -> Unit,
        groups: Map<Long, LayerGroup> = emptyMap(),
        clipMaskBlitShader: ClipMaskBlitShader? = null
    ) {
        val screenW = viewport.screenWidth.toFloat()
        val screenH = viewport.screenHeight.toFloat()
        if (screenW <= 1f || screenH <= 1f || viewport.nativePtr == 0L) return

        val clamped = captureRect.clampedTo(viewport.screenWidth, viewport.screenHeight)
        val w = clamped.width
        val h = clamped.height

        // If dimensions changed, flush existing PBOs first so no frame is dropped.
        if ((allocW != w || allocH != h) && hasPendingPbo) {
            flushAllPending(onFrameReady)
        }
        if (!ensureTargets(w, h)) return

        // If the slot we are about to write is still pending, harvest it before reusing.
        if (pboPending[writeSlot]) {
            mapAndEmitSlot(writeSlot, onFrameReady)
        }

        val prevViewport = IntArray(4)
        GLES30.glGetIntegerv(GLES30.GL_VIEWPORT, prevViewport, 0)

        try {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
            GLES30.glViewport(0, 0, w, h)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)

            val r = Color.red(backgroundColorRgb) / 255.0f
            val g = Color.green(backgroundColorRgb) / 255.0f
            val b = Color.blue(backgroundColorRgb) / 255.0f
            GLES30.glClearColor(r, g, b, 1.0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

            // Compute base upright screen MVP (same convention as GlSceneRenderer.renderOffscreen: row 0 = top)
            MiltonNative.viewportComputeFinalMvp(
                viewport.nativePtr,
                screenW,
                screenH,
                identityMatrix,
                baseMvp
            )

            // Map screen-space sub-rect NDC interval onto full [-1, +1] capture FBO NDC.
            val ndcLeft = (2f * clamped.left / screenW) - 1f
            val ndcRight = (2f * clamped.right / screenW) - 1f
            val ndcTop = (2f * clamped.top / screenH) - 1f
            val ndcBottom = (2f * clamped.bottom / screenH) - 1f
            Matrix.orthoM(cropMatrix, 0, ndcLeft, ndcRight, ndcTop, ndcBottom, -1f, 1f)
            Matrix.multiplyMM(subMvp, 0, cropMatrix, 0, baseMvp, 0)

            val visibleBounds = viewport.getVisibleWorldBounds()
            val useMinFilter = viewport.zoom < GlSceneRenderer.MIN_FILTER_ZOOM_THRESHOLD
            val textureArrayId = GlTexturePool.textureArrayId
            val useArrayBlit = GlTexturePool.usesTextureArray && tileArrayBlitShader.isReady && textureArrayId != 0

            if (clipMaskBlitShader != null && LayerCompositing.needsCompositeGroupPass(layers, groups)) {
                val runs = LayerCompositing.buildRenderRuns(layers.map { it.isClippingMask })
                if (runs.any { it.clippedIndices.isNotEmpty() }) clipGroupTargets.ensure(w, h)
                fun drawOne(targetLayer: Layer, alpha: Float) {
                    val visTiles = targetLayer.tileMap.getVisibleTiles(visibleBounds, reusableVisibleTiles, maxRestores = 0)
                    reusableBatchTiles.clear(); reusableFallbackTiles.clear()
                    val liquifying = selectionState is SelectionState.ActiveLiquify && selectionState.session.targetLayerIds.contains(targetLayer.id)
                    val lMinTx = if (liquifying) floor((selectionState as SelectionState.ActiveLiquify).session.srcBounds.left / TileCoord.TILE_SIZE).toInt() else Int.MAX_VALUE
                    val lMaxTx = if (liquifying) floor(((selectionState as SelectionState.ActiveLiquify).session.srcBounds.right - 1f) / TileCoord.TILE_SIZE).toInt() else Int.MIN_VALUE
                    val lMinTy = if (liquifying) floor((selectionState as SelectionState.ActiveLiquify).session.srcBounds.top / TileCoord.TILE_SIZE).toInt() else Int.MAX_VALUE
                    val lMaxTy = if (liquifying) floor(((selectionState as SelectionState.ActiveLiquify).session.srcBounds.bottom - 1f) / TileCoord.TILE_SIZE).toInt() else Int.MIN_VALUE
                    for (t in visTiles) {
                        if (!t.isInitialized || !t.hasContent) continue
                        if (liquifying && t.coord.tx in lMinTx..lMaxTx && t.coord.ty in lMinTy..lMaxTy) continue
                        if (useArrayBlit && t.sliceIndex >= 0) reusableBatchTiles.add(t) else reusableFallbackTiles.add(t)
                    }
                    if (useArrayBlit && reusableBatchTiles.isNotEmpty()) {
                        tileArrayBlitShader.begin(subMvp, true, textureArrayId, false, useMinFilter)
                        tileArrayBlitShader.renderTilesBatch(reusableBatchTiles, alpha, TileCoord.TILE_SIZE.toFloat())
                        tileArrayBlitShader.end()
                    }
                    if (reusableFallbackTiles.isNotEmpty()) {
                        tileBlitShader.begin(subMvp, true, backgroundColorRgb = 0, showBorders = false, useMinFilter = useMinFilter)
                        tileBlitShader.setOpacity(alpha)
                        for (t in reusableFallbackTiles) tileBlitShader.renderTile(t.coord.worldLeft, t.coord.worldTop, t.textureId)
                        tileBlitShader.end()
                    }
                    if (selectionState is SelectionState.ActiveTransform && selectionState.session.targetLayerIds.contains(targetLayer.id)) {
                        selectionState.session.layerPatches[targetLayer.id]?.takeIf { it.glTextureId != 0 }?.let {
                            patchBlitShader.renderTransformPatch(selectionState.session, it, alpha, subMvp)
                        }
                    } else if (selectionState is SelectionState.ActiveLiquify && selectionState.session.targetLayerIds.contains(targetLayer.id)) {
                        selectionState.session.layerPatches[targetLayer.id]?.takeIf { it.glTextureId != 0 }?.let {
                            patchBlitShader.renderLiquifyMesh(selectionState.session, it, alpha, subMvp)
                        }
                    }
                }
                for (run in runs) {
                    val baseLayer = layers[run.baseIndex]
                    val baseAlpha = LayerCompositing.effectiveOpacity(baseLayer, groups)
                    if (baseAlpha <= 0.001f) continue
                    if (run.clippedIndices.isEmpty()) {
                        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
                        GLES30.glViewport(0, 0, w, h)
                        drawOne(baseLayer, baseAlpha)
                    } else {
                        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, clipGroupTargets.groupFboId)
                        GLES30.glViewport(0, 0, w, h)
                        GLES30.glClearColor(0f, 0f, 0f, 0f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                        drawOne(baseLayer, baseAlpha)
                        for (cIdx in run.clippedIndices) {
                            val cl = layers[cIdx]
                            val cAlpha = LayerCompositing.effectiveOpacity(cl, groups)
                            if (cAlpha <= 0.001f) continue
                            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, clipGroupTargets.layerFboId)
                            GLES30.glViewport(0, 0, w, h)
                            GLES30.glClearColor(0f, 0f, 0f, 0f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                            drawOne(cl, cAlpha)
                            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, clipGroupTargets.groupFboId)
                            GLES30.glViewport(0, 0, w, h)
                            clipMaskBlitShader.blit(clipGroupTargets.layerTexId, ClipMaskBlitShader.BlendMode.SRC_ATOP, 1.0f)
                        }
                        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
                        GLES30.glViewport(0, 0, w, h)
                        clipMaskBlitShader.blit(clipGroupTargets.groupTexId, ClipMaskBlitShader.BlendMode.OVER, 1.0f)
                    }
                }
            } else if (useArrayBlit) {
                tileArrayBlitShader.begin(subMvp, true, textureArrayId, false, useMinFilter)
                for (layer in layers) {
                    if (!layer.isVisible || layer.opacity <= 0.001f) continue

                    val visibleTiles = layer.tileMap.getVisibleTiles(visibleBounds, reusableVisibleTiles, maxRestores = 0)
                    reusableBatchTiles.clear()
                    reusableFallbackTiles.clear()

                    val isLayerLiquifying = selectionState is SelectionState.ActiveLiquify &&
                        selectionState.session.targetLayerIds.contains(layer.id)
                    val liquifyMinTx = if (isLayerLiquifying) floor((selectionState as SelectionState.ActiveLiquify).session.srcBounds.left / TileCoord.TILE_SIZE).toInt() else Int.MAX_VALUE
                    val liquifyMaxTx = if (isLayerLiquifying) floor(((selectionState as SelectionState.ActiveLiquify).session.srcBounds.right - 1f) / TileCoord.TILE_SIZE).toInt() else Int.MIN_VALUE
                    val liquifyMinTy = if (isLayerLiquifying) floor((selectionState as SelectionState.ActiveLiquify).session.srcBounds.top / TileCoord.TILE_SIZE).toInt() else Int.MAX_VALUE
                    val liquifyMaxTy = if (isLayerLiquifying) floor(((selectionState as SelectionState.ActiveLiquify).session.srcBounds.bottom - 1f) / TileCoord.TILE_SIZE).toInt() else Int.MIN_VALUE

                    for (tile in visibleTiles) {
                        if (!tile.isInitialized || !tile.hasContent) continue
                        if (isLayerLiquifying &&
                            tile.coord.tx in liquifyMinTx..liquifyMaxTx &&
                            tile.coord.ty in liquifyMinTy..liquifyMaxTy
                        ) {
                            continue
                        }
                        if (tile.sliceIndex >= 0) reusableBatchTiles.add(tile) else reusableFallbackTiles.add(tile)
                    }

                    if (reusableBatchTiles.isNotEmpty()) {
                        tileArrayBlitShader.renderTilesBatch(reusableBatchTiles, layer.opacity, TileCoord.TILE_SIZE.toFloat())
                    }
                    if (reusableFallbackTiles.isNotEmpty()) {
                        tileArrayBlitShader.end()
                        tileBlitShader.begin(subMvp, true, backgroundColorRgb = 0, showBorders = false, useMinFilter = useMinFilter)
                        tileBlitShader.setOpacity(layer.opacity)
                        for (tile in reusableFallbackTiles) {
                            tileBlitShader.renderTile(tile.coord.worldLeft, tile.coord.worldTop, tile.textureId)
                        }
                        tileBlitShader.end()
                        tileArrayBlitShader.begin(subMvp, true, textureArrayId, false, useMinFilter)
                    }

                    if (selectionState is SelectionState.ActiveTransform &&
                        selectionState.session.targetLayerIds.contains(layer.id)
                    ) {
                        val patch = selectionState.session.layerPatches[layer.id]
                        if (patch != null && patch.glTextureId != 0) {
                            tileArrayBlitShader.end()
                            patchBlitShader.renderTransformPatch(selectionState.session, patch, layer.opacity, subMvp)
                            tileArrayBlitShader.begin(subMvp, true, textureArrayId, false, useMinFilter)
                        }
                    } else if (selectionState is SelectionState.ActiveLiquify &&
                        selectionState.session.targetLayerIds.contains(layer.id)
                    ) {
                        val patch = selectionState.session.layerPatches[layer.id]
                        if (patch != null && patch.glTextureId != 0) {
                            tileArrayBlitShader.end()
                            patchBlitShader.renderLiquifyMesh(selectionState.session, patch, layer.opacity, subMvp)
                            tileArrayBlitShader.begin(subMvp, true, textureArrayId, false, useMinFilter)
                        }
                    }
                }
                tileArrayBlitShader.end()
            } else {
                tileBlitShader.begin(subMvp, true, backgroundColorRgb = backgroundColorRgb, showBorders = false, useMinFilter = useMinFilter)
                for (layer in layers) {
                    if (!layer.isVisible || layer.opacity <= 0.001f) continue
                    val visibleTiles = layer.tileMap.getVisibleTiles(visibleBounds, reusableVisibleTiles, maxRestores = 0)
                    tileBlitShader.setOpacity(layer.opacity)
                    for (tile in visibleTiles) {
                        if (tile.isInitialized && tile.hasContent) {
                            tileBlitShader.renderTile(tile.coord.worldLeft, tile.coord.worldTop, tile.textureId)
                        }
                    }
                }
                tileBlitShader.end()
            }

            // Issue async GLES 3.0 PBO readback (returns immediately; harvested on next frame or flush).
            val slot = writeSlot
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pboIds[slot])
            GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 4)
            GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, 0)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)

            pboPending[slot] = true
            pboMetaW[slot] = w
            pboMetaH[slot] = h
            pboMetaSurfW[slot] = viewport.screenWidth
            pboMetaSurfH[slot] = viewport.screenHeight
            writeSlot = (slot + 1) % PBO_COUNT
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, restoreFboId)
            if (restoreWidth > 0 && restoreHeight > 0) {
                GLES30.glViewport(0, 0, restoreWidth, restoreHeight)
            } else {
                GLES30.glViewport(prevViewport[0], prevViewport[1], prevViewport[2], prevViewport[3])
            }
        }
    }

    private fun releaseTargetsOnly() {
        if (fboId != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
            fboId = 0
        }
        if (texId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(texId), 0)
            texId = 0
        }
        if (pboIds[0] != 0 || pboIds[1] != 0) {
            GLES30.glDeleteBuffers(PBO_COUNT, pboIds, 0)
            pboIds[0] = 0
            pboIds[1] = 0
        }
        pboPending[0] = false
        pboPending[1] = false
        allocW = 0
        allocH = 0
        clearBufferPool(0)
    }

    fun releaseGl() {
        releaseTargetsOnly()
        clipGroupTargets.release()
    }
}
