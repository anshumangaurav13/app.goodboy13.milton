package app.goodboy13.milton.core.gl

import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES30
import android.opengl.Matrix
import android.util.Log
import androidx.graphics.lowlatency.BufferInfo
import app.goodboy13.milton.core.brush.BrushDab
import app.goodboy13.milton.core.memory.NativeDabRingBuffer
import app.goodboy13.milton.core.layer.Layer
import app.goodboy13.milton.core.layer.LayerCompositing
import app.goodboy13.milton.core.model.WorldRect
import app.goodboy13.milton.core.native.MiltonNative
import app.goodboy13.milton.core.tile.RasterTile
import app.goodboy13.milton.core.tile.TileCoord
import app.goodboy13.milton.core.tile.TileMap
import app.goodboy13.milton.core.viewport.Viewport
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Pure low-level OpenGL ES 3.0 graphics pipeline.
 * Encapsulates shaders, framebuffers, matrix transformations, tile compositing,
 * low-latency front-buffering, and offscreen exports.
 * Contains ZERO domain logic (undo history, layer editing, project files).
 */
class GlSceneRenderer(private val tileBudget: Int = GlTexturePool.DEFAULT_MAX_POOL_SIZE) {

    companion object {
        private const val TAG = "GlSceneRenderer"
        const val MIN_FILTER_ZOOM_THRESHOLD = 0.85f

        /**
         * Matches live front-buffer edge AA width to committed world-space tiles displayed at [zoom].
         */
        fun computeLiveAaScale(zoom: Float): Float = maxOf(1.0f, zoom)

        /**
         * Ensures dab vertex quads extend past the screen-space AA ramp when zoomed out.
         */
        fun computeLiveQuadPadWorld(zoom: Float): Float =
            (2.5f / zoom.coerceAtLeast(0.05f)).coerceIn(2.0f, 32.0f)
    }

    val dabShader = DabShader()
    val tileBlitShader = TileBlitShader()
    val tileArrayBlitShader = TileArrayBlitShader()
    val thumbnailRenderer = LayerThumbnailRenderer()
    internal val smudgeRenderer = SmudgeRenderer()
    val strokeCompositeShader = StrokeCompositeShader()
    val liveWetCompositeShader = LiveWetCompositeShader()
    val patchBlitShader = PatchBlitShader()
    val clipMaskBlitShader = ClipMaskBlitShader()
    private val clipGroupTargets = ClipGroupTargets()
    val timelapseCapture = app.goodboy13.milton.core.timelapse.TimelapseGlCapture()

    private var scratchFboId: Int = 0
    private var scratchTextureId: Int = 0
    private var scratchBaseTexId: Int = 0
    private var scratchStateTexId: Int = 0

