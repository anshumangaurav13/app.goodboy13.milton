package app.goodboy13.milton.ui.rail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.ui.components.detentClickable
import app.goodboy13.milton.ui.theme.MiltonUiTokens as Style

@Composable
internal fun RecentColorStrip(colors: List<Int>, current: Int, onPick: (Int) -> Unit) {
    val shape = RoundedCornerShape(Style.RadiusInner)
    for (argb in colors.take(4)) {
        val swatch = Color(argb)
        val label = remember(argb) { "Recent color #%06X".format(argb and 0xFFFFFF) }
        Box(
            Modifier.fillMaxWidth().height(36.dp)
                .semantics {
                    contentDescription = label
                    selected = argb == current
                }
                .detentClickable { onPick(argb) }
                .padding(horizontal = 3.dp, vertical = 2.dp)
                .background(swatch, shape)
                .border(1.dp, Style.BorderStrong, shape),
            contentAlignment = Alignment.Center
        ) {
            if (argb == current) {
                Icon(
                    Icons.Default.Check, null, Modifier.size(16.dp),
                    tint = if (swatch.luminance() > 0.18f) Color.Black else Color.White
                )
            }
        }
    }
}
