package app.goodboy13.milton.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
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
import app.goodboy13.milton.core.constants.ColorWheelMode
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val SLICE_BITMAP_SIZE = 128
private const val OKLAB_CONTOUR_STEPS = 96

private val OKLCH_HUE_STOPS: List<Color> by lazy {
    OklabColorSpace.hueRingStops(24).map { Color(it) }
}

private val HSV_HUE_STOPS: List<Color> by lazy {
    List(25) { i ->
        Color(HslHsvColorSpace.hsvToRgbInt(i * 15f, 1f, 1f))
    }
}

private val LINEAR_TO_SRGB_LUT: IntArray by lazy {
    IntArray(4097) { i ->
        (OklabColorSpace.linearToSrgb(i / 4096f) * 255f).roundToInt().coerceIn(0, 255)
    }
}

private fun linearToSrgbByteFast(c: Float): Int {
    return LINEAR_TO_SRGB_LUT[(c.coerceIn(0f, 1f) * 4096f).toInt()]
}

/**
 * Explicit discriminated color picker state so each color space owns its exact coordinates
 * without cross-space round-trip quantization or hue loss across grays/blacks/whites.
 */
sealed interface PickerColorState {
    val mode: ColorWheelMode

    fun toRgbInt(): Int

    data class Oklab(val l: Float, val a: Float, val b: Float) : PickerColorState {
        override val mode: ColorWheelMode get() = ColorWheelMode.OKLAB
        override fun toRgbInt(): Int = OklabColorSpace.oklabToRgbInt(
            app.goodboy13.milton.ui.components.Oklab(l, a, b)
        )
    }

    data class Oklch(val l: Float, val c: Float, val hDeg: Float) : PickerColorState {
        override val mode: ColorWheelMode get() = ColorWheelMode.OKLCH
        override fun toRgbInt(): Int = OklabColorSpace.oklchToRgbInt(l, c, hDeg)
    }

    data class Hsv(val hDeg: Float, val s: Float, val v: Float) : PickerColorState {
        override val mode: ColorWheelMode get() = ColorWheelMode.HSV
        override fun toRgbInt(): Int = HslHsvColorSpace.hsvToRgbInt(hDeg, s, v)
    }

    data class Hsl(val hDeg: Float, val s: Float, val l: Float) : PickerColorState {
        override val mode: ColorWheelMode get() = ColorWheelMode.HSL
        override fun toRgbInt(): Int = HslHsvColorSpace.hslToRgbInt(hDeg, s, l)
    }

    companion object {
        fun fromRgb(rgb: Int, mode: ColorWheelMode, previous: PickerColorState? = null): PickerColorState {
            val fallbackHue = when (previous) {
                is Oklch -> previous.hDeg
                is Hsv -> previous.hDeg
                is Hsl -> previous.hDeg
                is Oklab -> OklabColorSpace.oklabToOklch(
                    app.goodboy13.milton.ui.components.Oklab(previous.l, previous.a, previous.b),
                    fallbackHueDeg = 240f
                ).hDeg
                null -> 240f
            }
            return when (mode) {
                ColorWheelMode.OKLAB -> {
                    val lab = OklabColorSpace.rgbIntToOklab(rgb)
                    Oklab(l = lab.l.coerceIn(0f, 1f), a = lab.a, b = lab.b)
                }
                ColorWheelMode.OKLCH -> {
                    val lch = OklabColorSpace.rgbIntToOklch(rgb, fallbackHueDeg = fallbackHue)
                    Oklch(l = lch.l, c = lch.c, hDeg = lch.hDeg)
                }
                ColorWheelMode.HSV -> {
                    val hsv = HslHsvColorSpace.rgbIntToHsv(rgb, fallbackHueDeg = fallbackHue)
                    Hsv(hDeg = hsv.hDeg, s = hsv.s, v = hsv.v)
                }
                ColorWheelMode.HSL -> {
                    val hsl = HslHsvColorSpace.rgbIntToHsl(rgb, fallbackHueDeg = fallbackHue)
                    Hsl(hDeg = hsl.hDeg, s = hsl.s, l = hsl.l)
                }
            }
        }
    }
}

