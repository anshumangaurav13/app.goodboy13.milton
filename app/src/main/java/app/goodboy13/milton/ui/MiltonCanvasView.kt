package app.goodboy13.milton.ui

import android.content.Context
import android.os.Build
import android.util.AttributeSet
import android.util.Log
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.graphics.lowlatency.GLFrontBufferedRenderer
import app.goodboy13.milton.core.brush.BrushDab
import app.goodboy13.milton.core.brush.BrushEngine
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.brush.PencilDynamics
import app.goodboy13.milton.core.brush.TipOrientation
import app.goodboy13.milton.core.gl.DabPacket
import app.goodboy13.milton.core.gl.GlRenderCommand
import app.goodboy13.milton.core.gl.MiltonCanvasRenderer
import app.goodboy13.milton.core.history.AddLayerCommand
import app.goodboy13.milton.core.layer.Layer
import app.goodboy13.milton.core.selection.SelectionState
import app.goodboy13.milton.core.selection.SelectionTransformManager
import app.goodboy13.milton.core.symmetry.SymmetryMath
import app.goodboy13.milton.core.symmetry.SymmetryState
import app.goodboy13.milton.core.viewport.CanvasBookmark
import app.goodboy13.milton.core.viewport.NavigatorSnapshot
import app.goodboy13.milton.input.CanvasGestureDetector

data class EyedropperReticleState(
    val screenX: Float = 0f,
    val screenY: Float = 0f,
    val color: Int = 0,
    val isVisible: Boolean = false,
    val isTouching: Boolean = false
)

data class SmudgeHoverState(
    val screenX: Float = 0f,
    val screenY: Float = 0f,
    val isVisible: Boolean = false
)

/**
 * Pure Infinite Canvas View:
 * - Stylus-only drawing (rejects fingers/palm for drawing).
 * - Multi-touch finger navigation (pan, zoom, rotate).
 * - Ultra-low latency front buffering.
 */
class MiltonCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : SurfaceView(context, attrs, defStyleAttr) {

    companion object {
        private const val TAG = "MiltonCanvasView"
    }

    private val tileBudget = app.goodboy13.milton.core.memory.TileBudget.forDevice(context)
    val renderer = MiltonCanvasRenderer(
        layerManager = app.goodboy13.milton.core.layer.LayerManager(
            cacheBaseDir = context.cacheDir.resolve("milton_tile_cache"),
            maxResidentTilesPerLayer = tileBudget
        )
    )
    val layerManager: app.goodboy13.milton.core.layer.LayerManager get() = renderer.layerManager
    val brushEngine = BrushEngine()
    val selectionManager = SelectionTransformManager()
    val liquifyManager = app.goodboy13.milton.core.liquify.LiquifyManager(selectionManager)
    var selectedTransformLayerIds: Set<Long> = emptySet()

    private var frontBufferedRenderer: GLFrontBufferedRenderer<DabPacket>? = null
    private var lastViewportPostTime: Long = 0L
    private var activeLiveStrokeId: Long = 0L
    private val touchCoords = FloatArray(2)
    private val strokeRingBuffer = app.goodboy13.milton.core.memory.NativeDabRingBuffer(app.goodboy13.milton.core.memory.NativeDabRingBuffer.DEFAULT_CAPACITY)

