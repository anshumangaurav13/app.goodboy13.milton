package app.goodboy13.milton

import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import app.goodboy13.milton.core.storage.DocumentStorageManager
import app.goodboy13.milton.ui.CanvasViewModel
import app.goodboy13.milton.ui.MiltonCanvasView
import app.goodboy13.milton.ui.MiltonTabletUi
import app.goodboy13.milton.ui.rememberStudioSettings
import app.goodboy13.milton.ui.state.CanvasModalDialog
import app.goodboy13.milton.ui.state.CanvasUiActions
import app.goodboy13.milton.ui.state.DocumentActions
import app.goodboy13.milton.ui.state.LayerActions
import app.goodboy13.milton.ui.state.ToolActions
import app.goodboy13.milton.ui.state.ViewportActions
import app.goodboy13.milton.ui.theme.MiltonTheme
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "MainActivity"

/**
 * Host Activity for Milton Canvas.
 * Delegates business logic, storage coordination, and state management to [CanvasViewModel]
 * while wrapping Compose chrome in [MiltonTheme].
 */
class MainActivity : ComponentActivity() {

    private lateinit var canvasView: MiltonCanvasView
    private lateinit var storageManager: DocumentStorageManager
    private lateinit var viewModel: CanvasViewModel
    private lateinit var shortcutHandler: app.goodboy13.milton.input.KeyboardShortcutHandler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storageManager = DocumentStorageManager(applicationContext)
        viewModel = ViewModelProvider(this)[CanvasViewModel::class.java]

