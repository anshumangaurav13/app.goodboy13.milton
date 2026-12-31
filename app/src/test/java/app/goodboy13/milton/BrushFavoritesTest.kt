package app.goodboy13.milton

import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.ui.state.BrushFavorites
import app.goodboy13.milton.ui.state.BrushPin
import app.goodboy13.milton.ui.state.PresetFamily.PAINT
import app.goodboy13.milton.ui.state.PresetFamily.SKETCH
import app.goodboy13.milton.ui.state.ToolUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushFavoritesTest {
    private val empty = BrushFavorites.decode(null)
    private val pencil = BrushPin(SKETCH, BrushDefaults.DEFAULT_GRAPHITE_PRESET, false)
    private val paint = BrushPin(PAINT, BrushDefaults.DEFAULT_PAINT_PRESET, false)
    private val custom = BrushPin(SKETCH, "Ink • \"B\" / 筆", true)
    private val other = custom.copy(family = PAINT)

    @Test fun onlyExplicitReplacementCanDisplaceAPin() {
        val full = empty.pin(pencil).pin(paint).pin(custom)
        assertEquals(listOf(pencil, paint, custom), full.pin(other).pins)
        assertEquals(full.pins, full.pin(custom, replace = paint).pins)
        val changed = full.pin(other, replace = paint).move(custom, 0)
        assertEquals(listOf(custom, pencil, other), BrushFavorites.decode(changed.encode()).pins)
        assertEquals(listOf(custom, other), changed.unpin(pencil).pins)
    }

    @Test fun editedPresetsResolveLiveAndDeletedPresetsReleaseTheirSlot() {
        val original = BrushDefaults.GRAPHITE_PRESETS.first().copy(name = custom.name, isCustom = true)
        val updated = original.copy(size = original.size + 10f)
        val tool = ToolUiState(customPresets = listOf(updated), customPaintPresets = listOf(original))
        val favorites = empty.pin(custom).pin(other).pin(pencil)
        assertEquals(updated, custom.resolve(tool))
        assertEquals(original, other.resolve(tool))
        val afterDelete = favorites.available(tool.copy(customPresets = emptyList()))
        assertEquals(listOf(other, pencil, paint), afterDelete.pin(paint).pins)
    }

    @Test fun deletingACustomNamesakeDoesNotSelectTheBuiltInInstead() {
        val tool = ToolUiState()
        val pins = empty.pin(pencil.copy(custom = true)).pin(pencil).pin(paint)
        assertEquals(listOf(pencil, paint), pins.available(tool).pins)
    }

    @Test fun corruptOrDuplicatePreferencesCannotFillTheRail() {
        assertTrue(BrushFavorites.decode("broken").pins.isEmpty())
        val item = empty.pin(pencil).encode().removeSurrounding("[", "]")
        assertEquals(listOf(pencil), BrushFavorites.decode("[null,{},$item,$item]").pins)
    }
}
