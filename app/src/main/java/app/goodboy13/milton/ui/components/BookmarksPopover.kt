package app.goodboy13.milton.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.core.viewport.CanvasBookmark
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlin.math.roundToInt

/**
 * Anchored popover for naming, saving, recalling, renaming, and deleting world-space camera views,
 * plus toggling the optional Navigator minimap overlay.
 */
@Composable
fun BookmarksPopover(
    bookmarks: List<CanvasBookmark>,
    showNavigator: Boolean,
    onToggleNavigator: (Boolean) -> Unit,
    onAddBookmark: (String) -> Unit,
    onRecallBookmark: (CanvasBookmark, Boolean) -> Unit,
    onRenameBookmark: (String, String) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onFitArtwork: (Boolean) -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit = {},
    onClose: () -> Unit,
    containerHeight: Int,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val density = LocalDensity.current
    val maxListHeight = remember(containerHeight, density) {
        if (containerHeight > 0) with(density) { (containerHeight * 0.36f).toDp() }.coerceIn(120.dp, 280.dp)
        else 240.dp
    }
    var newName by remember(bookmarks.size) { mutableStateOf("") }
    var isAddingFocus by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { onTextInputActiveChanged(false) }
    }
    LaunchedEffect(isAddingFocus, editingId) {
        onTextInputActiveChanged(isAddingFocus || editingId != null)
    }

    val canAdd = bookmarks.size < CanvasBookmark.MAX_BOOKMARKS
    fun commitNew() {
        if (!canAdd) return
        val fallback = "View ${bookmarks.size + 1}"
        onAddBookmark(newName.trim().ifEmpty { fallback })
        newName = ""
        isAddingFocus = false
    }

    Column(modifier = modifier.width(276.dp)) {
        PanelHeader(
            title = "Bookmarks",
            onClose = onClose,
            detail = "${bookmarks.size}/${CanvasBookmark.MAX_BOOKMARKS}"
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MiltonUiTokens.PadContainer, vertical = MiltonUiTokens.SpaceSm),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .tonalWellInput(focused = isAddingFocus)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (newName.isEmpty()) {
                        Text(
                            text = "View ${bookmarks.size + 1}",
                            fontSize = MiltonUiTokens.TypeLabel,
                            color = MiltonUiTokens.TextMuted,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = newName,
                        onValueChange = {
                            newName = it
                            isAddingFocus = true
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = MiltonUiTokens.FontFamily,
                            fontSize = MiltonUiTokens.TypeLabel,
                            color = MiltonUiTokens.TextPrimary
                        ),
                        cursorBrush = SolidColor(MiltonUiTokens.AccentPrimary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { commitNew() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                        .background(if (canAdd) MiltonUiTokens.SelectionFill else MiltonUiTokens.Surface3)
                        .detentClickable(enabled = canAdd) { commitNew() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Save current view",
                        tint = if (canAdd) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextDisabled,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (bookmarks.isEmpty()) {
                Text(
                    text = "Save views to jump between center, zoom, rotation, and flip without touching ink.",
                    fontSize = MiltonUiTokens.TypeMicro,
                    color = MiltonUiTokens.TextMuted,
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxListHeight),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    items(bookmarks, key = { it.id }) { bm ->
                        BookmarkRow(
                            bookmark = bm,
                            isEditing = editingId == bm.id,
                            onStartEdit = { editingId = bm.id },
                            onCommitEdit = { renamed ->
                                onRenameBookmark(bm.id, renamed)
                                editingId = null
                            },
                            onRecall = { onRecallBookmark(bm, !reducedMotion) },
                            onDelete = {
                                if (editingId == bm.id) editingId = null
                                onDeleteBookmark(bm.id)
                            }
                        )
                    }
                }
            }

            HorizontalDivider(color = MiltonUiTokens.DividerSubtle, thickness = 1.dp)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                    .clickable { onToggleNavigator(!showNavigator) }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Map,
                        contentDescription = null,
                        tint = if (showNavigator) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Navigator map",
                        fontSize = MiltonUiTokens.TypeLabel,
                        fontWeight = FontWeight.Medium,
                        color = MiltonUiTokens.TextPrimary
                    )
                }
                Switch(
                    checked = showNavigator,
                    onCheckedChange = onToggleNavigator,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MiltonUiTokens.OnSelectionFill,
                        checkedTrackColor = MiltonUiTokens.AccentPrimary
                    )
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                    .background(MiltonUiTokens.Surface2)
                    .detentClickable { onFitArtwork(!reducedMotion) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Fit all artwork",
                    fontSize = MiltonUiTokens.TypeMicro,
                    fontWeight = FontWeight.SemiBold,
                    color = MiltonUiTokens.TextPrimary
                )
            }
        }
    }
}

