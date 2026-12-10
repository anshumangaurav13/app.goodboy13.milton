package app.goodboy13.milton.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.layer.Layer
import app.goodboy13.milton.core.model.BezierControlPoints
import app.goodboy13.milton.core.preferences.ToolPreferences
import app.goodboy13.milton.core.selection.SelectionState
import app.goodboy13.milton.core.storage.SavedProjectSummary
import app.goodboy13.milton.core.viewport.Viewport
import app.goodboy13.milton.ui.components.FloatingWindowState
import app.goodboy13.milton.ui.components.LayersFloatingWindow
import app.goodboy13.milton.ui.components.LiquifyOverlay
import app.goodboy13.milton.ui.components.ToolParametersFloatingWindow
import app.goodboy13.milton.ui.components.TransformGizmoOverlay
import app.goodboy13.milton.ui.components.rememberDpFloatingWindowState
import app.goodboy13.milton.ui.dialogs.KeyboardShortcutsDialog
import app.goodboy13.milton.ui.palette.ColorPaletteFloatingWindow
import app.goodboy13.milton.ui.rail.TabletToolRail
import app.goodboy13.milton.ui.reference.ReferenceImageItem
import app.goodboy13.milton.ui.reference.ReferenceImageLoader
import app.goodboy13.milton.ui.reference.ReferenceImageOverlay
import app.goodboy13.milton.ui.reticle.EyedropperReticleOverlay
import app.goodboy13.milton.ui.state.CanvasUiActions
import app.goodboy13.milton.ui.state.CanvasUiState
import app.goodboy13.milton.ui.state.DocumentActions
import app.goodboy13.milton.ui.state.DocumentUiState
import app.goodboy13.milton.ui.state.LayerActions
import app.goodboy13.milton.ui.state.LayersUiState
import app.goodboy13.milton.ui.state.ToolActions
import app.goodboy13.milton.ui.state.ToolUiState
import app.goodboy13.milton.ui.state.ViewportActions
import app.goodboy13.milton.ui.state.ViewportUiState
import app.goodboy13.milton.ui.state.WorkspaceLayoutMode
import app.goodboy13.milton.ui.state.WorkspaceWindowsState
import app.goodboy13.milton.ui.theme.DockedCorner
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import app.goodboy13.milton.ui.theme.dockedEdgeBorder
import app.goodboy13.milton.ui.topbar.TabletTopBar
import app.goodboy13.milton.ui.topbar.TabletTopLeftBar

val QUICK_PALETTE_COLORS = PaletteDefaults.QUICK_PALETTE_COLORS

private const val WIN_TOOL_PARAMS = "tool_params"
private const val WIN_COLOR_PALETTE = "color_palette"
private const val WIN_LAYERS = "layers"

/**
 * Main Milton Tablet studio shell combining canvas chrome, floating windows with z-ordering
 * and layout persistence, reference overlays, and modal transform/liquify docks.
 */
