package app.goodboy13.milton.core.gl

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Single-pass scissored front-buffer shader for zero-latency wet ink rendering.
 * Combines pre-stroke layer snapshots ([belowTexId], [activeLayerTexId], optional [aboveTexId])
 * with the live stroke envelope ([liveStrokeTexId]) using [StrokeCompositeShader.WET_INK_GLSL].
 */
class LiveWetCompositeShader {

    companion object {
        const val CLIP_MODE_NONE = 0
        const val CLIP_MODE_BASE = 1
        const val CLIP_MODE_MASK = 2
    }

    private var programId: Int = 0
    private var vaoId: Int = 0
    private var vboId: Int = 0

    private var uBelowTexLoc: Int = -1
    private var uActiveLayerTexLoc: Int = -1
    private var uLiveStrokeTexLoc: Int = -1
    private var uHeightTexLoc: Int = -1
    private var uAboveTexLoc: Int = -1
    private var uPredStrokeTexLoc: Int = -1
    private var uHasAboveLayersLoc: Int = -1
    private var uHasPredictionLoc: Int = -1
    private var uHasHeightLoc: Int = -1
    private var uActiveLayerOpacityLoc: Int = -1
    private var uWetnessLoc: Int = -1
    private var uMultiplyLoc: Int = -1
    private var uColorMixLoc: Int = -1
    private var uImpastoLoc: Int = -1
    private var uRimStepUvLoc: Int = -1
    private var uAlphaLockLoc: Int = -1
    private var uClipModeLoc: Int = -1
    private var uClipMaskTexLoc: Int = -1
    private var uClipAboveTexLoc: Int = -1
    private var uHasClipAboveLoc: Int = -1

