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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Hardware-accelerated H.264 MP4 exporter using Android API 26+ [MediaCodec], [MediaMuxer],
 * and a standalone EGL14 input surface for crisp scaling, Fit/Crop framing, and BT.709 color.
 */
object TimelapseVideoExporter {

    private const val TAG = "TimelapseVideoExporter"
    private const val MIME_AVC = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val TIMEOUT_US = 10_000L
    private const val MAX_IN_FLIGHT_FRAMES = 4
    private const val MAX_BACKPRESSURE_WAIT_ATTEMPTS = 12
    private const val MAX_EOS_ATTEMPTS = 600 // Up to 6s drain for slow/4K hardware encoders
    private const val COPY_BUFFER_BYTES = 64 * 1024

    data class CodecLimits(
        val maxWidth: Int,
        val maxHeight: Int,
        val widthAlignment: Int,
        val heightAlignment: Int
    )

    fun queryAvcLimits(): CodecLimits {
        return try {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val candidates = list.codecInfos.filter { ci ->
                ci.isEncoder && ci.supportedTypes.any { it.equals(MIME_AVC, ignoreCase = true) }
            }
            // Prefer hardware-accelerated encoders so queried caps match createEncoderByType.
            val info = candidates.firstOrNull { ci ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ci.isHardwareAccelerated
                } else {
                    !ci.name.startsWith("OMX.google.", ignoreCase = true)
                }
            } ?: candidates.firstOrNull()
            val caps = info?.getCapabilitiesForType(MIME_AVC)?.videoCapabilities
            if (caps != null) {
                CodecLimits(
                    maxWidth = caps.supportedWidths.upper.coerceAtMost(4096),
                    maxHeight = caps.supportedHeights.upper.coerceAtMost(4096),
                    widthAlignment = caps.widthAlignment.coerceAtLeast(2),
                    heightAlignment = caps.heightAlignment.coerceAtLeast(2)
                )
            } else {
                CodecLimits(3840, 2160, 2, 2)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to query AVC codec capabilities, using conservative caps", e)
            CodecLimits(3840, 2160, 2, 2)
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

        val limits = queryAvcLimits()
        val align = maxOf(limits.widthAlignment, limits.heightAlignment, 2)
        val (outW, outH) = TimelapseMath.computeExportDimensions(
            captureRect = captureRect,
            config = config,
            maxCodecWidth = limits.maxWidth,
            maxCodecHeight = limits.maxHeight,
            alignment = align
        )
        val fps = config.fps.coerceIn(1, 120)
        val bitrate = TimelapseMath.computeBitrateBps(outW, outH, fps, config.videoQuality)
        val schedule = TimelapseMath.computeFrameSchedule(frameFiles.size, config)
        if (schedule.isEmpty()) {
            return Result.failure(IllegalStateException("Empty export schedule"))
        }

        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var trackIndex = -1
        var eglState: EglInputSurface? = null
        var quadRenderer: VideoFrameQuadRenderer? = null

        try {
            codec = MediaCodec.createEncoderByType(MIME_AVC)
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
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val bufferInfo = MediaCodec.BufferInfo()

            val bgR = Color.red(backgroundColorRgb) / 255f
            val bgG = Color.green(backgroundColorRgb) / 255f
            val bgB = Color.blue(backgroundColorRgb) / 255f

            var lastDecodedIdx = -1
            var lastSrcW = captureRect.width
            var lastSrcH = captureRect.height
            var writtenFrames = 0
            val frameDurationNs = 1_000_000_000L / fps.toLong()

            // Double-buffered Bitmap reuse + 1-frame lookahead decode overlaps CPU JPEG decode
            // with GPU texture upload & hardware MediaCodec encoding.
            val reusableBitmaps = arrayOfNulls<Bitmap>(2)
            var activeBitmapSlot = 0

            // Build deduplicated sequence of unique source frame indices to prefetch cleanly.
            val uniqueSrcIndices = ArrayList<Int>(schedule.size)
            for (idx in schedule) {
                if (uniqueSrcIndices.isEmpty() || uniqueSrcIndices.last() != idx) {
                    uniqueSrcIndices.add(idx)
                }
            }
            var nextUniquePos = 0

            try {
                coroutineScope {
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
                                    IllegalStateException("Failed to decode frame ${frameFiles[srcIdx].name}")
                                )
                            reusableBitmaps[currentSlot] = decoded
                            lastSrcW = decoded.width
                            lastSrcH = decoded.height
                            quadRenderer.uploadBitmap(decoded)
                            lastDecodedIdx = srcIdx

                            // Kick off decode for the next unique frame into the alternate slot while we draw/encode.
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
                            bgB = bgB
                        )
                        eglState.setPresentationTime(outIdx.toLong() * frameDurationNs)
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
                            initialWrittenFrames = writtenFrames
                        )
                        trackIndex = muxState.trackIndex
                        muxerStarted = muxState.muxerStarted
                        writtenFrames = muxState.writtenFrames

                        onProgress(outIdx + 1, schedule.size)
                    }
                    Result.success(Unit)
                }.onFailure { err ->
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
                initialWrittenFrames = writtenFrames
            )
            trackIndex = finalState.trackIndex
            muxerStarted = finalState.muxerStarted
            writtenFrames = finalState.writtenFrames

