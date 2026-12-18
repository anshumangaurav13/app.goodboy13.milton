package app.goodboy13.milton.ui.rail

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.ui.components.EraserIcon
import app.goodboy13.milton.ui.components.LassoIcon
import app.goodboy13.milton.ui.components.LiquifyIcon
import app.goodboy13.milton.ui.state.ToolActions
import app.goodboy13.milton.ui.state.ToolUiState
import app.goodboy13.milton.ui.theme.FloatingSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens as Style
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
fun TabletToolRail(
    tool: ToolUiState,
    actions: ToolActions,
    grip: Modifier,
    onQuick: () -> Unit,
    onStudio: () -> Unit
) {
    FloatingSurface(radius = 22.dp) {
        Column(
            Modifier.width(Style.RailWidth).verticalScroll(rememberScrollState()).padding(bottom = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(grip.fillMaxWidth().height(25.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(22.dp, 3.dp).background(Style.BorderStrong, CircleShape))
            }
            val active = when (tool.brushType) {
                BrushType.PAINTBRUSH, BrushType.PEN -> BrushType.PENCIL
                else -> tool.brushType
            }
            for (brush in listOf(BrushType.PENCIL, BrushType.ERASER, BrushType.LASSO, BrushType.LIQUIFY)) {
                val selected = active == brush && !tool.isEyedropperActive
                val sketch = brush == BrushType.PENCIL || brush == BrushType.ERASER
                ToolButton(brush, selected, onTap = {
                    if (!selected) actions.onBrushTypeChange(brush)
                    else if (sketch) onQuick() else onStudio()
                }, onHold = {
                    if (!selected) actions.onBrushTypeChange(brush)
                    onStudio()
                })
            }
            if (active == BrushType.LASSO || active == BrushType.LIQUIFY) return@Column
            HorizontalDivider(Modifier.width(34.dp).padding(vertical = 2.dp), color = Style.DividerSubtle)
            Scrubber("Size", Icons.Outlined.Adjust, tool.brushSize, actions.onBrushSizeChange,
                actions.onBrushAdjustmentActiveChange, onQuick)
            Scrubber("Opacity", Icons.Outlined.WaterDrop, tool.brushOpacity, actions.onBrushOpacityChange,
                actions.onBrushAdjustmentActiveChange, onQuick)
        }
    }
}

@Composable
private fun ToolButton(brush: BrushType, active: Boolean, onTap: () -> Unit, onHold: () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val haptic = LocalHapticFeedback.current
    val bg by animateColorAsState(
        if (active) Color(0xFF3466ED) else Color.Transparent,
        spring(stiffness = 850f), label = "Tool selection"
    )
    val tint = if (active) Color.White else Style.TextPrimary
    val icon = Modifier.size(25.dp)
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(bg)
            .semantics {
                selected = active
                contentDescription = brush.displayName
                role = Role.Button
                onClick { tap(); true }
                onLongClick("Brush Studio") { hold(); true }
            }.pointerInput(Unit) {
                detectTapGestures(
                    onTap = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); tap() },
                    onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); hold() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        when (brush) {
            BrushType.ERASER -> EraserIcon(tint, icon)
            BrushType.LASSO -> LassoIcon(tint, icon)
            BrushType.LIQUIFY -> LiquifyIcon(tint, icon)
            else -> Icon(Icons.Outlined.Edit, null, icon, tint)
        }
    }
}

@Composable
private fun Scrubber(
    label: String, icon: ImageVector, value: Float, change: (Float) -> Unit,
    adjust: (Boolean, String) -> Unit, open: () -> Unit
) {
    val current by rememberUpdatedState(value)
    val set by rememberUpdatedState(change)
    val preview by rememberUpdatedState(adjust)
    val tap by rememberUpdatedState(open)
    val isSize = label == "Size"
    var dragging by remember { mutableStateOf(false) }
    val tint = if (dragging) Style.AccentPrimary else Style.TextPrimary
    val text = if (isSize) "${value.roundToInt()} px" else "${(value * 100).roundToInt()}%"
    Column(
        Modifier.size(52.dp, 52.dp).semantics {
            contentDescription = "$label $text"
            onClick { tap(); true }
        }.pointerInput(label) {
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
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint)
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = tint, maxLines = 1)
    }
}

@Composable
fun QuickBrushPanel(tool: ToolUiState, actions: ToolActions, onStudio: () -> Unit) {
    FloatingSurface(radius = 20.dp) {
        Column(Modifier.width(212.dp).padding(horizontal = 18.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (tool.brushType == BrushType.PENCIL) tool.activePreset else tool.brushType.displayName,
                    Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    color = Style.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                IconButton(onStudio, Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.Tune, "Brush Studio", tint = Style.AccentPrimary, modifier = Modifier.size(21.dp))
                }
            }
            QuickSlider("Size", "${tool.brushSize.roundToInt()} px", ln(tool.brushSize.coerceAtLeast(1f)) / ln(1000f),
                { actions.onBrushSizeChange(1000f.pow(it)) }, actions.onBrushAdjustmentActiveChange)
            QuickSlider("Opacity", "${(tool.brushOpacity * 100).roundToInt()}%", tool.brushOpacity,
                { actions.onBrushOpacityChange(it.coerceAtLeast(0.01f)) }, actions.onBrushAdjustmentActiveChange)
        }
    }
}

@Composable
private fun QuickSlider(
    label: String, readout: String, fraction: Float, change: (Float) -> Unit, adjust: (Boolean, String) -> Unit
) {
    val set by rememberUpdatedState(change)
    val preview by rememberUpdatedState(adjust)
    val accent = Style.AccentPrimary
    val track = Style.BorderSubtle
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 13.sp, color = Style.TextMuted)
        Text(readout, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Style.TextPrimary)
    }
    Canvas(Modifier.fillMaxWidth().height(36.dp).semantics {
        contentDescription = label
        stateDescription = readout
        progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
        setProgress { set(it.coerceIn(0f, 1f)); true }
    }.pointerInput(label) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            val inset = 7.dp.toPx()
            fun update(x: Float) = set(((x - inset) / (size.width - 2 * inset).coerceAtLeast(1f)).coerceIn(0f, 1f))
            preview(true, label)
            try {
                update(down.position.x)
                drag(down.id) { update(it.position.x); it.consume() }
            } finally {
                preview(false, label)
            }
        }
    }) {
        val r = 7.dp.toPx()
        val thumb = Offset(r + (size.width - 2 * r) * fraction, center.y)
        val left = Offset(r, center.y)
        drawLine(track, left, Offset(size.width - r, center.y), 4.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(accent, left, thumb, 4.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(accent, r, thumb)
        drawCircle(Color.White, 2.5.dp.toPx(), thumb)
    }
}
