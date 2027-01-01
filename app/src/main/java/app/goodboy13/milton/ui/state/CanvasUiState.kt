package app.goodboy13.milton.ui.state

import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.brush.TipRotation
import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.layer.Layer
import app.goodboy13.milton.core.layer.LayerGroup
import app.goodboy13.milton.core.model.BezierControlPoints
import app.goodboy13.milton.core.selection.SelectionState
import app.goodboy13.milton.core.storage.SavedProjectSummary
import app.goodboy13.milton.core.symmetry.SymmetryState
import app.goodboy13.milton.core.viewport.CanvasBookmark
import app.goodboy13.milton.core.viewport.NavigatorSnapshot
import app.goodboy13.milton.ui.EyedropperReticleState
import app.goodboy13.milton.ui.SmudgeHoverState

/**
 * Live brush stamp indicator state shown when adjusting size, opacity, hardness, or flow.
 */
data class BrushStampPreviewState(
    val isActive: Boolean = false,
    val activeParameter: String = "",
    val sizePx: Float = 0f,
    val opacity: Float = 0f,
    val hardness: Float = 0.85f,
    val colorRgb: Int = PaletteDefaults.DEFAULT_BRUSH_COLOR,
    val brushType: BrushType = BrushType.PENCIL
)

/**
 * State representing the active stylus brush, color, and stroke dynamics.
 */
data class ToolUiState(
    val brushType: BrushType = BrushType.PENCIL,
    val brushSize: Float = BrushDefaults.getDefaultSize(BrushType.PENCIL),
    val brushOpacity: Float = BrushDefaults.getDefaultOpacity(BrushType.PENCIL),
    val brushHardness: Float = BrushDefaults.getDefaultHardness(BrushType.PENCIL),
    val brushSpacing: Float = BrushDefaults.getDefaultSpacing(BrushType.PENCIL),
    val brushTilt: Float = BrushDefaults.getDefaultTilt(BrushType.PENCIL),
    val brushFlow: Float = BrushDefaults.getDefaultFlow(BrushType.PENCIL),
    val brushColorRgb: Int = PaletteDefaults.DEFAULT_BRUSH_COLOR,
    val sizeBezierConfig: BezierControlPoints = BrushDefaults.getDefaultSizeBezier(BrushType.PENCIL),
    val sizeVelocityBezierConfig: BezierControlPoints = BrushDefaults.getDefaultSizeVelocityBezier(BrushType.PENCIL),
    val opacityBezierConfig: BezierControlPoints = BrushDefaults.getDefaultOpacityBezier(BrushType.PENCIL),
    val opacityVelocityBezierConfig: BezierControlPoints = BrushDefaults.getDefaultOpacityVelocityBezier(BrushType.PENCIL),
    val hardnessBezierConfig: BezierControlPoints = BrushDefaults.getDefaultHardnessBezier(BrushType.PENCIL),
    val hardnessVelocityBezierConfig: BezierControlPoints = BrushDefaults.getDefaultHardnessVelocityBezier(BrushType.PENCIL),
    val flowBezierConfig: BezierControlPoints = BrushDefaults.getDefaultFlowBezier(BrushType.PENCIL),
    val flowVelocityBezierConfig: BezierControlPoints = BrushDefaults.getDefaultFlowVelocityBezier(BrushType.PENCIL),
    val tiltBezierConfig: BezierControlPoints = BrushDefaults.getDefaultTiltBezier(BrushType.PENCIL),
    val tip: BrushTip = BrushTip.GRAPHITE,
    val tipRotation: TipRotation = BrushDefaults.SKETCH_ROTATION,
    val grainType: Int = BrushDefaults.getDefaultGrainType(BrushType.PENCIL),
    val grainScale: Float = BrushDefaults.getDefaultGrainScale(BrushType.PENCIL),
    val grainDepth: Float = BrushDefaults.getDefaultGrainDepth(BrushType.PENCIL),
    val grainRotation: Float = BrushDefaults.getDefaultGrainRotation(BrushType.PENCIL),
    val particleNoise: Float = BrushDefaults.DEFAULT_PARTICLE_NOISE,
    val minDensity: Float = BrushDefaults.DEFAULT_MIN_DENSITY,
    val maxDensity: Float = BrushDefaults.DEFAULT_MAX_DENSITY,
    val brushWetness: Float = BrushDefaults.getDefaultWetness(BrushType.PENCIL),
    val brushMultiply: Float = BrushDefaults.getDefaultMultiply(BrushType.PENCIL),
    val brushPooling: Float = BrushDefaults.getDefaultPooling(BrushType.PENCIL),
    val brushSkip: Float = BrushDefaults.getDefaultSkip(BrushType.PENCIL),
    val brushJitter: Float = BrushDefaults.getDefaultJitter(BrushType.PENCIL),
    val paperBite: Float = BrushDefaults.getDefaultPaperBite(BrushType.PENCIL),
    val brushColorMix: Float = BrushDefaults.getDefaultColorMix(BrushType.PENCIL),
    val brushImpasto: Float = BrushDefaults.getDefaultImpasto(BrushType.PENCIL),
    val activePreset: String = BrushDefaults.DEFAULT_GRAPHITE_PRESET,
    val activePaintPreset: String = BrushDefaults.DEFAULT_PAINT_PRESET,
    val customPresets: List<app.goodboy13.milton.core.constants.GraphitePreset> = emptyList(),
    val customPaintPresets: List<app.goodboy13.milton.core.constants.GraphitePreset> = emptyList(),
    val isEraserMode: Boolean = BrushDefaults.getDefaultIsEraser(BrushType.PENCIL),
    val isEyedropperActive: Boolean = false,
    val isStrokePredictionEnabled: Boolean = false,
    val recentColors: List<Int> = PaletteDefaults.DEFAULT_RECENT_COLORS,
    val eyedropperReticleState: EyedropperReticleState = EyedropperReticleState(),
    val smudgeHoverState: SmudgeHoverState = SmudgeHoverState(),
    val stampPreview: BrushStampPreviewState = BrushStampPreviewState()
) {
    val allGraphitePresets: List<app.goodboy13.milton.core.constants.GraphitePreset>
        get() = BrushDefaults.GRAPHITE_PRESETS + customPresets
}

