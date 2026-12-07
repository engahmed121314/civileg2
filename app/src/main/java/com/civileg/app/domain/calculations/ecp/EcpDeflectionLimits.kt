package com.civileg.app.domain.calculations.ecp

/**
 * The ECP 203 deflection limits a computed deflection is checked against, in one place.
 *
 * Read from the printed page 4-63 (clause 4-3-1-2-2, "الحدود المسموح بها للترخيم للكمرات والبلاطات"),
 * with item (c) continuing onto printed 4-64. The clause numbers are the ones printed; no edition year is
 * written here, per the standing rule, and the year is the app's to leave out because it cannot say which
 * edition it implements.
 *
 * Items (a) and (b), as printed:
 *  (a) total deflection under all loads, including temperature, shrinkage and creep, measured from the
 *      support level, for ordinary structures: beams, one-way slabs and two-way slabs L/250 (Eq. 4-74);
 *      cantilevers L/450 (Eq. 4-75). Printed page 4-63.
 *  (b) immediate deflection under live load, for members carrying non-structural elements of a nature not
 *      affected by deflection: L/360 (Eq. 4-76), where the immediate live-load deflection is
 *      delta_i = delta_(D+L) - delta_D (Eq. 4-77). Printed page 4-63.
 *
 *  (c) the additional deflection after the installation of non-structural elements (the long-term
 *      deflection that takes place after the partitions and finishes go in), for members carrying elements
 *      that are not structural: L/480 (Eq. 4-78) where the elements ARE affected by deflection, such as glass
 *      facades, and L/240 (Eq. 4-79) where they are not. Printed 4-63 and 4-64.
 *
 * Item (c) splits on a fact about the project, not about the member: whether the non-structural elements
 * tolerate deflection. Nothing in the geometry or the loads tells the app which one a project is, so (c) takes
 * that as an input and refuses when it is not stated, rather than choosing the stricter branch and printing it
 * as if it were the project's limit.
 *
 * L is the span of the beam or slab, or the length of the cantilever. The clause prints that for two-way
 * slabs L is the short span and for flat plates without beams the long span; callers pass the span they
 * used for the member, and this object does not choose it for them.
 */
object EcpDeflectionLimits {
    /** The clause the limits below are printed under. */
    const val CLAUSE = "ECP 203 4-3-1-2-2"

    /** One limit as the clause prints it: the value, the ratio it is written as, and its equation. */
    data class Limit(val spanMm: Double, val divisor: Double, val ratio: String, val equation: String, val item: String) {
        /** The limit in millimetres. */
        val mm: Double get() = spanMm / divisor
    }

    /** Item (a): total deflection under all loads. */
    fun total(spanMm: Double, cantilever: Boolean = false): Limit =
        if (cantilever) Limit(spanMm, 450.0, "L/450", "Eq. 4-75", "a")
        else Limit(spanMm, 250.0, "L/250", "Eq. 4-74", "a")

    /** Item (b): immediate deflection under live load, with delta_i = delta_(D+L) - delta_D. */
    fun immediateLive(spanMm: Double): Limit = Limit(spanMm, 360.0, "L/360", "Eq. 4-76", "b")

    /**
     * Item (c): the additional deflection after the installation of non-structural elements.
     *
     * [deflectionSensitiveElements] is the project's answer to whether its non-structural elements are affected
     * by deflection. The two printed limits differ by a factor of two, so the caller has to state which applies.
     */
    fun afterFinishes(spanMm: Double, deflectionSensitiveElements: Boolean): Limit =
        if (deflectionSensitiveElements) Limit(spanMm, 480.0, "L/480", "Eq. 4-78", "c")
        else Limit(spanMm, 240.0, "L/240", "Eq. 4-79", "c")

    /**
     * The refusal a surface uses when item (c) applies but the project has not said which branch it is on.
     * It states the clause and both printed limits, and returns no number.
     */
    const val AFTER_FINISHES_UNSTATED: String =
        "ECP 203 4-3-1-2-2 item c: the limit on the additional deflection after non-structural elements are " +
            "installed is L/480 (Eq. 4-78) where those elements are affected by deflection and L/240 " +
            "(Eq. 4-79) where they are not; this project has not stated which, so no limit is produced"

    /** Item (c) as one printed sentence. With no answer it states both branches and says why it has no value. */
    fun afterFinishesStatement(spanMm: Double, deflectionSensitiveElements: Boolean?): String {
        if (deflectionSensitiveElements == null) return AFTER_FINISHES_UNSTATED
        val c = afterFinishes(spanMm, deflectionSensitiveElements)
        return "$CLAUSE item c: additional deflection after non-structural elements ${c.ratio} (${c.equation}), " +
            if (deflectionSensitiveElements) "for elements affected by deflection"
            else "for elements not affected by deflection"
    }

    /** The two limits as one printed sentence, for a page or a note that has to say what it would check. */
    fun statement(spanMm: Double, cantilever: Boolean = false): String {
        val a = total(spanMm, cantilever)
        val b = immediateLive(spanMm)
        return "$CLAUSE: total ${a.ratio} (${a.equation}); immediate under live load ${b.ratio} (${b.equation}), " +
            "delta_i = delta_(D+L) - delta_D (Eq. 4-77)"
    }

    /**
     * What a surface says when the table method does not apply: the fact that a computed deflection is
     * required, and the limits it would be checked against. It states no result, because none was computed.
     */
    fun requiredStatement(spanMm: Double, cantilever: Boolean = false): String =
        "a computed deflection is required and would be checked against " + statement(spanMm, cantilever) +
            "; " + afterFinishesStatement(spanMm, null)
}
