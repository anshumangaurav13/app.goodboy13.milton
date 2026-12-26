package app.goodboy13.milton.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.ui.theme.FloatingSurface
import app.goodboy13.milton.ui.theme.MiltonMotion
import app.goodboy13.milton.ui.theme.MiltonUiTokens as Style

/** Keep the two exit actions reachable even when the tool options need to scroll. */
@Composable
internal fun BoxScope.EditToolbar(
    tool: String,
    onCancel: () -> Unit,
    onCommit: () -> Unit,
    secondRow: Boolean = false,
    modes: (@Composable () -> Unit)? = null,
    controls: @Composable RowScope.() -> Unit
) {
    var finishing by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val entrance = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = entrance,
        modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding()
            .padding(horizontal = 10.dp, vertical = 12.dp),
        enter = fadeIn(tween(MiltonMotion.EnterDurationMs, easing = MiltonMotion.DecelerateEasing)) +
            slideInVertically(tween(MiltonMotion.SpatialEnterMs, easing = MiltonMotion.DecelerateEasing)) { it / 5 }
    ) {
        FloatingSurface(radius = Style.RadiusDock) {
            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (secondRow && modes != null) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp)) { modes() }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!secondRow && modes != null) {
                            modes()
                            EditDivider()
                        }
                        controls()
                    }
                    EditDivider()
                    EditButton("Cancel $tool", enabled = !finishing, onClick = {
                        if (!finishing) {
                            finishing = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCancel()
                        }
                    }) { Icon(Icons.Outlined.Close, null, tint = it) }
                    EditButton("Apply $tool", primary = true, enabled = !finishing, onClick = {
                        if (!finishing) {
                            finishing = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onCommit()
                        }
                    }) { Icon(Icons.Outlined.Check, null, tint = it) }
                }
            }
        }
    }
}

@Composable
internal fun EditDivider() {
    VerticalDivider(Modifier.padding(horizontal = 7.dp).height(23.dp), color = Style.DividerSubtle)
}

@Composable
internal fun ResetEditButton(tool: String, onReset: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    EditButton("Reset $tool", onClick = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onReset()
    }) { Icon(Icons.Outlined.Refresh, null, tint = it) }
}

@Composable
internal fun EditButton(
    label: String,
    active: Boolean? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit
) {
    val filled = active == true || primary
    val targetBg = when {
        primary -> Style.AccentSuccess
        active == true -> Style.AccentPrimary
        else -> Color.Transparent
    }
    val background by animateColorAsState(
        targetBg,
        tween(MiltonMotion.MicroDurationMs, easing = MiltonMotion.StandardEasing),
        label = "Edit button"
    )
    val tint by animateColorAsState(
        if (filled) Style.OnAccent else Style.TextPrimary,
        tween(MiltonMotion.MicroDurationMs, easing = MiltonMotion.StandardEasing),
        label = "Edit icon"
    )
    Box(
        modifier.size(42.dp).clip(RoundedCornerShape(Style.RadiusControl)).background(background)
            .semantics {
                contentDescription = label
                if (active != null) selected = active
            }.clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { icon(tint) }
}
