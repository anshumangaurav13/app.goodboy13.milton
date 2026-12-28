package app.goodboy13.milton.core.timelapse

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Screen-space pixel rectangle locked during timelapse recording.
 */
data class CaptureRectPx(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
) {
    val right: Int get() = left + width
    val bottom: Int get() = top + height

    fun clampedTo(surfaceWidth: Int, surfaceHeight: Int, minSize: Int = MIN_CAPTURE_SIZE_PX): CaptureRectPx {
        val sw = max(minSize, surfaceWidth)
        val sh = max(minSize, surfaceHeight)
        val w = width.coerceIn(minSize, sw)
        val h = height.coerceIn(minSize, sh)
        val l = left.coerceIn(0, max(0, sw - w))
        val t = top.coerceIn(0, max(0, sh - h))
        return CaptureRectPx(l, t, w, h)
    }

    fun fitsWithin(surfaceWidth: Int, surfaceHeight: Int): Boolean {
        return left >= 0 &&
            top >= 0 &&
            width >= MIN_CAPTURE_SIZE_PX &&
            height >= MIN_CAPTURE_SIZE_PX &&
            right <= surfaceWidth &&
            bottom <= surfaceHeight
    }

    companion object {
        const val MIN_CAPTURE_SIZE_PX = 64

        /**
         * Sensible initial centered capture rectangle (~72% width × 72% height, rounded to even px).
         */
        fun defaultForSurface(surfaceWidth: Int, surfaceHeight: Int): CaptureRectPx {
            val sw = max(MIN_CAPTURE_SIZE_PX, surfaceWidth)
            val sh = max(MIN_CAPTURE_SIZE_PX, surfaceHeight)
            val w = ((sw * 0.72f).roundToInt() and 1.inv()).coerceIn(MIN_CAPTURE_SIZE_PX, sw)
            val h = ((sh * 0.72f).roundToInt() and 1.inv()).coerceIn(MIN_CAPTURE_SIZE_PX, sh)
            val l = ((sw - w) / 2).coerceAtLeast(0)
            val t = ((sh - h) / 2).coerceAtLeast(0)
            return CaptureRectPx(l, t, w, h)
        }
    }
}

/**
 * JPEG compression preset chosen before starting a timelapse recording.
 */
enum class TimelapseFrameQuality(
    val displayName: String,
    val jpegQuality: Int,
    val bytesPerPixelEstimate: Float
) {
    STANDARD("Standard", 85, 0.045f),
    HIGH("High", 93, 0.095f),
    MAX("Max", 97, 0.19f);

    fun estimatedBytesPer100Frames(rect: CaptureRectPx): Long {
        val pixels = rect.width.toLong() * rect.height.toLong()
        return (pixels.toDouble() * bytesPerPixelEstimate.toDouble() * 100.0).toLong()
    }
}

enum class TimelapseResolutionPreset(val displayName: String, val longEdgePx: Int?) {
    NATIVE("Native", null),
    P720("720p", 1280),
    P1080("1080p", 1920),
    P1440("1440p", 2560),
    P4K("4K", 3840),
    CUSTOM("Custom", null)
}

enum class TimelapseAspectMode(val displayName: String) {
    FIT("Fit"),
    CROP("Crop")
}

enum class TimelapseVideoQuality(val displayName: String, val bitsPerPixelPerFrame: Float) {
    STANDARD("Standard", 0.08f),
    HIGH("High", 0.14f),
    MAX("Max", 0.24f)
}

