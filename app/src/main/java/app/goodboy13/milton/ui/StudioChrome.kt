package app.goodboy13.milton.ui

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.ui.state.BrushFavorites
import app.goodboy13.milton.ui.theme.MiltonMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class StudioOptions(
    val dark: Boolean = false,
    val autoHide: Boolean = true,
    val railRight: Boolean = false,
    val showRailColors: Boolean = true,
    val showNavigator: Boolean = false,
    val railHeightFraction: Float = 0.5f,
    val timelapseEnabled: Boolean = false,
    val timelapseShowBorder: Boolean = true
)

class StudioSettings(context: Context) {
    private val prefs = context.getSharedPreferences("milton_studio", Context.MODE_PRIVATE)
    private val pinned = mutableStateOf(BrushFavorites.decode(prefs.getString("brushFavorites", null)))
    val favorites get() = pinned.value

    fun updateFavorites(next: BrushFavorites) {
        pinned.value = next
        prefs.edit().putString("brushFavorites", next.encode()).apply()
    }

    private val options = mutableStateOf(
        StudioOptions(
            dark = prefs.getBoolean("dark", false),
            autoHide = prefs.getBoolean("autoHide", true),
            railRight = prefs.getBoolean("right", false),
            showRailColors = prefs.getBoolean("showRailColors", true),
            showNavigator = prefs.getBoolean("showNavigator", false),
            railHeightFraction = prefs.getFloat("heightFraction", 0.5f).coerceIn(0f, 1f),
            timelapseEnabled = prefs.getBoolean("timelapseEnabled", false),
            timelapseShowBorder = prefs.getBoolean("timelapseShowBorder", true)
        )
    )

    val current get() = options.value

    fun update(next: StudioOptions) {
        options.value = next
        prefs.edit().putBoolean("dark", next.dark).putBoolean("autoHide", next.autoHide)
            .putBoolean("right", next.railRight).putFloat("heightFraction", next.railHeightFraction)
            .putBoolean("showRailColors", next.showRailColors)
            .putBoolean("showNavigator", next.showNavigator)
            .putBoolean("timelapseEnabled", next.timelapseEnabled)
            .putBoolean("timelapseShowBorder", next.timelapseShowBorder)
            .apply()
    }
}

@Composable
fun rememberStudioSettings(): StudioSettings {
    val context = LocalContext.current.applicationContext
    return remember(context) { StudioSettings(context) }
}

/** Delay the return, never the pen. Exit faster than enter with zero overshoot. */
@Composable
internal fun rememberChromeVisibility(drawing: StateFlow<Boolean>, enabled: Boolean): State<Float> {
    val visibility = remember { Animatable(1f) }
    LaunchedEffect(drawing, enabled) {
        if (!enabled) {
            visibility.snapTo(1f)
            return@LaunchedEffect
        }
        drawing.collectLatest { down ->
            if (down) {
                if (visibility.value > 0f) {
                    launch {
                        visibility.animateTo(
                            0f,
                            tween(MiltonMotion.ExitDurationMs, easing = MiltonMotion.AccelerateEasing)
                        )
                    }
                }
            } else {
                delay(300)
                if (visibility.value < 1f) {
                    visibility.animateTo(
                        1f,
                        tween(MiltonMotion.SpatialEnterMs, easing = MiltonMotion.DecelerateEasing)
                    )
                }
            }
        }
    }
    return visibility.asState()
}

/** Keep panel scroll position and bitmaps alive. Move hidden hit targets off canvas. */
internal fun Modifier.studioMotion(visibility: State<Float>, x: Int = 0, y: Int = 0) =
    graphicsLayer {
        val v = visibility.value.coerceIn(0f, 1f)
        alpha = v
        scaleX = 0.985f + 0.015f * v
        scaleY = scaleX
        translationX = if (v == 0f) -32768f else x.dp.toPx() * (1f - v)
        translationY = y.dp.toPx() * (1f - v)
    }
