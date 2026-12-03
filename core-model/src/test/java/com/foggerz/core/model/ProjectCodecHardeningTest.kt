package com.foggerz.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * W8 hardening: a corrupt or hostile .foggerz document must fail with a
 * clean IllegalArgumentException, never a crash (index-out-of-bounds,
 * null dereference) or an allocation bomb.
 */
class ProjectCodecHardeningTest {

    private fun doc(
        format: String = "\"foggerz-project\"",
        canvas: String = """{"width": 320, "height": 240, "fps": 24}""",
        scenes: String = """[{"id": "s1", "name": "S", "frameCount": 24,
            "layers": [{"id": "l1", "name": "L", "blendMode": "NORMAL", "cels": []}]}]""",
    ): String = """{
        "format": $format, "version": 1, "id": "p1", "name": "P",
        "canvas": $canvas, "scenes": $scenes
    }"""

    private fun sceneWithCels(cels: String, frameCount: Int = 24): String =
        """[{"id": "s1", "name": "S", "frameCount": $frameCount,
            "layers": [{"id": "l1", "name": "L", "blendMode": "NORMAL", "cels": $cels}]}]"""

    @Test
    fun validDocumentDecodes() {
        val project = ProjectCodec.fromJsonString(doc())
        assertEquals(1, project.scenes.size)
        assertEquals(24, project.scenes[0].frameCount)
    }

    @Test
    fun foreignFormatRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ProjectCodec.fromJsonString(doc(format = "\"someone-elses-format\""))
        }
    }

    @Test
    fun emptyScenesRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ProjectCodec.fromJsonString(doc(scenes = "[]"))
        }
    }

    @Test
    fun sceneWithoutLayersRejected() {
        val scenes = """[{"id": "s1", "name": "S", "frameCount": 24, "layers": []}]"""
        assertThrows(IllegalArgumentException::class.java) {
            ProjectCodec.fromJsonString(doc(scenes = scenes))
        }
    }

    @Test
    fun shortColorArrayFailsCleanly() {
        // Canvas background with only 2 components used to crash with an
        // index-out-of-bounds; now it is a validation error.
        val canvas = """{"width": 320, "height": 240, "fps": 24, "background": [1.0, 0.5]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ProjectCodec.fromJsonString(doc(canvas = canvas))
        }
    }

    @Test
    fun celFrameOutsideSceneRejected() {
        val cels = """[{"frame": 24, "id": "c1", "surfaceId": 7}]"""
        assertThrows(IllegalArgumentException::class.java) {
            ProjectCodec.fromJsonString(doc(scenes = sceneWithCels(cels, frameCount = 24)))
        }
        val negative = """[{"frame": -1, "id": "c1", "surfaceId": 7}]"""
        assertThrows(IllegalArgumentException::class.java) {
            ProjectCodec.fromJsonString(doc(scenes = sceneWithCels(negative)))
        }
    }

    @Test
    fun canvasDimensionsBounded() {
        assertThrows(IllegalArgumentException::class.java) {
            ProjectCodec.fromJsonString(doc(canvas = """{"width": 0, "height": 240, "fps": 24}"""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProjectCodec.fromJsonString(doc(canvas = """{"width": 100000, "height": 240, "fps": 24}"""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProjectCodec.fromJsonString(doc(canvas = """{"width": 320, "height": 240, "fps": 0}"""))
        }
    }

    @Test
    fun frameCountBounded() {
        assertThrows(IllegalArgumentException::class.java) {
            ProjectCodec.fromJsonString(doc(scenes = sceneWithCels("[]", frameCount = 0)))
        }
    }

    @Test
    fun playbackRangeClampedIntoScene() {
        val scenes = """[{"id": "s1", "name": "S", "frameCount": 24,
            "playbackStart": -5, "playbackEnd": 999,
            "layers": [{"id": "l1", "name": "L", "blendMode": "NORMAL", "cels": []}]}]"""
        val project = ProjectCodec.fromJsonString(doc(scenes = scenes))
        assertEquals(0, project.scenes[0].playbackRange.first)
        assertEquals(23, project.scenes[0].playbackRange.last)
    }
}
