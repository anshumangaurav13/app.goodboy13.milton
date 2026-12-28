package app.goodboy13.milton.core.timelapse

import android.graphics.Bitmap
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Coordinates the explicit [TimelapseState] state machine, debounced action triggers,
 * background JPEG encoding queue, duplicate-frame hash suppression, and disk persistence.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TimelapseRecorder(
    private val store: TimelapseStore,
    private val onRequestCapture: (CaptureRectPx) -> Unit,
    private val onFlushPendingPbo: () -> Unit,
    private val onCancelPendingGlCapture: () -> Unit,
    private val onRecycleBuffer: (ByteArray) -> Unit = {},
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main
) {
    companion object {
        private const val TAG = "TimelapseRecorder"
        private const val DEFAULT_DEBOUNCE_MS = 280L
        private const val MAX_QUEUED_FRAMES = 8

        // Process-scoped export supervisor so Activity minimize/recreation never kills an MP4 export.
        private val exportScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val exportStartLock = Any()
        private val globalActiveExportJob = AtomicReference<Job?>(null)

        fun isExportInFlight(): Boolean = globalActiveExportJob.get()?.isActive == true

        fun cancelActiveExport() {
            globalActiveExportJob.getAndSet(null)?.cancel()
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val debounceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow<TimelapseState>(TimelapseState.Off)
    val state: StateFlow<TimelapseState> = _state.asStateFlow()

    @Volatile
    var currentProjectKey: String = TimelapseStore.AUTOSAVE_KEY
        private set

    @Volatile
    private var lastSurfaceWidth: Int = 1920
    @Volatile
    private var lastSurfaceHeight: Int = 1200
    @Volatile
    private var isEnabledInMenu: Boolean = false

    // Accessed strictly on the single-threaded encodeChannel actor so cross-project frames never mix hashes or indices.
    private val lastFrameHashByProject = mutableMapOf<String, Long?>()
    private val frameIndexByProject = mutableMapOf<String, TimelapseStore.FrameIndexSnapshot>()
    private var reusableEncodeBitmap: Bitmap? = null
    private val projectGeneration = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private var debounceJob: Job? = null
    private val encodeChannel = Channel<EncodeMessage>(capacity = Channel.UNLIMITED)
    private val isReleased = AtomicBoolean(false)

    private sealed interface EncodeMessage {
        data class Frame(
            val projectKey: String,
            val generation: Long,
            val pixels: CapturedFramePixels,
            val quality: TimelapseFrameQuality,
            val captureRect: CaptureRectPx,
            val isInitialFrame: Boolean,
            val isStoppedSnapshot: Boolean
        ) : EncodeMessage

        data class PersistManifest(
            val projectKey: String,
            val generation: Long,
            val captureRect: CaptureRectPx,
            val surfaceWidth: Int,
            val surfaceHeight: Int,
            val quality: TimelapseFrameQuality,
            val frameCount: Int,
            val diskSizeBytes: Long,
            val isStopped: Boolean
        ) : EncodeMessage

        data class Clear(
            val projectKey: String,
            val done: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        ) : EncodeMessage

        data class Promote(
            val fromKey: String,
            val newProjectId: String,
            val done: kotlinx.coroutines.CompletableDeferred<Unit>
        ) : EncodeMessage

        data class Barrier(val done: kotlinx.coroutines.CompletableDeferred<Unit>) : EncodeMessage
    }

    init {
        scope.launch {
            try {
                for (msg in encodeChannel) {
                    when (msg) {
                        is EncodeMessage.Frame -> encodeAndPersistFrame(msg)
                        is EncodeMessage.PersistManifest -> persistManifestOnActor(msg)
                        is EncodeMessage.Clear -> {
                            store.clearProjectData(msg.projectKey)
                            lastFrameHashByProject.remove(msg.projectKey)
                            frameIndexByProject.remove(msg.projectKey)
                            msg.done?.complete(Unit)
                        }
                        is EncodeMessage.Promote -> {
                            if (msg.fromKey == TimelapseStore.AUTOSAVE_KEY && msg.newProjectId.isNotBlank()) {
                                store.promoteAutosaveToProject(msg.newProjectId)
                                val movedHash = lastFrameHashByProject.remove(msg.fromKey)
                                if (movedHash != null) {
                                    lastFrameHashByProject[msg.newProjectId] = movedHash
                                }
                                val movedIdx = frameIndexByProject.remove(msg.fromKey)
                                if (movedIdx != null) {
                                    frameIndexByProject[msg.newProjectId] = movedIdx
                                }
                            }
                            msg.done.complete(Unit)
                        }
                        is EncodeMessage.Barrier -> msg.done.complete(Unit)
                    }
                }
            } finally {
                reusableEncodeBitmap?.recycle()
                reusableEncodeBitmap = null
            }
        }
    }

    private fun currentGeneration(projectKey: String): Long = projectGeneration[projectKey] ?: 0L

    private fun bumpGeneration(projectKey: String): Long {
        val next = (projectGeneration[projectKey] ?: 0L) + 1L
        projectGeneration[projectKey] = next
        return next
    }

    private val pendingQueueCount = java.util.concurrent.atomic.AtomicInteger(0)

    fun getLastSurfaceSize(): Pair<Int, Int> = lastSurfaceWidth to lastSurfaceHeight

    fun initializeForProject(enabled: Boolean, projectKey: String?, surfaceW: Int, surfaceH: Int) {
        isEnabledInMenu = enabled
        if (surfaceW > 1 && surfaceH > 1) {
            lastSurfaceWidth = surfaceW
            lastSurfaceHeight = surfaceH
        }
        currentProjectKey = projectKey?.takeIf { it.isNotBlank() } ?: TimelapseStore.AUTOSAVE_KEY
        if (!enabled) {
            _state.value = TimelapseState.Off
            return
        }
        restoreStateForCurrentProject()
    }

    private fun restoreStateForCurrentProject() {
        val key = currentProjectKey
        val manifest = store.loadManifest(key)
        if (manifest == null) {
            lastFrameHashByProject.remove(key)
            _state.value = TimelapseState.IdleEmpty(
                captureRect = CaptureRectPx.defaultForSurface(lastSurfaceWidth, lastSurfaceHeight),
                isAdjustingArea = false
            )
            return
        }

        lastFrameHashByProject[key] = manifest.lastFrameHash
        _state.value = if (manifest.isStopped) {
            TimelapseState.Stopped(
                captureRect = manifest.captureRect,
                surfaceWidth = manifest.surfaceWidth,
                surfaceHeight = manifest.surfaceHeight,
                quality = manifest.quality,
                frameCount = manifest.frameCount,
                diskSizeBytes = manifest.diskSizeBytes
            )
        } else {
            // Always restore active sessions as Paused so user explicitly resumes.
            val reason = if (lastSurfaceWidth > 1 && lastSurfaceHeight > 1 &&
                !manifest.captureRect.fitsWithin(lastSurfaceWidth, lastSurfaceHeight)
            ) {
                TimelapsePauseReason.SCREEN_SIZE_CHANGED
            } else {
                TimelapsePauseReason.USER_PAUSED
            }
            TimelapseState.Paused(
                captureRect = manifest.captureRect,
                surfaceWidth = manifest.surfaceWidth,
                surfaceHeight = manifest.surfaceHeight,
                quality = manifest.quality,
                frameCount = manifest.frameCount,
                diskSizeBytes = manifest.diskSizeBytes,
                reason = reason
            )
        }
    }

    fun setEnabled(enabled: Boolean) {
        if (isEnabledInMenu == enabled) return
        isEnabledInMenu = enabled
        if (!enabled) {
            debounceJob?.cancel()
            onCancelPendingGlCapture()
            if (_state.value is TimelapseState.MovingArea) {
                cancelMoveArea()
            }
            if (_state.value is TimelapseState.Recording) {
                pause(TimelapsePauseReason.DISABLED_IN_MENU)
            }
            _state.value = TimelapseState.Off
        } else {
            restoreStateForCurrentProject()
        }
    }

    fun onSurfaceSizeChanged(width: Int, height: Int) {
        if (width <= 1 || height <= 1) return
        val changed = width != lastSurfaceWidth || height != lastSurfaceHeight
        lastSurfaceWidth = width
        lastSurfaceHeight = height
        if (!changed) return

        when (val cur = _state.value) {
            is TimelapseState.IdleEmpty -> {
                _state.value = cur.copy(
                    captureRect = cur.captureRect.clampedTo(width, height)
                )
            }
            is TimelapseState.Recording -> {
                if (!cur.captureRect.fitsWithin(width, height)) {
                    pause(TimelapsePauseReason.SCREEN_SIZE_CHANGED)
                }
            }
            is TimelapseState.Paused -> {
                if (cur.reason == TimelapsePauseReason.SCREEN_SIZE_CHANGED &&
                    cur.captureRect.fitsWithin(width, height)
                ) {
                    _state.value = cur.copy(
                        surfaceWidth = width,
                        surfaceHeight = height,
                        reason = TimelapsePauseReason.USER_PAUSED
                    )
                }
            }
            is TimelapseState.MovingArea -> {
                if (cur.draftRect.width <= width && cur.draftRect.height <= height) {
                    _state.value = cur.copy(draftRect = cur.draftRect.clampedTo(width, height))
                } else {
                    cancelMoveArea()
                }
            }
            else -> {}
        }
    }

    fun setAdjustingArea(adjusting: Boolean) {
        val cur = _state.value
        if (cur is TimelapseState.IdleEmpty) {
            _state.value = cur.copy(isAdjustingArea = adjusting)
        }
    }

    fun updateCaptureRect(rect: CaptureRectPx) {
        val cur = _state.value
        if (cur !is TimelapseState.IdleEmpty) return
        _state.value = cur.copy(captureRect = rect.clampedTo(lastSurfaceWidth, lastSurfaceHeight))
    }

    /**
     * Enters locked-size reposition mode (no resizing) so the frame can be moved after split-screen/resize.
     */
    fun beginMoveArea(): Boolean {
        val cur = _state.value
        val wasRecording = cur is TimelapseState.Recording
        val baseState = when (cur) {
            is TimelapseState.Recording -> {
                pause(TimelapsePauseReason.USER_PAUSED)
                _state.value
            }
            is TimelapseState.Paused,
            is TimelapseState.Stopped -> cur
            else -> return false
        }
        val original = baseState.activeCaptureRect ?: return false
        if (original.width > lastSurfaceWidth || original.height > lastSurfaceHeight) {
            if (wasRecording) {
                // Keep paused if the locked frame cannot physically fit on the current window.
                return false
            }
            return false
        }
        val clampedDraft = original.clampedTo(lastSurfaceWidth, lastSurfaceHeight)
        _state.value = TimelapseState.MovingArea(
            previousState = baseState,
            originalRect = original,
            draftRect = clampedDraft,
            resumeAfterMove = wasRecording
        )
        return true
    }

    /**
     * Moves the draft capture rectangle while strictly preserving its locked width and height.
     */
    fun updateMovePosition(left: Int, top: Int) {
        val cur = _state.value
        if (cur !is TimelapseState.MovingArea) return
        val moved = CaptureRectPx(
            left = left,
            top = top,
            width = cur.originalRect.width,
            height = cur.originalRect.height
        ).clampedTo(lastSurfaceWidth, lastSurfaceHeight)
        _state.value = cur.copy(draftRect = moved)
    }

    fun confirmMoveArea() {
        val cur = _state.value
        if (cur !is TimelapseState.MovingArea) return
        val lockedRect = CaptureRectPx(
            left = cur.draftRect.left,
            top = cur.draftRect.top,
            width = cur.originalRect.width,
            height = cur.originalRect.height
        ).clampedTo(lastSurfaceWidth, lastSurfaceHeight)

        val updated = when (val prev = cur.previousState) {
            is TimelapseState.Paused -> {
                if (cur.resumeAfterMove && lockedRect.fitsWithin(lastSurfaceWidth, lastSurfaceHeight)) {
                    TimelapseState.Recording(
                        captureRect = lockedRect,
                        surfaceWidth = lastSurfaceWidth,
                        surfaceHeight = lastSurfaceHeight,
                        quality = prev.quality,
                        frameCount = prev.frameCount,
                        diskSizeBytes = prev.diskSizeBytes
                    )
                } else {
                    prev.copy(
                        captureRect = lockedRect,
                        surfaceWidth = lastSurfaceWidth,
                        surfaceHeight = lastSurfaceHeight,
                        reason = if (prev.reason == TimelapsePauseReason.SCREEN_SIZE_CHANGED &&
                            lockedRect.fitsWithin(lastSurfaceWidth, lastSurfaceHeight)
                        ) TimelapsePauseReason.USER_PAUSED else prev.reason
                    )
                }
            }
            is TimelapseState.Stopped -> prev.copy(
                captureRect = lockedRect,
                surfaceWidth = lastSurfaceWidth,
                surfaceHeight = lastSurfaceHeight
            )
            else -> cur.previousState
        }
        _state.value = updated
        persistManifestFromState(updated)
        if (updated is TimelapseState.Recording) {
            onRequestCapture(lockedRect)
        }
    }

    fun cancelMoveArea() {
        val cur = _state.value
        if (cur !is TimelapseState.MovingArea) return
        val restored = when (val prev = cur.previousState) {
            is TimelapseState.Paused -> {
                if (cur.resumeAfterMove && prev.captureRect.fitsWithin(lastSurfaceWidth, lastSurfaceHeight)) {
                    TimelapseState.Recording(
                        captureRect = prev.captureRect,
                        surfaceWidth = prev.surfaceWidth,
                        surfaceHeight = prev.surfaceHeight,
                        quality = prev.quality,
                        frameCount = prev.frameCount,
                        diskSizeBytes = prev.diskSizeBytes
                    )
                } else {
                    prev
                }
            }
            else -> prev
        }
        _state.value = restored
    }

    fun start(
        quality: TimelapseFrameQuality,
        replaceExisting: Boolean = false
    ) {
        val cur = _state.value
        val rect = when (cur) {
            is TimelapseState.IdleEmpty -> cur.captureRect.clampedTo(lastSurfaceWidth, lastSurfaceHeight)
            is TimelapseState.Stopped -> cur.captureRect.clampedTo(lastSurfaceWidth, lastSurfaceHeight)
            is TimelapseState.Paused -> cur.captureRect.clampedTo(lastSurfaceWidth, lastSurfaceHeight)
            else -> return
        }

        val key = currentProjectKey
        if (replaceExisting || cur is TimelapseState.Stopped || cur is TimelapseState.Paused) {
            debounceJob?.cancel()
            onCancelPendingGlCapture()
            bumpGeneration(key)
            encodeChannel.trySend(EncodeMessage.Clear(key))
        }

        val recording = TimelapseState.Recording(
            captureRect = rect,
            surfaceWidth = lastSurfaceWidth,
            surfaceHeight = lastSurfaceHeight,
            quality = quality,
            frameCount = 0,
            diskSizeBytes = 0L
        )
        _state.value = recording
        persistManifestFromState(recording)

        // Capture opening frame immediately
        onRequestCapture(rect)
    }

    fun pause(reason: TimelapsePauseReason = TimelapsePauseReason.USER_PAUSED) {
        debounceJob?.cancel()
        val cur = _state.value
        if (cur !is TimelapseState.Recording) return

        // Harvest any in-flight GPU PBO so the last stroke is not stranded while paused.
        onFlushPendingPbo()
        onCancelPendingGlCapture()

        val paused = TimelapseState.Paused(
            captureRect = cur.captureRect,
            surfaceWidth = cur.surfaceWidth,
            surfaceHeight = cur.surfaceHeight,
            quality = cur.quality,
            frameCount = cur.frameCount,
            diskSizeBytes = cur.diskSizeBytes,
            reason = reason
        )
        _state.value = paused
        persistManifestFromState(paused)
    }

    fun resume() {
        val cur = _state.value
        if (cur !is TimelapseState.Paused) return
        if (!cur.captureRect.fitsWithin(lastSurfaceWidth, lastSurfaceHeight)) {
            _state.value = cur.copy(reason = TimelapsePauseReason.SCREEN_SIZE_CHANGED)
            return
        }

        val recording = TimelapseState.Recording(
            captureRect = cur.captureRect,
            surfaceWidth = lastSurfaceWidth,
            surfaceHeight = lastSurfaceHeight,
            quality = cur.quality,
            frameCount = cur.frameCount,
            diskSizeBytes = cur.diskSizeBytes
        )
        _state.value = recording
        persistManifestFromState(recording)
        // Capture post-resume state in case anything changed while paused.
        onRequestCapture(cur.captureRect)
    }

    /**
     * Automatically resumes recording only when it was paused by an Activity lifecycle pause
     * (never overrides manual user pause, stop, project switch, or resize pause).
     */
    fun resumeIfAppPaused() {
        val cur = _state.value
        if (cur is TimelapseState.Paused && cur.reason == TimelapsePauseReason.APP_PAUSED) {
            Log.i(TAG, "Auto-resuming timelapse after APP_PAUSED (frames=${cur.frameCount})")
            resume()
        }
    }

    fun stop() {
        debounceJob?.cancel()
        val cur = _state.value
        val stopped = when (cur) {
            is TimelapseState.Recording -> {
                onFlushPendingPbo()
                onCancelPendingGlCapture()
                TimelapseState.Stopped(
                    captureRect = cur.captureRect,
                    surfaceWidth = cur.surfaceWidth,
                    surfaceHeight = cur.surfaceHeight,
                    quality = cur.quality,
                    frameCount = cur.frameCount,
                    diskSizeBytes = cur.diskSizeBytes
                )
            }
            is TimelapseState.Paused -> {
                onFlushPendingPbo()
                onCancelPendingGlCapture()
                TimelapseState.Stopped(
                    captureRect = cur.captureRect,
                    surfaceWidth = cur.surfaceWidth,
                    surfaceHeight = cur.surfaceHeight,
                    quality = cur.quality,
                    frameCount = cur.frameCount,
                    diskSizeBytes = cur.diskSizeBytes
                )
            }
            else -> return
        }

        if (stopped.frameCount <= 0) {
            // Nothing recorded — return cleanly to unlocked IdleEmpty.
            val key = currentProjectKey
            bumpGeneration(key)
            encodeChannel.trySend(EncodeMessage.Clear(key))
            _state.value = TimelapseState.IdleEmpty(
                captureRect = stopped.captureRect.clampedTo(lastSurfaceWidth, lastSurfaceHeight),
                isAdjustingArea = false
            )
            return
        }

        _state.value = stopped
        persistManifestFromState(stopped)
    }

    fun clear() {
        debounceJob?.cancel()
        onCancelPendingGlCapture()
        val rect = _state.value.activeCaptureRect
            ?: CaptureRectPx.defaultForSurface(lastSurfaceWidth, lastSurfaceHeight)
        val key = currentProjectKey
        bumpGeneration(key)
        encodeChannel.trySend(EncodeMessage.Clear(key))
        _state.value = TimelapseState.IdleEmpty(
            captureRect = rect.clampedTo(lastSurfaceWidth, lastSurfaceHeight),
            isAdjustingArea = false
        )
    }

    /**
     * Triggers a frame capture on the next settled multi-buffered GL frame (no debounce).
     */
    fun notifyActionSettled() {
        val cur = _state.value
        if (cur is TimelapseState.Recording) {
            debounceJob?.cancel()
            onRequestCapture(cur.captureRect)
        }
    }

    /**
     * Coalesces continuous interactions (pan/zoom/rotate/layer opacity drag) into one frame after idle settle.
     */
    fun notifyDebouncedAction(delayMs: Long = DEFAULT_DEBOUNCE_MS) {
        val cur = _state.value
        if (cur !is TimelapseState.Recording) return
        debounceJob?.cancel()
        debounceJob = debounceScope.launch {
            delay(delayMs)
            val latest = _state.value
            if (latest is TimelapseState.Recording) {
                onRequestCapture(latest.captureRect)
            }
        }
    }

    /**
     * Receives captured top-down RGBA bytes harvested from the GL thread PBO.
     * Immediately enqueues onto the single-threaded background IO encoder.
     */
    fun submitCapturedPixels(pixels: CapturedFramePixels) {
        val cur = _state.value
        val quality = when (cur) {
            is TimelapseState.Recording -> cur.quality
            is TimelapseState.Paused -> cur.quality
            is TimelapseState.Stopped -> cur.quality
            else -> return
        }
        val captureRect = cur.activeCaptureRect ?: return
        val isInitial = cur.recordedFrameCount == 0

        if (pendingQueueCount.get() >= MAX_QUEUED_FRAMES) {
            Log.w(TAG, "Timelapse encode queue full; dropping frame to protect memory")
            onRecycleBuffer(pixels.rgbaBytes)
            return
        }
        pendingQueueCount.incrementAndGet()
        val projectKey = currentProjectKey
        val gen = currentGeneration(projectKey)
        val job = EncodeMessage.Frame(
            projectKey = projectKey,
            generation = gen,
            pixels = pixels,
            quality = quality,
            captureRect = captureRect,
            isInitialFrame = isInitial,
            isStoppedSnapshot = cur is TimelapseState.Stopped
        )
        if (!encodeChannel.trySend(job).isSuccess) {
            pendingQueueCount.decrementAndGet()
            onRecycleBuffer(pixels.rgbaBytes)
        }
    }

    suspend fun awaitPendingEncodes() {
        if (isReleased.get()) return
        val deferred = kotlinx.coroutines.CompletableDeferred<Unit>()
        if (encodeChannel.trySend(EncodeMessage.Barrier(deferred)).isSuccess) {
            deferred.await()
        }
    }

    private fun obtainReusableBitmap(width: Int, height: Int): Bitmap? {
        val existing = reusableEncodeBitmap
        if (existing != null && !existing.isRecycled && existing.width == width && existing.height == height) {
            return existing
        }
        existing?.recycle()
        val created: Bitmap? = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        reusableEncodeBitmap = created
        return created
    }

    private fun encodeAndPersistFrame(job: EncodeMessage.Frame) {
        val px = job.pixels
        try {
            // Drop stale frames queued before a Clear / Start New / Delete on the same project.
            if (job.generation != currentGeneration(job.projectKey)) {
                return
            }

            val expectedBytes = px.width * px.height * 4
            if (px.rgbaBytes.size < expectedBytes) return

            val hash = TimelapseMath.computeFrameHash(px.rgbaBytes, expectedBytes)
            val prevHash = lastFrameHashByProject[job.projectKey]
            if (!job.isInitialFrame && prevHash != null && hash == prevHash) {
                return
            }

            val bitmap = try {
                val bmp = obtainReusableBitmap(px.width, px.height) ?: return
                val buf = ByteBuffer.wrap(px.rgbaBytes, 0, expectedBytes)
                buf.position(0)
                bmp.copyPixelsFromBuffer(buf)
                // Pixels are now copied into the native Bitmap; return RGBA buffer immediately.
                bmp
            } catch (e: Exception) {
                Log.e(TAG, "Failed to copy timelapse pixels to bitmap", e)
                return
            }

            try {
                val currentIdx = frameIndexByProject.getOrPut(job.projectKey) {
                    store.loadFrameIndex(job.projectKey)
                }
                val nextIndex = currentIdx.nextIndex
                val outFile = store.createFrameFile(job.projectKey, nextIndex)
                val tmpFile = File(outFile.parentFile, "${outFile.name}.tmp")

                FileOutputStream(tmpFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, job.quality.jpegQuality, out)
                }
                if (!tmpFile.renameTo(outFile)) {
                    tmpFile.copyTo(outFile, overwrite = true)
                    tmpFile.delete()
                }

                val addedBytes = outFile.length()
                val updatedCount = currentIdx.count + 1
                val updatedBytes = currentIdx.diskSizeBytes + addedBytes
                frameIndexByProject[job.projectKey] = TimelapseStore.FrameIndexSnapshot(
                    nextIndex = nextIndex + 1,
                    count = updatedCount,
                    diskSizeBytes = updatedBytes
                )
                lastFrameHashByProject[job.projectKey] = hash

                store.saveManifest(
                    job.projectKey,
                    TimelapseManifest(
                        captureRect = job.captureRect,
                        surfaceWidth = px.surfaceWidth,
                        surfaceHeight = px.surfaceHeight,
                        quality = job.quality,
                        frameCount = updatedCount,
                        diskSizeBytes = updatedBytes,
                        lastFrameHash = hash,
                        isStopped = job.isStoppedSnapshot
                    )
                )
                if (job.projectKey == currentProjectKey && job.generation == currentGeneration(job.projectKey)) {
                    updateFrameStatsOnState(updatedCount, updatedBytes)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to encode/write timelapse JPEG frame", e)
            }
        } finally {
            onRecycleBuffer(px.rgbaBytes)
            pendingQueueCount.decrementAndGet()
        }
    }

    private fun persistManifestOnActor(msg: EncodeMessage.PersistManifest) {
        if (msg.generation != currentGeneration(msg.projectKey)) return
        if (msg.frameCount <= 0 && msg.isStopped) return
        val existingHash = lastFrameHashByProject[msg.projectKey]
        store.saveManifest(
            msg.projectKey,
            TimelapseManifest(
                captureRect = msg.captureRect,
                surfaceWidth = msg.surfaceWidth,
                surfaceHeight = msg.surfaceHeight,
                quality = msg.quality,
                frameCount = msg.frameCount,
                diskSizeBytes = msg.diskSizeBytes,
                lastFrameHash = existingHash,
                isStopped = msg.isStopped
            )
        )
    }

    private fun updateFrameStatsOnState(frameCount: Int, diskBytes: Long) {
        when (val cur = _state.value) {
            is TimelapseState.Recording -> {
                _state.value = cur.copy(frameCount = frameCount, diskSizeBytes = diskBytes)
            }
            is TimelapseState.Paused -> {
                _state.value = cur.copy(frameCount = frameCount, diskSizeBytes = diskBytes)
            }
            is TimelapseState.Stopped -> {
                _state.value = cur.copy(frameCount = frameCount, diskSizeBytes = diskBytes)
            }
            is TimelapseState.Exporting -> {
                _state.value = cur.copy(frameCount = frameCount, diskSizeBytes = diskBytes)
            }
            else -> {}
        }
    }

    private fun persistManifestFromState(st: TimelapseState) {
        val (rect, sw, sh, q, count, bytes, stopped) = when (st) {
            is TimelapseState.Recording -> ManifestTuple(st.captureRect, st.surfaceWidth, st.surfaceHeight, st.quality, st.frameCount, st.diskSizeBytes, false)
            is TimelapseState.Paused -> ManifestTuple(st.captureRect, st.surfaceWidth, st.surfaceHeight, st.quality, st.frameCount, st.diskSizeBytes, false)
            is TimelapseState.Stopped -> ManifestTuple(st.captureRect, st.surfaceWidth, st.surfaceHeight, st.quality, st.frameCount, st.diskSizeBytes, true)
            else -> return
        }
        val key = currentProjectKey
        encodeChannel.trySend(
            EncodeMessage.PersistManifest(
                projectKey = key,
                generation = currentGeneration(key),
                captureRect = rect,
                surfaceWidth = sw,
                surfaceHeight = sh,
                quality = q,
                frameCount = count,
                diskSizeBytes = bytes,
                isStopped = stopped
            )
        )
    }

    private data class ManifestTuple(
        val rect: CaptureRectPx,
        val sw: Int,
        val sh: Int,
        val q: TimelapseFrameQuality,
        val count: Int,
        val bytes: Long,
        val stopped: Boolean
    )

    suspend fun onProjectChanged(newProjectId: String?, clearAutosaveFirst: Boolean = false) {
        debounceJob?.cancel()
        if (_state.value is TimelapseState.MovingArea) {
            cancelMoveArea()
        }
        if (_state.value is TimelapseState.Recording) {
            pause(TimelapsePauseReason.PROJECT_SWITCHED)
        } else {
            onFlushPendingPbo()
            onCancelPendingGlCapture()
        }
        // Finish all queued work for the previous project before switching keys or restoring hashes.
        awaitPendingEncodes()

        val nextKey = newProjectId?.takeIf { it.isNotBlank() } ?: TimelapseStore.AUTOSAVE_KEY
        if (clearAutosaveFirst && nextKey == TimelapseStore.AUTOSAVE_KEY) {
            bumpGeneration(TimelapseStore.AUTOSAVE_KEY)
            val cleared = kotlinx.coroutines.CompletableDeferred<Unit>()
            encodeChannel.trySend(EncodeMessage.Clear(TimelapseStore.AUTOSAVE_KEY, cleared))
            cleared.await()
        }
        currentProjectKey = nextKey
        if (isEnabledInMenu) {
            restoreStateForCurrentProject()
        }
    }

    suspend fun promoteAutosaveToProject(newProjectId: String) {
        if (currentProjectKey == TimelapseStore.AUTOSAVE_KEY && newProjectId.isNotBlank()) {
            onFlushPendingPbo()
            val done = kotlinx.coroutines.CompletableDeferred<Unit>()
            if (encodeChannel.trySend(EncodeMessage.Promote(TimelapseStore.AUTOSAVE_KEY, newProjectId, done)).isSuccess) {
                done.await()
            }
            currentProjectKey = newProjectId
        }
    }

    suspend fun deleteProjectData(projectId: String) {
        val isDeletingActive = currentProjectKey == projectId
        if (isDeletingActive) {
            debounceJob?.cancel()
            onCancelPendingGlCapture()
        }
        bumpGeneration(projectId)
        val cleared = kotlinx.coroutines.CompletableDeferred<Unit>()
        if (encodeChannel.trySend(EncodeMessage.Clear(projectId, cleared)).isSuccess) {
            cleared.await()
        }
        if (isDeletingActive) {
            // ProjectCatalogRepository clears activeProjectId when deleting the active project.
            currentProjectKey = TimelapseStore.AUTOSAVE_KEY
            if (isEnabledInMenu) {
                restoreStateForCurrentProject()
            }
        }
    }

    fun listCurrentFrames(): List<File> = store.listFrameFiles(currentProjectKey)

    fun exportToMp4(
        config: TimelapseExportConfig,
        backgroundColorRgb: Int,
        outputFile: File,
        onPostProcessFile: ((File) -> Unit)? = null,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> },
        onSuccess: (File) -> Unit,
        onError: (String) -> Unit,
        onCancelled: () -> Unit = {}
    ) {
        val previousBeforeExport: TimelapseState
        val captureRect: CaptureRectPx
        val projectKey: String
        val storeRef = store

        synchronized(exportStartLock) {
            val cur = _state.value
            if (cur is TimelapseState.Exporting || globalActiveExportJob.get()?.isActive == true) {
                onError("An export is already in progress")
                return
            }

            previousBeforeExport = if (cur is TimelapseState.Recording) {
                pause(TimelapsePauseReason.EXPORTING)
                _state.value
            } else {
                cur
            }

            captureRect = previousBeforeExport.activeCaptureRect ?: run {
                onError("No timelapse area configured")
                return
            }

            projectKey = currentProjectKey
            _state.value = TimelapseState.Exporting(
                previousState = previousBeforeExport,
                currentFrame = 0,
                totalFrames = 0,
                captureRect = captureRect,
                frameCount = previousBeforeExport.recordedFrameCount,
                diskSizeBytes = previousBeforeExport.recordedDiskBytes
            )
        }

        lateinit var launchedJob: Job
        launchedJob = exportScope.launch(start = CoroutineStart.LAZY) {
            var exportResult: Result<File>? = null
            var restoredFrameCount = previousBeforeExport.recordedFrameCount
            var restoredDiskBytes = previousBeforeExport.recordedDiskBytes
            try {
                // Ensure any in-flight GPU PBO frames finish encoding before reading disk frames.
                onFlushPendingPbo()
                awaitPendingEncodes()
                val frames = storeRef.listFrameFiles(projectKey)
                if (frames.isEmpty()) {
                    exportResult = Result.failure(IllegalStateException("No frames recorded yet"))
                    return@launch
                }

                val schedule = TimelapseMath.computeFrameSchedule(frames.size, config)
                val totalDiskBytes = frames.sumOf { it.length() }
                restoredFrameCount = frames.size
                restoredDiskBytes = totalDiskBytes
                _state.value = TimelapseState.Exporting(
                    previousState = previousBeforeExport,
                    currentFrame = 0,
                    totalFrames = schedule.size,
                    captureRect = captureRect,
                    frameCount = frames.size,
                    diskSizeBytes = totalDiskBytes
                )

                val result = TimelapseVideoExporter.export(
                    frameFiles = frames,
                    captureRect = captureRect,
                    config = config,
                    backgroundColorRgb = backgroundColorRgb,
                    outputFile = outputFile,
                    onProgress = { done, total ->
                        val curExp = _state.value
                        if (curExp is TimelapseState.Exporting) {
                            _state.value = curExp.copy(currentFrame = done, totalFrames = total)
                        }
                        onProgress(done, total)
                    }
                )
                exportResult = result

                if (result.isSuccess && onPostProcessFile != null) {
                    try {
                        onPostProcessFile(result.getOrThrow())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Post-export processing failed", e)
                    }
                }
            } catch (e: CancellationException) {
                exportResult = Result.failure(e)
            } catch (e: Throwable) {
                Log.e(TAG, "Unexpected timelapse export error", e)
                exportResult = Result.failure(e)
            } finally {
                globalActiveExportJob.compareAndSet(launchedJob, null)
                val finalResult = exportResult ?: Result.failure(CancellationException("Export cancelled"))
                withContext(NonCancellable + mainDispatcher) {
                    val restored = restoreStateAfterExport(
                        previousBeforeExport = previousBeforeExport,
                        frameCount = restoredFrameCount,
                        diskSizeBytes = restoredDiskBytes,
                        surfaceWidth = lastSurfaceWidth,
                        surfaceHeight = lastSurfaceHeight
                    )
                    _state.value = restored
                    if (restored is TimelapseState.Recording && !isReleased.get()) {
                        persistManifestFromState(restored)
                    }
                    finalResult.fold(
                        onSuccess = { onSuccess(it) },
                        onFailure = { err ->
                            if (err is CancellationException) {
                                onCancelled()
                            } else {
                                onError(err.message ?: "Export failed")
                            }
                        }
                    )
                }
            }
        }
        synchronized(exportStartLock) {
            globalActiveExportJob.set(launchedJob)
        }
        launchedJob.start()
    }

    private fun restoreStateAfterExport(
        previousBeforeExport: TimelapseState,
        frameCount: Int,
        diskSizeBytes: Long,
        surfaceWidth: Int,
        surfaceHeight: Int
    ): TimelapseState {
        return when (previousBeforeExport) {
            is TimelapseState.Paused -> {
                if (previousBeforeExport.reason == TimelapsePauseReason.EXPORTING) {
                    if (previousBeforeExport.captureRect.fitsWithin(surfaceWidth, surfaceHeight)) {
                        TimelapseState.Recording(
                            captureRect = previousBeforeExport.captureRect,
                            surfaceWidth = surfaceWidth,
                            surfaceHeight = surfaceHeight,
                            quality = previousBeforeExport.quality,
                            frameCount = frameCount,
                            diskSizeBytes = diskSizeBytes
                        )
                    } else {
                        previousBeforeExport.copy(
                            frameCount = frameCount,
                            diskSizeBytes = diskSizeBytes,
                            reason = TimelapsePauseReason.SCREEN_SIZE_CHANGED
                        )
                    }
                } else {
                    previousBeforeExport
                }
            }
            else -> previousBeforeExport
        }
    }

    fun cancelExport() {
        cancelActiveExport()
    }

    fun release() {
        if (isReleased.compareAndSet(false, true)) {
            debounceJob?.cancel()
            encodeChannel.close()
            debounceScope.cancel()
            scope.cancel()
        }
    }
}
