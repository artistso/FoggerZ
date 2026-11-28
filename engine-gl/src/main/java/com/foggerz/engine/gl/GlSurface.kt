package com.foggerz.engine.gl

import android.opengl.GLES30
import com.foggerz.core.common.IntRect
import com.foggerz.core.model.RgbaColor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * An FBO-backed RGBA8 2D texture surface of size [width] x [height] pixels.
 * All calls must execute on the GL thread.
 */
class GlSurface(val width: Int, val height: Int) {
    val textureId: Int
    val fboId: Int

    init {
        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        textureId = texIds[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
            width, height, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null,
        )
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)

        val fboIds = IntArray(1)
        GLES30.glGenFramebuffers(1, fboIds, 0)
        fboId = fboIds[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, textureId, 0,
        )
        clear(RgbaColor.TRANSPARENT)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    /** Binds this surface's FBO and sets the viewport to [width] x [height]. */
    fun bind() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glViewport(0, 0, width, height)
    }

    /** Clears this surface to [color]. */
    fun clear(color: RgbaColor = RgbaColor.TRANSPARENT) {
        bind()
        GLES30.glClearColor(color.r, color.g, color.b, color.a)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
    }

    /**
     * Reads back RGBA8 bytes in GL (bottom-left origin) coordinates for [glRect].
     */
    fun readPixels(glRect: IntRect = IntRect(0, 0, width, height)): ByteArray {
        bind()
        val byteCount = glRect.w * glRect.h * 4
        val buf = ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
        GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1)
        GLES30.glReadPixels(
            glRect.x, glRect.y, glRect.w, glRect.h,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf,
        )
        val out = ByteArray(byteCount)
        buf.position(0)
        buf.get(out)
        return out
    }

    /**
     * Writes RGBA8 [rgbaBytes] into [glRect] (bottom-left origin) of this texture.
     */
    fun writePixels(glRect: IntRect, rgbaBytes: ByteArray) {
        require(rgbaBytes.size >= glRect.w * glRect.h * 4) {
            "Buffer too small: ${rgbaBytes.size} < ${glRect.w * glRect.h * 4}"
        }
        val buf = ByteBuffer.allocateDirect(rgbaBytes.size).order(ByteOrder.nativeOrder())
        buf.put(rgbaBytes)
        buf.position(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexSubImage2D(
            GLES30.GL_TEXTURE_2D, 0,
            glRect.x, glRect.y, glRect.w, glRect.h,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf,
        )
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    fun release() {
        GLES30.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
        GLES30.glDeleteTextures(1, intArrayOf(textureId), 0)
    }
}
