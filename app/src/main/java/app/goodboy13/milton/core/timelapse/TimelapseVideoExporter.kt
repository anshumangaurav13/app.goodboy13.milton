package app.goodboy13.milton.core.timelapse

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.view.Surface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Executors

/**
 * Hardware-accelerated H.264 MP4 exporter using Android API 26+ [MediaCodec], [MediaMuxer],
 * and a standalone EGL14 input surface for crisp scaling, Fit/Crop framing, and BT.709 color.
 *
 * All EGL, GLES, MediaCodec, and MediaMuxer operations are strictly confined to a single
 * dedicated thread so coroutine resumption after async JPEG decoding can never hop off the
 * thread holding the current EGLContext.
 */
object TimelapseVideoExporter {

    private const val TAG = "TimelapseVideoExporter"
    private const val MIME_AVC = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val BACKPRESSURE_TIMEOUT_US = 10_000L
    private const val STARTUP_IN_FLIGHT_LIMIT = 8
    private const val HARD_STARTUP_IN_FLIGHT_LIMIT = 16
    private const val STEADY_IN_FLIGHT_LIMIT = 4
    private const val STARTUP_WAIT_BUDGET_MS = 1_500L
    private const val STARTUP_HARD_TIMEOUT_MS = 10_000L
    private const val STEADY_STALL_TIMEOUT_MS = 15_000L
    private const val EOS_IDLE_TIMEOUT_MS = 10_000L
    private const val COPY_BUFFER_BYTES = 64 * 1024

    data class CodecLimits(
        val maxWidth: Int,
        val maxHeight: Int,
        val widthAlignment: Int,
        val heightAlignment: Int
    )

    private data class CodecCandidate(
        val name: String,
        val isHardware: Boolean,
        val limits: CodecLimits,
        val videoCapabilities: MediaCodecInfo.VideoCapabilities?
    )

