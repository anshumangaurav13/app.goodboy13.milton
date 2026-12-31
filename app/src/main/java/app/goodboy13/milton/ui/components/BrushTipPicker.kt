package app.goodboy13.milton.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.brush.TipMasks
import app.goodboy13.milton.core.brush.TipRotation
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.roundToInt

@Composable
internal fun rememberTipImage(tip: BrushTip, hardness: Float): ImageBitmap {
    val level = (hardness * 100f).roundToInt()
    return remember(tip, level) {
        val size = TipMasks.SIZE
        val pixels = IntArray(size * size) { i ->
            val x = (i % size + 0.5f) * 2f / size - 1f
            val y = (i / size + 0.5f) * 2f / size - 1f
            (TipMasks.coverage(tip, x, y, level / 100f) * 255f).roundToInt() shl 24
        }
        Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}

@Composable
internal fun BrushTipPicker(
    current: BrushTip,
    onChange: (BrushTip) -> Unit,
    rotation: TipRotation,
    onRotationChange: (TipRotation) -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit,
    isExpanded: Boolean = false,
    onToggleExpanded: () -> Unit = {},
    tips: List<BrushTip> = BrushTip.entries
) {
    val accent = MiltonUiTokens.AccentPrimary
    val fg = if (isExpanded) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextPrimary
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                .background(if (isExpanded) accent else MiltonUiTokens.Surface3)
                .detentClickable { onToggleExpanded() }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tip Shape",
                    fontSize = MiltonUiTokens.TypeLabel,
                    fontWeight = FontWeight.Medium,
                    color = if (isExpanded) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextSecondary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Image(
                        bitmap = rememberTipImage(current, 0.84f),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(fg),
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(rotation.degrees)
                    )
                    Text(
                        text = current.label,
                        fontSize = MiltonUiTokens.TypeLabel,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isExpanded) MiltonUiTokens.OnSelectionFill else accent
                    )
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = if (isExpanded) MiltonUiTokens.OnSelectionFill else accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        AnimatedVisibility(visible = isExpanded) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusOuter))
                        .background(MiltonUiTokens.Surface2)
                        .padding(MiltonUiTokens.PadContainer),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    tips.chunked(3).forEach { rowTips ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (tip in rowTips) {
                                val active = current == tip
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                                        .background(if (active) MiltonUiTokens.SelectionFill else MiltonUiTokens.Surface3)
                                        .detentClickable { onChange(tip) }
                                        .semantics { selected = active },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        bitmap = rememberTipImage(tip, 0.84f),
                                        contentDescription = tip.label,
                                        colorFilter = ColorFilter.tint(
                                            if (active) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextPrimary
                                        ),
                                        modifier = Modifier.padding(6.dp).rotate(if (active) rotation.degrees else 0f)
                                    )
                                }
                            }
                            repeat((3 - rowTips.size).coerceAtLeast(0)) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                if (current != BrushTip.ROUND && current != BrushTip.BALLPOINT) {
                    ValueDragControl(
                        label = if (rotation.followStylus) "Tip offset" else "Tip angle",
                        value = rotation.degrees,
                        onValueChange = { onRotationChange(rotation.copy(degrees = it.roundToInt().toFloat())) },
                        valueRange = 0f..360f,
                        unit = "°",
                        displayDecimals = 0,
                        onTextInputActiveChanged = onTextInputActiveChanged
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                            .toggleable(value = rotation.followStylus, role = Role.Switch) {
                                onRotationChange(rotation.copy(followStylus = it))
                            }
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Follow stylus",
                            color = MiltonUiTokens.TextSecondary,
                            fontSize = MiltonUiTokens.TypeLabel,
                            fontWeight = FontWeight.Medium
                        )
                        InstrumentToggleSwitch(
                            checked = rotation.followStylus,
                            activeColor = MiltonUiTokens.AccentSurface
                        )
                    }
                }
            }
        }
    }
}
