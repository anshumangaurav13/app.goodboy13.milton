package app.goodboy13.milton.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.core.constants.GraphitePreset
import app.goodboy13.milton.core.model.BezierControlPoints
import app.goodboy13.milton.core.model.PressureCurveDefaults
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Tactile horizontal scrub slider with vertical thumb tick and tap-to-type numeric entry.
 * Yields initial vertical gestures to any parent verticalScroll container so scrolling stays fluid.
 */
@Composable
fun ValueDragControl(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    unit: String = "px",
    displayDecimals: Int = 1,
    fillColor: Color = MiltonUiTokens.AccentPrimary,
    customValueText: String? = null,
    displaySuffix: String? = null,
    height: Dp = 30.dp,
    onTextInputActiveChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var isEditingText by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val currentValueState = rememberUpdatedState(value)
    val onValueChangeState = rememberUpdatedState(onValueChange)

    DisposableEffect(Unit) {
        onDispose {
            if (isEditingText) onTextInputActiveChanged(false)
        }
    }

    LaunchedEffect(isEditingText) {
        onTextInputActiveChanged(isEditingText)
        if (isEditingText) {
            focusRequester.requestFocus()
        }
    }

    fun formatValue(v: Float): String = if (displayDecimals == 0) {
        if (unit == "%") "${v.roundToInt()}%" else "${v.roundToInt()} $unit"
    } else {
        if (unit == "%") String.format(Locale.US, "%.1f%%", v) else String.format(Locale.US, "%.1f %s", v, unit)
    }

    fun commitTextEdit() {
        val parsed = editText.trim().toFloatOrNull()
        if (parsed != null) {
            onValueChangeState.value(parsed.coerceIn(valueRange.start, valueRange.endInclusive))
        }
        isEditingText = false
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .background(MiltonUiTokens.SurfaceControl)
            .border(
                width = if (isDragging || isEditingText) 1.5.dp else 1.dp,
                color = if (isDragging || isEditingText) fillColor.copy(alpha = 0.90f) else MiltonUiTokens.BorderDefault,
                shape = RoundedCornerShape(MiltonUiTokens.RadiusControl)
            )
            .pointerInput(valueRange, isEditingText) {
                if (isEditingText) return@pointerInput
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startX = down.position.x
                    val startY = down.position.y
                    var lastX = startX
                    var accumulatedValue = currentValueState.value
                    var decidedScrollVsDrag = false
                    var lockedScrub = false

                    val span = valueRange.endInclusive - valueRange.start

                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            val curX = change.position.x
                            val curY = change.position.y
                            val totalDx = curX - startX
                            val totalDy = curY - startY

                            if (!decidedScrollVsDrag) {
                                val dist = hypot(totalDx, totalDy)
                                if (dist > touchSlop) {
                                    if (abs(totalDy) > abs(totalDx) * 1.25f) {
                                        // Vertical scroll intent: yield to parent scroll container
                                        return@awaitEachGesture
                                    }
                                    decidedScrollVsDrag = true
                                    lockedScrub = true
                                    isDragging = true
                                }
                            }

                            if (lockedScrub) {
                                val dx = curX - lastX
                                lastX = curX

                                val factor = if (unit != "%" && span > 150f) {
                                    (0.025f + 0.0065f * accumulatedValue).coerceIn(0.025f, 7.0f)
                                } else {
                                    (span / 260f).coerceAtLeast(0.22f)
                                }

                                accumulatedValue = (accumulatedValue + dx * factor)
                                    .coerceIn(valueRange.start, valueRange.endInclusive)
                                onValueChangeState.value(accumulatedValue)
                                change.consume()
                            } else {
                                lastX = curX
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (!lockedScrub && customValueText == null) {
                        editText = if (displayDecimals == 0) {
                            "${currentValueState.value.roundToInt()}"
                        } else {
                            String.format(Locale.US, "%.1f", currentValueState.value)
                        }
                        isEditingText = true
                    }
                    isDragging = false
                }
            }
    ) {
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.001f)
        val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

        // Proportion fill bar
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .background(fillColor.copy(alpha = if (isDragging) 0.34f else 0.20f))
        )

        // Subtle thumb tick mark indicating draggable range position
        val tickX = ((maxWidth * fraction) - 2.dp).coerceIn(0.dp, (maxWidth - 2.dp).coerceAtLeast(0.dp))
        Box(
            modifier = Modifier
                .offset(x = tickX)
                .fillMaxHeight()
                .width(2.dp)
                .background(fillColor.copy(alpha = if (isDragging) 0.95f else 0.65f))
        )

        val textPadding = if (height < 32.dp) 8.dp else 10.dp
        val textSize = if (height < 32.dp) 11.sp else 12.sp

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = textPadding),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = textSize,
                fontWeight = FontWeight.Medium,
                color = MiltonUiTokens.TextSecondary,
                maxLines = 1,
                softWrap = false
            )

            if (isEditingText) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BasicTextField(
                        value = editText,
                        onValueChange = { next ->
                            if (next.length <= 8 && next.all { it.isDigit() || it == '.' || it == '-' }) {
                                editText = next
                            }
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = MiltonUiTokens.TextPrimary,
                            fontSize = textSize,
                            fontWeight = FontWeight.Bold
                        ),
                        cursorBrush = SolidColor(fillColor),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (displayDecimals == 0) KeyboardType.Number else KeyboardType.Decimal,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { commitTextEdit() }),
                        modifier = Modifier
                            .width(52.dp)
                            .background(MiltonUiTokens.SurfaceInset, RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                            .focusRequester(focusRequester)
                    )
                    Text(
                        text = "✓",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiltonUiTokens.AccentSuccess,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { commitTextEdit() }
                            .padding(horizontal = 3.dp, vertical = 2.dp)
                    )
                }
            } else {
                Text(
                    text = customValueText ?: "${formatValue(value)}${displaySuffix.orEmpty()}",
                    fontSize = textSize,
                    fontWeight = FontWeight.Bold,
                    color = if (isDragging) fillColor else MiltonUiTokens.TextPrimary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

val LEAD_GRADES = listOf(
    "9H", "8H", "7H", "6H", "5H", "4H", "3H", "2H", "H",
    "HB",
    "B", "2B", "3B", "4B", "5B", "6B", "7B", "8B", "9B"
)

fun gradeToHardness(index: Int): Float {
    val clamped = index.coerceIn(0, LEAD_GRADES.lastIndex)
    return if (clamped <= 9) {
        0.08f + (0.45f - 0.08f) * (clamped / 9f)
    } else {
        0.45f + (1.00f - 0.45f) * ((clamped - 9) / 9f)
    }
}

fun hardnessToGradeIndex(hardness: Float): Int {
    var bestIndex = 11 // default 2B
    var bestDiff = Float.MAX_VALUE
    for (i in LEAD_GRADES.indices) {
        val h = gradeToHardness(i)
        val diff = abs(h - hardness)
        if (diff < bestDiff) {
            bestDiff = diff
            bestIndex = i
        }
    }
    return bestIndex
}

enum class AccordionPanel {
    NONE, SIZE_CURVE, OPACITY_CURVE, HARDNESS_CURVE, TILT_CURVE, PAPER_TEXTURE, FLOW_CURVE
}

// --- Procedural Stroke Preview Renderer (mirrors DabShader paper tooth + noise physics) ---

private fun previewFract(x: Float): Float = x - floor(x)

private fun previewClamp01(x: Float): Float = x.coerceIn(0f, 1f)

private fun previewSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
    if (abs(edge1 - edge0) < 1e-5f) return if (x >= edge1) 1f else 0f
    val t = previewClamp01((x - edge0) / (edge1 - edge0))
    return t * t * (3f - 2f * t)
}

private fun previewHash12(px: Float, py: Float): Float {
    var x = previewFract(px * 0.1031f)
    var y = previewFract(py * 0.1031f)
    var z = x
    val dot = x * (y + 33.33f) + y * (z + 33.33f) + z * (x + 33.33f)
    x += dot
    y += dot
    z += dot
    return previewFract((x + y) * z)
}

private fun previewValueNoise(px: Float, py: Float): Float {
    val ix = floor(px)
    val iy = floor(py)
    val fx = px - ix
    val fy = py - iy
    val ux = fx * fx * (3f - 2f * fx)
    val uy = fy * fy * (3f - 2f * fy)
    val a = previewHash12(ix, iy)
    val b = previewHash12(ix + 1f, iy)
    val c = previewHash12(ix, iy + 1f)
    val d = previewHash12(ix + 1f, iy + 1f)
    val ab = a + (b - a) * ux
    val cd = c + (d - c) * ux
    return ab + (cd - ab) * uy
}

private fun evaluatePreviewPaperGrain(x: Float, y: Float, grainType: Int, grainScale: Float): Float {
    val denom = (grainScale * 3.5f).coerceAtLeast(0.5f)
    val px = x / denom
    val py = y / denom
    return when (grainType) {
        0 -> {
            val n1 = previewValueNoise(px * 2.2f, py * 2.2f)
            val n2 = previewValueNoise(px * 4.5f, py * 4.5f)
            previewClamp01(n1 * 0.65f + n2 * 0.35f)
        }
        1 -> {
            val n1 = previewValueNoise(px * 0.7f, py * 0.7f)
            val n2 = previewValueNoise(px * 1.5f, py * 1.5f)
            val n3 = previewValueNoise(px * 3.2f, py * 3.2f)
            previewClamp01(n1 * 0.50f + n2 * 0.35f + n3 * 0.15f)
        }
        2 -> {
            val n1 = previewValueNoise(px * 0.4f, py * 0.4f)
            val n2 = previewValueNoise(px * 0.9f, py * 0.9f)
            val n3 = previewValueNoise(px * 2.0f, py * 2.0f)
            previewSmoothstep(0.20f, 0.80f, n1 * 0.55f + n2 * 0.35f + n3 * 0.10f)
        }
        3 -> {
            val cBaseX = px * 0.45f
            val cBaseY = py * 0.45f
            val cpx = cBaseX + previewValueNoise(cBaseX * 0.4f, cBaseY * 0.4f) * 0.25f
            val cpy = cBaseY + previewValueNoise(cBaseX * 0.4f + 12.3f, cBaseY * 0.4f + 45.6f) * 0.25f
            val weave = (sin(cpx * 6.283185f) * sin(cpy * PI.toFloat()) +
                sin(cpy * 6.283185f) * cos(cpx * PI.toFloat())) * 0.5f + 0.5f
            val micro = previewValueNoise(px * 1.6f, py * 1.6f) * 0.20f
            previewClamp01(weave * 0.80f + micro)
        }
        4 -> {
            val lpx = px * 0.45f + previewValueNoise(px * 0.135f, py * 0.135f) * 0.18f
            val lpy = py * 0.45f
            val laid = sin(lpy * 4.712389f) * 0.5f + 0.5f
            val chain = previewSmoothstep(0.85f, 1.0f, cos(lpx * 0.628318f) * 0.5f + 0.5f)
            val pulp = previewValueNoise(px, py) * 0.25f
            previewClamp01(laid * 0.60f + chain * 0.25f + pulp)
        }
        else -> previewValueNoise(px, py)
    }
}

private class StrokePreviewScratch(width: Int, height: Int) {
    private val count = width * height
    val pixels = IntArray(count)
    val alphaAccum = FloatArray(count)
    val baseAlpha = FloatArray(count)
    val basePremulR = FloatArray(count)
    val basePremulG = FloatArray(count)
    val basePremulB = FloatArray(count)
    val grainCache = FloatArray(count)
}

private fun renderStrokePreviewBitmap(
    width: Int,
    height: Int,
    bgColorInt: Int,
    strokeColorInt: Int,
    brushType: BrushType,
    brushSize: Float,
    brushOpacity: Float,
    sizeBezierConfig: BezierControlPoints,
    opacityBezierConfig: BezierControlPoints,
    brushTilt: Float,
    tiltBezierConfig: BezierControlPoints,
    brushHardness: Float,
    brushFlow: Float,
    sizeVelocityBezierConfig: BezierControlPoints,
    opacityVelocityBezierConfig: BezierControlPoints,
    hardnessBezierConfig: BezierControlPoints,
    hardnessVelocityBezierConfig: BezierControlPoints,
    flowBezierConfig: BezierControlPoints,
    flowVelocityBezierConfig: BezierControlPoints,
    grainType: Int,
    grainScale: Float,
    grainDepth: Float,
    particleNoise: Float,
    wetness: Float,
    multiply: Float = 0f,
    scratch: StrokePreviewScratch = StrokePreviewScratch(width, height)
): Bitmap {
    val pixels = scratch.pixels
    val alphaAccum = scratch.alphaAccum
    val baseAlpha = scratch.baseAlpha
    val basePremulR = scratch.basePremulR
    val basePremulG = scratch.basePremulG
    val basePremulB = scratch.basePremulB
    val grainCache = scratch.grainCache
    pixels.fill(bgColorInt)
    alphaAccum.fill(0f)
    baseAlpha.fill(0f)
    basePremulR.fill(0f)
    basePremulG.fill(0f)
    basePremulB.fill(0f)
    grainCache.fill(-1f)

    val sr = (strokeColorInt ushr 16) and 0xFF
    val sg = (strokeColorInt ushr 8) and 0xFF
    val sb = strokeColorInt and 0xFF

    val br = (bgColorInt ushr 16) and 0xFF
    val bg = (bgColorInt ushr 8) and 0xFF
    val bb = bgColorInt and 0xFF

    if (multiply > 0.005f) {
        val underR = (sr * 0.45f + 135f).coerceIn(0f, 255f) / 255f
        val underG = (sg * 0.45f + 105f).coerceIn(0f, 255f) / 255f
        val underB = (sb * 0.45f + 125f).coerceIn(0f, 255f) / 255f
        val barCenterX = width * 0.50f
        for (py in 4 until height - 4) {
            val rowIdx = py * width
            val edgeFadeY = previewSmoothstep(4f, 10f, py.toFloat()) * previewSmoothstep((height - 4).toFloat(), (height - 10).toFloat(), py.toFloat())
            for (px in (width * 0.36f).toInt()..(width * 0.64f).toInt()) {
                val dx = kotlin.math.abs(px + 0.5f - barCenterX)
                val barA = previewSmoothstep(16f, 6f, dx) * edgeFadeY * 0.58f
                if (barA > 0.002f) {
                    val idx = rowIdx + px
                    baseAlpha[idx] = barA
                    basePremulR[idx] = underR * barA
                    basePremulG[idx] = underG * barA
                    basePremulB[idx] = underB * barA
                }
            }
        }
    }

    val startX = 14f
    val startY = height * 0.72f
    val endX = width - 14f
    val endY = height * 0.28f
    val cp1X = width * 0.34f
    val cp1Y = height * 0.08f
    val cp2X = width * 0.66f
    val cp2Y = height * 0.92f

    val dabs = 56
    for (i in 0..dabs) {
        val t = i / dabs.toFloat()
        val omt = 1f - t

        val cx = omt * omt * omt * startX +
            3f * omt * omt * t * cp1X +
            3f * omt * t * t * cp2X +
            t * t * t * endX
        val cy = omt * omt * omt * startY +
            3f * omt * omt * t * cp1Y +
            3f * omt * t * t * cp2Y +
            t * t * t * endY

        val rawP = sin(t * PI.toFloat()).coerceIn(0.05f, 1.0f)
        val rawV = (0.10f + 0.85f * t).coerceIn(0.0f, 1.0f)

        val mappedSizeP = (sizeBezierConfig.solveY(rawP) * sizeVelocityBezierConfig.solveY(rawV)).coerceIn(0f, 1f)
        val maxAlpha = (brushOpacity * opacityBezierConfig.maxPercent.coerceIn(0f, 1f)).coerceIn(0.001f, 1.0f)
        val minAlpha = opacityBezierConfig.minPercent.coerceIn(0f, 1f).coerceAtMost(maxAlpha)
        val normOpacityY = opacityBezierConfig.solveNormalizedY(rawP)
        val baseAlpha = (minAlpha + (maxAlpha - minAlpha) * normOpacityY) * opacityVelocityBezierConfig.solveY(rawV)
        val flowFactor = if (brushType == BrushType.PENCIL) {
            (brushFlow * flowBezierConfig.solveY(rawP) * flowVelocityBezierConfig.solveY(rawV)).coerceIn(0.05f, 1f)
        } else {
            1f
        }
        val dabAlpha = (baseAlpha * flowFactor).coerceIn(0.03f, 1.0f)

        val tiltResponse = if (brushType == BrushType.PENCIL) tiltBezierConfig.solveY(brushTilt.coerceIn(0f, 1f)) else 0f
        val tiltFactor = if (brushType == BrushType.PENCIL) 1.0f + tiltResponse * (brushTilt * 1.4f) else 1.0f
        val radius = ((2.2f + (brushSize / 1000f).coerceIn(0f, 1f) * 14f) * (0.28f + 0.72f * mappedSizeP) * tiltFactor)
            .coerceIn(1.5f, height * 0.44f)
        val effHardness = (brushHardness * hardnessBezierConfig.solveY(rawP) * hardnessVelocityBezierConfig.solveY(rawV)).coerceIn(0.05f, 0.99f)

        val x0 = floor(cx - radius - 1f).toInt().coerceIn(0, width - 1)
        val x1 = floor(cx + radius + 1f).toInt().coerceIn(0, width - 1)
        val y0 = floor(cy - radius - 1f).toInt().coerceIn(0, height - 1)
        val y1 = floor(cy + radius + 1f).toInt().coerceIn(0, height - 1)

        val rSq = radius * radius
        for (py in y0..y1) {
            val rowIdx = py * width
            val dy = (py + 0.5f) - cy
            val dySq = dy * dy
            for (px in x0..x1) {
                val dx = (px + 0.5f) - cx
                val dSq = dx * dx + dySq
                if (dSq >= rSq) continue
                val dist = kotlin.math.sqrt(dSq) / radius

                val idx = rowIdx + px
                var tooth = grainCache[idx]
                if (tooth < 0f) {
                    tooth = evaluatePreviewPaperGrain(px * 1.4f, py * 1.4f, grainType, grainScale)
                    grainCache[idx] = tooth
                }
                val wetBleed = (tooth - 0.5f) * 0.22f * wetness * (0.40f + 0.60f * grainDepth)
                val wSmooth = previewSmoothstep(0.35f, 0.95f, dist)
                val effDist = dist + (previewClamp01(dist + wetBleed) - dist) * wSmooth
                val wetHardness = effHardness + (effHardness.coerceAtMost(0.68f) - effHardness) * (wetness * 0.55f)
                val leadEdge = previewSmoothstep(1.0f, wetHardness, effDist)
                var coverage = leadEdge * dabAlpha * 0.42f

                if (brushType == BrushType.PENCIL) {
                    val effectiveTooth = tooth * (1f - wetness) + (1f - tooth * 0.85f) * wetness
                    val toothMask = previewClamp01(1.0f - grainDepth * (1.0f - effectiveTooth) * (1.15f - rawP * 0.55f))
                    val pRand = previewHash12(px + i * 7.13f, py - i * 3.71f)
                    val effNoise = particleNoise * (1f - wetness * 0.80f)
                    val noiseMask = 1.0f - effNoise * 0.72f * (if (pRand < 0.5f) 1.0f else pRand * 0.35f)
                    coverage *= toothMask * noiseMask
                }

                if (coverage > 0.002f) {
                    val prevA = alphaAccum[idx]
                    val targetCap = dabAlpha
                    if (prevA < targetCap) {
                        alphaAccum[idx] = (prevA + coverage * (1f - prevA)).coerceAtMost(targetCap)
                    }
                }
            }
        }
    }

    // Apply contour capillary drying rim ("coffee ring" edge) + alpha-aware Multiply blend
    val srNorm = sr / 255f
    val sgNorm = sg / 255f
    val sbNorm = sb / 255f
    for (py in 0 until height) {
        val rowIdx = py * width
        val yL = (py - 2).coerceIn(0, height - 1)
        val yD = (py + 2).coerceIn(0, height - 1)
        for (px in 0 until width) {
            val idx = rowIdx + px
            val rawA = alphaAccum[idx].coerceIn(0f, 1f)
            val dstA = baseAlpha[idx]
            if (rawA > 0.002f || dstA > 0.002f) {
                var effectiveA = rawA
                var srcRNorm = srNorm
                var srcGNorm = sgNorm
                var srcBNorm = sbNorm
                if (wetness > 0.005f && rawA > 0.002f) {
                    val xL = (px - 2).coerceIn(0, width - 1)
                    val xR = (px + 2).coerceIn(0, width - 1)
                    val aL = alphaAccum[rowIdx + xL]
                    val aR = alphaAccum[rowIdx + xR]
                    val aU = alphaAccum[yL * width + px]
                    val aD = alphaAccum[yD * width + px]
                    val minNeighborA = minOf(minOf(aL, aR), minOf(aU, aD))
                    val rim = ((rawA - minNeighborA) * 2.4f).coerceIn(0f, 1f)
                    val interiorDilution = 1f - 0.16f * wetness
                    val edgeAccum = interiorDilution + 0.62f * wetness * rim
                    effectiveA = (rawA * edgeAccum).coerceIn(0f, 1f)
                    val darkScale = 1f - 0.22f * wetness * rim
                    srcRNorm = (srNorm * darkScale).coerceIn(0f, 1f)
                    srcGNorm = (sgNorm * darkScale).coerceIn(0f, 1f)
                    srcBNorm = (sbNorm * darkScale).coerceIn(0f, 1f)
                }

                val outA: Float
                val outPremulR: Float
                val outPremulG: Float
                val outPremulB: Float
                if (dstA > 0.002f && effectiveA > 0.002f) {
                    val dstRNorm = basePremulR[idx] / dstA
                    val dstGNorm = basePremulG[idx] / dstA
                    val dstBNorm = basePremulB[idx] / dstA
                    val blendR = srcRNorm * (1f - multiply) + (srcRNorm * dstRNorm) * multiply
                    val blendG = srcGNorm * (1f - multiply) + (srcGNorm * dstGNorm) * multiply
                    val blendB = srcBNorm * (1f - multiply) + (srcBNorm * dstBNorm) * multiply
                    outA = (dstA + effectiveA * (1f - dstA)).coerceIn(0f, 1f)
                    val oneMinusS = 1f - effectiveA
                    val oneMinusD = 1f - dstA
                    val ds = dstA * effectiveA
                    outPremulR = (oneMinusS * basePremulR[idx] + oneMinusD * (srcRNorm * effectiveA) + ds * blendR).coerceIn(0f, 1f)
                    outPremulG = (oneMinusS * basePremulG[idx] + oneMinusD * (srcGNorm * effectiveA) + ds * blendG).coerceIn(0f, 1f)
                    outPremulB = (oneMinusS * basePremulB[idx] + oneMinusD * (srcBNorm * effectiveA) + ds * blendB).coerceIn(0f, 1f)
                } else if (dstA > 0.002f) {
                    outA = dstA
                    outPremulR = basePremulR[idx]
                    outPremulG = basePremulG[idx]
                    outPremulB = basePremulB[idx]
                } else {
                    outA = effectiveA
                    outPremulR = srcRNorm * effectiveA
                    outPremulG = srcGNorm * effectiveA
                    outPremulB = srcBNorm * effectiveA
                }

                val inv = 1f - outA
                val r = (outPremulR * 255f + br * inv).roundToInt().coerceIn(0, 255)
                val g = (outPremulG * 255f + bg * inv).roundToInt().coerceIn(0, 255)
                val b = (outPremulB * 255f + bb * inv).roundToInt().coerceIn(0, 255)
                pixels[idx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

/**
 * Dynamic S-curve stroke preview box rendering real paper grain, particle noise,
 * edge softness, pressure, and velocity dynamics.
 */
@Composable
fun StrokePreviewBox(
    brushType: BrushType,
    brushSize: Float,
    brushOpacity: Float,
    brushColorRgb: Int,
    sizeBezierConfig: BezierControlPoints,
    opacityBezierConfig: BezierControlPoints,
    brushTilt: Float = 0.5f,
    tiltBezierConfig: BezierControlPoints = BezierControlPoints(),
    brushHardness: Float = 0.70f,
    brushFlow: Float = 1.0f,
    sizeVelocityBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    opacityVelocityBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    hardnessBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    hardnessVelocityBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    flowBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    flowVelocityBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    grainType: Int = BrushDefaults.GRAIN_MEDIUM,
    grainScale: Float = 1.0f,
    grainDepth: Float = 0.60f,
    particleNoise: Float = BrushDefaults.DEFAULT_PARTICLE_NOISE,
    wetness: Float = 0.0f,
    multiply: Float = 0.0f,
    modifier: Modifier = Modifier
) {
    val effectiveStrokeRgb = if (brushType == BrushType.ERASER) 0xFF9AA7B2.toInt() else brushColorRgb
    val r = ((effectiveStrokeRgb ushr 16) and 0xFF) / 255f
    val g = ((effectiveStrokeRgb ushr 8) and 0xFF) / 255f
    val b = (effectiveStrokeRgb and 0xFF) / 255f
    val luminance = 0.2126f * r + 0.7152f * g + 0.0722f * b
    val previewBgInt = if (luminance > 0.72f) 0xFF14171E.toInt() else 0xFFE9E5DD.toInt()

    val previewScratch = remember { StrokePreviewScratch(width = 224, height = 48) }
    val previewBitmap = remember(
        brushType,
        brushSize,
        brushOpacity,
        effectiveStrokeRgb,
        previewBgInt,
        sizeBezierConfig,
        opacityBezierConfig,
        brushTilt,
        tiltBezierConfig,
        brushHardness,
        brushFlow,
        sizeVelocityBezierConfig,
        opacityVelocityBezierConfig,
        hardnessBezierConfig,
        hardnessVelocityBezierConfig,
        flowBezierConfig,
        flowVelocityBezierConfig,
        grainType,
        grainScale,
        grainDepth,
        particleNoise,
        wetness,
        multiply
    ) {
        renderStrokePreviewBitmap(
            width = 224,
            height = 48,
            bgColorInt = previewBgInt,
            strokeColorInt = effectiveStrokeRgb,
            brushType = brushType,
            brushSize = brushSize,
            brushOpacity = brushOpacity,
            sizeBezierConfig = sizeBezierConfig,
            opacityBezierConfig = opacityBezierConfig,
            brushTilt = brushTilt,
            tiltBezierConfig = tiltBezierConfig,
            brushHardness = brushHardness,
            brushFlow = brushFlow,
            sizeVelocityBezierConfig = sizeVelocityBezierConfig,
            opacityVelocityBezierConfig = opacityVelocityBezierConfig,
            hardnessBezierConfig = hardnessBezierConfig,
            hardnessVelocityBezierConfig = hardnessVelocityBezierConfig,
            flowBezierConfig = flowBezierConfig,
            flowVelocityBezierConfig = flowVelocityBezierConfig,
            grainType = grainType,
            grainScale = grainScale,
            grainDepth = grainDepth,
            particleNoise = particleNoise,
            wetness = wetness,
            multiply = multiply,
            scratch = previewScratch
        ).asImageBitmap()
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusCard))
            .background(Color(previewBgInt))
            .border(1.dp, MiltonUiTokens.BorderDefault, RoundedCornerShape(MiltonUiTokens.RadiusCard))
    ) {
        Image(
            bitmap = previewBitmap,
            contentDescription = "Stroke Preview",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds
        )
    }
}

/**
 * Compact curve toggle button next to Size, Opacity, Hardness, Tilt, and Flow scrubbers.
 */
@Composable
fun CurveToggleButton(
    isActive: Boolean,
    activeColor: Color = MiltonUiTokens.AccentPrimary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(30.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .background(if (isActive) activeColor.copy(alpha = 0.22f) else MiltonUiTokens.SurfaceControl)
            .border(
                width = if (isActive) 1.5.dp else 1.dp,
                color = if (isActive) activeColor else MiltonUiTokens.BorderDefault,
                shape = RoundedCornerShape(MiltonUiTokens.RadiusControl)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(15.dp)) {
            val w = size.width
            val h = size.height
            val path = Path().apply {
                moveTo(2f, h - 2f)
                cubicTo(w * 0.35f, h * 0.85f, w * 0.65f, h * 0.15f, w - 2f, 2f)
            }
            drawPath(
                path = path,
                color = if (isActive) activeColor else MiltonUiTokens.TextSecondary,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
            drawCircle(
                color = if (isActive) activeColor else MiltonUiTokens.TextPrimary,
                radius = 2.2.dp.toPx(),
                center = Offset(w * 0.5f, h * 0.5f)
            )
        }
    }
}

@Composable
private fun PresetChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(22.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
            .background(
                if (isSelected) MiltonUiTokens.AccentPrimaryContainer
                else MiltonUiTokens.SurfaceControl
            )
            .border(
                width = if (isSelected) 1.25.dp else 1.dp,
                color = if (isSelected) MiltonUiTokens.AccentPrimary else MiltonUiTokens.BorderDefault,
                shape = RoundedCornerShape(MiltonUiTokens.RadiusChip)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextSecondary,
                maxLines = 1
            )
            if (onDelete != null) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(0x28FFFFFF))
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Delete Preset",
                        tint = MiltonUiTokens.TextPrimary,
                        modifier = Modifier.size(9.dp)
                    )
                }
            }
        }
    }
}

