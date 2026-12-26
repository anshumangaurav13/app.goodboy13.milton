package app.goodboy13.milton.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.ui.theme.MiltonMotion
import app.goodboy13.milton.ui.theme.MiltonUiTokens

/**
 * Small uppercase muted semibold micro-label with wide tracking for captions and section headers.
 */
@Composable
fun SectionMicroLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text.uppercase(),
        fontSize = MiltonUiTokens.TypeMicro,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        color = MiltonUiTokens.TextMuted,
        maxLines = 1,
        modifier = modifier
    )
}

/**
 * Compact monochrome-inversion pill toggle switch (sharp containers vs. pill toggles/thumbs).
 */
@Composable
fun InstrumentToggleSwitch(
    checked: Boolean,
    modifier: Modifier = Modifier
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) MiltonUiTokens.SelectionFill else MiltonUiTokens.SurfaceInset,
        animationSpec = tween(MiltonMotion.MicroDurationMs, easing = MiltonMotion.StandardEasing),
        label = "ToggleTrack"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) MiltonUiTokens.SelectionFill else MiltonUiTokens.BorderDefault,
        animationSpec = tween(MiltonMotion.MicroDurationMs, easing = MiltonMotion.StandardEasing),
        label = "ToggleBorder"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextMuted,
        animationSpec = tween(MiltonMotion.MicroDurationMs, easing = MiltonMotion.StandardEasing),
        label = "ToggleThumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 12.dp else 2.dp,
        animationSpec = tween(MiltonMotion.MicroDurationMs, easing = MiltonMotion.StandardEasing),
        label = "ToggleThumbOffset"
    )

    Box(
        modifier = modifier
            .width(26.dp)
            .height(16.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(1.dp, borderColor, CircleShape),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(12.dp)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}
