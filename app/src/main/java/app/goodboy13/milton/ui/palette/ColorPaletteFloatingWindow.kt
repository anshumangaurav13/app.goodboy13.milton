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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.core.constants.ColorWheelMode
import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.preferences.ToolPreferences
import app.goodboy13.milton.ui.components.ColorSpacePicker
import app.goodboy13.milton.ui.components.PanelHeader
import app.goodboy13.milton.ui.components.PickerColorState
import app.goodboy13.milton.ui.components.SectionMicroLabel
import app.goodboy13.milton.ui.components.detentClickable
import app.goodboy13.milton.ui.components.thinAutoHideScrollbar
import app.goodboy13.milton.ui.components.tonalWellInput
import app.goodboy13.milton.ui.theme.MiltonUiTokens

/**
 * Docked Color Studio inspector content (hosted inside DockedSurface):
 * - 4 labeled color spaces: OKLab, OKLCH, HSV, HSL
 * - Unified square + 3 live-gradient sliders
 * - Studio Swatches & Recent Colors
 * - Recessed tonal well #RRGGBB editor + Eyedropper toggle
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
    val scrollState = rememberScrollState()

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

    Column(modifier = modifier.width(276.dp)) {
        PanelHeader("Color", onClose, detail = pickerMode.label, leading = {
            Box(
                Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color(activeColorInt))
                    .border(1.dp, MiltonUiTokens.BorderStrong, CircleShape)
            )
        })

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .thinAutoHideScrollbar(scrollState)
                .verticalScroll(scrollState)
                .padding(MiltonUiTokens.SpaceMd),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                squareSize = 196.dp
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SectionMicroLabel("Studio Swatches")
                SwatchRow(
                    colors = PaletteDefaults.QUICK_PALETTE_COLORS,
                    activeColorInt = activeColorInt,
                    onSelect = ::selectColor
                )
            }

            if (recentColors.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SectionMicroLabel("Recent")
                    SwatchRow(
                        colors = recentColors.take(8),
                        activeColorInt = activeColorInt,
                        onSelect = ::selectColor
                    )
                }
            }

            HorizontalDivider(color = MiltonUiTokens.Hairline, thickness = 1.dp)

            // Active Preview + Recessed Hex Well + Eyedropper Toggle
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
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(activeColorInt))
                            .border(1.dp, MiltonUiTokens.BorderStrong, CircleShape)
                    )

                    if (!isEditingHex) {
                        val hexString = String.format("#%06X", 0xFFFFFF and activeColorInt)
                        Row(
                            modifier = Modifier
                                .height(38.dp)
                                .tonalWellInput(focused = false)
                                .clickable {
                                    hexDraft = String.format("%06X", 0xFFFFFF and activeColorInt)
                                    isEditingHex = true
                                }
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = hexString,
                                fontFamily = MiltonUiTokens.MonoFontFamily,
                                fontSize = MiltonUiTokens.TypeMono,
                                fontWeight = FontWeight.Medium,
                                style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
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
                                .height(38.dp)
                                .tonalWellInput(focused = true)
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "#",
                                fontFamily = MiltonUiTokens.MonoFontFamily,
                                fontSize = MiltonUiTokens.TypeMono,
                                color = MiltonUiTokens.TextMuted
                            )
                            BasicTextField(
                                value = hexDraft,
                                onValueChange = { next ->
                                    hexDraft = next.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
                                },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = MiltonUiTokens.TextPrimary,
                                    fontSize = MiltonUiTokens.TypeMono,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = MiltonUiTokens.MonoFontFamily,
                                    fontFeatureSettings = MiltonUiTokens.TabularNums
                                ),
                                cursorBrush = SolidColor(MiltonUiTokens.AccentPrimary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { commitHexInput() }),
                                modifier = Modifier
                                    .width(62.dp)
                                    .focusRequester(hexFocusRequester)
                            )
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                                    .detentClickable { commitHexInput() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Apply Hex",
                                    tint = MiltonUiTokens.AccentSuccess,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(MiltonUiTokens.TouchTargetMin)
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                        .background(
                            if (isEyedropperActive) MiltonUiTokens.SelectionFill
                            else MiltonUiTokens.Surface3
                        )
                        .detentClickable(onClick = onToggleEyedropper),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Colorize,
                        contentDescription = "Eyedropper",
                        tint = if (isEyedropperActive) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextPrimary,
                        modifier = Modifier.size(17.dp)
                    )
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
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusOuter))
            .background(MiltonUiTokens.Surface3)
            .padding(MiltonUiTokens.PadContainer),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ColorWheelMode.entries.forEach { mode ->
            val isSelected = (mode == selectedMode)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                    .background(if (isSelected) MiltonUiTokens.SelectionFill else Color.Transparent)
                    .detentClickable { onSelectMode(mode) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mode.label,
                    fontFamily = MiltonUiTokens.MonoFontFamily,
                    fontSize = MiltonUiTokens.TypeMicro,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextSecondary,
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
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        colors.forEach { col ->
            val isSelected = (col == activeColorInt)
            Box(
                modifier = Modifier
                    .size(23.dp)
                    .clip(CircleShape)
                    .border(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) MiltonUiTokens.TextPrimary else MiltonUiTokens.BorderSubtle,
                        shape = CircleShape
                    )
                    .padding(if (isSelected) 2.dp else 0.dp)
                    .clip(CircleShape)
                    .background(Color(col))
                    .clickable { onSelect(col) }
            )
        }
    }
}