    init {
        brushEngine.properties.applyPreset(app.goodboy13.milton.core.brush.BrushType.PENCIL)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            isAutoHandwritingEnabled = false
        }
        renderer.engine.selectionManager = selectionManager
        renderer.onRequestRedraw = {
            post { requestRedraw() }
        }
        renderer.setGrainParams(
            brushEngine.properties.grainType,
            brushEngine.properties.grainScale,
            brushEngine.properties.grainDepth,
            brushEngine.properties.grainRotation
        )
        renderer.setPhysicalParams(
            brushEngine.properties.particleNoise,
            brushEngine.properties.minDensity,
            brushEngine.properties.maxDensity
        )
        renderer.setWetness(brushEngine.properties.wetness)
        renderer.setMultiply(brushEngine.properties.multiply)
        renderer.setPaperBite(brushEngine.properties.paperBite)
    }

    private val gestureDetector = CanvasGestureDetector(
        listener = object : CanvasGestureDetector.GestureListener {
            override fun onPanZoomRotate(
                prevFocalX: Float,
                prevFocalY: Float,
                curFocalX: Float,
                curFocalY: Float,
                zoomFactor: Float,
                angleDelta: Float
            ) {
                renderer.viewport.applyGesture(
                    prevFocalX, prevFocalY,
                    curFocalX, curFocalY,
                    zoomFactor, angleDelta
                )
                frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastViewportPostTime > 16L) {
                    lastViewportPostTime = now
                    post { onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees) }
                }
            }

            override fun onGestureStart() {
                cancelViewAnimation()
            }

            override fun onGestureEnd() {
                lastViewportPostTime = android.os.SystemClock.uptimeMillis()
                post {
                    onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees)
                    onViewportSettled?.invoke()
                }
                renderer.requestTrimBudget()
                frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
            }

            override fun onFling(vx: Float, vy: Float) {
                // Fling updates handled via onPanZoomRotate callbacks
            }

            override fun onUndo() {
                undo()
            }

            override fun onRedo() {
                redo()
            }
        },
        density = context.resources.displayMetrics.density
    )

    var onViewportChanged: ((zoom: Float, rotationDegrees: Float) -> Unit)? = null
    var onViewportSettled: (() -> Unit)? = null
    var onSurfaceSizeChanged: ((width: Int, height: Int) -> Unit)? = null

    var isZoomLocked: Boolean
        get() = gestureDetector.isZoomLocked
        set(value) { gestureDetector.isZoomLocked = value }

    var isRotationLocked: Boolean
        get() = gestureDetector.isRotationLocked
        set(value) { gestureDetector.isRotationLocked = value }

    var isCanvasFlipped: Boolean
        get() = renderer.viewport.isFlippedHorizontally
        set(value) {
            if (renderer.viewport.isFlippedHorizontally != value) {
                renderer.viewport.isFlippedHorizontally = value
                requestRedraw()
            }
        }

    fun toggleCanvasFlip(): Boolean {
        cancelViewAnimation()
        renderer.viewport.isFlippedHorizontally = !renderer.viewport.isFlippedHorizontally
        requestRedraw()
        post { onViewportSettled?.invoke() }
        return renderer.viewport.isFlippedHorizontally
    }

    var isThumbnailCaptureEnabled: Boolean
        get() = renderer.isThumbnailCaptureEnabled
        set(value) { renderer.isThumbnailCaptureEnabled = value }

    val currentZoom: Float
        get() = renderer.viewport.zoom

    val currentRotation: Float
        get() = renderer.viewport.rotationDegrees

    var brushType: app.goodboy13.milton.core.brush.BrushType
        get() = brushEngine.properties.brushType
        set(value) {
            finishActiveSmudge()
            if (value != app.goodboy13.milton.core.brush.BrushType.SMUDGE) clearSmudgeHover()
            brushEngine.properties.applyPreset(value)
            isEraserMode = (value == app.goodboy13.milton.core.brush.BrushType.ERASER)
            renderer.setGrainParams(
                brushEngine.properties.grainType,
                brushEngine.properties.grainScale,
                brushEngine.properties.grainDepth,
                brushEngine.properties.grainRotation
            )
            renderer.setPhysicalParams(
                brushEngine.properties.particleNoise,
                brushEngine.properties.minDensity,
                brushEngine.properties.maxDensity
            )
            renderer.setWetness(brushEngine.properties.wetness)
            renderer.setMultiply(brushEngine.properties.multiply)
        }

    var isEraserMode: Boolean = false
        set(value) {
            field = value
            if (value) {
                if (brushEngine.properties.brushType != app.goodboy13.milton.core.brush.BrushType.ERASER) {
                    brushEngine.properties.applyPreset(app.goodboy13.milton.core.brush.BrushType.ERASER)
                }
            } else {
                if (brushEngine.properties.brushType == app.goodboy13.milton.core.brush.BrushType.ERASER) {
                    brushEngine.properties.applyPreset(app.goodboy13.milton.core.brush.BrushType.PEN)
                }
            }
        }

    var brushSize: Float
        get() = brushEngine.properties.size
        set(value) {
            brushEngine.properties.size = value
        }

    var brushOpacity: Float
        get() = brushEngine.properties.opacity
        set(value) {
            brushEngine.properties.opacity = value
        }

    var brushHardness: Float
        get() = brushEngine.properties.hardness
        set(value) {
            brushEngine.properties.hardness = value
        }

    var brushSpacing: Float
        get() = brushEngine.properties.spacing
        set(value) {
            brushEngine.properties.spacing = value.coerceIn(0.02f, 0.35f)
        }

    var brushTilt: Float
        get() = brushEngine.properties.tilt
        set(value) {
            brushEngine.properties.tilt = value
        }

    var brushFlow: Float
        get() = brushEngine.properties.flow
        set(value) {
            brushEngine.properties.flow = value
        }

    var brushColorRgb: Int
        get() = brushEngine.properties.colorRgb
        set(value) {
            brushEngine.properties.colorRgb = value
        }

    var sizeBezierConfig: app.goodboy13.milton.core.model.BezierControlPoints
        get() = brushEngine.properties.sizeBezierConfig
        set(value) {
            brushEngine.properties.sizeBezierConfig = value
        }

    var sizeVelocityBezierConfig: app.goodboy13.milton.core.model.BezierControlPoints
        get() = brushEngine.properties.sizeVelocityBezierConfig
        set(value) {
            brushEngine.properties.sizeVelocityBezierConfig = value
        }

    var opacityBezierConfig: app.goodboy13.milton.core.model.BezierControlPoints
        get() = brushEngine.properties.opacityBezierConfig
        set(value) {
            brushEngine.properties.opacityBezierConfig = value
        }

    var opacityVelocityBezierConfig: app.goodboy13.milton.core.model.BezierControlPoints
        get() = brushEngine.properties.opacityVelocityBezierConfig
        set(value) {
            brushEngine.properties.opacityVelocityBezierConfig = value
        }

    var hardnessBezierConfig: app.goodboy13.milton.core.model.BezierControlPoints
        get() = brushEngine.properties.hardnessBezierConfig
        set(value) {
            brushEngine.properties.hardnessBezierConfig = value
        }

    var hardnessVelocityBezierConfig: app.goodboy13.milton.core.model.BezierControlPoints
        get() = brushEngine.properties.hardnessVelocityBezierConfig
        set(value) {
            brushEngine.properties.hardnessVelocityBezierConfig = value
        }

    var flowBezierConfig: app.goodboy13.milton.core.model.BezierControlPoints
        get() = brushEngine.properties.flowBezierConfig
        set(value) {
            brushEngine.properties.flowBezierConfig = value
        }

    var flowVelocityBezierConfig: app.goodboy13.milton.core.model.BezierControlPoints
        get() = brushEngine.properties.flowVelocityBezierConfig
        set(value) {
            brushEngine.properties.flowVelocityBezierConfig = value
        }

    var tiltBezierConfig: app.goodboy13.milton.core.model.BezierControlPoints
        get() = brushEngine.properties.tiltBezierConfig
        set(value) {
            brushEngine.properties.tiltBezierConfig = value
        }

    var bezierConfig: app.goodboy13.milton.core.model.BezierControlPoints
        get() = brushEngine.properties.sizeBezierConfig
        set(value) {
            brushEngine.properties.sizeBezierConfig = value
        }

    var grainType: Int
        get() = brushEngine.properties.grainType
        set(value) {
            brushEngine.properties.grainType = value
            renderer.setGrainParams(value, brushEngine.properties.grainScale, brushEngine.properties.grainDepth, brushEngine.properties.grainRotation)
        }

    var grainScale: Float
        get() = brushEngine.properties.grainScale
        set(value) {
            brushEngine.properties.grainScale = value
            renderer.setGrainParams(brushEngine.properties.grainType, value, brushEngine.properties.grainDepth, brushEngine.properties.grainRotation)
        }

    var grainDepth: Float
        get() = brushEngine.properties.grainDepth
        set(value) {
            brushEngine.properties.grainDepth = value
            renderer.setGrainParams(brushEngine.properties.grainType, brushEngine.properties.grainScale, value, brushEngine.properties.grainRotation)
        }

    var grainRotation: Float
        get() = brushEngine.properties.grainRotation
        set(value) {
            val wrapped = ((value % 360f) + 360f) % 360f
            brushEngine.properties.grainRotation = wrapped
            renderer.setGrainParams(brushEngine.properties.grainType, brushEngine.properties.grainScale, brushEngine.properties.grainDepth, wrapped)
        }

    var particleNoise: Float
        get() = brushEngine.properties.particleNoise
        set(value) {
            brushEngine.properties.particleNoise = value
            renderer.setPhysicalParams(value, brushEngine.properties.minDensity, brushEngine.properties.maxDensity)
        }

    var minDensity: Float
        get() = brushEngine.properties.minDensity
        set(value) {
            brushEngine.properties.minDensity = value
            renderer.setPhysicalParams(brushEngine.properties.particleNoise, value, brushEngine.properties.maxDensity)
        }

    var maxDensity: Float
        get() = brushEngine.properties.maxDensity
        set(value) {
            brushEngine.properties.maxDensity = value
            renderer.setPhysicalParams(brushEngine.properties.particleNoise, brushEngine.properties.minDensity, value)
        }

    var brushWetness: Float
        get() = brushEngine.properties.wetness
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            brushEngine.properties.wetness = clamped
            renderer.setWetness(clamped)
        }

    var brushMultiply: Float
        get() = brushEngine.properties.multiply
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            brushEngine.properties.multiply = clamped
            renderer.setMultiply(clamped)
        }

    var brushPooling: Float
        get() = brushEngine.properties.pooling
        set(value) {
            brushEngine.properties.pooling = value.coerceIn(0f, 1f)
        }

    var brushSkip: Float
        get() = brushEngine.properties.skip
        set(value) {
            brushEngine.properties.skip = value.coerceIn(0f, 1f)
        }

    var brushJitter: Float
        get() = brushEngine.properties.jitter
        set(value) {
            brushEngine.properties.jitter = value.coerceIn(0f, 1f)
        }

    var paperBite: Float
        get() = brushEngine.properties.paperBite
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            brushEngine.properties.paperBite = clamped
            renderer.setPaperBite(clamped)
        }

    var brushColorMix: Float
        get() = brushEngine.properties.colorMix
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            brushEngine.properties.colorMix = clamped
            renderer.setColorMix(clamped)
        }

    var brushImpasto: Float
        get() = brushEngine.properties.impasto
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            brushEngine.properties.impasto = clamped
            renderer.setImpasto(clamped)
        }

    private fun dispatchFrontBufferUpdate(startHead: Long, isEraser: Boolean, pressure: Float) {
        val primaryCount = (strokeRingBuffer.headIndex - startHead).toInt()
        if (symmetryState.isActive && primaryCount > 0) {
            SymmetryMath.appendMirroredDabs(strokeRingBuffer, startHead, primaryCount, symmetryState)
        }
        val addedCount = (strokeRingBuffer.headIndex - startHead).toInt()
        val canPredict = isStrokePredictionEnabled && !isEraser && !symmetryState.isActive
        val prediction = if (canPredict && brushEngine.getPredictionState(predictionStateBuffer)) {
            app.goodboy13.milton.core.brush.StrokePredictor.buildPrediction(
                state = predictionStateBuffer,
                stabilizer = brushEngine.stabilizer,
                zoom = renderer.viewport.zoom,
                colorRgb = brushEngine.properties.colorRgb,
                brushMode = strokeRingBuffer.getBrushMode(strokeRingBuffer.headIndex - 1L),
                pressure = pressure
            )
        } else {
            null
        }

        if (addedCount > 0) {
            renderer.queueRingDabs(strokeRingBuffer, startHead, addedCount)
        }
        if (isEraser) {
            if (addedCount > 0) {
                frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
            }
        } else if (addedCount > 0 || prediction != null || isStrokePredictionEnabled) {
            frontBufferedRenderer?.renderFrontBufferedLayer(
                DabPacket(
                    ringBuffer = strokeRingBuffer,
                    ringStartHead = startHead,
                    ringCount = addedCount,
                    strokeId = activeLiveStrokeId,
                    prediction = prediction
                )
            )
        }
    }

    var isStrokePredictionEnabled: Boolean = false
    private val predictionStateBuffer = FloatArray(12)

    var activePreset: String
        get() = brushEngine.properties.activePreset
        set(value) {
            brushEngine.properties.activePreset = value
        }

    var activePaintPreset: String
        get() = brushEngine.properties.activePaintPreset
        set(value) {
            brushEngine.properties.activePaintPreset = value
        }

    fun updatePhysicsParams() {
        renderer.setGrainParams(
            brushEngine.properties.grainType,
            brushEngine.properties.grainScale,
            brushEngine.properties.grainDepth,
            brushEngine.properties.grainRotation
        )
        renderer.setPhysicalParams(
            brushEngine.properties.particleNoise,
            brushEngine.properties.minDensity,
            brushEngine.properties.maxDensity
        )
        renderer.setWetness(brushEngine.properties.wetness)
        renderer.setMultiply(brushEngine.properties.multiply)
        renderer.setPaperBite(brushEngine.properties.paperBite)
        renderer.setColorMix(brushEngine.properties.colorMix)
        renderer.setImpasto(brushEngine.properties.impasto)
    }

    var backgroundColorRgb: Int
        get() = renderer.backgroundColorRgb
        set(value) {
            renderer.backgroundColorRgb = value
            requestRedraw()
        }

    /**
     * Formal states for eyedropper reticle interaction and color sampling.
     */
    sealed interface EyedropperInteractionState {
        object Inactive : EyedropperInteractionState
        data class Hovering(val screenX: Float, val screenY: Float, val sampledColor: Int) : EyedropperInteractionState
        data class Touching(val screenX: Float, val screenY: Float, val sampledColor: Int) : EyedropperInteractionState
    }

    /**
     * Formal modes for touch and stylus input arbitration.
     */
    sealed interface CanvasInputMode {
        object Idle : CanvasInputMode
        data class EyedropperSampling(val isHover: Boolean) : CanvasInputMode
        data class SpringLoaded(val mode: SpringLoadedMode) : CanvasInputMode
        object MultiTouchGesturing : CanvasInputMode
        data class StylusDrawing(val isEraser: Boolean) : CanvasInputMode
        object Smudging : CanvasInputMode
        data class StylusLasso(val forLiquify: Boolean) : CanvasInputMode
        data class StylusLiquifyDeforming(val mode: app.goodboy13.milton.core.liquify.LiquifyMode) : CanvasInputMode
    }

    var eyedropperInteractionState: EyedropperInteractionState = EyedropperInteractionState.Inactive
        private set

    val isEyedropperTouching: Boolean get() = eyedropperInteractionState is EyedropperInteractionState.Touching
    val isEyedropperHovering: Boolean get() = eyedropperInteractionState is EyedropperInteractionState.Hovering

    private val drawingState = kotlinx.coroutines.flow.MutableStateFlow(false)
    val drawing: kotlinx.coroutines.flow.StateFlow<Boolean> get() = drawingState

    var currentInputMode: CanvasInputMode = CanvasInputMode.Idle
        private set(value) {
            field = value
            drawingState.value = value is CanvasInputMode.StylusDrawing || value == CanvasInputMode.Smudging
        }

    var isEyedropperMode: Boolean = false
        set(value) {
            if (value) {
                finishActiveSmudge()
                clearSmudgeHover()
            }
            field = value
            if (!value) {
                eyedropperInteractionState = EyedropperInteractionState.Inactive
                onEyedropperReticleChanged?.invoke(EyedropperReticleState(isVisible = false))
            }
        }

    var onColorPicked: ((Int) -> Unit)? = null
    var onEyedropperReticleChanged: ((EyedropperReticleState) -> Unit)? = null
    var onSmudgeHoverChanged: ((SmudgeHoverState) -> Unit)? = null
    private var isSmudgeHoverVisible: Boolean = false
    var onStrokeCompleted: ((Int) -> Unit)? = null
    var onAlphaLockBlockedEraser: (() -> Unit)? = null

    private var eraserBlockedByAlphaLock: Boolean = false

    private var lastSampledColor: Int = 0xFF000000.toInt()
    private var lastEyedropperScreenX: Float = 0f
    private var lastEyedropperScreenY: Float = 0f

    fun undo() {
        finishActiveSmudge(cancelled = true)
        renderer.requestUndo()
        frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
    }

    fun redo() {
        finishActiveSmudge(cancelled = true)
        renderer.requestRedo()
        frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
    }

    fun addLayer(name: String? = null, insertAboveActive: Boolean = true): Layer? {
        val activeBefore = layerManager.activeLayerId
        val newLayer = layerManager.addLayer(name, insertAboveActive) ?: return null
        val storageIndex = layerManager.layers.indexOf(newLayer)
        renderer.undoManager.pushAddLayer(
            layerId = newLayer.id,
            name = newLayer.name,
            opacity = newLayer.opacity,
            isVisible = newLayer.isVisible,
            storageIndex = storageIndex,
            activeLayerIdBefore = activeBefore
        )
        return newLayer
    }

    fun deleteLayer(layerId: Long) {
        renderer.deleteLayer(this, layerId)
    }

    fun duplicateLayer(layerId: Long) {
        renderer.duplicateLayer(this, layerId)
    }

    fun mergeDownLayer(layerId: Long) {
        renderer.mergeDownLayer(this, layerId)
    }

    fun clearLayer(layerId: Long) {
        renderer.clearLayer(this, layerId)
    }

    enum class SpringLoadedMode {
        NONE,
        PAN,
        SCRUBBY_ZOOM,
        ROTATE,
        BRUSH_RESIZE,
        EYEDROPPER
    }

    var isSpaceHeld: Boolean = false
    var isCtrlHeld: Boolean = false
    var isAltHeld: Boolean = false
    var isRHeld: Boolean = false
    var isShiftHeld: Boolean = false

    fun setModifierState(space: Boolean, ctrl: Boolean, alt: Boolean, r: Boolean, shift: Boolean) {
        val altWasHeld = isAltHeld
        isSpaceHeld = space
        isCtrlHeld = ctrl
        isAltHeld = alt
        isRHeld = r
        isShiftHeld = shift

        // If any modifier is pressed, cancel any in-progress lasso stroke immediately
        if (space || ctrl || alt || r) {
            clearSmudgeHover()
            if (selectionManager.state.value is SelectionState.DrawingLasso) {
                selectionManager.cancelLasso()
            }
        }

        // If all modifiers are released, finalize any active spring-loaded interaction
        if (!space && !ctrl && !alt && !r && activeSpringMode != SpringLoadedMode.NONE) {
            if (activeSpringMode == SpringLoadedMode.PAN || activeSpringMode == SpringLoadedMode.SCRUBBY_ZOOM || activeSpringMode == SpringLoadedMode.ROTATE) {
                renderer.requestTrimBudget()
                frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
                post {
                    onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees)
                    onViewportSettled?.invoke()
                }
            } else if (activeSpringMode == SpringLoadedMode.EYEDROPPER) {
                eyedropperInteractionState = EyedropperInteractionState.Inactive
                onEyedropperReticleChanged?.invoke(EyedropperReticleState(isVisible = false))
                onColorPicked?.invoke(lastSampledColor)
            }
            activeSpringMode = SpringLoadedMode.NONE
            currentInputMode = CanvasInputMode.Idle
        }

        if (!alt && altWasHeld) {
            if (activeSpringMode == SpringLoadedMode.EYEDROPPER) {
                activeSpringMode = SpringLoadedMode.NONE
                currentInputMode = CanvasInputMode.Idle
            }
            if (!isEyedropperMode) {
                eyedropperInteractionState = EyedropperInteractionState.Inactive
                onEyedropperReticleChanged?.invoke(EyedropperReticleState(isVisible = false))
            }
        }
    }

    var onBrushSizeChangedInteractively: ((Float) -> Unit)? = null
    var onBrushResizePreviewStateChanged: ((Boolean, Float) -> Unit)? = null
    private var lastStylusLiftTimeMs: Long = 0L

    private var activeSpringMode: SpringLoadedMode = SpringLoadedMode.NONE
    private var springStartScreenX: Float = 0f
    private var springStartScreenY: Float = 0f
    private var springLastScreenX: Float = 0f
    private var springLastScreenY: Float = 0f
    private var springStartBrushSize: Float = 35f
    private var springLastAngle: Float = 0f

    private var lastStylusScreenX: Float = 0f
    private var lastStylusScreenY: Float = 0f
    private var lastStylusAlignment: Float = 0f
    private val tipOrientation = TipOrientation()

    private fun tipAngle(tilt: Float, azimuth: Float) =
        tipOrientation.sample(tilt, azimuth, currentRotation, isCanvasFlipped)

    var bookmarks: List<CanvasBookmark> = emptyList()
    var symmetryState: SymmetryState = SymmetryState()

    private var viewAnimStart: CanvasBookmark? = null
    private var viewAnimTarget: CanvasBookmark? = null
    private var viewAnimStartMs: Long = 0L
    private val viewAnimDurationMs: Long = 240L
    private val viewAnimRunnable = object : Runnable {
        override fun run() {
            val start = viewAnimStart ?: return
            val target = viewAnimTarget ?: return
            val elapsed = android.os.SystemClock.uptimeMillis() - viewAnimStartMs
            val t = (elapsed.toFloat() / viewAnimDurationMs.toFloat()).coerceIn(0f, 1f)
            val next = CanvasBookmark.interpolate(start, target, t)
            renderer.viewport.applyBookmark(next)
            requestRedraw()
            onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees)
            if (t < 1f) {
                postOnAnimation(this)
            } else {
                viewAnimStart = null
                viewAnimTarget = null
                onViewportSettled?.invoke()
            }
        }
    }

    fun cancelViewAnimation() {
        if (viewAnimStart != null || viewAnimTarget != null) {
            removeCallbacks(viewAnimRunnable)
            viewAnimStart = null
            viewAnimTarget = null
        }
    }

    fun animateToBookmark(target: CanvasBookmark, animate: Boolean) {
        cancelViewAnimation()
        val safeTarget = target.sanitized()
        if (!animate) {
            renderer.viewport.applyBookmark(safeTarget)
            requestRedraw()
            post {
                onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees)
                onViewportSettled?.invoke()
            }
            return
        }
        viewAnimStart = renderer.viewport.captureBookmark("anim_start", "Current")
        viewAnimTarget = safeTarget
        viewAnimStartMs = android.os.SystemClock.uptimeMillis()
        postOnAnimation(viewAnimRunnable)
    }

    fun panToWorld(worldX: Float, worldY: Float) {
        cancelViewAnimation()
        renderer.viewport.setCenterWorld(worldX, worldY)
        requestRedraw()
        post {
            onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees)
            onViewportSettled?.invoke()
        }
    }

    fun buildNavigatorSnapshot(): NavigatorSnapshot {
        val tileSize = app.goodboy13.milton.core.tile.TileCoord.TILE_SIZE.toFloat()
        val tileRects = ArrayList<app.goodboy13.milton.core.model.WorldRect>()
        for (layer in layerManager.layers) {
            if (!layer.isVisible || layer.opacity <= 0.001f) continue
            for (tile in layer.tileMap.getAllTiles()) {
                if (!tile.hasContent) continue
                val left = tile.coord.tx * tileSize
                val top = tile.coord.ty * tileSize
                tileRects.add(
                    app.goodboy13.milton.core.model.WorldRect(left, top, left + tileSize, top + tileSize)
                )
            }
        }
        val vp = renderer.viewport
        val sw = vp.screenWidth.toFloat()
        val sh = vp.screenHeight.toFloat()
        val corners = listOf(
            vp.screenToWorld(0f, 0f),
            vp.screenToWorld(sw, 0f),
            vp.screenToWorld(sw, sh),
            vp.screenToWorld(0f, sh)
        )
        return NavigatorSnapshot(
            populatedTiles = tileRects,
            viewportCorners = corners,
            viewportBounds = vp.getVisibleWorldBounds()
        )
    }

    fun fitArtwork(animate: Boolean): Boolean {
        val vp = renderer.viewport
        val snapshot = buildNavigatorSnapshot()
        val fit = CanvasBookmark.computeFitView(snapshot.populatedTiles, vp.screenWidth, vp.screenHeight) ?: return false
        animateToBookmark(fit, animate)
        return true
    }

    private fun shouldAnimateViewTransitions(): Boolean {
        return try {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) > 0f
        } catch (_: Exception) {
            true
        }
    }

    fun resetCanvas(animate: Boolean = shouldAnimateViewTransitions()) {
        val currentZoom = renderer.viewport.zoom
        val targetZoom = if (kotlin.math.abs(currentZoom - 0.5f) < 0.08f) 1.0f else 0.5f
        val target = CanvasBookmark(
            id = "reset",
            name = "Reset",
            centerWorldX = 0f,
            centerWorldY = 0f,
            zoom = targetZoom,
            rotationDegrees = 0f,
            isFlippedHorizontally = false
        )
        animateToBookmark(target, animate)
        renderer.viewport.hasRestoredState = false
    }

    fun resetRotation() {
        cancelViewAnimation()
        val cx = renderer.viewport.screenWidth * 0.5f
        val cy = renderer.viewport.screenHeight * 0.5f
        val cur = ((renderer.viewport.rotationDegrees % 360f) + 360f) % 360f
        var delta = -cur
        if (delta < -180f) delta += 360f
        if (delta > 180f) delta -= 360f
        renderer.viewport.applyGesture(cx, cy, cx, cy, 1.0f, delta)
        requestRedraw()
        post {
            onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees)
            onViewportSettled?.invoke()
        }
    }

    /**
     * Cycles canvas rotation cleanly through [0, 90, 180, 270] degrees pivoted around screen center
     * without translating back to the world origin.
     */
    fun cycleRotation90() {
        cancelViewAnimation()
        val cx = renderer.viewport.screenWidth * 0.5f
        val cy = renderer.viewport.screenHeight * 0.5f
        val cur = ((renderer.viewport.rotationDegrees % 360f) + 360f) % 360f
        val targetDeg = when {
            cur < 1.5f || cur > 358.5f -> 90f
            kotlin.math.abs(cur - 90f) <= 1.5f -> 180f
            kotlin.math.abs(cur - 180f) <= 1.5f -> 270f
            else -> 0f
        }
        var delta = targetDeg - cur
        while (delta > 180f) delta -= 360f
        while (delta <= -180f) delta += 360f
        renderer.viewport.applyGesture(cx, cy, cx, cy, 1.0f, delta)
        requestRedraw()
        post {
            onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees)
            onViewportSettled?.invoke()
        }
    }

    /**
     * Cycles zoom between 50% and 100% pivoted around screen center without translating to world origin.
     */
    fun toggleZoom50or100() {
        cancelViewAnimation()
        val targetZoom = if (kotlin.math.abs(renderer.viewport.zoom - 0.5f) < 0.04f) 1.0f else 0.5f
        val cx = renderer.viewport.screenWidth * 0.5f
        val cy = renderer.viewport.screenHeight * 0.5f
        val factor = targetZoom / renderer.viewport.zoom
        renderer.viewport.applyGesture(cx, cy, cx, cy, factor, 0f)
        requestRedraw()
        post {
            onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees)
            onViewportSettled?.invoke()
        }
    }

    fun stepBrushSize(increase: Boolean) {
        val current = brushSize
        val step = when {
            current < 10f -> 1f
            current < 30f -> 2f
            current < 70f -> 5f
            current < 150f -> 10f
            current < 300f -> 25f
            else -> 50f
        }
        val newSize = if (increase) (current + step).coerceAtMost(1000f) else (current - step).coerceAtLeast(1f)
        brushSize = newSize
        onBrushSizeChangedInteractively?.invoke(newSize)
    }

    fun loadToolPreferences(context: Context) {
        brushEngine.properties.loadPreferences(context)
        brushColorRgb = app.goodboy13.milton.core.preferences.ToolPreferences.loadBrushColor(context, brushColorRgb)
        renderer.setGrainParams(
            brushEngine.properties.grainType,
            brushEngine.properties.grainScale,
            brushEngine.properties.grainDepth,
            brushEngine.properties.grainRotation
        )
        renderer.setPhysicalParams(
            brushEngine.properties.particleNoise,
            brushEngine.properties.minDensity,
            brushEngine.properties.maxDensity
        )
        renderer.setWetness(brushEngine.properties.wetness)
        renderer.setMultiply(brushEngine.properties.multiply)
        renderer.setPaperBite(brushEngine.properties.paperBite)
        renderer.setColorMix(brushEngine.properties.colorMix)
        renderer.setImpasto(brushEngine.properties.impasto)
    }

    fun saveToolPreferences(context: Context) {
        brushEngine.properties.savePreferences(context)
        app.goodboy13.milton.core.preferences.ToolPreferences.saveBrushColor(context, brushColorRgb)
    }

    fun requestRedraw() {
        frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
    }

    /**
     * Triggers a multi-buffered GL frame and blocks the calling non-GL thread until all queued
     * strokes, tile stamps, and layer mutations have been handed off to UndoManager.
     */
    fun awaitGlCommitSync(timeoutMs: Long = 500L) {
        if (frontBufferedRenderer == null) return
        val latch = java.util.concurrent.CountDownLatch(1)
        renderer.runAfterNextCommit { latch.countDown() }
        requestRedraw()
        try {
            latch.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        renderer.onColorPicked = { color ->
            post {
                lastSampledColor = color
                if (isEyedropperTouching || isEyedropperHovering) {
                    onEyedropperReticleChanged?.invoke(
                        EyedropperReticleState(
                            screenX = lastEyedropperScreenX,
                            screenY = lastEyedropperScreenY,
                            color = color,
                            isVisible = true,
                            isTouching = isEyedropperTouching
                        )
                    )
                }
            }
        }
        frontBufferedRenderer = GLFrontBufferedRenderer(this, renderer)
        Log.i(TAG, "GLFrontBufferedRenderer attached to window")
    }

    override fun onDetachedFromWindow() {
        clearSmudgeHover()
        gestureDetector.release()
        frontBufferedRenderer?.release(true) {
            renderer.cleanup()
        }
        cancelViewAnimation()
        frontBufferedRenderer = null
        super.onDetachedFromWindow()
        Log.i(TAG, "GLFrontBufferedRenderer released")
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) clearSmudgeHover()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        renderer.viewport.preserveCenterOnResize(w, h, oldw, oldh)
        if (oldw == 0 && oldh == 0 && !renderer.viewport.hasRestoredState) {
            renderer.viewport.reset()
        }
        frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
        post {
            onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees)
            onSurfaceSizeChanged?.invoke(w, h)
        }
        Log.i(TAG, "onSizeChanged: width=$w, height=$h (preserved visible center)")
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        if (handleEyedropperHover(event)) {
            clearSmudgeHover()
            return true
        }
        if (handleSmudgeHover(event)) return true
        return super.onHoverEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_HOVER_MOVE ||
            event.actionMasked == MotionEvent.ACTION_HOVER_ENTER ||
            event.actionMasked == MotionEvent.ACTION_HOVER_EXIT) {
            if (handleEyedropperHover(event)) {
                clearSmudgeHover()
                return true
            }
            if (handleSmudgeHover(event)) return true
        }
        return super.onGenericMotionEvent(event)
    }

    private fun clearSmudgeHover() {
        if (!isSmudgeHoverVisible) return
        isSmudgeHoverVisible = false
        onSmudgeHoverChanged?.invoke(SmudgeHoverState(isVisible = false))
    }

    private fun handleSmudgeHover(event: MotionEvent): Boolean {
        val toolType = if (event.pointerCount > 0) event.getToolType(0) else MotionEvent.TOOL_TYPE_UNKNOWN
        val stylusEraserButtonHeld =
            (event.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0
        val canHover = brushType == BrushType.SMUDGE &&
            !isEyedropperMode &&
            !isAltHeld &&
            activeSpringMode == SpringLoadedMode.NONE &&
            currentInputMode == CanvasInputMode.Idle &&
            selectionManager.state.value is SelectionState.Idle &&
            !stylusEraserButtonHeld &&
            (toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_MOUSE)

        if (!canHover) {
            clearSmudgeHover()
            return false
        }

        return when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                if (!event.x.isFinite() || !event.y.isFinite()) {
                    clearSmudgeHover()
                    return false
                }
                isSmudgeHoverVisible = true
                onSmudgeHoverChanged?.invoke(
                    SmudgeHoverState(screenX = event.x, screenY = event.y, isVisible = true)
                )
                true
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                clearSmudgeHover()
                true
            }
            else -> false
        }
    }

    private fun handleEyedropperHover(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val isEyedropperActive = isEyedropperMode || isAltHeld

        if (!isEyedropperActive) {
            if (eyedropperInteractionState is EyedropperInteractionState.Hovering) {
                eyedropperInteractionState = EyedropperInteractionState.Inactive
                if (currentInputMode is CanvasInputMode.EyedropperSampling) {
                    currentInputMode = CanvasInputMode.Idle
                }
                onEyedropperReticleChanged?.invoke(EyedropperReticleState(isVisible = false))
            }
            return false
        }

        when (action) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                currentInputMode = CanvasInputMode.EyedropperSampling(isHover = true)
                eyedropperInteractionState = EyedropperInteractionState.Hovering(event.x, event.y, lastSampledColor)
                lastEyedropperScreenX = event.x
                lastEyedropperScreenY = event.y
                val worldPos = renderer.viewport.screenToWorld(event.x, event.y)
                renderer.requestColorPick(worldPos.x, worldPos.y)
                requestRedraw()
                onEyedropperReticleChanged?.invoke(
                    EyedropperReticleState(
                        screenX = event.x,
                        screenY = event.y,
                        color = lastSampledColor,
                        isVisible = true,
                        isTouching = false
                    )
                )
                return true
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                if (eyedropperInteractionState !is EyedropperInteractionState.Touching) {
                    eyedropperInteractionState = EyedropperInteractionState.Inactive
                    if (currentInputMode is CanvasInputMode.EyedropperSampling) {
                        currentInputMode = CanvasInputMode.Idle
                    }
                    onEyedropperReticleChanged?.invoke(
                        EyedropperReticleState(isVisible = false)
                    )
                }
                return true
            }
        }
        return false
    }

    fun finishActiveSmudge(cancelled: Boolean = false) {
        if (currentInputMode != CanvasInputMode.Smudging) return
        currentInputMode = CanvasInputMode.Idle
        renderer.engine.enqueueCommand(GlRenderCommand.EndSmudge(cancelled))
        requestRedraw()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_CANCEL && currentInputMode == CanvasInputMode.Smudging) {
            finishActiveSmudge(cancelled = true)
            return true
        }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            cancelViewAnimation()
            clearSmudgeHover()
            requestUnbufferedDispatch(event)
            if (eyedropperInteractionState is EyedropperInteractionState.Hovering) {
                eyedropperInteractionState = EyedropperInteractionState.Inactive
            }
        }

        val action = event.actionMasked

        // 0. Eyedropper sampling mode
        if (isEyedropperMode) {
            parent?.requestDisallowInterceptTouchEvent(true)
            val worldPos = renderer.viewport.screenToWorld(event.x, event.y)
            lastEyedropperScreenX = event.x
            lastEyedropperScreenY = event.y

            when (action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    currentInputMode = CanvasInputMode.EyedropperSampling(isHover = false)
                    eyedropperInteractionState = EyedropperInteractionState.Touching(event.x, event.y, lastSampledColor)
                    renderer.requestColorPick(worldPos.x, worldPos.y)
                    requestRedraw()
                    onEyedropperReticleChanged?.invoke(
                        EyedropperReticleState(
                            screenX = event.x,
                            screenY = event.y,
                            color = lastSampledColor,
                            isVisible = true,
                            isTouching = true
                        )
                    )
                }
                MotionEvent.ACTION_UP -> {
                    eyedropperInteractionState = EyedropperInteractionState.Inactive
                    currentInputMode = CanvasInputMode.Idle
                    isEyedropperMode = false
                    onEyedropperReticleChanged?.invoke(
                        EyedropperReticleState(isVisible = false)
                    )
                    // Commit color only upon lift
                    onColorPicked?.invoke(lastSampledColor)
                }
                MotionEvent.ACTION_CANCEL -> {
                    eyedropperInteractionState = EyedropperInteractionState.Inactive
                    currentInputMode = CanvasInputMode.Idle
                    isEyedropperMode = false
                    onEyedropperReticleChanged?.invoke(
                        EyedropperReticleState(isVisible = false)
                    )
                }
            }
            return true
        }

        val pointerCount = event.pointerCount

        // 1. Identify if any pointer is a hardware stylus
        var stylusIndex = -1
        for (i in 0 until pointerCount) {
            val tool = event.getToolType(i)
            if (tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER) {
                stylusIndex = i
                break
            }
        }

        // 2. Spring-loaded viewport modifiers (Held Key + Drag)
        val desiredSpringMode = when {
            isCtrlHeld && isAltHeld -> SpringLoadedMode.BRUSH_RESIZE
            isCtrlHeld && isSpaceHeld -> SpringLoadedMode.SCRUBBY_ZOOM
            isSpaceHeld -> SpringLoadedMode.PAN
            isRHeld -> SpringLoadedMode.ROTATE
            isAltHeld -> SpringLoadedMode.EYEDROPPER
            else -> SpringLoadedMode.NONE
        }

        val px = if (stylusIndex != -1) event.getX(stylusIndex) else event.x
        val py = if (stylusIndex != -1) event.getY(stylusIndex) else event.y

        // Dynamically activate or transition spring mode cleanly (handles combo release like Ctrl+Space -> Space)
        if (desiredSpringMode != activeSpringMode) {
            finishActiveSmudge()
            if (activeSpringMode == SpringLoadedMode.EYEDROPPER && desiredSpringMode != SpringLoadedMode.EYEDROPPER) {
                eyedropperInteractionState = EyedropperInteractionState.Inactive
                onEyedropperReticleChanged?.invoke(EyedropperReticleState(isVisible = false))
                onColorPicked?.invoke(lastSampledColor)
            }
            if (activeSpringMode == SpringLoadedMode.BRUSH_RESIZE && desiredSpringMode != SpringLoadedMode.BRUSH_RESIZE) {
                onBrushResizePreviewStateChanged?.invoke(false, brushSize)
            }
            if ((activeSpringMode == SpringLoadedMode.PAN || activeSpringMode == SpringLoadedMode.SCRUBBY_ZOOM || activeSpringMode == SpringLoadedMode.ROTATE) &&
                desiredSpringMode == SpringLoadedMode.NONE
            ) {
                renderer.requestTrimBudget()
                frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
                post { onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees) }
            }
            activeSpringMode = desiredSpringMode
            if (desiredSpringMode == SpringLoadedMode.NONE) {
                currentInputMode = CanvasInputMode.Idle
            } else {
                currentInputMode = CanvasInputMode.SpringLoaded(desiredSpringMode)
                springStartScreenX = px
                springStartScreenY = py
                springLastScreenX = px
                springLastScreenY = py
                springStartBrushSize = brushSize
                val cx = renderer.viewport.screenWidth * 0.5f
                val cy = renderer.viewport.screenHeight * 0.5f
                springLastAngle = Math.toDegrees(kotlin.math.atan2((py - cy).toDouble(), (px - cx).toDouble())).toFloat()
                if (desiredSpringMode == SpringLoadedMode.BRUSH_RESIZE) {
                    onBrushResizePreviewStateChanged?.invoke(true, brushSize)
                }
            }
        }

        if (activeSpringMode != SpringLoadedMode.NONE || desiredSpringMode != SpringLoadedMode.NONE) {
            parent?.requestDisallowInterceptTouchEvent(true)
            val currentMode = if (activeSpringMode != SpringLoadedMode.NONE) activeSpringMode else desiredSpringMode
            if (currentInputMode !is CanvasInputMode.SpringLoaded) {
                currentInputMode = CanvasInputMode.SpringLoaded(currentMode)
            }

            val isGestureEnding = (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) ||
                    (action == MotionEvent.ACTION_POINTER_UP && (stylusIndex != -1 && event.actionIndex == stylusIndex))

            when (currentMode) {
                SpringLoadedMode.PAN -> {
                    val isPointerSwap = action == MotionEvent.ACTION_POINTER_UP && stylusIndex == -1
                    when {
                        action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN -> {
                            springLastScreenX = px
                            springLastScreenY = py
                        }
                        isPointerSwap -> {
                            val lifted = event.actionIndex
                            val remain = if (lifted == 0 && pointerCount > 1) 1 else 0
                            springLastScreenX = event.getX(remain)
                            springLastScreenY = event.getY(remain)
                        }
                        action == MotionEvent.ACTION_MOVE -> {
                            renderer.viewport.applyGesture(springLastScreenX, springLastScreenY, px, py, 1.0f, 0f)
                            frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
                            val now = android.os.SystemClock.uptimeMillis()
                            if (now - lastViewportPostTime > 16L) {
                                lastViewportPostTime = now
                                post { onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees) }
                            }
                            springLastScreenX = px
                            springLastScreenY = py
                        }
                        isGestureEnding -> {
                            renderer.requestTrimBudget()
                            frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
                            post { onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees) }
                            activeSpringMode = SpringLoadedMode.NONE
                            currentInputMode = CanvasInputMode.Idle
                        }
                    }
                }
                SpringLoadedMode.SCRUBBY_ZOOM -> {
                    when {
                        action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN -> {
                            springStartScreenX = px
                            springStartScreenY = py
                            springLastScreenX = px
                            springLastScreenY = py
                        }
                        action == MotionEvent.ACTION_MOVE -> {
                            val dx = px - springLastScreenX
                            val dy = py - springLastScreenY
                            val delta = (dx - dy) * 0.008f
                            val zoomFactor = (1.0f + delta).coerceIn(0.5f, 2.0f)
                            renderer.viewport.applyGesture(springStartScreenX, springStartScreenY, springStartScreenX, springStartScreenY, zoomFactor, 0f)
                            frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
                            val now = android.os.SystemClock.uptimeMillis()
                            if (now - lastViewportPostTime > 32L) {
                                lastViewportPostTime = now
                                post { onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees) }
                            }
                            springLastScreenX = px
                            springLastScreenY = py
                        }
                        isGestureEnding -> {
                            renderer.requestTrimBudget()
                            frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
                            post { onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees) }
                            activeSpringMode = SpringLoadedMode.NONE
                            currentInputMode = CanvasInputMode.Idle
                        }
                    }
                }
                SpringLoadedMode.ROTATE -> {
                    val cx = renderer.viewport.screenWidth * 0.5f
                    val cy = renderer.viewport.screenHeight * 0.5f
                    when {
                        action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN -> {
                            springLastAngle = Math.toDegrees(kotlin.math.atan2((py - cy).toDouble(), (px - cx).toDouble())).toFloat()
                        }
                        action == MotionEvent.ACTION_MOVE -> {
                            val curAngle = Math.toDegrees(kotlin.math.atan2((py - cy).toDouble(), (px - cx).toDouble())).toFloat()
                            var deltaAngle = curAngle - springLastAngle
                            while (deltaAngle > 180f) deltaAngle -= 360f
                            while (deltaAngle < -180f) deltaAngle += 360f
                            renderer.viewport.applyGesture(cx, cy, cx, cy, 1.0f, deltaAngle)
                            frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
                            val now = android.os.SystemClock.uptimeMillis()
                            if (now - lastViewportPostTime > 32L) {
                                lastViewportPostTime = now
                                post { onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees) }
                            }
                            springLastAngle = curAngle
                        }
                        isGestureEnding -> {
                            renderer.requestTrimBudget()
                            frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
                            post { onViewportChanged?.invoke(renderer.viewport.zoom, renderer.viewport.rotationDegrees) }
                            activeSpringMode = SpringLoadedMode.NONE
                            currentInputMode = CanvasInputMode.Idle
                        }
                    }
                }
                SpringLoadedMode.BRUSH_RESIZE -> {
                    when {
                        action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN -> {
                            springStartScreenX = px
                            springStartBrushSize = brushSize
                            onBrushResizePreviewStateChanged?.invoke(true, brushSize)
                        }
                        action == MotionEvent.ACTION_MOVE -> {
                            val dx = px - springStartScreenX
                            val factor = (0.15f + 0.003f * springStartBrushSize).coerceIn(0.15f, 3.0f)
                            val newSize = (springStartBrushSize + dx * factor).coerceIn(1.0f, 1000f)
                            brushSize = newSize
                            onBrushSizeChangedInteractively?.invoke(newSize)
                            onBrushResizePreviewStateChanged?.invoke(true, newSize)
                        }
                        isGestureEnding -> {
                            onBrushSizeChangedInteractively?.invoke(brushSize)
                            onBrushResizePreviewStateChanged?.invoke(false, brushSize)
                            activeSpringMode = SpringLoadedMode.NONE
                            currentInputMode = CanvasInputMode.Idle
                        }
                    }
                }
                SpringLoadedMode.EYEDROPPER -> {
                    val worldPos = renderer.viewport.screenToWorld(px, py)
                    lastEyedropperScreenX = px
                    lastEyedropperScreenY = py
                    when {
                        action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_MOVE -> {
                            eyedropperInteractionState = EyedropperInteractionState.Touching(px, py, lastSampledColor)
                            renderer.requestColorPick(worldPos.x, worldPos.y)
                            requestRedraw()
                            onEyedropperReticleChanged?.invoke(
                                EyedropperReticleState(
                                    screenX = px,
                                    screenY = py,
                                    color = lastSampledColor,
                                    isVisible = true,
                                    isTouching = true
                                )
                            )
                        }
                        isGestureEnding -> {
                            eyedropperInteractionState = EyedropperInteractionState.Inactive
                            onEyedropperReticleChanged?.invoke(
                                EyedropperReticleState(isVisible = false)
                            )
                            onColorPicked?.invoke(lastSampledColor)
                            activeSpringMode = SpringLoadedMode.NONE
                            currentInputMode = CanvasInputMode.Idle
                        }
                    }
                }
                SpringLoadedMode.NONE -> {}
            }
            return true
        }

        // 3. Pure touch / fingers: Never draw! Route exclusively to gesture detector
        if (stylusIndex == -1) {
            val nowMs = android.os.SystemClock.uptimeMillis()
            // Grace window after stylus lift prevents resting palm from panning immediately
            if (nowMs - lastStylusLiftTimeMs < 160L) {
                return true
            }
            finishActiveSmudge()
            currentInputMode = CanvasInputMode.MultiTouchGesturing
            val handled = gestureDetector.onTouchEvent(event)
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                currentInputMode = CanvasInputMode.Idle
            }
            return handled
        }

        // 4. Hardware Stylus: Pure drawing (normalize ACTION_POINTER_DOWN/UP when palm rests first)
        gestureDetector.cancelActiveGesture()
        parent?.requestDisallowInterceptTouchEvent(true)

        val isFlagCanceled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            (event.flags and MotionEvent.FLAG_CANCELED) != 0
        val effectiveStylusAction = when {
            action == MotionEvent.ACTION_POINTER_DOWN && event.actionIndex == stylusIndex -> MotionEvent.ACTION_DOWN
            action == MotionEvent.ACTION_POINTER_UP && event.actionIndex == stylusIndex ->
                if (isFlagCanceled) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP
            action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP -> MotionEvent.ACTION_MOVE
            else -> action
        }
        if (effectiveStylusAction == MotionEvent.ACTION_UP || effectiveStylusAction == MotionEvent.ACTION_CANCEL) {
            lastStylusLiftTimeMs = android.os.SystemClock.uptimeMillis()
        }

        val sx = event.getX(stylusIndex)
        val sy = event.getY(stylusIndex)
        val rawPressure = event.getPressure(stylusIndex)
        val pressure = if (rawPressure <= 0.001f) 0.05f else rawPressure.coerceIn(0.01f, 1.0f)
        val worldPos = renderer.viewport.screenToWorld(sx, sy)

        // 4a. Active Liquify Mode: stylus drags deform the mesh
        if (selectionManager.state.value is SelectionState.ActiveLiquify) {
            currentInputMode = CanvasInputMode.StylusLiquifyDeforming(liquifyManager.currentMode)
            when (effectiveStylusAction) {
                MotionEvent.ACTION_DOWN -> {
                    liquifyManager.onStylusDown(worldPos)
                }
                MotionEvent.ACTION_MOVE -> {
                    val historySize = event.historySize
                    for (h in 0 until historySize) {
                        val hx = event.getHistoricalX(stylusIndex, h)
                        val hy = event.getHistoricalY(stylusIndex, h)
                        val hpRaw = event.getHistoricalPressure(stylusIndex, h)
                        val hp = if (hpRaw <= 0.001f) pressure else hpRaw.coerceIn(0.01f, 1.0f)
                        val hw = renderer.viewport.screenToWorld(hx, hy)
                        liquifyManager.onStylusMove(hw, hp, this)
                    }
                    liquifyManager.onStylusMove(worldPos, pressure, this)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    liquifyManager.onStylusUp()
                    currentInputMode = CanvasInputMode.Idle
                }
            }
            return true
        }

        // 4b. Active Free Transform / Image Placement blocks stylus strokes outside gizmo
        if (selectionManager.state.value is SelectionState.ActiveTransform) {
            return false
        }

        // 4c. Lasso Selection Mode (Stylus only!)
        if (brushType == app.goodboy13.milton.core.brush.BrushType.LASSO) {
            when (effectiveStylusAction) {
                MotionEvent.ACTION_DOWN -> {
                    currentInputMode = CanvasInputMode.StylusLasso(forLiquify = false)
                    selectionManager.startLasso(worldPos)
                }
                MotionEvent.ACTION_MOVE -> {
                    selectionManager.addLassoPoint(worldPos)
                }
                MotionEvent.ACTION_UP -> {
                    val activeId = layerManager.activeLayerId
                    val targets = if (selectedTransformLayerIds.isNotEmpty()) {
                        selectedTransformLayerIds
                            .filter { id -> layerManager.layers.any { it.id == id && it.isVisible } }
                            .toSet()
                            .ifEmpty { setOf(activeId) }
                    } else {
                        setOf(activeId)
                    }
                    selectionManager.finishLasso(this, targets, forLiquify = false)
                    currentInputMode = CanvasInputMode.Idle
                }
                MotionEvent.ACTION_CANCEL -> {
                    selectionManager.cancelLasso()
                    currentInputMode = CanvasInputMode.Idle
                }
            }
            return true
        }

        // 4d. Liquify Tool initial lasso definition (strictly on lasso-selected region!)
        if (brushType == app.goodboy13.milton.core.brush.BrushType.LIQUIFY) {
            when (effectiveStylusAction) {
                MotionEvent.ACTION_DOWN -> {
                    currentInputMode = CanvasInputMode.StylusLasso(forLiquify = true)
                    selectionManager.startLasso(worldPos)
                }
                MotionEvent.ACTION_MOVE -> {
                    selectionManager.addLassoPoint(worldPos)
                }
                MotionEvent.ACTION_UP -> {
                    val activeId = layerManager.activeLayerId
                    val targets = if (selectedTransformLayerIds.isNotEmpty()) {
                        selectedTransformLayerIds
                            .filter { id -> layerManager.layers.any { it.id == id && it.isVisible } }
                            .toSet()
                            .ifEmpty { setOf(activeId) }
                    } else {
                        setOf(activeId)
                    }
                    selectionManager.finishLasso(this, targets, forLiquify = true)
                    currentInputMode = CanvasInputMode.Idle
                }
                MotionEvent.ACTION_CANCEL -> {
                    selectionManager.cancelLasso()
                    currentInputMode = CanvasInputMode.Idle
                }
            }
            return true
        }

        val stylusTool = event.getToolType(stylusIndex)
        val buttonState = event.buttonState
        val isHardwareEraser = (stylusTool == MotionEvent.TOOL_TYPE_ERASER) ||
                ((buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0) ||
                ((buttonState and MotionEvent.BUTTON_STYLUS_SECONDARY) != 0)

        if (brushType == BrushType.SMUDGE && currentInputMode !is CanvasInputMode.StylusDrawing &&
            !(effectiveStylusAction == MotionEvent.ACTION_DOWN && isHardwareEraser)
        ) {
            when (effectiveStylusAction) {
                MotionEvent.ACTION_DOWN -> {
                    currentInputMode = CanvasInputMode.Smudging
                    renderer.engine.enqueueCommand(GlRenderCommand.BeginSmudge(
                        layerManager.activeLayer, worldPos.x, worldPos.y, pressure,
                        brushSize, brushOpacity, symmetryState
                    ))
                }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    if (currentInputMode != CanvasInputMode.Smudging) return true
                    for (i in 0 until event.historySize) {
                        val pos = renderer.viewport.screenToWorld(
                            event.getHistoricalX(stylusIndex, i), event.getHistoricalY(stylusIndex, i)
                        )
                        val hpRaw = event.getHistoricalPressure(stylusIndex, i)
                        val hp = if (hpRaw <= 0.001f) pressure else hpRaw.coerceIn(0.01f, 1.0f)
                        renderer.engine.enqueueCommand(GlRenderCommand.MoveSmudge(
                            pos.x, pos.y, hp
                        ))
                    }
                    renderer.engine.enqueueCommand(GlRenderCommand.MoveSmudge(worldPos.x, worldPos.y, pressure))
                    if (effectiveStylusAction == MotionEvent.ACTION_UP) finishActiveSmudge() else requestRedraw()
                }
                MotionEvent.ACTION_CANCEL -> finishActiveSmudge(cancelled = true)
            }
            return true
        }

        val rawTilt = event.getAxisValue(MotionEvent.AXIS_TILT, stylusIndex)
        val tilt = if (rawTilt > 0.05f) (rawTilt / 1.5707963f).coerceIn(0f, 1f) else 0f
        val orientation = event.getAxisValue(MotionEvent.AXIS_ORIENTATION, stylusIndex)

        when (effectiveStylusAction) {
            MotionEvent.ACTION_DOWN -> {
                brushEngine.properties.isEraser = isEraserMode || isHardwareEraser
                val isEraser = brushEngine.properties.isEraser
                if (isEraser && layerManager.activeLayer.isAlphaLocked) {
                    eraserBlockedByAlphaLock = true
                    currentInputMode = CanvasInputMode.Idle
                    brushEngine.properties.isEraser = isEraserMode
                    post { onAlphaLockBlockedEraser?.invoke() }
                    return true
                }
                eraserBlockedByAlphaLock = false
                currentInputMode = CanvasInputMode.StylusDrawing(isEraser)
                lastStylusScreenX = sx
                lastStylusScreenY = sy
                lastStylusAlignment = 0f
                val downTilt = if (brushEngine.properties.brushType == BrushType.PENCIL) {
                    0f
                } else {
                    tilt
                }
                Log.i(TAG, "Stylus DOWN at screen=($sx, $sy), world=(${worldPos.x}, ${worldPos.y}), pressure=$pressure, tilt=$downTilt, isEraser=$isEraser")
                brushEngine.viewportZoom = renderer.viewport.zoom
                activeLiveStrokeId++
                val startHead = strokeRingBuffer.headIndex
                val props = brushEngine.properties
                tipOrientation.begin(
                    props.tip, props.tipRotation,
                    props.tipRotation.followStylus && event.device?.getMotionRange(MotionEvent.AXIS_ORIENTATION) != null
                )
                brushEngine.startStroke(
                    worldPos.x, worldPos.y, pressure, event.eventTime, downTilt, strokeRingBuffer,
                    tipDegrees = tipAngle(rawTilt, orientation)
                )
                dispatchFrontBufferUpdate(startHead, isEraser, pressure)
            }

            MotionEvent.ACTION_MOVE -> {
                if (eraserBlockedByAlphaLock) return true
                val isEraser = brushEngine.properties.isEraser
                val isPencil = (brushEngine.properties.brushType == BrushType.PENCIL)
                val startHead = strokeRingBuffer.headIndex

                // Unpack sub-frame historical points for maximum curve smoothness without heap churn
                val historySize = event.historySize
                for (h in 0 until historySize) {
                    val hx = event.getHistoricalX(stylusIndex, h)
                    val hy = event.getHistoricalY(stylusIndex, h)
                    val hpRaw = event.getHistoricalPressure(stylusIndex, h)
                    val hp = if (hpRaw <= 0.001f) pressure else hpRaw.coerceIn(0.01f, 1.0f)
                    val ht = event.getHistoricalEventTime(h)
                    renderer.viewport.screenToWorld(hx, hy, touchCoords)
                    val htiltRaw = event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, stylusIndex, h)
                    val htilt = if (htiltRaw > 0.05f) (htiltRaw / 1.5707963f).coerceIn(0f, 1f) else tilt
                    val horientation = event.getHistoricalAxisValue(MotionEvent.AXIS_ORIENTATION, stylusIndex, h)

                    val hdx = hx - lastStylusScreenX
                    val hdy = hy - lastStylusScreenY
                    lastStylusAlignment = PencilDynamics.computeAlignment(hdx, hdy, htiltRaw, horientation, lastStylusAlignment)
                    if (kotlin.math.hypot(hdx, hdy) > 0.2f) {
                        lastStylusScreenX = hx
                        lastStylusScreenY = hy
                    }

                    val effectiveHtilt = if (isPencil) {
                        PencilDynamics.computeEffectiveTilt(htilt, lastStylusAlignment)
                    } else {
                        htilt
                    }
                    brushEngine.addPoint(
                        touchCoords[0], touchCoords[1], hp, ht, effectiveHtilt, strokeRingBuffer,
                        tipDegrees = tipAngle(htiltRaw, horientation)
                    )
                }

                // Add current point
                val cdx = sx - lastStylusScreenX
                val cdy = sy - lastStylusScreenY
                lastStylusAlignment = PencilDynamics.computeAlignment(cdx, cdy, rawTilt, orientation, lastStylusAlignment)
                if (kotlin.math.hypot(cdx, cdy) > 0.2f) {
                    lastStylusScreenX = sx
                    lastStylusScreenY = sy
                }
                val effectiveTilt = if (isPencil) {
                    PencilDynamics.computeEffectiveTilt(tilt, lastStylusAlignment)
                } else {
                    tilt
                }
                brushEngine.addPoint(
                    worldPos.x, worldPos.y, pressure, event.eventTime, effectiveTilt, strokeRingBuffer,
                    tipDegrees = tipAngle(rawTilt, orientation)
                )

                dispatchFrontBufferUpdate(startHead, isEraser, pressure)
            }

            MotionEvent.ACTION_UP -> {
                if (eraserBlockedByAlphaLock) {
                    eraserBlockedByAlphaLock = false
                    currentInputMode = CanvasInputMode.Idle
                    brushEngine.properties.isEraser = isEraserMode
                    return true
                }
                Log.i(TAG, "Stylus UP at screen=($sx, $sy)")
                currentInputMode = CanvasInputMode.Idle
                lastStylusAlignment = 0f
                val isEraser = brushEngine.properties.isEraser
                val startHead = strokeRingBuffer.headIndex
                brushEngine.endStroke(strokeRingBuffer)
                val primaryCount = (strokeRingBuffer.headIndex - startHead).toInt()
                if (symmetryState.isActive && primaryCount > 0) {
                    SymmetryMath.appendMirroredDabs(strokeRingBuffer, startHead, primaryCount, symmetryState)
                }
                val addedCount = (strokeRingBuffer.headIndex - startHead).toInt()
                if (addedCount > 0) {
                    renderer.queueRingDabs(strokeRingBuffer, startHead, addedCount)
                }
                renderer.markStrokeFinished()
                frontBufferedRenderer?.commit()
                if (!isEraser) {
                    val strokeColor = brushEngine.properties.colorRgb
                    post { onStrokeCompleted?.invoke(strokeColor) }
                }
                brushEngine.properties.isEraser = isEraserMode
            }

            MotionEvent.ACTION_CANCEL -> {
                if (eraserBlockedByAlphaLock) {
                    eraserBlockedByAlphaLock = false
                    currentInputMode = CanvasInputMode.Idle
                    brushEngine.properties.isEraser = isEraserMode
                    return true
                }
                Log.i(TAG, "Stylus CANCEL")
                currentInputMode = CanvasInputMode.Idle
                lastStylusAlignment = 0f
                brushEngine.endStroke()
                renderer.clearPendingDabs()
                frontBufferedRenderer?.cancel()
                brushEngine.properties.isEraser = isEraserMode
            }
        }

        return true
    }
}