            if (writtenFrames < schedule.size) {
                Log.w(TAG, "Encoder dropped frames: wrote $writtenFrames/${schedule.size} (src=${frameFiles.size}, fps=$fps, ${outW}x${outH})")
            } else {
                Log.i(TAG, "Exported $writtenFrames/${schedule.size} frames (src=${frameFiles.size}, fps=$fps, ${outW}x${outH})")
            }

            if (!muxerStarted || outputFile.length() == 0L) {
                outputFile.delete()
                return Result.failure(IllegalStateException("Encoder produced an empty MP4"))
            }

            return Result.success(outputFile)
        } catch (e: kotlinx.coroutines.CancellationException) {
            outputFile.delete()
            return Result.failure(e)
        } catch (e: Throwable) {
            Log.e(TAG, "Timelapse MP4 export failed", e)
            outputFile.delete()
            return Result.failure(e)
        } finally {
            try { quadRenderer?.releaseGl() } catch (_: Throwable) {}
            try { eglState?.release() } catch (_: Throwable) {}
            try { codec?.stop() } catch (_: Throwable) {}
            try { codec?.release() } catch (_: Throwable) {}
            if (muxerStarted) {
                try { muxer?.stop() } catch (_: Throwable) {}
            }
            try { muxer?.release() } catch (_: Throwable) {}
        }
    }

    private fun decodeWithReuse(file: File, reuseCandidate: Bitmap?): Bitmap? {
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
        val writtenFrames: Int
    )

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        initialTrackIndex: Int,
        initialMuxerStarted: Boolean,
        submittedFrames: Int,
        initialWrittenFrames: Int
    ): DrainResult {
        var trackIndex = initialTrackIndex
        var muxerStarted = initialMuxerStarted
        var writtenFrames = initialWrittenFrames
        var idleAttempts = 0

        while (true) {
            val status = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
            when {
                status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (endOfStream) {
                        idleAttempts++
                        if (idleAttempts > MAX_EOS_ATTEMPTS) {
                            Log.w(TAG, "EOS drain timed out after $idleAttempts attempts (wrote $writtenFrames/$submittedFrames)")
                            break
                        }
                    } else if (muxerStarted && (submittedFrames - writtenFrames) >= MAX_IN_FLIGHT_FRAMES) {
                        // Back-pressure the EGL surface producer so BufferQueue cannot drop input frames.
                        idleAttempts++
                        if (idleAttempts > MAX_BACKPRESSURE_WAIT_ATTEMPTS) break
                    } else {
                        break
                    }
                }
                status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (muxerStarted) {
                        throw IllegalStateException("MediaCodec output format changed twice")
                    }
                    trackIndex = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                }
                status < 0 -> {
                    // Ignore unknown transient statuses.
                }
                else -> {
                    idleAttempts = 0
                    val encodedData = codec.getOutputBuffer(status)
                        ?: throw IllegalStateException("Null encoder output buffer $status")
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        bufferInfo.size = 0
                    }
                    if (bufferInfo.size != 0) {
                        if (!muxerStarted) {
                            throw IllegalStateException("Muxer has not started before encoded sample")
                        }
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                        writtenFrames++
                    }
                    codec.releaseOutputBuffer(status, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
        return DrainResult(trackIndex, muxerStarted, writtenFrames)
    }

    /**
     * Copies an exported MP4 into Android public `Movies/Milton` so it appears in Gallery/Photos.
     */
    fun saveToPublicMovies(context: Context, videoFile: File, filename: String): Uri? {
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
                resolver.openOutputStream(uri)?.use { out ->
                    videoFile.inputStream().use { it.copyTo(out, COPY_BUFFER_BYTES) }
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
     */
    private class EglInputSurface(private val surface: Surface) {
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

        fun makeCurrent() {
            check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                "eglMakeCurrent failed"
            }
        }

        fun swapBuffers() {
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        }

        fun setPresentationTime(ns: Long) {
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ns)
        }

        fun release() {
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
            GLES20.glAttachShader(programId, vShader)
            GLES20.glAttachShader(programId, fShader)
            GLES20.glLinkProgram(programId)
            GLES20.glDeleteShader(vShader)
            GLES20.glDeleteShader(fShader)

            aPosLoc = GLES20.glGetAttribLocation(programId, "aPos")
            aUvLoc = GLES20.glGetAttribLocation(programId, "aUv")
            uTexLoc = GLES20.glGetUniformLocation(programId, "uTex")

            val texs = IntArray(1)
            GLES20.glGenTextures(1, texs, 0)
            texId = texs[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            vertexBuffer = ByteBuffer.allocateDirect(vertexData.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
        }

        fun uploadBitmap(bitmap: android.graphics.Bitmap) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            if (bitmap.width == texWidth && bitmap.height == texHeight) {
                GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bitmap)
            } else {
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
                texWidth = bitmap.width
                texHeight = bitmap.height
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
            bgB: Float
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
        }

        private fun compileShader(type: Int, src: String): Int {
            val shader = GLES20.glCreateShader(type)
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
