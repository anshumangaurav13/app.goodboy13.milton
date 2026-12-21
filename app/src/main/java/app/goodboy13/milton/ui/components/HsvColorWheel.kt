package app.goodboy13.milton.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.core.constants.ColorWheelMode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class WheelTouchMode {
    NONE,
    HUE,
    SV
}

private val HUE_SPECTRUM_COLORS = listOf(
    Color.Red, Color.Yellow, Color.Green,
    Color.Cyan, Color.Blue, Color.Magenta, Color.Red
)

private const val LUT_SIZE = 128

private class PrecomputedSvLut(
    val size: Int,
    val wHue: FloatArray,
    val wWhite: FloatArray
)

/**
 * Reusable multi-mode HSV color picker supporting:
 * - [ColorWheelMode.SQUARE]: Hue ring + inner SV square
 * - [ColorWheelMode.TRIANGLE]: Hue ring + rotating equilateral SV triangle
 * - [ColorWheelMode.CIRCLE]: Continuous Hue/Saturation disc + Value bar
 * - [ColorWheelMode.DIAMOND]: Hue ring + inner HSL diamond
 * - [ColorWheelMode.HEXAGON]: Honeycomb hex palette + Value bar
 * - [ColorWheelMode.CLASSIC]: Full-width SV rectangle + horizontal Hue bar
 */
@Composable
fun HsvColorWheel(
    hue: Float,
    onHueChange: (Float) -> Unit,
    saturation: Float,
    onSaturationChange: (Float) -> Unit,
    value: Float,
    onValueChange: (Float) -> Unit,
    onColorChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    wheelSize: Dp = 150.dp,
    mode: ColorWheelMode = ColorWheelMode.SQUARE
) {
    when (mode) {
        ColorWheelMode.SQUARE,
        ColorWheelMode.TRIANGLE,
        ColorWheelMode.DIAMOND -> {
            RingedColorWheel(
                mode = mode,
                hue = hue,
                onHueChange = onHueChange,
                saturation = saturation,
                onSaturationChange = onSaturationChange,
                value = value,
                onValueChange = onValueChange,
                onColorChanged = onColorChanged,
                wheelSize = wheelSize,
                modifier = modifier
            )
        }
        ColorWheelMode.CIRCLE -> {
            CircleDiscColorPicker(
                hue = hue,
                onHueChange = onHueChange,
                saturation = saturation,
                onSaturationChange = onSaturationChange,
                value = value,
                onValueChange = onValueChange,
                onColorChanged = onColorChanged,
                wheelSize = wheelSize,
                modifier = modifier
            )
        }
        ColorWheelMode.HEXAGON -> {
            HexagonColorPicker(
                hue = hue,
                onHueChange = onHueChange,
                saturation = saturation,
                onSaturationChange = onSaturationChange,
                value = value,
                onValueChange = onValueChange,
                onColorChanged = onColorChanged,
                wheelSize = wheelSize,
                modifier = modifier
            )
        }
        ColorWheelMode.CLASSIC -> {
            ClassicRectColorPicker(
                hue = hue,
                onHueChange = onHueChange,
                saturation = saturation,
                onSaturationChange = onSaturationChange,
                value = value,
                onValueChange = onValueChange,
                onColorChanged = onColorChanged,
                totalHeight = wheelSize,
                modifier = modifier
            )
        }
        ColorWheelMode.OKLAB -> {
            val rgbInt = android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value))
            val lch = OklabColorSpace.rgbIntToOklch(rgbInt, fallbackHueDeg = hue)
            var lastHue by remember { mutableFloatStateOf(lch.hDeg) }
            val currentHue = if (lch.c > OklabColorSpace.EPS_CHROMA) lch.hDeg.also { lastHue = it } else lastHue
            OklabColorWheel(
                okL = lch.l,
                okC = lch.c,
                okH = currentHue,
                onLchChange = { _, _, hDeg ->
                    lastHue = hDeg
                },
                onColorChanged = { nextRgb ->
                    val nextHsv = FloatArray(3)
                    android.graphics.Color.colorToHSV(nextRgb, nextHsv)
                    if (nextHsv[1] > 0.02f && nextHsv[2] > 0.02f) {
                        onHueChange(nextHsv[0])
                    }
                    onSaturationChange(nextHsv[1])
                    onValueChange(nextHsv[2])
                    onColorChanged(nextRgb)
                },
                wheelSize = wheelSize,
                modifier = modifier
            )
        }
    }
}

