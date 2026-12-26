package app.goodboy13.milton.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.core.model.Vec2
import app.goodboy13.milton.core.selection.SelectionState
import app.goodboy13.milton.core.selection.TransformSession
import app.goodboy13.milton.core.viewport.Viewport
import app.goodboy13.milton.ui.theme.FloatingSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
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
    viewportRevision: Long = 0L,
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
                viewportRevision = viewportRevision,
                modifier = modifier
            )
        }
        is SelectionState.ActiveTransform -> {
            TransformSessionOverlay(
                session = selectionState.session,
                viewport = viewport,
                viewportRevision = viewportRevision,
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
    viewportRevision: Long = 0L,
    modifier: Modifier = Modifier
) {
    if (points.isEmpty()) return

    val infiniteTransition = rememberInfiniteTransition(label = "lasso_ants")
    val dashPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 40f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dash_phase"
    )
    val path = remember { Path() }

    Canvas(modifier = modifier.fillMaxSize()) {
        @Suppress("UNUSED_VARIABLE")
        val rev = viewportRevision
        path.reset()
        val p0 = viewport.worldToScreen(points[0].x, points[0].y)
        path.moveTo(p0.x, p0.y)
        for (i in 1 until points.size) {
            val pt = viewport.worldToScreen(points[i].x, points[i].y)
            path.lineTo(pt.x, pt.y)
        }

        val dashArray = floatArrayOf(6.dp.toPx(), 4.dp.toPx())
        val phasePx = dashPhase * (density / 2f).coerceAtLeast(1f)
        // Dark casing underneath + bright primary marching-ants dash for universal contrast
        drawPath(
            path = path,
            color = MiltonUiTokens.OverlayDarkCasing,
            style = Stroke(width = 3.2.dp.toPx())
        )
        drawPath(
            path = path,
            color = MiltonUiTokens.OverlayLightStroke,
            style = Stroke(
                width = 1.8.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(dashArray, phasePx)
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
    viewportRevision: Long = 0L,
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
    val density = LocalDensity.current
    val currentSession by rememberUpdatedState(session)
    val currentViewport by rememberUpdatedState(viewport)
    val currentOnUpdateTransform by rememberUpdatedState(onUpdateTransform)

    var interactionState by remember { mutableStateOf<GizmoInteractionState>(GizmoInteractionState.Idle) }

    val handleHitRadiusPx = with(density) { 24.dp.toPx() }
    val stemLengthPx = with(density) { 32.dp.toPx() }
    val minPivotDistPx = with(density) { 10.dp.toPx() }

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

    // Recompute screen coordinates whenever session OR viewportRevision changes
    @Suppress("UNUSED_VARIABLE")
    val rev = viewportRevision
    val worldCorners = computeCorners(session)
    val screenCorners = worldCorners.map { viewport.worldToScreen(it.x, it.y) }
    val p0 = screenCorners[0]
    val p1 = screenCorners[1]
    val p2 = screenCorners[2]
    val p3 = screenCorners[3]

    val pivotWorld = Vec2(session.pivotX + session.translationX, session.pivotY + session.translationY)
    val pivotScreen = viewport.worldToScreen(pivotWorld.x, pivotWorld.y)

    val topCenter = Vec2((p0.x + p1.x) * 0.5f, (p0.y + p1.y) * 0.5f)
    val boxCenter = Vec2((p0.x + p1.x + p2.x + p3.x) * 0.25f, (p0.y + p1.y + p2.y + p3.y) * 0.25f)
    val outX = topCenter.x - boxCenter.x
    val outY = topCenter.y - boxCenter.y
    val outLen = hypot(outX, outY).coerceAtLeast(0.001f)
    val rotHandleScreen = Vec2(topCenter.x + (outX / outLen) * stemLengthPx, topCenter.y + (outY / outLen) * stemLengthPx)

    val gestureModifier = if (isModifierHeld) {
        Modifier.fillMaxSize()
    } else {
        Modifier
            .fillMaxSize()
            .pointerInput(isCanvasFlipped) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val touch = Vec2(down.position.x, down.position.y)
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
                    val curRotHandle = Vec2(curTopCenter.x + (cOutX / cOutLen) * stemLengthPx, curTopCenter.y + (cOutY / cOutLen) * stemLengthPx)

                    val initialScale = Vec2(sess.scaleX, sess.scaleY)
                    val startedState: GizmoInteractionState = when {
                        hypot(touch.x - curRotHandle.x, touch.y - curRotHandle.y) <= handleHitRadiusPx -> {
                            GizmoInteractionState.Rotating(
                                initialRotation = sess.rotationRad,
                                initialAngleToPivot = atan2(touch.y - curPivotScreen.y, touch.x - curPivotScreen.x)
                            )
                        }
                        hypot(touch.x - cp0.x, touch.y - cp0.y) <= handleHitRadiusPx -> {
                            GizmoInteractionState.Scaling(
                                corner = GizmoCorner.TopLeft,
                                initialDistToPivot = hypot(touch.x - curPivotScreen.x, touch.y - curPivotScreen.y).coerceAtLeast(minPivotDistPx),
                                initialScale = initialScale
                            )
                        }
                        hypot(touch.x - cp1.x, touch.y - cp1.y) <= handleHitRadiusPx -> {
                            GizmoInteractionState.Scaling(
                                corner = GizmoCorner.TopRight,
                                initialDistToPivot = hypot(touch.x - curPivotScreen.x, touch.y - curPivotScreen.y).coerceAtLeast(minPivotDistPx),
                                initialScale = initialScale
                            )
                        }
                        hypot(touch.x - cp2.x, touch.y - cp2.y) <= handleHitRadiusPx -> {
                            GizmoInteractionState.Scaling(
                                corner = GizmoCorner.BottomRight,
                                initialDistToPivot = hypot(touch.x - curPivotScreen.x, touch.y - curPivotScreen.y).coerceAtLeast(minPivotDistPx),
                                initialScale = initialScale
                            )
                        }
                        hypot(touch.x - cp3.x, touch.y - cp3.y) <= handleHitRadiusPx -> {
                            GizmoInteractionState.Scaling(
                                corner = GizmoCorner.BottomLeft,
                                initialDistToPivot = hypot(touch.x - curPivotScreen.x, touch.y - curPivotScreen.y).coerceAtLeast(minPivotDistPx),
                                initialScale = initialScale
                            )
                        }
                        isPointInPolygon(touch, curCorners) -> {
                            GizmoInteractionState.Translating(
                                initialTouchScreen = touch,
                                initialSessionTrans = Vec2(sess.translationX, sess.translationY)
                            )
                        }
                        else -> GizmoInteractionState.Idle
                    }

                    if (startedState is GizmoInteractionState.Idle) {
                        // Do NOT hijack touches outside the gizmo so canvas navigation/gestures stay unobstructed
                        return@awaitEachGesture
                    }

                    interactionState = startedState
                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed) break
                        change.consume()

                        val currentTouch = Vec2(change.position.x, change.position.y)
                        when (val st = interactionState) {
                            is GizmoInteractionState.Idle -> {}
                            is GizmoInteractionState.Translating -> {
                                val startWorld = currentViewport.screenToWorld(st.initialTouchScreen.x, st.initialTouchScreen.y)
                                val curWorld = currentViewport.screenToWorld(currentTouch.x, currentTouch.y)
                                currentOnUpdateTransform(
                                    st.initialSessionTrans.x + (curWorld.x - startWorld.x),
                                    st.initialSessionTrans.y + (curWorld.y - startWorld.y),
                                    null, null, null, null, null
                                )
                            }
                            is GizmoInteractionState.Rotating -> {
                                val activeSess = currentSession
                                val pWorld = Vec2(activeSess.pivotX + activeSess.translationX, activeSess.pivotY + activeSess.translationY)
                                val pScreen = currentViewport.worldToScreen(pWorld.x, pWorld.y)
                                val currentAngle = atan2(currentTouch.y - pScreen.y, currentTouch.x - pScreen.x)
                                val deltaAngle = currentAngle - st.initialAngleToPivot
                                val effDelta = if (currentViewport.isFlippedHorizontally) -deltaAngle else deltaAngle
                                currentOnUpdateTransform(null, null, null, null, st.initialRotation + effDelta, null, null)
                            }
                            is GizmoInteractionState.Scaling -> {
                                val activeSess = currentSession
                                val pWorld = Vec2(activeSess.pivotX + activeSess.translationX, activeSess.pivotY + activeSess.translationY)
                                val pScreen = currentViewport.worldToScreen(pWorld.x, pWorld.y)
                                val currentDist = hypot(currentTouch.x - pScreen.x, currentTouch.y - pScreen.y)
                                val ratio = (currentDist / st.initialDistToPivot).coerceIn(0.05f, 20f)
                                currentOnUpdateTransform(
                                    null, null,
                                    (st.initialScale.x * ratio).coerceIn(0.05f, 20f),
                                    (st.initialScale.y * ratio).coerceIn(0.05f, 20f),
                                    null, null, null
                                )
                            }
                        }
                    }
                    interactionState = GizmoInteractionState.Idle
                }
            }
    }

    val boxPath = remember { Path() }

    Box(modifier = modifier.fillMaxSize()) {
        Box(modifier = gestureModifier) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                boxPath.reset()
                boxPath.moveTo(p0.x, p0.y)
                boxPath.lineTo(p1.x, p1.y)
                boxPath.lineTo(p2.x, p2.y)
                boxPath.lineTo(p3.x, p3.y)
                boxPath.close()

                // Dual-tone bounding box casing
                drawPath(path = boxPath, color = MiltonUiTokens.OverlayDarkCasing, style = Stroke(width = 2.8.dp.toPx()))
                drawPath(path = boxPath, color = MiltonUiTokens.OverlayLightStroke, style = Stroke(width = 1.4.dp.toPx()))

                // Rotation stem with dark casing
                drawLine(
                    color = MiltonUiTokens.OverlayDarkCasing,
                    start = Offset(topCenter.x, topCenter.y),
                    end = Offset(rotHandleScreen.x, rotHandleScreen.y),
                    strokeWidth = 2.8.dp.toPx()
                )
                drawLine(
                    color = MiltonUiTokens.OverlayLightStroke,
                    start = Offset(topCenter.x, topCenter.y),
                    end = Offset(rotHandleScreen.x, rotHandleScreen.y),
                    strokeWidth = 1.4.dp.toPx()
                )

                // Pivot crosshair indicator
                val pivArm = 5.dp.toPx()
                drawCircle(
                    color = MiltonUiTokens.OverlayDarkCasing,
                    radius = 4.dp.toPx(),
                    center = Offset(pivotScreen.x, pivotScreen.y),
                    style = Stroke(width = 2.dp.toPx())
                )
                drawLine(
                    color = MiltonUiTokens.OverlayLightStroke,
                    start = Offset(pivotScreen.x - pivArm, pivotScreen.y),
                    end = Offset(pivotScreen.x + pivArm, pivotScreen.y),
                    strokeWidth = 1.2.dp.toPx()
                )
                drawLine(
                    color = MiltonUiTokens.OverlayLightStroke,
                    start = Offset(pivotScreen.x, pivotScreen.y - pivArm),
                    end = Offset(pivotScreen.x, pivotScreen.y + pivArm),
                    strokeWidth = 1.2.dp.toPx()
                )

                // Rotation handle
                val isRotating = interactionState is GizmoInteractionState.Rotating
                val rotRadius = if (isRotating) 9.5.dp.toPx() else 8.dp.toPx()
                drawCircle(
                    color = MiltonUiTokens.OverlayDarkCasing,
                    radius = rotRadius + 1.2.dp.toPx(),
                    center = Offset(rotHandleScreen.x, rotHandleScreen.y)
                )
                drawCircle(
                    color = if (isRotating) MiltonUiTokens.OverlayHandleStroke else MiltonUiTokens.OverlayHandleFill,
                    radius = rotRadius,
                    center = Offset(rotHandleScreen.x, rotHandleScreen.y)
                )
                drawCircle(
                    color = if (isRotating) MiltonUiTokens.OverlayHandleFill else MiltonUiTokens.OverlayHandleStroke,
                    radius = 3.dp.toPx(),
                    center = Offset(rotHandleScreen.x, rotHandleScreen.y)
                )

                // 4 Corner scale handles
                val isScaling = interactionState is GizmoInteractionState.Scaling
                val handleRadius = if (isScaling) 7.5.dp.toPx() else 6.5.dp.toPx()
                for (corner in listOf(p0, p1, p2, p3)) {
                    drawCircle(
                        color = MiltonUiTokens.OverlayDarkCasing,
                        radius = handleRadius + 1.4.dp.toPx(),
                        center = Offset(corner.x, corner.y)
                    )
                    drawCircle(
                        color = MiltonUiTokens.OverlayHandleFill,
                        radius = handleRadius,
                        center = Offset(corner.x, corner.y)
                    )
                    drawCircle(
                        color = MiltonUiTokens.OverlayHandleStroke,
                        radius = handleRadius,
                        center = Offset(corner.x, corner.y),
                        style = Stroke(width = 1.8.dp.toPx())
                    )
                }
            }
        }

        // Live Transform Readout Chip while actively manipulating
        if (interactionState !is GizmoInteractionState.Idle) {
            val deg = ((Math.toDegrees(session.rotationRad.toDouble()).toFloat() % 360f) + 360f) % 360f
            val scalePct = (session.scaleX * 100f).roundToInt()
            FloatingSurface(
                radius = MiltonUiTokens.RadiusControl,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(top = 72.dp)
            ) {
                Text(
                    text = "${scalePct}% · ${deg.roundToInt()}°",
                    fontSize = MiltonUiTokens.TypeLabel,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                    color = MiltonUiTokens.TextPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        EditToolbar(tool = "Transform", onCancel = onCancel, onCommit = onCommit) {
            Text(
                text = if (session.isImagePlacement) "Place image" else "Transform (${session.targetLayerIds.size})",
                fontSize = MiltonUiTokens.TypeSection, fontWeight = FontWeight.SemiBold,
                color = MiltonUiTokens.TextPrimary, modifier = Modifier.padding(horizontal = 10.dp)
            )
            EditDivider()
            EditButton("Flip selection horizontally", session.flipH, onClick = {
                onUpdateTransform(null, null, null, null, null, !session.flipH, null)
            }) { FlipSelectionIcon(it, Modifier.size(22.dp)) }
            EditButton("Flip selection vertically", session.flipV, onClick = {
                onUpdateTransform(null, null, null, null, null, null, !session.flipV)
            }) { FlipSelectionIcon(it, Modifier.size(22.dp).rotate(90f)) }
            if (!session.isImagePlacement) {
                EditButton("Liquify", onClick = onEnterLiquify) { LiquifyIcon(it, Modifier.size(23.dp)) }
            }
            ResetEditButton("Transform", onReset)
            EditDivider()
            EditButton("Flip canvas", isCanvasFlipped, onClick = onToggleFlipCanvas) {
                FlipCanvasIcon(it, Modifier.size(22.dp))
            }
        }
    }
}
