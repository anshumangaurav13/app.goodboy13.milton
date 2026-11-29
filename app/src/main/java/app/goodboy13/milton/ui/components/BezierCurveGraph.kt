package app.goodboy13.milton.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.core.model.BezierControlPoints
import app.goodboy13.milton.core.model.PressureCurveDefaults
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.roundToInt

enum class CurveInputSource {
    PRESSURE, VELOCITY
}

val DEFAULT_PRESSURE_PRESETS = listOf(
    "Standard" to PressureCurveDefaults.STANDARD,
    "Soft" to PressureCurveDefaults.SOFT,
    "Firm" to PressureCurveDefaults.FIRM,
    "Linear" to PressureCurveDefaults.LINEAR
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
            .height(24.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .background(MiltonUiTokens.SurfaceInset)
            .border(1.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .padding(2.dp)
    ) {
        val halfWidth = maxWidth / 2f
        val thumbOffset by animateDpAsState(
            targetValue = if (selectedSource == CurveInputSource.VELOCITY) halfWidth else 0.dp,
            animationSpec = tween(durationMillis = 180),
            label = "CurveInputSwitchThumb"
        )

        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(halfWidth)
                .height(20.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(accentColor.copy(alpha = 0.24f))
                .border(1.dp, accentColor.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onSourceChange(CurveInputSource.PRESSURE) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Pressure",
                    fontSize = 11.sp,
                    fontWeight = if (selectedSource == CurveInputSource.PRESSURE) FontWeight.Bold else FontWeight.Medium,
                    color = if (selectedSource == CurveInputSource.PRESSURE) Color.White else Color.White.copy(alpha = 0.55f),
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onSourceChange(CurveInputSource.VELOCITY) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Velocity",
                    fontSize = 11.sp,
                    fontWeight = if (selectedSource == CurveInputSource.VELOCITY) FontWeight.Bold else FontWeight.Medium,
                    color = if (selectedSource == CurveInputSource.VELOCITY) Color.White else Color.White.copy(alpha = 0.55f),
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
    curveColor: Color = Color(0xFF64B5F6),
    handle1Color: Color = Color(0xFF42A5F5), // Blue CP1
    handle2Color: Color = Color(0xFFFFB74D), // Orange CP2
    handleStartColor: Color = Color(0xFF26A69A), // Teal Start
    handleEndColor: Color = Color(0xFFAB47BC)   // Purple End
) {
    var activeHandle by remember { mutableIntStateOf(0) } // 0 = none, 1 = cp1, 2 = cp2, 3 = start, 4 = end
    val currentConfig by rememberUpdatedState(config)
    val currentOnConfigChange by rememberUpdatedState(onConfigChange)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusCard))
            .background(MiltonUiTokens.SurfaceInset)
            .border(1.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusCard))
            .padding(6.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (inputSource != null && onInputSourceChange != null) {
                CurveInputSlidingSwitch(
                    selectedSource = inputSource,
                    onSourceChange = onInputSourceChange,
                    accentColor = curveColor
                )
            } else {
                // Header Bar for non-switched curves (e.g., Tilt): active handle readout + range badge
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val (labelText, labelColor) = when (activeHandle) {
                        1 -> String.format(Locale.US, "CP1: (%.2f, %.2f)", config.cp1x, config.cp1y) to handle1Color
                        2 -> String.format(Locale.US, "CP2: (%.2f, %.2f)", config.cp2x, config.cp2y) to handle2Color
                        3 -> "Start: ${(config.minPercent * 100f).roundToInt()}%" to handleStartColor
                        4 -> "End: ${(config.maxPercent * 100f).roundToInt()}%" to handleEndColor
                        else -> "Response Curve" to Color.White.copy(alpha = 0.70f)
                    }

                    Text(
                        text = labelText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = labelColor,
                        maxLines = 1
                    )

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF22262E))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "${(config.minPercent * 100f).roundToInt()}% → ${(config.maxPercent * 100f).roundToInt()}%",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = curveColor.copy(alpha = 0.90f),
                            maxLines = 1
                        )
                    }
                }
            }

        // Interactive Graph Canvas Area
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.55f)
                .background(
                    Color(0xFF14171D),
                    RoundedCornerShape(8.dp)
                )
                .border(
                    1.dp,
                    Color(0x35FFFFFF),
                    RoundedCornerShape(8.dp)
                )
                .padding(5.dp),
            contentAlignment = Alignment.Center
        ) {
            val canvasW = constraints.maxWidth.toFloat()
            val canvasH = constraints.maxHeight.toFloat()
            val pad = 6f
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

            val gridColor = Color.White.copy(alpha = 0.12f)
            val diagonalColor = Color.White.copy(alpha = 0.20f)

            val startPos = toScreen(0f, minP)
            val endPos = toScreen(1f, maxP)
            val cp1ScreenY = minP + (maxP - minP) * config.cp1y
            val cp2ScreenY = minP + (maxP - minP) * config.cp2y
            val cp1Pos = toScreen(config.cp1x, cp1ScreenY)
            val cp2Pos = toScreen(config.cp2x, cp2ScreenY)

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
                                val dStart = hypot((offset.x - sPos.x).toDouble(), (offset.y - sPos.y).toDouble()).toFloat()
                                val dEnd = hypot((offset.x - ePos.x).toDouble(), (offset.y - ePos.y).toDouble()).toFloat()
                                val d1 = hypot((offset.x - c1Pos.x).toDouble(), (offset.y - c1Pos.y).toDouble()).toFloat()
                                val d2 = hypot((offset.x - c2Pos.x).toDouble(), (offset.y - c2Pos.y).toDouble()).toFloat()
                                val minD = minOf(dStart, dEnd, d1, d2)
                                activeHandle = when (minD) {
                                    dStart -> 3
                                    dEnd -> 4
                                    d1 -> 1
                                    else -> 2
                                }
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val (nx, ny) = toNormalized(change.position.x, change.position.y)
                                val cfg = currentConfig
                                val curMinP = cfg.minPercent.coerceIn(0f, 1f)
                                val curMaxP = cfg.maxPercent.coerceIn(0f, 1f)
                                val yRange = curMaxP - curMinP

                                when (activeHandle) {
                                    1 -> {
                                        val mappedY = if (kotlin.math.abs(yRange) > 0.01f) {
                                            ((ny - curMinP) / yRange).coerceIn(0f, 1f)
                                        } else ny
                                        currentOnConfigChange(cfg.copy(cp1x = nx, cp1y = mappedY))
                                    }
                                    2 -> {
                                        val mappedY = if (kotlin.math.abs(yRange) > 0.01f) {
                                            ((ny - curMinP) / yRange).coerceIn(0f, 1f)
                                        } else ny
                                        currentOnConfigChange(cfg.copy(cp2x = nx, cp2y = mappedY))
                                    }
                                    3 -> {
                                        currentOnConfigChange(cfg.copy(minPercent = ny.coerceIn(0f, 1f)))
                                    }
                                    4 -> {
                                        currentOnConfigChange(cfg.copy(maxPercent = ny.coerceIn(0f, 1f)))
                                    }
                                }
                            },
                            onDragEnd = { activeHandle = 0 },
                            onDragCancel = { activeHandle = 0 }
                        )
                    }
            ) {
                // 1. Draw 4x4 coordinate grid (5 horizontal lines, 5 vertical lines)
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
                for (i in 0..4) {
                    val t = i / 4.0f
                    val y = graphBottom - t * graphH
                    val x = graphLeft + t * graphW

                    // Horizontal grid line
                    drawLine(
                        color = gridColor,
                        start = Offset(graphLeft, y),
                        end = Offset(graphRight, y),
                        strokeWidth = if (i == 0 || i == 4) 1.2f else 0.8f,
                        pathEffect = if (i == 0 || i == 4) null else dashEffect
                    )

                    // Vertical grid line
                    drawLine(
                        color = gridColor,
                        start = Offset(x, graphTop),
                        end = Offset(x, graphBottom),
                        strokeWidth = if (i == 0 || i == 4) 1.2f else 0.8f,
                        pathEffect = if (i == 0 || i == 4) null else dashEffect
                    )
                }

                // 2. Diagonal reference line (0,0) -> (1,1)
                drawLine(
                    color = diagonalColor,
                    start = Offset(graphLeft, graphBottom),
                    end = Offset(graphRight, graphTop),
                    strokeWidth = 1.0f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
                )

                // 3. Min guideline threshold if non-trivial
                if (minP > 0.01f) {
                    val y = startPos.y
                    drawLine(
                        color = handleStartColor.copy(alpha = 0.45f),
                        start = Offset(graphLeft, y),
                        end = Offset(graphRight, y),
                        strokeWidth = 1.0f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
                    )
                }

                // 4. Tangent handle lines
                drawLine(
                    color = handle1Color.copy(alpha = 0.65f),
                    start = startPos,
                    end = cp1Pos,
                    strokeWidth = 1.6f
                )
                drawLine(
                    color = handle2Color.copy(alpha = 0.65f),
                    start = endPos,
                    end = cp2Pos,
                    strokeWidth = 1.6f
                )

                // 4.5. Subtle translucent gradient fill under the curve
                val areaPath = Path().apply {
                    moveTo(startPos.x, graphBottom)
                    lineTo(startPos.x, startPos.y)
                    cubicTo(
                        cp1Pos.x, cp1Pos.y,
                        cp2Pos.x, cp2Pos.y,
                        endPos.x, endPos.y
                    )
                    lineTo(endPos.x, graphBottom)
                    close()
                }
                drawPath(
                    path = areaPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(curveColor.copy(alpha = 0.20f), curveColor.copy(alpha = 0.02f)),
                        startY = graphTop,
                        endY = graphBottom
                    )
                )

                // 5. Continuous Cubic Bezier Curve (scaled to minPercent..maxPercent)
                val curvePath = Path().apply {
                    moveTo(startPos.x, startPos.y)
                    cubicTo(
                        cp1Pos.x, cp1Pos.y,
                        cp2Pos.x, cp2Pos.y,
                        endPos.x, endPos.y
                    )
                }
                drawPath(
                    path = curvePath,
                    color = curveColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )

                // 6. Interactive Start & End Point Handles (movable up/down)
                // Start handle
                drawCircle(
                    color = handleStartColor,
                    radius = if (activeHandle == 3) 7.dp.toPx() else 5.5.dp.toPx(),
                    center = startPos
                )
                drawCircle(
                    color = Color.White,
                    radius = 2.dp.toPx(),
                    center = startPos
                )

                // End handle
                drawCircle(
                    color = handleEndColor,
                    radius = if (activeHandle == 4) 7.dp.toPx() else 5.5.dp.toPx(),
                    center = endPos
                )
                drawCircle(
                    color = Color.White,
                    radius = 2.dp.toPx(),
                    center = endPos
                )

                // 7. Control point draggable handles (knobs)
                // Handle 1 (CP1)
                drawCircle(
                    color = handle1Color,
                    radius = if (activeHandle == 1) 7.dp.toPx() else 5.5.dp.toPx(),
                    center = cp1Pos
                )
                drawCircle(
                    color = Color.White,
                    radius = 2.dp.toPx(),
                    center = cp1Pos
                )

                // Handle 2 (CP2)
                drawCircle(
                    color = handle2Color,
                    radius = if (activeHandle == 2) 7.dp.toPx() else 5.5.dp.toPx(),
                    center = cp2Pos
                )
                drawCircle(
                    color = Color.White,
                    radius = 2.dp.toPx(),
                    center = cp2Pos
                )
            }
        }

        if (inputSource != null && onInputSourceChange != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (labelText, labelColor) = when (activeHandle) {
                    1 -> String.format(Locale.US, "CP1: (%.2f, %.2f)", config.cp1x, config.cp1y) to handle1Color
                    2 -> String.format(Locale.US, "CP2: (%.2f, %.2f)", config.cp2x, config.cp2y) to handle2Color
                    3 -> "Start: ${(config.minPercent * 100f).roundToInt()}%" to handleStartColor
                    4 -> "End: ${(config.maxPercent * 100f).roundToInt()}%" to handleEndColor
                    else -> (if (inputSource == CurveInputSource.PRESSURE) "Low → High Pressure" else "Slow → Fast Stroke") to Color.White.copy(alpha = 0.55f)
                }

                Text(
                    text = labelText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = labelColor,
                    maxLines = 1
                )

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF22262E))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "${(config.minPercent * 100f).roundToInt()}% → ${(config.maxPercent * 100f).roundToInt()}%",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = curveColor.copy(alpha = 0.90f),
                        maxLines = 1
                    )
                }
            }
        }

        // Preset Chips: single horizontal row of mini curve icons
        if (presets.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for ((label, presetConfig) in presets) {
                    val isSelected = kotlin.math.abs(config.cp1x - presetConfig.cp1x) < 0.04f &&
                            kotlin.math.abs(config.cp1y - presetConfig.cp1y) < 0.04f &&
                            kotlin.math.abs(config.cp2x - presetConfig.cp2x) < 0.04f &&
                            kotlin.math.abs(config.cp2y - presetConfig.cp2y) < 0.04f

                    Surface(
                        shape = RoundedCornerShape(MiltonUiTokens.RadiusChip),
                        color = if (isSelected) Color(0xFF3949AB) else Color(0xFF232730),
                        border = if (isSelected) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF90CAF9)) else null,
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
                            .height(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Canvas(modifier = Modifier.size(width = 18.dp, height = 12.dp)) {
                                val w = size.width
                                val h = size.height
                                val path = Path()
                                path.moveTo(0f, h)
                                path.cubicTo(
                                    w * presetConfig.cp1x, h * (1f - presetConfig.cp1y),
                                    w * presetConfig.cp2x, h * (1f - presetConfig.cp2y),
                                    w, 0f
                                )
                                drawPath(
                                    path = path,
                                    color = if (isSelected) Color.White else Color(0xAAFFFFFF),
                                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
}

