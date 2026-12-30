package app.goodboy13.milton.core.brush

import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.core.memory.NativeDabRingBuffer
import app.goodboy13.milton.core.model.BezierControlPoints
import app.goodboy13.milton.core.native.MiltonNative

/**
 * Formal states for a continuous stylus stroke generation session.
 */
sealed interface StrokeLifecycleState {
    object Idle : StrokeLifecycleState
    data class InProgress(val startTimeMs: Long) : StrokeLifecycleState
}

/**
 * Converts continuous stylus stroke coordinates into discrete equidistant raster dabs.
 * Supports rate-invariant, time-decay lazy brush stabilization.
 * Fully backed by native Rust (`milton_core::brush::BrushEngine`) writing directly
 * into off-heap [NativeDabRingBuffer] for zero-allocation performance.
 * Lifecycle is governed by an explicit [StrokeLifecycleState] state machine.
 */
class BrushEngine(val properties: BrushProperties = BrushProperties()) {

    var nativeEnginePtr: Long = 0L
        private set

    var viewportZoom: Float = 1.0f
    var stabilizer: Float = BrushDefaults.DEFAULT_STABILIZER
        set(value) {
            field = value.coerceIn(0f, 1f)
        }

    var strokeState: StrokeLifecycleState = StrokeLifecycleState.Idle
        private set

    val isStrokeActive: Boolean get() = strokeState is StrokeLifecycleState.InProgress
    private val localCompatRing = NativeDabRingBuffer(capacity = 8192)

    // Pre-allocated curve transfer buffers to avoid 9 FloatArray allocations per stroke start
    private val bufSizeCurve = FloatArray(6)
    private val bufSizeVelCurve = FloatArray(6)
    private val bufOpacityCurve = FloatArray(6)
    private val bufOpacityVelCurve = FloatArray(6)
    private val bufHardnessCurve = FloatArray(6)
    private val bufHardnessVelCurve = FloatArray(6)
    private val bufFlowCurve = FloatArray(6)
    private val bufFlowVelCurve = FloatArray(6)
    private val bufTiltCurve = FloatArray(6)

    init {
        check(MiltonNative.isLoaded) { "MiltonNative core library must be loaded for BrushEngine" }
        nativeEnginePtr = MiltonNative.createBrushEngine(
            properties.size,
            properties.opacity,
            properties.colorRgb,
            properties.tip.spacing(properties.spacing),
            properties.hardness,
            properties.tilt,
            properties.flow,
            properties.minRadius,
            properties.isEraser,
            properties.dabMode,
            stabilizer,
            viewportZoom,
            properties.sizeBezierConfig.fillInto(bufSizeCurve),
            properties.sizeVelocityBezierConfig.fillInto(bufSizeVelCurve),
            properties.opacityBezierConfig.fillInto(bufOpacityCurve),
            properties.opacityVelocityBezierConfig.fillInto(bufOpacityVelCurve),
            properties.hardnessBezierConfig.fillInto(bufHardnessCurve),
            properties.hardnessVelocityBezierConfig.fillInto(bufHardnessVelCurve),
            properties.flowBezierConfig.fillInto(bufFlowCurve),
            properties.flowVelocityBezierConfig.fillInto(bufFlowVelCurve),
            properties.tiltBezierConfig.fillInto(bufTiltCurve),
            properties.pooling,
            properties.skip,
            properties.jitter
        )
        check(nativeEnginePtr != 0L) { "Failed to create native BrushEngine instance" }
    }

    private fun BezierControlPoints.fillInto(out: FloatArray): FloatArray {
        out[0] = cp1x
        out[1] = cp1y
        out[2] = cp2x
        out[3] = cp2y
        out[4] = minPercent
        out[5] = maxPercent
        return out
    }

    fun syncNativeProperties() {
        if (nativeEnginePtr != 0L) {
            MiltonNative.brushSetProperties(
                nativeEnginePtr,
                properties.size,
                properties.opacity,
                properties.colorRgb,
                properties.tip.spacing(properties.spacing),
                properties.hardness,
                properties.tilt,
                properties.flow,
                properties.minRadius,
                properties.isEraser,
                properties.dabMode,
                stabilizer,
                viewportZoom,
                properties.sizeBezierConfig.fillInto(bufSizeCurve),
                properties.sizeVelocityBezierConfig.fillInto(bufSizeVelCurve),
                properties.opacityBezierConfig.fillInto(bufOpacityCurve),
                properties.opacityVelocityBezierConfig.fillInto(bufOpacityVelCurve),
                properties.hardnessBezierConfig.fillInto(bufHardnessCurve),
                properties.hardnessVelocityBezierConfig.fillInto(bufHardnessVelCurve),
                properties.flowBezierConfig.fillInto(bufFlowCurve),
                properties.flowVelocityBezierConfig.fillInto(bufFlowVelCurve),
                properties.tiltBezierConfig.fillInto(bufTiltCurve),
                properties.pooling,
                properties.skip,
                properties.jitter
            )
        }
    }

    fun release() {
        if (nativeEnginePtr != 0L) {
            MiltonNative.destroyBrushEngine(nativeEnginePtr)
            nativeEnginePtr = 0L
        }
    }