data class TimelapseExportConfig(
    val resolutionPreset: TimelapseResolutionPreset = TimelapseResolutionPreset.NATIVE,
    val customWidth: Int = 1920,
    val customHeight: Int = 1080,
    val aspectMode: TimelapseAspectMode = TimelapseAspectMode.FIT,
    val fps: Int = DEFAULT_FPS,
    val targetDurationSeconds: Int? = null,
    val frameSkip: Int = DEFAULT_FRAME_SKIP,
    val videoQuality: TimelapseVideoQuality = TimelapseVideoQuality.HIGH,
    val finalHoldSeconds: Int = 1
) {
    companion object {
        const val DEFAULT_FPS = 24
        const val DEFAULT_FRAME_SKIP = 0
        val FPS_OPTIONS = listOf(12, 24, 30, 60)
        val DURATION_OPTIONS = listOf<Int?>(null, 15, 30, 60)
        val FRAME_SKIP_OPTIONS = listOf(0, 1, 2, 3, 4)
        val HOLD_OPTIONS = listOf(0, 1, 2)
    }
}

enum class TimelapsePauseReason(val label: String) {
    USER_PAUSED("Paused"),
    SCREEN_SIZE_CHANGED("Paused · Screen resized"),
    DISABLED_IN_MENU("Paused"),
    PROJECT_SWITCHED("Paused"),
    APP_PAUSED("Paused · App inactive"),
    EXPORTING("Paused · Exporting")
}

/**
 * Explicit timelapse session state machine so illegal states and transitions are unrepresentable.
 */
sealed interface TimelapseState {
    object Off : TimelapseState

    data class IdleEmpty(
        val captureRect: CaptureRectPx,
        val isAdjustingArea: Boolean = false
    ) : TimelapseState

    data class Recording(
        val captureRect: CaptureRectPx,
        val surfaceWidth: Int,
        val surfaceHeight: Int,
        val quality: TimelapseFrameQuality,
        val frameCount: Int,
        val diskSizeBytes: Long
    ) : TimelapseState

    data class Paused(
        val captureRect: CaptureRectPx,
        val surfaceWidth: Int,
        val surfaceHeight: Int,
        val quality: TimelapseFrameQuality,
        val frameCount: Int,
        val diskSizeBytes: Long,
        val reason: TimelapsePauseReason = TimelapsePauseReason.USER_PAUSED
    ) : TimelapseState

    data class Stopped(
        val captureRect: CaptureRectPx,
        val surfaceWidth: Int,
        val surfaceHeight: Int,
        val quality: TimelapseFrameQuality,
        val frameCount: Int,
        val diskSizeBytes: Long
    ) : TimelapseState

    /**
     * Repositioning a locked-size capture rectangle without changing its pixel dimensions.
     * Confirm (tick) commits the new top-left; cancel (cross) restores [originalRect].
     */
    data class MovingArea(
        val previousState: TimelapseState,
        val originalRect: CaptureRectPx,
        val draftRect: CaptureRectPx,
        val resumeAfterMove: Boolean = false
    ) : TimelapseState

    data class Exporting(
        val previousState: TimelapseState,
        val currentFrame: Int,
        val totalFrames: Int,
        val captureRect: CaptureRectPx,
        val frameCount: Int,
        val diskSizeBytes: Long
    ) : TimelapseState
}

/**
 * Helper projections over [TimelapseState].
 */
val TimelapseState.activeCaptureRect: CaptureRectPx?
    get() = when (this) {
        is TimelapseState.Off -> null
        is TimelapseState.IdleEmpty -> captureRect
        is TimelapseState.Recording -> captureRect
        is TimelapseState.Paused -> captureRect
        is TimelapseState.Stopped -> captureRect
        is TimelapseState.MovingArea -> draftRect
        is TimelapseState.Exporting -> captureRect
    }

val TimelapseState.recordedFrameCount: Int
    get() = when (this) {
        is TimelapseState.Off, is TimelapseState.IdleEmpty -> 0
        is TimelapseState.Recording -> frameCount
        is TimelapseState.Paused -> frameCount
        is TimelapseState.Stopped -> frameCount
        is TimelapseState.MovingArea -> previousState.recordedFrameCount
        is TimelapseState.Exporting -> frameCount
    }

val TimelapseState.recordedDiskBytes: Long
    get() = when (this) {
        is TimelapseState.Off, is TimelapseState.IdleEmpty -> 0L
        is TimelapseState.Recording -> diskSizeBytes
        is TimelapseState.Paused -> diskSizeBytes
        is TimelapseState.Stopped -> diskSizeBytes
        is TimelapseState.MovingArea -> previousState.recordedDiskBytes
        is TimelapseState.Exporting -> diskSizeBytes
    }

