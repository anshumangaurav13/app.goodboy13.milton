package app.goodboy13.milton.core.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import app.goodboy13.milton.core.layer.LayerManager
import app.goodboy13.milton.core.native.MiltonNative
import app.goodboy13.milton.core.tile.TileCoord
import app.goodboy13.milton.core.viewport.Viewport
import app.goodboy13.milton.core.memory.DirectBufferPool
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * High-performance export engine that renders the visible canvas area at 1:1 canvas resolution.
 */
object CanvasExportEngine {
    private const val TAG = "CanvasExportEngine"

    /**
     * Composites visible tiles across all visible layers into a Bitmap at 1:1 canvas resolution,
     * faithfully reproducing canvas rotation, zoom, horizontal flip, and screen framing with zero tile seams.
     */
    fun renderVisibleAreaToBitmap(
        viewport: Viewport,
        layerManager: LayerManager,
        backgroundColorRgb: Int,
        storageManager: DocumentStorageManager? = null,
        maxDimension: Int = 4096,
        groups: Map<Long, app.goodboy13.milton.core.layer.LayerGroup> = emptyMap()
    ): Bitmap {
        val screenW = viewport.screenWidth.toFloat()
        val screenH = viewport.screenHeight.toFloat()

        val rawWidth = (screenW / viewport.zoom).roundToInt().coerceAtLeast(64)
        val rawHeight = (screenH / viewport.zoom).roundToInt().coerceAtLeast(64)

        // Scale proportionally if exceeds maximum memory dimensions
        val scale = if (rawWidth > maxDimension || rawHeight > maxDimension) {
            val maxRaw = maxOf(rawWidth, rawHeight).toFloat()
            maxDimension / maxRaw
        } else {
            1.0f
        }

        val width = (rawWidth * scale).roundToInt().coerceIn(64, maxDimension)
        val height = (rawHeight * scale).roundToInt().coerceIn(64, maxDimension)

        Log.i(TAG, "Exporting visible canvas area: screen=($screenW x $screenH), world=($rawWidth x $rawHeight) -> export=($width x $height), scale=$scale, rot=${viewport.rotationDegrees}")

        val outputBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outputBitmap)

        // 1. Fill background with canvas paper color
        canvas.drawColor(backgroundColorRgb)

        // Compute 4 screen corners in world space
        val p0 = viewport.screenToWorld(0f, 0f)
        val p1 = viewport.screenToWorld(screenW, 0f)
        val p2 = viewport.screenToWorld(screenW, screenH)
        val p3 = viewport.screenToWorld(0f, screenH)

        val minX = minOf(p0.x, p1.x, p2.x, p3.x)
        val maxX = maxOf(p0.x, p1.x, p2.x, p3.x)
        val minY = minOf(p0.y, p1.y, p2.y, p3.y)
        val maxY = maxOf(p0.y, p1.y, p2.y, p3.y)
        val bounds = app.goodboy13.milton.core.model.WorldRect(minX, minY, maxX, maxY)

        // Transformation matrix: world coordinates -> export bitmap coordinates
        val worldToExportMatrix = android.graphics.Matrix()
        val srcPts = floatArrayOf(
            p0.x, p0.y,
            p1.x, p1.y,
            p3.x, p3.y
        )
        val dstPts = floatArrayOf(
            0f, 0f,
            width.toFloat(), 0f,
            0f, height.toFloat()
        )
        worldToExportMatrix.setPolyToPoly(srcPts, 0, dstPts, 0, 3)

