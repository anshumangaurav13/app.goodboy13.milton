package app.goodboy13.milton

import app.goodboy13.milton.ui.CanvasViewModel
import app.goodboy13.milton.ui.SmudgeHoverState
import app.goodboy13.milton.ui.reticle.computeSmudgeHoverRadiusPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmudgeHoverRingTest {

    @Test
    fun radiusMatchesClampedSmudgeFootprintScaledByZoom() {
        assertEquals(28f, computeSmudgeHoverRadiusPx(brushSize = 112f, zoomLevel = 0.5f), 0.001f)
        assertEquals(112f, computeSmudgeHoverRadiusPx(brushSize = 112f, zoomLevel = 2f), 0.001f)
        assertEquals(1f, computeSmudgeHoverRadiusPx(brushSize = 0.1f, zoomLevel = 1f), 0.001f)
        assertEquals(500f, computeSmudgeHoverRadiusPx(brushSize = 5000f, zoomLevel = 1f), 0.001f)
        assertEquals(1000f, computeSmudgeHoverRadiusPx(brushSize = 5000f, zoomLevel = 2f), 0.001f)
    }

    @Test
    fun radiusRespectsMinimumFloorAndRejectsInvalidInputs() {
        assertEquals(4.5f, computeSmudgeHoverRadiusPx(brushSize = 4f, zoomLevel = 0.5f, minRadiusPx = 4.5f), 0.001f)
        assertEquals(4.5f, computeSmudgeHoverRadiusPx(brushSize = Float.NaN, zoomLevel = 1f, minRadiusPx = 4.5f), 0.001f)
        assertEquals(4.5f, computeSmudgeHoverRadiusPx(brushSize = 80f, zoomLevel = 0f, minRadiusPx = 4.5f), 0.001f)
        assertEquals(4.5f, computeSmudgeHoverRadiusPx(brushSize = 80f, zoomLevel = -1f, minRadiusPx = 4.5f), 0.001f)
        assertEquals(4.5f, computeSmudgeHoverRadiusPx(brushSize = Float.POSITIVE_INFINITY, zoomLevel = 1f, minRadiusPx = 4.5f), 0.001f)
    }

    @Test
    fun viewModelStoresAndClearsSmudgeHoverState() {
        val vm = CanvasViewModel()
        assertFalse(vm.uiState.value.tool.smudgeHoverState.isVisible)

        vm.onSmudgeHoverChanged(SmudgeHoverState(screenX = 240f, screenY = 180f, isVisible = true))
        val visible = vm.uiState.value.tool.smudgeHoverState
        assertTrue(visible.isVisible)
        assertEquals(240f, visible.screenX, 0.001f)
        assertEquals(180f, visible.screenY, 0.001f)

        vm.onSmudgeHoverChanged(SmudgeHoverState(isVisible = false))
        assertFalse(vm.uiState.value.tool.smudgeHoverState.isVisible)
    }
}
