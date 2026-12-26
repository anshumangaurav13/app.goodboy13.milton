package app.goodboy13.milton.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.goodboy13.milton.ui.components.SectionMicroLabel
import app.goodboy13.milton.ui.components.detentClickable
import app.goodboy13.milton.ui.components.thinAutoHideScrollbar
import app.goodboy13.milton.ui.theme.MiltonPopoverSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens

data class ShortcutItem(
    val keys: List<String>,
    val description: String
)

data class ShortcutCategory(
    val title: String,
    val color: Color,
    val items: List<ShortcutItem>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyboardShortcutsDialog(
    onDismissRequest: () -> Unit
) {
    val categories = listOf(
        ShortcutCategory(
            title = "Touch gestures",
            color = MiltonUiTokens.TextMuted,
            items = listOf(
                ShortcutItem(listOf("1-Finger Drag"), "Pan canvas"),
                ShortcutItem(listOf("2-Finger Pinch / Twist"), "Zoom & rotate canvas"),
                ShortcutItem(listOf("Tap active tool"), "Open brush settings"),
                ShortcutItem(listOf("Tap / Drag rail grip"), "Swap docked rail side"),
                ShortcutItem(listOf("Hold color"), "Eyedropper"),
                ShortcutItem(listOf("2-Finger Tap"), "Undo"),
                ShortcutItem(listOf("3-Finger Tap"), "Redo"),
                ShortcutItem(listOf("Tap / Hold Zoom"), "Cycle 50% / 100% · Hold to lock"),
                ShortcutItem(listOf("Tap / Hold Rotate"), "Cycle 0°/90°/180°/270° · Hold to lock")
            )
        ),
        ShortcutCategory(
            title = "Spring-loaded modifiers",
            color = MiltonUiTokens.AccentPrimaryText,
            items = listOf(
                ShortcutItem(listOf("Space", "+", "Drag"), "Pan canvas"),
                ShortcutItem(listOf("Ctrl", "+", "Space", "+", "Drag"), "Scrubby Zoom"),
                ShortcutItem(listOf("R", "+", "Drag"), "Rotate canvas around center"),
                ShortcutItem(listOf("Ctrl", "+", "Alt", "+", "Drag"), "Live brush size resize"),
                ShortcutItem(listOf("Alt", "+", "Tap / Drag"), "Temporary Eyedropper")
            )
        ),
        ShortcutCategory(
            title = "Viewport & canvas",
            color = MiltonUiTokens.AccentPrimaryText,
            items = listOf(
                ShortcutItem(listOf("M"), "Flip canvas horizontally"),
                ShortcutItem(listOf("Ctrl", "+", "0"), "Reset full canvas view"),
                ShortcutItem(listOf("Ctrl", "+", "1"), "Cycle zoom 50% / 100% (in place)"),
                ShortcutItem(listOf("Shift", "+", "R"), "Reset rotation to 0° (in place)"),
                ShortcutItem(listOf("Tab"), "Toggle Zen / Fullscreen mode")
            )
        ),
        ShortcutCategory(
            title = "Tools & active modes",
            color = MiltonUiTokens.AccentSurface,
            items = listOf(
                ShortcutItem(listOf("B"), "Paint tool"),
                ShortcutItem(listOf("E"), "Toggle Eraser"),
                ShortcutItem(listOf("I"), "Toggle Eyedropper"),
                ShortcutItem(listOf("L"), "Lasso Selection & Transform"),
                ShortcutItem(listOf("Q"), "Liquify tool"),
                ShortcutItem(listOf("Enter"), "Apply Transform / Liquify"),
                ShortcutItem(listOf("Esc"), "Cancel Transform / Liquify / Eyedropper")
            )
        ),
        ShortcutCategory(
            title = "Brush parameters & color",
            color = MiltonUiTokens.AccentCoverageText,
            items = listOf(
                ShortcutItem(listOf("[", "]"), "Decrease / Increase brush size"),
                ShortcutItem(listOf("1", "–", "0"), "Set opacity in 10% steps"),
                ShortcutItem(listOf("X"), "Swap with previous recent color"),
                ShortcutItem(listOf("D"), "Reset color to default dark graphite")
            )
        ),
        ShortcutCategory(
            title = "Document, history & layers",
            color = MiltonUiTokens.AccentDynamics,
            items = listOf(
                ShortcutItem(listOf("Ctrl", "+", "Z"), "Undo"),
                ShortcutItem(listOf("Ctrl", "+", "Shift", "+", "Z"), "Redo (or Ctrl + Y)"),
                ShortcutItem(listOf("Ctrl", "+", "S"), "Save project to library"),
                ShortcutItem(listOf("Ctrl", "+", "Shift", "+", "N"), "Add new layer above active"),
                ShortcutItem(listOf("Del", "/", "Ctrl", "+", "Del"), "Clear active layer"),
                ShortcutItem(listOf("PgUp", "/", "Ctrl", "+", "]"), "Select layer above"),
                ShortcutItem(listOf("PgDn", "/", "Ctrl", "+", "["), "Select layer below")
            )
        )
    )

    val scrollState = rememberScrollState()
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        MiltonPopoverSurface(
            modifier = Modifier
                .widthIn(min = 360.dp, max = 560.dp)
                .heightIn(max = 580.dp)
                .padding(MiltonUiTokens.SpaceMd),
            shape = RoundedCornerShape(MiltonUiTokens.RadiusOuter),
            color = MiltonUiTokens.Surface1,
            borderColor = MiltonUiTokens.Hairline,
            elevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = MiltonUiTokens.SpaceLg, end = MiltonUiTokens.PadContainer, top = MiltonUiTokens.PadContainer, bottom = MiltonUiTokens.PadContainer),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Shortcuts & Gestures",
                        fontFamily = MiltonUiTokens.HeadingFontFamily,
                        color = MiltonUiTokens.TextPrimary,
                        fontSize = MiltonUiTokens.TypeHeadline,
                        fontWeight = FontWeight.SemiBold
                    )
                    Box(
                        modifier = Modifier
                            .size(MiltonUiTokens.TouchTargetMin)
                            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                            .detentClickable(onClick = onDismissRequest),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close",
                            tint = MiltonUiTokens.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(color = MiltonUiTokens.Hairline, thickness = 1.dp)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .thinAutoHideScrollbar(scrollState)
                        .verticalScroll(scrollState)
                        .padding(MiltonUiTokens.SpaceMd),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    categories.forEach { category ->
                        Column {
                            SectionMicroLabel(
                                text = category.title,
                                color = category.color,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )

                            category.items.forEachIndexed { idx, item ->
                                val zebraBg = if (idx % 2 == 1) MiltonUiTokens.Surface2 else Color.Transparent
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                                        .background(zebraBg)
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = item.description,
                                        color = MiltonUiTokens.TextSecondary,
                                        fontSize = MiltonUiTokens.TypeLabel,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 10.dp)
                                    )

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        item.keys.forEach { k ->
                                            if (k == "+" || k == "–" || k == "or" || k == "/") {
                                                Text(
                                                    text = k,
                                                    fontFamily = MiltonUiTokens.MonoFontFamily,
                                                    color = MiltonUiTokens.TextMuted,
                                                    fontSize = 10.sp,
                                                    modifier = Modifier.padding(horizontal = 1.dp)
                                                )
                                            } else {
                                                KeyBadge(k)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyBadge(keyText: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(MiltonUiTokens.Surface3)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = keyText,
            fontFamily = MiltonUiTokens.MonoFontFamily,
            color = MiltonUiTokens.TextPrimary,
            fontSize = MiltonUiTokens.TypeMicro,
            fontWeight = FontWeight.Medium,
            style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
        )
    }
}
