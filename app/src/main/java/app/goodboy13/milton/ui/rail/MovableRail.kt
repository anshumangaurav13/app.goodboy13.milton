package app.goodboy13.milton.ui.rail

import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import app.goodboy13.milton.ui.theme.MiltonMotion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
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
    studioOpen: Boolean,
    onStudio: (Boolean) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val options = studio.current
        val right = options.railRight
        val side = if (right) 1 else -1
        var railHeight by remember { mutableIntStateOf(0) }
        val density = LocalDensity.current
        val travelX = (constraints.maxWidth - with(density) { MiltonUiTokens.RailWidth.toPx() }).coerceAtLeast(0f)
        val travelY = (constraints.maxHeight - railHeight).coerceAtLeast(0).toFloat()
        var drag by remember(travelX, travelY) { mutableStateOf<Offset?>(null) }
        val destination = Offset(if (right) travelX else 0f, travelY * options.railHeightFraction)
        val position by key(travelX, travelY) {
            animateOffsetAsState(
                drag ?: destination,
                if (drag != null) snap() else tween(MiltonMotion.SpatialEnterMs, easing = MiltonMotion.DecelerateEasing),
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
            TabletToolRail(tool, actions, grip, studioOpen, onStudio)
        }
    }
}