val TimelapseState.isBoxLocked: Boolean
    get() = when (this) {
        is TimelapseState.Recording,
        is TimelapseState.Paused,
        is TimelapseState.Stopped,
        is TimelapseState.MovingArea,
        is TimelapseState.Exporting -> true
        is TimelapseState.Off,
        is TimelapseState.IdleEmpty -> false
    }

/**
 * Pure calculation utilities for export geometry, bitrate, frame scheduling, and hashing.
 */
object TimelapseMath {
    const val MIN_EXPORT_DIM = 128
    const val DEFAULT_MAX_EXPORT_DIM = 4096

    /**
     * Rounds [value] down to a multiple of [alignment] (at least [minValue]).
     */
    fun alignDimension(value: Int, alignment: Int = 2, minValue: Int = MIN_EXPORT_DIM, maxValue: Int = DEFAULT_MAX_EXPORT_DIM): Int {
        val align = max(2, alignment)
        val clamped = value.coerceIn(minValue, max(minValue, maxValue))
        val alignedDown = (clamped / align) * align
        return if (alignedDown >= minValue) alignedDown else ((minValue + align - 1) / align) * align
    }

    /**
     * Computes final H.264 output dimensions respecting preset, capture aspect ratio, and encoder limits.
     */
    fun computeExportDimensions(
        captureRect: CaptureRectPx,
        config: TimelapseExportConfig,
        maxCodecWidth: Int = DEFAULT_MAX_EXPORT_DIM,
        maxCodecHeight: Int = DEFAULT_MAX_EXPORT_DIM,
        alignment: Int = 2
    ): Pair<Int, Int> {
        val srcW = max(2, captureRect.width)
        val srcH = max(2, captureRect.height)

        val (rawW, rawH) = when (config.resolutionPreset) {
            TimelapseResolutionPreset.NATIVE -> srcW to srcH
            TimelapseResolutionPreset.CUSTOM -> {
                max(MIN_EXPORT_DIM, config.customWidth) to max(MIN_EXPORT_DIM, config.customHeight)
            }
            else -> {
                val targetLong = config.resolutionPreset.longEdgePx ?: max(srcW, srcH)
                if (srcW >= srcH) {
                    val h = (targetLong.toDouble() * srcH / srcW).roundToInt()
                    targetLong to h
                } else {
                    val w = (targetLong.toDouble() * srcW / srcH).roundToInt()
                    w to targetLong
                }
            }
        }

        // Fit inside codec caps while preserving aspect ratio
        var scale = 1.0
        if (rawW > maxCodecWidth) {
            scale = min(scale, maxCodecWidth.toDouble() / rawW.toDouble())
        }
        if (rawH > maxCodecHeight) {
            scale = min(scale, maxCodecHeight.toDouble() / rawH.toDouble())
        }

        val cappedW = (rawW * scale).roundToInt()
        val cappedH = (rawH * scale).roundToInt()

        return alignDimension(cappedW, alignment, MIN_EXPORT_DIM, maxCodecWidth) to
            alignDimension(cappedH, alignment, MIN_EXPORT_DIM, maxCodecHeight)
    }

    /**
     * Computes target H.264 bitrate bounded to practical tablet quality ranges (1–60 Mbps).
     */
    fun computeBitrateBps(
        width: Int,
        height: Int,
        fps: Int,
        quality: TimelapseVideoQuality
    ): Int {
        val raw = width.toDouble() * height.toDouble() * max(1, fps).toDouble() * quality.bitsPerPixelPerFrame.toDouble()
        return raw.roundToInt().coerceIn(1_000_000, 60_000_000)
    }

