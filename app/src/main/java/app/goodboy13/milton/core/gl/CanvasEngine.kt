package app.goodboy13.milton.core.gl

import android.graphics.Bitmap
import android.util.Log
import androidx.graphics.lowlatency.BufferInfo
import app.goodboy13.milton.core.brush.BrushDab
import app.goodboy13.milton.core.history.DeleteLayerCommand
import app.goodboy13.milton.core.history.HistoryTransactionState
import app.goodboy13.milton.core.history.TileDelta
import app.goodboy13.milton.core.history.UndoManager
import app.goodboy13.milton.core.layer.LayerManager
import app.goodboy13.milton.core.memory.NativeDabRingBuffer
import app.goodboy13.milton.core.tile.RasterTile
import app.goodboy13.milton.core.tile.TileCoord
import app.goodboy13.milton.core.viewport.Viewport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Formal phases for stroke execution, front-buffer rendering, and tile FBO commitment.
 */
sealed interface StrokeCommitPhase {
    object Idle : StrokeCommitPhase
    object FrontBufferStreaming : StrokeCommitPhase
    object PendingCommit : StrokeCommitPhase
    data class Stamping(val batchCount: Int) : StrokeCommitPhase
    object Committed : StrokeCommitPhase
}

/**
 * Domain engine coordinating canvas business logic, layer management, undo history,
 * stroke commitments, and render commands sent to [GlSceneRenderer].
 * Stroke processing pipeline is governed by an explicit [StrokeCommitPhase] state machine.
 */
