package app.goodboy13.milton.core.layer

import org.json.JSONObject

/**
 * Collapsible layer group carrying shared visibility and opacity multipliers.
 * Layers remain stored in a flat bottom-to-top list with optional [Layer.groupId],
 * preserving exact stacking order and the 16-layer raster cap.
 */
data class LayerGroup(
    val id: Long,
    val name: String,
    val opacity: Float = 1.0f,
    val isVisible: Boolean = true,
    val isCollapsed: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("opacity", opacity.coerceIn(0f, 1f).toDouble())
        .put("isVisible", isVisible)
        .put("isCollapsed", isCollapsed)

    companion object {
        fun fromJson(obj: JSONObject?): LayerGroup? {
            if (obj == null) return null
            val id = obj.optLong("id", 0L)
            if (id <= 0L) return null
            val name = obj.optString("name", "Group").trim().ifEmpty { "Group" }
            val opacity = obj.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f)
            val isVisible = obj.optBoolean("isVisible", true)
            val isCollapsed = obj.optBoolean("isCollapsed", false)
            return LayerGroup(id, name, opacity, isVisible, isCollapsed)
        }
    }
}
