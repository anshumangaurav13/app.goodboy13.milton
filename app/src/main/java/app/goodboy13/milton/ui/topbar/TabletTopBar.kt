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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.ui.state.ViewportActions
import app.goodboy13.milton.ui.state.ViewportUiState
import app.goodboy13.milton.ui.theme.FloatingSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens as Style
import kotlin.math.roundToInt

@Composable
private fun Divider() = VerticalDivider(Modifier.height(21.dp), color = Style.DividerSubtle)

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
    onEyedropper: () -> Unit
) {
    FloatingSurface {
        Row(
            Modifier.height(Style.DockHeight).padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(actions.onUndo, Modifier.size(44.dp), enabled = view.canUndo) {
                Icon(Icons.AutoMirrored.Outlined.Undo, "Undo", tint = if (view.canUndo) Style.TextPrimary else Style.TextDisabled)
            }
            IconButton(actions.onRedo, Modifier.size(44.dp), enabled = view.canRedo) {
                Icon(Icons.AutoMirrored.Outlined.Redo, "Redo", tint = if (view.canRedo) Style.TextPrimary else Style.TextDisabled)
            }
            Divider()
            IconButton(actions.onToggleFlipCanvas, Modifier.size(44.dp)) {
                Icon(Icons.Outlined.Flip, "Flip canvas", tint = if (view.isCanvasFlipped) Style.AccentPrimary else Style.TextPrimary)
            }
            IconButton(onToggleLayers, Modifier.size(44.dp)) {
                Icon(Icons.Outlined.Layers, "Layers", tint = if (isLayersOpen) Style.AccentPrimary else Style.TextPrimary)
            }
            IconButton({ actions.onToggleZenMode(true) }, Modifier.size(44.dp)) {
                Icon(Icons.Outlined.Fullscreen, "Zen mode", tint = Style.TextPrimary)
            }
            val haptic = LocalHapticFeedback.current
            Box(
                modifier = Modifier.size(44.dp).clip(CircleShape)
                    .semantics { contentDescription = "Brush color" }
                    .combinedClickable(
                        role = Role.Button, onClick = onPickColor, onLongClickLabel = "Eyedropper",
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onEyedropper()
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(29.dp).background(Color(colorRgb), CircleShape)
                    .border(1.dp, Style.BorderStrong, CircleShape))
                if (recentColor != null) {
                    Box(Modifier.offset(10.dp, 10.dp).size(13.dp).background(Color(recentColor), CircleShape)
                        .border(2.dp, Style.SurfaceDock, CircleShape))
                }
                if (eyedropper) {
                    Icon(Icons.Outlined.Colorize, "Sampling color", Modifier.size(30.dp)
                        .background(Style.AccentPrimaryContainer, CircleShape).padding(5.dp), tint = Style.AccentPrimary)
                }
            }
        }
    }
}

@Composable
fun ViewportControls(view: ViewportUiState, actions: ViewportActions) {
    FloatingSurface(radius = 24.dp) {
        Row(Modifier.height(44.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CycleValue("Zoom", "${(view.zoomLevel * 100f).roundToInt()}%", view.isZoomLocked,
                actions.onToggleZoom50or100, actions.onToggleZoomLock)
            Divider()
            CycleValue("Rotation", "${view.rotationDegrees.roundToInt().mod(360)}°", view.isRotationLocked,
                actions.onCycleRotation90, actions.onToggleRotationLock)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CycleValue(name: String, label: String, locked: Boolean, cycle: () -> Unit, toggle: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val tint = if (locked) Style.AccentPrimary else Style.TextPrimary
    Row(
        modifier = Modifier.widthIn(min = 62.dp).fillMaxHeight().clip(RoundedCornerShape(20.dp))
            .semantics { contentDescription = "$name $label" }
            .combinedClickable(
                role = Role.Button, onClick = cycle, onLongClickLabel = if (locked) "Unlock" else "Lock",
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    toggle()
                }
            ).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (locked) Icon(Icons.Outlined.Lock, "Locked", Modifier.size(15.dp), tint = tint)
        Text(label, color = tint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}
