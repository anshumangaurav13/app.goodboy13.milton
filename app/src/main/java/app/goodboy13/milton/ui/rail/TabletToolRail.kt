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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.core.brush.BrushType
import app.goodboy13.milton.ui.components.EraserIcon
import app.goodboy13.milton.ui.components.LassoIcon
import app.goodboy13.milton.ui.components.LiquifyIcon
import app.goodboy13.milton.ui.components.PaintbrushIcon
import app.goodboy13.milton.ui.components.PenIcon
import app.goodboy13.milton.ui.components.PencilIcon
import app.goodboy13.milton.ui.theme.DockedCorner
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import app.goodboy13.milton.ui.theme.dockedEdgeBorder
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Left-docked vertical rail: attached directly to left edge, flat on left and rounded on right.
 */
@Composable
fun TabletToolRail(
    activeBrush: BrushType,
    onSelectBrush: (BrushType) -> Unit,
    onOpenToolParameters: () -> Unit,
    size: Float,
    onSizeChange: (Float) -> Unit,
    opacity: Float,
    onOpacityChange: (Float) -> Unit,
    colorRgb: Int,
    onOpenColorPicker: () -> Unit
) {
    val railShape = RoundedCornerShape(
        topStart = 0.dp,
        bottomStart = 0.dp,
        topEnd = 16.dp,
        bottomEnd = 16.dp
    )
    Surface(
        modifier = Modifier
            .width(56.dp)
            .shadow(elevation = 12.dp, shape = railShape)
            .clip(railShape)
            .dockedEdgeBorder(DockedCorner.LEFT_CENTER, radius = 16.dp),
        color = MiltonUiTokens.SurfaceDock,
        shape = railShape,
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Core Tools exposed on the rail
            listOf(
                BrushType.PENCIL,
                BrushType.ERASER,
                BrushType.LASSO,
                BrushType.LIQUIFY
            ).forEach { tool ->
                ToolButton(
                    brushType = tool,
                    isSelected = activeBrush == tool,
                    onSelect = { onSelectBrush(tool) },
                    onOpenMenu = onOpenToolParameters
                )
            }

            HorizontalDivider(
                color = MiltonUiTokens.DividerSubtle,
                thickness = 1.dp,
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
            )

            QuickRailSizeScrubber(
                size = size,
                onSizeChange = onSizeChange,
                onOpenMenu = onOpenToolParameters
            )

            QuickRailOpacityScrubber(
                opacity = opacity,
                onOpacityChange = onOpacityChange,
                onOpenMenu = onOpenToolParameters
            )

            HorizontalDivider(
                color = MiltonUiTokens.DividerSubtle,
                thickness = 1.dp,
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
            )

            // Active Color Swatch Disc
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(colorRgb))
                    .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                    .clickable { onOpenColorPicker() }
            )
        }
    }
}

@Composable
private fun ToolButton(
    brushType: BrushType,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onOpenMenu: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusCard))
            .pointerInput(brushType, isSelected) {
                detectTapGestures(
                    onTap = {
                        if (isSelected) {
                            onOpenMenu()
                        } else {
                            onSelect()
                        }
                    },
                    onLongPress = {
                        onSelect()
                        onOpenMenu()
                    }
                )
            },
        color = if (isSelected) MiltonUiTokens.AccentPrimaryContainer else Color.Transparent,
        shape = RoundedCornerShape(MiltonUiTokens.RadiusCard),
        border = if (isSelected) BorderStroke(1.25.dp, MiltonUiTokens.AccentPrimary) else null
    ) {
        Box(contentAlignment = Alignment.Center) {
            val tint = if (isSelected) Color.White else MiltonUiTokens.TextMuted
            when (brushType) {
                BrushType.PEN -> PenIcon(tint = tint, modifier = Modifier.size(22.dp))
                BrushType.PENCIL -> PencilIcon(tint = tint, modifier = Modifier.size(22.dp))
                BrushType.PAINTBRUSH -> PaintbrushIcon(tint = tint, modifier = Modifier.size(22.dp))
                BrushType.ERASER -> EraserIcon(tint = tint, modifier = Modifier.size(22.dp))
                BrushType.LASSO -> LassoIcon(tint = tint, modifier = Modifier.size(22.dp))
                BrushType.LIQUIFY -> LiquifyIcon(tint = tint, modifier = Modifier.size(22.dp))
            }

            // Subtle corner dot signaling "tap again to open tool parameters"
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(MiltonUiTokens.AccentPrimarySoft)
                )
            }
        }
    }
}

/**
 * Compact Size Scrubber on the Rail with density-independent live readout badge.
 */
