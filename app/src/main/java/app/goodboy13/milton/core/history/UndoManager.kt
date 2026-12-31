package app.goodboy13.milton.core.history

import android.opengl.GLES30
import app.goodboy13.milton.core.layer.LayerManager
import app.goodboy13.milton.core.memory.DirectBufferPool
import app.goodboy13.milton.core.native.MiltonNative
import app.goodboy13.milton.core.tile.RasterTile
import app.goodboy13.milton.core.tile.TileCoord
import app.goodboy13.milton.core.tile.TileMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.util.ArrayDeque

/**
 * Tile delta entry containing compressed RGBA pixel snapshots.
 * If pixelData is null, the tile was uninitialized/empty prior to the stroke.
 */
class TileDelta(
    val layerId: Long = 1L,
    val coord: TileCoord,
    val beforeCompressed: ByteArray?,
    val afterCompressed: ByteArray? = null,
    val minX: Int = 0,
    val minY: Int = 0,
    val patchWidth: Int = TileCoord.TILE_SIZE,
    val patchHeight: Int = TileCoord.TILE_SIZE,
    var fullAfterForAutosave: ByteArray? = null
) {
    val isSubTile: Boolean get() = patchWidth < TileCoord.TILE_SIZE || patchHeight < TileCoord.TILE_SIZE
    val forAutosaveCompressed: ByteArray? get() = fullAfterForAutosave ?: (if (!isSubTile) afterCompressed else null)
}

/**
 * Base sealed interface for undoable actions on the canvas.
 */
sealed interface UndoCommand

/**
 * An undo record for layer creation, preserving the created layer ID, its metadata,
 * its storage index, and the active layer ID prior to creation.
 */
class AddLayerCommand(
    val layerId: Long,
    val layerName: String,
    val layerOpacity: Float,
    val layerIsVisible: Boolean,
    val storageIndex: Int,
    val activeLayerIdBefore: Long
) : UndoCommand

/**
 * An undo record for layer deletion, preserving layer metadata and tile snapshots.
 */
class DeleteLayerCommand(
    val layerId: Long,
    val layerName: String,
    val layerOpacity: Float,
    val layerIsVisible: Boolean,
    val storageIndex: Int,
    val activeLayerIdBefore: Long,
    val tilesSnapshot: Map<TileCoord, ByteArray>,
    val thumbnailBitmap: android.graphics.Bitmap? = null
) : UndoCommand

/**
 * High-performance, memory-efficient undo/redo manager for the infinite raster canvas.
 * Powered 100% by native off-heap history (milton_core::history) with zero GC object churn.
 */
data class UndoWorkItem(
    val layerId: Long,
    val coord: TileCoord,
    val beforeRaw: ByteArray?,
    val afterRaw: ByteArray?
)

/**
 * Formal states for undo/redo transaction capture and asynchronous compression.
 */
sealed interface HistoryTransactionState {
    object Idle : HistoryTransactionState
    data class RecordingPreStroke(val capturedTileCount: Int) : HistoryTransactionState
    data class BackgroundCompressing(val workItemCount: Int) : HistoryTransactionState
}

class UndoManager(val maxHistorySize: Int = 30) {

    private var nativeHistoryPtr: Long = 0L
    private val snapshots = TileSnapshots()
    internal val readbackBytes get() = snapshots.bytesRead
    internal fun discardSnapshots() = snapshots.clear()

    var transactionState: HistoryTransactionState = HistoryTransactionState.Idle
        private set

    init {
        check(MiltonNative.isLoaded) { "MiltonNative core library must be loaded for UndoManager" }
        nativeHistoryPtr = MiltonNative.createHistoryManager(maxHistorySize)
        check(nativeHistoryPtr != 0L) { "Failed to create native HistoryManager" }
    }

    fun release() {
        discardSnapshots()
        if (nativeHistoryPtr != 0L) {
            MiltonNative.destroyHistoryManager(nativeHistoryPtr)
            nativeHistoryPtr = 0L
        }
    }

    protected fun finalize() {
        release()
    }

    private val lock = Any()

    // Dedicated background coroutine scope for asynchronous tile delta compression
    private val undoScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    @Volatile
    private var activeCommitJob: Job? = null

    suspend fun awaitPendingCommits() {
        activeCommitJob?.join()
    }

    // Tiles touched in the currently active stroke before stamping:
    private val pendingPreStrokeRaw = mutableMapOf<Pair<Long, TileCoord>, ByteArray?>()
    // Alpha lock, clipping mask, and group flags recorded alongside deleted/merged layers.
    private val layerAlphaLocks = HashMap<Long, Boolean>()
    private val layerClippingMasks = HashMap<Long, Boolean>()
    private val layerGroupIds = HashMap<Long, Long?>()
    private val duplicatedLayerTiles = HashMap<Long, Map<TileCoord, ByteArray>>()

