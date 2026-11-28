package com.foggerz.engine.gl

import com.foggerz.core.common.Command
import com.foggerz.core.common.IntRect
import java.util.concurrent.ConcurrentHashMap

/**
 * Converts between GL bottom-up RGBA8 byte arrays and Android/JVM top-down ARGB int arrays.
 */
object PixelConvert {

    fun rgbaBottomUpToArgbTopDown(rgba: ByteArray, width: Int, height: Int): IntArray {
        require(rgba.size >= width * height * 4) { "rgba too small" }
        val argb = IntArray(width * height)
        for (y in 0 until height) {
            val srcRow = (height - 1 - y) * width * 4
            val dstRow = y * width
            for (x in 0 until width) {
                val si = srcRow + x * 4
                val r = rgba[si].toInt() and 0xFF
                val g = rgba[si + 1].toInt() and 0xFF
                val b = rgba[si + 2].toInt() and 0xFF
                val a = rgba[si + 3].toInt() and 0xFF
                argb[dstRow + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return argb
    }

    fun argbTopDownToRgbaBottomUp(argb: IntArray, width: Int, height: Int): ByteArray {
        require(argb.size >= width * height) { "argb too small" }
        val rgba = ByteArray(width * height * 4)
        for (y in 0 until height) {
            val srcRow = y * width
            val dstRow = (height - 1 - y) * width * 4
            for (x in 0 until width) {
                val c = argb[srcRow + x]
                val di = dstRow + x * 4
                rgba[di] = ((c shr 16) and 0xFF).toByte()
                rgba[di + 1] = ((c shr 8) and 0xFF).toByte()
                rgba[di + 2] = (c and 0xFF).toByte()
                rgba[di + 3] = ((c ushr 24) and 0xFF).toByte()
            }
        }
        return rgba
    }
}

/**
 * Heap-backed store of top-down ARGB surface snapshots so artwork survives EGL context loss.
 */
class SurfaceBackupStore {
    data class Entry(val width: Int, val height: Int, val argb: IntArray)

    private val map = ConcurrentHashMap<Long, Entry>()

    val isEmpty: Boolean get() = map.isEmpty()
    val size: Int get() = map.size

    fun put(surfaceId: Long, width: Int, height: Int, argb: IntArray) {
        map[surfaceId] = Entry(width, height, argb)
    }

    fun get(surfaceId: Long): Entry? = map[surfaceId]

    fun entries(): Map<Long, Entry> = HashMap(map)

    fun clear() {
        map.clear()
    }
}

/**
 * Reversible pixel snapshot of a dirty rectangle on a specific cel surface.
 */
data class StrokeSnapshot(
    val surfaceId: Long,
    val glRect: IntRect,
    val rgbaBytes: ByteArray,
)

class StrokeCommand(
    override val label: String = "Stroke",
    private val before: StrokeSnapshot,
    private val after: StrokeSnapshot,
    private val restore: (StrokeSnapshot) -> Unit,
) : Command {
    override fun apply() {
        restore(after)
    }

    override fun revert() {
        restore(before)
    }
}
