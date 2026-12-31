package app.goodboy13.milton.core.gl

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import androidx.graphics.lowlatency.BufferInfo
import androidx.graphics.lowlatency.GLFrontBufferedRenderer
import androidx.graphics.opengl.egl.EGLManager
import app.goodboy13.milton.core.brush.BrushDab
import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.memory.NativeDabRingBuffer
import app.goodboy13.milton.core.history.UndoManager
import app.goodboy13.milton.core.layer.LayerManager
import app.goodboy13.milton.core.memory.DirectBufferPool
import app.goodboy13.milton.core.tile.TileMap
import app.goodboy13.milton.core.viewport.Viewport
import app.goodboy13.milton.ui.MiltonCanvasView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class StrokePrediction(
    val p1x: Float,
    val p1y: Float,
    val p2x: Float,
    val p2y: Float,
    val t1x: Float,
    val t1y: Float,
    val t2x: Float,
    val t2y: Float,
    val radius: Float,
    val alpha: Float,
    val hardness: Float,
    val flow: Float,
    val colorRgb: Int,
    val brushMode: Int,
    val pressure: Float
)

data class DabPacket(
    val dabs: List<BrushDab> = emptyList(),
    val ringBuffer: NativeDabRingBuffer? = null,
    val ringStartHead: Long = 0L,
    val ringCount: Int = 0,
    val strokeId: Long = 0L,
    val prediction: StrokePrediction? = null
) {
    constructor(
        dabs: List<BrushDab> = emptyList(),
        ringBuffer: NativeDabRingBuffer? = null,
        ringStartIndex: Int,
        ringCount: Int
    ) : this(dabs, ringBuffer, ringStartIndex.toLong(), ringCount, 0L, null)

    val ringStartIndex: Int get() = ringStartHead.toInt()
}

/**
 * High-level bridge and facade implementing [GLFrontBufferedRenderer.Callback].
 * Coordinates low-latency front buffering and multi-buffering by delegating
 * pure graphics pipeline operations to [GlSceneRenderer] and domain business
 * logic to [CanvasEngine].
 */
