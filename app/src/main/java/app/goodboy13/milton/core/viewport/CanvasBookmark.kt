package app.goodboy13.milton.core.viewport

import app.goodboy13.milton.core.model.Vec2
import app.goodboy13.milton.core.model.WorldRect
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Resize-independent camera view snapshot anchored in world space so bookmarks
 * survive project reloads, orientation changes, and split-screen resizing.
 */
data class CanvasBookmark(
    val id: String,
    val name: String,
    val centerWorldX: Float,
    val centerWorldY: Float,
    val zoom: Float,
    val rotationDegrees: Float = 0f,
    val isFlippedHorizontally: Boolean = false
) {
    fun sanitized(): CanvasBookmark = copy(
        name = name.trim().ifEmpty { "View" },
        centerWorldX = if (centerWorldX.isFinite()) centerWorldX else 0f,
        centerWorldY = if (centerWorldY.isFinite()) centerWorldY else 0f,
        zoom = (if (zoom.isFinite()) zoom else 0.5f).coerceIn(MIN_ZOOM, MAX_ZOOM),
        rotationDegrees = normalizeRotation(if (rotationDegrees.isFinite()) rotationDegrees else 0f)
    )

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("centerWorldX", centerWorldX.toDouble())
        .put("centerWorldY", centerWorldY.toDouble())
        .put("zoom", zoom.toDouble())
        .put("rotationDegrees", rotationDegrees.toDouble())
        .put("isFlippedHorizontally", isFlippedHorizontally)

    companion object {
        const val MIN_ZOOM = 0.02f
        const val MAX_ZOOM = 50.0f
        const val MAX_BOOKMARKS = 32

        fun normalizeRotation(degrees: Float): Float {
            var rot = degrees % 360f
            if (rot > 180f) rot -= 360f
            if (rot <= -180f) rot += 360f
            return if (abs(rot) < 0.0001f) 0f else rot
        }

        fun fromJson(obj: JSONObject): CanvasBookmark? {
            val id = obj.optString("id").trim()
            if (id.isEmpty()) return null
            val name = obj.optString("name", "View")
            val cx = obj.optDouble("centerWorldX", Double.NaN).toFloat()
            val cy = obj.optDouble("centerWorldY", Double.NaN).toFloat()
            val zoom = obj.optDouble("zoom", Double.NaN).toFloat()
            val rot = obj.optDouble("rotationDegrees", 0.0).toFloat()
            val flipped = obj.optBoolean("isFlippedHorizontally", false)
            if (!cx.isFinite() || !cy.isFinite() || !zoom.isFinite() || !rot.isFinite()) return null
            return CanvasBookmark(id, name, cx, cy, zoom, rot, flipped).sanitized()
        }

        fun easeOutCubic(rawT: Float): Float {
            val t = rawT.coerceIn(0f, 1f)
            val inv = 1f - t
            return 1f - inv * inv * inv
        }

        /**
         * Interpolates world center linearly, zoom in log space, and rotation along the shortest arc.
         * Keeps flip state at [target]'s value so pan/zoom directions match the destination frame.
         */
        fun interpolate(start: CanvasBookmark, target: CanvasBookmark, rawT: Float): CanvasBookmark {
            val e = easeOutCubic(rawT)
            val z0 = start.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
            val z1 = target.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
            val deltaRot = normalizeRotation(target.rotationDegrees - start.rotationDegrees)
            return CanvasBookmark(
                id = target.id,
                name = target.name,
                centerWorldX = start.centerWorldX + (target.centerWorldX - start.centerWorldX) * e,
                centerWorldY = start.centerWorldY + (target.centerWorldY - start.centerWorldY) * e,
                zoom = exp(ln(z0) + (ln(z1) - ln(z0)) * e).coerceIn(MIN_ZOOM, MAX_ZOOM),
                rotationDegrees = normalizeRotation(start.rotationDegrees + deltaRot * e),
                isFlippedHorizontally = target.isFlippedHorizontally
            )
        }

        fun computeFitView(
            tileBounds: List<WorldRect>,
            screenWidth: Int,
            screenHeight: Int,
            name: String = "Fit"
        ): CanvasBookmark? {
            if (tileBounds.isEmpty() || screenWidth <= 0 || screenHeight <= 0) return null
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (r in tileBounds) {
                minX = min(minX, r.left)
                minY = min(minY, r.top)
                maxX = max(maxX, r.right)
                maxY = max(maxY, r.bottom)
            }
            val w = (maxX - minX).coerceAtLeast(1f)
            val h = (maxY - minY).coerceAtLeast(1f)
            val zoom = min(screenWidth / (w * 1.15f), screenHeight / (h * 1.15f))
                .coerceIn(MIN_ZOOM, 2.0f)
            return CanvasBookmark(
                id = "fit",
                name = name,
                centerWorldX = (minX + maxX) * 0.5f,
                centerWorldY = (minY + maxY) * 0.5f,
                zoom = zoom,
                rotationDegrees = 0f,
                isFlippedHorizontally = false
            )
        }
    }
}

