package app.goodboy13.milton.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import app.goodboy13.milton.ui.theme.DockedSurface
import app.goodboy13.milton.ui.theme.MiltonMotion
import app.goodboy13.milton.ui.theme.MiltonUiTokens as Style

/** Flush-docked bottom toolbar for Transform and Liquify edit modes. */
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
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth(),
        enter = fadeIn(tween(MiltonMotion.EnterDurationMs, easing = MiltonMotion.DecelerateEasing)) +
            slideInVertically(tween(MiltonMotion.SpatialEnterMs, easing = MiltonMotion.DetentEasing)) { it / 3 }
    ) {
        DockedSurface(
            color = Style.Surface2,
            borderTop = true,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .padding(Style.PadContainer),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (secondRow && modes != null) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) { modes() }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Row(
                        Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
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
    VerticalDivider(Modifier.padding(horizontal = 6.dp).height(24.dp), thickness = 1.dp, color = Style.Hairline)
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
        tween(MiltonMotion.FastDurationMs, easing = MiltonMotion.DetentEasing),
        label = "EditButtonBg"
    )
    val tint by animateColorAsState(
        if (filled) Style.OnAccent else Style.TextPrimary,
        tween(MiltonMotion.FastDurationMs, easing = MiltonMotion.DetentEasing),
        label = "EditButtonTint"
    )
    Box(
        modifier
            .size(Style.TouchTargetMin)
            .clip(RoundedCornerShape(Style.RadiusInner))
            .background(background)
            .detentClickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                if (active != null) selected = active
            },
        contentAlignment = Alignment.Center
    ) { icon(tint) }
}
