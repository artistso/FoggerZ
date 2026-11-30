package com.foggerz.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pins the JS semantics of the radial timing suite ports (recipes,
 *  variations, morph, phrases, score) — web/radial-timing-*.js. */
class RadialTimingSuiteTest {

    // ---- Recipes -------------------------------------------------------------
    @Test fun minimalPeriodReducesRepeats() {
        assertEquals(listOf(2), RadialRecipes.minimalPeriod(listOf(2, 2, 2, 2)))
        assertEquals(listOf(1, 2), RadialRecipes.minimalPeriod(listOf(1, 2, 1, 2)))
        assertEquals(listOf(1, 2, 3), RadialRecipes.minimalPeriod(listOf(1, 2, 3)))
        assertEquals(emptyList<Int>(), RadialRecipes.minimalPeriod(emptyList()))
    }

    @Test fun rotateWrapsBothWays() {
        assertEquals(listOf(3, 1, 2), RadialRecipes.rotateValues(listOf(1, 2, 3), -1))
        assertEquals(listOf(2, 3, 1), RadialRecipes.rotateValues(listOf(1, 2, 3), 4))
        assertEquals(listOf(3, 2, 1), RadialRecipes.transformValues(listOf(1, 2, 3), 0, reverse = true))
    }

    @Test fun sanitizeLibraryUniquifiesAndCaps() {
        val dup = TimingRecipe("same", "Same", listOf(1))
        val lib = RadialRecipes.sanitizeLibrary(listOf(dup, dup, dup), nowEpochMs = 7L)
        assertEquals(listOf("same", "same-2", "same-3"), lib.map { it.id })
        assertEquals(listOf("Same", "Same 2", "Same 3"), lib.map { it.name })
        val big = RadialRecipes.sanitizeLibrary((1..40).map { TimingRecipe("r$it", "R$it", listOf(1)) }, 0L)
        assertEquals(RadialRecipes.MAX_RECIPES, big.size)
    }

    @Test fun sanitizeRecipeDefaultsEmptyValuesToOne() {
        val r = RadialRecipes.sanitizeRecipe(null, null, emptyList(), index = 4, nowEpochMs = 3L)
        assertEquals("recipe-5", r.id)
        assertEquals("Recipe 5", r.name)
        assertEquals(listOf(1), r.values)
    }

    // ---- Variations ----------------------------------------------------------
    @Test fun palindromeMirrorsWithoutDuplicatingLast() {
        assertEquals(listOf(1, 2, 3, 2, 1), RadialVariations.palindromeValues(listOf(1, 2, 3)))
        assertEquals(listOf(5), RadialVariations.palindromeValues(listOf(5)))
    }

    @Test fun pulseAlternatesAndHandlesSingle() {
        assertEquals(listOf(4, 2), RadialVariations.pulseValues(listOf(3)))
        assertEquals(listOf(3, 1), RadialVariations.pulseValues(listOf(2, 2)))
        assertEquals(listOf(1, 7), RadialVariations.compressValues(listOf(2, 8)))
        assertEquals(listOf(2, 8), RadialVariations.expandValues(listOf(1, 7)))
    }

    @Test fun generateVariationsDedupesBySignature() {
        val variations = RadialVariations.generateVariations(listOf(1, 2))
        assertEquals("Original", variations.first().label)
        val ids = variations.map { it.id }
        assertTrue("phase-1" in ids)
        assertTrue("palindrome" in ids)
        assertTrue("compress" in ids)
        assertTrue("expand" in ids)
        // reverse of [1,2] equals phase-1's [2,1] -> deduped away.
        assertFalse("reverse" in ids)
        assertEquals(variations.size, variations.map { it.signature }.distinct().size)
        assertEquals(listOf(1, 2, 1), variations.first { it.id == "palindrome" }.values)
    }

    @Test fun variationNameFitsThirtyTwo() {
        val name = RadialVariations.variationName("A very long recipe name indeed yes", "Palindrome")
        assertTrue(name.length <= 32)
        assertTrue(name.endsWith("Palindrome"))
    }

