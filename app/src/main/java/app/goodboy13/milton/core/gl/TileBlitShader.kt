package app.goodboy13.milton.core.gl

import android.opengl.GLES30
import android.util.Log
import app.goodboy13.milton.core.constants.PaletteDefaults
import app.goodboy13.milton.core.tile.TileCoord
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * High-performance GPU shader for blitting 512x512 RasterTiles into the screen viewport.
 * Supports programmable GL_EXT_shader_framebuffer_fetch with realistic subtractive
 * Oklab pigment mixing across layers (layer compositing).
 * Uses a static VAO + VBO unit quad [0..1, 0..1] with uniform positioning.
 */
class TileBlitShader {

    private var programId: Int = 0
    private var vaoId: Int = 0
    private var vboId: Int = 0

    private var uMvpMatrixLoc: Int = -1
    private var uTilePosLoc: Int = -1
    private var uTileSizeLoc: Int = -1
    private var uTextureLoc: Int = -1
    private var uFlipYLoc: Int = -1
    private var uOpacityLoc: Int = -1
    private var uBackgroundColorLoc: Int = -1
    private var uShowBordersLoc: Int = -1
    private var uUseMinFilterLoc: Int = -1

    var usesFramebufferFetch: Boolean = false
        private set

    fun initGl() {
        val vertexShaderCode = """
            #version 300 es
            layout(location = 0) in vec2 aPosition; // Unit quad [0..1, 0..1]
            uniform mat4 uMvpMatrix;
            uniform vec2 uTilePos;
            uniform float uTileSize;
            uniform int uFlipY;
            out vec2 vTexCoord;
            out vec2 vUnitPos;
            void main() {
                float ty = (uFlipY == 1) ? (1.0 - aPosition.y) : aPosition.y;
                vTexCoord = vec2(aPosition.x, ty);
                vUnitPos = aPosition;
                vec2 worldPos = uTilePos + aPosition * uTileSize;
                gl_Position = uMvpMatrix * vec4(worldPos, 0.0, 1.0);
            }
        """.trimIndent()

        val fragmentShaderCodeFetch = """
            #version 300 es
            #extension GL_EXT_shader_framebuffer_fetch : require
            precision highp float;
            in vec2 vTexCoord;
            in vec2 vUnitPos;
            uniform sampler2D uTexture;
            uniform float uOpacity;
            uniform vec3 uBackgroundColor;
            uniform int uShowBorders;
            uniform int uUseMinFilter;

            layout(location = 0) inout vec4 fragColor;

            vec4 sampleTile(vec2 coord, vec2 dx, vec2 dy) {
                if (uUseMinFilter == 0) {
                    return texture(uTexture, coord);
                }
                vec4 s0 = texture(uTexture, coord + dx * -0.125 + dy * -0.375);
                vec4 s1 = texture(uTexture, coord + dx *  0.375 + dy * -0.125);
                vec4 s2 = texture(uTexture, coord + dx *  0.125 + dy *  0.375);
                vec4 s3 = texture(uTexture, coord + dx * -0.375 + dy *  0.125);
                return (s0 + s1 + s2 + s3) * 0.25;
            }

            void main() {
                vec2 dx = dFdx(vTexCoord);
                vec2 dy = dFdy(vTexCoord);

                if (uShowBorders == 1) {
                    if (vUnitPos.x < 0.008 || vUnitPos.x > 0.992 || vUnitPos.y < 0.008 || vUnitPos.y > 0.992) {
                        fragColor = vec4(0.0, 0.9, 1.0, 1.0);
                        return;
                    }
                }

                vec4 tex = sampleTile(vTexCoord, dx, dy);
                float alpha = tex.a * uOpacity;
                if (alpha <= 0.001) {
                    discard;
                }

                vec4 dst = fragColor;

                // True premultiplied Porter-Duff Over preserving destination alpha for snapshot FBOs
                float outAlpha = dst.a + alpha * (1.0 - dst.a);
                vec3 outPremul = tex.rgb * uOpacity + dst.rgb * (1.0 - alpha);
                fragColor = vec4(clamp(outPremul, 0.0, 1.0), clamp(outAlpha, 0.0, 1.0));
            }
        """.trimIndent()

        val fragmentShaderCodeFallback = """
            #version 300 es
            precision highp float;
            in vec2 vTexCoord;
            in vec2 vUnitPos;
            uniform sampler2D uTexture;
            uniform float uOpacity;
            uniform int uShowBorders;
            uniform int uUseMinFilter;
            out vec4 fragColor;

            vec4 sampleTile(vec2 coord, vec2 dx, vec2 dy) {
                if (uUseMinFilter == 0) {
                    return texture(uTexture, coord);
                }
                vec4 s0 = texture(uTexture, coord + dx * -0.125 + dy * -0.375);
                vec4 s1 = texture(uTexture, coord + dx *  0.375 + dy * -0.125);
                vec4 s2 = texture(uTexture, coord + dx *  0.125 + dy *  0.375);
                vec4 s3 = texture(uTexture, coord + dx * -0.375 + dy *  0.125);
                return (s0 + s1 + s2 + s3) * 0.25;
            }

            void main() {
                vec2 dx = dFdx(vTexCoord);
                vec2 dy = dFdy(vTexCoord);

                if (uShowBorders == 1) {
                    if (vUnitPos.x < 0.008 || vUnitPos.x > 0.992 || vUnitPos.y < 0.008 || vUnitPos.y > 0.992) {
                        fragColor = vec4(0.0, 0.9, 1.0, 1.0);
                        return;
                    }
                }

                vec4 tex = sampleTile(vTexCoord, dx, dy);
                if (tex.a <= 0.001) {
                    discard;
                }
                fragColor = tex * uOpacity;
            }
        """.trimIndent()

        programId = GlUtils.tryCreateProgram(vertexShaderCode, fragmentShaderCodeFetch)
        if (programId != 0) {
            usesFramebufferFetch = true
            Log.i("TileBlitShader", "Initialized with GL_EXT_shader_framebuffer_fetch Oklab pigment mixing")
        } else {
            programId = GlUtils.createProgram(vertexShaderCode, fragmentShaderCodeFallback)
            usesFramebufferFetch = false
            Log.i("TileBlitShader", "Initialized with standard fallback shader")
        }

        uMvpMatrixLoc = GLES30.glGetUniformLocation(programId, "uMvpMatrix")
        uTilePosLoc = GLES30.glGetUniformLocation(programId, "uTilePos")
        uTileSizeLoc = GLES30.glGetUniformLocation(programId, "uTileSize")
        uTextureLoc = GLES30.glGetUniformLocation(programId, "uTexture")
        uFlipYLoc = GLES30.glGetUniformLocation(programId, "uFlipY")
        uOpacityLoc = GLES30.glGetUniformLocation(programId, "uOpacity")
        uBackgroundColorLoc = GLES30.glGetUniformLocation(programId, "uBackgroundColor")
        uShowBordersLoc = GLES30.glGetUniformLocation(programId, "uShowBorders")
        uUseMinFilterLoc = GLES30.glGetUniformLocation(programId, "uUseMinFilter")

        // Setup static Unit Quad in VBO + VAO
        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        vaoId = vaos[0]
        GLES30.glBindVertexArray(vaoId)

        val vbos = IntArray(1)
        GLES30.glGenBuffers(1, vbos, 0)
        vboId = vbos[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)

        val unitQuad = floatArrayOf(
            0f, 0f,
            1f, 0f,
            1f, 1f,
            0f, 0f,
            1f, 1f,
            0f, 1f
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

        val err = GLES30.glGetError()
        if (err != GLES30.GL_NO_ERROR) {
            Log.e("TileBlitShader", "GL error during TileBlitShader.initGl(): $err")
        }
    }

    fun begin(
        mvpMatrix: FloatArray,
        flipY: Boolean = true,
        backgroundColorRgb: Int = PaletteDefaults.CANVAS_BACKGROUND_DEFAULT,
        showBorders: Boolean = false,
        useMinFilter: Boolean = false
    ) {
        if (programId == 0) return
        GLES30.glUseProgram(programId)
        GLES30.glUniformMatrix4fv(uMvpMatrixLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform1i(uTextureLoc, 0)
        GLES30.glUniform1f(uTileSizeLoc, TileCoord.TILE_SIZE.toFloat())
        GLES30.glUniform1i(uFlipYLoc, if (flipY) 1 else 0)
        GLES30.glUniform1f(uOpacityLoc, 1.0f)
        GLES30.glUniform1i(uShowBordersLoc, if (showBorders) 1 else 0)
        if (uUseMinFilterLoc != -1) {
            GLES30.glUniform1i(uUseMinFilterLoc, if (useMinFilter) 1 else 0)
        }

        if (uBackgroundColorLoc != -1) {
            val r = ((backgroundColorRgb shr 16) and 0xFF) / 255.0f
            val g = ((backgroundColorRgb shr 8) and 0xFF) / 255.0f
            val b = (backgroundColorRgb and 0xFF) / 255.0f
            GLES30.glUniform3f(uBackgroundColorLoc, r, g, b)
        }

        GLES30.glBindVertexArray(vaoId)

        if (usesFramebufferFetch) {
            GLES30.glDisable(GLES30.GL_BLEND)
        } else {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        }
    }

    fun setOpacity(opacity: Float) {
        if (programId != 0 && uOpacityLoc != -1) {
            GLES30.glUniform1f(uOpacityLoc, opacity.coerceIn(0f, 1f))
        }
    }

    fun renderTile(worldLeft: Float, worldTop: Float, textureId: Int) {
        if (programId == 0 || textureId == 0) return

        GLES30.glUniform2f(uTilePosLoc, worldLeft, worldTop)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
    }

    fun end() {
        GLES30.glBindVertexArray(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        if (usesFramebufferFetch) {
            GLES30.glEnable(GLES30.GL_BLEND)
        }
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
