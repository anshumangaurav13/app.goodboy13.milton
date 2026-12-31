package app.goodboy13.milton.ui.state

import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.core.constants.GraphitePreset
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

enum class PresetFamily(val tool: BrushType) {
    SKETCH(BrushType.PENCIL), PAINT(BrushType.PAINTBRUSH)
}

/** A reference keeps edited custom presets current without copying their brush parameters. */
data class BrushPin(val family: PresetFamily, val name: String, val custom: Boolean) {
    fun resolve(tool: ToolUiState): GraphitePreset? {
        val presets = when (family) {
            PresetFamily.SKETCH -> if (custom) tool.customPresets else BrushDefaults.GRAPHITE_PRESETS
            PresetFamily.PAINT -> if (custom) tool.customPaintPresets else BrushDefaults.PAINT_PRESETS
        }
        return presets.firstOrNull { it.name == name }
    }
}

class BrushFavorites private constructor(val pins: List<BrushPin>) {
    val full get() = pins.size == LIMIT

    fun pin(brush: BrushPin, replace: BrushPin? = null): BrushFavorites = when {
        brush in pins -> this
        replace in pins -> BrushFavorites(pins.map { if (it == replace) brush else it })
        !full -> BrushFavorites(pins + brush)
        else -> this
    }

    fun unpin(brush: BrushPin) = BrushFavorites(pins - brush)

    fun move(brush: BrushPin, destination: Int): BrushFavorites {
        if (brush !in pins || destination !in pins.indices) return this
        return BrushFavorites(pins.toMutableList().apply {
            remove(brush)
            add(destination, brush)
        })
    }

    fun available(tool: ToolUiState) = BrushFavorites(pins.filter { it.resolve(tool) != null })

    fun encode(): String = JSONArray().apply {
        for (pin in pins) {
            put(JSONObject().put("family", pin.family.name).put("name", pin.name).put("custom", pin.custom))
        }
    }.toString()

    companion object {
        private const val LIMIT = 3

        fun decode(raw: String?): BrushFavorites {
            var result = BrushFavorites(emptyList())
            val array = try {
                JSONArray(raw ?: return result)
            } catch (_: JSONException) {
                return result
            }
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val family = PresetFamily.entries.find { it.name == item.optString("family") } ?: continue
                val name = item.opt("name") as? String ?: continue
                val custom = item.opt("custom") as? Boolean ?: continue
                if (name.isNotBlank()) result = result.pin(BrushPin(family, name, custom))
                if (result.full) break
            }
            return result
        }
    }
}
