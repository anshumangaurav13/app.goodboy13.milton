package app.goodboy13.milton.ui.topbar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.ui.state.ViewportActions
import app.goodboy13.milton.ui.state.ViewportUiState
import app.goodboy13.milton.ui.theme.FloatingSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens as Style
import kotlin.math.roundToInt

@Composable
private fun BarDivider() = VerticalDivider(Modifier.height(18.dp).padding(horizontal = 2.dp), color = Style.DividerSubtle)

@Composable
private fun TopBarToggle(
    active: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    val bg = if (active) Style.SelectionFill else Color.Transparent
    val tint = if (active) Style.OnSelectionFill else Style.TextPrimary
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(Style.RadiusControl))
            .background(bg)
    ) {
        Icon(icon, contentDescription, Modifier.size(19.dp), tint = tint)
    }
}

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
    FloatingSurface {
        Row(
            Modifier.height(Style.DockHeight).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (timelapseControl != null) {
                timelapseControl()
                BarDivider()
            }
            IconButton(
                onClick = actions.onUndo,
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(Style.RadiusControl)),
                enabled = view.canUndo
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.Undo,
                    "Undo",
                    Modifier.size(19.dp),
                    tint = if (view.canUndo) Style.TextPrimary else Style.TextDisabled
                )
            }
            IconButton(
                onClick = actions.onRedo,
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(Style.RadiusControl)),
                enabled = view.canRedo
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.Redo,
                    "Redo",
                    Modifier.size(19.dp),
                    tint = if (view.canRedo) Style.TextPrimary else Style.TextDisabled
                )
            }
            BarDivider()
            TopBarToggle(view.isCanvasFlipped, actions.onToggleFlipCanvas, "Flip canvas", Icons.Outlined.Flip)
            TopBarToggle(isLayersOpen, onToggleLayers, "Layers", Icons.Outlined.Layers)
            TopBarToggle(false, { actions.onToggleZenMode(true) }, "Zen mode", Icons.Outlined.Fullscreen)
            val haptic = LocalHapticFeedback.current
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(Style.RadiusControl))
                    .background(if (eyedropper) Style.SelectionFill else Color.Transparent)
                    .semantics { contentDescription = "Brush color" }
                    .combinedClickable(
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
                                .border(1.5.dp, Style.SurfaceDock, CircleShape)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ViewportControls(view: ViewportUiState, actions: ViewportActions) {
    FloatingSurface(radius = Style.RadiusDock) {
        Row(
            Modifier.height(38.dp).padding(horizontal = 3.dp),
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
            VerticalDivider(Modifier.height(16.dp), color = Style.DividerSubtle)
            CycleValue(
                "Rotation",
                "${view.rotationDegrees.roundToInt().mod(360)}°",
                view.isRotationLocked,
                actions.onCycleRotation90,
                actions.onToggleRotationLock
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CycleValue(name: String, label: String, locked: Boolean, cycle: () -> Unit, toggle: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val bg = if (locked) Style.SelectionFill else Color.Transparent
    val tint = if (locked) Style.OnSelectionFill else Style.TextPrimary
    Row(
        modifier = Modifier
            .widthIn(min = 56.dp)
            .fillMaxHeight()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(Style.RadiusControl))
            .background(bg)
            .semantics { contentDescription = "$name $label" }
            .combinedClickable(
                role = Role.Button,
                onClick = cycle,
                onLongClickLabel = if (locked) "Unlock" else "Lock",
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    toggle()
                }
            )
            .padding(horizontal = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (locked) Icon(Icons.Outlined.Lock, "Locked", Modifier.size(12.dp), tint = tint)
        Text(
            label,
            color = tint,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = Style.TabularNums)
        )
    }
}
