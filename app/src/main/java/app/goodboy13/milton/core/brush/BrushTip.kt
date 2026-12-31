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
    PALETTE_KNIFE("Palette knife", 0f),
    FOUNTAIN_NIB("Fountain nib", -35f),
    STUB_NIB("Stub nib", -30f),
    DRY_CHARCOAL("Rough chalk", -25f);

    // Narrow tips need more overlap when travelling across the short axis.
    fun spacing(requested: Float): Float = when (this) {
        CHISEL, STUB_NIB -> requested.coerceAtMost(0.055f)
        FLAT_BRUSH, PALETTE_KNIFE -> requested.coerceAtMost(0.045f)
        FOUNTAIN_NIB -> requested.coerceAtMost(0.06f)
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
                val end = (abs(u) - 0.30f).coerceAtLeast(0f)
                val body = length(end / 0.64f, v / 0.68f)
                val strands = noise(1.6f * u, 18f * v) + 0.5f * noise(0.8f * u, 42f * v)
                val edge = ((body - 0.35f) / 0.65f).coerceIn(0f, 1f)
                load = (0.86f + 0.22f * strands * (0.35f + 0.65f * edge)).coerceIn(0.56f, 1f)
                body + (0.065f * noise(10f * x, 11f * y) + 0.035f * strands * edge)
            }
            BrushTip.BRISTLE -> {
                val strand = y + 0.035f * x * x
                val tufts = noise(1.5f * x, 19f * strand)
                val hairs = noise(0.4f * x, 56f * strand)
                load = (0.78f + 0.34f * tufts + 0.26f * hairs).coerceIn(0.32f, 1f)
                wornBlock(x / 0.45f, y / 0.89f, 0.26f) + 0.14f * tufts + 0.12f * hairs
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
                // Sculpted hog-bristle flat aligned on Y axis (bar perpendicular to travel X).
                val sx = abs(x) / 0.40f
                val sy = abs(y) / 0.92f
                val a4 = sx * sx * sx * sx
                val b4 = sy * sy * sy * sy
                val baseDist = sqrt(sqrt(a4 + b4))
                val edgeFeather = ((sx - 0.28f) / 0.72f).coerceIn(0f, 1f)
                val tufts = noise(1.8f * x, 17f * y)
                val hairs = noise(0.7f * x, 42f * y)
                val split = kotlin.math.sin(y * 28f + noise(2f * x, 6f * y) * 2.4f) * 0.5f + 0.5f
                // Distinct bristle channels persist across overlapping dabs without erasing paint mass.
                load = (0.82f + 0.26f * tufts + 0.18f * hairs - 0.24f * edgeFeather * (1f - split)).coerceIn(0.42f, 1f)
                baseDist + (0.075f * tufts + 0.045f * hairs) * (0.40f + 0.60f * edgeFeather)
            }
            BrushTip.ROUND_BRISTLE -> {
                // Full round oil/acrylic bristle bundle with clustered organic tufts & combed center relief.
                val r = length(x, y)
                val ang = kotlin.math.atan2(y, x)
                val cluster = noise(kotlin.math.cos(ang) * 5.2f + x * 2.2f, kotlin.math.sin(ang) * 5.2f + y * 2.2f)
                val fine = noise(x * 19f, y * 19f)
                val tufts = noise(x * 11f, y * 5f)
                val rim = ((r - 0.30f) / 0.65f).coerceIn(0f, 1f)
                load = (0.84f + 0.24f * cluster * rim + 0.14f * fine + 0.12f * tufts).coerceIn(0.46f, 1f)
                r / 0.94f + (0.11f * cluster + 0.04f * fine) * rim
            }
            BrushTip.PALETTE_KNIFE -> {
                // Crisp beveled steel wedge for sharp block-ins and sculpted impasto planes.
                val wx = abs(x) / 0.22f
                val wy = abs(y) / 0.94f
                val taper = (1f - 0.18f * wy).coerceAtLeast(0.42f)
                val edgeX = wx / taper
                val body = max(edgeX, wy)
                val micro = noise(5f * x, 14f * y) * 0.015f
                val scrape = noise(1.5f * x, 26f * y)
                val lip = ((edgeX - 0.55f) / 0.45f).coerceIn(0f, 1f)
                load = (0.90f + 0.09f * scrape + 0.10f * lip).coerceIn(0.76f, 1f)
                body + micro
            }
            BrushTip.FOUNTAIN_NIB -> {
                // Pointed almond/teardrop fountain-pen nib with crisp curved shoulders and tine relief.
                val ua = 0.819152f * x - 0.573576f * y // -35 deg
                val va = 0.573576f * x + 0.819152f * y
                val widthProfile = (0.48f - 0.24f * ua).coerceAtLeast(0.18f)
                val distNib = length(ua / 0.94f, va / widthProfile)
                val slit = ((0.065f - abs(va)) / 0.065f).coerceIn(0f, 1f) * ((ua - 0.05f) / 0.65f).coerceIn(0f, 1f)
                load = (1.0f - 0.06f * slit).coerceIn(0.88f, 1f)
                distNib
            }
            BrushTip.STUB_NIB -> {
                // Smoothly beveled 1.1mm italic stub nib for architectural and calligraphy strokes.
                val a = abs(u) / 0.92f
                val b = abs(v) / 0.30f
                val a6 = a * a * a * a * a * a
                val b6 = b * b * b * b * b * b
                val body = Math.pow((a6 + b6).toDouble(), 1.0 / 6.0).toFloat()
                val inkBand = 1f - 0.12f * ((abs(v) - 0.14f) / 0.16f).coerceIn(0f, 1f)
                load = (inkBand + 0.03f * noise(18f * u, 20f * v)).coerceIn(0.82f, 1f)
                body
            }
            BrushTip.DRY_CHARCOAL -> {
                // Fractured mineral pastel/conte stick with angular facets and deep chalk voids.
                val cu = 0.9063078f * x - 0.4226183f * y // -25 deg
                val cv = 0.4226183f * x + 0.9063078f * y
                val facet = wornBlock((cu + 0.09f * cv) / 0.88f, cv / 0.56f, 0.28f)
                val fracture = noise(6.5f * cu, 7.5f * cv)
                val pores = noise(27f * x, 31f * y) + 0.6f * noise(48f * cu, 53f * cv)
                load = (0.68f + 0.28f * fracture + 0.26f * pores).coerceIn(0.28f, 1f)
                facet + 0.14f * fracture + 0.08f * pores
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