    /**
     * Maps source frame indices `[0..sourceCount-1]` into the output video frame sequence,
     * applying [TimelapseExportConfig.frameSkip] first (always keeping the first and last frame),
     * then honoring either fixed FPS (full length) or target duration (minus final hold frames).
     */
    fun computeFrameSchedule(
        sourceCount: Int,
        config: TimelapseExportConfig
    ): IntArray {
        if (sourceCount <= 0) return IntArray(0)
        val fps = config.fps.coerceIn(1, 120)
        val holdFrames = config.finalHoldSeconds.coerceAtLeast(0) * fps
        val step = config.frameSkip.coerceAtLeast(0) + 1

        val sampledIndices = if (step == 1 || sourceCount <= 2) {
            IntArray(sourceCount) { it }
        } else {
            val list = ArrayList<Int>((sourceCount + step - 1) / step + 1)
            var idx = 0
            while (idx < sourceCount) {
                list.add(idx)
                idx += step
            }
            if (list.last() != sourceCount - 1) {
                list.add(sourceCount - 1)
            }
            list.toIntArray()
        }

        val targetSec = config.targetDurationSeconds
        val bodyIndices = if (targetSec == null || targetSec <= 0) {
            sampledIndices
        } else {
            val targetBodyFrames = max(1, targetSec * fps - holdFrames)
            val sampledCount = sampledIndices.size
            if (targetBodyFrames == 1) {
                intArrayOf(sampledIndices[sampledCount - 1])
            } else {
                IntArray(targetBodyFrames) { outIdx ->
                    val frac = outIdx.toDouble() / (targetBodyFrames - 1).toDouble()
                    val pos = (frac * (sampledCount - 1).toDouble()).roundToInt().coerceIn(0, sampledCount - 1)
                    sampledIndices[pos]
                }
            }
        }

        if (holdFrames == 0) return bodyIndices

        val out = IntArray(bodyIndices.size + holdFrames)
        bodyIndices.copyInto(out)
        val lastIdx = sourceCount - 1
        for (i in bodyIndices.size until out.size) {
            out[i] = lastIdx
        }
        return out
    }

    /**
     * Estimates final MP4 playback duration in seconds for UI preview.
     */
    fun estimateDurationSeconds(sourceCount: Int, config: TimelapseExportConfig): Float {
        if (sourceCount <= 0) return 0f
        val totalOut = computeFrameSchedule(sourceCount, config).size
        return totalOut.toFloat() / config.fps.coerceAtLeast(1).toFloat()
    }

    /**
     * Fast 64-bit FNV-1a hash over RGBA pixel bytes for duplicate frame suppression.
     * Reads 64-bit words for ~4–8x faster throughput while covering every byte up to 4 MB.
     */
    fun computeFrameHash(bytes: ByteArray, length: Int = bytes.size): Long {
        val len = length.coerceIn(0, bytes.size)
        var hash = -3750763034362895579L // 0xcbf29ce484222325L
        val prime = 1099511628211L
        val stride = when {
            len <= 4 * 1024 * 1024 -> 8
            len <= 16 * 1024 * 1024 -> 16
            else -> 32
        }
        val buf = java.nio.ByteBuffer.wrap(bytes, 0, len).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var i = 0
        while (i + 8 <= len) {
            hash = hash xor buf.getLong(i)
            hash *= prime
            i += stride
        }
        // Mix any trailing bytes (< 8) when stride == 8 (small/exact coverage).
        while (i < len) {
            hash = hash xor (bytes[i].toLong() and 0xFFL)
            hash *= prime
            i++
        }
        hash = hash xor len.toLong()
        hash *= prime
        return hash
    }

    /**
     * Formats duration in seconds concisely (e.g. `14.2s`, `1m 05s`).
     */
    fun formatDuration(seconds: Float): String {
        val clamped = seconds.coerceAtLeast(0f)
        if (clamped < 60f) {
            return String.format(java.util.Locale.US, "%.1fs", clamped)
        }
        val whole = clamped.roundToInt()
        val mins = whole / 60
        val secs = whole % 60
        return String.format(java.util.Locale.US, "%dm %02ds", mins, secs)
    }
}
