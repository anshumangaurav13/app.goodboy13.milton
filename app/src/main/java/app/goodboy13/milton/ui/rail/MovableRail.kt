package app.goodboy13.milton.ui.rail

import androidx.compose.animation.*
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.ui.StudioSettings
import app.goodboy13.milton.ui.state.ToolActions
import app.goodboy13.milton.ui.state.ToolUiState
import app.goodboy13.milton.ui.studioMotion
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.roundToInt

@Composable
internal fun MovableRail(
    studio: StudioSettings,
    tool: ToolUiState,
    actions: ToolActions,
    chrome: State<Float>,
    showQuick: Boolean,
    onQuick: () -> Unit,
    onStudio: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val options = studio.current
        val right = options.railRight
        val side = if (right) 1 else -1
        var railHeight by remember { mutableIntStateOf(0) }
        var panelHeight by remember { mutableIntStateOf(0) }
        val density = LocalDensity.current
        val travelX = (constraints.maxWidth - with(density) { MiltonUiTokens.RailWidth.toPx() }).coerceAtLeast(0f)
        val travelY = (constraints.maxHeight - railHeight).coerceAtLeast(0).toFloat()
        var drag by remember(travelX, travelY) { mutableStateOf<Offset?>(null) }
        val destination = Offset(if (right) travelX else 0f, travelY * options.railHeightFraction)
        val position by key(travelX, travelY) {
            animateOffsetAsState(
                drag ?: destination,
                if (drag != null) snap() else spring(dampingRatio = 1f, stiffness = 500f),
                label = "Rail position"
            )
        }
        val grip = Modifier.semantics { contentDescription = "Move toolbar" }
            .clickable(onClickLabel = "Switch sides") { studio.update(options.copy(railRight = !right)) }
            .pointerInput(travelX, travelY) {
                detectDragGestures(
                    onDragStart = { drag = position },
                    onDragCancel = { drag = null },
                    onDragEnd = {
                        drag?.let { point ->
                            val current = studio.current
                            studio.update(current.copy(
                                railRight = point.x > travelX / 2f,
                                railHeightFraction = if (travelY > 0f) point.y / travelY else current.railHeightFraction
                            ))
                        }
                        drag = null
                    }
                ) { change, delta ->
                    change.consume()
                    val next = (drag ?: position) + delta
                    drag = Offset(next.x.coerceIn(0f, travelX), next.y.coerceIn(0f, travelY))
                }
            }
        Box(Modifier.onSizeChanged { railHeight = it.height }
            .offset {
                val point = drag ?: position
                IntOffset(point.x.roundToInt(), point.y.roundToInt())
            }
            .studioMotion(chrome, x = side * 16)) {
            TabletToolRail(tool, actions, grip, onQuick, onStudio)
        }
        AnimatedVisibility(
            visible = showQuick && drag == null,
            enter = fadeIn() + slideInHorizontally { side * it / 10 },
            exit = fadeOut() + slideOutHorizontally { side * it / 12 },
            modifier = Modifier
                .padding(start = if (right) 0.dp else MiltonUiTokens.RailWidth + 12.dp,
                    end = if (right) MiltonUiTokens.RailWidth + 12.dp else 0.dp)
                .align(if (right) Alignment.TopEnd else Alignment.TopStart)
                .onSizeChanged { panelHeight = it.height }
                .offset {
                    val limit = (constraints.maxHeight - panelHeight).coerceAtLeast(0)
                    IntOffset(0, (position.y.roundToInt() + 25.dp.roundToPx()).coerceAtMost(limit))
                }.studioMotion(chrome, x = side * 12)
        ) {
            QuickBrushPanel(tool, actions, onStudio)
        }
    }
}
