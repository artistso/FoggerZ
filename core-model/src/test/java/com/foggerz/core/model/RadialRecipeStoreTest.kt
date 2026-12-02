package com.foggerz.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pins the recipe-library persistence codec (encode/decode round-trip). */
class RadialRecipeStoreTest {

    private val now = 1_700_000_000_000L

    @Test fun roundTripPreservesLibrary() {
        val library = listOf(
            TimingRecipe("ones", "Ones", listOf(1), createdAtEpochMs = 10L, updatedAtEpochMs = 11L),
            TimingRecipe("ease", "Ease In", listOf(3, 2, 1), createdAtEpochMs = 12L, updatedAtEpochMs = 13L),
            TimingRecipe("phrase", "Ones ×2 → Twos", listOf(1, 2), createdAtEpochMs = 14L, updatedAtEpochMs = 15L),
        )
        val decoded = RadialRecipes.decodeLibrary(RadialRecipes.encodeLibrary(library), now)
        assertEquals(library.size, decoded.size)
        for ((want, got) in library.zip(decoded)) {
            assertEquals(want.id, got.id)
            assertEquals(want.name, got.name)
            assertEquals(want.values, got.values)
            assertEquals(want.createdAtEpochMs, got.createdAtEpochMs)
            assertEquals(want.updatedAtEpochMs, got.updatedAtEpochMs)
        }
    }

    @Test fun decodeToleratesGarbage() {
        assertTrue(RadialRecipes.decodeLibrary(null, now).isEmpty())
        assertTrue(RadialRecipes.decodeLibrary("", now).isEmpty())
        assertTrue(RadialRecipes.decodeLibrary("not json at all", now).isEmpty())
        assertTrue(RadialRecipes.decodeLibrary("[{\"id\":}]", now).isEmpty())
    }

    @Test fun decodeSanitizesValuesAndCaps() {
        // Hold 9 clamps to 8 through sanitize; repeats collapse to the period.
        val json = "[{\"id\":\"a\",\"name\":\"A\",\"values\":[9,9],\"created\":1,\"updated\":2}]"
        val decoded = RadialRecipes.decodeLibrary(json, now)
        assertEquals(1, decoded.size)
        assertEquals(listOf(8), decoded[0].values)
    }

    @Test fun decodeKeepsEscapedNames() {
        val library = listOf(TimingRecipe("q", "Say \"Hi\" \\ ok", listOf(1, 3)))
        val decoded = RadialRecipes.decodeLibrary(RadialRecipes.encodeLibrary(library), now)
        assertEquals(1, decoded.size)
        assertEquals("Say \"Hi\" \\ ok", decoded[0].name)
    }
}