    fun initGl() {
        val vertexShaderCode = """
            #version 300 es
            layout(location = 0) in vec2 aPosition;
            out vec2 vTexCoord;
            void main() {
                vTexCoord = (aPosition + vec2(1.0)) * 0.5;
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """.trimIndent()

        val fragmentShaderCode = """
            #version 300 es
            precision highp float;
            in vec2 vTexCoord;

            uniform sampler2D uBelowTex;
            uniform sampler2D uActiveLayerTex;
            uniform sampler2D uLiveStrokeTex;
            uniform sampler2D uHeightTex;
            uniform sampler2D uAboveTex;
            uniform sampler2D uPredStrokeTex;
            uniform int uHasAboveLayers;
            uniform int uHasPrediction;
            uniform int uHasHeight;
            uniform float uActiveLayerOpacity;
            uniform float uWetness;
            uniform float uMultiply;
            uniform float uColorMix;
            uniform float uImpasto;
            uniform vec2 uRimStepUv;
            uniform int uAlphaLock;
            uniform int uClipMode;
            uniform sampler2D uClipMaskTex;
            uniform sampler2D uClipAboveTex;
            uniform int uHasClipAbove;

            out vec4 fragColor;

            ${StrokeCompositeShader.WET_INK_GLSL}

            void main() {
                vec4 below = texture(uBelowTex, vTexCoord);
                vec4 activePre = texture(uActiveLayerTex, vTexCoord);
                vec4 rawStroke = texture(uLiveStrokeTex, vTexCoord);

                vec4 wetStroke = (rawStroke.a > 0.001)
                    ? applyWetContourEdge(uLiveStrokeTex, vTexCoord, uRimStepUv, uWetness, rawStroke)
                    : vec4(0.0);
                vec4 litStroke = (wetStroke.a > 0.001)
                    ? applyImpastoLighting(wetStroke, uHeightTex, vTexCoord, uRimStepUv, uImpasto, uHasHeight)
                    : vec4(0.0);

                vec4 mergedStroke = litStroke;
                if (uHasPrediction == 1) {
                    vec4 pred = texture(uPredStrokeTex, vTexCoord);
                    if (pred.a > 0.001) {
                        float remain = 1.0 - mergedStroke.a;
                        mergedStroke = vec4(
                            mergedStroke.rgb + pred.rgb * remain,
                            mergedStroke.a + pred.a * remain
                        );
                    }
                }

                // Blend optically / multiply / Kubelka-Munk mix ONLY with existing pigment on the active layer
                vec4 activeAfter = (mergedStroke.a > 0.001)
                    ? compositeWetAndMultiplyInk(activePre, mergedStroke, uWetness, uMultiply, uColorMix, uAlphaLock)
                    : activePre;

                vec4 weightedActive = activeAfter * uActiveLayerOpacity;
                vec4 runResult;
                if (uClipMode == 2) {
                    // Active layer is a clipping mask: exact Porter-Duff SRC_ATOP onto base + lower clipped siblings.
                    vec4 gBelow = texture(uClipMaskTex, vTexCoord);
                    runResult = vec4(
                        weightedActive.rgb * gBelow.a + gBelow.rgb * (1.0 - weightedActive.a),
                        gBelow.a
                    );
                } else {
                    runResult = weightedActive;
                }

                // Upper clipped siblings in the same run (algebraically equivalent to sequential SRC_ATOP).
                if ((uClipMode == 1 || uClipMode == 2) && uHasClipAbove == 1) {
                    vec4 cAbove = texture(uClipAboveTex, vTexCoord);
                    runResult = vec4(
                        cAbove.rgb * runResult.a + runResult.rgb * (1.0 - cAbove.a),
                        runResult.a
                    );
                }

                vec3 rgb = runResult.rgb + below.rgb * (1.0 - runResult.a);
                float outA = runResult.a + below.a * (1.0 - runResult.a);

                if (uHasAboveLayers == 1) {
                    vec4 above = texture(uAboveTex, vTexCoord);
                    rgb = above.rgb + rgb * (1.0 - above.a);
                    outA = above.a + outA * (1.0 - above.a);
                }

                fragColor = vec4(clamp(rgb, 0.0, 1.0), clamp(outA, 0.0, 1.0));
            }
        """.trimIndent()

        programId = GlUtils.createProgram(vertexShaderCode, fragmentShaderCode)
        uBelowTexLoc = GLES30.glGetUniformLocation(programId, "uBelowTex")
        uActiveLayerTexLoc = GLES30.glGetUniformLocation(programId, "uActiveLayerTex")
        uLiveStrokeTexLoc = GLES30.glGetUniformLocation(programId, "uLiveStrokeTex")
        uHeightTexLoc = GLES30.glGetUniformLocation(programId, "uHeightTex")
        uAboveTexLoc = GLES30.glGetUniformLocation(programId, "uAboveTex")
        uPredStrokeTexLoc = GLES30.glGetUniformLocation(programId, "uPredStrokeTex")
        uHasAboveLayersLoc = GLES30.glGetUniformLocation(programId, "uHasAboveLayers")
        uHasPredictionLoc = GLES30.glGetUniformLocation(programId, "uHasPrediction")
        uHasHeightLoc = GLES30.glGetUniformLocation(programId, "uHasHeight")
        uActiveLayerOpacityLoc = GLES30.glGetUniformLocation(programId, "uActiveLayerOpacity")
        uWetnessLoc = GLES30.glGetUniformLocation(programId, "uWetness")
        uMultiplyLoc = GLES30.glGetUniformLocation(programId, "uMultiply")
        uColorMixLoc = GLES30.glGetUniformLocation(programId, "uColorMix")
        uImpastoLoc = GLES30.glGetUniformLocation(programId, "uImpasto")
        uRimStepUvLoc = GLES30.glGetUniformLocation(programId, "uRimStepUv")
        uAlphaLockLoc = GLES30.glGetUniformLocation(programId, "uAlphaLock")
        uClipModeLoc = GLES30.glGetUniformLocation(programId, "uClipMode")
        uClipMaskTexLoc = GLES30.glGetUniformLocation(programId, "uClipMaskTex")
        uClipAboveTexLoc = GLES30.glGetUniformLocation(programId, "uClipAboveTex")
        uHasClipAboveLoc = GLES30.glGetUniformLocation(programId, "uHasClipAbove")

        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        vaoId = vaos[0]
        GLES30.glBindVertexArray(vaoId)

        val vbos = IntArray(1)
        GLES30.glGenBuffers(1, vbos, 0)
        vboId = vbos[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)

        val unitQuad = floatArrayOf(
            -1f, -1f,
             1f, -1f,
             1f,  1f,
            -1f, -1f,
             1f,  1f,
            -1f,  1f
        )
        val buf = ByteBuffer.allocateDirect(unitQuad.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(unitQuad)
        buf.position(0)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, unitQuad.size * 4, buf, GLES30.GL_STATIC_DRAW)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 2 * 4, 0)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    fun render(
        belowTexId: Int,
        activeLayerTexId: Int,
        liveStrokeTexId: Int,
        aboveTexId: Int,
        predStrokeTexId: Int = 0,
        heightTexId: Int = 0,
        hasAboveLayers: Boolean,
        hasPrediction: Boolean = false,
        activeLayerOpacity: Float,
        wetness: Float,
        multiply: Float,
        colorMix: Float = 0f,
        impasto: Float = 0f,
        rimStepUvX: Float,
        rimStepUvY: Float,
        alphaLock: Boolean = false,
        clipMode: Int = CLIP_MODE_NONE,
        clipMaskTexId: Int = 0,
        clipAboveTexId: Int = 0
    ) {
        if (programId == 0) return

        GLES30.glUseProgram(programId)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, belowTexId)
        GLES30.glUniform1i(uBelowTexLoc, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, activeLayerTexId)
        GLES30.glUniform1i(uActiveLayerTexLoc, 1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, liveStrokeTexId)
        GLES30.glUniform1i(uLiveStrokeTexLoc, 2)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (hasAboveLayers) aboveTexId else 0)
        GLES30.glUniform1i(uAboveTexLoc, 3)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (hasPrediction) predStrokeTexId else 0)
        if (uPredStrokeTexLoc != -1) {
            GLES30.glUniform1i(uPredStrokeTexLoc, 4)
        }

        val hasHeight = heightTexId != 0 && impasto > 0.005f
        GLES30.glActiveTexture(GLES30.GL_TEXTURE5)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (hasHeight) heightTexId else 0)
        if (uHeightTexLoc != -1) {
            GLES30.glUniform1i(uHeightTexLoc, 5)
        }

        GLES30.glUniform1i(uHasAboveLayersLoc, if (hasAboveLayers) 1 else 0)
        if (uHasPredictionLoc != -1) {
            GLES30.glUniform1i(uHasPredictionLoc, if (hasPrediction) 1 else 0)
        }
        if (uHasHeightLoc != -1) {
            GLES30.glUniform1i(uHasHeightLoc, if (hasHeight) 1 else 0)
        }
        GLES30.glUniform1f(uActiveLayerOpacityLoc, activeLayerOpacity.coerceIn(0f, 1f))
        GLES30.glUniform1f(uWetnessLoc, wetness.coerceIn(0f, 1f))
        if (uMultiplyLoc != -1) {
            GLES30.glUniform1f(uMultiplyLoc, multiply.coerceIn(0f, 1f))
        }
        if (uColorMixLoc != -1) {
            GLES30.glUniform1f(uColorMixLoc, colorMix.coerceIn(0f, 1f))
        }
        if (uImpastoLoc != -1) {
            GLES30.glUniform1f(uImpastoLoc, impasto.coerceIn(0f, 1f))
        }
        val hasClipMask = clipMode == CLIP_MODE_MASK && clipMaskTexId != 0
        val hasClipAbove = (clipMode == CLIP_MODE_BASE || clipMode == CLIP_MODE_MASK) && clipAboveTexId != 0
        GLES30.glActiveTexture(GLES30.GL_TEXTURE6)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (hasClipMask) clipMaskTexId else 0)
        if (uClipMaskTexLoc != -1) GLES30.glUniform1i(uClipMaskTexLoc, 6)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE7)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (hasClipAbove) clipAboveTexId else 0)
        if (uClipAboveTexLoc != -1) GLES30.glUniform1i(uClipAboveTexLoc, 7)
        if (uClipModeLoc != -1) GLES30.glUniform1i(uClipModeLoc, clipMode)
        if (uHasClipAboveLoc != -1) GLES30.glUniform1i(uHasClipAboveLoc, if (hasClipAbove) 1 else 0)
        GLES30.glUniform2f(uRimStepUvLoc, rimStepUvX, rimStepUvY)
        if (uAlphaLockLoc != -1) {
            GLES30.glUniform1i(uAlphaLockLoc, if (alphaLock) 1 else 0)
        }

        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        GLES30.glBindVertexArray(0)
        GLES30.glEnable(GLES30.GL_BLEND)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE7)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE6)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE5)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    fun releaseGl() {
        if (vaoId != 0) {
            GLES30.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
            vaoId = 0
        }
        if (vboId != 0) {
            GLES30.glDeleteBuffers(1, intArrayOf(vboId), 0)
            vboId = 0
        }
        if (programId != 0) {
            GLES30.glDeleteProgram(programId)
            programId = 0
        }
    }
}
