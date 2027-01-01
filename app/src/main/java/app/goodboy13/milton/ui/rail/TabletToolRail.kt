package app.goodboy13.milton.ui.rail

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import app.goodboy13.milton.ui.components.SmudgeIcon
import app.goodboy13.milton.ui.components.detentPress
import app.goodboy13.milton.ui.components.rememberReducedMotion
import app.goodboy13.milton.ui.components.thinAutoHideScrollbar
import app.goodboy13.milton.ui.state.BrushFavorites
import app.goodboy13.milton.ui.state.ToolActions
import app.goodboy13.milton.ui.state.ToolUiState
import app.goodboy13.milton.ui.theme.DockedSurface
import app.goodboy13.milton.ui.theme.MiltonMotion
import app.goodboy13.milton.ui.theme.MiltonUiTokens as Style
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Architectural docked tool rail using Stacked CAD Labels (icon over uppercase micro-label)
 * and flat filled-bar numeric scrubbers for Size and Opacity.
 */
@Composable
fun TabletToolRail(
    tool: ToolUiState,
    actions: ToolActions,
    grip: Modifier,
    dockedRight: Boolean = false,
    showRecentColors: Boolean = true,
    favorites: BrushFavorites,
    onFavoritesChange: (BrushFavorites) -> Unit,
    studioOpen: Boolean,
    onStudio: (Boolean) -> Unit
) {
    val scrollState = rememberScrollState()
    DockedSurface(
        color = Style.Surface2,
        borderStart = dockedRight,
        borderEnd = !dockedRight,
        modifier = Modifier.fillMaxHeight()
    ) {
        Column(
            Modifier
                .width(Style.RailWidth)
                .fillMaxHeight()
                .thinAutoHideScrollbar(scrollState)
                .verticalScroll(scrollState)
                .padding(horizontal = Style.PadContainer, vertical = Style.PadContainer),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // Dock side-swap grip
            Box(
                grip
                    .fillMaxWidth()
                    .height(22.dp)
                    .clip(RoundedCornerShape(Style.RadiusInner))
                    .semantics { contentDescription = "Drag or tap to swap rail side" },
                contentAlignment = Alignment.Center
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.size(20.dp, 1.5.dp).background(Style.BorderStrong))
                    Box(Modifier.size(20.dp, 1.5.dp).background(Style.BorderStrong))
                }
            }

            HorizontalDivider(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                thickness = 1.dp,
                color = Style.Hairline
            )

            val active = if (tool.brushType == BrushType.PEN) BrushType.PENCIL else tool.brushType
            val toolOrder = listOf(BrushType.PENCIL, BrushType.PAINTBRUSH, BrushType.SMUDGE,
                BrushType.ERASER, BrushType.LASSO, BrushType.LIQUIFY)
            val activeIndex = if (tool.isEyedropperActive) -1 else toolOrder.indexOf(active)
            val reducedMotion = rememberReducedMotion()
            val highlightOffset by animateDpAsState(
                targetValue = (activeIndex.coerceAtLeast(0) * 51).dp,
                animationSpec = tween(
                    durationMillis = if (reducedMotion) 0 else MiltonMotion.ToolHighlightMs,
                    easing = MiltonMotion.DetentEasing
                ),
                label = "ActiveToolHighlightOffset"
            )
            Box(modifier = Modifier.fillMaxWidth()) {
                if (activeIndex >= 0) {
                    Box(
                        modifier = Modifier
                            .offset(y = highlightOffset)
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(Style.RadiusInner))
                            .background(Style.SelectionFill)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (brush in toolOrder) {
                        val selected = active == brush && !tool.isEyedropperActive
                        ToolButton(brush, selected, onTap = {
                            if (!selected) actions.onBrushTypeChange(brush)
                            else onStudio(!studioOpen)
                        }, onHold = {
                            if (!selected) actions.onBrushTypeChange(brush)
                            onStudio(true)
                        })
                    }
                }
            }

            if (active != BrushType.LASSO && active != BrushType.LIQUIFY) {
                HorizontalDivider(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    thickness = 1.dp,
                    color = Style.Hairline
                )
                RailFilledScrubber(
                    label = "SIZE",
                    value = tool.brushSize,
                    isSize = true,
                    change = actions.onBrushSizeChange,
                    adjust = actions.onBrushAdjustmentActiveChange
                ) { onStudio(!studioOpen) }
                RailFilledScrubber(
                    label = if (active == BrushType.SMUDGE) "STR" else "OPAC",
                    paramName = if (active == BrushType.SMUDGE) "Strength" else "Opacity",
                    value = tool.brushOpacity,
                    isSize = false,
                    change = actions.onBrushOpacityChange,
                    adjust = actions.onBrushAdjustmentActiveChange
                ) { onStudio(!studioOpen) }
            }
            if (favorites.pins.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 3.dp), color = Style.Hairline)
                FavoriteButtons(favorites, tool, actions, onFavoritesChange)
            }
            if (showRecentColors && tool.recentColors.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 3.dp), color = Style.Hairline)
                RecentColorStrip(tool.recentColors, tool.brushColorRgb) { color ->
                    if (tool.isEyedropperActive) actions.onToggleEyedropper()
                    actions.onBrushColorChange(color)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

private fun BrushType.cadLabel(): String = when (this) {
    BrushType.PENCIL, BrushType.PEN -> "SKETCH"
    BrushType.PAINTBRUSH -> "PAINT"
    BrushType.SMUDGE -> "SMUDGE"
    BrushType.ERASER -> "ERASE"
    BrushType.LASSO -> "LASSO"
    BrushType.LIQUIFY -> "LIQUIFY"
}

@Composable
private fun ToolButton(brush: BrushType, active: Boolean, onTap: () -> Unit, onHold: () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }

    val bg by animateColorAsState(
        targetValue = if (pressed && !active) Style.Surface3 else Color.Transparent,
        animationSpec = tween(MiltonMotion.FastDurationMs, easing = MiltonMotion.DetentEasing),
        label = "ToolSelectionBg"
    )
    val iconTint by animateColorAsState(
        targetValue = if (active) Style.OnSelectionFill else Style.TextPrimary,
        animationSpec = tween(MiltonMotion.FastDurationMs, easing = MiltonMotion.DetentEasing),
        label = "ToolIconTint"
    )
    val labelTint by animateColorAsState(
        targetValue = if (active) Style.OnSelectionFill else Style.TextSecondary,
        animationSpec = tween(MiltonMotion.FastDurationMs, easing = MiltonMotion.DetentEasing),
        label = "ToolLabelTint"
    )
    val icon = Modifier.size(19.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .detentPress(pressed)
            .clip(RoundedCornerShape(Style.RadiusInner))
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
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); tap() },
                    onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); hold() }
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
    ) {
        when (brush) {
            BrushType.PENCIL -> PencilIcon(iconTint, icon)
            BrushType.PAINTBRUSH -> PaintbrushIcon(iconTint, icon)
            BrushType.SMUDGE -> SmudgeIcon(iconTint, icon)
            BrushType.ERASER -> EraserIcon(iconTint, icon)
            BrushType.LASSO -> LassoIcon(iconTint, icon)
            BrushType.LIQUIFY -> LiquifyIcon(iconTint, icon)
            else -> Icon(Icons.Outlined.Edit, null, icon, iconTint)
        }
        Text(
            text = brush.cadLabel(),
            fontFamily = Style.FontFamily,
            fontSize = 8.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            letterSpacing = 0.52.sp,
            color = labelTint,
            maxLines = 1
        )
    }
}

