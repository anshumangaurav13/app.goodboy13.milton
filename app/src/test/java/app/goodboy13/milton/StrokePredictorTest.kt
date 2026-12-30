package app.goodboy13.milton

import app.goodboy13.milton.core.brush.BrushEngine
import app.goodboy13.milton.core.brush.BrushProperties
import app.goodboy13.milton.core.brush.StrokePredictor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokePredictorTest {

    @Test
    fun testPredictionBridgesStreamLineLag() {
        val props = BrushProperties(
            size = 24f,
            opacity = 0.8f,
            spacing = 0.2f
        )
        val engine = BrushEngine(props)
        engine.stabilizer = 0.65f
        val state = FloatArray(12)

        engine.startStroke(0f, 0f, 0.8f, 0L)
        engine.addPoint(120f, 0f, 0.8f, 16L)

        assertTrue(engine.getPredictionState(state))
        val smoothedX = state[0]
        val rawX = state[2]
        assertTrue("StreamLine smoothed tail ($smoothedX) should lag behind raw stylus ($rawX)", smoothedX < rawX)

        val pred = StrokePredictor.buildPrediction(
            state = state,
            stabilizer = engine.stabilizer,
            zoom = 1.0f,
            colorRgb = props.colorRgb,
            brushMode = props.brushMode,
            pressure = 0.8f
        )
        assertNotNull(pred)
        assertEquals(smoothedX, pred!!.p1x, 0.001f)
        assertTrue("Prediction endpoint (${pred.p2x}) must reach or lead raw stylus ($rawX)", pred.p2x >= rawX)
        assertTrue(pred.radius > 0f)
        assertTrue(pred.alpha > 0f)
    }

    @Test
    fun testPredictionReturnsNullWhenStationaryAtStart() {
        val engine = BrushEngine(BrushProperties(size = 20f))
        engine.stabilizer = 0.5f
        val state = FloatArray(12)
        engine.startStroke(50f, 50f, 0.5f, 0L)

        assertTrue(engine.getPredictionState(state))
        val pred = StrokePredictor.buildPrediction(
            state = state,
            stabilizer = engine.stabilizer,
            zoom = 1.0f,
            colorRgb = 0,
            brushMode = 1,
            pressure = 0.5f
        )
        assertNull("Zero distance gap should not generate prediction", pred)
    }
}
