package app.goodboy13.milton.ui.timelapse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.core.timelapse.CaptureRectPx
import app.goodboy13.milton.core.timelapse.TimelapseAspectMode
import app.goodboy13.milton.core.timelapse.TimelapseExportConfig
import app.goodboy13.milton.core.timelapse.TimelapseFrameQuality
import app.goodboy13.milton.core.timelapse.TimelapseMath
import app.goodboy13.milton.core.timelapse.TimelapseResolutionPreset
import app.goodboy13.milton.core.timelapse.TimelapseVideoQuality
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import app.goodboy13.milton.ui.components.SectionMicroLabel

/**
 * Dialog shown when starting a timelapse: selects JPEG frame quality before locking the capture box.
 */
@Composable
fun TimelapseStartDialog(
    captureRect: CaptureRectPx,
    hasExistingFrames: Boolean,
    existingFrameCount: Int,
    onStart: (TimelapseFrameQuality) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedQuality by remember { mutableStateOf(TimelapseFrameQuality.HIGH) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (hasExistingFrames) "Start New Timelapse" else "Start Timelapse",
                fontFamily = MiltonUiTokens.HeadingFontFamily,
                color = MiltonUiTokens.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = MiltonUiTokens.TypeHeadline
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "LOCKED FRAME // ${captureRect.width} × ${captureRect.height} PX",
                    fontFamily = MiltonUiTokens.MonoFontFamily,
                    color = MiltonUiTokens.TextSecondary,
                    fontSize = MiltonUiTokens.TypeMicro,
                    style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
                )
                if (hasExistingFrames) {
                    Text(
                        text = "Replaces $existingFrameCount existing frames for this project.",
                        color = MiltonUiTokens.AccentCoverageText,
                        fontSize = MiltonUiTokens.TypeCaption
                    )
                }

                SectionMicroLabel("Frame quality (JPEG)")

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusOuter))
                        .background(MiltonUiTokens.Surface2)
                        .padding(MiltonUiTokens.PadContainer),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TimelapseFrameQuality.entries.forEach { q ->
                        val selected = selectedQuality == q
                        val est100 = formatBytesCompact(q.estimatedBytesPer100Frames(captureRect))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                                .background(if (selected) MiltonUiTokens.SelectionFill else MiltonUiTokens.Surface3)
                                .clickable { selectedQuality = q }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${q.displayName} (q${q.jpegQuality})",
                                color = if (selected) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextPrimary,
                                fontSize = MiltonUiTokens.TypeLabel,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
                            )
                            Text(
                                text = "~$est100 / 100 fr",
                                fontFamily = MiltonUiTokens.MonoFontFamily,
                                color = if (selected) MiltonUiTokens.OnSelectionFill.copy(alpha = 0.85f) else MiltonUiTokens.TextMuted,
                                fontSize = MiltonUiTokens.TypeMicro,
                                style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onStart(selectedQuality) },
                colors = ButtonDefaults.textButtonColors(contentColor = MiltonUiTokens.AccentDestructive)
            ) {
                Text(if (hasExistingFrames) "Replace & Start" else "Start Recording", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = MiltonUiTokens.TextSecondary)
            ) {
                Text("Cancel")
            }
        },
        containerColor = MiltonUiTokens.SurfaceDialog,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(MiltonUiTokens.RadiusDialog)
    )
}

/**
 * Dialog shown when exporting recorded timelapse frames into an MP4 video.
 */
