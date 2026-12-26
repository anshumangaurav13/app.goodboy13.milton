package app.goodboy13.milton

import app.goodboy13.milton.core.timelapse.CaptureRectPx
import app.goodboy13.milton.core.timelapse.TimelapseFrameQuality
import app.goodboy13.milton.core.timelapse.TimelapseManifest
import app.goodboy13.milton.core.timelapse.TimelapseRecorder
import app.goodboy13.milton.core.timelapse.TimelapseState
import app.goodboy13.milton.core.timelapse.TimelapseStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
}
