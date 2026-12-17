package com.civileg.app.domain.calculations.utils

/**
 * The shape of an engine check name, decided once.
 *
 * An engine names a check as `head` or `head - qualifier`, and the qualifier is one of two kinds that used to be
 * treated as one:
 *  - a position word (Top, Bottom): prose about the check, so it is localized;
 *  - a member label (Footing 1, Footing 2): a mark that has to keep matching the drawing and the BOQ, so it stays
 *    Latin and is set in brackets as a label, rather than appended as an English tail to an Arabic name.
 *
 * Parsing, and the shape of the assembled line, live here and nowhere else, so the rule can be tested without
 * Android. Localized text is supplied by the caller: [assemble] returns null when the caller has no head text,
 * which forces every surface to say what it does instead of falling back to English by accident.
 */
sealed interface CheckName {
    /** A bare check name. */
    data class Plain(val key: String) : CheckName

    /** A check name with a position word: "Flexure - Top". */
    data class Position(val key: String, val position: String) : CheckName

    /** A check name with a member label: "Flexure Steel - Footing 1". */
    data class Member(val key: String, val label: String) : CheckName

    /** A check name carrying one of the engine's own affixes. */
    data class Prefixed(val prefix: Prefix, val inner: CheckName) : CheckName

    /** A name the parser cannot reduce to a key: nothing may render it as though it were understood. */
    data class Unmapped(val name: String) : CheckName

    enum class Prefix { ASSUMPTION_FLAG, GEOMETRY_LIMIT }
}

object CheckNameRule {

    const val ASSUMPTION_FLAG_PREFIX = "Assumption/model flag: "
    const val GEOMETRY_LIMIT_PREFIX = "Geometry limit: "

    /** The engine's position words. Anything else after the separator is a member label. */
    val POSITIONS = setOf("Top", "Bottom")

    /** The one place the separator is written, so an engine name and the parser cannot disagree about it. */
    fun withLabel(key: String, label: String): String = "$key - $label"

    /** A position qualifier is a kind of label too; it is parsed separately because it is localized. */
    fun withPosition(key: String, position: String): String = "$key - $position"

    fun parse(name: String): CheckName = when {
        name.startsWith(ASSUMPTION_FLAG_PREFIX) -> CheckName.Prefixed(
            CheckName.Prefix.ASSUMPTION_FLAG, parse(name.removePrefix(ASSUMPTION_FLAG_PREFIX)))
        name.startsWith(GEOMETRY_LIMIT_PREFIX) -> CheckName.Prefixed(
            CheckName.Prefix.GEOMETRY_LIMIT, parse(name.removePrefix(GEOMETRY_LIMIT_PREFIX)))
        else -> {
            val parts = name.split(" - ", limit = 2)
            when {
                parts.size == 1 -> CheckName.Plain(name)
                parts[1] in POSITIONS -> CheckName.Position(parts[0], parts[1])
                else -> CheckName.Member(parts[0], parts[1])
            }
        }
    }

    /** The key whose localized text the head needs, or null when the name has no key at all. */
    fun headKey(name: CheckName): String? = when (name) {
        is CheckName.Plain -> name.key
        is CheckName.Position -> name.key
        is CheckName.Member -> name.key
        is CheckName.Prefixed -> headKey(name.inner)
        is CheckName.Unmapped -> null
    }

    /** The position word to localize, when this name has one. */
    fun positionOf(name: CheckName): String? = when (name) {
        is CheckName.Position -> name.position
        is CheckName.Prefixed -> positionOf(name.inner)
        else -> null
    }

    /** The member label, which stays Latin and is set in brackets. */
    fun labelOf(name: CheckName): String? = when (name) {
        is CheckName.Member -> name.label
        is CheckName.Prefixed -> labelOf(name.inner)
        else -> null
    }

    /** The affixes around this name, outermost first, in the order they are written. */
    fun prefixesOf(name: CheckName): List<CheckName.Prefix> = when (name) {
        is CheckName.Prefixed -> listOf(name.prefix) + prefixesOf(name.inner)
        else -> emptyList()
    }

    /**
     * Assembles the line from localized parts, or returns null when [head] is null because the key has no mapping.
     * A position word and a member label both read as labels, so both are bracketed; the affixes stay outside.
     */
    fun assemble(
        name: CheckName,
        head: String?,
        position: String? = null,
        prefixes: List<String> = emptyList()
    ): String? {
        if (name is CheckName.Unmapped || head == null) return null
        val label = position ?: labelOf(name)
        var line = if (label == null) head else "$head ($label)"
        for (prefix in prefixes.asReversed()) line = "$prefix $line"
        return line
    }
}