/**
 * Draggable, collapsible, vertically scrollable Tool Parameters floating window.
 */
@Composable
fun ToolParametersFloatingWindow(
    brushType: BrushType,
    brushSize: Float,
    onBrushSizeChange: (Float) -> Unit,
    brushOpacity: Float,
    onBrushOpacityChange: (Float) -> Unit,
    brushHardness: Float = 0.70f,
    onBrushHardnessChange: (Float) -> Unit = {},
    brushTilt: Float = 0.50f,
    onBrushTiltChange: (Float) -> Unit = {},
    brushFlow: Float = 1.0f,
    onBrushFlowChange: (Float) -> Unit = {},
    brushStabilizer: Float = 0.0f,
    onBrushStabilizerChange: (Float) -> Unit = {},
    brushColorRgb: Int,
    sizeBezierConfig: BezierControlPoints,
    onSizeBezierConfigChange: (BezierControlPoints) -> Unit,
    sizeVelocityBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    onSizeVelocityBezierConfigChange: (BezierControlPoints) -> Unit = {},
    opacityBezierConfig: BezierControlPoints,
    onOpacityBezierConfigChange: (BezierControlPoints) -> Unit,
    opacityVelocityBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    onOpacityVelocityBezierConfigChange: (BezierControlPoints) -> Unit = {},
    hardnessBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    onHardnessBezierConfigChange: (BezierControlPoints) -> Unit = {},
    hardnessVelocityBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    onHardnessVelocityBezierConfigChange: (BezierControlPoints) -> Unit = {},
    flowBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    onFlowBezierConfigChange: (BezierControlPoints) -> Unit = {},
    flowVelocityBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    onFlowVelocityBezierConfigChange: (BezierControlPoints) -> Unit = {},
    tiltBezierConfig: BezierControlPoints = BezierControlPoints(),
    onTiltBezierConfigChange: (BezierControlPoints) -> Unit = {},
    grainType: Int = BrushDefaults.GRAIN_MEDIUM,
    onGrainTypeChange: (Int) -> Unit = {},
    grainScale: Float = 1.0f,
    onGrainScaleChange: (Float) -> Unit = {},
    grainDepth: Float = 0.60f,
    onGrainDepthChange: (Float) -> Unit = {},
    particleNoise: Float = BrushDefaults.DEFAULT_PARTICLE_NOISE,
    onParticleNoiseChange: (Float) -> Unit = {},
    minDensity: Float = BrushDefaults.DEFAULT_MIN_DENSITY,
    onMinDensityChange: (Float) -> Unit = {},
    maxDensity: Float = BrushDefaults.DEFAULT_MAX_DENSITY,
    onMaxDensityChange: (Float) -> Unit = {},
    brushWetness: Float = BrushDefaults.getDefaultWetness(BrushType.PENCIL),
    onBrushWetnessChange: (Float) -> Unit = {},
    brushMultiply: Float = BrushDefaults.getDefaultMultiply(BrushType.PENCIL),
    onBrushMultiplyChange: (Float) -> Unit = {},
    activePreset: String = BrushDefaults.DEFAULT_GRAPHITE_PRESET,
    onSelectGraphitePreset: (GraphitePreset) -> Unit = {},
    customPresets: List<GraphitePreset> = emptyList(),
    onSaveCustomPreset: (String) -> Unit = {},
    onDeleteCustomPreset: (String) -> Unit = {},
    onTextInputActiveChanged: (Boolean) -> Unit = {},
    onClose: () -> Unit,
    containerWidth: Int,
    containerHeight: Int,
    state: FloatingWindowState,
    onBringToFront: () -> Unit = {},
    onDragFinished: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var activeAccordion by remember { mutableStateOf(AccordionPanel.NONE) }
    var sizeInputSource by remember { mutableStateOf(CurveInputSource.PRESSURE) }
    var opacityInputSource by remember { mutableStateOf(CurveInputSource.PRESSURE) }
    var hardnessInputSource by remember { mutableStateOf(CurveInputSource.PRESSURE) }
    var flowInputSource by remember { mutableStateOf(CurveInputSource.PRESSURE) }
    var isSavingPreset by remember { mutableStateOf(false) }
    var newPresetName by remember { mutableStateOf("") }
    var presetToDelete by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isSavingPreset) {
        onTextInputActiveChanged(isSavingPreset)
    }

    if (presetToDelete != null) {
        val nameToDelete = presetToDelete!!
        AlertDialog(
            onDismissRequest = { presetToDelete = null },
            title = {
                Text(
                    text = "Delete Preset",
                    color = MiltonUiTokens.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Delete \"$nameToDelete\"? This cannot be undone.",
                    color = MiltonUiTokens.TextSecondary,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                        .background(MiltonUiTokens.AccentDestructive)
                        .clickable {
                            onDeleteCustomPreset(nameToDelete)
                            presetToDelete = null
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text("Delete", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                        .background(MiltonUiTokens.SurfaceControl)
                        .clickable { presetToDelete = null }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text("Cancel", color = MiltonUiTokens.TextSecondary, fontSize = 11.sp)
                }
            },
            containerColor = MiltonUiTokens.SurfaceDialog,
            shape = RoundedCornerShape(MiltonUiTokens.RadiusDialog)
        )
    }

    val density = LocalDensity.current
    val maxBodyHeightDp = remember(containerHeight, density) {
        if (containerHeight > 0) {
            with(density) { (containerHeight * 0.72f).toDp() }.coerceIn(220.dp, 620.dp)
        } else {
            520.dp
        }
    }

    DraggableFloatingWindow(
        title = brushType.displayName,
        onClose = onClose,
        containerWidth = containerWidth,
        containerHeight = containerHeight,
        state = state,
        onBringToFront = onBringToFront,
        onDragFinished = onDragFinished,
        modifier = modifier.width(216.dp),
        headerActions = {
            val tint = MiltonUiTokens.AccentPrimary
            when (brushType) {
                BrushType.PEN -> PenIcon(tint = tint, modifier = Modifier.size(14.dp))
                BrushType.PENCIL -> PaintbrushIcon(tint = tint, modifier = Modifier.size(14.dp))
                BrushType.PAINTBRUSH -> PaintbrushIcon(tint = tint, modifier = Modifier.size(14.dp))
                BrushType.ERASER -> EraserIcon(tint = tint, modifier = Modifier.size(14.dp))
                BrushType.LASSO -> LassoIcon(tint = tint, modifier = Modifier.size(14.dp))
                BrushType.LIQUIFY -> LiquifyIcon(tint = tint, modifier = Modifier.size(14.dp))
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxBodyHeightDp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (brushType == BrushType.LASSO) {
                InfoHintCard("Draw around elements with stylus to select & transform.\n\nOpen Layers menu to select multiple layers.")
            } else if (brushType == BrushType.LIQUIFY) {
                InfoHintCard("Draw around elements to begin Liquify deformation.\n\nModes: Push, Bloat, Pinch, Twirl CW/CCW, and Smooth.")
            } else {
                // 2-row horizontal graphite preset selector with inline Save
                if (brushType == BrushType.PENCIL) {
                    val allPresets = remember(customPresets) {
                        BrushDefaults.GRAPHITE_PRESETS + customPresets
                    }
                    val row1 = remember(allPresets) { allPresets.filterIndexed { i, _ -> i % 2 == 0 } }
                    val row2 = remember(allPresets) { allPresets.filterIndexed { i, _ -> i % 2 != 0 } }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(row1 to (row1.size <= row2.size), row2 to (row1.size > row2.size)).forEach { (items, showSaveHere) ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    items.forEach { preset ->
                                        PresetChip(
                                            label = preset.name,
                                            isSelected = activePreset == preset.name,
                                            onClick = { onSelectGraphitePreset(preset) },
                                            onDelete = if (preset.isCustom) ({ presetToDelete = preset.name }) else null
                                        )
                                    }
                                    if (showSaveHere) {
                                        Box(
                                            modifier = Modifier
                                                .height(22.dp)
                                                .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                                                .background(
                                                    if (isSavingPreset) MiltonUiTokens.AccentPrimaryContainer
                                                    else MiltonUiTokens.SurfaceControl
                                                )
                                                .border(
                                                    width = 1.dp,
                                                    color = if (isSavingPreset) MiltonUiTokens.AccentPrimary else MiltonUiTokens.BorderStrong,
                                                    shape = RoundedCornerShape(MiltonUiTokens.RadiusChip)
                                                )
                                                .clickable { isSavingPreset = !isSavingPreset }
                                                .padding(horizontal = 7.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Add,
                                                    contentDescription = "Save Preset",
                                                    tint = if (isSavingPreset) MiltonUiTokens.AccentPrimarySoft else MiltonUiTokens.TextSecondary,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                                Text(
                                                    text = "Save",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isSavingPreset) MiltonUiTokens.AccentPrimarySoft else MiltonUiTokens.TextSecondary,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = isSavingPreset) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
                                    .background(MiltonUiTokens.SurfaceInset)
                                    .border(1.dp, MiltonUiTokens.AccentPrimary.copy(alpha = 0.65f), RoundedCornerShape(MiltonUiTokens.RadiusControl))
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                BasicTextField(
                                    value = newPresetName,
                                    onValueChange = { newPresetName = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = MiltonUiTokens.TextPrimary,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    cursorBrush = SolidColor(MiltonUiTokens.AccentPrimary),
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { innerTextField ->
                                        if (newPresetName.isEmpty()) {
                                            Text(
                                                text = "Preset name...",
                                                color = MiltonUiTokens.TextMuted,
                                                fontSize = 10.5.sp
                                            )
                                        }
                                        innerTextField()
                                    }
                                )
                                Box(
                                    modifier = Modifier
                                        .height(20.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(MiltonUiTokens.AccentPrimary)
                                        .clickable {
                                            val trimmed = newPresetName.trim()
                                            if (trimmed.isNotEmpty()) {
                                                onSaveCustomPreset(trimmed)
                                                newPresetName = ""
                                                isSavingPreset = false
                                            }
                                        }
                                        .padding(horizontal = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Save", color = Color(0xFF0E1218), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .height(20.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(MiltonUiTokens.SurfaceControl)
                                        .clickable {
                                            newPresetName = ""
                                            isSavingPreset = false
                                        }
                                        .padding(horizontal = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("✕", color = MiltonUiTokens.TextSecondary, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }

                // Live procedural grain/noise/dynamics stroke preview
                StrokePreviewBox(
                    brushType = brushType,
                    brushSize = brushSize,
                    brushOpacity = brushOpacity,
                    brushColorRgb = brushColorRgb,
                    sizeBezierConfig = sizeBezierConfig,
                    opacityBezierConfig = opacityBezierConfig,
                    brushTilt = brushTilt,
                    tiltBezierConfig = tiltBezierConfig,
                    brushHardness = brushHardness,
                    brushFlow = brushFlow,
                    sizeVelocityBezierConfig = sizeVelocityBezierConfig,
                    opacityVelocityBezierConfig = opacityVelocityBezierConfig,
                    hardnessBezierConfig = hardnessBezierConfig,
                    hardnessVelocityBezierConfig = hardnessVelocityBezierConfig,
                    flowBezierConfig = flowBezierConfig,
                    flowVelocityBezierConfig = flowVelocityBezierConfig,
                    grainType = grainType,
                    grainScale = grainScale,
                    grainDepth = grainDepth,
                    particleNoise = particleNoise,
                    wetness = brushWetness,
                    multiply = brushMultiply
                )

                // 1. Size + Curve
                ScrubberWithCurveRow(
                    label = "Size",
                    value = brushSize,
                    onValueChange = onBrushSizeChange,
                    valueRange = 1f..1000f,
                    unit = "px",
                    displayDecimals = 1,
                    isCurveOpen = activeAccordion == AccordionPanel.SIZE_CURVE,
                    onToggleCurve = {
                        activeAccordion = if (activeAccordion == AccordionPanel.SIZE_CURVE) AccordionPanel.NONE else AccordionPanel.SIZE_CURVE
                    },
                    onTextInputActiveChanged = onTextInputActiveChanged
                )
                AnimatedVisibility(visible = activeAccordion == AccordionPanel.SIZE_CURVE) {
                    BezierCurveGraph(
                        config = if (sizeInputSource == CurveInputSource.PRESSURE) sizeBezierConfig else sizeVelocityBezierConfig,
                        onConfigChange = if (sizeInputSource == CurveInputSource.PRESSURE) onSizeBezierConfigChange else onSizeVelocityBezierConfigChange,
                        inputSource = sizeInputSource,
                        onInputSourceChange = { sizeInputSource = it },
                        curveColor = MiltonUiTokens.AccentPrimary
                    )
                }

                // 2. Opacity + Curve
                ScrubberWithCurveRow(
                    label = "Opacity",
                    value = brushOpacity * 100f,
                    onValueChange = { onBrushOpacityChange(it / 100f) },
                    valueRange = 1f..100f,
                    unit = "%",
                    displayDecimals = 0,
                    isCurveOpen = activeAccordion == AccordionPanel.OPACITY_CURVE,
                    onToggleCurve = {
                        activeAccordion = if (activeAccordion == AccordionPanel.OPACITY_CURVE) AccordionPanel.NONE else AccordionPanel.OPACITY_CURVE
                    },
                    onTextInputActiveChanged = onTextInputActiveChanged
                )
                AnimatedVisibility(visible = activeAccordion == AccordionPanel.OPACITY_CURVE) {
                    BezierCurveGraph(
                        config = if (opacityInputSource == CurveInputSource.PRESSURE) opacityBezierConfig else opacityVelocityBezierConfig,
                        onConfigChange = if (opacityInputSource == CurveInputSource.PRESSURE) onOpacityBezierConfigChange else onOpacityVelocityBezierConfigChange,
                        inputSource = opacityInputSource,
                        onInputSourceChange = { opacityInputSource = it },
                        curveColor = MiltonUiTokens.AccentPrimary
                    )
                }

                // 3. Hardness + Curve (with subtle graphite grade readout for Pencil)
                ScrubberWithCurveRow(
                    label = "Hardness",
                    value = brushHardness * 100f,
                    onValueChange = { onBrushHardnessChange(it / 100f) },
                    valueRange = 5f..98f,
                    unit = "%",
                    displayDecimals = 0,
                    displaySuffix = if (brushType == BrushType.PENCIL) " (${LEAD_GRADES[hardnessToGradeIndex(brushHardness)]})" else null,
                    isCurveOpen = activeAccordion == AccordionPanel.HARDNESS_CURVE,
                    onToggleCurve = {
                        activeAccordion = if (activeAccordion == AccordionPanel.HARDNESS_CURVE) AccordionPanel.NONE else AccordionPanel.HARDNESS_CURVE
                    },
                    onTextInputActiveChanged = onTextInputActiveChanged
                )
                AnimatedVisibility(visible = activeAccordion == AccordionPanel.HARDNESS_CURVE) {
                    BezierCurveGraph(
                        config = if (hardnessInputSource == CurveInputSource.PRESSURE) hardnessBezierConfig else hardnessVelocityBezierConfig,
                        onConfigChange = if (hardnessInputSource == CurveInputSource.PRESSURE) onHardnessBezierConfigChange else onHardnessVelocityBezierConfigChange,
                        inputSource = hardnessInputSource,
                        onInputSourceChange = { hardnessInputSource = it },
                        curveColor = MiltonUiTokens.AccentPrimary
                    )
                }

                if (brushType == BrushType.PENCIL) {
                    ValueDragControl(
                        label = "Noise",
                        value = particleNoise * 100f,
                        onValueChange = { onParticleNoiseChange(it / 100f) },
                        valueRange = 0f..100f,
                        unit = "%",
                        displayDecimals = 0,
                        onTextInputActiveChanged = onTextInputActiveChanged
                    )

                    ScrubberWithCurveRow(
                        label = "Tilt",
                        value = brushTilt * 100f,
                        onValueChange = { onBrushTiltChange(it / 100f) },
                        valueRange = 0f..200f,
                        unit = "%",
                        displayDecimals = 0,
                        isCurveOpen = activeAccordion == AccordionPanel.TILT_CURVE,
                        onToggleCurve = {
                            activeAccordion = if (activeAccordion == AccordionPanel.TILT_CURVE) AccordionPanel.NONE else AccordionPanel.TILT_CURVE
                        },
                        onTextInputActiveChanged = onTextInputActiveChanged
                    )
                    AnimatedVisibility(visible = activeAccordion == AccordionPanel.TILT_CURVE) {
                        BezierCurveGraph(
                            config = tiltBezierConfig,
                            onConfigChange = onTiltBezierConfigChange,
                            curveColor = MiltonUiTokens.AccentPrimary
                        )
                    }

                    // Paper Texture Collapsible Card
                    val grainNames = BrushDefaults.GRAIN_NAMES
                    val currentGrainName = grainNames.getOrElse(grainType) { "Medium" }
                    val isTextureExpanded = activeAccordion == AccordionPanel.PAPER_TEXTURE

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(30.dp)
                            .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
                            .background(MiltonUiTokens.SurfaceControl)
                            .border(
                                1.dp,
                                if (isTextureExpanded) MiltonUiTokens.AccentPrimary else MiltonUiTokens.BorderDefault,
                                RoundedCornerShape(MiltonUiTokens.RadiusControl)
                            )
                            .clickable {
                                activeAccordion = if (isTextureExpanded) AccordionPanel.NONE else AccordionPanel.PAPER_TEXTURE
                            }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Paper Texture",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiltonUiTokens.TextSecondary
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = currentGrainName,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MiltonUiTokens.AccentPrimarySoft
                                )
                                Icon(
                                    imageVector = if (isTextureExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (isTextureExpanded) "Collapse" else "Expand",
                                    tint = MiltonUiTokens.AccentPrimarySoft,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = isTextureExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(MiltonUiTokens.RadiusCard))
                                .background(MiltonUiTokens.SurfaceInset)
                                .border(1.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusCard))
                                .padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            listOf(
                                listOf(0 to "Smooth", 1 to "Medium", 2 to "Rough"),
                                listOf(3 to "Canvas", 4 to "Laid")
                            ).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    rowItems.forEach { (id, name) ->
                                        PresetChip(
                                            label = name,
                                            isSelected = grainType == id,
                                            onClick = { onGrainTypeChange(id) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }

                            ValueDragControl(
                                label = "Scale",
                                value = grainScale * 100f,
                                onValueChange = { onGrainScaleChange(it / 100f) },
                                valueRange = 25f..400f,
                                unit = "%",
                                displayDecimals = 0,
                                height = 28.dp,
                                onTextInputActiveChanged = onTextInputActiveChanged
                            )

                            ValueDragControl(
                                label = "Depth",
                                value = grainDepth * 100f,
                                onValueChange = { onGrainDepthChange(it / 100f) },
                                valueRange = 0f..100f,
                                unit = "%",
                                displayDecimals = 0,
                                height = 28.dp,
                                onTextInputActiveChanged = onTextInputActiveChanged
                            )
                        }
                    }

                    // Flow + Curve
                    ScrubberWithCurveRow(
                        label = "Flow",
                        value = brushFlow * 100f,
                        onValueChange = { onBrushFlowChange(it / 100f) },
                        valueRange = 1f..100f,
                        unit = "%",
                        displayDecimals = 0,
                        isCurveOpen = activeAccordion == AccordionPanel.FLOW_CURVE,
                        onToggleCurve = {
                            activeAccordion = if (activeAccordion == AccordionPanel.FLOW_CURVE) AccordionPanel.NONE else AccordionPanel.FLOW_CURVE
                        },
                        onTextInputActiveChanged = onTextInputActiveChanged
                    )
                    AnimatedVisibility(visible = activeAccordion == AccordionPanel.FLOW_CURVE) {
                        BezierCurveGraph(
                            config = if (flowInputSource == CurveInputSource.PRESSURE) flowBezierConfig else flowVelocityBezierConfig,
                            onConfigChange = if (flowInputSource == CurveInputSource.PRESSURE) onFlowBezierConfigChange else onFlowVelocityBezierConfigChange,
                            inputSource = flowInputSource,
                            onInputSourceChange = { flowInputSource = it },
                            curveColor = MiltonUiTokens.AccentPrimary
                        )
                    }

                    // Wetness (capillary valley pooling, fiber bleed, and contour drying edge)
                    ValueDragControl(
                        label = "Wetness",
                        value = brushWetness * 100f,
                        onValueChange = { onBrushWetnessChange(it / 100f) },
                        valueRange = 0f..100f,
                        unit = "%",
                        displayDecimals = 0,
                        onTextInputActiveChanged = onTextInputActiveChanged
                    )
                }

                // Multiply (additive-free subtractive pigment multiplication across and within strokes)
                if (brushType != BrushType.ERASER) {
                    ValueDragControl(
                        label = "Multiply",
                        value = brushMultiply * 100f,
                        onValueChange = { onBrushMultiplyChange(it / 100f) },
                        valueRange = 0f..100f,
                        unit = "%",
                        displayDecimals = 0,
                        onTextInputActiveChanged = onTextInputActiveChanged
                    )
                }

                // StreamLine
                ValueDragControl(
                    label = "StreamLine",
                    value = brushStabilizer * 100f,
                    onValueChange = { onBrushStabilizerChange(it / 100f) },
                    valueRange = 0f..100f,
                    unit = "%",
                    displayDecimals = 0,
                    onTextInputActiveChanged = onTextInputActiveChanged
                )
            }
        }
    }
}

@Composable
private fun InfoHintCard(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .background(MiltonUiTokens.SurfaceControl)
            .border(1.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .padding(8.dp)
    ) {
        Text(
            text = message,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            color = MiltonUiTokens.TextSecondary
        )
    }
}

@Composable
private fun ScrubberWithCurveRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    unit: String,
    displayDecimals: Int,
    displaySuffix: String? = null,
    isCurveOpen: Boolean,
    onToggleCurve: () -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ValueDragControl(
            label = label,
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            unit = unit,
            displayDecimals = displayDecimals,
            displaySuffix = displaySuffix,
            onTextInputActiveChanged = onTextInputActiveChanged,
            modifier = Modifier.weight(1f)
        )
        CurveToggleButton(
            isActive = isCurveOpen,
            activeColor = MiltonUiTokens.AccentPrimary,
            onClick = onToggleCurve
        )
    }
}