        val tempTileBitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        // Disable anti-alias and filter bitmap to prevent transparent border bleeding & tile seams
        val paint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
        }
        val srcAtopPaint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }
        val tileMatrix = android.graphics.Matrix()

        DirectBufferPool.useBuffer { tileBuffer ->
            // 2. Composite visible layers bottom-to-top, respecting clipping masks and groups
            val allLayers = layerManager.layers
            val runs = app.goodboy13.milton.core.layer.LayerCompositing.buildRenderRuns(allLayers.map { it.isClippingMask })

            fun drawLayerInto(targetCanvas: Canvas, layer: app.goodboy13.milton.core.layer.Layer, alpha: Float, drawPaint: Paint) {
                val visibleTiles = layer.tileMap.getVisibleTiles(bounds, maxRestores = Int.MAX_VALUE)
                if (visibleTiles.isEmpty()) return
                drawPaint.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
                for (tile in visibleTiles) {
                    if (!tile.hasContent) continue
                    val rawPixels: ByteArray? = try {
                        storageManager?.getTileBytes(layer.id, tile.coord.tx, tile.coord.ty, layer.tileMap.cacheDir)
                            ?: if (tile.isOnDisk && layer.tileMap.cacheDir != null) {
                                val bytes = ByteArray(TileCoord.TILE_SIZE * TileCoord.TILE_SIZE * 4)
                                if (MiltonNative.swapReadTile(layer.tileMap.cacheDir.absolutePath, 0L, tile.coord.tx, tile.coord.ty, bytes)) {
                                    bytes
                                } else null
                            } else null
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to read pixels for tile ${tile.coord}: ${e.message}")
                        null
                    }
                    if (rawPixels == null || rawPixels.isEmpty()) continue
                    val flipped = flipPixelsVertically(rawPixels, 512, 512)
                    tileBuffer.position(0)
                    tileBuffer.put(flipped)
                    tileBuffer.position(0)
                    tempTileBitmap.copyPixelsFromBuffer(tileBuffer)
                    tileMatrix.reset()
                    tileMatrix.postTranslate(tile.coord.worldLeft, tile.coord.worldTop)
                    tileMatrix.postConcat(worldToExportMatrix)
                    targetCanvas.drawBitmap(tempTileBitmap, tileMatrix, drawPaint)
                }
            }

            for (run in runs) {
                val baseLayer = allLayers[run.baseIndex]
                val baseAlpha = app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(baseLayer, groups)
                if (baseAlpha <= 0.001f) continue

                if (run.clippedIndices.isEmpty()) {
                    drawLayerInto(canvas, baseLayer, baseAlpha, paint)
                } else {
                    val groupBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    val groupCanvas = Canvas(groupBmp)
                    drawLayerInto(groupCanvas, baseLayer, baseAlpha, paint)
                    for (cIdx in run.clippedIndices) {
                        val cl = allLayers[cIdx]
                        val cAlpha = app.goodboy13.milton.core.layer.LayerCompositing.effectiveOpacity(cl, groups)
                        if (cAlpha <= 0.001f) continue
                        val layerBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        val layerCanvas = Canvas(layerBmp)
                        drawLayerInto(layerCanvas, cl, cAlpha, paint)
                        srcAtopPaint.alpha = 255
                        groupCanvas.drawBitmap(layerBmp, 0f, 0f, srcAtopPaint)
                        layerBmp.recycle()
                    }
                    paint.alpha = 255
                    canvas.drawBitmap(groupBmp, 0f, 0f, paint)
                    groupBmp.recycle()
                }
            }
        }

        tempTileBitmap.recycle()
        return outputBitmap
    }

    private fun flipPixelsVertically(src: ByteArray, width: Int, height: Int): ByteArray {
        val expectedSize = width * height * 4
        if (src.size < expectedSize) {
            Log.w(TAG, "flipPixelsVertically: buffer size ${src.size} < expected $expectedSize")
            return src
        }
        val dst = ByteArray(src.size)
        val success = try {
            MiltonNative.flipPixelsVertically(src, width, height, dst)
        } catch (e: Throwable) {
            false
        }
        return if (success) dst else src
    }

    /**
     * Saves exported image into local application cache folder for immediate sharing.
     */
    fun saveToExportCache(
        context: Context,
        bitmap: Bitmap,
        filename: String,
        format: Bitmap.CompressFormat,
        quality: Int = 95
    ): File {
        val exportDir = File(context.cacheDir, "exports")
        exportDir.mkdirs()
        val file = File(exportDir, filename)

        FileOutputStream(file).use { out ->
            bitmap.compress(format, quality, out)
        }
        return file
    }

    /**
     * Saves exported image directly into Android device Public Pictures/Milton directory
     * so it immediately appears in the user's Gallery / Photos app.
     */
    fun saveToPublicPictures(
        context: Context,
        bitmap: Bitmap,
        filename: String,
        isPng: Boolean
    ): Uri? {
        val mimeType = if (isPng) "image/png" else "image/jpeg"
        val format = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val quality = if (isPng) 100 else 94

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Milton")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null

        try {
            val out = resolver.openOutputStream(uri)
                ?: throw IllegalStateException("ContentResolver returned null OutputStream for $uri")
            out.use { stream ->
                bitmap.compress(format, quality, stream)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            return uri
        } catch (e: Exception) {
            Log.e(TAG, "Error saving to MediaStore", e)
            resolver.delete(uri, null, null)
            return null
        }
    }

    /**
     * Saves exported .milton archive to device Public Downloads/Milton folder.
     */
    fun saveToPublicDownloads(
        context: Context,
        file: File,
        filename: String
    ): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, filename)
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Milton")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
        }

        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        } else {
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val miltonDir = File(downloadsDir, "Milton").apply { mkdirs() }
            val target = File(miltonDir, filename)
            file.copyTo(target, overwrite = true)
            Uri.fromFile(target)
        } ?: return null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val out = resolver.openOutputStream(uri)
                    ?: throw IllegalStateException("ContentResolver returned null OutputStream for $uri")
                out.use { stream ->
                    file.inputStream().use { it.copyTo(stream) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                Log.e(TAG, "Error saving to Downloads", e)
                resolver.delete(uri, null, null)
                return null
            }
        }
        return uri
    }

    /**
     * Creates an Android Share Sheet Intent for an exported file using FileProvider.
     */
    fun createShareIntent(context: Context, file: File, mimeType: String, title: String): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
