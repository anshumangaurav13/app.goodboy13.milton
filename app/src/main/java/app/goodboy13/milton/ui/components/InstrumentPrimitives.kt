package app.goodboy13.milton.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.ui.theme.MiltonMotion
import app.goodboy13.milton.ui.theme.MiltonPopoverSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Checks Android's animator duration scale so non-essential transforms respect reduced motion.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Tactile Micro-Detent press feedback: scales down to 0.985 on press over 80ms
 * and settles back over 190ms with DetentEasing. Disabled when reduced motion is active.
 */
@Composable
fun Modifier.detentPress(pressed: Boolean): Modifier {
    val reducedMotion = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (!reducedMotion && pressed) MiltonMotion.PressScale else 1f,
        animationSpec = tween(
            durationMillis = if (pressed) MiltonMotion.FastDurationMs else MiltonMotion.BaseDurationMs,
            easing = MiltonMotion.DetentEasing
        ),
        label = "DetentPressScale"
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun Modifier.detentClickable(
    enabled: Boolean = true,
    role: Role? = Role.Button,
    onClick: () -> Unit
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    return this
        .detentPress(pressed && enabled)
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick
        )
}

/**
 * Recessed tonal well input styling with Tonal Halo focus ring (zero heavy outer border at rest).
 */
@Composable
fun Modifier.tonalWellInput(
    focused: Boolean,
    shape: Shape = RoundedCornerShape(MiltonUiTokens.RadiusInner)
): Modifier {
    val bg by animateColorAsState(
        targetValue = if (focused) MiltonUiTokens.Surface0 else MiltonUiTokens.Surface3,
        animationSpec = tween(MiltonMotion.BaseDurationMs, easing = MiltonMotion.DetentEasing),
        label = "TonalWellBg"
    )
    val haloColor by animateColorAsState(
        targetValue = if (focused) MiltonUiTokens.AccentHalo else Color.Transparent,
        animationSpec = tween(MiltonMotion.BaseDurationMs, easing = MiltonMotion.DetentEasing),
        label = "TonalWellHalo"
    )
    return this
        .clip(shape)
        .background(bg)
        .then(if (focused) Modifier.border(2.5.dp, haloColor, shape) else Modifier)
}

/**
 * Uppercase inspector / section label: 12sp, 0.06em tracking, Inter SemiBold.
 */
@Composable
fun SectionMicroLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MiltonUiTokens.TextMuted
) {
    Text(
        text = text.uppercase(),
        fontFamily = MiltonUiTokens.FontFamily,
        fontSize = MiltonUiTokens.TypeSection,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = MiltonUiTokens.LabelTracking,
        color = color,
        maxLines = 1,
        modifier = modifier
    )
}

/**
 * Compact technical mono empty state (no decorative illustrations or filler prose).
 */
@Composable
fun MonoEmptyState(
    telemetry: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = telemetry.uppercase(),
            fontFamily = MiltonUiTokens.MonoFontFamily,
            fontSize = MiltonUiTokens.TypeCaption,
            fontWeight = FontWeight.Medium,
            color = MiltonUiTokens.TextMuted,
            style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                fontFamily = MiltonUiTokens.FontFamily,
                fontSize = MiltonUiTokens.TypeLabel,
                fontWeight = FontWeight.SemiBold,
                color = MiltonUiTokens.AccentPrimaryText,
                modifier = Modifier
                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

/**
 * Inline keyboard shortcut keycap hidden at rest and revealed on hover / focus-visible.
 */
@Composable
fun HoverKeycap(
    keys: String,
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(MiltonMotion.FastDurationMs, easing = MiltonMotion.DetentEasing),
        label = "KeycapReveal"
    )
    if (alpha <= 0.01f) return
    Box(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(MiltonUiTokens.Surface4)
            .padding(horizontal = 5.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = keys,
            fontFamily = MiltonUiTokens.MonoFontFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = MiltonUiTokens.TextSecondary,
            style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
            maxLines = 1
        )
    }
}

/**
 * Compact pill toggle switch aligned to Alabaster & Charcoal tonal ramp.
 */