    // ---- Morph ---------------------------------------------------------------
    @Test fun alignmentUsesLcmCapped() {
        assertEquals(6, RadialMorph.alignmentLength(2, 3))
        assertEquals(91, RadialMorph.alignmentLength(7, 13))
        assertEquals(120, RadialMorph.alignmentLength(11, 13))
        assertEquals(2, RadialMorph.greatestCommonDivisor(6, 4))
    }

    @Test fun blendEndpointsAndMidpoint() {
        assertEquals(listOf(1), RadialMorph.blendValues(listOf(1), listOf(3), 0))
        assertEquals(listOf(3), RadialMorph.blendValues(listOf(1), listOf(3), 100))
        assertEquals(listOf(2), RadialMorph.blendValues(listOf(1), listOf(3), 50))
        // [1,2] vs [2] at 50%: aligned [1,2]/[2,2] -> [2,2] -> canonical [2].
        assertEquals(listOf(2), RadialMorph.blendValues(listOf(1, 2), listOf(2), 50))
    }

    @Test fun createBlendBuildsIdAndLabel() {
        val a = TimingRecipe("walk", "Walk", listOf(2))
        val b = TimingRecipe("run", "Run", listOf(1))
        val blend = RadialMorph.createBlend(a, b, 25)!!
        assertEquals("morph:walk:run:25", blend.id)
        assertTrue(blend.label.contains("↔"))
        assertTrue(blend.label.endsWith("· 25%"))
        assertNull(RadialMorph.createBlend(null, b, 25))
    }

    // ---- Phrases -------------------------------------------------------------
    private val library = listOf(
        TimingRecipe("walk", "Walk", listOf(1, 2)),
        TimingRecipe("hold", "Hold", listOf(3)),
    )

    @Test fun phraseCompilesSegmentsWithRepeats() {
        val phrase = RadialPhrases.createPhrase(
            listOf(PhraseSegment("walk", 2), PhraseSegment("hold", 1)),
            library,
        )!!
        assertEquals(listOf(1, 2, 1, 2, 3), phrase.values)
        assertEquals(5, phrase.rawLength)
        assertFalse(phrase.truncated)
        assertEquals("Walk ×2 → Hold", phrase.label)
        assertEquals("phrase:walkx2+holdx1", phrase.id)
    }

    @Test fun phraseDropsUnknownRecipesAndClampsRepeat() {
        val phrase = RadialPhrases.createPhrase(
            listOf(PhraseSegment("ghost", 1), PhraseSegment("hold", 99)),
            library,
        )!!
        assertEquals(1, phrase.segments.size)
        assertEquals(RadialPhrases.MAX_REPEAT, phrase.segments[0].repeat)
        assertNull(RadialPhrases.createPhrase(listOf(PhraseSegment("ghost", 1)), library))
    }

    // ---- Score ---------------------------------------------------------------
    @Test fun scoreCompilesPhrasesAndCanonicalizes() {
        val phrase = RadialPhrases.createPhrase(listOf(PhraseSegment("walk", 1)), library)!!
        val score = RadialScore.createScore(listOf(ScoreSection(phrase.id, 2)), listOf(phrase))!!
        assertEquals(listOf(1, 2), score.values)
        assertEquals(4, score.rawLength)
        assertTrue(score.valid)
        assertTrue(score.missingArrangements.isEmpty())
    }

    @Test fun scoreReportsMissingPhrases() {
        val score = RadialScore.createScore(
            listOf(ScoreSection("phrase:nope", 1), ScoreSection("phrase:alsono", 1)),
            emptyList(),
        )
        // Nothing resolvable -> no score at all (web returns null too when empty).
        assertNull(score)
        val phrase = RadialPhrases.createPhrase(listOf(PhraseSegment("walk", 1)), library)!!
        val mixed = RadialScore.createScore(
            listOf(ScoreSection(phrase.id, 1), ScoreSection("phrase:nope", 1)),
            listOf(phrase),
        )!!
        assertFalse(mixed.valid)
        assertEquals(listOf("phrase:nope"), mixed.missingArrangements)
        assertEquals(listOf(1, 2), mixed.values)
    }
}
