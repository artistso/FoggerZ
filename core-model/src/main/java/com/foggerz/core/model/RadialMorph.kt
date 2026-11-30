package com.foggerz.core.model

/**
 * Timing morph — native port of `web/radial-timing-morph.js` (pure logic).
 * Blends two recipes at a mix percentage: both value lists are expanded to
 * their least-common-multiple alignment length (capped at 120), lerped per
 * index, clamped to holds, and canonicalized to the minimal period.
 */
data class TimingBlend(
    val id: String,
    val label: String,
    val mix: Int,
    val sourceAId: String,
    val sourceBId: String,
    val alignmentLength: Int,
    val values: List<Int>,
    val signature: String,
) {
    fun toPattern(): RadialPattern = RadialPattern(id = id, label = label, values = values)
}

object RadialMorph {
    const val MAX_ALIGNED_VALUES = 120
    val SNAP_POINTS: List<Int> = listOf(0, 25, 50, 75, 100)

    fun clampMix(value: Double): Int = value.coerceIn(0.0, 100.0).let {
        kotlin.math.floor(it + 0.5).toInt()
    }

    fun greatestCommonDivisor(a: Int, b: Int): Int {
        var left = maxOf(1, kotlin.math.abs(a))
        var right = maxOf(1, kotlin.math.abs(b))
        while (right != 0) {
            val next = left % right
            left = right
            right = next
        }
        return left
    }

    fun alignmentLength(aLength: Int, bLength: Int, maximum: Int = MAX_ALIGNED_VALUES): Int {
        val left = maxOf(1, aLength)
        val right = maxOf(1, bLength)
        val limit = maxOf(1, maximum)
        return minOf(limit, (left / greatestCommonDivisor(left, right)) * right)
    }

    fun expandToLength(values: List<Int>, length: Int): List<Int> {
        val source = RadialRecipes.normalizeValues(values)
        if (source.isEmpty() || length <= 0) return emptyList()
        return List(length) { source[it % source.size] }
    }

    fun blendValues(aValues: List<Int>, bValues: List<Int>, mixValue: Int): List<Int> {
        val sourceA = RadialVariations.canonicalValues(aValues)
        val sourceB = RadialVariations.canonicalValues(bValues)
        if (sourceA.isEmpty() || sourceB.isEmpty()) return emptyList()
        val mix = clampMix(mixValue.toDouble())
        val length = alignmentLength(sourceA.size, sourceB.size, MAX_ALIGNED_VALUES)
        val expandedA = expandToLength(sourceA, length)
        val expandedB = expandToLength(sourceB, length)
        val ratio = mix / 100.0
        val blended = expandedA.mapIndexed { index, value ->
            RadialPatterns.clampHold(value + (expandedB[index] - value) * ratio)
        }
        return RadialVariations.canonicalValues(blended)
    }

    fun blendName(sourceAName: String?, sourceBName: String?, mixValue: Int): String {
        val left = sourceAName ?: "A"
        val right = sourceBName ?: "B"
        val mix = clampMix(mixValue.toDouble())
        val maximum = 32
        val separator = " ↔ "
        val tail = " · $mix%"
        val available = maxOf(2, maximum - separator.length - tail.length)
        val leftBudget = maxOf(1, (available + 1) / 2)
        val rightBudget = maxOf(1, available - leftBudget)
        return (left.take(leftBudget) + separator + right.take(rightBudget) + tail).take(maximum)
    }

    fun createBlend(sourceA: TimingRecipe?, sourceB: TimingRecipe?, mixValue: Int): TimingBlend? {
        if (sourceA == null || sourceB == null) return null
        val mix = clampMix(mixValue.toDouble())
        val values = blendValues(sourceA.values, sourceB.values, mix)
        if (values.isEmpty()) return null
        return TimingBlend(
            id = "morph:${sourceA.id}:${sourceB.id}:$mix",
            label = blendName(sourceA.name, sourceB.name, mix),
            mix = mix,
            sourceAId = sourceA.id,
            sourceBId = sourceB.id,
            alignmentLength = alignmentLength(sourceA.values.size, sourceB.values.size, MAX_ALIGNED_VALUES),
            values = values,
            signature = RadialRecipes.valuesSignature(values),
        )
    }
}
