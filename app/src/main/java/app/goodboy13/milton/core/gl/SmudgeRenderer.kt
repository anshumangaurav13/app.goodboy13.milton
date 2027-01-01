package app.goodboy13.milton.core.gl

import android.opengl.GLES30.*
import app.goodboy13.milton.core.tile.RasterTile
import app.goodboy13.milton.core.tile.TileCoord
import app.goodboy13.milton.core.tile.TileMap

/**
 * Copy the touched part of one layer before writing any of it. This keeps sampling independent
 * of tile order, texture storage (array or 2D), the paper, and all other layers.
 */
internal class SmudgeRenderer {
    private var program = 0
    private val texture = IntArray(1)
    private val framebuffer = IntArray(1)
    private var capacity = 0
    private var origin = 0
    private var params = 0
    private var trace = 0
    private var stepCount = 0
    private val localSteps = FloatArray(SmudgePath.MAX_STEPS * 4)
    private val targets = ArrayList<RasterTile>(9)

    private fun prepare(size: Int) {
        if (program == 0) {
            program = GlUtils.createProgram(VERTEX, FRAGMENT)
            glUseProgram(program)
            glUniform1i(glGetUniformLocation(program, "uSource"), 0)
            origin = glGetUniformLocation(program, "uOrigin")
            params = glGetUniformLocation(program, "uParams")
            trace = glGetUniformLocation(program, "uSteps[0]")
            stepCount = glGetUniformLocation(program, "uCount")
            glGenTextures(1, texture, 0)
            glGenFramebuffers(1, framebuffer, 0)
        }
        if (capacity >= size) return
        val side = (size + 127) / 128 * 128
        glBindTexture(GL_TEXTURE_2D, texture[0])
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, side, side, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer[0])
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture[0], 0)
        check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE)
        capacity = side
    }

    fun draw(
        map: TileMap,
        path: SmudgePath,
        alphaLock: Boolean,
        beforeWrite: (RasterTile) -> Unit
    ) {
        val left = path.left
        val top = path.top
        val right = path.right
        val bottom = path.bottom
        val width = right - left
        val height = bottom - top
        val size = TileCoord.TILE_SIZE
        val x0 = Math.floorDiv(left, size)
        val x1 = Math.floorDiv(right - 1, size)
        val y0 = Math.floorDiv(top, size)
        val y1 = Math.floorDiv(bottom - 1, size)

        // Empty canvas must not allocate tiles, build shaders, or create undo entries.
        var hasPaint = false
        for (ty in y0..y1) for (tx in x0..x1) {
            val tile = map.getExistingTile(tx, ty) ?: continue
            if (tile.isOnDisk) tile.ensureResident(map.cacheDir)
            if (tile.hasContent) hasPaint = true
        }
        if (!hasPaint) return

        glActiveTexture(GL_TEXTURE0)
        prepare(maxOf(width, height))
        targets.clear()
        for (ty in y0..y1) for (tx in x0..x1) {
            val tile = if (alphaLock) map.getExistingTile(tx, ty) ?: continue else map.getOrCreateTile(tx, ty)
            if (alphaLock && !tile.hasContent) continue
            beforeWrite(tile)
            if (!tile.isInitialized) tile.initGl()
            targets.add(tile)
        }

        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer[0])
        glDisable(GL_BLEND)
        if (x0 != x1 || y0 != y1) {
            glEnable(GL_SCISSOR_TEST)
            glScissor(0, 0, width, height)
            glClearColor(0f, 0f, 0f, 0f)
            glClear(GL_COLOR_BUFFER_BIT)
        }
        glDisable(GL_SCISSOR_TEST)
        for (tile in targets) {
            if (!tile.hasContent) continue
            val ox = tile.coord.tx * size - left
            val oy = bottom - (tile.coord.ty + 1) * size
            val l = maxOf(0, -ox)
            val b = maxOf(0, -oy)
            val r = minOf(size, width - ox)
            val t = minOf(size, height - oy)
            glBindFramebuffer(GL_READ_FRAMEBUFFER, tile.fboId)
            glBlitFramebuffer(l, b, r, t, l + ox, b + oy, r + ox, t + oy, GL_COLOR_BUFFER_BIT, GL_NEAREST)
        }

        // Backtrace from the newest sweep. Local coordinates retain precision far from world zero.
        for (i in 0 until path.count) {
            val j = (path.count - 1 - i) * 4
            localSteps[4 * i] = path.steps[j] - left
            localSteps[4 * i + 1] = bottom - path.steps[j + 1]
            localSteps[4 * i + 2] = path.steps[j + 2]
            localSteps[4 * i + 3] = -path.steps[j + 3]
        }
        glUseProgram(program)
        glBindTexture(GL_TEXTURE_2D, texture[0])
        glUniform4fv(trace, path.count, localSteps, 0)
        glUniform1i(stepCount, path.count)
        glUniform4f(params, 1f / (path.radius * path.radius), 1f / capacity,
            if (alphaLock) 1f else 0f, path.radius)
        glViewport(0, 0, size, size)
        glEnable(GL_SCISSOR_TEST)
        for (tile in targets) {
            val ox = tile.coord.tx * size - left
            val oy = bottom - (tile.coord.ty + 1) * size
            val l = maxOf(0, -ox)
            val b = maxOf(0, -oy)
            val r = minOf(size, width - ox)
            val t = minOf(size, height - oy)
            glBindFramebuffer(GL_FRAMEBUFFER, tile.fboId)
            glScissor(l, b, r - l, t - b)
            glUniform4f(origin, ox.toFloat(), oy.toFloat(), width.toFloat(), height.toFloat())
            glDrawArrays(GL_TRIANGLES, 0, 3)
            tile.changes.includeRect(l, b, r, t)
            tile.hasContent = true
        }
        targets.clear()
        glDisable(GL_SCISSOR_TEST)
        glBindTexture(GL_TEXTURE_2D, 0)
        glEnable(GL_BLEND)
    }

    fun release() {
        if (program == 0) return
        glDeleteProgram(program)
        glDeleteFramebuffers(1, framebuffer, 0)
        glDeleteTextures(1, texture, 0)
        program = 0
        capacity = 0
    }

    private companion object {
        const val VERTEX = """#version 300 es
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(2.0 * p - 1.0, 0.0, 1.0);
            }
        """
        const val FRAGMENT = """#version 300 es
            precision highp float;
            uniform highp sampler2D uSource;
            uniform vec4 uOrigin;
            uniform vec4 uParams;
            uniform int uCount;
            uniform vec4 uSteps[${SmudgePath.MAX_STEPS}];
            out vec4 color;
            void main() {
                vec2 p = gl_FragCoord.xy + uOrigin.xy;
                vec2 q = p;
                for (int i = 0; i < uCount; ++i) {
                    vec4 step = uSteps[i];
                    vec2 d = q - step.xy;
                    float falloff = 1.0 - smoothstep(0.0, 1.0, dot(d,d) * uParams.x);
                    q -= step.zw * falloff;
                }
                vec2 pull = q - p;
                if (dot(pull,pull) < 0.000001) discard;
                vec4 dst = texelFetch(uSource, ivec2(p), 0);
                if (uParams.z > 0.5 && dst.a == 0.0) discard;
                // Diffuse along the stroke. Variance grows with distance so slow strokes and
                // coalesced pen samples mix at similar rates. Keep the cross-stroke detail.
                float travel = length(pull);
                float spread = min(0.39 * uParams.w, 0.63 * sqrt(uParams.w * travel));
                // The reused texture can be larger than this capture. Keep all taps inside it.
                vec2 c = clamp(p + 0.88 * pull, vec2(0.5), uOrigin.zw - 0.5);
                vec2 room = min(c, uOrigin.zw - c) - 0.5;
                spread = min(spread, min(room.x, room.y));
                vec2 along = pull * (spread * uParams.y / travel);
                vec2 across = vec2(-along.y, along.x) * 0.32;
                vec2 center = c * uParams.y;
                vec4 paint = texture(uSource, center) * 0.14;
                vec2 d = 0.13 * along + 0.74 * across;
                paint += (texture(uSource, center + d) + texture(uSource, center - d)) * 0.12;
                d = 0.29 * along - 0.52 * across;
                paint += (texture(uSource, center + d) + texture(uSource, center - d)) * 0.11;
                d = 0.46 * along + 0.16 * across;
                paint += (texture(uSource, center + d) + texture(uSource, center - d)) * 0.09;
                d = 0.66 * along - 0.38 * across;
                paint += (texture(uSource, center + d) + texture(uSource, center - d)) * 0.07;
                d = 0.91 * along + 0.21 * across;
                paint += (texture(uSource, center + d) + texture(uSource, center - d)) * 0.04;
                // Mix premultiplied RGBA. A dry edge has less influence than loaded paint.
                if (uParams.z > 0.5 && paint.a <= 0.00001) discard;
                color = mix(dst, paint, 0.97 - 0.68 * max(dst.a - paint.a, 0.0));
                if (uParams.z > 0.5) {
                    color = vec4(color.rgb * (dst.a / max(color.a, 0.00001)), dst.a);
                }
            }
        """
    }
}
