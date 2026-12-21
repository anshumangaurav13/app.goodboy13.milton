package app.goodboy13.milton.ui.palette

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.core.constants.ColorWheelMode
import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.preferences.ToolPreferences
import app.goodboy13.milton.ui.components.HsvColorWheel
import app.goodboy13.milton.ui.components.OklabColorSpace
import app.goodboy13.milton.ui.components.OklabColorWheel
import app.goodboy13.milton.ui.components.OklabLchSliders
import app.goodboy13.milton.ui.components.PanelHeader
import app.goodboy13.milton.ui.theme.MiltonPopoverSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.cos
import kotlin.math.sin

/**
 * Option A Left-Anchored Color Studio Popover:
 * - 6-mode HSV Color Wheel switcher with active mode label
 * - Spacious 176dp wheel
 * - Labeled Studio Swatches & Recent Colors
 * - Direct editable #RRGGBB chip + Eyedropper toggle
 */
@Composable
fun ColorPalettePopover(
    currentColorRgb: Int,
    onColorSelected: (Int) -> Unit,
    recentColors: List<Int>,
    isEyedropperActive: Boolean,
    onToggleEyedropper: () -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var wheelMode by remember { mutableStateOf(ToolPreferences.loadColorWheelMode(context)) }

    val initialHsv = remember(currentColorRgb) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(currentColorRgb, hsv)
        hsv
    }

    val initialOklch = remember {
        OklabColorSpace.rgbIntToOklch(currentColorRgb, fallbackHueDeg = 240f)
    }

    var hue by remember { mutableFloatStateOf(if (initialHsv[1] > 0.05f) initialHsv[0] else 210f) }
    var saturation by remember { mutableFloatStateOf(initialHsv[1]) }
    var value by remember { mutableFloatStateOf(initialHsv[2]) }
    var okL by remember { mutableFloatStateOf(initialOklch.l) }
    var okC by remember { mutableFloatStateOf(initialOklch.c) }
    var okH by remember { mutableFloatStateOf(initialOklch.hDeg) }
    var lastEmittedRgb by remember { mutableStateOf<Int?>(null) }
    var isEditingHex by remember { mutableStateOf(false) }
    var hexDraft by remember { mutableStateOf("") }
    val hexFocusRequester = remember { FocusRequester() }

    fun syncFromRgb(col: Int) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(col, hsv)
        if (hsv[1] > 0.04f && hsv[2] > 0.04f) {
            hue = hsv[0]
        }
        if (hsv[2] > 0.04f) {
            saturation = hsv[1]
        }
        value = hsv[2]
        val lch = OklabColorSpace.rgbIntToOklch(col, fallbackHueDeg = okH)
        okL = lch.l
        okC = lch.c
        if (lch.c > OklabColorSpace.EPS_CHROMA) {
            okH = lch.hDeg
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onTextInputActiveChanged(false)
        }
    }

    LaunchedEffect(isEditingHex) {
        onTextInputActiveChanged(isEditingHex)
        if (isEditingHex) {
            hexFocusRequester.requestFocus()
        } else {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(currentColorRgb) {
        if (lastEmittedRgb == currentColorRgb) {
            return@LaunchedEffect
        }
        syncFromRgb(currentColorRgb)
    }

    val activeColorInt = remember(wheelMode, hue, saturation, value, okL, okC, okH) {
        if (wheelMode == ColorWheelMode.OKLAB) {
            OklabColorSpace.oklchToRgbInt(okL, okC, okH)
        } else {
            android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value))
        }
    }

    fun emitColor(col: Int) {
        lastEmittedRgb = col
        onColorSelected(col)
    }

    fun selectColor(col: Int) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(col, hsv)
        if (hsv[1] > 0.02f && hsv[2] > 0.02f) {
            hue = hsv[0]
        }
        saturation = hsv[1]
        value = hsv[2]
        val lch = OklabColorSpace.rgbIntToOklch(col, fallbackHueDeg = okH)
        okL = lch.l
        okC = lch.c
        if (lch.c > OklabColorSpace.EPS_CHROMA) {
            okH = lch.hDeg
        }
        emitColor(col)
    }

    fun commitHexInput() {
        val cleaned = hexDraft.trim().removePrefix("#")
        if (cleaned.length == 6) {
            val rgb = cleaned.toIntOrNull(16)
            if (rgb != null) {
                selectColor((0xFF shl 24) or rgb)
            }
        }
        isEditingHex = false
    }

    MiltonPopoverSurface(
        shape = RoundedCornerShape(MiltonUiTokens.RadiusWindow),
        modifier = modifier.width(272.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            PanelHeader("Color", onClose, detail = wheelMode.label, leading = {
                Box(Modifier.size(18.dp).clip(CircleShape).background(Color(activeColorInt))
                    .border(1.dp, MiltonUiTokens.BorderStrong, CircleShape))
            })

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(MiltonUiTokens.SpaceMd),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ColorWheelModeSwitcher(
                    selectedMode = wheelMode,
                    onSelectMode = { next ->
                        if (next != wheelMode) {
                            syncFromRgb(activeColorInt)
                            wheelMode = next
                            ToolPreferences.saveColorWheelMode(context, next)
                        }
                    }
                )

                if (wheelMode == ColorWheelMode.OKLAB) {
                    OklabColorWheel(
                        okL = okL,
                        okC = okC,
                        okH = okH,
                        onLchChange = { nextL, nextC, nextH ->
                            okL = nextL
                            okC = nextC
                            okH = nextH
                        },
                        onColorChanged = ::emitColor,
                        wheelSize = 176.dp
                    )
                    OklabLchSliders(
                        okL = okL,
                        okC = okC,
                        okH = okH,
                        onLchChange = { nextL, nextC, nextH ->
                            okL = nextL
                            okC = nextC
                            okH = nextH
                        },
                        onColorChanged = ::emitColor
                    )
                } else {
                    HsvColorWheel(
                        hue = hue,
                        onHueChange = { hue = it },
                        saturation = saturation,
                        onSaturationChange = { saturation = it },
                        value = value,
                        onValueChange = { value = it },
                        onColorChanged = ::emitColor,
                        wheelSize = 176.dp,
                        mode = wheelMode
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "STUDIO SWATCHES",
                        fontSize = MiltonUiTokens.TypeCaption,
                        fontWeight = FontWeight.Bold,
                        color = MiltonUiTokens.TextMuted
                    )
                    SwatchRow(
                        colors = PaletteDefaults.QUICK_PALETTE_COLORS,
                        activeColorInt = activeColorInt,
                        onSelect = ::selectColor
                    )
                }

                if (recentColors.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "RECENT",
                            fontSize = MiltonUiTokens.TypeCaption,
                            fontWeight = FontWeight.Bold,
                            color = MiltonUiTokens.TextMuted
                        )
                        SwatchRow(
                            colors = recentColors.take(8),
                            activeColorInt = activeColorInt,
                            onSelect = ::selectColor
                        )
                    }
                }

                HorizontalDivider(color = MiltonUiTokens.DividerSubtle, thickness = 1.dp)

                // Active Preview + Editable Hex + Eyedropper Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(activeColorInt))
                                .border(1.5.dp, MiltonUiTokens.TextPrimary.copy(alpha = 0.85f), CircleShape)
                        )

                        if (!isEditingHex) {
                            val hexString = String.format("#%06X", 0xFFFFFF and activeColorInt)
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
                                    .background(MiltonUiTokens.SurfaceControl)
                                    .border(1.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusControl))
                                    .clickable {
                                        hexDraft = String.format("%06X", 0xFFFFFF and activeColorInt)
                                        isEditingHex = true
                                    }
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = hexString,
                                    fontSize = MiltonUiTokens.TypeLabel,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = MiltonUiTokens.TextPrimary
                                )
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit Hex Color",
                                    tint = MiltonUiTokens.TextMuted,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
                                    .background(MiltonUiTokens.SurfaceInset)
                                    .border(1.dp, MiltonUiTokens.AccentPrimary, RoundedCornerShape(MiltonUiTokens.RadiusControl))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "#",
                                    fontSize = MiltonUiTokens.TypeLabel,
                                    fontFamily = FontFamily.Monospace,
                                    color = MiltonUiTokens.TextMuted
                                )
                                BasicTextField(
                                    value = hexDraft,
                                    onValueChange = { next ->
                                        val filtered = next.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
                                        hexDraft = filtered
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = MiltonUiTokens.TextPrimary,
                                        fontSize = MiltonUiTokens.TypeLabel,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    cursorBrush = SolidColor(MiltonUiTokens.AccentPrimary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { commitHexInput() }),
                                    modifier = Modifier
                                        .width(56.dp)
                                        .focusRequester(hexFocusRequester)
                                )
                                IconButton(
                                    onClick = { commitHexInput() },
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Apply Hex",
                                        tint = MiltonUiTokens.AccentSuccess,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = onToggleEyedropper,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(
                                if (isEyedropperActive) MiltonUiTokens.AccentPrimaryContainer
                                else MiltonUiTokens.SurfaceControl
                            )
                            .border(
                                width = 1.dp,
                                color = if (isEyedropperActive) MiltonUiTokens.AccentPrimary else MiltonUiTokens.BorderSubtle,
                                shape = CircleShape
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Colorize,
                            contentDescription = "Eyedropper",
                            tint = if (isEyedropperActive) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorWheelModeSwitcher(
    selectedMode: ColorWheelMode,
    onSelectMode: (ColorWheelMode) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .background(MiltonUiTokens.SurfaceInset)
            .border(1.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ColorWheelMode.entries.forEach { mode ->
            val isSelected = (mode == selectedMode)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(26.dp)
                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                    .background(if (isSelected) MiltonUiTokens.AccentPrimaryContainer else Color.Transparent)
                    .border(
                        width = if (isSelected) 1.dp else 0.dp,
                        color = if (isSelected) MiltonUiTokens.AccentPrimary else Color.Transparent,
                        shape = RoundedCornerShape(MiltonUiTokens.RadiusChip)
                    )
                    .clickable { onSelectMode(mode) },
                contentAlignment = Alignment.Center
            ) {
                ColorWheelModeIcon(
                    mode = mode,
                    tint = if (isSelected) MiltonUiTokens.AccentPrimarySoft else MiltonUiTokens.TextMuted
                )
            }
        }
    }
}

@Composable
private fun ColorWheelModeIcon(
    mode: ColorWheelMode,
    tint: Color
) {
    val iconPath = remember { Path() }
    Canvas(modifier = Modifier.size(15.dp)) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val stroke = Stroke(width = 1.3.dp.toPx())
        when (mode) {
            ColorWheelMode.SQUARE -> {
                drawCircle(color = tint.copy(alpha = 0.65f), radius = w * 0.44f, style = stroke)
                val side = w * 0.46f
                drawRect(
                    color = tint,
                    topLeft = Offset(cx - side / 2f, cy - side / 2f),
                    size = Size(side, side),
                    style = stroke
                )
            }
            ColorWheelMode.TRIANGLE -> {
                drawCircle(color = tint.copy(alpha = 0.65f), radius = w * 0.44f, style = stroke)
                val r = w * 0.34f
                iconPath.reset()
                for (i in 0 until 3) {
                    val a = Math.toRadians((i * 120 - 90).toDouble())
                    val px = cx + r * cos(a).toFloat()
                    val py = cy + r * sin(a).toFloat()
                    if (i == 0) iconPath.moveTo(px, py) else iconPath.lineTo(px, py)
                }
                iconPath.close()
                drawPath(path = iconPath, color = tint, style = stroke)
            }
            ColorWheelMode.CIRCLE -> {
                drawCircle(color = tint, radius = w * 0.42f, style = stroke)
                drawCircle(color = tint.copy(alpha = 0.35f), radius = w * 0.24f)
            }
            ColorWheelMode.DIAMOND -> {
                drawCircle(color = tint.copy(alpha = 0.65f), radius = w * 0.44f, style = stroke)
                val r = w * 0.32f
                iconPath.reset()
                iconPath.moveTo(cx, cy - r)
                iconPath.lineTo(cx + r, cy)
                iconPath.lineTo(cx, cy + r)
                iconPath.lineTo(cx - r, cy)
                iconPath.close()
                drawPath(path = iconPath, color = tint, style = stroke)
            }
            ColorWheelMode.HEXAGON -> {
                val r = w * 0.43f
                iconPath.reset()
                for (i in 0 until 6) {
                    val a = Math.toRadians((i * 60 - 30).toDouble())
                    val px = cx + r * cos(a).toFloat()
                    val py = cy + r * sin(a).toFloat()
                    if (i == 0) iconPath.moveTo(px, py) else iconPath.lineTo(px, py)
                }
                iconPath.close()
                drawPath(path = iconPath, color = tint, style = stroke)
                drawCircle(color = tint, radius = w * 0.13f)
            }
            ColorWheelMode.CLASSIC -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.08f, h * 0.08f),
                    size = Size(w * 0.84f, h * 0.56f),
                    cornerRadius = CornerRadius(1.5.dp.toPx()),
                    style = stroke
                )
                drawRoundRect(
                    color = tint.copy(alpha = 0.75f),
                    topLeft = Offset(w * 0.08f, h * 0.76f),
                    size = Size(w * 0.84f, h * 0.16f),
                    cornerRadius = CornerRadius(1.dp.toPx())
                )
            }
            ColorWheelMode.OKLAB -> {
                drawCircle(color = tint.copy(alpha = 0.65f), radius = w * 0.44f, style = stroke)
                iconPath.reset()
                iconPath.moveTo(cx - w * 0.14f, cy - h * 0.27f)
                iconPath.quadraticTo(cx + w * 0.30f, cy - h * 0.05f, cx - w * 0.14f, cy + h * 0.27f)
                iconPath.close()
                drawPath(path = iconPath, color = tint, style = stroke)
            }
        }
    }
}

@Composable
fun SwatchRow(
    colors: List<Int>,
    activeColorInt: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
    ) {
        colors.forEach { col ->
            val isSelected = (col == activeColorInt)
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(col))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MiltonUiTokens.AccentPrimary else MiltonUiTokens.BorderDefault,
                        shape = CircleShape
                    )
                    .clickable { onSelect(col) }
            )
        }
    }
}
