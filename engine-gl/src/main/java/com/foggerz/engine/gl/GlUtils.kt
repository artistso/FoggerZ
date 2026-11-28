package com.foggerz.engine.gl

import android.content.Context
import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Compiles and links a GLSL ES 3.0 program from [vertexSrc] and [fragmentSrc].
 */
fun linkProgram(vertexSrc: String, fragmentSrc: String): Int {
    val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSrc)
    val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSrc)
    val prog = GLES30.glCreateProgram()
    GLES30.glAttachShader(prog, vs)
    GLES30.glAttachShader(prog, fs)
    GLES30.glLinkProgram(prog)
    val status = IntArray(1)
    GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
    GLES30.glDeleteShader(vs)
    GLES30.glDeleteShader(fs)
    if (status[0] == 0) {
        val log = GLES30.glGetProgramInfoLog(prog)
        GLES30.glDeleteProgram(prog)
        error("Program link failed: $log")
    }
    return prog
}

private fun compileShader(type: Int, src: String): Int {
    val shader = GLES30.glCreateShader(type)
    GLES30.glShaderSource(shader, src)
    GLES30.glCompileShader(shader)
    val status = IntArray(1)
    GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
    if (status[0] == 0) {
        val log = GLES30.glGetShaderInfoLog(shader)
        GLES30.glDeleteShader(shader)
        error("Shader compile failed: $log")
    }
    return shader
}

/** Reads an asset text file as UTF-8. */
fun Context.readAsset(path: String): String =
    assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }

/** Allocates a direct native-order [FloatBuffer] of [floatCount] elements. */
fun directFloatBuffer(floatCount: Int): FloatBuffer =
    ByteBuffer.allocateDirect(floatCount * Float.SIZE_BYTES)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

/** Allocates a direct [FloatBuffer] populated with [values] and rewound to position 0. */
fun floatBuffer(values: FloatArray): FloatBuffer =
    directFloatBuffer(values.size).apply {
        put(values)
        position(0)
    }
