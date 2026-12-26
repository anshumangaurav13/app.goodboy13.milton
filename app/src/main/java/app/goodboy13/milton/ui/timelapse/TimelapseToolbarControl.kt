package app.goodboy13.milton.ui.timelapse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import app.goodboy13.milton.core.timelapse.TimelapseState
import app.goodboy13.milton.core.timelapse.activeCaptureRect
import app.goodboy13.milton.core.timelapse.recordedDiskBytes
import app.goodboy13.milton.core.timelapse.recordedFrameCount
import app.goodboy13.milton.ui.theme.MiltonPopoverSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import app.goodboy13.milton.ui.components.HoldToSweepButton
import app.goodboy13.milton.ui.components.InstrumentToggleSwitch
import app.goodboy13.milton.ui.components.SectionMicroLabel
import app.goodboy13.milton.ui.components.detentClickable
import java.util.Locale

/**
 * Top-right toolbar icon and anchored popover menu for timelapse controls.
 * Displays state visually (idle, recording dot, paused dot, stopped frames ready, export progress).
 */
@Composable
fun TimelapseToolbarControl(
    state: TimelapseState,
    showBorder: Boolean,
    surfaceWidthPx: Int = Int.MAX_VALUE,
    surfaceHeightPx: Int = Int.MAX_VALUE,
    onToggleShowBorder: () -> Unit,
    onToggleAdjustArea: () -> Unit,
    onBeginMoveArea: () -> Unit = {},
    onConfirmMoveArea: () -> Unit = {},
    onCancelMoveArea: () -> Unit = {},
    onRequestStartDialog: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onRequestExportDialog: () -> Unit,
    onRequestClearDialog: () -> Unit,
    onCancelExport: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val popupOffsetYPx = with(density) { (MiltonUiTokens.DockHeight + 4.dp).roundToPx() }

    val badgeColor: Color? = when (state) {
        is TimelapseState.Recording -> MiltonUiTokens.AccentDestructive
        is TimelapseState.Paused -> MiltonUiTokens.AccentCaution
        is TimelapseState.Stopped -> MiltonUiTokens.AccentSuccess
        is TimelapseState.MovingArea -> MiltonUiTokens.AccentPrimary
        else -> null
    }

    Box {
        Box(
            modifier = Modifier
                .size(MiltonUiTokens.TouchTargetMin)
                .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                .background(if (expanded) MiltonUiTokens.SelectionFill else Color.Transparent)
                .detentClickable { expanded = !expanded },
            contentAlignment = Alignment.Center
        ) {
            when (state) {
                is TimelapseState.Exporting -> {
                    val progress = if (state.totalFrames > 0) {
                        (state.currentFrame.toFloat() / state.totalFrames.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    CircularProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = if (expanded) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.AccentPrimary,
                        trackColor = if (expanded) MiltonUiTokens.OnSelectionFill.copy(alpha = 0.25f) else MiltonUiTokens.BorderSubtle
                    )
                }
                else -> {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Videocam,
                            contentDescription = "Timelapse",
                            tint = if (expanded) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextPrimary,
                            modifier = Modifier.size(19.dp)
                        )
                        if (badgeColor != null) {
                            Box(
                                modifier = Modifier
                                    .offset(x = 7.dp, y = (-6).dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(badgeColor)
                                    .border(1.dp, if (expanded) MiltonUiTokens.SelectionFill else MiltonUiTokens.SurfaceDock, CircleShape)
                            )
                        }
                    }
                }
            }
        }

        if (expanded) {
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(0, popupOffsetYPx),
                properties = PopupProperties(focusable = true),
                onDismissRequest = { expanded = false }
            ) {
                MiltonPopoverSurface(
                    shape = RoundedCornerShape(MiltonUiTokens.RadiusOuter),
                    modifier = Modifier.width(236.dp)
                ) {
                    Column(modifier = Modifier.padding(MiltonUiTokens.PadContainer)) {
                        val statusLabel = when (state) {
                            is TimelapseState.Off -> "Off"
                            is TimelapseState.IdleEmpty -> if (state.isAdjustingArea) "Adjusting Area" else "Not Started"
                            is TimelapseState.Recording -> "Recording"
                            is TimelapseState.Paused -> state.reason.label
                            is TimelapseState.Stopped -> "Stopped"
                            is TimelapseState.MovingArea -> "Moving Frame"
                            is TimelapseState.Exporting -> "Exporting ${state.currentFrame}/${state.totalFrames}"
                        }
                        val statusColor = when (state) {
                            is TimelapseState.Recording -> MiltonUiTokens.AccentDestructive
                            is TimelapseState.Paused -> MiltonUiTokens.AccentCaution
                            is TimelapseState.Stopped -> MiltonUiTokens.AccentSuccess
                            is TimelapseState.MovingArea, is TimelapseState.Exporting -> MiltonUiTokens.AccentPrimary
                            else -> MiltonUiTokens.TextMuted
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            SectionMicroLabel("Timelapse")
                            Text(
                                text = statusLabel.uppercase(),
                                fontFamily = MiltonUiTokens.MonoFontFamily,
                                color = statusColor,
                                fontSize = MiltonUiTokens.TypeMicro,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
                            )
                        }

                        val rect = state.activeCaptureRect
                        val frameCount = state.recordedFrameCount
                        val diskBytes = state.recordedDiskBytes
                        if (rect != null) {
                            val statsLine = if (frameCount > 0) {
                                "${rect.width}×${rect.height} · $frameCount fr · ${formatBytesCompact(diskBytes)}"
                            } else {
                                "${rect.width}×${rect.height} px"
                            }
                            Text(
                                text = statsLine,
                                fontFamily = MiltonUiTokens.MonoFontFamily,
                                color = MiltonUiTokens.TextSecondary,
                                fontSize = MiltonUiTokens.TypeMicro,
                                style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                            )
                        }

                        if (state is TimelapseState.Exporting) {
                            Spacer(modifier = Modifier.height(6.dp))
                            val progress = if (state.totalFrames > 0) {
                                (state.currentFrame.toFloat() / state.totalFrames.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp)
                                    .height(3.dp)
                                    .clip(CircleShape),
                                color = MiltonUiTokens.AccentPrimary,
                                trackColor = MiltonUiTokens.BorderSubtle
                            )
                        }

                        HorizontalDivider(
                            color = MiltonUiTokens.DividerSubtle,
                            thickness = 1.dp,
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp)
                        )

                        when (state) {
                            is TimelapseState.IdleEmpty -> {
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.CropFree,
                                    tint = if (state.isAdjustingArea) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                                    label = if (state.isAdjustingArea) "Done Adjusting" else "Set Capture Area",
                                    onClick = {
                                        expanded = false
                                        onToggleAdjustArea()
                                    }
                                )
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.FiberManualRecord,
                                    tint = MiltonUiTokens.AccentDestructive,
                                    label = "Start",
                                    onClick = {
                                        expanded = false
                                        onRequestStartDialog()
                                    }
                                )
                            }
                            is TimelapseState.Recording -> {
                                val canMove = state.captureRect.width <= surfaceWidthPx && state.captureRect.height <= surfaceHeightPx
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.Pause,
                                    tint = MiltonUiTokens.AccentCaution,
                                    label = "Pause",
                                    onClick = {
                                        expanded = false
                                        onPause()
                                    }
                                )
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.OpenWith,
                                    tint = MiltonUiTokens.TextSecondary,
                                    label = "Move Frame",
                                    enabled = canMove,
                                    onClick = {
                                        expanded = false
                                        onBeginMoveArea()
                                    }
                                )
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.Stop,
                                    tint = MiltonUiTokens.TextSecondary,
                                    label = "Stop",
                                    onClick = {
                                        expanded = false
                                        onStop()
                                    }
                                )
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.FileDownload,
                                    tint = MiltonUiTokens.AccentPrimary,
                                    label = "Export MP4",
                                    enabled = frameCount > 0,
                                    onClick = {
                                        expanded = false
                                        onRequestExportDialog()
                                    }
                                )
                                BorderVisibilityRow(showBorder, onToggleShowBorder)
                            }
                            is TimelapseState.Paused -> {
                                val canMove = state.captureRect.width <= surfaceWidthPx && state.captureRect.height <= surfaceHeightPx
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.PlayArrow,
                                    tint = MiltonUiTokens.AccentSuccess,
                                    label = "Resume",
                                    enabled = canMove,
                                    onClick = {
                                        expanded = false
                                        onResume()
                                    }
                                )
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.OpenWith,
                                    tint = MiltonUiTokens.TextSecondary,
                                    label = "Move Frame",
                                    enabled = canMove,
                                    onClick = {
                                        expanded = false
                                        onBeginMoveArea()
                                    }
                                )
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.Stop,
                                    tint = MiltonUiTokens.TextSecondary,
                                    label = "Stop",
                                    onClick = {
                                        expanded = false
                                        onStop()
                                    }
                                )
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.FileDownload,
                                    tint = MiltonUiTokens.AccentPrimary,
                                    label = "Export MP4",
                                    enabled = frameCount > 0,
                                    onClick = {
                                        expanded = false
                                        onRequestExportDialog()
                                    }
                                )
                                BorderVisibilityRow(showBorder, onToggleShowBorder)
                            }
                            is TimelapseState.Stopped -> {
                                val canMove = state.captureRect.width <= surfaceWidthPx && state.captureRect.height <= surfaceHeightPx
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.FileDownload,
                                    tint = MiltonUiTokens.AccentPrimary,
                                    label = "Export MP4",
                                    enabled = frameCount > 0,
                                    onClick = {
                                        expanded = false
                                        onRequestExportDialog()
                                    }
                                )
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.OpenWith,
                                    tint = MiltonUiTokens.TextSecondary,
                                    label = "Move Frame",
                                    enabled = canMove,
                                    onClick = {
                                        expanded = false
                                        onBeginMoveArea()
                                    }
                                )
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.FiberManualRecord,
                                    tint = MiltonUiTokens.AccentDestructive,
                                    label = "Start New",
                                    onClick = {
                                        expanded = false
                                        onRequestStartDialog()
                                    }
                                )
                                Box(modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
                                    HoldToSweepButton(
                                        idleLabel = "Clear Frames",
                                        holdingLabel = "Clearing…",
                                        height = 38.dp,
                                        horizontalPadding = 8.dp,
                                        leadingIcon = { tint ->
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = null,
                                                tint = tint,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        onConfirm = {
                                            expanded = false
                                            onRequestClearDialog()
                                        }
                                    )
                                }
                                BorderVisibilityRow(showBorder, onToggleShowBorder)
                            }
                            is TimelapseState.MovingArea -> {
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.Check,
                                    tint = MiltonUiTokens.AccentPrimary,
                                    label = "Save Position",
                                    onClick = {
                                        expanded = false
                                        onConfirmMoveArea()
                                    }
                                )
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.Close,
                                    tint = MiltonUiTokens.AccentDestructive,
                                    label = "Cancel Move",
                                    onClick = {
                                        expanded = false
                                        onCancelMoveArea()
                                    }
                                )
                            }
                            is TimelapseState.Exporting -> {
                                TimelapseMenuRow(
                                    icon = Icons.Outlined.Close,
                                    tint = MiltonUiTokens.AccentDestructive,
                                    label = "Cancel Export",
                                    onClick = {
                                        expanded = false
                                        onCancelExport()
                                    }
                                )
                            }
                            is TimelapseState.Off -> {}
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelapseMenuRow(
    icon: ImageVector,
    tint: Color,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 36.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) tint else MiltonUiTokens.TextDisabled,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            fontSize = MiltonUiTokens.TypeLabel,
            fontWeight = FontWeight.Medium,
            color = if (enabled) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextDisabled,
            letterSpacing = (-0.1).sp
        )
    }
}

@Composable
private fun BorderVisibilityRow(
    showBorder: Boolean,
    onToggle: () -> Unit
) {
    HorizontalDivider(
        color = MiltonUiTokens.DividerSubtle,
        thickness = 1.dp,
        modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 34.dp)
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Show frame border",
            fontSize = MiltonUiTokens.TypeLabel,
            fontWeight = FontWeight.Medium,
            color = MiltonUiTokens.TextSecondary
        )
        InstrumentToggleSwitch(
            checked = showBorder,
            activeColor = MiltonUiTokens.AccentPrimary
        )
    }
}

internal fun formatBytesCompact(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
