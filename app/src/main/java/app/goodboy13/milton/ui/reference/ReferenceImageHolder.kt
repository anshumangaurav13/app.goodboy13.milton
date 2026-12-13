package app.goodboy13.milton.ui.reference

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SouthEast
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.core.storage.ImageImportDecoder
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Floating reference image item model with screen position and viewport transformation states.
 */
class ReferenceImageItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "REF",
    val imageBitmap: ImageBitmap,
    initialX: Float = 160f,
    initialY: Float = 140f,
    initialWidth: Float = 420f,
    initialHeight: Float = 320f
) {
    var offsetX by mutableFloatStateOf(initialX)
    var offsetY by mutableFloatStateOf(initialY)
    var widthPx by mutableFloatStateOf(initialWidth)
    var heightPx by mutableFloatStateOf(initialHeight)
    var isMinimized by mutableStateOf(false)

    var isFlipped by mutableStateOf(false)
    var imgPanX by mutableFloatStateOf(0f)
    var imgPanY by mutableFloatStateOf(0f)
    var imgZoom by mutableFloatStateOf(1.0f)
    var imgRotation by mutableFloatStateOf(0f)

    val isTransformed: Boolean
        get() = imgPanX != 0f || imgPanY != 0f || imgZoom != 1.0f || imgRotation != 0f || isFlipped

    fun resetTransform() {
        imgPanX = 0f
        imgPanY = 0f
        imgZoom = 1.0f
        imgRotation = 0f
        isFlipped = false
    }
}

/**
 * Memory-safe, EXIF-aware reference image loader using [ImageImportDecoder].
 * Call from Dispatchers.IO.
 */
object ReferenceImageLoader {
    fun loadFromUri(context: Context, uri: Uri): ReferenceImageItem? {
        val decoded = ImageImportDecoder.decodeUri(context, uri) ?: return null
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val imageBitmap = decoded.bitmap.asImageBitmap()
        val aspect = decoded.bitmap.width.toFloat() / decoded.bitmap.height.toFloat().coerceAtLeast(1f)
        val initW = 200f * density
        val initH = (initW / aspect).coerceIn(110f * density, 300f * density)

        return ReferenceImageItem(
            title = decoded.suggestedLayerName.ifBlank { "REF" },
            imageBitmap = imageBitmap,
            initialX = 76f * density,
            initialY = 64f * density,
            initialWidth = initW,
            initialHeight = initH
        )
    }
}

/**
 * Floating reference image overlay container.
 */
@Composable
fun ReferenceImageOverlay(
    referenceImages: List<ReferenceImageItem>,
    containerWidth: Int = 0,
    containerHeight: Int = 0,
    onBringToFront: (ReferenceImageItem) -> Unit,
    onRemove: (ReferenceImageItem) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        for (item in referenceImages) {
            key(item.id) {
                FloatingReferenceImageBox(
                    item = item,
                    containerWidth = containerWidth,
                    containerHeight = containerHeight,
                    onBringToFront = { onBringToFront(item) },
                    onClose = { onRemove(item) }
                )
            }
        }
    }
}

