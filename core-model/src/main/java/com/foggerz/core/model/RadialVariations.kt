package com.foggerz.core.model

/**
 * Deterministic timing-recipe variations — native port of
 * `web/radial-timing-variations.js` (pure logic). Every variation is derived
 * from the canonical (minimal-period) values and deduplicated by signature.
 */
data class TimingVariation(
    val id: String,
    val label: String,
    val kind: String,
    val values: List<Int>,
    val signature: String,
    val phase: Int? = null,
) {
    fun toPattern(): RadialPattern = RadialPattern(id = "variation:$id", label = label, values = values)
}

object RadialVariations {
    const val MAX_PHASE_VARIANTS = 12

    fun canonicalValues(values: List<Int>): List<Int> =
        RadialRecipes.minimalPeriod(RadialRecipes.normalizeValues(values))

    fun signature(values: List<Int>): String =
        RadialRecipes.normalizeValues(values).joinToString(",")

    fun reverseValues(values: List<Int>): List<Int> =
        RadialRecipes.normalizeValues(values).reversed()

    fun palindromeValues(values: List<Int>): List<Int> {
        val source = RadialRecipes.normalizeValues(values)
        if (source.size < 2) return source
        val reflected = source.subList(0, source.size - 1).reversed()
        return (source + reflected).take(RadialRecipes.MAX_VALUES)
    }

    fun pulseValues(values: List<Int>): List<Int> {
        val source = RadialRecipes.normalizeValues(values)
        if (source.size == 1) {
            return listOf(minOf(8, source[0] + 1), maxOf(1, source[0] - 1))
        }
        return source.mapIndexed { index, value ->
            if (index % 2 == 0) minOf(8, value + 1) else maxOf(1, value - 1)
        }
    }

    fun compressValues(values: List<Int>): List<Int> =
        RadialRecipes.normalizeValues(values).map { maxOf(1, it - 1) }

    fun expandValues(values: List<Int>): List<Int> =
        RadialRecipes.normalizeValues(values).map { minOf(8, it + 1) }

    /** Phases first (Original, Phase 2, ...), then the named transforms. */
    fun generateVariations(values: List<Int>): List<TimingVariation> {
        val source = canonicalValues(values)
        if (source.isEmpty()) return emptyList()
        val result = ArrayList<TimingVariation>()
        val seen = HashSet<String>()
        fun add(id: String, label: String, kind: String, next: List<Int>, phase: Int? = null) {
            val normalized = canonicalValues(next)
            if (normalized.isEmpty()) return
            val key = signature(normalized)
            if (!seen.add(key)) return
            result.add(TimingVariation(id, label, kind, normalized, key, phase))
        }
        val phaseCount = minOf(source.size, MAX_PHASE_VARIANTS)
        for (phase in 0 until phaseCount) {
            add(
                "phase-$phase",
                if (phase == 0) "Original" else "Phase ${phase + 1}",
                "phase",
                RadialRecipes.rotateValues(source, phase),
                phase,
            )
        }
        add("reverse", "Reverse", "reverse", reverseValues(source))
        add("palindrome", "Palindrome", "palindrome", palindromeValues(source))
        add("pulse", "Pulse", "pulse", pulseValues(source))
        add("compress", "Compress", "compress", compressValues(source))
        add("expand", "Expand", "expand", expandValues(source))
        return result
    }

    /** "Base · Label" fitted into 32 chars, the label keeping priority. */
    fun variationName(recipeName: String?, variationLabel: String?): String {
        val base = recipeName ?: "Recipe"
        val label = variationLabel ?: "Variation"
        val separator = " · "
        val maximum = 32
        val safeLabel = label.take(maxOf(1, maximum - separator.length - 1))
        val safeBase = base.take(maxOf(1, maximum - separator.length - safeLabel.length))
        return "$safeBase$separator$safeLabel".take(maximum)
    }
}
