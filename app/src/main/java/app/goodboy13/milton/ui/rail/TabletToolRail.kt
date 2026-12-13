package app.goodboy13.milton.ui.rail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.ui.components.EraserIcon
import app.goodboy13.milton.ui.components.LassoIcon
import app.goodboy13.milton.ui.components.LiquifyIcon
import app.goodboy13.milton.ui.components.PaintbrushIcon
import app.goodboy13.milton.ui.components.PenIcon
import app.goodboy13.milton.ui.components.PencilIcon
import app.goodboy13.milton.ui.theme.DockedCorner
import app.goodboy13.milton.ui.theme.MiltonDockedSurface
import app.goodboy13.milton.ui.theme.MiltonPopoverSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Option A Left-Docked Thumb Tool Rail:
 * - Compact 52dp rail with 40-44dp reachable hit zones and consistent 4dp grid spacing.
 * - Exposes Brush, Eraser, Lasso, Liquify.
 * - Vertical Size & Opacity scrubbers with unclipped Popup readouts + live center Brush Stamp preview.
 * - One-tap Eyedropper & Color disc.
 */
@Composable
fun TabletToolRail(
    activeBrush: BrushType,
    isEyedropperActive: Boolean = false,
    onSelectBrush: (BrushType) -> Unit,
    onOpenToolParameters: () -> Unit,
    onToggleEyedropper: () -> Unit = {},
    size: Float,
    onSizeChange: (Float) -> Unit,
    opacity: Float,
    onOpacityChange: (Float) -> Unit,
    onBrushAdjustmentActiveChange: (isActive: Boolean, parameterLabel: String) -> Unit = { _, _ -> },
    colorRgb: Int,
    onOpenColorPicker: () -> Unit
) {
    val railShape = RoundedCornerShape(
        topStart = 0.dp,
        bottomStart = 0.dp,
        topEnd = MiltonUiTokens.RadiusDock,
        bottomEnd = MiltonUiTokens.RadiusDock
    )
    val haptic = LocalHapticFeedback.current
    val isDrawingGroupActive = activeBrush == BrushType.PENCIL ||
        activeBrush == BrushType.PEN ||
        activeBrush == BrushType.PAINTBRUSH

    MiltonDockedSurface(
        corner = DockedCorner.LEFT_CENTER,
        shape = railShape
    ) {
        Column(
            modifier = Modifier
                .width(MiltonUiTokens.RailWidth)
                .padding(vertical = MiltonUiTokens.SpaceSm, horizontal = MiltonUiTokens.SpaceXs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // 1. Primary Brush (single unified Brush tool)
            ToolButton(
                brushType = BrushType.PENCIL,
                isSelected = !isEyedropperActive && isDrawingGroupActive,
                onSelect = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectBrush(BrushType.PENCIL)
                },
                onOpenMenu = onOpenToolParameters
            )

            // 2. Eraser, Lasso, Liquify
            listOf(
                BrushType.ERASER,
                BrushType.LASSO,
                BrushType.LIQUIFY
            ).forEach { tool ->
                ToolButton(
                    brushType = tool,
                    isSelected = !isEyedropperActive && activeBrush == tool,
                    onSelect = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectBrush(tool)
                    },
                    onOpenMenu = onOpenToolParameters
                )
            }

            HorizontalDivider(
                color = MiltonUiTokens.DividerSubtle,
                thickness = 1.dp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
            )

            QuickRailSizeScrubber(
                size = size,
                onSizeChange = onSizeChange,
                onAdjustingChanged = { active -> onBrushAdjustmentActiveChange(active, "Size") },
                onOpenMenu = onOpenToolParameters
            )

            QuickRailOpacityScrubber(
                opacity = opacity,
                onOpacityChange = onOpacityChange,
                onAdjustingChanged = { active -> onBrushAdjustmentActiveChange(active, "Opacity") },
                onOpenMenu = onOpenToolParameters
            )

            HorizontalDivider(
                color = MiltonUiTokens.DividerSubtle,
                thickness = 1.dp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
            )

            // Quick Eyedropper Toggle
            Surface(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusCard))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleEyedropper()
                    },
                shape = RoundedCornerShape(MiltonUiTokens.RadiusCard),
                color = if (isEyedropperActive) MiltonUiTokens.AccentPrimaryContainer else Color.Transparent,
                border = if (isEyedropperActive) BorderStroke(1.2.dp, MiltonUiTokens.AccentPrimary) else null
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Colorize,
                        contentDescription = "Eyedropper",
                        tint = if (isEyedropperActive) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Active Color Swatch Disc
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { onOpenColorPicker() },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(colorRgb))
                        .border(1.5.dp, MiltonUiTokens.TextPrimary.copy(alpha = 0.85f), CircleShape)
                )
            }
        }
    }
}

