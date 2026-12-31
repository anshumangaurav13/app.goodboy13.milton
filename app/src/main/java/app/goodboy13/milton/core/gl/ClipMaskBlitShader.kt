package app.goodboy13.milton.core.gl

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Simple non-framebuffer-fetch fullscreen texture compositor used for clipping mask
 * group compositing (exact hardware `SRC_ATOP` and `DST_IN`) across canvas, thumbnails,
 * offscreen export, and timelapse capture.
 */
class ClipMaskBlitShader {
    private var programId: Int = 0
    private var vaoId: Int = 0
    private var vboId: Int = 0
    private var uTexLoc: Int = -1
    private var uOpacityLoc: Int = -1

    fun initGl() {
        if (programId != 0) return
        val vs = """
            #version 300 es
            layout(location = 0) in vec2 aPosition;
            out vec2 vTexCoord;
            void main() {
                vTexCoord = (aPosition + vec2(1.0)) * 0.5;
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """.trimIndent()
        val fs = """
            #version 300 es
            precision highp float;
            in vec2 vTexCoord;
            uniform sampler2D uTex;
            uniform float uOpacity;
            out vec4 fragColor;
            void main() {
                fragColor = texture(uTex, vTexCoord) * uOpacity;
            }
        """.trimIndent()

        programId = GlUtils.createProgram(vs, fs)
        uTexLoc = GLES30.glGetUniformLocation(programId, "uTex")
        uOpacityLoc = GLES30.glGetUniformLocation(programId, "uOpacity")

        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        vaoId = vaos[0]
        GLES30.glBindVertexArray(vaoId)

        val vbos = IntArray(1)
        GLES30.glGenBuffers(1, vbos, 0)
        vboId = vbos[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        val quad = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)
        val buf = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(quad).position(0)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    enum class BlendMode {
        COPY,
        OVER,
        SRC_ATOP,
        DST_IN
    }

    fun blit(textureId: Int, mode: BlendMode, opacity: Float = 1.0f) {
        if (programId == 0) initGl()
        if (programId == 0 || textureId == 0) return

        GLES30.glUseProgram(programId)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glUniform1i(uTexLoc, 0)
        GLES30.glUniform1f(uOpacityLoc, opacity.coerceIn(0f, 1f))

        when (mode) {
            BlendMode.COPY -> GLES30.glDisable(GLES30.GL_BLEND)
            BlendMode.OVER -> {
                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            }
            BlendMode.SRC_ATOP -> {
                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendFuncSeparate(
                    GLES30.GL_DST_ALPHA,
                    GLES30.GL_ONE_MINUS_SRC_ALPHA,
                    GLES30.GL_ZERO,
                    GLES30.GL_ONE
                )
            }
            BlendMode.DST_IN -> {
                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendFunc(GLES30.GL_ZERO, GLES30.GL_SRC_ALPHA)
            }
        }

        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        GLES30.glBindVertexArray(0)

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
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

/**
 * Reusable pair of RGBA8 offscreen FBOs sized to the active render target for exact
 * non-fetch clipping mask group compositing. Allocated lazily only when clipping masks exist.
 */
class ClipGroupTargets {
    var groupFboId: Int = 0
        private set
    var groupTexId: Int = 0
        private set
    var layerFboId: Int = 0
        private set
    var layerTexId: Int = 0
        private set
    private var allocW: Int = 0
    private var allocH: Int = 0

    fun ensure(width: Int, height: Int) {
        if (allocW == width && allocH == height && groupFboId != 0 && layerFboId != 0) return
        release()
        allocW = width
        allocH = height
        createTarget(width, height).also { (f, t) -> groupFboId = f; groupTexId = t }
        createTarget(width, height).also { (f, t) -> layerFboId = f; layerTexId = t }
    }

    private fun createTarget(width: Int, height: Int): Pair<Int, Int> {
        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        val texId = texIds[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
            width, height, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)

        val fboIds = IntArray(1)
        GLES30.glGenFramebuffers(1, fboIds, 0)
        val fboId = fboIds[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, texId, 0
        )
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return fboId to texId
    }

    fun release() {
        val fbos = intArrayOf(groupFboId, layerFboId).filter { it != 0 }.toIntArray()
        if (fbos.isNotEmpty()) GLES30.glDeleteFramebuffers(fbos.size, fbos, 0)
        val texs = intArrayOf(groupTexId, layerTexId).filter { it != 0 }.toIntArray()
        if (texs.isNotEmpty()) GLES30.glDeleteTextures(texs.size, texs, 0)
        groupFboId = 0; groupTexId = 0
        layerFboId = 0; layerTexId = 0
        allocW = 0; allocH = 0
    }
}