/**
 * Unified square + 3-slider color picker for OKLab, OKLCH, HSV, and HSL.
 */
@Composable
fun ColorSpacePicker(
    state: PickerColorState,
    onStateChange: (PickerColorState) -> Unit,
    onColorChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    squareSize: Dp = 188.dp,
    sliderHeight: Dp = 14.dp
) {
    fun emit(next: PickerColorState) {
        onStateChange(next)
        onColorChanged(next.toRgbInt())
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (state) {
            is PickerColorState.Oklab -> {
                OklabAbSquare(
                    state = state,
                    onUpdate = ::emit,
                    squareSize = squareSize
                )
                Spacer(modifier = Modifier.height(10.dp))
                OklabAbSliders(
                    state = state,
                    onUpdate = ::emit,
                    sliderHeight = sliderHeight
                )
            }
            is PickerColorState.Oklch -> {
                OklchClSquare(
                    state = state,
                    onUpdate = ::emit,
                    squareSize = squareSize
                )
                Spacer(modifier = Modifier.height(10.dp))
                OklchLchSliders(
                    state = state,
                    onUpdate = ::emit,
                    sliderHeight = sliderHeight
                )
            }
            is PickerColorState.Hsv -> {
                HsvSvSquare(
                    state = state,
                    onUpdate = ::emit,
                    squareSize = squareSize
                )
                Spacer(modifier = Modifier.height(10.dp))
                HsvSliders(
                    state = state,
                    onUpdate = ::emit,
                    sliderHeight = sliderHeight
                )
            }
            is PickerColorState.Hsl -> {
                HslSlSquare(
                    state = state,
                    onUpdate = ::emit,
                    squareSize = squareSize
                )
                Spacer(modifier = Modifier.height(10.dp))
                HslSliders(
                    state = state,
                    onUpdate = ::emit,
                    sliderHeight = sliderHeight
                )
            }
        }
    }
}