@Composable
private fun BookmarkRow(
    bookmark: CanvasBookmark,
    isEditing: Boolean,
    onStartEdit: () -> Unit,
    onCommitEdit: (String) -> Unit,
    onRecall: () -> Unit,
    onDelete: () -> Unit
) {
    var draft by remember(bookmark.id, bookmark.name) { mutableStateOf(bookmark.name) }
    var showMenu by remember(bookmark.id) { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(isEditing) {
        if (isEditing) {
            focusRequester.requestFocus()
        } else {
            keyboard?.hide()
            focusManager.clearFocus()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(MiltonUiTokens.Surface2)
            .clickable(enabled = !isEditing, onClick = onRecall)
            .padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            if (isEditing) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = MiltonUiTokens.FontFamily,
                        fontSize = MiltonUiTokens.TypeLabel,
                        fontWeight = FontWeight.Medium,
                        color = MiltonUiTokens.TextPrimary
                    ),
                    cursorBrush = SolidColor(MiltonUiTokens.AccentPrimary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        onCommitEdit(draft.trim().ifEmpty { bookmark.name })
                    }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tonalWellInput(focused = true)
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                        .focusRequester(focusRequester)
                )
            } else {
                Text(
                    text = bookmark.name,
                    fontSize = MiltonUiTokens.TypeLabel,
                    fontWeight = FontWeight.Medium,
                    color = MiltonUiTokens.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${(bookmark.zoom * 100f).roundToInt()}% · ${bookmark.rotationDegrees.roundToInt().mod(360)}°",
                        fontFamily = MiltonUiTokens.MonoFontFamily,
                        fontSize = MiltonUiTokens.TypeMicro,
                        style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                        color = MiltonUiTokens.TextMuted,
                        maxLines = 1
                    )
                    if (bookmark.isFlippedHorizontally) {
                        Icon(
                            imageVector = Icons.Outlined.Flip,
                            contentDescription = "Flipped",
                            tint = MiltonUiTokens.AccentCoverageText,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }
        }
        if (isEditing) {
            IconButton(
                onClick = { onCommitEdit(draft.trim().ifEmpty { bookmark.name }) },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Default.Check, "Save name", Modifier.size(15.dp), tint = MiltonUiTokens.AccentSuccess)
            }
        } else {
            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Bookmark options",
                        tint = if (showMenu) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    offset = DpOffset(x = (-140).dp, y = 4.dp),
                    containerColor = MiltonUiTokens.Surface1,
                    tonalElevation = 0.dp,
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, MiltonUiTokens.Hairline),
                    shape = RoundedCornerShape(MiltonUiTokens.RadiusOuter),
                    modifier = Modifier.width(196.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .clickable {
                                showMenu = false
                                onStartEdit()
                            }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            tint = MiltonUiTokens.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Rename",
                            fontSize = MiltonUiTokens.TypeLabel,
                            fontWeight = FontWeight.Medium,
                            color = MiltonUiTokens.TextPrimary,
                            maxLines = 1
                        )
                    }
                    HorizontalDivider(
                        color = MiltonUiTokens.Hairline,
                        modifier = Modifier.padding(vertical = 3.dp, horizontal = 8.dp)
                    )
                    Box(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
                        HoldToSweepButton(
                            idleLabel = "Delete Bookmark",
                            holdingLabel = "Deleting…",
                            height = 36.dp,
                            horizontalPadding = 8.dp,
                            leadingIcon = { tint ->
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            onConfirm = {
                                showMenu = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}
