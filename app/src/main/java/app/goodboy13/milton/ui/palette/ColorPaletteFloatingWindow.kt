package app.goodboy13.milton.ui.palette

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.core.constants.ColorWheelMode
import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.preferences.ToolPreferences
import app.goodboy13.milton.ui.components.DraggableFloatingWindow
import app.goodboy13.milton.ui.components.FloatingWindowState
import app.goodboy13.milton.ui.components.HsvColorWheel
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.cos
import kotlin.math.sin

/**
 * Floating, draggable color palette containing:
 * - Multi-mode Color Wheel switcher (Square, Triangle, Circle, Diamond, Hexagon, Classic).
 * - Quick studio swatches and recent colors.
 * - Direct editable Hex code chip (#RRGGBB).
 * - Eyedropper sampling toggle.
 */
@Composable
fun ColorPaletteFloatingWindow(
    currentColorRgb: Int,
    onColorSelected: (Int) -> Unit,
    recentColors: List<Int>,
    isEyedropperActive: Boolean,
    onToggleEyedropper: () -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit = {},
    onClose: () -> Unit,
    containerWidth: Int,
    containerHeight: Int,
    state: FloatingWindowState,
    onBringToFront: () -> Unit = {},
    onDragFinished: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var wheelMode by remember { mutableStateOf(ToolPreferences.loadColorWheelMode(context)) }

    val initialHsv = remember(currentColorRgb) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(currentColorRgb, hsv)
        hsv
    }

    var hue by remember { mutableFloatStateOf(if (initialHsv[1] > 0.05f) initialHsv[0] else 210f) }
    var saturation by remember { mutableFloatStateOf(if (initialHsv[1] > 0.05f) initialHsv[1] else 0.85f) }
    var value by remember { mutableFloatStateOf(initialHsv[2]) }
    var isEditingHex by remember { mutableStateOf(false) }
    var hexDraft by remember { mutableStateOf("") }
    val hexFocusRequester = remember { FocusRequester() }

    DisposableEffect(Unit) {
        onDispose {
            if (isEditingHex) onTextInputActiveChanged(false)
        }
    }

    LaunchedEffect(isEditingHex) {
        onTextInputActiveChanged(isEditingHex)
        if (isEditingHex) {
            hexFocusRequester.requestFocus()
        }
    }

    LaunchedEffect(currentColorRgb) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(currentColorRgb, hsv)
        if (hsv[1] > 0.04f && hsv[2] > 0.04f) {
            hue = hsv[0]
        }
        if (hsv[2] > 0.04f && hsv[1] > 0.02f) {
            saturation = hsv[1]
        }
        value = hsv[2]
    }

    val activeColorInt = remember(hue, saturation, value) {
        android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value))
    }

    fun selectColor(col: Int) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(col, hsv)
        if (hsv[1] > 0.02f && hsv[2] > 0.02f) {
            hue = hsv[0]
        }
        saturation = hsv[1]
        value = hsv[2]
        onColorSelected(col)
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

    DraggableFloatingWindow(
        title = "Color • ${wheelMode.label}",
        onClose = onClose,
        containerWidth = containerWidth,
        containerHeight = containerHeight,
        state = state,
        onBringToFront = onBringToFront,
        onDragFinished = onDragFinished,
        modifier = modifier.width(216.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ColorWheelModeSwitcher(
                selectedMode = wheelMode,
                onSelectMode = { next ->
                    wheelMode = next
                    ToolPreferences.saveColorWheelMode(context, next)
                }
            )

            Spacer(modifier = Modifier.height(6.dp))

            HsvColorWheel(
                hue = hue,
                onHueChange = { hue = it },
                saturation = saturation,
                onSaturationChange = { saturation = it },
                value = value,
                onValueChange = { value = it },
                onColorChanged = onColorSelected,
                wheelSize = 158.dp,
                mode = wheelMode
            )

            Spacer(modifier = Modifier.height(7.dp))

            // Quick Studio Swatches Row
            SwatchRow(
                colors = PaletteDefaults.QUICK_PALETTE_COLORS,
                activeColorInt = activeColorInt,
                onSelect = ::selectColor
            )

            // Recent Colors Row
            if (recentColors.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                SwatchRow(
                    colors = recentColors.take(8),
                    activeColorInt = activeColorInt,
                    onSelect = ::selectColor
                )
            }

            Spacer(modifier = Modifier.height(7.dp))
            HorizontalDivider(color = MiltonUiTokens.DividerSubtle, thickness = 1.dp)
            Spacer(modifier = Modifier.height(6.dp))

            // Active Preview + Editable Hex + Eyedropper Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(activeColorInt))
                            .border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape)
                    )

                    if (!isEditingHex) {
                        val hexString = String.format("#%06X", 0xFFFFFF and activeColorInt)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                                .background(MiltonUiTokens.SurfaceControl)
                                .border(1.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusChip))
                                .clickable {
                                    hexDraft = String.format("%06X", 0xFFFFFF and activeColorInt)
                                    isEditingHex = true
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = hexString,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                color = MiltonUiTokens.TextPrimary
                            )
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit hex color",
                                tint = MiltonUiTokens.TextMuted,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                                .background(MiltonUiTokens.SurfaceInset)
                                .border(1.dp, MiltonUiTokens.AccentPrimary, RoundedCornerShape(MiltonUiTokens.RadiusChip))
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "#",
                                fontSize = 11.sp,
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
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace
                                ),
                                cursorBrush = SolidColor(MiltonUiTokens.AccentPrimary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { commitHexInput() }),
                                modifier = Modifier
                                    .width(50.dp)
                                    .focusRequester(hexFocusRequester)
                            )
                            Text(
                                text = "✓",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiltonUiTokens.AccentSuccess,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { commitHexInput() }
                                    .padding(horizontal = 2.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onToggleEyedropper,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(
                            if (isEyedropperActive) MiltonUiTokens.AccentPrimary.copy(alpha = 0.28f)
                            else MiltonUiTokens.SurfaceControl
                        )
                        .border(
                            width = 1.dp,
                            color = if (isEyedropperActive) MiltonUiTokens.AccentPrimary else MiltonUiTokens.BorderDefault,
                            shape = CircleShape
                        )
                ) {
                    Icon(
                        imageVector = Icons.Default.Colorize,
                        contentDescription = "Eyedropper",
                        tint = if (isEyedropperActive) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextPrimary,
                        modifier = Modifier.size(14.dp)
                    )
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
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ColorWheelMode.entries.forEach { mode ->
            val isSelected = (mode == selectedMode)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(22.dp)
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
    Canvas(modifier = Modifier.size(14.dp)) {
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
                val path = Path().apply {
                    for (i in 0 until 3) {
                        val a = Math.toRadians((i * 120 - 90).toDouble())
                        val px = cx + r * cos(a).toFloat()
                        val py = cy + r * sin(a).toFloat()
                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
                drawPath(path = path, color = tint, style = stroke)
            }
            ColorWheelMode.CIRCLE -> {
                drawCircle(color = tint, radius = w * 0.42f, style = stroke)
                drawCircle(color = tint.copy(alpha = 0.35f), radius = w * 0.24f)
            }
            ColorWheelMode.DIAMOND -> {
                drawCircle(color = tint.copy(alpha = 0.65f), radius = w * 0.44f, style = stroke)
                val r = w * 0.32f
                val path = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r, cy)
                    lineTo(cx, cy + r)
                    lineTo(cx - r, cy)
                    close()
                }
                drawPath(path = path, color = tint, style = stroke)
            }
            ColorWheelMode.HEXAGON -> {
                val r = w * 0.43f
                val path = Path().apply {
                    for (i in 0 until 6) {
                        val a = Math.toRadians((i * 60 - 30).toDouble())
                        val px = cx + r * cos(a).toFloat()
                        val py = cy + r * sin(a).toFloat()
                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
                drawPath(path = path, color = tint, style = stroke)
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
        }
    }
}

@Composable
private fun SwatchRow(
    colors: List<Int>,
    activeColorInt: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
    ) {
        colors.forEach { col ->
            val isSelected = (col == activeColorInt)
            Box(
                modifier = Modifier
                    .size(19.dp)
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
