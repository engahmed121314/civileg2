package com.civileg.app.domain.plan2d

/**
 * A design that lives with the member it belongs to, keyed to the plan's own element, so the plan can show
 * the design page's answer without computing one of its own.
 *
 * The key is the geometry, not the mark: marks are renumbered when the grid changes, and a beam whose geometry
 * changed is a different member with no design yet. Carrying a design across a geometry change to be helpful
 * would put a card on a beam that no longer exists.
 */
object MemberDesign {

    /** What the design page concluded. A refusal and a failure are different verdicts and stay different. */
    enum class Verdict { NOT_DESIGNED, DESIGNED_SAFE, DESIGNED_UNSAFE, DESIGNED_INCOMPLETE }

    /**
     * One beam's design as the beam page left it. Numbers are the page's own; this object formats nothing and
     * rounds nothing, and the store stamps the time it was written.
     *
     * Every field name is deliberately not the engine's own name for the same quantity - `widthMm` not `width`,
     * `spanM` not `span`, `steelKg` not `steelWeight`, `concreteM3` not `concreteVolume`, `utilization` not
     * `utilizationRatio`, `mark` not `code`. A member design is a different thing from a beam result: it is what
     * the plan reads back, in the plan's units, and a field that shared a name with the engine's would be wired
     * to the wrong value by anyone reading quickly.
     */
    data class BeamResult(
        /**
         * The member's mark as the plan names it ("B12"). Not a design code: the beam page's own result carries a
         * DesignCode under the name `code`, and a field called `code` here would be wired to it once and debugged twice.
         */
        val mark: String,
        val widthMm: Double,
        val depthMm: Double,
        val spanM: Double,
        val verdict: Verdict,
        /** Why the verdict is DESIGNED_INCOMPLETE; null for the other three. */
        val reason: String? = null,
        val utilization: Double? = null,
        val steelKg: Double? = null,
        val concreteM3: Double? = null
    )

    /**
     * The inputs a design was made on, as the plan derived them when it handed the member over: the beam's two
     * loads over its whole length, the section it was drawn with, and the code it was designed to.
     *
     * The key is the geometry and geometry is not the whole story: the floor loads and the section can change
     * while the beam stays between the same two nodes, and a design made on the old numbers would then sit on a
     * member the plan no longer derives. This is what the store compares against, so that case is caught.
     *
     * It cannot be the whole story, and does not pretend to be: fcu, fy and anything typed on the beam page are
     * not the plan's to hold, so a change there is not visible from here.
     */
    data class Fingerprint(
        val deadKn: Double,
        val liveKn: Double,
        val widthMm: Double,
        val depthMm: Double,
        val code: String
    ) {
        /**
         * True when [other] is the same set of inputs. Compared at the precision the page prints - loads to two
         * decimals, sections to the whole millimetre - because a design made on 527.4375 and one made on 527.44 kN
         * are the same design to the engineer reading it.
         */
        fun matches(other: Fingerprint?): Boolean = other != null &&
            close(deadKn, other.deadKn, LOAD_TOLERANCE_KN) &&
            close(liveKn, other.liveKn, LOAD_TOLERANCE_KN) &&
            close(widthMm, other.widthMm, SECTION_TOLERANCE_MM) &&
            close(depthMm, other.depthMm, SECTION_TOLERANCE_MM) &&
            code == other.code

        private fun close(a: Double, b: Double, tolerance: Double): Boolean = kotlin.math.abs(a - b) < tolerance
    }

    /** Loads compared to the hundredth of a kilonewton, the precision the plan prints them at. */
    const val LOAD_TOLERANCE_KN = 0.005

    /** Sections compared to the half millimetre, so a value printed as the same whole millimetre compares equal. */
    const val SECTION_TOLERANCE_MM = 0.5

    /**
     * A design, the moment the page saved it, and the inputs it was made on. The stamp is written by the store,
     * never by the page, so it is the time the design was saved rather than the time the page was opened.
     */
    data class Stored(
        val result: BeamResult,
        val designedAtMs: Long,
        val fingerprint: Fingerprint
    )

    /** A beam's key: its storey and the two nodes it runs between, e.g. "s1:0,0-1,0". */
    fun beamKey(storeyId: Int, fromI: Int, fromJ: Int, toI: Int, toJ: Int): String =
        "s$storeyId:$fromI,$fromJ-$toI,$toJ"

    /** True when [key] is a well-formed member key. A malformed key is never read as a member. */
    fun isMemberKey(key: String): Boolean {
        val parts = key.split(":")
        if (parts.size != 2) return false
        if (!parts[0].startsWith("s")) return false
        if (parts[0].removePrefix("s").toIntOrNull() == null) return false
        val ends = parts[1].split("-")
        if (ends.size != 2) return false
        return ends.all { end ->
            val pair = end.split(",")
            pair.size == 2 && pair.all { it.toIntOrNull() != null }
        }
    }

    /** The nodes a beam key names, or null when the key is malformed. */
    fun beamNodes(key: String): List<Pair<Int, Int>>? {
        if (!isMemberKey(key)) return null
        val ends = key.split(":")[1].split("-")
        return ends.mapNotNull { end ->
            val pair = end.split(",")
            val i = pair.getOrNull(0)?.toIntOrNull() ?: return null
            val j = pair.getOrNull(1)?.toIntOrNull() ?: return null
            i to j
        }.takeIf { it.size == 2 }
    }
}
