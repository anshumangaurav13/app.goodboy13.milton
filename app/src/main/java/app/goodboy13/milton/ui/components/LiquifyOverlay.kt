package app.goodboy13.milton.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import app.goodboy13.milton.core.liquify.LiquifyMode
import app.goodboy13.milton.core.liquify.LiquifySession
import app.goodboy13.milton.core.viewport.Viewport
import app.goodboy13.milton.ui.theme.MiltonPopoverSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.roundToInt

/**
 * Fullscreen Liquify Overlay:
 * - Batched Path mesh strain grid with dual-tone contrast on light and dark canvases.
 * - Animated dashed lasso boundary delimiter.
 * - Live Liquify brush radius preview ring when adjusting Size.
 * - Responsive bottom control dock with Popup scrubber readouts.
 */
@Composable
fun LiquifyOverlay(
    session: LiquifySession,
    revision: Long = 0L,
    viewport: Viewport,
    viewportRevision: Long = 0L,
    onModeChange: (LiquifyMode) -> Unit,
    onSizeChange: (Float) -> Unit,
    onStrengthChange: (Float) -> Unit,
    onToggleMeshGrid: (Boolean) -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val screenVerts = remember(session.mesh.vertexCount) { FloatArray(session.mesh.vertexCount * 2) }
    val gridPath = remember { Path() }
    val lassoPath = remember { Path() }
    var isAdjustingSize by remember { mutableStateOf(false) }
    var isActionInFlight by remember(session) { mutableStateOf(false) }

    val infiniteTransition = rememberInfiniteTransition(label = "liquify_ants")
    val dashPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 40f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "liquify_dash"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Deformation Mesh & Boundary Canvas
        val softAccent = MiltonUiTokens.AccentPrimarySoft
        val accent = MiltonUiTokens.AccentPrimary
        Canvas(modifier = Modifier.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE")
            val currentRevision = revision
            @Suppress("UNUSED_VARIABLE")
            val currentVpRev = viewportRevision

            // Batched Wireframe Strain Grid (2 drawPath calls instead of 33k drawLine calls)
            if (session.showMeshGrid) {
                session.mesh.computeScreenVerts(viewport, screenVerts)
                val cols = session.mesh.gridCols
                val rows = session.mesh.gridRows
                val step = if (cols > 64 || rows > 64) 2 else 1

                gridPath.reset()
                var r = 0
                while (r <= rows) {
                    val rOffset = r * (cols + 1)
                    val iStart = rOffset * 2
                    gridPath.moveTo(screenVerts[iStart], screenVerts[iStart + 1])
                    for (c in 1..cols) {
                        val idx = (rOffset + c) * 2
                        gridPath.lineTo(screenVerts[idx], screenVerts[idx + 1])
                    }
                    r += step
                }
                var c = 0
                while (c <= cols) {
                    val iStart = c * 2
                    gridPath.moveTo(screenVerts[iStart], screenVerts[iStart + 1])
                    for (rr in 1..rows) {
                        val idx = (rr * (cols + 1) + c) * 2
                        gridPath.lineTo(screenVerts[idx], screenVerts[idx + 1])
                    }
                    c += step
                }

                drawPath(
                    path = gridPath,
                    color = Color(0x450C0E12),
                    style = Stroke(width = 1.8.dp.toPx())
                )
                drawPath(
                    path = gridPath,
                    color = Color(0x8829B6F6),
                    style = Stroke(width = 0.9.dp.toPx())
                )
            }

            // Dashed Lasso Boundary with dual-tone contrast
            if (session.polygon.isNotEmpty()) {
                lassoPath.reset()
                val p0 = viewport.worldToScreen(session.polygon[0].x, session.polygon[0].y)
                lassoPath.moveTo(p0.x, p0.y)
                for (i in 1 until session.polygon.size) {
                    val pt = viewport.worldToScreen(session.polygon[i].x, session.polygon[i].y)
                    lassoPath.lineTo(pt.x, pt.y)
                }
                lassoPath.close()

                val dashArray = floatArrayOf(6.dp.toPx(), 4.dp.toPx())
                val phasePx = dashPhase * (this.density / 2f).coerceAtLeast(1f)
                drawPath(
                    path = lassoPath,
                    color = MiltonUiTokens.OverlayDarkCasing,
                    style = Stroke(width = 2.8.dp.toPx())
                )
                drawPath(
                    path = lassoPath,
                    color = softAccent,
                    style = Stroke(
                        width = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(dashArray, phasePx)
                    )
                )
            }

            // Live Liquify Brush Diameter Preview Ring while scrubbing Size
            if (isAdjustingSize) {
                val radiusPx = (session.brushSize * viewport.zoom * 0.5f).coerceIn(8.dp.toPx(), 150.dp.toPx())
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                drawCircle(
                    color = MiltonUiTokens.OverlayDarkCasing,
                    radius = radiusPx,
                    center = center,
                    style = Stroke(width = 2.8.dp.toPx())
                )
                drawCircle(
                    color = accent,
                    radius = radiusPx,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
        }

        // 2. Responsive Floating Contextual Control Dock
        MiltonPopoverSurface(
            shape = RoundedCornerShape(MiltonUiTokens.RadiusDock),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            elevation = MiltonUiTokens.ElevationPopover
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquifyMode.entries.forEach { mode ->
                    LiquifyModeButton(
                        mode = mode,
                        isSelected = session.activeMode == mode,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onModeChange(mode)
                        }
                    )
                }

                LiquifyDockDivider()

                val badgeOffsetY = with(density) { (-52).dp.roundToPx() }

                LiquifyValueScrubber(
                    label = "Size",
                    valueText = "${session.brushSize.roundToInt()} px",
                    currentValue = session.brushSize,
                    minVal = 10f,
                    maxVal = 800f,
                    factor = 1.2f,
                    accentColor = MiltonUiTokens.AccentPrimary,
                    popupOffsetY = badgeOffsetY,
                    onDragStateChanged = { isAdjustingSize = it },
                    onValueChange = onSizeChange
                )

                LiquifyValueScrubber(
                    label = "Strength",
                    valueText = "${(session.brushStrength * 100f).roundToInt()}%",
                    currentValue = session.brushStrength * 100f,
                    minVal = 5f,
                    maxVal = 100f,
                    factor = 0.35f,
                    accentColor = MiltonUiTokens.AccentCaution,
                    popupOffsetY = badgeOffsetY,
                    onValueChange = { onStrengthChange(it / 100f) }
                )

                LiquifyDockDivider()

                // Mesh grid overlay toggle
                Surface(
                    onClick = { onToggleMeshGrid(!session.showMeshGrid) },
                    shape = RoundedCornerShape(MiltonUiTokens.RadiusControl),
                    color = if (session.showMeshGrid) MiltonUiTokens.AccentPrimaryContainer else MiltonUiTokens.SurfaceControl,
                    border = BorderStroke(
                        1.dp,
                        if (session.showMeshGrid) MiltonUiTokens.AccentPrimary else MiltonUiTokens.BorderSubtle
                    ),
                    modifier = Modifier.size(width = 44.dp, height = 40.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        MeshGridIcon(
                            tint = if (session.showMeshGrid) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Grid",
                            fontSize = 9.sp,
                            lineHeight = 10.sp,
                            fontWeight = if (session.showMeshGrid) FontWeight.Bold else FontWeight.Medium,
                            color = if (session.showMeshGrid) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextMuted
                        )
                    }
                }

                // Reset mesh deformation
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onReset()
                    },
                    shape = RoundedCornerShape(MiltonUiTokens.RadiusControl),
                    color = MiltonUiTokens.SurfaceControl,
                    border = BorderStroke(1.dp, MiltonUiTokens.BorderSubtle),
                    modifier = Modifier.size(width = 44.dp, height = 40.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reset Mesh",
                            tint = MiltonUiTokens.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Reset",
                            fontSize = 9.sp,
                            lineHeight = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiltonUiTokens.TextSecondary
                        )
                    }
                }

                LiquifyDockDivider()

                // Cancel (✕)
                IconButton(
                    onClick = {
                        if (!isActionInFlight) {
                            isActionInFlight = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCancel()
                        }
                    },
                    enabled = !isActionInFlight,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MiltonUiTokens.AccentDestructiveContainer)
                        .border(1.dp, MiltonUiTokens.AccentDestructive.copy(alpha = 0.7f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cancel Liquify",
                        tint = MiltonUiTokens.AccentDestructive,
                        modifier = Modifier.size(17.dp)
                    )
                }

                // Apply (✓)
                IconButton(
                    onClick = {
                        if (!isActionInFlight) {
                            isActionInFlight = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onCommit()
                        }
                    },
                    enabled = !isActionInFlight,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MiltonUiTokens.AccentSuccessContainer)
                        .border(1.dp, MiltonUiTokens.AccentSuccess, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Apply Liquify",
                        tint = MiltonUiTokens.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LiquifyDockDivider() {
    Box(
        modifier = Modifier
            .padding(horizontal = 2.dp)
            .width(1.dp)
            .height(26.dp)
            .background(MiltonUiTokens.DividerSubtle)
    )
}

@Composable
private fun LiquifyModeButton(
    mode: LiquifyMode,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val shortLabel = when (mode) {
        LiquifyMode.PUSH -> "Push"
        LiquifyMode.BLOAT -> "Bloat"
        LiquifyMode.PINCH -> "Pinch"
        LiquifyMode.TWIRL_CW -> "CW"
        LiquifyMode.TWIRL_CCW -> "CCW"
        LiquifyMode.SMOOTH -> "Smooth"
    }
    Surface(
        modifier = Modifier
            .size(width = 46.dp, height = 40.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .clickable(onClick = onClick),
        color = if (isSelected) MiltonUiTokens.AccentPrimaryContainer else Color.Transparent,
        shape = RoundedCornerShape(MiltonUiTokens.RadiusControl),
        border = if (isSelected) BorderStroke(1.2.dp, MiltonUiTokens.AccentPrimary) else null
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 2.dp)
        ) {
            val tint = if (isSelected) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextMuted
            when (mode) {
                LiquifyMode.PUSH -> PushIcon(tint = tint, modifier = Modifier.size(16.dp))
                LiquifyMode.BLOAT -> BloatIcon(tint = tint, modifier = Modifier.size(16.dp))
                LiquifyMode.PINCH -> PinchIcon(tint = tint, modifier = Modifier.size(16.dp))
                LiquifyMode.TWIRL_CW -> TwirlCwIcon(tint = tint, modifier = Modifier.size(16.dp))
                LiquifyMode.TWIRL_CCW -> TwirlCcwIcon(tint = tint, modifier = Modifier.size(16.dp))
                LiquifyMode.SMOOTH -> SmoothIcon(tint = tint, modifier = Modifier.size(16.dp))
            }
            Text(
                text = shortLabel,
                fontSize = 9.sp,
                lineHeight = 10.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) MiltonUiTokens.AccentPrimarySoft else MiltonUiTokens.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
    }
}

@Composable
private fun LiquifyValueScrubber(
    label: String,
    valueText: String,
    currentValue: Float,
    minVal: Float,
    maxVal: Float,
    factor: Float,
    accentColor: Color,
    popupOffsetY: Int,
    onDragStateChanged: (Boolean) -> Unit = {},
    onValueChange: (Float) -> Unit
) {
    var isDragging by remember { mutableStateOf(false) }
    val curValState = rememberUpdatedState(currentValue)
    val onValChangeState = rememberUpdatedState(onValueChange)
    val onDragState = rememberUpdatedState(onDragStateChanged)
    val fraction = ((currentValue - minVal) / (maxVal - minVal).coerceAtLeast(1f)).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .background(MiltonUiTokens.SurfaceControl)
            .border(
                1.dp,
                if (isDragging) accentColor else MiltonUiTokens.BorderSubtle,
                RoundedCornerShape(MiltonUiTokens.RadiusControl)
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var lastX = down.position.x
                    var lastY = down.position.y
                    var acc = curValState.value
                    isDragging = true
                    onDragState.value(true)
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
                            acc = (acc + delta * factor).coerceIn(minVal, maxVal)
                            onValChangeState.value(acc)
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })
                    isDragging = false
                    onDragState.value(false)
                }
            }
    ) {
        // Subtle proportional progress track fill
        Box(
            modifier = Modifier.matchParentSize(),
            contentAlignment = Alignment.BottomStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(2.5.dp)
                    .background(accentColor.copy(alpha = if (isDragging) 0.95f else 0.55f))
            )
        }

        Row(
            modifier = Modifier
                .height(40.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                fontSize = MiltonUiTokens.TypeCaption,
                fontWeight = FontWeight.Medium,
                color = MiltonUiTokens.TextMuted
            )
            Text(
                text = valueText,
                fontSize = MiltonUiTokens.TypeLabel,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (isDragging) accentColor else MiltonUiTokens.TextPrimary
            )
        }

        if (isDragging) {
            Popup(
                alignment = Alignment.TopCenter,
                offset = IntOffset(0, popupOffsetY)
            ) {
                MiltonPopoverSurface(
                    shape = RoundedCornerShape(MiltonUiTokens.RadiusControl),
                    borderColor = accentColor,
                    elevation = 10.dp
                ) {
                    Text(
                        text = "$label: $valueText",
                        fontSize = MiltonUiTokens.TypeLabel,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = MiltonUiTokens.TextPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}
