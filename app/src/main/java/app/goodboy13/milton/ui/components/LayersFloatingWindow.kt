package app.goodboy13.milton.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.SubdirectoryArrowRight
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.zIndex
import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.layer.Layer
import app.goodboy13.milton.core.layer.LayerGroup
import app.goodboy13.milton.core.layer.LayerManager
import app.goodboy13.milton.core.preferences.ToolPreferences
import app.goodboy13.milton.ui.palette.SwatchRow
import app.goodboy13.milton.ui.theme.MiltonMotion
import app.goodboy13.milton.ui.theme.MiltonPopoverSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Option A Right-Anchored Layers Popover:
 * - Up to 16 layers with crisp thumbnails, visibility, inline rename, opacity scrub, and drag reorder.
 * - Multi-layer transform checkboxes with clear header indicator when Lasso/Liquify is active.
 * - Delete Layer confirmation dialog to prevent accidental permanent loss.
 * - Paper Background color picker popover.
 */
@Composable
fun LayersPopover(
    layers: List<Layer>,
    groups: List<LayerGroup> = emptyList(),
    activeLayerId: Long,
    isTransformMode: Boolean = false,
    selectedTransformLayerIds: Set<Long> = emptySet(),
    onToggleTransformLayer: (Long) -> Unit = {},
    onSelectLayer: (Long) -> Unit,
    onAddLayer: () -> Unit,
    onDuplicateLayer: (Long) -> Unit = {},
    onImportImage: () -> Unit = {},
    onDeleteLayer: (Long) -> Unit,
    onMergeDownLayer: (Long) -> Unit = {},
    onClearLayer: (Long) -> Unit = {},
    onRenameLayer: (Long, String) -> Unit = { _, _ -> },
    onToggleVisibility: (Long, Boolean) -> Unit,
    onToggleAlphaLock: (Long, Boolean) -> Unit = { _, _ -> },
    onToggleClippingMask: (Long, Boolean) -> Unit = { _, _ -> },
    onOpacityChange: (Long, Float) -> Unit,
    onMoveLayerUp: (Long) -> Unit,
    onMoveLayerDown: (Long) -> Unit,
    onReorderLayers: (List<Long>) -> Unit = {},
    onCreateGroup: (Long) -> Unit = {},
    onRenameGroup: (Long, String) -> Unit = { _, _ -> },
    onToggleGroupVisibility: (Long, Boolean) -> Unit = { _, _ -> },
    onGroupOpacityChange: (Long, Float) -> Unit = { _, _ -> },
    onToggleGroupCollapsed: (Long, Boolean) -> Unit = { _, _ -> },
    onMoveGroupUp: (Long) -> Unit = {},
    onMoveGroupDown: (Long) -> Unit = {},
    onUngroup: (Long) -> Unit = {},
    onMoveLayerToGroup: (Long, Long?) -> Unit = { _, _ -> },
    backgroundColorRgb: Int = PaletteDefaults.CANVAS_BACKGROUND_DEFAULT,
    onChangeBackgroundColor: (Int) -> Unit = {},
    onTextInputActiveChanged: (Boolean) -> Unit = {},
    onClose: () -> Unit,
    containerHeight: Int,
    modifier: Modifier = Modifier
) {
    val canAdd = layers.size < LayerManager.MAX_LAYERS
    val canDelete = layers.size > LayerManager.MIN_LAYERS
    val reversedLayers = layers.reversed()
    val currentReversedLayers by rememberUpdatedState(reversedLayers)
    val groupMap = remember(groups) { groups.associateBy { it.id } }
    val displayRows = remember(reversedLayers, groupMap) {
        val seenHeader = HashSet<Long>()
        reversedLayers.flatMapIndexed { revIdx, layer ->
            val gid = layer.groupId
            val grp = if (gid != null) groupMap[gid] else null
            val header = if (grp != null && seenHeader.add(grp.id)) {
                listOf(LayerDisplayRow.GroupHeader(grp, reversedLayers.count { it.groupId == grp.id }))
            } else emptyList()
            if (grp != null && grp.isCollapsed) {
                header
            } else {
                header + LayerDisplayRow.LayerItem(layer, revIdx, grp != null)
            }
        }
    }
    val currentDisplayRows by rememberUpdatedState(displayRows)

    val listState = rememberLazyListState()
    var listHeightPx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val reducedMotion = rememberReducedMotion()
    val edgeThreshold = with(density) { 40.dp.toPx() }
    val cardHeightPx = with(density) { 54.dp.toPx() }

    var draggingLayerId by remember { mutableStateOf<Long?>(null) }
    var dragTouchYInList by remember { mutableFloatStateOf(0f) }
    var dragGrabOffsetInCard by remember { mutableFloatStateOf(0f) }
    var dropSlotIndex by remember { mutableIntStateOf(-1) }
    var autoScrollSpeed by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(draggingLayerId, autoScrollSpeed) {
        if (draggingLayerId != null && autoScrollSpeed != 0f) {
            while (isActive) {
                listState.scrollBy(autoScrollSpeed)
                delay(16L)
            }
        }
    }

    fun computeClosestSlot(touchY: Float, itemCount: Int): Int {
        val visible = listState.layoutInfo.visibleItemsInfo
        if (visible.isEmpty()) return -1
        var bestSlot = 0
        var bestDist = Float.MAX_VALUE
        for (item in visible) {
            val topBoundary = item.offset.toFloat()
            val bottomBoundary = (item.offset + item.size).toFloat()
            val dTop = abs(touchY - topBoundary)
            if (dTop < bestDist) {
                bestDist = dTop
                bestSlot = item.index
            }
            val dBottom = abs(touchY - bottomBoundary)
            if (dBottom < bestDist) {
                bestDist = dBottom
                bestSlot = item.index + 1
            }
        }
        return bestSlot.coerceIn(0, itemCount)
    }

    fun finishDragReorder() {
        autoScrollSpeed = 0f
        val draggedId = draggingLayerId
        val targetSlot = dropSlotIndex
        if (draggedId != null && targetSlot >= 0) {
            val reorderedBottomToTop = computeReorderedBottomToTopIds(
                reversedLayers = currentReversedLayers,
                displayRows = currentDisplayRows,
                draggedLayerId = draggedId,
                dropDisplaySlot = targetSlot
            )
            if (reorderedBottomToTop != null) {
                onReorderLayers(reorderedBottomToTop)
            }
        }
        draggingLayerId = null
        dropSlotIndex = -1
    }

    val maxListHeightDp = remember(containerHeight, density) {
        if (containerHeight > 0) {
            with(density) { (containerHeight * 0.52f).toDp() }.coerceIn(180.dp, 380.dp)
        } else {
            320.dp
        }
    }

    Column(modifier = modifier.width(292.dp)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            PanelHeader(
                "Layers", onClose,
                detail = if (isTransformMode) "${selectedTransformLayerIds.size} selected"
                    else "${layers.size}/${LayerManager.MAX_LAYERS}"
            ) {
                IconButton({ onCreateGroup(activeLayerId) }, Modifier.size(34.dp)) {
                    Icon(Icons.Outlined.CreateNewFolder, "New Group from Active Layer", Modifier.size(18.dp),
                        tint = MiltonUiTokens.TextSecondary)
                }
                IconButton(onImportImage, Modifier.size(34.dp), enabled = canAdd) {
                    Icon(Icons.Default.AddPhotoAlternate, "Import Image Layer", Modifier.size(19.dp),
                        tint = if (canAdd) MiltonUiTokens.TextSecondary else MiltonUiTokens.TextDisabled)
                }
                IconButton(onAddLayer, Modifier.size(34.dp), enabled = canAdd) {
                    Icon(Icons.Default.Add, "Add Layer", Modifier.size(21.dp),
                        tint = if (canAdd) MiltonUiTokens.AccentPrimaryText else MiltonUiTokens.TextDisabled)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MiltonUiTokens.PadContainer, vertical = MiltonUiTokens.SpaceSm),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxListHeightDp)
                            .onGloballyPositioned { coords ->
                                listHeightPx = coords.size.height.toFloat()
                            },
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        itemsIndexed(
                            items = displayRows,
                            key = { _, row -> row.key }
                        ) { _, row ->
                            val rowAnimModifier = if (!reducedMotion && draggingLayerId == null) {
                                Modifier.animateItem(
                                    fadeInSpec = null,
                                    fadeOutSpec = null,
                                    placementSpec = tween(
                                        durationMillis = MiltonMotion.LayerReorderMs,
                                        easing = MiltonMotion.DetentEasing
                                    )
                                )
                            } else {
                                Modifier
                            }
                            if (row is LayerDisplayRow.GroupHeader) {
                                Box(modifier = rowAnimModifier) {
                                    GroupHeaderRow(
                                        group = row.group,
                                        memberCount = row.memberCount,
                                        onToggleCollapsed = { onToggleGroupCollapsed(row.group.id, !row.group.isCollapsed) },
                                        onToggleVisibility = { onToggleGroupVisibility(row.group.id, !row.group.isVisible) },
                                        onOpacityChange = { onGroupOpacityChange(row.group.id, it) },
                                        onRename = { onRenameGroup(row.group.id, it) },
                                        onMoveUp = { onMoveGroupUp(row.group.id) },
                                        onMoveDown = { onMoveGroupDown(row.group.id) },
                                        onUngroup = { onUngroup(row.group.id) },
                                        onTextInputActiveChanged = onTextInputActiveChanged
                                    )
                                }
                                return@itemsIndexed
                            }
                            val item = row as LayerDisplayRow.LayerItem
                            val indexInReversed = item.indexInReversed
                            val layer = item.layer
                            val isActive = (layer.id == activeLayerId)
                            val isTopmost = (indexInReversed == 0)
                            val isBottommost = (indexInReversed == reversedLayers.size - 1)
                            val isBeingDragged = (layer.id == draggingLayerId)
                            val storageIdx = layers.indexOfFirst { it.id == layer.id }
                            val clipBaseIdx = app.goodboy13.milton.core.layer.LayerCompositing.resolveBaseIndex(layers, storageIdx)
                            val hasMissingClipBase = layer.isClippingMask && clipBaseIdx == null
                            val isClipBaseHidden = clipBaseIdx != null && (
                                !layers[clipBaseIdx].isVisible ||
                                    layers[clipBaseIdx].groupId?.let { groupMap[it]?.isVisible == false } == true
                                )

                            LayerCard(
                                layer = layer,
                                isGrouped = item.isGrouped,
                                zebraBand = indexInReversed % 2 == 1,
                                isActive = isActive,
                                isDimmed = isBeingDragged,
                                hasMissingClipBase = hasMissingClipBase,
                                isClipBaseHidden = isClipBaseHidden,
                                isTransformMode = isTransformMode,
                                isTransformChecked = selectedTransformLayerIds.contains(layer.id),
                                onToggleTransformCheck = { onToggleTransformLayer(layer.id) },
                                canAdd = canAdd,
                                canDelete = canDelete,
                                canMergeDown = !isBottommost,
                                canMoveUp = !isTopmost,
                                canMoveDown = !isBottommost,
                                groups = groups,
                                onSelect = { onSelectLayer(layer.id) },
                                onDuplicate = { onDuplicateLayer(layer.id) },
                                onCreateGroup = { onCreateGroup(layer.id) },
                                onMoveToGroup = { targetGroupId -> onMoveLayerToGroup(layer.id, targetGroupId) },
                                onToggleVisibility = { onToggleVisibility(layer.id, !layer.isVisible) },
                                onToggleAlphaLock = { onToggleAlphaLock(layer.id, !layer.isAlphaLocked) },
                                onToggleClippingMask = { onToggleClippingMask(layer.id, !layer.isClippingMask) },
                                onOpacityChange = { onOpacityChange(layer.id, it) },
                                onRename = { newName -> onRenameLayer(layer.id, newName) },
                                onMergeDown = { onMergeDownLayer(layer.id) },
                                onClear = { onClearLayer(layer.id) },
                                onDelete = { onDeleteLayer(layer.id) },
                                onMoveUp = { onMoveLayerUp(layer.id) },
                                onMoveDown = { onMoveLayerDown(layer.id) },
                                onTextInputActiveChanged = onTextInputActiveChanged,
                                onDragStart = { startOffset ->
                                    draggingLayerId = layer.id
                                    val itemInfo = listState.layoutInfo.visibleItemsInfo.find { it.key == "lyr_${layer.id}" }
                                    val initialY = (itemInfo?.offset?.toFloat() ?: 0f) + startOffset.y
                                    dragTouchYInList = initialY
                                    dragGrabOffsetInCard = startOffset.y
                                    dropSlotIndex = computeClosestSlot(initialY, currentDisplayRows.size)
                                },
                                onDrag = { dragDelta ->
                                    dragTouchYInList += dragDelta.y
                                    if (dragTouchYInList < edgeThreshold) {
                                        val proximity = ((edgeThreshold - dragTouchYInList) / edgeThreshold).coerceIn(0.2f, 1.0f)
                                        autoScrollSpeed = -proximity * 14f
                                    } else if (listHeightPx > 0f && dragTouchYInList > listHeightPx - edgeThreshold) {
                                        val proximity = ((dragTouchYInList - (listHeightPx - edgeThreshold)) / edgeThreshold).coerceIn(0.2f, 1.0f)
                                        autoScrollSpeed = proximity * 14f
                                    } else {
                                        autoScrollSpeed = 0f
                                    }
                                    dropSlotIndex = computeClosestSlot(dragTouchYInList, currentDisplayRows.size)
                                },
                                onDragEnd = { finishDragReorder() },
                                onDragCancel = {
                                    // If disposed mid-scroll while dragging, still commit or cleanly reset
                                    if (draggingLayerId == layer.id) {
                                        finishDragReorder()
                                    }
                                },
                                modifier = rowAnimModifier
                            )
                        }
                    }

                    // Glowing Insertion Line Indicator
                    if (draggingLayerId != null && dropSlotIndex >= 0) {
                        val visible = listState.layoutInfo.visibleItemsInfo
                        val lineY = when {
                            visible.isEmpty() -> null
                            dropSlotIndex <= visible.first().index -> visible.first().offset.toFloat() - 2f
                            dropSlotIndex > visible.last().index -> (visible.last().offset + visible.last().size).toFloat() + 2f
                            else -> visible.find { it.index == dropSlotIndex }?.offset?.toFloat()?.minus(2f)
                        }
                        if (lineY != null) {
                            val clampedY = lineY.coerceIn(0f, (listHeightPx - 8f).coerceAtLeast(0f))
                            GlowingInsertionLine(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .offset { IntOffset(0, clampedY.roundToInt()) }
                                    .zIndex(15f)
                            )
                        }
                    }

                    val draggingLayer = reversedLayers.find { it.id == draggingLayerId }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = draggingLayer != null,
                        enter = fadeIn(androidx.compose.animation.core.tween(MiltonMotion.MicroDurationMs, easing = MiltonMotion.DecelerateEasing)),
                        exit = fadeOut(androidx.compose.animation.core.tween(MiltonMotion.ExitDurationMs, easing = MiltonMotion.AccelerateEasing))
                    ) {
                        if (draggingLayer != null) {
                            val cardY = (dragTouchYInList - dragGrabOffsetInCard)
                                .coerceIn(-8f, (listHeightPx - cardHeightPx).coerceAtLeast(0f))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        translationY = cardY
                                        scaleX = 1.01f
                                        scaleY = 1.01f
                                    }
                                    .zIndex(25f)
                            ) {
                                FloatingLayerCardPreview(layer = draggingLayer)
                            }
                        }
                    }
                }

                HorizontalDivider(color = MiltonUiTokens.DividerSubtle, thickness = 1.dp)

                CanvasBackgroundButton(
                    currentColorRgb = backgroundColorRgb,
                    onColorChange = onChangeBackgroundColor
                )
            }
        }
    }
}