@Composable
fun TimelapseExportDialog(
    captureRect: CaptureRectPx,
    frameCount: Int,
    onExport: (TimelapseExportConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var config by remember {
        mutableStateOf(
            TimelapseExportConfig(
                customWidth = captureRect.width,
                customHeight = captureRect.height
            )
        )
    }
    var customWText by remember { mutableStateOf(captureRect.width.toString()) }
    var customHText by remember { mutableStateOf(captureRect.height.toString()) }

    val (outW, outH) = TimelapseMath.computeExportDimensions(captureRect, config)
    val schedule = TimelapseMath.computeFrameSchedule(frameCount, config)
    val estDuration = if (frameCount <= 0) 0f else schedule.size.toFloat() / config.fps.coerceAtLeast(1).toFloat()
    val estScheduleCount = schedule.size
    val uniqueSourceCount = remember(schedule) {
        if (schedule.isEmpty()) 0 else {
            var unique = 1
            for (i in 1 until schedule.size) {
                if (schedule[i] != schedule[i - 1]) unique++
            }
            unique
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Export Timelapse",
                fontFamily = MiltonUiTokens.HeadingFontFamily,
                color = MiltonUiTokens.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = MiltonUiTokens.TypeHeadline
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .widthIn(min = 280.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionMicroLabel("Resolution")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        TimelapseResolutionPreset.NATIVE,
                        TimelapseResolutionPreset.P720,
                        TimelapseResolutionPreset.P1080
                    ).forEach { preset ->
                        OptionChip(
                            label = preset.displayName,
                            selected = config.resolutionPreset == preset,
                            onClick = { config = config.copy(resolutionPreset = preset) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        TimelapseResolutionPreset.P1440,
                        TimelapseResolutionPreset.P4K,
                        TimelapseResolutionPreset.CUSTOM
                    ).forEach { preset ->
                        OptionChip(
                            label = preset.displayName,
                            selected = config.resolutionPreset == preset,
                            onClick = { config = config.copy(resolutionPreset = preset) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (config.resolutionPreset == TimelapseResolutionPreset.CUSTOM) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NumericField(
                            label = "W",
                            value = customWText,
                            onValueChange = { txt ->
                                customWText = txt.filter { it.isDigit() }.take(4)
                                customWText.toIntOrNull()?.let { v ->
                                    config = config.copy(customWidth = v)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        NumericField(
                            label = "H",
                            value = customHText,
                            onValueChange = { txt ->
                                customHText = txt.filter { it.isDigit() }.take(4)
                                customHText.toIntOrNull()?.let { v ->
                                    config = config.copy(customHeight = v)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TimelapseAspectMode.entries.forEach { mode ->
                            OptionChip(
                                label = mode.displayName,
                                selected = config.aspectMode == mode,
                                onClick = { config = config.copy(aspectMode = mode) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                SectionMicroLabel("Frame rate (FPS)")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TimelapseExportConfig.FPS_OPTIONS.forEach { fps ->
                        OptionChip(
                            label = "$fps",
                            selected = config.fps == fps,
                            onClick = { config = config.copy(fps = fps) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                SectionMicroLabel("Frame skip")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TimelapseExportConfig.FRAME_SKIP_OPTIONS.forEach { skip ->
                        OptionChip(
                            label = if (skip == 0) "None" else "$skip",
                            selected = config.frameSkip == skip,
                            onClick = { config = config.copy(frameSkip = skip) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                SectionMicroLabel("Target duration")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TimelapseExportConfig.DURATION_OPTIONS.forEach { sec ->
                        OptionChip(
                            label = sec?.let { "${it}s" } ?: "Auto",
                            selected = config.targetDurationSeconds == sec,
                            onClick = { config = config.copy(targetDurationSeconds = sec) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                SectionMicroLabel("Video quality & final hold")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TimelapseVideoQuality.entries.forEach { q ->
                        OptionChip(
                            label = q.displayName,
                            selected = config.videoQuality == q,
                            onClick = { config = config.copy(videoQuality = q) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TimelapseExportConfig.HOLD_OPTIONS.forEach { holdSec ->
                        OptionChip(
                            label = "Hold ${holdSec}s",
                            selected = config.finalHoldSeconds == holdSec,
                            onClick = { config = config.copy(finalHoldSeconds = holdSec) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                HorizontalDivider(color = MiltonUiTokens.Hairline, thickness = 1.dp)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "$outW × $outH · ${config.fps} FPS · $estScheduleCount FR · ${TimelapseMath.formatDuration(estDuration)}",
                        fontFamily = MiltonUiTokens.MonoFontFamily,
                        color = MiltonUiTokens.TextSecondary,
                        fontSize = MiltonUiTokens.TypeMicro,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
                    )
                    val skipLabel = if (config.frameSkip == 0) "NO SKIP" else "SKIP ${config.frameSkip}"
                    val durNote = config.targetDurationSeconds?.let { " · CAP ${it}s" } ?: " · FULL"
                    Text(
                        text = "SRC $uniqueSourceCount/$frameCount FRAMES · $skipLabel$durNote",
                        fontFamily = MiltonUiTokens.MonoFontFamily,
                        color = MiltonUiTokens.TextMuted,
                        fontSize = MiltonUiTokens.TypeMicro,
                        style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onExport(config) },
                colors = ButtonDefaults.textButtonColors(contentColor = MiltonUiTokens.AccentPrimaryText)
            ) {
                Text("Export MP4", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = MiltonUiTokens.TextSecondary)
            ) {
                Text("Cancel")
            }
        },
        containerColor = MiltonUiTokens.SurfaceDialog,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(MiltonUiTokens.RadiusDialog)
    )
}

@Composable
private fun OptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(if (selected) MiltonUiTokens.SelectionFill else MiltonUiTokens.Surface3)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp)
    ) {
        Text(
            text = label,
            fontFamily = MiltonUiTokens.MonoFontFamily,
            color = if (selected) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextPrimary,
            fontSize = MiltonUiTokens.TypeMicro,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            letterSpacing = 0.sp,
            style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
            maxLines = 1
        )
    }
}

@Composable
private fun NumericField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(MiltonUiTokens.Surface3)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            fontFamily = MiltonUiTokens.MonoFontFamily,
            color = MiltonUiTokens.TextMuted,
            fontSize = MiltonUiTokens.TypeMicro,
            fontWeight = FontWeight.SemiBold
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = TextStyle(
                color = MiltonUiTokens.TextPrimary,
                fontSize = MiltonUiTokens.TypeMono,
                fontFamily = MiltonUiTokens.MonoFontFamily,
                fontFeatureSettings = MiltonUiTokens.TabularNums
            ),
            cursorBrush = SolidColor(MiltonUiTokens.AccentPrimary),
            modifier = Modifier.weight(1f)
        )
    }
}
