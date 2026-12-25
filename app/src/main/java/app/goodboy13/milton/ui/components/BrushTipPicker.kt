package app.goodboy13.milton.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
    onTextInputActiveChanged: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Tip · ${current.label}",
            color = MiltonUiTokens.TextSecondary,
            fontSize = MiltonUiTokens.TypeCaption
        )
        BrushTip.entries.chunked(3).forEach { tips ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (tip in tips) {
                    val active = current == tip
                    Surface(
                        modifier = Modifier.weight(1f).height(40.dp).semantics { selected = active },
                        shape = RoundedCornerShape(MiltonUiTokens.RadiusControl),
                        color = if (active) MiltonUiTokens.AccentPrimaryContainer else MiltonUiTokens.SurfaceControl,
                        border = BorderStroke(1.dp, if (active) MiltonUiTokens.AccentPrimary else MiltonUiTokens.BorderSubtle),
                        onClick = { onChange(tip) }
                    ) {
                        Image(
                            bitmap = rememberTipImage(tip, 0.84f),
                            contentDescription = tip.label,
                            colorFilter = ColorFilter.tint(if (active) MiltonUiTokens.AccentPrimarySoft else MiltonUiTokens.TextPrimary),
                            modifier = Modifier.padding(6.dp).rotate(if (active) rotation.degrees else 0f)
                        )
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
                modifier = Modifier.fillMaxWidth().height(36.dp)
                    .toggleable(value = rotation.followStylus, role = Role.Checkbox) {
                        onRotationChange(rotation.copy(followStylus = it))
                    }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Follow stylus", color = MiltonUiTokens.TextSecondary, fontSize = MiltonUiTokens.TypeLabel)
                Checkbox(
                    checked = rotation.followStylus,
                    onCheckedChange = null,
                    colors = CheckboxDefaults.colors(
                        checkedColor = MiltonUiTokens.AccentPrimary,
                        uncheckedColor = MiltonUiTokens.TextMuted
                    )
                )
            }
        }
    }
}
