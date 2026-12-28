package app.goodboy13.milton

import app.goodboy13.milton.core.timelapse.CaptureRectPx
import app.goodboy13.milton.core.timelapse.TimelapseExportConfig
import app.goodboy13.milton.core.timelapse.TimelapseFrameQuality
import app.goodboy13.milton.core.timelapse.TimelapseManifest
import app.goodboy13.milton.core.timelapse.TimelapsePauseReason
import app.goodboy13.milton.core.timelapse.TimelapseRecorder
import app.goodboy13.milton.core.timelapse.TimelapseState
import app.goodboy13.milton.core.timelapse.TimelapseStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TimelapseIsolationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun seedProject(store: TimelapseStore, key: String, frameCount: Int, markerByte: Byte) {
        val rect = CaptureRectPx(0, 0, 128, 128)
        var total = 0L
        for (i in 1..frameCount) {
            val f = store.createFrameFile(key, i)
            f.writeBytes(ByteArray(32) { (markerByte + i).toByte() })
            total += f.length()
        }
        store.saveManifest(
            key,
            TimelapseManifest(
                captureRect = rect,
                surfaceWidth = 1280,
                surfaceHeight = 800,
                quality = TimelapseFrameQuality.HIGH,
                frameCount = frameCount,
                diskSizeBytes = total,
                lastFrameHash = markerByte.toLong(),
                isStopped = false
            )
        )
    }

    @Test
    fun newBlankProjectClearsAutosaveWithoutTouchingSavedProjects() = runBlocking {
        val store = TimelapseStore(tempFolder.newFolder("tl_root_1"))
        seedProject(store, "proj_saved", frameCount = 2, markerByte = 1)
        seedProject(store, TimelapseStore.AUTOSAVE_KEY, frameCount = 3, markerByte = 10)

        val recorder = TimelapseRecorder(
            store = store,
            onRequestCapture = {},
            onFlushPendingPbo = {},
            onCancelPendingGlCapture = {}
        )
        try {
            recorder.initializeForProject(enabled = true, projectKey = null, surfaceW = 1280, surfaceH = 800)
            assertTrue(recorder.state.value is TimelapseState.Paused)

            // Discard & New clears only __autosave__, never proj_saved.
            recorder.onProjectChanged(newProjectId = null, clearAutosaveFirst = true)
            assertTrue(recorder.state.value is TimelapseState.IdleEmpty)
            assertNull(store.loadManifest(TimelapseStore.AUTOSAVE_KEY))
            assertEquals(2, store.listFrameFiles("proj_saved").size)
        } finally {
            recorder.release()
        }
    }

    @Test
    fun promoteThenNewProjectKeepsSavedFramesIsolated() = runBlocking {
        val store = TimelapseStore(tempFolder.newFolder("tl_root_2"))
        seedProject(store, TimelapseStore.AUTOSAVE_KEY, frameCount = 4, markerByte = 42)

        val recorder = TimelapseRecorder(
            store = store,
            onRequestCapture = {},
            onFlushPendingPbo = {},
            onCancelPendingGlCapture = {}
        )
        try {
            recorder.initializeForProject(enabled = true, projectKey = null, surfaceW = 1280, surfaceH = 800)
            recorder.promoteAutosaveToProject("proj_a")
            assertEquals("proj_a", recorder.currentProjectKey)

            recorder.onProjectChanged(newProjectId = null, clearAutosaveFirst = true)
            assertEquals(TimelapseStore.AUTOSAVE_KEY, recorder.currentProjectKey)
            assertTrue(recorder.state.value is TimelapseState.IdleEmpty)

            val savedA = store.loadManifest("proj_a")
            assertNotNull(savedA)
            assertEquals(4, savedA!!.frameCount)
            assertEquals(0, store.listFrameFiles(TimelapseStore.AUTOSAVE_KEY).size)
        } finally {
            recorder.release()
        }
    }

    @Test
    fun deleteActiveProjectRemovesDataAndResetsToAutosave() = runBlocking {
        val store = TimelapseStore(tempFolder.newFolder("tl_root_3"))
        seedProject(store, "proj_a", frameCount = 3, markerByte = 5)
        seedProject(store, "proj_b", frameCount = 2, markerByte = 9)

        val recorder = TimelapseRecorder(
            store = store,
            onRequestCapture = {},
            onFlushPendingPbo = {},
            onCancelPendingGlCapture = {}
        )
        try {
            recorder.initializeForProject(enabled = true, projectKey = "proj_a", surfaceW = 1280, surfaceH = 800)
            recorder.deleteProjectData("proj_a")
            assertEquals(TimelapseStore.AUTOSAVE_KEY, recorder.currentProjectKey)
            assertTrue(recorder.state.value is TimelapseState.IdleEmpty)
            assertNull(store.loadManifest("proj_a"))
            assertEquals(2, store.listFrameFiles("proj_b").size)
        } finally {
            recorder.release()
        }
    }

    @Test
    fun switchingBetweenSavedProjectsIsolatesStateAndFiles() = runBlocking {
        val store = TimelapseStore(tempFolder.newFolder("tl_root_4"))
        seedProject(store, "proj_a", frameCount = 5, markerByte = 2)
        seedProject(store, "proj_b", frameCount = 1, markerByte = 7)

        val recorder = TimelapseRecorder(
            store = store,
            onRequestCapture = {},
            onFlushPendingPbo = {},
            onCancelPendingGlCapture = {}
        )
        try {
            recorder.initializeForProject(enabled = true, projectKey = "proj_a", surfaceW = 1280, surfaceH = 800)
            assertEquals(5, (recorder.state.value as TimelapseState.Paused).frameCount)

            recorder.onProjectChanged("proj_b")
            assertEquals("proj_b", recorder.currentProjectKey)
            assertEquals(1, (recorder.state.value as TimelapseState.Paused).frameCount)

            recorder.onProjectChanged("proj_a")
            assertEquals(5, (recorder.state.value as TimelapseState.Paused).frameCount)
            assertEquals(1, store.listFrameFiles("proj_b").size)
        } finally {
            recorder.release()
        }
    }

    @Test
    fun moveAreaKeepsLockedSizeAndSupportsCancelAndConfirm() = runBlocking {
        val store = TimelapseStore(tempFolder.newFolder("tl_root_5"))
        seedProject(store, "proj_move", frameCount = 2, markerByte = 3)

        val recorder = TimelapseRecorder(
            store = store,
            onRequestCapture = {},
            onFlushPendingPbo = {},
            onCancelPendingGlCapture = {}
        )
        try {
            // Start in split-screen-like width (800x800), then expand to full screen (1920x1200).
            recorder.initializeForProject(enabled = true, projectKey = "proj_move", surfaceW = 800, surfaceH = 800)
            recorder.onSurfaceSizeChanged(1920, 1200)

            assertTrue(recorder.beginMoveArea())
            assertTrue(recorder.state.value is TimelapseState.MovingArea)
            recorder.updateMovePosition(left = 500, top = 400)
            val moving = recorder.state.value as TimelapseState.MovingArea
            assertEquals(128, moving.draftRect.width)
            assertEquals(128, moving.draftRect.height)
            assertEquals(500, moving.draftRect.left)
            assertEquals(400, moving.draftRect.top)

            // Cancel restores original coordinates.
            recorder.cancelMoveArea()
            val afterCancel = recorder.state.value as TimelapseState.Paused
            assertEquals(0, afterCancel.captureRect.left)
            assertEquals(0, afterCancel.captureRect.top)

            // Confirm persists new coordinates and updates surface bounds while preserving pixel dimensions.
            assertTrue(recorder.beginMoveArea())
            recorder.updateMovePosition(left = 600, top = 300)
            recorder.confirmMoveArea()
            recorder.awaitPendingEncodes()

            val afterConfirm = recorder.state.value as TimelapseState.Paused
            assertEquals(600, afterConfirm.captureRect.left)
            assertEquals(300, afterConfirm.captureRect.top)
            assertEquals(128, afterConfirm.captureRect.width)
            assertEquals(128, afterConfirm.captureRect.height)
            assertEquals(1920, afterConfirm.surfaceWidth)
            assertEquals(1200, afterConfirm.surfaceHeight)

            val saved = store.loadManifest("proj_move")
            assertNotNull(saved)
            assertEquals(600, saved!!.captureRect.left)
            assertEquals(300, saved.captureRect.top)
        } finally {
            recorder.release()
        }
    }

    @Test
    fun resumeIfAppPausedResumesOnlyAppPausedState() = runBlocking {
        val store = TimelapseStore(tempFolder.newFolder("tl_root_lifecycle"))
        var captureRequests = 0
        val recorder = TimelapseRecorder(
            store = store,
            onRequestCapture = { captureRequests++ },
            onFlushPendingPbo = {},
            onCancelPendingGlCapture = {}
        )
        try {
            recorder.initializeForProject(enabled = true, projectKey = "proj_lc", surfaceW = 1280, surfaceH = 800)
            recorder.start(TimelapseFrameQuality.HIGH)
            assertTrue(recorder.state.value is TimelapseState.Recording)
            val afterStart = captureRequests

            // Activity pause -> resume auto-resumes Recording and requests a fresh capture.
            recorder.pause(TimelapsePauseReason.APP_PAUSED)
            assertEquals(TimelapsePauseReason.APP_PAUSED, (recorder.state.value as TimelapseState.Paused).reason)
            recorder.resumeIfAppPaused()
            assertTrue(recorder.state.value is TimelapseState.Recording)
            assertEquals(afterStart + 1, captureRequests)

            // Manual user pause must NOT be overridden by lifecycle resume.
            recorder.pause(TimelapsePauseReason.USER_PAUSED)
            recorder.resumeIfAppPaused()
            assertEquals(TimelapsePauseReason.USER_PAUSED, (recorder.state.value as TimelapseState.Paused).reason)

            // If the window shrank while APP_PAUSED so the locked box no longer fits, stay paused with SCREEN_SIZE_CHANGED.
            recorder.resume()
            recorder.pause(TimelapsePauseReason.APP_PAUSED)
            val rect = (recorder.state.value as TimelapseState.Paused).captureRect
            recorder.onSurfaceSizeChanged(rect.width - 10, rect.height - 10)
            recorder.resumeIfAppPaused()
            assertEquals(TimelapsePauseReason.SCREEN_SIZE_CHANGED, (recorder.state.value as TimelapseState.Paused).reason)
        } finally {
            recorder.release()
        }
    }

    @Test
    fun loadFrameIndexAvoidsOverwritingAfterGap() {
        val store = TimelapseStore(tempFolder.newFolder("tl_root_idx"))
        val f1 = store.createFrameFile("proj_gap", 1).apply { writeBytes(ByteArray(10)) }
        val f5 = store.createFrameFile("proj_gap", 5).apply { writeBytes(ByteArray(25)) }

        val idx = store.loadFrameIndex("proj_gap")
        assertEquals(2, idx.count)
        assertEquals(6, idx.nextIndex)
        assertEquals(f1.length() + f5.length(), idx.diskSizeBytes)
    }

    @Test
    fun submitCapturedPixelsRecyclesBufferWhenQueueFull() = runBlocking {
        val store = TimelapseStore(tempFolder.newFolder("tl_root_pool"))
        var recycled = 0
        val recorder = TimelapseRecorder(
            store = store,
            onRequestCapture = {},
            onFlushPendingPbo = {},
            onCancelPendingGlCapture = {},
            onRecycleBuffer = { recycled++ }
        )
        try {
            recorder.initializeForProject(enabled = true, projectKey = "proj_pool", surfaceW = 128, surfaceH = 128)
            recorder.start(TimelapseFrameQuality.HIGH)
            // Submit a burst of frames; every submitted buffer must eventually be recycled (whether encoded or dropped).
            val burst = 12
            repeat(burst) { i ->
                val bytes = ByteArray(64 * 64 * 4) { i.toByte() }
                recorder.submitCapturedPixels(
                    app.goodboy13.milton.core.timelapse.CapturedFramePixels(
                        width = 64,
                        height = 64,
                        rgbaBytes = bytes,
                        surfaceWidth = 128,
                        surfaceHeight = 128
                    )
                )
            }
            recorder.awaitPendingEncodes()
            assertEquals(burst, recycled)
        } finally {
            recorder.release()
        }
    }

    @Test
    fun exportWithNoFramesResumesRecordingAndClearsInFlight() = runBlocking {
        val store = TimelapseStore(tempFolder.newFolder("tl_root_empty_export"))
        val recorder = TimelapseRecorder(
            store = store,
            onRequestCapture = {},
            onFlushPendingPbo = {},
            onCancelPendingGlCapture = {},
            mainDispatcher = Dispatchers.Unconfined
        )
        try {
            recorder.initializeForProject(enabled = true, projectKey = "proj_empty", surfaceW = 1280, surfaceH = 800)
            recorder.start(TimelapseFrameQuality.HIGH)
            assertTrue(recorder.state.value is TimelapseState.Recording)

            val errorReceived = CompletableDeferred<String>()
            recorder.exportToMp4(
                config = TimelapseExportConfig(),
                backgroundColorRgb = 0xFFFFFF,
                outputFile = tempFolder.newFile("empty.mp4"),
                onSuccess = { errorReceived.complete("unexpected success") },
                onError = { errorReceived.complete(it) }
            )

            assertEquals("No frames recorded yet", withTimeout(3000L) { errorReceived.await() })
            assertTrue(recorder.state.value is TimelapseState.Recording)
            assertFalse(TimelapseRecorder.isExportInFlight())
        } finally {
            recorder.release()
        }
    }
}