        window.setBackgroundDrawable(null)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())

        canvasView = MiltonCanvasView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isFocusable = true
            isFocusableInTouchMode = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                isAutoHandwritingEnabled = false
            }
        }

        shortcutHandler = app.goodboy13.milton.input.KeyboardShortcutHandler(object : app.goodboy13.milton.input.KeyboardShortcutActions {
            override fun onModifierChanged(
                isSpaceHeld: Boolean,
                isCtrlHeld: Boolean,
                isAltHeld: Boolean,
                isRHeld: Boolean,
                isShiftHeld: Boolean
            ) {
                canvasView.setModifierState(isSpaceHeld, isCtrlHeld, isAltHeld, isRHeld, isShiftHeld)
                val hint = when {
                    isCtrlHeld && isAltHeld -> "Ctrl+Alt · Drag to Resize Brush"
                    isCtrlHeld && isSpaceHeld -> "Ctrl+Space · Drag to Zoom"
                    isSpaceHeld -> "Space · Drag to Pan"
                    isRHeld -> "R · Drag to Rotate"
                    isAltHeld -> "Alt · Tap/Drag Eyedropper"
                    else -> null
                }
                viewModel.setModifierHeld(isSpaceHeld || isCtrlHeld || isAltHeld || isRHeld, hint)
            }

            override fun onToggleCanvasFlip() {
                viewModel.toggleCanvasFlip(canvasView)
            }

            override fun onResetView() {
                viewModel.resetCanvas(canvasView)
            }

            override fun onToggleZoom50or100() {
                viewModel.toggleZoom50or100(canvasView)
            }

            override fun onResetRotation() {
                viewModel.resetRotation(canvasView)
            }

            override fun onSelectPaintbrush() {
                viewModel.selectPaintbrush(canvasView)
            }

            override fun onCyclePenPencil() {
                viewModel.cyclePenPencil(canvasView)
            }

            override fun onCycleEraser() {
                viewModel.cycleEraser(canvasView)
            }

            override fun onToggleEyedropper() {
                viewModel.toggleEyedropper(canvasView)
            }

            override fun onSelectLasso() {
                viewModel.selectLasso(canvasView)
            }

            override fun onSelectLiquify() {
                viewModel.selectLiquify(canvasView)
            }

            override fun onConfirmActiveMode() {
                viewModel.confirmActiveMode(canvasView)
            }

            override fun onCancelActiveMode() {
                viewModel.cancelActiveMode(canvasView)
            }

            override fun onStepBrushSize(increase: Boolean) {
                canvasView.stepBrushSize(increase)
                viewModel.flashBrushStampPreview("Size")
            }

            override fun onSetBrushOpacity(opacity: Float) {
                viewModel.setBrushOpacity(opacity, canvasView)
                viewModel.flashBrushStampPreview("Opacity")
            }

            override fun onSwapRecentColor() {
                viewModel.swapRecentColor(canvasView)
            }

            override fun onResetDefaultColor() {
                viewModel.resetDefaultColor(canvasView)
            }

            override fun onUndo() {
                canvasView.undo()
            }

            override fun onRedo() {
                canvasView.redo()
            }

            override fun onSaveProject() {
                viewModel.saveCurrentProjectToLibrary(canvasView, storageManager) {
                    viewModel.showToast("Saved project to library")
                }
            }

            override fun onAddNewLayer() {
                viewModel.addNewLayer(canvasView)
            }

            override fun onClearActiveLayer() {
                viewModel.clearActiveLayer(canvasView)
            }

            override fun onSelectLayerAbove() {
                viewModel.selectLayerAbove(canvasView)
            }

            override fun onSelectLayerBelow() {
                viewModel.selectLayerBelow(canvasView)
            }

            override fun onToggleZenMode() {
                viewModel.setZenMode(!viewModel.uiState.value.viewport.isZenMode)
            }
        })

        setContent {
            val studio = rememberStudioSettings()
            MiltonTheme(dark = studio.current.dark) {
                val uiState by viewModel.uiState.collectAsState()
                val toastMessage by viewModel.toastMessage.collectAsState()
                val layerManager = canvasView.layerManager

                val importMiltonLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        try {
                            val stream = contentResolver.openInputStream(uri)
                            if (stream != null) {
                                viewModel.importFromMiltonZip(
                                    canvasView = canvasView,
                                    storageManager = storageManager,
                                    inputStream = stream,
                                    onSuccess = { title ->
                                        viewModel.showToast("Imported '$title'")
                                    },
                                    onError = { error ->
                                        viewModel.showToast(error, isError = true)
                                    }
                                )
                            }
                        } catch (e: Exception) {
                            viewModel.showToast("Error importing file: ${e.message}", isError = true)
                        }
                    }
                }

                val importImageLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.GetContent()
                ) { uri ->
                    if (uri != null) {
                        viewModel.importImageForTracing(
                            canvasView = canvasView,
                            context = this@MainActivity,
                            uri = uri,
                            onError = { error ->
                                viewModel.showToast(error, isError = true)
                            }
                        )
                    }
                }

                LaunchedEffect(canvasView) {
                    viewModel.bindCanvasEvents(canvasView, storageManager)
                }

                val actions = remember(canvasView, layerManager, importMiltonLauncher, importImageLauncher) {
                    CanvasUiActions(
                        onStabilizerChange = { viewModel.setStabilizer(it, canvasView) },
                        tool = ToolActions(
                            onBrushTypeChange = { viewModel.setBrushType(it, canvasView) },
                            onBrushSizeChange = { viewModel.setBrushSize(it, canvasView) },
                            onBrushOpacityChange = { viewModel.setBrushOpacity(it, canvasView) },
                            onBrushHardnessChange = { viewModel.setBrushHardness(it, canvasView) },
                            onBrushSpacingChange = { viewModel.setBrushSpacing(it, canvasView) },
                            onBrushTiltChange = { viewModel.setBrushTilt(it, canvasView) },
                            onBrushFlowChange = { viewModel.setBrushFlow(it, canvasView) },
                            onBrushColorChange = { viewModel.setBrushColor(it, canvasView) },
                            onSizeBezierConfigChange = { viewModel.setSizeBezierConfig(it, canvasView) },
                            onSizeVelocityBezierConfigChange = { viewModel.setSizeVelocityBezierConfig(it, canvasView) },
                            onOpacityBezierConfigChange = { viewModel.setOpacityBezierConfig(it, canvasView) },
                            onOpacityVelocityBezierConfigChange = { viewModel.setOpacityVelocityBezierConfig(it, canvasView) },
                            onHardnessBezierConfigChange = { viewModel.setHardnessBezierConfig(it, canvasView) },
                            onHardnessVelocityBezierConfigChange = { viewModel.setHardnessVelocityBezierConfig(it, canvasView) },
                            onFlowBezierConfigChange = { viewModel.setFlowBezierConfig(it, canvasView) },
                            onFlowVelocityBezierConfigChange = { viewModel.setFlowVelocityBezierConfig(it, canvasView) },
                            onTiltBezierConfigChange = { viewModel.setTiltBezierConfig(it, canvasView) },
                            onTipRotationChange = { viewModel.setTipRotation(it, canvasView) },
                            onBrushTipChange = { viewModel.setBrushTip(it, canvasView) },
                            onGrainTypeChange = { viewModel.setGrainType(it, canvasView) },
                            onGrainScaleChange = { viewModel.setGrainScale(it, canvasView) },
                            onGrainDepthChange = { viewModel.setGrainDepth(it, canvasView) },
                            onGrainRotationChange = { viewModel.setGrainRotation(it, canvasView) },
                            onParticleNoiseChange = { viewModel.setParticleNoise(it, canvasView) },
                            onMinDensityChange = { viewModel.setMinDensity(it, canvasView) },
                            onMaxDensityChange = { viewModel.setMaxDensity(it, canvasView) },
                            onBrushWetnessChange = { viewModel.setBrushWetness(it, canvasView) },
                            onBrushMultiplyChange = { viewModel.setBrushMultiply(it, canvasView) },
                            onBrushPoolingChange = { viewModel.setBrushPooling(it, canvasView) },
                            onBrushSkipChange = { viewModel.setBrushSkip(it, canvasView) },
                            onBrushJitterChange = { viewModel.setBrushJitter(it, canvasView) },
                            onPaperBiteChange = { viewModel.setPaperBite(it, canvasView) },
                            onBrushColorMixChange = { viewModel.setBrushColorMix(it, canvasView) },
                            onBrushImpastoChange = { viewModel.setBrushImpasto(it, canvasView) },
                            onSelectGraphitePreset = { viewModel.selectGraphitePreset(it, canvasView) },
                            onSaveCustomPreset = { viewModel.saveCurrentAsPreset(it, canvasView) },
                            onDeleteCustomPreset = { viewModel.deleteCustomPreset(it, canvasView) },
                            onToggleEyedropper = { viewModel.toggleEyedropper(canvasView) },
                            onToggleStrokePrediction = { viewModel.toggleStrokePrediction(canvasView) },
                            onBrushAdjustmentActiveChange = { active, label ->
                                viewModel.setBrushStampAdjustmentPreview(active, label)
                            }
                        ),
                        viewport = ViewportActions(
                            onUndo = { canvasView.undo() },
                            onRedo = { canvasView.redo() },
                            onToggleFlipCanvas = { viewModel.toggleCanvasFlip(canvasView) },
                            onToggleZoom50or100 = { viewModel.toggleZoom50or100(canvasView) },
                            onToggleZoomLock = { viewModel.toggleZoomLock(canvasView) },
                            onCycleRotation90 = { viewModel.cycleRotation90(canvasView) },
                            onToggleRotationLock = { viewModel.toggleRotationLock(canvasView) },
                            onResetCanvas = { viewModel.resetCanvas(canvasView) },
                            onToggleZenMode = { viewModel.setZenMode(it) },
                            onSetWindowsState = { viewModel.setWorkspaceWindows(it) },
                            onAddBookmark = { name -> viewModel.addBookmark(name, canvasView, storageManager) },
                            onRecallBookmark = { bm, animate -> viewModel.recallBookmark(bm, animate, canvasView) },
                            onRenameBookmark = { id, name -> viewModel.renameBookmark(id, name, canvasView, storageManager) },
                            onDeleteBookmark = { id -> viewModel.deleteBookmark(id, canvasView, storageManager) },
                            onFitArtwork = { animate -> viewModel.fitArtwork(animate, canvasView) },
                            onPanToWorld = { wx, wy -> viewModel.panToWorld(wx, wy, canvasView) },
                            onSetNavigatorVisible = { visible -> viewModel.setNavigatorVisible(visible, canvasView) },
                            onSetSymmetryMode = { mode -> viewModel.setSymmetryMode(mode, canvasView, storageManager) },
                            onSetSymmetryAxis = { axis -> viewModel.setSymmetryAxis(axis, canvasView, storageManager) },
                            onSetSymmetryEditing = { editing -> viewModel.setSymmetryEditing(editing, canvasView) },
                            onCenterSymmetryAxis = { viewModel.centerSymmetryAxis(canvasView, storageManager) }
                        ),
                        document = DocumentActions(
                            onTitleChange = { viewModel.setDocumentTitle(it, canvasView, storageManager) },
                            onCanvasBackgroundColorChange = { viewModel.setCanvasBackgroundColor(it, canvasView, storageManager) },
                            onNewProjectClick = {
                                viewModel.handleNewProjectClick(canvasView, storageManager) {
                                    viewModel.showToast("Created new project")
                                }
                            },
                            onManualSave = {
                                viewModel.saveCurrentProjectToLibrary(canvasView, storageManager) {
                                    viewModel.showToast("Saved project to library")
                                }
                            },
                            onLoadProject = { projId ->
                                val target = storageManager.listSavedProjects().find { it.id == projId }
                                val title = target?.title ?: "Project"
                                viewModel.handleLoadProjectClick(canvasView, storageManager, projId, title) { loadedTitle ->
                                    viewModel.showToast("Loaded '$loadedTitle'")
                                }
                            },
                            onDeleteSavedProject = { projId ->
                                val target = storageManager.listSavedProjects().find { it.id == projId }
                                val title = target?.title ?: "Project"
                                viewModel.deleteProjectFromLibrary(storageManager, projId) {
                                    viewModel.showToast("Deleted '$title'")
                                }
                            },
                            onMenuOpened = { viewModel.refreshProjectMetrics(storageManager) },
                            onExportMilton = {
                                viewModel.exportMiltonProject(canvasView, storageManager, this@MainActivity) { filename, saved ->
                                    if (saved) {
                                        viewModel.showToast("Saved $filename to Downloads/Milton")
                                    } else {
                                        viewModel.showToast("Could not save $filename to Downloads/Milton", isError = true)
                                    }
                                }
                            },
                            onExportPng = {
                                viewModel.exportArtworkImage(canvasView, storageManager, this@MainActivity, true) { saved ->
                                    if (saved) {
                                        viewModel.showToast("Saved PNG to Pictures/Milton")
                                    } else {
                                        viewModel.showToast("Could not save PNG to Pictures/Milton", isError = true)
                                    }
                                }
                            },
                            onExportJpg = {
                                viewModel.exportArtworkImage(canvasView, storageManager, this@MainActivity, false) { saved ->
                                    if (saved) {
                                        viewModel.showToast("Saved JPG to Pictures/Milton")
                                    } else {
                                        viewModel.showToast("Could not save JPG to Pictures/Milton", isError = true)
                                    }
                                }
                            },
                            onImportMilton = { importMiltonLauncher.launch(arrayOf("*/*")) },
                            onImportImage = { importImageLauncher.launch("image/*") },
                            onTextInputActiveChanged = { token, active -> viewModel.setTextInputActive(token, active) },
                            onShowKeyboardShortcuts = { viewModel.setModalDialog(CanvasModalDialog.KeyboardShortcuts) },
                            onDismissModalDialog = { viewModel.dismissModalDialog() }
                        ),
                        layers = LayerActions(
                            onSelectLayer = { id -> viewModel.selectLayer(id, canvasView) },
                            onAddLayer = { viewModel.addNewLayer(canvasView) },
                            onDuplicateLayer = { id -> viewModel.duplicateLayer(id, canvasView) },
                            onDeleteLayer = { id -> viewModel.deleteLayer(id, canvasView) },
                            onMergeDownLayer = { id -> viewModel.mergeDownLayer(id, canvasView) },
                            onClearLayer = { id ->
                                canvasView.clearLayer(id)
                                viewModel.markUnsavedChanges()
                            },
                            onRenameLayer = { id, newName ->
                                layerManager.renameLayer(id, newName)
                                viewModel.updateLayers(layerManager.layers.toList(), layerManager.activeLayerId, canvasView)
                                viewModel.markUnsavedChanges()
                            },
                            onToggleLayerVisibility = { id, isVis ->
                                layerManager.setLayerVisibility(id, isVis)
                                viewModel.updateLayers(layerManager.layers.toList(), layerManager.activeLayerId, canvasView)
                            },
                            onToggleLayerAlphaLock = { id, locked ->
                                layerManager.setLayerAlphaLocked(id, locked)
                                viewModel.updateLayers(layerManager.layers.toList(), layerManager.activeLayerId, canvasView)
                                viewModel.markUnsavedChanges()
                            },
                            onToggleLayerClippingMask = { id, clipped ->
                                layerManager.setLayerClippingMask(id, clipped)
                                viewModel.updateLayers(layerManager.layers.toList(), layerManager.activeLayerId, canvasView)
                                viewModel.markUnsavedChanges()
                            },
                            onLayerOpacityChange = { id, op ->
                                layerManager.setLayerOpacity(id, op)
                                viewModel.updateLayers(layerManager.layers.toList(), layerManager.activeLayerId, canvasView)
                            },
                            onMoveLayerUp = { id ->
                                layerManager.moveLayerUp(id)
                                viewModel.updateLayers(layerManager.layers.toList(), layerManager.activeLayerId, canvasView)
                            },
                            onMoveLayerDown = { id ->
                                layerManager.moveLayerDown(id)
                                viewModel.updateLayers(layerManager.layers.toList(), layerManager.activeLayerId, canvasView)
                            },
                            onReorderLayers = { newOrderIds ->
                                layerManager.reorderLayersById(newOrderIds)
                                viewModel.updateLayers(layerManager.layers.toList(), layerManager.activeLayerId, canvasView)
                            },
                            onCreateGroup = { memberLayerId ->
                                viewModel.recordGroupChange(canvasView) {
                                    layerManager.createGroup(null, listOf(memberLayerId))
                                }
                            },
                            onRenameGroup = { groupId, newName ->
                                layerManager.renameGroup(groupId, newName)
                                viewModel.updateLayers(layerManager.layers.toList(), layerManager.activeLayerId, canvasView)
                                viewModel.markUnsavedChanges()
                            },
                            onToggleGroupVisibility = { groupId, isVis ->
                                layerManager.setGroupVisibility(groupId, isVis)
                                viewModel.updateLayers(layerManager.layers.toList(), layerManager.activeLayerId, canvasView)
                            },
                            onGroupOpacityChange = { groupId, op ->
                                layerManager.setGroupOpacity(groupId, op)
                                viewModel.updateLayers(layerManager.layers.toList(), layerManager.activeLayerId, canvasView)
                            },
                            onToggleGroupCollapsed = { groupId, collapsed ->
                                layerManager.setGroupCollapsed(groupId, collapsed)
                                viewModel.updateLayers(layerManager.layers.toList(), layerManager.activeLayerId, canvasView)
                            },
                            onMoveGroupUp = { groupId ->
                                viewModel.recordGroupChange(canvasView) {
                                    layerManager.moveGroupUp(groupId)
                                }
                            },
                            onMoveGroupDown = { groupId ->
                                viewModel.recordGroupChange(canvasView) {
                                    layerManager.moveGroupDown(groupId)
                                }
                            },
                            onUngroup = { groupId ->
                                viewModel.recordGroupChange(canvasView) {
                                    layerManager.ungroup(groupId)
                                }
                            },
                            onMoveLayerToGroup = { layerId, targetGroupId ->
                                viewModel.recordGroupChange(canvasView) {
                                    layerManager.setLayerGroup(layerId, targetGroupId)
                                }
                            },
                            onToggleTransformLayer = { id -> viewModel.toggleTransformLayer(id, canvasView) },
                            onLayersPanelVisibleChanged = { visible ->
                                canvasView.renderer.setLayersPanelVisible(canvasView, visible)
                            }
                        ),
                        transform = app.goodboy13.milton.ui.state.TransformActions(
                            onUpdateTransform = { dx, dy, sx, sy, rot, flipH, flipV ->
                                viewModel.updateTransform(dx, dy, sx, sy, rot, flipH, flipV, canvasView)
                            },
                            onCommitTransform = { viewModel.commitTransform(canvasView) },
                            onCancelTransform = { viewModel.cancelTransform(canvasView) },
                            onResetTransform = { viewModel.resetTransform(canvasView) }
                        ),
                        liquify = app.goodboy13.milton.ui.state.LiquifyActions(
                            onEnterLiquify = { viewModel.enterLiquify(canvasView) },
                            onCommitLiquify = { viewModel.commitLiquify(canvasView) },
                            onCancelLiquify = { viewModel.cancelLiquify(canvasView) },
                            onResetLiquify = { viewModel.resetLiquify(canvasView) },
                            onModeChange = { mode -> viewModel.setLiquifyMode(mode, canvasView) },
                            onSizeChange = { size -> viewModel.setLiquifyBrushSize(size, canvasView) },
                            onStrengthChange = { strength -> viewModel.setLiquifyBrushStrength(strength, canvasView) },
                            onToggleMeshGrid = { show -> viewModel.toggleLiquifyMeshGrid(show, canvasView) }
                        ),
                        timelapse = app.goodboy13.milton.ui.state.TimelapseActions(
                            onEnabledChanged = { enabled -> viewModel.setTimelapseEnabled(enabled, canvasView) },
                            onToggleAdjustArea = { viewModel.toggleTimelapseAdjustArea() },
                            onUpdateCaptureRect = { rect -> viewModel.updateTimelapseCaptureRect(rect) },
                            onDoneAdjusting = { viewModel.setTimelapseAdjustingArea(false) },
                            onBeginMoveArea = {
                                if (!viewModel.beginTimelapseMoveArea(canvasView)) {
                                    viewModel.showToast("Capture frame exceeds window", isError = true)
                                }
                            },
                            onUpdateMovePosition = { l, t -> viewModel.updateTimelapseMovePosition(l, t) },
                            onConfirmMoveArea = { viewModel.confirmTimelapseMoveArea() },
                            onCancelMoveArea = { viewModel.cancelTimelapseMoveArea() },
                            onRequestStartDialog = { viewModel.setModalDialog(CanvasModalDialog.TimelapseStart) },
                            onStart = { quality ->
                                viewModel.dismissModalDialog()
                                viewModel.startTimelapse(quality, canvasView)
                                viewModel.showToast("Timelapse started")
                            },
                            onPause = { viewModel.pauseTimelapse() },
                            onResume = { viewModel.resumeTimelapse(canvasView) },
                            onStop = { viewModel.stopTimelapse() },
                            onRequestExportDialog = { viewModel.setModalDialog(CanvasModalDialog.TimelapseExport) },
                            onExport = { cfg ->
                                viewModel.dismissModalDialog()
                                viewModel.showToast("Exporting timelapse MP4…")
                                viewModel.exportTimelapseMp4(
                                    context = this@MainActivity,
                                    config = cfg,
                                    onComplete = { savedToMovies ->
                                        if (savedToMovies) {
                                            viewModel.showToast("Saved MP4 to Movies/Milton")
                                        } else {
                                            viewModel.showToast("Exported MP4 (could not save to Movies/Milton)", isError = true)
                                        }
                                    },
                                    onError = { msg ->
                                        viewModel.showToast("Export failed: $msg", isError = true)
                                    }
                                )
                            },
                            onCancelExport = { viewModel.cancelTimelapseExport() },
                            onRequestClearDialog = {
                                viewModel.clearTimelapse()
                                viewModel.showToast("Cleared timelapse frames")
                            },
                            onConfirmClear = {
                                viewModel.dismissModalDialog()
                                viewModel.clearTimelapse()
                                viewModel.showToast("Cleared timelapse frames")
                            }
                        )
                    )
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    AndroidView(
                        factory = { canvasView },
                        modifier = Modifier.fillMaxSize()
                    )

                    MiltonTabletUi(
                        studio = studio,
                        drawing = canvasView.drawing,
                        state = uiState,
                        actions = actions,
                        viewport = canvasView.renderer.viewport,
                        toast = toastMessage
                    )

                    when (val modal = uiState.modalDialog) {
                        is CanvasModalDialog.ConfirmNewProject -> {
                            AlertDialog(
                                onDismissRequest = { viewModel.dismissModalDialog() },
                                title = {
                                    Text(
                                        "Start New Project?",
                                        fontFamily = MiltonUiTokens.HeadingFontFamily,
                                        color = MiltonUiTokens.TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = MiltonUiTokens.TypeHeadline
                                    )
                                },
                                text = {
                                    Text(
                                        "Do you want to save the current artwork before starting a new project, or discard unsaved changes?",
                                        color = MiltonUiTokens.TextSecondary
                                    )
                                },
                                confirmButton = {
                                    TextButton(
                                        onClick = {
                                            viewModel.dismissModalDialog()
                                            viewModel.saveCurrentProjectToLibrary(canvasView, storageManager) {
                                                viewModel.createNewBlankProject(canvasView, storageManager) {
                                                    viewModel.showToast("Saved & created new project")
                                                }
                                            }
                                        },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MiltonUiTokens.AccentPrimaryText)
                                    ) {
                                        Text("Save & New", fontWeight = FontWeight.SemiBold)
                                    }
                                },
                                dismissButton = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(
                                            onClick = { viewModel.dismissModalDialog() },
                                            colors = ButtonDefaults.textButtonColors(contentColor = MiltonUiTokens.TextMuted)
                                        ) {
                                            Text("Cancel")
                                        }
                                        TextButton(
                                            onClick = {
                                                viewModel.dismissModalDialog()
                                                viewModel.createNewBlankProject(canvasView, storageManager) {
                                                    viewModel.showToast("Created new project")
                                                }
                                            },
                                            colors = ButtonDefaults.textButtonColors(contentColor = MiltonUiTokens.AccentDestructive)
                                        ) {
                                            Text("Discard & New")
                                        }
                                    }
                                },
                                containerColor = MiltonUiTokens.SurfaceDialog,
                                tonalElevation = 0.dp,
                                shape = RoundedCornerShape(MiltonUiTokens.RadiusOuter)
                            )
                        }

                        is CanvasModalDialog.ConfirmLoadProject -> {
                            AlertDialog(
                                onDismissRequest = { viewModel.dismissModalDialog() },
                                title = {
                                    Text(
                                        "Open Project?",
                                        fontFamily = MiltonUiTokens.HeadingFontFamily,
                                        color = MiltonUiTokens.TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = MiltonUiTokens.TypeHeadline
                                    )
                                },
                                text = {
                                    Text(
                                        "Save current artwork before opening '${modal.projectTitle}', or discard unsaved changes?",
                                        color = MiltonUiTokens.TextSecondary
                                    )
                                },
                                confirmButton = {
                                    TextButton(
                                        onClick = {
                                            viewModel.dismissModalDialog()
                                            viewModel.saveCurrentProjectToLibrary(canvasView, storageManager) {
                                                viewModel.loadProjectFromLibrary(canvasView, storageManager, modal.projectId) { loadedTitle ->
                                                    viewModel.showToast("Saved & loaded '$loadedTitle'")
                                                }
                                            }
                                        },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MiltonUiTokens.AccentPrimaryText)
                                    ) {
                                        Text("Save & Open", fontWeight = FontWeight.SemiBold)
                                    }
                                },
                                dismissButton = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(
                                            onClick = { viewModel.dismissModalDialog() },
                                            colors = ButtonDefaults.textButtonColors(contentColor = MiltonUiTokens.TextMuted)
                                        ) {
                                            Text("Cancel")
                                        }
                                        TextButton(
                                            onClick = {
                                                viewModel.dismissModalDialog()
                                                viewModel.loadProjectFromLibrary(canvasView, storageManager, modal.projectId) { loadedTitle ->
                                                    viewModel.showToast("Loaded '$loadedTitle'")
                                                }
                                            },
                                            colors = ButtonDefaults.textButtonColors(contentColor = MiltonUiTokens.AccentDestructive)
                                        ) {
                                            Text("Discard & Open")
                                        }
                                    }
                                },
                                containerColor = MiltonUiTokens.SurfaceDialog,
                                tonalElevation = 0.dp,
                                shape = RoundedCornerShape(MiltonUiTokens.RadiusOuter)
                            )
                        }

                        is CanvasModalDialog.TimelapseStart -> {
                            val tl = uiState.timelapse
                            val rect = when (tl) {
                                is app.goodboy13.milton.core.timelapse.TimelapseState.IdleEmpty -> tl.captureRect
                                is app.goodboy13.milton.core.timelapse.TimelapseState.Stopped -> tl.captureRect
                                is app.goodboy13.milton.core.timelapse.TimelapseState.Paused -> tl.captureRect
                                else -> app.goodboy13.milton.core.timelapse.CaptureRectPx.defaultForSurface(
                                    canvasView.width.takeIf { it > 1 } ?: 1920,
                                    canvasView.height.takeIf { it > 1 } ?: 1200
                                )
                            }
                            val existingCount = when (tl) {
                                is app.goodboy13.milton.core.timelapse.TimelapseState.Stopped -> tl.frameCount
                                is app.goodboy13.milton.core.timelapse.TimelapseState.Paused -> tl.frameCount
                                else -> 0
                            }
                            app.goodboy13.milton.ui.timelapse.TimelapseStartDialog(
                                captureRect = rect,
                                hasExistingFrames = existingCount > 0,
                                existingFrameCount = existingCount,
                                onStart = { quality -> actions.timelapse.onStart(quality) },
                                onDismiss = { viewModel.dismissModalDialog() }
                            )
                        }

                        is CanvasModalDialog.TimelapseExport -> {
                            val tl = uiState.timelapse
                            val rect = when (tl) {
                                is app.goodboy13.milton.core.timelapse.TimelapseState.Recording -> tl.captureRect
                                is app.goodboy13.milton.core.timelapse.TimelapseState.Paused -> tl.captureRect
                                is app.goodboy13.milton.core.timelapse.TimelapseState.Stopped -> tl.captureRect
                                else -> null
                            }
                            val count = when (tl) {
                                is app.goodboy13.milton.core.timelapse.TimelapseState.Recording -> tl.frameCount
                                is app.goodboy13.milton.core.timelapse.TimelapseState.Paused -> tl.frameCount
                                is app.goodboy13.milton.core.timelapse.TimelapseState.Stopped -> tl.frameCount
                                else -> 0
                            }
                            if (rect != null && count > 0) {
                                app.goodboy13.milton.ui.timelapse.TimelapseExportDialog(
                                    captureRect = rect,
                                    frameCount = count,
                                    onExport = { cfg -> actions.timelapse.onExport(cfg) },
                                    onDismiss = { viewModel.dismissModalDialog() }
                                )
                            } else {
                                viewModel.dismissModalDialog()
                            }
                        }

                        else -> {}
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (::viewModel.isInitialized) {
            if (viewModel.isTextInputActive.value) {
                return super.dispatchKeyEvent(event)
            }
            if (viewModel.uiState.value.modalDialog != CanvasModalDialog.None) {
                if (event.action == android.view.KeyEvent.ACTION_DOWN && event.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE) {
                    viewModel.dismissModalDialog()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }

        if (::shortcutHandler.isInitialized) {
            if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                if (shortcutHandler.handleKeyDown(event.keyCode, event)) {
                    return true
                }
            } else if (event.action == android.view.KeyEvent.ACTION_UP) {
                if (shortcutHandler.handleKeyUp(event.keyCode, event)) {
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus && ::shortcutHandler.isInitialized) {
            shortcutHandler.resetModifiers()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::canvasView.isInitialized && ::viewModel.isInitialized) {
            viewModel.resumeTimelapseForLifecycle(canvasView)
        }
    }

    override fun onPause() {
        super.onPause()
        if (::shortcutHandler.isInitialized) {
            shortcutHandler.resetModifiers()
        }
        if (::canvasView.isInitialized) {
            canvasView.finishActiveSmudge()
            canvasView.saveToolPreferences(applicationContext)
        }
        if (::canvasView.isInitialized && ::storageManager.isInitialized && ::viewModel.isInitialized) {
            runBlocking(Dispatchers.IO) {
                withTimeoutOrNull(4000L) {
                    canvasView.awaitGlCommitSync(600L)
                    viewModel.flushTimelapseForLifecycle(canvasView)
                    storageManager.flushAutosaveNow(viewModel.uiState.value.document.documentTitle, canvasView)
                }
            }
        }
    }
}
