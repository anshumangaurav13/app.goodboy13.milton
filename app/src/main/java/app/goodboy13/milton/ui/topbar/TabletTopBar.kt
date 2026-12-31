package app.goodboy13.milton.ui.topbar

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.ui.components.detentClickable
import app.goodboy13.milton.ui.components.detentPress
import app.goodboy13.milton.ui.components.rememberReducedMotion
import app.goodboy13.milton.ui.state.ViewportActions
import app.goodboy13.milton.ui.state.ViewportUiState
import app.goodboy13.milton.ui.theme.MiltonMotion
import app.goodboy13.milton.ui.theme.MiltonUiTokens as Style
import kotlin.math.roundToInt

@Composable
internal fun BarDivider() = VerticalDivider(
    Modifier.height(22.dp).padding(horizontal = 2.dp),
    thickness = 1.dp,
    color = Style.Hairline
)

@Composable
private fun TopBarToggle(
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    contentDescription: String,
    icon: ImageVector
) {
    val bg by animateColorAsState(
        targetValue = if (active) Style.SelectionFill else Color.Transparent,
        animationSpec = tween(MiltonMotion.FastDurationMs, easing = MiltonMotion.DetentEasing),
        label = "TopBarToggleBg"
    )
    val tint = when {
        !enabled -> Style.TextDisabled
        active -> Style.OnSelectionFill
        else -> Style.TextPrimary
    }
    Box(
        modifier = Modifier
            .size(Style.TouchTargetMin)
            .clip(RoundedCornerShape(Style.RadiusInner))
            .background(bg)
            .detentClickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, Modifier.size(19.dp), tint = tint)
    }
}

/**
 * Right-side action cluster hosted inside the full-width docked top chrome bar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TabletTopBar(
    view: ViewportUiState,
    actions: ViewportActions,
    isLayersOpen: Boolean,
    onToggleLayers: () -> Unit,
    colorRgb: Int,
    recentColor: Int?,
    eyedropper: Boolean,
    onPickColor: () -> Unit,
    onEyedropper: () -> Unit,
    timelapseControl: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.height(Style.TouchTargetMin),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (timelapseControl != null) {
            timelapseControl()
            BarDivider()
        }
        val reducedMotion = rememberReducedMotion()
        val pulseScope = rememberCoroutineScope()
        val undoPulse = remember { Animatable(1f) }
        val redoPulse = remember { Animatable(1f) }
        fun pulse(anim: Animatable<Float, *>) {
            if (reducedMotion) return
            pulseScope.launch {
                anim.snapTo(1f)
                anim.animateTo(1.16f, tween(MiltonMotion.FastDurationMs, easing = MiltonMotion.DecelerateEasing))
                anim.animateTo(1f, tween(MiltonMotion.BaseDurationMs, easing = MiltonMotion.DetentEasing))
            }
        }
        Box(modifier = Modifier.graphicsLayer { scaleX = undoPulse.value; scaleY = undoPulse.value }) {
            TopBarToggle(
                active = false,
                enabled = view.canUndo,
                onClick = {
                    pulse(undoPulse)
                    actions.onUndo()
                },
                contentDescription = "Undo",
                icon = Icons.AutoMirrored.Outlined.Undo
            )
        }
        Box(modifier = Modifier.graphicsLayer { scaleX = redoPulse.value; scaleY = redoPulse.value }) {
            TopBarToggle(
                active = false,
                enabled = view.canRedo,
                onClick = {
                    pulse(redoPulse)
                    actions.onRedo()
                },
                contentDescription = "Redo",
                icon = Icons.AutoMirrored.Outlined.Redo
            )
        }
        BarDivider()
        TopBarToggle(view.isCanvasFlipped, onClick = actions.onToggleFlipCanvas, contentDescription = "Flip canvas", icon = Icons.Outlined.Flip)
        TopBarToggle(isLayersOpen, onClick = onToggleLayers, contentDescription = "Layers", icon = Icons.Outlined.Layers)
        TopBarToggle(false, onClick = { actions.onToggleZenMode(true) }, contentDescription = "Zen mode", icon = Icons.Outlined.Fullscreen)
        val haptic = LocalHapticFeedback.current
        val swatchInteraction = remember { MutableInteractionSource() }
        val swatchPressed by swatchInteraction.collectIsPressedAsState()
        Box(
            modifier = Modifier
                .size(Style.TouchTargetMin)
                .detentPress(swatchPressed)
                .clip(RoundedCornerShape(Style.RadiusInner))
                .background(if (eyedropper) Style.SelectionFill else Color.Transparent)
                .semantics { contentDescription = "Brush color" }
                .combinedClickable(
                    interactionSource = swatchInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onPickColor,
                    onLongClickLabel = "Eyedropper",
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onEyedropper()
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            if (eyedropper) {
                Icon(
                    Icons.Outlined.Colorize,
                    "Sampling color",
                    Modifier.size(18.dp),
                    tint = Style.OnSelectionFill
                )
            } else {
                Box(
                    Modifier
                        .size(24.dp)
                        .background(Color(colorRgb), CircleShape)
                        .border(1.dp, Style.BorderStrong, CircleShape)
                )
                if (recentColor != null) {
                    Box(
                        Modifier
                            .offset(9.dp, 9.dp)
                            .size(11.dp)
                            .background(Color(recentColor), CircleShape)
                            .border(1.5.dp, Style.Surface2, CircleShape)
                    )
                }
            }
        }
    }
}

/**
 * Compact viewport zoom/rotation readout controls hosted inside the docked bottom status bar.
 */
@Composable
fun ViewportControls(view: ViewportUiState, actions: ViewportActions) {
    Row(
        modifier = Modifier.fillMaxHeight().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        CycleValue(
            "Zoom",
            "${(view.zoomLevel * 100f).roundToInt()}%",
            view.isZoomLocked,
            actions.onToggleZoom50or100,
            actions.onToggleZoomLock
        )
        VerticalDivider(Modifier.height(16.dp), thickness = 1.dp, color = Style.Hairline)
        CycleValue(
            "Rotation",
            "${view.rotationDegrees.roundToInt().mod(360)}°",
            view.isRotationLocked,
            actions.onCycleRotation90,
            actions.onToggleRotationLock
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CycleValue(name: String, label: String, locked: Boolean, cycle: () -> Unit, toggle: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val bg = when {
        locked -> Style.SelectionFill
        pressed -> Style.Surface3
        else -> Color.Transparent
    }
    val tint = if (locked) Style.OnSelectionFill else Style.TextPrimary
    Row(
        modifier = Modifier
            .widthIn(min = 60.dp)
            .fillMaxHeight()
            .detentPress(pressed)
            .clip(RoundedCornerShape(Style.RadiusInner))
            .background(bg)
            .semantics { contentDescription = "$name $label" }
            .combinedClickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = cycle,
                onLongClickLabel = if (locked) "Unlock" else "Lock",
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    toggle()
                }
            )
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (locked) Icon(Icons.Outlined.Lock, "Locked", Modifier.size(12.dp), tint = tint)
        Text(
            text = label,
            color = tint,
            fontFamily = Style.MonoFontFamily,
            fontSize = Style.TypeMono,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
            style = TextStyle(fontFeatureSettings = Style.TabularNums)
        )
    }
}