@Composable
private fun rememberSliceBitmap(): Pair<IntArray, Bitmap> {
    val pixels = remember { IntArray(SLICE_BITMAP_SIZE * SLICE_BITMAP_SIZE) }
    val bitmap = remember {
        Bitmap.createBitmap(SLICE_BITMAP_SIZE, SLICE_BITMAP_SIZE, Bitmap.Config.ARGB_8888)
    }
    DisposableEffect(bitmap) {
        onDispose {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }
    return pixels to bitmap
}

@Composable
private fun OklabAbSquare(
    state: PickerColorState.Oklab,
    onUpdate: (PickerColorState.Oklab) -> Unit,
    squareSize: Dp
) {
    val currentState by rememberUpdatedState(state)
    val onUpdateState by rememberUpdatedState(onUpdate)
    val (pixels, bitmap) = rememberSliceBitmap()
    val cornerShape = RoundedCornerShape(MiltonUiTokens.RadiusControl)
    val borderStrong = MiltonUiTokens.BorderStrong
    val crosshairColor = MiltonUiTokens.BorderDefault

    val imageBitmap: ImageBitmap = remember(state.l, bitmap) {
        val l = state.l.coerceIn(0f, 1f)
        val bound = OklabColorSpace.OKLAB_AB_BOUND
        val inv = 1f / (SLICE_BITMAP_SIZE - 1).toFloat()
        for (y in 0 until SLICE_BITMAP_SIZE) {
            val b = (1f - (y * inv) * 2f) * bound
            val rowOffset = y * SLICE_BITMAP_SIZE
            for (x in 0 until SLICE_BITMAP_SIZE) {
                val a = ((x * inv) * 2f - 1f) * bound
                val rgb = OklabColorSpace.oklabToLinearSrgb(l, a, b)
                if (OklabColorSpace.isInLinearSrgbGamut(rgb, eps = 0.0005f)) {
                    val ri = linearToSrgbByteFast(rgb.r)
                    val gi = linearToSrgbByteFast(rgb.g)
                    val bi = linearToSrgbByteFast(rgb.b)
                    pixels[rowOffset + x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                } else {
                    pixels[rowOffset + x] = 0
                }
            }
        }
        bitmap.setPixels(pixels, 0, SLICE_BITMAP_SIZE, 0, 0, SLICE_BITMAP_SIZE, SLICE_BITMAP_SIZE)
        bitmap.asImageBitmap()
    }

    val gamutPath = remember { Path() }
    val contourPoints = remember(state.l) {
        val l = state.l.coerceIn(0f, 1f)
        if (l <= 0.002f || l >= 0.998f) {
            emptyList()
        } else {
            val bound = OklabColorSpace.OKLAB_AB_BOUND
            List(OKLAB_CONTOUR_STEPS) { i ->
                val theta = (i.toDouble() / OKLAB_CONTOUR_STEPS) * 2.0 * PI
                val au = cos(theta).toFloat()
                val bu = sin(theta).toFloat()
                val maxC = OklabColorSpace.maxChromaAtLightness(l, au, bu)
                val nx = ((au * maxC / bound) + 1f) * 0.5f
                val ny = (1f - (bu * maxC / bound)) * 0.5f
                nx.coerceIn(0f, 1f) to ny.coerceIn(0f, 1f)
            }
        }
    }

    Canvas(
        modifier = Modifier
            .size(squareSize)
            .clip(cornerShape)
            .background(MiltonUiTokens.SurfaceInset)
            .border(1.dp, MiltonUiTokens.BorderSubtle, cornerShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    fun pick(pos: Offset) {
                        val s = currentState
                        val (a, b) = ColorOklabAbMapping.touchToAb(pos.x / w, pos.y / h, s.l)
                        onUpdateState(s.copy(a = a, b = b))
                    }
                    pick(down.position)
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            pick(change.position)
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
        val w = size.width
        val h = size.height
        // Subtle a=0, b=0 neutral crosshairs
        drawLine(crosshairColor, Offset(w * 0.5f, 0f), Offset(w * 0.5f, h), strokeWidth = 0.8.dp.toPx())
        drawLine(crosshairColor, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = 0.8.dp.toPx())

        drawImage(
            image = imageBitmap,
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1))
        )

        if (contourPoints.isNotEmpty()) {
            gamutPath.reset()
            contourPoints.forEachIndexed { idx, (nx, ny) ->
                val px = nx * w
                val py = ny * h
                if (idx == 0) gamutPath.moveTo(px, py) else gamutPath.lineTo(px, py)
            }
            gamutPath.close()
            drawPath(path = gamutPath, color = borderStrong, style = Stroke(width = 1.dp.toPx()))
        }

        val (nx, ny) = ColorOklabAbMapping.abToCoordinates(state.l, state.a, state.b)
        drawDoubleThumb(center = Offset(nx * w, ny * h), radius = 4.5.dp.toPx())
    }
}

@Composable
private fun OklabAbSliders(
    state: PickerColorState.Oklab,
    onUpdate: (PickerColorState.Oklab) -> Unit,
    sliderHeight: Dp
) {
    val bound = OklabColorSpace.OKLAB_AB_BOUND
    val lStops = remember(state.a, state.b) {
        List(17) { i ->
            val l = i / 16f
            Color(OklabColorSpace.oklabToRgbInt(Oklab(l, state.a, state.b)))
        }
    }
    val aStops = remember(state.l, state.b) {
        List(17) { i ->
            val a = ((i / 16f) * 2f - 1f) * bound
            Color(OklabColorSpace.oklabToRgbInt(Oklab(state.l, a, state.b)))
        }
    }
    val bStops = remember(state.l, state.a) {
        List(17) { i ->
            val b = ((i / 16f) * 2f - 1f) * bound
            Color(OklabColorSpace.oklabToRgbInt(Oklab(state.l, state.a, b)))
        }
    }

    val (dispA, dispB) = OklabColorSpace.clampAbToGamut(state.l, state.a, state.b)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        GradientSliderRow(
            label = "L",
            valueText = String.format("%.2f", state.l.coerceIn(0f, 1f)),
            fraction = state.l.coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(lStops),
            sliderHeight = sliderHeight,
            onFractionChange = { frac ->
                onUpdate(state.copy(l = frac.coerceIn(0f, 1f)))
            }
        )
        GradientSliderRow(
            label = "a",
            valueText = String.format("%+.2f", dispA),
            fraction = ((dispA / bound) + 1f) * 0.5f,
            brush = Brush.horizontalGradient(aStops),
            sliderHeight = sliderHeight,
            onFractionChange = { frac ->
                val nextA = (frac.coerceIn(0f, 1f) * 2f - 1f) * bound
                onUpdate(state.copy(a = nextA))
            }
        )
        GradientSliderRow(
            label = "b",
            valueText = String.format("%+.2f", dispB),
            fraction = ((dispB / bound) + 1f) * 0.5f,
            brush = Brush.horizontalGradient(bStops),
            sliderHeight = sliderHeight,
            onFractionChange = { frac ->
                val nextB = (frac.coerceIn(0f, 1f) * 2f - 1f) * bound
                onUpdate(state.copy(b = nextB))
            }
        )
    }
}

