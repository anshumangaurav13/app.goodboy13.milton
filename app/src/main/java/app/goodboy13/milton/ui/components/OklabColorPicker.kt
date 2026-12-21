package app.goodboy13.milton.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private const val OKLAB_SLICE_SIZE = 128

private val OKLAB_RING_COLORS: List<Color> by lazy {
    OklabColorSpace.hueRingStops(24).map { Color(it) }
}

private val LINEAR_TO_SRGB_LUT: IntArray by lazy {
    IntArray(4097) { i ->
        val linear = i / 4096f
        (OklabColorSpace.linearToSrgb(linear) * 255f).roundToInt().coerceIn(0, 255)
    }
}

private fun linearToSrgbByteFast(c: Float): Int {
    val idx = (c.coerceIn(0f, 1f) * 4096f).toInt()
    return LINEAR_TO_SRGB_LUT[idx]
}

/**
 * Perceptually uniform OKLab / OKLCH ringed color picker:
 * - Outer ring: OKLCH hue ring (cusp colors at perceptually spaced hue angles)
 * - Inner slice: Exact sRGB gamut leaf for the active hue
 *   - Vertical axis: Perceptual Lightness L (1.0 top -> 0.0 bottom)
 *   - Horizontal axis: Chroma C (0.0 neutral left -> cusp.c right)
 */
