package app.goodboy13.milton.ui.rail

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.ui.StudioSettings
import app.goodboy13.milton.ui.state.BrushFavorites
import app.goodboy13.milton.ui.state.ToolActions
import app.goodboy13.milton.ui.state.ToolUiState
import app.goodboy13.milton.ui.studioMotion
import app.goodboy13.milton.ui.theme.MiltonMotion
import app.goodboy13.milton.ui.theme.MiltonUiTokens

/**
 * Flush-docked tool rail anchored to the left or right viewport boundary with a 1px hairline.
 * Tap or drag the grip across the midpoint to swap docked sides.
 */
@Composable
internal fun MovableRail(
    studio: StudioSettings,
    tool: ToolUiState,
    actions: ToolActions,
    chrome: State<Float>,
    favorites: BrushFavorites,
    studioOpen: Boolean,
    onStudio: (Boolean) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val options = studio.current
        val right = options.railRight
        val side = if (right) 1 else -1
        val travelX = (maxWidth - MiltonUiTokens.RailWidth).coerceAtLeast(0.dp)
        val density = LocalDensity.current
        var dragX by remember { mutableFloatStateOf(Float.NaN) }

        val targetX = if (right) travelX else 0.dp
        val animatedX by animateDpAsState(
            targetValue = targetX,
            animationSpec = tween(MiltonMotion.BaseDurationMs, easing = MiltonMotion.DetentEasing),
            label = "DockedRailSide"
        )
        val effectiveX = if (!dragX.isNaN()) {
            with(density) { dragX.toDp() }.coerceIn(0.dp, travelX)
        } else {
            animatedX
        }

        val grip = Modifier
            .pointerInput(studio) {
                detectTapGestures {
                    val cur = studio.current
                    studio.update(cur.copy(railRight = !cur.railRight))
                }
            }
            .pointerInput(travelX, studio) {
                val maxPx = with(density) { travelX.toPx() }
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragX = if (studio.current.railRight) maxPx else 0f
                    },
                    onDragEnd = {
                        val finalX = dragX
                        dragX = Float.NaN
                        if (!finalX.isNaN()) {
                            studio.update(studio.current.copy(railRight = finalX > maxPx * 0.5f))
                        }
                    },
                    onDragCancel = {
                        dragX = Float.NaN
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val cur = if (dragX.isNaN()) {
                            if (studio.current.railRight) maxPx else 0f
                        } else dragX
                        dragX = (cur + dragAmount).coerceIn(0f, maxPx)
                    }
                )
            }

        Box(
            Modifier
                .fillMaxHeight()
                .offset(x = effectiveX)
                .studioMotion(chrome, x = side * 12)
        ) {
            TabletToolRail(
                tool = tool,
                actions = actions,
                grip = grip,
                dockedRight = right,
                showRecentColors = options.showRailColors,
                favorites = favorites,
                onFavoritesChange = studio::updateFavorites,
                studioOpen = studioOpen,
                onStudio = onStudio
            )
        }
    }
}