    private enum class HistoryEntryKind { NATIVE, GROUP_META }
    private val undoTimeline = ArrayDeque<HistoryEntryKind>()
    private val redoTimeline = ArrayDeque<HistoryEntryKind>()
    private val groupUndoStack = ArrayDeque<Pair<LayerManager.GroupMetadataSnapshot, LayerManager.GroupMetadataSnapshot>>()
    private val groupRedoStack = ArrayDeque<Pair<LayerManager.GroupMetadataSnapshot, LayerManager.GroupMetadataSnapshot>>()

    private fun recordNativePush() {
        synchronized(lock) {
            undoTimeline.addLast(HistoryEntryKind.NATIVE)
            redoTimeline.clear()
            groupRedoStack.clear()
        }
    }

    fun pushGroupChange(
        before: LayerManager.GroupMetadataSnapshot,
        after: LayerManager.GroupMetadataSnapshot
    ) {
        synchronized(lock) {
            undoTimeline.addLast(HistoryEntryKind.GROUP_META)
            groupUndoStack.addLast(before to after)
            redoTimeline.clear()
            groupRedoStack.clear()
        }
        onStateChangedListener?.invoke()
    }

    var onStateChangedListener: (() -> Unit)? = null
    var onTilesCommittedListener: ((List<TileDelta>) -> Unit)? = null

    val canUndo: Boolean get() = (nativeHistoryPtr != 0L && MiltonNative.historyCanUndo(nativeHistoryPtr)) || synchronized(lock) { groupUndoStack.isNotEmpty() }
    val canRedo: Boolean get() = (nativeHistoryPtr != 0L && MiltonNative.historyCanRedo(nativeHistoryPtr)) || synchronized(lock) { groupRedoStack.isNotEmpty() }
    val nativeMemoryBytes: Long get() = if (nativeHistoryPtr != 0L) MiltonNative.historyTotalMemoryBytes(nativeHistoryPtr) else 0L