    protected fun finalize() {
        release()
    }

    /**
     * Zero-allocation startStroke directly writing into off-heap [NativeDabRingBuffer].
     */
    fun startStroke(
        worldX: Float,
        worldY: Float,
        pressure: Float,
        eventTimeMillis: Long = -1L,
        tilt: Float = 0f,
        outRing: NativeDabRingBuffer,
        tipDegrees: Float = properties.tipRotation.degrees
    ) {
        if (nativeEnginePtr != 0L) {
            syncNativeProperties()
            val startMs = if (eventTimeMillis > 0L) eventTimeMillis else System.currentTimeMillis()
            strokeState = StrokeLifecycleState.InProgress(startMs)
            val placed = MiltonNative.brushStartStroke(
                nativeEnginePtr,
                worldX,
                worldY,
                pressure,
                eventTimeMillis,
                tilt,
                TipRotation.encode(tipDegrees),
                outRing.byteBuffer,
                outRing.headIndex,
                outRing.capacity
            )
            outRing.advanceHead(placed)
        }
    }

    /**
     * Zero-allocation addPoint directly writing into off-heap [NativeDabRingBuffer].
     */
    fun addPoint(
        worldX: Float,
        worldY: Float,
        pressure: Float,
        eventTimeMillis: Long = -1L,
        tilt: Float = 0f,
        outRing: NativeDabRingBuffer,
        tipDegrees: Float = properties.tipRotation.degrees
    ) {
        if (nativeEnginePtr != 0L) {
            val placed = MiltonNative.brushAddPoint(
                nativeEnginePtr,
                worldX,
                worldY,
                pressure,
                eventTimeMillis,
                tilt,
                TipRotation.encode(tipDegrees),
                outRing.byteBuffer,
                outRing.headIndex,
                outRing.capacity
            )
            outRing.advanceHead(placed)
        }
    }

    /**
     * Zero-allocation endStroke directly writing into off-heap [NativeDabRingBuffer].
     */
    fun endStroke(outRing: NativeDabRingBuffer) {
        if (nativeEnginePtr != 0L) {
            if (strokeState is StrokeLifecycleState.Idle) return
            strokeState = StrokeLifecycleState.Idle
            val placed = MiltonNative.brushEndStroke(
                nativeEnginePtr,
                outRing.byteBuffer,
                outRing.headIndex,
                outRing.capacity
            )
            outRing.advanceHead(placed)
        }
    }

    /**
     * Reads current StreamLine trailing point, raw stylus nib position, tangent, velocity,
     * and live tip properties into [outState] (length >= 12) for real-time stroke prediction.
     */
    fun getPredictionState(outState: FloatArray): Boolean {
        if (nativeEnginePtr == 0L || outState.size < 12) return false
        return MiltonNative.brushGetPredictionState(nativeEnginePtr, outState)
    }

    // ========================================================================
    // Legacy List-based API overloads for tests and compatibility
    // ========================================================================

    @Synchronized
    fun startStroke(
        worldX: Float,
        worldY: Float,
        pressure: Float,
        eventTimeMillis: Long = -1L,
        tilt: Float = 0f,
        outDabs: MutableList<BrushDab>
    ) {
        val startHead = localCompatRing.headIndex
        startStroke(worldX, worldY, pressure, eventTimeMillis, tilt, localCompatRing)
        val count = (localCompatRing.headIndex - startHead).toInt()
        localCompatRing.populateList(outDabs, startHead, count)
    }

    fun startStroke(
        worldX: Float,
        worldY: Float,
        pressure: Float,
        eventTimeMillis: Long = -1L,
        tilt: Float = 0f
    ): List<BrushDab> {
        val dabs = mutableListOf<BrushDab>()
        startStroke(worldX, worldY, pressure, eventTimeMillis, tilt, dabs)
        return dabs
    }

    @Synchronized
    fun addPoint(
        worldX: Float,
        worldY: Float,
        pressure: Float,
        eventTimeMillis: Long = -1L,
        tilt: Float = 0f,
        outDabs: MutableList<BrushDab>
    ) {
        val startHead = localCompatRing.headIndex
        addPoint(worldX, worldY, pressure, eventTimeMillis, tilt, localCompatRing)
        val count = (localCompatRing.headIndex - startHead).toInt()
        localCompatRing.populateList(outDabs, startHead, count)
    }

    fun addPoint(
        worldX: Float,
        worldY: Float,
        pressure: Float,
        eventTimeMillis: Long = -1L,
        tilt: Float = 0f
    ): List<BrushDab> {
        val dabs = mutableListOf<BrushDab>()
        addPoint(worldX, worldY, pressure, eventTimeMillis, tilt, dabs)
        return dabs
    }

    @Synchronized
    fun endStroke(outDabs: MutableList<BrushDab>) {
        val startHead = localCompatRing.headIndex
        endStroke(localCompatRing)
        val count = (localCompatRing.headIndex - startHead).toInt()
        localCompatRing.populateList(outDabs, startHead, count)
    }

    fun endStroke(): List<BrushDab> {
        val dabs = mutableListOf<BrushDab>()
        endStroke(dabs)
        return dabs
    }
}
