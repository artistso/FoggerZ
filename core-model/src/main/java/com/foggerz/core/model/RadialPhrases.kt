package com.foggerz.core.model

/**
 * Timing phrases — native port of `web/radial-timing-phrases.js` (pure logic).
 * A phrase is a sequence of segments; each segment repeats one recipe's
 * canonical values. Compiling concatenates the segments (capped at 120
 * values) and canonicalizes to the minimal period.
 */
data class PhraseSegment(
    val recipeId: String,
    val repeat: Int,
)

data class TimingPhrase(
    val id: String,
    val label: String,
    val segments: List<PhraseSegment>,
    val values: List<Int>,
    val signature: String,
    val rawLength: Int,
    val truncated: Boolean,
) {
    fun toPattern(): RadialPattern = RadialPattern(id = id, label = label, values = values)
}

object RadialPhrases {
    const val MAX_SEGMENTS = 8
    const val MAX_REPEAT = 4
    const val MAX_VALUES = 120

    fun clampRepeat(value: Int): Int = value.coerceIn(1, MAX_REPEAT)

    fun sanitizeSegments(segments: List<PhraseSegment>?, library: List<TimingRecipe>): List<PhraseSegment> {
        val ids = library.map { it.id }.toSet()
        val out = ArrayList<PhraseSegment>()
        for (segment in segments ?: emptyList()) {
            if (out.size >= MAX_SEGMENTS) break
            val clean = PhraseSegment(segment.recipeId, clampRepeat(segment.repeat))
            if (clean.recipeId.isNotEmpty() && clean.recipeId in ids) out.add(clean)
        }
        return out
    }

    fun compileSegments(
        segments: List<PhraseSegment>,
        library: List<TimingRecipe>,
        maximum: Int = MAX_VALUES,
    ): List<Int> {
        val limit = maximum.coerceIn(1, MAX_VALUES)
        val safe = sanitizeSegments(segments, library)
        val byId = library.associateBy { it.id }
        val result = ArrayList<Int>()
        for (segment in safe) {
            val values = byId[segment.recipeId]?.let { RadialVariations.canonicalValues(it.values) } ?: continue
            var cycle = 0
            while (cycle < segment.repeat && result.size < limit) {
                for (value in values) {
                    if (result.size >= limit) break
                    result.add(value)
                }
                cycle++
            }
            if (result.size >= limit) break
        }
        return RadialVariations.canonicalValues(result)
    }

    fun phraseName(segments: List<PhraseSegment>, library: List<TimingRecipe>): String {
        val safe = sanitizeSegments(segments, library)
        val byId = library.associateBy { it.id }
        val parts = safe.mapNotNull { segment ->
            val recipe = byId[segment.recipeId] ?: return@mapNotNull null
            recipe.name + if (segment.repeat > 1) " ×${segment.repeat}" else ""
        }
        val full = parts.joinToString(" → ").ifEmpty { "Timing Phrase" }
        val maximum = 32
        if (full.length <= maximum) return full
        val tail = if (parts.size > 1) " → +${parts.size - 1}" else ""
        return (parts.firstOrNull() ?: "Timing Phrase").take(maxOf(1, maximum - tail.length)) + tail
    }

    fun createPhrase(segments: List<PhraseSegment>, library: List<TimingRecipe>): TimingPhrase? {
        val safe = sanitizeSegments(segments, library)
        if (safe.isEmpty()) return null
        val byId = library.associateBy { it.id }
        val rawLength = safe.sumOf { segment ->
            val values = byId[segment.recipeId]?.let { RadialVariations.canonicalValues(it.values) } ?: emptyList()
            values.size * segment.repeat
        }
        val values = compileSegments(safe, library, MAX_VALUES)
        if (values.isEmpty()) return null
        val key = safe.joinToString("+") { "${it.recipeId}x${it.repeat}" }
        return TimingPhrase(
            id = "phrase:$key",
            label = phraseName(safe, library),
            segments = safe,
            values = values,
            signature = RadialRecipes.valuesSignature(values),
            rawLength = rawLength,
            truncated = rawLength > MAX_VALUES,
        )
    }
}