/**
 * State representing open anchored utility popovers in standard layout mode.
 */
enum class CanvasPanel { Closed, Color, Layers, Bookmarks }

data class WorkspaceWindowsState(
    val studioOpen: Boolean = false,
    val canvas: CanvasPanel = CanvasPanel.Closed
) {
    fun setStudio(open: Boolean, compact: Boolean) = copy(
        studioOpen = open,
        canvas = if (compact && open) CanvasPanel.Closed else canvas
    )

    fun toggle(target: CanvasPanel, compact: Boolean): WorkspaceWindowsState = when {
        canvas == target -> copy(canvas = CanvasPanel.Closed)
        compact -> WorkspaceWindowsState(canvas = target)
        else -> copy(canvas = target)
    }
}

/**
 * State machine representing workspace layout: Standard workspace with anchored popovers,
 * or Zen mode (immersive distraction-free canvas) that tucks chrome away while saving previous layout.
 */
sealed interface WorkspaceLayoutMode {
    data class Standard(val windows: WorkspaceWindowsState = WorkspaceWindowsState()) : WorkspaceLayoutMode
    data class Zen(val savedWindows: WorkspaceWindowsState = WorkspaceWindowsState()) : WorkspaceLayoutMode
}

/**
 * Exclusive active canvas interaction mode derived from tool & selection state so incompatible
 * modes cannot overlap.
 */
sealed interface CanvasMode {
    data class Drawing(val brushType: BrushType) : CanvasMode
    object Eyedropper : CanvasMode
    data class LassoSelecting(val forLiquify: Boolean) : CanvasMode
    data class Transforming(val isImagePlacement: Boolean, val layerCount: Int) : CanvasMode
    data class Liquifying(val layerCount: Int) : CanvasMode
}

/**
 * Single exclusive modal dialog state.
 */
sealed interface CanvasModalDialog {
    object None : CanvasModalDialog
    object ConfirmNewProject : CanvasModalDialog
    data class ConfirmLoadProject(val projectId: String, val projectTitle: String) : CanvasModalDialog
    object KeyboardShortcuts : CanvasModalDialog
    object TimelapseStart : CanvasModalDialog
    object TimelapseExport : CanvasModalDialog
}