@Composable
private fun QuickRailSizeScrubber(
    size: Float,
    onSizeChange: (Float) -> Unit,
    onOpenMenu: () -> Unit
) {
    var isDragging by remember { mutableStateOf(false) }
    val currentSizeState = rememberUpdatedState(size)
    val onSizeChangeState = rememberUpdatedState(onSizeChange)
    val density = LocalDensity.current
    val badgeOffsetXPx = with(density) { 64.dp.roundToPx() }

    Box(
        modifier = Modifier
            .width(46.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MiltonUiTokens.SurfaceControl)
            .border(
                1.dp,
                if (isDragging) MiltonUiTokens.AccentPrimary else MiltonUiTokens.BorderDefault,
                RoundedCornerShape(10.dp)
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var lastX = down.position.x
                    var lastY = down.position.y
                    var totalMoved = 0f
                    var accumulatedSize = currentSizeState.value
                    isDragging = true
                    down.consume()

                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            val curX = change.position.x
                            val curY = change.position.y
                            val dx = curX - lastX
                            val dy = -(curY - lastY)
                            lastX = curX
                            lastY = curY
                            val delta = dx + dy
                            totalMoved += kotlin.math.abs(dx) + kotlin.math.abs(dy)

                            val factor = (0.02f + 0.007f * accumulatedSize).coerceIn(0.02f, 7.0f)
                            accumulatedSize = (accumulatedSize + delta * factor).coerceIn(1f, 1000f)
                            onSizeChangeState.value(accumulatedSize)
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })

                    if (totalMoved < 10f) {
                        onOpenMenu()
                    }
                    isDragging = false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            val indicatorRadius = (2.5f + (size / 1000f).coerceIn(0f, 1f) * 9f).dp
            Box(
                modifier = Modifier
                    .size(indicatorRadius * 2f)
                    .clip(CircleShape)
                    .background(MiltonUiTokens.AccentPrimary)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "${size.roundToInt()}",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = MiltonUiTokens.TextPrimary
            )
        }

        if (isDragging) {
            RailScrubberBadge(
                text = String.format(Locale.US, "Size: %.1f px", size),
                offsetXPx = badgeOffsetXPx
            )
        }
    }
}

/**
 * Compact Opacity Scrubber on the Rail with density-independent live readout badge.
 */
@Composable
private fun QuickRailOpacityScrubber(
    opacity: Float,
    onOpacityChange: (Float) -> Unit,
    onOpenMenu: () -> Unit
) {
    var isDragging by remember { mutableStateOf(false) }
    val currentOpacityState = rememberUpdatedState(opacity)
    val onOpacityChangeState = rememberUpdatedState(onOpacityChange)
    val density = LocalDensity.current
    val badgeOffsetXPx = with(density) { 64.dp.roundToPx() }

    Box(
        modifier = Modifier
            .width(46.dp)
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MiltonUiTokens.SurfaceControl)
            .border(
                1.dp,
                if (isDragging) MiltonUiTokens.AccentPrimary else MiltonUiTokens.BorderDefault,
                RoundedCornerShape(10.dp)
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var lastX = down.position.x
                    var lastY = down.position.y
                    var totalMoved = 0f
                    var accumulatedOpacity = currentOpacityState.value
                    isDragging = true
                    down.consume()

                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            val curX = change.position.x
                            val curY = change.position.y
                            val dx = curX - lastX
                            val dy = -(curY - lastY)
                            lastX = curX
                            lastY = curY
                            val delta = dx + dy
                            totalMoved += kotlin.math.abs(dx) + kotlin.math.abs(dy)

                            val factor = 0.0035f
                            accumulatedOpacity = (accumulatedOpacity + delta * factor).coerceIn(0.01f, 1.0f)
                            onOpacityChangeState.value(accumulatedOpacity)
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })

                    if (totalMoved < 10f) {
                        onOpenMenu()
                    }
                    isDragging = false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val pct = (opacity * 100).roundToInt()
        Text(
            text = "$pct%",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (isDragging) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextPrimary
        )

        if (isDragging) {
            RailScrubberBadge(
                text = "Opacity: $pct%",
                offsetXPx = badgeOffsetXPx
            )
        }
    }
}

@Composable
private fun RailScrubberBadge(
    text: String,
    offsetXPx: Int
) {
    Surface(
        modifier = Modifier
            .offset { IntOffset(x = offsetXPx, y = 0) }
            .shadow(12.dp, RoundedCornerShape(MiltonUiTokens.RadiusControl)),
        color = MiltonUiTokens.SurfacePopover,
        shape = RoundedCornerShape(MiltonUiTokens.RadiusControl),
        border = BorderStroke(1.dp, MiltonUiTokens.AccentPrimary)
    ) {
        Text(
            text = text,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = MiltonUiTokens.TextPrimary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