@Composable
private fun RingedColorWheel(
    mode: ColorWheelMode,
    hue: Float,
    onHueChange: (Float) -> Unit,
    saturation: Float,
    onSaturationChange: (Float) -> Unit,
    value: Float,
    onValueChange: (Float) -> Unit,
    onColorChanged: (Int) -> Unit,
    wheelSize: Dp,
    modifier: Modifier = Modifier
) {
    var touchMode by remember { mutableStateOf(WheelTouchMode.NONE) }
    var currentTouchX by remember { mutableFloatStateOf(0.5f) }
    var currentTouchY by remember { mutableFloatStateOf(0.5f) }

    val currentHue by rememberUpdatedState(hue)
    val currentSaturation by rememberUpdatedState(saturation)
    val currentValue by rememberUpdatedState(value)
    val onHueChangeState by rememberUpdatedState(onHueChange)
    val onSaturationChangeState by rememberUpdatedState(onSaturationChange)
    val onValueChangeState by rememberUpdatedState(onValueChange)
    val onColorChangedState by rememberUpdatedState(onColorChanged)
    val currentMode by rememberUpdatedState(mode)

    val triangleLut = remember {
        val wHue = FloatArray(LUT_SIZE * LUT_SIZE)
        val wWhite = FloatArray(LUT_SIZE * LUT_SIZE)
        val verts = ColorTriangleMapping.vertices(0f, 0f, 0f, 1f)
        for (y in 0 until LUT_SIZE) {
            val ny = (y / (LUT_SIZE - 1).toFloat()) * 2.04f - 1.02f
            val rowOffset = y * LUT_SIZE
            for (x in 0 until LUT_SIZE) {
                val nx = (x / (LUT_SIZE - 1).toFloat()) * 2.04f - 1.02f
                val weights = ColorTriangleMapping.pointToWeights(nx, ny, verts)
                wHue[rowOffset + x] = weights.wHue
                wWhite[rowOffset + x] = weights.wWhite
            }
        }
        PrecomputedSvLut(LUT_SIZE, wHue, wWhite)
    }

    val diamondLut = remember {
        val wHue = FloatArray(LUT_SIZE * LUT_SIZE)
        val wWhite = FloatArray(LUT_SIZE * LUT_SIZE)
        for (y in 0 until LUT_SIZE) {
            val ny = (y / (LUT_SIZE - 1).toFloat()) * 2.04f - 1.02f
            val rowOffset = y * LUT_SIZE
            for (x in 0 until LUT_SIZE) {
                val nx = (x / (LUT_SIZE - 1).toFloat()) * 2.04f - 1.02f
                val (sHsv, vHsv) = ColorDiamondMapping.touchToSv(nx, ny)
                wHue[rowOffset + x] = sHsv * vHsv
                wWhite[rowOffset + x] = (1f - sHsv) * vHsv
            }
        }
        PrecomputedSvLut(LUT_SIZE, wHue, wWhite)
    }

    val lutPixels = remember(mode) {
        if (mode == ColorWheelMode.TRIANGLE || mode == ColorWheelMode.DIAMOND) IntArray(LUT_SIZE * LUT_SIZE) else null
    }
    val lutBitmap = remember(mode) {
        if (mode == ColorWheelMode.TRIANGLE || mode == ColorWheelMode.DIAMOND) {
            Bitmap.createBitmap(LUT_SIZE, LUT_SIZE, Bitmap.Config.ARGB_8888)
        } else null
    }
    DisposableEffect(lutBitmap) {
        onDispose {
            if (lutBitmap != null && !lutBitmap.isRecycled) {
                lutBitmap.recycle()
            }
        }
    }
    val activeImageBitmap = remember(mode, hue, lutBitmap) {
        if ((mode == ColorWheelMode.TRIANGLE || mode == ColorWheelMode.DIAMOND) && lutPixels != null && lutBitmap != null) {
            val lut = if (mode == ColorWheelMode.TRIANGLE) triangleLut else diamondLut
            val pureRgb = android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f))
            val hR = ((pureRgb ushr 16) and 0xFF).toFloat()
            val hG = ((pureRgb ushr 8) and 0xFF).toFloat()
            val hB = (pureRgb and 0xFF).toFloat()
            val count = LUT_SIZE * LUT_SIZE
            for (i in 0 until count) {
                val wh = lut.wHue[i]
                val ww = lut.wWhite[i] * 255f
                val r = (wh * hR + ww).roundToInt().coerceIn(0, 255)
                val g = (wh * hG + ww).roundToInt().coerceIn(0, 255)
                val b = (wh * hB + ww).roundToInt().coerceIn(0, 255)
                lutPixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            lutBitmap.setPixels(lutPixels, 0, LUT_SIZE, 0, 0, LUT_SIZE, LUT_SIZE)
            lutBitmap.asImageBitmap()
        } else {
            null
        }
    }

    Canvas(
        modifier = modifier
            .size(wheelSize)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val cx = w / 2f
                    val cy = h / 2f
                    val ringThickness = (minOf(w, h) * 0.095f).coerceIn(11.dp.toPx(), 15.dp.toPx())
                    val rOuter = minOf(cx, cy) - 2.dp.toPx()
                    val rInner = rOuter - ringThickness
                    val rSafe = rInner - 4.dp.toPx()

                    val dx = down.position.x - cx
                    val dy = down.position.y - cy
                    val dist = hypot(dx, dy)

                    val splitRadius = (rInner + rSafe) * 0.5f
                    touchMode = if (dist >= splitRadius) WheelTouchMode.HUE else WheelTouchMode.SV

                    var curHue = currentHue
                    var curSat = currentSaturation
                    var curVal = currentValue

                    fun updateSvAt(px: Float, py: Float) {
                        when (currentMode) {
                            ColorWheelMode.SQUARE -> {
                                val sqSize = (rSafe * sqrt(2.0)).toFloat()
                                val sqLeft = cx - sqSize / 2f
                                val sqTop = cy - sqSize / 2f
                                val nx = ((px - sqLeft) / sqSize).coerceIn(0f, 1f)
                                val ny = ((py - sqTop) / sqSize).coerceIn(0f, 1f)
                                currentTouchX = nx
                                currentTouchY = ny
                                val (mappedS, mappedV) = ColorSquareMapping.touchToSv(nx, ny)
                                curSat = mappedS
                                curVal = mappedV
                            }
                            ColorWheelMode.TRIANGLE -> {
                                val (mappedS, mappedV) = ColorTriangleMapping.touchToSv(
                                    px = px,
                                    py = py,
                                    hueDeg = curHue,
                                    cx = cx,
                                    cy = cy,
                                    radius = rSafe
                                )
                                curSat = mappedS
                                curVal = mappedV
                            }
                            ColorWheelMode.DIAMOND -> {
                                val nx = (px - cx) / rSafe.coerceAtLeast(1f)
                                val ny = (py - cy) / rSafe.coerceAtLeast(1f)
                                val (mappedS, mappedV) = ColorDiamondMapping.touchToSv(nx, ny)
                                curSat = mappedS
                                curVal = mappedV
                            }
                            else -> Unit
                        }
                        onSaturationChangeState(curSat)
                        onValueChangeState(curVal)
                    }

                    fun updateHueAt(px: Float, py: Float) {
                        var angle = Math.toDegrees(atan2((py - cy).toDouble(), (px - cx).toDouble())).toFloat()
                        if (angle < 0f) angle += 360f
                        curHue = angle
                        onHueChangeState(angle)
                    }

                    if (touchMode == WheelTouchMode.HUE) {
                        updateHueAt(down.position.x, down.position.y)
                    } else {
                        updateSvAt(down.position.x, down.position.y)
                    }
                    onColorChangedState(android.graphics.Color.HSVToColor(floatArrayOf(curHue, curSat, curVal)))
                    down.consume()

                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            if (touchMode == WheelTouchMode.HUE) {
                                updateHueAt(change.position.x, change.position.y)
                            } else {
                                updateSvAt(change.position.x, change.position.y)
                            }
                            onColorChangedState(android.graphics.Color.HSVToColor(floatArrayOf(curHue, curSat, curVal)))
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })

                    touchMode = WheelTouchMode.NONE
                }
            }
    ) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val ringThickness = (minOf(w, h) * 0.095f).coerceIn(11.dp.toPx(), 15.dp.toPx())
        val rOuter = minOf(cx, cy) - 2.dp.toPx()
        val rInner = rOuter - ringThickness
        val rMid = (rOuter + rInner) / 2f
        val rSafe = rInner - 4.dp.toPx()

        // 1. Outer Hue Ring
        drawCircle(
            brush = Brush.sweepGradient(HUE_SPECTRUM_COLORS, center = Offset(cx, cy)),
            radius = rMid,
            center = Offset(cx, cy),
            style = Stroke(width = ringThickness)
        )

        val hueRad = Math.toRadians(hue.toDouble())
        drawDoubleThumb(
            center = Offset(
                cx + rMid * cos(hueRad).toFloat(),
                cy + rMid * sin(hueRad).toFloat()
            ),
            radius = (ringThickness * 0.44f).coerceIn(4.5.dp.toPx(), 6.5.dp.toPx())
        )

        // 2. Inner Saturation/Value Shape
        when (mode) {
            ColorWheelMode.SQUARE -> {
                val sqSize = (rSafe * sqrt(2.0)).toFloat()
                val sqLeft = cx - sqSize / 2f
                val sqTop = cy - sqSize / 2f
                drawSvSquare(
                    hue = hue,
                    left = sqLeft,
                    top = sqTop,
                    width = sqSize,
                    height = sqSize
                )
                val (coordX, coordY) = if (touchMode == WheelTouchMode.SV) {
                    currentTouchX to currentTouchY
                } else {
                    ColorSquareMapping.svToCoordinates(saturation, value, fallbackY = currentTouchY)
                }
                drawDoubleThumb(
                    center = Offset(sqLeft + coordX * sqSize, sqTop + coordY * sqSize),
                    radius = 4.dp.toPx()
                )
            }
            ColorWheelMode.TRIANGLE -> {
                val canonical = ColorTriangleMapping.vertices(0f, cx, cy, rSafe)
                val canonicalPath = Path().apply {
                    moveTo(canonical.hueX, canonical.hueY)
                    lineTo(canonical.whiteX, canonical.whiteY)
                    lineTo(canonical.blackX, canonical.blackY)
                    close()
                }
                val boxExtent = rSafe * 1.02f
                val dstOffset = IntOffset((cx - boxExtent).roundToInt(), (cy - boxExtent).roundToInt())
                val dstSize = IntSize((boxExtent * 2f).roundToInt().coerceAtLeast(1), (boxExtent * 2f).roundToInt().coerceAtLeast(1))

                rotate(degrees = hue, pivot = Offset(cx, cy)) {
                    if (activeImageBitmap != null) {
                        clipPath(canonicalPath) {
                            drawImage(
                                image = activeImageBitmap,
                                dstOffset = dstOffset,
                                dstSize = dstSize
                            )
                        }
                    }
                    drawPath(
                        path = canonicalPath,
                        color = Color(0x44000000),
                        style = Stroke(width = 1.dp.toPx())
                    )
                }

                val (svX, svY) = ColorTriangleMapping.svToPoint(
                    hueDeg = hue,
                    saturation = saturation,
                    value = value,
                    cx = cx,
                    cy = cy,
                    radius = rSafe
                )
                drawDoubleThumb(center = Offset(svX, svY), radius = 4.dp.toPx())
            }
            ColorWheelMode.DIAMOND -> {
                val diamondPath = Path().apply {
                    moveTo(cx, cy - rSafe)
                    lineTo(cx + rSafe, cy)
                    lineTo(cx, cy + rSafe)
                    lineTo(cx - rSafe, cy)
                    close()
                }
                val boxExtent = rSafe * 1.02f
                val dstOffset = IntOffset((cx - boxExtent).roundToInt(), (cy - boxExtent).roundToInt())
                val dstSize = IntSize((boxExtent * 2f).roundToInt().coerceAtLeast(1), (boxExtent * 2f).roundToInt().coerceAtLeast(1))
                if (activeImageBitmap != null) {
                    clipPath(diamondPath) {
                        drawImage(
                            image = activeImageBitmap,
                            dstOffset = dstOffset,
                            dstSize = dstSize
                        )
                    }
                }
                drawPath(
                    path = diamondPath,
                    color = Color(0x44000000),
                    style = Stroke(width = 1.dp.toPx())
                )

                val (nx, ny) = ColorDiamondMapping.svToDiamond(saturation, value)
                drawDoubleThumb(
                    center = Offset(cx + nx * rSafe, cy + ny * rSafe),
                    radius = 4.dp.toPx()
                )
            }
            else -> Unit
        }
    }
}

