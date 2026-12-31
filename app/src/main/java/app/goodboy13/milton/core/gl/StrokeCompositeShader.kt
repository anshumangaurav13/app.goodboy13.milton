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
            vec4 applyImpastoLighting(
                vec4 stroke,
                sampler2D heightTex,
                vec2 uv,
                vec2 stepUv,
                float impasto,
                int hasHeight
            ) {
                if (impasto <= 0.005 || hasHeight == 0 || stroke.a <= 0.002) {
                    return stroke;
                }
                vec2 off = stepUv * 1.6;
                float hL = texture(heightTex, uv - vec2(off.x, 0.0)).r;
                float hR = texture(heightTex, uv + vec2(off.x, 0.0)).r;
                float hU = texture(heightTex, uv + vec2(0.0, off.y)).r;
                float hD = texture(heightTex, uv - vec2(0.0, off.y)).r;
                float mask = texture(heightTex, uv).g;
                float gain = (3.0 + 3.2 * impasto) * mask;
                vec3 n = normalize(vec3((hL - hR) * gain, (hD - hU) * gain, 1.0));
                vec3 L = normalize(vec3(-0.52, 0.58, 0.63));
                vec3 H = normalize(L + vec3(0.0, 0.0, 1.0));
                float diff = dot(n, L) - L.z;
                float baseSpec = pow(max(H.z, 0.0), 22.0);
                float spec = max(0.0, pow(max(dot(n, H), 0.0), 22.0) - baseSpec) * 0.36 * impasto * mask;
                vec3 unpremul = stroke.rgb / max(stroke.a, 0.001);
                vec3 lit = clamp(unpremul * (1.0 + diff * 0.42 * impasto) + vec3(1.0, 0.98, 0.93) * spec, 0.0, 1.0);
                return vec4(lit * stroke.a, stroke.a);
            }

            vec4 applyWetContourEdge(sampler2D strokeTex, vec2 uv, vec2 stepUv, float wetness, vec4 rawStroke) {
                if (wetness <= 0.005) {
                    return rawStroke;
                }
                // 12-tap dual-ring smooth neighborhood average for authentic soft coffee-ring backrun
                // without spiking on grain pores or creating 2px digital outlines.
                vec2 r1 = stepUv * 2.5;
                vec2 r2 = stepUv * 7.2;
                float aInner = (
                    texture(strokeTex, uv + vec2( r1.x,  r1.y)).a +
                    texture(strokeTex, uv + vec2(-r1.x,  r1.y)).a +
                    texture(strokeTex, uv + vec2( r1.x, -r1.y)).a +
                    texture(strokeTex, uv + vec2(-r1.x, -r1.y)).a
                ) * 0.25;
                float d2 = 0.70710678;
                float aOuter = (
                    texture(strokeTex, uv + vec2( r2.x, 0.0)).a +
                    texture(strokeTex, uv + vec2(-r2.x, 0.0)).a +
                    texture(strokeTex, uv + vec2(0.0,  r2.y)).a +
                    texture(strokeTex, uv + vec2(0.0, -r2.y)).a +
                    texture(strokeTex, uv + vec2( r2.x * d2,  r2.y * d2)).a +
                    texture(strokeTex, uv + vec2(-r2.x * d2,  r2.y * d2)).a +
                    texture(strokeTex, uv + vec2( r2.x * d2, -r2.y * d2)).a +
                    texture(strokeTex, uv + vec2(-r2.x * d2, -r2.y * d2)).a
                ) * 0.125;
                float surround = mix(aOuter, aInner, 0.25);

                float grad = max(0.0, rawStroke.a - surround);
                float rel = grad / max(rawStroke.a, 0.14);
                float rim = smoothstep(0.04, 0.42, rel) * smoothstep(0.02, 0.24, rawStroke.a);

                // Beer-Lambert optical concentration deepens hue luminously instead of muddying with grey.
                vec3 unpremul = rawStroke.rgb / max(rawStroke.a, 0.001);
                float conc = 1.0 + 0.72 * wetness * rim;
                vec3 rimDeep = clamp(exp(log(max(unpremul, vec3(0.008))) * conc), 0.0, 1.0);
                float interiorDilution = 1.0 - 0.18 * wetness;
                float wetAlpha = clamp(rawStroke.a * (interiorDilution + 0.56 * wetness * rim), 0.0, 1.0);
                return vec4(rimDeep * wetAlpha, wetAlpha);
            }

            vec4 compositeWetAndMultiplyInk(
                vec4 dst,
                vec4 stroke,
                float wetness,
                float multiply,
                float colorMix,
                int alphaLock
            ) {
                if (alphaLock == 1) {
                    if (dst.a <= 0.001 || stroke.a <= 0.001) {
                        return dst;
                    }
                    float strokeAlpha = stroke.a;
                    float dstAlpha = dst.a;

                    vec3 srcUnpremul = stroke.rgb / max(strokeAlpha, 0.001);
                    vec3 dstUnpremul = dst.rgb / max(dstAlpha, 0.001);
                    vec3 effectiveSrcRgb = srcUnpremul;

                    if (wetness > 0.005 || colorMix > 0.005) {
                        vec3 srcAbs = -log(max(srcUnpremul, vec3(0.008)));
                        vec3 dstAbs = -log(max(dstUnpremul, vec3(0.008)));
                        if (wetness > 0.005) {
                            vec3 kmGlaze = clamp(exp(-(srcAbs + dstAbs * (0.60 * dstAlpha))), 0.0, 1.0);
                            vec3 kmWetMix = clamp(exp(-mix(srcAbs, dstAbs, 0.36 * dstAlpha)), 0.0, 1.0);
                            vec3 wetOptical = mix(kmGlaze, kmWetMix, 0.30 * wetness);
                            effectiveSrcRgb = mix(effectiveSrcRgb, wetOptical, wetness);
                        }
                        if (colorMix > 0.005) {
                            float oilWeight = clamp(colorMix * 0.68 * dstAlpha * (1.0 - strokeAlpha * 0.32), 0.0, 0.82);
                            vec3 curAbs = -log(max(effectiveSrcRgb, vec3(0.008)));
                            effectiveSrcRgb = clamp(exp(-mix(curAbs, dstAbs, oilWeight)), 0.0, 1.0);
                        }
                    }

                    vec3 multColor = dstUnpremul * effectiveSrcRgb;
                    vec3 blendedRgb = mix(effectiveSrcRgb, multColor, multiply);
                    vec3 outUnpremul = mix(dstUnpremul, blendedRgb, strokeAlpha);
                    return vec4(clamp(outUnpremul * dstAlpha, 0.0, dstAlpha), dstAlpha);
                }

                if (dst.a <= 0.001) {
                    return stroke;
                }
                float strokeAlpha = stroke.a;
                float dstAlpha = dst.a;
                float outAlpha = dstAlpha + strokeAlpha * (1.0 - dstAlpha);

                vec3 srcUnpremul = stroke.rgb / max(strokeAlpha, 0.001);
                vec3 dstUnpremul = dst.rgb / max(dstAlpha, 0.001);
                vec3 effectiveSrcRgb = srcUnpremul;

                // Kubelka-Munk / Beer-Lambert subtractive optical absorption (Yellow + Blue -> vibrant Green).
                if (wetness > 0.005 || colorMix > 0.005) {
                    vec3 srcAbs = -log(max(srcUnpremul, vec3(0.008)));
                    vec3 dstAbs = -log(max(dstUnpremul, vec3(0.008)));
                    if (wetness > 0.005) {
                        vec3 kmGlaze = clamp(exp(-(srcAbs + dstAbs * (0.60 * dstAlpha))), 0.0, 1.0);
                        vec3 kmWetMix = clamp(exp(-mix(srcAbs, dstAbs, 0.36 * dstAlpha)), 0.0, 1.0);
                        vec3 wetOptical = mix(kmGlaze, kmWetMix, 0.30 * wetness);
                        effectiveSrcRgb = mix(effectiveSrcRgb, wetOptical, wetness);
                    }
                    if (colorMix > 0.005) {
                        float oilWeight = clamp(colorMix * 0.68 * dstAlpha * (1.0 - strokeAlpha * 0.32), 0.0, 0.82);
                        vec3 curAbs = -log(max(effectiveSrcRgb, vec3(0.008)));
                        vec3 kmOil = clamp(exp(-mix(curAbs, dstAbs, oilWeight)), 0.0, 1.0);
                        effectiveSrcRgb = kmOil;
                    }
                }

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
    private var uHeightTextureLoc: Int = -1
    private var uHasHeightLoc: Int = -1
    private var uWetnessLoc: Int = -1
    private var uMultiplyLoc: Int = -1
    private var uColorMixLoc: Int = -1
    private var uImpastoLoc: Int = -1
    private var uTexelSizeLoc: Int = -1
    private var uAlphaLockLoc: Int = -1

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
            uniform sampler2D uHeightTexture;
            uniform int uHasHeight;
            uniform float uWetness;
            uniform float uMultiply;
            uniform float uColorMix;
            uniform float uImpasto;
            uniform vec2 uTexelSize;
            uniform int uAlphaLock;

            layout(location = 0) inout vec4 fragColor;

            $WET_INK_GLSL

            void main() {
                vec4 rawStroke = texture(uStrokeTexture, vTexCoord);
                if (rawStroke.a <= 0.001) discard;

                vec4 wetStroke = applyWetContourEdge(uStrokeTexture, vTexCoord, uTexelSize, uWetness, rawStroke);
                vec4 litStroke = applyImpastoLighting(wetStroke, uHeightTexture, vTexCoord, uTexelSize, uImpasto, uHasHeight);
                fragColor = compositeWetAndMultiplyInk(fragColor, litStroke, uWetness, uMultiply, uColorMix, uAlphaLock);
            }
        """.trimIndent()

        val fragmentShaderCodeFallback = """
            #version 300 es
            precision highp float;
            in vec2 vTexCoord;
            uniform sampler2D uStrokeTexture;
            uniform sampler2D uHeightTexture;
            uniform int uHasHeight;
            uniform float uWetness;
            uniform float uImpasto;
            uniform vec2 uTexelSize;
            out vec4 fragColor;

            $WET_INK_GLSL

            void main() {
                vec4 rawStroke = texture(uStrokeTexture, vTexCoord);
                if (rawStroke.a <= 0.001) discard;
                vec4 wetStroke = applyWetContourEdge(uStrokeTexture, vTexCoord, uTexelSize, uWetness, rawStroke);
                fragColor = applyImpastoLighting(wetStroke, uHeightTexture, vTexCoord, uTexelSize, uImpasto, uHasHeight);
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
        uHeightTextureLoc = GLES30.glGetUniformLocation(programId, "uHeightTexture")
        uHasHeightLoc = GLES30.glGetUniformLocation(programId, "uHasHeight")
        uWetnessLoc = GLES30.glGetUniformLocation(programId, "uWetness")
        uMultiplyLoc = GLES30.glGetUniformLocation(programId, "uMultiply")
        uColorMixLoc = GLES30.glGetUniformLocation(programId, "uColorMix")
        uImpastoLoc = GLES30.glGetUniformLocation(programId, "uImpasto")
        uTexelSizeLoc = GLES30.glGetUniformLocation(programId, "uTexelSize")
        uAlphaLockLoc = GLES30.glGetUniformLocation(programId, "uAlphaLock")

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
        colorMix: Float = 0f,
        impasto: Float = 0f,
        heightTextureId: Int = 0,
        tileSize: Int = TileCoord.TILE_SIZE,
        alphaLock: Boolean = false
    ) {
        if (programId == 0) return

        GLES30.glUseProgram(programId)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, strokeTextureId)
        GLES30.glUniform1i(uStrokeTextureLoc, 0)
        val hasHeight = heightTextureId != 0 && impasto > 0.005f
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (hasHeight) heightTextureId else 0)
        if (uHeightTextureLoc != -1) GLES30.glUniform1i(uHeightTextureLoc, 1)
        if (uHasHeightLoc != -1) GLES30.glUniform1i(uHasHeightLoc, if (hasHeight) 1 else 0)
        if (uWetnessLoc != -1) {
            GLES30.glUniform1f(uWetnessLoc, wetness.coerceIn(0f, 1f))
        }
        if (uMultiplyLoc != -1) {
            GLES30.glUniform1f(uMultiplyLoc, multiply.coerceIn(0f, 1f))
        }
        if (uColorMixLoc != -1) {
            GLES30.glUniform1f(uColorMixLoc, colorMix.coerceIn(0f, 1f))
        }
        if (uImpastoLoc != -1) {
            GLES30.glUniform1f(uImpastoLoc, impasto.coerceIn(0f, 1f))
        }
        if (uTexelSizeLoc != -1) {
            val inv = 1f / tileSize.coerceAtLeast(1).toFloat()
            GLES30.glUniform2f(uTexelSizeLoc, inv, inv)
        }
        if (uAlphaLockLoc != -1) {
            GLES30.glUniform1i(uAlphaLockLoc, if (alphaLock) 1 else 0)
        }

        if (usesFramebufferFetch) {
            GLES30.glDisable(GLES30.GL_BLEND)
        } else {
            GLES30.glEnable(GLES30.GL_BLEND)
            if (alphaLock) {
                // Exact Porter-Duff SrcAtop: out.rgb = src.rgb * dst.a + dst.rgb * (1 - src.a), out.a = dst.a
                GLES30.glBlendFuncSeparate(
                    GLES30.GL_DST_ALPHA,
                    GLES30.GL_ONE_MINUS_SRC_ALPHA,
                    GLES30.GL_ZERO,
                    GLES30.GL_ONE
                )
            } else {
                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            }
        }

        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        GLES30.glBindVertexArray(0)

        if (usesFramebufferFetch) {
            GLES30.glEnable(GLES30.GL_BLEND)
        } else if (alphaLock) {
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        }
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
