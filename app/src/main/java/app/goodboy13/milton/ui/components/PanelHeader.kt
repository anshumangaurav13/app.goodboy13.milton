package app.goodboy13.milton.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.ui.theme.MiltonUiTokens as Style

@Composable
internal fun PanelHeader(
    title: String,
    onClose: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    detail: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(start = 12.dp, end = Style.PadContainer),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                leading?.invoke()
                Text(
                    title,
                    fontFamily = Style.HeadingFontFamily,
                    fontSize = Style.TypeTitle,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.15).sp,
                    color = Style.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (detail != null) {
                    Text(
                        detail.uppercase(),
                        fontFamily = Style.MonoFontFamily,
                        fontSize = Style.TypeMicro,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.4.sp,
                        color = Style.TextMuted,
                        style = TextStyle(fontFeatureSettings = Style.TabularNums),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            actions()
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(Style.RadiusInner))
            ) {
                Icon(Icons.Outlined.Close, "Close $title", Modifier.size(18.dp), tint = Style.TextSecondary)
            }
        }
        HorizontalDivider(color = Style.Hairline, thickness = 1.dp)
    }
}
