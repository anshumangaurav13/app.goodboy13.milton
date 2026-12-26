package app.goodboy13.milton.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.core.model.BezierControlPoints
import app.goodboy13.milton.core.model.PressureCurveDefaults
import app.goodboy13.milton.ui.theme.MiltonMotion
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.roundToInt

enum class CurveInputSource {
    PRESSURE, VELOCITY
}

val DEFAULT_PRESSURE_PRESETS = listOf(
    "Std" to PressureCurveDefaults.STANDARD,
    "Soft" to PressureCurveDefaults.SOFT,
    "Firm" to PressureCurveDefaults.FIRM,
    "Lin" to PressureCurveDefaults.LINEAR
)

@Composable
fun CurveInputSlidingSwitch(
    selectedSource: CurveInputSource,
    onSourceChange: (CurveInputSource) -> Unit,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .background(MiltonUiTokens.SurfaceInset)
            .border(1.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .padding(2.dp)
    ) {
        val halfWidth = maxWidth / 2f
        val thumbOffset by animateDpAsState(
            targetValue = if (selectedSource == CurveInputSource.VELOCITY) halfWidth else 0.dp,
            animationSpec = tween(durationMillis = MiltonMotion.MicroDurationMs, easing = MiltonMotion.StandardEasing),
            label = "CurveInputSwitchThumb"
        )

        val thumbShape = RoundedCornerShape(MiltonUiTokens.RadiusChip)
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(halfWidth)
                .height(24.dp)
                .clip(thumbShape)
                .background(accentColor)
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(thumbShape)
                    .clickable { onSourceChange(CurveInputSource.PRESSURE) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Pressure",
                    fontSize = MiltonUiTokens.TypeCaption,
                    fontWeight = if (selectedSource == CurveInputSource.PRESSURE) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selectedSource == CurveInputSource.PRESSURE) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextMuted,
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(thumbShape)
                    .clickable { onSourceChange(CurveInputSource.VELOCITY) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Velocity",
                    fontSize = MiltonUiTokens.TypeCaption,
                    fontWeight = if (selectedSource == CurveInputSource.VELOCITY) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selectedSource == CurveInputSource.VELOCITY) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextMuted,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun BezierCurveGraph(
    config: BezierControlPoints,
    onConfigChange: (BezierControlPoints) -> Unit,
    modifier: Modifier = Modifier,
    inputSource: CurveInputSource? = null,
    onInputSourceChange: ((CurveInputSource) -> Unit)? = null,
    presets: List<Pair<String, BezierControlPoints>> = DEFAULT_PRESSURE_PRESETS,
    curveColor: Color = MiltonUiTokens.AccentPrimary,
    handle1Color: Color = MiltonUiTokens.AccentPrimary,
    handle2Color: Color = MiltonUiTokens.AccentCoverage,
    handleStartColor: Color = MiltonUiTokens.AccentSurface,
    handleEndColor: Color = MiltonUiTokens.AccentDynamics
) {
    var activeHandle by remember { mutableIntStateOf(0) } // 0=none, 1=cp1, 2=cp2, 3=start, 4=end
    val currentConfig by rememberUpdatedState(config)
    val currentOnConfigChange by rememberUpdatedState(onConfigChange)
    val density = LocalDensity.current
    val hitRadiusPx = with(density) { 26.dp.toPx() }

    val gridDash = remember(density) {
        with(density) { PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()), 0f) }
    }
    val diagDash = remember(density) {
        with(density) { PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()), 0f) }
    }
    val areaPath = remember { Path() }
    val curvePath = remember { Path() }
    val miniPath = remember { Path() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusCard))
            .background(MiltonUiTokens.SurfaceInset)
            .border(1.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusCard))
            .padding(MiltonUiTokens.SpaceSm)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (inputSource != null && onInputSourceChange != null) {
                CurveInputSlidingSwitch(
                    selectedSource = inputSource,
                    onSourceChange = onInputSourceChange,
                    accentColor = curveColor
                )
            }

            // Unified readout bar above canvas (never occluded by user's hand while dragging)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (labelText, labelColor) = when (activeHandle) {
                    1 -> String.format(Locale.US, "CP1 (%.2f, %.2f)", config.cp1x, config.cp1y) to handle1Color
                    2 -> String.format(Locale.US, "CP2 (%.2f, %.2f)", config.cp2x, config.cp2y) to handle2Color
                    3 -> "Start: ${(config.minPercent * 100f).roundToInt()}%" to handleStartColor
                    4 -> "End: ${(config.maxPercent * 100f).roundToInt()}%" to handleEndColor
                    else -> when (inputSource) {
                        CurveInputSource.PRESSURE -> "Low → High Pressure" to MiltonUiTokens.TextMuted
                        CurveInputSource.VELOCITY -> "Slow → Fast Stroke" to MiltonUiTokens.TextMuted
                        null -> "Response Curve" to MiltonUiTokens.TextMuted
                    }
                }

                Text(
                    text = labelText,
                    fontSize = MiltonUiTokens.TypeCaption,
                    fontWeight = FontWeight.SemiBold,
                    color = labelColor,
                    maxLines = 1
                )

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                        .background(MiltonUiTokens.SurfaceCard)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${(config.minPercent * 100f).roundToInt()}% → ${(config.maxPercent * 100f).roundToInt()}%",
                        fontSize = MiltonUiTokens.TypeCaption,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                        color = curveColor,
                        maxLines = 1
                    )
                }
            }

            // Interactive Graph Canvas Area
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.45f)
                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusCard))
                    .background(MiltonUiTokens.SurfaceDock)
                    .border(1.dp, MiltonUiTokens.BorderDefault, RoundedCornerShape(MiltonUiTokens.RadiusCard))
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                val canvasW = constraints.maxWidth.toFloat()
                val canvasH = constraints.maxHeight.toFloat()
                val pad = with(density) { 8.dp.toPx() }
                val graphLeft = pad
                val graphRight = canvasW - pad
                val graphTop = pad
                val graphBottom = canvasH - pad
                val graphW = (graphRight - graphLeft).coerceAtLeast(1f)
                val graphH = (graphBottom - graphTop).coerceAtLeast(1f)

                val minP = config.minPercent.coerceIn(0f, 1f)
                val maxP = config.maxPercent.coerceIn(0f, 1f)

                fun toScreen(nx: Float, ny: Float): Offset {
                    val sx = graphLeft + nx.coerceIn(0f, 1f) * graphW
                    val sy = graphBottom - ny.coerceIn(0f, 1f) * graphH
                    return Offset(sx, sy)
                }

                fun toNormalized(sx: Float, sy: Float): Pair<Float, Float> {
                    val nx = ((sx - graphLeft) / graphW).coerceIn(0f, 1f)
                    val ny = ((graphBottom - sy) / graphH).coerceIn(0f, 1f)
                    return Pair(round(nx * 100f) / 100f, round(ny * 100f) / 100f)
                }

                val startPos = toScreen(0f, minP)
                val endPos = toScreen(1f, maxP)
                val cp1ScreenY = minP + (maxP - minP) * config.cp1y
                val cp2ScreenY = minP + (maxP - minP) * config.cp2y
                val cp1Pos = toScreen(config.cp1x, cp1ScreenY)
                val cp2Pos = toScreen(config.cp2x, cp2ScreenY)

                val gridColor = MiltonUiTokens.BorderSubtle
                val diagonalColor = MiltonUiTokens.BorderDefault
                val handleCenter = MiltonUiTokens.OverlayHandleFill
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    val cfg = currentConfig
                                    val cMinP = cfg.minPercent.coerceIn(0f, 1f)
                                    val cMaxP = cfg.maxPercent.coerceIn(0f, 1f)
                                    val sPos = toScreen(0f, cMinP)
                                    val ePos = toScreen(1f, cMaxP)
                                    val c1Pos = toScreen(cfg.cp1x, cMinP + (cMaxP - cMinP) * cfg.cp1y)
                                    val c2Pos = toScreen(cfg.cp2x, cMinP + (cMaxP - cMinP) * cfg.cp2y)
                                    val candidates = listOf(
                                        1 to hypot(offset.x - c1Pos.x, offset.y - c1Pos.y),
                                        2 to hypot(offset.x - c2Pos.x, offset.y - c2Pos.y),
                                        3 to hypot(offset.x - sPos.x, offset.y - sPos.y),
                                        4 to hypot(offset.x - ePos.x, offset.y - ePos.y)
                                    )
                                    val best = candidates.minByOrNull { it.second }
                                    activeHandle = if (best != null && best.second <= hitRadiusPx) {
                                        best.first
                                    } else {
                                        0
                                    }
                                },
                                onDrag = { change, _ ->
                                    if (activeHandle == 0) return@detectDragGestures
                                    change.consume()
                                    val (nx, ny) = toNormalized(change.position.x, change.position.y)
                                    val cfg = currentConfig
                                    val curMinP = cfg.minPercent.coerceIn(0f, 1f)
                                    val curMaxP = cfg.maxPercent.coerceIn(0f, 1f)
                                    val yRange = curMaxP - curMinP

                                    when (activeHandle) {
                                        1 -> {
                                            val mappedY = if (abs(yRange) > 0.01f) {
                                                ((ny - curMinP) / yRange).coerceIn(0f, 1f)
                                            } else ny
                                            currentOnConfigChange(cfg.copy(cp1x = nx, cp1y = mappedY))
                                        }
                                        2 -> {
                                            val mappedY = if (abs(yRange) > 0.01f) {
                                                ((ny - curMinP) / yRange).coerceIn(0f, 1f)
                                            } else ny
                                            currentOnConfigChange(cfg.copy(cp2x = nx, cp2y = mappedY))
                                        }
                                        3 -> currentOnConfigChange(cfg.copy(minPercent = ny.coerceIn(0f, 1f)))
                                        4 -> currentOnConfigChange(cfg.copy(maxPercent = ny.coerceIn(0f, 1f)))
                                    }
                                },
                                onDragEnd = { activeHandle = 0 },
                                onDragCancel = { activeHandle = 0 }
                            )
                        }
                ) {


                    for (i in 0..4) {
                        val t = i / 4.0f
                        val y = graphBottom - t * graphH
                        val x = graphLeft + t * graphW
                        drawLine(
                            color = gridColor,
                            start = Offset(graphLeft, y),
                            end = Offset(graphRight, y),
                            strokeWidth = if (i == 0 || i == 4) 1.2f else 0.8f,
                            pathEffect = if (i == 0 || i == 4) null else gridDash
                        )
                        drawLine(
                            color = gridColor,
                            start = Offset(x, graphTop),
                            end = Offset(x, graphBottom),
                            strokeWidth = if (i == 0 || i == 4) 1.2f else 0.8f,
                            pathEffect = if (i == 0 || i == 4) null else gridDash
                        )
                    }

                    drawLine(
                        color = diagonalColor,
                        start = Offset(graphLeft, graphBottom),
                        end = Offset(graphRight, graphTop),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = diagDash
                    )

                    if (minP > 0.01f) {
                        drawLine(
                            color = handleStartColor.copy(alpha = 0.45f),
                            start = Offset(graphLeft, startPos.y),
                            end = Offset(graphRight, startPos.y),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = gridDash
                        )
                    }

                    drawLine(
                        color = handle1Color.copy(alpha = 0.70f),
                        start = startPos,
                        end = cp1Pos,
                        strokeWidth = 1.4.dp.toPx()
                    )
                    drawLine(
                        color = handle2Color.copy(alpha = 0.70f),
                        start = endPos,
                        end = cp2Pos,
                        strokeWidth = 1.4.dp.toPx()
                    )

                    areaPath.reset()
                    areaPath.moveTo(startPos.x, graphBottom)
                    areaPath.lineTo(startPos.x, startPos.y)
                    areaPath.cubicTo(cp1Pos.x, cp1Pos.y, cp2Pos.x, cp2Pos.y, endPos.x, endPos.y)
                    areaPath.lineTo(endPos.x, graphBottom)
                    areaPath.close()

                    drawPath(
                        path = areaPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(curveColor.copy(alpha = 0.22f), curveColor.copy(alpha = 0.02f)),
                            startY = graphTop,
                            endY = graphBottom
                        )
                    )

                    curvePath.reset()
                    curvePath.moveTo(startPos.x, startPos.y)
                    curvePath.cubicTo(cp1Pos.x, cp1Pos.y, cp2Pos.x, cp2Pos.y, endPos.x, endPos.y)
                    drawPath(
                        path = curvePath,
                        color = curveColor,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    )

                    val handles = listOf(
                        Triple(3, startPos, handleStartColor),
                        Triple(4, endPos, handleEndColor),
                        Triple(1, cp1Pos, handle1Color),
                        Triple(2, cp2Pos, handle2Color)
                    )
                    for ((id, pos, hColor) in handles) {
                        val r = if (activeHandle == id) 7.5.dp.toPx() else 6.dp.toPx()
                        drawCircle(color = MiltonUiTokens.OverlayDarkCasing, radius = r + 1.2.dp.toPx(), center = pos)
                        drawCircle(color = hColor, radius = r, center = pos)
                        drawCircle(color = handleCenter, radius = 2.2.dp.toPx(), center = pos)
                    }
                }
            }

            if (presets.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for ((label, presetConfig) in presets) {
                        val isSelected = abs(config.cp1x - presetConfig.cp1x) < 0.04f &&
                            abs(config.cp1y - presetConfig.cp1y) < 0.04f &&
                            abs(config.cp2x - presetConfig.cp2x) < 0.04f &&
                            abs(config.cp2y - presetConfig.cp2y) < 0.04f

                        Surface(
                            shape = RoundedCornerShape(MiltonUiTokens.RadiusChip),
                            color = if (isSelected) MiltonUiTokens.SelectionFill else MiltonUiTokens.SurfaceCard,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MiltonUiTokens.SelectionFill else MiltonUiTokens.BorderSubtle
                            ),
                            onClick = {
                                onConfigChange(
                                    presetConfig.copy(
                                        minPercent = config.minPercent,
                                        maxPercent = config.maxPercent
                                    )
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(26.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
                            ) {
                                val sampleColor = if (isSelected) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextSecondary
                                Canvas(modifier = Modifier.size(width = 14.dp, height = 10.dp)) {
                                    val w = size.width
                                    val h = size.height
                                    miniPath.reset()
                                    miniPath.moveTo(0f, h)
                                    miniPath.cubicTo(
                                        w * presetConfig.cp1x, h * (1f - presetConfig.cp1y),
                                        w * presetConfig.cp2x, h * (1f - presetConfig.cp2y),
                                        w, 0f
                                    )
                                    drawPath(
                                        path = miniPath,
                                        color = sampleColor,
                                        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                                    )
                                }
                                Text(
                                    text = label,
                                    fontSize = MiltonUiTokens.TypeCaption,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