@Composable
private fun CircleDiscColorPicker(
    hue: Float,
    onHueChange: (Float) -> Unit,
    saturation: Float,
    onSaturationChange: (Float) -> Unit,
    value: Float,
    onValueChange: (Float) -> Unit,
    onColorChanged: (Int) -> Unit,
    wheelSize: Dp,
    modifier: Modifier = Modifier
) {
    val discSize = (wheelSize - 24.dp).coerceAtLeast(100.dp)
    val currentHue by rememberUpdatedState(hue)
    val currentSaturation by rememberUpdatedState(saturation)
    val currentValue by rememberUpdatedState(value)
    val onHueChangeState by rememberUpdatedState(onHueChange)
    val onSaturationChangeState by rememberUpdatedState(onSaturationChange)
    val onValueChangeState by rememberUpdatedState(onValueChange)
    val onColorChangedState by rememberUpdatedState(onColorChanged)

    val hexPath = remember { Path() }
    val activeHexPath = remember { Path() }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(discSize)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val rDisc = (minOf(cx, cy) - 2.dp.toPx()).coerceAtLeast(1f)

                        fun updateFrom(pos: Offset) {
                            val (newHue, newSat) = ColorCircleMapping.touchToHueSat(pos.x - cx, pos.y - cy, rDisc)
                            val effVal = if (currentValue < 0.04f) 1f else currentValue
                            onHueChangeState(newHue)
                            onSaturationChangeState(newSat)
                            if (effVal != currentValue) onValueChangeState(effVal)
                            onColorChangedState(android.graphics.Color.HSVToColor(floatArrayOf(newHue, newSat, effVal)))
                        }

                        updateFrom(down.position)
                        down.consume()

                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull()
                            if (change != null && change.pressed) {
                                updateFrom(change.position)
                                change.consume()
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val rDisc = (minOf(cx, cy) - 2.dp.toPx()).coerceAtLeast(1f)
            val center = Offset(cx, cy)

            drawCircle(
                brush = Brush.sweepGradient(HUE_SPECTRUM_COLORS, center = center),
                radius = rDisc,
                center = center
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, Color.White.copy(alpha = 0f)),
                    center = center,
                    radius = rDisc
                ),
                radius = rDisc,
                center = center
            )
            val dimAlpha = (1f - value).coerceIn(0f, 1.0f)
            if (dimAlpha > 0.005f) {
                drawCircle(
                    color = Color.Black.copy(alpha = dimAlpha),
                    radius = rDisc,
                    center = center
                )
            }
            drawCircle(
                color = Color(0x44FFFFFF),
                radius = rDisc,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            val (tx, ty) = ColorCircleMapping.hueSatToOffset(hue, saturation, cx, cy, rDisc)
            drawDoubleThumb(center = Offset(tx, ty), radius = 4.5.dp.toPx())
        }

        Spacer(modifier = Modifier.height(6.dp))

        val maxBrightColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, 1f)))
        HorizontalColorBar(
            fraction = value,
            brush = Brush.horizontalGradient(listOf(Color.Black, maxBrightColor)),
            onFractionChange = { nextV ->
                onValueChangeState(nextV)
                onColorChangedState(android.graphics.Color.HSVToColor(floatArrayOf(currentHue, currentSaturation, nextV)))
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
        )
    }
}

