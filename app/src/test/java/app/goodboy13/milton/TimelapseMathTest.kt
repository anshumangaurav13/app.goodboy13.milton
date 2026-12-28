package app.goodboy13.milton

import app.goodboy13.milton.core.timelapse.CaptureRectPx
import app.goodboy13.milton.core.timelapse.TimelapseExportConfig
import app.goodboy13.milton.core.timelapse.TimelapseMath
import app.goodboy13.milton.core.timelapse.TimelapseResolutionPreset
import app.goodboy13.milton.core.timelapse.TimelapseVideoExporter
import app.goodboy13.milton.core.timelapse.TimelapseVideoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelapseMathTest {

    @Test
    fun captureRectDefaultIsCenteredAndEven() {
        val rect = CaptureRectPx.defaultForSurface(2560, 1600)
        assertTrue(rect.fitsWithin(2560, 1600))
        assertEquals(0, rect.width % 2)
        assertEquals(0, rect.height % 2)
    }

    @Test
    fun captureRectClampRespectsSurfaceAndMinSize() {
        val oversized = CaptureRectPx(-50, -20, 4000, 3000).clampedTo(1280, 800)
        assertEquals(0, oversized.left)
        assertEquals(0, oversized.top)
        assertEquals(1280, oversized.width)
        assertEquals(800, oversized.height)

        val tiny = CaptureRectPx(2000, 2000, 10, 10).clampedTo(1280, 800)
        assertTrue(tiny.width >= CaptureRectPx.MIN_CAPTURE_SIZE_PX)
        assertTrue(tiny.height >= CaptureRectPx.MIN_CAPTURE_SIZE_PX)
        assertTrue(tiny.fitsWithin(1280, 800))
        assertFalse(CaptureRectPx(100, 100, 1200, 800).fitsWithin(1280, 800))
    }

    @Test
    fun exportDimensionsPreserveAspectAndAlignToCodecLimits() {
        val rect = CaptureRectPx(0, 0, 1601, 1201)

        val (natW, natH) = TimelapseMath.computeExportDimensions(
            rect,
            TimelapseExportConfig(resolutionPreset = TimelapseResolutionPreset.NATIVE),
            alignment = 2
        )
        assertEquals(1600, natW)
        assertEquals(1200, natH)

        val (hdW, hdH) = TimelapseMath.computeExportDimensions(
            CaptureRectPx(0, 0, 2400, 1600),
            TimelapseExportConfig(resolutionPreset = TimelapseResolutionPreset.P1080),
            alignment = 16
        )
        assertEquals(1920, hdW)
        assertEquals(1280, hdH)

        val (capW, capH) = TimelapseMath.computeExportDimensions(
            CaptureRectPx(0, 0, 2560, 1600),
            TimelapseExportConfig(resolutionPreset = TimelapseResolutionPreset.P4K),
            maxCodecWidth = 1920,
            maxCodecHeight = 1080,
            alignment = 2
        )
        assertTrue(capW <= 1920 && capH <= 1080)
        assertEquals(0, capW % 2)
        assertEquals(0, capH % 2)
    }

    @Test
    fun frameScheduleHonorsFixedFpsAndTargetDurationWithHold() {
        val fixed = TimelapseMath.computeFrameSchedule(
            sourceCount = 10,
            config = TimelapseExportConfig(fps = 24, targetDurationSeconds = null, finalHoldSeconds = 1)
        )
        assertEquals(34, fixed.size)
        assertEquals(0, fixed[0])
        assertEquals(9, fixed[9])
        assertEquals(9, fixed[33])

        val fixedDuration = TimelapseMath.computeFrameSchedule(
            sourceCount = 500,
            config = TimelapseExportConfig(fps = 24, targetDurationSeconds = 15, finalHoldSeconds = 2)
        )
        assertEquals(15 * 24, fixedDuration.size)
        assertEquals(0, fixedDuration.first())
        assertEquals(499, fixedDuration.last())
    }

    @Test
    fun frameSkipDefaultsToAllFramesAndScalesDurationByFps() {
        val defaultCfg = TimelapseExportConfig()
        assertEquals(24, defaultCfg.fps)
        assertEquals(0, defaultCfg.frameSkip)
        assertEquals(null, defaultCfg.targetDurationSeconds)

        val all24 = TimelapseMath.computeFrameSchedule(
            sourceCount = 240,
            config = TimelapseExportConfig(fps = 24, targetDurationSeconds = null, frameSkip = 0, finalHoldSeconds = 0)
        )
        assertEquals(240, all24.size)
        assertEquals(10.0f, TimelapseMath.estimateDurationSeconds(240, TimelapseExportConfig(fps = 24, finalHoldSeconds = 0)), 1e-4f)
        assertEquals(20.0f, TimelapseMath.estimateDurationSeconds(240, TimelapseExportConfig(fps = 12, finalHoldSeconds = 0)), 1e-4f)
        assertEquals(4.0f, TimelapseMath.estimateDurationSeconds(240, TimelapseExportConfig(fps = 60, finalHoldSeconds = 0)), 1e-4f)

        // frameSkip = 1 -> step 2 -> keep 0, 2, 4, 6, 8, and always preserve last frame 9
        val skip1 = TimelapseMath.computeFrameSchedule(
            sourceCount = 10,
            config = TimelapseExportConfig(fps = 24, targetDurationSeconds = null, frameSkip = 1, finalHoldSeconds = 0)
        )
        assertTrue(skip1.contentEquals(intArrayOf(0, 2, 4, 6, 8, 9)))

        // frameSkip = 2 -> step 3 -> keep 0, 3, 6, 9
        val skip2 = TimelapseMath.computeFrameSchedule(
            sourceCount = 10,
            config = TimelapseExportConfig(fps = 24, targetDurationSeconds = null, frameSkip = 2, finalHoldSeconds = 0)
        )
        assertTrue(skip2.contentEquals(intArrayOf(0, 3, 6, 9)))

        // frameSkip combined with targetDurationSeconds still hits exact output duration and endpoints
        val skipAndCap = TimelapseMath.computeFrameSchedule(
            sourceCount = 300,
            config = TimelapseExportConfig(fps = 24, targetDurationSeconds = 15, frameSkip = 2, finalHoldSeconds = 1)
        )
        assertEquals(15 * 24, skipAndCap.size)
        assertEquals(0, skipAndCap.first())
        assertEquals(299, skipAndCap.last())
    }

    @Test
    fun bitrateOrdersByQualityAndStaysBounded() {
        val std = TimelapseMath.computeBitrateBps(1920, 1080, 24, TimelapseVideoQuality.STANDARD)
        val high = TimelapseMath.computeBitrateBps(1920, 1080, 24, TimelapseVideoQuality.HIGH)
        val max = TimelapseMath.computeBitrateBps(1920, 1080, 24, TimelapseVideoQuality.MAX)
        assertTrue(std < high)
        assertTrue(high < max)
        assertTrue(std >= 1_000_000)
        assertTrue(max <= 60_000_000)
    }

    @Test
    fun frameHashDetectsSinglePixelChange() {
        val a = ByteArray(512 * 512 * 4) { 0x7F }
        val b = a.copyOf()
        assertEquals(TimelapseMath.computeFrameHash(a), TimelapseMath.computeFrameHash(b))
        b[1234] = 0x00
        assertNotEquals(TimelapseMath.computeFrameHash(a), TimelapseMath.computeFrameHash(b))
    }

    @Test
    fun exportValidationRejectsEmptyTruncatedAndIncompleteMp4s() {
        // Exact failure observed on device: 3232-byte container with 0 frames written
        assertNotNull(
            TimelapseVideoExporter.validateExportResult(
                muxerStarted = true,
                sawEndOfStream = true,
                writtenFrames = 0,
                expectedFrames = 85,
                outputBytes = 3232L
            )
        )
        // Exact failure observed on device: truncated 4/85 or 85/300 frames
        assertNotNull(
            TimelapseVideoExporter.validateExportResult(
                muxerStarted = true,
                sawEndOfStream = true,
                writtenFrames = 4,
                expectedFrames = 85,
                outputBytes = 9243L
            )
        )
        assertNotNull(
            TimelapseVideoExporter.validateExportResult(
                muxerStarted = false,
                sawEndOfStream = true,
                writtenFrames = 85,
                expectedFrames = 85,
                outputBytes = 95175L
            )
        )
        assertNotNull(
            TimelapseVideoExporter.validateExportResult(
                muxerStarted = true,
                sawEndOfStream = false,
                writtenFrames = 85,
                expectedFrames = 85,
                outputBytes = 95175L
            )
        )
        assertNotNull(
            TimelapseVideoExporter.validateExportResult(
                muxerStarted = true,
                sawEndOfStream = true,
                writtenFrames = 85,
                expectedFrames = 85,
                outputBytes = 0L
            )
        )
        assertNull(
            TimelapseVideoExporter.validateExportResult(
                muxerStarted = true,
                sawEndOfStream = true,
                writtenFrames = 85,
                expectedFrames = 85,
                outputBytes = 95175L
            )
        )
    }
}
