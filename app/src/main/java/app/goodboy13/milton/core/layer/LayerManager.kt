package app.goodboy13.milton.core.layer

import android.graphics.Bitmap
import app.goodboy13.milton.core.constants.CanvasConstants
import app.goodboy13.milton.core.document.NativeMiltonDocument
import app.goodboy13.milton.core.model.WorldRect
import app.goodboy13.milton.core.tile.RasterTile
import app.goodboy13.milton.core.tile.TileMap
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Manages the stack of layers (up to 16) on the infinite canvas.
 * Layers are ordered bottom-to-top: index 0 is rendered first, last index is rendered on top.
 */
class LayerManager(
    val cacheBaseDir: File? = null,
    val maxResidentTilesPerLayer: Int = 256,
    val maxLayers: Int = MAX_LAYERS
) {
    companion object {
        const val MAX_LAYERS = 16
        const val MIN_LAYERS = 1
    }

    val nativeDoc: NativeMiltonDocument = NativeMiltonDocument()

    private var nextLayerId: Long = 1L
    private var layerNameCounter: Int = 1

    private val _layers = CopyOnWriteArrayList<Layer>()
    val layers: List<Layer> get() = _layers

    private val _groups = CopyOnWriteArrayList<LayerGroup>()
    val groups: List<LayerGroup> get() = _groups
    val groupsMap: Map<Long, LayerGroup> get() = _groups.associateBy { it.id }

    private var nextGroupId: Long = 1L
    private var groupNameCounter: Int = 1

    data class GroupMetadataSnapshot(
        val groups: List<LayerGroup>,
        val orderedLayerIds: List<Long>,
        val layerGroupAssignments: Map<Long, Long?>
    )

    fun captureGroupSnapshot(): GroupMetadataSnapshot = GroupMetadataSnapshot(
        groups = _groups.toList(),
        orderedLayerIds = _layers.map { it.id },
        layerGroupAssignments = _layers.associate { it.id to it.groupId }
    )

    fun restoreGroupSnapshot(snapshot: GroupMetadataSnapshot) {
        _groups.clear()
        _groups.addAll(snapshot.groups)
        snapshot.groups.maxOfOrNull { it.id }?.let { maxId ->
            nextGroupId = maxOf(nextGroupId, maxId + 1L)
        }
        val idMap = _layers.associateBy { it.id }
        val reordered = snapshot.orderedLayerIds.mapNotNull { idMap[it] }
        if (reordered.size == _layers.size) {
            _layers.clear()
            _layers.addAll(reordered)
            nativeDoc.reorderLayers(_layers.map { it.id }.toLongArray())
        }
        for (layer in _layers) {
            if (snapshot.layerGroupAssignments.containsKey(layer.id)) {
                layer.groupId = snapshot.layerGroupAssignments[layer.id]
            }
        }
        notifyChanged()
    }

    fun getGroup(groupId: Long): LayerGroup? = _groups.find { it.id == groupId }

    fun restoreGroups(restored: List<LayerGroup>) {
        _groups.clear()
        _groups.addAll(restored)
        val maxId = restored.maxOfOrNull { it.id } ?: 0L
        nextGroupId = maxOf(nextGroupId, maxId + 1L)
        groupNameCounter = maxOf(groupNameCounter, restored.size + 1)
    }

    fun createGroup(name: String? = null, memberLayerIds: List<Long>): LayerGroup {
        val id = nextGroupId++
        val resolvedName = name?.trim()?.takeIf { it.isNotEmpty() } ?: "Group ${groupNameCounter++}"
        val group = LayerGroup(id = id, name = resolvedName)
        _groups.add(group)
        val memberSet = memberLayerIds.toSet()
        for (layer in _layers) {
            if (layer.id in memberSet) layer.groupId = id
        }
        notifyChanged()
        return group
    }

    fun renameGroup(groupId: Long, newName: String) {
        val idx = _groups.indexOfFirst { it.id == groupId }
        if (idx < 0) return
        val trimmed = newName.trim().ifEmpty { "Group" }
        _groups[idx] = _groups[idx].copy(name = trimmed)
        notifyChanged()
    }

    fun setGroupVisibility(groupId: Long, isVisible: Boolean) {
        val idx = _groups.indexOfFirst { it.id == groupId }
        if (idx < 0) return
        _groups[idx] = _groups[idx].copy(isVisible = isVisible)
        notifyChanged()
    }

    fun setGroupOpacity(groupId: Long, opacity: Float) {
        val idx = _groups.indexOfFirst { it.id == groupId }
        if (idx < 0) return
        _groups[idx] = _groups[idx].copy(opacity = opacity.coerceIn(0f, 1f))
        notifyChanged()
    }

    fun setGroupCollapsed(groupId: Long, isCollapsed: Boolean) {
        val idx = _groups.indexOfFirst { it.id == groupId }
        if (idx < 0) return
        _groups[idx] = _groups[idx].copy(isCollapsed = isCollapsed)
        notifyChanged()
    }

    fun setLayerGroup(layerId: Long, groupId: Long?) {
        val layer = _layers.find { it.id == layerId } ?: return
        if (groupId != null && _groups.none { it.id == groupId }) return
        layer.groupId = groupId
        notifyChanged()
    }

    fun ungroup(groupId: Long): Boolean {
        val removed = _groups.removeIf { it.id == groupId }
        if (!removed) return false
        for (layer in _layers) {
            if (layer.groupId == groupId) layer.groupId = null
        }
        notifyChanged()
        return true
    }

    /**
     * Moves all layers belonging to [groupId] one position higher in stacking order,
     * keeping their relative order intact.
     */
    fun moveGroupUp(groupId: Long): Boolean {
        val indices = _layers.indices.filter { _layers[it].groupId == groupId }
        if (indices.isEmpty()) return false
        val maxIdx = indices.last()
        if (maxIdx >= _layers.size - 1) return false
        val minIdx = indices.first()
        val above = _layers[maxIdx + 1]
        val aboveBlock = if (above.groupId != null) {
            _layers.indices.filter { it > maxIdx && _layers[it].groupId == above.groupId }
        } else listOf(maxIdx + 1)
        val groupItems = indices.map { _layers[it] }
        val displaced = aboveBlock.map { _layers[it] }
        val newOrder = ArrayList<Layer>(_layers.size)
        for (i in 0 until minIdx) newOrder.add(_layers[i])
        for (i in minIdx..aboveBlock.last()) {
            if (i !in indices && i !in aboveBlock) newOrder.add(_layers[i])
        }
        newOrder.addAll(displaced)
        newOrder.addAll(groupItems)
        for (i in (aboveBlock.last() + 1) until _layers.size) newOrder.add(_layers[i])
        return reorderLayersById(newOrder.map { it.id })
    }

    /**
     * Moves all layers belonging to [groupId] one position lower in stacking order,
     * keeping their relative order intact.
     */
    fun moveGroupDown(groupId: Long): Boolean {
        val indices = _layers.indices.filter { _layers[it].groupId == groupId }
        if (indices.isEmpty()) return false
        val minIdx = indices.first()
        if (minIdx <= 0) return false
        val maxIdx = indices.last()
        val below = _layers[minIdx - 1]
        val belowBlock = if (below.groupId != null) {
            _layers.indices.filter { it < minIdx && _layers[it].groupId == below.groupId }
        } else listOf(minIdx - 1)
        val groupItems = indices.map { _layers[it] }
        val displaced = belowBlock.map { _layers[it] }
        val newOrder = ArrayList<Layer>(_layers.size)
        for (i in 0 until belowBlock.first()) newOrder.add(_layers[i])
        newOrder.addAll(groupItems)
        newOrder.addAll(displaced)
        for (i in belowBlock.first()..maxIdx) {
            if (i !in indices && i !in belowBlock) newOrder.add(_layers[i])
        }
        for (i in (maxIdx + 1) until _layers.size) newOrder.add(_layers[i])
        return reorderLayersById(newOrder.map { it.id })
    }

    /**
     * Creates an independent duplicate of [sourceLayerId]'s metadata directly above it.
     * Callers on the GL thread copy populated tile pixels into the duplicate's TileMap.
     */
    fun duplicateLayerMetadataOnly(sourceLayerId: Long): Layer? {
        if (!canAddLayer()) return null
        val srcIdx = _layers.indexOfFirst { it.id == sourceLayerId }
        if (srcIdx < 0) return null
        val src = _layers[srcIdx]
        val id = nextLayerId++
        val layerCacheDir = cacheBaseDir?.resolve("layer_$id")
        val tileMap = TileMap(cacheDir = layerCacheDir, maxResidentTiles = maxResidentTilesPerLayer)
        val duplicate = Layer(
            id = id,
            initialName = "${src.name} Copy",
            initialOpacity = src.opacity,
            initialIsVisible = src.isVisible,
            tileMap = tileMap,
            initialIsAlphaLocked = src.isAlphaLocked,
            initialIsClippingMask = src.isClippingMask,
            initialGroupId = src.groupId
        )
        bindLayerToNative(duplicate)
        val insertIdx = (srcIdx + 1).coerceIn(0, _layers.size)
        _layers.add(insertIdx, duplicate)
        if (insertIdx < _layers.size - 1) {
            nativeDoc.reorderLayers(_layers.map { it.id }.toLongArray())
        }
        activeLayerId = duplicate.id
        notifyChanged()
        return duplicate
    }

    val hasPendingRestores: Boolean
        get() {
            if (_layers.none { it.tileMap.hasPendingRestores }) return false
            LayerCompositing.forEachVisibleLayer(_layers, groupsMap) {
                if (it.tileMap.hasPendingRestores) return true
            }
            return false
        }

    @Volatile
    var structuralRevision: Long = 0L
        private set

    @Volatile
    var activeLayerId: Long = 1L
        private set

    val activeLayer: Layer
        get() = _layers.find { it.id == activeLayerId } ?: _layers.last()

    var onLayersChangedListener: (() -> Unit)? = null

    init {
        cacheBaseDir?.mkdirs()
        val firstLayer = createLayerInstance("Layer 1")
        _layers.add(firstLayer)
        activeLayerId = firstLayer.id
    }

    private fun bindLayerToNative(layer: Layer) {
        nativeDoc.addLayer(layer.id, layer.name, layer.opacity, layer.isVisible)
        layer.tileMap.onTileStateChanged = { tx, ty, sliceIndex, hasContent ->
            nativeDoc.setTile(layer.id, tx, ty, sliceIndex, hasContent)
        }
        layer.tileMap.onOverviewTileStateChanged = { otx, oty, sliceIndex, hasContent ->
            nativeDoc.setOverviewTile(layer.id, otx, oty, sliceIndex, hasContent)
        }
    }

    private fun createLayerInstance(name: String): Layer {
        val id = nextLayerId++
        val layerCacheDir = cacheBaseDir?.resolve("layer_$id")
        val tileMap = TileMap(cacheDir = layerCacheDir, maxResidentTiles = maxResidentTilesPerLayer)
        val layer = Layer(
            id = id,
            initialName = name,
            initialOpacity = 1.0f,
            initialIsVisible = true,
            tileMap = tileMap
        )
        bindLayerToNative(layer)
        return layer
    }

    fun canAddLayer(): Boolean = _layers.size < maxLayers

    fun canDeleteLayer(): Boolean = _layers.size > MIN_LAYERS

    /**
     * Adds a new layer directly above the active layer (or top of the stack).
     * Returns the newly created layer, or null if maximum layers reached.
     */
    fun addLayer(name: String? = null, insertAboveActive: Boolean = true): Layer? {
        if (!canAddLayer()) return null

        layerNameCounter++
        val layerName = name ?: "Layer $layerNameCounter"
        val newLayer = createLayerInstance(layerName)

        val activeIdx = _layers.indexOfFirst { it.id == activeLayerId }
        val insertIdx = if (insertAboveActive && activeIdx >= 0) {
            (activeIdx + 1).coerceAtMost(_layers.size)
        } else {
            _layers.size
        }

        _layers.add(insertIdx, newLayer)
        if (insertIdx < _layers.size - 1) {
            nativeDoc.reorderLayers(_layers.map { it.id }.toLongArray())
        }
        activeLayerId = newLayer.id
        structuralRevision++
        notifyChanged()
        return newLayer
    }

    /**
     * Deletes a layer by id. Requires at least 1 layer to remain.
     */
    fun deleteLayer(layerId: Long): Boolean {
        if (!canDeleteLayer()) return false

        val layerToDelete = _layers.find { it.id == layerId } ?: return false
        val index = _layers.indexOf(layerToDelete)

        _layers.remove(layerToDelete)
        nativeDoc.removeLayer(layerId)
        layerToDelete.tileMap.releaseAll()

        if (activeLayerId == layerId) {
            val newActiveIndex = index.coerceAtMost(_layers.size - 1)
            activeLayerId = _layers[newActiveIndex].id
        }

        structuralRevision++
        notifyChanged()
        return true
    }

    fun removeLayer(layerId: Long): Layer? {
        val layerToDelete = _layers.find { it.id == layerId } ?: return null
        val index = _layers.indexOf(layerToDelete)
        _layers.remove(layerToDelete)
        nativeDoc.removeLayer(layerId)
        if (activeLayerId == layerId && _layers.isNotEmpty()) {
            val newActiveIndex = index.coerceAtMost(_layers.size - 1)
            activeLayerId = _layers[newActiveIndex].id
        }
        notifyChanged()
        return layerToDelete
    }

    fun restoreLayer(
        id: Long,
        name: String,
        opacity: Float,
        isVisible: Boolean,
        storageIndex: Int,
        thumbnail: Bitmap?,
        isAlphaLocked: Boolean = false,
        isClippingMask: Boolean = false,
        groupId: Long? = null
    ): Layer {
        val layerCacheDir = cacheBaseDir?.resolve("layer_$id")
        val tileMap = TileMap(cacheDir = layerCacheDir, maxResidentTiles = maxResidentTilesPerLayer)
        val layer = Layer(
            id = id,
            initialName = name,
            initialOpacity = opacity,
            initialIsVisible = isVisible,
            tileMap = tileMap,
            initialIsAlphaLocked = isAlphaLocked,
            initialIsClippingMask = isClippingMask,
            initialGroupId = groupId
        )
        layer.thumbnailBitmap = thumbnail
        bindLayerToNative(layer)
        val insertIdx = storageIndex.coerceIn(0, _layers.size)
        _layers.add(insertIdx, layer)
        if (insertIdx < _layers.size - 1) {
            nativeDoc.reorderLayers(_layers.map { it.id }.toLongArray())
        }
        if (id >= nextLayerId) {
            nextLayerId = id + 1
        }
        notifyChanged()
        return layer
    }

    fun notifyThumbnailsChanged() {
        structuralRevision++
    }

    fun selectLayer(layerId: Long) {
        if (_layers.any { it.id == layerId }) {
            activeLayerId = layerId
            notifyChanged()
        }
    }

    fun setLayerVisibility(layerId: Long, isVisible: Boolean) {
        val layer = _layers.find { it.id == layerId } ?: return
        layer.isVisible = isVisible
        nativeDoc.setLayerVisible(layerId, isVisible)
        notifyChanged()
    }

    fun setLayerOpacity(layerId: Long, opacity: Float) {
        val layer = _layers.find { it.id == layerId } ?: return
        val clamped = opacity.coerceIn(0f, 1f)
        layer.opacity = clamped
        nativeDoc.setLayerOpacity(layerId, clamped)
        notifyChanged()
    }

    fun setLayerAlphaLocked(layerId: Long, isAlphaLocked: Boolean) {
        val layer = _layers.find { it.id == layerId } ?: return
        if (layer.isAlphaLocked == isAlphaLocked) return
        layer.isAlphaLocked = isAlphaLocked
        notifyChanged()
    }

    fun setLayerClippingMask(layerId: Long, isClippingMask: Boolean) {
        val layer = _layers.find { it.id == layerId } ?: return
        if (layer.isClippingMask == isClippingMask) return
        layer.isClippingMask = isClippingMask
        layer.isThumbnailDirty = true
        notifyChanged()
    }

    fun renameLayer(layerId: Long, newName: String) {
        val layer = _layers.find { it.id == layerId } ?: return
        layer.name = newName.trim().ifEmpty { "Layer" }
        notifyChanged()
    }

    fun updateLayerThumbnail(layerId: Long, bitmap: Bitmap?) {
        val layer = _layers.find { it.id == layerId } ?: return
        layer.thumbnailBitmap = bitmap
    }

    /**
     * Reorders a layer from fromIndex to toIndex in bottom-to-top storage order.
     */
    fun moveLayer(fromIndex: Int, toIndex: Int): Boolean {
        if (fromIndex !in _layers.indices || toIndex !in _layers.indices || fromIndex == toIndex) {
            return false
        }
        val layer = _layers.removeAt(fromIndex)
        _layers.add(toIndex, layer)
        nativeDoc.reorderLayers(_layers.map { it.id }.toLongArray())
        structuralRevision++
        notifyChanged()
        return true
    }

    /**
     * Atomically sets the exact order of layers to match the specified layer IDs.
     */
    fun reorderLayersById(orderedIds: List<Long>): Boolean {
        if (orderedIds.size != _layers.size) return false
        val idMap = _layers.associateBy { it.id }
        val newLayers = orderedIds.mapNotNull { idMap[it] }
        if (newLayers.size != _layers.size) return false
        _layers.clear()
        _layers.addAll(newLayers)
        nativeDoc.reorderLayers(_layers.map { it.id }.toLongArray())
        structuralRevision++
        notifyChanged()
        return true
    }

    /**
     * Move layer up in visual stacking order (closer to top of screen / higher index).
     */
    fun moveLayerUp(layerId: Long): Boolean {
        val index = _layers.indexOfFirst { it.id == layerId }
        if (index < 0 || index >= _layers.size - 1) return false
        return moveLayer(index, index + 1)
    }

    /**
     * Move layer down in visual stacking order (closer to bottom / lower index).
     */
    fun moveLayerDown(layerId: Long): Boolean {
        val index = _layers.indexOfFirst { it.id == layerId }
        if (index <= 0) return false
        return moveLayer(index, index - 1)
    }

    fun getLayer(layerId: Long): Layer? {
        return _layers.find { it.id == layerId }
    }

    fun trimAllToBudget(visibleBounds: WorldRect) {
        // Share one document budget. Visible tiles remain pinned even over budget.
        val total = _layers.sumOf { it.tileMap.residentCount }
        val budget = maxResidentTilesPerLayer
        if (total <= budget + budget / CanvasConstants.TILE_EVICTION_SLACK_DIVISOR) return

        var remaining = CanvasConstants.MAX_TILE_EVICTIONS_PER_FRAME
        for (layer in _layers.sortedByDescending { it.tileMap.residentCount }) {
            val map = layer.tileMap
            val target = (map.residentCount.toLong() * budget / total).toInt()
            remaining -= map.trimToBudget(visibleBounds, target, remaining)
            if (remaining == 0) break
        }
    }

    fun resetToSingleLayer(renderer: app.goodboy13.milton.core.gl.MiltonCanvasRenderer? = null) {
        for (layer in _layers) {
            nativeDoc.removeLayer(layer.id)
            layer.tileMap.clearTiles(renderer)
        }
        _layers.clear()
        _groups.clear()
        nextGroupId = 1L
        groupNameCounter = 1
        layerNameCounter = 1
        val firstLayer = createLayerInstance("Layer 1")
        _layers.add(firstLayer)
        activeLayerId = firstLayer.id
        structuralRevision++
        notifyChanged()
    }

    /**
     * Phase 1 of thread-safe session restore (Main thread): tears down old layers and
     * queues GL texture release without deleting destination cache files prior to IO staging.
     */
    fun clearLayersForRestore(renderer: app.goodboy13.milton.core.gl.MiltonCanvasRenderer? = null) {
        for (layer in _layers) {
            nativeDoc.removeLayer(layer.id)
            layer.tileMap.clearTiles(renderer)
        }
        _layers.clear()
        _groups.clear()
        structuralRevision++
    }

    /**
     * Phase 2 of thread-safe session restore (Main thread, after disk swap files are copied on IO):
     * rebuilds layers preserving IDs, binds them to native doc, and registers on-disk tiles.
     */
    fun attachRestoredLayers(
        layersMetadata: List<app.goodboy13.milton.core.storage.LayerDescriptor>,
        targetActiveId: Long,
        onLayerRestored: (Layer, app.goodboy13.milton.core.storage.LayerDescriptor) -> Unit
    ) {
        var maxId = 0L
        for (desc in layersMetadata) {
            val layerCacheDir = cacheBaseDir?.resolve("layer_${desc.id}")
            val tileMap = TileMap(
                cacheDir = layerCacheDir,
                maxResidentTiles = maxResidentTilesPerLayer,
                clearExistingCache = false
            )
            val layer = Layer(
                id = desc.id,
                initialName = desc.name,
                initialOpacity = desc.opacity,
                initialIsVisible = desc.isVisible,
                tileMap = tileMap,
                initialIsAlphaLocked = desc.isAlphaLocked,
                initialIsClippingMask = desc.isClippingMask,
                initialGroupId = desc.groupId
            )
            bindLayerToNative(layer)
            _layers.add(layer)
            onLayerRestored(layer, desc)
            if (desc.id > maxId) maxId = desc.id
        }

        if (_layers.isEmpty()) {
            layerNameCounter = 1
            val firstLayer = createLayerInstance("Layer 1")
            _layers.add(firstLayer)
            activeLayerId = firstLayer.id
        } else {
            nextLayerId = maxOf(nextLayerId, maxId + 1)
            activeLayerId = if (_layers.any { it.id == targetActiveId }) targetActiveId else _layers.first().id
        }
        structuralRevision++
        notifyChanged()
    }

    fun restoreLayersFromMetadata(
        layersMetadata: List<app.goodboy13.milton.core.storage.LayerDescriptor>,
        targetActiveId: Long,
        renderer: app.goodboy13.milton.core.gl.MiltonCanvasRenderer? = null,
        onLayerRestored: (Layer, app.goodboy13.milton.core.storage.LayerDescriptor) -> Unit
    ) {
        clearLayersForRestore(renderer)
        attachRestoredLayers(layersMetadata, targetActiveId, onLayerRestored)
    }

    fun releaseAll() {
        for (layer in _layers) {
            layer.tileMap.releaseAll()
        }
        _layers.clear()
        nativeDoc.close()
        cacheBaseDir?.deleteRecursively()
    }

    private fun notifyChanged() {
        for (layer in _layers) {
            if (layer.isClippingMask) layer.isThumbnailDirty = true
        }
        structuralRevision++
        onLayersChangedListener?.invoke()
    }
}
