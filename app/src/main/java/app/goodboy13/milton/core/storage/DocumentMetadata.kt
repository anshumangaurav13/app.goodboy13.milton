package app.goodboy13.milton.core.storage

import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.layer.LayerGroup
import app.goodboy13.milton.core.symmetry.SymmetryState
import app.goodboy13.milton.core.viewport.CanvasBookmark
import org.json.JSONArray
import org.json.JSONObject

/**
 * Metadata descriptor representing a saved Milton project document.
 */
data class DocumentMetadata(
    var title: String = "Untitled Artwork",
    val version: Int = 1,
    var createdAt: Long = System.currentTimeMillis(),
    var modifiedAt: Long = System.currentTimeMillis(),
    var backgroundColorRgb: Int = PaletteDefaults.CANVAS_BACKGROUND_DEFAULT,
    var viewportPanX: Float = 0f,
    var viewportPanY: Float = 0f,
    var viewportZoom: Float = 0.5f,
    var viewportRotation: Float = 0f,
    var isFlippedHorizontally: Boolean = false,
    var activeLayerId: Long = 1L,
    var projectId: String? = null,
    var hasUnsavedChanges: Boolean = false,
    val layers: MutableList<LayerDescriptor> = mutableListOf(),
    val groups: MutableList<LayerGroup> = mutableListOf(),
    val bookmarks: MutableList<CanvasBookmark> = mutableListOf(),
    var symmetry: SymmetryState = SymmetryState()
) {
    fun toJson(): String {
        val root = JSONObject()
        root.put("title", title)
        root.put("version", version)
        root.put("createdAt", createdAt)
        root.put("modifiedAt", modifiedAt)
        root.put("backgroundColorRgb", backgroundColorRgb)
        root.put("viewportPanX", viewportPanX.toDouble())
        root.put("viewportPanY", viewportPanY.toDouble())
        root.put("viewportZoom", viewportZoom.toDouble())
        root.put("viewportRotation", viewportRotation.toDouble())
        root.put("isFlippedHorizontally", isFlippedHorizontally)
        root.put("activeLayerId", activeLayerId)
        if (projectId != null) {
            root.put("projectId", projectId)
        }
        root.put("hasUnsavedChanges", hasUnsavedChanges)

        val layersArray = JSONArray()
        for (l in layers) {
            val lObj = JSONObject()
            lObj.put("id", l.id)
            lObj.put("name", l.name)
            lObj.put("opacity", l.opacity.toDouble())
            lObj.put("isVisible", l.isVisible)
            lObj.put("isAlphaLocked", l.isAlphaLocked)
            lObj.put("isClippingMask", l.isClippingMask)
            if (l.groupId != null) {
                lObj.put("groupId", l.groupId)
            }
            val tilesArray = JSONArray()
            for ((tx, ty) in l.tiles) {
                val tObj = JSONObject()
                tObj.put("tx", tx)
                tObj.put("ty", ty)
                tilesArray.put(tObj)
            }
            lObj.put("tiles", tilesArray)
            layersArray.put(lObj)
        }
        root.put("layers", layersArray)
        if (groups.isNotEmpty()) {
            val gArray = JSONArray()
            for (g in groups) {
                gArray.put(g.toJson())
            }
            root.put("groups", gArray)
        }
        if (bookmarks.isNotEmpty()) {
            val bmArray = JSONArray()
            for (bm in bookmarks) {
                bmArray.put(bm.sanitized().toJson())
            }
            root.put("bookmarks", bmArray)
        }
        if (symmetry.isActive) {
            root.put("symmetry", symmetry.sanitized().toJson())
        }
        return root.toString(2)
    }

    companion object {
        fun fromJson(jsonStr: String): DocumentMetadata {
            val root = JSONObject(jsonStr)
            val meta = DocumentMetadata(
                title = root.optString("title", "Untitled Artwork"),
                version = root.optInt("version", 1),
                createdAt = root.optLong("createdAt", System.currentTimeMillis()),
                modifiedAt = root.optLong("modifiedAt", System.currentTimeMillis()),
                backgroundColorRgb = root.optInt("backgroundColorRgb", PaletteDefaults.CANVAS_BACKGROUND_DEFAULT),
                viewportPanX = root.optDouble("viewportPanX", 0.0).toFloat(),
                viewportPanY = root.optDouble("viewportPanY", 0.0).toFloat(),
                viewportZoom = root.optDouble("viewportZoom", 0.5).toFloat(),
                viewportRotation = root.optDouble("viewportRotation", 0.0).toFloat(),
                isFlippedHorizontally = root.optBoolean("isFlippedHorizontally", false),
                activeLayerId = root.optLong("activeLayerId", 1L),
                projectId = if (root.has("projectId") && !root.isNull("projectId")) root.getString("projectId") else null,
                hasUnsavedChanges = root.optBoolean("hasUnsavedChanges", false),
                symmetry = SymmetryState.fromJson(root.optJSONObject("symmetry"))
            )

            val layersArray = root.optJSONArray("layers")
            if (layersArray != null) {
                for (i in 0 until layersArray.length()) {
                    val lObj = layersArray.getJSONObject(i)
                    val id = lObj.getLong("id")
                    val name = lObj.getString("name")
                    val opacity = lObj.getDouble("opacity").toFloat()
                    val isVis = lObj.getBoolean("isVisible")
                    val isAlphaLocked = lObj.optBoolean("isAlphaLocked", false)
                    val isClippingMask = lObj.optBoolean("isClippingMask", false)
                    val groupId = if (lObj.has("groupId") && !lObj.isNull("groupId")) lObj.getLong("groupId") else null
                    val tilesList = mutableListOf<Pair<Int, Int>>()
                    val tArr = lObj.optJSONArray("tiles")
                    if (tArr != null) {
                        for (j in 0 until tArr.length()) {
                            val tObj = tArr.getJSONObject(j)
                            tilesList.add(tObj.getInt("tx") to tObj.getInt("ty"))
                        }
                    }
                    meta.layers.add(LayerDescriptor(id, name, opacity, isVis, tilesList, isAlphaLocked, isClippingMask, groupId))
                }
            }
            val gArray = root.optJSONArray("groups")
            if (gArray != null) {
                for (i in 0 until gArray.length()) {
                    val g = LayerGroup.fromJson(gArray.optJSONObject(i)) ?: continue
                    meta.groups.add(g)
                }
            }
            val bmArray = root.optJSONArray("bookmarks")
            if (bmArray != null) {
                for (i in 0 until bmArray.length()) {
                    val obj = bmArray.optJSONObject(i) ?: continue
                    val bm = CanvasBookmark.fromJson(obj) ?: continue
                    if (meta.bookmarks.size < CanvasBookmark.MAX_BOOKMARKS) {
                        meta.bookmarks.add(bm)
                    }
                }
            }
            return meta
        }
    }
}

data class LayerDescriptor(
    val id: Long,
    val name: String,
    val opacity: Float,
    val isVisible: Boolean,
    val tiles: List<Pair<Int, Int>>,
    val isAlphaLocked: Boolean = false,
    val isClippingMask: Boolean = false,
    val groupId: Long? = null
)