@Composable
private fun OklchClSquare(
    state: PickerColorState.Oklch,
    onUpdate: (PickerColorState.Oklch) -> Unit,
    squareSize: Dp
) {
    val currentState by rememberUpdatedState(state)
    val onUpdateState by rememberUpdatedState(onUpdate)
    val (pixels, bitmap) = rememberSliceBitmap()
    val cornerShape = RoundedCornerShape(MiltonUiTokens.RadiusControl)
    val borderStrong = MiltonUiTokens.BorderStrong

    val slice = remember(state.hDeg, bitmap) {
        val normH = OklabColorSpace.normalizeHueDeg(state.hDeg)
        val rad = Math.toRadians(normH.toDouble())
        val aUnit = cos(rad).toFloat()
        val bUnit = sin(rad).toFloat()
        val cusp = OklabColorSpace.findCusp(aUnit, bUnit)
        val rowMaxC = FloatArray(SLICE_BITMAP_SIZE)
        val inv = 1f / (SLICE_BITMAP_SIZE - 1).toFloat()

        for (y in 0 until SLICE_BITMAP_SIZE) {
            val l = (1f - y * inv).coerceIn(0f, 1f)
            val maxC = OklabColorSpace.maxChromaAtLightness(l, aUnit, bUnit, cusp = cusp)
            rowMaxC[y] = maxC
            val rowOffset = y * SLICE_BITMAP_SIZE
            val maxNx = if (cusp.c > OklabColorSpace.EPS_CHROMA) maxC / cusp.c else 0f
            for (x in 0 until SLICE_BITMAP_SIZE) {
                val nx = x * inv
                if (nx <= maxNx + 0.004f) {
                    val c = (nx * cusp.c).coerceAtMost(maxC)
                    val rgb = OklabColorSpace.oklabToLinearSrgb(l, c * aUnit, c * bUnit)
                    val ri = linearToSrgbByteFast(rgb.r)
                    val gi = linearToSrgbByteFast(rgb.g)
                    val bi = linearToSrgbByteFast(rgb.b)
                    pixels[rowOffset + x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                } else {
                    pixels[rowOffset + x] = 0
                }
            }
        }
        bitmap.setPixels(pixels, 0, SLICE_BITMAP_SIZE, 0, 0, SLICE_BITMAP_SIZE, SLICE_BITMAP_SIZE)
        OklchSliceCache(bitmap.asImageBitmap(), cusp.c, rowMaxC)
    }

    val gamutPath = remember { Path() }

    Canvas(
        modifier = Modifier
            .size(squareSize)
            .clip(cornerShape)
            .background(MiltonUiTokens.SurfaceInset)
            .border(1.dp, MiltonUiTokens.BorderSubtle, cornerShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    fun pick(pos: Offset) {
                        val s = currentState
                        val (nextL, nextC) = ColorOklchMapping.touchToLc(pos.x / w, pos.y / h, s.hDeg)
                        onUpdateState(s.copy(l = nextL, c = nextC))
                    }
                    pick(down.position)
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            pick(change.position)
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
        val w = size.width
        val h = size.height
        drawImage(
            image = slice.imageBitmap,
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1))
        )

        gamutPath.reset()
        gamutPath.moveTo(0f, 0f)
        val inv = 1f / (SLICE_BITMAP_SIZE - 1).toFloat()
        val cuspDenom = slice.cuspC.coerceAtLeast(OklabColorSpace.EPS_CHROMA)
        for (y in 0 until SLICE_BITMAP_SIZE step 2) {
            val nx = (slice.rowMaxC[y] / cuspDenom).coerceIn(0f, 1f)
            gamutPath.lineTo(nx * w, y * inv * h)
        }
        gamutPath.lineTo(0f, h)
        gamutPath.close()
        drawPath(path = gamutPath, color = borderStrong, style = Stroke(width = 1.dp.toPx()))

        val (nx, ny) = ColorOklchMapping.lcToCoordinates(state.l, state.c, state.hDeg)
        drawDoubleThumb(center = Offset(nx * w, ny * h), radius = 4.5.dp.toPx())
    }
}

