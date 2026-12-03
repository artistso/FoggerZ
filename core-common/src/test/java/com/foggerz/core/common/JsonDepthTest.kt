package com.foggerz.core.common

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The JSON parser caps nesting depth so untrusted input cannot blow the stack. */
class JsonDepthTest {

    @Test
    fun deeplyNestedInputFailsCleanly() {
        val bomb = "[".repeat(500) + "]".repeat(500)
        assertThrows(JsonParseException::class.java) { parseJson(bomb) }
    }

    @Test
    fun ordinaryNestingParses() {
        val value = parseJson("""{"a": {"b": [1, 2, {"c": [true, null]}]}}""")
        assertTrue(value is JsonValue.Obj)
    }
}
