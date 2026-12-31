package app.goodboy13.milton

import app.goodboy13.milton.core.model.WorldRect
import app.goodboy13.milton.core.storage.DocumentMetadata
import app.goodboy13.milton.core.viewport.CanvasBookmark
import app.goodboy13.milton.core.viewport.NavigatorProjection
import app.goodboy13.milton.core.viewport.Viewport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CanvasBookmarksTest {
    @Test fun bookmarkJsonRoundTripAndLegacyDefault() {
        val meta = DocumentMetadata(title = "Landscape")
        meta.bookmarks.add(CanvasBookmark("bm_1", "Hero Face", -1250.5f, 840.25f, 2.5f, -30f, true))
        meta.bookmarks.add(CanvasBookmark("bm_2", "Wide Shot", 300f, -400f, 0.25f, 15f, false))

        val restored = DocumentMetadata.fromJson(meta.toJson())
        assertEquals(2, restored.bookmarks.size)
        assertEquals(meta.bookmarks[0], restored.bookmarks[0])
        assertEquals(meta.bookmarks[1], restored.bookmarks[1])

        val legacy = """{"title":"Legacy","layers":[{"id":1,"name":"Layer 1","opacity":1.0,"isVisible":true,"tiles":[]}]}"""
        assertTrue(DocumentMetadata.fromJson(legacy).bookmarks.isEmpty())
    }

    @Test fun recallPreservesWorldCenterAcrossSplitScreenResizeAndFlip() {
        val vp = Viewport(initialWidth = 1600, initialHeight = 1000)
        val bm = CanvasBookmark("bm_resize", "Detail", -2400f, 1350f, 1.75f, 37f, isFlippedHorizontally = true)

        vp.applyBookmark(bm)
        val c1 = vp.screenToWorld(vp.screenWidth * 0.5f, vp.screenHeight * 0.5f)
        assertEquals(bm.centerWorldX, c1.x, 0.2f)
        assertEquals(bm.centerWorldY, c1.y, 0.2f)
        assertEquals(bm.zoom, vp.zoom, 0.001f)
        assertEquals(bm.rotationDegrees, vp.rotationDegrees, 0.01f)
        assertEquals(true, vp.isFlippedHorizontally)

        // Simulate split-screen resize and re-apply bookmark
        vp.preserveCenterOnResize(newWidth = 720, newHeight = 1280, oldWidth = 1600, oldHeight = 1000)
        val cResized = vp.screenToWorld(vp.screenWidth * 0.5f, vp.screenHeight * 0.5f)
        assertEquals(bm.centerWorldX, cResized.x, 0.5f)
        assertEquals(bm.centerWorldY, cResized.y, 0.5f)

        vp.applyBookmark(bm)
        val c2 = vp.screenToWorld(vp.screenWidth * 0.5f, vp.screenHeight * 0.5f)
        assertEquals(bm.centerWorldX, c2.x, 0.2f)
        assertEquals(bm.centerWorldY, c2.y, 0.2f)
    }

    @Test fun interpolationUsesShortestRotationArcAndLogZoom() {
        val start = CanvasBookmark("a", "Start", 0f, 0f, 0.5f, 170f, false)
        val target = CanvasBookmark("b", "End", 100f, -200f, 2.0f, -170f, true)
        val mid = CanvasBookmark.interpolate(start, target, 0.5f)

        assertTrue(abs(mid.rotationDegrees) > 170f || abs(abs(mid.rotationDegrees) - 180f) < 10f)
        assertTrue(mid.zoom > start.zoom && mid.zoom < target.zoom)
        assertTrue(mid.isFlippedHorizontally)

        val end = CanvasBookmark.interpolate(start, target, 1f)
        assertEquals(target.centerWorldX, end.centerWorldX, 0.001f)
        assertEquals(target.centerWorldY, end.centerWorldY, 0.001f)
        assertEquals(target.zoom, end.zoom, 0.001f)
        assertEquals(target.rotationDegrees, end.rotationDegrees, 0.001f)
    }

    @Test fun navigatorProjectionAndFitHandleDistantNegativeArtwork() {
        val distant = WorldRect(-10240f, 4096f, -9728f, 4608f)
        val origin = WorldRect(0f, 0f, 512f, 512f)
        val proj = NavigatorProjection.compute(
            tileBounds = listOf(distant, origin),
            viewportBounds = origin,
            bookmarks = listOf(CanvasBookmark("bm", "Far", -9984f, 4352f, 1f)),
            viewAspect = 4f / 3f
        )

        val norm = proj.worldToNorm(-9984f, 4352f)
        assertTrue(norm.x in 0f..1f && norm.y in 0f..1f)
        val back = proj.normToWorld(norm.x, norm.y)
        assertEquals(-9984f, back.x, 1f)
        assertEquals(4352f, back.y, 1f)

        assertNull(CanvasBookmark.computeFitView(emptyList(), 1200, 800))
        val fit = CanvasBookmark.computeFitView(listOf(distant, origin), 1200, 800)
        assertNotNull(fit)
        assertEquals((-10240f + 512f) * 0.5f, fit!!.centerWorldX, 1f)
        assertEquals((0f + 4608f) * 0.5f, fit.centerWorldY, 1f)
    }
}