class CanvasEngine(
    val layerManager: LayerManager = LayerManager(),
    val viewport: Viewport = Viewport(),
    val undoManager: UndoManager = UndoManager(),
    val sceneRenderer: GlSceneRenderer = GlSceneRenderer()
) {
    companion object {
        private const val TAG = "CanvasEngine"
    }

    var commitPhase: StrokeCommitPhase = StrokeCommitPhase.Idle
        private set

    data class UndoRedoState(
        val canUndo: Boolean = false,
        val canRedo: Boolean = false
    )

    private val _undoRedoState = MutableStateFlow(UndoRedoState())
    val undoRedoState: StateFlow<UndoRedoState> = _undoRedoState.asStateFlow()

    init {
        undoManager.onStateChangedListener = {
            _undoRedoState.value = UndoRedoState(
                canUndo = undoManager.canUndo,
                canRedo = undoManager.canRedo
            )
        }
    }

    val commandQueue = GlCommandQueue()
    private var smudge: SmudgeStroke? = null

    var onLayerThumbnailUpdated: ((layerId: Long, bitmap: Bitmap?) -> Unit)? = null
    var onColorPicked: ((Int) -> Unit)? = null
    var onTimelapseFrameReady: ((app.goodboy13.milton.core.timelapse.CapturedFramePixels) -> Unit)? = null
    var onTimelapsePboPending: (() -> Unit)? = null
    @Volatile
    var activeTimelapseCaptureRect: app.goodboy13.milton.core.timelapse.CaptureRectPx? = null
    private val pendingTimelapseCaptureRect = java.util.concurrent.atomic.AtomicReference<app.goodboy13.milton.core.timelapse.CaptureRectPx?>(null)
    private val pendingTimelapsePboDrain = AtomicBoolean(false)
    var isThumbnailCaptureEnabled: Boolean = true
    @Volatile
    var isLayersPanelVisible: Boolean = true
        private set
    var onRequestProgressiveRedraw: (() -> Unit)? = null
    var selectionManager: app.goodboy13.milton.core.selection.SelectionTransformManager? = null

    private val pendingStrokeFinished = AtomicBoolean(false)
    private val pendingTrimBudget = AtomicBoolean(false)
    private val pendingDirtyThumbnailCapture = AtomicBoolean(false)

    fun setLayersPanelVisible(visible: Boolean) {
        val wasVisible = isLayersPanelVisible
        isLayersPanelVisible = visible
        if (visible && !wasVisible && layerManager.layers.any { it.isThumbnailDirty }) {
            pendingDirtyThumbnailCapture.set(true)
        }
    }

    fun requestDirtyThumbnailCapture() {
        if (layerManager.layers.any { it.isThumbnailDirty }) {
            pendingDirtyThumbnailCapture.set(true)
        }
    }
    private val dabsToCommit = mutableListOf<BrushDab>()
    private val ringDabsToCommit = mutableListOf<GlRenderCommand.SubmitRingDabs>()
    private val syncFenceCallbacks = mutableListOf<() -> Unit>()

    fun enqueueCommand(command: GlRenderCommand) {
        commandQueue.enqueue(command)
    }

    fun setGrainParams(type: Int, scale: Float, depth: Float, rotationDeg: Float = 0.0f) {
        sceneRenderer.setGrainParams(type, scale, depth, rotationDeg)
    }

    fun setPhysicalParams(particleNoise: Float, minDensity: Float, maxDensity: Float) {
        sceneRenderer.setPhysicalParams(particleNoise, minDensity, maxDensity)
    }

    fun setWetness(wetness: Float) {
        sceneRenderer.setWetness(wetness)
    }

    fun setMultiply(multiply: Float) {
        sceneRenderer.setMultiply(multiply)
    }

    fun setPaperBite(paperBite: Float) {
        sceneRenderer.setPaperBite(paperBite)
    }

    fun setColorMix(colorMix: Float) {
        sceneRenderer.setColorMix(colorMix)
    }

    fun setImpasto(impasto: Float) {
        sceneRenderer.setImpasto(impasto)
    }

    fun clear() {
        smudge = null
        commandQueue.clear()
        dabsToCommit.clear()
        ringDabsToCommit.clear()
        commitPhase = StrokeCommitPhase.Idle
    }

    /**
     * Executes front-buffer immediate overlay rendering for low-latency stroke dabs.
     */
    fun renderFrontBuffer(
        dabs: List<BrushDab>,
        bufferInfo: BufferInfo,
        transform: FloatArray
    ) {
        sceneRenderer.ensureGlInitialized()
        if (dabs.isEmpty()) return

        val activeLayer = layerManager.activeLayer
        if (!activeLayer.isVisible || activeLayer.opacity <= 0.001f) return

        commitPhase = StrokeCommitPhase.FrontBufferStreaming
        sceneRenderer.renderFrontBufferDabs(
            dabs = dabs,
            activeLayerOpacity = activeLayer.opacity,
            bufferInfo = bufferInfo,
            transform = transform,
            viewport = viewport
        )
    }

    /**
     * Zero-allocation front-buffer immediate overlay rendering directly from [NativeDabRingBuffer].
     */
    fun renderFrontBuffer(
        ringBuffer: NativeDabRingBuffer,
        startHead: Long,
        count: Int,
        bufferInfo: BufferInfo,
        transform: FloatArray,
        backgroundColorRgb: Int = 0xFFFFFFFF.toInt(),
        strokeId: Long = 0L,
        prediction: StrokePrediction? = null
    ) {
        sceneRenderer.ensureGlInitialized()
        if (count <= 0 && prediction == null && !sceneRenderer.hasPendingPredictionClear()) return

        val activeLayer = layerManager.activeLayer
        val allLayers = layerManager.layers
        val groups = layerManager.groupsMap
        val activeEffOp = app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(activeLayer, groups)
        if (activeEffOp <= 0.001f) return

        val activeIdx = allLayers.indexOfFirst { it.id == activeLayer.id }
        val clipBaseIdx = if (activeIdx >= 0) {
            app.goodboy13.milton.core.layer.LayerCompositing.resolveBaseIndex(allLayers, activeIdx)
        } else null
        if (clipBaseIdx != null &&
            app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(allLayers[clipBaseIdx], groups) <= 0.001f
        ) {
            return
        }

        commitPhase = StrokeCommitPhase.FrontBufferStreaming
        val isEraser = if (count > 0) ringBuffer.isEraser(startHead) else false
        if (isEraser && activeLayer.isAlphaLocked) return
        val isPaintStroke = count > 0 && (ringBuffer.getBrushMode(startHead) and 0xff) == 2
        val activePart = if (activeIdx >= 0) {
            app.goodboy13.milton.core.layer.LayerCompositing.partitionForLiveLayer(
                allLayers.map { it.isClippingMask },
                activeIdx
            )
        } else null
        val isClipRunMember = activePart is app.goodboy13.milton.core.layer.LayerCompositing.LiveClipPartition.ClipBase ||
            activePart is app.goodboy13.milton.core.layer.LayerCompositing.LiveClipPartition.ClipMask
        val hasVisibleAboveLayers = when (activePart) {
            null -> false
            is app.goodboy13.milton.core.layer.LayerCompositing.LiveClipPartition.Standalone ->
                app.goodboy13.milton.core.layer.LayerCompositing.hasVisibleOutput(
                    activePart.aboveIndices.map { allLayers[it] },
                    groups
                )
            is app.goodboy13.milton.core.layer.LayerCompositing.LiveClipPartition.ClipBase ->
                activePart.clippedAboveIndices.any {
                    app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(allLayers[it], groups) > 0.001f
                } || app.goodboy13.milton.core.layer.LayerCompositing.hasVisibleOutput(
                    activePart.aboveIndices.map { allLayers[it] },
                    groups
                )
            is app.goodboy13.milton.core.layer.LayerCompositing.LiveClipPartition.ClipMask ->
                activePart.runAboveIndices.any {
                    app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(allLayers[it], groups) > 0.001f
                } || app.goodboy13.milton.core.layer.LayerCompositing.hasVisibleOutput(
                    activePart.aboveIndices.map { allLayers[it] },
                    groups
                )
        }
        val useLiveComposite = !isEraser && (
            activeLayer.isAlphaLocked ||
                activeLayer.isClippingMask ||
                isClipRunMember ||
                isPaintStroke ||
                sceneRenderer.dabShader.wetness > 0.005f ||
                sceneRenderer.dabShader.multiply > 0.005f ||
                sceneRenderer.dabShader.colorMix > 0.005f ||
                sceneRenderer.dabShader.impasto > 0.005f ||
                activeEffOp < 0.999f ||
                hasVisibleAboveLayers ||
                prediction != null ||
                sceneRenderer.hasPendingPredictionClear()
            )
        if (useLiveComposite) {
            sceneRenderer.renderLiveWetFrontBuffer(
                layers = layerManager.layers,
                activeLayer = activeLayer,
                backgroundColorRgb = backgroundColorRgb,
                strokeId = strokeId,
                ringBuffer = ringBuffer,
                startHead = startHead,
                count = count,
                bufferInfo = bufferInfo,
                transform = transform,
                viewport = viewport,
                selectionState = selectionManager?.state?.value,
                prediction = prediction,
                groups = layerManager.groupsMap
            )
        } else if (count > 0) {
            sceneRenderer.renderFrontBufferRingDabs(
                ringBuffer = ringBuffer,
                startHead = startHead,
                count = count,
                activeLayerOpacity = activeLayer.opacity,
                bufferInfo = bufferInfo,
                transform = transform,
                viewport = viewport
            )
        }
    }

    fun renderFrontBuffer(
        ringBuffer: NativeDabRingBuffer,
        startIndex: Int,
        count: Int,
        bufferInfo: BufferInfo,
        transform: FloatArray
    ) {
        renderFrontBuffer(ringBuffer, startIndex.toLong(), count, bufferInfo, transform)
    }

    /**
     * Drains command queue, stamps accumulated dabs, updates undo history,
     * clears and blits visible scene, captures thumbnails, and samples color.
     * Called strictly on the GL render thread during multi-buffered frames.
     */
    fun processFrame(
        bufferInfo: BufferInfo,
        transform: FloatArray,
        backgroundColorRgb: Int
    ) {
        sceneRenderer.ensureGlInitialized()

        var hadUndo = false
        var hadRedo = false
        var hadLayerMutation = false
        dabsToCommit.clear()
        ringDabsToCommit.clear()
        syncFenceCallbacks.clear()
        var isStrokeDone = false
        var smudgedLayerId = 0L
        var hasPickPoint = false
        var pickX = 0f
        var pickY = 0f

        // Drop references if the smudged layer was removed outside the command queue.
        smudge?.let { stroke ->
            if (layerManager.getLayer(stroke.layer.id) !== stroke.layer) {
                smudge = null
            }
        }
        // 1. Drain all pending commands in the queue
        while (!commandQueue.isEmpty()) {
            when (val cmd = commandQueue.poll() ?: break) {
                is GlRenderCommand.BeginSmudge -> {
                    smudge?.cancel()
                    smudge = null
                    if (layerManager.activeLayerId != cmd.layer.id || layerManager.getLayer(cmd.layer.id) !== cmd.layer) continue
                    // Finish any paint still queued from the previous contact before sampling it.
                    if (pendingStrokeFinished.getAndSet(false) || isStrokeDone ||
                        ringDabsToCommit.isNotEmpty() || dabsToCommit.isNotEmpty() ||
                        undoManager.transactionState is HistoryTransactionState.RecordingPreStroke
                    ) {
                        val prevLayerId = layerManager.activeLayerId
                        commitQueuedDabs(true)
                        ringDabsToCommit.clear()
                        dabsToCommit.clear()
                        isStrokeDone = false
                        markThumbnailDirty(prevLayerId)
                    }
                    smudge = SmudgeStroke(cmd, sceneRenderer.smudgeRenderer, undoManager)
                }
                is GlRenderCommand.MoveSmudge -> {
                    smudge?.let { stroke ->
                        if (layerManager.activeLayerId == stroke.layer.id) {
                            stroke.move(cmd)
                        }
                    }
                }
                is GlRenderCommand.EndSmudge -> {
                    val stroke = smudge ?: continue
                    smudge = null
                    if (layerManager.getLayer(stroke.layer.id) !== stroke.layer) continue
                    if (cmd.cancelled) {
                        stroke.cancel()
                    } else if (stroke.finish()) {
                        smudgedLayerId = stroke.layer.id
                        pendingTrimBudget.set(true)
                    }
                }
                is GlRenderCommand.ExecuteTask -> {
                    try {
                        cmd.action()
                    } catch (e: Exception) {
                        Log.e(TAG, "Error executing custom GL task", e)
                    }
                }
                is GlRenderCommand.Undo -> {
                    smudge?.cancel()
                    smudge = null
                    undoManager.undo(layerManager)
                    hadUndo = true
                }
                is GlRenderCommand.Redo -> {
                    smudge?.cancel()
                    smudge = null
                    undoManager.redo(layerManager)
                    hadRedo = true
                }
                is GlRenderCommand.SubmitDabs -> {
                    dabsToCommit.addAll(cmd.dabs)
                    if (cmd.isStrokeFinished) {
                        isStrokeDone = true
                    }
                }
                is GlRenderCommand.SubmitRingDabs -> {
                    ringDabsToCommit.add(cmd)
                    if (cmd.isStrokeFinished) {
                        isStrokeDone = true
                    }
                }
                is GlRenderCommand.PickColor -> {
                    hasPickPoint = true
                    pickX = cmd.worldX
                    pickY = cmd.worldY
                }
                is GlRenderCommand.TrimBudget -> {
                    pendingTrimBudget.set(true)
                }
                is GlRenderCommand.DeleteLayer -> {
                    if (smudge?.layer?.id == cmd.layerId) {
                        smudge?.cancel()
                        smudge = null
                    }
                    executeDeleteLayerInternal(cmd.layerId)
                    hadLayerMutation = true
                    cmd.onDone()
                }
                is GlRenderCommand.DuplicateLayer -> {
                    val dupId = executeDuplicateLayerInternal(cmd.layerId)
                    if (dupId != 0L) {
                        hadLayerMutation = true
                        layerManager.getLayer(dupId)?.isThumbnailDirty = true
                        if (isLayersPanelVisible) pendingDirtyThumbnailCapture.set(true)
                    }
                    cmd.onDone()
                }
                is GlRenderCommand.MergeDown -> {
                    val layers = layerManager.layers
                    val srcIdx = layers.indexOfFirst { it.id == cmd.layerId }
                    val targetIdBefore = if (srcIdx > 0) layers[srcIdx - 1].id else 0L
                    if (smudge?.layer?.id == cmd.layerId || (targetIdBefore != 0L && smudge?.layer?.id == targetIdBefore)) {
                        smudge?.cancel()
                        smudge = null
                    }
                    val targetId = executeMergeDownInternal(cmd.layerId)
                    if (targetId != 0L) {
                        hadUndo = true // trigger fresh thumbnail capture of merged target layer
                        hadLayerMutation = true
                    }
                    cmd.onDone()
                }
                is GlRenderCommand.ClearLayer -> {
                    if (smudge?.layer?.id == cmd.layerId) {
                        smudge?.cancel()
                        smudge = null
                    }
                    executeClearLayerInternal(cmd.layerId)
                    hadLayerMutation = true
                    cmd.onDone()
                }
                is GlRenderCommand.SyncFence -> {
                    syncFenceCallbacks.add(cmd.onReached)
                }
            }
        }

        if (pendingStrokeFinished.compareAndSet(true, false)) {
            isStrokeDone = true
        }

        smudge?.let { stroke ->
            if (layerManager.getLayer(stroke.layer.id) !== stroke.layer) {
                smudge = null
            } else if (layerManager.activeLayerId != stroke.layer.id) {
                smudge = null
                if (stroke.finish()) {
                    smudgedLayerId = stroke.layer.id
                    pendingTrimBudget.set(true)
                }
            } else {
                stroke.flush()
            }
        }
        var capturedLayerId = smudgedLayerId
        if (hadUndo || hadRedo || isStrokeDone) {
            capturedLayerId = layerManager.activeLayer.id
        }

        // 2. Commit coalesced dabs into active layer tile FBOs
        if (ringDabsToCommit.isNotEmpty() || dabsToCommit.isNotEmpty()) {
            capturedLayerId = layerManager.activeLayerId
        }
        commitQueuedDabs(isStrokeDone)
        isStrokeDone = isStrokeDone || smudgedLayerId != 0L

        // 3. Clear backbuffer
        sceneRenderer.clearScreen(bufferInfo, backgroundColorRgb)

        // 4. Blit layers
        val visibleBounds = viewport.getVisibleWorldBounds()
        val selState = selectionManager?.state?.value
        sceneRenderer.blitLayers(
            layers = layerManager.layers,
            visibleBounds = visibleBounds,
            backgroundColorRgb = backgroundColorRgb,
            bufferInfo = bufferInfo,
            transform = transform,
            viewport = viewport,
            selectionState = selState,
            nativeDoc = layerManager.nativeDoc,
            groups = layerManager.groupsMap
        )

        // Progressive streaming: if visible tiles on disk are pending restoration,
        // schedule next frame to progressively stream them in without stalling gestures.
        val hasPendingRestores = layerManager.hasPendingRestores
        if (hasPendingRestores) {
            onRequestProgressiveRedraw?.invoke()
        }

        // 4b. Timelapse screen-space PBO capture directly inside this commit frame.
        // Avoids scheduling extra renderMultiBufferedLayer frames during rapid strokes,
        // which otherwise interrupt GLFrontBufferedRenderer's active front buffer and flicker.
        val frameCb = onTimelapseFrameReady
        if (frameCb != null) {
            val explicitRect = pendingTimelapseCaptureRect.get()
            val activeRect = activeTimelapseCaptureRect
            val actionCommittedHere = hadUndo || hadRedo || isStrokeDone || hadLayerMutation
            val rectToCapture = explicitRect ?: if (actionCommittedHere) activeRect else null

            if (rectToCapture != null && !hasPendingRestores) {
                if (explicitRect != null) {
                    pendingTimelapseCaptureRect.compareAndSet(explicitRect, null)
                }
                pendingTimelapsePboDrain.set(false)
                sceneRenderer.captureTimelapseSubRect(
                    captureRect = rectToCapture,
                    layers = layerManager.layers,
                    viewport = viewport,
                    backgroundColorRgb = backgroundColorRgb,
                    selectionState = selState,
                    restoreFboId = bufferInfo.frameBufferId,
                    restoreWidth = bufferInfo.width,
                    restoreHeight = bufferInfo.height,
                    onFrameReady = frameCb,
                    groups = layerManager.groupsMap
                )
                // Ask ViewModel to schedule a single idle-only PBO drain (never mid-stroke).
                onTimelapsePboPending?.invoke()
            } else if (pendingTimelapsePboDrain.compareAndSet(true, false) && sceneRenderer.timelapseCapture.hasPendingPbo) {
                sceneRenderer.timelapseCapture.flushAllPending(frameCb)
            }
        }

        // 5. Capture thumbnail when stroke commits or on undo/redo (deferred while Layers drawer is closed)
        val shouldMarkDirty = capturedLayerId != 0L && (isStrokeDone || hadUndo || hadRedo)
        if (shouldMarkDirty) {
            markThumbnailDirty(capturedLayerId)
        }
        if (smudgedLayerId != 0L && smudgedLayerId != capturedLayerId) {
            markThumbnailDirty(smudgedLayerId)
        }

        if (isThumbnailCaptureEnabled && isLayersPanelVisible && !hasPendingRestores &&
            pendingDirtyThumbnailCapture.compareAndSet(true, false)
        ) {
            val allLayers = layerManager.layers
            val groupsMap = layerManager.groupsMap
            for (idx in allLayers.indices) {
                val layer = allLayers[idx]
                if (!layer.isThumbnailDirty) continue
                layer.isThumbnailDirty = false
                val baseIdx = app.goodboy13.milton.core.layer.LayerCompositing.resolveBaseIndex(allLayers, idx)
                val baseLayer = baseIdx?.let { allLayers[it] }
                val baseOpacity = baseLayer?.let {
                    app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(it, groupsMap)
                } ?: 1.0f
                val thumb = sceneRenderer.captureThumbnail(
                    layer = layer,
                    visibleBounds = visibleBounds,
                    restoreFboId = bufferInfo.frameBufferId,
                    restoreWidth = bufferInfo.width,
                    restoreHeight = bufferInfo.height,
                    clipBaseLayer = baseLayer,
                    clipBaseOpacity = baseOpacity
                )
                onLayerThumbnailUpdated?.invoke(layer.id, thumb)
            }
        }

        // 6. Eyedropper pixel sampling
        if (hasPickPoint) {
            val color = sceneRenderer.pickColorAt(
                layers = layerManager.layers,
                worldX = pickX,
                worldY = pickY,
                backgroundColorRgb = backgroundColorRgb,
                groups = layerManager.groupsMap
            )
            onColorPicked?.invoke(color)
        }

        // 7. Enforce VRAM tile memory budget (never evict tiles held by an active smudge stroke)
        if (smudge == null && pendingTrimBudget.compareAndSet(true, false)) {
            layerManager.trimAllToBudget(visibleBounds)
        }

        if (commitPhase is StrokeCommitPhase.Committed) {
            commitPhase = StrokeCommitPhase.Idle
        }

        if (syncFenceCallbacks.isNotEmpty()) {
            for (cb in syncFenceCallbacks) {
                try {
                    cb()
                } catch (e: Exception) {
                    Log.e(TAG, "Error invoking SyncFence callback", e)
                }
            }
            syncFenceCallbacks.clear()
        }
    }

    private fun markThumbnailDirty(layerId: Long) {
        if (!isThumbnailCaptureEnabled || layerId == 0L) return
        val allLayers = layerManager.layers
        val capIdx = allLayers.indexOfFirst { it.id == layerId }
        if (capIdx >= 0) {
            allLayers[capIdx].isThumbnailDirty = true
            for (cIdx in app.goodboy13.milton.core.layer.LayerCompositing.dependentClippedIndices(allLayers, capIdx)) {
                allLayers[cIdx].isThumbnailDirty = true
            }
        }
        if (isLayersPanelVisible) {
            pendingDirtyThumbnailCapture.set(true)
        }
    }

    private fun commitQueuedDabs(isStrokeDone: Boolean) {
        if (ringDabsToCommit.isNotEmpty()) {
            commitPhase = StrokeCommitPhase.Stamping(ringDabsToCommit.size)
            val activeLayer = layerManager.activeLayer

            // Coalesce contiguous ring buffer batches so the entire stroke ribbon is assembled
            // inside scratchFboId before StrokeCompositeShader runs once per tile (eliminates packet rings).
            var batchBuffer = ringDabsToCommit[0].ringBuffer
            var batchStart = ringDabsToCommit[0].startHead
            var batchCount = ringDabsToCommit[0].count

            for (i in 1 until ringDabsToCommit.size) {
                val cmd = ringDabsToCommit[i]
                if (cmd.ringBuffer === batchBuffer && cmd.startHead == batchStart + batchCount.toLong()) {
                    batchCount += cmd.count
                } else {
                    sceneRenderer.stampRingDabsIntoTiles(
                        targetTileMap = activeLayer.tileMap,
                        ringBuffer = batchBuffer,
                        startHead = batchStart,
                        count = batchCount,
                        onTilesResolved = { affectedTiles ->
                            undoManager.capturePreStrokeTiles(activeLayer.id, affectedTiles)
                        },
                        alphaLock = activeLayer.isAlphaLocked
                    )
                    batchBuffer = cmd.ringBuffer
                    batchStart = cmd.startHead
                    batchCount = cmd.count
                }
            }
            sceneRenderer.stampRingDabsIntoTiles(
                targetTileMap = activeLayer.tileMap,
                ringBuffer = batchBuffer,
                startHead = batchStart,
                count = batchCount,
                onTilesResolved = { affectedTiles ->
                    undoManager.capturePreStrokeTiles(activeLayer.id, affectedTiles)
                },
                alphaLock = activeLayer.isAlphaLocked
            )

            if (isStrokeDone) {
                commitPhase = StrokeCommitPhase.Committed
                undoManager.commitStroke(activeLayer.id, activeLayer.tileMap)
                pendingTrimBudget.set(true)
            }
        } else if (dabsToCommit.isNotEmpty()) {
            commitPhase = StrokeCommitPhase.Stamping(dabsToCommit.size)
            val activeLayer = layerManager.activeLayer

            sceneRenderer.stampDabsIntoTiles(
                targetTileMap = activeLayer.tileMap,
                dabs = dabsToCommit,
                onTilesResolved = { affectedTiles ->
                    undoManager.capturePreStrokeTiles(activeLayer.id, affectedTiles)
                },
                alphaLock = activeLayer.isAlphaLocked
            )

            if (isStrokeDone) {
                commitPhase = StrokeCommitPhase.Committed
                undoManager.commitStroke(activeLayer.id, activeLayer.tileMap)
                pendingTrimBudget.set(true)
            }
        } else if (isStrokeDone) {
            commitPhase = StrokeCommitPhase.Committed
            val activeLayer = layerManager.activeLayer
            undoManager.commitStroke(activeLayer.id, activeLayer.tileMap)
            pendingTrimBudget.set(true)
        }
    }

    private fun executeDuplicateLayerInternal(sourceLayerId: Long): Long {
        if (!layerManager.canAddLayer()) return 0L
        val src = layerManager.getLayer(sourceLayerId) ?: return 0L
        val activeBefore = layerManager.activeLayerId
        val srcTiles = src.tileMap.getAllTiles().filter { it.hasContent }
        val dup = layerManager.duplicateLayerMetadataOnly(sourceLayerId) ?: return 0L
        val storageIdx = layerManager.layers.indexOf(dup)
        val snapshot = mutableMapOf<TileCoord, ByteArray>()
        val autosaveDeltas = mutableListOf<TileDelta>()
        for (srcTile in srcTiles) {
            srcTile.ensureResident(src.tileMap.cacheDir)
            val raw = srcTile.readPixels()
            val dstTile = dup.tileMap.getOrCreateTile(srcTile.coord.tx, srcTile.coord.ty)
            dstTile.ensureResident(dup.tileMap.cacheDir)
            dstTile.writePixels(raw)
            dstTile.hasContent = true
            val compressed = UndoManager.compress(raw)
            snapshot[srcTile.coord] = compressed
            autosaveDeltas.add(TileDelta(dup.id, srcTile.coord, null, compressed))
        }
        undoManager.pushDuplicateLayer(
            layerId = dup.id,
            name = dup.name,
            opacity = dup.opacity,
            isVisible = dup.isVisible,
            storageIndex = storageIdx,
            activeLayerIdBefore = activeBefore,
            isAlphaLocked = dup.isAlphaLocked,
            isClippingMask = dup.isClippingMask,
            groupId = dup.groupId,
            tilesSnapshot = snapshot
        )
        if (autosaveDeltas.isNotEmpty()) {
            undoManager.onTilesCommittedListener?.invoke(autosaveDeltas)
        }
        return dup.id
    }

    private fun executeDeleteLayerInternal(layerId: Long) {
        if (!layerManager.canDeleteLayer()) return
        val layer = layerManager.getLayer(layerId) ?: return
        val storageIndex = layerManager.layers.indexOf(layer)
        val name = layer.name
        val opacity = layer.opacity
        val isVisible = layer.isVisible
        val activeBefore = layerManager.activeLayerId
        val thumbnail = layer.thumbnailBitmap

        val tilesSnapshot = mutableMapOf<TileCoord, ByteArray>()
        val tiles = layer.tileMap.getAllTiles()
        for (tile in tiles) {
            if (tile.hasContent) {
                tile.ensureResident(layer.tileMap.cacheDir)
                val raw = tile.readPixels()
                tilesSnapshot[tile.coord] = UndoManager.compress(raw)
            }
        }

        layer.tileMap.releaseAll()
        layerManager.removeLayer(layerId)

        undoManager.pushDeleteLayer(
            layerId = layerId,
            name = name,
            opacity = opacity,
            isVisible = isVisible,
            storageIndex = storageIndex,
            activeLayerIdBefore = activeBefore,
            tilesSnapshot = tilesSnapshot,
            isAlphaLocked = layer.isAlphaLocked,
            isClippingMask = layer.isClippingMask,
            groupId = layer.groupId
        )

        val clearedDeltas = tilesSnapshot.map { (coord, _) ->
            TileDelta(layerId, coord, null, null)
        }
        undoManager.onTilesCommittedListener?.invoke(clearedDeltas)
    }

    private fun executeClearLayerInternal(layerId: Long) {
        val layer = layerManager.getLayer(layerId) ?: return
        val tiles = layer.tileMap.getAllTiles().filter { it.hasContent }
        if (tiles.isEmpty()) return

        val deltas = mutableListOf<TileDelta>()
        for (tile in tiles) {
            tile.ensureResident(layer.tileMap.cacheDir)
            val beforeBytes = tile.readPixels()
            val beforeCompressed = UndoManager.compress(beforeBytes)
            tile.clear()
            tile.deleteDiskSwap(layer.tileMap.cacheDir)
            deltas.add(TileDelta(layerId, tile.coord, beforeCompressed, null))
        }

        layer.thumbnailBitmap = null
        val allLayers = layerManager.layers
        val clearedIdx = allLayers.indexOfFirst { it.id == layerId }
        if (clearedIdx >= 0) {
            for (cIdx in app.goodboy13.milton.core.layer.LayerCompositing.dependentClippedIndices(allLayers, clearedIdx)) {
                allLayers[cIdx].thumbnailBitmap = null
            }
        }
        layerManager.notifyThumbnailsChanged()

        undoManager.pushStroke(deltas)
        undoManager.onTilesCommittedListener?.invoke(deltas)
    }

    private fun executeMergeDownInternal(sourceLayerId: Long): Long {
        val layers = layerManager.layers
        val sourceIdx = layers.indexOfFirst { it.id == sourceLayerId }
        if (sourceIdx <= 0) return 0L

        val sourceLayer = layers[sourceIdx]
        val targetLayer = layers[sourceIdx - 1]
        val activeBefore = layerManager.activeLayerId
        val effSrcOpacity = if (sourceLayer.isVisible) sourceLayer.opacity else 0f
        val effDstOpacity = if (targetLayer.isVisible) targetLayer.opacity else 0f

        val sourceTilesSnapshot = mutableMapOf<TileCoord, ByteArray>()
        val sourceTileMap = mutableMapOf<TileCoord, app.goodboy13.milton.core.tile.RasterTile>()
        for (tile in sourceLayer.tileMap.getAllTiles()) {
            if (tile.hasContent) {
                tile.ensureResident(sourceLayer.tileMap.cacheDir)
                sourceTileMap[tile.coord] = tile
                sourceTilesSnapshot[tile.coord] = UndoManager.compress(tile.readPixels())
            }
        }

        val targetTileMap = targetLayer.tileMap.getAllTiles()
            .filter { it.hasContent }
            .associateBy { it.coord }

        val allCoords = (sourceTileMap.keys + targetTileMap.keys)
        val targetDeltas = mutableListOf<TileDelta>()
        val autosaveDeltas = mutableListOf<TileDelta>()

        for (coord in allCoords) {
            val srcTile = sourceTileMap[coord]
            val dstTile = targetTileMap[coord]

            // Optimization: target-only tile at full opacity & visibility doesn't change pixels
            if (srcTile == null && effDstOpacity >= 0.9999f) continue

            val beforeCompressed = if (dstTile != null) {
                dstTile.ensureResident(targetLayer.tileMap.cacheDir)
                UndoManager.compress(dstTile.readPixels())
            } else {
                null
            }

            if (effSrcOpacity <= 0f && effDstOpacity <= 0f) {
                if (dstTile != null) {
                    dstTile.clear()
                    dstTile.deleteDiskSwap(targetLayer.tileMap.cacheDir)
                    val delta = TileDelta(targetLayer.id, coord, beforeCompressed, null)
                    targetDeltas.add(delta)
                    autosaveDeltas.add(delta)
                }
                continue
            }

            val mergedTile = targetLayer.tileMap.getOrCreateTile(coord.tx, coord.ty)
            mergedTile.ensureResident(targetLayer.tileMap.cacheDir)

            app.goodboy13.milton.core.memory.DirectBufferPool.useBuffer { dstBuf ->
                if (dstTile != null) {
                    mergedTile.readPixelsDirect(dstBuf)
                } else {
                    dstBuf.clear()
                    while (dstBuf.hasRemaining()) dstBuf.putInt(0)
                    dstBuf.rewind()
                }

                app.goodboy13.milton.core.memory.DirectBufferPool.useBuffer { srcBuf ->
                    if (srcTile != null) {
                        srcTile.readPixelsDirect(srcBuf)
                    } else {
                        srcBuf.clear()
                        while (srcBuf.hasRemaining()) srcBuf.putInt(0)
                        srcBuf.rewind()
                    }
                    if (sourceLayer.isClippingMask && !targetLayer.isClippingMask) {
                        val dstBytes = ByteArray(TileCoord.TILE_SIZE * TileCoord.TILE_SIZE * 4)
                        val srcBytes = ByteArray(TileCoord.TILE_SIZE * TileCoord.TILE_SIZE * 4)
                        dstBuf.rewind(); dstBuf.get(dstBytes); dstBuf.rewind()
                        srcBuf.rewind(); srcBuf.get(srcBytes); srcBuf.rewind()
                        app.goodboy13.milton.core.layer.LayerCompositing.compositePremulSrcAtop(
                            dstBytes, srcBytes, effDstOpacity, effSrcOpacity
                        )
                        dstBuf.clear(); dstBuf.put(dstBytes); dstBuf.rewind()
                    } else {
                        app.goodboy13.milton.core.native.MiltonNative.compositeTileOverDirect(
                            dstBuf,
                            srcBuf,
                            effDstOpacity,
                            effSrcOpacity
                        )
                    }
                }

                mergedTile.writePixelsDirect(dstBuf)
                mergedTile.hasContent = true
                val afterCompressed = UndoManager.compress(dstBuf)
                val delta = TileDelta(targetLayer.id, coord, beforeCompressed, afterCompressed)
                targetDeltas.add(delta)
                autosaveDeltas.add(delta)
            }
        }

        val targetOpacityBefore = targetLayer.opacity
        val targetVisibleBefore = targetLayer.isVisible

        // Bake effective opacity into merged pixels cleanly
        layerManager.setLayerOpacity(targetLayer.id, 1.0f)
        layerManager.setLayerVisibility(targetLayer.id, true)
        sourceLayer.tileMap.releaseAll()
        layerManager.removeLayer(sourceLayerId)
        layerManager.selectLayer(targetLayer.id)

        undoManager.pushMergeDown(
            sourceLayerId = sourceLayerId,
            sourceName = sourceLayer.name,
            sourceOpacity = sourceLayer.opacity,
            sourceIsVisible = sourceLayer.isVisible,
            sourceStorageIndex = sourceIdx,
            sourceTilesSnapshot = sourceTilesSnapshot,
            targetLayerId = targetLayer.id,
            targetOpacityBefore = targetOpacityBefore,
            targetIsVisibleBefore = targetVisibleBefore,
            activeLayerIdBefore = activeBefore,
            targetDeltas = targetDeltas,
            sourceIsAlphaLocked = sourceLayer.isAlphaLocked,
            sourceIsClippingMask = sourceLayer.isClippingMask,
            sourceGroupId = sourceLayer.groupId
        )

        for ((coord, _) in sourceTilesSnapshot) {
            autosaveDeltas.add(TileDelta(sourceLayerId, coord, null, null))
        }
        if (autosaveDeltas.isNotEmpty()) {
            undoManager.onTilesCommittedListener?.invoke(autosaveDeltas)
        }
        return targetLayer.id
    }

    fun markStrokeFinished() {
        pendingStrokeFinished.set(true)
        commitPhase = StrokeCommitPhase.PendingCommit
    }

    fun requestTrimBudget() {
        pendingTrimBudget.set(true)
    }

    fun requestTimelapseCapture(rect: app.goodboy13.milton.core.timelapse.CaptureRectPx) {
        pendingTimelapseCaptureRect.set(rect)
    }

    fun cancelPendingTimelapseCapture() {
        pendingTimelapseCaptureRect.set(null)
        pendingTimelapsePboDrain.set(false)
    }

    fun requestTimelapsePboDrain() {
        if (sceneRenderer.timelapseCapture.hasPendingPbo) {
            pendingTimelapsePboDrain.set(true)
        }
    }

    fun flushPendingTimelapsePbo() {
        val cb = onTimelapseFrameReady ?: return
        sceneRenderer.timelapseCapture.flushAllPending(cb)
    }
}
