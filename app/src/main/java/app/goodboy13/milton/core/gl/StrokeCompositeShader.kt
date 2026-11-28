package app.goodboy13.milton.core.gl

import android.opengl.GLES30
import android.util.Log
import app.goodboy13.milton.core.tile.TileCoord
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * High-performance GPU shader that composites an accumulated stroke ribbon from a 512x512
 * scratch FBO onto a destination tile FBO in a single pass.
 *
 * Shares [WET_INK_GLSL] with [LiveWetCompositeShader] so live front-buffer strokes and final
 * committed tile strokes render identically.
 */
class StrokeCompositeShader {

    companion object {
        const val WET_INK_GLSL = """
            vec4 applyWetContourEdge(sampler2D strokeTex, vec2 uv, vec2 stepUv, float wetness, vec4 rawStroke) {
                if (wetness <= 0.005) {
                    return rawStroke;
                }
                float aL = texture(strokeTex, uv - vec2(stepUv.x, 0.0)).a;
                float aR = texture(strokeTex, uv + vec2(stepUv.x, 0.0)).a;
                float aU = texture(strokeTex, uv - vec2(0.0, stepUv.y)).a;
                float aD = texture(strokeTex, uv + vec2(0.0, stepUv.y)).a;
                float minNeighborA = min(min(aL, aR), min(aU, aD));

                // Capillary drying rim strictly along the outer boundary of the stroke
                float rim = clamp((rawStroke.a - minNeighborA) * 2.2, 0.0, 1.0);
                vec3 unpremul = rawStroke.rgb / max(rawStroke.a, 0.001);
                float interiorDilution = 1.0 - 0.14 * wetness;
                float edgeAccum = interiorDilution + 0.55 * wetness * rim;
                float wetAlpha = clamp(rawStroke.a * edgeAccum, 0.0, 1.0);
                vec3 rimDarkened = clamp(unpremul * (1.0 - 0.24 * wetness * rim), 0.0, 1.0);
                return vec4(rimDarkened * wetAlpha, wetAlpha);
            }

            vec4 compositeWetAndMultiplyInk(vec4 dst, vec4 stroke, float wetness, float multiply) {
                if (dst.a <= 0.001) {
                    return stroke;
                }
                float strokeAlpha = stroke.a;
                float dstAlpha = dst.a;
                float outAlpha = dstAlpha + strokeAlpha * (1.0 - dstAlpha);

                vec3 srcUnpremul = stroke.rgb / max(strokeAlpha, 0.001);
                vec3 dstUnpremul = dst.rgb / max(dstAlpha, 0.001);

                // Optical interaction with underlying pigment on the current layer:
                // Beer-Lambert subtractive dye absorption + subtle wet pigment pickup
                vec3 glazeColor = srcUnpremul * mix(vec3(1.0), dstUnpremul, 0.65 * dstAlpha);
                vec3 mixedColor = mix(glazeColor, mix(srcUnpremul, dstUnpremul, 0.35), 0.30 * dstAlpha);
                vec3 effectiveSrcRgb = mix(srcUnpremul, mixedColor, wetness);

                // Alpha-aware Porter-Duff Multiply blend weighted by [multiply]
                vec3 multColor = dstUnpremul * effectiveSrcRgb;
                vec3 blendedRgb = mix(effectiveSrcRgb, multColor, multiply);
                vec3 outPremul = (1.0 - strokeAlpha) * dst.rgb
                               + (1.0 - dstAlpha) * (effectiveSrcRgb * strokeAlpha)
                               + (dstAlpha * strokeAlpha) * blendedRgb;
                return vec4(clamp(outPremul, 0.0, 1.0), clamp(outAlpha, 0.0, 1.0));
            }
        """
    }

    private var programId: Int = 0
    private var vaoId: Int = 0
    private var vboId: Int = 0

    private var uStrokeTextureLoc: Int = -1
    private var uWetnessLoc: Int = -1
    private var uMultiplyLoc: Int = -1
    private var uTexelSizeLoc: Int = -1

