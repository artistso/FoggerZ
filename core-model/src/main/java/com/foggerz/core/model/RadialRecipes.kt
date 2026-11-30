package com.foggerz.core.model

/**
 * Reusable radial timing recipes — native port of `web/radial-timing-recipes.js`
 * (pure logic; the web module's DOM shelf is replaced by the TIMING panel).
 *
 * A recipe is a named list of hold values (1..8). Values are canonicalized to
 * their minimal period, capped at [MAX_VALUES]; libraries are capped at
 * [MAX_RECIPES] with unique ids and (case-insensitively) unique names.
 */
data class TimingRecipe(
    val id: String,
    val name: String,
    val values: List<Int>,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
) {
    /** This recipe as an applicable hold pattern. */
    fun toPattern(): RadialPattern = RadialPattern(id = "recipe:$id", label = name, values = values)
}

object RadialRecipes {
    const val MAX_RECIPES = 24
    const val MAX_NAME = 32
    const val MAX_ID = 48
    const val MAX_VALUES = 120

    fun normalizeValues(values: List<Int>?): List<Int> =
        (values ?: emptyList()).take(MAX_VALUES).map { RadialPatterns.clampHold(it) }

    fun cleanName(value: String?): String =
        (value ?: "").replace(Regex("\\s+"), " ").trim().take(MAX_NAME)

    fun cleanId(value: String?): String =
        (value ?: "").replace(Regex("[^a-zA-Z0-9_-]"), "").take(MAX_ID)

    /** The shortest prefix whose repetition reproduces [values] exactly. */
    fun minimalPeriod(values: List<Int>): List<Int> {
        val source = normalizeValues(values)
        if (source.isEmpty()) return emptyList()
        for (size in 1..source.size) {
            if (source.size % size != 0) continue
            var matches = true
            for (i in size until source.size) {
                if (source[i] != source[i % size]) { matches = false; break }
            }
            if (matches) return source.subList(0, size)
        }
        return source
    }

    fun rotateValues(values: List<Int>, phase: Int): List<Int> {
        val source = normalizeValues(values)
        if (source.isEmpty()) return emptyList()
        val offset = ((phase % source.size) + source.size) % source.size
        return source.indices.map { source[(it + offset) % source.size] }
    }

    fun transformValues(values: List<Int>, phase: Int, reverse: Boolean): List<Int> {
        val rotated = rotateValues(values, phase)
        return if (reverse) rotated.reversed() else rotated
    }

    fun valuesSignature(values: List<Int>): String = normalizeValues(values).joinToString(",")

    private fun uniqueText(
        base: String,
        seen: Set<String>,
        maxLength: Int,
        separator: String,
        normalizer: (String) -> String,
    ): String {
        val first = base.take(maxLength)
        if (normalizer(first) !in seen) return first
        for (suffix in 2 until 10000) {
            val tail = "$separator$suffix"
            val candidate = base.take(maxOf(1, maxLength - tail.length)) + tail
            if (normalizer(candidate) !in seen) return candidate
        }
        throw IllegalStateException("Unable to create a unique timing recipe identifier")
    }

    fun uniqueId(base: String, seen: Set<String>): String =
        uniqueText(base, seen, MAX_ID, "-") { it }

    fun uniqueName(base: String, seenLowercase: Set<String>): String =
        uniqueText(base, seenLowercase, MAX_NAME, " ") { it.lowercase() }

    fun sanitizeRecipe(
        id: String?,
        name: String?,
        values: List<Int>?,
        index: Int,
        nowEpochMs: Long,
        createdAtEpochMs: Long = nowEpochMs,
        updatedAtEpochMs: Long = createdAtEpochMs,
    ): TimingRecipe {
        val period = minimalPeriod(values ?: emptyList())
        return TimingRecipe(
            id = cleanId(id).ifEmpty { "recipe-${index + 1}" },
            name = cleanName(name).ifEmpty { "Recipe ${index + 1}" },
            values = if (period.isEmpty()) listOf(1) else period,
            createdAtEpochMs = createdAtEpochMs,
            updatedAtEpochMs = updatedAtEpochMs,
        )
    }

    /** Sanitizes a whole library: per-recipe cleanup + unique ids/names + cap. */
    fun sanitizeLibrary(recipes: List<TimingRecipe>, nowEpochMs: Long): List<TimingRecipe> {
        val seenIds = HashSet<String>()
        val seenNames = HashSet<String>()
        val out = ArrayList<TimingRecipe>()
        for ((index, input) in recipes.withIndex()) {
            if (out.size >= MAX_RECIPES) break
            val clean = sanitizeRecipe(
                input.id, input.name, input.values, index, nowEpochMs,
                createdAtEpochMs = input.createdAtEpochMs,
                updatedAtEpochMs = input.updatedAtEpochMs,
            )
            val withId = clean.copy(id = uniqueId(clean.id, seenIds))
            val withName = withId.copy(name = uniqueName(withId.name, seenNames))
            seenIds.add(withName.id)
            seenNames.add(withName.name.lowercase())
            out.add(withName)
        }
        return out
    }
}
