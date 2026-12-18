package app.goodboy13.milton.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import app.goodboy13.milton.ui.rail.TabletToolRail
import app.goodboy13.milton.ui.reference.ReferenceImageItem
import app.goodboy13.milton.ui.reference.ReferenceImageLoader
import app.goodboy13.milton.ui.reference.ReferenceImageOverlay
import app.goodboy13.milton.ui.reticle.EyedropperReticleOverlay
import app.goodboy13.milton.ui.state.CanvasModalDialog
import app.goodboy13.milton.ui.state.CanvasUiActions
import app.goodboy13.milton.ui.state.CanvasUiState
import app.goodboy13.milton.ui.state.WorkspaceLayoutMode
import app.goodboy13.milton.ui.state.WorkspaceWindowsState
import app.goodboy13.milton.ui.theme.DockedCorner
import app.goodboy13.milton.ui.theme.MiltonDockedSurface
import app.goodboy13.milton.ui.theme.MiltonPopoverSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import app.goodboy13.milton.ui.topbar.TabletTopBar
import app.goodboy13.milton.ui.topbar.TabletTopLeftBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val QUICK_PALETTE_COLORS = PaletteDefaults.QUICK_PALETTE_COLORS

/**
 * Option A ("Procreate Studio") tablet shell:
 * - Zero-overlap anchored corner docks & contextual popovers
 * - Single source of truth for WorkspaceLayoutMode & modal dialogs via CanvasUiState
 * - Live Brush Stamp adjustment preview, dual-tone contrast overlays, and safeDrawingPadding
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

    val showToolParameters = !state.viewport.isZenMode && currentWindows.toolParameters
    val showColorPalette = !state.viewport.isZenMode && currentWindows.colorPalette
    val showLayers = !state.viewport.isZenMode && currentWindows.layers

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
        actions.layers.onLayersPanelVisibleChanged(!state.viewport.isZenMode && showLayers)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerW = constraints.maxWidth
        val containerH = constraints.maxHeight
        val isCompactWidth = maxWidth < 620.dp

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

        // 1. Live Transform / Lasso & Liquify Overlays (always tracked by viewportRevision)
        if (viewport != null) {
            when (val sel = state.selectionState) {
                is SelectionState.ActiveLiquify -> {
                    LiquifyOverlay(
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

        // 2. Top-Left Document Dock
        AnimatedVisibility(
            visible = !state.viewport.isZenMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .safeDrawingPadding()
                .zIndex(8f)
        ) {
            TabletTopLeftBar(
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
                onResetView = actions.viewport.onResetCanvas,
                onShowKeyboardShortcuts = actions.document.onShowKeyboardShortcuts,
                onIsEditingTitleChange = { active -> actions.document.onTextInputActiveChanged("title", active) }
            )
        }

        // 3. Top-Right Navigation & Studio Dock
        AnimatedVisibility(
            visible = !state.viewport.isZenMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .safeDrawingPadding()
                .zIndex(8f)
        ) {
            TabletTopBar(
                canUndo = state.viewport.canUndo,
                onUndo = actions.viewport.onUndo,
                canRedo = state.viewport.canRedo,
                onRedo = actions.viewport.onRedo,
                isCanvasFlipped = state.viewport.isCanvasFlipped,
                onToggleFlipCanvas = actions.viewport.onToggleFlipCanvas,
                zoomLevel = state.viewport.zoomLevel,
                isZoomLocked = state.viewport.isZoomLocked,
                onToggleZoom50or100 = actions.viewport.onToggleZoom50or100,
                onToggleZoomLock = actions.viewport.onToggleZoomLock,
                rotationDegrees = state.viewport.rotationDegrees,
                isRotationLocked = state.viewport.isRotationLocked,
                onCycleRotation90 = actions.viewport.onCycleRotation90,
                onToggleRotationLock = actions.viewport.onToggleRotationLock,
                isLayersOpen = showLayers,
                onToggleLayers = {
                    updateWindows { w ->
                        val nextLayers = !w.layers
                        if (isCompactWidth && nextLayers) {
                            w.copy(layers = true, toolParameters = false, colorPalette = false)
                        } else {
                            w.copy(layers = nextLayers)
                        }
                    }
                },
                onToggleZenMode = { actions.viewport.onToggleZenMode(true) }
            )
        }

        // 4. Left-Docked Thumb Tool Rail
        AnimatedVisibility(
            visible = !state.viewport.isZenMode,
            enter = fadeIn() + slideInHorizontally(initialOffsetX = { -it }),
            exit = fadeOut() + slideOutHorizontally(targetOffsetX = { -it }),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .safeDrawingPadding()
                .zIndex(8f)
        ) {
            TabletToolRail(
                activeBrush = state.tool.brushType,
                isEyedropperActive = state.tool.isEyedropperActive,
                onSelectBrush = actions.tool.onBrushTypeChange,
                onOpenToolParameters = {
                    updateWindows { w ->
                        val nextTool = !w.toolParameters
                        w.copy(
                            toolParameters = nextTool,
                            colorPalette = false,
                            layers = if (isCompactWidth && nextTool) false else w.layers
                        )
                    }
                },
                onToggleEyedropper = actions.tool.onToggleEyedropper,
                size = state.tool.brushSize,
                onSizeChange = actions.tool.onBrushSizeChange,
                opacity = state.tool.brushOpacity,
                onOpacityChange = actions.tool.onBrushOpacityChange,
                onBrushAdjustmentActiveChange = actions.tool.onBrushAdjustmentActiveChange,
                colorRgb = state.tool.brushColorRgb,
                onOpenColorPicker = {
                    updateWindows { w ->
                        val nextColor = !w.colorPalette
                        w.copy(
                            colorPalette = nextColor,
                            toolParameters = false,
                            layers = if (isCompactWidth && nextColor) false else w.layers
                        )
                    }
                }
            )
        }

        // 5a. Anchored Left Popover: Brush Studio
        AnimatedVisibility(
            visible = showToolParameters,
            enter = fadeIn() + slideInHorizontally(initialOffsetX = { -it / 3 }),
            exit = fadeOut() + slideOutHorizontally(targetOffsetX = { -it / 3 }),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .safeDrawingPadding()
                .padding(start = MiltonUiTokens.RailWidth + MiltonUiTokens.SpaceSm, top = 48.dp, bottom = 12.dp)
                .zIndex(12f)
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
                activePreset = state.tool.activePreset,
                onSelectGraphitePreset = actions.tool.onSelectGraphitePreset,
                customPresets = state.tool.customPresets,
                onSaveCustomPreset = actions.tool.onSaveCustomPreset,
                onDeleteCustomPreset = actions.tool.onDeleteCustomPreset,
                onBrushAdjustmentActiveChange = actions.tool.onBrushAdjustmentActiveChange,
                onTextInputActiveChanged = { active -> actions.document.onTextInputActiveChanged("brush_studio", active) },
                onClose = { updateWindows { it.copy(toolParameters = false) } },
                containerHeight = containerH
            )
        }

        // 5b. Anchored Left Popover: Color Studio
        AnimatedVisibility(
            visible = showColorPalette,
            enter = fadeIn() + slideInHorizontally(initialOffsetX = { -it / 3 }),
            exit = fadeOut() + slideOutHorizontally(targetOffsetX = { -it / 3 }),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .safeDrawingPadding()
                .padding(start = MiltonUiTokens.RailWidth + MiltonUiTokens.SpaceSm, bottom = 12.dp)
                .zIndex(12f)
        ) {
            ColorPalettePopover(
                currentColorRgb = state.tool.brushColorRgb,
                onColorSelected = actions.tool.onBrushColorChange,
                recentColors = state.tool.recentColors,
                isEyedropperActive = state.tool.isEyedropperActive,
                onToggleEyedropper = actions.tool.onToggleEyedropper,
                onTextInputActiveChanged = { active -> actions.document.onTextInputActiveChanged("color_hex", active) },
                onClose = { updateWindows { it.copy(colorPalette = false) } }
            )
        }

        // 5c. Anchored Right Popover: Layers
        AnimatedVisibility(
            visible = showLayers,
            enter = fadeIn() + slideInHorizontally(initialOffsetX = { it / 3 }),
            exit = fadeOut() + slideOutHorizontally(targetOffsetX = { it / 3 }),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .safeDrawingPadding()
                .padding(top = MiltonUiTokens.DockHeight + MiltonUiTokens.SpaceSm, end = MiltonUiTokens.SpaceSm)
                .zIndex(12f)
        ) {
            LayersPopover(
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
                onReorderLayers = actions.layers.onReorderLayers,
                backgroundColorRgb = state.document.canvasBackgroundColor,
                onChangeBackgroundColor = actions.document.onCanvasBackgroundColorChange,
                onTextInputActiveChanged = { active -> actions.document.onTextInputActiveChanged("layer_rename", active) },
                onClose = { updateWindows { it.copy(layers = false) } },
                containerHeight = containerH
            )
        }

        // 6. Active Modifier Key HUD Pill
        val modifierHint = state.viewport.activeModifierHint
        AnimatedVisibility(
            visible = state.viewport.isModifierHeld && !modifierHint.isNullOrEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(top = 8.dp)
                .zIndex(14f)
        ) {
            MiltonPopoverSurface(
                shape = RoundedCornerShape(999.dp),
                borderColor = MiltonUiTokens.AccentPrimary,
                elevation = 10.dp
            ) {
                Text(
                    text = modifierHint.orEmpty(),
                    fontSize = MiltonUiTokens.TypeCaption,
                    fontWeight = FontWeight.SemiBold,
                    color = MiltonUiTokens.AccentPrimarySoft,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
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
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .safeDrawingPadding()
                .zIndex(20f)
        ) {
            val zenShape = RoundedCornerShape(
                topStart = 0.dp,
                topEnd = 0.dp,
                bottomStart = MiltonUiTokens.RadiusDock,
                bottomEnd = 0.dp
            )
            MiltonDockedSurface(
                corner = DockedCorner.TOP_RIGHT,
                shape = zenShape,
                color = MiltonUiTokens.SurfaceZenExit,
                modifier = Modifier.clickable { actions.viewport.onToggleZenMode(false) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FullscreenExit,
                        contentDescription = "Exit Zen Mode",
                        tint = MiltonUiTokens.TextPrimary,
                        modifier = Modifier.size(18.dp)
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
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = 16.dp)
                .zIndex(20f)
        ) {
            MiltonPopoverSurface(
                shape = RoundedCornerShape(999.dp),
                elevation = 8.dp
            ) {
                Text(
                    text = "Zen Mode · Press Tab or tap top-right to restore studio UI",
                    fontSize = MiltonUiTokens.TypeCaption,
                    color = MiltonUiTokens.TextSecondary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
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
