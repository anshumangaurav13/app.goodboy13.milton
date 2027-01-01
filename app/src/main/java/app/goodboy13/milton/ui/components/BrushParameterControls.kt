package app.goodboy13.milton.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.core.brush.TipRotation
import app.goodboy13.milton.core.brush.TipMasks
import app.goodboy13.milton.core.constants.BrushDefaults
import app.goodboy13.milton.core.constants.GraphitePreset
import app.goodboy13.milton.ui.rail.FavoriteStar
import app.goodboy13.milton.ui.state.BrushFavorites
import app.goodboy13.milton.ui.state.BrushParamKey
import app.goodboy13.milton.ui.state.BrushPin
import app.goodboy13.milton.ui.state.BrushPresetDiff
import app.goodboy13.milton.ui.state.BrushStudioSessionMemory
import app.goodboy13.milton.ui.state.PresetFamily
import app.goodboy13.milton.core.model.BezierControlPoints
import app.goodboy13.milton.core.model.PressureCurveDefaults
import app.goodboy13.milton.ui.theme.MiltonPopoverSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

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
    height: Dp = 40.dp,
    onDragStateChanged: (Boolean) -> Unit = {},
    onTextInputActiveChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }
    var isEditingText by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val currentValueState = rememberUpdatedState(value)
    val onValueChangeState = rememberUpdatedState(onValueChange)
    val onDragState = rememberUpdatedState(onDragStateChanged)

    DisposableEffect(Unit) {
        onDispose {
            onTextInputActiveChanged(false)
            onDragState.value(false)
        }
    }

    LaunchedEffect(isEditingText) {
        onTextInputActiveChanged(isEditingText)
        if (isEditingText) {
            focusRequester.requestFocus()
        } else {
            keyboardController?.hide()
            focusManager.clearFocus()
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
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(if (isEditingText) MiltonUiTokens.Surface0 else MiltonUiTokens.Surface3)
            .then(
                if (isEditingText || isFocused) Modifier.border(2.5.dp, MiltonUiTokens.AccentHalo, RoundedCornerShape(MiltonUiTokens.RadiusInner))
                else if (isDragging) Modifier.border(1.dp, fillColor, RoundedCornerShape(MiltonUiTokens.RadiusInner))
                else Modifier
            )
            .semantics(mergeDescendants = !isEditingText) {
                if (!isEditingText) {
                    progressBarRangeInfo = ProgressBarRangeInfo(value, valueRange)
                    setProgress {
                        onValueChange(it.coerceIn(valueRange))
                        true
                    }
                }
            }
            .onKeyEvent { event ->
                if (isEditingText || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val step = if (displayDecimals == 0) 1f else 0.1f
                val next = when (event.key) {
                    Key.DirectionLeft -> value - step
                    Key.DirectionRight -> value + step
                    else -> return@onKeyEvent false
                }
                onValueChange(next.coerceIn(valueRange))
                true
            }
            .onFocusChanged { isFocused = it.isFocused }
            .focusable(enabled = !isEditingText)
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
                                        return@awaitEachGesture
                                    }
                                    decidedScrollVsDrag = true
                                    lockedScrub = true
                                    isDragging = true
                                    onDragState.value(true)
                                }
                            }

                            if (lockedScrub) {
                                val dx = curX - lastX
                                lastX = curX

                                val factor = if (unit == "°") {
                                    span / size.width.coerceAtLeast(1)
                                } else if (unit != "%" && span > 150f) {
                                    (0.03f + 0.0065f * accumulatedValue).coerceIn(0.03f, 7.0f)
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
                    if (lockedScrub) {
                        onDragState.value(false)
                    }
                    isDragging = false
                }
            }
    ) {
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.001f)
        val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .background(fillColor.copy(alpha = if (isDragging) 0.26f else 0.18f))
        )

        val tickX = ((maxWidth * fraction) - 2.dp).coerceIn(0.dp, (maxWidth - 2.dp).coerceAtLeast(0.dp))
        Box(
            modifier = Modifier
                .offset(x = tickX)
                .fillMaxHeight()
                .width(2.dp)
                .background(fillColor.copy(alpha = if (isDragging) 1f else 0.72f))
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = MiltonUiTokens.TypeLabel,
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
                            fontSize = MiltonUiTokens.TypeMono,
                            fontFamily = MiltonUiTokens.MonoFontFamily,
                            fontFeatureSettings = MiltonUiTokens.TabularNums,
                            fontWeight = FontWeight.SemiBold
                        ),
                        cursorBrush = SolidColor(fillColor),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (displayDecimals == 0) KeyboardType.Number else KeyboardType.Decimal,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { commitTextEdit() }),
                        modifier = Modifier
                            .width(56.dp)
                            .background(MiltonUiTokens.SurfaceInset, RoundedCornerShape(MiltonUiTokens.RadiusChip))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                            .focusRequester(focusRequester)
                    )
                    IconButton(
                        onClick = { commitTextEdit() },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Apply Value",
                            tint = MiltonUiTokens.AccentSuccess,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            } else {
                Text(
                    text = customValueText ?: "${formatValue(value)}${displaySuffix.orEmpty()}",
                    fontFamily = MiltonUiTokens.MonoFontFamily,
                    fontSize = MiltonUiTokens.TypeMono,
                    style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                    fontWeight = if (isDragging) FontWeight.Bold else FontWeight.Medium,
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
    var bestIndex = 11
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

// --- Procedural Stroke Preview Renderer ---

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

private fun evaluatePreviewPaperGrain(
    x: Float,
    y: Float,
    grainType: Int,
    grainScale: Float,
    grainRotationDeg: Float = 0.0f
): Float {
    val rad = grainRotationDeg * (PI.toFloat() / 180f)
    val cr = cos(rad)
    val sr = sin(rad)
    val rx = x * cr + y * sr
    val ry = -x * sr + y * cr
    val denom = (grainScale * 3.5f).coerceAtLeast(0.5f)
    val px = rx / denom
    val py = ry / denom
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
        5 -> {
            val jitter = (previewValueNoise(px * 0.45f, py * 0.45f) - 0.5f) * 0.40f
            val d1 = abs(previewFract((px + py) * 0.26f + jitter) - 0.5f) * 2.0f
            val d2 = abs(previewFract((px - py) * 0.26f - jitter) - 0.5f) * 2.0f
            val line1 = previewSmoothstep(0.28f, 0.82f, d1)
            val line2 = previewSmoothstep(0.32f, 0.86f, d2)
            previewClamp01(min(line1, 1.0f + (line2 - 1.0f) * 0.72f))
        }
        6 -> {
            var hpx = px * 0.32f
            val hpy = py * 0.32f
            val row = floor(hpy)
            hpx += ((row % 2f + 2f) % 2f) * 0.5f
            val cx = previewFract(hpx) - 0.5f
            val cy = previewFract(hpy) - 0.5f
            previewSmoothstep(0.46f, 0.16f, hypot(cx, cy))
        }
        7 -> {
            val s1 = previewHash12(floor(px * 2.6f), floor(py * 2.6f))
            val s2 = previewValueNoise(px * 1.4f, py * 1.4f)
            val sp = previewSmoothstep(0.35f, 0.85f, s1)
            previewClamp01(sp * 0.62f + s2 * 0.38f)
        }
        8 -> {
            val n = previewValueNoise(px * 0.18f, py * 0.65f)
            val ring = sin((py * 0.55f + n * 4.8f) * 3.141592f) * 0.5f + 0.5f
            val fineFiber = previewValueNoise(px * 0.5f, py * 3.2f) * 0.24f
            previewClamp01(previewSmoothstep(0.15f, 0.85f, ring) * 0.78f + fineFiber)
        }
        9 -> {
            val tpx = px * 0.65f
            val tpy = py * 0.65f
            val diag = abs(previewFract(tpx * 0.45f + floor(tpy * 2.0f) * 0.22f) - 0.5f) * 2.0f
            val thread = previewSmoothstep(0.15f, 0.85f, sin(tpy * 6.283185f) * 0.5f + 0.5f)
            val micro = previewValueNoise(px * 1.8f, py * 1.8f) * 0.18f
            previewClamp01((diag * 0.55f + thread * 0.45f) * 0.85f + micro)
        }
        10 -> {
            val low = previewValueNoise(px * 0.32f, py * 0.32f)
            val wx = px + low * 1.6f
            val wy = py + previewValueNoise(px * 0.32f + 7.1f, py * 0.32f + 13.7f) * 1.6f
            val f1 = previewValueNoise(wx * 0.9f, wy * 0.9f)
            val f2 = previewValueNoise(wx * 2.1f, wy * 2.1f)
            previewSmoothstep(0.18f, 0.84f, low * 0.40f + f1 * 0.42f + f2 * 0.18f)
        }
        11 -> {
            val rxSpan = 1.0f
            val rySpan = 1.7320508f
            val hx = rxSpan * 0.5f
            val hy = rySpan * 0.5f
            val gpx = px * 0.36f
            val gpy = py * 0.36f
            fun modPos(v: Float, m: Float) = v - floor(v / m) * m
            val ax = modPos(gpx, rxSpan) - hx
            val ay = modPos(gpy, rySpan) - hy
            val bx = modPos(gpx - hx, rxSpan) - hx
            val by = modPos(gpy - hy, rySpan) - hy
            val useA = (ax * ax + ay * ay) < (bx * bx + by * by)
            val gvx = if (useA) ax else bx
            val gvy = if (useA) ay else by
            val normLen = sqrt(rxSpan * rxSpan + rySpan * rySpan)
            val nDot = abs(gvx) * (rxSpan / normLen) + abs(gvy) * (rySpan / normLen)
            val edgeDist = 0.5f - maxOf(abs(gvx), nDot)
            val cellShade = previewSmoothstep(0.02f, 0.24f, edgeDist)
            val tooth = previewValueNoise(px * 1.3f, py * 1.3f) * 0.20f
            previewClamp01(cellShade * 0.82f + tooth)
        }
        else -> previewValueNoise(px, py)
    }
}

// Four exact rotations occupy about 383 KiB, including all twelve paper types.
private val paperPreviews = android.util.LruCache<Float, Map<Int, ImageBitmap>>(4)

private fun renderGrainThumbnailBitmap(
    grainType: Int,
    grainRotationDeg: Float,
    width: Int = 60,
    height: Int = 34
): ImageBitmap {
    val pixels = IntArray(width * height)
    val cx = width * 0.5f
    val cy = height * 0.5f
    for (y in 0 until height) {
        val row = y * width
        for (x in 0 until width) {
            val v = evaluatePreviewPaperGrain(
                x = (x - cx) * 1.75f,
                y = (y - cy) * 1.75f,
                grainType = grainType,
                grainScale = 1.0f,
                grainRotationDeg = grainRotationDeg
            )
            // Render rich cream-to-graphite tonal swatch so fine teeth and lines pop clearly
            val tone = (36f + v * 196f).roundToInt().coerceIn(0, 255)
            val r = (tone * 248 / 255).coerceIn(0, 255)
            val g = (tone * 245 / 255).coerceIn(0, 255)
            val b = (tone * 238 / 255).coerceIn(0, 255)
            pixels[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bmp.setPixels(pixels, 0, width, 0, 0, width, height)
    return bmp.asImageBitmap()
}

private class StrokePreviewScratch(val width: Int, val height: Int) {
    private val count = width * height
    val pixels = IntArray(count)
    val alphaAccum = FloatArray(count)
    val baseAlpha = FloatArray(count)
    val basePremulR = FloatArray(count)
    val basePremulG = FloatArray(count)
    val basePremulB = FloatArray(count)
    val renderLock = Mutex()
    private var grainType = -1
    private var grainScale = Float.NaN
    private var grainRotation = Float.NaN
    private val grainCache = FloatArray(count)

    fun grainFor(type: Int, scale: Float, rotation: Float): FloatArray {
        if (type != grainType || scale != grainScale || rotation != grainRotation) {
            grainCache.fill(-1f)
            grainType = type
            grainScale = scale
            grainRotation = rotation
        }
        return grainCache
    }
    val heightAccum = FloatArray(count)
    val bitmaps = arrayOf(
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888),
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    )
    var activeBufferIdx = 0
}

private suspend fun renderStrokePreviewIntoScratch(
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
    tip: BrushTip,
    tipDegrees: Float,
    grainType: Int,
    grainScale: Float,
    grainDepth: Float,
    grainRotation: Float,
    particleNoise: Float,
    wetness: Float,
    multiply: Float,
    pooling: Float = 0f,
    skip: Float = 0f,
    jitter: Float = 0f,
    paperBite: Float = 0f,
    colorMix: Float = 0f,
    impasto: Float = 0f,
    customSpacing: Float = BrushDefaults.getDefaultSpacing(brushType),
    scratch: StrokePreviewScratch
): Bitmap {
    val width = scratch.width
    val height = scratch.height
    val pixels = scratch.pixels
    val alphaAccum = scratch.alphaAccum
    val baseAlpha = scratch.baseAlpha
    val basePremulR = scratch.basePremulR
    val basePremulG = scratch.basePremulG
    val basePremulB = scratch.basePremulB
    val grainCache = scratch.grainFor(grainType, grainScale, grainRotation)

    pixels.fill(bgColorInt)
    alphaAccum.fill(0f)
    baseAlpha.fill(0f)
    basePremulR.fill(0f)
    basePremulG.fill(0f)
    basePremulB.fill(0f)
    scratch.heightAccum.fill(0f)

    val sr = (strokeColorInt ushr 16) and 0xFF
    val sg = (strokeColorInt ushr 8) and 0xFF
    val sb = strokeColorInt and 0xFF
    val br = (bgColorInt ushr 16) and 0xFF
    val bg = (bgColorInt ushr 8) and 0xFF
    val bb = bgColorInt and 0xFF

    if (multiply > 0.005f || colorMix > 0.005f || wetness > 0.005f) {
        val swatchX0 = (width * 0.42f).toInt()
        val swatchX1 = (width * 0.62f).toInt()
        val swatchY0 = (height * 0.14f).toInt()
        val swatchY1 = (height * 0.86f).toInt()
        val swatchA = 0.34f
        val swatchR = 232 / 255f
        val swatchG = 148 / 255f
        val swatchB = 34 / 255f
        val invSw = 1f - swatchA
        val swOutR = (swatchR * swatchA * 255f + br * invSw).roundToInt().coerceIn(0, 255)
        val swOutG = (swatchG * swatchA * 255f + bg * invSw).roundToInt().coerceIn(0, 255)
        val swOutB = (swatchB * swatchA * 255f + bb * invSw).roundToInt().coerceIn(0, 255)
        val swOutInt = (0xFF shl 24) or (swOutR shl 16) or (swOutG shl 8) or swOutB
        for (py in swatchY0 until swatchY1) {
            val rowIdx = py * width
            for (px in swatchX0 until swatchX1) {
                val idx = rowIdx + px
                baseAlpha[idx] = swatchA
                basePremulR[idx] = swatchR * swatchA
                basePremulG[idx] = swatchG * swatchA
                basePremulB[idx] = swatchB * swatchA
                pixels[idx] = swOutInt
            }
        }
    }

    val startX = width * 0.08f
    val startY = height * 0.72f
    val endX = width * 0.92f
    val endY = height * 0.28f
    val cp1X = width * 0.34f
    val cp1Y = height * 0.08f
    val cp2X = width * 0.66f
    val cp2Y = height * 0.92f

    val radians = tipDegrees * (PI.toFloat() / 180f)
    val cosTip = cos(radians)
    val sinTip = sin(radians)
    val spacing = tip.spacing(if (brushType == BrushType.PAINTBRUSH) customSpacing else BrushDefaults.getDefaultSpacing(brushType))
    var t = 0f
    var i = 0
    while (t <= 1f) {
        currentCoroutineContext().ensureActive()
        val omt = 1f - t
        val baseCx = omt * omt * omt * startX + 3f * omt * omt * t * cp1X + 3f * omt * t * t * cp2X + t * t * t * endX
        val baseCy = omt * omt * omt * startY + 3f * omt * omt * t * cp1Y + 3f * omt * t * t * cp2Y + t * t * t * endY
        val dtx = 3f * omt * omt * (cp1X - startX) + 6f * omt * t * (cp2X - cp1X) + 3f * t * t * (endX - cp2X)
        val dty = 3f * omt * omt * (cp1Y - startY) + 6f * omt * t * (cp2Y - cp1Y) + 3f * t * t * (endY - cp2Y)
        val dtLen = hypot(dtx, dty).coerceAtLeast(1e-4f)
        val fwdX = dtx / dtLen
        val fwdY = dty / dtLen
        val perpX = -fwdY
        val perpY = fwdX

        val rawP = sin(t * PI.toFloat()).coerceIn(0.05f, 1.0f)
        val rawV = (0.10f + 0.85f * t).coerceIn(0.0f, 1.0f)

        // Approximate stroke kinematics in preview: dry start + fast light end skip; slow start/bend pooling
        val previewStartPool = (1f - previewSmoothstep(0f, 0.14f, t)) * pooling * 0.55f
        val previewBendPool = previewSmoothstep(0.42f, 0.50f, t) * (1f - previewSmoothstep(0.50f, 0.58f, t)) * pooling * 0.45f
        val poolF = if (brushType == BrushType.ERASER) 0f else previewClamp01(maxOf(previewStartPool, previewBendPool))
        val previewDryStart = (1f - previewSmoothstep(0f, 0.12f, t)) * skip * 0.65f
        val previewFastSkip = previewSmoothstep(0.68f, 0.96f, rawV) * (1f - rawP * 0.55f) * skip * (0.55f + 0.45f * (sin(t * 36f) * 0.5f + 0.5f))
        val skipF = if (brushType == BrushType.ERASER) 0f else previewClamp01(maxOf(previewDryStart, previewFastSkip) * (1f - poolF * 0.9f))

        val mappedSizeP = (sizeBezierConfig.solveY(rawP) * sizeVelocityBezierConfig.solveY(rawV)).coerceIn(0f, 1f)
        val maxAlpha = (brushOpacity * opacityBezierConfig.maxPercent.coerceIn(0f, 1f)).coerceIn(0.001f, 1.0f)
        val minAlpha = opacityBezierConfig.minPercent.coerceIn(0f, 1f).coerceAtMost(maxAlpha)
        val normOpacityY = opacityBezierConfig.solveNormalizedY(rawP)
        val baseAlphaVal = (minAlpha + (maxAlpha - minAlpha) * normOpacityY) * opacityVelocityBezierConfig.solveY(rawV)
        val isPaint = brushType == BrushType.PAINTBRUSH
        val isSketch = brushType == BrushType.PENCIL
        val flowFactor = if (isSketch || isPaint) {
            (brushFlow * flowBezierConfig.solveY(rawP) * flowVelocityBezierConfig.solveY(rawV)).coerceIn(0f, 1f)
        } else 1f
        val jAlpha = if (brushType == BrushType.ERASER || isPaint) 0f else jitter
        val hLat = (previewHash12(i * 3.17f, 11.7f) * 2f - 1f) * jAlpha
        val hRad = (previewHash12(i * 7.41f, 23.3f) * 2f - 1f) * jAlpha
        val dabAlpha = if (isPaint) {
            val f = flowFactor
            val s = spacing.coerceIn(0.02f, 0.35f)
            if (f >= 0.98f) f else {
                val comp = 1f - (1f - f.coerceAtMost(0.999f)).toDouble().pow((s * 2.0).toDouble()).toFloat()
                val blendT = previewSmoothstep(0.82f, 0.98f, f)
                previewClamp01(comp * (1f - blendT) + f * blendT)
            }
        } else {
            previewClamp01((baseAlphaVal + (1f - baseAlphaVal) * 0.48f * poolF) * flowFactor * (1f + 0.45f * poolF) * (1f - 0.45f * skipF))
        }

        val tiltResponse = if (isSketch || isPaint) tiltBezierConfig.solveY(rawP * 0.28f) else 0f
        val tiltFactor = 1f + tiltResponse * brushTilt * 3.5f
        // Scale down by sqrt(2) to keep preview thickness steady after 2x world sizing for 50% zoom.
        val baseRadius = (sqrt(brushSize) * 1.17f * mappedSizeP * tiltFactor).coerceIn(1f, height * 0.42f)
        val radius = (baseRadius * (1f + 0.16f * hRad) * (1f + 0.34f * poolF)).coerceIn(1f, height * 0.45f)
        val cx = baseCx + perpX * (hLat * baseRadius * 0.26f)
        val cy = baseCy + perpY * (hLat * baseRadius * 0.26f)
        t += (baseRadius * 2f * spacing).coerceAtLeast(0.8f) / (endX - startX)
        i++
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
                    tooth = evaluatePreviewPaperGrain(px * 1.4f, py * 1.4f, grainType, grainScale, grainRotation)
                    grainCache[idx] = tooth
                }
                val wetBleed = tooth * 0.22f * wetness * (0.35f + 0.65f * grainDepth)
                val wSmooth = previewSmoothstep(0.45f, 0.95f, dist)
                val wetHardness = effHardness + (effHardness.coerceAtMost(0.68f) - effHardness) * (wetness * 0.55f)
                val tipX = (dx * cosTip + dy * sinTip) / radius
                val tipY = (dy * cosTip - dx * sinTip) / radius
                val leadEdge = if (isPaint) {
                    val rawCov = TipMasks.coverage(tip, tipX, tipY, if (effHardness < 0.5f) 0f else effHardness, wetBleed * wSmooth)
                    if (effHardness < 0.5f) {
                        val gamma = 2.4f + (1.0f - 2.4f) * (effHardness * 2f)
                        rawCov.toDouble().pow(gamma.toDouble()).toFloat()
                    } else rawCov
                } else {
                    TipMasks.coverage(tip, tipX, tipY, wetHardness, wetBleed * wSmooth)
                }
                var coverage = leadEdge * dabAlpha
                var paintSurfaceCap = 1f
                var paintHeightVal = 0f

                if (isPaint) {
                    val pressFill = previewSmoothstep(0.10f, 0.88f, rawP)
                    if (grainDepth > 0.005f) {
                        if (wetness > 0.05f) {
                            val valleyTooth = 1f - tooth * 0.88f
                            val granDepth = grainDepth * (0.45f + 0.55f * wetness)
                            val granMask = (1f + ((0.42f + 0.78f * valleyTooth) - 1f) * granDepth).coerceIn(0.14f, 1f)
                            coverage *= granMask
                            paintSurfaceCap = (1f + ((0.56f + 0.54f * valleyTooth) - 1f) * granDepth * 0.72f).coerceIn(0.22f, 1f)
                        } else {
                            val biteK = previewClamp01(paperBite)
                            val thresh = 0.56f + (0.04f - 0.56f) * pressFill
                            val soft = 0.32f + (0.09f - 0.32f) * biteK
                            val peakMask = previewSmoothstep(thresh - soft, thresh + soft, tooth)
                            val dryDepth = grainDepth * (1f - 0.52f * pressFill)
                            val dryVal = (0.28f + 0.86f * tooth) * (1f + (peakMask - 1f) * biteK)
                            val grainMask = (1f + (dryVal - 1f) * dryDepth).coerceIn(0.05f, 1f)
                            coverage *= grainMask
                            val capBase = (0.45f + 0.72f * tooth) * (1f - biteK * 0.65f) + peakMask * (biteK * 0.65f)
                            paintSurfaceCap = (1f + (capBase - 1f) * grainDepth * (0.38f + 0.52f * biteK) * (1f - 0.48f * pressFill)).coerceIn(0.06f, 1f)
                        }
                    }
                    val isBristleTip = tip == BrushTip.BRISTLE || tip == BrushTip.FLAT_BRUSH || tip == BrushTip.ROUND_BRISTLE || tip == BrushTip.FILBERT
                    val isKnifeTip = tip == BrushTip.PALETTE_KNIFE
                    if (isBristleTip || isKnifeTip || impasto > 0.005f) {
                        val across = (dx * perpX + dy * perpY) / radius
                        val phase = across * 8.5f + sin(t * 9f) * 0.25f
                        val r1 = previewValueNoise(phase, t * 2.5f + 1.3f)
                        val r2 = previewValueNoise(phase * 2.5f + 4.1f, t * 5f + 9.7f)
                        val ridge = (r1 * 0.62f + r2 * 0.38f).coerceIn(0f, 1f)
                        if (isKnifeTip) {
                            val bevel = previewSmoothstep(0.68f, 0.96f, dist)
                            paintHeightVal = leadEdge * (0.72f + 0.28f * bevel) * (0.86f + 0.14f * ridge)
                            paintSurfaceCap *= 1f + ((0.80f + 0.24f * tooth) - 1f) * paperBite * (1f - 0.45f * pressFill)
                        } else if (isBristleTip) {
                            paintHeightVal = leadEdge * (0.24f + 0.76f * ridge) * (0.62f + 0.38f * tooth)
                            val dryCombWeight = 1f - previewSmoothstep(0.15f, 0.55f, wetness)
                            val splitFloor = 0.72f + (0.36f - 0.72f) * previewSmoothstep(0.35f, 0.95f, abs(across))
                            val combCeil = 1f + ((splitFloor + (1f - splitFloor) * ridge) - 1f) * (0.42f * dryCombWeight * (1f - 0.35f * pressFill))
                            paintSurfaceCap *= combCeil
                        } else {
                            paintHeightVal = leadEdge * (0.58f + 0.42f * ridge) * (0.72f + 0.28f * tooth)
                        }
                    }
                } else if (brushType == BrushType.PENCIL) {
                    val effectiveTooth = tooth * (1f - wetness) + (1f - tooth * 0.85f) * wetness
                    val toothMod = effectiveTooth * 2f - 1f
                    val contrast = (0.65f - 0.45f * rawP) * (1f - wetness) + (0.32f - 0.18f * rawP) * wetness
                    var toothMask = previewClamp01(1f + grainDepth * (0.16f * wetness - 0.30f + toothMod * contrast))
                    val biteK = previewClamp01(paperBite)
                    val biteThresh = 0.62f + (0.04f - 0.62f) * rawP * rawP
                    val biteSoft = 0.28f + (0.08f - 0.28f) * biteK
                    val biteMask = previewSmoothstep(biteThresh - biteSoft, biteThresh + biteSoft, effectiveTooth)
                    toothMask *= 1f + (biteMask - 1f) * grainDepth * biteK
                    toothMask = toothMask + (1f - toothMask) * (poolF * 0.85f)
                    val pRand = previewHash12(px + i * 7.13f, py - i * 3.71f)
                    val effNoise = particleNoise * (1f - wetness * 0.80f)
                    val pore = previewHash12(px.toFloat(), py.toFloat())
                    val poreSkip = (1f - previewSmoothstep(0.15f, 0.6f, pore + toothMod * 0.35f)) *
                        grainDepth * effNoise * (1f - 0.75f * rawP) * (1f - poolF * 0.90f)
                    var starveMask = 1f
                    if (skipF > 0.01f) {
                        val perpDist = abs((dx * perpX + dy * perpY) / radius)
                        starveMask = if (tip == BrushTip.ROUND || tip == BrushTip.BALLPOINT) {
                            val centerGap = 1f - previewSmoothstep(0.18f, 0.56f, perpDist)
                            val trackBreak = previewSmoothstep(0.20f, 0.78f, (1f - tooth) * 0.65f + (1f - pore) * 0.35f)
                            1f - (skipF * centerGap * (0.48f + 0.52f * trackBreak)).coerceIn(0f, 0.88f)
                        } else {
                            val streak = sin((dx * perpX + dy * perpY) / radius * 18f + (px * perpX + py * perpY) * 0.45f) * 0.5f + 0.5f
                            val dryBreak = previewSmoothstep(0.15f, 0.82f, streak * 0.55f + (1f - tooth) * 0.45f)
                            1f - (skipF * dryBreak * 0.82f).coerceIn(0f, 0.85f)
                        }
                    }
                    val meniscus = 1f + 0.24f * poolF * previewSmoothstep(0.45f, 0.88f, dist) * (1f - previewSmoothstep(0.88f, 1.02f, dist))
                    coverage *= toothMask * (1f + effNoise * (0.48f * pRand - 0.24f)) * (1f - poreSkip) * starveMask * meniscus
                }

                if (coverage > 0.002f) {
                    val prevA = alphaAccum[idx]
                    alphaAccum[idx] = if (isPaint) {
                        val ceiling = maxOf(prevA, baseAlphaVal * paintSurfaceCap)
                        minOf(prevA + coverage * (1f - prevA), ceiling)
                    } else if (wetness > 0.005f || multiply > 0.005f) {
                        maxOf(prevA, coverage)
                    } else {
                        prevA + coverage * (1f - prevA)
                    }
                    if (isPaint && impasto > 0.005f) {
                        val hw = (leadEdge * maxOf(0.35f, flowFactor) * 0.72f).coerceIn(0f, 1f)
                        scratch.heightAccum[idx] = scratch.heightAccum[idx] + (paintHeightVal - scratch.heightAccum[idx]) * hw
                    }
                }
            }
        }
    }

    val srNorm = sr / 255f
    val sgNorm = sg / 255f
    val sbNorm = sb / 255f
    val hBuf = scratch.heightAccum
    for (py in 0 until height) {
        val rowIdx = py * width
        val yInU = (py - 2).coerceIn(0, height - 1)
        val yInD = (py + 2).coerceIn(0, height - 1)
        val yOutU = (py - 5).coerceIn(0, height - 1)
        val yOutD = (py + 5).coerceIn(0, height - 1)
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
                    val xInL = (px - 2).coerceIn(0, width - 1)
                    val xInR = (px + 2).coerceIn(0, width - 1)
                    val xOutL = (px - 5).coerceIn(0, width - 1)
                    val xOutR = (px + 5).coerceIn(0, width - 1)
                    val aInner = (alphaAccum[yInU * width + xInL] + alphaAccum[yInU * width + xInR] +
                        alphaAccum[yInD * width + xInL] + alphaAccum[yInD * width + xInR]) * 0.25f
                    val aOuter = (alphaAccum[rowIdx + xOutL] + alphaAccum[rowIdx + xOutR] +
                        alphaAccum[yOutU * width + px] + alphaAccum[yOutD * width + px]) * 0.25f
                    val surround = aOuter * 0.75f + aInner * 0.25f
                    val rel = maxOf(0f, rawA - surround) / maxOf(rawA, 0.14f)
                    val rim = previewSmoothstep(0.04f, 0.42f, rel) * previewSmoothstep(0.02f, 0.24f, rawA)
                    val conc = 1f + 0.72f * wetness * rim
                    srcRNorm = maxOf(srcRNorm, 0.008f).pow(conc).coerceIn(0f, 1f)
                    srcGNorm = maxOf(srcGNorm, 0.008f).pow(conc).coerceIn(0f, 1f)
                    srcBNorm = maxOf(srcBNorm, 0.008f).pow(conc).coerceIn(0f, 1f)
                    val interiorDilution = 1f - 0.18f * wetness
                    effectiveA = (rawA * (interiorDilution + 0.56f * wetness * rim)).coerceIn(0f, 1f)
                }
                if (brushType == BrushType.PAINTBRUSH && impasto > 0.005f && rawA > 0.002f) {
                    val hL = hBuf[rowIdx + (px - 1).coerceIn(0, width - 1)]
                    val hR = hBuf[rowIdx + (px + 1).coerceIn(0, width - 1)]
                    val hU = hBuf[(py - 1).coerceIn(0, height - 1) * width + px]
                    val hD = hBuf[(py + 1).coerceIn(0, height - 1) * width + px]
                    val gain = 3.0f + 3.2f * impasto
                    val nx = (hL - hR) * gain
                    val ny = (hD - hU) * gain
                    val nLen = sqrt(nx * nx + ny * ny + 1f)
                    val diff = (nx * -0.52f + ny * 0.58f + 0.63f) / nLen - 0.63f
                    val specDot = (nx * -0.32f + ny * 0.36f + 0.88f) / nLen
                    val spec = maxOf(0f, specDot.coerceAtLeast(0f).pow(18f) - 0.88f.pow(18f)) * 0.34f * impasto
                    srcRNorm = (srcRNorm * (1f + diff * 0.42f * impasto) + spec).coerceIn(0f, 1f)
                    srcGNorm = (srcGNorm * (1f + diff * 0.42f * impasto) + spec * 0.98f).coerceIn(0f, 1f)
                    srcBNorm = (srcBNorm * (1f + diff * 0.42f * impasto) + spec * 0.93f).coerceIn(0f, 1f)
                }

                val outA: Float
                val outPremulR: Float
                val outPremulG: Float
                val outPremulB: Float
                if (dstA > 0.002f && effectiveA > 0.002f) {
                    val dstRNorm = (basePremulR[idx] / dstA).coerceAtLeast(0.008f)
                    val dstGNorm = (basePremulG[idx] / dstA).coerceAtLeast(0.008f)
                    val dstBNorm = (basePremulB[idx] / dstA).coerceAtLeast(0.008f)
                    var effR = srcRNorm
                    var effG = srcGNorm
                    var effB = srcBNorm
                    if (wetness > 0.005f || colorMix > 0.005f) {
                        fun kmMix(s: Float, d: Float): Float {
                            val sa = -kotlin.math.ln(maxOf(s, 0.008f))
                            val da = -kotlin.math.ln(maxOf(d, 0.008f))
                            var cur = s
                            if (wetness > 0.005f) {
                                val glaze = kotlin.math.exp(-(sa + da * 0.60f * dstA)).coerceIn(0f, 1f)
                                val wmix = kotlin.math.exp(-(sa + (da - sa) * 0.36f * dstA)).coerceIn(0f, 1f)
                                val wetOpt = glaze + (wmix - glaze) * (0.30f * wetness)
                                cur += (wetOpt - cur) * wetness
                            }
                            if (colorMix > 0.005f) {
                                val ow = (colorMix * 0.68f * dstA * (1f - effectiveA * 0.32f)).coerceIn(0f, 0.82f)
                                val ca = -kotlin.math.ln(maxOf(cur, 0.008f))
                                cur = kotlin.math.exp(-(ca + (da - ca) * ow)).coerceIn(0f, 1f)
                            }
                            return cur
                        }
                        effR = kmMix(effR, dstRNorm)
                        effG = kmMix(effG, dstGNorm)
                        effB = kmMix(effB, dstBNorm)
                    }
                    val blendR = effR * (1f - multiply) + (effR * dstRNorm) * multiply
                    val blendG = effG * (1f - multiply) + (effG * dstGNorm) * multiply
                    val blendB = effB * (1f - multiply) + (effB * dstBNorm) * multiply
                    outA = (dstA + effectiveA * (1f - dstA)).coerceIn(0f, 1f)
                    val oneMinusS = 1f - effectiveA
                    val oneMinusD = 1f - dstA
                    val ds = dstA * effectiveA
                    outPremulR = (oneMinusS * basePremulR[idx] + oneMinusD * (effR * effectiveA) + ds * blendR).coerceIn(0f, 1f)
                    outPremulG = (oneMinusS * basePremulG[idx] + oneMinusD * (effG * effectiveA) + ds * blendG).coerceIn(0f, 1f)
                    outPremulB = (oneMinusS * basePremulB[idx] + oneMinusD * (effB * effectiveA) + ds * blendB).coerceIn(0f, 1f)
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

    scratch.activeBufferIdx = 1 - scratch.activeBufferIdx
    val targetBitmap = scratch.bitmaps[scratch.activeBufferIdx]
    targetBitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    return targetBitmap
}

/**
 * Dynamic S-curve stroke preview box rendered off the Main thread into recycled bitmaps.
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
    brushSpacing: Float = BrushDefaults.PENCIL.spacing,
    brushFlow: Float = 1.0f,
    sizeVelocityBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    opacityVelocityBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    hardnessBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    hardnessVelocityBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    flowBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    flowVelocityBezierConfig: BezierControlPoints = PressureCurveDefaults.NEUTRAL,
    tip: BrushTip = BrushTip.ROUND,
    tipDegrees: Float = 0f,
    grainType: Int = BrushDefaults.GRAIN_MEDIUM,
    grainScale: Float = 1.0f,
    grainDepth: Float = 0.60f,
    grainRotation: Float = 0.0f,
    particleNoise: Float = BrushDefaults.DEFAULT_PARTICLE_NOISE,
    wetness: Float = 0.0f,
    multiply: Float = 0.0f,
    pooling: Float = 0.0f,
    skip: Float = 0.0f,
    jitter: Float = 0.0f,
    paperBite: Float = 0.0f,
    colorMix: Float = 0.0f,
    impasto: Float = 0.0f,
    modifier: Modifier = Modifier
) {
    val effectiveStrokeRgb = when (brushType) {
        BrushType.ERASER -> 0xFF9AA7B2.toInt()
        else -> brushColorRgb
    }
    val r = ((effectiveStrokeRgb ushr 16) and 0xFF) / 255f
    val g = ((effectiveStrokeRgb ushr 8) and 0xFF) / 255f
    val b = (effectiveStrokeRgb and 0xFF) / 255f
    val luminance = 0.2126f * r + 0.7152f * g + 0.0722f * b
    val previewBgInt = if (luminance > 0.72f) 0xFF141413.toInt() else 0xFFECE9E2.toInt()

    val previewScratch = remember { StrokePreviewScratch(width = 224, height = 44) }
    var renderedBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    // The UI and an outgoing worker may still reference a bitmap on disposal.
    // Allow collection once both release it instead of recycling a bitmap in use.
    LaunchedEffect(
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
        brushSpacing,
        brushFlow,
        sizeVelocityBezierConfig,
        opacityVelocityBezierConfig,
        hardnessBezierConfig,
        hardnessVelocityBezierConfig,
        flowBezierConfig,
        flowVelocityBezierConfig,
        tip,
        tipDegrees,
        grainType,
        grainScale,
        grainDepth,
        grainRotation,
        particleNoise,
        wetness,
        multiply,
        pooling,
        skip,
        jitter,
        paperBite,
        colorMix,
        impasto
    ) {
        val bmp = withContext(Dispatchers.Default) {
            previewScratch.renderLock.withLock {
                renderStrokePreviewIntoScratch(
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
                    customSpacing = brushSpacing,
                    sizeVelocityBezierConfig = sizeVelocityBezierConfig,
                    opacityVelocityBezierConfig = opacityVelocityBezierConfig,
                    hardnessBezierConfig = hardnessBezierConfig,
                    hardnessVelocityBezierConfig = hardnessVelocityBezierConfig,
                    flowBezierConfig = flowBezierConfig,
                    flowVelocityBezierConfig = flowVelocityBezierConfig,
                    tip = tip,
                    tipDegrees = tipDegrees,
                    grainType = grainType,
                    grainScale = grainScale,
                    grainDepth = grainDepth,
                    grainRotation = grainRotation,
                    particleNoise = particleNoise,
                    wetness = wetness,
                    multiply = multiply,
                    pooling = pooling,
                    skip = skip,
                    jitter = jitter,
                    paperBite = paperBite,
                    colorMix = colorMix,
                    impasto = impasto,
                    scratch = previewScratch
                )
            }
        }
        renderedBitmap = bmp.asImageBitmap()
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(Color(previewBgInt))
    ) {
        val reducedMotion = rememberReducedMotion()
        Crossfade(
            targetState = renderedBitmap,
            animationSpec = tween(
                durationMillis = if (reducedMotion) 0 else app.goodboy13.milton.ui.theme.MiltonMotion.PresetPreviewCrossfadeMs
            ),
            label = "PresetPreviewCrossfade"
        ) { img ->
            if (img != null) {
                Image(
                    bitmap = img,
                    contentDescription = "Stroke Preview",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds
                )
            }
        }
    }
}

private enum class BrushStudioAccordion {
    SAVE_PRESET,
    BRUSH_TIP,
    SIZE_CURVE,
    OPACITY_CURVE,
    HARDNESS_CURVE,
    TILT_CURVE,
    PAPER_TEXTURE,
    FLOW_CURVE
}

@Composable
private fun PresetChip(
    pin: BrushPin,
    favorites: BrushFavorites,
    onFavoritesChange: (BrushFavorites) -> Unit,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
    height: Dp = 32.dp,
    modifier: Modifier = Modifier
) {
    val label = pin.name
    val bg = if (isSelected) MiltonUiTokens.SelectionFill else MiltonUiTokens.Surface3
    val fg = if (isSelected) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextSecondary
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(bg)
            .detentClickable(onClick = onClick)
            .padding(start = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontSize = MiltonUiTokens.TypeCaption,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            FavoriteStar(pin, favorites, fg, onFavoritesChange)
            if (onDelete != null) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clickable(onClick = onDelete)
                        .padding(7.dp)
                        .clip(CircleShape)
                        .background(fg.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Delete $label",
                        tint = fg,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
        }
    }
}

/**
 * Option A Left-Anchored Brush Studio Popover.
 * Organizes Brush engines (Brush/Pen/Paintbrush), Presets, Core/Texture sliders, and Dynamics Curves
 * cleanly into 3 progressive tabs to avoid cognitive overload.
 */
@Composable
fun BrushStudioPopover(
    brushType: BrushType,
    favorites: BrushFavorites,
    onFavoritesChange: (BrushFavorites) -> Unit,
    onBrushTypeChange: (BrushType) -> Unit = {},
    brushSize: Float,
    onBrushSizeChange: (Float) -> Unit,
    brushOpacity: Float,
    onBrushOpacityChange: (Float) -> Unit,
    brushHardness: Float = 0.70f,
    onBrushHardnessChange: (Float) -> Unit = {},
    brushSpacing: Float = BrushDefaults.PENCIL.spacing,
    onBrushSpacingChange: (Float) -> Unit = {},
    brushTilt: Float = 0.50f,
    onBrushTiltChange: (Float) -> Unit = {},
    brushFlow: Float = 1.0f,
    onBrushFlowChange: (Float) -> Unit = {},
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
    tip: BrushTip = BrushTip.ROUND,
    onBrushTipChange: (BrushTip) -> Unit = {},
    tipRotation: TipRotation = TipRotation.DEFAULT,
    onTipRotationChange: (TipRotation) -> Unit = {},
    grainType: Int = BrushDefaults.GRAIN_MEDIUM,
    onGrainTypeChange: (Int) -> Unit = {},
    grainScale: Float = 1.0f,
    onGrainScaleChange: (Float) -> Unit = {},
    grainDepth: Float = 0.60f,
    onGrainDepthChange: (Float) -> Unit = {},
    grainRotation: Float = 0.0f,
    onGrainRotationChange: (Float) -> Unit = {},
    particleNoise: Float = BrushDefaults.DEFAULT_PARTICLE_NOISE,
    onParticleNoiseChange: (Float) -> Unit = {},
    brushWetness: Float = BrushDefaults.getDefaultWetness(BrushType.PENCIL),
    onBrushWetnessChange: (Float) -> Unit = {},
    brushMultiply: Float = BrushDefaults.getDefaultMultiply(BrushType.PENCIL),
    onBrushMultiplyChange: (Float) -> Unit = {},
    brushPooling: Float = BrushDefaults.getDefaultPooling(BrushType.PENCIL),
    onBrushPoolingChange: (Float) -> Unit = {},
    brushSkip: Float = BrushDefaults.getDefaultSkip(BrushType.PENCIL),
    onBrushSkipChange: (Float) -> Unit = {},
    brushJitter: Float = BrushDefaults.getDefaultJitter(BrushType.PENCIL),
    onBrushJitterChange: (Float) -> Unit = {},
    paperBite: Float = BrushDefaults.getDefaultPaperBite(BrushType.PENCIL),
    onPaperBiteChange: (Float) -> Unit = {},
    brushColorMix: Float = BrushDefaults.getDefaultColorMix(BrushType.PENCIL),
    onBrushColorMixChange: (Float) -> Unit = {},
    brushImpasto: Float = BrushDefaults.getDefaultImpasto(BrushType.PENCIL),
    onBrushImpastoChange: (Float) -> Unit = {},
    activePreset: String = BrushDefaults.DEFAULT_GRAPHITE_PRESET,
    onSelectGraphitePreset: (GraphitePreset) -> Unit = {},
    customPresets: List<GraphitePreset> = emptyList(),
    onSaveCustomPreset: (String) -> Unit = {},
    onDeleteCustomPreset: (String) -> Unit = {},
    onBrushAdjustmentActiveChange: (isActive: Boolean, parameterLabel: String) -> Unit = { _, _ -> },
    onTextInputActiveChanged: (Boolean) -> Unit = {},
    sessionMemory: BrushStudioSessionMemory = BrushStudioSessionMemory(),
    onSessionMemoryChange: (BrushStudioSessionMemory) -> Unit = {},
    onClose: () -> Unit,
    containerHeight: Int,
    modifier: Modifier = Modifier
) {
    var sizeInputSource by remember { mutableStateOf(CurveInputSource.PRESSURE) }
    var opacityInputSource by remember { mutableStateOf(CurveInputSource.PRESSURE) }
    var hardnessInputSource by remember { mutableStateOf(CurveInputSource.PRESSURE) }
    var flowInputSource by remember { mutableStateOf(CurveInputSource.PRESSURE) }
    var expandedSection by remember { mutableStateOf<BrushStudioAccordion?>(null) }
    var newPresetName by remember { mutableStateOf("") }
    var presetToDelete by remember { mutableStateOf<String?>(null) }

    val latestSessionMemory by rememberUpdatedState(sessionMemory)
    val latestOnSessionMemoryChange by rememberUpdatedState(onSessionMemoryChange)

    fun toggleMemorySection(key: String) {
        latestOnSessionMemoryChange(latestSessionMemory.toggle(key))
    }

    fun toggleSection(section: BrushStudioAccordion) {
        expandedSection = if (expandedSection == section) null else section
    }

    DisposableEffect(Unit) {
        onDispose {
            onTextInputActiveChanged(false)
            onBrushAdjustmentActiveChange(false, "")
        }
    }

    LaunchedEffect(expandedSection) {
        onTextInputActiveChanged(expandedSection == BrushStudioAccordion.SAVE_PRESET)
    }

    val density = LocalDensity.current
    val maxBodyHeightDp = remember(containerHeight, density) {
        if (containerHeight > 0) {
            with(density) { (containerHeight * 0.78f).toDp() }.coerceIn(240.dp, 620.dp)
        } else {
            480.dp
        }
    }

    val bodyScroll = rememberScrollState(initial = sessionMemory.scrollOffsetPx)
    LaunchedEffect(bodyScroll.value) {
        if (bodyScroll.value != latestSessionMemory.scrollOffsetPx) {
            latestOnSessionMemoryChange(latestSessionMemory.copy(scrollOffsetPx = bodyScroll.value))
        }
    }

    val isPaint = brushType == BrushType.PAINTBRUSH
    val isSketch = brushType == BrushType.PENCIL
    val basePresets = if (isPaint) BrushDefaults.PAINT_PRESETS else BrushDefaults.GRAPHITE_PRESETS
    val allPresets = remember(isPaint, customPresets) { basePresets + customPresets }
    val selectedPresetObj = remember(isSketch, isPaint, allPresets, activePreset) {
        if (isSketch || isPaint) allPresets.firstOrNull { it.name == activePreset } else null
    }
    val diff = remember(
        selectedPresetObj, brushSize, brushOpacity, brushHardness, brushFlow, brushSpacing, brushTilt,
        tip, tipRotation, grainType, grainScale, grainDepth, grainRotation,
        particleNoise, paperBite, brushWetness, brushColorMix, brushImpasto,
        brushMultiply, brushPooling, brushSkip, brushJitter,
        sizeBezierConfig, sizeVelocityBezierConfig, opacityBezierConfig, opacityVelocityBezierConfig,
        hardnessBezierConfig, hardnessVelocityBezierConfig, flowBezierConfig, flowVelocityBezierConfig,
        tiltBezierConfig
    ) {
        BrushPresetDiff.compute(
            preset = selectedPresetObj,
            brushSize = brushSize,
            brushOpacity = brushOpacity,
            brushHardness = brushHardness,
            brushFlow = brushFlow,
            brushSpacing = brushSpacing,
            brushTilt = brushTilt,
            tip = tip,
            tipRotation = tipRotation,
            grainType = grainType,
            grainScale = grainScale,
            grainDepth = grainDepth,
            grainRotation = grainRotation,
            particleNoise = particleNoise,
            paperBite = paperBite,
            wetness = brushWetness,
            colorMix = brushColorMix,
            impasto = brushImpasto,
            multiply = brushMultiply,
            pooling = brushPooling,
            skip = brushSkip,
            jitter = brushJitter,
            sizeBezier = sizeBezierConfig,
            sizeVelBezier = sizeVelocityBezierConfig,
            opacityBezier = opacityBezierConfig,
            opacityVelBezier = opacityVelocityBezierConfig,
            hardnessBezier = hardnessBezierConfig,
            hardnessVelBezier = hardnessVelocityBezierConfig,
            flowBezier = flowBezierConfig,
            flowVelBezier = flowVelocityBezierConfig,
            tiltBezier = tiltBezierConfig
        )
    }
    Column(modifier = modifier.width(282.dp)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            PanelHeader(brushType.displayName, onClose, leading = {
                val tint = MiltonUiTokens.AccentPrimaryText
                val icon = Modifier.size(20.dp)
                when (brushType) {
                    BrushType.PEN -> PenIcon(tint, icon)
                    BrushType.PENCIL -> PencilIcon(tint, icon)
                    BrushType.PAINTBRUSH -> PaintbrushIcon(tint, icon)
                    BrushType.SMUDGE -> SmudgeIcon(tint, icon)
                    BrushType.ERASER -> EraserIcon(tint, icon)
                    BrushType.LASSO -> LassoIcon(tint, icon)
                    BrushType.LIQUIFY -> LiquifyIcon(tint, icon)
                }
            })

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxBodyHeightDp)
                    .thinAutoHideScrollbar(bodyScroll)
                    .verticalScroll(bodyScroll)
                    .padding(MiltonUiTokens.SpaceMd),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (brushType == BrushType.SMUDGE) {
                    ValueDragControl(
                        label = "Size", value = brushSize, onValueChange = onBrushSizeChange,
                        valueRange = 1f..1000f, unit = "px", displayDecimals = 1,
                        fillColor = MiltonUiTokens.AccentPrimary,
                        onDragStateChanged = { onBrushAdjustmentActiveChange(it, "Size") },
                        onTextInputActiveChanged = onTextInputActiveChanged,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ValueDragControl(
                        label = "Strength", value = brushOpacity * 100f,
                        onValueChange = { onBrushOpacityChange(it / 100f) },
                        valueRange = 1f..100f, unit = "%", displayDecimals = 0,
                        fillColor = MiltonUiTokens.AccentCoverage,
                        onDragStateChanged = { onBrushAdjustmentActiveChange(it, "Strength") },
                        onTextInputActiveChanged = onTextInputActiveChanged,
                        modifier = Modifier.fillMaxWidth()
                    )
                    InfoHintCard("Drag to blend paint on the active layer. Press harder to pull it farther.")
                    return@Column
                }
                if (brushType == BrushType.LASSO) {
                    InfoHintCard("Draw around artwork with your stylus to select and transform.\n\nOpen Layers to include multiple layers.")
                    return@Column
                }
                if (brushType == BrushType.LIQUIFY) {
                    InfoHintCard("Draw a lasso with your stylus around the region you want to Push, Bloat, Pinch, Twirl, or Smooth.")
                    return@Column
                }

                // 1. Compact 2-Row Side-Scrolling Preset Strip + Inline Save Action (Sketch & Paint)
                if (isSketch || isPaint) {
                    val family = if (isPaint) PresetFamily.PAINT else PresetFamily.SKETCH
                    val isSavingPreset = expandedSection == BrushStudioAccordion.SAVE_PRESET
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StudioSectionHeader("Presets")
                            if (diff.isModified && selectedPresetObj != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                                        .background(MiltonUiTokens.Surface3)
                                        .detentClickable { onSelectGraphitePreset(selectedPresetObj) }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Refresh,
                                            contentDescription = "Reset all parameters to ${selectedPresetObj.name}",
                                            tint = MiltonUiTokens.AccentPrimaryText,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Text(
                                            text = "Reset (${diff.modifiedCount})",
                                            fontSize = MiltonUiTokens.TypeMicro,
                                            fontWeight = FontWeight.Medium,
                                            color = MiltonUiTokens.AccentPrimaryText
                                        )
                                    }
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                                .background(if (isSavingPreset) MiltonUiTokens.SelectionFill else MiltonUiTokens.Surface3)
                                .detentClickable { toggleSection(BrushStudioAccordion.SAVE_PRESET) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Save Preset",
                                    tint = if (isSavingPreset) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextPrimary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "Save",
                                    fontSize = MiltonUiTokens.TypeMicro,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSavingPreset) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextPrimary
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        allPresets.chunked(2).forEach { colPresets ->
                            Column(
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.width(if (colPresets.any { it.isCustom }) 156.dp else 128.dp)
                            ) {
                                colPresets.forEach { preset ->
                                    PresetChip(
                                        pin = BrushPin(family, preset.name, preset.isCustom),
                                        favorites = favorites,
                                        onFavoritesChange = onFavoritesChange,
                                        isSelected = activePreset == preset.name,
                                        onClick = { onSelectGraphitePreset(preset) },
                                        onDelete = if (preset.isCustom) ({ presetToDelete = preset.name }) else null,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = presetToDelete != null) {
                        val pending = presetToDelete.orEmpty()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            HoldToSweepButton(
                                idleLabel = "Delete '$pending'",
                                holdingLabel = "Deleting…",
                                height = 38.dp,
                                horizontalPadding = 10.dp,
                                onConfirm = {
                                    val deleted = BrushPin(family, pending, custom = true)
                                    if (deleted in favorites.pins) onFavoritesChange(favorites.unpin(deleted))
                                    onDeleteCustomPreset(pending)
                                    presetToDelete = null
                                },
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                                    .background(MiltonUiTokens.Surface3)
                                    .detentClickable { presetToDelete = null },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Cancel delete preset",
                                    tint = MiltonUiTokens.TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = isSavingPreset) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tonalWellInput(focused = true)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BasicTextField(
                                value = newPresetName,
                                onValueChange = { newPresetName = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = MiltonUiTokens.TextPrimary,
                                    fontSize = MiltonUiTokens.TypeLabel,
                                    fontWeight = FontWeight.Medium
                                ),
                                cursorBrush = SolidColor(MiltonUiTokens.AccentPrimary),
                                modifier = Modifier.weight(1f),
                                decorationBox = { innerTextField ->
                                    if (newPresetName.isEmpty()) {
                                        Text(
                                            text = "Preset name...",
                                            color = MiltonUiTokens.TextMuted,
                                            fontSize = MiltonUiTokens.TypeLabel
                                        )
                                    }
                                    innerTextField()
                                }
                            )
                            IconButton(
                                onClick = {
                                    val trimmed = newPresetName.trim()
                                    if (trimmed.isNotEmpty()) {
                                        onSaveCustomPreset(trimmed)
                                        newPresetName = ""
                                        expandedSection = null
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Confirm Save Preset",
                                    tint = MiltonUiTokens.AccentSuccess,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    newPresetName = ""
                                    expandedSection = null
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Cancel Save Preset",
                                    tint = MiltonUiTokens.TextMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                // 2. Live procedural stroke preview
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
                    brushSpacing = brushSpacing,
                    brushFlow = brushFlow,
                    sizeVelocityBezierConfig = sizeVelocityBezierConfig,
                    opacityVelocityBezierConfig = opacityVelocityBezierConfig,
                    hardnessBezierConfig = hardnessBezierConfig,
                    hardnessVelocityBezierConfig = hardnessVelocityBezierConfig,
                    flowBezierConfig = flowBezierConfig,
                    flowVelocityBezierConfig = flowVelocityBezierConfig,
                    tip = tip,
                    tipDegrees = tipRotation.degrees,
                    grainType = grainType,
                    grainScale = grainScale,
                    grainDepth = grainDepth,
                    grainRotation = grainRotation,
                    particleNoise = particleNoise,
                    wetness = brushWetness,
                    multiply = brushMultiply,
                    pooling = brushPooling,
                    skip = brushSkip,
                    jitter = brushJitter,
                    paperBite = paperBite,
                    colorMix = brushColorMix,
                    impasto = brushImpasto
                )

                if (isSketch || isPaint) {
                    val pickerTips = remember(isPaint) {
                        if (isPaint) {
                            listOf(
                                BrushTip.ROUND,
                                BrushTip.FLAT_BRUSH,
                                BrushTip.FILBERT,
                                BrushTip.ROUND_BRISTLE,
                                BrushTip.PALETTE_KNIFE,
                                BrushTip.CHISEL,
                                BrushTip.POINTED,
                                BrushTip.BRISTLE,
                                BrushTip.DRY_CHARCOAL
                            )
                        } else {
                            listOf(
                                BrushTip.ROUND,
                                BrushTip.GRAPHITE,
                                BrushTip.FLAT_LEAD,
                                BrushTip.CHARCOAL,
                                BrushTip.DRY_CHARCOAL,
                                BrushTip.POINTED,
                                BrushTip.FOUNTAIN_NIB,
                                BrushTip.STUB_NIB,
                                BrushTip.CHISEL,
                                BrushTip.FILBERT,
                                BrushTip.BRISTLE,
                                BrushTip.BALLPOINT
                            )
                        }
                    }
                    BrushTipPicker(
                        current = tip,
                        onChange = onBrushTipChange,
                        rotation = tipRotation,
                        onRotationChange = onTipRotationChange,
                        onTextInputActiveChanged = onTextInputActiveChanged,
                        isExpanded = expandedSection == BrushStudioAccordion.BRUSH_TIP,
                        onToggleExpanded = { toggleSection(BrushStudioAccordion.BRUSH_TIP) },
                        tips = pickerTips
                    )
                }

                // 3. Core controls always easy to reach (with per-parameter diff dots & reset)
                StudioSectionHeader("Core")

                PresetDiffSliderRow(
                    isChanged = diff.isChanged(BrushParamKey.SIZE),
                    onReset = selectedPresetObj?.let { p -> { onBrushSizeChange(p.size) } }
                ) {
                    ValueDragControl(
                        label = "Size",
                        value = brushSize,
                        onValueChange = onBrushSizeChange,
                        valueRange = 1f..1000f,
                        unit = "px",
                        displayDecimals = 1,
                        fillColor = MiltonUiTokens.AccentPrimary,
                        onDragStateChanged = { onBrushAdjustmentActiveChange(it, "Size") },
                        onTextInputActiveChanged = onTextInputActiveChanged,
                        modifier = Modifier.weight(1f)
                    )
                }

                PresetDiffSliderRow(
                    isChanged = diff.isChanged(BrushParamKey.OPACITY),
                    onReset = selectedPresetObj?.let { p -> { onBrushOpacityChange(p.opacity) } }
                ) {
                    ValueDragControl(
                        label = "Opacity",
                        value = brushOpacity * 100f,
                        onValueChange = { onBrushOpacityChange(it / 100f) },
                        valueRange = 1f..100f,
                        unit = "%",
                        displayDecimals = 0,
                        fillColor = MiltonUiTokens.AccentCoverage,
                        onDragStateChanged = { onBrushAdjustmentActiveChange(it, "Opacity") },
                        onTextInputActiveChanged = onTextInputActiveChanged,
                        modifier = Modifier.weight(1f)
                    )
                }

                PresetDiffSliderRow(
                    isChanged = diff.isChanged(BrushParamKey.HARDNESS),
                    onReset = selectedPresetObj?.let { p -> { onBrushHardnessChange(p.hardness) } }
                ) {
                    ValueDragControl(
                        label = "Hardness",
                        value = brushHardness * 100f,
                        onValueChange = { onBrushHardnessChange(it / 100f) },
                        valueRange = 5f..98f,
                        unit = "%",
                        displayDecimals = 0,
                        fillColor = MiltonUiTokens.AccentSurface,
                        displaySuffix = if (brushType == BrushType.PENCIL) " (${LEAD_GRADES[hardnessToGradeIndex(brushHardness)]})" else null,
                        onDragStateChanged = { onBrushAdjustmentActiveChange(it, "Hardness") },
                        onTextInputActiveChanged = onTextInputActiveChanged,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (isSketch || isPaint) {
                    PresetDiffSliderRow(
                        isChanged = diff.isChanged(BrushParamKey.FLOW),
                        onReset = selectedPresetObj?.let { p -> { onBrushFlowChange(p.flow) } }
                    ) {
                        ValueDragControl(
                            label = "Flow",
                            value = brushFlow * 100f,
                            onValueChange = { onBrushFlowChange(it / 100f) },
                            valueRange = 1f..100f,
                            unit = "%",
                            displayDecimals = 0,
                            fillColor = MiltonUiTokens.AccentCoverage,
                            onDragStateChanged = { onBrushAdjustmentActiveChange(it, "Flow") },
                            onTextInputActiveChanged = onTextInputActiveChanged,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    PresetDiffSliderRow(
                        isChanged = diff.isChanged(BrushParamKey.SPACING),
                        onReset = selectedPresetObj?.let { p -> { onBrushSpacingChange(p.spacing) } }
                    ) {
                        ValueDragControl(
                            label = "Spacing",
                            value = brushSpacing * 100f,
                            onValueChange = { onBrushSpacingChange(it / 100f) },
                            valueRange = 2f..35f,
                            unit = "%",
                            displayDecimals = 1,
                            fillColor = MiltonUiTokens.AccentPrimary,
                            onTextInputActiveChanged = onTextInputActiveChanged,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 4. Advanced collapsible section (pressure/velocity curves, texture, paint physics)
                val advancedOpen = sessionMemory.isOpen("advanced")
                val advancedModifiedCount = diff.modifiedKeys.count {
                    it != BrushParamKey.SIZE && it != BrushParamKey.OPACITY &&
                        it != BrushParamKey.HARDNESS && it != BrushParamKey.FLOW &&
                        it != BrushParamKey.SPACING
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                        .background(if (advancedOpen) MiltonUiTokens.Surface3 else MiltonUiTokens.Surface2)
                        .detentClickable { toggleMemorySection("advanced") }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Advanced Controls",
                                fontSize = MiltonUiTokens.TypeLabel,
                                fontWeight = FontWeight.SemiBold,
                                color = MiltonUiTokens.TextPrimary
                            )
                            if (advancedModifiedCount > 0) {
                                Text(
                                    text = "$advancedModifiedCount edited",
                                    fontSize = MiltonUiTokens.TypeMicro,
                                    color = MiltonUiTokens.AccentPrimaryText
                                )
                            }
                        }
                        Icon(
                            imageVector = if (advancedOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (advancedOpen) "Collapse Advanced Controls" else "Expand Advanced Controls",
                            tint = MiltonUiTokens.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = advancedOpen) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {

                StudioSectionHeader("Pressure & Velocity Curves")

                ScrubberWithCurveRow(
                    label = "Size Curve",
                    value = brushSize,
                    onValueChange = onBrushSizeChange,
                    valueRange = 1f..1000f,
                    unit = "px",
                    displayDecimals = 1,
                    fillColor = MiltonUiTokens.AccentPrimary,
                    isCurveExpanded = expandedSection == BrushStudioAccordion.SIZE_CURVE,
                    onToggleCurve = { toggleSection(BrushStudioAccordion.SIZE_CURVE) },
                    curveConfig = if (sizeInputSource == CurveInputSource.PRESSURE) sizeBezierConfig else sizeVelocityBezierConfig,
                    onCurveConfigChange = if (sizeInputSource == CurveInputSource.PRESSURE) onSizeBezierConfigChange else onSizeVelocityBezierConfigChange,
                    inputSource = sizeInputSource,
                    onInputSourceChange = { sizeInputSource = it },
                    onDragStateChanged = { onBrushAdjustmentActiveChange(it, "Size") },
                    isChanged = diff.isChanged(BrushParamKey.SIZE_CURVE) || diff.isChanged(BrushParamKey.SIZE_VELOCITY_CURVE),
                    onReset = selectedPresetObj?.let { p ->
                        {
                            onSizeBezierConfigChange(p.sizeBezier)
                            onSizeVelocityBezierConfigChange(p.sizeVelocityBezier)
                        }
                    },
                    resetContentDescription = "Reset size curves to preset",
                    onTextInputActiveChanged = onTextInputActiveChanged
                )

                ScrubberWithCurveRow(
                    label = "Opacity Curve",
                    value = brushOpacity * 100f,
                    onValueChange = { onBrushOpacityChange(it / 100f) },
                    valueRange = 1f..100f,
                    unit = "%",
                    displayDecimals = 0,
                    fillColor = MiltonUiTokens.AccentCoverage,
                    isCurveExpanded = expandedSection == BrushStudioAccordion.OPACITY_CURVE,
                    onToggleCurve = { toggleSection(BrushStudioAccordion.OPACITY_CURVE) },
                    curveConfig = if (opacityInputSource == CurveInputSource.PRESSURE) opacityBezierConfig else opacityVelocityBezierConfig,
                    onCurveConfigChange = if (opacityInputSource == CurveInputSource.PRESSURE) onOpacityBezierConfigChange else onOpacityVelocityBezierConfigChange,
                    inputSource = opacityInputSource,
                    onInputSourceChange = { opacityInputSource = it },
                    onDragStateChanged = { onBrushAdjustmentActiveChange(it, "Opacity") },
                    isChanged = diff.isChanged(BrushParamKey.OPACITY_CURVE) || diff.isChanged(BrushParamKey.OPACITY_VELOCITY_CURVE),
                    onReset = selectedPresetObj?.let { p ->
                        {
                            onOpacityBezierConfigChange(p.opacityBezier)
                            onOpacityVelocityBezierConfigChange(p.opacityVelocityBezier)
                        }
                    },
                    resetContentDescription = "Reset opacity curves to preset",
                    onTextInputActiveChanged = onTextInputActiveChanged
                )

                ScrubberWithCurveRow(
                    label = "Hardness Curve",
                    value = brushHardness * 100f,
                    onValueChange = { onBrushHardnessChange(it / 100f) },
                    valueRange = 5f..98f,
                    unit = "%",
                    displayDecimals = 0,
                    fillColor = MiltonUiTokens.AccentSurface,
                    displaySuffix = if (brushType == BrushType.PENCIL) " (${LEAD_GRADES[hardnessToGradeIndex(brushHardness)]})" else null,
                    isCurveExpanded = expandedSection == BrushStudioAccordion.HARDNESS_CURVE,
                    onToggleCurve = { toggleSection(BrushStudioAccordion.HARDNESS_CURVE) },
                    curveConfig = if (hardnessInputSource == CurveInputSource.PRESSURE) hardnessBezierConfig else hardnessVelocityBezierConfig,
                    onCurveConfigChange = if (hardnessInputSource == CurveInputSource.PRESSURE) onHardnessBezierConfigChange else onHardnessVelocityBezierConfigChange,
                    inputSource = hardnessInputSource,
                    onInputSourceChange = { hardnessInputSource = it },
                    onDragStateChanged = { onBrushAdjustmentActiveChange(it, "Hardness") },
                    isChanged = diff.isChanged(BrushParamKey.HARDNESS_CURVE) || diff.isChanged(BrushParamKey.HARDNESS_VELOCITY_CURVE),
                    onReset = selectedPresetObj?.let { p ->
                        {
                            onHardnessBezierConfigChange(p.hardnessBezier)
                            onHardnessVelocityBezierConfigChange(p.hardnessVelocityBezier)
                        }
                    },
                    resetContentDescription = "Reset hardness curves to preset",
                    onTextInputActiveChanged = onTextInputActiveChanged
                )

                if (isSketch || isPaint) {
                    ScrubberWithCurveRow(
                        label = "Tilt",
                        value = brushTilt * 100f,
                        onValueChange = { onBrushTiltChange(it / 100f) },
                        valueRange = 0f..200f,
                        unit = "%",
                        displayDecimals = 0,
                        fillColor = MiltonUiTokens.AccentDynamics,
                        isCurveExpanded = expandedSection == BrushStudioAccordion.TILT_CURVE,
                        onToggleCurve = { toggleSection(BrushStudioAccordion.TILT_CURVE) },
                        curveConfig = tiltBezierConfig,
                        onCurveConfigChange = onTiltBezierConfigChange,
                        inputSource = null,
                        onInputSourceChange = null,
                        isChanged = diff.isChanged(BrushParamKey.TILT) || diff.isChanged(BrushParamKey.TILT_CURVE),
                        onReset = selectedPresetObj?.let { p ->
                            {
                                onBrushTiltChange(p.tilt)
                                onTiltBezierConfigChange(p.tiltBezier)
                            }
                        },
                        resetContentDescription = "Reset tilt and curve to preset",
                        onTextInputActiveChanged = onTextInputActiveChanged
                    )

                    val isTextureExpanded = sessionMemory.isOpen("texture")
                    val grainNames = BrushDefaults.GRAIN_NAMES
                    val currentGrainName = grainNames.getOrElse(grainType) { "Medium" }
                    val surfaceAccent = MiltonUiTokens.AccentSurface
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                            .background(if (isTextureExpanded) surfaceAccent else MiltonUiTokens.Surface3)
                            .detentClickable { toggleMemorySection("texture") }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Paper Texture",
                                fontSize = MiltonUiTokens.TypeLabel,
                                fontWeight = FontWeight.Medium,
                                color = if (isTextureExpanded) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextSecondary
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = currentGrainName,
                                    fontSize = MiltonUiTokens.TypeLabel,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isTextureExpanded) MiltonUiTokens.OnSelectionFill else surfaceAccent
                                )
                                Icon(
                                    imageVector = if (isTextureExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    tint = if (isTextureExpanded) MiltonUiTokens.OnSelectionFill else surfaceAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = isTextureExpanded) {
                        var grainThumbnails by remember { mutableStateOf<Map<Int, ImageBitmap>>(emptyMap()) }
                        LaunchedEffect(isTextureExpanded, grainRotation) {
                            if (!isTextureExpanded) return@LaunchedEffect
                            val cached = paperPreviews.get(grainRotation)
                            if (cached != null) {
                                grainThumbnails = cached
                                return@LaunchedEffect
                            }
                            // Keep the current swatches during a drag. The live stroke still updates.
                            if (grainThumbnails.isNotEmpty()) delay(60)
                            grainThumbnails = withContext(Dispatchers.Default) {
                                BrushDefaults.GRAIN_NAMES.indices.associateWith { id ->
                                    currentCoroutineContext().ensureActive()
                                    renderGrainThumbnailBitmap(id, grainRotation)
                                }
                            }
                            paperPreviews.put(grainRotation, grainThumbnails)
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(MiltonUiTokens.RadiusOuter))
                                .background(MiltonUiTokens.Surface2)
                                .padding(MiltonUiTokens.PadContainer),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // 2-row horizontally scrolling Paper Texture & Drawing Noise tiles with live thumbnails
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                BrushDefaults.GRAIN_NAMES.indices.chunked(2).forEach { colIndices ->
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.width(68.dp)
                                    ) {
                                        colIndices.forEach { id ->
                                            val name = BrushDefaults.GRAIN_NAMES[id]
                                            PaperTextureTileCard(
                                                label = name,
                                                thumbnail = grainThumbnails[id],
                                                isSelected = grainType == id,
                                                onClick = { onGrainTypeChange(id) }
                                            )
                                        }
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
                                fillColor = MiltonUiTokens.AccentSurface,
                                height = 30.dp,
                                onTextInputActiveChanged = onTextInputActiveChanged
                            )
                            ValueDragControl(
                                label = "Depth",
                                value = grainDepth * 100f,
                                onValueChange = { onGrainDepthChange(it / 100f) },
                                valueRange = 0f..100f,
                                unit = "%",
                                displayDecimals = 0,
                                fillColor = MiltonUiTokens.AccentSurface,
                                height = 30.dp,
                                onTextInputActiveChanged = onTextInputActiveChanged
                            )
                            if (isSketch || isPaint) {
                                ValueDragControl(
                                    label = "Paper Bite",
                                    value = paperBite * 100f,
                                    onValueChange = { onPaperBiteChange(it / 100f) },
                                    valueRange = 0f..100f,
                                    unit = "%",
                                    displayDecimals = 0,
                                    fillColor = MiltonUiTokens.AccentSurface,
                                    height = 30.dp,
                                    onTextInputActiveChanged = onTextInputActiveChanged
                                )
                            }
                            ValueDragControl(
                                label = "Rotation",
                                value = grainRotation,
                                onValueChange = onGrainRotationChange,
                                valueRange = 0f..360f,
                                unit = "°",
                                displayDecimals = 0,
                                fillColor = MiltonUiTokens.AccentSurface,
                                height = 30.dp,
                                onTextInputActiveChanged = onTextInputActiveChanged
                            )
                        }
                    }

                    if (isSketch) {
                        PresetDiffSliderRow(
                            isChanged = diff.isChanged(BrushParamKey.PARTICLE_NOISE),
                            onReset = selectedPresetObj?.let { p -> { onParticleNoiseChange(p.particleNoise) } }
                        ) {
                            ValueDragControl(
                                label = "Noise",
                                value = particleNoise * 100f,
                                onValueChange = { onParticleNoiseChange(it / 100f) },
                                valueRange = 0f..100f,
                                unit = "%",
                                displayDecimals = 0,
                                fillColor = MiltonUiTokens.AccentDynamics,
                                onTextInputActiveChanged = onTextInputActiveChanged,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    ScrubberWithCurveRow(
                        label = "Flow Curve",
                        value = brushFlow * 100f,
                        onValueChange = { onBrushFlowChange(it / 100f) },
                        valueRange = 1f..100f,
                        unit = "%",
                        displayDecimals = 0,
                        fillColor = MiltonUiTokens.AccentCoverage,
                        isCurveExpanded = expandedSection == BrushStudioAccordion.FLOW_CURVE,
                        onToggleCurve = { toggleSection(BrushStudioAccordion.FLOW_CURVE) },
                        curveConfig = if (flowInputSource == CurveInputSource.PRESSURE) flowBezierConfig else flowVelocityBezierConfig,
                        onCurveConfigChange = if (flowInputSource == CurveInputSource.PRESSURE) onFlowBezierConfigChange else onFlowVelocityBezierConfigChange,
                        inputSource = flowInputSource,
                        onInputSourceChange = { flowInputSource = it },
                        onDragStateChanged = { onBrushAdjustmentActiveChange(it, "Flow") },
                        isChanged = diff.isChanged(BrushParamKey.FLOW_CURVE) || diff.isChanged(BrushParamKey.FLOW_VELOCITY_CURVE),
                        onReset = selectedPresetObj?.let { p ->
                            {
                                onFlowBezierConfigChange(p.flowBezier)
                                onFlowVelocityBezierConfigChange(p.flowVelocityBezier)
                            }
                        },
                        resetContentDescription = "Reset flow curves to preset",
                        onTextInputActiveChanged = onTextInputActiveChanged
                    )

                    PresetDiffSliderRow(
                        isChanged = diff.isChanged(BrushParamKey.WETNESS),
                        onReset = selectedPresetObj?.let { p -> { onBrushWetnessChange(p.wetness) } }
                    ) {
                        ValueDragControl(
                            label = "Wetness",
                            value = brushWetness * 100f,
                            onValueChange = { onBrushWetnessChange(it / 100f) },
                            valueRange = 0f..100f,
                            unit = "%",
                            displayDecimals = 0,
                            fillColor = MiltonUiTokens.AccentSurface,
                            onTextInputActiveChanged = onTextInputActiveChanged,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (isPaint) {
                        PresetDiffSliderRow(
                            isChanged = diff.isChanged(BrushParamKey.COLOR_MIX),
                            onReset = selectedPresetObj?.let { p -> { onBrushColorMixChange(p.colorMix) } }
                        ) {
                            ValueDragControl(
                                label = "Color Mix",
                                value = brushColorMix * 100f,
                                onValueChange = { onBrushColorMixChange(it / 100f) },
                                valueRange = 0f..100f,
                                unit = "%",
                                displayDecimals = 0,
                                fillColor = MiltonUiTokens.AccentCoverage,
                                onTextInputActiveChanged = onTextInputActiveChanged,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        PresetDiffSliderRow(
                            isChanged = diff.isChanged(BrushParamKey.IMPASTO),
                            onReset = selectedPresetObj?.let { p -> { onBrushImpastoChange(p.impasto) } }
                        ) {
                            ValueDragControl(
                                label = "Impasto",
                                value = brushImpasto * 100f,
                                onValueChange = { onBrushImpastoChange(it / 100f) },
                                valueRange = 0f..100f,
                                unit = "%",
                                displayDecimals = 0,
                                fillColor = MiltonUiTokens.AccentDynamics,
                                onTextInputActiveChanged = onTextInputActiveChanged,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (brushType != BrushType.ERASER) {
                    PresetDiffSliderRow(
                        isChanged = diff.isChanged(BrushParamKey.MULTIPLY),
                        onReset = selectedPresetObj?.let { p -> { onBrushMultiplyChange(p.multiply) } }
                    ) {
                        ValueDragControl(
                            label = "Multiply",
                            value = brushMultiply * 100f,
                            onValueChange = { onBrushMultiplyChange(it / 100f) },
                            valueRange = 0f..100f,
                            unit = "%",
                            displayDecimals = 0,
                            fillColor = MiltonUiTokens.AccentCoverage,
                            onTextInputActiveChanged = onTextInputActiveChanged,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (!isPaint) {
                        PresetDiffSliderRow(
                            isChanged = diff.isChanged(BrushParamKey.POOLING),
                            onReset = selectedPresetObj?.let { p -> { onBrushPoolingChange(p.pooling) } }
                        ) {
                            ValueDragControl(
                                label = "Pooling",
                                value = brushPooling * 100f,
                                onValueChange = { onBrushPoolingChange(it / 100f) },
                                valueRange = 0f..100f,
                                unit = "%",
                                displayDecimals = 0,
                                fillColor = MiltonUiTokens.AccentCoverage,
                                onTextInputActiveChanged = onTextInputActiveChanged,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        PresetDiffSliderRow(
                            isChanged = diff.isChanged(BrushParamKey.SKIP),
                            onReset = selectedPresetObj?.let { p -> { onBrushSkipChange(p.skip) } }
                        ) {
                            ValueDragControl(
                                label = "Skip",
                                value = brushSkip * 100f,
                                onValueChange = { onBrushSkipChange(it / 100f) },
                                valueRange = 0f..100f,
                                unit = "%",
                                displayDecimals = 0,
                                fillColor = MiltonUiTokens.AccentDynamics,
                                onTextInputActiveChanged = onTextInputActiveChanged,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        PresetDiffSliderRow(
                            isChanged = diff.isChanged(BrushParamKey.JITTER),
                            onReset = selectedPresetObj?.let { p -> { onBrushJitterChange(p.jitter) } }
                        ) {
                            ValueDragControl(
                                label = "Jitter",
                                value = brushJitter * 100f,
                                onValueChange = { onBrushJitterChange(it / 100f) },
                                valueRange = 0f..100f,
                                unit = "%",
                                displayDecimals = 0,
                                fillColor = MiltonUiTokens.AccentDynamics,
                                onTextInputActiveChanged = onTextInputActiveChanged,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                } // end Advanced Controls Column
                } // end AnimatedVisibility(advancedOpen)
            }
        }
    }
}

@Composable
private fun PresetResetButton(
    onReset: () -> Unit,
    contentDescription: String = "Reset parameter to preset",
    height: androidx.compose.ui.unit.Dp = 28.dp
) {
    Box(
        modifier = Modifier
            .size(width = 28.dp, height = height)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(MiltonUiTokens.Surface3)
            .detentClickable(onClick = onReset),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = contentDescription,
            tint = MiltonUiTokens.AccentPrimaryText,
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun PresetDiffSliderRow(
    isChanged: Boolean,
    onReset: (() -> Unit)?,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        content()
        if (isChanged && onReset != null) {
            PresetResetButton(onReset = onReset)
        }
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
    fillColor: Color = MiltonUiTokens.AccentPrimary,
    displaySuffix: String? = null,
    isCurveExpanded: Boolean,
    onToggleCurve: () -> Unit,
    curveConfig: BezierControlPoints,
    onCurveConfigChange: (BezierControlPoints) -> Unit,
    inputSource: CurveInputSource? = CurveInputSource.PRESSURE,
    onInputSourceChange: ((CurveInputSource) -> Unit)? = null,
    onDragStateChanged: (Boolean) -> Unit = {},
    isChanged: Boolean = false,
    onReset: (() -> Unit)? = null,
    resetContentDescription: String = "Reset curve to preset",
    onTextInputActiveChanged: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ValueDragControl(
                label = label,
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                unit = unit,
                displayDecimals = displayDecimals,
                fillColor = fillColor,
                displaySuffix = displaySuffix,
                onDragStateChanged = onDragStateChanged,
                onTextInputActiveChanged = onTextInputActiveChanged,
                modifier = Modifier.weight(1f)
            )
            CurveToggleButton(
                isExpanded = isCurveExpanded,
                accentColor = fillColor,
                onClick = onToggleCurve
            )
            if (isChanged && onReset != null) {
                PresetResetButton(
                    onReset = onReset,
                    contentDescription = resetContentDescription,
                    height = 36.dp
                )
            }
        }
        AnimatedVisibility(visible = isCurveExpanded) {
            BezierCurveGraph(
                config = curveConfig,
                onConfigChange = onCurveConfigChange,
                inputSource = inputSource,
                onInputSourceChange = onInputSourceChange,
                curveColor = fillColor
            )
        }
    }
}

@Composable
private fun CurveToggleButton(
    isExpanded: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    val curveIconPath = remember { Path() }
    val bg = if (isExpanded) accentColor else MiltonUiTokens.Surface3
    val tint = if (isExpanded) MiltonUiTokens.OnSelectionFill else accentColor
    Box(
        modifier = Modifier
            .size(width = 36.dp, height = 36.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(bg)
            .detentClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(15.dp)) {
            val w = size.width
            val h = size.height
            curveIconPath.reset()
            curveIconPath.moveTo(w * 0.12f, h * 0.88f)
            curveIconPath.cubicTo(
                w * 0.45f, h * 0.88f,
                w * 0.55f, h * 0.12f,
                w * 0.88f, h * 0.12f
            )
            drawPath(
                path = curveIconPath,
                color = tint,
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
            )
            drawCircle(color = tint, radius = 1.5.dp.toPx(), center = Offset(w * 0.14f, h * 0.86f))
            drawCircle(color = tint, radius = 1.5.dp.toPx(), center = Offset(w * 0.86f, h * 0.14f))
        }
    }
}

@Composable
private fun StudioSectionHeader(title: String) {
    SectionMicroLabel(
        text = title,
        modifier = Modifier.padding(top = 2.dp)
    )
}

@Composable
private fun PaperTextureTileCard(
    label: String,
    thumbnail: ImageBitmap?,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(if (isSelected) MiltonUiTokens.AccentSurface else MiltonUiTokens.Surface2)
            .detentClickable(onClick = onClick)
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                .background(MiltonUiTokens.SurfaceInset)
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail,
                    contentDescription = "$label texture",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        }
        Text(
            text = label,
            fontSize = 9.5.sp,
            lineHeight = 11.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (isSelected) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp)
        )
    }
}

@Composable
private fun InfoHintCard(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(MiltonUiTokens.Surface2)
            .padding(10.dp)
    ) {
        Text(
            text = message,
            fontSize = MiltonUiTokens.TypeLabel,
            color = MiltonUiTokens.TextSecondary
        )
    }
}
