package app.goodboy13.milton.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
            title = "1. Touch Gestures & Pills",
            color = MiltonUiTokens.AccentPrimarySoft,
            items = listOf(
                ShortcutItem(listOf("1-Finger Drag"), "Pan canvas"),
                ShortcutItem(listOf("2-Finger Pinch / Twist"), "Zoom & rotate canvas"),
                ShortcutItem(listOf("Tap active tool"), "Open full settings"),
                ShortcutItem(listOf("Drag rail grip"), "Move toolbar or tap to switch sides"),
                ShortcutItem(listOf("Hold color"), "Eyedropper"),
                ShortcutItem(listOf("2-Finger Tap"), "Undo"),
                ShortcutItem(listOf("3-Finger Tap"), "Redo"),
                ShortcutItem(listOf("Tap / Hold Zoom Pill"), "Cycle 50% / 100% · Hold to lock"),
                ShortcutItem(listOf("Tap / Hold Rotate Pill"), "Cycle 0°/90°/180°/270° · Hold to lock")
            )
        ),
        ShortcutCategory(
            title = "2. Spring-Loaded Modifiers (Hold Key + Stylus)",
            color = MiltonUiTokens.AccentPrimarySoft,
            items = listOf(
                ShortcutItem(listOf("Space", "+", "Drag"), "Pan canvas"),
                ShortcutItem(listOf("Ctrl", "+", "Space", "+", "Drag"), "Scrubby Zoom"),
                ShortcutItem(listOf("R", "+", "Drag"), "Rotate canvas around center"),
                ShortcutItem(listOf("Ctrl", "+", "Alt", "+", "Drag"), "Live brush size resize"),
                ShortcutItem(listOf("Alt", "+", "Tap / Drag"), "Temporary Eyedropper")
            )
        ),
        ShortcutCategory(
            title = "3. Viewport & Canvas",
            color = MiltonUiTokens.AccentPrimarySoft,
            items = listOf(
                ShortcutItem(listOf("M"), "Flip canvas horizontally"),
                ShortcutItem(listOf("Ctrl", "+", "0"), "Reset full canvas view"),
                ShortcutItem(listOf("Ctrl", "+", "1"), "Cycle zoom 50% / 100% (in place)"),
                ShortcutItem(listOf("Shift", "+", "R"), "Reset rotation to 0° (in place)"),
                ShortcutItem(listOf("Tab"), "Toggle Zen / Fullscreen mode")
            )
        ),
        ShortcutCategory(
            title = "4. Tools & Active Modes",
            color = MiltonUiTokens.AccentPrimarySoft,
            items = listOf(
                ShortcutItem(listOf("B"), "Brush tool"),
                ShortcutItem(listOf("E"), "Toggle Eraser"),
                ShortcutItem(listOf("I"), "Toggle Eyedropper"),
                ShortcutItem(listOf("L"), "Lasso Selection & Transform"),
                ShortcutItem(listOf("Q"), "Liquify tool"),
                ShortcutItem(listOf("Enter"), "Apply Transform / Liquify"),
                ShortcutItem(listOf("Esc"), "Cancel Transform / Liquify / Eyedropper")
            )
        ),
        ShortcutCategory(
            title = "5. Brush Parameters & Color",
            color = MiltonUiTokens.AccentPrimarySoft,
            items = listOf(
                ShortcutItem(listOf("[", "]"), "Decrease / Increase brush size"),
                ShortcutItem(listOf("1", "–", "0"), "Set opacity in 10% steps"),
                ShortcutItem(listOf("X"), "Swap with previous recent color"),
                ShortcutItem(listOf("D"), "Reset color to default dark graphite")
            )
        ),
        ShortcutCategory(
            title = "6. Document, History & Layers",
            color = MiltonUiTokens.AccentPrimarySoft,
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

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 340.dp, max = 560.dp)
                .heightIn(max = 560.dp)
                .padding(MiltonUiTokens.SpaceMd),
            shape = RoundedCornerShape(MiltonUiTokens.RadiusDialog),
            color = MiltonUiTokens.SurfaceDialog,
            border = BorderStroke(1.dp, MiltonUiTokens.BorderSubtle),
            shadowElevation = MiltonUiTokens.ElevationDialog
        ) {
            Column(modifier = Modifier.padding(MiltonUiTokens.SpaceLg)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Keyboard,
                            contentDescription = null,
                            tint = MiltonUiTokens.AccentPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Shortcuts & Gestures",
                            color = MiltonUiTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = onDismissRequest,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MiltonUiTokens.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(
                    color = MiltonUiTokens.DividerSubtle,
                    modifier = Modifier.padding(vertical = 8.dp)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    categories.forEach { category ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = category.title,
                                color = category.color,
                                fontSize = MiltonUiTokens.TypeLabel,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )

                            category.items.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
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
                                                    color = MiltonUiTokens.TextMuted,
                                                    fontSize = MiltonUiTokens.TypeCaption,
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
            .background(MiltonUiTokens.SurfaceControl, RoundedCornerShape(MiltonUiTokens.RadiusChip))
            .border(1.dp, MiltonUiTokens.BorderDefault, RoundedCornerShape(MiltonUiTokens.RadiusChip))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = keyText,
            color = MiltonUiTokens.TextPrimary,
            fontSize = MiltonUiTokens.TypeCaption,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}
