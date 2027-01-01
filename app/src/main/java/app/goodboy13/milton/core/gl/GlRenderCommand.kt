package app.goodboy13.milton.core.gl

import app.goodboy13.milton.core.brush.BrushDab
import app.goodboy13.milton.core.layer.Layer
import app.goodboy13.milton.core.symmetry.SymmetryState
import app.goodboy13.milton.core.memory.NativeDabRingBuffer
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Sealed hierarchy of structured render commands dispatched across thread boundaries
 * from the UI thread / background workers to the OpenGL rendering engine.
 */
sealed interface GlRenderCommand {

    data class BeginSmudge(
        val layer: Layer,
        val x: Float, val y: Float, val pressure: Float,
        val size: Float, val strength: Float,
        val symmetry: SymmetryState
    ) : GlRenderCommand

    data class MoveSmudge(val x: Float, val y: Float, val pressure: Float) : GlRenderCommand
    data class EndSmudge(val cancelled: Boolean) : GlRenderCommand

    /**
     * Submit brush dabs to be stamped into tile FBOs.
     * [isStrokeFinished] indicates the stylus / touch contact lifted.
     */
    data class SubmitDabs(
        val dabs: List<BrushDab>,
        val isStrokeFinished: Boolean = false
    ) : GlRenderCommand

    /**
     * Zero-allocation submission of brush dabs via [NativeDabRingBuffer].
     */
    data class SubmitRingDabs(
        val ringBuffer: NativeDabRingBuffer,
        val startHead: Long,
        val count: Int,
        val isStrokeFinished: Boolean = false
    ) : GlRenderCommand {
        constructor(
            ringBuffer: NativeDabRingBuffer,
            startIndex: Int,
            count: Int,
            isStrokeFinished: Boolean = false
        ) : this(ringBuffer, startIndex.toLong(), count, isStrokeFinished)

        val startIndex: Int get() = startHead.toInt()
    }

    /**
     * Request an undo step on the active layer stack.
     */
    object Undo : GlRenderCommand

    /**
     * Request a redo step on the active layer stack.
     */
    object Redo : GlRenderCommand

    /**
     * Request color sampling at canvas world coordinates.
     */
    data class PickColor(
        val worldX: Float,
        val worldY: Float
    ) : GlRenderCommand

    /**
     * Request VRAM tile memory budget trimming against currently visible camera bounds.
     */
    object TrimBudget : GlRenderCommand

    /**
     * Delete a layer from the stack with full tile snapshotting for history.
     */
    data class DeleteLayer(
        val layerId: Long,
        val onDone: () -> Unit = {}
    ) : GlRenderCommand

    /**
     * Duplicates a layer and its populated tile contents independently.
     */
    data class DuplicateLayer(
        val layerId: Long,
        val onDone: () -> Unit = {}
    ) : GlRenderCommand

    /**
     * Composites a layer onto the layer directly beneath it and deletes the source layer.
     */
    data class MergeDown(
        val layerId: Long,
        val onDone: () -> Unit = {}
    ) : GlRenderCommand

    /**
     * Clear all tile contents on a layer with full tile snapshotting for history.
     */
    data class ClearLayer(
        val layerId: Long,
        val onDone: () -> Unit = {}
    ) : GlRenderCommand

    /**
     * Arbitrary task to be executed on the GL thread.
     */
    data class ExecuteTask(
        val action: () -> Unit
    ) : GlRenderCommand

    /**
     * Fence callback invoked at the end of a GL frame AFTER pending dabs and stroke commits run.
     */
    data class SyncFence(
        val onReached: () -> Unit
    ) : GlRenderCommand
}

/**
 * Thread-safe multi-producer single-consumer queue for [GlRenderCommand]s.
 */
class GlCommandQueue {
    private val queue = ConcurrentLinkedQueue<GlRenderCommand>()

    fun enqueue(command: GlRenderCommand) {
        queue.add(command)
    }

    fun poll(): GlRenderCommand? = queue.poll()

    fun isEmpty(): Boolean = queue.isEmpty()

    fun clear() {
        queue.clear()
    }
}
