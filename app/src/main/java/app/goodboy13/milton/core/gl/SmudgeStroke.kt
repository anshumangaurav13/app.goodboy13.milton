package app.goodboy13.milton.core.gl

import app.goodboy13.milton.core.history.UndoManager
import app.goodboy13.milton.core.symmetry.SymmetryMode
import app.goodboy13.milton.core.tile.RasterTile

/** GL-thread transaction. Never look up a different layer as the pen moves. */
internal class SmudgeStroke(
    start: GlRenderCommand.BeginSmudge,
    private val renderer: SmudgeRenderer,
    private val history: UndoManager
) {
    val layer = start.layer
    private val alphaLock = layer.isAlphaLocked
    private val originals = LinkedHashMap<RasterTile, ByteArray?>()
    private val remember: (RasterTile) -> Unit = { tile ->
        if (!originals.containsKey(tile)) originals[tile] = history.beforeSmudge(tile)
    }
    private val symmetry = start.symmetry
    private fun mirrorX(x: Float) = if (symmetry.mode == SymmetryMode.VERTICAL) 2 * symmetry.axisWorld - x else x
    private fun mirrorY(y: Float) = if (symmetry.mode == SymmetryMode.HORIZONTAL) 2 * symmetry.axisWorld - y else y

    private val path = SmudgePath(start.x, start.y, start.pressure, start.size, start.strength) {
        renderer.draw(layer.tileMap, it, alphaLock, remember)
    }
    private val mirror = if (symmetry.isActive) {
        SmudgePath(mirrorX(start.x), mirrorY(start.y), start.pressure, start.size, start.strength) {
            renderer.draw(layer.tileMap, it, alphaLock, remember)
        }
    } else null

    fun move(point: GlRenderCommand.MoveSmudge) {
        path.move(point.x, point.y, point.pressure)
        mirror?.move(mirrorX(point.x), mirrorY(point.y), point.pressure)
    }

    fun flush() {
        path.flush()
        mirror?.flush()
    }

    fun finish(): Boolean {
        flush()
        if (originals.isEmpty()) return false
        for ((tile, bytes) in originals) {
            history.registerPreModifiedTile(layer.id, tile.coord, bytes)
        }
        history.commitMultiLayerStroke(listOf(layer.id to layer.tileMap), discardEmptyTargets = true)
        return true
    }

    fun cancel() {
        for ((tile, bytes) in originals) {
            if (bytes == null) tile.releaseGl() else tile.writePixels(bytes)
        }
    }
}