    // Offscreen screen-space buffers for zero-latency, ring-free live wet & multiply ink preview
    private var liveSurfaceW: Int = 0
    private var liveSurfaceH: Int = 0
    private var liveStrokeFboId: Int = 0
    private var liveStrokeTexId: Int = 0
    private var liveBaseTexId: Int = 0
    private var liveStateTexId: Int = 0
    private var predStrokeFboId: Int = 0
    private var predStrokeTexId: Int = 0
    private var preBelowFboId: Int = 0
    private var preBelowTexId: Int = 0
    private var preActiveFboId: Int = 0
    private var preActiveTexId: Int = 0
    private var preAboveFboId: Int = 0
    private var preAboveTexId: Int = 0
    private var preClipMaskFboId: Int = 0
    private var preClipMaskTexId: Int = 0
    private var preClipAboveFboId: Int = 0
    private var preClipAboveTexId: Int = 0
    private var liveClipMode: Int = LiveWetCompositeShader.CLIP_MODE_NONE
    private var liveHasClipAbove: Boolean = false
    private var activeLiveStrokeId: Long = Long.MIN_VALUE
    private var liveHasAboveLayers: Boolean = false
    private var activeLiveUsesHeight: Boolean = false
    private var hasPrevPredBounds: Boolean = false
    private val prevPredBounds = floatArrayOf(0f, 0f, -1f, -1f)
    private val dirtyUnionBounds = FloatArray(4)
    private val newPredBounds = FloatArray(4)
    private val clearPredBounds = FloatArray(4)
    private val tmpWorldVec = FloatArray(4)
    private val tmpClipVec = FloatArray(4)
    private val drawBuffers1 = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0)
    private val drawBuffers2 = intArrayOf(
        GLES30.GL_COLOR_ATTACHMENT0,
        GLES30.GL_COLOR_ATTACHMENT1
    )
    private val drawBuffers3 = intArrayOf(
        GLES30.GL_COLOR_ATTACHMENT0,
        GLES30.GL_COLOR_ATTACHMENT1,
        GLES30.GL_COLOR_ATTACHMENT2
    )

    private val pickPixelBuf = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())

    private val tileOrthoMatrix = FloatArray(16)
    private val finalMvpMatrix = FloatArray(16)
    private val identityMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    // Reusable buffers on GL render thread to eliminate frame-rate GC allocations
    private val reusableVisibleTiles = mutableListOf<RasterTile>()
    var lastDrawCalls: Int = 0
        private set
    private val reusableBatchTiles = ArrayList<RasterTile>()
    private val reusableFallbackTiles = ArrayList<RasterTile>()
    private val reusableAffectedTiles = mutableListOf<RasterTile>()
    private val packetDirectBuffer = ByteBuffer.allocateDirect(2048 * 20).order(ByteOrder.nativeOrder())
    private var nativeBucketHeaders = IntArray(256 * 6)
    private var nativeDabIndices = IntArray(16384)
    private val compatRingBuffer = NativeDabRingBuffer(capacity = 8192)

    var isGlInitialized = false
        private set

    init {
        // Tile FBO orthographic projection: [0..512, 0..512] -> NDC with top-left origin (Y down)
        Matrix.orthoM(
            tileOrthoMatrix, 0,
            0f, TileCoord.TILE_SIZE.toFloat(),
            TileCoord.TILE_SIZE.toFloat(), 0f,
            -1f, 1f
        )
    }

    fun ensureGlInitialized() {
        if (!isGlInitialized) {
            GlTexturePool.ensureGlInitialized(tileBudget)
            dabShader.initGl()
            tileBlitShader.initGl()
            tileArrayBlitShader.initGl()
            thumbnailRenderer.initGl()
            strokeCompositeShader.initGl()
            liveWetCompositeShader.initGl()
            patchBlitShader.initGl()
            clipMaskBlitShader.initGl()
            initScratchTileGl()
            isGlInitialized = true
            Log.d(TAG, "OpenGL ES shaders, FBOs, and VAOs initialized successfully")
        }
    }

    private var supportsRgba16f: Boolean = false

    private fun initScratchTileGl() {
        val textures = IntArray(3)
        GLES30.glGenTextures(3, textures, 0)
        scratchTextureId = textures[0]
        scratchBaseTexId = textures[1]
        scratchStateTexId = textures[2]

        val fbos = IntArray(1)
        GLES30.glGenFramebuffers(1, fbos, 0)
        scratchFboId = fbos[0]

        // Prefer RGBA16F for band-free low-flow Paint accumulation; fall back cleanly to RGBA8.
        configureStrokeColorTexture(scratchTextureId, TileCoord.TILE_SIZE, TileCoord.TILE_SIZE, useHalfFloat = true)
        configureRgba8Texture(scratchBaseTexId, TileCoord.TILE_SIZE, TileCoord.TILE_SIZE, linear = true)
        configureRgba8Texture(scratchStateTexId, TileCoord.TILE_SIZE, TileCoord.TILE_SIZE, linear = false)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, scratchFboId)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, scratchTextureId, 0)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT1, GLES30.GL_TEXTURE_2D, scratchBaseTexId, 0)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT2, GLES30.GL_TEXTURE_2D, scratchStateTexId, 0)
        val halfFloatStatus = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        if (halfFloatStatus == GLES30.GL_FRAMEBUFFER_COMPLETE) {
            supportsRgba16f = true
            Log.i(TAG, "Stroke accumulation FBOs using RGBA16F")
        } else {
            supportsRgba16f = false
            configureRgba8Texture(scratchTextureId, TileCoord.TILE_SIZE, TileCoord.TILE_SIZE, linear = true)
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, scratchTextureId, 0)
            val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
            if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
                Log.e(TAG, "Scratch FBO is incomplete: status=$status")
            } else {
                Log.i(TAG, "RGBA16F unavailable (status=$halfFloatStatus); stroke FBOs using RGBA8")
            }
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun configureStrokeColorTexture(texId: Int, width: Int, height: Int, useHalfFloat: Boolean) {
        if (!useHalfFloat) {
            configureRgba8Texture(texId, width, height, linear = true)
            return
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F,
            width, height, 0,
            GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, null
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    private fun configureRgba8Texture(texId: Int, width: Int, height: Int, linear: Boolean) {
        val filter = if (linear) GLES30.GL_LINEAR else GLES30.GL_NEAREST
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
            width, height, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, filter)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, filter)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    fun setGrainParams(type: Int, scale: Float, depth: Float, rotationDeg: Float = 0.0f) {
        dabShader.setGrainParams(type, scale, depth, rotationDeg)
    }

    fun setPhysicalParams(particleNoise: Float, minDensity: Float, maxDensity: Float) {
        dabShader.setPhysicalParams(particleNoise, minDensity, maxDensity)
    }

    fun setWetness(wetness: Float) {
        dabShader.setWetness(wetness)
    }

    fun setMultiply(multiply: Float) {
        dabShader.setMultiply(multiply)
    }

    fun setPaperBite(paperBite: Float) {
        dabShader.setPaperBite(paperBite)
    }

    fun setColorMix(colorMix: Float) {
        dabShader.setColorMix(colorMix)
    }

    fun setImpasto(impasto: Float) {
        dabShader.setImpasto(impasto)
    }

    fun computeFinalMvpMatrix(viewport: Viewport, bufferInfo: BufferInfo, transform: FloatArray): FloatArray {
        if (viewport.nativePtr != 0L) {
            MiltonNative.viewportComputeFinalMvp(
                viewport.nativePtr,
                bufferInfo.width.toFloat(),
                bufferInfo.height.toFloat(),
                transform,
                finalMvpMatrix
            )
        }
        return finalMvpMatrix
    }

    /**
     * Renders dabs directly to the front buffer overlay for immediate feedback.
     */
    fun renderFrontBufferDabs(
        dabs: List<BrushDab>,
        activeLayerOpacity: Float,
        bufferInfo: BufferInfo,
        transform: FloatArray,
        viewport: Viewport
    ) {
        if (dabs.isEmpty()) return

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bufferInfo.frameBufferId)
        GLES30.glViewport(0, 0, bufferInfo.width, bufferInfo.height)

        if (dabShader.usesFramebufferFetch) {
            GLES30.glDisable(GLES30.GL_BLEND)
        } else {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFuncSeparate(
                GLES30.GL_ONE,
                GLES30.GL_ONE_MINUS_SRC_ALPHA,
                GLES30.GL_ONE,
                GLES30.GL_ONE_MINUS_SRC_ALPHA
            )
        }

        val mvp = computeFinalMvpMatrix(viewport, bufferInfo, transform)
        dabShader.beginBatch(
            projectionMatrix = mvp,
            aaScale = computeLiveAaScale(viewport.zoom),
            quadPadWorld = computeLiveQuadPadWorld(viewport.zoom)
        )
        for (dab in dabs) {
            if (dab.isEraser) continue // Eraser is never drawn into front buffer overlay

            dabShader.renderDabFast(
                centerX = dab.x,
                centerY = dab.y,
                radius = dab.radius,
                colorRgb = dab.colorRgb,
                alpha = dab.alpha * activeLayerOpacity,
                hardness = dab.hardness,
                brushMode = dab.brushMode,
                pressure = dab.pressure,
                isEraser = false,
                flow = dab.flow
            )
        }
        dabShader.endBatch()
        if (dabShader.usesFramebufferFetch) {
            GLES30.glEnable(GLES30.GL_BLEND)
        }
    }

    /**
     * Zero-allocation front-buffer overlay rendering directly reading from [NativeDabRingBuffer].
     */
    fun renderFrontBufferRingDabs(
        ringBuffer: NativeDabRingBuffer,
        startHead: Long,
        count: Int,
        activeLayerOpacity: Float,
        bufferInfo: BufferInfo,
        transform: FloatArray,
        viewport: Viewport
    ) {
        if (count <= 0) return

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bufferInfo.frameBufferId)
        GLES30.glViewport(0, 0, bufferInfo.width, bufferInfo.height)

        if (dabShader.usesFramebufferFetch) {
            GLES30.glDisable(GLES30.GL_BLEND)
        } else {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFuncSeparate(
                GLES30.GL_ONE,
                GLES30.GL_ONE_MINUS_SRC_ALPHA,
                GLES30.GL_ONE,
                GLES30.GL_ONE_MINUS_SRC_ALPHA
            )
        }

        val mvp = computeFinalMvpMatrix(viewport, bufferInfo, transform)
        dabShader.beginBatch(
            projectionMatrix = mvp,
            aaScale = computeLiveAaScale(viewport.zoom),
            quadPadWorld = computeLiveQuadPadWorld(viewport.zoom)
        )
        ringBuffer.forEachDab(startHead, count) { slot, x, y, radius, alpha, colorRgb, hardness, brushMode, pressure, _, isEraser ->
            if (!isEraser) {
                dabShader.renderDabFast(
                    centerX = x,
                    centerY = y,
                    radius = radius,
                    colorRgb = colorRgb,
                    alpha = alpha * activeLayerOpacity,
                    hardness = hardness,
                    brushMode = brushMode,
                    pressure = pressure,
                    isEraser = false,
                    flow = ringBuffer.getFlowBySlot(slot),
                    arcLength = ringBuffer.getArcLengthBySlot(slot),
                    skipFactor = ringBuffer.getSkipFactorBySlot(slot),
                    poolFactor = ringBuffer.getPoolFactorBySlot(slot),
                    dirX = ringBuffer.getDirXBySlot(slot),
                    dirY = ringBuffer.getDirYBySlot(slot)
                )
            }
        }
        dabShader.endBatch()
        if (dabShader.usesFramebufferFetch) {
            GLES30.glEnable(GLES30.GL_BLEND)
        }
    }

    fun renderFrontBufferRingDabs(
        ringBuffer: NativeDabRingBuffer,
        startIndex: Int,
        count: Int,
        activeLayerOpacity: Float,
        bufferInfo: BufferInfo,
        transform: FloatArray,
        viewport: Viewport
    ) {
        renderFrontBufferRingDabs(ringBuffer, startIndex.toLong(), count, activeLayerOpacity, bufferInfo, transform, viewport)
    }

    private fun createScreenTarget(width: Int, height: Int, useHalfFloat: Boolean = false, linear: Boolean = useHalfFloat): Pair<Int, Int> {
        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        val texId = texIds[0]
        if (useHalfFloat && supportsRgba16f) {
            configureStrokeColorTexture(texId, width, height, useHalfFloat = true)
        } else {
            configureRgba8Texture(texId, width, height, linear = linear)
        }

        val fboIds = IntArray(1)
        GLES30.glGenFramebuffers(1, fboIds, 0)
        val fboId = fboIds[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, texId, 0
        )
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return fboId to texId
    }

    private fun releaseLiveWetBuffers() {
        val fbos = intArrayOf(liveStrokeFboId, predStrokeFboId, preBelowFboId, preActiveFboId, preAboveFboId, preClipMaskFboId, preClipAboveFboId).filter { it != 0 }.toIntArray()
        if (fbos.isNotEmpty()) GLES30.glDeleteFramebuffers(fbos.size, fbos, 0)
        val texs = intArrayOf(liveStrokeTexId, liveBaseTexId, liveStateTexId, predStrokeTexId, preBelowTexId, preActiveTexId, preAboveTexId, preClipMaskTexId, preClipAboveTexId).filter { it != 0 }.toIntArray()
        if (texs.isNotEmpty()) GLES30.glDeleteTextures(texs.size, texs, 0)
        liveStrokeFboId = 0; liveStrokeTexId = 0; liveBaseTexId = 0; liveStateTexId = 0
        predStrokeFboId = 0; predStrokeTexId = 0
        preBelowFboId = 0; preBelowTexId = 0
        preActiveFboId = 0; preActiveTexId = 0
        preAboveFboId = 0; preAboveTexId = 0
        preClipMaskFboId = 0; preClipMaskTexId = 0
        preClipAboveFboId = 0; preClipAboveTexId = 0
        liveClipMode = LiveWetCompositeShader.CLIP_MODE_NONE
        liveHasClipAbove = false
        liveHasAboveLayers = false
        activeLiveStrokeId = Long.MIN_VALUE
        activeLiveUsesHeight = false
        liveSurfaceW = 0; liveSurfaceH = 0
        hasPrevPredBounds = false
    }

    fun hasPendingPredictionClear(): Boolean = hasPrevPredBounds

    private fun ensureLiveWetBuffers(width: Int, height: Int) {
        if (liveSurfaceW == width && liveSurfaceH == height && liveStrokeFboId != 0 && predStrokeFboId != 0) return
        releaseLiveWetBuffers()
        liveSurfaceW = width
        liveSurfaceH = height
        createScreenTarget(width, height, useHalfFloat = true).also { (f, t) -> liveStrokeFboId = f; liveStrokeTexId = t }
        createScreenTarget(width, height, useHalfFloat = true).also { (f, t) -> predStrokeFboId = f; predStrokeTexId = t }
        val extraTexs = IntArray(2)
        GLES30.glGenTextures(2, extraTexs, 0)
        liveBaseTexId = extraTexs[0]
        liveStateTexId = extraTexs[1]
        configureRgba8Texture(liveBaseTexId, width, height, linear = true)
        configureRgba8Texture(liveStateTexId, width, height, linear = false)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, liveStrokeFboId)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT1, GLES30.GL_TEXTURE_2D, liveBaseTexId, 0)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT2, GLES30.GL_TEXTURE_2D, liveStateTexId, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)

        createScreenTarget(width, height).also { (f, t) -> preBelowFboId = f; preBelowTexId = t }
        createScreenTarget(width, height).also { (f, t) -> preActiveFboId = f; preActiveTexId = t }
    }

    private fun renderSingleLayerToBoundTarget(
        layer: Layer,
        layerAlpha: Float,
        visibleBounds: WorldRect,
        mvp: FloatArray,
        selectionState: app.goodboy13.milton.core.selection.SelectionState?,
        useMinFilter: Boolean,
        ensureDiskTiles: Boolean = true,
        backgroundColorRgb: Int = 0
    ): Int {
        if (!layer.isVisible || layerAlpha <= 0.001f) return 0
        val visibleTiles = layer.tileMap.getVisibleTiles(visibleBounds, reusableVisibleTiles, maxRestores = 0)
        val isLayerLiquifying = selectionState is app.goodboy13.milton.core.selection.SelectionState.ActiveLiquify &&
            selectionState.session.targetLayerIds.contains(layer.id)
        val liquifyMinTx = if (isLayerLiquifying) floor((selectionState as app.goodboy13.milton.core.selection.SelectionState.ActiveLiquify).session.srcBounds.left / TileCoord.TILE_SIZE).toInt() else Int.MAX_VALUE
        val liquifyMaxTx = if (isLayerLiquifying) floor(((selectionState as app.goodboy13.milton.core.selection.SelectionState.ActiveLiquify).session.srcBounds.right - 1f) / TileCoord.TILE_SIZE).toInt() else Int.MIN_VALUE
        val liquifyMinTy = if (isLayerLiquifying) floor((selectionState as app.goodboy13.milton.core.selection.SelectionState.ActiveLiquify).session.srcBounds.top / TileCoord.TILE_SIZE).toInt() else Int.MAX_VALUE
        val liquifyMaxTy = if (isLayerLiquifying) floor(((selectionState as app.goodboy13.milton.core.selection.SelectionState.ActiveLiquify).session.srcBounds.bottom - 1f) / TileCoord.TILE_SIZE).toInt() else Int.MIN_VALUE

        var drawCalls = blitTiles(visibleTiles, mvp, layerAlpha, useMinFilter, backgroundColorRgb) { tile ->
            if (ensureDiskTiles && !tile.isInitialized && tile.isOnDisk) {
                tile.ensureResident(layer.tileMap.cacheDir)
            }
            tile.isInitialized && tile.hasContent && !(isLayerLiquifying &&
                tile.coord.tx in liquifyMinTx..liquifyMaxTx &&
                tile.coord.ty in liquifyMinTy..liquifyMaxTy)
        }
        if (selectionState is app.goodboy13.milton.core.selection.SelectionState.ActiveTransform &&
            selectionState.session.targetLayerIds.contains(layer.id)
        ) {
            val patch = selectionState.session.layerPatches[layer.id]
            if (patch != null && patch.glTextureId != 0) {
                patchBlitShader.renderTransformPatch(selectionState.session, patch, layerAlpha, mvp)
                drawCalls++
            }
        } else if (selectionState is app.goodboy13.milton.core.selection.SelectionState.ActiveLiquify &&
            selectionState.session.targetLayerIds.contains(layer.id)
        ) {
            val patch = selectionState.session.layerPatches[layer.id]
            if (patch != null && patch.glTextureId != 0) {
                patchBlitShader.renderLiquifyMesh(selectionState.session, patch, layerAlpha, mvp)
                drawCalls++
            }
        }
        return drawCalls
    }

    // A texture array and a standalone 2D texture require different sampler targets.
    // Keep the canvas, thumbnail and its clipping base on the same draw path.
    private inline fun blitTiles(
        tiles: List<RasterTile>,
        mvp: FloatArray,
        layerAlpha: Float,
        useMinFilter: Boolean,
        backgroundColorRgb: Int = 0,
        include: (RasterTile) -> Boolean = { true }
    ): Int {
        reusableBatchTiles.clear()
        reusableFallbackTiles.clear()
        for (tile in tiles) {
            if (!include(tile)) continue
            if (tile.sliceIndex >= 0) reusableBatchTiles.add(tile) else reusableFallbackTiles.add(tile)
        }

        var drawCalls = 0
        if (reusableBatchTiles.isNotEmpty() && tileArrayBlitShader.isReady) {
            tileArrayBlitShader.begin(mvp, true, GlTexturePool.textureArrayId, false, useMinFilter)
            tileArrayBlitShader.renderTilesBatch(reusableBatchTiles, layerAlpha, TileCoord.TILE_SIZE.toFloat())
            tileArrayBlitShader.end()
            drawCalls++
        }
        if (reusableFallbackTiles.isNotEmpty()) {
            tileBlitShader.begin(mvp, true, backgroundColorRgb = backgroundColorRgb, showBorders = false, useMinFilter = useMinFilter)
            tileBlitShader.setOpacity(layerAlpha)
            for (tile in reusableFallbackTiles) {
                tileBlitShader.renderTile(tile.coord.worldLeft, tile.coord.worldTop, tile.textureId)
                drawCalls++
            }
            tileBlitShader.end()
        }
        return drawCalls
    }

    private fun renderCompositeLayerRuns(
        targetFboId: Int,
        width: Int,
        height: Int,
        layers: List<Layer>,
        groups: Map<Long, app.goodboy13.milton.core.layer.LayerGroup>,
        visibleBounds: WorldRect,
        mvp: FloatArray,
        selectionState: app.goodboy13.milton.core.selection.SelectionState?,
        useMinFilter: Boolean,
        ensureDiskTiles: Boolean = true,
        backgroundColorRgb: Int = 0
    ): Int {
        var drawCalls = 0
        val runs = app.goodboy13.milton.core.layer.LayerCompositing.buildRenderRuns(layers.map { it.isClippingMask })
        val needsClipFbo = runs.any { it.clippedIndices.isNotEmpty() }
        if (needsClipFbo) {
            clipGroupTargets.ensure(width, height)
        }
        for (run in runs) {
            val baseLayer = layers[run.baseIndex]
            val baseAlpha = app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(baseLayer, groups)
            if (baseAlpha <= 0.001f) continue // Hidden base hides its clipped stack as well.

            if (run.clippedIndices.isEmpty()) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFboId)
                GLES30.glViewport(0, 0, width, height)
                drawCalls += renderSingleLayerToBoundTarget(
                    baseLayer, baseAlpha, visibleBounds, mvp, selectionState, useMinFilter, ensureDiskTiles, backgroundColorRgb
                )
            } else {
                // 1. Render base into isolated group FBO
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, clipGroupTargets.groupFboId)
                GLES30.glViewport(0, 0, width, height)
                GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                GLES30.glClearColor(0f, 0f, 0f, 0f)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                drawCalls += renderSingleLayerToBoundTarget(
                    baseLayer, baseAlpha, visibleBounds, mvp, selectionState, useMinFilter, ensureDiskTiles, 0
                )

                // 2. Render each clipped layer isolated, then composite via hardware SRC_ATOP
                for (cIdx in run.clippedIndices) {
                    val clipLayer = layers[cIdx]
                    val clipAlpha = app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(clipLayer, groups)
                    if (clipAlpha <= 0.001f) continue
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, clipGroupTargets.layerFboId)
                    GLES30.glViewport(0, 0, width, height)
                    GLES30.glClearColor(0f, 0f, 0f, 0f)
                    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                    drawCalls += renderSingleLayerToBoundTarget(
                        clipLayer, clipAlpha, visibleBounds, mvp, selectionState, useMinFilter, ensureDiskTiles, 0
                    )
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, clipGroupTargets.groupFboId)
                    GLES30.glViewport(0, 0, width, height)
                    clipMaskBlitShader.blit(clipGroupTargets.layerTexId, ClipMaskBlitShader.BlendMode.SRC_ATOP, 1.0f)
                    drawCalls++
                }

                // 3. Blit isolated clipped group onto target FBO with standard premultiplied Over
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFboId)
                GLES30.glViewport(0, 0, width, height)
                clipMaskBlitShader.blit(clipGroupTargets.groupTexId, ClipMaskBlitShader.BlendMode.OVER, 1.0f)
                drawCalls++
            }
        }
        return drawCalls
    }

    private fun renderLayerGroupToFbo(
        fboId: Int,
        width: Int,
        height: Int,
        clearR: Float,
        clearG: Float,
        clearB: Float,
        clearA: Float,
        layersGroup: List<Layer>,
        groups: Map<Long, app.goodboy13.milton.core.layer.LayerGroup> = emptyMap(),
        forceOpacity: Float? = null,
        visibleBounds: WorldRect,
        mvp: FloatArray,
        selectionState: app.goodboy13.milton.core.selection.SelectionState?,
        useMinFilter: Boolean = false
    ) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glClearColor(clearR, clearG, clearB, clearA)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        if (layersGroup.isEmpty()) return

        if (forceOpacity == null && app.goodboy13.milton.core.layer.LayerCompositing.needsCompositeGroupPass(layersGroup, groups)) {
            renderCompositeLayerRuns(
                targetFboId = fboId,
                width = width,
                height = height,
                layers = layersGroup,
                groups = groups,
                visibleBounds = visibleBounds,
                mvp = mvp,
                selectionState = selectionState,
                useMinFilter = useMinFilter,
                ensureDiskTiles = true,
                backgroundColorRgb = 0
            )
            return
        }

        val textureArrayId = GlTexturePool.textureArrayId
        val useArrayBlit = GlTexturePool.usesTextureArray && tileArrayBlitShader.isReady && textureArrayId != 0

        if (useArrayBlit) {
            tileArrayBlitShader.begin(mvp, true, textureArrayId, false, useMinFilter)
            for (layer in layersGroup) {
                val layerAlpha = forceOpacity ?: app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(layer, groups)
                if (layerAlpha <= 0.001f) continue
                val visibleTiles = layer.tileMap.getVisibleTiles(visibleBounds, reusableVisibleTiles)
                reusableBatchTiles.clear()
                reusableFallbackTiles.clear()
                for (tile in visibleTiles) {
                    if (!tile.isInitialized && tile.isOnDisk) {
                        tile.ensureResident(layer.tileMap.cacheDir)
                    }
                    if (!tile.isInitialized || !tile.hasContent) continue
                    if (tile.sliceIndex >= 0) reusableBatchTiles.add(tile) else reusableFallbackTiles.add(tile)
                }
                if (reusableBatchTiles.isNotEmpty()) {
                    tileArrayBlitShader.renderTilesBatch(reusableBatchTiles, layerAlpha, TileCoord.TILE_SIZE.toFloat())
                }
                if (reusableFallbackTiles.isNotEmpty()) {
                    tileArrayBlitShader.end()
                    tileBlitShader.begin(mvp, true, backgroundColorRgb = 0, showBorders = false, useMinFilter = useMinFilter)
                    tileBlitShader.setOpacity(layerAlpha)
                    for (tile in reusableFallbackTiles) {
                        tileBlitShader.renderTile(tile.coord.worldLeft, tile.coord.worldTop, tile.textureId)
                    }
                    tileBlitShader.end()
                    tileArrayBlitShader.begin(mvp, true, textureArrayId, false, useMinFilter)
                }
            }
            tileArrayBlitShader.end()
        } else {
            tileBlitShader.begin(mvp, true, backgroundColorRgb = 0, showBorders = false, useMinFilter = useMinFilter)
            for (layer in layersGroup) {
                val layerAlpha = forceOpacity ?: app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(layer, groups)
                if (layerAlpha <= 0.001f) continue
                val visibleTiles = layer.tileMap.getVisibleTiles(visibleBounds, reusableVisibleTiles)
                tileBlitShader.setOpacity(layerAlpha)
                for (tile in visibleTiles) {
                    if (!tile.isInitialized && tile.isOnDisk) {
                        tile.ensureResident(layer.tileMap.cacheDir)
                    }
                    if (tile.isInitialized && tile.hasContent) {
                        tileBlitShader.renderTile(tile.coord.worldLeft, tile.coord.worldTop, tile.textureId)
                    }
                }
            }
            tileBlitShader.end()
        }
    }

    private fun expandScreenBounds(
        worldX: Float,
        worldY: Float,
        worldRadius: Float,
        mvp: FloatArray,
        wF: Float,
        hF: Float,
        bounds: FloatArray
    ) {
        val r = worldRadius + 2f
        for (c in 0 until 4) {
            tmpWorldVec[0] = if ((c and 1) == 0) worldX - r else worldX + r
            tmpWorldVec[1] = if ((c and 2) == 0) worldY - r else worldY + r
            tmpWorldVec[2] = 0f
            tmpWorldVec[3] = 1f
            Matrix.multiplyMV(tmpClipVec, 0, mvp, 0, tmpWorldVec, 0)
            val invW = if (tmpClipVec[3] != 0f) 1f / tmpClipVec[3] else 1f
            val px = (tmpClipVec[0] * invW * 0.5f + 0.5f) * wF
            val py = (tmpClipVec[1] * invW * 0.5f + 0.5f) * hF
            if (px < bounds[0]) bounds[0] = px
            if (py < bounds[1]) bounds[1] = py
            if (px > bounds[2]) bounds[2] = px
            if (py > bounds[3]) bounds[3] = py
        }
    }

    private fun applyScissorForBounds(bounds: FloatArray, padPx: Int, bufW: Int, bufH: Int) {
        val sx = (floor(bounds[0]).toInt() - padPx).coerceIn(0, bufW)
        val sy = (floor(bounds[1]).toInt() - padPx).coerceIn(0, bufH)
        val ex = (kotlin.math.ceil(bounds[2]).toInt() + padPx).coerceIn(0, bufW)
        val ey = (kotlin.math.ceil(bounds[3]).toInt() + padPx).coerceIn(0, bufH)
        val sw = (ex - sx).coerceAtLeast(1)
        val sh = (ey - sy).coerceAtLeast(1)
        GLES30.glScissor(sx, sy, sw, sh)
    }

    /**
     * Scissored real-time wet-ink, multiply, and stroke-prediction front-buffer renderer.
     * Accumulates real dabs into [liveStrokeFboId], renders any provisional [prediction] into
     * [predStrokeFboId] with automatic previous-frame dirt clearing, and composites everything
     * cleanly onto the front buffer.
     */
    fun renderLiveWetFrontBuffer(
        layers: List<Layer>,
        activeLayer: Layer,
        backgroundColorRgb: Int,
        strokeId: Long,
        ringBuffer: NativeDabRingBuffer,
        startHead: Long,
        count: Int,
        bufferInfo: BufferInfo,
        transform: FloatArray,
        viewport: Viewport,
        selectionState: app.goodboy13.milton.core.selection.SelectionState?,
        prediction: StrokePrediction? = null,
        groups: Map<Long, app.goodboy13.milton.core.layer.LayerGroup> = emptyMap()
    ) {
        if ((count <= 0 && prediction == null && !hasPrevPredBounds) || bufferInfo.width <= 0 || bufferInfo.height <= 0) return

        val mvp = computeFinalMvpMatrix(viewport, bufferInfo, transform)
        ensureLiveWetBuffers(bufferInfo.width, bufferInfo.height)

        // Once per stroke: snapshot layer separation & reset live/prediction stroke accumulators
        if (strokeId != activeLiveStrokeId || strokeId == 0L) {
            activeLiveStrokeId = strokeId
            activeLiveUsesHeight = false
            hasPrevPredBounds = false

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, liveStrokeFboId)
            GLES30.glViewport(0, 0, bufferInfo.width, bufferInfo.height)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            GLES30.glDrawBuffers(3, drawBuffers3, 0)
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            GLES30.glDrawBuffers(1, drawBuffers1, 0)

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, predStrokeFboId)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

            val visibleBounds = viewport.getVisibleWorldBounds()
            val activeIdx = layers.indexOfFirst { it.id == activeLayer.id }.coerceAtLeast(0)
            val partition = app.goodboy13.milton.core.layer.LayerCompositing.partitionForLiveLayer(
                layers.map { it.isClippingMask },
                activeIdx
            )
            // Keep complete clipping runs intact in below/above snapshots so no mask is ever orphaned.
            val belowLayers = partition.belowIndices.map { layers[it] }
            val aboveLayers = partition.aboveIndices.map { layers[it] }

            val bgR = Color.red(backgroundColorRgb) / 255f
            val bgG = Color.green(backgroundColorRgb) / 255f
            val bgB = Color.blue(backgroundColorRgb) / 255f

            val useMinFilter = viewport.zoom < MIN_FILTER_ZOOM_THRESHOLD
            renderLayerGroupToFbo(
                fboId = preBelowFboId,
                width = bufferInfo.width,
                height = bufferInfo.height,
                clearR = bgR, clearG = bgG, clearB = bgB, clearA = 1f,
                layersGroup = belowLayers,
                groups = groups,
                visibleBounds = visibleBounds,
                mvp = mvp,
                selectionState = selectionState,
                useMinFilter = useMinFilter
            )

            renderLayerGroupToFbo(
                fboId = preActiveFboId,
                width = bufferInfo.width,
                height = bufferInfo.height,
                clearR = 0f, clearG = 0f, clearB = 0f, clearA = 0f,
                layersGroup = listOf(activeLayer),
                groups = groups,
                forceOpacity = 1.0f,
                visibleBounds = visibleBounds,
                mvp = mvp,
                selectionState = selectionState,
                useMinFilter = useMinFilter
            )

            val runAboveIndices = when (partition) {
                is app.goodboy13.milton.core.layer.LayerCompositing.LiveClipPartition.Standalone -> {
                    liveClipMode = LiveWetCompositeShader.CLIP_MODE_NONE
                    emptyList()
                }
                is app.goodboy13.milton.core.layer.LayerCompositing.LiveClipPartition.ClipBase -> {
                    liveClipMode = LiveWetCompositeShader.CLIP_MODE_BASE
                    partition.clippedAboveIndices
                }
                is app.goodboy13.milton.core.layer.LayerCompositing.LiveClipPartition.ClipMask -> {
                    liveClipMode = LiveWetCompositeShader.CLIP_MODE_MASK
                    if (preClipMaskFboId == 0 || preClipMaskTexId == 0) {
                        createScreenTarget(bufferInfo.width, bufferInfo.height, linear = false).also { (f, t) ->
                            preClipMaskFboId = f
                            preClipMaskTexId = t
                        }
                    }
                    // Render base + lower clipped siblings isolated into transparent FBO at exact effective opacities.
                    renderLayerGroupToFbo(
                        fboId = preClipMaskFboId,
                        width = bufferInfo.width,
                        height = bufferInfo.height,
                        clearR = 0f, clearG = 0f, clearB = 0f, clearA = 0f,
                        layersGroup = partition.runBelowIndices.map { layers[it] },
                        groups = groups,
                        visibleBounds = visibleBounds,
                        mvp = mvp,
                        selectionState = selectionState,
                        useMinFilter = useMinFilter
                    )
                    partition.runAboveIndices
                }
            }

            val runAboveVisible = runAboveIndices.map { layers[it] }
                .filter { app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(it, groups) > 0.001f }
            liveHasClipAbove = runAboveVisible.isNotEmpty()
            if (liveHasClipAbove) {
                if (preClipAboveFboId == 0 || preClipAboveTexId == 0) {
                    createScreenTarget(bufferInfo.width, bufferInfo.height, linear = false).also { (f, t) ->
                        preClipAboveFboId = f
                        preClipAboveTexId = t
                    }
                }
                renderLayerGroupToFbo(
                    fboId = preClipAboveFboId,
                    width = bufferInfo.width,
                    height = bufferInfo.height,
                    clearR = 0f, clearG = 0f, clearB = 0f, clearA = 0f,
                    layersGroup = runAboveVisible,
                    groups = groups,
                    visibleBounds = visibleBounds,
                    mvp = mvp,
                    selectionState = selectionState,
                    useMinFilter = useMinFilter
                )
            }

            liveHasAboveLayers = app.goodboy13.milton.core.layer.LayerCompositing.hasVisibleOutput(aboveLayers, groups)
            if (liveHasAboveLayers) {
                if (preAboveFboId == 0 || preAboveTexId == 0) {
                    createScreenTarget(bufferInfo.width, bufferInfo.height, linear = false).also { (f, t) ->
                        preAboveFboId = f
                        preAboveTexId = t
                    }
                }
                renderLayerGroupToFbo(
                    fboId = preAboveFboId,
                    width = bufferInfo.width,
                    height = bufferInfo.height,
                    clearR = 0f, clearG = 0f, clearB = 0f, clearA = 0f,
                    layersGroup = aboveLayers,
                    groups = groups,
                    visibleBounds = visibleBounds,
                    mvp = mvp,
                    selectionState = selectionState,
                    useMinFilter = useMinFilter
                )
            }
        }

        val wF = bufferInfo.width.toFloat()
        val hF = bufferInfo.height.toFloat()
        val padPx = kotlin.math.ceil(12f + 4f * viewport.zoom).toInt().coerceIn(12, 48)

        dirtyUnionBounds[0] = Float.MAX_VALUE
        dirtyUnionBounds[1] = Float.MAX_VALUE
        dirtyUnionBounds[2] = -Float.MAX_VALUE
        dirtyUnionBounds[3] = -Float.MAX_VALUE

        if (count > 0) {
            ringBuffer.forEachDab(startHead, count) { _, x, y, radius, _, _, _, _, _, _, isEraser ->
                if (!isEraser) {
                    expandScreenBounds(x, y, radius, mvp, wF, hF, dirtyUnionBounds)
                }
            }
        }

        if (hasPrevPredBounds) {
            if (prevPredBounds[0] < dirtyUnionBounds[0]) dirtyUnionBounds[0] = prevPredBounds[0]
            if (prevPredBounds[1] < dirtyUnionBounds[1]) dirtyUnionBounds[1] = prevPredBounds[1]
            if (prevPredBounds[2] > dirtyUnionBounds[2]) dirtyUnionBounds[2] = prevPredBounds[2]
            if (prevPredBounds[3] > dirtyUnionBounds[3]) dirtyUnionBounds[3] = prevPredBounds[3]
        }

        var hasNewPred = false
        var predStepCount = 0
        var predAx = 0f; var predAy = 0f; var predBx = 0f; var predBy = 0f
        var predCx = 0f; var predCy = 0f; var predDx = 0f; var predDy = 0f
        if (prediction != null) {
            val pdx = prediction.p2x - prediction.p1x
            val pdy = prediction.p2y - prediction.p1y
            predAx = 2f * prediction.p1x - 2f * prediction.p2x + prediction.t1x + prediction.t2x
            predAy = 2f * prediction.p1y - 2f * prediction.p2y + prediction.t1y + prediction.t2y
            predBx = -3f * prediction.p1x + 3f * prediction.p2x - 2f * prediction.t1x - prediction.t2x
            predBy = -3f * prediction.p1y + 3f * prediction.p2y - 2f * prediction.t1y - prediction.t2y
            predCx = prediction.t1x
            predCy = prediction.t1y
            predDx = prediction.p1x
            predDy = prediction.p1y

            val midX = ((predAx * 0.5f + predBx) * 0.5f + predCx) * 0.5f + predDx
            val midY = ((predAy * 0.5f + predBy) * 0.5f + predCy) * 0.5f + predDy
            val chord = kotlin.math.hypot(pdx, pdy)
            val arcLen = kotlin.math.hypot(midX - prediction.p1x, midY - prediction.p1y) +
                kotlin.math.hypot(prediction.p2x - midX, prediction.p2y - midY)
            val segLen = kotlin.math.max(chord, arcLen)
            val stepWorld = kotlin.math.max(2.0f, prediction.radius * 0.35f)
            predStepCount = (kotlin.math.ceil(segLen / stepWorld).toInt()).coerceIn(3, 32)

            newPredBounds[0] = Float.MAX_VALUE
            newPredBounds[1] = Float.MAX_VALUE
            newPredBounds[2] = -Float.MAX_VALUE
            newPredBounds[3] = -Float.MAX_VALUE
            for (s in 0..predStepCount step kotlin.math.max(1, predStepCount / 4)) {
                val u = s / predStepCount.toFloat()
                val sx = ((predAx * u + predBx) * u + predCx) * u + predDx
                val sy = ((predAy * u + predBy) * u + predCy) * u + predDy
                expandScreenBounds(sx, sy, prediction.radius, mvp, wF, hF, newPredBounds)
            }
            expandScreenBounds(prediction.p2x, prediction.p2y, prediction.radius, mvp, wF, hF, newPredBounds)

            if (newPredBounds[0] <= newPredBounds[2]) {
                hasNewPred = true
                if (newPredBounds[0] < dirtyUnionBounds[0]) dirtyUnionBounds[0] = newPredBounds[0]
                if (newPredBounds[1] < dirtyUnionBounds[1]) dirtyUnionBounds[1] = newPredBounds[1]
                if (newPredBounds[2] > dirtyUnionBounds[2]) dirtyUnionBounds[2] = newPredBounds[2]
                if (newPredBounds[3] > dirtyUnionBounds[3]) dirtyUnionBounds[3] = newPredBounds[3]
            }
        }

        if (dirtyUnionBounds[0] > dirtyUnionBounds[2]) return

        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        applyScissorForBounds(dirtyUnionBounds, padPx, bufferInfo.width, bufferInfo.height)

        // Pass 1: Accumulate new real dabs into liveStrokeFbo
        val isWetOrMultiply = dabShader.wetness > 0.005f || dabShader.multiply > 0.005f
        val isPaintStroke = count > 0 && (ringBuffer.getBrushMode(startHead) and 0xff) == 2
        // Wet strokes stay a unified wet wash puddle inside one stroke (prevents serrated pass cliffs!).
        val useSelfMultiplyMrt = dabShader.multiply > 0.005f && dabShader.usesMrtFetch && dabShader.wetness <= 0.005f
        val usePaintHeightMrt = isPaintStroke && !useSelfMultiplyMrt && dabShader.impasto > 0.005f && dabShader.usesPaintMrtFetch
        if (usePaintHeightMrt) activeLiveUsesHeight = true
        val liveEnvelopeMode = when {
            isPaintStroke && !useSelfMultiplyMrt -> DabShader.ENVELOPE_PAINT_FLOW
            isWetOrMultiply -> DabShader.ENVELOPE_MAX
            else -> DabShader.ENVELOPE_NORMAL
        }
        if (count > 0) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, liveStrokeFboId)
            GLES30.glViewport(0, 0, bufferInfo.width, bufferInfo.height)
            when {
                useSelfMultiplyMrt -> GLES30.glDrawBuffers(3, drawBuffers3, 0)
                usePaintHeightMrt -> GLES30.glDrawBuffers(2, drawBuffers2, 0)
                else -> GLES30.glDrawBuffers(1, drawBuffers1, 0)
            }
            if (dabShader.usesFramebufferFetch) {
                GLES30.glDisable(GLES30.GL_BLEND)
            } else if (liveEnvelopeMode == DabShader.ENVELOPE_MAX) {
                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendEquation(GLES30.GL_MAX)
                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
            } else {
                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendEquation(GLES30.GL_FUNC_ADD)
                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            }

            dabShader.beginBatch(
                projectionMatrix = mvp,
                useMaxEnvelope = isWetOrMultiply,
                useSelfMultiplyMrt = useSelfMultiplyMrt,
                usePaintHeightMrt = usePaintHeightMrt,
                aaScale = computeLiveAaScale(viewport.zoom),
                quadPadWorld = computeLiveQuadPadWorld(viewport.zoom),
                envelopeMode = liveEnvelopeMode
            )
            ringBuffer.forEachDab(startHead, count) { slot, x, y, radius, alpha, colorRgb, hardness, brushMode, pressure, _, isEraser ->
                if (!isEraser) {
                    dabShader.renderDabFast(
                        centerX = x,
                        centerY = y,
                        radius = radius,
                        colorRgb = colorRgb,
                        alpha = alpha,
                        hardness = hardness,
                        brushMode = brushMode,
                        pressure = pressure,
                        isEraser = false,
                        flow = ringBuffer.getFlowBySlot(slot),
                        arcLength = ringBuffer.getArcLengthBySlot(slot),
                        skipFactor = ringBuffer.getSkipFactorBySlot(slot),
                        poolFactor = ringBuffer.getPoolFactorBySlot(slot),
                        dirX = ringBuffer.getDirXBySlot(slot),
                        dirY = ringBuffer.getDirYBySlot(slot)
                    )
                }
            }
            dabShader.endBatch()
            if (useSelfMultiplyMrt || usePaintHeightMrt) {
                GLES30.glDrawBuffers(1, drawBuffers1, 0)
            }
            if (!dabShader.usesFramebufferFetch) {
                GLES30.glBlendEquation(GLES30.GL_FUNC_ADD)
            }
        }

        // Pass 1b: Clear stale prediction area and stamp transient Hermite prediction into predStrokeFboId
        if (hasPrevPredBounds || hasNewPred) {
            clearPredBounds[0] = Float.MAX_VALUE
            clearPredBounds[1] = Float.MAX_VALUE
            clearPredBounds[2] = -Float.MAX_VALUE
            clearPredBounds[3] = -Float.MAX_VALUE
            if (hasPrevPredBounds) {
                clearPredBounds[0] = prevPredBounds[0]; clearPredBounds[1] = prevPredBounds[1]
                clearPredBounds[2] = prevPredBounds[2]; clearPredBounds[3] = prevPredBounds[3]
            }
            if (hasNewPred) {
                if (newPredBounds[0] < clearPredBounds[0]) clearPredBounds[0] = newPredBounds[0]
                if (newPredBounds[1] < clearPredBounds[1]) clearPredBounds[1] = newPredBounds[1]
                if (newPredBounds[2] > clearPredBounds[2]) clearPredBounds[2] = newPredBounds[2]
                if (newPredBounds[3] > clearPredBounds[3]) clearPredBounds[3] = newPredBounds[3]
            }
            applyScissorForBounds(clearPredBounds, padPx, bufferInfo.width, bufferInfo.height)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, predStrokeFboId)
            GLES30.glViewport(0, 0, bufferInfo.width, bufferInfo.height)
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

            if (hasNewPred && prediction != null) {
                if (dabShader.usesFramebufferFetch) {
                    GLES30.glDisable(GLES30.GL_BLEND)
                } else {
                    GLES30.glEnable(GLES30.GL_BLEND)
                    GLES30.glBlendEquation(GLES30.GL_MAX)
                    GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
                }
                dabShader.beginBatch(
                    projectionMatrix = mvp,
                    useMaxEnvelope = true,
                    useSelfMultiplyMrt = false,
                    aaScale = computeLiveAaScale(viewport.zoom),
                    quadPadWorld = computeLiveQuadPadWorld(viewport.zoom)
                )
                for (i in 1..predStepCount) {
                    val u = i / predStepCount.toFloat()
                    val ix = ((predAx * u + predBx) * u + predCx) * u + predDx
                    val iy = ((predAy * u + predBy) * u + predCy) * u + predDy
                    val alphaFade = prediction.alpha * (0.68f - 0.44f * u)
                    val tipRadius = prediction.radius * (1.0f - 0.20f * u * u)
                    dabShader.renderDabFast(
                        centerX = ix,
                        centerY = iy,
                        radius = tipRadius,
                        colorRgb = prediction.colorRgb,
                        alpha = alphaFade,
                        hardness = prediction.hardness,
                        brushMode = prediction.brushMode,
                        pressure = prediction.pressure,
                        isEraser = false,
                        flow = prediction.flow
                    )
                }
                dabShader.endBatch()
                if (!dabShader.usesFramebufferFetch) {
                    GLES30.glBlendEquation(GLES30.GL_FUNC_ADD)
                }

                prevPredBounds[0] = newPredBounds[0]
                prevPredBounds[1] = newPredBounds[1]
                prevPredBounds[2] = newPredBounds[2]
                prevPredBounds[3] = newPredBounds[3]
                hasPrevPredBounds = true
            } else {
                hasPrevPredBounds = false
            }
            applyScissorForBounds(dirtyUnionBounds, padPx, bufferInfo.width, bufferInfo.height)
        }

        // Pass 2: Composite contour rim, impasto relief, current-layer Kubelka-Munk mix/multiply, and live prediction
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bufferInfo.frameBufferId)
        GLES30.glViewport(0, 0, bufferInfo.width, bufferInfo.height)
        val stepPx = viewport.zoom.coerceAtLeast(0.5f)
        liveWetCompositeShader.render(
            belowTexId = preBelowTexId,
            activeLayerTexId = preActiveTexId,
            liveStrokeTexId = liveStrokeTexId,
            aboveTexId = preAboveTexId,
            predStrokeTexId = predStrokeTexId,
            heightTexId = if (activeLiveUsesHeight && dabShader.impasto > 0.005f) liveBaseTexId else 0,
            hasAboveLayers = liveHasAboveLayers,
            hasPrediction = hasNewPred,
            activeLayerOpacity = app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(activeLayer, groups),
            wetness = dabShader.wetness,
            multiply = dabShader.multiply,
            colorMix = dabShader.colorMix,
            impasto = dabShader.impasto,
            rimStepUvX = stepPx / wF,
            rimStepUvY = stepPx / hF,
            alphaLock = activeLayer.isAlphaLocked,
            clipMode = liveClipMode,
            clipMaskTexId = if (liveClipMode == LiveWetCompositeShader.CLIP_MODE_MASK) preClipMaskTexId else 0,
            clipAboveTexId = if (liveHasClipAbove) preClipAboveTexId else 0
        )

        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
    }

    fun clearScreen(bufferInfo: BufferInfo, backgroundColorRgb: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bufferInfo.frameBufferId)
        GLES30.glViewport(0, 0, bufferInfo.width, bufferInfo.height)

        val r = Color.red(backgroundColorRgb) / 255.0f
        val g = Color.green(backgroundColorRgb) / 255.0f
        val b = Color.blue(backgroundColorRgb) / 255.0f
        GLES30.glClearColor(r, g, b, 1.0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
    }

    /**
     * Renders all visible layers and their initialized tiles into the backbuffer.
     * Integrates Free Transform and Liquify patches directly at each layer's z-depth,
     * maintaining strict document layer stacking order during interactive editing.
     */
    fun blitLayers(
        layers: List<Layer>,
        visibleBounds: WorldRect,
        backgroundColorRgb: Int,
        bufferInfo: BufferInfo,
        transform: FloatArray,
        viewport: Viewport,
        selectionState: app.goodboy13.milton.core.selection.SelectionState? = null,
        nativeDoc: app.goodboy13.milton.core.document.NativeMiltonDocument? = null,
        groups: Map<Long, app.goodboy13.milton.core.layer.LayerGroup> = emptyMap()
    ) {
        var drawCallCounter = 0
        val showBorders = false
        val forceOverview = false
        val allowArrayBlit = true

        val mvp = computeFinalMvpMatrix(viewport, bufferInfo, transform)
        val useMinFilter = viewport.zoom < MIN_FILTER_ZOOM_THRESHOLD
        // Restore before binding the blit texture: uploads change GL bindings and can
        // exhaust array slices, in which case this very frame must use the mixed path.
        var remaining = app.goodboy13.milton.core.constants.CanvasConstants.MAX_TILE_RESTORES_PER_FRAME
        LayerCompositing.forEachVisibleLayer(layers, groups) { layer ->
            val map = layer.tileMap
            if (map.onDiskCount > 0 || map.hasPendingRestores) {
                map.getVisibleTiles(visibleBounds, reusableVisibleTiles, maxRestores = remaining)
                remaining -= map.lastRestoreAttempts
            }
        }
        if (app.goodboy13.milton.core.layer.LayerCompositing.needsCompositeGroupPass(layers, groups)) {
            lastDrawCalls = renderCompositeLayerRuns(
                targetFboId = bufferInfo.frameBufferId,
                width = bufferInfo.width,
                height = bufferInfo.height,
                layers = layers,
                groups = groups,
                visibleBounds = visibleBounds,
                mvp = mvp,
                selectionState = selectionState,
                useMinFilter = useMinFilter,
                ensureDiskTiles = false,
                backgroundColorRgb = backgroundColorRgb
            )
            return
        }
        val textureArrayId = GlTexturePool.textureArrayId
        val useArrayBlit = allowArrayBlit && GlTexturePool.usesTextureArray && tileArrayBlitShader.isReady && textureArrayId != 0

        if (useArrayBlit) {
            tileArrayBlitShader.begin(mvp, true, textureArrayId, showBorders, useMinFilter)

            if (nativeDoc != null && nativeDoc.isValid &&
                (selectionState == null || selectionState is app.goodboy13.milton.core.selection.SelectionState.Idle) &&
                GlTexturePool.activeFallbackCount == 0
            ) {
                val count = nativeDoc.generateRenderPacket(
                    viewLeft = visibleBounds.left,
                    viewTop = visibleBounds.top,
                    viewRight = visibleBounds.right,
                    viewBottom = visibleBounds.bottom,
                    zoom = viewport.zoom,
                    forceOverview = forceOverview,
                    outDirectBuf = packetDirectBuffer
                )
                if (count > 0) {
                    tileArrayBlitShader.renderPacketDirect(packetDirectBuffer, count)
                    drawCallCounter++
                }
                tileArrayBlitShader.end()
                lastDrawCalls = drawCallCounter
                return
            }

            for (layer in layers) {
                if (!layer.isVisible || layer.opacity <= 0.001f) continue

                val visibleTiles = layer.tileMap.getVisibleTiles(visibleBounds, reusableVisibleTiles, maxRestores = 0)
                if (visibleTiles.isNotEmpty()) {
                    val isLayerLiquifying = selectionState is app.goodboy13.milton.core.selection.SelectionState.ActiveLiquify &&
                        selectionState.session.targetLayerIds.contains(layer.id)
                    val liquifyMinTx = if (isLayerLiquifying) {
                        floor(selectionState.session.srcBounds.left / TileCoord.TILE_SIZE).toInt()
                    } else Int.MAX_VALUE
                    val liquifyMaxTx = if (isLayerLiquifying) {
                        floor((selectionState.session.srcBounds.right - 1f) / TileCoord.TILE_SIZE).toInt()
                    } else Int.MIN_VALUE
                    val liquifyMinTy = if (isLayerLiquifying) {
                        floor(selectionState.session.srcBounds.top / TileCoord.TILE_SIZE).toInt()
                    } else Int.MAX_VALUE
                    val liquifyMaxTy = if (isLayerLiquifying) {
                        floor((selectionState.session.srcBounds.bottom - 1f) / TileCoord.TILE_SIZE).toInt()
                    } else Int.MIN_VALUE

                    reusableBatchTiles.clear()
                    reusableFallbackTiles.clear()
                    for (tile in visibleTiles) {
                        if (!tile.isInitialized || !tile.hasContent) continue
                        if (isLayerLiquifying &&
                            tile.coord.tx in liquifyMinTx..liquifyMaxTx &&
                            tile.coord.ty in liquifyMinTy..liquifyMaxTy
                        ) {
                            continue
                        }
                        if (tile.sliceIndex >= 0) {
                            reusableBatchTiles.add(tile)
                        } else {
                            reusableFallbackTiles.add(tile)
                        }
                    }

                    if (reusableBatchTiles.isNotEmpty()) {
                        tileArrayBlitShader.renderTilesBatch(reusableBatchTiles, layer.opacity, TileCoord.TILE_SIZE.toFloat()); drawCallCounter++
                    }
                    if (reusableFallbackTiles.isNotEmpty()) {
                        tileArrayBlitShader.end()
                        tileBlitShader.begin(mvp, true, backgroundColorRgb = 0, showBorders = showBorders, useMinFilter = useMinFilter)
                        tileBlitShader.setOpacity(layer.opacity)
                        for (tile in reusableFallbackTiles) {
                            tileBlitShader.renderTile(
                                worldLeft = tile.coord.worldLeft,
                                worldTop = tile.coord.worldTop,
                                textureId = tile.textureId
                            ); drawCallCounter++
                        }
                        tileBlitShader.end()
                        tileArrayBlitShader.begin(mvp, true, textureArrayId, showBorders, useMinFilter)
                    }
                }

                // Render patch for this layer if active in transform or liquify session
                if (selectionState is app.goodboy13.milton.core.selection.SelectionState.ActiveTransform &&
                    selectionState.session.targetLayerIds.contains(layer.id)
                ) {
                    val patch = selectionState.session.layerPatches[layer.id]
                    if (patch != null && patch.glTextureId != 0) {
                        tileArrayBlitShader.end()
                        patchBlitShader.renderTransformPatch(
                            session = selectionState.session,
                            patch = patch,
                            layerOpacity = layer.opacity,
                            mvpMatrix = mvp
                        ); drawCallCounter++
                        tileArrayBlitShader.begin(mvp, true, textureArrayId, false, useMinFilter)
                    }
                } else if (selectionState is app.goodboy13.milton.core.selection.SelectionState.ActiveLiquify &&
                    selectionState.session.targetLayerIds.contains(layer.id)
                ) {
                    val patch = selectionState.session.layerPatches[layer.id]
                    if (patch != null && patch.glTextureId != 0) {
                        tileArrayBlitShader.end()
                        patchBlitShader.renderLiquifyMesh(
                            session = selectionState.session,
                            patch = patch,
                            layerOpacity = layer.opacity,
                            mvpMatrix = mvp
                        ); drawCallCounter++
                        tileArrayBlitShader.begin(mvp, true, textureArrayId, false, useMinFilter)
                    }
                }
            }
            tileArrayBlitShader.end()
        } else {
            tileBlitShader.begin(mvp, true, backgroundColorRgb, showBorders, useMinFilter)

            for (layer in layers) {
                if (!layer.isVisible || layer.opacity <= 0.001f) continue
                val visibleTiles = layer.tileMap.getVisibleTiles(visibleBounds, reusableVisibleTiles, maxRestores = 0)
                if (visibleTiles.isNotEmpty()) {
                    tileBlitShader.setOpacity(layer.opacity)
                    val isLayerLiquifying = selectionState is app.goodboy13.milton.core.selection.SelectionState.ActiveLiquify &&
                        selectionState.session.targetLayerIds.contains(layer.id)
                    val liquifyMinTx = if (isLayerLiquifying) {
                        floor(selectionState.session.srcBounds.left / TileCoord.TILE_SIZE).toInt()
                    } else Int.MAX_VALUE
                    val liquifyMaxTx = if (isLayerLiquifying) {
                        floor((selectionState.session.srcBounds.right - 1f) / TileCoord.TILE_SIZE).toInt()
                    } else Int.MIN_VALUE
                    val liquifyMinTy = if (isLayerLiquifying) {
                        floor(selectionState.session.srcBounds.top / TileCoord.TILE_SIZE).toInt()
                    } else Int.MAX_VALUE
                    val liquifyMaxTy = if (isLayerLiquifying) {
                        floor((selectionState.session.srcBounds.bottom - 1f) / TileCoord.TILE_SIZE).toInt()
                    } else Int.MIN_VALUE

                    for (tile in visibleTiles) {
                        if (!tile.isInitialized || !tile.hasContent) continue
                        if (isLayerLiquifying &&
                            tile.coord.tx in liquifyMinTx..liquifyMaxTx &&
                            tile.coord.ty in liquifyMinTy..liquifyMaxTy
                        ) {
                            continue
                        }
                        tileBlitShader.renderTile(
                            worldLeft = tile.coord.worldLeft,
                            worldTop = tile.coord.worldTop,
                            textureId = tile.textureId
                        )
                    }
                }

                // Render patch for this layer if active in transform or liquify session
                if (selectionState is app.goodboy13.milton.core.selection.SelectionState.ActiveTransform &&
                    selectionState.session.targetLayerIds.contains(layer.id)
                ) {
                    val patch = selectionState.session.layerPatches[layer.id]
                    if (patch != null && patch.glTextureId != 0) {
                        tileBlitShader.end()
                        patchBlitShader.renderTransformPatch(
                            session = selectionState.session,
                            patch = patch,
                            layerOpacity = layer.opacity,
                            mvpMatrix = mvp
                        ); drawCallCounter++
                        tileBlitShader.begin(mvp, true, backgroundColorRgb, false, useMinFilter)
                    }
                } else if (selectionState is app.goodboy13.milton.core.selection.SelectionState.ActiveLiquify &&
                    selectionState.session.targetLayerIds.contains(layer.id)
                ) {
                    val patch = selectionState.session.layerPatches[layer.id]
                    if (patch != null && patch.glTextureId != 0) {
                        tileBlitShader.end()
                        patchBlitShader.renderLiquifyMesh(
                            session = selectionState.session,
                            patch = patch,
                            layerOpacity = layer.opacity,
                            mvpMatrix = mvp
                        ); drawCallCounter++
                        tileBlitShader.begin(mvp, true, backgroundColorRgb, false, useMinFilter)
                    }
                }
            }
            tileBlitShader.end()
        }
    }

    fun stampDabsIntoTiles(
        targetTileMap: TileMap,
        dabs: List<BrushDab>,
        onTilesResolved: ((Collection<RasterTile>) -> Unit)? = null,
        alphaLock: Boolean = false
    ) {
        if (dabs.isEmpty()) return
        compatRingBuffer.reset()
        for (dab in dabs) {
            compatRingBuffer.pushDab(dab)
        }
        val onResolvedAdapter: ((List<RasterTile>) -> Unit)? = onTilesResolved?.let { cb ->
            { list -> cb(list) }
        }
        stampRingDabsIntoTiles(
            targetTileMap = targetTileMap,
            ringBuffer = compatRingBuffer,
            startHead = 0L,
            count = dabs.size,
            onTilesResolved = onResolvedAdapter,
            alphaLock = alphaLock
        )
    }

    /**
     * Zero-allocation tile stamping directly from [NativeDabRingBuffer].
     */
    fun stampRingDabsIntoTiles(
        targetTileMap: TileMap,
        ringBuffer: NativeDabRingBuffer,
        startHead: Long,
        count: Int,
        onTilesResolved: ((List<RasterTile>) -> Unit)? = null,
        alphaLock: Boolean = false
    ) {
        if (count <= 0) return

        if (MiltonNative.isLoaded) {
            val requiredHeaders = 256 * 6
            if (nativeBucketHeaders.size < requiredHeaders) {
                nativeBucketHeaders = IntArray(requiredHeaders)
            }
            if (nativeDabIndices.size < count * 4) {
                nativeDabIndices = IntArray(count * 4 + 1024)
            }

            val tileSize = TileCoord.TILE_SIZE.toFloat()
            val bucketCount = MiltonNative.brushBinRingDabs(
                ringBuffer.byteBuffer,
                ringBuffer.capacity,
                startHead,
                count,
                tileSize,
                nativeBucketHeaders,
                nativeDabIndices
            )

            if (bucketCount > 0) {
                reusableAffectedTiles.clear()
                for (b in 0 until bucketCount) {
                    val hOffset = b * 6
                    val tx = nativeBucketHeaders[hOffset + 0]
                    val ty = nativeBucketHeaders[hOffset + 1]
                    val brushCount = nativeBucketHeaders[hOffset + 3]
                    if (alphaLock && brushCount == 0) continue
                    val tile = if (alphaLock) {
                        val existing = targetTileMap.getExistingTile(tx, ty)
                        if (existing == null || !existing.hasContent) continue
                        existing.ensureResident(targetTileMap.cacheDir)
                        existing
                    } else {
                        targetTileMap.getOrCreateTile(tx, ty).also {
                            it.ensureResident(targetTileMap.cacheDir)
                        }
                    }
                    reusableAffectedTiles.add(tile)
                }

                if (reusableAffectedTiles.isEmpty()) return
                onTilesResolved?.invoke(reusableAffectedTiles)

                var resolvedIdx = 0
                for (b in 0 until bucketCount) {
                    val hOffset = b * 6
                    val tx = nativeBucketHeaders[hOffset + 0]
                    val ty = nativeBucketHeaders[hOffset + 1]
                    val eraserCount = nativeBucketHeaders[hOffset + 2]
                    val brushCount = nativeBucketHeaders[hOffset + 3]
                    val eraserStart = nativeBucketHeaders[hOffset + 4]
                    val brushStart = nativeBucketHeaders[hOffset + 5]
                    if (alphaLock && brushCount == 0) continue
                    val tile = if (alphaLock) {
                        val existing = targetTileMap.getExistingTile(tx, ty)
                        if (existing == null || !existing.hasContent) continue
                        existing
                    } else {
                        reusableAffectedTiles[resolvedIdx++]
                    }

                    if (brushCount > 0) {
                        tile.hasContent = true
                    }

                    // 1. Eraser dabs (explicitly disabled when layer alpha is locked)
                    if (eraserCount > 0 && !alphaLock) {
                        tile.bindFboDirect()
                        if (dabShader.usesFramebufferFetch) {
                            GLES30.glDisable(GLES30.GL_BLEND)
                        } else {
                            GLES30.glEnable(GLES30.GL_BLEND)
                            GLES30.glBlendEquation(GLES30.GL_FUNC_ADD)
                            GLES30.glBlendFunc(GLES30.GL_ZERO, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                        }

                        dabShader.beginBatch(tileOrthoMatrix)
                        for (k in 0 until eraserCount) {
                            val slot = nativeDabIndices[eraserStart + k]
                            val localX = ringBuffer.getXBySlot(slot) - (tx * tileSize)
                            val localY = ringBuffer.getYBySlot(slot) - (ty * tileSize)
                            val radius = ringBuffer.getRadiusBySlot(slot)
                            tile.changes.includeDab(localX, localY, radius)
                            dabShader.renderDabFast(
                                centerX = localX,
                                centerY = localY,
                                radius = radius,
                                colorRgb = 0,
                                alpha = ringBuffer.getAlphaBySlot(slot),
                                hardness = ringBuffer.getHardnessBySlot(slot),
                                brushMode = ringBuffer.getBrushModeBySlot(slot),
                                pressure = ringBuffer.getPressureBySlot(slot),
                                worldOffsetX = tx * tileSize,
                                worldOffsetY = ty * tileSize,
                                isEraser = true,
                                flow = ringBuffer.getFlowBySlot(slot)
                            )
                        }
                        dabShader.endBatch()
                        if (dabShader.usesFramebufferFetch) {
                            GLES30.glEnable(GLES30.GL_BLEND)
                        }
                    }

                    // 2. Brush dabs (accumulated in scratchFboId before single-pass compositing)
                    if (brushCount > 0) {
                        val isWetOrMultiplyStroke = dabShader.wetness > 0.005f || dabShader.multiply > 0.005f
                        val firstSlot = nativeDabIndices[brushStart]
                        val isPaintStroke = (ringBuffer.getBrushModeBySlot(firstSlot) and 0xff) == 2
                        val useSelfMultiplyMrt = dabShader.multiply > 0.005f && dabShader.usesMrtFetch && dabShader.wetness <= 0.005f
                        val usePaintHeightMrt = isPaintStroke && !useSelfMultiplyMrt && dabShader.impasto > 0.005f && dabShader.usesPaintMrtFetch
                        val tileEnvelopeMode = when {
                            isPaintStroke && !useSelfMultiplyMrt -> DabShader.ENVELOPE_PAINT_FLOW
                            isWetOrMultiplyStroke -> DabShader.ENVELOPE_MAX
                            else -> DabShader.ENVELOPE_NORMAL
                        }

                        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, scratchFboId)
                        GLES30.glViewport(0, 0, TileCoord.TILE_SIZE, TileCoord.TILE_SIZE)
                        when {
                            useSelfMultiplyMrt -> GLES30.glDrawBuffers(3, drawBuffers3, 0)
                            usePaintHeightMrt -> GLES30.glDrawBuffers(2, drawBuffers2, 0)
                            else -> GLES30.glDrawBuffers(1, drawBuffers1, 0)
                        }
                        // Only clear attachments read by this stroke's accumulation shader.
                        GLES30.glClearColor(0f, 0f, 0f, 0f)
                        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

                        if (dabShader.usesFramebufferFetch) {
                            GLES30.glDisable(GLES30.GL_BLEND)
                        } else if (tileEnvelopeMode == DabShader.ENVELOPE_MAX) {
                            GLES30.glEnable(GLES30.GL_BLEND)
                            GLES30.glBlendEquation(GLES30.GL_MAX)
                            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
                        } else {
                            GLES30.glEnable(GLES30.GL_BLEND)
                            GLES30.glBlendEquation(GLES30.GL_FUNC_ADD)
                            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                        }

                        dabShader.beginBatch(
                            tileOrthoMatrix,
                            useMaxEnvelope = isWetOrMultiplyStroke,
                            useSelfMultiplyMrt = useSelfMultiplyMrt,
                            usePaintHeightMrt = usePaintHeightMrt,
                            envelopeMode = tileEnvelopeMode
                        )
                        for (k in 0 until brushCount) {
                            val slot = nativeDabIndices[brushStart + k]
                            val localX = ringBuffer.getXBySlot(slot) - (tx * tileSize)
                            val localY = ringBuffer.getYBySlot(slot) - (ty * tileSize)
                            val radius = ringBuffer.getRadiusBySlot(slot)
                            tile.changes.includeDab(localX, localY, radius)
                            dabShader.renderDabFast(
                                centerX = localX,
                                centerY = localY,
                                radius = radius,
                                colorRgb = ringBuffer.getColorRgbBySlot(slot),
                                alpha = ringBuffer.getAlphaBySlot(slot),
                                hardness = ringBuffer.getHardnessBySlot(slot),
                                brushMode = ringBuffer.getBrushModeBySlot(slot),
                                pressure = ringBuffer.getPressureBySlot(slot),
                                worldOffsetX = tx * tileSize,
                                worldOffsetY = ty * tileSize,
                                isEraser = false,
                                flow = ringBuffer.getFlowBySlot(slot),
                                arcLength = ringBuffer.getArcLengthBySlot(slot),
                                skipFactor = ringBuffer.getSkipFactorBySlot(slot),
                                poolFactor = ringBuffer.getPoolFactorBySlot(slot),
                                dirX = ringBuffer.getDirXBySlot(slot),
                                dirY = ringBuffer.getDirYBySlot(slot)
                            )
                        }
                        dabShader.endBatch()
                        if (useSelfMultiplyMrt || usePaintHeightMrt) {
                            GLES30.glDrawBuffers(1, drawBuffers1, 0)
                        }
                        GLES30.glBlendEquation(GLES30.GL_FUNC_ADD)
                        if (dabShader.usesFramebufferFetch) {
                            GLES30.glEnable(GLES30.GL_BLEND)
                        }

                        tile.bindFboDirect()
                        val damage = tile.changes
                        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
                        GLES30.glScissor(damage.left, damage.bottom, damage.width, damage.height)
                        strokeCompositeShader.render(
                            strokeTextureId = scratchTextureId,
                            wetness = dabShader.wetness,
                            multiply = dabShader.multiply,
                            colorMix = dabShader.colorMix,
                            impasto = dabShader.impasto,
                            heightTextureId = if (usePaintHeightMrt) scratchBaseTexId else 0,
                            alphaLock = alphaLock
                        )
                        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                    }
                }
            }
        }
    }

    fun stampRingDabsIntoTiles(
        targetTileMap: TileMap,
        ringBuffer: NativeDabRingBuffer,
        startIndex: Int,
        count: Int,
        onTilesResolved: ((List<RasterTile>) -> Unit)? = null
    ) {
        stampRingDabsIntoTiles(targetTileMap, ringBuffer, startIndex.toLong(), count, onTilesResolved)
    }

    fun captureThumbnail(
        layer: Layer,
        visibleBounds: WorldRect,
        restoreFboId: Int,
        restoreWidth: Int,
        restoreHeight: Int,
        clipBaseLayer: Layer? = null,
        clipBaseOpacity: Float = 1.0f
    ): Bitmap? {
        return thumbnailRenderer.captureLayerThumbnail(
            layer = layer,
            visibleBounds = visibleBounds,
            drawTiles = { tiles, matrix, alpha -> blitTiles(tiles, matrix, alpha, useMinFilter = true) },
            restoreFboId = restoreFboId,
            restoreWidth = restoreWidth,
            restoreHeight = restoreHeight,
            clipBaseLayer = clipBaseLayer,
            clipBaseOpacity = clipBaseOpacity
        )
    }

    /**
     * Samples pixel color at world coordinate (worldX, worldY).
     */
    fun pickColorAt(
        layers: List<Layer>,
        worldX: Float,
        worldY: Float,
        backgroundColorRgb: Int,
        groups: Map<Long, app.goodboy13.milton.core.layer.LayerGroup> = emptyMap()
    ): Int {
        val tileSize = TileCoord.TILE_SIZE.toFloat()
        val tx = floor(worldX / tileSize).toInt()
        val ty = floor(worldY / tileSize).toInt()
        val localX = (worldX - tx * tileSize).toInt().coerceIn(0, 511)
        val localY = (worldY - ty * tileSize).toInt().coerceIn(0, 511)
        val glY = 511 - localY

        var accColor = backgroundColorRgb
        val pixelBuf = pickPixelBuf

        for (i in layers.indices) {
            val layer = layers[i]
            var layerEffOp = app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(layer, groups)
            if (layerEffOp <= 0.001f) continue

            val clipBaseIdx = app.goodboy13.milton.core.layer.LayerCompositing.resolveBaseIndex(layers, i)
            if (clipBaseIdx != null) {
                val baseLayer = layers[clipBaseIdx]
                val baseEffOp = app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(baseLayer, groups)
                if (baseEffOp <= 0.001f) continue
                val baseTile = baseLayer.tileMap.getExistingTile(tx, ty) ?: continue
                if (!baseTile.isInitialized || !baseTile.hasContent) continue
                baseTile.bindFbo()
                pixelBuf.position(0)
                GLES30.glReadPixels(localX, glY, 1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixelBuf)
                baseTile.unbindFbo()
                pixelBuf.position(0)
                val baseA = ((pixelBuf.get(3).toInt() and 0xFF) / 255.0f) * baseEffOp
                if (baseA <= 0.001f) continue
                layerEffOp *= baseA
            }

            val tile = layer.tileMap.getExistingTile(tx, ty) ?: continue
            if (!tile.isInitialized || !tile.hasContent) continue

            tile.bindFbo()
            pixelBuf.position(0)
            GLES30.glReadPixels(localX, glY, 1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixelBuf)
            tile.unbindFbo()

            pixelBuf.position(0)
            val r = pixelBuf.get().toInt() and 0xFF
            val g = pixelBuf.get().toInt() and 0xFF
            val b = pixelBuf.get().toInt() and 0xFF
            val rawAlpha = pixelBuf.get().toInt() and 0xFF
            val a = (rawAlpha / 255.0f) * layerEffOp

            if (a > 0.001f) {
                val dr = Color.red(accColor)
                val dg = Color.green(accColor)
                val db = Color.blue(accColor)
                val outR = kotlin.math.round((dr * (1f - a) + r * a)).toInt().coerceIn(0, 255)
                val outG = kotlin.math.round((dg * (1f - a) + g * a)).toInt().coerceIn(0, 255)
                val outB = kotlin.math.round((db * (1f - a) + b * a)).toInt().coerceIn(0, 255)
                accColor = Color.rgb(outR, outG, outB)
            }
        }

        return accColor
    }

    /**
     * Renders visible canvas area offscreen into a Bitmap.
     */
    fun renderOffscreen(
        layers: List<Layer>,
        viewport: Viewport,
        backgroundColorRgb: Int,
        exportWidth: Int,
        exportHeight: Int,
        groups: Map<Long, app.goodboy13.milton.core.layer.LayerGroup> = emptyMap()
    ): Bitmap? {
        ensureGlInitialized()

        val fbos = IntArray(1)
        GLES30.glGenFramebuffers(1, fbos, 0)
        val fboId = fbos[0]

        val textures = IntArray(1)
        GLES30.glGenTextures(1, textures, 0)
        val texId = textures[0]

        try {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
                exportWidth, exportHeight, 0,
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
                Log.e(TAG, "Export FBO is incomplete: status=$status")
                return null
            }

            GLES30.glViewport(0, 0, exportWidth, exportHeight)
            val r = Color.red(backgroundColorRgb) / 255.0f
            val g = Color.green(backgroundColorRgb) / 255.0f
            val b = Color.blue(backgroundColorRgb) / 255.0f
            GLES30.glClearColor(r, g, b, 1.0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

            val screenW = viewport.screenWidth.toFloat()
            val screenH = viewport.screenHeight.toFloat()

            val exportMvp = FloatArray(16)
            if (viewport.nativePtr != 0L) {
                MiltonNative.viewportComputeFinalMvp(
                    viewport.nativePtr,
                    screenW,
                    screenH,
                    identityMatrix,
                    exportMvp
                )
            }

            val visibleBounds = viewport.getVisibleWorldBounds()
            val effectiveExportZoom = viewport.zoom * (exportWidth.toFloat() / screenW.coerceAtLeast(1f))
            val exportUseMinFilter = effectiveExportZoom < MIN_FILTER_ZOOM_THRESHOLD
            if (app.goodboy13.milton.core.layer.LayerCompositing.needsCompositeGroupPass(layers, groups)) {
                renderCompositeLayerRuns(
                    targetFboId = fboId,
                    width = exportWidth,
                    height = exportHeight,
                    layers = layers,
                    groups = groups,
                    visibleBounds = visibleBounds,
                    mvp = exportMvp,
                    selectionState = null,
                    useMinFilter = exportUseMinFilter,
                    ensureDiskTiles = true,
                    backgroundColorRgb = backgroundColorRgb
                )
            } else {
                val textureArrayId = GlTexturePool.textureArrayId
            val useArrayBlit = GlTexturePool.usesTextureArray && tileArrayBlitShader.isReady && textureArrayId != 0

            if (useArrayBlit) {
                tileArrayBlitShader.begin(exportMvp, true, textureArrayId, false, exportUseMinFilter)
                for (layer in layers) {
                    if (!layer.isVisible || layer.opacity <= 0.001f) continue
                    val visibleTiles = layer.tileMap.getVisibleTiles(visibleBounds, maxRestores = Int.MAX_VALUE)
                    if (visibleTiles.isEmpty()) continue

                    val batchTiles = mutableListOf<RasterTile>()
                    val fallbackTiles = mutableListOf<RasterTile>()
                    for (tile in visibleTiles) {
                        if (!tile.isInitialized && tile.isOnDisk) {
                            tile.ensureResident(layer.tileMap.cacheDir)
                        }
                        if (!tile.isInitialized || !tile.hasContent) continue
                        if (tile.sliceIndex >= 0) {
                            batchTiles.add(tile)
                        } else {
                            fallbackTiles.add(tile)
                        }
                    }

                    if (batchTiles.isNotEmpty()) {
                        tileArrayBlitShader.renderTilesBatch(batchTiles, layer.opacity, TileCoord.TILE_SIZE.toFloat())
                    }
                    if (fallbackTiles.isNotEmpty()) {
                        tileArrayBlitShader.end()
                        tileBlitShader.begin(exportMvp, true, backgroundColorRgb = 0, showBorders = false, useMinFilter = exportUseMinFilter)
                        tileBlitShader.setOpacity(layer.opacity)
                        for (tile in fallbackTiles) {
                            tileBlitShader.renderTile(
                                worldLeft = tile.coord.worldLeft,
                                worldTop = tile.coord.worldTop,
                                textureId = tile.textureId
                            )
                        }
                        tileBlitShader.end()
                        tileArrayBlitShader.begin(exportMvp, true, textureArrayId, false, exportUseMinFilter)
                    }
                }
                tileArrayBlitShader.end()
            } else {
                tileBlitShader.begin(exportMvp, flipY = true, backgroundColorRgb = backgroundColorRgb, showBorders = false, useMinFilter = exportUseMinFilter)
                for (layer in layers) {
                    if (!layer.isVisible || layer.opacity <= 0.001f) continue
                    val visibleTiles = layer.tileMap.getVisibleTiles(visibleBounds, maxRestores = Int.MAX_VALUE)
                    if (visibleTiles.isEmpty()) continue

                    tileBlitShader.setOpacity(layer.opacity)
                    for (tile in visibleTiles) {
                        if (!tile.isInitialized && tile.isOnDisk) {
                            tile.ensureResident(layer.tileMap.cacheDir)
                        }
                        if (tile.isInitialized && tile.hasContent) {
                            tileBlitShader.renderTile(
                                worldLeft = tile.coord.worldLeft,
                                worldTop = tile.coord.worldTop,
                                textureId = tile.textureId
                            )
                        }
                    }
                }
                tileBlitShader.end()
            }
            }

            val buf = ByteBuffer.allocateDirect(exportWidth * exportHeight * 4)
                .order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, exportWidth, exportHeight, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)

            val bitmap = Bitmap.createBitmap(exportWidth, exportHeight, Bitmap.Config.ARGB_8888)
            buf.position(0)
            bitmap.copyPixelsFromBuffer(buf)
            return bitmap
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            if (fboId != 0) {
                GLES30.glDeleteFramebuffers(1, fbos, 0)
            }
            if (texId != 0) {
                GLES30.glDeleteTextures(1, textures, 0)
            }
        }
    }

    /**
     * Captures a screen-space sub-rectangle into the timelapse PBO pipeline in upright coordinates.
     * Must be executed on the GL thread after layers are ready.
     */
    fun captureTimelapseSubRect(
        captureRect: app.goodboy13.milton.core.timelapse.CaptureRectPx,
        layers: List<Layer>,
        viewport: Viewport,
        backgroundColorRgb: Int,
        selectionState: app.goodboy13.milton.core.selection.SelectionState?,
        restoreFboId: Int,
        restoreWidth: Int,
        restoreHeight: Int,
        onFrameReady: (app.goodboy13.milton.core.timelapse.CapturedFramePixels) -> Unit,
        groups: Map<Long, app.goodboy13.milton.core.layer.LayerGroup> = emptyMap()
    ) {
        ensureGlInitialized()
        timelapseCapture.captureSubRect(
            captureRect = captureRect,
            layers = layers,
            viewport = viewport,
            backgroundColorRgb = backgroundColorRgb,
            selectionState = selectionState,
            tileBlitShader = tileBlitShader,
            tileArrayBlitShader = tileArrayBlitShader,
            patchBlitShader = patchBlitShader,
            restoreFboId = restoreFboId,
            restoreWidth = restoreWidth,
            restoreHeight = restoreHeight,
            onFrameReady = onFrameReady,
            groups = groups,
            clipMaskBlitShader = clipMaskBlitShader
        )
    }

    fun releaseGl() {
        smudgeRenderer.release()
        if (isGlInitialized) {
            val scratchTexs = intArrayOf(scratchTextureId, scratchBaseTexId, scratchStateTexId).filter { it != 0 }.toIntArray()
            if (scratchTexs.isNotEmpty()) {
                GLES30.glDeleteTextures(scratchTexs.size, scratchTexs, 0)
            }
            scratchTextureId = 0; scratchBaseTexId = 0; scratchStateTexId = 0
            if (scratchFboId != 0) {
                GLES30.glDeleteFramebuffers(1, intArrayOf(scratchFboId), 0)
                scratchFboId = 0
            }
            releaseLiveWetBuffers()
            strokeCompositeShader.releaseGl()
            liveWetCompositeShader.releaseGl()
            dabShader.releaseGl()
            tileBlitShader.releaseGl()
            tileArrayBlitShader.releaseGl()
            thumbnailRenderer.releaseGl()
            patchBlitShader.releaseGl()
            clipMaskBlitShader.releaseGl()
            clipGroupTargets.release()
            timelapseCapture.releaseGl()
            isGlInitialized = false
        }
    }
}
