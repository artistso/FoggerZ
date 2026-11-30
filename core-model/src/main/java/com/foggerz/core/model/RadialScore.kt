package com.foggerz.core.model

/**
 * Timing scores — native port of `web/radial-timing-score.js` (pure logic).
 * A score is a sequence of sections; each section repeats one saved phrase.
 * Compiling concatenates the phrases' values (capped at 120) and reports any
 * sections whose phrase is missing, so a broken score is never applied
 * silently. (The web module's snapshot-diff bookkeeping for renamed/changed
 * sources is not ported; missing detection is.)
 */
data class ScoreSection(
    val arrangementId: String,
    val repeat: Int,
)

data class TimingScore(
    val id: String,
    val label: String,
    val sections: List<ScoreSection>,
    val values: List<Int>,
    val signature: String,
    val rawLength: Int,
    val truncated: Boolean,
    val missingArrangements: List<String>,
    val valid: Boolean,
) {
    fun toPattern(): RadialPattern = RadialPattern(id = id, label = label, values = values)
}

object RadialScore {
    const val MAX_SECTIONS = 8
    const val MAX_REPEAT = 4
    const val MAX_VALUES = 120
    const val MAX_NAME = 32

    fun clampRepeat(value: Int): Int = value.coerceIn(1, MAX_REPEAT)

    fun sanitizeSections(sections: List<ScoreSection>?): List<ScoreSection> {
        val out = ArrayList<ScoreSection>()
        for (section in sections ?: emptyList()) {
            if (out.size >= MAX_SECTIONS) break
            val clean = ScoreSection(section.arrangementId, clampRepeat(section.repeat))
            if (clean.arrangementId.isNotEmpty()) out.add(clean)
        }
        return out
    }

    fun scoreName(sections: List<ScoreSection>, phrases: List<TimingPhrase>): String {
        val byId = phrases.associateBy { it.id }
        val parts = sanitizeSections(sections).map { section ->
            val label = byId[section.arrangementId]?.label ?: "Missing Phrase"
            label + if (section.repeat > 1) " ×${section.repeat}" else ""
        }
        val full = parts.joinToString(" ⇒ ").ifEmpty { "Timing Score" }
        if (full.length <= MAX_NAME) return full
        val tail = if (parts.size > 1) " ⇒ +${parts.size - 1}" else ""
        return (parts.firstOrNull() ?: "Timing Score").take(maxOf(1, MAX_NAME - tail.length)) + tail
    }

    fun createScore(sections: List<ScoreSection>, phrases: List<TimingPhrase>): TimingScore? {
        val safe = sanitizeSections(sections)
        if (safe.isEmpty()) return null
        val byId = phrases.associateBy { it.id }
        val missing = ArrayList<String>()
        var rawLength = 0
        val result = ArrayList<Int>()
        for (section in safe) {
            val phrase = byId[section.arrangementId]
            if (phrase == null) {
                missing.add(section.arrangementId)
                continue
            }
            rawLength += phrase.values.size * section.repeat
            var cycle = 0
            while (cycle < section.repeat && result.size < MAX_VALUES) {
                for (value in phrase.values) {
                    if (result.size >= MAX_VALUES) break
                    result.add(value)
                }
                cycle++
            }
        }
        if (result.isEmpty()) return null
        val values = RadialVariations.canonicalValues(result)
        val key = safe.joinToString("+") { "${it.arrangementId}x${it.repeat}" }
        return TimingScore(
            id = "score:$key",
            label = scoreName(safe, phrases),
            sections = safe,
            values = values,
            signature = RadialRecipes.valuesSignature(values),
            rawLength = rawLength,
            truncated = rawLength > MAX_VALUES,
            missingArrangements = missing,
            valid = missing.isEmpty(),
        )
    }
}