@Composable
fun MiltonTabletUi(
    state: CanvasUiState,
    actions: CanvasUiActions,
    viewport: Viewport? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    var referenceImages by remember { mutableStateOf<List<ReferenceImageItem>>(emptyList()) }
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val item = ReferenceImageLoader.loadFromUri(context, uri)
            if (item != null) {
                val cascade = with(density) { ((referenceImages.size % 5) * 18).dp.toPx() }
                item.offsetX += cascade
                item.offsetY += cascade
                referenceImages = referenceImages + item
            }
        }
    }

    val savedToolLayout = remember {
        ToolPreferences.loadFloatingWindowLayout(context, WIN_TOOL_PARAMS, defaultXDp = 56f, defaultYDp = 46f)
    }
    val savedColorLayout = remember {
        ToolPreferences.loadFloatingWindowLayout(context, WIN_COLOR_PALETTE, defaultXDp = 280f, defaultYDp = 46f)
    }
    val savedLayersLayout = remember {
        ToolPreferences.loadFloatingWindowLayout(context, WIN_LAYERS, defaultXDp = 700f, defaultYDp = 46f)
    }

    val initialWindows = remember {
        WorkspaceWindowsState(
            toolParameters = savedToolLayout.isOpen,
            colorPalette = savedColorLayout.isOpen,
            layers = savedLayersLayout.isOpen
        )
    }

    var workspaceLayout by remember {
        mutableStateOf<WorkspaceLayoutMode>(
            if (state.viewport.isZenMode) WorkspaceLayoutMode.Zen(savedWindows = initialWindows)
            else WorkspaceLayoutMode.Standard(windows = initialWindows)
        )
    }

    var windowZOrder by remember {
        mutableStateOf(listOf(WIN_TOOL_PARAMS, WIN_COLOR_PALETTE, WIN_LAYERS))
    }

    fun bringWindowToFront(windowId: String) {
        if (windowZOrder.lastOrNull() != windowId) {
            windowZOrder = windowZOrder.filter { it != windowId } + windowId
        }
    }

    fun windowZIndex(windowId: String): Float {
        val idx = windowZOrder.indexOf(windowId)
        return 10f + if (idx >= 0) idx.toFloat() else 0f
    }

    val toolParamsWindowState = rememberDpFloatingWindowState(
        initialXDp = savedToolLayout.xDp.dp,
        initialYDp = savedToolLayout.yDp.dp,
        initialMinimized = savedToolLayout.isMinimized,
        hasSavedPosition = savedToolLayout.hasSavedPosition
    )
    val colorWindowState = rememberDpFloatingWindowState(
        initialXDp = savedColorLayout.xDp.dp,
        initialYDp = savedColorLayout.yDp.dp,
        initialMinimized = savedColorLayout.isMinimized,
        hasSavedPosition = savedColorLayout.hasSavedPosition
    )
    val layersWindowState = rememberDpFloatingWindowState(
        initialXDp = savedLayersLayout.xDp.dp,
        initialYDp = savedLayersLayout.yDp.dp,
        initialMinimized = savedLayersLayout.isMinimized,
        anchorEndMarginDp = 12.dp,
        hasSavedPosition = savedLayersLayout.hasSavedPosition
    )

    fun persistWindow(windowKey: String, winState: FloatingWindowState, isOpen: Boolean) {
        with(density) {
            ToolPreferences.saveFloatingWindowLayout(
                context = context,
                windowKey = windowKey,
                xDp = winState.offsetX.toDp().value,
                yDp = winState.offsetY.toDp().value,
                isOpen = isOpen,
                isMinimized = winState.isMinimized
            )
        }
    }

    val showToolParametersWindow = (workspaceLayout as? WorkspaceLayoutMode.Standard)?.windows?.toolParameters == true
    val showColorPaletteWindow = (workspaceLayout as? WorkspaceLayoutMode.Standard)?.windows?.colorPalette == true
    val showLayersWindow = (workspaceLayout as? WorkspaceLayoutMode.Standard)?.windows?.layers == true

    var showKeyboardShortcutsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.viewport.isZenMode) {
        workspaceLayout = if (state.viewport.isZenMode) {
            when (val cur = workspaceLayout) {
                is WorkspaceLayoutMode.Standard -> WorkspaceLayoutMode.Zen(savedWindows = cur.windows)
                is WorkspaceLayoutMode.Zen -> cur
            }
        } else {
            when (val cur = workspaceLayout) {
                is WorkspaceLayoutMode.Zen -> WorkspaceLayoutMode.Standard(windows = cur.savedWindows)
                is WorkspaceLayoutMode.Standard -> cur
            }
        }
    }

    LaunchedEffect(
        showLayersWindow,
        layersWindowState.isMinimized,
        state.viewport.isZenMode
    ) {
        val visible = !state.viewport.isZenMode && showLayersWindow && !layersWindowState.isMinimized
        actions.layers.onLayersPanelVisibleChanged(visible)
    }

    // Persist minimize/open changes cleanly
    LaunchedEffect(
        showToolParametersWindow,
        toolParamsWindowState.isMinimized,
        showColorPaletteWindow,
        colorWindowState.isMinimized,
        showLayersWindow,
        layersWindowState.isMinimized
    ) {
        val currentWindows = when (val mode = workspaceLayout) {
            is WorkspaceLayoutMode.Standard -> mode.windows
            is WorkspaceLayoutMode.Zen -> mode.savedWindows
        }
        persistWindow(WIN_TOOL_PARAMS, toolParamsWindowState, currentWindows.toolParameters)
        persistWindow(WIN_COLOR_PALETTE, colorWindowState, currentWindows.colorPalette)
        persistWindow(WIN_LAYERS, layersWindowState, currentWindows.layers)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerW = constraints.maxWidth
        val containerH = constraints.maxHeight

        // 0a. Floating Reference Images Overlay
        if (referenceImages.isNotEmpty()) {
            ReferenceImageOverlay(
                referenceImages = referenceImages,
                containerWidth = containerW,
                containerHeight = containerH,
                onBringToFront = { item ->
                    if (referenceImages.lastOrNull()?.id != item.id) {
                        referenceImages = referenceImages.filter { it.id != item.id } + item
                    }
                },
                onRemove = { toRemove ->
                    referenceImages = referenceImages.filter { it.id != toRemove.id }
                }
            )
        }

        // 0b. Top Left Document Header Bar
        AnimatedVisibility(
            visible = !state.viewport.isZenMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 0.dp, start = 0.dp)
        ) {
            TabletTopLeftBar(
                documentTitle = state.document.documentTitle,
                onTitleChange = actions.document.onTitleChange,
                onNewProjectClick = actions.document.onNewProjectClick,
                onManualSave = actions.document.onManualSave,
                savedProjects = state.document.savedProjects,
                totalSavedProjectsSize = state.document.totalSavedProjectsSize,
                currentProjectDiskSize = state.document.currentProjectDiskSize,
                appRamUsageMb = state.document.appRamUsageMb,
                onLoadProject = actions.document.onLoadProject,
                onDeleteSavedProject = actions.document.onDeleteSavedProject,
                onMenuOpened = actions.document.onMenuOpened,
                onExportMilton = actions.document.onExportMilton,
                onExportPng = actions.document.onExportPng,
                onExportJpg = actions.document.onExportJpg,
                onImportMilton = actions.document.onImportMilton,
                onImportImage = actions.document.onImportImage,
                hasReferenceImages = referenceImages.isNotEmpty(),
                onAddReferenceImage = { imagePickerLauncher.launch("image/*") },
                onClearReferenceImages = { referenceImages = emptyList() },
                isStrokePredictionEnabled = state.tool.isStrokePredictionEnabled,
                onToggleStrokePrediction = actions.tool.onToggleStrokePrediction,
                onShowKeyboardShortcuts = { showKeyboardShortcutsDialog = true },
                onIsEditingTitleChange = actions.document.onTextInputActiveChanged
            )
        }

        // 0c. Selection & Free Transform / Liquify Overlay
        if (viewport != null && state.selectionState !is SelectionState.Idle) {
            if (state.selectionState is SelectionState.ActiveLiquify) {
                LiquifyOverlay(
                    session = state.selectionState.session,
                    revision = state.selectionState.revision,
                    viewport = viewport,
                    onModeChange = actions.liquify.onModeChange,
                    onSizeChange = actions.liquify.onSizeChange,
                    onStrengthChange = actions.liquify.onStrengthChange,
                    onToggleMeshGrid = actions.liquify.onToggleMeshGrid,
                    onReset = actions.liquify.onResetLiquify,
                    onCancel = actions.liquify.onCancelLiquify,
                    onCommit = actions.liquify.onCommitLiquify,
                    isCanvasFlipped = state.viewport.isCanvasFlipped
                )
            } else {
                TransformGizmoOverlay(
                    selectionState = state.selectionState,
                    viewport = viewport,
                    onUpdateTransform = actions.transform.onUpdateTransform,
                    onCommit = actions.transform.onCommitTransform,
                    onCancel = actions.transform.onCancelTransform,
                    onReset = actions.transform.onResetTransform,
                    onEnterLiquify = actions.liquify.onEnterLiquify,
                    isCanvasFlipped = state.viewport.isCanvasFlipped,
                    onToggleFlipCanvas = actions.viewport.onToggleFlipCanvas,
                    isModifierHeld = state.viewport.isModifierHeld
                )
            }
        }

        // 1. Left Vertical Tool Rail
        AnimatedVisibility(
            visible = !state.viewport.isZenMode,
            enter = fadeIn() + slideInHorizontally { -it },
            exit = fadeOut() + slideOutHorizontally { -it },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 0.dp)
        ) {
            TabletToolRail(
                activeBrush = state.tool.brushType,
                onSelectBrush = actions.tool.onBrushTypeChange,
                onOpenToolParameters = {
                    val cur = workspaceLayout
                    if (cur is WorkspaceLayoutMode.Standard) {
                        val opening = !cur.windows.toolParameters
                        if (opening) bringWindowToFront(WIN_TOOL_PARAMS)
                        workspaceLayout = cur.copy(windows = cur.windows.copy(toolParameters = opening))
                    }
                },
                size = state.tool.brushSize,
                onSizeChange = actions.tool.onBrushSizeChange,
                opacity = state.tool.brushOpacity,
                onOpacityChange = actions.tool.onBrushOpacityChange,
                colorRgb = state.tool.brushColorRgb,
                onOpenColorPicker = {
                    val cur = workspaceLayout
                    if (cur is WorkspaceLayoutMode.Standard) {
                        val opening = !cur.windows.colorPalette
                        if (opening) bringWindowToFront(WIN_COLOR_PALETTE)
                        workspaceLayout = cur.copy(windows = cur.windows.copy(colorPalette = opening))
                    }
                }
            )
        }

        // 2. Floating Draggable Tool Parameters Window
        if (!state.viewport.isZenMode && showToolParametersWindow) {
            ToolParametersFloatingWindow(
                brushType = state.tool.brushType,
                brushSize = state.tool.brushSize,
                onBrushSizeChange = actions.tool.onBrushSizeChange,
                brushOpacity = state.tool.brushOpacity,
                onBrushOpacityChange = actions.tool.onBrushOpacityChange,
                brushHardness = state.tool.brushHardness,
                onBrushHardnessChange = actions.tool.onBrushHardnessChange,
                brushTilt = state.tool.brushTilt,
                onBrushTiltChange = actions.tool.onBrushTiltChange,
                brushFlow = state.tool.brushFlow,
                onBrushFlowChange = actions.tool.onBrushFlowChange,
                brushStabilizer = state.tool.brushStabilizer,
                onBrushStabilizerChange = actions.tool.onBrushStabilizerChange,
                brushColorRgb = state.tool.brushColorRgb,
                sizeBezierConfig = state.tool.sizeBezierConfig,
                onSizeBezierConfigChange = actions.tool.onSizeBezierConfigChange,
                sizeVelocityBezierConfig = state.tool.sizeVelocityBezierConfig,
                onSizeVelocityBezierConfigChange = actions.tool.onSizeVelocityBezierConfigChange,
                opacityBezierConfig = state.tool.opacityBezierConfig,
                onOpacityBezierConfigChange = actions.tool.onOpacityBezierConfigChange,
                opacityVelocityBezierConfig = state.tool.opacityVelocityBezierConfig,
                onOpacityVelocityBezierConfigChange = actions.tool.onOpacityVelocityBezierConfigChange,
                hardnessBezierConfig = state.tool.hardnessBezierConfig,
                onHardnessBezierConfigChange = actions.tool.onHardnessBezierConfigChange,
                hardnessVelocityBezierConfig = state.tool.hardnessVelocityBezierConfig,
                onHardnessVelocityBezierConfigChange = actions.tool.onHardnessVelocityBezierConfigChange,
                flowBezierConfig = state.tool.flowBezierConfig,
                onFlowBezierConfigChange = actions.tool.onFlowBezierConfigChange,
                flowVelocityBezierConfig = state.tool.flowVelocityBezierConfig,
                onFlowVelocityBezierConfigChange = actions.tool.onFlowVelocityBezierConfigChange,
                tiltBezierConfig = state.tool.tiltBezierConfig,
                onTiltBezierConfigChange = actions.tool.onTiltBezierConfigChange,
                grainType = state.tool.grainType,
                onGrainTypeChange = actions.tool.onGrainTypeChange,
                grainScale = state.tool.grainScale,
                onGrainScaleChange = actions.tool.onGrainScaleChange,
                grainDepth = state.tool.grainDepth,
                onGrainDepthChange = actions.tool.onGrainDepthChange,
                particleNoise = state.tool.particleNoise,
                onParticleNoiseChange = actions.tool.onParticleNoiseChange,
                minDensity = state.tool.minDensity,
                onMinDensityChange = actions.tool.onMinDensityChange,
                maxDensity = state.tool.maxDensity,
                onMaxDensityChange = actions.tool.onMaxDensityChange,
                brushWetness = state.tool.brushWetness,
                onBrushWetnessChange = actions.tool.onBrushWetnessChange,
                brushMultiply = state.tool.brushMultiply,
                onBrushMultiplyChange = actions.tool.onBrushMultiplyChange,
                activePreset = state.tool.activePreset,
                onSelectGraphitePreset = actions.tool.onSelectGraphitePreset,
                customPresets = state.tool.customPresets,
                onSaveCustomPreset = actions.tool.onSaveCustomPreset,
                onDeleteCustomPreset = actions.tool.onDeleteCustomPreset,
                onTextInputActiveChanged = actions.document.onTextInputActiveChanged,
                onClose = {
                    val cur = workspaceLayout
                    if (cur is WorkspaceLayoutMode.Standard) {
                        workspaceLayout = cur.copy(windows = cur.windows.copy(toolParameters = false))
                    }
                },
                containerWidth = containerW,
                containerHeight = containerH,
                state = toolParamsWindowState,
                onBringToFront = { bringWindowToFront(WIN_TOOL_PARAMS) },
                onDragFinished = { persistWindow(WIN_TOOL_PARAMS, toolParamsWindowState, true) },
                modifier = Modifier.zIndex(windowZIndex(WIN_TOOL_PARAMS))
            )
        }

        // 3. Top Right Header Bar / Zen Mode Exit
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 0.dp, end = 0.dp)
        ) {
            if (!state.viewport.isZenMode) {
                TabletTopBar(
                    canUndo = state.viewport.canUndo,
                    onUndo = actions.viewport.onUndo,
                    canRedo = state.viewport.canRedo,
                    onRedo = actions.viewport.onRedo,
                    isCanvasFlipped = state.viewport.isCanvasFlipped,
                    onToggleFlipCanvas = actions.viewport.onToggleFlipCanvas,
                    zoomLevel = state.viewport.zoomLevel,
                    isZoomLocked = state.viewport.isZoomLocked,
                    onToggleZoomLock = actions.viewport.onToggleZoomLock,
                    rotationDegrees = state.viewport.rotationDegrees,
                    isRotationLocked = state.viewport.isRotationLocked,
                    onToggleRotationLock = actions.viewport.onToggleRotationLock,
                    isLayersOpen = showLayersWindow,
                    onToggleLayers = {
                        val cur = workspaceLayout
                        if (cur is WorkspaceLayoutMode.Standard) {
                            val opening = !cur.windows.layers
                            if (opening) bringWindowToFront(WIN_LAYERS)
                            workspaceLayout = cur.copy(windows = cur.windows.copy(layers = opening))
                        }
                    },
                    onResetCanvas = actions.viewport.onResetCanvas,
                    onToggleZenMode = { actions.viewport.onToggleZenMode(true) }
                )
            } else {
                val zenExitShape = RoundedCornerShape(
                    topStart = 0.dp,
                    topEnd = 0.dp,
                    bottomStart = MiltonUiTokens.RadiusDock,
                    bottomEnd = 0.dp
                )
                Surface(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(zenExitShape)
                        .clickable { actions.viewport.onToggleZenMode(false) }
                        .dockedEdgeBorder(DockedCorner.TOP_RIGHT),
                    color = MiltonUiTokens.SurfaceZenExit,
                    shadowElevation = 8.dp,
                    shape = zenExitShape
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.FullscreenExit,
                            contentDescription = "Exit Fullscreen",
                            tint = MiltonUiTokens.TextPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }

        // 4. Floating Draggable Color Palette Window
        if (!state.viewport.isZenMode && showColorPaletteWindow) {
            ColorPaletteFloatingWindow(
                currentColorRgb = state.tool.brushColorRgb,
                onColorSelected = actions.tool.onBrushColorChange,
                recentColors = state.tool.recentColors,
                isEyedropperActive = state.tool.isEyedropperActive,
                onToggleEyedropper = actions.tool.onToggleEyedropper,
                onTextInputActiveChanged = actions.document.onTextInputActiveChanged,
                onClose = {
                    val cur = workspaceLayout
                    if (cur is WorkspaceLayoutMode.Standard) {
                        workspaceLayout = cur.copy(windows = cur.windows.copy(colorPalette = false))
                    }
                },
                containerWidth = containerW,
                containerHeight = containerH,
                state = colorWindowState,
                onBringToFront = { bringWindowToFront(WIN_COLOR_PALETTE) },
                onDragFinished = { persistWindow(WIN_COLOR_PALETTE, colorWindowState, true) },
                modifier = Modifier.zIndex(windowZIndex(WIN_COLOR_PALETTE))
            )
        }

        // 5. Floating Draggable Layers Window
        if (!state.viewport.isZenMode && showLayersWindow) {
            LayersFloatingWindow(
                layers = state.layers.layers,
                activeLayerId = state.layers.activeLayerId,
                isTransformMode = (state.tool.brushType == BrushType.LASSO || state.tool.brushType == BrushType.LIQUIFY),
                selectedTransformLayerIds = state.selectedTransformLayerIds,
                onToggleTransformLayer = actions.layers.onToggleTransformLayer,
                onSelectLayer = actions.layers.onSelectLayer,
                onAddLayer = actions.layers.onAddLayer,
                onImportImage = actions.document.onImportImage,
                onDeleteLayer = actions.layers.onDeleteLayer,
                onMergeDownLayer = actions.layers.onMergeDownLayer,
                onClearLayer = actions.layers.onClearLayer,
                onRenameLayer = actions.layers.onRenameLayer,
                onToggleVisibility = actions.layers.onToggleLayerVisibility,
                onOpacityChange = actions.layers.onLayerOpacityChange,
                onMoveLayerUp = actions.layers.onMoveLayerUp,
                onMoveLayerDown = actions.layers.onMoveLayerDown,
                onReorderLayer = actions.layers.onReorderLayer,
                onReorderLayers = actions.layers.onReorderLayers,
                backgroundColorRgb = state.document.canvasBackgroundColor,
                onChangeBackgroundColor = actions.document.onCanvasBackgroundColorChange,
                onTextInputActiveChanged = actions.document.onTextInputActiveChanged,
                onClose = {
                    val cur = workspaceLayout
                    if (cur is WorkspaceLayoutMode.Standard) {
                        workspaceLayout = cur.copy(windows = cur.windows.copy(layers = false))
                    }
                },
                containerWidth = containerW,
                containerHeight = containerH,
                state = layersWindowState,
                onBringToFront = { bringWindowToFront(WIN_LAYERS) },
                onDragFinished = { persistWindow(WIN_LAYERS, layersWindowState, true) },
                modifier = Modifier.zIndex(windowZIndex(WIN_LAYERS))
            )
        }

        // 6. Live Eyedropper Reticle Overlay
        if (state.tool.eyedropperReticleState.isVisible) {
            EyedropperReticleOverlay(state = state.tool.eyedropperReticleState)
        }

        // 7. Keyboard Shortcuts Modal Dialog
        if (showKeyboardShortcutsDialog) {
            KeyboardShortcutsDialog(
                onDismissRequest = { showKeyboardShortcutsDialog = false }
            )
        }
    }
}

