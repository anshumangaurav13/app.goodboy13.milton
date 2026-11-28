package app.goodboy13.milton.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Single Source of Truth for Milton studio UI colors, surface hierarchy,
 * corner radii, and docked chrome edge modifiers.
 */
object MiltonUiTokens {
    // --- Surface Hierarchy (Neutral Studio Charcoal) ---
    val SurfaceDock = Color(0xF015171C)
    val SurfaceWindow = Color(0xF5181A20)
    val SurfacePopover = Color(0xF7191C23)
    val SurfaceDialog = Color(0xFF1B1E25)
    val SurfaceHeader = Color(0xFF1F232B)
    val SurfaceCard = Color(0xFF21252E)
    val SurfaceCardSelected = Color(0x283B669E)
    val SurfaceControl = Color(0xFF242933)
    val SurfaceInset = Color(0xFF111318)
    val SurfaceZenExit = Color(0xD815171C)

    // --- Borders & Dividers ---
    val BorderSubtle = Color(0x24FFFFFF)
    val BorderDefault = Color(0x36FFFFFF)
    val BorderStrong = Color(0x52FFFFFF)
    val DividerSubtle = Color(0x22FFFFFF)

    // --- Text Hierarchy ---
    val TextPrimary = Color(0xFFF5F7FA)
    val TextSecondary = Color(0xB8FFFFFF)
    val TextMuted = Color(0x78FFFFFF)
    val TextDisabled = Color(0x38FFFFFF)

    // --- Semantic Accents ---
    val AccentPrimary = Color(0xFF64B5F6)
    val AccentPrimarySoft = Color(0xFF90CAF9)
    val AccentPrimaryContainer = Color(0xFF243B5E)
    val AccentCaution = Color(0xFFFFB74D)
    val AccentCautionContainer = Color(0x2EFFB74D)
    val AccentSuccess = Color(0xFF66BB6A)
    val AccentSuccessContainer = Color(0xFF2E7D32)
    val AccentDestructive = Color(0xFFEF6C6C)
    val AccentDestructiveContainer = Color(0x2EE57373)

    // --- Corner Radius Scale ---
    val RadiusDock = 14.dp
    val RadiusWindow = 14.dp
    val RadiusDialog = 16.dp
    val RadiusCard = 10.dp
    val RadiusControl = 8.dp
    val RadiusChip = 6.dp
}

enum class DockedCorner {
    TOP_LEFT,
    TOP_RIGHT,
    LEFT_CENTER
}

/**
 * Draws a crisp hairline border only on the exposed inner edges of screen-docked chrome
 * (skipping edges flush against device screen boundaries).
 */
fun Modifier.dockedEdgeBorder(
    corner: DockedCorner,
    radius: Dp = MiltonUiTokens.RadiusDock,
    color: Color = MiltonUiTokens.BorderDefault,
    strokeWidth: Dp = 1.dp
): Modifier = this.drawBehind {
    val sw = strokeWidth.toPx()
    val r = radius.toPx()
    val w = size.width
    val h = size.height
    val path = Path().apply {
        when (corner) {
            DockedCorner.TOP_LEFT -> {
                moveTo(w - sw / 2f, 0f)
                lineTo(w - sw / 2f, h - r)
                arcTo(
                    rect = Rect(w - 2f * r + sw / 2f, h - 2f * r + sw / 2f, w - sw / 2f, h - sw / 2f),
                    startAngleDegrees = 0f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false
                )
                lineTo(0f, h - sw / 2f)
            }
            DockedCorner.TOP_RIGHT -> {
                moveTo(sw / 2f, 0f)
                lineTo(sw / 2f, h - r)
                arcTo(
                    rect = Rect(sw / 2f, h - 2f * r + sw / 2f, 2f * r - sw / 2f, h - sw / 2f),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false
                )
                lineTo(w, h - sw / 2f)
            }
            DockedCorner.LEFT_CENTER -> {
                moveTo(0f, sw / 2f)
                lineTo(w - r, sw / 2f)
                arcTo(
                    rect = Rect(w - 2f * r + sw / 2f, sw / 2f, w - sw / 2f, 2f * r - sw / 2f),
                    startAngleDegrees = 270f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false
                )
                lineTo(w - sw / 2f, h - r)
                arcTo(
                    rect = Rect(w - 2f * r + sw / 2f, h - 2f * r + sw / 2f, w - sw / 2f, h - sw / 2f),
                    startAngleDegrees = 0f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false
                )
                lineTo(0f, h - sw / 2f)
            }
        }
    }
    drawPath(path = path, color = color, style = Stroke(width = sw))
}
