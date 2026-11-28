package app.goodboy13.milton.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.roundToInt

/**
 * Base state controller for draggable floating windows in Milton.
 * Encapsulates dp-aware initial anchoring, position tracking, collapse/minimize state,
 * drag clamping, and persistence hooks.
 */
open class FloatingWindowState(
    initialX: Float = 144f,
    initialY: Float = 128f,
    initialMinimized: Boolean = false,
    internal val anchorEndMarginDp: Dp? = null,
    internal val anchorTopDp: Dp? = null,
    internal var hasExplicitPosition: Boolean = true
) {
    var offsetX by mutableFloatStateOf(initialX)
        protected set
    var offsetY by mutableFloatStateOf(initialY)
        protected set

    var isMinimized by mutableStateOf(initialMinimized)

    var windowSize by mutableStateOf(IntSize.Zero)
        internal set

    /**
     * Resolves an end-anchored initial position once the window and container dimensions are known.
     */
    internal fun resolveInitialAnchorIfNeeded(
        containerWidth: Int,
        containerHeight: Int,
        endMarginPx: Float?,
        topPx: Float?
    ) {
        if (hasExplicitPosition || containerWidth <= 0 || windowSize.width <= 0) return
        if (endMarginPx != null) {
            offsetX = (containerWidth - windowSize.width - endMarginPx).coerceAtLeast(0f)
        }
        if (topPx != null) {
            offsetY = topPx.coerceAtLeast(0f)
        }
        hasExplicitPosition = true
        clampToBounds(containerWidth, containerHeight)
    }

    /**
     * Updates window coordinates during a drag gesture, strictly clamping to container bounds.
     */
    open fun onDrag(dragAmount: Offset, containerWidth: Int, containerHeight: Int) {
        val w = windowSize.width
        val h = windowSize.height

        val maxX = (containerWidth - w).coerceAtLeast(0).toFloat()
        val maxY = (containerHeight - h).coerceAtLeast(0).toFloat()

        hasExplicitPosition = true
        offsetX = (offsetX + dragAmount.x).coerceIn(0f, maxX)
        offsetY = (offsetY + dragAmount.y).coerceIn(0f, maxY)
    }

    /**
     * Clamps the window inside container bounds if the container or window resized.
     */
    open fun clampToBounds(containerWidth: Int, containerHeight: Int) {
        val w = windowSize.width
        val h = windowSize.height
        if (w > 0 && containerWidth > 0) {
            val maxX = (containerWidth - w).coerceAtLeast(0).toFloat()
            offsetX = offsetX.coerceIn(0f, maxX)
        }
        if (h > 0 && containerHeight > 0) {
            val maxY = (containerHeight - h).coerceAtLeast(0).toFloat()
            offsetY = offsetY.coerceIn(0f, maxY)
        }
    }

    open fun setPosition(x: Float, y: Float) {
        hasExplicitPosition = true
        offsetX = x
        offsetY = y
    }
}

@Composable
fun rememberFloatingWindowState(
    initialX: Float = 144f,
    initialY: Float = 128f,
    initialMinimized: Boolean = false
): FloatingWindowState {
    return remember {
        FloatingWindowState(
            initialX = initialX,
            initialY = initialY,
            initialMinimized = initialMinimized,
            hasExplicitPosition = true
        )
    }
}

@Composable
fun rememberDpFloatingWindowState(
    initialXDp: Dp = 72.dp,
    initialYDp: Dp = 64.dp,
    initialMinimized: Boolean = false,
    anchorEndMarginDp: Dp? = null,
    hasSavedPosition: Boolean = false
): FloatingWindowState {
    val density = LocalDensity.current
    return remember(density) {
        with(density) {
            FloatingWindowState(
                initialX = initialXDp.toPx(),
                initialY = initialYDp.toPx(),
                initialMinimized = initialMinimized,
                anchorEndMarginDp = if (hasSavedPosition) null else anchorEndMarginDp,
                anchorTopDp = if (hasSavedPosition) null else initialYDp,
                hasExplicitPosition = hasSavedPosition || anchorEndMarginDp == null
            )
        }
    }
}

/**
 * Reusable Floating Draggable Window Composable.
 * Supports smooth minimize/collapse, click/drag bring-to-front z-ordering, and container clamping.
 */
@Composable
fun DraggableFloatingWindow(
    title: String,
    onClose: () -> Unit,
    containerWidth: Int,
    containerHeight: Int,
    state: FloatingWindowState = rememberFloatingWindowState(),
    modifier: Modifier = Modifier,
    onBringToFront: () -> Unit = {},
    onDragFinished: () -> Unit = {},
    headerActions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val endMarginPx = remember(state.anchorEndMarginDp, density) {
        state.anchorEndMarginDp?.let { with(density) { it.toPx() } }
    }
    val topMarginPx = remember(state.anchorTopDp, density) {
        state.anchorTopDp?.let { with(density) { it.toPx() } }
    }

    LaunchedEffect(containerWidth, containerHeight, state.windowSize, state.isMinimized) {
        state.resolveInitialAnchorIfNeeded(containerWidth, containerHeight, endMarginPx, topMarginPx)
        state.clampToBounds(containerWidth, containerHeight)
    }

    val shape = RoundedCornerShape(MiltonUiTokens.RadiusWindow)

    Surface(
        modifier = modifier
            .offset { IntOffset(state.offsetX.roundToInt(), state.offsetY.roundToInt()) }
            .onSizeChanged { state.windowSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onBringToFront()
                }
            }
            .shadow(14.dp, shape)
            .clip(shape),
        shape = shape,
        color = MiltonUiTokens.SurfaceWindow,
        border = BorderStroke(1.dp, MiltonUiTokens.BorderDefault)
    ) {
        Column {
            // Draggable Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiltonUiTokens.SurfaceHeader)
                    .pointerInput(containerWidth, containerHeight) {
                        detectDragGestures(
                            onDragStart = { onBringToFront() },
                            onDragEnd = { onDragFinished() },
                            onDragCancel = { onDragFinished() }
                        ) { change, dragAmount ->
                            change.consume()
                            state.onDrag(dragAmount, containerWidth, containerHeight)
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Icon(
                        imageVector = Icons.Default.DragIndicator,
                        contentDescription = null,
                        tint = MiltonUiTokens.TextMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = title,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiltonUiTokens.TextPrimary,
                        maxLines = 1
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    headerActions()
                    IconButton(
                        onClick = {
                            onBringToFront()
                            state.isMinimized = !state.isMinimized
                        },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = if (state.isMinimized) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                            contentDescription = if (state.isMinimized) "Expand" else "Minimize",
                            tint = MiltonUiTokens.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MiltonUiTokens.TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = !state.isMinimized,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column {
                    HorizontalDivider(color = MiltonUiTokens.DividerSubtle, thickness = 1.dp)
                    Box(modifier = Modifier.padding(10.dp)) {
                        content()
                    }
                }
            }
        }
    }
}
