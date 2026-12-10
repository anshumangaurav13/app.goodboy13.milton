package app.goodboy13.milton.core.selection

import android.graphics.Bitmap
import android.util.Log
import app.goodboy13.milton.core.constants.CanvasConstants
import app.goodboy13.milton.core.model.Vec2
import app.goodboy13.milton.core.model.WorldRect
import app.goodboy13.milton.core.native.MiltonNative
import app.goodboy13.milton.core.tile.RasterTile
import app.goodboy13.milton.core.tile.TileCoord
import app.goodboy13.milton.ui.MiltonCanvasView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import kotlin.math.floor
import kotlin.math.roundToInt

import android.opengl.GLES30
import android.opengl.GLUtils

data class TileSnapshot(
    val tx: Int,
    val ty: Int,
    val rawBytes: ByteArray
)

data class LayerPatch(
    val width: Int,
    val height: Int,
    val previewBitmap: Bitmap,
    val rgbaBytes: ByteArray? = null,
    var glTextureId: Int = 0
)

data class TransformSession(
    val polygon: List<Vec2>,
    val srcBounds: WorldRect,
    val targetLayerIds: Set<Long>,
    val originalTiles: Map<Long, List<TileSnapshot>>,
    val layerPatches: Map<Long, LayerPatch>,
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val scaleX: Float = 1.0f,
    val scaleY: Float = 1.0f,
    val rotationRad: Float = 0f,
    val pivotX: Float = srcBounds.centerX,
    val pivotY: Float = srcBounds.centerY,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val isImagePlacement: Boolean = false,
    val previousActiveLayerId: Long? = null,
    val initialRotationRad: Float = 0f
) {
    fun calculateDestBounds(): WorldRect {
        val out = FloatArray(4)
        MiltonNative.selectionCalculateDestBounds(
            srcBounds.left,
            srcBounds.top,
            srcBounds.right,
            srcBounds.bottom,
            scaleX,
            scaleY,
            rotationRad,
            translationX,
            translationY,
            pivotX,
            pivotY,
            flipH,
            flipV,
            out
        )
        return WorldRect(out[0], out[1], out[2], out[3])
    }
}

sealed interface SelectionState {
    object Idle : SelectionState
    data class DrawingLasso(val points: List<Vec2>) : SelectionState
    data class ActiveTransform(val session: TransformSession, val revision: Long = 0L) : SelectionState
    data class ActiveLiquify(val session: app.goodboy13.milton.core.liquify.LiquifySession, val revision: Long = 0L) : SelectionState
}

class SelectionTransformManager {
    companion object {
        private const val TAG = "SelectionTransform"

        fun deletePatchTextures(patches: Collection<LayerPatch>) {
            for (patch in patches) {
                if (patch.glTextureId != 0) {
                    GLES30.glDeleteTextures(1, intArrayOf(patch.glTextureId), 0)
                    patch.glTextureId = 0
                }
                if (!patch.previewBitmap.isRecycled) {
                    patch.previewBitmap.recycle()
                }
            }
        }
    }

    private val _state = MutableStateFlow<SelectionState>(SelectionState.Idle)
    val state: StateFlow<SelectionState> = _state.asStateFlow()

    private val lassoPoints = mutableListOf<Vec2>()

    fun setLiquifyState(session: app.goodboy13.milton.core.liquify.LiquifySession) {
        _state.value = SelectionState.ActiveLiquify(session)
    }

    fun updateLiquifySession(session: app.goodboy13.milton.core.liquify.LiquifySession) {
        _state.value = SelectionState.ActiveLiquify(session, System.nanoTime())
    }

    fun updateLiquifyRevision(session: app.goodboy13.milton.core.liquify.LiquifySession) {
        _state.value = SelectionState.ActiveLiquify(session, System.nanoTime())
    }

    fun clearState() {
        _state.value = SelectionState.Idle
    }

    fun startLasso(point: Vec2) {
        lassoPoints.clear()
        lassoPoints.add(point)
        _state.value = SelectionState.DrawingLasso(lassoPoints.toList())
    }

