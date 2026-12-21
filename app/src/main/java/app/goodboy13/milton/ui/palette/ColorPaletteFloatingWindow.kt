package app.goodboy13.milton.ui.palette

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import app.goodboy13.milton.ui.components.ColorSpacePicker
import app.goodboy13.milton.ui.components.PanelHeader
import app.goodboy13.milton.ui.components.PickerColorState
import app.goodboy13.milton.ui.theme.MiltonPopoverSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens

/**
 * Floating Color Studio Popover:
 * - 4 labeled color spaces: OKLab, OKLCH, HSV, HSL
 * - Unified square + 3 live-gradient sliders
 * - Studio Swatches & Recent Colors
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
    var pickerMode by remember { mutableStateOf(ToolPreferences.loadColorWheelMode(context)) }
    var pickerState by remember {
        mutableStateOf(PickerColorState.fromRgb(currentColorRgb, pickerMode))
    }
    var lastEmittedRgb by remember { mutableStateOf<Int?>(null) }
    var isEditingHex by remember { mutableStateOf(false) }
    var hexDraft by remember { mutableStateOf("") }
    val hexFocusRequester = remember { FocusRequester() }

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
        pickerState = PickerColorState.fromRgb(currentColorRgb, pickerMode, previous = pickerState)
    }

    val activeColorInt = remember(pickerState) { pickerState.toRgbInt() }

    fun emitColor(col: Int) {
        lastEmittedRgb = col
        onColorSelected(col)
    }

    fun selectColor(col: Int) {
        pickerState = PickerColorState.fromRgb(col, pickerMode, previous = pickerState)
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
            PanelHeader("Color", onClose, detail = pickerMode.label, leading = {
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
                ColorSpaceModeSwitcher(
                    selectedMode = pickerMode,
                    onSelectMode = { next ->
                        if (next != pickerMode) {
                            pickerState = PickerColorState.fromRgb(activeColorInt, next, previous = pickerState)
                            pickerMode = next
                            ToolPreferences.saveColorWheelMode(context, next)
                        }
                    }
                )

                ColorSpacePicker(
                    state = pickerState,
                    onStateChange = { pickerState = it },
                    onColorChanged = ::emitColor,
                    squareSize = 188.dp
                )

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
private fun ColorSpaceModeSwitcher(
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
                Text(
                    text = mode.label,
                    fontSize = MiltonUiTokens.TypeCaption,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) MiltonUiTokens.AccentPrimarySoft else MiltonUiTokens.TextMuted,
                    maxLines = 1
                )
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