@Composable
private fun HexagonColorPicker(
    hue: Float,
    onHueChange: (Float) -> Unit,
    saturation: Float,
    onSaturationChange: (Float) -> Unit,
    value: Float,
    onValueChange: (Float) -> Unit,
    onColorChanged: (Int) -> Unit,
    wheelSize: Dp,
    modifier: Modifier = Modifier
) {
    val gridSize = (wheelSize - 24.dp).coerceAtLeast(100.dp)
    val currentHue by rememberUpdatedState(hue)
    val currentSaturation by rememberUpdatedState(saturation)
    val currentValue by rememberUpdatedState(value)
    val onHueChangeState by rememberUpdatedState(onHueChange)
    val onSaturationChangeState by rememberUpdatedState(onSaturationChange)
    val onValueChangeState by rememberUpdatedState(onValueChange)
    val onColorChangedState by rememberUpdatedState(onColorChanged)

    val hexPath = remember { Path() }
    val activeHexPath = remember { Path() }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(gridSize)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val maxR = (minOf(cx, cy) - 2.dp.toPx()).coerceAtLeast(1f)

                        fun pickAt(pos: Offset) {
                            val cell = ColorHexagonMapping.findNearestCell(pos.x - cx, pos.y - cy, maxR)
                            val newHue = if (cell.ringDist == 0) currentHue else cell.hueDeg
                            val newSat = cell.saturation
                            val effVal = if (currentValue < 0.04f) 1f else currentValue
                            if (cell.ringDist != 0) onHueChangeState(newHue)
                            onSaturationChangeState(newSat)
                            if (effVal != currentValue) onValueChangeState(effVal)
                            onColorChangedState(android.graphics.Color.HSVToColor(floatArrayOf(newHue, newSat, effVal)))
                        }

                        pickAt(down.position)
                        down.consume()

                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull()
                            if (change != null && change.pressed) {
                                pickAt(change.position)
                                change.consume()
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val maxR = (minOf(cx, cy) - 2.dp.toPx()).coerceAtLeast(1f)
            val cellR = maxR * ColorHexagonMapping.cellRadiusFraction * 0.94f
            val activeCell = ColorHexagonMapping.findCellForHueSat(hue, saturation)

            for (cell in ColorHexagonMapping.cells) {
                val cellCx = cx + cell.normX * maxR
                val cellCy = cy + cell.normY * maxR
                val cellHue = if (cell.ringDist == 0) hue else cell.hueDeg
                val cellColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(cellHue, cell.saturation, value)))
                fillPointyHexPath(hexPath, cellCx, cellCy, cellR)
                drawPath(path = hexPath, color = cellColor)
            }

            // Crisp double highlight on selected hex cell
            val activeCx = cx + activeCell.normX * maxR
            val activeCy = cy + activeCell.normY * maxR
            fillPointyHexPath(activeHexPath, activeCx, activeCy, cellR * 1.04f)
            drawPath(path = activeHexPath, color = Color(0x99000000), style = Stroke(width = 2.4.dp.toPx()))
            drawPath(path = activeHexPath, color = Color.White, style = Stroke(width = 1.4.dp.toPx()))
        }

        Spacer(modifier = Modifier.height(6.dp))

        val maxBrightColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, 1f)))
        HorizontalColorBar(
            fraction = value,
            brush = Brush.horizontalGradient(listOf(Color.Black, maxBrightColor)),
            onFractionChange = { nextV ->
                onValueChangeState(nextV)
                onColorChangedState(android.graphics.Color.HSVToColor(floatArrayOf(currentHue, currentSaturation, nextV)))
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
        )
    }
}