@Composable
private fun OklchLchSliders(
    state: PickerColorState.Oklch,
    onUpdate: (PickerColorState.Oklch) -> Unit,
    sliderHeight: Dp
) {
    val maxCAtL = remember(state.l, state.hDeg) {
        OklabColorSpace.maxChromaAtLightness(state.l, state.hDeg).coerceAtLeast(OklabColorSpace.EPS_CHROMA)
    }
    val displayC = state.c.coerceIn(0f, maxCAtL)
    val lStops = remember(displayC, state.hDeg) {
        List(17) { i -> Color(OklabColorSpace.oklchToRgbInt(i / 16f, displayC, state.hDeg)) }
    }
    val cStops = remember(state.l, maxCAtL, state.hDeg) {
        List(13) { i -> Color(OklabColorSpace.oklchToRgbInt(state.l, (i / 12f) * maxCAtL, state.hDeg)) }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        GradientSliderRow(
            label = "L",
            valueText = String.format("%.2f", state.l.coerceIn(0f, 1f)),
            fraction = state.l.coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(lStops),
            sliderHeight = sliderHeight,
            onFractionChange = { frac -> onUpdate(state.copy(l = frac.coerceIn(0f, 1f))) }
        )
        GradientSliderRow(
            label = "C",
            valueText = String.format("%.2f", displayC),
            fraction = (displayC / maxCAtL).coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(cStops),
            sliderHeight = sliderHeight,
            onFractionChange = { frac ->
                val maxC = OklabColorSpace.maxChromaAtLightness(state.l, state.hDeg)
                onUpdate(state.copy(c = (frac.coerceIn(0f, 1f) * maxC).coerceAtLeast(0f)))
            }
        )
        GradientSliderRow(
            label = "H",
            valueText = "${OklabColorSpace.normalizeHueDeg(state.hDeg).roundToInt()}°",
            fraction = (OklabColorSpace.normalizeHueDeg(state.hDeg) / 360f).coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(OKLCH_HUE_STOPS),
            sliderHeight = sliderHeight,
            onFractionChange = { frac ->
                onUpdate(state.copy(hDeg = (frac.coerceIn(0f, 1f) * 360f).coerceIn(0f, 359.99f)))
            }
        )
    }
}

