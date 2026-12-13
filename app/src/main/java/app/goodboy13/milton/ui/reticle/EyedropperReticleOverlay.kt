package app.goodboy13.milton.ui.reticle

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.ui.EyedropperReticleState
import app.goodboy13.milton.ui.theme.MiltonUiTokens

/**
 * Precision circular eyedropper reticle:
 * - GPU-accelerated translation via graphicsLayer (zero layout thrashing on move/hover)
 * - Dual-tone high-contrast borders legible on both pure white and pure black canvases
 * - Slight upward offset during active touch so fingertip/stylus nib does not occlude the sampled ring
 */
@Composable
fun EyedropperReticleOverlay(
    state: EyedropperReticleState
) {
    if (!state.isVisible) return

    val density = LocalDensity.current
    val reticleSize = 60.dp
    val reticlePx = with(density) { reticleSize.toPx() }
    val halfSizePx = reticlePx * 0.5f
    val touchLiftPx = if (state.isTouching) with(density) { 26.dp.toPx() } else 0f

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .size(reticleSize)
                .graphicsLayer {
                    translationX = state.screenX - halfSizePx
                    translationY = state.screenY - halfSizePx - touchLiftPx
                }
        ) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f

            val ringWidth = if (state.isTouching) 6.dp.toPx() else 5.dp.toPx()
            val ringRadius = if (state.isTouching) 21.dp.toPx() else 18.dp.toPx()

            val outerRadius = ringRadius + ringWidth * 0.5f
            val innerRadius = ringRadius - ringWidth * 0.5f

            // 1. Subtle drop shadow for depth
            drawCircle(
                color = Color(0x48000000),
                radius = outerRadius + 0.5.dp.toPx(),
                center = Offset(cx, cy + 1.dp.toPx()),
                style = Stroke(width = ringWidth + 2.2.dp.toPx())
            )

            // 2. Outer dark casing
            drawCircle(
                color = Color(0x88000000),
                radius = outerRadius,
                center = Offset(cx, cy),
                style = Stroke(width = 1.2.dp.toPx())
            )

            // 3. Sampled color ring
            drawCircle(
                color = Color(state.color),
                radius = ringRadius,
                center = Offset(cx, cy),
                style = Stroke(width = ringWidth)
            )

            // 4. Inner dark casing
            drawCircle(
                color = Color(0x88000000),
                radius = innerRadius,
                center = Offset(cx, cy),
                style = Stroke(width = 1.2.dp.toPx())
            )

            // 5. Crisp inner & outer light rims for dark backgrounds
            drawCircle(
                color = Color(0x66FFFFFF),
                radius = outerRadius + 0.6.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 0.8.dp.toPx())
            )
            drawCircle(
                color = Color(0x66FFFFFF),
                radius = innerRadius - 0.6.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 0.8.dp.toPx())
            )

            // 6. Center crosshair (+)
            val plusArm = 5.5.dp.toPx()
            val plusWidth = 1.2.dp.toPx()

            drawLine(
                color = MiltonUiTokens.OverlayDarkCasing,
                start = Offset(cx - plusArm - 0.5.dp.toPx(), cy),
                end = Offset(cx + plusArm + 0.5.dp.toPx(), cy),
                strokeWidth = plusWidth + 1.4.dp.toPx()
            )
            drawLine(
                color = MiltonUiTokens.OverlayDarkCasing,
                start = Offset(cx, cy - plusArm - 0.5.dp.toPx()),
                end = Offset(cx, cy + plusArm + 0.5.dp.toPx()),
                strokeWidth = plusWidth + 1.4.dp.toPx()
            )
            drawLine(
                color = MiltonUiTokens.OverlayLightStroke,
                start = Offset(cx - plusArm, cy),
                end = Offset(cx + plusArm, cy),
                strokeWidth = plusWidth
            )
            drawLine(
                color = MiltonUiTokens.OverlayLightStroke,
                start = Offset(cx, cy - plusArm),
                end = Offset(cx, cy + plusArm),
                strokeWidth = plusWidth
            )
        }
    }
}
