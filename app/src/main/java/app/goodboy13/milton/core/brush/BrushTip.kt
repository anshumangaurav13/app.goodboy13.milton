package app.goodboy13.milton.core.brush

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Stored by name in preferences. Only in-memory dabs use the texture layer index. */
// Major axis as drawn by TipMasks, measured clockwise from positive canvas X.
enum class BrushTip(val label: String, val axisDegrees: Float = -30f) {
    ROUND("Round", 0f),
    GRAPHITE("Graphite"),
    FLAT_LEAD("Flat lead"),
    CHARCOAL("Charcoal"),
    POINTED("Pointed"),
    CHISEL("Chisel"),
    FILBERT("Filbert"),
    BRISTLE("Bristle", 90f),
    BALLPOINT("Ballpoint", 0f),
    // Append new paint tips at the end so existing ordinals remain stable.
    FLAT_BRUSH("Flat brush", 90f),
    ROUND_BRISTLE("Round bristle", 0f),
    PALETTE_KNIFE("Palette knife", 0f);

    // Narrow tips need more overlap when travelling across the short axis.
    fun spacing(requested: Float): Float = when (this) {
        CHISEL -> requested.coerceAtMost(0.055f)
        FLAT_BRUSH, PALETTE_KNIFE -> requested.coerceAtMost(0.045f)
        BRISTLE, BALLPOINT -> requested.coerceAtMost(0.08f)
        else -> requested
    }

    fun pack(engineMode: Int): Int {
        require(engineMode in 0..255)
        return (ordinal shl 8) or engineMode
    }

    companion object {
        fun fromName(name: String?) = entries.firstOrNull { it.name == name } ?: ROUND
        fun fromMode(mode: Int) = entries.getOrNull((mode ushr 8) and 0xff) ?: ROUND
    }
}

/**
 * Shared relief maps for GLES and the Studio previews. Red stores distance from
 * the core (1 at the edge), green stores pigment load. Keeping them separate
 * lets hardness soften the silhouette without filling in the bristle gaps.
 */
object TipMasks {
    const val SIZE = 256
    const val DISTANCE_RANGE = 1.5f
    private const val STRIDE = SIZE * SIZE * 2
    val layers: ByteArray by lazy {
        ByteArray(STRIDE * BrushTip.entries.size).also { bytes ->
            for (tip in BrushTip.entries) {
                for (row in 0 until SIZE) for (col in 0 until SIZE) {
                    val x = (col + 0.5f) * 2f / SIZE - 1f
                    val y = (row + 0.5f) * 2f / SIZE - 1f
                    val offset = tip.ordinal * STRIDE + (row * SIZE + col) * 2
                    writeSample(bytes, offset, tip, x, y)
                }
            }
        }
    }

    private fun length(x: Float, y: Float) = sqrt(x * x + y * y)

    private fun wornBlock(x: Float, y: Float, bevel: Float): Float {
        val a = abs(x)
        val b = abs(y)
        return max(max(a, b), (a + b) / (2f - bevel))
    }