    private fun listAvcEncoders(): List<CodecCandidate> {
        return try {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val candidates = list.codecInfos
                .filter { ci ->
                    ci.isEncoder && ci.supportedTypes.any { it.equals(MIME_AVC, ignoreCase = true) }
                }
                .mapNotNull { ci ->
                    val caps = try {
                        ci.getCapabilitiesForType(MIME_AVC)?.videoCapabilities
                    } catch (_: Exception) {
                        null
                    }
                    val isHw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ci.isHardwareAccelerated
                    } else {
                        !ci.name.startsWith("OMX.google.", ignoreCase = true)
                    }
                    val limits = if (caps != null) {
                        CodecLimits(
                            maxWidth = caps.supportedWidths.upper.coerceAtMost(4096),
                            maxHeight = caps.supportedHeights.upper.coerceAtMost(4096),
                            widthAlignment = caps.widthAlignment.coerceAtLeast(2),
                            heightAlignment = caps.heightAlignment.coerceAtLeast(2)
                        )
                    } else {
                        CodecLimits(3840, 2160, 2, 2)
                    }
                    CodecCandidate(ci.name, isHw, limits, caps)
                }
            // Prefer hardware encoders first, then software fallback.
            candidates.sortedByDescending { it.isHardware }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to enumerate AVC encoders", e)
            emptyList()
        }
    }

    fun queryAvcLimits(): CodecLimits {
        return listAvcEncoders().firstOrNull()?.limits ?: CodecLimits(3840, 2160, 2, 2)
    }

    /**
     * Validates finalized MP4 export state; returns a human-readable error message or null on success.
     */
    internal fun validateExportResult(
        muxerStarted: Boolean,
        sawEndOfStream: Boolean,
        writtenFrames: Int,
        expectedFrames: Int,
        outputBytes: Long
    ): String? {
        return when {
            expectedFrames <= 0 -> "Empty export schedule"
            !muxerStarted -> "Video encoder never emitted an output format"
            writtenFrames <= 0 -> "Encoder produced 0/$expectedFrames video frames"
            writtenFrames < expectedFrames -> "Encoder dropped frames ($writtenFrames/$expectedFrames written)"
            !sawEndOfStream -> "Encoder timed out before end of stream ($writtenFrames/$expectedFrames written)"
            outputBytes <= 0L -> "Encoder produced an empty MP4"
            else -> null
        }
    }

    suspend fun export(
        frameFiles: List<File>,
        captureRect: CaptureRectPx,
        config: TimelapseExportConfig,
        backgroundColorRgb: Int,
        outputFile: File,
        onProgress: (done: Int, total: Int) -> Unit
    ): Result<File> {
        if (frameFiles.isEmpty()) {
            return Result.failure(IllegalStateException("No frames to export"))
        }

        val schedule = TimelapseMath.computeFrameSchedule(frameFiles.size, config)
        if (schedule.isEmpty()) {
            return Result.failure(IllegalStateException("Empty export schedule"))
        }

        val candidates = listAvcEncoders()
        val orderedCandidates = buildList {
            candidates.firstOrNull { it.isHardware }?.let { add(it) }
            candidates.firstOrNull { !it.isHardware }?.let { add(it) }
            if (isEmpty()) {
                add(
                    CodecCandidate(
                        name = "",
                        isHardware = true,
                        limits = CodecLimits(3840, 2160, 2, 2),
                        videoCapabilities = null
                    )
                )
            }
        }

        val glExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "MiltonTimelapseExport").apply { isDaemon = true }
        }
        val glDispatcher = glExecutor.asCoroutineDispatcher()

        return try {
            withContext(glDispatcher) {
                var lastError: Throwable? = null
                for (candidateIdx in orderedCandidates.indices) {
                    currentCoroutineContext().ensureActive()
                    val candidate = orderedCandidates[candidateIdx]
                    val attempt = exportWithCandidate(
                        candidate = candidate,
                        frameFiles = frameFiles,
                        schedule = schedule,
                        captureRect = captureRect,
                        config = config,
                        backgroundColorRgb = backgroundColorRgb,
                        outputFile = outputFile,
                        onProgress = onProgress
                    )
                    if (attempt.isSuccess) {
                        return@withContext attempt
                    }
                    val err = attempt.exceptionOrNull()
                    if (err is CancellationException || err is FrameDecodeException) {
                        return@withContext attempt
                    }
                    lastError = err
                    if (candidateIdx + 1 < orderedCandidates.size) {
                        Log.w(
                            TAG,
                            "Encoder '${candidate.name.ifEmpty { "default" }}' failed; retrying with fallback '${orderedCandidates[candidateIdx + 1].name}'",
                            err
                        )
                    }
                }
                Result.failure(lastError ?: IllegalStateException("Timelapse MP4 export failed"))
            }
        } finally {
            glExecutor.shutdown()
        }
    }

    private class FrameDecodeException(message: String) : IllegalStateException(message)

    private suspend fun exportWithCandidate(
        candidate: CodecCandidate,
        frameFiles: List<File>,
        schedule: IntArray,
        captureRect: CaptureRectPx,
        config: TimelapseExportConfig,
        backgroundColorRgb: Int,
        outputFile: File,
        onProgress: (done: Int, total: Int) -> Unit
    ): Result<File> {
        val limits = candidate.limits
        val align = maxOf(limits.widthAlignment, limits.heightAlignment, 2)
        val (outW, outH) = TimelapseMath.computeExportDimensions(
            captureRect = captureRect,
            config = config,
            maxCodecWidth = limits.maxWidth,
            maxCodecHeight = limits.maxHeight,
            alignment = align
        )
        if (candidate.videoCapabilities != null && !candidate.videoCapabilities.isSizeSupported(outW, outH)) {
            return Result.failure(
                IllegalStateException("Encoder ${candidate.name} does not support ${outW}x${outH}")
            )
        }
        val fps = config.fps.coerceIn(1, 120)
        val bitrate = TimelapseMath.computeBitrateBps(outW, outH, fps, config.videoQuality)

        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        var codec: MediaCodec? = null
        var codecStarted = false
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var muxerStopped = false
        var muxerReleased = false
        var trackIndex = -1
        var eglState: EglInputSurface? = null
        var quadRenderer: VideoFrameQuadRenderer? = null

        try {
            codec = if (candidate.name.isNotEmpty()) {
                MediaCodec.createByCodecName(candidate.name)
            } else {
                MediaCodec.createEncoderByType(MIME_AVC)
            }
            val format = MediaFormat.createVideoFormat(MIME_AVC, outW, outH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
                setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
                setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            }

            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            } catch (e: Exception) {
                Log.w(TAG, "Encoder rejected optional BT.709 color keys; retrying baseline AVC format", e)
                val fallbackFormat = MediaFormat.createVideoFormat(MIME_AVC, outW, outH).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                }
                codec.configure(fallbackFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }

            val inputSurface = codec.createInputSurface()
            eglState = EglInputSurface(inputSurface)
            eglState.makeCurrent()

            quadRenderer = VideoFrameQuadRenderer()
            quadRenderer.initGl()

            codec.start()
            codecStarted = true
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val bufferInfo = MediaCodec.BufferInfo()

            val bgR = Color.red(backgroundColorRgb) / 255f
            val bgG = Color.green(backgroundColorRgb) / 255f
            val bgB = Color.blue(backgroundColorRgb) / 255f

            var lastDecodedIdx = -1
            var lastSrcW = captureRect.width
            var lastSrcH = captureRect.height
            var writtenFrames = 0
            var lastWrittenPtsUs = Long.MIN_VALUE
            var checkedFirstGlError = false

            // Double-buffered Bitmap reuse + 1-frame lookahead decode overlaps CPU JPEG decode
            // on Dispatchers.IO while keeping GL/EGL/MediaCodec strictly on MiltonTimelapseExport.
            val reusableBitmaps = arrayOfNulls<Bitmap>(2)
            var activeBitmapSlot = 0

            val uniqueSrcIndices = ArrayList<Int>(schedule.size)
            for (idx in schedule) {
                if (uniqueSrcIndices.isEmpty() || uniqueSrcIndices.last() != idx) {
                    uniqueSrcIndices.add(idx)
                }
            }
            var nextUniquePos = 0

            try {
                val loopResult = coroutineScope {
                    var prefetchedJob = if (uniqueSrcIndices.isNotEmpty()) {
                        val firstIdx = uniqueSrcIndices[nextUniquePos++]
                        val slot = activeBitmapSlot
                        async(Dispatchers.IO) {
                            decodeWithReuse(frameFiles[firstIdx], reusableBitmaps[slot])
                        }
                    } else null

                    for (outIdx in schedule.indices) {
                        currentCoroutineContext().ensureActive()

                        val srcIdx = schedule[outIdx]
                        if (srcIdx != lastDecodedIdx) {
                            val currentSlot = activeBitmapSlot
                            val decoded = prefetchedJob?.await()
                                ?: return@coroutineScope Result.failure(
                                    FrameDecodeException("Failed to decode frame ${frameFiles[srcIdx].name}")
                                )
                            val prevSlotBmp = reusableBitmaps[currentSlot]
                            if (prevSlotBmp != null && prevSlotBmp !== decoded && !prevSlotBmp.isRecycled) {
                                prevSlotBmp.recycle()
                            }
                            reusableBitmaps[currentSlot] = decoded
                            lastSrcW = decoded.width
                            lastSrcH = decoded.height
                            quadRenderer.uploadBitmap(decoded, checkGlError = !checkedFirstGlError)
                            lastDecodedIdx = srcIdx

                            val nextSlot = currentSlot xor 1
                            activeBitmapSlot = nextSlot
                            prefetchedJob = if (nextUniquePos < uniqueSrcIndices.size) {
                                val nextIdx = uniqueSrcIndices[nextUniquePos++]
                                async(Dispatchers.IO) {
                                    decodeWithReuse(frameFiles[nextIdx], reusableBitmaps[nextSlot])
                                }
                            } else null
                        }

                        quadRenderer.draw(
                            srcWidth = lastSrcW,
                            srcHeight = lastSrcH,
                            dstWidth = outW,
                            dstHeight = outH,
                            aspectMode = config.aspectMode,
                            bgR = bgR,
                            bgG = bgG,
                            bgB = bgB,
                            checkGlError = !checkedFirstGlError
                        )
                        checkedFirstGlError = true

                        val ptsNs = (outIdx.toLong() * 1_000_000_000L) / fps.toLong()
                        eglState.setPresentationTime(ptsNs)
                        eglState.swapBuffers()

                        val submittedFrames = outIdx + 1
                        val muxState = drainEncoder(
                            codec = codec,
                            muxer = muxer,
                            bufferInfo = bufferInfo,
                            endOfStream = false,
                            initialTrackIndex = trackIndex,
                            initialMuxerStarted = muxerStarted,
                            submittedFrames = submittedFrames,
                            initialWrittenFrames = writtenFrames,
                            initialLastWrittenPtsUs = lastWrittenPtsUs
                        )
                        trackIndex = muxState.trackIndex
                        muxerStarted = muxState.muxerStarted
                        writtenFrames = muxState.writtenFrames
                        lastWrittenPtsUs = muxState.lastWrittenPtsUs

                        onProgress(submittedFrames, schedule.size)
                    }
                    Result.success(Unit)
                }
                loopResult.onFailure { err ->
                    return Result.failure(err)
                }
            } finally {
                for (i in reusableBitmaps.indices) {
                    reusableBitmaps[i]?.recycle()
                    reusableBitmaps[i] = null
                }
            }

            codec.signalEndOfInputStream()
            val finalState = drainEncoder(
                codec = codec,
                muxer = muxer,
                bufferInfo = bufferInfo,
                endOfStream = true,
                initialTrackIndex = trackIndex,
                initialMuxerStarted = muxerStarted,
                submittedFrames = schedule.size,
                initialWrittenFrames = writtenFrames,
                initialLastWrittenPtsUs = lastWrittenPtsUs
            )
            trackIndex = finalState.trackIndex
            muxerStarted = finalState.muxerStarted
            writtenFrames = finalState.writtenFrames

            // Finalize the MP4 container BEFORE checking length or returning success.
            if (muxerStarted) {
                muxer.stop()
                muxerStopped = true
            }
            muxer.release()
            muxerReleased = true

            val validationError = validateExportResult(
                muxerStarted = muxerStarted,
                sawEndOfStream = finalState.sawEndOfStream,
                writtenFrames = writtenFrames,
                expectedFrames = schedule.size,
                outputBytes = outputFile.length()
            )
            if (validationError != null) {
                Log.e(TAG, "Timelapse MP4 validation failed (${candidate.name}): $validationError (src=${frameFiles.size}, fps=$fps, ${outW}x${outH})")
                outputFile.delete()
                return Result.failure(IllegalStateException(validationError))
            }

            Log.i(TAG, "Exported $writtenFrames/${schedule.size} frames with ${candidate.name.ifEmpty { "default" }} (src=${frameFiles.size}, fps=$fps, ${outW}x${outH}, bytes=${outputFile.length()})")
            return Result.success(outputFile)
        } catch (e: CancellationException) {
            outputFile.delete()
            return Result.failure(e)
        } catch (e: Throwable) {
            Log.e(TAG, "Timelapse MP4 export failed (${candidate.name})", e)
            outputFile.delete()
            return Result.failure(e)
        } finally {
            try { quadRenderer?.releaseGl() } catch (_: Throwable) {}
            try { eglState?.release() } catch (_: Throwable) {}
            if (codecStarted) {
                try { codec?.stop() } catch (_: Throwable) {}
            }
            try { codec?.release() } catch (_: Throwable) {}
            if (muxerStarted && !muxerStopped) {
                try { muxer?.stop() } catch (_: Throwable) {}
            }
            if (!muxerReleased) {
                try { muxer?.release() } catch (_: Throwable) {}
            }
        }
    }

    private fun decodeWithReuse(file: File, reuseCandidate: Bitmap?): Bitmap? {
        if (!file.exists() || file.length() <= 0L) return null
        if (reuseCandidate != null && !reuseCandidate.isRecycled && reuseCandidate.isMutable) {
            try {
                val opts = BitmapFactory.Options().apply {
                    inMutable = true
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inBitmap = reuseCandidate
                }
                val decoded = BitmapFactory.decodeFile(file.absolutePath, opts)
                if (decoded != null) return decoded
            } catch (_: IllegalArgumentException) {
                // Dimensions or format changed; fall through to fresh allocation.
            }
        }
        val fallbackOpts = BitmapFactory.Options().apply {
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, fallbackOpts)
    }

    private data class DrainResult(
        val trackIndex: Int,
        val muxerStarted: Boolean,
        val writtenFrames: Int,
        val lastWrittenPtsUs: Long,
        val sawEndOfStream: Boolean
    )

    private suspend fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        initialTrackIndex: Int,
        initialMuxerStarted: Boolean,
        submittedFrames: Int,
        initialWrittenFrames: Int,
        initialLastWrittenPtsUs: Long
    ): DrainResult {
        var trackIndex = initialTrackIndex
        var muxerStarted = initialMuxerStarted
        var writtenFrames = initialWrittenFrames
        var lastWrittenPtsUs = initialLastWrittenPtsUs
        var sawEndOfStream = false
        var idleSinceNs = System.nanoTime()

        while (true) {
            currentCoroutineContext().ensureActive()

            val inFlight = submittedFrames - writtenFrames
            val mustBackpressure = if (muxerStarted) {
                inFlight >= STEADY_IN_FLIGHT_LIMIT
            } else {
                inFlight >= STARTUP_IN_FLIGHT_LIMIT
            }
            val timeoutUs = if (endOfStream || mustBackpressure) BACKPRESSURE_TIMEOUT_US else 0L

            val status = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    val idleMs = (System.nanoTime() - idleSinceNs) / 1_000_000L
                    when {
                        endOfStream -> {
                            if (idleMs >= EOS_IDLE_TIMEOUT_MS) {
                                Log.w(TAG, "EOS drain timed out after ${idleMs}ms idle (wrote $writtenFrames/$submittedFrames)")
                                break
                            }
                        }
                        !muxerStarted && inFlight >= HARD_STARTUP_IN_FLIGHT_LIMIT -> {
                            if (idleMs >= STARTUP_HARD_TIMEOUT_MS) {
                                throw IllegalStateException("Video encoder did not emit output format after $submittedFrames frames")
                            }
                        }
                        !muxerStarted && mustBackpressure -> {
                            // Allow encoders with deeper startup pipelines to accept more frames before format change.
                            if (idleMs >= STARTUP_WAIT_BUDGET_MS) break
                        }
                        muxerStarted && mustBackpressure -> {
                            if (idleMs >= STEADY_STALL_TIMEOUT_MS) {
                                throw IllegalStateException("Video encoder stalled at $writtenFrames/$submittedFrames frames")
                            }
                        }
                        else -> break
                    }
                }
                status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (muxerStarted) {
                        throw IllegalStateException("MediaCodec output format changed twice")
                    }
                    trackIndex = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                    idleSinceNs = System.nanoTime()
                }
                status < 0 -> {
                    // Ignore deprecated/transient statuses such as INFO_OUTPUT_BUFFERS_CHANGED.
                }
                else -> {
                    idleSinceNs = System.nanoTime()
                    val encodedData = codec.getOutputBuffer(status)
                        ?: throw IllegalStateException("Null encoder output buffer $status")
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        bufferInfo.size = 0
                    }
                    if (bufferInfo.size != 0) {
                        if (!muxerStarted) {
                            throw IllegalStateException("Muxer has not started before encoded sample")
                        }
                        if (lastWrittenPtsUs != Long.MIN_VALUE && bufferInfo.presentationTimeUs <= lastWrittenPtsUs) {
                            Log.w(TAG, "Clamping non-monotonic encoder PTS ${bufferInfo.presentationTimeUs} -> ${lastWrittenPtsUs + 1L}")
                            bufferInfo.presentationTimeUs = lastWrittenPtsUs + 1L
                        }
                        lastWrittenPtsUs = bufferInfo.presentationTimeUs
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                        writtenFrames++
                    }
                    codec.releaseOutputBuffer(status, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        sawEndOfStream = true
                        break
                    }
                }
            }
        }
        return DrainResult(trackIndex, muxerStarted, writtenFrames, lastWrittenPtsUs, sawEndOfStream)
    }

    /**
     * Copies an exported MP4 into Android public `Movies/Milton` so it appears in Gallery/Photos.
     */
    fun saveToPublicMovies(context: Context, videoFile: File, filename: String): Uri? {
        if (!videoFile.exists() || videoFile.length() <= 0L) {
            Log.e(TAG, "Refusing to publish missing or empty MP4: ${videoFile.absolutePath}")
            return null
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, filename)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Milton")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        } else {
            val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            val miltonDir = File(moviesDir, "Milton").apply { mkdirs() }
            val dst = File(miltonDir, filename)
            videoFile.copyTo(dst, overwrite = true)
            Uri.fromFile(dst)
        } ?: return null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val out = resolver.openOutputStream(uri)
                    ?: throw IllegalStateException("ContentResolver returned null OutputStream for $uri")
                out.use { stream ->
                    videoFile.inputStream().use { it.copyTo(stream, COPY_BUFFER_BYTES) }
                }
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                Log.e(TAG, "Error saving timelapse MP4 to MediaStore", e)
                resolver.delete(uri, null, null)
                return null
            }
        }
        return uri
    }

    /**
     * Minimal standalone EGL14 context wrapping MediaCodec's input Surface.
     * Strictly asserts single-thread affinity on every EGL operation.
     */
    private class EglInputSurface(private val surface: Surface) {
        private val ownerThread: Thread = Thread.currentThread()
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        init {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "Unable to get EGL14 display" }

            val version = IntArray(2)
            check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
                "Unable to initialize EGL14"
            }

            val configAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGLExt.EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            check(EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0)) {
                "Unable to choose EGL recordable config"
            }
            val cfg = configs[0] ?: error("No recordable EGL config found")

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, cfg, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            check(eglContext != EGL14.EGL_NO_CONTEXT) { "Unable to create EGL context" }

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, cfg, surface, surfaceAttribs, 0)
            check(eglSurface != EGL14.EGL_NO_SURFACE) { "Unable to create EGL window surface" }
        }

        private fun assertOwnerThread() {
            check(Thread.currentThread() === ownerThread) {
                "EGL operation invoked on ${Thread.currentThread().name}, expected ${ownerThread.name}"
            }
        }

        fun makeCurrent() {
            assertOwnerThread()
            check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                "eglMakeCurrent failed: 0x${Integer.toHexString(EGL14.eglGetError())}"
            }
        }

        fun swapBuffers() {
            assertOwnerThread()
            check(EGL14.eglSwapBuffers(eglDisplay, eglSurface)) {
                "eglSwapBuffers failed: 0x${Integer.toHexString(EGL14.eglGetError())}"
            }
        }

        fun setPresentationTime(ns: Long) {
            assertOwnerThread()
            check(EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ns)) {
                "eglPresentationTimeANDROID failed: 0x${Integer.toHexString(EGL14.eglGetError())}"
            }
        }

        fun release() {
            if (Thread.currentThread() !== ownerThread) {
                Log.w(TAG, "EglInputSurface.release() called on ${Thread.currentThread().name}, expected ${ownerThread.name}")
            }
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglReleaseThread()
                EGL14.eglTerminate(eglDisplay)
            }
            surface.release()
            eglDisplay = EGL14.EGL_NO_DISPLAY
            eglContext = EGL14.EGL_NO_CONTEXT
            eglSurface = EGL14.EGL_NO_SURFACE
        }
    }

    /**
     * Simple GLES 2.0 textured quad supporting aspect-preserving Fit / Crop scaling.
     */
    private class VideoFrameQuadRenderer {
        private var programId: Int = 0
        private var texId: Int = 0
        private var texWidth: Int = 0
        private var texHeight: Int = 0
        private var aPosLoc: Int = -1
        private var aUvLoc: Int = -1
        private var uTexLoc: Int = -1
        private var vertexBuffer: FloatBuffer? = null
        private val vertexData = FloatArray(16)

        fun initGl() {
            val vs = """
                attribute vec2 aPos;
                attribute vec2 aUv;
                varying vec2 vUv;
                void main() {
                    gl_Position = vec4(aPos, 0.0, 1.0);
                    vUv = aUv;
                }
            """.trimIndent()
            val fs = """
                precision mediump float;
                varying vec2 vUv;
                uniform sampler2D uTex;
                void main() {
                    gl_FragColor = vec4(texture2D(uTex, vUv).rgb, 1.0);
                }
            """.trimIndent()

            val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vs)
            val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fs)
            programId = GLES20.glCreateProgram()
            check(programId != 0) { "glCreateProgram returned 0" }
            GLES20.glAttachShader(programId, vShader)
            GLES20.glAttachShader(programId, fShader)
            GLES20.glLinkProgram(programId)
            val linked = IntArray(1)
            GLES20.glGetProgramiv(programId, GLES20.GL_LINK_STATUS, linked, 0)
            val log = if (linked[0] == 0) GLES20.glGetProgramInfoLog(programId) else ""
            GLES20.glDeleteShader(vShader)
            GLES20.glDeleteShader(fShader)
            check(linked[0] != 0) { "Shader link error: $log" }

            aPosLoc = GLES20.glGetAttribLocation(programId, "aPos")
            aUvLoc = GLES20.glGetAttribLocation(programId, "aUv")
            uTexLoc = GLES20.glGetUniformLocation(programId, "uTex")
            check(aPosLoc >= 0 && aUvLoc >= 0 && uTexLoc >= 0) {
                "Shader attribute/uniform lookup failed (aPos=$aPosLoc, aUv=$aUvLoc, uTex=$uTexLoc)"
            }

            val texs = IntArray(1)
            GLES20.glGenTextures(1, texs, 0)
            texId = texs[0]
            check(texId != 0) { "glGenTextures returned 0" }
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            vertexBuffer = ByteBuffer.allocateDirect(vertexData.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()

            checkGl("initGl")
        }

        fun uploadBitmap(bitmap: Bitmap, checkGlError: Boolean) {
            val resized = bitmap.width != texWidth || bitmap.height != texHeight
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            if (resized) {
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
                texWidth = bitmap.width
                texHeight = bitmap.height
            } else {
                GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bitmap)
            }
            if (checkGlError || resized) {
                checkGl("uploadBitmap(${bitmap.width}x${bitmap.height})")
            }
        }

        fun draw(
            srcWidth: Int,
            srcHeight: Int,
            dstWidth: Int,
            dstHeight: Int,
            aspectMode: TimelapseAspectMode,
            bgR: Float,
            bgG: Float,
            bgB: Float,
            checkGlError: Boolean
        ) {
            GLES20.glViewport(0, 0, dstWidth, dstHeight)
            GLES20.glClearColor(bgR, bgG, bgB, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            val srcAspect = srcWidth.toFloat() / srcHeight.coerceAtLeast(1).toFloat()
            val dstAspect = dstWidth.toFloat() / dstHeight.coerceAtLeast(1).toFloat()

            var sx = 1f
            var sy = 1f
            var u0 = 0f
            var u1 = 1f
            var v0 = 0f
            var v1 = 1f

            if (aspectMode == TimelapseAspectMode.FIT) {
                if (srcAspect > dstAspect) {
                    sy = dstAspect / srcAspect
                } else {
                    sx = srcAspect / dstAspect
                }
            } else {
                // CROP center-fill
                if (srcAspect > dstAspect) {
                    val cropFrac = dstAspect / srcAspect
                    val pad = (1f - cropFrac) * 0.5f
                    u0 = pad
                    u1 = 1f - pad
                } else {
                    val cropFrac = srcAspect / dstAspect
                    val pad = (1f - cropFrac) * 0.5f
                    v0 = pad
                    v1 = 1f - pad
                }
            }

            // GLUtils.texImage2D puts bitmap row 0 (top) at v=0, so top vertex (+sy) maps to v0.
            vertexData[0] = -sx; vertexData[1] = -sy; vertexData[2] = u0; vertexData[3] = v1
            vertexData[4] = sx;  vertexData[5] = -sy; vertexData[6] = u1; vertexData[7] = v1
            vertexData[8] = -sx; vertexData[9] = sy;  vertexData[10] = u0; vertexData[11] = v0
            vertexData[12] = sx; vertexData[13] = sy; vertexData[14] = u1; vertexData[15] = v0

            val vb = vertexBuffer ?: return
            vb.position(0)
            vb.put(vertexData)

            GLES20.glUseProgram(programId)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glUniform1i(uTexLoc, 0)

            vb.position(0)
            GLES20.glEnableVertexAttribArray(aPosLoc)
            GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, 16, vb)

            vb.position(2)
            GLES20.glEnableVertexAttribArray(aUvLoc)
            GLES20.glVertexAttribPointer(aUvLoc, 2, GLES20.GL_FLOAT, false, 16, vb)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glDisableVertexAttribArray(aPosLoc)
            GLES20.glDisableVertexAttribArray(aUvLoc)

            if (checkGlError) {
                checkGl("draw(${dstWidth}x${dstHeight})")
            }
        }

        private fun checkGl(op: String) {
            val err = GLES20.glGetError()
            check(err == GLES20.GL_NO_ERROR) {
                "GLES20 error during $op: 0x${Integer.toHexString(err)}"
            }
        }

        private fun compileShader(type: Int, src: String): Int {
            val shader = GLES20.glCreateShader(type)
            check(shader != 0) { "glCreateShader($type) returned 0" }
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
            val compiled = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
            check(compiled[0] != 0) {
                "Shader compile error: ${GLES20.glGetShaderInfoLog(shader)}"
            }
            return shader
        }

        fun releaseGl() {
            if (texId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(texId), 0)
                texId = 0
            }
            if (programId != 0) {
                GLES20.glDeleteProgram(programId)
                programId = 0
            }
        }
    }
}
