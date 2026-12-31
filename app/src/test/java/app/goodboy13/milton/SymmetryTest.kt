package app.goodboy13.milton

import app.goodboy13.milton.core.brush.TipRotation
import app.goodboy13.milton.core.memory.NativeDabRingBuffer
import app.goodboy13.milton.core.storage.DocumentMetadata
import app.goodboy13.milton.core.symmetry.SymmetryMath
import app.goodboy13.milton.core.symmetry.SymmetryMode
import app.goodboy13.milton.core.symmetry.SymmetryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SymmetryTest {
    @Test fun verticalAndHorizontalMirrorNegativeCoordinatesAndAxisCrossings() {
        val vAxis = -250f
        val p1 = SymmetryMath.mirrorPoint(-300f, -120f, SymmetryMode.VERTICAL, vAxis)
        assertEquals(-200f, p1.x, 0.001f)
        assertEquals(-120f, p1.y, 0.001f)

        // Exact crossing point on the axis maps to itself
        val onVAxis = SymmetryMath.mirrorPoint(vAxis, 40f, SymmetryMode.VERTICAL, vAxis)
        assertEquals(vAxis, onVAxis.x, 0.001f)
        assertEquals(40f, onVAxis.y, 0.001f)

        val hAxis = -100f
        val p2 = SymmetryMath.mirrorPoint(80f, -160f, SymmetryMode.HORIZONTAL, hAxis)
        assertEquals(80f, p2.x, 0.001f)
        assertEquals(-40f, p2.y, 0.001f)
    }

    @Test fun tipRotationAndTravelDirectionReflectCleanly() {
        val baseMode = 2 or (TipRotation.encode(30f) shl 16)
        val vMode = SymmetryMath.mirrorBrushMode(baseMode, SymmetryMode.VERTICAL)
        assertEquals(150f, TipRotation.fromMode(vMode), 0.15f)
        assertEquals(2, vMode and 0xFFFF)

        val hMode = SymmetryMath.mirrorBrushMode(baseMode, SymmetryMode.HORIZONTAL)
        assertEquals(330f, TipRotation.fromMode(hMode), 0.15f)

        val vDir = SymmetryMath.mirrorDirection(0.6f, 0.8f, SymmetryMode.VERTICAL)
        assertEquals(-0.6f, vDir.x, 0.001f)
        assertEquals(0.8f, vDir.y, 0.001f)

        val hDir = SymmetryMath.mirrorDirection(0.6f, 0.8f, SymmetryMode.HORIZONTAL)
        assertEquals(0.6f, hDir.x, 0.001f)
        assertEquals(-0.8f, hDir.y, 0.001f)
    }

    @Test fun ringBufferAppendsMirroredDabsInSingleStrokeBatch() {
        val ring = NativeDabRingBuffer(64)
        val mode = 1 or (TipRotation.encode(45f) shl 16)
        ring.pushDab(
            x = -100f, y = 200f, radius = 12f, alpha = 0.7f, colorRgb = 0x112233,
            hardness = 0.8f, brushMode = mode, pressure = 0.6f, tilt = 0.2f,
            isEraser = false, flow = 0.9f, arcLength = 55f, skipFactor = 0.1f, poolFactor = 0.2f,
            dirX = 1f, dirY = 0f
        )
        val appended = SymmetryMath.appendMirroredDabs(
            ring, startHead = 0L, primaryCount = 1,
            state = SymmetryState(SymmetryMode.VERTICAL, axisWorld = 50f)
        )
        assertEquals(1, appended)
        assertEquals(2L, ring.headIndex)
        assertEquals(200f, ring.getX(1), 0.001f)
        assertEquals(200f, ring.getY(1), 0.001f)
        assertEquals(-1f, ring.getDirX(1), 0.001f)
        assertEquals(55f, ring.getArcLength(1), 0.001f)
        assertEquals(135f, TipRotation.fromMode(ring.getBrushMode(1)), 0.15f)
        assertFalse(ring.isEraser(1))
    }

    @Test fun symmetryPersistsInDocumentMetadataAndDefaultsOff() {
        val meta = DocumentMetadata(title = "Sym", symmetry = SymmetryState(SymmetryMode.HORIZONTAL, -42.5f, isEditingAxis = true))
        val restored = DocumentMetadata.fromJson(meta.toJson())
        assertEquals(SymmetryMode.HORIZONTAL, restored.symmetry.mode)
        assertEquals(-42.5f, restored.symmetry.axisWorld, 0.001f)
        assertFalse(restored.symmetry.isEditingAxis)

        val legacy = """{"title":"Old","layers":[{"id":1,"name":"Layer 1","opacity":1.0,"isVisible":true,"tiles":[]}]}"""
        assertTrue(DocumentMetadata.fromJson(legacy).symmetry.mode == SymmetryMode.OFF)
    }
}
