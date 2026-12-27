package app.goodboy13.milton.core.timelapse

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Persisted metadata for one project's isolated timelapse session (never bundled in .milton).
 */
data class TimelapseManifest(
    val captureRect: CaptureRectPx,
    val surfaceWidth: Int,
    val surfaceHeight: Int,
    val quality: TimelapseFrameQuality,
    val frameCount: Int,
    val diskSizeBytes: Long,
    val lastFrameHash: Long?,
    val isStopped: Boolean,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun toJson(): String {
        val obj = JSONObject()
        obj.put("version", 1)
        obj.put("left", captureRect.left)
        obj.put("top", captureRect.top)
        obj.put("width", captureRect.width)
        obj.put("height", captureRect.height)
        obj.put("surfaceWidth", surfaceWidth)
        obj.put("surfaceHeight", surfaceHeight)
        obj.put("quality", quality.name)
        obj.put("frameCount", frameCount)
        obj.put("diskSizeBytes", diskSizeBytes)
        if (lastFrameHash != null) {
            obj.put("lastFrameHash", lastFrameHash)
        }
        obj.put("isStopped", isStopped)
        obj.put("updatedAtMs", updatedAtMs)
        return obj.toString(2)
    }

    companion object {
        fun fromJson(json: String): TimelapseManifest? {
            return try {
                val obj = JSONObject(json)
                val qualityName = obj.optString("quality", TimelapseFrameQuality.HIGH.name)
                val quality = TimelapseFrameQuality.entries.find { it.name == qualityName }
                    ?: TimelapseFrameQuality.HIGH
                TimelapseManifest(
                    captureRect = CaptureRectPx(
                        left = obj.getInt("left"),
                        top = obj.getInt("top"),
                        width = obj.getInt("width"),
                        height = obj.getInt("height")
                    ),
                    surfaceWidth = obj.getInt("surfaceWidth"),
                    surfaceHeight = obj.getInt("surfaceHeight"),
                    quality = quality,
                    frameCount = obj.optInt("frameCount", 0),
                    diskSizeBytes = obj.optLong("diskSizeBytes", 0L),
                    lastFrameHash = if (obj.has("lastFrameHash") && !obj.isNull("lastFrameHash")) {
                        obj.getLong("lastFrameHash")
                    } else {
                        null
                    },
                    isStopped = obj.optBoolean("isStopped", false),
                    updatedAtMs = obj.optLong("updatedAtMs", 0L)
                )
            } catch (e: Exception) {
                Log.w("TimelapseStore", "Failed to parse timelapse manifest", e)
                null
            }
        }
    }
}

/**
 * Disk repository for discrete timelapse JPEG frames stored under `filesDir/timelapse/<projectKey>/`.
 * Completely isolated from `projects/` and `.milton` archives.
 */
class TimelapseStore(private val rootDir: File) {

    constructor(context: Context) : this(File(context.applicationContext.filesDir, ROOT_DIR_NAME))

    init {
        rootDir.mkdirs()
    }

    companion object {
        private const val TAG = "TimelapseStore"
        private const val ROOT_DIR_NAME = "timelapse"
        private const val FRAMES_DIR_NAME = "frames"
        private const val MANIFEST_FILE_NAME = "manifest.json"
        const val AUTOSAVE_KEY = "__autosave__"
    }

    private fun sanitizeKey(projectKey: String): String {
        val cleaned = projectKey.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return cleaned.ifEmpty { AUTOSAVE_KEY }
    }

    fun projectDir(projectKey: String): File = File(rootDir, sanitizeKey(projectKey))

    fun framesDir(projectKey: String): File = File(projectDir(projectKey), FRAMES_DIR_NAME)

    private fun manifestFile(projectKey: String): File = File(projectDir(projectKey), MANIFEST_FILE_NAME)

    data class FrameIndexSnapshot(
        val nextIndex: Int,
        val count: Int,
        val diskSizeBytes: Long
    )

    fun loadFrameIndex(projectKey: String): FrameIndexSnapshot {
        val actualFrames = listFrameFiles(projectKey)
        if (actualFrames.isEmpty()) {
            return FrameIndexSnapshot(nextIndex = 1, count = 0, diskSizeBytes = 0L)
        }
        var maxIdx = actualFrames.size
        var totalBytes = 0L
        for (file in actualFrames) {
            totalBytes += file.length()
            val idx = file.nameWithoutExtension.toIntOrNull()
            if (idx != null && idx > maxIdx) maxIdx = idx
        }
        return FrameIndexSnapshot(
            nextIndex = maxIdx + 1,
            count = actualFrames.size,
            diskSizeBytes = totalBytes
        )
    }

    fun loadManifest(projectKey: String): TimelapseManifest? {
        val mf = manifestFile(projectKey)
        if (!mf.exists()) return null
        val parsed = TimelapseManifest.fromJson(mf.readText()) ?: return null
        val snapshot = loadFrameIndex(projectKey)
        if (snapshot.count == 0) {
            return null
        }
        return parsed.copy(
            frameCount = snapshot.count,
            diskSizeBytes = snapshot.diskSizeBytes
        )
    }

    fun saveManifest(projectKey: String, manifest: TimelapseManifest) {
        val dir = projectDir(projectKey).apply { mkdirs() }
        val tmp = File(dir, "$MANIFEST_FILE_NAME.tmp")
        val target = File(dir, MANIFEST_FILE_NAME)
        tmp.writeText(manifest.toJson())
        if (!tmp.renameTo(target)) {
            target.writeText(manifest.toJson())
            tmp.delete()
        }
    }

    fun createFrameFile(projectKey: String, index1Based: Int): File {
        val fDir = framesDir(projectKey).apply { mkdirs() }
        val name = String.format(Locale.US, "%06d.jpg", index1Based)
        return File(fDir, name)
    }

    fun listFrameFiles(projectKey: String): List<File> {
        val fDir = framesDir(projectKey)
        if (!fDir.exists() || !fDir.isDirectory) return emptyList()
        return fDir.listFiles { file ->
            file.isFile && file.name.endsWith(".jpg", ignoreCase = true)
        }?.sortedBy { it.name } ?: emptyList()
    }

    fun clearProjectData(projectKey: String): Boolean {
        val dir = projectDir(projectKey)
        if (!dir.exists()) return true
        return dir.deleteRecursively()
    }

    /**
     * Moves unsaved draft timelapse frames to a newly saved library project ID so continuity is preserved.
     */
    fun promoteAutosaveToProject(newProjectId: String) {
        val src = projectDir(AUTOSAVE_KEY)
        if (!src.exists()) return
        val dst = projectDir(newProjectId)
        if (dst.absolutePath == src.absolutePath) return
        if (dst.exists()) {
            dst.deleteRecursively()
        }
        if (!src.renameTo(dst)) {
            try {
                src.copyRecursively(dst, overwrite = true)
                src.deleteRecursively()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to promote autosave timelapse to $newProjectId", e)
            }
        }
    }
}