@Composable
fun InstrumentToggleSwitch(
    checked: Boolean,
    modifier: Modifier = Modifier,
    activeColor: Color = MiltonUiTokens.AccentPrimary
) {
    val reducedMotion = rememberReducedMotion()
    val duration = if (reducedMotion) 0 else MiltonMotion.FastDurationMs
    val trackColor by animateColorAsState(
        targetValue = if (checked) activeColor else MiltonUiTokens.Surface4,
        animationSpec = tween(duration, easing = MiltonMotion.DetentEasing),
        label = "ToggleTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) MiltonUiTokens.OnAccent else MiltonUiTokens.TextSecondary,
        animationSpec = tween(duration, easing = MiltonMotion.DetentEasing),
        label = "ToggleThumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 12.dp else 2.dp,
        animationSpec = tween(if (reducedMotion) 0 else MiltonMotion.BaseDurationMs, easing = MiltonMotion.DetentEasing),
        label = "ToggleThumbOffset"
    )

    Box(
        modifier = modifier
            .width(26.dp)
            .height(16.dp)
            .clip(CircleShape)
            .background(trackColor),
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

/**
 * 450ms Hold-to-Sweep destructive button.
 * Holding pointer-down (or Space/Enter) sweeps a semantic danger fill across the control over 450ms;
 * releasing early cancels cleanly; completing fires [onConfirm] exactly once with haptic confirmation.
 */
@Composable
fun HoldToSweepButton(
    idleLabel: String,
    holdingLabel: String = "Keep holding…",
    enabled: Boolean = true,
    height: Dp = MiltonUiTokens.TouchTargetMin,
    horizontalPadding: Dp = 12.dp,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable (Color) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestOnConfirm by rememberUpdatedState(onConfirm)
    val progress = remember { Animatable(0f) }
    var holding by remember { mutableStateOf(false) }
    var confirmedInPress by remember { mutableStateOf(false) }

    fun beginHold() {
        if (!enabled || holding) return
        holding = true
        confirmedInPress = false
        scope.launch {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = MiltonMotion.HoldSweepMs,
                    easing = LinearEasing
                )
            )
            if (holding && !confirmedInPress) {
                confirmedInPress = true
                holding = false
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                progress.snapTo(0f)
                latestOnConfirm()
            }
        }
    }

    fun cancelHold() {
        if (!holding && progress.value == 0f) return
        holding = false
        scope.launch {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = MiltonMotion.FastDurationMs,
                    easing = MiltonMotion.DecelerateEasing
                )
            )
        }
    }

    val fg = if (enabled) MiltonUiTokens.AccentDestructive else MiltonUiTokens.TextDisabled
    val bg = MiltonUiTokens.Surface3
    val sweepColor = MiltonUiTokens.AccentDestructiveContainer

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = height)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(bg)
            .detentPress(holding && enabled)
            .semantics {
                role = Role.Button
                contentDescription = idleLabel
            }
            .onKeyEvent { event ->
                if (!enabled) return@onKeyEvent false
                if (event.key == Key.Spacebar || event.key == Key.Enter) {
                    when (event.type) {
                        KeyEventType.KeyDown -> { beginHold(); true }
                        KeyEventType.KeyUp -> { cancelHold(); true }
                        else -> false
                    }
                } else false
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    beginHold()
                    val up = waitForUpOrCancellation()
                    up?.consume()
                    cancelHold()
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        // Progress sweep fill (left -> right)
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = progress.value.coerceIn(0f, 1f)
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                }
                .background(sweepColor)
        )
        // Thin leading indicator along bottom edge for unmistakable hold progress
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(2.dp)
                .graphicsLayer {
                    scaleX = progress.value.coerceIn(0f, 1f)
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                }
                .background(fg)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leadingIcon != null) {
                leadingIcon(fg)
            }
            Text(
                text = if (holding) holdingLabel else idleLabel,
                fontFamily = MiltonUiTokens.FontFamily,
                fontSize = MiltonUiTokens.TypeLabel,
                fontWeight = FontWeight.Medium,
                color = fg,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            if (!holding && enabled) {
                Text(
                    text = "HOLD",
                    fontFamily = MiltonUiTokens.MonoFontFamily,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = fg.copy(alpha = 0.72f)
                )
            }
        }
    }
}

/**
 * Auto-hiding thin scrollbar (4dp wide) that reveals muted thumb contrast while scrolling.
 */
@Composable
fun Modifier.thinAutoHideScrollbar(
    state: ScrollState,
    width: Dp = 4.dp
): Modifier {
    val thumbColor = MiltonUiTokens.Surface4
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(state.isScrollInProgress) {
        if (state.isScrollInProgress) {
            show = true
        } else if (show) {
            delay(750L)
            show = false
        }
    }
    val alpha by animateFloatAsState(
        targetValue = if (show && state.maxValue > 0) 1f else 0f,
        animationSpec = tween(if (show) MiltonMotion.FastDurationMs else MiltonMotion.BaseDurationMs),
        label = "ScrollbarAlpha"
    )
    return drawWithContent {
        drawContent()
        if (alpha <= 0.01f || state.maxValue <= 0) return@drawWithContent
        val viewH = size.height
        val totalH = viewH + state.maxValue
        val thumbH = ((viewH / totalH) * viewH).coerceIn(24.dp.toPx(), viewH)
        val frac = (state.value.toFloat() / state.maxValue.toFloat()).coerceIn(0f, 1f)
        val top = frac * (viewH - thumbH)
        val wPx = width.toPx()
        drawRoundRect(
            color = thumbColor.copy(alpha = alpha),
            topLeft = Offset(size.width - wPx - 2.dp.toPx(), top),
            size = Size(wPx, thumbH),
            cornerRadius = CornerRadius(wPx * 0.5f, wPx * 0.5f)
        )
    }
}

/**
 * Bottom-center floating pill toast message anchored over the workspace with hairline + micro-lift.
 */
data class StudioToastMessage(
    val id: Long,
    val text: String,
    val isError: Boolean = false
)

@Composable
fun StudioToastPill(
    message: StudioToastMessage?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(MiltonMotion.BaseDurationMs, easing = MiltonMotion.DetentEasing)) +
            slideInVertically(tween(MiltonMotion.BaseDurationMs, easing = MiltonMotion.DetentEasing)) { it / 2 },
        exit = fadeOut(tween(MiltonMotion.FastDurationMs, easing = MiltonMotion.AccelerateEasing)) +
            slideOutVertically(tween(MiltonMotion.FastDurationMs, easing = MiltonMotion.AccelerateEasing)) { it / 2 },
        modifier = modifier
    ) {
        if (message != null) {
            MiltonPopoverSurface(
                shape = CircleShape,
                color = MiltonUiTokens.Surface1,
                borderColor = if (message.isError) MiltonUiTokens.AccentDestructive else MiltonUiTokens.Hairline,
                elevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (message.isError) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MiltonUiTokens.AccentDestructive)
                        )
                    }
                    Text(
                        text = message.text.uppercase(),
                        fontFamily = MiltonUiTokens.MonoFontFamily,
                        fontSize = MiltonUiTokens.TypeCaption,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.4.sp,
                        color = if (message.isError) MiltonUiTokens.AccentDestructive else MiltonUiTokens.TextPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
