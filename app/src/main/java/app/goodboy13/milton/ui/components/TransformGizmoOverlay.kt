package app.goodboy13.milton.ui.components

import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.core.model.Vec2
import app.goodboy13.milton.core.selection.SelectionState
import app.goodboy13.milton.core.selection.TransformSession
import app.goodboy13.milton.core.viewport.Viewport
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class GizmoCorner {
    TopLeft,
    TopRight,
    BottomRight,
    BottomLeft
}

sealed interface GizmoInteractionState {
    data object Idle : GizmoInteractionState
    data class Translating(
        val initialTouchScreen: Vec2,
        val initialSessionTrans: Vec2
    ) : GizmoInteractionState
    data class Rotating(
        val initialRotation: Float,
        val initialAngleToPivot: Float
    ) : GizmoInteractionState
    data class Scaling(
        val corner: GizmoCorner,
        val initialDistToPivot: Float,
        val initialScale: Vec2
    ) : GizmoInteractionState
}

@Composable
fun TransformGizmoOverlay(
    selectionState: SelectionState,
    viewport: Viewport,
    onUpdateTransform: (
        dx: Float?,
        dy: Float?,
        sx: Float?,
        sy: Float?,
        rot: Float?,
        flipH: Boolean?,
        flipV: Boolean?
    ) -> Unit,
    onCommit: () -> Unit,
    onCancel: () -> Unit,
    onReset: () -> Unit,
    onEnterLiquify: () -> Unit = {},
    isCanvasFlipped: Boolean = false,
    onToggleFlipCanvas: () -> Unit = {},
    isModifierHeld: Boolean = false,
    modifier: Modifier = Modifier
) {
    when (selectionState) {
        is SelectionState.DrawingLasso -> {
            LassoDrawingCanvas(
                points = selectionState.points,
                viewport = viewport,
                isCanvasFlipped = isCanvasFlipped,
                modifier = modifier
            )
        }
        is SelectionState.ActiveTransform -> {
            TransformSessionOverlay(
                session = selectionState.session,
                viewport = viewport,
                onUpdateTransform = onUpdateTransform,
                onCommit = onCommit,
                onCancel = onCancel,
                onReset = onReset,
                onEnterLiquify = onEnterLiquify,
                isCanvasFlipped = isCanvasFlipped,
                onToggleFlipCanvas = onToggleFlipCanvas,
                isModifierHeld = isModifierHeld,
                modifier = modifier
            )
        }
        is SelectionState.ActiveLiquify -> {}
        SelectionState.Idle -> {}
    }
}

@Composable
private fun LassoDrawingCanvas(
    points: List<Vec2>,
    viewport: Viewport,
    isCanvasFlipped: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (points.isEmpty()) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val path = Path()
        val p0 = viewport.worldToScreen(points[0].x, points[0].y)
        path.moveTo(p0.x, p0.y)
        for (i in 1 until points.size) {
            val pt = viewport.worldToScreen(points[i].x, points[i].y)
            path.lineTo(pt.x, pt.y)
        }

        // Draw animated marching-ants style dashed lasso
        drawPath(
            path = path,
            color = Color(0xFF64B5F6),
            style = Stroke(
                width = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
            )
        )
    }
}

private fun isPointInPolygon(p: Vec2, poly: List<Vec2>): Boolean {
    if (poly.size < 3) return false
    var inside = false
    var j = poly.size - 1
    for (i in poly.indices) {
        val pi = poly[i]
        val pj = poly[j]
        if (((pi.y > p.y) != (pj.y > p.y)) &&
            (p.x < (pj.x - pi.x) * (p.y - pi.y) / (pj.y - pi.y) + pi.x)
        ) {
            inside = !inside
        }
        j = i
    }
    return inside
}

