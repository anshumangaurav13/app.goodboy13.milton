package app.goodboy13.milton.ui.state

import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.brush.TipRotation
import app.goodboy13.milton.core.model.BezierControlPoints
import app.goodboy13.milton.core.symmetry.SymmetryMode
import app.goodboy13.milton.core.viewport.CanvasBookmark

/**
 * Callbacks for stylus brush and color operations.
 */
data class ToolActions(
    val onBrushTypeChange: (BrushType) -> Unit = {},
    val onBrushSizeChange: (Float) -> Unit = {},
    val onBrushOpacityChange: (Float) -> Unit = {},
    val onBrushHardnessChange: (Float) -> Unit = {},
    val onBrushSpacingChange: (Float) -> Unit = {},
    val onBrushTiltChange: (Float) -> Unit = {},
    val onBrushFlowChange: (Float) -> Unit = {},
    val onBrushColorChange: (Int) -> Unit = {},
    val onSizeBezierConfigChange: (BezierControlPoints) -> Unit = {},
    val onSizeVelocityBezierConfigChange: (BezierControlPoints) -> Unit = {},
    val onOpacityBezierConfigChange: (BezierControlPoints) -> Unit = {},
    val onOpacityVelocityBezierConfigChange: (BezierControlPoints) -> Unit = {},
    val onHardnessBezierConfigChange: (BezierControlPoints) -> Unit = {},
    val onHardnessVelocityBezierConfigChange: (BezierControlPoints) -> Unit = {},
    val onFlowBezierConfigChange: (BezierControlPoints) -> Unit = {},
    val onFlowVelocityBezierConfigChange: (BezierControlPoints) -> Unit = {},
    val onTiltBezierConfigChange: (BezierControlPoints) -> Unit = {},
    val onTipRotationChange: (TipRotation) -> Unit = {},
    val onBrushTipChange: (BrushTip) -> Unit = {},
    val onGrainTypeChange: (Int) -> Unit = {},
    val onGrainScaleChange: (Float) -> Unit = {},
    val onGrainDepthChange: (Float) -> Unit = {},
    val onGrainRotationChange: (Float) -> Unit = {},
    val onParticleNoiseChange: (Float) -> Unit = {},
    val onMinDensityChange: (Float) -> Unit = {},
    val onMaxDensityChange: (Float) -> Unit = {},
    val onBrushWetnessChange: (Float) -> Unit = {},
    val onBrushMultiplyChange: (Float) -> Unit = {},
    val onBrushPoolingChange: (Float) -> Unit = {},
    val onBrushSkipChange: (Float) -> Unit = {},
    val onBrushJitterChange: (Float) -> Unit = {},
    val onPaperBiteChange: (Float) -> Unit = {},
    val onBrushColorMixChange: (Float) -> Unit = {},
    val onBrushImpastoChange: (Float) -> Unit = {},
    val onSelectGraphitePreset: (app.goodboy13.milton.core.constants.GraphitePreset) -> Unit = {},
    val onSaveCustomPreset: (String) -> Unit = {},
    val onDeleteCustomPreset: (String) -> Unit = {},
    val onToggleEyedropper: () -> Unit = {},
    val onToggleStrokePrediction: () -> Unit = {},
    val onBrushAdjustmentActiveChange: (isActive: Boolean, parameterLabel: String) -> Unit = { _, _ -> }
)

/**
 * Callbacks for viewport navigation, locks, undo/redo, and zen mode.
 */
data class ViewportActions(
    val onUndo: () -> Unit = {},
    val onRedo: () -> Unit = {},
    val onToggleFlipCanvas: () -> Unit = {},
    val onToggleZoom50or100: () -> Unit = {},
    val onToggleZoomLock: () -> Unit = {},
    val onCycleRotation90: () -> Unit = {},
    val onToggleRotationLock: () -> Unit = {},
    val onResetCanvas: () -> Unit = {},
    val onToggleZenMode: (Boolean) -> Unit = {},
    val onSetWindowsState: (WorkspaceWindowsState) -> Unit = {},
    val onAddBookmark: (String) -> Unit = {},
    val onRecallBookmark: (CanvasBookmark, Boolean) -> Unit = { _, _ -> },
    val onRenameBookmark: (String, String) -> Unit = { _, _ -> },
    val onDeleteBookmark: (String) -> Unit = {},
    val onFitArtwork: (Boolean) -> Unit = {},
    val onPanToWorld: (Float, Float) -> Unit = { _, _ -> },
    val onSetNavigatorVisible: (Boolean) -> Unit = {},
    val onSetSymmetryMode: (SymmetryMode) -> Unit = {},
    val onSetSymmetryAxis: (Float) -> Unit = {},
    val onSetSymmetryEditing: (Boolean) -> Unit = {},
    val onCenterSymmetryAxis: () -> Unit = {}
)

/**
 * Callbacks for document metadata, project management, and exports.
 */
