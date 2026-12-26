package app.goodboy13.milton.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.selection.SelectionState
import app.goodboy13.milton.core.viewport.Viewport
import app.goodboy13.milton.ui.components.BrushStampPreviewOverlay
import app.goodboy13.milton.ui.components.BrushStudioPopover
import app.goodboy13.milton.ui.components.LayersPopover
import app.goodboy13.milton.ui.components.LiquifyOverlay
import app.goodboy13.milton.ui.components.TransformGizmoOverlay
import app.goodboy13.milton.ui.dialogs.KeyboardShortcutsDialog
import app.goodboy13.milton.ui.palette.ColorPalettePopover
import app.goodboy13.milton.ui.rail.MovableRail
import app.goodboy13.milton.ui.topbar.ViewportControls
import app.goodboy13.milton.ui.state.CanvasPanel
import kotlinx.coroutines.flow.StateFlow
import app.goodboy13.milton.ui.reference.ReferenceImageItem
import app.goodboy13.milton.ui.reference.ReferenceImageLoader
import app.goodboy13.milton.ui.reference.ReferenceImageOverlay
import app.goodboy13.milton.ui.reticle.EyedropperReticleOverlay
import app.goodboy13.milton.ui.state.CanvasModalDialog
import app.goodboy13.milton.ui.state.CanvasUiActions
import app.goodboy13.milton.ui.state.CanvasUiState
import app.goodboy13.milton.ui.state.WorkspaceLayoutMode
import app.goodboy13.milton.ui.state.WorkspaceWindowsState
import app.goodboy13.milton.ui.theme.FloatingSurface
import app.goodboy13.milton.ui.theme.MiltonMotion
import app.goodboy13.milton.ui.theme.MiltonPopoverSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import app.goodboy13.milton.ui.topbar.TabletTopBar
import app.goodboy13.milton.ui.topbar.TabletTopLeftBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val QUICK_PALETTE_COLORS = PaletteDefaults.QUICK_PALETTE_COLORS

