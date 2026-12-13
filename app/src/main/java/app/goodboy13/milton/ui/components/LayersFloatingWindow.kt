package app.goodboy13.milton.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.shadow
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
import androidx.compose.ui.text.font.FontFamily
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
import app.goodboy13.milton.core.layer.LayerManager
import app.goodboy13.milton.core.preferences.ToolPreferences
import app.goodboy13.milton.ui.palette.SwatchRow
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
    activeLayerId: Long,
    isTransformMode: Boolean = false,
    selectedTransformLayerIds: Set<Long> = emptySet(),
    onToggleTransformLayer: (Long) -> Unit = {},
    onSelectLayer: (Long) -> Unit,
    onAddLayer: () -> Unit,
    onImportImage: () -> Unit = {},
    onDeleteLayer: (Long) -> Unit,
    onMergeDownLayer: (Long) -> Unit = {},
    onClearLayer: (Long) -> Unit = {},
    onRenameLayer: (Long, String) -> Unit = { _, _ -> },
    onToggleVisibility: (Long, Boolean) -> Unit,
    onOpacityChange: (Long, Float) -> Unit,
    onMoveLayerUp: (Long) -> Unit,
    onMoveLayerDown: (Long) -> Unit,
    onReorderLayers: (List<Long>) -> Unit = {},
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

    val listState = rememberLazyListState()
    var listHeightPx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val edgeThreshold = with(density) { 40.dp.toPx() }
    val cardHeightPx = with(density) { 54.dp.toPx() }

    var draggingLayerId by remember { mutableStateOf<Long?>(null) }
    var dragTouchYInList by remember { mutableFloatStateOf(0f) }
    var dragGrabOffsetInCard by remember { mutableFloatStateOf(0f) }
    var dropSlotIndex by remember { mutableIntStateOf(-1) }
    var autoScrollSpeed by remember { mutableFloatStateOf(0f) }
    var layerPendingDelete by remember { mutableStateOf<Layer?>(null) }

    if (layerPendingDelete != null) {
        val target = layerPendingDelete!!
        AlertDialog(
            onDismissRequest = { layerPendingDelete = null },
            title = {
                Text(
                    text = "Delete Layer?",
                    color = MiltonUiTokens.TextPrimary,
                    fontSize = MiltonUiTokens.TypeTitle,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Delete \"${target.name}\" and all strokes on it?",
                    color = MiltonUiTokens.TextSecondary,
                    fontSize = MiltonUiTokens.TypeBody
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteLayer(target.id)
                        layerPendingDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MiltonUiTokens.AccentDestructive)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { layerPendingDelete = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = MiltonUiTokens.TextSecondary)
                ) {
                    Text("Cancel")
                }
            },
            containerColor = MiltonUiTokens.SurfaceDialog,
            shape = RoundedCornerShape(MiltonUiTokens.RadiusDialog)
        )
    }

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
        val list = currentReversedLayers
        val fromReversedIdx = list.indexOfFirst { it.id == draggingLayerId }
        val targetSlot = dropSlotIndex
        if (fromReversedIdx >= 0 && targetSlot >= 0) {
            val visualList = list.map { it.id }.toMutableList()
            val item = visualList.removeAt(fromReversedIdx)
            val insertIdx = if (targetSlot > fromReversedIdx) targetSlot - 1 else targetSlot
            visualList.add(insertIdx.coerceIn(0, visualList.size), item)
            onReorderLayers(visualList.reversed())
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

    MiltonPopoverSurface(
        shape = RoundedCornerShape(MiltonUiTokens.RadiusWindow),
        modifier = modifier.width(268.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiltonUiTokens.SurfaceHeader)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Layers",
                        fontSize = MiltonUiTokens.TypeSection,
                        fontWeight = FontWeight.Bold,
                        color = MiltonUiTokens.TextPrimary
                    )
                    Text(
                        text = "${layers.size}/${LayerManager.MAX_LAYERS}",
                        fontSize = MiltonUiTokens.TypeCaption,
                        fontFamily = FontFamily.Monospace,
                        color = MiltonUiTokens.TextMuted
                    )
                    if (isTransformMode) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                                .background(MiltonUiTokens.AccentPrimaryContainer)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "Multi (${selectedTransformLayerIds.size})",
                                fontSize = MiltonUiTokens.TypeCaption,
                                fontWeight = FontWeight.SemiBold,
                                color = MiltonUiTokens.AccentPrimarySoft
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = onImportImage,
                        enabled = canAdd,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddPhotoAlternate,
                            contentDescription = "Import Image Layer",
                            tint = if (canAdd) MiltonUiTokens.TextSecondary else MiltonUiTokens.TextDisabled,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = onAddLayer,
                        enabled = canAdd,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add Layer",
                            tint = if (canAdd) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextDisabled,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Layers",
                            tint = MiltonUiTokens.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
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
                            items = reversedLayers,
                            key = { _, layer -> layer.id }
                        ) { indexInReversed, layer ->
                            val isActive = (layer.id == activeLayerId)
                            val isTopmost = (indexInReversed == 0)
                            val isBottommost = (indexInReversed == reversedLayers.size - 1)
                            val isBeingDragged = (layer.id == draggingLayerId)

                            LayerCard(
                                layer = layer,
                                isActive = isActive,
                                isDimmed = isBeingDragged,
                                isTransformMode = isTransformMode,
                                isTransformChecked = selectedTransformLayerIds.contains(layer.id),
                                onToggleTransformCheck = { onToggleTransformLayer(layer.id) },
                                canDelete = canDelete,
                                canMergeDown = !isBottommost,
                                canMoveUp = !isTopmost,
                                canMoveDown = !isBottommost,
                                onSelect = { onSelectLayer(layer.id) },
                                onToggleVisibility = { onToggleVisibility(layer.id, !layer.isVisible) },
                                onOpacityChange = { onOpacityChange(layer.id, it) },
                                onRename = { newName -> onRenameLayer(layer.id, newName) },
                                onMergeDown = { onMergeDownLayer(layer.id) },
                                onClear = { onClearLayer(layer.id) },
                                onDelete = { layerPendingDelete = layer },
                                onMoveUp = { onMoveLayerUp(layer.id) },
                                onMoveDown = { onMoveLayerDown(layer.id) },
                                onTextInputActiveChanged = onTextInputActiveChanged,
                                onDragStart = { startOffset ->
                                    draggingLayerId = layer.id
                                    val itemInfo = listState.layoutInfo.visibleItemsInfo.find { it.key == layer.id }
                                    val initialY = (itemInfo?.offset?.toFloat() ?: 0f) + startOffset.y
                                    dragTouchYInList = initialY
                                    dragGrabOffsetInCard = startOffset.y
                                    dropSlotIndex = computeClosestSlot(initialY, currentReversedLayers.size)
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
                                    dropSlotIndex = computeClosestSlot(dragTouchYInList, currentReversedLayers.size)
                                },
                                onDragEnd = { finishDragReorder() },
                                onDragCancel = {
                                    // If disposed mid-scroll while dragging, still commit or cleanly reset
                                    if (draggingLayerId == layer.id) {
                                        finishDragReorder()
                                    }
                                }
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
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        if (draggingLayer != null) {
                            val cardY = (dragTouchYInList - dragGrabOffsetInCard)
                                .coerceIn(-8f, (listHeightPx - cardHeightPx).coerceAtLeast(0f))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        translationY = cardY
                                        scaleX = 1.02f
                                        scaleY = 1.02f
                                        shadowElevation = 16.dp.toPx()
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
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MiltonUiTokens.AccentPrimary)
                .shadow(
                    elevation = 8.dp,
                    shape = RoundedCornerShape(2.dp),
                    ambientColor = MiltonUiTokens.AccentPrimary,
                    spotColor = MiltonUiTokens.AccentPrimary
                )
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
                    fontSize = MiltonUiTokens.TypeCaption,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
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
            val initialHsv = remember(currentColorRgb) {
                val hsv = FloatArray(3)
                android.graphics.Color.colorToHSV(currentColorRgb, hsv)
                hsv
            }
            var hue by remember { mutableFloatStateOf(if (initialHsv[1] > 0.05f) initialHsv[0] else 40f) }
            var saturation by remember { mutableFloatStateOf(initialHsv[1]) }
            var value by remember { mutableFloatStateOf(initialHsv[2]) }

            LaunchedEffect(currentColorRgb) {
                val hsv = FloatArray(3)
                android.graphics.Color.colorToHSV(currentColorRgb, hsv)
                if (hsv[1] > 0.04f && hsv[2] > 0.04f) hue = hsv[0]
                if (hsv[2] > 0.04f) saturation = hsv[1]
                value = hsv[2]
            }

            val bgPresets = listOf(
                0xFFFFFFFF.toInt(),
                0xFFF6F4ED.toInt(),
                0xFFDDD9CE.toInt(),
                0xFF32353B.toInt(),
                0xFF181A1F.toInt()
            )

            val context = LocalContext.current
            val wheelMode = remember(showMenu) { ToolPreferences.loadColorWheelMode(context) }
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

                        HsvColorWheel(
                            hue = hue,
                            onHueChange = { hue = it },
                            saturation = saturation,
                            onSaturationChange = { saturation = it },
                            value = value,
                            onValueChange = { value = it },
                            onColorChanged = onColorChange,
                            wheelSize = 148.dp,
                            mode = wheelMode
                        )

                        HorizontalDivider(color = MiltonUiTokens.DividerSubtle, thickness = 1.dp)

                        SwatchRow(
                            colors = bgPresets,
                            activeColorInt = currentColorRgb,
                            onSelect = { colorInt ->
                                val hsv = FloatArray(3)
                                android.graphics.Color.colorToHSV(colorInt, hsv)
                                hue = hsv[0]
                                saturation = hsv[1]
                                value = hsv[2]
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
    isActive: Boolean,
    isDimmed: Boolean = false,
    isTransformMode: Boolean = false,
    isTransformChecked: Boolean = false,
    onToggleTransformCheck: () -> Unit = {},
    canDelete: Boolean,
    canMergeDown: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSelect: () -> Unit,
    onToggleVisibility: () -> Unit,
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
    onDragCancel: () -> Unit = {}
) {
    val rowBg = if (isActive) MiltonUiTokens.SurfaceCardSelected else MiltonUiTokens.SurfaceCard.copy(alpha = 0.55f)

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
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (isDimmed) 0.35f else 1.0f }
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .background(rowBg)
            .border(
                width = if (isActive) 1.dp else 0.5.dp,
                color = if (isActive) MiltonUiTokens.AccentPrimary.copy(alpha = 0.55f) else MiltonUiTokens.BorderSubtle,
                shape = RoundedCornerShape(MiltonUiTokens.RadiusControl)
            )
            .clickable { onSelect() }
            .padding(top = 6.dp, bottom = 4.dp, start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Active layer accent strip
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(2.dp))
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
                            .size(20.dp)
                            .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                            .background(if (isTransformChecked) MiltonUiTokens.AccentPrimaryContainer else MiltonUiTokens.SurfaceInset)
                            .border(
                                1.dp,
                                if (isTransformChecked) MiltonUiTokens.AccentPrimary else MiltonUiTokens.BorderDefault,
                                RoundedCornerShape(MiltonUiTokens.RadiusChip)
                            )
                            .clickable { onToggleTransformCheck() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isTransformChecked) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Include in Transform",
                                tint = MiltonUiTokens.TextPrimary,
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
                    Text(
                        text = "${(layer.opacity.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                        fontSize = MiltonUiTokens.TypeCaption,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        color = if (isOpacityDragging) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextMuted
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
                                .background(MiltonUiTokens.SurfaceInset, RoundedCornerShape(MiltonUiTokens.RadiusChip))
                                .padding(horizontal = 6.dp, vertical = 3.dp)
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
                        offset = DpOffset(x = (-130).dp, y = 4.dp),
                        containerColor = MiltonUiTokens.SurfacePopover,
                        border = BorderStroke(1.dp, MiltonUiTokens.BorderDefault),
                        shape = RoundedCornerShape(MiltonUiTokens.RadiusControl),
                        modifier = Modifier.width(164.dp)
                    ) {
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
                            color = MiltonUiTokens.DividerSubtle,
                            modifier = Modifier.padding(vertical = 3.dp, horizontal = 8.dp)
                        )
                        CompactLayerMenuItem(
                            text = "Clear Layer",
                            textColor = MiltonUiTokens.AccentCaution,
                            icon = {
                                ClearLayerIcon(tint = MiltonUiTokens.AccentCaution, modifier = Modifier.size(15.dp))
                            },
                            onClick = {
                                showActionsMenu = false
                                onClear()
                            }
                        )
                        CompactLayerMenuItem(
                            text = "Delete Layer",
                            textColor = if (canDelete) MiltonUiTokens.AccentDestructive else MiltonUiTokens.TextDisabled,
                            enabled = canDelete,
                            icon = {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = null,
                                    tint = if (canDelete) MiltonUiTokens.AccentDestructive else MiltonUiTokens.TextDisabled,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            onClick = {
                                showActionsMenu = false
                                onDelete()
                            }
                        )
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
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MiltonUiTokens.SurfaceInset)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(frac)
                    .background(
                        if (isDragging) MiltonUiTokens.AccentPrimary
                        else MiltonUiTokens.AccentPrimary.copy(alpha = 0.70f)
                    )
            )
        }

        val thumbSize = if (isDragging) 10.dp else 8.dp
        val thumbOffset = ((maxWidth * frac) - (thumbSize / 2)).coerceIn(0.dp, (maxWidth - thumbSize).coerceAtLeast(0.dp))
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(thumbSize)
                .clip(CircleShape)
                .background(if (isDragging) MiltonUiTokens.TextPrimary else MiltonUiTokens.AccentPrimarySoft)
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
