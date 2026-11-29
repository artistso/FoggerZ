package com.foggerz.engine.gl

import android.content.Context
import android.opengl.GLES30
import com.foggerz.core.model.Brush
import java.nio.FloatBuffer

/**
 * Stamps brush dabs directly onto a cel surface as textured quads
 * ([stampDirect]): standard source-over blending, destination-out for the
 * eraser. (Quads, not point sprites: quad rasterization is the same path
 * the compositor uses everywhere else in this engine.) Also owns the
 * overlay program used by [blit] to copy one surface into another.
 */
class BrushRenderer(context: Context) {
    private val program = linkProgram(
        context.readAsset("shaders/brush_quad.vert"),
        context.readAsset("shaders/brush_quad.frag"),
    )
    private val uCanvasSize = GLES30.glGetUniformLocation(program, "uCanvasSize")
    private val uColor = GLES30.glGetUniformLocation(program, "uColor")
    private val uHardness = GLES30.glGetUniformLocation(program, "uHardness")

    private val overlayProgram = linkProgram(
        context.readAsset("shaders/composite.vert"),
        context.readAsset("shaders/stroke_overlay.frag"),
    )
    private val oStroke = GLES30.glGetUniformLocation(overlayProgram, "uStroke")
    private val oOpacity = GLES30.glGetUniformLocation(overlayProgram, "uOpacity")

    private val vbo: Int
    private val quadVbo: Int
    private var cpuBuffer: FloatBuffer = directFloatBuffer(INITIAL_DABS * VERTS_PER_DAB * FLOATS_PER_VERTEX)

    init {
        val ids = IntArray(2)
        GLES30.glGenBuffers(2, ids, 0)
        vbo = ids[0]
        quadVbo = ids[1]
        // Fullscreen quad: pos.xy, uv.xy
        val quad = floatArrayOf(
            -1f, -1f, 0f, 0f,
            1f, -1f, 1f, 0f,
            -1f, 1f, 0f, 1f,
            1f, 1f, 1f, 1f,
        )
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * Float.SIZE_BYTES, floatBuffer(quad), GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    /**
     * Stamps [dabs] directly onto [target] with standard source-over blending
     * (destination-out for the eraser). Per-dab alpha = brush opacity × dab
     * flow × tip falloff (in the fragment shader). Build-up brushes accumulate
     * naturally where dabs overlap.
     */
    fun stampDirect(target: GlSurface, brush: Brush, color: com.foggerz.core.model.RgbaColor, dabs: List<Dab>) {
        if (dabs.isEmpty()) return
        target.bind()

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendEquation(GLES30.GL_FUNC_ADD)
        if (brush.kind == com.foggerz.core.model.BrushKind.ERASER) {
            // Eraser: destination-out — coverage removes existing alpha.
            GLES30.glBlendFuncSeparate(
                GLES30.GL_ZERO, GLES30.GL_ONE_MINUS_SRC_ALPHA,
                GLES30.GL_ZERO, GLES30.GL_ONE_MINUS_SRC_ALPHA,
            )
        } else {
            GLES30.glBlendFuncSeparate(
                GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA,
                GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA,
            )
        }

        GLES30.glUseProgram(program)
        GLES30.glUniform2f(uCanvasSize, target.width.toFloat(), target.height.toFloat())
        GLES30.glUniform1f(uHardness, brush.hardness)
        GLES30.glUniform4f(uColor, color.r, color.g, color.b, brush.opacity)

        ensureCapacity(dabs.size)
        cpuBuffer.clear()
        // Two triangles per dab; per-vertex: center, size, angle, flow, corner.
        for (d in dabs) {
            for (c in CORNERS) {
                cpuBuffer.put(d.center.x)
                cpuBuffer.put(d.center.y)
                cpuBuffer.put(d.size)
                cpuBuffer.put(d.rotationRad)
                cpuBuffer.put(d.flow)
                cpuBuffer.put(c[0])
                cpuBuffer.put(c[1])
            }
        }
        cpuBuffer.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER, dabs.size * VERTS_PER_DAB * FLOATS_PER_VERTEX * Float.SIZE_BYTES,
            cpuBuffer, GLES30.GL_DYNAMIC_DRAW,
        )

        val stride = FLOATS_PER_VERTEX * Float.SIZE_BYTES
        GLES30.glEnableVertexAttribArray(0) // aCenter
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1) // aSize
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, stride, 2 * Float.SIZE_BYTES)
        GLES30.glEnableVertexAttribArray(2) // aAngle
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, stride, 3 * Float.SIZE_BYTES)
        GLES30.glEnableVertexAttribArray(3) // aFlow
        GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, stride, 4 * Float.SIZE_BYTES)
        GLES30.glEnableVertexAttribArray(4) // aCorner
        GLES30.glVertexAttribPointer(4, 2, GLES30.GL_FLOAT, false, stride, 5 * Float.SIZE_BYTES)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, dabs.size * VERTS_PER_DAB)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glDisableVertexAttribArray(3)
        GLES30.glDisableVertexAttribArray(4)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    /**
     * Copies [src]'s pixels into [dst], replacing them (blend disabled). Used to seed a
     * stroke preview surface from the untouched cel before overlaying the wet stroke.
     */
    fun blit(dst: GlSurface, src: GlSurface) {
        dst.bind()
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glUseProgram(overlayProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, src.textureId)
        GLES30.glUniform1i(oStroke, 0)
        GLES30.glUniform1f(oOpacity, 1f)
        drawQuad(overlayProgram)
    }

    private fun drawQuad(@Suppress("UNUSED_PARAMETER") program: Int) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        val stride = 4 * Float.SIZE_BYTES
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, stride, 2 * Float.SIZE_BYTES)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun ensureCapacity(dabCount: Int) {
        val needed = dabCount * VERTS_PER_DAB * FLOATS_PER_VERTEX
        if (cpuBuffer.capacity() < needed) {
            cpuBuffer = directFloatBuffer(needed * 2)
        }
    }

    fun release() {
        GLES30.glDeleteBuffers(2, intArrayOf(vbo, quadVbo), 0)
        GLES30.glDeleteProgram(program)
        GLES30.glDeleteProgram(overlayProgram)
    }

    private companion object {
        const val FLOATS_PER_VERTEX = 7   // center.xy, size, angle, flow, corner.xy
        const val VERTS_PER_DAB = 6       // two triangles
        const val INITIAL_DABS = 1024

        /** Quad corners for the two dab triangles, in [-1,1] dab space. */
        val CORNERS: Array<FloatArray> = arrayOf(
            floatArrayOf(-1f, -1f), floatArrayOf(1f, -1f), floatArrayOf(-1f, 1f),
            floatArrayOf(-1f, 1f), floatArrayOf(1f, -1f), floatArrayOf(1f, 1f),
        )
    }
}