@Composable
private fun TransformSessionOverlay(
    session: TransformSession,
    viewport: Viewport,
    onUpdateTransform: (
        dx: Float?,
        dy: Float?,
        sx: Float?,
        sy: Float?,
        rot: Float?,
        flipH: Boolean?,
        flipV: Boolean?
    ) -> Unit,
    onCommit: () -> Unit,
    onCancel: () -> Unit,
    onReset: () -> Unit,
    onEnterLiquify: () -> Unit = {},
    isCanvasFlipped: Boolean = false,
    onToggleFlipCanvas: () -> Unit = {},
    isModifierHeld: Boolean = false,
    modifier: Modifier = Modifier
) {
    val currentSession by rememberUpdatedState(session)
    val currentViewport by rememberUpdatedState(viewport)
    val currentOnUpdateTransform by rememberUpdatedState(onUpdateTransform)
    val currentIsCanvasFlipped by rememberUpdatedState(isCanvasFlipped)
    val currentOnToggleFlipCanvas by rememberUpdatedState(onToggleFlipCanvas)

    var interactionState by remember { mutableStateOf<GizmoInteractionState>(GizmoInteractionState.Idle) }

    fun computeCorners(sess: TransformSession): List<Vec2> {
        val src = sess.srcBounds
        val effSx = if (sess.flipH) -sess.scaleX else sess.scaleX
        val effSy = if (sess.flipV) -sess.scaleY else sess.scaleY
        val cosT = cos(sess.rotationRad)
        val sinT = sin(sess.rotationRad)
        val corners = listOf(
            Vec2(src.left, src.top),
            Vec2(src.right, src.top),
            Vec2(src.right, src.bottom),
            Vec2(src.left, src.bottom)
        )
        return corners.map { c ->
            val cx = (c.x - sess.pivotX) * effSx
            val cy = (c.y - sess.pivotY) * effSy
            val rx = cx * cosT - cy * sinT + sess.pivotX + sess.translationX
            val ry = cx * sinT + cy * cosT + sess.pivotY + sess.translationY
            Vec2(rx, ry)
        }
    }

    val worldCorners = computeCorners(session)
    val screenCorners = worldCorners.map { viewport.worldToScreen(it.x, it.y) }
    val p0 = screenCorners[0]
    val p1 = screenCorners[1]
    val p2 = screenCorners[2]
    val p3 = screenCorners[3]

    // Pivot in screen space
    val pivotWorld = Vec2(session.pivotX + session.translationX, session.pivotY + session.translationY)
    val pivotScreen = viewport.worldToScreen(pivotWorld.x, pivotWorld.y)

    // Top center for rotation stem (points radially outwards from box center)
    val topCenter = Vec2((p0.x + p1.x) * 0.5f, (p0.y + p1.y) * 0.5f)
    val boxCenter = Vec2((p0.x + p1.x + p2.x + p3.x) * 0.25f, (p0.y + p1.y + p2.y + p3.y) * 0.25f)
    val outX = topCenter.x - boxCenter.x
    val outY = topCenter.y - boxCenter.y
    val outLen = hypot(outX, outY).coerceAtLeast(0.001f)
    val rotHandleScreen = Vec2(topCenter.x + (outX / outLen) * 36f, topCenter.y + (outY / outLen) * 36f)

    val gestureModifier = if (isModifierHeld) {
        Modifier.fillMaxSize()
    } else {
        Modifier
            .fillMaxSize()
            .pointerInput(isCanvasFlipped) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val touch = Vec2(offset.x, offset.y)
                        val sess = currentSession
                        val vp = currentViewport

                        val curCorners = computeCorners(sess).map { vp.worldToScreen(it.x, it.y) }
                        val cp0 = curCorners[0]
                        val cp1 = curCorners[1]
                        val cp2 = curCorners[2]
                        val cp3 = curCorners[3]

                        val curPivotWorld = Vec2(sess.pivotX + sess.translationX, sess.pivotY + sess.translationY)
                        val curPivotScreen = vp.worldToScreen(curPivotWorld.x, curPivotWorld.y)

                        val curTopCenter = Vec2((cp0.x + cp1.x) * 0.5f, (cp0.y + cp1.y) * 0.5f)
                        val curBoxCenter = Vec2((cp0.x + cp1.x + cp2.x + cp3.x) * 0.25f, (cp0.y + cp1.y + cp2.y + cp3.y) * 0.25f)
                        val cOutX = curTopCenter.x - curBoxCenter.x
                        val cOutY = curTopCenter.y - curBoxCenter.y
                        val cOutLen = hypot(cOutX, cOutY).coerceAtLeast(0.001f)
                        val curRotHandle = Vec2(curTopCenter.x + (cOutX / cOutLen) * 36f, curTopCenter.y + (cOutY / cOutLen) * 36f)

                        val handleHitRadius = 36f
                        val initialScale = Vec2(sess.scaleX, sess.scaleY)
                        if (hypot(touch.x - curRotHandle.x, touch.y - curRotHandle.y) <= handleHitRadius) {
                            val initialAngleToPivot = atan2(touch.y - curPivotScreen.y, touch.x - curPivotScreen.x)
                            interactionState = GizmoInteractionState.Rotating(
                                initialRotation = sess.rotationRad,
                                initialAngleToPivot = initialAngleToPivot
                            )
                        } else if (hypot(touch.x - cp0.x, touch.y - cp0.y) <= handleHitRadius) {
                            val initialDistToPivot = hypot(touch.x - curPivotScreen.x, touch.y - curPivotScreen.y).coerceAtLeast(10f)
                            interactionState = GizmoInteractionState.Scaling(
                                corner = GizmoCorner.TopLeft,
                                initialDistToPivot = initialDistToPivot,
                                initialScale = initialScale
                            )
                        } else if (hypot(touch.x - cp1.x, touch.y - cp1.y) <= handleHitRadius) {
                            val initialDistToPivot = hypot(touch.x - curPivotScreen.x, touch.y - curPivotScreen.y).coerceAtLeast(10f)
                            interactionState = GizmoInteractionState.Scaling(
                                corner = GizmoCorner.TopRight,
                                initialDistToPivot = initialDistToPivot,
                                initialScale = initialScale
                            )
                        } else if (hypot(touch.x - cp2.x, touch.y - cp2.y) <= handleHitRadius) {
                            val initialDistToPivot = hypot(touch.x - curPivotScreen.x, touch.y - curPivotScreen.y).coerceAtLeast(10f)
                            interactionState = GizmoInteractionState.Scaling(
                                corner = GizmoCorner.BottomRight,
                                initialDistToPivot = initialDistToPivot,
                                initialScale = initialScale
                            )
                        } else if (hypot(touch.x - cp3.x, touch.y - cp3.y) <= handleHitRadius) {
                            val initialDistToPivot = hypot(touch.x - curPivotScreen.x, touch.y - curPivotScreen.y).coerceAtLeast(10f)
                            interactionState = GizmoInteractionState.Scaling(
                                corner = GizmoCorner.BottomLeft,
                                initialDistToPivot = initialDistToPivot,
                                initialScale = initialScale
                            )
                        } else if (isPointInPolygon(touch, curCorners)) {
                            interactionState = GizmoInteractionState.Translating(
                                initialTouchScreen = touch,
                                initialSessionTrans = Vec2(sess.translationX, sess.translationY)
                            )
                        } else {
                            interactionState = GizmoInteractionState.Idle
                        }
                    },
                    onDrag = { change, _ ->
                        when (val state = interactionState) {
                            is GizmoInteractionState.Idle -> {}
                            is GizmoInteractionState.Translating -> {
                                change.consume()
                                val currentTouch = Vec2(change.position.x, change.position.y)
                                val vp = currentViewport
                                val startWorld = vp.screenToWorld(state.initialTouchScreen.x, state.initialTouchScreen.y)
                                val curWorld = vp.screenToWorld(currentTouch.x, currentTouch.y)
                                val dwx = curWorld.x - startWorld.x
                                val dwy = curWorld.y - startWorld.y
                                currentOnUpdateTransform(
                                    state.initialSessionTrans.x + dwx,
                                    state.initialSessionTrans.y + dwy,
                                    null, null, null, null, null
                                )
                            }
                            is GizmoInteractionState.Rotating -> {
                                change.consume()
                                val currentTouch = Vec2(change.position.x, change.position.y)
                                val vp = currentViewport
                                val sess = currentSession
                                val pWorld = Vec2(sess.pivotX + sess.translationX, sess.pivotY + sess.translationY)
                                val pScreen = vp.worldToScreen(pWorld.x, pWorld.y)
                                val currentAngle = atan2(currentTouch.y - pScreen.y, currentTouch.x - pScreen.x)
                                val deltaAngle = currentAngle - state.initialAngleToPivot
                                val effDelta = if (vp.isFlippedHorizontally) -deltaAngle else deltaAngle
                                currentOnUpdateTransform(
                                    null, null, null, null,
                                    state.initialRotation + effDelta,
                                    null, null
                                )
                            }
                            is GizmoInteractionState.Scaling -> {
                                change.consume()
                                val currentTouch = Vec2(change.position.x, change.position.y)
                                val vp = currentViewport
                                val sess = currentSession
                                val pWorld = Vec2(sess.pivotX + sess.translationX, sess.pivotY + sess.translationY)
                                val pScreen = vp.worldToScreen(pWorld.x, pWorld.y)
                                val currentDist = hypot(currentTouch.x - pScreen.x, currentTouch.y - pScreen.y)
                                val ratio = (currentDist / state.initialDistToPivot).coerceIn(0.05f, 20f)
                                currentOnUpdateTransform(
                                    null, null,
                                    (state.initialScale.x * ratio).coerceIn(0.05f, 20f),
                                    (state.initialScale.y * ratio).coerceIn(0.05f, 20f),
                                    null, null, null
                                )
                            }
                        }
                    },
                    onDragEnd = { interactionState = GizmoInteractionState.Idle },
                    onDragCancel = { interactionState = GizmoInteractionState.Idle }
                )
            }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Gesture detector & Gizmo Rendering Canvas
        Box(modifier = gestureModifier) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Gizmo Bounding Box Outline
                val boxPath = Path().apply {
                    moveTo(p0.x, p0.y)
                    lineTo(p1.x, p1.y)
                    lineTo(p2.x, p2.y)
                    lineTo(p3.x, p3.y)
                    close()
                }

                drawPath(
                    path = boxPath,
                    color = Color(0xFF64B5F6),
                    style = Stroke(width = 1.5.dp.toPx())
                )

                // Rotation Stem
                drawLine(
                    color = Color(0xFF81D4FA),
                    start = Offset(topCenter.x, topCenter.y),
                    end = Offset(rotHandleScreen.x, rotHandleScreen.y),
                    strokeWidth = 1.5.dp.toPx()
                )

                // Rotation Handle
                drawCircle(
                    color = Color(0xFF81D4FA),
                    radius = 8.dp.toPx(),
                    center = Offset(rotHandleScreen.x, rotHandleScreen.y)
                )
                drawCircle(
                    color = Color.White,
                    radius = 3.dp.toPx(),
                    center = Offset(rotHandleScreen.x, rotHandleScreen.y)
                )

                // 4 Corner Scale Handles
                val handleRadius = 6.dp.toPx()
                val handleBorderWidth = 1.5.dp.toPx()
                for (corner in listOf(p0, p1, p2, p3)) {
                    drawCircle(
                        color = Color.White,
                        radius = handleRadius,
                        center = Offset(corner.x, corner.y)
                    )
                    drawCircle(
                        color = Color(0xFF1976D2),
                        radius = handleRadius,
                        center = Offset(corner.x, corner.y),
                        style = Stroke(width = handleBorderWidth)
                    )
                }
            }
        }

        // 3. Transform Action Toolbar Pill (Floating dock sitting cleanly on top)
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
                .shadow(14.dp, RoundedCornerShape(18.dp))
                .border(1.dp, MiltonUiTokens.BorderDefault, RoundedCornerShape(18.dp)),
            shape = RoundedCornerShape(18.dp),
            color = MiltonUiTokens.SurfaceDock,
            tonalElevation = 8.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Selection Flip Horizontal
                IconButton(
                    onClick = { onUpdateTransform(null, null, null, null, null, !session.flipH, null) },
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (session.flipH) MiltonUiTokens.AccentPrimary.copy(alpha = 0.22f) else Color.Transparent)
                ) {
                    FlipSelectionIcon(
                        tint = if (session.flipH) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Selection Flip Vertical
                IconButton(
                    onClick = { onUpdateTransform(null, null, null, null, null, null, !session.flipV) },
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (session.flipV) MiltonUiTokens.AccentPrimary.copy(alpha = 0.22f) else Color.Transparent)
                ) {
                    FlipSelectionIcon(
                        tint = if (session.flipV) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextPrimary,
                        modifier = Modifier
                            .size(16.dp)
                            .rotate(90f)
                    )
                }

                // Enter Liquify Mode (only for lasso selections, not image placement)
                if (!session.isImagePlacement) {
                    IconButton(
                        onClick = onEnterLiquify,
                        modifier = Modifier.size(30.dp)
                    ) {
                        LiquifyIcon(
                            tint = MiltonUiTokens.AccentPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Reset Selection Transform
                IconButton(
                    onClick = onReset,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reset Transform",
                        tint = MiltonUiTokens.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Divider separating selection ops from canvas view & confirm actions
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(MiltonUiTokens.DividerSubtle)
                )

                // Flip Canvas Horizontally
                IconButton(
                    onClick = currentOnToggleFlipCanvas,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (currentIsCanvasFlipped) MiltonUiTokens.AccentPrimary.copy(alpha = 0.22f) else Color.Transparent)
                ) {
                    FlipCanvasIcon(
                        tint = if (currentIsCanvasFlipped) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Cancel (✕)
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MiltonUiTokens.AccentDestructiveContainer)
                        .border(1.dp, MiltonUiTokens.AccentDestructive.copy(alpha = 0.6f), CircleShape)
                        .clickable { onCancel() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cancel Transform",
                        tint = MiltonUiTokens.AccentDestructive,
                        modifier = Modifier.size(15.dp)
                    )
                }

                // Commit (✓)
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MiltonUiTokens.AccentSuccessContainer)
                        .border(1.dp, MiltonUiTokens.AccentSuccess, CircleShape)
                        .clickable { onCommit() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Commit Transform",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
