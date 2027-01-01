package app.goodboy13.milton

import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.ui.state.ToolUiState
import app.goodboy13.milton.ui.state.activeStatusToolLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class StatusBarSummaryTest {
    @Test fun sketchAndPaintUseActivePresetWithToolFallback() {
        assertEquals(
            "Soft Graphite",
            activeStatusToolLabel(ToolUiState(brushType = BrushType.PENCIL, activePreset = "Soft Graphite"))
        )
        assertEquals(
            "Sketch",
            activeStatusToolLabel(ToolUiState(brushType = BrushType.PENCIL, activePreset = "   "))
        )
        assertEquals(
            "Flat Wash",
            activeStatusToolLabel(ToolUiState(brushType = BrushType.PAINTBRUSH, activePaintPreset = "Flat Wash"))
        )
        assertEquals(
            "Paint",
            activeStatusToolLabel(ToolUiState(brushType = BrushType.PAINTBRUSH, activePaintPreset = ""))
        )
    }

    @Test fun nonPresetToolsUseToolName() {
        assertEquals("Pen", activeStatusToolLabel(ToolUiState(brushType = BrushType.PEN)))
        assertEquals("Smudge", activeStatusToolLabel(ToolUiState(brushType = BrushType.SMUDGE)))
        assertEquals("Eraser", activeStatusToolLabel(ToolUiState(brushType = BrushType.ERASER)))
        assertEquals("Lasso", activeStatusToolLabel(ToolUiState(brushType = BrushType.LASSO)))
        assertEquals("Liquify", activeStatusToolLabel(ToolUiState(brushType = BrushType.LIQUIFY)))
    }
}
