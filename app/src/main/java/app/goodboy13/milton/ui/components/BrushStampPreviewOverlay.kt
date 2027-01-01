package app.goodboy13.milton.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.ui.state.BrushStampPreviewState
import app.goodboy13.milton.ui.theme.FloatingSurface
import app.goodboy13.milton.ui.theme.MiltonMotion
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.roundToInt

/**
 * Live brush stamp indicator displayed in the center of the canvas whenever the user
 * adjusts Size, Opacity, Hardness, or Flow (from the rail scrubbers, Brush Studio,
 * Ctrl+Alt+Drag, or [ / ] keys). Shows true zoom-scaled stamp diameter, hardness
 * falloff, opacity, and color with dual-tone contrast casing.
 */
@Composable
fun BrushStampPreviewOverlay(
    preview: BrushStampPreviewState,
    tip: BrushTip,
    rotationDegrees: Float,
    flipped: Boolean,
    zoomLevel: Float,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val rawScreenDiameterPx = (preview.sizePx * zoomLevel).coerceAtLeast(1f)
    val rawDiameterDp = with(density) { rawScreenDiameterPx.toDp() }
    val clampedDiameterDp = rawDiameterDp.coerceIn(14.dp, 260.dp)
    val isScaleClamped = rawDiameterDp > 260.dp || rawDiameterDp < 14.dp

    AnimatedVisibility(
        visible = preview.isActive,
        enter = fadeIn(tween(MiltonMotion.MicroDurationMs, easing = MiltonMotion.DecelerateEasing)) +
            scaleIn(initialScale = 0.96f, animationSpec = tween(MiltonMotion.EnterDurationMs, easing = MiltonMotion.DecelerateEasing)),
        exit = fadeOut(tween(80, easing = MiltonMotion.AccelerateEasing)) +
            scaleOut(targetScale = 0.96f, animationSpec = tween(80, easing = MiltonMotion.AccelerateEasing)),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val stamp = rememberTipImage(tip, preview.hardness)
                val smudgeTint = MiltonUiTokens.AccentCoverage
                Box(
                    modifier = Modifier.size(clampedDiameterDp + 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val radius = (clampedDiameterDp.toPx() * 0.5f).coerceAtLeast(4f)
                        val center = Offset(size.width * 0.5f, size.height * 0.5f)
                        val alpha = preview.opacity.coerceIn(0.04f, 1f)
                        val hardness = preview.hardness.coerceIn(0f, 0.98f)
                        val baseColor = Color(preview.colorRgb)

                        when (preview.brushType) {
                            BrushType.SMUDGE -> {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(smudgeTint.copy(alpha = alpha * 0.6f), Color.Transparent),
                                        center = center, radius = radius
                                    ),
                                    radius = radius, center = center
                                )
                                drawCircle(MiltonUiTokens.OverlayDarkCasing, radius, center, style = Stroke(2.6.dp.toPx()))
                                drawCircle(MiltonUiTokens.OverlayLightStroke, radius, center, style = Stroke(1.2.dp.toPx()))
                            }
                            BrushType.ERASER -> {
                                // Negative-space soft fill + dashed dual-tone boundary
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        0.0f to Color.White.copy(alpha = 0.22f * alpha),
                                        (hardness * 0.85f).coerceIn(0.05f, 0.92f) to Color.White.copy(alpha = 0.14f * alpha),
                                        1.0f to Color.Transparent,
                                        center = center,
                                        radius = radius
                                    ),
                                    radius = radius,
                                    center = center
                                )
                                val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()), 0f)
                                drawCircle(
                                    color = MiltonUiTokens.OverlayDarkCasing,
                                    radius = radius,
                                    center = center,
                                    style = Stroke(width = 2.6.dp.toPx(), pathEffect = dash)
                                )
                                drawCircle(
                                    color = MiltonUiTokens.OverlayLightStroke,
                                    radius = radius,
                                    center = center,
                                    style = Stroke(width = 1.2.dp.toPx(), pathEffect = dash)
                                )
                            }
                            else -> {
                                val diameter = (radius * 2f).roundToInt()
                                withTransform({
                                    if (flipped) scale(-1f, 1f, center)
                                    rotate(rotationDegrees, center)
                                }) {
                                    drawImage(
                                        image = stamp,
                                        dstOffset = IntOffset((center.x - radius).roundToInt(), (center.y - radius).roundToInt()),
                                        dstSize = IntSize(diameter, diameter),
                                        colorFilter = ColorFilter.tint(baseColor.copy(alpha = alpha))
                                    )
                                }
                                drawCircle(
                                    color = MiltonUiTokens.OverlayDarkCasing,
                                    radius = radius,
                                    center = center,
                                    style = Stroke(width = 2.4.dp.toPx())
                                )
                                drawCircle(
                                    color = MiltonUiTokens.OverlayLightStroke,
                                    radius = radius,
                                    center = center,
                                    style = Stroke(width = 1.1.dp.toPx())
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Crisp Value Readout
                FloatingSurface(
                    radius = MiltonUiTokens.RadiusControl
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (preview.activeParameter.isNotEmpty()) {
                            val paramColor = when (preview.activeParameter) {
                                "Size" -> MiltonUiTokens.AccentPrimary
                                "Opacity", "Flow", "Strength" -> MiltonUiTokens.AccentCoverage
                                "Hardness" -> MiltonUiTokens.AccentSurface
                                else -> MiltonUiTokens.TextMuted
                            }
                            Text(
                                text = preview.activeParameter.uppercase(),
                                fontSize = MiltonUiTokens.TypeMicro,
                                fontWeight = FontWeight.SemiBold,
                                color = paramColor
                            )
                        }
                        Text(
                            text = "${preview.sizePx.roundToInt()} px",
                            fontFamily = MiltonUiTokens.MonoFontFamily,
                            fontSize = MiltonUiTokens.TypeMono,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                            color = MiltonUiTokens.AccentPrimaryText
                        )
                        Text(
                            text = "·",
                            fontSize = MiltonUiTokens.TypeLabel,
                            color = MiltonUiTokens.TextMuted
                        )
                        Text(
                            text = "${(preview.opacity.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                            fontFamily = MiltonUiTokens.MonoFontFamily,
                            fontSize = MiltonUiTokens.TypeMono,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                            color = MiltonUiTokens.AccentCoverageText
                        )
                        if (isScaleClamped) {
                            Text(
                                text = "(capped)",
                                fontSize = MiltonUiTokens.TypeCaption,
                                color = MiltonUiTokens.TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}