/**
 * Backwards-compatible overload mapping individual parameters into [CanvasUiState] and [CanvasUiActions].
 */
@Composable
fun MiltonTabletUi(
    brushType: BrushType,
    onBrushTypeChange: (BrushType) -> Unit,
    brushSize: Float,
    onBrushSizeChange: (Float) -> Unit,
    brushOpacity: Float,
    onBrushOpacityChange: (Float) -> Unit,
    brushStabilizer: Float = 0.0f,
    onBrushStabilizerChange: (Float) -> Unit = {},
    brushColorRgb: Int,
    onBrushColorChange: (Int) -> Unit,
    sizeBezierConfig: BezierControlPoints = BezierControlPoints(),
    onSizeBezierConfigChange: (BezierControlPoints) -> Unit = {},
    opacityBezierConfig: BezierControlPoints = BezierControlPoints(),
    onOpacityBezierConfigChange: (BezierControlPoints) -> Unit = {},
    tiltBezierConfig: BezierControlPoints = BezierControlPoints(),
    onTiltBezierConfigChange: (BezierControlPoints) -> Unit = {},
    bezierConfig: BezierControlPoints = sizeBezierConfig,
    onBezierConfigChange: (BezierControlPoints) -> Unit = onSizeBezierConfigChange,
    canUndo: Boolean,
    onUndo: () -> Unit,
    canRedo: Boolean,
    onRedo: () -> Unit,
    zoomLevel: Float,
    isZoomLocked: Boolean,
    onToggleZoomLock: () -> Unit,
    rotationDegrees: Float,
    isRotationLocked: Boolean,
    onToggleRotationLock: () -> Unit,
    onResetCanvas: () -> Unit,
    isZenMode: Boolean,
    onToggleZenMode: (Boolean) -> Unit,
    layers: List<Layer>,
    activeLayerId: Long,
    onSelectLayer: (Long) -> Unit,
    onAddLayer: () -> Unit,
    onDeleteLayer: (Long) -> Unit,
    onClearLayer: (Long) -> Unit = {},
    onToggleLayerVisibility: (Long, Boolean) -> Unit,
    onLayerOpacityChange: (Long, Float) -> Unit,
    onMoveLayerUp: (Long) -> Unit,
    onMoveLayerDown: (Long) -> Unit,
    recentColors: List<Int>,
    canvasBackgroundColor: Int = 0xFFFFFFFF.toInt(),
    onCanvasBackgroundColorChange: (Int) -> Unit = {},
    isCanvasFlipped: Boolean = false,
    onToggleFlipCanvas: () -> Unit = {},
    onReorderLayer: (Int, Int) -> Unit = { _, _ -> },
    onReorderLayers: (List<Long>) -> Unit = {},
    isEyedropperActive: Boolean = false,
    onToggleEyedropper: () -> Unit = {},
    eyedropperReticleState: EyedropperReticleState = EyedropperReticleState(),
    documentTitle: String = "Untitled Artwork",
    onTitleChange: (String) -> Unit = {},
    onNewProjectClick: () -> Unit = {},
    onManualSave: () -> Unit = {},
    savedProjects: List<SavedProjectSummary> = emptyList(),
    totalSavedProjectsSize: String = "0 KB",
    currentProjectDiskSize: String = "0 KB",
    appRamUsageMb: Int = 0,
    onLoadProject: (String) -> Unit = {},
    onDeleteSavedProject: (String) -> Unit = {},
    onMenuOpened: () -> Unit = {},
    onExportMilton: () -> Unit = {},
    onExportPng: () -> Unit = {},
    onExportJpg: () -> Unit = {},
    onImportMilton: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state = CanvasUiState(
        tool = ToolUiState(
            brushType = brushType,
            brushSize = brushSize,
            brushOpacity = brushOpacity,
            brushStabilizer = brushStabilizer,
            brushColorRgb = brushColorRgb,
            sizeBezierConfig = sizeBezierConfig,
            opacityBezierConfig = opacityBezierConfig,
            tiltBezierConfig = tiltBezierConfig,
            isEyedropperActive = isEyedropperActive,
            recentColors = recentColors,
            eyedropperReticleState = eyedropperReticleState
        ),
        viewport = ViewportUiState(
            zoomLevel = zoomLevel,
            rotationDegrees = rotationDegrees,
            isCanvasFlipped = isCanvasFlipped,
            isZoomLocked = isZoomLocked,
            isRotationLocked = isRotationLocked,
            canUndo = canUndo,
            canRedo = canRedo,
            isZenMode = isZenMode
        ),
        document = DocumentUiState(
            documentTitle = documentTitle,
            canvasBackgroundColor = canvasBackgroundColor,
            savedProjects = savedProjects,
            totalSavedProjectsSize = totalSavedProjectsSize,
            currentProjectDiskSize = currentProjectDiskSize,
            appRamUsageMb = appRamUsageMb
        ),
        layers = LayersUiState(
            layers = layers,
            activeLayerId = activeLayerId
        )
    )

    val actions = CanvasUiActions(
        tool = ToolActions(
            onBrushTypeChange = onBrushTypeChange,
            onBrushSizeChange = onBrushSizeChange,
            onBrushOpacityChange = onBrushOpacityChange,
            onBrushStabilizerChange = onBrushStabilizerChange,
            onBrushColorChange = onBrushColorChange,
            onSizeBezierConfigChange = onSizeBezierConfigChange,
            onOpacityBezierConfigChange = onOpacityBezierConfigChange,
            onTiltBezierConfigChange = onTiltBezierConfigChange,
            onToggleEyedropper = onToggleEyedropper
        ),
        viewport = ViewportActions(
            onUndo = onUndo,
            onRedo = onRedo,
            onToggleFlipCanvas = onToggleFlipCanvas,
            onToggleZoomLock = onToggleZoomLock,
            onToggleRotationLock = onToggleRotationLock,
            onResetCanvas = onResetCanvas,
            onToggleZenMode = onToggleZenMode
        ),
        document = DocumentActions(
            onTitleChange = onTitleChange,
            onCanvasBackgroundColorChange = onCanvasBackgroundColorChange,
            onNewProjectClick = onNewProjectClick,
            onManualSave = onManualSave,
            onLoadProject = onLoadProject,
            onDeleteSavedProject = onDeleteSavedProject,
            onMenuOpened = onMenuOpened,
            onExportMilton = onExportMilton,
            onExportPng = onExportPng,
            onExportJpg = onExportJpg,
            onImportMilton = onImportMilton
        ),
        layers = LayerActions(
            onSelectLayer = onSelectLayer,
            onAddLayer = onAddLayer,
            onDeleteLayer = onDeleteLayer,
            onClearLayer = onClearLayer,
            onToggleLayerVisibility = onToggleLayerVisibility,
            onLayerOpacityChange = onLayerOpacityChange,
            onMoveLayerUp = onMoveLayerUp,
            onMoveLayerDown = onMoveLayerDown,
            onReorderLayer = onReorderLayer,
            onReorderLayers = onReorderLayers
        )
    )

    MiltonTabletUi(state = state, actions = actions, modifier = modifier)
}