    /**
     * Call before stamping stroke dabs to snapshot pre-stroke state of affected tiles.
     * Operates via fast DirectBufferPool memory transfer without in-stroke CPU compression stalls.
     */
    fun capturePreStrokeTiles(layerId: Long, tiles: Collection<RasterTile>) {
        val prevFbo = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING, prevFbo, 0)
        try {
            for (tile in tiles) {
                val key = layerId to tile.coord
                if (pendingPreStrokeRaw.containsKey(key)) {
                    continue
                }
                if (tile.isInitialized && tile.hasContent) {
                    pendingPreStrokeRaw[key] = snapshots.before(tile)
                } else {
                    pendingPreStrokeRaw[key] = null
                }
            }
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, prevFbo[0])
        }
        if (pendingPreStrokeRaw.isNotEmpty()) {
            transactionState = HistoryTransactionState.RecordingPreStroke(pendingPreStrokeRaw.size)
        }
    }

    fun capturePreStrokeTiles(tiles: Collection<RasterTile>) {
        capturePreStrokeTiles(1L, tiles)
    }

    /**
     * Explicitly registers a tile's pre-modification raw bytes for undo tracking (e.g. before cut/transform).
     */
    fun registerPreModifiedTile(layerId: Long, coord: TileCoord, rawBytes: ByteArray?) {
        val key = layerId to coord
        if (!pendingPreStrokeRaw.containsKey(key)) {
            pendingPreStrokeRaw[key] = rawBytes
            transactionState = HistoryTransactionState.RecordingPreStroke(pendingPreStrokeRaw.size)
        }
    }

    /**
     * Clears all pending pre-stroke snapshots.
     */
    fun clearPending() {
        pendingPreStrokeRaw.clear()
        transactionState = HistoryTransactionState.Idle
    }

    /**
     * Finalizes stroke commits asynchronously.
     * Fast pixel readback occurs on the GL thread (~1ms per tile), and heavy dirty-rect computation
     * and compression run on a background thread.
     * Prevents the GL render thread from ever hanging when pen is lifted.
     */
    fun commitMultiLayerStroke(layers: Collection<Pair<Long, TileMap>>) {
        if (pendingPreStrokeRaw.isEmpty()) return

        val layerMap = layers.associate { it.first to it.second }
        val workItems = ArrayList<UndoWorkItem>(pendingPreStrokeRaw.size)

        // Step 1: Read all "after" pixels quickly on the GL thread
        val prevFbo = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING, prevFbo, 0)
        try {
            for ((key, beforeRaw) in pendingPreStrokeRaw) {
                val (entryLayerId, coord) = key
                val tileMap = layerMap[entryLayerId] ?: continue
                val tile = tileMap.getExistingTile(coord.tx, coord.ty)
                val afterRaw = if (tile != null && tile.isInitialized && tile.hasContent) {
                    snapshots.after(tile, beforeRaw)
                } else {
                    null
                }
                workItems.add(UndoWorkItem(entryLayerId, coord, beforeRaw, afterRaw))
            }
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, prevFbo[0])
        }
        pendingPreStrokeRaw.clear()

        if (workItems.isEmpty()) {
            transactionState = HistoryTransactionState.Idle
            return
        }

        transactionState = HistoryTransactionState.BackgroundCompressing(workItems.size)
        val prevJob = activeCommitJob
        activeCommitJob = undoScope.launch(Dispatchers.Default) {
            prevJob?.join()
            val deltas = mutableListOf<TileDelta>()

            for (item in workItems) {
                val beforeRaw = item.beforeRaw
                val afterRaw = item.afterRaw

                if (beforeRaw != null && afterRaw != null) {
                    val dirtyRect = MiltonNative.computeDirtyRect(beforeRaw, afterRaw)

                    if (dirtyRect != null && dirtyRect.size == 4 && dirtyRect[2] > 0 && dirtyRect[3] > 0) {
                        val minX = dirtyRect[0]
                        val minY = dirtyRect[1]
                        val width = dirtyRect[2]
                        val height = dirtyRect[3]

                        val beforePatch = MiltonNative.createSubTilePatch(beforeRaw, minX, minY, width, height)
                        val afterPatch = MiltonNative.createSubTilePatch(afterRaw, minX, minY, width, height)
                        val fullAfter = compress(afterRaw)
                        deltas.add(
                            TileDelta(
                                layerId = item.layerId,
                                coord = item.coord,
                                beforeCompressed = beforePatch,
                                afterCompressed = afterPatch,
                                minX = minX,
                                minY = minY,
                                patchWidth = width,
                                patchHeight = height,
                                fullAfterForAutosave = fullAfter
                            )
                        )
                    } else {
                        val beforeFull = compress(beforeRaw)
                        val afterFull = compress(afterRaw)
                        deltas.add(
                            TileDelta(
                                layerId = item.layerId,
                                coord = item.coord,
                                beforeCompressed = beforeFull,
                                afterCompressed = afterFull,
                                fullAfterForAutosave = afterFull
                            )
                        )
                    }
                } else if (beforeRaw == null && afterRaw != null) {
                    val fullAfter = compress(afterRaw)
                    deltas.add(
                        TileDelta(
                            layerId = item.layerId,
                            coord = item.coord,
                            beforeCompressed = null,
                            afterCompressed = fullAfter,
                            fullAfterForAutosave = fullAfter
                        )
                    )
                } else if (beforeRaw != null && afterRaw == null) {
                    val fullBefore = compress(beforeRaw)
                    deltas.add(
                        TileDelta(
                            layerId = item.layerId,
                            coord = item.coord,
                            beforeCompressed = fullBefore,
                            afterCompressed = null,
                            fullAfterForAutosave = null
                        )
                    )
                }
            }

            if (deltas.isNotEmpty()) {
                pushStroke(deltas)
                onTilesCommittedListener?.invoke(deltas)
                for (d in deltas) {
                    d.fullAfterForAutosave = null
                }
            }
            transactionState = HistoryTransactionState.Idle
        }
    }

    /**
     * Pushes a completed stroke (list of tile deltas) directly into native off-heap history.
     */
    fun pushStroke(deltas: List<TileDelta>) {
        if (deltas.isEmpty()) return
        if (nativeHistoryPtr != 0L) {
            for (i in deltas.indices) {
                val d = deltas[i]
                MiltonNative.historyPushTileDelta(
                    nativeHistoryPtr,
                    isStartOfCommand = (i == 0),
                    layerId = d.layerId,
                    tx = d.coord.tx,
                    ty = d.coord.ty,
                    minX = d.minX,
                    minY = d.minY,
                    width = d.patchWidth,
                    height = d.patchHeight,
                    beforePatch = d.beforeCompressed,
                    afterPatch = d.afterCompressed
                )
            }
            recordNativePush()
        }
        onStateChangedListener?.invoke()
    }

    fun commitStroke(layerId: Long, tileMap: TileMap) {
        commitMultiLayerStroke(listOf(layerId to tileMap))
    }

    fun commitStroke(tileMap: TileMap) {
        commitStroke(1L, tileMap)
    }

    fun pushDuplicateLayer(
        layerId: Long,
        name: String,
        opacity: Float,
        isVisible: Boolean,
        storageIndex: Int,
        activeLayerIdBefore: Long,
        isAlphaLocked: Boolean,
        isClippingMask: Boolean,
        groupId: Long?,
        tilesSnapshot: Map<TileCoord, ByteArray>
    ) {
        layerAlphaLocks[layerId] = isAlphaLocked
        layerClippingMasks[layerId] = isClippingMask
        layerGroupIds[layerId] = groupId
        duplicatedLayerTiles[layerId] = tilesSnapshot
        pushAddLayer(layerId, name, opacity, isVisible, storageIndex, activeLayerIdBefore)
    }

    fun pushAddLayer(
        layerId: Long,
        name: String,
        opacity: Float,
        isVisible: Boolean,
        storageIndex: Int,
        activeLayerIdBefore: Long
    ) {
        if (nativeHistoryPtr != 0L) {
            MiltonNative.historyPushAddLayer(
                nativeHistoryPtr,
                layerId,
                name,
                opacity,
                isVisible,
                storageIndex,
                activeLayerIdBefore
            )
            recordNativePush()
        }
        onStateChangedListener?.invoke()
    }

    fun pushDeleteLayer(
        layerId: Long,
        name: String,
        opacity: Float,
        isVisible: Boolean,
        storageIndex: Int,
        activeLayerIdBefore: Long,
        tilesSnapshot: Map<TileCoord, ByteArray>,
        isAlphaLocked: Boolean = false,
        isClippingMask: Boolean = false,
        groupId: Long? = null
    ) {
        layerAlphaLocks[layerId] = isAlphaLocked
        layerClippingMasks[layerId] = isClippingMask
        layerGroupIds[layerId] = groupId
        if (nativeHistoryPtr != 0L) {
            MiltonNative.historyPushDeleteLayer(
                nativeHistoryPtr,
                layerId,
                name,
                opacity,
                isVisible,
                storageIndex,
                activeLayerIdBefore
            )
            for ((coord, bytes) in tilesSnapshot) {
                MiltonNative.historyAppendDeleteLayerTile(
                    nativeHistoryPtr,
                    coord.tx,
                    coord.ty,
                    bytes
                )
            }
            recordNativePush()
        }
        onStateChangedListener?.invoke()
    }

    /**
     * Records an atomic Merge Down operation: source layer snapshot + target layer tile deltas
     * and pre-merge opacity/visibility state.
     */
    fun pushMergeDown(
        sourceLayerId: Long,
        sourceName: String,
        sourceOpacity: Float,
        sourceIsVisible: Boolean,
        sourceStorageIndex: Int,
        sourceTilesSnapshot: Map<TileCoord, ByteArray>,
        targetLayerId: Long,
        targetOpacityBefore: Float,
        targetIsVisibleBefore: Boolean,
        activeLayerIdBefore: Long,
        targetDeltas: List<TileDelta>,
        sourceIsAlphaLocked: Boolean = false,
        sourceIsClippingMask: Boolean = false,
        sourceGroupId: Long? = null
    ) {
        layerAlphaLocks[sourceLayerId] = sourceIsAlphaLocked
        layerClippingMasks[sourceLayerId] = sourceIsClippingMask
        layerGroupIds[sourceLayerId] = sourceGroupId
        if (nativeHistoryPtr != 0L) {
            MiltonNative.historyPushMergeDown(
                nativeHistoryPtr,
                sourceLayerId,
                sourceName,
                sourceOpacity,
                sourceIsVisible,
                sourceStorageIndex,
                targetLayerId,
                targetOpacityBefore,
                targetIsVisibleBefore,
                activeLayerIdBefore
            )
            for ((coord, bytes) in sourceTilesSnapshot) {
                MiltonNative.historyAppendDeleteLayerTile(
                    nativeHistoryPtr,
                    coord.tx,
                    coord.ty,
                    bytes
                )
            }
            for (delta in targetDeltas) {
                MiltonNative.historyAppendMergeDownTargetDelta(
                    nativeHistoryPtr,
                    delta.layerId,
                    delta.coord.tx,
                    delta.coord.ty,
                    delta.minX,
                    delta.minY,
                    delta.patchWidth,
                    delta.patchHeight,
                    delta.beforeCompressed,
                    delta.afterCompressed
                )
            }
            recordNativePush()
        }
        onStateChangedListener?.invoke()
    }

    private fun applyLayerTileDeltas(
        layerManager: LayerManager,
        count: Int,
        isUndo: Boolean
    ): List<TileDelta> {
        val meta = IntArray(8)
        val layerIdBuf = LongArray(1)
        val deltasForAutosave = mutableListOf<TileDelta>()

        for (i in 0 until count) {
            val ok = if (isUndo) {
                MiltonNative.historyGetUndoDeltaMetadata(nativeHistoryPtr, i, meta, layerIdBuf)
            } else {
                MiltonNative.historyGetRedoDeltaMetadata(nativeHistoryPtr, i, meta, layerIdBuf)
            }
            if (!ok) continue

            val layerId = layerIdBuf[0]
            val tx = meta[0]
            val ty = meta[1]
            val layer = layerManager.getLayer(layerId) ?: continue
            val tile = layer.tileMap.getOrCreateTile(tx, ty)
            tile.ensureResident(layer.tileMap.cacheDir)
            DirectBufferPool.useBuffer { directBuf ->
                tile.readPixelsDirect(directBuf)
                val hasContent = if (isUndo) {
                    MiltonNative.historyApplyUndoTileDirect(nativeHistoryPtr, i, directBuf)
                } else {
                    MiltonNative.historyApplyRedoTileDirect(nativeHistoryPtr, i, directBuf)
                }
                if (hasContent) {
                    tile.writePixelsDirect(directBuf)
                    tile.hasContent = true
                    val autosaveBytes = compress(directBuf)
                    deltasForAutosave.add(TileDelta(layerId, TileCoord(tx, ty), null, autosaveBytes))
                } else {
                    tile.clear()
                    tile.deleteDiskSwap(layer.tileMap.cacheDir)
                    deltasForAutosave.add(TileDelta(layerId, TileCoord(tx, ty), null, null))
                }
            }
        }
        return deltasForAutosave
    }

    @Deprecated("Use native pushAddLayer or pushDeleteLayer directly")
    fun pushCustomCommand(command: UndoCommand) {
        when (command) {
            is AddLayerCommand -> pushAddLayer(
                command.layerId,
                command.layerName,
                command.layerOpacity,
                command.layerIsVisible,
                command.storageIndex,
                command.activeLayerIdBefore
            )
            is DeleteLayerCommand -> pushDeleteLayer(
                command.layerId,
                command.layerName,
                command.layerOpacity,
                command.layerIsVisible,
                command.storageIndex,
                command.activeLayerIdBefore,
                command.tilesSnapshot
            )
        }
    }

    /**
     * Reverts the most recent stroke or layer operation across layers. Must be executed on the GL thread.
     */
    fun undo(layerManager: LayerManager): Boolean {
        val groupPair = synchronized(lock) {
            if (undoTimeline.lastOrNull() == HistoryEntryKind.GROUP_META && groupUndoStack.isNotEmpty()) {
                undoTimeline.removeLast()
                val pair = groupUndoStack.removeLast()
                groupRedoStack.addLast(pair)
                redoTimeline.addLast(HistoryEntryKind.GROUP_META)
                pair
            } else null
        }
        if (groupPair != null) {
            layerManager.restoreGroupSnapshot(groupPair.first)
            onStateChangedListener?.invoke()
            return true
        }
        if (nativeHistoryPtr == 0L || !MiltonNative.historyCanUndo(nativeHistoryPtr)) {
            return false
        }
        synchronized(lock) {
            if (undoTimeline.lastOrNull() == HistoryEntryKind.NATIVE) {
                undoTimeline.removeLast()
                redoTimeline.addLast(HistoryEntryKind.NATIVE)
            }
        }
        val cmdType = MiltonNative.historyGetUndoCommandType(nativeHistoryPtr)
        when (cmdType) {
            1 -> {
                // Stroke command
                val count = MiltonNative.historyGetUndoDeltasCount(nativeHistoryPtr)
                val deltasForAutosave = applyLayerTileDeltas(layerManager, count, isUndo = true)
                MiltonNative.historyCommitUndo(nativeHistoryPtr)
                onStateChangedListener?.invoke()
                onTilesCommittedListener?.invoke(deltasForAutosave)
                return true
            }
            2 -> {
                // AddLayer command: undoing an add-layer removes the created layer
                val outIds = LongArray(2)
                val outFloats = FloatArray(1)
                val outInts = IntArray(2)
                MiltonNative.historyGetUndoLayerMeta(nativeHistoryPtr, outIds, outFloats, outInts)
                val layerId = outIds[0]
                val activeBefore = outIds[1]
                val layer = layerManager.getLayer(layerId)
                if (layer != null) {
                    layer.tileMap.releaseAll()
                    layerManager.removeLayer(layerId)
                }
                layerManager.selectLayer(activeBefore)
                MiltonNative.historyCommitUndo(nativeHistoryPtr)
                onStateChangedListener?.invoke()
                return true
            }
            3 -> {
                // DeleteLayer command: undoing a delete-layer restores the deleted layer and its tiles
                val outIds = LongArray(2)
                val outFloats = FloatArray(1)
                val outInts = IntArray(2)
                val name = MiltonNative.historyGetUndoLayerMeta(nativeHistoryPtr, outIds, outFloats, outInts) ?: "Layer"
                val layerId = outIds[0]
                val activeBefore = outIds[1]
                val opacity = outFloats[0]
                val isVisible = outInts[0] == 1
                val storageIndex = outInts[1]

                val restoredLayer = layerManager.restoreLayer(
                    id = layerId,
                    name = name,
                    opacity = opacity,
                    isVisible = isVisible,
                    storageIndex = storageIndex,
                    thumbnail = null,
                    isAlphaLocked = layerAlphaLocks[layerId] == true,
                    isClippingMask = layerClippingMasks[layerId] == true,
                    groupId = layerGroupIds[layerId]
                )

                val tileCount = MiltonNative.historyGetUndoDeleteLayerTilesCount(nativeHistoryPtr)
                val coordsBuf = IntArray(2)
                val restoredDeltas = mutableListOf<TileDelta>()

                for (i in 0 until tileCount) {
                    val compressed = MiltonNative.historyGetUndoDeleteLayerTile(nativeHistoryPtr, i, coordsBuf) ?: continue
                    val tx = coordsBuf[0]
                    val ty = coordsBuf[1]
                    val tile = restoredLayer.tileMap.getOrCreateTile(tx, ty)
                    DirectBufferPool.useBuffer { decompressedBuf ->
                        if (decompressDirect(compressed, decompressedBuf)) {
                            tile.writePixelsDirect(decompressedBuf)
                        } else {
                            val raw = decompress(compressed)
                            tile.writePixels(raw)
                        }
                    }
                    tile.hasContent = true
                    restoredDeltas.add(TileDelta(layerId, TileCoord(tx, ty), null, compressed))
                }

                layerManager.selectLayer(activeBefore)
                MiltonNative.historyCommitUndo(nativeHistoryPtr)
                onStateChangedListener?.invoke()
                onTilesCommittedListener?.invoke(restoredDeltas)
                return true
            }
            4 -> {
                // MergeDown command: revert target pixels/opacity, restore deleted source layer
                val outIds = LongArray(2)
                val outFloats = FloatArray(1)
                val outInts = IntArray(2)
                val sourceName = MiltonNative.historyGetUndoLayerMeta(nativeHistoryPtr, outIds, outFloats, outInts) ?: "Layer"
                val sourceLayerId = outIds[0]
                val activeBefore = outIds[1]
                val sourceOpacity = outFloats[0]
                val sourceVisible = outInts[0] == 1
                val sourceStorageIndex = outInts[1]

                val targetIdBuf = LongArray(1)
                val targetOpBuf = FloatArray(1)
                val targetVisBuf = IntArray(1)
                MiltonNative.historyGetUndoMergeTargetMeta(nativeHistoryPtr, targetIdBuf, targetOpBuf, targetVisBuf)
                val targetLayerId = targetIdBuf[0]

                val count = MiltonNative.historyGetUndoDeltasCount(nativeHistoryPtr)
                val deltasForAutosave = applyLayerTileDeltas(layerManager, count, isUndo = true).toMutableList()
                layerManager.setLayerOpacity(targetLayerId, targetOpBuf[0])
                layerManager.setLayerVisibility(targetLayerId, targetVisBuf[0] == 1)

                val restoredSource = layerManager.restoreLayer(
                    id = sourceLayerId,
                    name = sourceName,
                    opacity = sourceOpacity,
                    isVisible = sourceVisible,
                    storageIndex = sourceStorageIndex,
                    thumbnail = null,
                    isAlphaLocked = layerAlphaLocks[sourceLayerId] == true,
                    isClippingMask = layerClippingMasks[sourceLayerId] == true,
                    groupId = layerGroupIds[sourceLayerId]
                )
                val tileCount = MiltonNative.historyGetUndoDeleteLayerTilesCount(nativeHistoryPtr)
                val coordsBuf = IntArray(2)
                for (i in 0 until tileCount) {
                    val compressed = MiltonNative.historyGetUndoDeleteLayerTile(nativeHistoryPtr, i, coordsBuf) ?: continue
                    val tx = coordsBuf[0]
                    val ty = coordsBuf[1]
                    val tile = restoredSource.tileMap.getOrCreateTile(tx, ty)
                    DirectBufferPool.useBuffer { decompressedBuf ->
                        if (decompressDirect(compressed, decompressedBuf)) {
                            tile.writePixelsDirect(decompressedBuf)
                        } else {
                            tile.writePixels(decompress(compressed))
                        }
                    }
                    tile.hasContent = true
                    deltasForAutosave.add(TileDelta(sourceLayerId, TileCoord(tx, ty), null, compressed))
                }

                layerManager.selectLayer(activeBefore)
                MiltonNative.historyCommitUndo(nativeHistoryPtr)
                onStateChangedListener?.invoke()
                onTilesCommittedListener?.invoke(deltasForAutosave)
                return true
            }
            else -> return false
        }
    }

    /**
     * Reverts the most recent stroke for a single TileMap.
     */
    fun undo(tileMap: TileMap): Boolean {
        if (nativeHistoryPtr != 0L && MiltonNative.historyCanUndo(nativeHistoryPtr)) {
            val cmdType = MiltonNative.historyGetUndoCommandType(nativeHistoryPtr)
            if (cmdType == 1) {
                val count = MiltonNative.historyGetUndoDeltasCount(nativeHistoryPtr)
                val meta = IntArray(8)
                val layerIdBuf = LongArray(1)
                val deltasForAutosave = mutableListOf<TileDelta>()

                for (i in 0 until count) {
                    if (MiltonNative.historyGetUndoDeltaMetadata(nativeHistoryPtr, i, meta, layerIdBuf)) {
                        val layerId = layerIdBuf[0]
                        val tx = meta[0]
                        val ty = meta[1]
                        val tile = tileMap.getOrCreateTile(tx, ty)
                        tile.ensureResident(tileMap.cacheDir)
                        DirectBufferPool.useBuffer { directBuf ->
                            tile.readPixelsDirect(directBuf)
                            val hasContent = MiltonNative.historyApplyUndoTileDirect(nativeHistoryPtr, i, directBuf)
                            if (hasContent) {
                                tile.writePixelsDirect(directBuf)
                                tile.hasContent = true
                                val autosaveBytes = compress(directBuf)
                                deltasForAutosave.add(TileDelta(layerId, TileCoord(tx, ty), null, autosaveBytes))
                            } else {
                                tile.clear()
                                tile.deleteDiskSwap(tileMap.cacheDir)
                                deltasForAutosave.add(TileDelta(layerId, TileCoord(tx, ty), null, null))
                            }
                        }
                    }
                }
                MiltonNative.historyCommitUndo(nativeHistoryPtr)
                onStateChangedListener?.invoke()
                onTilesCommittedListener?.invoke(deltasForAutosave)
                return true
            }
        }
        return false
    }

    /**
     * Reapplies the most recently undone action across layers. Must be executed on the GL thread.
     */
    fun redo(layerManager: LayerManager): Boolean {
        val groupPair = synchronized(lock) {
            if (redoTimeline.lastOrNull() == HistoryEntryKind.GROUP_META && groupRedoStack.isNotEmpty()) {
                redoTimeline.removeLast()
                val pair = groupRedoStack.removeLast()
                groupUndoStack.addLast(pair)
                undoTimeline.addLast(HistoryEntryKind.GROUP_META)
                pair
            } else null
        }
        if (groupPair != null) {
            layerManager.restoreGroupSnapshot(groupPair.second)
            onStateChangedListener?.invoke()
            return true
        }
        if (nativeHistoryPtr == 0L || !MiltonNative.historyCanRedo(nativeHistoryPtr)) {
            return false
        }
        synchronized(lock) {
            if (redoTimeline.lastOrNull() == HistoryEntryKind.NATIVE) {
                redoTimeline.removeLast()
                undoTimeline.addLast(HistoryEntryKind.NATIVE)
            }
        }
        val cmdType = MiltonNative.historyGetRedoCommandType(nativeHistoryPtr)
        when (cmdType) {
            1 -> {
                // Stroke command
                val count = MiltonNative.historyGetRedoDeltasCount(nativeHistoryPtr)
                val deltasForAutosave = applyLayerTileDeltas(layerManager, count, isUndo = false)
                MiltonNative.historyCommitRedo(nativeHistoryPtr)
                onStateChangedListener?.invoke()
                onTilesCommittedListener?.invoke(deltasForAutosave)
                return true
            }
            2 -> {
                // AddLayer command: redoing an add-layer restores the layer
                val outIds = LongArray(2)
                val outFloats = FloatArray(1)
                val outInts = IntArray(2)
                val name = MiltonNative.historyGetRedoLayerMeta(nativeHistoryPtr, outIds, outFloats, outInts) ?: "Layer"
                val layerId = outIds[0]
                val opacity = outFloats[0]
                val isVisible = outInts[0] == 1
                val storageIndex = outInts[1]
                val restoredLayer = layerManager.restoreLayer(
                    id = layerId,
                    name = name,
                    opacity = opacity,
                    isVisible = isVisible,
                    storageIndex = storageIndex,
                    thumbnail = null,
                    isAlphaLocked = layerAlphaLocks[layerId] == true,
                    isClippingMask = layerClippingMasks[layerId] == true,
                    groupId = layerGroupIds[layerId]
                )
                val dupTiles = duplicatedLayerTiles[layerId]
                if (dupTiles != null) {
                    val restoredDeltas = mutableListOf<TileDelta>()
                    for ((coord, compressed) in dupTiles) {
                        val tile = restoredLayer.tileMap.getOrCreateTile(coord.tx, coord.ty)
                        DirectBufferPool.useBuffer { decompressedBuf ->
                            if (decompressDirect(compressed, decompressedBuf)) {
                                tile.writePixelsDirect(decompressedBuf)
                            } else {
                                tile.writePixels(decompress(compressed))
                            }
                        }
                        tile.hasContent = true
                        restoredDeltas.add(TileDelta(layerId, coord, null, compressed))
                    }
                    if (restoredDeltas.isNotEmpty()) onTilesCommittedListener?.invoke(restoredDeltas)
                }
                layerManager.selectLayer(layerId)
                MiltonNative.historyCommitRedo(nativeHistoryPtr)
                onStateChangedListener?.invoke()
                return true
            }
            3 -> {
                // DeleteLayer command: redoing a delete-layer removes the layer again
                val outIds = LongArray(2)
                val outFloats = FloatArray(1)
                val outInts = IntArray(2)
                MiltonNative.historyGetRedoLayerMeta(nativeHistoryPtr, outIds, outFloats, outInts)
                val layerId = outIds[0]
                val activeBefore = outIds[1]
                val layer = layerManager.getLayer(layerId)
                val clearedDeltas = mutableListOf<TileDelta>()
                if (layer != null) {
                    for (t in layer.tileMap.getAllTiles()) {
                        if (t.hasContent) {
                            clearedDeltas.add(TileDelta(layerId, t.coord, null, null))
                        }
                    }
                    layer.tileMap.releaseAll()
                    layerManager.removeLayer(layerId)
                }
                layerManager.selectLayer(activeBefore)
                MiltonNative.historyCommitRedo(nativeHistoryPtr)
                onStateChangedListener?.invoke()
                if (clearedDeltas.isNotEmpty()) {
                    onTilesCommittedListener?.invoke(clearedDeltas)
                }
                return true
            }
            4 -> {
                // MergeDown command: reapply target pixels, flatten opacity/visibility, remove source layer
                val outIds = LongArray(2)
                val outFloats = FloatArray(1)
                val outInts = IntArray(2)
                MiltonNative.historyGetRedoLayerMeta(nativeHistoryPtr, outIds, outFloats, outInts)
                val sourceLayerId = outIds[0]

                val targetIdBuf = LongArray(1)
                val targetOpBuf = FloatArray(1)
                val targetVisBuf = IntArray(1)
                MiltonNative.historyGetRedoMergeTargetMeta(nativeHistoryPtr, targetIdBuf, targetOpBuf, targetVisBuf)
                val targetLayerId = targetIdBuf[0]

                val count = MiltonNative.historyGetRedoDeltasCount(nativeHistoryPtr)
                val deltasForAutosave = applyLayerTileDeltas(layerManager, count, isUndo = false).toMutableList()
                layerManager.setLayerOpacity(targetLayerId, 1.0f)
                layerManager.setLayerVisibility(targetLayerId, true)

                val sourceLayer = layerManager.getLayer(sourceLayerId)
                if (sourceLayer != null) {
                    for (tile in sourceLayer.tileMap.getAllTiles()) {
                        if (tile.hasContent) {
                            deltasForAutosave.add(TileDelta(sourceLayerId, tile.coord, null, null))
                        }
                    }
                    sourceLayer.tileMap.releaseAll()
                    layerManager.removeLayer(sourceLayerId)
                }

                layerManager.selectLayer(targetLayerId)
                MiltonNative.historyCommitRedo(nativeHistoryPtr)
                onStateChangedListener?.invoke()
                onTilesCommittedListener?.invoke(deltasForAutosave)
                return true
            }
            else -> return false
        }
    }

    /**
     * Reapplies the most recently undone stroke for a single TileMap.
     */
    fun redo(tileMap: TileMap): Boolean {
        if (nativeHistoryPtr != 0L && MiltonNative.historyCanRedo(nativeHistoryPtr)) {
            val cmdType = MiltonNative.historyGetRedoCommandType(nativeHistoryPtr)
            if (cmdType == 1) {
                val count = MiltonNative.historyGetRedoDeltasCount(nativeHistoryPtr)
                val meta = IntArray(8)
                val layerIdBuf = LongArray(1)
                val deltasForAutosave = mutableListOf<TileDelta>()

                for (i in 0 until count) {
                    if (MiltonNative.historyGetRedoDeltaMetadata(nativeHistoryPtr, i, meta, layerIdBuf)) {
                        val layerId = layerIdBuf[0]
                        val tx = meta[0]
                        val ty = meta[1]
                        val tile = tileMap.getOrCreateTile(tx, ty)
                        tile.ensureResident(tileMap.cacheDir)
                        DirectBufferPool.useBuffer { directBuf ->
                            tile.readPixelsDirect(directBuf)
                            val hasContent = MiltonNative.historyApplyRedoTileDirect(nativeHistoryPtr, i, directBuf)
                            if (hasContent) {
                                tile.writePixelsDirect(directBuf)
                                tile.hasContent = true
                                val autosaveBytes = compress(directBuf)
                                deltasForAutosave.add(TileDelta(layerId, TileCoord(tx, ty), null, autosaveBytes))
                            } else {
                                tile.clear()
                                tile.deleteDiskSwap(tileMap.cacheDir)
                                deltasForAutosave.add(TileDelta(layerId, TileCoord(tx, ty), null, null))
                            }
                        }
                    }
                }
                MiltonNative.historyCommitRedo(nativeHistoryPtr)
                onStateChangedListener?.invoke()
                onTilesCommittedListener?.invoke(deltasForAutosave)
                return true
            }
        }
        return false
    }

    fun clear() {
        discardSnapshots()
        layerAlphaLocks.clear()
        layerClippingMasks.clear()
        layerGroupIds.clear()
        duplicatedLayerTiles.clear()
        synchronized(lock) {
            undoTimeline.clear()
            redoTimeline.clear()
            groupUndoStack.clear()
            groupRedoStack.clear()
        }
        if (nativeHistoryPtr != 0L) {
            MiltonNative.historyClear(nativeHistoryPtr)
        }
        synchronized(lock) {
            clearPending()
        }
        onStateChangedListener?.invoke()
    }

    companion object {
        fun compress(input: ByteArray): ByteArray {
            return MiltonNative.compressTile(input)
        }

        fun compress(directBuf: ByteBuffer): ByteArray {
            return MiltonNative.compressTileDirect(directBuf)
        }

        fun decompress(input: ByteArray): ByteArray {
            return MiltonNative.decompressTile(input)
        }

        fun decompressDirect(input: ByteArray, outDirectBuf: ByteBuffer): Boolean {
            return MiltonNative.decompressTileDirect(input, outDirectBuf)
        }
    }
}