@Composable
private fun ClassicRectColorPicker(
    hue: Float,
    onHueChange: (Float) -> Unit,
    saturation: Float,
    onSaturationChange: (Float) -> Unit,
    value: Float,
    onValueChange: (Float) -> Unit,
    onColorChanged: (Int) -> Unit,
    totalHeight: Dp,
    modifier: Modifier = Modifier
) {
    val rectHeight = (totalHeight - 24.dp).coerceAtLeast(90.dp)
    var currentTouchX by remember { mutableFloatStateOf(0.5f) }
    var currentTouchY by remember { mutableFloatStateOf(0.5f) }
    var isDraggingSv by remember { mutableStateOf(false) }

    val currentHue by rememberUpdatedState(hue)
    val currentSaturation by rememberUpdatedState(saturation)
    val currentValue by rememberUpdatedState(value)
    val onHueChangeState by rememberUpdatedState(onHueChange)
    val onSaturationChangeState by rememberUpdatedState(onSaturationChange)
    val onValueChangeState by rememberUpdatedState(onValueChange)
    val onColorChangedState by rememberUpdatedState(onColorChanged)

    val hexPath = remember { Path() }
    val activeHexPath = remember { Path() }
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(rectHeight)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        isDraggingSv = true

                        fun updateAt(pos: Offset) {
                            val nx = (pos.x / w).coerceIn(0f, 1f)
                            val ny = (pos.y / h).coerceIn(0f, 1f)
                            currentTouchX = nx
                            currentTouchY = ny
                            val (s, v) = ColorSquareMapping.touchToSv(nx, ny)
                            onSaturationChangeState(s)
                            onValueChangeState(v)
                            onColorChangedState(android.graphics.Color.HSVToColor(floatArrayOf(currentHue, s, v)))
                        }

                        updateAt(down.position)
                        down.consume()

                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull()
                            if (change != null && change.pressed) {
                                updateAt(change.position)
                                change.consume()
                            }
                        } while (event.changes.any { it.pressed })
                        isDraggingSv = false
                    }
                }
        ) {
            drawSvSquare(
                hue = hue,
                left = 0f,
                top = 0f,
                width = size.width,
                height = size.height
            )
            val (coordX, coordY) = if (isDraggingSv) {
                currentTouchX to currentTouchY
            } else {
                ColorSquareMapping.svToCoordinates(saturation, value, fallbackY = currentTouchY)
            }
            drawDoubleThumb(
                center = Offset(coordX * size.width, coordY * size.height),
                radius = 4.5.dp.toPx()
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        HorizontalColorBar(
            fraction = (hue / 360f).coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(HUE_SPECTRUM_COLORS),
            onFractionChange = { frac ->
                val newHue = (frac * 360f).coerceIn(0f, 359.99f)
                onHueChangeState(newHue)
                onColorChangedState(android.graphics.Color.HSVToColor(floatArrayOf(newHue, currentSaturation, currentValue)))
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
        )
    }
}

@Composable
private fun HorizontalColorBar(
    fraction: Float,
    brush: Brush,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val onChangeState by rememberUpdatedState(onFractionChange)
    Box(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        onChangeState((down.position.x / w).coerceIn(0f, 1f))
                        down.consume()

                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull()
                            if (change != null && change.pressed) {
                                onChangeState((change.position.x / w).coerceIn(0f, 1f))
                                change.consume()
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            val radiusPx = 5.dp.toPx()
            drawRoundRect(
                brush = brush,
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )
            drawRoundRect(
                color = Color(0x44FFFFFF),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                style = Stroke(width = 1.dp.toPx())
            )
            val thumbR = (size.height * 0.42f).coerceIn(4.dp.toPx(), 7.dp.toPx())
            val tx = (fraction.coerceIn(0f, 1f) * (size.width - thumbR * 2f)) + thumbR
            drawDoubleThumb(center = Offset(tx, size.height / 2f), radius = thumbR * 0.72f)
        }
    }
}

private fun DrawScope.drawSvSquare(
    hue: Float,
    left: Float,
    top: Float,
    width: Float,
    height: Float
) {
    val topLeft = Offset(left, top)
    val rectSize = Size(width, height)
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.White, Color.Black),
            startY = top,
            endY = top + height
        ),
        topLeft = topLeft,
        size = rectSize
    )
    val pureHueColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(pureHueColor.copy(alpha = 0f), pureHueColor),
            startX = left,
            endX = left + width
        ),
        topLeft = topLeft,
        size = rectSize
    )
    drawRect(
        color = Color(0x44000000),
        topLeft = topLeft,
        size = rectSize,
        style = Stroke(width = 1.dp.toPx())
    )
}

private fun DrawScope.drawDoubleThumb(center: Offset, radius: Float) {
    drawCircle(
        color = Color(0x77000000),
        radius = radius + 0.9.dp.toPx(),
        center = center,
        style = Stroke(width = 1.8.dp.toPx())
    )
    drawCircle(
        color = Color.White,
        radius = radius,
        center = center,
        style = Stroke(width = 1.4.dp.toPx())
    )
}

private fun fillPointyHexPath(path: Path, cx: Float, cy: Float, radius: Float) {
    path.reset()
    for (i in 0 until 6) {
        val angle = Math.toRadians((60 * i - 30).toDouble())
        val vx = cx + radius * cos(angle).toFloat()
        val vy = cy + radius * sin(angle).toFloat()
        if (i == 0) path.moveTo(vx, vy) else path.lineTo(vx, vy)
    }
    path.close()
}