    // Seeded value noise keeps worn edges irregular but identical on every replay.
    private fun speck(x: Int, y: Int): Float {
        var h = x * 374761393 + y * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 65535) / 32767.5f - 1f
    }

    private fun noise(x: Float, y: Float): Float {
        val fx = kotlin.math.floor(x).toInt()
        val fy = kotlin.math.floor(y).toInt()
        val tx = x - fx
        val ty = y - fy
        val a = speck(fx, fy) * (1f - tx) + speck(fx + 1, fy) * tx
        val b = speck(fx, fy + 1) * (1f - tx) + speck(fx + 1, fy + 1) * tx
        return a * (1f - ty) + b * ty
    }

    private fun writeSample(out: ByteArray, index: Int, tip: BrushTip, x: Float, y: Float) {
        // An angled edge makes cross strokes broader than strokes along the nib.
        val u = 0.8660254f * x - 0.5f * y
        val v = 0.5f * x + 0.8660254f * y
        var load = 1f
        val distance = when (tip) {
            BrushTip.ROUND -> length(x, y)
            BrushTip.GRAPHITE -> {
                val facet = wornBlock((u + 0.11f * v) / 0.86f, v / 0.74f, 0.56f)
                val chips = noise(13f * u, 14f * v) + 0.5f * noise(44f * x, 44f * y)
                load = 0.93f + 0.07f * chips
                facet + 0.045f * chips
            }
            BrushTip.FLAT_LEAD -> {
                val ridges = noise(33f * u, 3f * v) + 0.35f * noise(55f * u, 31f * v)
                load = 0.82f + 0.18f * ridges
                wornBlock(u / 0.92f, (v + 0.08f * u) / 0.44f, 0.36f) + 0.045f * ridges
            }
            BrushTip.CHARCOAL -> {
                val chips = noise(8f * u, 9f * v)
                val pits = noise(32f * x, 37f * y) + 0.5f * noise(51f * u, 57f * v)
                load = 0.74f + 0.21f * chips + 0.24f * pits
                wornBlock(u / 0.81f, v / 0.59f, 0.23f) + 0.12f * chips + 0.07f * pits
            }
            BrushTip.POINTED -> length(u / 0.97f, v / (0.56f - 0.26f * u))
            BrushTip.CHISEL -> {
                val a = abs(u) / 0.92f
                val b = abs(v) / 0.36f
                val a4 = a * a * a * a
                val b4 = b * b * b * b
                sqrt(sqrt(length(a4, b4)))
            }
            BrushTip.FILBERT -> {
                val end = (abs(u) - 0.32f).coerceAtLeast(0f)
                length(end / 0.63f, v / 0.69f) + 0.06f * noise(10f * x, 11f * y)
            }
            BrushTip.BRISTLE -> {
                val strand = y + 0.035f * x * x
                val tufts = noise(1.5f * x, 19f * strand)
                val hairs = noise(0.4f * x, 56f * strand)
                load = 0.83f + 0.30f * tufts + 0.23f * hairs
                wornBlock(x / 0.45f, y / 0.89f, 0.26f) + 0.13f * tufts + 0.11f * hairs
            }
            BrushTip.BALLPOINT -> {
                val r = length(x, y)
                val micro = noise(14f * x, 14f * y) * 0.018f
                // Socket-collar meniscus: slightly denser oil-paste ring near perimeter
                val rimBand = ((r - 0.58f) / 0.30f).coerceIn(0f, 1f)
                val rimBell = rimBand * (1f - ((r - 0.86f) / 0.22f).coerceIn(0f, 1f))
                load = (0.90f + 0.12f * rimBell + 0.04f * noise(24f * x, 24f * y)).coerceIn(0f, 1f)
                r + micro
            }
            BrushTip.FLAT_BRUSH -> {
                // Lush tapered hog-bristle flat aligned on Y axis (bar perpendicular to travel).
                val sx = abs(x) / 0.42f
                val sy = abs(y) / 0.90f
                val a4 = sx * sx * sx * sx
                val b4 = sy * sy * sy * sy
                val baseDist = sqrt(sqrt(a4 + b4))
                val edgeFeather = ((sx - 0.42f) / 0.58f).coerceIn(0f, 1f)
                val tufts = noise(2.2f * x, 13f * y)
                val hairs = noise(0.9f * x, 31f * y)
                // Dense creamy belly; bristle separation stays concentrated at outer feathered ends.
                load = (0.94f + 0.14f * edgeFeather * tufts + 0.10f * edgeFeather * hairs).coerceIn(0.68f, 1f)
                baseDist + (0.045f * tufts + 0.03f * hairs) * (0.35f + 0.65f * edgeFeather)
            }
            BrushTip.ROUND_BRISTLE -> {
                // Full round oil/acrylic bristle bundle with clustered organic tufts at the rim.
                val r = length(x, y)
                val ang = kotlin.math.atan2(y, x)
                val cluster = noise(kotlin.math.cos(ang) * 4.5f + x * 2f, kotlin.math.sin(ang) * 4.5f + y * 2f)
                val fine = noise(x * 16f, y * 16f)
                val rim = ((r - 0.40f) / 0.55f).coerceIn(0f, 1f)
                load = (0.92f + 0.14f * rim * cluster + 0.07f * fine).coerceIn(0.70f, 1f)
                r / 0.93f + (0.08f * cluster + 0.025f * fine) * rim
            }
            BrushTip.PALETTE_KNIFE -> {
                // Crisp beveled steel wedge for sharp block-ins and clean sculptural planes.
                val wx = abs(x) / 0.24f
                val wy = abs(y) / 0.94f
                val taper = (1f - 0.16f * wy).coerceAtLeast(0.4f)
                val edgeX = wx / taper
                val body = max(edgeX, wy)
                val micro = noise(5f * x, 12f * y) * 0.012f
                load = (0.96f + 0.04f * noise(2f * x, 18f * y)).coerceIn(0.88f, 1f)
                body + micro
            }
        }
        val bounded = max(distance, length(x, y) / 0.98f)
        out[index] = (bounded * 255f / DISTANCE_RANGE).roundToInt().coerceIn(0, 255).toByte()
        out[index + 1] = (load * 255f).roundToInt().coerceIn(0, 255).toByte()
    }

    /** CPU sampling for the small Studio thumbnails and simulated pressure stroke. */
    fun coverage(tip: BrushTip, x: Float, y: Float, hardness: Float, bleed: Float = 0f): Float {
        if (abs(x) >= 1f || abs(y) >= 1f) return 0f
        val col = ((x + 1f) * (SIZE / 2)).toInt().coerceAtMost(SIZE - 1)
        val row = ((y + 1f) * (SIZE / 2)).toInt().coerceAtMost(SIZE - 1)
        val index = tip.ordinal * STRIDE + (row * SIZE + col) * 2
        val data = layers
        val d = (data[index].toInt() and 255) * (DISTANCE_RANGE / 255f)
        val pigment = (data[index + 1].toInt() and 255) / 255f
        val t = ((1f - d - bleed) / (1f - hardness.coerceIn(0f, 0.99f))).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t) * pigment
    }
}
