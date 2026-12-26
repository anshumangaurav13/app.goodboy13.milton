package app.goodboy13.milton.ui.rail

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.ui.components.EraserIcon
import app.goodboy13.milton.ui.components.LassoIcon
import app.goodboy13.milton.ui.components.LiquifyIcon
import app.goodboy13.milton.ui.components.PaintbrushIcon
import app.goodboy13.milton.ui.components.PencilIcon
import app.goodboy13.milton.ui.state.ToolActions
import app.goodboy13.milton.ui.state.ToolUiState
import app.goodboy13.milton.ui.theme.FloatingSurface
import app.goodboy13.milton.ui.theme.MiltonMotion
import app.goodboy13.milton.ui.theme.MiltonUiTokens as Style
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun TabletToolRail(
    tool: ToolUiState,
    actions: ToolActions,
    grip: Modifier,
    studioOpen: Boolean,
    onStudio: (Boolean) -> Unit
) {
    FloatingSurface(radius = Style.RadiusDock) {
        Column(
            Modifier
                .width(Style.RailWidth)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(grip.fillMaxWidth().height(20.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(18.dp, 2.dp).background(Style.BorderStrong, CircleShape))
            }
            val active = if (tool.brushType == BrushType.PEN) BrushType.PENCIL else tool.brushType
            for (brush in listOf(BrushType.PENCIL, BrushType.PAINTBRUSH, BrushType.ERASER, BrushType.LASSO, BrushType.LIQUIFY)) {
                val selected = active == brush && !tool.isEyedropperActive
                ToolButton(brush, selected, onTap = {
                    if (!selected) actions.onBrushTypeChange(brush)
                    else onStudio(!studioOpen)
                }, onHold = {
                    if (!selected) actions.onBrushTypeChange(brush)
                    onStudio(true)
                })
            }
            if (active == BrushType.LASSO || active == BrushType.LIQUIFY) return@Column
            HorizontalDivider(Modifier.width(32.dp).padding(vertical = 2.dp), color = Style.DividerSubtle)
            Scrubber(
                "Size",
                Icons.Outlined.Adjust,
                tool.brushSize,
                actions.onBrushSizeChange,
                actions.onBrushAdjustmentActiveChange
            ) { onStudio(!studioOpen) }
            Scrubber(
                "Opacity",
                Icons.Outlined.WaterDrop,
                tool.brushOpacity,
                actions.onBrushOpacityChange,
                actions.onBrushAdjustmentActiveChange
            ) { onStudio(!studioOpen) }
        }
    }
}

@Composable
private fun ToolButton(brush: BrushType, active: Boolean, onTap: () -> Unit, onHold: () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val haptic = LocalHapticFeedback.current
    val bg by animateColorAsState(
        if (active) Style.SelectionFill else Color.Transparent,
        tween(MiltonMotion.MicroDurationMs, easing = MiltonMotion.StandardEasing),
        label = "Tool selection"
    )
    val tint by animateColorAsState(
        if (active) Style.OnSelectionFill else Style.TextPrimary,
        tween(MiltonMotion.MicroDurationMs, easing = MiltonMotion.StandardEasing),
        label = "Tool icon"
    )
    val icon = Modifier.size(21.dp)
    Box(
        Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(Style.RadiusControl))
            .background(bg)
            .semantics {
                selected = active
                contentDescription = brush.displayName
                role = Role.Button
                onClick { tap(); true }
                onLongClick("Brush Studio") { hold(); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); tap() },
                    onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); hold() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        when (brush) {
            BrushType.PENCIL -> PencilIcon(tint, icon)
            BrushType.PAINTBRUSH -> PaintbrushIcon(tint, icon)
            BrushType.ERASER -> EraserIcon(tint, icon)
            BrushType.LASSO -> LassoIcon(tint, icon)
            BrushType.LIQUIFY -> LiquifyIcon(tint, icon)
            else -> Icon(Icons.Outlined.Edit, null, icon, tint)
        }
    }
}

@Composable
private fun Scrubber(
    label: String,
    icon: ImageVector,
    value: Float,
    change: (Float) -> Unit,
    adjust: (Boolean, String) -> Unit,
    open: () -> Unit
) {
    val current by rememberUpdatedState(value)
    val set by rememberUpdatedState(change)
    val preview by rememberUpdatedState(adjust)
    val tap by rememberUpdatedState(open)
    val isSize = label == "Size"
    val accent = if (isSize) Style.AccentPrimary else Style.AccentCoverage
    var dragging by remember { mutableStateOf(false) }
    val bg = if (dragging) accent else Color.Transparent
    val iconTint = if (dragging) Style.OnSelectionFill else accent
    val textTint = if (dragging) Style.OnSelectionFill else Style.TextPrimary
    val text = if (isSize) "${value.roundToInt()}px" else "${(value * 100).roundToInt()}%"
    Column(
        Modifier
            .size(46.dp, 46.dp)
            .clip(RoundedCornerShape(Style.RadiusControl))
            .background(bg)
            .semantics {
                contentDescription = "$label $text"
                onClick { tap(); true }
            }
            .pointerInput(label) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    var v = current
                    var last = down.position
                    try {
                        while (true) {
                            val point = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!point.pressed) {
                                if (!dragging && !point.isConsumed) tap()
                                break
                            }
                            if (point.isConsumed) break
                            if (!dragging && (point.position - down.position).getDistance() >= viewConfiguration.touchSlop) {
                                dragging = true
                                preview(true, label)
                            }
                            if (dragging) {
                                val delta = point.position - last
                                val d = if (abs(delta.y) >= abs(delta.x)) -delta.y else delta.x
                                v = if (isSize) (v + d * (0.04f + 0.006f * v).coerceIn(0.05f, 3f)).coerceIn(1f, 1000f)
                                else (v + d * 0.004f).coerceIn(0.01f, 1f)
                                set(v)
                            }
                            point.consume()
                            last = point.position
                        }
                    } finally {
                        if (dragging) preview(false, label)
                        dragging = false
                    }
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        Icon(icon, null, Modifier.size(16.dp), iconTint)
        Text(
            text,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = textTint,
            maxLines = 1,
            style = TextStyle(fontFeatureSettings = Style.TabularNums)
        )
    }
}
