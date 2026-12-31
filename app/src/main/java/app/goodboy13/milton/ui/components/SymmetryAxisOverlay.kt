package app.goodboy13.milton.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.core.symmetry.SymmetryMode
import app.goodboy13.milton.core.symmetry.SymmetryState
import app.goodboy13.milton.core.viewport.Viewport
import app.goodboy13.milton.ui.theme.FloatingSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.roundToInt

/**
 * Renders the world-space symmetry axis guide transformed through the live [viewport].
 * Only intercepts touch/stylus input while [SymmetryState.isEditingAxis] is enabled.
 */
@Composable
fun SymmetryAxisOverlay(
    symmetry: SymmetryState,
    viewport: Viewport,
    viewportRevision: Long,
    onAxisChange: (Float) -> Unit,
    onFinishEditing: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!symmetry.isActive) return
    val _rev = viewportRevision
    val density = LocalDensity.current
    val currentViewport by rememberUpdatedState(viewport)
    val currentMode by rememberUpdatedState(symmetry.mode)
    val currentOnAxisChange by rememberUpdatedState(onAxisChange)

    val visibleBounds = viewport.getVisibleWorldBounds()
    val span = maxOf(
        visibleBounds.right - visibleBounds.left,
        visibleBounds.bottom - visibleBounds.top,
        2048f
    ) * 2f
    val center = viewport.screenToWorld(viewport.screenWidth * 0.5f, viewport.screenHeight * 0.5f)
    val p0World = if (symmetry.mode == SymmetryMode.VERTICAL) {
        Offset(symmetry.axisWorld, center.y - span)
    } else {
        Offset(center.x - span, symmetry.axisWorld)
    }
    val p1World = if (symmetry.mode == SymmetryMode.VERTICAL) {
        Offset(symmetry.axisWorld, center.y + span)
    } else {
        Offset(center.x + span, symmetry.axisWorld)
    }
    val handleWorld = if (symmetry.mode == SymmetryMode.VERTICAL) {
        Offset(symmetry.axisWorld, center.y)
    } else {
        Offset(center.x, symmetry.axisWorld)
    }

    val p0Screen = viewport.worldToScreen(p0World.x, p0World.y)
    val p1Screen = viewport.worldToScreen(p1World.x, p1World.y)
    val handleScreen = viewport.worldToScreen(handleWorld.x, handleWorld.y)
    val lineColor = if (symmetry.isEditingAxis) {
        MiltonUiTokens.AccentPrimary
    } else {
        MiltonUiTokens.AccentPrimary.copy(alpha = 0.55f)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawLine(
                color = lineColor,
                start = Offset(p0Screen.x, p0Screen.y),
                end = Offset(p1Screen.x, p1Screen.y),
                strokeWidth = if (symmetry.isEditingAxis) 2.5f else 1.5f,
                pathEffect = if (symmetry.isEditingAxis) null else PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            )
        }

        if (symmetry.isEditingAxis) {
            val handleSizePx = with(density) { 40.dp.roundToPx() }
            val clampedX = handleScreen.x.roundToInt().coerceIn(handleSizePx / 2, (viewport.screenWidth - handleSizePx / 2).coerceAtLeast(handleSizePx / 2))
            val clampedY = handleScreen.y.roundToInt().coerceIn(handleSizePx / 2, (viewport.screenHeight - handleSizePx / 2).coerceAtLeast(handleSizePx / 2))

            Box(
                modifier = Modifier
                    .offset { IntOffset(clampedX - handleSizePx / 2, clampedY - handleSizePx / 2) }
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MiltonUiTokens.SelectionFill)
                    .border(2.dp, MiltonUiTokens.Surface0, CircleShape)
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val sx = clampedX + change.position.x - handleSizePx / 2
                            val sy = clampedY + change.position.y - handleSizePx / 2
                            val world = currentViewport.screenToWorld(sx, sy)
                            val nextAxis = if (currentMode == SymmetryMode.VERTICAL) world.x else world.y
                            currentOnAxisChange(nextAxis)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.OpenWith,
                    contentDescription = "Drag symmetry axis",
                    tint = MiltonUiTokens.OnSelectionFill,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Full-canvas drag fallback so users can drag anywhere along the canvas while moving the axis
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val world = currentViewport.screenToWorld(change.position.x, change.position.y)
                            val nextAxis = if (currentMode == SymmetryMode.VERTICAL) world.x else world.y
                            currentOnAxisChange(nextAxis)
                        }
                    }
            )

            FloatingSurface(
                radius = MiltonUiTokens.RadiusOuter,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp)
                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusOuter))
                    .detentClickable(onClick = onFinishEditing)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Check, null, Modifier.size(15.dp), tint = MiltonUiTokens.AccentSuccess)
                    Text(
                        text = "DRAG AXIS · TAP DONE",
                        fontFamily = MiltonUiTokens.MonoFontFamily,
                        fontSize = MiltonUiTokens.TypeMicro,
                        fontWeight = FontWeight.SemiBold,
                        color = MiltonUiTokens.TextPrimary
                    )
                }
            }
        }
    }
}
