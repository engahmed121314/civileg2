// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.takeoff

/**
 * Which naming convention a register numbers with. Two the office uses, and which one a job uses is the user's answer,
 * so it is a value the register holds rather than a branch in the code that prints a mark.
 */
enum class MarkConvention(val labelAr: String, val labelEn: String) {
    /** The letters a takeoff writes against an element: ق for a footing, ع for a column, ك for a beam. */
    TAKEOFF("حصر المكتب", "Office takeoff marks"),

    /** The plate numbering a drawing set uses: C1, C2, C3. */
    PLATE("أرقام اللوحات", "Sheet plate numbers")
}

/**
 * The letter an element type takes under a convention, as data.
 *
 * Only the prefixes the office's own sheets show are filled in. A sheet with no prefix returns null rather than a
 * guessed letter, because a mark is the one string that ties a drawing, a takeoff row and a BBS entry together: a
 * wrong letter does not look wrong, it looks like a different element.
 */
data class MarkPrefixes(val bySheet: Map<TakeoffSheet, String>, val convention: MarkConvention) {

    fun prefixOf(sheet: TakeoffSheet): String? = bySheet[sheet]

    companion object {

        /**
         * What the office's takeoff writes today: ق on the footings, ع on the ground-floor columns, ك on the beams.
         * The other sheets have no letter in front of them on the sheets this came from, so they have none here until
         * the user says what he wants, which is the question this cut is waiting on.
         */
        fun officeTakeoff(): MarkPrefixes = MarkPrefixes(
            mapOf(
                TakeoffSheet.REINFORCED_FOOTINGS to "ق",
                TakeoffSheet.GROUND_COLUMNS to "ع",
                TakeoffSheet.BEAMS to "ك"
            ),
            MarkConvention.TAKEOFF
        )

        /** Plate numbering, where a column is C1, C2, C3. Only the column plate is evidenced; the rest wait. */
        fun plate(): MarkPrefixes = MarkPrefixes(
            mapOf(TakeoffSheet.GROUND_COLUMNS to "C"),
            MarkConvention.PLATE
        )
    }
}

/** One element's identity and the mark it carries. The identity is what the drawing, the row and the schedule join on. */
data class MarkedElement(val elementId: String, val sheet: TakeoffSheet, val mark: String)

/**
 * One element, one mark, from the drawing through the takeoff to the bar schedule.
 *
 * The register owns the marks, so two elements cannot carry the same one and a mark cannot drift between the three
 * places that print it: everything joins on [elementId] and reads [markOf]. Immutable, like the grid: every change
 * returns a new register.
 */
class MarkRegister private constructor(
    val prefixes: MarkPrefixes,
    private val elements: List<MarkedElement>
) {

    val convention: MarkConvention get() = prefixes.convention

    fun elements(): List<MarkedElement> = elements

    fun markOf(elementId: String): String? = elements.firstOrNull { it.elementId == elementId }?.mark

    /** The reverse join: a BBS row or a drawing label finds the element it belongs to. */
    fun elementOf(mark: String): MarkedElement? = elements.firstOrNull { it.mark == mark }

    /**
     * The mark the next element of [sheet] would take, or null when this convention has no prefix for that sheet.
     * The number runs on from the marks already registered, so removing one does not hand its number to another.
     */
    fun nextMark(sheet: TakeoffSheet): String? {
        val prefix = prefixes.prefixOf(sheet) ?: return null
        val used = elements.filter { it.sheet == sheet }
            .mapNotNull { it.mark.removePrefix(prefix).toIntOrNull() }
        return prefix + ((used.maxOrNull() ?: 0) + 1)
    }

    /** The element registered under [elementId], or a new one with the next mark of its sheet. Idempotent by identity. */
    fun register(elementId: String, sheet: TakeoffSheet): MarkRegister {
        if (elements.any { it.elementId == elementId }) return this
        val mark = nextMark(sheet) ?: return this
        return MarkRegister(prefixes, elements + MarkedElement(elementId, sheet, mark))
    }

    /** A mark the user typed over the next one. Refused when another element already carries it. */
    fun rename(elementId: String, mark: String): MarkRegister {
        val trimmed = mark.trim()
        if (trimmed.isEmpty()) return this
        if (elements.any { it.elementId != elementId && it.mark == trimmed }) return this
        return MarkRegister(
            prefixes,
            elements.map { if (it.elementId == elementId) it.copy(mark = trimmed) else it }
        )
    }

    fun remove(elementId: String): MarkRegister = MarkRegister(prefixes, elements.filterNot { it.elementId == elementId })

    /** True when no two elements share a mark. A register that fails this cannot be printed. */
    fun isConsistent(): Boolean = elements.map { it.mark }.toSet().size == elements.size

    /** The register as text, for `rememberSaveable`: convention, then one element per line. */
    fun encode(): String = buildString {
        append(HEADER).append('\n')
        append(convention.name).append('\n')
        elements.forEach { append(it.sheet.name).append('\t').append(it.elementId).append('\t').append(it.mark).append('\n') }
    }

    companion object {

        private const val HEADER = "mark-register-1"

        fun empty(prefixes: MarkPrefixes): MarkRegister = MarkRegister(prefixes, emptyList())

        fun of(prefixes: MarkPrefixes, elements: List<MarkedElement>): MarkRegister = MarkRegister(prefixes, elements)

        fun decode(encoded: String, prefixes: MarkPrefixes): MarkRegister {
            val lines = encoded.split('\n')
            if (lines.firstOrNull() != HEADER) return empty(prefixes)
            val elements = lines.drop(2).filter { it.isNotBlank() }.mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 3) return@mapNotNull null
                val sheet = TakeoffSheet.entries.firstOrNull { it.name == parts[0] } ?: return@mapNotNull null
                MarkedElement(parts[1], sheet, parts[2])
            }
            return MarkRegister(prefixes, elements)
        }
    }
}
