package com.hba.crt.updater

import java.util.Locale

/**
 * Semantic version parser and comparator (supports tags like v1.0.2, 1.10.0, 2.0.0-rc.1).
 * Numeric segments are always compared numerically rather than lexicographically.
 */
data class SemanticVersion(
    val numbers: List<Int>,
    val preRelease: List<String> = emptyList(),
    val original: String
) : Comparable<SemanticVersion> {

    val isPrerelease: Boolean
        get() = preRelease.isNotEmpty()

    val displayString: String
        get() = buildString {
            append(numbers.joinToString("."))
            if (preRelease.isNotEmpty()) {
                append('-')
                append(preRelease.joinToString("."))
            }
        }

    fun isNewerThan(other: SemanticVersion): Boolean = this > other

    override fun compareTo(other: SemanticVersion): Int {
        val maxLen = maxOf(this.numbers.size, other.numbers.size)
        for (i in 0 until maxLen) {
            val a = this.numbers.getOrElse(i) { 0 }
            val b = other.numbers.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }

        // Per SemVer 2.0.0: a normal version has higher precedence than a pre-release version.
        if (this.preRelease.isEmpty() && other.preRelease.isEmpty()) return 0
        if (this.preRelease.isEmpty()) return 1
        if (other.preRelease.isEmpty()) return -1

        val preMax = maxOf(this.preRelease.size, other.preRelease.size)
        for (i in 0 until preMax) {
            val idA = this.preRelease.getOrNull(i) ?: return -1
            val idB = other.preRelease.getOrNull(i) ?: return 1

            val numA = idA.toIntOrNull()
            val numB = idB.toIntOrNull()
            val cmp = when {
                numA != null && numB != null -> numA.compareTo(numB)
                numA != null -> -1 // numeric identifiers always have lower precedence than non-numeric
                numB != null -> 1
                else -> idA.compareTo(idB)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    companion object {
        private val SEMVER_REGEX = Regex(
            """^[vV]?\s*(\d+(?:\.\d+)*)(?:-([0-9A-Za-z.-]+))?(?:\+([0-9A-Za-z.-]+))?$"""
        )

        fun parseOrNull(raw: String?): SemanticVersion? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null

            val match = SEMVER_REGEX.matchEntire(trimmed) ?: return null
            val corePart = match.groupValues[1]
            val prePart = match.groupValues[2]

            val parsedNumbers = corePart.split('.').map { segment ->
                segment.toIntOrNull() ?: return null
            }
            if (parsedNumbers.isEmpty()) return null

            val preIdentifiers = if (prePart.isBlank()) {
                emptyList()
            } else {
                prePart.split('.').filter { it.isNotEmpty() }.map { it.lowercase(Locale.ROOT) }
            }

            return SemanticVersion(
                numbers = parsedNumbers,
                preRelease = preIdentifiers,
                original = trimmed
            )
        }
    }
}
