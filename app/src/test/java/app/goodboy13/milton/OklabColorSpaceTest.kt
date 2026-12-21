package app.goodboy13.milton

import app.goodboy13.milton.ui.components.ColorOklabMapping
import app.goodboy13.milton.ui.components.OklabColorSpace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class OklabColorSpaceTest {

    @Test
    fun referencePrimariesMatchBottossonValues() {
        val white = OklabColorSpace.rgbIntToOklab(0xFFFFFFFF.toInt())
        assertEquals(1f, white.l, 1e-4f)
        assertEquals(0f, white.a, 1e-4f)
        assertEquals(0f, white.b, 1e-4f)

        val black = OklabColorSpace.rgbIntToOklab(0xFF000000.toInt())
        assertEquals(0f, black.l, 1e-4f)
        assertEquals(0f, black.a, 1e-4f)
        assertEquals(0f, black.b, 1e-4f)

        // sRGB pure red, green, blue (D65)
        val red = OklabColorSpace.rgbIntToOklab(0xFFFF0000.toInt())
        assertEquals(0.62796f, red.l, 1e-3f)
        assertEquals(0.22486f, red.a, 1e-3f)
        assertEquals(0.12585f, red.b, 1e-3f)

        val green = OklabColorSpace.rgbIntToOklab(0xFF00FF00.toInt())
        assertEquals(0.86644f, green.l, 1e-3f)
        assertEquals(-0.23389f, green.a, 1e-3f)
        assertEquals(0.17950f, green.b, 1e-3f)

        val blue = OklabColorSpace.rgbIntToOklab(0xFF0000FF.toInt())
        assertEquals(0.45201f, blue.l, 1e-3f)
        assertEquals(-0.03246f, blue.a, 1e-3f)
        assertEquals(-0.31153f, blue.b, 1e-3f)
    }

    @Test
    fun rgbRoundTripsThroughOklabAndOklch() {
        val samples = listOf(
            0xFF000000.toInt(),
            0xFFFFFFFF.toInt(),
            0xFF808080.toInt(),
            0xFFFF0000.toInt(),
            0xFF00FF00.toInt(),
            0xFF0000FF.toInt(),
            0xFFFFFF00.toInt(),
            0xFF00FFFF.toInt(),
            0xFFFF00FF.toInt(),
            0xFF141518.toInt(),
            0xFF78909C.toInt(),
            0xFFD32F2F.toInt(),
            0xFF1976D2.toInt(),
            0xFF388E3C.toInt(),
            0xFFF57C00.toInt()
        )
        for (color in samples) {
            val lch = OklabColorSpace.rgbIntToOklch(color)
            val back = OklabColorSpace.oklchToRgbInt(lch)
            val dr = abs(((color ushr 16) and 0xFF) - ((back ushr 16) and 0xFF))
            val dg = abs(((color ushr 8) and 0xFF) - ((back ushr 8) and 0xFF))
            val db = abs((color and 0xFF) - (back and 0xFF))
            assertTrue(
                "Round-trip mismatch for ${String.format("0x%08X", color)}: got ${String.format("0x%08X", back)}",
                dr <= 1 && dg <= 1 && db <= 1
            )
        }
    }

    @Test
    fun findCuspLiesOnExactSrgbBoundaryForAllHues() {
        for (deg in 0 until 360 step 5) {
            val cusp = OklabColorSpace.findCuspForHue(deg.toFloat())
            assertTrue("Invalid cusp L at $deg°: ${cusp.l}", cusp.l in 0.4f..0.99f)
            assertTrue("Invalid cusp C at $deg°: ${cusp.c}", cusp.c in 0.08f..0.35f)

            val lab = OklabColorSpace.oklchToOklab(
                app.goodboy13.milton.ui.components.Oklch(cusp.l, cusp.c, deg.toFloat())
            )
            val rgb = OklabColorSpace.oklabToLinearSrgb(lab.l, lab.a, lab.b)
            val maxC = maxOf(rgb.r, maxOf(rgb.g, rgb.b))
            val minC = minOf(rgb.r, minOf(rgb.g, rgb.b))
            assertEquals("Cusp max channel != 1 at $deg°", 1f, maxC, 2e-3f)
            assertEquals("Cusp min channel != 0 at $deg°", 0f, minC, 2e-3f)
        }
    }

    @Test
    fun primariesAreReachableViaMaxChromaAtLightness() {
        val primaries = listOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt())
        for (color in primaries) {
            val lch = OklabColorSpace.rgbIntToOklch(color)
            val maxC = OklabColorSpace.maxChromaAtLightness(lch.l, lch.hDeg)
            assertEquals(
                "Primary ${String.format("0x%08X", color)} chroma should match maxChromaAtLightness",
                lch.c,
                maxC,
                2e-3f
            )
        }
    }

    @Test
    fun outOfGamutClippingPreservesLightnessAndHue() {
        val targetL = 0.65f
        val targetH = 145f
        val clippedRgb = OklabColorSpace.oklchToRgbInt(targetL, 0.38f, targetH)
        val back = OklabColorSpace.rgbIntToOklch(clippedRgb)
        assertEquals(targetL, back.l, 0.01f)
        assertEquals(targetH, back.hDeg, 1.5f)
        val maxC = OklabColorSpace.maxChromaAtLightness(targetL, targetH)
        assertEquals(maxC, back.c, 0.01f)
    }

    @Test
    fun oklabMappingRoundTripsInsideGamutAndClampsOutside() {
        for (h in listOf(29f, 110f, 142f, 200f, 264f, 328f)) {
            val (lTop, cTop) = ColorOklabMapping.touchToLc(0.8f, 0f, h)
            assertEquals(1f, lTop, 1e-4f)
            assertEquals(0f, cTop, 1e-4f)

            val (lBot, cBot) = ColorOklabMapping.touchToLc(0.8f, 1f, h)
            assertEquals(0f, lBot, 1e-4f)
            assertEquals(0f, cBot, 1e-4f)

            for (li in 1..9) {
                val l = li / 10f
                val maxC = OklabColorSpace.maxChromaAtLightness(l, h)
                // Outside touch clamps to exact maxC at constant L
                val (clampedL, clampedC) = ColorOklabMapping.touchToLc(1f, 1f - l, h)
                assertEquals(l, clampedL, 1e-4f)
                assertEquals(maxC, clampedC, 1e-4f)

                val midC = maxC * 0.5f
                val (nx, ny) = ColorOklabMapping.lcToCoordinates(l, midC, h)
                val (backL, backC) = ColorOklabMapping.touchToLc(nx, ny, h)
                assertEquals(l, backL, 1e-3f)
                assertEquals(midC, backC, 1e-3f)
            }
        }
    }
}