@Composable
fun OklabColorWheel(
    okL: Float,
    okC: Float,
    okH: Float,
    onLchChange: (l: Float, c: Float, hDeg: Float) -> Unit,
    onColorChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    wheelSize: Dp = 150.dp
) {
    var touchMode by remember { mutableStateOf(WheelTouchMode.NONE) }

    val currentL by rememberUpdatedState(okL)
    val currentC by rememberUpdatedState(okC)
    val currentH by rememberUpdatedState(okH)
    val onLchChangeState by rememberUpdatedState(onLchChange)
    val onColorChangedState by rememberUpdatedState(onColorChanged)

    val slicePixels = remember { IntArray(OKLAB_SLICE_SIZE * OKLAB_SLICE_SIZE) }
    val sliceBitmap = remember {
        Bitmap.createBitmap(OKLAB_SLICE_SIZE, OKLAB_SLICE_SIZE, Bitmap.Config.ARGB_8888)
    }
    DisposableEffect(sliceBitmap) {
        onDispose {
            if (!sliceBitmap.isRecycled) {
                sliceBitmap.recycle()
            }
        }
    }

    val sliceData = remember(okH, sliceBitmap) {
        val normH = OklabColorSpace.normalizeHueDeg(okH)
        val rad = Math.toRadians(normH.toDouble())
        val aUnit = cos(rad).toFloat()
        val bUnit = sin(rad).toFloat()
        val cusp = OklabColorSpace.findCusp(aUnit, bUnit)
        val rowMaxC = FloatArray(OKLAB_SLICE_SIZE)
        val invSize = 1f / (OKLAB_SLICE_SIZE - 1).toFloat()

        for (y in 0 until OKLAB_SLICE_SIZE) {
            val l = (1f - y * invSize).coerceIn(0f, 1f)
            val maxC = OklabColorSpace.maxChromaAtLightness(l, aUnit, bUnit, cusp = cusp)
            rowMaxC[y] = maxC
            val rowOffset = y * OKLAB_SLICE_SIZE
            val maxNx = if (cusp.c > OklabColorSpace.EPS_CHROMA) maxC / cusp.c else 0f

            for (x in 0 until OKLAB_SLICE_SIZE) {
                val nx = x * invSize
                if (nx <= maxNx + 0.004f) {
                    val c = (nx * cusp.c).coerceAtMost(maxC)
                    val rgb = OklabColorSpace.oklabToLinearSrgb(l, c * aUnit, c * bUnit)
                    val r = linearToSrgbByteFast(rgb.r)
                    val g = linearToSrgbByteFast(rgb.g)
                    val b = linearToSrgbByteFast(rgb.b)
                    slicePixels[rowOffset + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    slicePixels[rowOffset + x] = 0
                }
            }
        }

        sliceBitmap.setPixels(slicePixels, 0, OKLAB_SLICE_SIZE, 0, 0, OKLAB_SLICE_SIZE, OKLAB_SLICE_SIZE)
        GamutSliceCache(
            imageBitmap = sliceBitmap.asImageBitmap(),
            cuspC = cusp.c,
            rowMaxC = rowMaxC
        )
    }

    val gamutPath = remember { Path() }
    val borderColor = MiltonUiTokens.BorderStrong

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
                    val splitRadius = (rInner + rSafe) * 0.5f

                    val dist = hypot(down.position.x - cx, down.position.y - cy)
                    touchMode = if (dist >= splitRadius) WheelTouchMode.HUE else WheelTouchMode.SV

                    var curL = currentL
                    var curC = currentC
                    var curH = currentH

                    fun emitColor() {
                        onLchChangeState(curL, curC, curH)
                        onColorChangedState(OklabColorSpace.oklchToRgbInt(curL, curC, curH))
                    }

                    fun updateHueAt(px: Float, py: Float) {
                        curH = OklabColorSpace.angleRadToHueDeg(py - cy, px - cx)
                        emitColor()
                    }

                    fun updateLcAt(px: Float, py: Float) {
                        val sqSize = (rSafe * sqrt(2.0)).toFloat().coerceAtLeast(1f)
                        val sqLeft = cx - sqSize / 2f
                        val sqTop = cy - sqSize / 2f
                        val nx = ((px - sqLeft) / sqSize).coerceIn(0f, 1f)
                        val ny = ((py - sqTop) / sqSize).coerceIn(0f, 1f)
                        val (mappedL, mappedC) = ColorOklabMapping.touchToLc(nx, ny, curH)
                        curL = mappedL
                        curC = mappedC
                        emitColor()
                    }

                    if (touchMode == WheelTouchMode.HUE) {
                        updateHueAt(down.position.x, down.position.y)
                    } else {
                        updateLcAt(down.position.x, down.position.y)
                    }
                    down.consume()

                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            if (touchMode == WheelTouchMode.HUE) {
                                updateHueAt(change.position.x, change.position.y)
                            } else {
                                updateLcAt(change.position.x, change.position.y)
                            }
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

        // 1. Perceptually uniform OKLCH outer hue ring
        drawCircle(
            brush = Brush.sweepGradient(OKLAB_RING_COLORS, center = Offset(cx, cy)),
            radius = rMid,
            center = Offset(cx, cy),
            style = Stroke(width = ringThickness)
        )

        val hueRad = OklabColorSpace.hueDegToRad(okH)
        drawOklabThumb(
            center = Offset(
                cx + rMid * cos(hueRad).toFloat(),
                cy + rMid * sin(hueRad).toFloat()
            ),
            radius = (ringThickness * 0.44f).coerceIn(4.5.dp.toPx(), 6.5.dp.toPx())
        )

        // 2. Exact sRGB gamut slice for the active hue
        val sqSize = (rSafe * sqrt(2.0)).toFloat().coerceAtLeast(1f)
        val sqLeft = cx - sqSize / 2f
        val sqTop = cy - sqSize / 2f

        drawImage(
            image = sliceData.imageBitmap,
            dstOffset = IntOffset(sqLeft.roundToInt(), sqTop.roundToInt()),
            dstSize = IntSize(sqSize.roundToInt().coerceAtLeast(1), sqSize.roundToInt().coerceAtLeast(1))
        )

        // Crisp outline around the exact sRGB gamut leaf
        gamutPath.reset()
        gamutPath.moveTo(sqLeft, sqTop)
        val invSize = 1f / (OKLAB_SLICE_SIZE - 1).toFloat()
        val cuspDenom = sliceData.cuspC.coerceAtLeast(OklabColorSpace.EPS_CHROMA)
        for (y in 0 until OKLAB_SLICE_SIZE step 2) {
            val nx = (sliceData.rowMaxC[y] / cuspDenom).coerceIn(0f, 1f)
            val ny = y * invSize
            gamutPath.lineTo(sqLeft + nx * sqSize, sqTop + ny * sqSize)
        }
        gamutPath.lineTo(sqLeft, sqTop + sqSize)
        gamutPath.close()
        drawPath(
            path = gamutPath,
            color = borderColor,
            style = Stroke(width = 1.dp.toPx())
        )

        // 3. Lightness × Chroma thumb clamped smoothly onto the gamut boundary
        val (nx, ny) = ColorOklabMapping.lcToCoordinates(okL, okC, okH)
        drawOklabThumb(
            center = Offset(sqLeft + nx * sqSize, sqTop + ny * sqSize),
            radius = 4.dp.toPx()
        )
    }
}