@Composable
private fun HsvSvSquare(
    state: PickerColorState.Hsv,
    onUpdate: (PickerColorState.Hsv) -> Unit,
    squareSize: Dp
) {
    val currentState by rememberUpdatedState(state)
    val onUpdateState by rememberUpdatedState(onUpdate)
    val cornerShape = RoundedCornerShape(MiltonUiTokens.RadiusControl)

    Canvas(
        modifier = Modifier
            .size(squareSize)
            .clip(cornerShape)
            .border(1.dp, MiltonUiTokens.BorderSubtle, cornerShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    fun pick(pos: Offset) {
                        val s = (pos.x / w).coerceIn(0f, 1f)
                        val v = (1f - pos.y / h).coerceIn(0f, 1f)
                        onUpdateState(currentState.copy(s = s, v = v))
                    }
                    pick(down.position)
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            pick(change.position)
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
        val pureHue = Color(HslHsvColorSpace.hsvToRgbInt(state.hDeg, 1f, 1f))
        drawRect(
            brush = Brush.horizontalGradient(listOf(Color.White, pureHue)),
            size = Size(size.width, size.height)
        )
        drawRect(
            brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)),
            size = Size(size.width, size.height)
        )
        drawDoubleThumb(
            center = Offset(state.s.coerceIn(0f, 1f) * size.width, (1f - state.v.coerceIn(0f, 1f)) * size.height),
            radius = 4.5.dp.toPx()
        )
    }
}

@Composable
private fun HsvSliders(
    state: PickerColorState.Hsv,
    onUpdate: (PickerColorState.Hsv) -> Unit,
    sliderHeight: Dp
) {
    val sStart = Color(HslHsvColorSpace.hsvToRgbInt(state.hDeg, 0f, state.v))
    val sEnd = Color(HslHsvColorSpace.hsvToRgbInt(state.hDeg, 1f, state.v))
    val vEnd = Color(HslHsvColorSpace.hsvToRgbInt(state.hDeg, state.s, 1f))

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        GradientSliderRow(
            label = "H",
            valueText = "${OklabColorSpace.normalizeHueDeg(state.hDeg).roundToInt()}°",
            fraction = (OklabColorSpace.normalizeHueDeg(state.hDeg) / 360f).coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(HSV_HUE_STOPS),
            sliderHeight = sliderHeight,
            onFractionChange = { frac ->
                onUpdate(state.copy(hDeg = (frac.coerceIn(0f, 1f) * 360f).coerceIn(0f, 359.99f)))
            }
        )
        GradientSliderRow(
            label = "S",
            valueText = "${(state.s.coerceIn(0f, 1f) * 100f).roundToInt()}%",
            fraction = state.s.coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(listOf(sStart, sEnd)),
            sliderHeight = sliderHeight,
            onFractionChange = { frac -> onUpdate(state.copy(s = frac.coerceIn(0f, 1f))) }
        )
        GradientSliderRow(
            label = "V",
            valueText = "${(state.v.coerceIn(0f, 1f) * 100f).roundToInt()}%",
            fraction = state.v.coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(listOf(Color.Black, vEnd)),
            sliderHeight = sliderHeight,
            onFractionChange = { frac -> onUpdate(state.copy(v = frac.coerceIn(0f, 1f))) }
        )
    }
}

