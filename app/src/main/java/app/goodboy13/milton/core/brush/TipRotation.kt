package app.goodboy13.milton.core.brush

import kotlin.math.roundToInt

/** Clockwise rotation from the original stamp, or an offset from the pen's lean. */
data class TipRotation(val degrees: Float = 0f, val followStylus: Boolean = false) {
    init {
        require(degrees in 0f..360f)
    }

    companion object {
        val DEFAULT = TipRotation()

        // The native ring stores tenths of a degree in the high half of the mode.
        fun encode(degrees: Float): Int = ((degrees % 360f) * 10f).roundToInt().mod(3600)
        fun fromMode(mode: Int): Float = (mode ushr 16) / 10f

        fun restore(degrees: Float, followStylus: Boolean) =
            TipRotation(if (degrees in 0f..360f) degrees else 0f, followStylus)
    }
}

/** A new stroke starts at the fixed rotation until a reliable azimuth is available. */
class TipOrientation {
    private var settings = TipRotation.DEFAULT
    private var axisDegrees = 0f
    private var lastDegrees = 0f
    private var tracking = false

    fun begin(tip: BrushTip, rotation: TipRotation, hasOrientation: Boolean) {
        settings = when {
            tip == BrushTip.ROUND || tip == BrushTip.BALLPOINT -> TipRotation.DEFAULT
            hasOrientation -> rotation
            else -> rotation.copy(followStylus = false)
        }
        axisDegrees = tip.axisDegrees
        lastDegrees = settings.degrees
        tracking = false
    }

    fun sample(tiltRad: Float, azimuthRad: Float, canvasDegrees: Float, flipped: Boolean): Float {
        if (!settings.followStylus) return lastDegrees
        // Hysteresis around vertical prevents noisy azimuth readings spinning the tip.
        tracking = azimuthRad.isFinite() && tiltRad >= (if (tracking) 0.07f else 0.12f)
        if (tracking) {
            // Android measures clockwise from up. Undo the viewport flip before rotation.
            val fromUp = Math.toDegrees(azimuthRad.toDouble()).toFloat()
            val world = (if (flipped) -fromUp else fromUp) - 90f - canvasDegrees
            lastDegrees = (world - axisDegrees + settings.degrees).mod(360f)
        }
        return lastDegrees
    }
}