    fun addLassoPoint(point: Vec2) {
        val last = lassoPoints.lastOrNull()
        if (last == null || kotlin.math.hypot(point.x - last.x, point.y - last.y) >= CanvasConstants.LASSO_MIN_SAMPLE_DISTANCE) {
            lassoPoints.add(point)
            _state.value = SelectionState.DrawingLasso(lassoPoints.toList())
        }
    }

    fun finishLasso(canvasView: MiltonCanvasView, targetLayerIds: Set<Long>, forLiquify: Boolean = false) {
        if (lassoPoints.size < 3) {
            cancelLasso()
            return
        }

        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (pt in lassoPoints) {
            minX = minOf(minX, pt.x)
            maxX = maxOf(maxX, pt.x)
            minY = minOf(minY, pt.y)
            maxY = maxOf(maxY, pt.y)
        }

        val w = maxX - minX
        val h = maxY - minY
        if (w < CanvasConstants.MIN_SELECTION_DIMENSION || h < CanvasConstants.MIN_SELECTION_DIMENSION) {
            // Accidental small tap
            cancelLasso()
            return
        }

        val polygon = if (lassoPoints.size >= 4) {
            val px = FloatArray(lassoPoints.size) { lassoPoints[it].x }
            val py = FloatArray(lassoPoints.size) { lassoPoints[it].y }
            val interleaved = MiltonNative.selectionSimplifyAndSmooth(px, py, 1.5f, 1)
            if (interleaved.size >= 6) {
                val list = ArrayList<Vec2>(interleaved.size / 2)
                var i = 0
                while (i < interleaved.size) {
                    list.add(Vec2(interleaved[i], interleaved[i + 1]))
                    i += 2
                }
                list
            } else {
                lassoPoints.toList()
            }
        } else {
            lassoPoints.toList()
        }
        val srcBounds = if (forLiquify) {
            val pad = 64f
            val minTx = floor((minX - pad) / TileCoord.TILE_SIZE).toInt()
            val maxTx = floor((maxX + pad - 1f) / TileCoord.TILE_SIZE).toInt()
            val minTy = floor((minY - pad) / TileCoord.TILE_SIZE).toInt()
            val maxTy = floor((maxY + pad - 1f) / TileCoord.TILE_SIZE).toInt()
            WorldRect(
                minTx * TileCoord.TILE_SIZE.toFloat(),
                minTy * TileCoord.TILE_SIZE.toFloat(),
                (maxTx + 1) * TileCoord.TILE_SIZE.toFloat(),
                (maxTy + 1) * TileCoord.TILE_SIZE.toFloat()
            )
        } else {
            val bLeft = kotlin.math.floor(minX)
            val bTop = kotlin.math.floor(minY)
            val bRight = kotlin.math.ceil(maxX)
            val bBottom = kotlin.math.ceil(maxY)
            WorldRect(bLeft, bTop, bRight, bBottom)
        }

        // Capture patches and clear cutouts on GL thread
        canvasView.renderer.runOnGlThread {
            try {
                val targets = if (targetLayerIds.isEmpty()) {
                    setOf(canvasView.layerManager.activeLayerId)
                } else {
                    targetLayerIds
                }

                val allOriginalTiles = mutableMapOf<Long, List<TileSnapshot>>()
                val allPatches = mutableMapOf<Long, LayerPatch>()

                val pointsX = FloatArray(polygon.size) { polygon[it].x }
                val pointsY = FloatArray(polygon.size) { polygon[it].y }

                MiltonNative.selectionSessionBegin(
                    pointsX,
                    pointsY,
                    srcBounds.left,
                    srcBounds.top,
                    srcBounds.right,
                    srcBounds.bottom
                )

                val minTx = floor(srcBounds.left / TileCoord.TILE_SIZE).toInt()
                val maxTx = floor((srcBounds.right - 1f) / TileCoord.TILE_SIZE).toInt()
                val minTy = floor(srcBounds.top / TileCoord.TILE_SIZE).toInt()
                val maxTy = floor((srcBounds.bottom - 1f) / TileCoord.TILE_SIZE).toInt()

                for (layerId in targets) {
                    val layer = canvasView.layerManager.layers.find { it.id == layerId } ?: continue
                    val snapshots = mutableListOf<TileSnapshot>()

                    // Sparse query: only examine existing tiles with content intersecting bounds!
                    val candidateTiles = layer.tileMap.getAllTiles().filter { tile ->
                        tile.hasContent &&
                        tile.coord.tx in minTx..maxTx &&
                        tile.coord.ty in minTy..maxTy
                    }

                    for (tile in candidateTiles) {
                        tile.ensureResident(layer.tileMap.cacheDir)
                        val originalBytes = tile.readPixels()
                        val workingTile = originalBytes.clone()

                        val cut = MiltonNative.selectionSessionCutTile(
                            layerId,
                            tile.coord.tx,
                            tile.coord.ty,
                            workingTile,
                            forLiquify
                        )

                        if (cut) {
                            if (!forLiquify) {
                                tile.writePixels(workingTile)
                            }
                            snapshots.add(TileSnapshot(tile.coord.tx, tile.coord.ty, originalBytes))
                        }
                    }

                    // For Liquify, request full native resolution (up to 4096px) to eliminate blurriness and pixelation
                    val maxDim = if (forLiquify) CanvasConstants.MAX_PREVIEW_DIMENSION_LIQUIFY else CanvasConstants.MAX_PREVIEW_DIMENSION
                    val packed = MiltonNative.selectionSessionGetPreview(layerId, maxDim)

                    if (packed != null && packed.size >= 8) {
                        val buf = ByteBuffer.wrap(packed).order(java.nio.ByteOrder.BIG_ENDIAN)
                        val previewW = buf.int
                        val previewH = buf.int
                        val expectedLen = previewW * previewH * 4
                        if (packed.size >= 8 + expectedLen) {
                            val previewBitmap = Bitmap.createBitmap(previewW, previewH, Bitmap.Config.ARGB_8888)
                            buf.position(8)
                            previewBitmap.copyPixelsFromBuffer(buf)

                            // Upload to OpenGL texture directly on GL thread
                            val texIds = IntArray(1)
                            GLES30.glGenTextures(1, texIds, 0)
                            val texId = texIds[0]
                            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
                            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
                            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
                            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
                            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, previewBitmap, 0)
                            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)

                            allPatches[layerId] = LayerPatch(previewW, previewH, previewBitmap, glTextureId = texId)
                        }
                    }

                    if (snapshots.isNotEmpty()) {
                        allOriginalTiles[layerId] = snapshots
                    }
                }

                if (allOriginalTiles.isEmpty()) {
                    deletePatchTextures(allPatches.values)
                    if (MiltonNative.isLoaded) {
                        MiltonNative.selectionSessionEnd()
                    }
                    _state.value = SelectionState.Idle
                    return@runOnGlThread
                }

                if (forLiquify) {
                    val mesh = app.goodboy13.milton.core.liquify.LiquifyMesh(srcBounds, polygon)
                    val liquifySession = app.goodboy13.milton.core.liquify.LiquifySession(
                        polygon = polygon,
                        srcBounds = srcBounds,
                        targetLayerIds = targets,
                        originalTiles = allOriginalTiles,
                        layerPatches = allPatches,
                        mesh = mesh,
                        activeMode = canvasView.liquifyManager.currentMode,
                        brushSize = canvasView.liquifyManager.currentBrushSize,
                        brushStrength = canvasView.liquifyManager.currentBrushStrength,
                        showMeshGrid = canvasView.liquifyManager.showMeshGrid
                    )
                    _state.value = SelectionState.ActiveLiquify(liquifySession)
                } else {
                    val session = TransformSession(
                        polygon = polygon,
                        srcBounds = srcBounds,
                        targetLayerIds = targets,
                        originalTiles = allOriginalTiles,
                        layerPatches = allPatches
                    )
                    _state.value = SelectionState.ActiveTransform(session)
                }
                canvasView.post { canvasView.requestRedraw() }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start transform session", e)
                MiltonNative.selectionSessionEnd()
                _state.value = SelectionState.Idle
            }
        }
        canvasView.requestRedraw()
    }

    fun cancelLasso() {
        lassoPoints.clear()
        _state.value = SelectionState.Idle
    }

    fun startImagePlacement(
        canvasView: MiltonCanvasView,
        bitmap: Bitmap,
        layerName: String
    ): Boolean {
        if (!canvasView.layerManager.canAddLayer()) {
            bitmap.recycle()
            return false
        }

        // Cancel any lingering placement or transform session first
        if (_state.value is SelectionState.ActiveTransform) {
            cancelTransform(canvasView)
        } else if (_state.value is SelectionState.DrawingLasso) {
            cancelLasso()
        }

        canvasView.renderer.runOnGlThread {
            try {
                if (!canvasView.layerManager.canAddLayer()) {
                    bitmap.recycle()
                    return@runOnGlThread
                }

                val previousActiveId = canvasView.layerManager.activeLayerId
                val newLayer = canvasView.layerManager.addLayer(
                    name = layerName,
                    insertAboveActive = true
                )
                if (newLayer == null) {
                    bitmap.recycle()
                    return@runOnGlThread
                }

                val vp = canvasView.renderer.viewport
                val screenW = vp.screenWidth.toFloat().coerceAtLeast(100f)
                val screenH = vp.screenHeight.toFloat().coerceAtLeast(100f)
                val zoom = vp.zoom.coerceAtLeast(0.001f)
                val worldCenter = vp.screenToWorld(screenW * 0.5f, screenH * 0.5f)
                val fitWorldMax = 0.72f * minOf(screenW / zoom, screenH / zoom)
                val maxBmpSide = maxOf(bitmap.width, bitmap.height).coerceAtLeast(1).toFloat()
                val fitScale = fitWorldMax / maxBmpSide
                val halfW = (bitmap.width * fitScale) * 0.5f
                val halfH = (bitmap.height * fitScale) * 0.5f

                val srcBounds = WorldRect(
                    worldCenter.x - halfW,
                    worldCenter.y - halfH,
                    worldCenter.x + halfW,
                    worldCenter.y + halfH
                )
                val polygon = listOf(
                    Vec2(srcBounds.left, srcBounds.top),
                    Vec2(srcBounds.right, srcBounds.top),
                    Vec2(srcBounds.right, srcBounds.bottom),
                    Vec2(srcBounds.left, srcBounds.bottom)
                )

                val texIds = IntArray(1)
                GLES30.glGenTextures(1, texIds, 0)
                val texId = texIds[0]
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)

                val uprightRotRad = -Math.toRadians(vp.rotationDegrees.toDouble()).toFloat()
                val patch = LayerPatch(bitmap.width, bitmap.height, bitmap, glTextureId = texId)
                val session = TransformSession(
                    polygon = polygon,
                    srcBounds = srcBounds,
                    targetLayerIds = setOf(newLayer.id),
                    originalTiles = emptyMap(),
                    layerPatches = mapOf(newLayer.id to patch),
                    rotationRad = uprightRotRad,
                    isImagePlacement = true,
                    previousActiveLayerId = previousActiveId,
                    initialRotationRad = uprightRotRad
                )
                _state.value = SelectionState.ActiveTransform(session)
                canvasView.post { canvasView.requestRedraw() }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start image placement", e)
                if (!bitmap.isRecycled) bitmap.recycle()
                _state.value = SelectionState.Idle
            }
        }
        canvasView.requestRedraw()
        return true
    }

    fun cancelTransform(canvasView: MiltonCanvasView) {
        val current = _state.value
        if (current !is SelectionState.ActiveTransform) {
            _state.value = SelectionState.Idle
            return
        }

        val session = current.session
        canvasView.renderer.runOnGlThread {
            try {
                if (session.isImagePlacement) {
                    for (layerId in session.targetLayerIds) {
                        val layer = canvasView.layerManager.getLayer(layerId)
                        layer?.tileMap?.releaseAll()
                        canvasView.layerManager.removeLayer(layerId)
                    }
                    session.previousActiveLayerId?.let { prevId ->
                        canvasView.layerManager.selectLayer(prevId)
                    }
                } else {
                    // Restore all original tiles
                    for ((layerId, snapshots) in session.originalTiles) {
                        val layer = canvasView.layerManager.layers.find { it.id == layerId } ?: continue
                        for (snap in snapshots) {
                            val tile = layer.tileMap.getOrCreateTile(snap.tx, snap.ty)
                            tile.writePixels(snap.rawBytes)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error restoring tiles on cancel", e)
            } finally {
                deletePatchTextures(session.layerPatches.values)
                if (!session.isImagePlacement) {
                    MiltonNative.selectionSessionEnd()
                }
                _state.value = SelectionState.Idle
                canvasView.post { canvasView.requestRedraw() }
            }
        }
        canvasView.requestRedraw()
    }

    fun commitTransform(canvasView: MiltonCanvasView) {
        val current = _state.value
        if (current !is SelectionState.ActiveTransform) {
            _state.value = SelectionState.Idle
            return
        }

        val session = current.session
        canvasView.renderer.runOnGlThread {
            try {
                if (session.isImagePlacement) {
                    commitImagePlacement(canvasView, session)
                } else {
                    val affectedLayers = mutableListOf<Pair<Long, app.goodboy13.milton.core.tile.TileMap>>()
                    for (layerId in session.targetLayerIds) {
                        val layer = canvasView.layerManager.layers.find { it.id == layerId } ?: continue

                        // Register original source tiles into UndoManager
                        val origSnapshots = session.originalTiles[layerId] ?: emptyList()
                        for (snap in origSnapshots) {
                            canvasView.renderer.undoManager.registerPreModifiedTile(
                                layerId,
                                TileCoord(snap.tx, snap.ty),
                                snap.rawBytes
                            )
                        }

                        val affectedCoords = MiltonNative.selectionSessionGetAffectedDestTiles(
                            layerId,
                            session.scaleX,
                            session.scaleY,
                            session.rotationRad,
                            session.translationX,
                            session.translationY,
                            session.pivotX,
                            session.pivotY,
                            session.flipH,
                            session.flipV
                        ) ?: IntArray(0)

                        for (i in 0 until affectedCoords.size step 2) {
                            val tx = affectedCoords[i]
                            val ty = affectedCoords[i + 1]
                            val tile = layer.tileMap.getOrCreateTile(tx, ty)
                            tile.ensureResident(layer.tileMap.cacheDir)
                            val curBytes = tile.readPixels()

                            // Register pre-blit destination tile state if not already registered
                            canvasView.renderer.undoManager.registerPreModifiedTile(
                                layerId,
                                TileCoord(tx, ty),
                                if (tile.isInitialized && tile.hasContent) curBytes.clone() else null
                            )

                            val modified = MiltonNative.selectionSessionBlitToTile(
                                layerId,
                                tx,
                                ty,
                                curBytes,
                                session.scaleX,
                                session.scaleY,
                                session.rotationRad,
                                session.translationX,
                                session.translationY,
                                session.pivotX,
                                session.pivotY,
                                session.flipH,
                                session.flipV
                            )

                            if (modified) {
                                tile.writePixels(curBytes)
                            }
                        }

                        affectedLayers.add(layerId to layer.tileMap)
                    }

                    if (affectedLayers.isNotEmpty()) {
                        canvasView.renderer.undoManager.commitMultiLayerStroke(affectedLayers)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error committing transform", e)
            } finally {
                deletePatchTextures(session.layerPatches.values)
                if (!session.isImagePlacement) {
                    MiltonNative.selectionSessionEnd()
                }
                _state.value = SelectionState.Idle
                canvasView.post { canvasView.requestRedraw() }
            }
        }
        canvasView.requestRedraw()
    }

    private fun commitImagePlacement(canvasView: MiltonCanvasView, session: TransformSession) {
        val layerId = session.targetLayerIds.firstOrNull() ?: return
        val layer = canvasView.layerManager.getLayer(layerId) ?: return
        val patch = session.layerPatches[layerId] ?: return

        val storageIndex = canvasView.layerManager.layers.indexOf(layer)
        val activeBefore = session.previousActiveLayerId ?: layerId
        canvasView.renderer.undoManager.pushAddLayer(
            layerId = layer.id,
            name = layer.name,
            opacity = layer.opacity,
            isVisible = layer.isVisible,
            storageIndex = storageIndex,
            activeLayerIdBefore = activeBefore
        )

        val destBounds = session.calculateDestBounds()
        val tileSize = TileCoord.TILE_SIZE.toFloat()
        val minTx = floor(destBounds.left / tileSize).toInt()
        val maxTx = floor((destBounds.right - 0.001f) / tileSize).toInt()
        val minTy = floor(destBounds.top / tileSize).toInt()
        val maxTy = floor((destBounds.bottom - 0.001f) / tileSize).toInt()

        val candidateTiles = mutableListOf<RasterTile>()
        for (ty in minTy..maxTy) {
            for (tx in minTx..maxTx) {
                val tile = layer.tileMap.getOrCreateTile(tx, ty)
                tile.ensureResident(layer.tileMap.cacheDir)
                candidateTiles.add(tile)
            }
        }

        if (candidateTiles.isNotEmpty()) {
            canvasView.renderer.sceneRenderer.patchBlitShader.bakeTransformPatchIntoTiles(
                session = session,
                patch = patch,
                tiles = candidateTiles
            )
            var hasAnyContent = false
            for (tile in candidateTiles) {
                var tileHasAlpha = false
                app.goodboy13.milton.core.memory.DirectBufferPool.useBuffer { directBuf ->
                    tile.readPixelsDirect(directBuf)
                    val totalBytes = TileCoord.TILE_SIZE * TileCoord.TILE_SIZE * 4
                    var idx = 3
                    while (idx < totalBytes) {
                        if (directBuf.get(idx) != 0.toByte()) {
                            tileHasAlpha = true
                            break
                        }
                        idx += 4
                    }
                }
                if (tileHasAlpha) {
                    tile.hasContent = true
                    hasAnyContent = true
                    canvasView.renderer.undoManager.registerPreModifiedTile(layer.id, tile.coord, null)
                } else {
                    tile.hasContent = false
                }
            }
            if (hasAnyContent) {
                canvasView.renderer.undoManager.commitMultiLayerStroke(listOf(layer.id to layer.tileMap))
            }
        }

        val visibleBounds = canvasView.renderer.viewport.getVisibleWorldBounds()
        val thumb = canvasView.renderer.sceneRenderer.captureThumbnail(
            layer = layer,
            visibleBounds = visibleBounds,
            restoreFboId = 0,
            restoreWidth = canvasView.width.coerceAtLeast(1),
            restoreHeight = canvasView.height.coerceAtLeast(1)
        )
        canvasView.layerManager.updateLayerThumbnail(layer.id, thumb)
        canvasView.layerManager.notifyThumbnailsChanged()
    }

    fun updateTransform(
        translationX: Float? = null,
        translationY: Float? = null,
        scaleX: Float? = null,
        scaleY: Float? = null,
        rotationRad: Float? = null,
        flipH: Boolean? = null,
        flipV: Boolean? = null
    ) {
        val current = _state.value as? SelectionState.ActiveTransform ?: return
        val s = current.session
        val newSession = s.copy(
            translationX = translationX ?: s.translationX,
            translationY = translationY ?: s.translationY,
            scaleX = scaleX ?: s.scaleX,
            scaleY = scaleY ?: s.scaleY,
            rotationRad = rotationRad ?: s.rotationRad,
            flipH = flipH ?: s.flipH,
            flipV = flipV ?: s.flipV
        )
        _state.value = SelectionState.ActiveTransform(newSession, current.revision + 1)
    }

    fun resetSessionTransform() {
        val current = _state.value as? SelectionState.ActiveTransform ?: return
        val s = current.session
        val newSession = s.copy(
            translationX = 0f,
            translationY = 0f,
            scaleX = 1f,
            scaleY = 1f,
            rotationRad = s.initialRotationRad,
            flipH = false,
            flipV = false
        )
        _state.value = SelectionState.ActiveTransform(newSession, current.revision + 1)
    }
}
