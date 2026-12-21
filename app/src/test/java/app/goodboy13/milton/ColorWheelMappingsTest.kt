package app.goodboy13.milton

import app.goodboy13.milton.core.constants.ColorWheelMode
import app.goodboy13.milton.ui.components.ColorCircleMapping
import app.goodboy13.milton.ui.components.ColorDiamondMapping
import app.goodboy13.milton.ui.components.ColorHexagonMapping
import app.goodboy13.milton.ui.components.ColorTriangleMapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ColorWheelMappingsTest {

    @Test
    fun triangleVerticesMapToPureHueWhiteAndBlack() {
        val cx = 100f
        val cy = 100f
        val r = 60f
        for (hue in listOf(0f, 45f, 120f, 210f, 330f)) {
            val verts = ColorTriangleMapping.vertices(hue, cx, cy, r)

            val (sHue, vHue) = ColorTriangleMapping.touchToSv(verts.hueX, verts.hueY, hue, cx, cy, r)
            assertEquals("Pure Hue vertex S at hue=$hue", 1f, sHue, 1e-3f)
            assertEquals("Pure Hue vertex V at hue=$hue", 1f, vHue, 1e-3f)

            val (sWhite, vWhite) = ColorTriangleMapping.touchToSv(verts.whiteX, verts.whiteY, hue, cx, cy, r)
            assertEquals("White vertex S at hue=$hue", 0f, sWhite, 1e-3f)
            assertEquals("White vertex V at hue=$hue", 1f, vWhite, 1e-3f)

            val (_, vBlack) = ColorTriangleMapping.touchToSv(verts.blackX, verts.blackY, hue, cx, cy, r)
            assertEquals("Black vertex V at hue=$hue", 0f, vBlack, 1e-3f)
        }
    }

    @Test
    fun triangleRoundTripBijection() {
        val cx = 80f
        val cy = 80f
        val r = 50f
        val hue = 155f
        for (si in 1..10) {
            val s = si / 10f
            for (vi in 1..10) {
                val v = vi / 10f
                val (px, py) = ColorTriangleMapping.svToPoint(hue, s, v, cx, cy, r)
                val (backS, backV) = ColorTriangleMapping.touchToSv(px, py, hue, cx, cy, r)
                assertEquals("Triangle V round-trip failed at S=$s, V=$v", v, backV, 1e-3f)
                assertEquals("Triangle S round-trip failed at S=$s, V=$v", s, backS, 1e-3f)
            }
        }
    }

    @Test
    fun triangleClampsOutsidePointsOntoBoundary() {
        val cx = 50f
        val cy = 50f
        val r = 40f
        val verts = ColorTriangleMapping.vertices(0f, cx, cy, r)
        // Point far beyond the Hue vertex
        val (s, v) = ColorTriangleMapping.touchToSv(verts.hueX + 100f, verts.hueY, 0f, cx, cy, r)
        assertEquals(1f, s, 1e-3f)
        assertEquals(1f, v, 1e-3f)
    }

    @Test
    fun circleDiscMapsCenterAnglesAndClamp() {
        val (hCenter, sCenter) = ColorCircleMapping.touchToHueSat(0f, 0f, 50f)
        assertEquals(0f, sCenter, 1e-4f)
        assertTrue(hCenter in 0f..360f)

        val (hRight, sRight) = ColorCircleMapping.touchToHueSat(50f, 0f, 50f)
        assertEquals(0f, hRight, 1e-3f)
        assertEquals(1f, sRight, 1e-3f)

        val (hBottom, sBottom) = ColorCircleMapping.touchToHueSat(0f, 100f, 50f)
        assertEquals(90f, hBottom, 1e-3f)
        assertEquals(1f, sBottom, 1e-3f)

        val (ox, oy) = ColorCircleMapping.hueSatToOffset(180f, 0.5f, 100f, 100f, 50f)
        assertEquals(75f, ox, 1e-3f)
        assertEquals(100f, oy, 1e-3f)
    }

    @Test
    fun diamondMapsVerticesAndRoundTrips() {
        // Top = White (S=0, V=1)
        val (sTop, vTop) = ColorDiamondMapping.touchToSv(0f, -1f)
        assertEquals(0f, sTop, 1e-3f)
        assertEquals(1f, vTop, 1e-3f)

        // Bottom = Black (S=0, V=0)
        val (_, vBot) = ColorDiamondMapping.touchToSv(0f, 1f)
        assertEquals(0f, vBot, 1e-3f)

        // Right = Pure Hue (S=1, V=1)
        val (sRight, vRight) = ColorDiamondMapping.touchToSv(1f, 0f)
        assertEquals(1f, sRight, 1e-3f)
        assertEquals(1f, vRight, 1e-3f)

        // Left = Mid-Gray (S=0, V=0.5)
        val (sLeft, vLeft) = ColorDiamondMapping.touchToSv(-1f, 0f)
        assertEquals(0f, sLeft, 1e-3f)
        assertEquals(0.5f, vLeft, 1e-3f)

        // Round-trip over interior SV grid
        for (si in 0..10) {
            val s = si / 10f
            for (vi in 1..10) {
                val v = vi / 10f
                val (nx, ny) = ColorDiamondMapping.svToDiamond(s, v)
                assertTrue("Diamond point ($nx, $ny) outside |x|+|y|<=1", abs(nx) + abs(ny) <= 1.001f)
                val (backS, backV) = ColorDiamondMapping.touchToSv(nx, ny)
                assertEquals("Diamond V round-trip failed for S=$s, V=$v", v, backV, 1e-3f)
                assertEquals("Diamond S round-trip failed for S=$s, V=$v", s, backS, 1e-3f)
            }
        }
    }

    @Test
    fun hexagonGridHasExpectedCellsAndSelection() {
        // 4 rings => 1 + 6 + 12 + 18 + 24 = 61 cells
        assertEquals(61, ColorHexagonMapping.cells.size)

        val center = ColorHexagonMapping.findNearestCell(0f, 0f, 100f)
        assertEquals(0, center.ringDist)
        assertEquals(0f, center.saturation, 1e-4f)

        val outer = ColorHexagonMapping.findNearestCell(95f, 0f, 100f)
        assertEquals(ColorHexagonMapping.RINGS, outer.ringDist)
        assertEquals(1f, outer.saturation, 1e-4f)
        assertEquals(0f, outer.hueDeg, 1e-3f)

        val matched = ColorHexagonMapping.findCellForHueSat(120f, 0.75f)
        assertEquals(3, matched.ringDist)
    }

    @Test
    fun colorWheelModeHasExpectedVariants() {
        val modes = ColorWheelMode.entries
        assertTrue(modes.contains(ColorWheelMode.SQUARE))
        assertTrue(modes.contains(ColorWheelMode.TRIANGLE))
        assertTrue(modes.contains(ColorWheelMode.CIRCLE))
        assertTrue(modes.contains(ColorWheelMode.DIAMOND))
        assertTrue(modes.contains(ColorWheelMode.HEXAGON))
        assertTrue(modes.contains(ColorWheelMode.CLASSIC))
        assertTrue(modes.contains(ColorWheelMode.OKLAB))
    }
}
