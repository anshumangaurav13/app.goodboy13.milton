package app.goodboy13.milton.ui.topbar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.ui.components.FlipCanvasIcon
import app.goodboy13.milton.ui.theme.DockedCorner
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import app.goodboy13.milton.ui.theme.dockedEdgeBorder
import kotlin.math.roundToInt

/**
 * Top-right docked bar holding history, canvas flip, zoom/rotation locks,
 * layers toggle, view reset, and fullscreen zen toggle.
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
    onToggleZoomLock: () -> Unit,
    rotationDegrees: Float,
    isRotationLocked: Boolean,
    onToggleRotationLock: () -> Unit,
    isLayersOpen: Boolean,
    onToggleLayers: () -> Unit,
    onResetCanvas: () -> Unit,
    onToggleZenMode: () -> Unit
) {
    val topBarShape = RoundedCornerShape(
        topStart = 0.dp,
        topEnd = 0.dp,
        bottomStart = MiltonUiTokens.RadiusDock,
        bottomEnd = 0.dp
    )
    Surface(
        modifier = Modifier
            .shadow(elevation = 10.dp, shape = topBarShape)
            .clip(topBarShape)
            .dockedEdgeBorder(DockedCorner.TOP_RIGHT),
        shape = topBarShape,
        color = MiltonUiTokens.SurfaceDock,
        tonalElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo",
                    tint = if (canUndo) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextDisabled,
                    modifier = Modifier.size(16.dp)
                )
            }

            IconButton(
                onClick = onRedo,
                enabled = canRedo,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "Redo",
                    tint = if (canRedo) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextDisabled,
                    modifier = Modifier.size(16.dp)
                )
            }

            IconButton(
                onClick = onToggleFlipCanvas,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(
                        if (isCanvasFlipped) MiltonUiTokens.AccentPrimary.copy(alpha = 0.22f)
                        else Color.Transparent
                    )
            ) {
                FlipCanvasIcon(
                    tint = if (isCanvasFlipped) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }

            VerticalDivider(
                color = MiltonUiTokens.DividerSubtle,
                thickness = 1.dp,
                modifier = Modifier
                    .height(16.dp)
                    .padding(horizontal = 2.dp)
            )

            // Zoom Lock Toggle Button (both viewport locks share AccentCaution consistently)
            val zoomPct = (zoomLevel * 100).roundToInt()
            ViewportLockPill(
                label = "$zoomPct%",
                isLocked = isZoomLocked,
                unlockedIcon = Icons.Default.LockOpen,
                contentDescription = if (isZoomLocked) "Zoom Locked" else "Zoom Unlocked",
                onClick = onToggleZoomLock
            )

            val rotDeg = (rotationDegrees.roundToInt() % 360).let { if (it < 0) it + 360 else it }
            ViewportLockPill(
                label = "$rotDeg°",
                isLocked = isRotationLocked,
                unlockedIcon = Icons.Default.ScreenRotation,
                contentDescription = if (isRotationLocked) "Rotation Locked" else "Rotation Unlocked",
                onClick = onToggleRotationLock
            )

            IconButton(
                onClick = onToggleLayers,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(
                        if (isLayersOpen) MiltonUiTokens.AccentPrimary.copy(alpha = 0.22f)
                        else Color.Transparent
                    )
            ) {
                Icon(
                    imageVector = Icons.Default.Layers,
                    contentDescription = "Layers",
                    tint = if (isLayersOpen) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                    modifier = Modifier.size(17.dp)
                )
            }

            IconButton(
                onClick = onResetCanvas,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CenterFocusStrong,
                    contentDescription = "Reset Canvas View",
                    tint = MiltonUiTokens.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }

            IconButton(
                onClick = onToggleZenMode,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Fullscreen,
                    contentDescription = "Enter Fullscreen",
                    tint = MiltonUiTokens.TextSecondary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun ViewportLockPill(
    label: String,
    isLocked: Boolean,
    unlockedIcon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .clickable(onClick = onClick)
            .background(if (isLocked) MiltonUiTokens.AccentCautionContainer else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (isLocked) MiltonUiTokens.AccentCaution else MiltonUiTokens.BorderSubtle,
                shape = RoundedCornerShape(MiltonUiTokens.RadiusControl)
            )
            .padding(horizontal = 6.dp, vertical = 4.dp),
        color = Color.Transparent
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = if (isLocked) Icons.Default.Lock else unlockedIcon,
                contentDescription = contentDescription,
                tint = if (isLocked) MiltonUiTokens.AccentCaution else MiltonUiTokens.TextMuted,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (isLocked) FontWeight.Bold else FontWeight.Medium,
                color = if (isLocked) MiltonUiTokens.AccentCaution else MiltonUiTokens.TextPrimary
            )
        }
    }
}