/**
 * Compact live-gradient L / C / H sliders for fine perceptual adjustments.
 */
@Composable
fun OklabLchSliders(
    okL: Float,
    okC: Float,
    okH: Float,
    onLchChange: (l: Float, c: Float, hDeg: Float) -> Unit,
    onColorChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxCAtL = remember(okL, okH) {
        OklabColorSpace.maxChromaAtLightness(okL, okH).coerceAtLeast(OklabColorSpace.EPS_CHROMA)
    }
    val displayC = okC.coerceIn(0f, maxCAtL)
    val cFraction = (displayC / maxCAtL).coerceIn(0f, 1f)

    val lightnessStops = remember(displayC, okH) {
        List(17) { i ->
            val l = i / 16f
            Color(OklabColorSpace.oklchToRgbInt(l, displayC, okH))
        }
    }
    val chromaStops = remember(okL, maxCAtL, okH) {
        List(13) { i ->
            val c = (i / 12f) * maxCAtL
            Color(OklabColorSpace.oklchToRgbInt(okL, c, okH))
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        OklabSliderRow(
            label = "L",
            valueText = String.format("%.2f", okL.coerceIn(0f, 1f)),
            fraction = okL.coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(lightnessStops),
            onFractionChange = { frac ->
                val nextL = frac.coerceIn(0f, 1f)
                onLchChange(nextL, okC, okH)
                onColorChanged(OklabColorSpace.oklchToRgbInt(nextL, okC, okH))
            }
        )
        OklabSliderRow(
            label = "C",
            valueText = String.format("%.2f", displayC),
            fraction = cFraction,
            brush = Brush.horizontalGradient(chromaStops),
            onFractionChange = { frac ->
                val nextMaxC = OklabColorSpace.maxChromaAtLightness(okL, okH)
                val nextC = (frac.coerceIn(0f, 1f) * nextMaxC).coerceAtLeast(0f)
                onLchChange(okL, nextC, okH)
                onColorChanged(OklabColorSpace.oklchToRgbInt(okL, nextC, okH))
            }
        )
        OklabSliderRow(
            label = "H",
            valueText = "${OklabColorSpace.normalizeHueDeg(okH).roundToInt()}°",
            fraction = (OklabColorSpace.normalizeHueDeg(okH) / 360f).coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(OKLAB_RING_COLORS),
            onFractionChange = { frac ->
                val nextH = (frac.coerceIn(0f, 1f) * 360f).coerceIn(0f, 359.99f)
                onLchChange(okL, okC, nextH)
                onColorChanged(OklabColorSpace.oklchToRgbInt(okL, okC, nextH))
            }
        )
    }
}

@Composable
private fun OklabSliderRow(
    label: String,
    valueText: String,
    fraction: Float,
    brush: Brush,
    onFractionChange: (Float) -> Unit
) {
    val onChangeState by rememberUpdatedState(onFractionChange)
    val trackBorder = MiltonUiTokens.BorderDefault
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            fontSize = MiltonUiTokens.TypeCaption,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = MiltonUiTokens.TextMuted,
            modifier = Modifier.width(12.dp)
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(14.dp)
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
            val radiusPx = 4.dp.toPx()
            drawRoundRect(
                brush = brush,
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )
            drawRoundRect(
                color = trackBorder,
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                style = Stroke(width = 0.8.dp.toPx())
            )
            val thumbR = (size.height * 0.44f).coerceIn(4.dp.toPx(), 6.5.dp.toPx())
            val tx = (fraction.coerceIn(0f, 1f) * (size.width - thumbR * 2f)) + thumbR
            drawOklabThumb(center = Offset(tx, size.height / 2f), radius = thumbR * 0.72f)
        }
        Text(
            text = valueText,
            fontSize = MiltonUiTokens.TypeCaption,
            fontFamily = FontFamily.Monospace,
            color = MiltonUiTokens.TextSecondary,
            textAlign = TextAlign.End,
            modifier = Modifier.width(34.dp)
        )
    }
}

private class GamutSliceCache(
    val imageBitmap: androidx.compose.ui.graphics.ImageBitmap,
    val cuspC: Float,
    val rowMaxC: FloatArray
)

private fun DrawScope.drawOklabThumb(center: Offset, radius: Float) {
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
