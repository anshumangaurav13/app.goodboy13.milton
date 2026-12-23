package app.goodboy13.milton

import app.goodboy13.milton.core.gl.GlSceneRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AntialiasParityTest {

    @Test
    fun liveAaScaleMatchesTileWorldScaleAcrossZoomLevels() {
        // Zoomed out: screen pixel footprint exceeds world pixel, so scale stays at 1.0 screen px
        // to match RGSS-filtered world tiles.
        assertEquals(1.0f, GlSceneRenderer.computeLiveAaScale(0.25f), 1e-5f)
        assertEquals(1.0f, GlSceneRenderer.computeLiveAaScale(0.5f), 1e-5f)
        assertEquals(1.0f, GlSceneRenderer.computeLiveAaScale(1.0f), 1e-5f)

        // Zoomed in: world pixel exceeds screen pixel, so scale grows with zoom to match the
        // magnified world-space tile edge width without softening on pen lift.
        assertEquals(2.0f, GlSceneRenderer.computeLiveAaScale(2.0f), 1e-5f)
        assertEquals(4.5f, GlSceneRenderer.computeLiveAaScale(4.5f), 1e-5f)
    }

    @Test
    fun liveQuadPadCoversScreenSpaceAaRampAndClampsExtremes() {
        // At 1:1 and zoomed in, default 2.0 world px pad suffices.
        assertEquals(2.0f, GlSceneRenderer.computeLiveQuadPadWorld(1.25f), 1e-5f)
        assertEquals(2.0f, GlSceneRenderer.computeLiveQuadPadWorld(4.0f), 1e-5f)

        // At 0.5x default zoom, 2.5 screen px corresponds to 5.0 world px.
        assertEquals(5.0f, GlSceneRenderer.computeLiveQuadPadWorld(0.5f), 1e-5f)

        // Extreme zoom-out clamps safely without blowing up vertex quad area.
        val tinyZoomPad = GlSceneRenderer.computeLiveQuadPadWorld(0.01f)
        assertTrue(tinyZoomPad <= 32.0f)
        assertEquals(32.0f, tinyZoomPad, 1e-5f)
    }
}
