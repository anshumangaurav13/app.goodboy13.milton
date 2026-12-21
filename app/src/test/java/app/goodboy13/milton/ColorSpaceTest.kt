package app.goodboy13.milton

import app.goodboy13.milton.core.constants.ColorWheelMode
import app.goodboy13.milton.ui.components.HslHsvColorSpace
import app.goodboy13.milton.ui.components.PickerColorState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ColorSpaceTest {

    private val samples = listOf(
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

    @Test
    fun colorWheelModeContainsExactlyFourRequestedSpaces() {
        assertEquals(
            listOf(
                ColorWheelMode.OKLAB,
                ColorWheelMode.OKLCH,
                ColorWheelMode.HSV,
                ColorWheelMode.HSL
            ),
            ColorWheelMode.entries
        )
    }

    @Test
    fun hsvRoundTripsSamples() {
        for (color in samples) {
            val hsv = HslHsvColorSpace.rgbIntToHsv(color)
            val back = HslHsvColorSpace.hsvToRgbInt(hsv.hDeg, hsv.s, hsv.v)
            assertRgbClose(color, back, "HSV")
        }
    }

    @Test
    fun hslRoundTripsSamples() {
        for (color in samples) {
            val hsl = HslHsvColorSpace.rgbIntToHsl(color)
            val back = HslHsvColorSpace.hslToRgbInt(hsl.hDeg, hsl.s, hsl.l)
            assertRgbClose(color, back, "HSL")
        }
    }

    @Test
    fun pickerStatePreservesHueAcrossNeutrals() {
        val initialOklch = PickerColorState.Oklch(l = 0.7f, c = 0.12f, hDeg = 135f)
        val grayOklch = PickerColorState.fromRgb(0xFF808080.toInt(), ColorWheelMode.OKLCH, previous = initialOklch) as PickerColorState.Oklch
        assertEquals(135f, grayOklch.hDeg, 1e-3f)

        val initialHsv = PickerColorState.Hsv(hDeg = 210f, s = 0.8f, v = 0.9f)
        val blackHsv = PickerColorState.fromRgb(0xFF000000.toInt(), ColorWheelMode.HSV, previous = initialHsv) as PickerColorState.Hsv
        assertEquals(210f, blackHsv.hDeg, 1e-3f)

        val initialHsl = PickerColorState.Hsl(hDeg = 42f, s = 0.7f, l = 0.5f)
        val whiteHsl = PickerColorState.fromRgb(0xFFFFFFFF.toInt(), ColorWheelMode.HSL, previous = initialHsl) as PickerColorState.Hsl
        assertEquals(42f, whiteHsl.hDeg, 1e-3f)
    }

    private fun assertRgbClose(expected: Int, actual: Int, space: String) {
        val dr = abs(((expected ushr 16) and 0xFF) - ((actual ushr 16) and 0xFF))
        val dg = abs(((expected ushr 8) and 0xFF) - ((actual ushr 8) and 0xFF))
        val db = abs((expected and 0xFF) - (actual and 0xFF))
        assertTrue(
            "$space round-trip mismatch for ${String.format("0x%08X", expected)}: got ${String.format("0x%08X", actual)}",
            dr <= 1 && dg <= 1 && db <= 1
        )
    }
}