/**
 * State representing camera viewport transform, locks, and history availability.
 * [viewportRevision] increments on every pan/zoom/rotate/flip change so overlays stay locked to GL frames.
 */
data class ViewportUiState(
    val zoomLevel: Float = 0.5f,
    val rotationDegrees: Float = 0f,
    val isCanvasFlipped: Boolean = false,
    val isZoomLocked: Boolean = false,
    val isRotationLocked: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val layoutMode: WorkspaceLayoutMode = WorkspaceLayoutMode.Standard(),
    val isModifierHeld: Boolean = false,
    val activeModifierHint: String? = null,
    val viewportRevision: Long = 0L,
    val bookmarks: List<CanvasBookmark> = emptyList(),
    val navigatorSnapshot: NavigatorSnapshot = NavigatorSnapshot()
) {
    val isZenMode: Boolean get() = layoutMode is WorkspaceLayoutMode.Zen

    constructor(
        zoomLevel: Float = 0.5f,
        rotationDegrees: Float = 0f,
        isCanvasFlipped: Boolean = false,
        isZoomLocked: Boolean = false,
        isRotationLocked: Boolean = false,
        canUndo: Boolean = false,
        canRedo: Boolean = false,
        isZenMode: Boolean,
        isModifierHeld: Boolean = false,
        viewportRevision: Long = 0L
    ) : this(
        zoomLevel = zoomLevel,
        rotationDegrees = rotationDegrees,
        isCanvasFlipped = isCanvasFlipped,
        isZoomLocked = isZoomLocked,
        isRotationLocked = isRotationLocked,
        canUndo = canUndo,
        canRedo = canRedo,
        layoutMode = if (isZenMode) WorkspaceLayoutMode.Zen() else WorkspaceLayoutMode.Standard(),
        isModifierHeld = isModifierHeld,
        viewportRevision = viewportRevision
    )
}

/**
 * State representing document metadata, projects library catalog, and system storage metrics.
 */
data class DocumentUiState(
    val documentTitle: String = "Untitled Artwork",
    val activeProjectId: String? = null,
    val hasUnsavedChanges: Boolean = false,
    val isSaving: Boolean = false,
    val canvasBackgroundColor: Int = PaletteDefaults.CANVAS_BACKGROUND_DEFAULT,
    val savedProjects: List<SavedProjectSummary> = emptyList(),
    val totalSavedProjectsSize: String = "0 KB",
    val currentProjectDiskSize: String = "0 KB",
    val appRamUsageMb: Int = 0
)

/**
 * State representing the layer hierarchy and selection.
 */
data class LayersUiState(
    val layers: List<Layer> = emptyList(),
    val activeLayerId: Long = 1L,
    val groups: List<LayerGroup> = emptyList()
)

/**
 * Consolidated immutable state object for the entire Milton Canvas UI.
 */
data class CanvasUiState(
    val tool: ToolUiState = ToolUiState(),
    val stabilizer: Float = BrushDefaults.DEFAULT_STABILIZER,
    val viewport: ViewportUiState = ViewportUiState(),
    val symmetry: SymmetryState = SymmetryState(),
    val document: DocumentUiState = DocumentUiState(),
    val layers: LayersUiState = LayersUiState(),
    val selectionState: SelectionState = SelectionState.Idle,
    val selectedTransformLayerIds: Set<Long> = emptySet(),
    val modalDialog: CanvasModalDialog = CanvasModalDialog.None,
    val timelapse: app.goodboy13.milton.core.timelapse.TimelapseState = app.goodboy13.milton.core.timelapse.TimelapseState.Off
) {
    val canvasMode: CanvasMode
        get() = when {
            tool.isEyedropperActive -> CanvasMode.Eyedropper
            selectionState is SelectionState.ActiveTransform -> CanvasMode.Transforming(
                isImagePlacement = selectionState.session.isImagePlacement,
                layerCount = selectionState.session.targetLayerIds.size
            )
            selectionState is SelectionState.ActiveLiquify -> CanvasMode.Liquifying(
                layerCount = selectionState.session.targetLayerIds.size
            )
            selectionState is SelectionState.DrawingLasso -> CanvasMode.LassoSelecting(
                forLiquify = tool.brushType == BrushType.LIQUIFY
            )
            else -> CanvasMode.Drawing(tool.brushType)
        }
}