@Composable
private fun ToolButton(
    brushType: BrushType,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onOpenMenu: () -> Unit,
    subBadge: String? = null
) {
    Surface(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusCard))
            .pointerInput(isSelected) {
                detectTapGestures(
                    onTap = {
                        if (isSelected) onOpenMenu() else onSelect()
                    },
                    onLongPress = {
                        if (!isSelected) onSelect()
                        onOpenMenu()
                    }
                )
            },
        shape = RoundedCornerShape(MiltonUiTokens.RadiusCard),
        color = if (isSelected) MiltonUiTokens.AccentPrimaryContainer else Color.Transparent,
        border = if (isSelected) BorderStroke(1.2.dp, MiltonUiTokens.AccentPrimary) else null
    ) {
        Box(contentAlignment = Alignment.Center) {
            val iconTint = if (isSelected) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextMuted
            when (brushType) {
                BrushType.PEN -> PenIcon(tint = iconTint, modifier = Modifier.size(19.dp))
                BrushType.PENCIL -> PencilIcon(tint = iconTint, modifier = Modifier.size(19.dp))
                BrushType.PAINTBRUSH -> PaintbrushIcon(tint = iconTint, modifier = Modifier.size(19.dp))
                BrushType.ERASER -> EraserIcon(tint = iconTint, modifier = Modifier.size(19.dp))
                BrushType.LASSO -> LassoIcon(tint = iconTint, modifier = Modifier.size(19.dp))
                BrushType.LIQUIFY -> LiquifyIcon(tint = iconTint, modifier = Modifier.size(19.dp))
            }

            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(MiltonUiTokens.AccentPrimary)
                )
            }
            if (subBadge != null) {
                Text(
                    text = subBadge,
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiltonUiTokens.AccentPrimarySoft,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 1.dp, end = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun QuickRailSizeScrubber(
    size: Float,
    onSizeChange: (Float) -> Unit,
    onAdjustingChanged: (Boolean) -> Unit,
    onOpenMenu: () -> Unit
) {
    val density = LocalDensity.current
    val touchSlopPx = LocalViewConfiguration.current.touchSlop
    var isDragging by remember { mutableStateOf(false) }
    val curSizeState = rememberUpdatedState(size)
    val onSizeChangeState = rememberUpdatedState(onSizeChange)
    val onAdjustingState = rememberUpdatedState(onAdjustingChanged)
    val onOpenMenuState = rememberUpdatedState(onOpenMenu)
    val popupOffsetX = with(density) { 52.dp.roundToPx() }

    Box(
        modifier = Modifier
            .width(42.dp)
            .height(42.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusCard))
            .background(if (isDragging) MiltonUiTokens.AccentPrimaryContainer else MiltonUiTokens.SurfaceControl)
            .border(
                1.dp,
                if (isDragging) MiltonUiTokens.AccentPrimary else MiltonUiTokens.BorderSubtle,
                RoundedCornerShape(MiltonUiTokens.RadiusCard)
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startX = down.position.x
                    val startY = down.position.y
                    var lastX = startX
                    var lastY = startY
                    var accumulatedSize = curSizeState.value
                    var movedPastSlop = false
                    down.consume()

                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            val curX = change.position.x
                            val curY = change.position.y
                            val totalDist = hypot(curX - startX, curY - startY)
                            if (!movedPastSlop && totalDist >= touchSlopPx) {
                                movedPastSlop = true
                                isDragging = true
                                onAdjustingState.value(true)
                            }
                            if (movedPastSlop) {
                                val dx = curX - lastX
                                val dy = -(curY - lastY)
                                val primaryDelta = if (kotlin.math.abs(dy) >= kotlin.math.abs(dx)) dy else dx
                                val stepMultiplier = (0.04f + 0.006f * accumulatedSize).coerceIn(0.05f, 3.0f)
                                accumulatedSize = (accumulatedSize + primaryDelta * stepMultiplier).coerceIn(1f, 1000f)
                                onSizeChangeState.value(accumulatedSize)
                            }
                            lastX = curX
                            lastY = curY
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })

                    if (movedPastSlop) {
                        isDragging = false
                        onAdjustingState.value(false)
                    } else {
                        onOpenMenuState.value()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            val dotDp = (4f + (size.coerceIn(1f, 300f) / 300f) * 10f).dp
            Box(
                modifier = Modifier.size(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(dotDp)
                        .clip(CircleShape)
                        .background(if (isDragging) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextPrimary)
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            val label = if (size < 10f) String.format(Locale.US, "%.1f", size) else "${size.roundToInt()}"
            Text(
                text = label,
                color = if (isDragging) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                fontSize = MiltonUiTokens.TypeCaption,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }

        if (isDragging) {
            val label = if (size < 10f) String.format(Locale.US, "%.1f", size) else "${size.roundToInt()}"
            RailScrubberBadge(
                text = "Size: $label px",
                accentColor = MiltonUiTokens.AccentPrimary,
                offsetX = popupOffsetX
            )
        }
    }
}

@Composable
private fun QuickRailOpacityScrubber(
    opacity: Float,
    onOpacityChange: (Float) -> Unit,
    onAdjustingChanged: (Boolean) -> Unit,
    onOpenMenu: () -> Unit
) {
    val density = LocalDensity.current
    val touchSlopPx = LocalViewConfiguration.current.touchSlop
    var isDragging by remember { mutableStateOf(false) }
    val curOpacityState = rememberUpdatedState(opacity)
    val onOpacityChangeState = rememberUpdatedState(onOpacityChange)
    val onAdjustingState = rememberUpdatedState(onAdjustingChanged)
    val onOpenMenuState = rememberUpdatedState(onOpenMenu)
    val popupOffsetX = with(density) { 52.dp.roundToPx() }

    Box(
        modifier = Modifier
            .width(42.dp)
            .height(36.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusCard))
            .background(if (isDragging) MiltonUiTokens.AccentCautionContainer else MiltonUiTokens.SurfaceControl)
            .border(
                1.dp,
                if (isDragging) MiltonUiTokens.AccentCaution else MiltonUiTokens.BorderSubtle,
                RoundedCornerShape(MiltonUiTokens.RadiusCard)
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startX = down.position.x
                    val startY = down.position.y
                    var lastX = startX
                    var lastY = startY
                    var accumulatedOpacity = curOpacityState.value
                    var movedPastSlop = false
                    down.consume()

                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            val curX = change.position.x
                            val curY = change.position.y
                            val totalDist = hypot(curX - startX, curY - startY)
                            if (!movedPastSlop && totalDist >= touchSlopPx) {
                                movedPastSlop = true
                                isDragging = true
                                onAdjustingState.value(true)
                            }
                            if (movedPastSlop) {
                                val dx = curX - lastX
                                val dy = -(curY - lastY)
                                val primaryDelta = if (kotlin.math.abs(dy) >= kotlin.math.abs(dx)) dy else dx
                                accumulatedOpacity = (accumulatedOpacity + primaryDelta * 0.004f).coerceIn(0.01f, 1.0f)
                                onOpacityChangeState.value(accumulatedOpacity)
                            }
                            lastX = curX
                            lastY = curY
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })

                    if (movedPastSlop) {
                        isDragging = false
                        onAdjustingState.value(false)
                    } else {
                        onOpenMenuState.value()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val pct = (opacity * 100f).roundToInt()
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "$pct%",
                color = if (isDragging) MiltonUiTokens.AccentCaution else MiltonUiTokens.TextPrimary,
                fontSize = MiltonUiTokens.TypeCaption,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            // Subtle fill gauge inside button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MiltonUiTokens.SurfaceInset)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(opacity.coerceIn(0.05f, 1f))
                        .height(3.dp)
                        .background(MiltonUiTokens.AccentCaution)
                )
            }
        }

        if (isDragging) {
            RailScrubberBadge(
                text = "Opacity: $pct%",
                accentColor = MiltonUiTokens.AccentCaution,
                offsetX = popupOffsetX
            )
        }
    }
}

@Composable
private fun RailScrubberBadge(
    text: String,
    accentColor: Color,
    offsetX: Int
) {
    Popup(
        alignment = Alignment.CenterStart,
        offset = IntOffset(x = offsetX, y = 0)
    ) {
        MiltonPopoverSurface(
            shape = RoundedCornerShape(MiltonUiTokens.RadiusControl),
            borderColor = accentColor,
            elevation = 10.dp
        ) {
            Text(
                text = text,
                color = MiltonUiTokens.TextPrimary,
                fontSize = MiltonUiTokens.TypeLabel,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}
