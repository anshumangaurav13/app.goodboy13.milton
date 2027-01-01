package app.goodboy13.milton.ui.reticle

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.ui.SmudgeHoverState
import app.goodboy13.milton.ui.theme.MiltonUiTokens

/**
 * Matches SmudgePath's clamped world radius `(size * 0.5f).coerceIn(1f, 500f)` scaled to screen pixels.
 */
internal fun computeSmudgeHoverRadiusPx(
    brushSize: Float,
    zoomLevel: Float,
    minRadiusPx: Float = 0f
): Float {
    if (!brushSize.isFinite() || !zoomLevel.isFinite() || zoomLevel <= 0f) return minRadiusPx
    val worldRadius = (brushSize * 0.5f).coerceIn(1f, 500f)
    return maxOf(worldRadius * zoomLevel, minRadiusPx)
}

/**
 * Lightweight hover ring for the Smudge tool:
 * - Translates via graphicsLayer so hover movement does not re-record draw commands.
 * - Uses dual-tone high-contrast casing with no interior fill so underlying paint stays legible.
 */
@Composable
fun SmudgeHoverRingOverlay(
    state: SmudgeHoverState,
    brushSize: Float,
    zoomLevel: Float,
    modifier: Modifier = Modifier
) {
    if (!state.isVisible) return

    val density = LocalDensity.current
    val minRadiusPx = with(density) { 3.dp.toPx() }
    val strokePaddingPx = with(density) { 6.dp.toPx() }
    val radiusPx = computeSmudgeHoverRadiusPx(brushSize, zoomLevel, minRadiusPx)
    val boxSizePx = radiusPx * 2f + strokePaddingPx
    val halfBoxPx = boxSizePx * 0.5f
    val boxSizeDp = with(density) { boxSizePx.toDp() }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .size(boxSizeDp)
                .graphicsLayer {
                    translationX = state.screenX - halfBoxPx
                    translationY = state.screenY - halfBoxPx
                }
        ) {
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            drawCircle(
                color = MiltonUiTokens.OverlayDarkCasing,
                radius = radiusPx,
                center = center,
                style = Stroke(width = 2.4.dp.toPx())
            )
            drawCircle(
                color = MiltonUiTokens.OverlayLightStroke,
                radius = radiusPx,
                center = center,
                style = Stroke(width = 1.1.dp.toPx())
            )
            if (radiusPx >= 10.dp.toPx()) {
                drawCircle(
                    color = MiltonUiTokens.OverlayDarkCasing,
                    radius = 2.2.dp.toPx(),
                    center = center
                )
                drawCircle(
                    color = MiltonUiTokens.OverlayLightStroke,
                    radius = 1.0.dp.toPx(),
                    center = center
                )
            }
        }
    }
}
