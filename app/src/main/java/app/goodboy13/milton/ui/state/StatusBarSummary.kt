package app.goodboy13.milton.ui.state

import app.goodboy13.milton.core.brush.BrushType

/**
 * Resolves the compact status-bar label for the active drawing tool:
 * Sketch and Paint show their active preset name; other tools fall back to their tool name.
 */
fun activeStatusToolLabel(tool: ToolUiState): String = when (tool.brushType) {
    BrushType.PENCIL -> tool.activePreset.trim().ifEmpty { BrushType.PENCIL.displayName }
    BrushType.PAINTBRUSH -> tool.activePaintPreset.trim().ifEmpty { BrushType.PAINTBRUSH.displayName }
    else -> tool.brushType.displayName
}
