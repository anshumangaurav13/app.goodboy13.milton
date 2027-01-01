package app.goodboy13.milton.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.brush.TipRotation
import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.layer.Layer
import app.goodboy13.milton.core.model.BezierControlPoints
import app.goodboy13.milton.core.preferences.ToolPreferences
import app.goodboy13.milton.core.selection.SelectionState
import app.goodboy13.milton.core.storage.CanvasExportEngine
import app.goodboy13.milton.core.storage.DocumentMetadata
import app.goodboy13.milton.core.storage.DocumentStorageManager
import app.goodboy13.milton.core.storage.ImageImportDecoder
import app.goodboy13.milton.core.storage.SavedProjectSummary
import app.goodboy13.milton.ui.state.BrushStampPreviewState
import app.goodboy13.milton.ui.state.CanvasModalDialog
import app.goodboy13.milton.ui.state.CanvasUiState
import app.goodboy13.milton.ui.state.DocumentUiState
import app.goodboy13.milton.ui.state.LayersUiState
import app.goodboy13.milton.ui.state.ToolUiState
import app.goodboy13.milton.ui.state.ViewportUiState
import app.goodboy13.milton.ui.state.WorkspaceLayoutMode
import app.goodboy13.milton.ui.state.WorkspaceWindowsState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/**
 * Android ViewModel implementing Unidirectional Data Flow (UDF) for the Milton Canvas.
 * Centralizes UI state, background storage coordination, project indexing, and export pipeline.
 */
class CanvasViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(
        CanvasUiState(
            tool = ToolUiState(
                brushType = BrushType.PENCIL,
                brushColorRgb = 0xFF333333.toInt(),
                recentColors = listOf(
                    0xFF333333.toInt(), // Graphite Default
                    0xFF111111.toInt(), // Ink Black
                    0xFFFFFFFF.toInt(), // Paper White
                    0xFFD32F2F.toInt(), // Crimson Red
                    0xFF1976D2.toInt(), // Cobalt Blue
                    0xFF388E3C.toInt(), // Forest Green
                    0xFFF57C00.toInt(), // Amber Orange
                    0xFF78909C.toInt()  // Slate Gray
                )
            ),
            viewport = ViewportUiState(
                zoomLevel = 0.5f,
                rotationDegrees = 0f,
                isCanvasFlipped = false,
                isZoomLocked = false,
                isRotationLocked = false,
                canUndo = false,
                canRedo = false,
                isZenMode = false
            ),
            document = DocumentUiState(
                documentTitle = "Untitled Artwork",
                canvasBackgroundColor = PaletteDefaults.CANVAS_BACKGROUND_DEFAULT
            )
        )
    )
    val uiState: StateFlow<CanvasUiState> = _uiState.asStateFlow()

    private val _hasUnsavedChanges = MutableStateFlow(false)
    val hasUnsavedChanges: StateFlow<Boolean> = _hasUnsavedChanges.asStateFlow()

    private val _showNewProjectDialog = MutableStateFlow(false)
    val showNewProjectDialog: StateFlow<Boolean> = _showNewProjectDialog.asStateFlow()

    private val _showLoadProjectConfirmationDialog = MutableStateFlow(false)
    val showLoadProjectConfirmationDialog: StateFlow<Boolean> = _showLoadProjectConfirmationDialog.asStateFlow()

    private val _pendingLoadProjectId = MutableStateFlow<String?>(null)
    val pendingLoadProjectId: StateFlow<String?> = _pendingLoadProjectId.asStateFlow()

    private var timelapseStore: app.goodboy13.milton.core.timelapse.TimelapseStore? = null
    private var timelapseRecorder: app.goodboy13.milton.core.timelapse.TimelapseRecorder? = null
    private var boundCanvasView: MiltonCanvasView? = null
    private var lastTimelapseEnabled: Boolean = false
    private var idlePboDrainJob: kotlinx.coroutines.Job? = null
    private val hasPendingTimelapsePbo = java.util.concurrent.atomic.AtomicBoolean(false)

    private val _pendingLoadProjectTitle = MutableStateFlow<String?>("Project")
    val pendingLoadProjectTitle: StateFlow<String?> = _pendingLoadProjectTitle.asStateFlow()

    private val _isTextInputActive = MutableStateFlow(false)
    val isTextInputActive: StateFlow<Boolean> = _isTextInputActive.asStateFlow()
    private val activeTextInputTokens = mutableSetOf<String>()

    private var appContext: Context? = null
    private var stampPreviewAutoHideJob: Job? = null
    private var toastAutoHideJob: Job? = null
    private var nextToastId: Long = 1L

    private val _toastMessage = MutableStateFlow<app.goodboy13.milton.ui.components.StudioToastMessage?>(null)
    val toastMessage: StateFlow<app.goodboy13.milton.ui.components.StudioToastMessage?> = _toastMessage.asStateFlow()

    fun showToast(text: String, isError: Boolean = false, durationMs: Long = if (isError) 3400L else 2200L) {
        val msg = app.goodboy13.milton.ui.components.StudioToastMessage(
            id = nextToastId++,
            text = text,
            isError = isError
        )
        _toastMessage.value = msg
        toastAutoHideJob?.cancel()
        toastAutoHideJob = viewModelScope.launch {
            delay(durationMs)
            if (_toastMessage.value?.id == msg.id) {
                _toastMessage.value = null
            }
        }
    }

    fun setTextInputActive(active: Boolean) {
        setTextInputActive("__default__", active)
    }

    fun setTextInputActive(token: String, active: Boolean) {
        if (active) {
            activeTextInputTokens.add(token)
        } else {
            activeTextInputTokens.remove(token)
        }
        _isTextInputActive.value = activeTextInputTokens.isNotEmpty()
    }

    fun markUnsavedChanges() {
        _hasUnsavedChanges.value = true
        _uiState.update { it.copy(document = it.document.copy(hasUnsavedChanges = true)) }
    }

    private fun setUnsavedChanges(unsaved: Boolean) {
        _hasUnsavedChanges.value = unsaved
        _uiState.update { it.copy(document = it.document.copy(hasUnsavedChanges = unsaved)) }
    }

    fun isCurrentProjectSaved(canvasView: MiltonCanvasView, storageManager: DocumentStorageManager): Boolean {
        if (!storageManager.hasCanvasContent(canvasView)) {
            return true
        }
        return storageManager.activeProjectId != null && !_hasUnsavedChanges.value
    }

    // -------------------------------------------------------------
    // Initial Session Binding
    // -------------------------------------------------------------

    fun bindCanvasEvents(canvasView: MiltonCanvasView, storageManager: DocumentStorageManager) {
        appContext = canvasView.context.applicationContext
        boundCanvasView = canvasView
        ensureTimelapseRecorder(canvasView)
        loadToolPreferences(canvasView.context.applicationContext, canvasView)
        initFromCanvasView(canvasView, storageManager)

        canvasView.renderer.onTimelapseFrameReady = { pixels ->
            timelapseRecorder?.submitCapturedPixels(pixels)
        }
        canvasView.renderer.onTimelapsePboPending = {
            hasPendingTimelapsePbo.set(true)
            viewModelScope.launch(Dispatchers.Main) {
                scheduleIdleTimelapsePboDrain(canvasView)
            }
        }
        viewModelScope.launch {
            canvasView.drawing.collect { isDrawing ->
                if (isDrawing) {
                    idlePboDrainJob?.cancel()
                } else if (hasPendingTimelapsePbo.get()) {
                    scheduleIdleTimelapsePboDrain(canvasView)
                }
            }
        }
        canvasView.onViewportSettled = {
            timelapseRecorder?.notifyDebouncedAction(300L)
            if (isNavigatorVisible) refreshNavigatorSnapshot(canvasView)
        }
        canvasView.onSurfaceSizeChanged = { w, h ->
            timelapseRecorder?.onSurfaceSizeChanged(w, h)
        }

        canvasView.onBrushSizeChangedInteractively = { newSize ->
            setBrushSize(newSize, canvasView)
        }

        canvasView.onBrushResizePreviewStateChanged = { isActive, _ ->
            setBrushStampAdjustmentPreview(isActive, "Size")
        }

        viewModelScope.launch {
            canvasView.renderer.undoRedoState.collect { state ->
                setUndoRedoState(state.canUndo, state.canRedo)
            }
        }

        viewModelScope.launch {
            canvasView.selectionManager.state.collect { selState ->
                _uiState.update { it.copy(selectionState = selState) }
            }
        }

        canvasView.renderer.undoManager.onTilesCommittedListener = { deltas ->
            markUnsavedChanges()
            storageManager.onTilesCommitted(deltas, _uiState.value.document.documentTitle, canvasView)
        }

        canvasView.renderer.onLayerThumbnailUpdated = { layerId, bitmap ->
            viewModelScope.launch(Dispatchers.Main) {
                canvasView.layerManager.updateLayerThumbnail(layerId, bitmap)
                updateLayers(
                    canvasView.layerManager.layers.toList(),
                    canvasView.layerManager.activeLayerId,
                    groups = canvasView.layerManager.groups.toList()
                )
            }
        }

        canvasView.layerManager.onLayersChangedListener = {
            val wasRestoring = storageManager.autosaveCoordinator.isRestoringSession
            viewModelScope.launch(Dispatchers.Main) {
                if (!wasRestoring) {
                    markUnsavedChanges()
                    storageManager.scheduleAutosave(_uiState.value.document.documentTitle, canvasView)
                    timelapseRecorder?.notifyDebouncedAction(260L)
                }
                canvasView.requestRedraw()
                updateLayers(
                    canvasView.layerManager.layers.toList(),
                    canvasView.layerManager.activeLayerId,
                    groups = canvasView.layerManager.groups.toList()
                )
                if (isNavigatorVisible) refreshNavigatorSnapshot(canvasView)
            }
        }

        canvasView.onViewportChanged = { zoom, rot ->
            // The view already posts to the main thread. Only selection overlays need
            // pan-only revisions, since the GL surface handles normal panning itself.
            val state = _uiState.value
            if (isNavigatorVisible || state.selectionState !is SelectionState.Idle || state.symmetry.isActive ||
                zoom != state.viewport.zoomLevel || rot != state.viewport.rotationDegrees
            ) {
                onViewportChanged(zoom, rot, if (isNavigatorVisible) canvasView.buildNavigatorSnapshot() else null)
            }
        }

        canvasView.onColorPicked = { pickedColor ->
            viewModelScope.launch(Dispatchers.Main) {
                onColorPicked(pickedColor, canvasView)
            }
        }

        canvasView.onEyedropperReticleChanged = { state ->
            onEyedropperReticleChanged(state)
        }

        canvasView.onSmudgeHoverChanged = { state ->
            onSmudgeHoverChanged(state)
        }

        canvasView.onStrokeCompleted = { strokeColor ->
            viewModelScope.launch(Dispatchers.Main) {
                markUnsavedChanges()
                onStrokeCompleted(strokeColor, storageManager)
                if (isNavigatorVisible) refreshNavigatorSnapshot(canvasView)
            }
        }

        canvasView.onAlphaLockBlockedEraser = {
            viewModelScope.launch(Dispatchers.Main) {
                showToast("Alpha locked — eraser disabled")
            }
        }
    }

    fun loadToolPreferences(context: Context, canvasView: MiltonCanvasView) {
        canvasView.loadToolPreferences(context)
        val activeType = canvasView.brushType
        val color = app.goodboy13.milton.core.preferences.ToolPreferences.loadBrushColor(context, canvasView.brushColorRgb)
        val recents = app.goodboy13.milton.core.preferences.ToolPreferences.loadRecentColors(context)
        val customPresets = app.goodboy13.milton.core.preferences.ToolPreferences.loadCustomPresets(context)
        val customPaintPresets = app.goodboy13.milton.core.preferences.ToolPreferences.loadCustomPaintPresets(context)
        canvasView.brushEngine.stabilizer = ToolPreferences.loadStabilizer(context)
        canvasView.isStrokePredictionEnabled = ToolPreferences.loadStrokePredictionEnabled(context)
        _uiState.update { state ->
            state.copy(
                stabilizer = canvasView.brushEngine.stabilizer,
                tool = state.tool.copy(
                    brushType = activeType,
                    brushSize = canvasView.brushSize,
                    brushOpacity = canvasView.brushOpacity,
                    brushHardness = canvasView.brushHardness,
                    brushSpacing = canvasView.brushSpacing,
                    brushTilt = canvasView.brushTilt,
                    brushFlow = canvasView.brushFlow,
                    brushColorRgb = color,
                    sizeBezierConfig = canvasView.sizeBezierConfig,
                    sizeVelocityBezierConfig = canvasView.sizeVelocityBezierConfig,
                    opacityBezierConfig = canvasView.opacityBezierConfig,
                    opacityVelocityBezierConfig = canvasView.opacityVelocityBezierConfig,
                    hardnessBezierConfig = canvasView.hardnessBezierConfig,
                    hardnessVelocityBezierConfig = canvasView.hardnessVelocityBezierConfig,
                    flowBezierConfig = canvasView.flowBezierConfig,
                    flowVelocityBezierConfig = canvasView.flowVelocityBezierConfig,
                    tiltBezierConfig = canvasView.tiltBezierConfig,
                    tip = canvasView.brushEngine.properties.tip,
                    tipRotation = canvasView.brushEngine.properties.tipRotation,
                    grainType = canvasView.grainType,
                    grainScale = canvasView.grainScale,
                    grainDepth = canvasView.grainDepth,
                    grainRotation = canvasView.grainRotation,
                    particleNoise = canvasView.particleNoise,
                    minDensity = canvasView.minDensity,
                    maxDensity = canvasView.maxDensity,
                    brushWetness = canvasView.brushWetness,
                    brushMultiply = canvasView.brushMultiply,
                    brushPooling = canvasView.brushPooling,
                    brushSkip = canvasView.brushSkip,
                    brushJitter = canvasView.brushJitter,
                    paperBite = canvasView.paperBite,
                    brushColorMix = canvasView.brushColorMix,
                    brushImpasto = canvasView.brushImpasto,
                    isStrokePredictionEnabled = canvasView.isStrokePredictionEnabled,
                    activePreset = canvasView.activePreset,
                    activePaintPreset = canvasView.activePaintPreset,
                    customPresets = customPresets,
                    customPaintPresets = customPaintPresets,
                    recentColors = recents
                )
            )
        }
    }

    fun initFromCanvasView(canvasView: MiltonCanvasView, storageManager: DocumentStorageManager) {
        _uiState.update { state ->
            state.copy(
                tool = state.tool.copy(
                    brushSize = canvasView.brushSize,
                    brushOpacity = canvasView.brushOpacity,
                    brushHardness = canvasView.brushHardness,
                    brushSpacing = canvasView.brushSpacing,
                    brushTilt = canvasView.brushTilt,
                    brushFlow = canvasView.brushFlow,
                    sizeBezierConfig = canvasView.sizeBezierConfig,
                    sizeVelocityBezierConfig = canvasView.sizeVelocityBezierConfig,
                    opacityBezierConfig = canvasView.opacityBezierConfig,
                    opacityVelocityBezierConfig = canvasView.opacityVelocityBezierConfig,
                    hardnessBezierConfig = canvasView.hardnessBezierConfig,
                    hardnessVelocityBezierConfig = canvasView.hardnessVelocityBezierConfig,
                    flowBezierConfig = canvasView.flowBezierConfig,
                    flowVelocityBezierConfig = canvasView.flowVelocityBezierConfig,
                    tiltBezierConfig = canvasView.tiltBezierConfig,
                    tip = canvasView.brushEngine.properties.tip,
                    tipRotation = canvasView.brushEngine.properties.tipRotation,
                    grainType = canvasView.grainType,
                    grainScale = canvasView.grainScale,
                    grainDepth = canvasView.grainDepth,
                    grainRotation = canvasView.grainRotation,
                    particleNoise = canvasView.particleNoise,
                    minDensity = canvasView.minDensity,
                    maxDensity = canvasView.maxDensity,
                    brushWetness = canvasView.brushWetness,
                    brushMultiply = canvasView.brushMultiply,
                    brushPooling = canvasView.brushPooling,
                    brushSkip = canvasView.brushSkip,
                    brushJitter = canvasView.brushJitter,
                    paperBite = canvasView.paperBite,
                    brushColorMix = canvasView.brushColorMix,
                    brushImpasto = canvasView.brushImpasto,
                    activePreset = canvasView.activePreset,
                    activePaintPreset = canvasView.activePaintPreset
                ),
                viewport = state.viewport.copy(
                    isCanvasFlipped = canvasView.isCanvasFlipped
                ),
                document = state.document.copy(
                    canvasBackgroundColor = canvasView.backgroundColorRgb
                ),
                layers = LayersUiState(
                    layers = canvasView.layerManager.layers.toList(),
                    activeLayerId = canvasView.layerManager.activeLayerId
                )
            )
        }

        viewModelScope.launch {
            if (storageManager.hasAutosaveSession()) {
                val restored = storageManager.restoreAutosaveAsync(canvasView)
                if (restored != null) {
                    for (layer in canvasView.layerManager.layers) {
                        if (layer.tileMap.getAllTiles().any { it.hasContent }) {
                            layer.isThumbnailDirty = true
                        }
                    }
                    setUnsavedChanges(restored.hasUnsavedChanges)
                    applyDocumentMetadata(restored, canvasView)
                    timelapseRecorder?.initializeForProject(
                        enabled = lastTimelapseEnabled,
                        projectKey = restored.projectId,
                        surfaceW = canvasView.width.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenWidth,
                        surfaceH = canvasView.height.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenHeight
                    )
                    canvasView.renderer.requestDirtyThumbnailCapture(canvasView)
                }
            } else {
                setUnsavedChanges(false)
                timelapseRecorder?.initializeForProject(
                    enabled = lastTimelapseEnabled,
                    projectKey = null,
                    surfaceW = canvasView.width.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenWidth,
                    surfaceH = canvasView.height.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenHeight
                )
            }
            withContext(Dispatchers.IO) {
                refreshMetricsInternal(storageManager)
            }
        }
    }

    private fun applyDocumentMetadata(metadata: DocumentMetadata, canvasView: MiltonCanvasView? = null) {
        val restoredBookmarks = metadata.bookmarks.toList()
        if (canvasView != null) {
            canvasView.bookmarks = restoredBookmarks
            canvasView.symmetryState = metadata.symmetry.sanitized()
        }
        val snapshot = if (isNavigatorVisible && canvasView != null) canvasView.buildNavigatorSnapshot() else null
        _uiState.update { state ->
            val layersState = if (canvasView != null) {
                LayersUiState(
                    layers = canvasView.layerManager.layers.toList(),
                    activeLayerId = canvasView.layerManager.activeLayerId,
                    groups = canvasView.layerManager.groups.toList()
                )
            } else {
                state.layers
            }
            state.copy(
                document = state.document.copy(
                    documentTitle = metadata.title,
                    canvasBackgroundColor = metadata.backgroundColorRgb
                ),
                viewport = state.viewport.copy(
                    zoomLevel = metadata.viewportZoom,
                    rotationDegrees = metadata.viewportRotation,
                    isCanvasFlipped = metadata.isFlippedHorizontally,
                    canUndo = false,
                    canRedo = false,
                    bookmarks = restoredBookmarks,
                    navigatorSnapshot = snapshot ?: state.viewport.navigatorSnapshot
                ),
                symmetry = metadata.symmetry.sanitized(),
                layers = layersState
            )
        }
    }

    // -------------------------------------------------------------
    // Brush & Tool Operations
    // -------------------------------------------------------------

    fun setBrushType(type: BrushType, canvasView: MiltonCanvasView) {
        if (canvasView.selectionManager.state.value is SelectionState.ActiveTransform) {
            canvasView.selectionManager.cancelTransform(canvasView)
        }
        if (canvasView.selectionManager.state.value is SelectionState.ActiveLiquify) {
            canvasView.liquifyManager.cancel(canvasView)
        }
        if (canvasView.selectionManager.state.value is SelectionState.DrawingLasso) {
            canvasView.selectionManager.cancelLasso()
        }
        if (canvasView.isEyedropperMode) {
            canvasView.isEyedropperMode = false
        }
        canvasView.brushType = type
        if (type == BrushType.LASSO || type == BrushType.LIQUIFY) {
            val defaultTargets = setOf(_uiState.value.layers.activeLayerId)
            _uiState.update { it.copy(selectedTransformLayerIds = defaultTargets) }
            canvasView.selectedTransformLayerIds = defaultTargets
        }
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveActiveBrushType(type) }
        }
        _uiState.update {
            it.copy(
                tool = it.tool.copy(
                    brushType = type,
                    isEraserMode = (type == BrushType.ERASER),
                    isEyedropperActive = false,
                    brushSize = canvasView.brushSize,
                    brushOpacity = canvasView.brushOpacity,
                    brushHardness = canvasView.brushHardness,
                    brushSpacing = canvasView.brushSpacing,
                    brushTilt = canvasView.brushTilt,
                    brushFlow = canvasView.brushFlow,
                    sizeBezierConfig = canvasView.sizeBezierConfig,
                    sizeVelocityBezierConfig = canvasView.sizeVelocityBezierConfig,
                    opacityBezierConfig = canvasView.opacityBezierConfig,
                    opacityVelocityBezierConfig = canvasView.opacityVelocityBezierConfig,
                    hardnessBezierConfig = canvasView.hardnessBezierConfig,
                    hardnessVelocityBezierConfig = canvasView.hardnessVelocityBezierConfig,
                    flowBezierConfig = canvasView.flowBezierConfig,
                    flowVelocityBezierConfig = canvasView.flowVelocityBezierConfig,
                    tiltBezierConfig = canvasView.tiltBezierConfig,
                    tip = canvasView.brushEngine.properties.tip,
                    tipRotation = canvasView.brushEngine.properties.tipRotation,
                    grainType = canvasView.grainType,
                    grainScale = canvasView.grainScale,
                    grainDepth = canvasView.grainDepth,
                    grainRotation = canvasView.grainRotation,
                    particleNoise = canvasView.particleNoise,
                    minDensity = canvasView.minDensity,
                    maxDensity = canvasView.maxDensity,
                    brushWetness = canvasView.brushWetness,
                    brushMultiply = canvasView.brushMultiply,
                    brushPooling = canvasView.brushPooling,
                    brushSkip = canvasView.brushSkip,
                    brushJitter = canvasView.brushJitter,
                    paperBite = canvasView.paperBite,
                    brushColorMix = canvasView.brushColorMix,
                    brushImpasto = canvasView.brushImpasto,
                    activePreset = canvasView.activePreset,
                    activePaintPreset = canvasView.activePaintPreset
                )
            )
        }
    }

    fun selectLasso(canvasView: MiltonCanvasView) {
        setBrushType(BrushType.LASSO, canvasView)
    }

    fun selectLiquify(canvasView: MiltonCanvasView) {
        setBrushType(BrushType.LIQUIFY, canvasView)
    }

    fun confirmActiveMode(canvasView: MiltonCanvasView) {
        when (canvasView.selectionManager.state.value) {
            is SelectionState.ActiveTransform -> commitTransform(canvasView)
            is SelectionState.ActiveLiquify -> commitLiquify(canvasView)
            else -> {}
        }
    }

    fun cancelActiveMode(canvasView: MiltonCanvasView) {
        when {
            _uiState.value.modalDialog != CanvasModalDialog.None -> dismissModalDialog()
            _uiState.value.tool.isEyedropperActive -> toggleEyedropper(canvasView)
            canvasView.selectionManager.state.value is SelectionState.ActiveTransform -> cancelTransform(canvasView)
            canvasView.selectionManager.state.value is SelectionState.ActiveLiquify -> cancelLiquify(canvasView)
            canvasView.selectionManager.state.value is SelectionState.DrawingLasso -> canvasView.selectionManager.cancelLasso()
        }
    }

    fun setModifierHeld(isHeld: Boolean, hint: String? = null) {
        val cur = _uiState.value.viewport
        if (cur.isModifierHeld != isHeld || cur.activeModifierHint != hint) {
            _uiState.update { state ->
                state.copy(viewport = state.viewport.copy(isModifierHeld = isHeld, activeModifierHint = hint))
            }
        }
    }

    fun setBrushStampAdjustmentPreview(isActive: Boolean, parameterLabel: String = "") {
        _uiState.update { state ->
            val tool = state.tool
            state.copy(
                tool = tool.copy(
                    stampPreview = BrushStampPreviewState(
                        isActive = isActive,
                        activeParameter = if (tool.brushType == BrushType.SMUDGE && parameterLabel == "Opacity")
                            "Strength" else parameterLabel,
                        sizePx = tool.brushSize,
                        opacity = tool.brushOpacity,
                        hardness = tool.brushHardness,
                        colorRgb = tool.brushColorRgb,
                        brushType = tool.brushType
                    )
                )
            )
        }
    }

    fun flashBrushStampPreview(parameterLabel: String) {
        stampPreviewAutoHideJob?.cancel()
        setBrushStampAdjustmentPreview(true, parameterLabel)
        stampPreviewAutoHideJob = viewModelScope.launch {
            delay(700L)
            setBrushStampAdjustmentPreview(false, "")
        }
    }

    fun toggleTransformLayer(layerId: Long, canvasView: MiltonCanvasView) {
        val currentSet = _uiState.value.selectedTransformLayerIds.toMutableSet()
        if (currentSet.contains(layerId)) {
            if (currentSet.size > 1) {
                currentSet.remove(layerId)
            }
        } else {
            currentSet.add(layerId)
        }
        _uiState.update { it.copy(selectedTransformLayerIds = currentSet) }
        canvasView.selectedTransformLayerIds = currentSet
    }

    fun updateTransform(
        dx: Float?, dy: Float?, sx: Float?, sy: Float?, rot: Float?, flipH: Boolean?, flipV: Boolean?,
        canvasView: MiltonCanvasView
    ) {
        canvasView.selectionManager.updateTransform(dx, dy, sx, sy, rot, flipH, flipV)
        canvasView.requestRedraw()
    }

    fun commitTransform(canvasView: MiltonCanvasView) {
        canvasView.selectionManager.commitTransform(canvasView)
    }

    fun cancelTransform(canvasView: MiltonCanvasView) {
        canvasView.selectionManager.cancelTransform(canvasView)
    }

    fun resetTransform(canvasView: MiltonCanvasView) {
        canvasView.selectionManager.resetSessionTransform()
        canvasView.requestRedraw()
    }

    fun enterLiquify(canvasView: MiltonCanvasView) {
        val current = canvasView.selectionManager.state.value
        if (current is app.goodboy13.milton.core.selection.SelectionState.ActiveTransform) {
            canvasView.liquifyManager.startLiquifyFromTransform(current.session)
            canvasView.requestRedraw()
        }
    }

    fun commitLiquify(canvasView: MiltonCanvasView) {
        canvasView.liquifyManager.commit(canvasView)
    }

    fun cancelLiquify(canvasView: MiltonCanvasView) {
        canvasView.liquifyManager.cancel(canvasView)
    }

    fun resetLiquify(canvasView: MiltonCanvasView) {
        canvasView.liquifyManager.reset()
        canvasView.requestRedraw()
    }

    fun setLiquifyMode(mode: app.goodboy13.milton.core.liquify.LiquifyMode, canvasView: MiltonCanvasView) {
        canvasView.liquifyManager.setMode(mode)
    }

    fun setLiquifyBrushSize(size: Float, canvasView: MiltonCanvasView) {
        canvasView.liquifyManager.setBrushSize(size)
    }

    fun setLiquifyBrushStrength(strength: Float, canvasView: MiltonCanvasView) {
        canvasView.liquifyManager.setBrushStrength(strength)
    }

    fun toggleLiquifyMeshGrid(show: Boolean, canvasView: MiltonCanvasView) {
        canvasView.liquifyManager.toggleMeshGrid(show)
        canvasView.requestRedraw()
    }

    fun setBrushSize(size: Float, canvasView: MiltonCanvasView) {
        canvasView.brushSize = size
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolSize(canvasView.brushType, size) }
        }
        _uiState.update { state ->
            val tool = state.tool
            val updatedPreview = if (tool.stampPreview.isActive) {
                tool.stampPreview.copy(sizePx = size)
            } else {
                tool.stampPreview
            }
            state.copy(tool = tool.copy(brushSize = size, stampPreview = updatedPreview))
        }
    }

    fun setBrushOpacity(opacity: Float, canvasView: MiltonCanvasView) {
        canvasView.brushOpacity = opacity
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolOpacity(canvasView.brushType, opacity) }
        }
        _uiState.update { state ->
            val tool = state.tool
            val updatedPreview = if (tool.stampPreview.isActive) {
                tool.stampPreview.copy(opacity = opacity)
            } else {
                tool.stampPreview
            }
            state.copy(tool = tool.copy(brushOpacity = opacity, stampPreview = updatedPreview))
        }
    }

    fun setBrushHardness(hardness: Float, canvasView: MiltonCanvasView) {
        canvasView.brushHardness = hardness
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolHardness(canvasView.brushType, hardness) }
        }
        _uiState.update { state ->
            val tool = state.tool
            val updatedPreview = if (tool.stampPreview.isActive) {
                tool.stampPreview.copy(hardness = hardness)
            } else {
                tool.stampPreview
            }
            state.copy(tool = tool.copy(brushHardness = hardness, stampPreview = updatedPreview))
        }
    }

    fun setBrushTilt(tilt: Float, canvasView: MiltonCanvasView) {
        canvasView.brushTilt = tilt
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolTilt(canvasView.brushType, tilt) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(brushTilt = tilt)) }
    }

    fun setBrushSpacing(spacing: Float, canvasView: MiltonCanvasView) {
        val clamped = spacing.coerceIn(0.02f, 0.35f)
        canvasView.brushSpacing = clamped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolSpacing(canvasView.brushType, clamped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(brushSpacing = clamped)) }
    }

    fun setBrushFlow(flow: Float, canvasView: MiltonCanvasView) {
        val clamped = flow.coerceIn(0.01f, 1f)
        canvasView.brushFlow = clamped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolFlow(canvasView.brushType, clamped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(brushFlow = clamped)) }
    }

    fun setStabilizer(value: Float, canvasView: MiltonCanvasView) {
        canvasView.brushEngine.stabilizer = value
        val stabilizer = canvasView.brushEngine.stabilizer
        ToolPreferences.saveStabilizer(canvasView.context, stabilizer)
        _uiState.update { it.copy(stabilizer = stabilizer) }
    }

    fun setBrushColor(colorRgb: Int, canvasView: MiltonCanvasView) {
        canvasView.brushColorRgb = colorRgb
        appContext?.let { ctx ->
            app.goodboy13.milton.core.preferences.ToolPreferences.saveBrushColor(ctx, colorRgb)
        }
        _uiState.update { it.copy(tool = it.tool.copy(brushColorRgb = colorRgb)) }
    }

    fun setSizeBezierConfig(config: BezierControlPoints, canvasView: MiltonCanvasView) {
        canvasView.sizeBezierConfig = config
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolSizeBezier(canvasView.brushType, config) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(sizeBezierConfig = config)) }
    }

    fun setSizeVelocityBezierConfig(config: BezierControlPoints, canvasView: MiltonCanvasView) {
        canvasView.sizeVelocityBezierConfig = config
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolSizeVelocityBezier(canvasView.brushType, config) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(sizeVelocityBezierConfig = config)) }
    }

    fun setOpacityBezierConfig(config: BezierControlPoints, canvasView: MiltonCanvasView) {
        canvasView.opacityBezierConfig = config
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolOpacityBezier(canvasView.brushType, config) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(opacityBezierConfig = config)) }
    }

    fun setOpacityVelocityBezierConfig(config: BezierControlPoints, canvasView: MiltonCanvasView) {
        canvasView.opacityVelocityBezierConfig = config
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolOpacityVelocityBezier(canvasView.brushType, config) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(opacityVelocityBezierConfig = config)) }
    }

    fun setHardnessBezierConfig(config: BezierControlPoints, canvasView: MiltonCanvasView) {
        canvasView.hardnessBezierConfig = config
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolHardnessBezier(canvasView.brushType, config) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(hardnessBezierConfig = config)) }
    }

    fun setHardnessVelocityBezierConfig(config: BezierControlPoints, canvasView: MiltonCanvasView) {
        canvasView.hardnessVelocityBezierConfig = config
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolHardnessVelocityBezier(canvasView.brushType, config) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(hardnessVelocityBezierConfig = config)) }
    }

    fun setFlowBezierConfig(config: BezierControlPoints, canvasView: MiltonCanvasView) {
        canvasView.flowBezierConfig = config
        canvasView.minDensity = config.minPercent
        canvasView.maxDensity = config.maxPercent
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) {
                saveToolFlowBezier(canvasView.brushType, config)
                saveToolMinDensity(canvasView.brushType, config.minPercent)
                saveToolMaxDensity(canvasView.brushType, config.maxPercent)
            }
        }
        _uiState.update {
            it.copy(
                tool = it.tool.copy(
                    flowBezierConfig = config,
                    minDensity = config.minPercent,
                    maxDensity = config.maxPercent
                )
            )
        }
    }

    fun setFlowVelocityBezierConfig(config: BezierControlPoints, canvasView: MiltonCanvasView) {
        canvasView.flowVelocityBezierConfig = config
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolFlowVelocityBezier(canvasView.brushType, config) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(flowVelocityBezierConfig = config)) }
    }

    fun setTiltBezierConfig(config: BezierControlPoints, canvasView: MiltonCanvasView) {
        canvasView.tiltBezierConfig = config
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolTiltBezier(canvasView.brushType, config) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(tiltBezierConfig = config)) }
    }

    fun setBrushTip(tip: BrushTip, canvasView: MiltonCanvasView) {
        when (canvasView.brushType) {
            BrushType.PENCIL -> {
                canvasView.brushEngine.properties.pencilTip = tip
                appContext?.let { ToolPreferences.editBrush(it) { savePencilTip(tip) } }
            }
            BrushType.PAINTBRUSH -> {
                canvasView.brushEngine.properties.paintTip = tip
                appContext?.let { ToolPreferences.editBrush(it) { savePaintTip(tip) } }
            }
            else -> return
        }
        val rotation = canvasView.brushEngine.properties.tipRotation
        _uiState.update { it.copy(tool = it.tool.copy(tip = tip, tipRotation = rotation)) }
    }

    fun setTipRotation(rotation: TipRotation, canvasView: MiltonCanvasView) {
        when (canvasView.brushType) {
            BrushType.PENCIL -> {
                canvasView.brushEngine.properties.pencilRotation = rotation
                appContext?.let { ToolPreferences.editBrush(it) { saveTipRotation(rotation) } }
            }
            BrushType.PAINTBRUSH -> {
                canvasView.brushEngine.properties.paintRotation = rotation
                appContext?.let { ToolPreferences.editBrush(it) { savePaintTipRotation(rotation) } }
            }
            else -> return
        }
        _uiState.update { it.copy(tool = it.tool.copy(tipRotation = rotation)) }
    }

    fun setGrainType(type: Int, canvasView: MiltonCanvasView) {
        canvasView.grainType = type
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolGrainType(canvasView.brushType, type) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(grainType = type)) }
    }

    fun setGrainScale(scale: Float, canvasView: MiltonCanvasView) {
        canvasView.grainScale = scale
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolGrainScale(canvasView.brushType, scale) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(grainScale = scale)) }
    }

    fun setGrainDepth(depth: Float, canvasView: MiltonCanvasView) {
        canvasView.grainDepth = depth
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolGrainDepth(canvasView.brushType, depth) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(grainDepth = depth)) }
    }

    fun setGrainRotation(rotationDeg: Float, canvasView: MiltonCanvasView) {
        val wrapped = ((rotationDeg % 360f) + 360f) % 360f
        canvasView.grainRotation = wrapped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolGrainRotation(canvasView.brushType, wrapped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(grainRotation = wrapped)) }
    }

    fun setParticleNoise(noise: Float, canvasView: MiltonCanvasView) {
        val clamped = noise.coerceIn(0f, 1f)
        canvasView.particleNoise = clamped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolParticleNoise(canvasView.brushType, clamped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(particleNoise = clamped)) }
    }

    fun setMinDensity(density: Float, canvasView: MiltonCanvasView) {
        val clamped = density.coerceIn(0f, 1f)
        canvasView.minDensity = clamped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolMinDensity(canvasView.brushType, clamped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(minDensity = clamped)) }
    }

    fun setMaxDensity(density: Float, canvasView: MiltonCanvasView) {
        val clamped = density.coerceIn(0f, 1f)
        canvasView.maxDensity = clamped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolMaxDensity(canvasView.brushType, clamped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(maxDensity = clamped)) }
    }

    fun setBrushWetness(wetness: Float, canvasView: MiltonCanvasView) {
        val clamped = wetness.coerceIn(0f, 1f)
        canvasView.brushWetness = clamped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolWetness(canvasView.brushType, clamped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(brushWetness = clamped)) }
    }

    fun setBrushMultiply(multiply: Float, canvasView: MiltonCanvasView) {
        val clamped = multiply.coerceIn(0f, 1f)
        canvasView.brushMultiply = clamped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolMultiply(canvasView.brushType, clamped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(brushMultiply = clamped)) }
    }

    fun setBrushPooling(pooling: Float, canvasView: MiltonCanvasView) {
        val clamped = pooling.coerceIn(0f, 1f)
        canvasView.brushPooling = clamped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolPooling(canvasView.brushType, clamped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(brushPooling = clamped)) }
    }

    fun setBrushSkip(skip: Float, canvasView: MiltonCanvasView) {
        val clamped = skip.coerceIn(0f, 1f)
        canvasView.brushSkip = clamped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolSkip(canvasView.brushType, clamped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(brushSkip = clamped)) }
    }

    fun setBrushJitter(jitter: Float, canvasView: MiltonCanvasView) {
        val clamped = jitter.coerceIn(0f, 1f)
        canvasView.brushJitter = clamped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolJitter(canvasView.brushType, clamped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(brushJitter = clamped)) }
    }

    fun setPaperBite(paperBite: Float, canvasView: MiltonCanvasView) {
        val clamped = paperBite.coerceIn(0f, 1f)
        canvasView.paperBite = clamped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolPaperBite(canvasView.brushType, clamped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(paperBite = clamped)) }
    }

    fun setBrushColorMix(colorMix: Float, canvasView: MiltonCanvasView) {
        val clamped = colorMix.coerceIn(0f, 1f)
        canvasView.brushColorMix = clamped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolColorMix(canvasView.brushType, clamped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(brushColorMix = clamped)) }
    }

    fun setBrushImpasto(impasto: Float, canvasView: MiltonCanvasView) {
        val clamped = impasto.coerceIn(0f, 1f)
        canvasView.brushImpasto = clamped
        appContext?.let { ctx ->
            ToolPreferences.editBrush(ctx) { saveToolImpasto(canvasView.brushType, clamped) }
        }
        _uiState.update { it.copy(tool = it.tool.copy(brushImpasto = clamped)) }
    }

    fun selectGraphitePreset(preset: app.goodboy13.milton.core.constants.GraphitePreset, canvasView: MiltonCanvasView) {
        val isPaint = canvasView.brushType == BrushType.PAINTBRUSH
        canvasView.brushEngine.properties.applyGraphitePreset(preset)
        canvasView.brushSize = preset.size
        canvasView.brushOpacity = preset.opacity
        canvasView.brushSpacing = preset.spacing
        canvasView.brushHardness = preset.hardness
        canvasView.particleNoise = preset.particleNoise
        canvasView.grainDepth = preset.grainDepth
        canvasView.grainType = preset.grainType
        canvasView.grainScale = preset.grainScale
        canvasView.grainRotation = preset.grainRotation
        canvasView.minDensity = preset.minDensity
        canvasView.maxDensity = preset.maxDensity
        canvasView.brushWetness = preset.wetness
        canvasView.brushMultiply = preset.multiply
        canvasView.brushPooling = preset.pooling
        canvasView.brushSkip = preset.skip
        canvasView.brushJitter = preset.jitter
        canvasView.paperBite = preset.paperBite
        canvasView.brushColorMix = preset.colorMix
        canvasView.brushImpasto = preset.impasto
        canvasView.brushTilt = preset.tilt
        canvasView.brushFlow = preset.flow
        canvasView.sizeBezierConfig = preset.sizeBezier
        canvasView.sizeVelocityBezierConfig = preset.sizeVelocityBezier
        canvasView.opacityBezierConfig = preset.opacityBezier
        canvasView.opacityVelocityBezierConfig = preset.opacityVelocityBezier
        canvasView.hardnessBezierConfig = preset.hardnessBezier
        canvasView.hardnessVelocityBezierConfig = preset.hardnessVelocityBezier
        canvasView.flowBezierConfig = preset.flowBezier
        canvasView.flowVelocityBezierConfig = preset.flowVelocityBezier
        canvasView.tiltBezierConfig = preset.tiltBezier
        if (isPaint) {
            canvasView.activePaintPreset = preset.name
        } else {
            canvasView.activePreset = preset.name
        }
        canvasView.updatePhysicsParams()

        appContext?.let { ctx ->
            canvasView.brushEngine.properties.savePreferences(ctx)
        }

        _uiState.update {
            it.copy(
                tool = it.tool.copy(
                    brushSize = preset.size,
                    brushOpacity = preset.opacity,
                    brushSpacing = preset.spacing,
                    brushHardness = preset.hardness,
                    particleNoise = preset.particleNoise,
                    grainDepth = preset.grainDepth,
                    tip = preset.tip,
                    tipRotation = preset.tipRotation,
                    grainType = preset.grainType,
                    grainScale = preset.grainScale,
                    grainRotation = preset.grainRotation,
                    minDensity = preset.minDensity,
                    maxDensity = preset.maxDensity,
                    brushWetness = preset.wetness,
                    brushMultiply = preset.multiply,
                    brushPooling = preset.pooling,
                    brushSkip = preset.skip,
                    brushJitter = preset.jitter,
                    paperBite = preset.paperBite,
                    brushColorMix = preset.colorMix,
                    brushImpasto = preset.impasto,
                    brushTilt = preset.tilt,
                    brushFlow = preset.flow,
                    sizeBezierConfig = preset.sizeBezier,
                    sizeVelocityBezierConfig = preset.sizeVelocityBezier,
                    opacityBezierConfig = preset.opacityBezier,
                    opacityVelocityBezierConfig = preset.opacityVelocityBezier,
                    hardnessBezierConfig = preset.hardnessBezier,
                    hardnessVelocityBezierConfig = preset.hardnessVelocityBezier,
                    flowBezierConfig = preset.flowBezier,
                    flowVelocityBezierConfig = preset.flowVelocityBezier,
                    tiltBezierConfig = preset.tiltBezier,
                    activePreset = if (isPaint) it.tool.activePreset else preset.name,
                    activePaintPreset = if (isPaint) preset.name else it.tool.activePaintPreset
                )
            )
        }
    }

    fun saveCurrentAsPreset(name: String, canvasView: MiltonCanvasView) {
        val isPaint = canvasView.brushType == BrushType.PAINTBRUSH
        val cleanName = name.trim().ifEmpty { "Custom Preset" }
        val newPreset = app.goodboy13.milton.core.constants.GraphitePreset(
            name = cleanName,
            tip = canvasView.brushEngine.properties.tip,
            tipRotation = canvasView.brushEngine.properties.tipRotation,
            size = canvasView.brushSize,
            opacity = canvasView.brushOpacity,
            hardness = canvasView.brushHardness,
            particleNoise = canvasView.particleNoise,
            grainDepth = canvasView.grainDepth,
            grainType = canvasView.grainType,
            grainScale = canvasView.grainScale,
            grainRotation = canvasView.grainRotation,
            minDensity = canvasView.minDensity,
            maxDensity = canvasView.maxDensity,
            wetness = canvasView.brushWetness,
            multiply = canvasView.brushMultiply,
            pooling = canvasView.brushPooling,
            skip = canvasView.brushSkip,
            jitter = canvasView.brushJitter,
            paperBite = canvasView.paperBite,
            colorMix = canvasView.brushColorMix,
            impasto = canvasView.brushImpasto,
            tilt = canvasView.brushTilt,
            flow = canvasView.brushFlow,
            spacing = canvasView.brushSpacing,
            sizeBezier = canvasView.sizeBezierConfig,
            sizeVelocityBezier = canvasView.sizeVelocityBezierConfig,
            opacityBezier = canvasView.opacityBezierConfig,
            opacityVelocityBezier = canvasView.opacityVelocityBezierConfig,
            hardnessBezier = canvasView.hardnessBezierConfig,
            hardnessVelocityBezier = canvasView.hardnessVelocityBezierConfig,
            flowBezier = canvasView.flowBezierConfig,
            flowVelocityBezier = canvasView.flowVelocityBezierConfig,
            tiltBezier = canvasView.tiltBezierConfig,
            isCustom = true
        )
        if (isPaint) {
            val updated = _uiState.value.tool.customPaintPresets.filter { it.name != newPreset.name } + newPreset
            appContext?.let { ctx ->
                app.goodboy13.milton.core.preferences.ToolPreferences.saveCustomPaintPresets(ctx, updated)
                ToolPreferences.editBrush(ctx) { saveActivePaintPreset(cleanName) }
            }
            canvasView.activePaintPreset = cleanName
            _uiState.update {
                it.copy(tool = it.tool.copy(customPaintPresets = updated, activePaintPreset = cleanName))
            }
        } else {
            val updated = _uiState.value.tool.customPresets.filter { it.name != newPreset.name } + newPreset
            appContext?.let { ctx ->
                app.goodboy13.milton.core.preferences.ToolPreferences.saveCustomPresets(ctx, updated)
                ToolPreferences.editBrush(ctx) { saveToolActivePreset(cleanName) }
            }
            canvasView.activePreset = cleanName
            _uiState.update {
                it.copy(tool = it.tool.copy(customPresets = updated, activePreset = cleanName))
            }
        }
    }

    fun deleteCustomPreset(presetName: String, canvasView: MiltonCanvasView? = null) {
        val isPaint = canvasView?.brushType == BrushType.PAINTBRUSH || _uiState.value.tool.brushType == BrushType.PAINTBRUSH
        if (isPaint) {
            val updated = _uiState.value.tool.customPaintPresets.filter { it.name != presetName }
            val wasActive = _uiState.value.tool.activePaintPreset == presetName
            val fallbackName = if (wasActive) BrushDefaults.DEFAULT_PAINT_PRESET else _uiState.value.tool.activePaintPreset
            appContext?.let { ctx ->
                app.goodboy13.milton.core.preferences.ToolPreferences.saveCustomPaintPresets(ctx, updated)
                if (wasActive) {
                    ToolPreferences.editBrush(ctx) { saveActivePaintPreset(fallbackName) }
                }
            }
            if (wasActive && canvasView != null) {
                val fallbackPreset = BrushDefaults.PAINT_PRESETS.firstOrNull { it.name == fallbackName }
                    ?: BrushDefaults.PAINT_PRESETS.first()
                selectGraphitePreset(fallbackPreset, canvasView)
                _uiState.update { it.copy(tool = it.tool.copy(customPaintPresets = updated)) }
            } else {
                _uiState.update {
                    it.copy(tool = it.tool.copy(customPaintPresets = updated, activePaintPreset = fallbackName))
                }
            }
            return
        }
        val updated = _uiState.value.tool.customPresets.filter { it.name != presetName }
        val wasActive = _uiState.value.tool.activePreset == presetName
        val fallbackName = if (wasActive) {
            BrushDefaults.DEFAULT_GRAPHITE_PRESET
        } else {
            _uiState.value.tool.activePreset
        }
        appContext?.let { ctx ->
            app.goodboy13.milton.core.preferences.ToolPreferences.saveCustomPresets(ctx, updated)
            if (wasActive) {
                ToolPreferences.editBrush(ctx) { saveToolActivePreset(fallbackName) }
            }
        }
        if (wasActive && canvasView != null) {
            val fallbackPreset = BrushDefaults.GRAPHITE_PRESETS.firstOrNull { it.name == fallbackName }
                ?: BrushDefaults.GRAPHITE_PRESETS.first()
            selectGraphitePreset(fallbackPreset, canvasView)
            _uiState.update { it.copy(tool = it.tool.copy(customPresets = updated)) }
        } else {
            _uiState.update {
                it.copy(
                    tool = it.tool.copy(
                        customPresets = updated,
                        activePreset = fallbackName
                    )
                )
            }
        }
    }

    fun toggleEyedropper(canvasView: MiltonCanvasView) {
        val sel = canvasView.selectionManager.state.value
        if (sel is SelectionState.ActiveTransform || sel is SelectionState.ActiveLiquify) {
            return
        }
        val newActive = !_uiState.value.tool.isEyedropperActive
        canvasView.isEyedropperMode = newActive
        _uiState.update { it.copy(tool = it.tool.copy(isEyedropperActive = newActive)) }
    }

    fun onColorPicked(colorRgb: Int, canvasView: MiltonCanvasView) {
        canvasView.brushColorRgb = colorRgb
        canvasView.isEyedropperMode = false
        appContext?.let { ctx ->
            app.goodboy13.milton.core.preferences.ToolPreferences.saveBrushColor(ctx, colorRgb)
        }
        _uiState.update {
            it.copy(tool = it.tool.copy(brushColorRgb = colorRgb, isEyedropperActive = false))
        }
    }

    fun onEyedropperReticleChanged(reticle: EyedropperReticleState) {
        _uiState.update { it.copy(tool = it.tool.copy(eyedropperReticleState = reticle)) }
    }

    fun onSmudgeHoverChanged(hover: SmudgeHoverState) {
        _uiState.update { it.copy(tool = it.tool.copy(smudgeHoverState = hover)) }
    }

    fun onStrokeCompleted(colorRgb: Int, storageManager: DocumentStorageManager) {
        addRecentColor(colorRgb)
        refreshProjectMetrics(storageManager)
    }

    fun addRecentColor(colorRgb: Int) {
        _uiState.update { state ->
            val updated = (listOf(colorRgb) + state.tool.recentColors.filter { it != colorRgb }).take(12)
            appContext?.let { ctx ->
                app.goodboy13.milton.core.preferences.ToolPreferences.saveRecentColors(ctx, updated)
            }
            state.copy(tool = state.tool.copy(recentColors = updated))
        }
    }

    private var previousBrushBeforeEraser: BrushType = BrushType.PENCIL

    fun cyclePenPencil(canvasView: MiltonCanvasView) {
        val next = when (_uiState.value.tool.brushType) {
            BrushType.PENCIL -> BrushType.PEN
            BrushType.PEN -> BrushType.PAINTBRUSH
            else -> BrushType.PENCIL
        }
        setBrushType(next, canvasView)
    }

    fun cycleEraser(canvasView: MiltonCanvasView) {
        val current = _uiState.value.tool.brushType
        if (current == BrushType.ERASER) {
            setBrushType(previousBrushBeforeEraser, canvasView)
        } else {
            if (current != BrushType.LASSO && current != BrushType.LIQUIFY) {
                previousBrushBeforeEraser = current
            }
            setBrushType(BrushType.ERASER, canvasView)
        }
    }

    fun selectPaintbrush(canvasView: MiltonCanvasView) {
        setBrushType(BrushType.PAINTBRUSH, canvasView)
    }

    fun swapRecentColor(canvasView: MiltonCanvasView) {
        val recents = _uiState.value.tool.recentColors
        val current = _uiState.value.tool.brushColorRgb
        val target = recents.firstOrNull { it != current }
        if (target != null) {
            setBrushColor(target, canvasView)
        }
    }

    fun resetDefaultColor(canvasView: MiltonCanvasView) {
        setBrushColor(PaletteDefaults.DEFAULT_BRUSH_COLOR, canvasView)
    }

    fun toggleStrokePrediction(canvasView: MiltonCanvasView) {
        val next = !canvasView.isStrokePredictionEnabled
        canvasView.isStrokePredictionEnabled = next
        appContext?.let { ctx ->
            app.goodboy13.milton.core.preferences.ToolPreferences.saveStrokePredictionEnabled(ctx, next)
        }
        _uiState.update { it.copy(tool = it.tool.copy(isStrokePredictionEnabled = next)) }
    }

    fun selectLayer(id: Long, canvasView: MiltonCanvasView) {
        canvasView.finishActiveSmudge()
        if (canvasView.selectionManager.state.value is SelectionState.ActiveTransform) {
            canvasView.selectionManager.commitTransform(canvasView)
        }
        if (canvasView.selectionManager.state.value is SelectionState.ActiveLiquify) {
            canvasView.liquifyManager.commit(canvasView)
        }
        canvasView.layerManager.selectLayer(id)
        val defaultTargets = setOf(id)
        _uiState.update {
            it.copy(
                layers = LayersUiState(
                    layers = canvasView.layerManager.layers.toList(),
                    activeLayerId = id,
                    groups = canvasView.layerManager.groups.toList()
                ),
                selectedTransformLayerIds = defaultTargets
            )
        }
        canvasView.selectedTransformLayerIds = defaultTargets
    }

    fun selectLayerAbove(canvasView: MiltonCanvasView) {
        val layers = canvasView.layerManager.layers
        val currentIdx = layers.indexOfFirst { it.id == canvasView.layerManager.activeLayerId }
        if (currentIdx in 0 until layers.size - 1) {
            val nextId = layers[currentIdx + 1].id
            selectLayer(nextId, canvasView)
        }
    }

    fun selectLayerBelow(canvasView: MiltonCanvasView) {
        val layers = canvasView.layerManager.layers
        val currentIdx = layers.indexOfFirst { it.id == canvasView.layerManager.activeLayerId }
        if (currentIdx > 0) {
            val prevId = layers[currentIdx - 1].id
            selectLayer(prevId, canvasView)
        }
    }

    fun clearActiveLayer(canvasView: MiltonCanvasView) {
        val activeId = canvasView.layerManager.activeLayerId
        canvasView.clearLayer(activeId)
        markUnsavedChanges()
    }

    fun addNewLayer(canvasView: MiltonCanvasView) {
        canvasView.addLayer()
        selectLayer(canvasView.layerManager.activeLayerId, canvasView)
    }

    fun deleteLayer(id: Long, canvasView: MiltonCanvasView) {
        canvasView.deleteLayer(id)
        selectLayer(canvasView.layerManager.activeLayerId, canvasView)
    }

    fun mergeDownLayer(id: Long, canvasView: MiltonCanvasView) {
        canvasView.mergeDownLayer(id)
    }

    // -------------------------------------------------------------
    // Viewport & Navigation Operations
    // -------------------------------------------------------------

    private var isNavigatorVisible: Boolean = false

    fun setNavigatorVisible(visible: Boolean, canvasView: MiltonCanvasView) {
        isNavigatorVisible = visible
        if (visible) {
            refreshNavigatorSnapshot(canvasView)
        }
    }

    fun refreshNavigatorSnapshot(canvasView: MiltonCanvasView) {
        val snapshot = canvasView.buildNavigatorSnapshot()
        _uiState.update { it.copy(viewport = it.viewport.copy(navigatorSnapshot = snapshot)) }
    }

    fun addBookmark(name: String, canvasView: MiltonCanvasView, storageManager: DocumentStorageManager) {
        val existing = _uiState.value.viewport.bookmarks
        if (existing.size >= app.goodboy13.milton.core.viewport.CanvasBookmark.MAX_BOOKMARKS) return
        val id = "bm_${System.nanoTime()}"
        val bm = canvasView.renderer.viewport.captureBookmark(id, name.trim().ifEmpty { "View ${existing.size + 1}" })
        val updated = existing + bm
        canvasView.bookmarks = updated
        _uiState.update { it.copy(viewport = it.viewport.copy(bookmarks = updated)) }
        markUnsavedChanges()
        storageManager.scheduleAutosave(_uiState.value.document.documentTitle, canvasView)
        showToast("Saved view '${bm.name}'")
    }

    fun recallBookmark(bookmark: app.goodboy13.milton.core.viewport.CanvasBookmark, animate: Boolean, canvasView: MiltonCanvasView) {
        canvasView.animateToBookmark(bookmark, animate)
        _uiState.update {
            it.copy(
                viewport = it.viewport.copy(
                    isCanvasFlipped = bookmark.isFlippedHorizontally,
                    viewportRevision = it.viewport.viewportRevision + 1L
                )
            )
        }
    }

    fun renameBookmark(id: String, newName: String, canvasView: MiltonCanvasView, storageManager: DocumentStorageManager) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val updated = _uiState.value.viewport.bookmarks.map { if (it.id == id) it.copy(name = trimmed) else it }
        canvasView.bookmarks = updated
        _uiState.update { it.copy(viewport = it.viewport.copy(bookmarks = updated)) }
        markUnsavedChanges()
        storageManager.scheduleAutosave(_uiState.value.document.documentTitle, canvasView)
    }

    fun deleteBookmark(id: String, canvasView: MiltonCanvasView, storageManager: DocumentStorageManager) {
        val updated = _uiState.value.viewport.bookmarks.filterNot { it.id == id }
        canvasView.bookmarks = updated
        _uiState.update { it.copy(viewport = it.viewport.copy(bookmarks = updated)) }
        markUnsavedChanges()
        storageManager.scheduleAutosave(_uiState.value.document.documentTitle, canvasView)
    }

    fun fitArtwork(animate: Boolean, canvasView: MiltonCanvasView) {
        if (!canvasView.fitArtwork(animate)) {
            showToast("Canvas is empty")
        }
    }

    fun panToWorld(worldX: Float, worldY: Float, canvasView: MiltonCanvasView) {
        canvasView.panToWorld(worldX, worldY)
    }

    fun setSymmetryMode(
        mode: app.goodboy13.milton.core.symmetry.SymmetryMode,
        canvasView: MiltonCanvasView,
        storageManager: DocumentStorageManager
    ) {
        val current = _uiState.value.symmetry
        val vp = canvasView.renderer.viewport
        val center = vp.screenToWorld(vp.screenWidth * 0.5f, vp.screenHeight * 0.5f)
        val axis = when {
            mode == current.mode -> current.axisWorld
            mode == app.goodboy13.milton.core.symmetry.SymmetryMode.VERTICAL -> center.x
            mode == app.goodboy13.milton.core.symmetry.SymmetryMode.HORIZONTAL -> center.y
            else -> current.axisWorld
        }
        val next = current.copy(
            mode = mode,
            axisWorld = axis,
            isEditingAxis = current.isEditingAxis && mode != app.goodboy13.milton.core.symmetry.SymmetryMode.OFF
        ).sanitized()
        canvasView.symmetryState = next
        _uiState.update { it.copy(symmetry = next) }
        markUnsavedChanges()
        storageManager.scheduleAutosave(_uiState.value.document.documentTitle, canvasView)
    }

    fun setSymmetryAxis(axisWorld: Float, canvasView: MiltonCanvasView, storageManager: DocumentStorageManager) {
        val next = _uiState.value.symmetry.copy(axisWorld = axisWorld).sanitized()
        canvasView.symmetryState = next
        _uiState.update { it.copy(symmetry = next) }
        markUnsavedChanges()
        storageManager.scheduleAutosave(_uiState.value.document.documentTitle, canvasView)
    }

    fun setSymmetryEditing(editing: Boolean, canvasView: MiltonCanvasView) {
        val next = _uiState.value.symmetry.copy(isEditingAxis = editing).sanitized()
        canvasView.symmetryState = next
        _uiState.update { it.copy(symmetry = next) }
    }

    fun centerSymmetryAxis(canvasView: MiltonCanvasView, storageManager: DocumentStorageManager) {
        val cur = _uiState.value.symmetry
        if (!cur.isActive) return
        val vp = canvasView.renderer.viewport
        val center = vp.screenToWorld(vp.screenWidth * 0.5f, vp.screenHeight * 0.5f)
        val axis = if (cur.mode == app.goodboy13.milton.core.symmetry.SymmetryMode.VERTICAL) center.x else center.y
        setSymmetryAxis(axis, canvasView, storageManager)
    }

    fun onViewportChanged(
        zoom: Float,
        rotationDegrees: Float,
        navigatorSnapshot: app.goodboy13.milton.core.viewport.NavigatorSnapshot? = null
    ) {
        _uiState.update {
            it.copy(
                viewport = it.viewport.copy(
                    zoomLevel = zoom,
                    rotationDegrees = rotationDegrees,
                    viewportRevision = it.viewport.viewportRevision + 1L,
                    navigatorSnapshot = navigatorSnapshot ?: it.viewport.navigatorSnapshot
                )
            )
        }
    }

    fun toggleZoom50or100(canvasView: MiltonCanvasView) {
        canvasView.toggleZoom50or100()
    }

    fun cycleRotation90(canvasView: MiltonCanvasView) {
        canvasView.cycleRotation90()
    }

    fun resetRotation(canvasView: MiltonCanvasView) {
        canvasView.resetRotation()
    }

    fun toggleZoomLock(canvasView: MiltonCanvasView) {
        val newLocked = !_uiState.value.viewport.isZoomLocked
        canvasView.isZoomLocked = newLocked
        _uiState.update { it.copy(viewport = it.viewport.copy(isZoomLocked = newLocked)) }
    }

    fun toggleRotationLock(canvasView: MiltonCanvasView) {
        val newLocked = !_uiState.value.viewport.isRotationLocked
        canvasView.isRotationLocked = newLocked
        _uiState.update { it.copy(viewport = it.viewport.copy(isRotationLocked = newLocked)) }
    }

    fun toggleCanvasFlip(canvasView: MiltonCanvasView) {
        val flipped = canvasView.toggleCanvasFlip()
        _uiState.update {
            it.copy(
                viewport = it.viewport.copy(
                    isCanvasFlipped = flipped,
                    viewportRevision = it.viewport.viewportRevision + 1L
                )
            )
        }
    }

    fun setWorkspaceWindows(windows: WorkspaceWindowsState) {
        _uiState.update { current ->
            val newLayout = when (val cur = current.viewport.layoutMode) {
                is WorkspaceLayoutMode.Standard -> WorkspaceLayoutMode.Standard(windows)
                is WorkspaceLayoutMode.Zen -> WorkspaceLayoutMode.Zen(savedWindows = windows)
            }
            current.copy(viewport = current.viewport.copy(layoutMode = newLayout))
        }
    }

    fun setModalDialog(dialog: CanvasModalDialog) {
        when (dialog) {
            is CanvasModalDialog.ConfirmNewProject -> _showNewProjectDialog.value = true
            is CanvasModalDialog.ConfirmLoadProject -> {
                _pendingLoadProjectId.value = dialog.projectId
                _pendingLoadProjectTitle.value = dialog.projectTitle
                _showLoadProjectConfirmationDialog.value = true
            }
            is CanvasModalDialog.None -> {
                _showNewProjectDialog.value = false
                _showLoadProjectConfirmationDialog.value = false
                _pendingLoadProjectId.value = null
                _pendingLoadProjectTitle.value = "Project"
            }
            else -> {}
        }
        _uiState.update { it.copy(modalDialog = dialog) }
    }

    fun dismissModalDialog() {
        setModalDialog(CanvasModalDialog.None)
    }

    fun setZenMode(isZen: Boolean) {
        _uiState.update { current ->
            val newLayout = if (isZen) {
                when (val cur = current.viewport.layoutMode) {
                    is WorkspaceLayoutMode.Standard -> WorkspaceLayoutMode.Zen(savedWindows = cur.windows)
                    is WorkspaceLayoutMode.Zen -> cur
                }
            } else {
                when (val cur = current.viewport.layoutMode) {
                    is WorkspaceLayoutMode.Zen -> WorkspaceLayoutMode.Standard(windows = cur.savedWindows)
                    is WorkspaceLayoutMode.Standard -> cur
                }
            }
            current.copy(viewport = current.viewport.copy(layoutMode = newLayout))
        }
    }

    fun setUndoRedoState(canUndo: Boolean, canRedo: Boolean) {
        _uiState.update {
            it.copy(viewport = it.viewport.copy(canUndo = canUndo, canRedo = canRedo))
        }
    }

    fun resetCanvas(canvasView: MiltonCanvasView) {
        canvasView.resetCanvas()
    }

    // -------------------------------------------------------------
    // Layers Operations
    // -------------------------------------------------------------

    fun updateLayers(
        layers: List<Layer>,
        activeLayerId: Long,
        canvasView: MiltonCanvasView? = null,
        groups: List<app.goodboy13.milton.core.layer.LayerGroup>? = null
    ) {
        val validIds = layers.map { it.id }.toSet()
        val currentTargets = _uiState.value.selectedTransformLayerIds.filter { it in validIds }.toSet()
        val finalTargets = if (currentTargets.isEmpty()) setOf(activeLayerId) else currentTargets
        val resolvedGroups = groups ?: canvasView?.layerManager?.groups?.toList() ?: _uiState.value.layers.groups
        _uiState.update {
            it.copy(
                layers = LayersUiState(layers = layers, activeLayerId = activeLayerId, groups = resolvedGroups),
                selectedTransformLayerIds = finalTargets
            )
        }
        canvasView?.selectedTransformLayerIds = finalTargets
    }

    fun recordGroupChange(canvasView: MiltonCanvasView, mutate: () -> Unit) {
        val before = canvasView.layerManager.captureGroupSnapshot()
        mutate()
        val after = canvasView.layerManager.captureGroupSnapshot()
        if (before != after) {
            canvasView.renderer.undoManager.pushGroupChange(before, after)
            updateLayers(canvasView.layerManager.layers.toList(), canvasView.layerManager.activeLayerId, canvasView)
            markUnsavedChanges()
        }
    }

    fun duplicateLayer(id: Long, canvasView: MiltonCanvasView) {
        if (!canvasView.layerManager.canAddLayer()) {
            showToast("Maximum 16 layers reached", isError = true)
            return
        }
        canvasView.duplicateLayer(id)
    }

    // -------------------------------------------------------------
    // Document & Project Lifecycle Operations
    // -------------------------------------------------------------

    fun setDocumentTitle(title: String, canvasView: MiltonCanvasView, storageManager: DocumentStorageManager) {
        markUnsavedChanges()
        _uiState.update { it.copy(document = it.document.copy(documentTitle = title)) }
        storageManager.scheduleAutosave(title, canvasView)
    }

    fun setCanvasBackgroundColor(colorRgb: Int, canvasView: MiltonCanvasView, storageManager: DocumentStorageManager) {
        markUnsavedChanges()
        canvasView.backgroundColorRgb = colorRgb
        _uiState.update { it.copy(document = it.document.copy(canvasBackgroundColor = colorRgb)) }
        storageManager.scheduleAutosave(_uiState.value.document.documentTitle, canvasView)
        timelapseRecorder?.notifyActionSettled()
    }

    fun setShowNewProjectDialog(show: Boolean) {
        _showNewProjectDialog.value = show
        _uiState.update {
            it.copy(modalDialog = if (show) CanvasModalDialog.ConfirmNewProject else CanvasModalDialog.None)
        }
    }

    fun handleNewProjectClick(canvasView: MiltonCanvasView, storageManager: DocumentStorageManager, onCreatedDirectly: () -> Unit) {
        if (isCurrentProjectSaved(canvasView, storageManager)) {
            createNewBlankProject(canvasView, storageManager, onCreatedDirectly)
        } else {
            setShowNewProjectDialog(true)
        }
    }

    fun setShowLoadProjectConfirmationDialog(show: Boolean) {
        _showLoadProjectConfirmationDialog.value = show
        if (!show) {
            _pendingLoadProjectId.value = null
            _pendingLoadProjectTitle.value = "Project"
        }
        _uiState.update {
            it.copy(
                modalDialog = if (show) {
                    CanvasModalDialog.ConfirmLoadProject(
                        _pendingLoadProjectId.value.orEmpty(),
                        _pendingLoadProjectTitle.value ?: "Project"
                    )
                } else {
                    CanvasModalDialog.None
                }
            )
        }
    }

    fun handleLoadProjectClick(
        canvasView: MiltonCanvasView,
        storageManager: DocumentStorageManager,
        projectId: String,
        projectTitle: String? = null,
        onLoadedDirectly: (String) -> Unit
    ) {
        if (isCurrentProjectSaved(canvasView, storageManager)) {
            loadProjectFromLibrary(canvasView, storageManager, projectId, onLoadedDirectly)
        } else {
            val title = projectTitle ?: "Project"
            _pendingLoadProjectId.value = projectId
            _pendingLoadProjectTitle.value = title
            _showLoadProjectConfirmationDialog.value = true
            _uiState.update {
                it.copy(modalDialog = CanvasModalDialog.ConfirmLoadProject(projectId, title))
            }
        }
    }

    fun createNewBlankProject(
        canvasView: MiltonCanvasView,
        storageManager: DocumentStorageManager,
        onCreated: () -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            // Clear any unsaved draft timelapse before switching so the new blank project starts clean.
            timelapseRecorder?.onProjectChanged(newProjectId = null, clearAutosaveFirst = true)
            val newMeta = storageManager.createNewBlankProject(canvasView)
            refreshMetricsInternal(storageManager)
            withContext(Dispatchers.Main) {
                setUnsavedChanges(false)
                applyDocumentMetadata(newMeta, canvasView)
                onCreated()
            }
        }
    }

    fun saveCurrentProjectToLibrary(
        canvasView: MiltonCanvasView,
        storageManager: DocumentStorageManager,
        onSaved: () -> Unit
    ) {
        _uiState.update { it.copy(document = it.document.copy(isSaving = true)) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val title = _uiState.value.document.documentTitle
                val summary = storageManager.saveCurrentProjectToLibrary(title, canvasView)
                timelapseRecorder?.promoteAutosaveToProject(summary.id)
                refreshMetricsInternal(storageManager)
                withContext(Dispatchers.Main) {
                    setUnsavedChanges(false)
                    onSaved()
                }
            } finally {
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(document = it.document.copy(isSaving = false)) }
                }
            }
        }
    }

    fun loadProjectFromLibrary(
        canvasView: MiltonCanvasView,
        storageManager: DocumentStorageManager,
        projectId: String,
        onLoaded: (String) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            timelapseRecorder?.onProjectChanged(projectId)
            val loaded = storageManager.loadProjectFromLibrary(projectId, canvasView)
            refreshMetricsInternal(storageManager)
            withContext(Dispatchers.Main) {
                setUnsavedChanges(false)
                if (loaded != null) {
                    applyDocumentMetadata(loaded, canvasView)
                    onLoaded(loaded.title)
                }
            }
        }
    }

    fun deleteProjectFromLibrary(
        storageManager: DocumentStorageManager,
        projectId: String,
        onDeleted: () -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            storageManager.deleteProjectFromLibrary(projectId)
            timelapseRecorder?.deleteProjectData(projectId)
            refreshMetricsInternal(storageManager)
            withContext(Dispatchers.Main) {
                onDeleted()
            }
        }
    }

    fun importFromMiltonZip(
        canvasView: MiltonCanvasView,
        storageManager: DocumentStorageManager,
        inputStream: InputStream,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                inputStream.use { stream ->
                    val imported = storageManager.importFromMiltonZip(stream, canvasView)
                    if (imported != null) {
                        // Imported .milton files never bundle timelapse; start them on a clean isolated draft slot
                        // so they cannot collide with an existing local project's timelapse.
                        timelapseRecorder?.onProjectChanged(newProjectId = null, clearAutosaveFirst = true)
                    }
                    refreshMetricsInternal(storageManager)
                    withContext(Dispatchers.Main) {
                        if (imported != null) {
                            setUnsavedChanges(false)
                            applyDocumentMetadata(imported, canvasView)
                            onSuccess(imported.title)
                        } else {
                            onError("Failed to import .milton project")
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onError(e.message ?: "Unknown error")
                }
            }
        }
    }

    fun importImageForTracing(
        canvasView: MiltonCanvasView,
        context: Context,
        uri: Uri,
        onError: (String) -> Unit
    ) {
        if (!canvasView.layerManager.canAddLayer()) {
            onError("Maximum layer limit reached")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val decoded = ImageImportDecoder.decodeUri(context, uri)
            withContext(Dispatchers.Main) {
                if (decoded == null) {
                    onError("Could not read image")
                    return@withContext
                }
                val started = canvasView.selectionManager.startImagePlacement(
                    canvasView = canvasView,
                    bitmap = decoded.bitmap,
                    layerName = decoded.suggestedLayerName
                )
                if (!started) {
                    onError("Maximum layer limit reached")
                } else {
                    markUnsavedChanges()
                }
            }
        }
    }

    fun exportArtworkImage(
        canvasView: MiltonCanvasView,
        storageManager: DocumentStorageManager,
        context: Context,
        isPng: Boolean,
        onComplete: (savedToPictures: Boolean) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            var bitmap: Bitmap? = null
            try {
                val title = _uiState.value.document.documentTitle
                storageManager.flushAutosaveNow(title, canvasView)

                val rendered = canvasView.renderer.renderVisibleAreaGl(
                    canvasView = canvasView,
                    maxDimension = 4096
                ) ?: CanvasExportEngine.renderVisibleAreaToBitmap(
                    viewport = canvasView.renderer.viewport,
                    layerManager = canvasView.layerManager,
                    backgroundColorRgb = canvasView.backgroundColorRgb,
                    storageManager = storageManager,
                    maxDimension = 4096,
                    groups = canvasView.layerManager.groupsMap
                )
                bitmap = rendered

                val ext = if (isPng) "png" else "jpg"
                val safeTitle = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifEmpty { "artwork" }
                val filename = "${safeTitle}_${System.currentTimeMillis()}.$ext"

                val savedUri = CanvasExportEngine.saveToPublicPictures(
                    context,
                    rendered,
                    filename,
                    isPng
                )

                withContext(Dispatchers.Main) {
                    onComplete(savedUri != null)
                }
            } catch (e: Throwable) {
                Log.e("CanvasViewModel", "Failed to export artwork image", e)
                withContext(Dispatchers.Main) {
                    showToast("Export failed: ${e.message}", isError = true)
                }
            } finally {
                bitmap?.recycle()
            }
        }
    }

    fun exportMiltonProject(
        canvasView: MiltonCanvasView,
        storageManager: DocumentStorageManager,
        context: Context,
        onComplete: (filename: String, savedToDownloads: Boolean) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            var miltonFile: File? = null
            try {
                val title = _uiState.value.document.documentTitle
                storageManager.flushAutosaveNow(title, canvasView)

                val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val safeTitle = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifEmpty { "artwork" }
                val filename = "${safeTitle}.milton"
                val outFile = File(exportDir, filename)
                miltonFile = outFile

                storageManager.exportToMiltonZip(title, canvasView, outFile)
                val savedUri = CanvasExportEngine.saveToPublicDownloads(context, outFile, filename)
                if (savedUri != null) {
                    outFile.delete()
                }

                withContext(Dispatchers.Main) {
                    onComplete(filename, savedUri != null)
                }
            } catch (e: Throwable) {
                Log.e("CanvasViewModel", "Failed to export milton project", e)
                withContext(Dispatchers.Main) {
                    showToast("Milton export failed: ${e.message}", isError = true)
                }
            } finally {
                if (miltonFile != null && miltonFile.exists() && miltonFile.length() == 0L) {
                    miltonFile.delete()
                }
            }
        }
    }

    private fun ensureTimelapseRecorder(canvasView: MiltonCanvasView) {
        if (timelapseRecorder != null) return
        val ctx = canvasView.context.applicationContext
        val store = app.goodboy13.milton.core.timelapse.TimelapseStore(ctx)
        timelapseStore = store
        val recorder = app.goodboy13.milton.core.timelapse.TimelapseRecorder(
            store = store,
            onRequestCapture = { rect ->
                val cv = boundCanvasView ?: return@TimelapseRecorder
                // Never trigger an extra multi-buffered frame while a stylus stroke is active.
                cv.renderer.requestTimelapseCapture(cv, rect, triggerRedraw = !cv.drawing.value)
            },
            onFlushPendingPbo = {
                idlePboDrainJob?.cancel()
                hasPendingTimelapsePbo.set(false)
                val cv = boundCanvasView ?: return@TimelapseRecorder
                cv.renderer.flushTimelapseCaptureSync(cv)
            },
            onCancelPendingGlCapture = {
                idlePboDrainJob?.cancel()
                hasPendingTimelapsePbo.set(false)
                boundCanvasView?.renderer?.cancelPendingTimelapseCapture()
            },
            onRecycleBuffer = { buffer ->
                boundCanvasView?.renderer?.sceneRenderer?.timelapseCapture?.recycleBuffer(buffer)
            }
        )
        timelapseRecorder = recorder
        viewModelScope.launch {
            recorder.state.collect { tlState ->
                boundCanvasView?.renderer?.activeTimelapseCaptureRect =
                    (tlState as? app.goodboy13.milton.core.timelapse.TimelapseState.Recording)?.captureRect
                _uiState.update { it.copy(timelapse = tlState) }
            }
        }
    }

    private fun scheduleIdleTimelapsePboDrain(canvasView: MiltonCanvasView) {
        idlePboDrainJob?.cancel()
        idlePboDrainJob = viewModelScope.launch(Dispatchers.Main) {
            kotlinx.coroutines.delay(220L)
            if (!canvasView.drawing.value && hasPendingTimelapsePbo.compareAndSet(true, false)) {
                canvasView.renderer.requestTimelapsePboDrain(canvasView)
            }
        }
    }

    fun setTimelapseEnabled(enabled: Boolean, canvasView: MiltonCanvasView) {
        lastTimelapseEnabled = enabled
        ensureTimelapseRecorder(canvasView)
        val w = canvasView.width.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenWidth
        val h = canvasView.height.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenHeight
        timelapseRecorder?.onSurfaceSizeChanged(w, h)
        timelapseRecorder?.setEnabled(enabled)
    }

    fun toggleTimelapseAdjustArea() {
        val recorder = timelapseRecorder ?: return
        val cur = recorder.state.value
        if (cur is app.goodboy13.milton.core.timelapse.TimelapseState.IdleEmpty) {
            recorder.setAdjustingArea(!cur.isAdjustingArea)
        }
    }

    fun setTimelapseAdjustingArea(adjusting: Boolean) {
        timelapseRecorder?.setAdjustingArea(adjusting)
    }

    fun updateTimelapseCaptureRect(rect: app.goodboy13.milton.core.timelapse.CaptureRectPx) {
        timelapseRecorder?.updateCaptureRect(rect)
    }

    fun beginTimelapseMoveArea(canvasView: MiltonCanvasView): Boolean {
        val w = canvasView.width.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenWidth
        val h = canvasView.height.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenHeight
        timelapseRecorder?.onSurfaceSizeChanged(w, h)
        return timelapseRecorder?.beginMoveArea() ?: false
    }

    fun updateTimelapseMovePosition(left: Int, top: Int) {
        timelapseRecorder?.updateMovePosition(left, top)
    }

    fun confirmTimelapseMoveArea() {
        timelapseRecorder?.confirmMoveArea()
    }

    fun cancelTimelapseMoveArea() {
        timelapseRecorder?.cancelMoveArea()
    }

    fun startTimelapse(quality: app.goodboy13.milton.core.timelapse.TimelapseFrameQuality, canvasView: MiltonCanvasView) {
        ensureTimelapseRecorder(canvasView)
        val w = canvasView.width.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenWidth
        val h = canvasView.height.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenHeight
        timelapseRecorder?.onSurfaceSizeChanged(w, h)
        timelapseRecorder?.start(quality = quality, replaceExisting = true)
    }

    fun pauseTimelapse() {
        timelapseRecorder?.pause()
    }

    fun resumeTimelapse(canvasView: MiltonCanvasView) {
        val w = canvasView.width.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenWidth
        val h = canvasView.height.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenHeight
        timelapseRecorder?.onSurfaceSizeChanged(w, h)
        timelapseRecorder?.resume()
    }

    fun stopTimelapse() {
        timelapseRecorder?.stop()
    }

    fun clearTimelapse() {
        timelapseRecorder?.clear()
    }

    fun cancelTimelapseExport() {
        timelapseRecorder?.cancelExport()
    }

    suspend fun flushTimelapseForLifecycle(canvasView: MiltonCanvasView) {
        timelapseRecorder?.pause(app.goodboy13.milton.core.timelapse.TimelapsePauseReason.APP_PAUSED)
        canvasView.renderer.flushTimelapseCaptureSync(canvasView, timeoutMs = 800L)
        timelapseRecorder?.awaitPendingEncodes()
    }

    fun resumeTimelapseForLifecycle(canvasView: MiltonCanvasView) {
        val w = canvasView.width.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenWidth
        val h = canvasView.height.takeIf { it > 1 } ?: canvasView.renderer.viewport.screenHeight
        timelapseRecorder?.onSurfaceSizeChanged(w, h)
        timelapseRecorder?.resumeIfAppPaused()
    }

    fun exportTimelapseMp4(
        context: Context,
        config: app.goodboy13.milton.core.timelapse.TimelapseExportConfig,
        onComplete: (savedToMovies: Boolean) -> Unit,
        onError: (String) -> Unit
    ) {
        val recorder = timelapseRecorder ?: run {
            onError("Timelapse is not initialized")
            return
        }
        if (recorder.state.value is app.goodboy13.milton.core.timelapse.TimelapseState.Exporting ||
            app.goodboy13.milton.core.timelapse.TimelapseRecorder.isExportInFlight()
        ) {
            onError("An export is already in progress")
            return
        }
        val appCtx = context.applicationContext
        val title = _uiState.value.document.documentTitle
        val safeTitle = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifEmpty { "artwork" }
        val filename = "${safeTitle}_timelapse_${System.currentTimeMillis()}.mp4"
        val exportDir = File(appCtx.cacheDir, "exports").apply { mkdirs() }
        val outputFile = File(exportDir, filename)

        app.goodboy13.milton.core.timelapse.TimelapseExportService.setCancelHandler {
            app.goodboy13.milton.core.timelapse.TimelapseRecorder.cancelActiveExport()
        }
        app.goodboy13.milton.core.timelapse.TimelapseExportService.start(appCtx, title)

        var savedPublicUri: android.net.Uri? = null
        recorder.exportToMp4(
            config = config,
            backgroundColorRgb = _uiState.value.document.canvasBackgroundColor,
            outputFile = outputFile,
            onPostProcessFile = { file ->
                savedPublicUri = app.goodboy13.milton.core.timelapse.TimelapseVideoExporter.saveToPublicMovies(
                    appCtx,
                    file,
                    filename
                )
                if (savedPublicUri != null) {
                    file.delete()
                }
            },
            onProgress = { done, total ->
                app.goodboy13.milton.core.timelapse.TimelapseExportService.updateProgress(done, total)
            },
            onSuccess = {
                val saved = savedPublicUri != null
                val msg = if (saved) {
                    "Saved $filename to Movies/Milton"
                } else {
                    "Export finished ($filename)"
                }
                app.goodboy13.milton.core.timelapse.TimelapseExportService.finish(appCtx, success = saved, message = msg)
                app.goodboy13.milton.core.timelapse.TimelapseExportService.setCancelHandler(null)
                onComplete(saved)
            },
            onError = { msg ->
                app.goodboy13.milton.core.timelapse.TimelapseExportService.finish(appCtx, success = false, message = msg)
                app.goodboy13.milton.core.timelapse.TimelapseExportService.setCancelHandler(null)
                onError(msg)
            },
            onCancelled = {
                app.goodboy13.milton.core.timelapse.TimelapseExportService.finish(appCtx, success = false, message = "")
                app.goodboy13.milton.core.timelapse.TimelapseExportService.setCancelHandler(null)
            }
        )
    }

    override fun onCleared() {
        idlePboDrainJob?.cancel()
        timelapseRecorder?.release()
        super.onCleared()
    }

    fun refreshProjectMetrics(storageManager: DocumentStorageManager) {
        viewModelScope.launch(Dispatchers.IO) {
            refreshMetricsInternal(storageManager)
        }
    }

    private fun refreshMetricsInternal(storageManager: DocumentStorageManager) {
        val list = storageManager.listSavedProjects()
        val totalBytes = storageManager.getTotalSavedProjectsDiskSizeBytes()
        val curBytes = storageManager.getCurrentProjectDiskSizeBytes()
        val ram = storageManager.getAppRamUsageMb()

        _uiState.update { state ->
            state.copy(
                document = state.document.copy(
                    savedProjects = list,
                    totalSavedProjectsSize = storageManager.formatFileSize(totalBytes),
                    currentProjectDiskSize = storageManager.formatFileSize(curBytes),
                    appRamUsageMb = ram
                )
            )
        }
    }
}