/**
 * Recessed tonal well filled-bar scrubber for rail Size/Opacity adjustments.
 * Horizontal/vertical drag scrubs smoothly; tap opens Brush Studio.
 */
@Composable
private fun RailFilledScrubber(
    label: String,
    paramName: String = "Size",
    value: Float,
    isSize: Boolean,
    change: (Float) -> Unit,
    adjust: (Boolean, String) -> Unit,
    open: () -> Unit
) {
    val current by rememberUpdatedState(value)
    val set by rememberUpdatedState(change)
    val preview by rememberUpdatedState(adjust)
    val tap by rememberUpdatedState(open)
    val accent = if (isSize) Style.AccentPrimary else Style.AccentCoverage
    val textAccent = if (isSize) Style.AccentPrimaryText else Style.AccentCoverageText
    var dragging by remember { mutableStateOf(false) }

    val fraction = if (isSize) {
        (ln(value.coerceIn(1f, 1000f)) / ln(1000f)).coerceIn(0f, 1f)
    } else {
        value.coerceIn(0.01f, 1f)
    }
    val text = if (isSize) "${value.roundToInt()}px" else "${(value * 100).roundToInt()}%"

    Box(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .detentPress(dragging)
            .clip(RoundedCornerShape(Style.RadiusInner))
            .background(Style.Surface3)
            .semantics {
                contentDescription = "$paramName $text"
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
                                preview(true, paramName)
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
                        if (dragging) preview(false, paramName)
                        dragging = false
                    }
                }
            }
    ) {
        // Vertical flat tonal bar fill from bottom
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(fraction)
                .background(accent.copy(alpha = if (dragging) 0.28f else 0.18f))
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(2.dp)
                .background(accent)
        )
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            Text(
                text = label,
                fontFamily = Style.FontFamily,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.52.sp,
                color = if (dragging) textAccent else Style.TextMuted,
                maxLines = 1
            )
            Text(
                text = text,
                fontFamily = Style.MonoFontFamily,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (dragging) textAccent else Style.TextPrimary,
                maxLines = 1,
                style = TextStyle(fontFeatureSettings = Style.TabularNums)
            )
        }
    }
}
