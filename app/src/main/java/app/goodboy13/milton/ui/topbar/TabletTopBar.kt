package app.goodboy13.milton.ui.topbar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.ui.components.FlipCanvasIcon
import app.goodboy13.milton.ui.theme.DockedCorner
import app.goodboy13.milton.ui.theme.MiltonDockedSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.roundToInt

/**
 * Top-right docked bar holding history, canvas flip, zoom/rotation tap-cycle & hold-lock pills,
 * layers toggle, and fullscreen zen toggle.
 *
 * - Tap Zoom pill: cycles [50%, 100%] around visible center (without translating to origin).
 * - Hold Zoom pill: toggles zoom lock.
 * - Tap Rotation pill: cycles [0°, 90°, 180°, 270°] around visible center (without translating to origin).
 * - Hold Rotation pill: toggles rotation lock.
 */
@Composable
fun TabletTopBar(
    canUndo: Boolean,
    onUndo: () -> Unit,
    canRedo: Boolean,
    onRedo: () -> Unit,
    isCanvasFlipped: Boolean = false,
    onToggleFlipCanvas: () -> Unit = {},
    zoomLevel: Float,
    isZoomLocked: Boolean,
    onToggleZoom50or100: () -> Unit = {},
    onToggleZoomLock: () -> Unit,
    rotationDegrees: Float,
    isRotationLocked: Boolean,
    onCycleRotation90: () -> Unit = {},
    onToggleRotationLock: () -> Unit,
    isLayersOpen: Boolean,
    onToggleLayers: () -> Unit,
    onToggleZenMode: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val topBarShape = RoundedCornerShape(
        topStart = 0.dp,
        topEnd = 0.dp,
        bottomStart = MiltonUiTokens.RadiusDock,
        bottomEnd = 0.dp
    )

    MiltonDockedSurface(
        corner = DockedCorner.TOP_RIGHT,
        shape = topBarShape
    ) {
        Row(
            modifier = Modifier
                .height(MiltonUiTokens.DockHeight)
                .padding(horizontal = MiltonUiTokens.SpaceXs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MiltonUiTokens.SpaceXxs)
        ) {
            IconButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo",
                    tint = if (canUndo) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextDisabled,
                    modifier = Modifier.size(MiltonUiTokens.IconMd)
                )
            }

            IconButton(
                onClick = onRedo,
                enabled = canRedo,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "Redo",
                    tint = if (canRedo) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextDisabled,
                    modifier = Modifier.size(MiltonUiTokens.IconMd)
                )
            }

            IconButton(
                onClick = onToggleFlipCanvas,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (isCanvasFlipped) MiltonUiTokens.AccentPrimaryContainer
                        else Color.Transparent
                    )
            ) {
                FlipCanvasIcon(
                    tint = if (isCanvasFlipped) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                    modifier = Modifier.size(MiltonUiTokens.IconMd)
                )
            }

            VerticalDivider(
                color = MiltonUiTokens.DividerSubtle,
                thickness = 1.dp,
                modifier = Modifier
                    .height(18.dp)
                    .padding(horizontal = MiltonUiTokens.SpaceXs)
            )

            // Zoom Pill: Tap cycles [50%, 100%], Hold toggles Lock
            val zoomPct = (zoomLevel * 100f).roundToInt()
            ViewportCycleLockPill(
                label = "$zoomPct%",
                isLocked = isZoomLocked,
                unlockedIcon = Icons.Default.ZoomIn,
                contentDescription = "Zoom $zoomPct percent. Tap to cycle 50% and 100%, hold to ${if (isZoomLocked) "unlock" else "lock"}",
                onTapCycle = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleZoom50or100()
                },
                onHoldToggleLock = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleZoomLock()
                }
            )

            // Rotation Pill: Tap cycles [0°, 90°, 180°, 270°], Hold toggles Lock
            val rotDeg = (rotationDegrees.roundToInt() % 360).let { if (it < 0) it + 360 else it }
            ViewportCycleLockPill(
                label = "$rotDeg°",
                isLocked = isRotationLocked,
                unlockedIcon = Icons.Default.ScreenRotation,
                contentDescription = "Rotation $rotDeg degrees. Tap to cycle 0, 90, 180, 270, hold to ${if (isRotationLocked) "unlock" else "lock"}",
                onTapCycle = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCycleRotation90()
                },
                onHoldToggleLock = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleRotationLock()
                }
            )

            VerticalDivider(
                color = MiltonUiTokens.DividerSubtle,
                thickness = 1.dp,
                modifier = Modifier
                    .height(18.dp)
                    .padding(horizontal = MiltonUiTokens.SpaceXs)
            )

            IconButton(
                onClick = onToggleLayers,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (isLayersOpen) MiltonUiTokens.AccentPrimaryContainer
                        else Color.Transparent
                    )
            ) {
                Icon(
                    imageVector = Icons.Default.Layers,
                    contentDescription = "Layers",
                    tint = if (isLayersOpen) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                    modifier = Modifier.size(MiltonUiTokens.IconMd)
                )
            }

            IconButton(
                onClick = onToggleZenMode,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Fullscreen,
                    contentDescription = "Enter Zen Mode",
                    tint = MiltonUiTokens.TextSecondary,
                    modifier = Modifier.size(MiltonUiTokens.IconLg)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ViewportCycleLockPill(
    label: String,
    isLocked: Boolean,
    unlockedIcon: ImageVector,
    contentDescription: String,
    onTapCycle: () -> Unit,
    onHoldToggleLock: () -> Unit
) {
    val bgColor = if (isLocked) MiltonUiTokens.AccentCautionContainer else MiltonUiTokens.SurfaceControl
    val borderColor = if (isLocked) MiltonUiTokens.AccentCaution.copy(alpha = 0.65f) else MiltonUiTokens.BorderSubtle
    val contentTint = if (isLocked) MiltonUiTokens.AccentCaution else MiltonUiTokens.TextSecondary

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 32.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .semantics { this.contentDescription = contentDescription }
            .combinedClickable(
                role = Role.Button,
                onClick = onTapCycle,
                onLongClick = onHoldToggleLock
            )
            .padding(horizontal = MiltonUiTokens.SpaceSm, vertical = MiltonUiTokens.SpaceXs),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MiltonUiTokens.SpaceXs)
        ) {
            Icon(
                imageVector = if (isLocked) Icons.Default.Lock else unlockedIcon,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                fontSize = MiltonUiTokens.TypeLabel,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = if (isLocked) MiltonUiTokens.AccentCaution else MiltonUiTokens.TextPrimary
            )
        }
    }
}