@Composable
fun MiltonTabletUi(
    studio: StudioSettings,
    drawing: StateFlow<Boolean>,
    state: CanvasUiState,
    actions: CanvasUiActions,
    viewport: Viewport? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var referenceImages by remember { mutableStateOf<List<ReferenceImageItem>>(emptyList()) }
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val item = withContext(Dispatchers.IO) {
                    ReferenceImageLoader.loadFromUri(context, uri)
                }
                if (item != null) {
                    val cascade = with(density) { ((referenceImages.size % 5) * 18).dp.toPx() }
                    item.offsetX += cascade
                    item.offsetY += cascade
                    referenceImages = referenceImages + item
                }
            }
        }
    }

    val currentWindows = when (val mode = state.viewport.layoutMode) {
        is WorkspaceLayoutMode.Standard -> mode.windows
        is WorkspaceLayoutMode.Zen -> mode.savedWindows
    }

    val options = studio.current
    val chrome = rememberChromeVisibility(drawing, options.autoHide)
    val right = options.railRight
    val side = if (right) 1 else -1
    val visible = !state.viewport.isZenMode
    val showLayers = visible && currentWindows.canvas == CanvasPanel.Layers
    val showColorPalette = visible && currentWindows.canvas == CanvasPanel.Color
    val selectionTool = state.tool.brushType == BrushType.LASSO || state.tool.brushType == BrushType.LIQUIFY
    val showToolParameters = visible && currentWindows.studioOpen

    var showZenHint by remember { mutableStateOf(false) }
    LaunchedEffect(state.viewport.isZenMode) {
        if (state.viewport.isZenMode) {
            showZenHint = true
            delay(2200L)
            showZenHint = false
        } else {
            showZenHint = false
        }
    }

    LaunchedEffect(showLayers, state.viewport.isZenMode) {
        actions.layers.onLayersPanelVisibleChanged(showLayers)
    }

    LaunchedEffect(options.timelapseEnabled) {
        actions.timelapse.onEnabledChanged(options.timelapseEnabled)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerW = constraints.maxWidth
        val containerH = constraints.maxHeight
        val compact = maxWidth < 760.dp
        val edge = if (compact || maxHeight < 540.dp) 10.dp else 20.dp
        val secondRow = if (maxWidth < 610.dp) MiltonUiTokens.DockHeight + 8.dp else 0.dp
        val topGap = edge + secondRow + MiltonUiTokens.DockHeight + 10.dp
        val liquifying = state.selectionState is SelectionState.ActiveLiquify
        val editing = liquifying || state.selectionState is SelectionState.ActiveTransform
        val stacked = liquifying && maxWidth < 780.dp
        val bottomGap = when {
            stacked -> 140.dp
            editing -> 88.dp
            else -> edge + 48.dp
        }
        val roomForViewport = !editing || maxWidth >= (if (liquifying) 1180.dp else 910.dp)
        val inset = edge + MiltonUiTokens.RailWidth + 12.dp
        val canvasPanel = Modifier
            .align(if (right && !compact) Alignment.TopStart else Alignment.TopEnd)
            .safeDrawingPadding()
            .padding(start = if (!right && compact) inset else edge, top = topGap,
                end = if (right && compact) inset else edge, bottom = bottomGap)
            .zIndex(12f)
            .studioMotion(chrome, y = -12)

        LaunchedEffect(compact, editing) {
            val panelsOverlap = compact && currentWindows.canvas != CanvasPanel.Closed
            val replacedByToolbar = editing && selectionTool
            if (currentWindows.studioOpen && (panelsOverlap || replacedByToolbar)) {
                actions.viewport.onSetWindowsState(currentWindows.setStudio(false, compact))
            }
        }

        fun updateWindows(transform: (WorkspaceWindowsState) -> WorkspaceWindowsState) {
            actions.viewport.onSetWindowsState(transform(currentWindows))
        }

        // 0. Floating Reference Images (hidden in Zen Mode for true distraction-free canvas)
        if (!state.viewport.isZenMode && referenceImages.isNotEmpty()) {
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
                },
                modifier = Modifier.zIndex(2f)
            )
        }

        // 0b. Timelapse screen-space capture box overlay (locked border is touch-transparent)
        if (options.timelapseEnabled) {
            val interactiveFrame = (state.timelapse is app.goodboy13.milton.core.timelapse.TimelapseState.IdleEmpty && state.timelapse.isAdjustingArea) ||
                state.timelapse is app.goodboy13.milton.core.timelapse.TimelapseState.MovingArea
            app.goodboy13.milton.ui.timelapse.TimelapseOverlay(
                state = state.timelapse,
                showBorderWhenLocked = options.timelapseShowBorder,
                surfaceWidthPx = containerW,
                surfaceHeightPx = containerH,
                onUpdateRect = actions.timelapse.onUpdateCaptureRect,
                onDoneAdjusting = actions.timelapse.onDoneAdjusting,
                onUpdateMovePosition = actions.timelapse.onUpdateMovePosition,
                onConfirmMove = actions.timelapse.onConfirmMoveArea,
                onCancelMove = actions.timelapse.onCancelMoveArea,
                modifier = Modifier.zIndex(if (interactiveFrame) 18f else 4f)
            )
        }

        // 1. Live Transform / Lasso & Liquify Overlays (always tracked by viewportRevision)
        if (viewport != null) {
            when (val sel = state.selectionState) {
                is SelectionState.ActiveLiquify -> {
                    LiquifyOverlay(
                        compact = stacked,
                        session = sel.session,
                        revision = sel.revision,
                        viewport = viewport,
                        viewportRevision = state.viewport.viewportRevision,
                        onModeChange = actions.liquify.onModeChange,
                        onSizeChange = actions.liquify.onSizeChange,
                        onStrengthChange = actions.liquify.onStrengthChange,
                        onToggleMeshGrid = actions.liquify.onToggleMeshGrid,
                        onReset = actions.liquify.onResetLiquify,
                        onCancel = actions.liquify.onCancelLiquify,
                        onCommit = actions.liquify.onCommitLiquify,
                        modifier = Modifier.zIndex(5f)
                    )
                }
                is SelectionState.DrawingLasso,
                is SelectionState.ActiveTransform -> {
                    TransformGizmoOverlay(
                        selectionState = sel,
                        viewport = viewport,
                        viewportRevision = state.viewport.viewportRevision,
                        onUpdateTransform = actions.transform.onUpdateTransform,
                        onCommit = actions.transform.onCommitTransform,
                        onCancel = actions.transform.onCancelTransform,
                        onReset = actions.transform.onResetTransform,
                        onEnterLiquify = actions.liquify.onEnterLiquify,
                        isCanvasFlipped = state.viewport.isCanvasFlipped,
                        onToggleFlipCanvas = actions.viewport.onToggleFlipCanvas,
                        isModifierHeld = state.viewport.isModifierHeld,
                        modifier = Modifier.zIndex(5f)
                    )
                }
                SelectionState.Idle -> {}
            }
        }

        val chromeEnter = fadeIn(tween(MiltonMotion.EnterDurationMs, easing = MiltonMotion.DecelerateEasing))
        val chromeExit = fadeOut(tween(MiltonMotion.ExitDurationMs, easing = MiltonMotion.AccelerateEasing))

        AnimatedVisibility(
            visible = !state.viewport.isZenMode,
            enter = chromeEnter,
            exit = chromeExit,
            modifier = Modifier
                .align(Alignment.TopStart)
                .safeDrawingPadding()
                .padding(edge).zIndex(8f)
                .studioMotion(chrome, y = -10)
        ) {
            TabletTopLeftBar(
                studio = studio,
                documentTitle = state.document.documentTitle,
                hasUnsavedChanges = state.document.hasUnsavedChanges,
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
                onToggleTimelapse = actions.timelapse.onEnabledChanged,
                onResetView = actions.viewport.onResetCanvas,
                onShowKeyboardShortcuts = actions.document.onShowKeyboardShortcuts,
                onIsEditingTitleChange = { active -> actions.document.onTextInputActiveChanged("title", active) }
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = chromeEnter,
            exit = chromeExit,
            modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding()
                .padding(top = edge + secondRow, end = edge).zIndex(8f).studioMotion(chrome, y = -10)
        ) {
            TabletTopBar(
                view = state.viewport,
                actions = actions.viewport,
                isLayersOpen = showLayers,
                onToggleLayers = { updateWindows { it.toggle(CanvasPanel.Layers, compact) } },
                colorRgb = state.tool.brushColorRgb,
                recentColor = state.tool.recentColors.firstOrNull { it != state.tool.brushColorRgb },
                eyedropper = state.tool.isEyedropperActive,
                onPickColor = { updateWindows { it.toggle(CanvasPanel.Color, compact) } },
                onEyedropper = actions.tool.onToggleEyedropper,
                timelapseControl = if (options.timelapseEnabled) {
                    {
                        app.goodboy13.milton.ui.timelapse.TimelapseToolbarControl(
                            state = state.timelapse,
                            showBorder = options.timelapseShowBorder,
                            surfaceWidthPx = containerW,
                            surfaceHeightPx = containerH,
                            onToggleShowBorder = {
                                studio.update(options.copy(timelapseShowBorder = !options.timelapseShowBorder))
                            },
                            onToggleAdjustArea = actions.timelapse.onToggleAdjustArea,
                            onBeginMoveArea = actions.timelapse.onBeginMoveArea,
                            onConfirmMoveArea = actions.timelapse.onConfirmMoveArea,
                            onCancelMoveArea = actions.timelapse.onCancelMoveArea,
                            onRequestStartDialog = actions.timelapse.onRequestStartDialog,
                            onPause = actions.timelapse.onPause,
                            onResume = actions.timelapse.onResume,
                            onStop = actions.timelapse.onStop,
                            onRequestExportDialog = actions.timelapse.onRequestExportDialog,
                            onRequestClearDialog = actions.timelapse.onRequestClearDialog,
                            onCancelExport = actions.timelapse.onCancelExport
                        )
                    }
                } else null
            )
        }

        AnimatedVisibility(
            visible = visible && roomForViewport,
            enter = chromeEnter,
            exit = chromeExit,
            modifier = Modifier.align(Alignment.BottomEnd).safeDrawingPadding()
                .padding(edge).zIndex(8f).studioMotion(chrome, y = 10)
        ) {
            ViewportControls(state.viewport, actions.viewport)
        }

        AnimatedVisibility(
            visible = visible,
            enter = chromeEnter,
            exit = chromeExit,
            modifier = Modifier.safeDrawingPadding()
                .padding(start = edge, end = edge, top = topGap, bottom = bottomGap).zIndex(8f)
        ) {
            MovableRail(
                studio, state.tool, actions.tool, chrome,
                studioOpen = currentWindows.studioOpen,
                onStudio = { open -> updateWindows { it.setStudio(open, compact) } }
            )
        }

        AnimatedVisibility(
            visible = showToolParameters,
            enter = fadeIn(tween(MiltonMotion.EnterDurationMs, easing = MiltonMotion.DecelerateEasing)) +
                slideInHorizontally(tween(MiltonMotion.SpatialEnterMs, easing = MiltonMotion.DecelerateEasing)) { side * it / 16 },
            exit = fadeOut(tween(MiltonMotion.ExitDurationMs, easing = MiltonMotion.AccelerateEasing)) +
                slideOutHorizontally(tween(MiltonMotion.SpatialExitMs, easing = MiltonMotion.AccelerateEasing)) { side * it / 16 },
            modifier = Modifier
                .align(if (right) Alignment.CenterEnd else Alignment.CenterStart)
                .safeDrawingPadding()
                .padding(start = if (right) edge else inset, top = topGap,
                    end = if (right) inset else edge, bottom = bottomGap)
                .zIndex(12f).studioMotion(chrome, x = side * 10)
        ) {
            BrushStudioPopover(
                brushType = state.tool.brushType,
                onBrushTypeChange = actions.tool.onBrushTypeChange,
                brushSize = state.tool.brushSize,
                onBrushSizeChange = actions.tool.onBrushSizeChange,
                brushOpacity = state.tool.brushOpacity,
                onBrushOpacityChange = actions.tool.onBrushOpacityChange,
                brushHardness = state.tool.brushHardness,
                onBrushHardnessChange = actions.tool.onBrushHardnessChange,
                brushSpacing = state.tool.brushSpacing,
                onBrushSpacingChange = actions.tool.onBrushSpacingChange,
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
                tip = state.tool.tip,
                onBrushTipChange = actions.tool.onBrushTipChange,
                tipRotation = state.tool.tipRotation,
                onTipRotationChange = actions.tool.onTipRotationChange,
                grainType = state.tool.grainType,
                onGrainTypeChange = actions.tool.onGrainTypeChange,
                grainScale = state.tool.grainScale,
                onGrainScaleChange = actions.tool.onGrainScaleChange,
                grainDepth = state.tool.grainDepth,
                onGrainDepthChange = actions.tool.onGrainDepthChange,
                grainRotation = state.tool.grainRotation,
                onGrainRotationChange = actions.tool.onGrainRotationChange,
                particleNoise = state.tool.particleNoise,
                onParticleNoiseChange = actions.tool.onParticleNoiseChange,
                brushWetness = state.tool.brushWetness,
                onBrushWetnessChange = actions.tool.onBrushWetnessChange,
                brushMultiply = state.tool.brushMultiply,
                onBrushMultiplyChange = actions.tool.onBrushMultiplyChange,
                brushPooling = state.tool.brushPooling,
                onBrushPoolingChange = actions.tool.onBrushPoolingChange,
                brushSkip = state.tool.brushSkip,
                onBrushSkipChange = actions.tool.onBrushSkipChange,
                brushJitter = state.tool.brushJitter,
                onBrushJitterChange = actions.tool.onBrushJitterChange,
                paperBite = state.tool.paperBite,
                onPaperBiteChange = actions.tool.onPaperBiteChange,
                activePreset = if (state.tool.brushType == BrushType.PAINTBRUSH) state.tool.activePaintPreset else state.tool.activePreset,
                onSelectGraphitePreset = actions.tool.onSelectGraphitePreset,
                customPresets = if (state.tool.brushType == BrushType.PAINTBRUSH) state.tool.customPaintPresets else state.tool.customPresets,
                onSaveCustomPreset = actions.tool.onSaveCustomPreset,
                onDeleteCustomPreset = actions.tool.onDeleteCustomPreset,
                onBrushAdjustmentActiveChange = actions.tool.onBrushAdjustmentActiveChange,
                onTextInputActiveChanged = { active -> actions.document.onTextInputActiveChanged("brush_studio", active) },
                onClose = { updateWindows { it.setStudio(false, compact) } },
                containerHeight = containerH
            )
        }

        AnimatedVisibility(
            visible = showColorPalette,
            enter = fadeIn(tween(MiltonMotion.EnterDurationMs, easing = MiltonMotion.DecelerateEasing)) +
                slideInHorizontally(tween(MiltonMotion.SpatialEnterMs, easing = MiltonMotion.DecelerateEasing)) { -side * it / 16 },
            exit = fadeOut(tween(MiltonMotion.ExitDurationMs, easing = MiltonMotion.AccelerateEasing)) +
                slideOutHorizontally(tween(MiltonMotion.SpatialExitMs, easing = MiltonMotion.AccelerateEasing)) { -side * it / 16 },
            modifier = canvasPanel
        ) {
            ColorPalettePopover(
                currentColorRgb = state.tool.brushColorRgb,
                onColorSelected = actions.tool.onBrushColorChange,
                recentColors = state.tool.recentColors,
                isEyedropperActive = state.tool.isEyedropperActive,
                onToggleEyedropper = actions.tool.onToggleEyedropper,
                onTextInputActiveChanged = { active -> actions.document.onTextInputActiveChanged("color_hex", active) },
                onClose = { updateWindows { it.copy(canvas = CanvasPanel.Closed) } }
            )
        }

        AnimatedVisibility(
            visible = showLayers,
            enter = fadeIn(tween(MiltonMotion.EnterDurationMs, easing = MiltonMotion.DecelerateEasing)) +
                slideInHorizontally(tween(MiltonMotion.SpatialEnterMs, easing = MiltonMotion.DecelerateEasing)) { -side * it / 16 },
            exit = fadeOut(tween(MiltonMotion.ExitDurationMs, easing = MiltonMotion.AccelerateEasing)) +
                slideOutHorizontally(tween(MiltonMotion.SpatialExitMs, easing = MiltonMotion.AccelerateEasing)) { -side * it / 16 },
            modifier = canvasPanel
        ) {
            LayersPopover(
                layers = state.layers.layers,
                activeLayerId = state.layers.activeLayerId,
                isTransformMode = selectionTool,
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
                onReorderLayers = actions.layers.onReorderLayers,
                backgroundColorRgb = state.document.canvasBackgroundColor,
                onChangeBackgroundColor = actions.document.onCanvasBackgroundColorChange,
                onTextInputActiveChanged = { active -> actions.document.onTextInputActiveChanged("layer_rename", active) },
                onClose = { updateWindows { it.copy(canvas = CanvasPanel.Closed) } },
                containerHeight = containerH
            )
        }

        // 6. Active Modifier Key HUD
        val modifierHint = state.viewport.activeModifierHint
        AnimatedVisibility(
            visible = state.viewport.isModifierHeld && !modifierHint.isNullOrEmpty(),
            enter = fadeIn(tween(MiltonMotion.MicroDurationMs, easing = MiltonMotion.DecelerateEasing)),
            exit = fadeOut(tween(MiltonMotion.ExitDurationMs, easing = MiltonMotion.AccelerateEasing)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(top = edge)
                .zIndex(14f)
        ) {
            MiltonPopoverSurface(
                shape = RoundedCornerShape(MiltonUiTokens.RadiusControl),
                color = MiltonUiTokens.SelectionFill,
                borderColor = MiltonUiTokens.SelectionFill
            ) {
                Text(
                    text = modifierHint.orEmpty(),
                    fontSize = MiltonUiTokens.TypeCaption,
                    fontWeight = FontWeight.SemiBold,
                    color = MiltonUiTokens.OnSelectionFill,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        // 7. Live Brush Stamp Adjustment Preview Indicator
        BrushStampPreviewOverlay(
            tip = state.tool.tip,
            rotationDegrees = state.tool.tipRotation.degrees + state.viewport.rotationDegrees,
            flipped = state.viewport.isCanvasFlipped,
            preview = state.tool.stampPreview,
            zoomLevel = state.viewport.zoomLevel,
            modifier = Modifier.zIndex(15f)
        )

        // 8. Zen Mode Exit Button & Brief Entry Hint
        AnimatedVisibility(
            visible = state.viewport.isZenMode,
            enter = chromeEnter,
            exit = chromeExit,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .safeDrawingPadding()
                .zIndex(20f)
        ) {
            FloatingSurface(
                modifier = Modifier.padding(edge).clickable { actions.viewport.onToggleZenMode(false) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FullscreenExit,
                        contentDescription = "Exit Zen Mode",
                        tint = MiltonUiTokens.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Exit Zen",
                        fontSize = MiltonUiTokens.TypeLabel,
                        fontWeight = FontWeight.SemiBold,
                        color = MiltonUiTokens.TextPrimary
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showZenHint,
            enter = chromeEnter,
            exit = chromeExit,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = 16.dp)
                .zIndex(20f)
        ) {
            MiltonPopoverSurface(
                shape = RoundedCornerShape(MiltonUiTokens.RadiusControl)
            ) {
                Text(
                    text = "Zen mode · Tab or top-right to exit",
                    fontSize = MiltonUiTokens.TypeCaption,
                    fontWeight = FontWeight.Medium,
                    color = MiltonUiTokens.TextSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        // 9. Eyedropper Reticle Overlay
        if (state.tool.eyedropperReticleState.isVisible) {
            Box(modifier = Modifier.fillMaxSize().zIndex(30f)) {
                EyedropperReticleOverlay(state = state.tool.eyedropperReticleState)
            }
        }

        // 10. Keyboard Shortcuts & Gestures Dialog
        if (state.modalDialog is CanvasModalDialog.KeyboardShortcuts) {
            KeyboardShortcutsDialog(
                onDismissRequest = actions.document.onDismissModalDialog
            )
        }
    }
}