@Composable
fun FloatingReferenceImageBox(
    item: ReferenceImageItem,
    containerWidth: Int = 0,
    containerHeight: Int = 0,
    onBringToFront: () -> Unit,
    onClose: () -> Unit
) {
    val density = LocalDensity.current
    val minWidthPx = with(density) { 148.dp.toPx() }
    val minHeightPx = with(density) { 104.dp.toPx() }
    val headerHeightDp = 32.dp
    val headerHeightPx = with(density) { headerHeightDp.toPx() }
    val safeEdgeMarginPx = with(density) { 12.dp.toPx() }

    LaunchedEffect(containerWidth, containerHeight, item.widthPx, item.heightPx, item.isMinimized) {
        if (containerWidth > 0 && containerHeight > 0) {
            val effectiveW = if (item.isMinimized) with(density) { 140.dp.toPx() } else item.widthPx
            val effectiveH = if (item.isMinimized) with(density) { 36.dp.toPx() } else item.heightPx + headerHeightPx
            val maxX = (containerWidth - minOf(effectiveW, containerWidth * 0.8f)).coerceAtLeast(0f)
            val maxY = (containerHeight - minOf(effectiveH, containerHeight * 0.8f)).coerceAtLeast(0f)
            item.offsetX = item.offsetX.coerceIn(0f, maxX)
            item.offsetY = item.offsetY.coerceIn(0f, maxY)
        }
    }

    if (item.isMinimized) {
        val pillShape = RoundedCornerShape(999.dp)
        Surface(
            modifier = Modifier
                .offset { IntOffset(item.offsetX.roundToInt(), item.offsetY.roundToInt()) }
                .shadow(MiltonUiTokens.ElevationDock, pillShape)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        onBringToFront()
                    }
                }
                .pointerInput(containerWidth, containerHeight) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        if (containerWidth > 0 && containerHeight > 0) {
                            val maxX = (containerWidth - with(density) { 120.dp.toPx() }).coerceAtLeast(0f)
                            val maxY = (containerHeight - with(density) { 40.dp.toPx() }).coerceAtLeast(0f)
                            item.offsetX = (item.offsetX + dragAmount.x).coerceIn(0f, maxX)
                            item.offsetY = (item.offsetY + dragAmount.y).coerceIn(0f, maxY)
                        } else {
                            item.offsetX += dragAmount.x
                            item.offsetY += dragAmount.y
                        }
                    }
                },
            shape = pillShape,
            color = MiltonUiTokens.SurfaceWindow,
            border = BorderStroke(1.dp, MiltonUiTokens.BorderDefault)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Image(
                    bitmap = item.imageBitmap,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                        .border(1.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusChip))
                )
                Text(
                    text = item.title,
                    color = MiltonUiTokens.TextPrimary,
                    fontSize = MiltonUiTokens.TypeCaption,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 88.dp)
                )
                IconButton(
                    onClick = {
                        item.isMinimized = false
                        onBringToFront()
                    },
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                        .background(MiltonUiTokens.SurfaceControl)
                ) {
                    Icon(
                        Icons.Default.OpenInFull,
                        contentDescription = "Expand Reference",
                        tint = MiltonUiTokens.AccentPrimary,
                        modifier = Modifier.size(13.dp)
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Close Reference",
                        tint = MiltonUiTokens.TextMuted,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    } else {
        val widthDp = with(density) { item.widthPx.toDp() }
        val heightDp = with(density) { item.heightPx.toDp() }
        val windowShape = RoundedCornerShape(MiltonUiTokens.RadiusWindow)

        Column(
            modifier = Modifier
                .offset { IntOffset(item.offsetX.roundToInt(), item.offsetY.roundToInt()) }
                .width(widthDp)
                .height(heightDp + headerHeightDp)
                .shadow(MiltonUiTokens.ElevationPopover, windowShape)
                .clip(windowShape)
                .background(MiltonUiTokens.SurfaceWindow)
                .border(1.dp, MiltonUiTokens.BorderDefault, windowShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    onBringToFront()
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        onBringToFront()
                    }
                }
        ) {
            // Window Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(headerHeightDp)
                    .background(MiltonUiTokens.SurfaceHeader)
                    .pointerInput(containerWidth, containerHeight) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            if (containerWidth > 0 && containerHeight > 0) {
                                val maxX = (containerWidth - item.widthPx * 0.4f).coerceAtLeast(0f)
                                val maxY = (containerHeight - headerHeightPx).coerceAtLeast(0f)
                                item.offsetX = (item.offsetX + dragAmount.x).coerceIn(0f, maxX)
                                item.offsetY = (item.offsetY + dragAmount.y).coerceIn(0f, maxY)
                            } else {
                                item.offsetX += dragAmount.x
                                item.offsetY += dragAmount.y
                            }
                        }
                    }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    Icons.Default.DragIndicator,
                    contentDescription = "Move Window",
                    tint = MiltonUiTokens.TextMuted,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = item.title,
                    color = MiltonUiTokens.TextPrimary,
                    fontSize = MiltonUiTokens.TypeCaption,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = { item.isFlipped = !item.isFlipped },
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                        .background(if (item.isFlipped) MiltonUiTokens.AccentPrimaryContainer else Color.Transparent)
                ) {
                    Icon(
                        Icons.Default.Flip,
                        contentDescription = "Flip Reference",
                        tint = if (item.isFlipped) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }

                if (item.isTransformed) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                            .background(MiltonUiTokens.SurfaceControl)
                            .border(1.dp, MiltonUiTokens.BorderSubtle, RoundedCornerShape(MiltonUiTokens.RadiusChip))
                            .clickable { item.resetTransform() }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Fit Crop",
                                tint = MiltonUiTokens.AccentPrimary,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = "Fit",
                                color = MiltonUiTokens.AccentPrimary,
                                fontSize = MiltonUiTokens.TypeCaption,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { item.isMinimized = true },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        Icons.Default.Remove,
                        contentDescription = "Minimize Reference",
                        tint = MiltonUiTokens.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Close Reference",
                        tint = MiltonUiTokens.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // Image Viewport Container Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heightDp)
                    .clip(RoundedCornerShape(bottomStart = MiltonUiTokens.RadiusWindow, bottomEnd = MiltonUiTokens.RadiusWindow))
                    .clipToBounds()
                    .background(MiltonUiTokens.SurfaceInset)
                    .pointerInput(Unit) {
                        detectTransformGestures { centroid, pan, zoom, rotation ->
                            val oldZoom = item.imgZoom
                            val newZoom = (oldZoom * zoom).coerceIn(0.2f, 15f)
                            val effectiveZoomMultiplier = newZoom / oldZoom

                            item.imgRotation = (item.imgRotation + rotation) % 360f

                            val boxCenterX = item.widthPx * 0.5f
                            val boxCenterY = item.heightPx * 0.5f
                            val curImageCenterX = boxCenterX + item.imgPanX
                            val curImageCenterY = boxCenterY + item.imgPanY

                            val vx = centroid.x - curImageCenterX
                            val vy = centroid.y - curImageCenterY
                            val rad = Math.toRadians(rotation.toDouble())
                            val cosR = kotlin.math.cos(rad).toFloat()
                            val sinR = kotlin.math.sin(rad).toFloat()

                            val vxTrans = (vx * cosR - vy * sinR) * effectiveZoomMultiplier
                            val vyTrans = (vx * sinR + vy * cosR) * effectiveZoomMultiplier

                            item.imgPanX = (centroid.x - vxTrans + pan.x) - boxCenterX
                            item.imgPanY = (centroid.y - vyTrans + pan.y) - boxCenterY
                            item.imgZoom = newZoom
                        }
                    }
            ) {
                Image(
                    bitmap = item.imageBitmap,
                    contentDescription = item.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = item.imgPanX
                            translationY = item.imgPanY
                            scaleX = if (item.isFlipped) -item.imgZoom else item.imgZoom
                            scaleY = item.imgZoom
                            rotationZ = item.imgRotation
                        }
                )

                // Corner Resize Grip Handle
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(36.dp)
                        .pointerInput(containerWidth, containerHeight) {
                            val maxW = if (containerWidth > 0) (containerWidth - safeEdgeMarginPx).coerceAtLeast(minWidthPx) else 1600f
                            val maxH = if (containerHeight > 0) (containerHeight - headerHeightPx - safeEdgeMarginPx).coerceAtLeast(minHeightPx) else 1200f
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                item.widthPx = (item.widthPx + dragAmount.x).coerceIn(minWidthPx, maxW)
                                item.heightPx = (item.heightPx + dragAmount.y).coerceIn(minHeightPx, maxH)
                            }
                        }
                        .padding(6.dp),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    Icon(
                        Icons.Default.SouthEast,
                        contentDescription = "Resize Window",
                        tint = MiltonUiTokens.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