/**
 * Aspect-preserving world-to-minimap projection shared by the optional Navigator overlay and tests.
 */
data class NavigatorProjection(
    val worldBounds: WorldRect,
    val aspectWidth: Float,
    val aspectHeight: Float
) {
    fun worldToNorm(worldX: Float, worldY: Float): Vec2 {
        val w = (worldBounds.right - worldBounds.left).coerceAtLeast(1f)
        val h = (worldBounds.bottom - worldBounds.top).coerceAtLeast(1f)
        return Vec2(
            x = (worldX - worldBounds.left) / w,
            y = (worldY - worldBounds.top) / h
        )
    }

    fun normToWorld(normX: Float, normY: Float): Vec2 {
        val w = (worldBounds.right - worldBounds.left).coerceAtLeast(1f)
        val h = (worldBounds.bottom - worldBounds.top).coerceAtLeast(1f)
        return Vec2(
            x = worldBounds.left + normX.coerceIn(0f, 1f) * w,
            y = worldBounds.top + normY.coerceIn(0f, 1f) * h
        )
    }

    companion object {
        fun compute(
            tileBounds: List<WorldRect>,
            viewportBounds: WorldRect,
            bookmarks: List<CanvasBookmark>,
            viewAspect: Float
        ): NavigatorProjection {
            var minX = viewportBounds.left
            var minY = viewportBounds.top
            var maxX = viewportBounds.right
            var maxY = viewportBounds.bottom

            for (r in tileBounds) {
                minX = min(minX, r.left)
                minY = min(minY, r.top)
                maxX = max(maxX, r.right)
                maxY = max(maxY, r.bottom)
            }
            for (b in bookmarks) {
                minX = min(minX, b.centerWorldX)
                minY = min(minY, b.centerWorldY)
                maxX = max(maxX, b.centerWorldX)
                maxY = max(maxY, b.centerWorldY)
            }

            val rawW = (maxX - minX).coerceAtLeast(512f)
            val rawH = (maxY - minY).coerceAtLeast(512f)
            val padX = rawW * 0.10f
            val padY = rawH * 0.10f
            var spanW = rawW + padX * 2f
            var spanH = rawH + padY * 2f
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            val targetAspect = viewAspect.coerceIn(0.4f, 4.0f)
            if (spanW / spanH < targetAspect) {
                spanW = spanH * targetAspect
            } else {
                spanH = spanW / targetAspect
            }
            return NavigatorProjection(
                worldBounds = WorldRect(cx - spanW * 0.5f, cy - spanH * 0.5f, cx + spanW * 0.5f, cy + spanH * 0.5f),
                aspectWidth = spanW,
                aspectHeight = spanH
            )
        }
    }
}

/**
 * Snapshot of populated artwork tiles (world rects) and the current viewport quad for the Navigator.
 */
data class NavigatorSnapshot(
    val populatedTiles: List<WorldRect> = emptyList(),
    val viewportCorners: List<Vec2> = emptyList(),
    val viewportBounds: WorldRect = WorldRect(-512f, -512f, 512f, 512f)
)
