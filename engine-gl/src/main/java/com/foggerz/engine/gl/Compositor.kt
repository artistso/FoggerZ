package com.foggerz.engine.gl

import android.content.Context
import android.opengl.GLES30
import com.foggerz.core.model.BlendMode
import com.foggerz.core.model.RgbaColor

/**
 * Pure descriptor of one layer or onion-skin ghost to composite for a frame.
 */
data class LayerDrawSpec(
    val surfaceId: Long,
    val opacity: Float = 1f,
    val blendMode: BlendMode = BlendMode.NORMAL,
    val tint: RgbaColor = RgbaColor.WHITE,
    val tintStrength: Float = 0f,
)

/**
 * GPU layer compositor and screen presenter.
 *
 * [flatten] blends a list of layers bottom-to-top using ping-pong accumulator surfaces
 * and `composite.frag` (8 blend modes + onion-skin tinting).
 * [present] draws the flattened canvas onto the default framebuffer via `present.frag`
 * under the inverse viewport affine over a transparency checkerboard.
 */
class Compositor(context: Context, canvasW: Int, canvasH: Int) {

    data class LayerDraw(
        val surface: GlSurface,
        val opacity: Float,
        val blendMode: BlendMode,
        val tint: RgbaColor = RgbaColor.WHITE,
        val tintStrength: Float = 0f,
    )

    private val compositeProgram = linkProgram(
        context.readAsset("shaders/composite.vert"),
        context.readAsset("shaders/composite.frag"),
    )
    private val uLayer = GLES30.glGetUniformLocation(compositeProgram, "uLayer")
    private val uBelow = GLES30.glGetUniformLocation(compositeProgram, "uBelow")
    private val uOpacity = GLES30.glGetUniformLocation(compositeProgram, "uOpacity")
    private val uBlend = GLES30.glGetUniformLocation(compositeProgram, "uBlend")
    private val uTint = GLES30.glGetUniformLocation(compositeProgram, "uTint")
    private val uTintStrength = GLES30.glGetUniformLocation(compositeProgram, "uTintStrength")

    private val presentProgram = linkProgram(
        context.readAsset("shaders/composite.vert"),
        context.readAsset("shaders/present.frag"),
    )
    private val pCanvas = GLES30.glGetUniformLocation(presentProgram, "uCanvas")
    private val pScreenSize = GLES30.glGetUniformLocation(presentProgram, "uScreenSize")
    private val pCanvasSize = GLES30.glGetUniformLocation(presentProgram, "uCanvasSize")
    private val pInv = GLES30.glGetUniformLocation(presentProgram, "uInv")
    private val pShowChecker = GLES30.glGetUniformLocation(presentProgram, "uShowChecker")

    private var ping = GlSurface(canvasW, canvasH)
    private var pong = GlSurface(canvasW, canvasH)
    private val quadVbo: Int

    init {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        quadVbo = ids[0]
        val quad = floatArrayOf(
            -1f, -1f, 0f, 0f,
            1f, -1f, 1f, 0f,
            -1f, 1f, 0f, 1f,
            1f, 1f, 1f, 1f,
        )
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            quad.size * Float.SIZE_BYTES,
            floatBuffer(quad),
            GLES30.GL_STATIC_DRAW,
        )
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    fun ensureSize(canvasW: Int, canvasH: Int) {
        if (ping.width == canvasW && ping.height == canvasH) return
        ping.release()
        pong.release()
        ping = GlSurface(canvasW, canvasH)
        pong = GlSurface(canvasW, canvasH)
    }

    /**
     * Flattens [layers] bottom-to-top over [backgroundColor] and returns the accumulator
     * [GlSurface] holding the final result.
     */
    fun flatten(layers: List<LayerDraw>, backgroundColor: RgbaColor = RgbaColor.TRANSPARENT): GlSurface {
        var acc = ping
        var scratch = pong
        acc.clear(backgroundColor)

        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glUseProgram(compositeProgram)

        for (layer in layers) {
            if (layer.opacity <= 0f) continue
            scratch.bind()

            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, layer.surface.textureId)
            GLES30.glUniform1i(uLayer, 0)

            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, acc.textureId)
            GLES30.glUniform1i(uBelow, 1)

            GLES30.glUniform1f(uOpacity, layer.opacity.coerceIn(0f, 1f))
            GLES30.glUniform1i(uBlend, layer.blendMode.ordinal)
            GLES30.glUniform3f(uTint, layer.tint.r, layer.tint.g, layer.tint.b)
            GLES30.glUniform1f(uTintStrength, layer.tintStrength.coerceIn(0f, 1f))

            drawQuad()

            val tmp = acc
            acc = scratch
            scratch = tmp
        }
        return acc
    }

    /**
     * Presents [flattened] onto the screen framebuffer (`fbo = 0`) using the inverse
     * viewport transform [invCoeffs] (`[iax, iay, ibx, iby]`).
     */
    fun present(
        flattened: GlSurface,
        screenW: Int,
        screenH: Int,
        invCoeffs: FloatArray,
        showChecker: Boolean,
    ) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, screenW, screenH)
        GLES30.glDisable(GLES30.GL_BLEND)

        GLES30.glUseProgram(presentProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, flattened.textureId)
        GLES30.glUniform1i(pCanvas, 0)
        GLES30.glUniform2f(pScreenSize, screenW.toFloat(), screenH.toFloat())
        GLES30.glUniform2f(pCanvasSize, flattened.width.toFloat(), flattened.height.toFloat())
        GLES30.glUniform4f(pInv, invCoeffs[0], invCoeffs[1], invCoeffs[2], invCoeffs[3])
        GLES30.glUniform1i(pShowChecker, if (showChecker) 1 else 0)

        drawQuad()
    }

    private fun drawQuad() {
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

    fun release() {
        ping.release()
        pong.release()
        GLES30.glDeleteBuffers(1, intArrayOf(quadVbo), 0)
        GLES30.glDeleteProgram(compositeProgram)
        GLES30.glDeleteProgram(presentProgram)
    }
}
