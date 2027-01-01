package app.goodboy13.milton.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.selection.SelectionState
import app.goodboy13.milton.core.symmetry.SymmetryMode
import app.goodboy13.milton.core.viewport.Viewport
import app.goodboy13.milton.ui.components.BookmarksPopover
import app.goodboy13.milton.ui.components.BrushStampPreviewOverlay
import app.goodboy13.milton.ui.components.BrushStudioPopover
import app.goodboy13.milton.ui.components.CanvasNavigatorOverlay
import app.goodboy13.milton.ui.components.LayersPopover
import app.goodboy13.milton.ui.components.LiquifyOverlay
import app.goodboy13.milton.ui.components.StudioToastMessage
import app.goodboy13.milton.ui.components.StudioToastPill
import app.goodboy13.milton.ui.components.SymmetryAxisOverlay
import app.goodboy13.milton.ui.components.TransformGizmoOverlay
import app.goodboy13.milton.ui.components.detentClickable
import app.goodboy13.milton.ui.dialogs.KeyboardShortcutsDialog
import app.goodboy13.milton.ui.palette.ColorPalettePopover
import app.goodboy13.milton.ui.rail.MovableRail
import app.goodboy13.milton.ui.reference.ReferenceImageItem
import app.goodboy13.milton.ui.reference.ReferenceImageLoader
import app.goodboy13.milton.ui.reference.ReferenceImageOverlay
import app.goodboy13.milton.ui.reticle.EyedropperReticleOverlay
import app.goodboy13.milton.ui.reticle.SmudgeHoverRingOverlay
import app.goodboy13.milton.ui.state.CanvasModalDialog
import app.goodboy13.milton.ui.state.CanvasPanel
import app.goodboy13.milton.ui.state.CanvasUiActions
import app.goodboy13.milton.ui.state.CanvasUiState
import app.goodboy13.milton.ui.state.WorkspaceLayoutMode
import app.goodboy13.milton.ui.state.WorkspaceWindowsState
import app.goodboy13.milton.ui.state.activeStatusToolLabel
import app.goodboy13.milton.ui.theme.DockedSurface
import app.goodboy13.milton.ui.theme.FloatingSurface
import app.goodboy13.milton.ui.theme.MiltonMotion
import app.goodboy13.milton.ui.theme.MiltonPopoverSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import app.goodboy13.milton.ui.topbar.TabletTopBar
import app.goodboy13.milton.ui.topbar.TabletTopLeftBar
import app.goodboy13.milton.ui.topbar.ViewportControls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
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
    toast: StudioToastMessage? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var referenceImages by remember { mutableStateOf<List<ReferenceImageItem>>(emptyList()) }
    var brushStudioMemory by remember { mutableStateOf(app.goodboy13.milton.ui.state.BrushStudioSessionMemory()) }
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
    val favorites = remember(studio.favorites, state.tool.customPresets, state.tool.customPaintPresets) {
        studio.favorites.available(state.tool)
    }
    val chrome = rememberChromeVisibility(drawing, options.autoHide)
    val right = options.railRight
    val side = if (right) 1 else -1
    val visible = !state.viewport.isZenMode
    val showLayers = visible && currentWindows.canvas == CanvasPanel.Layers
    val showColorPalette = visible && currentWindows.canvas == CanvasPanel.Color
    val showBookmarks = visible && currentWindows.canvas == CanvasPanel.Bookmarks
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

    LaunchedEffect(options.showNavigator) {
        actions.viewport.onSetNavigatorVisible(options.showNavigator)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerW = constraints.maxWidth
        val containerH = constraints.maxHeight
        val compact = maxWidth < 760.dp
        val narrowTop = maxWidth < 660.dp
        val topBarHeight = if (narrowTop) MiltonUiTokens.DockHeight * 2 + 1.dp else MiltonUiTokens.DockHeight
        val liquifying = state.selectionState is SelectionState.ActiveLiquify
        val editing = liquifying || state.selectionState is SelectionState.ActiveTransform
        val stacked = liquifying && maxWidth < 780.dp
        val showBottomStatus = visible && !editing
        val bottomInset = if (showBottomStatus) MiltonUiTokens.StatusBarHeight else 0.dp
        val railInset = MiltonUiTokens.RailWidth

        val canvasPanelModifier = Modifier
            .align(if (right && !compact) Alignment.TopStart else Alignment.TopEnd)
            .safeDrawingPadding()
            .padding(
                start = if (!right && compact) railInset else 0.dp,
                top = topBarHeight,
                end = if (right && compact) railInset else 0.dp,
                bottom = bottomInset
            )
            .zIndex(12f)
            .studioMotion(chrome, y = -8)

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

        // 0. Floating Reference Images (hidden in Zen Mode)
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

        // 0b. Timelapse screen-space capture box overlay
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

        // 1. Live Transform / Lasso & Liquify Overlays
        if (viewport != null && state.symmetry.isActive && !editing) {
            SymmetryAxisOverlay(
                symmetry = state.symmetry,
                viewport = viewport,
                viewportRevision = state.viewport.viewportRevision,
                onAxisChange = actions.viewport.onSetSymmetryAxis,
                onFinishEditing = { actions.viewport.onSetSymmetryEditing(false) },
                modifier = Modifier.zIndex(if (state.symmetry.isEditingAxis) 16f else 3f)
            )
        }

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

        // 2. Strictly Docked Full-Width Top Chrome Bar (1px bottom hairline)
        val topLeftCluster: @Composable () -> Unit = {
            TabletTopLeftBar(
                studio = studio,
                documentTitle = state.document.documentTitle,
                hasUnsavedChanges = state.document.hasUnsavedChanges,
                isSaving = state.document.isSaving,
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
                stabilizer = state.stabilizer,
                onStabilizerChange = actions.onStabilizerChange,
                isStrokePredictionEnabled = state.tool.isStrokePredictionEnabled,
                onToggleStrokePrediction = actions.tool.onToggleStrokePrediction,
                onToggleTimelapse = actions.timelapse.onEnabledChanged,
                onResetView = actions.viewport.onResetCanvas,
                onShowKeyboardShortcuts = actions.document.onShowKeyboardShortcuts,
                onTextInputActiveChanged = actions.document.onTextInputActiveChanged
            )
        }
        val topRightCluster: @Composable () -> Unit = {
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
            visible = visible,
            enter = chromeEnter,
            exit = chromeExit,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .zIndex(9f)
                .studioMotion(chrome, y = -8)
        ) {
            DockedSurface(
                color = MiltonUiTokens.Surface2,
                borderBottom = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.fillMaxWidth().safeDrawingPadding()) {
                    if (!narrowTop) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(MiltonUiTokens.DockHeight)
                                .padding(horizontal = MiltonUiTokens.PadContainer),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            topLeftCluster()
                            Spacer(Modifier.weight(1f))
                            topRightCluster()
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(MiltonUiTokens.DockHeight)
                                    .padding(horizontal = MiltonUiTokens.PadContainer),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                topLeftCluster()
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(MiltonUiTokens.Hairline)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(MiltonUiTokens.DockHeight)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = MiltonUiTokens.PadContainer),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.End
                            ) {
                                topRightCluster()
                            }
                        }
                    }
                }
            }
        }

        // 3. Strictly Docked Full-Width Bottom Status Bar (1px top hairline)
        AnimatedVisibility(
            visible = showBottomStatus,
            enter = chromeEnter,
            exit = chromeExit,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .zIndex(9f)
                .studioMotion(chrome, y = 8)
        ) {
            DockedSurface(
                color = MiltonUiTokens.Surface2,
                borderTop = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                val activeLayer = state.layers.layers.find { it.id == state.layers.activeLayerId }
                val toolLabel = activeStatusToolLabel(state.tool)
                val layerLabel = activeLayer?.name?.ifBlank { "Layer" }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .safeDrawingPadding()
                        .height(MiltonUiTokens.StatusBarHeight)
                        .padding(horizontal = MiltonUiTokens.PadContainer),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .height(MiltonUiTokens.StatusBarHeight)
                                .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                                .semantics { contentDescription = "Active brush: $toolLabel. Tap to toggle Brush Studio." }
                                .detentClickable(role = Role.Button) {
                                    updateWindows { it.setStudio(!it.studioOpen, compact) }
                                }
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = toolLabel,
                                fontFamily = MiltonUiTokens.FontFamily,
                                fontSize = MiltonUiTokens.TypeMicro,
                                fontWeight = FontWeight.Medium,
                                color = if (showToolParameters) MiltonUiTokens.AccentPrimaryText else MiltonUiTokens.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (layerLabel != null) {
                            Text(
                                text = "·",
                                fontFamily = MiltonUiTokens.MonoFontFamily,
                                fontSize = MiltonUiTokens.TypeMicro,
                                color = MiltonUiTokens.TextMuted
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .height(MiltonUiTokens.StatusBarHeight)
                                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                                    .semantics {
                                        contentDescription = buildString {
                                            append("Active layer: ")
                                            append(layerLabel)
                                            if (activeLayer.isAlphaLocked) append(" (alpha locked)")
                                            append(". Tap to toggle Layers.")
                                        }
                                    }
                                    .detentClickable(role = Role.Button) {
                                        updateWindows { it.toggle(CanvasPanel.Layers, compact) }
                                    }
                                    .padding(horizontal = 6.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = layerLabel,
                                        fontFamily = MiltonUiTokens.FontFamily,
                                        fontSize = MiltonUiTokens.TypeMicro,
                                        fontWeight = FontWeight.Medium,
                                        color = if (showLayers) MiltonUiTokens.AccentPrimaryText else MiltonUiTokens.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (activeLayer.isAlphaLocked) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = null,
                                            tint = MiltonUiTokens.AccentPrimary,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (state.viewport.isCanvasFlipped) {
                            Text(
                                text = "·",
                                fontFamily = MiltonUiTokens.MonoFontFamily,
                                fontSize = MiltonUiTokens.TypeMicro,
                                color = MiltonUiTokens.TextMuted
                            )
                            Text(
                                text = "FLIPPED",
                                fontFamily = MiltonUiTokens.MonoFontFamily,
                                fontSize = MiltonUiTokens.TypeMicro,
                                fontWeight = FontWeight.SemiBold,
                                color = MiltonUiTokens.AccentCoverageText,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        var showSymmetryMenu by remember { mutableStateOf(false) }
                        Box {
                            Box(
                                modifier = Modifier
                                    .size(width = 34.dp, height = MiltonUiTokens.StatusBarHeight - 6.dp)
                                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                                    .background(
                                        when {
                                            state.symmetry.isEditingAxis -> MiltonUiTokens.SelectionFill
                                            state.symmetry.isActive -> MiltonUiTokens.AccentSurface.copy(alpha = 0.22f)
                                            else -> androidx.compose.ui.graphics.Color.Transparent
                                        }
                                    )
                                    .semantics { contentDescription = "Symmetry axis: ${state.symmetry.mode.name}" }
                                    .detentClickable(role = Role.Button) { showSymmetryMenu = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Flip,
                                    contentDescription = null,
                                    tint = when {
                                        state.symmetry.isEditingAxis -> MiltonUiTokens.OnSelectionFill
                                        state.symmetry.isActive -> MiltonUiTokens.AccentPrimaryText
                                        else -> MiltonUiTokens.TextSecondary
                                    },
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = showSymmetryMenu,
                                onDismissRequest = { showSymmetryMenu = false },
                                containerColor = MiltonUiTokens.Surface1,
                                tonalElevation = 0.dp,
                                shadowElevation = 6.dp,
                                border = BorderStroke(1.dp, MiltonUiTokens.Hairline),
                                shape = RoundedCornerShape(MiltonUiTokens.RadiusOuter)
                            ) {
                                for ((mode, label) in listOf(
                                    SymmetryMode.OFF to "Symmetry Off",
                                    SymmetryMode.VERTICAL to "Vertical Axis",
                                    SymmetryMode.HORIZONTAL to "Horizontal Axis"
                                )) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (state.symmetry.mode == mode) "✓ $label" else label,
                                                fontSize = MiltonUiTokens.TypeLabel,
                                                color = if (state.symmetry.mode == mode) MiltonUiTokens.AccentPrimaryText else MiltonUiTokens.TextPrimary
                                            )
                                        },
                                        onClick = {
                                            showSymmetryMenu = false
                                            actions.viewport.onSetSymmetryMode(mode)
                                        }
                                    )
                                }
                                if (state.symmetry.isActive) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (state.symmetry.isEditingAxis) "Finish Moving Axis" else "Move Axis",
                                                fontSize = MiltonUiTokens.TypeLabel,
                                                color = MiltonUiTokens.TextPrimary
                                            )
                                        },
                                        onClick = {
                                            showSymmetryMenu = false
                                            actions.viewport.onSetSymmetryEditing(!state.symmetry.isEditingAxis)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Center Axis in View",
                                                fontSize = MiltonUiTokens.TypeLabel,
                                                color = MiltonUiTokens.TextPrimary
                                            )
                                        },
                                        onClick = {
                                            showSymmetryMenu = false
                                            actions.viewport.onCenterSymmetryAxis()
                                        }
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(width = 34.dp, height = MiltonUiTokens.StatusBarHeight - 6.dp)
                                .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                                .background(if (showBookmarks) MiltonUiTokens.SelectionFill else androidx.compose.ui.graphics.Color.Transparent)
                                .semantics { contentDescription = "View bookmarks" }
                                .detentClickable(role = Role.Button) {
                                    updateWindows { it.toggle(CanvasPanel.Bookmarks, compact) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Bookmarks,
                                contentDescription = null,
                                tint = when {
                                    showBookmarks -> MiltonUiTokens.OnSelectionFill
                                    state.viewport.bookmarks.isNotEmpty() || options.showNavigator -> MiltonUiTokens.AccentPrimaryText
                                    else -> MiltonUiTokens.TextSecondary
                                },
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        ViewportControls(state.viewport, actions.viewport)
                    }
                }
            }
        }

        // 4. Strictly Docked Left/Right Side Tool Rail
        AnimatedVisibility(
            visible = visible,
            enter = chromeEnter,
            exit = chromeExit,
            modifier = Modifier
                .safeDrawingPadding()
                .padding(top = topBarHeight, bottom = bottomInset)
                .zIndex(8f)
        ) {
            MovableRail(
                studio, state.tool, actions.tool, chrome,
                favorites = favorites,
                studioOpen = currentWindows.studioOpen,
                onStudio = { open -> updateWindows { it.setStudio(open, compact) } }
            )
        }

        // 5. Docked Inspector: Brush Studio (flush to inner edge of tool rail)
        AnimatedVisibility(
            visible = showToolParameters,
            enter = fadeIn(tween(MiltonMotion.EnterDurationMs, easing = MiltonMotion.DecelerateEasing)) +
                slideInHorizontally(tween(MiltonMotion.SpatialEnterMs, easing = MiltonMotion.DetentEasing)) { side * it / 20 },
            exit = fadeOut(tween(MiltonMotion.ExitDurationMs, easing = MiltonMotion.AccelerateEasing)) +
                slideOutHorizontally(tween(MiltonMotion.SpatialExitMs, easing = MiltonMotion.AccelerateEasing)) { side * it / 20 },
            modifier = Modifier
                .align(if (right) Alignment.TopEnd else Alignment.TopStart)
                .safeDrawingPadding()
                .padding(
                    start = if (right) 0.dp else railInset,
                    top = topBarHeight,
                    end = if (right) railInset else 0.dp,
                    bottom = bottomInset
                )
                .zIndex(12f)
                .studioMotion(chrome, x = side * 8)
        ) {
            DockedSurface(
                color = MiltonUiTokens.Surface1,
                borderStart = right,
                borderEnd = !right,
                borderBottom = true
            ) {
                BrushStudioPopover(
                    favorites = favorites,
                    onFavoritesChange = studio::updateFavorites,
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
                    brushColorMix = state.tool.brushColorMix,
                    onBrushColorMixChange = actions.tool.onBrushColorMixChange,
                    brushImpasto = state.tool.brushImpasto,
                    onBrushImpastoChange = actions.tool.onBrushImpastoChange,
                    activePreset = if (state.tool.brushType == BrushType.PAINTBRUSH) state.tool.activePaintPreset else state.tool.activePreset,
                    onSelectGraphitePreset = actions.tool.onSelectGraphitePreset,
                    customPresets = if (state.tool.brushType == BrushType.PAINTBRUSH) state.tool.customPaintPresets else state.tool.customPresets,
                    onSaveCustomPreset = actions.tool.onSaveCustomPreset,
                    onDeleteCustomPreset = actions.tool.onDeleteCustomPreset,
                    onBrushAdjustmentActiveChange = actions.tool.onBrushAdjustmentActiveChange,
                    onTextInputActiveChanged = { active -> actions.document.onTextInputActiveChanged("brush_studio", active) },
                    sessionMemory = brushStudioMemory,
                    onSessionMemoryChange = { brushStudioMemory = it },
                    onClose = { updateWindows { it.setStudio(false, compact) } },
                    containerHeight = containerH
                )
            }
        }

        // 5b. Docked Inspector: Color Palette
        AnimatedVisibility(
            visible = showColorPalette,
            enter = fadeIn(tween(MiltonMotion.EnterDurationMs, easing = MiltonMotion.DecelerateEasing)) +
                slideInHorizontally(tween(MiltonMotion.SpatialEnterMs, easing = MiltonMotion.DetentEasing)) { -side * it / 20 },
            exit = fadeOut(tween(MiltonMotion.ExitDurationMs, easing = MiltonMotion.AccelerateEasing)) +
                slideOutHorizontally(tween(MiltonMotion.SpatialExitMs, easing = MiltonMotion.AccelerateEasing)) { -side * it / 20 },
            modifier = canvasPanelModifier
        ) {
            DockedSurface(
                color = MiltonUiTokens.Surface1,
                borderStart = !(right && !compact),
                borderEnd = right && !compact,
                borderBottom = true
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
        }

        // 5c. Docked Inspector: Layers
        AnimatedVisibility(
            visible = showLayers,
            enter = fadeIn(tween(MiltonMotion.EnterDurationMs, easing = MiltonMotion.DecelerateEasing)) +
                slideInHorizontally(tween(MiltonMotion.SpatialEnterMs, easing = MiltonMotion.DetentEasing)) { -side * it / 20 },
            exit = fadeOut(tween(MiltonMotion.ExitDurationMs, easing = MiltonMotion.AccelerateEasing)) +
                slideOutHorizontally(tween(MiltonMotion.SpatialExitMs, easing = MiltonMotion.AccelerateEasing)) { -side * it / 20 },
            modifier = canvasPanelModifier
        ) {
            DockedSurface(
                color = MiltonUiTokens.Surface1,
                borderStart = !(right && !compact),
                borderEnd = right && !compact,
                borderBottom = true
            ) {
                LayersPopover(
                    layers = state.layers.layers,
                    groups = state.layers.groups,
                    activeLayerId = state.layers.activeLayerId,
                    isTransformMode = selectionTool,
                    selectedTransformLayerIds = state.selectedTransformLayerIds,
                    onToggleTransformLayer = actions.layers.onToggleTransformLayer,
                    onSelectLayer = actions.layers.onSelectLayer,
                    onAddLayer = actions.layers.onAddLayer,
                    onDuplicateLayer = actions.layers.onDuplicateLayer,
                    onImportImage = actions.document.onImportImage,
                    onDeleteLayer = actions.layers.onDeleteLayer,
                    onMergeDownLayer = actions.layers.onMergeDownLayer,
                    onClearLayer = actions.layers.onClearLayer,
                    onRenameLayer = actions.layers.onRenameLayer,
                    onToggleVisibility = actions.layers.onToggleLayerVisibility,
                    onToggleAlphaLock = actions.layers.onToggleLayerAlphaLock,
                    onToggleClippingMask = actions.layers.onToggleLayerClippingMask,
                    onOpacityChange = actions.layers.onLayerOpacityChange,
                    onMoveLayerUp = actions.layers.onMoveLayerUp,
                    onMoveLayerDown = actions.layers.onMoveLayerDown,
                    onReorderLayers = actions.layers.onReorderLayers,
                    onCreateGroup = actions.layers.onCreateGroup,
                    onRenameGroup = actions.layers.onRenameGroup,
                    onToggleGroupVisibility = actions.layers.onToggleGroupVisibility,
                    onGroupOpacityChange = actions.layers.onGroupOpacityChange,
                    onToggleGroupCollapsed = actions.layers.onToggleGroupCollapsed,
                    onMoveGroupUp = actions.layers.onMoveGroupUp,
                    onMoveGroupDown = actions.layers.onMoveGroupDown,
                    onUngroup = actions.layers.onUngroup,
                    onMoveLayerToGroup = actions.layers.onMoveLayerToGroup,
                    backgroundColorRgb = state.document.canvasBackgroundColor,
                    onChangeBackgroundColor = actions.document.onCanvasBackgroundColorChange,
                    onTextInputActiveChanged = { active -> actions.document.onTextInputActiveChanged("layer_rename", active) },
                    onClose = { updateWindows { it.copy(canvas = CanvasPanel.Closed) } },
                    containerHeight = containerH
                )
            }
        }

        // 5d. Docked Inspector: Canvas Bookmarks
        AnimatedVisibility(
            visible = showBookmarks,
            enter = fadeIn(tween(MiltonMotion.EnterDurationMs, easing = MiltonMotion.DecelerateEasing)) +
                slideInHorizontally(tween(MiltonMotion.SpatialEnterMs, easing = MiltonMotion.DetentEasing)) { -side * it / 20 },
            exit = fadeOut(tween(MiltonMotion.ExitDurationMs, easing = MiltonMotion.AccelerateEasing)) +
                slideOutHorizontally(tween(MiltonMotion.SpatialExitMs, easing = MiltonMotion.AccelerateEasing)) { -side * it / 20 },
            modifier = canvasPanelModifier
        ) {
            DockedSurface(
                color = MiltonUiTokens.Surface1,
                borderStart = !(right && !compact),
                borderEnd = right && !compact,
                borderBottom = true
            ) {
                BookmarksPopover(
                    bookmarks = state.viewport.bookmarks,
                    showNavigator = options.showNavigator,
                    onToggleNavigator = { enabled -> studio.update(options.copy(showNavigator = enabled)) },
                    onAddBookmark = actions.viewport.onAddBookmark,
                    onRecallBookmark = actions.viewport.onRecallBookmark,
                    onRenameBookmark = actions.viewport.onRenameBookmark,
                    onDeleteBookmark = actions.viewport.onDeleteBookmark,
                    onFitArtwork = actions.viewport.onFitArtwork,
                    onTextInputActiveChanged = { active -> actions.document.onTextInputActiveChanged("bookmark_name", active) },
                    onClose = { updateWindows { it.copy(canvas = CanvasPanel.Closed) } },
                    containerHeight = containerH
                )
            }
        }

        // 5e. Optional Floating Navigator Minimap (off by default; sits opposite the tool rail)
        AnimatedVisibility(
            visible = options.showNavigator && visible && !editing && !showBookmarks,
            enter = chromeEnter,
            exit = chromeExit,
            modifier = Modifier
                .align(if (right) Alignment.BottomStart else Alignment.BottomEnd)
                .safeDrawingPadding()
                .padding(
                    start = if (right) 12.dp else 0.dp,
                    end = if (right) 0.dp else 12.dp,
                    bottom = bottomInset + 12.dp
                )
                .zIndex(7f)
                .studioMotion(chrome, x = -side * 8, y = 8)
        ) {
            CanvasNavigatorOverlay(
                snapshot = state.viewport.navigatorSnapshot,
                bookmarks = state.viewport.bookmarks,
                onPanToWorld = actions.viewport.onPanToWorld,
                onFitArtwork = actions.viewport.onFitArtwork,
                onClose = { studio.update(options.copy(showNavigator = false)) }
            )
        }

        // 6. Active Modifier Key HUD
        val modifierHint = state.viewport.activeModifierHint
        AnimatedVisibility(
            visible = state.viewport.isModifierHeld && !modifierHint.isNullOrEmpty(),
            enter = fadeIn(tween(MiltonMotion.FastDurationMs, easing = MiltonMotion.DecelerateEasing)),
            exit = fadeOut(tween(MiltonMotion.ExitDurationMs, easing = MiltonMotion.AccelerateEasing)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(top = topBarHeight + 8.dp)
                .zIndex(14f)
        ) {
            MiltonPopoverSurface(
                shape = RoundedCornerShape(MiltonUiTokens.RadiusInner),
                color = MiltonUiTokens.SelectionFill,
                borderColor = MiltonUiTokens.SelectionFill
            ) {
                Text(
                    text = modifierHint.orEmpty().uppercase(),
                    fontFamily = MiltonUiTokens.MonoFontFamily,
                    fontSize = MiltonUiTokens.TypeMicro,
                    fontWeight = FontWeight.SemiBold,
                    color = MiltonUiTokens.OnSelectionFill,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        // 6b. Stylus Smudge Hover Ring
        if (state.tool.smudgeHoverState.isVisible &&
            state.tool.brushType == BrushType.SMUDGE &&
            !state.tool.isEyedropperActive &&
            state.selectionState is SelectionState.Idle
        ) {
            SmudgeHoverRingOverlay(
                state = state.tool.smudgeHoverState,
                brushSize = state.tool.brushSize,
                zoomLevel = state.viewport.zoomLevel,
                modifier = Modifier.zIndex(6f)
            )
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
                .padding(12.dp)
                .zIndex(20f)
        ) {
            FloatingSurface(
                radius = MiltonUiTokens.RadiusOuter,
                modifier = Modifier.detentClickable { actions.viewport.onToggleZenMode(false) }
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
                        text = "EXIT ZEN",
                        fontFamily = MiltonUiTokens.MonoFontFamily,
                        fontSize = MiltonUiTokens.TypeCaption,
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
                .padding(bottom = 18.dp)
                .zIndex(20f)
        ) {
            MiltonPopoverSurface(
                shape = androidx.compose.foundation.shape.CircleShape
            ) {
                Text(
                    text = "ZEN MODE // TAB OR TOP-RIGHT TO EXIT",
                    fontFamily = MiltonUiTokens.MonoFontFamily,
                    fontSize = MiltonUiTokens.TypeCaption,
                    fontWeight = FontWeight.Medium,
                    color = MiltonUiTokens.TextSecondary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }

        // 9. Bottom-Center Floating Pill Toast Host
        StudioToastPill(
            message = toast,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = if (showBottomStatus) MiltonUiTokens.StatusBarHeight + 12.dp else 16.dp)
                .zIndex(25f)
        )

        // 10. Eyedropper Reticle Overlay
        if (state.tool.eyedropperReticleState.isVisible) {
            Box(modifier = Modifier.fillMaxSize().zIndex(30f)) {
                EyedropperReticleOverlay(state = state.tool.eyedropperReticleState)
            }
        }

        // 11. Keyboard Shortcuts & Gestures Dialog
        if (state.modalDialog is CanvasModalDialog.KeyboardShortcuts) {
            KeyboardShortcutsDialog(
                onDismissRequest = actions.document.onDismissModalDialog
            )
        }
    }
}