data class DocumentActions(
    val onTitleChange: (String) -> Unit = {},
    val onCanvasBackgroundColorChange: (Int) -> Unit = {},
    val onNewProjectClick: () -> Unit = {},
    val onManualSave: () -> Unit = {},
    val onLoadProject: (String) -> Unit = {},
    val onDeleteSavedProject: (String) -> Unit = {},
    val onMenuOpened: () -> Unit = {},
    val onExportMilton: () -> Unit = {},
    val onExportPng: () -> Unit = {},
    val onExportJpg: () -> Unit = {},
    val onImportMilton: () -> Unit = {},
    val onImportImage: () -> Unit = {},
    val onTextInputActiveChanged: (String, Boolean) -> Unit = { _, _ -> },
    val onShowKeyboardShortcuts: () -> Unit = {},
    val onDismissModalDialog: () -> Unit = {}
)

/**
 * Callbacks for layer hierarchy management and reordering.
 */
data class LayerActions(
    val onSelectLayer: (Long) -> Unit = {},
    val onAddLayer: () -> Unit = {},
    val onDuplicateLayer: (Long) -> Unit = {},
    val onDeleteLayer: (Long) -> Unit = {},
    val onMergeDownLayer: (Long) -> Unit = {},
    val onClearLayer: (Long) -> Unit = {},
    val onRenameLayer: (Long, String) -> Unit = { _, _ -> },
    val onToggleLayerVisibility: (Long, Boolean) -> Unit = { _, _ -> },
    val onToggleLayerAlphaLock: (Long, Boolean) -> Unit = { _, _ -> },
    val onToggleLayerClippingMask: (Long, Boolean) -> Unit = { _, _ -> },
    val onLayerOpacityChange: (Long, Float) -> Unit = { _, _ -> },
    val onMoveLayerUp: (Long) -> Unit = {},
    val onMoveLayerDown: (Long) -> Unit = {},
    val onReorderLayers: (List<Long>) -> Unit = {},
    val onCreateGroup: (Long) -> Unit = {},
    val onRenameGroup: (Long, String) -> Unit = { _, _ -> },
    val onToggleGroupVisibility: (Long, Boolean) -> Unit = { _, _ -> },
    val onGroupOpacityChange: (Long, Float) -> Unit = { _, _ -> },
    val onToggleGroupCollapsed: (Long, Boolean) -> Unit = { _, _ -> },
    val onMoveGroupUp: (Long) -> Unit = {},
    val onMoveGroupDown: (Long) -> Unit = {},
    val onUngroup: (Long) -> Unit = {},
    val onMoveLayerToGroup: (Long, Long?) -> Unit = { _, _ -> },
    val onToggleTransformLayer: (Long) -> Unit = {},
    val onLayersPanelVisibleChanged: (Boolean) -> Unit = {}
)

/**
 * Callbacks for Lasso selection and free transform manipulation.
 */
data class TransformActions(
    val onUpdateTransform: (
        dx: Float?,
        dy: Float?,
        sx: Float?,
        sy: Float?,
        rot: Float?,
        flipH: Boolean?,
        flipV: Boolean?
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    val onCommitTransform: () -> Unit = {},
    val onCancelTransform: () -> Unit = {},
    val onResetTransform: () -> Unit = {}
)

/**
 * Callbacks for Liquify deformation sessions.
 */
data class LiquifyActions(
    val onEnterLiquify: () -> Unit = {},
    val onCommitLiquify: () -> Unit = {},
    val onCancelLiquify: () -> Unit = {},
    val onResetLiquify: () -> Unit = {},
    val onModeChange: (app.goodboy13.milton.core.liquify.LiquifyMode) -> Unit = {},
    val onSizeChange: (Float) -> Unit = {},
    val onStrengthChange: (Float) -> Unit = {},
    val onToggleMeshGrid: (Boolean) -> Unit = {}
)

/**
 * Callbacks for screen-space timelapse recording and MP4 export.
 */
data class TimelapseActions(
    val onEnabledChanged: (Boolean) -> Unit = {},
    val onToggleAdjustArea: () -> Unit = {},
    val onUpdateCaptureRect: (app.goodboy13.milton.core.timelapse.CaptureRectPx) -> Unit = {},
    val onDoneAdjusting: () -> Unit = {},
    val onBeginMoveArea: () -> Unit = {},
    val onUpdateMovePosition: (left: Int, top: Int) -> Unit = { _, _ -> },
    val onConfirmMoveArea: () -> Unit = {},
    val onCancelMoveArea: () -> Unit = {},
    val onRequestStartDialog: () -> Unit = {},
    val onStart: (app.goodboy13.milton.core.timelapse.TimelapseFrameQuality) -> Unit = {},
    val onPause: () -> Unit = {},
    val onResume: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onRequestExportDialog: () -> Unit = {},
    val onExport: (app.goodboy13.milton.core.timelapse.TimelapseExportConfig) -> Unit = {},
    val onCancelExport: () -> Unit = {},
    val onRequestClearDialog: () -> Unit = {},
    val onConfirmClear: () -> Unit = {}
)

/**
 * Consolidated action bundle passed to MiltonTabletUi.
 */
data class CanvasUiActions(
    val tool: ToolActions = ToolActions(),
    val onStabilizerChange: (Float) -> Unit = {},
    val viewport: ViewportActions = ViewportActions(),
    val document: DocumentActions = DocumentActions(),
    val layers: LayerActions = LayerActions(),
    val transform: TransformActions = TransformActions(),
    val liquify: LiquifyActions = LiquifyActions(),
    val timelapse: TimelapseActions = TimelapseActions()
)
