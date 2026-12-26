package app.goodboy13.milton.ui.timelapse

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.core.timelapse.CaptureRectPx
import app.goodboy13.milton.core.timelapse.TimelapseState
import app.goodboy13.milton.core.timelapse.activeCaptureRect
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.roundToInt

private enum class HandleCorner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

/**
 * Screen-space capture rectangle overlay.
 * - While locked (Recording/Paused/Stopped/Exporting): strictly touch-transparent hairline border.
 * - While adjusting (IdleEmpty + isAdjustingArea): draggable frame with corner resize handles.
 */
@Composable
fun TimelapseOverlay(
    state: TimelapseState,
    showBorderWhenLocked: Boolean,
    surfaceWidthPx: Int,
    surfaceHeightPx: Int,
    onUpdateRect: (CaptureRectPx) -> Unit,
    onDoneAdjusting: () -> Unit,
    onUpdateMovePosition: (left: Int, top: Int) -> Unit = { _, _ -> },
    onConfirmMove: () -> Unit = {},
    onCancelMove: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val rect = state.activeCaptureRect ?: return
    val isAdjusting = state is TimelapseState.IdleEmpty && state.isAdjustingArea
    val isMoving = state is TimelapseState.MovingArea
    val isInteractive = isAdjusting || isMoving
    val shouldDrawLockedBorder = !isInteractive && showBorderWhenLocked && state !is TimelapseState.Off && state !is TimelapseState.IdleEmpty
    if (!isInteractive && !shouldDrawLockedBorder) return

    val density = LocalDensity.current
    val sw = surfaceWidthPx.coerceAtLeast(CaptureRectPx.MIN_CAPTURE_SIZE_PX)
    val sh = surfaceHeightPx.coerceAtLeast(CaptureRectPx.MIN_CAPTURE_SIZE_PX)

    val borderAccent = when (state) {
        is TimelapseState.Recording -> MiltonUiTokens.AccentDestructive
        is TimelapseState.Paused -> MiltonUiTokens.AccentCaution
        is TimelapseState.IdleEmpty, is TimelapseState.MovingArea -> MiltonUiTokens.AccentPrimary
        else -> MiltonUiTokens.OverlayLightStroke
    }

    val currentRect by rememberUpdatedState(rect)
    val latestOnUpdate by rememberUpdatedState(onUpdateRect)
    val latestOnMove by rememberUpdatedState(onUpdateMovePosition)

    Box(modifier = modifier.fillMaxSize()) {
        // Non-interactive dual-tone hairline outline visible in locked, adjusting, and moving states.
        val darkCasing = MiltonUiTokens.OverlayDarkCasing
        val lightStroke = if (isInteractive) MiltonUiTokens.AccentPrimary else borderAccent
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topLeft = Offset(rect.left.toFloat(), rect.top.toFloat())
            val size = Size(rect.width.toFloat(), rect.height.toFloat())
            val dash = if (isInteractive) null else PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
            if (isInteractive) {
                // Dim outside region subtly so framing reads immediately.
                val scrimColor = Color(0x520C0B0A)
                val l = rect.left.toFloat()
                val t = rect.top.toFloat()
                val r = rect.right.toFloat()
                val b = rect.bottom.toFloat()
                drawRect(scrimColor, Offset.Zero, Size(this.size.width, t))
                drawRect(scrimColor, Offset(0f, b), Size(this.size.width, (this.size.height - b).coerceAtLeast(0f)))
                drawRect(scrimColor, Offset(0f, t), Size(l, (b - t).coerceAtLeast(0f)))
                drawRect(scrimColor, Offset(r, t), Size((this.size.width - r).coerceAtLeast(0f), (b - t).coerceAtLeast(0f)))
            }
            drawRect(
                color = darkCasing.copy(alpha = if (isInteractive) 0.8f else 0.45f),
                topLeft = topLeft,
                size = size,
                style = Stroke(width = if (isInteractive) 3f else 2.2f, pathEffect = dash)
            )
            drawRect(
                color = lightStroke.copy(alpha = if (isInteractive) 0.95f else 0.72f),
                topLeft = topLeft,
                size = size,
                style = Stroke(width = if (isInteractive) 1.5f else 1.2f, pathEffect = dash)
            )
        }

        if (isInteractive) {
            // Track fractional drag accumulation so small movements never quantize away.
            var dragLeft by remember { mutableStateOf(0f) }
            var dragTop by remember { mutableStateOf(0f) }
            var dragW by remember { mutableStateOf(0f) }
            var dragH by remember { mutableStateOf(0f) }

            // Interior drag surface (moves box without resizing)
            Box(
                modifier = Modifier
                    .offset { IntOffset(rect.left, rect.top) }
                    .size(
                        width = with(density) { rect.width.toDp() },
                        height = with(density) { rect.height.toDp() }
                    )
                    .pointerInput(isMoving, sw, sh) {
                        detectDragGestures(
                            onDragStart = {
                                dragLeft = currentRect.left.toFloat()
                                dragTop = currentRect.top.toFloat()
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragLeft += dragAmount.x
                                dragTop += dragAmount.y
                                val next = CaptureRectPx(
                                    left = dragLeft.roundToInt(),
                                    top = dragTop.roundToInt(),
                                    width = currentRect.width,
                                    height = currentRect.height
                                ).clampedTo(sw, sh)
                                if (isMoving) {
                                    latestOnMove(next.left, next.top)
                                } else {
                                    latestOnUpdate(next)
                                }
                            }
                        )
                    }
            ) {
                // Compact dimension readout + action button(s) pinned inside top-center of frame.
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
                        .background(MiltonUiTokens.SurfaceDock)
                        .border(1.dp, MiltonUiTokens.BorderDefault, RoundedCornerShape(MiltonUiTokens.RadiusControl))
                        .padding(start = 10.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isMoving) "${rect.width} × ${rect.height} · Move" else "${rect.width} × ${rect.height} px",
                        color = MiltonUiTokens.TextPrimary,
                        fontSize = MiltonUiTokens.TypeCaption,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
                    )
                    if (isMoving) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                                .background(MiltonUiTokens.SurfaceControl)
                                .border(1.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusChip))
                                .clickable(onClick = onCancelMove)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Cancel move",
                                tint = MiltonUiTokens.AccentDestructive,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                                .background(MiltonUiTokens.SelectionFill)
                                .clickable(onClick = onConfirmMove)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = "Confirm move",
                                tint = MiltonUiTokens.OnSelectionFill,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                                .background(MiltonUiTokens.SelectionFill)
                                .clickable(onClick = onDoneAdjusting)
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Done",
                                color = MiltonUiTokens.OnSelectionFill,
                                fontSize = MiltonUiTokens.TypeCaption,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Corner resize handles only when adjusting before Start (size is locked while MovingArea).
            if (isAdjusting) {
            val handleHitPx = with(density) { 44.dp.roundToPx() }
            val halfHit = handleHitPx / 2
            val minSize = CaptureRectPx.MIN_CAPTURE_SIZE_PX

            fun handlePosition(corner: HandleCorner): IntOffset = when (corner) {
                HandleCorner.TOP_LEFT -> IntOffset(rect.left - halfHit, rect.top - halfHit)
                HandleCorner.TOP_RIGHT -> IntOffset(rect.right - halfHit, rect.top - halfHit)
                HandleCorner.BOTTOM_LEFT -> IntOffset(rect.left - halfHit, rect.bottom - halfHit)
                HandleCorner.BOTTOM_RIGHT -> IntOffset(rect.right - halfHit, rect.bottom - halfHit)
            }

            HandleCorner.entries.forEach { corner ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset { handlePosition(corner) }
                        .size(44.dp)
                        .pointerInput(corner, sw, sh) {
                            detectDragGestures(
                                onDragStart = {
                                    dragLeft = currentRect.left.toFloat()
                                    dragTop = currentRect.top.toFloat()
                                    dragW = currentRect.width.toFloat()
                                    dragH = currentRect.height.toFloat()
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dx = dragAmount.x
                                    val dy = dragAmount.y
                                    var l = dragLeft
                                    var t = dragTop
                                    var r = dragLeft + dragW
                                    var b = dragTop + dragH
                                    when (corner) {
                                        HandleCorner.TOP_LEFT -> { l += dx; t += dy }
                                        HandleCorner.TOP_RIGHT -> { r += dx; t += dy }
                                        HandleCorner.BOTTOM_LEFT -> { l += dx; b += dy }
                                        HandleCorner.BOTTOM_RIGHT -> { r += dx; b += dy }
                                    }
                                    l = l.coerceIn(0f, sw.toFloat() - minSize)
                                    t = t.coerceIn(0f, sh.toFloat() - minSize)
                                    r = r.coerceIn(minSize.toFloat(), sw.toFloat())
                                    b = b.coerceIn(minSize.toFloat(), sh.toFloat())
                                    if (r - l < minSize) {
                                        if (corner == HandleCorner.TOP_LEFT || corner == HandleCorner.BOTTOM_LEFT) l = r - minSize else r = l + minSize
                                    }
                                    if (b - t < minSize) {
                                        if (corner == HandleCorner.TOP_LEFT || corner == HandleCorner.TOP_RIGHT) t = b - minSize else b = t + minSize
                                    }
                                    dragLeft = l; dragTop = t; dragW = r - l; dragH = b - t
                                    // Snap width/height to even pixels for clean codec compatibility.
                                    val wPx = ((dragW.roundToInt()) and 1.inv()).coerceIn(minSize, sw)
                                    val hPx = ((dragH.roundToInt()) and 1.inv()).coerceIn(minSize, sh)
                                    latestOnUpdate(CaptureRectPx(dragLeft.roundToInt(), dragTop.roundToInt(), wPx, hPx).clampedTo(sw, sh))
                                }
                            )
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                            .background(MiltonUiTokens.OverlayHandleFill)
                            .border(1.5.dp, MiltonUiTokens.AccentPrimary, RoundedCornerShape(MiltonUiTokens.RadiusChip))
                    )
                }
            }
            }
        }
    }
}