@Composable
private fun HslSlSquare(
    state: PickerColorState.Hsl,
    onUpdate: (PickerColorState.Hsl) -> Unit,
    squareSize: Dp
) {
    val currentState by rememberUpdatedState(state)
    val onUpdateState by rememberUpdatedState(onUpdate)
    val (pixels, bitmap) = rememberSliceBitmap()
    val cornerShape = RoundedCornerShape(MiltonUiTokens.RadiusControl)

    val imageBitmap: ImageBitmap = remember(state.hDeg, bitmap) {
        val inv = 1f / (SLICE_BITMAP_SIZE - 1).toFloat()
        for (y in 0 until SLICE_BITMAP_SIZE) {
            val l = (1f - y * inv).coerceIn(0f, 1f)
            val rowOffset = y * SLICE_BITMAP_SIZE
            for (x in 0 until SLICE_BITMAP_SIZE) {
                val s = (x * inv).coerceIn(0f, 1f)
                pixels[rowOffset + x] = HslHsvColorSpace.hslToRgbInt(state.hDeg, s, l)
            }
        }
        bitmap.setPixels(pixels, 0, SLICE_BITMAP_SIZE, 0, 0, SLICE_BITMAP_SIZE, SLICE_BITMAP_SIZE)
        bitmap.asImageBitmap()
    }

    Canvas(
        modifier = Modifier
            .size(squareSize)
            .clip(cornerShape)
            .border(1.dp, MiltonUiTokens.BorderSubtle, cornerShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    fun pick(pos: Offset) {
                        val s = (pos.x / w).coerceIn(0f, 1f)
                        val l = (1f - pos.y / h).coerceIn(0f, 1f)
                        onUpdateState(currentState.copy(s = s, l = l))
                    }
                    pick(down.position)
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            pick(change.position)
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
        drawImage(
            image = imageBitmap,
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
        )
        drawDoubleThumb(
            center = Offset(state.s.coerceIn(0f, 1f) * size.width, (1f - state.l.coerceIn(0f, 1f)) * size.height),
            radius = 4.5.dp.toPx()
        )
    }
}

@Composable
private fun HslSliders(
    state: PickerColorState.Hsl,
    onUpdate: (PickerColorState.Hsl) -> Unit,
    sliderHeight: Dp
) {
    val sStart = Color(HslHsvColorSpace.hslToRgbInt(state.hDeg, 0f, state.l))
    val sEnd = Color(HslHsvColorSpace.hslToRgbInt(state.hDeg, 1f, state.l))
    val lMid = Color(HslHsvColorSpace.hslToRgbInt(state.hDeg, state.s, 0.5f))

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        GradientSliderRow(
            label = "H",
            valueText = "${OklabColorSpace.normalizeHueDeg(state.hDeg).roundToInt()}°",
            fraction = (OklabColorSpace.normalizeHueDeg(state.hDeg) / 360f).coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(HSV_HUE_STOPS),
            sliderHeight = sliderHeight,
            onFractionChange = { frac ->
                onUpdate(state.copy(hDeg = (frac.coerceIn(0f, 1f) * 360f).coerceIn(0f, 359.99f)))
            }
        )
        GradientSliderRow(
            label = "S",
            valueText = "${(state.s.coerceIn(0f, 1f) * 100f).roundToInt()}%",
            fraction = state.s.coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(listOf(sStart, sEnd)),
            sliderHeight = sliderHeight,
            onFractionChange = { frac -> onUpdate(state.copy(s = frac.coerceIn(0f, 1f))) }
        )
        GradientSliderRow(
            label = "L",
            valueText = "${(state.l.coerceIn(0f, 1f) * 100f).roundToInt()}%",
            fraction = state.l.coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(listOf(Color.Black, lMid, Color.White)),
            sliderHeight = sliderHeight,
            onFractionChange = { frac -> onUpdate(state.copy(l = frac.coerceIn(0f, 1f))) }
        )
    }
}

@Composable
private fun GradientSliderRow(
    label: String,
    valueText: String,
    fraction: Float,
    brush: Brush,
    sliderHeight: Dp,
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
                .height(sliderHeight)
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
            drawDoubleThumb(center = Offset(tx, size.height / 2f), radius = thumbR * 0.72f)
        }
        Text(
            text = valueText,
            fontSize = MiltonUiTokens.TypeCaption,
            fontFamily = FontFamily.Monospace,
            color = MiltonUiTokens.TextSecondary,
            textAlign = TextAlign.End,
            modifier = Modifier.width(38.dp)
        )
    }
}

private class OklchSliceCache(
    val imageBitmap: ImageBitmap,
    val cuspC: Float,
    val rowMaxC: FloatArray
)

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
