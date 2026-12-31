package app.goodboy13.milton.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.goodboy13.milton.core.viewport.CanvasBookmark
import app.goodboy13.milton.core.viewport.NavigatorProjection
import app.goodboy13.milton.core.viewport.NavigatorSnapshot
import app.goodboy13.milton.ui.theme.FloatingSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens

/**
 * Compact optional Navigator minimap for locating distant artwork tiles and saved bookmarks.
 * Pure vector projection over populated tile footprints (zero GPU readback).
 */
@Composable
fun CanvasNavigatorOverlay(
    snapshot: NavigatorSnapshot,
    bookmarks: List<CanvasBookmark>,
    onPanToWorld: (Float, Float) -> Unit,
    onFitArtwork: (Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val mapW = 152.dp
    val mapH = 104.dp
    val projection = remember(snapshot, bookmarks) {
        NavigatorProjection.compute(
            tileBounds = snapshot.populatedTiles,
            viewportBounds = snapshot.viewportBounds,
            bookmarks = bookmarks,
            viewAspect = mapW.value / mapH.value
        )
    }
    val currentProjection by rememberUpdatedState(projection)
    val currentOnPan by rememberUpdatedState(onPanToWorld)

    val tileColor = MiltonUiTokens.TextSecondary.copy(alpha = 0.45f)
    val frameColor = MiltonUiTokens.AccentPrimary
    val bookmarkColor = MiltonUiTokens.AccentCoverage
    val mapBg = MiltonUiTokens.SurfaceInset
    val gridColor = MiltonUiTokens.Hairline

    FloatingSurface(
        radius = MiltonUiTokens.RadiusOuter,
        modifier = modifier.width(mapW + 12.dp)
    ) {
        Column(
            modifier = Modifier.padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "NAVIGATOR",
                    fontFamily = MiltonUiTokens.MonoFontFamily,
                    fontSize = MiltonUiTokens.TypeMicro,
                    fontWeight = FontWeight.SemiBold,
                    color = MiltonUiTokens.TextMuted
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                            .detentClickable(enabled = snapshot.populatedTiles.isNotEmpty()) {
                                onFitArtwork(!reducedMotion)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CenterFocusStrong,
                            contentDescription = "Fit all artwork",
                            tint = if (snapshot.populatedTiles.isNotEmpty()) MiltonUiTokens.TextSecondary else MiltonUiTokens.TextDisabled,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                            .detentClickable(onClick = onClose),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Hide Navigator",
                            tint = MiltonUiTokens.TextMuted,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .width(mapW)
                    .height(mapH)
                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                    .background(mapBg)
                    .pointerInput(Unit) {
                        detectTapGestures { pos ->
                            val nx = (pos.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            val ny = (pos.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            val world = currentProjection.normToWorld(nx, ny)
                            currentOnPan(world.x, world.y)
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val nx = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            val ny = (change.position.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            val world = currentProjection.normToWorld(nx, ny)
                            currentOnPan(world.x, world.y)
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Origin crosshair
                    val origin = projection.worldToNorm(0f, 0f)
                    if (origin.x in 0f..1f) {
                        drawLine(
                            gridColor,
                            Offset(origin.x * size.width, 0f),
                            Offset(origin.x * size.width, size.height),
                            strokeWidth = 1f
                        )
                    }
                    if (origin.y in 0f..1f) {
                        drawLine(
                            gridColor,
                            Offset(0f, origin.y * size.height),
                            Offset(size.width, origin.y * size.height),
                            strokeWidth = 1f
                        )
                    }

                    // Populated artwork tiles
                    for (rect in snapshot.populatedTiles) {
                        val p0 = projection.worldToNorm(rect.left, rect.top)
                        val p1 = projection.worldToNorm(rect.right, rect.bottom)
                        val left = p0.x * size.width
                        val top = p0.y * size.height
                        val w = ((p1.x - p0.x) * size.width).coerceAtLeast(2f)
                        val h = ((p1.y - p0.y) * size.height).coerceAtLeast(2f)
                        drawRect(color = tileColor, topLeft = Offset(left, top), size = Size(w, h))
                    }

                    // Bookmark pins
                    for (bm in bookmarks) {
                        val pt = projection.worldToNorm(bm.centerWorldX, bm.centerWorldY)
                        drawCircle(
                            color = bookmarkColor,
                            radius = 3.5f,
                            center = Offset(pt.x * size.width, pt.y * size.height)
                        )
                    }

                    // Current viewport outline quad
                    val corners = snapshot.viewportCorners
                    if (corners.size == 4) {
                        val path = Path()
                        corners.forEachIndexed { idx, corner ->
                            val pt = projection.worldToNorm(corner.x, corner.y)
                            val x = pt.x * size.width
                            val y = pt.y * size.height
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        path.close()
                        drawPath(path, color = frameColor, style = Stroke(width = 2f))
                    }
                }
            }
        }
    }
}