@Composable
private fun GlowingInsertionLine(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(MiltonUiTokens.AccentPrimary)
        )
    }
}

@Composable
private fun CanvasBackgroundButton(
    currentColorRgb: Int,
    onColorChange: (Int) -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    val density = LocalDensity.current

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 36.dp)
                .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
                .background(if (showMenu) MiltonUiTokens.SurfaceControl else Color.Transparent)
                .clickable { showMenu = !showMenu }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(currentColorRgb))
                        .border(1.dp, MiltonUiTokens.BorderDefault, CircleShape)
                )
                Text(
                    text = "Paper Color",
                    fontSize = MiltonUiTokens.TypeLabel,
                    fontWeight = FontWeight.Medium,
                    color = MiltonUiTokens.TextPrimary
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = String.format("#%06X", 0xFFFFFF and currentColorRgb),
                    fontFamily = MiltonUiTokens.MonoFontFamily,
                    fontSize = MiltonUiTokens.TypeMicro,
                    fontWeight = FontWeight.Medium,
                    style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                    color = MiltonUiTokens.TextMuted
                )
                Icon(
                    imageVector = if (showMenu) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = if (showMenu) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        if (showMenu) {
            val bgPresets = listOf(
                0xFFFFFFFF.toInt(),
                0xFFF6F4ED.toInt(),
                0xFFDDD9CE.toInt(),
                0xFF32353B.toInt(),
                0xFF181A1F.toInt()
            )

            val context = LocalContext.current
            val wheelMode = remember(showMenu) { ToolPreferences.loadColorWheelMode(context) }
            var pickerState by remember(showMenu) {
                mutableStateOf(PickerColorState.fromRgb(currentColorRgb, wheelMode))
            }
            var lastEmittedBgRgb by remember { mutableStateOf<Int?>(null) }

            LaunchedEffect(currentColorRgb) {
                if (lastEmittedBgRgb == currentColorRgb) return@LaunchedEffect
                pickerState = PickerColorState.fromRgb(currentColorRgb, wheelMode, previous = pickerState)
            }

            val popoverOffsetX = with(density) { (-206).dp.roundToPx() }
            val popoverOffsetY = with(density) { (-160).dp.roundToPx() }

            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(x = popoverOffsetX, y = popoverOffsetY),
                onDismissRequest = { showMenu = false }
            ) {
                MiltonPopoverSurface(
                    shape = RoundedCornerShape(MiltonUiTokens.RadiusWindow),
                    modifier = Modifier.width(198.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Paper Background",
                                fontSize = MiltonUiTokens.TypeLabel,
                                fontWeight = FontWeight.Bold,
                                color = MiltonUiTokens.TextPrimary
                            )
                            IconButton(
                                onClick = { showMenu = false },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = MiltonUiTokens.TextMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        ColorSpacePicker(
                            state = pickerState,
                            onStateChange = { pickerState = it },
                            onColorChanged = { col ->
                                lastEmittedBgRgb = col
                                onColorChange(col)
                            },
                            squareSize = 148.dp,
                            sliderHeight = 12.dp
                        )

                        HorizontalDivider(color = MiltonUiTokens.DividerSubtle, thickness = 1.dp)

                        SwatchRow(
                            colors = bgPresets,
                            activeColorInt = currentColorRgb,
                            onSelect = { colorInt ->
                                pickerState = PickerColorState.fromRgb(colorInt, wheelMode, previous = pickerState)
                                lastEmittedBgRgb = colorInt
                                onColorChange(colorInt)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LayerCard(
    layer: Layer,
    isGrouped: Boolean = false,
    zebraBand: Boolean = false,
    isActive: Boolean,
    isDimmed: Boolean = false,
    hasMissingClipBase: Boolean = false,
    isClipBaseHidden: Boolean = false,
    isTransformMode: Boolean = false,
    isTransformChecked: Boolean = false,
    onToggleTransformCheck: () -> Unit = {},
    canAdd: Boolean = true,
    canDelete: Boolean,
    canMergeDown: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    groups: List<LayerGroup> = emptyList(),
    onSelect: () -> Unit,
    onDuplicate: () -> Unit = {},
    onCreateGroup: () -> Unit = {},
    onMoveToGroup: (Long?) -> Unit = {},
    onToggleVisibility: () -> Unit,
    onToggleAlphaLock: () -> Unit = {},
    onToggleClippingMask: () -> Unit = {},
    onOpacityChange: (Float) -> Unit,
    onRename: (String) -> Unit,
    onMergeDown: () -> Unit = {},
    onClear: () -> Unit = {},
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit = {},
    onDragStart: (Offset) -> Unit = {},
    onDrag: (Offset) -> Unit = {},
    onDragEnd: () -> Unit = {},
    onDragCancel: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val rowBg = when {
        isActive -> MiltonUiTokens.SurfaceCardSelected
        zebraBand -> MiltonUiTokens.Surface2
        else -> MiltonUiTokens.Surface1
    }

    var showActionsMenu by remember { mutableStateOf(false) }
    var isRenaming by remember { mutableStateOf(false) }
    var renameDraft by remember(layer.name) { mutableStateOf(layer.name) }
    var isOpacityDragging by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    DisposableEffect(Unit) {
        onDispose {
            onTextInputActiveChanged(false)
            onDragCancel()
        }
    }

    LaunchedEffect(isRenaming) {
        onTextInputActiveChanged(isRenaming)
        if (isRenaming) {
            focusRequester.requestFocus()
        } else {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (isDimmed) 0.35f else 1.0f }
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(rowBg)
            .clickable { onSelect() }
            .padding(top = 6.dp, bottom = 4.dp, start = if (isGrouped) 14.dp else 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Active layer geometry accent strip
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .height(28.dp)
                .background(if (isActive) MiltonUiTokens.AccentPrimary else Color.Transparent)
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isTransformMode) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                            .background(if (isTransformChecked) MiltonUiTokens.SelectionFill else MiltonUiTokens.SurfaceInset)
                            .border(
                                1.dp,
                                if (isTransformChecked) MiltonUiTokens.SelectionFill else MiltonUiTokens.BorderDefault,
                                RoundedCornerShape(MiltonUiTokens.RadiusChip)
                            )
                            .clickable { onToggleTransformCheck() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isTransformChecked) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Include in Transform",
                                tint = MiltonUiTokens.OnSelectionFill,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onToggleVisibility,
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        imageVector = if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = if (layer.isVisible) "Hide Layer" else "Show Layer",
                        tint = if (layer.isVisible) MiltonUiTokens.TextSecondary else MiltonUiTokens.TextDisabled,
                        modifier = Modifier.size(15.dp)
                    )
                }

                if (layer.isClippingMask) {
                    Icon(
                        imageVector = Icons.Default.SubdirectoryArrowRight,
                        contentDescription = when {
                            hasMissingClipBase -> "Clipping mask (no base layer below; renders unclipped)"
                            isClipBaseHidden -> "Clipping mask (base layer hidden)"
                            else -> "Clipped to base layer below"
                        },
                        tint = when {
                            hasMissingClipBase -> MiltonUiTokens.AccentDestructive
                            isClipBaseHidden -> MiltonUiTokens.TextDisabled
                            else -> MiltonUiTokens.AccentPrimary
                        },
                        modifier = Modifier.size(13.dp)
                    )
                }

                // Thumbnail (26x26)
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .alpha(if (layer.isVisible) 1f else 0.45f)
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                        .background(MiltonUiTokens.SurfaceInset)
                        .border(0.5.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusChip)),
                    contentAlignment = Alignment.Center
                ) {
                    val thumb = layer.thumbnailBitmap
                    if (thumb != null && !thumb.isRecycled) {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = "Thumbnail for ${layer.name}",
                            modifier = Modifier.size(26.dp),
                            contentScale = ContentScale.Fit
                        )
                    }
                }

                if (!isRenaming) {
                    Text(
                        text = layer.name,
                        fontSize = MiltonUiTokens.TypeLabel,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                        color = when {
                            !layer.isVisible -> MiltonUiTokens.TextDisabled
                            isActive -> MiltonUiTokens.TextPrimary
                            else -> MiltonUiTokens.TextSecondary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (layer.isAlphaLocked) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Alpha locked; eraser disabled",
                            tint = MiltonUiTokens.AccentPrimary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = "${(layer.opacity.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                        fontFamily = MiltonUiTokens.MonoFontFamily,
                        fontSize = MiltonUiTokens.TypeMicro,
                        style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                        fontWeight = if (isOpacityDragging) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isOpacityDragging) MiltonUiTokens.AccentCoverageText else MiltonUiTokens.TextMuted
                    )
                } else {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        BasicTextField(
                            value = renameDraft,
                            onValueChange = { renameDraft = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = MiltonUiTokens.FontFamily,
                                color = MiltonUiTokens.TextPrimary,
                                fontSize = MiltonUiTokens.TypeLabel,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(MiltonUiTokens.AccentPrimary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                val trimmed = renameDraft.trim()
                                if (trimmed.isNotEmpty()) onRename(trimmed)
                                isRenaming = false
                            }),
                            modifier = Modifier
                                .weight(1f)
                                .tonalWellInput(focused = true)
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .focusRequester(focusRequester)
                        )
                        IconButton(
                            onClick = {
                                val trimmed = renameDraft.trim()
                                if (trimmed.isNotEmpty()) onRename(trimmed)
                                isRenaming = false
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Confirm Rename",
                                tint = MiltonUiTokens.AccentSuccess,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                // Reorder Drag Handle with touch slop
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .pointerInput(layer.id) {
                            val slop = viewConfiguration.touchSlop
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val startPos = down.position
                                var currentPos = startPos
                                var dragStarted = false
                                do {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                    if (change != null && change.pressed) {
                                        if (!dragStarted && hypot(change.position.x - startPos.x, change.position.y - startPos.y) >= slop) {
                                            dragStarted = true
                                            onDragStart(change.position)
                                        }
                                        if (dragStarted) {
                                            val delta = change.position - currentPos
                                            change.consume()
                                            onDrag(delta)
                                        }
                                        currentPos = change.position
                                    }
                                } while (event.changes.any { it.pressed })
                                if (dragStarted) {
                                    onDragEnd()
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DragHandle,
                        contentDescription = "Drag to reorder",
                        tint = if (isDimmed) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextMuted,
                        modifier = Modifier.size(15.dp)
                    )
                }

                // Layer Actions Menu
                Box {
                    IconButton(
                        onClick = { showActionsMenu = true },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Layer options",
                            tint = if (showActionsMenu) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showActionsMenu,
                        onDismissRequest = { showActionsMenu = false },
                        offset = DpOffset(x = (-140).dp, y = 4.dp),
                        containerColor = MiltonUiTokens.Surface1,
                        tonalElevation = 0.dp,
                        shadowElevation = 6.dp,
                        border = BorderStroke(1.dp, MiltonUiTokens.Hairline),
                        shape = RoundedCornerShape(MiltonUiTokens.RadiusOuter),
                        modifier = Modifier.width(196.dp)
                    ) {
                        CompactLayerMenuItem(
                            text = if (layer.isAlphaLocked) "Unlock Alpha" else "Alpha Lock",
                            textColor = if (layer.isAlphaLocked) MiltonUiTokens.AccentPrimaryText else MiltonUiTokens.TextPrimary,
                            icon = {
                                Icon(
                                    imageVector = if (layer.isAlphaLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = null,
                                    tint = if (layer.isAlphaLocked) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            onClick = {
                                showActionsMenu = false
                                onToggleAlphaLock()
                            }
                        )
                        CompactLayerMenuItem(
                            text = if (layer.isClippingMask) "Release Clipping" else "Clipping Mask",
                            textColor = if (layer.isClippingMask) MiltonUiTokens.AccentPrimaryText else MiltonUiTokens.TextPrimary,
                            icon = {
                                Icon(
                                    imageVector = Icons.Default.SubdirectoryArrowRight,
                                    contentDescription = null,
                                    tint = if (layer.isClippingMask) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            onClick = {
                                showActionsMenu = false
                                onToggleClippingMask()
                            }
                        )
                        CompactLayerMenuItem(
                            text = "Duplicate Layer",
                            textColor = if (canAdd) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextDisabled,
                            enabled = canAdd,
                            icon = {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    tint = if (canAdd) MiltonUiTokens.TextSecondary else MiltonUiTokens.TextDisabled,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            onClick = {
                                showActionsMenu = false
                                onDuplicate()
                            }
                        )
                        if (layer.groupId == null) {
                            CompactLayerMenuItem(
                                text = "New Group",
                                textColor = MiltonUiTokens.TextPrimary,
                                icon = {
                                    Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, tint = MiltonUiTokens.TextSecondary, modifier = Modifier.size(15.dp))
                                },
                                onClick = {
                                    showActionsMenu = false
                                    onCreateGroup()
                                }
                            )
                        } else {
                            CompactLayerMenuItem(
                                text = "Remove from Group",
                                textColor = MiltonUiTokens.TextPrimary,
                                icon = {
                                    Icon(Icons.Default.Folder, contentDescription = null, tint = MiltonUiTokens.TextSecondary, modifier = Modifier.size(15.dp))
                                },
                                onClick = {
                                    showActionsMenu = false
                                    onMoveToGroup(null)
                                }
                            )
                        }
                        for (g in groups) {
                            if (g.id != layer.groupId) {
                                CompactLayerMenuItem(
                                    text = "Move to ${g.name}",
                                    textColor = MiltonUiTokens.TextSecondary,
                                    icon = {
                                        Icon(Icons.Default.Folder, contentDescription = null, tint = MiltonUiTokens.TextMuted, modifier = Modifier.size(14.dp))
                                    },
                                    onClick = {
                                        showActionsMenu = false
                                        onMoveToGroup(g.id)
                                    }
                                )
                            }
                        }
                        CompactLayerMenuItem(
                            text = "Rename",
                            textColor = MiltonUiTokens.TextPrimary,
                            icon = {
                                Icon(Icons.Default.Edit, contentDescription = null, tint = MiltonUiTokens.TextSecondary, modifier = Modifier.size(15.dp))
                            },
                            onClick = {
                                showActionsMenu = false
                                renameDraft = layer.name
                                isRenaming = true
                            }
                        )
                        CompactLayerMenuItem(
                            text = "Merge Down",
                            textColor = if (canMergeDown) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextDisabled,
                            enabled = canMergeDown,
                            icon = {
                                MergeDownIcon(
                                    tint = if (canMergeDown) MiltonUiTokens.TextSecondary else MiltonUiTokens.TextDisabled,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            onClick = {
                                showActionsMenu = false
                                onMergeDown()
                            }
                        )
                        HorizontalDivider(
                            color = MiltonUiTokens.DividerSubtle,
                            modifier = Modifier.padding(vertical = 3.dp, horizontal = 8.dp)
                        )
                        CompactLayerMenuItem(
                            text = "Move Up",
                            textColor = if (canMoveUp) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextDisabled,
                            enabled = canMoveUp,
                            icon = {
                                Icon(
                                    Icons.Default.ArrowUpward,
                                    contentDescription = null,
                                    tint = if (canMoveUp) MiltonUiTokens.TextSecondary else MiltonUiTokens.TextDisabled,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            onClick = {
                                showActionsMenu = false
                                onMoveUp()
                            }
                        )
                        CompactLayerMenuItem(
                            text = "Move Down",
                            textColor = if (canMoveDown) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextDisabled,
                            enabled = canMoveDown,
                            icon = {
                                Icon(
                                    Icons.Default.ArrowDownward,
                                    contentDescription = null,
                                    tint = if (canMoveDown) MiltonUiTokens.TextSecondary else MiltonUiTokens.TextDisabled,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            onClick = {
                                showActionsMenu = false
                                onMoveDown()
                            }
                        )
                        HorizontalDivider(
                            color = MiltonUiTokens.Hairline,
                            modifier = Modifier.padding(vertical = 3.dp, horizontal = 8.dp)
                        )
                        Box(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
                            HoldToSweepButton(
                                idleLabel = "Clear Layer",
                                holdingLabel = "Clearing…",
                                height = 36.dp,
                                horizontalPadding = 8.dp,
                                leadingIcon = { tint ->
                                    ClearLayerIcon(tint = tint, modifier = Modifier.size(15.dp))
                                },
                                onConfirm = {
                                    showActionsMenu = false
                                    onClear()
                                }
                            )
                        }
                        Box(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
                            HoldToSweepButton(
                                idleLabel = "Delete Layer",
                                holdingLabel = "Deleting…",
                                enabled = canDelete,
                                height = 36.dp,
                                horizontalPadding = 8.dp,
                                leadingIcon = { tint ->
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                onConfirm = {
                                    showActionsMenu = false
                                    onDelete()
                                }
                            )
                        }
                    }
                }
            }

            LayerOpacityBar(
                opacity = layer.opacity,
                onSelectLayer = onSelect,
                onOpacityChange = onOpacityChange,
                isDragging = isOpacityDragging,
                onDraggingChange = { isOpacityDragging = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 56.dp, end = 8.dp)
            )
        }
    }
}

@Composable
private fun LayerOpacityBar(
    opacity: Float,
    onSelectLayer: () -> Unit,
    onOpacityChange: (Float) -> Unit,
    isDragging: Boolean,
    onDraggingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOpacity = rememberUpdatedState(opacity)
    val onSelectState = rememberUpdatedState(onSelectLayer)
    val onChangeState = rememberUpdatedState(onOpacityChange)
    val onDragState = rememberUpdatedState(onDraggingChange)

    BoxWithConstraints(
        modifier = modifier
            .height(20.dp)
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startX = down.position.x
                    val startY = down.position.y
                    val wPx = size.width.toFloat().coerceAtLeast(1f)
                    var lockedHorizontal = false

                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            val totalDx = change.position.x - startX
                            val totalDy = change.position.y - startY
                            if (!lockedHorizontal) {
                                if (hypot(totalDx, totalDy) > touchSlop) {
                                    if (abs(totalDy) > abs(totalDx) * 1.25f) {
                                        onDragState.value(false)
                                        return@awaitEachGesture
                                    }
                                    lockedHorizontal = true
                                    onSelectState.value()
                                    onDragState.value(true)
                                }
                            }
                            if (lockedHorizontal) {
                                val next = (change.position.x / wPx).coerceIn(0f, 1f)
                                onChangeState.value(next)
                                change.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (!lockedHorizontal) {
                        onSelectState.value()
                        val tapped = (startX / wPx).coerceIn(0f, 1f)
                        if (abs(tapped - currentOpacity.value) > 0.01f) {
                            onChangeState.value(tapped)
                        }
                    }
                    onDragState.value(false)
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val frac = opacity.coerceIn(0f, 1f)
        val opacityAccent = MiltonUiTokens.AccentCoverage
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(MiltonUiTokens.BorderDefault)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(frac)
                    .background(
                        if (isDragging) opacityAccent
                        else opacityAccent.copy(alpha = 0.80f)
                    )
            )
        }

        val thumbSize = if (isDragging) 12.dp else 9.dp
        val thumbOffset = ((maxWidth * frac) - (thumbSize / 2)).coerceIn(0.dp, (maxWidth - thumbSize).coerceAtLeast(0.dp))
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(thumbSize)
                .clip(CircleShape)
                .background(opacityAccent)
                .border(1.5.dp, MiltonUiTokens.SurfaceDock, CircleShape)
        )
    }
}

@Composable
private fun CompactLayerMenuItem(
    text: String,
    textColor: Color,
    enabled: Boolean = true,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        icon()
        Text(
            text = text,
            fontSize = MiltonUiTokens.TypeLabel,
            fontWeight = FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
private fun FloatingLayerCardPreview(layer: Layer) {
    MiltonPopoverSurface(
        shape = RoundedCornerShape(MiltonUiTokens.RadiusControl),
        borderColor = MiltonUiTokens.AccentPrimary,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                    .background(MiltonUiTokens.SurfaceInset)
                    .border(0.5.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusChip)),
                contentAlignment = Alignment.Center
            ) {
                val thumb = layer.thumbnailBitmap
                if (thumb != null && !thumb.isRecycled) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                        contentScale = ContentScale.Fit
                    )
                }
            }

            Text(
                text = layer.name,
                fontSize = MiltonUiTokens.TypeLabel,
                fontWeight = FontWeight.SemiBold,
                color = MiltonUiTokens.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Icon(
                imageVector = Icons.Default.DragHandle,
                contentDescription = null,
                tint = MiltonUiTokens.AccentPrimary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

internal sealed interface LayerDisplayRow {
    val key: String
    data class GroupHeader(val group: LayerGroup, val memberCount: Int) : LayerDisplayRow {
        override val key: String = "grp_${group.id}"
    }
    data class LayerItem(val layer: Layer, val indexInReversed: Int, val isGrouped: Boolean) : LayerDisplayRow {
        override val key: String = "lyr_${layer.id}"
    }
}

/**
 * Translates a drop slot in [displayRows] index space (including group headers and hidden
 * members of collapsed groups) into bottom-to-top layer IDs for [LayerManager].
 */
internal fun computeReorderedBottomToTopIds(
    reversedLayers: List<Layer>,
    displayRows: List<LayerDisplayRow>,
    draggedLayerId: Long,
    dropDisplaySlot: Int
): List<Long>? {
    val fromReversedIdx = reversedLayers.indexOfFirst { it.id == draggedLayerId }
    if (fromReversedIdx < 0 || reversedLayers.size <= 1) return null

    val clampedSlot = dropDisplaySlot.coerceIn(0, displayRows.size)
    val rawInsertInReversed = if (clampedSlot >= displayRows.size) {
        reversedLayers.size
    } else {
        when (val targetRow = displayRows[clampedSlot]) {
            is LayerDisplayRow.LayerItem -> reversedLayers.indexOfFirst { it.id == targetRow.layer.id }
                .takeIf { it >= 0 } ?: reversedLayers.size
            is LayerDisplayRow.GroupHeader -> reversedLayers.indexOfFirst { it.groupId == targetRow.group.id }
                .takeIf { it >= 0 } ?: reversedLayers.size
        }
    }

    val visualIds = reversedLayers.map { it.id }.toMutableList()
    val movedId = visualIds.removeAt(fromReversedIdx)
    val adjustedInsert = (if (rawInsertInReversed > fromReversedIdx) rawInsertInReversed - 1 else rawInsertInReversed)
        .coerceIn(0, visualIds.size)
    visualIds.add(adjustedInsert, movedId)
    return visualIds.reversed()
}

@Composable
private fun GroupHeaderRow(
    group: LayerGroup,
    memberCount: Int,
    onToggleCollapsed: () -> Unit,
    onToggleVisibility: () -> Unit,
    onOpacityChange: (Float) -> Unit,
    onRename: (String) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onUngroup: () -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    var isRenaming by remember { mutableStateOf(false) }
    var draft by remember(group.name) { mutableStateOf(group.name) }
    var isOpacityDragging by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    DisposableEffect(Unit) { onDispose { onTextInputActiveChanged(false) } }
    LaunchedEffect(isRenaming) {
        onTextInputActiveChanged(isRenaming)
        if (isRenaming) focusRequester.requestFocus() else {
            keyboard?.hide()
            focusManager.clearFocus()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(MiltonUiTokens.Surface3)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            IconButton(onClick = onToggleCollapsed, modifier = Modifier.size(24.dp)) {
                Icon(
                    imageVector = if (group.isCollapsed) Icons.Default.ChevronRight else Icons.Default.ExpandMore,
                    contentDescription = if (group.isCollapsed) "Expand group" else "Collapse group",
                    tint = MiltonUiTokens.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
            IconButton(onClick = onToggleVisibility, modifier = Modifier.size(24.dp)) {
                Icon(
                    imageVector = if (group.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = if (group.isVisible) "Hide group" else "Show group",
                    tint = if (group.isVisible) MiltonUiTokens.TextSecondary else MiltonUiTokens.TextDisabled,
                    modifier = Modifier.size(15.dp)
                )
            }
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = null,
                tint = if (group.isVisible) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextDisabled,
                modifier = Modifier.size(14.dp)
            )
            if (isRenaming) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = MiltonUiTokens.FontFamily,
                        fontSize = MiltonUiTokens.TypeLabel,
                        fontWeight = FontWeight.SemiBold,
                        color = MiltonUiTokens.TextPrimary
                    ),
                    cursorBrush = SolidColor(MiltonUiTokens.AccentPrimary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        onRename(draft.trim().ifEmpty { group.name })
                        isRenaming = false
                    }),
                    modifier = Modifier
                        .weight(1f)
                        .tonalWellInput(focused = true)
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                        .focusRequester(focusRequester)
                )
                IconButton(
                    onClick = {
                        onRename(draft.trim().ifEmpty { group.name })
                        isRenaming = false
                    },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(Icons.Default.Check, "Confirm group rename", Modifier.size(14.dp), tint = MiltonUiTokens.AccentSuccess)
                }
            } else {
                Text(
                    text = "${group.name} ($memberCount)",
                    fontSize = MiltonUiTokens.TypeLabel,
                    fontWeight = FontWeight.SemiBold,
                    color = if (group.isVisible) MiltonUiTokens.TextPrimary else MiltonUiTokens.TextDisabled,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).clickable { onToggleCollapsed() }
                )
                Text(
                    text = "${(group.opacity.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                    fontFamily = MiltonUiTokens.MonoFontFamily,
                    fontSize = MiltonUiTokens.TypeMicro,
                    style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                    color = if (isOpacityDragging) MiltonUiTokens.AccentCoverageText else MiltonUiTokens.TextMuted
                )
            }
            Box {
                IconButton(onClick = { showMenu = true }, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.MoreVert, "Group options", Modifier.size(15.dp), tint = MiltonUiTokens.TextSecondary)
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    containerColor = MiltonUiTokens.Surface1,
                    tonalElevation = 0.dp,
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, MiltonUiTokens.Hairline),
                    shape = RoundedCornerShape(MiltonUiTokens.RadiusOuter),
                    modifier = Modifier.width(172.dp)
                ) {
                    CompactLayerMenuItem("Rename Group", MiltonUiTokens.TextPrimary,
                        icon = { Icon(Icons.Default.Edit, null, Modifier.size(14.dp), tint = MiltonUiTokens.TextSecondary) },
                        onClick = { showMenu = false; draft = group.name; isRenaming = true })
                    CompactLayerMenuItem("Move Group Up", MiltonUiTokens.TextPrimary,
                        icon = { Icon(Icons.Default.ArrowUpward, null, Modifier.size(14.dp), tint = MiltonUiTokens.TextSecondary) },
                        onClick = { showMenu = false; onMoveUp() })
                    CompactLayerMenuItem("Move Group Down", MiltonUiTokens.TextPrimary,
                        icon = { Icon(Icons.Default.ArrowDownward, null, Modifier.size(14.dp), tint = MiltonUiTokens.TextSecondary) },
                        onClick = { showMenu = false; onMoveDown() })
                    CompactLayerMenuItem("Ungroup", MiltonUiTokens.TextPrimary,
                        icon = { Icon(Icons.Default.Folder, null, Modifier.size(14.dp), tint = MiltonUiTokens.TextMuted) },
                        onClick = { showMenu = false; onUngroup() })
                }
            }
        }
        LayerOpacityBar(
            opacity = group.opacity,
            onSelectLayer = {},
            onOpacityChange = onOpacityChange,
            isDragging = isOpacityDragging,
            onDraggingChange = { isOpacityDragging = it },
            modifier = Modifier.fillMaxWidth().padding(start = 48.dp, end = 8.dp)
        )
    }
}