    var usesFramebufferFetch: Boolean = false
        private set

    fun initGl() {
        val vertexShaderCode = """
            #version 300 es
            layout(location = 0) in vec2 aPosition; // Unit quad [-1..1, -1..1]
            out vec2 vTexCoord;
            void main() {
                vTexCoord = (aPosition + vec2(1.0)) * 0.5;
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """.trimIndent()

        val fragmentShaderCodeFetch = """
            #version 300 es
            #extension GL_EXT_shader_framebuffer_fetch : require
            precision highp float;
            in vec2 vTexCoord;

            uniform sampler2D uStrokeTexture;
            uniform float uWetness;
            uniform float uMultiply;
            uniform vec2 uTexelSize;

            layout(location = 0) inout vec4 fragColor;

            $WET_INK_GLSL

            void main() {
                vec4 rawStroke = texture(uStrokeTexture, vTexCoord);
                if (rawStroke.a <= 0.001) discard;

                vec4 stroke = applyWetContourEdge(uStrokeTexture, vTexCoord, uTexelSize * 2.0, uWetness, rawStroke);
                fragColor = compositeWetAndMultiplyInk(fragColor, stroke, uWetness, uMultiply);
            }
        """.trimIndent()

        val fragmentShaderCodeFallback = """
            #version 300 es
            precision highp float;
            in vec2 vTexCoord;
            uniform sampler2D uStrokeTexture;
            uniform float uWetness;
            uniform vec2 uTexelSize;
            out vec4 fragColor;

            $WET_INK_GLSL

            void main() {
                vec4 rawStroke = texture(uStrokeTexture, vTexCoord);
                if (rawStroke.a <= 0.001) discard;
                fragColor = applyWetContourEdge(uStrokeTexture, vTexCoord, uTexelSize * 2.0, uWetness, rawStroke);
            }
        """.trimIndent()

        programId = GlUtils.tryCreateProgram(vertexShaderCode, fragmentShaderCodeFetch)
        if (programId != 0) {
            usesFramebufferFetch = true
            Log.i("StrokeCompositeShader", "Initialized with GL_EXT_shader_framebuffer_fetch")
        } else {
            programId = GlUtils.createProgram(vertexShaderCode, fragmentShaderCodeFallback)
            usesFramebufferFetch = false
            Log.i("StrokeCompositeShader", "Initialized with standard fallback shader")
        }

        uStrokeTextureLoc = GLES30.glGetUniformLocation(programId, "uStrokeTexture")
        uWetnessLoc = GLES30.glGetUniformLocation(programId, "uWetness")
        uMultiplyLoc = GLES30.glGetUniformLocation(programId, "uMultiply")
        uTexelSizeLoc = GLES30.glGetUniformLocation(programId, "uTexelSize")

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
        strokeTextureId: Int,
        wetness: Float = 0f,
        multiply: Float = 0f,
        tileSize: Int = TileCoord.TILE_SIZE
    ) {
        if (programId == 0) return

        GLES30.glUseProgram(programId)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, strokeTextureId)
        GLES30.glUniform1i(uStrokeTextureLoc, 0)
        if (uWetnessLoc != -1) {
            GLES30.glUniform1f(uWetnessLoc, wetness.coerceIn(0f, 1f))
        }
        if (uMultiplyLoc != -1) {
            GLES30.glUniform1f(uMultiplyLoc, multiply.coerceIn(0f, 1f))
        }
        if (uTexelSizeLoc != -1) {
            val inv = 1f / tileSize.coerceAtLeast(1).toFloat()
            GLES30.glUniform2f(uTexelSizeLoc, inv, inv)
        }

        if (usesFramebufferFetch) {
            GLES30.glDisable(GLES30.GL_BLEND)
        } else {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        }

        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        GLES30.glBindVertexArray(0)

        if (usesFramebufferFetch) {
            GLES30.glEnable(GLES30.GL_BLEND)
        }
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
