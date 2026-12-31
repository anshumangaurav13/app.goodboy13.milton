package app.goodboy13.milton.core.storage

import android.content.Context
import android.util.Log
import app.goodboy13.milton.core.history.TileDelta
import app.goodboy13.milton.core.history.UndoManager
import app.goodboy13.milton.core.layer.Layer
import app.goodboy13.milton.ui.MiltonCanvasView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Formal states for background autosave coordination and session persistence.
 */
sealed interface AutosaveState {
    object InSync : AutosaveState
    data class DirtyStaging(val pendingCount: Int) : AutosaveState
    data class Debouncing(val pendingCount: Int) : AutosaveState
    object Saving : AutosaveState
    object RestoringSession : AutosaveState
}

/**
 * Coordinates low-overhead background auto-saving, dirty tile staging,
 * and session state persistence for the active canvas artwork.
 * Lifecycle is governed by an explicit [AutosaveState] state machine.
 */
class AutosaveCoordinator(
    private val context: Context,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO)
) {
    companion object {
        private const val TAG = "AutosaveCoordinator"
        const val AUTOSAVE_DIR_NAME = "autosave_project"
        const val MANIFEST_FILE_NAME = "manifest.json"
        const val TILES_DIR_NAME = "tiles"
        val CLEARED_TILE_SENTINEL = ByteArray(0)
        const val AUTOSAVE_DEBOUNCE_MS = 2000L
    }

    private var autosaveJob: Job? = null
    private val knownSavedTileFiles = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var needsOrphanPrune: Boolean = true
    @Volatile
    private var lastSavedLayerCount: Int = 0

    var state: AutosaveState = AutosaveState.InSync
        private set

    var activeProjectId: String? = null
    var hasUnsavedChanges: Boolean = false
    @Volatile
    var isRestoringSession: Boolean = false
        set(value) {
            field = value
            if (value) {
                state = AutosaveState.RestoringSession
            } else if (state is AutosaveState.RestoringSession) {
                state = if (hasUnsavedChanges) AutosaveState.DirtyStaging(pendingCompressedTiles.size) else AutosaveState.InSync
            }
        }

    val autosaveDir: File get() = File(context.filesDir, AUTOSAVE_DIR_NAME).apply { mkdirs() }
    val autosaveTilesDir: File get() = File(autosaveDir, TILES_DIR_NAME).apply { mkdirs() }
    val autosaveManifestFile: File get() = File(autosaveDir, MANIFEST_FILE_NAME)

    /**
     * Staging queue of compressed dirty tile bytes extracted during stroke commits.
     * Key: Pair(layerId, Pair(tx, ty)), Value: Compressed ByteArray or CLEARED_TILE_SENTINEL if cleared.
     */
    val pendingCompressedTiles = ConcurrentHashMap<Pair<Long, Pair<Int, Int>>, ByteArray>()

    /**
     * Enqueues committed tile deltas from UndoManager without re-reading or re-compressing pixels.
     */
    fun onTilesCommitted(
        deltas: List<TileDelta>,
        documentTitle: String,
        canvasView: MiltonCanvasView
    ) {
        for (delta in deltas) {
            val key = delta.layerId to (delta.coord.tx to delta.coord.ty)
            if (delta.afterCompressed == null) {
                pendingCompressedTiles[key] = CLEARED_TILE_SENTINEL
                needsOrphanPrune = true
            } else {
                val bytes = delta.forAutosaveCompressed ?: (if (!delta.isSubTile) delta.afterCompressed else null)
                if (bytes != null && bytes.isNotEmpty()) {
                    pendingCompressedTiles[key] = bytes
                }
            }
        }
        scheduleAutosave(documentTitle, canvasView)
    }

    /**
     * Enqueues dirty tile bytes for asynchronous compression and disk persistence.
     */
    fun enqueueDirtyTile(layerId: Long, tx: Int, ty: Int, rawBytes: ByteArray) {
        pendingCompressedTiles[layerId to (tx to ty)] = UndoManager.compress(rawBytes)
    }

    /**
     * Retrieves decompressed tile bytes from pending staging, autosave disk, or layer swap.
     */
    fun getTileBytes(layerId: Long, tx: Int, ty: Int, fallbackCacheDir: File?): ByteArray? {
        val key = layerId to (tx to ty)
        if (pendingCompressedTiles.containsKey(key)) {
            val bytes = pendingCompressedTiles[key]
            return if (bytes != null && bytes.isNotEmpty()) UndoManager.decompress(bytes) else null
        }
        val expectedSize = 512 * 512 * 4
        val autoFile = File(autosaveTilesDir, "tile_${layerId}_${tx}_${ty}.bin")
        if (autoFile.exists()) {
            return try {
                val bytes = autoFile.readBytes()
                if (bytes.size == expectedSize) bytes else UndoManager.decompress(bytes)
            } catch (e: Exception) {
                null
            }
        }
        if (fallbackCacheDir != null) {
            val bytes = ByteArray(expectedSize)
            if (app.goodboy13.milton.core.native.MiltonNative.swapReadTile(fallbackCacheDir.absolutePath, 0L, tx, ty, bytes)) {
                return bytes
            }
        }
        return null
    }

    /**
     * Schedules a debounced background autosave (1200ms delay).
     * If user draws again within the interval, the timer resets, ensuring ZERO CPU/battery usage
     * during active drawing gestures.
     */
    fun scheduleAutosave(
        documentTitle: String,
        canvasView: MiltonCanvasView
    ) {
        if (isRestoringSession) return
        hasUnsavedChanges = true
        state = AutosaveState.Debouncing(pendingCompressedTiles.size)
        autosaveJob?.cancel()
        autosaveJob = scope.launch {
            delay(AUTOSAVE_DEBOUNCE_MS)
            canvasView.renderer.undoManager.awaitPendingCommits()
            performAutosave(documentTitle, canvasView)
        }
    }

    /**
     * Immediately flushes all dirty tiles and metadata to disk (e.g. on app pause or manual save).
     */
    suspend fun flushAutosaveNow(
        documentTitle: String,
        canvasView: MiltonCanvasView
    ) = withContext(Dispatchers.IO) {
        autosaveJob?.cancel()
        canvasView.renderer.undoManager.awaitPendingCommits()
        performAutosave(documentTitle, canvasView)
    }

    /**
     * Commits all pending tiles, layer metadata, and manifest to the autosave directory.
     */
    fun performAutosave(
        documentTitle: String,
        canvasView: MiltonCanvasView
    ) {
        state = AutosaveState.Saving
        try {
            val renderer = canvasView.renderer
            val layerManager = renderer.layerManager
            val viewport = renderer.viewport

            // 1. Drain and commit all staged compressed tile buffers to disk
            val tilesSnapshot = HashMap(pendingCompressedTiles)
            for ((key, compressed) in tilesSnapshot) {
                val (layerId, coord) = key
                val (tx, ty) = coord
                val fileName = "tile_${layerId}_${tx}_${ty}.bin"
                val tileFile = File(autosaveTilesDir, fileName)
                if (compressed != null && compressed.isNotEmpty()) {
                    tileFile.writeBytes(compressed)
                    knownSavedTileFiles.add(fileName)
                } else {
                    tileFile.delete()
                    knownSavedTileFiles.remove(fileName)
                    needsOrphanPrune = true
                }
                pendingCompressedTiles.remove(key, compressed)
            }

            // 2. Ensure any swapped tiles on disk are present in the autosave directory
            for (layer in layerManager.layers) {
                val layerCacheDir = layer.tileMap.cacheDir
                for (tile in layer.tileMap.getAllTiles()) {
                    if (tile.hasContent) {
                        val fileName = "tile_${layer.id}_${tile.coord.tx}_${tile.coord.ty}.bin"
                        if (!knownSavedTileFiles.contains(fileName)) {
                            val autoFile = File(autosaveTilesDir, fileName)
                            if (autoFile.exists()) {
                                knownSavedTileFiles.add(fileName)
                            } else if (layerCacheDir != null) {
                                val swap = File(layerCacheDir, "tile_${tile.coord.tx}_${tile.coord.ty}.bin")
                                if (swap.exists()) {
                                    swap.copyTo(autoFile, overwrite = true)
                                    knownSavedTileFiles.add(fileName)
                                }
                            }
                        }
                    }
                }
            }

            // 3. Assemble document metadata
            val metadata = DocumentMetadata(
                title = documentTitle,
                projectId = activeProjectId,
                hasUnsavedChanges = hasUnsavedChanges,
                backgroundColorRgb = canvasView.backgroundColorRgb,
                viewportPanX = viewport.panX,
                viewportPanY = viewport.panY,
                viewportZoom = viewport.zoom,
                viewportRotation = viewport.rotationDegrees,
                isFlippedHorizontally = viewport.isFlippedHorizontally,
                activeLayerId = layerManager.activeLayerId,
                groups = layerManager.groups.toMutableList(),
                bookmarks = canvasView.bookmarks.toMutableList(),
                symmetry = canvasView.symmetryState.sanitized()
            )

            for (layer in layerManager.layers) {
                val coords = layer.tileMap.getAllTiles()
                    .filter { it.hasContent }
                    .map { it.coord.tx to it.coord.ty }
                metadata.layers.add(
                    LayerDescriptor(
                        id = layer.id,
                        name = layer.name,
                        opacity = layer.opacity,
                        isVisible = layer.isVisible,
                        tiles = coords,
                        isAlphaLocked = layer.isAlphaLocked,
                        isClippingMask = layer.isClippingMask,
                        groupId = layer.groupId
                    )
                )
            }

            // 4. Prune orphaned tile binaries only when deletions/clears/layer removals happened
            val currentLayerCount = metadata.layers.size
            if (needsOrphanPrune || currentLayerCount < lastSavedLayerCount) {
                val validTileFileNames = HashSet<String>(knownSavedTileFiles.size + 16)
                for (l in metadata.layers) {
                    for ((tx, ty) in l.tiles) {
                        validTileFileNames.add("tile_${l.id}_${tx}_${ty}.bin")
                    }
                }
                autosaveTilesDir.listFiles()?.forEach { file ->
                    if (file.extension == "bin" && !validTileFileNames.contains(file.name)) {
                        file.delete()
                        knownSavedTileFiles.remove(file.name)
                    }
                }
                needsOrphanPrune = false
            }
            lastSavedLayerCount = currentLayerCount

            // 5. Atomically commit manifest
            val tempManifest = File(autosaveDir, "manifest.json.tmp")
            tempManifest.writeText(metadata.toJson())
            if (!tempManifest.renameTo(autosaveManifestFile)) {
                tempManifest.copyTo(autosaveManifestFile, overwrite = true)
                tempManifest.delete()
            }

            hasUnsavedChanges = false
            state = if (pendingCompressedTiles.isNotEmpty()) {
                AutosaveState.DirtyStaging(pendingCompressedTiles.size)
            } else {
                AutosaveState.InSync
            }

            Log.i(TAG, "Autosaved project '$documentTitle' with ${metadata.layers.size} layers successfully")
        } catch (e: Exception) {
            state = AutosaveState.DirtyStaging(pendingCompressedTiles.size)
            Log.e(TAG, "Autosave failed", e)
        }
    }

    /**
     * Checks if an autosave session exists from a previous app run.
     */
    fun hasAutosaveSession(): Boolean {
        return autosaveManifestFile.exists() && autosaveManifestFile.length() > 0
    }

    /**
     * Thread-safe coroutine session restore: parses manifest & stages tile swap files on IO while
     * mutating [LayerManager], native state, and [Viewport] strictly on the Main thread.
     */
    suspend fun restoreAutosaveAsync(canvasView: MiltonCanvasView): DocumentMetadata? {
        val metadata = withContext(Dispatchers.IO) {
            if (!hasAutosaveSession()) return@withContext null
            try {
                DocumentMetadata.fromJson(autosaveManifestFile.readText())
            } catch (e: Exception) {
                Log.e(TAG, "Failed to parse autosave manifest", e)
                null
            }
        } ?: return null

        activeProjectId = metadata.projectId
        hasUnsavedChanges = metadata.hasUnsavedChanges
        loadMetadataIntoCanvasAsync(metadata, autosaveTilesDir, canvasView)
        return metadata
    }

    /**
     * Thread-safe asynchronous loader shared by session restore and library project loading.
     */
    suspend fun loadMetadataIntoCanvasAsync(
        metadata: DocumentMetadata,
        sourceTilesDir: File,
        canvasView: MiltonCanvasView
    ) {
        val renderer = canvasView.renderer
        val layerManager = renderer.layerManager
        val viewport = renderer.viewport

        // Phase 1 (Main): Tear down old layers cleanly and restore camera before rendering runs
        withContext(Dispatchers.Main) {
            isRestoringSession = true
            renderer.clearPendingDabs()
            knownSavedTileFiles.clear()
            needsOrphanPrune = true
            lastSavedLayerCount = metadata.layers.size

            canvasView.backgroundColorRgb = metadata.backgroundColorRgb
            renderer.backgroundColorRgb = metadata.backgroundColorRgb
            canvasView.bookmarks = metadata.bookmarks.toList()
            canvasView.symmetryState = metadata.symmetry.sanitized()

            viewport.hasRestoredState = true
            viewport.panX = metadata.viewportPanX
            viewport.panY = metadata.viewportPanY
            viewport.zoom = metadata.viewportZoom.coerceIn(0.05f, 20.0f)
            viewport.rotationDegrees = metadata.viewportRotation
            viewport.isFlippedHorizontally = metadata.isFlippedHorizontally

            layerManager.clearLayersForRestore(renderer)
        }

        // Phase 2 (IO): Stage compressed/raw tile files into each layer's local disk swap directory
        val stagedTilesByLayer = withContext(Dispatchers.IO) {
            val map = HashMap<Long, List<Pair<Int, Int>>>(metadata.layers.size)
            val cacheBase = layerManager.cacheBaseDir
            for (desc in metadata.layers) {
                val layerCacheDir = cacheBase?.resolve("layer_${desc.id}")?.apply { mkdirs() }
                layerCacheDir?.listFiles()?.forEach { if (it.extension == "bin") it.delete() }
                val readyCoords = ArrayList<Pair<Int, Int>>(desc.tiles.size)
                for ((tx, ty) in desc.tiles) {
                    val fileName = "tile_${desc.id}_${tx}_${ty}.bin"
                    val tileFile = File(sourceTilesDir, fileName)
                    if (tileFile.exists() && layerCacheDir != null) {
                        val swapFile = File(layerCacheDir, "tile_${tx}_${ty}.bin")
                        tileFile.copyTo(swapFile, overwrite = true)
                        readyCoords.add(tx to ty)
                        if (sourceTilesDir == autosaveTilesDir) {
                            knownSavedTileFiles.add(fileName)
                        }
                    }
                }
                map[desc.id] = readyCoords
            }
            map
        }

        // Phase 3 (Main): Attach restored layers, register on-disk tiles with native doc, trigger redraw
        withContext(Dispatchers.Main) {
            try {
                layerManager.attachRestoredLayers(metadata.layers, metadata.activeLayerId) { layer, desc ->
                    val coords = stagedTilesByLayer[desc.id].orEmpty()
                    for ((tx, ty) in coords) {
                        val tile = layer.tileMap.getOrCreateTile(tx, ty)
                        tile.isOnDisk = true
                    }
                }
                layerManager.restoreGroups(metadata.groups)
                renderer.undoManager.clear()
                canvasView.requestRedraw()
                canvasView.onViewportChanged?.invoke(viewport.zoom, viewport.rotationDegrees)
            } finally {
                isRestoringSession = false
            }
        }
    }

    /**
     * Restores the complete artwork state from the autosave directory onto the canvas.
     */
    fun restoreAutosave(canvasView: MiltonCanvasView): DocumentMetadata? {
        if (!hasAutosaveSession()) return null
        return try {
            val jsonStr = autosaveManifestFile.readText()
            val metadata = DocumentMetadata.fromJson(jsonStr)
            activeProjectId = metadata.projectId
            hasUnsavedChanges = metadata.hasUnsavedChanges
            loadMetadataIntoCanvas(metadata, autosaveTilesDir, canvasView)
            metadata
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore autosave", e)
            null
        }
    }

    /**
     * Restores canvas layers, tiles, background, and viewport from a parsed metadata descriptor.
     */
    fun loadMetadataIntoCanvas(
        metadata: DocumentMetadata,
        sourceTilesDir: File,
        canvasView: MiltonCanvasView
    ) {
        isRestoringSession = true
        try {
            val renderer = canvasView.renderer
            val layerManager = renderer.layerManager
            val viewport = renderer.viewport

            // 0. Drain any uncommitted dabs
            renderer.clearPendingDabs()
            knownSavedTileFiles.clear()
            needsOrphanPrune = true
            lastSavedLayerCount = metadata.layers.size

            // 1. Restore background color
            canvasView.backgroundColorRgb = metadata.backgroundColorRgb
            renderer.backgroundColorRgb = metadata.backgroundColorRgb
            canvasView.bookmarks = metadata.bookmarks.toList()
            canvasView.symmetryState = metadata.symmetry.sanitized()

            // 2. Restore viewport (mark restored so initial layout onSizeChanged preserves saved camera)
            viewport.hasRestoredState = true
            viewport.panX = metadata.viewportPanX
            viewport.panY = metadata.viewportPanY
            viewport.zoom = metadata.viewportZoom
            viewport.rotationDegrees = metadata.viewportRotation
            viewport.isFlippedHorizontally = metadata.isFlippedHorizontally

            // 3. Clear all old layers and restore layers from metadata preserving their exact IDs
            layerManager.restoreLayersFromMetadata(
                layersMetadata = metadata.layers,
                targetActiveId = metadata.activeLayerId,
                renderer = renderer
            ) { layer, desc ->
                restoreLayerTiles(layer, desc, sourceTilesDir)
            }
            layerManager.restoreGroups(metadata.groups)

            // 4. Clear undo history and redraw on main UI thread
            renderer.undoManager.clear()
            canvasView.post {
                canvasView.requestRedraw()
                canvasView.onViewportChanged?.invoke(viewport.zoom, viewport.rotationDegrees)
            }
        } finally {
            isRestoringSession = false
        }
    }

    private fun restoreLayerTiles(
        layer: Layer,
        desc: LayerDescriptor,
        sourceTilesDir: File
    ) {
        val layerCacheDir = layer.tileMap.cacheDir
        layerCacheDir?.mkdirs()

        for ((tx, ty) in desc.tiles) {
            val fileName = "tile_${desc.id}_${tx}_${ty}.bin"
            val tileFile = File(sourceTilesDir, fileName)
            if (tileFile.exists() && layerCacheDir != null) {
                // Copy into layer's disk swap location
                val swapFile = File(layerCacheDir, "tile_${tx}_${ty}.bin")
                tileFile.copyTo(swapFile, overwrite = true)
                val tile = layer.tileMap.getOrCreateTile(tx, ty)
                tile.isOnDisk = true
                if (sourceTilesDir == autosaveTilesDir) {
                    knownSavedTileFiles.add(fileName)
                }
            }
        }
    }

    fun getCurrentProjectDiskSizeBytes(): Long {
        var total = 0L
        if (autosaveManifestFile.exists()) total += autosaveManifestFile.length()
        autosaveTilesDir.listFiles()?.forEach { total += it.length() }
        return total
    }

    fun clearAutosaveSession() {
        activeProjectId = null
        hasUnsavedChanges = false
        pendingCompressedTiles.clear()
        knownSavedTileFiles.clear()
        needsOrphanPrune = true
        lastSavedLayerCount = 0
        autosaveTilesDir.listFiles()?.forEach { it.delete() }
        if (autosaveManifestFile.exists()) {
            autosaveManifestFile.delete()
        }
    }
}