class MiltonCanvasRenderer(
    val viewport: Viewport = Viewport(),
    val layerManager: LayerManager = LayerManager()
) : GLFrontBufferedRenderer.Callback<DabPacket> {

    companion object {
        private const val TAG = "MiltonCanvasRenderer"
    }

    val sceneRenderer = GlSceneRenderer(layerManager.maxResidentTilesPerLayer)
    val engine = CanvasEngine(
        layerManager = layerManager,
        viewport = viewport,
        undoManager = UndoManager(),
        sceneRenderer = sceneRenderer
    )

    var onRequestRedraw: (() -> Unit)? = null

    init {
        engine.onRequestProgressiveRedraw = {
            onRequestRedraw?.invoke()
        }
    }

    val undoManager: UndoManager get() = engine.undoManager
    val undoRedoState get() = engine.undoRedoState
    val tileMap: TileMap get() = layerManager.activeLayer.tileMap

    val dabShader get() = sceneRenderer.dabShader
    val tileBlitShader get() = sceneRenderer.tileBlitShader
    val tileArrayBlitShader get() = sceneRenderer.tileArrayBlitShader
    val thumbnailRenderer get() = sceneRenderer.thumbnailRenderer
    val strokeCompositeShader get() = sceneRenderer.strokeCompositeShader

    // Clean neutral canvas background color (default: Pure White)
    var backgroundColorRgb: Int = PaletteDefaults.CANVAS_BACKGROUND_DEFAULT

    var onLayerThumbnailUpdated: ((layerId: Long, bitmap: Bitmap?) -> Unit)?
        get() = engine.onLayerThumbnailUpdated
        set(value) { engine.onLayerThumbnailUpdated = value }

    var onColorPicked: ((Int) -> Unit)?
        get() = engine.onColorPicked
        set(value) { engine.onColorPicked = value }

    var isThumbnailCaptureEnabled: Boolean
        get() = engine.isThumbnailCaptureEnabled
        set(value) { engine.isThumbnailCaptureEnabled = value }

    fun setLayersPanelVisible(canvasView: MiltonCanvasView, visible: Boolean) {
        engine.setLayersPanelVisible(visible)
        if (visible && layerManager.layers.any { it.isThumbnailDirty }) {
            canvasView.requestRedraw()
        }
    }

    fun requestDirtyThumbnailCapture(canvasView: MiltonCanvasView) {
        engine.requestDirtyThumbnailCapture()
        canvasView.requestRedraw()
    }

    fun runOnGlThread(block: () -> Unit) {
        engine.enqueueCommand(GlRenderCommand.ExecuteTask(block))
    }

    fun runAfterNextCommit(onReached: () -> Unit) {
        engine.enqueueCommand(GlRenderCommand.SyncFence(onReached))
    }

    fun queueDabs(dabs: List<BrushDab>) {
        engine.enqueueCommand(GlRenderCommand.SubmitDabs(dabs, false))
    }

    fun queueRingDabs(ringBuffer: NativeDabRingBuffer, startHead: Long, count: Int) {
        engine.enqueueCommand(GlRenderCommand.SubmitRingDabs(ringBuffer, startHead, count, false))
    }

    fun queueRingDabs(ringBuffer: NativeDabRingBuffer, startIndex: Int, count: Int) {
        queueRingDabs(ringBuffer, startIndex.toLong(), count)
    }

    fun clearPendingDabs() {
        engine.commandQueue.clear()
    }

    fun markStrokeFinished() {
        engine.markStrokeFinished()
    }

    fun requestUndo() {
        engine.enqueueCommand(GlRenderCommand.Undo)
    }

    fun requestRedo() {
        engine.enqueueCommand(GlRenderCommand.Redo)
    }

    fun requestColorPick(worldX: Float, worldY: Float) {
        engine.enqueueCommand(GlRenderCommand.PickColor(worldX, worldY))
    }

    fun requestTrimBudget() {
        engine.requestTrimBudget()
    }

    var onTimelapseFrameReady: ((app.goodboy13.milton.core.timelapse.CapturedFramePixels) -> Unit)?
        get() = engine.onTimelapseFrameReady
        set(value) { engine.onTimelapseFrameReady = value }

    var onTimelapsePboPending: (() -> Unit)?
        get() = engine.onTimelapsePboPending
        set(value) { engine.onTimelapsePboPending = value }

    var activeTimelapseCaptureRect: app.goodboy13.milton.core.timelapse.CaptureRectPx?
        get() = engine.activeTimelapseCaptureRect
        set(value) { engine.activeTimelapseCaptureRect = value }

    fun requestTimelapseCapture(
        canvasView: MiltonCanvasView,
        rect: app.goodboy13.milton.core.timelapse.CaptureRectPx,
        triggerRedraw: Boolean = true
    ) {
        engine.requestTimelapseCapture(rect)
        if (triggerRedraw) {
            canvasView.requestRedraw()
        }
    }

    fun requestTimelapsePboDrain(canvasView: MiltonCanvasView) {
        engine.requestTimelapsePboDrain()
        canvasView.requestRedraw()
    }

    fun cancelPendingTimelapseCapture() {
        engine.cancelPendingTimelapseCapture()
    }

    fun flushTimelapseCaptureSync(canvasView: MiltonCanvasView, timeoutMs: Long = 1500L) {
        if (!sceneRenderer.timelapseCapture.hasPendingPbo && onTimelapseFrameReady == null) return
        val latch = CountDownLatch(1)
        runOnGlThread {
            try {
                engine.flushPendingTimelapsePbo()
            } finally {
                latch.countDown()
            }
        }
        canvasView.requestRedraw()
        try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    fun setGrainParams(type: Int, scale: Float, depth: Float, rotationDeg: Float = 0.0f) {
        engine.setGrainParams(type, scale, depth, rotationDeg)
    }

    fun setPhysicalParams(particleNoise: Float, minDensity: Float, maxDensity: Float) {
        engine.setPhysicalParams(particleNoise, minDensity, maxDensity)
    }

    fun setWetness(wetness: Float) {
        engine.setWetness(wetness)
    }

    fun setMultiply(multiply: Float) {
        engine.setMultiply(multiply)
    }

    fun setPaperBite(paperBite: Float) {
        engine.setPaperBite(paperBite)
    }

    fun setColorMix(colorMix: Float) {
        engine.setColorMix(colorMix)
    }

    fun setImpasto(impasto: Float) {
        engine.setImpasto(impasto)
    }

    fun deleteLayer(canvasView: MiltonCanvasView, layerId: Long) {
        if (!layerManager.canDeleteLayer()) return
        engine.enqueueCommand(
            GlRenderCommand.DeleteLayer(layerId) {
                canvasView.post { canvasView.requestRedraw() }
            }
        )
        canvasView.requestRedraw()
    }

    fun duplicateLayer(canvasView: MiltonCanvasView, layerId: Long) {
        if (!layerManager.canAddLayer()) return
        engine.enqueueCommand(
            GlRenderCommand.DuplicateLayer(layerId) {
                canvasView.post { canvasView.requestRedraw() }
            }
        )
        canvasView.requestRedraw()
    }

    fun mergeDownLayer(canvasView: MiltonCanvasView, layerId: Long) {
        val idx = layerManager.layers.indexOfFirst { it.id == layerId }
        if (idx <= 0) return
        engine.enqueueCommand(
            GlRenderCommand.MergeDown(layerId) {
                canvasView.post { canvasView.requestRedraw() }
            }
        )
        canvasView.requestRedraw()
    }

    fun clearLayer(canvasView: MiltonCanvasView, layerId: Long) {
        engine.enqueueCommand(
            GlRenderCommand.ClearLayer(layerId) {
                canvasView.post { canvasView.requestRedraw() }
            }
        )
        canvasView.requestRedraw()
    }

    fun pickColorAt(worldX: Float, worldY: Float): Int {
        return sceneRenderer.pickColorAt(layerManager.layers, worldX, worldY, backgroundColorRgb)
    }

    override fun onDrawFrontBufferedLayer(
        eglManager: EGLManager,
        width: Int,
        height: Int,
        bufferInfo: BufferInfo,
        transform: FloatArray,
        param: DabPacket
    ) {
        val t0 = System.nanoTime()
        if (param.ringBuffer != null && (param.ringCount > 0 || param.prediction != null || sceneRenderer.hasPendingPredictionClear())) {
            engine.renderFrontBuffer(
                ringBuffer = param.ringBuffer,
                startHead = param.ringStartHead,
                count = param.ringCount,
                bufferInfo = bufferInfo,
                transform = transform,
                backgroundColorRgb = backgroundColorRgb,
                strokeId = param.strokeId,
                prediction = param.prediction
            )
        } else {
            engine.renderFrontBuffer(param.dabs, bufferInfo, transform)
        }
    }

    override fun onDrawMultiBufferedLayer(
        eglManager: EGLManager,
        width: Int,
        height: Int,
        bufferInfo: BufferInfo,
        transform: FloatArray,
        params: Collection<DabPacket>
    ) {
        val t0 = System.nanoTime()
        engine.processFrame(bufferInfo, transform, backgroundColorRgb)
        val t1 = System.nanoTime()


    }

    /**
     * GPU-accelerated export of the visible canvas area at canvas resolution.
     * Guaranteed zero seams, identical color mixing, and orientation as on-screen.
     */
    fun renderVisibleAreaGl(
        canvasView: MiltonCanvasView,
        maxDimension: Int = 4096,
        timeoutMs: Long = 10000
    ): Bitmap? {
        val screenW = viewport.screenWidth.toFloat()
        val screenH = viewport.screenHeight.toFloat()
        if (screenW <= 1f || screenH <= 1f) return null

        val rawWidth = (screenW / viewport.zoom).roundToInt().coerceAtLeast(64)
        val rawHeight = (screenH / viewport.zoom).roundToInt().coerceAtLeast(64)

        val scale = if (rawWidth > maxDimension || rawHeight > maxDimension) {
            val maxRaw = maxOf(rawWidth, rawHeight).toFloat()
            maxDimension / maxRaw
        } else {
            1.0f
        }

        val exportWidth = (rawWidth * scale).roundToInt().coerceIn(64, maxDimension)
        val exportHeight = (rawHeight * scale).roundToInt().coerceIn(64, maxDimension)

        val latch = CountDownLatch(1)
        var resultBitmap: Bitmap? = null

        runOnGlThread {
            try {
                resultBitmap = sceneRenderer.renderOffscreen(
                    layers = layerManager.layers,
                    viewport = viewport,
                    backgroundColorRgb = backgroundColorRgb,
                    exportWidth = exportWidth,
                    exportHeight = exportHeight,
                    groups = layerManager.groupsMap
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed GL offscreen export", e)
            } finally {
                latch.countDown()
            }
        }
        canvasView.requestRedraw()

        val ok = latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        if (!ok) {
            Log.w(TAG, "GL offscreen export timed out after ${timeoutMs}ms, falling back to CPU")
        }
        return resultBitmap
    }

    fun cleanup() {
        sceneRenderer.releaseGl()
        layerManager.releaseAll()
        GlTexturePool.clear()
        DirectBufferPool.clear()
    }
}
