package app.goodboy13.milton.ui.rail

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.ui.components.PaintbrushIcon
import app.goodboy13.milton.ui.components.PencilIcon
import app.goodboy13.milton.ui.components.detentClickable
import app.goodboy13.milton.ui.state.BrushFavorites
import app.goodboy13.milton.ui.state.BrushPin
import app.goodboy13.milton.ui.state.PresetFamily
import app.goodboy13.milton.ui.state.ToolActions
import app.goodboy13.milton.ui.state.ToolUiState
import app.goodboy13.milton.ui.theme.MiltonUiTokens as Style

@Composable
internal fun FavoriteStar(
    pin: BrushPin,
    favorites: BrushFavorites,
    tint: Color,
    onChange: (BrushFavorites) -> Unit
) {
    val pinned = pin in favorites.pins
    var replacing by remember(pin, favorites) { mutableStateOf(false) }
    Box(
        Modifier.size(30.dp).detentClickable {
            when {
                pinned -> onChange(favorites.unpin(pin))
                favorites.full -> replacing = true
                else -> onChange(favorites.pin(pin))
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (pinned) Icons.Filled.Star else Icons.Outlined.StarBorder,
            if (pinned) "Unpin ${pin.name}" else "Pin ${pin.name} to rail",
            Modifier.size(17.dp), tint = tint
        )
        if (replacing) {
            DropdownMenu(true, { replacing = false }, containerColor = Style.Surface1) {
                for (old in favorites.pins) {
                    DropdownMenuItem(
                        text = { Text("Replace ${old.name} · ${old.family.tool.displayName}", color = Style.TextPrimary) },
                        onClick = {
                            replacing = false
                            onChange(favorites.pin(pin, replace = old))
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FavoriteButtons(
    favorites: BrushFavorites,
    tool: ToolUiState,
    actions: ToolActions,
    onChange: (BrushFavorites) -> Unit
) {
    favorites.pins.forEachIndexed { index, pin ->
        val preset = pin.resolve(tool) ?: return@forEachIndexed
        val paint = pin.family == PresetFamily.PAINT
        val name = if (paint) tool.activePaintPreset else tool.activePreset
        val active = !tool.isEyedropperActive && tool.brushType == pin.family.tool && pin.name == name
        val tint = if (active) Style.OnSelectionFill else Style.TextPrimary
        key(pin) {
            var managing by remember { mutableStateOf(false) }
            Box {
                Column(
                    Modifier.fillMaxWidth().height(44.dp)
                        .clip(RoundedCornerShape(Style.RadiusInner))
                        .background(if (active) Style.SelectionFill else Style.Surface3)
                        .semantics {
                            contentDescription = "Favorite ${pin.family.tool.displayName}, ${pin.name}"
                            selected = active
                        }
                        .combinedClickable(
                            role = Role.Button,
                            onLongClickLabel = "Manage favorite",
                            onLongClick = { managing = true },
                            onClick = {
                                if (tool.brushType != pin.family.tool || tool.isEyedropperActive) {
                                    actions.onBrushTypeChange(pin.family.tool)
                                }
                                actions.onSelectGraphitePreset(preset)
                            }
                        ).padding(horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)
                ) {
                    val icon = Modifier.size(14.dp)
                    if (paint) PaintbrushIcon(tint, icon) else PencilIcon(tint, icon)
                    Text(
                        pin.name, color = tint, fontSize = Style.TypeMicro, fontFamily = Style.FontFamily,
                        fontWeight = FontWeight.Medium, lineHeight = 11.sp, textAlign = TextAlign.Center,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
                if (managing) {
                    fun applyChange(next: BrushFavorites) {
                        managing = false
                        onChange(next)
                    }
                    DropdownMenu(true, { managing = false }, containerColor = Style.Surface1) {
                        if (index > 0) DropdownMenuItem(
                            text = { Text("Move up", color = Style.TextPrimary) },
                            onClick = { applyChange(favorites.move(pin, index - 1)) }
                        )
                        if (index < favorites.pins.lastIndex) DropdownMenuItem(
                            text = { Text("Move down", color = Style.TextPrimary) },
                            onClick = { applyChange(favorites.move(pin, index + 1)) }
                        )
                        DropdownMenuItem(
                            text = { Text("Unpin ${pin.name}", color = Style.TextPrimary) },
                            onClick = { applyChange(favorites.unpin(pin)) }
                        )
                    }
                }
            }
        }
    }
}
