package app.goodboy13.milton.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import app.goodboy13.milton.core.liquify.LiquifyMode
import app.goodboy13.milton.core.liquify.LiquifySession
import app.goodboy13.milton.core.viewport.Viewport
import app.goodboy13.milton.ui.theme.FloatingSurface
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
    compact: Boolean,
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
    val screenVerts = remember(session.mesh.vertexCount) { FloatArray(session.mesh.vertexCount * 2) }
    val gridPath = remember { Path() }
    val lassoPath = remember { Path() }
    var isAdjustingSize by remember { mutableStateOf(false) }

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
        val accent = MiltonUiTokens.AccentPrimary
        Canvas(modifier = Modifier.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE")
            val currentRevision = revision
            @Suppress("UNUSED_VARIABLE")
            val currentVpRev = viewportRevision

            // Batched Wireframe Strain Grid (2 drawPath calls, dual-tone contrast over any canvas)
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
                    color = Color(0x45121110),
                    style = Stroke(width = 1.6.dp.toPx())
                )
                drawPath(
                    path = gridPath,
                    color = accent.copy(alpha = 0.72f),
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
                    style = Stroke(width = 2.6.dp.toPx())
                )
                drawPath(
                    path = lassoPath,
                    color = accent,
                    style = Stroke(
                        width = 1.4.dp.toPx(),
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
                    style = Stroke(width = 2.6.dp.toPx())
                )
                drawCircle(
                    color = accent,
                    radius = radiusPx,
                    center = center,
                    style = Stroke(width = 1.4.dp.toPx())
                )
            }
        }

        EditToolbar(
            tool = "Liquify",
            onCancel = onCancel,
            onCommit = onCommit,
            secondRow = compact,
            modes = {
                LiquifyMode.entries.forEach { mode ->
                    LiquifyModeButton(mode, session.activeMode == mode) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onModeChange(mode)
                    }
                }
            }
        ) {
            LiquifyValueScrubber(
                "Size", "${session.brushSize.roundToInt()} px", session.brushSize,
                10f..800f, 1.2f, MiltonUiTokens.AccentPrimary,
                onDragStateChanged = { isAdjustingSize = it }, onValueChange = onSizeChange
            )
            LiquifyValueScrubber(
                "Strength", "${(session.brushStrength * 100f).roundToInt()}%", session.brushStrength * 100f,
                5f..100f, 0.35f, MiltonUiTokens.AccentCoverage,
                onValueChange = { onStrengthChange(it / 100f) }
            )
            EditDivider()
            EditButton("Mesh grid", session.showMeshGrid, onClick = { onToggleMeshGrid(!session.showMeshGrid) }) {
                MeshGridIcon(it, Modifier.size(23.dp))
            }
            ResetEditButton("Liquify", onReset)
        }
    }
}

@Composable
private fun LiquifyModeButton(mode: LiquifyMode, active: Boolean, onClick: () -> Unit) {
    EditButton(mode.displayName, active, modifier = Modifier.width(56.dp), onClick = onClick) { tint ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val icon = Modifier.size(22.dp)
            when (mode) {
                LiquifyMode.PUSH -> PushIcon(tint, icon)
                LiquifyMode.BLOAT -> BloatIcon(tint, icon)
                LiquifyMode.PINCH -> PinchIcon(tint, icon)
                LiquifyMode.TWIRL_CW -> TwirlCwIcon(tint, icon)
                LiquifyMode.TWIRL_CCW -> TwirlCcwIcon(tint, icon)
                LiquifyMode.SMOOTH -> SmoothIcon(tint, icon)
            }
            Text(
                text = when (mode) {
                    LiquifyMode.TWIRL_CW -> "CW"
                    LiquifyMode.TWIRL_CCW -> "CCW"
                    else -> mode.displayName
                },
                fontSize = MiltonUiTokens.TypeCaption, lineHeight = 14.sp,
                fontWeight = FontWeight.Medium, color = tint, maxLines = 1
            )
        }
    }
}

@Composable
private fun LiquifyValueScrubber(
    label: String,
    valueText: String,
    currentValue: Float,
    range: ClosedFloatingPointRange<Float>,
    factor: Float,
    accent: Color,
    onDragStateChanged: (Boolean) -> Unit = {},
    onValueChange: (Float) -> Unit
) {
    var dragging by remember { mutableStateOf(false) }
    val value by rememberUpdatedState(currentValue)
    val update by rememberUpdatedState(onValueChange)
    val preview by rememberUpdatedState(onDragStateChanged)
    val fraction = ((currentValue - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    val offset = with(LocalDensity.current) { IntOffset(0, (-48).dp.roundToPx()) }
    Box(
        Modifier
            .size(84.dp, 44.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(MiltonUiTokens.Surface3)
            .semantics {
                contentDescription = label
                stateDescription = valueText
                progressBarRangeInfo = ProgressBarRangeInfo(currentValue, range)
                setProgress { update(it.coerceIn(range)); true }
            }
            .pointerInput(label) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var last = down.position
                    var next = value
                    dragging = true
                    preview(true)
                    try {
                        while (true) {
                            val point = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!point.pressed || point.isConsumed) break
                            val delta = point.position - last
                            last = point.position
                            next = (next + (delta.x - delta.y) * factor).coerceIn(range)
                            update(next)
                            point.consume()
                        }
                    } finally {
                        dragging = false
                        preview(false)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(fraction)
                .height(44.dp)
                .background(accent.copy(alpha = if (dragging) 0.26f else 0.18f))
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                label.uppercase(),
                fontFamily = MiltonUiTokens.FontFamily,
                fontSize = 8.5.sp,
                lineHeight = 11.sp,
                letterSpacing = 0.52.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiltonUiTokens.TextMuted
            )
            Text(
                valueText,
                fontFamily = MiltonUiTokens.MonoFontFamily,
                fontSize = MiltonUiTokens.TypeMono,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Medium,
                style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                color = MiltonUiTokens.TextPrimary
            )
        }
        if (dragging) {
            Popup(alignment = Alignment.TopCenter, offset = offset) {
                FloatingSurface(radius = MiltonUiTokens.RadiusInner) {
                    Text(
                        valueText,
                        fontFamily = MiltonUiTokens.MonoFontFamily,
                        fontSize = MiltonUiTokens.TypeMono,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                        color = MiltonUiTokens.TextPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
