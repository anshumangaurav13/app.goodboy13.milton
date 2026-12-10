package app.goodboy13.milton.core.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Decodes user-selected images safely on background threads for tracing import.
 * Handles EXIF orientation, bounded downsampling, and premultiplied ARGB_8888 output
 * suitable for immediate OpenGL texture upload.
 */
object ImageImportDecoder {
    private const val TAG = "ImageImportDecoder"
    private const val MAX_IMPORT_DIMENSION = 2560

    data class DecodedImage(
        val bitmap: Bitmap,
        val suggestedLayerName: String
    )

    fun decodeUri(context: Context, uri: Uri): DecodedImage? {
        return try {
            val resolver = context.contentResolver
            val suggestedName = queryDisplayName(context, uri)

            val exifOrientation = resolver.openInputStream(uri)?.use { stream ->
                try {
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } catch (_: Exception) {
                    ExifInterface.ORIENTATION_NORMAL
                }
            } ?: ExifInterface.ORIENTATION_NORMAL

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return null
            }

            val sampleSize = computeInSampleSize(
                boundsOpts.outWidth,
                boundsOpts.outHeight,
                MAX_IMPORT_DIMENSION
            )

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inPremultiplied = true
            }
            var bitmap = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            // Apply EXIF rotation / flip and downscale proportionally to MAX_IMPORT_DIMENSION
            val oriented = applyExifAndScale(bitmap, exifOrientation, MAX_IMPORT_DIMENSION)
            if (oriented !== bitmap) {
                bitmap.recycle()
                bitmap = oriented
            }

            // Guarantee premultiplied ARGB_8888 for OpenGL texImage2D blending
            if (bitmap.config != Bitmap.Config.ARGB_8888 || !bitmap.isPremultiplied) {
                val converted = bitmap.copy(Bitmap.Config.ARGB_8888, false)
                if (converted != null) {
                    if (!converted.isPremultiplied) {
                        converted.isPremultiplied = true
                    }
                    bitmap.recycle()
                    bitmap = converted
                }
            }

            DecodedImage(bitmap = bitmap, suggestedLayerName = suggestedName)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode imported image: $uri", e)
            null
        }
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val maxSide = max(width, height)
        while ((maxSide / (sample * 2)) >= maxDim) {
            sample *= 2
        }
        return sample
    }

    private fun applyExifAndScale(src: Bitmap, orientation: Int, maxDim: Int): Bitmap {
        val matrix = Matrix()
        var needsTransform = false

        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> {
                matrix.postRotate(90f); needsTransform = true
            }
            ExifInterface.ORIENTATION_ROTATE_180 -> {
                matrix.postRotate(180f); needsTransform = true
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> {
                matrix.postRotate(270f); needsTransform = true
            }
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> {
                matrix.preScale(-1f, 1f); needsTransform = true
            }
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.preScale(1f, -1f); needsTransform = true
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.preScale(-1f, 1f); matrix.postRotate(270f); needsTransform = true
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.preScale(-1f, 1f); matrix.postRotate(90f); needsTransform = true
            }
        }

        val currentMax = max(src.width, src.height)
        if (currentMax > maxDim) {
            val scale = maxDim.toFloat() / currentMax.toFloat()
            matrix.postScale(scale, scale)
            needsTransform = true
        }

        if (!needsTransform) return src

        val outW = (src.width * (if (currentMax > maxDim) maxDim.toFloat() / currentMax else 1f))
            .roundToInt().coerceAtLeast(1)
        return try {
            Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        } catch (e: Exception) {
            Log.w(TAG, "Matrix transform failed for $outW", e)
            src
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val raw = cursor.getString(idx)?.trim()
                        if (!raw.isNullOrEmpty()) {
                            val dotIdx = raw.lastIndexOf('.')
                            val base = if (dotIdx > 0) raw.substring(0, dotIdx) else raw
                            val cleaned = base.trim()
                            if (cleaned.isNotEmpty()) {
                                return cleaned.take(24)
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Fall back to default label
        }
        return "Imported Image"
    }
}
